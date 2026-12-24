package com.bawa.wallet.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * VR-1 (visual redesign spec section 2.2): the completed
 * chain-accent system. Three layers of pin:
 *
 * 1. The raw accent hexes for all 14 networks — the six
 *    shipped values, the published Avalanche / Bitcoin /
 *    Solana brand colours, and the five build-verified pins
 *    (Gnosis and zkSync sampled from the byte-verified logo
 *    PNGs, Scroll sampled fill-only, Linea and Mantle
 *    published after their marks sampled as pure greyscale;
 *    evidence in branches/VR-1-accents.md).
 * 2. The spec section 2.2 / 2.4 measured contrast table,
 *    reproduced from the pinned hexes with the WCAG formula
 *    (tolerance 0.05 — the spec quotes two decimals; the
 *    build computation matched every entry within 0.005).
 * 3. The per-theme text variants: pinned hexes, plus the
 *    property that each clears 4.5:1 on every ground it can
 *    sit on (page / raised / sheet of its theme, and its own
 *    raw-accent tint composite over page and raised — the
 *    fallback-avatar and network-chip pairing).
 */
class ChainAccentTest {

    // chainId to raw accent. -1 / -2 are the AssetKeys
    // non-EVM sentinels (BTC / SOL), the BrandIcons keys.
    private val accents = listOf(
        1L to Color(0xFF627EEA), // Ethereum
        8453L to Color(0xFF0052FF), // Base
        42161L to Color(0xFF28A0F0), // Arbitrum
        10L to Color(0xFFFF0420), // Optimism
        137L to Color(0xFF8247E5), // Polygon
        56L to Color(0xFFF0B90B), // BNB Chain
        43114L to Color(0xFFE84142), // Avalanche
        59144L to Color(0xFF61DFFF), // Linea
        324L to Color(0xFF4E529A), // zkSync Era
        534352L to Color(0xFFEBC28E), // Scroll
        5000L to Color(0xFF65B3AE), // Mantle
        100L to Color(0xFF04795C), // Gnosis
        -1L to Color(0xFFF7931A), // Bitcoin
        -2L to Color(0xFF9945FF), // Solana (solid = gradient start)
    )

    @Test
    fun chainAccentsAreThePinnedHexesForAll14Networks() {
        assertEquals(14, accents.size)
        for ((chainId, accent) in accents) {
            assertEquals("accent for chain $chainId", accent, ChainColors.forChain(chainId))
        }
    }

    @Test
    fun solanaGradientTokensAreTheOfficialStops() {
        assertEquals(Color(0xFF9945FF), ChainColors.SolanaGradientStart)
        assertEquals(Color(0xFF14F195), ChainColors.SolanaGradientEnd)
        // The solid accent IS the gradient start (spec 2.2:
        // one colour required -> the start stop).
        assertEquals(ChainColors.SolanaGradientStart, ChainColors.forChain(-2L))
    }

    @Test
    fun unknownChainKeepsMutedFillAndHasNoTextForms() {
        assertEquals(SemanticColors.Muted, ChainColors.forChain(999999L))
        assertNull(ChainColors.textFor(999999L, darkTheme = false))
        assertNull(ChainColors.textFor(999999L, darkTheme = true))
        assertNull(ChainColors.onAccentFor(999999L))
    }

    @Test
    fun tintAlphaIsTheSpeccedValue() {
        assertTrue(ChainColors.TintAlpha == 0.14f)
    }

    // ---- The spec's measured table, reproduced --------------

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
    fun specContrastTableReproduces() {
        val white = Color(0xFFFFFFFF)
        // (foreground, background, spec ratio) — spec sections
        // 2.2 and 2.4, verbatim pairings. VA-04: RaisedDark
        // indigo 0xFF141422 re-pins the six dark ratios (all >= 4.5).
        val table = listOf(
            Triple(Color(0xFF627EEA), DepthColors.RaisedDark, 4.94), // ETH text on dark
            Triple(Color(0xFF627EEA), white, 3.69), // ETH text on white
            Triple(Color(0xFFFF0420), DepthColors.RaisedDark, 4.59), // OP on dark
            Triple(Color(0xFFFF0420), white, 3.97), // OP on white
            Triple(Color(0xFFE84142), white, 3.99), // AVAX on white
            Triple(Color(0xFF8247E5), white, 5.27), // Polygon on white
            Triple(Color(0xFF28A0F0), DepthColors.RaisedDark, 6.40), // ARB on dark
            Triple(Color(0xFFF7931A), DepthColors.RaisedDark, 7.93), // BTC on dark
            Triple(Color(0xFFF0B90B), DepthColors.RaisedDark, 10.10), // BNB on dark
            Triple(ChainColors.OnAccentInk, Color(0xFFF0B90B), 9.84), // ink on BNB fill
            Triple(white, Color(0xFF0052FF), 5.75), // white on Base fill
            Triple(white, Color(0xFF9945FF), 4.52), // white on SOL fill
            Triple(Color(0xFF14F195), DepthColors.RaisedDark, 12.18), // SOL mint on dark
            Triple(white, BrandColors.HeroStart, 11.42), // hero stops carry white
            Triple(white, BrandColors.HeroMid, 6.29),
            Triple(white, BrandColors.HeroEnd, 5.70),
        )
        for ((fg, bg, specRatio) in table) {
            assertEquals(
                "spec ratio for $fg on $bg",
                specRatio, contrast(fg, bg), 0.05,
            )
        }
    }

