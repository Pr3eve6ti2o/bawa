package com.bawa.wallet.market

import com.bawa.wallet.net.FetchBackoff
import com.bawa.wallet.net.HttpStatusException

/**
 * Batch 14 (CCXT failover): why one exchange leg failed, and
 * what the wallet does about it with no user action. CCXT
 * itself has no Kotlin/Android target (see
 * ExchangeChartPolicy), so the unified model is native: every
 * venue failure — HTTP status, venue error envelope inside a
 * 200, timeout, transport, malformed body, empty series,
 * sanity rejection — classifies into one [VenueFailureKind],
 * and the kind decides the cooldown scope and length.
 *
 * Scopes matter: a geo-block / rate limit / quota ("credit")
 * exhaustion is a property of the venue from this IP, so the
 * whole venue cools down; a delisted pair, an empty series or
 * a sanity rejection is a property of one (venue, symbol)
 * pair (KuCoin's CELO pair goes stale while its ETH pair is
 * fine), so only that pair cools down and the venue keeps
 * serving other assets.
 */
enum class VenueFailureKind {
    /** 429 / 418 / venue rate-limit envelope. Venue scope. */
    RATE_LIMIT,

    /** 402 / quota-credit exhaustion envelope. Venue scope, long. */
    CREDIT_QUOTA,

    /** 451 / 403 geo or CDN block. Venue scope, long. */
    GEO_BLOCK,

    /** 5xx from the venue. Venue scope, escalating. */
    SERVER,

    /** DNS/TLS/socket failure. Venue scope, escalating. */
    NETWORK,

    /** Leg exceeded its time budget. Venue scope, escalating. */
    TIMEOUT,

    /** 404/400 / unknown-pair envelope: this pair is gone. Pair scope. */
    PAIR_NOT_FOUND,

    /** Answered, but no candles. Pair scope. */
    EMPTY,

    /** Answered with candles the sanity gates reject. Pair scope. */
    SANITY,

    /** Unparseable body / unknown envelope. Venue scope. */
    BAD_DATA,
}

/** A venue answered 200 with an error envelope (OKX/Bybit/Kraken/...). */
class VenueEnvelopeException(
    val kind: VenueFailureKind,
    val venueCode: String,
) : Exception("venue envelope $venueCode ($kind)")

object VenueFailoverPolicy {

    /** 429 cooldown floor: past the 45s live-refresh tick. */
    const val RATE_LIMIT_FLOOR_MILLIS: Long = 60_000L

    /** 451/403 geo-block session cache. */
    const val GEO_BLOCK_MILLIS: Long = 60 * 60_000L

    /** Quota/credit exhaustion: resets are slow, other venues serve. */
    const val CREDIT_QUOTA_MILLIS: Long = 30 * 60_000L

    /** A pair the venue says does not exist: recheck rarely. */
    const val PAIR_NOT_FOUND_MILLIS: Long = 60 * 60_000L

    /** Empty series (delisted/frozen pair shape). */
    const val EMPTY_PAIR_MILLIS: Long = 10 * 60_000L

    /** Sanity-rejected series: short, the reference may be the wrong side. */
    const val SANITY_PAIR_MILLIS: Long = 3 * 60_000L

    /** Malformed body / unknown envelope from a venue. */
    const val BAD_DATA_MILLIS: Long = 10 * 60_000L

    /**
     * After a timeout/server/network failure (or a very slow
     * success) a venue is demoted behind clean venues for
     * this long, even once its cooldown expires: it still
     * gets tried in the same load if every clean venue
     * fails, it just stops going first. Rate-limit and
     * geo-block failures do NOT demote — their cooldown is
     * the whole penalty and the first call after it expires
     * is the recovery probe.
     */
    const val DEMOTION_MILLIS: Long = 5 * 60_000L

    /** A success slower than this demotes the venue like a failure. */
    const val SLOW_LEG_MILLIS: Long = 2_500L

    /** True when the cooldown covers the whole venue, false for one pair. */
    fun venueScoped(kind: VenueFailureKind): Boolean = when (kind) {
        VenueFailureKind.PAIR_NOT_FOUND,
        VenueFailureKind.EMPTY,
        VenueFailureKind.SANITY,
        -> false
        else -> true
    }

