package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

// DEEP-FIX (DL-116): split out of BalanceStore.kt — contents identical, same package.
@Entity(tableName = "history_entries", primaryKeys = ["chainId", "account", "entryKey"])
data class HistoryEntity(
    val chainId: Long,
    val account: String,
    /** tx hash for plain transactions; "hash:tt:contract:index" for token transfers. */
    val entryKey: String,
    val hash: String,
    /** Null when the source gave no usable timestamp (AUD-050):
     *  the row is real, its date is unknown — never epoch 0. */
    val timestampMillis: Long?,
    val fromAddr: String,
    val toAddr: String?,
    /** Native wei for transactions; raw token units for transfers. */
    val valueRaw: String,
    val feeWei: String?,
    val status: String,
    val method: String?,
    val kind: String,
    val tokenContract: String?,
    val tokenSymbol: String?,
    val tokenDecimals: Int?,
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries WHERE chainId = :chainId AND account = :account ORDER BY timestampMillis DESC LIMIT 200")
    suspend fun forAccount(chainId: Long, account: String): List<HistoryEntity>

    /** G30: the backfill reads the account's full held corpus (no page
     *  limit) — the 200-row cap above is a display concern. */
    @Query("SELECT * FROM history_entries WHERE chainId = :chainId AND account = :account ORDER BY timestampMillis ASC")
    suspend fun allForAccount(chainId: Long, account: String): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<HistoryEntity>)

    /** AUD-024: drop token-transfer rows written under the old
     *  positional entry keys (hash:tt:contract:index — exactly
     *  three ':' separators). Stable keys carry six, so the
     *  shapes never collide; without this, rows duplicated by
     *  the old scheme would linger beside their re-keyed twins. */
    @Query(
        "DELETE FROM history_entries WHERE chainId = :chainId AND account = :account " +
            "AND kind = 'TOKEN_TRANSFER' " +
            "AND (LENGTH(entryKey) - LENGTH(REPLACE(entryKey, ':', ''))) = 3",
    )
    suspend fun deleteLegacyPositionalTransferKeys(chainId: Long, account: String)
}
