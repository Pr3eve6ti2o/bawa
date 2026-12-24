package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivitySafety
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.send.ReplacementKind
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.ActivityReplacedRow
import com.bawa.wallet.ui.screens.ReplacementReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * W2C1 harness coverage: the Activity presentation (pending
 * intent actions, superseded attempts filtered to their
 * Replaced rows, the intent rendered once as its live attempt)
 * and the replacement review's verbatim wording + gating.
 * The on-chain drive lives in W2C1ReplacementAnvilTest.
 */
class W2C1ActivityReplacementTest {

    @get:Rule
    val rule = createComposeRule()

    private val liveHash = "0x" + "aa".repeat(32)
    private val supersededHash = "0x" + "bb".repeat(32)
    private val loserHash = "0x" + "cc".repeat(32)
    private val winnerHash = "0x" + "dd".repeat(32)

    private fun pendingItem(hash: String) = HistoryItem(
        chainId = 1,
        hash = hash,
        timestampMillis = Long.MAX_VALUE,
        direction = Direction.OUT,
        counterparty = null,
        valueRaw = "0",
        feeWei = null,
        status = "pending",
        method = null,
        isTokenTransfer = false,
        tokenContract = null,
        tokenSymbol = null,
        tokenDecimals = null,
        pending = true,
    )

    private fun save(name: String) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun pendingRowOffersActionsAndSupersededAttemptIsFiltered() {
        var captured: Pair<String, ReplacementKind>? = null
        val sections = listOf(
            ChainFeedSection(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(pendingItem(liveHash), pendingItem(supersededHash)),
            ),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                        onReplaceAction = { entry, kind ->
                            captured = entry.item.hash to kind
                        },
                        supersededKeys = setOf(
                            ActivitySafety.entryKey(1, supersededHash),
                        ),
                    )
                }
            }
        }
        rule.waitForIdle()
        // The intent renders ONCE — as its live attempt: exactly
        // one pair of replacement actions exists on the surface.
        assertEquals(
            1,
            rule.onAllNodesWithText("Speed up").fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            rule.onAllNodesWithText("Attempt cancel").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("Speed up").performClick()
        assertEquals(liveHash, captured?.first)
        assertEquals(ReplacementKind.SPEED_UP, captured?.second)
        save("w2c1-activity-pending-actions.png")
    }

    @Test
    fun replacedRowsRenderRaceOpenAndResolved() {
        val sections = listOf(
            ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADED, emptyList()),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                        replacedRows = listOf(
                            ActivityReplacedRow(Chain.ETHEREUM, loserHash, null),
                            ActivityReplacedRow(Chain.ETHEREUM, supersededHash, winnerHash),
                        ),
                    )
                }
            }
        }
        rule.waitForIdle()
        // The status word is "Replaced" — never "Dropped".
        // (VM verification fix, 4 Dec: the count is 3, not 2 —
        // the "Replaced" group header renders whenever the
        // pending group is empty, on top of the two rows'
        // status words. The rows themselves are counted by
        // their tag below.)
        assertEquals(
            3,
            rule.onAllNodesWithText("Replaced").fetchSemanticsNodes().size,
        )
        assertEquals(
            2,
            rule.onAllNodesWithTag("activity-replaced-row").fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("A newer attempt is in progress").assertIsDisplayed()
        rule.onNodeWithText("Replaced by", substring = true).assertIsDisplayed()
        assertTrue(
            rule.onAllNodesWithText("Dropped").fetchSemanticsNodes().isEmpty(),
        )
        save("w2c1-activity-replaced-rows.png")
    }

    @Test
    fun speedUpReviewWordingIsVerbatim() {
        var confirmed = false
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ReplacementReviewContent(
                        kind = ReplacementKind.SPEED_UP,
                        chainName = "Ethereum",
                        nativeSymbol = "ETH",
                        currentFeeText = "0.0021 ETH",
                        newFeeText = "0.0042 ETH",
                        sufficiencyError = null,
                        requoteNote = false,
                        busy = false,
                        onConfirm = { confirmed = true },
                        onBack = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Speed up this payment").assertIsDisplayed()
        rule.onNodeWithText(
            "This sends the same payment again with a higher network fee, " +
                "under the same transaction number. Only the first version " +
                "to be confirmed takes effect — the other can never be " +
                "confirmed after that.",
        ).assertIsDisplayed()
        rule.onNodeWithText("Fee of the current attempt (up to)").assertIsDisplayed()
        rule.onNodeWithText("Fee of this attempt (up to)").assertIsDisplayed()
        rule.onNodeWithTag("replacement-confirm").performClick()
        assertTrue(confirmed)
        save("w2c1-review-speedup.png")
    }

    @Test
    fun cancelReviewWordingAndSufficiencyGate() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ReplacementReviewContent(
                        kind = ReplacementKind.CANCEL,
                        chainName = "Base",
                        nativeSymbol = "ETH",
                        currentFeeText = "0.0002 ETH",
                        newFeeText = "0.0004 ETH",
                        sufficiencyError = "Insufficient balance: need up to 8400 wei fees, have 100 wei.",
                        requoteNote = false,
                        busy = false,
                        onConfirm = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Attempt to cancel this payment").assertIsDisplayed()
        rule.onNodeWithText(
            "A cancellation is a new payment of 0 ETH to your own address under " +
                "the same transaction number. It only works if it is confirmed " +
                "before the original payment. Until one of them is confirmed, " +
                "either could still take effect.",
        ).assertIsDisplayed()
        rule.onNodeWithText("Cancellation fee (up to)").assertIsDisplayed()
        rule.onNodeWithText("Attempt cancellation").assertIsDisplayed()
        // Sufficiency failure: the confirm control never arms.
        rule.onNodeWithTag("replacement-confirm").assertIsNotEnabled()
        save("w2c1-review-cancel.png")
    }
}
