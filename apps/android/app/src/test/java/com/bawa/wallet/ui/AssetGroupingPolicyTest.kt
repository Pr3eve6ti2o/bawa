package com.bawa.wallet.ui

import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenRegistry
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR-3 (pipeline plan 2.7 ADAPT): the token page's asset
 * grouping. The rules under test: grouping identity is the
 * pinned registry's own (symbol, name) record — both fields,
 * exact — so registry-matched variants of one asset group,
 * a symbol-only match never does, bridged variants with
 * their own registry names stay out of the canonical group,
 * and a token the registry does not hold groups with
 * nothing even when it copies the real asset's symbol and
 * name. Aggregation is exact per-chain arithmetic: each
 * balance normalised by its own decimals, each position
 * priced on its own chain, an unpriced held position marks
 * the total incomplete instead of silently joining it.
 */
class AssetGroupingPolicyTest {

    private fun registryEntry(chainId: Long, contractPart: String): TokenInfo =
        TokenRegistry.BUNDLED.first {
            it.chainId == chainId && it.contract.contains(contractPart, ignoreCase = true)
        }

    @Test
    fun usdcGroupSpansEveryCanonicalRegistryChain() {
        val group = AssetGroupingPolicy.groupFor(
            registryEntry(1L, "A0b86991"), TokenRegistry.BUNDLED,
        )
        // Batch 2: bridged USDC.e joins tagged. Batch 6:
        // 29 verified members over 22 EVM chains (World,
        // Sonic, Gnosis bridged, Linea canonical included).
        assertEquals(29, group.size)
        assertEquals(22, group.map { it.chainId }.distinct().size)
        assertTrue(group.map { it.chainId }.containsAll(
            listOf(1L, 8453L, 42161L, 10L, 137L, 56L, 43114L, 59144L,
                324L, 534352L, 5000L, 100L, 480L, 146L, 130L, 143L,
                196L, 999L, 1329L, 9745L, 42220L, 57073L),
        ))
        assertTrue(AssetGroupingPolicy.isGrouped(group))
        // Decimals are not identity: BSC's USDC is in the
        // group at its own 18 decimals.
        assertEquals(18, group.first { it.chainId == 56L }.decimals)
    }

    @Test
    fun wethGroupSpansItsEightChains() {
        val group = AssetGroupingPolicy.groupFor(
            registryEntry(8453L, "4200000000000000000000000000000000000006"),
            TokenRegistry.BUNDLED,
        )
        assertEquals(
            listOf(1L, 8453L, 42161L, 10L, 137L, 59144L, 324L, 534352L),
            group.map { it.chainId },
        )
    }

    @Test
    fun usdtGroupIncludesBridgedVariantsTagged() {
        // Batch 2: bridged variants join the one USDT family
        // row, tagged Bridged — never presented as canonical.
        val group = AssetGroupingPolicy.groupFor(
            registryEntry(1L, "dAC17F95"), TokenRegistry.BUNDLED,
        )
        // Batch 6: 21 verified members over 18 EVM chains.
        assertEquals(21, group.size)
        assertEquals(18, group.map { it.chainId }.distinct().size)
        assertTrue(group.map { it.chainId }.containsAll(
            listOf(1L, 42161L, 10L, 137L, 56L, 43114L, 59144L,
                100L, 146L, 8453L, 5000L, 534352L),
        ))
        for ((chainId, part) in listOf(
            42161L to "Fd086bC7", 137L to "c2132D05", 43114L to "c7198437",
        )) {
            val bridged = registryEntry(chainId, part)
            assertEquals(
                AssetFamily.Variant.BRIDGED,
                AssetFamily.memberForEvm(bridged.chainId, bridged.contract)?.variant,
            )
            assertEquals(21, AssetGroupingPolicy.groupFor(bridged, TokenRegistry.BUNDLED).size)
        }
    }

    @Test
    fun daiGroupPairsEthereumAndBase() {
        val group = AssetGroupingPolicy.groupFor(
            registryEntry(1L, "6B175474"), TokenRegistry.BUNDLED,
        )
        assertEquals(listOf(1L, 8453L), group.map { it.chainId })
    }

    @Test
    fun symbolOnlyMatchDoesNotGroup() {
        // Identity is the exact member list: a token copying
        // symbol+name at an unlisted contract anchors nothing,
        // whatever registry list the caller hands over.
        val lookalike = TokenInfo(1L, "0xAa", "USDC", "USD Coin", 6)
        assertTrue(
            AssetGroupingPolicy.groupFor(lookalike, TokenRegistry.BUNDLED).isEmpty(),
        )
    }

