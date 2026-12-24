package com.bawa.wallet.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Differential vectors generated on the build machine (1 Dec 2026) from the standard
 * test mnemonic ("abandon" x23 + "art", empty passphrase), path m/44'/60'/0'/0/i.
 * Three independent implementations agree on these values:
 *  - bip_utils (Python) — generated the fixture
 *  - ethers.js v6 (HDNodeWallet) — MATCH 10/10
 *  - Trust Wallet Core getAddressForCoin — MATCH at index 0
 * This test pins the watch-only CKDpub implementation to the same values.
 */
class XpubDerivationTest {

    private val xpub =
        "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu"

    private val expected = listOf(
        "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
        "0xf785bD075874b8423D3583728a981399f31e95aA",
        "0x60Af1c6A5D03F9f1B1b74931499bC99E72fF8DA9",
        "0xDF7F9c4b9B9b9580B265DCD892173e9bD90e067F",
        "0xC1080BB846F3B862d04e72EAd4B92A4D47233D98",
        "0xEf253B9Bb0eeBd09e16E77AB3482153570332472",
        "0x18e90265AC4994FC6305Bfe6C935b511705c818A",
        "0x8B19EDa4De09B98ffc1d1692Bbf810053E91d5AE",
        "0xe1a74C3903A574466aE3E7e428c92178504e1317",
        "0x72f17042AB498FB9F5a9F9695F58A449fC6b1f1e",
    )

    @Test
    fun watchOnlyDerivationMatchesReferenceVectors() {
        val derived = XpubDerivation.evmAddresses(xpub, 10)
        assertEquals(expected, derived)
    }

    @Test
    fun singleIndexMatches() {
        assertEquals(expected[5], XpubDerivation.evmAddress(xpub, 5))
    }

    // DEEP-FIX (DL-130): unknown extended-key version bytes
    // are refused; a known SLIP-132 version (zpub) over the
    // same payload derives identically (same layout).
    @Test
    fun unknownVersionBytesAreRefused() {
        val raw = com.bawa.wallet.nonevm.Base58.decode(xpub)
        val payload = raw.copyOfRange(0, 78)
        fun withVersion(v: ByteArray): String {
            val p = v + payload.copyOfRange(4, 78)
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val check = digest.digest(digest.digest(p)).copyOfRange(0, 4)
            return com.bawa.wallet.nonevm.Base58.encode(p + check)
        }
        // zpub version over the same payload: accepted, same address.
        val zpub = withVersion(byteArrayOf(0x04, 0xB2.toByte(), 0x47, 0x46))
        assertEquals(expected[0], XpubDerivation.evmAddress(zpub, 0))
        // An unrecognised version: refused.
        val bogus = withVersion(byteArrayOf(0x7F, 0x7F, 0x7F, 0x7F))
        try {
            XpubDerivation.evmAddress(bogus, 0)
            org.junit.Assert.fail("unknown version bytes must be refused")
        } catch (expectedEx: IllegalArgumentException) {
            assertTrue(expectedEx.message!!.contains("version"))
        }
    }
}
