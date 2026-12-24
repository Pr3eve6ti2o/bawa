package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.ContactsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

// F5 (DL-209): split from G28NetWorthContactsTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * G28 evidence, content: the Accounts sheet's combined figure +
 * breakdown, the S1 mask over all of it, the contacts list and
 * a contact page (identity, both address scopes, totals,
 * activity rows).
 */
@OptIn(ExperimentalTestApi::class)
class G28ContentTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun accountsSheetShowsCombinedNetWorthAndBreakdown() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    AccountsContent(
                        accounts = listOf(
                            AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
                            AccountUi(1, "Trading", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
                        ),
                        selectedIndex = 1,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                        netWorth = netWorthFixture(),
                    )
                }
            }
        }
        rule.onNodeWithTag("net-worth-card").assertIsDisplayed()
        // VA-06: combined figure once, under Total assets
        // (group header carries name + chevron only).
        assertEquals(1, rule.onAllNodesWithText("≥$157.00").fetchSemanticsNodes().size)
        rule.onNodeWithText("Total assets").assertIsDisplayed()
        rule.onNodeWithText("≥$100.00").assertIsDisplayed()
        rule.onNodeWithText("$57.00").assertIsDisplayed()
        // Manage wallet: exclusion named once under Total assets;
        // the row figure itself carries the ≥ floor.
        assertEquals(
            1,
            rule.onAllNodesWithText("Excludes 1 unpriced holding", substring = true)
                .fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("BTC/SOL: current account only", substring = true)
            .assertIsDisplayed()
        g28SaveCapture(rule, "g28-accounts-networth.png")
    }

    @Test
    fun accountsSheetMasksEveryFigureWhenBalancesHidden() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    AccountsContent(
                        accounts = listOf(
                            AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
                            AccountUi(1, "Trading", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
                        ),
                        selectedIndex = 1,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                        netWorth = netWorthFixture(),
                        hideBalances = true,
                    )
                }
            }
        }
        // Total + group + both row figures are masked;
        // no dollar figure survives anywhere on the sheet.
        assertEquals(
            4,
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().size,
        )
        assertTrue(
            rule.onAllNodesWithText("$157.00", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        g28SaveCapture(rule, "g28-accounts-networth-masked.png")
    }

    @Test
    fun contactsListRendersRows() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    ContactsContent(
                        contacts = listOf(
                            ContactRecord(1, "Mom", "", listOf(ContactAddressRecord(ADDR_A), ContactAddressRecord(ADDR_B, 8453))),
                            ContactRecord(2, "Bob", "", listOf(ContactAddressRecord(ADDR_B))),
                        ),
                        onOpen = {},
                        onAdd = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Contacts").assertIsDisplayed()
        rule.onNodeWithText("Mom").assertIsDisplayed()
        rule.onNodeWithText("2 addresses", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Bob").assertIsDisplayed()
        rule.onNodeWithTag("contact-add").assertIsDisplayed()
        g28SaveCapture(rule, "g28-contacts-list.png")
    }

    @Test
    fun contactPageRendersIdentityAddressesTotalsAndActivity() {
        val entries = listOf(
            FeedEntry(
                HistoryItem(
                    chainId = 1, hash = "0xaaa", timestampMillis = 1730000000000,
                    direction = Direction.OUT, counterparty = ADDR_A,
                    valueRaw = "500000000000000000", feeWei = null, status = "ok",
                    method = null, isTokenTransfer = false, tokenContract = null,
                    tokenSymbol = null, tokenDecimals = null, pending = false,
                ),
                Chain.ETHEREUM, BigDecimal("1000"),
            ),
            FeedEntry(
                HistoryItem(
                    chainId = 8453, hash = "0xbbb", timestampMillis = 1730100000000,
                    direction = Direction.IN, counterparty = ADDR_B,
                    valueRaw = "25000000", feeWei = null, status = "ok",
                    method = null, isTokenTransfer = true,
                    tokenContract = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
                    tokenSymbol = "USDC", tokenDecimals = 6, pending = false,
                ),
                Chain.BASE, BigDecimal("25"),
            ),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    ContactPageContent(
                        contact = ContactRecord(
                            7, "Mom", "Family — prefers Base",
                            listOf(ContactAddressRecord(ADDR_A), ContactAddressRecord(ADDR_B, 8453)),
                        ),
                        entries = entries,
                        totals = ContactHistory.Totals(1, 1, 0, 1730100000000),
                        fiatCurrency = FiatCurrency.USD,
                        fxRate = BigDecimal.ONE,
                        onSend = {},
                        onShare = {},
                        onOpenEntry = {},
                        onEdit = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("contact-page-name").assertIsDisplayed()
        rule.onNodeWithText("Mom").assertIsDisplayed()
        rule.onNodeWithText("Family — prefers Base").assertIsDisplayed()
        rule.onNodeWithText("Sent 1 time", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Received 1 time", substring = true).assertIsDisplayed()
        // SectionLabel uppercases in the semantics tree.
        rule.onNodeWithText("Address · all EVM networks", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Address · Base", ignoreCase = true).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("contact-send-0").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithTag("contact-send-1").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("0.5 ETH", substring = true).assertIsDisplayed()
        rule.onNodeWithText("25 USDC", substring = true).assertIsDisplayed()
        g28SaveCapture(rule, "g28-contact-page.png")
    }
}
