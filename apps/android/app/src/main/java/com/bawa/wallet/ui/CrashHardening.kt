package com.bawa.wallet.ui

import com.bawa.wallet.engine.KeyEngine
import java.math.BigInteger

/**
 * B0-CRASH-HARDENING (P0): the plain-language error copy and
 * the pure bounds behind the crash-loop removal. Build
 * 3367752e crashed repeatedly on a real device and never on
 * the emulator; the root cause is unproven without a phone
 * logcat (bugfix-ui/CRASH-INVESTIGATION.md). This batch does
 * not claim to fix that unknown cause — it removes every
 * known unguarded chain so a device-only failure becomes a
 * plain, recoverable error the user can read and act on,
 * instead of process death repeating forever.
 *
 * Every message follows the house rule: what happened, in
 * plain words, then what to do. No message blames the user's
 * password for a failure that is not a wrong password, and
 * none suggests deleting anything — funds are never put at
 * risk by following this copy.
 */
object CrashHardeningPolicy {

    /** Sane account cap: derivation is native work per account,
     *  so a corrupt/huge persisted count must never reach it. */
    const val MAX_ACCOUNTS = 100

    fun boundedAccountCount(stored: Int): Int = stored.coerceIn(1, MAX_ACCOUNTS)

    /**
     * A stored balance row's raw amount, or null when the row
     * is corrupt (not a plain integer). The caller skips that
     * one row instead of crashing the whole portfolio; the
     * next refresh rewrites the row from the chain.
     */
    fun parseBalanceRaw(raw: String): BigInteger? =
        try {
            BigInteger(raw)
        } catch (e: NumberFormatException) {
            null
        }

    const val DATABASE_ERROR =
        "Your saved balances couldn't be read on this phone. " +
            "Your wallet and funds are safe — this is only the local copy. " +
            "Tap Retry; if it keeps happening, restart the app."

    const val VAULT_UNREADABLE =
        "Your saved wallet couldn't be read on this phone, so it can't be unlocked yet. " +
            "This is not a wrong password. Restart the app and try again; " +
            "if it keeps happening, keep your recovery phrase safe and contact support " +
            "before deleting anything."

    const val UNLOCK_FAILED =
        "The wallet couldn't be opened on this phone. " +
            "This is not a wrong password, and your funds are safe. " +
            "Try unlocking again; if it keeps happening, restart the app."

    const val CREATE_FAILED =
        "The wallet couldn't be created on this phone. Nothing was saved. " +
            "Try again; if it keeps happening, restart the app."

    const val CREATED_BUT_LOCKED =
        "Your wallet was created and saved, but it couldn't be opened just now. " +
            "Unlock it with the password you just set to try again. " +
            "Your recovery phrase still restores this wallet if you ever need it."

    const val KEY_ENGINE_UNAVAILABLE =
        "The wallet's key library couldn't start on this phone, so keys can't be used yet. " +
            "Your funds are safe. Restart the app; if it keeps happening, " +
            "your recovery phrase restores this wallet in another app."

    /** The plain message for a lifecycle failure: the key-engine
     *  failure gets its own words; everything else gets the
     *  caller's fallback for that step. */
    fun messageFor(failure: Throwable, fallback: String): String =
        if (failure is KeyEngine.KeyEngineUnavailable) {
            KEY_ENGINE_UNAVAILABLE
        } else {
            fallback
        }
}
