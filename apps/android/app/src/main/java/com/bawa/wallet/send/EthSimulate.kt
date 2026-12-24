package com.bawa.wallet.send

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigInteger

/**
 * BUGFIX B4b (CORE-034/124): eth_simulateV1 where the endpoint
 * supports it, eth_call fallback where it does not — same
 * simulation gate either way, never weaker.
 *
 * The request is one block-state call carrying the exact
 * intent (from/to/value/input), validation on. The verdict:
 * - [Outcome.Ok]: the call succeeded in simulation.
 * - [Outcome.Reverted]: the call reverted — the gate blocks,
 *   exactly as an eth_call revert blocks today.
 * - [Outcome.Unsupported]: the endpoint does not implement
 *   eth_simulateV1 (method-not-found class) or the response
 *   shape is unreadable — the caller falls back to eth_call,
 *   the shipped gate. Unsupported is never a pass.
 */
object EthSimulate {

    sealed interface Outcome {
        data object Ok : Outcome
        data class Reverted(val reason: String?) : Outcome
        data object Unsupported : Outcome
    }

    /** JSON-RPC params for one simulated call at "latest". */
    fun params(
        from: String,
        to: String,
        value: BigInteger,
        dataHex: String,
    ): JsonArray = buildJsonArray {
        add(
            buildJsonObject {
                put(
                    "blockStateCalls",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put(
                                    "calls",
                                    buildJsonArray {
                                        add(
                                            buildJsonObject {
                                                put("from", from)
                                                put("to", to)
                                                put(
                                                    "value",
                                                    com.bawa.wallet.chains.Hex
                                                        .toQuantity(value),
                                                )
                                                put("input", dataHex)
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
                put("traceTransfers", true)
                put("validation", true)
            },
        )
        add(JsonPrimitive("latest"))
    }

    /**
     * Parses an eth_simulateV1 result: an array of block
     * results, each with calls[] carrying status ("0x1"/"0x0")
     * and an optional error object. Anything unreadable is
     * [Outcome.Unsupported] (fall back), never a pass.
     */
    fun parse(result: JsonElement): Outcome {
        val blocks = result as? JsonArray ?: return Outcome.Unsupported
        val firstBlock = blocks.firstOrNull() as? JsonObject
            ?: return Outcome.Unsupported
        val calls = firstBlock["calls"] as? JsonArray
            ?: return Outcome.Unsupported
        val firstCall = calls.firstOrNull() as? JsonObject
            ?: return Outcome.Unsupported
        val status = (firstCall["status"] as? JsonPrimitive)?.content
            ?: return Outcome.Unsupported
        return when (status.lowercase()) {
            "0x1", "1", "true" -> Outcome.Ok
            "0x0", "0", "false" -> {
                val error = firstCall["error"] as? JsonObject
                val message = (error?.get("message") as? JsonPrimitive)?.content
                Outcome.Reverted(message)
            }
            else -> Outcome.Unsupported
        }
    }

    /**
     * Is this RPC failure the method-not-supported class (so
     * eth_call fallback is right), as opposed to a revert or a
     * transport failure the gate must surface?
     */
    fun isUnsupportedError(message: String?): Boolean {
        val m = message?.lowercase() ?: return false
        return "-32601" in m ||
            "method not found" in m ||
            "method not supported" in m ||
            "not supported" in m ||
            "unknown method" in m ||
            "does not exist" in m ||
            "eth_simulatev1" in m && "not" in m
    }
}
