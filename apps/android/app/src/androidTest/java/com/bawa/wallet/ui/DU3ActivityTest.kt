package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

/**
 * DU-3: the Activity simplification (spec §5.6). The header
 * is one slim line (back · title · Export icon — the
 * subtitle sentence is deleted); the four overflowing facet
 * chips are one FilterButton opening a single sheet with all
 * four facet groups (G19's logic unchanged); the rows are
 * flat hairline rows in the unified grammar, not tinted
 * cards. The VU7 notices chip and the G18/G19/W2C1 row
 * semantics are untouched — covered by their own suites.
 */
class DU3ActivityTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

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

    private val sections = listOf(
        ChainFeedSection(
            Chain.BASE,
            ChainLoadStatus.LOADED,
            listOf(
                item("0x" + "b1".repeat(32), todayAt(10), Direction.OUT, "500000000000000000"),
                item("0x" + "b2".repeat(32), todayAt(9), Direction.IN, "250000000", usdcBase, "USDC", 6),
            ),
        ),
    )

    private fun feed(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun headerIsOneSlimLineAndRowsRender() {
        feed()
        rule.onNodeWithText("Activity").assertIsDisplayed()
        // The subtitle sentence is deleted (the group headers
        // already say it).
        rule.onNodeWithText("Every network, newest first.").assertDoesNotExist()
        // Export is the header icon now; its tag survives.
        rule.onNodeWithTag("activity-export").assertIsDisplayed()
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Received USDC").assertIsDisplayed()
        save("du3-activity-light.png")
    }

    @Test
    fun filterButtonOpensOneSheetWithAllFourGroups() {
        feed()
        // No facet chips on the surface anymore.
        rule.onNodeWithText("Network").assertDoesNotExist()
        rule.onNodeWithTag("activity-filters").assertIsDisplayed()
        rule.onNodeWithTag("activity-filters").performClick()
        rule.waitForIdle()
        // All four groups on the one sheet (SectionLabels —
        // matched case-insensitively per the label's rule).
        // The sheet's lower groups scroll into view first.
        rule.onNodeWithText("Network", ignoreCase = true).assertIsDisplayed()
        // The Network group's rows fill the sheet's first
        // screen; Type scrolls into view (VM verification
        // 4 Dec — same treatment the lower groups already had).
        rule.onNodeWithText("Type", ignoreCase = true)
            .performScrollTo().assertIsDisplayed()
        // Filter to Sent only, through G19's own logic.
        // Batch 10: the surface now also carries a Sent
        // chip, so plain text matches two nodes; the sheet
        // row is the toggleable (checkbox) one.
        rule.onNode(
            hasText("Sent") and SemanticsMatcher.keyIsDefined(
                SemanticsProperties.ToggleableState,
            ),
        ).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Asset", ignoreCase = true)
            .performScrollTo().assertIsDisplayed()
        // The Status group sits below the window in the
        // sheet's column: its merged-semantics bounds report
        // zero there, so performScrollTo cannot reach it (VM
        // diagnostic, 4 Dec). Swipe the sheet's own scroller
        // — the second scrollable; the feed's LazyColumn is
        // the first — until the group is in the window.
        rule.onAllNodes(hasScrollAction())[1]
            .performTouchInput { swipeUp() }
        rule.onAllNodes(hasScrollAction())[1]
            .performTouchInput { swipeUp() }
        rule.waitForIdle()
        rule.onNodeWithText("Status", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Done").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Received USDC").assertDoesNotExist()
        // The active state offers its clear on the surface.
        rule.onNodeWithText("Clear filters").assertIsDisplayed()
        save("du3-activity-filtered.png")
    }

    @Test
    fun darkCapture() {
        feed(dark = true)
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        save("du3-activity-dark.png")
    }
}
