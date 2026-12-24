package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * U8 exit check (storage half): snapshots are keyed per account —
 * one account's points, latest timestamp and pruning never leak
 * into another's (a P&L baseline from a different account would
 * be a fabricated figure). In-memory Room, the RoomCacheTest
 * pattern.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PortfolioSnapshotDaoTest {

    private lateinit var db: AppDatabase

    private val accountA = "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val accountB = "0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    private val day = 24L * 60 * 60 * 1000

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    private fun snap(account: String, index: Int, ts: Long, total: String) =
        PortfolioSnapshotEntity(account, index, ts, total)

    @Test
    fun roundTripPerAccount() = runBlocking {
        val dao = db.portfolioSnapshotDao()
        val t0 = 1_700_000_000_000L
        dao.insert(snap(accountA, 0, t0, "100.5"))
        dao.insert(snap(accountA, 0, t0 + day, "110.25"))
        dao.insert(snap(accountB, 1, t0, "999"))

        val a = dao.forAccount(accountA)
        assertEquals(2, a.size)
        assertEquals("100.5", a[0].totalUsd) // ascending by ts
        assertEquals("110.25", a[1].totalUsd)
        assertEquals(0, a[0].accountIndex)

        val b = dao.forAccount(accountB)
        assertEquals(1, b.size)
        assertEquals("999", b[0].totalUsd)
        assertEquals(1, b[0].accountIndex)
    }

    @Test
    fun latestTsIsPerAccount() = runBlocking {
        val dao = db.portfolioSnapshotDao()
        val t0 = 1_700_000_000_000L
        assertNull(dao.latestTs(accountA))
        dao.insert(snap(accountA, 0, t0, "1"))
        dao.insert(snap(accountA, 0, t0 + day, "2"))
        dao.insert(snap(accountB, 1, t0 + 10 * day, "3"))
        assertEquals(t0 + day, dao.latestTs(accountA))
        assertEquals(t0 + 10 * day, dao.latestTs(accountB))
    }

    @Test
    fun pruneDeletesOnlyOlderThanCutoffForThatAccount() = runBlocking {
        val dao = db.portfolioSnapshotDao()
        val now = 1_700_000_000_000L
        val cutoff = PortfolioSnapshotPolicy.pruneBeforeMillis(now)
        dao.insert(snap(accountA, 0, cutoff - 1, "old")) // pruned: ts < cutoff
        dao.insert(snap(accountA, 0, cutoff, "edge")) // kept: exactly 30 days old
        dao.insert(snap(accountA, 0, now, "fresh")) // kept
        dao.insert(snap(accountB, 1, cutoff - 1, "other-account-old")) // kept: prune is per account

        dao.deleteOlderThan(accountA, cutoff)

        assertEquals(listOf("edge", "fresh"), dao.forAccount(accountA).map { it.totalUsd })
        assertEquals(1, dao.forAccount(accountB).size)
    }
}
