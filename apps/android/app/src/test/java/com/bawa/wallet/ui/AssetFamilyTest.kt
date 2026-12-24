package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.tokens.TokenRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Batch 2 (minor12h item 7) regression guards: one family
 * row even single-chain held, bridged tagged in the same
 * row, SPL/Noble join, custom-chain natives and lookalikes
 * never join, grouping independent of balance/price,
 * honest incomplete totals, hide-key migration, search and
 * picker policy.
 */
class AssetFamilyTest {

    private fun native(chain: Chain, amount: String, usd: String?) = AssetRow(
        chain = chain,
        token = null,
        symbol = chain.nativeSymbol,
        name = chain.name,
        contract = null,
        rawBalance = BigDecimal(amount).movePointRight(chain.nativeDecimals).toBigInteger(),
        decimals = chain.nativeDecimals,
        usdPrice = BigDecimal("100"),
        usdValue = usd?.let { BigDecimal(it) },
    )

    private fun registryRow(chainId: Long, symbol: String, amount: String, usd: String?): AssetRow {
        val info = TokenRegistry.BUNDLED.first { it.chainId == chainId && it.symbol == symbol }
        val chain = Chain.BUILT_INS.first { it.chainId == chainId }
        return AssetRow(
            chain = chain,
            token = info,
            symbol = info.symbol,
            name = info.name,
            contract = info.contract,
            rawBalance = BigDecimal(amount).movePointRight(info.decimals).toBigInteger(),
            decimals = info.decimals,
            usdPrice = BigDecimal.ONE,
            usdValue = usd?.let { BigDecimal(it) },
        )
    }

    private fun nonEvm(
        kind: String,
        symbol: String,
        amount: String,
        usd: String?,
        mint: String? = null,
        decimals: Int = 6,
        known: Boolean = true,
    ) = WalletViewModel.NonEvmUi(
        kind = kind,
        name = symbol,
        symbol = symbol,
        address = "addr-$kind-$symbol",
        balanceRaw = BigDecimal(amount).movePointRight(decimals).toBigInteger(),
        decimals = decimals,
        usdPrice = BigDecimal.ONE,
        usdValue = usd?.let { BigDecimal(it) },
        mint = mint,
        balanceKnown = known,
    )

    @Test
    fun usdcHeldOnOneChainIsStillOneFamilyRow() {
        val groups = AssetFamily.groups(
            listOf(registryRow(8453, "USDC", "50", "50")),
            emptyList(),
            absentCheckedZero = true,
        )
        val usdc = groups["USDC"]!!
        assertEquals(0, BigDecimal("50").compareTo(usdc.totalAmount))
        assertTrue(usdc.chainCount >= 14)
        // Detail lists every family chain, held first.
        assertEquals("Base", usdc.sortedMembers.first().chainName)
        assertTrue(usdc.members.size > 14)
        assertTrue(usdc.pricedComplete)
    }

    @Test
    fun ethSingleNativeIsFamilyRowNotSingle() {
        val groups = AssetFamily.groups(
            listOf(native(Chain.ETHEREUM, "1", "100")),
            emptyList(),
        )
        assertNotNull(groups["ETH"])
        assertTrue(AssetFamily.isFolded(native(Chain.BASE, "0", "0"), groups))
    }

    @Test
    fun bridgedVariantsJoinTaggedWithSubtotal() {
        val groups = AssetFamily.groups(
            listOf(
                registryRow(1, "USDT", "10", "10"),
                registryRow(42161, "USD₮0", "20", "20"),
                registryRow(137, "USDT0", "5", "5"),
                registryRow(43114, "USDT.e", "1", "1"),
                native(Chain.STABLE, "2", "2"),
            ),
            emptyList(),
            absentCheckedZero = true,
        )
        val usdt = groups["USDT"]!!
        assertEquals(0, BigDecimal("38").compareTo(usdt.totalAmount))
        assertTrue(usdt.hasBridgedHeld)
        assertTrue(usdt.hasCanonicalHeld)
        assertEquals(0, BigDecimal("28").compareTo(usdt.bridgedUsd))
        val bridged = usdt.members.filter { it.variant == AssetFamily.Variant.BRIDGED && it.held }
        assertEquals(4, bridged.size)
        assertEquals(
            setOf("USD₮0", "USDT0", "USDT.e"),
            bridged.map { it.symbol }.toSet(),
        )
    }

