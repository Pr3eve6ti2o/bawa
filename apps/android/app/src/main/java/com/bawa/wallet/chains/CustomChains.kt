package com.bawa.wallet.chains

import android.content.SharedPreferences
import com.bawa.wallet.safeGetString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * B25 — user-added custom networks, persisted as JSON in the
 * wallet-settings prefs and installed into [Chain.customs] at app
 * start. A custom network gets balances, receive and sends; it is
 * excluded from swaps by design (swap reads
 * [Chain.BUILT_INS]).
 */
@Serializable
data class CustomChainData(
    val chainId: Long,
    val name: String,
    val nativeSymbol: String,
    val rpcUrl: String,
    val explorerBase: String = "",
    // DEEP-FIX (DL-097): the native decimals now persist.
    // Defaulted, so entries stored before this field existed
    // still decode — as the 18 they were always reconstructed
    // with.
    val nativeDecimals: Int = 18,
)

object CustomChains {
    private const val KEY = "custom_chains"
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * DEEP-F04/F05: the outcome of reading persisted customs.
     *
     * [error] is non-null whenever the stored data could not be
     * honoured in full: the JSON failed to decode (corrupt write
     * or a schema change across an upgrade), or individual
     * entries were rejected by the same validation the
     * add-network form applies, or duplicated. That is an
     * explicit empty/partial-with-error state — never the old
     * silent `emptyList()` that was indistinguishable from "the
     * user has no custom networks". Loading NEVER writes back:
     * on a parse failure the stored value is left exactly as
     * found, so the data is not destroyed by reading it.
     */
    data class LoadResult(
        val chains: List<Chain>,
        val error: String? = null,
    )

    fun load(prefs: SharedPreferences): LoadResult {
        val raw = prefs.safeGetString(KEY, null) ?: return LoadResult(emptyList())
        val data = try {
            json.decodeFromString<List<CustomChainData>>(raw)
        } catch (e: SerializationException) {
            // B10 detekt triage: every data-driven decode
            // failure (malformed JSON, schema drift, bad
            // number) is a SerializationException; the plain
            // corruption error below is preserved verbatim.
            // DEEP-F04: corruption surfaces as an explicit error
            // state; the stored string is left intact in prefs.
            // RETEST10H error cleanliness: no raw exception
            // text in a user-visible line.
            return LoadResult(
                emptyList(),
                "Saved custom networks could not be read; " +
                    "they were not loaded and the saved data was left unchanged.",
            )
        }
        // DEEP-F05: the persistence boundary validates and
        // dedupes exactly like the form boundary. Each stored
        // entry goes through CustomChainRules.validate with the
        // already-accepted ids (built-ins seeded in) as the
        // existing set, so a duplicate chain ID — against a
        // built-in or an earlier custom — is rejected, and the
        // first occurrence wins. Entries the form would refuse
        // (non-positive id, cleartext non-loopback RPC, blank
        // name/symbol, bad explorer) are not installed.
        // Loopback http stays acceptable here: it could only
        // have been saved through the form's debuggable-build
        // exception, and dropping it at restart would punish a
        // legitimate local-dev network; the host-exact loopback
        // check inside validate still applies.
        val accepted = mutableListOf<CustomChainData>()
        val seenIds = Chain.BUILT_INS.map { it.chainId }.toMutableSet()
        var rejected = 0
        for (entry in data) {
            val result = CustomChainRules.validate(
                name = entry.name,
                chainIdText = entry.chainId.toString(),
                rpcUrl = entry.rpcUrl,
                explorerUrl = entry.explorerBase,
                symbol = entry.nativeSymbol,
                existingIds = seenIds,
                allowCleartextLocal = true,
                // RETEST10H: the stored decimals were dropped
                // here (validate rebuilt the entry at the 18
                // default), so a 6-decimal custom native
                // reloaded mis-scaled by 10^12 after restart.
                nativeDecimals = entry.nativeDecimals,
            )
            when (result) {
                is CustomChainRules.Result.Ok -> {
                    accepted += result.data
                    seenIds += result.data.chainId
                }
                is CustomChainRules.Result.Error -> rejected++
            }
        }
        val error = if (rejected > 0) {
            "$rejected saved custom network(s) failed validation and were not loaded."
        } else {
            null
        }
        return LoadResult(accepted.map { it.toChain() }, error)
    }

    fun save(prefs: SharedPreferences, chains: List<Chain>) {
        // DEEP-FIX (DL-097): a chain with no RPC URL is skipped,
        // never a first() crash — save() must not throw on a
        // degenerate in-memory list.
        val data = chains.mapNotNull {
            val rpc = it.rpcUrls.firstOrNull() ?: return@mapNotNull null
            CustomChainData(it.chainId, it.name, it.nativeSymbol, rpc, it.explorerBase, it.nativeDecimals)
        }
        prefs.edit().putString(KEY, json.encodeToString(data)).apply()
    }

    /** Installs the loadable customs and returns the load
     *  outcome so the caller can surface [LoadResult.error]. */
    fun install(prefs: SharedPreferences): LoadResult {
        val result = load(prefs)
        Chain.installCustoms(result.chains)
        return result
    }
}

