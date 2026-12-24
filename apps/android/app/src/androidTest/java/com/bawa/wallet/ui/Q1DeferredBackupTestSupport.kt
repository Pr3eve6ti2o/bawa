package com.bawa.wallet.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Q1 (Bawa, 7 Dec 2026) verification drives — written
 * for the VM verification run, per branches/
 * Q1-postponed-backup.md's list:
 *  - the deferred onboarding end-to-end (defer at
 *    BACKUP_INTRO, no quiz walked, usable vault, GENTLE
 *    reminder on Home, POSTPONED line in Settings);
 *  - the reminder ladder (per-appearance dismissal, FIRM
 *    at the dismissal limit, URGENT on a seeded 8-day-old
 *    postponement);
 *  - completion from the reminder route and from
 *    Settings directly (password stage -> shipped backup
 *    -> shipped quiz -> payload flips to VERIFIED).
 * Classes run one per process with a pm clear between.
 */

internal typealias AppRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>

// F5 (DL-209): split from Q1DeferredBackupTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

internal fun q1SaveCapture(rule: AppRule, name: String) {
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    val dir = InstrumentationRegistry.getInstrumentation()
        .targetContext.getExternalFilesDir(null)
    FileOutputStream(File(dir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

internal fun tapNav(rule: AppRule, label: String) {
    val nodes = rule.onAllNodesWithText(label).fetchSemanticsNodes()
    val navIndex = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.bottom } ?: 0
    rule.onAllNodesWithText(label)[navIndex].performClick()
    rule.waitForIdle()
}

internal fun allTexts(rule: AppRule): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
        node.children.forEach(::walk)
    }
    walk(rule.onRoot().fetchSemanticsNode())
    return out
}

internal val cellPattern = Regex("""^(\d+)\.\s+(.+)$""")
internal val wordPattern = Regex("""[a-z]+""")

/** Grid cells as position (1-based) -> content. Only
 *  word-shaped contents (a BIP-39 word, the mask, or the
 *  quiz's "?") count — the Settings screen carries other
 *  numbered sentences that must not enter the map. */
internal fun gridCells(rule: AppRule): Map<Int, String> =
    allTexts(rule).mapNotNull { text ->
        cellPattern.matchEntire(text)?.let { m ->
            val content = m.groupValues[2]
            if (content == "?" || content == "••••••" ||
                wordPattern.matches(content)
            ) {
                m.groupValues[1].toInt() to content
            } else {
                null
            }
        }
    }.toMap()

internal fun tapChipUntil(
    rule: AppRule,
    text: String,
    slotIndex: Int,
    expectedCell: String,
    passedCheck: () -> Boolean,
) {
    val count = rule.onAllNodesWithText(text).fetchSemanticsNodes().size
    for (i in 0 until count) {
        rule.onAllNodesWithText(text)[i].performScrollTo()
        rule.onAllNodesWithText(text)[i].performClick()
        rule.waitForIdle()
        if (gridCells(rule)[slotIndex + 1] == expectedCell) return
        // A correct FINAL pick passes the quiz and the
        // stage flips — the grid is gone, which is the
        // pick's success, not its failure.
        if (passedCheck()) return
    }
    throw AssertionError("chip '$text' never filled slot ${slotIndex + 1}")
}

/** The deferred create journey: Welcome -> BACKUP_INTRO
 *  -> defer -> PASSWORD -> ready -> Home. Ends on Home
 *  with the GENTLE reminder up. */
@OptIn(ExperimentalTestApi::class)
internal fun deferredCreate(rule: AppRule, introCapture: String? = null) {
    rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
    rule.onNodeWithText("Create new wallet").performClick()
    // Step 1 of 4: BACKUP_INTRO — the deferral is offered
    // here, before the phrase is ever shown.
    rule.waitUntilExactlyOneExists(hasText("Step 1 of 4"), 10_000)
    rule.onNodeWithTag("backup-intro-defer").assertExists()
    if (introCapture != null) q1SaveCapture(rule, introCapture)
    rule.onNodeWithTag("backup-intro-defer").performClick()
    // Straight to the password step: no BACKUP, no QUIZ
    // was walked (the header is the create path's own
    // "Step 4 of 4", per the branch file's record).
    rule.waitUntilExactlyOneExists(hasText("Step 4 of 4"), 10_000)
    val fields = rule.onAllNodes(hasSetTextAction())
    fields[0].performTextInput("test-password-1")
    fields[1].performTextInput("test-password-1")
    rule.onNodeWithText("Create wallet").performScrollTo()
    rule.onNodeWithText("Create wallet").performClick()
    rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
    rule.onNodeWithTag("ready-skip").performClick()
    rule.waitForHomeTotal(20_000)
    // The reminder is on Home at the gentle rung.
    rule.waitUntilExactlyOneExists(hasTestTag("backup-reminder"), 15_000)
}

