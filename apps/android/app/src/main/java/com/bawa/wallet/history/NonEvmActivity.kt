package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nonevm.NonEvmHistory
import com.bawa.wallet.nonevm.NonEvmHistoryItem
import java.math.BigInteger

/**
 * BH-510: non-EVM chains in the unified Activity feed.
 * Sentinel chain ids follow the established negative run
 * (AssetKeys / SinglesChains): BTC -1, SOL -2, UTXO -4..-8,
 * Cosmos -9..-16, TON -17, TRX -18, SUI -19, APT -20,
 * XRP -21, NEAR -22, XLM -23, ALGO -24, DOT -25, ADA -26.
 * Kinds with a keyless history reader load real rows;
 * kinds without one (NEAR/XLM/ALGO/DOT today) still appear
 * in the network filter and coverage sheet as unavailable
 * — named, never silently absent. SPL is a token on
 * Solana, not a network row.
 */
object NonEvmActivity {

    const val UNKNOWN_AMOUNT_METHOD = "unknown-amount"

    private val SENTINELS: Map<String, Long> = mapOf(
        "BTC" to -1L, "SOL" to -2L,
        "BCH" to -4L, "LTC" to -5L, "DOGE" to -6L, "DASH" to -7L,
        "ZEC" to -8L,
        "ATOM" to -9L, "OSMO" to -10L, "TIA" to -11L, "INJ" to -12L,
        "SEI" to -13L, "RUNE" to -14L, "CACAO" to -15L, "NOBLE" to -16L,
        "TON" to -17L, "TRX" to -18L, "SUI" to -19L, "APT" to -20L,
        "XRP" to -21L, "NEAR" to -22L, "XLM" to -23L, "ALGO" to -24L,
        "DOT" to -25L, "ADA" to -26L,
    )

    /** Explorer roots where "<base>/tx/<hash>" is the tx page. */
    private val EXPLORERS: Map<String, String> = mapOf(
        "BTC" to "https://mempool.space",
        "SOL" to "https://solscan.io",
        "XRP" to "https://xrpscan.com",
        "LTC" to "https://litecoinspace.org",
        "NEAR" to "https://nearblocks.io",
    )

    fun chainIdFor(kind: String): Long? = SENTINELS[kind]

    /** True when a keyless history reader exists for [kind]. */
    fun hasReader(kind: String): Boolean = kind in NonEvmHistory.KINDS

    /** Synthetic feed chain for a held non-EVM asset. */
    fun chainFor(
        kind: String,
        name: String,
        symbol: String,
        decimals: Int,
    ): Chain? {
        val id = SENTINELS[kind] ?: return null
        return Chain(
            chainId = id,
            name = name,
            nativeSymbol = symbol,
            nativeDecimals = decimals,
            rpcUrls = emptyList(),
            blockscoutBase = "",
            explorerBase = EXPLORERS[kind] ?: "",
        )
    }

    /**
     * One reader item as a feed item. Direction from the
     * signed amount. An unstated amount carries the
     * "unknown-amount" method marker so the row verb reads
     * "Transaction" — never an invented Received/Sent.
     */
    fun toHistoryItem(chainId: Long, item: NonEvmHistoryItem): HistoryItem {
        val amount = item.amountRaw
        val direction = when {
            amount == null -> Direction.IN
            amount.signum() > 0 -> Direction.IN
            amount.signum() < 0 -> Direction.OUT
            else -> Direction.SELF
        }
        val failed = item.status?.contains("fail", ignoreCase = true) == true
        val pending = item.status?.contains("pending", ignoreCase = true) == true
        return HistoryItem(
            chainId = chainId,
            hash = item.hash,
            timestampMillis = item.timestampMillis,
            direction = direction,
            counterparty = item.counterparty,
            valueRaw = (amount?.abs() ?: BigInteger.ZERO).toString(),
            feeWei = null,
            status = if (failed) "error" else "ok",
            method = if (amount == null) UNKNOWN_AMOUNT_METHOD else null,
            isTokenTransfer = false,
            tokenContract = null,
            tokenSymbol = null,
            tokenDecimals = null,
            pending = pending,
        )
    }

    /** Section for a held kind before/without a reader. */
    fun unavailableSection(chain: Chain): ChainFeedSection =
        ChainFeedSection(chain, ChainLoadStatus.UNAVAILABLE)
}
