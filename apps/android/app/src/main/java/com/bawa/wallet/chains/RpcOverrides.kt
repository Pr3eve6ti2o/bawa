package com.bawa.wallet.chains

import android.content.SharedPreferences
import com.bawa.wallet.safeGetString

/**
 * IMPORTEDB8 (A5): per-chain RPC overrides for the BUILT-IN
 * networks. Custom networks (B25) already carry their own
 * endpoints; this is the built-in twin — the user points a
 * built-in chain at their own node, and [RpcClient] tries
 * that endpoint first with the bundled endpoints remaining
 * as failover (the Settings row states this plainly, so
 * the fallback is an informed choice, never a silent one).
 *
 * The store is prefs (endpoints are not secret — the same
 * reasoning as custom chains), keyed `rpc_override_<id>`.
 * An override is only ever stored after the endpoint
 * answered `eth_chainId` with the chain's own id (the B25
 * rule, enforced in the ViewModel's save path); loading
 * re-validates the URL shape and drops anything malformed
 * rather than honouring a corrupt write. The in-memory
 * map is installed at app start and on every save/clear,
 * so every RpcClient — including ones constructed before
 * the save — sees the current override on its next call.
 */
object RpcOverrides {

    private const val KEY_PREFIX = "rpc_override_"

    @Volatile
    private var installed: Map<Long, String> = emptyMap()

    /** The override endpoint for [chainId], or null. */
    fun forChain(chainId: Long): String? = installed[chainId]

    /** The whole installed map (Settings renders from it). */
    fun all(): Map<Long, String> = installed

    /** Installs [overrides] as the live map (app start, save, clear). */
    fun install(overrides: Map<Long, String>) {
        installed = overrides
    }

    /**
     * Reads the persisted overrides for the built-in chains.
     * A stored value that no longer validates (corrupt write,
     * a rule change across an upgrade) is dropped from the
     * result and left in prefs untouched — loading never
     * writes back (the CustomChains discipline).
     */
    fun load(prefs: SharedPreferences, allowCleartextLocal: Boolean): Map<Long, String> {
        val result = mutableMapOf<Long, String>()
        for (chain in Chain.BUILT_INS) {
            val url = prefs.safeGetString(KEY_PREFIX + chain.chainId, null) ?: continue
            if (validate(url, allowCleartextLocal) == null) {
                result[chain.chainId] = url
            }
        }
        return result
    }

    fun save(prefs: SharedPreferences, chainId: Long, url: String) {
        prefs.edit().putString(KEY_PREFIX + chainId, url).apply()
    }

    fun clear(prefs: SharedPreferences, chainId: Long) {
        prefs.edit().remove(KEY_PREFIX + chainId).apply()
    }

    /**
     * The URL shape rule, shared with the custom-network
     * form: https with a real host, or loopback http where
     * cleartext-local is allowed (debuggable builds — a
     * user's own node on their own machine). Returns the
     * refusal reason, or null when the URL is acceptable.
     * Chain-id verification is the save path's job, not
     * this function's.
     */
    /**
     * RECHECK F3 (RSRCH-021): local export/import of the
     * override set — the strengthen-locally half of the
     * remotely-updatable-RPC-config item (a remote config
     * would need a server we control, which the keyless /
     * no-backend design forbids; see recheck/FIX-F3.md).
     * Export is a small JSON document the user moves
     * themselves; import parses strictly and every endpoint
     * is still chain-id-verified by the ViewModel before it
     * is stored — an imported file grants no trust.
     */
    const val EXPORT_MAGIC = "bawa-wallet-rpc-overrides"

    fun exportJson(overrides: Map<Long, String>): String {
        val entries = overrides.entries.sortedBy { it.key }.joinToString(",") { (id, url) ->
            "\"$id\":\"${escapeJson(url)}\""
        }
        return "{\"magic\":\"$EXPORT_MAGIC\",\"version\":1,\"overrides\":{$entries}}"
    }

    sealed interface ImportParse {
        data class Ok(val overrides: Map<Long, String>) : ImportParse
        data class Fail(val reason: String) : ImportParse
    }

    /**
     * Parses an export document. Unknown chain ids, repeated
     * chains, malformed URLs and any shape deviation refuse
     * the whole import — partial application of a file the
     * user did not write by hand is how a wrong endpoint
     * slips in.
     */
    fun parseImport(text: String, allowCleartextLocal: Boolean): ImportParse {
        val root = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(text.trim())
                as? kotlinx.serialization.json.JsonObject
        }.getOrNull() ?: return ImportParse.Fail("That is not an RPC overrides file.")
        fun str(key: String): String? =
            (root[key] as? kotlinx.serialization.json.JsonPrimitive)?.content
        if (str("magic") != EXPORT_MAGIC) {
            return ImportParse.Fail("That is not an RPC overrides file.")
        }
        if (str("version") != "1") {
            return ImportParse.Fail("Unsupported RPC overrides version.")
        }
        val overridesObj = root["overrides"] as? kotlinx.serialization.json.JsonObject
            ?: return ImportParse.Fail("RPC overrides file is malformed.")
        if (overridesObj.size > Chain.BUILT_INS.size) {
            return ImportParse.Fail("RPC overrides file is malformed.")
        }
        val out = mutableMapOf<Long, String>()
        for ((key, value) in overridesObj) {
            val chainId = key.toLongOrNull()
                ?: return ImportParse.Fail("RPC overrides file is malformed.")
            val chain = Chain.BUILT_INS.firstOrNull { it.chainId == chainId }
                ?: return ImportParse.Fail("Unknown chain ID $chainId in overrides file.")
            val url = (value as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()
                ?: return ImportParse.Fail("RPC overrides file is malformed.")
            validate(url, allowCleartextLocal)?.let {
                return ImportParse.Fail("${chain.name}: $it")
            }
            if (out.put(chainId, url) != null) {
                return ImportParse.Fail("Repeated chain ID $chainId in overrides file.")
            }
        }
        return ImportParse.Ok(out)
    }

    private fun escapeJson(value: String): String = buildString {
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    fun validate(url: String, allowCleartextLocal: Boolean): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return "Enter the RPC URL."
        val https = CustomChainRules.isHttpsWithHost(trimmed)
        val localHttp = allowCleartextLocal && CustomChainRules.isLoopbackHttp(trimmed)
        if (!https && !localHttp) {
            return "The RPC URL must start with https:// — an http endpoint can be watched or altered in transit."
        }
        return null
    }
}
