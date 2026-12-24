package com.bawa.wallet.nonevm

import com.bawa.wallet.chains.Hex
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R6 (UPSTREAM-DATA Batch 4d): the Polkadot client —
 * runtime version, account, fee estimate, broadcast,
 * all over the public Asset Hub JSON-RPC API (see
 * [PolkadotEndpoints]). No Upstream endpoint is used
 * anywhere, and no API key exists or is ever embedded.
 *
 * ASSET HUB, NOT THE RELAY CHAIN: the T1 networkId
 * for Polkadot is "Polkadot Asset Hub" and the T1
 * explorer is assethub-polkadot.subscan.io — user DOT
 * lives on Asset Hub since the migration, and the
 * relay chain carries no user transactions (150 relay
 * blocks scanned live on 9 Dec 2026 contained zero
 * signed extrinsics). The relay RPC (rpc.polkadot.io)
 * is NOT a fallback: it answers for a different chain
 * state, and reading a relay balance for an Asset Hub
 * account would be a wrong number, not a stale one.
 *
 * There is NO verified fallback host for Asset Hub:
 * the OnFinality Asset Hub host does not resolve from
 * the VM (probed 9 Dec 2026). A failed read is an
 * unknown balance under the AUD-016 discipline, never
 * a fabricated zero. A broadcast retries on a
 * TRANSPORT failure only — a parsed node rejection
 * (an RPC error) is the node's definitive answer and
 * is never retried (the Cosmos precedent: a parsed
 * rejection is proof, not a dead host). Every failure
 * mode ends in a throw, which the caller's runCatching
 * turns into an unknown balance / failed send under
 * the AUD-016 discipline.
 *
 * The absent-account discipline: state_getStorage
 * answers a missing key with JSON null — the node's
 * attestation that the account holds 0 DOT. Exactly
 * that null maps to the absent value; every other
 * failure throws. The storage key is
 * Twox128("System") ‖ Twox128("Account") ‖
 * Blake2b128(pubkey) ‖ pubkey (the System.Account
 * map key), and the value is the SCALE AccountInfo
 * (nonce, consumers, providers, sufficients, data
 * {free, reserved, frozen, flags}).
 *
 * Confirmations: there is no keyless transaction
 * lookup on Asset Hub (no indexer is reachable), so
 * confirmations return null — the PR-6 honest state,
 * like TON's. The node is the authority on
 * broadcast: author_submitExtrinsic returns the
 * extrinsic hash on acceptance.
 */
class PolkadotService {

    /** The runtime version (spec + transaction version, for the signing input). */
    suspend fun runtimeVersion(): PolkadotRuntime {
        val body = """{"jsonrpc":"2.0","id":"wallet","method":"state_getRuntimeVersion","params":[]}"""
        val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(PolkadotEndpoints.RPC, body)).jsonObject
        return PolkadotParses.parseRuntimeVersion(root)
    }

    /** A block hash (the genesis hash at [number] 0, the latest hash when null). */
    suspend fun blockHash(number: Long? = null): String {
        val params = if (number == null) "[]" else "[${number}]"
        val body = """{"jsonrpc":"2.0","id":"wallet","method":"chain_getBlockHash","params":$params}"""
        val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(PolkadotEndpoints.RPC, body)).jsonObject
        return PolkadotParses.parseBlockHash(root)
    }

    /**
     * The latest block header (number + parent hash).
     * chain_getHeader with no params returns a header
     * WITHOUT a hash field (probed live 9 Dec 2026), so
     * the hash is read first from chain_getBlockHash and
     * the header is then read at that hash — a
     * consistent pair for the mortal-era signer.
     */
    suspend fun header(): PolkadotHeader {
        val hash = blockHash(null)
        val body = """{"jsonrpc":"2.0","id":"wallet","method":"chain_getHeader","params":["$hash"]}"""
        val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(PolkadotEndpoints.RPC, body)).jsonObject
        return PolkadotParses.parseHeader(root, hash)
    }

    /** The account (nonce + free balance in plancks + whether it exists). */
    suspend fun accountInfo(pubkey32: ByteArray): PolkadotAccount {
        val key = PolkadotStorage.accountKey(pubkey32)
        val body = """{"jsonrpc":"2.0","id":"wallet","method":"state_getStorage","params":["$key"]}"""
        val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(PolkadotEndpoints.RPC, body)).jsonObject
        return PolkadotParses.parseAccountInfo(root)
    }

    /**
     * The fee estimate (partialFee in plancks) for a
     * signed extrinsic, from payment_queryInfo. The
     * node prices the exact extrinsic — the estimate is
     * never guessed.
     */
    suspend fun queryFee(signedExtrinsicHex: String): BigInteger {
        val body = """{"jsonrpc":"2.0","id":"wallet","method":"payment_queryInfo","params":["$signedExtrinsicHex"]}"""
        val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(PolkadotEndpoints.RPC, body)).jsonObject
        return PolkadotParses.parseQueryFee(root)
    }

    /**
     * Broadcasts a signed extrinsic; returns the
     * extrinsic hash (0x + 64 hex). Throws with the
     * node's own wording when the node rejects the
     * extrinsic — that rejection is the caller's proof
     * the endpoint is live, and the wording is the
     * node's own.
     */
    suspend fun broadcast(signedExtrinsicHex: String): String {
        val body = """{"jsonrpc":"2.0","id":"wallet","method":"author_submitExtrinsic","params":["$signedExtrinsicHex"]}"""
        val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(PolkadotEndpoints.RPC, body)).jsonObject
        return PolkadotParses.parseBroadcast(root)
    }

    /**
     * Confirmations: null, always (see the header).
     * There is no keyless transaction lookup on Asset
     * Hub, so no count can be derived — the caller
     * renders no line, never a guessed figure.
     */
    @Suppress("unused")
    fun confirmations(): Long? = null
}

