package com.bawa.wallet.accounting

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * An event after the service-level resolution passes (swap pairing, fee
 * allocation) have run — the form [FifoEngine] consumes. [feeAllocatedToPair]
 * marks a DISPOSE whose transaction fee was allocated to the paired
 * acquisition's cost (design §2.6 acquisition-side rule): the fee must then
 * NOT also reduce this disposal's proceeds, or one fee would be counted
 * twice. The fee quantity itself, when paid in the disposed asset, is still
 * consumed from this pool by the quantity-extension rule.
 */
data class ResolvedEvent(
    val event: AccountingEvent,
    val feeAllocatedToPair: Boolean = false,
)

/**
 * The pure FIFO engine (design §5/§7.4). Rebuild-don't-mutate: given the
 * pool's full event stream, the carried-in lot slices for own-account
 * transfers, and the live balance, it derives lots, matches and the coverage
 * verdict from scratch. No I/O, no clock, no floating point.
 *
 * Fee model (the implementation's reading of §2.6, recorded in the branch
 * file): every fee is accounted exactly once.
 *  - fee paid in the disposed asset: the disposal's consumed quantity extends
 *    by the fee quantity (the fee's cost rides inside the disposal match);
 *  - fee paid in a different asset, disposal unpaired: proceeds are reduced
 *    by the fee's USD value, and the fee quantity is a micro-disposal in the
 *    fee asset's own pool (a FEE_ONLY event the service synthesises);
 *  - fee of a paired swap: allocated to the acquired lot's cost by the
 *    service's pairing pass; the micro-disposal still reconciles the fee
 *    pool's quantity;
 *  - fee-only events (approvals, failed transactions, NFT sends, stake
 *    mechanics): micro-disposals whose matches are flagged fee and EXCLUDED
 *    from every realised headline (§2.6).
 */
object FifoEngine {

    /**
     * Reconciliation dust tolerance (design §5.1: "a dust tolerance of the
     * asset's smallest display unit is permitted and stated in code"). The
     * app's smallest displayed amount unit is 1e-6 of a whole token
     * (FiatDisplay/AssetRow formatting), so dust is one of those units in raw
     * terms — 10^(decimals-6) raw, or 1 raw for assets with <= 6 decimals.
     */
    fun dustRaw(decimals: Int): BigInteger =
        if (decimals > 6) BigInteger.TEN.pow(decimals - 6) else BigInteger.ONE

    private class LotState(
        val acquiredEventId: Long,
        val acquiredAtMillis: Long,
        val seq: Int,
        // AUD-081: the lot's ORIGINAL size, kept beside the
        // shrinking remainder — the EngineLot mapping used to
        // pass remainingRaw for both fields, so a partially
        // consumed lot reported its remainder as its
        // acquisition size.
        val amountRaw: BigInteger,
        var remainingRaw: BigInteger,
        val unitCostUsd: BigDecimal?,
        val priceTier: PriceTier,
    )

    private fun units(raw: BigInteger, decimals: Int): BigDecimal =
        BigDecimal(raw).scaleByPowerOfTen(-decimals)

