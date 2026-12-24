package com.bawa.wallet.nonevm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.math.BigDecimal

/**
 * S8: the Binance 24hr-ticker parse — fixture is the real shape
 * of `GET /api/v3/ticker/24hr?symbols=[...]` (percent values are
 * strings). An entry whose percent does not parse contributes
 * nothing.
 */
class SpotPricesChangeTest {
    @Test
    fun parsesBatchedSymbolChanges() {
        val text = javaClass.classLoader!!.getResource("binance-ticker-24hr.json")!!.readText()
        val root = Json.parseToJsonElement(text).jsonArray
        val changes = SpotPrices.parseChanges24h(root)
        assertEquals(0, BigDecimal("-1.842").compareTo(changes["BTCUSDT"]))
        assertEquals(0, BigDecimal("4.215").compareTo(changes["SOLUSDT"]))
        // The ETHUSDT entry's percent is not a number — no figure.
        assertFalse(changes.containsKey("ETHUSDT"))
        assertEquals(2, changes.size)
    }
}
