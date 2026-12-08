package com.barsentinel.domain.profile

/**
 * Plain-language validation for the Profile screen. Pure Kotlin, no
 * Android: every function returns the exact message the screen shows,
 * or null when the value is fine. Practice details are self-declared
 * text — the app never claims they are checked against any register.
 */
object ProfileValidation {

    /** A name is required: buddies and envelopes show it. */
    fun validateDisplayName(raw: String): String? {
        if (raw.isBlank()) return "Add your name."
        if (raw.trim().length > 100) return "That name is too long. Keep it under 100 characters."
        return null
    }

    /**
     * Phone is optional, but when given it must look like a real phone
     * number: digits with an optional leading +, 8–15 digits once
     * spaces and dashes are stripped.
     */
    fun validatePhone(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 8) {
            return "That number looks too short. Check it and try again."
        }
        if (digits.length > 15) {
            return "That number looks too long. Check it and try again."
        }
        return null
    }

    /**
     * Enrolment year is optional. When given it must be four digits
     * between 1950 and 2026.
     */
    fun validateEnrolmentYear(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val year = trimmed.toIntOrNull()
        if (year == null || trimmed.length != 4) {
            return "Enrolment year should be four digits, like 2018."
        }
        if (year < 1950 || year > 2026) {
            return "Enrolment year should be between 1950 and 2026."
        }
        return null
    }

    /** Chamber and practice areas are free text, with a length cap. */
    fun validateFreeText(raw: String, fieldLabel: String): String? {
        if (raw.trim().length > 200) {
            return "That $fieldLabel is too long. Keep it under 200 characters."
        }
        return null
    }

    /**
     * The whole form. Returns the first problem found, in field order,
     * so the screen shows one clear next step at a time.
     */
    fun validateProfile(
        displayName: String,
        phone: String,
        chamber: String,
        practiceAreas: String,
        enrolmentYear: String
    ): String? {
        validateDisplayName(displayName)?.let { return it }
        validatePhone(phone)?.let { return it }
        validateFreeText(chamber, "chamber")?.let { return it }
        validateFreeText(practiceAreas, "practice areas")?.let { return it }
        return validateEnrolmentYear(enrolmentYear)
    }

    /** The stored form of the phone: digits with an optional leading +. */
    fun normalizedPhone(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val digits = trimmed.filter { it.isDigit() }
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }
}
