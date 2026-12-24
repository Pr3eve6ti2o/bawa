package com.bawa.wallet.market

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.net.HttpStatusException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * RETEST10H exchange tier (ccxt.md §8): allowlist identity,
 * venue parsers, sanity gates, Binance -> Coinbase fallback,
 * 451 session block cache, 120s cache, leg timeout, and the
 * FTM frozen-ticker removal. Fixtures mirror the live shapes
 * verified 16 Dec 2026 (findings/exchange-tier.md).
 */
class ExchangeTierTest {

    private val json = Json { ignoreUnknownKeys = true }

    // Aligned to 900s/3600s buckets so candle ages are exact.
    private val nowSec = 1_800_000_000L
    private var nowMillis = nowSec * 1000

    private fun binanceBody(
        count: Int = 96,
        intervalSec: Long = 900,
        close: String = "1400",
        lastStartSec: Long = nowSec,
    ): String {
        val rows = (0 until count).joinToString(",") { i ->
            val startMs = (lastStartSec - (count - 1 - i) * intervalSec) * 1000
            """[$startMs,"1390","1410","1380","$close","12.5",$startMs]"""
        }
        return "[$rows]"
    }

    private fun coinbaseBody(
        count: Int = 96,
        intervalSec: Long = 900,
        close: String = "1400",
        lastStartSec: Long = nowSec,
    ): String {
        // Newest-first, [sec, low, high, open, close, volume].
        val rows = (0 until count).joinToString(",") { i ->
            val start = lastStartSec - i * intervalSec
            """[$start,1380,1410,1390,$close,12.5]"""
        }
        return "[$rows]"
    }

    private fun service(
        timeoutMillis: Long = 4_000,
        fetcher: suspend (String) -> kotlinx.serialization.json.JsonElement,
    ): MarketService = MarketService(
        getElement = { throw IllegalStateException("DEX leg must not run") },
        exchangeGetElement = fetcher,
        exchangeTimeoutMillis = timeoutMillis,
        nowMillis = { nowMillis },
    )

    // ---------- parsers ----------

    @Test
    fun binanceParserOldestFirstStringNumbers() {
        val candles = ExchangeChartPolicy.parseBinanceKlines(
            json.parseToJsonElement(binanceBody(count = 3)),
        )
        assertEquals(3, candles.size)
        assertEquals(nowSec - 1800, candles.first().epochSeconds)
        assertEquals(nowSec, candles.last().epochSeconds)
        assertEquals(BigDecimal("1390"), candles.last().open)
        assertEquals(BigDecimal("1410"), candles.last().high)
        assertEquals(BigDecimal("1380"), candles.last().low)
        assertEquals(BigDecimal("1400"), candles.last().close)
        assertEquals(BigDecimal("12.5"), candles.last().volume)
    }

    @Test
    fun coinbaseParserNewestFirstFieldOrder() {
        val candles = ExchangeChartPolicy.parseCoinbaseCandles(
            json.parseToJsonElement(coinbaseBody(count = 3)),
        )
        assertEquals(3, candles.size)
        // Reversed to ascending; low/high/open/close pinned
        // by their distinct fixture values.
        assertEquals(nowSec - 1800, candles.first().epochSeconds)
        assertEquals(nowSec, candles.last().epochSeconds)
        assertEquals(BigDecimal("1380"), candles.last().low)
        assertEquals(BigDecimal("1410"), candles.last().high)
        assertEquals(BigDecimal("1390"), candles.last().open)
        assertEquals(BigDecimal("1400"), candles.last().close)
    }

    @Test
    fun parsersSkipMalformedRows() {
        val binance = ExchangeChartPolicy.parseBinanceKlines(
            json.parseToJsonElement(
                """[[${nowSec * 1000},"1","2","0.5","1.5","3"],["junk"],[1,2]]""",
            ),
        )
        assertEquals(1, binance.size)
        val coinbase = ExchangeChartPolicy.parseCoinbaseCandles(
            json.parseToJsonElement(
                """[[$nowSec,0.5,2,1,1.5,3],"junk",[1,2]]""",
            ),
        )
        assertEquals(1, coinbase.size)
        assertTrue(
            ExchangeChartPolicy.parseBinanceKlines(
                json.parseToJsonElement("""{"code":-1121}"""),
            ).isEmpty(),
        )
    }

    // ---------- allowlist identity ----------

