package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

enum class FeeTier { SLOW, NORMAL, FAST }

/**
 * DEEP-FIX (DL-249): the ONE fee-tier name mapping. Send
 * and BatchSend each carried their own
 * when() over the tiers; QA2-009 pinned the names
 * (Slow/Standard/Fast) after BatchSend alone drifted to
 * "Normal". Every surface now reads the name from here —
 * Send's consequence suffixes are composed on top of it.
 */
object FeeTierLabels {
    fun name(tier: FeeTier): String = when (tier) {
        FeeTier.SLOW -> "Slow"
        FeeTier.NORMAL -> "Standard"
        FeeTier.FAST -> "Fast"
    }
}

data class FeeQuote(
    val maxPriorityFeePerGas: BigInteger,
    val maxFeePerGas: BigInteger,
    val baseFeePerGas: BigInteger,
)

/**
 * EIP-1559 fee tiers from eth_feeHistory (percentiles 10/50/90):
 *   slow   = 1.5 x baseFee + p10 priority
 *   normal = 2.0 x baseFee + p50 priority
 *   fast   = 2.5 x baseFee + p90 priority
 * Falls back to eth_gasPrice (used as both fee fields) when feeHistory is
 * unavailable on the endpoint.
 */
object FeeOracle {

    /**
     * A037: hard fee ceiling (1,000 gwei). An RPC reporting
     * above it is clamped, never amplified into a tier the
     * user signs at; the review shows the capped figure.
     */
    val MAX_FEE_PER_GAS_WEI: BigInteger =
        BigInteger.valueOf(1_000_000_000_000L)

    private fun capped(quote: FeeQuote): FeeQuote {
        val maxFee = minOf(quote.maxFeePerGas, MAX_FEE_PER_GAS_WEI)
        val priority = minOf(quote.maxPriorityFeePerGas, maxFee)
        return if (maxFee == quote.maxFeePerGas &&
            priority == quote.maxPriorityFeePerGas
        ) {
            quote
        } else {
            quote.copy(maxPriorityFeePerGas = priority, maxFeePerGas = maxFee)
        }
    }

    /**
     * BUGFIX B2 (CORE-379): the last quote read per chain +
     * tier, so the send FORM can show a labelled draft
     * estimate before anything is prepared. Only quotes this
     * process actually read are cached — the form never
     * invents a figure, and the review's prepared fee stays
     * the authority.
     */
    private val cache =
        java.util.concurrent.ConcurrentHashMap<Pair<Long, FeeTier>, FeeQuote>()

    /** The cached quote for a chain + tier, or null if none read yet. */
    fun cachedQuote(chainId: Long, tier: FeeTier): FeeQuote? =
        cache[chainId to tier]

    /** Records a quote (also used by tests to seed the cache). */
    fun recordQuote(chainId: Long, tier: FeeTier, quote: FeeQuote) {
        cache[chainId to tier] = quote
    }

    /** The percentiles the tier formula reads — one column per tier. */
    val TIER_PERCENTILES: List<Double> = listOf(10.0, 50.0, 90.0)

    suspend fun quote(rpc: RpcClient, tier: FeeTier): FeeQuote {
        val quote = try {
            val history = rpc.feeHistory(blockCount = 4, percentiles = TIER_PERCENTILES)
            quoteFromHistory(history, tier)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // DEEP-FIX (DL-036): cancellation is not a failure — rethrow it.
        } catch (e: Exception) {
            val gasPrice = rpc.gasPrice()
            FeeQuote(gasPrice, gasPrice, gasPrice)
        }
        val bounded = capped(quote)
        recordQuote(rpc.chain.chainId, tier, bounded)
        return bounded
    }

    /**
     * Wave3 (Send fee sheet): all three tiers from ONE
     * history sample, so the sheet can price Slow/Standard/
     * Fast side by side instead of asking for a blind
     * choice. Ordering invariant comes from
     * [quotesFromHistory] (QA2-001); the gasPrice fallback
     * prices every tier alike, honestly. Every quote read
     * is recorded, exactly as [quote] records its one.
     * Presentation only — prepare still re-prices the
     * chosen tier and remains the authority.
     */
    suspend fun quotes(rpc: RpcClient): Map<FeeTier, FeeQuote> {
        val result = try {
            val history = rpc.feeHistory(
                blockCount = 4, percentiles = TIER_PERCENTILES,
            )
            quotesFromHistory(history)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // DEEP-FIX (DL-036): cancellation is not a failure.
        } catch (e: Exception) {
            val gasPrice = rpc.gasPrice()
            FeeTier.entries.associateWith {
                FeeQuote(gasPrice, gasPrice, gasPrice)
            }
        }
        val bounded = result.mapValues { (_, quote) -> capped(quote) }
        bounded.forEach { (tier, quote) ->
            recordQuote(rpc.chain.chainId, tier, quote)
        }
        return bounded
    }

