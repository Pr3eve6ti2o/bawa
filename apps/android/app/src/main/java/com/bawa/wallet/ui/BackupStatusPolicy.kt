package com.bawa.wallet.ui

import com.bawa.wallet.vault.WalletBackupState
import com.bawa.wallet.vault.WalletOrigin

/**
 * PR-8 (pipeline plan 7.8 ADAPT): the backup status shown
 * as a posture line in Security & privacy. The state is
 * derived ONLY from the vault's own records (PR-1:
 * WalletSecrets.origin; Q1: WalletSecrets.backupState —
 * both restored by the ViewModel on the payload parse that
 * already happens at unlock) — never guessed from anything
 * else:
 *
 * - DEFERRED (Q1, Bawa 7 Dec 2026): the user postponed
 *   the backup at creation and has not completed it since.
 *   The line says the backup is NOT done — a postponed
 *   backup reads as not-backed-up, never as reassurance.
 * - VERIFIED: the backup quiz has been passed for this
 *   vault — at creation, or later from Settings, which
 *   rewrites the record when the quiz passes. Its line
 *   (VERIFIED_LINE) is worded to be true at either moment;
 *   the older CREATED_LINE, which names the creation
 *   moment, is kept for the one case where that moment is
 *   known exactly: a pre-Q1 created vault (no record).
 * - No backup record (payloads written before Q1, and
 *   every imported wallet): the origin reading stands —
 *   CREATED renders the verified line (true by
 *   construction for a pre-Q1 vault: no vault could exist
 *   before the quiz passed), IMPORTED names the outside
 *   copy the app cannot check, and a null origin (a payload
 *   written before PR-1 recorded one) renders UNKNOWN —
 *   an unreadable state reports that it cannot report,
 *   never reassurance.
 */
object BackupStatusPolicy {

    const val CREATED_LINE: String =
        "Verified — you confirmed the recovery phrase when this wallet was created."

    const val VERIFIED_LINE: String =
        "Verified — you confirmed the recovery phrase for this wallet."

    const val POSTPONED_LINE: String =
        "Not backed up — you postponed the recovery phrase backup. " +
            "Until you finish it below, losing this phone means losing this wallet."

    const val IMPORTED_LINE: String =
        "Imported wallet — the recovery phrase came from outside this app, so " +
            "the app can't check your copy. Make sure you still have it written down."

    const val UNKNOWN_LINE: String =
        "Unknown — this wallet was created before the app recorded how it " +
            "started, so its backup status can't be reported."

    fun line(origin: WalletOrigin?, backupState: WalletBackupState?): String =
        when (backupState) {
            WalletBackupState.DEFERRED -> POSTPONED_LINE
            WalletBackupState.VERIFIED -> VERIFIED_LINE
            null -> when (origin) {
                WalletOrigin.CREATED -> CREATED_LINE
                WalletOrigin.IMPORTED -> IMPORTED_LINE
                null -> UNKNOWN_LINE
            }
        }
}
