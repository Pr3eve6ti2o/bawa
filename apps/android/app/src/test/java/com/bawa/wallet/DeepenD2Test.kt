package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.net.HttpStatusException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.net.SocketTimeoutException

/** DEEPENING D2 fault injection: GT/Dex failure shapes. */
class DeepenD2Test {
    private val json = Json { ignoreUnknownKeys = true }
    private fun body(close: Double) = json.parseToJsonElement(
        """{"data":{"attributes":{"ohlcv_list":[
          [1700000000,$close,$close,$close,$close,1.0],
          [1700000900,$close,$close,$close,$close,1.0]]}}}""",
    )

    private fun service(
        fetcher: suspend (String) -> kotlinx.serialization.json.JsonElement,
    ) = MarketService(
        getElement = fetcher,
        chartRetryDelayMillis = 0,
        rateLimitPauseMillis = 0,
    )

    @Test fun sideCorrectionBaseDollarQuoteEth() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if (url.contains("token" + "=base")) body(1.0) else body(1400.0)
        }
        val (points, _) = svc.fetchChartData(
            Chain.ETHEREUM, "0xpool", ChartRange.H24, BigDecimal("1400"),
        )
        assertEquals(2, urls.size)
        assertTrue(urls[0].contains("token" + "=base"))
        assertTrue(urls[1].contains("token" + "=quote"))
        assertEquals(0, BigDecimal("1400.0").compareTo(points[0].close))
        // Second load: remembered side + cache = no new calls.
        svc.fetchChartData(Chain.ETHEREUM, "0xpool", ChartRange.H24, BigDecimal("1400"))
        assertEquals("remembered side/cache", 2, urls.size)
    }

    @Test fun quoteSide429NeverPublishesWrongSeries() = runBlocking {
        var calls = 0
        val svc = service { url ->
            calls++
            if (url.contains("token" + "=base")) body(1.0)
            else throw HttpStatusException(429)
        }
        // Batch 1 (audit A): wrong side + second leg 429 ->
        // the wrong ($1) series is NEVER published; the
        // CoinGecko rescue is attempted and its failure
        // surfaces as the chart failure (checkpoint
        // fallback downstream), not a wrong chart.
        try {
            svc.fetchChartData(
                Chain.ETHEREUM, "0xpool2", ChartRange.H24, BigDecimal("1400"),
            )
            fail("wrong-side series must not publish")
        } catch (e: HttpStatusException) {
            assertEquals(429, e.code)
        }
        assertTrue(calls >= 2)
    }

    @Test fun http403IsNotRetried() = runBlocking {
        var calls = 0
        val svc = service { calls++; throw HttpStatusException(403) }
        try {
            svc.fetchChartData(Chain.ETHEREUM, "0xpool3", ChartRange.H24)
            fail("403 must throw")
        } catch (e: HttpStatusException) {
            assertEquals(403, e.code)
        }
        // Batch 1: deterministic 4xx answers are not
        // retried (404/403) — one GT call, then the
        // CoinGecko rescue leg (also 403 here).
        assertEquals(2, calls)
        assertTrue(svc.lastChartFailure!!.contains("403"))
    }

    @Test fun timeoutThenSuccess() = runBlocking {
        var calls = 0
        val svc = service {
            calls++
            if (calls == 1) throw SocketTimeoutException("timed out")
            body(1400.0)
        }
        val (points, _) = svc.fetchChartData(
            Chain.ETHEREUM, "0xpool4", ChartRange.H24, BigDecimal("1400"),
        )
        assertEquals(2, calls)
        assertEquals(2, points.size)
    }

    @Test fun malformedBodyYieldsEmptyNotCrash() = runBlocking {
        val svc = service { json.parseToJsonElement("""{"nope":true}""") }
        val (points, candles) = svc.fetchChartData(
            Chain.ETHEREUM, "0xpool5", ChartRange.H24, BigDecimal("1400"),
        )
        assertTrue(points.isEmpty() && candles.isEmpty())
    }

    @Test fun cacheTtlExceedsLiveRefreshInterval() {
        assertTrue(
            MarketService.OHLCV_CACHE_MILLIS >
                com.bawa.wallet.market.LiveChartPolicy.REFRESH_INTERVAL_MILLIS,
        )
        assertTrue(MarketService.RATE_LIMIT_PAUSE_MILLIS >= 3_000L)
    }

    @Test fun sideHintCostsOneGtCall() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if (url.contains("token" + "=base")) body(1.0) else body(1400.0)
        }
        val (points, _) = svc.fetchChartData(
            Chain.ETHEREUM, "0xpoolhint", ChartRange.H24,
            BigDecimal("1400"), sideHint = "quote",
        )
        assertEquals("one GT call with hint", 1, urls.size)
        assertTrue(urls[0].contains("token" + "=quote"))
        assertEquals(0, BigDecimal("1400.0").compareTo(points[0].close))
    }

    @Test fun parseHintWethUsdcIsBase() {
        // Batch 1 side model: WETH is the Dex BASE token, so
        // the first GT leg is token=base (GT base usually =
        // Dex base, live-proven). The token0/lower-address
        // model that predicted "quote" here was wrong in
        // 6/26 probed cases; sanity + correction still guard.
        val payload = """
            [{"chainId":"ethereum","dexId":"uniswap","pairAddress":"0xpool",
              "baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH","name":"Wrapped Ether"},
              "quoteToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC","name":"USD Coin"},
              "priceUsd":"1400.0","priceNative":"1400.0",
              "liquidity":{"usd":65000000},
              "priceChange":{"h24":1.0},"volume":{"h24":1000},
              "txns":{"h24":{"buys":3,"sells":2}}}]
        """.trimIndent()
        val root = json.parseToJsonElement(payload)
            .let { it as kotlinx.serialization.json.JsonArray }
        val stats = MarketService.parsePairStats(
            root, 1, "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
        )
        assertEquals("base", stats!!.chartSideHint)
    }

    @Test fun parseHintPepeWethIsBase() {
        val payload = """
            [{"chainId":"ethereum","dexId":"uniswap","pairAddress":"0xpool",
              "baseToken":{"address":"0x6982508145454Ce325dDbE47a25d4ec3d2311933","symbol":"PEPE","name":"Pepe"},
              "quoteToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH","name":"Wrapped Ether"},
              "priceUsd":"0.0000034","priceNative":"0.0000000024",
              "liquidity":{"usd":10000000},
              "priceChange":{"h24":1.0},"volume":{"h24":1000},
              "txns":{"h24":{"buys":3,"sells":2}}}]
        """.trimIndent()
        val root = json.parseToJsonElement(payload)
            .let { it as kotlinx.serialization.json.JsonArray }
        val stats = MarketService.parsePairStats(
            root, 1, "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
        )
        assertEquals("base", stats!!.chartSideHint)
    }

    @Test fun gt429RescuedByCoinGecko() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if (url.contains("geckoterminal")) throw HttpStatusException(429)
            json.parseToJsonElement(
                """{"prices":[[1700000000000,1390.0],[1700003600000,1400.0]]}""",
            )
        }
        val (points, candles) = svc.fetchChartData(
            Chain.ETHEREUM, "0xpoolcg", ChartRange.H24,
            BigDecimal("1400"), sideHint = "quote",
            contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
        )
        assertEquals(2, points.size)
        assertTrue(candles.isEmpty())
        assertTrue(urls.any { it.contains("coingecko") && it.contains("days=1") })
    }

    @Test fun gtAndCgBothFailRethrowsGt() = runBlocking {
        val svc = service { url ->
            if (url.contains("geckoterminal")) throw HttpStatusException(429)
            throw HttpStatusException(403)
        }
        try {
            svc.fetchChartData(
                Chain.ETHEREUM, "0xpoolcg2", ChartRange.D7,
                BigDecimal("1400"), sideHint = "quote",
                contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            )
            fail("both failing must throw")
        } catch (e: HttpStatusException) {
            assertEquals(429, e.code)
        }
    }

    @Test fun parseCoinGeckoSkipsMalformed() {
        val svc = service { json.parseToJsonElement("{}") }
        val pts = svc.parseCoinGeckoChart(
            json.parseToJsonElement(
                """{"prices":[[1700003600000,1400.0],["x",1],[1700000000000,-5],[1700000000000,1390.0]]}""",
            ),
        )
        assertEquals(2, pts.size)
        assertEquals(1700000000L, pts[0].epochSeconds)
    }
}
