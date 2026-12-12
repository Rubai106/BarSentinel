package com.barsentinel.domain.directory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Emergency directory tests. Pure Kotlin, no Android. The directory
 * ships verified numbers only, so the exact set is pinned here: adding
 * or changing a number must fail this suite until it is re-verified.
 */
class EmergencyDirectoryTest {

    @Test
    fun shipsExactlyTheFourVerifiedNumbers() {
        assertEquals(4, EmergencyDirectory.entries.size)
        assertEquals(
            listOf("999", "109", "1098", "16699"),
            EmergencyDirectory.entries.map { entry -> entry.number }
        )
    }

    @Test
    fun deadNumber16430IsAbsent() {
        // 16430 died and was replaced in November 2025; it must never ship.
        assertFalse(
            EmergencyDirectory.entries.any { entry -> entry.number == "16430" }
        )
    }

    @Test
    fun numbersAreDigitsOnly() {
        EmergencyDirectory.entries.forEach { entry ->
            assertTrue(
                "number ${entry.number} must be digits only",
                entry.number.isNotEmpty() && entry.number.all { char -> char.isDigit() }
            )
        }
    }

    @Test
    fun numbersAndIdsAreUnique() {
        val numbers = EmergencyDirectory.entries.map { entry -> entry.number }
        assertEquals(numbers.size, numbers.toSet().size)
        val ids = EmergencyDirectory.entries.map { entry -> entry.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun everyGroupIsNonEmpty() {
        val grouped = EmergencyDirectory.grouped()
        assertEquals(DirectoryGroup.entries.toSet(), grouped.keys)
        grouped.forEach { (group, groupEntries) ->
            assertTrue("group $group must not be empty", groupEntries.isNotEmpty())
        }
    }

    @Test
    fun groupedPreservesAllEntriesInOrder() {
        val flattened = EmergencyDirectory.grouped().values.flatten()
        assertEquals(EmergencyDirectory.entries, flattened)
    }

    @Test
    fun entriesSitInTheirVerifiedGroups() {
        val byNumber = EmergencyDirectory.entries.associateBy { entry -> entry.number }
        assertEquals(DirectoryGroup.EMERGENCY, byNumber.getValue("999").group)
        assertEquals(DirectoryGroup.HELPLINES, byNumber.getValue("109").group)
        assertEquals(DirectoryGroup.HELPLINES, byNumber.getValue("1098").group)
        assertEquals(DirectoryGroup.LEGAL_AID, byNumber.getValue("16699").group)
    }
}
