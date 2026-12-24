package com.bawa.wallet.qr

import androidx.compose.ui.graphics.Color
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.theme.BrandColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger
import kotlin.math.hypot
import kotlin.math.max

/**
 * VR-4 (visual redesign spec section 3.4): the decode-proof
 * suite for StyledQr v2 — the acceptance the spec calls
 * non-negotiable. It renders the REAL v2 rasteriser
 * ([StyledQrRaster], the exact code the device wraps in a
 * Bitmap) with the REAL owl (the shipped mascot PNG, read
 * from the res tree and decoded by the suite's own PNG
 * reader — see decodePng), across every
 * payload class the receive surfaces produce, and decodes
 * the renders back with ZXing's reader:
 *
 * - the module grid is pinned structurally (odd side, the
 *   writer's 4-module quiet ring all light, the finder
 *   templates exact at the three corners) and by decode
 *   equality with the scaled EC-H encode, so the geometry
 *   the v2 shapes assume is proven, not presumed;
 * - the rounded render decodes for every payload class;
 * - it still decodes with the whole medallion disc blacked
 *   out (the EC-H proof, in v2's form — the disc covers
 *   strictly less than the MK-1 patch whose blackout
 *   QrCentreMarkTest already proves);
 * - the production dispatch returns the rounded form for
 *   every supported class (the fallback does not fire), and
 *   the fallback itself is driven with genuinely
 *   undecodable and wrong-text rounded results and shown
 *   to substitute the square form, which also decodes for
 *   every class;
 * - the quiet zone band is paper in both forms, and the
 *   style constants (ink, radius, hero stops) are pinned
 *   against the spec values and BrandColors.
 *
 * The QR plate is white in both themes (spec section 3.4),
 * so the raster is one and the same in light and dark; the
 * theme axis is proven at the surface level by the
 * instrumented VR4ReceiveQrTest captures. The instrumented
 * VR4StyledQrV2Test separately proves the Android wrapper
 * with the real drawable resource.
 */
class StyledQrV2Test {

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

    /** Every payload class the receive surfaces produce, in
     *  the exact shapes the app's own builders produce them. */
    private val payloads: List<String> = listOf(
        // Bare EVM receive (the plain Receive QR).
        PaymentUri.buildReceivePayload(address, Chain.ETHEREUM),
        // EIP-681 with a native amount (the request QR).
        PaymentUri.buildReceivePayload(address, Chain.BASE, BigInteger("100000000000000000")),
        // EIP-681 token transfer request (the token request QR).
        PaymentUri.buildTokenReceivePayload(address, Chain.BASE, usdc, BigInteger("1500000")),
        // The longest supported payload: a token transfer
        // carrying the maximum uint256.
        PaymentUri.buildTokenReceivePayload(
            address, Chain.ETHEREUM, usdc,
            BigInteger("115792089237316195423570985008687907853269984665640564039457584007913129639935"),
        ),
        // BTC + SOL receive (the NonEvm QR payloads are the
        // bare addresses).
        "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
        "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx",
    )

    /** The real owl raster for the decode proof.
     *  DEEP-FIX (DL-220): loaded from the test classpath —
     *  `src/test/resources/mascot_owl.png`. The glossy owl was
     *  retired from res/ (drawn owl everywhere user-visible);
     *  this archived copy stays as the decode-proof fixture so
     *  the proof itself is unchanged. */
    private class Owl(val pixels: IntArray, val width: Int, val height: Int)

    private val owl: Owl by lazy {
        val stream = javaClass.classLoader?.getResourceAsStream("mascot_owl.png")
        if (stream == null) {
            fail("mascot_owl.png not found on the test classpath")
        }
        decodePng(stream!!.readBytes())
    }

