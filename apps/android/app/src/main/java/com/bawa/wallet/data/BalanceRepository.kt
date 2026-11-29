package com.bawa.wallet.data

// Balance lookups. Live balances come from LiveBalanceRepository
// (Step 5/6 network stack); the contract here is the interface the
// ViewModel reads. No balance is ever invented: without a provider
// the only answer is Unavailable, never $0.00.
sealed interface BalanceResult {
    data class Available(
        /** Raw balance in the asset's smallest unit. */
        val rawAmount: String,
        val decimals: Int
    ) : BalanceResult

    data class Unavailable(val reason: String) : BalanceResult
}

interface BalanceRepository {
    suspend fun balance(chainId: String, address: String): BalanceResult
}