    @Test
    fun unregisteredLookalikeNeverGroups() {
        // A custom token copying the real USDC's symbol and
        // name on Base is not a registry entry: it anchors no
        // group at all.
        val lookalike = TokenInfo(
            8453L, "0x000000000000000000000000000000000000dEaD", "USDC", "USD Coin", 6,
        )
        assertTrue(
            AssetGroupingPolicy.groupFor(lookalike, TokenRegistry.BUNDLED).isEmpty(),
        )
        // The genuine entry anchors even when the caller
        // hands it over in lowercase (the registry match is
        // case-insensitive, as TokenRegistry.find is).
        val base = registryEntry(8453L, "833589fC")
        val lowered = base.copy(contract = base.contract.lowercase())
        assertEquals(29, AssetGroupingPolicy.groupFor(lowered, TokenRegistry.BUNDLED).size)
    }

    @Test
    fun singleNetworkAssetStaysUngrouped() {
        val wbtc = AssetGroupingPolicy.groupFor(
            registryEntry(1L, "2260FAC5"), TokenRegistry.BUNDLED,
        )
        assertEquals(1, wbtc.size)
        assertFalse(AssetGroupingPolicy.isGrouped(wbtc))
    }

    @Test
    fun aggregateSumsPerChainPricedPositions() {
        val aggregate = AssetGroupingPolicy.aggregate(
            listOf(
                AssetGroupingPolicy.VariantPosition(
                    chainId = 1L,
                    rawBalance = BigInteger("100500000"), // 100.5 at 6 decimals
                    decimals = 6,
                    usdValue = BigDecimal("100.50"),
                ),
                AssetGroupingPolicy.VariantPosition(
                    chainId = 56L,
                    rawBalance = BigInteger("50000000000000000000"), // 50 at 18 decimals
                    decimals = 18,
                    usdValue = BigDecimal("50.25"),
                ),
            ),
        )
        assertEquals(BigDecimal("150.75"), aggregate.totalUsd)
        assertEquals(0, BigDecimal("150.5").compareTo(aggregate.totalAmount))
        assertTrue(aggregate.pricedComplete)
        assertEquals(2, aggregate.heldCount)
    }

    @Test
    fun aggregateNormalisesEachChainsDecimalsExactly() {
        val aggregate = AssetGroupingPolicy.aggregate(
            listOf(
                AssetGroupingPolicy.VariantPosition(
                    chainId = 1L, rawBalance = BigInteger.ONE, decimals = 18, usdValue = null,
                ),
                AssetGroupingPolicy.VariantPosition(
                    chainId = 137L, rawBalance = BigInteger.ONE, decimals = 6, usdValue = null,
                ),
            ),
        )
        // 1e-18 + 1e-6, exactly — no float anywhere near it.
        assertEquals(
            0,
            BigDecimal("0.000001000000000001").compareTo(aggregate.totalAmount),
        )
    }

    @Test
    fun aggregateMarksUnpricedHeldPositionIncomplete() {
        val aggregate = AssetGroupingPolicy.aggregate(
            listOf(
                AssetGroupingPolicy.VariantPosition(
                    chainId = 1L,
                    rawBalance = BigInteger("1000000"),
                    decimals = 6,
                    usdValue = BigDecimal("1.00"),
                ),
                AssetGroupingPolicy.VariantPosition(
                    chainId = 10L,
                    rawBalance = BigInteger("2000000"),
                    decimals = 6,
                    usdValue = null,
                ),
            ),
        )
        assertFalse(aggregate.pricedComplete)
        // The total is the priced sum only — the unpriced
        // holding is absent from it, never estimated into it.
        assertEquals(BigDecimal("1.00"), aggregate.totalUsd)
        assertEquals(2, aggregate.heldCount)
    }

    @Test
    fun aggregateWithNothingPricedHasNoTotal() {
        val aggregate = AssetGroupingPolicy.aggregate(
            listOf(
                AssetGroupingPolicy.VariantPosition(
                    chainId = 1L,
                    rawBalance = BigInteger("1000000"),
                    decimals = 6,
                    usdValue = null,
                ),
            ),
        )
        assertNull(aggregate.totalUsd)
        assertFalse(aggregate.pricedComplete)
        assertEquals(1, aggregate.heldCount)
    }

    @Test
    fun aggregateOfZeroBalancesIsZeroNotNull() {
        val aggregate = AssetGroupingPolicy.aggregate(
            listOf(
                AssetGroupingPolicy.VariantPosition(
                    chainId = 1L, rawBalance = BigInteger.ZERO, decimals = 6, usdValue = null,
                ),
                AssetGroupingPolicy.VariantPosition(
                    chainId = 8453L, rawBalance = BigInteger.ZERO, decimals = 6, usdValue = null,
                ),
            ),
        )
        assertEquals(BigDecimal.ZERO, aggregate.totalUsd)
        assertEquals(0, BigDecimal.ZERO.compareTo(aggregate.totalAmount))
        assertTrue(aggregate.pricedComplete)
        assertEquals(0, aggregate.heldCount)
    }
}
