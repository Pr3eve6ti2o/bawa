package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.ZoneId

/**
 * G11: the stats-scoped compact formatter (spec §5 table), the
 * pool-age buckets, and the per-section freshness policy.
 * formatCompact (S2) is pinned separately in FiatCurrencyTest
 * and is NOT what these assert — the trimmed spec shape lives
 * only in the stats grid.
 */
class StatsPolicyTest {

    private val usd = FiatCurrency.USD
    private val one = BigDecimal.ONE

    @Test
    fun compactSpecMatchesTheSpecTable() {
        assertEquals("$1.23B", FiatMoney.formatCompactSpec(BigDecimal("1230000000"), usd, one))
        assertEquals("$45.6M", FiatMoney.formatCompactSpec(BigDecimal("45600000"), usd, one))
        assertEquals("$789K", FiatMoney.formatCompactSpec(BigDecimal("789000"), usd, one))
        assertEquals("$12.34", FiatMoney.formatCompactSpec(BigDecimal("12.34"), usd, one))
    }

    @Test
    fun compactSpecTrimsZerosAndPromotesAtTheBoundary() {
        assertEquals("$1M", FiatMoney.formatCompactSpec(BigDecimal("1000000"), usd, one))
        assertEquals("$1.5M", FiatMoney.formatCompactSpec(BigDecimal("1500000"), usd, one))
        // 999,995 scales to 1000.00K — promoted, never "$1000K".
        assertEquals("$1M", FiatMoney.formatCompactSpec(BigDecimal("999995"), usd, one))
        assertEquals("$999.95K", FiatMoney.formatCompactSpec(BigDecimal("999950"), usd, one))
        assertEquals("$2.5T", FiatMoney.formatCompactSpec(BigDecimal("2500000000000"), usd, one))
    }

    @Test
    fun compactSpecZeroAndSubCent() {
        assertEquals("$0", FiatMoney.formatCompactSpec(BigDecimal.ZERO, usd, one))
        assertEquals("<$0.01", FiatMoney.formatCompactSpec(BigDecimal("0.005"), usd, one))
        assertEquals("$0.50", FiatMoney.formatCompactSpec(BigDecimal("0.5"), usd, one))
    }

    @Test
    fun poolAgeBuckets() {
        val now = 1_800_000_000_000L
        val day = 86_400_000L
        assertEquals("<1d", PoolAge.format(now - 12 * 3_600_000L, now))
        assertEquals("12d", PoolAge.format(now - 12 * day, now))
        assertEquals("3mo", PoolAge.format(now - 95 * day, now))
        assertEquals("1y", PoolAge.format(now - 365 * day, now))
        assertEquals("1.1y", PoolAge.format(now - 400 * day, now))
        assertNull(PoolAge.format(0L, now))
        assertNull(PoolAge.format(now + day, now))
    }

    @Test
    fun freshnessThresholdsPerSection() {
        val at = 1_000_000L
        // Price: 5-minute threshold.
        assertEquals(
            SectionFreshness.Freshness.Fresh,
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, at, false, at + 5 * 60_000L,
            ),
        )
        assertEquals(
            SectionFreshness.Freshness.Stale(at),
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, at, false, at + 5 * 60_000L + 1,
            ),
        )
        // Balance: 2-minute threshold.
        assertEquals(
            SectionFreshness.Freshness.Stale(at),
            SectionFreshness.freshness(
                SectionFreshness.Section.BALANCE, at, false, at + 2 * 60_000L + 1,
            ),
        )
        // Stats/chart: 15 minutes.
        assertEquals(
            SectionFreshness.Freshness.Fresh,
            SectionFreshness.freshness(
                SectionFreshness.Section.STATS, at, false, at + 15 * 60_000L,
            ),
        )
    }

    @Test
    fun staleWinsOverUpdateFailed() {
        val at = 1_000_000L
        assertEquals(
            SectionFreshness.Freshness.Stale(at),
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, at, true, at + 10 * 60_000L,
            ),
        )
        // Fresh data + a failed refresh: update-failed with the time.
        assertEquals(
            SectionFreshness.Freshness.UpdateFailed(at),
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, at, true, at + 60_000L,
            ),
        )
        // No data + a failed first load: update-failed, no time.
        assertEquals(
            SectionFreshness.Freshness.UpdateFailed(null),
            SectionFreshness.freshness(
                SectionFreshness.Section.PRICE, null, true, at,
            ),
        )
    }

    @Test
    fun badgeTextShapes() {
        val utc = ZoneId.of("UTC")
        // 1_000_000 ms after epoch = 00:16:40 UTC.
        assertEquals(
            "Stale · As of 00:16",
            SectionFreshness.badgeText(SectionFreshness.Freshness.Stale(1_000_000L), utc),
        )
        assertEquals(
            "Update failed · As of 00:16",
            SectionFreshness.badgeText(SectionFreshness.Freshness.UpdateFailed(1_000_000L), utc),
        )
        assertEquals(
            "Update failed",
            SectionFreshness.badgeText(SectionFreshness.Freshness.UpdateFailed(null), utc),
        )
        assertNull(SectionFreshness.badgeText(SectionFreshness.Freshness.Fresh, utc))
    }
}
