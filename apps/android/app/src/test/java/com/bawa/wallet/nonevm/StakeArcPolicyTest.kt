package com.bawa.wallet.nonevm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * DS-6 (mapping S27): the stake arc's segment mapping. Under
 * test: only the two in-progress states earn an arc (resting
 * states show none); the warming arc is the effective share
 * of the delegation, the cooling arc the released share —
 * both from the stake program's own activation accounting;
 * an unreadable activation picture earns NO arc (never a
 * guessed fraction); and the sweep clamps to the ring.
 */
class StakeArcPolicyTest {

    private fun activation(
        effective: Long = 0,
        activating: Long = 0,
        deactivating: Long = 0,
        inactive: Long = 0,
    ) = StakeActivation(effective, activating, deactivating, inactive)

    @Test
    fun warmingArcIsTheEffectiveShare() {
        val arc = StakeArcPolicy.arc(
            StakeState.ACTIVATING,
            activation(effective = 50, activating = 50),
            delegatedStake = 100,
        )!!
        assertEquals(StakeArcPolicy.ArcKind.WARMING, arc.kind)
        assertEquals(0.5f, arc.fraction, 0.0001f)
    }

    @Test
    fun warmingArcFillsAsTheStakeComesOnline() {
        val arc = StakeArcPolicy.arc(
            StakeState.ACTIVATING,
            activation(effective = 100),
            delegatedStake = 100,
        )!!
        assertEquals(1f, arc.fraction, 0.0001f)
    }

    @Test
    fun coolingArcIsTheReleasedShare() {
        val arc = StakeArcPolicy.arc(
            StakeState.DEACTIVATING,
            activation(effective = 40, deactivating = 40, inactive = 60),
            delegatedStake = 100,
        )!!
        assertEquals(StakeArcPolicy.ArcKind.COOLING, arc.kind)
        assertEquals(0.6f, arc.fraction, 0.0001f)
    }

    @Test
    fun restingStatesEarnNoArc() {
        assertNull(StakeArcPolicy.arc(StakeState.ACTIVE, activation(effective = 100), 100))
        assertNull(StakeArcPolicy.arc(StakeState.INACTIVE, activation(inactive = 100), 100))
    }

    @Test
    fun anUnreadablePictureEarnsNoArc() {
        assertNull(StakeArcPolicy.arc(StakeState.ACTIVATING, null, 100))
        assertNull(StakeArcPolicy.arc(StakeState.DEACTIVATING, null, 100))
        assertNull(StakeArcPolicy.arc(StakeState.ACTIVATING, activation(), 0))
    }

    @Test
    fun theSweepClampsToTheRing() {
        val arc = StakeArcPolicy.arc(
            StakeState.ACTIVATING,
            activation(effective = 150),
            delegatedStake = 100,
        )!!
        assertEquals(1f, arc.fraction, 0.0001f)
    }
}
