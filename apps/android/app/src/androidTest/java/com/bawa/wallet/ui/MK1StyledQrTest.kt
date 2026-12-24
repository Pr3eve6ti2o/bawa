package com.bawa.wallet.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MK-1 (teardown move 4): the decisive styled-QR proof — the
 * REAL renderer ([StyledQrBitmap]) drawing the REAL mascot
 * bitmap into an EC-H code, decoded back with ZXing's reader.
 * If the centre mark ever broke scannability, this fails. (The
 * JVM QrCentreMarkTest proves the strictly-worse case: the
 * whole patch blacked out.)
 */
@RunWith(AndroidJUnit4::class)
class MK1StyledQrTest {

    private fun decode(bitmap: Bitmap): String {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }

    @Test
    fun styledQrWithRealMascotDecodes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mark = BitmapFactory.decodeResource(context.resources, R.drawable.wallet_splash)
        val payloads = listOf(
            // EIP-681 with an amount (the Receive request QR).
            "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb@1?value=100000000000000000",
            // Bare EVM address (the plain Receive QR).
            "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            // BTC + SOL (the NonEvm QR).
            "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
            "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
        )
        for (payload in payloads) {
            val bitmap = StyledQrBitmap.render(payload, mark)
            assertEquals(payload, decode(bitmap))
        }
    }
}
