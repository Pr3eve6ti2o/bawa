package com.bawa.wallet.ui

import com.bawa.wallet.prices.PriceService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G28: the net-worth aggregation — the hero's own valuation
 * (PriceService.totalUsd over the remapped price map) applied
 * per account, with the honesty rules pinned: unpriced holdings
 * excluded + counted, a never-loaded account has NO figure
 * (null, not zero), the BTC/SOL fold lands on the current
 * account only, and a worth keyed to the wrong account is
 * dropped rather than misattributed.
 */
class NetWorthPolicyTest {

    private fun eth(raw: String) =
        NetWorthPolicy.Holding(1L, null, BigInteger(raw), 18)

    private fun token(chainId: Long, contract: String, raw: String, decimals: Int) =
        NetWorthPolicy.Holding(chainId, contract, BigInteger(raw), decimals)

    /** The VM's map construction, mirrored: natives priced via
     *  their wrapped contract key. */
    private fun priceMap(vararg entries: Pair<Pair<Long, String>, BigDecimal>) =
        mapOf(*entries)

    @Test
    fun nativeHoldingPricedThroughWrappedNative() {
        val weth = PriceService.wrappedNative(1L)!!.lowercase()
        val worth = NetWorthPolicy.valueAccount(
            index = 0, address = "0xabc",
            holdings = listOf(eth("2000000000000000000")),
            prices = priceMap((1L to weth) to BigDecimal("2000")),
        )
        assertTrue(worth.hasData)
        assertEquals(0, BigDecimal("4000").compareTo(worth.evmUsd!!))
        assertEquals(0, worth.unpricedCount)
    }

    @Test
    fun tokenHoldingPricedByContract() {
        val usdc = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
        val worth = NetWorthPolicy.valueAccount(
            index = 0, address = "0xabc",
            holdings = listOf(token(8453L, usdc, "5000000", 6)),
            prices = priceMap((8453L to usdc) to BigDecimal.ONE),
        )
        assertEquals(0, BigDecimal("5").compareTo(worth.evmUsd!!))
        assertEquals(0, worth.unpricedCount)
    }

    @Test
    fun unpricedHoldingsExcludedAndCounted_zeroBalancesAreNotUnpriced() {
        val worth = NetWorthPolicy.valueAccount(
            index = 0, address = "0xabc",
            holdings = listOf(
                eth("1000000000000000000"),
                token(1L, "0x00000000000000000000000000000000000000aa", "1000", 18),
                token(1L, "0x00000000000000000000000000000000000000bb", "0", 18),
            ),
            prices = emptyMap(),
        )
        assertTrue(worth.hasData)
        // Everything unpriced: the figure is the priced sum (0),
        // and the two nonzero unpriced holdings are counted —
        // the zero-balance row is not a holding at all.
        assertEquals(0, BigDecimal.ZERO.compareTo(worth.evmUsd!!))
        assertEquals(2, worth.unpricedCount)
    }

    @Test
    fun accountWithNoRowsHasNoFigure() {
        val worth = NetWorthPolicy.valueAccount(1, "0xdef", emptyList(), emptyMap())
        assertFalse(worth.hasData)
        assertNull(worth.evmUsd)
        assertEquals(0, worth.unpricedCount)
    }

    @Test
    fun nativeOnUnknownChainIsUnpriced() {
        val worth = NetWorthPolicy.valueAccount(
            index = 0, address = "0xabc",
            holdings = listOf(NetWorthPolicy.Holding(999999L, null, BigInteger.TEN, 18)),
            prices = emptyMap(),
        )
        assertTrue(worth.hasData)
        assertEquals(1, worth.unpricedCount)
    }

