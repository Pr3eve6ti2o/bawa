package com.bawa.wallet.engine

import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.jcajce.provider.digest.Keccak
import java.math.BigInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Watch-only address derivation from an account-level EVM xpub
 * (m/44'/60'/0'), pure Kotlin + BouncyCastle — no private key material.
 *
 * Implements BIP32 public child derivation (CKDpub) for the external chain
 * (change 0) and address indices, then EIP-55 checksummed addresses.
 * Verified against bip-utils + ethers.js vectors in XpubDerivationTest.
 */
object XpubDerivation {

    private val curve = SECNamedCurves.getByName("secp256k1")
    private val base58Alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    private class Node(val chainCode: ByteArray, val pubKeyCompressed: ByteArray)

    /** Derives the EVM address at [index] (external chain) from an account xpub. */
    fun evmAddress(accountXpub: String, index: Int): String {
        require(index >= 0) { "index must be >= 0" }
        val account = parseXpub(accountXpub)
        val external = ckdPub(account, 0)
        val child = ckdPub(external, index)
        return addressFromCompressedPub(child.pubKeyCompressed)
    }

    /**
     * RECHECK F3 (CORE-032): the address at [branch]/[index]
     * from an account xpub — branch 0 receive, branch 1 change.
     * The watch-only twin of KeyEngine.evmAddressAt; the two
     * derivations must agree (pinned against the same vectors).
     */
    fun evmAddressAt(accountXpub: String, branch: Int, index: Int): String {
        require(branch == 0 || branch == 1) { "branch must be 0 (receive) or 1 (change)" }
        require(index >= 0) { "index must be >= 0" }
        val account = parseXpub(accountXpub)
        val chain = ckdPub(account, branch)
        return addressFromCompressedPub(ckdPub(chain, index).pubKeyCompressed)
    }

    fun evmAddresses(accountXpub: String, count: Int, startIndex: Int = 0): List<String> {
        val account = parseXpub(accountXpub)
        val external = ckdPub(account, 0)
        return (startIndex until startIndex + count).map { addressFromCompressedPub(ckdPub(external, it).pubKeyCompressed) }
    }

    /** The recognised extended-public-key version bytes
     *  (BIP32 + SLIP-132): xpub/ypub/zpub and their testnet
     *  counterparts — all share the 78-byte layout. */
    private val KNOWN_VERSIONS: Set<List<Byte>> = setOf(
        listOf(0x04, 0x88, 0xB2, 0x1E), // xpub
        listOf(0x04, 0x9D, 0x7C, 0xB2), // ypub
        listOf(0x04, 0xB2, 0x47, 0x46), // zpub
        listOf(0x04, 0x35, 0x87, 0xCF), // tpub
        listOf(0x04, 0x4A, 0x52, 0x62), // upub
        listOf(0x04, 0x5F, 0x1C, 0xF6), // vpub
    ).map { ints -> ints.map { it.toByte() } }.toSet()

    private fun parseXpub(xpub: String): Node {
        val raw = base58CheckDecode(xpub)
        require(raw.size == 78) { "invalid xpub length" }
        // DEEP-FIX (DL-130): the version bytes are checked
        // against the known extended-key set — before, any
        // 78-byte base58check string (an xprv-shaped payload,
        // a different SLIP-132 class) was derived from as if
        // it were an xpub. Depth/fingerprint/child are parsed
        // but deliberately not enforced (the watch flow's
        // acceptance rules beyond version identity are its
        // own).
        require(raw.copyOfRange(0, 4).toList() in KNOWN_VERSIONS) {
            "unrecognised extended-key version bytes"
        }
        // layout: 4 version | 1 depth | 4 fingerprint | 4 child | 32 chain | 33 key
        val chain = raw.copyOfRange(13, 45)
        val key = raw.copyOfRange(45, 78)
        require(key[0] == 0x02.toByte() || key[0] == 0x03.toByte()) { "xpub key must be compressed" }
        return Node(chain, key)
    }

    private fun ckdPub(parent: Node, index: Int): Node {
        // Any non-negative Int is below the 2^31 hardened threshold.
        require(index >= 0) { "hardened derivation impossible from xpub" }
        val data = parent.pubKeyCompressed + uint32be(index)
        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(parent.chainCode, "HmacSHA512"))
        val i = mac.doFinal(data)
        val il = i.copyOfRange(0, 32)
        val ir = i.copyOfRange(32, 64)
        val parentPoint = curve.curve.decodePoint(parent.pubKeyCompressed)
        val childPoint = parentPoint.add(curve.g.multiply(BigInteger(1, il))).normalize()
        require(!childPoint.isInfinity) { "invalid child key" }
        return Node(ir, childPoint.getEncoded(true))
    }

    private fun addressFromCompressedPub(compressed: ByteArray): String {
        val point = curve.curve.decodePoint(compressed)
        val uncompressed = point.getEncoded(false) // 0x04 || X || Y
        val hash = Keccak.Digest256().let { d -> d.update(uncompressed, 1, 64); d.digest() }
        val addressBytes = hash.copyOfRange(12, 32)
        return toChecksumAddress(addressBytes)
    }

    /** EIP-55 mixed-case checksum encoding. */
    fun toChecksumAddress(addressBytes: ByteArray): String {
        require(addressBytes.size == 20) { "address must be 20 bytes" }
        val hex = addressBytes.joinToString("") { "%02x".format(it) }
        val hashHex = Keccak.Digest256().let { d ->
            d.digest(hex.toByteArray(Charsets.US_ASCII)).joinToString("") { "%02x".format(it) }
        }
        val sb = StringBuilder("0x")
        for (i in hex.indices) {
            val c = hex[i]
            sb.append(if (c in 'a'..'f' && hashHex[i].digitToInt(16) >= 8) c.uppercaseChar() else c)
        }
        return sb.toString()
    }

    private fun uint32be(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    private fun base58CheckDecode(s: String): ByteArray {
        var num = BigInteger.ZERO
        for (c in s) {
            val digit = base58Alphabet.indexOf(c)
            require(digit >= 0) { "invalid base58 character" }
            num = num.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(digit.toLong()))
        }
        var bytes = num.toByteArray()
        if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes = bytes.copyOfRange(1, bytes.size)
        val leadingZeros = s.takeWhile { it == '1' }.length
        val full = ByteArray(leadingZeros) + bytes
        require(full.size > 4) { "base58check too short" }
        val payload = full.copyOfRange(0, full.size - 4)
        val checksum = full.copyOfRange(full.size - 4, full.size)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val expected = digest.digest(digest.digest(payload)).copyOfRange(0, 4)
        require(checksum.contentEquals(expected)) { "base58check checksum mismatch" }
        return payload
    }
}
