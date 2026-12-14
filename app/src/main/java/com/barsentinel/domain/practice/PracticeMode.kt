package com.barsentinel.domain.practice

import com.barsentinel.domain.buddy.PhoneNormalization
import com.barsentinel.domain.sos.SosRecipient
import com.barsentinel.domain.envelope.EnvelopeLifecycle

/**
 * Practice mode: the full plan flow on one account, honest by
 * construction. A practice plan is a real compiled plan (real wizard,
 * real precautions, real lifecycle) whose buddy is a sentinel, not a
 * person: [BUDDY_ID] is stored as the envelope's buddyId and as the
 * acceptance row's buddyId, and nothing about a practice plan ever
 * leaves the phone.
 *
 * Separation rules, enforced by the callers through this object:
 * - No Firestore proposal, mirror or location sharing for a practice
 *   plan ([usesFirestore] is false), so the Buddy tab — which reads
 *   Firestore proposals only — never sees one, and no missed-check-in
 *   alert can fire for one.
 * - A practice acceptance satisfies Required buddy precautions for a
 *   practice plan only; it can never count for a real plan, and a real
 *   acceptance can never count for a practice plan.
 * - A practice SOS texts only the advocate's own number, or nobody
 *   when no own number is set — never the buddy or trusted contacts.
 *
 * Pure Kotlin — no Android or Room imports — so the rules run as
 * plain unit tests, the same way EnvelopeLifecycle does.
 */
object PracticeMode {

    /** Sentinel buddy id for practice plans. Never a contact id or a uid. */
    const val BUDDY_ID = "practice-buddy"

    /** How long the visible "waiting" state lasts before the practice buddy accepts. */
    const val ACCEPT_DELAY_MILLIS = 5_000L

    fun isPracticeBuddy(buddyId: String?): Boolean = buddyId == BUDDY_ID

    /**
     * Firestore is for real buddies only: proposals, status mirrors and
     * live-location sharing are all skipped for a practice plan.
     */
    fun usesFirestore(isPractice: Boolean): Boolean = !isPractice

    /**
     * A practice plan can be sent to the practice buddy while it is a
     * draft or proposed, has not already been accepted, and is not
     * already waiting. Re-sending after leaving the screen mid-wait is
     * allowed: the plan is PROPOSED with no acceptance, so the send
     * door is simply offered again.
     */
    fun canSendToPracticeBuddy(
        isPractice: Boolean,
        status: String,
        hasPracticeAcceptance: Boolean,
        waiting: Boolean
    ): Boolean = isPractice && !hasPracticeAcceptance && !waiting &&
        (status == EnvelopeLifecycle.DRAFT || status == EnvelopeLifecycle.PROPOSED)

    /**
     * True only for the practice buddy's own acceptance of a practice
     * plan. The sentinel must match on both sides, so a practice row
     * can never be read as a real buddy's decision (or the reverse).
     */
    fun isPracticeAcceptance(
        isPractice: Boolean,
        envelopeBuddyId: String?,
        acceptanceBuddyId: String?,
        decision: String
    ): Boolean = isPractice &&
        isPracticeBuddy(envelopeBuddyId) &&
        isPracticeBuddy(acceptanceBuddyId) &&
        decision == "ACCEPTED"

    /**
     * Whether Required buddy precautions are satisfied. Practice and
     * real acceptances are kept apart: each counts only for its own
     * kind of plan.
     */
    fun requiredAcceptanceSatisfied(
        isPractice: Boolean,
        hasPracticeAcceptance: Boolean,
        hasRealAcceptance: Boolean
    ): Boolean = if (isPractice) hasPracticeAcceptance else hasRealAcceptance

    /**
     * R-05's designated second contact is a real person watching a
     * real plan; a practice plan needs nobody designated, so the
     * wizard and go-live never block a practice run on one. The
     * precaution itself is still compiled and shown.
     */
    fun secondContactRequired(
        isPractice: Boolean,
        hasSecondContactRule: Boolean,
        secondContactDesignated: Boolean
    ): Boolean = !isPractice && hasSecondContactRule && !secondContactDesignated

    /**
     * SOS recipients. A real plan keeps its resolved buddy + trusted
     * contacts exactly as they are. A practice plan texts only the
     * advocate's own number (normalised, and only when it is a
     * plausible phone number), or nobody at all — the real recipients
     * are dropped, never merged in.
     */
    fun sosRecipients(
        isPractice: Boolean,
        ownName: String,
        ownPhone: String?,
        realRecipients: List<SosRecipient>
    ): List<SosRecipient> {
        if (!isPractice) return realRecipients
        val normalized = ownPhone?.let { PhoneNormalization.normalize(it) }.orEmpty()
        val digits = normalized.filter { it.isDigit() }
        if (digits.length !in 10..15) return emptyList()
        return listOf(SosRecipient(name = ownName, phoneNormalized = normalized))
    }

    /**
     * A practice SOS may arm with zero recipients (no own number set):
     * recording, the cancel window and the timeline record still run,
     * and the screen says plainly that no text will be sent. A real
     * SOS still needs someone to text.
     */
    fun canArmSos(isPractice: Boolean, recipientCount: Int): Boolean =
        isPractice || recipientCount > 0


    /**
     * Real SOS recipients, validated: normalised numbers with 10-15
     * digits only, de-duplicated, and never the advocate's own number
     * (texting yourself is not an alert). Applied when the count is
     * shown and again at send time, so the two can never disagree.
     */
    fun validRealRecipients(
        recipients: List<SosRecipient>,
        ownPhone: String?
    ): List<SosRecipient> {
        val ownNormalized = ownPhone
            ?.let { PhoneNormalization.normalize(it) }
            ?.takeIf { it.isNotBlank() }
        val seen = mutableSetOf<String>()
        return recipients.mapNotNull { recipient ->
            val normalized = PhoneNormalization.normalize(recipient.phoneNormalized)
            val digits = normalized.filter { it.isDigit() }
            if (digits.length !in 10..15) return@mapNotNull null
            if (normalized == ownNormalized) return@mapNotNull null
            if (!seen.add(normalized)) return@mapNotNull null
            SosRecipient(name = recipient.name, phoneNormalized = normalized)
        }
    }

    /**
     * Every Room table a practice-plan delete removes rows from, in
     * delete order (children before the envelope rows themselves).
     * Timeline events go too: a practice chain is the advocate's own
     * rehearsal record, and leaving its events orphaned would keep a
     * chain whose envelope no longer exists. The chain-head anchor for
     * the envelope is cleared with them. Evidence files named by the
     * deleted evidence rows are deleted from disk by the caller.
     */
    val DELETE_TABLES: List<String> = listOf(
        "timeline_events",
        "compiler_inputs",
        "precautions",
        "acceptances",
        "check_ins",
        "outbox_messages",
        "evidence_items",
        "incident_records",
        "envelopes"
    )
}
