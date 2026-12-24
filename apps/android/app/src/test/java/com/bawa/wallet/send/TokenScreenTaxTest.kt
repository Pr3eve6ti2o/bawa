package com.bawa.wallet.send

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AUD-030: the tax escalation in TokenScreen.evaluate must be
 * symmetric — a confiscatory buy tax is DANGER, exactly as a
 * confiscatory sell tax is (the swap path runs this screen,
 * and there the buy tax is the operative risk).
 */
class TokenScreenTaxTest {

    private fun entry(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun confiscatoryBuyTaxIsDanger() {
        val result = TokenScreen.evaluate(entry("""{"buy_tax":"0.9","sell_tax":"0.0"}"""))
        assertEquals(ScreenLevel.DANGER, result.level)
    }

    @Test
    fun confiscatorySellTaxIsDanger() {
        val result = TokenScreen.evaluate(entry("""{"buy_tax":"0.0","sell_tax":"0.9"}"""))
        assertEquals(ScreenLevel.DANGER, result.level)
    }

    @Test
    fun moderateBuyTaxStaysCaution() {
        val result = TokenScreen.evaluate(entry("""{"buy_tax":"0.2","sell_tax":"0.0"}"""))
        assertEquals(ScreenLevel.CAUTION, result.level)
    }

    @Test
    fun taxFlagRoundsInsteadOfTruncating() {
        // DL-173: a 10.9% buy tax displayed "buy 10%" — the
        // flag text truncated. It rounds half-up now, and the
        // threshold comparison is exact-decimal.
        val result = TokenScreen.evaluate(entry("""{"buy_tax":"0.109","sell_tax":"0.0"}"""))
        assertEquals(ScreenLevel.CAUTION, result.level)
        assertTrue(result.flags.any { it.contains("buy 11%") })
        // Exactly at the boundary in decimal: 0.10 flags.
        val boundary = TokenScreen.evaluate(entry("""{"buy_tax":"0.10","sell_tax":"0.0"}"""))
        assertEquals(ScreenLevel.CAUTION, boundary.level)
        // Just under it does not.
        val under = TokenScreen.evaluate(entry("""{"buy_tax":"0.0999","sell_tax":"0.0"}"""))
        assertEquals(ScreenLevel.SAFE, under.level)
    }

    @Test
    fun lowTaxesStaySafe() {
        val result = TokenScreen.evaluate(entry("""{"buy_tax":"0.01","sell_tax":"0.01"}"""))
        assertEquals(ScreenLevel.SAFE, result.level)
    }
}
