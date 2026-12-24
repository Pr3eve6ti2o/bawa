package com.bawa.wallet.data

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * U8: portfolio P&L from the app's own snapshots — the pure policy.
 *
 * The portfolio hero gains a second line: how the total the user
 * sees has changed since roughly a day ago. There is no server
 * and no price history in this app, so the only honest source is
 * the app itself: on each successful refresh the ViewModel stores
 * a snapshot of the displayed total (USD) for the current account,
 * and this policy decides everything about those snapshots —
 * when to insert, what to prune, which one is the baseline, and
 * what figure (if any) may be shown.
 *
 * The honesty rules, all enforced here rather than in the UI:
 * - No snapshot old enough -> no number, ever. The UI shows a
 *   collecting message instead; nothing is back-filled or
 *   estimated.
 * - The baseline is the NEWEST snapshot at least [MIN_BASELINE_AGE_MS]
 *   old — the closest available reading to "24h ago" (the wave-3
 *   report's rule; see branches/U8-portfolio-pnl.md for why the
 *   oldest qualifying snapshot is not used).
 * - A baseline much older than a day is still usable, but the
 *   window label must say so: [Window] widens from LAST_24H to
 *   SINCE_WEEKDAY / SINCE_DATE, and the UI renders the label from
 *   the baseline's real timestamp.
 * - A zero baseline yields an absolute figure with NO percent —
 *   a percentage of nothing is undefined, not infinite.
 *
 * Everything here is a pure function of (points, current, now),
 * in the ChangeCache/AutoLock style, so the boundaries are
 * unit-testable without a clock or a database.
 */
object PortfolioSnapshotPolicy {

    /** At most one snapshot per account per 15 minutes, however
     *  often the portfolio refreshes (the report's throttle). */
    const val THROTTLE_MS = 15L * 60 * 1000

    /** Snapshots older than 30 days are pruned (the report's
     *  retention). Also bounds the baseline's maximum age. */
    const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * A snapshot counts as a "24h" baseline once it is at least
     * 20 h old — the report's tolerance on the 24 h target. With
     * a strict 24 h bound, a user who opens the app at 09:00
     * today and last opened it at 10:00 yesterday would sit in
     * the collecting state despite having a 23 h-old reading.
     */
    const val MIN_BASELINE_AGE_MS = 20L * 60 * 60 * 1000

    /** Baselines up to this old are still labelled "24h" (a
     *  20–30 h-old reading described as the last day is honest);
     *  older than this the label names the real window. */
    const val DAY_LABEL_MAX_AGE_MS = 30L * 60 * 60 * 1000

    /** Below this age the widened label names the baseline's
     *  weekday ("since Tuesday") — unambiguous within a week;
     *  at or beyond it the label uses the date ("since 25 Nov"). */
    const val WEEKDAY_LABEL_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    /** One stored reading of the displayed portfolio total. */
    data class SnapshotPoint(val tsMillis: Long, val totalUsd: BigDecimal)

    /** Insert only when the account has no snapshot or the newest
     *  is at least [THROTTLE_MS] old. A newest timestamp in the
     *  future (clock moved backwards) also blocks insertion until
     *  real time catches up — never a burst of duplicate points. */
    fun shouldInsert(latestTsMillis: Long?, nowMillis: Long): Boolean =
        latestTsMillis == null || nowMillis - latestTsMillis >= THROTTLE_MS

    /** Snapshots with ts < this cutoff are pruned; a snapshot
     *  exactly [RETENTION_MS] old is kept (strict <). */
    fun pruneBeforeMillis(nowMillis: Long): Long = nowMillis - RETENTION_MS

    /**
     * The baseline for "now": the newest point at least
     * [MIN_BASELINE_AGE_MS] old, or null when none qualifies
     * (the collecting state). Points in the future never qualify
     * (negative age). Input order is irrelevant.
     */
    fun selectBaseline(points: List<SnapshotPoint>, nowMillis: Long): SnapshotPoint? =
        points.filter { nowMillis - it.tsMillis >= MIN_BASELINE_AGE_MS }
            .maxByOrNull { it.tsMillis }

    /** Which honest label a baseline of this age earns. */
    enum class Window { LAST_24H, SINCE_WEEKDAY, SINCE_DATE }

    fun windowFor(baselineTsMillis: Long, nowMillis: Long): Window {
        val age = nowMillis - baselineTsMillis
        return when {
            age <= DAY_LABEL_MAX_AGE_MS -> Window.LAST_24H
            age < WEEKDAY_LABEL_MAX_AGE_MS -> Window.SINCE_WEEKDAY
            else -> Window.SINCE_DATE
        }
    }

    /** The change figure: signed absolute USD; percent (of the
     *  baseline, 4 dp — rendering rounds to 2) or null when the
     *  baseline is zero and a percent is undefined. */
    data class Figure(val absoluteUsd: BigDecimal, val percent: BigDecimal?)

    fun figure(currentUsd: BigDecimal, baseline: SnapshotPoint): Figure {
        val absolute = currentUsd - baseline.totalUsd
        val percent = if (baseline.totalUsd.signum() == 0) {
            null
        } else {
            absolute.multiply(BigDecimal(100))
                .divide(baseline.totalUsd, 4, RoundingMode.HALF_UP)
        }
        return Figure(absolute, percent)
    }

    /** What the hero line may show. */
    sealed interface State {
        /** No refresh has been evaluated yet (first frames, or
         *  just after an account switch): the slot stays empty —
         *  its height is reserved, so nothing jumps when a real
         *  state lands. */
        data object Pending : State

        /** Snapshots exist (or not) but none is old enough to
         *  compare against: the collecting message, no number. */
        data object Collecting : State

        /** A baseline exists: show [figure] with the [window]
         *  label derived from the baseline's real age. */
        data class Ready(
            val figure: Figure,
            val window: Window,
            val baselineTsMillis: Long,
        ) : State
    }

    /** The one-call decision the ViewModel renders. */
    fun evaluate(
        points: List<SnapshotPoint>,
        currentUsd: BigDecimal,
        nowMillis: Long,
    ): State {
        val baseline = selectBaseline(points, nowMillis) ?: return State.Collecting
        return State.Ready(
            figure = figure(currentUsd, baseline),
            window = windowFor(baseline.tsMillis, nowMillis),
            baselineTsMillis = baseline.tsMillis,
        )
    }
}
