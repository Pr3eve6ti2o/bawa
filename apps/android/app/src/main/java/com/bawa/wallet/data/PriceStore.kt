package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

// DEEP-FIX (DL-116): split out of BalanceStore.kt — contents identical, same package.
@Entity(tableName = "prices", primaryKeys = ["chainId", "contract"])
data class PriceEntity(
    val chainId: Long,
    /** "native" or the token contract address (lowercase). */
    val contract: String,
    val usdPrice: String,
    val updatedAtMillis: Long,
)

@Dao
interface PriceDao {
    @Query("SELECT * FROM prices WHERE chainId = :chainId")
    suspend fun forChain(chainId: Long): List<PriceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(prices: List<PriceEntity>)

    /** DEEP-FIX (DL-117): a removed token's cached price row
     *  goes with it (the removal path already deleted its
     *  balance rows, AUD-023 — the price row lingered). */
    @Query("DELETE FROM prices WHERE chainId = :chainId AND contract = :contract")
    suspend fun deleteFor(chainId: Long, contract: String)
}
