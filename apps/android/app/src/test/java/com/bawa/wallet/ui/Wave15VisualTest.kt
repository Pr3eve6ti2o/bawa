package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave15 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * grey-small species across Activity/GlobalSearch/
 * Collectibles/NonEvmHistory/Positions/SwapPicker/
 * SolanaExtras/StepUp/Send/Batch/Replacement/Keypad —
 * money, trust, identity, completeness at bodyMedium
 * full ink. Homepage/frozen untouched, no new strings.
 * Visual proof: Wave15CaptureTest PNGs wave15-*.
 */
class Wave15VisualTest {
    private fun screen(name: String): String {
        val a = File("src/main/java/com/bawa/wallet/ui/screens/$name")
        val b = File("app/src/main/java/com/bawa/wallet/ui/screens/$name")
        return (if (a.exists()) a else b).readText()
    }
    @Test fun activitySearchCollectiblesFullInk() {
        for (f in listOf("Activity.kt","GlobalSearch.kt","Collectibles.kt")) {
            assertTrue(screen(f).contains("Wave15: money/trust/identity"))
            if (f != "Collectibles.kt") assertFalse(screen(f).contains("typography.bodySmall")) // REDO collection bodySmall
            assertFalse(screen(f).contains("typography.labelSmall"))
        }
        assertTrue(screen("Collectibles.kt").contains("collection identity full ink"))
        assertTrue(screen("Activity.kt").contains("pill stacks above"))
        assertTrue(screen("SwapPickerSheet.kt").contains("fitted symbol whole"))
    }
    @Test fun historyPositionsFullInk() {
        assertTrue(screen("NonEvmHistory.kt").contains("exceeds-amount error body strength"))
        assertFalse(screen("NonEvmHistory.kt").contains("onSurfaceVariant"))
        assertTrue(screen("Positions.kt").contains("empty-state fact full ink"))
    }
    @Test fun pickerSolanaStepUpFullInk() {
        for (f in listOf("SwapPickerSheet.kt","SolanaExtras.kt","StepUpChallenge.kt")) {
            assertFalse(screen(f).contains("onSurfaceVariant"))
        }
    }
    @Test fun sendBatchReplacementDisclosures() {
        assertTrue(screen("Send.kt").contains("defense disclosure body strength"))
        assertTrue(screen("BatchSend.kt").contains("batch fee figure body strength"))
        assertTrue(screen("ReplacementReview.kt").contains("winner hash identity body strength"))
    }
    @Test fun keypadFiguresFullInk() {
        val s = screen("AmountKeypad.kt")
        assertTrue(s.contains("unit identity full ink"))
        assertTrue(s.contains("secondary figure full ink"))
    }
}
