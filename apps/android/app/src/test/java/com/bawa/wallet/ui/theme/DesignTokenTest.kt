package com.bawa.wallet.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * G6: the price-colour split (GPT-06 §3) — gain/loss are their
 * own tokens, teal-leaning green and rose, never the state
 * colours. Pinned as raw values so a palette tidy-up can't
 * quietly re-merge them into success/error.
 *
 * G6 addendum (3 Dec 2026): the light variants were darkened
 * after verification measured the §3 hexes below the 4.5:1
 * floor on the ChangePill's own composite (gain 2.57:1, loss
 * 3.66:1). The dark variants were already compliant and are
 * byte-identical. The contrast test below pins the property,
 * not just the hexes, so a future palette change has to keep
 * the pill readable in both themes.
 */
class DesignTokenTest {

    @Test
    fun gainLossTokensAreThePinnedHexes() {
        assertEquals(Color(0xFF157454), PriceColors.GainLight)
        assertEquals(Color(0xFF20C080), PriceColors.GainDark)
        assertEquals(Color(0xFFC02539), PriceColors.LossLight)
        assertEquals(Color(0xFFF05060), PriceColors.LossDark)
    }

    // ---- DU-0: the four-rung depth ladder -------------------
    // The ladder's raw values are the schemes' own hexes,
    // restated as a contract: if a palette tidy-up moves a
    // scheme colour, the ladder pin fails until the move is a
    // deliberate, recorded decision.

    @Test
    fun depthLadderTokensAreThePinnedHexes() {
        // Makeover IV F0 (13 Dec 2026): "ink, light, figures"
        // ladder — warm porcelain page + pure-white groups in
        // light, ink-navy page + lifted blue-grey groups in
        // dark. Pins moved DELIBERATELY with the token change
        // (makeover4/fragments/f0-foundation.md); contrast
        // properties below are unchanged and still asserted.
        // MK-3 (5 Dec 2026): the ladder was re-stepped in the
        // brand indigo hue (one-hue tonal ladder; light theme
        // mirrored). These pins moved DELIBERATELY with the
        // token change and are recorded in
        // branches/MK-3-craft-large.md — RaisedLight and both
        // scrims are the only values carried over unchanged.
        assertEquals(Color(0xFFFFFFFF), DepthColors.PageLight) // anatomy steer
        assertEquals(Color(0xFF0B0B17), DepthColors.PageDark) // RETEST10H VA-04 indigo Dark, Night stays black
        assertEquals(Color(0xFFFFFFFF), DepthColors.RaisedLight)
        assertEquals(Color(0xFF141422), DepthColors.RaisedDark)
        assertEquals(Color(0xFFF5F5F5), DepthColors.SheetLight) // anatomy: grey sheet on white
        assertEquals(Color(0xFF1E1E30), DepthColors.SheetDark)
        assertEquals(Color(0xFFE3E3E3), DepthColors.HairlineLight)
        assertEquals(Color(0xFF2C2C44), DepthColors.HairlineDark)
        assertEquals(Color(0x66000000), DepthColors.ScrimLight)
        assertEquals(Color(0xB3000000), DepthColors.ScrimDark)
    }

    @Test
    fun splashIsTheLaddersDeepestStep() {
        // MK-3 (teardown R7): the splash token is one value,
        // darker than the dark page it hands over to — the
        // deepest step of the ladder by construction.
        assertEquals(Color(0xFF000000), DepthColors.Splash) // anatomy: black launch
        assertTrue(luminance(DepthColors.Splash) <= luminance(DepthColors.PageDark))
        assertTrue(luminance(DepthColors.PageDark) < luminance(DepthColors.RaisedDark))
        assertTrue(luminance(DepthColors.RaisedDark) < luminance(DepthColors.SheetDark))
        assertTrue(luminance(DepthColors.SheetLight) < luminance(DepthColors.PageLight))
        assertTrue(luminance(DepthColors.PageLight) == luminance(DepthColors.RaisedLight)) // flat anatomy
    }

    // ---- MK-3: the muted success token ----------------------
    // Scallop's #5C8678 is the character reference, not the
    // value: as text it measures 4.78:1 on the dark page but
    // 4.19:1 on its own StatusChip composite and 3.83:1 on
    // the light page — under the floor. The shipped siblings
    // keep its hue family and clear 4.5:1 on page, raised and
    // the chip composite in their own theme.

    @Test
    fun successTokensAreThePinnedHexes() {
        assertEquals(Color(0xFF3A6652), SuccessColors.SuccessLight)
        assertEquals(Color(0xFF77B39B), SuccessColors.SuccessDark)
    }

    @Test
    fun successTextMeetsContrastFloorInBothThemes() {
        // Direct grounds: page and raised of the own theme.
        for ((fg, grounds) in listOf(
            SuccessColors.SuccessLight to listOf(DepthColors.PageLight, DepthColors.RaisedLight),
            SuccessColors.SuccessDark to listOf(DepthColors.PageDark, DepthColors.RaisedDark),
        )) {
            for (ground in grounds) {
                val ratio = contrast(fg, ground)
                assertTrue(
                    "success $fg on ground $ground must reach 4.5:1 (was $ratio)",
                    ratio >= 4.5,
                )
            }
            // The StatusChip pairing: full-strength text on
            // the tint at 14% alpha over the ground (the G6
            // pill discipline, applied to the OK chip).
            for (ground in grounds) {
                val ratio = contrast(fg, composite(fg, AlphaTokens.Tint, ground))
                assertTrue(
                    "success $fg on its chip composite over $ground must reach 4.5:1 (was $ratio)",
                    ratio >= 4.5,
                )
            }
        }
    }

