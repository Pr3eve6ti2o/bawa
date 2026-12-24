package com.bawa.wallet.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * QR rendering for receive screens: payload -> boolean pixel matrix.
 * Error correction level M (SPEC.md). Uses ZXing's QRCodeWriter (the
 * standard path — note the low-level Encoder's ByteMatrix in zxing 3.5.3
 * is stored transposed and must not be sampled naively; verified on the
 * build VM). No explicit MARGIN hint: the writer's default quiet zone is
 * what decoders expect, and the UI adds visual padding itself.
 * No CHARACTER_SET hint either: payloads are ASCII by construction, and
 * zxing 3.5.3's EC-M + UTF-8-ECI combination produces codes its own
 * reader fails to verify (bisected empirically on the build VM).
 */
object QrCode {
    // DEEP-FIX (DL-175): one writer path — the three public
    // encodes differ only in correction level and size.
    private fun encodeWith(
        payload: String,
        size: Int,
        level: ErrorCorrectionLevel,
    ): Array<BooleanArray> {
        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.ERROR_CORRECTION to level,
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size, hints)
        return Array(matrix.height) { y ->
            BooleanArray(matrix.width) { x -> matrix.get(x, y) }
        }
    }

    fun encode(payload: String, size: Int = 512): Array<BooleanArray> =
        encodeWith(payload, size, ErrorCorrectionLevel.M)

    /**
     * MK-1 (reference teardown move 4): the styled-QR encode — same
     * writer, error correction raised to H (~30% damage tolerance)
     * so the centre mark ([QrCentreMark]) can sit over the
     * middle modules without endangering scannability. Used ONLY
     * by the styled receive renderers; every other QR in the app
     * keeps the EC-M [encode] above, byte-identical to before.
     */
    fun encodeHighEc(payload: String, size: Int = 512): Array<BooleanArray> =
        encodeWith(payload, size, ErrorCorrectionLevel.H)

    /**
     * VR-4 (visual redesign spec section 3.4): the module-
     * resolution EC-H encode for the styled v2 renderer — the
     * same writer and the same hints as [encodeHighEc], with a
     * requested size of zero, so the writer returns its natural
     * grid: one cell per module, its own 4-module quiet zone
     * baked in by the render padding at multiple 1. The v2
     * shapes are drawn per module, which the 512-cell scaled
     * grid cannot express (module boundaries land on fractional
     * cells there). The payload bytes and the correction level
     * are identical to [encodeHighEc]; the JVM suite pins this
     * grid structurally (odd side, all-light quiet ring, the
     * finder templates at the three corners) and by decode
     * equality with the scaled encode, so a writer behaviour
     * change fails loudly rather than silently shifting the
     * geometry the v2 renderer assumes.
     */
    fun encodeModulesHighEc(payload: String): Array<BooleanArray> =
        encodeWith(payload, 0, ErrorCorrectionLevel.H)
}

/**
 * MK-1: the centre-mark geometry for the styled receive QR —
 * pure, so the JVM suite can pin it and prove (by decoding a
 * worst-case render) that the mark never breaks the code.
 *
 * Coordinates are cells of the boolean grid [QrCode.encode]
 * returns (the writer's scaled grid — the same grid the bitmap
 * renderers draw, cell for cell). The mark patch is a centred
 * square of side [PATCH_FRACTION] of the grid, forced ODD so it
 * centres symmetrically. At 0.26 of the width it covers ~6.8%
 * of the code's area — far inside EC-H's ~30% correction
 * budget, and the finder patterns (the three corners) sit far
 * outside the patch at any size. The centre-mark bitmap itself is drawn
 * smaller still, centred inside the patch's white ground (see
 * StyledQrBitmap).
 */
object QrCentreMark {

    /** Patch side as a fraction of the grid size. */
    const val PATCH_FRACTION = 0.26

    /** The centred patch, in grid coordinates: [start, end). */
    data class Region(val start: Int, val end: Int) {
        val size: Int get() = end - start
    }

    fun regionFor(gridSize: Int): Region {
        require(gridSize > 0) { "gridSize must be positive" }
        var side = (gridSize * PATCH_FRACTION).toInt()
        if (side % 2 == 0) side -= 1
        if (side < 1) side = 1
        val start = (gridSize - side) / 2
        return Region(start = start, end = start + side)
    }
}
