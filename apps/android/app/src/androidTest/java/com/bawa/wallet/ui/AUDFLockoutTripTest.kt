package com.bawa.wallet.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * AUDF-D verification (AUD-097), part 1 of 2: the unlock
 * lockout trip. Imports the test wallet, locks it, then makes
 * five wrong-password attempts. The fifth must show the B16
 * lockout copy, switch the button to its Paused state, and —
 * the AUD-097 fix itself — persist the lockout in prefs
 * (unlock_lockout_until in the future, counter reset), where
 * AUDFLockoutPersistTest finds it still holding after the
 * driver force-stops and relaunches the app between the two
 * classes. Run the pair back-to-back with NO pm clear between.
 */
@OptIn(ExperimentalTestApi::class)
class AUDFLockoutTripTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    @Test
    fun fiveWrongPasswordsTripAPersistedLockout() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)

        // Lock the wallet from the Settings hub.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Lock wallet now"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Lock wallet now"))
        rule.onNodeWithText("Lock wallet now").performClick()
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 10_000)

        // Attempts 1..4: the counter copy advances; no pause yet.
        for (n in 1..4) {
            rule.onNode(hasSetTextAction()).performTextInput("wrong-password-$n")
            rule.onNodeWithText("Unlock").performClick()
            rule.waitUntilExactlyOneExists(
                hasText("($n of 5 attempts before a short pause)", substring = true), 15_000,
            )
        }
        // Attempt 5 trips the lockout.
        rule.onNode(hasSetTextAction()).performTextInput("wrong-password-5")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("Too many wrong passwords. Wait 30 seconds and try again."), 15_000,
        )
        rule.waitUntilExactlyOneExists(hasText("Paused —", substring = true), 10_000)

        // The AUD-097 record: persisted, not screen state.
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("wallet-settings", Context.MODE_PRIVATE)
        val until = prefs.getLong("unlock_lockout_until", 0L)
        assertTrue(
            "lockout must persist ~30 s into the future, was $until",
            until > System.currentTimeMillis() + 10_000L,
        )
        assertEquals(0, prefs.getInt("unlock_failures", -1))
    }
}
