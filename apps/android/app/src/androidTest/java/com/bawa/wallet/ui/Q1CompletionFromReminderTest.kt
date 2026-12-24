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
class Q1CompletionFromReminderTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun completionFromTheReminderRoute() {
        deferredCreate(rule)
        // The reminder's action routes through the shipped
        // focus mechanism to Security & privacy, where the
        // completion flow lives.
        Thread.sleep(1_000)
        rule.waitForIdle()
        rule.onNodeWithTag("backup-reminder-action").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("backup-status-line"), 15_000)
        completeBackupFromSecurity(rule, "q1-complete")
        // The record is VERIFIED: Home shows no reminder.
        tapNav(rule, "Portfolio")
        rule.waitForHomeTotal(15_000)
        Thread.sleep(1_500)
        assertTrue(
            "a verified backup must leave no reminder",
            rule.onAllNodesWithTag("backup-reminder").fetchSemanticsNodes().isEmpty(),
        )
    }
}