    /** Minimal PNG reader for the shipped owl. The batch as
     *  implemented read the file with javax.imageio, which is
     *  not on the Android unit-test compile classpath (the
     *  platform is android.jar) — first VM compile failed on
     *  exactly that import. Repair, recorded: the suite now
     *  decodes the PNG itself with java.util.zip (which is on
     *  the classpath). The PNG's format is pinned from its
     *  IHDR (720x720, 8-bit, colour type 2 = RGB, no
     *  interlace) and asserted at read time, so a format
     *  change fails loudly instead of decoding garbage. The
     *  returned pixels are the same ARGB values (alpha
     *  opaque) the ImageIO read produced. */
    private fun decodePng(bytes: ByteArray): Owl {
        require(bytes.size > 8 && bytes[0] == 0x89.toByte()) { "not a PNG" }
        var pos = 8
        var width = 0
        var height = 0
        val idat = java.io.ByteArrayOutputStream()
        fun u32(at: Int): Int =
            ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or
                ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)
        while (pos + 8 <= bytes.size) {
            val len = u32(pos)
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            when (type) {
                "IHDR" -> {
                    width = u32(pos + 8)
                    height = u32(pos + 12)
                    require(
                        bytes[pos + 16].toInt() == 8 && bytes[pos + 17].toInt() == 2 &&
                            bytes[pos + 20].toInt() == 0,
                    ) { "owl PNG format changed (bit depth / colour type / interlace)" }
                }
                "IDAT" -> idat.write(bytes, pos + 8, len)
            }
            pos += 12 + len
        }
        val raw = ByteArray(height * (1 + width * 3))
        val inflater = java.util.zip.Inflater()
        inflater.setInput(idat.toByteArray())
        var off = 0
        while (off < raw.size) {
            val n = inflater.inflate(raw, off, raw.size - off)
            if (n == 0) break
            off += n
        }
        inflater.end()
        require(off == raw.size) { "owl PNG inflate short: $off of ${raw.size}" }
        val pixels = IntArray(width * height)
        val bpp = 3
        val stride = width * bpp
        var prev = ByteArray(stride)
        for (y in 0 until height) {
            val rowOff = y * (1 + stride)
            val filter = raw[rowOff].toInt()
            val line = ByteArray(stride)
            for (x in 0 until stride) {
                val a = if (x >= bpp) line[x - bpp].toInt() and 0xFF else 0
                val b = prev[x].toInt() and 0xFF
                val c = if (x >= bpp) prev[x - bpp].toInt() and 0xFF else 0
                val v = raw[rowOff + 1 + x].toInt() and 0xFF
                line[x] = when (filter) {
                    0 -> v
                    1 -> (v + a) and 0xFF
                    2 -> (v + b) and 0xFF
                    3 -> (v + (a + b) / 2) and 0xFF
                    4 -> {
                        val p = a + b - c
                        val pa = kotlin.math.abs(p - a)
                        val pb = kotlin.math.abs(p - b)
                        val pc = kotlin.math.abs(p - c)
                        val pr = if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
                        (v + pr) and 0xFF
                    }
                    else -> error("unknown PNG filter $filter")
                }.toByte()
            }
            for (x in 0 until width) {
                val r = line[x * 3].toInt() and 0xFF
                val g = line[x * 3 + 1].toInt() and 0xFF
                val bch = line[x * 3 + 2].toInt() and 0xFF
                pixels[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bch
            }
            prev = line
        }
        return Owl(pixels, width, height)
    }

