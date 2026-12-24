package com.bawa.wallet.positions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G29: the GPT-04 §3 honesty model as policy — health-factor
 * bands and floor formatting (never rounding across a
 * threshold, never the word "Safe"), the totals rules
 * (partial / withheld), count-once by contract address, rate
 * rendering, and the Uniswap v3 amount math's exact-zero and
 * symmetry invariants.
 */
class PositionsPolicyTest {

    private fun hf(text: String) = BigDecimal(text).movePointRight(18).toBigInteger()

    @Test
    fun healthBandsAndWords() {
        assertEquals(
            PositionsPolicy.HealthBand.BELOW,
            PositionsPolicy.healthBand(hf("0.99"), hasDebt = true),
        )
        assertEquals(
            PositionsPolicy.HealthBand.NEAR,
            PositionsPolicy.healthBand(hf("1.00"), hasDebt = true),
        )
        assertEquals(
            PositionsPolicy.HealthBand.NEAR,
            PositionsPolicy.healthBand(hf("1.19"), hasDebt = true),
        )
        assertEquals(
            PositionsPolicy.HealthBand.ABOVE,
            PositionsPolicy.healthBand(hf("1.20"), hasDebt = true),
        )
        assertEquals(
            PositionsPolicy.HealthBand.NO_DEBT,
            PositionsPolicy.healthBand(BigInteger.ONE.shiftLeft(256) - BigInteger.ONE, hasDebt = false),
        )
    }

    @Test
    fun healthDisplayNeverRoundsAcrossAThreshold() {
        // 0.999 must render "0.99" with the BELOW words — the
        // number can never claim the band the words deny.
        assertEquals(
            "0.99 · Below liquidation threshold",
            PositionsPolicy.healthLine(hf("0.999"), hasDebt = true),
        )
        assertEquals(
            "1.19 · Near liquidation",
            PositionsPolicy.healthLine(hf("1.1999"), hasDebt = true),
        )
        assertEquals(
            "1.83 · Above liquidation threshold",
            PositionsPolicy.healthLine(hf("1.83"), hasDebt = true),
        )
        assertEquals("No debt", PositionsPolicy.healthLine(hf("1.83"), hasDebt = false))
        assertNull(PositionsPolicy.healthDisplay(hf("1.83"), hasDebt = false))
    }

    @Test
    fun healthWordsNeverSaySafe() {
        PositionsPolicy.HealthBand.entries.forEach { band ->
            assertFalse(
                "band $band must never be worded Safe",
                PositionsPolicy.healthWords(band).contains("Safe"),
            )
        }
    }

    // ---------- PR-4: health-first ordering ----------

    @Test
    fun healthAlertAbsentWithoutDebt() {
        // No debt: there is no health risk to promote, at any
        // raw value the contract might return.
        assertNull(PositionsPolicy.healthAlertBand(hf("0.50"), hasDebt = false))
        assertNull(PositionsPolicy.healthAlertLine(hf("0.50"), hasDebt = false))
        assertNull(
            PositionsPolicy.healthAlertBand(
                BigInteger.ONE.shiftLeft(256) - BigInteger.ONE, hasDebt = false,
            ),
        )
    }

    @Test
    fun healthAlertAbsentAboveTheWarningBand() {
        // 1.20 is the band edge itself: NEAR is strictly
        // below it, so the edge and everything above leave
        // the total in the lead.
        assertNull(PositionsPolicy.healthAlertBand(hf("1.20"), hasDebt = true))
        assertNull(PositionsPolicy.healthAlertBand(hf("1.83"), hasDebt = true))
        assertNull(PositionsPolicy.healthAlertLine(hf("1.83"), hasDebt = true))
    }

    @Test
    fun healthAlertNearFromOneUpToTheBandEdge() {
        assertEquals(
            PositionsPolicy.HealthBand.NEAR,
            PositionsPolicy.healthAlertBand(hf("1.00"), hasDebt = true),
        )
        assertEquals(
            PositionsPolicy.HealthBand.NEAR,
            PositionsPolicy.healthAlertBand(hf("1.19"), hasDebt = true),
        )
    }

