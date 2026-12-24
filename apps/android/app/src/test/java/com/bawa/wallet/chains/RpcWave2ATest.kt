package com.bawa.wallet.chains

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * DEEP-LEVEL Job 5, Wave 2A — RpcClient Mediums F-01 (verify
 * before execution for state-changing methods), F-02
 * (cancellation is not an endpoint failure), F-08 (the
 * all-cooled-down fallback never revives a poisoned endpoint),
 * and the RpcClient leg of F-03 (an out-of-range eth_chainId is
 * rejected, not wrapped into a match). All endpoints are the
 * in-memory [FakeRpc] double — no network.
 */
class RpcWave2ATest {
    private val urlA = "https://a.example/rpc"
    private val urlB = "https://b.example/rpc"

    private fun testChain(vararg urls: String) = Chain(
        chainId = 1, name = "Test Chain", nativeSymbol = "ETH",
        rpcUrls = urls.toList(), blockscoutBase = "", explorerBase = "",
    )

    @Test
    fun stateChangingCallIsVerifiedBeforeExecution() {
        val fake = FakeRpc()
        fake.handler = { rec ->
            when {
                // A is a wrong-network endpoint; B is the real one.
                rec.method == "eth_chainId" && rec.url == urlA -> JsonPrimitive("0x2")
                rec.method == "eth_chainId" -> JsonPrimitive("0x1")
                rec.method == "eth_sendRawTransaction" -> JsonPrimitive("0xabc123")
                else -> JsonPrimitive("0x0")
            }
        }
        val rpc = fake.client(testChain(urlA, urlB))
        val hash = runBlocking { rpc.sendRawTransaction("0xsigned") }
        assertEquals("0xabc123", hash)
        // A was asked its chain ID (verification ran) ...
        assertTrue(fake.requestsTo(urlA, "eth_chainId").isNotEmpty())
        // ... but the signed transaction was NEVER transmitted
        // to the unverified endpoint. Pre-fix, call() executed
        // the method first and verified afterwards, so A saw
        // the send before its chain ID was checked.
        assertTrue(fake.requestsTo(urlA, "eth_sendRawTransaction").isEmpty())
        assertEquals(1, fake.requestsTo(urlB, "eth_sendRawTransaction").size)
    }

    @Test
    fun cancellationIsRethrownNotFailedOver() {
        val fake = FakeRpc()
        fake.handler = { throw CancellationException("caller gone") }
        val rpc = fake.client(testChain(urlA, urlB))
        try {
            runBlocking { rpc.call("eth_blockNumber", buildJsonArray { }) }
            fail("cancellation must propagate out of call()")
        } catch (expected: CancellationException) {
            // Rethrown untouched: no failover, no RpcException.
        }
        // Pre-fix the blanket catch converted the cancellation
        // into "try the next endpoint", so BOTH endpoints were
        // hit and an RpcException came out instead.
        assertEquals(1, fake.requests.size)
    }

    @Test
    fun cooledDownFallbackNeverRetriesPoisonedEndpoint() {
        val fake = FakeRpc()
        var phase = 1
        fake.handler = { rec ->
            when (rec.url) {
                urlA -> when (rec.method) {
                    "eth_chainId" -> JsonPrimitive("0x2") // wrong network, always
                    else -> JsonPrimitive("0x10")
                }
                else -> { // urlB
                    if (phase == 1) throw RpcException("B is down")
                    when (rec.method) {
                        "eth_chainId" -> JsonPrimitive("0x1")
                        else -> JsonPrimitive("0x11")
                    }
                }
            }
        }
        val rpc = fake.client(testChain(urlA, urlB))
        // Phase 1: A poisons itself (wrong chain ID), B fails
        // transiently — both end up inside failure windows.
        try {
            runBlocking { rpc.blockNumber() }
            fail("phase 1 must fail on both endpoints")
        } catch (expected: RpcException) {
            // all endpoints failed, as designed
        }
        // Phase 2: the all-cooled-down fallback may retry the
        // transiently cooled B early, but A was rejected for
        // good and must not be touched again.
        fake.requests.clear()
        phase = 2
        val block = runBlocking { rpc.blockNumber() }
        assertEquals(0x11L, block)
        assertTrue(
            "poisoned endpoint must stay rejected",
            fake.requestsTo(urlA).isEmpty(),
        )
    }

    @Test
    fun allPoisonedEndpointsAreNotRetriedAtAll() {
        val fake = FakeRpc()
        fake.handler = { rec ->
            when (rec.method) {
                "eth_chainId" -> JsonPrimitive("0x2") // wrong network
                else -> JsonPrimitive("0x10")
            }
        }
        // Single-endpoint chain (the zkSync shape): once its
        // only endpoint is poisoned, later calls must fail
        // without touching the network at all.
        val rpc = fake.client(testChain(urlA))
        try {
            runBlocking { rpc.blockNumber() }
            fail("wrong-network endpoint must fail the call")
        } catch (expected: RpcException) {
            // rejected, as designed
        }
        fake.requests.clear()
        try {
            runBlocking { rpc.blockNumber() }
            fail("poisoned endpoint must stay rejected")
        } catch (expected: RpcException) {
            // rejected without a retry
        }
        assertTrue(fake.requests.isEmpty())
    }

    @Test
    fun oversizedChainIdIsRejectedNotWrapped() {
        val fake = FakeRpc()
        // 0x10000000000000001 wraps to 1 under the old
        // BigInteger.toLong() narrowing — it would have PASSED
        // verification for chain 1.
        fake.handler = { JsonPrimitive("0x10000000000000001") }
        val rpc = fake.client(testChain(urlA))
        try {
            runBlocking { rpc.chainId() }
            fail("an out-of-range chain ID must be rejected, not wrapped to 1")
        } catch (expected: RpcException) {
            // the endpoint failed verification and the call failed over/exhausted
        }
    }
}
