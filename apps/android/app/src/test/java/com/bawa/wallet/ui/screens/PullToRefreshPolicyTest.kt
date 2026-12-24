package com.bawa.wallet.ui.screens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.ui.WalletViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V4: the pull-to-refresh policy's pure decisions. The
 * indicator shows exactly while a refresh is in flight —
 * never over settled data, never for a chain that failed or
 * has no source — and the hero spinner stands down only
 * while a pull-triggered refresh owns the signal.
 */
class PullToRefreshPolicyTest {

    private val loaded = ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADED)
    private val loading = ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADING)
    private val unavailable = ChainFeedSection(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE)
    private val failed = ChainFeedSection(Chain.MANTLE, ChainLoadStatus.FAILED)

    @Test
    fun activityRefreshesWhileAnyChainLoads() {
        assertTrue(PullToRefreshPolicy.activityIsRefreshing(listOf(loaded, loading)))
        assertTrue(PullToRefreshPolicy.activityIsRefreshing(listOf(loading)))
        // Settled, failed and unavailable chains alone are not
        // a refresh in flight — the indicator must not show.
        assertFalse(PullToRefreshPolicy.activityIsRefreshing(listOf(loaded)))
        assertFalse(PullToRefreshPolicy.activityIsRefreshing(listOf(loaded, unavailable, failed)))
        // Nothing published yet (before the first loadActivity)
        // is the skeleton's state, not a refresh.
        assertFalse(PullToRefreshPolicy.activityIsRefreshing(emptyList()))
    }

    @Test
    fun nftRefreshesWhileAnyGalleryLoads() {
        val loadedState = WalletViewModel.NftUiState(chainId = 1L, loading = false)
        val loadingState = WalletViewModel.NftUiState(chainId = 8453L, loading = true)
        val failedState = WalletViewModel.NftUiState(
            chainId = 10L, loading = false, error = "boom",
        )
        assertTrue(PullToRefreshPolicy.nftIsRefreshing(listOf(loadedState, loadingState)))
        assertFalse(PullToRefreshPolicy.nftIsRefreshing(listOf(loadedState)))
        assertFalse(PullToRefreshPolicy.nftIsRefreshing(listOf(loadedState, failedState)))
        assertFalse(PullToRefreshPolicy.nftIsRefreshing(emptyList()))
    }

    @Test
    fun heroSpinnerStandsDownOnlyDuringAPullRefresh() {
        // Button/entry/background refresh: the hero spinner
        // shows (the PTR indicator is not involved).
        assertTrue(PullToRefreshPolicy.heroSpinnerVisible(refreshing = true, pullRefreshing = false))
        // Pull-triggered refresh: the PTR indicator owns the
        // signal — the hero spinner must not spin alongside it.
        assertFalse(PullToRefreshPolicy.heroSpinnerVisible(refreshing = true, pullRefreshing = true))
        // No refresh running: nothing shows either way.
        assertFalse(PullToRefreshPolicy.heroSpinnerVisible(refreshing = false, pullRefreshing = false))
        assertFalse(PullToRefreshPolicy.heroSpinnerVisible(refreshing = false, pullRefreshing = true))
    }
}
