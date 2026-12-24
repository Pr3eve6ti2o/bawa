package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.ChainDirectory
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.ChartScrubPolicy
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * RETEST8H phone-verdict regression pins (16 Dec 2026):
 * over-zoom density, one figure font, chart token-side,
 * unified NFT gallery, browser viewport, dead chains.
 */
class Retest8hTest {

    private fun mainSrc(rel: String): String {
        var dir = File(System.getProperty("user.dir"))
        repeat(4) {
            val f = File(dir, "app/src/main/java/com/bawa/wallet/$rel")
            if (f.exists()) return f.readText()
            val f2 = File(dir, "src/main/java/com/bawa/wallet/$rel")
            if (f2.exists()) return f2.readText()
            dir = dir.parentFile ?: dir
        }
        error("not found: $rel")
    }

    @Test
    fun densityIsMainstreamNotZoomed() {
        assertEquals(16f, Spacing.lg.value)
        assertEquals(24f, Spacing.xl.value)
        assertEquals(54f, SizeTokens.ButtonHeight.value) // RETEST10H VA-01 density
        assertEquals(64f, SizeTokens.RowMinHeight.value) // RETEST10H VA-01 density
        assertEquals(48f, SizeTokens.TouchTarget.value)
        val theme = mainSrc("ui/theme/Theme.kt")
        assertTrue(theme.contains("fontSize = 36.sp")) // Golden+
        assertTrue(theme.contains("bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp"))
        assertFalse(theme.contains("fontSize = 42.sp"))
    }

    @Test
    fun headlineFiguresAreInterEverywhere() {
        // Poppins only onboarding; no Mono/Display headline figures.
        for (rel in listOf(
            "ui/screens/Portfolio.kt", "ui/screens/Swap.kt",
            "ui/screens/AmountKeypad.kt", "ui/screens/Accounts.kt",
            "ui/screens/Activity.kt", "ui/screens/Positions.kt",
            "ui/screens/NonEvm.kt", "ui/screens/ResultScreen.kt",
        )) {
            val src = mainSrc(rel)
            assertFalse(rel, src.contains("headlineLarge.asMono()"))
            assertFalse(rel, src.contains("headlineMedium.asMono()"))
            assertFalse(rel, src.contains("asDisplay()"))
        }
        assertTrue(mainSrc("ui/screens/Onboarding.kt").contains("asDisplay()"))
    }

    @Test
    fun chartRangesUseRealGtAggregates() {
        assertEquals("minute", ChartRange.H24.gtTimeframe)
        assertEquals(15, ChartRange.H24.gtAggregate)
        assertEquals(96, ChartRange.H24.gtLimit)
        assertEquals(4, ChartRange.D7.gtAggregate) // GT hour aggregates: 1/4/12
        assertEquals(900L, ChartScrubPolicy.bucketStepSeconds(ChartRange.H24))
        assertEquals(14_400L, ChartScrubPolicy.bucketStepSeconds(ChartRange.D7))
    }

    @Test
    fun chartFetchesOtherSideWhenSeriesIsWrongScale() = runBlocking {
        val json = Json { ignoreUnknownKeys = true }
        val urls = mutableListOf<String>()
        val service = MarketService(
            getElement = { url ->
                urls += url
                // GT base side = USDC ~$1; quote side = ETH ~$1400.
                val close = if (url.contains("token=quote")) 1403.0 else 1.0
                json.parseToJsonElement(
                    """{"data":{"attributes":{"ohlcv_list":[
                      [1700000000, $close, $close, $close, $close, 1.0],
                      [1700000900, $close, $close, $close, $close, 1.0]
                    ]}}}""",
                )
            },
            chartRetryDelayMillis = 0,
        )
        val (points, _) = service.fetchChartData(
            Chain.ETHEREUM, "0xpool", ChartRange.H24, BigDecimal("1403"),
        )
        assertEquals(2, urls.size)
        assertTrue(urls[0].contains("token=base"))
        assertTrue(urls[1].contains("token=quote"))
        assertTrue(urls.all { it.contains("currency=usd") })
        assertEquals(0, BigDecimal("1403.0").compareTo(points.last().close))
        // Remembered side: next load costs one call, quote first.
        urls.clear()
        service.fetchChartData(Chain.ETHEREUM, "0xpool", ChartRange.D7, BigDecimal("1403"))
        assertEquals(1, urls.size)
        assertTrue(urls[0].contains("token=quote"))
    }

