package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import org.bouncycastle.jcajce.provider.digest.Keccak
import java.nio.charset.StandardCharsets

/**
 * ENS resolution on Ethereum mainnet, implemented directly
 * over RPC — no library, no API key.
 *
 * BUGFIX B2 (R10, ENSIP-9/ENSIP-10 wildcard): a subdomain
 * with no resolver of its own can be answered by a parent
 * name's extended resolver. The walk follows ENSIP-10:
 * starting at the full name, strip one label at a time until
 * the registry names a resolver; if that resolver supports
 * the extended interface (0x9061b923) it is asked
 * resolve(dnsName, addrCalldata) for the FULL name; if it
 * does not, only the full name itself may fall back to the
 * legacy addr(node) read — a non-extended parent resolver
 * cannot speak for its subdomains, and resolution fails
 * closed (null) rather than guessing. A malformed or
 * zero-address answer from an extended resolver is also
 * null, never a fall-through to another resolver: the
 * resolver that answered is the authority. Offchain
 * (CCIP-read) resolvers revert with OffchainLookup, which
 * surfaces as an RPC failure to the caller — fail-closed,
 * no address is invented.
 */
object EnsResolver {
    private const val REGISTRY = "0x00000000000C2E074eC69A0dFb2997BA6C7d2e1e"
    private const val RESOLVER_SELECTOR = "0178b8bf" // resolver(bytes32)
    private const val ADDR_SELECTOR = "3b3b57de" // addr(bytes32)
    private const val SUPPORTS_INTERFACE_SELECTOR = "01ffc9a7" // supportsInterface(bytes4)
    // resolve(bytes,bytes) — also the IExtendedResolver interface id.
    private const val EXTENDED_RESOLVE_SELECTOR = "9061b923"
    private const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

    fun isEnsName(input: String): Boolean =
        input.trim().lowercase().let {
            // DEEP-FIX (DL-038): reject empty labels — a
            // leading/trailing/double dot used to be silently
            // normalised away, so the wallet resolved (and
            // would send to) a name other than the exact one
            // entered.
            it.endsWith(".eth") && it.length > 4 && !it.contains(" ") &&
                !it.startsWith(".") && !it.endsWith("..") &&
                it.split(".").none { label -> label.isEmpty() }
        }

    fun namehash(name: String): ByteArray {
        var node = ByteArray(32)
        val rawLabels = name.trim().lowercase().split(".")
        // DL-038 (second leg): never silently drop an empty
        // label here either — the hash must be of the name as
        // entered, or the input is refused.
        require(rawLabels.none { it.isEmpty() }) { "ENS name has an empty label" }
        val labels = rawLabels.reversed()
        for (label in labels) {
            val labelHash = keccak256(label.toByteArray(StandardCharsets.UTF_8))
            node = keccak256(node + labelHash)
        }
        return node
    }

    /** Returns the checksummed address, or null when the name has no address record. */
    suspend fun resolve(name: String, rpc: RpcClient = RpcClient(Chain.ETHEREUM)): String? =
        resolveWith(name) { to, data -> rpc.ethCall(to, data) }

    /**
     * The resolution walk over an injectable eth_call, so the
     * wildcard logic is JVM-tested without a network.
     */
    suspend fun resolveWith(
        name: String,
        ethCall: suspend (to: String, data: String) -> String,
    ): String? {
        val full = name.trim().lowercase()
        val labels = full.split(".")
        require(labels.none { it.isEmpty() }) { "ENS name has an empty label" }
        val fullNodeHex = Hex.bytesToHex(namehash(full)).removePrefix("0x")
        // Suffixes from the full name up to the TLD.
        for (strip in 0 until labels.size) {
            val suffix = labels.drop(strip).joinToString(".")
            val suffixNodeHex =
                Hex.bytesToHex(namehash(suffix)).removePrefix("0x")
            val resolver = extractAddress(
                ethCall(REGISTRY, "0x$RESOLVER_SELECTOR$suffixNodeHex"),
            ) ?: return null
            if (resolver == ZERO_ADDRESS) continue
            if (supportsExtendedResolver(resolver, ethCall)) {
                val answer = ethCall(
                    resolver,
                    extendedResolveCalldata(full, fullNodeHex),
                )
                val inner = decodeBytesResult(answer) ?: return null
                val address = extractAddress(Hex.bytesToHex(inner))
                    ?: return null
                if (address == ZERO_ADDRESS) return null
                return com.bawa.wallet.engine.XpubDerivation
                    .toChecksumAddress(Hex.hexToBytes(address))
            }
            if (strip > 0) {
                // A parent resolver without the extended
                // interface cannot answer for a subdomain.
                return null
            }
            val addrResult = ethCall(resolver, "0x$ADDR_SELECTOR$fullNodeHex")
            val address = extractAddress(addrResult) ?: return null
            if (address == ZERO_ADDRESS) return null
            return com.bawa.wallet.engine.XpubDerivation
                .toChecksumAddress(Hex.hexToBytes(address))
        }
        return null
    }

