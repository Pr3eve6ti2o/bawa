package com.bawa.wallet.ui

import com.bawa.wallet.accounting.CoverageState
import com.bawa.wallet.accounting.PoolReport
import java.math.BigInteger

/**
 * G30: the token page's cost-basis wording (design §6 — the strings are the
 * design's, verbatim; this policy only SELECTS among them and computes the
 * floored known-fraction the PARTIAL line names).
 *
 * The attachment rule (§6, absolute): a PnL figure never renders without
 * its coverage state in the same visual unit. This policy is the single
 * place the pairing is decided — a state that produces no figure produces
 * a sentence instead (NONE), and a chain with no history source produces
 * its own stated sentence (NO_SOURCE), never an absence.
 */
object CostBasisWording {

    /** What the position card's PnL block renders for one pool report. */
    data class Block(
        /** True when a gain figure may render (always WITH label+detail). */
        val showFigure: Boolean,
        val label: String?,
        val detail: String?,
        /** Set for NONE / NO_SOURCE: a sentence in the figure's place. */
        val sentence: String?,
    )

    /** The known fraction of the holding, by quantity, floored (§6: never
     *  rounded up — the G29 floor discipline). */
    fun knownPercent(report: PoolReport): Int {
        if (report.balanceRaw.signum() <= 0) return 0
        // AUD-088: knownQty can exceed the balance (lots
        // recorded against a balance that later dropped) —
        // the raw quotient rendered "137% of this holding".
        // A known fraction is by construction within 0..100.
        return (report.knownQtyRaw * BigInteger.valueOf(100L) / report.balanceRaw)
            .toInt().coerceIn(0, 100)
    }

    fun blockFor(report: PoolReport): Block = when (report.unrealisedCoverage) {
        CoverageState.FULL -> Block(
            showFigure = true,
            label = "Cost basis",
            detail = "From every recorded transaction for this asset on this device.",
            sentence = null,
        )
        CoverageState.FULL_ESTIMATED -> Block(
            showFigure = true,
            label = "Cost basis",
            detail = "Some purchase prices are daily price estimates — this wallet didn't record those transactions itself.",
            sentence = null,
        )
        CoverageState.PARTIAL -> Block(
            showFigure = true,
            label = "Cost basis",
            detail = "Gain is shown only for the ${knownPercent(report)}% of this holding whose purchase price is known. " +
                "The rest arrived without a recorded price — deposits from elsewhere, or history from before this wallet could see it.",
            sentence = null,
        )
        CoverageState.NONE -> Block(
            showFigure = false,
            label = null,
            detail = null,
            sentence = "Cost basis isn't known for this asset yet — it builds from transactions this wallet records, and from history it can read.",
        )
        CoverageState.NO_SOURCE -> Block(
            showFigure = false,
            label = null,
            detail = null,
            sentence = "This network's history can't be read by this wallet, so cost basis isn't tracked for it.",
        )
    }
}
