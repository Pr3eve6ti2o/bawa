package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * AUD-001 + AUD-016 (2026-12 re-audit): the non-EVM refresh's
 * publish-boundary rules.
 *
 * AUD-001: a refresh may publish (rows + the snapshot write
 * that follows) only for the account it launched for — an
 * account switch mid-refresh discards it.
 *
 * AUD-016: a failed native balance read never publishes a
 * fabricated zero — it keeps the previous entry for the same
 * address, or publishes an explicitly unknown balance.
 */
class NonEvmRefreshPolicyTest {

    private val addrA = "0xAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    private val addrB = "0xBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"

    // ---- AUD-001: the owner guard ----

    @Test
    fun `same account may publish`() {
        assertTrue(
            NonEvmRefreshPolicy.mayPublish(addrA, 0, addrA, 0),
        )
    }

    @Test
    fun `a switched address may not publish`() {
        assertFalse(
            NonEvmRefreshPolicy.mayPublish(addrA, 0, addrB, 0),
        )
    }

    @Test
    fun `a switched account index may not publish`() {
        // Same EVM address cannot recur at another index, but
        // the guard checks both halves: an index move with a
        // not-yet-updated address is still a different owner.
        assertFalse(
            NonEvmRefreshPolicy.mayPublish(addrA, 0, addrA, 1),
        )
    }

    @Test
    fun `an unset address at launch stays unset-guarded`() {
        assertTrue(
            NonEvmRefreshPolicy.mayPublish(null, 0, null, 0),
        )
        assertFalse(
            NonEvmRefreshPolicy.mayPublish(null, 0, addrA, 0),
        )
    }

    // ---- AUD-016: the failed-read entry rule ----

    private fun entry(
        balanceRaw: BigInteger?,
        previous: WalletViewModel.NonEvmUi? = null,
        address: String = "bc1qexample",
        usdPrice: BigDecimal? = BigDecimal("50000"),
        usdValue: BigDecimal? = null,
    ) = NonEvmRefreshPolicy.nativeEntry(
        previous = previous,
        kind = "BTC", name = "Bitcoin", symbol = "BTC",
        address = address, balanceRaw = balanceRaw, decimals = 8,
        usdPrice = usdPrice, usdValue = usdValue, changeH24 = null,
    )

    @Test
    fun `a landed read publishes a fresh known entry`() {
        val e = entry(
            balanceRaw = BigInteger("150000000"),
            usdValue = BigDecimal("75000"),
        )
        assertTrue(e.balanceKnown)
        assertEquals(BigInteger("150000000"), e.balanceRaw)
        assertEquals(BigDecimal("75000"), e.usdValue)
    }

    @Test
    fun `a real zero balance is known, not unknown`() {
        // A landed read of zero is a true zero — the unknown
        // state is only for reads that never landed.
        val e = entry(balanceRaw = BigInteger.ZERO, usdValue = BigDecimal.ZERO)
        assertTrue(e.balanceKnown)
        assertEquals(BigInteger.ZERO, e.balanceRaw)
    }

    @Test
    fun `a failed read keeps the previous entry for the same address`() {
        val previous = entry(
            balanceRaw = BigInteger("25000000"),
            usdValue = BigDecimal("12500"),
        )
        val e = entry(balanceRaw = null, previous = previous)
        assertSame(previous, e)
        assertTrue(e.balanceKnown)
        assertEquals(BigInteger("25000000"), e.balanceRaw)
    }

    @Test
    fun `a failed read without a previous entry is explicitly unknown`() {
        val e = entry(balanceRaw = null, previous = null)
        assertFalse(e.balanceKnown)
        // The placeholder figure is zero but must never be
        // rendered as one; the value side carries no figure at
        // all (a failed read contributes nothing to totals).
        assertNull(e.usdValue)
    }

    @Test
    fun `a failed read never adopts another address's entry`() {
        val other = entry(
            balanceRaw = BigInteger("999"),
            address = "bc1qother",
            usdValue = BigDecimal("1"),
        )
        val e = entry(balanceRaw = null, previous = other, address = "bc1qmine")
        assertFalse(e.balanceKnown)
        assertEquals("bc1qmine", e.address)
    }
}
