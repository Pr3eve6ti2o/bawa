package com.bawa.wallet.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** TonConfig validation: mainnet is accepted alongside testnet (L-16), and validate() delegates to validateBasics() (C-3). */
class TonConfigTest {

    private fun config(
        network: String = "testnet",
        depositAddress: String = "UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn",
        contractVersion: String = "v4r2",
        walletId: Long = 0L,
        workchain: Int = 0,
    ) = TonConfig(
        contractVersion = contractVersion,
        walletId = walletId,
        workchain = workchain,
        network = network,
        tonPath = "m/44'/607'/0'",
        depositAddress = depositAddress,
    )

    @Test
    fun validateBasicsAcceptsTestnet() {
        assertTrue(config(network = "testnet").validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsAcceptsMainnet() {
        assertTrue(config(network = "mainnet").validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsRejectsOtherNetworks() {
        assertFalse(config(network = "devnet").validateBasics().isSuccess)
        assertFalse(config(network = "").validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsRejectsBlankContractVersion() {
        assertFalse(config(contractVersion = "").validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsRejectsFreeFormContractVersion() {
        assertFalse(config(contractVersion = "v4").validateBasics().isSuccess)
        assertFalse(config(contractVersion = "V4R2").validateBasics().isSuccess)
        // The old import-preview sentinel is not a version.
        assertFalse(config(contractVersion = "unknown-import").validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsAcceptsKnownContractVersions() {
        assertTrue(config(contractVersion = "v3r2").validateBasics().isSuccess)
        assertTrue(config(contractVersion = "v4r2").validateBasics().isSuccess)
        assertTrue(config(contractVersion = "v5r1").validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsRejectsWalletIdOutsideInt32() {
        assertFalse(config(walletId = Int.MAX_VALUE.toLong() + 1).validateBasics().isSuccess)
        assertFalse(config(walletId = Int.MIN_VALUE.toLong() - 1).validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsAcceptsMainnetWalletId() {
        assertTrue(config(walletId = 698983191L).validateBasics().isSuccess)
    }

    @Test
    fun validateBasicsRejectsBadWorkchain() {
        assertFalse(config(workchain = 1).validateBasics().isSuccess)
        assertFalse(config(workchain = -2).validateBasics().isSuccess)
    }

    @Test
    fun validateAcceptsMainnetWithRealAddress() {
        assertTrue(config(network = "mainnet").validate().isSuccess)
    }

    @Test
    fun validateRejectsBadDepositAddressWhileBasicsPass() {
        val bad = config(network = "mainnet", depositAddress = "not-an-address")
        assertTrue(bad.validateBasics().isSuccess)
        assertFalse(bad.validate().isSuccess)
    }

    @Test
    fun validateDelegatesBasicsFailures() {
        // A basics failure (blank contract version) fails validate
        // with the same reason instead of reaching the address check.
        val bad = config(contractVersion = "")
        assertFalse(bad.validateBasics().isSuccess)
        assertFalse(bad.validate().isSuccess)
    }
}
