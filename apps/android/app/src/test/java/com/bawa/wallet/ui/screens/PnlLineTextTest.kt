package com.bawa.wallet.ui.screens

import com.bawa.wallet.data.PortfolioSnapshotPolicy.Figure
import com.bawa.wallet.data.PortfolioSnapshotPolicy.Window
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.FiatDisplay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.TimeZone

/**
 * U8: the hero P&L line's pure text paths — the signed figure
 * (S2 conversion included) and the honest window label. Dates
 * are pinned in UTC so the weekday/date expectations are exact.
 */
class PnlLineTextTest {

    private var originalTz: TimeZone? = null

    @Before
    fun pinUtc() {
        originalTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreTz() {
        originalTz?.let { TimeZone.setDefault(it) }
    }

    @Test
    fun positiveFigureWithPercent() {
        val text = pnlFigureText(
            Figure(BigDecimal("130.49"), BigDecimal("6.5245")),
            FiatDisplay.USD_ONLY,
        )
        assertEquals("+$130.49 (+6.52%)", text)
    }

    @Test
    fun negativeFigureWithPercent() {
        val text = pnlFigureText(
            Figure(BigDecimal("-5.00"), BigDecimal("-0.5000")),
            FiatDisplay.USD_ONLY,
        )
        assertEquals("-$5.00 (-0.50%)", text)
    }

    @Test
    fun zeroBaselineFigureHasNoPercent() {
        val text = pnlFigureText(
            Figure(BigDecimal("10.00"), null),
            FiatDisplay.USD_ONLY,
        )
        assertEquals("+$10.00", text)
    }

    @Test
    fun figureConvertsThroughTheDisplayRate() {
        // S2: the absolute is a USD figure converted at render —
        // 130.49 USD at 0.9 -> EUR 117.44.
        val text = pnlFigureText(
            Figure(BigDecimal("130.49"), BigDecimal("6.5245")),
            FiatDisplay(FiatCurrency.EUR, BigDecimal("0.9")),
        )
        assertEquals("+€117.44 (+6.52%)", text)
    }

    @Test
    fun windowTexts() {
        // 2023-11-14T12:00:00Z was a Tuesday.
        val tuesdayNoonUtc = 1699963200000L
        assertEquals("24h", pnlWindowText(Window.LAST_24H, tuesdayNoonUtc))
        assertEquals("since Tuesday", pnlWindowText(Window.SINCE_WEEKDAY, tuesdayNoonUtc))
        assertEquals("since 14 Nov", pnlWindowText(Window.SINCE_DATE, tuesdayNoonUtc))
    }
}
