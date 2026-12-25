package com.bawa.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Error-fix 2026-12-25: wallet replacement clears the old
 *  wallet's prefs and nothing else. */
class WalletReplaceCleanupPolicyTest {

    @Test
    fun clearsOldWalletKeysOnly() {
        val all = setOf(
            "password_wrap_iv",
            "password_wrap_ct",
            "password_unlock_required",
            "unlock_failures",
            "unlock_lockout_until",
            "pending_hashes_1_0xabc",
            "pending_intent_times_8453_0xabc",
            "settle_notified_keys_0xabc",
            "settle_notified_keys",
            // Unrelated settings survive a replacement.
            "appearance_mode",
            "watch_accounts",
            "pending_count_display",
        )
        assertEquals(
            setOf(
                "password_wrap_iv",
                "password_wrap_ct",
                "unlock_failures",
                "unlock_lockout_until",
                "pending_hashes_1_0xabc",
                "pending_intent_times_8453_0xabc",
                "settle_notified_keys_0xabc",
                "settle_notified_keys",
            ),
            WalletReplaceCleanupPolicy.keysToClear(all),
        )
    }

    @Test
    fun emptyPrefsClearNothing() {
        assertEquals(
            emptySet<String>(),
            WalletReplaceCleanupPolicy.keysToClear(emptySet()),
        )
    }
}
