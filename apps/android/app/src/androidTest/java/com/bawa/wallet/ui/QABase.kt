package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.bawa.wallet.MainActivity
import java.io.File
import java.io.FileOutputStream

/**
 * QA pass (7 Dec 2026): shared drive helpers for the
 * full-section screenshot audit. Harness-only file —
 * no product code. Captures land in the app's external
 * files dir and are pulled to tourQA/.
 *
 * JOB5-WAVE3J2 (F-01, QABase leg): swallowed navigation
 * failures are no longer free. [qaBack] (and the in-app-back
 * tap in [qaTapInAppBack]) still swallow so a capture journey
 * can continue and record the state it finds — but every
 * swallow is now RECORDED in [QaNavFailures], and every
 * consuming tour class asserts the registry empty in an
 * @After teardown via [qaAssertNoNavFailures]. A tour that
 * ends with recorded navigation failures therefore FAILS at
 * completion, while its captures are produced exactly as
 * before.
 */

/**
 * JOB5-WAVE3J2 (F-01): registry of navigation failures that
 * the QA tour helpers swallowed on purpose. Drained by
 * [assertNoFailures], which rethrows them as one aggregate
 * AssertionError (the drain means a tour that already failed
 * on them does not poison the next tour in the process).
 */
object QaNavFailures {
    private val failures = mutableListOf<String>()

    fun record(context: String, t: Throwable) {
        synchronized(failures) {
            failures.add(
                "$context :: ${t.javaClass.simpleName}: ${t.message?.take(220)}",
            )
        }
    }

    /** Snapshot of the failures recorded since the last drain. */
    fun recorded(): List<String> = synchronized(failures) { failures.toList() }

    fun assertNoFailures(context: String) {
        val drained = synchronized(failures) {
            val copy = failures.toList()
            failures.clear()
            copy
        }
        if (drained.isNotEmpty()) {
            throw AssertionError(
                "QA tour '$context' recorded ${drained.size} swallowed navigation failure(s):\n" +
                    drained.joinToString("\n"),
            )
        }
    }
}

/**
 * F5 (DL-003 residual): the ONLY sanctioned swallow in QA
 * tour files. A leg wrapped here still lets the tour continue
 * and capture what it finds, but any failure is recorded in
 * [QaNavFailures] and the class's @After
 * [qaAssertNoNavFailures] fails the tour at completion.
 * Bare `runCatching` in a QA tour file is a defect (it made
 * tours pass with every leg failed); the two best-effort
 * scrolls inside [qaOpenSettingsSub] are the documented
 * exception — the click that follows them is the assertion.
 */
fun qaRunCatching(context: String, block: () -> Unit) {
    try {
        block()
    } catch (t: Throwable) {
        QaNavFailures.record(context, t)
    }
}

/** The @After final assertion for QABase tour classes. */
fun qaAssertNoNavFailures(context: String) {
    QaNavFailures.assertNoFailures(context)
}
typealias QaRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>

val QA_MNEMONIC: String = List(23) { "abandon" }.joinToString(" ") + " art"
const val QA_PASSWORD = "test-password-1"
const val QA_VITALIK = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

