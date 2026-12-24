package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.nft.NftAttribute
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.RefreshableList
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

/**
 * V4 evidence (fixture style, the V7/U11 pattern): a pull
 * gesture on each surface's PTR container actually runs the
 * refresh — asserted on the refresh call count, not on the
 * indicator appearing. The shared wrapper is proven once
 * directly; the Activity feed and the Collectibles segment
 * are proven through their own fixture-testable composables
 * with the same gesture; the real Portfolio proves the
 * container and the refresh button coexist on the shipped
 * screen (its refresh call is the same refreshAll the
 * button triggers, via the same wrapper).
 */
@OptIn(ExperimentalTestApi::class)
class V4PullToRefreshTest {

    @get:Rule
    val rule = createComposeRule()

    private fun harness(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    content()
                }
            }
        }
        rule.waitForIdle()
    }

    private fun pull(tag: String) {
        // A 1000 px pull from near the top — far past the
        // ~56 dp refresh threshold at any test density — on
        // the container itself, so the gesture starts on the
        // list content and the nested scroll reaches the box.
        rule.onNodeWithTag(tag).performTouchInput {
            swipeDown(startY = 200f, endY = 1200f)
        }
    }

    private fun pullFrom(tag: String, startY: Float, endY: Float) {
        rule.onNodeWithTag(tag).performTouchInput {
            swipeDown(startY = startY, endY = endY)
        }
    }

    @Test
    fun wrapperPullTriggersRefresh() {
        var refreshCount = 0
        harness {
            RefreshableList(
                isRefreshing = false,
                onRefresh = { refreshCount++ },
                testTag = "ptr-harness",
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items((1..8).toList()) { i -> Text("Row $i") }
                }
            }
        }
        rule.onNodeWithTag("ptr-harness").assertExists()
        rule.onNodeWithText("Row 1").assertExists()
        pull("ptr-harness")
        rule.waitUntil(10_000) { refreshCount == 1 }
        assertEquals(1, refreshCount)
    }

    @Test
    fun activityPullTriggersRefresh() {
        var refreshCount = 0
        val counterparty = "0x1234567890abcdef1234567890abcdef12345678"
        fun item(hash: String, ts: Long) = HistoryItem(
            chainId = 8453,
            hash = hash,
            timestampMillis = ts,
            direction = Direction.IN,
            counterparty = counterparty,
            valueRaw = "250000000",
            feeWei = null,
            status = "ok",
            method = null,
            isTokenTransfer = true,
            tokenContract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            tokenSymbol = "USDC",
            tokenDecimals = 6,
            pending = false,
        )
        val today = LocalDate.now().atTime(10, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        val sections = listOf(
            ChainFeedSection(
                Chain.BASE, ChainLoadStatus.LOADED,
                listOf(item("0x" + "aa".repeat(32), today)),
            ),
        )
        harness {
            ActivityFeedContent(
                sections = sections,
                prices = emptyMap(),
                notes = emptyMap(),
                onOpen = {},
                onBack = {},
                onRefresh = { refreshCount++ },
            )
        }
        rule.onNodeWithTag("ptr-activity").assertExists()
        rule.onNodeWithText("Received USDC").assertExists()
        pull("ptr-activity")
        rule.waitUntil(10_000) { refreshCount == 1 }
        assertEquals(1, refreshCount)
    }

    @Test
    fun collectiblesPullTriggersRefresh() {
        var refreshCount = 0
        fun nft(id: String) = NftItem(
            chainId = 1,
            contract = "0x0000000000696760E15f265e828DB644A0c242EB",
            tokenId = id,
            name = "Collectible #$id",
            imageUrl = null,
            collectionName = "Test Collection",
            collectionSymbol = "TEST",
            tokenType = "ERC721",
            description = null,
            attributes = listOf(NftAttribute("Trait", "Value")),
        )
        val collection = NftCollection(
            contract = "0x0000000000696760E15f265e828DB644A0c242EB",
            name = "Test Collection",
            symbol = "TEST",
            tokenType = "ERC721",
            items = listOf(nft("1"), nft("2"), nft("3"), nft("4")),
            chainId = 1L,
        )
        val sections = listOf(
            Chain.ETHEREUM to WalletViewModel.NftUiState(
                chainId = 1L,
                collections = listOf(collection),
            ),
        )
        harness {
            CollectiblesSegmentContent(
                sections = sections,
                query = "",
                onQuery = {},
                onOpenItem = { _, _ -> },
                onRefresh = { refreshCount++ },
            )
        }
        rule.onNodeWithTag("ptr-portfolio-collectibles").assertExists()
        // SectionLabel uppercases its text in the semantics
        // tree (the recorded trap) — match case-insensitively.
        rule.onNodeWithText("Test Collection", substring = true, ignoreCase = true).assertExists()
        // The pull must start over the grid: the segment's
        // search field consumes drags that start on it before
        // they can enter the nested-scroll chain (true on a
        // real device too — pulls start on scrollable content).
        pullFrom("ptr-portfolio-collectibles", startY = 1000f, endY = 1800f)
        rule.waitUntil(10_000) { refreshCount == 1 }
        assertEquals(1, refreshCount)
    }
}

/**
 * V4 real-app check (the U1 pattern): on the shipped
 * Portfolio, the PTR container and the refresh button exist
 * side by side — the gesture never becomes the only path.
 * The refresh the gesture runs is proven by the harness
 * tests above (same wrapper, same refreshAll call).
 */
@OptIn(ExperimentalTestApi::class)
class V4PortfolioPtrRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun portfolioHasPtrContainerAndNoDuplicateRefreshButton() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        // Give the balance/price fetches a moment to land.
        Thread.sleep(6_000)
        rule.onNodeWithTag("ptr-portfolio").assertExists()
        // DU-1 adaptation (recorded in branches/DU-1-home.md):
        // the toolbar refresh icon was the pull gesture's
        // duplicate and is deleted — pull-to-refresh is the
        // one refresh path on this screen.
        rule.onNodeWithContentDescription("Refresh balances").assertDoesNotExist()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "v4-portfolio-ptr.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
