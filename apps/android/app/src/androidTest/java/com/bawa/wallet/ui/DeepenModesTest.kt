package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** DEEPENING D1: every section in the harness-set appearance /
 * font-scale / geometry. Prefix via -e prefix d1-dark etc.
 * Imports the public test mnemonic only if fresh. */
@OptIn(ExperimentalTestApi::class)
class DeepenModesTest : RtBase() {
    private val prefix: String =
        InstrumentationRegistry.getArguments().getString("prefix") ?: "d1"
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun ensureWallet() {
        Thread.sleep(2_500)
        if (has("Create new wallet")) {
            rule.onNodeWithText("Import recovery phrase").performClick()
            rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
            rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
            rule.onNodeWithText("Continue").performClick()
            rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
            val fields = rule.onAllNodes(hasSetTextAction())
            fields[0].performTextInput("test-password-1")
            fields[1].performTextInput("test-password-1")
            rule.onNodeWithText("Create wallet").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
            rule.onNodeWithTag("ready-skip").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
        }
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
        ensureUnlocked()
    }

    @Test fun sections() {
        ensureWallet()
        leg("$prefix-home") {
            tapBottomNav(rule, "Home"); Thread.sleep(6_000); ensureUnlocked()
            saveRootCapture(rule, "$prefix-home.png"); dump("$prefix-home")
            check(has("Home"), "home nav missing")
            "home captured"
        }
        leg("$prefix-eth") {
            check(openHomeToken("ETH"), "ETH row not found")
            Thread.sleep(8_000); ensureUnlocked()
            saveRootCapture(rule, "$prefix-eth.png"); dump("$prefix-eth")
            check(has("Send") && has("Receive"), "eth actions missing")
            "eth detail captured"
        }
        back()
        for ((nav, name) in listOf(
            "Swap" to "swap", "Send" to "send",
            "Browser" to "browser", "More" to "more",
        )) {
            leg("$prefix-$name") {
                tapBottomNav(rule, nav); Thread.sleep(4_000); ensureUnlocked()
                saveRootCapture(rule, "$prefix-$name.png"); dump("$prefix-$name")
                check(allTexts().size >= 3, "$name nearly empty")
                "$name captured texts=${allTexts().size}"
            }
        }
        leg("$prefix-settings") {
            tapText("Settings"); Thread.sleep(2_500); ensureUnlocked()
            saveRootCapture(rule, "$prefix-settings.png"); dump("$prefix-settings")
            check(has("Settings") || has("Appearance"), "settings not shown")
            val mode = listOf("Dark", "Night", "Light")
                .firstOrNull { prefix.contains(it.lowercase()) }
            if (mode != null) check(has(mode), "appearance $mode not applied: ${allTexts()}")
            "settings captured mode=$mode"
        }
        leg("$prefix-rotation-home") {
            tapBottomNav(rule, "Home"); Thread.sleep(1_500); ensureUnlocked()
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Thread.sleep(3_500); ensureUnlocked()
            saveRootCapture(rule, "$prefix-home-landscape.png")
            dump("$prefix-landscape")
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Thread.sleep(2_500); ensureUnlocked()
            saveRootCapture(rule, "$prefix-home-portrait-again.png")
            check(has("Home"), "home lost after rotation")
            "landscape+portrait captured, home intact"
        }
        finish(prefix)
    }
}
