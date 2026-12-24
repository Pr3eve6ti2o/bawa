package com.bawa.wallet.ui

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B16: backup-quiz mechanics — stratified slots, decoys, validation. */
class BackupQuizTest {

    private val phrase = List(23) { "abandon" } + "art" // standard test phrase shape

    @Test
    fun slotsAreStratifiedAcrossThePhrase() {
        val slots = BackupQuiz.pickSlots(24, random = Random(42))
        assertEquals(4, slots.size)
        assertEquals(slots.sorted(), slots)
        assertEquals(4, slots.distinct().size)
        // One slot per quarter of the phrase.
        assertTrue(slots[0] in 0..5)
        assertTrue(slots[1] in 6..11)
        assertTrue(slots[2] in 12..17)
        assertTrue(slots[3] in 18..23)
    }

    @Test
    fun slotsWorkForTwelveWordPhrases() {
        val slots = BackupQuiz.pickSlots(12, random = Random(7))
        assertEquals(4, slots.size)
        assertTrue(slots.all { it in 0..11 })
        assertEquals(4, slots.distinct().size)
    }

    @Test
    fun decoysAreRealWordlistWordsOutsideThePhrase() {
        val decoys = BackupQuiz.decoys(phrase, random = Random(3))
        assertEquals(2, decoys.size)
        assertTrue(decoys.all { it in Bip39Wordlist.WORDS })
        assertTrue(decoys.none { it in phrase })
    }

    @Test
    fun chipsContainEveryMissingWordPlusDecoys() {
        val slots = BackupQuiz.pickSlots(24, random = Random(11))
        val chips = BackupQuiz.chips(phrase, slots, random = Random(11))
        assertEquals(slots.size + 2, chips.size)
        slots.forEach { assertTrue(phrase[it] in chips) }
    }

    @Test
    fun validationRequiresEverySlotCorrect() {
        val words = (1..24).map { "w$it" }
        val slots = listOf(2, 9, 15, 21)
        val good = slots.associateWith { words[it] }
        assertTrue(BackupQuiz.isCorrect(words, slots, good))
        val oneWrong = good + (slots[1] to "nope")
        assertFalse(BackupQuiz.isCorrect(words, slots, oneWrong))
        val oneMissing = good - slots[0]
        assertFalse(BackupQuiz.isCorrect(words, slots, oneMissing))
    }

    @Test
    fun wordlistIsTheFullStandardList() {
        assertEquals(2048, Bip39Wordlist.WORDS.size)
        assertEquals(2048, Bip39Wordlist.WORDS.distinct().size)
        assertEquals("abandon", Bip39Wordlist.WORDS.first())
        assertEquals("zoo", Bip39Wordlist.WORDS.last())
    }

    @Test
    fun pickSlotsWithNoWordsIsEmptyNotACrash() {
        // AUD-087: coerceIn(1, 0) threw on a non-positive
        // word count; an empty phrase has no slots to pick.
        assertTrue(BackupQuiz.pickSlots(0).isEmpty())
        assertTrue(BackupQuiz.pickSlots(-3).isEmpty())
    }
}
