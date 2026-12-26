package com.bawa.wallet.dapp

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.qr.AddressValidation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigInteger

/**
 * CONNECT3H (EIP-1193): the pure protocol/policy core of the
 * in-app browser wallet. Everything here is deterministic and
 * unit-tested: origin normalisation, method classification,
 * parameter validation, error vocabulary and the persisted
 * per-origin permission codec. No Android, no keys, no network.
 *
 * Safety shape (never weakened):
 *  - https public origins only (the browser's existing
 *    InAppBrowserPolicy + phishing check gate the load; this
 *    core re-derives the origin from the main-frame URL the
 *    native side observed, never from page-supplied text).
 *  - Signing/transaction methods are approval-required and
 *    are never executed from this layer.
 *  - Read passthrough is an explicit allowlist; anything
 *    else is refused with a clean EIP-1193 error.
 */

/** A clean EIP-1193 provider error. [message] is safe to show
 *  to the page: no raw exception, host, or stack text. */
class DappError(val code: Int, message: String) : Exception(message) {
    companion object {
        fun userRejected(what: String = "request") =
            DappError(4001, "User rejected the $what.")
        fun unauthorized(message: String = "The requested account has not been authorised by the user.") =
            DappError(4100, message)
        fun unsupported(method: String) =
            DappError(4200, "Method $method is not supported by Bawa wallet.")
        fun disconnected() =
            DappError(4900, "The provider is disconnected from all chains.")
        fun chainDisconnected() =
            DappError(4901, "The provider is not connected to the requested chain.")
        fun unrecognizedChain(chainId: Long) =
            DappError(
                4902,
                "Unrecognized chain ID $chainId. Bawa wallet only " +
                    "connects to its built-in networks.",
            )
        fun invalidParams(message: String) = DappError(-32602, message)
        fun internal(message: String = "The request could not be completed.") =
            DappError(-32603, message)
        fun pending() =
            DappError(-32002, "A request is already pending. Approve or reject it first.")
        fun timedOut() =
            DappError(4001, "The request timed out waiting for approval.")
    }
}

/** A normalised web origin: scheme + host (+ non-default port). */
data class DappOrigin(val host: String, val port: Int = 443) {
    val key: String get() = if (port == 443) "https://$host" else "https://$host:$port"
    override fun toString(): String = key

    companion object {
        /**
         * Derives the origin from a main-frame URL observed by
         * the native WebView callbacks. Returns null for
         * anything that is not a plain https URL with a real
         * host and no userinfo (userinfo is the classic
         * trusted-name-first phishing shape).
         */
        fun fromUrl(url: String?): DappOrigin? {
            val target = url?.trim().orEmpty()
            if (target.isEmpty()) return null
            val uri = runCatching { java.net.URI(target) }.getOrNull() ?: return null
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            if (uri.userInfo != null) return null
            val host = uri.host?.lowercase()?.trimEnd('.')?.ifBlank { null } ?: return null
            val port = if (uri.port == -1) 443 else uri.port
            if (port !in 1..65535) return null
            return DappOrigin(host, port)
        }
    }
}

/** How a provider method is handled. */
enum class DappMethodKind {
    /** Answered locally, no approval, no network. */
    LOCAL,

    /** Read-only JSON-RPC forwarded to the chain's RPC. */
    READ_PASSTHROUGH,

    /** Needs the user's explicit approval sheet. */
    APPROVAL,

    /** Refused cleanly (unsupported or dangerous). */
    REFUSED,
}

object DappMethodPolicy {
    /** Read-only methods forwarded verbatim (params validated
     *  as a bounded JSON array) to the selected chain's RPC.
     *  Deliberately no eth_sendRawTransaction: a page must
     *  never broadcast through the wallet's endpoint choice
     *  without the signing review. */
    val READ_PASSTHROUGH: Set<String> = setOf(
        "eth_call",
        "eth_estimateGas",
        "eth_gasPrice",
        "eth_maxPriorityFeePerGas",
        "eth_feeHistory",
        "eth_blockNumber",
        "eth_getBalance",
        "eth_getTransactionCount",
        "eth_getCode",
        "eth_getStorageAt",
        "eth_getTransactionReceipt",
        "eth_getTransactionByHash",
        "eth_getBlockByNumber",
        "eth_getBlockByHash",
        "eth_getLogs",
        "eth_syncing",
        "net_listening",
        "net_peerCount",
    )

