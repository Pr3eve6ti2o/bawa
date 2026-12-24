package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G31c (U20): the launcher-icon mapping + switching plan.
 * Stored strings round-trip with garbage falling back to the
 * shipped default; the enable plan turns the chosen alias on
 * FIRST, so no prefix of the plan leaves the launcher with
 * zero entries, and the final state has exactly one enabled.
 */
class LauncherIconsTest {

    @Test
    fun storedValuesRoundTrip() {
        for (icon in LauncherIcon.entries) {
            assertEquals(icon, LauncherIcons.fromStored(LauncherIcons.storedValue(icon)))
        }
    }

    @Test
    fun absentOrGarbageStoredValueIsDefault() {
        assertEquals(LauncherIcon.DEFAULT, LauncherIcons.fromStored(null))
        assertEquals(LauncherIcon.DEFAULT, LauncherIcons.fromStored(""))
        assertEquals(LauncherIcon.DEFAULT, LauncherIcons.fromStored("neon"))
        assertEquals(LauncherIcon.DEFAULT, LauncherIcons.fromStored("VIOLET"))
    }

    @Test
    fun aliasNamesAreTheManifestAliases() {
        assertEquals("MainActivityDefault", LauncherIcons.aliasName(LauncherIcon.DEFAULT))
        assertEquals("MainActivityViolet", LauncherIcons.aliasName(LauncherIcon.VIOLET))
        assertEquals("MainActivityMidnight", LauncherIcons.aliasName(LauncherIcon.MIDNIGHT))
    }

    @Test
    fun labelsAreThePickerOptions() {
        assertEquals(
            listOf("Default", "Violet", "Midnight"),
            LauncherIcon.entries.map { LauncherIcons.label(it) },
        )
    }

    @Test
    fun enablePlanEnablesTheChoiceFirst() {
        for (selected in LauncherIcon.entries) {
            val plan = LauncherIcons.enablePlan(selected)
            assertEquals(selected to true, plan.first())
            assertEquals(LauncherIcon.entries.size, plan.size)
        }
    }

    @Test
    fun enablePlanNeverLeavesZeroEnabled() {
        // From every exactly-one-enabled starting state, walk
        // every plan: after each applied op at least one alias
        // is enabled, and the end state is exactly the choice.
        for (start in LauncherIcon.entries) {
            for (selected in LauncherIcon.entries) {
                val enabled = mutableSetOf(start)
                for ((icon, on) in LauncherIcons.enablePlan(selected)) {
                    if (on) enabled.add(icon) else enabled.remove(icon)
                    assertTrue(
                        "plan $start -> $selected left zero enabled at $icon",
                        enabled.isNotEmpty(),
                    )
                }
                assertEquals(setOf(selected), enabled)
            }
        }
    }
}
