package com.bawa.wallet.ui

import com.bawa.wallet.vault.WalletBackupState
import com.bawa.wallet.vault.WalletOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR-8 (pipeline plan 7.8): the backup-status posture
 * line, derived only from the vault's own origin record
 * (PR-1). The null origin — a payload written before the
 * record existed — must render as UNKNOWN, never as
 * reassurance.
 *
 * Q1 (Bawa, 7 Dec 2026): the line now reads the
 * vault's backup record first (WalletSecrets.backupState).
 * A postponed backup renders the POSTPONED line — not
 * backed up, never reassurance — and the origin reading
 * stands only where no record exists (pre-Q1 payloads and
 * imported wallets).
 */
class BackupStatusPolicyTest {

    @Test
    fun createdLineIsTheVerifiedLine() {
        // No backup record + created origin: a pre-Q1 vault,
        // verified at creation by construction.
        assertEquals(
            BackupStatusPolicy.CREATED_LINE,
            BackupStatusPolicy.line(WalletOrigin.CREATED, null),
        )
    }

    @Test
    fun importedLineNamesTheOutsideCopy() {
        val line = BackupStatusPolicy.line(WalletOrigin.IMPORTED, null)
        assertEquals(BackupStatusPolicy.IMPORTED_LINE, line)
        // The imported line must not claim a verification
        // the app never performed.
        assertFalse(line.startsWith("Verified"))
    }

    @Test
    fun unknownOriginRendersUnknownNotReassurance() {
        val line = BackupStatusPolicy.line(null, null)
        assertEquals(BackupStatusPolicy.UNKNOWN_LINE, line)
        assertTrue(line.startsWith("Unknown"))
        assertFalse(line.contains("Verified"))
    }

    @Test
    fun theThreeStatesRenderThreeDistinctLines() {
        val lines = setOf(
            BackupStatusPolicy.line(WalletOrigin.CREATED, null),
            BackupStatusPolicy.line(WalletOrigin.IMPORTED, null),
            BackupStatusPolicy.line(null, null),
        )
        assertEquals(3, lines.size)
    }

    @Test
    fun postponedRendersPostponedNotReassurance() {
        val line = BackupStatusPolicy.line(
            WalletOrigin.CREATED,
            WalletBackupState.DEFERRED,
        )
        assertEquals(BackupStatusPolicy.POSTPONED_LINE, line)
        // The one thing a postponed backup must never read
        // as is done: the line opens with the negative and
        // claims no verification anywhere.
        assertTrue(line.startsWith("Not backed up"))
        assertFalse(line.contains("Verified"))
    }

    @Test
    fun verifiedRecordRendersTheVerifiedLine() {
        // True at either verification moment — creation, or
        // the deferred completion from Settings — so the
        // line names neither.
        assertEquals(
            BackupStatusPolicy.VERIFIED_LINE,
            BackupStatusPolicy.line(WalletOrigin.CREATED, WalletBackupState.VERIFIED),
        )
    }

    @Test
    fun deferredRecordTakesPrecedenceOverOrigin() {
        // The record is the fresher fact: it wins over every
        // origin reading, in both directions.
        assertEquals(
            BackupStatusPolicy.POSTPONED_LINE,
            BackupStatusPolicy.line(WalletOrigin.IMPORTED, WalletBackupState.DEFERRED),
        )
        assertEquals(
            BackupStatusPolicy.VERIFIED_LINE,
            BackupStatusPolicy.line(null, WalletBackupState.VERIFIED),
        )
        // All five lines are distinct — no two states share
        // a wording a user could confuse.
        val lines = setOf(
            BackupStatusPolicy.CREATED_LINE,
            BackupStatusPolicy.VERIFIED_LINE,
            BackupStatusPolicy.POSTPONED_LINE,
            BackupStatusPolicy.IMPORTED_LINE,
            BackupStatusPolicy.UNKNOWN_LINE,
        )
        assertEquals(5, lines.size)
    }
}
