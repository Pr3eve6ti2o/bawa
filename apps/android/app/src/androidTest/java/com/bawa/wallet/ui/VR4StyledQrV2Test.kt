package com.bawa.wallet.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.qr.PaymentUri
import com.bawa.wallet.qr.QrCentreMark
import com.bawa.wallet.qr.QrCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigInteger

/**
 * VR-4 (visual redesign spec section 3.4): the Android half
 * of the decode-proof suite — the REAL Bitmap wrapper
 * ([StyledQrBitmap]) drawing the REAL mascot drawable,
 * decoded back with ZXing's reader, for every payload class
 * the receive surfaces produce. The JVM StyledQrV2Test
 * proves the same renders at the pure-raster level (plus
 * the fallback dispatch); this class proves the production
 * entry points themselves:
 *
 * - the rounded v2 form decodes for every class (the styled
 *   form passes on its own, not via the fallback);
 * - the production render returns exactly the rounded form
 *   for every class (sameAs — the self-check did not fall
 *   back);
 * - the square fallback form decodes for every class;
 * - the rounded form still decodes with the medallion disc
 *   painted solid black (the EC-H proof against the real
 *   render, the MK1StyledQrTest pattern in v2's form).
 */
@RunWith(AndroidJUnit4::class)
class VR4StyledQrV2Test {

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

    private val payloads: List<String> = listOf(
        PaymentUri.buildReceivePayload(address, Chain.ETHEREUM),
        PaymentUri.buildReceivePayload(address, Chain.BASE, BigInteger("100000000000000000")),
        PaymentUri.buildTokenReceivePayload(address, Chain.BASE, usdc, BigInteger("1500000")),
        PaymentUri.buildTokenReceivePayload(
            address, Chain.ETHEREUM, usdc,
            BigInteger("115792089237316195423570985008687907853269984665640564039457584007913129639935"),
        ),
        "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
        "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
    )

    private fun mark(): Bitmap {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return BitmapFactory.decodeResource(context.resources, R.drawable.wallet_splash)
    }

    private fun decode(bitmap: Bitmap): String {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }

    @Test
    fun roundedRenderWithRealMascotDecodesEveryPayloadClass() {
        val mark = mark()
        for (payload in payloads) {
            val bitmap = StyledQrBitmap.renderRounded(payload, mark)
            assertEquals(payload, decode(bitmap))
        }
    }

    @Test
    fun productionRenderChoosesTheRoundedForm() {
        val mark = mark()
        for (payload in payloads) {
            val chosen = StyledQrBitmap.render(payload, mark)
            val rounded = StyledQrBitmap.renderRounded(payload, mark)
            assertTrue(
                "production render fell back for payload $payload",
                chosen.sameAs(rounded),
            )
            assertEquals(payload, decode(chosen))
        }
    }

    @Test
    fun squareRenderWithRealMascotDecodesEveryPayloadClass() {
        val mark = mark()
        for (payload in payloads) {
            val bitmap = StyledQrBitmap.renderSquare(payload, mark)
            assertEquals(payload, decode(bitmap))
        }
    }

    @Test
    fun roundedRenderSurvivesTheMedallionBlackedOut() {
        val mark = mark()
        for (payload in payloads) {
            val rendered = StyledQrBitmap.renderRounded(payload, mark)
            val blacked = rendered.copy(Bitmap.Config.ARGB_8888, true)
            val total = QrCode.encodeModulesHighEc(payload).size
            val scale = blacked.width / total
            val region = QrCentreMark.regionFor(total)
            val radius = region.size * scale / 2f
            val canvas = Canvas(blacked)
            val paint = Paint().apply { color = Color.BLACK }
            canvas.drawCircle(
                blacked.width / 2f, blacked.height / 2f, radius, paint,
            )
            assertEquals(payload, decode(blacked))
        }
    }
}
