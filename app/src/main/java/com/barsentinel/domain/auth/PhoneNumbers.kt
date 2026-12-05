package com.barsentinel.domain.auth

/**
 * Phone number handling (pure Kotlin, unit-tested). BarSentinel's advocates
 * are in Bangladesh, so Bangladeshi mobile numbers are the first-class
 * input: `01XXXXXXXXX`, `8801XXXXXXXXX` and `+8801XXXXXXXXX` all normalize
 * to E.164 (`+8801XXXXXXXXX`). Any other already-valid E.164 number passes
 * through unchanged, so the same code works for a non-Bangladeshi number
 * without a special case.
 */
object PhoneNumbers {

    private val E164_PATTERN = Regex("^\\+[1-9]\\d{9,14}$")
    private val BANGLADESH_MOBILE = Regex("^\\+8801[3-9]\\d{8}$")

    /**
     * Normalizes raw input to E.164, or null when the input cannot be
     * understood as a phone number. Spaces, dashes and brackets are
     * ignored. Returns null for empty input, letters, or numbers that are
     * too short to be a real mobile number.
     */
    fun normalizeToE164(raw: String): String? {
        val cleaned = raw.trim().replace(Regex("[\\s\\-()]"), "")
        if (cleaned.isEmpty()) return null
        val candidate = when {
            cleaned.startsWith("+") -> cleaned
            cleaned.startsWith("8801") -> "+$cleaned"
            cleaned.startsWith("01") && cleaned.length == 11 -> "+880${cleaned.substring(1)}"
            else -> return null
        }
        if (!E164_PATTERN.matches(candidate)) return null
        if (!candidate.all { it == '+' || it.isDigit() }) return null
        return candidate
    }

    /** True when the value is a well-formed E.164 number. */
    fun isValidE164(value: String): Boolean = E164_PATTERN.matches(value)

    /** True when the number is a Bangladeshi mobile in E.164 form. */
    fun isBangladeshiMobile(value: String): Boolean = BANGLADESH_MOBILE.matches(value)
}
