package com.bawa.wallet.nonevm

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.math.BigInteger
import java.net.URLEncoder
import java.time.Instant

/**
 * RECHECK F2: history readers for the non-EVM chains that
 * had none — UTXO five, Cosmos eight, TON, Tron, Sui,
 * Aptos, Cardano. Every endpoint below was probed live
 * from the VM on 10 Dec 2026 (log in recheck/FIX-F2.md);
 * all are keyless public APIs, no Upstream endpoint anywhere.
 *
 * Provider map (the same providers the balance/send paths
 * already trust, where one exists):
 * - LTC: litecoinspace esplora `/address/<a>/txs`.
 * - BCH: Blockchair dashboard transaction hashes + one
 *   `/dashboards/transaction/<hash>` detail per hash
 *   (capped, concurrent).
 * - DOGE/DASH: BlockCypher address `txrefs`, grouped by
 *   transaction (input refs negative, output refs positive).
 * - ZEC: SoChain v3 `/transactions/ZEC/<a>` (balance_change).
 * - Cosmos: LCD `/cosmos/tx/v1beta1/txs` search on
 *   transfer.recipient + transfer.sender, merged. Sei's
 *   LCD wants the legacy `events=` parameter (the
 *   `query=` form answers HTTP 400 there); the others take
 *   `query=`. Mayachain is BLOCKED: both of its hosts
 *   disable unbounded tx search (HTTP 403, probed) — the
 *   reader throws [HistoryUnavailable] naming that, and
 *   the UI shows it as an unavailable state, never as an
 *   empty history.
 * - TON: tonapi `/accounts/<a>/events` (TonTransfer actions).
 * - Tron: TronGrid `/v1/accounts/<a>/transactions`
 *   (keyless, probed HTTP 200).
 * - Sui: GraphQL `address.transactions` + balanceChanges.
 * - Aptos: indexer GraphQL `fungible_asset_activities`
 *   (the deprecated coin_activities table answers 400).
 * - Cardano: Koios `/address_txs` + `/tx_info`.
 *
 * Discipline (the house rules): a transport or parse
 * failure THROWS — the caller renders a named error with
 * Retry, never an empty list. An empty list is only ever
 * the provider's own attestation that the address has no
 * transactions. Amounts are signed base units (positive
 * received, negative sent, net of change/fee where the
 * provider's shape allows the net to be derived exactly);
 * where a provider cannot state an amount, the item
 * carries null rather than an invented figure.
 */
data class NonEvmHistoryItem(
    val hash: String,
    /** Epoch millis, or null when the provider gave no usable time. */
    val timestampMillis: Long?,
    /** Signed base units: + received, − sent. Null = amount not stated. */
    val amountRaw: BigInteger?,
    val counterparty: String?,
    /** Provider status text ("Confirmed", "Failed", …), or null. */
    val status: String?,
)

/** The chain has no keyless history source — a named, honest state. */
class HistoryUnavailable(message: String) : Exception(message)

object NonEvmHistory {

    /** The kinds this reader serves (the detail screen's gate). */
    val KINDS: Set<String> = setOf(
        // BH-510: BTC/SOL/XRP join the unified Activity
        // feed (esplora / Solana RPC / rippled account_tx,
        // the same keyless hosts balance+send already use).
        "BTC", "SOL", "XRP",
        "BCH", "LTC", "DOGE", "DASH", "ZEC",
        "ATOM", "OSMO", "TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE",
        "TON", "TRX", "SUI", "APT", "ADA",
    )

    const val MAX_ITEMS: Int = 20

    suspend fun history(kind: String, address: String): List<NonEvmHistoryItem> =
        when (kind) {
            "BTC" -> esploraHistory(
                "https://mempool.space/api/address/$address/txs", address,
            )
            "SOL" -> solanaHistory(address)
            "XRP" -> xrpHistory(address)
            "LTC" -> esploraHistory(
                "${UtxoExplorerEndpoints.LITECOINSPACE}/address/$address/txs", address,
            )
            "BCH" -> blockchairHistory("bitcoin-cash", address)
            "DOGE" -> blockCypherHistory("doge", address)
            "DASH" -> blockCypherHistory("dash", address)
            "ZEC" -> soChainHistory(address)
            "TON" -> tonHistory(address)
            "TRX" -> tronHistory(address)
            "SUI" -> suiHistory(address)
            "APT" -> aptosHistory(address)
            "ADA" -> cardanoHistory(address)
            "CACAO" -> throw HistoryUnavailable(
                "Mayachain history is unavailable: both public Mayachain " +
                    "nodes disable address transaction search (HTTP 403). " +
                    "Your balance and sends are unaffected.",
            )
            else -> {
                val chain = CosmosChains.byKind(kind)
                    ?: throw HistoryUnavailable("No history reader for $kind.")
                cosmosHistory(chain, address)
            }
        }


    // ---------- BTC/SOL/XRP (BH-510) ----------

