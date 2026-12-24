package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient

/** Result of probing a recipient address for token-contract shape. */
sealed interface RecipientProbeResult {
    data object NotTokenContract : RecipientProbeResult
    // BUG-029: probe could not run — distinct from a clean read.
    data object Unavailable : RecipientProbeResult
    data class TokenContract(val name: String?, val symbol: String?) : RecipientProbeResult
}

/**
 * Token-contract recipient guard (B17, Uniswap's verified pattern):
 * probe the recipient with the four ERC-20 metadata calls — name(),
 * symbol(), decimals(), totalSupply(). An address answering all four
 * like a token is almost certainly a token contract, and funds sent
 * directly to a token's own contract address are usually lost
 * permanently. The send review flags it and requires an explicit
 * acknowledgement; the acknowledgement path only exists when the send
 * also passed simulation (SendService.prepare) — a send that would
 * revert never reaches the review, so there is no override for it.
 *
 * Probe failures read as "not a token contract": the guard is one
 * layer, and the simulation gate behind it still protects execution.
 * Empty answers ("0x", what every EOA returns) also read as "not a
 * token contract" — see classify().
 */
object RecipientProbe {
    private const val NAME = "0x06fdde03"
    private const val SYMBOL = "0x95d89b41"
    private const val DECIMALS = "0x313ce567"
    private const val TOTAL_SUPPLY = "0x18160ddd"

    suspend fun probe(rpc: RpcClient, address: String): RecipientProbeResult {
        return try {
            val decimals = rpc.ethCall(address, DECIMALS)
            val supply = rpc.ethCall(address, TOTAL_SUPPLY)
            val name = optionalCall { rpc.ethCall(address, NAME) }
            val symbol = optionalCall { rpc.ethCall(address, SYMBOL) }
            classify(decimals, supply, name, symbol)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // DEEP-FIX (DL-036): cancellation is not a failure — rethrow it.
        } catch (e: Exception) {
            RecipientProbeResult.Unavailable
        }
    }

    /** An optional probe leg: a failed read is null, but
     *  cancellation still propagates (DL-036). */
    private suspend fun optionalCall(call: suspend () -> String): String? =
        try {
            call()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /**
     * Pure classification of the four probe answers. Token-shaped
     * means decimals() AND totalSupply() each returned a full
     * 32-byte uint word. An address with no code (every EOA) answers
     * eth_call with "0x" — empty data, NOT the number zero — and
     * must never classify as a token contract. (Regression: the
     * first version parsed "0x" as quantity 0 and flagged every
     * EOA in the send review.)
     */
    internal fun classify(
        decimalsHex: String?,
        supplyHex: String?,
        nameHex: String?,
        symbolHex: String?,
    ): RecipientProbeResult {
        fun isUintWord(hex: String?): Boolean {
            if (hex == null) return false
            val bytes = runCatching { Hex.hexToBytes(hex) }.getOrNull() ?: return false
            return bytes.size == 32
        }
        if (!isUintWord(decimalsHex) || !isUintWord(supplyHex)) {
            return RecipientProbeResult.NotTokenContract
        }
        return RecipientProbeResult.TokenContract(
            decodeAbiString(nameHex),
            decodeAbiString(symbolHex),
        )
    }

    /** Decodes an ABI string result (offset, length, UTF-8 data); also
     *  tolerates legacy bytes32 symbols. Null when undecodable. */
    internal fun decodeAbiString(resultHex: String?): String? {
        if (resultHex == null) return null
        val bytes = runCatching { Hex.hexToBytes(resultHex) }.getOrNull() ?: return null
        if (bytes.size < 32) return null
        // Legacy bytes32 string: no offset word pointing at 32.
        val offset = bytes.copyOfRange(0, 32).fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xff) }
        if (offset != 32L || bytes.size < 64) {
            return bytes.copyOfRange(0, 32)
                .takeWhile { it != 0.toByte() }
                .toByteArray()
                .toString(Charsets.UTF_8)
                .ifBlank { null }
        }
        val length = bytes.copyOfRange(32, 64).fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xff) }
        if (length <= 0 || length > 256 || bytes.size < 64 + length) return null
        return bytes.copyOfRange(64, 64 + length.toInt()).toString(Charsets.UTF_8)
    }
}
