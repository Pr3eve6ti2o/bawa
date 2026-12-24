package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave6 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * finer-details fixes in sections no sibling wave owns —
 * Licences pill wrap, Xpub house rows, address-sheet QR
 * species, replacement hero step-down, batch leg columns,
 * scam-gate bullet, step-up/allowlist/simulation species.
 * Homepage anatomy untouched. Visual proof:
 * Wave6CaptureTest PNGs connect3h/shots/wave6-*.
 */
class Wave6VisualTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String =
        File(root(), rel).readText()

    @Test
    fun licencesPillWrapsNeverSqueezesTitle() {
        val s = read("ui/screens/Licences.kt")
        assertTrue(s.split("wrapLabel = true").size - 1 >= 2)
        assertTrue(s.contains("count is metadata"))
    }

    @Test
    fun xpubRowsHouseSpecies() {
        val s = read("ui/screens/XpubAddresses.kt")
        assertTrue(s.contains("HouseGroupCard("))
        assertTrue(s.contains("chevron = true"))
        assertFalse(s.contains("Arrangement.SpaceBetween"))
        assertTrue(s.contains("textAlign"))
    }

    @Test
    fun addressSheetQrTokenSpecies() {
        val s = read("ui/screens/AddressBlock.kt")
        assertTrue(s.contains("SizeTokens.QrDisplay"))
        assertFalse(s.contains("size(160.dp)"))
    }

    @Test
    fun replacementHeroStepsDownCapped() {
        val s = read("ui/screens/ReplacementReview.kt")
        assertTrue(s.split("replacementHeroStyle(newFeeText)").size - 1 == 2)
        assertTrue(s.contains("heroFigureStyle(text)"))
    }

    @Test
    fun batchLegColumnsWeighted() {
        val s = read("ui/screens/BatchSend.kt")
        assertTrue(s.contains("Modifier.weight(1.2f)"))
        assertTrue(s.contains("wrapLabel = true"))
        assertFalse(
            s.substringAfter("batch_recipient_n, index + 1")
                .substringBefore("HouseStatusPill")
                .contains("titleSmall"),
        )
    }

    @Test
    fun scamBulletScalesWithFont() {
        val s = read("ui/screens/ScamGate.kt")
        assertTrue(s.contains("fontScale.coerceIn(1f, 2f)"))
        assertFalse(s.contains(".size(6.dp)"))
    }

    @Test
    fun stepUpConfirmedBodyStrength() {
        val s = read("ui/screens/StepUpChallenge.kt")
        assertTrue(s.split("stepup_password_confirmed").size - 1 == 1)
        assertFalse(
            s.substringAfter("stepup_password_confirmed")
                .substringBefore("HouseField")
                .contains("bodySmall"),
        )
    }

    @Test
    fun simulationGasFigureGrouped() {
        val s = read("ui/screens/SimulationCard.kt")
        assertTrue(s.contains("NumberFormat.getIntegerInstance()"))
        assertFalse(s.contains("gasEstimate.toString()"))
    }
}
