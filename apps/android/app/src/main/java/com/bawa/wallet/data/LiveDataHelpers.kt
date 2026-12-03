package com.bawa.wallet.data

import com.bawa.wallet.core.decodeBase58
import com.bawa.wallet.data.network.HttpTransport
import com.bawa.wallet.data.network.postJsonText
import java.math.BigInteger
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// Small parsing helpers shared by the live Step 5 repositories. All
// parsing is defensive: a malformed provider answer is a failure to
// report as Unavailable, never a crash and never an invented number.

internal val liveJson = Json { ignoreUnknownKeys = true }

internal fun parseJsonObject(text: String): JsonObject? {
    return try {
        liveJson.parseToJsonElement(text).jsonObject
    } catch (e: Exception) {
        null
    }
}

internal fun parseJsonElement(text: String): JsonElement? {
    return try {
        liveJson.parseToJsonElement(text)
    } catch (e: Exception) {
        null
    }
}

internal fun JsonObject.stringField(name: String): String? {
    val value = this[name] ?: return null
    if (value !is JsonPrimitive) return null
    return if (value.isString) value.content else null
}

/**
 * A JSON value that may be a number or a digit string, read as its
 * exact decimal digits. JSON numbers lose precision above 2^53 in some
 * parsers, so the raw content is kept as text, never forced through
 * Double.
 */
internal fun JsonObject.numberStringField(name: String): String? {
    val value = this[name] ?: return null
    if (value !is JsonPrimitive) return null
    val content = value.content
    return if (content.matches(Regex("-?\\d+(\\.\\d+)?"))) content else null
}

internal fun JsonObject.objectField(name: String): JsonObject? {
    val value = this[name] ?: return null
    return try {
        value.jsonObject
    } catch (e: Exception) {
        null
    }
}

/** Hex ("0x…" or bare) to BigInteger, or null when unparsable. */
internal fun hexToBigInteger(hex: String): BigInteger? {
    val clean = hex.removePrefix("0x").removePrefix("0X")
    if (clean.isEmpty() || !clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        return null
    }
    return try {
        BigInteger(clean, 16)
    } catch (e: Exception) {
        null
    }
}

/**
 * One JSON-RPC call over [transport] (POST {jsonrpc, id, method,
 * params}); the raw result element, or a throw on a transport failure,
 * an invalid answer or an RPC error. Shared by the live repositories —
 * it was duplicated verbatim in LiveBalanceRepository and
 * LiveHistoryRepository (Phase 4, F15).
 */
internal suspend fun jsonRpcCall(
    transport: HttpTransport,
    url: String,
    method: String,
    params: JsonElement
): JsonElement {
    val body = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", 1)
        put("method", method)
        put("params", params)
    }.toString()
    val text = transport.postJsonText(url, body)
    val root = parseJsonObject(text)
        ?: throw IllegalStateException("Invalid RPC response from $url")
    val error = root["error"]
    if (error != null) {
        val message = try {
            error.jsonObject.stringField("message") ?: "RPC error"
        } catch (e: Exception) {
            "RPC error"
        }
        throw IllegalStateException(message)
    }
    return root["result"]
        ?: throw IllegalStateException("Invalid RPC response from $url")
}

internal fun isEvmAddress(address: String): Boolean {
    if (!address.startsWith("0x") || address.length != 42) return false
    return address.substring(2).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}

/** A 20-byte address hex (no 0x) left-padded to a 32-byte ABI word. */
internal fun paddedAddressWord(address: String): String {
    return address.lowercase().removePrefix("0x").padStart(64, '0')
}

/**
 * Decimal string ("12.345") to base units at [decimals] places, or null
 * when the shape is not a plain decimal. Used for SoChain DOGE amounts,
 * which arrive as decimal coin values, not base units. 1D-F19: this is
 * the one copy — the scanner's decimalToBaseUnits (PaymentUri.kt)
 * delegates here and only adapts the contract (non-negative, digit
 * string out), instead of carrying a second regex/shape check.
 */
internal fun decimalToBaseUnits(decimal: String, decimals: Int): BigInteger? {
    // No negatives: the amounts arriving here (SoChain DOGE
    // balances) are never negative, and a negative must not silently
    // become a negative balance. The old regex accepted "-1" and
    // negated the result at the end.
    if (!decimal.matches(Regex("\\d+(\\.\\d{1,18})?"))) return null
    val parts = decimal.split(".")
    val whole = parts[0]
    val fraction = if (parts.size > 1) parts[1] else ""
    if (fraction.length > decimals) return null
    val combined = whole + fraction.padEnd(decimals, '0')
    val stripped = combined.trimStart('0').ifEmpty { "0" }
    return try {
        BigInteger(stripped)
    } catch (e: Exception) {
        null
    }
}

/**
 * Base58-decoded bytes as lowercase hex, or null for an invalid input.
 * Used for TRON addresses (base58check, 0x41 + 20 bytes + 4 checksum
 * bytes); the caller checks the 0x41 prefix and length.
 *
 * DA-017: this returns the RAW decode, checksum bytes included. An
 * address is 21 payload bytes + 4 checksum bytes — never use this
 * result as an address. Use base58CheckToHex below, which verifies
 * the checksum and returns the payload only.
 */
internal fun base58ToHex(input: String): String? {
    // L-23 / C-L05: one base58 decoder — the shared decodeBase58 in
    // core Base58.kt — rendered as hex, instead of a second copy of
    // the same BigInteger loop. A zero value contributes no hex digits
    // of its own: "1" is one leading zero byte ("00"), not "0000",
    // which the shared decoder already handles (leading '1's become
    // leading zero bytes).
    val bytes = decodeBase58(input) ?: return null
    return bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}

/**
 * DA-017: base58check decode with checksum verification, checksum
 * stripped — the payload hex (42 chars for a TRON address: 0x41 + 20
 * address bytes), or null for a bad alphabet, a wrong length, or a
 * bad checksum. The checksum is the first 4 bytes of double-SHA256
 * over the payload (the same check Validation.isValidTrx performs in
 * :core). A bad-checksum input is not an address at all — it must
 * never reach a balanceOf parameter.
 */
internal fun base58CheckToHex(input: String): String? {
    val hex = base58ToHex(input) ?: return null
    if (hex.length != 50) return null
    val bytes = hexToBytes(hex) ?: return null
    val payload = bytes.copyOfRange(0, 21)
    val checksum = bytes.copyOfRange(21, 25)
    if (!doubleSha256(payload).copyOfRange(0, 4).contentEquals(checksum)) {
        return null
    }
    return hex.substring(0, 42)
}

private fun hexToBytes(hex: String): ByteArray? {
    if (hex.length % 2 != 0) return null
    if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        return null
    }
    return ByteArray(hex.length / 2) { i ->
        hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}

private fun doubleSha256(data: ByteArray): ByteArray {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    return digest.digest(digest.digest(data))
}

/** Base64 (TonCenter transaction hashes) to lowercase hex, or null. */
internal fun base64ToHex(base64: String): String? {
    return try {
        val bytes = Base64.getDecoder().decode(base64)
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    } catch (e: Exception) {
        null
    }
}
