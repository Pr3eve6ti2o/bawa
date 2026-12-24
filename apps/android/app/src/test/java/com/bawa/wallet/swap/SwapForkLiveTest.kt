package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.send.BcSigner
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/**
 * LIVE end-to-end swap on an Anvil FORK of Base mainnet (127.0.0.1:8546):
 * a real LI.FI quote is validated, simulated, signed, verified, broadcast
 * and confirmed against forked mainnet state — the LI.FI Diamond, the real
 * USDC contract and real liquidity — with a test account funded via
 * anvil_setBalance. No real funds are involved.
 *
 * Fork caveat (observed, recorded in B09/B11): a LI.FI route is computed
 * against live state; on fork state it can revert (cold-slot gas costs,
 * pool drift). Real wallets respond by re-quoting, so this test retries
 * with a fresh quote up to 3 times — every attempt still goes through the
 * full production pipeline and safety gates. The "fly" exchange tool is
 * denied here: its routes pull via transferFrom with off-chain state and
 * revert even in simulation against fork state (plain DEX routes such as
 * sushiswap/nordstern execute correctly). Production routing is unchanged.
 * The gas limit is doubled for fork execution only: every storage slot is
 * cold on a fresh fork, so routes consume more gas than LI.FI's live-state
 * estimate; the simulation gate uses eth_call and cannot see that.
 */
class SwapForkLiveTest {

    @org.junit.Before fun requireFork() =
        com.bawa.wallet.LiveAnvilGuard.requirePort(8546)

    private val forkBase = Chain(
        chainId = 8453,
        name = "Base (anvil fork)",
        nativeSymbol = "ETH",
        rpcUrls = listOf("http://127.0.0.1:8546"),
        blockscoutBase = "",
        explorerBase = "",
    )
    private val signer = BcSigner("0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80")
    private val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"

    @Test
    fun endToEndSwapOnBaseFork() = runBlocking {
        val rpc = RpcClient(forkBase)
        // Fund the test account on the fork (10 ETH).
        rpc.call("anvil_setBalance", buildJsonArray {
            add(JsonPrimitive(signer.address))
            add(JsonPrimitive("0x8ac7230489e80000"))
        })

        val forkRpc: (Chain) -> RpcClient = { RpcClient(forkBase) }
        val swap = SwapService(
            sendService = com.bawa.wallet.send.SendService(forkRpc),
            rpcFor = forkRpc,
        )
        val amount = BigInteger("10000000000000000") // 0.01 ETH
        var lastError: String? = null

        repeat(3) { attempt ->
            val usdcBefore = Erc20.decodeUint256(rpc.ethCall(baseUsdc, Erc20.balanceOfData(signer.address)))
            try {
                val quote = LifiClient.getQuote(
                    fromChainId = 8453,
                    toChainId = 8453,
                    fromToken = "0x0000000000000000000000000000000000000000",
                    toToken = baseUsdc,
                    fromAmount = amount,
                    fromAddress = signer.address,
                    slippage = 0.01,
                    denyExchanges = "fly",
                )
                swap.validateQuote(quote, "0x0000000000000000000000000000000000000000", amount, baseUsdc, 8453)
                val intent = com.bawa.wallet.send.SendService(forkRpc).prepare(
                    chain = forkBase,
                    from = signer.address,
                    to = quote.txTo,
                    value = quote.txValue,
                    data = com.bawa.wallet.chains.Hex.hexToBytes(quote.txData),
                    gasLimitOverride = quote.txGasLimit?.multiply(BigInteger.TWO),
                )
                val txHash = swap.executeIntent(forkBase, intent, signer)
                val receipt = swap.awaitConfirmation(forkBase, txHash)
                if (!receipt.statusOk) {
                    lastError = "attempt ${attempt + 1}: tx $txHash reverted on fork state"
                    return@repeat
                }
                val usdcAfter = Erc20.decodeUint256(rpc.ethCall(baseUsdc, Erc20.balanceOfData(signer.address)))
                assertTrue(
                    "USDC balance should increase (before=$usdcBefore after=$usdcAfter)",
                    usdcAfter > usdcBefore,
                )
                assertTrue("received at least toAmountMin", usdcAfter - usdcBefore >= quote.toAmountMin)
                println("fork swap OK on attempt ${attempt + 1}: tx=$txHash usdc $usdcBefore -> $usdcAfter (min ${quote.toAmountMin})")
                return@runBlocking
            } catch (e: Exception) {
                lastError = "attempt ${attempt + 1}: ${e.message?.take(160)}"
            }
        }
        fail("fork swap did not complete after 3 fresh quotes. Last: $lastError")
    }
}
