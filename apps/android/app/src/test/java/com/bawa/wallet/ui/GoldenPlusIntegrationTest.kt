package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Integration (fixall A-H): Golden+ scale pins, the Home
 * rows-visible model, chart clamp, BH-504 market route,
 * BH-004 in-memory drafts, BH-013 landscape compact and
 * BH-S05 narration. Source pins where Compose wiring is
 * the behaviour; values where tokens are.
 */
class GoldenPlusIntegrationTest {

    private fun read(rel: String): String {
        val a = File("src/main")
        val b = File("app/src/main")
        val r = if (a.exists()) a else b
        return File(r, "java/com/bawa/wallet/$rel").readText()
    }

    @Test fun goldenPlusSizeTokens() {
        assertEquals(54f, SizeTokens.ButtonHeight.value)
        assertEquals(64f, SizeTokens.RowMinHeight.value)
        assertEquals(68f, SizeTokens.ThumbRowHeight.value)
        assertEquals(56f, SizeTokens.ActionPillHeight.value)
        assertEquals(44f, SizeTokens.TokenDisc.value)
        assertEquals(44f, SizeTokens.IconDisc.value)
        assertEquals(36f, SizeTokens.DiscSmall.value)
        assertEquals(26f, SizeTokens.IconGlyph.value)
        assertEquals(23f, SizeTokens.GlyphSmall.value)
        assertEquals(52f, SizeTokens.ActionTile.value)
        assertEquals(26f, SizeTokens.NavGlyph.value) // Anatomy W7a: glyph 26 in 68dp bar
        assertEquals(40f, SizeTokens.SegmentPillHeight.value)
        assertEquals(200f, SizeTokens.ChartHeight.value)
        assertEquals(168f, SizeTokens.ChartHeightMin.value)
        assertEquals(52f, SizeTokens.SwapDisc.value)
        assertEquals(48f, SizeTokens.SwapFlip.value)
        assertEquals(8f, Spacing.sm.value)
        assertEquals(12f, Spacing.md.value)
        // Held floors.
        assertEquals(48f, SizeTokens.TouchTarget.value)
        assertEquals(48f, SizeTokens.KeypadKeyHeight.value)
        assertEquals(52f, SizeTokens.GateButtonHeight.value)
        assertEquals(16f, SizeTokens.PageMargin.value)
    }

    @Test fun goldenPlusTypeScale() {
        val theme = read("ui/theme/Theme.kt")
        for (pin in listOf(
            "headlineLarge = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 36.sp, lineHeight = 42.sp",
            "headlineMedium = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 30.sp, lineHeight = 36.sp",
            "headlineSmall = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 20.sp, lineHeight = 26.sp", // Anatomy VH-608
            "titleLarge = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 21.sp, lineHeight = 27.sp",
            "titleMedium = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 18.sp, lineHeight = 24.sp",
            "titleSmall = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 15.sp, lineHeight = 20.sp",
            "bodyLarge = TextStyle(fontFamily = InterFamily, fontSize = 17.sp, lineHeight = 24.sp",
            "bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 22.sp",
            "bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 20.sp",
            "labelLarge = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 20.sp",
            "labelMedium = TextStyle(fontFamily = InterFamily, fontSize = 13.sp, lineHeight = 17.sp",
            "labelSmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp",
        )) {
            assertTrue(pin, theme.contains(pin))
        }
        // Swap bespoke anatomy 26/18.
        assertTrue(read("ui/screens/AmountKeypad.kt").contains("TextUnit(26f,"))
        assertTrue(read("ui/screens/Swap.kt").contains("TextUnit(18f,"))
    }

