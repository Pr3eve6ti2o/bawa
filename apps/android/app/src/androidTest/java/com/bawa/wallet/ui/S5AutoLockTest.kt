package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * S5 evidence: the real app, test wallet imported.
 *
 *  1. Settings → Auto-lock → "Immediately": the confirmation
 *     message shows, the picker reads "Immediately", and the
 *     persisted pref is exactly 0.
 *  2. Backgrounding the activity (scenario → CREATED, which runs
 *     onStop) and returning does NOT lock yet — the running
 *     session keeps the timer it was armed with; the new choice
 *     applies at next unlock, as the message says.
 *  3. "Lock wallet now" → unlock with the password: the session
 *     is now armed with 0. Foreground use for several seconds
 *     does NOT lock (a zero-length countdown would).
 *  4. Backgrounding again and returning lands on the unlock
 *     screen ("Welcome back") — the S5 behaviour itself.
 *
 * The backgrounding is done via the activity lifecycle rather
 * than UiDevice Home/relaunch: deterministic in the harness and
 * it exercises the same onStop signal a real Home press sends.
 */
@OptIn(ExperimentalTestApi::class)
class S5AutoLockTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    /** Stop (onStop) then resume the activity, as a Home press + return would. */
    private fun backgroundAndReturn() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test
    fun immediatelyLocksOnBackgroundAfterNextUnlock() {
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

        // 1. Select "Immediately" in the Auto-lock picker (scrolled
        // into view first — the S1 off-screen-tap lesson).
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // the picker lives in the hub's Security & privacy sub-screen.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Lock after inactivity", substring = true), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Lock after inactivity", substring = true))
        rule.onNodeWithText("Lock after inactivity: 2 minutes").performClick()
        rule.onNodeWithText("Immediately").performClick()

        rule.waitUntilExactlyOneExists(hasText("Auto-lock set to Immediately", substring = true), 10_000)
        rule.onNodeWithText("Lock after inactivity: Immediately").assertExists()
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("wallet-settings", Context.MODE_PRIVATE)
        assertEquals(0, prefs.getInt("autolock_minutes", -1))
        save("s5-settings-immediately.png")

        // 2. The running session keeps its 2-minute timer:
        // backgrounding now must not lock.
        backgroundAndReturn()
        rule.onNodeWithText("Lock after inactivity: Immediately").assertExists()

        // 3. Lock and re-unlock: the new session is armed with 0.
        // (DU-4: "Lock wallet now" sits on the hub, one Back up
        // from the sub-screen this step is on.)
        rule.onNodeWithText("← Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Lock wallet now"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Lock wallet now"))
        rule.onNodeWithText("Lock wallet now").performClick()
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(20_000)

        // Foreground use must not lock under "Immediately" (a
        // zero-length countdown would have locked within ~2 s,
        // when the gate watcher polls).
        Thread.sleep(4_000)
        rule.homeTotalNode().assertExists()

        // 4. Backgrounding now locks: returning lands on unlock.
        backgroundAndReturn()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty())
        save("s5-locked-after-background.png")
    }
}
