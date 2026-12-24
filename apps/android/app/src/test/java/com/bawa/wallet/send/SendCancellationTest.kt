package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.FakeRpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigInteger

/**
 * DEEP-FIX (DL-036): cancellation is not a failure anywhere
 * on the suspend send path. These legs used to swallow
 * CancellationException into fabricated results (a probe
 * verdict of NotTokenContract, an "unknown" L1 fee of null).
 */
class SendCancellationTest {

    private fun cancellingClient(chain: Chain) = FakeRpc().apply {
        handler = { throw CancellationException("cancelled by the test") }
    }.client(chain)

    @Test
    fun recipientProbePropagatesCancellation() {
        val rpc = cancellingClient(Chain.ETHEREUM)
        assertThrows(CancellationException::class.java) {
            runBlocking {
                RecipientProbe.probe(rpc, "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266")
            }
        }
    }

    @Test
    fun l1FeeEstimatePropagatesCancellation() {
        val rpc = cancellingClient(Chain.BASE)
        val intent = TxIntent(
            chainId = Chain.BASE.chainId,
            from = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            to = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
            value = BigInteger.ONE,
            nonce = BigInteger.ZERO,
            gasLimit = BigInteger.valueOf(21_000),
            maxPriorityFeePerGas = BigInteger.ONE,
            maxFeePerGas = BigInteger.TWO,
        )
        assertThrows(CancellationException::class.java) {
            runBlocking { L1Fee.estimate(rpc, Chain.BASE, intent) }
        }
    }
}
