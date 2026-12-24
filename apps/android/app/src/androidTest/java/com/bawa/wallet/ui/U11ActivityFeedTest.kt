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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.TxNoteEntity
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.PriceKey
import com.bawa.wallet.history.TxNotes
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.ui.screens.ActivityDetailContent
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId

/**
 * U11 instrumented evidence (fixture style, the B23/U10
 * pattern): the wallet-level feed renders two chains' items
 * grouped by day with chain labels, a saved note shows on its
 * row, the detail's note flow saves through the callback, and
 * the token page's "See all activity" reaches the feed.
 *
 * VU7 adaptation (recorded in branches/VU7d-activity-stats-sleek.md):
 * an unavailable chain and a failed chain used to be named in
 * place as paragraphs; they are now one summary chip on the
 * feed, with each chain's verbatim line in the Coverage sheet
 * behind it — the test asserts the chip on the surface and the
 * lines in the sheet.
 */
@OptIn(ExperimentalTestApi::class)
/** The feed's facet-chip row is a second, horizontal scrollable
 *  in this surface, so a bare hasScrollAction() matches two
 *  nodes; select the vertical scroller by its scroll-axis
 *  semantics property (the G18/G19 pattern; VM verification). */
private fun verticalScroller(): androidx.compose.ui.test.SemanticsMatcher =
    androidx.compose.ui.test.hasScrollAction() and
        androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange,
        )

class U11ActivityFeedTest {

    @get:Rule
    val rule = createComposeRule()

    private val account = "0xf278cf59f82edcf871d630f28ecc8056f25c1cdb"
    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

    private val hashUsdc = "0x" + "aa".repeat(32)
    private val hashEthOut = "0x" + "bb".repeat(32)
    private val hashEthIn = "0x" + "cc".repeat(32)

    private fun todayAt(hour: Int): Long =
        LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private fun yesterdayAt(hour: Int): Long =
        LocalDate.now().minusDays(1).atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private fun item(
        chainId: Long,
        hash: String,
        ts: Long,
        direction: Direction,
        valueRaw: String,
        token: Boolean = false,
    ) = HistoryItem(
        chainId = chainId,
        hash = hash,
        timestampMillis = ts,
        direction = direction,
        counterparty = counterparty,
        valueRaw = valueRaw,
        feeWei = null,
        status = "ok",
        method = null,
        isTokenTransfer = token,
        tokenContract = if (token) usdcBase else null,
        tokenSymbol = if (token) "USDC" else null,
        tokenDecimals = if (token) 6 else null,
        pending = false,
    )

    private val usdcIn = item(8453, hashUsdc, todayAt(10), Direction.IN, "250000000", token = true)
    private val ethOut = item(8453, hashEthOut, todayAt(9), Direction.OUT, "500000000000000000")
    private val ethIn = item(1, hashEthIn, yesterdayAt(12), Direction.IN, "1200000000000000000")

