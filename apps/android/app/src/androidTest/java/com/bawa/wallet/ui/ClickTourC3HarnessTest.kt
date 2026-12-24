package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.AddressBlock
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * ClickTour Phase C3 harness: watch arrow reversible,
 * Remove wallet dialog (selected + last-account), approvals
 * chain selector sheet, address-sheet top Close (ready-sheet
 * component, PB-04).
 */
class ClickTourC3HarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private val addr1 = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val addr2 = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"

    @Test
    fun watchArrowTogglesBothWaysAndRemoveDialog() {
        var removed: Int? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 800.dp)) {
                    AccountsContent(
                        accounts = listOf(
                            AccountUi(0, "Account 1", addr1),
                            AccountUi(2, "Account 3", addr2),
                        ),
                        selectedIndex = 0,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                        watchAccounts = listOf(
                            WatchAccountUi(
                                addr2.lowercase(), "Watch 1", addr2, null,
                            ),
                        ),
                        onRemoveAccount = { removed = it; true },
                        backupDeferred = true,
                    )
                }
            }
        }
        // Expanded by default with accounts; tap collapses
        // to the count row, tap again re-expands.
        rule.onNodeWithText("View only — can't send.")
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("accounts-watch-toggle")
            .performScrollTo().performClick()
        rule.onNodeWithText("Watch-only accounts · 1")
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("accounts-watch-toggle")
            .performScrollTo().performClick()
        rule.onNodeWithText("View only — can't send.")
            .performScrollTo().assertIsDisplayed()

        // Three-dot: Rename + Remove wallet; dialog warns
        // (selected + backup unfinished), confirm removes.
        rule.onNodeWithTag("account-overflow-0").performScrollTo()
            .performClick()
        rule.onNodeWithTag("account-rename-0").assertIsDisplayed()
        rule.onNodeWithTag("account-remove-0").performClick()
        rule.onNodeWithText("Remove Account 1?").assertIsDisplayed()
        rule.onNodeWithText(
            "You're using this account now. You'll switch to " +
                "your first remaining account.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Your backup isn't finished. Without your recovery " +
                "phrase, this account can't come back.",
        ).assertIsDisplayed()
        rule.onNodeWithTag("account-remove-confirm").performClick()
        assertEquals(0, removed)
    }

    @Test
    fun removeLastAccountExplains() {
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 800.dp)) {
                    AccountsContent(
                        accounts = listOf(AccountUi(0, "Account 1", addr1)),
                        selectedIndex = 0,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("account-overflow-0").performClick()
        rule.onNodeWithTag("account-remove-0").performClick()
        rule.onNodeWithText(
            "This is your only account here, so it can't be " +
                "removed. Add another account first.",
        ).assertIsDisplayed()
        rule.onNodeWithTag("account-remove-cancel").performClick()
    }

    @Test
    fun approvalsChainSelectorSheet() {
        var picked: Long? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 800.dp)) {
                    ApprovalsContent(
                        chain = Chain.ETHEREUM,
                        entries = emptyList(),
                        scanning = false,
                        confirming = null,
                        busy = false,
                        message = null,
                        onChain = { picked = it.chainId },
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("approvals-chain-selector").performClick()
        rule.onNodeWithTag("approvals-chain-search")
            .performTextInput("base")
        rule.onNodeWithTag("approvals-chain-8453").performClick()
        assertEquals(8453L, picked)
    }

    @Test
    fun addressSheetTopCloseCloses() {
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 800.dp)) {
                    AddressBlock(address = addr1, testTag = "ready-address")
                }
            }
        }
        rule.onNodeWithTag("ready-address").performClick()
        rule.onNodeWithTag("address-sheet-close-top")
            .assertIsDisplayed().performClick()
        rule.onNodeWithTag("ready-address").assertIsDisplayed()
    }
}
