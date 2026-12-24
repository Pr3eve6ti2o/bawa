package com.bawa.wallet.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * VR-4 (visual redesign spec section 3.4): the styled-QR v2
 * rasteriser — pure Kotlin over an ARGB pixel array, so the
 * JVM decode-proof suite renders the REAL v2 (this exact
 * code, the real centre-mark pixels) and the device side only wraps
 * the pixels in a Bitmap (see StyledQrBitmap). No Android
 * types, no string literals.
 *
 * What v2 draws, per the spec: data modules as rounded
 * squares at the pinned radius; the three finder patterns as
 * shapes with their exact 1:1:3:1:1 proportions and rounded
 * outer corners (finder modules are never drawn as modules);
 * the deep-indigo ink on the white plate; the writer's
 * 4-module quiet zone left entirely paper; the centre mark as a true
 * medallion — a white disc with a hero-gradient ring —
 * replacing MK-1's sticker patch. Payload bytes and the EC-H
 * level are untouched: the module matrix is
 * [QrCode.encodeModulesHighEc], the same content
 * [QrCode.encodeHighEc] scales.
 *
 * THE FALLBACK IS PART OF THE FEATURE (spec section 3.4):
 * [render] rasterises the rounded form, decodes its own
 * pixels with the same ZXing reader the test suites use, and
 * only returns the rounded form when it decodes back to the
 * exact payload. Any payload whose rounded render fails that
 * check is re-rasterised with square modules (the shipped v1
 * design at module resolution) and that is what renders.
 * Scannability outranks style, in code, not in judgement —
 * per payload, automatically, every render.
 */
object StyledQrRaster {

    /** Which form a [Result] carries. */
    enum class Style { ROUNDED, SQUARE }

    /** One rasterised code: ARGB pixels, [size] by [size]. */
    class Result(val pixels: IntArray, val size: Int, val style: Style)

    /**
     * The production entry: rounded v2, self-checked, with
     * the per-payload square fallback applied when the check
     * fails. The check runs on every render (once per payload
     * per composition, inside the caller's remember): a clean
     * synthetic decode is a few milliseconds, and it is the
     * price of the guarantee that what is on screen scans.
     */
    fun render(
        payload: String,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
    ): Result {
        val rounded = renderRounded(payload, markPixels, markWidth, markHeight)
        return selectRender(rounded, payload) {
            renderSquare(payload, markPixels, markWidth, markHeight)
        }
    }

    /**
     * The fallback decision, factored out so the suite can
     * drive it with a genuinely undecodable rounded result:
     * the rounded form is returned only when it decodes back
     * to [payload]; anything else — undecodable, or decodable
     * to a different text — is replaced by the square form.
     */
    fun selectRender(rounded: Result, payload: String, square: () -> Result): Result =
        if (decodesTo(rounded.pixels, rounded.size, payload)) rounded else square()

    /** The rounded v2 form, no self-check (the suite and the
     *  instrumented tests render this directly to prove the
     *  fallback is not what makes the fixtures pass). */
    fun renderRounded(
        payload: String,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
    ): Result = rasterise(payload, markPixels, markWidth, markHeight, rounded = true)

    /** The square fallback form: v1's design (square modules,
     *  white rounded patch, the centre mark inside it) drawn on the
     *  module matrix. MK-1 proved this class of render; the
     *  suite re-proves it here for every payload class. */
    fun renderSquare(
        payload: String,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
    ): Result = rasterise(payload, markPixels, markWidth, markHeight, rounded = false)

    /** True when [pixels] decode, with ZXing's reader, back
     *  to exactly [payload]. Any reader failure is a false. */
    fun decodesTo(pixels: IntArray, size: Int, payload: String): Boolean = try {
        val source = RGBLuminanceSource(size, size, pixels)
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text == payload
    } catch (e: ReaderException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    } catch (e: IndexOutOfBoundsException) {
        // B10: reader refusal, bad geometry, or a pixel
        // array shorter than size*size — all plain false,
        // so the square fallback still engages.
        false
    }

    private fun rasterise(
        payload: String,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
        rounded: Boolean,
    ): Result {
        val modules = QrCode.encodeModulesHighEc(payload)
        val total = modules.size
        val scale = max(1, StyledQrStyle.TARGET_PX / total)
        val size = total * scale
        val pixels = IntArray(size * size) { StyledQrStyle.PAPER }
        if (rounded) {
            drawFinders(pixels, size, total, scale)
            drawDataModules(pixels, size, modules, scale)
            drawMedallion(pixels, size, total, scale, markPixels, markWidth, markHeight)
        } else {
            drawSquareModules(pixels, size, modules, scale)
            drawPatch(pixels, size, total, scale, markPixels, markWidth, markHeight)
        }
        return Result(pixels, size, if (rounded) Style.ROUNDED else Style.SQUARE)
    }

