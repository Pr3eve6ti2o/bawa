package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** RETEST regression: added memecoin at zero balance must stay
 * visible on home and findable in search. */
class RetestCustomTokenVisibilityTest {
    @Test fun zeroCustomTokenKeptZeroRegistryHidden() {
        assertTrue(
            CustomTokenVisibility.keepRow(BigInteger.ZERO, "0xabc", isCustom = true),
        )
        assertFalse(
            CustomTokenVisibility.keepRow(BigInteger.ZERO, "0xabc", isCustom = false),
        )
        assertTrue(
            CustomTokenVisibility.keepRow(BigInteger.ZERO, null, isCustom = false),
        )
        assertTrue(
            CustomTokenVisibility.keepRow(BigInteger.ONE, "0xabc", isCustom = false),
        )
    }

    @Test fun customTokenRecordSearchableBySymbol() {
        val pepe = GlobalSearchPolicy.LocalTokenRecord(
            key = GlobalSearchPolicy.tokenKey(
                1L, "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
            ),
            chainId = 1L,
            contract = "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            symbol = "PEPE",
            name = "Pepe",
            held = false,
            registryVerified = false,
            decimals = 18,
        )
        val hits = GlobalSearchPolicy.searchLocalTokens(listOf(pepe), "PEPE")
        assertEquals(listOf(pepe), hits)
    }
}
