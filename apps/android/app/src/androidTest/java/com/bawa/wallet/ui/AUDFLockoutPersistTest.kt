package com.bawa.wallet.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * AUDF-D verification (AUD-097), part 2 of 2: after
 * AUDFLockoutTripTest trips the lockout, the driver
 * force-stops the app (process death — the exact reset the
 * old remember-state code allowed) and this class relaunches
 * it. The Unlock screen must open already paused: the Paused
 * button state present and disabled, seeded from the
 * persisted lockout. Must run immediately after part 1, with
 * NO pm clear between the classes.
 */
@OptIn(ExperimentalTestApi::class)
class AUDFLockoutPersistTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun lockoutSurvivesProcessDeath() {
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 20_000)
        rule.waitUntilExactlyOneExists(hasText("Paused —", substring = true), 10_000)
        rule.onNodeWithText("Paused —", substring = true).assertIsNotEnabled()

        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("wallet-settings", Context.MODE_PRIVATE)
        assertTrue(
            "persisted lockout must still be in the future after relaunch",
            prefs.getLong("unlock_lockout_until", 0L) > System.currentTimeMillis(),
        )
    }
}
