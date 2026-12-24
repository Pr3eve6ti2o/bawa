package com.bawa.wallet.ui

import android.content.SharedPreferences
import com.bawa.wallet.safeGetString

/**
 * G27: the search recents store — the token keys the user
 * actually selected from search, most recent first, in the
 * "wallet-settings" prefs (the ActivityHideStore precedent).
 *
 * Persisted as ONE newline-joined string because order is the
 * entire point and a StringSet has none. Reads filter through
 * [GlobalSearchPolicy.isTokenKey], and [record] refuses
 * anything that isn't a token key — so a raw wallet address
 * (a pasted query, a contact's address) can never be written
 * here by construction (GPT-05 §4: raw address queries are
 * not persisted by default; here, not at all).
 */
class SearchRecentsStore(private val prefs: SharedPreferences) {

    fun keys(): List<String> =
        (prefs.safeGetString(KEY, "") ?: "")
            .split("\n")
            .filter { GlobalSearchPolicy.isTokenKey(it) }

    fun record(key: String): List<String> {
        if (!GlobalSearchPolicy.isTokenKey(key)) return keys()
        val next = GlobalSearchPolicy.recordRecent(keys(), key)
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
        return next
    }

    fun remove(key: String): List<String> {
        val next = GlobalSearchPolicy.removeRecent(keys(), key)
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
        return next
    }

    fun clear(): List<String> {
        prefs.edit().remove(KEY).apply()
        return emptyList()
    }

    companion object {
        const val KEY = "search_recent_tokens"
    }
}
