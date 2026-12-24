package com.bawa.wallet.ui

import android.content.pm.ActivityInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * BUGFIX B5 test-all-angles drives (real app, emulator
 * wallet-test, captureToImage). Each class is run separately
 * via am instrument; B5CreateTest runs after pm clear, the
 * rest ensure-unlock from whatever state they find. Every
 * leg appends to b5-log.txt in the external files dir.
 */
@OptIn(ExperimentalTestApi::class)
abstract class B5Base {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    protected val arg: String
        get() = InstrumentationRegistry.getArguments().getString("b5arg") ?: "b5"

    protected fun log(line: String) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        File(dir, "b5-log.txt").appendText(line + "\n")
        android.util.Log.i("B5DRIVE", line)
    }

    protected fun shot(name: String, settle: Long = 1_500) {
        qaSleep(settle); qaSave(rule, "b5-$name.png"); log("CAPTURE b5-$name.png")
    }

    protected fun has(text: String, substring: Boolean = true): Boolean =
        rule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    protected fun hasTag(tag: String): Boolean =
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    protected fun tapText(text: String, substring: Boolean = false): Boolean {
        val n = rule.onAllNodesWithText(text, substring = substring)
        if (n.fetchSemanticsNodes().isEmpty()) { log("TAP-MISS text=$text"); return false }
        runCatching { n[0].performScrollTo() }; qaSleep(250)
        val ok = runCatching { n[0].performClick(); true }.getOrDefault(false)
        log("TAP text=$text ok=$ok"); qaSleep(900); return ok
    }

    protected fun tapTag(tag: String): Boolean {
        val n = rule.onAllNodes(hasTestTag(tag))
        if (n.fetchSemanticsNodes().isEmpty()) { log("TAP-MISS tag=$tag"); return false }
        runCatching { n[0].performScrollTo() }; qaSleep(250)
        val ok = runCatching { n[0].performClick(); true }.getOrDefault(false)
        log("TAP tag=$tag ok=$ok"); qaSleep(900); return ok
    }

    protected fun back() {
        val inApp = rule.onAllNodesWithText("←", substring = true)
        if (inApp.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { inApp[0].performScrollTo() }
            runCatching { inApp[0].performClick() }
        } else if (rule.onAllNodesWithText("Settings")
                .fetchSemanticsNodes().isEmpty()
        ) {
            // Never system-back at a tab root (exits the app).
            runCatching {
                rule.activityRule.scenario.onActivity {
                    it.onBackPressedDispatcher.onBackPressed()
                }
            }
        }
        qaSleep(900)
    }

    protected fun systemBack() {
        runCatching { androidx.test.espresso.Espresso.pressBack() }
        qaSleep(900)
    }

    /** Import on virgin install, unlock if locked, else no-op. */
    protected fun ensureUnlocked() {
        qaSleep(1_500)
        when {
            has("Create new wallet", substring = false) -> {
                log("ENSURE virgin -> import"); qaImport(rule)
            }
            has("Unlock", substring = false) &&
                rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() -> {
                log("ENSURE locked -> unlock"); unlockIfLockedB5()
            }
            else -> log("ENSURE already unlocked")
        }
        qaSleep(1_000)
    }

    /** Currency-agnostic unlock (explorer may change fiat). */
    protected fun unlockIfLockedB5() {
        qaSleep(600)
        val locked = has("Unlock", substring = false) &&
            rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        if (locked) {
            runCatching {
                rule.onAllNodes(hasSetTextAction())[0].performTextClearance()
            }
            rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA_PASSWORD)
            rule.onNodeWithText("Unlock").performClick()
            qaWaitForAnyText(rule, listOf("Balance", "Settings", "Gas tracker", "Price alerts"), 30_000)
            qaSleep(1_500)
            log("UNLOCK-B5 done texts=${visibleTexts().take(6)}")
        }
    }

    protected fun passScamGate() {
        if (hasTag("scam-gate-checkbox")) {
            tapTag("scam-gate-checkbox"); tapTag("scam-gate-confirm")
            log("SCAM-GATE passed")
        }
    }

    protected fun nav(label: String) {
        unlockIfLockedB5()
        // Current IA: bottom nav is Home/Send/Swap/Browser/
        // More. The old labels map to their current homes:
        // Portfolio -> Home tab, Settings -> More > Settings
        // hub, Receive -> More > Receive row.
        runCatching {
            when (label) {
                "Portfolio" -> tapBottomNav(rule, "Home")
                "Settings" -> qaOpenSettingsHub(rule)
                "Receive" -> qaOpenMoreRow(rule, "more-receive")
                else -> tapBottomNav(rule, label)
            }
        }
        qaSleep(800); log("NAV $label")
    }

    /** Open one explorer destination by its current tag home. */
    protected fun openDestination(tag: String) {
        unlockIfLockedB5()
        when {
            tag.startsWith("more-") -> qaOpenMoreRow(rule, tag)
            tag.startsWith("nav-") -> {
                rule.onNodeWithTag(tag).performClick(); qaSleep(1_500)
            }
            else -> {
                nav("Settings")
                runCatching {
                    rule.onAllNodes(
                        androidx.compose.ui.test.hasScrollAction(),
                    )[0].performScrollToNode(hasTestTag(tag))
                }
                qaSleep(600)
                tapTag(tag)
            }
        }
        qaSleep(800)
    }

    protected fun visibleTexts(): List<String> =
        rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text) ?: emptyList() }
            .map { it.text }.filter { it.isNotBlank() }.distinct()

    /** 48dp target-bounds audit of every clickable on screen. */
    protected fun targetAudit(screen: String): List<String> {
        unlockIfLockedB5()
        val density = rule.activity.resources.displayMetrics.density
        val violations = mutableListOf<String>()
        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        for (node in nodes) {
            val b = node.boundsInRoot
            if (b.width <= 0 || b.height <= 0) continue
            // Partially off-screen / under the bottom nav: bounds
            // are clipped, not the target's real size.
            val navTop = rule.activity.resources.displayMetrics.heightPixels - 150 * density
            if (b.bottom > navTop && node.config.getOrNull(SemanticsProperties.Text)
                    ?.firstOrNull()?.text !in
                listOf("Portfolio", "Send", "Swap", "Receive", "Settings")
            ) { log("TARGET-CLIPPED $screen bottom=${b.bottom.toInt()}"); continue }
            val wDp = b.width / density; val hDp = b.height / density
            val label = (node.config.getOrNull(SemanticsProperties.Text)
                ?.firstOrNull()?.text
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.firstOrNull()
                ?: node.config.getOrNull(SemanticsProperties.TestTag)
                ?: "?").take(40)
            val disabled = node.config.getOrNull(SemanticsProperties.Disabled) != null
            log("TARGET $screen '$label' ${wDp.toInt()}x${hDp.toInt()}dp disabled=$disabled")
            // Height is the binding floor for full-width rows;
            // icon-only targets must also be 48 wide.
            if (hDp < 20f) { log("TARGET-CLIPPED $screen '$label' ${hDp.toInt()}dp partial row"); continue }
            val screenW = rule.activity.resources.displayMetrics.widthPixels
            if (wDp < 47.5f && (b.right >= screenW - 4 || b.left <= 4)) {
                log("TARGET-CLIPPED $screen '$label' edge-clipped"); continue
            }
            if (hDp < 47.5f || (wDp < 47.5f && hDp < 60f && wDp < 100f)) {
                violations.add("$screen '$label' ${wDp.toInt()}x${hDp.toInt()}dp")
            }
        }
        log("TARGET-AUDIT $screen nodes=${nodes.size} violations=${violations.size} $violations")
        return violations
    }

    private val skipLabels = listOf(
        "Lock wallet", "Delete", "Remove", "Revoke", "Sign", "Confirm",
        "Scan", "Share", "Open", "http", "Buy", "Sell",
    )

    /**
     * Tap every clickable on the current screen twice
     * (double-tap), recovering to [homeTab] after each.
     * Destructive/external/scan targets are logged SKIPPED,
     * never tapped. Returns tapped count.
     */
    protected fun explore(screen: String, homeTab: String, reopenTag: String? = null): Int {
        unlockIfLockedB5()
        if (has("Unlock", substring = false)) nav(homeTab)
        val density = rule.activity.resources.displayMetrics.density
        data class Item(val key: String, val label: String, val tag: String?)
        val items = mutableListOf<Item>()
        for (node in rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val b = node.boundsInRoot
            if (b.width <= 0 || b.height <= 0) continue
            if (b.bottom > rule.activity.resources.displayMetrics.heightPixels - 150 * density) continue
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            val label = (node.config.getOrNull(SemanticsProperties.Text)
                ?.firstOrNull()?.text
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.firstOrNull() ?: tag ?: "?").take(48)
            val key = (tag ?: label) + "@" + (b.top / density).toInt()
            if (items.none { it.key == key }) items.add(Item(key, label, tag))
        }
        log("EXPLORE $screen clickables=${items.size} ${items.map { it.label }}")
        var tapped = 0
        for (item in items) {
            if (item.label in listOf("Portfolio", "Send", "Swap", "Receive", "Settings")) {
                log("EXPLORE-SKIP $screen '${item.label}' bottom-nav (driven separately)")
                continue
            }
            if (skipLabels.any { item.label.contains(it, ignoreCase = true) }) {
                log("EXPLORE-SKIP $screen '${item.label}' denylist")
                continue
            }
            // Re-find by tag or text; the screen may have moved.
            val finder = if (item.tag != null) {
                rule.onAllNodes(hasTestTag(item.tag))
            } else {
                rule.onAllNodesWithText(item.label)
            }
            if (finder.fetchSemanticsNodes().isEmpty() && reopenTag != null) {
                // Recover left the destination: re-enter it
                // by its current IA home (More row / Browser
                // tab / Settings hub row).
                openDestination(reopenTag)
                qaSleep(1_200)
            }
            val finder2 = if (item.tag != null) {
                rule.onAllNodes(hasTestTag(item.tag))
            } else {
                rule.onAllNodesWithText(item.label)
            }
            if (finder2.fetchSemanticsNodes().isEmpty()) {
                log("EXPLORE-MISS $screen '${item.label}' not refound")
                continue
            }
            runCatching { finder2[0].performScrollTo() }; qaSleep(300)
            val ok1 = runCatching { finder2[0].performClick(); true }.getOrDefault(false)
            qaSleep(350)
            val ok2 = runCatching {
                val again = if (item.tag != null) {
                    rule.onAllNodes(hasTestTag(item.tag))
                } else {
                    rule.onAllNodesWithText(item.label)
                }
                if (again.fetchSemanticsNodes().isNotEmpty()) {
                    again[0].performClick(); true
                } else false
            }.getOrDefault(false)
            tapped++
            log("EXPLORE-TAPx2 $screen '${item.label}' tag=${item.tag} ok=$ok1/$ok2 now=${visibleTexts().take(4)}")
            qaSleep(700)
            recover(homeTab)
            if (item.label == "Collectibles") tapText("Assets")
        }
        log("EXPLORE-DONE $screen tapped=$tapped of ${items.size}")
        return tapped
    }

    protected fun recover(homeTab: String) {
        repeat(5) {
            unlockIfLockedB5()
            val roots = rule.onAllNodes(
                androidx.compose.ui.test.isRoot(),
            ).fetchSemanticsNodes().size
            when {
                roots > 1 -> { log("RECOVER sheet roots=$roots -> systemBack"); systemBack() }
                has("←") -> { log("RECOVER detail -> in-app back"); back() }
                rule.onAllNodesWithText(homeTab).fetchSemanticsNodes().isNotEmpty() -> {
                    runCatching { nav(homeTab) }; qaSleep(600); return
                }
                else -> systemBack()
            }
        }
        runCatching { nav(homeTab) }; qaSleep(600)
    }
}

