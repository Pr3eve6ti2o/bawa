package com.bawa.wallet

import com.bawa.wallet.market.MarketService
import com.bawa.wallet.prices.PairPriceSanity
import com.bawa.wallet.ui.NavPolicy
import com.bawa.wallet.ui.screens.nftToolbarCountText
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * Continuation batch 9 finisher (thorough programme):
 * B9D-01 fake-token search ranking, B9D-02 dust-pool price
 * selection, NFT Back-to-More and filtered header count —
 * the batch9 worker findings, fixed cause-first.
 */
class ContinuationBatch9Test {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000_000L
    private val old = now - 400L * 86_400_000L
    private val young = now - 3L * 3_600_000L

    private fun pair(
        base: String,
        symbol: String,
        price: String,
        liquidity: String,
        volume: String?,
        buys: Int?,
        sells: Int?,
        createdAt: Long,
        quote: String = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
        quoteSymbol: String = "WETH",
    ): String {
        val volumeJson = volume?.let { ""","volume":{"h24":$it}""" } ?: ""
        val txnsJson = if (buys != null && sells != null) {
            ""","txns":{"h24":{"buys":$buys,"sells":$sells}}"""
        } else {
            ""
        }
        return """{"chainId":"ethereum","pairCreatedAt":$createdAt,""" +
            """"baseToken":{"address":"$base","name":"$symbol","symbol":"$symbol"},""" +
            """"quoteToken":{"address":"$quote","name":"$quoteSymbol","symbol":"$quoteSymbol"},""" +
            """"priceUsd":"$price","priceNative":"1",""" +
            """"liquidity":{"usd":$liquidity}$volumeJson$txnsJson}"""
    }

    private fun search(vararg pairs: String) =
        MarketService.parseSearchResults(
            json.parseToJsonElement("""{"pairs":[${pairs.joinToString(",")}]}"""),
            nowMillis = now,
        )

    @Test
    fun fakePepeClaimedLiquidityNoVolumeRanksBelowRealPepe() {
        // B9D-01 measured live: fake 3.6h old, $782M claimed,
        // $0.16 volume, 1 buy / 0 sells, 966x the real price.
        val candidates = search(
            pair(
                "0xf3Ab49cb2b4F7f347923869FAe1B97F35309207c", "PEPE",
                "0.003719", "782413371", "0.16", 1, 0, young,
                quote = "0xdAC17F958D2ee523a2206206994597C13D831ec7",
                quoteSymbol = "USDT",
            ),
            pair(
                "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE",
                "0.000003848", "22456355", "3990000", 545, 792, old,
            ),
        )
        val pepes = candidates.filter { it.symbol == "PEPE" }
        assertEquals(2, pepes.size)
        // Real PEPE first overall; the fake is demoted, not hidden.
        assertEquals(
            "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            candidates.first().contract,
        )
        assertEquals(pepes[0].contract, candidates.first().contract)
        assertEquals(
            "0xf3ab49cb2b4f7f347923869fae1b97f35309207c",
            pepes[1].contract,
        )
    }

    @Test
    fun youngPairScoresBelowEstablishedPairWithSameActivity() {
        val candidates = search(
            pair(
                "0x00000000000000000000000000000000000000b1", "BBB",
                "1.0", "10000000", "2000000", 900, 900, young,
            ),
            pair(
                "0x00000000000000000000000000000000000000a1", "AAA",
                "1.0", "10000000", "2000000", 900, 900, old,
            ),
        )
        val ranked = candidates.filter { it.symbol in setOf("AAA", "BBB") }
        assertEquals(listOf("AAA", "BBB"), ranked.map { it.symbol })
    }

    @Test
    fun unknownVolumeClaimedDepthRanksBelowProvenActivity() {
        val candidates = search(
            pair(
                "0x00000000000000000000000000000000000000c1", "CCC",
                "1.0", "100000000", null, null, null, old,
            ),
            pair(
                "0x00000000000000000000000000000000000000d1", "DDD",
                "1.0", "5000000", "1000000", 400, 400, old,
            ),
        )
        val ranked = candidates.filter { it.symbol in setOf("CCC", "DDD") }
        assertEquals(listOf("DDD", "CCC"), ranked.map { it.symbol })
    }

