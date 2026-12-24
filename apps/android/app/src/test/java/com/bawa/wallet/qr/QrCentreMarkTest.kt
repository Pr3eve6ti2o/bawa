package com.bawa.wallet.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.RGBLuminanceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MK-1 (teardown move 4): the styled QR's geometry pins, and
 * the decodability proof. The worst-case test blacks out the
 * ENTIRE centre-mark patch — strictly more occlusion than the
 * real mark (a white ground with the owl at 72% of the patch)
 * — and the code must still decode to the exact payload. The
 * instrumented MK1StyledQrTest separately decodes the real
 * renderer with the real mascot bitmap.
 */
class QrCentreMarkTest {

    @Test
    fun regionIsCentredOddAndAFifthToAQuarterWide() {
        for (grid in listOf(21, 25, 41, 100, 512, 1024)) {
            val region = QrCentreMark.regionFor(grid)
            // Centred: the margins differ by at most one cell.
            val left = region.start
            val right = grid - region.end
            assertTrue("grid $grid", kotlin.math.abs(left - right) <= 1)
            // Odd side, so the patch centres on the middle cell.
            assertEquals("grid $grid", 1, region.size % 2)
            // ~26% of the width — inside EC-H's budget.
            val fraction = region.size.toFloat() / grid
            assertTrue("grid $grid fraction $fraction", fraction in 0.20f..0.27f)
        }
    }

    @Test
    fun highEcEncodeDecodesPlain() {
        val payload = "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb@1?value=100000000000000000"
        assertEquals(payload, decode(QrCode.encodeHighEc(payload)))
    }

    @Test
    fun worstCasePatchBlackoutStillDecodes() {
        // EVM + BTC + SOL receive payloads, the shapes the
        // styled renderer actually draws.
        val payloads = listOf(
            "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb@1?value=100000000000000000",
            "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
            "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
        )
        for (payload in payloads) {
            val matrix = QrCode.encodeHighEc(payload)
            val region = QrCentreMark.regionFor(matrix.size)
            // Black out the whole patch — every cell, the worst
            // occlusion the mark could ever cause.
            for (y in region.start until region.end) {
                for (x in region.start until region.end) {
                    matrix[y][x] = true
                }
            }
            assertEquals(payload, decode(matrix))
        }
    }

    @Test
    fun whitePatchWithDenseMarkStillDecodes() {
        // Closer to the real render: white patch, and inside it
        // a dense dark blob at the mark's 72% extent.
        val payload = "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb@8453"
        val matrix = QrCode.encodeHighEc(payload)
        val region = QrCentreMark.regionFor(matrix.size)
        for (y in region.start until region.end) {
            for (x in region.start until region.end) {
                matrix[y][x] = false
            }
        }
        val inset = (region.size * 0.14).toInt()
        for (y in region.start + inset until region.end - inset) {
            for (x in region.start + inset until region.end - inset) {
                matrix[y][x] = true
            }
        }
        assertEquals(payload, decode(matrix))
    }

    private fun decode(modules: Array<BooleanArray>): String {
        val width = modules[0].size
        val height = modules.size
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (modules[y][x]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        return QRCodeReader().decode(bitmap).text
    }
}
