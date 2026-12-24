package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.prices.ChangeCache
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.ui.FieldCompositionPolicy
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.formatTokenAmountExact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * Continuation batch 7 hygiene: SA-06 closes (the last five
 * force-unwraps, FieldComposition + SendErrorPolicy) and the
 * batch7 audit's HIGH is pinned — indexer/aggregator token
 * decimals outside the house 0..36 range must never reach
 * TEN.pow (negative throws, huge allocates unbounded; a
 * persisted poison history row re-crashed every Activity
 * open). Out-of-range reads as unknown / raw smallest units,
 * never a mis-scaled figure and never a crash.
 */
class ContinuationBatch7HygieneTest {

    @Test
    fun sendErrorRefusedPassthroughSurvivesWithoutUnwrap() {
        // Authored refusal copy passes through trimmed, both legs.
        assertEquals(
            "Watch-only account can't send.",
            SendErrorPresentation.prepareLine(
                "  Watch-only account can't send.  ", "ETH",
            ).en(),
        )
        assertEquals(
            "Watch-only account can't send.",
            SendErrorPresentation.broadcastLine(
                "  Watch-only account can't send.  ", "ETH",
            ).en(),
        )
        // Null / blank classify UNKNOWN — generic lines, no crash.
        assertEquals(
            "Could not prepare this transaction.",
            SendErrorPresentation.prepareLine(null, "ETH").en(),
        )
        assertEquals(
            SendErrorPresentation.OUTCOME_UNKNOWN.en(),
            SendErrorPresentation.broadcastLine("   ", "ETH").en(),
        )
    }

    @Test
    fun fieldSlotDecisionUnchanged() {
        val slot = FieldCompositionPolicy::supportingSlot
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.ERROR,
            slot("bad", "hint", false, false),
        )
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.DESCRIPTION_ERROR,
            slot(null, "load failed", true, false),
        )
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.DESCRIPTION,
            slot(null, "hint", false, false),
        )
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.RESERVED,
            slot(null, null, false, true),
        )
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.NONE,
            slot(null, null, false, false),
        )
    }

    @Test
    fun lastTwoFilesCarryNoForceUnwrap() {
        for (path in listOf(
            "ui/FieldComposition.kt",
            "send/SendErrorPolicy.kt",
        )) {
            val file = listOf(
                File("app/src/main/java/com/bawa/wallet/$path"),
                File("src/main/java/com/bawa/wallet/$path"),
            ).first { it.isFile }
            val code = file.readLines().joinToString("\n") { line ->
                line.replace(Regex("\"\"\"[\\s\\S]*?\"\"\""), "\"\"")
                    .replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")
                    .substringBefore("//")
            }
            assertTrue(
                "$path must stay at zero force-unwraps (SA-06)",
                !code.contains("!!"),
            )
        }
    }

    @Test
    fun implausibleDecimalsRenderRawUnitsNeverCrash() {
        val raw = BigInteger("1234567")
        // Negative decimals threw in TEN.pow; huge allocated
        // an unbounded integer. Both now render raw units.
        assertEquals("1,234,567 TOK", formatTokenAmount(raw, -1, "TOK"))
        assertEquals(
            "1,234,567 TOK",
            formatTokenAmount(raw, Int.MAX_VALUE, "TOK"),
        )
        assertEquals(
            "1,234,567 TOK",
            formatTokenAmountExact(raw, -18, "TOK"),
        )
        assertEquals(
            "1,234,567 TOK",
            formatTokenAmountExact(raw, 37, "TOK"),
        )
        // In-range behaviour is byte-identical to before.
        assertEquals("1.234567 TOK", formatTokenAmount(raw, 6, "TOK"))
        assertEquals("1.234567 TOK", formatTokenAmountExact(raw, 6, "TOK"))
        assertEquals("0 ETH", formatTokenAmount(BigInteger.ZERO, 18, "ETH"))
    }

    @Test
    fun poisonHistoryDecimalsReadAsUnknown() {
        fun item(decimals: Int?) = HistoryItem(
            chainId = 1L,
            hash = "0xabc",
            timestampMillis = 1_000L,
            direction = Direction.IN,
            counterparty = null,
            valueRaw = "1000000",
            feeWei = null,
            status = "ok",
            method = null,
            isTokenTransfer = true,
            tokenContract = "0x0000000000000000000000000000000000000001",
            tokenSymbol = "TOK",
            tokenDecimals = decimals,
            pending = false,
        )
        assertEquals(6, ActivityFeed.decimalsFor(item(6), Chain.ETHEREUM))
        assertNull(ActivityFeed.decimalsFor(item(-1), Chain.ETHEREUM))
        assertNull(
            ActivityFeed.decimalsFor(item(Int.MAX_VALUE), Chain.ETHEREUM),
        )
        assertNull(ActivityFeed.decimalsFor(item(null), Chain.ETHEREUM))
    }

    @Test
    fun futureFetchStampIsStaleNotFreshForever() {
        val ttl = ChangeCache.TTL_MS
        assertTrue(ChangeCache.isFresh(1_000L, 1_000L + ttl - 1, ttl))
        assertFalse(ChangeCache.isFresh(1_000L, 1_000L + ttl, ttl))
        // Wall clock moved back past the fetch stamp.
        assertFalse(ChangeCache.isFresh(10_000L, 1_000L, ttl))
        assertFalse(ChangeCache.isFresh(0L, 1_000L, ttl))
    }
}