    @Test
    fun healthAlertBelowUnderOne() {
        assertEquals(
            PositionsPolicy.HealthBand.BELOW,
            PositionsPolicy.healthAlertBand(hf("0.99"), hasDebt = true),
        )
        assertEquals(
            PositionsPolicy.HealthBand.BELOW,
            PositionsPolicy.healthAlertBand(hf("0.50"), hasDebt = true),
        )
    }

    @Test
    fun healthAlertLineIsTheHealthLineVerbatim() {
        // The promoted line is the section's own line — the
        // ordering policy must never grow a second wording.
        listOf("0.99", "1.00", "1.05", "1.19").forEach { value ->
            assertEquals(
                PositionsPolicy.healthLine(hf(value), hasDebt = true),
                PositionsPolicy.healthAlertLine(hf(value), hasDebt = true),
            )
        }
    }

    // ---------- PR-4: claim action ----------

    private fun reward(amount: Long) = ClaimableReward(
        contract = "0x00000000000000000000000000000000000000aa",
        symbol = "AAVE",
        decimals = 18,
        rawAmount = BigInteger.valueOf(amount),
    )

    @Test
    fun claimOfferedNeedsAmountAssetsAndASignableAccount() {
        val assets = listOf("0x00000000000000000000000000000000000000bb")
        assertTrue(PositionsPolicy.claimOffered(reward(100), assets, watchOnly = false))
        // A zero amount is not a claim, whatever else holds.
        assertFalse(PositionsPolicy.claimOffered(reward(0), assets, watchOnly = false))
        // Without the retained asset set there is no honest
        // payload to prepare.
        assertFalse(PositionsPolicy.claimOffered(reward(100), emptyList(), watchOnly = false))
        // Watch mode reads the list; it never offers signing.
        assertFalse(PositionsPolicy.claimOffered(reward(100), assets, watchOnly = true))
    }

    @Test
    fun claimConfirmEnabledOnlyWithAPreparedIntent() {
        // The AUD-100 matrix, mirrored: the fee figure IS
        // the prepared intent, so no figure (or a failed /
        // in-flight preparation, or a busy execute) means
        // Confirm cannot fire.
        assertTrue(
            PositionsPolicy.claimConfirmEnabled(
                preparing = false, feeText = "0.01 ETH", prepareError = null, busy = false,
            ),
        )
        assertFalse(
            PositionsPolicy.claimConfirmEnabled(
                preparing = true, feeText = "0.01 ETH", prepareError = null, busy = false,
            ),
        )
        assertFalse(
            PositionsPolicy.claimConfirmEnabled(
                preparing = false, feeText = null, prepareError = null, busy = false,
            ),
        )
        assertFalse(
            PositionsPolicy.claimConfirmEnabled(
                preparing = false, feeText = "0.01 ETH", prepareError = "reverted", busy = false,
            ),
        )
        assertFalse(
            PositionsPolicy.claimConfirmEnabled(
                preparing = false, feeText = "0.01 ETH", prepareError = null, busy = true,
            ),
        )
    }

    @Test
    fun totalsWithheldWhenAaveFailed() {
        val totals = PositionsPolicy.totals(
            aaveFailed = true,
            aaveNetUsd = null,
            lidoUsd = BigDecimal("100"),
            lidoUnpriced = false,
            uniswapUsd = BigDecimal("50"),
            uniswapUnpriced = false,
            anyProtocolFailed = true,
        )
        assertTrue(totals.withheld)
        assertNull(totals.netUsd)
    }

    @Test
    fun totalsSumAndPartialFlags() {
        val clean = PositionsPolicy.totals(
            aaveFailed = false,
            aaveNetUsd = BigDecimal("4000"),
            lidoUsd = BigDecimal("7500"),
            lidoUnpriced = false,
            uniswapUsd = BigDecimal("250"),
            uniswapUnpriced = false,
            anyProtocolFailed = false,
        )
        assertEquals(0, BigDecimal("11750").compareTo(clean.netUsd))
        assertFalse(clean.partial)
        assertFalse(clean.withheld)

        val unpriced = PositionsPolicy.totals(
            aaveFailed = false,
            aaveNetUsd = BigDecimal("-250"), // net debt position: negative is real
            lidoUsd = null,
            lidoUnpriced = true,
            uniswapUsd = null,
            uniswapUnpriced = false,
            anyProtocolFailed = false,
        )
        assertEquals(0, BigDecimal("-250").compareTo(unpriced.netUsd))
        assertTrue(unpriced.partial)
    }