    val LOCAL: Set<String> = setOf(
        "eth_chainId",
        "net_version",
        "eth_accounts",
        "eth_coinbase",
        "web3_clientVersion",
        "wallet_getPermissions",
    )

    val APPROVAL: Set<String> = setOf(
        "eth_requestAccounts",
        "wallet_requestPermissions",
        "wallet_switchEthereumChain",
        "wallet_addEthereumChain",
        "wallet_revokePermissions",
        "personal_sign",
        "eth_signTypedData_v4",
        "eth_sendTransaction",
    )

    fun kindOf(method: String): DappMethodKind = when (method) {
        in LOCAL -> DappMethodKind.LOCAL
        in READ_PASSTHROUGH -> DappMethodKind.READ_PASSTHROUGH
        in APPROVAL -> DappMethodKind.APPROVAL
        // eth_sign signs a raw hash with no readable content —
        // refused by name, like every other unknown method.
        else -> DappMethodKind.REFUSED
    }

    /** Params are capped so a page cannot make the wallet
     *  parse or forward unbounded JSON. */
    const val MAX_PARAMS_BYTES = 256 * 1024
    const val MAX_MESSAGE_BYTES = 64 * 1024
    const val MAX_CALLDATA_BYTES = 256 * 1024
}

/** One persisted per-origin permission. Permissions expire:
 *  a site the user connected long ago must ask again instead
 *  of silently regaining account access on a later visit
 *  (AQ01). A missing/zero grant time counts as expired. */
data class DappPermission(
    val origin: String,
    val address: String,
    val chainId: Long,
    val grantedAtMs: Long,
) {
    fun isExpired(nowMs: Long): Boolean =
        grantedAtMs <= 0L || nowMs - grantedAtMs > MAX_AGE_MS

    companion object {
        const val MAX_AGE_MS: Long = 30L * 24 * 60 * 60 * 1000
    }
}

/**
 * The permission store codec: origin -> permission, persisted
 * as one JSON object in the settings prefs (addresses and
 * origins are public facts; no key material ever rides here).
 * Decoding is total: corrupt entries are dropped, never a crash.
 */
object DappPermissionCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(permissions: Collection<DappPermission>): String =
        buildJsonObject {
            for (p in permissions) {
                put(p.origin, buildJsonObject {
                    put("address", p.address)
                    put("chainId", p.chainId)
                    put("grantedAtMs", p.grantedAtMs)
                })
            }
        }.toString()

    fun decode(raw: String?): Map<String, DappPermission> {
        if (raw.isNullOrBlank()) return emptyMap()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }
            .getOrNull() ?: return emptyMap()
        val out = mutableMapOf<String, DappPermission>()
        for ((origin, element) in root) {
            val obj = element as? JsonObject ?: continue
            val address = (obj["address"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (!AddressValidation.isValidEvmAddress(address)) continue
            val chainId = (obj["chainId"] as? JsonPrimitive)?.contentOrNull
                ?.toLongOrNull() ?: continue
            if (Chain.BUILT_INS.none { it.chainId == chainId }) continue
            val granted = (obj["grantedAtMs"] as? JsonPrimitive)?.contentOrNull
                ?.toLongOrNull() ?: 0L
            // The origin key must itself be a clean https origin.
            if (DappOrigin.fromUrl(origin)?.key != origin) continue
            out[origin] = DappPermission(origin, address, chainId, granted)
        }
        return out
    }
}

/** Validated eth_sendTransaction fields (wallet assigns nonce
 *  and fees; the page's gas limit is honoured as a floor). */
data class DappTxRequest(
    val from: String,
    val to: String,
    val value: BigInteger,
    val data: ByteArray,
    val gasLimit: BigInteger?,
    val chainId: Long?,
) {
    override fun equals(other: Any?): Boolean =
        other is DappTxRequest && from == other.from && to == other.to &&
            value == other.value && data.contentEquals(other.data) &&
            gasLimit == other.gasLimit && chainId == other.chainId

    override fun hashCode(): Int {
        var r = from.hashCode()
        r = 31 * r + to.hashCode()
        r = 31 * r + value.hashCode()
        r = 31 * r + data.contentHashCode()
        r = 31 * r + (gasLimit?.hashCode() ?: 0)
        r = 31 * r + (chainId?.hashCode() ?: 0)
        return r
    }
}

