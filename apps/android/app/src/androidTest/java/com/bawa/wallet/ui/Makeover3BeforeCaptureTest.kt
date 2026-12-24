package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * MAKEOVER III Step 1 supplemental before-captures (test code
 * only; no app UI code changed). Covers sections R4/R5 tours
 * miss: Watch, Create backup intro/hidden-words/password,
 * Scan permission state, Add token, sheets, Batch send,
 * Advanced, Currency, Gas tracker, Paper sweep, light Unlock,
 * dark money-path subset (class A, run after pm clear), and
 * Tx detail, Activity sheets, DApp detail, Non-EVM detail,
 * Defense/Safety report (class B, imported public test
 * mnemonic, run after pm clear).
 *
 * Seed discipline: the Create path's generated phrase is NEVER
 * revealed or captured (backup captured concealed only; quiz
 * not captured because its options embed phrase words). The
 * backup is deferred via "Remind me later" and the throwaway
 * wallet is wiped by the next pm clear.
 *
 * Each section is runCatching-wrapped; outcomes append to
 * m3-supplement-log.txt in the external files dir so a failure
 * in one section cannot lose the rest.
 */
@OptIn(ExperimentalTestApi::class)
abstract class Makeover3CaptureBase {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    protected val password = "test-password-1"

    private fun outDir(): File? =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)?.apply { mkdirs() }

    protected fun log(line: String) {
        runCatching {
            File(outDir(), "m3-supplement-log.txt").appendText(line + "\n")
        }
    }

    protected fun save(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        fun write(node: androidx.compose.ui.test.SemanticsNodeInteraction, file: String) {
            val bitmap = node.captureToImage().asAndroidBitmap()
            FileOutputStream(File(outDir(), file)).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            log("saved $file ${bitmap.width}x${bitmap.height} roots=$count")
        }
        write(roots[0], name)
        if (count > 1) {
            // Sheet/dialog window: capture its root too; the
            // indexer picks the file that actually shows it.
            write(roots[count - 1], name.removeSuffix(".png") + "-sheetroot.png")
        }
    }

    protected fun section(name: String, block: () -> Unit) {
        val result = runCatching(block)
        if (result.isSuccess) {
            log("OK $name")
        } else {
            log("FAIL $name: ${result.exceptionOrNull()}")
            runCatching { save("m3-fail-$name.png") }
        }
        recover()
    }

    protected fun clickText(text: String) {
        val nodes = if (rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) {
            rule.onAllNodesWithText(text)
        } else {
            rule.onAllNodesWithText(text, substring = true)
        }
        runCatching { nodes[0].performScrollTo() }
        nodes[0].performClick()
        Thread.sleep(1_500)
    }

    protected fun clickTag(tag: String) {
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
        runCatching { rule.onNodeWithTag(tag).performScrollTo() }
        rule.onNodeWithTag(tag).performClick()
        Thread.sleep(1_500)
    }

    protected fun hasTextNow(text: String): Boolean =
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    protected fun backKey() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        Thread.sleep(1_200)
    }

    /** In-app Back first (system Back exits from Settings
     *  sub-screens); system Back only when no Back label. */
    protected fun back() {
        if (hasTextNow("Back")) {
            clickText("Back")
        } else {
            backKey()
        }
    }

    protected fun unlockIfNeeded() {
        if (hasTextNow("Welcome back")) {
            rule.onNode(hasSetTextAction()).performTextInput(password)
            rule.onNodeWithText("Unlock").performClick()
            rule.waitUntil(30_000) {
                rule.onAllNodes(hasTestTag("home-balance-label")).fetchSemanticsNodes().isNotEmpty() ||
                    rule.homeTotalNodes().fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(1_500)
        }
    }

    /** Best-effort return to Home tab root between sections. */
    protected fun recover() {
        // If a stray system Back exited the app, relaunch it;
        // the vault then presents Unlock, handled below.
        val alive = runCatching {
            rule.onAllNodes(isRoot()).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
        if (!alive) {
            runCatching {
                val ctx = androidx.test.platform.app.InstrumentationRegistry
                    .getInstrumentation().targetContext
                val intent = android.content.Intent(ctx, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                Thread.sleep(3_000)
                log("NOTE relaunched app after exit")
            }
        }
        runCatching {
            // Onboarding gate: system Back would exit the app.
            if (hasTextNow("Create new wallet")) return@runCatching
            unlockIfNeeded()
            var guard = 0
            while (rule.onAllNodes(hasTestTag("nav-home")).fetchSemanticsNodes().isEmpty() &&
                !hasTextNow("Portfolio") && !hasTextNow("Create new wallet") && guard < 4
            ) {
                backKey()
                unlockIfNeeded()
                guard++
            }
            if (rule.onAllNodes(hasTestTag("nav-home")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("nav-home")
            } else if (hasTextNow("Portfolio")) {
                clickText("Portfolio")
            }
            unlockIfNeeded()
            repeat(2) {
                rule.onRoot().performTouchInput { swipeDown() }
                Thread.sleep(400)
            }
        }
    }

    protected fun passGate() {
        Thread.sleep(1_000)
        if (hasTextNow("Tick to continue")) {
            save("m3-scam-gate.png")
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            Thread.sleep(500)
            clickText("Confirm & Finish")
        }
    }

    protected fun importWallet() {
        // D2 dark-capture workaround (test fixture only):
        // set the user's own auto-lock option to its 30-min
        // maximum before unlock, so long capture tours are
        // not locked mid-leg (~60s default put Unlock on
        // B3/B4 dark captures). Shipped default/gate
        // untouched; pm clear restores it.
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
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput(password)
        inputs[1].performTextInput(password)
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitUntil(30_000) {
            rule.onAllNodes(hasTestTag("home-balance-label")).fetchSemanticsNodes().isNotEmpty() ||
                rule.homeTotalNodes().fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(5_000)
    }

    protected fun openActivity() {
        repeat(4) {
            if (rule.onAllNodes(hasTestTag("activity-open")).fetchSemanticsNodes().isEmpty()) {
                rule.onRoot().performTouchInput { swipeUp() }
                Thread.sleep(600)
            }
        }
        clickTag("activity-open")
        Thread.sleep(3_000)
    }

    /**
     * Current IA (VA-31): Accounts/Contacts/Approvals/About
     * live in More only and Discover is the Browser tab;
     * the Settings hub carries only the five settings rows.
     * [openMoreRow]/[openBrowser] reach the same
     * destinations the removed hub rows used to reach.
     * Callers must be on a tab root (nav visible); section
     * recovery between legs provides that.
     */
    protected fun openMoreRow(tag: String) {
        unlockIfNeeded()
        clickTag("nav-more")
        clickTag(tag)
        Thread.sleep(1_000)
    }

    protected fun openBrowser() {
        unlockIfNeeded()
        clickTag("nav-browser")
        Thread.sleep(1_000)
    }

    /** Dispatch on the tag's current home (see above). */
    protected fun openRow(tag: String) {
        when {
            tag.startsWith("more-") -> openMoreRow(tag)
            tag.startsWith("nav-") -> {
                unlockIfNeeded()
                clickTag(tag)
                Thread.sleep(1_000)
            }
            else -> {
                openSettingsHub()
                clickTag(tag)
            }
        }
    }

    protected fun openSettingsHub() {
        unlockIfNeeded()
        if (rule.onAllNodes(hasTestTag("nav-more")).fetchSemanticsNodes().isNotEmpty()) {
            clickTag("nav-more")
            clickTag("more-settings")
        } else {
            clickText("Settings")
        }
        Thread.sleep(1_000)
    }
}

@OptIn(ExperimentalTestApi::class)
class Makeover3CreateCaptureTest : Makeover3CaptureBase() {

    @Test
    fun captureCreateAndMissingSections() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)

        section("watch") {
            clickTag("welcome-watch")
            Thread.sleep(1_000)
            save("m3-watch.png")
            clickText("Back")
        }

        // Create corridor: intro + concealed backup only.
        // No reveal, no quiz capture (seed discipline).
        clickText("Create new wallet")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-intro")).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(1_000)
        save("m3-create-backup-intro.png")
        clickTag("backup-intro-continue")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-reveal")).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(1_000)
        save("m3-create-backup-hidden.png")
        log("OK create-backup (concealed; quiz/reveal not captured by seed discipline)")
        clickText("Back")
        clickTag("backup-intro-defer")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        Thread.sleep(1_000)
        save("m3-create-password.png")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[inputs.fetchSemanticsNodes().size - 2].performTextInput(password)
        inputs[inputs.fetchSemanticsNodes().size - 1].performTextInput(password)
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        Thread.sleep(1_000)
        save("m3-ready-create.png")
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(5_000)
        log("OK create-to-home")

        section("scan-permission") {
            clickTag("hero-scan")
            Thread.sleep(2_000)
            save("m3-scan-permission.png")
            backKey()
        }

        section("add-token") {
            val add = rule.onAllNodesWithContentDescription("Add token")
            add[0].performClick()
            Thread.sleep(2_000)
            save("m3-add-token.png")
            backKey()
        }

        section("sheet-data-details") {
            clickText("Data details")
            Thread.sleep(1_500)
            save("m3-sheet-data-details.png")
            backKey()
        }

        section("send-sheets") {
            clickText("Send")
            passGate()
            Thread.sleep(1_000)
            if (rule.onAllNodes(hasTestTag("send-asset-selector")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("send-asset-selector")
                Thread.sleep(1_500)
                save("m3-sheet-send-asset-selector.png")
                backKey()
            } else {
                log("NOTE send-asset-selector tag absent")
            }
            if (rule.onAllNodes(hasTestTag("send-batch-open")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("send-batch-open")
                Thread.sleep(1_500)
                save("m3-batch-send.png")
                // Batch send sits on the Send tab root: system
                // Back would exit the app, tap the tab instead.
                clickText("Portfolio")
            }
        }

        section("receive-picker-amount") {
            clickText("Receive")
            Thread.sleep(2_000)
            if (rule.onAllNodes(hasTestTag("receive-asset-selector")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("receive-asset-selector")
                Thread.sleep(1_500)
                save("m3-sheet-receive-picker.png")
                backKey()
            }
            if (rule.onAllNodes(hasTestTag("receive-set-amount")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("receive-set-amount")
                Thread.sleep(1_500)
                save("m3-receive-set-amount.png")
                runCatching { clickText("Portfolio") }
                    .onFailure { backKey() }
            }
        }

        section("swap-picker-slippage") {
            clickText("Swap")
            passGate()
            Thread.sleep(1_000)
            if (rule.onAllNodes(hasTestTag("swap-from-selector")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("swap-from-selector")
                Thread.sleep(1_500)
                save("m3-sheet-swap-picker.png")
                backKey()
            }
            if (rule.onAllNodes(hasTestTag("swap-slippage-row")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("swap-slippage-row")
                Thread.sleep(1_500)
                save("m3-sheet-swap-slippage.png")
                backKey()
            }
        }

        section("advanced-licence-detail") {
            openSettingsHub()
            clickTag("settings-hub-advanced")
            Thread.sleep(1_500)
            save("m3-advanced.png")
            clickTag("about-licences")
            Thread.sleep(1_000)
            // First licence row opens the detail sheet.
            val rows = rule.onAllNodes(hasTestTag("licences-screen"))
            if (rows.fetchSemanticsNodes().isNotEmpty()) {
                clickText("Gem Wallet")
            }
            Thread.sleep(1_500)
            save("m3-sheet-licence-detail.png")
            backKey()
            back()
        }

        section("currency") {
            openSettingsHub()
            clickTag("settings-hub-currency")
            Thread.sleep(1_500)
            save("m3-currency.png")
            back()
        }



        // Light-theme Unlock (R4/R5 only captured dark).
        section("unlock-light") {
            openSettingsHub()
            if (!hasTextNow("Welcome back")) clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            Thread.sleep(1_000)
            save("m3-unlock-light.png")
            unlockIfNeeded()
        }

        // Dark subset of the money path.
        section("dark-subset") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark")
            back()
            clickText("Portfolio")
            unlockIfNeeded()
            Thread.sleep(2_000)
            clickText("Send")
            passGate()
            save("m3-send-dark.png")
            clickText("Receive")
            Thread.sleep(2_000)
            save("m3-receive-dark.png")
            clickText("Swap")
            passGate()
            Thread.sleep(1_000)
            save("m3-swap-dark.png")
            clickText("Portfolio")
            unlockIfNeeded()
            clickText("Collectibles")
            Thread.sleep(3_000)
            save("m3-collectibles-dark.png")
            clickText("Assets")
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            save("m3-search-dark.png")
            backKey()
        }
        log("DONE create-class")
    }
}

@OptIn(ExperimentalTestApi::class)
class Makeover3ImportCaptureTest : Makeover3CaptureBase() {

    @Test
    fun captureImportHistorySections() {
        importWallet()
        log("OK import-to-home")

        section("tx-detail") {
            openActivity()
            save("m3-activity-import.png")
            // Public test-mnemonic dust history: first sent row.
            if (hasTextNow("Sent CELO")) {
                clickText("Sent CELO")
            } else {
                val rows = rule.onAllNodesWithText("Received", substring = true)
                rows[0].performClick()
                Thread.sleep(1_500)
            }
            Thread.sleep(2_000)
            save("m3-tx-detail.png")
            back()
        }

        section("activity-sheets") {
            openActivity()
            if (rule.onAllNodes(hasTestTag("activity-filters")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("activity-filters")
                Thread.sleep(1_500)
                save("m3-sheet-activity-filters.png")
                backKey()
            }
            if (hasTextNow("Export")) {
                clickText("Export")
                Thread.sleep(1_500)
                save("m3-sheet-activity-export.png")
                backKey()
            }
            back()
        }

        section("dapp-detail") {
            openBrowser()
            Thread.sleep(2_000)
            if (hasTextNow("Uniswap")) {
                clickText("Uniswap")
                Thread.sleep(2_000)
                save("m3-dapp-detail.png")
                back()
            } else {
                log("NOTE Uniswap row not visible on DApps")
                save("m3-dapp-detail-missing.png")
            }
            back()
        }

        section("defense-report") {
            openSettingsHub()
            clickTag("settings-hub-security")
            Thread.sleep(1_000)
            clickText("Safety report")
            Thread.sleep(2_000)
            save("m3-defense.png")
            back()
            back()
        }

        section("nonevm-detail") {
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field").performTextInput("Bitcoin")
            Thread.sleep(3_000)
            val btc = rule.onAllNodesWithText("Bitcoin")
            log("bitcoin nodes=${btc.fetchSemanticsNodes().size}")
            if (btc.fetchSemanticsNodes().size > 1) {
                btc[1].performClick()
                Thread.sleep(4_000)
                save("m3-nonevm-detail.png")
                back()
            } else {
                save("m3-nonevm-search.png")
                back()
            }
        }

        section("token-dark-activity-dark") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark")
            back()
            clickText("Portfolio")
            unlockIfNeeded()
            Thread.sleep(2_000)
            openActivity()
            save("m3-activity-dark.png")
            back()
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field").performTextInput("Ethereum")
            Thread.sleep(3_000)
            val eth = rule.onAllNodesWithText("Ethereum")
            if (eth.fetchSemanticsNodes().size > 1) {
                eth[1].performClick()
                Thread.sleep(4_000)
                save("m3-token-dark.png")
                back()
            }
        }
        log("DONE import-class")
    }
}