    // ---- Text variants ---------------------------------------

    // chainId to (light variant, dark variant); Scroll absent
    // by design (fill-only in both themes).
    private val variants = listOf(
        Triple(1L, Color(0xFF2D51E2), Color(0xFF7890ED)),
        Triple(8453L, Color(0xFF004BEB), Color(0xFF578CFF)),
        Triple(42161L, Color(0xFF0B65A2), Color(0xFF28A0F0)),
        Triple(10L, Color(0xFFBC0014), Color(0xFFFF5064)),
        Triple(137L, Color(0xFF7332E1), Color(0xFFA67CED)),
        Triple(56L, Color(0xFF7B5F06), Color(0xFFF0B90B)),
        Triple(43114L, Color(0xFFC01718), Color(0xFFED6667)),
        Triple(59144L, Color(0xFF006A85), Color(0xFF61DFFF)),
        Triple(324L, Color(0xFF4E529A), Color(0xFF8A8DC4)),
        Triple(5000L, Color(0xFF346A66), Color(0xFF65B3AE)),
        Triple(100L, Color(0xFF046A50), Color(0xFF05A57E)),
        Triple(-1L, Color(0xFF925205), Color(0xFFF7931A)),
        Triple(-2L, Color(0xFF7A0DFF), Color(0xFFB373FF)),
    )

    @Test
    fun chainTextVariantsAreThePinnedHexes() {
        assertEquals(13, variants.size)
        for ((chainId, light, dark) in variants) {
            assertEquals("light text variant for chain $chainId", light, ChainColors.textFor(chainId, darkTheme = false))
            assertEquals("dark text variant for chain $chainId", dark, ChainColors.textFor(chainId, darkTheme = true))
        }
    }

    @Test
    fun scrollIsFillOnlyInBothThemes() {
        assertEquals(Color(0xFFEBC28E), ChainColors.forChain(534352L))
        assertNull(ChainColors.textFor(534352L, darkTheme = false))
        assertNull(ChainColors.textFor(534352L, darkTheme = true))
    }

    @Test
    fun chainTextVariantsMeetTheFloorOnEveryGround() {
        for ((chainId, light, dark) in variants) {
            val accent = ChainColors.forChain(chainId)
            val lightGrounds = listOf(
                DepthColors.PageLight, DepthColors.RaisedLight, DepthColors.SheetLight,
                composite(accent, ChainColors.TintAlpha, DepthColors.PageLight),
                composite(accent, ChainColors.TintAlpha, DepthColors.RaisedLight),
            )
            val darkGrounds = listOf(
                DepthColors.PageDark, DepthColors.RaisedDark, DepthColors.SheetDark,
                composite(accent, ChainColors.TintAlpha, DepthColors.PageDark),
                composite(accent, ChainColors.TintAlpha, DepthColors.RaisedDark),
            )
            for (ground in lightGrounds) {
                val ratio = contrast(light, ground)
                assertTrue(
                    "light text variant $light for chain $chainId on $ground must reach 4.5:1 (was $ratio)",
                    ratio >= 4.5,
                )
            }
            for (ground in darkGrounds) {
                val ratio = contrast(dark, ground)
                assertTrue(
                    "dark text variant $dark for chain $chainId on $ground must reach 4.5:1 (was $ratio)",
                    ratio >= 4.5,
                )
            }
        }
    }

    // ---- On-accent (filled chip) pairings --------------------

    @Test
    fun onAccentPairingsArePinnedAndMeetTheFloor() {
        val whiteOn = listOf(8453L, 137L, 324L, 100L, -2L)
        val inkOn = listOf(1L, 42161L, 56L, 59144L, 534352L, 5000L, -1L)
        for (chainId in whiteOn) {
            assertEquals("on-accent for chain $chainId", Color.White, ChainColors.onAccentFor(chainId))
        }
        for (chainId in inkOn) {
            assertEquals("on-accent for chain $chainId", ChainColors.OnAccentInk, ChainColors.onAccentFor(chainId))
        }
        // The two reds take no filled text chip: neither white
        // (3.97 / 3.99) nor the ink (4.47 / 4.45) clears 4.5:1
        // on them at body size.
        assertNull(ChainColors.onAccentFor(10L))
        assertNull(ChainColors.onAccentFor(43114L))
        for ((chainId, _) in accents) {
            val on = ChainColors.onAccentFor(chainId) ?: continue
            val ratio = contrast(on, ChainColors.forChain(chainId))
            assertTrue(
                "on-accent $on on accent for chain $chainId must reach 4.5:1 (was $ratio)",
                ratio >= 4.5,
            )
        }
    }

    // ---- Hero stops ------------------------------------------

    @Test
    fun heroStopsAreTheSpeccedThreeAndCarryWhiteText() {
        assertEquals(Color(0xFF312E81), BrandColors.HeroStart)
        assertEquals(Color(0xFF4F46E5), BrandColors.HeroMid)
        assertEquals(Color(0xFF7C3AED), BrandColors.HeroEnd)
        for (stop in listOf(BrandColors.HeroStart, BrandColors.HeroMid, BrandColors.HeroEnd)) {
            val ratio = contrast(Color.White, stop)
            assertTrue("white on hero stop $stop must reach 4.5:1 (was $ratio)", ratio >= 4.5)
        }
    }
}
