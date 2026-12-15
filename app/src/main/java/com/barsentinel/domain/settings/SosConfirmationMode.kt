package com.barsentinel.domain.settings

/**
 * SOS confirmation mode (finish-everything build, job-list #6): how the
 * SOS button starts an SOS. Pure Kotlin, no Android, so the stored
 * value is normalised and tested here and [SettingsStore] only persists
 * the result.
 *
 *   "hold" — press and hold the button for 3 seconds (
 *   recommended: harder to start by accident).
 *   "tap"  — a single tap starts SOS (default; countdown still cancels).
 *
 * The mode only changes the way in. Either way SOS still goes through
 * the device-auth gate, the cancel window, and the same sending — see
 * [com.barsentinel.domain.sos.SosMachine].
 */
object SosConfirmationMode {

    /** Press and hold for 3 seconds. */
    const val HOLD = "hold"

    /** A single tap. The default. */
    const val TAP = "tap"

    /** The default mode, used when nothing is stored yet. */
    const val DEFAULT = TAP

    /** Explicit "hold" stays hold; unset/unknown falls back to tap. */
    fun normalize(raw: String?): String = if (raw == HOLD) HOLD else TAP

    /** True when the stored value means a single tap starts SOS. */
    fun isTap(raw: String?): Boolean = normalize(raw) == TAP
}
