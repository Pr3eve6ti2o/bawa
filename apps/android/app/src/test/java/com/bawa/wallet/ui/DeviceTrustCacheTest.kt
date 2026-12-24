package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * DEEP-FIX (DL-059): the device-trust probe's stable legs
 * are computed once per process and cached; the volatile
 * debugger leg stays live in DeviceTrustProbe.collect.
 * This pins the memoizer's contract.
 */
class DeviceTrustCacheTest {

    @Test
    fun stableLegsAreComputedExactlyOnce() {
        var computations = 0
        val cache = StableSignalCache { computations += 1; "signals-$computations" }
        val first = cache.get()
        val second = cache.get()
        val third = cache.get()
        assertEquals(1, computations)
        assertSame(first, second)
        assertSame(second, third)
        assertEquals("signals-1", first)
    }
}