@OptIn(ExperimentalTestApi::class)
fun qaSave(rule: QaRule, name: String) {
    rule.waitForIdle()
    // A dialog/sheet window adds a second compose root;
    // onRoot() then throws. Fall back to the last root
    // (the topmost window) so sheet states still capture.
    val bitmap = runCatching { rule.onRoot().captureToImage().asAndroidBitmap() }
        .getOrElse {
            val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            rule.onAllNodes(isRoot())[roots.size - 1].captureToImage().asAndroidBitmap()
        }
    val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        .targetContext.getExternalFilesDir(null)
    FileOutputStream(File(dir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

fun qaSleep(ms: Long) = Thread.sleep(ms)

/**
 * F5 (DL-211): condition wait replacing fixed data-arrival
 * sleeps. Returns true when any of [texts] appears within
 * [timeoutMs]; false on timeout (the caller captures the
 * state it finds — a quote that never arrived is evidence,
 * and the surrounding qaRunCatching leg records failures of
 * the drive itself). Polls semantics, never sleeps blind.
 */
@OptIn(ExperimentalTestApi::class)
fun qaWaitForAnyText(
    rule: QaRule,
    texts: List<String>,
    timeoutMs: Long = 15_000,
): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (texts.any {
                rule.onAllNodesWithText(it, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        ) {
            return true
        }
        qaSleep(250)
    }
    return false
}

/**
 * F5 (DL-047): THE shared capture implementation. 123
 * instrumented classes each carried a byte-equivalent
 * private save() (capture root, write PNG to the external
 * files dir); they now delegate here. Works for both
 * activity rules and harness compose rules, and inherits
 * [qaSave]'s multi-root fallback via the same logic.
 */
@OptIn(ExperimentalTestApi::class)
fun saveRootCapture(
    rule: androidx.compose.ui.test.junit4.ComposeTestRule,
    name: String,
) {
    rule.waitForIdle()
    val bitmap = runCatching { rule.onRoot().captureToImage().asAndroidBitmap() }
        .getOrElse {
            val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            rule.onAllNodes(isRoot())[roots.size - 1].captureToImage().asAndroidBitmap()
        }
    val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        .targetContext.getExternalFilesDir(null)
    FileOutputStream(File(dir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

/**
 * F5 (DL-047): THE shared bottom-nav tap (43 copies): tap
 * the lowest node carrying [label] (the nav bar item, not a
 * same-text row above it), then settle.
 */
@OptIn(ExperimentalTestApi::class)
fun tapBottomNav(
    rule: androidx.compose.ui.test.junit4.ComposeTestRule,
    label: String,
) {
    // C4 adaptation: bottom nav is Home/Send/Swap/Browser/More.
    // Legacy labels map onto it: Portfolio -> Home tab;
    // Settings -> More tab, then the Settings row.
    if (label == "Settings") {
        tapBottomNav(rule, "More")
        rule.waitUntilExactlyOneExists(hasText("Settings"), 10_000)
        rule.onNodeWithText("Settings").performClick()
        qaSleep(1_200)
        return
    }
    val effective = if (label == "Portfolio") "Home" else label
    val nodes = rule.onAllNodesWithText(effective).fetchSemanticsNodes()
    val navIndex = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.bottom } ?: 0
    rule.onAllNodesWithText(effective)[navIndex].performClick()
    qaSleep(1_200)
}

@OptIn(ExperimentalTestApi::class)
fun qaTapNav(rule: QaRule, label: String) {
    // C4 adaptation: see tapBottomNav.
    if (label == "Settings") {
        qaTapNav(rule, "More")
        rule.waitUntilExactlyOneExists(hasText("Settings"), 10_000)
        rule.onNodeWithText("Settings").performClick()
        qaSleep(1_200)
        return
    }
    val effective = if (label == "Portfolio") "Home" else label
    val nodes = rule.onAllNodesWithText(effective).fetchSemanticsNodes()
    val navIndex = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.bottom } ?: 0
    rule.onAllNodesWithText(effective)[navIndex].performClick()
    qaSleep(1_200)
}

@OptIn(ExperimentalTestApi::class)
fun qaImport(rule: QaRule) {
    rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
    rule.onNodeWithText("Import recovery phrase").performClick()
    rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
    rule.onNode(hasSetTextAction()).performTextInput(QA_MNEMONIC)
    rule.onNodeWithText("Continue").performClick()
    rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
    val fields = rule.onAllNodes(hasSetTextAction())
    fields[0].performTextInput(QA_PASSWORD)
    fields[1].performTextInput(QA_PASSWORD)
    rule.onNodeWithText("Create wallet").performClick()
    rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
    rule.onNodeWithTag("ready-skip").performClick()
    rule.waitForHomeTotal(30_000)
    qaSleep(3_000)
}

/** If the lock screen is showing, unlock with the QA password. */
@OptIn(ExperimentalTestApi::class)
fun qaUnlockIfLocked(rule: QaRule) {
    qaSleep(800)
    val locked = rule.onAllNodesWithText("Unlock").fetchSemanticsNodes().isNotEmpty() &&
        rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
    if (locked) {
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA_PASSWORD)
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(30_000)
        qaSleep(2_000)
    }
}

@OptIn(ExperimentalTestApi::class)
fun qaBack() {
    // Swallowed on purpose: at a tab root a system back
    // exits the app, and a capture journey should record
    // the state it finds rather than die on a miscounted
    // back. JOB5-WAVE3J2 (F-01): the swallow is now recorded
    // in QaNavFailures and the consuming tour fails at
    // completion (its @After teardown) if any were recorded —
    // the journey still continues and captures as before.
    try {
        androidx.test.espresso.Espresso.pressBack()
    } catch (t: Throwable) {
        QaNavFailures.record("qaBack", t)
    }
    qaSleep(900)
}

/** Poll until a node with [text] exists (or timeout); returns success. */
@OptIn(ExperimentalTestApi::class)
fun qaWaitTextExists(rule: QaRule, text: String, timeoutMs: Long, substring: Boolean = false): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()) {
            return true
        }
        qaSleep(400)
    }
    return false
}

/**
 * Return to the Portfolio home from wherever the journey
 * is: in-app "← Back" affordances first, the bottom nav
 * when visible, a guarded system back as the last resort.
 */
@OptIn(ExperimentalTestApi::class)
fun qaGoHome(rule: QaRule) {
    repeat(5) {
        if (rule.homeTotalNodes()
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            qaSleep(800)
            return
        }
        val inAppBack = rule.onAllNodesWithText("← Back").fetchSemanticsNodes()
        if (inAppBack.isNotEmpty()) {
            rule.onAllNodesWithText("← Back")[0].performClick()
            qaSleep(1_000)
        } else if (rule.onAllNodesWithText("Home").fetchSemanticsNodes().isNotEmpty()) {
            qaTapNav(rule, "Home")
            qaSleep(800)
            return
        } else {
            qaBack()
        }
    }
}

