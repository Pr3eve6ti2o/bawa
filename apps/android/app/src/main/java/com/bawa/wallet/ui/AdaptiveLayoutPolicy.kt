package com.bawa.wallet.ui

/**
 * BATCH14 all-phones adaptive layout (17 Dec 2026): the one
 * place the window-size-class breakpoints live, mirroring
 * the Android adaptive guidance (compact <600dp, medium
 * 600–839dp, expanded ≥840dp window width — the WINDOW, not
 * the device, so split-screen and unfolded foldables classify
 * by the space actually given). Layout decisions read this
 * policy instead of re-typing breakpoints per screen.
 *
 * The wallet's adaptive posture: one centred content column
 * capped at [CONTENT_MAX_WIDTH_DP] (the SizeTokens
 * ContentMaxWidth token, same value) on medium/expanded
 * windows, bottom navigation capped to the same column so
 * its five slots never drift a thumb-span apart on a tablet,
 * and system-bar/cutout insets consumed at the root scaffold
 * and the gate (onboarding/unlock) wrapper — content never
 * sits under a notch, punch-hole or the navigation bar in
 * any orientation.
 */
object AdaptiveLayoutPolicy {

    /** Width class of the app window (Material breakpoints). */
    enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

    /** Medium starts here: unfolded foldable / small tablet. */
    const val MEDIUM_MIN_WIDTH_DP = 600

    /** Expanded starts here: tablet landscape / desktop. */
    const val EXPANDED_MIN_WIDTH_DP = 840

    /**
     * The centred column cap on wide windows. Mirrors
     * SizeTokens.ContentMaxWidth (640.dp); a unit test pins
     * the two together so they cannot drift.
     */
    const val CONTENT_MAX_WIDTH_DP = 640

    /** Classify a window width in dp. Negative reads compact. */
    fun widthClass(widthDp: Int): WidthClass = when {
        widthDp >= EXPANDED_MIN_WIDTH_DP -> WidthClass.EXPANDED
        widthDp >= MEDIUM_MIN_WIDTH_DP -> WidthClass.MEDIUM
        else -> WidthClass.COMPACT
    }

    /** True when the window is wider than the content column. */
    fun capsContent(widthDp: Int): Boolean =
        widthDp > CONTENT_MAX_WIDTH_DP

    /** The content column's width for a given window width. */
    fun contentWidthDp(widthDp: Int): Int =
        minOf(widthDp.coerceAtLeast(0), CONTENT_MAX_WIDTH_DP)

    /**
     * Bottom-nav row width: full window on phones, capped to
     * the content column on medium/expanded so the five
     * destinations stay in one thumb span (the bar's ground
     * still spans the window).
     */
    fun navBarWidthDp(widthDp: Int): Int = contentWidthDp(widthDp)

    // ---- ANATOMYFIX Batch C: matrix layouts (W5b/RT2) ----

    /**
     * Short-height windows: landscape phones (~411dp tall)
     * and split-screen. VH-521: landscape Home showed 0
     * full rows because the portrait header stack consumed
     * the height; surfaces read this to compact their
     * header/hero instead of squeezing the list viewport
     * below one row.
     */
    const val SHORT_HEIGHT_MAX_DP = 480

    fun isShortHeight(heightDp: Int): Boolean =
        heightDp in 1..SHORT_HEIGHT_MAX_DP

    /**
     * Identity column floor for token rows. VH-520/703:
     * at 320dp the amount column was reserved first and
     * the NEAR title box collapsed to 1.9dp. Identity is
     * floored; the amount column takes the squeeze and
     * wraps/shrinks first (W7a §3.2: subtitle truncates
     * first, title never).
     */
    const val IDENTITY_MIN_DP = 96

    /** Amount column floor: below this figures wrap. */
    const val AMOUNT_MIN_DP = 72

    data class RowColumns(val identityDp: Int, val amountDp: Int)

    /**
     * Split a token row's text width between identity
     * (title/subtitle) and amount (value/quantity/change).
     * [rowWidthDp] is the full row width; [discDp] and
     * [gapDp] are the leading disc and the gaps around the
     * text columns. The amount column is capped at 45% of
     * the row so a long quantity can never starve identity;
     * identity never drops below [IDENTITY_MIN_DP] while
     * the row can hold disc + gaps + both floors, and the
     * amount column never drops below [AMOUNT_MIN_DP]
     * either — past that the row itself is too narrow and
     * both share what remains proportionally to the floors.
     * Caller wiring (Portfolio AssetRowContent, Batch A):
     * identity Column widthIn(min = identityDp), amount
     * Column widthIn(max = amountDp), title maxLines = 1
     * with ellipsis, subtitle ellipsis before title.
     */
    fun rowColumns(rowWidthDp: Int, discDp: Int, gapDp: Int): RowColumns {
        val textWidth = (rowWidthDp - discDp - gapDp * 2).coerceAtLeast(0)
        if (textWidth < IDENTITY_MIN_DP + AMOUNT_MIN_DP) {
            val identity = textWidth * IDENTITY_MIN_DP /
                (IDENTITY_MIN_DP + AMOUNT_MIN_DP)
            return RowColumns(identity, textWidth - identity)
        }
        val amountCap = (rowWidthDp * 45 / 100).coerceAtLeast(AMOUNT_MIN_DP)
        val amount = minOf(amountCap, textWidth - IDENTITY_MIN_DP)
        return RowColumns(identityDp = textWidth - amount, amountDp = amount)
    }
}
