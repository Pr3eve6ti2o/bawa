package com.bawa.wallet.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.bawa.wallet.R
import com.bawa.wallet.tokens.BundledTokenIcons
import com.bawa.wallet.ui.screens.BrandIcons
import com.bawa.wallet.ui.screens.BrandMark
import com.bawa.wallet.ui.screens.ChainIcons
import com.bawa.wallet.ui.screens.ChainLogo

/**
 * Makeover V: the Receive QR centre mark is the logo of the
 * asset being received (Bawa), never the owl and never a
 * remote fetch — a payment QR must not wait on, or be spoofed
 * by, the network. Resolution is bundled-only and
 * contract-keyed:
 *
 *  1. registry token family logo (USDC/USDT/… by contract),
 *  2. wrapped-native → its chain's bundled logo,
 *  3. native asset → bundled chain/brand logo,
 *  4. anything else (custom token, custom network, CACAO) →
 *     a monogram disc of the symbol's initials. Honest, local,
 *     and still identifies what is being received.
 *
 * The medallion geometry, EC-H encode and per-payload
 * self-decode fallback in StyledQrRaster are untouched.
 */
sealed interface QrCentreMark {
    data class Resource(val resId: Int) : QrCentreMark
    data class Monogram(val symbol: String) : QrCentreMark
}

object QrCentreMarks {

    fun resolve(symbol: String, chainId: Long, contract: String?): QrCentreMark {
        BundledTokenIcons.familyFor(chainId, contract)?.let { family ->
            return QrCentreMark.Resource(familyResource(family))
        }
        BundledTokenIcons.bundledChainLogoFor(symbol, chainId)?.let { logoChain ->
            ChainIcons.logoFor(logoChain)?.let {
                return QrCentreMark.Resource(chainResource(it))
            }
        }
        if (contract == null) {
            BrandIcons.markFor(chainId)?.let {
                return QrCentreMark.Resource(brandResource(it))
            }
            ChainIcons.logoFor(chainId)?.let {
                return QrCentreMark.Resource(chainResource(it))
            }
        }
        return QrCentreMark.Monogram(symbol)
    }

    fun familyResource(family: BundledTokenIcons.TokenFamily): Int =
        com.bawa.wallet.ui.screens.familyResource(family)

    fun chainResource(logo: ChainLogo): Int =
        com.bawa.wallet.ui.screens.chainResource(logo)

    fun brandResource(mark: BrandMark): Int =
        com.bawa.wallet.ui.screens.brandResource(mark)

    fun bitmap(context: Context, mark: QrCentreMark): Bitmap = when (mark) {
        is QrCentreMark.Resource ->
            BitmapFactory.decodeResource(context.resources, mark.resId)
        is QrCentreMark.Monogram -> monogramBitmap(mark.symbol)
    }

    /**
     * Initials disc drawn locally: indigo disc, white bold
     * initials. Not a logo and never presented as one — the
     * same honest fallback the token rows use.
     */
    fun monogramBitmap(symbol: String): Bitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF4F46E5.toInt()
        }
        canvas.drawCircle(size / 2f, size / 2f, size * 0.46f, disc)
        val text = symbol.filter { it.isLetterOrDigit() }.take(2).uppercase()
            .ifBlank { "?" }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = if (text.length > 1) size * 0.36f else size * 0.44f
        }
        val baseline = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text, size / 2f, baseline, paint)
        return bitmap
    }
}
