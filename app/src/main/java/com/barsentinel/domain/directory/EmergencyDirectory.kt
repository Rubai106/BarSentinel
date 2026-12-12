package com.barsentinel.domain.directory

/** Groups shown in the emergency resource directory, in display order. */
enum class DirectoryGroup {
    EMERGENCY,
    HELPLINES,
    LEGAL_AID
}

/**
 * One verified number. The display name and description live in string
 * resources keyed by [id]; the number itself is digits, identical in
 * every language, so it stays here in the domain data.
 */
data class DirectoryEntry(
    val id: String,
    val number: String,
    val group: DirectoryGroup
)

/**
 * The emergency resource directory: verified Bangladesh numbers only.
 *
 * Exactly four entries ship. 16430 is deliberately absent — it is dead,
 * replaced in November 2025 — and no unverified number or organisation
 * may be added here. A number joins this list only after verification.
 */
object EmergencyDirectory {

    val entries: List<DirectoryEntry> = listOf(
        // National Emergency Service — police, fire, ambulance.
        // Toll-free, 24/7.
        DirectoryEntry(
            id = "national_emergency",
            number = "999",
            group = DirectoryGroup.EMERGENCY
        ),
        // National Helpline for violence against women and children
        // (Ministry of Women and Children Affairs). Toll-free, 24/7.
        DirectoryEntry(
            id = "women_children_helpline",
            number = "109",
            group = DirectoryGroup.HELPLINES
        ),
        // Child Helpline (Department of Social Services).
        // Toll-free, 24/7.
        DirectoryEntry(
            id = "child_helpline",
            number = "1098",
            group = DirectoryGroup.HELPLINES
        ),
        // Government legal aid helpline (NLASO). Toll-free.
        DirectoryEntry(
            id = "legal_aid_helpline",
            number = "16699",
            group = DirectoryGroup.LEGAL_AID
        )
    )

    /**
     * Entries grouped for display: groups in enum order, entries in
     * list order within each group, no entry dropped or duplicated.
     */
    fun grouped(): Map<DirectoryGroup, List<DirectoryEntry>> =
        DirectoryGroup.entries.associateWith { group ->
            entries.filter { entry -> entry.group == group }
        }
}
