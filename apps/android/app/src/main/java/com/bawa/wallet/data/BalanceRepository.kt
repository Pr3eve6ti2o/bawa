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

    /**
     * Token balances for a chain, as (token, balance) pairs.
     * 1D-F18: the default is empty, so an implementation without a
     * token source answers no token balances through the contract —
     * the ViewModel used to reach this only via a cast to
     * LiveBalanceRepository, which silently skipped the leg for any
     * other implementation. Live balances override this.
     */
    suspend fun tokenBalances(
        chainId: String,
        address: String
    ): List<Pair<TokenRecord, BalanceResult>> = emptyList()
}
