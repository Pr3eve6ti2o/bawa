package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.DiscColors
import com.bawa.wallet.ui.theme.HomePressedColors
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Anatomy package Batch A (W7a §3, gate G1-G15 subset):
 * Golden+/Arm2 tokens kept, Home header -48dp from the
 * 0.10.41 live anchor, one 69.1dp row species, nav 68,
 * quick tile 80, hero marks 192/160/144, menu species
 * 64/60/74, pressed contrast >=4.5:1 in all themes.
 * Models are anchored to live bounds (RT/W6b), not
 * live proof — integration captures decide G1-G15.
 */
class AnatomyPackageBatchATest {

    private fun read(rel: String): String {
        val a = File("src/main")
        val b = File("app/src/main")
        val r = if (a.exists()) a else b
        return File(r, "java/com/bawa/wallet/$rel").readText()
    }

    @Test fun goldenPlusTokensKept() {
        assertEquals(64f, SizeTokens.RowMinHeight.value)
        assertEquals(68f, SizeTokens.ThumbRowHeight.value)
        assertEquals(44f, SizeTokens.IconDisc.value)
        assertEquals(44f, SizeTokens.TokenDisc.value)
        assertEquals(54f, SizeTokens.ButtonHeight.value)
        assertEquals(52f, SizeTokens.ActionTile.value)
        assertEquals(16f, SizeTokens.PageMargin.value)
        assertEquals(256f, SizeTokens.QrDisplay.value)
        assertEquals(8f, Spacing.sm.value)
        assertEquals(12f, Spacing.md.value)
        val theme = read("ui/theme/Theme.kt")
        // Body floor 16, title 18, hero 36 kept; headlineSmall
        // repaired below titleLarge (VH-608).
        assertTrue(theme.contains("bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 22.sp"))
        assertTrue(theme.contains("fontSize = 18.sp, lineHeight = 24.sp"))
        assertTrue(theme.contains("fontSize = 36.sp, lineHeight = 42.sp"))
        assertTrue(theme.contains("headlineSmall = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 20.sp, lineHeight = 26.sp"))
    }

    @Test fun anatomyTokenValues() {
        assertEquals(68f, SizeTokens.NavBarHeight.value)
        assertEquals(26f, SizeTokens.NavGlyph.value)
        assertEquals(80f, SizeTokens.QuickTileHeight.value)
        assertEquals(48f, SizeTokens.QuickTileDisc.value)
        assertEquals(60f, SizeTokens.MenuNetworkRowHeight.value)
        assertEquals(74f, SizeTokens.MenuSubtitledRowHeight.value)
        assertEquals(192f, SizeTokens.HeroMarkWelcome.value)
        assertEquals(160f, SizeTokens.HeroMarkUnlock.value)
        assertEquals(144f, SizeTokens.HeroMarkReady.value)
        assertEquals(112f, SizeTokens.HeroMarkWatch.value)
        assertTrue(SizeTokens.NavBarHeight.value >= SizeTokens.TouchTarget.value)
        assertTrue(SizeTokens.QuickTileDisc.value >= SizeTokens.TouchTarget.value)
    }

    @Test fun quickTileIs80() {
        // Disc/pill + xs spacer + labelLarge line 20 + xs vpad.
        val tile = SizeTokens.QuickTileDisc.value + Spacing.xs.value +
            20f + 2 * Spacing.xs.value
        assertEquals(SizeTokens.QuickTileHeight.value, tile, 0.01f)
    }