    @Test
    fun combineSumsIncludedOnlyAndFoldsNonEvmIntoCurrentOnly() {
        val accounts = listOf(
            AccountUi(0, "Account 1", "0xAAA"),
            AccountUi(1, "Account 2", "0xBBB"),
            AccountUi(2, "Account 3", "0xCCC"),
        )
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xaaa", true, BigDecimal("100"), 1),
            NetWorthPolicy.AccountWorth(1, "0xbbb", true, BigDecimal("50"), 0),
            NetWorthPolicy.AccountWorth(2, "0xccc", false, null, 0),
        )
        val combined = NetWorthPolicy.combine(
            accounts, worths, currentIndex = 1, currentNonEvmUsd = BigDecimal("7"),
        )
        // 100 (acct 0) + 50 + 7 BTC/SOL (acct 1, current) = 157;
        // account 3 contributes nothing and is not counted in.
        assertEquals(0, BigDecimal("157").compareTo(combined.combinedUsd))
        assertEquals(2, combined.includedAccounts)
        assertEquals(3, combined.totalAccounts)
        assertEquals(1, combined.unpricedHoldings)
        assertTrue(combined.includesCurrentNonEvm)
        val rows = combined.rows.associateBy { it.index }
        assertEquals(0, BigDecimal("100").compareTo(rows[0]!!.totalUsd!!))
        assertEquals(0, BigDecimal("57").compareTo(rows[1]!!.totalUsd!!))
        assertNull(rows[2]!!.totalUsd)
        assertFalse(rows[2]!!.hasData)
        assertTrue(rows[1]!!.isCurrent)
    }

    @Test
    fun lastKnownFillsOnlyTheNoFigureGapAndNeverSums() {
        // QA-008: an account with no live figure carries its
        // last-known snapshot total — labelled, un-summed —
        // while an account WITH a live figure never shows the
        // stale one.
        val accounts = listOf(
            AccountUi(0, "Account 1", "0xAAA"),
            AccountUi(1, "Account 2", "0xBBB"),
            AccountUi(2, "Account 3", "0xCCC"),
        )
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xaaa", true, BigDecimal("100"), 0),
            NetWorthPolicy.AccountWorth(1, "0xbbb", false, null, 0),
            NetWorthPolicy.AccountWorth(2, "0xccc", false, null, 0),
        )
        val combined = NetWorthPolicy.combine(
            accounts, worths,
            currentIndex = 0,
            currentNonEvmUsd = BigDecimal.ZERO,
            lastKnownByIndex = mapOf(0 to BigDecimal("999"), 1 to BigDecimal("42")),
        )
        val rows = combined.rows.associateBy { it.index }
        // Live figure wins: no last-known on account 1's row.
        assertNull(rows[0]!!.lastKnownUsd)
        // The gap is filled for account 2…
        assertEquals(0, BigDecimal("42").compareTo(rows[1]!!.lastKnownUsd!!))
        assertNull(rows[1]!!.totalUsd)
        // …and absent where no snapshot exists.
        assertNull(rows[2]!!.lastKnownUsd)
        // Last-known money never enters the combined sum.
        assertEquals(0, BigDecimal("100").compareTo(combined.combinedUsd))
        assertEquals(1, combined.includedAccounts)
    }

    @Test
    fun combineRecordsWatchExclusion() {
        // AUD-021: while a watch account is selected, the
        // combined result records the exclusion so the sheet
        // can state that the watched account is not in the
        // figure — the sum itself is unchanged.
        val accounts = listOf(
            AccountUi(0, "Account 1", "0xAAA"),
            AccountUi(1, "Account 2", "0xBBB"),
        )
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xaaa", true, BigDecimal("100"), 0),
            NetWorthPolicy.AccountWorth(1, "0xbbb", true, BigDecimal("50"), 0),
        )
        val watching = NetWorthPolicy.combine(
            accounts, worths, currentIndex = 0,
            currentNonEvmUsd = BigDecimal.ZERO, watchExcluded = true,
        )
        assertTrue(watching.watchExcluded)
        assertEquals(0, BigDecimal("150").compareTo(watching.combinedUsd))
        val own = NetWorthPolicy.combine(
            accounts, worths, currentIndex = 0, currentNonEvmUsd = BigDecimal.ZERO,
        )
        assertFalse(own.watchExcluded)
    }

    @Test
    fun combineDropsWorthKeyedToAnotherAccount() {
        // A worth whose address does not match the account at
        // its index (a stale list from before a wallet
        // re-creation) must not land on the new account's row.
        val accounts = listOf(AccountUi(0, "Account 1", "0xNEW"))
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xOLD", true, BigDecimal("999"), 0),
        )
        val combined = NetWorthPolicy.combine(
            accounts, worths, currentIndex = 0, currentNonEvmUsd = BigDecimal.ZERO,
        )
        assertEquals(0, combined.includedAccounts)
        assertEquals(0, BigDecimal.ZERO.compareTo(combined.combinedUsd))
        assertFalse(combined.rows[0].hasData)
        assertFalse(combined.includesCurrentNonEvm)
    }

    @Test
    fun combineSwitchingCurrentMovesTheFold() {
        val accounts = listOf(
            AccountUi(0, "Account 1", "0xAAA"),
            AccountUi(1, "Account 2", "0xBBB"),
        )
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xaaa", true, BigDecimal("10"), 0),
            NetWorthPolicy.AccountWorth(1, "0xbbb", true, BigDecimal("20"), 0),
        )
        val asZero = NetWorthPolicy.combine(accounts, worths, 0, BigDecimal("5"))
        val asOne = NetWorthPolicy.combine(accounts, worths, 1, BigDecimal("5"))
        assertEquals(0, BigDecimal("15").compareTo(asZero.rows[0].totalUsd!!))
        assertEquals(0, BigDecimal("20").compareTo(asZero.rows[1].totalUsd!!))
        assertEquals(0, BigDecimal("10").compareTo(asOne.rows[0].totalUsd!!))
        assertEquals(0, BigDecimal("25").compareTo(asOne.rows[1].totalUsd!!))
        // The combined figure itself is switch-invariant: the
        // fold is in exactly one row either way.
        assertEquals(0, asZero.combinedUsd.compareTo(asOne.combinedUsd))
    }

    @Test
    fun combineFoldsNonEvmForACurrentAccountWithNoEvmFigure() {
        // AUD-082: the current account holds only BTC/SOL.
        // The fold used to require an EVM total to ride on,
        // so the money vanished from the combined figure
        // and the row read as no-figure.
        val accounts = listOf(
            AccountUi(0, "Account 1", "0xAAA"),
            AccountUi(1, "Account 2", "0xBBB"),
        )
        val worths = listOf(
            NetWorthPolicy.AccountWorth(0, "0xaaa", true, BigDecimal("100"), 0),
            NetWorthPolicy.AccountWorth(1, "0xbbb", false, null, 0),
        )
        val combined = NetWorthPolicy.combine(
            accounts, worths, currentIndex = 1, currentNonEvmUsd = BigDecimal("7"),
        )
        assertEquals(0, BigDecimal("107").compareTo(combined.combinedUsd))
        assertEquals(2, combined.includedAccounts)
        assertTrue(combined.includesCurrentNonEvm)
        val row = combined.rows.first { it.index == 1 }
        assertEquals(0, BigDecimal("7").compareTo(row.totalUsd!!))
        assertFalse(row.hasData)
    }
}
