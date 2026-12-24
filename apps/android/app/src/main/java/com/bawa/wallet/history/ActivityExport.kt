package com.bawa.wallet.history

import com.bawa.wallet.data.TxNoteEntity
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant

/**
 * G19 (GPT-05 §2.6): the wallet-level annotated activity export.
 * A second, separate export path next to S4's per-token-page CSV
 * ([CsvExport], whose header is byte-pinned by its tests and is
 * NOT touched): this one covers every loaded chain at once and
 * can carry the user's notes and categories — only when the user
 * explicitly opts in, because anyone with the file can read them.
 *
 * Pure like [CsvExport]: same input, same bytes. One row per
 * entry. Free-text fields (asset symbol, note, category) are
 * formula-escaped: a leading `=`, `+`, `-` or `@` gets a `'`
 * prefix so a spreadsheet cannot execute them, on top of the
 * usual RFC 4180 quoting.
 */
object ActivityExport {

    /**
     * AUD-050: the timestamp cell a confirmed item with an
     * unknown timestamp exports — the fact stated, never a
     * fabricated epoch date. (Pending rows are a different
     * state: they export the recorded intent instant, or an
     * empty cell when none was recorded.)
     */
    const val UNKNOWN_TIMESTAMP = "unknown"

    const val HEADER =
        "chain,chain_id,tx_hash,timestamp_utc,status,action,asset,asset_contract," +
            "direction,amount_raw,amount,fee_raw,note,category"

    private const val LINE_ENDING = "\r\n"

    /**
     * [pendingSince] maps [ActivitySafety.entryKey] to the local
     * broadcast instant for pending intents (their on-chain
     * timestamp does not exist yet); a pending row without a
     * recorded instant exports an empty timestamp rather than a
     * fabricated one.
     */
    fun build(
        entries: List<FeedEntry>,
        notes: Map<TxNoteKey, TxNoteEntity>,
        includeNotes: Boolean,
        pendingSince: Map<String, Long> = emptyMap(),
    ): String {
        val rows = ArrayList<String>(entries.size + 1)
        rows += HEADER
        entries.mapTo(rows) { entry -> row(entry, notes, includeNotes, pendingSince) }
        return rows.joinToString(separator = LINE_ENDING, postfix = LINE_ENDING)
    }

    private fun row(
        entry: FeedEntry,
        notes: Map<TxNoteKey, TxNoteEntity>,
        includeNotes: Boolean,
        pendingSince: Map<String, Long>,
    ): String {
        val item = entry.item
        val chain = entry.chain
        val note = if (includeNotes) notes[TxNotes.key(item.chainId, item.hash)] else null
        val tsMillis = item.timestampMillis
        val timestamp = when {
            item.pending ->
                pendingSince[ActivitySafety.entryKey(item.chainId, item.hash)]
                    ?.let { Instant.ofEpochMilli(it).toString() } ?: ""
            // AUD-050: confirmed but undated — the explicit
            // unknown cell, never an epoch date.
            tsMillis == null -> UNKNOWN_TIMESTAMP
            else -> Instant.ofEpochMilli(tsMillis).toString()
        }
        val decimals = ActivityFeed.decimalsFor(item, chain)
        val fields = listOf(
            // F-06 (AUD-049): the chain name is
            // attacker-influenceable (a custom network's name)
            // — CsvExport already escapes it; this export
            // emitted it raw, so a name like "=cmd|…" reached
            // the file as a live spreadsheet formula.
            formulaEscape(chain.name),
            item.chainId.toString(),
            item.hash,
            timestamp,
            when (ActivitySearch.statusOf(item)) {
                ActivityStatus.CONFIRMED -> "Confirmed"
                ActivityStatus.FAILED -> "Failed"
                ActivityStatus.PENDING -> "Pending"
            },
            ActivityFeed.verbFor(item.direction),
            formulaEscape(ActivityFeed.symbolFor(item, chain)),
            item.tokenContract.orEmpty(),
            when (item.direction) {
                Direction.IN -> "in"
                Direction.OUT -> "out"
                Direction.SELF -> "self"
            },
            item.valueRaw,
            decimals?.let { decimalAmount(item.valueRaw, it) } ?: "",
            item.feeWei.orEmpty(),
            formulaEscape(note?.note.orEmpty()),
            formulaEscape(note?.category.orEmpty()),
        )
        return fields.joinToString(separator = ",") { field -> escape(field) }
    }

    // DL-133: shared with CsvExport (the formulaEscape
    // precedent — CsvExport already delegates to this object);
    // the two private copies were byte-identical.
    internal fun decimalAmount(raw: String, decimals: Int): String {
        val amount = runCatching { BigInteger(raw) }.getOrDefault(BigInteger.ZERO)
        return BigDecimal(amount)
            .movePointLeft(decimals)
            .stripTrailingZeros()
            .toPlainString()
    }

    /**
     * Spreadsheet-formula guard for free-text fields.
     * F-06: the check runs on the first NON-WHITESPACE
     * character — common spreadsheet importers strip or
     * ignore leading spaces/tabs/CRs, so a field opening
     * with whitespace before `= + - @` was a live formula
     * the first-character-only check never saw. (This helper
     * is shared: CsvExport's fields gain the same closing.)
     */
    fun formulaEscape(field: String): String {
        val firstSignificant = field.firstOrNull { !it.isWhitespace() } ?: return field
        return if (firstSignificant in "=+-@") "'$field" else field
    }

    /** RFC 4180: quote fields containing a comma, quote or line break.
     *  DL-133: shared with CsvExport, as [formulaEscape] already was. */
    internal fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }
}
