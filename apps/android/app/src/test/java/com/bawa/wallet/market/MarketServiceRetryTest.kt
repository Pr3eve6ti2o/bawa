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
 * QA2-003: the chart fetch's single retry. GeckoTerminal's
 * free tier rate-limits; one transient answer must not
 * dead-end the chart, and a persistent failure must surface
 * with its cause recorded on the service.
 */
class MarketServiceRetryTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val ohlcvBody = """
        {"data":{"attributes":{"ohlcv_list":[
          [1700000000, 100.0, 101.0, 99.0, 100.5, 12.0],
          [1700000900, 100.5, 102.0, 100.0, 101.5, 9.0]
        ]}}}
    """.trimIndent()

    private val eth = Chain.ETHEREUM

    @Test
    fun chartFetchRetriesOnceAndServesTheSecondAnswer() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                if (calls == 1) throw IllegalStateException("HTTP 429")
                json.parseToJsonElement(ohlcvBody)
            },
            chartRetryDelayMillis = 0,
        )
        val (points, candles) = service.fetchChartData(eth, "0xpair", ChartRange.H24)
        assertEquals(2, calls)
        assertEquals(2, points.size)
        assertEquals(0, BigDecimal("100.5").compareTo(points[0].close))
        assertEquals(2, candles.size)
        assertNull(service.lastChartFailure)
    }

    @Test
    fun chartFetchRethrowsTheSecondFailureAndRecordsIt() = runBlocking {
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                throw IllegalStateException("HTTP 429 attempt $calls")
            },
            chartRetryDelayMillis = 0,
        )
        try {
            service.fetchChartData(eth, "0xpair", ChartRange.H24)
            fail("the exhausted fetch must throw")
        } catch (expected: IllegalStateException) {
            assertEquals("HTTP 429 attempt 2", expected.message)
        }
        // One GT retry, then the CoinGecko rescue leg.
        assertEquals("one retry + CG rescue", 3, calls)
        assertNotNull(service.lastChartFailure)
        assertTrue(service.lastChartFailure!!.contains("429"))
    }

    @Test
    fun anAnsweredEmptySeriesIsNotRetried() = runBlocking {
        // The source answered — an empty series is data, not a
        // transient failure; the fallback policy downstream
        // decides what it means.
        var calls = 0
        val service = MarketService(
            getElement = { _ ->
                calls++
                json.parseToJsonElement("""{"data":{"attributes":{"ohlcv_list":[]}}}""")
            },
            chartRetryDelayMillis = 0,
        )
        val (points, candles) = service.fetchChartData(eth, "0xpair", ChartRange.H24)
        // GT answered empty (not retried); one CoinGecko
        // rescue leg follows (batch 1: always reachable).
        assertEquals(2, calls)
        assertTrue(points.isEmpty())
        assertTrue(candles.isEmpty())
        assertNull(service.lastChartFailure)
    }
}
