package com.bawa.wallet.positions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * DS-6 (mapping S16): the health gauge's band mapping. Under
 * test: NO_DEBT earns no gauge (the uint256-max factor is
 * never rendered, as number or shape); the band is
 * PositionsPolicy.healthBand's own verdict on the raw value;
 * the fraction maps the same raw factor over the meter's
 * 1.0 → 2.0 range and can never cross a band edge the words
 * deny (at 1.2 the fraction is exactly the NEAR boundary's,
 * judged ABOVE by the band; just below it, the fraction
 * stays below).
 */
class HealthGaugePolicyTest {

    private fun raw(scaled: String): BigInteger =
        BigInteger(scaled.replace(".", "")).multiply(
            BigInteger.TEN.pow(18 - (scaled.substringAfter(".", "").length)),
        )

    @Test
    fun noDebtEarnsNoGauge() {
        assertNull(HealthGaugePolicy.gauge(BigInteger.TWO.pow(256).subtract(BigInteger.ONE), hasDebt = false))
        assertNull(HealthGaugePolicy.gauge(raw("1.83"), hasDebt = false))
    }

    @Test
    fun belowLiquidationIsAnEmptyArc() {
        val gauge = HealthGaugePolicy.gauge(raw("0.99"), hasDebt = true)!!
        assertEquals(PositionsPolicy.HealthBand.BELOW, gauge.band)
        assertEquals(0f, gauge.fraction, 0.0001f)
    }

    @Test
    fun atLiquidationIsNearWithAnEmptyArc() {
        val gauge = HealthGaugePolicy.gauge(raw("1.0"), hasDebt = true)!!
        assertEquals(PositionsPolicy.HealthBand.NEAR, gauge.band)
        assertEquals(0f, gauge.fraction, 0.0001f)
    }

    @Test
    fun nearBandMapsInsideTheRange() {
        val gauge = HealthGaugePolicy.gauge(raw("1.1"), hasDebt = true)!!
        assertEquals(PositionsPolicy.HealthBand.NEAR, gauge.band)
        assertEquals(0.1f, gauge.fraction, 0.0001f)
    }

    @Test
    fun theNearBoundaryIsAboveAtExactlyItsFraction() {
        val gauge = HealthGaugePolicy.gauge(raw("1.2"), hasDebt = true)!!
        assertEquals(PositionsPolicy.HealthBand.ABOVE, gauge.band)
        assertEquals(0.2f, gauge.fraction, 0.0001f)
    }

    @Test
    fun belowTheBoundaryTheFractionStaysBelow() {
        val gauge = HealthGaugePolicy.gauge(raw("1.19"), hasDebt = true)!!
        assertEquals(PositionsPolicy.HealthBand.NEAR, gauge.band)
        assertEquals(0.19f, gauge.fraction, 0.0001f)
        assertTrue(gauge.fraction < 0.2f)
    }

    @Test
    fun highFactorsClampAtFull() {
        val gauge = HealthGaugePolicy.gauge(raw("3.5"), hasDebt = true)!!
        assertEquals(PositionsPolicy.HealthBand.ABOVE, gauge.band)
        assertEquals(1f, gauge.fraction, 0.0001f)
        val typical = HealthGaugePolicy.gauge(raw("1.83"), hasDebt = true)!!
        assertEquals(0.83f, typical.fraction, 0.0001f)
    }
}
