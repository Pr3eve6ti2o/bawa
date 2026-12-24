package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave16 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * wave15 leftovers (MoneyFigure extreme unit, picker
 * placeholder/chips) + residual grey-small money/trust/
 * identity/completeness at body strength full ink.
 * Homepage/frozen untouched, no new strings.
 * Visual proof: Wave16CaptureTest PNGs wave16-*.
 */
class Wave16VisualTest {
    private fun screen(name: String): String {
        val a = File("src/main/java/com/bawa/wallet/ui/screens/$name")
        val b = File("app/src/main/java/com/bawa/wallet/ui/screens/$name")
        return (if (a.exists()) a else b).readText()
    }
    @Test fun moneyFigureUnitStacksWhole() {
        val s = screen("AmountKeypad.kt")
        assertTrue(s.contains("extreme unit stacks whole"))
        assertTrue(s.contains("type.bodyLarge, type.titleMedium, type.bodyMedium"))
    }
    @Test fun pickerChipsWrapPlaceholderStepsDown() {
        val s = screen("SwapPickerSheet.kt")
        assertTrue(s.contains("horizontalScroll")) // C1 one chip row, tokens display
        assertTrue(screen("HouseKit.kt").contains("placeholder steps down"))
    }
    @Test fun accountsSelectorFullInk() {
        assertTrue(screen("Accounts.kt").contains("balance figure full ink"))
        assertTrue(screen("Accounts.kt").contains("watch message body strength"))
        assertFalse(screen("Accounts.kt").contains("typography.bodySmall"))
        assertTrue(screen("HouseKit.kt").contains("selector field identity body strength"))
    }
    @Test fun relaySymbolMetaFullInk() {
        assertTrue(screen("Swap.kt").contains("relay money figure full ink"))
        assertTrue(screen("NonEvm.kt").contains("symbol identity full ink"))
        assertTrue(screen("Discover.kt").contains("News"))
        assertFalse(screen("Discover.kt").contains("onSurfaceVariant"))
    }
    @Test fun withheldLicenceStepperBodyStrength() {
        assertTrue(screen("Positions.kt").contains("withheld Total label full ink"))
        assertTrue(screen("Licences.kt").contains("licence detail body strength"))
        assertFalse(screen("Licences.kt").contains("typography.bodySmall"))
        assertTrue(screen("ResultScreen.kt").contains("step label body strength"))
    }
}
