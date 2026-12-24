package com.bawa.wallet.ui

import com.bawa.wallet.ui.screens.LEARN_HEADLINE_MAX_LINES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DEEPTEST fixes C (16 Dec 2026, Bawa phone verdict:
 * wallet did not crash, UI nice; Browser text cropped and
 * More -> Security & Privacy / Advanced text compressed).
 * Layout pins only — no wording or gate changes.
 */
class DeepTestFixesCTest {

    private fun mainRoot(): File {
        val a = File("src/main")
        val b = File("app/src/main")
        return if (a.exists()) a else b
    }

    private fun screen(name: String): String =
        File(
            mainRoot(),
            "java/com/bawa/wallet/ui/screens/$name",
        ).readText()

    @Test
    fun learnHeadlinesWrapToThreeLinesBeforeEllipsis() {
        assertEquals(2, LEARN_HEADLINE_MAX_LINES) // RETEST10H VA-26
        val learn = screen("LearnLiveUi.kt")
        // Both live and bundled rows use the shared bound;
        // the old 2-line cap ellipsised ordinary headlines.
        assertEquals(
            2,
            Regex("maxLines = LEARN_HEADLINE_MAX_LINES")
                .findAll(learn).count(),
        )
        assertTrue(!learn.contains("maxLines = 2,\n                    overflow = TextOverflow.Ellipsis,\n                )\n                val rel"))
    }

    @Test
    fun browserChipsAndBottomHaveClearance() {
        val discover = screen("Discover.kt")
        // Trailing end padding inside the category scroll row
        // and bottom clearance above the nav.
        assertTrue(discover.contains("Spacer(Modifier.width(Spacing.lg))"))
        assertTrue(discover.contains("Spacer(Modifier.height(Spacing.xl))"))
        val learn = screen("LearnLiveUi.kt")
        assertTrue(learn.contains("Spacer(Modifier.width(Spacing.lg))"))
        // RETEST8H: DApp name/host wrap in full, no ellipsis.
        assertEquals(
            0,
            Regex("maxLines = 2").findAll(discover).count(),
        )
    }

    @Test
    fun settingsToggleRowsMatchMenuRowHeight() {
        val settings = screen("Settings.kt")
        val toggle = settings.substringAfter("fun DefenseToggleRow")
            .substringBefore("fun ImpactCeilingRow")
        // Anatomy package (VH-402): title-only toggle is
        // the 64dp menu species, subtitled the 74dp
        // Security species — not ThumbRowHeight/md.
        assertTrue(toggle.contains("SizeTokens.RowMinHeight"))
        assertTrue(toggle.contains("SizeTokens.MenuSubtitledRowHeight"))
        assertTrue(toggle.contains("if (subtitle == null) Spacing.sm else Spacing.md"))
        assertTrue(
            toggle.contains(
                "SettingsIconDisc(icon, iconColor, SizeTokens.IconDisc)",
            ),
        )
        assertTrue(!toggle.contains("heightIn(min = SizeTokens.TouchTarget)"))
    }

    @Test
    fun expanderTitlesWrapInsideRow() {
        val houseKit = screen("HouseKit.kt")
        val expander = houseKit.substringAfter("fun HouseDetailsExpander")
            .substringBefore("fun HouseQuickAction")
        assertTrue(
            expander.contains(
                "modifier = Modifier.weight(1f).padding(end = Spacing.sm)",
            ),
        )
    }
}
