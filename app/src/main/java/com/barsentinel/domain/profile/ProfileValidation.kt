package com.barsentinel.domain.profile

import java.time.Year

/**
 * Why a Profile value was refused, as a code. The domain never emits
 * English: the display layer maps each code to a string resource in the
 * advocate's language (see ProfileValidationError.toUiMessage in
 * ui/Labels.kt).
 */
enum class ProfileValidationError {
    NAME_MISSING,
    NAME_TOO_LONG,
    PHONE_TOO_SHORT,
    PHONE_TOO_LONG,
    PHONE_INVALID,
    YEAR_NOT_FOUR_DIGITS,
    YEAR_OUT_OF_RANGE,
    CHAMBER_TOO_LONG,
    PRACTICE_AREAS_TOO_LONG
}

/** The free-text profile fields, each with its own refusal wording. */
enum class ProfileTextField(val tooLongError: ProfileValidationError) {
    CHAMBER(ProfileValidationError.CHAMBER_TOO_LONG),
    PRACTICE_AREAS(ProfileValidationError.PRACTICE_AREAS_TOO_LONG)
}

/**
 * Validation for the Profile screen. Pure Kotlin, no Android: every
 * function returns the refusal code, or null when the value is fine.
 * Practice details are self-declared text — the app never claims they are
 * checked against any register.
 */
object ProfileValidation {

    /** A name is required: buddies and envelopes show it. */
    fun validateDisplayName(raw: String): ProfileValidationError? {
        if (raw.isBlank()) return ProfileValidationError.NAME_MISSING
        if (raw.trim().length > 100) return ProfileValidationError.NAME_TOO_LONG
        return null
    }

    /**
     * Phone is optional, but when given it must look like a real phone
     * number: digits with an optional leading +, spaces, dashes and
     * parentheses as separators, 8–15 digits in all. Letters and any
     * other symbols are refused here in the domain, not left to the
     * screen to catch.
     */
    fun validatePhone(raw: String): ProfileValidationError? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (!trimmed.all { it.isDigit() || it in "+-() " }) {
            return ProfileValidationError.PHONE_INVALID
        }
        if (trimmed.count { it == '+' } > 1 ||
            ('+' in trimmed && !trimmed.startsWith("+"))
        ) {
            return ProfileValidationError.PHONE_INVALID
        }
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 8) return ProfileValidationError.PHONE_TOO_SHORT
        if (digits.length > 15) return ProfileValidationError.PHONE_TOO_LONG
        return null
    }

    /**
     * Enrolment year is optional. When given it must be four digits
     * between 1950 and the current year.
     */
    fun validateEnrolmentYear(raw: String): ProfileValidationError? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val year = trimmed.toIntOrNull()
        if (year == null || trimmed.length != 4) {
            return ProfileValidationError.YEAR_NOT_FOUR_DIGITS
        }
        if (year < 1950 || year > Year.now().value) {
            return ProfileValidationError.YEAR_OUT_OF_RANGE
        }
        return null
    }

    /** Chamber and practice areas are free text, with a length cap. */
    fun validateFreeText(raw: String, field: ProfileTextField): ProfileValidationError? {
        if (raw.trim().length > 200) return field.tooLongError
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
    ): ProfileValidationError? {
        validateDisplayName(displayName)?.let { return it }
        validatePhone(phone)?.let { return it }
        validateFreeText(chamber, ProfileTextField.CHAMBER)?.let { return it }
        validateFreeText(practiceAreas, ProfileTextField.PRACTICE_AREAS)?.let { return it }
        return validateEnrolmentYear(enrolmentYear)
    }
}
