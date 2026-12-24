package com.bawa.wallet.market

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Mega token-chart: pump.fun bonding-curve facts, read
 * on-chain (the ground truth the pump.fun platform itself
 * charts). The curve account is the PDA
 * ["bonding-curve", mint] under the pump program — the
 * same address GeckoTerminal indexes as the pool (live-
 * verified 19 Dec 2026: derived PDA == GT pool address,
 * owner == pump program, discriminator 17b7f83760d8ac60).
 *
 * Layout (Anchor): 8-byte discriminator, then u64 LE
 * virtualTokenReserves, virtualSolReserves,
 * realTokenReserves, realSolReserves, tokenTotalSupply,
 * then a complete flag. Display facts only: graduation
 * progress and the curve's SOL price. Nothing here signs
 * or trades; a graduated/absent curve renders nothing.
 */
object PumpCurvePolicy {

    const val PROGRAM_ID: String =
        "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P"

    /** Tokens sold along the curve before graduation (raw, 6dp). */
    const val GRADUATION_TOKEN_RAW: Long = 793_100_000_000_000L

    private val DISCRIMINATOR = byteArrayOf(
        0x17, 0xb7.toByte(), 0xf8.toByte(), 0x37,
        0x60, 0xd8.toByte(), 0xac.toByte(), 0x60,
    )

    data class Curve(
        val virtualTokenRaw: Long,
        val virtualSolLamports: Long,
        val realTokenRaw: Long,
        val complete: Boolean,
    ) {
        /** Graduation progress 0..1 from real reserves. */
        val progress: BigDecimal
            get() {
                val sold = GRADUATION_TOKEN_RAW - realTokenRaw
                return BigDecimal(sold.coerceIn(0L, GRADUATION_TOKEN_RAW))
                    .divide(
                        BigDecimal(GRADUATION_TOKEN_RAW),
                        MathContext(6, RoundingMode.HALF_UP),
                    )
            }

        /** Curve price in SOL per whole token (6dp mint). */
        val priceSol: BigDecimal?
            get() {
                if (virtualTokenRaw <= 0L || virtualSolLamports <= 0L) {
                    return null
                }
                return BigDecimal(virtualSolLamports)
                    .movePointLeft(9)
                    .divide(
                        BigDecimal(virtualTokenRaw).movePointLeft(6),
                        MathContext(18, RoundingMode.HALF_UP),
                    )
            }
    }

    /** Decode curve account data; null on any shape mismatch. */
    fun decode(data: ByteArray?): Curve? {
        if (data == null || data.size < 49) return null
        if (!data.copyOfRange(0, 8).contentEquals(DISCRIMINATOR)) {
            return null
        }
        fun u64(offset: Int): Long {
            var value = 0L
            for (i in 7 downTo 0) {
                value = (value shl 8) or (data[offset + i].toLong() and 0xff)
            }
            return value
        }
        val curve = Curve(
            virtualTokenRaw = u64(8),
            virtualSolLamports = u64(16),
            realTokenRaw = u64(24),
            complete = data[48].toInt() != 0,
        )
        if (curve.virtualTokenRaw <= 0L ||
            curve.realTokenRaw < 0L ||
            curve.realTokenRaw > GRADUATION_TOKEN_RAW * 2
        ) {
            return null
        }
        return curve
    }

    /** Progress as a whole percent for display ("42%"). */
    fun progressPercent(curve: Curve): Int =
        curve.progress.movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP).toInt().coerceIn(0, 100)
}
