package com.bawa.wallet.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * DEEP-LEVEL F-01 (High) + F-02 (Medium), ui-core audit: the
 * portfolio refresh's publish-time owner guard.
 *
 * F-01: `rebuildAssets` checked the owner once at entry
 * (AUD-017), then `updatePricesAndTotal` suspended through
 * the price fetches and republished `_assets` / `_totalUsd`
 * and ran `recordSnapshotAndPnl()` unconditionally — an
 * account switch mid-fetch snapshotted the previous
 * account's total under the new account. F-02: `refreshAll`'s
 * catch set `_lastRefreshFailed` unconditionally and
 * swallowed CancellationException.
 *
 * LIMITATION, recorded honestly: WalletViewModel itself
 * cannot be constructed in a pure JVM test (it requires the
 * Android Application, Room and the live services), so the
 * interleavings are reproduced against a harness that runs
 * the SAME production publish decision the ViewModel now
 * calls — [PortfolioPublishPolicy.mayPublish] at the same
 * publish boundaries, and refreshAll's exact catch structure
 * (cancellation rethrown, failure publish owner-guarded).
 * Every interleaving test below fails by construction if
 * the publish-time check is removed (the harness would
 * publish unconditionally, exactly the pre-fix logic): the
 * stale figures / stale snapshot / stale failure flag would
 * land and the assertions would break.
 */
class PortfolioPublishPolicyTest {

    private val addrA = "0xAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    private val addrB = "0xBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"

    // ---- the guard itself -----------------------------------

    @Test
    fun `the account on screen may publish`() {
        assertTrue(PortfolioPublishPolicy.mayPublish(addrA, addrA))
    }

    @Test
    fun `a switched account may not publish`() {
        assertFalse(PortfolioPublishPolicy.mayPublish(addrA, addrB))
    }

    @Test
    fun `no account on screen may not publish`() {
        assertFalse(PortfolioPublishPolicy.mayPublish(addrA, null))
    }

    @Test
    fun `the publish check matches the AUD-017 entry guard's case rule`() {
        // The entry guard compares ignoreCase; the publish
        // re-check must accept exactly the same owner spellings.
        assertTrue(
            PortfolioPublishPolicy.mayPublish(
                "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", addrA,
            ),
        )
    }

    // ---- F-01: the switch-mid-fetch interleaving ------------

    /** A price fetcher with a controllable suspension point. */
    private class FakePriceFetcher {
        val gate = CompletableDeferred<BigDecimal>()
        suspend fun fetchTotal(): BigDecimal = gate.await()
    }

    /**
     * The updatePricesAndTotal publish boundary, reduced to
     * its decision structure: suspend through the fetch, then
     * publish rows + total and record the snapshot — each
     * only past the publish-time owner re-check.
     */
    private inner class PortfolioHarness {
        var currentAddress: String? = addrA
        var publishedTotal: BigDecimal? = null
        var seedPublished: Boolean = false
        val snapshots = mutableListOf<Pair<String?, BigDecimal?>>()

        suspend fun updatePricesAndTotal(owner: String, fetcher: FakePriceFetcher) {
            val total = fetcher.fetchTotal()
            if (!PortfolioPublishPolicy.mayPublish(owner, currentAddress)) return
            publishedTotal = total
            // recordSnapshotAndPnl: reads the CURRENT address
            // with the just-published total — the corruption
            // pairing this guard exists to prevent.
            snapshots += currentAddress to publishedTotal
        }

        suspend fun seedFromCache(owner: String, cacheRead: FakePriceFetcher) {
            cacheRead.fetchTotal()
            if (!PortfolioPublishPolicy.mayPublish(owner, currentAddress)) return
            seedPublished = true
        }

        var lastRefreshFailed: Boolean = false

        /** refreshAll's catch structure, verbatim in shape. */
        suspend fun refreshAll(owner: String, body: suspend () -> Unit) {
            try {
                body()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (PortfolioPublishPolicy.mayPublish(owner, currentAddress)) {
                    lastRefreshFailed = true
                }
            }
        }
    }

    @Test
    fun `a switch mid-fetch publishes nothing and snapshots nothing`() = runBlocking {
        val harness = PortfolioHarness()
        val fetcher = FakePriceFetcher()
        val job = async { harness.updatePricesAndTotal(addrA, fetcher) }
        // The fetch is in flight; the user switches account.
        harness.currentAddress = addrB
        fetcher.gate.complete(BigDecimal("1234.56"))
        job.await()
        assertNull(harness.publishedTotal)
        // Above all: A's total was NOT snapshotted under B.
        assertTrue(harness.snapshots.isEmpty())
    }

    @Test
    fun `no switch publishes and snapshots under the owner`() = runBlocking {
        val harness = PortfolioHarness()
        val fetcher = FakePriceFetcher()
        val job = async { harness.updatePricesAndTotal(addrA, fetcher) }
        fetcher.gate.complete(BigDecimal("1234.56"))
        job.await()
        assertEquals(BigDecimal("1234.56"), harness.publishedTotal)
        assertEquals(listOf(addrA to BigDecimal("1234.56")), harness.snapshots)
    }

    @Test
    fun `a switch during the cache read blocks the seed publish`() = runBlocking {
        val harness = PortfolioHarness()
        val fetcher = FakePriceFetcher()
        val job = async { harness.seedFromCache(addrA, fetcher) }
        harness.currentAddress = addrB
        fetcher.gate.complete(BigDecimal("10"))
        job.await()
        assertFalse(harness.seedPublished)
    }

    // ---- F-02: the failure leg -------------------------------

    @Test
    fun `a stale account's failed refresh does not mark the new account failed`() =
        runBlocking {
            val harness = PortfolioHarness()
            val gate = CompletableDeferred<Unit>()
            val job = async {
                harness.refreshAll(addrA) {
                    gate.await()
                    throw IllegalStateException("rpc down")
                }
            }
            harness.currentAddress = addrB
            gate.complete(Unit)
            job.await()
            assertFalse(harness.lastRefreshFailed)
        }

    @Test
    fun `the current account's failed refresh marks it failed`() = runBlocking {
        val harness = PortfolioHarness()
        harness.refreshAll(addrA) { throw IllegalStateException("rpc down") }
        assertTrue(harness.lastRefreshFailed)
    }

    @Test
    fun `cancellation propagates and is never recorded as a failure`() = runBlocking {
        val harness = PortfolioHarness()
        val gate = CompletableDeferred<Unit>()
        val job = async {
            harness.refreshAll(addrA) { gate.await() }
        }
        job.cancel()
        try {
            job.await()
            fail("cancellation must propagate out of refreshAll")
        } catch (e: CancellationException) {
            // Expected: propagated, not swallowed into the flag.
        }
        assertTrue(job.isCancelled)
        assertFalse(harness.lastRefreshFailed)
    }
}
