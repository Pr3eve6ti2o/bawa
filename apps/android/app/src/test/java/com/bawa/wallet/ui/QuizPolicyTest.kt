package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RP1F (RP1-3): the humane quiz state machine — slots and
 * chips are fixed for the session; a failed attempt clears
 * only the wrong picks and names their positions; correct
 * picks survive; passing still requires every slot correct.
 */
class QuizPolicyTest {

    private val words = (1..24).map { "w$it" }
    private val slots = listOf(2, 9, 15, 21)
    // Chip indices: 0=w3 (slot 2), 1=decoyA, 2=w10 (slot 9),
    // 3=w16 (slot 15), 4=w22 (slot 21), 5=decoyB.
    private val chips = listOf("w3", "decoyA", "w10", "w16", "w22", "decoyB")
    private val allCorrect = mapOf(2 to 0, 9 to 2, 15 to 3, 21 to 4)

    @Test
    fun allCorrectPasses() {
        val evaluation = QuizPolicy.evaluate(words, slots, chips, allCorrect)
        assertTrue(evaluation.passed)
        assertEquals(slots.toSet(), evaluation.correctSlots)
        assertTrue(evaluation.wrongSlots.isEmpty())
    }

    @Test
    fun oneWrongFailsAndNamesOnlyThatSlot() {
        // Slot 2 holds the decoy; the other three are correct.
        val picks = mapOf(2 to 1, 9 to 2, 15 to 3, 21 to 4)
        val evaluation = QuizPolicy.evaluate(words, slots, chips, picks)
        assertFalse(evaluation.passed)
        assertEquals(setOf(2), evaluation.wrongSlots)
        assertEquals(setOf(9, 15, 21), evaluation.correctSlots)
    }

    @Test
    fun incompletePicksNeitherPassNorJudgeUnfilledSlots() {
        val picks = mapOf(2 to 0, 9 to 1) // slot 9 wrong, slots 15/21 unfilled
        val evaluation = QuizPolicy.evaluate(words, slots, chips, picks)
        assertFalse(evaluation.passed)
        assertEquals(setOf(2), evaluation.correctSlots)
        assertEquals(setOf(9), evaluation.wrongSlots)
    }

    @Test
    fun survivingPicksKeepOnlyTheCorrectOnes() {
        val picks = mapOf(2 to 1, 9 to 2, 15 to 3, 21 to 4)
        val evaluation = QuizPolicy.evaluate(words, slots, chips, picks)
        assertEquals(
            mapOf(9 to 2, 15 to 3, 21 to 4),
            QuizPolicy.survivingPicks(picks, evaluation),
        )
    }

    @Test
    fun retryAfterFailureCanPassWithTheSameSlots() {
        // The RP1-3 loop: fail once, keep the survivors, fix
        // the one wrong pick — same slots, same chips — pass.
        val first = mapOf(2 to 1, 9 to 2, 15 to 3, 21 to 4)
        val evaluation = QuizPolicy.evaluate(words, slots, chips, first)
        val survivors = QuizPolicy.survivingPicks(first, evaluation)
        assertEquals(2, QuizPolicy.nextEmptySlot(slots, survivors))
        val second = survivors + (2 to 0)
        assertTrue(QuizPolicy.evaluate(words, slots, chips, second).passed)
    }

    @Test
    fun nextEmptySlotFollowsSlotOrderAndEndsAtNull() {
        assertEquals(2, QuizPolicy.nextEmptySlot(slots, emptyMap()))
        assertEquals(15, QuizPolicy.nextEmptySlot(slots, mapOf(2 to 0, 9 to 2)))
        assertNull(QuizPolicy.nextEmptySlot(slots, allCorrect))
    }

    @Test
    fun wrongMessageNamesOneBasedPositions() {
        assertEquals(
            "Word 3 doesn't match your phrase. It's been cleared — " +
                "check your written words and try again.",
            QuizPolicy.wrongMessage(setOf(2)),
        )
        assertEquals(
            "Words 3, 22 don't match your phrase. They've been cleared — " +
                "check your written words and try again.",
            QuizPolicy.wrongMessage(setOf(21, 2)),
        )
    }

    @Test
    fun sessionDealsSlotsAndChipsOnce() {
        val words24 = listOf(
            "legal", "winner", "thank", "year", "wave", "sausage",
            "worth", "useful", "legal", "winner", "thank", "yellow",
            "voyage", "together", "obtain", "token", "rare", "horror",
            "glance", "profit", "yellow", "vibrant", "theory", "vintage",
        )
        val session = QuizSession.create(words24)
        assertEquals(BackupQuiz.SLOT_COUNT, session.slots.size)
        assertEquals(BackupQuiz.SLOT_COUNT + BackupQuiz.DECOY_COUNT, session.chips.size)
        // The dealt slots are stratified, as BackupQuiz deals them.
        assertEquals(session.slots.sorted(), session.slots)
        assertTrue(session.picks.isEmpty())
        assertFalse(session.passed)
    }
}