    /** Fills a rounded square by the standard signed-distance
     *  test at pixel centres. A radius below half the side
     *  keeps the centre covered, which is what decoders
     *  sample. */
    private fun fillRoundedRect(
        pixels: IntArray,
        size: Int,
        left: Float,
        top: Float,
        side: Float,
        radius: Float,
        color: Int,
    ) {
        val x0 = floor(left).toInt().coerceAtLeast(0)
        val y0 = floor(top).toInt().coerceAtLeast(0)
        val x1 = ceil(left + side).toInt().coerceAtMost(size)
        val y1 = ceil(top + side).toInt().coerceAtMost(size)
        val cx = left + side / 2f
        val cy = top + side / 2f
        val half = side / 2f
        for (py in y0 until y1) {
            val qy = abs(py + 0.5f - cy) - (half - radius)
            for (px in x0 until x1) {
                val qx = abs(px + 0.5f - cx) - (half - radius)
                val outside = hypot(max(qx, 0f), max(qy, 0f))
                val inside = min(max(qx, qy), 0f)
                if (outside + inside <= radius) {
                    pixels[py * size + px] = color
                }
            }
        }
    }

    /** The three finders as shapes: ink outer square, paper
     *  ring, ink core — the exact 1:1:3:1:1 proportions of the
     *  module form, corners rounded per the pinned radii. */
    private fun drawFinders(pixels: IntArray, size: Int, total: Int, scale: Int) {
        val side = (StyledQrGeometry.FINDER_SIDE * scale).toFloat()
        val inset = scale.toFloat()
        for ((ox, oy) in StyledQrGeometry.finderOrigins(total)) {
            val left = (ox * scale).toFloat()
            val top = (oy * scale).toFloat()
            fillRoundedRect(
                pixels, size, left, top, side,
                StyledQrStyle.FINDER_RADIUS_MODULES * scale, StyledQrStyle.INK,
            )
            fillRoundedRect(
                pixels, size, left + inset, top + inset, side - 2 * inset,
                StyledQrStyle.FINDER_RING_RADIUS_MODULES * scale, StyledQrStyle.PAPER,
            )
            fillRoundedRect(
                pixels, size, left + 2 * inset, top + 2 * inset, side - 4 * inset,
                StyledQrStyle.FINDER_CORE_RADIUS_MODULES * scale, StyledQrStyle.INK,
            )
        }
    }

    /** Every dark module outside the finders as a rounded
     *  square (data, timing, alignment, format — one rule). */
    private fun drawDataModules(
        pixels: IntArray,
        size: Int,
        modules: Array<BooleanArray>,
        scale: Int,
    ) {
        val total = modules.size
        val radius = StyledQrStyle.MODULE_RADIUS_FRACTION * scale
        val side = scale.toFloat()
        for (my in 0 until total) {
            for (mx in 0 until total) {
                if (!modules[my][mx]) continue
                if (StyledQrGeometry.inFinder(mx, my, total)) continue
                fillRoundedRect(
                    pixels, size, (mx * scale).toFloat(), (my * scale).toFloat(),
                    side, radius, StyledQrStyle.INK,
                )
            }
        }
    }

    /** The square fallback's modules: full module squares,
     *  finders included — the v1 picture, cell for cell. */
    private fun drawSquareModules(
        pixels: IntArray,
        size: Int,
        modules: Array<BooleanArray>,
        scale: Int,
    ) {
        for (my in modules.indices) {
            for (mx in modules[my].indices) {
                if (!modules[my][mx]) continue
                val x0 = mx * scale
                val y0 = my * scale
                for (py in y0 until y0 + scale) {
                    val row = py * size
                    for (px in x0 until x0 + scale) {
                        pixels[row + px] = StyledQrStyle.INK
                    }
                }
            }
        }
    }

    /** The v2 centre: a white disc whose rim band carries the
     *  hero gradient (the ring), the centre mark clipped inside the
     *  rim. The disc covers strictly less than MK-1's square
     *  patch (its bounding square IS the patch region), so
     *  the blackout proof from MK-1 still bounds this design. */
    private fun drawMedallion(
        pixels: IntArray,
        size: Int,
        total: Int,
        scale: Int,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
    ) {
        val region = QrCentreMark.regionFor(total)
        val discPx = (region.size * scale).toFloat()
        val centre = size / 2f
        val radius = discPx / 2f
        val inner = radius - StyledQrStyle.RING_MODULES * scale
        val box0 = floor(centre - radius).toInt().coerceAtLeast(0)
        val box1 = ceil(centre + radius).toInt().coerceAtMost(size)
        for (py in box0 until box1) {
            for (px in box0 until box1) {
                val d = hypot(px + 0.5f - centre, py + 0.5f - centre)
                if (d > radius) continue
                pixels[py * size + px] = if (d > inner) {
                    StyledQrStyle.heroGradientColor((px + py) / (2f * size))
                } else {
                    StyledQrStyle.PAPER
                }
            }
        }
        drawMark(
            pixels, size, centre, discPx * StyledQrStyle.MARK_FRACTION, inner,
            markPixels, markWidth, markHeight,
        )
    }

