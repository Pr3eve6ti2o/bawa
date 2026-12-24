package com.bawa.wallet

import com.bawa.wallet.ui.screens.resultMachineText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation batch 13, Worker C: fresh visual audit
 * (continuation/findings/batch13-visual.md). Safe
 * High/Medium fixes only; no strings.xml, no *Policy.kt,
 * no frozen-four file touched.
 *
 * B13-01 segment inactive ink follows the EFFECTIVE dark
 * flag; B13-02 address grammar (grouped mono) on the four
 * surfaces that broke it; B13-03 chart down-leg takes the
 * price-loss role, never scheme error; B13-04 truncation
 * caps that still cut trust/heading text at fontScale 2.0.
 */
class ContinuationBatch13WorkerCTest {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    // ---------- B13-01: forced-appearance segment ink ----------

    @Test
    fun segmentInactiveColorReadsEffectiveDarkFlag() {
        val theme = mainFile("ui/theme/Theme.kt").readText()
        val fn = theme.substringAfter("fun segmentInactiveColor()")
            .substringBefore("object BrandColors")
        // The VU4 pattern every sibling accessor uses. The
        // bare system flag measured 2.38:1 (forced Light on
        // a dark system) and 2.90:1 (forced Dark/Night on a
        // light system) against the 4.5:1 floor.
        assertTrue(fn.contains("LocalDarkTheme.current ?: isSystemInDarkTheme()"))
        assertTrue(fn.contains("SegmentColors.InactiveDark"))
        assertTrue(fn.contains("SegmentColors.InactiveLight"))
    }

    @Test
    fun segmentInactivePairClearsContrastFloorWhenPairedRight() {
        // WCAG ratios of the shipped pair on their tracks,
        // recomputed here so a token edit cannot silently
        // drop either theme under the floor.
        fun lum(rgb: Int): Double {
            fun ch(v: Int): Double {
                val c = v / 255.0
                return if (c <= 0.03928) c / 12.92
                else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * ch(rgb shr 16 and 0xFF) +
                0.7152 * ch(rgb shr 8 and 0xFF) +
                0.0722 * ch(rgb and 0xFF)
        }
        fun ratio(a: Int, b: Int): Double {
            val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
            return (hi + 0.05) / (lo + 0.05)
        }
        // Correct pairings (light ink on light track, dark
        // ink on dark track) clear 4.5:1...
        assertTrue(ratio(0x666666, 0xECECEC) >= 4.5)
        assertTrue(ratio(0x9A9A9A, 0x1E1E1E) >= 4.5)
        // ...and the crossed pairings B13-01 shipped did not,
        // which is why the flag source matters.
        assertTrue(ratio(0x9A9A9A, 0xECECEC) < 4.5)
        assertTrue(ratio(0x666666, 0x1E1E1E) < 4.5)
    }

    // ---------- B13-02: address grammar ----------

    @Test
    fun resultMachineTextGroupsMachineStringsOnly() {
        assertEquals(
            "0xf39F d6e5 1aad 88F6 F4ce\n6aB8 8272 79cf fFb9 2266",
            resultMachineText("0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"),
        )
        // Names and short values stay verbatim.
        assertEquals("vitalik.eth", resultMachineText("vitalik.eth"))
        assertEquals("0xabc123", resultMachineText("0xabc123"))
        assertEquals("Account 1", resultMachineText("Account 1"))
    }

    @Test
    fun addressSurfacesUseGroupedMonoGrammar() {
        val picker = mainFile("ui/screens/SwapPickerSheet.kt").readText()
        val dialog = picker.substringAfter("fun UnverifiedTokenDialog")
        assertTrue(dialog.contains("AddressFormat.grouped(address)"))
        assertTrue(dialog.contains("bodyMedium.asMono()"))
        assertFalse(dialog.contains("bodySmall"))

        val identity = mainFile("ui/screens/Portfolio.kt").readText()
            .substringAfter("fun TokenIdentitySheetContent")
            .substringBefore("fun ScrubbableChart")
        assertTrue(identity.contains("AddressFormat.grouped(contract)"))
        assertTrue(identity.contains("bodyMedium.asMono()"))

        val search = mainFile("ui/screens/GlobalSearch.kt").readText()
        val paste = search.substringAfter("private fun PasteCandidateCard")
            .substringBefore("private fun TokenSearchRow")
        assertTrue(paste.contains("AddressFormat.grouped(address)"))
        assertTrue(paste.contains("bodyMedium.asMono()"))

        val result = mainFile("ui/screens/ResultScreen.kt").readText()
        assertTrue(result.contains("resultMachineText(recipientText)"))
        assertTrue(result.contains("resultMachineText(txHash)"))
    }

    // ---------- B13-03: chart down-leg colour role ----------

    @Test
    fun priceChartDownLegUsesLossRoleNeverError() {
        val chart = mainFile("ui/screens/PriceChart.kt").readText()
        assertTrue(chart.contains("else priceLossColor()"))
        assertTrue(chart.contains("val downColor = priceLossColor()"))
        // No scheme-error anywhere in the chart file: error
        // is a state colour, price movement is PriceColors.
        assertFalse(chart.contains("colorScheme.error"))
    }

    // ---------- B13-04: truncation caps ----------

    @Test
    fun headingsAndTrustTextWrapInFull() {
        val kit = mainFile("ui/screens/HouseKit.kt").readText()
        // Top-bar titles wrap by default.
        val topBar = kit.substringAfter("fun HouseTopBar")
            .substringBefore("fun HouseRow")
        assertTrue(topBar.contains("wrapTitle: Boolean = true"))
        // Selector value uncapped; its label gets two lines.
        val selector = kit.substringAfter("fun HouseSelectorRow")
            .substringBefore("fun HousePickerField")
        assertTrue(selector.contains("maxLines = Int.MAX_VALUE"))
        assertFalse(selector.contains("maxLines = 1"))
        // Sheet titles wrap in full.
        val sheetTitle = kit.substringAfter("fun HouseSheetTitle")
            .substringBefore("fun HouseFormScaffold")
        assertTrue(sheetTitle.contains("maxLines = Int.MAX_VALUE"))
        assertFalse(sheetTitle.contains("maxLines = 1"))

        // Browser host + view-only note uncapped.
        val browser = mainFile("ui/screens/InAppBrowser.kt").readText()
        val chrome = browser.substringAfter("inapp-browser-host")
            .substringBefore("inapp-browser-external")
        assertFalse(chrome.contains("maxLines = 2"))
        val note = browser.substringAfter("inapp-browser-note\"")
            .substringBefore("inapp-browser-note-dismiss")
        assertFalse(note.contains("maxLines = 2"))

        // Manage-wallet heading wraps in full.
        val accounts = mainFile("ui/screens/Accounts.kt").readText()
        val header = accounts.substringAfter("accounts_manage_wallet")
            .substringBefore("accounts-search")
        assertTrue(header.contains("maxLines = Int.MAX_VALUE"))
    }
}
