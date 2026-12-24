package com.bawa.wallet.ui.screens

import com.bawa.wallet.market.Candle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * U12: the candle renderer's pure derivations — body/wick spans,
 * up/down classification, the window extremes the labels show,
 * and volume fractions. (The Canvas drawing itself is verified
 * by the U12 instrumented capture.)
 */
class CandleGeometryTest {

    private fun candle(
        open: String,
        high: String,
        low: String,
        close: String,
        volume: String? = null,
        ts: Long = 0,
    ) = Candle(
        epochSeconds = ts,
        open = BigDecimal(open),
        high = BigDecimal(high),
        low = BigDecimal(low),
        close = BigDecimal(close),
        volume = volume?.let { BigDecimal(it) },
    )

    private fun assertBd(expected: String, actual: BigDecimal) =
        assertTrue("$expected vs $actual", BigDecimal(expected).compareTo(actual) == 0)

    @Test
    fun upCandleBodySpansOpenToCloseWickSpansHighToLow() {
        val shape = candleShape(candle("100", "112", "97", "110"))
        assertTrue(shape.up)
        assertBd("110", shape.bodyTop)
        assertBd("100", shape.bodyBottom)
        assertBd("112", shape.wickTop)
        assertBd("97", shape.wickBottom)
    }

    @Test
    fun downCandleBodyFlipsWickUnchanged() {
        val shape = candleShape(candle("110", "112", "97", "100"))
        assertFalse(shape.up)
        assertBd("110", shape.bodyTop)
        assertBd("100", shape.bodyBottom)
        assertBd("112", shape.wickTop)
        assertBd("97", shape.wickBottom)
    }

    @Test
    fun dojiIsUpWithAFlatBody() {
        // close == open: the line chart's >= direction convention
        // calls it up; the body collapses to a line (the renderer
        // gives it a minimum sliver — a drawing concern, not here).
        val shape = candleShape(candle("100", "105", "95", "100"))
        assertTrue(shape.up)
        assertBd("100", shape.bodyTop)
        assertBd("100", shape.bodyBottom)
    }

    @Test
    fun priceRangeIsLowestLowToHighestHighNotCloses() {
        val candles = listOf(
            candle("100", "110", "90", "105"),
            candle("105", "130", "101", "102"),
            candle("102", "108", "85", "107"),
        )
        val range = candlePriceRange(candles)!!
        assertBd("85", range.first)
        assertBd("130", range.second)
        // The closes alone would claim 102..107 — the labels must
        // describe the wicks the chart actually draws.
        assertTrue(range.first < candles.minOf { it.close })
        assertTrue(range.second > candles.maxOf { it.close })
        assertNull(candlePriceRange(emptyList()))
    }

    @Test
    fun volumeFractionsScaleToTheWindowMax() {
        val candles = listOf(
            candle("1", "1", "1", "1", volume = "50"),
            candle("1", "1", "1", "1", volume = "200"),
            candle("1", "1", "1", "1", volume = null),
            candle("1", "1", "1", "1", volume = "0"),
        )
        val max = candleMaxVolume(candles)!!
        assertBd("200", max)
        assertEquals(0.25f, candleVolumeFraction(candles[0], max), 1e-6f)
        assertEquals(1f, candleVolumeFraction(candles[1], max), 1e-6f)
        // Missing or zero volume draws no bar — never an invented one.
        assertEquals(0f, candleVolumeFraction(candles[2], max), 0f)
        assertEquals(0f, candleVolumeFraction(candles[3], max), 0f)
    }

    @Test
    fun noPositiveVolumeMeansNoVolumeBand() {
        val candles = listOf(
            candle("1", "1", "1", "1", volume = null),
            candle("1", "1", "1", "1", volume = "0"),
        )
        assertNull(candleMaxVolume(candles))
        assertNull(candleMaxVolume(emptyList()))
    }
}
