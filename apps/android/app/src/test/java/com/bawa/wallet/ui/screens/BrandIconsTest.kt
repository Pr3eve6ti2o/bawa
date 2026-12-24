package com.bawa.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * S6: the sentinel mapping is the whole contract between the
 * non-EVM rows and the bundled brand marks. -1/-2 are the values
 * Portfolio passes for BTC/SOL; every real chainId (and any other
 * value) must fall through to the CDN/avatar behaviour untouched.
 */
class BrandIconsTest {

    @Test
    fun sentinelChainIdsMapToBrandMarks() {
        assertEquals(BrandMark.BTC, BrandIcons.markFor(-1L))
        assertEquals(BrandMark.SOL, BrandIcons.markFor(-2L))
    }

    @Test
    fun evmChainIdsHaveNoBrandMark() {
        assertNull(BrandIcons.markFor(1L))
        assertNull(BrandIcons.markFor(8453L))
        assertNull(BrandIcons.markFor(137L))
        assertNull(BrandIcons.markFor(56L))
    }

    @Test
    fun otherValuesHaveNoBrandMark() {
        assertNull(BrandIcons.markFor(0L))
        assertNull(BrandIcons.markFor(-3L))
        assertNull(BrandIcons.markFor(31337L))
    }
}
