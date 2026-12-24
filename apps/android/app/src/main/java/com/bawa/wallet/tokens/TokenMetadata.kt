package com.bawa.wallet.tokens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import java.math.BigInteger

/**
 * On-chain ERC-20 metadata reads (name / symbol / decimals) used by
 * Add Token: the user pastes a contract, the app reads the metadata from
 * the contract itself — never from the paste — and shows it for explicit
 * confirmation before the token is saved.
 */
object TokenMetadata {
    private const val NAME_SELECTOR = "0x06fdde03"
    private const val SYMBOL_SELECTOR = "0x95d89b41"
    private const val DECIMALS_SELECTOR = "0x313ce567"

    suspend fun fetch(rpc: RpcClient, chain: Chain, contract: String): TokenInfo {
        // DEEP-FIX (DL-103): a client built for another chain
        // fails HERE with the reason, not opaquely downstream
        // (wrong-chain reads stamped this chain's id onto data
        // read from a different network).
        require(rpc.chain.chainId == chain.chainId) {
            "metadata fetch chain mismatch: client is on ${rpc.chain.chainId}, asked for ${chain.chainId}"
        }
        val name = decodeString(Hex.hexToBytes(rpc.ethCall(contract, NAME_SELECTOR)))
        val symbol = decodeString(Hex.hexToBytes(rpc.ethCall(contract, SYMBOL_SELECTOR)))
        val decimalsHex = rpc.ethCall(contract, DECIMALS_SELECTOR)
        // DEEP-F06: the decimals word goes through the same
        // ≥32-byte discipline as every other uint256 decode
        // (Erc20.decodeUint256). The old direct BigInteger
        // construction turned an EMPTY return ("0x") into
        // BigInteger 0, which passed the range check below and
        // saved the token with 0 decimals — mis-scaling every
        // amount. An empty or short return now fails here.
        val decimalsValue = Erc20.decodeUint256(decimalsHex)
        // AUD-066: the range check runs BEFORE narrowing —
        // toInt() on a word like 2^32 + 18 wraps to 18 and
        // sailed through the old post-narrowing check, so a
        // hostile token could report any decimals it liked.
        require(decimalsValue.signum() >= 0 && decimalsValue <= BigInteger.valueOf(36)) {
            "token reports implausible decimals: $decimalsValue"
        }
        val decimals = decimalsValue.toInt()
        // RETEST10H: name/symbol are contract-controlled text
        // rendered in rows and on signing reviews. A symbol
        // carrying control/bidi/whitespace characters (or a
        // thousand-character one) is a spoofing surface —
        // refuse it; the name is stripped of the same
        // characters and capped, since it is display-only.
        val cleanSymbol = symbol.trim()
        require(
            cleanSymbol.isNotEmpty() && cleanSymbol.length <= 20 &&
                cleanSymbol.none {
                    it.isWhitespace() || it.isISOControl() ||
                        it.code in 0x202A..0x202E ||
                        it.code in 0x2066..0x2069 ||
                        it.code == 0x200B || it.code == 0xFEFF
                },
        ) { "token reports an implausible symbol" }
        val cleanName = name.filterNot {
            it.isISOControl() || it.code in 0x202A..0x202E ||
                it.code in 0x2066..0x2069 ||
                it.code == 0x200B || it.code == 0xFEFF
        }.trim().take(64)
        // DEEP-FIX (DL-102): a token whose name() is blank is
        // shown by its symbol — never a blank name (and never
        // un-addable over a display field).
        return TokenInfo(
            chain.chainId, contract, cleanSymbol,
            cleanName.ifBlank { cleanSymbol }, decimals,
        )
    }

    /**
     * Decodes an ABI string return. Some older tokens (e.g. MKR) return a
     * bytes32 instead of a dynamic string; that layout is detected and
     * decoded as fixed bytes.
     */
    fun decodeString(data: ByteArray): String {
        if (data.size == 32) {
            // bytes32-style return: trim trailing zero bytes.
            val trimmed = data.dropLastWhile { it == 0.toByte() }.toByteArray()
            return String(trimmed, Charsets.UTF_8)
        }
        require(data.size >= 64) { "string return too short: ${data.size} bytes" }
        // AUD-066: both words are bounds-checked before
        // narrowing and before any read — copyOfRange
        // zero-pads out-of-range reads, so a malformed
        // return used to decode into a plausible-looking
        // string instead of failing.
        val offsetValue = BigInteger(1, data.copyOfRange(0, 32))
        require(offsetValue.signum() >= 0 && offsetValue <= BigInteger.valueOf(Int.MAX_VALUE.toLong())) {
            "string offset out of range: $offsetValue"
        }
        val offset = offsetValue.toInt()
        require(offset + 32 <= data.size) { "string length word out of bounds" }
        val lengthValue = BigInteger(1, data.copyOfRange(offset, offset + 32))
        require(lengthValue.signum() >= 0 && lengthValue <= BigInteger.valueOf(Int.MAX_VALUE.toLong())) {
            "string length out of range: $lengthValue"
        }
        val length = lengthValue.toInt()
        require(offset.toLong() + 32 + length <= data.size) { "string body out of bounds" }
        val bytes = data.copyOfRange(offset + 32, offset + 32 + length)
        return String(bytes, Charsets.UTF_8)
    }
}
