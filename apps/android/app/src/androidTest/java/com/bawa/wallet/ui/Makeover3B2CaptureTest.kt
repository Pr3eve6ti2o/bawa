package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.ui.screens.BackupContent
import com.bawa.wallet.ui.screens.QuizContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER III B2 doorway captures (test code only): Welcome,
 * Watch (+session/notice), Create intro/concealed/password,
 * Import, Ready, Unlock wrong/recovery (dark). Prefix from
 * instrumentation arg "b2prefix" (after-b2-loop1 / after-b2).
 * Run after pm clear; public test mnemonic/address only.
 * The generated create phrase is NEVER revealed/captured;
 * revealed words + quiz are the harness class below with the
 * public test mnemonic. FLAG_SECURE-safe via captureToImage.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B2CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b2prefix") ?: "after-b2"

    @Test
    fun captureDoorway() {
        val p = prefix()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_500)
        save("$p-welcome.png"); log("OK $p-welcome")

        // §4 Watch entry -> session chrome -> Send notice.
        clickTag("welcome-watch")
        Thread.sleep(1_000)
        save("$p-watch.png"); log("OK $p-watch")
        rule.onNodeWithTag("watch-address")
            .performTextInput("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")
        rule.onNodeWithTag("watch-name").performTextInput("Cold storage")
        clickTag("watch-add")
        Thread.sleep(3_000)
        save("$p-watch-session.png"); log("OK $p-watch-session")
        clickText("Send")
        Thread.sleep(1_500)
        passGate()
        Thread.sleep(1_000)
        save("$p-watch-notice.png"); log("OK $p-watch-notice")
        // Exit watch session via Accounts -> Create or import.
        clickText("Portfolio")
        Thread.sleep(1_500)
        runCatching { clickText("Cold storage") }
        Thread.sleep(1_500)
        if (hasTextNow("Create or import")) {
            clickText("Create or import")
        }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 15_000)
        Thread.sleep(1_000)

        // §2 Create corridor (concealed only, defer at intro).
        clickText("Create new wallet")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-intro"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(1_000)
        save("$p-create.png"); log("OK $p-create")
        clickTag("backup-intro-continue")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-reveal"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(1_000)
        save("$p-create-words.png"); log("OK $p-create-words concealed")
        rule.onNodeWithContentDescription("Back").performClick()
        Thread.sleep(1_500)
        clickTag("backup-intro-defer")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        Thread.sleep(1_000)
        save("$p-create-password.png"); log("OK $p-create-password")
        clickText("Back")
        clickText("Back")
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 10_000)

        // §3 Import (test mnemonic) -> password -> Ready.
        clickText("Import recovery phrase")
        Thread.sleep(1_000)
        save("$p-import.png"); log("OK $p-import")
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        Thread.sleep(500)
        save("$p-import-filled.png"); log("OK $p-import-filled")
        clickText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        save("$p-import-password.png"); log("OK $p-import-password")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[inputs.fetchSemanticsNodes().size - 2].performTextInput(password)
        inputs[inputs.fetchSemanticsNodes().size - 1].performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        Thread.sleep(1_000)
        save("$p-ready.png"); log("OK $p-ready")
        clickTag("ready-skip")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)

        // §6 Unlock light, wrong password, §5 Recovery.
        openSettingsHub()
        clickText("Lock wallet now")
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
        Thread.sleep(1_000)
        save("$p-unlock.png"); log("OK $p-unlock")
        rule.onNode(hasSetTextAction()).performTextInput("wrong-password")
        clickText("Unlock")
        Thread.sleep(2_500)
        save("$p-unlock-wrong.png"); log("OK $p-unlock-wrong")
        clickTag("unlock-forgot")
        Thread.sleep(1_000)
        save("$p-recovery.png"); log("OK $p-recovery")
        clickText("Back to unlock")
        unlockIfNeeded()

        // Dark: Unlock + Recovery + Welcome-adjacent doorway.
        openSettingsHub()
        clickTag("settings-hub-appearance")
        clickText("Dark")
        back()
        clickText("Lock wallet now")
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
        Thread.sleep(1_000)
        save("$p-unlock-dark.png"); log("OK $p-unlock-dark")
        clickTag("unlock-forgot")
        Thread.sleep(1_000)
        save("$p-recovery-dark.png"); log("OK $p-recovery-dark")
        clickText("Back to unlock")
        unlockIfNeeded()
        log("DONE b2")
    }
}

/** Revealed backup words + quiz with the PUBLIC test mnemonic
 *  only (never a generated phrase), phone-size themed host. */
@OptIn(ExperimentalTestApi::class)
class Makeover3B2HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private val words = (List(23) { "abandon" } + "art")

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b2prefix") ?: "after-b2"

    @Test
    fun captureWordsRevealed() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(Spacing.lg)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        BackupContent(words = words, onContinue = {})
                    }
                }
            }
        }
        rule.onNodeWithTag("backup-reveal").performClick()
        Thread.sleep(1_000)
        saveRootCapture(rule, "${prefix()}-create-words-revealed.png")
        rule.onNodeWithTag("backup-hide").performClick()
    }

    @Test
    fun captureQuiz() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(Spacing.lg)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        QuizContent(words = words, onPassed = {}, onBack = {})
                    }
                }
            }
        }
        Thread.sleep(1_000)
        saveRootCapture(rule, "${prefix()}-create-quiz.png")
    }
}
