package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// DEEP-FIX (DL-116): split out of BalanceStore.kt — contents identical, same package.
/**
 * U8: one snapshot of the displayed portfolio total, taken on a
 * successful refresh. Keyed by account ADDRESS (the balances /
 * history precedent — an account index alone would collide with
 * a previous wallet's snapshots after a re-create, since index 0
 * exists in every wallet); the index is stored too, per the
 * wave-3 report's schema. All policy (throttle, prune, baseline)
 * lives in [PortfolioSnapshotPolicy]; this table is just storage.
 */
@Entity(tableName = "portfolio_snapshots", primaryKeys = ["account", "timestampMillis"])
data class PortfolioSnapshotEntity(
    /** The account's EVM address, as used by the balances table. */
    val account: String,
    val accountIndex: Int,
    val timestampMillis: Long,
    /** Total portfolio value in USD, decimal string (PriceEntity precedent). */
    val totalUsd: String,
)

@Dao
interface PortfolioSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: PortfolioSnapshotEntity)

    @Query("SELECT * FROM portfolio_snapshots WHERE account = :account ORDER BY timestampMillis ASC")
    suspend fun forAccount(account: String): List<PortfolioSnapshotEntity>

    @Query("SELECT MAX(timestampMillis) FROM portfolio_snapshots WHERE account = :account")
    suspend fun latestTs(account: String): Long?

    @Query("DELETE FROM portfolio_snapshots WHERE account = :account AND timestampMillis < :cutoffMillis")
    suspend fun deleteOlderThan(account: String, cutoffMillis: Long)
}


/**
 * U11: a user's own metadata for one transaction — a free-text
 * note plus an optional category from [com.bawa.wallet.history.TxNotes.CATEGORIES]
 * (the Edge pattern). Keyed by account ADDRESS + chain + tx hash
 * (the history precedent: history is per-account, and an account
 * index alone would collide across wallet re-creation). Local
 * only by construction: nothing in the app syncs this table
 * anywhere.
 */
@Entity(tableName = "tx_notes", primaryKeys = ["account", "chainId", "txHash"])
data class TxNoteEntity(
    /** The account's EVM address, lowercase. */
    val account: String,
    val chainId: Long,
    /** Lowercase tx hash. */
    val txHash: String,
    val note: String,
    /** One of TxNotes.CATEGORIES, or "" for none. */
    val category: String,
    val updatedAtMillis: Long,
)

@Dao
interface TxNoteDao {
    @Query("SELECT * FROM tx_notes WHERE account = :account")
    fun observeForAccount(account: String): Flow<List<TxNoteEntity>>

    @Query("SELECT * FROM tx_notes WHERE account = :account")
    suspend fun forAccount(account: String): List<TxNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: TxNoteEntity)

    @Query("DELETE FROM tx_notes WHERE account = :account AND chainId = :chainId AND txHash = :txHash")
    suspend fun delete(account: String, chainId: Long, txHash: String)
}
