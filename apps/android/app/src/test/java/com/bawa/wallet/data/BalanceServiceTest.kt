package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.FakeRpc
import com.bawa.wallet.chains.Hex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigInteger
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEEP-LEVEL data/engine F3: BalanceService.refresh's per-chain
 * catch used to be a bare `catch (e: Exception)` — it collapsed
 * every failure to false AND swallowed CancellationException, so
 * cancelling the refresh scope did not stop the work until every
 * chain had finished. The never-fail contract for ordinary
 * failures is intentional and stays; cancellation now propagates.
 * The fake rpcFor throws before any chain work begins (refreshChain
 * invokes it outside its internal runCatching blocks), which is
 * exactly the path that reached the old bare catch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BalanceServiceTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    private val account = "0xabc0000000000000000000000000000000000001"

    @Test
    fun refreshPropagatesCancellationInsteadOfCollapsingItToFalse() {
        val service = BalanceService(db, rpcFor = { throw CancellationException("cancelled by test") })
        assertThrows(CancellationException::class.java) {
            runBlocking {
                service.refresh(account, chains = listOf(Chain.ETHEREUM))
            }
        }
    }

    @Test
    fun refreshStillCollapsesAnOrdinaryChainFailureToFalse() = runBlocking {
        // The never-fail contract, pinned: an ordinary per-chain
        // failure still reports false for that chain instead of
        // throwing out of refresh.
        val service = BalanceService(db, rpcFor = { throw IllegalStateException("rpc down") })
        val outcomes = service.refresh(account, chains = listOf(Chain.ETHEREUM))
        assertEquals(mapOf(1L to false), outcomes)
    }

    // ---- JOB5-WAVE3J1 (T-06 remainder): AUD-022 partial decode ----

    private val usdc = TokenRef(
        1L, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48", "USDC", 6,
    )
    private val dai = TokenRef(
        1L, "0x6b175474e89094c44da98b954eedeac495271d0f", "DAI", 18,
    )

    /**
     * Encodes an aggregate3 result — (bool,bytes)[] — for the
     * given (success, value) legs, in the shape
     * [com.bawa.wallet.chains.Multicall3.decodeAggregate3Result]
     * reads. A failed leg carries empty return data, exactly as
     * Multicall3 reports an allowFailure sub-call that reverted.
     */
    private fun aggregateResult(vararg legs: Pair<Boolean, BigInteger?>): String {
        fun word(v: BigInteger) = Hex.uintWord(v)
        val datas = legs.map { (success, value) ->
            if (success && value != null) Hex.uintWord(value) else ""
        }
        val sb = StringBuilder("0x")
        sb.append(word(BigInteger.valueOf(32)))
        sb.append(word(BigInteger.valueOf(legs.size.toLong())))
        var offset = legs.size * 32
        val tuples = legs.mapIndexed { i, (success, _) ->
            val dataHex = datas[i]
            val tuple = StringBuilder()
            tuple.append(word(if (success) BigInteger.ONE else BigInteger.ZERO))
            tuple.append(word(BigInteger.valueOf(64)))
            tuple.append(word(BigInteger.valueOf((dataHex.length / 2).toLong())))
            tuple.append(dataHex.padEnd(64, '0'))
            tuple.toString()
        }
        for (tuple in tuples) {
            sb.append(word(BigInteger.valueOf(offset.toLong())))
            offset += tuple.length / 2
        }
        tuples.forEach { sb.append(it) }
        return sb.toString()
    }

    /** A BalanceService whose only RPC is the FakeRpc multicall. */
    private fun multicallService(resultHex: String): BalanceService {
        val fake = FakeRpc()
        fake.handler = { recorded ->
            when (recorded.method) {
                "eth_chainId" -> JsonPrimitive("0x1")
                "eth_call" -> JsonPrimitive(resultHex)
                else -> throw IllegalStateException("unexpected method ${recorded.method}")
            }
        }
        return BalanceService(db, rpcFor = { fake.client(it) })
    }

    private suspend fun seedStaleRows() {
        db.balanceDao().upsertAll(
            listOf(
                BalanceEntity(1L, account, "", "ETH", 18, "999", 111L),
                BalanceEntity(1L, account, usdc.contract, "USDC", 6, "888", 111L),
                BalanceEntity(1L, account, dai.contract, "DAI", 18, "777", 111L),
            ),
        )
    }

    private suspend fun rowsByContract(): Map<String, BalanceEntity> =
        db.balanceDao().forAccount(account)
            .filter { it.chainId == 1L }
            .associateBy { it.tokenContract }

    @Test
    fun partialMulticallDecodeReportsFalseKeepsDecodedRowsAndEvictsTheFailedToken() = runBlocking {
        // AUD-022: native and USDC decode, the DAI sub-call
        // fails. The chain must report partial failure (false),
        // the decoded rows must be written fresh, and the failed
        // token's stale row must be EVICTED — never left posing
        // as a freshly fetched figure.
        seedStaleRows()
        val service = multicallService(
            aggregateResult(
                true to BigInteger.valueOf(1000),
                true to BigInteger.valueOf(500),
                false to null,
            ),
        )
        val outcomes = service.refresh(account, tokens = listOf(usdc, dai), chains = listOf(Chain.ETHEREUM))
        assertEquals(mapOf(1L to false), outcomes)
        val rows = rowsByContract()
        assertEquals("1000", rows[""]?.balanceRaw)
        assertEquals("500", rows[usdc.contract]?.balanceRaw)
        assertNull(
            "a failed token sub-call must evict the stale row (AUD-022)",
            rows[dai.contract],
        )
    }

    @Test
    fun fullyDecodedMulticallReportsTrueAndWritesEveryRow() = runBlocking {
        seedStaleRows()
        val service = multicallService(
            aggregateResult(
                true to BigInteger.valueOf(1000),
                true to BigInteger.valueOf(500),
                true to BigInteger.valueOf(700),
            ),
        )
        val outcomes = service.refresh(account, tokens = listOf(usdc, dai), chains = listOf(Chain.ETHEREUM))
        assertEquals(mapOf(1L to true), outcomes)
        val rows = rowsByContract()
        assertEquals("1000", rows[""]?.balanceRaw)
        assertEquals("500", rows[usdc.contract]?.balanceRaw)
        assertEquals("700", rows[dai.contract]?.balanceRaw)
        assertTrue(rows.values.all { it.updatedAtMillis > 111L })
    }

    @Test
    fun offlineRefreshKeepsEveryCachedRow() = runBlocking {
        // ANATOMYFIX VH-646: airplane mode — Multicall3 and
        // every fallback read fail. The cached rows are the
        // last-known figures and must survive; evicting them
        // collapsed the Home total to $0.00. Chain reports
        // false (failed), rows unchanged.
        seedStaleRows()
        val fake = FakeRpc()
        fake.handler = { throw IllegalStateException("offline") }
        val service = BalanceService(db, rpcFor = { fake.client(it) })
        val outcomes = service.refresh(
            account, tokens = listOf(usdc, dai), chains = listOf(Chain.ETHEREUM),
        )
        assertEquals(mapOf(1L to false), outcomes)
        val rows = rowsByContract()
        assertEquals("999", rows[""]?.balanceRaw)
        assertEquals("888", rows[usdc.contract]?.balanceRaw)
        assertEquals("777", rows[dai.contract]?.balanceRaw)
    }

    @Test
    fun failedNativeDecodeEvictsTheStaleNativeRow() = runBlocking {
        // FAIL-BEFORE PROOF — JOB5-WAVE3J1 newly-proven finding
        // (data/engine F4, the AUD-022 asymmetry): the CORRECT
        // behaviour is that a failed native sub-call evicts the
        // stale native row, exactly as a failed token sub-call
        // evicts the stale token row (pinned above). The current
        // BalanceService.refreshChain sets partial = true for the
        // native leg but never deletes its row, so the stale
        // "999" row survives below and this test FAILS on the
        // current code by construction. It is the fail-before
        // proof for the coordinator to route as a production
        // fix; this wave edits no production code.
        seedStaleRows()
        val service = multicallService(
            aggregateResult(
                false to null,
                true to BigInteger.valueOf(500),
                true to BigInteger.valueOf(700),
            ),
        )
        val outcomes = service.refresh(account, tokens = listOf(usdc, dai), chains = listOf(Chain.ETHEREUM))
        assertFalse(outcomes.getValue(1L))
        val rows = rowsByContract()
        assertEquals("500", rows[usdc.contract]?.balanceRaw)
        assertNull(
            "a failed native sub-call must evict the stale native row, " +
                "asymmetrically left in place today (data/engine F4)",
            rows[""],
        )
    }
}
