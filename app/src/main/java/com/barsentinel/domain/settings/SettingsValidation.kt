package com.barsentinel.domain.settings

import com.barsentinel.domain.buddy.PhoneNormalization

/**
 * Why a Settings value was refused, as a code. The domain never emits
 * English: the display layer maps each code to a string resource in the
 * advocate's language (see SettingsValidationError.toUiMessage in
 * ui/Labels.kt).
 */
enum class SettingsValidationError {
    PHONE_MISSING,
    PHONE_HAS_LETTERS,
    PHONE_INVALID,
    PHONE_TOO_SHORT,
    PHONE_TOO_LONG,
    CONTACT_NAME_MISSING,
    CONTACT_NAME_TOO_LONG
}

/**
 * Validation for the Settings screen (spec §11, screen 14). Pure Kotlin,
 * no Android: every function returns the refusal code, or null when the
 * value is fine. A blank own phone number is allowed — it means no buddy
 * request can reach this phone, and the screen says so next to the field.
 */
object SettingsValidation {

    /**
     * The phone-number checks, shared by the own-phone field and
     * contacts. Same rules as the profile phone
     * ([com.barsentinel.domain.profile.ProfileValidation.validatePhone]):
     * digits with an optional leading +, spaces, dashes and
     * parentheses as separators, 8–15 digits. A contact number the
     * profile would refuse must not be accepted here either.
     */
    fun validatePhone(raw: String): SettingsValidationError? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return SettingsValidationError.PHONE_MISSING
        // Letters are refused outright, not silently stripped: a
        // number typed with letters is a typo, and stripping them
        // could leave a different person's number.
        if (trimmed.any { it.isLetter() }) return SettingsValidationError.PHONE_HAS_LETTERS
        if (!trimmed.all { it.isDigit() || it in "+-() " }) {
            return SettingsValidationError.PHONE_INVALID
        }
        if (trimmed.count { it == '+' } > 1 ||
            ('+' in trimmed && !trimmed.startsWith("+"))
        ) {
            return SettingsValidationError.PHONE_INVALID
        }
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 8) return SettingsValidationError.PHONE_TOO_SHORT
        if (digits.length > 15) return SettingsValidationError.PHONE_TOO_LONG
        return null
    }

    /** Blank is allowed: it means no buddy request can reach this phone. */
    fun validateOwnPhone(raw: String): SettingsValidationError? {
        if (raw.isBlank()) return null
        return validatePhone(raw)
    }

    fun validateContactName(name: String): SettingsValidationError? {
        if (name.isBlank()) return SettingsValidationError.CONTACT_NAME_MISSING
        if (name.trim().length > 100) return SettingsValidationError.CONTACT_NAME_TOO_LONG
        return null
    }

    /**
     * Both fields of a trusted contact. Returns the first problem found,
     * name first, so the screen shows one clear next step at a time.
     */
    fun validateContact(name: String, phoneRaw: String): SettingsValidationError? {
        val nameError = validateContactName(name)
        if (nameError != null) return nameError
        return validatePhone(phoneRaw)
    }

    /** The normalised form the app stores and matches buddy requests against. */
    fun normalizedPhone(raw: String): String = PhoneNormalization.normalize(raw)
}
