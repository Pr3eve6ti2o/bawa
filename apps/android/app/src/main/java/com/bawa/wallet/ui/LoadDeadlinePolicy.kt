package com.bawa.wallet.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * RECHECK F1: load deadlines for the surfaces that never
 * settled. Collectibles gated its body/chips on EVERY readable
 * chain (29 built-ins, up to 3 Blockscout pages each at a
 * 15s-connect/25s-read HTTP budget), Positions awaited an
 * unbounded multi-endpoint RPC failover, and Cosmos staking
 * read 8 chains × 2 reads × failover hosts strictly
 * sequentially — each could hold its skeleton/"Checking…"
 * state for minutes with no honest terminal state.
 *
 * The rule now: every such read is bounded. A read that
 * exceeds its deadline settles as a FAILURE (named error /
 * "Couldn't check" / failed chain), never as empty and never
 * as still-loading. Deadlines are generous for a healthy
 * endpoint and far below the old worst case.
 */
object LoadDeadlinePolicy {

    /** One chain's NFT gallery (all pages together). */
    const val NFT_CHAIN_MS: Long = 12_000L

    /** The whole EVM positions snapshot load. */
    const val POSITIONS_MS: Long = 15_000L

    /** One Cosmos chain's delegations + rewards together. */
    const val COSMOS_CHAIN_MS: Long = 10_000L

    /** RECHECK F2: one non-EVM history / Jettons read. */
    const val HISTORY_MS: Long = 12_000L

    /**
     * B0-CRASH-HARDENING: cap on abandoned (timed-out but
     * still running) reads. Each orphan holds an IO thread
     * and a socket until its own timeout; on a bad network
     * repeated entry could pile them up without bound. Past
     * the cap, new bounded reads settle as failed at once —
     * the same honest terminal state a deadline expiry gives.
     */
    const val MAX_ABANDONED_READS: Int = 32

    private val abandonedReads = AtomicInteger(0)

    /** Abandoned reads still running (test/diagnostic read). */
    fun abandonedCount(): Int = abandonedReads.get()

    /**
     * Run [block] under [deadlineMs]. Success and ordinary
     * failure pass through as a [Result]; a deadline expiry is
     * a failure carrying a plain timeout message. Caller
     * cancellation is rethrown untouched (it is not a load
     * failure and must not publish a terminal state) — but a
     * [CancellationException] the block throws for its own
     * reasons (an inner timeout) while the caller is still
     * active settles as a load failure (RETEST10H SA-23);
     * it must not cancel the caller's coroutine.
     */
    suspend fun <T> bounded(deadlineMs: Long, block: suspend () -> T): Result<T> {
        if (abandonedReads.get() >= MAX_ABANDONED_READS) {
            return Result.failure(
                IllegalStateException(
                    "Too many reads are still waiting on the network — try again shortly.",
                ),
            )
        }
        // The reads under this deadline bottom out in blocking
        // OkHttp execute() calls, which ignore coroutine
        // cancellation until their socket timeouts fire — a
        // plain withTimeout therefore does NOT settle the UI
        // state at the deadline (proven by the F1 capture:
        // Positions still checking at 20s under a 15s/10s
        // deadline). So the read runs in an abandonable IO
        // deferred: at the deadline the caller settles as
        // failed and stops waiting; the orphaned read is
        // cancelled best-effort and its late result discarded
        // (every caller publishes only from this Result).
        val deferred = CoroutineScope(Dispatchers.IO).async { block() }
        return try {
            val value = withTimeoutOrNull(deadlineMs) { deferred.await() }
            if (value == null && !deferred.isCompleted) {
                // Count the orphan until it actually finishes;
                // its late result stays discarded as before.
                abandonedReads.incrementAndGet()
                deferred.invokeOnCompletion { abandonedReads.decrementAndGet() }
                deferred.cancel()
                Result.failure(
                    IllegalStateException(
                        "Timed out after ${deadlineMs / 1000}s — no answer.",
                    ),
                )
            } else {
                Result.success(deferred.await())
            }
        } catch (e: CancellationException) {
            deferred.cancel()
            // SA-23: only the caller's own cancellation
            // propagates. If this coroutine is still active,
            // the CE came from inside the block (inner
            // timeout/cancel) — settle as a load failure.
            if (!currentCoroutineContext().isActive) throw e
            Result.failure(
                IllegalStateException("The read was interrupted — try again."),
            )
        } catch (e: Throwable) {
            // B0-CRASH-HARDENING: an Error (linkage/native-load
            // failure, OOM in the read) settles as this load's
            // failure state instead of killing the process.
            // Caller cancellation above still propagates.
            Result.failure(e)
        }
    }
}
