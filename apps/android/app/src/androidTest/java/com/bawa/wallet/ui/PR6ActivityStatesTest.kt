package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.PendingStuckPolicy
import com.bawa.wallet.history.RevertedFeePolicy
import com.bawa.wallet.ui.screens.ActivityDetailContent
import com.bawa.wallet.ui.screens.ActivityRow
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/**
 * PR-6 (VM harness, specced in branches/PR-6-activity-states.md):
 * the STUCK presentation and the reverted fee-charged line as
 * fixture compositions — a stuck row (word + cause + the W2C1
 * replacement actions still offered), the stuck detail, the
 * reverted detail's fee line, and the negative legs (a pending
 * and an ok detail show neither line).
 */
class PR6ActivityStatesTest {

    @get:Rule
    val rule = createComposeRule()

    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"
    private val hash = "0x" + "cd".repeat(32)

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun entry(status: String, pending: Boolean) = FeedEntry(
        HistoryItem(
            chainId = 8453,
            hash = hash,
            timestampMillis = LocalDate.now().atTime(9, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            direction = Direction.OUT,
            counterparty = counterparty,
            valueRaw = "500000000000000000",
            feeWei = "21000000000000",
            status = status,
            method = null,
            isTokenTransfer = false,
            tokenContract = null,
            tokenSymbol = null,
            tokenDecimals = null,
            pending = pending,
        ),
        Chain.BASE,
        BigDecimal("3000"),
    )

    @Test
    fun stuckRowShowsWordCauseAndReplacementActions() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 240.dp)) {
                    ActivityRow(
                        entry = entry(status = "ok", pending = true),
                        note = null,
                        stuckCause = PendingStuckPolicy.CAUSE_LINE,
                        onSpeedUp = {},
                        onAttemptCancel = {},
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Stuck").assertExists()
        // VM-verification repair (recorded in
        // branches/PR-6-activity-states.md): the row is
        // clickable, so its semantics merge and the cause
        // line's tag lives only in the unmerged tree — the
        // VR3/G9 lesson. Finder adjusted; assertion unchanged.
        rule.onNodeWithTag("activity-stuck-cause", useUnmergedTree = true)
            .assertExists()
        rule.onNodeWithText(PendingStuckPolicy.CAUSE_LINE).assertExists()
        // The replacement route survives the stuck presentation.
        rule.onNodeWithTag("activity-speed-up").assertExists()
        rule.onNodeWithTag("activity-attempt-cancel").assertExists()
        save("pr6-stuck-row-light.png")
    }

    @Test
    fun stuckRowDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 240.dp)) {
                    ActivityRow(
                        entry = entry(status = "ok", pending = true),
                        note = null,
                        stuckCause = PendingStuckPolicy.CAUSE_LINE,
                        onSpeedUp = {},
                        onAttemptCancel = {},
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Stuck").assertExists()
        save("pr6-stuck-row-dark.png")
    }

    @Test
    fun stuckDetailShowsWordAndCause() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1100.dp)) {
                    ActivityDetailContent(
                        entry = entry(status = "ok", pending = true),
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                        stuckCause = PendingStuckPolicy.CAUSE_LINE,
                    )
                }
            }
        }
        rule.onNodeWithText("Stuck").assertExists()
        rule.onNodeWithTag("activity-detail-stuck-cause").assertExists()
        save("pr6-stuck-detail-light.png")
    }

    @Test
    fun revertedDetailShowsFeeChargedLine() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1100.dp)) {
                    ActivityDetailContent(
                        entry = entry(status = "error", pending = false),
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("activity-detail-fee-charged").assertExists()
        rule.onNodeWithText(RevertedFeePolicy.LINE, substring = true).assertExists()
        save("pr6-reverted-detail-light.png")
    }

    @Test
    fun pendingDetailShowsNeitherLine() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1100.dp)) {
                    ActivityDetailContent(
                        entry = entry(status = "ok", pending = true),
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        assertEquals(
            0,
            rule.onAllNodesWithTag("activity-detail-fee-charged")
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithTag("activity-detail-stuck-cause")
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun okDetailShowsNeitherLine() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1100.dp)) {
                    ActivityDetailContent(
                        entry = entry(status = "ok", pending = false),
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        assertEquals(
            0,
            rule.onAllNodesWithTag("activity-detail-fee-charged")
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithTag("activity-detail-stuck-cause")
                .fetchSemanticsNodes().size,
        )
    }
}
