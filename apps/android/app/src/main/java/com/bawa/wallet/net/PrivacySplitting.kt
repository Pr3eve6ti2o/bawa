package com.bawa.wallet.net

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * WB-12 (decision-free part): per-address request splitting.
 *
 * The correlation surface is not identifiers in payloads
 * (there are none) — it is shape: one burst, at one instant,
 * asking many endpoints about the same address, and any
 * request that names several of the user's addresses at
 * once. The policy:
 *  - a request never mixes addresses: work is grouped by
 *    (host, address) and a group is the largest unit a
 *    single request may cover;
 *  - fan-out is capped ([MAX_CONCURRENT]) instead of firing
 *    every chain at once, and order is deterministically
 *    shuffled per refresh so chain order is not a stable
 *    fingerprint across refreshes;
 *  - the latency budget is explicit: with the cap, a
 *    14-chain refresh is at most ceil(14/4)=4 waves; the
 *    cache-first UI paints before any of it, so the budget
 *    is background freshness, never first paint.
 * What this does NOT do: hide the address from the endpoint
 * being asked (impossible for a balance read), or add
 * delays/jitter that would trade real freshness for
 * theatre. A user who wants endpoint unlinkability needs
 * their own RPC (supported: RpcOverrides) — recorded, not
 * faked.
 */
object PrivacySplitting {

    const val MAX_CONCURRENT = 4

    data class Work(val host: String, val address: String, val tag: String)

    /**
     * Groups work so no group mixes addresses or hosts,
     * preserving first-seen group order. A caller building
     * one request per group can never leak address linkage
     * inside a request.
     */
    fun groupByHostAndAddress(work: List<Work>): List<List<Work>> =
        work.groupBy { it.host.lowercase() to it.address.lowercase() }.values.toList()

    /** True when a proposed single request would mix addresses (must be split). */
    fun mixesAddresses(addresses: Collection<String>): Boolean =
        addresses.map { it.lowercase() }.distinct().size > 1

    /**
     * Deterministic per-refresh shuffle (seeded by the
     * caller, e.g. refresh start time): same seed, same
     * order — testable; different refresh, different order.
     */
    fun <T> shuffled(items: List<T>, seed: Long): List<T> =
        items.shuffled(kotlin.random.Random(seed))

    /** Waves a fan-out of [count] takes under the concurrency cap. */
    fun waves(count: Int): Int =
        if (count <= 0) 0 else (count + MAX_CONCURRENT - 1) / MAX_CONCURRENT

    /**
     * WB-12 integration: [groupByHostAndAddress] for typed
     * work items — history/indexer reads group by
     * (indexer host, account), price reads by
     * (price host + chain scope, token contract), so no
     * single request ever names two addresses. Group order
     * is first-seen; callers shuffle before fan-out.
     */
    fun <T> grouped(
        items: List<T>,
        host: (T) -> String,
        address: (T) -> String,
    ): List<List<T>> =
        items.groupBy { host(it).lowercase() to address(it).lowercase() }
            .values.toList()

    /** Host of an endpoint base URL, for grouping keys. */
    fun hostOf(url: String): String =
        url.substringAfter("://", url)
            .substringBefore("/")
            .substringBefore(":")
            .lowercase()

    /**
     * Runs [block] over [items] shuffled by [seed] with at
     * most [MAX_CONCURRENT] in flight — the capped,
     * order-unstable fan-out the policy promises. Results
     * come back in shuffled order; callers key them by
     * identity, never by position. Cancellation propagates
     * (house pattern): a cancelled refresh issues no
     * further requests.
     */
    suspend fun <T, R> mapCapped(
        items: List<T>,
        seed: Long,
        block: suspend (T) -> R,
    ): List<R> = coroutineScope {
        val gate = Semaphore(MAX_CONCURRENT)
        shuffled(items, seed).map { item ->
            async { gate.withPermit { block(item) } }
        }.awaitAll()
    }
}
