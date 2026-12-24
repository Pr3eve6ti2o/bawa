package com.bawa.wallet.positions

import java.math.BigDecimal
import java.math.BigInteger

/**
 * DS-6 (mapping S16): the health gauge's shape — Magic UI's
 * Animated Circular Progress Bar + COSS's Meter (a scalar
 * within a known range), translated beside the Aave health
 * line. The gauge is SHAPE ONLY: the band is
 * [PositionsPolicy.healthBand]'s, judged on the same raw
 * on-chain value, and the worded line beside the gauge stays
 * the meaning (PR-4's rule — colour is never the only signal).
 * This policy adds no second health calculation and no second
 * wording; it maps the one raw factor onto the meter's range.
 *
 * The meter's range is 1.0 → 2.0: 1.0 is the liquidation
 * threshold (the factor's floor of meaning — at or below it
 * the arc is empty), 2.0 is twice the threshold, comfortably
 * past the 1.2 NEAR boundary the band system uses. The
 * fraction is computed in BigDecimal from the raw value, so
 * the arc can never sit on the far side of a band edge the
 * words deny.
 *
 * NO_DEBT earns no gauge: with no debt the contract's factor
 * is the uint256 maximum, which must never be rendered as a
 * number — or as a shape derived from one.
 */
object HealthGaugePolicy {

    /** One drawable gauge: the arc's 0..1 sweep and the band it must be tinted by. */
    data class Gauge(val fraction: Float, val band: PositionsPolicy.HealthBand)

    private val RANGE_LOW = BigDecimal.ONE
    private val RANGE_SPAN = BigDecimal.ONE // 2.0 − 1.0

    fun gauge(healthFactorRaw: BigInteger, hasDebt: Boolean): Gauge? {
        val band = PositionsPolicy.healthBand(healthFactorRaw, hasDebt)
        if (band == PositionsPolicy.HealthBand.NO_DEBT) return null
        val scaled = BigDecimal(healthFactorRaw).divide(BigDecimal(BigInteger.TEN.pow(18)))
        val fraction = scaled.subtract(RANGE_LOW).divide(RANGE_SPAN)
            .coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
        return Gauge(fraction = fraction.toFloat(), band = band)
    }
}
