package com.bawa.wallet.market

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.prices.ChangeCache
import com.bawa.wallet.tokens.TokenRepository
import com.bawa.wallet.prices.PriceService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/** Market stats for one token on one chain (DexScreener pair data). */
data class PairStats(
    /** Deepest pair overall — the source of the stats below. */
    val pairAddress: String,
    /**
     * Deepest pair where the token is the BASE token — the only pool
     * whose GeckoTerminal series is this token's price. Null when the
     * token trades only as a quote token (no chart then).
     */
    val chartPairAddress: String?,
    val dexId: String,
    val priceUsd: BigDecimal,
    val changeH24: BigDecimal?,
    val changeH6: BigDecimal?,
    val changeH1: BigDecimal?,
    val volumeH24: BigDecimal?,
    val liquidityUsd: BigDecimal?,
    val marketCap: BigDecimal?,
    val fdv: BigDecimal?,
    // G11: pool context from the stats pair itself — the pool
    // the liquidity/volume figures describe. Symbols are the
    // pair's own base/quote symbols (display only; sanitised at
    // render like all remote strings). Trades = buys + sells
    // over h24 from the pair's txns block; pairCreatedAt is the
    // pair's creation epoch millis. All null when the payload
    // doesn't carry them — the grid omits, never estimates.
    val pairBaseSymbol: String? = null,
    val pairQuoteSymbol: String? = null,
    val tradesH24: Int? = null,
    val pairCreatedAtMillis: Long? = null,
    // SIMP: the h24 txns split behind [tradesH24] — the
    // payload carries buys and sells separately and the sum
    // discarded the split. Each side stays null when its
    // own side is absent (the same rule that voids the
    // total), so the detail page can show the split only
    // when both halves are real.
    val buysH24: Int? = null,
    val sellsH24: Int? = null,
    // Noob hunt (15 Dec 2026): when stats come from a
    // same-asset reference chain (ETH on Abstract priced
    // from Ethereum WETH), the chart pool lives on THAT
    // chain; null = the asset's own chain.
    val chartChainId: Long? = null,
    // DEEPENING D2: which GT side prices this token in the
    // chart pool ("base"/"quote"), predicted at parse time so
    // the chart leg costs ONE GT call. GT's base is the
    // pool's token0 (lower address, measured live 16 Dec:
    // WETH/USDC GT base=USDC, PEPE/WETH GT base=PEPE); the
    // old shape fetched base, sanity-failed, fetched quote,
    // and the second call 429'd on GT's keyless limit into
    // the 4-point fallback. Hint only: the sanity gate and
    // side correction still run if it is wrong.
    val chartSideHint: String? = null,
    // Batch 1 (minor12h, audit A): the ranked chart-pool
    // CANDIDATE LIST — up to five pools, either side,
    // composite (Curve) pairAddresses rejected, deepest
    // price-consistent first. The chart leg walks this
    // list: a 404 / empty / sanity-discard on one pool
    // advances to the next instead of dead-ending the
    // chart. [chartPairAddress]/[chartSideHint] mirror the
    // first candidate for existing callers.
    val chartPools: List<ChartPoolCandidate> = emptyList(),
    // Batch 3 (minor12h item 5): professional detail the
    // payload already carried — 5m/1h/6h windows, pool
    // composition, pair link, labels, and the base token's
    // website/social links (base-side rule: info describes
    // the pair's BASE token only). All null/empty when the
    // source does not state them; rows omit, never invent.
    val changeM5: BigDecimal? = null,
    val volumeM5: BigDecimal? = null,
    val volumeH1: BigDecimal? = null,
    val volumeH6: BigDecimal? = null,
    val tradesM5: Int? = null,
    val buysM5: Int? = null,
    val sellsM5: Int? = null,
    val tradesH1: Int? = null,
    val buysH1: Int? = null,
    val sellsH1: Int? = null,
    val tradesH6: Int? = null,
    val buysH6: Int? = null,
    val sellsH6: Int? = null,
    /** Pool composition in token units (Dex liquidity.base/quote). */
    val liquidityBase: BigDecimal? = null,
    val liquidityQuote: BigDecimal? = null,
    /** DexScreener pair page (https only). */
    val pairUrl: String? = null,
    val pairLabels: List<String> = emptyList(),
    val links: List<TokenLink> = emptyList(),
    /** "dexscreener" | "geckoterminal" — section source chip. */
    val statsSource: String = "dexscreener",
)

/** One external token link (website/social), https only. */
data class TokenLink(val label: String, val url: String)

/**
 * One pool that can chart a token: its address and which
 * GeckoTerminal side prices THIS token. Side model (batch
 * 1, audit A live-proven): GT's base usually equals
 * DexScreener's base, so a Dex-base token is priced by
 * `token=base` and a Dex-quote token by `token=quote` —
 * the old token0/lower-address model was wrong in 6/26
 * probed cases and doubled GT calls. The sanity gate +
 * one side correction still guard the cases where GT
 * disagrees, and the working side is remembered per pool.
 */
data class ChartPoolCandidate(
    val address: String,
    /** "base" when the token is the pool's Dex/GT base, else "quote". */
    val sideHint: String,
    val liquidityUsd: BigDecimal? = null,
)


/**
 * Batch 3 (minor12h item 5): CoinGecko token details —
 * circulating/total/max supply, market cap, FDV, ATH/ATL
 * with dates and distance, rank, homepage/social links,
 * short description. Listed tokens only: a 404/429 means
 * these rows are absent, never an error state. Identity is
 * exact (contract route / allowlisted id route, the
 * CoinGeckoPolicy rule) — never a symbol guess.
 */
data class TokenDetails(
    val marketCapUsd: BigDecimal? = null,
    val fdvUsd: BigDecimal? = null,
    val circulatingSupply: BigDecimal? = null,
    val totalSupply: BigDecimal? = null,
    val maxSupply: BigDecimal? = null,
    val athUsd: BigDecimal? = null,
    val athChangePct: BigDecimal? = null,
    val athDateMillis: Long? = null,
    val atlUsd: BigDecimal? = null,
    val atlChangePct: BigDecimal? = null,
    val atlDateMillis: Long? = null,
    val marketCapRank: Int? = null,
    val links: List<TokenLink> = emptyList(),
    val description: String? = null,
) {
    val isEmpty: Boolean
        get() = marketCapUsd == null && fdvUsd == null &&
            circulatingSupply == null && totalSupply == null &&
            maxSupply == null && athUsd == null && atlUsd == null &&
            marketCapRank == null && links.isEmpty() &&
            description.isNullOrBlank()
}

/** One chart point: epoch seconds + closing price in USD. */
data class ChartPoint(val epochSeconds: Long, val close: BigDecimal)

/**
 * G27: one token candidate from a DexScreener search — a token
 * that at least one pair backs, on a chain this wallet knows.
 * [priceUsd] is null when the backing pair cannot price the
 * token (a quote-side token whose pair carries no usable
 * priceNative); [changeH24] is set only when the token is the
 * BASE token of its deepest pair — a pair's priceChange
 * describes its base token, the [MarketService.parsePairStats]
 * rule, so a quote-side token never wears another token's
 * change.
 */
data class MarketTokenCandidate(
    val chainId: Long,
    val contract: String,
    val symbol: String,
    val name: String,
    val priceUsd: BigDecimal?,
    val changeH24: BigDecimal?,
    val liquidityUsd: BigDecimal?,
    // RP2-3: the deepest base-side pair's DexScreener image
    // for this token, when one was present — the fallback
    // icon source TokenIconPolicy walks to. Null when no
    // base-side pair carried one (a quote-side pair's info
    // describes the BASE token, never this one).
    val imageUrl: String? = null,
    // B9D-01: the backing pair's own activity — the figures
    // search ranking actually trusted (see searchRankScore).
    // Null when the pair reported none; never invented.
    val volumeUsdH24: BigDecimal? = null,
    val pairCreatedAtMillis: Long? = null,
    // Batch 1: CoinGecko canonical identity — the market-cap
    // rank of the CoinGecko coin whose platform listing
    // names this exact (chain, contract/mint), when the CG
    // search leg resolved it. Canonical candidates rank
    // first inside their relevance tier: this is what puts
    // the real WIF above the clones DexScreener returns
    // when the canonical mint is crowded out of its 30.
    val canonicalRank: Int? = null,
    // Batch 5: backing pair trade count, preserved into the
    // merge score. The parse legs capped claimed liquidity
    // by trades (B9D-01) but merge recomputed without it,
    // so a wash-volume fake (31 trades, $4.8B claimed —
    // live APT clone, 19 Dec) regained its rank at merge.
    val tradesH24: Int? = null,
)

/**
 * G27: one GeckoTerminal trending pool, reduced to the token
 * row the search landing shows. This is POOL activity (the
 * audit's labelling rule) — the pool trended, which is not a
 * claim that the token is popular, endorsed or safe.
 */
data class TrendingPool(
    val chainId: Long,
    val poolName: String,
    val baseContract: String,
    val baseSymbol: String,
    val baseName: String,
    val priceUsd: BigDecimal?,
    // RP2-3: the base token's GeckoTerminal image, from the
    // payload's own included token record — the fallback
    // icon source for the row, as with MarketTokenCandidate.
    val imageUrl: String? = null,
    // QA-001: the pool's OWN address (the payload's
    // attributes.address). Several trending pools can share
    // one base token on a chain, so the base contract cannot
    // identify a pool row — the pool address can. Null only
    // when a payload omits it; row identity then falls back
    // to the base contract and de-duplication by that key
    // still guarantees uniqueness (GlobalSearchPolicy).
    val poolAddress: String? = null,
)

/**
 * One OHLCV candle (U12): the full GeckoTerminal row the B20 line
 * chart only took the close from. [volume] is the pool volume GT
 * reports for the interval, in its own units; null when a row
 * carries none — the candle renderer then draws no volume bar
 * rather than inventing one.
 */
data class Candle(
    val epochSeconds: Long,
    val open: BigDecimal,
    val high: BigDecimal,
    val low: BigDecimal,
    val close: BigDecimal,
    val volume: BigDecimal?,
)

enum class ChartRange(val gtTimeframe: String, val gtAggregate: Int, val gtLimit: Int) {
    // RETEST8H chart root cause #2: H24 was 24 hourly points (a
    // coarse zigzag, not a mainstream chart) and D7 asked GT for
    // hour aggregate=6, which GT does not offer (hour aggregates
    // are 1/4/12) — the 7D leg could only fail/empty. H24 is now
    // 15-minute buckets (96 points), D7 4-hour buckets (42).
    H24("minute", 15, 96),
    D7("hour", 4, 42),
    D30("day", 1, 30),
}

/**
 * Batch 8 (minor12h): the pool answered with exactly one
 * price-consistent bucket even at 1-minute aggregation —
 * the token is minutes old (live pump.fun launches,
 * 19 Dec 2026: 1 candle at minute/15, /5 and /1, close
 * matching the page price; the matrix's
 * "gt-sanity-both-sides" label was wrong, neither side
 * contradicted the price). That is not a failure and not
 * a sanity discard: there is not yet a series to plot.
 * The page states the reason instead of a generic
 * unavailable/Retry. Never thrown when a leg actually
 * failed — that failure (with Retry) wins.
 */
class ChartTooNewException :
    Exception("chart too new: one bucket of history")

/**
 * Token market data (B20), all keyless: DexScreener for pair stats and
 * pool discovery, GeckoTerminal for OHLCV chart series. Follows the
 * PriceService discipline — pure parsers, injectable fetcher.
 *
 * Pool rules (load-bearing, fixture-tested): stats come from the
 * deepest pair involving the token (price inverted when the token is
 * the quote side — the PriceService rule); the chart pool and the
 * base-describing fields (priceChange, marketCap, fdv) come from the
 * deepest BASE-side pair, because pair metadata and GeckoTerminal
 * series describe a pair's base token — a quote-side pool would
 * chart, and describe, the wrong asset.
 */
