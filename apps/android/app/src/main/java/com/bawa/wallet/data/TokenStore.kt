package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// DEEP-FIX (DL-116): split out of BalanceStore.kt — contents identical, same package.
@Entity(tableName = "custom_tokens", primaryKeys = ["chainId", "contract"])
data class CustomTokenEntity(
    val chainId: Long,
    /** Lowercase contract address. */
    val contract: String,
    val symbol: String,
    val name: String,
    val decimals: Int,
    val addedAtMillis: Long,
)

@Dao
interface CustomTokenDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(token: CustomTokenEntity)

    @Query("SELECT * FROM custom_tokens ORDER BY chainId, symbol")
    suspend fun all(): List<CustomTokenEntity>

    @Query("SELECT * FROM custom_tokens ORDER BY chainId, symbol")
    fun observeAll(): Flow<List<CustomTokenEntity>>

    @Query("DELETE FROM custom_tokens WHERE chainId = :chainId AND contract = :contract")
    suspend fun remove(chainId: Long, contract: String)
}
