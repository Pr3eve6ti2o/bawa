package com.bawa.wallet.ui

import androidx.compose.ui.graphics.Color
import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.theme.HubTint
import com.bawa.wallet.ui.theme.HubTintColors
import com.bawa.wallet.ui.theme.SceneTint
import com.bawa.wallet.ui.theme.SceneTintColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VR-6 (visual redesign spec section 3.7): the empty-state
 * scenes' colour finish. Three layers of pin:
 *
 * 1. The assignment: every scene resolves to a palette
 *    slot, as the strict three-slot cycle over the
 *    EmptyScene declaration order (indigo, violet, teal,
 *    repeating) — adjacent scenes never share a tint.
 * 2. The hues: the three slot bases are values the app
 *    already ships (the hero gradient's indigo and violet
 *    stops, and the success teal the hub's TEAL slot
 *    carries — one teal in the app, cross-pinned).
 * 3. The ground: the disc fill is the slot base at the
 *    app's tint alpha, the HubTintColors.discFor idiom.
 *
 * The palette is decoration on a ground disc; no contrast
 * floor applies to it (no text or glyph sits on the disc —
 * the scene's words render beside it on the page ground,
 * unchanged). What is pinned is identity: the right hue,
 * at the right strength, on the right scene.
 */
class SceneTintTest {

    @Test
    fun everySceneResolvesToItsCycleTint() {
        val expected = mapOf(
            EmptyScene.ACTIVITY to SceneTint.INDIGO,
            EmptyScene.SEARCH to SceneTint.VIOLET,
            EmptyScene.POSITIONS to SceneTint.TEAL,
            EmptyScene.APPROVALS to SceneTint.INDIGO,
            EmptyScene.WATCH to SceneTint.VIOLET,
            EmptyScene.CONTACTS to SceneTint.TEAL,
            EmptyScene.COLLECTIBLES to SceneTint.INDIGO,
            EmptyScene.ALERTS to SceneTint.VIOLET,
            EmptyScene.ASSETS to SceneTint.TEAL,
            EmptyScene.BALANCE to SceneTint.INDIGO,
            EmptyScene.OFFLINE to SceneTint.VIOLET,
            EmptyScene.ERROR to SceneTint.TEAL,
        )
        assertEquals(EmptyScene.entries.toSet(), expected.keys)
        for ((scene, tint) in expected) {
            assertEquals("tint for $scene", tint, SceneTintPolicy.tintFor(scene))
        }
        // Adjacent scenes in declaration order never share.
        val resolved = EmptyScene.entries.map { SceneTintPolicy.tintFor(it) }
        for (i in 1 until resolved.size) {
            assertTrue("scenes $i and ${i - 1} differ", resolved[i] != resolved[i - 1])
        }
    }

    @Test
    fun slotBasesAreThePinnedHues() {
        assertEquals(Color(0xFF4F46E5), SceneTintColors.baseFor(SceneTint.INDIGO))
        assertEquals(Color(0xFF7C3AED), SceneTintColors.baseFor(SceneTint.VIOLET))
        assertEquals(Color(0xFF5C8678), SceneTintColors.baseFor(SceneTint.TEAL))
        // The indigo and violet slots ARE the hero stops,
        // not copies of them.
        assertEquals(BrandColors.HeroMid, SceneTintColors.baseFor(SceneTint.INDIGO))
        assertEquals(BrandColors.HeroEnd, SceneTintColors.baseFor(SceneTint.VIOLET))
        // The teal slot is the hub TEAL slot's hue — the
        // SuccessColors family base, one teal in the app.
        assertEquals(
            HubTintColors.baseFor(HubTint.TEAL),
            SceneTintColors.baseFor(SceneTint.TEAL),
        )
    }

    @Test
    fun groundIsTheBaseAtTheAppTintAlpha() {
        for (tint in SceneTint.entries) {
            val ground = SceneTintColors.groundFor(tint)
            val base = SceneTintColors.baseFor(tint)
            // Alpha compared within half an 8-bit step: a
            // packed sRGB Color quantises alpha to whole
            // bytes (0.14 -> 36/255), so exact float equality
            // is unsatisfiable for ANY Color ground — the
            // pin stays byte-exact in effect (an alpha one
            // full byte off still fails). Recorded at VR-6
            // verification; the proven fact is unchanged.
            assertEquals(
                "ground alpha for $tint",
                // Makeover IV F0: scene ground deepened to TintStrong.
                com.bawa.wallet.ui.theme.AlphaTokens.TintStrong.toDouble(), ground.alpha.toDouble(), 0.5 / 255.0,
            )
            assertEquals("ground red for $tint", base.red, ground.red)
            assertEquals("ground green for $tint", base.green, ground.green)
            assertEquals("ground blue for $tint", base.blue, ground.blue)
        }
    }
}
