package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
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
 * BF3: transactions slim down — the feed row is direction
 * icon · title · one meta line · amount/status (no
 * counterparty line; the G18 badge and the user's note keep
 * their places), and the detail screen puts its figures
 * first with the fact rows grouped into the
 * activity-details expander, verbatim.
 */
class BF3TransactionsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"
    private val hash = "0x" + "bb".repeat(32)

    private fun entry() = FeedEntry(
        HistoryItem(
            chainId = 8453,
            hash = hash,
            timestampMillis = LocalDate.now().atTime(9, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            direction = Direction.OUT,
            counterparty = counterparty,
            valueRaw = "500000000000000000",
            feeWei = null,
            status = "ok",
            method = null,
            isTokenTransfer = false,
            tokenContract = null,
            tokenSymbol = null,
            tokenDecimals = null,
            pending = false,
        ),
        Chain.BASE,
        BigDecimal("3000"),
    )

    @Test
    fun rowHasNoCounterpartyLineLight() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 200.dp)) {
                    ActivityRow(
                        entry = entry(),
                        note = null,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Base · 09:00", substring = true).assertIsDisplayed()
        rule.onNodeWithText("−0.5 ETH").assertIsDisplayed()
        // The counterparty — contact name or grouped
        // address — is not on the row anymore.
        assertEquals(
            0,
            rule.onAllNodesWithText("To Alice").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText(AddressFormat.preview(counterparty))
                .fetchSemanticsNodes().size,
        )
        save("bf3-activity-row-light.png")
    }

    @Test
    fun rowHasNoCounterpartyLineDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 200.dp)) {
                    ActivityRow(
                        entry = entry(),
                        note = null,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("To Alice").fetchSemanticsNodes().size,
        )
        save("bf3-activity-row-dark.png")
    }

    @Test
    fun detailFactsGroupIntoTheExpander() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1100.dp)) {
                    ActivityDetailContent(
                        entry = entry(),
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        // Figures + actions on the surface…
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Copy hash").assertIsDisplayed()
        rule.onNodeWithText("View on explorer").assertIsDisplayed()
        // …the facts folded.
        assertEquals(
            0,
            rule.onAllNodesWithText("Transaction hash").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText(hash).fetchSemanticsNodes().size,
        )
        save("bf3-activity-detail-light.png")
        // One tap: every fact, verbatim.
        rule.onNodeWithTag("activity-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Network").assertIsDisplayed()
        rule.onNodeWithText("Transaction hash").assertIsDisplayed()
        rule.onNodeWithText(hash).assertIsDisplayed()
        rule.onNodeWithTag("address-block").assertIsDisplayed()
        save("bf3-activity-detail-open-light.png")
    }

    @Test
    fun detailFactsGroupIntoTheExpanderDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 1100.dp)) {
                    ActivityDetailContent(
                        entry = entry(),
                        note = null,
                        onSave = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Transaction hash").fetchSemanticsNodes().size,
        )
        save("bf3-activity-detail-dark.png")
    }
}
