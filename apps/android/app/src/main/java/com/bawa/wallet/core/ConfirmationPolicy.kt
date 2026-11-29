package com.bawa.wallet.core

// Confirmation-policy thresholds for BTC and ETH (M-38, T15).
// Pure Kotlin mirror of apps/web/src/engine/confirmation-policy.ts:
// same thresholds, same fail-closed rules.
//
// Pinned policies (docs/mainnet/MAINNET-GUIDE.md section 16, resolved
// 2026-11-10): BTC 6 confirmations, a customary recommendation, not a
// protocol requirement; ETH at least 12 confirmations AND canonical
// finalised inclusion -- 12 alone is insufficient, and the 12 is an
// unsourced legacy extra minimum, never a sourced threshold.
//
// Thresholds are read from DerivationPolicy, the single source of truth
// for policy constants. This object only re-exports them for callers
// that pin the policy here.
//
// NOTE (bug-hunt fix phase, L-15, 2026-11-29): the assess() evaluator
// (Observation / Assessment / Status / Chain) was deleted — it had no
// production caller (tests only) and no live transaction-observation
// path exists to feed it. Until a caller supplies real observations,
// no payment may be treated as confirmed. The TypeScript twin
// (apps/web/src/engine/confirmation-policy.ts) keeps the evaluator.
object ConfirmationPolicy {
    val BTC_CONFIRMATIONS_REQUIRED: Int
        get() = DerivationPolicy.BTC_CONFIRMATIONS

    val ETH_CONFIRMATIONS_MINIMUM: Int
        get() = DerivationPolicy.ETH_EXTRA_MINIMUM

    val ETH_REQUIRES_FINALISED: Boolean
        get() = DerivationPolicy.ETH_REQUIRES_FINALISED
}
