package com.bawa.wallet.ui

import androidx.compose.ui.graphics.Color
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.ChartScrubPolicy
import com.bawa.wallet.ui.screens.nftAllShowsSkeleton
import com.bawa.wallet.ui.theme.AllocationColors
import com.bawa.wallet.ui.theme.QrCardColors
import com.bawa.wallet.ui.theme.SemanticColors
import com.bawa.wallet.ui.theme.TokenAccentColors
import com.bawa.wallet.ui.theme.SizeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * RECHECK Step 4 Fix Batch F1: one regression test per broken
 * item (each would have failed on the pre-fix tree).
 */
class RecheckFixF1Test {

    // Items 2+3: loads are bounded and settle as failure.
    @Test
    fun boundedReadTimesOutAsFailureNotHang() = runBlocking {
        val result = LoadDeadlinePolicy.bounded(50L) {
            delay(10_000L)
            "never"
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("Timed out"))
    }

    @Test
    fun boundedReadAbandonsNonCooperativeBlockingWork() = runBlocking {
        // OkHttp execute() ignores cancellation: the deadline
        // must settle the caller anyway, not wait for the
        // socket. Pre-fix (plain withTimeout) this took the
        // full blocking duration.
        val started = System.currentTimeMillis()
        val result = LoadDeadlinePolicy.bounded(100L) {
            Thread.sleep(3_000L)
            "never"
        }
        val elapsed = System.currentTimeMillis() - started
        assertTrue(result.isFailure)
        assertTrue("settled in ${elapsed}ms", elapsed < 2_000L)
    }

    @Test
    fun boundedReadPassesSuccessAndFailureThrough() = runBlocking {
        assertEquals("ok", LoadDeadlinePolicy.bounded(5_000L) { "ok" }.getOrNull())
        val failed = LoadDeadlinePolicy.bounded<String>(5_000L) {
            throw IllegalStateException("boom")
        }
        assertTrue(failed.isFailure)
        assertEquals("boom", failed.exceptionOrNull()!!.message)
    }

    @Test
    fun deadlinesAreFiniteAndOrdered() {
        assertTrue(LoadDeadlinePolicy.NFT_CHAIN_MS in 1_000L..20_000L)
        assertTrue(LoadDeadlinePolicy.POSITIONS_MS in 1_000L..20_000L)
        assertTrue(LoadDeadlinePolicy.COSMOS_CHAIN_MS in 1_000L..20_000L)
    }

    // Item 2: skeleton only until the first chain settles.
    @Test
    fun collectiblesSkeletonEndsWhenAnyChainSettles() {
        val loading = WalletViewModel.NftUiState(chainId = 1, loading = true)
        val settledEmpty = WalletViewModel.NftUiState(chainId = 8453)
        val base = Chain.ALL.first { it.chainId == 8453L }
        assertTrue(
            nftAllShowsSkeleton(
                listOf(Chain.ETHEREUM to loading, base to loading.copy(chainId = 8453)),
                mergedEmpty = true,
            ),
        )
        assertFalse(
            nftAllShowsSkeleton(
                listOf(Chain.ETHEREUM to loading, base to settledEmpty),
                mergedEmpty = true,
            ),
        )
        assertFalse(
            nftAllShowsSkeleton(
                listOf(Chain.ETHEREUM to loading),
                mergedEmpty = false,
            ),
        )
    }

    // Item 5: fallback checkpoints segment into singletons
    // under the hourly gap rule (the sparse-chart root cause),
    // and the coarse pick snaps to checkpoints instead.
    @Test
    fun fallbackCheckpointsWouldSegmentUnderGapRule() {
        val now = 1_764_000_000L
        val points = listOf(
            ChartPoint(now - 86_400L, BigDecimal("1500")),
            ChartPoint(now - 21_600L, BigDecimal("1480")),
            ChartPoint(now - 3_600L, BigDecimal("1465")),
            ChartPoint(now, BigDecimal("1460")),
        )
        val segments = ChartScrubPolicy.lineSegments(points, ChartRange.H24)
        assertEquals(listOf(0..0, 1..1, 2..2, 3..3), segments) // 15-min buckets: hourly checkpoints all segment
        // Coarse scrub: mid-plot selects a checkpoint, never Gap.
        val pick = ChartScrubPolicy.pickCoarseLine(points, now - 43_200L)
        assertTrue(pick is ChartScrubPolicy.LinePick.Selected)
    }

    @Test
    fun lineSegmentsKeepContiguousBucketsTogether() {
        val t0 = 1_764_000_000L
        val points = (0..5).map { ChartPoint(t0 + it * 900L, BigDecimal("100")) }
        assertEquals(
            listOf(0..5),
            ChartScrubPolicy.lineSegments(points, ChartRange.H24),
        )
        assertEquals(
            emptyList<IntRange>(),
            ChartScrubPolicy.lineSegments(emptyList(), ChartRange.H24),
        )
    }

    // Item 6 (DL-238): chunks preserves the caller's prefix.
    @Test
    fun chunksPreservesUppercasePrefix() {
        val addr = "0XF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        val chunks = AddressFormat.chunks(addr)
        assertEquals("0XF278", chunks.first())
        assertEquals(addr, chunks.joinToString(""))
        assertEquals(
            addr,
            AddressFormat.grouped(addr).replace(" ", "").replace("\n", ""),
        )
    }

    @Test
    fun semanticSuccessReplacementCarriesTheSameValue() {
        // DL-238: Success is @Deprecated in Theme.kt (Kotlin
        // BINARY retention — the compile warning in the verify
        // log is the API-level proof; reflection cannot see
        // it). Its replacement for the hero tint carries the
        // identical value, so no surface changes colour.
        assertEquals(Color(0xFF2FBF71), SemanticColors.SuccessOnBrand)
        @Suppress("DEPRECATION")
        assertEquals(SemanticColors.Success, SemanticColors.SuccessOnBrand)
    }

    // Item 7 (DSGN-037): the touch floor is 48dp.
    @Test
    fun touchTargetFloorIs48dp() {
        assertEquals(48f, SizeTokens.TouchTarget.value)
    }

    // Item 8 (DSGN-039): moved tokens keep identical values.
    @Test
    fun allocationPaletteValuesIdenticalInTheme() {
        assertEquals(
            listOf(
                Color(0xFF4F46E5), Color(0xFF7C3AED), Color(0xFF0891B2),
                Color(0xFF0F766E), Color(0xFFD97706), Color(0xFFDB2777),
                Color(0xFF65A30D),
            ),
            AllocationColors.Palette,
        )
    }

    @Test
    fun tokenAccentValuesIdenticalInTheme() {
        assertEquals(Color(0xFF2775CA), TokenAccentColors.Usdc)
        assertEquals(Color(0xFF26A17B), TokenAccentColors.Usdt)
        assertEquals(TokenAccentColors.Usdc, TokenAccentPolicy.USDC)
        assertEquals(TokenAccentColors.Usdt, TokenAccentPolicy.USDT)
    }

    @Test
    fun qrCardInkValueIdenticalInTheme() {
        assertEquals(Color(0xFF3A3B41), QrCardColors.Ink)
    }
}
