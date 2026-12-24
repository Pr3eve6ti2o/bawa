package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave7 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * finer-details fixes in sections no sibling wave owns —
 * risk note strength, pull disc species, swipe label room,
 * poisoning expander, swap-picker columns/chip/list cap,
 * non-EVM disc/jetton/signature, Solana row species,
 * approvals figure role, contact row semantics.
 * Homepage anatomy and frozen four untouched.
 * Visual proof: Wave7CaptureTest PNGs connect3h/shots/wave7-*.
 */
class Wave7VisualTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String =
        File(root(), rel).readText()

    @Test
    fun riskNoteDisclosureStrength() {
        val s = read("ui/screens/RiskComponents.kt")
        assertTrue(s.contains("a safety note is a disclosure"))
        assertFalse(s.contains("bodySmall"))
        assertFalse(s.contains("onSurfaceVariant"))
    }

    @Test
    fun pullDiscOneSpecies() {
        val s = read("ui/screens/PullToRefresh.kt")
        assertFalse(s.contains("size(40.dp)"))
        assertTrue(s.split("size(SizeTokens.IconDisc)").size - 1 == 2)
        assertTrue(s.contains("size(SizeTokens.IconGlyph)"))
    }

    @Test
    fun swipeLabelThumbSideReserveOnly() {
        val s = read("ui/screens/SwipeConfirm.kt")
        assertTrue(s.contains("start = com.bawa.wallet.ui.theme.SizeTokens.ThumbRowHeight"))
        assertFalse(s.contains("padding(horizontal = com.bawa.wallet.ui.theme.SizeTokens.ThumbRowHeight)"))
    }

    @Test
    fun poisoningExpanderCentredHeading() {
        val s = read("ui/screens/PoisoningTakeover.kt")
        assertTrue(s.contains("centre the label in its 48dp target"))
        assertTrue(s.contains("modifier = Modifier.semantics { heading() }"))
    }

    @Test
    fun swapPickerColumnsChipAndListCap() {
        val s = read("ui/screens/SwapPickerSheet.kt")
        // Wave12: 0.82f figure column for short symbols;
        // long symbols stack the figure (last-letter fix).
        assertTrue(s.contains("Modifier.weight(0.82f)"))
        assertTrue(s.contains("longSymbol"))
        assertTrue(s.contains("bodyMedium.asFigures()"))
        assertTrue(s.contains("tone = ChipTone.WARNING"))
        assertFalse(s.contains("typography.labelSmall"))
        assertTrue(s.contains("screenHeightDp * 0.55f"))
        assertTrue(s.contains("titleMedium.asMono()"))
    }

    @Test
    fun nonEvmDiscJettonSignatureSpecies() {
        val s = read("ui/screens/NonEvmHistory.kt")
        assertTrue(s.contains("identity disc species is 40dp"))
        assertTrue(s.contains("subtitleStrong = true"))
        assertTrue(s.contains("bodyMedium.asMono()"))
    }

    @Test
    fun solanaRowSpecies() {
        val s = read("ui/screens/SolanaExtras.kt")
        assertTrue(s.contains("held balance is a figure"))
        assertTrue(s.contains("solana_not_available_yet"))
        assertTrue(s.contains("tone = ChipTone.NEUTRAL"))
        assertTrue(s.contains("a truncated voter says so"))
        assertTrue(s.contains("a count note is metadata"))
    }

    @Test
    fun approvalsFigureRoleAndCaveatGap() {
        val s = read("ui/screens/Approvals.kt")
        assertTrue(s.contains("titleMedium.asFigures()"))
        assertTrue(s.contains("caveats.forEachIndexed"))
    }

    @Test
    fun contactRowOneNode() {
        val s = read("ui/screens/Contacts.kt")
        assertTrue(s.contains("one TalkBack node per row"))
        assertTrue(s.contains("semantics(mergeDescendants = true)"))
    }
}
