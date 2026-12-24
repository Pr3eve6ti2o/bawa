package com.bawa.wallet.market

/**
 * PEPE search fix (18 Dec 2026): the one query shape every
 * search leg agrees on. Users type "$PEPE" and " PEPE " as
 * readily as "PEPE" (memecoin tickers are written with the
 * dollar sign everywhere else); before this, only trim()
 * ran anywhere, so "$PEPE" searched the market verbatim
 * and matched nothing locally. Normalisation is strip
 * surrounding whitespace, strip ONE leading '$', strip
 * whitespace again ("$ PEPE" -> "PEPE"). Case is preserved:
 * providers are case-insensitive, and a pasted Solana mint
 * must never be case-folded by a query helper.
 */
object SearchQuery {

    fun normalize(query: String): String =
        query.trim().removePrefix("$").trim()

    /** A symbol as ranked/displayed: "$WIF" is WIF. */
    fun normalizeSymbol(symbol: String): String =
        symbol.trim().removePrefix("$").trim()

    /**
     * Relevance tier for a market candidate against [query]:
     * exact symbol (0) beats symbol prefix (1), name prefix
     * (2), any containment (3), no textual match (4 — the
     * quote side of a matching pair, e.g. WETH in a PEPE
     * pool). The backed-activity score orders WITHIN a tier,
     * so a fake exact-symbol token still ranks below the
     * real one (B9D-01 demotion), and a deep quote token can
     * no longer push the searched token off the capped list.
     * An empty query tiers everything equal (4): backed
     * score alone decides, the pre-fix behaviour.
     */
    /** Levenshtein distance, capped early above [cap]. */
    fun editDistance(a: String, b: String, cap: Int = 2): Int {
        if (kotlin.math.abs(a.length - b.length) > cap) return cap + 1
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                cur[j] = minOf(
                    prev[j] + 1,
                    cur[j - 1] + 1,
                    prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
                rowMin = minOf(rowMin, cur[j])
            }
            if (rowMin > cap) return cap + 1
            prev = cur
        }
        return prev[b.length]
    }

    /**
     * Batch 5 typo resolution: the unique lexicon entry
     * within one edit (short queries) or two edits (long
     * names) of the query's symbol or name. Ambiguous
     * (two entries equally close) resolves to nothing —
     * a guessed canonical identity is worse than none.
     * Exact matches are the caller's job, not this one's.
     */
    fun <T> fuzzyMatch(
        query: String,
        entries: List<T>,
        symbol: (T) -> String,
        name: (T) -> String,
    ): T? {
        val q = normalize(query).lowercase()
        if (q.length < 4) return null
        val cap = if (q.length <= 5) 1 else 2
        var best: T? = null
        var bestDistance = cap + 1
        var ambiguous = false
        for (entry in entries) {
            val d = minOf(
                editDistance(q, symbol(entry).lowercase(), cap),
                editDistance(q, name(entry).trim().lowercase(), cap),
            )
            if (d in 1..cap) {
                when {
                    d < bestDistance -> {
                        best = entry; bestDistance = d
                        ambiguous = false
                    }
                    d == bestDistance && entry !== best ->
                        ambiguous = true
                }
            }
        }
        return if (ambiguous) null else best
    }

    fun relevanceTier(symbol: String, name: String, query: String): Int {
        val q = normalize(query).lowercase()
        if (q.isEmpty()) return 4
        val s = normalizeSymbol(symbol).lowercase()
        val n = name.trim().removePrefix("$").trim().lowercase()
        val base = when {
            s == q -> 0
            s.startsWith(q) -> 1
            n.startsWith(q) -> 2
            s.contains(q) || n.contains(q) -> 3
            else -> 4
        }
        if (base < 4) return base
        // BH-304: a multi-word query ("WIF PEPE") matches a
        // token that matches one word exactly / by name —
        // before, every real token tiered 4 (no textual
        // match) and unrelated rows filled the list. A word
        // hit is containment-grade (3), never exact-grade:
        // the user typed two things, neither is confirmed.
        val words = q.split(Regex("\\s+")).filter { it.length >= 2 }
        if (words.size >= 2) {
            // Exact-word symbol/name beats mere containment
            // ("WIF PEPE": WIF itself over DogWifJob).
            if (words.any { w -> s == w || n == w }) return 2
            if (words.any { w -> s.contains(w) || n.contains(w) }) {
                return 3
            }
        }
        return 4
    }

    /**
     * BH-304: strip bidi/zero-width control characters from
     * a market-supplied symbol/name before display — a
     * spoofed name (a U+202E-prefixed name) must render as the plain
     * text it is, never reordered by an override control.
     */
    fun sanitizeDisplay(text: String): String =
        text.filter { ch ->
            ch !in '\u202A'..'\u202E' &&
                ch !in '\u2066'..'\u2069' &&
                ch != '\u200E' && ch != '\u200F' &&
                ch != '\uFEFF'
        }.trim()
}

/**
 * PEPE search fix: a small settled-query cache for market
 * search. DexScreener answers search with
 * `Cache-Control: max-age=60` and GeckoTerminal with
 * max-age=30/s-maxage=60 (live probe, 18 Dec 2026), so a
 * 60-second client cache matches origin intent and stops
 * retyping the same query from re-burning the keyless
 * rate-limit budget. Failures are never put here (the
 * caller only caches settled results, empty included —
 * both sources answered), a future stamp is stale never
 * fresh-forever (the ChangeCache rule), and the map is
 * access-ordered with a hard entry cap so a long session
 * of distinct queries cannot grow it without bound.
 */
class SettledQueryCache<V>(
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private val entries =
        LinkedHashMap<String, Pair<Long, V>>(16, 0.75f, true)

    @Synchronized
    fun get(key: String, nowMillis: Long): V? {
        val (at, value) = entries[key] ?: return null
        val age = nowMillis - at
        if (age < 0 || age >= ttlMillis) {
            entries.remove(key)
            return null
        }
        return value
    }

    @Synchronized
    fun put(key: String, value: V, nowMillis: Long) {
        entries[key] = nowMillis to value
        while (entries.size > maxEntries) {
            val eldest = entries.keys.firstOrNull() ?: break
            entries.remove(eldest)
        }
    }

    companion object {
        const val DEFAULT_TTL_MILLIS: Long = 60_000L
        const val DEFAULT_MAX_ENTRIES: Int = 20
    }
}