    private fun decode(pixels: IntArray, size: Int): String {
        val source = RGBLuminanceSource(size, size, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }

    @Test
    fun styleConstantsAreTheSpecValues() {
        assertEquals(0xFF17172E.toInt(), StyledQrStyle.INK)
        assertEquals(0xFFFFFFFF.toInt(), StyledQrStyle.PAPER)
        assertEquals(0.30f, StyledQrStyle.MODULE_RADIUS_FRACTION, 0f)
        assertEquals(4, StyledQrStyle.QUIET_MODULES)
        assertTrue(
            StyledQrStyle.HERO_STOPS.contentEquals(
                intArrayOf(0xFF312E81.toInt(), 0xFF4F46E5.toInt(), 0xFF7C3AED.toInt()),
            ),
        )
        // The raster's stops ARE the theme's hero stops (the
        // duplication across the pure boundary cannot drift).
        assertEquals(Color(0xFF312E81), BrandColors.HeroStart)
        assertEquals(Color(0xFF4F46E5), BrandColors.HeroMid)
        assertEquals(Color(0xFF7C3AED), BrandColors.HeroEnd)
        assertEquals(StyledQrStyle.HERO_STOPS[0], StyledQrStyle.heroGradientColor(0f))
        assertEquals(StyledQrStyle.HERO_STOPS[1], StyledQrStyle.heroGradientColor(0.5f))
        assertEquals(StyledQrStyle.HERO_STOPS[2], StyledQrStyle.heroGradientColor(1f))
    }

    @Test
    fun moduleGridIsTheTrueModuleMatrix() {
        val q = StyledQrStyle.QUIET_MODULES
        for (payload in payloads) {
            val modules = QrCode.encodeModulesHighEc(payload)
            val total = modules.size
            assertEquals("payload $payload", 1, total % 2)
            assertTrue("payload $payload", total in 29..193)
            // The quiet ring is all light, exactly q wide.
            for (y in 0 until total) {
                for (x in 0 until total) {
                    if (x < q || y < q || x >= total - q || y >= total - q) {
                        assertTrue("quiet cell ($x,$y) of $payload", !modules[y][x])
                    }
                }
            }
            // The finder templates are exact at the three
            // corners: dark border, light ring, dark 3x3 core.
            for ((ox, oy) in StyledQrGeometry.finderOrigins(total)) {
                for (dy in 0 until 7) {
                    for (dx in 0 until 7) {
                        val expected = dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                            (dx in 2..4 && dy in 2..4)
                        assertEquals(
                            "finder cell ($dx,$dy) of $payload",
                            expected, modules[oy + dy][ox + dx],
                        )
                    }
                }
            }
            // And the grid carries the same content as the
            // scaled encode the v1 renderer drew: both decode
            // back to the payload.
            assertEquals(payload, decodeModules(modules))
            assertEquals(payload, decodeModules(QrCode.encodeHighEc(payload)))
        }
    }

    @Test
    fun roundedRenderDecodesEveryPayloadClass() {
        for (payload in payloads) {
            val result = StyledQrRaster.renderRounded(payload, owl.pixels, owl.width, owl.height)
            assertEquals(StyledQrRaster.Style.ROUNDED, result.style)
            assertEquals(payload, decode(result.pixels, result.size))
        }
    }

    @Test
    fun roundedRenderSurvivesTheMedallionBlackedOut() {
        for (payload in payloads) {
            val result = StyledQrRaster.renderRounded(payload, owl.pixels, owl.width, owl.height)
            val total = QrCode.encodeModulesHighEc(payload).size
            val scale = result.size / total
            val region = QrCentreMark.regionFor(total)
            val radius = region.size * scale / 2f
            val centre = result.size / 2f
            val blacked = result.pixels.copyOf()
            for (py in 0 until result.size) {
                for (px in 0 until result.size) {
                    if (hypot(px + 0.5f - centre, py + 0.5f - centre) <= radius) {
                        blacked[py * result.size + px] = StyledQrStyle.INK
                    }
                }
            }
            assertEquals(payload, decode(blacked, result.size))
        }
    }

    @Test
    fun dispatchChoosesRoundedForEverySupportedPayload() {
        for (payload in payloads) {
            val chosen = StyledQrRaster.render(payload, owl.pixels, owl.width, owl.height)
            val rounded = StyledQrRaster.renderRounded(payload, owl.pixels, owl.width, owl.height)
            assertEquals(StyledQrRaster.Style.ROUNDED, chosen.style)
            assertTrue(chosen.pixels.contentEquals(rounded.pixels))
            assertEquals(payload, decode(chosen.pixels, chosen.size))
        }
    }

    @Test
    fun fallbackReplacesARoundedRenderThatDoesNotDecodeToThePayload() {
        for (payload in payloads) {
            val square: () -> StyledQrRaster.Result =
                { StyledQrRaster.renderSquare(payload, owl.pixels, owl.width, owl.height) }
            // A blank rounded render: decodes to nothing.
            val total = QrCode.encodeModulesHighEc(payload).size
            val scale = max(1, StyledQrStyle.TARGET_PX / total)
            val blankSize = total * scale
            val blank = StyledQrRaster.Result(
                IntArray(blankSize * blankSize) { StyledQrStyle.PAPER },
                blankSize, StyledQrRaster.Style.ROUNDED,
            )
            val fromBlank = StyledQrRaster.selectRender(blank, payload, square)
            assertEquals(StyledQrRaster.Style.SQUARE, fromBlank.style)
            assertEquals(payload, decode(fromBlank.pixels, fromBlank.size))
            // A rounded render of a DIFFERENT payload: decodes
            // cleanly, to the wrong text — still replaced.
            val other = payloads.first { it != payload }
            val wrong = StyledQrRaster.renderRounded(other, owl.pixels, owl.width, owl.height)
            val fromWrong = StyledQrRaster.selectRender(wrong, payload, square)
            assertEquals(StyledQrRaster.Style.SQUARE, fromWrong.style)
            assertEquals(payload, decode(fromWrong.pixels, fromWrong.size))
        }
    }

    @Test
    fun squareRenderDecodesEveryPayloadClass() {
        for (payload in payloads) {
            val result = StyledQrRaster.renderSquare(payload, owl.pixels, owl.width, owl.height)
            assertEquals(StyledQrRaster.Style.SQUARE, result.style)
            assertEquals(payload, decode(result.pixels, result.size))
        }
    }

    @Test
    fun quietZoneBandIsPaperInBothForms() {
        val q = StyledQrStyle.QUIET_MODULES
        for (payload in payloads) {
            val total = QrCode.encodeModulesHighEc(payload).size
            val renders = listOf(
                StyledQrRaster.renderRounded(payload, owl.pixels, owl.width, owl.height),
                StyledQrRaster.renderSquare(payload, owl.pixels, owl.width, owl.height),
            )
            for (result in renders) {
                val band = q * (result.size / total)
                for (py in 0 until result.size) {
                    for (px in 0 until result.size) {
                        if (px < band || py < band ||
                            px >= result.size - band || py >= result.size - band
                        ) {
                            assertEquals(
                                "quiet pixel ($px,$py) of $payload",
                                StyledQrStyle.PAPER, result.pixels[py * result.size + px],
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun moduleCentresCarryTheMatrixInTheRoundedRender() {
        val q = StyledQrStyle.QUIET_MODULES
        for (payload in payloads) {
            val modules = QrCode.encodeModulesHighEc(payload)
            val total = modules.size
            val result = StyledQrRaster.renderRounded(payload, owl.pixels, owl.width, owl.height)
            val scale = result.size / total
            fun centrePixel(mx: Int, my: Int): Int {
                val px = mx * scale + scale / 2
                val py = my * scale + scale / 2
                return result.pixels[py * result.size + px]
            }
            // Finder core centre is ink; a separator module
            // beside the top-left finder is paper.
            assertEquals(StyledQrStyle.INK, centrePixel(q + 3, q + 3))
            assertEquals(StyledQrStyle.PAPER, centrePixel(q + 7, q + 3))
            // The first dark and first light data modules
            // outside the finders and the medallion's bounding
            // square carry the matrix at their centres (the
            // radius is below half a module, so centres are
            // never rounded away).
            val region = QrCentreMark.regionFor(total)
            fun excluded(mx: Int, my: Int): Boolean =
                StyledQrGeometry.inFinder(mx, my, total) ||
                    (mx in region.start until region.end && my in region.start until region.end)
            var darkChecked = false
            var lightChecked = false
            for (my in 0 until total) {
                for (mx in 0 until total) {
                    if (excluded(mx, my)) continue
                    if (modules[my][mx] && !darkChecked) {
                        assertEquals(StyledQrStyle.INK, centrePixel(mx, my))
                        darkChecked = true
                    }
                    if (!modules[my][mx] && !lightChecked) {
                        assertEquals(StyledQrStyle.PAPER, centrePixel(mx, my))
                        lightChecked = true
                    }
                }
            }
            assertTrue(darkChecked && lightChecked)
        }
    }

    /** Decodes a boolean module matrix directly (the
     *  QrCentreMarkTest helper's shape). */
    private fun decodeModules(modules: Array<BooleanArray>): String {
        // Rendered at 8 px per cell: ZXing's detector cannot
        // lock onto a 1 px-per-module image (moduleGridIsThe-
        // TrueModuleMatrix threw NotFoundException at first
        // VM verification) — the same reason the production
        // raster renders at an integer scale into hundreds
        // of px. The upscale is nearest-neighbour, so the
        // grid content asserted is bit-identical; only the
        // fixture's presentation scale changed. Recorded at
        // VR-4 verification.
        val scale = 8
        val width = modules[0].size * scale
        val height = modules.size * scale
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] =
                    if (modules[y / scale][x / scale]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        return QRCodeReader().decode(bitmap).text
    }
}
