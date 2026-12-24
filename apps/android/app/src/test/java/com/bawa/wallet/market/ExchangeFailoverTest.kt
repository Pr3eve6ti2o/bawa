package com.bawa.wallet.market

import com.bawa.wallet.net.HttpStatusException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * Batch 14 CCXT failover: twelve keyless venues, one
 * unified candle model, automatic failover with classified
 * cooldowns and no user action. Fault injection drives the
 * real [MarketService.fetchExchangeChartData] walk through
 * geo-block, rate-limit (HTTP + envelope), quota/credit,
 * server, timeout, empty, malformed and sanity failures in
 * one load; coverage/URL/parser pins keep the verified
 * 17 Dec 2026 live matrix from drifting silently.
 */
class ExchangeFailoverTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val nowSec = 1_800_000_000L
    private var nowMillis = nowSec * 1000

    // ---------- fixture bodies per venue ----------

    private fun rangeOf(url: String): ChartRange = when {
        url.contains("granularity=3600") || url.contains("interval=240") ||
            url.contains("interval=4h") || url.contains("type=4hour") ||
            url.contains("bar=4H") || url.contains("step=14400") ||
            url.contains("granularity=4h") || url.contains("timeframe=4h") ||
            url.contains("trade:4h") -> ChartRange.D7
        url.contains("granularity=86400") || url.contains("interval=D") ||
            url.contains("interval=1d") || url.contains("type=1day") ||
            url.contains("bar=1Dutc") || url.contains("step=86400") ||
            url.contains("granularity=1day") || url.contains("timeframe=1D") ||
            url.contains("trade:1D") -> ChartRange.D30
        else -> ChartRange.H24
    }

    private fun venueOf(url: String): ExchangeVenue =
        ExchangeVenue.entries.first { url.contains(it.host) }

    /** A valid series body for [venue] at [range], close 1400. */
    private fun body(venue: ExchangeVenue, range: ChartRange): String {
        val count = ExchangeChartPolicy.candleCount(venue, range)
        val interval = ExchangeChartPolicy.intervalSeconds(venue, range)
        val starts = (0 until count).map { nowSec - (count - 1 - it) * interval }
        return when (venue) {
            ExchangeVenue.BINANCE, ExchangeVenue.MEXC ->
                starts.joinToString(",", "[", "]") {
                    """[${it * 1000},"1390","1410","1380","1400","12.5"]"""
                }
            ExchangeVenue.COINBASE ->
                starts.reversed().joinToString(",", "[", "]") {
                    """[$it,1380,1410,1390,1400,12.5]"""
                }
            ExchangeVenue.KRAKEN ->
                """{"error":[],"result":{"ETHUSD":[""" +
                    starts.joinToString(",") {
                        """[$it,"1390","1410","1380","1400","1395","12.5",7]"""
                    } + """],"last":$nowSec}}"""
            ExchangeVenue.OKX ->
                """{"code":"0","data":[""" +
                    starts.reversed().joinToString(",") {
                        """["${it * 1000}","1390","1410","1380","1400","12.5"]"""
                    } + "]}"
            ExchangeVenue.BYBIT ->
                """{"retCode":0,"result":{"list":[""" +
                    starts.reversed().joinToString(",") {
                        """["${it * 1000}","1390","1410","1380","1400","12.5","17500"]"""
                    } + "]}}"
            ExchangeVenue.BITSTAMP ->
                """{"data":{"pair":"ETH/USD","ohlc":[""" +
                    starts.joinToString(",") {
                        """{"timestamp":"$it","open":"1390","high":"1410",""" +
                            """"low":"1380","close":"1400","volume":"12.5"}"""
                    } + "]}}"
            ExchangeVenue.KUCOIN ->
                """{"code":"200000","data":[""" +
                    starts.reversed().joinToString(",") {
                        """["$it","1390","1400","1410","1380","12.5","17500"]"""
                    } + "]}"
            ExchangeVenue.BITGET ->
                """{"code":"00000","data":[""" +
                    starts.joinToString(",") {
                        """["${it * 1000}","1390","1410","1380","1400","12.5"]"""
                    } + "]}"
            ExchangeVenue.GATE ->
                starts.joinToString(",", "[", "]") {
                    """["$it","17500","1400","1410","1380","1390","12.5","true"]"""
                }
            ExchangeVenue.CRYPTOCOM ->
                """{"code":0,"result":{"data":[""" +
                    starts.joinToString(",") {
                        """{"t":${it * 1000},"o":1390,"h":1410,"l":1380,"c":1400,"v":12.5}"""
                    } + "]}}"
            ExchangeVenue.BITFINEX ->
                starts.reversed().joinToString(",", "[", "]") {
                    """[${it * 1000},1390,1400,1410,1380,12.5]"""
                }
        }
    }

    private fun service(
        timeoutMillis: Long = 4_000,
        budgetMillis: Long = MarketService.EXCHANGE_BUDGET_MILLIS,
        fetcher: suspend (String) -> kotlinx.serialization.json.JsonElement,
    ): MarketService = MarketService(
        getElement = { throw IllegalStateException("DEX leg must not run") },
        exchangeGetElement = fetcher,
        exchangeTimeoutMillis = timeoutMillis,
        exchangeBudgetMillis = budgetMillis,
        nowMillis = { nowMillis },
    )

    private fun eth() = ExchangeChartPolicy.forEvm(1, null)!!
    private fun celo() = ExchangeChartPolicy.forEvm(42220, null)!!

    // ---------- verified coverage / symbols / urls ----------

    @Test
    fun verifiedCoveragePerAsset() {
        assertEquals(12, eth().venues.size)
        assertEquals(12, ExchangeChartPolicy.forEvm(42161,
            "0x912ce59144191c1204e64559fe8253a0e49e6548")!!.venues.size) // ARB
        assertEquals(12, ExchangeChartPolicy.forSolanaMint(
            ExchangeChartPolicy.WSOL_MINT)!!.venues.size) // SOL
        // CELO: no Coinbase/Bitstamp/Crypto.com/Bitfinex pair.
        assertEquals(
            setOf(
                ExchangeVenue.BINANCE, ExchangeVenue.KRAKEN,
                ExchangeVenue.OKX, ExchangeVenue.BYBIT,
                ExchangeVenue.MEXC, ExchangeVenue.KUCOIN,
                ExchangeVenue.BITGET, ExchangeVenue.GATE,
            ),
            celo().venues.toSet(),
        )
        // BNB/MON/HYPE/XPL/S: no Crypto.com, no Bitfinex.
        for (chain in listOf(56L, 143L, 999L, 9745L, 146L)) {
            val symbols = ExchangeChartPolicy.forEvm(chain, null)!!
            assertEquals(10, symbols.venues.size)
            assertNull(symbols.symbolFor(ExchangeVenue.CRYPTOCOM))
            assertNull(symbols.symbolFor(ExchangeVenue.BITFINEX))
        }
        // OP: Crypto.com yes, Bitfinex no.
        val op = ExchangeChartPolicy.forEvm(
            10, "0x4200000000000000000000000000000000000042",
        )!!
        assertEquals(11, op.venues.size)
        assertNotNull(op.symbolFor(ExchangeVenue.CRYPTOCOM))
        assertNull(op.symbolFor(ExchangeVenue.BITFINEX))
    }

    @Test
    fun symbolSpellingsPerVenue() {
        val btc = ExchangeChartPolicy.forEvm(
            1, "0x2260fac5e5542a773aa44fbcfedf7c193bc2c599",
        )!!
        assertEquals("XBTUSD", btc.symbolFor(ExchangeVenue.KRAKEN))
        assertEquals("tBTCUSD", btc.symbolFor(ExchangeVenue.BITFINEX))
        assertEquals("btcusd", btc.symbolFor(ExchangeVenue.BITSTAMP))
        assertEquals("BTC_USDT", btc.symbolFor(ExchangeVenue.GATE))
        assertEquals("BTC-USDT", btc.symbolFor(ExchangeVenue.OKX))
        assertEquals("BTC-USD", btc.symbolFor(ExchangeVenue.COINBASE))
        assertEquals("ETHUSDT", eth().binance)
        assertEquals("ETH-USD", eth().coinbase)
    }

    @Test
    fun urlsPerVenueAndRange() {
        fun url(venue: ExchangeVenue, range: ChartRange): String =
            ExchangeChartPolicy.urlFor(
                venue, eth().symbolFor(venue)!!, range, nowSec,
            )
        assertTrue(url(ExchangeVenue.KRAKEN, ChartRange.H24)
            .contains("pair=ETHUSD&interval=15&since="))
        assertTrue(url(ExchangeVenue.KRAKEN, ChartRange.D30)
            .contains("interval=1440"))
        assertTrue(url(ExchangeVenue.OKX, ChartRange.D30)
            .contains("bar=1Dutc"))
        assertTrue(url(ExchangeVenue.BYBIT, ChartRange.D7)
            .contains("category=spot&symbol=ETHUSDT&interval=240&limit=42"))
        assertTrue(url(ExchangeVenue.BITSTAMP, ChartRange.D7)
            .contains("/ohlc/ethusd/?step=14400&limit=42"))
        assertTrue(url(ExchangeVenue.KUCOIN, ChartRange.D7)
            .contains("type=4hour&symbol=ETH-USDT"))
        assertTrue(url(ExchangeVenue.BITGET, ChartRange.H24)
            .contains("granularity=15min&limit=96"))
        assertTrue(url(ExchangeVenue.GATE, ChartRange.H24)
            .contains("currency_pair=ETH_USDT&interval=15m&limit=96"))
        assertTrue(url(ExchangeVenue.CRYPTOCOM, ChartRange.D30)
            .contains("instrument_name=ETH_USDT&timeframe=1D&count=30"))
        assertTrue(url(ExchangeVenue.BITFINEX, ChartRange.H24)
            .contains("trade:15m:tETHUSD/hist?limit=96&sort=-1"))
        assertTrue(url(ExchangeVenue.MEXC, ChartRange.D30)
            .contains("symbol=ETHUSDT&interval=1d&limit=30"))
        // Every venue host is the URL's host (disclosure list key).
        for (venue in ExchangeVenue.entries) {
            assertTrue(url(venue, ChartRange.H24)
                .startsWith("https://${venue.host}/"))
        }
    }

    // ---------- parsers: field order + envelopes ----------

    @Test
    fun everyVenueParserReadsUnifiedCandle() {
        for (venue in ExchangeVenue.entries) {
            val candles = ExchangeChartPolicy.parse(
                venue, json.parseToJsonElement(body(venue, ChartRange.H24)),
            )
            assertEquals("$venue count", 96, candles.size)
            assertEquals("$venue ascending", nowSec, candles.last().epochSeconds)
            assertEquals("$venue open", BigDecimal("1390"), candles.last().open)
            assertEquals("$venue high", BigDecimal("1410"), candles.last().high)
            assertEquals("$venue low", BigDecimal("1380"), candles.last().low)
            assertEquals("$venue close", BigDecimal("1400"), candles.last().close)
            assertEquals("$venue volume", BigDecimal("12.5"), candles.last().volume)
            assertNull(
                "$venue sanity",
                ExchangeChartPolicy.rejectionReason(
                    candles, 900, nowSec, BigDecimal("1400"),
                ),
            )
        }
    }

    @Test
    fun envelopeErrorsClassifyByKind() {
        fun kindOf(venue: ExchangeVenue, raw: String): VenueFailureKind {
            try {
                ExchangeChartPolicy.parse(venue, json.parseToJsonElement(raw))
                fail("expected envelope throw for $venue")
            } catch (e: VenueEnvelopeException) {
                return e.kind
            }
            error("unreachable")
        }
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.KRAKEN, """{"error":["EAPI:Rate limit exceeded"]}"""))
        assertEquals(VenueFailureKind.PAIR_NOT_FOUND, kindOf(
            ExchangeVenue.KRAKEN, """{"error":["EQuery:Unknown asset pair"]}"""))
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.OKX, """{"code":"50011","msg":"rate limit"}"""))
        assertEquals(VenueFailureKind.PAIR_NOT_FOUND, kindOf(
            ExchangeVenue.OKX, """{"code":"51001","msg":"does not exist"}"""))
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.BYBIT, """{"retCode":10006,"retMsg":"too many"}"""))
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.GATE, """{"label":"TOO_MANY_REQUESTS"}"""))
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.KUCOIN, """{"code":"429000","msg":"Too Many Requests"}"""))
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.BITGET, """{"code":"42901","msg":"rate limit"}"""))
        assertEquals(VenueFailureKind.PAIR_NOT_FOUND, kindOf(
            ExchangeVenue.CRYPTOCOM, """{"code":40004,"message":"Invalid"}"""))
        assertEquals(VenueFailureKind.RATE_LIMIT, kindOf(
            ExchangeVenue.BITFINEX, """["error",10020,"ratelimit"]"""))
    }

    // ---------- classification + cooldown math (pure) ----------

    @Test
    fun classificationAndCooldownMath() {
        fun kind(code: Int) =
            VenueFailoverPolicy.classify(HttpStatusException(code, null, "h"))
        assertEquals(VenueFailureKind.RATE_LIMIT, kind(429))
        assertEquals(VenueFailureKind.RATE_LIMIT, kind(418))
        assertEquals(VenueFailureKind.CREDIT_QUOTA, kind(402))
        assertEquals(VenueFailureKind.GEO_BLOCK, kind(451))
        assertEquals(VenueFailureKind.GEO_BLOCK, kind(403))
        assertEquals(VenueFailureKind.PAIR_NOT_FOUND, kind(404))
        assertEquals(VenueFailureKind.SERVER, kind(503))
        assertEquals(VenueFailureKind.NETWORK,
            VenueFailoverPolicy.classify(java.io.IOException("dns")))
        assertTrue(VenueFailoverPolicy.venueScoped(VenueFailureKind.RATE_LIMIT))
        assertFalse(VenueFailoverPolicy.venueScoped(VenueFailureKind.SANITY))
        assertFalse(VenueFailoverPolicy.venueScoped(VenueFailureKind.EMPTY))
        // Escalation doubles, caps hold.
        assertEquals(60_000L, VenueFailoverPolicy.cooldownMillis(
            VenueFailureKind.RATE_LIMIT, 1))
        assertEquals(120_000L, VenueFailoverPolicy.cooldownMillis(
            VenueFailureKind.RATE_LIMIT, 2))
        assertEquals(15 * 60_000L, VenueFailoverPolicy.cooldownMillis(
            VenueFailureKind.RATE_LIMIT, 9))
        assertEquals(30 * 60_000L, VenueFailoverPolicy.cooldownMillis(
            VenueFailureKind.CREDIT_QUOTA, 1))
        // Retry-After wins when longer, capped at 5 minutes.
        assertEquals(180_000L, VenueFailoverPolicy.cooldownMillis(
            VenueFailureKind.RATE_LIMIT, 1, retryAfterMillis = 180_000))
        assertEquals(300_000L, VenueFailoverPolicy.cooldownMillis(
            VenueFailureKind.RATE_LIMIT, 1, retryAfterMillis = 3_600_000))
    }

    @Test
    fun healthTrackerScopesDemotionAndRecovery() {
        val tracker = VenueHealthTracker()
        val t0 = nowMillis
        // Pair-scoped failure cools only that pair.
        tracker.recordFailure(
            ExchangeVenue.BINANCE, "CELOUSDT",
            VenueFailureKind.SANITY, t0,
        )
        assertTrue(tracker.isCooledDown(ExchangeVenue.BINANCE, "CELOUSDT", t0))
        assertFalse(tracker.isCooledDown(ExchangeVenue.BINANCE, "ETHUSDT", t0))
        // Venue-scoped failure cools every pair + demotes (timeout).
        tracker.recordFailure(
            ExchangeVenue.BINANCE, "ETHUSDT",
            VenueFailureKind.TIMEOUT, t0,
        )
        assertTrue(tracker.isCooledDown(ExchangeVenue.BINANCE, "ETHUSDT", t0))
        val ordered = tracker.ordered(
            listOf(ExchangeVenue.BINANCE, ExchangeVenue.COINBASE), t0,
        )
        assertEquals(ExchangeVenue.COINBASE, ordered.first())
        // Rate-limit failure does not demote (recovery probe order).
        val tracker2 = VenueHealthTracker()
        tracker2.recordFailure(
            ExchangeVenue.BINANCE, "ETHUSDT",
            VenueFailureKind.RATE_LIMIT, t0,
        )
        assertEquals(
            ExchangeVenue.BINANCE,
            tracker2.ordered(
                listOf(ExchangeVenue.BINANCE, ExchangeVenue.COINBASE),
                t0 + 61_000,
            ).first(),
        )
        // Success clears streak/cooldown; slow success demotes.
        tracker.recordSuccess(ExchangeVenue.BINANCE, "ETHUSDT", t0, 120)
        assertFalse(tracker.isCooledDown(ExchangeVenue.BINANCE, "ETHUSDT", t0))
        assertEquals(0, tracker.state(ExchangeVenue.BINANCE).consecutiveFailures)
        assertEquals(120L, tracker.state(ExchangeVenue.BINANCE).latencyEwmaMillis)
        tracker.recordSuccess(ExchangeVenue.BINANCE, "ETHUSDT", t0, 3_000)
        assertEquals(
            ExchangeVenue.COINBASE,
            tracker.ordered(
                listOf(ExchangeVenue.BINANCE, ExchangeVenue.COINBASE), t0,
            ).first(),
        )
        // Pacing wait math.
        tracker.recordCall(ExchangeVenue.KRAKEN, t0)
        assertEquals(1_000L, tracker.pacingWaitMillis(
            ExchangeVenue.KRAKEN, t0, 1_000))
        assertEquals(0L, tracker.pacingWaitMillis(
            ExchangeVenue.KRAKEN, t0 + 1_000, 1_000))
    }

    // ---------- fault-injection walk ----------

    @Test
    fun faultInjectionWalkServesFromNinthVenue() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service(timeoutMillis = 60) { url ->
            urls += url
            when (venueOf(url)) {
                ExchangeVenue.BINANCE ->
                    throw HttpStatusException(451, null, "api.binance.com")
                ExchangeVenue.COINBASE ->
                    throw HttpStatusException(429, 120_000, "api.exchange.coinbase.com")
                ExchangeVenue.KRAKEN -> json.parseToJsonElement(
                    """{"error":["EAPI:Rate limit exceeded"]}""")
                ExchangeVenue.OKX ->
                    throw HttpStatusException(503, null, "www.okx.com")
                ExchangeVenue.BYBIT -> {
                    delay(5_000)
                    json.parseToJsonElement(body(ExchangeVenue.BYBIT, ChartRange.H24))
                }
                ExchangeVenue.BITSTAMP -> json.parseToJsonElement(
                    """{"data":{"pair":"ETH/USD","ohlc":[]}}""")
                ExchangeVenue.MEXC -> json.parseToJsonElement(
                    // Wrong-scale series vs the 1400 reference.
                    body(ExchangeVenue.MEXC, ChartRange.H24)
                        .replace("1400", "100"),
                )
                ExchangeVenue.KUCOIN ->
                    // Plain-text geo refusal: not JSON at all.
                    json.parseToJsonElement(
                        "Sorry! Your IP is from restricted area",
                    )
                else -> json.parseToJsonElement(
                    body(venueOf(url), rangeOf(url)),
                )
            }
        }
        val result = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"),
        )
        assertNotNull(result)
        assertEquals(ExchangeVenue.BITGET, result!!.venue)
        assertEquals(96, result.candles.size)
        // The walk visited venues in static priority order.
        assertEquals(
            listOf(
                ExchangeVenue.BINANCE, ExchangeVenue.COINBASE,
                ExchangeVenue.KRAKEN, ExchangeVenue.OKX,
                ExchangeVenue.BYBIT, ExchangeVenue.BITSTAMP,
                ExchangeVenue.MEXC, ExchangeVenue.KUCOIN,
                ExchangeVenue.BITGET,
            ),
            urls.map { venueOf(it) },
        )
        // Each failure cooled its scope; Bitget is healthy.
        val health = svc.venueHealth
        assertEquals(VenueFailureKind.GEO_BLOCK,
            health.state(ExchangeVenue.BINANCE).lastFailureKind)
        assertEquals(VenueFailureKind.RATE_LIMIT,
            health.state(ExchangeVenue.COINBASE).lastFailureKind)
        assertEquals(VenueFailureKind.RATE_LIMIT,
            health.state(ExchangeVenue.KRAKEN).lastFailureKind)
        assertEquals(VenueFailureKind.SERVER,
            health.state(ExchangeVenue.OKX).lastFailureKind)
        assertEquals(VenueFailureKind.TIMEOUT,
            health.state(ExchangeVenue.BYBIT).lastFailureKind)
        assertEquals(VenueFailureKind.EMPTY,
            health.state(ExchangeVenue.BITSTAMP).lastFailureKind)
        assertEquals(VenueFailureKind.SANITY,
            health.state(ExchangeVenue.MEXC).lastFailureKind)
        assertEquals(VenueFailureKind.BAD_DATA,
            health.state(ExchangeVenue.KUCOIN).lastFailureKind)
        assertTrue(health.isCooledDown(
            ExchangeVenue.BINANCE, "ETHUSDT", nowMillis))
        // Pair-scoped: MEXC still serves another asset.
        assertFalse(health.isCooledDown(
            ExchangeVenue.MEXC, "SOLUSDT", nowMillis))
        assertNull(svc.lastExchangeFailure)
    }

    @Test
    fun creditQuota402CoolsVenueLongAndFailsOver() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if (venueOf(url) == ExchangeVenue.BINANCE) {
                throw HttpStatusException(402, null, "api.binance.com")
            }
            json.parseToJsonElement(body(venueOf(url), rangeOf(url)))
        }
        val first = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, first!!.venue)
        assertEquals(VenueFailureKind.CREDIT_QUOTA,
            svc.venueHealth.state(ExchangeVenue.BINANCE).lastFailureKind)
        // Ten minutes later (past rate-limit/server cooldowns)
        // the quota-cooled venue is still skipped, no user action.
        nowMillis += 10 * 60_000
        val second = svc.fetchExchangeChartData(
            eth(), ChartRange.D7, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, second!!.venue)
        assertEquals(1, urls.count { venueOf(it) == ExchangeVenue.BINANCE })
    }

    @Test
    fun allVenuesFailReturnsNullAndNextLoadCostsNoNetwork() = runBlocking {
        var calls = 0
        val svc = service { url ->
            calls++
            throw HttpStatusException(503, null, venueOf(url).host)
        }
        val result = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertNull(result)
        assertEquals(12, calls)
        assertNotNull(svc.lastExchangeFailure)
        // Immediate re-entry: every venue is cooling down, so
        // the DEX fallback is reached with zero network.
        val again = svc.fetchExchangeChartData(
            eth(), ChartRange.D7, BigDecimal("1400"))
        assertNull(again)
        assertEquals(12, calls)
        // After the server cooldown (30s) venues are probed again.
        nowMillis += 31_000
        val probed = svc.fetchExchangeChartData(
            eth(), ChartRange.D30, BigDecimal("1400"))
        assertNull(probed)
        assertTrue(calls > 12)
    }

    @Test
    fun demotedVenueRecoversAfterDemotionWindow() = runBlocking {
        val urls = mutableListOf<String>()
        var binanceFails = true
        val svc = service { url ->
            urls += url
            if (venueOf(url) == ExchangeVenue.BINANCE && binanceFails) {
                throw HttpStatusException(500, null, "api.binance.com")
            }
            json.parseToJsonElement(body(venueOf(url), rangeOf(url)))
        }
        val first = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, first!!.venue)
        binanceFails = false
        // Cooldown (30s) expired but demotion (5m) holds:
        // Coinbase goes first and Binance is not called.
        nowMillis += 31_000
        urls.clear()
        val second = svc.fetchExchangeChartData(
            eth(), ChartRange.D7, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, second!!.venue)
        assertTrue(urls.none { venueOf(it) == ExchangeVenue.BINANCE })
        // Past demotion + cache: Binance is primary again.
        nowMillis += 6 * 60_000
        urls.clear()
        val third = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.BINANCE, third!!.venue)
        assertEquals(ExchangeVenue.BINANCE, venueOf(urls.first()))
    }

    @Test
    fun pairCooldownDoesNotBlockOtherAssets() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            val venue = venueOf(url)
            if (venue == ExchangeVenue.BINANCE && url.contains("CELO")) {
                // Stale/wrong-scale CELO pair on Binance.
                json.parseToJsonElement(
                    body(venue, rangeOf(url)).replace("1400", "100"))
            } else {
                json.parseToJsonElement(body(venue, rangeOf(url)))
            }
        }
        // CELO reference is the fixture close scale (1400) so
        // only the doctored Binance series fails sanity.
        val celoResult = svc.fetchExchangeChartData(
            celo(), ChartRange.H24, BigDecimal("1400"))
        // Coinbase/Bitstamp have no CELO: Kraken serves.
        assertEquals(ExchangeVenue.KRAKEN, celoResult!!.venue)
        assertTrue(urls.none { venueOf(it) == ExchangeVenue.COINBASE })
        assertTrue(urls.none { venueOf(it) == ExchangeVenue.BITSTAMP })
        assertTrue(urls.none { venueOf(it) == ExchangeVenue.CRYPTOCOM })
        assertTrue(urls.none { venueOf(it) == ExchangeVenue.BITFINEX })
        // ETH load: Binance pair-cooldown was CELO-only.
        nowMillis += 1_000
        urls.clear()
        val ethResult = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.BINANCE, ethResult!!.venue)
    }

    @Test
    fun walkBudgetStopsHungVenues() = runBlocking {
        var calls = 0
        val svc = service(timeoutMillis = 100, budgetMillis = 650) {
            calls++
            delay(5_000)
            json.parseToJsonElement("[]")
        }
        val started = System.nanoTime()
        val result = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertNull(result)
        // 650ms budget / 100ms legs + 300ms minimum leg:
        // a handful of venues, not 12.
        assertTrue("calls=$calls", calls in 2..5)
        assertTrue("elapsed=${elapsedMs}ms", elapsedMs < 2_000)
        assertTrue(svc.lastExchangeFailure!!.contains("budget"))
    }

    @Test
    fun pacingWaitsInsteadOfBursting() = runBlocking {
        var calls = 0
        val svc = service {
            calls++
            json.parseToJsonElement(body(ExchangeVenue.BINANCE, ChartRange.H24))
        }
        assertNotNull(svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400")))
        // Same fake instant, different range (no cache): the
        // 200ms venue gap is waited out in real time.
        val started = System.nanoTime()
        val second = svc.fetchExchangeChartData(
            eth(), ChartRange.D7, BigDecimal("1400"))
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertNotNull(second)
        assertEquals(2, calls)
        assertTrue("elapsed=${elapsedMs}ms", elapsedMs >= 180)
    }

    @Test
    fun freshCacheBeatsEligiblePrimary() = runBlocking {
        val urls = mutableListOf<String>()
        var binanceFails = true
        val svc = service { url ->
            urls += url
            if (venueOf(url) == ExchangeVenue.BINANCE && binanceFails) {
                throw HttpStatusException(500, null, "api.binance.com")
            }
            json.parseToJsonElement(body(venueOf(url), rangeOf(url)))
        }
        val first = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, first!!.venue)
        binanceFails = false
        // Binance eligible again (cooldown over) but the
        // Coinbase series is still fresh: zero network.
        nowMillis += 31_000
        urls.clear()
        val second = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, second!!.venue)
        assertTrue(urls.isEmpty())
    }

    @Test
    fun retryAfterCapBoundsCooldown() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if (venueOf(url) == ExchangeVenue.BINANCE) {
                throw HttpStatusException(429, 3_600_000, "api.binance.com")
            }
            json.parseToJsonElement(body(venueOf(url), rangeOf(url)))
        }
        svc.fetchExchangeChartData(eth(), ChartRange.H24, BigDecimal("1400"))
        // Inside the 5-minute cap: still skipped.
        nowMillis += 4 * 60_000
        svc.fetchExchangeChartData(eth(), ChartRange.D7, BigDecimal("1400"))
        assertEquals(1, urls.count { venueOf(it) == ExchangeVenue.BINANCE })
        // Past the cap (not the server's hour): probed again.
        nowMillis += 2 * 60_000
        svc.fetchExchangeChartData(eth(), ChartRange.D30, BigDecimal("1400"))
        assertEquals(2, urls.count { venueOf(it) == ExchangeVenue.BINANCE })
    }

    @Test
    fun duplicateAndOverlongSeriesTrimmed() = runBlocking {
        val svc = service { url ->
            val venue = venueOf(url)
            if (venue == ExchangeVenue.BINANCE) {
                throw HttpStatusException(451, null, "api.binance.com")
            }
            if (venue == ExchangeVenue.COINBASE) {
                throw HttpStatusException(451, null, "api.exchange.coinbase.com")
            }
            // Kraken returns 120 candles with a duplicated
            // last bucket: trim to 96, collapse the duplicate.
            val starts = (0 until 120).map { nowSec - (119 - it) * 900 }
            val rows = (starts + nowSec).joinToString(",") {
                """[$it,"1390","1410","1380","1400","1395","12.5",7]"""
            }
            json.parseToJsonElement(
                """{"error":[],"result":{"ETHUSD":[$rows],"last":$nowSec}}""",
            )
        }
        val result = svc.fetchExchangeChartData(
            eth(), ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.KRAKEN, result!!.venue)
        assertEquals(96, result.candles.size)
        assertEquals(nowSec, result.candles.last().epochSeconds)
    }
}
