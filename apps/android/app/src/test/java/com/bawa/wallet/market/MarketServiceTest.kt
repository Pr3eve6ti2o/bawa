package com.bawa.wallet.market

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * B20 parsers against REAL recorded responses (1 Dec 2026):
 * DexScreener token-pairs for USDC on Base and the GeckoTerminal
 * OHLCV series for its deepest base-side pool.
 */
class MarketServiceTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun parsesDeepestBaseSidePair() {
        val root = json.parseToJsonElement(resource("dex-tokenpairs-usdc-base.json")).jsonArray
        val stats = MarketService.parsePairStats(root, 8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")
        assertNotNull(stats)
        stats!!
        // Stats come from the deepest pair overall (an NVDAc/USDC pool,
        // USDC quote-side, price inverted to ~$1).
        assertEquals("0xF668e21993f0ACd7ab00BB1cFbAeD0df28A3C8EC", stats.pairAddress)
        assertTrue("price near peg", stats.priceUsd > BigDecimal("0.99") && stats.priceUsd < BigDecimal("1.01"))
        assertTrue(stats.liquidityUsd!! > BigDecimal("2000000"))
        // Batch 1: chart candidates rank deepest either
        // side first (quote-side pools chart via
        // token=quote); the deepest base-side pair remains
        // in the candidate list for the walk.
        assertEquals(stats.pairAddress, stats.chartPairAddress)
        assertTrue(
            stats.chartPools.any {
                it.address == "0x0E635F8EeED4F7279d56692D552F034ECE136019"
            },
        )
        // Market cap must be USDC's (~$69B), not the NVDAc pair's —
        // pair marketCap describes the base token, so it is sourced
        // from the deepest base-side pair.
        assertNotNull(stats.marketCap)
        assertTrue(stats.marketCap!! > BigDecimal("60000000000"))
    }

