package com.bawa.wallet.data

import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * U11: tx_notes storage — per-account isolation (notes are
 * per-account, like history), upsert-replaces, and targeted
 * delete. In-memory Room on Robolectric, the
 * PortfolioSnapshotDaoTest pattern.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TxNoteDaoTest {

    private lateinit var db: AppDatabase

    private val accountA = "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val accountB = "0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    private val hash = "0xabcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun note(account: String, text: String, category: String = "") =
        TxNoteEntity(account, 8453, hash, text, category, 1_000)

    @Test
    fun notesAreIsolatedPerAccount() = runBlocking {
        db.txNoteDao().upsert(note(accountA, "A's note", "Income"))
        db.txNoteDao().upsert(note(accountB, "B's note"))

        val a = db.txNoteDao().forAccount(accountA)
        val b = db.txNoteDao().forAccount(accountB)
        assertEquals(1, a.size)
        assertEquals("A's note", a[0].note)
        assertEquals("Income", a[0].category)
        assertEquals(1, b.size)
        assertEquals("B's note", b[0].note)
        // A third account sees nothing.
        assertTrue(db.txNoteDao().forAccount("0xcccc").isEmpty())
    }

    @Test
    fun upsertReplacesTheExistingNote() = runBlocking {
        db.txNoteDao().upsert(note(accountA, "first"))
        db.txNoteDao().upsert(note(accountA, "second", "Expense"))
        val rows = db.txNoteDao().forAccount(accountA)
        assertEquals(1, rows.size)
        assertEquals("second", rows[0].note)
        assertEquals("Expense", rows[0].category)
    }

    @Test
    fun deleteRemovesOnlyThatAccountsRow() = runBlocking {
        db.txNoteDao().upsert(note(accountA, "A"))
        db.txNoteDao().upsert(note(accountB, "B"))
        db.txNoteDao().delete(accountA, 8453, hash)
        assertTrue(db.txNoteDao().forAccount(accountA).isEmpty())
        assertEquals(1, db.txNoteDao().forAccount(accountB).size)
    }

    @Test
    fun sameHashOnAnotherChainIsADifferentNote() = runBlocking {
        db.txNoteDao().upsert(note(accountA, "on Base"))
        db.txNoteDao().upsert(TxNoteEntity(accountA, 1, hash, "on Ethereum", "", 2_000))
        assertEquals(2, db.txNoteDao().forAccount(accountA).size)
    }
}
