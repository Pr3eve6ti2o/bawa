package com.bawa.wallet.ui

/**
 * UI2-2: the approvals manager's presentation policy — the
 * decisions that carry honesty weight, kept pure so JVM tests
 * pin them rather than the composable re-deriving them:
 *
 *  - the partial-scan fact is stated exactly once
 *    ([partialScanNotice] — the banner owns it; AUD-009's data,
 *    de-duplicated by UI2-2);
 *  - the body state machine keeps a failed/partial scan
 *    distinct from an empty one (G12/AUD-009: a partial scan
 *    never renders as an all-clear);
 *  - a revoke can be confirmed only on a prepared fee
 *    (AUD-100: Confirm enables only when the ask-time
 *    preparation produced the figure the user is looking at —
 *    never while it runs, never after it failed).
 */
object ApprovalsPolicy {

    /** Which body the manager renders for a scan state. */
    enum class Body { SCANNING, PARTIAL_EMPTY, ALL_CLEAR, ENTRIES }

    fun bodyState(
        scanning: Boolean,
        entriesEmpty: Boolean,
        failedCount: Int,
        // JOB5-WAVE2H (F-03): the scan itself failed to run —
        // an empty list from a scan that never completed is
        // not an all-clear either; it takes the partial body
        // (the scan-error banner above it owns the statement).
        scanFailed: Boolean = false,
    ): Body = when {
        scanning -> Body.SCANNING
        entriesEmpty && (failedCount > 0 || scanFailed) -> Body.PARTIAL_EMPTY
        entriesEmpty -> Body.ALL_CLEAR
        else -> Body.ENTRIES
    }

    /**
     * JOB5-WAVE2H (F-03): the scan-failure statement — the
     * scan did not finish, so the list (empty or not) is not
     * the chain's picture; a rescan is the recovery.
     */
    fun scanErrorNotice(chainName: String): String =
        "Couldn't scan for approvals on $chainName — the scan didn't finish, " +
            "so approvals may be missing here. Try a rescan."

    // ---- JOB5-WAVE2H (F-02): the revoke entry lifecycle ----
    //
    // A broadcast is not a confirmation. The entry stays in
    // the list, marked revoking, until the confirmation wait
    // resolves it: a mined success removes it; a mined
    // failure (or a broadcast-time failure) restores it as a
    // plain live entry; an inconclusive wait leaves it
    // marked — the allowance's fate is unknown, so the row
    // must neither vanish nor read as settled.

    /** How a broadcast revoke's confirmation wait resolved. */
    enum class RevokeResolution { CONFIRMED, FAILED, STILL_PENDING }

    /** At broadcast: the entry is kept, unchanged. */
    fun entriesAfterBroadcast(
        entries: List<com.bawa.wallet.approvals.ApprovalEntry>,
        entry: com.bawa.wallet.approvals.ApprovalEntry,
    ): List<com.bawa.wallet.approvals.ApprovalEntry> =
        if (entry in entries) entries else entries + entry

    /** At broadcast: the entry joins the revoking set. */
    fun revokingAfterBroadcast(
        revoking: Set<com.bawa.wallet.approvals.ApprovalEntry>,
        entry: com.bawa.wallet.approvals.ApprovalEntry,
    ): Set<com.bawa.wallet.approvals.ApprovalEntry> = revoking + entry

    /** At resolution: only CONFIRMED removes the entry. */
    fun entriesAfterResolution(
        entries: List<com.bawa.wallet.approvals.ApprovalEntry>,
        entry: com.bawa.wallet.approvals.ApprovalEntry,
        resolution: RevokeResolution,
    ): List<com.bawa.wallet.approvals.ApprovalEntry> = when (resolution) {
        RevokeResolution.CONFIRMED -> entries.filter { it != entry }
        RevokeResolution.FAILED, RevokeResolution.STILL_PENDING ->
            if (entry in entries) entries else entries + entry
    }

    /** At resolution: CONFIRMED and FAILED clear the mark;
     *  STILL_PENDING keeps it (the wait may be re-run by a
     *  later rescan, which re-reads the live allowance). */
    fun revokingAfterResolution(
        revoking: Set<com.bawa.wallet.approvals.ApprovalEntry>,
        entry: com.bawa.wallet.approvals.ApprovalEntry,
        resolution: RevokeResolution,
    ): Set<com.bawa.wallet.approvals.ApprovalEntry> = when (resolution) {
        RevokeResolution.STILL_PENDING -> revoking + entry
        RevokeResolution.CONFIRMED, RevokeResolution.FAILED -> revoking - entry
    }

