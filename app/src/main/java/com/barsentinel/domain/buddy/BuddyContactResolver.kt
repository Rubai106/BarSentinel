package com.barsentinel.domain.buddy

/**
 * Which Call / Message buttons the Buddy Watching screen may offer.
 *
 * Pure Kotlin: no Android, no Firebase — the rules here are unit tested
 * in the sandbox, and the UI only dials or texts the numbers this
 * resolver hands it.
 *
 * The two buttons reach two different people, each from a number the
 * user typed themselves:
 *
 * - Call reaches the advocate, on the phone from their profile
 *   (mirrored in Firestore `users/{uid}`, field `phone`).
 * - Message reaches the advocate's trusted contact, on the number
 *   stored for that contact in Room.
 *
 * A button is enabled only when its own real number exists. A missing
 * or blank number disables its button — never a made-up number, never
 * a guess, never the other person's number.
 */
data class BuddyContactAvailability(
    /** The advocate's phone, or null when none is saved. */
    val callPhone: String? = null,
    /** The trusted contact's phone, or null when none is saved. */
    val messagePhone: String? = null
) {
    val canCall: Boolean get() = callPhone != null
    val canMessage: Boolean get() = messagePhone != null
}

object BuddyContactResolver {

    /**
     * Decides which buttons are enabled. Blank numbers count as
     * missing. The numbers returned are exactly the numbers passed in —
     * this function never invents, normalises or substitutes a number.
     */
    fun resolve(
        advocatePhone: String?,
        trustedContactPhone: String?
    ): BuddyContactAvailability = BuddyContactAvailability(
        callPhone = advocatePhone?.takeIf { it.isNotBlank() },
        messagePhone = trustedContactPhone?.takeIf { it.isNotBlank() }
    )
}
