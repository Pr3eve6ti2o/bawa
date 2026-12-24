package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * GP-C verification, cold-start leg (gap pass GP-1, §3.2).
 * Runner protocol (the AUDF lockout-pair pattern): this
 * class runs immediately after
 * GPWatchEntryTest.watchEntryAdmitsVaultLessSessionAndRoutesBack,
 * with NO pm clear between, and the driver force-stops the
 * app before this class launches — process death, then a
 * fresh process. Watch accounts persist; no vault exists.
 * The fresh process must open IN the watch session: no
 * doorway, no unlock demand. Removing the last watched
 * account then ends the session at the doorway.
 */
@OptIn(ExperimentalTestApi::class)
class GPWatchColdStartTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun coldStartReadmitsWatchSessionAndRemovalEndsIt() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse(
            "vault must not exist for this leg",
            File(ctx.filesDir, "vault.json").exists(),
        )

        // Re-admitted straight into the watch session.
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 30_000)
        assertEquals(
            0,
            rule.onAllNodesWithText("Create new wallet").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().size,
        )

        // Remove the only watched account: the session
        // ends at the doorway.
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasText("Remove"), 20_000)
        rule.onNodeWithText("Remove").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithTag("welcome-watch").assertExists()
    }
}
