package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Noob hunt regression (15 Dec 2026): native prices were
 * missing on 18 of 31 chains because the bundled registry
 * carries wrapped natives for only 12 — Bawa: "price
 * was not loading for any token". Verified wrapped
 * contracts + same-asset reference + stable-native $1.
 */
class NativePriceTest {

    @Test fun wrappedNativeCoversVerifiedExtras() {
        // Verified live 15 Dec 2026 (DexScreener pair +
        // on-chain symbol/decimals).
        assertEquals(
            "0xE30feDd158A2e3b13e9badaeABaFc5516e95e8C7",
            PriceService.wrappedNative(1329L),
        )
        assertEquals(
            "0x471EcE3750Da237f93B8E339c536989b8978a438",
            PriceService.wrappedNative(42220L),
        )
        assertNotNull(PriceService.wrappedNative(480L))
        assertNotNull(PriceService.wrappedNative(146L))
        // SA-08: legacy Berachain has no wrapped-native leg.
        assertNull(PriceService.wrappedNative(80094L))
        assertNotNull(PriceService.wrappedNative(9745L))
        assertNotNull(PriceService.wrappedNative(169L))
    }

    @Test fun ethNativeChainsReferenceEthereumWeth() {
        for (chainId in listOf(2741L, 57073L, 130L, 4663L)) {
            val chain = Chain.byIdOrNull(chainId)!!
            assertNull(PriceService.wrappedNative(chainId))
            val ref = PriceService.nativeReference(chain)
            assertNotNull("chain $chainId", ref)
            assertEquals(1L, ref!!.first)
        }
        val opBnb = Chain.byIdOrNull(204L)!!
        assertEquals(56L, PriceService.nativeReference(opBnb)!!.first)
    }

    @Test fun stableNativesPriceAtOne() {
        for (chainId in listOf(5042L, 988L, 4217L)) {
            assertTrue(
                "chain $chainId",
                PriceService.isStableNative(Chain.byIdOrNull(chainId)!!),
            )
        }
        assertTrue(
            PriceService.nativePriceSourceLabel(5042L).contains("$1"),
        )
    }

    @Test fun fetchPricesPricesAbstractEthAndArcUsdc() = runBlocking {
        val wethPair = """
            [{"chainId":"ethereum",
              "baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH"},
              "quoteToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48","symbol":"USDC"},
              "priceUsd":"3000","priceNative":"3000",
              "liquidity":{"usd":5000000},
              "priceChange":{"h24":2.5}}]
        """.trimIndent()
        val service = PriceService(
            getElement = { url ->
                // Batch 10: the WETH reference key is thin
                // (one pair), so corroboration asks the
                // CoinGecko canonical id; answer it in kind.
                if ("api.coingecko.com" in url) {
                    Json.parseToJsonElement(
                        "{\"ethereum\":{\"usd\":3000},\"usd-coin\":{\"usd\":1}}",
                    )
                } else {
                    Json.parseToJsonElement(wethPair)
                }
            },
        )
        val abstract = Chain.byIdOrNull(2741L)!!
        val arc = Chain.byIdOrNull(5042L)!!
        val prices = service.fetchPrices(listOf(abstract, arc), emptySet())
        assertEquals(
            0,
            BigDecimal("3000").compareTo(
                prices[2741L to PriceService.NATIVE_KEY],
            ),
        )
        assertEquals(
            0,
            BigDecimal.ONE.compareTo(prices[5042L to PriceService.NATIVE_KEY]),
        )
        // Valuation counts the native-key price.
        val total = PriceService.totalUsd(
            listOf(
                ValuationEntry(
                    chainId = 2741L, contract = null,
                    rawAmount = BigInteger("1000000000000000000"),
                    decimals = 18,
                ),
            ),
            prices,
        )
        assertEquals(0, BigDecimal("3000").compareTo(total))
    }
}
