package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * LIVE UI2-3 (AUD-062 + AUD-063) money-path drives. Runs in
 * the verification stage with the two local nodes up:
 *  - Anvil at 127.0.0.1:8545 (chainId 31337): the gas-buffer
 *    drives — a contract call's signed limit is the buffered
 *    estimate, a plain transfer's stays exactly 21,000.
 *  - The Base-mainnet fork at 127.0.0.1:8546 (chainId 8453):
 *    the OP-stack fixture — the real GasPriceOracle predeploy
 *    prices the L1 fee, prepare's intent carries the priced
 *    (non-null) fee, and maxSendableNative subtracts it.
 * The unreachable-oracle and MAX-policy semantics are pinned
 * without a network in L1FeeTest / SendMathTest.
 */
class SendMoneyPathLiveTest {

    private val anvil = Chain(
        chainId = 31337, name = "Anvil", nativeSymbol = "ETH",
        rpcUrls = listOf("http://127.0.0.1:8545"),
        blockscoutBase = "", explorerBase = "",
    )
    private val forkBase = Chain(
        chainId = 8453, name = "Base (anvil fork)", nativeSymbol = "ETH",
        rpcUrls = listOf("http://127.0.0.1:8546"),
        blockscoutBase = "", explorerBase = "",
    )
    private val signer = BcSigner("0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80")
    private val recipient = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
    private val service = SendService { RpcClient(it) }
    private val amount = BigInteger("1000000000000000")

    @Test
    fun anvilPlainTransferLimitStaysExact() = runBlocking {
        com.bawa.wallet.LiveAnvilGuard.requirePort(8545)
        // AUD-062: empty calldata — the estimate is the limit,
        // byte for byte. 21,000 is Anvil's plain-transfer price.
        val intent = service.prepare(anvil, signer.address, recipient, amount)
        assertEquals(BigInteger("21000"), intent.gasLimit)
    }

    @Test
    fun anvilContractCallLimitIsTheBufferedEstimate() = runBlocking {
        com.bawa.wallet.LiveAnvilGuard.requirePort(8545)
        // AUD-062: an ERC-20-shaped call (transfer calldata to
        // the recipient — estimateGas prices it without any
        // token needing to exist) signs the BUFFERED estimate:
        // exactly GasLimitPolicy.bufferedEstimate of the raw
        // estimate read back-to-back on the same state.
        val data = Erc20.transferData(recipient, BigInteger("1000"))
        val rpc = RpcClient(anvil)
        val rawEstimate = rpc.estimateGas(
            signer.address, recipient, amount, Hex.bytesToHex(data),
        )
        val intent = service.prepare(anvil, signer.address, recipient, amount, data)
        assertTrue("raw estimate should exceed a plain transfer", rawEstimate > BigInteger("21000"))
        assertEquals(GasLimitPolicy.bufferedEstimate(rawEstimate), intent.gasLimit)
        assertTrue("the buffer must add headroom", intent.gasLimit > rawEstimate)
    }

    @Test
    fun forkL1FeeIsPricedAndCarriedOnTheIntent() = runBlocking {
        com.bawa.wallet.LiveAnvilGuard.requirePort(8546)
        val rpc = RpcClient(forkBase)
        rpc.call("anvil_setBalance", buildJsonArray {
            add(JsonPrimitive(signer.address))
            add(JsonPrimitive("0x8ac7230489e80000")) // 10 ETH
        })
        // prepare on the OP-stack fixture: the oracle answers,
        // so the intent's L1 fee is a priced, positive value —
        // the review takes the "incl. L1 data fee" path, never
        // the unknown-fee line.
        val intent = service.prepare(forkBase, signer.address, recipient, amount)
        assertNotNull("L1 fee should be priced on the fork", intent.l1Fee)
        assertTrue("L1 fee should be positive", intent.l1Fee!!.signum() > 0)
    }

    @Test
    fun forkMaxSubtractsThePricedL1Fee() = runBlocking {
        com.bawa.wallet.LiveAnvilGuard.requirePort(8546)
        val rpc = RpcClient(forkBase)
        rpc.call("anvil_setBalance", buildJsonArray {
            add(JsonPrimitive(signer.address))
            add(JsonPrimitive("0x8ac7230489e80000")) // 10 ETH
        })
        val balance = rpc.getBalance(signer.address)
        val quote = FeeOracle.quote(rpc, FeeTier.NORMAL)
        val gasOnly = SendService.maxSendable(
            balance, BigInteger.valueOf(21_000), quote.maxFeePerGas,
        )
        // The same canonical plain-transfer template
        // maxSendableNative prices (recipient = sender).
        val template = TxIntent(
            chainId = forkBase.chainId, from = signer.address, to = signer.address,
            value = BigInteger.ZERO, nonce = BigInteger.ZERO,
            gasLimit = BigInteger.valueOf(21_000),
            maxPriorityFeePerGas = quote.maxPriorityFeePerGas,
            maxFeePerGas = quote.maxFeePerGas,
        )
        val l1Fee = L1Fee.estimate(rpc, forkBase, template)
        assertNotNull(l1Fee)
        assertTrue(l1Fee!!.signum() > 0)
        val max = service.maxSendableNative(forkBase, signer.address, FeeTier.NORMAL)
        // Exact equality is sound here: nothing broadcasts in
        // this test, so the idle fork mines no block between
        // the reads — the service's own quote, balance and
        // oracle price are the values read above, and the
        // maximum must be the gas-only figure minus exactly
        // the priced L1 fee.
        assertEquals(SendService.maxSendableAfterL1(gasOnly, l1Fee), max)
        assertTrue("MAX must be below the gas-only figure", max < gasOnly)
    }
}
