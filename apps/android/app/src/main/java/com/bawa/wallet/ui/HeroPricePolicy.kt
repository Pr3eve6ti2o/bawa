package com.bawa.wallet.ui

/**
 * DEEPENING D1 (16 Dec 2026): token hero price layout.
 * Cause: the step-down keyed on character count only, so at
 * font_scale 2.0 "$1,400.99" (9 chars) stayed headlineLarge,
 * truncated to "$1,400.9..." and overlapped the 24h change.
 * Rule: effective width pressure = chars x fontScale. Long
 * figures step down; at large font scales the change stacks
 * below the price instead of squeezing it.
 *
 * RETEST10H SA-13: TITLE (20sp) was the floor, so at
 * fontScale 2.0 a long grouped INR figure (e.g. 16 chars,
 * pressure 32) rendered at an effective 40sp and clipped
 * mid-figure (maxLines 1, softWrap false, no overflow).
 * Two further step-downs now sit below TITLE — COMPACT
 * (titleMedium 17sp) and SMALL (titleSmall 15sp) — sized so
 * each step's pressure ceiling fits a ~328dp content width
 * at ~0.55em average tnum char width, and the hero text
 * itself wraps to a second line instead of clipping, so a
 * price figure is never cut at any font scale.
 */
object HeroPricePolicy {
    enum class Size { LARGE, MEDIUM, TITLE, COMPACT, SMALL }

    fun size(priceText: String, fontScale: Float): Size {
        val pressure = priceText.length * fontScale
        return when {
            pressure > 35f -> Size.SMALL
            pressure > 29f -> Size.COMPACT
            pressure > 26f -> Size.TITLE
            pressure > 13f -> Size.MEDIUM
            else -> Size.LARGE
        }
    }

    /** Stack the 24h change under the price at large fonts. */
    fun stackChange(fontScale: Float): Boolean = fontScale >= 1.6f
}