@OptIn(ExperimentalTestApi::class)
internal fun openSecurity(rule: AppRule) {
    tapNav(rule, "Settings")
    rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
    rule.onNodeWithTag("settings-hub-security").performScrollTo()
    rule.onNodeWithTag("settings-hub-security").performClick()
    rule.waitUntilExactlyOneExists(
        hasText("Defense System report", substring = true), 10_000,
    )
}

internal fun statusLineText(rule: AppRule): String {
    val node = rule.onNodeWithTag("backup-status-line").fetchSemanticsNode()
    return node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: ""
}

/** Types into the completion flow's password field: the
 *  text field placed immediately above the verify
 *  button (the section carries no field tag of its own). */
internal fun inputCompletionPassword(rule: AppRule, password: String) {
    rule.onNodeWithTag("backup-complete-verify").performScrollTo()
    rule.waitForIdle()
    val verifyBounds = rule.onNodeWithTag("backup-complete-verify")
        .fetchSemanticsNode().boundsInWindow
    val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
    val placed = fields.indices.filter { fields[it].boundsInWindow.height > 0 }
    val idx = placed.minByOrNull {
        abs(fields[it].boundsInWindow.bottom - verifyBounds.top)
    } ?: throw AssertionError("no placed text field near the verify button")
    rule.onAllNodes(hasSetTextAction())[idx].performTextInput(password)
    rule.waitForIdle()
}

/** The Settings completion flow, from the Backup section
 *  with the POSTPONED line showing: password (wrong, then
 *  right) -> shipped backup -> shipped quiz -> VERIFIED. */
@OptIn(ExperimentalTestApi::class)
internal fun completeBackupFromSecurity(rule: AppRule, capturePrefix: String) {
    rule.onNodeWithTag("backup-status-line").performScrollTo()
    rule.onNodeWithText(BackupStatusPolicy.POSTPONED_LINE).assertExists()
    rule.onNodeWithTag("backup-complete-start").performScrollTo()
    rule.onNodeWithTag("backup-complete-start").performClick()

    // Stage 1: the reveal funnel's password discipline.
    rule.waitUntilExactlyOneExists(
        hasText("Enter your wallet password to reveal the phrase."), 10_000,
    )
    q1SaveCapture(rule, "$capturePrefix-password.png")
    inputCompletionPassword(rule, "wrong-password-9")
    rule.onNodeWithTag("backup-complete-verify").performClick()
    rule.waitUntilExactlyOneExists(
        hasText("Wrong password — the phrase stays hidden."), 10_000,
    )
    assertTrue(
        "a wrong password must reveal nothing",
        rule.onAllNodesWithTag("backup-reveal").fetchSemanticsNodes().isEmpty(),
    )
    // The field was cleared by the attempt; the correct
    // password advances to the words.
    inputCompletionPassword(rule, "test-password-1")
    rule.onNodeWithTag("backup-complete-verify").performClick()

    // Stage 2: the shipped backup step, verbatim.
    rule.waitUntilExactlyOneExists(hasTestTag("backup-reveal"), 10_000)
    rule.onNodeWithTag("backup-reveal").performScrollTo()
    rule.onNodeWithTag("backup-reveal").performClick()
    rule.waitForIdle()
    val words = (1..24).map { pos -> gridCells(rule).getValue(pos) }
    q1SaveCapture(rule, "$capturePrefix-words.png")
    rule.onNodeWithTag("backup-ack").performScrollTo().performClick()
    rule.onNodeWithText("I\'ve written them down").performScrollTo()
    rule.waitUntil(10_000) {
        try {
            rule.onNodeWithText("I've written them down")
                .assertIsEnabled(); true
        } catch (e: AssertionError) { false }
    }
    rule.onNodeWithText("I've written them down").performClick()

    // Stage 3: the shipped quiz, verbatim.
    rule.waitUntil(10_000) { gridCells(rule).containsValue("?") }
    q1SaveCapture(rule, "$capturePrefix-quiz.png")
    val slots = gridCells(rule).filterValues { it == "?" }.keys.map { it - 1 }.sorted()
    assertEquals(4, slots.size)
    for (slot in slots) {
        tapChipUntil(rule, words[slot], slot, words[slot]) {
            // The pass signal: the quiz unmounts and the
            // payload re-read flips the status line to
            // VERIFIED (a verified vault renders no
            // completion block at all, so the start button
            // never reappears — the first version of this
            // check looked for it and could never fire;
            // verification record).
            runCatching {
                rule.waitUntil(6_000) {
                    statusLineText(rule) == BackupStatusPolicy.VERIFIED_LINE
                }
            }.isSuccess
        }
    }
    // Passing rewrites the record: the section renders
    // the VERIFIED line and the completion flow is gone.
    rule.waitUntil(15_000) {
        statusLineText(rule) == BackupStatusPolicy.VERIFIED_LINE
    }
    assertTrue(
        "the completion flow must be gone once verified",
        rule.onAllNodesWithTag("backup-complete-start").fetchSemanticsNodes().isEmpty(),
    )
    rule.onNodeWithTag("backup-status-line").performScrollTo()
    q1SaveCapture(rule, "$capturePrefix-verified.png")
}
