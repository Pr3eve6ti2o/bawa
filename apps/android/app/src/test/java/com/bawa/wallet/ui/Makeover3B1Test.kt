package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B1 money-path pins: the one-kit migration and the
 * section decisions that must not regress (raw buttons back,
 * lavender Receive wash, floating MAX, tolerance wordiness).
 */
class Makeover3B1Test {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val moneyFiles = listOf(
        "ui/screens/Portfolio.kt", "ui/screens/Send.kt",
        "ui/screens/Receive.kt", "ui/screens/Swap.kt",
    )

    @Test fun moneyPathHasNoRawMaterialButtonsOrWrappers() {
        val raw = Regex("""(?<![A-Za-z])(Button|TextButton|OutlinedButton|IconButton)\(""")
        val wrapper = Regex(
            """(?<![A-Za-z])(InfoRow|SectionLabel|WarningBanner|DetailsExpander|""" +
                """HubRow|SheetFact|PickerField|QuickAction|StatusChip|GroupCard|FilterButton)\(""",
        )
        moneyFiles.forEach { f ->
            val src = read(f)
            assertEquals("$f raw buttons", 0, raw.findAll(src).count())
            assertEquals("$f wrapper call sites", 0, wrapper.findAll(src).count())
        }
    }

    @Test fun receiveHasNoLavenderWashOrGradientFrame() {
        val receive = read("ui/screens/Receive.kt")
        assertFalse(receive.contains("pageWash"))
        assertFalse(receive.contains("frameBrush"))
        assertFalse(receive.contains("qrBorderBeam"))
        // No Back at the tab root; selector is the asset door.
        assertTrue(receive.contains("showBack = !isTabRoot"))
        // Shipped QR renderer/payload path untouched.
        assertTrue(receive.contains("HouseQr("))
    }

    @Test fun sendMaxRidesDenomRowAndSwapToleranceIsOneWord() {
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("val onMaxClick")) // spec 23 Dec Max inside amount field
        assertFalse(send.contains("\"MAX\",\n                                style"))
        val swap = read("ui/screens/Swap.kt")
        assertTrue(swap.contains("Text(stringResource(R.string.swap_slippage)"))
        // Full term survives where it is operative (review/sheet).
        assertTrue(read("ui/screens/Swap.kt").contains("SlippagePolicy"))
    }
}
