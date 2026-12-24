package com.bawa.wallet.ui

import com.bawa.wallet.positions.PositionsPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * FIX-ALL Batch A regression pins (bughunt6h BH-307/610/
 * 707/805, BH-202/024/605, BH-205, BH-203, BH-009/023/313,
 * BH-705, BH-608, BH-511/217/S04).
 */
class FixAllBatchATest {

    private fun entry(
        kind: String = "XRP",
        raw: BigInteger = BigInteger("1000000"),
        value: BigDecimal? = BigDecimal("500"),
        known: Boolean = true,
        price: BigDecimal? = BigDecimal("2"),
    ) = WalletViewModel.NonEvmUi(
        kind, kind, kind, "addr-$kind", raw, 6, price, value,
        balanceKnown = known,
    )

    // BH-307/610: unlanded leg is incomplete, watch is not.
    @Test fun unlandedNonEvmLegIsIncomplete() {
        val c = HomeTotalPolicy.completeness(false, emptyList(), 0)
        assertTrue(c.incomplete); assertTrue(c.nonEvmPending)
        assertEquals("", HomeTotalPolicy.floorPrefix(c.incomplete, held = false)) // spec 23 Dec no ≥
        val watch = HomeTotalPolicy.completeness(true, emptyList(), 0)
        assertFalse(watch.incomplete)
    }

    // BH-307: unknown balances are counted, not invisible.
    @Test fun unknownBalancesCountAsMissing() {
        val c = HomeTotalPolicy.completeness(
            false,
            listOf(entry(known = false, raw = BigInteger.ZERO, value = null)),
            evmUnpricedNonzero = 1,
        )
        assertTrue(c.incomplete)
        assertEquals(2, c.missingCount)
    }

    // BH-307/009: settled total held, partial floor above it shown.
    @Test fun heldTotalPreventsCollapse() {
        val held = HomeTotalPolicy.displayTotal(
            BigDecimal("0.01"), incomplete = true,
            lastComplete = BigDecimal("2619.86"),
        )
        assertEquals(BigDecimal("2619.86"), held)
        assertTrue(HomeTotalPolicy.isHeld(BigDecimal("0.01"), held, true))
        assertEquals("", HomeTotalPolicy.floorPrefix(true, held = true))
        val floor = HomeTotalPolicy.displayTotal(
            BigDecimal("2700"), incomplete = true,
            lastComplete = BigDecimal("2619.86"),
        )
        assertEquals(BigDecimal("2700"), floor)
        assertEquals(
            BigDecimal("10"),
            HomeTotalPolicy.displayTotal(BigDecimal("10"), false, BigDecimal("2619")),
        )
    }

    // BH-707/805: stale stamp + refresh due.
    @Test fun staleStampSaysSoAndRefreshIsDue() {
        val at = 1_000_000L
        assertTrue(HomeTotalPolicy.isStale(at, at + 21 * 60_000L))
        assertFalse(HomeTotalPolicy.isStale(at, at + 60_000L))
        assertTrue(HomeTotalPolicy.refreshDue(null, at))
        assertTrue(HomeTotalPolicy.refreshDue(at, at + 3 * 60_000L))
        val text = HeroPolicy.freshnessText(
            at, lastAttemptFailed = false, unpricedCount = 0,
            nowMillis = at + 21 * 60_000L,
        )
        assertTrue(text!!.startsWith("as of"))
        assertTrue(HeroPolicy.freshnessText(
            at, lastAttemptFailed = false, unpricedCount = 0,
            nowMillis = at + 21 * 60_000L, detailed = true,
        )!!.contains("may be out of date"))
    }

    // BH-307: price failure revalues at previous price.
    @Test fun priceFailureKeepsKnownValue() {
        val previous = entry(kind = "BTC", raw = BigInteger("100000000"),
            value = BigDecimal("50000"), price = BigDecimal("50000"))
            .copy(decimals = 8, address = "bc1qexample")
        val e = NonEvmRefreshPolicy.nativeEntry(
            previous = previous, kind = "BTC", name = "Bitcoin",
            symbol = "BTC", address = "bc1qexample",
            balanceRaw = BigInteger("200000000"), decimals = 8,
            usdPrice = null, usdValue = null, changeH24 = null,
        )
        assertEquals(BigDecimal("50000"), e.usdPrice)
        assertEquals(0, BigDecimal("100000").compareTo(e.usdValue))
    }