    /** The square fallback's centre: MK-1's white rounded
     *  patch over the same region, the centre mark inside it unclipped
     *  (the patch is a square; the mark is a square in it). */
    private fun drawPatch(
        pixels: IntArray,
        size: Int,
        total: Int,
        scale: Int,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
    ) {
        val region = QrCentreMark.regionFor(total)
        val left = (region.start * scale).toFloat()
        val side = (region.size * scale).toFloat()
        fillRoundedRect(
            pixels, size, left, left, side,
            side * StyledQrStyle.PATCH_RADIUS_FRACTION, StyledQrStyle.PAPER,
        )
        drawMark(
            pixels, size, left + side / 2f, side * StyledQrStyle.MARK_FRACTION,
            Float.POSITIVE_INFINITY, markPixels, markWidth, markHeight,
        )
    }

    /** Draws the centre mark into the centred square of side
     *  [markSide], box-averaging the source pixels each
     *  destination pixel covers (the mark is 720 px across,
     *  the destination about a fifth of that — nearest
     *  neighbour would crunch). Pixels farther than
     *  [clipRadius] from the centre are left alone: the
     *  medallion passes its inner radius, so the square's
     *  corners yield to the disc; the patch passes infinity. */
    private fun drawMark(
        pixels: IntArray,
        size: Int,
        centre: Float,
        markSide: Float,
        clipRadius: Float,
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
    ) {
        if (markWidth <= 0 || markHeight <= 0 || markPixels.isEmpty()) return
        val left = centre - markSide / 2f
        val top = centre - markSide / 2f
        val x0 = floor(left).toInt().coerceAtLeast(0)
        val y0 = floor(top).toInt().coerceAtLeast(0)
        val x1 = ceil(left + markSide).toInt().coerceAtMost(size)
        val y1 = ceil(top + markSide).toInt().coerceAtMost(size)
        val step = 1f / markSide
        for (py in y0 until y1) {
            val v = (py + 0.5f - top) / markSide
            for (px in x0 until x1) {
                if (hypot(px + 0.5f - centre, py + 0.5f - centre) > clipRadius) continue
                val u = (px + 0.5f - left) / markSide
                pixels[py * size + px] =
                    sampleMark(markPixels, markWidth, markHeight, u, v, step)
            }
        }
    }

    /** Box average of the mark area one destination pixel
     *  covers, at ([u], [v]) with span [step] in mark units.
     *  Makeover V: asset logos carry transparency — the
     *  average is alpha-weighted and composited over paper,
     *  so transparent corners stay paper instead of turning
     *  black (the old centre-mark art was opaque RGB and hid this). */
    private fun sampleMark(
        markPixels: IntArray,
        markWidth: Int,
        markHeight: Int,
        u: Float,
        v: Float,
        step: Float,
    ): Int {
        val sx0 = (u * markWidth).toInt().coerceIn(0, markWidth - 1)
        val sy0 = (v * markHeight).toInt().coerceIn(0, markHeight - 1)
        val sx1 = ((u + step) * markWidth).toInt().coerceIn(sx0 + 1, markWidth)
        val sy1 = ((v + step) * markHeight).toInt().coerceIn(sy0 + 1, markHeight)
        var r = 0L
        var g = 0L
        var b = 0L
        var a = 0L
        var n = 0L
        for (sy in sy0 until sy1) {
            val row = sy * markWidth
            for (sx in sx0 until sx1) {
                val c = markPixels[row + sx]
                val alpha = ((c ushr 24) and 0xFF).toLong()
                r += ((c ushr 16) and 0xFF) * alpha
                g += ((c ushr 8) and 0xFF) * alpha
                b += (c and 0xFF) * alpha
                a += alpha
                n++
            }
        }
        if (a == 0L) return StyledQrStyle.PAPER
        // Composite over paper: uncovered fraction stays white.
        val paper = 255L * (255L * n - a)
        val rr = ((r + paper) / (255L * n)).toInt().coerceIn(0, 255)
        val gg = ((g + paper) / (255L * n)).toInt().coerceIn(0, 255)
        val bb = ((b + paper) / (255L * n)).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
    }
}