    @Test fun actionPillDecoupledFromRowFloor() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("discSize = SizeTokens.ActionPillHeight"))
        // Anatomy package: Home quick tile 80 total —
        // 48dp pill (QuickTileDisc), not ActionPillHeight 56.
        assertTrue(portfolio.contains("discSize = SizeTokens.QuickTileDisc,"))
        assertTrue(!portfolio.contains("discSize = SizeTokens.RowMinHeight"))
        assertTrue(
            !read("ui/screens/NonEvm.kt")
                .contains("discSize = SizeTokens.RowMinHeight"),
        )
    }

    /**
     * Rows-visible model (batch H §2/§7): pitch is the
     * ThumbRow floor plus the hairline divider. Nord list
     * viewport ~394dp under Golden+ must show >=5 full
     * rows plus at least a half row (model 5.7), where
     * Arm Bold showed 5.0.
     */
    @Test fun homeRowsVisibleModel() {
        val pitch = SizeTokens.ThumbRowHeight.value + 1.1f
        assertEquals(69.1f, pitch, 0.01f)
        val rows = 394f / pitch
        assertTrue("rows=$rows", rows >= 5.5f)
        // Disc + sm padding fits inside the floor, so the
        // floor (not content) sets the pitch.
        assertTrue(
            SizeTokens.TokenDisc.value + 2 * Spacing.sm.value <=
                SizeTokens.ThumbRowHeight.value,
        )
        // Landscape (411dp tall, ~80dp nav): compact header
        // budget leaves at least one full row pitch.
        val header = 2 * Spacing.sm.value + // page padding
            SizeTokens.TouchTarget.value + // account row
            Spacing.xs.value +
            SizeTokens.TouchTarget.value + // hero total
            Spacing.xs.value +
            SizeTokens.TouchTarget.value + // action pills
            Spacing.xs.value +
            SizeTokens.TouchTarget.value + // segment row
            Spacing.xs.value
        val listViewport = 411f - 80f - header
        assertTrue(
            "landscape list=$listViewport pitch=$pitch",
            listViewport >= pitch,
        )
    }

    @Test fun chartClamp() {
        assertEquals(200f, SizeTokens.chartHeightFor(914f).value)
        assertEquals(192f, SizeTokens.chartHeightFor(800f).value)
        assertEquals(168f, SizeTokens.chartHeightFor(600f).value)
        assertEquals(168f, SizeTokens.chartHeightFor(411f).value)
        val chart = read("ui/screens/PriceChart.kt")
        assertTrue(chart.contains("SizeTokens.chartHeightFor(viewportDp)"))
    }

    @Test fun marketRouteNeverGuessesDecimals() {
        val pepe = MarketTokenCandidate(
            chainId = 1,
            contract = "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
            symbol = "PEPE",
            name = "Pepe",
            priceUsd = BigDecimal("0.00001"),
            changeH24 = null,
            liquidityUsd = null,
        )
        val row = GlobalSearchPolicy.marketDetailRow(pepe, emptyList())
        assertEquals(18, row?.decimals)
        assertEquals(BigInteger.ZERO, row?.rawBalance)
        // Unknown contract: no route, Add Token door keeps it.
        val unknown = pepe.copy(
            contract = "0x000000000000000000000000000000000000dEaD",
        )
        assertNull(GlobalSearchPolicy.marketDetailRow(unknown, emptyList()))
        // Held row wins over the registry zero row.
        val held = row!!.copy(rawBalance = BigInteger("123"))
        assertEquals(
            BigInteger("123"),
            GlobalSearchPolicy.marketDetailRow(pepe, listOf(held))?.rawBalance,
        )
        assertEquals(Chain.ETHEREUM.chainId, row.chain.chainId)
    }

    @Test fun draftPreservationWiring() {
        val vm = read("ui/WalletViewModel.kt")
        for (field in listOf(
            "preservedSendRecipient", "preservedSendAmount",
            "preservedSwapAmount", "preservedSwapFromKey",
            "preservedSwapToKey", "preservedAddTokenContract",
            "preservedAddTokenChainIndex",
        )) {
            assertTrue(field, vm.contains("var $field"))
        }
        // Cleared on account switch.
        val switch = vm.substringAfter("private fun applyAccountSwitch()")
        assertTrue(switch.contains("preservedSendRecipient = \"\""))
        assertTrue(read("ui/screens/Send.kt").contains("vm.preservedSendRecipient"))
        assertTrue(read("ui/screens/Swap.kt").contains("vm.preservedSwapAmount"))
        assertTrue(
            read("ui/screens/AddToken.kt")
                .contains("vm.preservedAddTokenContract"),
        )
        // Quote is never part of the preserved draft.
        assertTrue(!vm.contains("preservedSwapQuote"))
    }

    @Test fun landscapeCompactAndNarration() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("if (!heroCompact) Text("))
        assertTrue(portfolio.contains("home-balance-label"))
        val strings = File(
            if (File("src/main").exists()) File("src/main") else File("app/src/main"),
            "res/values/strings.xml",
        ).readText()
        assertTrue(strings.contains(">Loading tokens…<"))
        assertTrue(!strings.contains("Loading tokens on"))
        assertTrue(!strings.contains("Loading validators"))
        assertTrue(!strings.contains("checking again"))
        // No user-visible Partial/Parcial in the catalogue.
        assertTrue(!strings.contains(">Partial"))
        assertTrue(!strings.contains("Parcial"))
    }
}
