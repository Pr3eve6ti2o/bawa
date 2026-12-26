package com.bawa.wallet.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Bawa 14 Dec 2026: Set a password carries no icon/
 * mascot graphic and no "Extra word (advanced)". The
 * extra word stays on Import so existing passphrase
 * wallets still restore; engine/vault support untouched.
 */
class PasswordSectionTest {

    private fun onboarding(): String {
        val candidates = listOf(
            File("app/src/main/java/com/bawa/wallet/ui/screens/Onboarding.kt"),
            File("src/main/java/com/bawa/wallet/ui/screens/Onboarding.kt"),
        )
        return candidates.first { it.isFile }.readText()
    }

    @Test
    fun passwordStageHasNoExtraWordAndNoMascot() {
        val src = onboarding()
        val passwordStage = src.substringAfter("            OnboardStage.PASSWORD -> {")
            .substringBefore("            OnboardStage.READY -> {")
        assertFalse(passwordStage.contains("ExtraWordSection"))
        assertTrue(passwordStage.contains("passphrase = if (createPath) \"\" else PassphrasePolicy.normalizeNfkd(extraWord)"))
        val setup = src.substringAfter("private fun PasswordSetup")
            .substringBefore("fun WordGrid")
        assertFalse(setup.contains("Mascot("))
        assertTrue(setup.contains("R.string.onboarding_set_a_password"))
    }

    @Test
    fun importStageKeepsExtraWord() {
        val src = onboarding()
        val importStage = src.substringAfter("            OnboardStage.IMPORT -> {")
            .substringBefore("            OnboardStage.PASSWORD -> {")
        assertTrue(importStage.contains("ExtraWordSection"))
        assertTrue(importStage.contains("PassphrasePolicy.IMPORT_LINE"))
    }
}
