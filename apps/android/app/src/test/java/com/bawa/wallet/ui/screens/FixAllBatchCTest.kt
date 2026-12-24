package com.bawa.wallet.ui.screens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.swap.SwapCatalogueService
import com.bawa.wallet.swap.SwapFlipPolicy
import com.bawa.wallet.swap.SwapPickerPolicy
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.AmountEntryPolicy
import com.bawa.wallet.ui.AmountEntryState
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.FiatMoney
import com.bawa.wallet.ui.MoneyScreensPolicy
import com.bawa.wallet.ui.RecipientShapePolicy
import com.bawa.wallet.ui.WalletViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * FIX-ALL Batch C regression pins: BH-001/005/101/014/105/
 * 107/106/308/703/501/508/002/306/108/110/114 families.
 * Pure-policy halves; layout pinning is structural in the
 * screens (keypad/slippage/CTA outside the scroll column).
 */
class FixAllBatchCTest {

    private fun asset(
        chain: Chain,
        symbol: String,
        raw: BigInteger,
        usd: BigDecimal?,
        contract: String? = null,
        decimals: Int = 18,
    ) = AssetRow(
        chain = chain, token = null, symbol = symbol, name = symbol,
        contract = contract, rawBalance = raw, decimals = decimals,
        usdPrice = null, usdValue = usd,
    )

    private fun nonEvm(
        kind: String,
        symbol: String,
        raw: BigInteger,
        usd: BigDecimal?,
    ) = WalletViewModel.NonEvmUi(
        kind = kind, name = symbol, symbol = symbol, address = "addr",
        balanceRaw = raw, decimals = 9, usdPrice = null, usdValue = usd,
    )

    // ---- BH-005: Send/Swap default is the held asset ----

    @Test
    fun sendDefaultSkipsZeroEthForHeldAsset() {
        val zeroEth = asset(Chain.ETHEREUM, "ETH", BigInteger.ZERO, BigDecimal.ZERO)
        val held = asset(
            Chain.BASE, "USDC", BigInteger("5000000"),
            BigDecimal("5"), contract = "0xusdc", decimals = 6,
        )
        assertSame(held, sendInitialAsset(null, listOf(zeroEth, held)))
        assertSame(held, swapInitialFromAsset(null, listOf(zeroEth, held)))
    }

    @Test
    fun sendDefaultOpensHeldSolWhenNoEvmBalance() {
        val zeroEth = asset(Chain.ETHEREUM, "ETH", BigInteger.ZERO, BigDecimal.ZERO)
        val sol = nonEvm("SOL", "SOL", BigInteger("2601258000"), BigDecimal("150"))
        assertSame(sol, sendDefaultNonEvm(listOf(sol), listOf(zeroEth)))
    }

    @Test
    fun sendDefaultKeepsPricedEvmHoldingOverSmallerSol() {
        val heldEth = asset(
            Chain.ETHEREUM, "ETH", BigInteger.TEN.pow(18), BigDecimal("1500"),
        )
        val sol = nonEvm("SOL", "SOL", BigInteger("1000000000"), BigDecimal("60"))
        assertNull(sendDefaultNonEvm(listOf(sol), listOf(heldEth)))
    }

    // ---- BH-101: SOL/TON are real picker options ----

    @Test
    fun nonEvmSwapOptionsCarrySolAndTonSentinels() {
        val options = nonEvmSwapOptions(
            listOf(
                nonEvm("SOL", "SOL", BigInteger("2601258000"), BigDecimal("150")),
                nonEvm("TON", "TON", BigInteger("5000000000"), BigDecimal("25")),
                nonEvm("XRP", "XRP", BigInteger("1000000"), BigDecimal("2")),
            ),
            emptyList(),
        )
        assertEquals(listOf(-2L, -3L), options.map { it.key.chainId })
        assertTrue(options.all { it.verified })
        assertEquals(BigInteger("2601258000"), options[0].heldRaw)
    }

    @Test
    fun solAndTonAreNotDeadEndSymbols() {
        assertFalse("SOL" in SwapPickerPolicy.NON_EVM_SYMBOLS)
        assertFalse("TON" in SwapPickerPolicy.NON_EVM_SYMBOLS)
    }

    @Test
    fun catalogueParsersProduceSolanaAndTonOptions() {
        val sol = SwapCatalogueService.parseJupiter(
            """[{"id":"EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v","symbol":"USDC","name":"USD Coin","decimals":6,"isVerified":true}]""",
        )
        assertEquals(-2L, sol.single().key.chainId)
        assertEquals("USDC", sol.single().symbol)
        val ton = SwapCatalogueService.parseSton(
            """{"asset_list":[{"contract_address":"EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs","meta":{"symbol":"USDT","display_name":"Tether","decimals":6},"tags":[]}]}""",
        )
        assertEquals(-3L, ton.single().key.chainId)
        assertEquals("USDT", ton.single().symbol)
    }

    // ---- BH-105: flip universe is both sides ----

