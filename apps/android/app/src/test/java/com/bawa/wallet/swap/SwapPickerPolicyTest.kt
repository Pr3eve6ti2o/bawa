package com.bawa.wallet.swap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G16: the swap picker policy (GPT-04 §1.3, audit §1.4 W2).
 * Ordering is liquidity-shaped: verified tokens first, then
 * held value, then symbol; search is local; exact-address
 * detection only accepts a checksummable EVM address; the
 * opposite side's token is excluded by (chain, contract)
 * identity with native == null-contract semantics.
 */
class SwapPickerPolicyTest {

    private fun option(
        chainId: Long = 8453L,
        contract: String? = null,
        symbol: String = "ETH",
        name: String = "Ether",
        verified: Boolean = true,
        heldRaw: BigInteger? = null,
        usdValue: BigDecimal? = null,
    ) = PickerOption(
        key = SwapTokenKey(chainId, contract),
        symbol = symbol,
        name = name,
        decimals = 18,
        verified = verified,
        heldRaw = heldRaw,
        usdValue = usdValue,
    )

    @Test
    fun verifiedSortsBeforeUnverified() {
        val unverified = option(contract = "0xaaa", symbol = "AAA", verified = false)
        val verified = option(contract = "0xbbb", symbol = "ZZZ", verified = true)
        assertEquals(listOf(verified, unverified), SwapPickerPolicy.order(listOf(unverified, verified)))
    }

    @Test
    fun heldSortsBeforeUnheldWithinSameTrust() {
        val held = option(contract = "0xaaa", symbol = "ZZZ", heldRaw = BigInteger.TEN)
        val unheld = option(contract = "0xbbb", symbol = "AAA")
        assertEquals(listOf(held, unheld), SwapPickerPolicy.order(listOf(unheld, held)))
    }

    @Test
    fun pricedSortsBeforeUnpricedAndHigherValueFirst() {
        val small = option(contract = "0xaaa", symbol = "AAA", heldRaw = BigInteger.ONE, usdValue = BigDecimal("5"))
        val big = option(contract = "0xbbb", symbol = "BBB", heldRaw = BigInteger.ONE, usdValue = BigDecimal("50"))
        val unpriced = option(contract = "0xccc", symbol = "CCC", heldRaw = BigInteger.ONE)
        assertEquals(listOf(big, small, unpriced), SwapPickerPolicy.order(listOf(unpriced, small, big)))
    }

    @Test
    fun symbolBreaksTies() {
        val b = option(contract = "0xbbb", symbol = "BBB")
        val a = option(contract = "0xaaa", symbol = "AAA")
        assertEquals(listOf(a, b), SwapPickerPolicy.order(listOf(b, a)))
    }

    @Test
    fun filterMatchesNameSymbolAndContract() {
        val usdc = option(contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", symbol = "USDC", name = "USD Coin")
        val eth = option(contract = null, symbol = "ETH", name = "Ether")
        val all = listOf(usdc, eth)
        assertEquals(listOf(usdc), SwapPickerPolicy.filter(all, "coin", null))
        assertEquals(listOf(usdc), SwapPickerPolicy.filter(all, "usd", null))
        assertEquals(listOf(usdc), SwapPickerPolicy.filter(all, "0x8335", null))
        assertEquals(listOf(eth), SwapPickerPolicy.filter(all, "eth", null))
        assertEquals(all, SwapPickerPolicy.filter(all, "", null))
        assertEquals(emptyList<PickerOption>(), SwapPickerPolicy.filter(all, "zzz", null))
    }

    @Test
    fun filterAppliesChainRestriction() {
        val base = option(chainId = 8453L, contract = "0xaaa")
        val mainnet = option(chainId = 1L, contract = "0xaaa")
        assertEquals(listOf(base), SwapPickerPolicy.filter(listOf(base, mainnet), "", 8453L))
        assertEquals(listOf(base, mainnet), SwapPickerPolicy.filter(listOf(base, mainnet), "", null))
    }

    @Test
    fun exactAddressAcceptsOnlyValidEvmAddresses() {
        assertEquals(
            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            SwapPickerPolicy.exactAddress(" 0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913 "),
        )
        assertNull(SwapPickerPolicy.exactAddress("USDC"))
        assertNull(SwapPickerPolicy.exactAddress("0x123"))
        assertNull(SwapPickerPolicy.exactAddress(""))
    }

    @Test
    fun exclusionUsesCaseInsensitiveContractIdentity() {
        val usdc = option(contract = "0xABC")
        assertTrue(SwapPickerPolicy.isExcluded(usdc, SwapTokenKey(8453L, "0xabc")))
        assertFalse(SwapPickerPolicy.isExcluded(usdc, SwapTokenKey(1L, "0xabc")))
        assertFalse(SwapPickerPolicy.isExcluded(usdc, null))
    }

    @Test
    fun emptyReasonClassifiesSearches() {
        val eth = option()
        // BH-101: SOL has its own picker scope now, so an
        // empty SOL search is a plain no-match; BTC (no
        // scope) is still named non-EVM below.
        assertEquals(
            SwapPickerPolicy.EmptyReason.NO_MATCH,
            SwapPickerPolicy.emptyReason(listOf(eth), "sol", true),
        )
        assertEquals(
            SwapPickerPolicy.EmptyReason.NON_EVM_SYMBOL,
            SwapPickerPolicy.emptyReason(listOf(eth), " BTC ", true),
        )
        // PEPE/zzzz: plain no-match with the hint.
        assertEquals(
            SwapPickerPolicy.EmptyReason.NO_MATCH,
            SwapPickerPolicy.emptyReason(listOf(eth), "PEPE", true),
        )
        // Longer queries containing a symbol stay no-match.
        assertEquals(
            SwapPickerPolicy.EmptyReason.NO_MATCH,
            SwapPickerPolicy.emptyReason(listOf(eth), "solana", true),
        )
        assertEquals(
            SwapPickerPolicy.EmptyReason.NO_OPTIONS,
            SwapPickerPolicy.emptyReason(emptyList(), "", true),
        )
        assertNull(
            SwapPickerPolicy.emptyReason(listOf(eth), "eth", false),
        )
    }

    @Test
    fun selectedIndexFindsCurrentToken() {
        val a = option(chainId = 1L, contract = "0xABC", symbol = "A")
        val b = option(chainId = 8453L, contract = null, symbol = "B")
        assertEquals(
            0,
            SwapPickerPolicy.selectedIndex(
                listOf(a, b), SwapTokenKey(1L, "0xabc"),
            ),
        )
        assertEquals(
            1,
            SwapPickerPolicy.selectedIndex(
                listOf(a, b), SwapTokenKey(8453L, null),
            ),
        )
        assertEquals(-1, SwapPickerPolicy.selectedIndex(listOf(a, b), null))
        assertEquals(
            -1,
            SwapPickerPolicy.selectedIndex(
                listOf(a, b), SwapTokenKey(10L, null),
            ),
        )
    }

    @Test
    fun nativeIdentityIsNullContract() {
        val nativeA = option(chainId = 8453L, contract = null)
        val nativeB = option(chainId = 1L, contract = null)
        assertTrue(nativeA.key.sameToken(SwapTokenKey(8453L, null)))
        assertFalse(nativeA.key.sameToken(nativeB.key))
        assertFalse(nativeA.key.sameToken(SwapTokenKey(8453L, "0xabc")))
    }
}
