package com.bawa.wallet.ui

/**
 * Per-word import diagnosis (B17, Noone's pattern): instead of one
 * flat "invalid phrase", the importer learns exactly what is wrong —
 * the word count, WHICH words are not in the standard BIP39 list
 * (almost always typos), or that every word is real but the checksum
 * fails (a wrong or out-of-order word). Pure logic, unit-tested.
 */
sealed interface MnemonicDiagnosis {
    data object Valid : MnemonicDiagnosis
    data class WrongLength(val count: Int) : MnemonicDiagnosis
    data class UnknownWords(val positions: List<Int>, val words: List<String>) : MnemonicDiagnosis
    data object BadChecksum : MnemonicDiagnosis
}

object MnemonicDiagnoser {
    // DL-235(a): the word set is built once, not on every
    // diagnose() call (the import path calls it per keystroke).
    private val knownWords: Set<String> = Bip39Wordlist.WORDS.toSet()

    /** BH-603: unknown words named in the message before "and N more". */
    const val MAX_NAMED_UNKNOWN_WORDS = 3

    /** Every BIP39 phrase length (128-256 bits of entropy). */
    val VALID_LENGTHS: Set<Int> = setOf(12, 15, 18, 21, 24)

    // DEEPTEST: numbering as people actually paste it —
    // "1. abandon", "1) abandon", "(1) abandon", "1:abandon",
    // "1.abandon", a bare "1" token before its word, bullets,
    // and comma/semicolon separators. Only the numbering and
    // punctuation go; word identity/order are never altered,
    // and an unknown word still diagnoses as unknown.
    private val numberedToken = Regex("^\\(?\\d{1,2}[.):\\-]?(.*)$")

    /**
     * Canonical form of a pasted/typed phrase: lowercased,
     * numbering and list punctuation stripped, single spaces.
     * This is the ONLY form that may be checksum-checked or
     * stored — storing the raw paste would derive a different
     * wallet than the one diagnosed.
     */
    fun normalize(raw: String): String {
        val tokens = raw.lowercase()
            .replace(',', ' ').replace(';', ' ')
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        val words = mutableListOf<String>()
        for (token in tokens) {
            val stripped = token.trimStart('-', '•', '*')
            if (stripped.isEmpty()) continue
            // A bare number token is list numbering, not a word.
            if (stripped.all { it.isDigit() }) continue
            val match = numberedToken.matchEntire(stripped)
            val word = if (match != null && stripped.first().let { it.isDigit() || it == '(' }) {
                match.groupValues[1]
            } else {
                stripped
            }.trim('.', ',', ';', ':', ')')
            if (word.isNotEmpty()) words += word
        }
        return words.joinToString(" ")
    }

    fun diagnose(cleanedPhrase: String, checksumValid: (String) -> Boolean): MnemonicDiagnosis {
        // DL-235(b) + DEEPTEST: the input contract lives HERE,
        // not in the caller — normalize() strips numbering /
        // punctuation and lowercases, so a numbered paste
        // diagnoses (and checksums) as the phrase it is.
        val normalized = normalize(cleanedPhrase)
        val words = if (normalized.isBlank()) {
            emptyList()
        } else {
            normalized.split(" ")
        }
        if (words.size !in VALID_LENGTHS) return MnemonicDiagnosis.WrongLength(words.size)
        val known = knownWords
        val unknown = words.mapIndexedNotNull { index, word ->
            if (word in known) null else index
        }
        if (unknown.isNotEmpty()) {
            return MnemonicDiagnosis.UnknownWords(
                positions = unknown.map { it + 1 }, // 1-based for humans
                words = unknown.map { words[it] },
            )
        }
        return if (checksumValid(normalized)) MnemonicDiagnosis.Valid else MnemonicDiagnosis.BadChecksum
    }

    /** The user-facing sentence for a diagnosis. */
    fun message(diagnosis: MnemonicDiagnosis): String = when (diagnosis) {
        MnemonicDiagnosis.Valid -> ""
        is MnemonicDiagnosis.WrongLength ->
            "This phrase has ${diagnosis.count} word${if (diagnosis.count == 1) "" else "s"} — a recovery phrase has 12, 15, 18, 21 or 24 words."
        is MnemonicDiagnosis.UnknownWords -> {
            // BH-603: name at most three — enumerating all 12
            // unknown words was a wall that pushed the form
            // off-screen. The count still tells the whole story.
            val pairs = diagnosis.positions.zip(diagnosis.words)
            val named = pairs.take(MAX_NAMED_UNKNOWN_WORDS)
                .joinToString(", ") { (pos, word) -> "word $pos (\"$word\")" }
            val rest = pairs.size - MAX_NAMED_UNKNOWN_WORDS
            val tail = if (rest > 0) ", and $rest more" else ""
            "Not standard recovery-phrase words: $named$tail. Check for typos — every word must come from the standard word list."
        }
        MnemonicDiagnosis.BadChecksum ->
            "Every word is a real word, but the phrase doesn't check out — one word is wrong or out of order. Check the order carefully."
    }
}