    @Test
    fun allowlistNativeAndWrappedIdentities() {
        assertEquals("ETHUSDT", ExchangeChartPolicy.forEvm(1, null)?.binance)
        assertEquals("ETH-USD", ExchangeChartPolicy.forEvm(8453, null)?.coinbase)
        assertEquals("BNBUSDT", ExchangeChartPolicy.forEvm(204, null)?.binance)
        assertEquals("POLUSDT", ExchangeChartPolicy.forEvm(137, null)?.binance)
        // CELO is Binance-only (Coinbase 404 verified live).
        assertEquals("CELOUSDT", ExchangeChartPolicy.forEvm(42220, null)?.binance)
        assertNull(ExchangeChartPolicy.forEvm(42220, null)?.coinbase)
        // Wrapped forms map to the underlying, case-insensitively.
        assertEquals(
            "ETHUSDT",
            ExchangeChartPolicy.forEvm(
                1, "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            )?.binance,
        )
        assertEquals(
            "BTCUSDT",
            ExchangeChartPolicy.forEvm(
                1, "0x2260fac5e5542a773aa44fbcfedf7c193bc2c599",
            )?.binance,
        )
        assertEquals(
            "ARBUSDT",
            ExchangeChartPolicy.forEvm(
                42161, "0x912ce59144191c1204e64559fe8253a0e49e6548",
            )?.binance,
        )
        assertEquals(
            "SOLUSDT",
            ExchangeChartPolicy.forSolanaMint(ExchangeChartPolicy.WSOL_MINT)?.binance,
        )
    }

    @Test
    fun fakeEthContractGetsNoTier() {
        // Identity, never symbol: an arbitrary contract on
        // Ethereum (whatever its symbol() claims) is absent.
        assertNull(
            ExchangeChartPolicy.forEvm(
                1, "0x000000000000000000000000000000000000dead",
            ),
        )
        // The real WETH contract on the WRONG chain is absent.
        assertNull(
            ExchangeChartPolicy.forEvm(
                56, "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2",
            ),
        )
        // A custom chainId gets no native tier.
        assertNull(ExchangeChartPolicy.forEvm(999_999, null))
        // Custom / pump.fun mints get no tier.
        assertNull(ExchangeChartPolicy.forSolanaMint("SomePumpFunMint1111111111111111111111111"))
    }

    @Test
    fun excludedIdentitiesGetNoTier() {
        // Batch 1: MNT/OKB/xDAI/stable natives and bundled
        // stables JOINED the tier (audit A widening).
        assertEquals("MNTUSDT", ExchangeChartPolicy.forEvm(5000, null)?.binance)
        assertEquals("OKBUSDT", ExchangeChartPolicy.forEvm(196, null)?.binance)
        assertNull(ExchangeChartPolicy.forEvm(250, null)) // FTM: frozen pair
        assertEquals("DAIUSDT", ExchangeChartPolicy.forEvm(100, null)?.binance)
        assertEquals("USDCUSDT", ExchangeChartPolicy.forEvm(5042, null)?.binance)
        assertEquals(
            "USDCUSDT",
            ExchangeChartPolicy.forEvm(
                1, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
            )?.binance,
        )
        assertNull(
            ExchangeChartPolicy.forEvm(
                5000, "0x78c1b0c915c4faa5fffA6cAbf0219da63d7f4cb8".lowercase(),
            ),
        )
    }

    // ---------- sanity gates ----------

    private fun candle(
        sec: Long,
        open: String = "1390",
        high: String = "1410",
        low: String = "1380",
        close: String = "1400",
    ) = Candle(
        sec, BigDecimal(open), BigDecimal(high), BigDecimal(low),
        BigDecimal(close), BigDecimal.ONE,
    )

    private fun series(count: Int = 96, lastStartSec: Long = nowSec): List<Candle> =
        (0 until count).map { candle(lastStartSec - (count - 1 - it) * 900) }

    @Test
    fun staleLastCandleRejectedFtmCase() {
        // FTMUSDT's last candle: 12 Jan 2025, close 0.6994.
        val frozen = series(lastStartSec = 1_736_736_300L)
        assertEquals(
            "stale-last-candle",
            ExchangeChartPolicy.rejectionReason(frozen, 900, nowSec, null),
        )
        assertFalse(
            ExchangeChartPolicy.publishable(
                frozen, 900, nowSec, BigDecimal("0.6994"),
            ),
        )
    }

    @Test
    fun sanityGatesRejectBadSeries() {
        assertEquals(
            "too-few-candles",
            ExchangeChartPolicy.rejectionReason(series(count = 7), 900, nowSec, null),
        )
        val duplicate = series().toMutableList().also { it[10] = it[9] }
        assertEquals(
            "timestamps-not-increasing",
            ExchangeChartPolicy.rejectionReason(duplicate, 900, nowSec, null),
        )
        val highBelowClose = series().toMutableList().also {
            it[it.lastIndex] = candle(nowSec, high = "1395")
        }
        assertEquals(
            "high-below-open-close",
            ExchangeChartPolicy.rejectionReason(highBelowClose, 900, nowSec, null),
        )
        val lowAboveOpen = series().toMutableList().also {
            it[it.lastIndex] = candle(nowSec, low = "1395")
        }
        assertEquals(
            "low-above-open-close",
            ExchangeChartPolicy.rejectionReason(lowAboveOpen, 900, nowSec, null),
        )
        val zeroClose = series().toMutableList().also {
            it[it.lastIndex] = candle(nowSec, close = "0", low = "0")
        }
        assertEquals(
            "non-positive-ohlc",
            ExchangeChartPolicy.rejectionReason(zeroClose, 900, nowSec, null),
        )
        val future = series(lastStartSec = nowSec + 3600)
        assertEquals(
            "future-last-candle",
            ExchangeChartPolicy.rejectionReason(future, 900, nowSec, null),
        )
        assertNull(
            ExchangeChartPolicy.rejectionReason(series(), 900, nowSec, null),
        )
    }

    @Test
    fun referenceBandIsPlusMinusTenPercent() {
        val candles = series() // last close 1400
        assertTrue(
            ExchangeChartPolicy.publishable(candles, 900, nowSec, BigDecimal("1400")),
        )
        // 1400 within +/-10% of 1300 (1170..1430).
        assertTrue(
            ExchangeChartPolicy.publishable(candles, 900, nowSec, BigDecimal("1300")),
        )
        // 1400 outside +/-10% of 1200 (1080..1320): rejected,
        // even though the factor-2 band would have passed it.
        assertEquals(
            "reference-mismatch",
            ExchangeChartPolicy.rejectionReason(
                candles, 900, nowSec, BigDecimal("1200"),
            ),
        )
        // Never publish unchecked: no reference, no publish.
        assertFalse(ExchangeChartPolicy.publishable(candles, 900, nowSec, null))
        assertFalse(
            ExchangeChartPolicy.publishable(candles, 900, nowSec, BigDecimal.ZERO),
        )
    }

    @Test
    fun urlsAndIntervalsPerRange() {
        assertEquals(
            "https://api.binance.com/api/v3/klines?symbol=ETHUSDT&interval=15m&limit=96",
            ExchangeChartPolicy.binanceUrl("ETHUSDT", ChartRange.H24),
        )
        assertTrue(
            ExchangeChartPolicy.binanceUrl("ETHUSDT", ChartRange.D7)
                .contains("interval=4h&limit=42"),
        )
        assertTrue(
            ExchangeChartPolicy.binanceUrl("ETHUSDT", ChartRange.D30)
                .contains("interval=1d&limit=30"),
        )
        val coinbase = ExchangeChartPolicy.coinbaseUrl("ETH-USD", ChartRange.D7, nowSec)
        assertTrue(coinbase.startsWith(
            "https://api.exchange.coinbase.com/products/ETH-USD/candles?granularity=3600",
        ))
        assertTrue(coinbase.contains("&start=") && coinbase.contains("&end="))
        assertEquals(
            14_400L,
            ExchangeChartPolicy.intervalSeconds(ExchangeVenue.BINANCE, ChartRange.D7),
        )
        assertEquals(
            3_600L,
            ExchangeChartPolicy.intervalSeconds(ExchangeVenue.COINBASE, ChartRange.D7),
        )
    }

    // ---------- service fallback / cache / block ----------

    @Test
    fun binancePrimarySuccessSkipsCoinbase() = runBlocking {
        val urls = mutableListOf<String>()
        val result = service { url ->
            urls += url
            json.parseToJsonElement(binanceBody())
        }.fetchExchangeChartData(
            ExchangeChartPolicy.forEvm(1, null), ChartRange.H24, BigDecimal("1400"),
        )
        assertNotNull(result)
        assertEquals(ExchangeVenue.BINANCE, result!!.venue)
        assertEquals(96, result.candles.size)
        assertEquals(96, result.points.size)
        assertEquals(BigDecimal("1400"), result.points.last().close)
        assertEquals(1, urls.size)
        assertTrue(urls.single().contains("api.binance.com"))
    }

    @Test
    fun geoBlock451FallsThroughAndSessionCaches() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if (url.contains("binance")) {
                throw HttpStatusException(451, null, "api.binance.com")
            }
            json.parseToJsonElement(
                coinbaseBody(
                    count = if (url.contains("granularity=3600")) 168 else 96,
                    intervalSec = if (url.contains("granularity=3600")) 3600 else 900,
                ),
            )
        }
        val symbols = ExchangeChartPolicy.forEvm(1, null)
        val first = svc.fetchExchangeChartData(symbols, ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, first!!.venue)
        assertEquals(2, urls.size)
        // Second load (different range, so no series cache):
        // Binance is session-blocked and not retried.
        val second = svc.fetchExchangeChartData(symbols, ChartRange.D7, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, second!!.venue)
        assertEquals(3, urls.size)
        assertTrue(urls.last().contains("coinbase"))
        // After the ~1h block expires Binance is tried again
        // (and 451s again here, falling through once more).
        nowMillis += MarketService.VENUE_BLOCK_MILLIS + 60_000
        val third = svc.fetchExchangeChartData(symbols, ChartRange.D30, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, third!!.venue)
        assertTrue(urls.any { it.contains("binance") && it.contains("interval=1d") })
    }

    @Test
    fun sanityFailFallsThroughToCoinbase() = runBlocking {
        val result = service { url ->
            if (url.contains("binance")) {
                // Wrong-scale series vs the 1400 reference.
                json.parseToJsonElement(binanceBody(close = "100"))
            } else {
                json.parseToJsonElement(coinbaseBody())
            }
        }.fetchExchangeChartData(
            ExchangeChartPolicy.forEvm(1, null), ChartRange.H24, BigDecimal("1400"),
        )
        assertEquals(ExchangeVenue.COINBASE, result!!.venue)
    }

    @Test
    fun cache120sServesRangeReentryWithoutNetwork() = runBlocking {
        var calls = 0
        val svc = service {
            calls++
            json.parseToJsonElement(binanceBody())
        }
        val symbols = ExchangeChartPolicy.forEvm(1, null)
        assertNotNull(svc.fetchExchangeChartData(symbols, ChartRange.H24, BigDecimal("1400")))
        assertNotNull(svc.fetchExchangeChartData(symbols, ChartRange.H24, BigDecimal("1400")))
        assertEquals(1, calls)
        // Past the 120s TTL the leg refetches (candles are
        // still fresh: last bucket started at nowSec).
        nowMillis += MarketService.OHLCV_CACHE_MILLIS + 1000
        assertNotNull(svc.fetchExchangeChartData(symbols, ChartRange.H24, BigDecimal("1400")))
        assertEquals(2, calls)
    }

    @Test
    fun legTimeoutFallsThroughToCoinbase() = runBlocking {
        val result = service(
            fetcher = { url ->
                if (url.contains("binance")) delay(5_000)
                json.parseToJsonElement(coinbaseBody())
            },
            timeoutMillis = 50,
        ).fetchExchangeChartData(
            ExchangeChartPolicy.forEvm(1, null), ChartRange.H24, BigDecimal("1400"),
        )
        assertEquals(ExchangeVenue.COINBASE, result!!.venue)
    }

    @Test
    fun noSymbolsMeansNoNetwork() = runBlocking {
        var calls = 0
        val result = service {
            calls++
            json.parseToJsonElement(binanceBody())
        }.fetchExchangeChartData(null, ChartRange.H24, BigDecimal("1400"))
        assertNull(result)
        assertEquals(0, calls)
    }

    @Test
    fun unknownReferenceHoldsSeriesUntilStatsValidate() = runBlocking {
        val result = service {
            json.parseToJsonElement(binanceBody())
        }.fetchExchangeChartData(
            ExchangeChartPolicy.forEvm(1, null), ChartRange.H24, null,
        )
        assertNotNull(result)
        // Held: not publishable without a reference...
        assertFalse(
            ExchangeChartPolicy.publishable(
                result!!.candles, result.intervalSeconds, nowSec, null,
            ),
        )
        // ...publishable once the stats price validates it.
        assertTrue(
            ExchangeChartPolicy.publishable(
                result.candles, result.intervalSeconds, nowSec, BigDecimal("1410"),
            ),
        )
    }

    @Test
    fun bothVenuesFailReturnsNullForDexFallback() = runBlocking {
        val svc = service { url ->
            throw HttpStatusException(500, null, "host")
        }
        val result = svc.fetchExchangeChartData(
            ExchangeChartPolicy.forEvm(1, null), ChartRange.H24, BigDecimal("1400"),
        )
        assertNull(result)
        assertNotNull(svc.lastExchangeFailure)
    }

    // ---------- FTM frozen price ----------

    @Test
    fun ftmNativeStatsNeverReadsFrozenBinanceTicker() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = MarketService(getElement = { url ->
            urls += url
            json.parseToJsonElement("""{"symbol":"FTMUSDT","price":"0.6994"}""")
        })
        val stats = svc.fetchStats(Chain.byIdOrNull(250)!!, null)
        // No DEX slug for Fantom and no spot leg any more:
        // honest null, and Binance was never asked.
        assertNull(stats)
        assertTrue(urls.none { it.contains("binance") })
    }
}
