package com.bawa.wallet.engine

import com.bawa.wallet.engine.SeedMaterial

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device verification of the WalletCore engine against the same reference
 * vectors as XpubDerivationTest (bip-utils + ethers.js, 10/10 agreement).
 * Runs under `connectedDebugAndroidTest` when an emulator/device is attached
 * (first scheduled at B11, where the UI flow is exercised on an emulator).
 */
@RunWith(AndroidJUnit4::class)
class KeyEngineInstrumentedTest {

    private val mnemonic = ("abandon ".repeat(23) + "art").trim()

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
    fun derivedAddressesMatchReferenceVectors() {
        assertEquals(expected, KeyEngine.evmAddresses(SeedMaterial(mnemonic), 10))
    }

    @Test
    fun accountXpubMatchesReference() {
        assertEquals(
            "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu",
            KeyEngine.evmAccountXpub(SeedMaterial(mnemonic)),
        )
    }

    /**
     * BUGFIX B2 (CORE-025/103): the extra word changes the
     * wallet. Vectors computed independently (PBKDF2 seed +
     * BIP32 in Python; empty-passphrase address is the
     * well-known abandon×11+about account, TREZOR seed is the
     * official BIP39 vector).
     */
    @Test
    fun passphraseDerivesADifferentWallet() {
        val phrase = List(11) { "abandon" }.joinToString(" ") + " about"
        assertEquals(
            "0x9858effd232b4033e47d90003d41ec34ecaeda94",
            KeyEngine.evmAddress(SeedMaterial(phrase), 0).lowercase(),
        )
        assertEquals(
            "0x9c32f71d4db8fb9e1a58b0a80df79935e7256fa6",
            KeyEngine.evmAddress(SeedMaterial(phrase, "TREZOR"), 0).lowercase(),
        )
        assertEquals(
            "0x668071a6098590fb2cfec907afc2ca5da7db64ed",
            KeyEngine.evmAddress(SeedMaterial(phrase, "extra word"), 0).lowercase(),
        )
    }

    @Test
    fun createdMnemonicIsValid24Words() {
        val created = KeyEngine.createMnemonic()
        assertEquals(24, created.split(" ").size)
        assertTrue(KeyEngine.isValidMnemonic(created))
    }
}
