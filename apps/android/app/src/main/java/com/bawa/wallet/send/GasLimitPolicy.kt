package com.bawa.wallet.send

import java.math.BigInteger

/**
 * AUD-029: how a caller-supplied gas limit composes with
 * [SendService.prepare]'s own estimateGas simulation.
 *
 * The only production supplier is the swap path, passing LI.FI's
 * gasLimit. Before this fix the override REPLACED the estimate:
 * prepare skipped estimateGas entirely for swaps, so a stale or
 * under-estimated LI.FI limit passed "simulation" (the remaining
 * eth_call enforces no gas limit), the user signed, and the swap
 * ran out of gas on-chain — after the exact-amount approval had
 * already been spent. Now the estimate always runs and the
 * override acts as a floor only:
 *
 *  - no override → the estimate is the limit (unchanged);
 *  - override present → max(estimate, override): never below
 *    what current state needs, never below what the supplier
 *    advised (its figure may carry route-variance headroom the
 *    point-in-time estimate cannot see);
 *  - an override outside the sane range is refused outright —
 *    a poisoned or absurd figure from a quote response must not
 *    reach a signature, and the balance/fee sufficiency check
 *    alone is not the place to catch it.
 *
 * The ceiling sits far above any plausible single call (the
 * swap routes this wallet signs measure in the low millions;
 * even whole-block-scale L2 calls stay under it) and far below
 * a poisoned value.
 *
 * AUD-062: the estimate itself is no longer used raw for
 * CONTRACT calls. estimateGas prices the call against the
 * state at simulation time; state-dependent transfers
 * (fee-on-transfer, first-transfer-to-new-holder, rebasing
 * paths) can consume more by execution time, and the send
 * then fails on-chain after passing simulation — burning the
 * fee anyway. Contract calls therefore carry the buffered
 * estimate ([bufferedEstimate]); plain transfers (empty
 * calldata) keep the estimate exact — a native transfer's
 * 21,000 cannot drift. The override composition is unchanged
 * and now reads against the buffered base: an override still
 * wins when it is higher, and the buffer wins when the
 * supplier's figure sits below what current state plus
 * headroom needs.
 */
object GasLimitPolicy {

    /** Sanity ceiling for a supplied gas-limit override. */
    val MAX_OVERRIDE: BigInteger = BigInteger("100000000")

    /**
     * AUD-062 buffer for contract calls: ×6/5 (+20%), the top
     * of the register's suggested ×1.1–1.2 band and the
     * headroom mainstream wallets apply to contract calls.
     * Named constants, never an inline magic factor.
     */
    val CONTRACT_BUFFER_NUMERATOR: BigInteger = BigInteger("6")
    val CONTRACT_BUFFER_DENOMINATOR: BigInteger = BigInteger("5")

    /**
     * The buffered estimate for a contract call: the estimate
     * scaled by the buffer factor (ceiling division, so the
     * headroom never rounds away), capped at [MAX_OVERRIDE] —
     * and never below the node's own estimate: the cap bounds
     * the BUFFER's inflation, it does not second-guess the
     * estimate downward.
     */
    fun bufferedEstimate(estimate: BigInteger): BigInteger {
        if (estimate.signum() <= 0) return estimate
        val scaled = (estimate * CONTRACT_BUFFER_NUMERATOR +
            (CONTRACT_BUFFER_DENOMINATOR - BigInteger.ONE)) / CONTRACT_BUFFER_DENOMINATOR
        return maxOf(estimate, minOf(scaled, MAX_OVERRIDE))
    }

    fun effectiveLimit(
        estimate: BigInteger,
        override: BigInteger?,
        contractCall: Boolean = false,
    ): BigInteger {
        val base = if (contractCall) bufferedEstimate(estimate) else estimate
        if (override == null) return base
        if (override.signum() <= 0 || override > MAX_OVERRIDE) {
            throw SendBlockedException(
                "Supplied gas limit $override is outside the sane range (1..$MAX_OVERRIDE) — blocked.",
            )
        }
        return maxOf(base, override)
    }
}
