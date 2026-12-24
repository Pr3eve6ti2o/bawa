package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.TokenSecuritySection
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger


// F5 (DL-209): split from PR2TokenSecurityTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * Real-app live drives for PR-2. Run method-by-method with
 * `pm clear` before each method. All reads are the app's own
 * live sources (Blockscout, chain RPC, GeckoTerminal) — the
 * waits are sized for them.
 */
@OptIn(ExperimentalTestApi::class)
class PR2TokenSecurityRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val avaxUsdc = "0xB97EF9Ef8734C71904D8002F8b6Bc66Dd9c48a6E"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun importWallet() {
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
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
    }

    private fun tagCount(tag: String) =
        rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    private fun textCount(text: String) =
        rule.onAllNodesWithText(text).fetchSemanticsNodes().size

    /** Swipes the current page up until [tag] is composed. */
    private fun scrollToTag(tag: String, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (tagCount(tag) > 0) return
            rule.onRoot().performTouchInput { swipeUp() }
            rule.waitForIdle()
            Thread.sleep(500)
        }
        assertTrue("tag $tag never composed within ${timeoutMs}ms", tagCount(tag) > 0)
    }

    private fun waitForTextCount(text: String, atMost: Int, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (textCount(text) <= atMost) return
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertTrue(
            "text '$text' count ${textCount(text)} never fell to <= $atMost",
            textCount(text) <= atMost,
        )
    }

    private fun openSearch() {
        rule.onNodeWithTag("global-search-entry").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("global-search-field"), 10_000)
    }

    @Test
    fun coveredEvm_liveBlockscoutChecksHolders() {
        importWallet()
        openSearch()
        rule.onNodeWithTag("global-search-field").performTextInput("USDC")
        val candidate = "global-search-market-8453:${baseUsdc.lowercase()}"
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline && tagCount(candidate) == 0) {
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertTrue("the Base USDC market candidate never appeared", tagCount(candidate) > 0)
        rule.onNodeWithTag(candidate).performClick()
        scrollToTag("token-security", 60_000)
        // Holders + top10 settle CHECKED from live Blockscout;
        // only the designed New-supply chip remains.
        waitForTextCount("Couldn't check", atMost = 1, timeoutMs = 150_000)
        rule.onNodeWithTag("token-security-holders").assertExists()
        rule.onNodeWithTag("token-security-top10").assertExists()
        rule.onNodeWithTag("token-security-owner").assertExists()
        save("pr2-live-covered-base-usdc.png")
    }

    @Test
    fun volumeDelta_liveRowAppears() {
        importWallet()
        openSearch()
        rule.onNodeWithTag("global-search-field").performTextInput("USDC")
        val candidate = "global-search-market-8453:${baseUsdc.lowercase()}"
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline && tagCount(candidate) == 0) {
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertTrue("the Base USDC market candidate never appeared", tagCount(candidate) > 0)
        rule.onNodeWithTag(candidate).performClick()
        // The delta row rides the stats block: scroll and poll
        // for it (48 consecutive hourly candles or no row —
        // live GeckoTerminal decides; the wait is generous).
        val until = System.currentTimeMillis() + 150_000
        var found = false
        while (System.currentTimeMillis() < until && !found) {
            if (textCount("Volume change vs prior 24h") > 0) {
                found = true
            } else {
                rule.onRoot().performTouchInput { swipeUp() }
                rule.waitForIdle()
                Thread.sleep(1_500)
            }
        }
        assertTrue("the volume-delta row never appeared", found)
        rule.onNodeWithText("Volume change vs prior 24h").performScrollTo()
        save("pr2-live-volume-delta.png")
    }

    @Test
    fun uncoveredEvm_liveChipsHolders() {
        importWallet()
        openSearch()
        rule.onNodeWithTag("global-search-field").performTextInput(avaxUsdc)
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline && tagCount("global-search-paste-candidate") == 0) {
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertTrue("the paste candidate never appeared", tagCount("global-search-paste-candidate") > 0)
        rule.onNodeWithTag("global-search-paste-candidate").performClick()
        scrollToTag("token-security", 60_000)
        // Uncovered by policy: holders + top10 + supply chip;
        // the owner() read on Avalanche RPC still settles, so
        // exactly three chips remain once settled.
        val until = System.currentTimeMillis() + 150_000
        while (System.currentTimeMillis() < until && textCount("Couldn't check") != 3) {
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertEquals(
            "holders + top10 + supply chip on Avalanche",
            3,
            textCount("Couldn't check"),
        )
        save("pr2-live-uncovered-avax-usdc.png")
    }

    @Test
    fun nativeEth_noSecuritySection() {
        importWallet()
        openSearch()
        rule.onNodeWithTag("global-search-field").performTextInput("ETH")
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline && tagCount("global-search-token-1:native") == 0) {
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertTrue("the held native ETH hit never appeared", tagCount("global-search-token-1:native") > 0)
        rule.onNodeWithTag("global-search-token-1:native").performClick()
        // Let the page + market load settle, scroll the whole
        // page, and confirm no Security section exists anywhere.
        Thread.sleep(8_000)
        rule.waitForIdle()
        repeat(4) {
            rule.onRoot().performTouchInput { swipeUp() }
            rule.waitForIdle()
        }
        assertEquals(
            "a native asset has no contract to read — no section",
            0,
            tagCount("token-security"),
        )
        save("pr2-live-native-eth.png")
    }
}
