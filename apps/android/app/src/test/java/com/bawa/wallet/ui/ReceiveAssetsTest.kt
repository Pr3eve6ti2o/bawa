package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * G31d (U16): the unified Receive list — stable keys per
 * family, EVM-then-non-EVM ordering, and the local search over
 * name / symbol / network. UI2-10 adds the account line's
 * label policy (DEEP-UI #6).
 */
class ReceiveAssetsTest {

    private val ethNative = ReceiveAsset.Evm(
        chainId = 1, contract = null, symbol = "ETH", name = "Ethereum", networkName = "Ethereum",
    )
    private val baseUsdc = ReceiveAsset.Evm(
        chainId = 8453,
        contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        symbol = "USDC", name = "USD Coin", networkName = "Base",
    )
    private val btc = ReceiveAsset.NonEvm(
        kind = "BTC", mint = null, symbol = "BTC", name = "Bitcoin", networkName = "Bitcoin",
    )
    private val sol = ReceiveAsset.NonEvm(
        kind = "SOL", mint = null, symbol = "SOL", name = "Solana", networkName = "Solana",
    )
    private val spl = ReceiveAsset.NonEvm(
        kind = "SPL", mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        symbol = "USDC", name = "USD Coin", networkName = "Solana",
    )
    private val all = listOf(ethNative, baseUsdc, btc, sol, spl)

    @Test
    fun keysAreStablePerFamily() {
        assertEquals("evm-1-native", ethNative.key)
        assertEquals("evm-8453-0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", baseUsdc.key)
        assertEquals("nonevm-btc", btc.key)
        assertEquals("nonevm-sol", sol.key)
        assertEquals("nonevm-spl-EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", spl.key)
    }

    @Test
    fun orderIsFamilyContiguous() {
        // Batch 2 + BH-012: major natives lead, SPL USDC
        // still sits contiguous with EVM USDC.
        val ordered = ReceiveAssets.order(listOf(baseUsdc, ethNative), listOf(btc, sol, spl))
        assertEquals(listOf(ethNative, btc, sol, baseUsdc, spl), ordered)
    }

    @Test
    fun blankQueryReturnsTheListWhole() {
        assertEquals(all, ReceiveAssets.filter(all, ""))
        assertEquals(all, ReceiveAssets.filter(all, "   "))
    }

    @Test
    fun searchMatchesNameSymbolAndNetworkCaseInsensitively() {
        assertEquals(listOf(baseUsdc, spl), ReceiveAssets.filter(all, "usdc"))
        assertEquals(listOf(baseUsdc), ReceiveAssets.filter(all, "BASE"))
        assertEquals(listOf(btc), ReceiveAssets.filter(all, "bitcoin"))
        assertEquals(listOf(sol, spl), ReceiveAssets.filter(all, "Solana"))
        assertEquals(listOf(ethNative), ReceiveAssets.filter(all, "eth"))
    }

    @Test
    fun searchWithNoMatchIsEmpty() {
        assertEquals(emptyList<ReceiveAsset>(), ReceiveAssets.filter(all, "dogecoin"))
    }

    // ---------- UI2-10: the account line's label ----------

    private val accountAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val account1 = AccountUi(0, "Account 1", accountAddress)
    private val account2 = AccountUi(
        1, "Savings", "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
    )

    @Test
    fun accountLabelIsTheCurrentAccountsName() {
        assertEquals(
            "Account 1",
            ReceiveAssets.accountLabel(listOf(account1, account2), 0),
        )
        assertEquals(
            "Savings",
            ReceiveAssets.accountLabel(listOf(account1, account2), 1),
        )
    }

    @Test
    fun accountLabelLooksUpByIndexFieldNotListPosition() {
        // The hero's lookup form: the account whose own index
        // matches, wherever it sits in the list.
        assertEquals(
            "Account 1",
            ReceiveAssets.accountLabel(listOf(account2, account1), 0),
        )
    }

    @Test
    fun accountLabelFallsBackToTheShortAddressWhenTheNameIsBlank() {
        // The token page's scope-line fallback, kept.
        val unnamed = AccountUi(0, "", accountAddress)
        assertEquals(
            "0xF278cF59…f25C1cdb",
            ReceiveAssets.accountLabel(listOf(unnamed), 0),
        )
    }

    @Test
    fun accountLabelIsNullWhenNoAccountMatches() {
        assertNull(ReceiveAssets.accountLabel(listOf(account1), 5))
    }

    @Test
    fun accountLabelIsNullForAnEmptyAccountList() {
        assertNull(ReceiveAssets.accountLabel(emptyList(), 0))
    }

    @Test
    fun defaultKeyOpensOnQrTarget() {
        // Makeover round 2: QR first — held EVM, else
        // Ethereum native, else first target.
        assertEquals("evm-1-native", ReceiveAssets.defaultKey(all))
        val held = baseUsdc.copy(held = true)
        assertEquals(held.key, ReceiveAssets.defaultKey(listOf(ethNative, held, btc)))
        // NFT-TOUR low: held ETH outranks a held token (the
        // DAI-default tour find), whatever the list order.
        val heldEth = ethNative.copy(held = true)
        assertEquals(
            heldEth.key,
            ReceiveAssets.defaultKey(listOf(held, heldEth, btc)),
        )
        assertEquals("nonevm-btc", ReceiveAssets.defaultKey(listOf(btc, sol)))
        assertNull(ReceiveAssets.defaultKey(emptyList()))
    }
}
