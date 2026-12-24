package com.bawa.wallet.ui

import com.bawa.wallet.data.BalanceRefreshPolicy
import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ANATOMYFIX Batch C regression pins (visual6h W5b/W6b/
 * W8a/W8b/W9/RT2): connect Reject pinned (VH-311),
 * Accounts double-tap collapse (VH-621), offline total
 * collapse (VH-646/302), 320dp title / landscape /
 * font-2.0 warning (VH-520/521/523/703), SOL review gate
 * (VH-211). Pure-policy halves plus structural source
 * pins for the layout mechanisms.
 */
class AnatomyFixBatchCTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    // ---- VH-646: offline refresh must not evict the cache ----

    @Test
    fun fallbackEvictionNeedsProofChainAnswered() {
        // All reads failed (offline): keep every cached row.
        assertFalse(BalanceRefreshPolicy.evictAfterFallbackFailure(false))
        // One read landed: chain reachable, failed leg evicts.
        assertTrue(BalanceRefreshPolicy.evictAfterFallbackFailure(true))
        // Multicall answered, leg failed: AUD-022 unchanged.
        assertTrue(BalanceRefreshPolicy.evictAfterMulticallLegFailure())
    }

    @Test
    fun settledTotalIsHeldEvenWhenPartial() {
        // Permanent "1 unpriced": settled partial figure is
        // recorded, then held against a collapsed refresh.
        val settled = HomeTotalPolicy.recordSettled(
            BigDecimal("2585.00"), refreshing = false, refreshFailed = false,
        )
        assertEquals(BigDecimal("2585.00"), settled)
        assertEquals(
            BigDecimal("2585.00"),
            HomeTotalPolicy.displayTotal(
                BigDecimal("0.00"), incomplete = true, lastComplete = settled,
            ),
        )
        // Never record mid-refresh or after failure.
        assertNull(
            HomeTotalPolicy.recordSettled(
                BigDecimal("0.00"), refreshing = true, refreshFailed = false,
            ),
        )
        assertNull(
            HomeTotalPolicy.recordSettled(
                BigDecimal("0.00"), refreshing = false, refreshFailed = true,
            ),
        )
        assertNull(
            HomeTotalPolicy.recordSettled(
                null, refreshing = false, refreshFailed = false,
            ),
        )
    }

    // ---- VH-621: Accounts entry double-tap ----

    @Test
    fun collapseToggleIgnoresEntryDoubleTap() {
        assertFalse(ManageWalletPolicy.collapseToggleAllowed(0))
        assertFalse(ManageWalletPolicy.collapseToggleAllowed(300))
        assertTrue(
            ManageWalletPolicy.collapseToggleAllowed(
                ManageWalletPolicy.ENTRY_TAP_GUARD_MS,
            ),
        )
        assertTrue(ManageWalletPolicy.collapseToggleAllowed(5_000))
    }

    @Test
    fun accountsCollapsedGroupNamesItsCount() {
        val accounts = read("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("\"accounts-group-collapsed-count\""))
        assertTrue(accounts.contains("collapseToggleAllowed"))
        // Rename Save/Cancel inside the brought-into-view
        // column (VH-624).
        assertTrue(accounts.contains("VH-624"))
    }

    // ---- VH-311: connect actions pinned, facts scroll ----

    @Test
    fun dappSheetPinsActionsBelowScrollingFacts() {
        val sheets = read("dapp/DappSheets.kt")
        assertTrue(sheets.contains("private fun SheetLayout("))
        // All five sheets use it; Reject stays a full peer.
        assertEquals(5, sheets.split("SheetLayout(content = {").size - 1)
        assertTrue(sheets.contains("testTag = \"dapp-reject\""))
        assertTrue(sheets.contains("testTag = \"dapp-connect-approve\""))
        // The old single scrolling column is gone.
        assertFalse(sheets.contains(".verticalScroll(rememberScrollState())\n                // Wave3"))
    }

    // ---- VH-211: SOL review gate before broadcast ----

    @Test
    fun solSendReviewsBeforeBroadcast() {
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertTrue(nonEvm.contains("\"nonevm-review\""))
        assertTrue(nonEvm.contains("\"nonevm-sol-swipe\""))
        assertTrue(nonEvm.contains("review = to.trim() to lam"))
        // solSend is reached only from the review confirm.
        assertEquals(1, nonEvm.split("vm.solSend(").size - 1)
        assertTrue(nonEvm.contains("val snapshot = review"))
    }

    // ---- VH-523: destination-tag warning survives font 2.0 ----

    @Test
    fun destinationTagWarningIsBannerNotSupportingSlot() {
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertTrue(nonEvm.contains("\"nonevm-destination-tag-warning\""))
        assertFalse(
            nonEvm.contains(
                "description = stringResource(R.string.nonevm_destination_tag_detail)",
            ),
        )
    }

    // ---- VH-520/703/521: matrix column + short height ----

    @Test
    fun rowIdentityColumnNeverCollapsesAt320dp() {
        // 320dp window, 16dp margins: row 288, disc 44, gaps 12.
        val at320 = AdaptiveLayoutPolicy.rowColumns(288, discDp = 44, gapDp = 12)
        assertTrue(
            "identity ${at320.identityDp} below floor",
            at320.identityDp >= AdaptiveLayoutPolicy.IDENTITY_MIN_DP,
        )
        assertTrue(at320.amountDp >= AdaptiveLayoutPolicy.AMOUNT_MIN_DP)
        // Normal phone: amount capped, identity keeps the rest.
        val at411 = AdaptiveLayoutPolicy.rowColumns(379, discDp = 44, gapDp = 12)
        assertTrue(at411.identityDp > at320.identityDp)
        assertTrue(at411.amountDp <= 379 * 45 / 100)
        // Degenerate width shares proportionally, never 1.9dp.
        val tiny = AdaptiveLayoutPolicy.rowColumns(160, discDp = 44, gapDp = 12)
        assertTrue(tiny.identityDp > 20)
    }

    @Test
    fun shortHeightIsLandscapeClass() {
        assertTrue(AdaptiveLayoutPolicy.isShortHeight(411))
        assertTrue(AdaptiveLayoutPolicy.isShortHeight(480))
        assertFalse(AdaptiveLayoutPolicy.isShortHeight(914))
        assertFalse(AdaptiveLayoutPolicy.isShortHeight(0))
    }
}
