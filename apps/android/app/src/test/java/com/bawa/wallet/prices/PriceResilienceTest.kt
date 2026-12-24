package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.net.HttpStatusException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Price resilience fault injection (15 Dec 2026): the
 * failure class behind "price was not loading for any
 * token" — DexScreener 429/403/timeout must engage the
 * GeckoTerminal fallback, duplicate refreshes must share
 * one fan-out, and a failed source must cool down instead
 * of being re-fired.
 */
class PriceResilienceTest {

    private val usdcEth = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    private val usdcBase = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"

    private fun element(text: String): JsonElement = Json.parseToJsonElement(text)

    private val ethPairs = """
        [
          {"chainId":"ethereum","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"},
           "quoteToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"},
           "priceUsd":"1.0002","priceNative":"0.0003334","liquidity":{"usd":9000000}},
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"},
           "quoteToken":{"address":"0xdAC17F958D2ee523a2206206994597C13D831ec7"},
           "priceUsd":"3000.00","priceNative":"3000","liquidity":{"usd":5000000}}
        ]
    """.trimIndent()

    private fun gtPrice(price: String): JsonElement =
        element("""{"data":{"attributes":{"price_usd":"$price"}}}""")

    @Test
    fun dexScreener429FallsBackToGeckoTerminal() = runBlocking {
        val service = PriceService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    throw HttpStatusException(429, 60_000L, "api.dexscreener.com")
                "api.geckoterminal.com" in url -> gtPrice("1.0007")
                else -> element("[]")
            }
        })
        val prices = service.fetchPrices(listOf(Chain.ETHEREUM), setOf(1L to usdcEth))
        assertEquals(0, BigDecimal("1.0007").compareTo(prices[1L to usdcEth]))
        assertEquals(0, BigDecimal("1.0007").compareTo(prices[1L to PriceService.NATIVE_KEY]))
        assertTrue(service.lastPriceFailure!!.contains("429"))
    }

    @Test
    fun dexScreenerTimeoutFallsBackToGeckoTerminal() = runBlocking {
        val service = PriceService(getElement = { url ->
            when {
                "api.dexscreener.com" in url -> throw SocketTimeoutException("read timed out")
                "api.geckoterminal.com" in url -> gtPrice("2999.50")
                else -> element("[]")
            }
        })
        val prices = service.fetchPrices(listOf(Chain.ETHEREUM), setOf(1L to usdcEth))
        assertEquals(0, BigDecimal("2999.50").compareTo(prices[1L to usdcEth]))
    }

    @Test
    fun bothSourcesDownRethrowsTheTypedDexFailure() = runBlocking {
        val service = PriceService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    throw HttpStatusException(429, 30_000L, "api.dexscreener.com")
                else -> throw HttpStatusException(500, null, "api.geckoterminal.com")
            }
        })
        try {
            service.fetchPrices(listOf(Chain.ETHEREUM), setOf(1L to usdcEth))
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            // FAILED, typed, with the server's Retry-After —
            // never an empty success that blanks rows.
            assertEquals(429, e.code)
            assertEquals(30_000L, e.retryAfterMillis)
        }
    }

    @Test
    fun concurrentRefreshesShareOneFanOut() = runBlocking {
        val dexCalls = AtomicInteger(0)
        val service = PriceService(getElement = { url ->
            if ("api.dexscreener.com" in url) {
                dexCalls.incrementAndGet()
                delay(50) // hold the fan-out open so the twin overlaps
                element(ethPairs)
            } else {
                gtPrice("1.0")
            }
        })
        val contracts = setOf(1L to usdcEth)
        val a = async { service.fetchPrices(listOf(Chain.ETHEREUM), contracts) }
        val b = async { service.fetchPrices(listOf(Chain.ETHEREUM), contracts) }
        val pa = a.await()
        val pb = b.await()
        // Wanted = USDC + wrapped native = 2 groups, once —
        // the duplicate refresh lands on the TTL payload.
        assertEquals(2, dexCalls.get())
        assertEquals(pa, pb)
    }

    @Test
    fun payloadTtlServesRepeatThenRefetches() = runBlocking {
        val dexCalls = AtomicInteger(0)
        val now = AtomicLong(1_000_000L)
        val service = PriceService(
            getElement = { url ->
                if ("api.dexscreener.com" in url) {
                    dexCalls.incrementAndGet()
                    element(ethPairs)
                } else {
                    gtPrice("1.0")
                }
            },
            nowMillis = { now.get() },
        )
        val contracts = setOf(1L to usdcEth)
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        assertEquals(2, dexCalls.get())
        // Inside the TTL: no network.
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        assertEquals(2, dexCalls.get())
        // Past the TTL: a real refetch.
        now.addAndGet(PriceService.PAIRS_TTL_MS + 1)
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        assertEquals(4, dexCalls.get())
    }

    @Test
    fun cooldownHonoursRetryAfterAndSkipsNetwork() = runBlocking {
        val dexCalls = AtomicInteger(0)
        val now = AtomicLong(1_000_000L)
        var dexDown = true
        val service = PriceService(
            getElement = { url ->
                when {
                    "api.dexscreener.com" in url -> {
                        dexCalls.incrementAndGet()
                        if (dexDown) {
                            throw HttpStatusException(429, 90_000L, "api.dexscreener.com")
                        }
                        element(ethPairs)
                    }
                    // Batch 10: corroboration reference leg
                    // answers (canonical ids, no addresses);
                    // GT stays down.
                    "api.coingecko.com" in url -> element(
                        "{\"ethereum\":{\"usd\":3000},\"usd-coin\":{\"usd\":1.0002}}",
                    )
                    else -> throw HttpStatusException(500, null, "api.geckoterminal.com")
                }
            },
            nowMillis = { now.get() },
        )
        val contracts = setOf(1L to usdcEth)
        runCatching { service.fetchPrices(listOf(Chain.ETHEREUM), contracts) }
        val callsAfterFailure = dexCalls.get()
        assertTrue(callsAfterFailure > 0)
        // 30s later — inside the server's 90s Retry-After:
        // zero DexScreener touches, typed failure surfaces.
        now.addAndGet(30_000L)
        val during = runCatching { service.fetchPrices(listOf(Chain.ETHEREUM), contracts) }
        assertTrue(during.isFailure)
        assertEquals(callsAfterFailure, dexCalls.get())
        // Past the Retry-After, source recovered: real fetch.
        now.addAndGet(61_000L)
        dexDown = false
        val prices = service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        assertTrue(dexCalls.get() > callsAfterFailure)
        assertEquals(0, BigDecimal("1.0002").compareTo(prices[1L to usdcEth]))
    }

    @Test
    fun partialChainFailurePricesTheRestAndFallsBackForTheMissing() = runBlocking {
        val service = PriceService(getElement = { url ->
            when {
                "/tokens/v1/ethereum/" in url -> element(ethPairs)
                "/tokens/v1/base/" in url ->
                    throw HttpStatusException(403, null, "api.dexscreener.com")
                "networks/base/tokens/" in url -> gtPrice("0.9999")
                // Batch 10: thin registry keys corroborate
                // against the canonical CoinGecko ids.
                "api.coingecko.com" in url -> element(
                    "{\"ethereum\":{\"usd\":3000},\"usd-coin\":{\"usd\":1}}",
                )
                else -> element("[]")
            }
        })
        val prices = service.fetchPrices(
            listOf(Chain.ETHEREUM, Chain.BASE),
            setOf(1L to usdcEth, 8453L to usdcBase),
        )
        assertEquals(0, BigDecimal("1.0002").compareTo(prices[1L to usdcEth]))
        // Base leg 403'd; GT priced its tokens instead of
        // the whole refresh failing.
        assertEquals(0, BigDecimal("0.9999").compareTo(prices[8453L to usdcBase]))
    }
}
