package com.bawa.wallet.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Q1 (Bawa, 7 Dec 2026) verification drives — written
 * for the VM verification run, per branches/
 * Q1-postponed-backup.md's list:
 *  - the deferred onboarding end-to-end (defer at
 *    BACKUP_INTRO, no quiz walked, usable vault, GENTLE
 *    reminder on Home, POSTPONED line in Settings);
 *  - the reminder ladder (per-appearance dismissal, FIRM
 *    at the dismissal limit, URGENT on a seeded 8-day-old
 *    postponement);
 *  - completion from the reminder route and from
 *    Settings directly (password stage -> shipped backup
 *    -> shipped quiz -> payload flips to VERIFIED).
 * Classes run one per process with a pm clear between.
 */


// F5 (DL-209): split from Q1DeferredBackupTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

@OptIn(ExperimentalTestApi::class)
class Q1ReminderLadderTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun bannerPresent(): Boolean =
        rule.onAllNodesWithTag("backup-reminder").fetchSemanticsNodes().isNotEmpty()

    private fun leaveAndReturn() {
        tapNav(rule, "Send")
        tapNav(rule, "Portfolio")
        rule.waitForHomeTotal(15_000)
    }

    @Test
    fun ladderDismissFirmUrgent() {
        deferredCreate(rule)
        // GENTLE: dismiss hides the banner for this
        // appearance only; it returns at the next one.
        // (The banner lives in the header region — no
        // scroll-semantics parent — so the clicks are
        // direct; performScrollTo throws there.)
        repeat(2) {
            rule.waitUntil(10_000) { bannerPresent() }
            Thread.sleep(1_000)
            rule.waitForIdle()
            rule.onNodeWithTag("backup-reminder-dismiss").performClick()
            rule.waitUntil(10_000) { !bannerPresent() }
            leaveAndReturn()
        }
        // The third dismissal reaches the limit: the rung
        // turns FIRM in place — the banner STAYS and its
        // dismissal affordance is gone (the policy's own
        // arithmetic: at FIRM the banner is not
        // dismissible, so the tap that reaches the limit
        // leaves it up, buttonless).
        rule.waitUntil(10_000) { bannerPresent() }
        Thread.sleep(1_000)
        rule.waitForIdle()
        rule.onNodeWithTag("backup-reminder-dismiss").performClick()
        rule.waitForIdle()
        Thread.sleep(1_000)
        assertTrue("the firm banner must stay", bannerPresent())
        assertTrue(
            "the firm rung must not offer a dismissal",
            rule.onAllNodesWithTag("backup-reminder-dismiss")
                .fetchSemanticsNodes().isEmpty(),
        )
        q1SaveCapture(rule, "q1-home-firm.png")

        // Seed the deferral instant 8 days back (the
        // branch file's prescribed seeding): URGENT.
        val prefs = rule.activity.getSharedPreferences(
            "wallet-settings", Context.MODE_PRIVATE,
        )
        prefs.edit()
            .putLong(
                BackupReminderPolicy.KEY_DEFERRED_AT_MS,
                System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000,
            )
            .apply()
        leaveAndReturn()
        rule.waitUntil(10_000) { bannerPresent() }
        rule.onNodeWithText(BackupReminderPolicy.URGENT_LINE).assertExists()
        q1SaveCapture(rule, "q1-home-urgent.png")
    }
}
