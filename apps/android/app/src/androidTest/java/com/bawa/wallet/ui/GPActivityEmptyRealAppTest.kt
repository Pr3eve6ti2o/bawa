package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * GP-A verification, real-app leg (gap pass GP-3, §3.23):
 * a watch-only session for a never-used address (admitted
 * via GP-C's Welcome entry) has genuinely empty activity
 * on every chain — the Activity empty scene must render
 * its Receive action, and tapping it must land on the
 * Receive tab (the AppRoot wiring of ActivityScreen's
 * onReceive). Runner protocol: pm clear before the class.
 */
@OptIn(ExperimentalTestApi::class)
class GPActivityEmptyRealAppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val freshAddress = "0xc8184e460d84101f419627b89e403d50c185a2b1"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    @Test
    fun activityEmptyReceiveLandsOnReceiveTab() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithTag("welcome-watch").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 15_000)
        rule.onNodeWithTag("watch-address").performTextInput(freshAddress)
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 30_000)

        tapNav("Activity")
        rule.waitUntilExactlyOneExists(hasTestTag("activity-empty-receive"), 90_000)
        save("gp-activity-empty-realapp.png")
        rule.onNodeWithTag("activity-empty-receive").performClick()
        // The Receive tab opens on its asset list (the copy
        // button lives one tap deeper, on the asset's own
        // receive screen) — the list's search field is the
        // landing proof (first-run fix: receive-copy never
        // renders at tab level).
        rule.waitUntilExactlyOneExists(hasTestTag("receive-search"), 20_000)
        save("gp-activity-empty-receive-landed.png")
    }
}
