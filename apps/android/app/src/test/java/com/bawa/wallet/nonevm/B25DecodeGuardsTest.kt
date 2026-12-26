package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.SeedMaterial
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * B25 decode-before-sign guards for the Cardano, Sui and
 * Aptos signers: malformed amounts, gas caps, expiries and
 * inputs are refused before any key is derived, so these
 * tests run on the JVM with no native Wallet Core and no
 * valid phrase — the guard must fire first.
 */
class B25DecodeGuardsTest {

    private val seed = SeedMaterial("not a real phrase")

    private fun cardanoUtxo(
        amount: Long = 2_000_000,
        index: Long = 0,
        hash: String = "ab".repeat(32),
    ) = NonEvmSigner.CardanoUtxoInput(
        txHashHex = hash,
        outputIndex = index,
        amountLovelace = amount,
        address = "addr1sender",
    )

    @Test
    fun cardanoRefusesNonPositiveAmountAndTtl() {
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.planAndSignCardanoTransfer(
                seed, 0, "addr1sender", "addr1recipient",
                amountLovelace = 0, utxos = listOf(cardanoUtxo()), ttl = 100,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.planAndSignCardanoTransfer(
                seed, 0, "addr1sender", "addr1recipient",
                amountLovelace = 1_000_000, utxos = listOf(cardanoUtxo()), ttl = 0,
            )
        }
    }

    @Test
    fun cardanoRefusesAmountAboveInputsAndDuplicateUtxos() {
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.planAndSignCardanoTransfer(
                seed, 0, "addr1sender", "addr1recipient",
                amountLovelace = 3_000_000, utxos = listOf(cardanoUtxo()), ttl = 100,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.planAndSignCardanoTransfer(
                seed, 0, "addr1sender", "addr1recipient",
                amountLovelace = 1_000_000,
                utxos = listOf(cardanoUtxo(), cardanoUtxo()),
                ttl = 100,
            )
        }
    }

    @Test
    fun cardanoRefusesMalformedUtxo() {
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.planAndSignCardanoTransfer(
                seed, 0, "addr1sender", "addr1recipient",
                amountLovelace = 1_000_000,
                utxos = listOf(cardanoUtxo(amount = -1)),
                ttl = 100,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.planAndSignCardanoTransfer(
                seed, 0, "addr1sender", "addr1recipient",
                amountLovelace = 1_000_000,
                utxos = listOf(cardanoUtxo(hash = "zz")),
                ttl = 100,
            )
        }
    }

    @Test
    fun suiRefusesNonPositiveAmountGasAndDuplicateCoins() {
        val coin = SuiCoinRef(objectId = "0xabc", version = 1, digest = "digest")
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.signSuiTransfer(
                seed, 0, "0xsender", "0xrecipient",
                amountMist = 0, coins = listOf(coin),
                gasBudgetMist = 1_000, referenceGasPrice = 1,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.signSuiTransfer(
                seed, 0, "0xsender", "0xrecipient",
                amountMist = 1_000, coins = listOf(coin),
                gasBudgetMist = 0, referenceGasPrice = 1,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.signSuiTransfer(
                seed, 0, "0xsender", "0xrecipient",
                amountMist = 1_000, coins = listOf(coin, coin),
                gasBudgetMist = 1_000, referenceGasPrice = 1,
            )
        }
    }

    @Test
    fun aptosRefusesNonPositiveAmountGasExpiryAndOverflow() {
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.signAptosTransfer(
                seed, 0, "0xsender", "0xrecipient",
                amountOctas = 0, sequenceNumber = 0,
                maxGasAmount = 1_000, gasUnitPrice = 1,
                expirationTimestampSecs = 1_900_000_000,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.signAptosTransfer(
                seed, 0, "0xsender", "0xrecipient",
                amountOctas = 1_000, sequenceNumber = 0,
                maxGasAmount = 1_000, gasUnitPrice = 1,
                expirationTimestampSecs = 0,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NonEvmSigner.signAptosTransfer(
                seed, 0, "0xsender", "0xrecipient",
                amountOctas = 1_000, sequenceNumber = 0,
                maxGasAmount = Long.MAX_VALUE, gasUnitPrice = 2,
                expirationTimestampSecs = 1_900_000_000,
            )
        }
    }
}