    fun rebuildPool(
        events: List<ResolvedEvent>,
        carriedIn: Map<String, List<CarriedLot>>,
        balanceRaw: BigInteger,
        decimals: Int,
        currentPriceUsd: BigDecimal?,
        historyReadBackToMillis: Long?,
        account: String,
        assetKey: String,
    ): PoolOutput {
        val sorted = events.sortedWith(
            compareBy<ResolvedEvent> { it.event.timestampMillis }.thenBy { it.event.legIndex }
        )
        val lots = mutableListOf<LotState>()
        var seq = 0
        val matches = mutableListOf<EngineMatch>()
        val carriedOut = mutableMapOf<String, MutableList<CarriedLot>>()
        var anyEstimatedConsumed = false
        var anyMainGainUncomputable = false
        var anyMainMatch = false
        var mainGainSum: BigDecimal? = null

        fun insertLot(lot: LotState) {
            // FIFO queue order: acquisition time, then arrival sequence.
            val idx = lots.indexOfFirst {
                it.acquiredAtMillis > lot.acquiredAtMillis ||
                    (it.acquiredAtMillis == lot.acquiredAtMillis && it.seq > lot.seq)
            }
            if (idx < 0) lots.add(lot) else lots.add(idx, lot)
        }

        fun addLot(
            eventId: Long,
            acquiredAtMillis: Long,
            amountRaw: BigInteger,
            unitCostUsd: BigDecimal?,
            tier: PriceTier,
        ) {
            if (amountRaw.signum() <= 0) return
            insertLot(LotState(eventId, acquiredAtMillis, seq++, amountRaw, amountRaw, unitCostUsd, tier))
        }

        /** Consume [amount] FIFO. [record] receives each slice. Returns the
         *  shortfall that no lot could cover. */
        fun consume(amount: BigInteger, record: (LotState, BigInteger) -> Unit): BigInteger {
            var need = amount
            val iterator = lots.listIterator()
            while (need.signum() > 0 && iterator.hasNext()) {
                val lot = iterator.next()
                if (lot.remainingRaw.signum() == 0) continue
                val take = minOf(lot.remainingRaw, need)
                lot.remainingRaw -= take
                need -= take
                record(lot, take)
            }
            return need
        }

        for (resolved in sorted) {
            val e = resolved.event
            when (e.kind) {
                EventKind.ACQUIRE -> addLot(
                    e.id, e.timestampMillis, e.amountRaw, e.unitPriceUsd, e.priceTier,
                )

                EventKind.REWARD -> addLot(
                    e.id, e.timestampMillis, e.amountRaw, e.unitPriceUsd, e.priceTier,
                )

                EventKind.OWN_TRANSFER_IN -> {
                    val slices = carriedIn[AccountingEvents.carriedKey(e.txHash, e.assetKey)]
                    var accounted = BigInteger.ZERO
                    if (slices != null) {
                        for (slice in slices) {
                            if (accounted >= e.amountRaw) break
                            val take = minOf(slice.amountRaw, e.amountRaw - accounted)
                            addLot(e.id, slice.acquiredAtMillis, take, slice.unitCostUsd, slice.priceTier)
                            accounted += take
                        }
                    }
                    if (accounted < e.amountRaw) {
                        // The sending side's lots are not in our corpus (its
                        // backfill has not run, or predates the corpus): the
                        // quantity is real, its basis is not known (§5.2's
                        // honest fallback — never a fabricated cost).
                        addLot(e.id, e.timestampMillis, e.amountRaw - accounted, null, PriceTier.UNKNOWN)
                    }
                }

                EventKind.OWN_TRANSFER_OUT -> {
                    val key = AccountingEvents.carriedKey(e.txHash, e.assetKey)
                    val out = carriedOut.getOrPut(key) { mutableListOf() }
                    val shortfall = consume(e.amountRaw) { lot, take ->
                        out.add(CarriedLot(take, lot.unitCostUsd, lot.priceTier, lot.acquiredAtMillis))
                    }
                    if (shortfall.signum() > 0) {
                        out.add(CarriedLot(shortfall, null, PriceTier.UNKNOWN, e.timestampMillis))
                    }
                }

                EventKind.FEE_ONLY -> {
                    // A micro-disposal of the fee asset at the fee's own
                    // value (§2.6): reconciles the pool's quantity; its gain
                    // is flagged fee and never enters a headline.
                    val feeUsd = e.feeUsd
                    var costKnown = true
                    val slices = mutableListOf<Pair<LotState, BigInteger>>()
                    val shortfall = consume(e.amountRaw) { lot, take -> slices.add(lot to take) }
                    for ((lot, _) in slices) {
                        if (lot.unitCostUsd == null) costKnown = false
                    }
                    val gainKnown = feeUsd != null && costKnown && shortfall.signum() == 0
                    for ((lot, take) in slices) {
                        val sliceGain = if (gainKnown && feeUsd != null) {
                            val share = feeUsd.multiply(BigDecimal(take))
                                .divide(BigDecimal(e.amountRaw), 18, RoundingMode.HALF_UP)
                            share - units(take, decimals) * (lot.unitCostUsd ?: BigDecimal.ZERO)
                        } else null
                        matches.add(EngineMatch(e.id, lot.acquiredEventId, take, sliceGain, fee = true, unrecorded = false))
                    }
                    if (shortfall.signum() > 0) {
                        matches.add(EngineMatch(e.id, -1L, shortfall, null, fee = true, unrecorded = false))
                    }
                }

                EventKind.DISPOSE -> {
                    anyMainMatch = true
                    val feeInSameAsset = e.feeAssetKey != null && e.feeAssetKey == e.assetKey
                    val feeQty = if (feeInSameAsset) (e.feeAmountRaw ?: BigInteger.ZERO) else BigInteger.ZERO
                    val totalConsume = e.amountRaw + feeQty

                    var proceeds: BigDecimal? = e.unitPriceUsd?.let { units(e.amountRaw, decimals) * it }
                    if (proceeds != null && !resolved.feeAllocatedToPair && e.feeAssetKey != null && !feeInSameAsset) {
                        val feeUsd = e.feeUsd
                        proceeds = if (feeUsd != null) proceeds - feeUsd else null
                    }
                    if (e.unitPriceUsd == null) proceeds = null

                    val slices = mutableListOf<Pair<LotState, BigInteger>>()
                    val shortfall = consume(totalConsume) { lot, take -> slices.add(lot to take) }
                    var costSum = BigDecimal.ZERO
                    var costKnown = true
                    for ((lot, take) in slices) {
                        if (lot.priceTier == PriceTier.ESTIMATED) anyEstimatedConsumed = true
                        val cost = lot.unitCostUsd
                        if (cost == null) costKnown = false
                        else costSum += units(take, decimals) * cost
                    }
                    val totalGain: BigDecimal? =
                        if (proceeds != null && costKnown && shortfall.signum() == 0) proceeds - costSum else null
                    if (totalGain == null) anyMainGainUncomputable = true
                    else mainGainSum = (mainGainSum ?: BigDecimal.ZERO) + totalGain

                    // Per-slice gains: proceeds allocated pro-rata over the
                    // consumed quantity (the fee extension shares the
                    // disposal's proceeds pool; it earns none of its own).
                    for ((lot, take) in slices) {
                        val sliceGain = if (totalGain != null && proceeds != null) {
                            val share = proceeds.multiply(BigDecimal(take))
                                .divide(BigDecimal(totalConsume), 18, RoundingMode.HALF_UP)
                            share - units(take, decimals) * (lot.unitCostUsd ?: BigDecimal.ZERO)
                        } else null
                        matches.add(
                            EngineMatch(e.id, lot.acquiredEventId, take, sliceGain, fee = false, unrecorded = false)
                        )
                    }
                    if (shortfall.signum() > 0) {
                        matches.add(EngineMatch(e.id, -1L, shortfall, null, fee = false, unrecorded = false))
                    }
                }
            }
        }

        // ---- Reconciliation: the coverage arbiter (design §5.1). ----
        var remainingTotal = lots.fold(BigInteger.ZERO) { acc, lot -> acc + lot.remainingRaw }
        var unrecordedDisposals = 0
        var unexplained = BigInteger.ZERO
        val dust = dustRaw(decimals)
        if (remainingTotal > balanceRaw) {
            val excess = remainingTotal - balanceRaw
            if (excess > dust) {
                // Lots the balance says are gone, with no recorded disposal:
                // consume them FIFO as unrecorded disposals at unknown
                // proceeds (§5.1 excess case) — realised coverage demotes.
                // AUD-081: the count is the number of unrecorded
                // matches actually added — it used to be the
                // constant 1 however many lots the excess spanned.
                unrecordedDisposals = 0
                consume(excess) { lot, take ->
                    matches.add(EngineMatch(-2L, lot.acquiredEventId, take, null, fee = false, unrecorded = true))
                    unrecordedDisposals++
                }
                remainingTotal = balanceRaw
            } else {
                consume(excess) { _, _ -> }
                remainingTotal = balanceRaw
            }
        } else if (remainingTotal < balanceRaw) {
            val shortfallQty = balanceRaw - remainingTotal
            unexplained = if (shortfallQty <= dust) BigInteger.ZERO else shortfallQty
        }

        val liveLots = lots.filter { it.remainingRaw.signum() > 0 }
        var knownQty = BigInteger.ZERO
        var unknownQty = BigInteger.ZERO
        var unrealised: BigDecimal? = if (currentPriceUsd != null) BigDecimal.ZERO else null
        var anyEstimatedHeld = false
        for (lot in liveLots) {
            val cost = lot.unitCostUsd
            if (cost == null) {
                unknownQty += lot.remainingRaw
            } else {
                knownQty += lot.remainingRaw
                if (lot.priceTier == PriceTier.ESTIMATED) anyEstimatedHeld = true
                if (unrealised != null && currentPriceUsd != null) {
                    unrealised += units(lot.remainingRaw, decimals) * (currentPriceUsd - cost)
                }
            }
        }
        if (knownQty.signum() == 0) unrealised = if (currentPriceUsd != null) BigDecimal.ZERO else null

        val unrealisedCoverage = when {
            knownQty.signum() == 0 -> CoverageState.NONE
            unknownQty.signum() > 0 || unexplained.signum() > 0 -> CoverageState.PARTIAL
            anyEstimatedHeld -> CoverageState.FULL_ESTIMATED
            else -> CoverageState.FULL
        }
        val realisedCoverage = when {
            unrecordedDisposals > 0 -> CoverageState.PARTIAL
            !anyMainMatch -> CoverageState.FULL
            anyMainGainUncomputable -> CoverageState.PARTIAL
            anyEstimatedConsumed -> CoverageState.FULL_ESTIMATED
            else -> CoverageState.FULL
        }

        return PoolOutput(
            lots = liveLots.map {
                EngineLot(it.acquiredEventId, it.acquiredAtMillis, it.amountRaw, it.remainingRaw, it.unitCostUsd, it.priceTier)
            },
            matches = matches,
            carriedOut = carriedOut,
            report = PoolReport(
                account = account,
                assetKey = assetKey,
                balanceRaw = balanceRaw,
                knownQtyRaw = knownQty,
                unknownQtyRaw = unknownQty,
                unexplainedRaw = unexplained,
                unrealisedGainUsd = unrealised,
                currentPriceUsd = currentPriceUsd,
                unrealisedCoverage = unrealisedCoverage,
                realisedCoverage = realisedCoverage,
                realisedGainUsd = mainGainSum,
                unrecordedDisposals = unrecordedDisposals,
                historyReadBackToMillis = historyReadBackToMillis,
            ),
        )
    }
}
