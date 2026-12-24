package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.ReceiveContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.math.abs

/**
 * UI2-10 (DEEP-UI #6 + #7) — Receive parity, COMPONENT HARNESS
 * legs (the G15 pattern: the receive surfaces rendered
 * directly). The real-app legs live in
 * [UI2ReceiveParityRealAppTest] below.
 *
 * The pins:
 * - the EVM account line renders under the title, above the
 *   QR card, carrying exactly the label it is given — and it
 *   is the plan's single named word-growth exception: the
 *   semantics walk over the default fixture counts 41 words
 *   without the line and 43 with it (the +2 is the default
 *   account's name, Account 1). One setContent per method;
 *   the count pair is taken by state-driven recomposition
 *   inside one composition (the UI2-5 fix pattern), never by
 *   a second setContent.
 * - the NonEvm QR renders at 256 dp square — the EVM card's
 *   shipped size — for BTC and for SOL (bounds asserted in
 *   pixels against the rule's density).
 */
class UI2ReceiveParityTest {

    @get:Rule
    val rule = createComposeRule()

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Every visible Text value on the surface, in tree order
     *  (the UI2-5/UI2-9 walk, unchanged). */
    private fun surfaceTexts(): List<String> {
        val texts = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            if (SemanticsProperties.Text in node.config) {
                node.config[SemanticsProperties.Text].forEach { texts += it.text }
            }
            node.children.forEach(::walk)
        }
        walk(rule.onRoot().fetchSemanticsNode())
        return texts
    }

    private fun wordCount(): Int = surfaceTexts().sumOf { raw ->
        raw.split(Regex("\\s+")).count { it.isNotEmpty() }
    }

    @Test
    fun evmAccountLineAddsExactlyTwoWordsAboveTheCard() {
        var label by mutableStateOf<String?>(null)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    ReceiveContent(
                        address = address,
                        chain = Chain.ETHEREUM,
                        onChainChange = {},
                        symbol = "ETH",
                        decimals = 18,
                        tokenContract = null,
                        preselected = true,
                        onBack = {},
                        accountLabel = label,
                    )
                }
            }
        }
        // Without a label there is no line, and the fixture is
        // the pre-UI2-10 surface: Back 2 · Receive 1 · chip 1 ·
        // grouped address 10 · Copy 2 · warning 21 · Set
        // amount 2 · Share 2 = 41 by the walk.
        // DS-4 VM verification (recorded in branches/DS-4-button-states.md):
        // the copy action's settle label ("Copied") now stays
        // mounted in semantics beside "Copy" — the width
        // invariant — adding exactly 1 word to the walk. The
        // pins move 41 -> 42 and 43 -> 44; the invariant this
        // test guards (the account line adds exactly two
        // words) is unchanged.
        assertEquals(
            0,
            rule.onAllNodesWithTag("receive-account-line").fetchSemanticsNodes().size,
        )
        assertEquals(42, wordCount())

        label = "Account 1"
        rule.waitForIdle()
        val line = rule.onNodeWithTag("receive-account-line")
        line.assertIsDisplayed()
        rule.onNodeWithText("Account 1").assertIsDisplayed()
        // The plan's one flagged exception, pinned: +2 words,
        // no more (the line is the label alone — no chain, no
        // second address statement).
        assertEquals(44, wordCount())
        // Title + account line / QR card (spec §5.5): the line
        // sits above the QR.
        val lineBounds = line.fetchSemanticsNode().boundsInRoot
        val qrBounds = rule.onNodeWithContentDescription("Receive QR code")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "account line must sit above the QR card",
            lineBounds.bottom <= qrBounds.top,
        )
        save("ui2-receive-account-light.png")
    }

    @Test
    fun evmAccountLineRendersInDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    ReceiveContent(
                        address = address,
                        chain = Chain.ETHEREUM,
                        onChainChange = {},
                        symbol = "ETH",
                        decimals = 18,
                        tokenContract = null,
                        preselected = true,
                        onBack = {},
                        accountLabel = "Account 1",
                    )
                }
            }
        }
        rule.onNodeWithTag("receive-account-line").assertIsDisplayed()
        rule.onNodeWithText("Account 1").assertIsDisplayed()
        save("ui2-receive-account-dark.png")
    }

    // ---------- NonEvm QR at 256 dp ----------

    private fun vm(): WalletViewModel = WalletViewModel(
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            as WalletApplication,
    )

    private fun nonEvmItem(kind: String): WalletViewModel.NonEvmUi {
        val isBtc = kind == "BTC"
        return WalletViewModel.NonEvmUi(
            kind = kind,
            name = if (isBtc) "Bitcoin" else "Solana",
            symbol = kind,
            address = if (isBtc) {
                KeyEngine.btcAddress(SeedMaterial(mnemonic), 0)
            } else {
                KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
            },
            balanceRaw = BigInteger("250000000"),
            decimals = if (isBtc) 8 else 9,
            usdPrice = BigDecimal("100.00"),
            usdValue = BigDecimal("250.00"),
        )
    }

    private fun assertQrIs256Dp() {
        val bounds = rule.onNodeWithTag("nonevm-qr").fetchSemanticsNode().boundsInRoot
        val expected = with(rule.density) { 256.dp.toPx() }
        assertTrue(
            "QR width ${bounds.width}px, expected ${expected}px (256 dp)",
            abs(bounds.width - expected) < 2f,
        )
        assertTrue(
            "QR height ${bounds.height}px, expected ${expected}px (256 dp)",
            abs(bounds.height - expected) < 2f,
        )
    }

    @Test
    fun btcQrIs256Dp() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(vm(), nonEvmItem("BTC"), onBack = {})
                }
            }
        }
        assertQrIs256Dp()
        save("ui2-receive-btc-256-light.png")
    }

    @Test
    fun solQrIs256Dp() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(vm(), nonEvmItem("SOL"), onBack = {})
                }
            }
        }
        assertQrIs256Dp()
        save("ui2-receive-sol-256-light.png")
    }
}

