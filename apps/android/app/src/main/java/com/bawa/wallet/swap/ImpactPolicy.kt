package com.bawa.wallet.swap

import androidx.annotation.StringRes
import com.bawa.wallet.R
import java.math.BigDecimal

/**
 * AUD-003 (2026-12 re-audit): a quote whose price impact
 * cannot be computed is UNKNOWN — and UNKNOWN fails closed.
 *
 * [SwapService.priceImpactPercent] returns null whenever the
 * provider omits the USD values (LI.FI) or the impact field
 * (Jupiter), and [SwapService.impactLevel] mapped that null to
 * ImpactLevel.NONE — "no impact" — so the ≥50% FORBIDDEN hard
 * block, the WARN/SEVERE bands and the user's own ceiling all
 * silently stayed off for exactly the quotes nobody could
 * check. Absence of a measurement is not a measurement of zero.
 *
 * This policy is the single place that distinction lives: the
 * swap confirm paths (LI.FI in Swap.kt, Jupiter in
 * SolanaExtras.kt) consult [confirmBlocked] alongside the
 * FORBIDDEN/ceiling checks, and render [UNKNOWN_BANNER_RES]
 * (SA-01 batch 13: resource, resolved by the screen) when
 * it fires. There is no acknowledgement override — like the
 * FORBIDDEN block, an unmeasurable quote is simply not
 * confirmable; the remedy is a fresh quote. (The on-chain
 * minimum-received still bounds the loss, which is why the
 * register rates this Medium, not Critical.)
 *
 * Presentation follows the B17 failure taxonomy's rule for an
 * unusable result (FailureTaxonomy.classifyUnusableResult):
 * the check ran and produced nothing the gate may trust, so
 * the block presents as a failure — a DANGER banner with no
 * proceed path — never as a pass and never folded away.
 */
object ImpactPolicy {

    /** True when the provider supplied no usable impact figure. */
    fun isUnknown(percent: BigDecimal?): Boolean = percent == null

    /**
     * Fail-closed: an unmeasurable impact blocks the swap
     * confirm path outright. Known impacts are judged by the
     * existing bands/ceiling and are never blocked by this rule.
     */
    fun confirmBlocked(percent: BigDecimal?): Boolean = isUnknown(percent)

    /** The banner both swap paths show for an UNKNOWN quote. */
    @StringRes
    val UNKNOWN_BANNER_RES: Int = R.string.swap_impact_unknown_banner

    /** The CTA-disable reason slot's line for an UNKNOWN quote. */
    @StringRes
    val UNKNOWN_CTA_REASON_RES: Int = R.string.swap_impact_unknown_cta_reason
}