    /**
     * QA2-001: all three tiers from ONE history sample, with the
     * tier ordering invariant enforced by construction — Slow ≤
     * Standard ≤ Fast on BOTH quoted components, for any sample
     * shape. The per-tier quotes come from [quoteFromHistory]
     * unchanged; what this adds is the cumulative-maximum pass
     * the raw per-tier reads cannot guarantee on their own: a
     * small or ragged sample (a percentile column with fewer
     * rows than its neighbours, the pre-fix single-column reply)
     * can leave a faster tier's mean BELOW a slower one's, and
     * a surface could then print Slow dearer than Standard.
     * A tier's priority first rises to at least the previous
     * tier's, then its max fee (multiplier × base + priority,
     * multipliers strictly increasing) is floored at the
     * previous tier's max fee. On a well-formed sample the pass
     * changes nothing — the percentiles already order.
     */
    fun quotesFromHistory(history: JsonObject): Map<FeeTier, FeeQuote> {
        val ordered = FeeTier.entries.map { tier -> tier to quoteFromHistory(history, tier) }
        val result = LinkedHashMap<FeeTier, FeeQuote>()
        var prevPriority: BigInteger? = null
        var prevMaxFee: BigInteger? = null
        for ((tier, quote) in ordered) {
            val priority = prevPriority?.let { maxOf(quote.maxPriorityFeePerGas, it) }
                ?: quote.maxPriorityFeePerGas
            // The max fee keeps the quote's own formula shape —
            // its base part (maxFee − priority, exact: the
            // multiplier division happens before the priority is
            // added) plus the possibly-raised priority — and is
            // then floored at the previous tier's max fee.
            val raised = quote.maxFeePerGas +
                (priority - quote.maxPriorityFeePerGas)
            val maxFee = prevMaxFee?.let { maxOf(raised, it) } ?: raised
            result[tier] = if (priority == quote.maxPriorityFeePerGas && maxFee == quote.maxFeePerGas) {
                quote
            } else {
                quote.copy(maxPriorityFeePerGas = priority, maxFeePerGas = maxFee)
            }
            prevPriority = priority
            prevMaxFee = maxFee
        }
        return result
    }

    fun quoteFromHistory(history: JsonObject, tier: FeeTier): FeeQuote {
        val baseFees = (history["baseFeePerGas"] as? JsonArray)
            ?.map { Hex.parseQuantity(it.jsonPrimitive.content) }
            ?: throw IllegalArgumentException("feeHistory missing baseFeePerGas")
        // AUD-064: an EMPTY baseFeePerGas array threw a bare
        // NoSuchElementException from last(); name the actual
        // defect. (quote()'s fallback catches it the same way
        // it caught the old throw.)
        val baseFee = baseFees.lastOrNull()
            ?: throw IllegalArgumentException("feeHistory baseFeePerGas is empty")
        val rewards = (history["reward"] as? JsonArray)
            ?.map { row -> row.jsonArray.map { Hex.parseQuantity(it.jsonPrimitive.content) } }
            ?: emptyList()
        val percentileIndex = when (tier) { FeeTier.SLOW -> 0; FeeTier.NORMAL -> 1; FeeTier.FAST -> 2 }
        val priority = if (rewards.isEmpty()) {
            BigInteger.ZERO
        } else {
            val values = rewards.mapNotNull { it.getOrNull(percentileIndex) }
            // AUD-064: reward rows shorter than the percentile
            // index leave no values at all — the mean then
            // divided by zero. No samples means no priority
            // signal: ZERO, not a crash.
            if (values.isEmpty()) {
                BigInteger.ZERO
            } else {
                values.fold(BigInteger.ZERO) { a, b -> a + b } / BigInteger.valueOf(values.size.toLong())
            }
        }
        val multiplierTimes2 = when (tier) { FeeTier.SLOW -> 3L; FeeTier.NORMAL -> 4L; FeeTier.FAST -> 5L }
        val maxFee = baseFee * BigInteger.valueOf(multiplierTimes2) / BigInteger.valueOf(2L) + priority
        return capped(
            FeeQuote(
                maxPriorityFeePerGas = priority,
                maxFeePerGas = maxFee,
                baseFeePerGas = baseFee,
            ),
        )
    }

    /**
     * BUGFIX B2 (CORE-379): the draft estimate's arithmetic.
     * A plain native send is 21,000 gas by protocol; an
     * ERC-20 transfer typically lands near 65,000. The
     * estimate is units × the cached quote's max fee — an
     * upper-bound-flavoured figure, labelled an estimate on
     * the form; the review re-prices from the real prepare.
     */
    fun draftEstimateWei(quote: FeeQuote, isTokenTransfer: Boolean): BigInteger {
        val units = if (isTokenTransfer) TOKEN_TRANSFER_UNITS else NATIVE_TRANSFER_UNITS
        return units * quote.maxFeePerGas
    }

    val NATIVE_TRANSFER_UNITS: BigInteger = BigInteger.valueOf(21_000)
    val TOKEN_TRANSFER_UNITS: BigInteger = BigInteger.valueOf(65_000)
}