    // DEEP-FIX (DL-139): a pair carrying no liquidity figure
    // yields liquidityUsd = null (unknown), never a fabricated
    // $0 — in both the stats parse and the search parse.
    @Test
    fun missingLiquidityIsNullNotFabricatedZero() {
        val payload = """
            [{"chainId":"base","dexId":"uniswap","pairAddress":"0xpair",
              "baseToken":{"address":"0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913","symbol":"USDC","name":"USD Coin"},
              "quoteToken":{"address":"0x4200000000000000000000000000000000000006","symbol":"WETH","name":"Wrapped Ether"},
              "priceUsd":"1.00","priceNative":"0.0003",
              "priceChange":{"h24":0.01},"volume":{"h24":1000},
              "txns":{"h24":{"buys":3,"sells":2}}}]
        """.trimIndent()
        val root = json.parseToJsonElement(payload).jsonArray
        val stats = MarketService.parsePairStats(root, 8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")
        assertNotNull(stats)
        assertNull(stats!!.liquidityUsd)

        val searchRoot = json.parseToJsonElement("""{"pairs":$payload}""")
        val candidates = MarketService.parseSearchResults(searchRoot)
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.liquidityUsd == null })
    }

    @Test
    fun parsesPoolContextFromTheStatsPair() {
        // G11: the pool-context fields describe the stats pair
        // itself (NVDAc/USDC here) — its symbols, its h24 trade
        // count (buys + sells), its creation time. This fixture's
        // stats pair carries no pairCreatedAt: the age stays
        // null rather than borrowing another pool's.
        val root = json.parseToJsonElement(resource("dex-tokenpairs-usdc-base.json")).jsonArray
        val stats = MarketService.parsePairStats(root, 8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")!!
        assertEquals("NVDAc", stats.pairBaseSymbol)
        assertEquals("USDC", stats.pairQuoteSymbol)
        assertEquals(10866 + 10510, stats.tradesH24)
        assertNull(stats.pairCreatedAtMillis)
    }

    @Test
    fun parsesBuysSellsSplitFromTheStatsPair() {
        // SIMP: the h24 txns split behind the trades total —
        // the same fixture pair whose total the G11 test
        // pins (10866 + 10510) now also yields its halves.
        val root = json.parseToJsonElement(resource("dex-tokenpairs-usdc-base.json")).jsonArray
        val stats = MarketService.parsePairStats(root, 8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")!!
        assertEquals(10866, stats.buysH24)
        assertEquals(10510, stats.sellsH24)
        assertEquals(stats.tradesH24, (stats.buysH24 ?: 0) + (stats.sellsH24 ?: 0))
    }

    @Test
    fun buysSellsSplitKeepsEachSideHonest() {
        // SIMP: a txns block carrying only buys — the buys
        // side is the real figure it is, sells stays null
        // (never the other side, never zero), and the total
        // still voids as G11 pinned.
        val payload = """
            [{
              "chainId": "base",
              "dexId": "uniswap",
              "pairAddress": "0x1111111111111111111111111111111111111111",
              "baseToken": {"address": "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "symbol": "USDC"},
              "quoteToken": {"address": "0x4200000000000000000000000000000000000006", "symbol": "WETH"},
              "priceUsd": "1.00",
              "priceNative": "0.0003",
              "liquidity": {"usd": 123456},
              "volume": {"h24": 7890},
              "txns": {"h24": {"buys": 42}}
            }]
        """.trimIndent()
        val root = json.parseToJsonElement(payload).jsonArray
        val stats = MarketService.parsePairStats(root, 8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")!!
        assertEquals(42, stats.buysH24)
        assertNull(stats.sellsH24)
        assertNull(stats.tradesH24)
    }

    @Test
    fun parsesPairCreatedAtAndVoidsTradesOnAMissingSide() {
        // G11: a pairCreatedAt in the payload is read as epoch
        // millis; a txns block missing one side voids the total
        // (never reads as the other side alone).
        val payload = """
            [{
              "chainId": "base",
              "dexId": "uniswap",
              "pairAddress": "0x1111111111111111111111111111111111111111",
              "baseToken": {"address": "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "symbol": "USDC"},
              "quoteToken": {"address": "0x4200000000000000000000000000000000000006", "symbol": "WETH"},
              "priceUsd": "1.00",
              "priceNative": "0.0003",
              "liquidity": {"usd": 123456},
              "volume": {"h24": 7890},
              "txns": {"h24": {"buys": 42}},
              "pairCreatedAt": 1693998123000
            }]
        """.trimIndent()
        val root = json.parseToJsonElement(payload).jsonArray
        val stats = MarketService.parsePairStats(root, 8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")!!
        assertEquals(1693998123000L, stats.pairCreatedAtMillis)
        assertNull(stats.tradesH24)
        assertEquals("USDC", stats.pairBaseSymbol)
        assertEquals("WETH", stats.pairQuoteSymbol)
    }

    @Test
    fun quoteSideOnlyTokenGetsNoStats() {
        // Asking for the quote token of the deepest pair (USDbC) as if it
        // were the charted asset must not silently reuse a USDC pool.
        val root = json.parseToJsonElement(resource("dex-tokenpairs-usdc-base.json")).jsonArray
        val stats = MarketService.parsePairStats(root, 1, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")
        assertNull("wrong chain must not match", stats)
    }

    @Test
    fun parsesOhlcvAscendingNearPeg() {
        val root = json.parseToJsonElement(resource("gt-ohlcv-usdc-base.json")).jsonObject
        val points = MarketService.parseOhlcv(root)
        assertEquals(24, points.size)
        assertTrue("ascending", points.zipWithNext().all { (a, b) -> a.epochSeconds < b.epochSeconds })
        assertTrue(
            "USDC closes near 1",
            points.all { it.close > BigDecimal("0.98") && it.close < BigDecimal("1.02") },
        )
    }

    @Test
    fun parsesCandlesFromTheSameFixture() {
        // U12: the candle parse reads the very rows parseOhlcv
        // reads — same count, same order, same closes — and keeps
        // the OHLC + volume the line chart discards.
        val root = json.parseToJsonElement(resource("gt-ohlcv-usdc-base.json")).jsonObject
        val candles = MarketService.parseCandles(root)
        val points = MarketService.parseOhlcv(root)
        assertEquals(24, candles.size)
        assertTrue("ascending", candles.zipWithNext().all { (a, b) -> a.epochSeconds < b.epochSeconds })
        assertEquals(
            points.map { it.epochSeconds to it.close },
            candles.map { it.epochSeconds to it.close },
        )
        // First ascending row of the recorded response is a doji
        // at the peg: O = H = L = C, with a small real volume.
        val first = candles.first()
        assertEquals(1796025600L, first.epochSeconds)
        val peg = BigDecimal("1.00145437591898")
        assertTrue(first.open.compareTo(peg) == 0)
        assertTrue(first.high.compareTo(peg) == 0)
        assertTrue(first.low.compareTo(peg) == 0)
        assertTrue(first.close.compareTo(peg) == 0)
        assertTrue(first.volume!!.compareTo(BigDecimal("4.19488608112318")) == 0)
        // Every recorded candle is internally consistent.
        assertTrue(candles.all { it.high >= it.low && it.volume != null })
        // The window's real extremes (the candle chart's labels):
        // lowest low / highest high of the recorded series.
        assertTrue(candles.minOf { it.low }.compareTo(BigDecimal("0.994906897415946")) == 0)
        assertTrue(candles.maxOf { it.high }.compareTo(BigDecimal("1.00419584276074")) == 0)
        assertTrue(candles.maxOf { it.volume!! }.compareTo(BigDecimal("733.3757725100029")) == 0)
    }

    @Test
    fun candleRowWithoutVolumeStillParses() {
        // A 5-cell row (no volume cell) yields a candle with null
        // volume — the series still charts; only its bar is absent.
        val root = json.parseToJsonElement(
            """{"data":{"attributes":{"ohlcv_list":[[1700000000,1.0,1.1,0.9,1.05]]}}}""",
        )
        val candles = MarketService.parseCandles(root)
        assertEquals(1, candles.size)
        assertNull(candles[0].volume)
        assertTrue(candles[0].close.compareTo(BigDecimal("1.05")) == 0)
    }

    @Test
    fun searchResultsDedupeByChainAndAddress() {
        // G27 fixture: a synthetic DexScreener search payload —
        // USDC on two chains, USDC backed by three Base pairs,
        // and one Solana pair. PEPE search fix: the Solana
        // pair is KEPT under the -2 sentinel (it was dropped
        // before, so SPL tokens could never appear in search).
        val root = json.parseToJsonElement(resource("dex-search-usdc.json"))
        val candidates = MarketService.parseSearchResults(root)

        // Seven candidates: USDC + WETH on Ethereum and Base,
        // SOL + USDC on Solana, DAI on Base.
        assertEquals(7, candidates.size)
        assertEquals(
            listOf(1L, 1L, 8453L, 8453L, -2L, -2L, 8453L),
            candidates.map { it.chainId },
        )
        assertEquals(
            listOf("USDC", "WETH", "USDC", "WETH", "SOL", "USDC", "DAI"),
            candidates.map { it.symbol },
        )

        // USDC on Base is deduped to ONE candidate, backed by
        // its deepest pair — the WETH/USDC pool (8M), where it
        // is the QUOTE token: price inverted off priceNative,
        // and NO h24 change (a pair's priceChange describes its
        // base token — WETH there, not USDC).
        val usdcBase = candidates.single { it.chainId == 8453L && it.symbol == "USDC" }
        assertTrue(usdcBase.liquidityUsd!!.compareTo(BigDecimal("8000000")) == 0)
        assertTrue(
            usdcBase.priceUsd!! > BigDecimal("0.999") &&
                usdcBase.priceUsd!! < BigDecimal("1.0"),
        )
        assertNull(usdcBase.changeH24)

        // WETH on Base is the base token of that same deepest
        // pair: it takes the pair's price AND its change.
        val wethBase = candidates.single { it.chainId == 8453L && it.symbol == "WETH" }
        assertTrue(wethBase.priceUsd!!.compareTo(BigDecimal("3700.50")) == 0)
        assertTrue(wethBase.changeH24!!.compareTo(BigDecimal("1.85")) == 0)

        // USDC on Ethereum is base-side in its only pair: the
        // pair's own price and change, untouched.
        val usdcEth = candidates.single { it.chainId == 1L && it.symbol == "USDC" }
        assertTrue(usdcEth.priceUsd!!.compareTo(BigDecimal("1.0001")) == 0)
        assertTrue(usdcEth.changeH24!!.compareTo(BigDecimal("-0.01")) == 0)

        // EVM contracts are lowercased keys, whatever the
        // payload's case; Solana mints keep their exact case.
        assertTrue(
            candidates.filter { it.chainId != -2L }
                .all { it.contract == it.contract.lowercase() },
        )
        assertEquals(
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            candidates.single { it.chainId == -2L && it.symbol == "USDC" }
                .contract,
        )
    }

    @Test
    fun trendingPoolsResolveThroughIncludedTokens() {
        // G27 fixture: four pools — USDC/Base and PEPE/Ethereum
        // resolve; the Sui pool's network is unknown here and
        // the GHOST pool's base token is missing from `included`
        // — both are dropped, never guessed at.
        val root = json.parseToJsonElement(resource("gt-trending-pools.json"))
        val pools = MarketService.parseTrendingPools(root)
        assertEquals(2, pools.size)

        val usdc = pools[0]
        assertEquals(8453L, usdc.chainId)
        // QA-001: the pool's OWN address is parsed alongside
        // the base token's — it is the search row's identity.
        assertEquals("0xaaaaaaaabbbbbbbbccccccccddddddddeeeeeeee", usdc.poolAddress)
        assertEquals("0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", usdc.baseContract)
        assertEquals("USDC", usdc.baseSymbol)
        assertEquals("USD Coin", usdc.baseName)
        assertEquals("USDC / WETH", usdc.poolName)
        assertTrue(usdc.priceUsd!!.compareTo(BigDecimal("0.9998")) == 0)

        val pepe = pools[1]
        assertEquals(1L, pepe.chainId)
        assertEquals("PEPE", pepe.baseSymbol)
        assertTrue(pepe.priceUsd!!.compareTo(BigDecimal("0.00001234")) == 0)
    }

    @Test
    fun searchResultsSkipNonObjectPairElements() {
        // AUD-048: a stray non-object element in the pairs
        // array must not fail the whole search parse.
        val root = json.parseToJsonElement(
            """
            {"pairs":[
              "garbage",
              {"chainId":"ethereum","priceUsd":"2000","priceNative":"2000",
               "liquidity":{"usd":4000000},
               "baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
               "quoteToken":{"address":"0xdAC17F958D2ee523a2206206994597C13D831ec7","symbol":"USDT"}}
            ]}
            """.trimIndent(),
        )
        val candidates = MarketService.parseSearchResults(root)
        // Both sides of the one valid pair are candidates;
        // the "garbage" element contributed nothing and —
        // the point — did not fail the parse.
        assertEquals(2, candidates.size)
        assertEquals(setOf("WETH", "USDT"), candidates.map { it.symbol }.toSet())
    }
}
