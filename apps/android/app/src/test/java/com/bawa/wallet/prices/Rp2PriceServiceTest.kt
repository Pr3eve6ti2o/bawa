package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.concurrent.atomic.AtomicInteger

/**
 * RP2 (audit 2026-12) fix verification at the service level:
 * chain-scoped fetching (RP2-5), the sanity rule end to end
 * through parsePrices (RP2-8), the icon parse + stash
 * (RP2-3), and the GeckoTerminal price fallback (RP2-6).
 * All fetches are fakes over recorded-shape payloads; the
 * live behaviour is the instrumented Rp2FixTest's job.
 */
class Rp2PriceServiceTest {

    private val usdcEth = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    private val wethEth = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"
    private val wxdai = "0xe91d153e0b41518a2ce8dd3d7944fa863463a97d"
    private val usdcGnosis = "0xddafbb505ad214d7b80b1f830fccc89b60fb7a83"

    private fun element(text: String): JsonElement = Json.parseToJsonElement(text)

    // Chain-scoped token-pairs shape: a bare array. The
    // Ethereum payload even carries a PulseChain copycat pair
    // for the USDC address — the parse filter must drop it
    // (and on the real endpoint it can never appear at all).
    private val ethPairs = """
        [
          {"chainId":"ethereum","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
           "quoteToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "priceUsd":"1.0002","priceNative":"0.0003334","liquidity":{"usd":9000000},
           "info":{"imageUrl":"https://img.example/usdc-eth.png"}},
          {"chainId":"ethereum","baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
           "quoteToken":{"address":"0xdAC17F958D2ee523a2206206994597C13D831ec7","symbol":"USDT"},
           "priceUsd":"3000.00","priceNative":"3000","liquidity":{"usd":5000000}},
          {"chainId":"pulsechain","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
           "priceUsd":"0.001","liquidity":{"usd":99999999}}
        ]
    """.trimIndent()

    private val basePairs = """
        [
          {"chainId":"base","baseToken":{"address":"0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913","symbol":"USDC"},
           "priceUsd":"0.9998","liquidity":{"usd":8000000}},
          {"chainId":"base","baseToken":{"address":"0x4200000000000000000000000000000000000006","symbol":"WETH"},
           "priceUsd":"3000.00","liquidity":{"usd":7000000}}
        ]
    """.trimIndent()

    @Test
    fun fetchPricesIsChainScopedAndParsesArrayPayloads() = runBlocking {
        val urls = mutableListOf<String>()
        val service = PriceService(getElement = { url ->
            urls += url
            when {
                "/tokens/v1/ethereum/" in url -> element(ethPairs)
                "/tokens/v1/base/" in url -> element(basePairs)
                // Batch 10: one CoinGecko ids-only
                // corroboration call for the thin keys.
                "api.coingecko.com" in url -> element(
                    "{\"ethereum\":{\"usd\":3000},\"usd-coin\":{\"usd\":1}}",
                )
                else -> element("[]")
            }
        })
        val usdcBase = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
        val prices = service.fetchPrices(
            listOf(Chain.ETHEREUM, Chain.BASE),
            setOf(1L to usdcEth, 8453L to usdcBase),
        )
        // Every request is chain-scoped; the old cross-chain
        // endpoint is never touched.
        assertTrue(urls.isNotEmpty())
        val dexUrls = urls.filter {
            it.startsWith("https://api.dexscreener.com/tokens/v1/")
        }
        assertTrue(urls.none { "latest/dex" in it })
        // WB-12: one contract per request — each chain's
        // wanted set is USDC + its wrapped native, so two
        // single-contract calls per chain, never a list.
        assertEquals(4, dexUrls.size)
        assertTrue(dexUrls.none { "," in it })
        // Batch 10: the only non-Dex call is the CoinGecko
        // corroboration, ids only — it names no contract
        // address at all.
        val otherUrls = urls - dexUrls.toSet()
        assertEquals(1, otherUrls.size)
        assertTrue(otherUrls.single().startsWith(
            "https://api.coingecko.com/api/v3/simple/price?ids=",
        ))
        assertTrue(otherUrls.none { "0x" in it })
        assertEquals(0, BigDecimal("1.0002").compareTo(prices[1L to usdcEth]))
        assertEquals(0, BigDecimal("0.9998").compareTo(prices[8453L to usdcBase]))
        // The PulseChain copycat did not price Ethereum USDC,
        // and the wrapped natives remap onto NATIVE_KEY.
        assertEquals(0, BigDecimal("3000.00").compareTo(prices[1L to PriceService.NATIVE_KEY]))
    }