    /**
     * AUD-009's partial-scan statement — the ONLY place the
     * incompleteness fact is stated: the failed tokens are
     * named, the scan is labelled incomplete, and the missing
     * coverage is stated plainly.
     */
    fun partialScanNotice(failedTokens: List<String>, chainName: String): String =
        "Couldn't check ${failedTokens.joinToString(", ")} on $chainName — " +
            "this scan is incomplete, and approvals for those tokens aren't shown here."

    /**
     * JOB5-WAVE1A (F-02): the manager's all-clear sentence,
     * with the recency qualifier the scan's evidence supports.
     * Discovery is bounded to the last 2,000,000 blocks
     * (ApprovalsService.SCAN_WINDOW_BLOCKS), so the sentence
     * certifies that window only — the pre-fix sentence
     * asserted "nothing can move your tokens there" with no
     * window qualifier, certifying approvals granted before
     * the window that the scan never looked for. The literal
     * change is recorded in deep-level/JOB5-WAVE1A.md.
     */
    fun allClearText(chainName: String): String =
        // BUGFIX B1: discovery is chain-wide now (untracked
        // tokens + collectibles operators included), so the
        // sentence no longer scopes itself to tracked tokens;
        // the recency qualifier stays.
        "No live approvals found on $chainName in the last 2,000,000 blocks. " +
            "Good — nothing from that period can move your tokens or collectibles there."

    /**
     * BUGFIX B1: the chain-wide leg could not be completed —
     * stated plainly, because the tracked-token results alone
     * must not read as the whole picture.
     */
    fun discoveryFailedNotice(chainName: String): String =
        "Couldn't finish checking $chainName for approvals on tokens you don't track " +
            "and for collectibles operators — some approvals may be missing here. Try a rescan."

    /** The amount word for an entry's row. Collectibles
     *  operators hold everything, not a number; an untracked
     *  token whose decimals could not be read shows raw
     *  units, labelled as such. */
    fun amountText(
        entry: com.bawa.wallet.approvals.ApprovalEntry,
        formatted: String,
    ): String = when {
        entry.kind == com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES -> "ALL"
        entry.unlimited -> "UNLIMITED"
        !entry.metadataKnown -> "${entry.allowance} raw units"
        else -> formatted
    }

    /** What revoking this entry does, in plain words. */
    fun revokeWarning(entry: com.bawa.wallet.approvals.ApprovalEntry): String {
        val who = entry.spenderLabel ?: "this spender"
        return if (entry.kind == com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES) {
            "Revoking stops $who from moving any of your ${entry.tokenName} collectibles from now on. " +
                "Past transactions are not undone."
        } else {
            "Revoking stops $who from moving your ${entry.tokenSymbol} from now on. " +
                "Past transactions are not undone."
        }
    }

    /**
     * JOB5-WAVE1A (F-02): the window-truncation statement for
     * a scan whose chain outgrew the discovery window — shown
     * alongside results as well as the empty state, since a
     * truncated scan's entries are also only the window's.
     */
    fun windowTruncatedNotice(chainName: String): String =
        "This scan covers the last 2,000,000 blocks on $chainName — " +
            "approvals granted earlier than that aren't shown here."

    /**
     * AUD-100: Confirm enables only when the revoke was
     * prepared at ask time and produced a fee figure — not
     * while preparation is running, not after it failed, and
     * not while the send itself is busy.
     */
    // ---- C3 item 9: display order / search / chain pick ----

    /** Risk first: unlimited + all-collectibles ahead of
     *  finite allowances; service order kept inside a tier. */
    fun displayOrder(
        entries: List<com.bawa.wallet.approvals.ApprovalEntry>,
    ): List<com.bawa.wallet.approvals.ApprovalEntry> =
        entries.sortedBy {
            if (it.unlimited ||
                it.kind ==
                com.bawa.wallet.approvals.ApprovalKind.ALL_COLLECTIBLES
            ) {
                0
            } else {
                1
            }
        }

    /** Search over symbol, token name and spender. */
    fun filterEntries(
        entries: List<com.bawa.wallet.approvals.ApprovalEntry>,
        query: String,
    ): List<com.bawa.wallet.approvals.ApprovalEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries
        return entries.filter {
            it.tokenSymbol.lowercase().contains(q) ||
                it.tokenName.lowercase().contains(q) ||
                (it.spenderLabel?.lowercase()?.contains(q) == true) ||
                it.spender.lowercase().contains(q)
        }
    }

    fun chainMatches(query: String, name: String, symbol: String, chainId: Long): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return name.lowercase().contains(q) ||
            symbol.lowercase().contains(q) ||
            chainId.toString() == q
    }

    fun revokeConfirmEnabled(
        preparing: Boolean,
        feeText: String?,
        prepareError: String?,
        busy: Boolean,
    ): Boolean = !busy && !preparing && prepareError == null && feeText != null
}
