package com.bawa.wallet.core

import org.junit.Assert.*
import org.junit.Test

// Threshold pins only. The assess() evaluator was deleted in the
// bug-hunt fix phase (L-15, 2026-11-29): it had no production caller.
// The thresholds themselves are pinned here and in
// DerivationPolicyTest.confirmationPolicyMatchesM38.
class ConfirmationPolicyTest {
    @Test
    fun thresholdsMatchDerivationPolicy() {
        assertEquals(6, ConfirmationPolicy.BTC_CONFIRMATIONS_REQUIRED)
        assertEquals(12, ConfirmationPolicy.ETH_CONFIRMATIONS_MINIMUM)
        assertTrue(ConfirmationPolicy.ETH_REQUIRES_FINALISED)
    }
}
