package com.bawa.wallet.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import qrcode.QRCode
import qrcode.raw.ErrorCorrectionLevel

/**
 * Receive QR: g0dkar/qrcode-kotlin 4.5.0 (MIT) rounded-square
 * modules + gradient ink + EC-H (Makeover VI repo choice).
 *
 * ICON-QR (15 Dec 2026, Bawa: token logo "misplaced and
 * not in the middle"; the external model plan reviewed): the library's
 * withLogo placement is no longer trusted. The QR is rendered
 * bare, then the token mark is composited by us at the exact
 * bitmap centre — white circular backing, mark alpha-trimmed
 * first so asymmetric transparent padding cannot shift it
 * optically. One immutable bitmap: logo and QR can never
 * drift apart.
 *
 * Animation: fade-through switch when payload/mark changes
 * (token or chain), QR+logo moving as one object. No
 * continuous motion over a scannable code. Reduced motion
 * (animator scale 0) = instant, static final.
 */
object HouseQrStyle {
    // Ink stops are Theme tokens (QrCardColors); raw hex
    // lives only in Theme.kt. Values unchanged.
    val InkStart get() = com.bawa.wallet.ui.theme.QrCardColors.InkStart
    val InkEnd get() = com.bawa.wallet.ui.theme.QrCardColors.InkEnd
    const val CANVAS = 1024
    // FINAL (15 Dec 2026, Bawa: token icons in QR bigger):
    // medallion 0.19 -> 0.25 of QR width, mark 0.13 -> 0.19
    // (~46% wider mark, ~2.1x area), still exact-centre and
    // decode-proven at EC-H incl. the longest USDC payload
    // (IconQrCaptureTest). Do not grow further without
    // re-proving decode on the densest payload.
    const val BACKING_FRACTION = 0.25f
    const val MARK_FRACTION = 0.19f
}

/** Pure geometry, JVM-pinned: every box is centred exactly. */
object HouseQrGeometry {
    /** [left, top, right, bottom], centred on canvas/2. */
    fun centreBox(canvas: Int, fraction: Float): IntArray {
        val side = (canvas * fraction).toInt() / 2 * 2
        val left = (canvas - side) / 2
        return intArrayOf(left, left, left + side, left + side)
    }
}

private fun trimAlpha(source: Bitmap): Bitmap {
    val w = source.width
    val h = source.height
    val pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)
    var minX = w; var minY = h; var maxX = -1; var maxY = -1
    for (y in 0 until h) {
        for (x in 0 until w) {
            if ((pixels[y * w + x] ushr 24) > 8) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
    }
    if (maxX < 0) return source
    return Bitmap.createBitmap(source, minX, minY, maxX - minX + 1, maxY - minY + 1)
}

/** Bare QR + exact-centre composited mark = one bitmap. */
fun houseQrBitmap(payload: String, mark: Bitmap): Bitmap {
    val qr = QRCode.ofRoundedSquares()
        .withSize(25)
        .withMargin(100)
        .withRadius(4)
        .withInnerSpacing(0)
        .withBackgroundColor(com.bawa.wallet.ui.theme.OverlayColors.OnImage.toArgb())
        .withGradientColor(
            HouseQrStyle.InkStart.toArgb(),
            HouseQrStyle.InkEnd.toArgb(),
            vertical = false,
        )
        .withErrorCorrectionLevel(ErrorCorrectionLevel.HIGH)
        .build(payload)
    qr.render()
    val bare = qr.graphics.nativeImage() as Bitmap
    val canvasSize = HouseQrStyle.CANVAS
    val out = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(com.bawa.wallet.ui.theme.OverlayColors.OnImage.toArgb())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.drawBitmap(
        bare, null,
        RectF(0f, 0f, canvasSize.toFloat(), canvasSize.toFloat()), paint,
    )
    val centre = canvasSize / 2f
    val backing = HouseQrGeometry.centreBox(canvasSize, HouseQrStyle.BACKING_FRACTION)
    canvas.drawCircle(
        centre, centre, (backing[2] - backing[0]) / 2f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = com.bawa.wallet.ui.theme.OverlayColors.OnImage.toArgb() },
    )
    val trimmed = trimAlpha(mark)
    val fit = HouseQrGeometry.centreBox(canvasSize, HouseQrStyle.MARK_FRACTION)
    val scale = minOf(
        (fit[2] - fit[0]).toFloat() / trimmed.width,
        (fit[3] - fit[1]).toFloat() / trimmed.height,
    )
    val dw = trimmed.width * scale
    val dh = trimmed.height * scale
    // Clip the mark to the backing circle so square opaque
    // logos (SOL) never poke past the medallion.
    canvas.save()
    val clip = android.graphics.Path().apply {
        addCircle(centre, centre, (backing[2] - backing[0]) / 2f - 2f, android.graphics.Path.Direction.CW)
    }
    canvas.clipPath(clip)
    canvas.drawBitmap(
        trimmed, null,
        RectF(centre - dw / 2f, centre - dh / 2f, centre + dw / 2f, centre + dh / 2f),
        paint,
    )
    canvas.restore()
    return out
}

@Composable
fun HouseQr(
    payload: String,
    mark: Bitmap,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val animatorScale = LocalAnimatorScale.current
    val reduced = Motion.isReduced(animatorScale)
    val bitmap = remember(payload, mark) { houseQrBitmap(payload, mark) }
    AnimatedContent(
        targetState = bitmap,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.97f)) togetherWith
                    (fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.985f))
            }
        },
        label = "house-qr",
        modifier = modifier,
    ) { current ->
        // Wave8: the image fills the caller's sized box —
        // intrinsic bitmap size must not decide the QR's
        // rendered size inside AnimatedContent.
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