@OptIn(ExperimentalTestApi::class)
class B5CreateTest : B5Base() {
    @Test fun createDoubleTapBackAndBadPhrase() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        shot("welcome")
        targetAudit("Welcome")
        // Back mid-flow: import -> back -> welcome.
        tapText("Import recovery phrase")
        qaSleep(800); shot("import-empty")
        tapText("Back")
        assertTrue("back to welcome", has("Create new wallet", substring = false))
        log("BACK import->welcome PASS")
        // Bad phrase error state.
        tapText("Import recovery phrase")
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("foo bar baz")
        tapText("Continue")
        shot("import-bad-phrase")
        log("BAD-PHRASE texts=${visibleTexts()}")
        assertTrue("still on import", has("Continue", substring = false))
        // Valid phrase, then double-tap Create wallet.
        rule.onAllNodes(hasSetTextAction())[0].performTextClearance()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA_MNEMONIC)
        tapText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(QA_PASSWORD)
        fields[1].performTextInput(QA_PASSWORD)
        val create = rule.onNodeWithText("Create wallet")
        create.performClick()
        val second = runCatching { create.performClick(); true }.getOrDefault(false)
        log("DOUBLE-TAP create secondClickAccepted=$second")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 20_000)
        shot("ready")
        tapTag("ready-skip")
        rule.waitForHomeTotal(30_000)
        shot("portfolio-created", 2_500)
        log("CREATE PASS single wallet, portfolio reached")
    }
}

