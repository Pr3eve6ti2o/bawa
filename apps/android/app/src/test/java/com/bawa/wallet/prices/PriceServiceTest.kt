package com.bawa.wallet.prices

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

class PriceServiceTest {
    private val weth = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"
    private val usdc = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"

    private val fixture = """
        {"pairs":[
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "priceUsd":"3000.50","liquidity":{"usd":1000000}},
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "priceUsd":"2999.00","liquidity":{"usd":5000000}},
          {"chainId":"ethereum","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
           "priceUsd":"1.0001","liquidity":{"usd":9000000}},
          {"chainId":"base","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
           "priceUsd":"9.99","liquidity":{"usd":99999999}},
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "quoteToken":{"address":"0xdAC17F958D2ee523a2206206994597C13D831ec7","symbol":"USDT"},
           "priceUsd":"2000","priceNative":"2000","liquidity":{"usd":4000000}}
        ]}
    """.trimIndent()

    @Test
    fun deepestLiquidityPairOnRightChainWins() {
        val root = Json.parseToJsonElement(fixture).jsonObject
        val usdt = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        val prices = PriceService.parsePrices(root, setOf(1L to weth, 1L to usdc, 1L to usdt))
        // The 5M-liquidity WETH pair (2999) beats the 1M pair (3000.50).
        assertEquals(0, BigDecimal("2999.00").compareTo(prices[1L to weth]))
        assertEquals(0, BigDecimal("1.0001").compareTo(prices[1L to usdc]))
        // USDT appears only as the quote token: price = 2000 / 2000 = 1.
        assertEquals(0, BigDecimal.ONE.compareTo(prices[1L to usdt]?.stripTrailingZeros()))
        // The Base-chain pair for the same address must not leak into Ethereum.
        assertTrue(prices.keys.none { it.first == 8453L })
    }

    @Test
    fun valuationSumsNativeAndTokens() {
        val prices = mapOf(
            (1L to weth) to BigDecimal("3000"),
            (1L to usdc) to BigDecimal("1.0"),
        )
        val entries = listOf(
            ValuationEntry(chainId = 1, contract = null, rawAmount = BigInteger("2000000000000000000"), decimals = 18), // 2 ETH
            ValuationEntry(chainId = 1, contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", rawAmount = BigInteger("500000000"), decimals = 6), // 500 USDC
            ValuationEntry(chainId = 1, contract = "0x0000000000000000000000000000000000000001", rawAmount = BigInteger.TEN, decimals = 0), // unpriced -> ignored
        )
        val total = PriceService.totalUsd(entries, prices)
        assertEquals(0, BigDecimal("6500").compareTo(total.stripTrailingZeros()))
    }

    // VU2: the sparkline series parse — same payload, same pair
    // selection as parseChanges: base-side only, deepest
    // liquidity wins, the h24 checkpoint is the S8 figure's
    // window so the line and the pill can never disagree.
    private val sparkFixture = """
        {"pairs":[
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "liquidity":{"usd":1000000},
           "priceChange":{"m5":0.1,"h1":1,"h6":5,"h24":25}},
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "liquidity":{"usd":5000000},
           "priceChange":{"m5":0,"h1":0,"h6":0,"h24":0}},
          {"chainId":"ethereum","quoteToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
           "baseToken":{"address":"0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599","symbol":"WBTC"},
           "liquidity":{"usd":9000000},
           "priceChange":{"h24":-10}}
        ]}
    """.trimIndent()

    @Test
    fun sparkSeriesUsesTheDeepestBaseSidePair() {
        val root = Json.parseToJsonElement(sparkFixture).jsonObject
        val series = PriceService.parseSparkSeries(root, setOf(1L to weth, 1L to usdc))
        val wethSeries = series[1L to weth]!!
        // The 5M pair (all-zero changes) beats the 1M pair: the
        // series is flat checkpoints ending at now.
        assertEquals(5, wethSeries.size)
        assertTrue(wethSeries.all { it.compareTo(BigDecimal.ONE) == 0 })
        // USDC appears only as the quote token: no series, the
        // parseChanges base-side rule.
        assertTrue(series.keys.none { it.second == usdc })
    }

    @Test
    fun sparkSeriesDropsAssetsBelowTheMinimumEvidence() {
        // Only one usable window (h24) in the payload for WETH:
        // SparklinePolicy needs two, so no series is returned.
        val oneWindow = """
            {"pairs":[
              {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
               "liquidity":{"usd":1000000},
               "priceChange":{"h24":25}}
            ]}
        """.trimIndent()
        val root = Json.parseToJsonElement(oneWindow).jsonObject
        val series = PriceService.parseSparkSeries(root, setOf(1L to weth))
        assertTrue(series.isEmpty())
    }

    @Test
    fun sparkSeriesCheckpointsComeFromTheWindows() {
        val root = Json.parseToJsonElement(sparkFixture).jsonObject
        // Ask for WETH via the SHALLOW pair only by removing the
        // deep one: parse with a fixture of just the 1M pair.
        val shallowOnly = """
            {"pairs":[
              {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
               "liquidity":{"usd":1000000},
               "priceChange":{"m5":0.1,"h1":1,"h6":5,"h24":25}}
            ]}
        """.trimIndent()
        val shallowRoot = Json.parseToJsonElement(shallowOnly).jsonObject
        val series = PriceService.parseSparkSeries(shallowRoot, setOf(1L to weth))
        val wethSeries = series[1L to weth]!!
        assertEquals(5, wethSeries.size)
        // h24 = +25% → the oldest checkpoint is 1 / 1.25 = 0.8.
        assertEquals(0, BigDecimal("0.8").compareTo(wethSeries.first()))
        assertEquals(0, BigDecimal.ONE.compareTo(wethSeries.last()))
        assertTrue(root.toString().isNotEmpty()) // fixture sanity
    }

    @Test
    fun pairsOfSkipsNonObjectElements() {
        // AUD-048: one non-object element in the array used
        // to fail the whole parse (the .jsonObject cast
        // throws), zeroing every price in the response.
        val root = Json.parseToJsonElement(
            """["garbage", 42, {"chainId":"ethereum"}, null]""",
        )
        val pairs = PriceService.pairsOf(root)
        assertEquals(1, pairs.size)
        val wrapped = Json.parseToJsonElement(
            """{"pairs":["garbage", {"chainId":"base"}]}""",
        )
        assertEquals(1, PriceService.pairsOf(wrapped).size)
    }

    @Test
    fun mntPriceSourceStatesProvenWmntParity() {
        // DSGN-307: parity proven on-chain 11 Dec 2026
        // (WMNT totalSupply == contract MNT balance,
        // ratio 1.0). The label states the source; the
        // wrapped contract is the proven WMNT.
        assertEquals(
            "0x78c1b0C915c4FAA5FffA6CAbf0219DA63d7f4cb8",
            PriceService.wrappedNative(5000L),
        )
        assertEquals(
            "MNT priced from the WMNT pair (1 WMNT = 1 MNT, fully backed)",
            PriceService.nativePriceSourceLabel(5000L),
        )
        assertEquals(
            "Priced from the WETH pair",
            PriceService.nativePriceSourceLabel(1L),
        )
        // NH-1 (15 Dec 2026): Sei now prices from the
        // verified WSEI pair; the old no-source pin is
        // superseded by the native-price fix.
        assertEquals(
            "Priced from the WSEI pair",
            PriceService.nativePriceSourceLabel(1329L),
        )
    }
}