    @Test
    fun backingPairIsBestBackedNotDeepestClaimed() {
        // One token, two pools: a fake-claimed pool must not
        // set the candidate's price or liquidity figure.
        val candidates = search(
            pair(
                "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE",
                "0.003719", "782413371", "0.16", 1, 0, young,
                quote = "0xdAC17F958D2ee523a2206206994597C13D831ec7",
                quoteSymbol = "USDT",
            ),
            pair(
                "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE",
                "0.000003848", "22456355", "3990000", 545, 792, old,
            ),
        )
        val pepe = candidates.single { it.symbol == "PEPE" }
        assertEquals(0, BigDecimal("0.000003848").compareTo(pepe.priceUsd))
        assertEquals(0, BigDecimal("22456355").compareTo(pepe.liquidityUsd))
        assertEquals(0, BigDecimal("3990000").compareTo(pepe.volumeUsdH24))
    }

    @Test
    fun pumpDustPoolsCannotOutvoteTheRealPool() {
        // B9D-02 measured live (TAC): deepest $3,841 at
        // $0.000005511; dust $2.22 and $0 pools near 4x that.
        val selected = PairPriceSanity.select(
            listOf(
                PairPriceSanity.Candidate(
                    BigDecimal("0.000005511"), BigDecimal("3841"),
                ),
                PairPriceSanity.Candidate(
                    BigDecimal("0.00001974"), BigDecimal("2.22"),
                ),
                PairPriceSanity.Candidate(
                    BigDecimal("0.00002345"), BigDecimal.ZERO,
                ),
            ),
        )!!
        assertEquals(0, BigDecimal("0.000005511").compareTo(selected.price))
        assertEquals(0, BigDecimal("3841").compareTo(selected.liquidityUsd))
    }

    @Test
    fun zeroLiquidityEverywhereKeepsPlainMedianRule() {
        // Nothing to weight by: the pre-B9D-02 median still
        // rejects the lone wild price for the cluster.
        val selected = PairPriceSanity.select(
            listOf(
                PairPriceSanity.Candidate(BigDecimal("1"), BigDecimal.ZERO),
                PairPriceSanity.Candidate(BigDecimal("10"), BigDecimal.ZERO),
                PairPriceSanity.Candidate(BigDecimal("11"), BigDecimal.ZERO),
            ),
        )!!
        assertEquals(0, BigDecimal("10").compareTo(selected.price))
    }

    @Test
    fun nftHeaderCountIsTheFilteredCountWhileSearching() {
        // Batch9 capture: search filtered 3 tiles to 1 while
        // the header still claimed "3+".
        assertEquals(
            "1",
            nftToolbarCountText("Condor", 1, null, 3, galleryPartial = true),
        )
        assertEquals(
            "0",
            nftToolbarCountText("zzz", 0, 3, 3, galleryPartial = false),
        )
        // No query: the SA-05 total/partial rule is unchanged.
        assertEquals(
            "3+",
            nftToolbarCountText("", 3, null, 3, galleryPartial = true),
        )
        assertEquals(
            "3",
            nftToolbarCountText("  ", 3, 3, 3, galleryPartial = false),
        )
    }

    @Test
    fun nftBackReturnsToMoreOnlyWhenEnteredFromMore() {
        assertTrue(NavPolicy.nftBackReturnsToMore(true, true))
        assertFalse(NavPolicy.nftBackReturnsToMore(false, true))
        assertFalse(NavPolicy.nftBackReturnsToMore(true, false))
        assertFalse(NavPolicy.nftBackReturnsToMore(false, false))
        // Wiring pin: AppRoot arms that BackHandler and the
        // More entry sets the origin flag.
        val appRoot = listOf(
            File("app/src/main/java/com/bawa/wallet/ui/AppRoot.kt"),
            File("src/main/java/com/bawa/wallet/ui/AppRoot.kt"),
        ).first { it.isFile }.readText()
        assertTrue(appRoot.contains("NavPolicy.nftBackReturnsToMore("))
        assertTrue(appRoot.contains("nftsFromMore = true"))
        assertTrue(appRoot.contains("tab = Tab.MORE"))
    }
}
