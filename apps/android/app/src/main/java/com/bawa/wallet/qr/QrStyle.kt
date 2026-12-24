package com.bawa.wallet.qr

import kotlin.math.roundToInt

/**
 * VR-4 (visual redesign spec section 3.4): the styled-QR v2
 * style constants and finder geometry — pure values, so the
 * JVM decode-proof suite pins them and rasterises with the
 * exact geometry the device renderer uses. No string literal
 * lives in this file by design (the attestation inventory for
 * the batch is empty here): every value is a number.
 *
 * The ink is the spec's measured brand ink: deep indigo
 * #17172E, 17.52:1 against white — near-black that reads as
 * ours next to the hero gradient. The mid brand indigo
 * #4F46E5 (6.29:1) was measured and rejected for modules in
 * the spec: prettier, but it spends contrast margin a scanner
 * may need, for nothing.
 */
object StyledQrStyle {

    /** Module ink, ARGB: #17172E (spec section 3.4). */
    val INK: Int = 0xFF17172E.toInt()

    /** The plate, ARGB white — the QR plate is white in both
     *  themes (spec section 3.4), so the raster never varies
     *  by theme. */
    val PAPER: Int = 0xFFFFFFFF.toInt()

    /** Data-module corner radius as a fraction of the module
     *  size (spec section 3.4: about 30 percent). Below one
     *  half by construction, so a dark module's centre pixel
     *  is always ink — decoders sample centres. */
    const val MODULE_RADIUS_FRACTION: Float = 0.30f

    /** Finder outer-square corner radius, in modules. The
     *  finder's 1:1:3:1:1 proportions and position never move
     *  (spec section 3.4); only its corners round. */
    const val FINDER_RADIUS_MODULES: Float = 1.0f

    /** Finder white-ring corner radius, in modules. */
    const val FINDER_RING_RADIUS_MODULES: Float = 0.6f

    /** Finder core corner radius, in modules. */
    const val FINDER_CORE_RADIUS_MODULES: Float = 0.45f

    /** The quiet zone the writer bakes into the module grid,
     *  in modules (spec section 3.4: at least 4, sacred — the
     *  raster draws nothing there and the suite pins the whole
     *  band paper). */
    const val QUIET_MODULES: Int = 4

    /** Medallion gradient-ring stroke, in modules. At the
     *  shipped 256 dp display size a module is about 5 dp, so
     *  this is the spec's 2 dp ring, expressed in the unit the
     *  raster works in. */
    const val RING_MODULES: Float = 0.5f

    /** The centre mark's side as a fraction of its ground: the
     *  medallion disc diameter in v2, the patch side in the
     *  square fallback. MK-1's 0.72 in both. */
    const val MARK_FRACTION: Float = 0.84f

    /** The square fallback's patch corner radius as a
     *  fraction of the patch side — the shipped v1 value. */
    const val PATCH_RADIUS_FRACTION: Float = 0.18f

    /** Raster target: the bitmap side lands at or under this
     *  many pixels, at an integer number of pixels per module
     *  (vector discipline: shapes are drawn at integer scale,
     *  never as a scaled bitmap — the MK-1 scale-bug class). */
    const val TARGET_PX: Int = 1024

    /** The hero gradient stops (BrandColors: #312E81,
     *  #4F46E5, #7C3AED) as ARGB ints, for the medallion ring.
     *  Duplicated as numbers because this package stays free
     *  of the Compose runtime; the JVM suite pins these
     *  against BrandColors so the two can never drift. */
    val HERO_STOPS: IntArray = intArrayOf(
        0xFF312E81.toInt(),
        0xFF4F46E5.toInt(),
        0xFF7C3AED.toInt(),
    )

    /**
     * The hero gradient as a pure function: [t] runs 0 to 1
     * along the ring pixel's diagonal (top-left to
     * bottom-right, the hero's own direction), the mid stop
     * sits at the halfway point, channels lerp linearly.
     */
    fun heroGradientColor(t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        return if (clamped < 0.5f) {
            lerp(HERO_STOPS[0], HERO_STOPS[1], clamped * 2f)
        } else {
            lerp(HERO_STOPS[1], HERO_STOPS[2], (clamped - 0.5f) * 2f)
        }
    }

    private fun lerp(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val av = (a ushr shift) and 0xFF
            val bv = (b ushr shift) and 0xFF
            return (av + (bv - av) * t).roundToInt().coerceIn(0, 255)
        }
        return (channel(24) shl 24) or (channel(16) shl 16) or
            (channel(8) shl 8) or channel(0)
    }
}

/**
 * VR-4: finder-pattern geometry over the module grid
 * [QrCode.encodeModulesHighEc] returns (quiet zone included).
 * The three finder squares are 7 by 7 modules starting at the
 * quiet zone's inner edge; everything the raster draws for a
 * finder derives from these origins, so the JVM suite and the
 * device renderer share one definition.
 */
object StyledQrGeometry {

    /** Side of a finder square, in modules. */
    const val FINDER_SIDE: Int = 7

    /** The three finder squares' top-left corners, in module
     *  coordinates: top-left, top-right, bottom-left. */
    fun finderOrigins(totalModules: Int): List<Pair<Int, Int>> {
        val q = StyledQrStyle.QUIET_MODULES
        val far = totalModules - q - FINDER_SIDE
        return listOf(q to q, far to q, q to far)
    }

    /** True when module ([x], [y]) belongs to a finder square
     *  (the raster draws those as shapes, never as modules). */
    fun inFinder(x: Int, y: Int, totalModules: Int): Boolean {
        for ((ox, oy) in finderOrigins(totalModules)) {
            if (x in ox until ox + FINDER_SIDE && y in oy until oy + FINDER_SIDE) {
                return true
            }
        }
        return false
    }
}