    @Test
    fun flipKeepsUnheldToTokenWhenUniverseIsBothSides() {
        val eth = SwapTokenKey(1L, null)
        val usdc = SwapTokenKey(1L, "0xusdc")
        val both = setOf(eth, usdc)
        val (from, to) = SwapFlipPolicy.flip(eth, usdc, both, both)
        assertEquals(usdc, from)
        assertEquals(eth, to)
        val (from2, to2) = SwapFlipPolicy.flip(from, to, both, both)
        assertEquals(eth, from2)
        assertEquals(usdc, to2)
    }

    // ---- BH-002/305/512: recipient diagnosis ----

    @Test
    fun partialHexFlaggedOnceAmountEntered() {
        assertFalse(RecipientShapePolicy.isClearlyInvalid("0x123", false))
        assertTrue(RecipientShapePolicy.isClearlyInvalid("0x123", true))
        assertTrue(
            RecipientShapePolicy.isClearlyInvalid(
                "0x742d35Cc6634C0532925a3b844Bc454e4438f44", true,
            ),
        )
    }

    @Test
    fun zeroAndOwnAddressDiagnosed() {
        assertEquals(
            RecipientShapePolicy.Diagnosis.ZERO_ADDRESS,
            RecipientShapePolicy.diagnosis(
                "0x0000000000000000000000000000000000000000", true,
            ),
        )
        val own = "0x9858EfFD232B4033E47d90003D41EC34EcaEda94"
        assertEquals(
            RecipientShapePolicy.Diagnosis.OWN_ADDRESS,
            RecipientShapePolicy.diagnosis(own, true, ownAddress = own),
        )
        assertEquals(
            RecipientShapePolicy.Diagnosis.NONE,
            RecipientShapePolicy.diagnosis("vitalik.eth", true),
        )
    }

    @Test
    fun nonEvmCtaNamesInvalidRecipient() {
        assertEquals(
            "Check recipient",
            MoneyScreensPolicy.sendFormCtaLabel(
                recipientBlank = false, amountValid = true,
                readyLabel = "Review send", recipientInvalid = true,
            ),
        )
        assertEquals(
            "Not enough balance",
            MoneyScreensPolicy.sendFormCtaLabel(
                recipientBlank = false, amountValid = true,
                readyLabel = "Review send", overBalance = true,
            ),
        )
    }

    // ---- BH-107/306: amount cap, grouping, plain fiat ----

    @Test
    fun amountBufferIsCapped() {
        var state = AmountEntryState()
        repeat(40) { state = AmountEntryPolicy.pressDigit(state, '9') }
        assertEquals(AmountEntryPolicy.MAX_CHARS, state.tokenText.length)
        assertTrue(AmountEntryPolicy.MAX_CHARS <= 18)
    }

    @Test
    fun hugeFiguresGroupAndNeverGoScientific() {
        assertEquals("1,234,567.89", MoneyScreensPolicy.groupPlain("1234567.89"))
        assertEquals(
            "Need ~1,315,766 ETH more",
            MoneyScreensPolicy.shortfallLine(
                BigInteger("1315766000000000000000000"),
                BigInteger.ZERO, 18, "ETH",
            ),
        )
        val fiat = FiatMoney.formatAmount(
            BigDecimal("267733000000000000000000000"),
            FiatCurrency.USD, BigDecimal.ONE,
        )
        assertFalse(fiat, fiat.contains("E+"))
        assertTrue(fiat, fiat.contains(","))
        // Truly absurd feed exponents stay short.
        val absurd = FiatMoney.formatAmount(
            BigDecimal("1.234E+100000"), FiatCurrency.USD, BigDecimal.ONE,
        )
        assertTrue(absurd, absurd.length < 30)
    }

    @Test
    fun heroAmountTextIsGrouped() {
        val (display, _) = amountDisplayTexts(
            state = AmountEntryState(tokenText = "1234567.89"),
            decimals = 18, usdPrice = BigDecimal("1500"),
            fxRate = BigDecimal.ONE, symbol = "ETH",
            fiatFormat = { "$it" }, fiatExactFormat = { "$it" },
        )
        assertEquals("1,234,567.89", display)
    }

    // ---- BH-308/401: keypad height discipline ----

    @Test
    fun keypadHeightNeverGrowsWithFontScale() {
        assertEquals(48, KeypadPolicy.keyHeightDp(800, 2.0f))
        assertEquals(48, KeypadPolicy.keyHeightDp(711, 1.0f))
        assertEquals(48, KeypadPolicy.keyHeightDp(800, 1.0f))
        assertEquals(
            KeypadPolicy.keyHeightDp(411, 2.0f) * 4 + 24,
            KeypadPolicy.totalHeightDp(411, 2.0f),
        )
    }

    // ---- BH-703: batch field grammar ----

    @Test
    fun batchAmountRejectsWrongTypeInput() {
        assertEquals("0.001648", batchAmountInput("0.0016480x742d35Cc"))
        assertEquals("1.23", batchAmountInput("1.2.3"))
        assertTrue(batchRecipientLooksLikeAmount("8849.364928"))
        assertFalse(
            batchRecipientLooksLikeAmount(
                "0x742d35Cc6634C0532925a3b844Bc454e4438f44e",
            ),
        )
        assertFalse(batchRecipientLooksLikeAmount("vitalik.eth"))
    }
}