    @Test fun oneHomeRowSpeciesPitch69() {
        val pitch = SizeTokens.ThumbRowHeight.value + 1.1f
        assertEquals(69.1f, pitch, 0.01f)
        // Content fits inside the floor at font 1.0 for every
        // species: disc 44 + sm padding; title 24 + metadata
        // 20 (ONE line) + sm padding; fiat 24 + quantity 20.
        assertTrue(SizeTokens.TokenDisc.value + 2 * Spacing.sm.value <= SizeTokens.ThumbRowHeight.value)
        assertTrue(24f + 20f + 2 * Spacing.sm.value <= SizeTokens.ThumbRowHeight.value)
        assertTrue(24f + 20f + 2 * Spacing.sm.value <= SizeTokens.ThumbRowHeight.value)
        val portfolio = read("ui/screens/Portfolio.kt")
        val figures = portfolio
            .substringAfter("fun androidx.compose.foundation.layout.RowScope.HomeAssetFigures")
            .substringBefore("UnifiedRowContent")
        // Metadata + quantity + fiat are single-line; the
        // figures column is capped (VH-102/107/703).
        assertTrue(figures.contains("maxLines = 1"))
        assertFalse(figures.contains("maxLines = 2"))
        // Integration: cap is min(168 token, rowColumns
        // amount) so 320dp identity keeps its 96dp floor.
        assertTrue(figures.contains("SizeTokens.HomeFiguresMaxWidth"))
        assertTrue(figures.contains("rowColumns.amountDp.dp"))
        assertTrue(figures.contains("rowColumns.identityDp.dp"))
        assertFalse(figures.contains("FlowRow"))
    }

    @Test fun homeHeaderBudgetSixRows() {
        // Live anchor (RT, 0.10.41): list start 419.4dp with
        // the label on one line. Anatomy savings: top pad
        // -12, account->label -8, dead air -16, tile -8,
        // allocation->actions -4 = -48.
        val listStart = 419.4f - 48f
        assertEquals(371.4f, listStart, 0.01f)
        val headerShare = listStart / 914f * 100f
        assertTrue("header=$headerShare%", headerShare in 38f..42f)
        // List bottom: screen - system inset 24 - nav 68 -
        // column bottom pad 16.
        val listBottom = 914f - 24f - SizeTokens.NavBarHeight.value - Spacing.lg.value
        val viewport = listBottom - listStart
        val pitch = SizeTokens.ThumbRowHeight.value + 1.1f
        val fullRows = (viewport / pitch).toInt()
        assertTrue("fullRows=$fullRows viewport=$viewport", fullRows >= 6)
        val sliver = viewport - fullRows * pitch
        assertTrue("sliver=$sliver", sliver <= 35f)
    }

    @Test fun balanceLabelCannotWrapHeader() {
        // VH-701: label capped to one line, full text spoken.
        val portfolio = read("ui/screens/Portfolio.kt")
        val label = portfolio.substringAfter("home-balance-label")
            .substringBefore("val splitTotal")
        assertTrue(portfolio.contains("balanceLabelSpoken"))
        assertTrue(label.contains("contentDescription = balanceLabelSpoken"))
        val labelBlock = portfolio.substringBefore("home-balance-label")
            .substringAfterLast("if (!heroCompact) Text(")
        assertTrue(labelBlock.contains("maxLines = 1"))
        assertTrue(labelBlock.contains("softWrap = false"))
    }

    @Test fun moreFitsPasswordAboveFold() {
        // Live anchor (W6b, 0.10.41): Password row full end
        // 838.1dp, nav top 810.3 (80dp nav). Savings before
        // its end: top pad -8, title gap -4, tile -4,
        // xl->lg -8, group gap -4, toggle 68.6->64 -4.6.
        val passwordEnd = 838.1f - 32.6f
        val navTop = 914f - 24f - SizeTokens.NavBarHeight.value
        assertTrue("spare=${navTop - passwordEnd}", navTop - passwordEnd >= 12f)
        // Content model (excl. status inset): top 8 + title
        // 36 + gap 8 + tile 80 + gap 16 + label 24 + gap 8 +
        // 8 menu rows 64 + gap 4 + toggle 64 + tail 16.
        val content = 8f + 36f + 8f + SizeTokens.QuickTileHeight.value +
            16f + 24f + 8f + 8 * SizeTokens.RowMinHeight.value +
            4f + SizeTokens.RowMinHeight.value + 16f
        assertEquals(776f, content, 0.01f)
        assertTrue(content <= 798f) // G6 model ceiling
        val more = read("ui/screens/More.kt")
        assertEquals(3, Regex("discSize = SizeTokens\\.QuickTileDisc").findAll(more).count())
    }

