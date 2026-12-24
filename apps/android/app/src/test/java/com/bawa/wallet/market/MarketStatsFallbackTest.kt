package com.bawa.wallet.market

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.net.HttpStatusException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * Price resilience fault injection (15 Dec 2026): the
 * token page's stats fallback must engage when
 * DexScreener THROWS, not only when it answers empty —
 * and FAILED must stay distinct from NO_DATA when both
 * sources have nothing.
 */
class MarketStatsFallbackTest {

    private val json = Json { ignoreUnknownKeys = true }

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
    fun dexThrowFallsBackToGeckoTerminalStats() = runBlocking {
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    throw HttpStatusException(429, 60_000L, "api.dexscreener.com")
                "api.geckoterminal.com" in url -> json.parseToJsonElement(gtPools)
                else -> json.parseToJsonElement("[]")
            }
        })
        val stats = service.fetchStats(Chain.GNOSIS, null)
        assertNotNull(stats)
        assertEquals(0, BigDecimal("1.0007").compareTo(stats!!.priceUsd))
        assertNotNull(stats.chartPairAddress)
        assertTrue(service.lastStatsFailure!!.contains("429"))
    }

    @Test
    fun dexThrowAndGtEmptyRethrowsDexFailure() = runBlocking {
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    throw HttpStatusException(403, null, "api.dexscreener.com")
                else -> json.parseToJsonElement("""{"data":[]}""")
            }
        })
        try {
            service.fetchStats(Chain.GNOSIS, null)
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            // FAILED stays FAILED — not flattened to NO_DATA.
            assertEquals(403, e.code)
        }
    }

    @Test
    fun dexAnsweredEmptyStillFallsBackToGeckoTerminal() = runBlocking {
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url -> json.parseToJsonElement("[]")
                "api.geckoterminal.com" in url -> json.parseToJsonElement(gtPools)
                else -> json.parseToJsonElement("[]")
            }
        })
        val stats = service.fetchStats(Chain.GNOSIS, null)
        assertNotNull(stats)
        assertEquals(0, BigDecimal("1.0007").compareTo(stats!!.priceUsd))
    }

    @Test
    fun chartRetryHonoursRetryAfter() = runBlocking {
        var calls = 0
        val ohlcvBody = """
            {"data":{"attributes":{"ohlcv_list":[
              [1700000000, 100.0, 101.0, 99.0, 100.5, 12.0],
              [1700000900, 100.5, 101.0, 100.0, 100.8, 9.0]
            ]}}}
        """.trimIndent()
        val service = MarketService(
            getElement = { _ ->
                calls++
                if (calls == 1) {
                    throw HttpStatusException(429, 150L, "api.geckoterminal.com")
                }
                json.parseToJsonElement(ohlcvBody)
            },
            chartRetryDelayMillis = 0,
        )
        val started = System.currentTimeMillis()
        val (points, _) = service.fetchChartData(Chain.ETHEREUM, "0xpair", ChartRange.H24)
        val elapsed = System.currentTimeMillis() - started
        assertEquals(2, calls)
        assertEquals(2, points.size)
        // The server's 150ms ask governed the pause even
        // though the fixed backoff was configured to 0.
        assertTrue("elapsed=${elapsed}ms", elapsed >= 120L)
    }
}
