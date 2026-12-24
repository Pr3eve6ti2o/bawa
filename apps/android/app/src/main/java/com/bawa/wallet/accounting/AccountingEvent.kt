package com.bawa.wallet.accounting

import java.math.BigDecimal
import java.math.BigInteger

/**
 * G30 — cost basis + PnL (design: branches/G30-cost-basis-design.md, approved
 * 4 Dec 2026 with the recommended defaults on all nine open questions).
 *
 * This file is the pure domain model of the accounting layer. Everything here
 * is JVM-testable: no Android, no Room, no network. All quantities are raw
 * on-chain units ([BigInteger]); all money is USD [BigDecimal]. No floating
 * point anywhere in the accounting layer (design §7.4).
 *
 * An [AccountingEvent] is the unit of truth (design §3/§7.1): an append-only
 * record of one asset movement leg. Lots and matches are DERIVED from events
 * by [FifoEngine] — rebuild-don't-mutate — so correcting an event and
 * rebuilding is the only repair path.
 */

/** Which asset family a pool belongs to (design §2.1). */
enum class Family { EVM, BTC, SOL, BCH, LTC, DOGE, DASH, ZEC, ATOM, OSMO, TIA, INJ, SEI_COSMOS, RUNE, CACAO, NOBLE, TON, TRON, SUI, APTOS, XRP, NEAR, XLM, ALGO, DOT, ADA }

/** Event kinds (design §3). FEE_ONLY events carry no value leg of their own. */
enum class EventKind { ACQUIRE, DISPOSE, OWN_TRANSFER_OUT, OWN_TRANSFER_IN, REWARD, FEE_ONLY }

/**
 * Price provenance tiers (design §4). A tier is never upgraded silently; the
 * only sanctioned upgrade is UNKNOWN -> ESTIMATED when a daily candle later
 * lands for the event's day (a data event, §4.3).
 */
enum class PriceTier { EXACT, ESTIMATED, UNKNOWN }

/** Where an event came from (design §3). */
enum class Provenance { JOURNAL, BACKFILL, INFERRED }

/**
 * Coverage states (design §5.5). NO_SOURCE is the per-asset "chain has no
 * history source" state (§6's no-source sentence) — it is not a coverage
 * judgement about the user, it is a statement about the app.
 */
enum class CoverageState { FULL, FULL_ESTIMATED, PARTIAL, NONE, NO_SOURCE }

/**
 * Canonical asset keys. EVM pools are chain-scoped (design §2.1: USDC on Base
 * is a different pool from USDC on Ethereum); BTC is one pool; SOL is one
 * pool; each SPL mint is its own pool. The sentinel chain ids (-1 BTC, -2 SOL)
 * follow the precedent TokenIcon already uses for the non-EVM families.
 */
object AssetKeys {
    const val BTC_CHAIN_ID: Long = -1L
    const val SOL_CHAIN_ID: Long = -2L
    // R7 (UPSTREAM-DATA Batch 3): the five UTXO chains continue
    // the negative sentinel run (-3L is the SPL tile key in
    // NonEvmScreen — see UtxoChains.chainIdFor).
    const val BCH_CHAIN_ID: Long = -4L
    const val LTC_CHAIN_ID: Long = -5L
    const val DOGE_CHAIN_ID: Long = -6L
    const val DASH_CHAIN_ID: Long = -7L
    const val ZEC_CHAIN_ID: Long = -8L
    // R1 (UPSTREAM-DATA Batch 4a): the eight Cosmos chains
    // continue the negative sentinel run (see
    // CosmosChains.chainIdFor).
    const val ATOM_CHAIN_ID: Long = -9L
    const val OSMO_CHAIN_ID: Long = -10L
    const val TIA_CHAIN_ID: Long = -11L
    const val INJ_CHAIN_ID: Long = -12L
    const val SEI_COSMOS_CHAIN_ID: Long = -13L
    const val RUNE_CHAIN_ID: Long = -14L
    const val CACAO_CHAIN_ID: Long = -15L
    const val NOBLE_CHAIN_ID: Long = -16L
    // R2/R3 (UPSTREAM-DATA Batch 4b): TON and Tron continue
    // the negative sentinel run (see TonChains.chainIdFor
    // / TronChains.chainIdFor).
    const val TON_CHAIN_ID: Long = -17L
    const val TRON_CHAIN_ID: Long = -18L
    // R4/R5 (UPSTREAM-DATA Batch 4c): Sui and Aptos continue
    // the negative sentinel run (see SuiChains.chainIdFor
    // / AptosChains.chainIdFor).
    const val SUI_CHAIN_ID: Long = -19L
    const val APTOS_CHAIN_ID: Long = -20L
    // R6 (UPSTREAM-DATA Batch 4d): the six singles continue
    // the negative sentinel run (see SinglesChains.chainIdFor).
    const val XRP_CHAIN_ID: Long = -21L
    const val NEAR_CHAIN_ID: Long = -22L
    const val XLM_CHAIN_ID: Long = -23L
    const val ALGO_CHAIN_ID: Long = -24L
    const val DOT_CHAIN_ID: Long = -25L
    const val ADA_CHAIN_ID: Long = -26L
    const val NATIVE: String = "native"

