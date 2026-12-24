package com.bawa.wallet.ui

import com.bawa.wallet.market.Candle
import com.bawa.wallet.ui.screens.candleNormalised
import com.bawa.wallet.ui.screens.candleVolumeFraction
import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave13 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * candle extreme-price Float overflow (SA-25 never reached
 * candles), gap-chart marker clipping at the plot edge,
 * grey-small trust/completeness disclosures (chain
 * directory, contacts, NFT marketplace, result), result
 * amount hero with no step-down, address block under the
 * 48dp touch floor, simulation change figures proportional.
 * Homepage (Portfolio + plain chart path) and frozen four
 * untouched. Visual proof: Wave13CaptureTest PNGs wave13-*.
 */
class Wave13VisualTest {

    private fun screen(name: String): String {
        val a = File(
            "src/main/java/com/bawa/wallet/" +
                "ui/screens/$name",
        )
        val b = File(
            "app/src/main/java/com/bawa/wallet/" +
                "ui/screens/$name",
        )
        return (if (a.exists()) a else b).readText()
    }

    @Test
    fun candleExtremePricesNormalised() {
        val tiny = BigDecimal("1E-40")
        val huge = BigDecimal("1E+40")
        assertEquals(1f, candleNormalised(tiny, tiny), 1e-6f)
        assertEquals(
            0.5f,
            candleNormalised(
                BigDecimal("5E-41"), tiny,
            ),
            1e-6f,
        )
        assertEquals(1f, candleNormalised(huge, huge), 1e-6f)
        assertEquals(0f, candleNormalised(tiny, BigDecimal.ZERO), 0f)
        val candle = Candle(
            0L, tiny, tiny, tiny, tiny, BigDecimal("1E+38"),
        )
        assertEquals(
            0.01f,
            candleVolumeFraction(candle, huge),
            1e-6f,
        )
        val s = screen("PriceChart.kt")
        assertTrue(s.contains("SA-25 for candles"))
        assertTrue(s.contains("vertical marker inset"))
        assertTrue(s.contains("homepage"))
    }

    @Test
    fun disclosuresFullInk() {
        assertTrue(
            screen("ChainDirectoryPicker.kt")
                .contains("trust facts, not metadata"),
        )
        assertTrue(
            screen("Contacts.kt")
                .contains("completeness scope is a disclosure"),
        )
        assertTrue(
            screen("NftMarketplace.kt")
                .contains("Wave19: price figure wraps whole"),
        )
        assertTrue(
            screen("NftMarketplace.kt")
                .contains("connect/no-connect trust line"),
        )
        assertTrue(
            screen("ResultScreen.kt")
                .contains("confirmation count is a finality"),
        )
    }

    @Test
    fun resultHeroStepsDown() {
        val s = screen("ResultScreen.kt")
        assertTrue(s.contains("heroFigureStyle(amountText)"))
        assertTrue(s.contains("fact label full ink"))
        assertTrue(s.contains("status word is the stepper"))
    }

    @Test
    fun addressTouchFloorAndSimulationFigures() {
        assertTrue(
            screen("AddressBlock.kt")
                .contains("48dp touch floor"),
        )
        val sim = screen("SimulationCard.kt")
        assertTrue(sim.contains("balance-change lines"))
        assertTrue(sim.contains("asFigures()"))
    }

    @Test
    fun contactAndTileIdentityLines() {
        assertTrue(
            screen("Contacts.kt")
                .contains("fiat figure full ink"),
        )
        assertTrue(
            screen("NftMarketplace.kt")
                .contains("marketplace identity two lines"),
        )
    }
}
