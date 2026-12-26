package com.bawa.wallet.nonevm

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JOB5-WAVE3K (NE-11): the pure fee-parse seam [BtcFees]
 * extracted from `BtcService.feeRateSatPerVb()`. Before the
 * extraction the fallback was a silent `?: 1L` inlined in a
 * suspend network call over the non-injectable `NonEvmHttp`
 * object — nothing could observe or pin that the fallback
 * had been chosen (recorded as "no seam exists" in
 * JOB5-WAVE3J1). These tests pin the now-visible choice:
 * a garbage or missing `economyFee` yields the NAMED
 * [BtcFees.FeeRateResult.Fallback], and a usable figure
 * yields [BtcFees.FeeRateResult.Parsed] with the behaviour
 * for valid responses unchanged.
 */
class BtcFeeParseTest {

    private fun parse(json: String): BtcFees.FeeRateResult =
        BtcFees.parseEconomyFee(NonEvmHttp.parse(json).jsonObject)

    @Test
    fun garbageEconomyFeeUsesTheNamedFallback() {
        val result = parse("""{"economyFee":"not-a-number"}""")
        assertTrue(
            "a garbage economyFee must choose the named fallback (NE-11)",
            result is BtcFees.FeeRateResult.Fallback,
        )
        assertEquals(BtcFees.FALLBACK_SAT_PER_VB, result.rateSatPerVb)
        assertEquals(1L, result.rateSatPerVb)
    }

    @Test
    fun missingEconomyFeeUsesTheNamedFallback() {
        val result = parse("""{"fastestFee":12,"halfHourFee":8}""")
        assertTrue(result is BtcFees.FeeRateResult.Fallback)
        assertEquals(1L, result.rateSatPerVb)
    }

    @Test
    fun validEconomyFeeParsesAndIsNotTheFallback() {
        // GUARD: behaviour for valid responses is unchanged.
        val result = parse("""{"economyFee":7}""")
        assertEquals(BtcFees.FeeRateResult.Parsed(7L), result)
        assertEquals(7L, result.rateSatPerVb)
    }

    @Test
    fun parsedRateBelowTheFloorIsFlooredButStillParsed() {
        // A supplied 0 is a parsed figure floored at 1 sat/vB
        // (the pre-fix maxOf behaviour), NOT a fallback: the
        // endpoint did answer, so the fallback was not chosen.
        val result = parse("""{"economyFee":0}""")
        assertEquals(BtcFees.FeeRateResult.Parsed(1L), result)
    }
}

/** B15 wave 2: prevout verification parse seam. */
class BtcPrevoutTest {

    private val txid = "a".repeat(64)
    private val address = "bc1qexampleaddress"
    private val utxo = BtcUtxo(txid, 1, 50_000, confirmed = true)

    private fun tx(value: Long, addr: String, id: String = txid): String =
        """{"txid":"$id","vout":[
          {"value":1,"scriptpubkey_address":"bc1qother"},
          {"value":$value,"scriptpubkey_address":"$addr"}
        ]}"""

    @Test
    fun matchingPrevoutVerifies() {
        val parsed = NonEvmHttp.parse(tx(50_000, address)).jsonObject
        assertTrue(BtcPrevouts.matches(parsed, utxo, address))
    }

    @Test
    fun inflatedValueOrStrangerAddressRefuses() {
        val inflated = NonEvmHttp.parse(tx(60_000, address)).jsonObject
        assertTrue(!BtcPrevouts.matches(inflated, utxo, address))
        val stranger = NonEvmHttp.parse(tx(50_000, "bc1qstranger")).jsonObject
        assertTrue(!BtcPrevouts.matches(stranger, utxo, address))
        val wrongTx = NonEvmHttp.parse(
            tx(50_000, address, id = "b".repeat(64)),
        ).jsonObject
        assertTrue(!BtcPrevouts.matches(wrongTx, utxo, address))
    }
}
