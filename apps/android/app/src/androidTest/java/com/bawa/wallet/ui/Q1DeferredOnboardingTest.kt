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
import androidx.compose.ui.test.hasText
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
class Q1DeferredOnboardingTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun deferredCreateEndToEnd() {
        deferredCreate(rule, introCapture = "q1-backup-intro-defer.png")
        // GENTLE: the dismissal affordance is present.
        rule.onNodeWithTag("backup-reminder-dismiss").assertExists()
        q1SaveCapture(rule, "q1-home-gentle.png")
        // The vault is usable: balances load against the
        // derived account (the ETH row is published).
        assertTrue(
            "portfolio rows never published",
            rule.onAllNodesWithText("Ethereum").fetchSemanticsNodes().isNotEmpty(),
        )
        // The payload record reads DEFERRED, proven by its
        // one observable surface: the POSTPONED line,
        // verbatim, in the Backup section.
        openSecurity(rule)
        rule.onNodeWithTag("backup-status-line").performScrollTo()
        rule.onNodeWithText(BackupStatusPolicy.POSTPONED_LINE).assertExists()
        q1SaveCapture(rule, "q1-settings-postponed.png")
    }
}