/** Tap the first node carrying [text] (topmost on screen). */
@OptIn(ExperimentalTestApi::class)
fun qaTapText(rule: QaRule, text: String, substring: Boolean = false) {
    val nodes = rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes()
    val idx = nodes.indices.minByOrNull { nodes[it].boundsInWindow.top } ?: 0
    rule.onAllNodesWithText(text, substring = substring)[idx].performClick()
    qaSleep(1_200)
}

@OptIn(ExperimentalTestApi::class)
fun qaOpenSettingsSub(rule: QaRule, tag: String) {
    // IA (VA-31): Accounts/Contacts/Approvals live in More
    // only and Discover is the Browser tab; only the five
    // settings rows are hub rows. Dispatch on the tag's home
    // so a caller naming the current row lands on the same
    // destination the removed hub row used to reach.
    when {
        tag.startsWith("more-") -> qaOpenMoreRow(rule, tag)
        tag.startsWith("nav-") -> {
            rule.onNodeWithTag(tag).performClick()
            qaSleep(1_500)
        }
        else -> {
            // Hub rows below the fold are uncomposed until
            // the container scrolls to them; scroll, then tap.
            runCatching {
                rule.onAllNodes(hasScrollAction())[0]
                    .performScrollToNode(hasTestTag(tag))
                qaSleep(500)
            }
            runCatching { rule.onNodeWithTag(tag).performScrollTo() }
            rule.onNodeWithTag(tag).performClick()
            qaSleep(1_500)
        }
    }
}

/** More tab -> one More row (more-accounts/contacts/...). */
@OptIn(ExperimentalTestApi::class)
fun qaOpenMoreRow(rule: QaRule, tag: String) {
    rule.onNodeWithTag("nav-more").performClick()
    qaSleep(1_000)
    runCatching {
        rule.onAllNodes(hasScrollAction())[0]
            .performScrollToNode(hasTestTag(tag))
        qaSleep(500)
    }
    runCatching { rule.onNodeWithTag(tag).performScrollTo() }
    rule.onNodeWithTag(tag).performClick()
    qaSleep(1_500)
}

/** More tab -> Settings row -> the five-row Settings hub. */
@OptIn(ExperimentalTestApi::class)
fun qaOpenSettingsHub(rule: QaRule) {
    qaOpenMoreRow(rule, "more-settings")
}

/** Discover's current home: the Browser bottom-nav tab. */
@OptIn(ExperimentalTestApi::class)
fun qaOpenBrowser(rule: QaRule) {
    rule.onNodeWithTag("nav-browser").performClick()
    qaSleep(1_500)
}

/**
 * Scroll a lazy list until [tag] is composed, then tap it.
 * Footer rows (activity-open, positions-open) are not
 * composed until scrolled into view — a plain
 * performScrollTo on the tag throws while uncomposed
 * (PR6's proven idiom).
 */
@OptIn(ExperimentalTestApi::class)
fun qaScrollToTagAndTap(rule: QaRule, tag: String) {
    rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasTestTag(tag))
    qaSleep(1_200)
    rule.onNodeWithTag(tag).performClick()
    qaSleep(1_500)
}

/** Same scroll-into-composition treatment for a home row found by its text. */
@OptIn(ExperimentalTestApi::class)
fun qaTapHomeText(rule: QaRule, text: String) {
    rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text))
    qaSleep(1_200)
    qaTapText(rule, text)
}

/** Tap the in-app "← Back" affordance when one is on screen. */
@OptIn(ExperimentalTestApi::class)
fun qaTapInAppBack(rule: QaRule): Boolean {
    // Current top bars carry an icon back (content
    // description "Back"), not the old "← Back" text.
    val iconBacks = rule.onAllNodes(hasContentDescription("Back"))
        .fetchSemanticsNodes()
    if (iconBacks.isNotEmpty()) {
        try {
            rule.onAllNodes(hasContentDescription("Back"))[0].performClick()
        } catch (t: Throwable) {
            QaNavFailures.record("qaTapInAppBack", t)
        }
        qaSleep(1_000)
        return true
    }
    val backs = rule.onAllNodesWithText("← Back").fetchSemanticsNodes()
    if (backs.isEmpty()) return false
    // JOB5-WAVE3J2 (F-01): same accounting as qaBack — a
    // failed in-app-back tap is recorded, not silently lost;
    // the Boolean result and the journey are unchanged.
    try {
        rule.onAllNodesWithText("← Back")[0].performClick()
    } catch (t: Throwable) {
        QaNavFailures.record("qaTapInAppBack", t)
    }
    qaSleep(1_000)
    return true
}