@OptIn(ExperimentalTestApi::class)
class B5MainTaskTest : B5Base() {
    @Test fun mainTaskTapCounts() {
        ensureUnlocked()
        nav("Portfolio")
        // Balance at a glance: 0 taps from launch/unlocked home.
        assertTrue("balance visible", rule.homeTotalPresent())
        shot("main-balance", 2_000)
        log("MAIN launch->balance taps=0 (after unlock)")
        // Send: 1 tap.
        nav("Send"); passScamGate()
        shot("main-send")
        log("MAIN balance->Send taps=1")
        assertTrue(has("Send", substring = false))
        // Rapid double-tap tabs.
        nav("Send"); nav("Receive"); nav("Receive")
        shot("main-receive")
        log("MAIN balance->Receive taps=1 (via nav; double-tap tab safe)")
        assertTrue(has("Receive", substring = true))
        nav("Portfolio")
        shot("main-portfolio-again", 1_500)
    }
}

@OptIn(ExperimentalTestApi::class)
class B5ExplorerMoneyTest : B5Base() {
    @Test fun exploreMoneyScreens() {
        ensureUnlocked()
        nav("Portfolio"); qaSleep(2_500)
        targetAudit("Portfolio"); shot("explore-portfolio")
        explore("Portfolio", "Portfolio")
        nav("Send"); passScamGate()
        targetAudit("Send"); shot("explore-send")
        explore("Send", "Send")
        nav("Swap"); passScamGate()
        targetAudit("Swap"); shot("explore-swap")
        explore("Swap", "Swap")
        nav("Receive")
        targetAudit("Receive"); shot("explore-receive")
        explore("Receive", "Receive")
        nav("Portfolio")
        log("EXPLORER-MONEY DONE")
    }
}

