package com.bawa.wallet.chains

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LIVE network test — requires internet; run manually / on the build VM:
 *   gradle testDebugUnitTest --tests "*RpcLiveTest"
 * Verifies the B04 exit check: eth_chainId + eth_blockNumber succeed on all
 * six chains through the production RpcClient (including its failover and
 * wrong-network guard).
 */
class RpcLiveTest {

    @Test
    fun allChainsAnswerChainIdAndBlockNumber() = runBlocking {
        for (chain in Chain.ALL) {
            val client = RpcClient(chain)
            val id = client.chainId()
            assertEquals("chainId mismatch for ${chain.name}", chain.chainId, id)
            val block = client.blockNumber()
            assertTrue("block number for ${chain.name} should be > 0, was $block", block > 0)
            println("OK ${chain.name}: chainId=$id block=$block")
        }
    }

    @Test
    fun knownBalanceReads() = runBlocking {
        // Vitalik's public address on Ethereum mainnet — balance must be > 0.
        val client = RpcClient(Chain.ETHEREUM)
        val balance = client.getBalance("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
        assertTrue(balance.signum() > 0)
        println("vitalik.eth balance wei: $balance")
    }
}
