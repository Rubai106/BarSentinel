package com.barsentinel.domain.settings

/**
 * SOS confirmation mode (finish-everything build, job-list #6): how the
 * SOS button starts an SOS. Pure Kotlin, no Android, so the stored
 * value is normalised and tested here and [SettingsStore] only persists
 * the result.
 *
 *   "hold" — press and hold the button for 3 seconds (default,
 *   recommended: harder to start by accident).
 *   "tap"  — a single tap starts SOS.
 *
 * The mode only changes the way in. Either way SOS still goes through
 * the device-auth gate, the cancel window, and the same sending — see
 * [com.barsentinel.domain.sos.SosMachine].
 */
object SosConfirmationMode {

    /** Press and hold for 3 seconds. The default. */
    const val HOLD = "hold"

    /** A single tap. */
    const val TAP = "tap"

    /** The default mode, used when nothing is stored yet. */
    const val DEFAULT = HOLD

    /** Anything that is not exactly "tap" is the hold mode. */
    fun normalize(raw: String?): String = if (raw == TAP) TAP else HOLD

    /** True when the stored value means a single tap starts SOS. */
    fun isTap(raw: String?): Boolean = normalize(raw) == TAP
}
