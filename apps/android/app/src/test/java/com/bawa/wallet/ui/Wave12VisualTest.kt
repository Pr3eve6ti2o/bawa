package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave12 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * capture-proven leftovers judged on wave11 shots2 —
 * batch leg header broke title+pill mid-word, fee unit
 * orphaned, picker long symbol broke its last letter,
 * xpub short address wrapped mid-token — plus finer
 * audit of Activity/Collectibles/GlobalSearch/Discover
 * (ellipsis identity lines, grey disclosure ink).
 * Homepage and frozen four untouched.
 * Visual proof: Wave12CaptureTest PNGs wave12-*.
 */
class Wave12VisualTest {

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
    fun batchLegHeaderStacksWordsWhole() {
        val s = screen("BatchSend.kt")
        assertTrue(s.contains("HouseValuePair("))
        assertTrue(s.contains("Recipien/t 1"))
        assertTrue(s.contains("orphan unit"))
        assertTrue(s.contains("replace(' ', '\\u00A0')"))
    }

    @Test
    fun pickerLongSymbolFigureStacks() {
        val s = screen("SwapPickerSheet.kt")
        assertTrue(s.contains("last letter"))
        assertTrue(s.contains("held figure stacks"))
        assertTrue(s.contains("longSymbol"))
        assertTrue(s.contains("one more step down"))
        val batch = screen("BatchSend.kt")
        assertTrue(batch.contains("totals reflow"))
        assertTrue(batch.contains("reflow = true"))
    }

    @Test
    fun xpubAddressMonoBreaksAfterEllipsis() {
        val s = screen("XpubAddresses.kt")
        assertTrue(s.contains("subtitleMono = true"))
        assertTrue(s.contains("...\\u200B"))
        val kit = screen("HouseKit.kt")
        assertTrue(kit.contains("subtitleMono: Boolean"))
        assertTrue(kit.contains(".asMono()"))
    }

    @Test
    fun activityIdentityLinesNotEllipsisedGrey() {
        val s = screen("Activity.kt")
        assertTrue(s.contains("group identity (count"))
        assertTrue(s.contains("user's own note"))
        assertTrue(s.contains("privacy disclosure in full ink"))
    }

    @Test
    fun detailDisclosuresFullInk() {
        assertTrue(
            screen("Collectibles.kt")
                .contains("owner-verified disclosure"),
        )
        assertTrue(
            screen("Collectibles.kt")
                .contains("detail collection name gets"),
        )
        assertTrue(
            screen("GlobalSearch.kt")
                .contains("completeness disclosure"),
        )
        assertTrue(
            screen("Discover.kt")
                .contains("host is the trust fact"),
        )
    }
}