    @Test
    fun ratePercentRendersRayRates() {
        assertEquals("3.21%", PositionsPolicy.ratePercent(BigInteger("32100000000000000000000000")))
        assertEquals("0.00%", PositionsPolicy.ratePercent(BigInteger.ZERO))
        assertEquals("12.50%", PositionsPolicy.ratePercent(BigInteger("125000000000000000000000000")))
    }

    @Test
    fun countOnceMatchesByContractNeverSymbol() {
        val wrappers = PositionsPolicy.trackedWrappers(
            listOf(
                PositionsDeployments.STETH, // checksummed input
                "0x0000000000000000000000000000000000000001", // unrelated
            ),
        )
        assertEquals(listOf(PositionsDeployments.STETH.lowercase()), wrappers)
        assertTrue(PositionsPolicy.isPositionContract(PositionsDeployments.WSTETH))
        assertFalse(PositionsPolicy.isPositionContract("0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"))
    }

    @Test
    fun countOnceExtendsToDiscoveredAaveContracts() {
        // AUD-027: an Aave aToken/debt contract discovered at
        // read time joins the count-once set when (and only
        // when) the wallet also tracks it as a token — that is
        // the only case where the same money can appear in
        // both views with no notice.
        val aToken = "0x4d5F47FA6A74757f35C14fD3a6Ef8E3C9BC514E8" // a discovered receipt contract (checksummed input)
        val wrappers = PositionsPolicy.trackedWrappers(
            trackedContracts = listOf(aToken, "0x0000000000000000000000000000000000000001"),
            discoveredContracts = listOf(aToken),
        )
        assertEquals(listOf(aToken.lowercase()), wrappers)
        // Discovered but not tracked: no double count is
        // possible, so it stays out of the notice.
        val notTracked = PositionsPolicy.trackedWrappers(
            trackedContracts = listOf("0x0000000000000000000000000000000000000001"),
            discoveredContracts = listOf(aToken),
        )
        assertTrue(notTracked.isEmpty())
    }

    @Test
    fun feeTierText() {
        assertEquals("0.3%", PositionsPolicy.UniV3Math.feeTierText(BigInteger.valueOf(3000)))
        assertEquals("0.05%", PositionsPolicy.UniV3Math.feeTierText(BigInteger.valueOf(500)))
        assertEquals("1%", PositionsPolicy.UniV3Math.feeTierText(BigInteger.valueOf(10000)))
    }

    // ---- Uniswap v3 math ----

    private val q96 = BigInteger.ONE.shiftLeft(96)

    private fun sqrtPriceForTickApprox(tick: Int): BigInteger {
        val ratio = PositionsPolicy.UniV3Math.sqrtRatioAtTick(tick)
        return BigDecimal.valueOf(ratio).multiply(BigDecimal(q96)).toBigInteger()
    }

    @Test
    fun uniMathZeroLiquidityIsExactlyZero() {
        val (a0, a1) = PositionsPolicy.UniV3Math.amounts(
            BigInteger.ZERO, q96, -100, 100,
        )
        assertEquals(0, BigDecimal.ZERO.compareTo(a0))
        assertEquals(0, BigDecimal.ZERO.compareTo(a1))
    }

    @Test
    fun uniMathBelowRangeHoldsOnlyToken0() {
        // Current price far below the range: the position is
        // entirely in token0 — token1 is EXACTLY zero.
        val (a0, a1) = PositionsPolicy.UniV3Math.amounts(
            BigInteger("1000000000000000000"), sqrtPriceForTickApprox(-10000), 0, 200,
        )
        assertTrue(a0.signum() > 0)
        assertEquals(0, BigDecimal.ZERO.compareTo(a1))
    }

