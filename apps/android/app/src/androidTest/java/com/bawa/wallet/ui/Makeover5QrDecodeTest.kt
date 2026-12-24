package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.qr.PaymentUri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigInteger

/**
 * Makeover V: Receive QR centre = selected asset logo.
 * Decode proof with the real bundled logos (USDC family,
 * Optimism chain, BTC brand, monogram fallback) over the
 * longest payload classes, rounded form directly — the
 * styled render passes on its own, not via fallback.
 */
@RunWith(AndroidJUnit4::class)
class Makeover5QrDecodeTest {

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

    private fun decode(bitmap: Bitmap): String {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }

    @Test
    fun assetLogoCentresDecodeEveryPayloadClass() {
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
        for ((asset, payload) in cases) {
            val mark = QrCentreMarks.bitmap(
                context,
                QrCentreMarks.resolve(asset.first, asset.second, asset.third),
            )
            assertEquals(payload, decode(StyledQrBitmap.renderRounded(payload, mark)))
            assertEquals(payload, decode(StyledQrBitmap.render(payload, mark)))
            assertEquals(payload, decode(StyledQrBitmap.renderSquare(payload, mark)))
        }
    }
}
