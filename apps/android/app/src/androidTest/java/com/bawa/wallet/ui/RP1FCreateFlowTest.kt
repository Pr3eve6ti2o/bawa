package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
import com.bawa.wallet.ui.screens.BackupContent
import com.bawa.wallet.ui.screens.QuizContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

private val rp1fWords = listOf(
    "legal", "winner", "thank", "year", "wave", "sausage",
    "worth", "useful", "legal", "winner", "thank", "yellow",
    "voyage", "together", "obtain", "token", "rare", "horror",
    "glance", "profit", "yellow", "vibrant", "theory", "vintage",
)

private fun saveCapture(
    rule: androidx.compose.ui.test.junit4.ComposeTestRule,
    name: String,
) {
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    val dir = androidx.test.platform.app.InstrumentationRegistry
        .getInstrumentation().targetContext.getExternalFilesDir(null)
    FileOutputStream(File(dir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}

/**
 * RP1F harness: the latched backup reveal and the humane
 * quiz, driven as compositions (the real-app drive is
 * RP1FCreateFlowRealAppTest below). The latch replaces
 * G31b's hold: covered by default, a tap reveals and the
 * words STAY, Hide re-covers, the auto-relock re-covers,
 * and the reveal control is a real button with a click
 * semantics action (RP1-7). The quiz: fixed slots, a wrong
 * pick clears alone, correct picks survive, non-slot words
 * are masked (RP1-3, RP1-4).
 */
class RP1FBackupQuizHarnessTest {

    @get:Rule
    val rule = createComposeRule()

    private fun wordNodes(): Int =
        rule.onAllNodesWithText("1. legal", substring = true).fetchSemanticsNodes().size

    private fun renderBackup(dark: Boolean = false, relockMs: Long = RevealLatchPolicy.RELOCK_MS) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface {
                    Column(modifier = Modifier.padding(16.dp)) {
                        BackupContent(words = rp1fWords, onContinue = {}, relockMs = relockMs)
                    }
                }
            }
        }
    }

    @Test
    fun latchRevealsStaysAndHides() {
        renderBackup()
        // Covered by default; the reveal is a button with a
        // click action (TalkBack / switch operable, RP1-7).
        rule.onNodeWithText("Reveal words").assertIsDisplayed()
        rule.onNodeWithTag("backup-reveal").assertHasClickAction()
        assertEquals(0, wordNodes())
        rule.onNodeWithText("I've written them down").assertIsNotEnabled()
        saveCapture(rule, "rp1f-backup-covered-light.png")

        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        // Latched: the words are up with no press maintained,
        // and having seen them enables Continue (B16's rule).
        rule.onNodeWithText("1. legal", substring = true).assertExists()
        rule.onNodeWithText("Hide words").assertIsDisplayed()
        // R4 ack: seen is not enough — consequence ticked too.
        rule.onNodeWithText("I've written them down").assertIsNotEnabled()
        rule.onNodeWithTag("backup-ack").performClick()
        // Seen-latch minimum (2 s) must also elapse.
        rule.waitUntil(10_000) {
            try {
                rule.onNodeWithText("I've written them down").assertIsEnabled(); true
            } catch (e: AssertionError) {
                false
            }
        }
        saveCapture(rule, "rp1f-backup-revealed-light.png")

        rule.onNodeWithTag("backup-hide").performClick()
        rule.waitForIdle()
        assertEquals(0, wordNodes())
    }

    @Test
    fun autoRelockRecovers() {
        renderBackup(relockMs = 1_000)
        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        assertTrue(wordNodes() > 0)
        // The latch's own timer re-covers (a shortened relock
        // stands in for the pinned 60 s).
        rule.waitUntil(5_000) { wordNodes() == 0 }
        rule.onNodeWithText("Reveal words").assertIsDisplayed()
    }

    @Test
    fun latchRendersInDarkTheme() {
        renderBackup(dark = true)
        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1. legal", substring = true).assertExists()
        saveCapture(rule, "rp1f-backup-revealed-dark.png")
    }

    @Test
    fun quizWrongPickClearsOnlyThatPick() {
        // A dealt session with known slots/chips: slots
        // 2 (thank), 9 (winner), 15 (token), 21 (vibrant);
        // chips zebra(decoy), thank, winner, token, vibrant, cactus(decoy).
        val session = QuizSession(
            slots = listOf(2, 9, 15, 21),
            chips = listOf("zebra", "thank", "winner", "token", "vibrant", "cactus"),
        )
        var passed = false
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    Column(
                        modifier = Modifier.padding(16.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        QuizContent(
                            words = rp1fWords,
                            session = session,
                            onPassed = { passed = true },
                            onBack = {},
                        )
                    }
                }
            }
        }
        // RP1-4: the words the quiz is not testing are masked.
        assertEquals(
            0,
            rule.onAllNodesWithText("1. legal", substring = true).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("4. year", substring = true).fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("3. ?", substring = true).assertExists()
        saveCapture(rule, "rp1f-quiz-masked-light.png")

        // One deliberate wrong pick (the decoy, into slot 2)
        // and three correct ones.
        tapChip("zebra")
        tapChip("winner")
        tapChip("token")
        tapChip("vibrant")
        rule.waitForIdle()

        // The failure names the wrong position; only that
        // pick cleared; the correct picks survive in place;
        // the slots did not move.
        rule.onNodeWithText("Word 3 doesn't match", substring = true).assertExists()
        assertEquals(setOf(2), session.wrongSlots)
        assertEquals(1, session.attempts)
        assertEquals(mapOf(9 to 2, 15 to 3, 21 to 4), session.picks)
        assertEquals(listOf(2, 9, 15, 21), session.slots)
        rule.onNodeWithText("10. winner", substring = true).assertExists()
        rule.onNodeWithText("16. token", substring = true).assertExists()
        rule.onNodeWithText("22. vibrant", substring = true).assertExists()
        rule.onNodeWithText("3. ?", substring = true).assertExists()
        saveCapture(rule, "rp1f-quiz-wrong-light.png")

        // Fix the one wrong word — same slots, same chips —
        // and the quiz passes.
        tapChip("thank")
        rule.waitForIdle()
        assertTrue(session.passed)
        assertTrue(passed)
    }

    private fun tapChip(word: String) {
        rule.onAllNodesWithText(word)[0].performScrollTo()
        rule.onAllNodesWithText(word)[0].performClick()
        rule.waitForIdle()
    }
}