    @Test
    fun uniMathAboveRangeHoldsOnlyToken1() {
        val (a0, a1) = PositionsPolicy.UniV3Math.amounts(
            BigInteger("1000000000000000000"), sqrtPriceForTickApprox(10000), -200, 0,
        )
        assertEquals(0, BigDecimal.ZERO.compareTo(a0))
        assertTrue(a1.signum() > 0)
    }

    @Test
    fun uniMathCentredPositionIsNearSymmetric() {
        val liquidity = BigInteger("1000000000000000000")
        val (a0, a1) = PositionsPolicy.UniV3Math.amounts(liquidity, q96, -100, 100)
        assertTrue(a0.signum() > 0 && a1.signum() > 0)
        val ratio = a0.divide(a1, 6, java.math.RoundingMode.HALF_UP)
        assertTrue(
            "centred amounts should be within 1% of each other, ratio $ratio",
            ratio > BigDecimal("0.99") && ratio < BigDecimal("1.01"),
        )
    }

    @Test
    fun uniInRangeBounds() {
        assertTrue(PositionsPolicy.UniV3Math.inRange(-100, -100, 100))
        assertTrue(PositionsPolicy.UniV3Math.inRange(99, -100, 100))
        assertFalse(PositionsPolicy.UniV3Math.inRange(100, -100, 100))
        assertFalse(PositionsPolicy.UniV3Math.inRange(-101, -100, 100))
    }

    // ---------- VU7: the declutter texts + coverage chip ----------

    @Test
    fun countOnceNoticeKeepsTheVerbatimWording() {
        // The exact paragraph that stood on the G29 surface —
        // it now lives in the Coverage sheet, word for word.
        assertEquals(
            "stETH also appear as tokens in this wallet and are counted in the " +
                "Home token total. Here they are shown as staking positions; " +
                "the two views are never added together.",
            PositionsPolicy.countOnceNotice(listOf("stETH")),
        )
        assertEquals(
            "stETH, wstETH also appear as tokens in this wallet and are counted " +
                "in the Home token total. Here they are shown as staking " +
                "positions; the two views are never added together.",
            PositionsPolicy.countOnceNotice(listOf("stETH", "wstETH")),
        )
    }

    @Test
    fun lidoExplainerKeepsTheVerbatimWording() {
        assertEquals(
            "stETH grows in balance as staking rewards accrue; wstETH stays " +
                "fixed in count and grows in value per token instead.",
            PositionsPolicy.LIDO_EXPLAINER,
        )
    }

    @Test
    fun coverageChipNamesTheWorseState() {
        // A failed read outranks a partial total.
        assertEquals(
            PositionsPolicy.CoverageChip.INCOMPLETE,
            PositionsPolicy.coverageChip(anyFailed = true, partial = true),
        )
        assertEquals(
            PositionsPolicy.CoverageChip.INCOMPLETE,
            PositionsPolicy.coverageChip(anyFailed = true, partial = false),
        )
        assertEquals(
            PositionsPolicy.CoverageChip.PARTIAL,
            PositionsPolicy.coverageChip(anyFailed = false, partial = true),
        )
        assertEquals(
            PositionsPolicy.CoverageChip.COMPLETE,
            PositionsPolicy.coverageChip(anyFailed = false, partial = false),
        )
    }

    @Test
    fun coverageChipLabels() {
        // DU-7: the chip's surface word is the glossary's
        // "What's included"; the state suffixes are VU7's,
        // unchanged — a worse state still names itself.
        assertEquals(
            "What's included",
            PositionsPolicy.coverageChipLabel(PositionsPolicy.CoverageChip.COMPLETE),
        )
        assertEquals(
            // FIX-ALL BH-S04: state in words, not amber alone.
            "What's included · some unpriced",
            PositionsPolicy.coverageChipLabel(PositionsPolicy.CoverageChip.PARTIAL),
        )
        assertEquals(
            "What's included · couldn't check all",
            PositionsPolicy.coverageChipLabel(PositionsPolicy.CoverageChip.INCOMPLETE),
        )
    }
}
