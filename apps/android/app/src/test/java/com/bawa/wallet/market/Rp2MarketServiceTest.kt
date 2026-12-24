package com.bawa.wallet.market

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * RP2 (audit 2026-12) fix verification for the market path:
 * the GeckoTerminal Gnosis slug (RP2-6), the GT pool-stats
 * fallback that gives Gnosis a price AND a chart pool
 * (RP2-6), the sanity rule inside parsePairStats (RP2-8),
 * and the icon image wiring in search/trending (RP2-3).
 */
class Rp2MarketServiceTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val wxdai = "0xe91D153E0b41518A2Ce8Dd3D7944Fa863463a97d"

    @Test
    fun gnosisGtSlugIsXdai() {
        assertEquals("xdai", MarketService.gtNetwork(100L))
        // The reverse lookup follows the same map (trending
        // pools name the network by slug).
        assertEquals("gnosis", MarketService.dexChain(100L))
    }

    // A GeckoTerminal pools payload for WXDAI on xdai: WXDAI
    // is the BASE token of the deep pool and the QUOTE token
    // of a shallow one.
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
             "dex":{"data":{"id":"honeyswap","type":"dex"}}}},
          {"id":"xdai_0xbbbb","type":"pool",
           "attributes":{"name":"USDC / WXDAI","address":"0xBBBB000000000000000000000000000000000002",
             "base_token_price_usd":"0.9999","quote_token_price_usd":"1.0002",
             "reserve_in_usd":"4000.00"},
           "relationships":{
             "base_token":{"data":{"id":"xdai_0xddafbb505ad214d7b80b1f830fccc89b60fb7a83","type":"token"}},
             "quote_token":{"data":{"id":"xdai_0xe91d153e0b41518a2ce8dd3d7944fa863463a97d","type":"token"}},
             "dex":{"data":{"id":"honeyswap","type":"dex"}}}}
        ]}
    """.trimIndent()

    @Test
    fun gtPoolStatsPriceTheBaseSideToken() {
        val stats = MarketService.parseGtPoolStats(json.parseToJsonElement(gtPools), 100L, wxdai)
        assertNotNull(stats)
        stats!!
        // Deepest reserve pool, WXDAI base-side: its own price,
        // its own change figures, and the pool doubles as the
        // chart pool (GT OHLCV serves it) — the piece that
        // unlocks Gnosis charts and G30 daily closes.
        assertEquals("0xAAAA000000000000000000000000000000000001", stats.pairAddress)
        assertEquals(stats.pairAddress, stats.chartPairAddress)
        assertEquals(0, BigDecimal("1.0007").compareTo(stats.priceUsd))
        assertEquals(0, BigDecimal("0.12").compareTo(stats.changeH24))
        assertEquals(0, BigDecimal("512345.67").compareTo(stats.liquidityUsd))
        assertEquals(75, stats.tradesH24)
        // SIMP: the GT transactions block's own split,
        // carried like the DexScreener one.
        assertEquals(40, stats.buysH24)
        assertEquals(35, stats.sellsH24)
        assertEquals("WXDAI", stats.pairBaseSymbol)
        assertEquals("XDAI", stats.pairQuoteSymbol)
        assertNotNull(stats.pairCreatedAtMillis)
        // Pool payloads carry no token-level market cap: omitted.
        assertNull(stats.marketCap)
        assertNull(stats.fdv)
    }

    @Test
    fun gtPoolStatsTokenInOnlyOnePool() {
        // Gnosis USDC is involved in only the shallow pool
        // (as its base); the deeper WXDAI pool doesn't involve
        // it at all and must not be selected for it.
        val usdc = "0xDDAfbb505ad214D7b80b1f830fcCc89B60fb7A83"
        val stats = MarketService.parseGtPoolStats(json.parseToJsonElement(gtPools), 100L, usdc)
        assertNotNull(stats)
        stats!!
        // USDC is the BASE of the shallow pool here, so it
        // takes that pool even though the WXDAI pool is deeper
        // (it doesn't involve USDC at all).
        assertEquals("0xBBBB000000000000000000000000000000000002", stats.pairAddress)
        assertEquals(0, BigDecimal("0.9999").compareTo(stats.priceUsd))
    }

    @Test
    fun gtPoolStatsQuoteOnlyTokenInDeepPool() {
        // XDAI (the quote token of the deep WXDAI pool, by its
        // relationship address): price from quote_token_price_usd,
        // and NO change figures — the pool's price changes
        // describe its base token, WXDAI.
        val xdai = "0xaf36ea9b12e6db7191bd9a3d2c571885c46a3d81"
        val stats = MarketService.parseGtPoolStats(json.parseToJsonElement(gtPools), 100L, xdai)
        assertNotNull(stats)
        stats!!
        assertEquals(0, BigDecimal("1.0001").compareTo(stats.priceUsd))
        assertNull(stats.changeH24)
        assertNull(stats.changeH6)
        assertNull(stats.changeH1)
    }

    @Test
    fun parsePairStatsRejectsTheLineaBrokenPool() {
        // RP2-8 through the token-page path: the deepest
        // base-side pair is the broken $3.10 pool; the stats
        // (and the chart pool) must come from the cluster.
        val payload = """
            [
              {"chainId":"linea","dexId":"syncswap","pairAddress":"0xBROKEN",
               "baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
               "quoteToken":{"address":"0xA219439258caF76B634E39cA0d82aC3bECf71f6D","symbol":"USDT"},
               "priceUsd":"3.10","priceNative":"3.10","liquidity":{"usd":361000}},
              {"chainId":"linea","dexId":"lynex","pairAddress":"0xCLUSTER1",
               "baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
               "quoteToken":{"address":"0xe5D7C2a44FfDDf6b295A15c148167daaAf5Cf34f","symbol":"WETH"},
               "priceUsd":"1.0017","priceNative":"0.0004","liquidity":{"usd":200000}},
              {"chainId":"linea","dexId":"lynex","pairAddress":"0xCLUSTER2",
               "baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
               "quoteToken":{"address":"0xe5D7C2a44FfDDf6b295A15c148167daaAf5Cf34f","symbol":"WETH"},
               "priceUsd":"1.0016","priceNative":"0.0004","liquidity":{"usd":150000}},
              {"chainId":"linea","dexId":"lynex","pairAddress":"0xCLUSTER3",
               "baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
               "quoteToken":{"address":"0xe5D7C2a44FfDDf6b295A15c148167daaAf5Cf34f","symbol":"WETH"},
               "priceUsd":"1.0015","priceNative":"0.0004","liquidity":{"usd":120000}}
            ]
        """.trimIndent()
        val stats = MarketService.parsePairStats(
            json.parseToJsonElement(payload).jsonArray, 59144L,
            "0x176211869cA2b568f2A7D4EE941E073a821EE1ff",
        )
        assertNotNull(stats)
        stats!!
        assertEquals("0xCLUSTER1", stats.pairAddress)
        assertEquals(0, BigDecimal("1.0017").compareTo(stats.priceUsd))
        assertEquals("0xCLUSTER1", stats.chartPairAddress)
    }

    @Test
    fun searchCandidatesCarryTheBaseSideImageOnly() {
        val payload = """
            {"pairs":[
              {"chainId":"ethereum","dexId":"uniswap",
               "baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC","name":"USD Coin"},
               "quoteToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH","name":"Wrapped Ether"},
               "priceUsd":"1.0001","priceNative":"0.0004","liquidity":{"usd":5000000},
               "priceChange":{"h24":-0.01},
               "info":{"imageUrl":"https://img.example/usdc.png"}}
            ]}
        """.trimIndent()
        val candidates = MarketService.parseSearchResults(json.parseToJsonElement(payload))
        val usdc = candidates.single { it.symbol == "USDC" }
        assertEquals("https://img.example/usdc.png", usdc.imageUrl)
        // WETH is quote-side in the only pair: the pair's info
        // image is USDC's, so WETH's candidate carries none.
        val weth = candidates.single { it.symbol == "WETH" }
        assertNull(weth.imageUrl)
    }

    @Test
    fun trendingPoolsCarryTheTokenImage() {
        val root = json.parseToJsonElement(
            javaClass.classLoader!!.getResource("gt-trending-pools.json")!!.readText(),
        )
        val pools = MarketService.parseTrendingPools(root)
        assertTrue(pools.isNotEmpty())
        assertEquals(
            "https://assets.geckoterminal.com/example-usdc.png",
            pools[0].imageUrl,
        )
    }
}
