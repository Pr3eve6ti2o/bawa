package com.bawa.wallet.data

// Transaction history lookups. Live history comes from
// LiveHistoryRepository (Step 5/6 network stack). No transaction is
// ever invented: without a provider the only answer is Unavailable.
// Statuses stay distinct — pending, included, confirmed, failed and
// replaced are never merged.
data class TransactionRecord(
    val hash: String,
    val chainId: String,
    val status: TransactionStatus,
    /** Explorer URL for the hash, when the chain has a pattern. */
    val explorerUrl: String?
)

enum class TransactionStatus { Pending, Included, Confirmed, Failed, Replaced }

sealed interface HistoryResult {
    data class Available(val transactions: List<TransactionRecord>) : HistoryResult
    data class Unavailable(val reason: String) : HistoryResult
}

interface HistoryRepository {
    suspend fun history(chainId: String, address: String): HistoryResult
    suspend fun lookup(chainId: String, txHash: String): HistoryResult
}
