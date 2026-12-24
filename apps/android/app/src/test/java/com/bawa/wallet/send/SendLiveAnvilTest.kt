package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.RpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * LIVE end-to-end send against a local Anvil chain (chainId 31337) running
 * on the build machine at 127.0.0.1:8545. Exercises the whole B07 pipeline:
 * prepare (simulate + balance gate + fees + nonce) -> sign -> post-sign
 * verify -> broadcast -> confirmation, plus the blocked-send gate.
 * The signer is the BouncyCastle test signer with Anvil's public test key;
 * production uses the identical pipeline with WalletCoreSigner.
 */
class SendLiveAnvilTest {

    @org.junit.Before fun requireAnvil() =
        com.bawa.wallet.LiveAnvilGuard.requirePort(8545)

    private val anvil = Chain(
        chainId = 31337,
        name = "Anvil",
        nativeSymbol = "ETH",
        rpcUrls = listOf("http://127.0.0.1:8545"),
        blockscoutBase = "",
        explorerBase = "",
    )
    private val signer = BcSigner("0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80")
    private val recipient = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
    private val service = SendService { RpcClient(it) }

    @Test
    fun endToEndNativeSend() = runBlocking {
        val rpc = RpcClient(anvil)
        val recipientBefore = rpc.getBalance(recipient)
        val amount = BigInteger("500000000000000000") // 0.5 ETH

        val intent = service.prepare(anvil, signer.address, recipient, amount)
        val txHash = service.execute(anvil, intent, signer)
        val receipt = service.awaitConfirmation(anvil, txHash, timeoutMillis = 30_000, pollMillis = 500)

        assertTrue("receipt status should be success", receipt.statusOk)
        assertEquals(amount, rpc.getBalance(recipient) - recipientBefore)
        println("anvil e2e OK: tx=$txHash block=${receipt.blockNumber} confirmations=${receipt.confirmations}")
    }

    @Test
    fun gasOverrideBelowEstimateIsRaisedToTheEstimate() = runBlocking {
        // AUD-029: an override no longer skips estimateGas. A
        // plain transfer estimates at 21,000; a supplied 1,000
        // (the stale/under-estimated supplier case) must not be
        // what gets signed.
        val intent = service.prepare(
            anvil, signer.address, recipient, BigInteger("1000000000000000"),
            gasLimitOverride = BigInteger("1000"),
        )
        assertEquals(BigInteger("21000"), intent.gasLimit)
    }

    @Test
    fun gasOverrideAboveEstimateIsKeptAsFloor() = runBlocking {
        val intent = service.prepare(
            anvil, signer.address, recipient, BigInteger("1000000000000000"),
            gasLimitOverride = BigInteger("100000"),
        )
        assertEquals(BigInteger("100000"), intent.gasLimit)
    }

    @Test
    fun gasOverrideAboveTheCeilingIsBlocked() {
        assertThrows(SendBlockedException::class.java) {
            runBlocking {
                service.prepare(
                    anvil, signer.address, recipient, BigInteger("1000000000000000"),
                    gasLimitOverride = GasLimitPolicy.MAX_OVERRIDE + BigInteger.ONE,
                )
            }
        }
    }

    @Test
    fun overspendIsBlockedBeforeSigning() {
        val huge = BigInteger("20000000000000000000000") // 20,000 ETH > anvil's 10,000
        assertThrows(SendBlockedException::class.java) {
            runBlocking { service.prepare(anvil, signer.address, recipient, huge) }
        }
    }

    @Test
    fun invalidRecipientIsBlocked() {
        assertThrows(SendBlockedException::class.java) {
            runBlocking { service.prepare(anvil, signer.address, "0x123", BigInteger.ONE) }
        }
    }
}
