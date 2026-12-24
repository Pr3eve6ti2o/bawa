package com.bawa.wallet.history

import com.bawa.wallet.send.FeeTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR-6 (pipeline plan 4.3 + 4.7): the STUCK decision — age ×
 * tier, nothing else. Thresholds are the tiers' own shipped
 * promises (FAST 30m / NORMAL 1h / SLOW 4h; an unrecorded
 * tier judges as NORMAL), the boundary is inclusive, an
 * unrecorded instant is never stuck, and the cause line
 * exists exactly when the state does.
 */
class PendingStuckPolicyTest {

    private val now = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute

    @Test
    fun thresholdsFollowTheTiersOwnPromises() {
        assertEquals(30 * minute, PendingStuckPolicy.thresholdMillis(FeeTier.FAST))
        assertEquals(hour, PendingStuckPolicy.thresholdMillis(FeeTier.NORMAL))
        assertEquals(4 * hour, PendingStuckPolicy.thresholdMillis(FeeTier.SLOW))
        // The shipped wiring's case: no tier record — NORMAL.
        assertEquals(hour, PendingStuckPolicy.thresholdMillis(null))
    }

    @Test
    fun stuckAtAndBeyondTheThresholdOnly() {
        // FAST: 29 minutes is a wait, 30 is stuck.
        assertFalse(PendingStuckPolicy.isStuck(now - 29 * minute, now, FeeTier.FAST))
        assertTrue(PendingStuckPolicy.isStuck(now - 30 * minute, now, FeeTier.FAST))
        // NORMAL / unrecorded tier: the hour boundary.
        assertFalse(PendingStuckPolicy.isStuck(now - 59 * minute, now, null))
        assertTrue(PendingStuckPolicy.isStuck(now - hour, now, null))
        assertTrue(PendingStuckPolicy.isStuck(now - 2 * hour, now, FeeTier.NORMAL))
        // SLOW bought patience: two hours is still the deal,
        // four is stuck.
        assertFalse(PendingStuckPolicy.isStuck(now - 2 * hour, now, FeeTier.SLOW))
        assertTrue(PendingStuckPolicy.isStuck(now - 4 * hour, now, FeeTier.SLOW))
        // A clock-skewed future instant is age zero, not stuck.
        assertFalse(PendingStuckPolicy.isStuck(now + hour, now, FeeTier.FAST))
    }

    @Test
    fun unrecordedInstantIsNeverStuckAndCauseLinePairsWithTheState() {
        assertFalse(PendingStuckPolicy.isStuck(null, now, FeeTier.FAST))
        assertNull(PendingStuckPolicy.causeLine(null, now, FeeTier.FAST))
        assertNull(PendingStuckPolicy.causeLine(now - 10 * minute, now, FeeTier.FAST))
        val line = PendingStuckPolicy.causeLine(now - 2 * hour, now, null)
        assertEquals(PendingStuckPolicy.CAUSE_LINE, line)
        // The plan's wording rule: a likelihood, never a claim.
        assertTrue(line!!.startsWith("Likely"))
    }
}