    /**
     * Pure classification of a thrown leg failure. The caller
     * passes the timeout case separately (a null from
     * withTimeoutOrNull is not an exception).
     */
    fun classify(error: Throwable): VenueFailureKind = when (error) {
        is VenueEnvelopeException -> error.kind
        is HttpStatusException -> when (error.code) {
            429, 418 -> VenueFailureKind.RATE_LIMIT
            402 -> VenueFailureKind.CREDIT_QUOTA
            451, 403 -> VenueFailureKind.GEO_BLOCK
            404, 400, 422 -> VenueFailureKind.PAIR_NOT_FOUND
            408 -> VenueFailureKind.TIMEOUT
            in 500..599 -> VenueFailureKind.SERVER
            else -> VenueFailureKind.BAD_DATA
        }
        // kotlinx-serialization decode failures: the body was
        // not the JSON shape the venue promises (KuCoin's
        // plain-text geo refusal is the measured case).
        is kotlinx.serialization.SerializationException ->
            VenueFailureKind.BAD_DATA
        is IllegalArgumentException -> VenueFailureKind.BAD_DATA
        else -> VenueFailureKind.NETWORK
    }

    /**
     * Cooldown length for one failure. [consecutiveFailures]
     * is the count including this failure (per venue or per
     * pair, matching the scope); escalating kinds double per
     * consecutive failure up to their cap, so a venue that
     * keeps failing after each cooldown is probed less and
     * less often instead of once per refresh tick.
     * [retryAfterMillis] (server-sent) wins when longer,
     * capped by [FetchBackoff.MAX_RETRY_AFTER_MILLIS] so a
     * hostile header cannot mute a venue for the session.
     */
    fun cooldownMillis(
        kind: VenueFailureKind,
        consecutiveFailures: Int,
        retryAfterMillis: Long? = null,
    ): Long {
        val failures = maxOf(1, consecutiveFailures)
        fun escalate(base: Long, cap: Long): Long {
            var value = base
            repeat(failures - 1) { value = minOf(cap, value * 2) }
            return value
        }
        val base = when (kind) {
            VenueFailureKind.RATE_LIMIT ->
                escalate(RATE_LIMIT_FLOOR_MILLIS, 15 * 60_000L)
            VenueFailureKind.CREDIT_QUOTA ->
                escalate(CREDIT_QUOTA_MILLIS, 2 * 60 * 60_000L)
            VenueFailureKind.GEO_BLOCK ->
                escalate(GEO_BLOCK_MILLIS, 4 * 60 * 60_000L)
            VenueFailureKind.SERVER ->
                escalate(30_000L, 10 * 60_000L)
            VenueFailureKind.NETWORK, VenueFailureKind.TIMEOUT ->
                escalate(15_000L, 5 * 60_000L)
            VenueFailureKind.PAIR_NOT_FOUND -> PAIR_NOT_FOUND_MILLIS
            VenueFailureKind.EMPTY -> EMPTY_PAIR_MILLIS
            VenueFailureKind.SANITY -> SANITY_PAIR_MILLIS
            VenueFailureKind.BAD_DATA -> BAD_DATA_MILLIS
        }
        val serverAsk = retryAfterMillis
            ?.coerceIn(0L, FetchBackoff.MAX_RETRY_AFTER_MILLIS) ?: 0L
        return maxOf(base, serverAsk)
    }

    /** Kinds whose failure also demotes the venue in the order. */
    fun demotes(kind: VenueFailureKind): Boolean = when (kind) {
        VenueFailureKind.SERVER,
        VenueFailureKind.NETWORK,
        VenueFailureKind.TIMEOUT,
        VenueFailureKind.BAD_DATA,
        -> true
        else -> false
    }
}

/** Immutable view of one venue's health, for tests/diagnostics. */
data class VenueHealthState(
    val consecutiveFailures: Int = 0,
    val cooledUntilMillis: Long = 0L,
    val demotedUntilMillis: Long = 0L,
    val lastCallAtMillis: Long = 0L,
    val lastSuccessAtMillis: Long = 0L,
    val latencyEwmaMillis: Long = 0L,
    val lastFailureKind: VenueFailureKind? = null,
)

/**
 * Session health for every exchange venue + pair. In-memory
 * only: a process restart is a clean slate, which is also
 * the recovery path if every venue is cooling down (the DEX
 * path serves meanwhile). All state transitions are
 * synchronized; network calls happen outside the lock.
 */
class VenueHealthTracker {

    private val lock = Any()
    private val venues = mutableMapOf<ExchangeVenue, VenueHealthState>()
    private val pairs = mutableMapOf<Pair<ExchangeVenue, String>, PairState>()

    private data class PairState(
        val consecutiveFailures: Int = 0,
        val cooledUntilMillis: Long = 0L,
    )

    fun state(venue: ExchangeVenue): VenueHealthState =
        synchronized(lock) { venues[venue] ?: VenueHealthState() }

    /** True when [venue] (or this pair on it) is cooling down at [nowMillis]. */
    fun isCooledDown(venue: ExchangeVenue, symbol: String, nowMillis: Long): Boolean =
        synchronized(lock) {
            val venueUntil = venues[venue]?.cooledUntilMillis ?: 0L
            val pairUntil = pairs[venue to symbol]?.cooledUntilMillis ?: 0L
            nowMillis < maxOf(venueUntil, pairUntil)
        }

