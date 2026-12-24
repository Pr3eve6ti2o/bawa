package com.bawa.wallet.nonevm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PR-6 (pipeline plan 4.9): BTC confirmation counts from
 * esplora data. Under test: the status parse (no status
 * block is no evidence — null, never "unconfirmed"), the
 * derivation (tip − block + 1; unconfirmed is a real 0; any
 * missing input is an unknown count, never a guess), and
 * the line's bands (the ≈6 rule stated below six, met at
 * six and above).
 */
class BtcConfirmationsTest {

    private fun statusJson(text: String) =
        Json.parseToJsonElement(text).jsonObject

    @Test
    fun parsesTheEsploraStatusBlock() {
        val confirmed = BtcConfirmations.parseStatus(
            statusJson("""{"status":{"confirmed":true,"block_height":800100,"block_hash":"x"}}"""),
        )
        assertEquals(BtcTxStatus(confirmed = true, blockHeight = 800100L), confirmed)
        val unconfirmed = BtcConfirmations.parseStatus(
            statusJson("""{"status":{"confirmed":false}}"""),
        )
        assertEquals(BtcTxStatus(confirmed = false, blockHeight = null), unconfirmed)
    }

    @Test
    fun missingOrMalformedStatusIsNoEvidence() {
        assertNull(BtcConfirmations.parseStatus(statusJson("""{"txid":"abc"}""")))
        assertNull(BtcConfirmations.parseStatus(statusJson("""{"status":{}}""")))
    }

    @Test
    fun countDerivesOnlyFromCompleteInputs() {
        val mined = BtcTxStatus(confirmed = true, blockHeight = 800100L)
        assertEquals(1L, BtcConfirmations.count(mined, tipHeight = 800100L))
        assertEquals(6L, BtcConfirmations.count(mined, tipHeight = 800105L))
        assertEquals(11L, BtcConfirmations.count(mined, tipHeight = 800110L))
        // A racing tip read below the block clamps to the
        // block's own confirmation — the block exists.
        assertEquals(1L, BtcConfirmations.count(mined, tipHeight = 800099L))
        // Unconfirmed is a real zero, with or without a tip.
        assertEquals(0L, BtcConfirmations.count(BtcTxStatus(false, null), tipHeight = 800100L))
        assertEquals(0L, BtcConfirmations.count(BtcTxStatus(false, null), tipHeight = null))
        // Confirmed but underivable: unknown, never guessed.
        assertNull(BtcConfirmations.count(mined, tipHeight = null))
        assertNull(BtcConfirmations.count(BtcTxStatus(true, null), tipHeight = 800100L))
    }

    @Test
    fun lineStatesTheCountAndTheSixRule() {
        assertNull(BtcConfirmations.line(null))
        assertEquals(
            "Unconfirmed — in the mempool, waiting for a block.",
            BtcConfirmations.line(0L),
        )
        assertEquals(
            "1 confirmation — around 6 is usually treated as settled.",
            BtcConfirmations.line(1L),
        )
        assertEquals(
            "3 confirmations — around 6 is usually treated as settled.",
            BtcConfirmations.line(3L),
        )
        assertEquals(
            "6 confirmations — settled by the usual 6-confirmation rule.",
            BtcConfirmations.line(6L),
        )
        assertEquals(
            "42 confirmations — settled by the usual 6-confirmation rule.",
            BtcConfirmations.line(42L),
        )
    }

    // DS-6 (mapping S26): the bar form of the same count —
    // the same ≈6 rule, as a fill. An unknown count earns no
    // bar; an unconfirmed transaction's real 0 fills nothing.

    @Test
    fun barFractionUnknownCountEarnsNoBar() {
        assertNull(BtcConfirmations.barFraction(null))
    }

    @Test
    fun barFractionFillsAgainstTheSixRule() {
        assertEquals(0f, BtcConfirmations.barFraction(0L)!!, 0.0001f)
        assertEquals(1f / 6f, BtcConfirmations.barFraction(1L)!!, 0.0001f)
        assertEquals(0.5f, BtcConfirmations.barFraction(3L)!!, 0.0001f)
    }

    @Test
    fun barFractionClampsAtTheMetRule() {
        assertEquals(1f, BtcConfirmations.barFraction(6L)!!, 0.0001f)
        assertEquals(1f, BtcConfirmations.barFraction(42L)!!, 0.0001f)
    }
}
