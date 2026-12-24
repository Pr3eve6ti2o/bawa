package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B1 money-path pins (Home §7, Send §9,
 * Receive §11, Swap §13, Token §8): composition mechanisms
 * so the F0 clutter cannot relapse. Safety gates, tags and
 * strings are unchanged; these assert presentation only.
 */
class Makeover4B1Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun homeHeroPanelAndActionRow() {
        val home = read("ui/screens/Portfolio.kt")
        // Anatomy steer: flat ground, centred balance,
        // money action row (no gradient hero card).
        assertTrue(home.contains("Anatomy (reference home)"))
        assertTrue(home.contains("\"home-actions\""))
        assertTrue(home.contains("\"home-action-send\""))
        assertTrue(home.contains("\"home-action-receive\""))
        assertTrue(home.contains("\"home-action-swap\""))
        assertTrue(home.contains("\"home-action-more\"")) // Makeover V: Scan moved to More
        // Empty state no longer repeats Receive.
        assertFalse(home.contains("\"home-empty-receive\""))
        // Sort/search/add share the segment row.
        assertTrue(home.contains("contentDescription = stringResource(R.string.common_add_token)"))
    }

    @Test fun approvalsChipIsCautionNotPink() {
        val kit = read("ui/screens/HouseKit.kt")
        val chip = kit.substringAfter("fun HouseStatusChip")
            .substringBefore("fun HouseChipRow")
        assertFalse(chip.contains("errorContainer"))
        // Anatomy loop 3: grey banner panel, warning
        // icon+words carry caution (not beige/pink).
        assertTrue(chip.contains("grey banner panel"))
        assertTrue(chip.contains("warningColor()"))
        // Anatomy steer: wide grey pill, ink glyph.
        val action = kit.substringAfter("fun HouseQuickAction")
            .substringBefore("// ---------------------------------------------------------------- strip")
        assertTrue(action.contains("colorScheme.surfaceVariant"))
        assertTrue(action.contains("colorScheme.onSurface"))
        assertFalse(action.contains("TokenActionDiscPolicy.disc"))
    }

    @Test fun sendSelectorSymbolOnceAndFeeChip() {
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("value = asset?.let")) // RETEST10H VA-19 one-line hierarchy
        assertFalse(send.contains("\"${'$'}{it.symbol} · ${'$'}{it.balanceText}\""))
        assertTrue(send.contains("\"send-fee-line\""))
        val keypad = read("ui/screens/AmountKeypad.kt")
        // Flat keys: no shadow tiles outweighing the amount.
        assertFalse(keypad.contains("shadowElevation"))
        assertTrue(keypad.contains("Color.Transparent"))
    }

    @Test fun receiveSelectorTitleOnlyAndShareBesideCopy() {
        val receive = read("ui/screens/Receive.kt")
        assertTrue(receive.contains("ReceiveSelectorSheet")) // RETEST10H VA-21 sheet picker
        assertFalse(receive.contains("\"Send on ${'$'}{chain.name} only\""))
        // Copy + Share one row; QR renderer untouched.
        assertTrue(receive.contains("\"receive-copy\""))
        assertTrue(receive.contains("\"receive-share\""))
        assertTrue(receive.contains("HouseQr("))
        // Step 4 round 2: same shipped 256dp, named token.
        assertTrue(receive.contains("Modifier.size(SizeTokens.QrDisplay)"))
    }

    @Test fun swapPanelsFilledAndFigureNotDuplicated() {
        val swap = read("ui/screens/Swap.kt")
        val panel = swap.substringAfter("private fun SwapPanel")
            .substringBefore("private fun SwapSelectorRow")
        assertFalse(panel.contains("BorderStroke"))
        assertTrue(swap.contains(".substringBeforeLast(' ')"))
        assertTrue(swap.contains("\"swap-flip\""))
        assertTrue(swap.contains("\"swap-slippage-row\""))
    }

    @Test fun tokenPositionFilledPanel() {
        val home = read("ui/screens/Portfolio.kt")
        val token = home.substringAfter("fun AssetDetailContent")
        assertTrue(token.contains("position is a filled panel"))
        assertFalse(
            token.substringBefore("item {")
                .contains("BorderStroke(SizeTokens.Hairline"),
        )
    }
}
