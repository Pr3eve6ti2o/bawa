package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.RpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * AUD-063 (UI2-3): the L1 estimate distinguishes "priced" from
 * "could not price". A non-OP chain answers a known zero
 * without any network call; an OP-stack chain whose oracle is
 * unreachable answers null — never the pre-fix fabricated
 * zero. The priced path is covered live against the Base fork
 * in SendMoneyPathLiveTest.
 */
class L1FeeTest {

    private val account = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"

    private fun intent(chainId: Long) = TxIntent(
        chainId = chainId, from = account, to = account, value = BigInteger.ZERO,
        nonce = BigInteger.ZERO, gasLimit = BigInteger.valueOf(21_000),
        maxPriorityFeePerGas = BigInteger.ONE, maxFeePerGas = BigInteger.ONE,
    )

    @Test
    fun nonOpChainIsAKnownZeroWithoutAnyCall() = runBlocking {
        // Dead endpoints on purpose: if estimate() touched the
        // network for a non-OP chain, the read would fail and
        // the result would be null instead of a known zero.
        val chain = Chain(
            chainId = 1, name = "Deadnet", nativeSymbol = "ETH",
            rpcUrls = listOf("http://127.0.0.1:9/"),
            blockscoutBase = "", explorerBase = "",
        )
        assertEquals(
            BigInteger.ZERO,
            L1Fee.estimate(RpcClient(chain), chain, intent(1)),
        )
    }

    @Test
    fun opChainWithUnreachableOracleIsNullNotZero() = runBlocking {
        val chain = Chain(
            chainId = 8453, name = "Base (dead endpoint)", nativeSymbol = "ETH",
            rpcUrls = listOf("http://127.0.0.1:9/"),
            blockscoutBase = "", explorerBase = "",
        )
        assertNull(L1Fee.estimate(RpcClient(chain), chain, intent(8453)))
    }

    @Test
    fun optimismWithUnreachableOracleIsNullNotZero() = runBlocking {
        val chain = Chain(
            chainId = 10, name = "Optimism (dead endpoint)", nativeSymbol = "ETH",
            rpcUrls = listOf("http://127.0.0.1:9/"),
            blockscoutBase = "", explorerBase = "",
        )
        assertNull(L1Fee.estimate(RpcClient(chain), chain, intent(10)))
    }

    @Test
    fun opSetCoversTheA2OpChainsAndNothingElse() {
        // UPSTREAM-DATA Batch 2 (A2): the OP-stack chains
        // among the nineteen new built-ins — the oracle
        // predeploy answered getL1Fee live on each (Celo
        // answers 0, for empty and 110-byte payloads).
        // Pure check: no network touched.
        fun chain(id: Long) = Chain(
            chainId = id, name = "x", nativeSymbol = "ETH",
            rpcUrls = listOf("http://127.0.0.1:9/"),
            blockscoutBase = "", explorerBase = "",
        )
        // RECHECK F2: Mantle (5000) joined — its oracle
        // answered getL1Fee non-zero live (10 Dec 2026).
        for (id in listOf(8453L, 10L, 42220L, 480L, 130L, 57073L, 204L, 5000L)) {
            assertTrue("OP set must include $id", L1Fee.appliesTo(chain(id)))
        }
        for (id in listOf(1L, 42161L, 137L, 56L, 43114L, 59144L, 324L, 534352L, 100L,
            1329L, 146L, 80094L, 143L, 2741L, 196L, 9745L, 169L, 250L, 5042L, 4663L, 988L, 4217L, 999L)) {
            assertTrue("OP set must exclude $id", !L1Fee.appliesTo(chain(id)))
        }
    }
}
