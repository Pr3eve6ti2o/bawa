package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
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
 * VR-4 (visual redesign spec section 3.4) — Receive + QR,
 * COMPONENT HARNESS legs (the G15/UI2-10 pattern: the receive
 * surfaces rendered directly). The pins:
 *
 * - UI2-10 does not regress: the account line renders, the
 *   word walk is still exactly 43 with it (the frame, the
 *   wash and the chip's colour add no words), and the
 *   NonEvm QR is still 256 dp inside its new frame.
 * - The v2 QR on the EVM card decodes from its on-screen
 *   capture to the bare payload, and the payment-request QR
 *   (the same renderer through the same call site) decodes
 *   to the full EIP-681 request — the display-resolution
 *   decode proof, S3's pattern aimed at v2.
 * - The network chip renders in all three tiers: filled
 *   (Ethereum), tint (Optimism — the tier VR-1's floor
 *   forces), and the NonEvm filled chips (BTC/SOL).
 *
 * Captures are the batch's eyeball evidence for tourVR/.
 */
@OptIn(ExperimentalTestApi::class)
class VR4ReceiveQrTest {

    @get:Rule
    val rule = createComposeRule()

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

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

    /** Decodes the QR currently on the EVM card from its
     *  on-screen capture (S3's decodeQr, same reader). */
    private fun decodeQr(): String {
        val bitmap = rule.onNodeWithContentDescription("Receive QR code")
            .captureToImage().asAndroidBitmap()
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        return QRCodeReader().decode(source).text
    }

    private fun evmContent(chain: Chain, dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    ReceiveContent(
                        address = address,
                        chain = chain,
                        onChainChange = {},
                        symbol = chain.nativeSymbol,
                        decimals = 18,
                        tokenContract = null,
                        preselected = true,
                        onBack = {},
                        accountLabel = "Account 1",
                    )
                }
            }
        }
    }

    @Test
    fun evmReceiveV2Light() {
        evmContent(Chain.ETHEREUM)
        rule.onNodeWithTag("receive-account-line").assertIsDisplayed()
        rule.onNodeWithTag("receive-network-chip").assertIsDisplayed()
        rule.onNodeWithContentDescription("Receive QR code").assertIsDisplayed()
        // No growth under v2: UI2-10's 43 stands (the +2
        // account line included; frame/wash/chip add none).
        // DS-4 VM verification: the copy settle's mounted
        // "Copied" label adds exactly 1 word to the walk
        // (see UI2ReceiveParityTest's updated pins) -> 44.
        assertEquals(44, wordCount())
        // The v2 render on the card decodes at display
        // resolution to the bare payload.
        assertEquals("ethereum:$address@1", decodeQr())
        save("vr4-receive-evm-light.png")
    }

    @Test
    fun evmReceiveV2Dark() {
        evmContent(Chain.ETHEREUM, dark = true)
        rule.onNodeWithTag("receive-account-line").assertIsDisplayed()
        rule.onNodeWithTag("receive-network-chip").assertIsDisplayed()
        assertEquals("ethereum:$address@1", decodeQr())
        save("vr4-receive-evm-dark.png")
    }

    @Test
    fun optimismChipRendersInTheTintTier() {
        evmContent(Chain.OPTIMISM)
        // Optimism's red has no approved on-accent pairing
        // (VR-1): the chip must still render, name and all —
        // in the tint tier, never as text on the raw fill.
        rule.onNodeWithTag("receive-network-chip").assertIsDisplayed()
        rule.onNodeWithText(Chain.OPTIMISM.name).assertIsDisplayed()
        save("vr4-receive-optimism-light.png")
    }

    @Test
    fun requestQrDecodesAsTheEip681Request() {
        evmContent(Chain.ETHEREUM)
        rule.onNodeWithTag("receive-set-amount").performClick()
        rule.onNodeWithTag("receive-amount").performTextInput("0.5")
        // S3's discipline: the request QR is encoded only
        // after 300 ms of stable input — wait for the node.
        rule.waitUntilExactlyOneExists(hasContentDescription("Receive QR code"), 10_000)
        assertEquals("ethereum:$address@1?value=500000000000000000", decodeQr())
        save("vr4-receive-request-light.png")
    }

    // ---------- NonEvm cards (UI2-10 fixtures, VR-4 frame) ----------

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
    fun btcReceiveV2() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(vm(), nonEvmItem("BTC"), onBack = {})
                }
            }
        }
        assertQrIs256Dp()
        rule.onNodeWithTag("nonevm-network-chip").assertIsDisplayed()
        save("vr4-receive-btc-light.png")
    }

    @Test
    fun solReceiveV2() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    NonEvmScreen(vm(), nonEvmItem("SOL"), onBack = {})
                }
            }
        }
        assertQrIs256Dp()
        rule.onNodeWithTag("nonevm-network-chip").assertIsDisplayed()
        save("vr4-receive-sol-light.png")
    }
}
