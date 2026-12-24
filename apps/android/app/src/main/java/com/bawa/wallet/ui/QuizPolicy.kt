package com.bawa.wallet.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * RP1F (RP1-3): the humane backup-quiz state machine — pure
 * logic, JVM-tested (QuizPolicyTest). The slot set and the
 * chip set are picked ONCE per backup session and never move;
 * a failed attempt clears only the wrong picks (correct picks
 * survive in place) and names the wrong positions; the
 * session state lives outside the quiz composable so it
 * survives "Back to words" and back. Passing still requires
 * every slot filled with its correct word — the backup proof
 * is exactly as strong as the pre-RP1F quiz; what changed is
 * that a transcription slip no longer restarts the exam.
 *
 * Slot/chip generation stays in [BackupQuiz] (B16 mechanics,
 * unchanged); this file owns what happens after the chips
 * are dealt.
 */
object QuizPolicy {

    /** The verdict on a complete set of picks. */
    data class Evaluation(
        val passed: Boolean,
        val correctSlots: Set<Int>,
        val wrongSlots: Set<Int>,
    )

    /**
     * Judges [picks] (slot index → chip index) against the
     * phrase. Only filled slots are judged: an unfilled slot
     * is neither correct nor wrong. [Evaluation.passed] is
     * true only when every slot is filled AND every filled
     * slot holds its own word.
     */
    fun evaluate(
        words: List<String>,
        slots: List<Int>,
        chips: List<String>,
        picks: Map<Int, Int>,
    ): Evaluation {
        val correct = mutableSetOf<Int>()
        val wrong = mutableSetOf<Int>()
        for (slot in slots) {
            val chipIndex = picks[slot] ?: continue
            val answer = chips.getOrNull(chipIndex)?.trim()?.lowercase()
            // DL-235(d): case normalised on both sides, and
            // an out-of-range slot judges wrong, never crashes.
            val expected = words.getOrNull(slot)?.lowercase()
            if (answer != null && expected != null && answer == expected) {
                correct += slot
            } else {
                wrong += slot
            }
        }
        val passed = picks.size == slots.size && wrong.isEmpty() && correct.size == slots.size
        return Evaluation(passed = passed, correctSlots = correct, wrongSlots = wrong)
    }

    /** The first slot (in slot order) with no pick yet, or null when full. */
    fun nextEmptySlot(slots: List<Int>, picks: Map<Int, Int>): Int? =
        slots.firstOrNull { it !in picks.keys }

    /**
     * The picks that survive a failed attempt: the correct
     * ones, untouched. The wrong picks are cleared so the
     * user re-picks exactly the words they got wrong.
     */
    fun survivingPicks(picks: Map<Int, Int>, evaluation: Evaluation): Map<Int, Int> =
        picks.filterKeys { it in evaluation.correctSlots }

    /**
     * The failure feedback: names the wrong positions (1-based,
     * as the user numbers their written words) and says what
     * happened to them. The positions are the user's bearings,
     * not a leak — the words themselves are never named.
     */
    /**
     * BH-601: failed attempts allowed before every pick is
     * cleared. Keeping correct picks after a failure is humane
     * for a transcription slip, but unlimited retries turn the
     * quiz into a per-slot oracle (6 chips, app narrowing each
     * slot). After this many failures the whole set clears and
     * the user re-checks their written copy.
     */
    const val MAX_FAILED_ATTEMPTS_BEFORE_CLEAR = 3

    /** True when this failure count clears every pick. */
    fun clearsAllPicks(failedAttempts: Int): Boolean =
        failedAttempts >= MAX_FAILED_ATTEMPTS_BEFORE_CLEAR

    /** The clear-all feedback: says what happened and why. */
    fun clearAllMessage(): String =
        "Too many tries — all four words were cleared. " +
            "Check your written copy, then tap the missing words again."

    fun wrongMessage(wrongSlots: Set<Int>): String {
        val positions = wrongSlots.sorted().map { it + 1 }
        return if (positions.size == 1) {
            "Word ${positions[0]} doesn't match your phrase. It's been cleared — " +
                "check your written words and try again."
        } else {
            "Words ${positions.joinToString(", ")} don't match your phrase. " +
                "They've been cleared — check your written words and try again."
        }
    }
}

/**
 * One backup session's quiz state: the dealt slots and chips
 * plus the user's picks and the record of failed attempts.
 * Held by the onboarding flow (not by the quiz composable)
 * so leaving for the words and returning resumes the same
 * quiz — same slots, same chips, correct picks still in
 * place (RP1-3). A fresh session is dealt per generated
 * phrase.
 */
class QuizSession(val slots: List<Int>, val chips: List<String>) {

    /** Slot index → chip index, for the slots filled so far. */
    var picks by mutableStateOf<Map<Int, Int>>(emptyMap())

    /** Slots whose last completed attempt was wrong (feedback state). */
    var wrongSlots by mutableStateOf<Set<Int>>(emptySet())

    /** Completed-but-failed attempts so far. */
    var attempts by mutableStateOf(0)

    /** True once every slot has been filled correctly. */
    var passed by mutableStateOf(false)

    companion object {
        /** Deals a session for [words]: stratified slots + chips, once. */
        fun create(words: List<String>): QuizSession {
            val slots = BackupQuiz.pickSlots(words.size)
            return QuizSession(slots = slots, chips = BackupQuiz.chips(words, slots))
        }
    }
}
