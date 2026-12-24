package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigInteger

/** B14: gas-aware MAX math (Rainbow pattern) — pure function, pinned cases. */
class SendMathTest {

    private val gwei = BigInteger.valueOf(1_000_000_000)

    @Test
    fun maxSubtractsWorstCaseFee() {
        // 1 ETH balance, 21,000 gas at 20 gwei max fee -> fee = 0.00042 ETH.
        val balance = BigInteger("1000000000000000000")
        val max = SendService.maxSendable(balance, BigInteger.valueOf(21_000), gwei * BigInteger.valueOf(20))
        assertEquals(BigInteger("999580000000000000"), max)
    }

    @Test
    fun maxFloorsAtZeroWhenFeeExceedsBalance() {
        val balance = BigInteger("1000")
        val max = SendService.maxSendable(balance, BigInteger.valueOf(21_000), gwei * BigInteger.valueOf(20))
        assertEquals(BigInteger.ZERO, max)
    }

    @Test
    fun maxEqualsBalanceWhenFeeIsZero() {
        val balance = BigInteger("12345")
        val max = SendService.maxSendable(balance, BigInteger.valueOf(21_000), BigInteger.ZERO)
        assertEquals(balance, max)
    }

    // ---- AUD-063 (UI2-3): MAX after the L1 data fee ----

    @Test
    fun maxAfterL1SubtractsAKnownFee() {
        val gasOnly = BigInteger("999580000000000000")
        val l1 = BigInteger("3000000000000")
        assertEquals(
            BigInteger("999577000000000000"),
            SendService.maxSendableAfterL1(gasOnly, l1),
        )
    }

    @Test
    fun maxAfterL1WithKnownZeroFeeIsUntouched() {
        val gasOnly = BigInteger("999580000000000000")
        assertEquals(gasOnly, SendService.maxSendableAfterL1(gasOnly, BigInteger.ZERO))
    }

    @Test
    fun maxAfterL1FloorsAtZeroWhenFeeExceedsTheMaximum() {
        assertEquals(
            BigInteger.ZERO,
            SendService.maxSendableAfterL1(BigInteger("1000"), BigInteger("2000")),
        )
    }

    @Test
    fun maxAfterL1WithUnknownFeeStatesNoMaximum() {
        // The AUD-063 core case: an unpriced L1 fee must not be
        // treated as zero — the result is "no truthful maximum
        // exists", and maxSendableNative refuses on it.
        assertNull(SendService.maxSendableAfterL1(BigInteger("1000"), null))
    }
}
