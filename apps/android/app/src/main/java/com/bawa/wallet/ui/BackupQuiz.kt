package com.bawa.wallet.ui

import kotlin.random.Random

/**
 * Backup-quiz mechanics (B16, MetaMask masked-grid pattern with
 * Tonkeeper's stratification): the verify screen shows the grid
 * with a few slots emptied; the missing words are offered as
 * tappable chips mixed with decoys. The words the quiz is NOT
 * testing are masked on the verify grid (RP1F, RP1-4 — the
 * earlier "the full phrase is never displayed" wording was
 * literally true and materially misleading: 20 of 24 words sat
 * in cleartext); only the tested words appear, shuffled among
 * the chips. Attempt state and retry rules live in [QuizPolicy].
 *
 * Pure logic, unit-tested (BackupQuizTest).
 */
object BackupQuiz {
    const val SLOT_COUNT = 4
    const val DECOY_COUNT = 2

    /**
     * Picks [count] slot indices, one per equal segment of the phrase
     * (stratified across beginning/middle/end), sorted ascending.
     */
    fun pickSlots(wordCount: Int, count: Int = SLOT_COUNT, random: Random = Random.Default): List<Int> {
        // AUD-087: a non-positive word count made
        // coerceIn(1, 0) throw — an empty phrase has no
        // slots to pick, not a crash.
        if (wordCount <= 0) return emptyList()
        val segments = count.coerceIn(1, wordCount)
        return (0 until segments).map { seg ->
            val start = seg * wordCount / segments
            val end = (seg + 1) * wordCount / segments
            random.nextInt(start, end)
        }.sorted()
    }

    /**
     * Decoy words: real BIP39 wordlist words that do NOT appear anywhere
     * in the user's phrase (Tonkeeper's decoy rule), so a decoy can
     * never be confused with a phrase word the user half-remembers.
     */
    fun decoys(phraseWords: List<String>, count: Int = DECOY_COUNT, random: Random = Random.Default): List<String> {
        val inPhrase = phraseWords.map { it.lowercase() }.toSet()
        val pool = Bip39Wordlist.WORDS.filter { it !in inPhrase }
        return pool.shuffled(random).take(count)
    }

    /** The chips offered for [slots]: the missing words plus decoys, shuffled. */
    fun chips(phraseWords: List<String>, slots: List<Int>, random: Random = Random.Default): List<String> =
        // DL-235(c): out-of-range slots are skipped, never a
        // crash — slots from pickSlots are always in range,
        // but the API no longer assumes its caller.
        (slots.mapNotNull { phraseWords.getOrNull(it) } + decoys(phraseWords, random = random)).shuffled(random)

    /** True when every emptied slot has been filled with its correct word. */
    fun isCorrect(phraseWords: List<String>, slots: List<Int>, answers: Map<Int, String>): Boolean =
        // DL-235(c)+(d): an out-of-range slot is simply not
        // correct, and case is normalised on BOTH sides (the
        // phrase side was silently assumed lowercase).
        slots.all { slot ->
            val expected = phraseWords.getOrNull(slot)?.lowercase() ?: return@all false
            answers[slot]?.trim()?.lowercase() == expected
        }
}
