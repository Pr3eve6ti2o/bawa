package com.bawa.wallet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.bawa.wallet.data.PortfolioSnapshotPolicy
import java.math.BigDecimal

/**
 * V2 — animated numbers: one helper every display surface uses
 * when a figure it shows changes value (a balance refresh
 * lands, a price moves). The tween interpolates the underlying
 * DECIMAL value between two real values the app already holds;
 * each surface formats the returned value per frame with its
 * existing formatter (S2 FiatMoney / formatAmount), so no
 * frame ever shows a precision or shape the settled figure
 * wouldn't show, and the settled frame is the target exactly.
 *
 * The rules (all pinned by NumberTweenPolicyTest):
 *
 * - First appearance never animates. Animating up from zero
 *   on first load would fabricate a figure the app doesn't
 *   hold; the first real value is shown as-is, and only a
 *   change between two real values tweens.
 * - S1 hide-balances: while masked there is no animation and
 *   nothing to leak — surfaces render the mask as before, and
 *   the helper silently tracks the target so unmasking shows
 *   the current figure, not a stale one mid-tween.
 * - Reduced motion: the system animator scale V1 reads
 *   (LocalAnimatorScale) governs here too — scale 0 snaps,
 *   intermediate scales scale the spring's stiffness (its
 *   settle time scales proportionally — DS-1/X2).
 * - A change of subject snaps: a different account's total or
 *   a different asset's price is not a change in THIS figure.
 *   Callers pass a subject key (account address, chain +
 *   contract); a key change means a new figure, shown as-is.
 * - Retargeting is smooth: refreshes arrive in bursts
 *   (per-chain), and a new target mid-tween starts from the
 *   value on screen at that moment, never from the old start.
 *
 * Review and signing figures are NOT display surfaces for
 * this helper's purposes: Send/Swap review and the
 * NFT/BTC transfer reviews never call it —
 * amounts a user is about to sign stay rock-still (the
 * audit's guardrail, PRODUCT.md's maximum-precision rule).
 */
object NumberTweenPolicy {

    enum class Decision { SNAP, TWEEN }

    /**
     * Whether moving from [previous] to [target] animates.
     * [previous] is the value currently associated with this
     * subject (null before the first real value);
     * [subjectChanged] says the caller now means a different
     * figure (another account, another asset) than the one
     * [previous] belonged to.
     */
    fun decide(
        previous: BigDecimal?,
        target: BigDecimal,
        subjectChanged: Boolean,
        masked: Boolean,
        animatorScale: Float,
    ): Decision = when {
        // Masked: no animation, and nothing may leak through
        // intermediate frames — the value tracks silently.
        masked -> Decision.SNAP
        // The user turned animations off system-wide (V1's
        // rule, same helper): figures snap like navigation.
        Motion.isReduced(animatorScale) -> Decision.SNAP
        // No previous real value: animating from zero (or from
        // nothing) would fabricate a figure.
        previous == null -> Decision.SNAP
        // A different subject's figure is a new figure.
        subjectChanged -> Decision.SNAP
        // No change (compareTo: scale differences like 2.0 vs
        // 2.00 are the same figure) — nothing to animate.
        previous.compareTo(target) == 0 -> Decision.SNAP
        // COMPLETE-TEST: a >2x correction (wrong-scale price
        // source settling, e.g. CELO $219.79 transient) snaps —
        // tweening fabricates intermediate prices never held.
        // Zero hole: 0 -> large tweens through fabricated
        // intermediates; snap any zero crossing.
        (previous.signum() == 0) != (target.signum() == 0) -> Decision.SNAP
        previous.signum() > 0 && target.signum() > 0 &&
            (target > previous.multiply(java.math.BigDecimal(2)) ||
                previous > target.multiply(java.math.BigDecimal(2))) -> Decision.SNAP
        else -> Decision.TWEEN
    }

    /**
     * The P&L flash decision (the audit's V2 emphasis): the
     * figure actually changed — absolute or percent, by value
     * (compareTo, so a pure scale difference doesn't count).
     * A null previous (first figure) never flashes.
     */
    fun figureChanged(
        previous: PortfolioSnapshotPolicy.Figure?,
        target: PortfolioSnapshotPolicy.Figure,
    ): Boolean {
        if (previous == null) return false
        if (previous.absoluteUsd.compareTo(target.absoluteUsd) != 0) return true
        val before = previous.percent
        val after = target.percent
        return when {
            before == null && after == null -> false
            before == null || after == null -> true
            else -> before.compareTo(after) != 0
        }
    }

    /**
     * Linear interpolation in decimal space — the fraction
     * comes from the eased animation progress, the arithmetic
     * never leaves BigDecimal, so a frame's value is always a
     * real decimal between the two real endpoints. Endpoints
     * are exact: fraction 0 is [from], fraction 1 is [to].
     */
    fun interpolate(from: BigDecimal, to: BigDecimal, fraction: Float): BigDecimal =
        when {
            fraction <= 0f -> from
            fraction >= 1f -> to
            else -> from.add(
                to.subtract(from).multiply(BigDecimal.valueOf(fraction.toDouble())),
            )
        }
}

/**
 * Remembers [target]'s display value, tweening between real
 * values per [NumberTweenPolicy]. Returns null exactly when
 * [target] is null (nothing to show yet — the caller renders
 * its placeholder as before). Callers typically fall back to
 * the target itself for the very first frame
 * (`rememberAnimatedValue(t, …) ?: t`), before the effect has
 * run; that frame is the snap the policy would decide anyway.
 *
 * [subjectKey] identifies the figure (account address for the
 * portfolio total, chain + contract for an asset's figures);
 * a key change snaps. [masked] is the S1 flag for surfaces
 * that mask: while true the value tracks silently.
 */
@Composable
fun rememberAnimatedValue(
    target: BigDecimal?,
    subjectKey: Any? = null,
    masked: Boolean = false,
): BigDecimal? {
    val animatorScale = LocalAnimatorScale.current
    var displayed by remember { mutableStateOf<BigDecimal?>(null) }
    var displayedSubject by remember { mutableStateOf<Any?>(null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target, subjectKey, masked, animatorScale) {
        val t = target
        if (t == null) {
            displayed = null
            displayedSubject = subjectKey
            return@LaunchedEffect
        }
        val previous = displayed
        val subjectChanged = previous != null && displayedSubject != subjectKey
        when (NumberTweenPolicy.decide(previous, t, subjectChanged, masked, animatorScale)) {
            NumberTweenPolicy.Decision.SNAP -> displayed = t
            NumberTweenPolicy.Decision.TWEEN -> {
                // Retarget from the value on screen right now
                // (the last frame the previous tween wrote), so
                // a burst of refreshes reads as one continuous
                // move, never a restart from the old start.
                // SA-06: TWEEN implies a previous value; if
                // policy drift ever breaks that, snap from
                // the target instead of crashing the figure.
                val from = previous ?: t
                progress.snapTo(0f)
                // DS-1 (X2): the fixed tween is now Motion's
                // critically damped spring — same endpoints,
                // same decimal-exact interpolation per frame,
                // but the approach is spring physics with no
                // overshoot, so no frame ever passes the real
                // target figure.
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = Motion.numberSpring(animatorScale),
                ) {
                    displayed = NumberTweenPolicy.interpolate(from, t, value)
                }
                // The tween completed (a cancellation throws out
                // of animateTo and this line never runs): land on
                // the target exactly, no interpolation residue.
                displayed = t
            }
        }
        displayedSubject = subjectKey
    }
    return displayed
}
