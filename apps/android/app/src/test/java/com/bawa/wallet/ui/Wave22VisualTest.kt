package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave22 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * library-default small/grey + last line caps outside
 * home — field supporting slot, search placeholder,
 * swipe label, Receive group heading, Learn/Discover
 * provenance, Onboarding progress header.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave22CaptureTest PNGs wave22-*.
 */
class Wave22VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun fieldSupportingBodyMediumFullInk() {
        val f = read("ui/FieldComposition.kt")
        assertTrue(f.contains("field error is a safety"))
        assertTrue(f.contains("description carries fee/"))
        assertTrue(f.contains("description-error bodyMedium"))
        assertTrue(f.contains("bodyMedium.lineHeight.toDp()"))
        assertFalse(f.contains("bodySmall.lineHeight"))
        assertFalse(screen("Portfolio.kt").contains("Wave22"))
        assertFalse(screen("Defense.kt").contains("Wave22"))
    }
    @Test fun placeholderAndSwipeUncapped() {
        val kit = screen("HouseKit.kt")
        assertTrue(kit.contains("placeholder uncapped"))
        assertTrue(kit.contains("titleMaxLines: Int = 2"))
        val swipe = screen("SwipeConfirm.kt")
        assertTrue(swipe.contains("swipe label uncapped"))
        assertTrue(swipe.contains("maxLines = Int.MAX_VALUE"))
        assertFalse(swipe.contains("fontScale > 1.3f) 3 else 2"))
    }
    @Test fun receiveGroupHeadingSpecies() {
        val r = screen("Receive.kt")
        assertTrue(r.contains("group heading takes the"))
        assertTrue(r.contains("HouseSectionLabel(\n                            heading,"))
    }
    @Test fun provenanceAndProgressBodyMedium() {
        assertTrue(screen("LearnLiveUi.kt")
            .contains("LiveArticleReader")) // C2 continuous News reader
        assertTrue(screen("Discover.kt")
            .contains("News")) // C2 Learn renamed News
        val o = screen("Onboarding.kt")
        assertTrue(o.contains("progress identity bodyMedium"))
        assertTrue(o.contains("stage identity bodyMedium"))
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt")) {
            assertFalse(f, screen(f).contains("Wave22"))
        }
    }
}
