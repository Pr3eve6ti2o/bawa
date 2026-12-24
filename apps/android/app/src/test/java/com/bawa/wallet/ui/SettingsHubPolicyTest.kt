package com.bawa.wallet.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DU-4: the Settings hub's structure, pinned as data — the
 * hub carries every destination the old single scroll did,
 * each sub-screen is reachable from exactly one hub row,
 * and every G27 global-search focus key lands on the
 * sub-screen that now holds its section.
 */
class SettingsHubPolicyTest {

    @Test
    fun hubKeysAreUniqueAndComplete() {
        assertEquals(SettingsHubPolicy.HUB_KEYS.size, SettingsHubPolicy.HUB_KEYS.toSet().size)
        // The destination inventory, before and after: the
        // ten hub rows are the old screen's destinations —
        // accounts, the Dapps routes, contacts, the
        // security group, appearance, currency, networks,
        // price alerts and the API-keys advanced group.
        // S5-3 adaptation (recorded in
        // branches/S5-3-widget-section.md): "gas-tracker"
        // joins the inventory — a Widget-gated destination,
        // rendered only while its feature is enabled.
        // DSGN-205: "paper-sweep" joins under the same rule.
        assertEquals(
            setOf(
                "accounts", "approvals", "discover",
                "contacts", "security", "appearance", "currency",
                "networks", "advanced",
            ),
            SettingsHubPolicy.HUB_KEYS.toSet(),
        )
    }

    @Test
    fun everySubScreenHasExactlyOneHubRow() {
        assertEquals(
            SettingsSubScreen.entries.toSet(),
            SettingsHubPolicy.SUB_SCREENS.values.toSet(),
        )
        assertTrue(SettingsHubPolicy.SUB_SCREENS.keys.all { it in SettingsHubPolicy.HUB_KEYS })
        // The onward-navigation rows are not sub-screens:
        // they leave Settings for an existing overlay.
        // S5-3: gas-tracker navigates onward like alerts.
        for (key in listOf("accounts", "approvals", "discover")) {
            assertNull("$key must navigate onward, not open a sub-screen", SettingsHubPolicy.SUB_SCREENS[key])
        }
    }

    @Test
    fun everyGlobalSearchFocusKeyLands() {
        // The exact set GlobalSearchPolicy's catalogue names
        // (pinned independently by GlobalSearchPolicyTest):
        // a key that resolved nowhere would strand a search
        // deep link on the hub.
        val expected = mapOf(
            "networks" to SettingsSubScreen.NETWORKS,
            "auto-lock" to SettingsSubScreen.SECURITY,
            "privacy" to SettingsSubScreen.SECURITY,
            "appearance" to SettingsSubScreen.APPEARANCE,
            "change-password" to SettingsSubScreen.SECURITY,
            "recovery-phrase" to SettingsSubScreen.SECURITY,
            "address-book" to SettingsSubScreen.CONTACTS,
        )
        assertEquals(expected.keys, SettingsHubPolicy.FOCUS_KEYS)
        for ((key, screen) in expected) {
            assertEquals(key, screen, SettingsHubPolicy.routeForFocus(key))
        }
    }

    @Test
    fun unknownFocusKeysStayOnTheHub() {
        assertNull(SettingsHubPolicy.routeForFocus(null))
        assertNull(SettingsHubPolicy.routeForFocus(""))
        assertNull(SettingsHubPolicy.routeForFocus("not-a-section"))
        // DEEP-FIX (DL-234): "defense" is not a focus key —
        // Defense is a direct ActionRoute, not a section.
        assertNull(SettingsHubPolicy.routeForFocus("defense"))
    }

    @Test
    fun hubDensityCompactOnlyBelowTheThreshold() {
        // UI2-11 (DEEP-UI #4): the threshold itself, the
        // boundary, and the plan's acceptance point — a
        // 640 dp-tall hub viewport must compose at the
        // compact density, or Advanced and Lock sit below
        // the fold. Tall viewports keep the shipped
        // density exactly.
        assertEquals(800.dp, SettingsHubPolicy.COMPACT_BELOW_HEIGHT)
        assertTrue(SettingsHubPolicy.usesCompactDensity(640.dp))
        assertTrue(SettingsHubPolicy.usesCompactDensity(799.dp))
        assertFalse(SettingsHubPolicy.usesCompactDensity(800.dp))
        assertFalse(SettingsHubPolicy.usesCompactDensity(914.dp))
    }

    @Test
    fun hubDensityFitsNineRowsWithoutScrollBand() {
        // Nine hub rows at the 72 dp thumb-row height.
        assertEquals(764.dp, SettingsHubPolicy.shippedDensityNeed(9))
        assertTrue(SettingsHubPolicy.usesCompactDensity(640.dp, 9))
        assertTrue(SettingsHubPolicy.usesCompactDensity(763.dp, 9))
        assertFalse(SettingsHubPolicy.usesCompactDensity(764.dp, 9))
        assertFalse(SettingsHubPolicy.usesCompactDensity(914.dp, 9))
    }

    @Test
    fun hubCompactConstantsStandOnTheTouchFloor() {
        // UI2-11 fix round: the VM probe measured the
        // first build's compact hub at 686 dp against the
        // 640 dp column — the constants below are where
        // the missing ~46 dp came from, pinned so the
        // arithmetic cannot drift back. The row floor is
        // the hard bound: a compact row may approach the
        // 48 dp touch-target minimum but never cross it,
        // and its vertical padding lives inside that
        // height, not on top of it.
        assertEquals(48.dp, SettingsHubPolicy.COMPACT_ROW_MIN_HEIGHT)
        assertTrue(SettingsHubPolicy.COMPACT_ROW_MIN_HEIGHT >= 48.dp)
        assertEquals(2.dp, SettingsHubPolicy.COMPACT_ROW_VERTICAL_PADDING)
        assertEquals(4.dp, SettingsHubPolicy.COMPACT_HEADER_SPACER)
        assertEquals(4.dp, SettingsHubPolicy.COMPACT_LOCK_SPACER)
        assertEquals(4.dp, SettingsHubPolicy.COMPACT_COLUMN_VERTICAL_PADDING)
    }
}
