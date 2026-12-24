package com.bawa.wallet.market

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * DEEPTEST D: live chart + proper price for small/newest
 * memecoins. Fixtures are the repos-memecoins.md §2 tokens
 * (PEPE/SHIB/BRETT/WIF/BONK + the pump.fun mint
 * 62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump) at their
 * recorded snapshot prices; pair payloads are synthetic
 * DexScreener/GeckoTerminal shapes around those figures.
 */
class DeepTestMemecoinChartTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val pumpMint = "62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump"
    private val solMint = "So11111111111111111111111111111111111111112"

    // ---------- tiny-price formatting ----------

    @Test
    fun tinyPricesKeepSignificantFigures() {
        // The recorded snapshot prices, exactly as a holder
        // should read them — the old 6dp cap printed PEPE as
        // $0.000003 and BONK/pump both as $0.000002.
        assertEquals(
            "\$0.0₅3489",
            TinyPricePolicy.format(BigDecimal("0.000003489"), "\$", BigDecimal.ONE),
        )
        assertEquals(
            "\$0.0₅3164",
            TinyPricePolicy.format(BigDecimal("0.000003164"), "\$", BigDecimal.ONE),
        )
        assertEquals(
            "\$0.002458",
            TinyPricePolicy.format(BigDecimal("0.002458"), "\$", BigDecimal.ONE),
        )
        assertEquals(
            "\$0.0₅179",
            TinyPricePolicy.format(BigDecimal("0.00000179"), "\$", BigDecimal.ONE),
        )
        assertEquals(
            "\$0.0₅1623",
            TinyPricePolicy.format(BigDecimal("0.000001623"), "\$", BigDecimal.ONE),
        )
        // Below the old $0.00 floor: still a real, readable price.
        assertEquals(
            "\$0.0₆1235",
            TinyPricePolicy.format(BigDecimal("0.000000123456"), "\$", BigDecimal.ONE),
        )
        // No invented precision: trailing zeros strip.
        assertEquals(
            "\$0.0₅18",
            TinyPricePolicy.format(BigDecimal("0.0000018000"), "\$", BigDecimal.ONE),
        )
    }

    @Test
    fun tinyPolicyDeclinesValuesItDoesNotOwn() {
        // WIF at its snapshot price keeps the normal shape.
        assertNull(TinyPricePolicy.format(BigDecimal("0.1033"), "\$", BigDecimal.ONE))
        assertNull(TinyPricePolicy.format(BigDecimal("0.01"), "\$", BigDecimal.ONE))
        // Zero/negative is not a price — the honest no-price
        // state owns it, never a formatted $0.00-as-real.
        assertNull(TinyPricePolicy.format(BigDecimal.ZERO, "\$", BigDecimal.ONE))
        assertNull(TinyPricePolicy.format(BigDecimal("-0.000001"), "\$", BigDecimal.ONE))
        // Threshold on converted value: PEPE in INR is still
        // sub-0.01, so it keeps significant figures there too.
        assertEquals(
            "₹0.0₃307",
            TinyPricePolicy.format(BigDecimal("0.000003489"), "₹", BigDecimal("88")),
        )
    }

    // ---------- live refresh policy ----------

    @Test
    fun liveRefreshPolicyBounds() {
        assertTrue(LiveChartPolicy.REFRESH_INTERVAL_MILLIS in 30_000L..60_000L)
        val at = 1_000_000L
        assertFalse(LiveChartPolicy.isStale(null, at))
        assertFalse(
            LiveChartPolicy.isStale(at, at + LiveChartPolicy.STALE_AFTER_MILLIS),
        )
        assertTrue(
            LiveChartPolicy.isStale(at, at + LiveChartPolicy.STALE_AFTER_MILLIS + 1),
        )
        // A failed/empty refresh never blanks a priced page;
        // a fresh answer always replaces; no prior, no keep.
        assertTrue(LiveChartPolicy.keepLastGood(priorHasStats = true, freshHasStats = false))
        assertFalse(LiveChartPolicy.keepLastGood(priorHasStats = true, freshHasStats = true))
        assertFalse(LiveChartPolicy.keepLastGood(priorHasStats = false, freshHasStats = false))
    }

    // ---------- Solana pair selection ----------

    private fun solPair(
        pairAddress: String,
        base: String,
        quote: String,
        priceUsd: String,
        liquidityUsd: String,
        priceNative: String = "0.00000001",
    ): String = """
        {"chainId":"solana","dexId":"pumpfun","pairAddress":"$pairAddress",
         "baseToken":{"address":"$base","symbol":"Pump","name":"Pump Community"},
         "quoteToken":{"address":"$quote","symbol":"SOL","name":"Wrapped SOL"},
         "priceUsd":"$priceUsd","priceNative":"$priceNative",
         "priceChange":{"h24":12.5,"h6":3.0,"h1":1.0},
         "volume":{"h24":900},"liquidity":{"usd":$liquidityUsd},
         "txns":{"h24":{"buys":40,"sells":25}}}
    """.trimIndent()

    @Test
    fun solanaStatsPickDeepestPairAndDeepestBaseChartPool() {
        val payload = "[" + listOf(
            // The pump.fun pool itself: shallow, token is base.
            solPair("poolPump", pumpMint, solMint, "0.000001623", "1300"),
            // A deeper base-side pool wins the chart.
            solPair("poolDeepBase", pumpMint, solMint, "0.000001650", "5200"),
            // The deepest pair overall has the token as QUOTE:
            // stats price inverts from it, and (batch 1) it
            // ranks first as a chart candidate — its
            // token=quote series is this token's price.
            solPair(
                "poolQuote", solMint, pumpMint, "162.3", "900000",
                priceNative = "100000000",
            ),
        ).joinToString(",") + "]"
        val stats = MarketService.parseSolanaPairStats(
            json.parseToJsonElement(payload).jsonArray, pumpMint,
        )
        assertNotNull(stats)
        stats!!
        assertEquals("poolQuote", stats.pairAddress)
        assertEquals("poolQuote", stats.chartPairAddress)
        assertEquals("quote", stats.chartSideHint)
        assertTrue(stats.chartPools.any { it.address == "poolDeepBase" })
        // 162.3 / 1e8 = 0.000001623 exactly, at full precision.
        assertEquals(0, BigDecimal("0.000001623").compareTo(stats.priceUsd))
        // Change describes the base token: from the base pool.
        assertEquals(0, BigDecimal("12.5").compareTo(stats.changeH24))
    }

    @Test
    fun solanaWildDeepestPairLosesToLiquidityCluster() {
        val payload = "[" + listOf(
            solPair("poolA", pumpMint, solMint, "0.00000160", "100"),
            solPair("poolB", pumpMint, solMint, "0.00000165", "200"),
            solPair("poolC", pumpMint, solMint, "0.00000170", "300"),
            // Deepest by far, price 1000x the cluster: a
            // manipulated/lookalike pool must not price the page.
            solPair("poolWild", pumpMint, solMint, "0.0016", "100000"),
        ).joinToString(",") + "]"
        val stats = MarketService.parseSolanaPairStats(
            json.parseToJsonElement(payload).jsonArray, pumpMint,
        )!!
        assertEquals("poolC", stats.pairAddress)
        assertEquals("poolC", stats.chartPairAddress)
        assertEquals(0, BigDecimal("0.00000170").compareTo(stats.priceUsd))
    }

    @Test
    fun solanaMintIdentityIsExactCase() {
        // A lowercased mint is a different token; the EVM
        // normalisation must not leak into Solana identity.
        val payload = "[" +
            solPair("poolPump", pumpMint.lowercase(), solMint, "0.000001623", "1300") +
            "]"
        assertNull(
            MarketService.parseSolanaPairStats(
                json.parseToJsonElement(payload).jsonArray, pumpMint,
            ),
        )
    }

    @Test
    fun zeroPricePairsNeverWinSelection() {
        val payload = "[" + listOf(
            solPair("poolZero", pumpMint, solMint, "0", "999999"),
            solPair("poolReal", pumpMint, solMint, "0.000001623", "1300"),
        ).joinToString(",") + "]"
        val stats = MarketService.parseSolanaPairStats(
            json.parseToJsonElement(payload).jsonArray, pumpMint,
        )!!
        assertEquals("poolReal", stats.pairAddress)
        assertTrue(stats.priceUsd.signum() > 0)
        // And a token with ONLY a zero-price pair is honestly
        // unpriced, not $0.
        val onlyZero = "[" +
            solPair("poolZero", pumpMint, solMint, "0", "999999") + "]"
        assertNull(
            MarketService.parseSolanaPairStats(
                json.parseToJsonElement(onlyZero).jsonArray, pumpMint,
            ),
        )
    }

    @Test
    fun quoteInversionKeepsSubTrillionthPrices() {
        // Token as quote: 100 / 1e14 = 1e-12 — a fixed
        // 12-place division scale collapsed this to zero.
        val payload = "[" + solPair(
            "poolQuote", solMint, pumpMint, "100", "5000",
            priceNative = "100000000000000",
        ) + "]"
        val stats = MarketService.parseSolanaPairStats(
            json.parseToJsonElement(payload).jsonArray, pumpMint,
        )!!
        assertEquals(0, BigDecimal("0.000000000001").compareTo(stats.priceUsd))
        // Batch 1: quote-only pool is a chart candidate
        // (token=quote), not a dead end.
        assertEquals("poolQuote", stats.chartPairAddress)
        assertEquals("quote", stats.chartSideHint)
    }

    @Test
    fun evmCustomMemecoinParsesWithChartPool() {
        // PEPE (custom-imported on Ethereum): deepest base
        // pair prices it and charts it, tiny price intact.
        val pepe = "0x6982508145454Ce325dDbE47a25d4ec3d2311933"
        val payload = """
            [{"chainId":"ethereum","dexId":"uniswap","pairAddress":"0xpool",
              "baseToken":{"address":"$pepe","symbol":"PEPE","name":"Pepe"},
              "quoteToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                            "symbol":"WETH","name":"Wrapped Ether"},
              "priceUsd":"0.000003489","priceNative":"0.000000001",
              "priceChange":{"h24":-2.0,"h6":0.5,"h1":0.1},
              "volume":{"h24":1000000},"liquidity":{"usd":20950000},
              "txns":{"h24":{"buys":100,"sells":90}}}]
        """.trimIndent()
        val stats = MarketService.parsePairStats(
            json.parseToJsonElement(payload).jsonArray, 1L, pepe,
        )!!
        assertEquals("0xpool", stats.chartPairAddress)
        assertEquals(0, BigDecimal("0.000003489").compareTo(stats.priceUsd))
    }

    // ---------- GeckoTerminal Solana fallback ----------

    private fun gtPool(
        address: String,
        baseId: String,
        quoteId: String,
        reserve: String,
        basePrice: String,
        quotePrice: String,
    ): String = """
        {"attributes":{"address":"$address","name":"Pump / SOL",
          "base_token_price_usd":"$basePrice",
          "quote_token_price_usd":"$quotePrice",
          "reserve_in_usd":"$reserve",
          "price_change_percentage":{"h24":"5.0","h6":"2.0","h1":"0.5"},
          "volume_usd":{"h24":"800"},
          "transactions":{"h24":{"buys":10,"sells":4}}},
         "relationships":{
           "base_token":{"data":{"id":"$baseId"}},
           "quote_token":{"data":{"id":"$quoteId"}},
           "dex":{"data":{"id":"pump-fun"}}}}
    """.trimIndent()

    @Test
    fun solanaGtPoolsKeepExactCaseAndBaseChartRule() {
        val payload = """{"data":[""" + listOf(
            gtPool(
                "poolBase", "solana_$pumpMint", "solana_$solMint",
                "1300", "0.000001623", "162.3",
            ),
            gtPool(
                "poolQuote", "solana_$solMint", "solana_$pumpMint",
                "900000", "162.3", "0.000001623",
            ),
        ).joinToString(",") + "]}"
        val stats = MarketService.parseSolanaGtPoolStats(
            json.parseToJsonElement(payload), pumpMint,
        )!!
        assertEquals("poolQuote", stats.pairAddress)
        // Batch 1: deepest pool either side ranks first;
        // the base pool stays in the candidate list.
        assertEquals("poolQuote", stats.chartPairAddress)
        assertEquals(
            listOf("poolQuote", "poolBase"),
            stats.chartPools.map { it.address },
        )
        assertEquals(0, BigDecimal("0.000001623").compareTo(stats.priceUsd))
        // Change is the base token's: quote-side stats pool
        // must not lend SOL's change to the mint.
        assertNull(stats.changeH24)
    }

    @Test
    fun fetchSolanaStatsFallsBackToGeckoTerminal() = runBlocking {
        val urls = mutableListOf<String>()
        val service = MarketService(getElement = { url ->
            urls += url
            if (url.contains("dexscreener")) {
                json.parseToJsonElement("""{"pairs":[]}""")
            } else {
                json.parseToJsonElement(
                    """{"data":[""" + gtPool(
                        "poolBase", "solana_$pumpMint", "solana_$solMint",
                        "1300", "0.000001623", "162.3",
                    ) + "]}",
                )
            }
        })
        val stats = service.fetchSolanaStats(pumpMint)
        assertNotNull(stats)
        assertEquals("poolBase", stats!!.chartPairAddress)
        assertTrue(urls.any { it.contains("networks/solana/tokens/$pumpMint/pools") })
    }

    @Test
    fun fetchSolanaStatsNoPoolAnywhereIsHonestNull() = runBlocking {
        val service = MarketService(getElement = { url ->
            if (url.contains("dexscreener")) {
                json.parseToJsonElement("""{"pairs":null}""")
            } else {
                json.parseToJsonElement("""{"data":[]}""")
            }
        })
        // A bonding-curve mint neither source pools yet:
        // null (no-price state), never a fabricated figure.
        assertNull(service.fetchSolanaStats(pumpMint))
    }

    @Test
    fun fetchSolanaStatsDexFailureWithNoFallbackRethrows() = runBlocking {
        val service = MarketService(getElement = { url ->
            if (url.contains("dexscreener")) {
                throw IllegalStateException("HTTP 429")
            }
            json.parseToJsonElement("""{"data":[]}""")
        })
        try {
            service.fetchSolanaStats(pumpMint)
            fail("FAILED must stay distinct from NO_DATA")
        } catch (expected: IllegalStateException) {
            assertEquals("HTTP 429", expected.message)
        }
    }

    @Test
    fun fetchSolanaChartDataUsesSolanaNetworkPool() = runBlocking {
        var seenUrl = ""
        val service = MarketService(
            getElement = { url ->
                seenUrl = url
                json.parseToJsonElement(
                    """{"data":{"attributes":{"ohlcv_list":[
                      [1700000000, 0.0000016, 0.0000017, 0.0000015, 0.000001623, 12.0],
                      [1700003600, 0.000001623, 0.0000018, 0.0000016, 0.0000017, 9.0]
                    ]}}}""",
                )
            },
            chartRetryDelayMillis = 0,
        )
        val (points, candles) = service.fetchSolanaChartData("poolBase", ChartRange.H24)
        assertTrue(
            seenUrl.contains("networks/solana/pools/poolBase/ohlcv/minute"),
        )
        assertEquals(2, points.size)
        assertEquals(0, BigDecimal("0.000001623").compareTo(points[0].close))
        assertEquals(2, candles.size)
    }

    // ---------- checkpoint fallback at tiny scale ----------

    @Test
    fun fallbackPointsKeepTinyPricesNonZero() {
        val stats = PairStats(
            pairAddress = "poolBase",
            chartPairAddress = "poolBase",
            dexId = "pumpfun",
            priceUsd = BigDecimal("0.000000000123"),
            changeH24 = BigDecimal("10"),
            changeH6 = BigDecimal("5"),
            changeH1 = BigDecimal("1"),
            volumeH24 = null,
            liquidityUsd = BigDecimal("1300"),
            marketCap = null,
            fdv = null,
        )
        val points = ChartFallbackPolicy.fallbackPoints(
            stats, ChartRange.H24, 1_700_000_000L,
        )
        assertEquals(4, points.size)
        assertTrue(points.all { it.close.signum() > 0 })
    }
}