@OptIn(ExperimentalTestApi::class)
class B5ExplorerSettingsTest : B5Base() {
    @Test fun exploreSettingsScreens() {
        ensureUnlocked()
        nav("Settings")
        targetAudit("Settings"); shot("explore-settings")
        // Current IA inventory: More rows (accounts/
        // approvals/contacts), the Browser tab (discover),
        // and the five Settings hub rows.
        val subs = listOf(
            "more-accounts", "more-approvals", "nav-browser",
            "more-contacts", "settings-hub-security",
            "settings-hub-appearance", "settings-hub-currency",
            "settings-hub-networks", "settings-hub-advanced",
        )
        for (tag in subs) {
            openDestination(tag)
            qaSleep(1_800)
            val name = tag.removePrefix("settings-hub-")
                .removePrefix("more-").removePrefix("nav-")
            shot("explore-$name")
            targetAudit(name)
            explore(name, "Settings", reopenTag = tag)
            // Return to hub via the tab (back at a tab root
            // exits the app; the security row may be below
            // the fold and uncomposed, so tag presence is
            // not a hub test).
            nav("Settings")
        }
        nav("Settings")
        log("EXPLORER-SETTINGS DONE")
    }
}

@OptIn(ExperimentalTestApi::class)
class B5AnglesTest : B5Base() {
    @Test fun backLockedWrongPasswordHugeLong() {
        ensureUnlocked()
        // Send form: long invalid recipient + huge amount.
        nav("Send"); passScamGate()
        val fields = rule.onAllNodes(hasSetTextAction())
        log("SEND textFields=${fields.fetchSemanticsNodes().size} texts=${visibleTexts().take(12)}")
        if (fields.fetchSemanticsNodes().isNotEmpty()) {
            runCatching {
                fields[0].performTextInput("0x" + "ab".repeat(80))
            }
        }
        shot("send-long-recipient")
        // Keypad huge amount: tap 9 repeatedly if keypad present.
        repeat(12) { tapText("9", substring = false) }
        shot("send-huge-amount")
        log("SEND huge/long texts=${visibleTexts().take(14)}")
        // Double-tap Review (disabled or error path; unfunded).
        val review = rule.onAllNodesWithTag("send-review-cta")
        if (review.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { review[0].performClick() }; qaSleep(400)
            runCatching { review[0].performClick() }; qaSleep(2_500)
            shot("send-review-doubletap")
            log("SEND review double-tap texts=${visibleTexts().take(14)}")
        }
        // Back mid-flow: leave via nav, return.
        nav("Portfolio"); nav("Send")
        shot("send-after-back-nav")
        log("BACK send->portfolio->send texts=${visibleTexts().take(10)}")
        // Locked mid-flow + wrong password, then correct.
        nav("Settings")
        runCatching {
            rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
                .performScrollToNode(hasText("Lock wallet now"))
        }
        tapText("Lock wallet now")
        qaSleep(1_200); shot("locked")
        assertTrue("unlock shown", has("Unlock", substring = false))
        val pw = rule.onAllNodes(hasSetTextAction())
        pw[0].performTextInput("wrong-password-xyz")
        // Double-tap Unlock with wrong password.
        val unlock = rule.onNodeWithText("Unlock")
        unlock.performClick(); qaSleep(600)
        runCatching { unlock.performClick() }
        qaSleep(2_500); shot("unlock-wrong-password")
        log("WRONG-PASSWORD texts=${visibleTexts()}")
        assertTrue("still locked after wrong password", has("Unlock", substring = false))
        // Correct password (field may retain text: clear first).
        runCatching { rule.onAllNodes(hasSetTextAction())[0].performTextClearance() }
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA_PASSWORD)
        rule.onNodeWithText("Unlock").performClick()
        qaWaitHomeTotal(rule, 30_000)
        shot("unlocked-again", 2_000)
        log("LOCKED-MID-FLOW + WRONG-PASSWORD PASS")
    }

    @Test fun swapInsufficientAndDoubleQuote() {
        ensureUnlocked()
        nav("Swap"); passScamGate()
        // Enter amount via keypad/field if present, double-tap Get quote.
        val fields = rule.onAllNodes(hasSetTextAction())
        log("SWAP fields=${fields.fetchSemanticsNodes().size} texts=${visibleTexts().take(14)}")
        if (fields.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { fields[0].performTextInput("999999") }
        } else {
            repeat(6) { tapText("9", substring = false) }
        }
        shot("swap-huge-amount")
        val quote = rule.onAllNodesWithText("Get quote")
        if (quote.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { quote[0].performScrollTo() }
            runCatching { quote[0].performClick() }; qaSleep(400)
            runCatching { quote[0].performClick() }
            qaSleep(6_000)
            shot("swap-quote-doubletap")
            log("SWAP quote double-tap texts=${visibleTexts().take(16)}")
        }
        // Back mid-flow.
        nav("Portfolio"); nav("Swap")
        shot("swap-after-back-nav")
        log("SWAP back-nav texts=${visibleTexts().take(10)}")
    }
}

