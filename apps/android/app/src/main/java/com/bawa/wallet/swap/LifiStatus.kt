package com.bawa.wallet.swap

import java.math.BigInteger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * RECHECK F3 (CORE-050/146): LI.FI transfer-status tracking.
 *
 * The wallet's swaps are same-chain, so the on-chain receipt
 * already proves settlement; LI.FI's own `/status` is the
 * aggregator's view of the same transfer (tool, substatus,
 * receiving leg) and is what SPEC.md asked to poll. This file
 * is the pure half: response parsing, the tracked-record
 * codec persisted beside the pending-hash record, and the
 * polling policy. The HTTP call is [LifiClient.getStatus];
 * the poll loop lives in the ViewModel.
 *
 * Identity discipline (probed live from the build machine
 * 10 Dec 2026): `/status` answered a query for an unknown
 * hash with a DIFFERENT transaction's DONE record. A status
 * is therefore only ever surfaced when the response's
 * `transactionId` (or the sending leg's `txHash`) matches the
 * hash that was asked about — anything else parses as
 * [State.NOT_FOUND], never as someone else's completion.
 */
object LifiStatus {

    enum class State { PENDING, DONE, FAILED, NOT_FOUND, UNKNOWN }

    data class Status(
        val state: State,
        /** LI.FI substatus verbatim (e.g. COMPLETED, PARTIAL), when given. */
        val substatus: String?,
        /** LI.FI's own one-line explanation, when given. */
        val message: String?,
        /** The tool that executed the transfer, when given. */
        val tool: String?,
        /** Receiving-leg hash when it differs from the sending hash. */
        val receivingTxHash: String?,
    ) {
        val isTerminal: Boolean get() = state == State.DONE || state == State.FAILED

        /** The one line surfaces render. Provider name from
         *  the tool field (relay/gaszip/lifi tool keys). */
        fun label(): String {
            val provider = when (tool) {
                "relay" -> "Relay"
                "gaszip" -> "gas.zip"
                else -> "LI.FI"
            }
            return when (state) {
                State.DONE -> "Swap complete ($provider)" +
                    (substatus?.takeIf { it.isNotBlank() && it != "COMPLETED" }
                        ?.let { " · $it" } ?: "")
                State.FAILED -> "Swap failed ($provider)" +
                    (message?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                State.PENDING -> "Swap in progress ($provider)" +
                    (substatus?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                State.NOT_FOUND -> "$provider has no record of this swap yet"
                State.UNKNOWN -> "$provider status unavailable"
            }
        }
    }

    /**
     * Parses a `/status` response for [queriedHash]. A response
     * about a different transaction is [State.NOT_FOUND]; an
     * unrecognised status word is [State.UNKNOWN] (named, not
     * guessed into PENDING or DONE).
     */
    fun parse(root: JsonObject, queriedHash: String): Status {
        fun str(obj: JsonObject?, key: String): String? =
            obj?.get(key)?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
        val sending = runCatching { root["sending"]?.jsonObject }.getOrNull()
        val receiving = runCatching { root["receiving"]?.jsonObject }.getOrNull()
        val identityMatches = listOf(str(root, "transactionId"), str(sending, "txHash"))
            .any { it != null && it.equals(queriedHash, ignoreCase = true) }
        if (!identityMatches) {
            return Status(State.NOT_FOUND, null, null, null, null)
        }
        val state = when (str(root, "status")?.uppercase()) {
            "DONE" -> State.DONE
            "FAILED" -> State.FAILED
            "PENDING" -> State.PENDING
            "NOT_FOUND" -> State.NOT_FOUND
            else -> State.UNKNOWN
        }
        val receivingHash = str(receiving, "txHash")
            ?.takeUnless { it.equals(queriedHash, ignoreCase = true) }
        return Status(
            state = state,
            substatus = str(root, "substatus"),
            message = str(root, "substatusMessage"),
            tool = str(root, "tool"),
            receivingTxHash = receivingHash,
        )
    }

    /**
     * One tracked swap, persisted in prefs beside the
     * pending hashes. Wave3 v2 adds the destination leg
     * (toChain/token/minimum/recipient) so a cross-chain
     * swap polls getStatus(hash, from, to) and renders as
     * in-transit until LI.FI says DONE — process death
     * included. v1 records decode with destination =
     * origin (same-chain, as they were written).
     */
    data class Tracked(
        val chainId: Long,
        val hash: String,
        val tool: String,
        val notedAtMillis: Long,
        val toChainId: Long = chainId,
        val toToken: String = "",
        val toAmountMin: BigInteger = BigInteger.ZERO,
        val recipient: String = "",
        /** Executable-autoroutes: lifi / relay / gaszip. */
        val provider: String = SwapQuote.SOURCE_LIFI,
        /** Relay requestId; gas.zip destination short id. */
        val providerRef: String = "",
    ) {
        val isCrossChain: Boolean get() = toChainId != chainId
    }

    /**
     * v3: `v3|hash|tool|millis|fromChain|toChain|toToken|
     * toAmountMin|recipient|provider|providerRef` (v2/v1
     * decode as LI.FI). The tool is sanitised of the
     * separator at encode; a record that does not parse
     * exactly is dropped at decode, never guessed.
     */
    fun encode(tracked: Tracked): String = listOf(
        "v3",
        tracked.hash.lowercase(),
        tracked.tool.replace("|", ""),
        tracked.notedAtMillis.toString(),
        tracked.chainId.toString(),
        tracked.toChainId.toString(),
        tracked.toToken.lowercase(),
        tracked.toAmountMin.toString(),
        tracked.recipient.lowercase(),
        tracked.provider,
        tracked.providerRef.lowercase(),
    ).joinToString("|")

    fun decode(chainId: Long, entries: Set<String>): List<Tracked> =
        entries.mapNotNull { entry ->
            val parts = entry.split("|")
            when {
                // v1: `hash|tool|millis`, stored under its
                // origin chain key.
                parts.size == 3 -> {
                    val millis = parts[2].toLongOrNull()
                        ?: return@mapNotNull null
                    if (parts[0].isBlank()) return@mapNotNull null
                    Tracked(chainId, parts[0], parts[1], millis)
                }
                (parts.size == 9 && parts[0] == "v2") ||
                    (parts.size == 11 && parts[0] == "v3") -> {
                    val millis = parts[3].toLongOrNull()
                        ?: return@mapNotNull null
                    val fromChain = parts[4].toLongOrNull()
                        ?: return@mapNotNull null
                    // Stored under the origin key; a record
                    // naming a different origin is not ours.
                    if (fromChain != chainId) return@mapNotNull null
                    val toChain = parts[5].toLongOrNull()
                        ?: return@mapNotNull null
                    val min = parts[7].toBigIntegerOrNull()
                        ?: return@mapNotNull null
                    if (parts[1].isBlank() || min.signum() < 0) {
                        return@mapNotNull null
                    }
                    Tracked(
                        chainId = fromChain,
                        hash = parts[1],
                        tool = parts[2],
                        notedAtMillis = millis,
                        toChainId = toChain,
                        toToken = parts[6],
                        toAmountMin = min,
                        recipient = parts[8],
                        provider = if (parts.size == 11) {
                            parts[9].ifBlank { SwapQuote.SOURCE_LIFI }
                        } else {
                            SwapQuote.SOURCE_LIFI
                        },
                        providerRef = if (parts.size == 11) parts[10] else "",
                    )
                }
                else -> null
            }
        }.sortedBy { it.notedAtMillis }

    /** At most this many tracked swaps are kept per chain. */
    const val MAX_TRACKED_PER_CHAIN = 20

    /** Records older than this stop being polled and are pruned. */
    const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    /**
     * The kept set after adding [new]: age-pruned, de-duplicated
     * by hash (the newest note wins), capped to the most recent
     * [MAX_TRACKED_PER_CHAIN].
     */
    fun prune(existing: List<Tracked>, new: Tracked, nowMillis: Long): List<Tracked> {
        val byHash = (existing + new)
            // B7-04: future-noted records are pruned, not kept
            // (and polled) until the clock catches up.
            .filter {
                it.notedAtMillis <= nowMillis &&
                    nowMillis - it.notedAtMillis <= MAX_AGE_MS
            }
            .associateBy { it.hash.lowercase() }
        return byHash.values.sortedBy { it.notedAtMillis }
            .takeLast(MAX_TRACKED_PER_CHAIN)
    }

    /** Poll cadence and bound for one tracked swap. */
    object Polling {
        const val POLL_MS = 15_000L
        const val MAX_POLLS = 40

        /**
         * Wave3: cross-chain bound re-derived for bridge
         * durations — live executionDuration estimates ran
         * 4s..1080s (polymerStandard) on 19 Dec 2026, and
         * slow bridges/refunds run longer. 240 polls x 15s
         * = 1h of active polling per session; the persisted
         * record re-polls on Activity/history loads after
         * that (MAX_AGE_MS prune unchanged), so a bridge
         * slower than the bound is still tracked, just not
         * hot-polled. NOT_FOUND/UNKNOWN never terminate.
         */
        const val MAX_POLLS_CROSS = 240

        fun maxPolls(crossChain: Boolean): Int =
            if (crossChain) MAX_POLLS_CROSS else MAX_POLLS

        /** Keep polling only a non-terminal, in-bound, in-age record. */
        fun shouldPoll(
            status: Status?,
            pollsSoFar: Int,
            notedAtMillis: Long,
            nowMillis: Long,
            crossChain: Boolean = false,
        ): Boolean =
            pollsSoFar < maxPolls(crossChain) &&
                notedAtMillis <= nowMillis &&
                nowMillis - notedAtMillis <= MAX_AGE_MS &&
                status?.isTerminal != true
    }
}
