package com.bawa.wallet.ui

/**
 * DS-7 (MAPPING S15) — the collectible detail media's
 * zoom bounds.
 *
 * Magic UI's Lens magnifies content under the user's
 * hand (magicui-CATALOGUE §B); on the detail surface the
 * translation is the direct one — pinch to zoom the
 * media, drag to pan it while zoomed. This policy owns
 * the bounds so the gesture code only applies them: the
 * scale never leaves [MIN_SCALE]..[MAX_SCALE] (the media
 * is never shrunk below its fitted size — the surface
 * has nothing to show around it), and the pan never
 * carries the media further than the overshoot its own
 * scale creates, so an edge of the media can reach the
 * frame's edge and no further. At rest scale the only
 * legal offset is zero, which is what makes returning
 * to 1× a return to the shipped framing by construction.
 */
object NftZoomPolicy {

    /** The media's resting scale — fitted, never smaller. */
    const val MIN_SCALE = 1f

    /** The deepest zoom the detail media takes. */
    const val MAX_SCALE = 4f

    /** [scale] inside the legal range. */
    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /**
     * How far the media may travel along one axis, in
     * pixels: a media scaled by [scale] inside a frame of
     * [containerPx] overshoots the frame by
     * (scale − 1) × container on that axis, half to each
     * side. At rest scale there is no overshoot and no
     * travel.
     */
    fun maxOffset(containerPx: Float, scale: Float): Float =
        (containerPx * (scale - MIN_SCALE) / 2f).coerceAtLeast(0f)

    /** [offsetPx] inside the travel [maxOffset] allows at [scale]. */
    fun clampOffset(offsetPx: Float, containerPx: Float, scale: Float): Float {
        val max = maxOffset(containerPx, scale)
        return offsetPx.coerceIn(-max, max)
    }
}
