package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.MarketService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * B20 live check: the real MarketService against the real keyless
 * APIs from the device — USDC on Base must price at the peg, expose
 * a base-side chart pool, and return a near-peg 24-point series.
 */
class B20LiveMarketTest {

    @Test
    fun liveUsdcOnBase() = runBlocking {
        val service = MarketService()
        val stats = service.fetchStats(Chain.BASE, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")
        assertNotNull("stats from DexScreener", stats)
        stats!!
        assertTrue(
            "USDC at peg, was ${stats.priceUsd}",
            stats.priceUsd > BigDecimal("0.98") && stats.priceUsd < BigDecimal("1.02"),
        )
        assertNotNull("base-side chart pool exists", stats.chartPairAddress)
        val points = service.fetchChart(Chain.BASE, stats.chartPairAddress!!, ChartRange.H24)
        assertEquals("24 hourly points", 24, points.size)
        assertTrue(
            "series near peg",
            points.all { it.close > BigDecimal("0.98") && it.close < BigDecimal("1.02") },
        )
    }
}
