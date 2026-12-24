package com.bawa.wallet.ui

import android.graphics.Bitmap
import com.bawa.wallet.qr.StyledQrRaster

/**
 * The styled receive QR — the Android shell over the pure
 * rasteriser ([StyledQrRaster]), which does the drawing.
 *
 * MK-1 shipped this surface as a Canvas renderer over the
 * writer's scaled 512-cell grid (EC-H encode, owl in a white
 * rounded patch at the centre). VR-4 (visual redesign spec
 * section 3.4) replaces the drawing with StyledQr v2 —
 * rounded modules, deep-indigo ink, the owl as a gradient-
 * ringed medallion — rasterised per module over an ARGB
 * pixel array, so the JVM decode-proof suite renders this
 * exact code with the real owl and the device only wraps
 * the pixels in a Bitmap. The per-payload square fallback
 * lives in the rasteriser: a rounded render that fails to
 * decode back to its own payload is replaced by the square
 * form before anything reaches the screen.
 *
 * Everything around the bitmap — card, size, content
 * description, the payload itself — is the caller's,
 * unchanged since MK-1. The AddressBlock sheet keeps its own
 * plain renderer (a sheet QR is a utility; the Receive hero
 * is the brand surface — the spec's recorded scope line).
 */
object StyledQrBitmap {

    /** The production render: v2 rounded, self-checked, with
     *  the automatic per-payload square fallback. */
    fun render(payload: String, mark: Bitmap): Bitmap =
        wrap(StyledQrRaster.render(payload, pixelsOf(mark), mark.width, mark.height))

    /** The rounded v2 form directly (no self-check) — the
     *  instrumented suite renders this to prove the shipped
     *  payload classes pass on the styled form itself, not
     *  on the fallback. */
    fun renderRounded(payload: String, mark: Bitmap): Bitmap =
        wrap(StyledQrRaster.renderRounded(payload, pixelsOf(mark), mark.width, mark.height))

    /** The square fallback form directly — the instrumented
     *  suite proves it decodes for every payload class, so
     *  the fallback is a proven render, not a hope. */
    fun renderSquare(payload: String, mark: Bitmap): Bitmap =
        wrap(StyledQrRaster.renderSquare(payload, pixelsOf(mark), mark.width, mark.height))

    private fun pixelsOf(mark: Bitmap): IntArray {
        val out = IntArray(mark.width * mark.height)
        mark.getPixels(out, 0, mark.width, 0, 0, mark.width, mark.height)
        return out
    }

    private fun wrap(result: StyledQrRaster.Result): Bitmap =
        Bitmap.createBitmap(result.pixels, result.size, result.size, Bitmap.Config.ARGB_8888)
}
