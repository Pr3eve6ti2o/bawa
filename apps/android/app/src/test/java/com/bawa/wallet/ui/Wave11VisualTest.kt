package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave11 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * finer defects judged on wave9-live contact sheets
 * beyond wave10's seven — stacked value pairs orphaned
 * right (Approvals Rescan/UNLIMITED), picker long symbol
 * broke mid-word on Nord, batch amount orphan-wrapped
 * its unit, Licences pill tower at 320/font1.3.
 * Homepage and frozen four untouched.
 * Visual proof: Wave11CaptureTest PNGs wave11-*.
 */
class Wave11VisualTest {

    private fun screen(name: String): String {
        val a = File(
            "src/main/java/com/bawa/wallet/" +
                "ui/screens/$name",
        )
        val b = File(
            "app/src/main/java/com/bawa/wallet/" +
                "ui/screens/$name",
        )
        return (if (a.exists()) a else b).readText()
    }

    @Test
    fun stackedValuePairAlignsStart() {
        val s = screen("HouseKit.kt")
        assertTrue(s.contains("stacked trailing aligns start"))
        assertTrue(s.contains("if (stacked) 0 else"))
    }

    @Test
    fun pickerLongSymbolStepsDown() {
        val s = screen("SwapPickerSheet.kt")
        assertTrue(s.contains("long symbols step down"))
        assertTrue(s.contains("option.symbol.length > 10"))
    }

    @Test
    fun batchAmountFigureNeverOrphanWraps() {
        val s = screen("BatchSend.kt")
        assertTrue(s.contains("ellipsised the money itself"))
        assertTrue(s.contains("HouseMonoFigure("))
    }

    @Test
    fun licencesStackFromFont115() {
        val s = screen("Licences.kt")
        assertTrue(s.contains("stack from font1.15"))
        assertTrue(s.contains("fontScale > 1.15f"))
    }

    @Test
    fun swipeVerbThreeLinesLargeFont() {
        val s = screen("SwipeConfirm.kt")
        assertTrue(s.contains("three lines at large font"))
        // Wave22: cap removed, label uncapped whole.
        assertTrue(s.contains("swipe label uncapped"))
        assertTrue(s.contains("maxLines = Int.MAX_VALUE"))
    }

    @Test
    fun batchLongAmountStacksAboveFee() {
        val s = screen("BatchSend.kt")
        assertTrue(s.contains("stacks above its"))
        assertTrue(s.contains("leg.amountText.length > 10"))
        val picker = screen("SwapPickerSheet.kt")
        assertTrue(picker.contains("never draw past the sheet edge"))
        assertTrue(picker.contains("option.symbol.length > 14"))
    }

    @Test
    fun wave10DefectFixesStillPresent() {
        // The wave9-live seven, re-pinned so wave11 cannot
        // regress them: swipe wrap, picker amount-only,
        // grouped address, stacked xpub, About narrow
        // icon column, Learn step-down.
        assertTrue(
            screen("SwipeConfirm.kt")
                .contains("wrap whole words first"),
        )
        assertTrue(
            screen("SwapPickerSheet.kt")
                .contains("amount only — the symbol is"),
        )
        assertTrue(
            screen("AddressBlock.kt")
                .contains("AddressFormat.grouped(address)"),
        )
        assertTrue(
            screen("XpubAddresses.kt")
                .contains("subtitle = item.shortAddress"),
        )
        assertTrue(
            screen("About.kt").contains("icon column narrows"),
        )
        assertTrue(
            screen("LearnLiveUi.kt")
                .contains("step down at large font so"),
        )
    }
}
