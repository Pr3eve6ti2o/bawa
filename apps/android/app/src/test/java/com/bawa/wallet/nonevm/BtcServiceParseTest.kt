package com.bawa.wallet.nonevm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JOB5-WAVE3J1 (T-08 / G-04): the pure parse seam behind the
 * nonevm findings NE-05 and NE-11.
 *
 * NE-05's seam is [BtcSpendPolicy.parseUtxo] — the pure parse
 * Wave 2G extracted from `BtcService.utxos()` — together with
 * [BtcSpendPolicy.spendable], the planning boundary Wave 2G
 * itself established ("filtering lives here, at the planning
 * boundary": `NonEvmSigner.planAndSignBtc` applies it to
 * whatever list it is handed, and only what survives reaches
 * the private `hexToBytesReversed`, whose `substring(…).toInt(16)`
 * is what a non-hex txid crashes). A UTXO that can crash — or
 * silently corrupt — planning must therefore never survive
 * [BtcSpendPolicy.spendable].
 *
 * NE-11 has NO such seam: `BtcService.feeRateSatPerVb()` inlines
 * its parse (`root["economyFee"]…toLongOrNull() ?: 1L`) inside a
 * suspend network call over the non-injectable `NonEvmHttp`
 * object, so the fallback choice exposes nothing a JVM test can
 * drive or observe. Recorded in JOB5-WAVE3J1.md; no test is
 * written for NE-11 in this wave.
 */
class BtcServiceParseTest {

    private val validTxid = "ab".repeat(32)

    private fun utxoElement(
        txid: String,
        confirmed: Boolean = true,
        extra: String = """"vout":1,"value":50000,""",
    ): BtcUtxo = BtcSpendPolicy.parseUtxo(
        NonEvmHttp.parse(
            """{"txid":"$txid",$extra"status":{"confirmed":$confirmed}}""",
        ),
    )

    @Test
    fun nonHexTxidIsNeverSpendable() {
        // FAIL-BEFORE PROOF (NE-05): a present-but-non-hex txid
        // passes parseUtxo's filter today (only an EMPTY txid is
        // filtered, in BtcService.utxos) and, being confirmed,
        // isSpendable returns true — so it reaches planning and
        // throws NumberFormatException inside hexToBytesReversed
        // instead of failing cleanly as an unusable UTXO read.
        // The correct behaviour pinned here: a malformed txid is
        // not spendable. FAILS on the current code by
        // construction; see JOB5-WAVE3J1.md.
        val malformed = utxoElement(txid = "zz".repeat(32))
        assertEquals("zz".repeat(32), malformed.txid)
        assertFalse(
            "a non-hex txid must not be spendable (NE-05)",
            BtcSpendPolicy.isSpendable(malformed),
        )
    }

    @Test
    fun spendableSelectionDropsTheNonHexTxidAndKeepsTheValidUtxo() {
        // FAIL-BEFORE PROOF (NE-05), at the selection the signer
        // actually consumes: the valid UTXO survives, the
        // malformed one does not — planning is handed only
        // outputs it can encode. FAILS on the current code.
        val valid = utxoElement(txid = validTxid)
        val malformed = utxoElement(txid = "not-hex-at-all")
        assertEquals(
            listOf(valid),
            BtcSpendPolicy.spendable(listOf(malformed, valid)),
        )
    }

    @Test
    fun shortTxidIsNeverSpendable() {
        // FAIL-BEFORE PROOF (NE-05, truncation leg): a txid is
        // a 32-byte hash — 64 hex chars. A short hex string is
        // still hex, so it passes every current check, and
        // hexToBytesReversed silently encodes a truncated hash
        // for the planner. The correct behaviour pinned here:
        // a txid that is not exactly 64 hex chars is not
        // spendable. FAILS on the current code by construction.
        val short = utxoElement(txid = "abcd")
        assertFalse(
            "a txid that is not a full 32-byte hash must not be spendable (NE-05)",
            BtcSpendPolicy.isSpendable(short),
        )
    }

    @Test
    fun validConfirmedUtxoParsesAndStaysSpendable() {
        // GUARD (passes before and after any NE-05 fix): the
        // legitimate shape is unchanged — fields carried
        // verbatim, confirmed, spendable.
        val utxo = utxoElement(txid = validTxid)
        assertEquals(validTxid, utxo.txid)
        assertEquals(1, utxo.vout)
        assertEquals(50_000L, utxo.valueSats)
        assertTrue(utxo.confirmed)
        assertTrue(BtcSpendPolicy.isSpendable(utxo))
    }

    @Test
    fun missingVoutAndValueDefaultToZeroAtTheParseSeam() {
        // Pins the CURRENT lenient defaults NE-05 also records
        // (missing vout/value -> 0): the parse itself is total
        // and never throws on a sparse esplora element. The
        // phantom-UTXO consequence is bounded by the planner
        // (a 0-value input contributes nothing); what NE-05
        // requires to change is the malformed-txid path above,
        // not this totality.
        val sparse = BtcSpendPolicy.parseUtxo(
            NonEvmHttp.parse("""{"txid":"$validTxid"}"""),
        )
        assertEquals(0, sparse.vout)
        assertEquals(0L, sparse.valueSats)
        assertFalse(sparse.confirmed)
    }
}
