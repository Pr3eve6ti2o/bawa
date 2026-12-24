package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * RECHECK2 unified multichain coins: grouping math, sort
 * order (highest holding at top), lookalike exclusion.
 */
class UnifiedTokenPolicyTest {

    private fun native(chain: Chain, symbol: String, amount: String, usd: String?) =
        AssetRow(
            chain = chain,
            token = null,
            symbol = symbol,
            name = chain.name,
            contract = null,
            rawBalance = BigDecimal(amount).movePointRight(18).toBigInteger(),
            decimals = 18,
            usdPrice = BigDecimal("100"),
            usdValue = usd?.let { BigDecimal(it) },
        )

    @Test
    fun ethAcrossChainsGroupsCombinedAndSorted() {
        val rows = listOf(
            native(Chain.ETHEREUM, "ETH", "0.5", "50"),
            native(Chain.BASE, "ETH", "2", "200"),
            native(Chain.ARBITRUM, "ETH", "0", "0"),
        )
        val groups = UnifiedTokenPolicy.groups(rows, emptyList())
        val eth = groups["ETH"]!!
        assertTrue(eth.chainCount >= 13)
        assertEquals(0, BigDecimal("2.5").compareTo(eth.totalAmount))
        assertEquals(0, BigDecimal("250").compareTo(eth.totalUsd))
        // Highest holding at top; every family chain listed.
        assertEquals(
            listOf(Chain.BASE.chainId, Chain.ETHEREUM.chainId, Chain.ARBITRUM.chainId),
            eth.sortedMembers.filter { it.present }.map { it.chainId },
        )
        assertTrue(UnifiedTokenPolicy.isFolded(rows[0], groups))
    }

    @Test
    fun singleChainTokenIsStillFamilyRow() {
        // Batch 2: one held chain is still the unified row —
        // no flicker between single and family as legs land.
        val rows = listOf(native(Chain.ETHEREUM, "ETH", "1", "100"))
        val groups = UnifiedTokenPolicy.groups(rows, emptyList())
        assertTrue(groups.containsKey("ETH"))
        assertTrue(UnifiedTokenPolicy.isFolded(rows[0], groups))
    }

    @Test
    fun wrappedFoldsAndLookalikeExcluded() {
        assertEquals("ETH", UnifiedTokenPolicy.canonicalSymbol("WETH"))
        assertEquals("SOL", UnifiedTokenPolicy.canonicalSymbol("wsol"))
        // MATIC legacy never folds by symbol text (batch 2).
        assertEquals("MATIC", UnifiedTokenPolicy.canonicalSymbol("MATIC"))
        assertEquals("POL", UnifiedTokenPolicy.canonicalSymbol("WPOL"))
        // Custom lookalike AAVE (not registry) never groups.
        val fake = AssetRow(
            chain = Chain.ETHEREUM,
            token = null,
            symbol = "AAVE",
            name = "Aave",
            contract = "0x0000000000000000000000000000000000000001",
            rawBalance = BigInteger.TEN,
            decimals = 18,
            usdPrice = null,
            usdValue = null,
        )
        assertFalse(UnifiedTokenPolicy.evmGroupable(fake))
        assertTrue(UnifiedTokenPolicy.groups(listOf(fake), emptyList()).isEmpty())
    }

    @Test
    fun inAppBrowserPolicyHttpsOnly() {
        assertTrue(
            com.bawa.wallet.ui.screens.InAppBrowserPolicy
                .allowed("https://app.uniswap.org/swap"),
        )
        assertFalse(
            com.bawa.wallet.ui.screens.InAppBrowserPolicy
                .allowed("http://app.uniswap.org"),
        )
        assertFalse(
            com.bawa.wallet.ui.screens.InAppBrowserPolicy
                .allowed("wc:abc@2"),
        )
        assertEquals(
            "app.uniswap.org",
            com.bawa.wallet.ui.screens.InAppBrowserPolicy
                .hostOf("https://app.uniswap.org/swap?x=1"),
        )
    }
}
