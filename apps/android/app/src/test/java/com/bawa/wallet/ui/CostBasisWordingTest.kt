package com.bawa.wallet.ui

import com.bawa.wallet.accounting.CoverageState
import com.bawa.wallet.accounting.PoolReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G30: the §6 wording selection — the design's strings verbatim,
 * and the known-fraction floored (never rounded up).
 */
class CostBasisWordingTest {

    private fun report(
        state: CoverageState,
        known: Long = 0,
        balance: Long = 0,
        gain: String? = null,
    ) = PoolReport(
        account = "0xabc", assetKey = "8453:native",
        balanceRaw = BigInteger.valueOf(balance),
        knownQtyRaw = BigInteger.valueOf(known),
        unknownQtyRaw = BigInteger.valueOf(balance - known),
        unexplainedRaw = BigInteger.ZERO,
        unrealisedGainUsd = gain?.let { BigDecimal(it) },
        currentPriceUsd = BigDecimal("2"),
        unrealisedCoverage = state,
        realisedCoverage = state,
        realisedGainUsd = null,
        unrecordedDisposals = 0,
        historyReadBackToMillis = null,
    )

    @Test
    fun fullWordingVerbatim() {
        val block = CostBasisWording.blockFor(report(CoverageState.FULL, known = 10, balance = 10, gain = "5"))
        assertTrue(block.showFigure)
        assertEquals("Cost basis", block.label) // REDO
        assertEquals(
            "From every recorded transaction for this asset on this device.",
            block.detail,
        )
        assertNull(block.sentence)
    }

    @Test
    fun fullEstimatedWordingVerbatim() {
        val block = CostBasisWording.blockFor(
            report(CoverageState.FULL_ESTIMATED, known = 10, balance = 10, gain = "5")
        )
        assertTrue(block.showFigure)
        assertEquals("Cost basis", block.label)
        assertEquals(
            "Some purchase prices are daily price estimates — this wallet didn't record those transactions itself.",
            block.detail,
        )
    }

    @Test
    fun partialWordingNamesTheFlooredKnownPercent() {
        // 1 of 3 known = 33.33% -> floored to 33, never 34 (§6).
        val block = CostBasisWording.blockFor(report(CoverageState.PARTIAL, known = 1, balance = 3, gain = "5"))
        assertTrue(block.showFigure)
        assertEquals("Cost basis", block.label) // detail keeps 33%
        assertEquals(
            "Gain is shown only for the 33% of this holding whose purchase price is known. " +
                "The rest arrived without a recorded price — deposits from elsewhere, or history from before this wallet could see it.",
            block.detail,
        )
        assertEquals(33, CostBasisWording.knownPercent(report(CoverageState.PARTIAL, known = 1, balance = 3)))
    }

    @Test
    fun noneRendersASentenceNeverAFigure() {
        val block = CostBasisWording.blockFor(report(CoverageState.NONE, known = 0, balance = 10))
        assertFalse(block.showFigure)
        assertNull(block.label)
        assertEquals(
            "Cost basis isn't known for this asset yet — it builds from transactions this wallet records, and from history it can read.",
            block.sentence,
        )
    }

    @Test
    fun noSourceRendersItsOwnSentence() {
        val block = CostBasisWording.blockFor(report(CoverageState.NO_SOURCE, known = 0, balance = 10))
        assertFalse(block.showFigure)
        assertEquals(
            "This network's history can't be read by this wallet, so cost basis isn't tracked for it.",
            block.sentence,
        )
    }

    @Test
    fun knownPercentNeverExceedsOneHundred() {
        // AUD-088: known quantity above the balance (lots
        // recorded against a balance that later dropped)
        // rendered "137% of this holding" — the fraction is
        // clamped to the range it claims to measure.
        assertEquals(100, CostBasisWording.knownPercent(report(CoverageState.PARTIAL, known = 137, balance = 100)))
        assertEquals(40, CostBasisWording.knownPercent(report(CoverageState.PARTIAL, known = 40, balance = 100)))
    }
}
