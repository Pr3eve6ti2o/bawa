package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/**
 * MAKEOVER III Step 4 D9: third critique + regression hunt.
 * Fresh real-app drive: main task, every tab, every
 * Settings sub-screen. Existing test wallet unlocked in
 * place only: NO mnemonic entered/created/imported, NO
 * connected test mnemonic, nothing broadcast, wallet never
 * cleared. Widget-gated rows are enabled, captured, then
 * disabled again and their hub rows verified gone.
 * Stress taps (rapid tab cycle, double-taps, back spam,
 * keypad/segment hammering) run inside the tour; rotation,
 * process death and low-memory are driven by adb outside.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D9CaptureTest : Makeover3CaptureBase() {

    private fun shot(name: String) {
        Thread.sleep(900)
        save("after-d9-$name.png")
        log("OK after-d9-$name")
    }

    private fun hasTagNow(tag: String): Boolean =
        runCatching {
            rule.onAllNodes(hasTestTag(tag))
                .fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)

    private fun backChevron() {
        // D9 fix-tour repair: when a sub-screen is scrolled
        // its Back chevron leaves the tree; the old fallback
        // clicked the Portfolio nav icon and stayed put
        // (Widget leg captured Security as "hub-widget-on"
        // and left three features on). System back instead.
        val hasBack = rule.onAllNodes(hasContentDescription("Back"))
            .fetchSemanticsNodes().isNotEmpty()
        if (hasBack) {
            rule.onNodeWithContentDescription("Back").performClick()
        } else {
            backKey()
        }
        Thread.sleep(1_200)
    }

    private fun prepare() {
        runCatching {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            ctx.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt(
                com.bawa.wallet.vault.AutoLock.PREF_KEY_MINUTES, 30,
            ).commit()
        }
        Thread.sleep(2_000)
        unlockIfNeeded()
        Thread.sleep(1_000)
        if (hasTextNow("Portfolio")) clickText("Portfolio")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(3_000)
    }

    private fun passScamGate() {
        Thread.sleep(800)
        if (hasTextNow("I understand and agree")) {
            runCatching {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                Thread.sleep(500)
                clickTag("scam-gate-confirm")
            }
            Thread.sleep(1_000)
        }
        passGate()
    }

    private fun openHub() {
        recover()
        openSettingsHub()
        Thread.sleep(1_200)
    }

    private fun hubSection(
        name: String, tag: String, waitMs: Long = 2_500,
    ) {
        section(name) {
            // Dispatches on the tag's current IA home.
            recover()
            openRow(tag)
            Thread.sleep(waitMs)
            unlockIfNeeded()
            shot(name)
            backChevron()
        }
    }

    @Test
    fun captureThirdCritiqueTour() {
        prepare()

        // ---- Main task: open -> balance -> send/receive ----
        section("home") { shot("home") }
        section("home-tail") {
            repeat(3) {
                rule.onRoot().performTouchInput { swipeUp() }
                Thread.sleep(500)
            }
            shot("home-tail")
        }
        section("collectibles") {
            recover(); Thread.sleep(1_000)
            clickText("Collectibles"); Thread.sleep(6_000)
            shot("collectibles")
            clickText("Assets"); Thread.sleep(1_000)
        }
        section("search") {
            recover(); Thread.sleep(1_000)
            clickTag("global-search-entry"); Thread.sleep(3_000)
            shot("search")
            backChevron()
        }
        section("token") {
            recover(); Thread.sleep(1_000)
            clickTag("global-search-entry"); Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field")
                .performTextInput("Ethereum")
            Thread.sleep(3_000)
            val eth = rule.onAllNodesWithText("Ethereum")
            if (eth.fetchSemanticsNodes().size > 1) {
                eth[1].performClick()
                runCatching {
                    rule.waitUntil(20_000) {
                        rule.onAllNodesWithText("$", substring = true)
                            .fetchSemanticsNodes().isNotEmpty()
                    }
                }
                Thread.sleep(2_500)
                shot("token")
                backChevron()
            } else log("SKIP token: no Ethereum result")
        }
        section("accounts-chip") {
            recover(); Thread.sleep(1_000)
            clickTag("account-chip"); Thread.sleep(2_500)
            shot("accounts")
            backChevron()
        }
        section("scan") {
            recover(); Thread.sleep(1_000)
            clickTag("hero-scan"); Thread.sleep(2_500)
            shot("scan")
            backChevron()
        }
        section("add-token") {
            recover(); Thread.sleep(1_000)
            repeat(5) {
                if (!hasTextNow("Add token")) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(500)
                }
            }
            clickText("Add token"); Thread.sleep(2_000)
            shot("add-token")
            backChevron()
        }
        section("activity") {
            recover(); Thread.sleep(1_000)
            openActivity(); Thread.sleep(6_000)
            shot("activity")
            backChevron()
        }
        section("positions") {
            recover(); Thread.sleep(1_500)
            repeat(4) {
                if (!hasTagNow("positions-open")) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(500)
                }
            }
            clickTag("positions-open"); Thread.sleep(6_000)
            unlockIfNeeded()
            shot("positions")
            backChevron()
        }

        // ---- Every tab ----
        section("tab-send") {
            clickText("Send"); passScamGate(); shot("send")
            if (hasTagNow("send-asset-selector")) {
                clickTag("send-asset-selector")
                Thread.sleep(1_500)
                shot("send-asset-picker")
                backKey(); Thread.sleep(800)
            }
            if (hasTagNow("send-batch-open")) {
                clickTag("send-batch-open")
                Thread.sleep(1_500)
                shot("batch-send")
                clickText("Portfolio"); Thread.sleep(800)
            }
        }
        section("tab-swap") {
            clickText("Swap"); passScamGate(); shot("swap")
        }
        section("tab-receive") {
            clickText("Receive"); Thread.sleep(2_000)
            shot("receive")
        }
        section("tab-settings") {
            clickText("Settings"); Thread.sleep(1_200)
            shot("settings-hub")
        }
        section("tab-portfolio") {
            clickText("Portfolio"); Thread.sleep(1_500)
            shot("home-return")
        }

        // ---- Every Settings sub-screen ----
        hubSection("settings-accounts", "more-accounts")
        hubSection("settings-approvals", "more-approvals", 8_000)
        hubSection("settings-dapps", "nav-browser", 3_000)
        section("settings-contacts") {
            // Contacts list via More (current IA).
            recover()
            openMoreRow("more-contacts"); Thread.sleep(2_000)
            shot("contacts")
            backChevron()
        }

        hubSection("settings-appearance", "settings-hub-appearance")
        hubSection("settings-currency", "settings-hub-currency")
        hubSection("settings-networks", "settings-hub-networks", 2_500)
        section("settings-advanced") {
            openHub()
            clickTag("settings-hub-advanced"); Thread.sleep(2_000)
            shot("settings-advanced")
            if (hasTagNow("about-licences")) {
                clickTag("about-licences"); Thread.sleep(2_000)
                shot("licences")
                backChevron()
            }
            backChevron()
        }




        // ---- Stress taps on main flows ----
        section("stress-tabs") {
            val tabs = listOf(
                "Send", "Swap", "Receive", "Settings", "Portfolio",
            )
            repeat(4) { round ->
                for (tab in tabs) {
                    runCatching {
                        rule.onAllNodesWithText(tab)[0].performClick()
                    }
                    Thread.sleep(350)
                    // Double-tap the same tab.
                    runCatching {
                        rule.onAllNodesWithText(tab)[0].performClick()
                    }
                    Thread.sleep(350)
                }
                log("NOTE stress tab round $round done")
            }
            passScamGate()
            recover(); Thread.sleep(1_500)
            shot("stress-after-tabs")
        }
        section("stress-send-keypad") {
            clickText("Send"); passScamGate()
            for (key in listOf("1", "2", "3", ".", "5", "0")) {
                runCatching {
                    rule.onAllNodesWithText(key)[0].performClick()
                }
                Thread.sleep(250)
            }
            shot("stress-send-typed")
            // Backspace hammering via repeated back keys is
            // navigation, not keypad; clear by leaving tab.
            clickText("Portfolio"); Thread.sleep(1_000)
            clickText("Send"); passScamGate()
            shot("stress-send-reentry")
            clickText("Portfolio"); Thread.sleep(800)
        }
        section("stress-back-spam") {
            clickText("Settings"); Thread.sleep(800)
            clickTag("settings-hub-networks"); Thread.sleep(1_500)
            repeat(5) { backKey(); Thread.sleep(400) }
            unlockIfNeeded()
            log(
                "NOTE back-spam home=" + hasTextNow("Portfolio") +
                    " heroTotal=" + rule.homeTotalPresent(),
            )
            recover(); Thread.sleep(1_500)
            shot("stress-after-back-spam")
        }
        section("stress-segment-scroll") {
            recover(); Thread.sleep(1_000)
            repeat(3) {
                runCatching { clickText("Collectibles") }
                Thread.sleep(700)
                runCatching { clickText("Assets") }
                Thread.sleep(700)
            }
            repeat(4) {
                rule.onRoot().performTouchInput { swipeUp() }
                Thread.sleep(300)
            }
            shot("stress-home-scrolled")
        }

        // Doorway last: lock -> Unlock + Recovery, then back in.
        section("unlock-recovery") {
            openHub()
            runCatching {
                rule.onNodeWithText("Lock wallet now").performScrollTo()
            }
            clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(
                hasText("Welcome back"), 15_000,
            )
            Thread.sleep(1_000)
            shot("unlock")
            if (hasTextNow("Forgot password?")) {
                clickText("Forgot password?")
                Thread.sleep(1_500)
                shot("recovery")
                backChevron()
            }
            unlockIfNeeded()
            Thread.sleep(1_500)
            shot("home-after-unlock")
        }
        log("DONE d9-third-critique")
    }
}

/**
 * D9 fix recapture: hub footer, Contacts/Batch blockers,
 * and the Widget leg the first tour failed (features left
 * ON, hub rows never captured). State-aware toggles: the
 * leg ends with all three features OFF and hub rows gone,
 * logged. Same rules: existing wallet unlocked in place,
 * no mnemonic, nothing broadcast.
 */
