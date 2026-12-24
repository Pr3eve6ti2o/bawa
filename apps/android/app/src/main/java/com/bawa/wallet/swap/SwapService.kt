package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.SendBlockedException
import com.bawa.wallet.send.SendService
import com.bawa.wallet.send.Signer
import com.bawa.wallet.send.TxIntent
import java.math.BigInteger

/**
 * Price-impact bands: warn at 5%, severe at 10% (B15, Rainbow
 * thresholds), and FORBIDDEN at 50% (B17). Unstoppable's fourth band
 * stops at colouring ≥50% red — their confirm gate never sees the
 * impact value (verified in their code, deep research 1 Dec 2026).
 * Our FORBIDDEN is a hard block with no override: our own
 * strengthening, adopted as proposed.
 */
enum class ImpactLevel { NONE, WARN, SEVERE, FORBIDDEN }

/**
 * Swap execution on top of LI.FI quotes and the B07 send pipeline.
 *
 * Safety stack, in order:
 *  1. Response integrity — the quote's tokens/chains/amount must match what
 *     was requested; a mismatched API response is never signed.
 *  2. Contract policy (B18) — the transaction target and the approval
 *     spender are each validated against the bundled per-chain policy
 *     (SpenderPolicy; Diamond-only on live evidence). Anything outside
 *     the policy is refused before signable data is used.
 *  3. Exact-amount approvals — approve(spender, fromAmount), never unlimited.
 *  4. B07 pipeline — simulation gate, post-sign verification, hash check.
 */
