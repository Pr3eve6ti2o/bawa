package com.bawa.wallet.data

import com.bawa.wallet.data.network.HttpStatusException
import com.bawa.wallet.data.network.HttpTransport
import com.bawa.wallet.data.network.OkHttpHttpTransport
import com.bawa.wallet.data.network.getText
import java.math.BigInteger
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// Live transaction history (Step 5, Lane B). Mirrors the web's history
// sources (apps/web/src/wallet/chains.ts + adapters/evm.ts, sol.ts,
// trx.ts, ton.ts, btc.ts, ltc.ts, doge.ts):
//  - EVM: the 12 chains whose keyless indexer the web probed live —
//    Blockscout txlist (matic, arb, op, base, celo, scroll,
//    aurora), Routescan (eth, avax, mantle), Etherscan V2 keyless
//    (linea), gnosisscan.io (gnosis); plus the 9 explorer-only chains
//    whose history comes from their explorers' Blockscout v2 API
//    (manta, ronin, fuse, syscoin, songbird, pulsechain, etc, flare,
//    zetachain). Every other EVM chain answers Unavailable: no
//    keyless indexer covers it.
//  - SOL: getSignaturesForAddress (confirmationStatus distinguishes
//    Pending / Included / Confirmed; err marks Failed).
//  - TRX: Trongrid account transactions, TronScan as fallback.
//  - TON: TonCenter getTransactions (every registry endpoint in
//    turn), TonAPI as fallback; lookup by hash via TonAPI
//    /v2/blockchain/transactions/{hash}.
//  - BTC/LTC: Esplora /address/{address}/txs.
//  - DOGE: SoChain in+out (merged newest-first), BlockCypher as fallback.
// The four statuses stay distinct; nothing is merged and nothing is
// invented. lookup() resolves one hash through the same source (for
// EVM chains, through the RPC: receipt present -> Confirmed/Failed,
// transaction without receipt -> Pending). Read-only throughout.