    private suspend fun solanaHistory(address: String): List<NonEvmHistoryItem> {
        require(address.matches(Regex("[1-9A-HJ-NP-Za-km-z]{32,44}"))) {
            "Invalid Solana address"
        }
        val rpc = "https://api.mainnet-beta.solana.com"
        val sigBody = """{"jsonrpc":"2.0","id":1,"method":"getSignaturesForAddress",""" +
            """"params":["$address",{"limit":$MAX_ITEMS}]}"""
        val sigRoot = NonEvmHttp.parse(NonEvmHttp.postJson(rpc, sigBody)).jsonObject
        val signatures = NonEvmHistoryParses.parseSolanaSignatures(sigRoot)
        val out = mutableListOf<NonEvmHistoryItem>()
        for (sig in signatures) {
            val txBody = """{"jsonrpc":"2.0","id":1,"method":"getTransaction",""" +
                """"params":["${sig.hash}",{"encoding":"jsonParsed",""" +
                """"maxSupportedTransactionVersion":0}]}"""
            val item = runCatching {
                val root = NonEvmHttp.parse(NonEvmHttp.postJson(rpc, txBody)).jsonObject
                NonEvmHistoryParses.parseSolanaTransaction(root, address, sig)
            }.getOrNull()
            // A signature whose tx read fails still lists
            // (hash + time known, amount honestly null).
            out += item ?: sig
        }
        return out
    }

    private suspend fun xrpHistory(address: String): List<NonEvmHistoryItem> {
        require(address.matches(Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}"))) {
            "Invalid XRP address"
        }
        var last: Throwable? = null
        for (base in XrpEndpoints.HOSTS) {
            try {
                val body = """{"method":"account_tx","params":[{"account":"$address",""" +
                    """"ledger_index_min":-1,"ledger_index_max":-1,""" +
                    """"limit":$MAX_ITEMS,"forward":false}]}"""
                val root = NonEvmHttp.parse(
                    NonEvmHttp.postJsonExact(base, body),
                ).jsonObject
                return NonEvmHistoryParses.parseXrpAccountTx(root, address)
            } catch (e: Exception) {
                last = e
            }
        }
        throw IllegalStateException("XRP history unreachable", last)
    }

    // ---------- UTXO ----------

    private suspend fun esploraHistory(url: String, address: String): List<NonEvmHistoryItem> {
        val root = NonEvmHttp.parse(NonEvmHttp.getText(url)).jsonArray
        return NonEvmHistoryParses.parseEsplora(root, address).take(MAX_ITEMS)
    }

