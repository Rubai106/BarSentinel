package com.barsentinel.domain.practice

import com.barsentinel.domain.envelope.EnvelopeLifecycle
import com.barsentinel.domain.sos.SosRecipient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Practice mode separation: the practice buddy is a sentinel, never a
 * person; practice acceptance counts only for practice plans; a
 * practice SOS texts only the advocate's own number or nobody; and
 * nothing practice-shaped touches Firestore.
 */
class PracticeModeTest {

    @Test
    fun sentinelBuddyIsRecognisedAndNothingElseIs() {
        assertTrue(PracticeMode.isPracticeBuddy(PracticeMode.BUDDY_ID))
        assertTrue(PracticeMode.isPracticeBuddy("practice-buddy"))
        assertFalse(PracticeMode.isPracticeBuddy("contact-1"))
        assertFalse(PracticeMode.isPracticeBuddy(null))
        assertFalse(PracticeMode.isPracticeBuddy(""))
    }

    @Test
    fun practiceNeverUsesFirestore() {
        assertFalse(PracticeMode.usesFirestore(isPractice = true))
        assertTrue(PracticeMode.usesFirestore(isPractice = false))
    }

    @Test
    fun canSendOnlyPracticeDraftOrProposedNotAcceptedNotWaiting() {
        assertTrue(
            PracticeMode.canSendToPracticeBuddy(
                true, EnvelopeLifecycle.DRAFT,
                hasPracticeAcceptance = false, waiting = false
            )
        )
        // Re-send after leaving mid-wait: proposed, no acceptance yet.
        assertTrue(
            PracticeMode.canSendToPracticeBuddy(
                true, EnvelopeLifecycle.PROPOSED,
                hasPracticeAcceptance = false, waiting = false
            )
        )
        assertFalse(
            PracticeMode.canSendToPracticeBuddy(
                false, EnvelopeLifecycle.DRAFT,
                hasPracticeAcceptance = false, waiting = false
            )
        )
        assertFalse(
            PracticeMode.canSendToPracticeBuddy(
                true, EnvelopeLifecycle.LIVE,
                hasPracticeAcceptance = false, waiting = false
            )
        )
        assertFalse(
            PracticeMode.canSendToPracticeBuddy(
                true, EnvelopeLifecycle.PROPOSED,
                hasPracticeAcceptance = true, waiting = false
            )
        )
        assertFalse(
            PracticeMode.canSendToPracticeBuddy(
                true, EnvelopeLifecycle.PROPOSED,
                hasPracticeAcceptance = false, waiting = true
            )
        )
        assertFalse(
            PracticeMode.canSendToPracticeBuddy(
                true, EnvelopeLifecycle.CLOSED_SAFE,
                hasPracticeAcceptance = false, waiting = false
            )
        )
    }

    @Test
    fun practiceAcceptanceNeedsSentinelOnBothSides() {
        assertTrue(
            PracticeMode.isPracticeAcceptance(
                isPractice = true,
                envelopeBuddyId = PracticeMode.BUDDY_ID,
                acceptanceBuddyId = PracticeMode.BUDDY_ID,
                decision = "ACCEPTED"
            )
        )
        // A real buddy's acceptance never counts for a practice plan.
        assertFalse(
            PracticeMode.isPracticeAcceptance(
                isPractice = true,
                envelopeBuddyId = PracticeMode.BUDDY_ID,
                acceptanceBuddyId = "buddy-uid-1",
                decision = "ACCEPTED"
            )
        )
        // The practice row never counts for a real plan.
        assertFalse(
            PracticeMode.isPracticeAcceptance(
                isPractice = false,
                envelopeBuddyId = "contact-1",
                acceptanceBuddyId = PracticeMode.BUDDY_ID,
                decision = "ACCEPTED"
            )
        )
        assertFalse(
            PracticeMode.isPracticeAcceptance(
                isPractice = true,
                envelopeBuddyId = PracticeMode.BUDDY_ID,
                acceptanceBuddyId = PracticeMode.BUDDY_ID,
                decision = "DECLINED"
            )
        )
    }

