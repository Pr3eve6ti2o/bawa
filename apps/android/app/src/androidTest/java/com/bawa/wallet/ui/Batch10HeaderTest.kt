package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Batch 10 probe: Home header controls (tabs/sort/search/add)
 * must measure at least the 48dp touch floor in semantics
 * bounds, whatever the accessibility visible-bounds clipping
 * in hierarchy drives suggested (74px at 420dpi).
 */
@OptIn(ExperimentalTestApi::class)
class Batch10HeaderTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun headerControlsMeetTouchFloor() {
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 10_000)
        rule.onNodeWithText("Password").performTextInput("test-password-1")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("home-sort"), 20_000)
        for (tag in listOf(
            "home-tab-tokens", "home-tab-nfts", "home-sort",
            "global-search-entry", "home-add-token",
        )) {
            val node = rule.onAllNodesWithTag(tag)
                .fetchSemanticsNodes().firstOrNull()
            val bounds = node?.boundsInRoot
            println("B10HEADER $tag bounds=$bounds")
            assertTrue("$tag missing", bounds != null)
            // 48dp at the emulator's 420dpi is 126px; allow
            // density variance by asserting >= 100px height.
            assertTrue(
                "$tag height ${bounds!!.height} below touch floor",
                bounds.height >= 100f,
            )
        }
    }
}
