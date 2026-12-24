package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** A token to track balances for (chain + contract + display metadata). */
data class TokenRef(
    val chainId: Long,
    val contract: String,
    val symbol: String,
    val decimals: Int,
)

@Entity(tableName = "balances", primaryKeys = ["chainId", "account", "tokenContract"])
data class BalanceEntity(
    val chainId: Long,
    val account: String,
    /** Empty string = the chain's native coin. */
    val tokenContract: String,
    val symbol: String,
    val decimals: Int,
    /** Raw balance in the token's smallest unit, as a decimal string. */
    val balanceRaw: String,
    val updatedAtMillis: Long,
)

@Dao
interface BalanceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(balances: List<BalanceEntity>)

    @Query("SELECT * FROM balances WHERE account = :account ORDER BY chainId, symbol")
    fun observeForAccount(account: String): Flow<List<BalanceEntity>>

    @Query("SELECT * FROM balances WHERE account = :account ORDER BY chainId, symbol")
    suspend fun forAccount(account: String): List<BalanceEntity>

    /** DEEP-FIX (DL-111): the AUD-023 eviction's row source,
     *  scoped to the chain being refreshed — the eviction used
     *  to load every balance row the account has on every
     *  chain and filter in memory. */
    @Query("SELECT * FROM balances WHERE account = :account AND chainId = :chainId")
    suspend fun forAccountChain(account: String, chainId: Long): List<BalanceEntity>

    /** AUD-023: evict one token's balance row for one account. */
    @Query("DELETE FROM balances WHERE chainId = :chainId AND account = :account AND tokenContract = :contract")
    suspend fun deleteForToken(chainId: Long, account: String, contract: String)

    /** AUD-023: evict one token's balance rows for every account
     *  (the token-removal path holds no account list). */
    @Query("DELETE FROM balances WHERE chainId = :chainId AND tokenContract = :contract")
    suspend fun deleteForTokenAllAccounts(chainId: Long, contract: String)
}
