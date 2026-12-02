package com.bawa.wallet.data

import java.io.InputStream
import kotlinx.serialization.json.Json

// Chain registry: the 87 mainnet chains + 4 testnets from the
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

    /** All 87 mainnet chains, in export order. */
    val allChains: List<ChainRecord> get() = file.chains

    /** The 4 testnets (btc, eth, trx, ton). */
    val testnets: List<TestnetRecord> get() = file.testnets

    private val byId: Map<String, ChainRecord> =
        file.chains.associateBy { it.id }

    fun chainById(chainId: String): ChainRecord? = byId[chainId]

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
