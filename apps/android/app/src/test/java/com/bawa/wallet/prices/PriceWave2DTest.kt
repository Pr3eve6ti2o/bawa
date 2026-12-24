package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * DEEP-LEVEL Job 5, Wave 2D — F-03: AUD-058's "never cache an
 * empty map" rule must hold at ALL THREE PriceService stash
 * sites. putChanges always had the guard; putSpark/putIcons
 * stamped an empty parsed map fresh for the full 5-minute TTL,
 * so one payload carrying no priceChange windows / no info
 * images suppressed every sparkline and fallback icon for
 * five minutes. Both tests fail pre-fix by construction: the
 * empty stash is served with ZERO further requests.
 */
class PriceWave2DTest {

    private val weth = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"

    private fun element(text: String): JsonElement = Json.parseToJsonElement(text)

    // A pair that PRICES WETH (so fetchPrices succeeds and the
    // token is not sent to the GT fallback) but carries NO
    // priceChange windows and NO info image: parseChanges,
    // parseSparkSeries and parseIcons all yield empty maps.
    private val barePairs = """
        [{"chainId":"ethereum","dexId":"uniswap",
          "baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
          "quoteToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
          "priceUsd":"3200.50","priceNative":"3200.50","liquidity":{"usd":5000000}}]
    """.trimIndent()

    // The same pair WITH the full windows and an image: the
    // positive control — a NON-empty stash must still serve
    // with zero extra requests (the guard must not break the
    // cache's whole purpose).
    private val richPairs = """
        [{"chainId":"ethereum","dexId":"uniswap",
          "baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
          "quoteToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
          "priceUsd":"3200.50","priceNative":"3200.50","liquidity":{"usd":5000000},
          "priceChange":{"m5":0.10,"h1":0.50,"h6":1.25,"h24":2.34},
          "info":{"imageUrl":"https://img.example/weth.png"}}]
    """.trimIndent()

    @Test
    fun emptySparkAndIconMapsAreNeverCached() = runBlocking {
        val calls = AtomicInteger(0)
        val now = java.util.concurrent.atomic.AtomicLong(1_000_000L)
        val service = PriceService(
            getElement = { url ->
                calls.incrementAndGet()
                // Batch 10: thin WETH corroborates via the
                // CoinGecko canonical id (one extra call).
                if ("api.coingecko.com" in url) {
                    element("{\"ethereum\":{\"usd\":3200.50}}")
                } else {
                    element(barePairs)
                }
            },
            nowMillis = { now.get() },
        )
        val contracts = setOf(1L to weth)
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        assertEquals(2, calls.get())

        // Price resilience (15 Dec 2026) audit note: the
        // 20s payload TTL now serves the immediate leg
        // refetches from the same payload (one fan-out per
        // refresh — the duplicate-fan-out defect). The
        // F-03 rule is about the 5-minute stash: past the
        // payload TTL an empty stash must still refetch
        // rather than suppress for five minutes.
        now.addAndGet(PriceService.PAIRS_TTL_MS + 1)
        val spark = service.fetchSparkSeries(listOf(Chain.ETHEREUM), contracts)
        assertTrue(spark.isEmpty())
        assertEquals("an empty spark stash must not suppress the refetch", 3, calls.get())

        now.addAndGet(PriceService.PAIRS_TTL_MS + 1)
        val icons = service.fetchIcons(listOf(Chain.ETHEREUM), contracts)
        assertTrue(icons.isEmpty())
        assertEquals("an empty icon stash must not suppress the refetch", 4, calls.get())
    }

    @Test
    fun nonEmptySparkAndIconStashesStillServeFromMemory() = runBlocking {
        val calls = AtomicInteger(0)
        val service = PriceService(getElement = { url ->
            calls.incrementAndGet()
            if ("api.coingecko.com" in url) {
                element("{\"ethereum\":{\"usd\":3200.50}}")
            } else {
                element(richPairs)
            }
        })
        val contracts = setOf(1L to weth)
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        val afterPrices = calls.get()

        val spark = service.fetchSparkSeries(listOf(Chain.ETHEREUM), contracts)
        assertEquals(afterPrices, calls.get())
        assertTrue(spark.containsKey(1L to weth))
        assertTrue(spark.getValue(1L to weth).size >= 3)

        val icons = service.fetchIcons(listOf(Chain.ETHEREUM), contracts)
        assertEquals(afterPrices, calls.get())
        assertEquals("https://img.example/weth.png", icons[1L to weth])
    }
}
