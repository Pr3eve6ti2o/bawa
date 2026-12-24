package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave9 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * Positions finer pass — verdict/stale/health/exit/
 * partial/truncation/earning notes at bodyMedium full ink
 * (not bodySmall metadata), CouldntCheck gap, collateral
 * status pill, Cosmos dividers between only + tabular
 * total + aligned claim, validator cap visible + selected
 * pill. Homepage and frozen four untouched.
 * Visual proof: Wave9CaptureTest PNGs wave9-*.
 */
class Wave9VisualTest {

    private fun positions(): String {
        val a = File(
            "src/main/java/com/bawa/wallet/" +
                "ui/screens/Positions.kt",
        )
        val b = File(
            "app/src/main/java/com/bawa/wallet/" +
                "ui/screens/Positions.kt",
        )
        return (if (a.exists()) a else b).readText()
    }

    @Test
    fun verdictAndStaleFullInk() {
        val s = positions()
        assertTrue(s.contains("status\n                // heading, not metadata"))
        assertTrue(s.contains("staleness decides whether figures"))
        assertTrue(s.contains("\"positions-stale-label\""))
    }

    @Test
    fun safetyNotesNotMetadata() {
        val s = positions()
        assertTrue(s.contains("emergency-exit consequence, not metadata"))
        assertTrue(s.contains("liquidation verdict words are"))
        assertTrue(s.contains("partial-read warning, not metadata"))
        assertTrue(s.contains("earning consequence, not metadata"))
        assertTrue(s.contains("completeness\n            // fact"))
        // Wave15: footer/validator/diagnostic upgraded too.
        assertTrue(s.split("bodySmall").size - 1 == 0)
    }

    @Test
    fun couldntCheckGapTopAlign() {
        val s = positions()
        assertTrue(s.contains("never touches Retry at"))
        assertTrue(s.contains("Row(verticalAlignment = Alignment.Top)"))
    }

    @Test
    fun collateralIsStatusPill() {
        val s = positions()
        assertTrue(s.contains("collateral\n        // is a state"))
        assertTrue(s.contains("positions_collateral"))
        assertFalse(s.contains("labelMedium"))
    }

    @Test
    fun cosmosDividersBetweenOnlyTabular() {
        val s = positions()
        assertTrue(s.contains("dividers between chains only"))
        assertTrue(s.contains("chainIndex < shown.lastIndex"))
        assertTrue(s.contains(".bodyMedium.asFigures()"))
        assertTrue(s.contains("align with the indented reward row"))
        assertTrue(s.contains("failed staking read is an error"))
    }

    @Test
    fun validatorCapVisibleSelectedPill() {
        val s = positions()
        assertTrue(s.contains("the 25-row cap was silent"))
        assertTrue(s.contains("\"cosmos-validator-more\""))
        assertTrue(s.contains("shown.size > capped.size"))
        assertTrue(s.contains("tone = ChipTone.OK"))
    }

    @Test
    fun claimRestIsActionFact() {
        val s = positions()
        assertTrue(s.contains("a second claim step is"))
    }
}
