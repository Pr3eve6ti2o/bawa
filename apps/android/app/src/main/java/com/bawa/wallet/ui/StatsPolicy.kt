package com.bawa.wallet.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * G11: pool age for the stats grid — whole buckets only
 * ("<1d", "12d", "3mo", "1.5y"), derived from the pair's own
 * creation timestamp. A missing or future timestamp yields
 * null: the row is omitted, never estimated.
 */
object PoolAge {

    fun format(createdAtMillis: Long, nowMillis: Long): String? {
        if (createdAtMillis <= 0L || nowMillis < createdAtMillis) return null
        val days = (nowMillis - createdAtMillis) / 86_400_000L
        return when {
            days < 1L -> "<1d"
            days < 30L -> "${days}d"
            days < 365L -> "${days / 30L}mo"
            else -> {
                val years = days / 365.0
                val rounded = kotlin.math.round(years * 10) / 10
                if (rounded == rounded.toLong().toDouble()) {
                    "${rounded.toLong()}y"
                } else {
                    "${rounded}y"
                }
            }
        }
    }
}

/**
 * G11 (spec §7): per-section freshness. Each market section
 * carries the time its data was fetched; past its threshold
 * the section badges itself "Stale · As of HH:mm" instead of
 * quietly ageing, and a failed refresh on top of old data
 * reads "Update failed · As of …". Stale wins over
 * update-failed: old data is the more important fact. A failed
 * FIRST load has no "as of" — the badge is the bare
 * "Update failed" and the section shows its own empty state.
 */
object SectionFreshness {

    enum class Section(val thresholdMs: Long) {
        PRICE(5L * 60_000L),
        CHART(15L * 60_000L),
        STATS(15L * 60_000L),
        BALANCE(2L * 60_000L),
    }

    sealed interface Freshness {
        data object Fresh : Freshness
        data class Stale(val atMillis: Long) : Freshness
        data class UpdateFailed(val atMillis: Long?) : Freshness
    }

    fun freshness(
        section: Section,
        fetchedAtMillis: Long?,
        lastAttemptFailed: Boolean,
        nowMillis: Long,
    ): Freshness {
        val at = fetchedAtMillis
        // B7-04: a future fetch stamp badges stale, not fresh.
        if (at != null &&
            (nowMillis < at || nowMillis - at > section.thresholdMs)
        ) {
            return Freshness.Stale(at)
        }
        if (lastAttemptFailed) return Freshness.UpdateFailed(at)
        return Freshness.Fresh
    }

    private val timeFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

    /** The badge line, or null when the section is fresh. */
    fun badgeText(freshness: Freshness, zone: ZoneId = ZoneId.systemDefault()): String? =
        when (freshness) {
            Freshness.Fresh -> null
            is Freshness.Stale ->
                "Stale · As of " + timeFormat.withZone(zone)
                    .format(Instant.ofEpochMilli(freshness.atMillis))
            is Freshness.UpdateFailed ->
                if (freshness.atMillis != null) {
                    "Update failed · As of " + timeFormat.withZone(zone)
                        .format(Instant.ofEpochMilli(freshness.atMillis))
                } else {
                    "Update failed"
                }
        }
}

/**
 * VA-07: token detail shows ONE freshness line total, not a
 * badge + live-stale line for price and both again for chart
 * (four lines pushing actions/position below the fold). The
 * worse state wins: no timestamp at all (failed first load)
 * first, then the oldest data — stale beats a fresher
 * update-failed, matching [SectionFreshness] precedence.
 * No honesty fact is dropped; the surviving line is the
 * worst of the candidates verbatim.
 */
object TokenFreshnessPolicy {

    data class Candidate(val text: String, val atMillis: Long?)

    fun worstLine(candidates: List<Candidate>): String? =
        candidates.minWithOrNull(
            compareBy<Candidate> { it.atMillis ?: Long.MIN_VALUE },
        )?.text
}
