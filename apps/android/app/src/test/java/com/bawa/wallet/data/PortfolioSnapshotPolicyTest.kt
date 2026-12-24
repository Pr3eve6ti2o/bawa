package com.bawa.wallet.data

import com.bawa.wallet.data.PortfolioSnapshotPolicy.Figure
import com.bawa.wallet.data.PortfolioSnapshotPolicy.SnapshotPoint
import com.bawa.wallet.data.PortfolioSnapshotPolicy.State
import com.bawa.wallet.data.PortfolioSnapshotPolicy.Window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * U8 exit check (unit half): the snapshot policy's boundaries —
 * throttle, prune, baseline selection, change math, window
 * widening — pinned as pure functions of (points, current, now).
 */
class PortfolioSnapshotPolicyTest {

    private val now = 1_700_000_000_000L // fixed epoch ms; only ages matter
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private fun point(ageMs: Long, total: String) =
        SnapshotPoint(now - ageMs, BigDecimal(total))

    // ---------- throttle ----------

    @Test
    fun insertWhenNoSnapshotExists() {
        assertTrue(PortfolioSnapshotPolicy.shouldInsert(null, now))
    }

    @Test
    fun throttleBlocksInsideFifteenMinutes() {
        assertFalse(PortfolioSnapshotPolicy.shouldInsert(now - 14 * 60 * 1000, now))
        assertFalse(PortfolioSnapshotPolicy.shouldInsert(now - PortfolioSnapshotPolicy.THROTTLE_MS + 1, now))
    }

    @Test
    fun throttleAllowsAtExactlyFifteenMinutes() {
        assertTrue(PortfolioSnapshotPolicy.shouldInsert(now - PortfolioSnapshotPolicy.THROTTLE_MS, now))
        assertTrue(PortfolioSnapshotPolicy.shouldInsert(now - 16 * 60 * 1000, now))
    }

    @Test
    fun futureLatestTimestampBlocksInsert() {
        // Clock moved backwards: never burst duplicate points.
        assertFalse(PortfolioSnapshotPolicy.shouldInsert(now + hour, now))
    }

    // ---------- prune ----------

    @Test
    fun pruneCutoffIsThirtyDaysBack() {
        assertEquals(
            now - PortfolioSnapshotPolicy.RETENTION_MS,
            PortfolioSnapshotPolicy.pruneBeforeMillis(now),
        )
        assertEquals(now - 30 * day, PortfolioSnapshotPolicy.pruneBeforeMillis(now))
    }

    // ---------- baseline selection ----------

    @Test
    fun noPointsNoBaseline() {
        assertNull(PortfolioSnapshotPolicy.selectBaseline(emptyList(), now))
    }

    @Test
    fun freshPointsOnlyNoBaseline() {
        val points = listOf(point(1 * hour, "100"), point(10 * hour, "110"))
        assertNull(PortfolioSnapshotPolicy.selectBaseline(points, now))
    }

    @Test
    fun justUnderToleranceNoBaseline() {
        // 19h59m old: inside the 20h tolerance bound -> collecting.
        val points = listOf(point(20 * hour - 60 * 1000, "100"))
        assertNull(PortfolioSnapshotPolicy.selectBaseline(points, now))
    }

    @Test
    fun exactlyTwentyHoursIsBaseline() {
        val p = point(PortfolioSnapshotPolicy.MIN_BASELINE_AGE_MS, "100")
        assertEquals(p, PortfolioSnapshotPolicy.selectBaseline(listOf(p), now))
    }

    @Test
    fun exactlyTwentyFourHoursIsBaseline() {
        val p = point(day, "100")
        assertEquals(p, PortfolioSnapshotPolicy.selectBaseline(listOf(p), now))
    }

    @Test
    fun newestQualifyingWinsOverOlderOnes() {
        val points = listOf(
            point(5 * day, "90"),
            point(25 * hour, "105"),
            point(10 * hour, "120"),
            point(3 * day, "95"),
        )
        // The 25h-old point is the closest reading to 24h ago —
        // not the oldest qualifying one (5 days).
        assertEquals(points[1], PortfolioSnapshotPolicy.selectBaseline(points, now))
    }

