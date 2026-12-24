package com.bawa.wallet.ui

import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.approvals.ApprovalKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * ClickTour Phase C3 (20 Dec 2026): Network search/detail,
 * Approvals selector/search, Accounts watch-arrow +
 * Remove wallet hide/restore, Positions collapse, and the
 * register sweep (import clear, Deposit default, explorer
 * in-app, appearance helper).
 */
class ClickTourC3Test {

    private fun read(rel: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/bawa/wallet/$rel"),
            File("src/main/java/com/bawa/wallet/$rel"),
        )
        return candidates.first { it.isFile }.readText()
    }

    @Test
    fun removeWalletVisibleSetPolicy() {
        // Absent set = all; corrupt/empty = all (never zero).
        assertEquals(listOf(0, 1, 2), ManageWalletPolicy.visibleIndices(null, 3))
        assertEquals(listOf(0, 1), ManageWalletPolicy.visibleIndices(emptySet(), 2))
        assertEquals(
            listOf(0, 1),
            ManageWalletPolicy.visibleIndices(setOf("x", "9", "-1"), 2),
        )
        assertEquals(
            listOf(0, 2),
            ManageWalletPolicy.visibleIndices(setOf("2", "0", "2"), 3),
        )
        assertEquals(listOf(1), ManageWalletPolicy.hiddenIndices(listOf(0, 2), 3))
        // Last visible refuses; non-visible refuses.
        assertFalse(ManageWalletPolicy.canRemove(listOf(0), 0))
        assertTrue(ManageWalletPolicy.canRemove(listOf(0, 2), 2))
        assertFalse(ManageWalletPolicy.canRemove(listOf(0, 2), 1))
        // Selected removal falls to first remaining; watch
        // selection and non-selected removal keep selection.
        assertEquals(
            2,
            ManageWalletPolicy.selectionAfterRemove(listOf(2), 0, 0, false),
        )
        assertEquals(
            0,
            ManageWalletPolicy.selectionAfterRemove(listOf(0), 2, 0, false),
        )
        assertEquals(
            0,
            ManageWalletPolicy.selectionAfterRemove(listOf(2), 0, 0, true),
        )
        // Add restores lowest hidden first.
        assertEquals(1, ManageWalletPolicy.restoreCandidate(listOf(0, 2), 3))
        assertNull(ManageWalletPolicy.restoreCandidate(listOf(0, 1), 2))
    }

    @Test
    fun removeWalletWiringAndIndexHazards() {
        val vm = read("ui/WalletViewModel.kt")
        assertTrue(vm.contains("account_visible_indices"))
        assertTrue(vm.contains("fun removeAccount(index: Int): Boolean"))
        assertTrue(vm.contains("restoreCandidate(visible, count)"))
        // Index-as-position hazards closed.
        assertFalse(vm.contains("list[index].address"))
        assertFalse(vm.contains("getOrNull(_accountIndex.value)"))
        val settings = read("ui/screens/Settings.kt")
        assertFalse(settings.contains("hubAccounts.getOrNull(hubAccountIndex)"))
        val receive = read("ui/screens/Receive.kt")
        assertFalse(receive.contains("accounts.getOrNull(accountIndex)"))
        val portfolio = read("ui/screens/Portfolio.kt")
        assertFalse(portfolio.contains("accounts.getOrNull(accountIndex)"))
        val accounts = read("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("\"account-remove-\${account.index}\""))
        assertTrue(accounts.contains("accounts_remove_backup_warning"))
        assertTrue(accounts.contains("accounts_remove_last"))
        // Watch arrow toggles both ways.
        assertTrue(accounts.contains("watchSectionOpen = false"))
        assertTrue(accounts.contains("watchSectionOpen = true"))
        assertFalse(accounts.contains("watchAccounts.isEmpty() &&\n                  !watchFormOpen"))
    }

    @Test
    fun networkSearchRecentAndDetail() {
        assertTrue(NetworkListPolicy.matches("base", "Base", "ETH", 8453))
        assertTrue(NetworkListPolicy.matches("8453", "Base", "ETH", 8453))
        assertTrue(NetworkListPolicy.matches("eth", "Base", "ETH", 8453))
        assertFalse(NetworkListPolicy.matches("sol", "Base", "ETH", 8453))
        assertTrue(NetworkListPolicy.matches("", "Base", "ETH", 8453))
        assertEquals(listOf(3L, 1L, 2L), NetworkListPolicy.recentAfter(listOf(1, 2, 3), 3))
        assertEquals(listOf(1L, 2L), NetworkListPolicy.parseRecent("1,2,x,1"))
        assertEquals(emptyList<Long>(), NetworkListPolicy.parseRecent(null))
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("\"networks-search\""))
        assertTrue(settings.contains("\"net-builtin-\${chain.chainId}\""))
        assertTrue(settings.contains("\"network-detail-sheet\""))
        // No invented single-active-chain.
        assertFalse(settings.contains("activeChain"))
    }

    private fun entry(
        symbol: String,
        unlimited: Boolean = false,
        kind: ApprovalKind = ApprovalKind.TOKEN_ALLOWANCE,
        spenderLabel: String? = null,
    ) = ApprovalEntry(
        chainId = 1, tokenContract = "0x0000000000000000000000000000000000000001",
        tokenName = symbol, tokenSymbol = symbol, tokenDecimals = 18,
        spender = "0x0000000000000000000000000000000000000002",
        spenderLabel = spenderLabel, allowance = BigInteger.ONE,
        unlimited = unlimited, kind = kind,
    )

    @Test
    fun approvalsRiskFirstSearchAndSelector() {
        val finite = entry("DAI")
        val unlimited = entry("USDC", unlimited = true)
        val collectibles = entry("BAYC", kind = ApprovalKind.ALL_COLLECTIBLES)
        assertEquals(
            listOf(unlimited, collectibles, finite),
            ApprovalsPolicy.displayOrder(listOf(finite, unlimited, collectibles)),
        )
        assertEquals(
            listOf(unlimited),
            ApprovalsPolicy.filterEntries(listOf(finite, unlimited), "usd"),
        )
        assertEquals(
            listOf(finite.copy(spenderLabel = "Uniswap")),
            ApprovalsPolicy.filterEntries(
                listOf(finite.copy(spenderLabel = "Uniswap"), unlimited),
                "uniswap",
            ),
        )
        assertTrue(ApprovalsPolicy.chainMatches("8453", "Base", "ETH", 8453))
        val approvals = read("ui/screens/Approvals.kt")
        assertTrue(approvals.contains("\"approvals-chain-selector\""))
        assertTrue(approvals.contains("\"approvals-chain-search\""))
        assertTrue(approvals.contains("\"approvals-search\""))
        // Revoke ask is secondary; confirm stays primary.
        assertTrue(approvals.contains("HouseSecondaryButton("))
        assertTrue(approvals.contains("label = stringResource(R.string.approvals_revoke)"))
        assertTrue(approvals.contains("approvals_confirm_revoke"))
    }

    @Test
    fun positionsCollapseAndHeroFigures() {
        val positions = read("ui/screens/Positions.kt")
        assertTrue(positions.contains("\"positions-empty-protocols\""))
        assertTrue(positions.contains("positions_no_positions_protocols"))
        assertTrue(positions.contains("\"positions-hero-figures\""))
        assertTrue(positions.contains("snapshot.aave !is ProtocolOutcome.Empty"))
        // Empty state carries no art gap.
        val emptyBlock = positions.substringAfter("if (snapshot.allEmpty) {")
            .substringBefore("IncludedChipRow")
        assertFalse(emptyBlock.contains("EmptyStateArt"))
    }

    @Test
    fun registerSweep() {
        // W1-04 import/create material cleared on abandon.
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("fun abandonToWelcome()"))
        assertTrue(onboarding.contains("imported = \"\""))
        // W1-02/03 pinned footers.
        assertTrue(onboarding.contains("pinnedFooter = true"))
        // PB-06 Deposit default: minor-chain dust held does
        // not outrank Ethereum; held Base does.
        val manta = ReceiveAsset.Evm(169L, null, "ETH", "Ether", "Manta Pacific", held = true)
        val eth = ReceiveAsset.Evm(1L, null, "ETH", "Ether", "Ethereum")
        val base = ReceiveAsset.Evm(8453L, null, "ETH", "Ether", "Base", held = true)
        assertEquals(eth.key, ReceiveAssets.defaultKey(listOf(manta, eth)))
        assertEquals(base.key, ReceiveAssets.defaultKey(listOf(manta, eth, base)))
        // NEW-A explorer in-app: no ACTION_VIEW left in the
        // five explorer surfaces.
        for (screen in listOf(
            "Activity", "ResultScreen", "ReplacementReview",
            "Collectibles", "Portfolio",
        )) {
            val src = read("ui/screens/$screen.kt")
            assertFalse(screen, src.contains("ACTION_VIEW"))
            assertTrue(screen, src.contains("rememberExplorerOpener()"))
        }
        val root = read("ui/AppRoot.kt")
        assertTrue(root.contains("Destination.Explorer"))
        assertTrue(root.contains("enableProvider = false"))
        // PB-05 appearance helper follows the mode.
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("settings_appearance_night"))
        assertFalse(
            settings.contains(
                "settings_system_follows_your_phone_s_light_dark_setting_light_and_dar),\n            style",
            ),
        )
    }
}
