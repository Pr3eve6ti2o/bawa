package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.AnimatedMascot
import com.bawa.wallet.ui.screens.NonEvmReceiveContent
import com.bawa.wallet.ui.screens.ReceiveContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * ICON-QR: animated centred-logo QR decode + captures,
 * unified Receive across families, Light/Dark/Night,
 * wallet-icon animation frames.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class IconQrCaptureTest {
    @get:Rule val rule = createComposeRule()
    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    private fun save(name: String, bitmap: Bitmap) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun decode(bitmap: Bitmap): String {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val hints = mapOf(
            com.google.zxing.DecodeHintType.TRY_HARDER to true,
            com.google.zxing.DecodeHintType.POSSIBLE_FORMATS to
                listOf(com.google.zxing.BarcodeFormat.QR_CODE),
        )
        return try {
            QRCodeReader().decode(
                BinaryBitmap(HybridBinarizer(
                    RGBLuminanceSource(bitmap.width, bitmap.height, pixels))), hints,
            ).text
        } catch (e: com.google.zxing.NotFoundException) {
            QRCodeReader().decode(
                BinaryBitmap(com.google.zxing.common.GlobalHistogramBinarizer(
                    RGBLuminanceSource(bitmap.width, bitmap.height, pixels))), hints,
            ).text
        }
    }

    private fun nonEvm(kind: String, name: String, symbol: String, addr: String) =
        WalletViewModel.NonEvmUi(
            kind = kind, name = name, symbol = symbol, address = addr,
            balanceRaw = BigInteger.ZERO, decimals = 8,
            usdPrice = BigDecimal.ONE, usdValue = BigDecimal.ZERO,
        )

    @Test
    fun qrCentredDecodesAndCaptures() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cases = listOf(
            Triple("ETH", 1L, null as String?) to address,
            Triple("USDC", 1L, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48") to
                "ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/transfer?address=$address&uint256=115792089237316195423570985008687907853269984665640564039457584007913129639935",
            Triple("BTC", -1L, null as String?) to "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
            Triple("SOL", -2L, null as String?) to "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
        )
        var current by mutableStateOf(cases.first())
        rule.setContent {
            val (asset, payload) = current
            val mark = QrCentreMarks.bitmap(
                context, QrCentreMarks.resolve(asset.first, asset.second, asset.third),
            )
            Box(Modifier.background(Color.White).padding(24.dp).testTag("qr-card")) {
                HouseQr(payload, mark, "Receive QR code", Modifier.size(256.dp))
            }
        }
        for ((asset, payload) in cases) {
            rule.runOnIdle { current = asset to payload }
            rule.waitForIdle()
            val bitmap = rule.onNodeWithTag("qr-card").captureToImage().asAndroidBitmap()
            save("iconqr-qr-${asset.first}.png", bitmap)
            assertEquals("payload ${asset.first}", payload, decode(bitmap))
        }
    }

    @Test
    fun unifiedReceiveFamiliesAndModes() {
        var mode by mutableStateOf("light")
        var family by mutableStateOf("evm")
        rule.setContent {
            BawaWalletTheme(
                darkTheme = mode != "light",
                nightTheme = mode == "night",
            ) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    when (family) {
                        "evm" -> ReceiveContent(
                            address = address, chain = Chain.ETHEREUM,
                            onChainChange = {}, symbol = "ETH", decimals = 18,
                            tokenContract = null, preselected = true, onBack = {},
                            accountLabel = "Account 1",
                        )
                        "btc" -> NonEvmReceiveContent(
                            nonEvm("BTC", "Bitcoin", "BTC",
                                "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6"),
                            onBack = {}, accountLabel = "Account 1",
                        )
                        "sol" -> NonEvmReceiveContent(
                            nonEvm("SOL", "Solana", "SOL",
                                "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx"),
                            onBack = {}, accountLabel = "Account 1",
                        )
                        "xrp" -> NonEvmReceiveContent(
                            nonEvm("XRP", "XRP Ledger", "XRP",
                                "rEb8TK3gBgk5auZkwc6sHnwrGVJH8DuaLh"),
                            onBack = {}, accountLabel = "Account 1",
                        )
                        else -> NonEvmReceiveContent(
                            nonEvm("ATOM", "Cosmos Hub", "ATOM",
                                "cosmos1hsk6jryyqjfhp5dhc55tc9jtckygx0eph6dd02"),
                            onBack = {}, accountLabel = "Account 1",
                        )
                    }
                }
            }
        }
        for (fam in listOf("evm", "btc", "sol", "xrp", "atom")) {
            rule.runOnIdle { family = fam; mode = "light" }
            rule.waitForIdle()
            save("iconqr-receive-$fam-light.png",
                rule.onRoot().captureToImage().asAndroidBitmap())
        }
        for (m in listOf("dark", "night")) {
            rule.runOnIdle { family = "btc"; mode = m }
            rule.waitForIdle()
            save("iconqr-receive-btc-$m.png",
                rule.onRoot().captureToImage().asAndroidBitmap())
            rule.runOnIdle { family = "evm" }
            rule.waitForIdle()
            save("iconqr-receive-evm-$m.png",
                rule.onRoot().captureToImage().asAndroidBitmap())
        }
    }

    @Test
    fun walletAnimationFrames() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.padding(48.dp).testTag("wallet-anim")) {
                        AnimatedMascot(200.dp)
                    }
                }
            }
        }
        for ((i, ms) in listOf(0L, 180L, 420L, 900L).withIndex()) {
            rule.mainClock.advanceTimeBy(ms)
            save("iconqr-wallet-frame$i.png",
                rule.onNodeWithTag("wallet-anim").captureToImage().asAndroidBitmap())
        }
        rule.mainClock.autoAdvance = true
    }
}
