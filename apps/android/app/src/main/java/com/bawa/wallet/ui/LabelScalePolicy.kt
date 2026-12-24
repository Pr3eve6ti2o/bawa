package com.bawa.wallet.ui

/**
 * DEEPENING D1 (16 Dec 2026): fixed-slot labels (bottom nav,
 * quick actions) ellipsised at font_scale 2.0 ("Ho...",
 * "Bro...", "Dep...", "Rec...") and small width ("Brow...").
 * Ellipsis hides the word; instead the label's effective size
 * is capped: full scaling up to 1.12, then growth is damped (RETEST10H VA-02: 1.3 cap still ellipsised Bro.../Dep... in captures) so
 * the whole word fits its slot while staying larger than at
 * font_scale 1.0. Body/figure text is never capped.
 */
object LabelScalePolicy {
    /** The sp to request so effective size grows past 1.12 damped. */
    fun cappedSp(baseSp: Float, fontScale: Float): Float =
        if (fontScale <= 1.12f) baseSp
        else baseSp * 1.12f / fontScale

    /**
     * DEEPENING L13: width is the other slot constraint —
     * at ~308dp wide, five nav slots give ~61dp each and
     * "Browser" ellipsised even at font 1.0. Below 340dp
     * the base shrinks proportionally (floor 0.82×) before
     * the font-scale damping above.
     */
    fun cappedSp(baseSp: Float, fontScale: Float, widthDp: Int): Float {
        val widthFactor = if (widthDp >= 340) {
            1f
        } else {
            maxOf(0.82f, widthDp / 340f)
        }
        return cappedSp(baseSp * widthFactor, fontScale)
    }

    /** Effective on-screen size after the system font scale. */
    fun effectiveSp(baseSp: Float, fontScale: Float): Float =
        cappedSp(baseSp, fontScale) * fontScale

    /**
     * VA-12 width-measuring fit (batch 6): the quick-action
     * label was width-blind — a long translation ellipsised
     * even though a slightly smaller size would show the
     * whole word. Given the label's measured width at
     * effective [baseSp] and the slot it must live in, the
     * requested size is the capped size shrunk only as far
     * as the measurement demands: never larger than
     * [cappedSp] (the proven 1.12 ceiling stands — 1.3 was
     * capture-proven to ellipsise), never below the 0.82×
     * floor the width overload already uses (past that,
     * ellipsis remains the honest last resort). Width
     * scales linearly with effective size, so the fitted
     * effective size is base × slot ÷ measured.
     */
    fun fittedSp(
        baseSp: Float,
        fontScale: Float,
        slotWidthDp: Float,
        textWidthDpAtBase: Float,
        // Connect3h capture: Deposit clipped at 320dp +
        // fontScale 1.3 against the 0.82 floor; quick
        // actions may shrink to 0.72 so the word stays
        // whole (clipped label is the worse failure).
        floorFactor: Float = 0.82f,
    ): Float {
        if (fontScale <= 0f || slotWidthDp <= 0f ||
            textWidthDpAtBase <= 0f
        ) {
            return cappedSp(baseSp, fontScale)
        }
        val desiredEffective = baseSp * minOf(fontScale, 1.12f)
        val fitEffective = baseSp * slotWidthDp / textWidthDpAtBase
        val floorEffective = baseSp * floorFactor
        val effective = minOf(
            desiredEffective,
            maxOf(fitEffective, floorEffective),
        )
        return effective / fontScale
    }
}
