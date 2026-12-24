package com.bawa.wallet.market

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * PR-2 (pipeline plan 2.5): the 24H volume delta's honesty
 * gates — 48 consecutive hourly candles, every volume
 * present, a positive previous window. Anything less and
 * the delta is null, so the token page's volume row stays
 * a level rather than wearing a percentage the data cannot
 * support.
 */
class VolumeDeltaPolicyTest {

    private val start = 1_700_000_000L

    private fun candle(ts: Long, volume: String?): Candle = Candle(
        epochSeconds = ts,
        open = BigDecimal.ONE, high = BigDecimal.ONE,
        low = BigDecimal.ONE, close = BigDecimal.ONE,
        volume = volume?.let { BigDecimal(it) },
    )

    /** [count] consecutive hourly candles from [start], all
     *  carrying [volume] except where [volumes] overrides by index. */
    private fun series(
        count: Int,
        volume: String = "100",
        volumes: Map<Int, String?> = emptyMap(),
        gapAt: Int? = null,
    ): List<Candle> = (0 until count).map { i ->
        val shift = if (gapAt != null && i >= gapAt) 3600L else 0L
        candle(start + i * 3600L + shift, if (i in volumes) volumes[i] else volume)
    }

    @Test
    fun deltaPositiveWhenCurrentWindowOutrunsPrevious() {
        val candles = series(24, "100") + series(24, "150").mapIndexed { i, c ->
            c.copy(epochSeconds = start + (24 + i) * 3600L)
        }
        val delta = VolumeDeltaPolicy.deltaPct(candles)
        assertTrue(delta!!.compareTo(BigDecimal("50")) == 0)
    }

    @Test
    fun deltaNegativeWhenCurrentWindowFalls() {
        val candles = series(24, "200") + series(24, "100").mapIndexed { i, c ->
            c.copy(epochSeconds = start + (24 + i) * 3600L)
        }
        val delta = VolumeDeltaPolicy.deltaPct(candles)
        assertTrue(delta!!.compareTo(BigDecimal("-50")) == 0)
    }

    @Test
    fun fewerThan48CandlesIsNull() {
        assertNull(VolumeDeltaPolicy.deltaPct(series(47)))
    }

    @Test
    fun anHourGapVoidsTheDelta() {
        // 48 candles, but one hour is missing mid-series —
        // the windows are then not the two days claimed.
        assertNull(VolumeDeltaPolicy.deltaPct(series(48, gapAt = 30)))
    }

    @Test
    fun aMissingVolumeCellVoidsTheDelta() {
        assertNull(VolumeDeltaPolicy.deltaPct(series(48, volumes = mapOf(7 to null))))
        assertNull(VolumeDeltaPolicy.deltaPct(series(48, volumes = mapOf(40 to null))))
    }

    @Test
    fun zeroPreviousWindowIsNull() {
        val candles = series(24, "0") + series(24, "100").mapIndexed { i, c ->
            c.copy(epochSeconds = start + (24 + i) * 3600L)
        }
        assertNull(VolumeDeltaPolicy.deltaPct(candles))
    }

    @Test
    fun onlyTheLast48CandlesCount() {
        // Two stale candles with enormous volume precede the
        // two flat windows — the delta must ignore them.
        val stale = listOf(
            candle(start - 7200L, "999999"),
            candle(start - 3600L, "999999"),
        )
        val delta = VolumeDeltaPolicy.deltaPct(stale + series(48, "100"))
        assertTrue(delta!!.compareTo(BigDecimal.ZERO) == 0)
    }
}
