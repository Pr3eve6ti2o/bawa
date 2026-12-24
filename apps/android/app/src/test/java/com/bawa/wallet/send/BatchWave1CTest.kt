package com.bawa.wallet.send

import com.bawa.wallet.en
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/**
 * JOB5 Wave 1C — batch-send flow correctness.
 *
 * Each test is written against the post-fix seam and fails on
 * the pre-fix code by construction:
 *  - [ConfirmationWaiter] / [ConfirmationOutcome] did not
 *    exist: SendService.awaitConfirmation propagated the first
 *    receipt-read exception out of the 120 s wait (qr-send F2),
 *    and the batch runner classified that exception FAILED by
 *    elimination, after a string-prefix timeout check (F21).
 *  - [BatchEnsResolution] did not exist: the batch screen
 *    called EnsResolver.resolve uncontained, so one throwing
 *    name escaped prepareAll and crashed the batch flow
 *    instead of blocking its own leg (ui-screens-AK F-01).
 *
 * The wait tests drive a fake clock: sleep() advances now, so
 * the window mechanics run deterministically with no real
 * delay and no RPC.
 */
class BatchWave1CTest {

    private fun receipt(statusOk: Boolean = true) =
        ReceiptInfo("0xhash", statusOk = statusOk, blockNumber = 1, confirmations = 1)

    /** A deterministic clock for ConfirmationWaiter: time only
     *  moves when the waiter sleeps between polls. */
    private class FakeClock {
        var now = 0L
        val sleep: suspend (Long) -> Unit = { ms -> now += ms }
        val read: () -> Long = { now }
    }

    // ---- qr-send F2/F21: the typed confirmation wait ----

    @Test
    fun `wait tolerates transient read errors and still mines`() = runBlocking {
        val clock = FakeClock()
        var reads = 0
        val outcome = ConfirmationWaiter.awaitOutcome(
            readReceipt = {
                reads++
                if (reads <= 2) throw IOException("all RPC endpoints failed: connection reset")
                receipt()
            },
            timeoutMillis = 10_000, pollMillis = 2_000,
            nowMillis = clock.read, sleep = clock.sleep,
        )
        // Pre-fix: the first read's exception aborted the wait.
        assertEquals(3, reads)
        assertEquals(ConfirmationOutcome.Mined(receipt()), outcome)
    }

    @Test
    fun `wait with persistent read errors ends timed out instead of throwing`() = runBlocking {
        val clock = FakeClock()
        var reads = 0
        val outcome = ConfirmationWaiter.awaitOutcome(
            readReceipt = {
                reads++
                throw IOException("all RPC endpoints failed: network is unreachable")
            },
            timeoutMillis = 10_000, pollMillis = 2_000,
            nowMillis = clock.read, sleep = clock.sleep,
        )
        // The window, not the first hiccup, ends the wait —
        // and the end is the typed TimedOut (UNCONFIRMED at the
        // runner), never an exception the runner must classify.
        assertTrue("expected several tolerated reads, got $reads", reads >= 4)
        assertEquals(ConfirmationOutcome.TimedOut, outcome)
    }

    @Test
    fun `wait with no receipt ends timed out`() = runBlocking {
        val clock = FakeClock()
        val outcome = ConfirmationWaiter.awaitOutcome(
            readReceipt = { null },
            timeoutMillis = 6_000, pollMillis = 2_000,
            nowMillis = clock.read, sleep = clock.sleep,
        )
        assertEquals(ConfirmationOutcome.TimedOut, outcome)
    }

    @Test
    fun `wait returns a reverted receipt as mined proof`() = runBlocking {
        val clock = FakeClock()
        val outcome = ConfirmationWaiter.awaitOutcome(
            readReceipt = { receipt(statusOk = false) },
            timeoutMillis = 6_000, pollMillis = 2_000,
            nowMillis = clock.read, sleep = clock.sleep,
        )
        // A reverted receipt is PROOF — the one wait outcome
        // that may classify a leg FAILED (TxFinality), and it
        // must reach the runner intact, not be conflated with
        // the inconclusive TimedOut.
        assertEquals(ConfirmationOutcome.Mined(receipt(statusOk = false)), outcome)
    }

    // ---- ui-screens-AK F-01: per-leg ENS containment ----

    @Test
    fun `one unreachable ENS name blocks only its own leg and the rest prepare`() = runBlocking {
        // The batch preparation loop's shape: resolve each leg
        // in order and collect an outcome per leg. Pre-fix the
        // middle leg's throw escaped the loop — no outcomes
        // were collected at all and the flow crashed.
        val names = listOf("alice.eth", "unreachable.eth", "bob.eth")
        val outcomes = names.map { name ->
            BatchEnsResolution.resolve(name, nativeSymbol = "ETH", resolveLine = { it.en() }) { n ->
                when (n) {
                    "unreachable.eth" ->
                        throw IOException("all RPC endpoints failed: Unable to resolve host")
                    "alice.eth" -> "0x1111111111111111111111111111111111111111"
                    else -> "0x2222222222222222222222222222222222222222"
                }
            }
        }
        assertEquals(3, outcomes.size)
        assertEquals(
            BatchEnsResolution.Outcome.Resolved("0x1111111111111111111111111111111111111111"),
            outcomes[0],
        )
        val blocked = outcomes[1] as BatchEnsResolution.Outcome.Blocked
        // The classified plain-language line (SendErrorPolicy's
        // UNREACHABLE presentation), never the raw RPC text.
        assertEquals(
            "The network could not be reached to run the checks. " +
                "Nothing was signed — try again.",
            blocked.reason,
        )
        assertEquals(
            BatchEnsResolution.Outcome.Resolved("0x2222222222222222222222222222222222222222"),
            outcomes[2],
        )
    }

    @Test
    fun `ENS name with no record blocks with the existing wording`() = runBlocking {
        val outcome = BatchEnsResolution.resolve("ghost.eth", nativeSymbol = "ETH", resolveLine = { it.en() }) { null }
        assertEquals(
            BatchEnsResolution.Outcome.Blocked("ENS name has no address record."),
            outcome,
        )
    }

    @Test
    fun `ENS resolution cancellation is not contained`() = runBlocking {
        // F1 seam: containment must not swallow cancellation
        // into a BLOCKED leg — an abandoned preparation aborts.
        try {
            BatchEnsResolution.resolve("alice.eth", nativeSymbol = "ETH", resolveLine = { it.en() }) {
                throw CancellationException("scope cancelled")
            }
            fail("CancellationException must propagate, not become a blocked leg")
        } catch (e: CancellationException) {
            assertEquals("scope cancelled", e.message)
        }
    }
}
