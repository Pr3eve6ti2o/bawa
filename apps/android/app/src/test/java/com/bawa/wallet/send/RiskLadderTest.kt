package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * G13: the risk ladder's classification of shipped signals
 * (GPT-03 §3). The pinned rule: a presentation with any proceed
 * path is at most WARNING — so every ack-gated B17 signal maps
 * to WARNING, a check that merely could not be reached maps to
 * NOTE, and nothing in the shipped signal set maps to
 * HARD_STOP (that rung is reserved for no-proceed-path blocks).
 */
class RiskLadderTest {

    @Test
    fun cleanScreenIsNone() {
        assertEquals(
            RiskLevel.NONE,
            RiskLadder.forScreen(ScreenResult(ScreenLevel.SAFE, emptyList(), null)),
        )
    }

    @Test
    fun cautionAndDangerScreensAreWarnings() {
        assertEquals(
            RiskLevel.WARNING,
            RiskLadder.forScreen(ScreenResult(ScreenLevel.CAUTION, listOf("flag"), null)),
        )
        assertEquals(
            RiskLevel.WARNING,
            RiskLadder.forScreen(ScreenResult(ScreenLevel.DANGER, listOf("flag"), null)),
        )
    }

    @Test
    fun permanentlyFailedScreenIsWarningNeverHardStop() {
        assertEquals(
            RiskLevel.WARNING,
            RiskLadder.forScreen(
                ScreenResult(ScreenLevel.UNAVAILABLE, emptyList(), FailureKind.PERMANENT),
            ),
        )
    }

    @Test
    fun transientlyFailedScreenIsANote() {
        assertEquals(
            RiskLevel.NOTE,
            RiskLadder.forScreen(
                ScreenResult(ScreenLevel.UNAVAILABLE, emptyList(), FailureKind.TRANSIENT),
            ),
        )
    }

    @Test
    fun tokenContractProbeIsWarning() {
        assertEquals(
            RiskLevel.WARNING,
            RiskLadder.forProbe(RecipientProbeResult.TokenContract("Tether", "USDT")),
        )
        assertEquals(
            RiskLevel.NONE,
            RiskLadder.forProbe(RecipientProbeResult.NotTokenContract),
        )
    }

    @Test
    fun feeShareWarnsOnlyWhenTheRuleFires() {
        assertEquals(RiskLevel.WARNING, RiskLadder.forFeeShare(true))
        assertEquals(RiskLevel.NONE, RiskLadder.forFeeShare(false))
    }
}
