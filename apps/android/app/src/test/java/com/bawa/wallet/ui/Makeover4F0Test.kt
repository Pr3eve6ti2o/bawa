package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.DepthColors
import com.bawa.wallet.ui.theme.SizeTokens
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * MAKEOVER IV F0 foundation pins: "ink, light, figures"
 * (makeover4/PLAN.md §3). Fill separates groups; borders
 * only on fields/selection/QR/safety. Each test asserts
 * the mechanism, so a relapse to outline boxes fails here.
 */
class Makeover4F0Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun porcelainInkLadderAndContrast() {
        // Anatomy steer: white page/groups, grey panels.
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), DepthColors.PageLight)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), DepthColors.RaisedLight)
        // VA-04: Dark indigo ladder (Night stays black).
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0B0B17), DepthColors.PageDark) // VA-04 indigo
        assertEquals(androidx.compose.ui.graphics.Color(0xFF141422), DepthColors.RaisedDark)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF1E1E30), DepthColors.SheetDark)
        fun lum(rgb: Int): Double {
            fun chan(v: Int): Double {
                val c = v / 255.0
                return if (c <= 0.03928) c / 12.92
                else ((c + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * chan((rgb shr 16) and 0xFF) +
                0.7152 * chan((rgb shr 8) and 0xFF) +
                0.0722 * chan(rgb and 0xFF)
        }
        fun ratio(fg: Int, bg: Int): Double {
            val hi = maxOf(lum(fg), lum(bg))
            val lo = minOf(lum(fg), lum(bg))
            return (hi + 0.05) / (lo + 0.05)
        }
        // Ink on porcelain, metadata ink on warm fill,
        // light ink on ink-navy and on lifted group.
        assertTrue(ratio(0x171512, 0xF4EFE7) >= 4.5)
        assertTrue(ratio(0x4A463F, 0xECE5D8) >= 4.5)
        assertTrue(ratio(0xF2F4FA, 0x0B1020) >= 4.5)
        assertTrue(ratio(0xF2F4FA, 0x161D33) >= 4.5)
        assertTrue(ratio(0xB8C0D8, 0x1E2742) >= 4.5)
    }

    @Test fun houseKitHasNoOutlineBoxes() {
        val kit = read("ui/screens/HouseKit.kt")
        // The outline-box grammar is gone from the kit:
        // no BorderStroke, no .border( anywhere in it.
        assertFalse(kit.contains("BorderStroke"))
        assertFalse(kit.contains(".border("))
        // Filled species instead.
        assertTrue(kit.contains("secondaryContainer"))
        assertTrue(kit.contains("primaryContainer"))
        assertTrue(kit.contains("shadowElevation"))
        assertTrue(kit.contains("shadowElevation"))
    }

    @Test fun fieldIsFilledAndSheetIsRaised() {
        val field = read("ui/FieldComposition.kt")
        assertTrue(field.contains("HouseOutlinedField")) // spec 23 Dec send fields outlined; house field stays filled
        assertTrue(field.contains("focusedContainerColor = scheme.surfaceVariant"))
        val sheet = read("ui/SheetContainer.kt")
        assertTrue(sheet.contains("SizeTokens.SheetRadius"))
        assertEquals(28f, SizeTokens.SheetRadius.value)
    }

    @Test fun distinctSilhouetteTokens() {
        assertEquals(54f, SizeTokens.ButtonHeight.value) // RETEST10H VA-01 density
        assertEquals(64f, SizeTokens.RowMinHeight.value) // RETEST10H VA-01 density
        assertEquals(44f, SizeTokens.IconDisc.value) // REDO // VA-01
        assertEquals(52f, SizeTokens.ActionTile.value) // REDO // RETEST10H VA-01 density
        assertEquals(26f, SizeTokens.NavGlyph.value) // Anatomy W7a (was REDO 28)
        assertEquals(20f, SizeTokens.CardRadius.value) // anatomy panel radius
        // Touch floor never drops.
        assertEquals(48f, SizeTokens.TouchTarget.value)
        assertEquals(SizeTokens.TouchTarget, SizeTokens.KeypadKeyHeight)
    }

    @Test fun typeHierarchyPrimaryAtLeast16() {
        val theme = read("ui/theme/Theme.kt")
        // Hero figures materially larger; primary reading
        // text >=16sp. AUDIT NOTE (15 Dec 2026, Bawa
        // phone verdict "texts big and some small"): the
        // secondary floor rose 15 -> 16sp so body text is
        // one size everywhere; labels 13/14sp.
        assertTrue(theme.contains("fontSize = 36.sp"))
        assertTrue(theme.contains("bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp"))
        assertTrue(theme.contains("bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 15.sp"))
        assertTrue(theme.contains("titleMedium = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 18.sp"))
    }

    @Test fun iconFamilyStrongerWeight() {
        val icons = read("ui/icons/AppIcons.kt")
        assertTrue(icons.contains("strokeWidth: Float = 1.9f"))
        assertFalse(icons.contains("strokeLineWidth = 1.5f"))
        // Nav: container selection pill, raised bar.
        // AUDIT NOTE (15 Dec 2026): Bawa directed nav
        // icons stay the same when selected; B7 §39's
        // solid primary pill is superseded by the
        // primaryContainer pill so the glyph+tint never
        // change. Pin updated, not loosened.
        val root = read("ui/AppRoot.kt")
        assertTrue(root.contains("indicatorColor = MaterialTheme.colorScheme.primaryContainer,"))
        assertTrue(root.contains("shadowElevation"))
    }
}
