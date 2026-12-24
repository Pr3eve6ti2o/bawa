package com.bawa.wallet.data

import java.io.InputStream
import kotlinx.serialization.json.Json

// Chain registry: the 95 mainnet chains + 56 testnets from the
// generated export (registry/chains.json, bundled under
// app/src/main/assets/registry/). Pure Kotlin — no Android types —
// so the parsing and lookups are unit-testable on the JVM.
//
// Prices here are metadata only (CoinGecko id + fallback sources);
// live price fetching needs the Step 5 network stack. Balances and
// history are likewise contracts only (see BalanceRepository and
// HistoryRepository); nothing here invents a balance or a price.
class ChainRegistry private constructor(private val file: RegistryFile) {

    init {
        // 1D-F21: associateBy silently drops duplicate ids; fail
        // loudly at load time instead — a duplicate in the export is
        // a generator bug, never a record to drop.
        val duplicateIds = file.chains.groupingBy { it.id }.eachCount()
            .filterValues { it > 1 }.keys
        require(duplicateIds.isEmpty()) {
            "Duplicate chain ids in registry: ${duplicateIds.sorted()}"
        }
    }

    val version: Int get() = file.version
    val sourceCommit: String get() = file.sourceCommit
    val sourceDirty: Boolean get() = file.sourceDirty

    /** All 95 mainnet chains, in export order. */
    val allChains: List<ChainRecord> get() = file.chains

    /** The 56 testnets, in export order (btc, eth, trx, ton first). */
    val testnets: List<TestnetRecord> get() = file.testnets

    private val byId: Map<String, ChainRecord> =
        file.chains.associateBy { it.id }

    fun chainById(chainId: String): ChainRecord? = byId[chainId]

    /**
     * Explorer URL for a transaction hash, or null when the chain has
     * no explorer transaction-URL pattern (22 chains). Patterns use a
     * single placeholder — {hash} on most chains, {messageCid} on
     * Filecoin — which is replaced with the hash.
     *
     * Restored in the fix-audit-3 merge: Lane C L6 F-12 wired this
     * (LiveHistoryRepository.explorerUrlFor, five call sites) and 65
     * of 87 chains carry a pattern, so Lane E 1D-F06's "no production
     * caller" verdict — true only on the E branch, where the caller
     * had already been inlined away — does not hold in the merged
     * tree. The other five 1D-F06 deletions stand (no callers).
     */
    fun explorerTxUrl(chainId: String, txHash: String): String? {
        val pattern = byId[chainId]?.explorerTxUrlPattern ?: return null
        val placeholder = Regex("\\{[^}]+\\}").find(pattern) ?: return null
        return pattern.replace(placeholder.value, txHash)
    }

    /** CoinGecko id for the chain's native asset. */
    fun coingeckoId(chainId: String): String? = byId[chainId]?.coingeckoId

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun load(stream: InputStream): ChainRegistry =
            ChainRegistry(json.decodeFromString(stream.readBytes().decodeToString()))

        fun load(text: String): ChainRegistry =
            ChainRegistry(json.decodeFromString(text))
    }
}
