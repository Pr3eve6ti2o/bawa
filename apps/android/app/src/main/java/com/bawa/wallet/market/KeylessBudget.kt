package com.bawa.wallet.market

import com.bawa.wallet.net.HttpStatusException
import kotlinx.coroutines.delay

/**
 * Batch 1 (minor12h, audit A): the global keyless budget.
 *
 * GeckoTerminal / CoinGecko / DexScreener keyless limits are
 * per-IP, and a carrier CGNAT IP is shared by thousands of
 * phones — the app must treat its own calls as a scarce
 * shared resource, not fire per screen tick. Before this,
 * only the exchange tier had pacing/cooldown; the DEX tier
 * could burn the shared budget with chart + retry + volume
 * delta + trending + search legs and then sit in skeleton
 * behind 429s.
 *
 * One budget per host, shared by every leg in the process
 * (the MarketService singleton owns it):
 *  - pacing: a minimum gap between calls to the same host
 *    (a slot is reserved, so parallel legs queue in order
 *    instead of bursting);
 *  - cooldown: a 429 (or 418) cools the host down for the
 *    server's Retry-After, floored and capped — legs during
 *    cooldown are SKIPPED (the caller falls to another
 *    tier/source), never queued behind a long wait and
 *    never retried into the limiter;
 *  - priority: LOW legs (trending, volume delta — garnish)
 *    shed first: they skip when a pacing wait would be
 *    needed at all, and during cooldown, so chart/search
 *    keep the budget.
 */
enum class KeylessHost(val minGapMillis: Long) {
    GECKOTERMINAL(350L),
    COINGECKO(600L),
    DEXSCREENER(250L),
}

enum class KeylessPriority {
    /** Page legs: bounded queue, then fall to next tier. */
    HIGH,

    /** Garnish (trending/volume): sheds under pressure. */
    LOW,

    /** Background backfill (daily closes): queues patiently
     *  behind pacing instead of skipping — no page stalls,
     *  and concurrent backfill must not starve itself. */
    BACKGROUND,
}

class KeylessBudget(
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private class HostState {
        var nextSlotAtMillis: Long = 0L
        var cooldownUntilMillis: Long = 0L
        var consecutiveRateLimits: Int = 0
    }

    private val states = KeylessHost.entries.associateWith { HostState() }
    private val lock = Any()

    /** True while [host] is cooling down after a 429. */
    fun isCoolingDown(host: KeylessHost): Boolean = synchronized(lock) {
        nowMillis() < states.getValue(host).cooldownUntilMillis
    }

    /** Diagnostics/tests: when the host's cooldown ends (0 = none). */
    internal fun cooldownUntilMillis(host: KeylessHost): Long =
        synchronized(lock) { states.getValue(host).cooldownUntilMillis }

    /**
     * Reserve a call slot for [host]. Returns false when the
     * leg must be skipped: host cooling down, or (LOW only)
     * a pacing wait would be needed. A HIGH leg waits out
     * its pacing gap (bounded by [MAX_PACING_WAIT_MILLIS] —
     * a longer queue means the budget is saturated and the
     * caller should fall to another tier instead of
     * stalling the page).
     */
    suspend fun acquire(
        host: KeylessHost,
        priority: KeylessPriority = KeylessPriority.HIGH,
    ): Boolean {
        val waitMillis = synchronized(lock) {
            val state = states.getValue(host)
            val now = nowMillis()
            if (now < state.cooldownUntilMillis) return false
            val slot = maxOf(now, state.nextSlotAtMillis)
            val wait = slot - now
            // LOW sheds under pressure (a queue longer than
            // one pacing gap), but may wait out its own gap
            // — its retry leg must not shed itself.
            if (priority == KeylessPriority.LOW &&
                wait > host.minGapMillis
            ) {
                return false
            }
            val maxWait = if (priority == KeylessPriority.BACKGROUND) {
                BACKGROUND_MAX_WAIT_MILLIS
            } else {
                MAX_PACING_WAIT_MILLIS
            }
            if (wait > maxWait) return false
            state.nextSlotAtMillis = slot + host.minGapMillis
            wait
        }
        if (waitMillis > 0L) delay(waitMillis)
        return true
    }

    /** A served call clears the rate-limit streak. */
    fun recordSuccess(host: KeylessHost) {
        synchronized(lock) {
            states.getValue(host).consecutiveRateLimits = 0
        }
    }

    /**
     * A failed call. Only rate-limit answers (429/418) cool
     * the host: Retry-After honoured between the floor and
     * the cap, doubling per consecutive rate limit when the
     * server sent no usable ask. Other failures (404, 5xx,
     * network) are the caller's to walk past — they say
     * nothing about the host's budget.
     */
    fun recordFailure(host: KeylessHost, failure: Throwable) {
        val status = failure as? HttpStatusException ?: return
        if (status.code != 429 && status.code != 418) return
        synchronized(lock) {
            val state = states.getValue(host)
            state.consecutiveRateLimits += 1
            val serverAsk = status.retryAfterMillis ?: 0L
            var backoff = BASE_COOLDOWN_MILLIS
            repeat(minOf(state.consecutiveRateLimits - 1, 3)) {
                backoff *= 2
            }
            // A short explicit Retry-After on the first 429
            // is honoured exactly: the leg pauses that long
            // and its one retry may then pass. No ask / a
            // zero ask / a repeat 429 gets the floored
            // backoff — that is the CGNAT protection.
            val cooldown = if (
                state.consecutiveRateLimits == 1 &&
                serverAsk in 1..SHORT_RETRY_AFTER_MILLIS
            ) {
                serverAsk
            } else {
                maxOf(serverAsk, backoff)
                    .coerceIn(MIN_COOLDOWN_MILLIS, MAX_COOLDOWN_MILLIS)
            }
            state.cooldownUntilMillis = maxOf(
                state.cooldownUntilMillis,
                nowMillis() + cooldown,
            )
        }
    }

    companion object {
        /** A HIGH leg never queues longer than this for pacing. */
        const val MAX_PACING_WAIT_MILLIS: Long = 2_000L
        const val BACKGROUND_MAX_WAIT_MILLIS: Long = 30_000L

        /** Cooldown floor: past the 45s live-refresh tick. */
        const val MIN_COOLDOWN_MILLIS: Long = 15_000L
        const val BASE_COOLDOWN_MILLIS: Long = 30_000L

        /** Cap: a hostile Retry-After must not mute a source. */
        const val MAX_COOLDOWN_MILLIS: Long = 180_000L

        /** A first-429 Retry-After at/below this is honoured
         *  exactly (pause, then the one retry may pass). */
        const val SHORT_RETRY_AFTER_MILLIS: Long = 10_000L
    }
}
