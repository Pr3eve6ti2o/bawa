package com.bawa.wallet.market

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Public-exchange OHLCV tier (RETEST10H, widened batch 14):
 * keyless spot candles for an explicit allowlist of
 * majors/natives, native Kotlin unified model — the CCXT
 * idea without CCXT. Honest CCXT state: CCXT (MIT) has no
 * Kotlin/Android target; its Java port needs Java 21+
 * virtual threads (app is minSdk 26 / JVM 17 / ART has
 * none), and shipping a 100-venue trading/signing library
 * for public read-only candles breaks minimal-surface. So
 * each suitable venue is one URL builder + one pure parser
 * into the shared [Candle] model, behind one failover
 * policy ([VenueFailoverPolicy]).
 *
 * Suitable = keyless public spot OHLCV, USD/USDT quote,
 * 15m/4h/1d history, bounded payload, verified live
 * 17 Dec 2026 from two egresses (local + the build machine/fra;
 * matrix in continuation/findings/batch14-workerB-ccxt.md).
 * Twelve venues qualify. Excluded on evidence: HTX (OP
 * pair stale-priced -9.8% flat at zero volume, MON
 * absent), Gemini (no limit parameter, 62-80KB per call,
 * 10/14 assets, no 4h), WhiteBIT (public kline route
 * 404, unverified), Upbit (KRW quote), derivatives-only
 * venues. Everything else (memecoins, pump.fun, custom,
 * long-tail) keeps the DEX path untouched.
 *
 * Identity rule (load-bearing): the allowlist is keyed by
 * (chainId, contract-or-native) / Solana mint, NEVER by
 * token symbol string. Symbol is attacker-controlled
 * metadata — a fake ERC-20 named "ETH" must never inherit
 * the real ETH chart. Every (venue, asset) pair below was
 * verified live; a venue that does not list an asset (or
 * lists it too thin/stale to trust) is absent for that
 * asset, never symbol-derived at runtime.
 */

/**
 * Which venue a series came from (cache/health keying +
 * logs). Declaration order IS the static failover priority:
 * coverage, measured latency, rate-limit headroom and geo
 * reach, in that order. Health (cooldown/demotion) reorders
 * around it at runtime; see [VenueHealthTracker.ordered].
 */
enum class ExchangeVenue(val host: String, val minCallGapMillis: Long) {
    BINANCE("api.binance.com", 200),
    COINBASE("api.exchange.coinbase.com", 200),
    KRAKEN("api.kraken.com", 1_000),
    OKX("www.okx.com", 200),
    BYBIT("api.bybit.com", 200),
    BITSTAMP("www.bitstamp.net", 200),
    MEXC("api.mexc.com", 200),
    KUCOIN("api.kucoin.com", 200),
    BITGET("api.bitget.com", 200),
    GATE("api.gateio.ws", 200),
    CRYPTOCOM("api.crypto.com", 200),
    BITFINEX("api-pub.bitfinex.com", 500),
}

/**
 * The verified venue symbols for one allowlisted asset.
 * [byVenue] contains only pairs verified live for this
 * asset; a missing venue means "not listed / not trusted
 * there", and the failover walk skips it.
 */
class ExchangeSymbols(
    val base: String,
    val byVenue: Map<ExchangeVenue, String>,
) {
    val binance: String? get() = byVenue[ExchangeVenue.BINANCE]
    val coinbase: String? get() = byVenue[ExchangeVenue.COINBASE]

    fun symbolFor(venue: ExchangeVenue): String? = byVenue[venue]

    /** Venues that can serve this asset, static priority order. */
    val venues: List<ExchangeVenue>
        get() = ExchangeVenue.entries.filter { it in byVenue }
}

/**
 * One fetched exchange series. NOT publishable by itself:
 * the caller must pass [ExchangeChartPolicy.publishable]
 * against a known reference price before showing it (the
 * fetch may have run before stats landed, with only the
 * row price — or no price — as reference).
 */
data class ExchangeChartResult(
    val points: List<ChartPoint>,
    val candles: List<Candle>,
    val venue: ExchangeVenue,
    val intervalSeconds: Long,
)

object ExchangeChartPolicy {

    /**
     * Verified coverage (17 Dec 2026, both egresses):
     * Binance/Kraken/OKX/Bybit/Gate/MEXC/KuCoin/Bitget list
     * all 14 allowlisted assets; Coinbase and Bitstamp list
     * 13 (no CELO, 404 both); Crypto.com lists 8; Bitfinex
     * lists 4 fresh enough to trust (POL/SEI pairs answer
     * but their last 15m candle was hours old — stale-pair
     * exclusion, the FTM rule; XPL flat/thin). Binance 451s
     * and Bybit 403s from some egresses: that is exactly
     * what the failover walk + geo cooldown absorb.
     */
    private val CRYPTOCOM_ASSETS = setOf(
        "ETH", "POL", "AVAX", "SEI", "BTC", "ARB", "OP", "SOL",
        "LINK", "UNI", "AAVE", "XRP", "DOGE", "ADA", "LTC",
        "BCH", "TRX", "DOT", "NEAR", "ATOM",
    )
    private val BITFINEX_ASSETS = setOf(
        "ETH", "BTC", "SOL", "ARB", "LINK", "UNI", "AAVE",
        "XRP", "DOGE", "ADA", "LTC", "BCH", "DOT", "NEAR",
        "ATOM", "XLM", "ALGO", "ZEC", "DASH", "USDC", "DAI",
    )