    @Test
    fun parsePricesRejectsTheLineaBrokenPool() {
        // The report's measured case, as a token-pairs payload:
        // deepest pair $3.10, the cluster at ≈ $1.0016.
        val lineaUsdc = "0x176211869ca2b568f2a7d4ee941e073a821ee1ff"
        val pairs = PriceService.pairsOf(
            element(
                """
                [
                  {"chainId":"linea","baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
                   "priceUsd":"3.10","liquidity":{"usd":361000}},
                  {"chainId":"linea","baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
                   "priceUsd":"1.0017","liquidity":{"usd":200000}},
                  {"chainId":"linea","baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
                   "priceUsd":"1.0016","liquidity":{"usd":150000}},
                  {"chainId":"linea","baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
                   "priceUsd":"1.0015","liquidity":{"usd":120000}},
                  {"chainId":"linea","baseToken":{"address":"0x176211869cA2b568f2A7D4EE941E073a821EE1ff","symbol":"USDC"},
                   "priceUsd":"1.0016","liquidity":{"usd":90000}}
                ]
                """.trimIndent(),
            ),
        )
        val prices = PriceService.parsePrices(pairs, setOf(59144L to lineaUsdc))
        assertEquals(0, BigDecimal("1.0017").compareTo(prices[59144L to lineaUsdc]))
    }

    @Test
    fun parseIconsTakesBaseSideImagesOnly() {
        val pairs = PriceService.pairsOf(
            element(
                """
                [
                  {"chainId":"ethereum","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
                   "liquidity":{"usd":9000000}},
                  {"chainId":"ethereum","baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
                   "liquidity":{"usd":1000000},"info":{"imageUrl":"https://img.example/usdc.png"}},
                  {"chainId":"ethereum","baseToken":{"address":"0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599","symbol":"WBTC"},
                   "quoteToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
                   "liquidity":{"usd":99000000},"info":{"imageUrl":"https://img.example/wbtc.png"}}
                ]
                """.trimIndent(),
            ),
        )
        val icons = PriceService.parseIcons(pairs, setOf(1L to usdcEth, 1L to "0x2260fac5e5542a773aa44fbcfedf7c193bc2c599"))
        // USDC's deepest base pair carries no image; the
        // shallower one that does wins for icon purposes. The
        // WBTC pair's image belongs to WBTC (its base), and
        // USDC — quote-side there — must not wear it.
        assertEquals("https://img.example/usdc.png", icons[1L to usdcEth])
        assertEquals("https://img.example/wbtc.png", icons[1L to "0x2260fac5e5542a773aa44fbcfedf7c193bc2c599"])
    }

    @Test
    fun fetchIconsIsServedFromTheFetchPricesStash() = runBlocking {
        val calls = AtomicInteger(0)
        val service = PriceService(getElement = { url ->
            calls.incrementAndGet()
            if ("/tokens/v1/ethereum/" in url) element(ethPairs) else element("[]")
        })
        val contracts = setOf(1L to usdcEth)
        service.fetchPrices(listOf(Chain.ETHEREUM), contracts)
        val afterPrices = calls.get()
        val icons = service.fetchIcons(listOf(Chain.ETHEREUM), contracts)
        // Zero extra requests: the stash from fetchPrices' own
        // payload serves the icons.
        assertEquals(afterPrices, calls.get())
        assertEquals("https://img.example/usdc-eth.png", icons[1L to usdcEth])
    }

    @Test
    fun gtTokenPriceParse() {
        val root = element(
            """{"data":{"attributes":{"price_usd":"1.0007"}}}""",
        ).jsonObject
        assertEquals(0, BigDecimal("1.0007").compareTo(PriceService.parseGtTokenPrice(root)))
        assertEquals(null, PriceService.parseGtTokenPrice(element("""{"data":{"attributes":{}}}""").jsonObject))
        assertEquals(null, PriceService.parseGtTokenPrice(element("""{"data":{"attributes":{"price_usd":"0"}}}""").jsonObject))
    }

    @Test
    fun gnosisFallsBackToGeckoTerminalAndPricesTheNative() = runBlocking {
        val urls = mutableListOf<String>()
        val service = PriceService(getElement = { url ->
            urls += url
            when {
                // DexScreener has no Gnosis pairs (measured).
                "/tokens/v1/gnosis/" in url -> element("[]")
                "networks/xdai/tokens/" in url -> element(
                    """{"data":{"attributes":{"price_usd":"1.0007"}}}""",
                )
                else -> element("[]")
            }
        })
        val prices = service.fetchPrices(
            listOf(Chain.GNOSIS),
            setOf(100L to wxdai, 100L to usdcGnosis),
        )
        // Both registry tokens price from GT…
        assertEquals(0, BigDecimal("1.0007").compareTo(prices[100L to wxdai]))
        assertEquals(0, BigDecimal("1.0007").compareTo(prices[100L to usdcGnosis]))
        // …and WXDAI is Gnosis's wrapped native, so the native
        // asset (xDAI) prices through it too.
        assertEquals(0, BigDecimal("1.0007").compareTo(prices[100L to PriceService.NATIVE_KEY]))
        assertTrue(urls.any { "networks/xdai/tokens/" in it })
        assertFalse(urls.any { "networks/gnosis/" in it })
    }

    @Test
    fun totalFailureStillPropagates() = runBlocking {
        val service = PriceService(getElement = { throw IllegalStateException("HTTP 503") })
        val outcome = runCatching {
            service.fetchPrices(listOf(Chain.ETHEREUM), setOf(1L to usdcEth))
        }
        // Every chunk failed: the failure surfaces (callers
        // keep their all-or-nothing semantics) instead of an
        // empty map being cached as a successful answer.
        assertTrue(outcome.isFailure)
    }
}
