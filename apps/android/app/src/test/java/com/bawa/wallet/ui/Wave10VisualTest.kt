package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave10 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * capture-proven finer defects from wave9-live 45/45 —
 * swipe verb wraps never ellipsises, picker figure
 * amount-only never breaks mid-number, address sheet
 * grouped, Xpub address stacked, About icon column
 * narrows at large font, Licences stack at large font,
 * Learn headline steps down inside the 2-line cap.
 * Homepage and frozen four untouched.
 * Visual proof: Wave10CaptureTest PNGs wave10-*.
 */
class Wave10VisualTest {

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
    fun swipeVerbWrapsNeverEllipsises() {
        val s = screen("SwipeConfirm.kt")
        assertTrue(s.contains("wrap whole words first"))
        assertTrue(s.contains("maxLines = Int.MAX_VALUE")) // Wave22: swipe label uncapped
        assertTrue(s.contains(".heightIn(min ="))
    }

    @Test
    fun pickerFigureAmountOnlyNeverBreaks() {
        val s = screen("SwapPickerSheet.kt")
        assertTrue(s.contains("amount only — the symbol is"))
        assertTrue(s.contains("removeSuffix(\" \${option.symbol}\")"))
        assertTrue(s.contains("softWrap = false"))
    }

    @Test
    fun addressSheetGroupedGrammar() {
        val s = screen("AddressBlock.kt")
        assertTrue(s.contains("grouped house grammar like the"))
        assertTrue(s.contains("AddressFormat.grouped(address)"))
    }

    @Test
    fun xpubAddressStackedNotValueColumn() {
        val s = screen("XpubAddresses.kt")
        assertTrue(s.contains("stacked under the title"))
        assertTrue(s.contains("subtitle = item.shortAddress"))
        assertFalse(s.contains("value = item.shortAddress"))
    }

    @Test
    fun aboutIconColumnNarrowsLargeFont() {
        val s = screen("About.kt")
        assertTrue(s.contains("icon column narrows"))
        assertTrue(s.contains("fontScale > 1.3f"))
        assertTrue(s.contains("iconColumn = iconColumn"))
    }

    @Test
    fun licencesStackLargeFont() {
        val s = screen("Licences.kt")
        assertTrue(s.contains("title and pill"))
        assertTrue(s.contains("val stacked ="))
        assertTrue(s.contains("if (!stacked)"))
    }

    @Test
    fun learnHeadlineStepsDownInsideCap() {
        val s = screen("LearnLiveUi.kt")
        assertTrue(s.contains("step down at large font so"))
        assertTrue(
            s.split("maxLines = LEARN_HEADLINE_MAX_LINES")
                .size - 1 == 2,
        )
    }
}