    /**
     * Batch 1 (minor12h, audit A): the tier widened past the
     * original 14 assets — stables, LINK/UNI/AAVE, PEPE/SHIB,
     * non-EVM natives and known SPL majors. The original 14
     * were live-verified per venue (17 Dec); the widened
     * assets carry the venues that list the pair in the
     * standard spelling, minus the exclusions below where
     * the spelling/pair is known absent (USDT-quoted venues
     * have no USDT pair; Kraken spells DOGE as XDG; Bitfinex
     * spells USDT as UST). A venue that turns out not to
     * list a pair answers pair-not-found, cools that pair
     * down, and the walk moves on — and every series still
     * passes freshness + reference sanity before it can
     * publish, so an unverified listing can never dress a
     * page in wrong data. [exclude] drops venues outright;
     * [overrides] pins a venue's exact symbol.
     */
    private fun symbols(
        base: String,
        exclude: Set<ExchangeVenue> = emptySet(),
        overrides: Map<ExchangeVenue, String> = emptyMap(),
    ): ExchangeSymbols {
        val byVenue = mutableMapOf<ExchangeVenue, String>()
        for (venue in ExchangeVenue.entries) {
            if (venue in exclude) continue
            val included = when (venue) {
                ExchangeVenue.COINBASE, ExchangeVenue.BITSTAMP ->
                    base != "CELO"
                ExchangeVenue.CRYPTOCOM -> base in CRYPTOCOM_ASSETS
                ExchangeVenue.BITFINEX -> base in BITFINEX_ASSETS
                else -> true
            }
            if (included || venue in overrides) {
                byVenue[venue] = overrides[venue] ?: symbolFormat(venue, base)
            }
        }
        return ExchangeSymbols(base, byVenue)
    }

    /** Venue symbol spelling for a pair. */
    private fun symbolFormat(venue: ExchangeVenue, base: String): String =
        when (venue) {
            ExchangeVenue.BINANCE, ExchangeVenue.MEXC,
            ExchangeVenue.BYBIT, ExchangeVenue.BITGET,
            -> "${base}USDT"
            ExchangeVenue.COINBASE -> "$base-USD"
            ExchangeVenue.KRAKEN -> when (base) {
                "BTC" -> "XBTUSD"
                "DOGE" -> "XDGUSD"
                else -> "${base}USD"
            }
            ExchangeVenue.OKX, ExchangeVenue.KUCOIN -> "$base-USDT"
            ExchangeVenue.BITSTAMP -> "${base.lowercase()}usd"
            ExchangeVenue.GATE, ExchangeVenue.CRYPTOCOM -> "${base}_USDT"
            ExchangeVenue.BITFINEX -> "t${base}USD"
        }

