package com.bawa.wallet.net

import okhttp3.Request
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Price resilience (15 Dec 2026): the typed HTTP failure the
 * keyless market reads (DexScreener / GeckoTerminal) throw
 * instead of a bare IllegalStateException. Callers can tell a
 * 429 (back off, honour [retryAfterMillis]) from a 403 or a
 * 5xx, log the code, and decide fallback vs stale-cache —
 * the old untyped throw was swallowed into empty maps and
 * blanked every price row with no trace of why.
 *
 * The message names the host only, never the full URL: the
 * path carries a token contract, and error text ends up in
 * logs.
 */
class HttpStatusException(
    val code: Int,
    val retryAfterMillis: Long? = null,
    host: String? = null,
) : Exception(
    "HTTP $code" + (host?.let { " from $it" } ?: "") +
        (retryAfterMillis?.let { " (retry after ${it}ms)" } ?: ""),
) {
    /** Rate-limited or temporarily unavailable: backing off can succeed. */
    val isRetryable: Boolean get() = code == 429 || code == 408 || code >= 500
}

/**
 * Shared request shape + failure typing for the keyless
 * market reads. Every request carries an explicit Accept and
 * User-Agent: DexScreener/GeckoTerminal front their APIs with
 * bot filtering that answers header-less clients with 403s,
 * which the old code then swallowed as "no prices".
 */
object MarketHttp {

    /** B11-03: delta-seconds ceiling before scaling to ms. */
    const val MAX_RETRY_AFTER_SECONDS: Long = 86_400L

    const val USER_AGENT = "BawaWallet/1.0 (Android; keyless price reads)"

    fun request(url: String): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("User-Agent", USER_AGENT)
        .get()
        .build()

    /**
     * Throws [HttpStatusException] for a non-2xx answer,
     * carrying the parsed Retry-After when the server sent
     * one. Returns normally on success.
     */
    fun ensureSuccess(code: Int, retryAfterHeader: String?, url: String, nowMillis: Long) {
        if (code in 200..299) return
        throw HttpStatusException(
            code = code,
            retryAfterMillis = parseRetryAfterMillis(retryAfterHeader, nowMillis),
            host = PrivacySplitting.hostOf(url),
        )
    }

    /**
     * Pure: a Retry-After header (delta-seconds or HTTP-date)
     * as milliseconds from [nowMillis]; null when absent or
     * unparseable — never a guess. A date in the past is 0
     * (retry now), not negative.
     */
    fun parseRetryAfterMillis(header: String?, nowMillis: Long): Long? {
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        value.toLongOrNull()?.let { seconds ->
            if (seconds < 0) return null
            // Batch11 audit B11-03: cap before scaling — a
            // hostile "Retry-After: 9223372036854775807"
            // overflowed seconds * 1000 negative, which read
            // downstream as "retry immediately" and defeated
            // every backoff. One day is past any real ask;
            // callers cap further for their own pause.
            return minOf(seconds, MAX_RETRY_AFTER_SECONDS) * 1000L
        }
        return runCatching {
            val at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()
            maxOf(0L, at - nowMillis)
        }.getOrNull()
    }
}

/**
 * Pure backoff for a failing price source: 5s doubling per
 * consecutive failure, capped at 2 minutes; a server-sent
 * Retry-After wins when it asks for longer, capped at
 * 5 minutes so a hostile or broken header cannot mute
 * prices for the session. The caller records the cooldown
 * and short-circuits instead of re-firing the fan-out —
 * the pre-fix shape retried the full per-contract fan-out
 * up to four times per refresh against a rate limiter.
 */
object FetchBackoff {

    const val BASE_MILLIS: Long = 5_000L
    const val MAX_MILLIS: Long = 120_000L
    const val MAX_RETRY_AFTER_MILLIS: Long = 300_000L

    fun cooldownMillis(consecutiveFailures: Int, retryAfterMillis: Long?): Long {
        val failures = maxOf(1, consecutiveFailures)
        var backoff = BASE_MILLIS
        repeat(failures - 1) {
            backoff = minOf(MAX_MILLIS, backoff * 2)
        }
        val serverAsk = retryAfterMillis?.coerceIn(0L, MAX_RETRY_AFTER_MILLIS) ?: 0L
        return maxOf(backoff, serverAsk)
    }
}
