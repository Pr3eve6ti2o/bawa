package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fix-all close-out regressions (live residuals from
 * fixall/findings/vm-build.md):
 * - BH-004: NonEvm recipient draft + SOL-swap takeover
 *   state lost across lock.
 * - BH-002: XRP form accepted "0xF278" at entry with no
 *   invalid message (amount-gated diagnosis).
 * Behaviour where the logic is pure; source pins where
 * the fix is Compose wiring that only a device renders.
 */
class FixAllCloseOutTest {

    private fun src(relative: String): String {
        val f = listOf(
            File("app/src/main/java/com/bawa/wallet/$relative"),
            File("src/main/java/com/bawa/wallet/$relative"),
        ).first { it.exists() }
        return f.readText()
    }

    // ---------- BH-002: foreign shape diagnosed at entry ----------

    @Test
    fun xrpFormFlagsEvmShapeAtEntry() {
        assertTrue(
            RecipientShapePolicy.nonEvmClearlyInvalid("XRP", "0xF278"),
        )
        assertTrue(
            RecipientShapePolicy.nonEvmClearlyInvalid(
                "XRP",
                "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            ),
        )
        assertTrue(
            RecipientShapePolicy.nonEvmClearlyInvalid("SOL", "0xF278"),
        )
        assertTrue(
            RecipientShapePolicy.nonEvmClearlyInvalid("BTC", "0XF278"),
        )
    }

    @Test
    fun ownShapePartialIsNotScoldedMidTyping() {
        // Plausible partials of the family's own shape stay
        // "not yet" — the amount-gated check is the backstop.
        assertFalse(
            RecipientShapePolicy.nonEvmClearlyInvalid("XRP", "r"),
        )
        assertFalse(
            RecipientShapePolicy.nonEvmClearlyInvalid("XRP", "rEb8TK3g"),
        )
        assertFalse(
            RecipientShapePolicy.nonEvmClearlyInvalid("SOL", "7xKz"),
        )
        assertFalse(RecipientShapePolicy.nonEvmClearlyInvalid("XRP", ""))
        assertFalse(RecipientShapePolicy.nonEvmClearlyInvalid("XRP", "  "))
    }

    @Test
    fun zeroXNativeFamiliesAreExempt() {
        // Sui/Aptos addresses ARE 0x hex — never foreign there.
        assertFalse(
            RecipientShapePolicy.nonEvmClearlyInvalid("SUI", "0xF278"),
        )
        assertFalse(
            RecipientShapePolicy.nonEvmClearlyInvalid("APT", "0xF278"),
        )
    }

    @Test
    fun interiorSpaceIsClearlyInvalidEverywhere() {
        assertTrue(
            RecipientShapePolicy.nonEvmClearlyInvalid("XRP", "rEb8 TK3g"),
        )
        assertTrue(
            RecipientShapePolicy.nonEvmClearlyInvalid("SUI", "0xF2 78"),
        )
    }

    @Test
    fun xrpInlineDiagnosisIsNotAmountGated() {
        val nonEvm = src("ui/screens/NonEvm.kt")
        assertTrue(
            "XRP inline invalid text reads the entry policy",
            nonEvm.contains(
                ".nonEvmClearlyInvalid(item.kind, to) ||",
            ),
        )
        // Every non-EVM form's CTA names the foreign shape
        // at entry (13 forms), not only after an amount.
        assertEquals(
            13,
            nonEvm.split("recipientInvalid = com.bawa.wallet.ui" +
                ".RecipientShapePolicy").size - 1,
        )
    }

    // ---------- BH-004: non-EVM draft across lock ----------

    @Test
    fun everyNonEvmFormSeedsAndWritesBackTheDraft() {
        val nonEvm = src("ui/screens/NonEvm.kt")
        assertEquals(
            13,
            nonEvm.split("vm.preservedNonEvmRecipientFor(item)").size - 1,
        )
        assertEquals(
            13,
            nonEvm.split("vm.preservedNonEvmAmountFor(item)").size - 1,
        )
        assertEquals(
            13,
            nonEvm.split("vm.preserveNonEvmDraft(item, to, amount)")
                .size - 1,
        )
        // A locked scanned import never writes the draft.
        assertTrue(nonEvm.contains("if (!lockActive) vm.preserveNonEvmDraft"))
    }

    @Test
    fun draftIsKeyedInMemoryOnlyAndClearedOnAccountSwitch() {
        val vm = src("ui/WalletViewModel.kt")
        assertTrue(vm.contains("var preservedNonEvmRecipient"))
        assertTrue(vm.contains("fun preservedNonEvmRecipientFor"))
        assertTrue(
            "keyed to one identity",
            vm.contains("preservedNonEvmDraftKey == nonEvmDraftKey(item)"),
        )
        // Cleared with the other drafts on account switch.
        assertTrue(vm.contains("preservedNonEvmDraftKey = null"))
        assertTrue(vm.contains("preservedNonEvmSwapKey = null"))
        // In-memory only: no prefs/disk write of the draft.
        assertFalse(
            vm.contains("putString(\"preservedNonEvm"),
        )
    }

    // ---------- BH-004: takeover state across lock ----------

    @Test
    fun solSwapTakeoverRestoresAndBackClears() {
        val swap = src("ui/screens/Swap.kt")
        assertTrue(swap.contains("vm.preservedNonEvmSwapKey"))
        assertTrue(
            "restore reads the in-memory key when entries land",
            swap.contains("val key = vm.preservedNonEvmSwapKey"),
        )
        // Deliberate Back/close clears it (header + both
        // sections) so the chosen EVM surface stands.
        assertEquals(
            3,
            swap.split("vm.preservedNonEvmSwapKey = null").size - 1,
        )
        // Picker pick records it.
        assertTrue(
            swap.contains(
                "it?.let { entry -> vm.nonEvmDraftKey(entry) }",
            ),
        )
    }

    @Test
    fun nonEvmSendTakeoverRestoresAndBackClears() {
        val send = src("ui/screens/Send.kt")
        assertTrue(send.contains("val key = vm.preservedNonEvmSendKey"))
        assertTrue(send.contains("vm.preservedNonEvmSendKey = null"))
    }

    @Test
    fun solSwapPairAndAmountDraftRestoredQuoteNever() {
        val sol = src("ui/screens/SolanaExtras.kt")
        assertTrue(sol.contains("vm.preservedSolSwapAmount"))
        assertTrue(sol.contains("vm.preservedSolSwapFromMint"))
        assertTrue(sol.contains("vm.preservedSolSwapToMint"))
        // Quote/prepared still start empty on every entry.
        assertTrue(
            sol.contains(
                "var quote by remember " +
                    "{ mutableStateOf<JupiterClient.Quote?>(null) }",
            ),
        )
    }
}