    private val ETH = symbols("ETH")
    private val BNB = symbols("BNB")
    private val POL = symbols("POL")
    private val AVAX = symbols("AVAX")
    private val SEI = symbols("SEI")
    private val CELO = symbols("CELO")
    private val S = symbols("S")
    private val MON = symbols("MON")
    private val HYPE = symbols("HYPE")
    private val XPL = symbols("XPL")
    private val BTC = symbols("BTC")
    private val ARB = symbols("ARB")
    private val OP = symbols("OP")
    private val SOL = symbols("SOL")
    // Batch 1 widening. Stables: USDC/DAI trade against USDT
    // on the USDT venues and USD elsewhere (standard
    // spelling). USDT itself has no USDT-quoted pair — only
    // the USD venues, with Bitfinex's UST spelling pinned.
    private val USDC = symbols(
        "USDC",
        exclude = setOf(ExchangeVenue.COINBASE),
    )
    private val DAI = symbols(
        "DAI",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val USDT = symbols(
        "USDT",
        exclude = setOf(
            ExchangeVenue.BINANCE, ExchangeVenue.MEXC,
            ExchangeVenue.BYBIT, ExchangeVenue.BITGET,
            ExchangeVenue.KUCOIN, ExchangeVenue.CRYPTOCOM,
        ),
        overrides = mapOf(
            ExchangeVenue.OKX to "USDT-USD",
            ExchangeVenue.GATE to "USDT_USD",
            ExchangeVenue.BITFINEX to "tUSTUSD",
        ),
    )
    private val LINK = symbols("LINK")
    private val UNI = symbols("UNI")
    private val AAVE = symbols("AAVE")
    private val PEPE = symbols(
        "PEPE",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val SHIB = symbols("SHIB")
    private val MNT = symbols(
        "MNT",
        exclude = setOf(ExchangeVenue.COINBASE),
    )
    private val OKB = symbols(
        "OKB",
        exclude = setOf(ExchangeVenue.COINBASE),
    )
    // Non-EVM natives (batch 1): no chart path existed for
    // these at all before — the detail page showed balance
    // and receive only.
    private val XRP = symbols("XRP")
    private val DOGE = symbols("DOGE")
    private val ADA = symbols("ADA")
    private val LTC = symbols("LTC")
    private val BCH = symbols("BCH")
    private val DASH = symbols("DASH")
    private val ZEC = symbols("ZEC")
    private val TRX = symbols("TRX")
    private val TON = symbols(
        "TON",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val NEAR = symbols("NEAR")
    private val XLM = symbols("XLM")
    private val ALGO = symbols("ALGO")
    private val DOT = symbols("DOT")
    private val SUI = symbols(
        "SUI",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val APT = symbols(
        "APT",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val ATOM = symbols("ATOM")
    private val INJ = symbols(
        "INJ",
        exclude = setOf(ExchangeVenue.BITSTAMP, ExchangeVenue.COINBASE),
    )
    private val TIA = symbols(
        "TIA",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val OSMO = symbols(
        "OSMO",
        exclude = setOf(
            ExchangeVenue.BITSTAMP, ExchangeVenue.BINANCE,
            ExchangeVenue.BYBIT, ExchangeVenue.BITGET,
        ),
    )
    private val RUNE = symbols(
        "RUNE",
        exclude = setOf(
            ExchangeVenue.BITSTAMP, ExchangeVenue.COINBASE,
        ),
    )
    // Known SPL majors (mint identity via SplTokens table).
    private val WIF = symbols(
        "WIF",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val BONK = symbols(
        "BONK",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val JUP = symbols(
        "JUP",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val PYTH = symbols(
        "PYTH",
        exclude = setOf(ExchangeVenue.BITSTAMP),
    )
    private val RAY = symbols(
        "RAY",
        exclude = setOf(ExchangeVenue.BITSTAMP, ExchangeVenue.COINBASE),
    )

    /**
     * Native assets by chainId (contract == null). A custom
     * chain is absent by construction: its chainId is not a
     * row here, whatever its native symbol claims to be.
     * Batch 1: MNT/OKB natives and the stable natives
     * (5042 USDC / 988 USDT0 / 4217 USD, 100 xDAI) join —
     * a dollar token's chart is mostly flat, but "no chart
     * section at all" read as broken; the exchange series
     * is honest data either way.
     */
    private val NATIVES: Map<Long, ExchangeSymbols> = mapOf(
        // ETH natives
        1L to ETH, 8453L to ETH, 42161L to ETH, 10L to ETH,
        59144L to ETH, 324L to ETH, 534352L to ETH, 480L to ETH,
        130L to ETH, 57073L to ETH, 2741L to ETH, 169L to ETH,
        4663L to ETH,
        // BNB natives (BNB Chain + opBNB)
        56L to BNB, 204L to BNB,
        137L to POL,
        43114L to AVAX,
        1329L to SEI,
        42220L to CELO,
        146L to S,
        143L to MON,
        999L to HYPE,
        9745L to XPL,
        5000L to MNT,
        196L to OKB,
        100L to DAI,
        5042L to USDC,
        988L to USDT,
        4217L to USDC,
    )

    /**
     * Bundled/wrapped contracts by (chainId, lowercase
     * contract) — addresses copied from TokenRegistry and
     * PriceService.EXTRA_WRAPPED_NATIVES. Wrapped forms map
     * to the underlying asset's pair (WETH->ETH, WBTC->BTC,
     * WPOL->POL, WBNB->BNB, WAVAX->AVAX, ...).
     */
    private val CONTRACTS: Map<Pair<Long, String>, ExchangeSymbols> =
        buildContracts()

    private fun buildContracts(): Map<Pair<Long, String>, ExchangeSymbols> {
        val contracts = mutableMapOf<Pair<Long, String>, ExchangeSymbols>()
        // Batch 1: bundled-registry stables/wrapped — the
        // registry entry IS the identity, so USDC/USDT/DAI
        // on every bundled chain get the tier without
        // hand-copying addresses (bridged variants are the
        // same dollar asset).
        for (info in com.bawa.wallet.tokens.TokenRegistry.BUNDLED) {
            val symbols = when (info.symbol) {
                "USDC", "USDC.e" -> USDC
                "USDT", "USDT.e", "USDT0", "USD₮0" -> USDT
                "DAI" -> DAI
                else -> null
            } ?: continue
            contracts[info.chainId to info.contract.lowercase()] = symbols
        }
        contracts.putAll(
            mapOf(
        // WETH -> ETH
        (1L to "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2") to ETH,
        (8453L to "0x4200000000000000000000000000000000000006") to ETH,
        (42161L to "0x82af49447d8a07e3bd95bd0d56f35241523fbab1") to ETH,
        (10L to "0x4200000000000000000000000000000000000006") to ETH,
        (137L to "0x7ceb23fd6bc0add59e62ac25578270cff1b9f619") to ETH,
        (59144L to "0xe5d7c2a44ffddf6b295a15c148167daaaf5cf34f") to ETH,
        (324L to "0x5aea5775959fbc2557cc8789bc1bf90a239d9a91") to ETH,
        (534352L to "0x5300000000000000000000000000000000000004") to ETH,
        (480L to "0x4200000000000000000000000000000000000006") to ETH,
        (169L to "0x0dc808adce2099a9f62aa87d9670745aba741746") to ETH,
        // WBTC -> BTC, bundled governance tokens
        (1L to "0x2260fac5e5542a773aa44fbcfedf7c193bc2c599") to BTC,
        (42161L to "0x912ce59144191c1204e64559fe8253a0e49e6548") to ARB,
        (10L to "0x4200000000000000000000000000000000000042") to OP,
        // Wrapped natives -> underlying
        (137L to "0x0d500b1d8e8ef31e21c99d1db9a6444d3adf1270") to POL,
        (56L to "0xbb4cdb9cbd36b01bd1cbaebf2de08d9173bc095c") to BNB,
        (43114L to "0xb31f66aa3c1e785363f0875a1b74e27b85fd66c7") to AVAX,
        (1329L to "0xe30fedd158a2e3b13e9badaeabafc5516e95e8c7") to SEI,
        (42220L to "0x471ece3750da237f93b8e339c536989b8978a438") to CELO,
        (146L to "0x039e2fb66102314ce7b64ce5ce3e5183bc94ad38") to S,
        (9745L to "0x6100e367285b01f48d07953803a2d8dca5d19873") to XPL,
        (143L to "0x3bd359c1119da7da1d913d1c4d2b7c461115433a") to MON,
        (999L to "0x5555555555555555555555555555555555555555") to HYPE,
        // Batch 5 live matrix: wrapped natives with no
        // exchange tier dead-ended their charts (WMNT:
        // Dex token-pairs empty, GT token 404, CG
        // contract 404 — exchange MNT is the rescue).
        (5000L to "0x78c1b0c915c4faa5fffac6cabf0219da63d7f4cb8") to MNT,
        (100L to "0xe91d153e0b41518a2ce8dd3d7944fa863463a97d") to DAI,
        (196L to "0xe538905cf8410324e03a5a23c1c177a474d59b2b") to OKB,
        // Batch 1 majors/memecoins (Ethereum; addresses
        // verified against project/CoinGecko listings
        // 18 Dec 2026 — batch-1 ledger).
        (1L to "0x514910771af9ca656af840dff83e8264ecf986ca") to LINK,
        (1L to "0x1f9840a85d5af5bf1d1762f925bdaddc4201f984") to UNI,
        (1L to "0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9") to AAVE,
        (1L to "0x6982508145454ce325ddbe47a25d4ec3d2311933") to PEPE,
        (1L to "0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce") to SHIB,
            ),
        )
        return contracts
    }

    /** wSOL mint (also in the SplTokens known-mint table). */
    const val WSOL_MINT: String = "So11111111111111111111111111111111111111112"

    /**
     * The venue symbols for one EVM asset identity, or null
     * when the asset has no exchange tier (custom/memecoin/
     * long-tail/stable/no-live-pair — DEX path owns it).
     * [contract] null = the chain's native asset.
     */
    fun forEvm(chainId: Long, contract: String?): ExchangeSymbols? =
        if (contract == null) {
            NATIVES[chainId]
        } else {
            CONTRACTS[chainId to contract.lowercase()]
        }

    /**
     * The venue symbols for one Solana mint: wSOL plus the
     * known-mint majors (USDC/USDT/WIF/BONK/JUP/PYTH/RAY).
     * Identity is the mint via the bundled known-mint
     * table, never a symbol the token claims; a custom /
     * pump.fun mint stays on the DEX path.
     */
    fun forSolanaMint(mint: String): ExchangeSymbols? {
        if (mint == WSOL_MINT) return SOL
        val symbol = com.bawa.wallet.nonevm.SplTokens
            .KNOWN_MINTS[mint]?.first ?: return null
        return when (symbol) {
            "USDC" -> USDC
            "USDT" -> USDT
            "wSOL" -> SOL
            "WIF" -> WIF
            "BONK" -> BONK
            "JUP" -> JUP
            "PYTH" -> PYTH
            "RAY" -> RAY
            else -> null
        }
    }

    /**
     * Batch 1: the venue symbols for one non-EVM native by
     * wallet kind (BTC/SOL/XRP/DOGE/ADA/...), or null for a
     * kind with no tier. The kind is the wallet's own chain
     * identity, never user input.
     */
    fun forNonEvmKind(kind: String): ExchangeSymbols? = when (kind) {
        "BTC" -> BTC
        "SOL" -> SOL
        "XRP" -> XRP
        "DOGE" -> DOGE
        "ADA" -> ADA
        "LTC" -> LTC
        "BCH" -> BCH
        "DASH" -> DASH
        "ZEC" -> ZEC
        "TRX" -> TRX
        "TON" -> TON
        "NEAR" -> NEAR
        "XLM" -> XLM
        "ALGO" -> ALGO
        "DOT" -> DOT
        "SUI" -> SUI
        "APT" -> APT
        "ATOM" -> ATOM
        "SEI" -> SEI
        "INJ" -> INJ
        "TIA" -> TIA
        "OSMO" -> OSMO
        "RUNE" -> RUNE
        else -> null
    }

    fun symbolFor(venue: ExchangeVenue, symbols: ExchangeSymbols): String? =
        symbols.symbolFor(venue)

    /** Candle interval in seconds for [venue] + [range]. */
    fun intervalSeconds(venue: ExchangeVenue, range: ChartRange): Long =
        when {
            // Coinbase has no 4h granularity; 1h x 168 is
            // denser than the GT 4h x 42 (ccxt.md §3c).
            venue == ExchangeVenue.COINBASE && range == ChartRange.D7 -> 3_600L
            else -> when (range) {
                ChartRange.H24 -> 900L        // 15m x 96
                ChartRange.D7 -> 14_400L      // 4h x 42
                ChartRange.D30 -> 86_400L     // 1d x 30
            }
        }

    /** Candles requested for [venue] + [range] (also the trim cap). */
    fun candleCount(venue: ExchangeVenue, range: ChartRange): Int =
        when {
            venue == ExchangeVenue.COINBASE && range == ChartRange.D7 -> 168
            else -> when (range) {
                ChartRange.H24 -> 96
                ChartRange.D7 -> 42
                ChartRange.D30 -> 30
            }
        }

    fun binanceUrl(symbol: String, range: ChartRange): String {
        val interval = when (range) {
            ChartRange.H24 -> "15m"
            ChartRange.D7 -> "4h"
            ChartRange.D30 -> "1d"
        }
        return "https://api.binance.com/api/v3/klines?symbol=$symbol" +
            "&interval=$interval&limit=${candleCount(ExchangeVenue.BINANCE, range)}"
    }

    private val ISO_SECONDS: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
            .withZone(ZoneOffset.UTC)

    fun coinbaseUrl(symbol: String, range: ChartRange, nowEpochSeconds: Long): String {
        val granularity = intervalSeconds(ExchangeVenue.COINBASE, range)
        val span = granularity * candleCount(ExchangeVenue.COINBASE, range)
        val start = ISO_SECONDS.format(Instant.ofEpochSecond(nowEpochSeconds - span))
        val end = ISO_SECONDS.format(Instant.ofEpochSecond(nowEpochSeconds))
        return "https://api.exchange.coinbase.com/products/$symbol/candles" +
            "?granularity=$granularity&start=$start&end=$end"
    }

    /** The keyless public OHLCV URL for one venue leg. */
    fun urlFor(
        venue: ExchangeVenue,
        symbol: String,
        range: ChartRange,
        nowEpochSeconds: Long,
    ): String {
        val interval = intervalSeconds(venue, range)
        val count = candleCount(venue, range)
        return when (venue) {
            ExchangeVenue.BINANCE -> binanceUrl(symbol, range)
            ExchangeVenue.COINBASE -> coinbaseUrl(symbol, range, nowEpochSeconds)
            ExchangeVenue.KRAKEN ->
                "https://api.kraken.com/0/public/OHLC?pair=$symbol" +
                    "&interval=${interval / 60}&since=${nowEpochSeconds - interval * count}"
            ExchangeVenue.OKX -> {
                // 1Dutc, not 1D: OKX's plain 1D buckets anchor
                // to UTC+8 midnight (measured age 86,289s at a
                // UTC bucket age of ~57,600s).
                val bar = when (range) {
                    ChartRange.H24 -> "15m"
                    ChartRange.D7 -> "4H"
                    ChartRange.D30 -> "1Dutc"
                }
                "https://www.okx.com/api/v5/market/candles" +
                    "?instId=$symbol&bar=$bar&limit=$count"
            }
            ExchangeVenue.BYBIT -> {
                val step = when (range) {
                    ChartRange.H24 -> "15"
                    ChartRange.D7 -> "240"
                    ChartRange.D30 -> "D"
                }
                "https://api.bybit.com/v5/market/kline?category=spot" +
                    "&symbol=$symbol&interval=$step&limit=$count"
            }
            ExchangeVenue.BITSTAMP ->
                "https://www.bitstamp.net/api/v2/ohlc/$symbol/" +
                    "?step=$interval&limit=$count"
            ExchangeVenue.MEXC -> {
                val step = when (range) {
                    ChartRange.H24 -> "15m"
                    ChartRange.D7 -> "4h"
                    ChartRange.D30 -> "1d"
                }
                "https://api.mexc.com/api/v3/klines?symbol=$symbol" +
                    "&interval=$step&limit=$count"
            }
            ExchangeVenue.KUCOIN -> {
                val type = when (range) {
                    ChartRange.H24 -> "15min"
                    ChartRange.D7 -> "4hour"
                    ChartRange.D30 -> "1day"
                }
                "https://api.kucoin.com/api/v1/market/candles?type=$type" +
                    "&symbol=$symbol&startAt=${nowEpochSeconds - interval * count}" +
                    "&endAt=$nowEpochSeconds"
            }
            ExchangeVenue.BITGET -> {
                // Bitget's 1day buckets anchor to UTC+8
                // midnight and it offers no UTC variant; the
                // timestamps stay honest (never relabelled),
                // freshness still gates, and Bitget sits deep
                // in the order behind UTC-anchored venues.
                val granularity = when (range) {
                    ChartRange.H24 -> "15min"
                    ChartRange.D7 -> "4h"
                    ChartRange.D30 -> "1day"
                }
                "https://api.bitget.com/api/v2/spot/market/candles" +
                    "?symbol=$symbol&granularity=$granularity&limit=$count"
            }
            ExchangeVenue.GATE -> {
                val step = when (range) {
                    ChartRange.H24 -> "15m"
                    ChartRange.D7 -> "4h"
                    ChartRange.D30 -> "1d"
                }
                "https://api.gateio.ws/api/v4/spot/candlesticks" +
                    "?currency_pair=$symbol&interval=$step&limit=$count"
            }
            ExchangeVenue.CRYPTOCOM -> {
                val timeframe = when (range) {
                    ChartRange.H24 -> "15m"
                    ChartRange.D7 -> "4h"
                    ChartRange.D30 -> "1D"
                }
                "https://api.crypto.com/exchange/v1/public/get-candlestick" +
                    "?instrument_name=$symbol&timeframe=$timeframe&count=$count"
            }
            ExchangeVenue.BITFINEX -> {
                val timeframe = when (range) {
                    ChartRange.H24 -> "15m"
                    ChartRange.D7 -> "4h"
                    ChartRange.D30 -> "1D"
                }
                "https://api-pub.bitfinex.com/v2/candles/trade:$timeframe" +
                    ":$symbol/hist?limit=$count&sort=-1"
            }
        }
    }

    // B11-02: bounded remote-number parse (RemoteDecimal).
    private fun bd(value: String?): BigDecimal? =
        com.bawa.wallet.net.RemoteDecimal.parse(value)

    private fun cell(row: JsonElement, index: Int): String? =
        runCatching { row.jsonArray[index].jsonPrimitive.content }.getOrNull()

    /**
     * Unified finish for every venue parser: ascending by
     * candle start, duplicate starts collapsed keeping the
     * last row seen (a venue re-emitting its current bucket
     * must not fail the monotonic gate). Malformed rows are
     * skipped by the parsers before this, never fatal.
     */
    private fun finish(candles: List<Candle>): List<Candle> =
        candles.associateBy { it.epochSeconds }.values
            .sortedBy { it.epochSeconds }

    /**
     * Array-row parser shared by the venues whose rows are
     * [time, open, high, low, close, volume] up to field
     * order: [fields] maps (open, high, low, close, volume)
     * to cell indexes, [timeDivisor] converts the venue's
     * timestamp unit to epoch seconds.
     */
    private fun parseRows(
        rows: List<JsonElement>,
        timeDivisor: Long,
        open: Int,
        high: Int,
        low: Int,
        close: Int,
        volume: Int,
    ): List<Candle> = finish(rows.mapNotNull { row ->
        val time = cell(row, 0)?.toLongOrNull() ?: return@mapNotNull null
        val o = bd(cell(row, open)) ?: return@mapNotNull null
        val h = bd(cell(row, high)) ?: return@mapNotNull null
        val l = bd(cell(row, low)) ?: return@mapNotNull null
        val c = bd(cell(row, close)) ?: return@mapNotNull null
        Candle(time / timeDivisor, o, h, l, c, bd(cell(row, volume)))
    })

    private fun rowsOf(root: JsonElement): List<JsonElement> =
        runCatching { root.jsonArray }.getOrNull() ?: emptyList()

    private fun envelopeKind(code: String): VenueFailureKind = when {
        code.contains("rate", ignoreCase = true) ||
            code.contains("too_many", ignoreCase = true) ||
            code.contains("TOO_MANY") -> VenueFailureKind.RATE_LIMIT
        code.contains("quota", ignoreCase = true) ||
            code.contains("credit", ignoreCase = true) ->
            VenueFailureKind.CREDIT_QUOTA
        code.contains("unknown", ignoreCase = true) ||
            code.contains("invalid", ignoreCase = true) ||
            code.contains("not exist", ignoreCase = true) ||
            code.contains("not found", ignoreCase = true) ->
            VenueFailureKind.PAIR_NOT_FOUND
        else -> VenueFailureKind.BAD_DATA
    }

    /**
     * Pure parse: Binance klines rows
     * [openTimeMs, "open", "high", "low", "close", "volume", ...],
     * oldest-first, string numbers. MEXC mirrors this shape.
     */
    fun parseBinanceKlines(root: JsonElement): List<Candle> =
        parseRows(rowsOf(root), 1000, open = 1, high = 2, low = 3, close = 4, volume = 5)

    /**
     * Pure parse: Coinbase candles rows
     * [epochSec, low, high, open, close, volume] — note the
     * field order differs from Binance/GT — newest-first,
     * JSON numbers.
     */
    fun parseCoinbaseCandles(root: JsonElement): List<Candle> =
        parseRows(rowsOf(root), 1, open = 3, high = 2, low = 1, close = 4, volume = 5)

    /**
     * Kraken: {error: [], result: {PAIR: [[epochSec, "open",
     * "high", "low", "close", "vwap", "volume", count]],
     * last: ...}}, oldest-first. A non-empty error array is
     * an envelope failure (EAPI:Rate limit, EQuery:Unknown
     * asset pair), never an empty series.
     */
    fun parseKrakenOhlc(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return emptyList()
        val errors = runCatching { obj["error"]?.jsonArray }.getOrNull()
        if (!errors.isNullOrEmpty()) {
            val code = runCatching {
                errors.first().jsonPrimitive.content
            }.getOrNull() ?: "kraken-error"
            throw VenueEnvelopeException(envelopeKind(code), code)
        }
        val result = runCatching { obj["result"]?.jsonObject }.getOrNull()
            ?: return emptyList()
        val pairKey = result.keys.firstOrNull { it != "last" }
            ?: return emptyList()
        val rows = runCatching { result[pairKey]?.jsonArray }.getOrNull()
            ?: return emptyList()
        return parseRows(rows, 1, open = 1, high = 2, low = 3, close = 4, volume = 6)
    }

    /**
     * OKX: {code: "0", data: [[openTimeMs, "open", "high",
     * "low", "close", "vol", ...]]}, newest-first. Codes:
     * 50011 rate limit, 51001 instrument does not exist.
     */
    fun parseOkxCandles(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return emptyList()
        val code = runCatching { obj["code"]?.jsonPrimitive?.content }
            .getOrNull()
        if (code != null && code != "0") {
            throw VenueEnvelopeException(
                when (code) {
                    "50011" -> VenueFailureKind.RATE_LIMIT
                    "51001", "51002" -> VenueFailureKind.PAIR_NOT_FOUND
                    else -> VenueFailureKind.BAD_DATA
                },
                "okx-$code",
            )
        }
        val rows = runCatching { obj["data"]?.jsonArray }.getOrNull()
            ?: return emptyList()
        return parseRows(rows, 1000, open = 1, high = 2, low = 3, close = 4, volume = 5)
    }

    /**
     * Bybit: {retCode: 0, result: {list: [[startMs, "open",
     * "high", "low", "close", "volume", "turnover"]]}},
     * newest-first. retCodes 10006/10018 are rate limits.
     */
    fun parseBybitKlines(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return emptyList()
        val retCode = runCatching {
            obj["retCode"]?.jsonPrimitive?.content?.toIntOrNull()
        }.getOrNull()
        if (retCode != null && retCode != 0) {
            throw VenueEnvelopeException(
                when (retCode) {
                    10006, 10018 -> VenueFailureKind.RATE_LIMIT
                    10001 -> VenueFailureKind.PAIR_NOT_FOUND
                    else -> VenueFailureKind.BAD_DATA
                },
                "bybit-$retCode",
            )
        }
        val rows = runCatching {
            obj["result"]?.jsonObject?.get("list")?.jsonArray
        }.getOrNull() ?: return emptyList()
        return parseRows(rows, 1000, open = 1, high = 2, low = 3, close = 4, volume = 5)
    }

    /**
     * Bitstamp: {data: {pair, ohlc: [{timestamp, open, high,
     * low, close, volume}]}}, oldest-first, string numbers.
     */
    fun parseBitstampOhlc(root: JsonElement): List<Candle> {
        val rows = runCatching {
            root.jsonObject["data"]?.jsonObject?.get("ohlc")?.jsonArray
        }.getOrNull() ?: return emptyList()
        return finish(rows.mapNotNull { row ->
            val obj = runCatching { row.jsonObject }.getOrNull()
                ?: return@mapNotNull null
            fun field(name: String): String? = runCatching {
                obj[name]?.jsonPrimitive?.content
            }.getOrNull()
            val sec = field("timestamp")?.toLongOrNull()
                ?: return@mapNotNull null
            val open = bd(field("open")) ?: return@mapNotNull null
            val high = bd(field("high")) ?: return@mapNotNull null
            val low = bd(field("low")) ?: return@mapNotNull null
            val close = bd(field("close")) ?: return@mapNotNull null
            Candle(sec, open, high, low, close, bd(field("volume")))
        })
    }

    /**
     * KuCoin: {code: "200000", data: [[epochSec, "open",
     * "close", "high", "low", "volume", "turnover"]]},
     * newest-first — close is the SECOND price field.
     */
    fun parseKucoinCandles(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return emptyList()
        val code = runCatching { obj["code"]?.jsonPrimitive?.content }
            .getOrNull()
        if (code != null && code != "200000") {
            throw VenueEnvelopeException(
                when {
                    code.startsWith("429") -> VenueFailureKind.RATE_LIMIT
                    code == "400100" -> VenueFailureKind.PAIR_NOT_FOUND
                    else -> VenueFailureKind.BAD_DATA
                },
                "kucoin-$code",
            )
        }
        val rows = runCatching { obj["data"]?.jsonArray }.getOrNull()
            ?: return emptyList()
        return parseRows(rows, 1, open = 1, high = 3, low = 4, close = 2, volume = 5)
    }

    /**
     * Bitget: {code: "00000", data: [[openTimeMs, "open",
     * "high", "low", "close", "baseVol", ...]]},
     * oldest-first. Code 42901/42902 are rate limits.
     */
    fun parseBitgetCandles(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return emptyList()
        val code = runCatching { obj["code"]?.jsonPrimitive?.content }
            .getOrNull()
        if (code != null && code != "00000") {
            throw VenueEnvelopeException(
                when {
                    code.startsWith("429") -> VenueFailureKind.RATE_LIMIT
                    code == "40034" -> VenueFailureKind.PAIR_NOT_FOUND
                    else -> VenueFailureKind.BAD_DATA
                },
                "bitget-$code",
            )
        }
        val rows = runCatching { obj["data"]?.jsonArray }.getOrNull()
            ?: return emptyList()
        return parseRows(rows, 1000, open = 1, high = 2, low = 3, close = 4, volume = 5)
    }

    /**
     * Gate: [[epochSec, "quoteVolume", "close", "high",
     * "low", "open", "baseVolume", closed]], oldest-first —
     * close first, open fifth. Errors arrive as an object
     * {label, message} (TOO_MANY_REQUESTS, INVALID_PARAM).
     */
    fun parseGateCandlesticks(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
        if (obj != null) {
            val label = runCatching {
                obj["label"]?.jsonPrimitive?.content
            }.getOrNull() ?: "gate-error"
            throw VenueEnvelopeException(envelopeKind(label), label)
        }
        return parseRows(
            rowsOf(root), 1, open = 5, high = 3, low = 4, close = 2, volume = 6,
        )
    }

    /**
     * Crypto.com: {code: 0, result: {data: [{t, o, h, l, c,
     * v}]}}, oldest-first, JSON numbers, t in millis.
     */
    fun parseCryptocomCandles(root: JsonElement): List<Candle> {
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return emptyList()
        val code = runCatching {
            obj["code"]?.jsonPrimitive?.content?.toIntOrNull()
        }.getOrNull()
        if (code != null && code != 0) {
            throw VenueEnvelopeException(
                if (code == 40004) {
                    VenueFailureKind.PAIR_NOT_FOUND
                } else {
                    VenueFailureKind.BAD_DATA
                },
                "cryptocom-$code",
            )
        }
        val rows = runCatching {
            obj["result"]?.jsonObject?.get("data")?.jsonArray
        }.getOrNull() ?: return emptyList()
        return finish(rows.mapNotNull { row ->
            val candle = runCatching { row.jsonObject }.getOrNull()
                ?: return@mapNotNull null
            fun field(name: String): String? = runCatching {
                candle[name]?.jsonPrimitive?.content
            }.getOrNull()
            val ms = field("t")?.toLongOrNull() ?: return@mapNotNull null
            val open = bd(field("o")) ?: return@mapNotNull null
            val high = bd(field("h")) ?: return@mapNotNull null
            val low = bd(field("l")) ?: return@mapNotNull null
            val close = bd(field("c")) ?: return@mapNotNull null
            Candle(ms / 1000, open, high, low, close, bd(field("v")))
        })
    }

    /**
     * Bitfinex: [[openTimeMs, open, close, high, low,
     * volume]], newest-first with sort=-1, JSON numbers —
     * close is the SECOND price field. Errors arrive as
     * ["error", code, message].
     */
    fun parseBitfinexCandles(root: JsonElement): List<Candle> {
        val rows = rowsOf(root)
        val firstCell = rows.firstOrNull()?.let {
            runCatching { it.jsonPrimitive.content }.getOrNull()
        }
        if (firstCell == "error") {
            val code = rows.getOrNull(1)?.let {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: "bitfinex-error"
            throw VenueEnvelopeException(
                if (code == "10020") {
                    VenueFailureKind.RATE_LIMIT
                } else {
                    VenueFailureKind.BAD_DATA
                },
                "bitfinex-$code",
            )
        }
        return parseRows(rows, 1000, open = 1, high = 3, low = 4, close = 2, volume = 5)
    }

    /** Pure parse for one venue leg; envelope errors throw. */
    fun parse(venue: ExchangeVenue, root: JsonElement): List<Candle> =
        when (venue) {
            ExchangeVenue.BINANCE, ExchangeVenue.MEXC -> parseBinanceKlines(root)
            ExchangeVenue.COINBASE -> parseCoinbaseCandles(root)
            ExchangeVenue.KRAKEN -> parseKrakenOhlc(root)
            ExchangeVenue.OKX -> parseOkxCandles(root)
            ExchangeVenue.BYBIT -> parseBybitKlines(root)
            ExchangeVenue.BITSTAMP -> parseBitstampOhlc(root)
            ExchangeVenue.KUCOIN -> parseKucoinCandles(root)
            ExchangeVenue.BITGET -> parseBitgetCandles(root)
            ExchangeVenue.GATE -> parseGateCandlesticks(root)
            ExchangeVenue.CRYPTOCOM -> parseCryptocomCandles(root)
            ExchangeVenue.BITFINEX -> parseBitfinexCandles(root)
        }

    /** Minimum candles for a publishable exchange series. */
    const val MIN_CANDLES: Int = 8

    /**
     * The sanity gates (ccxt.md §8): null = publishable, else
     * a short reason for logs/tests. All must pass, else the
     * caller falls through to the next source — never rescale,
     * never publish unchecked.
     *
     * [referenceUsd] is the page's own price (stats price, or
     * the row price provisionally): when known (> 0) the last
     * close must sit within +/-10% of it — tighter than the
     * factor-2 ChartSeriesSanity band because both sides claim
     * to be the same asset's USD price (USDT-quote depeg
     * guard). When [referenceUsd] is null/non-positive this
     * checks structure/freshness only, and the caller must
     * hold the series unpublished until a reference validates
     * it (WalletViewModel does exactly that).
     */
    fun rejectionReason(
        candles: List<Candle>,
        intervalSeconds: Long,
        nowEpochSeconds: Long,
        referenceUsd: BigDecimal?,
    ): String? {
        if (candles.size < MIN_CANDLES) return "too-few-candles"
        var previous = Long.MIN_VALUE
        for (candle in candles) {
            if (candle.epochSeconds <= previous) return "timestamps-not-increasing"
            previous = candle.epochSeconds
            if (candle.open.signum() <= 0 || candle.high.signum() <= 0 ||
                candle.low.signum() <= 0 || candle.close.signum() <= 0
            ) {
                return "non-positive-ohlc"
            }
            if (candle.high < maxOf(candle.open, candle.close)) return "high-below-open-close"
            if (candle.low > minOf(candle.open, candle.close)) return "low-above-open-close"
            val volume = candle.volume
            if (volume != null && volume.signum() < 0) return "negative-volume"
        }
        val last = candles.last()
        // Staleness: kills delisted/frozen pairs (the FTM case —
        // last candle Jan 2025). A live pair's current bucket
        // started < 1 interval ago; 2x allows one missed bucket
        // / venue lag. The future bound allows clock skew only.
        if (nowEpochSeconds - last.epochSeconds > 2 * intervalSeconds) {
            return "stale-last-candle"
        }
        if (last.epochSeconds - nowEpochSeconds > intervalSeconds) {
            return "future-last-candle"
        }
        val reference = referenceUsd?.takeIf { it.signum() > 0 }
        if (reference != null) {
            val low = reference.multiply(BigDecimal("0.9"))
            val high = reference.multiply(BigDecimal("1.1"))
            if (last.close < low || last.close > high) return "reference-mismatch"
        }
        return null
    }

    /** True when [candles] may publish against [referenceUsd] (must be known). */
    fun publishable(
        candles: List<Candle>,
        intervalSeconds: Long,
        nowEpochSeconds: Long,
        referenceUsd: BigDecimal?,
    ): Boolean =
        referenceUsd != null && referenceUsd.signum() > 0 &&
            rejectionReason(candles, intervalSeconds, nowEpochSeconds, referenceUsd) == null
}
