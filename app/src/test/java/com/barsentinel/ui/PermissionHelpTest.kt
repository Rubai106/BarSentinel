package com.barsentinel.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Allow-tap decision: dialog while Android will show one, app
 * Settings once permanently denied. Pure logic — the Android side
 * (asked-before flag, rationale, Settings intent) feeds these three
 * booleans in.
 */
class PermissionHelpTest {

    @Test
    fun grantedIsAlwaysANoOp() {
        for (asked in listOf(false, true)) {
            for (rationale in listOf(false, true)) {
                assertEquals(
                    PermissionAction.ALREADY_GRANTED,
                    PermissionHelp.action(
                        granted = true,
                        askedBefore = asked,
                        shouldShowRationale = rationale
                    )
                )
            }
        }
    }

    @Test
    fun neverAskedShowsTheDialog() {
        // Rationale is false before the first ask; that must not be
        // mistaken for a permanent denial.
        assertEquals(
            PermissionAction.REQUEST_DIALOG,
            PermissionHelp.action(
                granted = false,
                askedBefore = false,
                shouldShowRationale = false
            )
        )
        assertEquals(
            PermissionAction.REQUEST_DIALOG,
            PermissionHelp.action(
                granted = false,
                askedBefore = false,
                shouldShowRationale = true
            )
        )
    }

    @Test
    fun askedAndRationaleShowsTheDialogAgain() {
        // Soft denial: Android will still show the dialog.
        assertEquals(
            PermissionAction.REQUEST_DIALOG,
            PermissionHelp.action(
                granted = false,
                askedBefore = true,
                shouldShowRationale = true
            )
        )
    }

    @Test
    fun askedWithoutRationaleOpensSettings() {
        // Permanent denial: Android suppresses the dialog, so an
        // Allow tap that launched it would do nothing at all.
        assertEquals(
            PermissionAction.OPEN_SETTINGS,
            PermissionHelp.action(
                granted = false,
                askedBefore = true,
                shouldShowRationale = false
            )
        )
    }
}
