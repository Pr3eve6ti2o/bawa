package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Manage wallet (16 Dec 2026 reference anatomy): plain
 * default names, live search, dust formatting, Total-assets
 * honesty and collapse-vs-search (ui/ManageWalletPolicy.kt).
 */
class ManageWalletPolicyTest {

    private val accounts = listOf(
        AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
        AccountUi(1, "Account 2", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
        AccountUi(2, "Trading", "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"),
        AccountUi(9, "Account 10", "0x000000000000000000000000000000000000000a"),
    )

    // ---- plain naming (FINAL-TOUR-1 defect 7) ----

    @Test
    fun defaultNamesArePlainEverywhere() {
        assertEquals("Account 1", ManageWalletPolicy.displayName(accounts[0]))
        assertEquals("Account 2", ManageWalletPolicy.displayName(accounts[1]))
        assertEquals("Account 10", ManageWalletPolicy.displayName(accounts[3]))
        assertEquals(
            "Account 100",
            ManageWalletPolicy.displayName(AccountUi(99, "Account 100", "0x0")),
        )
        // A stored zero-padded own default normalises.
        assertEquals(
            "Account 1",
            ManageWalletPolicy.displayName(AccountUi(0, "Account 01", "0x0")),
        )
    }

    @Test
    fun customNamesArePreservedVerbatim() {
        assertEquals("Trading", ManageWalletPolicy.displayName(accounts[2]))
        // A custom label that looks like another account's
        // default is the user's own name, not renamed.
        assertEquals(
            "Account 5",
            ManageWalletPolicy.displayName(AccountUi(0, "Account 5", "0x0")),
        )
        assertEquals(
            "account 1",
            ManageWalletPolicy.displayName(AccountUi(0, "account 1", "0x0")),
        )
    }

    // ---- search filter ----

    @Test
    fun searchMatchesDisplayStoredAndPaddedNames() {
        assertEquals(listOf(0), ManageWalletPolicy.filterAccounts("Account 01", accounts).map { it.index })
        assertEquals(listOf(0), ManageWalletPolicy.filterAccounts("account 1", accounts).map { it.index })
        assertEquals(listOf(2), ManageWalletPolicy.filterAccounts("trad", accounts).map { it.index })
        assertEquals(listOf(1), ManageWalletPolicy.filterAccounts("ACCOUNT 02", accounts).map { it.index })
    }

    @Test
    fun searchMatchesAddressCaseInsensitively() {
        assertEquals(listOf(0), ManageWalletPolicy.filterAccounts("f278cf", accounts).map { it.index })
        assertEquals(listOf(2), ManageWalletPolicy.filterAccounts("96045", accounts).map { it.index })
        assertTrue(ManageWalletPolicy.filterAccounts("0xZZZ", accounts).isEmpty())
    }

    @Test
    fun blankSearchMatchesEverything() {
        assertEquals(accounts, ManageWalletPolicy.filterAccounts("", accounts))
        assertEquals(accounts, ManageWalletPolicy.filterAccounts("   ", accounts))
    }

    @Test
    fun watchSearchMatchesNameAddressAndEns() {
        val watch = listOf(
            WatchAccountUi("w1", "Cold storage", "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045", "vitalik.eth"),
        )
        assertEquals(1, ManageWalletPolicy.filterWatch("cold", watch).size)
        assertEquals(1, ManageWalletPolicy.filterWatch("96045", watch).size)
        assertEquals(1, ManageWalletPolicy.filterWatch("vitalik", watch).size)
        assertTrue(ManageWalletPolicy.filterWatch("trading", watch).isEmpty())
    }

    // ---- dust formatting ----

    @Test
    fun dustReadsBelowOneCentInDisplayCurrency() {
        val usd = FiatDisplay.USD_ONLY
        assertEquals("<$0.01", ManageWalletPolicy.formatBalance(BigDecimal("0.001"), usd))
        // 0.009 would round UP to $0.01 — it has not reached a
        // cent, so it still reads as dust.
        assertEquals("<$0.01", ManageWalletPolicy.formatBalance(BigDecimal("0.009"), usd))
        assertEquals("$0.01", ManageWalletPolicy.formatBalance(BigDecimal("0.01"), usd))
        assertEquals("$0.00", ManageWalletPolicy.formatBalance(BigDecimal.ZERO, usd))
        assertEquals("$1.11", ManageWalletPolicy.formatBalance(BigDecimal("1.11"), usd))
    }

    @Test
    fun dustFollowsTheDisplayCurrencyAndRate() {
        val eur = FiatDisplay(FiatCurrency.EUR, BigDecimal("0.5"))
        // $0.015 converts to €0.0075 — dust in euros.
        assertEquals("<€0.01", ManageWalletPolicy.formatBalance(BigDecimal("0.015"), eur))
        val inr = FiatDisplay(FiatCurrency.INR, BigDecimal("80"))
        // $0.001 converts to ₹0.08 — not dust in rupees.
        assertEquals("₹0.08", ManageWalletPolicy.formatBalance(BigDecimal("0.001"), inr))
    }

    // ---- total honesty ----

    private fun combined(
        included: Int,
        total: Int,
        combinedUsd: String = "1.11",
        unpriced: Int = 0,
        nonEvm: Boolean = false,
        watchExcluded: Boolean = false,
    ) = NetWorthPolicy.Combined(
        rows = emptyList(),
        combinedUsd = BigDecimal(combinedUsd),
        includedAccounts = included,
        totalAccounts = total,
        unpricedHoldings = unpriced,
        includesCurrentNonEvm = nonEvm,
        watchExcluded = watchExcluded,
    )

    @Test
    fun completeTotalIsExactAndUnprefixed() {
        val state = ManageWalletPolicy.totalState(combined(2, 2), 2)
        assertFalse(state.partial)
        assertEquals(
            "$1.11",
            ManageWalletPolicy.formatTotal(state, FiatDisplay.USD_ONLY, hideBalances = false),
        )
    }

    @Test
    fun partialTotalIsAFloorNeverAnExactWhole() {
        // One of two accounts contributed nothing.
        val missing = ManageWalletPolicy.totalState(combined(1, 2), 2)
        assertTrue(missing.partial)
        assertEquals(
            "$1.11", // spec 23 Dec no ≥
            ManageWalletPolicy.formatTotal(missing, FiatDisplay.USD_ONLY, hideBalances = false),
        )
        // Unpriced holdings excluded.
        assertTrue(ManageWalletPolicy.totalState(combined(2, 2, unpriced = 1), 2).partial)
        // BTC/SOL covers only the current account of several.
        assertTrue(ManageWalletPolicy.totalState(combined(2, 2, nonEvm = true), 2).partial)
        // …but for a lone account that fold is complete.
        assertFalse(ManageWalletPolicy.totalState(combined(1, 1, nonEvm = true), 1).partial)
    }

    @Test
    fun watchExclusionAloneDoesNotMakeTheTotalPartial() {
        // Watch money is never in the sum by design; the screen
        // names the exclusion instead of flooring the figure.
        val state = ManageWalletPolicy.totalState(combined(2, 2, watchExcluded = true), 2)
        assertFalse(state.partial)
        assertTrue(state.watchExcluded)
    }

    @Test
    fun nothingLoadedIsNoFigureNeverZero() {
        val none = ManageWalletPolicy.totalState(combined(0, 2, combinedUsd = "0"), 2)
        assertNull(none.figureUsd)
        assertEquals(
            "—",
            ManageWalletPolicy.formatTotal(none, FiatDisplay.USD_ONLY, hideBalances = false),
        )
        val loading = ManageWalletPolicy.totalState(null, 3)
        assertNull(loading.figureUsd)
        assertEquals(3, loading.totalAccounts)
    }

    @Test
    fun hiddenBalancesMaskTheTotal() {
        val state = ManageWalletPolicy.totalState(combined(1, 2), 2)
        assertEquals(
            BalancePrivacy.MASK,
            ManageWalletPolicy.formatTotal(state, FiatDisplay.USD_ONLY, hideBalances = true),
        )
    }

    @Test
    fun rowBalanceFloorsWhenUnpricedHoldingsAreExcluded() {
        assertEquals(
            "$0.71", // spec 23 Dec no ≥
            ManageWalletPolicy.formatRowBalance(BigDecimal("0.71"), FiatDisplay.USD_ONLY, partial = true),
        )
        assertEquals(
            "$0.71",
            ManageWalletPolicy.formatRowBalance(BigDecimal("0.71"), FiatDisplay.USD_ONLY, partial = false),
        )
    }

    // ---- group collapse vs search ----

    @Test
    fun searchingAlwaysShowsMatchesWhateverTheCollapseState() {
        assertTrue(ManageWalletPolicy.groupRowsVisible(expanded = true, searching = false))
        assertFalse(ManageWalletPolicy.groupRowsVisible(expanded = false, searching = false))
        assertTrue(ManageWalletPolicy.groupRowsVisible(expanded = false, searching = true))
        assertTrue(ManageWalletPolicy.groupRowsVisible(expanded = true, searching = true))
    }
}