    @Test
    fun futurePointNeverQualifies() {
        val points = listOf(SnapshotPoint(now + day, BigDecimal("100")))
        assertNull(PortfolioSnapshotPolicy.selectBaseline(points, now))
    }

    // ---------- change math ----------

    @Test
    fun positiveChangeMath() {
        val f = PortfolioSnapshotPolicy.figure(BigDecimal("2130.49"), point(day, "2000"))
        assertEquals(0, BigDecimal("130.49").compareTo(f.absoluteUsd))
        assertEquals(0, BigDecimal("6.5245").compareTo(f.percent))
    }

    @Test
    fun negativeChangeMath() {
        val f = PortfolioSnapshotPolicy.figure(BigDecimal("1900"), point(day, "2000"))
        assertEquals(0, BigDecimal("-100").compareTo(f.absoluteUsd))
        assertEquals(0, BigDecimal("-5.0000").compareTo(f.percent))
    }

    @Test
    fun zeroBaselineHasAbsoluteButNoPercent() {
        val f: Figure = PortfolioSnapshotPolicy.figure(BigDecimal("100"), point(day, "0"))
        assertEquals(0, BigDecimal("100").compareTo(f.absoluteUsd))
        assertNull(f.percent)
    }

    @Test
    fun zeroBaselineZeroCurrentIsZeroWithoutPercent() {
        val f = PortfolioSnapshotPolicy.figure(BigDecimal.ZERO, point(day, "0"))
        assertEquals(0, BigDecimal.ZERO.compareTo(f.absoluteUsd))
        assertNull(f.percent)
    }

    @Test
    fun soldEverythingIsMinusHundredPercent() {
        val f = PortfolioSnapshotPolicy.figure(BigDecimal.ZERO, point(day, "2000"))
        assertEquals(0, BigDecimal("-2000").compareTo(f.absoluteUsd))
        assertEquals(0, BigDecimal("-100.0000").compareTo(f.percent))
    }

    // ---------- window widening ----------

    @Test
    fun windowLabelsByAge() {
        assertEquals(Window.LAST_24H, PortfolioSnapshotPolicy.windowFor(now - 21 * hour, now))
        // Boundary: exactly 30h old still reads as the last day.
        assertEquals(Window.LAST_24H, PortfolioSnapshotPolicy.windowFor(now - 30 * hour, now))
        assertEquals(Window.SINCE_WEEKDAY, PortfolioSnapshotPolicy.windowFor(now - (30 * hour + 1), now))
        assertEquals(Window.SINCE_WEEKDAY, PortfolioSnapshotPolicy.windowFor(now - 3 * day, now))
        // Boundary: exactly 7 days old switches to the date label.
        assertEquals(Window.SINCE_DATE, PortfolioSnapshotPolicy.windowFor(now - 7 * day, now))
        assertEquals(Window.SINCE_DATE, PortfolioSnapshotPolicy.windowFor(now - 29 * day, now))
    }

    // ---------- evaluate (the one-call decision) ----------

    @Test
    fun evaluateCollectingWithoutBaseline() {
        val state = PortfolioSnapshotPolicy.evaluate(
            listOf(point(2 * hour, "100")), BigDecimal("110"), now,
        )
        assertEquals(State.Collecting, state)
    }

    @Test
    fun evaluateReadyWithBaseline() {
        val baseline = point(day, "2000")
        val state = PortfolioSnapshotPolicy.evaluate(
            listOf(point(2 * hour, "2100"), baseline), BigDecimal("2130.49"), now,
        )
        assertTrue(state is State.Ready)
        state as State.Ready
        assertEquals(baseline.tsMillis, state.baselineTsMillis)
        assertEquals(Window.LAST_24H, state.window)
        assertEquals(0, BigDecimal("130.49").compareTo(state.figure.absoluteUsd))
    }

    @Test
    fun evaluateDaysOldBaselineWidensWindow() {
        val state = PortfolioSnapshotPolicy.evaluate(
            listOf(point(4 * day, "2000")), BigDecimal("2100"), now,
        )
        assertTrue(state is State.Ready)
        assertEquals(Window.SINCE_WEEKDAY, (state as State.Ready).window)
    }
}
