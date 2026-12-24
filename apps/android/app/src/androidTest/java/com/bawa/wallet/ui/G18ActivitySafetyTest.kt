package com.bawa.wallet.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivitySafety
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.ActivityDetailContent
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/**
 * G18 instrumented evidence: a poisoned-history fixture through
 * ActivityFeedContent — the confidently flagged entries (a
 * both-ends lookalike send-in, a zero-value untracked token)
 * leave the visible groups behind "Show hidden activity (2)"
 * and reappear on reveal with badges retained; ambiguous
 * entries stay visible with their text badges; the suspect
 * detail suppresses the explorer button and the counterparty
 * copy affordance and shows the saved-address warning verbatim.
 */

/** The feed's facet-chip row (G19) is a second, horizontal
 *  scrollable in this surface, so a bare hasScrollAction()
 *  matches two nodes; select the vertical scroller by its
 *  scroll-axis semantics property. */
private fun verticalScroller(): androidx.compose.ui.test.SemanticsMatcher =
    androidx.compose.ui.test.hasScrollAction() and
        androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange,
        )

class G18ActivitySafetyTest {

    @get:Rule
    val rule = createComposeRule()

    private val own = "0x1234567890abcdef1234567890abcdef12345678"
    private val bothEnds = "0x1234" + "9".repeat(32) + "5678"
    private val firstEnd = "0x1234" + "8".repeat(32) + "0000"
    private val stranger = "0x9999888877776666555544443333222211110000"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val unknownContract = "0x00000000000000000000000000000000deadbeef"

    private fun todayAt(hour: Int): Long =
        LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private fun item(
        hash: String,
        ts: Long,
        counterparty: String,
        valueRaw: String,
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
    ) = HistoryItem(
        chainId = 8453,
        hash = hash,
        timestampMillis = ts,
        direction = Direction.IN,
        counterparty = counterparty,
        valueRaw = valueRaw,
        feeWei = null,
        status = "ok",
        method = null,
        isTokenTransfer = tokenContract != null,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = false,
    )

    private val poisoned = item("0x" + "a1".repeat(32), todayAt(10), bothEnds, "1000000000000000000")
    private val zeroScam = item(
        "0x" + "a2".repeat(32), todayAt(9), stranger, "0",
        unknownContract, "ZERO", 18,
    )
    private val badged = item(
        "0x" + "a3".repeat(32), todayAt(8), firstEnd, "500",
        unknownContract, "SCAMX", 18,
    )
    private val unknownTok = item(
        "0x" + "a4".repeat(32), todayAt(7), stranger, "500",
        unknownContract, "MYST", 18,
    )
    private val normal = item(
        "0x" + "a5".repeat(32), todayAt(6), stranger, "250000000",
        usdcBase, "USDC", 6,
    )

    private val sections = listOf(
        ChainFeedSection(
            Chain.BASE, ChainLoadStatus.LOADED,
            listOf(poisoned, zeroScam, badged, unknownTok, normal),
        ),
    )
    private val tracked = mapOf(8453L to setOf(usdcBase.lowercase()))

    @Test
    fun confidentEntriesHiddenAmbiguousBadgedRevealRestores() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                        ownAddress = own,
                        trackedContracts = tracked,
                    )
                }
            }
        }
        rule.waitForIdle()
        // Ambiguous entries stay visible, badged.
        rule.onNodeWithText("Received SCAMX").assertIsDisplayed()
        rule.onNodeWithText("Suspicious transfer").assertIsDisplayed()
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Received MYST"))
        rule.onNodeWithText("Received MYST").assertIsDisplayed()
        rule.onNodeWithText("Unknown token").assertIsDisplayed()
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Received USDC"))
        rule.onNodeWithText("Received USDC").assertIsDisplayed()
        // Confident entries are gone from the visible groups.
        rule.onNodeWithText("Received ETH").assertDoesNotExist()
        rule.onNodeWithText("Received ZERO").assertDoesNotExist()
        // The reveal row counts them, scoped to loaded results.
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Show hidden activity (2)"))
        rule.onNodeWithText("Show hidden activity (2)").assertIsDisplayed()
        rule.onNodeWithTag("activity-show-hidden").performClick()
        rule.waitForIdle()
        // Revealed in place, provenance badges retained.
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Received ETH"))
        rule.onNodeWithText("Received ETH").assertIsDisplayed()
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Received ZERO"))
        rule.onNodeWithText("Received ZERO").assertIsDisplayed()
    }

    @Test
    fun suspectDetailSuppressesExplorerAndCopyAndWarns() {
        var toggled = false
        val entry = FeedEntry(badged, Chain.BASE, null)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityDetailContent(
                        entry = entry,
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                        safetyFlag = ActivitySafety.Flag.SUSPICIOUS_TRANSFER,
                        lookalikeOfContact = true,
                        onToggleHidden = { toggled = true },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Suspicious transfer").assertIsDisplayed()
        rule.onNodeWithText(
            "Similar to a saved address, but not the same. " +
                "Verify the full address before sending.",
        ).assertIsDisplayed()
        // No explorer button, no tappable address block (the
        // copy/reuse affordance) on a suspect row.
        rule.onNodeWithText("View on explorer").assertDoesNotExist()
        rule.onNodeWithTag("address-block").assertDoesNotExist()
        // BF3 (strengthening, recorded in
        // branches/BF3-transactions.md): the facts now live
        // in the activity-details expander — open it and
        // re-assert the suppression holds inside it too (a
        // suspect renders a plain preview there, never the
        // tappable block).
        rule.onNodeWithTag("activity-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Transaction hash").assertIsDisplayed()
        rule.onNodeWithTag("address-block").assertDoesNotExist()
        // Hide from activity is wired.
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Hide from activity"))
        rule.onNodeWithTag("activity-hide-toggle").performClick()
        rule.waitForIdle()
        assertTrue(toggled)
    }

    @Test
    fun cleanDetailKeepsExplorerAndAddressBlock() {
        val entry = FeedEntry(normal, Chain.BASE, BigDecimal("250"))
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityDetailContent(
                        entry = entry,
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("View on explorer").assertIsDisplayed()
        // BF3 (adaptation): the counterparty block renders
        // inside the activity-details expander now.
        rule.onNodeWithTag("activity-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("address-block").assertIsDisplayed()
    }
}
