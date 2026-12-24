package com.bawa.wallet.swap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * G17: slippage (GPT-04 §1.5). Auto is LI.FI's shipped
 * default fraction; a custom percent is valid only inside
 * (0, 50]; labels and the review line state the REQUESTED
 * tolerance — LI.FI reports no separate effective tolerance,
 * so none is invented.
 */
class SlippagePolicyTest {

    @Test
    fun autoIsTheShippedDefault() {
        assertEquals(0.005, SlippagePolicy.effectiveFraction(SlippagePolicy.Choice.Auto), 0.0)
        assertEquals("Auto · 0.5%", SlippagePolicy.label(SlippagePolicy.Choice.Auto))
        assertEquals(
            "Slippage: Auto (0.5%)",
            SlippagePolicy.reviewText(SlippagePolicy.Choice.Auto),
        )
    }

    @Test
    fun customFractionAndLabels() {
        val choice = SlippagePolicy.Choice.Custom(0.01)
        assertEquals(0.01, SlippagePolicy.effectiveFraction(choice), 0.0)
        assertEquals("1% · custom", SlippagePolicy.label(choice))
        assertEquals("Slippage: 1% (custom)", SlippagePolicy.reviewText(choice))
    }

    @Test
    fun presetsParseToCustomChoices() {
        assertEquals(SlippagePolicy.Choice.Custom(0.001), SlippagePolicy.preset("0.1"))
        assertEquals(SlippagePolicy.Choice.Custom(0.005), SlippagePolicy.preset("0.5"))
        assertEquals(SlippagePolicy.Choice.Custom(0.01), SlippagePolicy.preset("1.0"))
    }

    @Test
    fun parseCustomPercentBounds() {
        assertEquals(0.005, SlippagePolicy.parseCustomPercent("0.5")!!, 1e-12)
        assertEquals(0.5, SlippagePolicy.parseCustomPercent("50")!!, 1e-12)
        assertNull(SlippagePolicy.parseCustomPercent("0"))
        assertNull(SlippagePolicy.parseCustomPercent("-1"))
        assertNull(SlippagePolicy.parseCustomPercent("50.1"))
        assertNull(SlippagePolicy.parseCustomPercent("abc"))
        assertNull(SlippagePolicy.parseCustomPercent(""))
    }

    @Test
    fun percentTextStripsTrailingZeros() {
        assertEquals("0.5", SlippagePolicy.percentText(SlippagePolicy.Choice.Custom(0.005)))
        assertEquals("1", SlippagePolicy.percentText(SlippagePolicy.Choice.Custom(0.01)))
        assertEquals("0.1", SlippagePolicy.percentText(SlippagePolicy.Choice.Custom(0.001)))
        assertEquals("2.5", SlippagePolicy.percentText(SlippagePolicy.Choice.Custom(0.025)))
    }

    @Test
    fun nonFiniteCustomPercentsAreRejected() {
        // AUD-061: "NaN" parses as a Double and NaN fails both
        // bounds comparisons — it used to pass and crash later.
        assertNull(SlippagePolicy.parseCustomPercent("NaN"))
        assertNull(SlippagePolicy.parseCustomPercent("Infinity"))
        assertNull(SlippagePolicy.parseCustomPercent("-Infinity"))
    }

    @Test
    fun presetLabelsUseStringPercentFormat() {
        // B14-01: presets are decimal strings; formatting
        // them with swap_percent (%1$d, for int shortcuts)
        // crashed the slippage sheet on open
        // (IllegalFormatConversionException, live Maestro).
        assertEquals(
            listOf("0.1%", "0.5%", "1.0%"),
            SlippagePolicy.PRESET_PERCENTS.map { String.format("%1\$s%%", it) },
        )
        val swap = listOf(
            File("app/src/main/java/com/bawa/wallet/ui/screens/Swap.kt"),
            File("src/main/java/com/bawa/wallet/ui/screens/Swap.kt"),
        ).first { it.exists() }.readText()
        assertTrue(
            "slippage preset label must use %1\$s percent string",
            swap.contains("R.string.solana_percent, pct"),
        )
    }
}