    private suspend fun blockchairHistory(slug: String, address: String): List<NonEvmHistoryItem> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText(
                "${UtxoExplorerEndpoints.BLOCKCHAIR}/$slug/dashboards/address/$address?limit=$MAX_ITEMS",
            ),
        ).jsonObject
        val hashes = NonEvmHistoryParses.parseBlockchairHashes(root, address)
        if (hashes.isEmpty()) return emptyList()
        // One detail call per hash, concurrent, capped — the
        // caller's deadline bounds the whole read.
        return coroutineScope {
            hashes.take(10).map { hash ->
                async {
                    val detail = NonEvmHttp.parse(
                        NonEvmHttp.getText(
                            "${UtxoExplorerEndpoints.BLOCKCHAIR}/$slug/dashboards/transaction/$hash",
                        ),
                    ).jsonObject
                    NonEvmHistoryParses.parseBlockchairTx(detail, hash, address)
                }
            }.map { it.await() }
        }
    }

    private suspend fun blockCypherHistory(coin: String, address: String): List<NonEvmHistoryItem> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText(
                "${UtxoExplorerEndpoints.BLOCKCYPHER}/v1/$coin/main/addrs/$address?limit=50",
            ),
        ).jsonObject
        return NonEvmHistoryParses.parseBlockCypher(root).take(MAX_ITEMS)
    }

    private suspend fun soChainHistory(address: String): List<NonEvmHistoryItem> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText(
                "${UtxoExplorerEndpoints.SOCHAIN}/api/v3/transactions/ZEC/$address",
            ),
        ).jsonObject
        return NonEvmHistoryParses.parseSoChain(root).take(MAX_ITEMS)
    }

    // ---------- Cosmos ----------

    private suspend fun cosmosHistory(
        chain: CosmosChain,
        address: String,
    ): List<NonEvmHistoryItem> {
        val service = CosmosService(chain)
        val received = service.txSearch(chain, address, recipient = true)
        val sent = service.txSearch(chain, address, recipient = false)
        val byHash = LinkedHashMap<String, NonEvmHistoryItem>()
        for (item in received + sent) byHash.putIfAbsent(item.hash, item)
        return byHash.values
            .sortedByDescending { it.timestampMillis ?: Long.MIN_VALUE }
            .take(MAX_ITEMS)
    }

    // ---------- TON / Tron / Sui / Aptos / Cardano ----------

    private suspend fun tonHistory(address: String): List<NonEvmHistoryItem> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${TonEndpoints.TONAPI}/accounts/$address/events?limit=$MAX_ITEMS"),
        ).jsonObject
        return NonEvmHistoryParses.parseTonEvents(root, address)
    }

    private suspend fun tronHistory(address: String): List<NonEvmHistoryItem> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText(
                "${TronEndpoints.TRONGRID}/v1/accounts/$address/transactions?limit=$MAX_ITEMS",
            ),
        ).jsonObject
        return NonEvmHistoryParses.parseTronGrid(root, address)
    }

    private suspend fun suiHistory(address: String): List<NonEvmHistoryItem> {
        val query = """
            { address(address: "$address") { transactions(first: $MAX_ITEMS) { nodes {
              digest sender { address }
              effects { timestamp status
                balanceChanges { nodes { amount owner { address } coinType { repr } } } }
            } } } }
        """.trimIndent()
        val body = buildJsonObject { put("query", query) }.toString()
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson(SuiEndpoints.GRAPHQL, body),
        ).jsonObject
        val errors = root["errors"]?.jsonArray
        if (errors != null && errors.isNotEmpty()) {
            val message = runCatching {
                errors[0].jsonObject["message"]?.jsonPrimitive?.content
            }.getOrNull() ?: "Sui GraphQL rejected the query"
            throw IllegalStateException("Sui GraphQL rejected: $message")
        }
        val data = root["data"]?.jsonObject
            ?: throw IllegalStateException("Sui GraphQL response carried no data")
        return NonEvmHistoryParses.parseSuiTransactions(data, address)
    }

    private suspend fun aptosHistory(address: String): List<NonEvmHistoryItem> {
        // The indexer keys activities by the full 32-byte
        // owner address; pad short forms (0x1) to 64 hex.
        val owner = aptosOwnerAddress(address)
        val query = """
            query { fungible_asset_activities(
              where: { owner_address: { _eq: "$owner" } },
              limit: $MAX_ITEMS,
              order_by: { transaction_version: desc }
            ) { transaction_version amount asset_type type
                entry_function_id_str transaction_timestamp } }
        """.trimIndent()
        val body = buildJsonObject { put("query", query) }.toString()
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJsonExact(AptosEndpoints.INDEXER_GRAPHQL, body),
        ).jsonObject
        val errors = root["errors"]?.jsonArray
        if (errors != null && errors.isNotEmpty()) {
            val message = runCatching {
                errors[0].jsonObject["message"]?.jsonPrimitive?.content
            }.getOrNull() ?: "Aptos indexer rejected the query"
            throw IllegalStateException("Aptos indexer rejected: $message")
        }
        val data = root["data"]?.jsonObject
            ?: throw IllegalStateException("Aptos indexer response carried no data")
        return NonEvmHistoryParses.parseAptosActivities(data)
    }

    internal fun aptosOwnerAddress(address: String): String {
        val hex = address.trim().removePrefix("0x").lowercase()
        return "0x" + hex.padStart(64, '0')
    }

    private suspend fun cardanoHistory(address: String): List<NonEvmHistoryItem> {
        val listBody = buildJsonObject {
            put("_addresses", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive(address))
            })
        }.toString()
        val txs = NonEvmHttp.parse(
            NonEvmHttp.postJson("${CardanoEndpoints.KOIOS}/address_txs?limit=$MAX_ITEMS&order=block_time.desc", listBody),
        ).jsonArray
        val stubs = NonEvmHistoryParses.parseKoiosAddressTxs(txs)
        if (stubs.isEmpty()) return emptyList()
        val infoBody = buildJsonObject {
            put("_tx_hashes", kotlinx.serialization.json.buildJsonArray {
                stubs.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.first)) }
            })
        }.toString()
        val infos = NonEvmHttp.parse(
            NonEvmHttp.postJson("${CardanoEndpoints.KOIOS}/tx_info", infoBody),
        ).jsonArray
        return NonEvmHistoryParses.parseKoiosTxInfos(infos, stubs, address)
    }

    /** URL-encodes a Cosmos tx-search predicate value. */
    internal fun encodeQuery(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())
}

/**
 * Cosmos LCD tx search, added to [CosmosService] as an
 * extension so the service file's broadcast discipline is
 * untouched. Failover mirrors the service's GET rule: the
 * first host that answers HTTP 200 wins; every host
 * failing throws (never an empty history).
 */
suspend fun CosmosService.txSearch(
    chain: CosmosChain,
    address: String,
    recipient: Boolean,
): List<NonEvmHistoryItem> {
    val predicate = if (recipient) {
        "transfer.recipient='$address'"
    } else {
        "transfer.sender='$address'"
    }
    // Sei's LCD rejects `query=` (HTTP 400 "must declare at
    // least one event") and answers the legacy `events=`
    // form; the other chains answer `query=` (probed live
    // 10 Dec 2026 — ATOM's LCD rejects `events=`).
    val param = if (chain.kind == "SEI") "events" else "query"
    val path = "/cosmos/tx/v1beta1/txs?$param=" +
        NonEvmHistory.encodeQuery(predicate) +
        "&order_by=ORDER_BY_DESC&pagination.limit=${NonEvmHistory.MAX_ITEMS}"
    var lastError: Throwable? = null
    for (base in CosmosEndpoints.forChain(chain)) {
        try {
            val root = NonEvmHttp.parse(NonEvmHttp.getText("$base$path")).jsonObject
            return NonEvmHistoryParses.parseCosmosTxs(root, chain, address)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            lastError = e
        }
    }
    throw IllegalStateException(
        "Cosmos LCD ${chain.kind} tx search unreachable",
        lastError,
    )
}

