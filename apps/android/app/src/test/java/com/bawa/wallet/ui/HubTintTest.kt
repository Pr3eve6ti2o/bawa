package com.bawa.wallet.ui

import androidx.compose.ui.graphics.Color
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.theme.DepthColors
import com.bawa.wallet.ui.theme.HubTint
import com.bawa.wallet.ui.theme.HubTintColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * VR-5 (visual redesign spec section 3.6): the Settings
 * hub's per-section tint system. Three layers of pin:
 *
 * 1. The assignment: every hub key resolves to a tint, as
 *    the strict four-slot cycle over HUB_KEYS order
 *    (indigo, violet, slate, teal, repeating) — adjacent
 *    rows never share a tint, and an unknown key falls back
 *    to the brand slot rather than a neighbour's.
 * 2. The hues: the four slot bases are values the app
 *    already ships (the brand primary, the hero violet,
 *    SemanticColors.Muted, the SuccessColors family base)
 *    and the disc is the base at the app's tint alpha.
 * 3. The glyph variants: pinned hexes, plus the property
 *    that each clears 4.5:1 on its own disc composite over
 *    the page and raised ladder grounds of its theme — the
 *    grounds a hub disc can sit on.
 */
class HubTintTest {

    @Test
    fun everyHubKeyResolvesToItsCycleTint() {
        val expected = mapOf(
            // Tint shift accepted on the pairing row's
            // removal: every row after Accounts moves one
            // cycle slot (index-based assignment).
            "accounts" to HubTint.INDIGO,
            "approvals" to HubTint.VIOLET,
            "discover" to HubTint.SLATE,
            "contacts" to HubTint.TEAL,
            "security" to HubTint.INDIGO,
            "appearance" to HubTint.VIOLET,
            "currency" to HubTint.SLATE,
            "networks" to HubTint.TEAL,
            "advanced" to HubTint.INDIGO,
        )
        assertEquals(SettingsHubPolicy.HUB_KEYS.toSet(), expected.keys)
        for ((key, tint) in expected) {
            assertEquals("tint for $key", tint, SettingsHubPolicy.tintFor(key))
        }
        // Adjacent hub rows never share a tint.
        val resolved = SettingsHubPolicy.HUB_KEYS.map { SettingsHubPolicy.tintFor(it) }
        for (i in 1 until resolved.size) {
            assertTrue("rows $i and ${i - 1} differ", resolved[i] != resolved[i - 1])
        }
    }

    @Test
    fun unknownKeyFallsBackToTheBrandSlot() {
        assertEquals(HubTint.INDIGO, SettingsHubPolicy.tintFor("no-such-row"))
        assertEquals(HubTint.INDIGO, SettingsHubPolicy.tintFor(""))
    }

    @Test
    fun slotBasesAreThePinnedHues() {
        assertEquals(Color(0xFF4F46E5), HubTintColors.baseFor(HubTint.INDIGO))
        assertEquals(Color(0xFF7C3AED), HubTintColors.baseFor(HubTint.VIOLET))
        assertEquals(Color(0xFF8A8F98), HubTintColors.baseFor(HubTint.SLATE))
        assertEquals(Color(0xFF5C8678), HubTintColors.baseFor(HubTint.TEAL))
    }

    @Test
    fun discIsTheBaseAtTheAppTintAlpha() {
        for (tint in HubTint.entries) {
            val disc = HubTintColors.discFor(tint)
            val base = HubTintColors.baseFor(tint)
            // Alpha compared within half an 8-bit step: a
            // packed sRGB Color quantises alpha to whole
            // bytes (0.14 -> 36/255), so exact float equality
            // is unsatisfiable for ANY Color disc — the pin
            // stays byte-exact in effect (an alpha one full
            // byte off still fails). Recorded at VR-5
            // verification; the proven fact is unchanged.
            assertEquals(
                "disc alpha for $tint",
                ChainColors.TintAlpha.toDouble(), disc.alpha.toDouble(), 0.5 / 255.0,
            )
            assertEquals("disc red for $tint", base.red, disc.red)
            assertEquals("disc green for $tint", base.green, disc.green)
            assertEquals("disc blue for $tint", base.blue, disc.blue)
        }
    }

    @Test
    fun glyphVariantsAreThePinnedHexes() {
        assertEquals(Color(0xFF4B42E4), HubTintColors.glyphFor(HubTint.INDIGO, darkTheme = false))
        assertEquals(Color(0xFF8B84EE), HubTintColors.glyphFor(HubTint.INDIGO, darkTheme = true))
        assertEquals(Color(0xFF732BED), HubTintColors.glyphFor(HubTint.VIOLET, darkTheme = false))
        assertEquals(Color(0xFFA477F2), HubTintColors.glyphFor(HubTint.VIOLET, darkTheme = true))
        assertEquals(Color(0xFF60646C), HubTintColors.glyphFor(HubTint.SLATE, darkTheme = false))
        assertEquals(Color(0xFF92979F), HubTintColors.glyphFor(HubTint.SLATE, darkTheme = true))
        assertEquals(Color(0xFF47685C), HubTintColors.glyphFor(HubTint.TEAL, darkTheme = false))
        assertEquals(Color(0xFF6E9C8D), HubTintColors.glyphFor(HubTint.TEAL, darkTheme = true))
    }

    // ---- The contrast floor ---------------------------------

    private fun lin(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * lin(color.red) + 0.7152 * lin(color.green) + 0.0722 * lin(color.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun composite(fg: Color, alpha: Float, bg: Color): Color = Color(
        red = alpha * fg.red + (1 - alpha) * bg.red,
        green = alpha * fg.green + (1 - alpha) * bg.green,
        blue = alpha * fg.blue + (1 - alpha) * bg.blue,
    )

    @Test
    fun glyphsClearTheFloorOnTheirDiscComposites() {
        val themes = listOf(
            false to listOf(DepthColors.PageLight, DepthColors.RaisedLight),
            true to listOf(DepthColors.PageDark, DepthColors.RaisedDark),
        )
        for ((dark, grounds) in themes) {
            for (tint in HubTint.entries) {
                val glyph = HubTintColors.glyphFor(tint, dark)
                for (ground in grounds) {
                    val disc = composite(
                        HubTintColors.baseFor(tint), ChainColors.TintAlpha, ground,
                    )
                    val ratio = contrast(glyph, disc)
                    assertTrue(
                        "$tint glyph on its disc over $ground (dark=$dark): $ratio",
                        ratio >= 4.5,
                    )
                }
            }
        }
    }
}
