package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/** DEEPTEST real-app drive: import test mnemonic, capture key sections. */
@OptIn(ExperimentalTestApi::class)
class DeepTestTourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test fun deepTestDrive() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        saveRootCapture(rule, "dt-welcome.png")
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        // numbered paste must normalise (DEEPTEST import fix)
        val numbered = mnemonic.split(" ").mapIndexed { i, w -> "${i + 1}. $w" }.joinToString(" ")
        rule.onNode(hasSetTextAction()).performTextInput(numbered)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
        Thread.sleep(10_000); rule.waitForIdle()
        saveRootCapture(rule, "dt-home.png")
        tapBottomNav(rule, "Browser")
        Thread.sleep(3_000); rule.waitForIdle()
        saveRootCapture(rule, "dt-browser.png")
        // open Uniswap if listed
        runCatching {
            rule.onNodeWithText("Uniswap").performScrollTo().performClick()
            Thread.sleep(8_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-uniswap.png")
        }
        tapBottomNav(rule, "More")
        Thread.sleep(2_000); rule.waitForIdle()
        saveRootCapture(rule, "dt-more.png")
        runCatching {
            rule.onNodeWithText("NFTs").performScrollTo().performClick()
            Thread.sleep(12_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-nfts.png")
        }
        // About in More + Settings Security/Advanced captures
        runCatching {
            rule.onNodeWithText("About").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-about.png")
            rule.onNodeWithText("Licences").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-licences.png")
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            Thread.sleep(1_500); rule.waitForIdle()
            saveRootCapture(rule, "dt-about-back.png")
        }
        runCatching {
            tapBottomNav(rule, "More")
            rule.onNodeWithText("Settings").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-settings.png")
            rule.onNodeWithText("Security & privacy").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-security.png")
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            Thread.sleep(1_500)
            rule.onNodeWithText("Advanced").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-advanced.png")
        }
        tapBottomNav(rule, "Home")
        Thread.sleep(2_000); rule.waitForIdle()
        runCatching {
            if (rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
                rule.onNodeWithText("Unlock").performClick()
                Thread.sleep(3_000); rule.waitForIdle()
            }
        }
        // Add PEPE memecoin (Ethereum default chain in selector may vary)
        runCatching {
            rule.onNodeWithTag("home-add-token").performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-addtoken.png")
            rule.onNode(hasSetTextAction()).performTextInput(
                "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
            )
            Thread.sleep(6_000); rule.waitForIdle()
            saveRootCapture(rule, "dt-addtoken-pepe.png")
        }
        runCatching {
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            Thread.sleep(1_500); rule.waitForIdle()
        }
        runCatching { saveRootCapture(rule, "dt-home2.png") }
    }
}