    fun evm(chainId: Long, contract: String?): String =
        "$chainId:${contract?.lowercase() ?: NATIVE}"

    fun contractOf(assetKey: String): String? =
        assetKey.substringAfter(':').takeIf { it != NATIVE }

    val BTC: String = "$BTC_CHAIN_ID:$NATIVE"
    val SOL: String = "$SOL_CHAIN_ID:$NATIVE"

    /** The native-asset key for any negative-sentinel (non-EVM) chain id. */
    fun utxo(chainId: Long): String = "$chainId:$NATIVE"

    fun spl(mint: String): String = "$SOL_CHAIN_ID:$mint"
}

/**
 * One accounting event (design §7.1). [id] is the storage identity used to
 * link lots and matches back to the event that created them; locally built,
 * not-yet-stored events carry id 0 and the storage layer derives the real id
 * from the event's natural key (see AccountingStore.eventKeyOf).
 *
 * [unitPriceUsd] is the USD price of ONE WHOLE unit of the asset at the event
 * (design §7.1). It is null when the price is unknown — the tier then reads
 * UNKNOWN unless the event is an INFERRED swap acquisition whose price is
 * resolved by the pairing identity at rebuild time (§2.5).
 *
 * Fee fields (design §2.6): [feeAssetKey]/[feeAmountRaw] say what left the
 * wallet as the transaction's network fee; [feeUsd] is its USD value at the
 * event. Journal events are written with the fee unknown (the worst-case fee
 * in a TxIntent is NOT the fee paid) and the fee is filled later from the
 * history corpus by the backfill pass — see AccountingService.
 */
data class AccountingEvent(
    val id: Long = 0L,
    val account: String,
    val family: Family,
    val chainId: Long,
    val txHash: String,
    val legIndex: Int,
    val timestampMillis: Long,
    val kind: EventKind,
    val assetKey: String,
    val amountRaw: BigInteger,
    val unitPriceUsd: BigDecimal?,
    val priceTier: PriceTier,
    val provenance: Provenance,
    val feeAssetKey: String? = null,
    val feeAmountRaw: BigInteger? = null,
    val feeUsd: BigDecimal? = null,
) {
    /** Lowercase-normalised account + hash, as stored (design §7.1). */
    val accountKey: String get() = account.lowercase()
    val txHashKey: String get() = txHash.lowercase()
}

/** A lot slice carried across an own-account transfer (design §5.2). */
data class CarriedLot(
    val amountRaw: BigInteger,
    val unitCostUsd: BigDecimal?,
    val priceTier: PriceTier,
    val acquiredAtMillis: Long,
)

/** A remaining (possibly partially consumed) lot after a rebuild. */
data class EngineLot(
    val acquiredEventId: Long,
    val acquiredAtMillis: Long,
    val amountRaw: BigInteger,
    val remainingRaw: BigInteger,
    val unitCostUsd: BigDecimal?,
    val priceTier: PriceTier,
)

