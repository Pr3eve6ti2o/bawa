package com.bawa.wallet.ui.screens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.AssetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.math.BigInteger

/**
 * S7: the token-page Swap shortcut stands or falls on one rule —
 * the page's asset becomes the swap form's From asset. The rule is
 * factored out of SwapScreen (swapInitialFromAsset) so it is pinned
 * here without a device: preselection wins, otherwise the plain
 * tab default (first held asset), otherwise nothing.
 */
class SwapPreselectionTest {

    private fun asset(chain: Chain, symbol: String, contract: String? = null) = AssetRow(
        chain = chain,
        token = null,
        symbol = symbol,
        name = symbol,
        contract = contract,
        rawBalance = BigInteger("1000000000000000000"),
        decimals = 18,
        usdPrice = null,
        usdValue = null,
    )

    @Test
    fun preselectedAssetWinsOverPortfolioDefault() {
        val first = asset(Chain.ETHEREUM, "ETH")
        val page = asset(Chain.BASE, "USDC", "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913")
        assertSame(page, swapInitialFromAsset(page, listOf(first, page)))
    }

    @Test
    fun preselectedAssetUsedEvenBeforeAssetsLoad() {
        // The token page can hand over its asset while the swap
        // screen's own assets flow is still empty; the preselection
        // must not fall back to "no source selected".
        val page = asset(Chain.BASE, "ETH")
        assertSame(page, swapInitialFromAsset(page, emptyList()))
    }

    @Test
    fun noPreselectionFallsBackToFirstHeldAsset() {
        val first = asset(Chain.ETHEREUM, "ETH")
        val second = asset(Chain.BASE, "ETH")
        assertSame(first, swapInitialFromAsset(null, listOf(first, second)))
    }

    @Test
    fun noPreselectionAndNoAssetsIsNull() {
        assertNull(swapInitialFromAsset(null, emptyList()))
    }

    @Test
    fun preselectedNativeAssetKeepsNullContract() {
        // The native-asset representation the quote path relies on:
        // contract stays null (SwapScreen substitutes the zero
        // address at fetch time, exactly as for a manually picked
        // native From).
        val page = asset(Chain.BASE, "ETH")
        assertEquals(null, swapInitialFromAsset(page, emptyList())?.contract)
    }
}
