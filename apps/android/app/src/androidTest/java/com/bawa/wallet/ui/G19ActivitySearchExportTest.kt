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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.TxNoteEntity
import com.bawa.wallet.history.ActivityExport
import com.bawa.wallet.history.ActivitySafety
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.TxNotes
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * G19 instrumented evidence: facet filtering through the facet
 * sheet, the "Matches in hidden activity (N)" empty state with
 * its reveal, and the export sheet — scope counts, the notes
 * toggle's warning, and the CSV handed to the share callback
 * (header + rows, notes present only because the toggle was on).
 */

/** A bare hasScrollAction() can match more than the feed's
 *  scroller (DU-3's filter sheet scrolls too, when open);
 *  select the vertical scroller by its scroll-axis semantics
 *  property. (Pre-DU-3 this guarded against the facet-chip
 *  row's horizontal scroller, now removed.) */
private fun verticalScroller(): androidx.compose.ui.test.SemanticsMatcher =
    androidx.compose.ui.test.hasScrollAction() and
        androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange,
        )

class G19ActivitySearchExportTest {

    @get:Rule
    val rule = createComposeRule()

    private val account = "0xf278cf59f82edcf871d630f28ecc8056f25c1cdb"
    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val hidnContract = "0x0000000000000000000000000000000000000abc"

    private val hashSent = "0x" + "b1".repeat(32)
    private val hashUsdc = "0x" + "b2".repeat(32)
    private val hashHidden = "0x" + "b3".repeat(32)

    private fun todayAt(hour: Int): Long =
        LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private fun item(
        hash: String,
        ts: Long,
        direction: Direction,
        valueRaw: String,
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
    ) = HistoryItem(
        chainId = 8453,
        hash = hash,
        timestampMillis = ts,
        direction = direction,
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

    private val sentEth = item(hashSent, todayAt(10), Direction.OUT, "500000000000000000")
    private val usdcIn = item(hashUsdc, todayAt(9), Direction.IN, "250000000", usdcBase, "USDC", 6)
    private val hiddenIn = item(hashHidden, todayAt(8), Direction.IN, "700", hidnContract, "HIDN", 18)

    private val sections = listOf(
        ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADED, listOf(sentEth, usdcIn, hiddenIn)),
    )
    private val notes = mapOf(
        TxNotes.key(8453, hashUsdc) to
            TxNoteEntity(account, 8453, hashUsdc, "Rent money", "Income", 1),
    )
    private val hiddenKeys = setOf(ActivitySafety.entryKey(8453, hashHidden))

    @Test
    fun facetSheetFiltersByType() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = notes,
                        onOpen = {},
                        onBack = {},
                        userHiddenKeys = hiddenKeys,
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Received USDC").assertIsDisplayed()
        // The user-hidden entry is not in the visible groups.
        rule.onNodeWithText("Received HIDN").assertDoesNotExist()
        // DU-3 adaptation (recorded in branches/DU-3-activity.md):
        // the per-facet chips became one FilterButton opening a
        // single sheet with all four groups — the Type group is
        // already on it. Keep only Sent, close the sheet.
        rule.onNodeWithTag("activity-filters").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sent").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Received USDC").assertDoesNotExist()
    }

    @Test
    fun hiddenMatchEmptyStateReveals() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = notes,
                        onOpen = {},
                        onBack = {},
                        userHiddenKeys = hiddenKeys,
                        // Tracked, so the entry carries no safety
                        // flag: its only provenance is the user hide.
                        trackedContracts = mapOf(8453L to setOf(hidnContract.lowercase())),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("activity-search-field").performTextInput("HIDN")
        rule.waitForIdle()
        rule.onNodeWithText("Matches in hidden activity (1)").assertIsDisplayed()
        rule.onNodeWithText("Show hidden activity").performClick()
        rule.waitForIdle()
        rule.onNode(verticalScroller()).performScrollToNode(hasText("Received HIDN"))
        rule.onNodeWithText("Received HIDN").assertIsDisplayed()
        // Its provenance rides along: user-hidden, no flag.
        rule.onNodeWithText("Hidden by you").assertIsDisplayed()
    }

    @Test
    fun exportSheetScopesWarnsAndExports() {
        var exported: String? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = notes,
                        onOpen = {},
                        onBack = {},
                        userHiddenKeys = hiddenKeys,
                        onExportCsv = { exported = it },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("activity-export").performClick()
        rule.waitForIdle()
        // Scope preview counts every loaded entry, hidden included.
        rule.onNodeWithText("All loaded activity (3)").assertIsDisplayed()
        rule.onNodeWithText("Matching filters (3)").assertIsDisplayed()
        // All sections LOADED: no partial-coverage line.
        rule.onNodeWithText("Exports downloaded activity only").assertDoesNotExist()
        // The notes toggle starts OFF; switching it on shows
        // the warning verbatim.
        rule.onNodeWithText("Anyone with this file can read your notes.")
            .assertDoesNotExist()
        rule.onNodeWithTag("export-include-notes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Anyone with this file can read your notes.")
            .assertIsDisplayed()
        rule.onNodeWithTag("export-confirm").performClick()
        rule.waitForIdle()
        val csv = exported ?: error("export callback never fired")
        assertTrue(csv.startsWith(ActivityExport.HEADER))
        // Header + one row per loaded entry.
        assertEquals(4, csv.trimEnd('\r', '\n').split("\r\n").size)
        // Notes were included because the toggle was switched on.
        assertTrue(csv.contains("Rent money"))
        assertTrue(csv.contains(hashHidden))
    }
}
