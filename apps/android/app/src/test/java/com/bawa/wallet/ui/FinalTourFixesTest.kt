package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.nftEmptyIsClean
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FINAL-TOUR-1 defect fixes (batch AB): pins for defects
 * 1 (NFT empty vs error), 2 (approval banner), 7 (account
 * naming + Total assets) and 8 (swap minimum received).
 */
class FinalTourFixesTest {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return File(if (a.exists()) a else b, rel).readText()
    }

    // ---- defect 1: fresh empty wallet is empty, not error ----

    @Test
    fun nftSomeLoadedEmptySomeFailedIsCleanEmpty() {
        val sections = listOf(
            Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1),
            Chain.BASE to WalletViewModel.NftUiState(chainId = 8453, error = "timeout"),
            Chain.LINEA to WalletViewModel.NftUiState(chainId = 59144, unavailable = true),
        )
        assertTrue(nftEmptyIsClean(sections, mergedEmpty = true, queryBlank = true))
    }

    @Test
    fun nftNothingLoadedIsNotCleanEmpty() {
        val allFailed = listOf(
            Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1, error = "timeout"),
            Chain.BASE to WalletViewModel.NftUiState(chainId = 8453, error = "timeout"),
        )
        assertFalse(nftEmptyIsClean(allFailed, mergedEmpty = true, queryBlank = true))
        val onlyUnavailable = listOf(
            Chain.LINEA to WalletViewModel.NftUiState(chainId = 59144, unavailable = true),
        )
        assertFalse(nftEmptyIsClean(onlyUnavailable, mergedEmpty = true, queryBlank = true))
        val stillLoading = listOf(
            Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1, loading = true),
        )
        assertFalse(nftEmptyIsClean(stillLoading, mergedEmpty = true, queryBlank = true))
    }

    @Test
    fun nftCleanEmptyNeedsEmptyGalleryAndBlankQuery() {
        val loaded = listOf(Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1))
        assertFalse(nftEmptyIsClean(loaded, mergedEmpty = false, queryBlank = true))
        assertFalse(nftEmptyIsClean(loaded, mergedEmpty = true, queryBlank = false))
    }

    // ---- defect 2: approval banner ----

    @Test
    fun incompleteCheckWithNoneFoundEarnsNoHomeChip() {
        assertEquals(
            emptyList<MoneyScreensPolicy.HomeChip>(),
            MoneyScreensPolicy.homeChips("Check incomplete", 0, approvalsFound = 0),
        )
    }

    @Test
    fun incompleteCheckWithFindingsKeepsActionableChip() {
        val chips = MoneyScreensPolicy.homeChips("Check incomplete", 0, approvalsFound = 2)
        assertEquals(1, chips.size)
        assertEquals("Approval check unfinished — tap to review", chips[0].label)
        // Unknown count (fixtures) keeps the chip too.
        assertEquals(1, MoneyScreensPolicy.homeChips("Check incomplete", 0).size)
        // Unlimited always shows, whatever the found count says.
        assertEquals(
            1,
            MoneyScreensPolicy.homeChips("1 unlimited detected", 0, approvalsFound = 0).size,
        )
    }

    @Test
    fun incompleteResultRetriesOnShortWindow() {
        val now = 1_000_000_000L
        val incomplete = ApprovalsCheck.Result(
            unlimitedCount = 0, liveCount = 0, chainsChecked = 12,
            checkedAtMillis = now, complete = false,
        )
        assertFalse(HomeStripPolicy.approvalsRecheckDue(incomplete, now + 30_000L))
        assertTrue(HomeStripPolicy.approvalsRecheckDue(incomplete, now + 61_000L))
        val complete = incomplete.copy(complete = true)
        assertFalse(HomeStripPolicy.approvalsRecheckDue(complete, now + 61_000L))
        assertTrue(
            HomeStripPolicy.approvalsRecheckDue(complete, now + 16 * 60_000L),
        )
    }

    // ---- defect 7: naming + Total assets ----

    @Test
    fun accountNamesMatchHomeEverywhere() {
        assertEquals(
            "Account 1",
            ManageWalletPolicy.displayName(AccountUi(0, "Account 1", "0x0")),
        )
        assertEquals(
            "Account 2",
            ManageWalletPolicy.displayName(AccountUi(1, "Account 02", "0x0")),
        )
    }

    @Test
    fun netWorthReadsBalanceRowsByLowercaseAddress() {
        // Balance rows are stored lowercase; the checksummed
        // account address must be lowercased at the query or
        // Total assets never resolves (0 of N included).
        val vm = read("ui/WalletViewModel.kt")
        assertTrue(vm.contains("balanceDao().forAccount(account.address.lowercase())"))
        assertFalse(vm.contains("balanceDao().forAccount(account.address)"))
    }

    // ---- defect 8: swap minimum received ----

    @Test
    fun swapBringsMinimumReceivedIntoViewOnQuote() {
        val swap = read("ui/screens/Swap.kt")
        assertTrue(swap.contains("minReceivedBringIntoView.bringIntoView()"))
        assertTrue(swap.contains("bringIntoViewRequester(minReceivedBringIntoView)"))
        assertTrue(swap.contains("\"swap-min-received-block\""))
    }
}