@OptIn(ExperimentalTestApi::class)
class B5ContactsWidgetTest : B5Base() {
    @Test fun contactsCrudLongName() {
        ensureUnlocked()
        // Current IA: More > Contacts list -> Add contact
        // editor (name/note/address fields by tag).
        qaOpenMoreRow(rule, "more-contacts")
        shot("contacts-address-book")
        log("CONTACTS texts=${visibleTexts()}")
        tapTag("contact-add"); qaSleep(1_200)
        val fields = rule.onAllNodes(hasSetTextAction())
        log("CONTACTS fields=${fields.fetchSemanticsNodes().size}")
        val longName = "Alexandria Featherstonehaugh-Willoughby The Third"
        if (hasTag("contact-name-field") && hasTag("contact-address-field-0")) {
            rule.onNodeWithTag("contact-name-field")
                .performTextInput(longName)
            rule.onNodeWithTag("contact-address-field-0")
                .performScrollTo()
            rule.onNodeWithTag("contact-address-field-0")
                .performTextInput(QA_VITALIK)
        }
        shot("contact-long-name")
        tapTag("contact-save"); qaSleep(1_500)
        shot("contacts-after-add")
        log("CONTACTS after add texts=${visibleTexts()}")
        // Save returns to the contacts list.
        shot("contacts-list")
        log("CONTACTS list texts=${visibleTexts()}")
        val rows = rule.onAllNodesWithText("Alexandria", substring = true)
        assertTrue("contact row present", rows.fetchSemanticsNodes().isNotEmpty())
        runCatching { rows[0].performScrollTo() }
        runCatching { rows[0].performClick() }; qaSleep(1_500)
        shot("contact-page")
        log("CONTACT-PAGE texts=${visibleTexts().take(14)}")
        back(); qaSleep(800)
        log("CONTACT back texts=${visibleTexts().take(8)}")
        // Reopen, edit, delete.
        val rows2 = rule.onAllNodesWithText("Alexandria", substring = true)
        if (rows2.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { rows2[0].performClick() }; qaSleep(1_200)
            if (hasTag("contact-edit")) {
                tapTag("contact-edit"); qaSleep(1_000)
                shot("contact-edit")
                if (hasTag("contact-delete")) {
                    runCatching {
                        rule.onNodeWithTag("contact-delete").performScrollTo()
                    }
                    tapTag("contact-delete"); qaSleep(1_200)
                    tapText("Delete", substring = false)
                    qaSleep(1_200)
                }
            }
        }
        shot("contacts-after-delete")
        log("CONTACTS CRUD texts=${visibleTexts()}")
        back()
    }


}

