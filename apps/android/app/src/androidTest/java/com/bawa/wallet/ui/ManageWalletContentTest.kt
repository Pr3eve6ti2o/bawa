package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/**
 * Manage wallet anatomy (16 Dec 2026 reference): search pill
 * filtering live, Total assets with partial honesty, the
 * expandable Bawa wallet group, simple plain-named rows
 * with dust balances and a check disc on the selected account
 * only, watch accounts separate and outside the total, and
 * the pinned Add wallet button. Fixture host only — no vault.
 */
class ManageWalletContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val accounts = listOf(
        AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
        AccountUi(1, "Account 2", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
        AccountUi(2, "Trading", "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"),
    )

    // Account 1 $0.71, Account 2 dust, Trading not loaded:
    // the combined $0.71 is a partial floor, never exact.
    private val netWorth = NetWorthPolicy.Combined(
        rows = listOf(
            NetWorthPolicy.Row(0, "Account 1", accounts[0].address, false, true, BigDecimal("0.71"), 0),
            NetWorthPolicy.Row(1, "Account 2", accounts[1].address, true, true, BigDecimal("0.001"), 0),
            NetWorthPolicy.Row(2, "Trading", accounts[2].address, false, false, null, 0),
        ),
        combinedUsd = BigDecimal("0.711"),
        includedAccounts = 2,
        totalAccounts = 3,
        unpricedHoldings = 0,
        includesCurrentNonEvm = false,
    )

    @Composable
    private fun fixture(
        onSelect: (Int) -> Unit = {},
        onAdd: () -> Unit = {},
        onRename: (Int, String) -> Unit = { _, _ -> },
        onRemoveWatch: (String) -> Unit = {},
    ) {
        BawaWalletTheme {
            Surface(Modifier.size(360.dp, 900.dp)) {
                AccountsContent(
                    accounts = accounts,
                    selectedIndex = 1,
                    onSelect = onSelect,
                    onAdd = onAdd,
                    onRename = onRename,
                    onBack = {},
                    netWorth = netWorth,
                    watchAccounts = listOf(
                        WatchAccountUi(
                            id = "w1",
                            name = "Cold storage",
                            address = "0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe",
                            ensName = null,
                        ),
                    ),
                    onRemoveWatch = onRemoveWatch,
                )
            }
        }
    }

    @Test
    fun anatomyTotalGroupRowsAndSelectedCheck() {
        rule.setContent { fixture() }
        rule.onNodeWithText("Manage wallet").assertIsDisplayed()
        rule.onNodeWithText("Search accounts").assertIsDisplayed() // VA-11
        rule.onNodeWithText("Total assets").assertIsDisplayed()
        // Partial sum reads as a floor, with the pill + count.
        rule.onNodeWithTag("net-worth-figure").assertIsDisplayed()
        // VA-06: the combined figure appears ONCE (Total
        // assets); the group header no longer repeats it.
        assertEquals(1, rule.onAllNodesWithText("≥$0.71").fetchSemanticsNodes().size)
        rule.onNodeWithText("Partial").assertIsDisplayed()
        rule.onNodeWithText("2 of 3 accounts included").assertIsDisplayed()
        // Group header + plain-named rows + dust.
        rule.onNodeWithText("Bawa wallet").assertIsDisplayed()
        rule.onNodeWithText("Account 1").assertIsDisplayed()
        rule.onNodeWithText("$0.71").assertIsDisplayed()
        rule.onNodeWithText("Account 2").assertIsDisplayed()
        rule.onNodeWithText("<$0.01").assertIsDisplayed()
        // Check disc + selected semantics on Account 2 only.
        rule.onNodeWithTag("account-selected-check-1", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("account-row-2").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Trading").assertExists()
        rule.onNodeWithTag("account-selected-check-0", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("account-row-1").assertIsSelected()
        rule.onNodeWithTag("account-row-0").assertIsNotSelected()
        // Watch section separate; its money is not in the total
        // (the figure above is the derived sum alone).
        rule.onNodeWithText("Watch-only accounts", ignoreCase = true).performScrollTo()
        rule.onNodeWithTag("watch-row-w1").assertIsDisplayed()
        rule.onNodeWithText("Add wallet").assertIsDisplayed()
    }

    @Test
    fun searchFiltersLiveAndEmptyStateClears() {
        rule.setContent { fixture() }
        rule.onNodeWithTag("accounts-search").performTextInput("trad")
        rule.onNodeWithText("Trading").assertIsDisplayed()
        rule.onNodeWithText("Account 1").assertDoesNotExist()
        rule.onNodeWithText("Cold storage").assertDoesNotExist()

        rule.onNodeWithTag("accounts-search").performTextInput("zzz")
        rule.onNodeWithTag("accounts-search-empty").assertIsDisplayed()
        rule.onNodeWithText("No accounts match.").assertIsDisplayed()
        rule.onNodeWithTag("accounts-search-clear").performClick()
        rule.onNodeWithText("Account 1").assertIsDisplayed()
    }

    @Test
    fun searchMatchesByAddress() {
        rule.setContent { fixture() }
        rule.onNodeWithTag("accounts-search").performTextInput("f278cf")
        rule.onNodeWithText("Account 1").assertIsDisplayed()
        rule.onNodeWithText("Account 2").assertDoesNotExist()
    }

    @Test
    fun groupCollapsesAndSearchOverridesCollapse() {
        rule.setContent { fixture() }
        rule.onNodeWithTag("accounts-group-header").performClick()
        rule.onNodeWithText("Account 1").assertDoesNotExist()
        // Searching shows matches even while collapsed…
        rule.onNodeWithTag("accounts-search").performTextInput("trad")
        rule.onNodeWithText("Trading").assertIsDisplayed()
        // …and clearing restores the collapsed state.
        rule.onNodeWithContentDescription("Clear search").performClick()
        rule.onNodeWithText("Account 1").assertDoesNotExist()
        rule.onNodeWithTag("accounts-group-header").performClick()
        rule.onNodeWithText("Account 1").assertIsDisplayed()
    }

    @Test
    fun rowTapSwitchesAndAddWalletFires() {
        var selected = -1
        var adds = 0
        rule.setContent { fixture(onSelect = { selected = it }, onAdd = { adds++ }) }
        rule.onNodeWithTag("account-row-0").performClick()
        assertEquals(0, selected)
        rule.onNodeWithTag("account-add").performClick()
        assertEquals(1, adds)
    }

    @Test
    fun renameAndWatchRemoveStayReachable() {
        var renamed: Pair<Int, String>? = null
        var removed: String? = null
        rule.setContent {
            fixture(
                onRename = { index, name -> renamed = index to name },
                onRemoveWatch = { removed = it },
            )
        }
        // Connect3h (overrides VA-09): rename has a visible
        // overflow door; long-press + semantics action stay.
        rule.onNodeWithTag("account-overflow-0").assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("account-rename-0").assertIsDisplayed().performClick()
        rule.onNodeWithTag("account-rename-field").assertIsDisplayed()
        rule.onNodeWithTag("account-rename-save").performClick()
        assertEquals(0 to "Account 1", renamed)

        rule.onNodeWithTag("watch-overflow-w1").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("watch-remove-w1").assertIsDisplayed().performClick()
        // Two-tap confirm: first tap arms, second removes.
        rule.waitForIdle()
        rule.onNodeWithTag("watch-remove-w1").performClick()
        assertEquals("w1", removed)
    }
}
