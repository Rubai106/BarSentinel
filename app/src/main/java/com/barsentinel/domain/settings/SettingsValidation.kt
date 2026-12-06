package com.barsentinel.domain.settings

import com.barsentinel.domain.buddy.PhoneNormalization

/**
 * Plain-language validation for the Settings screen (spec §11, screen 14).
 * Pure Kotlin, no Android: every function returns the exact message the
 * screen shows, or null when the value is fine. A blank own phone number
 * is allowed — it means no buddy request can reach this phone, and the
 * screen says so next to the field.
 */
object SettingsValidation {

    /** The phone-number checks, shared by the own-phone field and contacts. */
    fun validatePhone(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return "Add a phone number."
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 7) {
            return "That number looks too short. Check it and try again."
        }
        if (digits.length > 15) {
            return "That number looks too long. Check it and try again."
        }
        return null
    }

    /** Blank is allowed: it means no buddy request can reach this phone. */
    fun validateOwnPhone(raw: String): String? {
        if (raw.isBlank()) return null
        return validatePhone(raw)
    }

    fun validateContactName(name: String): String? {
        if (name.isBlank()) return "Add a name for this contact."
        if (name.trim().length > 100) return "That name is too long. Keep it under 100 characters."
        return null
    }

    /**
     * Both fields of a trusted contact. Returns the first problem found,
     * name first, so the screen shows one clear next step at a time.
     */
    fun validateContact(name: String, phoneRaw: String): String? {
        val nameError = validateContactName(name)
        if (nameError != null) return nameError
        return validatePhone(phoneRaw)
    }

    /** The normalised form the app stores and matches buddy requests against. */
    fun normalizedPhone(raw: String): String = PhoneNormalization.normalize(raw)
}
