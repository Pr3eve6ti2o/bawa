package com.bawa.wallet.data

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Multicall3
import com.bawa.wallet.chains.RpcClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow

/**
 * Cache-first portfolio (SPEC.md speed requirement):
 * - Reads come from Room only, so the UI paints instantly from cache.
 * - [refresh] fetches fresh balances with ONE Multicall3 aggregate3 call per
 *   chain (native + every tracked token batched) and writes results to Room,
 *   which re-emits to observers.
 */
class BalanceService(
    private val db: AppDatabase,
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
) {
    fun observeBalances(account: String): Flow<List<BalanceEntity>> =
        db.balanceDao().observeForAccount(account.lowercase())

    suspend fun cachedBalances(account: String): List<BalanceEntity> =
        db.balanceDao().forAccount(account.lowercase())

    /**
     * Refreshes [account] on all chains (or [chains] if given). A chain that
     * fails outright is skipped — its cached values stay. Returns per-chain
     * success, where success now means every requested read decoded
     * (AUD-022: a partially-decoded chain reports false).
     */
    suspend fun refresh(
        account: String,
        tokens: List<TokenRef> = emptyList(),
        chains: List<Chain> = Chain.ALL,
    ): Map<Long, Boolean> = coroutineScope {
        val accountLower = account.lowercase()
        // WB-12: capped, shuffled fan-out — not every chain
        // endpoint is asked about this address in one burst,
        // and chain order is not a stable fingerprint. The
        // cache-first UI has already painted; this bounds
        // background freshness to PrivacySplitting.waves().
        val gate = kotlinx.coroutines.sync.Semaphore(
            com.bawa.wallet.net.PrivacySplitting.MAX_CONCURRENT,
        )
        val ordered = com.bawa.wallet.net.PrivacySplitting.shuffled(
            chains, System.currentTimeMillis(),
        )
        ordered.map { chain ->
            async {
                gate.acquire()
                try {
                chain.chainId to try {
                    val ok = refreshChain(chain, accountLower, tokens.filter { it.chainId == chain.chainId })
                    if (!ok) {
                        // DEEP-LEVEL data/engine F3: a partially
                        // decoded chain is a field failure someone
                        // may need to diagnose, so it leaves a
                        // trace. The never-fail contract is
                        // unchanged: the chain still reports
                        // false and its cached values stay.
                        android.util.Log.w(
                            "BalanceService",
                            "refresh incomplete for chain ${chain.name} (${chain.chainId})",
                        )
                    }
                    ok
                } catch (e: CancellationException) {
                    // Cancellation is not a chain failure: it
                    // propagates, so the caller's scope actually
                    // stops instead of working through every
                    // remaining chain. (DEEP-LEVEL data/engine
                    // F3: the bare Exception catch below used to
                    // swallow this too.)
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w(
                        "BalanceService",
                        "refresh failed for chain ${chain.name} (${chain.chainId}): ${e.javaClass.simpleName}",
                    )
                    false
                }
                } finally {
                    gate.release()
                }
            }
        }.awaitAll().toMap()
    }

    /**
     * Returns true only when every requested read decoded.
     * AUD-022: a Multicall3 sub-call that fails (allowFailure)
     * decodes to null; the old code simply didn't write that
     * token, so its previous Room row survived and kept
     * displaying as if freshly fetched while the chain reported
     * success. Now a failed token read deletes the stale row
     * (no figure is shown for it, rather than a stale one) and
     * the chain reports partial failure. AUD-023: rows for
     * tokens no longer in the tracked set are evicted here too.
     */
    private suspend fun refreshChain(chain: Chain, account: String, tokens: List<TokenRef>): Boolean {
        val rpc = rpcFor(chain)
        val now = System.currentTimeMillis()
        var partial = false
        val entities = mutableListOf<BalanceEntity>()
        fun addEntity(contract: String, symbol: String, decimals: Int, raw: java.math.BigInteger) {
            entities.add(
                BalanceEntity(
                    chainId = chain.chainId, account = account,
                    tokenContract = contract,
                    symbol = symbol, decimals = decimals,
                    balanceRaw = raw.toString(), updatedAtMillis = now,
                ),
            )
        }

        // JOB5-WAVE4A: the runCatching blocks in this function
        // wrap suspend RPC reads — a CancellationException from
        // one must propagate (house pattern), not collapse into
        // "the read failed" and keep the cancelled refresh
        // working through the fallback and the remaining reads.
        val multicallOk = runCatching {
            val calls = mutableListOf<Multicall3.Call3>()
            calls.add(Multicall3.getEthBalanceCall(account))
            tokens.forEach { calls.add(Multicall3.balanceOfCall(it.contract, account)) }
            val resultHex = rpc.ethCall(Multicall3.ADDRESS, Multicall3.encodeAggregate3(calls))
            val results = Multicall3.decodeAggregate3Result(resultHex)
            require(results.size == calls.size) { "multicall result count mismatch on ${chain.name}" }
            val native = Multicall3.decodeUint256(results[0])
            if (native == null) {
                // JOB5-WAVE3K data/engine F4: a failed native
                // decode gets the same AUD-022 treatment as a
                // failed token decode — evict the stale native
                // row (its tokenContract is "") instead of
                // leaving it to pose as freshly fetched.
                partial = true
                db.balanceDao().deleteForToken(chain.chainId, account, "")
            }
            native?.let {
                addEntity("", chain.nativeSymbol, chain.nativeDecimals, it)
            }
            tokens.forEachIndexed { i, token ->
                val balance = Multicall3.decodeUint256(results[i + 1])
                if (balance == null) {
                    // AUD-022: failed sub-call — evict the stale
                    // row instead of leaving it to pose as fresh.
                    partial = true
                    db.balanceDao().deleteForToken(
                        chain.chainId, account, token.contract.lowercase(),
                    )
                } else {
                    addEntity(token.contract.lowercase(), token.symbol, token.decimals, balance)
                }
            }
        }.onFailure { if (it is CancellationException) throw it }.isSuccess

        if (!multicallOk) {
            // B25 fallback: chains without Multicall3 (some custom
            // networks) are read with individual calls instead of
            // being skipped entirely.
            entities.clear()
            // DL-110: the fallback re-reads EVERYTHING (native +
            // all tokens), so a partial flag earned inside the
            // abandoned Multicall attempt must not survive into
            // it — a fully successful fallback reports success.
            // Any fallback failure sets the flag again below.
            partial = false
            val native = runCatching { rpc.getBalance(account) }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
            // ANATOMYFIX VH-646: eviction decisions wait until
            // every fallback read has run. AUD-022 evicts a
            // stale row when the chain ANSWERED and a leg
            // failed; offline every leg fails, and evicting
            // then wiped the whole cache and collapsed the
            // total to $0.00. BalanceRefreshPolicy: a failed
            // leg evicts only when another leg succeeded,
            // proving reachability.
            val tokenBalances = tokens.map { token ->
                val call = Multicall3.balanceOfCall(token.contract, account)
                val data = "0x" + call.callData.joinToString("") { "%02x".format(it) }
                token to runCatching { rpc.ethCall(token.contract, data) }
                    .onFailure { if (it is CancellationException) throw it }.getOrNull()?.let { hex ->
                    val result = Multicall3.Result(true, com.bawa.wallet.chains.Hex.hexToBytes(hex))
                    Multicall3.decodeUint256(result)
                }
            }
            val anyReadSucceeded = native != null ||
                tokenBalances.any { it.second != null }
            if (native == null) {
                partial = true
                if (BalanceRefreshPolicy.evictAfterFallbackFailure(anyReadSucceeded)) {
                    db.balanceDao().deleteForToken(chain.chainId, account, "")
                }
            } else {
                addEntity("", chain.nativeSymbol, chain.nativeDecimals, native)
            }
            tokenBalances.forEach { (token, balance) ->
                if (balance == null) {
                    partial = true
                    if (BalanceRefreshPolicy.evictAfterFallbackFailure(anyReadSucceeded)) {
                        db.balanceDao().deleteForToken(
                            chain.chainId, account, token.contract.lowercase(),
                        )
                    }
                } else {
                    addEntity(token.contract.lowercase(), token.symbol, token.decimals, balance)
                }
            }
        }
        if (entities.isNotEmpty()) db.balanceDao().upsertAll(entities)
        // AUD-023: evict rows for tokens this account no longer
        // tracks on this chain (removed/untracked tokens kept
        // their rows forever under the upsert-only design). Only
        // when the caller passed a tracked set at all — an
        // empty set means the account tracks no tokens (the
        // background worker passes the account's tracked set
        // too, since DEEP-LEVEL data/engine F1) and must not be
        // read as "evict everything". (Removing the last token
        // of a chain is covered by the removal path's own row
        // deletion in TokenRepository.)
        if (tokens.isNotEmpty()) {
            val requested = tokens.map { it.contract.lowercase() }.toSet()
            // DL-111: chain-scoped source (was: every row the
            // account has on every chain, filtered in memory).
            db.balanceDao().forAccountChain(account, chain.chainId)
                .filter {
                    it.tokenContract.isNotEmpty() &&
                        it.tokenContract.lowercase() !in requested
                }
                .forEach {
                    db.balanceDao().deleteForToken(chain.chainId, account, it.tokenContract)
                }
        }
        return !partial
    }
}