/**
 * RP1F (real app, fresh install): the whole create flow the
 * way a first-time user walks it — intro (with its new
 * Back), the latched reveal with a hide/re-reveal copy
 * pause, the humane quiz (deliberate wrong pick, back to
 * the words, resume, pass), the password step (Back to the
 * passed quiz and forward again), and the wallet created.
 * One method: the class's app state is a fresh install.
 */
@OptIn(ExperimentalTestApi::class)
class RP1FCreateFlowRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun allTexts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.children.forEach(::walk)
        }
        walk(rule.onRoot().fetchSemanticsNode())
        return out
    }

    private val cellPattern = Regex("""^(\d+)\.\s+(.+)$""")

    /** Grid cells as position (1-based) → cell content. */
    private fun gridCells(): Map<Int, String> =
        allTexts().mapNotNull { text ->
            cellPattern.matchEntire(text)?.let { m ->
                m.groupValues[1].toInt() to m.groupValues[2]
            }
        }.toMap()

    /** Taps the chip showing [text] that fills [slotIndex]; retries across duplicate/disabled instances. */
    private fun tapChipUntil(text: String, slotIndex: Int, expectedCell: String) {
        val count = rule.onAllNodesWithText(text).fetchSemanticsNodes().size
        for (i in 0 until count) {
            rule.onAllNodesWithText(text)[i].performScrollTo()
            rule.onAllNodesWithText(text)[i].performClick()
            rule.waitForIdle()
            if (gridCells()[slotIndex + 1] == expectedCell) return
            // A correct FINAL pick passes the quiz and the step
            // auto-advances to the password step: the grid is
            // gone, which is the pick's success, not its failure
            // (verification fix, recorded in the branch file).
            if (rule.onAllNodesWithText("Step 4 of 4").fetchSemanticsNodes().isNotEmpty()) return
        }
        throw AssertionError("chip '$text' never filled slot ${slotIndex + 1}")
    }

    @Test
    fun createFlowEndToEnd() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Create new wallet").performClick()

        // Step 1 of 4: the intro — and it has a way back now.
        rule.waitUntilExactlyOneExists(hasText("Step 1 of 4"), 10_000)
        rule.onNodeWithText("Back").assertExists()
        saveCapture(rule, "rp1f-00-backup-intro.png")
        rule.onNodeWithTag("backup-intro-continue").performClick()

        // Step 2 of 4: covered by default.
        rule.waitUntilExactlyOneExists(hasText("Step 2 of 4"), 10_000)
        rule.onNodeWithTag("backup-reveal").assertExists()
        assertTrue(gridCells().values.all { it == "••••••" })

        // Reveal (latched), read the words, hide, reveal
        // again — the copy pause the hold made impossible.
        rule.onNodeWithTag("backup-reveal").performScrollTo()
        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        val words = (1..24).map { pos -> gridCells().getValue(pos) }
        saveCapture(rule, "rp1f-01-backup-revealed.png")
        rule.onNodeWithTag("backup-hide").performScrollTo()
        rule.onNodeWithTag("backup-hide").performClick()
        rule.waitForIdle()
        assertTrue(gridCells().values.all { it == "••••••" })
        rule.onNodeWithTag("backup-reveal").performScrollTo()
        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("backup-ack").performScrollTo().performClick()
        rule.onNodeWithText("I\'ve written them down").performScrollTo()
        rule.waitUntil(10_000) {
            try {
                rule.onNodeWithText("I've written them down")
                    .assertIsEnabled(); true
            } catch (e: AssertionError) { false }
        }
        rule.onNodeWithText("I've written them down").performClick()

        // Step 3 of 4: the quiz. Non-slot words are masked.
        rule.waitUntilExactlyOneExists(hasText("Step 3 of 4"), 10_000)
        saveCapture(rule, "rp1f-02-quiz-masked.png")
        val slots = gridCells().filterValues { it == "?" }.keys.map { it - 1 }.sorted()
        assertEquals(4, slots.size)
        val nonSlot = (0..23).first { it !in slots }
        assertTrue(gridCells()[nonSlot + 1] == "••••••")

        // Deliberate wrong pick into the first slot, correct
        // picks into the rest.
        val chipTexts = allTexts().filter { it.matches(Regex("[a-z]+")) }.distinct()
        val wrongChip = chipTexts.first { it != words[slots[0]] }
        tapChipUntil(wrongChip, slots[0], wrongChip)
        for (slot in slots.drop(1)) {
            tapChipUntil(words[slot], slot, words[slot])
        }
        rule.waitForIdle()
        // Feedback names the wrong position; the correct
        // picks survive; the wrong slot is empty again.
        rule.waitUntilExactlyOneExists(
            hasText("Word ${slots[0] + 1} doesn't match", substring = true),
            10_000,
        )
        for (slot in slots.drop(1)) {
            assertEquals(words[slot], gridCells()[slot + 1])
        }
        assertEquals("?", gridCells()[slots[0] + 1])
        saveCapture(rule, "rp1f-03-quiz-wrong.png")

        // Back to the words to re-check — and the quiz
        // resumes exactly where it was.
        // B2: back is the top-bar chevron, labelled
        // "Back to words" for accessibility.
        rule.onNodeWithContentDescription("Back to words").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 2 of 4"), 10_000)
        rule.onNodeWithTag("backup-reveal").performScrollTo()
        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("backup-ack").performScrollTo().performClick()
        rule.onNodeWithText("I\'ve written them down").performScrollTo()
        rule.waitUntil(10_000) {
            try {
                rule.onNodeWithText("I've written them down")
                    .assertIsEnabled(); true
            } catch (e: AssertionError) { false }
        }
        rule.onNodeWithText("I've written them down").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 3 of 4"), 10_000)
        for (slot in slots.drop(1)) {
            assertEquals(words[slot], gridCells()[slot + 1])
        }
        assertEquals("?", gridCells()[slots[0] + 1])

        // Fix the one wrong word — the quiz passes.
        tapChipUntil(words[slots[0]], slots[0], words[slots[0]])
        rule.waitUntilExactlyOneExists(hasText("Step 4 of 4"), 10_000)
        saveCapture(rule, "rp1f-04-password.png")

        // The password step has a Back too: it lands on the
        // passed quiz, whose Continue returns here.
        rule.onNodeWithText("Back").performScrollTo()
        rule.onNodeWithText("Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 3 of 4"), 10_000)
        rule.onNodeWithText("Continue").performScrollTo()
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 4 of 4"), 10_000)

        // Create the wallet.
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performScrollTo()
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)
        saveCapture(rule, "rp1f-05-created-home.png")
    }
}
