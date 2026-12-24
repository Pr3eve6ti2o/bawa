package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.tokens.TokenRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigInteger

/**
 * BUGFIX B4b (WB-16/CORE-293): RPC-log history fallback for
 * chains without a Blockscout instance.
 *
 * Bounded and labelled, never claimed full: ERC-20 Transfer
 * logs involving the account over the last [WINDOW_BLOCKS]
 * blocks, fetched in [CHUNK_BLOCKS] chunks (public RPCs cap
 * eth_getLogs ranges/results). Native transfers do not emit
 * logs and are NOT in this view; older history is not either.
 * [boundsLabel] states exactly that wherever the rows show.
 */
object RpcLogHistory {

    const val WINDOW_BLOCKS: Long = 50_000L
    const val CHUNK_BLOCKS: Long = 5_000L

    /** Transfer(address,address,uint256) topic0. */
    const val TRANSFER_TOPIC =
        "0xddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef"

    fun boundsLabel(windowBlocks: Long = WINDOW_BLOCKS): String =
        // FINAL noob drive: an unreadable window proved 0
        // blocks and the label said "last 0 blocks" — say
        // what happened instead, cleanly.
        if (windowBlocks <= 0L) {
            "Token-transfer history couldn't be read on this " +
                "network right now. Native transfers and older " +
                "history aren't shown here."
        } else {
            String.format(
                java.util.Locale.US,
                "Recent token transfers only — last %,d blocks " +
                    "from network logs. Native transfers and older " +
                    "history aren't shown here.",
                windowBlocks,
            )
        }

    private fun topicAddress(address: String): String =
        "0x" + "0".repeat(24) + address.removePrefix("0x").lowercase()

    private fun addressFromTopic(topic: String): String? {
        val hex = topic.removePrefix("0x")
        if (hex.length != 64) return null
        return "0x" + hex.takeLast(40)
    }

    /**
     * Parses eth_getLogs Transfer entries for [account] into
     * history items. Malformed entries are skipped, never
     * fabricated; token symbol/decimals come from the registry
     * when known, else stay null (the row withholds its amount
     * denomination exactly as Blockscout rows do).
     */
    fun parseLogs(
        chain: Chain,
        account: String,
        logs: JsonArray,
    ): List<HistoryItem> {
        val acct = account.lowercase()
        val items = mutableListOf<HistoryItem>()
        for (element in logs) {
            val log = element as? JsonObject ?: continue
            val topics = log["topics"] as? JsonArray ?: continue
            if (topics.size < 3) continue
            fun topic(i: Int): String? =
                (topics[i] as? JsonPrimitive)?.content?.lowercase()
            if (topic(0) != TRANSFER_TOPIC) continue
            val from = topic(1)?.let { addressFromTopic(it) } ?: continue
            val to = topic(2)?.let { addressFromTopic(it) } ?: continue
            if (from != acct && to != acct) continue
            val hash = (log["transactionHash"] as? JsonPrimitive)?.content
                ?: continue
            val contract = (log["address"] as? JsonPrimitive)?.content
                ?.lowercase() ?: continue
            val data = (log["data"] as? JsonPrimitive)?.content ?: continue
            val value = runCatching {
                BigInteger(data.removePrefix("0x").ifEmpty { "0" }, 16)
            }.getOrNull() ?: continue
            val blockNumber = (log["blockNumber"] as? JsonPrimitive)?.content
                ?.let { runCatching { Hex.parseLong(it) }.getOrNull() }
            val removed = (log["removed"] as? JsonPrimitive)?.content == "true"
            if (removed) continue
            val info = TokenRegistry.find(chain.chainId, contract)
            val direction = when {
                from == acct && to == acct -> Direction.SELF
                from == acct -> Direction.OUT
                else -> Direction.IN
            }
            items += HistoryItem(
                chainId = chain.chainId,
                hash = hash,
                // Logs carry no timestamp; unknown, never epoch.
                timestampMillis = null,
                direction = direction,
                counterparty = if (direction == Direction.IN) from else to,
                valueRaw = value.toString(),
                feeWei = null,
                status = "ok",
                method = "transfer",
                isTokenTransfer = true,
                tokenContract = contract,
                tokenSymbol = info?.symbol,
                tokenDecimals = info?.decimals,
                pending = false,
                blockNumber = blockNumber,
            )
        }
        // Newest block first; stable within a block.
        return items.sortedByDescending { it.blockNumber ?: Long.MIN_VALUE }
    }

    data class Result(
        val items: List<HistoryItem>,
        val fromBlock: Long,
        val toBlock: Long,
        val boundsLabel: String,
    )

    /**
     * Fetches the bounded window: two topic queries (outgoing,
     * incoming) per chunk. A chunk that fails (range/result
     * cap on a public RPC) shrinks the proven window — the
     * label then states the smaller window actually read.
     */
    suspend fun fetch(
        chain: Chain,
        account: String,
        rpc: RpcClient = RpcClient(chain),
    ): Result {
        val head = rpc.blockNumber()
        val windowStart = maxOf(0L, head - WINDOW_BLOCKS + 1)
        val all = mutableListOf<HistoryItem>()
        var provenFrom = head + 1
        // Whole window first (2 queries on permissive RPCs);
        // a range/result cap falls back to bounded chunks.
        try {
            val outgoing = rpc.getLogs(
                windowStart, head,
                listOf(TRANSFER_TOPIC, topicAddress(account)),
            )
            val incoming = rpc.getLogs(
                windowStart, head,
                listOf(TRANSFER_TOPIC, null, topicAddress(account)),
            )
            all += parseLogs(chain, account, outgoing)
            all += parseLogs(chain, account, incoming)
            provenFrom = windowStart
            return result(all, provenFrom, head)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            all.clear()
        }
        var chunkEnd = head
        while (chunkEnd >= windowStart) {
            val chunkStart = maxOf(windowStart, chunkEnd - CHUNK_BLOCKS + 1)
            try {
                val outgoing = rpc.getLogs(
                    chunkStart, chunkEnd,
                    listOf(TRANSFER_TOPIC, topicAddress(account)),
                )
                val incoming = rpc.getLogs(
                    chunkStart, chunkEnd,
                    listOf(TRANSFER_TOPIC, null, topicAddress(account)),
                )
                all += parseLogs(chain, account, outgoing)
                all += parseLogs(chain, account, incoming)
                provenFrom = chunkStart
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stop at the first unreadable chunk: rows
                // already read are real, the label shrinks.
                break
            }
            if (chunkStart == windowStart) break
            chunkEnd = chunkStart - 1
        }
        return result(all, provenFrom, head)
    }

    private fun result(
        all: List<HistoryItem>,
        provenFrom: Long,
        head: Long,
    ): Result {
        val deduped = all.distinctBy {
            listOf(it.hash.lowercase(), it.tokenContract, it.counterparty,
                it.valueRaw, it.direction.name).joinToString(":")
        }.sortedByDescending { it.blockNumber ?: Long.MIN_VALUE }
        val provenWindow = if (provenFrom <= head) head - provenFrom + 1 else 0L
        return Result(
            items = deduped,
            fromBlock = provenFrom,
            toBlock = head,
            boundsLabel = boundsLabel(provenWindow),
        )
    }
}
