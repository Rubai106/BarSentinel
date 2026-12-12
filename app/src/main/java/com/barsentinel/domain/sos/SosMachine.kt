package com.barsentinel.domain.sos

import com.barsentinel.domain.buddy.PhoneNormalization
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * SOS state machine (spec §11, screen 5). Pure Kotlin — no Android
 * dependency — so the transitions run as plain unit tests, the same way
 * EnvelopeLifecycle and TimelineChain do.
 *
 *   IDLE -> HOLDING (3-second continuous hold) -> AUTHENTICATING
 *     (device-auth gate) -> ARMED (cancel window) -> SENT or CANCELLED
 *
 *   A single tap is an alternative way in, when the SOS confirmation
 *   setting is "tap": IDLE -> AUTHENTICATING directly. The tap path
 *   then runs the exact same device-auth gate, cancel window, sending
 *   and recording as the hold path — only the way in differs.
 *
 * Cancelling during the window sends nothing and records nothing: the
 * ViewModel only sends once the window expires while still ARMED, and
 * only [markSent] moves the machine to SENT. Sending is therefore
 * impossible from any phase except ARMED, and ARMED is only reachable
 * after the hold completed OR a single tap, AND device auth succeeded.
 *
 * Every transition takes the current time as a parameter instead of
 * reading a clock, so tests drive time exactly.
 */
class SosMachine(
    /** Cancel window in seconds, from SettingsStore (default 5). */
    val windowSeconds: Int = DEFAULT_WINDOW_SECONDS
) {

    var phase: SosPhase = SosPhase.IDLE
        private set

    /** When the current hold started, or null outside HOLDING. */
    var holdStartedAtMillis: Long? = null
        private set

    /** When the machine armed, or null outside ARMED. */
    var armedAtMillis: Long? = null
        private set

    /** IDLE -> HOLDING. False from any other phase. */
    fun startHold(nowEpochMillis: Long): Boolean {
        if (phase != SosPhase.IDLE) return false
        phase = SosPhase.HOLDING
        holdStartedAtMillis = nowEpochMillis
        return true
    }

    /** 0.0 at hold start, 1.0 once the 3 seconds are up. 0.0 outside HOLDING. */
    fun holdProgress(nowEpochMillis: Long): Float {
        val startedAt = holdStartedAtMillis
        if (phase != SosPhase.HOLDING || startedAt == null) return 0f
        val elapsed = nowEpochMillis - startedAt
        return (elapsed.toFloat() / HOLD_MILLIS).coerceIn(0f, 1f)
    }

    /** True once the hold has run the full 3 seconds. */
    fun holdComplete(nowEpochMillis: Long): Boolean {
        if (phase != SosPhase.HOLDING) return false
        val startedAt = holdStartedAtMillis ?: return false
        return nowEpochMillis - startedAt >= HOLD_MILLIS
    }

    /** HOLDING -> AUTHENTICATING, once the 3-second hold has completed. False otherwise. */
    fun completeHold(nowEpochMillis: Long): Boolean {
        if (!holdComplete(nowEpochMillis)) return false
        phase = SosPhase.AUTHENTICATING
        holdStartedAtMillis = null
        return true
    }

    /**
     * IDLE -> AUTHENTICATING, on a single tap (the SOS confirmation
     * setting's "tap" mode). False from any other phase. From here the
     * tap path is identical to the hold path: device auth must still
     * succeed ([authSucceeded]) before the machine can arm, so a tap
     * alone can never send anything.
     */
    fun tapToAuthenticate(nowEpochMillis: Long): Boolean {
        if (phase != SosPhase.IDLE) return false
        phase = SosPhase.AUTHENTICATING
        holdStartedAtMillis = null
        return true
    }

    /** Releasing the hold early aborts it: HOLDING -> IDLE. False from any other phase. */
    fun releaseHold(): Boolean {
        if (phase != SosPhase.HOLDING) return false
        phase = SosPhase.IDLE
        holdStartedAtMillis = null
        return true
    }

    /** AUTHENTICATING -> ARMED, once device auth succeeded. False otherwise. */
    fun authSucceeded(nowEpochMillis: Long): Boolean {
        if (phase != SosPhase.AUTHENTICATING) return false
        phase = SosPhase.ARMED
        armedAtMillis = nowEpochMillis
        return true
    }

    /** AUTHENTICATING -> IDLE: auth failed, was cancelled, or errored. False otherwise. */
    fun authFailed(): Boolean {
        if (phase != SosPhase.AUTHENTICATING) return false
        phase = SosPhase.IDLE
        return true
    }

    /** Milliseconds left in the cancel window. 0 outside ARMED. */
    fun cancelWindowRemainingMillis(nowEpochMillis: Long): Long {
        val armedAt = armedAtMillis
        if (phase != SosPhase.ARMED || armedAt == null) return 0L
        val remaining = windowSeconds * 1_000L - (nowEpochMillis - armedAt)
        return remaining.coerceAtLeast(0L)
    }

    /** True once the cancel window has run out while still ARMED. */
    fun windowExpired(nowEpochMillis: Long): Boolean =
        phase == SosPhase.ARMED && cancelWindowRemainingMillis(nowEpochMillis) <= 0L

    /** ARMED -> CANCELLED. Nothing is sent and nothing is recorded. False otherwise. */
    fun cancel(): Boolean {
        if (phase != SosPhase.ARMED) return false
        phase = SosPhase.CANCELLED
        armedAtMillis = null
        return true
    }

    /** ARMED -> SENT, after the window expired and sending ran. False otherwise. */
    fun markSent(): Boolean {
        if (phase != SosPhase.ARMED) return false
        phase = SosPhase.SENT
        armedAtMillis = null
        return true
    }

    /** SENT or CANCELLED -> IDLE, so a fresh SOS can start. False otherwise. */
    fun reset(): Boolean {
        if (phase != SosPhase.SENT && phase != SosPhase.CANCELLED) return false
        phase = SosPhase.IDLE
        holdStartedAtMillis = null
        armedAtMillis = null
        return true
    }

    companion object {
        /** The hold must run this long, continuously, before SOS can arm. */
        const val HOLD_MILLIS = 3_000L

        /** Cancel window default, matching SettingsStore.sosWindowSeconds. */
        const val DEFAULT_WINDOW_SECONDS = 5
    }
}