class SwapService(
    private val sendService: SendService = SendService(),
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
) {
    companion object {
        /** LI.FI Diamond — the same deployment address on every v1 chain. */
        const val LIFI_DIAMOND = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE"
        val NATIVE_ADDRESSES = setOf(
            "0x0000000000000000000000000000000000000000",
            "0xEeeeeEeeeEeEeeEeEeEeeEEEeeeeEeeeeeeeEEeE",
        )

        fun isNative(token: String): Boolean = NATIVE_ADDRESSES.any { it.equals(token, ignoreCase = true) }

        /** ERC-20 approve(address,uint256) selector — must never appear in swap calldata. */
        const val APPROVE_SELECTOR = "095ea7b3"

        /** Impact % = (fromUsd − toUsd) / fromUsd × 100; null when fromUsd is missing/zero. */
        fun priceImpactPercent(
            fromUsd: java.math.BigDecimal?,
            toUsd: java.math.BigDecimal?,
            extraReceivedUsd: java.math.BigDecimal? = null,
        ): java.math.BigDecimal? {
            if (fromUsd == null || toUsd == null || fromUsd.signum() <= 0) return null
            // Relay gas top-up is received value bought from
            // the input; excluding it would fake a severe
            // impact on every top-up route.
            return (fromUsd - toUsd -
                (extraReceivedUsd ?: java.math.BigDecimal.ZERO))
                .divide(fromUsd, 6, java.math.RoundingMode.HALF_UP)
                .multiply(java.math.BigDecimal(100))
        }

        /**
         * The band for a KNOWN impact. A null percent maps to
         * NONE here only as the band-of-record for comparisons
         * (QuoteDiffPolicy); on the confirm path null means
         * UNKNOWN and [ImpactPolicy] fails closed on it
         * (AUD-003) — no caller may read this NONE as "no
         * impact" for a quote it is about to confirm.
         */
        fun impactLevel(percent: java.math.BigDecimal?): ImpactLevel = when {
            percent == null -> ImpactLevel.NONE
            percent >= java.math.BigDecimal(50) -> ImpactLevel.FORBIDDEN
            percent >= java.math.BigDecimal.TEN -> ImpactLevel.SEVERE
            percent >= java.math.BigDecimal(5) -> ImpactLevel.WARN
            else -> ImpactLevel.NONE
        }

        /**
         * B18 user ceiling (Tonkeeper's shape, our metric): a quote
         * whose price impact is strictly ABOVE the user's ceiling is
         * blocked. Layered under the absolute FORBIDDEN band — at
         * ≥50% the B17 block speaks first regardless of the ceiling.
         */
        fun exceedsUserCeiling(percent: java.math.BigDecimal?, ceilingPct: Int): Boolean =
            percent != null && percent > java.math.BigDecimal(ceilingPct)

        /**
         * B18 — multi-route ranking rule, recorded beside the
         * single-quote path so the deferred multi-route UI slots in
         * without redesign. This is the upstream verified rule
         * (ranking.rs, deep research 1 Dec 2026):
         *
         *  1. Stable descending sort on output value (toAmountUsd) —
         *     equal outputs keep their input order.
         *  2. Drop every quote strictly below 50% of the best output
         *     (MAX_SHORTFALL_BPS = 5_000): a quote worth exactly half
         *     of the best is KEPT.
         *  3. (Upstream also promotes a preferred provider within a bps
         *     tolerance of the best; we have no preferred provider —
         *     LI.FI is the only source — so that step is a no-op
         *     until a second provider exists.)
         *
         * Today the app requests a single quote, so this runs on a
         * one-element list; the rule is implemented and unit-tested
         * now so the behaviour is pinned before the UI exists.
         */
        const val MAX_SHORTFALL_BPS = 5_000

        fun rankQuotes(quotes: List<SwapQuote>): List<SwapQuote> {
            if (quotes.size < 2) return quotes
            val sorted = quotes.sortedByDescending { it.toAmountUsd ?: java.math.BigDecimal.ZERO }
            val best = sorted.first().toAmountUsd ?: java.math.BigDecimal.ZERO
            if (best.signum() <= 0) return sorted
            val hundred = java.math.BigDecimal(10_000)
            // keep iff value × 10_000 ≥ best × (10_000 − MAX_SHORTFALL_BPS)
            val floorTimes = best.multiply(java.math.BigDecimal(10_000 - MAX_SHORTFALL_BPS))
            return sorted.filter {
                (it.toAmountUsd ?: java.math.BigDecimal.ZERO).multiply(hundred) >= floorTimes
            }
        }
    }

    /**
     * Pre-sign calldata verification (B15, Rabby's pattern — the pre-sign
     * half of the DA-012 lesson). Fail-closed local checks on the exact
     * bytes about to be signed:
     *  1. Calldata must carry a 4-byte selector.
     *  2. The top-level call must not be an ERC-20 approve, and no approve
     *     selector may be embedded anywhere in the payload — a swap must
     *     never smuggle an approval (approvals go through the exact-amount
     *     approval intent, separately).
     *  3. The owner's own address must appear in the calldata (LI.FI
     *     encodes the receiver in the call data; a quote paying someone
     *     else is blocked). This is a presence check, not a full ABI
     *     decode — recorded honestly as such.
     */
    fun verifyCalldata(quote: SwapQuote, owner: String) {
        val data = quote.txData.lowercase()
        if (!data.startsWith("0x") || data.length < 10) {
            throw SendBlockedException("This swap can't be verified — blocked for your safety.")
        }
        val body = data.removePrefix("0x")
        if (body.substring(0, 8) == APPROVE_SELECTOR || body.drop(8).contains(APPROVE_SELECTOR)) {
            throw SendBlockedException("This swap asks for a token approval it should not need — blocked.")
        }
        val ownerHex = owner.lowercase().removePrefix("0x")
        if (!body.contains(ownerHex)) {
            throw SendBlockedException("This swap does not pay your address — blocked.")
        }
    }

    fun validateQuote(
        quote: SwapQuote,
        expectedFromToken: String,
        expectedFromAmount: BigInteger,
        expectedToToken: String,
        expectedToChainId: Long,
    ) {
        if (!quote.fromToken.equals(expectedFromToken, ignoreCase = true) &&
            !(isNative(quote.fromToken) && isNative(expectedFromToken))
        ) {
            throw SendBlockedException("Quote fromToken ${quote.fromToken} != requested $expectedFromToken")
        }
        if (quote.fromAmount != expectedFromAmount) {
            throw SendBlockedException("Quote fromAmount ${quote.fromAmount} != requested $expectedFromAmount")
        }
        // AUD-028: the receive side is part of the same mandatory
        // match. Until now only the from side was checked, so a
        // wrong/compromised LI.FI response returning a different
        // receive token passed this validation and only the review
        // screen's rendering stood before signing. The toChainId
        // check covers the same-chain swaps this wallet executes
        // (the caller's chain is the requested destination chain);
        // quote.fromChainId is enforced against the execution
        // chain in swapIntent. Mirrors JupiterPolicy.matchesRequest.
        if (!quote.toToken.equals(expectedToToken, ignoreCase = true) &&
            !(isNative(quote.toToken) && isNative(expectedToToken))
        ) {
            throw SendBlockedException("Quote toToken ${quote.toToken} != requested $expectedToToken")
        }
        if (quote.toChainId != expectedToChainId) {
            throw SendBlockedException("Quote toChainId ${quote.toChainId} != requested $expectedToChainId")
        }
        // JOB5-2F (swap F3): receive-side amount coherence —
        // the AUD-028 match above checks WHAT is received, but
        // nothing checked that the amounts are sane: a zero or
        // negative receive, or a minimum above the expected
        // receive, passed the gate and only the review screen's
        // rendering stood after it. The router still enforces
        // toAmountMin on-chain as the backstop; this is the
        // code-level invariant in front of it.
        if (quote.toAmount.signum() <= 0) {
            throw SendBlockedException("Quote toAmount ${quote.toAmount} is not positive")
        }
        if (quote.toAmountMin.signum() <= 0) {
            throw SendBlockedException("Quote toAmountMin ${quote.toAmountMin} is not positive")
        }
        if (quote.toAmountMin > quote.toAmount) {
            throw SendBlockedException("Quote toAmountMin ${quote.toAmountMin} exceeds toAmount ${quote.toAmount}")
        }
        // Estimate-only is gas.zip's shape alone: expected
        // output, no minimum. Any other source claiming it,
        // or a placeholder minimum that is not the expected
        // figure, is refused — the flag can never be used
        // to dress an estimate as a guarantee elsewhere.
        if (quote.estimateOnly &&
            (quote.source != SwapQuote.SOURCE_GASZIP ||
                quote.toAmountMin != quote.toAmount)
        ) {
            throw SendBlockedException("Estimate quote shape is not valid — blocked.")
        }
        if (!AddressValidation.isValidEvmAddress(quote.txTo)) {
            throw SendBlockedException("Quote target is not a valid address: ${quote.txTo}")
        }
        // B18: central, mandatory contract policy (SpenderPolicy) —
        // the call target and the approval spender are validated
        // independently against the bundled per-chain lists. This
        // replaces B15's narrower allowlist (Diamond-or-approvalAddress);
        // live evidence (1 Dec 2026, all six chains) is that LI.FI
        // always targets and approves the Diamond, so the policy is
        // Diamond-only and anything else is refused by name.
        when (val policy = SpenderPolicy.check(quote.fromChainId, quote.txTo, quote.approvalAddress)) {
            is SpenderPolicy.Result.Refused -> throw SendBlockedException(policy.reason)
            SpenderPolicy.Result.Allowed -> Unit
        }
        // AUD-069: the FORBIDDEN band is enforced HERE, at
        // the service layer every execution path passes
        // through. Until now it lived only in the Swap
        // screen's state, so any other caller of the
        // execution path could sign a ≥50%-impact quote the
        // screen would have refused. A null impact (USD
        // values unknown) does NOT trip this check — the
        // confirm path's ImpactPolicy fails closed on
        // unknown separately (AUD-003); this is the
        // known-figure hard block.
        val impact = priceImpactPercent(
            quote.fromAmountUsd, quote.toAmountUsd,
            quote.extraReceivedUsd,
        )
        if (impactLevel(impact) == ImpactLevel.FORBIDDEN) {
            throw SendBlockedException(
                "Quote price impact $impact% is in the forbidden band (>= 50%)",
            )
        }
        if (isNative(quote.fromToken) && quote.txValue != quote.fromAmount) {
            throw SendBlockedException("Native swap value ${quote.txValue} != fromAmount ${quote.fromAmount}")
        }
        if (!isNative(quote.fromToken) && quote.txValue != BigInteger.ZERO) {
            throw SendBlockedException("Token swap unexpectedly carries native value ${quote.txValue}")
        }
    }

    /**
     * JOB5-2F (swap F1): execution-entry enforcement. Until
     * now [validateQuote] was invoked only by the Swap screen
     * at quote-fetch time, so the AUD-069 claim that the
     * FORBIDDEN band (and with it SpenderPolicy, the integrity
     * match and the native-value checks) is enforced "at the
     * service layer every execution path passes through" did
     * not hold for the execution functions themselves — a
     * caller of [swapIntent] / [approvalIntentIfNeeded] could
     * sign a quote that was never checked, and the approval
     * path did not even assert the quote's chain. Both entry
     * points now pass through this first: the quote is
     * validated against its own requested fields (the same
     * immutable quote the screen validated at fetch time, so
     * the shipped flow behaves identically for valid quotes)
     * and against the execution chain — the chain assertion
     * [swapIntent] already made, now shared by the approval
     * path, and the destination-chain match made against the
     * execution chain (same-chain swaps only).
     */
    private fun validateForExecution(chain: Chain, quote: SwapQuote) {
        require(quote.fromChainId == chain.chainId) { "quote is for chain ${quote.fromChainId}, not ${chain.chainId}" }
        validateQuote(quote, quote.fromToken, quote.fromAmount, quote.toToken, chain.chainId)
    }

    /** Current allowance of [spender] over [owner]'s [token]. */
    suspend fun allowance(chain: Chain, token: String, owner: String, spender: String): BigInteger {
        val rpc = rpcFor(chain)
        return Erc20.decodeUint256(rpc.ethCall(token, Erc20.allowanceData(owner, spender)))
    }

    /**
     * If the swap needs an approval, builds its intent (exact amount only).
     * Returns null when the existing allowance already covers the swap.
     */
    suspend fun approvalIntentIfNeeded(
        chain: Chain,
        quote: SwapQuote,
        owner: String,
        tier: FeeTier = FeeTier.NORMAL,
        // Wave3: non-null = cross-chain execution bound to
        // the user's request (CrossExecution). The approval
        // is never built for a quote whose bridge call has
        // not decoded and bound first.
        crossRequest: CrossUserRequest? = null,
    ): TxIntent? {
        if (crossRequest != null) {
            CrossExecution.validate(chain, quote, crossRequest)
            require(owner.equals(crossRequest.recipient, ignoreCase = true)) {
                "cross-chain owner is not the request recipient"
            }
        } else {
            validateForExecution(chain, quote)
        }
        if (isNative(quote.fromToken)) return null
        val spender = quote.approvalAddress
            ?: throw SendBlockedException("This quote can't be used safely — get a new quote and try again.")
        val current = allowance(chain, quote.fromToken, owner, spender)
        if (current >= quote.fromAmount) return null
        return sendService.prepare(
            chain = chain,
            from = owner,
            to = quote.fromToken,
            value = BigInteger.ZERO,
            data = Erc20.approveData(spender, quote.fromAmount),
            tier = tier,
        )
    }

    /** Builds the swap intent from the quote's transactionRequest.
     *  [verify] is the Defense System calldata check (B17): when the
     *  user has toggled that check off, the pre-sign calldata
     *  verification is skipped — visibly, never silently.
     *  AUD-029: the quote's gas limit goes to prepare as a FLOOR,
     *  not a replacement — prepare still runs its own estimateGas
     *  and signs max(estimate, quote limit) under GasLimitPolicy's
     *  sanity ceiling. The production order makes this safe: the
     *  exact-amount approval is broadcast and confirmed before
     *  this runs, so the estimate sees the allowance in place. */
    suspend fun swapIntent(
        chain: Chain,
        quote: SwapQuote,
        from: String,
        tier: FeeTier = FeeTier.NORMAL,
        verify: Boolean = true,
        crossRequest: CrossUserRequest? = null,
    ): TxIntent {
        if (crossRequest != null) {
            // Cross-chain calldata verification is not
            // toggleable: the Defense toggle governs the
            // same-chain presence check, never the bridge
            // decode that binds recipient/destination/minimum.
            CrossExecution.validate(chain, quote, crossRequest)
            require(from.equals(crossRequest.recipient, ignoreCase = true)) {
                "cross-chain sender is not the request recipient"
            }
        } else {
            validateForExecution(chain, quote)
            if (verify) verifyCalldata(quote, from)
        }
        return sendService.prepare(
            chain = chain,
            from = from,
            to = quote.txTo,
            value = quote.txValue,
            data = Hex.hexToBytes(quote.txData),
            tier = tier,
            gasLimitOverride = quote.txGasLimit,
        )
    }

    suspend fun executeIntent(chain: Chain, intent: TxIntent, signer: Signer): String =
        sendService.execute(chain, intent, signer)

    suspend fun awaitConfirmation(chain: Chain, txHash: String) =
        sendService.awaitConfirmation(chain, txHash, timeoutMillis = 180_000, pollMillis = 3_000)
}
