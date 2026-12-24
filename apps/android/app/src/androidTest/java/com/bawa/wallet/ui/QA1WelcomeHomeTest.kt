package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA pass: Welcome/onboarding, Home light+dark, Unlock, Settings hub dark. */
@OptIn(ExperimentalTestApi::class)
class QA1WelcomeHomeTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA1WelcomeHomeTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun welcomeHomeUnlockDarkJourney() {
        // Welcome (fresh install state).
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        qaSleep(2_500)
        qaSave(rule, "qa-01-welcome.png")

        // Create path: backup intro step.
        rule.onNodeWithText("Create new wallet").performClick()
        qaSleep(1_500)
        qaSave(rule, "qa-02-onboarding-create-intro.png")
        qaRunCatching("QA1WelcomeHomeTest.kt:42") {
            rule.onNodeWithTag("backup-intro-continue").performClick()
            qaSleep(1_500)
            qaSave(rule, "qa-03-onboarding-backup.png")
        }
        // Walk back to Welcome via the create flow's own
        // in-app "Back" buttons (a system back at the
        // flow's root exits the app instead).
        repeat(3) {
            val onWelcome = runCatching {
                rule.onAllNodesWithText("Create new wallet").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(true)
            if (onWelcome) return@repeat
            qaRunCatching("QA1WelcomeHomeTest.kt:55") { qaTapText(rule, "Back") }
        }

        // Import the test wallet -> Home (light).
        qaImport(rule)
        qaSave(rule, "qa-04-home-light.png")

        // Lock from the Settings hub -> Unlock screen.
        qaTapNav(rule, "Settings")
        qaRunCatching("QA1WelcomeHomeTest.kt:64") {
            rule.onNodeWithText("Lock wallet now").performScrollTo()
            rule.onNodeWithText("Lock wallet now").performClick()
        }
        qaSleep(1_500)
        qaSave(rule, "qa-05-unlock.png")
        qaUnlockIfLocked(rule)

        // Dark theme: hub + home.
        qaTapNav(rule, "Settings")
        qaOpenSettingsSub(rule, "settings-hub-appearance")
        qaRunCatching("QA1WelcomeHomeTest.kt:75") {
            rule.onNodeWithText("Appearance: System").performClick()
            qaSleep(600)
            rule.onNodeWithText("Dark").performClick()
        }
        qaSleep(1_000)
        // Return to the hub via the in-app back only; a
        // blind system back here can land on the tab root
        // and exit the app (observed in run 3).
        qaTapInAppBack(rule)
        qaSleep(800)
        qaRunCatching("QA1WelcomeHomeTest.kt:86") { qaSave(rule, "qa-06-settings-hub-dark.png") }
        qaRunCatching("QA1WelcomeHomeTest.kt:87") {
            qaTapNav(rule, "Portfolio")
            qaSleep(2_000)
            qaSave(rule, "qa-07-home-dark.png")
        }

        // Restore System theme for cleanliness.
        qaTapNav(rule, "Settings")
        qaOpenSettingsSub(rule, "settings-hub-appearance")
        qaRunCatching("QA1WelcomeHomeTest.kt:96") {
            rule.onNodeWithText("Appearance: Dark").performClick()
            qaSleep(600)
            rule.onNodeWithText("System").performClick()
        }
    }
}
