package com.barsentinel.domain.buddy

/**
 * Buddy proposals and the envelope status mirror (spec §11, screens 6–7).
 *
 * Pure Kotlin: no Android, no Firebase — the state rules here are unit
 * tested in the sandbox, and the Firestore layer only stores what these
 * types allow. Two hard rules shape the model:
 *
 * - No location anywhere while an envelope is healthy and the
 *   advocate is not sharing it. The mirror carries a last-known
 *   location ONLY after SOS/escalation, or while the advocate has
 *   explicitly switched live sharing on for a LIVE envelope; it is
 *   null at every other time, and stopping sharing, closing or
 *   expiring clears it.
 * - No client names, case numbers or matter details in any field.
 *   The proposal carries the envelope type and area label only.
 */

/** One buddy request for one exact envelope version. */
data class Proposal(
    val id: String,
    val envelopeId: String,
    val version: Int,
    val advocateUid: String,
    val advocateName: String,
    /** Normalised with [PhoneNormalization] — the match key. */
    val buddyPhone: String,
    /** Set when the buddy accepts; null while the request is pending. */
    val buddyUid: String? = null,
    val envelopeType: String,
    val areaLabel: String,
    val startEpochMillis: Long,
    val expectedEndEpochMillis: Long,
    val intervalMinutes: Int,
    /**
     * Advocate's missed-check-in grace, carried to the buddy (never
     * read from buddy Room). Null when the proposal document does not
     * carry it (older proposals): [MissedCheckIn.graceFor] then falls
     * back to the mirror's grace, and only then to the default. A
     * non-null default here would mask the mirror fallback entirely.
     */
    val graceMinutes: Int? = null,
    val tier: String,
    /** PENDING, ACCEPTED, DECLINED. */
    val status: String = ProposalStatus.PENDING,
    val createdAtEpochMillis: Long,
    val decidedAtEpochMillis: Long? = null
)

const val DEFAULT_GRACE_MINUTES = 30

/**
 * Firestore rules caps for a proposal payload (docs/firestore.rules
 * validProposal). A field over its cap is refused PERMISSION_DENIED,
 * which reads as a rules problem; clamping at the payload boundary
 * means a long display name or area label can never block a buddy
 * request. The advocate's own copy in Room is untouched.
 */
object ProposalPayloadCaps {
    const val ADVOCATE_NAME_MAX_LENGTH = 200
    const val AREA_LABEL_MAX_LENGTH = 500
    const val TYPE_MAX_LENGTH = 50
    const val TIER_MAX_LENGTH = 50
    const val INTERVAL_MIN_MINUTES = 1
    const val INTERVAL_MAX_MINUTES = 10_080
    const val GRACE_MIN_MINUTES = 0
    const val GRACE_MAX_MINUTES = 10_080

    /** This proposal with every rules-capped field inside its cap. */
    fun clamped(proposal: Proposal): Proposal = proposal.copy(
        advocateName = proposal.advocateName.take(ADVOCATE_NAME_MAX_LENGTH),
        envelopeType = proposal.envelopeType.take(TYPE_MAX_LENGTH),
        areaLabel = proposal.areaLabel.take(AREA_LABEL_MAX_LENGTH),
        intervalMinutes = proposal.intervalMinutes
            .coerceIn(INTERVAL_MIN_MINUTES, INTERVAL_MAX_MINUTES),
        graceMinutes = proposal.graceMinutes
            ?.coerceIn(GRACE_MIN_MINUTES, GRACE_MAX_MINUTES),
        tier = proposal.tier.take(TIER_MAX_LENGTH)
    )
}

object ProposalStatus {
    const val PENDING = "PENDING"
    const val ACCEPTED = "ACCEPTED"
    const val DECLINED = "DECLINED"
}

/**
 * The state rules for a proposal. A request can only be answered once,
 * and only while it is still pending — accepting an already-declined
 * request, or declining twice, is a no-op the repository refuses.
 */
object ProposalTransitions {
    fun canAccept(status: String): Boolean = status == ProposalStatus.PENDING
    fun canDecline(status: String): Boolean = status == ProposalStatus.PENDING
    fun isDecided(status: String): Boolean = status != ProposalStatus.PENDING
}

/**
 * The smallest live status of an envelope, mirrored in Firestore so the
 * buddy's phone can watch it without the advocate's phone. Written by
 * the advocate's app on propose, check-in, extend, close and SOS.
 * [lastKnownLat]/[lastKnownLng] are null unless the envelope is
 * escalating, SOS has fired, or the advocate is sharing live location
 * for a live envelope — never while healthy and not sharing.
 * [advocatePhone] is the advocate's own number from their profile:
 * the accepted buddy reads it from this mirror to call them, so no
 * number is ever invented. It is null until the advocate's app has
 * written it. [trustedContactPhone] is legacy only: a trusted
 * contact's number is no longer shared with the buddy, and every
 * mirror write deletes the field; it is read back solely so mirrors
 * written by older builds still parse.
 */
