package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

/**
 * UI2-7 (AUD-050): the feed renders an item whose source gave
 * no usable timestamp under its own "Unknown date" heading,
 * placed after every dated group — the row is kept (G18/G19
 * completeness), the fabricated "Jan 1, 1970" group is gone,
 * and the dated groups render exactly as before. Fixture style
 * follows U11ActivityFeedTest; captures land in tourUI2/.
 */
@OptIn(ExperimentalTestApi::class)
private fun verticalScroller(): androidx.compose.ui.test.SemanticsMatcher =
    androidx.compose.ui.test.hasScrollAction() and
        androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange,
        )

class UI2UnknownDateFeedTest {

    @get:Rule
    val rule = createComposeRule()

    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"

    private fun todayAt(hour: Int): Long =
        LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private fun yesterdayAt(hour: Int): Long =
        LocalDate.now().minusDays(1).atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private fun item(
        hash: String,
        ts: Long?,
        direction: Direction,
        token: Boolean = false,
    ) = HistoryItem(
        chainId = 8453,
        hash = hash,
        timestampMillis = ts,
        direction = direction,
        counterparty = counterparty,
        valueRaw = if (token) "250000000" else "1000000000000000000",
        feeWei = null,
        status = "ok",
        method = null,
        isTokenTransfer = token,
        tokenContract = if (token) "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913" else null,
        tokenSymbol = if (token) "USDC" else null,
        tokenDecimals = if (token) 6 else null,
        pending = false,
    )

    private val sections = listOf(
        ChainFeedSection(
            Chain.BASE, ChainLoadStatus.LOADED,
            listOf(
                item("0x" + "aa".repeat(32), todayAt(10), Direction.IN),
                item("0x" + "bb".repeat(32), todayAt(9), Direction.OUT),
                item("0x" + "cc".repeat(32), yesterdayAt(12), Direction.IN),
                item("0x" + "dd".repeat(32), yesterdayAt(11), Direction.OUT),
                // The undated item: real, dated never. A token
                // transfer so its row title is unique on the
                // surface ("Received USDC").
                item("0x" + "ee".repeat(32), null, Direction.IN, token = true),
            ),
        ),
    )

    private fun save(name: String) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun composeFeed(dark: Boolean) {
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

    private fun assertUnknownDateGroup(captureName: String) {
        // Dated groups render exactly as before.
        rule.onNodeWithText("Today").assertIsDisplayed()
        rule.onNodeWithText("Yesterday").assertIsDisplayed()
        // The fabricated epoch group exists nowhere on the surface.
        assertTrue(
            rule.onAllNodesWithText("Jan 1, 1970").fetchSemanticsNodes().isEmpty(),
        )
        // The undated group is last: scroll to its heading,
        // and the undated row itself is under it.
        rule.onNode(verticalScroller())
            .performScrollToNode(hasText("Unknown date"))
        rule.onNodeWithText("Unknown date").assertIsDisplayed()
        rule.onNodeWithText("Received USDC").assertIsDisplayed()
        save(captureName)
    }

    @Test
    fun unknownDateGroupRendersLastLight() {
        composeFeed(dark = false)
        assertUnknownDateGroup("ui2-feed-unknown-date-light.png")
    }

    @Test
    fun unknownDateGroupRendersLastDark() {
        composeFeed(dark = true)
        assertUnknownDateGroup("ui2-feed-unknown-date-dark.png")
    }
}
