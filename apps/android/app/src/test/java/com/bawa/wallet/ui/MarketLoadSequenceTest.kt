package com.bawa.wallet.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DEEP-LEVEL F-06 (Medium), ui-core audit: `loadMarket` had
 * no sequence guard — two overlapping loads for the SAME
 * page both passed its key/range publish check, so the
 * slower, older fetch could overwrite the newer result.
 * `searchMarket` already solved this with a sequence number;
 * loadMarket now carries the same pattern, with the publish
 * decision in [MarketRefreshPolicy.isCurrentLoad].
 *
 * The interleaving tests run that production decision at
 * the same publish boundary the ViewModel uses; they fail
 * by construction if the sequence check is removed (the
 * older load would publish last and win, exactly the
 * pre-fix behaviour the key/range check alone allowed).
 */
class MarketLoadSequenceTest {

    @Test
    fun `only the latest sequence is current`() {
        assertTrue(MarketRefreshPolicy.isCurrentLoad(3, 3))
        assertFalse(MarketRefreshPolicy.isCurrentLoad(2, 3))
        assertFalse(MarketRefreshPolicy.isCurrentLoad(1, 3))
    }

    /** loadMarket's publish boundary, reduced to its decision. */
    private class LoadHarness {
        var latestSeq = 0
        var published: String? = null

        fun beginLoad(): Int = ++latestSeq

        suspend fun load(seq: Int, gate: CompletableDeferred<String>) {
            val result = gate.await()
            if (!MarketRefreshPolicy.isCurrentLoad(seq, latestSeq)) return
            published = result
        }
    }

    @Test
    fun `a slower older load of the same page cannot overwrite the newer result`() =
        runBlocking {
            val harness = LoadHarness()
            val oldGate = CompletableDeferred<String>()
            val newGate = CompletableDeferred<String>()
            val oldSeq = harness.beginLoad()
            val oldJob = async { harness.load(oldSeq, oldGate) }
            // Same page re-entered / pull-to-refresh: a second
            // load for the identical key+range is issued.
            val newSeq = harness.beginLoad()
            val newJob = async { harness.load(newSeq, newGate) }
            // The newer load lands first…
            newGate.complete("newer")
            newJob.await()
            assertEquals("newer", harness.published)
            // …then the slower older load lands. Pre-fix, the
            // key/range check alone let it publish over the top.
            oldGate.complete("older")
            oldJob.await()
            assertEquals("newer", harness.published)
        }

    @Test
    fun `a single load publishes`() = runBlocking {
        val harness = LoadHarness()
        val gate = CompletableDeferred<String>()
        val seq = harness.beginLoad()
        val job = async { harness.load(seq, gate) }
        gate.complete("only")
        job.await()
        assertEquals("only", harness.published)
    }

    @Test
    fun `a superseded load publishes nothing at all`() = runBlocking {
        val harness = LoadHarness()
        val gate = CompletableDeferred<String>()
        val seq = harness.beginLoad()
        val job = async { harness.load(seq, gate) }
        harness.beginLoad() // a newer load supersedes it
        gate.complete("stale")
        job.await()
        assertNull(harness.published)
    }
}