    @Test
    fun splAndNobleUsdcJoinEvmFamily() {
        val groups = AssetFamily.groups(
            listOf(registryRow(1, "USDC", "10", "10")),
            listOf(
                nonEvm("SPL", "USDC", "30", "30", mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"),
                nonEvm("NOBLE", "USDC", "20", "20"),
            ),
            absentCheckedZero = true,
        )
        val usdc = groups["USDC"]!!
        assertEquals(0, BigDecimal("60").compareTo(usdc.totalAmount))
        // Highest holding first: Solana SPL, then Noble, then Ethereum.
        assertEquals(
            listOf("Solana", "Noble", "Ethereum"),
            usdc.sortedMembers.take(3).map { it.chainName },
        )
    }

    @Test
    fun customChainNativeSymbolNeverJoins() {
        val scamChain = Chain(
            chainId = 999999,
            name = "Scam ETH Chain",
            nativeSymbol = "ETH",
            rpcUrls = listOf("https://example.invalid"),
            blockscoutBase = "",
            explorerBase = "",
        )
        val row = native(scamChain, "1000", "100000")
        assertNull(AssetFamily.familyOf(row))
        assertTrue(AssetFamily.groups(listOf(row), emptyList()).isEmpty())
        // Even beside a real ETH holding it stays a single.
        val groups = AssetFamily.groups(
            listOf(native(Chain.ETHEREUM, "1", "100"), row),
            emptyList(),
        )
        assertEquals(0, BigDecimal("1").compareTo(groups["ETH"]!!.totalAmount))
        assertFalse(AssetFamily.isFolded(row, groups))
    }

    @Test
    fun lookalikesAndYieldVariantsNeverMerge() {
        fun fake(symbol: String, name: String) = AssetRow(
            chain = Chain.ETHEREUM,
            token = null,
            symbol = symbol,
            name = name,
            contract = "0x000000000000000000000000000000000000dEaD",
            rawBalance = BigInteger.TEN,
            decimals = 6,
            usdPrice = null,
            usdValue = null,
        )
        for ((symbol, name) in listOf(
            "USDC" to "USD Coin",
            "USDT" to "Tether USD",
            "stETH" to "Lido Staked Ether",
            "cbBTC" to "Coinbase Wrapped BTC",
            "sDAI" to "Savings Dai",
            "AAVE" to "Aave",
        )) {
            assertNull("$symbol must not join a family", AssetFamily.familyOf(fake(symbol, name)))
        }
        // mSOL / jitoSOL mints are not SOL family members.
        assertNull(
            AssetFamily.familyIdForNonEvm(
                "SPL", "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",
            ),
        )
        assertNull(
            AssetFamily.familyIdForNonEvm(
                "SPL", "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn",
            ),
        )
    }

    @Test
    fun nativePlusWrappedSameChainIsOneFamilyRow() {
        // POL + WPOL: one chain, two members, still unified.
        val groups = AssetFamily.groups(
            listOf(
                native(Chain.POLYGON, "10", "10"),
                registryRow(137, "WPOL", "5", "5"),
            ),
            emptyList(),
            absentCheckedZero = true,
        )
        val pol = groups["POL"]!!
        assertEquals(1, pol.chainCount)
        assertEquals(0, BigDecimal("15").compareTo(pol.totalAmount))
        // ETH + WETH on Ethereum: duplicate chain, distinct members.
        val ethGroups = AssetFamily.groups(
            listOf(
                native(Chain.ETHEREUM, "1", "100"),
                registryRow(1, "WETH", "2", "200"),
            ),
            emptyList(),
            absentCheckedZero = true,
        )
        val eth = ethGroups["ETH"]!!
        assertEquals(2, eth.members.count { it.present && it.chainId == 1L })
        assertEquals(
            2,
            eth.members.filter { it.present }.map { it.memberKey }.distinct().size,
        )
    }

    @Test
    fun solAndBtcFamiliesIncludeWrapped() {
        val groups = AssetFamily.groups(
            listOf(registryRow(1, "WBTC", "0.5", "50000")),
            listOf(
                nonEvm("BTC", "BTC", "1", "100000", decimals = 8),
                nonEvm("SOL", "SOL", "10", "1000", decimals = 9),
                nonEvm(
                    "SPL", "wSOL", "5", "500",
                    mint = "So11111111111111111111111111111111111111112", decimals = 9,
                ),
            ),
            absentCheckedZero = true,
        )
        assertEquals(0, BigDecimal("1.5").compareTo(groups["BTC"]!!.totalAmount))
        assertEquals(0, BigDecimal("15").compareTo(groups["SOL"]!!.totalAmount))
        assertEquals(1, groups["SOL"]!!.chainCount)
    }

    @Test
    fun unpricedHeldMemberMarksTotalIncompleteAndSortsAboveZero() {
        val groups = AssetFamily.groups(
            listOf(
                registryRow(1, "USDC", "10", "10"),
                registryRow(8453, "USDC", "99", null),
                registryRow(10, "USDC", "0", "0"),
            ),
            emptyList(),
            absentCheckedZero = true,
        )
        val usdc = groups["USDC"]!!
        assertFalse(usdc.pricedComplete)
        assertEquals(0, BigDecimal("10").compareTo(usdc.totalUsd))
        val order = usdc.sortedMembers.filter { it.present }.map { it.chainName }
        assertEquals(listOf("Ethereum", "Base", "Optimism"), order)
    }

    @Test
    fun uncheckedAbsentMembersAreNotFabricatedZero() {
        val groups = AssetFamily.groups(
            listOf(registryRow(1, "USDC", "10", "10")),
            emptyList(),
            absentCheckedZero = false,
        )
        val usdc = groups["USDC"]!!
        assertFalse(usdc.pricedComplete)
        assertTrue(usdc.members.any { !it.present && !it.known })
        // Family row persists regardless of RPC health.
        assertEquals(0, BigDecimal("10").compareTo(usdc.totalAmount))
    }

    @Test
    fun groupingIndependentOfPriceAndBalanceFlicker() {
        // Zero balance, no price: still the family row.
        val zero = registryRow(1, "DAI", "0", null)
        val groups = AssetFamily.groups(listOf(zero), emptyList())
        assertNotNull(groups["DAI"])
        assertTrue(AssetFamily.isFolded(zero, groups))
    }

    @Test
    fun hideKeyMigrationUnifiesOldKeys() {
        assertEquals("family:ETH", AssetFamily.migrateHideKey("unified:ETH"))
        assertEquals("family:USDC", AssetFamily.migrateHideKey("unified:USDC"))
        assertEquals("family:XDAI", AssetFamily.migrateHideKey("unified:xDAI"))
        val usdc = TokenRegistry.BUNDLED.first { it.chainId == 8453L && it.symbol == "USDC" }
        assertEquals(
            "family:USDC",
            AssetFamily.migrateHideKey("evm:8453:${usdc.contract.lowercase()}"),
        )
        assertEquals("family:ETH", AssetFamily.migrateHideKey("evm:8453:native"))
        assertEquals("family:BTC", AssetFamily.migrateHideKey("nonevm:BTC"))
        assertEquals(
            "family:USDC",
            AssetFamily.migrateHideKey(
                "nonevm:SPL:EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            ),
        )
        // Non-family keys unchanged.
        assertEquals(
            "evm:1:0x000000000000000000000000000000000000dead",
            AssetFamily.migrateHideKey("evm:1:0x000000000000000000000000000000000000dead"),
        )
        assertEquals("family:ETH", AssetFamily.migrateHideKey("family:ETH"))
        // Row hide keys agree across surfaces.
        assertEquals("family:USDC", AssetFamily.hideKeyFor(registryRow(1, "USDC", "1", "1")))
        assertEquals(
            "family:SOL",
            AssetFamily.hideKeyFor(nonEvm("SOL", "SOL", "1", "1", decimals = 9)),
        )
    }

    @Test
    fun everyRegistryEntryIsInExactlyOneFamilyOrExplicitSingle() {
        val memberKeys = AssetFamily.FAMILIES.flatMap { it.members }.map { it.key }
        assertEquals(memberKeys.size, memberKeys.distinct().size)
        for (info in TokenRegistry.BUNDLED) {
            val familyId = AssetFamily.familyIdForEvm(info.chainId, info.contract)
            // PEPE/SHIB: canonical registry singles (BH-102),
            // one chain each — no family to join.
            if (info.symbol in setOf("ARB", "OP", "PEPE", "SHIB")) {
                assertNull("${info.symbol} single-chain stays single", familyId)
            } else {
                assertNotNull("${info.symbol} on ${info.chainId} needs a family", familyId)
            }
        }
        // Every built-in native either joins its family or is a
        // single-coin chain (CELO/S/MON/…): never symbol-matched.
        for (chain in Chain.BUILT_INS) {
            val def = AssetFamily.memberForEvm(chain.chainId, null)
            if (def != null) {
                assertEquals(chain.nativeSymbol, def.memberSymbol)
            }
        }
    }

    @Test
    fun searchFamilyRankFindsFamilyByMemberAndVariant() {
        val eth = AssetFamily.family("ETH")!!
        assertEquals(0, GlobalSearchPolicy.familyRank(eth, "ETH"))
        assertNotNull(GlobalSearchPolicy.familyRank(eth, "Base"))
        assertNotNull(GlobalSearchPolicy.familyRank(eth, "wrapped"))
        val usdt = AssetFamily.family("USDT")!!
        assertEquals(0, GlobalSearchPolicy.familyRank(usdt, "USDT"))
        assertNotNull(GlobalSearchPolicy.familyRank(usdt, "USDT0"))
        assertNotNull(GlobalSearchPolicy.familyRank(usdt, "bridged"))
        assertNull(GlobalSearchPolicy.familyRank(usdt, "dogecoin"))
        // "ETH" finds only the ETH family, not every family
        // with an Ethereum member.
        // (USDT still matches via "Tether", as singles did.)
        for (id in listOf("BTC", "DAI", "USDC")) {
            assertNull(id, GlobalSearchPolicy.familyRank(AssetFamily.family(id)!!, "ETH"))
        }
    }

    @Test
    fun pickerOrderKeepsFamilyContiguousHighestFirst() {
        val rows = listOf(
            registryRow(1, "USDC", "10", "10"),
            native(Chain.ETHEREUM, "1", "100"),
            registryRow(8453, "USDC", "50", "50"),
            native(Chain.BASE, "0.1", "10"),
        )
        val ordered = AssetFamily.orderForPicker(rows)
        // ETH family (largest member $100) first, then USDC
        // family with Base ($50) before Ethereum ($10).
        assertEquals(
            listOf("ETH" to 1L, "ETH" to 8453L, "USDC" to 8453L, "USDC" to 1L),
            ordered.map { it.symbol to it.chain.chainId },
        )
    }

    @Test
    fun receiveOrderKeepsFamilyContiguousAcrossEvmAndSpl() {
        val baseUsdc = ReceiveAsset.Evm(
            8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            "USDC", "USD Coin", "Base",
        )
        val eth = ReceiveAsset.Evm(1, null, "ETH", "Ethereum", "Ethereum")
        val splUsdc = ReceiveAsset.NonEvm(
            "SPL", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            "USDC", "USD Coin", "Solana",
        )
        val btc = ReceiveAsset.NonEvm("BTC", null, "BTC", "Bitcoin", "Bitcoin")
        // BH-012: major natives (ETH/BTC) lead; the USDC
        // family stays contiguous behind them.
        assertEquals(
            listOf(eth, btc, baseUsdc, splUsdc),
            ReceiveAssets.order(listOf(baseUsdc, eth), listOf(btc, splUsdc)),
        )
    }
}
