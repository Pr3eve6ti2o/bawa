package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI2-2: the approvals manager's presentation policy —
 * the partial-scan statement (AUD-009's data, stated once),
 * the body state machine (a partial scan is never an
 * all-clear), and the revoke Confirm gate (AUD-100: no
 * prepared fee, no confirm).
 */
class ApprovalsPolicyTest {

    @Test
    fun partialNoticeNamesEveryFailedTokenAndTheChain() {
        assertEquals(
            "Couldn't check DAI on Base — this scan is incomplete, " +
                "and approvals for those tokens aren't shown here.",
            ApprovalsPolicy.partialScanNotice(listOf("DAI"), "Base"),
        )
        assertEquals(
            "Couldn't check DAI, WETH on Base — this scan is incomplete, " +
                "and approvals for those tokens aren't shown here.",
            ApprovalsPolicy.partialScanNotice(listOf("DAI", "WETH"), "Base"),
        )
    }

    @Test
    fun allClearTextCarriesTheRecencyQualifier() {
        // JOB5-WAVE1A (F-02): the pre-fix sentence asserted
        // "nothing can move your tokens there" with no window
        // qualifier, certifying approvals granted before the
        // 2,000,000-block discovery window that the scan never
        // looked for. The qualified sentence is pinned here;
        // the before/after literals are recorded in
        // deep-level/JOB5-WAVE1A.md.
        assertEquals(
            "No live approvals found on Base in the last 2,000,000 blocks. " +
                "Good — nothing from that period can move your tokens or collectibles there.",
            ApprovalsPolicy.allClearText("Base"),
        )
    }

    @Test
    fun windowTruncatedNoticeStatesTheBound() {
        // JOB5-WAVE1A (F-02): a truncated scan states its
        // bound and what it cannot show.
        assertEquals(
            "This scan covers the last 2,000,000 blocks on Base — " +
                "approvals granted earlier than that aren't shown here.",
            ApprovalsPolicy.windowTruncatedNotice("Base"),
        )
    }

    @Test
    fun bodyStateKeepsPartialDistinctFromAllClear() {
        assertEquals(
            ApprovalsPolicy.Body.SCANNING,
            ApprovalsPolicy.bodyState(scanning = true, entriesEmpty = true, failedCount = 0),
        )
        // Scanning wins even over a partial result set.
        assertEquals(
            ApprovalsPolicy.Body.SCANNING,
            ApprovalsPolicy.bodyState(scanning = true, entriesEmpty = false, failedCount = 2),
        )
        assertEquals(
            ApprovalsPolicy.Body.PARTIAL_EMPTY,
            ApprovalsPolicy.bodyState(scanning = false, entriesEmpty = true, failedCount = 1),
        )
        assertEquals(
            ApprovalsPolicy.Body.ALL_CLEAR,
            ApprovalsPolicy.bodyState(scanning = false, entriesEmpty = true, failedCount = 0),
        )
        assertEquals(
            ApprovalsPolicy.Body.ENTRIES,
            ApprovalsPolicy.bodyState(scanning = false, entriesEmpty = false, failedCount = 0),
        )
        // A partial scan WITH entries is still the entries
        // body — the banner above it carries the partial fact.
        assertEquals(
            ApprovalsPolicy.Body.ENTRIES,
            ApprovalsPolicy.bodyState(scanning = false, entriesEmpty = false, failedCount = 3),
        )
    }

    // ---- JOB5-WAVE2H (F-02): the revoke entry lifecycle ----
    // Pre-fix the screen filtered the entry out at broadcast;
    // these seams did not exist and the lifecycle below was
    // unrepresentable.

    private fun entry(symbol: String) = com.bawa.wallet.approvals.ApprovalEntry(
        chainId = 8453,
        tokenContract = "0xaaaa",
        tokenName = "$symbol Token",
        tokenSymbol = symbol,
        tokenDecimals = 18,
        spender = "0xbbbb",
        spenderLabel = null,
        allowance = java.math.BigInteger.TEN,
        unlimited = false,
    )

    @Test
    fun broadcastKeepsTheEntryAndMarksItRevoking() {
        val dai = entry("DAI")
        val entries = listOf(dai, entry("WETH"))
        assertEquals(entries, ApprovalsPolicy.entriesAfterBroadcast(entries, dai))
        assertEquals(
            setOf(dai),
            ApprovalsPolicy.revokingAfterBroadcast(emptySet(), dai),
        )
    }

    @Test
    fun onlyAConfirmedRevokeRemovesTheEntry() {
        val dai = entry("DAI")
        val entries = listOf(dai, entry("WETH"))
        val revoking = setOf(dai)
        // Confirmed: entry gone, mark cleared.
        assertEquals(
            listOf(entry("WETH")),
            ApprovalsPolicy.entriesAfterResolution(
                entries, dai, ApprovalsPolicy.RevokeResolution.CONFIRMED,
            ),
        )
        assertEquals(
            emptySet<com.bawa.wallet.approvals.ApprovalEntry>(),
            ApprovalsPolicy.revokingAfterResolution(
                revoking, dai, ApprovalsPolicy.RevokeResolution.CONFIRMED,
            ),
        )
        // Failed on-chain: the live entry is restored as a
        // plain row (mark cleared) with no rescan involved.
        assertEquals(
            entries,
            ApprovalsPolicy.entriesAfterResolution(
                entries, dai, ApprovalsPolicy.RevokeResolution.FAILED,
            ),
        )
        assertEquals(
            emptySet<com.bawa.wallet.approvals.ApprovalEntry>(),
            ApprovalsPolicy.revokingAfterResolution(
                revoking, dai, ApprovalsPolicy.RevokeResolution.FAILED,
            ),
        )
        // Inconclusive wait: entry stays AND stays marked —
        // its fate is unknown, so it must read as neither
        // revoked nor settled.
        assertEquals(
            entries,
            ApprovalsPolicy.entriesAfterResolution(
                entries, dai, ApprovalsPolicy.RevokeResolution.STILL_PENDING,
            ),
        )
        assertEquals(
            revoking,
            ApprovalsPolicy.revokingAfterResolution(
                revoking, dai, ApprovalsPolicy.RevokeResolution.STILL_PENDING,
            ),
        )
    }

    @Test
    fun scanErrorNoticeStatesTheScanDidNotFinish() {
        // JOB5-WAVE2H (F-03): pins the scan-failure statement.
        assertEquals(
            "Couldn't scan for approvals on Base — the scan didn't finish, " +
                "so approvals may be missing here. Try a rescan.",
            ApprovalsPolicy.scanErrorNotice("Base"),
        )
    }

    @Test
    fun bodyStateWithAFailedScanIsNeverAllClear() {
        // JOB5-WAVE2H (F-03): an empty list from a scan that
        // never completed takes the partial body, not the
        // all-clear — pre-fix bodyState had no scan-failure
        // input and returned ALL_CLEAR here.
        assertEquals(
            ApprovalsPolicy.Body.PARTIAL_EMPTY,
            ApprovalsPolicy.bodyState(
                scanning = false, entriesEmpty = true, failedCount = 0, scanFailed = true,
            ),
        )
        // A failed scan WITH entries still shows the entries
        // (the banner carries the failure fact).
        assertEquals(
            ApprovalsPolicy.Body.ENTRIES,
            ApprovalsPolicy.bodyState(
                scanning = false, entriesEmpty = false, failedCount = 0, scanFailed = true,
            ),
        )
    }

    @Test
    fun revokeConfirmNeedsAPreparedFee() {
        assertTrue(
            ApprovalsPolicy.revokeConfirmEnabled(
                preparing = false, feeText = "0.00042 ETH", prepareError = null, busy = false,
            ),
        )
        // Still preparing: no figure yet, no confirm.
        assertFalse(
            ApprovalsPolicy.revokeConfirmEnabled(
                preparing = true, feeText = null, prepareError = null, busy = false,
            ),
        )
        // Preparation failed: the revoke cannot be signed blind.
        assertFalse(
            ApprovalsPolicy.revokeConfirmEnabled(
                preparing = false, feeText = null, prepareError = "Simulation failed", busy = false,
            ),
        )
        // A stale figure alongside a failure still blocks.
        assertFalse(
            ApprovalsPolicy.revokeConfirmEnabled(
                preparing = false, feeText = "0.00042 ETH", prepareError = "Simulation failed", busy = false,
            ),
        )
        // No figure at all (never prepared): blocked.
        assertFalse(
            ApprovalsPolicy.revokeConfirmEnabled(
                preparing = false, feeText = null, prepareError = null, busy = false,
            ),
        )
        // Busy sending: blocked.
        assertFalse(
            ApprovalsPolicy.revokeConfirmEnabled(
                preparing = false, feeText = "0.00042 ETH", prepareError = null, busy = true,
            ),
        )
    }

    @Test
    fun discoveryFailedNoticeIsPlainAndNamesTheGap() {
        val notice = ApprovalsPolicy.discoveryFailedNotice("Base")
        assertTrue(notice.contains("tokens you don't track"))
        assertTrue(notice.contains("collectibles"))
        assertTrue(notice.contains("may be missing"))
    }

    @Test
    fun amountTextAndRevokeWarningByKind() {
        val collectibles = com.bawa.wallet.approvals.ApprovalsService
            .buildCollectiblesEntry(8453, "0x2222222222222222222222222222222222222222",
                "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE", "Cool Cats")
        assertEquals("ALL", ApprovalsPolicy.amountText(collectibles, "ignored"))
        assertTrue(ApprovalsPolicy.revokeWarning(collectibles).contains("Cool Cats collectibles"))
        val unknown = com.bawa.wallet.approvals.ApprovalsService.buildDiscoveredEntry(
            8453, "0x1111111111111111111111111111111111111111",
            "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            java.math.BigInteger("12345"), null,
        )
        assertEquals("12345 raw units", ApprovalsPolicy.amountText(unknown, "ignored"))
        assertTrue(ApprovalsPolicy.revokeWarning(unknown).contains("Unknown token"))
    }
}