/**
 * UI2-10 — REAL-APP legs (the DU5ReceiveTest pattern): the
 * account line on the production Receive screen, fed by the
 * VM's current account (the imported test wallet's index-0
 * account, named Account 1 by B21), and the BTC receive at
 * 256 dp in the app itself — the light NonEvm capture that
 * retires the mk4 harness-backdrop anomaly, per the plan's
 * acceptance. Dark via the VU4 appearance picker, restored
 * to System at the end.
 */
@OptIn(ExperimentalTestApi::class)
class UI2ReceiveParityRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun importWallet() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(mnemonic)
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
        rule.waitForHomeTotal(20_000)
    }

    private fun openEthReceive() {
        rule.waitUntilExactlyOneExists(hasTestTag("receive-asset-evm-1-native"), 15_000)
        rule.onNodeWithTag("receive-asset-evm-1-native").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("receive-network-chip"), 10_000)
    }

    @Test
    fun receiveParityInTheRealApp() {
        importWallet()
        tapNav("Receive")
        openEthReceive()
        // The account line, fed by the VM's current account.
        rule.waitUntilExactlyOneExists(hasTestTag("receive-account-line"), 10_000)
        rule.onNodeWithTag("receive-account-line").assertIsDisplayed()
        rule.onNodeWithText("Account 1").assertIsDisplayed()
        save("ui2-receive-account-realapp-light.png")

        // BTC receive in the app: the QR at the EVM weight.
        rule.onNodeWithText("← Back").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("receive-asset-nonevm-btc"), 10_000)
        // The BTC row sits below the fold in the list's
        // scrolling column; scroll it into view first (the
        // DU5 lesson — a bare click there is silently dropped).
        rule.onNodeWithTag("receive-asset-nonevm-btc").performScrollTo()
        rule.onNodeWithTag("receive-asset-nonevm-btc").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("nonevm-qr"), 10_000)
        val bounds = rule.onNodeWithTag("nonevm-qr").fetchSemanticsNode().boundsInRoot
        val expected = with(rule.density) { 256.dp.toPx() }
        assertTrue(
            "real-app BTC QR width ${bounds.width}px, expected ${expected}px (256 dp)",
            abs(bounds.width - expected) < 2f,
        )
        assertTrue(
            "real-app BTC QR height ${bounds.height}px, expected ${expected}px (256 dp)",
            abs(bounds.height - expected) < 2f,
        )
        save("ui2-receive-btc-realapp-light.png")
        rule.onNodeWithText("← Portfolio").performClick()

        // Dark via the appearance picker; restore System.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System", substring = true), 10_000)
        rule.onNodeWithText("Appearance: System").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        tapNav("Receive")
        openEthReceive()
        rule.waitUntilExactlyOneExists(hasTestTag("receive-account-line"), 10_000)
        rule.onNodeWithText("Account 1").assertIsDisplayed()
        save("ui2-receive-account-realapp-dark.png")
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        rule.onNodeWithText("Appearance: Dark").performClick()
        rule.onNodeWithText("System").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System"), 10_000)
    }
}