class MarketService(
    private val getElement: suspend (String) -> JsonElement = ::defaultGetElement,
    // QA2-003: the pause before the chart leg's single retry,
    // injectable so tests do not wait on it.
    private val chartRetryDelayMillis: Long = CHART_RETRY_DELAY_MILLIS,
    // DEEPENING D2: pause before retrying a 429 that sent no
    // Retry-After (750ms re-hit the limit in D1 runs).
    private val rateLimitPauseMillis: Long = RATE_LIMIT_PAUSE_MILLIS,
    // RETEST10H exchange tier: the exchange legs' fetcher.
    // Null (production) = the dedicated short-timeout client
    // below; tests inject a fake here — [getElement] alone
    // does NOT fake the exchange legs.
    private val exchangeGetElement: (suspend (String) -> JsonElement)? = null,
    // RETEST10H exchange tier: per-venue leg budget. A hung
    // venue must not stall the page behind the 10s/30s
    // market-read budget; fallback is the retry.
    private val exchangeTimeoutMillis: Long = EXCHANGE_TIMEOUT_MILLIS,
    // Batch 14 CCXT failover: total budget for the whole
    // venue walk. Twelve venues at the 4s leg timeout would
    // stall the page for 48s behind hung hosts; the walk
    // stops launching legs when the budget is spent and the
    // DEX path takes over. Fast failures (451/429/5xx)
    // still walk the full list inside the budget.
    private val exchangeBudgetMillis: Long = EXCHANGE_BUDGET_MILLIS,
    // RETEST10H exchange tier: injectable clock for the
    // cache / cooldown / freshness gates (the PriceService
    // DL-136 discipline). Leg latency and the walk budget
    // use the monotonic clock, never this one.
    private val nowMillis: () -> Long = System::currentTimeMillis,
    // Batch 1: the global keyless budget (pacing/cooldown
    // per host, shared by chart/search/trending/volume)
    // and the persistent chart cache (series + pool side
    // survive process death). Production wires the cache
    // to the app files dir; tests inject fakes/temp dirs.
    internal val budget: KeylessBudget = KeylessBudget(nowMillis),
    private val chartCacheStore: ChartCacheStore? = null,
) {

    /**
     * QA2-003: the message of the chart failure that exhausted
     * its retry — the diagnosability record the register
     * asked for (a dead chart previously left no trace of why).
     * Cleared by the next successful chart fetch.
     */
    @Volatile
    // SA-05: diagnostics only, never a user sink.
    internal var lastChartFailure: String? = null
        private set

    /**
     * Price resilience (15 Dec 2026): the DexScreener stats
     * failure that sent [fetchStats] to its GeckoTerminal
     * fallback (or, when GT also had nothing, the failure
     * that was rethrown). Cleared by the next DexScreener
     * answer.
     */
    @Volatile
    // SA-05: diagnostics only, never a user sink.
    internal var lastStatsFailure: String? = null
        private set

    // RETEST8H chart root cause #1 (the phone "chart broken"):
    // GeckoTerminal's OHLCV series prices GT's OWN base token,
    // whose base/quote assignment often differs from
    // DexScreener's (measured live 16 Dec: deepest WETH/USDC
    // pool series closes ~$1.00 — GT base is USDC — under a
    // $1,403 ETH header). ChartSeriesSanity rightly discarded
    // it and the page fell back to 4 checkpoints / unavailable.
    // The fix asks GT for the other side (token=quote) when the
    // first side contradicts the page price, and remembers the
    // working side per pool so later loads cost one call.
    private val ohlcvSideByPool = java.util.concurrent.ConcurrentHashMap<String, String>()
    // Short series cache: range flips / re-entry / the volume
    // leg must not burn GT's keyless rate limit (429 measured
    // live after a handful of rapid calls).
    private val ohlcvCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Pair<List<ChartPoint>, List<Candle>>>>()
    private val cgCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<ChartPoint>>>()
    // Batch 3: CoinGecko details cache — supply/ATH move
    // slowly and the keyless tier is tight; 1h TTL, and a
    // cached null (unlisted) is cached too so an unlisted
    // memecoin is not re-asked every page tick.
    private val cgDetailsCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, TokenDetails?>>()

    // RETEST10H exchange tier: 120s series cache keyed
    // exch:{venue}:{symbol}:{range} (range flips / the 45s
    // live refresh cost zero network). Batch 14: venue/pair
    // health (cooldowns, demotion, pacing, latency) lives in
    // [venueHealth] — a geo-blocked, rate-limited,
    // quota-exhausted or failing venue is skipped for its
    // cooldown with no user action, and the walk moves to
    // the next venue in the same load.
    private val exchangeCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, ExchangeChartResult>>()

    /** Batch 14: session venue health; diagnostics/tests read it. */
    internal val venueHealth = VenueHealthTracker()

    /**
     * RETEST10H exchange tier: why the last exchange fetch
     * fell through (venue + reason), the diagnosability
     * record like [lastChartFailure]. Cleared on success.
     */
    @Volatile
    // SA-05: diagnostics only, never a user sink.
    internal var lastExchangeFailure: String? = null
        private set

    companion object {
        /** QA2-003: backoff before the chart fetch's one retry. */
        const val CHART_RETRY_DELAY_MILLIS: Long = 750L

        /** Price resilience: cap on a Retry-After pause before the chart retry. */
        const val MAX_RETRY_AFTER_PAUSE_MILLIS: Long = 10_000L

        /** RETEST8H: OHLCV series cache TTL (rate-limit guard).
         * DEEPENING D2: 120s — the token page live-refreshes
         * every 45s, so a 30s cache refetched GT on every tick
         * (base+quote+volume) and self-rate-limited into the
         * 4-point fallback. 15m buckets do not need 45s data. */
        const val OHLCV_CACHE_MILLIS: Long = 120_000L

        /** Batch 3: CoinGecko details cache TTL (1h). */
        const val CG_DETAILS_CACHE_MILLIS: Long = 3_600_000L

        /** DEEPENING D2: 429-without-Retry-After pause. */
        const val RATE_LIMIT_PAUSE_MILLIS: Long = 4_000L

        /** RETEST10H exchange tier: per-venue leg timeout. */
        const val EXCHANGE_TIMEOUT_MILLIS: Long = 4_000L

        /** Batch 14: total venue-walk budget (see constructor). */
        const val EXCHANGE_BUDGET_MILLIS: Long = 9_000L

        /** A leg is not launched with less budget than this left. */
        const val EXCHANGE_MIN_LEG_MILLIS: Long = 300L

        /** Batch 1: per-leg chart timeout (GT pool / CG).
         *  The old shape let one leg sit behind a 70s call
         *  timeout; a hung leg now yields to the next
         *  candidate/tier inside this budget. */
        const val CHART_LEG_TIMEOUT_MILLIS: Long = 6_000L

        /** Batch 1: per-leg stats/search timeout. */
        const val READ_LEG_TIMEOUT_MILLIS: Long = 8_000L

        /** Batch 1: chart pools walked per load, max. */
        const val MAX_CHART_POOLS: Int = 5

        /** RETEST10H exchange tier: 451/403 host-block session cache. */
        const val VENUE_BLOCK_MILLIS: Long = VenueFailoverPolicy.GEO_BLOCK_MILLIS

        /** DR-08 (batch11): 429 venue cooldown floor. Past
         *  the token page's 45 s live-refresh tick, so a
         *  rate-limited venue is not re-hit every tick; a
         *  server Retry-After longer than this wins, capped
         *  by FetchBackoff.MAX_RETRY_AFTER_MILLIS. */
        const val VENUE_RATE_LIMIT_MILLIS: Long =
            VenueFailoverPolicy.RATE_LIMIT_FLOOR_MILLIS

        private val DEX_CHAIN_IDS = DexChainIds.BY_CHAIN

        /** CoinGecko asset-platform ids (CoinGeckoPolicy). */
        private val CG_PLATFORMS = CoinGeckoPolicy.PLATFORMS

        private val GT_NETWORKS = mapOf(
            1L to "eth", 8453L to "base", 42161L to "arbitrum",
            10L to "optimism", 137L to "polygon_pos", 56L to "bsc",
            43114L to "avax", 59144L to "linea", 324L to "zksync",
            // RP2-6: GeckoTerminal's Gnosis network slug is
            // "xdai", not "gnosis" — measured: networks/gnosis
            // 404s, networks/xdai answers. Every GT call for
            // chain 100 (charts, candles, G30 daily closes) was
            // dead on this one word.
            534352L to "scroll", 5000L to "mantle", 100L to "xdai",
            // UPSTREAM-DATA Batch 2 (A2, 9 Dec 2026):
            // GeckoTerminal slugs for the nineteen new
            // built-ins, verified against GT's own networks
            // registry (the full 222-entry list) plus a live
            // pools call per corrected id — see
            // branches/IMPORTEDB2-evm-chains.md. Only X Layer is
            // absent from GT entirely and stays out. Id
            // quirks, all measured: Sei EVM is "sei-evm"
            // ("sei-network" is the Cosmos chain), World
            // Chain is "world-chain".
            1329L to "sei-evm", 42220L to "celo",
            480L to "world-chain", 146L to "sonic",
            130L to "unichain",
            143L to "monad", 57073L to "ink",
            2741L to "abstract", 9745L to "plasma",
            169L to "manta-pacific", 204L to "opbnb",
            5042L to "arc",
            4663L to "robinhood", 988L to "stable",
            4217L to "tempo", 999L to "hyperliquid",
        )

        fun dexChain(chainId: Long): String? = DEX_CHAIN_IDS[chainId]
        fun gtNetwork(chainId: Long): String? = GT_NETWORKS[chainId]

        /** G27: reverse lookups for search/trending payloads,
         *  which name chains by their DexScreener / GeckoTerminal
         *  ids rather than chain ids. */
        private val CHAIN_ID_BY_DEX: Map<String, Long> =
            DEX_CHAIN_IDS.entries.associate { (chainId, dex) -> dex to chainId }
        private val CHAIN_ID_BY_GT: Map<String, Long> =
            GT_NETWORKS.entries.associate { (chainId, gt) -> gt to chainId }

        /**
         * PEPE search fix: the SEARCH reverse lookups add
         * Solana under its sentinel chain id
         * ([TokenRepository.SOLANA_CHAIN_ID], -2) — DexScreener
         * slug "solana", GeckoTerminal network "solana" (both
         * live-probed 18 Dec 2026: BONK/POPCAT/FARTCOIN pools
         * answer there). Before this every Solana pair was
         * dropped in parse, so pump.fun/SPL tokens could never
         * appear in market search at all. Search-only maps:
         * trending keeps the EVM-only lookups above, and a
         * Solana candidate's contract is a base58 mint whose
         * case is PRESERVED end to end (lowercasing it, the
         * EVM normalisation, names a different token); the
         * Add Token prefill already routes -2 to its Solana
         * mint flow.
         */
        const val SOLANA_CHAIN_ID: Long = TokenRepository.SOLANA_CHAIN_ID

        /** Batch 5: rank placeholder for typo-resolved
         *  canonical candidates (true rank unknown). */
        const val FUZZY_CANONICAL_RANK: Int = 100_000
        private val SEARCH_CHAIN_ID_BY_DEX: Map<String, Long> =
            CHAIN_ID_BY_DEX + ("solana" to SOLANA_CHAIN_ID)
        private val SEARCH_CHAIN_ID_BY_GT: Map<String, Long> =
            CHAIN_ID_BY_GT + ("solana" to SOLANA_CHAIN_ID)

        /** Contract identity form for a search candidate:
         *  exact case for a Solana mint, lowercased for EVM. */
        private fun searchContract(chainId: Long, address: String): String =
            if (chainId == SOLANA_CHAIN_ID) address else address.lowercase()

        /** Batch 5: DEX pseudo-native placeholders, never tokens. */
        fun isPseudoNativeAddress(address: String): Boolean {
            val a = address.lowercase()
            return a == "0x" + "0".repeat(40) ||
                a == "0x" + "e".repeat(40)
        }


        // B11-02: bounded remote-number parse (see
        // RemoteDecimal) — a wild exponent in a pair field
        // reads as absent, never expands downstream.
        private fun bd(value: String?): BigDecimal? =
            com.bawa.wallet.net.RemoteDecimal.parse(value)

        /** Display label for a DexScreener social type. */
        fun socialLabel(type: String): String = when (type.lowercase()) {
            "twitter", "x" -> "X"
            "telegram" -> "Telegram"
            "discord" -> "Discord"
            "github" -> "GitHub"
            "reddit" -> "Reddit"
            "medium" -> "Medium"
            "youtube" -> "YouTube"
            "tiktok" -> "TikTok"
            "farcaster" -> "Farcaster"
            "website" -> "Website"
            else -> type.replaceFirstChar { it.uppercase() }
        }

        /**
         * Batch 3 pure parse: CoinGecko coin payload →
         * [TokenDetails]. USD figures only; supplies are
         * plain numbers in the payload; ATH/ATL dates are
         * ISO instants. Links https-only; description is
         * HTML-stripped and capped (the one allowed
         * paragraph, below the fold). Malformed/absent
         * fields stay null.
         */
        fun parseTokenDetails(root: JsonElement): TokenDetails {
            val obj = runCatching { root.jsonObject }.getOrNull()
                ?: return TokenDetails()
            val md = obj["market_data"]?.jsonObject
            fun usdOf(key: String): BigDecimal? = md?.get(key)?.jsonObject
                ?.get("usd")?.jsonPrimitive?.content?.let { bd(it) }
                ?.takeIf { it.signum() > 0 }
            fun supplyOf(key: String): BigDecimal? =
                md?.get(key)?.jsonPrimitive?.content?.let { bd(it) }
                    ?.takeIf { it.signum() > 0 }
            fun dateOf(key: String): Long? = md?.get(key)?.jsonObject
                ?.get("usd")?.jsonPrimitive?.content?.let { raw ->
                    runCatching {
                        java.time.Instant.parse(raw).toEpochMilli()
                    }.getOrNull()
                }
            fun httpsUrl(raw: String?): String? = raw?.trim()
                ?.takeIf { it.startsWith("https://") && it.length > 8 }
            val linksObj = obj["links"]?.jsonObject
            val links = buildList {
                (linksObj?.get("homepage") as? JsonArray)
                    ?.firstNotNullOfOrNull {
                        httpsUrl(it.jsonPrimitive.content)
                    }?.let { add(TokenLink("Website", it)) }
                httpsUrl(
                    linksObj?.get("whitepaper")?.jsonPrimitive?.content,
                )?.let { add(TokenLink("Whitepaper", it)) }
                linksObj?.get("twitter_screen_name")?.jsonPrimitive
                    ?.content?.takeIf { it.isNotBlank() }
                    ?.let { add(TokenLink("X", "https://x.com/$it")) }
                linksObj?.get("telegram_channel_identifier")?.jsonPrimitive
                    ?.content?.takeIf { it.isNotBlank() }
                    ?.let {
                        add(TokenLink("Telegram", "https://t.me/$it"))
                    }
                linksObj?.get("subreddit_url")?.jsonPrimitive?.content
                    ?.let { httpsUrl(it) }
                    ?.let { add(TokenLink("Reddit", it)) }
                (linksObj?.get("repos_url")?.jsonObject
                    ?.get("github") as? JsonArray)
                    ?.firstNotNullOfOrNull {
                        httpsUrl(it.jsonPrimitive.content)
                    }?.let { add(TokenLink("GitHub", it)) }
            }.distinctBy { it.url }.take(6)
            val description = obj["description"]?.jsonObject
                ?.get("en")?.jsonPrimitive?.content
                ?.replace(Regex("<[^>]+>"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()?.takeIf { it.isNotBlank() }
                ?.take(400)
            return TokenDetails(
                marketCapUsd = usdOf("market_cap"),
                fdvUsd = usdOf("fully_diluted_valuation"),
                circulatingSupply = supplyOf("circulating_supply"),
                totalSupply = supplyOf("total_supply"),
                maxSupply = supplyOf("max_supply"),
                athUsd = usdOf("ath"),
                athChangePct = md?.get("ath_change_percentage")
                    ?.jsonObject?.get("usd")?.jsonPrimitive?.content
                    ?.let { bd(it) },
                athDateMillis = dateOf("ath_date"),
                atlUsd = usdOf("atl"),
                atlChangePct = md?.get("atl_change_percentage")
                    ?.jsonObject?.get("usd")?.jsonPrimitive?.content
                    ?.let { bd(it) },
                atlDateMillis = dateOf("atl_date"),
                marketCapRank = obj["market_cap_rank"]?.jsonPrimitive
                    ?.content?.toIntOrNull()?.takeIf { it > 0 },
                links = links,
                description = description,
            )
        }

        /**
         * Pure parse. Stats come from the deepest pair on the chain
         * that involves the token on either side (price inverted when
         * the token is the quote side — the PriceService rule). The
         * price CHANGE and the chart pool come from the deepest
         * BASE-side pair: a pair's priceChange describes its base
         * token, and GeckoTerminal series are base-token prices.
         */
        fun parsePairStats(root: JsonArray, chainId: Long, token: String): PairStats? {
            val dexChain = DEX_CHAIN_IDS[chainId] ?: return null
            return parsePairStatsFor(root, dexChain, token, caseSensitive = false)
        }

        /**
         * DEEPTEST D: the Solana leg of [parsePairStats] — same
         * liquidity-aware selection (deepest cluster-consistent
         * pair for stats, deepest BASE-side pair for the chart),
         * but a mint is base58 and CASE-SENSITIVE: lowercasing
         * it (the EVM normalisation) names a different token,
         * so identity here is exact-case. This is what gives
         * custom SPL / pump.fun tokens a price and a chart pool
         * instead of no market section at all.
         */
        fun parseSolanaPairStats(root: JsonArray, mint: String): PairStats? =
            parsePairStatsFor(root, "solana", mint, caseSensitive = true)

        /**
         * Batch 1: a pairAddress GT can actually chart.
         * DexScreener's Curve pairAddress is COMPOSITE —
         * `pool-token-token` joined with dashes (live-proven:
         * USDC/USDT/DAI on Ethereum, GT 404s it every time,
         * and it was the deepest base pair, so the chart
         * dead-ended). Composite/blank/whitespace shapes are
         * rejected here; the walk then reaches the next real
         * pool (the $33M Uniswap pool sitting right behind
         * Curve). A merely-unknown pool still 404s once and
         * the walk advances — no retry on 404.
         */
        fun isChartPoolAddress(address: String?): Boolean {
            val a = address?.trim().orEmpty()
            if (a.isEmpty()) return false
            if (a.any { it.isWhitespace() || it == '/' || it == '?' }) return false
            // Composite: dash-joined address-like segments.
            if ('-' in a) return false
            return true
        }

        /**
         * Batch 1: rank chart-pool candidates — price-
         * consistent with the stats price first (factor-2
         * band, the ChartSeriesSanity rule), then deepest.
         * Deduped by address, capped at [MAX_CHART_POOLS].
         */
        private fun rankChartPools(
            pools: List<ChartPoolCandidate>,
            tokenPrices: List<BigDecimal>,
            statsPrice: BigDecimal,
        ): List<ChartPoolCandidate> =
            pools.zip(tokenPrices)
                .filter { (pool, _) -> isChartPoolAddress(pool.address) }
                .distinctBy { it.first.address }
                .sortedWith(
                    compareByDescending<Pair<ChartPoolCandidate, BigDecimal>> {
                        ChartSeriesSanity.consistentWith(statsPrice, listOf(it.second))
                    }.thenByDescending {
                        it.first.liquidityUsd ?: BigDecimal.ZERO
                    },
                )
                .take(MAX_CHART_POOLS)
                .map { it.first }

        private fun parsePairStatsFor(
            root: JsonArray,
            dexChain: String,
            token: String,
            caseSensitive: Boolean,
        ): PairStats? {
            val wanted = if (caseSensitive) token else token.lowercase()
            // RP2-8: selection is [PairPriceSanity]'s, not a raw
            // deepest-wins — every pair that prices the token
            // contributes a candidate (base side at priceUsd,
            // quote side inverted), and the sanity rule picks
            // the cluster-consistent deepest for BOTH the stats
            // pair and the base-side chart pool. With fewer
            // than three candidates the rule returns the
            // deepest, so thin markets behave exactly as before.
            data class StatsCandidate(
                val pair: kotlinx.serialization.json.JsonObject,
                val tokenPrice: BigDecimal,
                /** Ranking depth: unknown liquidity ranks as zero. */
                val liquidity: BigDecimal,
                /** The reported figure: null when the pair carries none (DL-139). */
                val liquidityUsd: BigDecimal?,
                val isBase: Boolean,
            )
            val candidates = mutableListOf<StatsCandidate>()
            for (el in root) {
                // AUD-048: skip a non-object element instead of
                // failing the whole parse.
                val pair = runCatching { el.jsonObject }.getOrNull() ?: continue
                if (pair["chainId"]?.jsonPrimitive?.content != dexChain) continue
                val baseAddr = pair["baseToken"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content
                    ?.let { if (caseSensitive) it else it.lowercase() }
                val quoteAddr = pair["quoteToken"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content
                    ?.let { if (caseSensitive) it else it.lowercase() }
                val isBase = baseAddr == wanted
                val isQuote = quoteAddr == wanted
                if (!isBase && !isQuote) continue
                // DEEPTEST D: a zero/negative priceUsd is not a
                // price — a newest memecoin pair can carry one
                // before its first trade, and it must not win
                // selection or print as a real $0.
                val pairPriceUsd = bd(pair["priceUsd"]?.jsonPrimitive?.content)
                    ?.takeIf { it.signum() > 0 } ?: continue
                // DEEP-FIX (DL-139): a missing liquidity figure is
                // UNKNOWN (null on the candidate), never a
                // fabricated $0. The local ranking value still
                // treats unknown as zero-depth — ranking is an
                // internal ordering, not a displayed figure.
                val liquidityUsd = pair["liquidity"]?.jsonObject?.get("usd")
                    ?.jsonPrimitive?.content?.let { bd(it) }
                val liquidity = liquidityUsd ?: BigDecimal.ZERO
                val tokenPrice = if (isBase) {
                    pairPriceUsd
                } else {
                    // Token as quote: price = baseUsd / basePriceInQuote.
                    val priceNative = bd(pair["priceNative"]?.jsonPrimitive?.content)
                    if (priceNative == null || priceNative.signum() <= 0) continue
                    // DEEPTEST D: significant-figure division,
                    // not a fixed 12-place scale — at scale 12 a
                    // sub-1e-12 memecoin price inverted to
                    // exactly zero.
                    pairPriceUsd.divide(
                        priceNative,
                        java.math.MathContext(18, java.math.RoundingMode.HALF_UP),
                    )
                }
                candidates += StatsCandidate(pair, tokenPrice, liquidity, liquidityUsd, isBase)
            }
            val statsCandidate = com.bawa.wallet.prices.PairPriceSanity.select(
                candidates, { it.tokenPrice }, { it.liquidity },
            ) ?: return null
            val baseCandidate = com.bawa.wallet.prices.PairPriceSanity.select(
                candidates.filter { it.isBase }, { it.tokenPrice }, { it.liquidity },
            )
            val statsPair = statsCandidate.pair
            val statsPrice = statsCandidate.tokenPrice
            val statsIsBase = statsCandidate.isBase
            val statsLiquidity = statsCandidate.liquidityUsd
            val basePair = baseCandidate?.pair
            val stats = statsPair
            // priceChange, marketCap and fdv on a pair describe its BASE
            // token. Trust them only from a pair where our token is the
            // base: the deepest base-side pair, or the stats pair itself
            // when it is base-side. Otherwise leave them null rather
            // than show another token's numbers.
            val baseDescribing = basePair ?: if (statsIsBase) statsPair else null
            val changes = baseDescribing?.get("priceChange")?.jsonObject
            val volume = stats["volume"]?.jsonObject
            // G11: pool context off the stats pair (the pool the
            // liquidity/volume below come from). txns counts are
            // integers in the payload; a missing side voids the
            // total rather than reading as zero trades.
            val txnsH24 = stats["txns"]?.jsonObject?.get("h24")?.jsonObject
            val buysH24 = txnsH24?.get("buys")?.jsonPrimitive?.content?.toIntOrNull()
            val sellsH24 = txnsH24?.get("sells")?.jsonPrimitive?.content?.toIntOrNull()
            val tradesH24 = if (buysH24 != null && sellsH24 != null) {
                buysH24 + sellsH24
            } else {
                null
            }
            // Batch 1: chart candidates from EVERY pair
            // involving the token, either side — a quote-side
            // pool charts via token=quote, so discarding it
            // (the old base-only rule) threw away the deepest
            // pool for exactly the stablecoins whose deepest
            // base pair is a Curve composite.
            val chartPools = rankChartPools(
                candidates.map { candidate ->
                    ChartPoolCandidate(
                        address = candidate.pair["pairAddress"]
                            ?.jsonPrimitive?.content.orEmpty(),
                        sideHint = if (candidate.isBase) "base" else "quote",
                        liquidityUsd = candidate.liquidityUsd,
                    )
                },
                candidates.map { it.tokenPrice },
                statsPrice,
            )
            // Batch 3: windows + links from the same payload.
            fun windowTxns(key: String): Triple<Int?, Int?, Int?> {
                val w = stats["txns"]?.jsonObject?.get(key)?.jsonObject
                val b = w?.get("buys")?.jsonPrimitive?.content?.toIntOrNull()
                val sell = w?.get("sells")?.jsonPrimitive?.content?.toIntOrNull()
                val total = if (b != null && sell != null) b + sell else null
                return Triple(total, b, sell)
            }
            val (tradesM5, buysM5, sellsM5) = windowTxns("m5")
            val (tradesH1, buysH1, sellsH1) = windowTxns("h1")
            val (tradesH6, buysH6, sellsH6) = windowTxns("h6")
            fun httpsUrl(raw: String?): String? = raw?.trim()
                ?.takeIf { it.startsWith("https://") && it.length > 8 }
            // info{} describes the BASE token: take links only
            // from a base-describing pair (the changes rule).
            val info = baseDescribing?.get("info")?.jsonObject
            val dexLinks = buildList {
                (info?.get("websites") as? JsonArray)?.forEach { el ->
                    val w = runCatching { el.jsonObject }.getOrNull()
                        ?: return@forEach
                    val url = httpsUrl(w["url"]?.jsonPrimitive?.content)
                        ?: return@forEach
                    add(
                        TokenLink(
                            w["label"]?.jsonPrimitive?.content
                                ?.takeIf { it.isNotBlank() } ?: "Website",
                            url,
                        ),
                    )
                }
                (info?.get("socials") as? JsonArray)?.forEach { el ->
                    val w = runCatching { el.jsonObject }.getOrNull()
                        ?: return@forEach
                    val url = httpsUrl(w["url"]?.jsonPrimitive?.content)
                        ?: return@forEach
                    val type = w["type"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() } ?: return@forEach
                    add(TokenLink(socialLabel(type), url))
                }
            }.distinctBy { it.url }.take(6)
            return PairStats(
                pairAddress = stats["pairAddress"]?.jsonPrimitive?.content ?: return null,
                chartPairAddress = chartPools.firstOrNull()?.address,
                dexId = stats["dexId"]?.jsonPrimitive?.content ?: "",
                // DL-139: statsPrice is the candidate's non-null
                // tokenPrice — the old `?: return null` elvis
                // could never fire and misled readers about
                // where nulls can arise in this parse.
                priceUsd = statsPrice,
                changeH24 = bd(changes?.get("h24")?.jsonPrimitive?.content),
                changeH6 = bd(changes?.get("h6")?.jsonPrimitive?.content),
                changeH1 = bd(changes?.get("h1")?.jsonPrimitive?.content),
                volumeH24 = bd(volume?.get("h24")?.jsonPrimitive?.content),
                liquidityUsd = statsLiquidity,
                marketCap = bd(baseDescribing?.get("marketCap")?.jsonPrimitive?.content),
                fdv = bd(baseDescribing?.get("fdv")?.jsonPrimitive?.content),
                pairBaseSymbol = stats["baseToken"]?.jsonObject?.get("symbol")
                    ?.jsonPrimitive?.content,
                pairQuoteSymbol = stats["quoteToken"]?.jsonObject?.get("symbol")
                    ?.jsonPrimitive?.content,
                tradesH24 = tradesH24,
                pairCreatedAtMillis = stats["pairCreatedAt"]?.jsonPrimitive?.content?.toLongOrNull(),
                buysH24 = buysH24,
                sellsH24 = sellsH24,
                // Batch 1 side model: Dex base first (GT base
                // usually = Dex base, live-proven) — for EVM
                // and Solana alike. The token0/lower-address
                // model is retired.
                chartSideHint = chartPools.firstOrNull()?.sideHint,
                chartPools = chartPools,
                changeM5 = bd(changes?.get("m5")?.jsonPrimitive?.content),
                volumeM5 = bd(volume?.get("m5")?.jsonPrimitive?.content),
                volumeH1 = bd(volume?.get("h1")?.jsonPrimitive?.content),
                volumeH6 = bd(volume?.get("h6")?.jsonPrimitive?.content),
                tradesM5 = tradesM5, buysM5 = buysM5, sellsM5 = sellsM5,
                tradesH1 = tradesH1, buysH1 = buysH1, sellsH1 = sellsH1,
                tradesH6 = tradesH6, buysH6 = buysH6, sellsH6 = sellsH6,
                liquidityBase = bd(
                    stats["liquidity"]?.jsonObject?.get("base")
                        ?.jsonPrimitive?.content,
                ),
                liquidityQuote = bd(
                    stats["liquidity"]?.jsonObject?.get("quote")
                        ?.jsonPrimitive?.content,
                ),
                pairUrl = httpsUrl(stats["url"]?.jsonPrimitive?.content),
                pairLabels = (stats["labels"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.content }
                    ?.filter { it.isNotBlank() }?.take(4) ?: emptyList(),
                links = dexLinks,
                statsSource = "dexscreener",
            )
        }

        /**
         * RP2-6, pure parse: a GeckoTerminal token-pools
         * response (`GET /networks/{network}/tokens/{address}/pools`)
         * → PairStats, the fallback when DexScreener has no
         * pairs for the token at all (the Gnosis registry
         * tokens). The pool with the deepest reserve wins —
         * selected here, not trusted from the payload's order.
         * The token's side comes from the pool's own
         * relationships (ids are "{network}_{address}"; the
         * address is the segment after the last underscore).
         * Price-change fields describe the pool's BASE token,
         * so they are read only when the token IS the base —
         * the same rule parsePairStats applies. Market cap and
         * FDV are token-level figures a pool payload doesn't
         * carry: null, and the grid omits them.
         */
        fun parseGtPoolStats(root: JsonElement, chainId: Long, token: String): PairStats? {
            if (GT_NETWORKS[chainId] == null) return null
            return parseGtPoolStatsFor(root, token, caseSensitive = false)
        }

        /**
         * DEEPTEST D: the Solana leg of [parseGtPoolStats]
         * (GeckoTerminal network "solana"), exact-case mint
         * identity as in [parseSolanaPairStats]. The fallback
         * when DexScreener has no pair for a custom SPL /
         * pump.fun mint yet.
         */
        fun parseSolanaGtPoolStats(root: JsonElement, mint: String): PairStats? =
            parseGtPoolStatsFor(root, mint, caseSensitive = true)

        private fun parseGtPoolStatsFor(
            root: JsonElement,
            token: String,
            caseSensitive: Boolean,
        ): PairStats? {
            val wanted = if (caseSensitive) token else token.lowercase()
            val data = (root as? kotlinx.serialization.json.JsonObject)?.get("data") as? kotlinx.serialization.json.JsonArray ?: return null
            var best: PairStats? = null
            var bestReserve = BigDecimal("-1")
            // Batch 1: every pool involving the token, either
            // side, is a chart candidate — GT prices the
            // quote side via token=quote, so the old
            // base-only invariant (F-05) threw away the
            // deepest pool for quote-only tokens. The side
            // comes from the pool's own relationships, which
            // IS GT's base/quote assignment — no guessing.
            val poolCandidates = mutableListOf<Pair<ChartPoolCandidate, BigDecimal>>()
            for (el in data) {
                val pool = runCatching { el.jsonObject }.getOrNull() ?: continue
                val relationships = pool["relationships"]?.jsonObject ?: continue
                fun relAddress(name: String): String? =
                    relationships[name]?.jsonObject?.get("data")?.jsonObject
                        ?.get("id")?.jsonPrimitive?.content
                        ?.substringAfterLast('_')
                        ?.let { if (caseSensitive) it else it.lowercase() }
                val baseAddr = relAddress("base_token")
                val quoteAddr = relAddress("quote_token")
                val isBase = baseAddr == wanted
                val isQuote = quoteAddr == wanted
                if (!isBase && !isQuote) continue
                val attributes = pool["attributes"]?.jsonObject ?: continue
                val pairAddress = attributes["address"]?.jsonPrimitive?.content ?: continue
                val price = bd(
                    attributes[
                        if (isBase) "base_token_price_usd" else "quote_token_price_usd",
                    ]?.jsonPrimitive?.content,
                )?.takeIf { it.signum() > 0 } ?: continue
                val reserve = bd(attributes["reserve_in_usd"]?.jsonPrimitive?.content)
                    ?: BigDecimal.ZERO
                poolCandidates += ChartPoolCandidate(
                    address = pairAddress,
                    sideHint = if (isBase) "base" else "quote",
                    liquidityUsd = reserve,
                ) to price
                if (reserve <= bestReserve) continue
                val changes = attributes["price_change_percentage"]?.jsonObject
                val nameParts = attributes["name"]?.jsonPrimitive?.content
                    ?.split(" / ")?.takeIf { it.size == 2 }
                fun windowTxns(key: String): Triple<Int?, Int?, Int?> {
                    val w = attributes["transactions"]?.jsonObject
                        ?.get(key)?.jsonObject
                    val b = w?.get("buys")?.jsonPrimitive?.content?.toIntOrNull()
                    val sell = w?.get("sells")?.jsonPrimitive?.content?.toIntOrNull()
                    val total = if (b != null && sell != null) b + sell else null
                    return Triple(total, b, sell)
                }
                val (tradesH24, buysH24, sellsH24) = windowTxns("h24")
                val (tradesM5, buysM5, sellsM5) = windowTxns("m5")
                val (tradesH1, buysH1, sellsH1) = windowTxns("h1")
                val (tradesH6, buysH6, sellsH6) = windowTxns("h6")
                best = PairStats(
                    pairAddress = pairAddress,
                    // F-05: base-side pools only — a quote-side
                    // stats pool leaves this null (filled from
                    // the deepest base-side pool below, if any).
                    chartPairAddress = pairAddress,
                    dexId = relationships["dex"]?.jsonObject?.get("data")?.jsonObject
                        ?.get("id")?.jsonPrimitive?.content ?: "",
                    priceUsd = price,
                    changeH24 = if (isBase) bd(changes?.get("h24")?.jsonPrimitive?.content) else null,
                    changeH6 = if (isBase) bd(changes?.get("h6")?.jsonPrimitive?.content) else null,
                    changeH1 = if (isBase) bd(changes?.get("h1")?.jsonPrimitive?.content) else null,
                    volumeH24 = bd(
                        attributes["volume_usd"]?.jsonObject?.get("h24")?.jsonPrimitive?.content,
                    ),
                    liquidityUsd = reserve,
                    // Batch 3: GT pool payloads DO carry
                    // market_cap_usd / fdv_usd (live-probed
                    // 18 Dec 2026) — base-token figures, so
                    // the base-side rule applies.
                    marketCap = if (isBase) {
                        bd(attributes["market_cap_usd"]?.jsonPrimitive?.content)
                    } else {
                        null
                    },
                    fdv = if (isBase) {
                        bd(attributes["fdv_usd"]?.jsonPrimitive?.content)
                    } else {
                        null
                    },
                    pairBaseSymbol = nameParts?.get(0),
                    pairQuoteSymbol = nameParts?.get(1),
                    tradesH24 = tradesH24,
                    pairCreatedAtMillis = attributes["pool_created_at"]?.jsonPrimitive?.content
                        ?.let {
                            runCatching {
                                java.time.Instant.parse(it).toEpochMilli()
                            }.getOrNull()
                        },
                    buysH24 = buysH24,
                    sellsH24 = sellsH24,
                    changeM5 = if (isBase) {
                        bd(changes?.get("m5")?.jsonPrimitive?.content)
                    } else {
                        null
                    },
                    volumeM5 = bd(
                        attributes["volume_usd"]?.jsonObject?.get("m5")
                            ?.jsonPrimitive?.content,
                    ),
                    volumeH1 = bd(
                        attributes["volume_usd"]?.jsonObject?.get("h1")
                            ?.jsonPrimitive?.content,
                    ),
                    volumeH6 = bd(
                        attributes["volume_usd"]?.jsonObject?.get("h6")
                            ?.jsonPrimitive?.content,
                    ),
                    tradesM5 = tradesM5, buysM5 = buysM5, sellsM5 = sellsM5,
                    tradesH1 = tradesH1, buysH1 = buysH1, sellsH1 = sellsH1,
                    tradesH6 = tradesH6, buysH6 = buysH6, sellsH6 = sellsH6,
                    statsSource = "geckoterminal",
                )
                bestReserve = reserve
            }
            // Batch 1: ranked candidate list (either side);
            // chartPairAddress/hint mirror the first.
            val stats = best ?: return null
            val chartPools = rankChartPools(
                poolCandidates.map { it.first },
                poolCandidates.map { it.second },
                stats.priceUsd,
            )
            return stats.copy(
                chartPairAddress = chartPools.firstOrNull()?.address,
                chartSideHint = chartPools.firstOrNull()?.sideHint,
                chartPools = chartPools,
            )
        }

        /**
         * F-02 (AUD-048): rows skipped as malformed by the
         * most recent [parseOhlcv] / [parseCandles] call — the
         * skip-and-count record. One non-array row or
         * non-primitive cell used to throw out of the parse and
         * lose the ENTIRE series; now only the bad row is lost.
         */
        @Volatile
        var lastOhlcvSkipped: Int = 0
            private set

        @Volatile
        var lastCandlesSkipped: Int = 0
            private set

        private fun ohlcvRows(root: JsonElement): JsonArray =
            runCatching {
                root.jsonObject["data"]?.jsonObject
                    ?.get("attributes")?.jsonObject
                    ?.get("ohlcv_list")?.jsonArray
            }.getOrNull() ?: JsonArray(emptyList())

        /** Pure parse: GeckoTerminal OHLCV → ascending chart points. */
        fun parseOhlcv(root: JsonElement): List<ChartPoint> {
            var skipped = 0
            val points = ohlcvRows(root).mapNotNull { row ->
                val point = runCatching {
                    val cells = row.jsonArray
                    if (cells.size < 5) {
                        null
                    } else {
                        val ts = cells[0].jsonPrimitive.content.toLongOrNull()
                        // JOB5-VERIFY1 fix: validate the whole row shape
                        // (open/high/low too, as parseCandles does) — a
                        // row with a non-primitive cell is malformed and
                        // must be skipped/counted (Wave 2D F-02 contract,
                        // MarketWave2DTest), not silently charted on its
                        // close alone.
                        val open = bd(cells[1].jsonPrimitive.content)
                        val high = bd(cells[2].jsonPrimitive.content)
                        val low = bd(cells[3].jsonPrimitive.content)
                        val close = bd(cells[4].jsonPrimitive.content)
                        if (ts == null || open == null || high == null ||
                            low == null || close == null
                        ) {
                            null
                        } else {
                            ChartPoint(ts, close)
                        }
                    }
                }.getOrNull()
                if (point == null) skipped++
                point
            }.sortedBy { it.epochSeconds }
            lastOhlcvSkipped = skipped
            return points
        }

        /**
         * Pure parse (U12): the same GeckoTerminal OHLCV rows as
         * [parseOhlcv], kept whole — [ts, open, high, low, close,
         * volume?]. A row needs the first five cells; volume
         * (index 5) is optional and stays null when absent, so a
         * volume-less series still charts as candles.
         */
        fun parseCandles(root: JsonElement): List<Candle> {
            var skipped = 0
            val candles = ohlcvRows(root).mapNotNull { row ->
                // F-02 (AUD-048): skip-and-count, as in parseOhlcv.
                val candle = runCatching {
                    val cells = row.jsonArray
                    if (cells.size < 5) {
                        null
                    } else {
                        val ts = cells[0].jsonPrimitive.content.toLongOrNull()
                        val open = bd(cells[1].jsonPrimitive.content)
                        val high = bd(cells[2].jsonPrimitive.content)
                        val low = bd(cells[3].jsonPrimitive.content)
                        val close = bd(cells[4].jsonPrimitive.content)
                        if (ts == null || open == null || high == null ||
                            low == null || close == null
                        ) {
                            null
                        } else {
                            val volume = if (cells.size >= 6) {
                                bd(cells[5].jsonPrimitive.content)
                            } else {
                                null
                            }
                            Candle(ts, open, high, low, close, volume)
                        }
                    }
                }.getOrNull()
                if (candle == null) skipped++
                candle
            }.sortedBy { it.epochSeconds }
            lastCandlesSkipped = skipped
            return candles
        }

        /**
         * G27 pure parse: a DexScreener search payload
         * (`{"pairs": [...]}`) → token candidates, deduped by
         * chain + token address. Each token keeps the figures of
         * its best-BACKED pair (B9D-01 [searchRankScore], not raw
         * quoted liquidity): base-side tokens take that pair's
         * price and h24 change; quote-side tokens take the
         * inverted price (the parsePairStats rule) and NO
         * change — the pair's priceChange describes its base
         * token. Pairs on chains this wallet doesn't know are
         * dropped: a candidate the app cannot open or add is
         * not a candidate. Sorted by relevance tier first
         * (PEPE search fix: exact symbol > symbol prefix >
         * name prefix > containment > quote-side bystander,
         * [SearchQuery.relevanceTier] — the parser receives
         * the query now), then best-backed-first within the
         * tier, so the section cap keeps the searched token
         * and a fake claiming enormous liquidity on no
         * trading cannot rank above the real token it
         * impersonates (B9D-01 demotion, inside the tier).
         * Solana pairs are kept under the -2 sentinel with
         * mint case preserved (see SEARCH_CHAIN_ID_BY_DEX).
         */
        /**
         * Batch 11: search-row price backing. One token
         * priced above 100x the backing pool's whole
         * liquidity cannot be a real market price (broken
         * or inverted reserves); the row stays listed with
         * price/change hidden. Unknown liquidity keeps the
         * price (no evidence either way).
         */
        fun searchPriceBacked(
            priceUsd: BigDecimal?,
            liquidityUsd: BigDecimal?,
        ): Boolean {
            if (priceUsd == null) return false
            if (liquidityUsd == null || liquidityUsd.signum() <= 0) return true
            return priceUsd <= liquidityUsd.multiply(BigDecimal(100))
        }

        /**
         * Batch 11: a 24h change beyond +/-100,000% (1000x)
         * is a broken-pool artefact (live wojakwifhat
         * +6,401,130.00% in WIF search), not a market move;
         * hide the change, keep price and row.
         */
        fun searchChangeSane(changeH24: BigDecimal?): BigDecimal? =
            changeH24?.takeIf { it.abs() <= BigDecimal(100_000) }

        fun parseSearchResults(
            root: JsonElement,
            nowMillis: Long = System.currentTimeMillis(),
            query: String = "",
        ): List<MarketTokenCandidate> {
            val pairs = (root as? kotlinx.serialization.json.JsonObject)?.get("pairs") as? kotlinx.serialization.json.JsonArray ?: return emptyList()
            data class Backing(
                val score: BigDecimal,
                val liquidity: BigDecimal,
                val candidate: MarketTokenCandidate,
            )
            val best = LinkedHashMap<String, Backing>()
            val images = mutableMapOf<String, Pair<BigDecimal, String>>()
            for (el in pairs) {
                val pair = runCatching { el.jsonObject }.getOrNull() ?: continue
                val chainId = pair["chainId"]?.jsonPrimitive?.content
                    ?.let { SEARCH_CHAIN_ID_BY_DEX[it] } ?: continue
                val pairPriceUsd = bd(pair["priceUsd"]?.jsonPrimitive?.content)
                    ?.takeIf { it.signum() > 0 }
                // DL-139: as in parseStats — missing liquidity is
                // null on the candidate; the local ranking value
                // treats unknown as zero-depth.
                val liquidityUsd = pair["liquidity"]?.jsonObject?.get("usd")
                    ?.jsonPrimitive?.content?.let { bd(it) }
                val liquidity = liquidityUsd ?: BigDecimal.ZERO
                val changeH24 = bd(
                    pair["priceChange"]?.jsonObject?.get("h24")?.jsonPrimitive?.content,
                )
                // B9D-01: the pair's own activity — volume, trade
                // count, age — the evidence its claimed
                // liquidity is real (searchRankScore).
                val volumeUsdH24 = bd(
                    pair["volume"]?.jsonObject?.get("h24")?.jsonPrimitive?.content,
                )?.takeIf { it.signum() >= 0 }
                val txnsH24 = pair["txns"]?.jsonObject?.get("h24")?.jsonObject
                val buysH24 = txnsH24?.get("buys")?.jsonPrimitive?.content?.toIntOrNull()
                val sellsH24 = txnsH24?.get("sells")?.jsonPrimitive?.content?.toIntOrNull()
                val tradesH24 = if (buysH24 != null && sellsH24 != null) {
                    buysH24 + sellsH24
                } else {
                    null
                }
                val pairCreatedAtMillis = pair["pairCreatedAt"]
                    ?.jsonPrimitive?.content?.toLongOrNull()
                val score = searchRankScore(
                    liquidity, volumeUsdH24, tradesH24, pairCreatedAtMillis, nowMillis,
                )
                // RP2-3: the pair's info image belongs to its
                // BASE token — track it per base token (best-
                // backed base-side pair carrying one wins,
                // B9D-01: a fake pool's art must not dress the
                // real token), merged into the candidates.
                val baseAddrForImage = pair["baseToken"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content?.let { searchContract(chainId, it) }
                val pairImage = pair["info"]?.jsonObject?.get("imageUrl")
                    ?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                if (baseAddrForImage != null && pairImage != null) {
                    val imageKey = "$chainId:$baseAddrForImage"
                    val existing = images[imageKey]
                    if (existing == null || score > existing.first) {
                        images[imageKey] = score to pairImage
                    }
                }
                for (side in listOf("baseToken", "quoteToken")) {
                    val token = pair[side]?.jsonObject ?: continue
                    val rawAddress = token["address"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() } ?: continue
                    // Solana mint case preserved; EVM lowercased.
                    val address = searchContract(chainId, rawAddress)
                    val symbol = token["symbol"]?.jsonPrimitive?.content
                        ?.let { SearchQuery.normalizeSymbol(it) }
                        // Batch 5: spam symbols run to hundreds
                        // of chars (live pepee list) and break
                        // rows; no real ticker exceeds this.
                        ?.takeIf { it.isNotBlank() && it.length <= 24 }
                        ?: continue
                    // Batch 5: pseudo-native placeholders
                    // (0xeeee…/0x000…) are not addable tokens —
                    // live ETH search topped Market with one.
                    if (isPseudoNativeAddress(address)) continue
                    val name = token["name"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() } ?: symbol
                    val isBase = side == "baseToken"
                    val price = if (isBase) {
                        pairPriceUsd
                    } else if (pairPriceUsd != null) {
                        val priceNative = bd(pair["priceNative"]?.jsonPrimitive?.content)
                        if (priceNative == null || priceNative.signum() <= 0) {
                            null
                        } else {
                            pairPriceUsd.divide(
                                priceNative,
                                java.math.MathContext(18, java.math.RoundingMode.HALF_UP),
                            )
                        }
                    } else {
                        null
                    }
                    // Batch 11: a pool whose unit price exceeds
                    // 100x its whole liquidity is broken/
                    // inverted (live Celo Wrapped Bitcoin:
                    // $90,474,542.78 on $449,803 liquidity,
                    // +218% shown in Market matches). Hide
                    // price + change, keep the row listed.
                    val backed = searchPriceBacked(price, liquidityUsd)
                    val candidate = MarketTokenCandidate(
                        chainId = chainId,
                        contract = address,
                        symbol = symbol,
                        name = name,
                        priceUsd = price.takeIf { backed },
                        changeH24 = if (isBase && backed) searchChangeSane(changeH24) else null,
                        liquidityUsd = liquidityUsd,
                        volumeUsdH24 = volumeUsdH24,
                        pairCreatedAtMillis = pairCreatedAtMillis,
                        tradesH24 = tradesH24,
                    )
                    val key = "$chainId:$address"
                    val existing = best[key]
                    if (existing == null || score > existing.score ||
                        (score.compareTo(existing.score) == 0 &&
                            liquidity > existing.liquidity)
                    ) {
                        best[key] = Backing(score, liquidity, candidate)
                    }
                }
            }
            return best.values.sortedWith(
                compareBy<Backing> {
                    SearchQuery.relevanceTier(
                        it.candidate.symbol, it.candidate.name, query,
                    )
                }
                    .thenByDescending { it.score }
                    .thenByDescending { it.liquidity }
                    .thenBy { it.candidate.symbol.lowercase() }
                    .thenBy { it.candidate.contract },
            ).map { backing ->
                val candidate = backing.candidate
                candidate.copy(
                    imageUrl = images["${candidate.chainId}:${candidate.contract}"]?.second,
                )
            }
        }

        /**
         * PEPE search fix: pure parse of a GeckoTerminal
         * `search/pools` payload (`{"data": [...]}`) into the
         * same candidates [parseSearchResults] yields — the
         * fallback leg when DexScreener search answers empty
         * or throws. Live-probed shape (18 Dec 2026): no
         * `included` block; each pool's attributes carry
         * name ("PEPE / WETH", fee-suffixed "PEPE / WETH
         * 0.3%"), base/quote USD prices, reserve, h24 volume,
         * transactions and pool_created_at, and relationships
         * carry token ids "{network}_{address}". Canonical
         * PEPE is GT's own first pool for "PEPE" where
         * DexScreener buries it under clones; the relevance
         * tier + backed score here keep it first either way.
         * Both pool sides become candidates (the Dex parse
         * rule), deduped by chain + address keeping the
         * best-backed pool; price change is base-side only.
         * A pool whose name cannot yield both symbols is
         * dropped, never guessed at. When an `included`
         * token block IS present its symbol/name/address/
         * image win over the pool-name derivation. Solana
         * pools map to the -2 sentinel, mint case preserved.
         */
        fun parseGtSearchPools(
            root: JsonElement,
            nowMillis: Long = System.currentTimeMillis(),
            query: String = "",
        ): List<MarketTokenCandidate> {
            val data = runCatching { root.jsonObject["data"]?.jsonArray }
                .getOrNull() ?: return emptyList()
            val includedTokens = runCatching {
                root.jsonObject["included"]?.jsonArray
            }.getOrNull()
                ?.filter {
                    runCatching { it.jsonObject["type"]?.jsonPrimitive?.content }
                        .getOrNull() == "token"
                }
                ?.associateBy {
                    runCatching { it.jsonObject["id"]?.jsonPrimitive?.content }
                        .getOrNull()
                }
                ?: emptyMap()
            data class Backing(
                val score: BigDecimal,
                val liquidity: BigDecimal,
                val candidate: MarketTokenCandidate,
            )
            val best = LinkedHashMap<String, Backing>()
            for (el in data) {
                val pool = runCatching { el.jsonObject }.getOrNull() ?: continue
                val attributes = pool["attributes"]?.jsonObject ?: continue
                val relationships = pool["relationships"]?.jsonObject ?: continue
                val nameParts = attributes["name"]?.jsonPrimitive?.content
                    ?.split(" / ")?.map { it.trim() }
                    ?.takeIf { it.size == 2 && it.all { part -> part.isNotEmpty() } }
                    ?: continue
                val reserveUsd = bd(
                    attributes["reserve_in_usd"]?.jsonPrimitive?.content,
                )
                val reserve = reserveUsd ?: BigDecimal.ZERO
                val volumeUsdH24 = bd(
                    attributes["volume_usd"]?.jsonObject?.get("h24")
                        ?.jsonPrimitive?.content,
                )?.takeIf { it.signum() >= 0 }
                val txnsH24 = attributes["transactions"]?.jsonObject
                    ?.get("h24")?.jsonObject
                val buysH24 = txnsH24?.get("buys")?.jsonPrimitive?.content
                    ?.toIntOrNull()
                val sellsH24 = txnsH24?.get("sells")?.jsonPrimitive?.content
                    ?.toIntOrNull()
                val tradesH24 = if (buysH24 != null && sellsH24 != null) {
                    buysH24 + sellsH24
                } else {
                    null
                }
                val pairCreatedAtMillis =
                    attributes["pool_created_at"]?.jsonPrimitive?.content
                        ?.let {
                            runCatching {
                                java.time.Instant.parse(it).toEpochMilli()
                            }.getOrNull()
                        }
                val score = searchRankScore(
                    reserve, volumeUsdH24, tradesH24,
                    pairCreatedAtMillis, nowMillis,
                )
                val changeH24 = bd(
                    attributes["price_change_percentage"]?.jsonObject
                        ?.get("h24")?.jsonPrimitive?.content,
                )
                // (relationship, name index, price field, isBase)
                val sides = listOf(
                    GtSearchSide("base_token", 0, "base_token_price_usd", true),
                    GtSearchSide("quote_token", 1, "quote_token_price_usd", false),
                )
                for (side in sides) {
                    val tokenId = relationships[side.relationship]
                        ?.jsonObject?.get("data")?.jsonObject
                        ?.get("id")?.jsonPrimitive?.content ?: continue
                    val network = tokenId.substringBefore('_', "")
                    val chainId = SEARCH_CHAIN_ID_BY_GT[network] ?: continue
                    val tokenAttrs = includedTokens[tokenId]?.jsonObject
                        ?.get("attributes")?.jsonObject
                    val rawAddress = tokenAttrs?.get("address")
                        ?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() }
                        ?: tokenId.substringAfter('_', "")
                            .takeIf { it.isNotBlank() }
                        ?: continue
                    val address = searchContract(chainId, rawAddress)
                    // Pool names fee-suffix the quote symbol
                    // ("WETH 0.3%"); the symbol is the first
                    // token of that part. An included record's
                    // own symbol wins when present.
                    val symbol = tokenAttrs?.get("symbol")
                        ?.jsonPrimitive?.content
                        ?.let { SearchQuery.normalizeSymbol(it) }
                        ?.takeIf { it.isNotBlank() && it.length <= 24 }
                        ?: SearchQuery.normalizeSymbol(
                            nameParts[side.nameIndex]
                                .substringBefore(' '),
                        ).takeIf { it.isNotBlank() && it.length <= 24 }
                        ?: continue
                    if (isPseudoNativeAddress(address)) continue
                    val name = tokenAttrs?.get("name")
                        ?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() } ?: symbol
                    val gtPrice = bd(
                        attributes[side.priceField]
                            ?.jsonPrimitive?.content,
                    )?.takeIf { it.signum() > 0 }
                    val gtBacked = searchPriceBacked(gtPrice, reserveUsd)
                    val candidate = MarketTokenCandidate(
                        chainId = chainId,
                        contract = address,
                        symbol = symbol,
                        name = name,
                        priceUsd = gtPrice.takeIf { gtBacked },
                        changeH24 = if (side.isBase && gtBacked) searchChangeSane(changeH24) else null,
                        liquidityUsd = reserveUsd,
                        imageUrl = tokenAttrs?.get("image_url")
                            ?.jsonPrimitive?.content
                            ?.takeIf { it.isNotBlank() },
                        volumeUsdH24 = volumeUsdH24,
                        pairCreatedAtMillis = pairCreatedAtMillis,
                        tradesH24 = tradesH24,
                    )
                    val key = "$chainId:$address"
                    val existing = best[key]
                    if (existing == null || score > existing.score ||
                        (score.compareTo(existing.score) == 0 &&
                            reserve > existing.liquidity)
                    ) {
                        best[key] = Backing(score, reserve, candidate)
                    }
                }
            }
            return best.values.sortedWith(
                compareBy<Backing> {
                    SearchQuery.relevanceTier(
                        it.candidate.symbol, it.candidate.name, query,
                    )
                }
                    .thenByDescending { it.score }
                    .thenByDescending { it.liquidity }
                    .thenBy { it.candidate.symbol.lowercase() }
                    .thenBy { it.candidate.contract },
            ).map { it.candidate }
        }

        /** One pool side in [parseGtSearchPools]. */
        private data class GtSearchSide(
            val relationship: String,
            val nameIndex: Int,
            val priceField: String,
            val isBase: Boolean,
        )

        /**
         * B9D-01 HIGH (measured live 17 Dec 2026): search
         * "PEPE" ranked a 3.6-hour-old fake FIRST — claimed
         * liquidity $782M, FDV $1.56B, price 966x the real
         * PEPE — on 1 buy, 0 sells, $0.16 of 24h volume. Raw
         * quoted liquidity is attacker-controlled (seed a pool
         * against your own worthless quote token and the
         * figure is whatever you print); trading activity is
         * the evidence depth is real. The rank score is
         * therefore liquidity CAPPED by activity, then aged:
         *  - volume cap: 20x 24h volume. A pool turning over
         *    5%/day keeps its full depth (real PEPE: $22.5M
         *    deep on $3.99M volume — uncapped); the fake's
         *    $0.16 caps it at $3.20.
         *  - trade-count cap: $100k per 24h trade, so wash
         *    volume printed by two trades cannot buy rank.
         *  - unknown volume: 1% of claimed depth — unproven
         *    activity never outranks proven activity.
         *  - age: a pair under 24h old scores a quarter, under
         *    1h a tenth, unknown age a half. A brand-new
         *    impersonator must out-trade the established token
         *    fourfold to pass it; a genuinely new token with
         *    no established namesake still ranks on its own
         *    activity, just honestly discounted.
         * Demotion, never removal: every candidate stays
         * listed and openable — ranking is not a verdict.
         */
        fun searchRankScore(
            liquidityUsd: BigDecimal,
            volumeUsdH24: BigDecimal?,
            tradesH24: Int?,
            pairCreatedAtMillis: Long?,
            nowMillis: Long,
        ): BigDecimal {
            if (liquidityUsd.signum() <= 0) return BigDecimal.ZERO
            var cap = if (volumeUsdH24 != null) {
                volumeUsdH24.multiply(BigDecimal(20))
            } else {
                liquidityUsd.divide(BigDecimal(100))
            }
            if (tradesH24 != null) {
                cap = cap.min(BigDecimal(tradesH24).multiply(BigDecimal(100_000)))
            }
            val backed = liquidityUsd.min(cap)
            val ageMillis = pairCreatedAtMillis?.let { nowMillis - it }
            val divisor = when {
                ageMillis == null -> BigDecimal(2)
                ageMillis < 3_600_000L -> BigDecimal(10)
                ageMillis < 86_400_000L -> BigDecimal(4)
                else -> BigDecimal.ONE
            }
            return backed.divide(divisor)
        }

        /**
         * Batch 1 pure parse: CoinGecko `/search` coins.
         * Malformed rows skipped; rank/image optional.
         */
        fun parseCoinGeckoSearch(root: JsonElement): List<CoinGeckoSearchCoin> {
            val coins = runCatching {
                root.jsonObject["coins"]?.jsonArray
            }.getOrNull() ?: return emptyList()
            return coins.mapNotNull { el ->
                val coin = runCatching { el.jsonObject }.getOrNull()
                    ?: return@mapNotNull null
                val id = coin["id"]?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val symbol = coin["symbol"]?.jsonPrimitive?.content
                    ?.let { SearchQuery.normalizeSymbol(it) }
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = coin["name"]?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() } ?: symbol
                CoinGeckoSearchCoin(
                    id = id,
                    symbol = symbol,
                    name = name,
                    marketCapRank = coin["market_cap_rank"]
                        ?.jsonPrimitive?.content?.toIntOrNull(),
                    imageUrl = coin["large"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() }
                        ?: coin["thumb"]?.jsonPrimitive?.content
                            ?.takeIf { it.isNotBlank() },
                )
            }
        }

        /**
         * Batch 1 pure parse: a CoinGecko coin detail's
         * `platforms` map → canonical candidates on chains
         * this wallet knows (Solana mint case preserved).
         * Empty platform addresses (native listings) are
         * skipped — a native coin is a local record, not a
         * market candidate.
         */
        fun parseCoinGeckoPlatforms(
            root: JsonElement,
            coin: CoinGeckoSearchCoin,
        ): List<MarketTokenCandidate> {
            val platforms = runCatching {
                root.jsonObject["platforms"]?.jsonObject
            }.getOrNull() ?: return emptyList()
            return platforms.entries.mapNotNull { (platform, addressEl) ->
                val chainId = CoinGeckoPolicy.CHAIN_ID_BY_PLATFORM[platform]
                    ?: return@mapNotNull null
                val raw = runCatching { addressEl.jsonPrimitive.content }
                    .getOrNull()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                MarketTokenCandidate(
                    chainId = chainId,
                    contract = searchContract(chainId, raw),
                    symbol = coin.symbol,
                    name = coin.name,
                    priceUsd = null,
                    changeH24 = null,
                    liquidityUsd = null,
                    imageUrl = coin.imageUrl,
                    canonicalRank = coin.marketCapRank ?: 1,
                )
            }
        }

        /**
         * Batch 1: merge candidates from every search
         * source by (chain, contract/mint). The best-backed
         * copy supplies price/liquidity; missing fields fill
         * from any copy; canonical rank sticks. Ranking:
         * relevance tier, canonical first inside the tier,
         * then backed-activity score (B9D-01), liquidity.
         */
        fun mergeSearchCandidates(
            candidates: List<MarketTokenCandidate>,
            query: String,
            nowMillis: Long,
            identity: CanonicalIdentity? = null,
        ): List<MarketTokenCandidate> {
            fun score(c: MarketTokenCandidate): BigDecimal =
                searchRankScore(
                    c.liquidityUsd ?: BigDecimal.ZERO,
                    c.volumeUsdH24, c.tradesH24,
                    c.pairCreatedAtMillis, nowMillis,
                )
            val byKey = LinkedHashMap<String, MarketTokenCandidate>()
            for (raw in candidates) {
                if (isPseudoNativeAddress(raw.contract)) continue
                // BH-304: bidi-spoofed market names render
                // as plain text, never reordered.
                val candidate = raw.copy(
                    symbol = SearchQuery.sanitizeDisplay(raw.symbol),
                    name = SearchQuery.sanitizeDisplay(raw.name),
                )
                if (candidate.symbol.isEmpty()) continue
                val key = "${candidate.chainId}:${candidate.contract}"
                val existing = byKey[key]
                byKey[key] = if (existing == null) {
                    candidate
                } else {
                    val better = if (score(candidate) > score(existing)) {
                        candidate
                    } else {
                        existing
                    }
                    val other = if (better === candidate) existing else candidate
                    better.copy(
                        priceUsd = better.priceUsd ?: other.priceUsd,
                        changeH24 = better.changeH24 ?: other.changeH24,
                        liquidityUsd = better.liquidityUsd ?: other.liquidityUsd,
                        imageUrl = better.imageUrl ?: other.imageUrl,
                        volumeUsdH24 = better.volumeUsdH24 ?: other.volumeUsdH24,
                        pairCreatedAtMillis = better.pairCreatedAtMillis
                            ?: other.pairCreatedAtMillis,
                        tradesH24 = better.tradesH24 ?: other.tradesH24,
                        canonicalRank = listOfNotNull(
                            better.canonicalRank, other.canonicalRank,
                        ).minOrNull(),
                    )
                }
            }
            // BH-304/007: unrelated rows (tier 4 = no textual
            // match: the quote side of a matching pair, or
            // whatever a gibberish/long/partial-address query
            // dragged in) are dropped, not ranked last —
            // "a×100" and "0x123" returned market tokens.
            // Kept at tier 4 only with proven identity:
            // canonical rank, bundled registry, known SPL
            // mint, or a verified canonical contract (WBTC
            // for "bitcoin"). An empty query keeps all
            // (trending-style callers tier everything 4).
            val q = SearchQuery.normalize(query)
            val relevant = if (q.isEmpty()) {
                byKey.values.toList()
            } else {
                byKey.values.filter { c ->
                    // Relevance, not searchTier: an exact-symbol
                    // impersonator demoted to tier 4 stays
                    // listed (demotion, never removal); only
                    // no-textual-match rows drop.
                    SearchQuery.relevanceTier(c.symbol, c.name, query) < 4 ||
                        c.contract.equals(q, ignoreCase = true) ||
                        c.canonicalRank != null ||
                        com.bawa.wallet.tokens.TokenRegistry
                            .find(c.chainId, c.contract) != null ||
                        c.contract in
                        com.bawa.wallet.nonevm.SplTokens.KNOWN_MINTS ||
                        CoinGeckoPolicy.idForEvm(c.chainId, c.contract) != null ||
                        // Identity-symbol wrapper (WBTC for
                        // "bitcoin") is a real match even
                        // with no textual query hit.
                        (identity != null &&
                            (c.symbol.lowercase().contains(
                                identity.symbol.lowercase(),
                            ) || c.name.lowercase().contains(
                                identity.symbol.lowercase(),
                            )))
                }
            }
            return relevant.sortedWith(
                compareBy<MarketTokenCandidate> {
                    searchTier(it, query, identity)
                }
                    .thenBy { it.canonicalRank ?: Int.MAX_VALUE }
                    // BH-513: a priced row beats its priceless
                    // duplicate-grade twin at equal tier/rank.
                    .thenBy { it.priceUsd == null }
                    .thenByDescending { score(it) }
                    .thenByDescending { it.liquidityUsd ?: BigDecimal.ZERO }
                    .thenBy { it.symbol.lowercase() }
                    .thenBy { it.contract },
            )
        }

        /**
         * Batch 5 ranking tier (live matrix 19 Dec: symbol
         * 47/47 first, name 2/6, typo 0/6, mint paste 5/7):
         *  - a pasted contract/mint itself is always first
         *    (the quote side of its deepest pool — SOL for
         *    a WIF mint paste — outscored it before);
         *  - a canonical candidate matching the resolved
         *    identity is tier 0 even when the query was the
         *    coin NAME and its symbol differs (SPX6900 ->
         *    SPX, dogwifhat -> WIF) or a typo of either;
         *  - impersonators demote, never vanish: a token
         *    whose SYMBOL is the canonical NAME (BITCOIN,
         *    ETHEREUM, SOLANA clones) or the typo itself,
         *    and exact-symbol clones of a top-100 coin with
         *    no canonical platform here (fake BTC/APT mints
         *    claiming $0.6-4.8B), rank below real matches.
         */
        fun searchTier(
            candidate: MarketTokenCandidate,
            query: String,
            identity: CanonicalIdentity?,
        ): Int {
            val q = SearchQuery.normalize(query)
            if (candidate.contract == q ||
                candidate.contract.equals(q, ignoreCase = true) &&
                q.startsWith("0x")
            ) {
                return -1
            }
            val base = SearchQuery.relevanceTier(
                candidate.symbol, candidate.name, query,
            )
            if (identity == null) return base
            val symbol = candidate.symbol.lowercase()
            val name = candidate.name.trim().lowercase()
            val idSymbol = identity.symbol.lowercase()
            val idName = identity.name.trim().lowercase()
            val isIdentity = symbol == idSymbol || name == idName
            if (candidate.canonicalRank != null && isIdentity) return 0
            if (candidate.canonicalRank != null) return base
            // Known identity (bundled registry / known SPL
            // mint, e.g. wSOL) never demotes: it is the
            // real asset, not an impersonator.
            if (com.bawa.wallet.tokens.TokenRegistry.find(
                    candidate.chainId, candidate.contract,
                ) != null ||
                candidate.contract in
                com.bawa.wallet.nonevm.SplTokens.KNOWN_MINTS ||
                // Verified canonical contract (PEPE/LINK/…)
                // is identity by address, not by claim: when
                // the CoinGecko leg fails and only the lexicon
                // identity remains, it must not demote itself
                // below a PEPE2.0 prefix clone (full-suite
                // regression, 19 Dec).
                CoinGeckoPolicy.idForEvm(
                    candidate.chainId, candidate.contract,
                ) != null
            ) {
                return base
            }
            // LP tokens (SOL-USDC) are not the asset.
            if ('-' in candidate.symbol || '/' in candidate.symbol) {
                return maxOf(base, 3)
            }
            // A prefix match (ADAPAD) must not beat the
            // exact-symbol candidates it prefixes.
            if (base == 1 && symbol != idSymbol) {
                return maxOf(base, 2)
            }
            if (symbol == idName && symbol != idSymbol) {
                return maxOf(base, 4)
            }
            if (base == 0 && !isIdentity) return maxOf(base, 2)
            // Exact-symbol impersonator of a top coin with
            // no canonical platform listing: below every
            // textual match (score alone crowned the fake
            // APT mint even trade-capped). Legitimate
            // same-symbol listings are in CoinGecko's
            // platform map and carry canonicalRank, so
            // they never reach this branch.
            if (symbol == idSymbol && name == idName &&
                (identity.rank ?: Int.MAX_VALUE) <= 100
            ) {
                // Tier 4 only for the wash pattern (huge
                // claimed liquidity, almost no trades). An
                // actively traded exact match may BE the
                // canonical listing whose CoinGecko leg
                // failed; tier 2 + trade-capped score decides.
                val trades = candidate.tradesH24
                return if (trades != null && trades < 100) {
                    maxOf(base, 4)
                } else {
                    maxOf(base, 2)
                }
            }
            if (symbol == idSymbol &&
                (identity.rank ?: Int.MAX_VALUE) <= 100
            ) {
                return maxOf(base, 2)
            }
            return base
        }

        /**
         * G27 pure parse: a GeckoTerminal `trending_pools`
         * payload (fetched with `include=base_token,network`) →
         * pool rows. A pool is kept only when its network maps
         * to a chain this wallet knows AND its base token
         * resolves through the payload's own `included` block —
         * an unresolved pool is dropped, never guessed at.
         * Capped at 10 (GPT-05 §4's v1 preview choice).
         */
        fun parseTrendingPools(root: JsonElement): List<TrendingPool> {
            val obj = root.jsonObject
            val includedTokens = obj["included"]?.jsonArray
                ?.filter {
                    runCatching { it.jsonObject["type"]?.jsonPrimitive?.content }
                        .getOrNull() == "token"
                }
                ?.associateBy {
                    runCatching { it.jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
                }
                ?: emptyMap()
            val data = obj["data"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
            return data.mapNotNull { el ->
                val pool = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val relationships = pool["relationships"]?.jsonObject ?: return@mapNotNull null
                val networkId = relationships["network"]?.jsonObject
                    ?.get("data")?.jsonObject?.get("id")?.jsonPrimitive?.content
                    ?: return@mapNotNull null
                val chainId = CHAIN_ID_BY_GT[networkId] ?: return@mapNotNull null
                val baseId = relationships["base_token"]?.jsonObject
                    ?.get("data")?.jsonObject?.get("id")?.jsonPrimitive?.content
                    ?: return@mapNotNull null
                val tokenAttrs = includedTokens[baseId]?.jsonObject
                    ?.get("attributes")?.jsonObject ?: return@mapNotNull null
                val address = tokenAttrs["address"]?.jsonPrimitive?.content
                    ?.lowercase() ?: return@mapNotNull null
                val symbol = tokenAttrs["symbol"]?.jsonPrimitive?.content
                    ?: return@mapNotNull null
                val name = tokenAttrs["name"]?.jsonPrimitive?.content ?: symbol
                val attributes = pool["attributes"]?.jsonObject
                TrendingPool(
                    chainId = chainId,
                    poolName = attributes?.get("name")?.jsonPrimitive?.content
                        ?: "$symbol pool",
                    baseContract = address,
                    baseSymbol = symbol,
                    baseName = name,
                    priceUsd = bd(
                        attributes?.get("base_token_price_usd")?.jsonPrimitive?.content,
                    ),
                    // RP2-3: the token record's own image, when
                    // GT carries one.
                    imageUrl = tokenAttrs["image_url"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() },
                    // QA-001: the pool's own address, the row
                    // identity — never the base token's.
                    poolAddress = attributes?.get("address")?.jsonPrimitive?.content
                        ?.lowercase()?.takeIf { it.isNotBlank() },
                )
            }.take(10)
        }

        private val json = Json { ignoreUnknownKeys = true }
        // Batch 1: shorter timeouts — 4s connect / 6s read
        // (16s call ceiling, was 70s). Per-leg budgets below
        // bound each tier tighter still.
        private val http = com.bawa.wallet.net.HouseHttp.client(4, 6)

        private suspend fun defaultGetElement(url: String): JsonElement =
            fetchJsonElement(http, url)

        /**
         * The one market-read fetch shape (typed HTTP failure,
         * capped body), parameterised by client so contract
         * tests can drive the real request/response handling
         * against a MockWebServer instead of re-implementing
         * it in the test.
         */
        internal suspend fun fetchJsonElement(
            client: okhttp3.OkHttpClient,
            url: String,
        ): JsonElement = withContext(Dispatchers.IO) {
            val request = com.bawa.wallet.net.MarketHttp.request(url)
            client.newCall(request).execute().use { response ->
                com.bawa.wallet.net.MarketHttp.ensureSuccess(
                    response.code, response.header("Retry-After"), url,
                    System.currentTimeMillis(),
                )
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                ) ?: throw IllegalStateException("empty response")
                json.parseToJsonElement(text)
            }
        }

        // RETEST10H exchange tier: dedicated short-timeout
        // client (4s connect/read + 4s call) built from the
        // house client so cert pins + no-cookie jar carry
        // over — HouseHttp's shared defaults stay untouched
        // for its other callers.
        private val exchangeHttp = com.bawa.wallet.net.HouseHttp.client(4, 4)
            .newBuilder()
            .callTimeout(EXCHANGE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            .build()

        private suspend fun defaultExchangeGetElement(url: String): JsonElement =
            withContext(Dispatchers.IO) {
                val request = com.bawa.wallet.net.MarketHttp.request(url)
                exchangeHttp.newCall(request).execute().use { response ->
                    com.bawa.wallet.net.MarketHttp.ensureSuccess(
                        response.code, response.header("Retry-After"), url,
                        System.currentTimeMillis(),
                    )
                    val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                        response.body,
                        com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                    )
                        ?: throw IllegalStateException("empty response")
                    json.parseToJsonElement(text)
                }
            }
    }

    /** The token contract whose pairs price this asset (wrapped native for natives). */
    private fun pricedContract(chain: Chain, contract: String?): String? =
        contract ?: PriceService.wrappedNative(chain.chainId)

    /** Batch 1: a leg skipped by the keyless budget (host
     *  cooling down / pacing saturated / LOW shed). The
     *  caller falls to another tier/source; this is never
     *  shown to the user as-is. */
    internal class BudgetSkippedException(host: KeylessHost) :
        Exception("keyless budget: $host cooling down")

    /**
     * Batch 1: one budgeted, leg-timed keyless read. The
     * budget paces/cools the host globally; the leg timeout
     * bounds a hung host so the next candidate/tier gets
     * its turn. Success/failure feed the budget (429 cools
     * the host for every later leg in the process).
     */
    private suspend fun budgetedGet(
        host: KeylessHost,
        url: String,
        priority: KeylessPriority = KeylessPriority.HIGH,
        timeoutMillis: Long = READ_LEG_TIMEOUT_MILLIS,
    ): JsonElement {
        if (!budget.acquire(host, priority)) {
            throw BudgetSkippedException(host)
        }
        return try {
            val root = withTimeoutOrNull(timeoutMillis) { getElement(url) }
                ?: throw java.net.SocketTimeoutException(
                    "leg timeout ${timeoutMillis}ms",
                )
            budget.recordSuccess(host)
            root
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            budget.recordFailure(host, e)
            throw e
        }
    }

    /** Host for a market URL (budget keying). */
    private fun hostFor(url: String): KeylessHost = when {
        "geckoterminal" in url -> KeylessHost.GECKOTERMINAL
        "coingecko" in url -> KeylessHost.COINGECKO
        else -> KeylessHost.DEXSCREENER
    }

    suspend fun fetchStats(
        chain: Chain,
        contract: String?,
        priority: KeylessPriority = KeylessPriority.HIGH,
    ): PairStats? {
        // Noob hunt (15 Dec 2026): a native asset with no
        // wrapped contract on its chain previously returned
        // null here — "No reliable price" for ETH on
        // Abstract/Ink/Unichain/Robinhood, BNB on opBNB,
        // and the stable natives. Same-asset reference
        // stats (price, change, chart pool on the reference
        // chain) and the $1 stable-native price close it.
        if (contract == null && PriceService.wrappedNative(chain.chainId) == null) {
            if (PriceService.isStableNative(chain)) {
                return PairStats(
                    pairAddress = "",
                    chartPairAddress = null,
                    dexId = "stable-native",
                    priceUsd = BigDecimal.ONE,
                    changeH24 = null,
                    changeH6 = null,
                    changeH1 = null,
                    volumeH24 = null,
                    liquidityUsd = null,
                    marketCap = null,
                    fdv = null,
                )
            }
            PriceService.nativeReference(chain)?.let { (refChainId, refContract) ->
                val refChain = Chain.byIdOrNull(refChainId) ?: return null
                return fetchStats(refChain, refContract)
                    ?.copy(chartChainId = refChainId)
            }
            return null
        }
        val dexChain = dexChain(chain.chainId)
            ?: return nativeSpotStats(chain, contract)
        val token = pricedContract(chain, contract) ?: return null
        // Price resilience (15 Dec 2026): the GeckoTerminal
        // fallback now runs on a DexScreener THROW as well
        // as answered-empty. Before, a 429/403/timeout
        // escaped fetchStats and the token page showed
        // FAILED even though GT carried the pool — the
        // fallback was unreachable in exactly the failure
        // class it exists for. FAILED stays distinct from
        // NO_DATA: when GT also has nothing, the original
        // DexScreener failure is rethrown, never flattened
        // to an honest-looking null.
        var dexFailure: Exception? = null
        val root = try {
            budgetedGet(KeylessHost.DEXSCREENER, "https://api.dexscreener.com/token-pairs/v1/$dexChain/$token", priority)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dexFailure = e
            lastStatsFailure = e.message ?: e.javaClass.simpleName
            null
        }
        if (root != null) {
            lastStatsFailure = null
            parsePairStats(root.jsonArray, chain.chainId, token)?.let { return it }
        }
        // RP2-6: DexScreener answered but has no pair for this
        // token on this chain (the Gnosis registry tokens —
        // measured: no pairs on any DexScreener endpoint), or
        // it failed outright (above). GeckoTerminal carries
        // those pools, and its pool also gives the token page
        // a chart pool and G30 a daily-closes source.
        val network = gtNetwork(chain.chainId)
        if (network == null) {
            dexFailure?.let { throw it }
            return null
        }
        val gtRoot = runCatching {
            budgetedGet(
                KeylessHost.GECKOTERMINAL,
                "https://api.geckoterminal.com/api/v2/networks/$network" +
                    "/tokens/${token.lowercase()}/pools",
                priority,
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val gtStats = gtRoot?.let { parseGtPoolStats(it, chain.chainId, token) }
        if (gtStats != null) return gtStats
        nativeSpotStats(chain, contract)?.let { return it }
        dexFailure?.let { throw it }
        return null
    }

    /**
     * DEEPTEST D: market stats for one Solana mint — custom
     * SPL and pump.fun tokens included, not only bundled
     * mints. DexScreener first (the same keyless tokens route
     * the SPL holdings price already uses; its pairs array
     * feeds [parseSolanaPairStats]'s liquidity-aware
     * selection), GeckoTerminal token pools as the fallback
     * when DexScreener has no pair or throws — the
     * [fetchStats] discipline, FAILED kept distinct from
     * NO_DATA. A mint neither source pools (a pump.fun
     * bonding-curve token before any indexed pool) answers
     * null: the page shows its honest no-price state, never
     * a fabricated figure.
     */
    suspend fun fetchSolanaStats(mint: String): PairStats? {
        var dexFailure: Exception? = null
        val root = try {
            budgetedGet(KeylessHost.DEXSCREENER, "https://api.dexscreener.com/latest/dex/tokens/$mint")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dexFailure = e
            lastStatsFailure = e.message ?: e.javaClass.simpleName
            null
        }
        if (root != null) {
            lastStatsFailure = null
            val pairs = runCatching {
                root.jsonObject["pairs"]?.jsonArray
            }.getOrNull()
            if (pairs != null) {
                parseSolanaPairStats(pairs, mint)?.let { return it }
            }
        }
        val gtRoot = runCatching {
            budgetedGet(
                KeylessHost.GECKOTERMINAL,
                "https://api.geckoterminal.com/api/v2/networks/solana" +
                    "/tokens/$mint/pools",
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val gtStats = gtRoot?.let { parseSolanaGtPoolStats(it, mint) }
        if (gtStats != null) return gtStats
        dexFailure?.let { throw it }
        return null
    }

    /**
     * DEEPTEST D: OHLCV line points + candles for a Solana
     * pool (the chart pool [fetchSolanaStats] selected), one
     * GeckoTerminal response, the shared single-retry
     * discipline — the SPL twin of [fetchChartData].
     */
    suspend fun fetchSolanaChartData(
        pairAddress: String,
        range: ChartRange,
        referenceUsd: BigDecimal? = null,
        sideHint: String? = null,
        mint: String? = null,
    ): Pair<List<ChartPoint>, List<Candle>> = fetchSolanaChartData(
        listOf(ChartPoolCandidate(pairAddress, sideHint ?: "base")),
        range, referenceUsd, mint,
    )

    /**
     * Batch 1: the Solana chart walk — ranked pool
     * candidates (either side), then the CoinGecko id
     * rescue for a known mint. Reachable with NO pool at
     * all (empty candidate list): a known mint still
     * charts from CoinGecko instead of dead-ending.
     */
    suspend fun fetchSolanaChartData(
        pools: List<ChartPoolCandidate>,
        range: ChartRange,
        referenceUsd: BigDecimal? = null,
        mint: String? = null,
        pairCreatedAtMillis: Long? = null,
    ): Pair<List<ChartPoint>, List<Candle>> {
        // Mega token-chart: a young (pump.fun) pool charts
        // at trade-time minute granularity first.
        val youngAggregate = YoungTokenChartPolicy.firstAggregate(
            pairCreatedAtMillis, range, nowMillis(),
        )
        if (youngAggregate != null && pools.isNotEmpty()) {
            val young = walkChartPools(
                "solana", pools, range, referenceUsd,
                timeframe = "minute", aggregate = youngAggregate, limit = 96,
            )
            young.data?.let { return it }
            if (young.tooNew) throw ChartTooNewException()
        }
        val walked = walkChartPools("solana", pools, range, referenceUsd)
        walked.data?.let { return it }
        val cgId = mint?.let { CoinGeckoPolicy.idForSolanaMint(it) }
        if (cgId != null) {
            val cg = fetchCoinGeckoById(cgId, range)
            if (cg.size >= 2 && seriesConsistent(cg, referenceUsd)) {
                return cg to emptyList()
            }
        }
        walked.failure?.let { throw it }
        if (walked.tooNew) throw ChartTooNewException()
        return emptyList<ChartPoint>() to emptyList()
    }

    /**
     * Public-exchange OHLCV series for an allowlisted
     * identity (RETEST10H tier, batch 14 failover): walks
     * the asset's verified venues in health order — static
     * priority, demoted venues last, cooled-down venues and
     * pairs skipped — until one series passes
     * [ExchangeChartPolicy]'s sanity gates. No keys, no
     * account, no user action: a rate-limited (429/418),
     * quota-exhausted (402/envelope), geo-blocked (451/403),
     * failing (5xx/network/timeout) or bad-data venue cools
     * down per [VenueFailoverPolicy] and the next venue
     * serves in the same load. Null when [symbols] is null
     * (no tier for this identity), every venue is
     * cooling/failed, or the walk budget is spent; the
     * caller then runs the existing GT -> CoinGecko ->
     * checkpoints path unchanged. No same-venue retry
     * within a load: failover is the retry.
     *
     * [referenceUsd] is the provisional page price (the row
     * price at launch): when known, a venue series whose
     * last close is outside +/-10% of it falls through to
     * the next venue. When unknown, structure/freshness
     * gates still run and the result is returned HELD — the
     * caller must validate it against the stats price via
     * [ExchangeChartPolicy.publishable] before publishing,
     * and discard it if no reference ever lands. A series
     * is never published unchecked.
     */
    suspend fun fetchExchangeChartData(
        symbols: ExchangeSymbols?,
        range: ChartRange,
        referenceUsd: BigDecimal? = null,
    ): ExchangeChartResult? {
        if (symbols == null) return null
        val fetcher = exchangeGetElement ?: ::defaultExchangeGetElement
        val ordered = venueHealth.ordered(symbols.venues, nowMillis())

        // Cache pass first: any venue's fresh, still-valid
        // series beats a network call to a higher-priority
        // venue (range flips / 45s live refresh cost zero
        // network and zero rate-limit budget).
        for (venue in ordered) {
            val symbol = symbols.symbolFor(venue) ?: continue
            val now = nowMillis()
            if (venueHealth.isCooledDown(venue, symbol, now)) continue
            val interval = ExchangeChartPolicy.intervalSeconds(venue, range)
            exchangeCache["exch:$venue:$symbol:$range"]?.let { (at, cached) ->
                // Cache hits re-validate: freshness and the
                // reference may have moved since the fetch.
                // B7-04: future stamp (clock moved back) is
                // stale, never fresh-forever (ChangeCache rule).
                if (ChangeCache.isFresh(at, now, OHLCV_CACHE_MILLIS) &&
                    ExchangeChartPolicy.rejectionReason(
                        cached.candles, interval, now / 1000, referenceUsd,
                    ) == null
                ) {
                    lastExchangeFailure = null
                    return cached
                }
            }
        }

        var lastFailure: String? = null
        val walkStartedNanos = System.nanoTime()
        for (venue in ordered) {
            val symbol = symbols.symbolFor(venue) ?: continue
            val now = nowMillis()
            if (venueHealth.isCooledDown(venue, symbol, now)) {
                lastFailure = "$venue cooling down (session health)"
                continue
            }
            val elapsedMillis =
                (System.nanoTime() - walkStartedNanos) / 1_000_000
            val remainingMillis = exchangeBudgetMillis - elapsedMillis
            if (remainingMillis < EXCHANGE_MIN_LEG_MILLIS) {
                lastFailure = "$venue walk budget spent " +
                    "(${exchangeBudgetMillis}ms)"
                break
            }
            // Pacing: respect the venue's minimum call gap
            // (keyless public limits, Kraken tightest) by
            // waiting inside the budget, never by bursting.
            val pacingWait = venueHealth.pacingWaitMillis(
                venue, now, venue.minCallGapMillis,
            )
            if (pacingWait > 0) {
                if (pacingWait >= remainingMillis) {
                    lastFailure = "$venue pacing wait over budget"
                    continue
                }
                kotlinx.coroutines.delay(pacingWait)
            }
            val interval = ExchangeChartPolicy.intervalSeconds(venue, range)
            val url = ExchangeChartPolicy.urlFor(
                venue, symbol, range, nowMillis() / 1000,
            )
            val legTimeoutMillis = minOf(
                exchangeTimeoutMillis,
                maxOf(
                    EXCHANGE_MIN_LEG_MILLIS,
                    exchangeBudgetMillis -
                        (System.nanoTime() - walkStartedNanos) / 1_000_000,
                ),
            )
            venueHealth.recordCall(venue, nowMillis())
            val legStartedNanos = System.nanoTime()
            val root = try {
                withTimeoutOrNull(legTimeoutMillis) { fetcher(url) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val kind = VenueFailoverPolicy.classify(e)
                venueHealth.recordFailure(
                    venue, symbol, kind, nowMillis(),
                    retryAfterMillis = (e as?
                        com.bawa.wallet.net.HttpStatusException)
                        ?.retryAfterMillis,
                )
                lastFailure = "$venue $kind ${e.message ?: e.javaClass.simpleName}"
                continue
            }
            if (root == null) {
                venueHealth.recordFailure(
                    venue, symbol, VenueFailureKind.TIMEOUT, nowMillis(),
                )
                lastFailure = "$venue TIMEOUT after ${legTimeoutMillis}ms"
                continue
            }
            val candles = try {
                ExchangeChartPolicy.parse(venue, root)
                    .takeLast(ExchangeChartPolicy.candleCount(venue, range))
            } catch (e: VenueEnvelopeException) {
                venueHealth.recordFailure(
                    venue, symbol, e.kind, nowMillis(),
                )
                lastFailure = "$venue ${e.kind} ${e.venueCode}"
                continue
            }
            if (candles.isEmpty()) {
                venueHealth.recordFailure(
                    venue, symbol, VenueFailureKind.EMPTY, nowMillis(),
                )
                lastFailure = "$venue EMPTY no candles"
                continue
            }
            val rejection = ExchangeChartPolicy.rejectionReason(
                candles, interval, nowMillis() / 1000, referenceUsd,
            )
            if (rejection != null) {
                // Empty/failed/sanity-failed is never cached;
                // the pair cools down briefly, the venue keeps
                // serving other assets.
                venueHealth.recordFailure(
                    venue, symbol, VenueFailureKind.SANITY, nowMillis(),
                )
                lastFailure = "$venue SANITY $rejection"
                continue
            }
            val latencyMillis =
                (System.nanoTime() - legStartedNanos) / 1_000_000
            venueHealth.recordSuccess(
                venue, symbol, nowMillis(), latencyMillis,
            )
            val result = ExchangeChartResult(
                points = candles.map { ChartPoint(it.epochSeconds, it.close) },
                candles = candles,
                venue = venue,
                intervalSeconds = interval,
            )
            exchangeCache["exch:$venue:$symbol:$range"] = nowMillis() to result
            lastExchangeFailure = null
            return result
        }
        lastExchangeFailure = lastFailure
        return null
    }

    /** LAUNCH: MON/HYPE/OKB native spot stats when no
     *  DEX pair source prices them (X Layer has neither
     *  DexScreener nor GeckoTerminal coverage here).
     *  Continuation SA-08: Fantom/Berachain are legacy
     *  history only — no spot leg is offered for them. */
    private suspend fun nativeSpotStats(chain: Chain, contract: String?): PairStats? {
        if (contract != null) return null
        val price = when (chain.chainId) {
            143L, 999L -> {
                val pair = if (chain.chainId == 143L) "MONUSDT" else "HYPEUSDT"
                runCatching {
                    PriceService.parseBinanceTicker(
                        getElement(
                            "https://api.binance.com/api/v3/ticker/price?symbol=$pair",
                        ).jsonObject,
                    )
                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            }
            196L -> runCatching {
                PriceService.parseOkxTicker(
                    getElement(
                        "https://www.okx.com/api/v5/market/ticker?instId=OKB-USDT",
                    ).jsonObject,
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                ?: runCatching {
                    PriceService.parseDefiLlamaPrice(
                        getElement(
                            "https://coins.llama.fi/prices/current/coingecko:wrapped-okb",
                        ).jsonObject,
                    )
                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            else -> null
        } ?: return null
        return PairStats(
            pairAddress = "",
            chartPairAddress = null,
            dexId = "spot",
            priceUsd = price,
            changeH24 = null,
            changeH6 = null,
            changeH1 = null,
            volumeH24 = null,
            liquidityUsd = null,
            marketCap = null,
            fdv = null,
        )
    }

    private fun ohlcvUrl(
        network: String,
        pairAddress: String,
        range: ChartRange,
        side: String = "base",
        timeframe: String = range.gtTimeframe,
        aggregate: Int = range.gtAggregate,
        limit: Int = range.gtLimit,
    ): String =
        "https://api.geckoterminal.com/api/v2/networks/$network/pools/$pairAddress" +
            "/ohlcv/$timeframe?aggregate=$aggregate&limit=$limit" +
            "&currency=usd&token=$side"

    /**
     * RETEST8H: one OHLCV fetch with the token-side correction.
     * First side = remembered side for this pool (default GT
     * base). If that series contradicts [referenceUsd] (the
     * page's own price, ChartSeriesSanity's factor-2 band),
     * fetch the other side once; a consistent other side is
     * remembered and returned. If neither is consistent the
     * first series returns untouched — the caller's sanity
     * gate/fallback still owns the verdict, nothing rescaled.
     */
    private suspend fun fetchOhlcvChecked(
        network: String,
        pairAddress: String,
        range: ChartRange,
        referenceUsd: BigDecimal?,
        sideHint: String? = null,
        timeframe: String = range.gtTimeframe,
        aggregate: Int = range.gtAggregate,
        limit: Int = range.gtLimit,
    ): Pair<List<ChartPoint>, List<Candle>> {
        val poolKey = "$network:$pairAddress"
        // Batch 1: remembered side survives process death
        // (persistent store), then the parse-time Dex-side
        // hint, then base.
        val firstSide = ohlcvSideByPool[poolKey]
            ?: chartCacheStore?.getSide(poolKey)
            ?: sideHint?.takeIf { it == "base" || it == "quote" }
            ?: "base"
        fun rememberSide(side: String) {
            ohlcvSideByPool[poolKey] = side
            chartCacheStore?.putSide(poolKey, side)
        }
        suspend fun fetchSide(side: String): Pair<List<ChartPoint>, List<Candle>> {
            val url = ohlcvUrl(
                network, pairAddress, range, side, timeframe, aggregate, limit,
            )
            val now = nowMillis()
            ohlcvCache[url]?.let { (at, data) ->
                if (ChangeCache.isFresh(at, now, OHLCV_CACHE_MILLIS)) return data
            }
            // Batch 1: persistent series cache — a relaunch
            // inside the TTL costs zero keyless budget.
            chartCacheStore?.get(url)?.let { entry ->
                if (ChangeCache.isFresh(entry.atMillis, now, OHLCV_CACHE_MILLIS)) {
                    val data = entry.points to entry.candles
                    ohlcvCache[url] = entry.atMillis to data
                    return data
                }
            }
            val data = getOhlcvWithRetry(url) { parseOhlcv(it) to parseCandles(it) }
            if (data.first.isNotEmpty()) {
                ohlcvCache[url] = now to data
                chartCacheStore?.put(url, now, data.first, data.second)
            }
            return data
        }
        val first = fetchSide(firstSide)
        val closes = first.second.ifEmpty { null }?.map { it.close }
            ?: first.first.map { it.close }
        if (referenceUsd == null || closes.isEmpty() ||
            ChartSeriesSanity.consistentWith(referenceUsd, closes)
        ) {
            return first
        }
        val otherSide = if (firstSide == "base") "quote" else "base"
        // Remember the correction BEFORE fetching: if the other
        // side rate-limits (429), the next load must start from
        // the corrected side (one call), not repeat base+quote.
        rememberSide(otherSide)
        val other = try {
            fetchSide(otherSide)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Batch 1 (audit A): wrong side + second leg
            // rate-limited/budget-skipped must NOT publish
            // the wrong-side series — propagate so the walk
            // falls to the next pool / CoinGecko tier. Other
            // failures keep the first series for the walk's
            // sanity verdict.
            val code = (e as? com.bawa.wallet.net.HttpStatusException)?.code
            if (code == 429 || e is BudgetSkippedException) throw e
            return first
        }
        val otherCloses = other.second.ifEmpty { null }?.map { it.close }
            ?: other.first.map { it.close }
        return if (otherCloses.isNotEmpty() &&
            ChartSeriesSanity.consistentWith(referenceUsd, otherCloses)
        ) {
            other
        } else {
            // Both sides contradict the page price: restore the
            // first side so loads do not flip-flop sides.
            if (otherCloses.isNotEmpty()) rememberSide(firstSide)
            first
        }
    }

    /**
     * F-02: the QA2-003 single-retry discipline, shared by
     * every OHLCV fetch path (it previously lived only in
     * [fetchChartData]). One retry on a thrown fetch; the
     * second failure is recorded on [lastChartFailure] and
     * rethrown. A successful-but-empty reply is NOT retried:
     * the source answered, and the caller's fallback policy
     * decides what an empty series means.
     */
    private suspend fun <T> getOhlcvWithRetry(
        url: String,
        priority: KeylessPriority = KeylessPriority.HIGH,
        parse: (JsonElement) -> T,
    ): T {
        // Batch 1 discipline:
        //  - every attempt is budgeted + leg-timed
        //    (budgetedGet); a budget skip is final for this
        //    leg — the walk/tier fallback owns the page;
        //  - NO retry on a deterministic answer: 404 (pool
        //    does not exist — the Curve composite case),
        //    other 4xx. Retrying those burned the shared
        //    budget to learn the same fact twice;
        //  - one retry on a transient answer (429/408/5xx/
        //    network), after the server's Retry-After
        //    (capped) or the fixed backoff — and the retry
        //    itself must pass the budget, so a 429 that
        //    cooled the host skips straight to the next
        //    tier instead of re-hitting the limiter;
        //  - an answered-empty reply is not retried.
        val host = hostFor(url)
        val root = try {
            budgetedGet(host, url, priority, CHART_LEG_TIMEOUT_MILLIS)
        } catch (first: CancellationException) {
            throw first
        } catch (first: BudgetSkippedException) {
            lastChartFailure = first.message
            throw first
        } catch (first: Exception) {
            val status = first as? com.bawa.wallet.net.HttpStatusException
            if (status != null && !status.isRetryable) {
                lastChartFailure = first.message ?: first.toString()
                throw first
            }
            val retryAfter = status?.retryAfterMillis
            val pause = when {
                retryAfter != null ->
                    minOf(retryAfter, MAX_RETRY_AFTER_PAUSE_MILLIS)
                status?.code == 429 ->
                    maxOf(chartRetryDelayMillis, rateLimitPauseMillis)
                else -> chartRetryDelayMillis
            }
            if (pause > 0) {
                kotlinx.coroutines.delay(pause)
            }
            try {
                budgetedGet(host, url, priority, CHART_LEG_TIMEOUT_MILLIS)
            } catch (second: CancellationException) {
                throw second
            } catch (second: Exception) {
                // A budget skip on the retry means the first
                // 429 cooled the host: surface the ORIGINAL
                // rate-limit failure, not the skip.
                if (second is BudgetSkippedException) {
                    lastChartFailure = first.message ?: first.toString()
                    throw first
                }
                lastChartFailure = second.message ?: second.toString()
                throw second
            }
        }
        lastChartFailure = null
        return parse(root)
    }

    suspend fun fetchChart(chain: Chain, pairAddress: String, range: ChartRange): List<ChartPoint> {
        val network = gtNetwork(chain.chainId) ?: return emptyList()
        return getOhlcvWithRetry(ohlcvUrl(network, pairAddress, range)) { parseOhlcv(it) }
    }

    /** U12: the pool's candles for the range (same endpoint as [fetchChart]). */
    suspend fun fetchCandles(chain: Chain, pairAddress: String, range: ChartRange): List<Candle> {
        val network = gtNetwork(chain.chainId) ?: return emptyList()
        return getOhlcvWithRetry(ohlcvUrl(network, pairAddress, range)) { parseCandles(it) }
    }

    /**
     * PR-2 (plan 2.5): the pool's 24H volume delta vs the
     * previous 24H, from 48 hourly GeckoTerminal candles of
     * THIS pool — VolumeDeltaPolicy decides whether they can
     * honestly support the figure. Callers gate on the pool
     * being the stats pair itself, so one pool's delta never
     * dresses another pool's level.
     */
    private val volumeDeltaCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, BigDecimal?>>()

    suspend fun fetchVolumeDeltaH24(chain: Chain, pairAddress: String): BigDecimal? {
        val network = gtNetwork(chain.chainId) ?: return null
        // RETEST8H: this leg is a second GT call per page load;
        // cache it 15 min so live refresh/range flips never
        // re-burn the keyless rate limit for an enrichment.
        val cacheKey = "$network:$pairAddress"
        volumeDeltaCache[cacheKey]?.let { (at, value) ->
            if (ChangeCache.isFresh(at, System.currentTimeMillis(), 15 * 60_000L)) {
                return value
            }
        }
        val url = "https://api.geckoterminal.com/api/v2/networks/$network/pools/$pairAddress" +
            "/ohlcv/hour?aggregate=1&limit=48"
        // F-02: same single-retry discipline as the other
        // OHLCV fetch paths (QA2-003 via getOhlcvWithRetry).
        // Batch 1: enrichment sheds first under budget
        // pressure (LOW) — chart/search keep the budget.
        val delta = getOhlcvWithRetry(url, KeylessPriority.LOW) {
            VolumeDeltaPolicy.deltaPct(parseCandles(it))
        }
        volumeDeltaCache[cacheKey] = System.currentTimeMillis() to delta
        return delta
    }

    /**
     * G30: daily closes for the ESTIMATED price tier (design §4.2) — the
     * deepest base-side pool's day candles (the same pool [fetchChart]
     * draws), keyed by UTC day-start epoch seconds. Up to 1000 days back
     * (GeckoTerminal's keyless limit). An empty map means no defensible
     * estimate exists for this asset — events then stay UNKNOWN-basis,
     * never priced from a thinner pool (§4.2's no-fabrication rule).
     */
    suspend fun fetchDailyCloses(chain: Chain, contract: String?): Map<Long, BigDecimal> {
        val network = gtNetwork(chain.chainId) ?: return emptyMap()
        val stats = runCatching {
            fetchStats(chain, contract, KeylessPriority.BACKGROUND)
        }
            .onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return emptyMap()
        val pair = stats.chartPairAddress ?: return emptyMap()
        val side = stats.chartSideHint ?: "base"
        val url = "https://api.geckoterminal.com/api/v2/networks/$network/pools/$pair" +
            "/ohlcv/day?aggregate=1&limit=1000&currency=usd&token=$side"
        // Price resilience: same one-retry discipline as
        // the chart paths (this leg previously had none).
        val candles = runCatching {
            getOhlcvWithRetry(url, KeylessPriority.BACKGROUND) { parseCandles(it) }
        }
            .onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
        return candles.associate { it.epochSeconds to it.close }
    }

    /** DEEPENING D2: pure parse of a CoinGecko market_chart
     * body ({"prices":[[epochMillis,price],...]}) into chart
     * points. Malformed rows are skipped, never fatal. */
    fun parseCoinGeckoChart(root: JsonElement): List<ChartPoint> {
        val rows = runCatching {
            root.jsonObject["prices"]?.jsonArray
        }.getOrNull() ?: return emptyList()
        return rows.mapNotNull { row ->
            runCatching {
                val cells = row.jsonArray
                val ms = cells[0].jsonPrimitive.content.toLongOrNull()
                    ?: return@runCatching null
                val price = bd(cells[1].jsonPrimitive.content)
                    ?.takeIf { it.signum() > 0 } ?: return@runCatching null
                ChartPoint(ms / 1000, price)
            }.getOrNull()
        }.sortedBy { it.epochSeconds }
    }

    /**
     * Batch 1: CoinGecko rescue, reachable ALWAYS — no
     * pool, stable native, custom chain, quote-only token:
     * the call path no longer sits inside a chart-pool
     * branch. Two routes, contract first (any contract on
     * a known platform), then the allowlisted id route
     * (natives/stables/majors/known mints — CoinGeckoPolicy,
     * identity-keyed, never symbol). Budgeted + leg-timed +
     * cached (memory and disk). Any failure returns empty:
     * the checkpoint fallback and honest states downstream
     * still own the page. Line points only; candles stay
     * empty so the toggle hides.
     */
    private suspend fun fetchCoinGeckoUrl(url: String): List<ChartPoint> {
        val now = nowMillis()
        cgCache[url]?.let { (at, pts) ->
            if (ChangeCache.isFresh(at, now, OHLCV_CACHE_MILLIS)) return pts
        }
        chartCacheStore?.get(url)?.let { entry ->
            if (ChangeCache.isFresh(entry.atMillis, now, OHLCV_CACHE_MILLIS)) {
                cgCache[url] = entry.atMillis to entry.points
                return entry.points
            }
        }
        val points = runCatching {
            parseCoinGeckoChart(
                budgetedGet(
                    KeylessHost.COINGECKO, url,
                    timeoutMillis = CHART_LEG_TIMEOUT_MILLIS,
                ),
            )
        }.onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyList())
        if (points.isNotEmpty()) {
            cgCache[url] = now to points
            chartCacheStore?.put(url, now, points, emptyList())
        }
        return points
    }

    private fun cgDays(range: ChartRange): Int = when (range) {
        ChartRange.H24 -> 1
        ChartRange.D7 -> 7
        ChartRange.D30 -> 30
    }

    /** CoinGecko id-route series (allowlisted identity). */
    suspend fun fetchCoinGeckoById(
        coinId: String,
        range: ChartRange,
    ): List<ChartPoint> = fetchCoinGeckoUrl(
        "https://api.coingecko.com/api/v3/coins/$coinId" +
            "/market_chart?vs_currency=usd&days=${cgDays(range)}",
    )

    /**
     * Batch 3: CoinGecko details for one EVM identity —
     * contract route first (exact contract), allowlisted id
     * route for natives/registry/majors. LOW priority: this
     * is garnish below the fold and must never starve the
     * price/chart legs. Null = unlisted/unavailable; the
     * page simply omits those rows.
     */
    suspend fun fetchTokenDetails(chain: Chain, contract: String?): TokenDetails? {
        val urls = buildList {
            val platform = CG_PLATFORMS[chain.chainId]
            if (platform != null && !contract.isNullOrBlank()) {
                add(
                    "https://api.coingecko.com/api/v3/coins/$platform" +
                        "/contract/${contract.lowercase()}",
                )
            }
            CoinGeckoPolicy.idForEvm(chain.chainId, contract)?.let { id ->
                add("https://api.coingecko.com/api/v3/coins/$id")
            }
        }
        return fetchTokenDetailsUrls(urls)
    }

    /** Batch 3: SPL twin — known-mint id route, else the
     *  Solana contract route (exact mint). */
    suspend fun fetchSolanaTokenDetails(mint: String): TokenDetails? {
        val urls = buildList {
            CoinGeckoPolicy.idForSolanaMint(mint)?.let { id ->
                add("https://api.coingecko.com/api/v3/coins/$id")
            }
            add(
                "https://api.coingecko.com/api/v3/coins/solana" +
                    "/contract/$mint",
            )
        }
        return fetchTokenDetailsUrls(urls)
    }

    /** Batch 3: non-EVM native twin (BTC/SOL/XRP/...). */
    suspend fun fetchNativeTokenDetails(kind: String): TokenDetails? {
        val id = CoinGeckoPolicy.idForNonEvmKind(kind) ?: return null
        return fetchTokenDetailsUrls(
            listOf("https://api.coingecko.com/api/v3/coins/$id"),
        )
    }

    private suspend fun fetchTokenDetailsUrls(urls: List<String>): TokenDetails? {
        val query = "?localization=false&tickers=false&market_data=true" +
            "&community_data=false&developer_data=false&sparkline=false"
        for (base in urls.distinct()) {
            val url = base + query
            val cached = cgDetailsCache[url]
            if (cached != null && com.bawa.wallet.prices
                    .ChangeCache.isFresh(
                        cached.first, nowMillis(), CG_DETAILS_CACHE_MILLIS,
                    )
            ) {
                if (cached.second != null) return cached.second
                continue
            }
            val root = runCatching {
                budgetedGet(
                    KeylessHost.COINGECKO, url, KeylessPriority.LOW,
                )
            }.onFailure {
                if (it is CancellationException) throw it
            }.getOrNull()
            val parsed = root?.let { parseTokenDetails(it) }
                ?.takeIf { !it.isEmpty }
            // Cache hits AND misses (unlisted/429): the 1h
            // TTL is the rate-limit guard. A budget skip is
            // also cached briefly by the same entry — the
            // rows appear on a later visit, not by hammering.
            cgDetailsCache[url] = nowMillis() to parsed
            if (parsed != null) return parsed
        }
        return null
    }

    private suspend fun fetchCoinGeckoChart(
        chain: Chain,
        contract: String?,
        range: ChartRange,
    ): List<ChartPoint> {
        val platform = CG_PLATFORMS[chain.chainId]
        val token = contract?.takeIf { it.isNotBlank() }
        if (platform != null && token != null) {
            val points = fetchCoinGeckoUrl(
                "https://api.coingecko.com/api/v3/coins/$platform" +
                    "/contract/${token.lowercase()}/market_chart" +
                    "?vs_currency=usd&days=${cgDays(range)}",
            )
            if (points.isNotEmpty()) return points
        }
        // Id route: natives (stable natives included),
        // registry stables, verified majors. Also the only
        // route on a chain with no certain platform id.
        val coinId = CoinGeckoPolicy.idForEvm(chain.chainId, contract)
            ?: return emptyList()
        return fetchCoinGeckoById(coinId, range)
    }

    /** True when [points] may publish against [referenceUsd]
     *  (unknown reference = structure only; the caller/VM
     *  sanity gate still owns the final verdict). */
    private fun seriesConsistent(
        points: List<ChartPoint>,
        referenceUsd: BigDecimal?,
    ): Boolean = referenceUsd == null || points.isEmpty() ||
        ChartSeriesSanity.consistentWith(
            referenceUsd, points.map { it.close },
        )

    private class WalkOutcome(
        val data: Pair<List<ChartPoint>, List<Candle>>?,
        val failure: Exception?,
        val tooNew: Boolean = false,
    )

    /**
     * Batch 1: walk the ranked chart-pool candidates.
     * Each pool: budgeted/timed GT leg with side
     * correction. A 404, an empty answer, or a sanity
     * discard ADVANCES to the next pool — never terminates
     * the chart (the single-pool dead-end was the 98%
     * failure). A 429/budget skip stops the GT walk (the
     * host is cooling; more pools would only burn budget)
     * and the caller falls to CoinGecko. First
     * sanity-passing series wins.
     */
    private suspend fun walkChartPools(
        network: String,
        pools: List<ChartPoolCandidate>,
        range: ChartRange,
        referenceUsd: BigDecimal?,
        timeframe: String = range.gtTimeframe,
        aggregate: Int = range.gtAggregate,
        limit: Int = range.gtLimit,
    ): WalkOutcome {
        var lastFailure: Exception? = null
        // Batch 8: first pool that answered with ONE
        // price-consistent bucket — the too-new candidate
        // for the finer-aggregation retry below.
        var singlePointPool: ChartPoolCandidate? = null
        for (pool in pools.take(MAX_CHART_POOLS)) {
            if (!isChartPoolAddress(pool.address)) continue
            val data = try {
                fetchOhlcvChecked(
                    network, pool.address, range, referenceUsd, pool.sideHint,
                    timeframe = timeframe, aggregate = aggregate, limit = limit,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailure = e
                val code = (e as?
                    com.bawa.wallet.net.HttpStatusException)?.code
                if (code == 429 || e is BudgetSkippedException) break
                continue
            }
            // Batch 5: a one-point series is not a chart
            // (UI needs >= 2) — accepting it blocked the
            // next pool / CoinGecko rescue for newest
            // pump.fun tokens (live: 1 candle, dead chart).
            // Batch 8: a one-point series whose close
            // AGREES with the page price is remembered —
            // after the walk it earns one finer (1-minute)
            // retry, and if even that is one bucket the
            // outcome is honestly too-new, never a sanity
            // discard. A one-point series contradicting
            // the price on both sides stays a discard.
            if (data.first.size < 2) {
                if (data.first.size == 1 && singlePointPool == null &&
                    seriesConsistent(data.first, referenceUsd)
                ) {
                    singlePointPool = pool
                }
                continue
            }
            val closes = data.second.ifEmpty { null }?.map { it.close }
                ?: data.first.map { it.close }
            if (referenceUsd == null ||
                ChartSeriesSanity.consistentWith(referenceUsd, closes)
            ) {
                return WalkOutcome(data, null)
            }
            // Sanity discard advances — a wrong-denomination
            // pool must not mask the next pool's real series.
            lastFailure = IllegalStateException(
                "chart series discarded: reference/close mismatch",
            )
        }
        // Batch 8 finer retry: a minutes-old pool has one
        // 15-minute (or 4-hour / daily) bucket but may
        // already have several 1-minute buckets — real
        // recorded trades inside every range window.
        // Publish those (the scrub policy reads the
        // series' own step); still one bucket = too new.
        val single = singlePointPool
        val failureCode = (lastFailure as?
            com.bawa.wallet.net.HttpStatusException)?.code
        if (single != null && failureCode != 429 &&
            lastFailure !is BudgetSkippedException
        ) {
            val finer = try {
                fetchOhlcvChecked(
                    network, single.address, range, referenceUsd,
                    single.sideHint,
                    timeframe = "minute", aggregate = 1, limit = 96,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed finer leg is a failure (Retry),
                // never dressed as too-new.
                return WalkOutcome(null, e)
            }
            if (finer.first.size >= 2 &&
                seriesConsistent(finer.first, referenceUsd)
            ) {
                return WalkOutcome(finer, null)
            }
            if (finer.first.size == 1 &&
                seriesConsistent(finer.first, referenceUsd)
            ) {
                return WalkOutcome(null, null, tooNew = true)
            }
            if (finer.first.isNotEmpty()) {
                return WalkOutcome(
                    null,
                    IllegalStateException(
                        "chart series discarded: reference/close mismatch",
                    ),
                )
            }
            // Finer answered empty while the coarse leg
            // had a bucket: contradictory source, keep
            // the honest empty outcome.
        }
        return WalkOutcome(null, lastFailure)
    }

    /**
     * U12 + batch 1: line points AND candles for a token
     * page — ranked pool walk, then CoinGecko rescue
     * (always reachable, pool or no pool). Throws only
     * when every tier failed with an exception; an
     * answered-empty everywhere is an honest empty pair
     * (checkpoint fallback downstream).
     */
    suspend fun fetchChartData(
        chain: Chain,
        pools: List<ChartPoolCandidate>,
        range: ChartRange,
        referenceUsd: BigDecimal? = null,
        contract: String? = null,
        pairCreatedAtMillis: Long? = null,
    ): Pair<List<ChartPoint>, List<Candle>> {
        val network = gtNetwork(chain.chainId)
        // Mega token-chart: young-pool minute granularity
        // first, as the Solana leg.
        val youngAggregate = YoungTokenChartPolicy.firstAggregate(
            pairCreatedAtMillis, range, nowMillis(),
        )
        if (network != null && pools.isNotEmpty() && youngAggregate != null) {
            val young = walkChartPools(
                network, pools, range, referenceUsd,
                timeframe = "minute", aggregate = youngAggregate, limit = 96,
            )
            young.data?.let { return it }
            if (young.tooNew) throw ChartTooNewException()
        }
        val walked = if (network != null && pools.isNotEmpty()) {
            walkChartPools(network, pools, range, referenceUsd)
        } else {
            WalkOutcome(null, null)
        }
        walked.data?.let { return it }
        val cg = fetchCoinGeckoChart(chain, contract, range)
        if (cg.size >= 2 && seriesConsistent(cg, referenceUsd)) {
            return cg to emptyList()
        }
        walked.failure?.let { throw it }
        if (walked.tooNew) throw ChartTooNewException()
        return emptyList<ChartPoint>() to emptyList()
    }

    /** Single-pool form kept for existing callers/tests. */
    suspend fun fetchChartData(
        chain: Chain,
        pairAddress: String,
        range: ChartRange,
        referenceUsd: BigDecimal? = null,
        sideHint: String? = null,
        contract: String? = null,
    ): Pair<List<ChartPoint>, List<Candle>> = fetchChartData(
        chain,
        if (pairAddress.isBlank()) {
            emptyList()
        } else {
            listOf(ChartPoolCandidate(pairAddress, sideHint ?: "base"))
        },
        range, referenceUsd, contract,
    )

    /** Batch 1: one merged search outcome — candidates
     *  plus which sources failed, so partial failure is
     *  honest ("some sources didn't answer" + Retry)
     *  instead of a false No-results or a silent partial. */
    data class SearchOutcome(
        val candidates: List<MarketTokenCandidate>,
        val failedSources: Set<String>,
    ) {
        val partialFailure: Boolean get() = failedSources.isNotEmpty()
    }

    /**
     * Batch 5: the canonical coin a query resolved to
     * (exact CoinGecko match, or a one/two-edit typo of
     * a lexicon major — CoinGecko search itself answers
     * typos with nothing, live-proved 19 Dec). Identity
     * lets merge promote the real coin and demote
     * impersonators even when the coin has no platform
     * this wallet knows (BTC/ADA/XRP: no canonical
     * candidate exists, so clones topped Market).
     */
    data class CanonicalIdentity(
        val symbol: String,
        val name: String,
        val rank: Int?,
    )

    /** One CoinGecko search coin (canonical identity leg). */
    data class CoinGeckoSearchCoin(
        val id: String,
        val symbol: String,
        val name: String,
        val marketCapRank: Int?,
        val imageUrl: String?,
    )

    /**
     * Batch 1 permanent search: DexScreener + GeckoTerminal
     * + CoinGecko fired in PARALLEL for a settled query and
     * MERGED — never empty-only fallback. The WIF case is
     * the proof: DexScreener answers non-empty with clones
     * (canonical mint crowded out of its 30), so the old
     * sequential shape never ran GT and never called
     * CoinGecko at all, and the real WIF simply did not
     * exist in search. Now every source contributes,
     * duplicates merge by (chain, contract/mint), and a
     * CoinGecko-canonical identity ranks first in its tier.
     *
     * Address-shaped queries (EVM contract / Solana mint)
     * skip the CoinGecko text leg — Dex/GT resolve those.
     * Failure honesty: candidates + a failed source =
     * partial (results + note + Retry); no candidates + any
     * failure = throw (Failed card, never No-results); all
     * answered empty = honest empty.
     */
    suspend fun searchTokensOutcome(query: String): SearchOutcome {
        val q = SearchQuery.normalize(query)
        if (q.isEmpty()) return SearchOutcome(emptyList(), emptySet())
        val encoded = java.net.URLEncoder.encode(q, "UTF-8")
        val addressShaped = q.matches(Regex("^0x[0-9a-fA-F]{40}$")) ||
            (q.length in 32..44 && q.all { it.isLetterOrDigit() } &&
                q.none { it in "0OIl" })
        return coroutineScope {
            val dexDeferred = async {
                runCatching {
                    parseSearchResults(
                        budgetedGet(
                            KeylessHost.DEXSCREENER,
                            "https://api.dexscreener.com/latest/dex/search?q=$encoded",
                        ),
                        nowMillis(), q,
                    )
                }.onFailure { if (it is CancellationException) throw it }
            }
            val gtDeferred = async {
                runCatching {
                    parseGtSearchPools(
                        budgetedGet(
                            KeylessHost.GECKOTERMINAL,
                            "https://api.geckoterminal.com/api/v2/search/pools" +
                                "?query=$encoded",
                        ),
                        nowMillis(), q,
                    )
                }.onFailure { if (it is CancellationException) throw it }
            }
            val cgDeferred = if (addressShaped) {
                null
            } else {
                async {
                    runCatching { coinGeckoCanonicalCandidates(q, encoded) }
                        .onFailure { if (it is CancellationException) throw it }
                }
            }
            val dex = dexDeferred.await()
            val gt = gtDeferred.await()
            val cg = cgDeferred?.await()
            val failed = mutableSetOf<String>()
            if (dex.isFailure) failed += "dexscreener"
            if (gt.isFailure) failed += "geckoterminal"
            if (cg?.isFailure == true) failed += "coingecko"
            val cgResult = cg?.getOrNull()
            // Batch 5: lexicon identity fallback — when the
            // CoinGecko leg rate-limits (live emulator:
            // SPX6900 clones topped Market), a lexicon
            // exact/typo identity still promotes the real
            // candidate Dex/GT returned and demotes clones.
            // Rank is the lexicon position proxy, internal
            // ordering only; the CG failure stays partial.
            val identity = cgResult?.second ?: lexiconIdentity(q)
            val merged = mergeSearchCandidates(
                listOfNotNull(
                    dex.getOrNull(), gt.getOrNull(),
                    cgResult?.first,
                ).flatten(),
                q, nowMillis(), identity,
            )
            // BH-513: throw only when NO source answered.
            // Before, gibberish with one rate-limited leg
            // read "Market search didn't answer" while
            // online, and Retry then admitted "No results".
            // A source that answered empty is evidence:
            // honest empty + partialFailure, never a lying
            // failure card. All-failed still throws.
            val anyAnswered = dex.isSuccess || gt.isSuccess ||
                cg?.isSuccess == true
            if (merged.isEmpty() && failed.isNotEmpty() && !anyAnswered) {
                // Didn't answer is not "nothing exists".
                throw dex.exceptionOrNull()
                    ?: gt.exceptionOrNull()
                    ?: cg?.exceptionOrNull()
                    ?: IllegalStateException("search failed")
            }
            SearchOutcome(merged, failed)
        }
    }

    suspend fun searchTokens(query: String): List<MarketTokenCandidate> =
        searchTokensOutcome(query).candidates

    /**
     * The CoinGecko canonical leg: search, take the best
     * exact symbol/name coin, resolve its platform listing
     * to (chain, contract/mint) candidates carrying the
     * canonical rank. One detail call, budgeted; a coin
     * with no platform this wallet knows contributes
     * nothing (never a guessed contract).
     */
    /** Lexicon exact/typo identity, no network. */
    private fun lexiconIdentity(query: String): CanonicalIdentity? {
        val q = query.lowercase()
        val exactIndex = CoinGeckoPolicy.LEXICON.indexOfFirst {
            it.symbol.lowercase() == q || it.name.lowercase() == q
        }
        val index = if (exactIndex >= 0) {
            exactIndex
        } else {
            val hit = SearchQuery.fuzzyMatch(
                query, CoinGeckoPolicy.LEXICON,
                { it.symbol }, { it.name },
            ) ?: return null
            CoinGeckoPolicy.LEXICON.indexOf(hit)
        }
        val coin = CoinGeckoPolicy.LEXICON[index]
        return CanonicalIdentity(coin.symbol, coin.name, index + 1)
    }

    private suspend fun coinGeckoCanonicalCandidates(
        query: String,
        encoded: String,
    ): Pair<List<MarketTokenCandidate>, CanonicalIdentity?> {
        val root = budgetedGet(
            KeylessHost.COINGECKO,
            "https://api.coingecko.com/api/v3/search?query=$encoded",
        )
        val coins = parseCoinGeckoSearch(root)
        val q = query.lowercase()
        val exact = coins.filter {
            SearchQuery.normalizeSymbol(it.symbol).lowercase() == q ||
                it.name.trim().lowercase() == q
        }.sortedBy { it.marketCapRank ?: Int.MAX_VALUE }
        // Batch 5: no exact coin — a typo of a lexicon
        // major resolves locally (CoinGecko search itself
        // answers typos empty). The detail route is the
        // same exact-id platform listing; rank is unknown
        // on this path, so canonical candidates carry a
        // large rank that still beats no-rank clones.
        val coin = exact.firstOrNull() ?: SearchQuery.fuzzyMatch(
            query, CoinGeckoPolicy.LEXICON,
            { it.symbol }, { it.name },
        )?.let { lexicon ->
            CoinGeckoSearchCoin(
                id = lexicon.id, symbol = lexicon.symbol,
                name = lexicon.name,
                marketCapRank = FUZZY_CANONICAL_RANK,
                imageUrl = null,
            )
        } ?: return emptyList<MarketTokenCandidate>() to null
        val identity = CanonicalIdentity(
            symbol = coin.symbol, name = coin.name,
            rank = coin.marketCapRank,
        )
        val detail = budgetedGet(
            KeylessHost.COINGECKO,
            "https://api.coingecko.com/api/v3/coins/${coin.id}" +
                "?localization=false&tickers=false&market_data=false" +
                "&community_data=false&developer_data=false&sparkline=false",
        )
        return parseCoinGeckoPlatforms(detail, coin) to identity
    }

    /**
     * G27: GeckoTerminal's keyless trending pools for the
     * search landing. Labelled as pool activity wherever it is
     * shown; see [parseTrendingPools]. Batch 1: LOW budget
     * priority — landing garnish sheds before chart/search.
     */
    suspend fun fetchTrendingPools(): List<TrendingPool> {
        val root = budgetedGet(
            KeylessHost.GECKOTERMINAL,
            "https://api.geckoterminal.com/api/v2/networks/trending_pools" +
                "?include=base_token,network",
            KeylessPriority.LOW,
        )
        return parseTrendingPools(root)
    }

}