    @Test fun menuSpeciesUnified() {
        // Title-only 64: disc 44 + sm padding inside floor.
        assertTrue(SizeTokens.IconDisc.value + 2 * Spacing.sm.value <= SizeTokens.RowMinHeight.value)
        // Network/currency 60 = disc 44 + sm padding.
        assertEquals(
            SizeTokens.MenuNetworkRowHeight.value,
            SizeTokens.IconDisc.value + 2 * Spacing.sm.value, 0.01f,
        )
        // Subtitled toggle / About 74 = title 24 + xs +
        // body 22 + md padding.
        assertEquals(
            SizeTokens.MenuSubtitledRowHeight.value,
            24f + Spacing.xs.value + 22f + 2 * Spacing.md.value, 0.01f,
        )
        val settings = read("ui/screens/Settings.kt")
        val toggle = settings.substringAfter("fun DefenseToggleRow")
            .substringBefore("fun ImpactCeilingRow")
        assertTrue(toggle.contains("SizeTokens.RowMinHeight"))
        assertTrue(toggle.contains("SizeTokens.MenuSubtitledRowHeight"))
        // HouseRow default is the menu species (contacts 64).
        val houseKit = read("ui/screens/HouseKit.kt")
        assertTrue(houseKit.contains("verticalPadding: Dp = Spacing.sm,"))
    }

    @Test fun pressedContrastAllThemes() {
        // VH-501/G12: onSurface ink on the per-theme pressed
        // ground clears 4.5:1 text (and 3:1 glyph) everywhere.
        assertTrue(DiscColors.contrast(HomePressedColors.InkLight, HomePressedColors.Light) >= 4.5)
        assertTrue(DiscColors.contrast(HomePressedColors.InkDark, HomePressedColors.Dark) >= 4.5)
        assertTrue(DiscColors.contrast(HomePressedColors.InkNight, HomePressedColors.Night) >= 4.5)
        // Strong tap: pressed step from rest ground is visible.
        assertTrue(DiscColors.contrast(HomePressedColors.Light, HomePressedColors.RestLight) >= 1.25)
        assertTrue(DiscColors.contrast(HomePressedColors.Dark, HomePressedColors.RestDark) >= 1.25)
        assertTrue(DiscColors.contrast(HomePressedColors.Night, HomePressedColors.RestNight) >= 1.25)
        // The old bug, pinned as a warning: white on the Light
        // ground (Dark/Night before the fix) fails hard.
        assertTrue(
            DiscColors.contrast(
                androidx.compose.ui.graphics.Color.White, HomePressedColors.Light,
            ) < 2.0,
        )
    }

    @Test fun pressedResolvedPerThemeHomepageOnly() {
        // No consumer hardcodes the Light ground any more.
        for (rel in listOf(
            "ui/screens/HouseKit.kt", "ui/screens/Portfolio.kt",
            "ui/screens/More.kt", "ui/AppRoot.kt",
        )) {
            assertFalse(rel, read(rel).contains("HomePressedColors.Light"))
        }
        assertTrue(read("ui/screens/HouseKit.kt").contains("homePressedColor()"))
        assertTrue(read("ui/screens/Portfolio.kt").contains("homePressedColor()"))
        // Homepage-only strong tap: homePressed opt-in stays
        // default-off in the kit; More/nav do not opt in.
        assertTrue(read("ui/screens/HouseKit.kt").contains("homePressed: Boolean = false"))
        assertFalse(read("ui/screens/More.kt").contains("homePressed = true"))
        assertFalse(read("ui/AppRoot.kt").contains("homePressed"))
        // Tab pressed ink switches to onSurface (VH-501).
        assertTrue(read("ui/screens/Portfolio.kt").contains("if (selected || tabPressed)"))
    }

    @Test fun navAndHeroWiring() {
        val root = read("ui/AppRoot.kt")
        assertTrue(root.contains("SizeTokens.NavBarHeight"))
        assertTrue(root.contains("windowInsetsPadding"))
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("mascotSize = SizeTokens.HeroMarkWelcome"))
        assertTrue(onboarding.contains("mascotSize = SizeTokens.HeroMarkReady"))
        assertTrue(onboarding.contains("SizeTokens.HeroMarkWatch"))
        assertTrue(onboarding.contains("Modifier.fillMaxHeight(0.52f)"))
        val unlock = read("ui/screens/Unlock.kt")
        assertEquals(2, Regex("HeroMarkUnlock").findAll(unlock).count())
    }
}
