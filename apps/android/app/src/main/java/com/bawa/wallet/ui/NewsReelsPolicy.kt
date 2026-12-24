package com.bawa.wallet.ui

/**
 * Spec 23 Dec News reels: key points are sentences taken
 * from the article's own summary — never invented. The
 * first sentence stays in the summary paragraph; up to
 * four later sentences become bullets. Short summaries
 * get no bullets rather than padding.
 */
object NewsReelsPolicy {
    fun keyPoints(summary: String, maxPoints: Int = 4): List<String> {
        val sentences = splitSentences(summary)
        if (sentences.size < 3) return emptyList()
        return sentences.drop(1).take(maxPoints)
            .filter { it.length >= 24 }
    }

    fun splitSentences(text: String): List<String> {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return emptyList()
        return clean.split(Regex("(?<=[.!?])\\s+(?=[A-Z0-9\"“])"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
}
