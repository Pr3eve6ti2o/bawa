package com.bawa.wallet.history

import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * G18 (GPT-05 §2.1): suspicious-activity separation for the
 * wallet-level feed, as pure policy. Detection uses provenance,
 * never amount alone:
 *
 *  - CONFIDENT (auto-hidden behind the reveal row): an inbound
 *    transfer whose sender is a both-ends lookalike of the user's
 *    own address or of an address the user has confirmed-sent to
 *    (the classic address-poisoning shape), OR a zero-value
 *    inbound transfer of a token the wallet does not track.
 *  - AMBIGUOUS (visible, badged): a one-end lookalike
 *    ("Suspicious transfer"), or an inbound untracked token with
 *    a nonzero value ("Unknown token").
 *
 * Never flagged: outbound and self transfers, locally submitted
 * pending intents, native-coin transfers from ordinary senders,
 * and any exact address-book contact match. Missing data
 * (no counterparty) is unknown, not suspicious.
 *
 * The ends-match check here is display flagging only. It mirrors
 * the send-side poisoning classifier (send/Poisoning.kt, built
 * separately for G14) — the two must agree on what "both ends"
 * means: first-4 AND last-4 of the canonical body (the address
 * without its `0x` prefix), compared case-insensitively, with a
 * different full address required.
 */
object ActivitySafety {

    enum class Flag(val badge: String?, val autoHidden: Boolean) {
        NONE(null, false),
        SUSPICIOUS_TRANSFER("Suspicious transfer", false),
        UNKNOWN_TOKEN("Unknown token", false),
        CONFIDENT_LOOKALIKE("Suspicious transfer", true),
        CONFIDENT_ZERO_UNTRACKED("Unknown token", true),
    }

    /** The one key format for per-entry local stores: "chainId:lowercaseHash". */
    fun entryKey(chainId: Long, hash: String): String = "$chainId:${hash.lowercase()}"

    enum class EndsMatch { NONE, FIRST_ONLY, LAST_ONLY, BOTH }

    private fun body(address: String): String =
        address.trim().lowercase().removePrefix("0x")

    /**
     * How [candidate]'s ends compare to [target]'s. An identical
     * full address is not a lookalike at all (NONE) — exact
     * matches are handled by the caller before this is consulted.
     */
    fun endsMatch(candidate: String, target: String): EndsMatch {
        val c = body(candidate)
        val t = body(target)
        if (c.isEmpty() || t.isEmpty() || c == t) return EndsMatch.NONE
        if (c.length < 4 || t.length < 4) return EndsMatch.NONE
        val first = c.take(4) == t.take(4)
        val last = c.takeLast(4) == t.takeLast(4)
        return when {
            first && last -> EndsMatch.BOTH
            first -> EndsMatch.FIRST_ONLY
            last -> EndsMatch.LAST_ONLY
            else -> EndsMatch.NONE
        }
    }

    /** True when [candidate] shares at least one end with a saved
     *  contact address without being that address (GPT-05 §2.1's
     *  "similar to a saved address" case). */
    fun isLookalikeOfContact(candidate: String, contactAddresses: Set<String>): Boolean =
        contactAddresses.any { endsMatch(candidate, it) != EndsMatch.NONE }

    /**
     * Classifies one feed item. [trackedContracts] maps chainId to
     * the lowercase token contracts the wallet tracks on that
     * chain (pinned registry + held/custom tokens, supplied by the
     * caller); a chain's native coin is always tracked.
     * [confirmedSentTo] is the set of addresses (any case) the user
     * has confirmed-sent to, from the loaded history itself.
     */
    fun assess(
        item: HistoryItem,
        ownAddress: String?,
        contactAddresses: Set<String>,
        confirmedSentTo: Set<String>,
        trackedContracts: Map<Long, Set<String>>,
    ): Flag {
        // Never flag outbound, self, or locally submitted intents:
        // only inbound records can be unsolicited.
        if (item.pending || item.direction != Direction.IN) return Flag.NONE
        val counterparty = item.counterparty?.takeIf { it.isNotBlank() } ?: return Flag.NONE
        val cp = counterparty.lowercase()
        // An exact contact match is never flagged.
        if (contactAddresses.any { it.lowercase() == cp }) return Flag.NONE

        val targets = buildList {
            ownAddress?.let { add(it) }
            addAll(confirmedSentTo)
        }
        var oneEnd = false
        for (target in targets) {
            when (endsMatch(counterparty, target)) {
                EndsMatch.BOTH -> return Flag.CONFIDENT_LOOKALIKE
                EndsMatch.FIRST_ONLY, EndsMatch.LAST_ONLY -> oneEnd = true
                EndsMatch.NONE -> Unit
            }
        }
        if (!isTracked(item, trackedContracts) && isZeroValue(item)) {
            return Flag.CONFIDENT_ZERO_UNTRACKED
        }
        if (oneEnd) return Flag.SUSPICIOUS_TRANSFER
        if (!isTracked(item, trackedContracts)) return Flag.UNKNOWN_TOKEN
        return Flag.NONE
    }

    private fun isTracked(
        item: HistoryItem,
        trackedContracts: Map<Long, Set<String>>,
    ): Boolean {
        if (!item.isTokenTransfer) return true // the chain's native coin
        val contract = item.tokenContract?.lowercase() ?: return false
        return trackedContracts[item.chainId]?.contains(contract) == true
    }

    // DEEP-FIX (DL-028): the zero-value definition is the shared
    // fail-safe one (ZeroValue): an unparseable value is NOT zero,
    // so an unreadable transfer is never auto-hidden on this leg.
    private fun isZeroValue(item: HistoryItem): Boolean = ZeroValue.isZeroValue(item)
}

/**
 * G18 (GPT-05 §2.2): the elapsed label for a pending intent —
 * relative while under a day ("Submitted 3m ago"), the absolute
 * local submission time once the intent is a day old. Pure, so
 * the boundaries are pinned by JVM tests.
 */
object PendingIntentFormat {

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L

    fun label(sinceMillis: Long, nowMillis: Long): String {
        val elapsed = (nowMillis - sinceMillis).coerceAtLeast(0L)
        return when {
            elapsed < MINUTE -> "Submitted just now"
            elapsed < HOUR -> "Submitted ${elapsed / MINUTE}m ago"
            elapsed < DAY -> "Submitted ${elapsed / HOUR}h ago"
            else -> "Submitted " +
                SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(sinceMillis))
        }
    }
}

/**
 * G18: the user's own hidden-activity set, persisted in prefs as
 * "chainId:hash" keys (the [CustomChains] SharedPreferences
 * precedent). Auto-hidden (confident) and user-hidden entries
 * form one revealed set in the UI; each row keeps its provenance
 * (its safety badge, or "Hidden by you").
 */
class ActivityHideStore(private val prefs: SharedPreferences) {

    fun hiddenKeys(): Set<String> =
        prefs.getStringSet(KEY, emptySet())?.toSet() ?: emptySet()

    fun isHidden(chainId: Long, hash: String): Boolean =
        ActivitySafety.entryKey(chainId, hash) in hiddenKeys()

    fun hide(chainId: Long, hash: String) {
        prefs.edit()
            .putStringSet(KEY, hiddenKeys() + ActivitySafety.entryKey(chainId, hash))
            .apply()
    }

    fun unhide(chainId: Long, hash: String) {
        prefs.edit()
            .putStringSet(KEY, hiddenKeys() - ActivitySafety.entryKey(chainId, hash))
            .apply()
    }

    companion object {
        const val KEY = "activity_hidden_entries"
    }
}