    /** ERC-165 check for IExtendedResolver; any failure reads as "no". */
    private suspend fun supportsExtendedResolver(
        resolver: String,
        ethCall: suspend (to: String, data: String) -> String,
    ): Boolean {
        val result = try {
            ethCall(
                resolver,
                "0x$SUPPORTS_INTERFACE_SELECTOR$EXTENDED_RESOLVE_SELECTOR" +
                    "0".repeat(56),
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        val bytes = runCatching { Hex.hexToBytes(result) }.getOrNull()
            ?: return false
        return bytes.size >= 32 && bytes[31].toInt() == 1 &&
            bytes.copyOfRange(0, 31).all { it.toInt() == 0 }
    }

    /** DNS wire encoding of a name: length-prefixed labels, zero end. */
    fun dnsEncode(name: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for (label in name.trim().lowercase().split(".")) {
            val bytes = label.toByteArray(StandardCharsets.UTF_8)
            require(bytes.isNotEmpty() && bytes.size <= 63) {
                "ENS label length out of range"
            }
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        return out.toByteArray()
    }

    /**
     * resolve(bytes dnsName, bytes data) calldata, where data
     * is the addr(node) call for the full name.
     */
    fun extendedResolveCalldata(name: String, nodeHex: String): String {
        fun bytesArg(data: ByteArray): String {
            val hex = Hex.bytesToHex(data).removePrefix("0x")
            val padded = hex.padEnd(((hex.length + 63) / 64) * 64, '0')
            return data.size.toString(16).padStart(64, '0') + padded
        }
        val dns = dnsEncode(name)
        val addrCall = Hex.hexToBytes("0x$ADDR_SELECTOR$nodeHex")
        val firstOffset = 64
        val secondOffset = firstOffset + 32 +
            ((dns.size + 31) / 32) * 32
        return "0x$EXTENDED_RESOLVE_SELECTOR" +
            firstOffset.toString(16).padStart(64, '0') +
            secondOffset.toString(16).padStart(64, '0') +
            bytesArg(dns) + bytesArg(addrCall)
    }

    /**
     * Decodes an ABI `bytes` return (offset, length, data).
     * Null on any malformed shape — fail-closed.
     */
    fun decodeBytesResult(resultHex: String): ByteArray? {
        val bytes = runCatching { Hex.hexToBytes(resultHex) }.getOrNull()
            ?: return null
        if (bytes.size < 64) return null
        fun wordInt(at: Int): Long? {
            var value = 0L
            for (i in at until at + 32) {
                value = (value shl 8) or (bytes[i].toLong() and 0xff)
                if (value > bytes.size) return null
            }
            return value
        }
        val offset = wordInt(0)?.toInt() ?: return null
        if (offset < 32 || offset + 32 > bytes.size) return null
        val length = wordInt(offset)?.toInt() ?: return null
        if (length < 0 || offset + 32 + length > bytes.size) return null
        return bytes.copyOfRange(offset + 32, offset + 32 + length)
    }

    private fun extractAddress(resultHex: String): String? {
        val bytes = Hex.hexToBytes(resultHex)
        if (bytes.size < 32) return null
        return "0x" + bytes.copyOfRange(12, 32).joinToString("") { "%02x".format(it) }
    }

    private fun keccak256(input: ByteArray): ByteArray {
        val digest = Keccak.Digest256()
        digest.update(input)
        return digest.digest()
    }
}