/** One disposal slice matched against one lot (design §7.1 cost_matches). */
data class EngineMatch(
    val disposalEventId: Long,
    val lotEventId: Long,
    val amountRaw: BigInteger,
    /** Null = this slice's gain is uncomputable (unknown basis or proceeds). */
    val realisedGainUsd: BigDecimal?,
    /** True for fee micro-disposals and fee-only events (excluded from the
     *  realised headline per design §2.6; see FifoEngine's fee model). */
    val fee: Boolean,
    /** True when reconciliation invented this disposal (excess lots, §5.1). */
    val unrecorded: Boolean,
)

/**
 * The rebuilt state of one (account, asset) pool plus its coverage verdict —
 * the only thing a surface may render from (design §5/§6). [PoolReport] is
 * what the token page consumes; lots/matches are persisted alongside it.
 */
data class PoolReport(
    val account: String,
    val assetKey: String,
    val balanceRaw: BigInteger,
    /** Remaining quantity whose basis is known (EXACT or ESTIMATED). */
    val knownQtyRaw: BigInteger,
    /** Remaining quantity held in UNKNOWN-basis lots. */
    val unknownQtyRaw: BigInteger,
    /** Balance quantity no event explains (design §5.1 shortfall). */
    val unexplainedRaw: BigInteger,
    /** Unrealised gain over known-basis lots at [currentPriceUsd]; null when
     *  there is no current price to value against. */
    val unrealisedGainUsd: BigDecimal?,
    val currentPriceUsd: BigDecimal?,
    val unrealisedCoverage: CoverageState,
    val realisedCoverage: CoverageState,
    /** Sum of computable disposal gains (fee matches excluded). Null when no
     *  disposal has a computable gain. Retained for future surfaces (§6's
     *  realised-detail wording); the v1 token page does not render it. */
    val realisedGainUsd: BigDecimal?,
    /** Disposals reconciliation had to invent (§5.1 excess case). */
    val unrecordedDisposals: Int,
    /** Oldest timestamp the history corpus reached for this pool's chain, or
     *  null when the crawl completed to the start of the address's history. */
    val historyReadBackToMillis: Long?,
    /** DEEP-FIX (DL-083): false when the service's bounded
     *  carried-slice propagation exhausted its pass budget
     *  without reaching its fixpoint — the figures are the
     *  last pass's, and a surface can say the basis is still
     *  settling instead of presenting them as final. The
     *  engine itself always reports true; AccountingService
     *  stamps the real value on its reports. */
    val propagationConverged: Boolean = true,
)

data class PoolOutput(
    val lots: List<EngineLot>,
    val matches: List<EngineMatch>,
    /** Slices consumed by OWN_TRANSFER_OUT events, keyed "txHash|assetKey". */
    val carriedOut: Map<String, List<CarriedLot>>,
    val report: PoolReport,
)

object AccountingEvents {
    /**
     * Canonical leg ordering inside one transaction (design §7.1: legIndex is
     * the event's position within its tx). BOTH writers — the journal and the
     * backfill adapter — assign leg indexes through this single function over
     * the same leg set, so the same on-chain transaction derives the same
     * (legIndex, kind, assetKey, amountRaw) identity from either writer and
     * the storage primary key dedupes them.
     */
    private fun kindOrder(kind: EventKind): Int = when (kind) {
        EventKind.DISPOSE -> 0
        EventKind.ACQUIRE -> 1
        EventKind.OWN_TRANSFER_OUT -> 2
        EventKind.OWN_TRANSFER_IN -> 3
        EventKind.REWARD -> 4
        EventKind.FEE_ONLY -> 5
    }

    fun assignLegIndexes(events: List<AccountingEvent>): List<AccountingEvent> {
        val sorted = events.sortedWith(
            compareBy<AccountingEvent> { kindOrder(it.kind) }
                .thenBy { it.assetKey }
                .thenBy { it.amountRaw }
        )
        return sorted.mapIndexed { index, event -> event.copy(legIndex = index) }
    }

    fun carriedKey(txHash: String, assetKey: String): String =
        "${txHash.lowercase()}|$assetKey"

    /** Tier precedence for storage upserts: a stored event is never
     *  downgraded (design §4.3 — EXACT beats ESTIMATED beats UNKNOWN). */
    fun tierRank(tier: PriceTier): Int = when (tier) {
        PriceTier.EXACT -> 3
        PriceTier.ESTIMATED -> 2
        PriceTier.UNKNOWN -> 1
    }
}
