package com.bawa.wallet.accounting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G30: the journal writers (design §7.2) — EXACT provenance,
 * the §2.5 pairing identity for known swaps, and the Q9 reward
 * shape. Numbers divide exactly so the identity can be asserted
 * to the digit.
 */
class JournalEventsTest {

    private val acct = "0xABC"

    @Test
    fun swapLegsShareOneFigureExactly() {
        val events = JournalEvents.swap(
            account = acct, family = Family.EVM, chainId = 8453, txHash = "0xs",
            timestampMillis = 1000,
            fromAssetKey = "8453:native", fromAmountRaw = BigInteger("100"), fromDecimals = 0,
            toAssetKey = "8453:0xtoken", toAmountRaw = BigInteger("50"), toDecimals = 0,
            fromTotalUsd = BigDecimal("300"),
        )
        val dispose = events.first { it.kind == EventKind.DISPOSE }
        val acquire = events.first { it.kind == EventKind.ACQUIRE }
        assertEquals(PriceTier.EXACT, dispose.priceTier)
        assertEquals(Provenance.JOURNAL, dispose.provenance)
        // proceeds(disposal) == cost(acquisition) == the one figure.
        val proceeds = BigDecimal(dispose.amountRaw) * dispose.unitPriceUsd!!
        val cost = BigDecimal(acquire.amountRaw) * acquire.unitPriceUsd!!
        assertTrue(proceeds.compareTo(BigDecimal("300")) == 0)
        assertTrue(cost.compareTo(BigDecimal("300")) == 0)
        // EVM journal events carry no fee: the intent's worst-case
        // fee is not the fee paid (§7.2) — history fills it later.
        assertNull(dispose.feeAmountRaw)
    }

    @Test
    fun swapWithoutAFiatFigureJournalsBothLegsUnpriced() {
        val events = JournalEvents.swap(
            account = acct, family = Family.EVM, chainId = 1, txHash = "0xs",
            timestampMillis = 1000,
            fromAssetKey = "1:native", fromAmountRaw = BigInteger("100"), fromDecimals = 0,
            toAssetKey = "1:0xt", toAmountRaw = BigInteger("50"), toDecimals = 0,
            fromTotalUsd = null,
        )
        assertTrue(events.all { it.unitPriceUsd == null && it.priceTier == PriceTier.UNKNOWN })
    }

    @Test
    fun sendToOwnAccountIsACarryOverNotADisposal() {
        val own = JournalEvents.send(
            account = acct, family = Family.EVM, chainId = 1, txHash = "0xs",
            timestampMillis = 1, assetKey = "1:native", amountRaw = BigInteger.TEN,
            unitPriceUsd = BigDecimal("2"), recipientIsOwnAccount = true,
        )
        assertEquals(EventKind.OWN_TRANSFER_OUT, own[0].kind)
        val external = JournalEvents.send(
            account = acct, family = Family.EVM, chainId = 1, txHash = "0xs",
            timestampMillis = 1, assetKey = "1:native", amountRaw = BigInteger.TEN,
            unitPriceUsd = BigDecimal("2"), recipientIsOwnAccount = false,
        )
        assertEquals(EventKind.DISPOSE, external[0].kind)
        // Account keys are stored lowercase (§7.1).
        assertEquals("0xabc", external[0].account)
    }

    @Test
    fun rewardIsASolFamilyAcquisitionAtMarketValue() {
        val events = JournalEvents.reward(
            account = "SolAddr", txHash = "sig", timestampMillis = 5,
            amountRaw = BigInteger("250000000"), unitPriceUsd = BigDecimal("200"),
        )
        val e = events[0]
        assertEquals(EventKind.REWARD, e.kind)
        assertEquals(Family.SOL, e.family)
        assertEquals(AssetKeys.SOL, e.assetKey)
        assertEquals(PriceTier.EXACT, e.priceTier)
    }

    @Test
    fun feeOnlyCarriesItsFeeAsItsOwnLeg() {
        val events = JournalEvents.feeOnly(
            account = "SolAddr", family = Family.SOL, chainId = AssetKeys.SOL_CHAIN_ID,
            txHash = "sig", timestampMillis = 5, feeAssetKey = AssetKeys.SOL,
            feeAmountRaw = BigInteger("10000"), feeUsd = BigDecimal("0.002"),
        )
        val e = events[0]
        assertEquals(EventKind.FEE_ONLY, e.kind)
        assertEquals(e.amountRaw, e.feeAmountRaw)
        assertEquals(AssetKeys.SOL, e.assetKey)
    }

    // DEEP-FIX (DL-085): a zero-amount leg no longer throws
    // out of the journal write — it is written unpriced and
    // the priced leg keeps its exact figure.
    @Test
    fun swapWithAZeroAmountLegJournalsBothLegs() {
        val events = JournalEvents.swap(
            account = acct, family = Family.EVM, chainId = 8453, txHash = "0xz",
            timestampMillis = 1000,
            fromAssetKey = "8453:native", fromAmountRaw = BigInteger("100"), fromDecimals = 0,
            toAssetKey = "8453:0xtoken", toAmountRaw = BigInteger.ZERO, toDecimals = 0,
            fromTotalUsd = BigDecimal("300"),
        )
        val dispose = events.first { it.kind == EventKind.DISPOSE }
        val acquire = events.first { it.kind == EventKind.ACQUIRE }
        assertEquals(PriceTier.EXACT, dispose.priceTier)
        assertTrue(dispose.unitPriceUsd != null)
        assertNull(acquire.unitPriceUsd)
        assertEquals(PriceTier.UNKNOWN, acquire.priceTier)
    }

    // DEEP-FIX (DL-086): a FEE_ONLY event's tier never claims
    // a price provenance for its (always null) unit price.
    @Test
    fun feeOnlyTierIsUnknownEvenWithAFeeFigure() {
        val events = JournalEvents.feeOnly(
            account = "SolAddr", family = Family.SOL, chainId = AssetKeys.SOL_CHAIN_ID,
            txHash = "sig", timestampMillis = 5, feeAssetKey = AssetKeys.SOL,
            feeAmountRaw = BigInteger("10000"), feeUsd = BigDecimal("0.002"),
        )
        assertNull(events[0].unitPriceUsd)
        assertEquals(PriceTier.UNKNOWN, events[0].priceTier)
    }
}
