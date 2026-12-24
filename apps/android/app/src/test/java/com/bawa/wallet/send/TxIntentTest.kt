package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.math.BigInteger

/** DEEP-FIX (DL-170): the TxIntent equals/hashCode contract. */
class TxIntentTest {

    private fun intent(from: String, to: String, nonce: Long = 7) = TxIntent(
        chainId = 1,
        from = from,
        to = to,
        value = BigInteger.TEN,
        data = byteArrayOf(1, 2, 3),
        nonce = BigInteger.valueOf(nonce),
        gasLimit = BigInteger.valueOf(21_000),
        maxPriorityFeePerGas = BigInteger.ONE,
        maxFeePerGas = BigInteger.TWO,
    )

    @Test
    fun equalIntentsWithDifferentAddressCaseHashEqually() {
        val a = intent("0xAbC0000000000000000000000000000000000001", "0xDeF0000000000000000000000000000000000002")
        val b = intent("0xabc0000000000000000000000000000000000001", "0xdef0000000000000000000000000000000000002")
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals(1, hashSetOf(a, b).size)
    }

    @Test
    fun differentNonceHashesDifferentlyAndIsNotEqual() {
        val a = intent("0xabc0000000000000000000000000000000000001", "0xdef0000000000000000000000000000000000002")
        val b = intent("0xabc0000000000000000000000000000000000001", "0xdef0000000000000000000000000000000000002", nonce = 8)
        assertNotEquals(a, b)
        assertNotEquals(a.hashCode(), b.hashCode())
    }
}