/**
 * The pure parses behind [NonEvmHistory] — JVM-testable
 * against the live-probe response shapes. A missing
 * top-level structure throws (unknown, never empty); a
 * malformed element is skipped only where the provider's
 * list semantics make the rest trustworthy, and amounts
 * that cannot be derived exactly are null, not guessed.
 */
object NonEvmHistoryParses {

    // ---------- Solana / XRP (BH-510) ----------

    fun parseSolanaSignatures(root: JsonObject): List<NonEvmHistoryItem> {
        val result = root["result"]?.jsonArray
            ?: throw IllegalStateException("Solana signatures shape unreadable")
        return result.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull()
                ?: return@mapNotNull null
            val hash = obj["signature"]?.jsonPrimitive?.content
                ?: return@mapNotNull null
            val blockTime = obj["blockTime"]?.jsonPrimitive?.content?.toLongOrNull()
            val failed = obj["err"] != null &&
                obj["err"] !is kotlinx.serialization.json.JsonNull
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = blockTime?.times(1000),
                amountRaw = null,
                counterparty = null,
                status = if (failed) "Failed" else "Confirmed",
            )
        }
    }

    /** Net lamport change for [address] (fee included for
     *  the fee payer — that is the balance truth). */
    fun parseSolanaTransaction(
        root: JsonObject,
        address: String,
        signature: NonEvmHistoryItem,
    ): NonEvmHistoryItem {
        val result = root["result"]?.jsonObject ?: return signature
        val meta = result["meta"]?.jsonObject ?: return signature
        val keys = result["transaction"]?.jsonObject
            ?.get("message")?.jsonObject
            ?.get("accountKeys")?.jsonArray ?: return signature
        val index = keys.indexOfFirst { el ->
            val asObject = runCatching { el.jsonObject }.getOrNull()
            val pubkey = asObject?.get("pubkey")?.jsonPrimitive?.content
                ?: runCatching { el.jsonPrimitive.content }.getOrNull()
            pubkey == address
        }
        if (index < 0) return signature
        val pre = meta["preBalances"]?.jsonArray
            ?.getOrNull(index)?.jsonPrimitive?.content?.toBigIntegerOrNull()
        val post = meta["postBalances"]?.jsonArray
            ?.getOrNull(index)?.jsonPrimitive?.content?.toBigIntegerOrNull()
        if (pre == null || post == null) return signature
        val blockTime = result["blockTime"]?.jsonPrimitive?.content?.toLongOrNull()
        return signature.copy(
            timestampMillis = blockTime?.times(1000) ?: signature.timestampMillis,
            amountRaw = post - pre,
        )
    }

    fun parseXrpAccountTx(root: JsonObject, address: String): List<NonEvmHistoryItem> {
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("XRP account_tx shape unreadable")
        if (result["error"] != null) {
            // actNotFound = unfunded account, honestly empty.
            val error = result["error"]?.jsonPrimitive?.content
            if (error == "actNotFound") return emptyList()
            throw IllegalStateException("XRP account_tx refused")
        }
        val txs = result["transactions"]?.jsonArray
            ?: throw IllegalStateException("XRP account_tx shape unreadable")
        return txs.mapNotNull { el ->
            val entry = runCatching { el.jsonObject }.getOrNull()
                ?: return@mapNotNull null
            val tx = entry["tx"]?.jsonObject ?: entry["tx_json"]?.jsonObject
                ?: return@mapNotNull null
            val hash = tx["hash"]?.jsonPrimitive?.content
                ?: return@mapNotNull null
            val from = tx["Account"]?.jsonPrimitive?.content
            val to = tx["Destination"]?.jsonPrimitive?.content
            // XRP Payment amount is drops as a string; an
            // issued-currency object is not an XRP amount.
            val drops = tx["Amount"]?.let {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            }?.toBigIntegerOrNull()
            val amount = when {
                drops == null -> null
                from == address && to == address -> BigInteger.ZERO
                from == address -> -drops
                to == address -> drops
                else -> null
            }
            // Ripple epoch: 2000-01-01T00:00:00Z.
            val date = tx["date"]?.jsonPrimitive?.content?.toLongOrNull()
            val txResult = entry["meta"]?.jsonObject
                ?.get("TransactionResult")?.jsonPrimitive?.content
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = date?.plus(946_684_800L)?.times(1000),
                amountRaw = amount,
                counterparty = if (from == address) to else from,
                status = if (txResult == null || txResult == "tesSUCCESS") {
                    "Confirmed"
                } else {
                    "Failed"
                },
            )
        }
    }


    // ---------- esplora (LTC) ----------

    fun parseEsplora(root: JsonArray, address: String): List<NonEvmHistoryItem> =
        root.mapNotNull { el ->
            val tx = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val txid = tx["txid"]?.jsonPrimitive?.content ?: return@mapNotNull null
            var net = BigInteger.ZERO
            var counterparty: String? = null
            for (vinEl in tx["vin"]?.jsonArray ?: JsonArray(emptyList())) {
                val prev = runCatching { vinEl.jsonObject["prevout"]?.jsonObject }
                    .getOrNull() ?: continue
                val addr = prev["scriptpubkey_address"]?.jsonPrimitive?.content
                val value = prev["value"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                    ?: continue
                if (addr == address) net -= value else if (counterparty == null) counterparty = addr
            }
            for (voutEl in tx["vout"]?.jsonArray ?: JsonArray(emptyList())) {
                val vout = runCatching { voutEl.jsonObject }.getOrNull() ?: continue
                val addr = vout["scriptpubkey_address"]?.jsonPrimitive?.content
                val value = vout["value"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                    ?: continue
                if (addr == address) net += value else if (counterparty == null) counterparty = addr
            }
            val status = tx["status"]?.jsonObject
            val confirmed = status?.get("confirmed")?.jsonPrimitive?.content == "true"
            val blockTime = status?.get("block_time")?.jsonPrimitive?.content?.toLongOrNull()
            NonEvmHistoryItem(
                hash = txid,
                timestampMillis = blockTime?.times(1000),
                amountRaw = net,
                counterparty = counterparty,
                status = if (confirmed) "Confirmed" else "Pending",
            )
        }

    // ---------- Blockchair (BCH) ----------

    fun parseBlockchairHashes(root: JsonObject, address: String): List<String> {
        val entry = root["data"]?.jsonObject?.get(address)?.jsonObject
            ?: throw IllegalStateException("Blockchair response carried no entry for $address")
        val txs = entry["transactions"]?.jsonArray
            ?: throw IllegalStateException("Blockchair response carried no transactions")
        return txs.mapNotNull { it.jsonPrimitive.content }
    }

    fun parseBlockchairTx(
        root: JsonObject,
        hash: String,
        address: String,
    ): NonEvmHistoryItem {
        val entry = root["data"]?.jsonObject?.get(hash)?.jsonObject
            ?: throw IllegalStateException("Blockchair tx response carried no entry for $hash")
        // CashAddr recipients arrive without the prefix.
        val own = address.lowercase().removePrefix("bitcoincash:")
        var net = BigInteger.ZERO
        var counterparty: String? = null
        for (inEl in entry["inputs"]?.jsonArray ?: JsonArray(emptyList())) {
            val input = runCatching { inEl.jsonObject }.getOrNull() ?: continue
            val recipient = input["recipient"]?.jsonPrimitive?.content
            val value = input["value"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                ?: continue
            if (recipient?.lowercase() == own) {
                net -= value
            } else if (counterparty == null) {
                counterparty = recipient
            }
        }
        for (outEl in entry["outputs"]?.jsonArray ?: JsonArray(emptyList())) {
            val output = runCatching { outEl.jsonObject }.getOrNull() ?: continue
            val recipient = output["recipient"]?.jsonPrimitive?.content
            val value = output["value"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                ?: continue
            if (recipient?.lowercase() == own) {
                net += value
            } else if (counterparty == null) {
                counterparty = recipient
            }
        }
        val tx = entry["transaction"]?.jsonObject
        val time = tx?.get("time")?.jsonPrimitive?.content
        return NonEvmHistoryItem(
            hash = hash,
            timestampMillis = parseUtcDateTime(time),
            amountRaw = net,
            counterparty = counterparty,
            status = "Confirmed",
        )
    }

    // ---------- BlockCypher (DOGE/DASH) ----------

    fun parseBlockCypher(root: JsonObject): List<NonEvmHistoryItem> {
        // An address with no transactions has no txrefs key
        // at all (probed) — that IS the empty attestation,
        // but only when the address block itself is present.
        root["address"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("BlockCypher response carried no address")
        val refs = root["txrefs"]?.jsonArray ?: return emptyList()
        val byHash = LinkedHashMap<String, MutableList<JsonObject>>()
        for (el in refs) {
            val ref = runCatching { el.jsonObject }.getOrNull() ?: continue
            val hash = ref["tx_hash"]?.jsonPrimitive?.content ?: continue
            byHash.getOrPut(hash) { mutableListOf() }.add(ref)
        }
        return byHash.map { (hash, txRefs) ->
            var net = BigInteger.ZERO
            var confirmedAt: Long? = null
            var confirmations = 0L
            for (ref in txRefs) {
                val value = ref["value"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                    ?: continue
                val outputN = ref["tx_output_n"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
                val inputN = ref["tx_input_n"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
                if (outputN >= 0) net += value
                if (inputN >= 0) net -= value
                ref["confirmed"]?.jsonPrimitive?.content?.let {
                    confirmedAt = parseInstant(it) ?: confirmedAt
                }
                confirmations = maxOf(
                    confirmations,
                    ref["confirmations"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
                )
            }
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = confirmedAt,
                amountRaw = net,
                counterparty = null,
                status = if (confirmations > 0) "Confirmed" else "Pending",
            )
        }.sortedByDescending { it.timestampMillis ?: Long.MIN_VALUE }
    }

    // ---------- SoChain (ZEC) ----------

    fun parseSoChain(root: JsonObject): List<NonEvmHistoryItem> {
        if (root["status"]?.jsonPrimitive?.content != "success") {
            throw IllegalStateException("SoChain transactions read failed")
        }
        val txs = root["data"]?.jsonObject?.get("transactions")?.jsonArray
            ?: throw IllegalStateException("SoChain response carried no transactions")
        return txs.mapNotNull { el ->
            val tx = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val hash = tx["hash"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val change = tx["balance_change"]?.jsonPrimitive?.content
                ?.toBigDecimalOrNull()
            val time = tx["time"]?.jsonPrimitive?.content?.toLongOrNull()
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = time?.times(1000),
                amountRaw = change?.movePointRight(8)?.toBigInteger(),
                counterparty = null,
                status = if ((tx["block"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0) > 0) {
                    "Confirmed"
                } else {
                    "Pending"
                },
            )
        }
    }

    // ---------- Cosmos ----------

    fun parseCosmosTxs(
        root: JsonObject,
        chain: CosmosChain,
        address: String,
    ): List<NonEvmHistoryItem> {
        val responses = root["tx_responses"]?.jsonArray
            ?: throw IllegalStateException("Cosmos tx search carried no tx_responses")
        return responses.mapNotNull { el ->
            val resp = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val hash = resp["txhash"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val code = resp["code"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            val timestamp = resp["timestamp"]?.jsonPrimitive?.content
            // Net from transfer events in the native denom;
            // counterparty from the first MsgSend touching us.
            var net = BigInteger.ZERO
            var sawTransfer = false
            for (eventEl in resp["events"]?.jsonArray ?: JsonArray(emptyList())) {
                val event = runCatching { eventEl.jsonObject }.getOrNull() ?: continue
                if (event["type"]?.jsonPrimitive?.content != "transfer") continue
                val attrs = mutableMapOf<String, String>()
                for (attrEl in event["attributes"]?.jsonArray ?: JsonArray(emptyList())) {
                    val attr = runCatching { attrEl.jsonObject }.getOrNull() ?: continue
                    val key = attr["key"]?.jsonPrimitive?.content ?: continue
                    val value = attr["value"]?.jsonPrimitive?.content ?: continue
                    attrs[key] = value
                }
                val amount = parseCosmosCoin(attrs["amount"], chain.denom) ?: continue
                if (attrs["recipient"] == address) {
                    net += amount; sawTransfer = true
                }
                if (attrs["sender"] == address) {
                    net -= amount; sawTransfer = true
                }
            }
            var counterparty: String? = null
            val messages = resp["tx"]?.jsonObject?.get("body")?.jsonObject
                ?.get("messages")?.jsonArray ?: JsonArray(emptyList())
            for (msgEl in messages) {
                val msg = runCatching { msgEl.jsonObject }.getOrNull() ?: continue
                val from = msg["from_address"]?.jsonPrimitive?.content
                val to = msg["to_address"]?.jsonPrimitive?.content
                if (from == address && to != null) counterparty = to
                if (to == address && from != null) counterparty = from
            }
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = parseInstant(timestamp),
                amountRaw = if (sawTransfer) net else null,
                counterparty = counterparty,
                status = if (code == 0L) "Confirmed" else "Failed",
            )
        }
    }

    /** "123uatom" (possibly comma-joined multi-coin) → the [denom] leg, or null. */
    internal fun parseCosmosCoin(text: String?, denom: String): BigInteger? {
        if (text == null) return null
        for (part in text.split(",")) {
            val trimmed = part.trim()
            if (trimmed.endsWith(denom)) {
                return trimmed.removeSuffix(denom).toBigIntegerOrNull()
            }
        }
        return null
    }

    // ---------- TON ----------

    fun parseTonEvents(root: JsonObject, address: String): List<NonEvmHistoryItem> {
        val events = root["events"]?.jsonArray
            ?: throw IllegalStateException("tonapi response carried no events")
        val ownRaw = TonAddress.toRaw(address)?.lowercase()
        val items = mutableListOf<NonEvmHistoryItem>()
        for (el in events) {
            val event = runCatching { el.jsonObject }.getOrNull() ?: continue
            val eventId = event["event_id"]?.jsonPrimitive?.content ?: continue
            val timestamp = event["timestamp"]?.jsonPrimitive?.content?.toLongOrNull()
            for (actionEl in event["actions"]?.jsonArray ?: JsonArray(emptyList())) {
                val action = runCatching { actionEl.jsonObject }.getOrNull() ?: continue
                if (action["type"]?.jsonPrimitive?.content != "TonTransfer") continue
                val transfer = action["TonTransfer"]?.jsonObject ?: continue
                val sender = transfer["sender"]?.jsonObject
                    ?.get("address")?.jsonPrimitive?.content
                val recipient = transfer["recipient"]?.jsonObject
                    ?.get("address")?.jsonPrimitive?.content
                val amount = transfer["amount"]?.jsonPrimitive?.content
                    ?.toBigIntegerOrNull() ?: continue
                val net = when {
                    recipient?.lowercase() == ownRaw && sender?.lowercase() == ownRaw ->
                        BigInteger.ZERO
                    recipient?.lowercase() == ownRaw -> amount
                    sender?.lowercase() == ownRaw -> -amount
                    else -> continue
                }
                items += NonEvmHistoryItem(
                    hash = eventId,
                    timestampMillis = timestamp?.times(1000),
                    amountRaw = net,
                    counterparty = if (net.signum() >= 0) sender else recipient,
                    status = if (action["status"]?.jsonPrimitive?.content == "ok") {
                        "Confirmed"
                    } else {
                        action["status"]?.jsonPrimitive?.content
                    },
                )
            }
        }
        return items
    }

    // ---------- Tron ----------

    fun parseTronGrid(root: JsonObject, address: String): List<NonEvmHistoryItem> {
        val data = root["data"]?.jsonArray
            ?: throw IllegalStateException("TronGrid response carried no data")
        val ownHex = TronAddress.toHex(address)?.lowercase()
        return data.mapNotNull { el ->
            val tx = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val hash = tx["txID"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val timestamp = tx["block_timestamp"]?.jsonPrimitive?.content?.toLongOrNull()
            val ret = tx["ret"]?.jsonArray?.firstOrNull()
                ?.let { runCatching { it.jsonObject }.getOrNull() }
                ?.get("contractRet")?.jsonPrimitive?.content
            val contract = tx["raw_data"]?.jsonObject?.get("contract")?.jsonArray
                ?.firstOrNull()?.let { runCatching { it.jsonObject }.getOrNull() }
            val value = contract?.get("parameter")?.jsonObject?.get("value")?.jsonObject
            val ownerHex = value?.get("owner_address")?.jsonPrimitive?.content?.lowercase()
            val toHex = value?.get("to_address")?.jsonPrimitive?.content?.lowercase()
            val amount = value?.get("amount")?.jsonPrimitive?.content?.toBigIntegerOrNull()
            val isTransfer = contract?.get("type")?.jsonPrimitive?.content == "TransferContract"
            val net = if (isTransfer && amount != null) {
                when {
                    ownerHex == ownHex && toHex == ownHex -> BigInteger.ZERO
                    toHex == ownHex -> amount
                    ownerHex == ownHex -> -amount
                    else -> null
                }
            } else {
                null
            }
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = timestamp,
                amountRaw = net,
                counterparty = when {
                    net == null -> null
                    net.signum() >= 0 -> ownerHex?.let { tronHexToBase58(it) }
                    else -> toHex?.let { tronHexToBase58(it) }
                },
                status = when (ret) {
                    "SUCCESS" -> "Confirmed"
                    null -> null
                    else -> "Failed"
                },
            )
        }
    }

    /** "41"+40hex → T… address, or the hex itself when malformed. */
    internal fun tronHexToBase58(hex: String): String {
        val clean = hex.removePrefix("0x").lowercase()
        if (clean.length != 42 || !clean.startsWith("41")) return hex
        val bytes = runCatching {
            ByteArray(20) { clean.substring(2 + it * 2, 4 + it * 2).toInt(16).toByte() }
        }.getOrNull() ?: return hex
        return TronAddress.encode(bytes)
    }

    // ---------- Sui ----------

    fun parseSuiTransactions(data: JsonObject, address: String): List<NonEvmHistoryItem> {
        val nodes = data["address"]?.jsonObject?.get("transactions")?.jsonObject
            ?.get("nodes")?.jsonArray
            ?: throw IllegalStateException("Sui history response carried no transactions")
        val own = address.lowercase()
        return nodes.mapNotNull { el ->
            val tx = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val digest = tx["digest"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val sender = tx["sender"]?.jsonObject?.get("address")
                ?.jsonPrimitive?.content
            val effects = tx["effects"]?.jsonObject
            var net: BigInteger? = null
            val changes = effects?.get("balanceChanges")?.jsonObject
                ?.get("nodes")?.jsonArray ?: JsonArray(emptyList())
            for (changeEl in changes) {
                val change = runCatching { changeEl.jsonObject }.getOrNull() ?: continue
                val owner = change["owner"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content?.lowercase()
                val coinType = change["coinType"]?.jsonObject?.get("repr")
                    ?.jsonPrimitive?.content ?: continue
                if (owner != own || !coinType.endsWith("::sui::SUI")) continue
                val amount = change["amount"]?.jsonPrimitive?.content
                    ?.toBigIntegerOrNull() ?: continue
                net = (net ?: BigInteger.ZERO) + amount
            }
            NonEvmHistoryItem(
                hash = digest,
                timestampMillis = parseInstant(
                    effects?.get("timestamp")?.jsonPrimitive?.content,
                ),
                amountRaw = net,
                counterparty = sender?.takeIf { it.lowercase() != own },
                status = when (effects?.get("status")?.jsonPrimitive?.content) {
                    "SUCCESS" -> "Confirmed"
                    null -> null
                    else -> "Failed"
                },
            )
        }
    }

    // ---------- Aptos ----------

    fun parseAptosActivities(data: JsonObject): List<NonEvmHistoryItem> {
        val rows = data["fungible_asset_activities"]?.jsonArray
            ?: throw IllegalStateException("Aptos indexer response carried no activities")
        return rows.mapNotNull { el ->
            val row = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val version = row["transaction_version"]?.jsonPrimitive?.content
                ?: return@mapNotNull null
            // Native APT only: the fungible-asset metadata
            // address 0xa (and the legacy coin type string).
            val assetType = row["asset_type"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val isApt = assetType == "0xa" ||
                assetType.endsWith("::aptos_coin::AptosCoin") ||
                assetType.removePrefix("0x").trimStart('0') == "a"
            if (!isApt) return@mapNotNull null
            val amount = row["amount"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            val type = row["type"]?.jsonPrimitive?.content ?: ""
            val signed = amount?.let {
                when {
                    type.contains("deposit", ignoreCase = true) -> it
                    type.contains("withdraw", ignoreCase = true) -> -it
                    else -> null
                }
            }
            NonEvmHistoryItem(
                hash = "version $version",
                timestampMillis = parseInstant(
                    row["transaction_timestamp"]?.jsonPrimitive?.content,
                ),
                amountRaw = signed,
                counterparty = null,
                status = "Confirmed",
            )
        }
    }

    // ---------- Cardano ----------

    /** (tx_hash, block_time seconds) stubs, newest first as returned. */
    fun parseKoiosAddressTxs(root: JsonArray): List<Pair<String, Long?>> =
        root.mapNotNull { el ->
            val tx = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val hash = tx["tx_hash"]?.jsonPrimitive?.content ?: return@mapNotNull null
            hash to tx["block_time"]?.jsonPrimitive?.content?.toLongOrNull()
        }

    fun parseKoiosTxInfos(
        infos: JsonArray,
        stubs: List<Pair<String, Long?>>,
        address: String,
    ): List<NonEvmHistoryItem> {
        val byHash = mutableMapOf<String, JsonObject>()
        for (el in infos) {
            val info = runCatching { el.jsonObject }.getOrNull() ?: continue
            val hash = info["tx_hash"]?.jsonPrimitive?.content ?: continue
            byHash[hash] = info
        }
        return stubs.map { (hash, blockTime) ->
            val info = byHash[hash]
            var net: BigInteger? = null
            var counterparty: String? = null
            if (info != null) {
                var sum = BigInteger.ZERO
                var sawOwn = false
                for (outEl in info["outputs"]?.jsonArray ?: JsonArray(emptyList())) {
                    val output = runCatching { outEl.jsonObject }.getOrNull() ?: continue
                    val bech32 = output["payment_addr"]?.jsonObject
                        ?.get("bech32")?.jsonPrimitive?.content
                    val value = output["value"]?.jsonPrimitive?.content
                        ?.toBigIntegerOrNull() ?: continue
                    if (bech32 == address) {
                        sum += value; sawOwn = true
                    } else if (counterparty == null) {
                        counterparty = bech32
                    }
                }
                for (inEl in info["inputs"]?.jsonArray ?: JsonArray(emptyList())) {
                    val input = runCatching { inEl.jsonObject }.getOrNull() ?: continue
                    val bech32 = input["payment_addr"]?.jsonObject
                        ?.get("bech32")?.jsonPrimitive?.content
                    val value = input["value"]?.jsonPrimitive?.content
                        ?.toBigIntegerOrNull() ?: continue
                    if (bech32 == address) {
                        sum -= value; sawOwn = true
                    }
                }
                // Koios sometimes returns an empty inputs
                // array (probed); when our address only
                // appears in outputs the net is the received
                // sum, and when it appears nowhere the amount
                // is honestly unstated.
                if (sawOwn) net = sum
            }
            NonEvmHistoryItem(
                hash = hash,
                timestampMillis = (info?.get("tx_timestamp")?.jsonPrimitive?.content
                    ?.toLongOrNull() ?: blockTime)?.times(1000),
                amountRaw = net,
                counterparty = counterparty,
                status = "Confirmed",
            )
        }
    }

    // ---------- shared ----------

    internal fun parseInstant(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching {
                // Cosmos timestamps can carry nanoseconds
                // beyond Instant's parser tolerance in some
                // LCD builds — truncate the fraction to 9.
                val fixed = text.replace(Regex("\\.(\\d{9})\\d+"), ".$1")
                Instant.parse(fixed).toEpochMilli()
            }.getOrNull()
    }

    /** Blockchair "yyyy-MM-dd HH:mm:ss" (UTC) → epoch millis. */
    internal fun parseUtcDateTime(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return runCatching {
            Instant.parse(text.replace(" ", "T") + "Z").toEpochMilli()
        }.getOrNull()
    }
}
