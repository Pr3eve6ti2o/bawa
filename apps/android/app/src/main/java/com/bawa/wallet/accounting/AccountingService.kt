package com.bawa.wallet.accounting

import android.content.SharedPreferences
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.data.CostLotEntity
import com.bawa.wallet.data.CostMatchEntity
import com.bawa.wallet.data.accountingEventKey
import com.bawa.wallet.data.toDomain
import com.bawa.wallet.data.toDomainOrNull
import com.bawa.wallet.data.toEntity
import com.bawa.wallet.history.HistoryService
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.tokens.TokenRegistry
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * The accounting orchestrator (design §7): owns the journal writes, the
 * one-time backfill crawl + conversion, the ESTIMATED pricing pass, and the
 * per-chain rebuild that turns events into lots, matches and coverage.
 *
 * Rebuilds run per chain across ALL of the wallet's accounts at once,
 * because own-account transfers couple accounts' pools (§5.2): a transfer's
 * lots leave one account's pool and arrive in another's with their basis
 * intact. Carried slices propagate to a fixpoint (bounded passes), so a
 * chain of own-transfers A->B->C settles without any persisted lot ever
 * being mutated — every rebuild derives everything from the event journal.
 */
class AccountingService(
    private val db: AppDatabase,
    private val historyService: HistoryService,
    private val marketService: MarketService,
    private val prefs: SharedPreferences,
) {
    private val dao get() = db.accountingDao()

    /** (chainId|contract) -> day-start epoch seconds -> USD close.
     *  JOB5-WAVE3C (F-05): a ConcurrentHashMap, per the AUD-036
     *  precedent in RpcClient — this service is an app singleton
     *  called from coroutines, and the previous plain HashMap
     *  raced under concurrent loadPool calls. Only non-empty
     *  (successful) results are ever stored here; see
     *  [dailyCloses]. */
    private val dailyCloseCache =
        java.util.concurrent.ConcurrentHashMap<String, Map<Long, BigDecimal>>()

    companion object {
        /** Design §7.5: the per-account-per-chain event cap. */
        const val MAX_EVENTS_PER_ACCOUNT_CHAIN: Int = 5000
        private const val CRAWL_PREF_PREFIX = "acct_crawl_v1_"
        private const val GENESIS = "genesis"
        /** DL-082: the crawl finished but its reach is unknown. */
        private const val UNKNOWN = "unknown"
    }

    // ------------------------------------------------------------------
    // Journal
    // ------------------------------------------------------------------

    /** Record in-app execution events (design §7.2). Never throws into the
     *  caller's execution path — callers still wrap in runCatching. */
    suspend fun recordJournal(events: List<AccountingEvent>) {
        for (event in events) upsertEvent(event)
    }

    /**
     * The storage upsert discipline (design §4.3/§7.1):
     *  - an absent event is inserted;
     *  - a JOURNAL event supersedes a backfill event for the same natural
     *    key (the journal is authoritative for its own executions), keeping
     *    any fee the backfill already filled;
     *  - a stored JOURNAL event is never downgraded — a later backfill event
     *    for the same key may only fill its still-null fee fields;
     *  - between two non-journal events, a strictly better price tier wins
     *    (the UNKNOWN -> ESTIMATED data event of §4.3).
     */
    private suspend fun upsertEvent(new: AccountingEvent) {
        val existingEntity = dao.event(
            new.accountKey, new.chainId, new.txHashKey, new.legIndex, new.kind.name,
        )
        if (existingEntity == null) {
            dao.insertEvent(new.toEntity())
            return
        }
        // DL-112: an existing row that no longer decodes is
        // replaced by the fresh event, not fatal to the upsert.
        val existing = existingEntity.toDomainOrNull(0L)
        if (existing == null) {
            dao.replaceEvent(new.toEntity())
            return
        }
        if (existing.provenance != Provenance.JOURNAL && new.provenance == Provenance.JOURNAL) {
            val merged = if (new.feeAmountRaw == null && existing.feeAmountRaw != null) {
                new.copy(
                    feeAssetKey = existing.feeAssetKey,
                    feeAmountRaw = existing.feeAmountRaw,
                    feeUsd = existing.feeUsd,
                )
            } else new
            dao.replaceEvent(merged.toEntity())
            return
        }
        if (existing.provenance != Provenance.JOURNAL &&
            AccountingEvents.tierRank(new.priceTier) > AccountingEvents.tierRank(existing.priceTier) &&
            new.unitPriceUsd != null
        ) {
            dao.upgradeEventPrice(
                new.accountKey, new.chainId, new.txHashKey, new.legIndex, new.kind.name,
                new.unitPriceUsd.toPlainString(),
            )
        }
        if (existing.feeAmountRaw == null && new.feeAmountRaw != null) {
            dao.fillEventFee(
                new.accountKey, new.chainId, new.txHashKey, new.legIndex, new.kind.name,
                new.feeAssetKey ?: new.assetKey, new.feeAmountRaw.toString(),
                new.feeUsd?.toPlainString(),
            )
        }
    }

    // ------------------------------------------------------------------
    // Load (the token page's entry point)
    // ------------------------------------------------------------------

    /**
     * Full pipeline for one pool: refresh history, run the one-time crawl
     * (Q6), convert + price + store backfill events, rebuild every pool on
     * the chain, and return the requested pool's report. Chains without a
     * verified history source (the four non-Blockscout built-ins, custom
     * networks) return the NO_SOURCE report — no crawl is attempted (§7.3).
     */
    suspend fun loadPool(
        account: String,
        chain: Chain,
        assetKey: String,
        balanceRaw: BigInteger,
        decimals: Int,
        ownAddresses: Set<String>,
        currentPriceUsd: BigDecimal?,
    ): PoolReport {
        val acct = account.lowercase()
        if (Chain.BUILT_INS.none { it.chainId == chain.chainId } || chain.blockscoutBase.isBlank()) {
            return PoolReport(
                account = acct, assetKey = assetKey, balanceRaw = balanceRaw,
                knownQtyRaw = BigInteger.ZERO, unknownQtyRaw = BigInteger.ZERO,
                unexplainedRaw = BigInteger.ZERO, unrealisedGainUsd = null,
                currentPriceUsd = currentPriceUsd,
                unrealisedCoverage = CoverageState.NO_SOURCE,
                realisedCoverage = CoverageState.NO_SOURCE,
                realisedGainUsd = null, unrecordedDisposals = 0,
                historyReadBackToMillis = null,
            )
        }
        // JOB5-WAVE4A: cancellation propagates out of the
        // suspend wrappers in this class (house pattern) — a
        // cancelled loadPool must not keep crawling/pricing.
        runCatching { historyService.refresh(chain, acct) }
            .onFailure { if (it is CancellationException) throw it }
        val readBack = backfill(acct, chain, ownAddresses)
        val reports = rebuildChain(
            chain = chain,
            ownAddresses = ownAddresses,
            balanceOverrides = mapOf((acct to assetKey) to balanceRaw),
            decimalsOverrides = mapOf(assetKey to decimals),
            priceOverrides = mapOf(assetKey to currentPriceUsd),
            historyReadBackToMillis = readBack,
        )
        return reports[acct to assetKey] ?: PoolReport(
            account = acct, assetKey = assetKey, balanceRaw = balanceRaw,
            // DEEP-FIX (DL-084): the fallback balance is
            // UNEXPLAINED (no event explains it) — it is not
            // also "held in UNKNOWN-basis lots": there are no
            // lots at all on this path, and FifoEngine never
            // counts one quantity in both fields.
            knownQtyRaw = BigInteger.ZERO, unknownQtyRaw = BigInteger.ZERO,
            unexplainedRaw = balanceRaw, unrealisedGainUsd = null,
            currentPriceUsd = currentPriceUsd,
            unrealisedCoverage = CoverageState.NONE,
            // AUD-080: this fallback asserts the WHOLE balance
            // is unexplained (knownQty 0, unrealised NONE) —
            // claiming realised coverage FULL in the same
            // report contradicted it and could render a
            // "fully covered" realised line over a pool the
            // engine never saw. The fallback's realised side
            // is NONE like its unrealised side.
            realisedCoverage = CoverageState.NONE,
            realisedGainUsd = null, unrecordedDisposals = 0,
            historyReadBackToMillis = readBack,
        )
    }

    // ------------------------------------------------------------------
    // Backfill (design §7.3)
    // ------------------------------------------------------------------

    /**
     * Runs the one-time crawl if it has not run for (account, chain),
     * converts the held corpus to events, prices what it can at the
     * ESTIMATED tier, and upserts. Returns how far back the corpus reaches
     * (null = walked to the start of the address's history).
     */
    private suspend fun backfill(account: String, chain: Chain, ownAddresses: Set<String>): Long? {
        val prefKey = "$CRAWL_PREF_PREFIX${account}_${chain.chainId}"
        if (prefs.getString(prefKey, null) == null) {
            val outcome = runCatching { historyService.crawl(chain, account) }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (outcome != null) {
                // DEEP-FIX (DL-082): a crawl that reached
                // neither genesis nor any dated row stores the
                // UNKNOWN marker — never "0", which read back
                // as the fabricated claim "history was read
                // back to 1970".
                val marker = if (outcome.completedToGenesis) GENESIS
                    else outcome.oldestTimestampMillis?.toString() ?: UNKNOWN
                prefs.edit().putString(prefKey, marker).apply()
            }
        }
        val rows = db.historyDao().allForAccount(chain.chainId, account)
        // Failed-broadcast correction (§7.2): a transaction the chain proves
        // reverted never moved value — remove any journal legs recorded at
        // broadcast time before converting; the adapter re-adds its fee as
        // a FEE_ONLY event below.
        // JOB5-WAVE1A (F-01): the correction gates on the house
        // taxonomy's mined-and-failed predicate — a PENDING row
        // (status "pending") has not reverted, it has not mined
        // yet, and deleting its journal legs destroyed their
        // EXACT cost basis permanently; a blank or differently
        // cased "ok" is a success, not a failure.
        val failedHashes = rows.filter {
            it.kind == "TX" &&
                com.bawa.wallet.history.RevertedFeePolicy.isMinedAndFailed(it.status)
        }
            .map { it.hash.lowercase() }.distinct()
        for (hash in failedHashes) {
            dao.deleteEventsForTx(account, chain.chainId, hash)
        }
        var events = BackfillAdapter.eventsForAccount(rows, account, chain.chainId, ownAddresses)
        var droppedOldest = false
        if (events.size > MAX_EVENTS_PER_ACCOUNT_CHAIN) {
            // §7.5: keep the newest events; the truncation is visible in the
            // coverage read-back, never silent.
            events = events.sortedWith(
                compareBy<AccountingEvent> { it.timestampMillis }.thenBy { it.legIndex }
            ).takeLast(MAX_EVENTS_PER_ACCOUNT_CHAIN)
            droppedOldest = true
        }
        val priced = priceEvents(chain, events)
        for (event in priced) upsertEvent(event)
        upgradeStoredUnknownPrices(chain, account)

        val marker = prefs.getString(prefKey, null)
        return when {
            droppedOldest -> events.minOfOrNull { it.timestampMillis }
            marker == GENESIS -> null
            // DL-082: the UNKNOWN marker — and any legacy "0"
            // written by the old fabrication (a genuine oldest
            // timestamp of 0 is impossible) — reports the
            // oldest event the held corpus actually contains,
            // which is a true statement about reach.
            marker == UNKNOWN || marker == "0" ->
                events.minOfOrNull { it.timestampMillis }
            marker != null -> marker.toLongOrNull()
            else -> events.minOfOrNull { it.timestampMillis }
        }
    }

    private fun dayKey(timestampMillis: Long): Long = (timestampMillis / 86_400_000L) * 86_400L

    /**
     * JOB5-WAVE3C (F-05): only a successful fetch is cached.
     * [MarketService.fetchDailyCloses] swallows its own failures
     * (network error, rate limit, unparseable reply) into an
     * empty map, so at this layer an empty result IS the failure
     * signal — and the pre-fix code cached it unconditionally,
     * poisoning the asset's ESTIMATED pricing for the whole
     * process lifetime (every later pricing pass read the cached
     * empty map and left events UNKNOWN until restart). Empty
     * results are now returned for this call only and never
     * stored, so the next loadPool pass retries the fetch.
     * Non-empty successes keep the existing process-lifetime
     * caching. No TTL: dailyCloses is reached only from
     * user-driven loadPool/backfill passes, never a hot loop, so
     * a retry costs at most one fetch per pass — the bounded
     * retry the RpcClient cooldown provides for its hot path is
     * unnecessary here. `internal` as the concurrency test seam.
     */
    internal suspend fun dailyCloses(chain: Chain, contract: String?): Map<Long, BigDecimal> {
        val cacheKey = "${chain.chainId}|${contract?.lowercase() ?: "native"}"
        dailyCloseCache[cacheKey]?.let { return it }
        val closes = runCatching { marketService.fetchDailyCloses(chain, contract) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyMap())
        if (closes.isNotEmpty()) {
            dailyCloseCache[cacheKey] = closes
        }
        return closes
    }

    /** The two legs of an inferred pair (design §2.5). */
    private data class InferredPair(val dispose: AccountingEvent, val acquire: AccountingEvent)

    /**
     * DEEP-FIX (DL-074): the ONE inferred-pair predicate. A tx
     * is an inferred pair when its legs contain exactly one
     * INFERRED DISPOSE and exactly one INFERRED ACQUIRE. This
     * used to be encoded three times (a count-based check
     * here, a pre-filtered group count in priceEvents, and a
     * singleOrNull pair in resolvePoolEvents) — equivalent on
     * today's shapes, but three places for a pairing-rule
     * change to diverge. All three now read this.
     */
    private fun inferredPair(legs: List<AccountingEvent>): InferredPair? {
        val dispose = legs.singleOrNull {
            it.kind == EventKind.DISPOSE && it.provenance == Provenance.INFERRED
        }
        val acquire = legs.singleOrNull {
            it.kind == EventKind.ACQUIRE && it.provenance == Provenance.INFERRED
        }
        return if (dispose != null && acquire != null && dispose.id != acquire.id) {
            InferredPair(dispose, acquire)
        } else {
            null
        }
    }

    /** True when [event] is the acquisition leg of an inferred pair — its
     *  price comes from the pairing identity, never from a candle. */
    private fun isInferredPairAcquire(events: List<AccountingEvent>, event: AccountingEvent): Boolean =
        inferredPair(events.filter { it.txHashKey == event.txHashKey })
            ?.acquire?.id == event.id

    /**
     * Attach ESTIMATED prices (daily closes, §4.2) to unpriced value legs and
     * compute fee USD values from the native asset's candle. Events that get
     * no candle stay UNKNOWN — the tier is the honesty, per §4.2.
     */
    private suspend fun priceEvents(chain: Chain, events: List<AccountingEvent>): List<AccountingEvent> {
        if (events.isEmpty()) return events
        val closesByAsset = mutableMapOf<String, Map<Long, BigDecimal>>()
        suspend fun closesFor(assetKey: String): Map<Long, BigDecimal> =
            closesByAsset.getOrPut(assetKey) {
                dailyCloses(chain, AssetKeys.contractOf(assetKey))
            }
        // Pair-acquire legs are priced by the pairing identity, never by
        // candle — resolve their identities once (the corpus can hold
        // 5,000 events; a per-event rescan would be quadratic).
        val pairAcquireKeys = events
            .groupBy { it.txHashKey }
            .values
            .mapNotNull { legs -> inferredPair(legs)?.acquire }
            .map { accountingEventKey(it) }
            .toSet()
        return events.map { event ->
            var out = event
            if (out.unitPriceUsd == null &&
                (out.kind == EventKind.DISPOSE || out.kind == EventKind.ACQUIRE) &&
                accountingEventKey(out) !in pairAcquireKeys
            ) {
                val close = closesFor(out.assetKey)[dayKey(out.timestampMillis)]
                if (close != null) {
                    out = out.copy(unitPriceUsd = close, priceTier = PriceTier.ESTIMATED)
                }
            }
            val feeAssetKey = out.feeAssetKey
            val feeAmountRaw = out.feeAmountRaw
            if (feeAmountRaw != null && out.feeUsd == null && feeAssetKey != null) {
                val close = closesFor(feeAssetKey)[dayKey(out.timestampMillis)]
                if (close != null) {
                    val feeDecimals = decimalsFor(chain, out.account, feeAssetKey)
                    val feeUnits = BigDecimal(feeAmountRaw).scaleByPowerOfTen(-feeDecimals)
                    out = out.copy(feeUsd = feeUnits * close)
                }
            }
            out
        }
    }

    /** Re-price stored UNKNOWN events whose candle has since landed (§4.3's
     *  sanctioned UNKNOWN -> ESTIMATED upgrade, as a data event). */
    private suspend fun upgradeStoredUnknownPrices(chain: Chain, account: String) {
        // DL-112: corrupt rows are skipped, never fatal.
        val stored = dao.eventsForAccountChain(account, chain.chainId)
            .mapNotNull { it.toDomainOrNull(0L) }
        val unknowns = stored.filter {
            it.priceTier == PriceTier.UNKNOWN && it.unitPriceUsd == null &&
                (it.kind == EventKind.ACQUIRE || it.kind == EventKind.DISPOSE) &&
                !isInferredPairAcquire(stored, it)
        }
        for (event in unknowns) {
            val close = dailyCloses(chain, AssetKeys.contractOf(event.assetKey))[dayKey(event.timestampMillis)]
            if (close != null) {
                dao.upgradeEventPrice(
                    event.accountKey, event.chainId, event.txHashKey, event.legIndex,
                    event.kind.name, close.toPlainString(),
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Rebuild
    // ------------------------------------------------------------------

    private suspend fun decimalsFor(chain: Chain, account: String, assetKey: String): Int {
        val contract = AssetKeys.contractOf(assetKey) ?: return chain.nativeDecimals
        val balanceRow = db.balanceDao().forAccount(account)
            .firstOrNull { it.chainId == chain.chainId && it.tokenContract.equals(contract, ignoreCase = true) }
        if (balanceRow != null) return balanceRow.decimals
        TokenRegistry.find(chain.chainId, contract)?.let { return it.decimals }
        return db.customTokenDao().all()
            .firstOrNull { it.chainId == chain.chainId && it.contract.equals(contract, ignoreCase = true) }
            ?.decimals ?: 18
    }

    /**
     * Rebuild every pool on [chain] for every wallet account that has
     * events there, persisting the derived lots/matches, and return the
     * per-pool reports keyed by (account, assetKey).
     */
    private suspend fun rebuildChain(
        chain: Chain,
        ownAddresses: Set<String>,
        balanceOverrides: Map<Pair<String, String>, BigInteger>,
        decimalsOverrides: Map<String, Int>,
        priceOverrides: Map<String, BigDecimal?>,
        historyReadBackToMillis: Long?,
    ): Map<Pair<String, String>, PoolReport> {
        val accounts = ownAddresses.map { it.lowercase() }.distinct()
        // Load every account's events on this chain.
        val eventsByAccount = mutableMapOf<String, List<AccountingEvent>>()
        for (account in accounts) {
            val stored = dao.eventsForAccountChain(account, chain.chainId)
            if (stored.isNotEmpty()) {
                // DL-112: ids are rebuild-local and assigned
                // over the surviving rows.
                eventsByAccount[account] = stored.mapIndexedNotNull { idx, e ->
                    e.toDomainOrNull(idx + 1L)
                }
            }
        }
        if (eventsByAccount.isEmpty()) return emptyMap()

        // Balances + decimals per (account, assetKey) from the balances
        // table — the same source the portfolio displays (§5.1).
        val balances = mutableMapOf<Pair<String, String>, BigInteger>()
        val decimals = mutableMapOf<String, Int>()
        for (account in accounts) {
            for (row in db.balanceDao().forAccount(account)) {
                if (row.chainId != chain.chainId) continue
                val key = AssetKeys.evm(chain.chainId, row.tokenContract.takeIf { it.isNotBlank() })
                balances[account to key] = runCatching { BigInteger(row.balanceRaw) }.getOrDefault(BigInteger.ZERO)
                decimals[key] = row.decimals
            }
        }
        balances.putAll(balanceOverrides)
        decimals.putAll(decimalsOverrides)
        // Decimals for every asset any event touches (pairing crosses pools,
        // so the rebuild needs all of them up front).
        val allAssetKeys = eventsByAccount.values.flatMap { events -> events.map { it.assetKey } }.toSet()
        for (assetKey in allAssetKeys) {
            if (assetKey !in decimals) {
                decimals[assetKey] = decimalsFor(chain, accounts.first(), assetKey)
            }
        }

        var carried = emptyMap<String, List<CarriedLot>>()
        var outputs = emptyMap<Pair<String, String>, PoolOutput>()
        val maxPasses = accounts.size + 2
        var pass = 0
        // DL-083: convergence is a fact about the run, stamped
        // onto every report below — an exhausted budget no
        // longer looks identical to a reached fixpoint.
        var converged = false
        while (pass < maxPasses) {
            pass++
            val newCarried = mutableMapOf<String, List<CarriedLot>>()
            val newOutputs = mutableMapOf<Pair<String, String>, PoolOutput>()
            for ((account, events) in eventsByAccount) {
                val pools = events.groupBy { it.assetKey }
                for ((assetKey, poolEvents) in pools) {
                    val dec = decimals.getValue(assetKey)
                    val resolved = resolvePoolEvents(poolEvents, events, decimals)
                    val output = FifoEngine.rebuildPool(
                        events = resolved,
                        carriedIn = carried,
                        balanceRaw = balances[account to assetKey] ?: BigInteger.ZERO,
                        decimals = dec,
                        currentPriceUsd = priceOverrides[assetKey],
                        historyReadBackToMillis = historyReadBackToMillis,
                        account = account,
                        assetKey = assetKey,
                    )
                    newOutputs[account to assetKey] = output
                    for ((key, slices) in output.carriedOut) {
                        newCarried[key] = slices
                    }
                }
            }
            outputs = newOutputs
            if (newCarried == carried) {
                converged = true
                break
            }
            carried = newCarried
        }

        // Persist the derived tables for every rebuilt pool.
        for ((key, output) in outputs) {
            val (account, assetKey) = key
            dao.deleteLotsForPool(account, assetKey)
            dao.deleteMatchesForPool(account, assetKey)
            val eventsById = eventsByAccount[account].orEmpty().associateBy { it.id }
            dao.insertLots(output.lots.map { lot ->
                CostLotEntity(
                    account = account, assetKey = assetKey,
                    acquiredEventKey = eventsById[lot.acquiredEventId]
                        ?.let { accountingEventKey(it) } ?: "synthetic:${lot.acquiredEventId}",
                    acquiredAtMillis = lot.acquiredAtMillis,
                    amountRaw = lot.remainingRaw.toString(),
                    unitCostUsd = lot.unitCostUsd?.toPlainString(),
                    priceTier = lot.priceTier.name,
                )
            })
            dao.insertMatches(output.matches.map { match ->
                CostMatchEntity(
                    account = account, assetKey = assetKey,
                    disposalEventKey = when {
                        match.unrecorded -> "synthetic:unrecorded"
                        // DL-080: rebuild ids are assigned
                        // idx + 1 (>= 1) above, so a negative
                        // (synthetic) disposal id can never be a
                        // key in eventsById — the old lookup here
                        // always missed and the fallback always
                        // won; it is now written directly.
                        match.disposalEventId < 0L ->
                            "synthetic:fee:${match.disposalEventId}"
                        else -> eventsById[match.disposalEventId]
                            ?.let { accountingEventKey(it) } ?: "synthetic:${match.disposalEventId}"
                    },
                    lotEventKey = eventsById[match.lotEventId]
                        ?.let { accountingEventKey(it) } ?: "synthetic:lot:${match.lotEventId}",
                    amountRaw = match.amountRaw.toString(),
                    realisedGainUsd = match.realisedGainUsd?.toPlainString(),
                )
            })
        }
        return outputs.mapValues {
            it.value.report.copy(propagationConverged = converged)
        }
    }

    /**
     * The service-level resolution passes for one pool (design §2.5/§2.6):
     *  1. inferred-pair pricing — a same-tx INFERRED disposal/acquisition
     *     pair shares the disposal's figure (plus the swap's fee, allocated
     *     to the acquisition's cost), and the disposal is marked
     *     fee-allocated so the engine does not also reduce its proceeds;
     *  2. standalone acquisition fee folding — an acquisition carrying a fee
     *     (claim-style) folds the fee's USD value into its lot cost;
     *  3. fee micro-disposals — every fee paid in THIS pool's asset by an
     *     event of another pool (or a non-disposal event of this pool)
     *     becomes a synthetic FEE_ONLY event here, so the pool's quantity
     *     reconciles.
     * [poolEvents] are this pool's events; [chainEvents] are all of the
     * account's events on the chain (pairing and micros cross pools).
     */
    private fun resolvePoolEvents(
        poolEvents: List<AccountingEvent>,
        chainEvents: List<AccountingEvent>,
        decimalsByAsset: Map<String, Int>,
    ): List<ResolvedEvent> {
        val poolAsset = poolEvents.firstOrNull()?.assetKey ?: return emptyList()
        val decimals = decimalsByAsset.getValue(poolAsset)
        val resolved = mutableListOf<ResolvedEvent>()
        val byTx = chainEvents.groupBy { it.txHashKey }

        for (event in poolEvents) {
            var e = event
            var feeAllocated = false
            val txLegs = byTx[event.txHashKey].orEmpty()
            val pair = inferredPair(txLegs)
            val pairDispose = pair?.dispose
            val pairAcquire = pair?.acquire
            if (pairDispose != null && pairAcquire != null) {
                val pairDisposePrice = pairDispose.unitPriceUsd
                if (event.id == pairAcquire.id && pairDisposePrice != null) {
                    val disposeDecimals = decimalsByAsset.getValue(pairDispose.assetKey)
                    val disposeUnits = BigDecimal(pairDispose.amountRaw).scaleByPowerOfTen(-disposeDecimals)
                    val pairFigure = disposeUnits * pairDisposePrice
                    val totalCost = pairFigure + (pairDispose.feeUsd ?: BigDecimal.ZERO)
                    val acquireUnits = BigDecimal(event.amountRaw).scaleByPowerOfTen(-decimals)
                    if (acquireUnits.signum() > 0) {
                        e = event.copy(
                            unitPriceUsd = totalCost.divide(acquireUnits, 18, RoundingMode.HALF_UP),
                            priceTier = pairDispose.priceTier,
                        )
                    }
                }
                if (event.id == pairDispose.id) feeAllocated = true
            }
            // Standalone acquisition with its own fee: fold into basis (§2.6).
            val acquirePrice = e.unitPriceUsd
            val acquireFeeUsd = e.feeUsd
            if (e.kind == EventKind.ACQUIRE && acquireFeeUsd != null && acquirePrice != null &&
                !(pairDispose != null && pairAcquire != null && event.id == pairAcquire.id)
            ) {
                val qtyUnits = BigDecimal(e.amountRaw).scaleByPowerOfTen(-decimals)
                if (qtyUnits.signum() > 0) {
                    val totalCost = qtyUnits * acquirePrice + acquireFeeUsd
                    e = e.copy(unitPriceUsd = totalCost.divide(qtyUnits, 18, RoundingMode.HALF_UP))
                }
            }
            resolved.add(ResolvedEvent(e, feeAllocatedToPair = feeAllocated))
        }

        // Fee micro-disposals for fees paid in this pool's asset.
        for (source in chainEvents) {
            val sourceFeeAmountRaw = source.feeAmountRaw
            if (source.feeAssetKey != poolAsset || sourceFeeAmountRaw == null) continue
            if (source.kind == EventKind.FEE_ONLY) continue // it is its own micro
            if (source.kind == EventKind.DISPOSE && source.assetKey == poolAsset) continue // engine extension
            resolved.add(
                ResolvedEvent(
                    AccountingEvent(
                        id = source.id,
                        account = source.account,
                        family = source.family,
                        chainId = source.chainId,
                        txHash = source.txHash,
                        legIndex = 900 + source.legIndex,
                        timestampMillis = source.timestampMillis,
                        kind = EventKind.FEE_ONLY,
                        assetKey = poolAsset,
                        amountRaw = sourceFeeAmountRaw,
                        unitPriceUsd = null,
                        priceTier = PriceTier.UNKNOWN,
                        provenance = source.provenance,
                        feeAssetKey = source.feeAssetKey,
                        feeAmountRaw = source.feeAmountRaw,
                        feeUsd = source.feeUsd,
                    )
                )
            )
        }
        return resolved
    }
}