    @Test
    fun requiredAcceptanceKeepsPracticeAndRealApart() {
        assertTrue(
            PracticeMode.requiredAcceptanceSatisfied(
                isPractice = true,
                hasPracticeAcceptance = true,
                hasRealAcceptance = false
            )
        )
        assertFalse(
            PracticeMode.requiredAcceptanceSatisfied(
                isPractice = true,
                hasPracticeAcceptance = false,
                hasRealAcceptance = true
            )
        )
        assertTrue(
            PracticeMode.requiredAcceptanceSatisfied(
                isPractice = false,
                hasPracticeAcceptance = false,
                hasRealAcceptance = true
            )
        )
        assertFalse(
            PracticeMode.requiredAcceptanceSatisfied(
                isPractice = false,
                hasPracticeAcceptance = true,
                hasRealAcceptance = false
            )
        )
    }

    @Test
    fun secondContactOnlyRequiredForRealPlans() {
        assertFalse(
            PracticeMode.secondContactRequired(
                isPractice = true,
                hasSecondContactRule = true,
                secondContactDesignated = false
            )
        )
        assertTrue(
            PracticeMode.secondContactRequired(
                isPractice = false,
                hasSecondContactRule = true,
                secondContactDesignated = false
            )
        )
        assertFalse(
            PracticeMode.secondContactRequired(
                isPractice = false,
                hasSecondContactRule = true,
                secondContactDesignated = true
            )
        )
        assertFalse(
            PracticeMode.secondContactRequired(
                isPractice = false,
                hasSecondContactRule = false,
                secondContactDesignated = false
            )
        )
    }

    @Test
    fun practiceSosTextsOnlyOwnNumber() {
        val real = listOf(
            SosRecipient("Buddy", "+8801700000001"),
            SosRecipient("Trusted", "+8801700000002")
        )
        val recipients = PracticeMode.sosRecipients(
            isPractice = true,
            ownName = "Advocate",
            ownPhone = "01700-000003",
            realRecipients = real
        )
        assertEquals(1, recipients.size)
        assertEquals("Advocate", recipients.single().name)
        // Normalised, and neither real number is present.
        assertTrue(recipients.single().phoneNormalized.endsWith("1700000003"))
        assertFalse(
            recipients.any { it.phoneNormalized.endsWith("1700000001") }
        )
        assertFalse(
            recipients.any { it.phoneNormalized.endsWith("1700000002") }
        )
    }

    @Test
    fun practiceSosWithNoOwnNumberTextsNobody() {
        val real = listOf(SosRecipient("Buddy", "+8801700000001"))
        for (own in listOf(null, "", "  ", "12345", "not a number")) {
            assertTrue(
                PracticeMode.sosRecipients(
                    isPractice = true,
                    ownName = "Advocate",
                    ownPhone = own,
                    realRecipients = real
                ).isEmpty()
            )
        }
    }

    @Test
    fun realSosRecipientsUnchanged() {
        val real = listOf(
            SosRecipient("Buddy", "+8801700000001"),
            SosRecipient("Trusted", "+8801700000002")
        )
        assertEquals(
            real,
            PracticeMode.sosRecipients(
                isPractice = false,
                ownName = "Advocate",
                ownPhone = "+8801700000003",
                realRecipients = real
            )
        )
    }

    @Test
    fun practiceSosArmsWithZeroRecipientsRealDoesNot() {
        assertTrue(PracticeMode.canArmSos(isPractice = true, recipientCount = 0))
        assertTrue(PracticeMode.canArmSos(isPractice = true, recipientCount = 1))
        assertFalse(PracticeMode.canArmSos(isPractice = false, recipientCount = 0))
        assertTrue(PracticeMode.canArmSos(isPractice = false, recipientCount = 2))
    }

    @Test
    fun deleteCascadeCoversEveryPlanTableChildrenFirst() {
        assertEquals(
            listOf(
                "timeline_events",
                "compiler_inputs",
                "precautions",
                "acceptances",
                "check_ins",
                "outbox_messages",
                "evidence_items",
                "incident_records",
                "envelopes"
            ),
            PracticeMode.DELETE_TABLES
        )
    }

    @Test
    fun acceptDelayIsVisibleButShort() {
        assertEquals(5_000L, PracticeMode.ACCEPT_DELAY_MILLIS)
    }
}
