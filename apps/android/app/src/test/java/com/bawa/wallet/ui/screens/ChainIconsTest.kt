package com.bawa.wallet.ui.screens

import com.bawa.wallet.chains.Chain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V13: the bundled chain-logo mapping is the whole contract
 * between a native asset row and its official mark. Every
 * built-in chain must map (the B25 six were the coverage hole),
 * each to its own logo; everything else — custom networks,
 * unknown ids, the BTC/SOL sentinels — must fall through to
 * the pre-V13 behaviour untouched.
 */
class ChainIconsTest {

    @Test
    fun originalSixChainsMapToTheirLogos() {
        assertEquals(ChainLogo.ETHEREUM, ChainIcons.logoFor(1L))
        assertEquals(ChainLogo.BASE, ChainIcons.logoFor(8453L))
        assertEquals(ChainLogo.ARBITRUM, ChainIcons.logoFor(42161L))
        assertEquals(ChainLogo.OPTIMISM, ChainIcons.logoFor(10L))
        assertEquals(ChainLogo.POLYGON, ChainIcons.logoFor(137L))
        assertEquals(ChainLogo.BNB, ChainIcons.logoFor(56L))
    }

    @Test
    fun b25ChainsMapToTheirLogos() {
        assertEquals(ChainLogo.AVALANCHE, ChainIcons.logoFor(43114L))
        assertEquals(ChainLogo.LINEA, ChainIcons.logoFor(59144L))
        assertEquals(ChainLogo.ZKSYNC, ChainIcons.logoFor(324L))
        assertEquals(ChainLogo.SCROLL, ChainIcons.logoFor(534352L))
        assertEquals(ChainLogo.MANTLE, ChainIcons.logoFor(5000L))
        assertEquals(ChainLogo.GNOSIS, ChainIcons.logoFor(100L))
    }

    @Test
    fun originalTwelveChainsKeepDistinctBundledLogos() {
        val originalTwelve = listOf(1L, 8453L, 42161L, 10L, 137L, 56L, 43114L, 59144L, 324L, 534352L, 5000L, 100L)
        val logos = originalTwelve.map { chainId ->
            val logo = ChainIcons.logoFor(chainId)
            assertNotNull("no bundled logo for chain $chainId", logo)
            logo
        }
        // No two chains share a logo: a copy-paste slip in the
        // mapping would otherwise pass the coverage check.
        assertEquals(12, logos.toSet().size)
        // Makeover V: all 29 built-ins bundled (see a2 test).
        assertEquals(31, ChainLogo.entries.size)
    }

    @Test
    fun a2ChainsNowBundled() {
        // UPSTREAM-DATA Batch 2 (A2): the nineteen new
        // built-ins ship with NO bundled logo yet — the
        // initials avatar is the honest fallback (the
        // custom-network precedent, not a missing asset
        // silently papered over). A logo batch flips
        // these to bundled marks one chain at a time.
        val a2 = listOf(
            1329L, 42220L, 480L, 146L, 80094L, 130L, 143L,
            57073L, 2741L, 196L, 9745L, 169L, 204L, 250L,
            5042L, 4663L, 988L, 4217L, 999L,
        )
        assertEquals(29, Chain.BUILT_INS.size)
        for (chainId in a2) {
            assertNotNull("A2 chain $chainId bundled in Makeover V", ChainIcons.logoFor(chainId))
        }
    }

    @Test
    fun nonEvmSentinelsHaveNoChainLogo() {
        // BTC/SOL belong to BrandIcons; ChainIcons must not
        // claim them (TokenIcon checks brands first regardless).
        assertNull(ChainIcons.logoFor(-1L))
        assertNull(ChainIcons.logoFor(-2L))
    }

    @Test
    fun customAndUnknownChainsHaveNoChainLogo() {
        assertNull(ChainIcons.logoFor(31337L)) // Anvil / typical custom network
        assertNull(ChainIcons.logoFor(999999L))
        assertNull(ChainIcons.logoFor(0L))
        assertNull(ChainIcons.logoFor(-3L))
    }
}
