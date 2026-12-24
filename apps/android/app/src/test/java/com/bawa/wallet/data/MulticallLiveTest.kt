package com.bawa.wallet.data

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Multicall3
import com.bawa.wallet.chains.RpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * LIVE test of the B05 batching path: one aggregate3 call must return the
 * same native balance as a direct eth_getBalance, and the same USDC balance
 * as a direct eth_call — on Ethereum mainnet for a well-known address.
 */
class MulticallLiveTest {

    private val account = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045" // vitalik.eth
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

    @Test
    fun multicallMatchesDirectCalls() = runBlocking {
        val rpc = RpcClient(Chain.ETHEREUM)
        val calls = listOf(
            Multicall3.getEthBalanceCall(account),
            Multicall3.balanceOfCall(usdc, account),
        )
        val results = Multicall3.decodeAggregate3Result(
            rpc.ethCall(Multicall3.ADDRESS, Multicall3.encodeAggregate3(calls)),
        )
        assertEquals(2, results.size)

        val directNative = rpc.getBalance(account)
        assertEquals(directNative, Multicall3.decodeUint256(results[0]))

        val directUsdcHex = rpc.ethCall(usdc, "0x70a08231" + account.removePrefix("0x").lowercase().padStart(64, '0'))
        val directUsdc = Multicall3.decodeUint256(Multicall3.Result(true, com.bawa.wallet.chains.Hex.hexToBytes(directUsdcHex)))
        assertNotNull(directUsdc)
        assertEquals(directUsdc, Multicall3.decodeUint256(results[1]))
        println("multicall OK (Ethereum): native=$directNative usdcRaw=$directUsdc")
    }

    @Test
    fun multicallMatchesDirectCallsOnBase() = runBlocking {
        // Second chain: Base — native balance via aggregate3 vs direct call.
        val rpc = RpcClient(Chain.BASE)
        val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val calls = listOf(
            Multicall3.getEthBalanceCall(account),
            Multicall3.balanceOfCall(baseUsdc, account),
        )
        val results = Multicall3.decodeAggregate3Result(
            rpc.ethCall(Multicall3.ADDRESS, Multicall3.encodeAggregate3(calls)),
        )
        assertEquals(rpc.getBalance(account), Multicall3.decodeUint256(results[0]))
        val directHex = rpc.ethCall(baseUsdc, "0x70a08231" + account.removePrefix("0x").lowercase().padStart(64, '0'))
        val direct = Multicall3.decodeUint256(Multicall3.Result(true, com.bawa.wallet.chains.Hex.hexToBytes(directHex)))
        assertEquals(direct, Multicall3.decodeUint256(results[1]))
        println("multicall OK (Base): native=${results[0].let { Multicall3.decodeUint256(it) }} usdcRaw=$direct")
    }
}
