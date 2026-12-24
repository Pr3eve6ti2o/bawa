package com.bawa.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.bawa.wallet.ui.screens.QuizContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER IV B2 doorway captures (test code only): Unlock,
 * Welcome, Create (intro / concealed words / password),
 * Import (empty / partial / filled / password), Watch
 * (entry / filled / session / notice), Ready, Recovery.
 * Prefix + suffix from instrumentation args (before-b2 /
 * after-b2-loop1 / after-b2, suffix "" or "-dark"); dark runs
 * use emulator night mode after pm clear. Public test
 * mnemonic/address only. The generated create phrase is
 * NEVER revealed or captured; quiz is the harness class
 * below, initial state only, no answer picked.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B2CaptureTest : Makeover3CaptureBase() {

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    private fun shot(name: String) {
        val p = arg("prefix", "after-b2")
        val s = arg("suffix", "").let { if (it == "light") "" else it }
        Thread.sleep(1_000)
        save("$p-$name$s.png")
        log("OK $p-$name$s")
    }

    @Test
    fun captureDoorway() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_500)
        shot("welcome")

        // Watch entry -> filled -> session -> Send notice.
        clickTag("welcome-watch")
        shot("watch")
        rule.onNodeWithTag("watch-address")
            .performTextInput("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")
        rule.onNodeWithTag("watch-name").performTextInput("Cold storage")
        shot("watch-filled")
        clickTag("watch-add")
        Thread.sleep(3_000)
        shot("watch-session")
        clickText("Send")
        Thread.sleep(1_500)
        passGate()
        shot("watch-notice")
        clickText("Portfolio")
        Thread.sleep(1_500)
        runCatching { clickText("Cold storage") }
        Thread.sleep(1_500)
        if (hasTextNow("Create or import")) clickText("Create or import")
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 15_000)

        // Create corridor: intro, concealed words, defer to
        // password. Phrase never revealed.
        clickText("Create new wallet")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-intro"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        shot("create")
        clickTag("backup-intro-continue")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-reveal"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        shot("create-words")
        rule.onNodeWithContentDescription("Back").performClick()
        Thread.sleep(1_500)
        clickTag("backup-intro-defer")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        shot("create-password")
        clickText("Back")
        clickText("Back")
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 10_000)

        // Import: empty, partial count, filled, password,
        // Ready, then Unlock + wrong + Recovery.
        clickText("Import recovery phrase")
        shot("import")
        rule.onNode(hasSetTextAction()).performTextInput("abandon abandon")
        shot("import-partial")
        rule.onNode(hasSetTextAction()).performTextReplacement(mnemonic)
        shot("import-filled")
        clickText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        shot("import-password")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[inputs.fetchSemanticsNodes().size - 2].performTextInput(password)
        inputs[inputs.fetchSemanticsNodes().size - 1].performTextInput(password)
        shot("password-filled")
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        shot("ready")
        clickTag("ready-skip")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
        openSettingsHub()
        clickText("Lock wallet now")
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
        shot("unlock")
        rule.onNode(hasSetTextAction()).performTextInput("wrong-password")
        clickText("Unlock")
        Thread.sleep(2_500)
        shot("unlock-wrong")
        clickTag("unlock-forgot")
        shot("recovery")
        clickText("Back to unlock")
        unlockIfNeeded()
        log("DONE ${arg("prefix", "after-b2")}")
    }
}

/** Quiz initial state with the PUBLIC test mnemonic only;
 *  no chip is picked, so no answer is captured. */
@OptIn(ExperimentalTestApi::class)
class Makeover4B2QuizCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureQuiz() {
        val args = androidx.test.platform.app.InstrumentationRegistry
            .getArguments()
        val prefix = args.getString("prefix") ?: "after-b2"
        val suffix = (args.getString("suffix") ?: "").let { if (it == "light") "" else it }
        val words = List(23) { "abandon" } + "art"
        rule.setContent {
            BawaWalletTheme(darkTheme = suffix == "-dark") {
                Surface(
                    modifier = Modifier.fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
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
        saveRootCapture(rule, "$prefix-create-quiz$suffix.png")
    }
}
