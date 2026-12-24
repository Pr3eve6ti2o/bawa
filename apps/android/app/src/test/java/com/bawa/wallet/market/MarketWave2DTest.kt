package com.bawa.wallet.market

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * DEEP-LEVEL Job 5, Wave 2D — F-02 (AUD-048 skip-bad-element
 * hardening for the OHLCV parsers + the QA2-003 single-retry
 * discipline extended to fetchChart/fetchCandles/
 * fetchVolumeDeltaH24) and F-05 (parseGtPoolStats must not
 * hand a quote-side token another asset's chart pool).
 * Every test fails on the pre-fix code by construction:
 * pre-fix the parsers throw on the malformed rows, the three
 * fetchers make exactly ONE call on a transient failure, and
 * the GT fallback sets chartPairAddress unconditionally.
 */
class MarketWave2DTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val eth = Chain.ETHEREUM

    // --- F-02: parser hardening -------------------------------

    // Rows: one valid, one non-array, one with an object where
    // a primitive cell belongs, one too short, one valid.
    private val ohlcvMalformed = """
        {"data":{"attributes":{"ohlcv_list":[
          [1700000000, 100.0, 101.0, 99.0, 100.5, 12.0],
          "a bare string row",
          [1700000900, {"rendered":"as an object"}, 102.0, 100.0, 101.5, 9.0],
          [1700001800, 100.0],
          [1700002700, 101.0, 103.0, 100.5, 102.5, 7.0]
        ]}}}
    """.trimIndent()

    @Test
    fun ohlcvParseSkipsAndCountsMalformedRows() {
        // Pre-fix: row 2's .jsonArray throws and the WHOLE
        // series is lost.
        val points = MarketService.parseOhlcv(json.parseToJsonElement(ohlcvMalformed))
        assertEquals(listOf(1700000000L, 1700002700L), points.map { it.epochSeconds })
        assertEquals(0, BigDecimal("100.5").compareTo(points[0].close))
        assertEquals(0, BigDecimal("102.5").compareTo(points[1].close))
        assertEquals(3, MarketService.lastOhlcvSkipped)
    }

    @Test
    fun candleParseSkipsAndCountsMalformedRows() {
        val candles = MarketService.parseCandles(json.parseToJsonElement(ohlcvMalformed))
        assertEquals(listOf(1700000000L, 1700002700L), candles.map { it.epochSeconds })
        assertEquals(0, BigDecimal("102.5").compareTo(candles[1].close))
        assertEquals(0, BigDecimal("7.0").compareTo(candles[1].volume))
        assertEquals(3, MarketService.lastCandlesSkipped)
    }

    // --- F-02: retry discipline on the sibling fetchers -------

    private val ohlcvBody = """
        {"data":{"attributes":{"ohlcv_list":[
          [1700000000, 100.0, 101.0, 99.0, 100.5, 12.0],
          [1700000900, 100.5, 102.0, 100.0, 101.5, 9.0]
        ]}}}
    """.trimIndent()

    @Test
    fun fetchChartRetriesOnceAndServesTheSecondAnswer() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                if (calls == 1) throw IllegalStateException("HTTP 429")
                json.parseToJsonElement(ohlcvBody)
            },
            chartRetryDelayMillis = 0,
        )
        val points = service.fetchChart(eth, "0xpair", ChartRange.H24)
        assertEquals(2, calls)
        assertEquals(2, points.size)
        assertNull(service.lastChartFailure)
    }

    @Test
    fun fetchChartRethrowsTheSecondFailureAndRecordsIt() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                throw IllegalStateException("HTTP 429 attempt $calls")
            },
            chartRetryDelayMillis = 0,
        )
        try {
            service.fetchChart(eth, "0xpair", ChartRange.H24)
            fail("the exhausted fetch must throw")
        } catch (expected: IllegalStateException) {
            assertEquals("HTTP 429 attempt 2", expected.message)
        }
        assertEquals("exactly one retry", 2, calls)
        assertNotNull(service.lastChartFailure)
        assertTrue(service.lastChartFailure!!.contains("429"))
    }

    @Test
    fun fetchCandlesRetriesOnceAndServesTheSecondAnswer() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                if (calls == 1) throw IllegalStateException("HTTP 429")
                json.parseToJsonElement(ohlcvBody)
            },
            chartRetryDelayMillis = 0,
        )
        val candles = service.fetchCandles(eth, "0xpair", ChartRange.H24)
        assertEquals(2, calls)
        assertEquals(2, candles.size)
        assertNull(service.lastChartFailure)
    }

    @Test
    fun fetchVolumeDeltaRetriesOnceAndServesTheSecondAnswer() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                if (calls == 1) throw IllegalStateException("HTTP 429")
                json.parseToJsonElement(ohlcvBody)
            },
            chartRetryDelayMillis = 0,
        )
        // Two candles cannot support a 48-hour delta (the
        // policy's honest null) — what this pins is that the
        // fetch itself survived the transient failure.
        val delta = service.fetchVolumeDeltaH24(eth, "0xpair")
        assertEquals(2, calls)
        assertNull(delta)
        assertNull(service.lastChartFailure)
    }

    @Test
    fun fetchVolumeDeltaRethrowsTheSecondFailureAndRecordsIt() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                throw IllegalStateException("HTTP 429 attempt $calls")
            },
            chartRetryDelayMillis = 0,
        )
        try {
            service.fetchVolumeDeltaH24(eth, "0xpair")
            fail("the exhausted fetch must throw")
        } catch (expected: IllegalStateException) {
            assertEquals("HTTP 429 attempt 2", expected.message)
        }
        assertEquals("exactly one retry", 2, calls)
        assertNotNull(service.lastChartFailure)
    }

    // --- F-05: base-side chart-pair invariant -----------------

    private val wxdai = "0xe91D153E0b41518A2Ce8Dd3D7944Fa863463a97d"
    private val xdai = "0xaf36ea9b12e6db7191bd9a3d2c571885c46a3d81"

    // WXDAI is BASE of the deep pool; XDAI is its QUOTE.
    private val gtPools = """
        {"data":[
          {"id":"xdai_0xaaaa","type":"pool",
           "attributes":{"name":"WXDAI / XDAI","address":"0xAAAA000000000000000000000000000000000001",
             "base_token_price_usd":"1.0007","quote_token_price_usd":"1.0001",
             "reserve_in_usd":"512345.67","volume_usd":{"h24":"12345.6"},
             "price_change_percentage":{"h1":"0.01","h6":"0.05","h24":"0.12"},
             "transactions":{"h24":{"buys":40,"sells":35}},
             "pool_created_at":"2023-01-15T00:00:00Z"},
           "relationships":{
             "base_token":{"data":{"id":"xdai_0xe91d153e0b41518a2ce8dd3d7944fa863463a97d","type":"token"}},
             "quote_token":{"data":{"id":"xdai_0xaf36ea9b12e6db7191bd9a3d2c571885c46a3d81","type":"token"}},
             "dex":{"data":{"id":"honeyswap","type":"dex"}}}}
        ]}
    """.trimIndent()

    @Test
    fun gtQuoteOnlyTokenChartsViaQuoteSide() {
        // Batch 1: a quote-only token charts via token=quote
        // (GT prices the quote side) — the old base-only rule
        // left it with no chart at all.
        val stats = MarketService.parseGtPoolStats(json.parseToJsonElement(gtPools), 100L, xdai)
        assertNotNull(stats)
        stats!!
        assertEquals("0xAAAA000000000000000000000000000000000001", stats.pairAddress)
        assertEquals(0, BigDecimal("1.0001").compareTo(stats.priceUsd))
        assertEquals(stats.pairAddress, stats.chartPairAddress)
        assertEquals("quote", stats.chartSideHint)
        assertEquals(1, stats.chartPools.size)
        // The base-side token of the same pool keeps its chart.
        val base = MarketService.parseGtPoolStats(json.parseToJsonElement(gtPools), 100L, wxdai)
        assertNotNull(base)
        assertEquals(base!!.pairAddress, base.chartPairAddress)
    }

    @Test
    fun gtChartCandidatesRankDeepestEitherSideFirst() {
        // Batch 1: the token is BASE of a shallow pool and
        // QUOTE of a much deeper one. Both are chart
        // candidates; the deep quote pool ranks first (its
        // token=quote series IS this token's price) and the
        // shallow base pool is the walk's next candidate.
        val payload = """
            {"data":[
              {"id":"xdai_0xdeep","type":"pool",
               "attributes":{"name":"USDC / TOKEN","address":"0xDEEP000000000000000000000000000000000002",
                 "base_token_price_usd":"0.9999","quote_token_price_usd":"2.50",
                 "reserve_in_usd":"900000.00"},
               "relationships":{
                 "base_token":{"data":{"id":"xdai_0xddafbb505ad214d7b80b1f830fccc89b60fb7a83","type":"token"}},
                 "quote_token":{"data":{"id":"xdai_0xe91d153e0b41518a2ce8dd3d7944fa863463a97d","type":"token"}},
                 "dex":{"data":{"id":"honeyswap","type":"dex"}}}},
              {"id":"xdai_0xshallow","type":"pool",
               "attributes":{"name":"TOKEN / XDAI","address":"0xBASE000000000000000000000000000000000003",
                 "base_token_price_usd":"2.49","quote_token_price_usd":"1.0001",
                 "reserve_in_usd":"4000.00"},
               "relationships":{
                 "base_token":{"data":{"id":"xdai_0xe91d153e0b41518a2ce8dd3d7944fa863463a97d","type":"token"}},
                 "quote_token":{"data":{"id":"xdai_0xaf36ea9b12e6db7191bd9a3d2c571885c46a3d81","type":"token"}},
                 "dex":{"data":{"id":"honeyswap","type":"dex"}}}}
            ]}
        """.trimIndent()
        val stats = MarketService.parseGtPoolStats(json.parseToJsonElement(payload), 100L, wxdai)
        assertNotNull(stats)
        stats!!
        assertEquals("0xDEEP000000000000000000000000000000000002", stats.pairAddress)
        assertEquals(0, BigDecimal("2.50").compareTo(stats.priceUsd))
        assertEquals("0xDEEP000000000000000000000000000000000002", stats.chartPairAddress)
        assertEquals("quote", stats.chartSideHint)
        assertEquals(
            listOf(
                "0xDEEP000000000000000000000000000000000002",
                "0xBASE000000000000000000000000000000000003",
            ),
            stats.chartPools.map { it.address },
        )
        // Change figures describe a pool's base token; the
        // stats pool is quote-side for this token, so none.
        assertNull(stats.changeH24)
    }
}