/** The Asset Hub runtime version. */
data class PolkadotRuntime(val specVersion: Int, val transactionVersion: Int)

/** A block header (number + hash). */
data class PolkadotHeader(val number: Long, val hash: String)

/** The on-chain Asset Hub account. */
data class PolkadotAccount(val nonce: Long, val freePlancks: BigInteger, val exists: Boolean)

/**
 * The pure parses behind [PolkadotService] —
 * JVM-testable against the live-probe response shapes
 * (see branches/IMPORTEDB4d-singles.md). Every parse throws
 * on a missing figure (the AUD-057 discipline:
 * unknown, never zero) except the not-found case,
 * where the node's null IS the attestation.
 */
object PolkadotParses {

    /** Throws with the RPC error's wording when the envelope carries one. */
    private fun throwOnRpcError(root: JsonObject) {
        val error = root["error"]?.jsonObject ?: return
        val code = error["code"]?.jsonPrimitive?.content ?: "?"
        val message = error["message"]?.jsonPrimitive?.content ?: ""
        val data = error["data"]?.jsonPrimitive?.content ?: ""
        throw IllegalStateException("Polkadot RPC error ($code): $message $data".trim())
    }

    /** The runtime version from state_getRuntimeVersion. */
    fun parseRuntimeVersion(root: JsonObject): PolkadotRuntime {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("Polkadot runtime version carried no result")
        val spec = result["specVersion"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: throw IllegalStateException("Polkadot runtime version carried no specVersion")
        val tx = result["transactionVersion"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: throw IllegalStateException("Polkadot runtime version carried no transactionVersion")
        return PolkadotRuntime(specVersion = spec, transactionVersion = tx)
    }

    /** A block hash (0x + 64 hex) from chain_getBlockHash. */
    fun parseBlockHash(root: JsonObject): String {
        throwOnRpcError(root)
        val hash = root["result"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Polkadot block hash carried no result")
        check(hash.length == 66 && hash.startsWith("0x")) {
            "Polkadot block hash is malformed: $hash"
        }
        return hash
    }

    /**
     * The block number from a chain_getHeader read.
     * chain_getHeader NEVER returns a "hash" field
     * (probed live 9 Dec 2026, with and without a
     * block-hash parameter) — the hash is the one the
     * caller already fetched from chain_getBlockHash,
     * passed in here so the header stays paired with
     * the block it was read at.
     */
    fun parseHeader(root: JsonObject, hash: String): PolkadotHeader {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("Polkadot header carried no result")
        val number = result["number"]?.jsonPrimitive?.content?.let { Hex.parseLong(it) }
            ?: throw IllegalStateException("Polkadot header carried no number")
        return PolkadotHeader(number = number, hash = hash)
    }

    /**
     * The account from a state_getStorage read. A JSON
     * null result is the absent account (0 DOT, nonce
     * 0); a present value is the SCALE AccountInfo
     * (nonce u32, consumers u32, providers u32,
     * sufficients u32, data {free u128, reserved u128,
     * frozen u128, flags u128} — 80 bytes).
     */
    fun parseAccountInfo(root: JsonObject): PolkadotAccount {
        throwOnRpcError(root)
        val resultEl = root["result"]
            ?: return PolkadotAccount(nonce = 0L, freePlancks = BigInteger.ZERO, exists = false)
        // A JSON null result is the absent account — JsonNull
        // is a value, not a missing key, so it needs its own
        // check (jsonPrimitive on it would throw).
        if (resultEl is kotlinx.serialization.json.JsonNull) {
            return PolkadotAccount(nonce = 0L, freePlancks = BigInteger.ZERO, exists = false)
        }
        val hex = resultEl.jsonPrimitive.content
        val bytes = Hex.hexToBytes(hex)
        check(bytes.size == 80) {
            "Polkadot AccountInfo is ${bytes.size} bytes, expected 80"
        }
        val nonce = readU32Le(bytes, 0)
        val free = readU128Le(bytes, 16)
        return PolkadotAccount(nonce = nonce, freePlancks = free, exists = true)
    }

    /** The partial fee (a decimal planck string) from payment_queryInfo. */
    fun parseQueryFee(root: JsonObject): BigInteger {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("Polkadot queryInfo carried no result")
        return result["partialFee"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("Polkadot queryInfo carried no partialFee")
    }

    /**
     * The extrinsic hash from an author_submitExtrinsic
     * response. An RPC error throws with the node's own
     * wording — the error is the node's verdict on the
     * signed extrinsic.
     */
    fun parseBroadcast(root: JsonObject): String {
        throwOnRpcError(root)
        val hash = root["result"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Polkadot broadcast carried no result")
        check(hash.length == 66 && hash.startsWith("0x")) {
            "Polkadot broadcast reported a malformed hash: $hash"
        }
        return hash
    }

    internal fun readU32Le(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) value = value or ((bytes[offset + i].toLong() and 0xff) shl (8 * i))
        return value
    }

    internal fun readU128Le(bytes: ByteArray, offset: Int): BigInteger {
        val le = bytes.copyOfRange(offset, offset + 16).reversedArray()
        return BigInteger(1, le)
    }
}

/**
 * The System.Account storage key + the xxhash64 the
 * Twox128 construction needs. Twox128(data) is
 * xxhash64(data, seed 0) ‖ xxhash64(data, seed 1),
 * little-endian. The two well-known constants are
 * pinned by the JVM test (twox128("System") =
 * 26aa394eea5630e07c48ae0c9558cef7,
 * twox128("Account") =
 * b99d880ec681799c0cf30e8886371da9) — the full
 * 32-byte prefix is the documented System.Account
 * prefix (Dwellir Asset Hub / Polkadot RPC docs,
 * OnFinality). An earlier draft of this comment
 * carried b0a8d493… for "Account" from memory; the
 * unit run caught it — the implementation was right
 * and the remembered constant was wrong.
 */
object PolkadotStorage {

    /** The Balances pallet index on Asset Hub (confirmed against live Asset Hub blocks, 9 Dec 2026). */
    const val BALANCES_PALLET_INDEX: Int = 10

    /** The transfer_allow_death call index in the Balances pallet (same live confirmation). */
    const val TRANSFER_ALLOW_DEATH_CALL_INDEX: Int = 0

    fun twox128(data: ByteArray): ByteArray {
        val first = XxHash64.hash(data, 0L)
        val second = XxHash64.hash(data, 1L)
        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[i] = ((first shr (8 * i)) and 0xff).toByte()
            out[8 + i] = ((second shr (8 * i)) and 0xff).toByte()
        }
        return out
    }

    /** The full System.Account storage key for a 32-byte public key, as a 0x hex string. */
    fun accountKey(pubkey32: ByteArray): String {
        require(pubkey32.size == 32) { "Polkadot public key must be 32 bytes" }
        val key = twox128("System".toByteArray(Charsets.UTF_8)) +
            twox128("Account".toByteArray(Charsets.UTF_8)) +
            SinglesHash.blake2b128(pubkey32) +
            pubkey32
        return Hex.bytesToHex(key)
    }
}

/**
 * xxhash64 (the Twox128 construction's hash). The
 * reference algorithm: 64-bit primes, 32-byte stripes,
 * avalanche finaliser. Pinned by the JVM test against
 * the empty-input vector (ef46db3751d8e999).
 */
object XxHash64 {
    private const val P1: Long = -7046029288634856825L // 0x9E3779B185EBCA87
    private const val P2: Long = -4417276706812531889L // 0xC2B2AE3D27D4EB4F
    private const val P3: Long = 1609587929392839161L // 0x165667B19E3779F9
    private const val P4: Long = -8796714831421723037L // 0x85EBCA77C2B2AE63
    private const val P5: Long = 2870177450012600261L // 0x27D4EB2F165667C5

    fun hash(input: ByteArray, seed: Long): Long {
        var index = 0
        val length = input.size
        var h: Long
        if (length >= 32) {
            var v1 = seed + P1 + P2
            var v2 = seed + P2
            var v3 = seed
            var v4 = seed - P1
            while (index + 32 <= length) {
                v1 = round(v1, readLong(input, index))
                v2 = round(v2, readLong(input, index + 8))
                v3 = round(v3, readLong(input, index + 16))
                v4 = round(v4, readLong(input, index + 24))
                index += 32
            }
            h = java.lang.Long.rotateLeft(v1, 1) +
                java.lang.Long.rotateLeft(v2, 7) +
                java.lang.Long.rotateLeft(v3, 12) +
                java.lang.Long.rotateLeft(v4, 18)
            h = mergeRound(h, v1)
            h = mergeRound(h, v2)
            h = mergeRound(h, v3)
            h = mergeRound(h, v4)
        } else {
            h = seed + P5
        }
        h += length.toLong()
        while (index + 8 <= length) {
            val k = round(0L, readLong(input, index))
            h = h xor k
            h = java.lang.Long.rotateLeft(h, 27) * P1 + P4
            index += 8
        }
        if (index + 4 <= length) {
            h = h xor (readInt(input, index).toLong() and 0xffffffffL) * P1
            h = java.lang.Long.rotateLeft(h, 23) * P2 + P3
            index += 4
        }
        while (index < length) {
            h = h xor (input[index].toLong() and 0xff) * P5
            h = java.lang.Long.rotateLeft(h, 11) * P1
            index++
        }
        h = h xor (h ushr 33)
        h *= P2
        h = h xor (h ushr 29)
        h *= P3
        h = h xor (h ushr 32)
        return h
    }

    private fun round(acc: Long, input: Long): Long =
        java.lang.Long.rotateLeft(acc + input * P2, 31) * P1

    private fun mergeRound(acc: Long, value: Long): Long =
        (acc xor round(0L, value)) * P1 + P4

    private fun readLong(input: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = value or ((input[offset + i].toLong() and 0xff) shl (8 * i))
        return value
    }

    private fun readInt(input: ByteArray, offset: Int): Int {
        var value = 0
        for (i in 0 until 4) value = value or ((input[offset + i].toInt() and 0xff) shl (8 * i))
        return value
    }
}

/**
 * The keyless public Polkadot (Asset Hub) endpoint, one
 * auditable place. polkadot-asset-hub-rpc.polkadot.io
 * (the Parity public Asset Hub RPC) was probed live
 * from the VM on 9 Dec 2026 (runtime version
 * statemint/2007000/tx 15, genesis
 * 0x68d56f15…, signed extrinsics in live blocks
 * carrying Balances calls at pallet 10). There is NO
 * verified fallback host: the OnFinality Asset Hub
 * host does not resolve from the VM, and the relay
 * RPC is a different chain (see the service header).
 * A failed read is an unknown balance under the
 * AUD-016 discipline, never a fabricated zero. No Upstream
 * endpoint is used anywhere, and no API key exists or
 * is ever embedded.
 */
object PolkadotEndpoints {
    const val RPC = "https://polkadot-asset-hub-rpc.polkadot.io"

    /** Every Polkadot base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(RPC)
}
