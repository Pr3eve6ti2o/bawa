package com.bawa.wallet.history

/**
 * PR-6 (pipeline plan 4.8): the dedup decision behind the
 * settle notifications. Pure: the WorkManager glue
 * (SettleObserver) supplies the tracked pending set, the
 * settlements it observed in history, and the persisted
 * already-notified set; this policy decides what may post.
 *
 * The rules are the no-nagging discipline in code:
 * - a settlement posts only for a hash the wallet is still
 *   TRACKING as pending (a settlement observed for any other
 *   hash — e.g. one belonging to another account the shared
 *   history read happened to include — is not ours to announce);
 * - a tracked settlement posts exactly ONCE: its key joins
 *   the notified set in the same pass that posts it, so the
 *   next worker run (or an app-open overlap) cannot repeat it;
 * - the notified set is pruned to what is still tracked or
 *   just notified, so it cannot grow without bound — once the
 *   app's own pruning retires a settled hash from the pending
 *   record, its notified entry retires with it (the hash can
 *   never be tracked again, so the entry can never be needed).
 */
object SettleNotificationPolicy {

    /** One observed settlement: the hash left the pending
     *  merge and stands in history as a mined item. [confirmed]
     *  is the history item's own status word ("ok") — a
     *  reverted settlement is a settlement too, announced as
     *  failed, never dressed as a confirmation. */
    data class Settled(
        val chainId: Long,
        val hash: String,
        val confirmed: Boolean,
    )

    /** The persisted key form — the ActivitySafety entry-key
     *  shape (chainId + lowercase hash). */
    fun key(chainId: Long, hash: String): String = "$chainId:${hash.lowercase()}"

    /**
     * Error-fix 2026-12-25: the prefs key the pending record
     * actually lives under. WalletViewModel.notePendingHash
     * writes `pending_hashes_<chainId>_<account>` (BUG-028
     * account scoping); the observer read the unscoped
     * `pending_hashes_<chainId>`, which is never written, so
     * no settlement was ever observed. One definition, used
     * by both sides.
     */
    fun pendingHashesKey(chainId: Long, account: String): String =
        "pending_hashes_${chainId}_${account.lowercase()}"

    /** The notified set is account-scoped for the same reason. */
    fun notifiedKey(account: String): String =
        "settle_notified_keys_${account.lowercase()}"

    /** Prefs flag: the notification permission was asked once. */
    const val PERMISSION_ASKED_KEY = "settle_notification_permission_asked"

    /**
     * Error-fix 2026-12-25: when the app may ask for
     * POST_NOTIFICATIONS. The permission was declared and
     * checked but never requested anywhere, so on API 33+ it
     * could never be granted in-app and no settlement could
     * ever post. Ask once, only on API 33+, only when not
     * already granted and never asked before — the caller
     * adds the context gate (wallet unlocked, a transaction
     * actually pending) so the prompt is never cold.
     */
    fun shouldRequestPermission(
        sdkInt: Int,
        granted: Boolean,
        alreadyAsked: Boolean,
    ): Boolean = sdkInt >= 33 && !granted && !alreadyAsked

    /**
     * DEEP-FIX (DL-125): the notification id for one
     * settlement. This was `key(...).hashCode()` — Java's
     * String hash is a 31-multiply polynomial, and tx hashes
     * sharing long prefixes (the address-poisoning shape)
     * collide under it far above chance, so one settlement's
     * notification could replace another's. The id is now a
     * MurmurHash3-style 32-bit finalizer over the hash bytes
     * mixed with the chain id: deterministic across runs and
     * devices (a notification's identity must survive process
     * death), with full avalanche over the input.
     */
    fun notificationId(chainId: Long, hash: String): Int {
        var h = (chainId xor (chainId ushr 32)).toInt()
        for (b in hash.lowercase().toByteArray(Charsets.UTF_8)) {
            h = (h xor (b.toInt() and 0xFF)) * 0x01000193 // FNV prime step
            h = h xor (h ushr 13)
            h *= 0x5bd1e995
            h = h xor (h ushr 15)
        }
        // Finalizer (MurmurHash3 fmix32).
        h = h xor (h ushr 16)
        h *= 0x85ebca6b.toInt()
        h = h xor (h ushr 13)
        h *= 0xc2b2ae35.toInt()
        h = h xor (h ushr 16)
        return h
    }

    fun toNotify(
        trackedKeys: Set<String>,
        settled: List<Settled>,
        alreadyNotified: Set<String>,
    ): List<Settled> {
        // DL-137: the "exactly ONCE" contract also holds WITHIN
        // one pass — the old filter consulted only the previous
        // passes' set, so a (chainId, hash) listed twice in a
        // single pass posted twice. Keys seen in this pass are
        // now consumed as they post.
        val seenThisPass = mutableSetOf<String>()
        return settled.filter { item ->
            val k = key(item.chainId, item.hash)
            k in trackedKeys && k !in alreadyNotified && seenThisPass.add(k)
        }
    }

    fun nextNotified(
        alreadyNotified: Set<String>,
        trackedKeys: Set<String>,
        notifiedNow: List<Settled>,
    ): Set<String> =
        (alreadyNotified intersect trackedKeys) +
            notifiedNow.map { key(it.chainId, it.hash) }
}
