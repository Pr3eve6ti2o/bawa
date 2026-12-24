package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G31 / U18: the watch-only account rules — input
 * classification, duplicate refusal (derived AND watch),
 * and name handling. Pure: no Android, no vault.
 */
class WatchAccountRulesTest {

    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val own = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test
    fun `a valid EVM address classifies as an address`() {
        assertEquals(
            WatchAccountRules.Target.Address(vitalik),
            WatchAccountRules.classifyInput(vitalik),
        )
        // An all-lowercase address is accepted as typed (the
        // stored form is checksummed later, at selection).
        val lower = WatchAccountRules.classifyInput(vitalik.lowercase())
        assertTrue(lower is WatchAccountRules.Target.Address)
        assertEquals(
            vitalik.lowercase(),
            (lower as WatchAccountRules.Target.Address).address,
        )
    }

    @Test
    fun `an ENS name classifies as a name to resolve`() {
        assertEquals(
            WatchAccountRules.Target.EnsName("vitalik.eth"),
            WatchAccountRules.classifyInput("  Vitalik.ETH "),
        )
    }

    @Test
    fun `garbage classifies invalid with a reason`() {
        assertTrue(WatchAccountRules.classifyInput("") is WatchAccountRules.Target.Invalid)
        assertTrue(WatchAccountRules.classifyInput("not an address") is WatchAccountRules.Target.Invalid)
        assertTrue(WatchAccountRules.classifyInput("0x1234") is WatchAccountRules.Target.Invalid)
    }

    @Test
    fun `a new watch account validates with the ENS name as its label`() {
        val result = WatchAccountRules.validateNew(
            address = vitalik, nameInput = "", ensName = "vitalik.eth",
            derivedAddresses = listOf(own), existingWatch = emptyList(),
        )
        assertTrue(result is WatchAccountRules.AddResult.Ok)
        val data = (result as WatchAccountRules.AddResult.Ok).data
        assertEquals("vitalik.eth", data.name)
        assertEquals("vitalik.eth", data.ensName)
        assertEquals(vitalik, data.address)
    }

    @Test
    fun `watching one of your own addresses is refused`() {
        val result = WatchAccountRules.validateNew(
            address = own.lowercase(), nameInput = "", ensName = null,
            derivedAddresses = listOf(own), existingWatch = emptyList(),
        )
        assertTrue(result is WatchAccountRules.AddResult.Error)
        assertTrue(
            (result as WatchAccountRules.AddResult.Error).message
                .contains("one of your own accounts"),
        )
    }

    @Test
    fun `watching the same address twice is refused`() {
        val existing = WatchAccountData(address = vitalik, name = "V")
        val result = WatchAccountRules.validateNew(
            address = vitalik, nameInput = "", ensName = null,
            derivedAddresses = listOf(own), existingWatch = listOf(existing),
        )
        assertTrue(result is WatchAccountRules.AddResult.Error)
        assertTrue(
            (result as WatchAccountRules.AddResult.Error).message
                .contains("already in your watch list"),
        )
    }

    @Test
    fun `an invalid resolved address is refused`() {
        val result = WatchAccountRules.validateNew(
            address = "0xZZZ", nameInput = "", ensName = null,
            derivedAddresses = emptyList(), existingWatch = emptyList(),
        )
        assertTrue(result is WatchAccountRules.AddResult.Error)
    }

    @Test
    fun `the default name is a neutral watch label`() {
        assertEquals("Watch 0xd8dA6BF2…7aA96045", WatchAccountRules.defaultName(vitalik))
    }

    @Test
    fun `the short address is first ten and last eight`() {
        assertEquals("0xd8dA6BF2…7aA96045", WatchAccountRules.shortAddress(vitalik))
        assertEquals("0xF278cF59…f25C1cdb", WatchAccountRules.shortAddress(own))
    }

    @Test
    fun `the hero chip label shows an unnamed watch account's address once`() {
        // The stored fallback name already embeds the short
        // address; the chip label must be that address alone,
        // never the fallback plus the address a second time
        // (UI2-1 — the rp2fix capture's doubled chip).
        assertEquals(
            "0xd8dA6BF2…7aA96045",
            WatchAccountRules.heroChipLabel(
                WatchAccountRules.defaultName(vitalik), vitalik,
            ),
        )
    }

    @Test
    fun `the hero chip label shows a named watch account's name alone`() {
        assertEquals(
            "Cold storage",
            WatchAccountRules.heroChipLabel("Cold storage", vitalik),
        )
        // An ENS-added account's stored name is its ENS name.
        assertEquals(
            "vitalik.eth",
            WatchAccountRules.heroChipLabel("vitalik.eth", vitalik),
        )
    }

    @Test
    fun `the hero chip label falls back to the address for a blank name`() {
        assertEquals("0xd8dA6BF2…7aA96045", WatchAccountRules.heroChipLabel("", vitalik))
        assertEquals("0xd8dA6BF2…7aA96045", WatchAccountRules.heroChipLabel("   ", vitalik))
    }

    @Test
    fun `names are trimmed, defaulted, and capped`() {
        assertEquals("Cold storage", WatchAccountRules.cleanName("  Cold storage  ", "fallback"))
        assertEquals("fallback", WatchAccountRules.cleanName("   ", "fallback"))
        val capped = WatchAccountRules.cleanName("x".repeat(60), "fallback")
        assertEquals(WatchAccountRules.MAX_NAME_LENGTH, capped.length)
    }
}
