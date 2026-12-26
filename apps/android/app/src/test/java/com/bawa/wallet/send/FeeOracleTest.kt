package com.bawa.wallet.send

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/** AUD-064: malformed feeHistory shapes fail by name, not by accident. */
class FeeOracleTest {

    private fun history(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun emptyBaseFeeArrayThrowsADescriptiveError() {
        try {
            FeeOracle.quoteFromHistory(
                history("""{"baseFeePerGas":[],"reward":[]}"""),
                FeeTier.NORMAL,
            )
            fail("an empty baseFeePerGas must be refused")
        } catch (expected: IllegalArgumentException) {
            assertEquals("feeHistory baseFeePerGas is empty", expected.message)
        }
    }

    @Test
    fun qa2TierOrderingRegression_singleColumnReply() {
        // QA2-001, the register's own sample: base fee 0.13 Gwei
        // with the pre-fix single-column (p50-only) reply, whose
        // mean was 0.13 Gwei. The raw per-tier reads priced Slow
        // at max 0.33 / priority 0.13 and Standard at max 0.26 /
        // priority 0 — Slow dearer than Standard. The one-sample
        // path must never print that inversion.
        val gwei = BigInteger.valueOf(1_000_000_000)
        val base = gwei.multiply(BigInteger.valueOf(13)).divide(BigInteger.valueOf(100))
        val history = history(
            """{"baseFeePerGas":["0x${base.toString(16)}"],""" +
                """"reward":[["0x${base.toString(16)}"]]}""",
        )
        val quotes = FeeOracle.quotesFromHistory(history)
        val slow = quotes.getValue(FeeTier.SLOW)
        val normal = quotes.getValue(FeeTier.NORMAL)
        val fast = quotes.getValue(FeeTier.FAST)
        assertTierOrdering(slow, normal, fast)
        // The well-formed part of the sample survives untouched:
        // every tier's priority is the one sampled column's mean.
        assertEquals(base, slow.maxPriorityFeePerGas)
        assertEquals(base, normal.maxPriorityFeePerGas)
        assertEquals(base, fast.maxPriorityFeePerGas)
    }

    @Test
    fun qa2TierOrderingProperty_overGeneratedHistories() {
        // QA2-001 property pin: for ANY history shape — ragged
        // reward rows, missing columns, empty rewards, zero or
        // huge base fees — the one-sample quotes satisfy
        // Slow ≤ Standard ≤ Fast on max fee AND on priority fee.
        val random = kotlin.random.Random(20261208)
        repeat(400) { iteration ->
            val baseFee = when (random.nextInt(4)) {
                0 -> BigInteger.ZERO
                1 -> BigInteger.valueOf(random.nextLong(0, 1_000_000_000))
                2 -> BigInteger.valueOf(random.nextLong(0, 500_000_000_000))
                else -> BigInteger.valueOf(random.nextLong(0, Long.MAX_VALUE / 4))
            }
            val rowCount = random.nextInt(0, 5)
            val rows = (0 until rowCount).map {
                val cols = random.nextInt(0, 4)
                (0 until cols).map {
                    BigInteger.valueOf(random.nextLong(0, 2_000_000_000))
                }
            }
            val baseHex = "0x${baseFee.toString(16)}"
            val baseArray = (0..random.nextInt(1, 3)).joinToString(",") { "\"$baseHex\"" }
            val rewardJson = rows.joinToString(",") { row ->
                row.joinToString(",", "[", "]") { "\"0x${it.toString(16)}\"" }
            }
            val history = history(
                """{"baseFeePerGas":[$baseArray],"reward":[$rewardJson]}""",
            )
            val quotes = FeeOracle.quotesFromHistory(history)
            try {
                assertTierOrdering(
                    quotes.getValue(FeeTier.SLOW),
                    quotes.getValue(FeeTier.NORMAL),
                    quotes.getValue(FeeTier.FAST),
                )
            } catch (failure: AssertionError) {
                throw AssertionError("iteration $iteration: ${failure.message}")
            }
        }
    }

    private fun assertTierOrdering(slow: FeeQuote, normal: FeeQuote, fast: FeeQuote) {
        assertTrue(
            "priority must order Slow ≤ Standard ≤ Fast " +
                "(${slow.maxPriorityFeePerGas} ≤ ${normal.maxPriorityFeePerGas} " +
                "≤ ${fast.maxPriorityFeePerGas})",
            slow.maxPriorityFeePerGas <= normal.maxPriorityFeePerGas &&
                normal.maxPriorityFeePerGas <= fast.maxPriorityFeePerGas,
        )
        assertTrue(
            "max fee must order Slow ≤ Standard ≤ Fast " +
                "(${slow.maxFeePerGas} ≤ ${normal.maxFeePerGas} ≤ ${fast.maxFeePerGas})",
            slow.maxFeePerGas <= normal.maxFeePerGas &&
                normal.maxFeePerGas <= fast.maxFeePerGas,
        )
    }

    @Test
    fun rewardRowsShorterThanThePercentileGiveZeroPriority() {
        // FAST reads percentile index 2; the single row has
        // only index 0 — no samples means ZERO priority, not
        // a division by zero.
        val quote = FeeOracle.quoteFromHistory(
            history("""{"baseFeePerGas":["0x10"],"reward":[["0x1"]]}"""),
            FeeTier.FAST,
        )
        assertEquals(BigInteger.ZERO, quote.maxPriorityFeePerGas)
        assertEquals(BigInteger.valueOf(16), quote.baseFeePerGas)
    }

    @Test
    fun a037FeeCeilingCapsImplausibleRpcFees() {
        // 50,000 gwei base fee: every tier caps at 1,000 gwei.
        val huge = BigInteger.valueOf(50_000_000_000_000L)
        val history = history(
            "{\"baseFeePerGas\":[\"0x" + huge.toString(16) + "\"]," +
                "\"reward\":[[\"0x1\",\"0x1\",\"0x1\"]]}",
        )
        for (tier in FeeTier.entries) {
            val quote = FeeOracle.quoteFromHistory(history, tier)
            assertTrue(quote.maxFeePerGas <= FeeOracle.MAX_FEE_PER_GAS_WEI)
            assertTrue(quote.maxPriorityFeePerGas <= quote.maxFeePerGas)
        }
    }
}
