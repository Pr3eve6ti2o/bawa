package com.bawa.wallet.ui.screens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.FeedRow
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.ui.FiatCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** VA-34..38 (retest10h): Activity/Networks presentation helpers. */
class Retest10hVa3438Test {

    private fun entry(hash: String, valueRaw: String) = FeedEntry(
        HistoryItem(
            chainId = Chain.ETHEREUM.chainId,
            hash = hash,
            timestampMillis = 1_700_000_000_000L,
            direction = Direction.IN,
            counterparty = null,
            valueRaw = valueRaw,
            feeWei = null,
            status = "ok",
            method = null,
            isTokenTransfer = false,
            tokenContract = null,
            tokenSymbol = null,
            tokenDecimals = null,
            pending = false,
        ),
        Chain.ETHEREUM,
        null,
    )

    @Test
    fun tinyFiatUsesTinyNotationAndSpokenPlain() {
        // >2 leading zeros collapse to the subscript count.
        assertEquals(
            "≈ \$0.0₅1593",
            activityFiatText(BigDecimal("0.000001593"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // Two zeros stay plain, 4 significant figures (VA-35's
        // $0.001593 shape — never a raw 6dp figure).
        assertEquals(
            "≈ \$0.001593",
            activityFiatText(BigDecimal("0.001593"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "approximately \$0.000001593",
            activityFiatSpoken(BigDecimal("0.000001593"), FiatCurrency.USD, BigDecimal.ONE, "approximately"),
        )
        // Normal values unchanged.
        assertEquals(
            "≈ \$1.84",
            activityFiatText(BigDecimal("1.84"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun dustGroupSitsBelowRealActivity() {
        val dust = entry("0xd1", "0")
        val real1 = entry("0xr1", "1000")
        val real2 = entry("0xr2", "2000")
        val rows = activityRowsDustLast(
            ActivityFeed.rowsFor(listOf(dust, real1, real2)),
        )
        assertEquals(3, rows.size)
        assertTrue(rows[0] is FeedRow.Single)
        assertTrue(rows[1] is FeedRow.Single)
        val group = rows[2] as FeedRow.DustGroup
        assertEquals(listOf(dust), group.entries)
        // Real order preserved, nothing dropped.
        assertEquals(
            listOf("0xr1", "0xr2"),
            rows.filterIsInstance<FeedRow.Single>().map { it.entry.item.hash },
        )
    }

    @Test
    fun unknownTokenSaidOnce() {
        assertNull(activityBadgeToShow("Unknown token", "Unknown token"))
        // Other safety badges still show, whatever the symbol.
        assertEquals("Suspected spam", activityBadgeToShow("Suspected spam", "Unknown token"))
        assertEquals("Unknown token", activityBadgeToShow("Unknown token", "ETH"))
        assertNull(activityBadgeToShow(null, "ETH"))
    }

    @Test
    fun directoryMoreCountIsDirectoryOnly() {
        // SA-01 batch12: count only; the words live in
        // EN/ES resources (chaindir_more, EN verbatim
        // pinned in I18nSliceTest).
        assertEquals(28, directoryMoreCount(36, 8))
        assertNull(directoryMoreCount(8, 8))
        assertNull(directoryMoreCount(3, 3))
    }
}