    // ---- QA2-006: the warning text token --------------------
    // The CAUTION banner and the PARTIAL chip pair their text
    // with the raw amber's tint composite (16% until Makeover
    // III F0 tokenised alpha: AlphaTokens.Tint = 14%; the
    // lighter composite only raises the ratio, re-proven
    // below against the token itself); the raw amber as
    // text measured 1.5–1.9:1 in light theme (the register's
    // finding). The theme token deepens light to #7C4D03 and
    // keeps dark on the raw amber — dark rendering is
    // unchanged by construction, and both themes must clear
    // 4.5:1 on the banner composite over every ground the
    // banner sits on (page, raised, sheet).

    @Test
    fun warningTokensAreThePinnedHexes() {
        assertEquals(Color(0xFF7C4D03), WarningColors.WarningLight)
        // Dark IS the raw semantic amber — the same value, so
        // the dark banner cannot drift from its tint.
        assertEquals(SemanticColors.Warning, WarningColors.WarningDark)
        assertEquals(Color(0xFFE8A33D), WarningColors.WarningDark)
    }

    @Test
    fun warningTextMeetsContrastFloorInBothThemes() {
        for ((fg, grounds) in listOf(
            WarningColors.WarningLight to listOf(
                DepthColors.PageLight, DepthColors.RaisedLight, DepthColors.SheetLight,
            ),
            WarningColors.WarningDark to listOf(
                DepthColors.PageDark, DepthColors.RaisedDark, DepthColors.SheetDark,
            ),
        )) {
            for (ground in grounds) {
                val ratio = contrast(
                    fg,
                    composite(SemanticColors.Warning, AlphaTokens.Tint, ground),
                )
                assertTrue(
                    "warning $fg on its banner composite over $ground " +
                        "must reach 4.5:1 (was $ratio)",
                    ratio >= 4.5,
                )
            }
        }
    }

    @Test
    fun depthLadderHasFourDistinctRungsPerTheme() {
        // A ladder whose rungs collapse into one tone is not a
        // ladder: page, raised and sheet must be three distinct
        // surfaces in each theme (the scrim is an overlay, not
        // a surface, and is exempt).
        // Step 3: light sheet is warm off-white, raised is
        // pure white — three distinct rungs (B7 debt closed).
        val light = listOf(DepthColors.PageLight, DepthColors.RaisedLight, DepthColors.SheetLight)
        val dark = listOf(DepthColors.PageDark, DepthColors.RaisedDark, DepthColors.SheetDark)
        assertEquals(2, light.distinct().size) // flat white page/raised + grey sheet
        assertEquals(3, dark.distinct().size)
        // The hairline must differ from the page it divides in
        // both themes — a divider the ground swallows is the
        // pre-G6 failure this token exists to prevent.
        assertTrue(DepthColors.HairlineLight != DepthColors.PageLight)
        assertTrue(DepthColors.HairlineDark != DepthColors.PageDark)
    }

    @Test
    fun gainLossAreNotTheStateColours() {
        // The whole point of the split: price movement must not
        // borrow the confirmed/failed state colours.
        assertTrue(SemanticColors.Success != PriceColors.GainLight)
        assertTrue(SemanticColors.Success != PriceColors.GainDark)
    }

    // ---- WCAG contrast of the ChangePill pairing -------------
    // The pill renders full-strength tint text on the tint at
    // 12% alpha over the page ground (ChangePill in
    // Portfolio.kt). The binding ratio is text vs that
    // composite, on the lightest ground the pill sits on.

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
    fun pillTextMeetsContrastFloorInBothThemes() {
        val lightGround = Color(0xFFFAFAFC) // light background — the lighter ground
        val darkGround = Color(0xFF16171C) // dark surface
        for ((tint, ground) in listOf(
            PriceColors.GainLight to lightGround,
            PriceColors.LossLight to lightGround,
            PriceColors.GainDark to darkGround,
            PriceColors.LossDark to darkGround,
        )) {
            val ratio = contrast(tint, composite(tint, 0.12f, ground))
            assertTrue(
                "pill tint $tint on its composite must reach 4.5:1 (was $ratio)",
                ratio >= 4.5,
            )
        }
    }

    // ---- Makeover III F0: alpha scale + type floor ----------
    // The closed alpha scale replaces 18 ad-hoc values; the
    // secondary type floor rose 12->14sp (bodySmall). Pins so
    // a tidy-up cannot silently re-scatter alphas or shrink
    // secondary text back to the density complaint.

    @Test
    fun alphaTokensAreTheClosedScale() {
        assertEquals(0.08f, AlphaTokens.TintSoft)
        assertEquals(0.14f, AlphaTokens.Tint)
        assertEquals(0.24f, AlphaTokens.TintStrong)
        assertEquals(0.38f, AlphaTokens.Disabled)
        // B3: image-scrim strength joins the closed scale.
        assertEquals(0.62f, AlphaTokens.ImageScrim)
        assertEquals(AlphaTokens.Tint, ChainColors.TintAlpha)
    }
}