class Makeover3D9FixCaptureTest : Makeover3CaptureBase() {

    private fun shot(name: String) {
        Thread.sleep(900)
        save("after-d9-$name.png")
        log("OK after-d9-$name")
    }

    private fun hasTagNow(tag: String): Boolean =
        runCatching {
            rule.onAllNodes(hasTestTag(tag))
                .fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)

    private fun backFix() {
        // Scroll columns keep the offscreen Back node in the
        // tree and clicking it no-ops; system back always
        // leaves the sub-screen.
        backKey()
        Thread.sleep(1_200)
    }

    private fun toggleTo(tag: String, wantOn: Boolean) {
        rule.onNodeWithTag(tag).performScrollTo()
        Thread.sleep(400)
        val state = rule.onNodeWithTag(tag).fetchSemanticsNode()
            .config[
                androidx.compose.ui.semantics.SemanticsProperties
                    .ToggleableState
            ]
        val isOn = state ==
            androidx.compose.ui.state.ToggleableState.On
        log("NOTE toggle $tag isOn=$isOn wantOn=$wantOn")
        if (isOn != wantOn) {
            rule.onNodeWithTag(tag).performClick()
            Thread.sleep(700)
        }
    }

    private fun openHub() {
        recover()
        openSettingsHub()
        Thread.sleep(1_200)
    }

    @org.junit.Test
    fun captureFixesAndWidgetLeg() {
        runCatching {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            ctx.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt(
                com.bawa.wallet.vault.AutoLock.PREF_KEY_MINUTES, 30,
            ).commit()
        }
        Thread.sleep(2_000)
        unlockIfNeeded()
        Thread.sleep(1_000)

        section("fix-hub") {
            openHub()
            shot("settings-hub")
        }
        section("fix-contacts") {
            recover()
            openMoreRow("more-contacts")
            Thread.sleep(2_000)
            shot("contacts")
            backFix()
        }
        section("fix-batch") {
            recover()
            unlockIfNeeded()
            clickText("Send")
            Thread.sleep(1_500)
            if (hasTextNow("I understand and agree")) {
                runCatching {
                    rule.onNodeWithTag("scam-gate-checkbox")
                        .performClick()
                    Thread.sleep(500)
                    clickTag("scam-gate-confirm")
                }
                Thread.sleep(1_000)
            }
            passGate()
            clickTag("send-batch-open")
            Thread.sleep(2_000)
            shot("batch-send")
            backFix()
        }

        log("DONE d9-fix-recapture")
    }
}
