package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.DexChainIds
import com.bawa.wallet.market.ExchangeChartPolicy
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.nonevm.CosmosChains
import com.bawa.wallet.nonevm.CosmosStakeAction
import com.bawa.wallet.nonevm.CosmosStakeException
import com.bawa.wallet.nonevm.CosmosStakeRequest
import com.bawa.wallet.nonevm.CosmosStaking
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.swap.KyberClient
import com.bawa.wallet.swap.SpenderPolicy
import com.bawa.wallet.ui.AllocationPolicy
import com.bawa.wallet.ui.ChainAllocationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Continuation batch 4 hygiene (SA-06/08): dead-chain
 * residue is gone from every live lookup table while the
 * LEGACY definitions still render stored history, and the
 * hardened force-unwrap sites refuse/absent honestly
 * instead of crashing.
 */
class ContinuationBatch4HygieneTest {

    private val legacyIds = listOf(80094L, 250L)

    @Test
    fun deadChainsAbsentFromLiveTablesButLegacyResolves() {
        for (id in legacyIds) {
            assertFalse(Chain.BUILT_INS.any { it.chainId == id })
            assertFalse(Chain.ALL.any { it.chainId == id })
            assertTrue(Chain.LEGACY.any { it.chainId == id })
            // Stored history still renders a name.
            assertTrue(Chain.byIdOrNull(id) != null)
            // No live price/swap/market inheritance.
            assertNull(PriceService.wrappedNative(id))
            assertNull(DexChainIds.BY_CHAIN[id])
            assertNull(MarketService.dexChain(id))
            assertNull(MarketService.gtNetwork(id))
            assertNull(ExchangeChartPolicy.forEvm(id, null))
            assertFalse(KyberClient.supportsChain(id))
            assertFalse(id in SpenderPolicy.KYBER_EVIDENCED_CHAINS)
        }
        // Wrapped-native contract identities are gone too.
        assertNull(
            ExchangeChartPolicy.forEvm(
                80094L, "0x6969696969696969696969696969696969696969",
            ),
        )
        // Kyber client/policy stay in lockstep after removal.
        assertEquals(
            KyberClient.CHAIN_SLUGS.keys,
            SpenderPolicy.KYBER_EVIDENCED_CHAINS,
        )
    }

    @Test
    fun customReusingLegacyIdInstallsAsPlainGeneric() {
        val custom = Chain(
            chainId = 80094L,
            name = "My Berachain",
            nativeSymbol = "BERA",
            rpcUrls = listOf("https://example.invalid/rpc"),
            blockscoutBase = "",
            explorerBase = "https://example.invalid",
        )
        try {
            Chain.installCustoms(listOf(custom))
            // Migration-safe: the stored custom still works
            // as a generic network (no crash, no stale table
            // inheritance — asserted above), shadowing LEGACY.
            assertEquals("My Berachain", Chain.byIdOrNull(80094L)?.name)
            assertNull(PriceService.wrappedNative(80094L))
            assertFalse(KyberClient.supportsChain(80094L))
        } finally {
            Chain.installCustoms(emptyList())
        }
        assertEquals("Berachain", Chain.byIdOrNull(80094L)?.name)
    }

    @Test
    fun allocationPoliciesHandleUnpricedAndZero() {
        val result = AllocationPolicy.compute(
            listOf(
                AllocationPolicy.Holding("a", "A", BigDecimal("30")),
                AllocationPolicy.Holding("b", "B", null),
                AllocationPolicy.Holding("c", "C", BigDecimal.ZERO),
                AllocationPolicy.Holding("d", "D", BigDecimal("10")),
            ),
        )
        assertEquals(1, result.unpricedCount)
        assertEquals(0, BigDecimal("40").compareTo(result.pricedTotalUsd))
        assertEquals(listOf("A", "D"), result.slices.map { it.label })

        val empty = AllocationPolicy.compute(
            listOf(AllocationPolicy.Holding("b", "B", null)),
        )
        assertTrue(empty.slices.isEmpty())

        val chains = ChainAllocationPolicy.compute(
            listOf(
                ChainAllocationPolicy.Holding(1L, "Ethereum", BigDecimal("5")),
                ChainAllocationPolicy.Holding(1L, "Ethereum", BigDecimal("5")),
                ChainAllocationPolicy.Holding(8453L, "Base", null),
                ChainAllocationPolicy.Holding(137L, "Polygon", BigDecimal.ZERO),
            ),
            hideBalances = false,
        )
        assertEquals(1, chains.segments.size)
        assertEquals(0, BigDecimal("10").compareTo(chains.totalUsd))
        assertEquals(1L, chains.dominantChainId)
    }

    @Test
    fun cosmosMessageAnysRefusesPlainlyWhenUnvalidated() {
        val delegator = "cosmos1w508d6qejxtdg4y5r3zarvary0c5xw7k6ah60c"
        val cases = listOf(
            CosmosStakeRequest(CosmosStakeAction.DELEGATE),
            CosmosStakeRequest(
                CosmosStakeAction.DELEGATE,
                validatorAddress = "cosmosvaloper1zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3yfrh7u",
                amountBaseUnits = BigInteger.ZERO,
            ),
            CosmosStakeRequest(
                CosmosStakeAction.REDELEGATE,
                validatorAddress = "cosmosvaloper1zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3yfrh7u",
                amountBaseUnits = BigInteger.ONE,
            ),
        )
        for (request in cases) {
            val thrown = runCatching {
                CosmosStaking.messageAnys(CosmosChains.COSMOS_HUB, delegator, request)
            }.exceptionOrNull()
            assertTrue(
                "expected plain CosmosStakeException, was $thrown",
                thrown is CosmosStakeException,
            )
        }
    }
}
