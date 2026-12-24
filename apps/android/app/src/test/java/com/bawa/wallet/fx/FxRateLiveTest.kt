package com.bawa.wallet.fx

import com.bawa.wallet.ui.FiatCurrency
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * S2 live read: the real keyless endpoint answers and parses.
 * Bounds are deliberately loose (rates move daily) — the point is
 * the shape and the sign, not today's numbers.
 */
class FxRateLiveTest {
    @Test
    fun liveRatesFromOpenErApi() = runBlocking {
        val rates = FxRateService().fetchRates()
        assertTrue("expected rates, got $rates", rates.isNotEmpty())
        val eur = rates[FiatCurrency.EUR]
        val gbp = rates[FiatCurrency.GBP]
        val inr = rates[FiatCurrency.INR]
        assertTrue("EUR missing", eur != null)
        assertTrue("GBP missing", gbp != null)
        assertTrue("INR missing", inr != null)
        assertTrue("EUR sane", eur!! > BigDecimal("0.5") && eur < BigDecimal("1.5"))
        assertTrue("GBP sane", gbp!! > BigDecimal("0.5") && gbp < BigDecimal("1.5"))
        assertTrue("INR sane", inr!! > BigDecimal("40") && inr < BigDecimal("200"))
        println("live FX: EUR=$eur GBP=$gbp INR=$inr")
    }
}
