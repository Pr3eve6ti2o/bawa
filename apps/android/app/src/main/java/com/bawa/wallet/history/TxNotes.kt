package com.bawa.wallet.history

/**
 * U11: the key a transaction note is stored under — the chain
 * plus the lowercase tx hash. The account is part of the storage
 * key (see TxNoteEntity) but not of this in-memory key: the
 * ViewModel only ever holds the current account's notes.
 */
data class TxNoteKey(val chainId: Long, val txHash: String)

/**
 * U11: note + category policy (the Edge pattern from the wave-3
 * report: user-editable Category and Notes on a transaction,
 * stored locally only). Pure, so the validation rules are
 * unit-testable: a note is free text, trimmed and capped; a
 * category is one of a small fixed set or "" for none — anything
 * else cleans to "" rather than being stored as-is.
 */
object TxNotes {
    val CATEGORIES: List<String> = listOf(
        "Payment", "Expense", "Income", "Gift", "Business", "Personal", "Other",
    )

    const val MAX_NOTE_CHARS = 200

    fun key(chainId: Long, txHash: String): TxNoteKey =
        TxNoteKey(chainId, txHash.lowercase())

    fun cleanNote(raw: String): String = raw.trim().take(MAX_NOTE_CHARS)

    fun cleanCategory(raw: String?): String =
        raw?.trim()?.takeIf { it in CATEGORIES } ?: ""

    /** A note row with neither text nor category is no note at all (it is deleted, not stored). */
    fun isEmpty(note: String, category: String): Boolean =
        note.isEmpty() && category.isEmpty()
}
