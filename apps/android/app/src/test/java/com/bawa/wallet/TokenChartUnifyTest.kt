package com.bawa.wallet

import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.ChartScrubPolicy
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.market.YoungTokenChartPolicy
import com.bawa.wallet.ui.AssetMarketUi
import com.bawa.wallet.ui.MarketRefreshPolicy
import com.bawa.wallet.ui.StatsOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * Mega token-chart: unified token anatomy + chart fixes.
 * CELO dots (sparse singleton segments), split-second
 * loading (cold blank publish), young pump.fun granularity.
 */
class TokenChartUnifyTest {

    private fun pts(vararg offsetsSec: Long): List<ChartPoint> =
        offsetsSec.map { ChartPoint(1_700_000_000L + it, BigDecimal("0.05")) }

    // ---- CELO dots: every gap bridges dashed ----

    @Test
    fun bridgeGapsCoverLongHolesNotOnlySmallOnes() {
        // Sparse thin-pool shape: 15m points, then a 6h hole,
        // then a point — the old <=4-bucket cap left this as
        // floating dots; now the hole bridges (dashed).
        val points = pts(0, 900, 1800, 1800 + 6 * 3600, 1800 + 6 * 3600 + 900)
        assertEquals(
            listOf(3),
            ChartScrubPolicy.bridgeGapIndices(points, 900L),
        )
        // Contiguous series: no bridges.
        assertTrue(
            ChartScrubPolicy.bridgeGapIndices(pts(0, 900, 1800), 900L)
                .isEmpty(),
        )
        // Singleton-everywhere series bridges every gap.
        assertEquals(
            listOf(1, 2, 3),
            ChartScrubPolicy.bridgeGapIndices(
                pts(0, 7200, 14400, 21600), 900L,
            ),
        )
    }

    @Test
    fun twoPointYoungSeriesSpansFullPlot() {
        // Span first->last: last point at the right edge,
        // not 50% width.
        assertEquals(
            60L,
            ChartScrubPolicy.lineSpanSeconds(pts(0, 60), ChartRange.H24),
        )
        assertEquals(
            240L,
            ChartScrubPolicy.lineSpanSeconds(
                pts(0, 60, 120, 180, 240), ChartRange.D30,
            ),
        )
    }

    // ---- split-second loading: snapshot instant publish ----

    private val stats = PairStats(
        pairAddress = "pool",
        chartPairAddress = "pool",
        dexId = "uniswap",
        priceUsd = BigDecimal("100"),
        changeH24 = null, changeH6 = null, changeH1 = null,
        volumeH24 = null, liquidityUsd = null,
        marketCap = null, fdv = null,
    )

    private fun landed(key: String = "1:native") = AssetMarketUi(
        assetKey = key,
        stats = stats,
        points = pts(0, 900, 1800),
        range = ChartRange.H24,
        loading = false,
        statsOutcome = StatsOutcome.OK,
        statsAtMillis = 1_000L,
        chartAtMillis = 1_000L,
    )

    @Test
    fun loadingStatePublishesCachedSnapshotInstantly() {
        val cached = landed()
        val state = MarketRefreshPolicy.loadingState(
            prior = null, assetKey = "1:native",
            range = ChartRange.H24, cached = cached,
        )
        assertTrue(state.loading)
        assertEquals(cached.points, state.points)
        assertEquals(cached.stats, state.stats)
        // Wrong range / wrong asset never replays.
        val otherRange = MarketRefreshPolicy.loadingState(
            prior = null, assetKey = "1:native",
            range = ChartRange.D7, cached = cached,
        )
        assertTrue(otherRange.points.isEmpty())
        val otherAsset = MarketRefreshPolicy.loadingState(
            prior = null, assetKey = "8453:native",
            range = ChartRange.H24, cached = cached,
        )
        assertTrue(otherAsset.points.isEmpty())
    }

    @Test
    fun snapshotMemoryIsBoundedAndSettledOnly() {
        val map = LinkedHashMap<String, AssetMarketUi>()
        MarketRefreshPolicy.rememberSnapshot(map, landed())
        assertEquals(1, map.size)
        // Loading / failed states never evict a real snapshot.
        MarketRefreshPolicy.rememberSnapshot(
            map, landed().copy(loading = true, points = emptyList()),
        )
        MarketRefreshPolicy.rememberSnapshot(
            map,
            landed().copy(statsOutcome = StatsOutcome.FAILED),
        )
        assertEquals(pts(0, 900, 1800), map.values.first().points)
        repeat(MarketRefreshPolicy.MAX_SNAPSHOTS + 5) { i ->
            MarketRefreshPolicy.rememberSnapshot(map, landed("k$i"))
        }
        assertEquals(MarketRefreshPolicy.MAX_SNAPSHOTS, map.size)
        assertFalse(map.containsKey("1:native|H24"))
    }

    // ---- young / pump.fun granularity ----

