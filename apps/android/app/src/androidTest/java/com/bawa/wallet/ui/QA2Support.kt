package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import java.io.File
import java.io.FileOutputStream

/**
 * QA2 pass support: defensive step runner + captures. Every step is
 * wrapped so one failed navigation logs and the tour continues; the
 * step log is written next to the captures for the register.
 *
 * JOB5-WAVE3J2 (F-01): the wrap no longer swallows the verdict.
 * A failed step (or a failed capture inside one) is RECORDED in
 * [failures] as well as logged, and [flushLog] — the last call of
 * every QA2 tour method — rethrows the recorded failures as one
 * aggregate AssertionError AFTER the log file is written. The
 * consuming classes also assert in an @After teardown via
 * [assertNoFailures], so a tour method that never reaches its
 * flushLog still cannot pass with recorded failures pending.
 * Capture behaviour is unchanged: steps still run to completion,
 * screenshots and logs are still produced exactly as before —
 * the tour simply fails at completion when any step failed.
 */
@OptIn(ExperimentalTestApi::class)
object QA2 {
    const val PASSWORD = "test-password-1"
    val MNEMONIC = List(23) { "abandon" }.joinToString(" ") + " art"
    const val OWN_EVM = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    const val VITALIK = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private val log = StringBuilder()

    /**
     * JOB5-WAVE3J2 (F-01): recorded step/save failures, in the
     * order they happened. [step] and [save] append here on
     * every catch; [flushLog] and [assertNoFailures] drain the
     * list by rethrowing it as an aggregate AssertionError.
     */
    private val failures = mutableListOf<String>()

    /** Snapshot of the failures recorded since the last drain. */
    fun recordedFailures(): List<String> = synchronized(failures) { failures.toList() }

    private fun recordFailure(entry: String) {
        synchronized(failures) { failures.add(entry) }
    }

    /**
     * The class-level final assertion for QA2 tours: throws an
     * aggregate AssertionError naming every recorded failure,
     * or does nothing when the tour was clean. Draining is
     * deliberate — the failures are consumed by the throw, so
     * a later tour method in the same process starts clean
     * (and a method that already failed in [flushLog] does not
     * fail a second time in its @After teardown).
     */
    fun assertNoFailures(context: String) {
        val drained = synchronized(failures) {
            val copy = failures.toList()
            failures.clear()
            copy
        }
        if (drained.isNotEmpty()) {
            throw AssertionError(
                "QA2 tour '$context' recorded ${drained.size} failed step(s)/save(s):\n" +
                    drained.joinToString("\n"),
            )
        }
    }

    fun dir(): File {
        val d = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        return File(d, "qa2").apply { mkdirs() }
    }

    fun note(msg: String) {
        log.append(msg).append('\n')
    }

    fun flushLog(name: String) {
        File(dir(), "$name-log.txt").writeText(log.toString())
        log.clear()
        // JOB5-WAVE3J2 (F-01): the log is safely on disk first —
        // the evidence is preserved exactly as before — and only
        // then does the tour's verdict surface: any step or save
        // recorded as failed since the last drain fails the
        // consuming test method here, at completion.
        assertNoFailures(name)
    }

    fun step(name: String, block: () -> Unit) {
        try {
            block()
            note("STEP OK: $name")
        } catch (t: Throwable) {
            val entry = "STEP FAIL: $name :: ${t.javaClass.simpleName}: ${t.message?.take(220)}"
            note(entry)
            recordFailure(entry)
        }
    }

    fun save(rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>, name: String) {
        try {
            val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            for (i in roots.indices) {
                val bitmap = rule.onAllNodes(isRoot())[i].captureToImage().asAndroidBitmap()
                val suffix = if (roots.size > 1) "-r$i" else ""
                FileOutputStream(File(dir(), "$name$suffix.png")).use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            note("SAVE OK: $name (roots=${roots.size})")
        } catch (t: Throwable) {
            // JOB5-WAVE3J2 (F-01): a failed capture is recorded
            // too — otherwise a step whose only failure was its
            // screenshot would still report STEP OK and pass.
            val entry = "SAVE FAIL: $name :: ${t.javaClass.simpleName}: ${t.message?.take(200)}"
            note(entry)
            recordFailure(entry)
        }
    }

    /** Bottom-nav tap: the nav item is the lowest node carrying the label. */
    fun tapNav(rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>, label: String) {
        val nodes = rule.onAllNodesWithText(label).fetchSemanticsNodes()
        val idx = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText(label)[idx].performClick()
    }

    /**
     * Current IA (VA-31): Accounts/Contacts/Approvals/About
     * live in More only, Discover is the Browser tab, and
     * the Settings hub (More > Settings) carries only
     * security/appearance/currency/networks/advanced.
     * [openRow] dispatches on the tag's home so a tour leg
     * naming the current row reaches the same destination
     * the removed hub row used to reach.
     */
    fun openRow(
        rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>,
        tag: String,
    ) {
        when {
            tag.startsWith("more-") -> {
                rule.onNodeWithTag("nav-more").performClick()
                sleep(1_000)
                runCatching {
                    rule.onAllNodes(hasScrollAction())[0]
                        .performScrollToNode(hasTestTag(tag))
                    sleep(500)
                }
                runCatching { rule.onNodeWithTag(tag).performScrollTo() }
                rule.onNodeWithTag(tag).performClick()
            }
            tag.startsWith("nav-") -> rule.onNodeWithTag(tag).performClick()
            else -> {
                openSettingsHub(rule)
                runCatching {
                    rule.onAllNodes(hasScrollAction())[0]
                        .performScrollToNode(hasTestTag(tag))
                    sleep(500)
                }
                runCatching { rule.onNodeWithTag(tag).performScrollTo() }
                rule.onNodeWithTag(tag).performClick()
            }
        }
        sleep(1_300)
        rule.waitForIdle()
    }

    /** More tab -> Settings row -> the five-row hub. */
    fun openSettingsHub(
        rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>,
    ) {
        rule.onNodeWithTag("nav-more").performClick()
        sleep(1_000)
        runCatching { rule.onNodeWithTag("more-settings").performScrollTo() }
        rule.onNodeWithTag("more-settings").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        sleep(600)
    }

    fun unlockIfNeeded(rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>) {
        // Poll up to ~10 s: a cold start may still be composing the
        // unlock screen (or home) when the drive begins.
        var locked = false
        var tries = 0
        while (tries < 20) {
            val home = rule.homeTotalNodes()
                .fetchSemanticsNodes().isNotEmpty()
            if (home) return
            locked = rule.onAllNodesWithText("Unlock with fingerprint")
                .fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("Password").fetchSemanticsNodes().isNotEmpty()
            if (locked) break
            sleep(500)
            tries++
        }
        if (locked) {
            rule.onNode(hasSetTextAction()).performTextInput(PASSWORD)
            // The unlock CTA is the node whose text is exactly "Unlock".
            val candidates = rule.onAllNodesWithText("Unlock").fetchSemanticsNodes()
            if (candidates.isNotEmpty()) {
                rule.onAllNodesWithText("Unlock")[0].performClick()
            }
            rule.waitForHomeTotal(20_000)
        }
    }

    fun importWallet(rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>) {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(MNEMONIC)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(PASSWORD)
        fields[1].performTextInput(PASSWORD)
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasTestTag("ready-skip"), 15_000
        )
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(25_000)
    }

    fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }
}