/** Pure parameter parsing/validation for approval methods. */
object DappParams {
    private fun paramsArray(params: JsonElement?): JsonArray =
        params as? JsonArray
            ?: throw DappError.invalidParams("Params must be an array.")

    private fun stringAt(params: JsonArray, index: Int): String =
        (params.getOrNull(index) as? JsonPrimitive)?.contentOrNull
            ?: throw DappError.invalidParams("Missing or invalid parameter ${index + 1}.")

    /** Parses a 0x quantity; rejects negatives, junk and
     *  absurd magnitudes (> 2^256). */
    fun quantity(raw: String?, field: String): BigInteger {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) throw DappError.invalidParams("Missing $field.")
        val value = runCatching { Hex.parseQuantity(text) }.getOrNull()
            ?: throw DappError.invalidParams("Invalid $field.")
        if (value.signum() < 0 || value.bitLength() > 256) {
            throw DappError.invalidParams("Invalid $field.")
        }
        // Hex.parseQuantity is lenient about some spellings;
        // require a plain 0x-prefixed hex quantity.
        if (!Regex("^0[xX][0-9a-fA-F]+$").matches(text)) {
            throw DappError.invalidParams("Invalid $field.")
        }
        return value
    }

    fun chainIdParam(params: JsonElement?): Long {
        val array = paramsArray(params)
        val obj = array.getOrNull(0) as? JsonObject
            ?: throw DappError.invalidParams("Expected an object with chainId.")
        val raw = (obj["chainId"] as? JsonPrimitive)?.contentOrNull
            ?: throw DappError.invalidParams("Missing chainId.")
        val value = quantity(raw, "chainId")
        if (value.bitLength() > 62) throw DappError.invalidParams("Invalid chainId.")
        return value.toLong()
    }

    /**
     * personal_sign params are [message, address]; some
     * libraries send [address, message] (the eth_sign order).
     * The address-shaped element decides — a message that is
     * itself a bare address is ambiguous and refused rather
     * than guessed.
     */
    fun personalSign(params: JsonElement?): Pair<ByteArray, String> {
        val array = paramsArray(params)
        if (array.size < 2) throw DappError.invalidParams("personal_sign needs a message and an address.")
        val first = stringAt(array, 0)
        val second = stringAt(array, 1)
        val firstIsAddress = AddressValidation.isValidEvmAddress(first)
        val secondIsAddress = AddressValidation.isValidEvmAddress(second)
        val (messageRaw, address) = when {
            secondIsAddress && !firstIsAddress -> first to second
            firstIsAddress && !secondIsAddress -> second to first
            else -> throw DappError.invalidParams(
                "personal_sign needs exactly one account address.",
            )
        }
        val bytes = decodeMessage(messageRaw)
        if (bytes.size > DappMethodPolicy.MAX_MESSAGE_BYTES) {
            throw DappError.invalidParams("Message is too large to sign.")
        }
        return bytes to address
    }

    /** A personal_sign message is 0x-hex bytes or plain text. */
    fun decodeMessage(raw: String): ByteArray {
        val text = raw.trim()
        return if (text.startsWith("0x") || text.startsWith("0X")) {
            if (text.length % 2 != 0 || !Regex("^0[xX][0-9a-fA-F]*$").matches(text)) {
                throw DappError.invalidParams("Message hex is malformed.")
            }
            runCatching { Hex.hexToBytes(text) }.getOrElse {
                throw DappError.invalidParams("Message hex is malformed.")
            }
        } else {
            raw.toByteArray(Charsets.UTF_8)
        }
    }

    /**
     * eth_signTypedData_v4 params are [address, typedData]
     * where typedData is a JSON string or (some libraries) an
     * object. Returns address + parsed object.
     */
    fun typedData(params: JsonElement?): Pair<String, JsonObject> {
        val array = paramsArray(params)
        if (array.size < 2) {
            throw DappError.invalidParams("eth_signTypedData_v4 needs an address and typed data.")
        }
        val address = stringAt(array, 0)
        if (!AddressValidation.isValidEvmAddress(address)) {
            throw DappError.invalidParams("Invalid account address.")
        }
        val element = array[1]
        val obj = when (element) {
            is JsonObject -> element
            is JsonPrimitive -> {
                val text = element.contentOrNull
                    ?: throw DappError.invalidParams("Typed data must be JSON.")
                if (text.length > DappMethodPolicy.MAX_PARAMS_BYTES) {
                    throw DappError.invalidParams("Typed data is too large.")
                }
                runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse {
                    throw DappError.invalidParams("Typed data is not valid JSON.")
                }
            }
            else -> throw DappError.invalidParams("Typed data must be JSON.")
        }
        return address to obj
    }

    fun sendTransaction(params: JsonElement?): DappTxRequest {
        val array = paramsArray(params)
        val obj = array.getOrNull(0) as? JsonObject
            ?: throw DappError.invalidParams("Expected a transaction object.")
        fun field(name: String): String? =
            (obj[name] as? JsonPrimitive)?.contentOrNull

        // EIP-7702 delegation and access lists are refused
        // outright in v1 (audit C17): neither is reviewable
        // on this sheet, and 7702 can hand the account to
        // foreign code.
        if (obj.containsKey("authorizationList") || obj.containsKey("accessList")) {
            throw DappError.invalidParams(
                "Transactions with authorization or access lists are not supported.",
            )
        }
        val from = field("from")
            ?: throw DappError.invalidParams("Transaction is missing from.")
        if (!AddressValidation.isValidEvmAddress(from)) {
            throw DappError.invalidParams("Invalid from address.")
        }
        // Contract creation (no `to`) is refused honestly: the
        // checked send pipeline reviews a recipient, and a
        // deployment has none to review.
        val to = field("to")
            ?: throw DappError.invalidParams(
                "Contract deployment from a site is not supported.",
            )
        if (!AddressValidation.isValidEvmAddress(to)) {
            throw DappError.invalidParams("Invalid to address.")
        }
        val value = field("value")?.let { quantity(it, "value") } ?: BigInteger.ZERO
        val dataRaw = field("data") ?: field("input") ?: "0x"
        if (!Regex("^0[xX][0-9a-fA-F]*$").matches(dataRaw.trim()) ||
            dataRaw.trim().length % 2 != 0
        ) {
            throw DappError.invalidParams("Transaction data is malformed.")
        }
        val data = runCatching { Hex.hexToBytes(dataRaw.trim()) }.getOrElse {
            throw DappError.invalidParams("Transaction data is malformed.")
        }
        if (data.size > DappMethodPolicy.MAX_CALLDATA_BYTES) {
            throw DappError.invalidParams("Transaction data is too large.")
        }
        val gas = (field("gas") ?: field("gasLimit"))?.let { quantity(it, "gas") }
        if (gas != null && (gas.signum() <= 0 || gas > BigInteger.valueOf(30_000_000))) {
            throw DappError.invalidParams("Gas limit is out of range.")
        }
        val chainId = field("chainId")?.let {
            val v = quantity(it, "chainId")
            if (v.bitLength() > 62) throw DappError.invalidParams("Invalid chainId.")
            v.toLong()
        }
        return DappTxRequest(from, to, value, data, gas, chainId)
    }

    /** wallet_revokePermissions params: [{eth_accounts:{}}] or empty. */
    fun revokeRequested(params: JsonElement?): Boolean {
        val array = params as? JsonArray ?: return true
        if (array.isEmpty()) return true
        val obj = array.getOrNull(0) as? JsonObject ?: return false
        return obj.containsKey("eth_accounts")
    }
}

/**
 * The approval queue discipline: one approval on screen at a
 * time, a bounded FIFO behind it, everything else refused
 * with -32002 (the MetaMask pending-request code) instead of
 * stacking sheets a page could use to bury the real request.
 */
class DappApprovalQueue<T>(private val maxQueued: Int = 4) {
    private val queue = ArrayDeque<T>()
    var active: T? = null
        private set

    /** Returns true when [item] became active immediately. */
    @Synchronized
    fun offer(item: T): Boolean {
        if (active == null) {
            active = item
            return true
        }
        if (queue.size >= maxQueued) throw DappError.pending()
        queue.addLast(item)
        return false
    }

    /** Completes the active item; returns the next active. */
    @Synchronized
    fun complete(item: T): T? {
        if (active === item) {
            active = queue.removeFirstOrNull()
        } else {
            queue.remove(item)
        }
        return active
    }

    @Synchronized
    fun drainAll(): List<T> {
        val all = listOfNotNull(active) + queue.toList()
        active = null
        queue.clear()
        return all
    }

    @Synchronized
    fun size(): Int = (if (active != null) 1 else 0) + queue.size
}
