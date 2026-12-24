package com.bawa.wallet.fx

import com.bawa.wallet.ui.FiatCurrency
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * S2: the FX response parse — fixture is the real shape of
 * https://open.er-api.com/v6/latest/USD (trimmed rate table).
 * A currency with a missing, zero, negative or non-numeric rate
 * gets NO entry: the display fallback shows USD rather than a
 * wrong conversion.
 */
class FxRateServiceTest {

    private fun fixture(name: String): JsonObject {
        val text = javaClass.getResourceAsStream("/$name")!!.bufferedReader().readText()
        return Json.parseToJsonElement(text).jsonObject
    }

    private fun parse(json: String): Map<FiatCurrency, BigDecimal> =
        FxRateService.parseRates(Json.parseToJsonElement(json).jsonObject)

    @Test
    fun parsesTheSupportedCurrenciesFromARealShapeResponse() {
        val rates = FxRateService.parseRates(fixture("fx-rates-usd.json"))
        assertEquals(0, BigDecimal.ONE.compareTo(rates[FiatCurrency.USD]))
        assertEquals(0, BigDecimal("0.92").compareTo(rates[FiatCurrency.EUR]))
        assertEquals(0, BigDecimal("0.79").compareTo(rates[FiatCurrency.GBP]))
        assertEquals(0, BigDecimal("83.25").compareTo(rates[FiatCurrency.INR]))
        // BH-712: JPY/AED now supported and parsed too.
        assertEquals(6, rates.size)
    }

    @Test
    fun errorPayloadYieldsNoRates() {
        val rates = parse("""{"result":"error","error-type":"invalid-key"}""")
        assertTrue(rates.isEmpty())
    }

    @Test
    fun missingRatesObjectYieldsNoRates() {
        val rates = parse("""{"result":"success","base_code":"USD"}""")
        assertTrue(rates.isEmpty())
    }

    @Test
    fun brokenRatesAreOmittedNotZeroed() {
        val rates = parse(
            """{"result":"success","rates":{"USD":1,"EUR":0,"GBP":-0.79,"INR":"soon"}}""",
        )
        assertEquals(setOf(FiatCurrency.USD), rates.keys)
    }

    // DEEP-FIX (DL-141): a payload declaring a non-USD base
    // must never be read as USD rates; an absent base_code is
    // accepted (legacy payloads — see brokenRatesAreOmittedNotZeroed,
    // which carries none and still parses).
    @Test
    fun nonUsdBaseCodeYieldsNoRates() {
        val rates = parse(
            """{"result":"success","base_code":"EUR","rates":{"USD":1.09,"EUR":1,"GBP":0.86}}""",
        )
        assertTrue(rates.isEmpty())
    }

    @Test
    fun missingCurrencyIsOmitted() {
        val rates = parse("""{"result":"success","rates":{"USD":1,"EUR":0.92}}""")
        assertEquals(setOf(FiatCurrency.USD, FiatCurrency.EUR), rates.keys)
    }
}
