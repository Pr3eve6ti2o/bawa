package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigInteger

/**
 * AUD-029: the gas-override composition. Before the fix, a
 * supplied override (the swap path's LI.FI figure) replaced
 * prepare's estimateGas outright, so an under-estimated limit
 * passed simulation and the swap ran out of gas on-chain. The
 * override is now a floor under the live estimate, bounded by
 * a sanity ceiling.
 */
class GasLimitPolicyTest {

    private val estimate = BigInteger("450000")

    @Test
    fun noOverrideUsesTheEstimate() {
        assertEquals(estimate, GasLimitPolicy.effectiveLimit(estimate, null))
    }

    @Test
    fun overrideBelowEstimateIsRaisedToTheEstimate() {
        // The AUD-029 core case: LI.FI's stale/under-estimated
        // limit must not be what gets signed.
        assertEquals(
            estimate,
            GasLimitPolicy.effectiveLimit(estimate, BigInteger("300000")),
        )
    }

    @Test
    fun overrideAboveEstimateIsKept() {
        // The supplier's headroom (route variance the point-in-
        // time estimate cannot see) is preserved.
        assertEquals(
            BigInteger("600000"),
            GasLimitPolicy.effectiveLimit(estimate, BigInteger("600000")),
        )
    }

    @Test
    fun overrideEqualToEstimateIsTheEstimate() {
        assertEquals(estimate, GasLimitPolicy.effectiveLimit(estimate, estimate))
    }

    @Test
    fun overrideAtTheCeilingIsAccepted() {
        assertEquals(
            GasLimitPolicy.MAX_OVERRIDE,
            GasLimitPolicy.effectiveLimit(estimate, GasLimitPolicy.MAX_OVERRIDE),
        )
    }

    @Test
    fun overrideAboveTheCeilingIsBlocked() {
        assertThrows(SendBlockedException::class.java) {
            GasLimitPolicy.effectiveLimit(
                estimate,
                GasLimitPolicy.MAX_OVERRIDE + BigInteger.ONE,
            )
        }
    }

    @Test
    fun nonPositiveOverrideIsBlocked() {
        assertThrows(SendBlockedException::class.java) {
            GasLimitPolicy.effectiveLimit(estimate, BigInteger.ZERO)
        }
        assertThrows(SendBlockedException::class.java) {
            GasLimitPolicy.effectiveLimit(estimate, BigInteger("-21000"))
        }
    }

    // ---- AUD-062 (UI2-3): the contract-call buffer ----
    // The pins above call effectiveLimit with two arguments —
    // the plain-transfer composition — and are untouched. The
    // buffer applies only when the caller declares a contract
    // call (non-empty calldata in SendService.prepare).

    @Test
    fun contractCallWithoutOverrideIsBuffered() {
        // 450,000 × 6/5 = 540,000.
        assertEquals(
            BigInteger("540000"),
            GasLimitPolicy.effectiveLimit(estimate, null, contractCall = true),
        )
    }

    @Test
    fun contractCallBufferIsByCallTypeNotSize() {
        // A plain-transfer-sized estimate WITH calldata still
        // buffers: the discriminator is the call type, never
        // the figure. 21,000 × 6/5 = 25,200.
        assertEquals(
            BigInteger("25200"),
            GasLimitPolicy.effectiveLimit(BigInteger("21000"), null, contractCall = true),
        )
    }

    @Test
    fun plainCallWithExplicitFlagStaysExact() {
        assertEquals(
            estimate,
            GasLimitPolicy.effectiveLimit(estimate, null, contractCall = false),
        )
    }

    @Test
    fun contractCallOverrideBelowTheBufferIsRaisedToTheBuffer() {
        // The supplier's 500,000 sits above the raw estimate
        // but below estimate + headroom: what gets signed is
        // the buffered figure — current state plus headroom
        // is the floor, not the raw estimate.
        assertEquals(
            BigInteger("540000"),
            GasLimitPolicy.effectiveLimit(estimate, BigInteger("500000"), contractCall = true),
        )
    }

    @Test
    fun contractCallOverrideAboveTheBufferIsKept() {
        assertEquals(
            BigInteger("600000"),
            GasLimitPolicy.effectiveLimit(estimate, BigInteger("600000"), contractCall = true),
        )
    }

    @Test
    fun contractCallOverrideSanityStillApplies() {
        assertThrows(SendBlockedException::class.java) {
            GasLimitPolicy.effectiveLimit(
                estimate,
                GasLimitPolicy.MAX_OVERRIDE + BigInteger.ONE,
                contractCall = true,
            )
        }
        assertThrows(SendBlockedException::class.java) {
            GasLimitPolicy.effectiveLimit(estimate, BigInteger.ZERO, contractCall = true)
        }
    }

    @Test
    fun bufferRoundsUp() {
        // 100,001 × 6/5 = 120,001.2 → 120,002: ceiling
        // division, so the headroom never rounds away.
        assertEquals(
            BigInteger("120002"),
            GasLimitPolicy.bufferedEstimate(BigInteger("100001")),
        )
    }

    @Test
    fun bufferIsCappedAtTheSanityCeiling() {
        // 90,000,000 × 6/5 = 108,000,000 → capped at the
        // ceiling every limit this policy emits respects.
        assertEquals(
            GasLimitPolicy.MAX_OVERRIDE,
            GasLimitPolicy.bufferedEstimate(BigInteger("90000000")),
        )
    }

    @Test
    fun bufferNeverReducesTheEstimate() {
        // A node estimate above the ceiling passes through
        // unbuffered and unreduced: the cap bounds the
        // buffer's inflation, not the estimate itself.
        val huge = BigInteger("200000000")
        assertEquals(huge, GasLimitPolicy.bufferedEstimate(huge))
    }

    @Test
    fun bufferLeavesZeroAlone() {
        assertEquals(BigInteger.ZERO, GasLimitPolicy.bufferedEstimate(BigInteger.ZERO))
    }
}