    @Test
    fun youngPairFetchesMinuteGranularityFirst() {
        val now = 1_700_000_000_000L
        fun created(ageSec: Long) = now - ageSec * 1000L
        // Minutes-old launch: 1m in every range.
        assertEquals(
            1,
            YoungTokenChartPolicy.firstAggregate(
                created(300), ChartRange.H24, now,
            ),
        )
        assertEquals(
            1,
            YoungTokenChartPolicy.firstAggregate(
                created(300), ChartRange.D30, now,
            ),
        )
        // 3h old: 5m.
        assertEquals(
            5,
            YoungTokenChartPolicy.firstAggregate(
                created(3 * 3600), ChartRange.H24, now,
            ),
        )
        // 12h old: H24 nominal 15m already fits; D7 needs 15m.
        assertEquals(
            null,
            YoungTokenChartPolicy.firstAggregate(
                created(12 * 3600), ChartRange.H24, now,
            ),
        )
        assertEquals(
            15,
            YoungTokenChartPolicy.firstAggregate(
                created(12 * 3600), ChartRange.D7, now,
            ),
        )
        // Old / unknown creation: nominal walk.
        assertEquals(
            null,
            YoungTokenChartPolicy.firstAggregate(
                created(48 * 3600), ChartRange.H24, now,
            ),
        )
        assertEquals(
            null,
            YoungTokenChartPolicy.firstAggregate(null, ChartRange.H24, now),
        )
    }

    @Test
    fun pumpCurveDecodeProgressAndPrice() {
        // Live shape 19 Dec: virtual 1,066,535,590 tokens /
        // 57.097 SOL, real token reserves near graduation cap.
        val data = ByteArray(206)
        val disc = byteArrayOf(
            0x17, 0xb7.toByte(), 0xf8.toByte(), 0x37,
            0x60, 0xd8.toByte(), 0xac.toByte(), 0x60,
        )
        disc.copyInto(data)
        fun putU64(offset: Int, value: Long) {
            for (i in 0..7) {
                data[offset + i] = (value shr (8 * i)).toByte()
            }
        }
        putU64(8, 1_066_535_590_049_765L)
        putU64(16, 57_097_910_124L)
        putU64(24, 786_635_590_049_765L)
        putU64(32, 1L)
        putU64(40, 1_000_000_000_000_000L)
        val curve = com.bawa.wallet.market.PumpCurvePolicy
            .decode(data)!!
        assertFalse(curve.complete)
        assertEquals(
            1,
            com.bawa.wallet.market.PumpCurvePolicy
                .progressPercent(curve),
        )
        val price = curve.priceSol!!
        assertTrue(price > BigDecimal("0.00000005"))
        assertTrue(price < BigDecimal("0.00000006"))
        // Wrong discriminator / short data: no row.
        assertEquals(
            null,
            com.bawa.wallet.market.PumpCurvePolicy
                .decode(ByteArray(206)),
        )
        assertEquals(
            null,
            com.bawa.wallet.market.PumpCurvePolicy.decode(null),
        )
    }

    // ---- anatomy source pins ----

    private fun source(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("missing $path from ${File(".").absolutePath}")
    }

    @Test
    fun everyTokenFamilyRendersTheSameChartAnatomy() {
        val portfolio = source(
            "src/main/java/com/bawa/wallet/ui/screens/Portfolio.kt",
        )
        val nonEvm = source(
            "src/main/java/com/bawa/wallet/ui/screens/NonEvm.kt",
        )
        // Unified page carries the chart section.
        assertTrue(portfolio.contains("UnifiedChartSection("))
        assertTrue(portfolio.contains("vm = vm, group = group"))
        assertTrue(portfolio.contains("unified-chart-range-segment"))
        assertTrue(portfolio.contains("unified-detail-position"))
        // SPL + native share TokenChartAnatomy (scrub chart,
        // compact range, candles, skeleton).
        assertEquals(
            2,
            Regex("TokenChartAnatomy\\(").findAll(nonEvm).count() - 1,
        )
        assertTrue(nonEvm.contains("SkeletonChart()"))
        assertTrue(nonEvm.contains("HouseCompactSegment("))
        // The old divergent range species is gone from NonEvm.
        assertFalse(nonEvm.contains("SlidingSegmentedControl"))
        // Spec 23 Dec CELO template order: price/chart,
        // actions, position, market details.
        val marketAt = nonEvm.indexOf("TokenMarketPart.PRICE_CHART")
        val actionsAt = nonEvm.indexOf("nonevm-send-open")
        val positionAt = nonEvm.indexOf("portfolio_your_position")
        val detailsAt = nonEvm.indexOf("TokenMarketPart.DETAILS")
        assertTrue(marketAt in 0 until actionsAt)
        assertTrue(actionsAt < positionAt)
        assertTrue(positionAt < detailsAt)
    }
}