    private val sections = listOf(
        ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADED, listOf(usdcIn, ethOut)),
        ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADED, listOf(ethIn)),
        ChainFeedSection(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE),
        ChainFeedSection(Chain.MANTLE, ChainLoadStatus.FAILED),
    )

    private val prices = mapOf(
        PriceKey(8453, PriceKey.NATIVE) to BigDecimal("3000"),
        PriceKey(8453, usdcBase.lowercase()) to BigDecimal("1.00"),
        PriceKey(1, PriceKey.NATIVE) to BigDecimal("3000"),
    )

    private fun save(name: String) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun feedGroupsByDayLabelsChainsAndNamesUnavailableChains() {
        var opened: FeedEntry? = null
        val notes = mapOf(
            TxNotes.key(8453, hashUsdc) to
                TxNoteEntity(account, 8453, hashUsdc, "Rent money", "Income", 1),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = prices,
                        notes = notes,
                        onOpen = { opened = it },
                        onBack = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        // Day groups, newest first.
        rule.onNodeWithText("Today").assertIsDisplayed()
        rule.onNodeWithText("Yesterday").assertIsDisplayed()
        // B23 row language, per chain.
        rule.onNodeWithText("Received USDC").assertIsDisplayed()
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("Received ETH").assertIsDisplayed()
        // Rows carry their chain: the Ethereum row's subtitle
        // names Ethereum; a Base row's names Base.
        rule.onNodeWithText("Ethereum", substring = true).assertIsDisplayed()
        // Both fixture rows on Base carry the chain name, so "Base" is
        // expected on exactly two nodes (a single-node assertion is wrong here).
        val baseNodes = rule.onAllNodesWithText("Base", substring = true)
            .fetchSemanticsNodes()
        assertEquals(2, baseNodes.size)
        rule.onAllNodesWithText("Base", substring = true)[0].assertIsDisplayed()
        // The saved note shows on its row (category + text).
        rule.onNodeWithText("Rent money", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Income", substring = true).assertIsDisplayed()
        // VU7: chains that couldn't be read are still named,
        // never absent — as one summary chip on the feed (one
        // unavailable + one failed = "not fully loaded"), with
        // each chain's verbatim line one tap away in the sheet.
        rule.onNode(verticalScroller())
            .performScrollToNode(hasTestTag("activity-notices"))
        rule.onNodeWithTag("activity-notices").assertIsDisplayed()
        rule.onNodeWithText("2 networks not fully loaded").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("isn't available on this network yet", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("couldn't load history", substring = true)
                .fetchSemanticsNodes().size,
        )
        save("u11-activity-feed.png")
        // Tapping a row opens its detail (the note editor's host).
        // Scroll back first: the notices scroll above may have
        // moved the top rows out of the lazy list's window.
        rule.onNode(verticalScroller())
            .performScrollToNode(hasText("Received USDC"))
        rule.onNodeWithText("Received USDC").performClick()
        rule.waitForIdle()
        assertEquals(hashUsdc, opened?.item?.hash)
        assertEquals(Chain.BASE, opened?.chain)
        // Last: the chip opens the Coverage sheet — both chains'
        // lines, verbatim. (Nothing after this needs the feed:
        // the sheet covers it.)
        rule.onNodeWithTag("activity-notices").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("isn't available on this network yet", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithText("couldn't load history", substring = true).assertIsDisplayed()
    }

    @Test
    fun detailShowsHashAndSavesNoteThroughCallback() {
        var saved: Pair<String, String>? = null
        val entry = FeedEntry(usdcIn, Chain.BASE, BigDecimal("250"))
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityDetailContent(
                        entry = entry,
                        note = null,
                        onSave = { noteText, category -> saved = noteText to category },
                        onBack = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        // BF3 (adaptation, recorded in
        // branches/BF3-transactions.md): the full hash groups
        // into the detail's activity-details expander now
        // (the Copy hash / explorer actions stay on the
        // surface beside it).
        rule.onNodeWithTag("activity-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(hashUsdc).assertIsDisplayed()
        rule.onNodeWithText("stored only on this device", substring = true).assertIsDisplayed()
        // Type a note, pick a category from the fixed set, save.
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("activity-note-field"))
        rule.onNodeWithTag("activity-note-field").performTextClearance()
        rule.onNodeWithTag("activity-note-field").performTextInput("Paid back")
        // DS-6 VM verification (recorded in branches/DS-6-data-shapes.md):
        // the spine + framed hash block made the detail column
        // longer, so the category button now sits unplaced at
        // the fold when the note field is scrolled to — scroll
        // it into view before clicking (the pattern this test
        // already uses for the save button below).
        rule.onNodeWithText("Category: No category").performScrollTo()
        rule.onNodeWithText("Category: No category").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Expense").performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("activity-note-save"))
        rule.onNodeWithTag("activity-note-save").performClick()
        rule.waitForIdle()
        assertEquals("Paid back" to "Expense", saved)
    }

    @Test
    fun tokenPageSeeAllReachesTheFeed() {
        var seeAll = false
        val asset = AssetRow(
            chain = Chain.BASE,
            token = null,
            symbol = "ETH",
            name = "Ether",
            contract = null,
            rawBalance = BigInteger("1245000000000000000"),
            decimals = 18,
            usdPrice = BigDecimal("1711.24"),
            usdValue = BigDecimal("2130.49"),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        stats = null,
                        points = emptyList(),
                        range = ChartRange.H24,
                        loading = false,
                        history = listOf(ethOut),
                        historyUnavailable = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        onSeeAllActivity = { seeAll = true },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("See all activity"))
        rule.onNodeWithTag("history-see-all").performClick()
        rule.waitForIdle()
        assertTrue(seeAll)
    }
}