    @Test
    fun chartConsistentSideCostsOneCall() = runBlocking {
        val json = Json { ignoreUnknownKeys = true }
        var calls = 0
        val service = MarketService(
            getElement = {
                calls++
                json.parseToJsonElement(
                    """{"data":{"attributes":{"ohlcv_list":[
                      [1700000000, 1.0, 1.0, 1.0, 1.0, 1.0],
                      [1700000900, 1.0, 1.0, 1.0, 1.0, 1.0]
                    ]}}}""",
                )
            },
            chartRetryDelayMillis = 0,
        )
        service.fetchChartData(Chain.ETHEREUM, "0xusdc", ChartRange.H24, BigDecimal("1.0"))
        assertEquals(1, calls)
    }

    @Test
    fun nftGalleryIsUnifiedWithChainBadge() {
        val src = mainSrc("ui/screens/Collectibles.kt")
        assertTrue(src.contains("nft-unified-grid"))
        assertTrue(src.contains("nft-chain-badge-"))
        assertTrue(src.contains("R.string.collectibles_search_collectibles"))
        // No chain chip row in the segment content.
        val segment = src.substringAfter("fun CollectiblesSegmentContent")
            .substringBefore("private fun NftHiddenContent")
        assertFalse(segment.contains("HouseSelectChip("))
        assertFalse(segment.contains("NftChainBody("))
    }

    @Test
    fun browserWebViewUsesWideViewport() {
        val src = mainSrc("ui/screens/InAppBrowser.kt")
        assertTrue(src.contains("settings.useWideViewPort = true"))
        // BH-103: overview mode off so the layout viewport
        // cannot diverge (Uniswap modal below fold).
        assertTrue(src.contains("settings.loadWithOverviewMode = false"))
        // RETEST10H SA-06: text zoom follows system font scale.
        assertTrue(src.contains("InAppBrowserPolicy.textZoomFor(fontScale)"))
        val discover = mainSrc("ui/screens/Discover.kt")
        assertFalse(discover.contains("maxLines = 2"))
    }

    @Test
    fun deadChainsRemovedMigrationSafe() {
        assertEquals(29, Chain.BUILT_INS.size)
        assertFalse(Chain.BUILT_INS.any { it.chainId == 80094L })
        assertFalse(Chain.BUILT_INS.any { it.chainId == 250L })
        // RETEST10H SA-11: legacy lookup renders stored history,
        // but dead chains are never live built-ins/customs.
        assertEquals("Berachain", Chain.byIdOrNull(80094L)?.name)
        assertEquals("Fantom", Chain.byIdOrNull(250L)?.name)
        assertFalse(Chain.ALL.any { it.chainId == 80094L })
        assertFalse(Chain.ALL.any { it.chainId == 250L })
        assertFalse(ChainDirectory.ENTRIES.any { it.chainId == 80094L })
        assertFalse(ChainDirectory.ENTRIES.any { it.chainId == 250L })
        // Definitions retained for stored-data rendering/custom re-add.
        assertEquals("Berachain", Chain.BERACHAIN.name)
        assertEquals("Fantom", Chain.FANTOM.name)
    }

    @Test
    fun tokenActionsAbovePosition() {
        val src = mainSrc("ui/screens/Portfolio.kt")
        val actions = src.indexOf("the action row")
        val position = src.indexOf("\"Your balance\" becomes \"Your position\"")
        assertTrue(actions in 0 until position)
    }
}
