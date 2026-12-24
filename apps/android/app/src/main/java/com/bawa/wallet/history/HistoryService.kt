package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.HistoryEntity
import com.bawa.wallet.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.util.concurrent.TimeUnit

enum class Direction { IN, OUT, SELF }

data class HistoryItem(
    val chainId: Long,
    val hash: String,
    /** Null when the source gave no usable timestamp (AUD-050):
     *  the item is real, its date is unknown — never epoch 0. */
    val timestampMillis: Long?,
    val direction: Direction,
    val counterparty: String?,
    /** Native wei for plain transactions; raw units for token transfers. */
    val valueRaw: String,
    val feeWei: String?,
    val status: String,
    val method: String?,
    val isTokenTransfer: Boolean,
    val tokenContract: String?,
    val tokenSymbol: String?,
    val tokenDecimals: Int?,
    val pending: Boolean,
    // BUGFIX B4b (CORE-405/WB-16): detail fields when the
    // source proves them; null = not read, never invented.
    val blockNumber: Long? = null,
    val nonce: Long? = null,
    val gasUsed: String? = null,
)

/**
 * Blockscout REST v2 history (keyless). The HTTP fetcher is injectable so
 * parsing, caching and merging are testable without the network.
 */
class BlockscoutClient(
    private val getJson: suspend (String) -> JsonObject = ::defaultGetJson,
) {
    /**
     * Batch 6: true when the most recent read was served by
     * the Routescan fallback. The crawl reads it to avoid
     * claiming genesis completeness from a first-page-only
     * fallback (Routescan pagination is not walked here).
     */
    @Volatile
    var lastUsedFallback: Boolean = false
        private set

    /**
     * Batch 6 permanent fix for the HistoryLive 500: the
     * Ethereum Blockscout instance answers HTTP 500
     * "Internal server error" on every address/transactions
     * and transaction-detail read (probed live 19 Dec 2026;
     * stats and token-transfers still answer, Base answers
     * a Cloudflare challenge from this egress). One dead
     * indexer leg must not kill a chain's history: when
     * Blockscout fails — or the chain has no Blockscout at
     * all (Avalanche/Mantle) — the same read falls back to
     * Routescan's keyless API (already a disclosed recipient
     * for NFTs), converted into the Blockscout shape the
     * parsers already read. Routescan answers history only
     * for chains 1/43114/5000 (probed 19 Dec 2026, the NFT
     * batch-4 set); elsewhere the original failure stands.
     */
    private suspend fun withFallback(
        chain: Chain,
        blockscout: suspend () -> JsonObject,
        routescan: suspend () -> JsonObject,
    ): JsonObject {
        if (chain.blockscoutBase.isNotBlank()) {
            try {
                val root = blockscout()
                lastUsedFallback = false
                return root
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (chain.chainId !in ROUTESCAN_CHAINS) throw e
                // fall through to Routescan; if it also fails,
                // its failure is the one reported.
            }
        } else if (chain.chainId !in ROUTESCAN_CHAINS) {
            // B25: no indexer at all — refuse here so no
            // relative/garbage URL is ever requested; the
            // ViewModel renders the explicit unavailable /
            // RPC-log state for these chains.
            throw IllegalArgumentException("No history indexer for ${chain.name}")
        }
        val root = routescan()
        lastUsedFallback = true
        return root
    }

    suspend fun transactions(chain: Chain, address: String): JsonObject =
        withFallback(
            chain,
            blockscout = {
                getJson("${chain.blockscoutBase}/api/v2/addresses/$address/transactions")
            },
            routescan = {
                routescanTransactions(
                    getJson(routescanUrl(chain, "address/$address/transactions?limit=$ROUTESCAN_LIMIT")),
                )
            },
        )

    suspend fun tokenTransfers(chain: Chain, address: String): JsonObject =
        withFallback(
            chain,
            blockscout = {
                getJson("${chain.blockscoutBase}/api/v2/addresses/$address/token-transfers?type=ERC-20")
            },
            routescan = {
                routescanTokenTransfers(
                    getJson(routescanUrl(chain, "address/$address/erc20-transfers?limit=$ROUTESCAN_LIMIT")),
                )
            },
        )

    /** G30: one page of transactions, following Blockscout v2 pagination
     *  ([pageParams] is the previous response's next_page_params verbatim). */
    suspend fun transactionsPage(chain: Chain, address: String, pageParams: Map<String, String>?): JsonObject {
        // Batch 6: the first page carries the Routescan
        // fallback; a later page's params are Blockscout's
        // own and only Blockscout can honour them.
        if (pageParams.isNullOrEmpty()) return transactions(chain, address)
        require(chain.blockscoutBase.isNotBlank()) { "No Blockscout instance for ${chain.name}" }
        val base = "${chain.blockscoutBase}/api/v2/addresses/$address/transactions"
        return getJson(base + "?" + pageParams.queryString())
    }

    /** G30: one page of ERC-20 token transfers, paginated like [transactionsPage]. */
    suspend fun tokenTransfersPage(chain: Chain, address: String, pageParams: Map<String, String>?): JsonObject {
        if (pageParams.isNullOrEmpty()) return tokenTransfers(chain, address)
        require(chain.blockscoutBase.isNotBlank()) { "No Blockscout instance for ${chain.name}" }
        val base = "${chain.blockscoutBase}/api/v2/addresses/$address/token-transfers?type=ERC-20"
        return getJson(base + "&" + pageParams.queryString())
    }

    private fun Map<String, String>.queryString(): String =
        entries.joinToString("&") { (k, v) ->
            "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }

    suspend fun transactionDetail(chain: Chain, hash: String): JsonObject =
        withFallback(
            chain,
            blockscout = {
                getJson("${chain.blockscoutBase}/api/v2/transactions/$hash")
            },
            routescan = {
                routescanTransaction(
                    getJson(routescanUrl(chain, "transactions/$hash")),
                )
            },
        )

    companion object {
        /** Chains Routescan history answers for (probed live
         *  19 Dec 2026; every other built-in 400s). */
        val ROUTESCAN_CHAINS: Set<Long> = setOf(1L, 43114L, 5000L)

        /** Whether any keyless indexer can read this chain. */
        fun hasIndexer(chain: Chain): Boolean =
            chain.blockscoutBase.isNotBlank() || chain.chainId in ROUTESCAN_CHAINS

        private const val ROUTESCAN_LIMIT = 50

        private fun routescanUrl(chain: Chain, path: String): String =
            "https://api.routescan.io/v2/network/mainnet/evm/${chain.chainId}/$path"

        private fun JsonObject.strOrNull(key: String): String? =
            runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()

        /**
         * Routescan tx -> the Blockscout item shape
         * [HistoryService.parseTransactions] reads. Fee is
         * gasUsed x gasPrice (both stated by Routescan);
         * method is not stated and stays absent, never
         * invented. A row without an id is dropped by the
         * parser's own hash rule.
         */
        fun routescanTransaction(item: JsonObject): JsonObject = buildJsonObject {
            item.strOrNull("id")?.let { put("hash", JsonPrimitive(it)) }
            item.strOrNull("timestamp")?.let { put("timestamp", JsonPrimitive(it)) }
            item.strOrNull("from")?.let {
                put("from", buildJsonObject { put("hash", JsonPrimitive(it)) })
            }
            item.strOrNull("to")?.let {
                put("to", buildJsonObject { put("hash", JsonPrimitive(it)) })
            }
            put("value", JsonPrimitive(item.strOrNull("value") ?: "0"))
            val gasUsed = item.strOrNull("gasUsed")?.toBigIntegerOrNull()
            val gasPrice = item.strOrNull("gasPrice")?.toBigIntegerOrNull()
            if (gasUsed != null && gasPrice != null) {
                put(
                    "fee",
                    buildJsonObject {
                        put("value", JsonPrimitive((gasUsed * gasPrice).toString()))
                    },
                )
            }
            val ok = runCatching {
                item["status"]?.jsonPrimitive?.content
            }.getOrNull()
            put("status", JsonPrimitive(if (ok == "false") "error" else "ok"))
        }

        fun routescanTransactions(root: JsonObject): JsonObject {
            val items = runCatching { root["items"]?.jsonArray }.getOrNull()
                ?: throw IllegalStateException("Routescan history shape unreadable")
            return buildJsonObject {
                put(
                    "items",
                    buildJsonArray {
                        items.forEach { el ->
                            runCatching { el.jsonObject }.getOrNull()
                                ?.let { add(routescanTransaction(it)) }
                        }
                    },
                )
                // No next_page_params: the fallback is one
                // page, and the crawl must not claim more.
            }
        }

        /** Routescan ERC-20 transfer -> Blockscout shape. */
        fun routescanTokenTransfers(root: JsonObject): JsonObject {
            val items = runCatching { root["items"]?.jsonArray }.getOrNull()
                ?: throw IllegalStateException("Routescan transfers shape unreadable")
            return buildJsonObject {
                put(
                    "items",
                    buildJsonArray {
                        items.forEach { el ->
                            val item = runCatching { el.jsonObject }.getOrNull()
                                ?: return@forEach
                            add(
                                buildJsonObject {
                                    item.strOrNull("txHash")?.let {
                                        put("transaction_hash", JsonPrimitive(it))
                                    }
                                    item.strOrNull("timestamp")?.let {
                                        put("timestamp", JsonPrimitive(it))
                                    }
                                    item.strOrNull("from")?.let {
                                        put("from", buildJsonObject { put("hash", JsonPrimitive(it)) })
                                    }
                                    item.strOrNull("to")?.let {
                                        put("to", buildJsonObject { put("hash", JsonPrimitive(it)) })
                                    }
                                    item.strOrNull("logIndex")?.let {
                                        put("log_index", JsonPrimitive(it))
                                    }
                                    put(
                                        "total",
                                        buildJsonObject {
                                            put(
                                                "value",
                                                JsonPrimitive(item.strOrNull("amount") ?: "0"),
                                            )
                                            item.strOrNull("tokenDecimals")?.let {
                                                put("decimals", JsonPrimitive(it))
                                            }
                                        },
                                    )
                                    put(
                                        "token",
                                        buildJsonObject {
                                            item.strOrNull("tokenAddress")?.let {
                                                put("address_hash", JsonPrimitive(it))
                                            }
                                            item.strOrNull("tokenSymbol")?.let {
                                                put("symbol", JsonPrimitive(it))
                                            }
                                            item.strOrNull("tokenDecimals")?.let {
                                                put("decimals", JsonPrimitive(it))
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            }
        }

        private val json = Json { ignoreUnknownKeys = true }
        private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

        private suspend fun defaultGetJson(url: String): JsonObject = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).get().build()
            http.newCall(request).execute().use { response ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                ) ?: throw IllegalStateException("empty Blockscout response")
                if (!response.isSuccessful) throw IllegalStateException("Blockscout HTTP ${response.code}")
                json.parseToJsonElement(text).jsonObject
            }
        }
    }
}

class HistoryService(
    private val db: AppDatabase,
    private val client: BlockscoutClient = BlockscoutClient(),
) {
    /**
     * F-01 (AUD-048): items elements skipped as malformed by
     * the parsers since the current [refresh]/[crawl] began —
     * the skip-and-count record. A non-object element, or one
     * whose fields are the wrong JSON kind, must not kill the
     * whole parse (previously one bad element threw out of the
     * parser and NO rows were cached for the chain).
     */
    @Volatile
    var lastParseSkipped: Int = 0
        private set

    /**
     * Batch 6: legs ("transactions"/"token-transfers") the
     * most recent [refresh] could not read from ANY indexer.
     * A partial refresh still caches what landed; callers
     * label the section instead of presenting a half-read
     * history as complete. Empty = both legs landed.
     */
    private val partialByChain =
        java.util.concurrent.ConcurrentHashMap<Long, Set<String>>()

    /** Partial legs for [chainId]'s most recent refresh. */
    fun lastPartialLegs(chainId: Long): Set<String> =
        partialByChain[chainId] ?: emptySet()
    /** Cache-first read: Room only, no network. */
    suspend fun cached(chain: Chain, account: String, pendingHashes: Set<String> = emptySet()): List<HistoryItem> {
        val rows = db.historyDao().forAccount(chain.chainId, account.lowercase())
        return mergePending(chain, account, rows.map { it.toItem(account) }, pendingHashes)
    }

    /** Fetches the latest page of transactions + token transfers and caches them. */
    suspend fun refresh(chain: Chain, account: String): List<HistoryEntity> {
        lastParseSkipped = 0
        val acct = account.lowercase()
        // QA-005 + WB-12: the two Blockscout reads are one
        // PrivacySplitting group — same indexer host, same
        // account — so they may run concurrently inside the
        // group (one address per request, as always);
        // parsing and caching are unchanged.
        val group = com.bawa.wallet.net.PrivacySplitting.grouped(
            listOf("transactions", "token-transfers"),
            host = { com.bawa.wallet.net.PrivacySplitting.hostOf(chain.blockscoutBase) },
            address = { account },
        ).single()
        // Batch 6: legs settle independently. Before, one
        // leg's failure (Ethereum Blockscout's transactions
        // 500) threw away the leg that had landed
        // (token-transfers answered fine) and the chain read
        // as failed/unavailable. Now each leg is attempted
        // (Blockscout, then Routescan inside the client);
        // what landed is cached, what did not is named in
        // lastPartialLegs, and only a both-legs failure
        // throws — the honest FAILED state.
        val outcomes = coroutineScope {
            group.map { kind ->
                async {
                    kind to runCatching {
                        if (kind == "transactions") {
                            client.transactions(chain, account)
                        } else {
                            client.tokenTransfers(chain, account)
                        }
                    }.onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                    }
                }
            }.map { it.await() }
        }.toMap()
        val txOutcome = outcomes.getValue("transactions")
        val transferOutcome = outcomes.getValue("token-transfers")
        if (txOutcome.isFailure && transferOutcome.isFailure) {
            partialByChain[chain.chainId] =
                setOf("transactions", "token-transfers")
            throw txOutcome.exceptionOrNull()
                ?: IllegalStateException("history refresh failed")
        }
        partialByChain[chain.chainId] = buildSet {
            if (txOutcome.isFailure) add("transactions")
            if (transferOutcome.isFailure) add("token-transfers")
        }
        val txs = txOutcome.getOrNull()?.let { parseTransactions(chain, it, acct) }
            ?: emptyList()
        val transfers = transferOutcome.getOrNull()
            ?.let { parseTokenTransfers(chain, it, acct) } ?: emptyList()
        val all = txs + transfers
        // AUD-024: clear any rows the old positional keys wrote
        // before upserting under the stable keys.
        db.historyDao().deleteLegacyPositionalTransferKeys(chain.chainId, acct)
        db.historyDao().upsertAll(all)
        return all
    }

    /** Refresh + cache read with locally-broadcast pending hashes merged in. */
    suspend fun history(
        chain: Chain,
        account: String,
        pendingHashes: Set<String> = emptySet(),
    ): List<HistoryItem> {
        refresh(chain, account)
        return cached(chain, account, pendingHashes)
    }

    /**
     * WB-12: multi-chain history refresh as grouped,
     * capped, shuffled fan-out — work groups by
     * (indexer host, account), at most
     * [com.bawa.wallet.net.PrivacySplitting.MAX_CONCURRENT]
     * chains in flight, chain order not a stable
     * fingerprint. Per-chain failure is reported in the
     * result, never fatal to the other chains (the
     * activity feed's per-chain discipline). Chains with
     * no indexer at all are omitted (no I/O); Avalanche/
     * Mantle read through Routescan (batch 6).
     * Call-site hook: WalletViewModel's activity load
     * (owned elsewhere) adopts this instead of launching
     * every chain at once.
     */
    suspend fun refreshAll(
        chains: List<Chain>,
        account: String,
    ): Map<Long, Result<List<HistoryEntity>>> {
        val usable = chains.filter { BlockscoutClient.hasIndexer(it) }
        val groups = com.bawa.wallet.net.PrivacySplitting.grouped(
            usable,
            host = { com.bawa.wallet.net.PrivacySplitting.hostOf(it.blockscoutBase) },
            address = { account },
        )
        // One chain per (host, account) group in practice;
        // flatten defensively so no chain is dropped if two
        // chains ever share an indexer host.
        val outcomes = com.bawa.wallet.net.PrivacySplitting.mapCapped(
            groups.flatten(), System.currentTimeMillis(),
        ) { chain ->
            chain.chainId to runCatching { refresh(chain, account) }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                }
        }
        return outcomes.toMap()
    }

    /**
     * G30 backfill crawl (design §7.3, decision Q6): walks this account's
     * transaction and token-transfer pages backwards until Blockscout stops
     * offering a next page or [maxItems] rows have been fetched across both
     * endpoints, upserting every page into the history cache. One-time per
     * (account, chain) by the caller's marker; the outcome reports how far
     * back the corpus reached so coverage can say so honestly (§5.4).
     */
    suspend fun crawl(chain: Chain, account: String, maxItems: Int = 5000): CrawlOutcome {
        lastParseSkipped = 0
        val acct = account.lowercase()
        // AUD-024: same legacy-key cleanup as refresh().
        db.historyDao().deleteLegacyPositionalTransferKeys(chain.chainId, acct)
        var fetched = 0
        var oldest: Long? = null
        var completed = true

        // DEEP-FIX (DL-134): the budget is honoured BEFORE each
        // page is fetched (not after a page has been upserted),
        // a page that crosses the budget is truncated to the
        // remaining budget, and the second endpoint never starts
        // once the budget is exhausted — so itemsFetched can
        // never exceed maxItems.
        var txParams: Map<String, String>? = null
        var txPages = 0
        while (true) {
            if (fetched >= maxItems || txPages >= MAX_CRAWL_PAGES) { completed = false; break }
            val page = client.transactionsPage(chain, account, txParams)
            var entities = parseTransactions(chain, page, acct)
            val remaining = maxItems - fetched
            if (entities.size > remaining) { entities = entities.take(remaining); completed = false }
            if (entities.isNotEmpty()) {
                db.historyDao().upsertAll(entities)
                fetched += entities.size
                // AUD-050: undated rows fetch no timestamp; the
                // crawl's reach is stated over dated rows only.
                val pageOldest = entities.mapNotNull { it.timestampMillis }.minOrNull()
                if (pageOldest != null) {
                    oldest = oldest?.let { minOf(it, pageOldest) } ?: pageOldest
                }
            }
            txParams = nextPageParams(page)
            txPages++
            if (txParams == null) break
        }

        var ttParams: Map<String, String>? = null
        var ttPages = 0
        while (true) {
            if (fetched >= maxItems || ttPages >= MAX_CRAWL_PAGES) { completed = false; break }
            val page = client.tokenTransfersPage(chain, account, ttParams)
            var entities = parseTokenTransfers(chain, page, acct)
            val remaining = maxItems - fetched
            if (entities.size > remaining) { entities = entities.take(remaining); completed = false }
            if (entities.isNotEmpty()) {
                db.historyDao().upsertAll(entities)
                fetched += entities.size
                // AUD-050: as above — reach over dated rows only.
                val pageOldest = entities.mapNotNull { it.timestampMillis }.minOrNull()
                if (pageOldest != null) {
                    oldest = oldest?.let { minOf(it, pageOldest) } ?: pageOldest
                }
            }
            ttParams = nextPageParams(page)
            ttPages++
            if (ttParams == null) break
        }

        return CrawlOutcome(
            oldestTimestampMillis = oldest,
            // Batch 6: a Routescan first page has no
            // pagination walk here — never genesis-complete.
            completedToGenesis = completed && txParams == null &&
                ttParams == null && !client.lastUsedFallback,
            itemsFetched = fetched,
        )
    }

    private fun nextPageParams(root: JsonObject): Map<String, String>? {
        val element = root["next_page_params"] ?: return null
        val obj = runCatching { element.jsonObject }.getOrNull() ?: return null
        if (obj.isEmpty()) return null
        // F-01: a param value rendered as an object/array is
        // not a primitive — the unguarded .jsonPrimitive used
        // to throw out of the crawl. A pagination block we
        // cannot read verbatim ends the walk (the params are
        // only meaningful as a complete set), it never aborts
        // it with an exception.
        val params = LinkedHashMap<String, String>(obj.size)
        for ((key, value) in obj) {
            params[key] = runCatching { value.jsonPrimitive.content }.getOrNull() ?: return null
        }
        return params
    }

    private fun mergePending(
        chain: Chain,
        account: String,
        confirmed: List<HistoryItem>,
        pendingHashes: Set<String>,
    ): List<HistoryItem> {
        val known = confirmed.map { it.hash.lowercase() }.toSet()
        val pending = pendingHashes
            .filter { it.lowercase() !in known }
            .map { hash ->
                HistoryItem(
                    chainId = chain.chainId, hash = hash, timestampMillis = Long.MAX_VALUE,
                    direction = Direction.OUT, counterparty = null, valueRaw = "0", feeWei = null,
                    status = "pending", method = null, isTokenTransfer = false,
                    tokenContract = null, tokenSymbol = null, tokenDecimals = null, pending = true,
                )
            }
        // AUD-050: newest first, unknown timestamps LAST — an
        // undated item is not the oldest item, it is an undated
        // one. (Pending items carry MAX_VALUE and stay on top,
        // exactly as before; for all-dated data this ordering is
        // identical to the plain descending sort it replaces.)
        val order = compareByDescending<HistoryItem> { it.timestampMillis != null }
            .thenByDescending { it.timestampMillis ?: Long.MIN_VALUE }
        return (pending + confirmed).sortedWith(order)
    }

    private fun parseTransactions(chain: Chain, root: JsonObject, account: String): List<HistoryEntity> {
        val items = runCatching { root["items"]?.jsonArray }.getOrNull() ?: return emptyList()
        return items.mapNotNull { el ->
            // F-01 (AUD-048): skip-and-count a non-object
            // element instead of throwing the whole page away.
            val obj = runCatching { el.jsonObject }.getOrNull()
                ?: run { lastParseSkipped++; return@mapNotNull null }
            val hash = obj.str("hash") ?: return@mapNotNull null
            HistoryEntity(
                chainId = chain.chainId,
                account = account,
                entryKey = hash.lowercase(),
                hash = hash,
                timestampMillis = parseTimestamp(obj.str("timestamp")),
                fromAddr = obj.obj("from")?.str("hash") ?: "",
                toAddr = obj.obj("to")?.str("hash"),
                valueRaw = obj.str("value") ?: "0",
                feeWei = obj.obj("fee")?.str("value"),
                status = obj.str("status") ?: "ok",
                method = obj.str("method"),
                kind = "TX",
                tokenContract = null,
                tokenSymbol = null,
                tokenDecimals = null,
            )
        }
    }

    private fun parseTokenTransfers(chain: Chain, root: JsonObject, account: String): List<HistoryEntity> {
        val items = runCatching { root["items"]?.jsonArray }.getOrNull() ?: return emptyList()
        // AUD-024: the entry key must be a stable identity, not
        // the item's position in the current page — a positional
        // key re-keys every existing transfer whenever a newer
        // one lands, and the upsert then duplicates the corpus
        // (which also feeds the G30 cost-basis crawl). The
        // occurrence counter only disambiguates transfers that
        // share every stable field within one page (same tx,
        // same parties, same value, no log index) — their order
        // in the page is log order, which is itself stable.
        val occurrences = mutableMapOf<String, Int>()
        return items.mapNotNull { el ->
            // F-01 (AUD-048): skip-and-count, as in parseTransactions.
            val obj = runCatching { el.jsonObject }.getOrNull()
                ?: run { lastParseSkipped++; return@mapNotNull null }
            val hash = obj.str("transaction_hash") ?: return@mapNotNull null
            val token = obj.obj("token")
            val contract = token?.str("address_hash") ?: token?.str("address")
            val total = obj.obj("total")
            val baseKey = transferEntryKey(
                hash = hash,
                contract = contract,
                from = obj.obj("from")?.str("hash") ?: "",
                to = obj.obj("to")?.str("hash"),
                value = total?.str("value") ?: "0",
                logIndex = obj.intOrStr("log_index"),
            )
            val occurrence = occurrences.getOrDefault(baseKey, 0)
            occurrences[baseKey] = occurrence + 1
            val entryKey = if (occurrence == 0) baseKey else "$baseKey:$occurrence"
            HistoryEntity(
                chainId = chain.chainId,
                account = account,
                entryKey = entryKey,
                hash = hash,
                timestampMillis = parseTimestamp(obj.str("timestamp")),
                fromAddr = obj.obj("from")?.str("hash") ?: "",
                toAddr = obj.obj("to")?.str("hash"),
                valueRaw = total?.str("value") ?: "0",
                feeWei = null,
                status = "ok",
                method = obj.str("method"),
                kind = "TOKEN_TRANSFER",
                tokenContract = contract,
                tokenSymbol = token?.str("symbol"),
                // B7 audit: indexer decimals outside the
                // house 0..36 range are unknown, never
                // persisted — a poison row must not crash
                // every later Activity open.
                tokenDecimals = (total?.intOrStr("decimals")
                    ?: token?.intOrStr("decimals"))?.takeIf { it in 0..36 },
            )
        }
    }

    private fun HistoryEntity.toItem(account: String): HistoryItem {
        val acct = account.lowercase()
        val direction = when {
            fromAddr.lowercase() == acct && toAddr?.lowercase() == acct -> Direction.SELF
            fromAddr.lowercase() == acct -> Direction.OUT
            else -> Direction.IN
        }
        return HistoryItem(
            chainId = chainId, hash = hash, timestampMillis = timestampMillis,
            direction = direction,
            counterparty = if (direction == Direction.IN) fromAddr else toAddr,
            valueRaw = valueRaw, feeWei = feeWei, status = status, method = method,
            isTokenTransfer = kind == "TOKEN_TRANSFER",
            tokenContract = tokenContract, tokenSymbol = tokenSymbol, tokenDecimals = tokenDecimals,
            pending = false,
        )
    }

    companion object {
        /** Hard page bound per endpoint for the G30 crawl — a server
         *  that keeps offering next pages with no items must not
         *  loop the backfill forever. */
        private const val MAX_CRAWL_PAGES = 200

        /**
         * AUD-024: a token transfer's stable entry key, built
         * only from fields that identify the transfer itself —
         * never its position in a fetched page. [logIndex] is
         * Blockscout's own per-transaction log position when
         * the payload carries it.
         */
        fun transferEntryKey(
            hash: String,
            contract: String?,
            from: String,
            to: String?,
            value: String,
            logIndex: Int?,
        ): String = listOf(
            hash.lowercase(), "tt", contract?.lowercase() ?: "",
            from.lowercase(), to?.lowercase() ?: "", value,
            logIndex?.toString() ?: "",
        ).joinToString(":")

        /**
         * AUD-050: a missing or unparseable Blockscout timestamp
         * is UNKNOWN (null), never epoch 0 — the 0 fallback used
         * to day-group the item under a fabricated "Jan 1, 1970"
         * heading and sort it as the account's oldest activity.
         */
        fun parseTimestamp(iso: String?): Long? =
            iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
    }
}

/** Outcome of a [HistoryService.crawl] (G30, design §7.3/Q6). */
data class CrawlOutcome(
    /** Oldest timestamp fetched, or null when nothing dated was fetched. */
    val oldestTimestampMillis: Long?,
    /** True when both endpoints were walked to their final page. */
    val completedToGenesis: Boolean,
    val itemsFetched: Int,
)

// F-01 (AUD-048): every accessor is guarded — a field rendered
// as the wrong JSON kind (an object where a primitive belongs,
// a string where an object belongs) reads as ABSENT, exactly
// like a missing field, instead of throwing out of the parse.
private fun JsonObject.str(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()
private fun JsonObject.obj(key: String): JsonObject? =
    runCatching { this[key]?.jsonObject }.getOrNull()
private fun JsonObject.intOrStr(key: String): Int? =
    runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()?.toIntOrNull()