@OptIn(ExperimentalTestApi::class)
class B5CaptureModesTest : B5Base() {
    @Test fun captureMainScreens() {
        ensureUnlocked()
        nav("Portfolio"); qaSleep(2_500); shot("$arg-portfolio", 1_000)
        targetAudit("$arg-Portfolio")
        nav("Send"); passScamGate(); shot("$arg-send", 1_000)
        targetAudit("$arg-Send")
        nav("Settings")
        runCatching {
            rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
                .performScrollToNode(hasTestTag("settings-hub-security"))
        }
        tapTag("settings-hub-security"); qaSleep(1_200)
        shot("$arg-security", 1_000)
        targetAudit("$arg-Security")
        back(); nav("Receive"); shot("$arg-receive", 1_500)
        nav("Swap"); passScamGate(); shot("$arg-swap", 1_000)
        nav("Portfolio")
        log("CAPTURE-MODES $arg DONE texts=${visibleTexts().take(8)}")
    }
}

@OptIn(ExperimentalTestApi::class)
class B5RotationTest : B5Base() {
    @Test fun rotationPortfolioSend() {
        ensureUnlocked()
        nav("Portfolio"); qaSleep(2_000)
        shot("rotation-portfolio-portrait")
        rule.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        qaSleep(2_500); shot("rotation-portfolio-landscape")
        log("ROTATION landscape texts=${visibleTexts().take(8)}")
        assertTrue("balance survives rotation", rule.homeTotalPresent())
        nav("Send"); passScamGate()
        shot("rotation-send-landscape")
        rule.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        qaSleep(2_500); shot("rotation-send-portrait")
        log("ROTATION PASS")
        nav("Portfolio")
    }
}

@OptIn(ExperimentalTestApi::class)
class B5OfflineTest : B5Base() {
    @Test fun offlinePlainErrors() {
        ensureUnlocked()
        nav("Portfolio"); qaSleep(4_000)
        shot("offline-portfolio")
        log("OFFLINE portfolio texts=${visibleTexts().take(14)}")
        nav("Send"); passScamGate()
        val fields = rule.onAllNodes(hasSetTextAction())
        if (fields.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { fields[0].performTextInput(QA_VITALIK) }
        }
        repeat(1) { tapText("1", substring = false) }
        val review = rule.onAllNodesWithTag("send-review-cta")
        if (review.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { review[0].performClick() }
            qaSleep(8_000)
        }
        shot("offline-send")
        log("OFFLINE send texts=${visibleTexts().take(16)}")
        nav("Swap"); passScamGate()
        val sfields = rule.onAllNodes(hasSetTextAction())
        if (sfields.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { sfields[0].performTextInput("0.1") }
        }
        val quote = rule.onAllNodesWithText("Get quote")
        if (quote.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { quote[0].performScrollTo() }
            runCatching { quote[0].performClick() }
            qaSleep(10_000)
        }
        shot("offline-swap")
        log("OFFLINE swap texts=${visibleTexts().take(16)}")
        nav("Receive"); shot("offline-receive", 2_000)
        log("OFFLINE receive texts=${visibleTexts().take(10)}")
        nav("Portfolio")
        log("OFFLINE DONE no crash")
    }
}