    // BH-202: cached per-account legs fold; no collapse.
    @Test fun netWorthFoldsEveryAccountsOwnLeg() {
        val accounts = listOf(
            AccountUi(0, "Account 1", "0xAAA"),
            AccountUi(1, "Account 2", "0xBBB"),
        )
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xAAA", true, BigDecimal("0.01"), 0),
            NetWorthPolicy.AccountWorth(1, "0xBBB", true, BigDecimal.ZERO, 0),
        )
        val combined = NetWorthPolicy.combine(
            accounts, worths, currentIndex = 1,
            currentNonEvmUsd = BigDecimal.ZERO,
            nonEvmByIndex = mapOf(0 to BigDecimal("2619.85")),
        )
        assertEquals(0, BigDecimal("2619.86").compareTo(combined.combinedUsd))
        assertEquals(2, combined.nonEvmAccountsCovered)
        val state = ManageWalletPolicy.totalState(combined, 2)
        assertFalse(state.partial)
        assertFalse(state.nonEvmIncomplete)
    }

    // BH-202/610: partial dust carries the floor marker.
    @Test fun partialDustCarriesFloorMarker() {
        assertEquals(
            "<\$0.01", // spec 23 Dec no ≥
            ManageWalletPolicy.formatRowBalance(
                BigDecimal("0.001"), FiatDisplay.USD_ONLY, partial = true,
            ),
        )
    }

    // BH-203: explanation names each exclusion.
    @Test fun totalExplanationNamesExclusions() {
        val state = ManageWalletPolicy.TotalState(
            figureUsd = BigDecimal("10"), partial = true,
            includedAccounts = 1, totalAccounts = 2,
            unpricedHoldings = 2, includesCurrentNonEvm = true,
            watchExcluded = true, nonEvmAccountsCovered = 1,
        )
        val lines = ManageWalletPolicy.totalExplanation(state, 1)
        assertTrue(lines.any { it.contains("aren't counted") }) // spec 23 Dec reworded, no ≥
        assertTrue(lines.any { it.contains("1 of 2 accounts") })
        assertTrue(lines.any { it.contains("2 holdings have no price") })
        assertTrue(lines.any { it.contains("Removed accounts") })
        assertTrue(lines.any { it.contains("watch-only") })
    }

    // BH-205: zero address refused at every door.
    @Test fun zeroAddressWatchRefused() {
        val zero = WatchAccountRules.ZERO_ADDRESS
        assertTrue(
            WatchAccountRules.classifyInput(zero)
                is WatchAccountRules.Target.Invalid,
        )
        assertTrue(
            WatchAccountRules.validateNew(zero, "", null, emptyList(), emptyList())
                is WatchAccountRules.AddResult.Error,
        )
        assertTrue(
            WatchAccountRules.classifyInput("0x123")
                is WatchAccountRules.Target.Invalid,
        )
    }

    // BH-705: hiding never destroys the chosen sort.
    @Test fun hideBalancesKeepsRequestedSort() {
        assertEquals(
            HomeSort.NAME,
            HomeListPolicy.effectiveSort(HomeSort.VALUE, hideBalances = true),
        )
        assertEquals(
            HomeSort.entries,
            HomeListPolicy.sortOptions(hideBalances = true),
        )
        assertEquals(
            "Balances hidden — sorted by name",
            HomeListPolicy.sortHiddenNote(true, HomeSort.VALUE),
        )
        assertEquals(null, HomeListPolicy.sortHiddenNote(false, HomeSort.VALUE))
        assertEquals(null, HomeListPolicy.sortHiddenNote(true, HomeSort.NAME))
    }

    // BH-608: row subtitle anatomy is constant.
    @Test fun rowMetadataAlwaysHasPriceSlot() {
        // Anatomy package (VH-102): identity first, price
        // last — one-line ellipsis eats the price.
        assertEquals("1 chain · —", HomeTotalPolicy.rowMetadata(null, "1 chain"))
        assertEquals("1 chain · \$5.90", HomeTotalPolicy.rowMetadata("\$5.90", "1 chain"))
    }

    // BH-511/217/S04: one verdict, scoped empty, words not amber.
    @Test fun positionsVerdictNeverContradicts() {
        assertEquals(
            PositionsPolicy.Verdict.COULDNT_CHECK,
            PositionsPolicy.verdict(failedCount = 1, allEmpty = true),
        )
        assertEquals(
            PositionsPolicy.Verdict.NO_POSITIONS,
            PositionsPolicy.verdict(failedCount = 0, allEmpty = true),
        )
        assertEquals(
            PositionsPolicy.Verdict.NONE,
            PositionsPolicy.verdict(failedCount = 0, allEmpty = false),
        )
        assertEquals("No Ethereum positions found", PositionsPolicy.emptyHeading(1))
        assertEquals("No positions", PositionsPolicy.emptyHeading(0))
        assertTrue(
            PositionsPolicy.coverageChipLabel(PositionsPolicy.CoverageChip.PARTIAL)
                .contains("some unpriced"),
        )
    }
}
