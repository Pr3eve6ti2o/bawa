package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.prices.PriceService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Price resilience (15 Dec 2026): a failed or partial
 * price refresh must never blank figures already on
 * screen — fresh over cached over previous, per figure.
 */
class PricePublishPolicyTest {

    private fun ethRow(
        price: String?,
        change: String? = null,
        icon: String? = null,
    ) = AssetRow(
        chain = Chain.ETHEREUM,
        token = null,
        symbol = "ETH",
        name = "Ethereum",
        contract = null,
        rawBalance = BigInteger.TEN.pow(18),
        decimals = 18,
        usdPrice = price?.let { BigDecimal(it) },
        usdValue = price?.let { BigDecimal(it) },
        changeH24 = change?.let { BigDecimal(it) },
        sparkSeries = change?.let { listOf(BigDecimal("0.9"), BigDecimal.ONE) },
        iconUrl = icon,
    )

    @Test
    fun freshWinsOverCachedWinsOverPrevious() {
        val key = 1L to PriceService.NATIVE_KEY
        val merged = PricePublishPolicy.mergedPrices(
            cached = mapOf(key to BigDecimal("2900")),
            fresh = mapOf(key to BigDecimal("3000")),
            previous = listOf(ethRow("2800")),
        )
        assertEquals(0, BigDecimal("3000").compareTo(merged[key]))

        val cachedOnly = PricePublishPolicy.mergedPrices(
            cached = mapOf(key to BigDecimal("2900")),
            fresh = emptyMap(),
            previous = listOf(ethRow("2800")),
        )
        assertEquals(0, BigDecimal("2900").compareTo(cachedOnly[key]))
    }

    @Test
    fun failedRefreshKeepsPreviousFiguresStanding() {
        val previous = listOf(ethRow("3000", change = "2.34", icon = "https://img.example/eth.png"))
        val rows = listOf(ethRow(null))
        // Total fetch failure: no fresh, no cached.
        val merged = PricePublishPolicy.mergedPrices(emptyMap(), emptyMap(), previous)
        val valued = PricePublishPolicy.valuedRows(
            rows, merged, emptyMap(), emptyMap(), emptyMap(), previous,
        )
        assertEquals(0, BigDecimal("3000").compareTo(valued[0].usdPrice))
        assertEquals(0, BigDecimal("3000").compareTo(valued[0].usdValue))
        assertEquals(0, BigDecimal("2.34").compareTo(valued[0].changeH24))
        assertEquals(2, valued[0].sparkSeries!!.size)
        assertEquals("https://img.example/eth.png", valued[0].iconUrl)
    }

    @Test
    fun rebuildCarryOverNeverBlanksOnScreenPrice() {
        // RECHECK2 RC-1: balance rebuild rows are unpriced;
        // publishing them raw erased the price on screen.
        val previous = listOf(ethRow("3000", change = "2.34", icon = "https://img.example/eth.png"))
        val rebuilt = listOf(ethRow(null))
        val carried = PricePublishPolicy.carryOver(rebuilt, previous)
        assertEquals(0, BigDecimal("3000").compareTo(carried[0].usdPrice))
        assertEquals(0, BigDecimal("3000").compareTo(carried[0].usdValue))
        assertEquals(0, BigDecimal("2.34").compareTo(carried[0].changeH24))
        assertEquals("https://img.example/eth.png", carried[0].iconUrl)
    }

    @Test
    fun neverPricedRowStaysHonestlyBlank() {
        val rows = listOf(ethRow(null))
        val valued = PricePublishPolicy.valuedRows(
            rows, emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyList(),
        )
        assertNull(valued[0].usdPrice)
        assertNull(valued[0].usdValue)
        assertNull(valued[0].changeH24)
    }
}
