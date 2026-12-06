package com.barsentinel.domain.buddy

/**
 * Buddy proposals and the envelope status mirror (spec §11, screens 6–7).
 *
 * Pure Kotlin: no Android, no Firebase — the state rules here are unit
 * tested in the sandbox, and the Firestore layer only stores what these
 * types allow. Two hard rules shape the model:
 *
 * - No location anywhere while an envelope is healthy. The mirror
 *   carries a last-known location ONLY after SOS or escalation, and
 *   the field is null at every other time.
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
    val tier: String,
    /** PENDING, ACCEPTED, DECLINED. */
    val status: String = ProposalStatus.PENDING,
    val createdAtEpochMillis: Long,
    val decidedAtEpochMillis: Long? = null
)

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
 * escalating or SOS has fired — never while healthy.
 */
data class EnvelopeMirror(
    val envelopeId: String,
    val advocateUid: String,
    /** Set when the buddy accepts; null until then. */
    val buddyUid: String? = null,
    /** LIVE, ESCALATING, CLOSED_SAFE, CLOSED_SOS, EXPIRED. */
    val status: String,
    val lastCheckInAtEpochMillis: Long? = null,
    val nextCheckInDueEpochMillis: Long? = null,
    val sosAtEpochMillis: Long? = null,
    val sosCategory: String? = null,
    val lastKnownLat: Double? = null,
    val lastKnownLng: Double? = null,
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
        return nowEpochMillis > due + graceMinutes * 60_000L
    }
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
