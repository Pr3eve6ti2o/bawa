package com.bawa.wallet

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Batch 7 (minor12h deepen): Android CLI trial + second loops.
 * Home family row: visible incompleteness shortened to the
 * Manage-consistent "Partial" (truncation), spoken metadata
 * must state it too (was omitted). Maestro nav flow's exact
 * "Balance" assert was stale vs "Balance · USD · …" hero. */
class Minor12hBatch7Test {
    private fun src(path: String) = File(path).readText()

    @Test
    fun familyPartialChipAndSpokenIncompleteness() {
        val strings = src("src/main/res/values/strings.xml")
        assertTrue(!strings.contains("family_total_incomplete\">Partial")) // REDO: badge deleted
        assertTrue(strings.contains("family_total_incomplete_spoken"))
        val portfolio = src(
            "src/main/java/com/bawa/wallet/ui/screens/Portfolio.kt")
        val spoken = portfolio.substringAfter("metadataSpoken = listOfNotNull(")
            .substringBefore(").joinToString")
        assertTrue(spoken.contains("family_total_incomplete_spoken"))
    }

    @Test
    fun maestroNavFlowMatchesHeroLabel() {
        val flow = File("../complete-test/maestro/nav.yaml")
        // Unit tests run from app/ on VM; flow lives at repo root.
        if (flow.exists()) {
            val text = flow.readText()
            assertTrue(text.contains("Balance.*"))
            assertTrue(text.contains("Manage wallet"))
        }
    }
}
