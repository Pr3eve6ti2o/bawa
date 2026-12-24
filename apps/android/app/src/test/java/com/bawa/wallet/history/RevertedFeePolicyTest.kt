package com.bawa.wallet.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PR-6 (pipeline plan 4.2): the Activity-side reverted-fee
 * decision. The line exists for exactly one class — a mined,
 * non-"ok" history item (the feed's own Failed rule) — and
 * for nothing else: a pending item has been charged nothing,
 * an "ok" item moved its payment, and a blank status claims
 * nothing. The wording is the one shared line, verbatim.
 */
class RevertedFeePolicyTest {

    @Test
    fun revertedItemEarnsTheFeeChargedLine() {
        assertEquals(RevertedFeePolicy.LINE, RevertedFeePolicy.lineFor(pending = false, status = "error"))
        // The status read is case-insensitive, like the
        // feed's own status rule.
        assertEquals(RevertedFeePolicy.LINE, RevertedFeePolicy.lineFor(pending = false, status = "ERROR"))
    }

    @Test
    fun pendingOkAndBlankItemsEarnNoLine() {
        assertNull(RevertedFeePolicy.lineFor(pending = true, status = "error"))
        assertNull(RevertedFeePolicy.lineFor(pending = true, status = "pending"))
        assertNull(RevertedFeePolicy.lineFor(pending = false, status = "ok"))
        assertNull(RevertedFeePolicy.lineFor(pending = false, status = "OK"))
        assertNull(RevertedFeePolicy.lineFor(pending = false, status = ""))
    }

    // ---------- QA-007: direction-aware wording ----------

    @Test
    fun incomingFailureGetsTheIncomingLineOutgoingKeepsThePinnedLine() {
        // The register's case: a Received / Failed item must
        // not claim "you still paid the network fee".
        assertEquals(
            RevertedFeePolicy.INCOMING_LINE,
            RevertedFeePolicy.lineFor(pending = false, status = "error", direction = Direction.IN),
        )
        assertEquals(
            "This transaction failed on-chain; no funds moved. The sender paid the network fee.",
            RevertedFeePolicy.INCOMING_LINE,
        )
        assertEquals(
            RevertedFeePolicy.LINE,
            RevertedFeePolicy.lineFor(pending = false, status = "error", direction = Direction.OUT),
        )
        // A self-send paid its own fee: the outgoing wording
        // stays true there.
        assertEquals(
            RevertedFeePolicy.LINE,
            RevertedFeePolicy.lineFor(pending = false, status = "error", direction = Direction.SELF),
        )
    }

    @Test
    fun directionAwareEligibilityMatchesTheBaseRule() {
        assertNull(RevertedFeePolicy.lineFor(pending = true, status = "error", direction = Direction.IN))
        assertNull(RevertedFeePolicy.lineFor(pending = false, status = "ok", direction = Direction.IN))
        assertNull(RevertedFeePolicy.lineFor(pending = false, status = "", direction = Direction.IN))
    }
}