    /**
     * Failover order for [candidates] at [nowMillis]: clean
     * venues in static priority order first, demoted venues
     * (recent timeout/server/network failure or slow success)
     * behind them, also in static order. Cooldown filtering
     * is the caller's job ([isCooledDown]) so a cooled venue
     * is skipped, never waited on.
     */
    fun ordered(
        candidates: List<ExchangeVenue>,
        nowMillis: Long,
    ): List<ExchangeVenue> = synchronized(lock) {
        candidates.sortedWith(
            compareBy(
                { venue ->
                    if (nowMillis < (venues[venue]?.demotedUntilMillis ?: 0L)) 1 else 0
                },
                { venue -> venue.ordinal },
            ),
        )
    }

    /** Record that a network call to [venue] starts at [nowMillis] (pacing). */
    fun recordCall(venue: ExchangeVenue, nowMillis: Long) {
        synchronized(lock) {
            val current = venues[venue] ?: VenueHealthState()
            venues[venue] = current.copy(lastCallAtMillis = nowMillis)
        }
    }

    /**
     * Milliseconds to wait before calling [venue] again to
     * respect its minimum call gap, 0 when the gap is met.
     * The caller waits (bounded by the leg budget) instead of
     * skipping: pacing is politeness toward a keyless public
     * limit, not a failure.
     */
    fun pacingWaitMillis(
        venue: ExchangeVenue,
        nowMillis: Long,
        minGapMillis: Long,
    ): Long = synchronized(lock) {
        val last = venues[venue]?.lastCallAtMillis ?: 0L
        if (last == 0L) 0L else maxOf(0L, last + minGapMillis - nowMillis)
    }

    /**
     * Record one failure; returns the cooldown applied.
     * Venue-scoped kinds cool the venue, pair-scoped kinds
     * cool only (venue, symbol).
     */
    fun recordFailure(
        venue: ExchangeVenue,
        symbol: String,
        kind: VenueFailureKind,
        nowMillis: Long,
        retryAfterMillis: Long? = null,
    ): Long = synchronized(lock) {
        if (VenueFailoverPolicy.venueScoped(kind)) {
            val current = venues[venue] ?: VenueHealthState()
            val failures = current.consecutiveFailures + 1
            val cooldown = VenueFailoverPolicy.cooldownMillis(
                kind, failures, retryAfterMillis,
            )
            venues[venue] = current.copy(
                consecutiveFailures = failures,
                cooledUntilMillis = nowMillis + cooldown,
                demotedUntilMillis = if (VenueFailoverPolicy.demotes(kind)) {
                    nowMillis + VenueFailoverPolicy.DEMOTION_MILLIS
                } else {
                    current.demotedUntilMillis
                },
                lastFailureKind = kind,
            )
            cooldown
        } else {
            val key = venue to symbol
            val current = pairs[key] ?: PairState()
            val failures = current.consecutiveFailures + 1
            val cooldown = VenueFailoverPolicy.cooldownMillis(
                kind, failures, retryAfterMillis,
            )
            pairs[key] = PairState(
                consecutiveFailures = failures,
                cooledUntilMillis = nowMillis + cooldown,
            )
            val venueState = venues[venue] ?: VenueHealthState()
            venues[venue] = venueState.copy(lastFailureKind = kind)
            cooldown
        }
    }

    /**
     * Record one success: clears the venue's failure streak,
     * cooldown and demotion (unless the leg was slow), clears
     * the pair's streak, and folds the leg latency into the
     * venue EWMA (alpha 1/4; first sample seeds it).
     */
    fun recordSuccess(
        venue: ExchangeVenue,
        symbol: String,
        nowMillis: Long,
        latencyMillis: Long,
    ) {
        synchronized(lock) {
            val current = venues[venue] ?: VenueHealthState()
            val ewma = if (current.latencyEwmaMillis == 0L) {
                latencyMillis
            } else {
                (current.latencyEwmaMillis * 3 + latencyMillis) / 4
            }
            venues[venue] = current.copy(
                consecutiveFailures = 0,
                cooledUntilMillis = 0L,
                demotedUntilMillis = if (
                    latencyMillis > VenueFailoverPolicy.SLOW_LEG_MILLIS
                ) {
                    nowMillis + VenueFailoverPolicy.DEMOTION_MILLIS
                } else {
                    0L
                },
                lastSuccessAtMillis = nowMillis,
                latencyEwmaMillis = ewma,
                lastFailureKind = null,
            )
            pairs.remove(venue to symbol)
        }
    }
}