data class EnvelopeMirror(
    val envelopeId: String,
    val advocateUid: String,
    /** Set when the buddy accepts; null until then. */
    val buddyUid: String? = null,
    /** DRAFT, PROPOSED, LIVE, ESCALATING, CLOSED_SAFE, CLOSED_SOS, EXPIRED. */
    val status: String,
    val lastCheckInAtEpochMillis: Long? = null,
    val nextCheckInDueEpochMillis: Long? = null,
    val sosAtEpochMillis: Long? = null,
    val sosCategory: String? = null,
    val lastKnownLat: Double? = null,
    val lastKnownLng: Double? = null,
    /** True only while advocate explicitly shares; null = status write omits/unknown. */
    val sharingOn: Boolean? = null,
    /** When the shared fix was taken; null when no fix is shared. */
    val locationUpdatedAtEpochMillis: Long? = null,
    /** Fix accuracy in metres; large values mean approximate. */
    val locationAccuracyMeters: Double? = null,
    /** Advocate grace carried on mirror as fallback if proposal predates grace field. */
    val graceMinutes: Int? = null,
    /**
     * Current expected end, so an extension reaches the buddy (the
     * proposal's expectedEnd is the originally accepted one and never
     * moves). Serialised as "expectedEnd" and allowlisted in the
     * Firestore rules. Null on mirrors written before this field
     * existed, or when the writer did not know it.
     */
    val expectedEndEpochMillis: Long? = null,
    /** The advocate's own phone, from their profile. Null when not set. */
    val advocatePhone: String? = null,
    /** Legacy only — never written now; mirror writes delete this field. */
    val trustedContactPhone: String? = null,
    val updatedAtEpochMillis: Long
)

/**
 * Whether the buddy should treat an envelope as a missed check-in.
 * Pure function of the mirror, the current time and the grace the
 * advocate's plan allows. The buddy's phone runs this check on a
 * schedule — it works even when the advocate's phone is dead, as long
 * as the buddy's phone is alive and online.
 */
object MissedCheckIn {
    fun isMissed(mirror: EnvelopeMirror, nowEpochMillis: Long, graceMinutes: Int): Boolean {
        if (mirror.status != "LIVE") return false
        val due = mirror.nextCheckInDueEpochMillis ?: return false
        return nowEpochMillis > due + graceMinutes.coerceAtLeast(0) * 60_000L
    }

    /** Grace from Firestore only: proposal first, then mirror, then default. */
    fun graceFor(proposal: Proposal?, mirror: EnvelopeMirror?): Int =
        proposal?.graceMinutes?.takeIf { it >= 0 }
            ?: mirror?.graceMinutes?.takeIf { it >= 0 }
            ?: DEFAULT_GRACE_MINUTES

    fun isMissed(proposal: Proposal?, mirror: EnvelopeMirror, nowEpochMillis: Long): Boolean =
        isMissed(mirror, nowEpochMillis, graceFor(proposal, mirror))

    /** One missed episode = one next-due value; a new check-in moves it. */
    fun episodeKey(envelopeId: String, mirror: EnvelopeMirror): String? =
        mirror.nextCheckInDueEpochMillis?.let { "$envelopeId:$it" }
}

/** SOS presentation expires with the episode: stale sosAt alone never alerts. */
object SosPresentation {
    fun isActiveSos(mirror: EnvelopeMirror?): Boolean =
        mirror != null && mirror.sosAtEpochMillis != null && mirror.status == "ESCALATING"

    fun isClosedSos(mirror: EnvelopeMirror?): Boolean =
        mirror?.status == "CLOSED_SOS"

    /**
     * SOS location is shown only while ESCALATING. Closing clears
     * the location from the mirror (privacy-correct: a closed
     * envelope carries no coordinates, and the Firestore rules
     * forbid them), so presentation must not promise a CLOSED_SOS
     * location that no longer exists.
     */
    fun shouldShowSosLocation(mirror: EnvelopeMirror?): Boolean =
        isActiveSos(mirror)
}

/**
 * Phone numbers, normalised to one form so the advocate's typed contact
 * and the buddy's own saved number match even when typed differently.
 * Bangladesh numbers become +8801…; anything else keeps its digits
 * with a leading + when the user typed one. Letters, spaces, dashes
 * and brackets are dropped.
 */
object PhoneNormalization {
    fun normalize(raw: String): String {
        val hadPlus = raw.trim().startsWith("+")
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("880") && digits.length == 13 -> "+$digits"
            digits.startsWith("01") && digits.length == 11 -> "+880" + digits.substring(1)
            hadPlus && digits.isNotEmpty() -> "+$digits"
            else -> digits
        }
    }
}
