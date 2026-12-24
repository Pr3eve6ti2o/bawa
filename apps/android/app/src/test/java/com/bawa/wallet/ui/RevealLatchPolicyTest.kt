package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RP1F (RP1-1): the latched reveal's auto-relock — the
 * reveal expires exactly at the pinned 60 s boundary, never
 * before it, and clock skew (negative elapsed) never counts
 * as expired. Replaces HoldToRevealPolicyTest (the hold
 * policy is retired with the latch).
 */
class RevealLatchPolicyTest {

    @Test
    fun relockDurationIsSixtySeconds() {
        assertEquals(60_000L, RevealLatchPolicy.RELOCK_MS)
    }

    @Test
    fun notExpiredBeforeTheBoundary() {
        assertFalse(RevealLatchPolicy.isExpired(0L))
        assertFalse(RevealLatchPolicy.isExpired(30_000L))
        assertFalse(RevealLatchPolicy.isExpired(RevealLatchPolicy.RELOCK_MS - 1))
    }

    @Test
    fun expiredAtAndAfterTheBoundary() {
        assertTrue(RevealLatchPolicy.isExpired(RevealLatchPolicy.RELOCK_MS))
        assertTrue(RevealLatchPolicy.isExpired(RevealLatchPolicy.RELOCK_MS * 10))
    }

    @Test
    fun negativeElapsedNeverExpires() {
        assertFalse(RevealLatchPolicy.isExpired(-1L))
        assertFalse(RevealLatchPolicy.isExpired(-60_000L))
    }
}
