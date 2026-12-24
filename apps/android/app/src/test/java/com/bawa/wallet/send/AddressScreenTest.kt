package com.bawa.wallet.send

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G5 addendum: the native path's recipient screen. The verdict
 * mapping follows GoPlus's published address-security field
 * list; fixtures are built from that documented shape (the
 * keyless endpoint currently refuses calls — see the
 * AddressScreen KDoc — so no fixture here is a captured live
 * response, and none claims to be).
 */
class AddressScreenTest {

    private fun entry(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun cleanAddressIsSafeWithNoFlags() {
        val result = AddressScreen.evaluate(
            entry(
                """{"sanctioned":"0","phishing_activities":"0","stealing_attack":"0",
                   "money_laundering":"0","mixer_user":"0",
                   "number_of_malicious_contracts_created":"0","data_source":"GoPlus"}""",
            ),
        )
        assertEquals(ScreenLevel.SAFE, result.level)
        assertTrue(result.flags.isEmpty())
        assertEquals(null, result.failure)
    }

    @Test
    fun sanctionedAddressIsDanger() {
        val result = AddressScreen.evaluate(entry("""{"sanctioned":"1"}"""))
        assertEquals(ScreenLevel.DANGER, result.level)
        assertEquals(listOf("sanctioned address"), result.flags)
    }

    @Test
    fun phishingAndStealingAreDanger() {
        val result = AddressScreen.evaluate(
            entry("""{"phishing_activities":"1","stealing_attack":"1"}"""),
        )
        assertEquals(ScreenLevel.DANGER, result.level)
        assertTrue(result.flags.contains("phishing activity"))
        assertTrue(result.flags.contains("stealing attack"))
    }

    @Test
    fun associationFlagsAreCaution() {
        val result = AddressScreen.evaluate(
            entry("""{"mixer_user":"1","money_laundering":"1"}"""),
        )
        assertEquals(ScreenLevel.CAUTION, result.level)
        assertTrue(result.flags.contains("mixer user"))
        assertTrue(result.flags.contains("money laundering"))
    }

    @Test
    fun maliciousContractsCreatedIsCaution() {
        val result = AddressScreen.evaluate(
            entry("""{"number_of_malicious_contracts_created":"2"}"""),
        )
        assertEquals(ScreenLevel.CAUTION, result.level)
        assertEquals(listOf("created malicious contracts"), result.flags)
    }

    @Test
    fun dangerDominatesCaution() {
        val result = AddressScreen.evaluate(
            entry("""{"mixer_user":"1","cybercrime":"1"}"""),
        )
        assertEquals(ScreenLevel.DANGER, result.level)
    }

    @Test
    fun missingFieldsAreUnflaggedNeverInvented() {
        // An empty entry is a completed check with nothing
        // flagged — SAFE with no flags, not a failure and not
        // a verdict borrowed from fields we don't recognise.
        val result = AddressScreen.evaluate(entry("""{"some_future_field":"1"}"""))
        assertEquals(ScreenLevel.SAFE, result.level)
        assertTrue(result.flags.isEmpty())
    }
}

/**
 * G5 addendum: the one recording mapping both Send paths write
 * through — the semantics the Defense report reads back.
 */
class DefenseRecordingTest {

    @Test
    fun verdictRecordsLevelFlagsAndNoFailure() {
        val entry = DefenseRecording.entryFor(
            ScreenResult(ScreenLevel.CAUTION, listOf("mintable supply")),
            atMillis = 1_700_000_000_000L,
        )
        assertEquals(1_700_000_000_000L, entry.atMillis)
        assertEquals("CAUTION", entry.level)
        assertEquals("mintable supply", entry.flags)
        assertEquals("", entry.failure)
    }

    @Test
    fun failedScreenRecordsItsFailureKind() {
        val entry = DefenseRecording.entryFor(
            ScreenResult(
                ScreenLevel.UNAVAILABLE,
                listOf("address not indexed by screen"),
                FailureKind.PERMANENT,
            ),
            atMillis = 42L,
        )
        assertEquals("UNAVAILABLE", entry.level)
        assertEquals("PERMANENT", entry.failure)
    }

    @Test
    fun flagsJoinWithCommaSpace() {
        val entry = DefenseRecording.entryFor(
            ScreenResult(ScreenLevel.DANGER, listOf("sanctioned address", "phishing activity")),
            atMillis = 1L,
        )
        assertEquals("sanctioned address, phishing activity", entry.flags)
    }
}
