package com.bawa.wallet.data

/**
 * Error-fix 2026-12-25: what a wallet replacement (forgot-
 * password recovery import) must clear from prefs. The old
 * flow deleted only the vault file: the wrapped copy of the
 * OLD password (password-unlock-off open), its pref, the old
 * account's pending-hash records and settle-notified sets all
 * survived into the new wallet — stale credential material,
 * a password-off state the new wallet never chose, and
 * phantom pending rows. The background worker is cancelled
 * by the caller alongside this clear.
 *
 * Pure key selection so it is unit-testable without prefs.
 */
object WalletReplaceCleanupPolicy {

    /** Exact keys that belong to the replaced wallet. */
    private val EXACT = setOf(
        "password_wrap_iv",
        "password_wrap_ct",
        "unlock_failures",
        "unlock_lockout_until",
        "unlock_lockout_elapsed_until",
    )

    /** Account-scoped key families of the replaced wallet. */
    private val PREFIXES = listOf(
        "pending_hashes_",
        "pending_intent_times_",
        "settle_notified_keys",
        "supersede_links_",
    )

    fun keysToClear(allKeys: Set<String>): Set<String> =
        allKeys.filter { key ->
            key in EXACT || PREFIXES.any { key.startsWith(it) }
        }.toSet()
}
