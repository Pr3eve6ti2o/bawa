package com.bawa.wallet

import com.bawa.wallet.discover.LearnSources
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.tokens.TokenRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * Batch 10: price integrity generalisation (corroborate-or-
 * drop for every registry/wrapped/native key), Learn feed
 * https canonical + redirect guard, Home header target pin.
 * No live network; live evidence in minor12h/batch10/.
 */
class Minor12hBatch10Test {

    @Test
    fun thinRegistryPriceReconcilesAgainstReference() {
        // Live 19 Dec: Linea USDC single SyncSwap pool
        // $3.04, canonical reference $1.00.
        assertEquals(
            BigDecimal("1.00"),
            PriceService.corroboratedPrice(
                BigDecimal("3.04"), 1, BigDecimal("1.00"),
            ),
        )
        // Scroll USDC $2.33 likewise.
        assertEquals(
            BigDecimal("1.00"),
            PriceService.corroboratedPrice(
                BigDecimal("2.33"), 1, BigDecimal("1.00"),
            ),
        )
        // Agreement keeps the Dex figure (Celo USD₮ thin
        // pool $0.918 is within the 2x gate: a real thin
        // market, not an inverted pool).
        assertEquals(
            BigDecimal("0.918"),
            PriceService.corroboratedPrice(
                BigDecimal("0.918"), 1, BigDecimal("0.999"),
            ),
        )
        // No reference + no cluster: dropped.
        assertNull(
            PriceService.corroboratedPrice(
                BigDecimal("3.04"), 1, null,
            ),
        )
        // Cluster stands without a reference.
        assertEquals(
            BigDecimal("3.04"),
            PriceService.corroboratedPrice(
                BigDecimal("3.04"), 3, null,
            ),
        )
    }

    @Test
    fun everyRegistryAndExtraNativeKeyIsScopedWithReference() {
        for (info in TokenRegistry.BUNDLED) {
            assertTrue(
                "scoped ${info.chainId} ${info.symbol}",
                PriceService.isCorroborationScoped(
                    info.chainId, info.contract,
                ),
            )
            assertTrue(
                "reference id ${info.chainId} ${info.symbol}",
                PriceService.referenceIdFor(
                    info.chainId, info.contract,
                ) != null,
            )
        }
        // Extra wrapped natives (CELO/WSEI/wS/WXPL/WMON/
        // WHYPE/WOKB + World/Manta WETH) via native ids.
        val extras = listOf(
            1329L to "0xE30feDd158A2e3b13e9badaeABaFc5516e95e8C7",
            42220L to "0x471EcE3750Da237f93B8E339c536989b8978a438",
            480L to "0x4200000000000000000000000000000000000006",
            146L to "0x039e2fB66102314Ce7b64Ce5Ce3E5183bc94aD38",
            9745L to "0x6100E367285b01F48D07953803A2d8dCA5D19873",
            169L to "0x0Dc808adcE2099A9F62AA87D9670745AbA741746",
            143L to "0x3bd359C1119dA7Da1D913D1C4D2B7c461115433A",
            999L to "0x5555555555555555555555555555555555555555",
            196L to "0xe538905cf8410324e03a5a23c1c177a474d59b2b",
        )
        for ((chainId, contract) in extras) {
            assertTrue(
                PriceService.isCorroborationScoped(chainId, contract),
            )
            assertTrue(
                PriceService.referenceIdFor(chainId, contract) != null,
            )
        }
        // A custom/lookalike contract is never scoped: its
        // single pool is its only market.
        assertFalse(
            PriceService.isCorroborationScoped(
                1L, "0x0000000000000000000000000000000000000001",
            ),
        )
        assertEquals(
            "usd-coin",
            PriceService.referenceIdFor(
                59144L, "0x176211869cA2b568f2A7D4EE941E073a821EE1ff",
            ),
        )
        assertEquals(
            "celo",
            PriceService.referenceIdFor(
                42220L, "0x471EcE3750Da237f93B8E339c536989b8978a438",
            ),
        )
    }

    @Test
    fun coinGeckoSpotsParseAndCandidateCountsAreValidOnly() {
        val root = Json.parseToJsonElement(
            """{"usd-coin":{"usd":0.9996},"celo":{"usd":0.0488},
               "broken":{"usd":0},"empty":{}}""",
        ) as JsonObject
        val spots = PriceService.parseCoinGeckoSpots(root)
        assertEquals(BigDecimal("0.9996"), spots["usd-coin"])
        assertEquals(BigDecimal("0.0488"), spots["celo"])
        assertFalse(spots.containsKey("broken"))
        assertFalse(spots.containsKey("empty"))

        // One valid base observation + one pair with a
        // corrupt priceUsd + one quote side that cannot
        // invert: valid candidate count is 1, not 3 — a
        // broken single pool must not fake a cluster.
        val pairs = Json.parseToJsonElement(
            """[
              {"chainId":"linea","priceUsd":"3.04","priceNative":"3.04",
               "liquidity":{"usd":"357419"},
               "baseToken":{"address":"0x176211869ca2b568f2a7d4ee941e073a821ee1ff"},
               "quoteToken":{"address":"0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}},
              {"chainId":"linea","priceUsd":"0","priceNative":"1",
               "liquidity":{"usd":"1000"},
               "baseToken":{"address":"0x176211869ca2b568f2a7d4ee941e073a821ee1ff"},
               "quoteToken":{"address":"0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"}},
              {"chainId":"linea","priceUsd":"1500","priceNative":"0",
               "liquidity":{"usd":"1000"},
               "baseToken":{"address":"0xcccccccccccccccccccccccccccccccccccccccc"},
               "quoteToken":{"address":"0x176211869ca2b568f2a7d4ee941e073a821ee1ff"}}
            ]""",
        ) as kotlinx.serialization.json.JsonArray
        val wanted = setOf(
            59144L to "0x176211869ca2b568f2a7d4ee941e073a821ee1ff",
        )
        val (prices, counts) = PriceService.parsePricesWithCounts(
            pairs.map { it as JsonObject }, wanted,
        )
        assertEquals(BigDecimal("3.04"), prices.values.single())
        assertEquals(1, counts.values.single())
    }

    @Test
    fun learnFeedsStayHttpsAndHeaderTargetsPinned() {
        for (source in LearnSources.all) {
            assertTrue(
                source.feedUrl,
                source.feedUrl.startsWith("https://"),
            )
        }
        assertEquals(
            "https://bitcoinmagazine.com/feed",
            LearnSources.bitcoinMagazine.feedUrl,
        )
        fun src(path: String): String {
            val candidates = listOf(
                File("src/main/java/com/bawa/wallet/$path"),
                File("app/src/main/java/com/bawa/wallet/$path"),
            )
            return candidates.first { it.exists() }.readText()
        }
        assertTrue(
            src("discover/LearnFeed.kt")
                .contains("publicHostsOnly = true"),
        )
        assertTrue(
            src("ui/screens/Portfolio.kt").contains(
                "requiredHeight(SizeTokens.TouchTarget)",
            ),
        )
        // Corroboration scope is wired in fetchPrices, not
        // only defined: scoped keys + refused change filter.
        val priceService = src("prices/PriceService.kt")
        assertTrue(priceService.contains("isCorroborationScoped(it.first"))
        assertTrue(priceService.contains("refusedViews"))
        assertTrue(priceService.contains("coinGeckoReferences(referenceIds)"))
    }
}
