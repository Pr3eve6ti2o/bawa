package com.bawa.wallet.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * Nav-icons regression (Bawa, 15 Dec 2026): bottom-nav
 * icons stay the SAME when selected — one outline glyph and
 * one tint in both states; selection is shown only by the
 * primaryContainer pill and label emphasis. Supersedes the
 * MK-3 outline/solid pair + pop and B7 §39 solid pill.
 */
class NavIconsSameTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun navUsesOneOutlineGlyphPerTabNoSolidSwap() {
        val appRoot = read("ui/AppRoot.kt")
        // No solid glyph anywhere in the nav host.
        assertFalse(
            Regex("""AppIcons\.\w+Solid""").containsMatchIn(appRoot),
        )
        // Exactly the five outline glyphs, one per tab.
        listOf(
            "AppIcons.WalletOutline",
            "AppIcons.SendOutline",
            "AppIcons.SwapOutline",
            "AppIcons.GlobeOutline",
            "AppIcons.MoreHorizOutline",
        ).forEach { assertTrue(it, appRoot.contains(it)) }
        // The kit icon takes no selected state to swap on.
        val kit = read("ui/screens/HouseKit.kt")
        val navIcon = kit.substringAfter("fun NavTabIcon(")
            .substringBefore("\n}\n")
        assertFalse(navIcon.contains("selected"))
        assertFalse(navIcon.contains("scaleX"))
        assertFalse(navIcon.contains("Animatable"))
    }

    @Test fun selectedAndUnselectedIconTintIdentical() {
        val appRoot = read("ui/AppRoot.kt")
        assertTrue(
            appRoot.contains(
                "selectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,",
            ),
        )
        assertTrue(
            appRoot.contains(
                "unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,",
            ),
        )
        // Selection still clear: container pill + primary label.
        assertTrue(
            appRoot.contains(
                "indicatorColor = MaterialTheme.colorScheme.primaryContainer,",
            ),
        )
        assertTrue(
            appRoot.contains(
                "selectedTextColor = MaterialTheme.colorScheme.primary,",
            ),
        )
    }

    private fun luminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92
            else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun navContrastLightAtLeast45() {
        // Theme.kt light: onSurfaceVariant #666666,
        // primaryContainer #E9E9E9, surface #FFFFFF,
        // primary label #111111.
        val icon = Color(0xFF666666)
        assertTrue(contrast(icon, Color(0xFFE9E9E9)) >= 4.5)
        assertTrue(contrast(icon, Color(0xFFFFFFFF)) >= 4.5)
        assertTrue(contrast(Color(0xFF111111), Color(0xFFFFFFFF)) >= 4.5)
    }

    @Test fun navContrastDarkAtLeast45() {
        // Theme.kt dark: onSurfaceVariant #9A9A9A,
        // primaryContainer #2A2A2A, surface #141414,
        // primary label #FFFFFF.
        val icon = Color(0xFF9A9A9A)
        assertTrue(contrast(icon, Color(0xFF2A2A2A)) >= 4.5)
        assertTrue(contrast(icon, Color(0xFF141414)) >= 4.5)
        assertTrue(contrast(Color(0xFFFFFFFF), Color(0xFF141414)) >= 4.5)
    }
}