fun CustomChainData.toChain(): Chain = Chain(
    chainId = chainId,
    name = name,
    nativeSymbol = nativeSymbol,
    nativeDecimals = nativeDecimals,
    rpcUrls = listOf(rpcUrl),
    blockscoutBase = "",
    explorerBase = explorerBase,
)

/** Pure validation for the add-network form (unit-tested). */
object CustomChainRules {
    sealed interface Result {
        data class Ok(val data: CustomChainData) : Result
        data class Error(val message: String) : Result
    }

    /**
     * AUD-037: the cleartext exception covers a loopback /
     * emulator host EXACTLY. The old prefix test also waved
     * through http://127.0.0.1.evil.com and
     * http://127.0.0.1@evil.com (userinfo) — a remote host
     * riding the loopback exception. Parse the URL and
     * compare the host itself.
     */
    fun isLoopbackHttp(url: String): Boolean {
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        if (uri.scheme != "http" || uri.userInfo != null) return false
        return uri.host == "127.0.0.1" || uri.host == "localhost" || uri.host == "10.0.2.2"
    }

    /**
     * DEEP-FIX (DL-098): a prefix is not a URL. "https://" with
     * no host, or a string containing spaces, passed the old
     * startsWith check — for the explorer nothing downstream
     * ever verified it, so a malformed explorer persisted and
     * produced broken links. Both URLs now need a parseable
     * https URI with a real host.
     */
    fun isHttpsWithHost(url: String): Boolean {
        if (url.any { it.isWhitespace() }) return false
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        // RETEST10H: userinfo (https://user:pass@host) is a
        // credential riding in a URL this wallet displays,
        // persists and logs around — refuse it at the form
        // and at the persistence boundary alike. API keys
        // belong in the path/query the provider issued, and
        // a fragment is never sent to a server at all.
        if (uri.userInfo != null || uri.fragment != null) return false
        return uri.scheme == "https" && !uri.host.isNullOrBlank()
    }

    /** Control / bidi-override characters spoof list rows. */
    private fun hasUnsafeChars(text: String): Boolean = text.any { c ->
        c.isISOControl() || c.code in 0x202A..0x202E ||
            c.code in 0x2066..0x2069 || c.code == 0x200B || c.code == 0xFEFF
    }

    /**
     * DEEPTEST: chain IDs arrive as decimal ("8453") and as
     * hex ("0x2105", the EIP-3085 wallet_addEthereumChain
     * form every chain directory shows). Both parse; signs,
     * empty hex, non-hex digits and Long overflow refuse.
     */
    fun parseChainId(text: String): Long? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
            val hex = trimmed.substring(2)
            if (hex.isEmpty() || hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) {
                null
            } else {
                hex.toLongOrNull(16)
            }
        } else {
            if (trimmed.any { it !in '0'..'9' }) null else trimmed.toLongOrNull()
        }
    }

    fun validate(
        name: String,
        chainIdText: String,
        rpcUrl: String,
        explorerUrl: String,
        symbol: String,
        existingIds: Set<Long>,
        allowCleartextLocal: Boolean,
        nativeDecimals: Int = 18,
    ): Result {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty() || trimmedName.length > 40 ||
            hasUnsafeChars(trimmedName)
        ) {
            return Result.Error("Give the network a name (up to 40 characters).")
        }
        // RETEST10H: same 0..36 bound token metadata is held
        // to — a stored 999-decimal native mis-scales every
        // amount and makes TEN.pow allocate unboundedly.
        if (nativeDecimals !in 0..36) {
            return Result.Error("That network's decimals look wrong.")
        }
        val chainId = parseChainId(chainIdText)
            ?: return Result.Error("Chain ID must be a number (decimal, or hex like 0x2105).")
        if (chainId <= 0) return Result.Error("Chain ID must be positive.")
        if (chainId in existingIds) {
            return Result.Error("That chain ID is already in the wallet — built-in or custom.")
        }
        val rpc = rpcUrl.trim()
        val https = isHttpsWithHost(rpc)
        val localHttp = allowCleartextLocal && isLoopbackHttp(rpc)
        if (!https && !localHttp) {
            return Result.Error("The RPC URL must start with https:// — an http endpoint can be watched or altered in transit.")
        }
        val trimmedSymbol = symbol.trim().uppercase()
        if (trimmedSymbol.isEmpty() || trimmedSymbol.length > 12 ||
            hasUnsafeChars(trimmedSymbol) ||
            trimmedSymbol.any { it.isWhitespace() }
        ) {
            return Result.Error("Enter the network's currency symbol (e.g. ETH).")
        }
        val explorer = explorerUrl.trim().trimEnd('/')
        if (explorer.isNotEmpty() && !isHttpsWithHost(explorer)) {
            return Result.Error("The explorer URL must start with https:// (or be left empty).")
        }
        return Result.Ok(
            CustomChainData(
                chainId, trimmedName, trimmedSymbol, rpc, explorer,
                nativeDecimals,
            ),
        )
    }
}