enum class SosPhase {
    IDLE,
    HOLDING,
    AUTHENTICATING,
    ARMED,
    SENT,
    CANCELLED
}

/** One SOS text recipient: a display name and a normalised phone number. */
data class SosRecipient(
    val name: String,
    val phoneNormalized: String
)

/** A location fix to attach to an SOS text. Null means "location unavailable". */
data class SosLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double? = null,
    /** True for a coarse-only / low-accuracy fix: the SMS must say so. */
    val approximate: Boolean = false
)

/**
 * Localised SOS SMS template supplied by the UI (sender's language).
 * Placeholders: %1\$s name, %2\$s category, %3\$s time, %4\$s location.
 */
data class SosMessageTemplate(
    val template: String,
    val locationUnavailable: String,
    /** Prefix for a coarse fix, e.g. "approximate". */
    val locationApproximate: String = "approximate"
) {
    companion object {
        val ENGLISH = SosMessageTemplate(
            template = "BarSentinel SOS: %1\$s needs help. %2\$s. %3\$s. Location: %4\$s. Automated alert; delivery not guaranteed.",
            locationUnavailable = "unavailable",
            locationApproximate = "approximate"
        )
    }
}

/**
 * SOS recipients, in send order: the envelope's buddy first, then every
 * trusted contact, de-duplicated by normalised number (the buddy may
 * also be a trusted contact) and with blank numbers dropped. Pure
 * function of its inputs, so the dedup rule is unit tested.
 */
fun resolveSosRecipients(
    buddyName: String?,
    buddyPhone: String?,
    trustedContacts: List<SosRecipient>
): List<SosRecipient> {
    val recipients = mutableListOf<SosRecipient>()
    val seen = mutableSetOf<String>()
    val buddyNormalized = buddyPhone?.let { PhoneNormalization.normalize(it) }.orEmpty()
    if (buddyName != null && buddyNormalized.isNotBlank()) {
        recipients += SosRecipient(buddyName, buddyNormalized)
        seen += buddyNormalized
    }
    for (contact in trustedContacts) {
        val normalized = PhoneNormalization.normalize(contact.phoneNormalized)
        if (normalized.isBlank() || normalized in seen) continue
        seen += normalized
        recipients += SosRecipient(contact.name, normalized)
    }
    return recipients
}

/**
 * The exact SOS text, one per recipient. The wording is fixed here so
 * the screen, the sender and the tests all agree on it — and so the
 * honest limits are in the message itself, not only on screen:
 * delivery is not guaranteed, and a missing fix is stated, never
 * replaced with a stale or invented location.
 *
 * Example with a fix:
 *   BarSentinel SOS: Samin needs help. Unsafe. 6 Dec 2026, 21:38.
 *   Location: https://maps.google.com/?q=23.8103,90.4125.
 *   Automated alert; delivery not guaranteed.
 */
fun buildSosMessage(
    advocateName: String,
    category: String,
    timeEpochMillis: Long,
    location: SosLocation?,
    template: SosMessageTemplate = SosMessageTemplate.ENGLISH,
    locale: Locale = Locale.ENGLISH
): String {
    // In-app language locale, passed by the caller: a Bangla app on an
    // English phone must not send an English-formatted timestamp.
    val time = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", locale)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(timeEpochMillis))
    val locationText = if (location != null) {
        val link = "https://maps.google.com/?q=${location.latitude},${location.longitude}"
        if (location.approximate) "${template.locationApproximate} $link" else link
    } else {
        template.locationUnavailable
    }
    return try {
        String.format(locale, template.template, advocateName, category, time, locationText)
    } catch (_: Exception) {
        String.format(
            locale,
            SosMessageTemplate.ENGLISH.template,
            advocateName, category, time, locationText
        )
    }
}
