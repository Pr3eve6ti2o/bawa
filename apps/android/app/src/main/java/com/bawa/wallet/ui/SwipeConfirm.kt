package com.bawa.wallet.ui

/**
 * VU6 — swipe-to-confirm policy (Bawa's override, 4 Dec
 * 2026, of Muse's earlier decline; design fixed in
 * research-gap-audit/VISUAL-UPGRADE-NOTES.md).
 *
 * The swipe is an ADDITION to the review screens' verb CTA,
 * never a replacement and never a gate shortcut: it is armed
 * in exactly the states where the existing CTA is enabled
 * (both read one enablement value at each call site) and it
 * executes the same action the CTA executes. This object is
 * the pure, JVM-testable part of that contract — how far a
 * drag has travelled and whether that travel counts as a
 * deliberate confirmation.
 *
 * The threshold is deliberately high: a swipe that ends below
 * 90% of the thumb's travel is not a confirmation, it springs
 * back. Combined with the drag itself (a press-and-travel
 * gesture, not a tap), an accidental completion requires
 * nearly the full track crossed in one gesture.
 */
object SwipeConfirmPolicy {

    /** Fraction of the thumb's travel that must be completed
     *  before a release counts as a confirmation. */
    const val COMPLETION_FRACTION = 0.90f

    /** Drag progress in [0, 1]. A track with no measurable
     *  travel (unmeasured or zero-width) reports 0 — nothing
     *  can complete on an unlaid-out track. */
    fun progress(dragPx: Float, maxDragPx: Float): Float {
        if (maxDragPx <= 0f) return 0f
        return (dragPx / maxDragPx).coerceIn(0f, 1f)
    }

    /** True when [progress] has reached the confirmation
     *  threshold. */
    fun completes(progress: Float): Boolean = progress >= COMPLETION_FRACTION

    /** Where the thumb settles on release, as a fraction of
     *  travel: fully home (0) for anything short of the
     *  threshold, fully across (1) once it is met. */
    fun snapTarget(progress: Float): Float = if (completes(progress)) 1f else 0f

    /**
     * RETEST10H SA-15 (RTL): the thumb rests at the visual
     * start — left in LTR, right in RTL (Alignment.CenterStart
     * is direction-aware) — and travel is toward the visual
     * end. Offset/progress stay logical (>= 0 toward the end);
     * only the physical sign flips. [directionSign] maps a
     * logical offset to a physical x offset, and
     * [logicalDrag] maps a physical drag delta back to
     * logical travel. Gates/threshold are untouched.
     */
    fun directionSign(rtl: Boolean): Float = if (rtl) -1f else 1f

    fun logicalDrag(dragAmountPx: Float, rtl: Boolean): Float =
        dragAmountPx * directionSign(rtl)

    fun physicalOffset(logicalOffsetPx: Float, rtl: Boolean): Float =
        logicalOffsetPx * directionSign(rtl)

    /**
     * SA-15 (label): long labels ("Swipe to send 0.123456
     * ETH") at large fonts step down a style instead of
     * clipping inside the track's centre padding; the text
     * also ellipsises as the last resort, never clips.
     */
    fun labelCompact(label: String, fontScale: Float): Boolean =
        label.length * fontScale > 22f
}
