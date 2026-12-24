package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.qr.PaymentUri
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigInteger

/**
 * Makeover VI: the QRose-built HouseQr, decode-proven.
 * Renders the exact production composable at receive size
 * (256dp on a white card with quiet-zone padding), captures
 * it, and decodes with ZXing — short address, payment URI,
 * longest token payload, BTC, monogram fallback.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class Makeover6QrDecodeTest {

    @get:Rule
    val rule = createComposeRule()

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

    private fun decode(bitmap: Bitmap): String {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val hints = mapOf(
            com.google.zxing.DecodeHintType.TRY_HARDER to true,
            com.google.zxing.DecodeHintType.POSSIBLE_FORMATS to
                listOf(com.google.zxing.BarcodeFormat.QR_CODE),
        )
        return try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (e: com.google.zxing.NotFoundException) {
            QRCodeReader().decode(
                BinaryBitmap(com.google.zxing.common.GlobalHistogramBinarizer(source)), hints,
            ).text
        }
    }

    @Test
    fun houseQrDecodesEveryPayloadClass() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cases = listOf(
            Triple("ETH", 1L, null as String?) to
                PaymentUri.buildReceivePayload(address, Chain.ETHEREUM),
            Triple("ETH", 10L, null as String?) to
                PaymentUri.buildReceivePayload(address, Chain.OPTIMISM),
            Triple("USDC", 1L, usdc) to PaymentUri.buildTokenReceivePayload(
                address, Chain.ETHEREUM, usdc,
                BigInteger("115792089237316195423570985008687907853269984665640564039457584007913129639935"),
            ),
            Triple("BTC", -1L, null as String?) to
                "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
            Triple("XYZ", 31337L, null as String?) to address,
        )
        var current by androidx.compose.runtime.mutableStateOf(cases.first())
        rule.setContent {
            val (asset, payload) = current
            val mark = QrCentreMarks.bitmap(
                context,
                QrCentreMarks.resolve(asset.first, asset.second, asset.third),
            )
            Box(
                Modifier.background(Color.White).padding(24.dp).testTag("qr-card"),
            ) {
                HouseQr(
                    payload = payload,
                    mark = mark,
                    contentDescription = "Receive QR code",
                    modifier = Modifier.size(256.dp),
                )
            }
        }
        for ((asset, payload) in cases) {
            rule.runOnIdle { current = asset to payload }
            rule.waitForIdle()
            val bitmap = rule.onNodeWithTag("qr-card").captureToImage().asAndroidBitmap()
            val dir = InstrumentationRegistry.getInstrumentation()
                .targetContext.getExternalFilesDir(null)
            java.io.FileOutputStream(java.io.File(dir, "bh-qr-${asset.first}.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertEquals("payload for ${asset.first}", payload, decode(bitmap))
        }
    }
}