class LiveHistoryRepository(
    private val registry: ChainRegistry,
    private val transport: HttpTransport = OkHttpHttpTransport(),
    /** Delay before retrying an Etherscan V2 quota hit (1 request / 5 s per IP). Tests pass 0. */
    private val etherscanRetryDelayMs: Long = 6000
) : HistoryRepository {

    override suspend fun history(chainId: String, address: String): HistoryResult {
        val chain = registry.chainById(chainId)
            ?: return HistoryResult.Unavailable(
                "Unknown chain \"$chainId\": no history source is configured."
            )
        return try {
            when (chainId) {
                "sol" -> solHistory(chain, address)
                "trx" -> tronHistory(chain, address)
                "ton" -> tonHistory(chain, address)
                "btc", "ltc" -> esploraHistory(chain, address)
                "doge" -> dogeHistory(chain, address)
                else -> if (chain.evmChainId != null) {
                    evmHistory(chain, address)
                } else {
                    HistoryResult.Unavailable(
                        "History is not connected for ${chain.name} yet — " +
                            "no keyless indexer covers this chain, so only the balance shows here."
                    )
                }
            }
        } catch (e: Exception) {
            HistoryResult.Unavailable(
                "History lookup failed for ${chain.name}: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    override suspend fun lookup(chainId: String, txHash: String): HistoryResult {
        val chain = registry.chainById(chainId)
            ?: return HistoryResult.Unavailable(
                "Unknown chain \"$chainId\": no history source is configured."
            )
        return try {
            when (chainId) {
                "sol" -> solLookup(chain, txHash)
                "trx" -> tronLookup(chain, txHash)
                "ton" -> tonLookup(chain, txHash)
                "btc", "ltc" -> esploraLookup(chain, txHash)
                "doge" -> dogeLookup(chain, txHash)
                else -> if (chain.evmChainId != null) {
                    evmLookup(chain, txHash)
                } else {
                    HistoryResult.Unavailable(
                        "History is not connected for ${chain.name} yet — " +
                            "no keyless indexer covers this chain."
                    )
                }
            }
        } catch (e: Exception) {
            HistoryResult.Unavailable(
                "Transaction lookup failed for ${chain.name}: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    /**
     * Explorer link for a transaction: the registry's per-chain
     * pattern first (ChainRegistry.explorerTxUrl), falling back to
     * the history source's explorer base. 65 chains carry a pattern;
     * the rest (incl. btc/ltc/sol/trx/ton/doge and the EVM history
     * chains) have none, so the source's base stays the link. The
     * fully-hardcoded explorer URLs in the sol/trx/ton/doge lookups
     * stay as-is for the same reason (no pattern in the registry).
     */
    private fun explorerUrlFor(chain: ChainRecord, hash: String, fallbackBase: String?): String? =
        registry.explorerTxUrl(chain.id, hash) ?: fallbackBase?.let { "$it/tx/$hash" }

    // --- EVM (Etherscan-family txlist) -----------------------------------

    private suspend fun evmHistory(chain: ChainRecord, address: String): HistoryResult {
        if (!isEvmAddress(address)) {
            return HistoryResult.Unavailable("Invalid Ethereum address.")
        }
        // The nine explorer-only chains read history from their
        // explorers' Blockscout v2 API (F4).
        if (chain.id in BLOCKSCOUT_V2_HISTORY_SOURCES) {
            return blockscoutV2History(chain, address)
        }
        val source = EVM_HISTORY_SOURCES[chain.id]
            ?: return HistoryResult.Unavailable(
                "History is not connected for ${chain.name} yet — no keyless " +
                    "indexer covers this chain, so only the balance shows here."
            )
        val (baseUrl, explorerBase) = source
        val separator = if (baseUrl.contains("?")) "&" else "?"
        val url = "$baseUrl${separator}module=account&action=txlist" +
            "&address=$address&page=1&offset=20&sort=desc"
        val isEtherscanV2 = baseUrl.contains("api.etherscan.io/v2")
        var raw: JsonObject?
        var attempts = 0
        while (true) {
            attempts++
            val text = try {
                transport.getText(url)
            } catch (e: Exception) {
                return HistoryResult.Unavailable(
                    "History request failed for ${chain.name}: " +
                        (e.message ?: e.javaClass.simpleName)
                )
            }
            raw = parseJsonObject(text)
                ?: return HistoryResult.Unavailable(
                    "The history answer for ${chain.name} was not valid JSON."
                )
            // Etherscan V2's keyless tier allows 1 request / 5 s per IP
            // and answers NOTOK "Missing/Invalid API Key" inside the
            // window — the same message as a missing key. One retry
            // after the window clears it; a second NOTOK is the error.
            val quotaHit = isEtherscanV2 && attempts == 1 &&
                raw.stringField("status") != "1" &&
                ((raw.stringField("message")?.contains("Missing/Invalid API Key") == true) ||
                    (raw.stringField("result")?.contains("Missing/Invalid API Key") == true))
            if (!quotaHit) break
            if (etherscanRetryDelayMs > 0) delay(etherscanRetryDelayMs)
        }
        val root = raw ?: return HistoryResult.Unavailable(
            "The history answer for ${chain.name} was not valid JSON."
        )
        if (root.stringField("status") != "1") {
            val message = root.stringField("message") ?: ""
            if (message.contains("No transactions found")) {
                return HistoryResult.Available(emptyList())
            }
            return HistoryResult.Unavailable(
                "History request failed for ${chain.name}: ${message.ifEmpty { "indexer error" }}"
            )
        }
        val entries = try {
            root["result"]?.jsonArray
        } catch (e: Exception) {
            null
        } ?: return HistoryResult.Unavailable(
            "The history answer for ${chain.name} was not a transaction list."
        )
        val txs = entries.mapNotNull { entry ->
            try {
                val obj = entry.jsonObject
                val hash = obj.stringField("hash") ?: return@mapNotNull null
                val failed = obj.stringField("txreceipt_status") == "0" ||
                    obj.stringField("isError") == "1"
                TransactionRecord(
                    hash = hash,
                    chainId = chain.id,
                    status = if (failed) TransactionStatus.Failed else TransactionStatus.Confirmed,
                    explorerUrl = explorerUrlFor(chain, hash, explorerBase)
                )
            } catch (e: Exception) {
                null
            }
        }
        return HistoryResult.Available(txs)
    }

    /**
     * Blockscout v2 history for the nine explorer-only chains
     * (V2_PRIMARY_HISTORY_CHAINS on the web): GET
     * {apiBase}/addresses/{address}/transactions?items_count=20.
     * An empty items list is conclusive (newest-first) — Available
     * with no transactions. A failed fetch or a malformed answer is
     * Unavailable, never a false empty list.
     */
    private suspend fun blockscoutV2History(chain: ChainRecord, address: String): HistoryResult {
        val (apiBase, explorerBase) = BLOCKSCOUT_V2_HISTORY_SOURCES[chain.id]
            ?: return HistoryResult.Unavailable(
                "History is not connected for ${chain.name} yet — no keyless " +
                    "indexer covers this chain, so only the balance shows here."
            )
        val url = "$apiBase/addresses/$address/transactions?items_count=20"
        val text = try {
            transport.getText(url)
        } catch (e: Exception) {
            return HistoryResult.Unavailable(
                "History request failed for ${chain.name}: " +
                    (e.message ?: e.javaClass.simpleName)
            )
        }
        val items = parseJsonObject(text)?.let {
            try {
                it["items"]?.jsonArray
            } catch (e: Exception) {
                null
            }
        } ?: return HistoryResult.Unavailable(
            "The history answer for ${chain.name} was not a transaction list."
        )
        return HistoryResult.Available(items.mapNotNull { entry ->
            try {
                val obj = entry.jsonObject
                val hash = obj.stringField("hash") ?: return@mapNotNull null
                val failed = obj.stringField("status") == "error"
                TransactionRecord(
                    hash = hash,
                    chainId = chain.id,
                    status = if (failed) TransactionStatus.Failed else TransactionStatus.Confirmed,
                    explorerUrl = explorerUrlFor(chain, hash, explorerBase)
                )
            } catch (e: Exception) {
                null
            }
        })
    }

    private suspend fun evmLookup(chain: ChainRecord, txHash: String): HistoryResult {
        if (!txHash.startsWith("0x") || txHash.length != 66) {
            return HistoryResult.Unavailable("Invalid transaction hash.")
        }
        val explorerBase = EVM_HISTORY_SOURCES[chain.id]?.second
        val explorerUrl = explorerUrlFor(chain, txHash, explorerBase)
        // Receipt present -> Confirmed/Failed; transaction without a
        // receipt -> still pending in the mempool.
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                // 1D-F08: the balance sweep disqualifies a wrong-chain
                // endpoint via eth_chainId before trusting its answer
                // (LiveBalanceRepository.sweepJsonRpc); the lookup
                // must do the same, or a misconfigured endpoint
                // serving another chain could return that chain's
                // receipt for the same hash — a replayed transaction
                // exists on two chains with one hash. A mismatch (or
                // a failed check) disqualifies the endpoint and the
                // sweep moves on.
                if (chain.evmChainId != null && !chainIdMatches(base, chain.evmChainId)) {
                    continue
                }
                val tx = jsonRpcCall(transport, base, "eth_getTransactionByHash", buildJsonArray {
                    add(JsonPrimitive(txHash))
                })
                // A JSON null result means "not found" on this endpoint;
                // keep sweeping rather than reporting it.
                if (tx.toString() == "null") continue
                val receipt = jsonRpcCall(transport, base, "eth_getTransactionReceipt", buildJsonArray {
                    add(JsonPrimitive(txHash))
                })
                if (receipt.toString() == "null") {
                    return HistoryResult.Available(
                        listOf(
                            TransactionRecord(txHash, chain.id, TransactionStatus.Pending, explorerUrl)
                        )
                    )
                }
                val statusHex = try {
                    receipt.jsonObject.stringField("status")
                } catch (e: Exception) {
                    null
                }
                // A receipt without a status field is pre-Byzantium:
                // the transaction is on chain but its outcome is unknown
                // — Included, never Confirmed (F14).
                val status = when (statusHex) {
                    "0x0" -> TransactionStatus.Failed
                    "0x1" -> TransactionStatus.Confirmed
                    else -> TransactionStatus.Included
                }
                return HistoryResult.Available(
                    listOf(TransactionRecord(txHash, chain.id, status, explorerUrl))
                )
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        return HistoryResult.Unavailable(
            "Transaction not found on ${chain.name}." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    /** True when [base] answers eth_chainId with [expected] (1D-F08; mirrors LiveBalanceRepository). */
    private suspend fun chainIdMatches(base: String, expected: Int): Boolean {
        return try {
            val result = jsonRpcCall(transport, base, "eth_chainId", buildJsonArray { })
            hexToBigInteger(result.jsonPrimitive.content) == BigInteger.valueOf(expected.toLong())
        } catch (e: Exception) {
            false
        }
    }

    // --- Solana ------------------------------------------------------------

    private suspend fun solHistory(chain: ChainRecord, address: String): HistoryResult {
        val signatures = solSignatures(chain, address)
            ?: return HistoryResult.Unavailable(
                "All RPC endpoints failed for ${chain.name}; no history could be read."
            )
        val txs = signatures.mapNotNull { entry ->
            try {
                val obj = entry.jsonObject
                val signature = obj.stringField("signature") ?: return@mapNotNull null
                val hasError = obj["err"] != null && obj["err"].toString() != "null"
                val confirmation = obj.stringField("confirmationStatus")
                val status = when {
                    hasError -> TransactionStatus.Failed
                    confirmation == "finalized" -> TransactionStatus.Confirmed
                    confirmation == "confirmed" -> TransactionStatus.Included
                    confirmation == "processed" -> TransactionStatus.Pending
                    // An unknown or missing confirmationStatus is not a
                    // confirmation: Included, never Confirmed (F14).
                    else -> TransactionStatus.Included
                }
                TransactionRecord(
                    hash = signature,
                    chainId = chain.id,
                    status = status,
                    explorerUrl = "https://explorer.solana.com/tx/$signature"
                )
            } catch (e: Exception) {
                null
            }
        }
        return HistoryResult.Available(txs)
    }

    private suspend fun solLookup(chain: ChainRecord, txHash: String): HistoryResult {
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val result = jsonRpcCall(transport, 
                    base,
                    "getTransaction",
                    buildJsonArray {
                        add(JsonPrimitive(txHash))
                        add(buildJsonObject {
                            put("encoding", "jsonParsed")
                            // 1D-F02: 0 fails on every versioned
                            // transaction (v0 and v1; RPC error -32015)
                            // — transaction v1 is live on mainnet
                            // since 2026-09-15, so 0 made the lookup
                            // misreport existing transactions as not
                            // found. 1 captures legacy, v0 and v1.
                            put("maxSupportedTransactionVersion", 1)
                        })
                    }
                )
                // A JSON null result means "not found" on this endpoint;
                // keep sweeping rather than reporting it.
                if (result.toString() == "null") continue
                val meta = try {
                    result.jsonObject.objectField("meta")
                } catch (e: Exception) {
                    null
                }
                val failed = meta != null &&
                    meta["err"] != null && meta["err"].toString() != "null"
                val status = if (failed) TransactionStatus.Failed else TransactionStatus.Confirmed
                return HistoryResult.Available(
                    listOf(
                        TransactionRecord(
                            txHash,
                            chain.id,
                            status,
                            "https://explorer.solana.com/tx/$txHash"
                        )
                    )
                )
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        return HistoryResult.Unavailable(
            "Transaction not found on ${chain.name}." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    private suspend fun solSignatures(chain: ChainRecord, address: String): JsonArray? {
        for (base in chain.rpcEndpoints) {
            try {
                val result = jsonRpcCall(transport, 
                    base,
                    "getSignaturesForAddress",
                    buildJsonArray {
                        add(JsonPrimitive(address))
                        add(buildJsonObject { put("limit", 20) })
                    }
                )
                return try {
                    result.jsonArray
                } catch (e: Exception) {
                    null
                } ?: continue
            } catch (e: Exception) {
                continue
            }
        }
        return null
    }

    // --- TRON --------------------------------------------------------------

    private suspend fun tronHistory(chain: ChainRecord, address: String): HistoryResult {
        // Trongrid first; TronScan as the fallback (the web's order).
        // The Trongrid base comes from the chain's registry endpoints,
        // not a hardcoded URL (F16); TronScan is not in the registry
        // and stays a named fallback constant.
        val tronGridBase = chain.rpcEndpoints.firstOrNull { it.contains("trongrid.io") }
        if (tronGridBase != null) {
            try {
                val text = transport.getText(
                    "$tronGridBase/v1/accounts/$address/transactions" +
                        "?limit=20&order_by=block_timestamp,desc"
                )
            val data = parseJsonObject(text)?.let {
                try {
                    it["data"]?.jsonArray
                } catch (e: Exception) {
                    null
                }
            }
            if (data != null) {
                return HistoryResult.Available(data.mapNotNull { entry ->
                    try {
                        val obj = entry.jsonObject
                        val hash = obj.stringField("txID") ?: return@mapNotNull null
                        val ret = try {
                            obj["ret"]?.jsonArray?.firstOrNull()?.jsonObject
                        } catch (e: Exception) {
                            null
                        }
                        val contractRet = ret?.stringField("contractRet")
                        TransactionRecord(
                            hash = hash,
                            chainId = chain.id,
                            status = if (contractRet == "SUCCESS") {
                                TransactionStatus.Confirmed
                            } else {
                                TransactionStatus.Failed
                            },
                            explorerUrl = "https://tronscan.org/#/transaction/$hash"
                        )
                    } catch (e: Exception) {
                        null
                    }
                })
            }
        } catch (e: Exception) {
            // Fall through to TronScan.
        }
        }
        return try {
            val text = transport.getText(
                "$TRONSCAN_BASE_URL/api/transaction" +
                    "?sort=-timestamp&limit=20&address=$address"
            )
            val data = parseJsonObject(text)?.let {
                try {
                    it["data"]?.jsonArray
                } catch (e: Exception) {
                    null
                }
            } ?: return HistoryResult.Unavailable(
                "All TRON history endpoints failed; no history could be read."
            )
            HistoryResult.Available(data.mapNotNull { entry ->
                try {
                    val obj = entry.jsonObject
                    val hash = obj.stringField("hash") ?: return@mapNotNull null
                    val contractRet = obj.stringField("contractRet")
                    TransactionRecord(
                        hash = hash,
                        chainId = chain.id,
                        status = if (contractRet == "SUCCESS") {
                            TransactionStatus.Confirmed
                        } else {
                            TransactionStatus.Failed
                        },
                        explorerUrl = "https://tronscan.org/#/transaction/$hash"
                    )
                } catch (e: Exception) {
                    null
                }
            })
        } catch (e: Exception) {
            HistoryResult.Unavailable(
                "All TRON history endpoints failed; no history could be read. " +
                    "Last error: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private suspend fun tronLookup(chain: ChainRecord, txHash: String): HistoryResult {
        // Trongrid first; TronScan as the fallback — the same order
        // tronHistory uses. The lookup had no fallback at all (F5):
        // a Trongrid outage made every lookup fail. The Trongrid base
        // comes from the chain's registry endpoints (F16).
        val tronGridBase = chain.rpcEndpoints.firstOrNull { it.contains("trongrid.io") }
        if (tronGridBase != null) {
            try {
                val text = transport.getText("$tronGridBase/v1/transactions/$txHash")
                val data = parseJsonObject(text)?.let {
                    try {
                        it["data"]?.jsonArray
                    } catch (e: Exception) {
                        null
                    }
                }
                if (data != null && data.isNotEmpty()) {
                    val obj = data[0].jsonObject
                    val ret = try {
                        obj["ret"]?.jsonArray?.firstOrNull()?.jsonObject
                    } catch (e: Exception) {
                        null
                    }
                    val status = if (ret?.stringField("contractRet") == "SUCCESS") {
                        TransactionStatus.Confirmed
                    } else {
                        TransactionStatus.Failed
                    }
                    return HistoryResult.Available(
                        listOf(
                            TransactionRecord(
                                txHash,
                                chain.id,
                                status,
                                "https://tronscan.org/#/transaction/$txHash"
                            )
                        )
                    )
                }
                // Empty data: fall through to TronScan.
            } catch (e: Exception) {
                // Fall through to TronScan.
            }
        }
        // TronScan /api/transaction-info answers one object with a
        // top-level contractRet (verified live 2026-12-01 against a
        // real hash); a missing contractRet means it did not return
        // this transaction.
        return try {
            val text = transport.getText("$TRONSCAN_BASE_URL/api/transaction-info?hash=$txHash")
            val root = parseJsonObject(text)
                ?: return HistoryResult.Unavailable(
                    "Transaction not found on ${chain.name}."
                )
            val contractRet = root.stringField("contractRet")
                ?: return HistoryResult.Unavailable(
                    "TronScan did not return this transaction on ${chain.name}."
                )
            HistoryResult.Available(
                listOf(
                    TransactionRecord(
                        txHash,
                        chain.id,
                        if (contractRet == "SUCCESS") {
                            TransactionStatus.Confirmed
                        } else {
                            TransactionStatus.Failed
                        },
                        "https://tronscan.org/#/transaction/$txHash"
                    )
                )
            )
        } catch (e: Exception) {
            HistoryResult.Unavailable(
                "Transaction lookup failed for ${chain.name}: " +
                    (e.message ?: e.javaClass.simpleName)
            )
        }
    }

    // --- TON ---------------------------------------------------------------

    private suspend fun tonHistory(chain: ChainRecord, address: String): HistoryResult {
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val result = jsonRpcCall(transport, base, "getTransactions", buildJsonObject {
                    put("address", address)
                    put("limit", 20)
                })
                val list = try {
                    result.jsonArray
                } catch (e: Exception) {
                    null
                }
                if (list == null) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                return HistoryResult.Available(list.mapNotNull { entry ->
                    try {
                        val obj = entry.jsonObject
                        val txId = obj.objectField("transaction_id") ?: return@mapNotNull null
                        val hashBase64 = txId.stringField("hash") ?: return@mapNotNull null
                        val hashHex = base64ToHex(hashBase64) ?: return@mapNotNull null
                        // TonCenter getTransactions only returns transactions
                        // already on chain.
                        TransactionRecord(
                            hash = hashHex,
                            chainId = chain.id,
                            status = TransactionStatus.Confirmed,
                            explorerUrl = "https://tonviewer.com/transaction/$hashHex"
                        )
                    } catch (e: Exception) {
                        null
                    }
                })
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        // TonAPI REST fallback — the same fallback tonBalance uses.
        // Shape from the TonAPI v2 docs (not verified live from this
        // sandbox): {"transactions": [{"transaction_id": {"hash": <base64>},
        // "utime": ...}, ...]}. Any other shape is a failure to report,
        // never a wrong answer.
        try {
            val text = transport.getText(
                "${LiveBalanceRepository.TONAPI_BASE_URL}/v2/blockchain/accounts/$address/transactions?limit=20"
            )
            val txs = parseTonApiTxs(text, chain.id)
            if (txs != null) return HistoryResult.Available(txs)
            // The TonCenter error above is preserved: the TonAPI error
            // chains onto it instead of replacing it (F24).
            lastError = listOfNotNull(
                lastError,
                "unexpected response shape from ${LiveBalanceRepository.TONAPI_BASE_URL}"
            ).joinToString("; ")
        } catch (e: Exception) {
            lastError = listOfNotNull(
                lastError,
                "${e.message ?: e.javaClass.simpleName} (${LiveBalanceRepository.TONAPI_BASE_URL})"
            ).joinToString("; ")
        }
        return HistoryResult.Unavailable(
            "All TON history endpoints failed; no history could be read." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    /**
     * TonAPI /v2/blockchain/accounts/{address}/transactions, parsed
     * defensively: null when the envelope is not a transaction list.
     * A hash may arrive base64 (TonCenter-style) or as 64 hex chars;
     * either normalises to lowercase hex for the tonviewer link.
     */
    private fun parseTonApiTxs(text: String, chainId: String): List<TransactionRecord>? {
        val txs = parseJsonObject(text)?.let {
            try {
                it["transactions"]?.jsonArray
            } catch (e: Exception) {
                null
            }
        } ?: return null
        return txs.mapNotNull { entry ->
            try {
                val obj = entry.jsonObject
                val hashRaw = obj.objectField("transaction_id")?.stringField("hash")
                    ?: obj.stringField("hash")
                    ?: return@mapNotNull null
                val hashHex = tonHashToHex(hashRaw) ?: return@mapNotNull null
                TransactionRecord(
                    hash = hashHex,
                    chainId = chainId,
                    status = TransactionStatus.Confirmed,
                    explorerUrl = "https://tonviewer.com/transaction/$hashHex"
                )
            } catch (e: Exception) {
                null
            }
        }
    }

    /** A TON transaction hash in either wire form, as lowercase hex, or null. */
    private fun tonHashToHex(hash: String): String? {
        if (hash.matches(Regex("[0-9a-fA-F]{64}"))) return hash.lowercase()
        return base64ToHex(hash)
    }

    /**
     * TON lookup by hash via TonAPI: GET /v2/blockchain/transactions/
     * {hash} answers the transaction (hash, lt, account, success,
     * utime, ...) — verified live 2026-12-01 against a real hash from
     * TonCenter getTransactions (plain hex form; the hash:lt:account
     * form is refused with 400). A hash may arrive base64
     * (TonCenter-style) or as 64 hex chars; either normalises to
     * lowercase hex. TonAPI only returns on-chain transactions, so
     * success decides Confirmed vs Failed; a 404 means no transaction
     * with that hash exists.
     */
    private suspend fun tonLookup(chain: ChainRecord, txHash: String): HistoryResult {
        val hashHex = tonHashToHex(txHash)
            ?: return HistoryResult.Unavailable("Invalid transaction hash.")
        val text = try {
            transport.getText(
                "${LiveBalanceRepository.TONAPI_BASE_URL}/v2/blockchain/transactions/$hashHex"
            )
        } catch (e: HttpStatusException) {
            if (e.statusCode == 404) {
                return HistoryResult.Unavailable(
                    "No TON transaction with that hash was found."
                )
            }
            return HistoryResult.Unavailable(
                "TonAPI answered HTTP ${e.statusCode}; no TON transaction could be read."
            )
        } catch (e: Exception) {
            return HistoryResult.Unavailable(
                "TonAPI could not be reached: ${e.message ?: e.javaClass.simpleName}"
            )
        }
        val obj = parseJsonObject(text)
            ?: return HistoryResult.Unavailable(
                "The TonAPI answer was not a transaction."
            )
        val successRaw = try {
            obj["success"]?.jsonPrimitive?.content
        } catch (e: Exception) {
            null
        }
        if (successRaw != "true" && successRaw != "false") {
            return HistoryResult.Unavailable(
                "The TonAPI answer was not a transaction."
            )
        }
        val echoed = obj.stringField("hash")
        if (echoed != null && echoed.lowercase() != hashHex) {
            return HistoryResult.Unavailable(
                "The TonAPI answer was for a different transaction."
            )
        }
        return HistoryResult.Available(
            listOf(
                TransactionRecord(
                    hash = hashHex,
                    chainId = chain.id,
                    status = if (successRaw == "true") {
                        TransactionStatus.Confirmed
                    } else {
                        TransactionStatus.Failed
                    },
                    explorerUrl = "https://tonviewer.com/transaction/$hashHex"
                )
            )
        )
    }

    // --- BTC / LTC (Esplora) ------------------------------------------------

    private suspend fun esploraHistory(chain: ChainRecord, address: String): HistoryResult {
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val text = transport.getText("$base/address/$address/txs")
                val list = parseJsonElement(text)?.let {
                    try {
                        it.jsonArray
                    } catch (e: Exception) {
                        null
                    }
                }
                if (list == null) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                val explorerBase = if (chain.id == "btc") {
                    "https://mempool.space"
                } else {
                    "https://litecoinspace.org"
                }
                return HistoryResult.Available(list.mapNotNull { entry ->
                    try {
                        val obj = entry.jsonObject
                        val txid = obj.stringField("txid") ?: return@mapNotNull null
                        val confirmed = obj.objectField("status")
                            ?.let {
                                try {
                                    it["confirmed"]?.jsonPrimitive?.content == "true"
                                } catch (e: Exception) {
                                    false
                                }
                            } ?: false
                        TransactionRecord(
                            hash = txid,
                            chainId = chain.id,
                            status = if (confirmed) {
                                TransactionStatus.Confirmed
                            } else {
                                TransactionStatus.Pending
                            },
                            explorerUrl = explorerUrlFor(chain, txid, explorerBase)
                        )
                    } catch (e: Exception) {
                        null
                    }
                })
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        return HistoryResult.Unavailable(
            "All ${chain.name} history endpoints failed; no history could be read." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    private suspend fun esploraLookup(chain: ChainRecord, txHash: String): HistoryResult {
        val explorerBase = if (chain.id == "btc") {
            "https://mempool.space"
        } else {
            "https://litecoinspace.org"
        }
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val text = transport.getText("$base/tx/$txHash")
                val obj = parseJsonObject(text)
                if (obj == null) {
                    // Invalid JSON from this endpoint is that
                    // endpoint's failure, not a "not found": sweep on.
                    lastError = "unexpected response shape from $base"
                    continue
                }
                val confirmed = obj.objectField("status")?.let {
                    try {
                        it["confirmed"]?.jsonPrimitive?.content == "true"
                    } catch (e: Exception) {
                        false
                    }
                } ?: false
                return HistoryResult.Available(
                    listOf(
                        TransactionRecord(
                            txHash,
                            chain.id,
                            if (confirmed) TransactionStatus.Confirmed else TransactionStatus.Pending,
                            explorerUrlFor(chain, txHash, explorerBase)
                        )
                    )
                )
            } catch (e: Exception) {
                if (e is HttpStatusException && e.statusCode == 404) {
                    // 1D-F09: a 404 is this endpoint's miss, not a
                    // verdict — a lagging or pruned Esplora instance
                    // can 404 a transaction another configured
                    // endpoint holds. Sweep on; "not found" is only
                    // reported after every endpoint 404s or fails.
                    lastError = "not found on $base (404)"
                    continue
                }
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
                continue
            }
        }
        return HistoryResult.Unavailable(
            "Transaction not found on ${chain.name}." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    // --- DOGE ---------------------------------------------------------------

    private suspend fun dogeHistory(chain: ChainRecord, address: String): HistoryResult {
        // SoChain first, then BlockCypher — the web's order. Both bases
        // come from the chain's registry endpoints (F16).
        val sochainBase = chain.rpcEndpoints.firstOrNull { it.contains("sochain.com") }
        val blockcypherBase = chain.rpcEndpoints.firstOrNull { it.contains("blockcypher.com") }
        if (sochainBase != null) {
            try {
                val inText = transport.getText(
                    "$sochainBase/transactions/DOGE/$address?direction=in"
                )
                val outText = transport.getText(
                    "$sochainBase/transactions/DOGE/$address?direction=out"
                )
            val inTxs = parseSochainTxs(inText, chain.id)
            val outTxs = parseSochainTxs(outText, chain.id)
            if (inTxs != null && outTxs != null) {
                // Each direction arrives newest-first; the merged list
                // must be newest-first too, so sort by the SoChain
                // timestamp instead of concatenating the two groups.
                return HistoryResult.Available(
                    (inTxs + outTxs)
                        .sortedByDescending { it.first }
                        .map { it.second }
                )
            }
            } catch (e: Exception) {
                // Fall through to BlockCypher.
            }
        }
        if (blockcypherBase == null) {
            return HistoryResult.Unavailable(
                "All Dogecoin history endpoints failed; no history could be read."
            )
        }
        return try {
            val text = transport.getText(
                "$blockcypherBase/addrs/$address/full?limit=20"
            )
            val txs = parseJsonObject(text)?.let {
                try {
                    it["txs"]?.jsonArray
                } catch (e: Exception) {
                    null
                }
            } ?: return HistoryResult.Unavailable(
                "All Dogecoin history endpoints failed; no history could be read."
            )
            HistoryResult.Available(txs.mapNotNull { entry ->
                try {
                    val obj = entry.jsonObject
                    val hash = obj.stringField("hash") ?: return@mapNotNull null
                    val confirmations = obj.numberStringField("confirmations")
                        ?.toLongOrNull() ?: 0L
                    TransactionRecord(
                        hash = hash,
                        chainId = chain.id,
                        status = if (confirmations > 0) {
                            TransactionStatus.Confirmed
                        } else {
                            TransactionStatus.Pending
                        },
                        explorerUrl = "https://live.blockcypher.com/doge/tx/$hash"
                    )
                } catch (e: Exception) {
                    null
                }
            })
        } catch (e: Exception) {
            HistoryResult.Unavailable(
                "All Dogecoin history endpoints failed; no history could be read. " +
                    "Last error: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    /**
     * SoChain /transactions entries as (unix time, record) pairs — the
     * caller sorts the merged in+out lists by time. An entry without a
     * usable time sorts last (time 0), never dropped.
     */
    private fun parseSochainTxs(text: String, chainId: String): List<Pair<Long, TransactionRecord>>? {
        val root = parseJsonObject(text) ?: return null
        if (root.stringField("status") != "success") return null
        val txs = root.objectField("data")?.let {
            try {
                it["transactions"]?.jsonArray
            } catch (e: Exception) {
                null
            }
        } ?: return null
        return txs.mapNotNull { entry ->
            try {
                val obj = entry.jsonObject
                val hash = obj.stringField("hash") ?: return@mapNotNull null
                val time = obj.numberStringField("time")?.toLongOrNull() ?: 0L
                // SoChain lists confirmed transactions only.
                time to TransactionRecord(
                    hash = hash,
                    chainId = chainId,
                    status = TransactionStatus.Confirmed,
                    explorerUrl = "https://dogechain.info/tx/$hash"
                )
            } catch (e: Exception) {
                null
            }
        }
    }

    private suspend fun dogeLookup(chain: ChainRecord, txHash: String): HistoryResult {
        // Both bases come from the chain's registry endpoints (F16),
        // and the answer is parsed once, not twice.
        val sochainBase = chain.rpcEndpoints.firstOrNull { it.contains("sochain.com") }
        if (sochainBase != null) {
            try {
                val text = transport.getText(
                    "$sochainBase/transaction/DOGE/$txHash"
                )
                val root = parseJsonObject(text)
                val data = root?.objectField("data")
                if (root?.stringField("status") == "success" && data != null) {
                val confirmations = data.numberStringField("confirmations")
                    ?.toLongOrNull() ?: 0L
                return HistoryResult.Available(
                    listOf(
                        TransactionRecord(
                            txHash,
                            chain.id,
                            if (confirmations > 0) {
                                TransactionStatus.Confirmed
                            } else {
                                TransactionStatus.Pending
                            },
                            "https://dogechain.info/tx/$txHash"
                        )
                    )
                )
            }
            } catch (e: Exception) {
                // Fall through to BlockCypher.
            }
        }
        val blockcypherBase = chain.rpcEndpoints.firstOrNull { it.contains("blockcypher.com") }
            ?: return HistoryResult.Unavailable(
                "Transaction not found on ${chain.name}."
            )
        return try {
            val text = transport.getText(
                "$blockcypherBase/txs/$txHash"
            )
            val obj = parseJsonObject(text)
                ?: return HistoryResult.Unavailable(
                    "Transaction not found on ${chain.name}."
                )
            val confirmations = obj.numberStringField("confirmations")
                ?.toLongOrNull() ?: 0L
            HistoryResult.Available(
                listOf(
                    TransactionRecord(
                        txHash,
                        chain.id,
                        if (confirmations > 0) {
                            TransactionStatus.Confirmed
                        } else {
                            TransactionStatus.Pending
                        },
                        "https://live.blockcypher.com/doge/tx/$txHash"
                    )
                )
            )
        } catch (e: Exception) {
            HistoryResult.Unavailable(
                "Transaction not found on ${chain.name}."
            )
        }
    }

    // --- Shared JSON-RPC ----------------------------------------------------

    companion object {
        /**
         * Keyless EVM history sources, probed live by the web
         * (apps/web/src/wallet/chains.ts): base URL + explorer base.
         * Linea's base already carries ?chainid=59144, so the txlist
         * params join with '&' there. Chains not listed here have no
         * keyless indexer and answer Unavailable.
         */
        val EVM_HISTORY_SOURCES: Map<String, Pair<String, String?>> = mapOf(
            "eth" to ("https://api.routescan.io/v2/network/mainnet/evm/1/etherscan/api" to "https://eth.blockscout.com"),
            "matic" to ("https://polygon.blockscout.com/api" to "https://polygon.blockscout.com"),
            "arb" to ("https://arbitrum.blockscout.com/api" to "https://arbitrum.blockscout.com"),
            "op" to ("https://explorer.optimism.io/api" to "https://explorer.optimism.io"),
            "base" to ("https://base.blockscout.com/api" to "https://base.blockscout.com"),
            "avax" to ("https://api.routescan.io/v2/network/mainnet/evm/43114/etherscan/api" to "https://snowscan.xyz"),
            "gnosis" to ("https://gnosisscan.io/api" to "https://gnosisscan.io"),
            "celo" to ("https://celo.blockscout.com/api" to "https://celo.blockscout.com"),
            "linea" to ("https://api.etherscan.io/v2/api?chainid=59144" to "https://lineascan.build"),
            // Still-open §75 (7), Lane 1 follow-up: avax and mantle are
            // two of the six null-explorer chains (bsc, avax, mantle,
            // opbnb, metis, fantom — the registry's explorerUrl is null
            // for all six by design, because it must be a Blockscout v2
            // API base and none of the six has one). Their history
            // already flows through Routescan here, but the explorer
            // base was null, so their transaction records carried no
            // explorer link. The display link is a different field from
            // the API base, so it can point at the real explorer:
            // snowscan.xyz (Avalanche) and mantlescan.xyz (Mantle),
            // both verified live 2026-11-30 — a real Routescan tx hash
            // for each chain resolves on the explorer's /tx/<hash> page
            // (200, hash in the body). The other four (bsc, opbnb,
            // metis, fantom) stay without a link: they have no keyless
            // history indexer at all (Routescan "chain not supported";
            // Etherscan V2 refuses BSC on the free tier, 502s opBNB,
            // and does not list Metis/Fantom — re-probed 2026-11-30),
            // so no transaction record exists to attach a link to.
            // Adding one needs an indexer (owner decision: Etherscan
            // API key or another indexer), not an explorer URL.
            "mantle" to ("https://api.routescan.io/v2/network/mainnet/evm/5000/etherscan/api" to "https://mantlescan.xyz"),
            "scroll" to ("https://scrollscan.com/api" to "https://scrollscan.com"),
            "aurora" to ("https://explorer.aurora.dev/api" to "https://explorer.aurora.dev")
        )

        /**
         * Blockscout v2 history sources for the nine explorer-only
         * chains (the web's V2_PRIMARY_HISTORY_CHAINS, probed live
         * 2026-12-01): v2 API base + explorer base. PulseChain's v2
         * API lives on its history API host (api.scan.pulsechain.com),
         * not on the explorer host — the web's historyApiBase.
         */
        val BLOCKSCOUT_V2_HISTORY_SOURCES: Map<String, Pair<String, String>> = mapOf(
            "manta" to ("https://pacific-explorer.manta.network/api/v2" to "https://pacific-explorer.manta.network"),
            "ronin" to ("https://explorer.roninchain.com/api/v2" to "https://explorer.roninchain.com"),
            "fuse" to ("https://explorer.fuse.io/api/v2" to "https://explorer.fuse.io"),
            "syscoin" to ("https://explorer.syscoin.org/api/v2" to "https://explorer.syscoin.org"),
            "songbird" to ("https://songbird-explorer.flare.network/api/v2" to "https://songbird-explorer.flare.network"),
            "pulsechain" to ("https://api.scan.pulsechain.com/api/v2" to "https://scan.pulsechain.com"),
            "etc" to ("https://etc.blockscout.com/api/v2" to "https://etc.blockscout.com"),
            "flare" to ("https://flare-explorer.flare.network/api/v2" to "https://flare-explorer.flare.network"),
            "zetachain" to ("https://zetascan.com/api/v2" to "https://zetascan.com")
        )

        /**
         * TronScan is not in the registry export, so its base stays a
         * named fallback constant (see tronHistory / tronLookup). The
         * Trongrid base, by contrast, comes from the chain's registry
         * endpoints (F16).
         */
        const val TRONSCAN_BASE_URL = "https://apilist.tronscanapi.com"
    }
}
