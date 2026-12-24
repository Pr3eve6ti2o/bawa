package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.Bech32
import wallet.core.jni.CoinType
import java.math.BigInteger
import java.security.MessageDigest

/**
 * R7 (UPSTREAM-DATA Batch 3): the five UTXO chains that generalise
 * the B24 Bitcoin pipeline — Bitcoin Cash, Litecoin, Dogecoin,
 * Dash and Zcash. Same mnemonic, same account indices, same
 * WalletCore signing; per-chain derivation paths, address
 * formats and keyless explorers.
 *
 * The derivation paths, SLIP-44 coin types and address formats
 * are the T1 data (chains/ImportedChainData.kt, taken from Upstream's MIT
 * core data in Batch 1) — this file is the wiring that makes
 * them usable, not a second copy of the data. The cross-check
 * test pins every field here against ImportedChainData.
 *
 * Address formats, all derived from the compressed public key's
 * HASH160 (the same hash the BTC track uses):
 * - LTC: BIP-84 native segwit, bech32 hrp "ltc" (same encoder
 *   as BTC, different human-readable part).
 * - BCH: BIP-44, CashAddr (P2PKH type, "bitcoincash:" prefix).
 *   The CashAddr codec below is an original implementation of
 *   the published CashAddr specification (5-bit conversion +
 *   polymod checksum); no Upstream code is involved.
 * - DOGE / DASH / ZEC: BIP-44, Base58Check P2PKH (version bytes
 *   0x1E / 0x4C / 0x1CB8). Zcash transparent addresses use a
 *   TWO-byte version prefix — the one place a single-byte
 *   assumption would silently build a wrong address.
 *
 * Explorer map (each probed live from the VM, 9 Dec 2026 —
 * see branches/IMPORTEDB3-utxo-chains.md for the full probe log):
 * - LTC: litecoinspace.org (mempool.space-team esplora — the
 *   same API shape as BtcService, different base URL).
 * - DOGE / DASH: BlockCypher public API (balance + UTXOs +
 *   fee + broadcast; no key).
 * - BCH: Blockchair public API (dashboards cover balance +
 *   UTXOs in one call; no key). NOTE: Blockchair
 *   temporarily blacklists IPs that burst it (HTTP 430, seen
 *   during probing) — the app makes one dashboards call per
 *   refresh, and a failed read is an unknown balance under
 *   the AUD-016 discipline, never a fabricated zero.
 * - ZEC: SoChain v3 (balance only — v3 dropped the unspent
 *   and broadcast endpoints). No live-verifiable UTXO or
 *   broadcast source exists for ZEC (Trezor Blockbook is
 *   Cloudflare-challenged from the VM, Blockchair is
 *   intermittently blacklisted, zcha.in answers Cloudflare
 *   520, zcashblockexplorer.com has a broken TLS cert,
 *   explorer.zcash.com is DNS-dead) — so ZEC's send path is
 *   DISABLED (sendEnabled = false) and recorded as BLOCKED
 *   in the branch file. Balance + receive still ship.
 *   RECHECK F2 (10 Dec 2026): Blockchair zcash dashboard +
 *   push probed live and the send wiring built behind the
 *   flag, but the signing probe proved WalletCore 4.8.4
 *   emits a v4 Sapling-branch (0x892f2085) transaction the
 *   NU7 network rejects ("bad-tx-v4-after-nu7", evidence in
 *   recheck/tour-fix2/f2-log.txt). Send stays disabled
 *   until a WalletCore build signs NU7-valid (v5+) txs;
 *   history reads ship (SoChain).
 *
 * Fees (live where a source exists):
 * - LTC: litecoinspace /v1/fees/recommended (economyFee).
 * - DOGE / DASH: BlockCypher medium_fee_per_kb / 1000.
 * - BCH: pinned 1 sat/vB — the network minimum relay fee;
 *   BCH blocks run empty, so 1 sat/vB confirms in the next
 *   block. No live fee endpoint exists for BCH (Blockchair
 *   publishes no per-byte fee, blockchain.info's BCH tip is
 *   ~1,600 blocks stale) — the pin is documented here rather
 *   than dressed up as a live read.
 *
 * History: unavailable on all five in this batch. The data
 * exists at the explorers (Blockchair dashboards returns
 * recent transactions; litecoinspace has /txs) but no UTXO
 * history reader exists in the app (HistoryService is
 * Blockscout-shaped) — building one is follow-up work, and
 * the Batch 2 precedent is to record the state honestly
 * rather than fake it.
 */
enum class UtxoAddressKind {
    /** Native segwit bech32 (LTC). */
    P2WPKH_BECH32,

    /** Legacy Base58Check P2PKH (DOGE, DASH, ZEC). */
    P2PKH_LEGACY,

    /** CashAddr P2PKH (BCH). */
    P2PKH_CASHADDR,
}

data class UtxoChain(
    /** The NonEvmUi kind string ("BCH", "LTC", ...). */
    val kind: String,
    val name: String,
    val symbol: String,
    val coin: CoinType,
    /** Derivation-path prefix with the account/address index
     *  as the trailing component, e.g. "m/84'/2'/0'/0". */
    val pathPrefix: String,
    val slip44: Int,
    val addressKind: UtxoAddressKind,
    /** Bech32 human-readable part (LTC only). */
    val bech32Hrp: String?,
    /** Base58Check version bytes (legacy chains). */
    val versionBytes: ByteArray?,
    val decimals: Int = 8,
    /** Binance spot pair for price + 24h change. */
    val binancePair: String,
    /** False where no live-verifiable broadcast endpoint
     *  exists: the send form explains itself and refuses. */
    val sendEnabled: Boolean,
    /** History availability (Batch 2 precedent: honest). */
    val historyAvailable: Boolean = false,
) {
    /** The full account-0 derivation path (the T1 form). */
    fun pathForAccount0(): String = "$pathPrefix/0"

    /** The derivation path for account/address [index]. */
    fun pathForIndex(index: Int): String = "$pathPrefix/$index"

    // Identity is the kind string: the data class's generated
    // equals would compare the versionBytes array by reference.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UtxoChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

object UtxoChains {

    val BITCOIN_CASH = UtxoChain(
        kind = "BCH", name = "Bitcoin Cash", symbol = "BCH",
        coin = CoinType.BITCOINCASH, pathPrefix = "m/44'/145'/0'/0",
        slip44 = 145, addressKind = UtxoAddressKind.P2PKH_CASHADDR,
        bech32Hrp = null, versionBytes = null,
        binancePair = "BCHUSDT", sendEnabled = true, historyAvailable = true,
    )
    val LITECOIN = UtxoChain(
        kind = "LTC", name = "Litecoin", symbol = "LTC",
        coin = CoinType.LITECOIN, pathPrefix = "m/84'/2'/0'/0",
        slip44 = 2, addressKind = UtxoAddressKind.P2WPKH_BECH32,
        bech32Hrp = "ltc", versionBytes = null,
        binancePair = "LTCUSDT", sendEnabled = true, historyAvailable = true,
    )
    val DOGECOIN = UtxoChain(
        kind = "DOGE", name = "Dogecoin", symbol = "DOGE",
        coin = CoinType.DOGECOIN, pathPrefix = "m/44'/3'/0'/0",
        slip44 = 3, addressKind = UtxoAddressKind.P2PKH_LEGACY,
        bech32Hrp = null, versionBytes = byteArrayOf(0x1e),
        binancePair = "DOGEUSDT", sendEnabled = true, historyAvailable = true,
    )
    val DASH = UtxoChain(
        kind = "DASH", name = "Dash", symbol = "DASH",
        coin = CoinType.DASH, pathPrefix = "m/44'/5'/0'/0",
        slip44 = 5, addressKind = UtxoAddressKind.P2PKH_LEGACY,
        bech32Hrp = null, versionBytes = byteArrayOf(0x4c),
        binancePair = "DASHUSDT", sendEnabled = true, historyAvailable = true,
    )
    val ZCASH = UtxoChain(
        kind = "ZEC", name = "Zcash", symbol = "ZEC",
        coin = CoinType.ZCASH, pathPrefix = "m/44'/133'/0'/0",
        slip44 = 133, addressKind = UtxoAddressKind.P2PKH_LEGACY,
        bech32Hrp = null, versionBytes = byteArrayOf(0x1c, 0xb8.toByte()),
        binancePair = "ZECUSDT", sendEnabled = false, historyAvailable = true,
    )

    /** The five R7 chains, in Upstream rank order. */
    val ALL: List<UtxoChain> = listOf(BITCOIN_CASH, LITECOIN, DOGECOIN, DASH, ZCASH)

    /**
     * The B24 Bitcoin chain, for the generalised signer and the
     * VM's utxoPrepare/utxoBroadcast — NOT an R7 chain and NOT
     * in [ALL] (its explorer is mempool.space esplora, its
     * wiring predates this batch and stays byte-identical).
     */
    val BTC = UtxoChain(
        kind = "BTC", name = "Bitcoin", symbol = "BTC",
        coin = CoinType.BITCOIN, pathPrefix = "m/84'/0'/0'/0",
        slip44 = 0, addressKind = UtxoAddressKind.P2WPKH_BECH32,
        bech32Hrp = "bc", versionBytes = null,
        binancePair = "BTCUSDT", sendEnabled = true,
    )

    fun byKind(kind: String): UtxoChain? = ALL.firstOrNull { it.kind == kind }

    /** AssetKeys chain-id sentinels (-1 BTC, -2 SOL, -3 SPL
     *  tiles are taken; the five new chains continue down). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "BCH" -> -4L
        "LTC" -> -5L
        "DOGE" -> -6L
        "DASH" -> -7L
        "ZEC" -> -8L
        else -> throw IllegalArgumentException("not an R7 UTXO kind: $kind")
    }

    /** The BCH fee pin (sat/vB) — see the file header. */
    const val BCH_FEE_SAT_PER_VB: Long = 1L

    /**
     * RECHECK F2: the ZEC fee pin (zatoshi/byte). Zcash's
     * ZIP-317 conventional fee is 5,000 zat per logical
     * action (a 1-in/2-out transparent send is 2 actions =
     * 10,000 zat); at ~250 bytes, 50 zat/B plans ~12,500
     * zat — above the conventional floor with headroom,
     * stated as a pin like BCH's rather than dressed as a
     * live fee read (Blockchair publishes no per-byte fee).
     */
    const val ZEC_FEE_ZAT_PER_BYTE: Long = 50L
}

/**
 * Base58Check encoding (version bytes + 20-byte HASH160 +
 * 4-byte double-SHA256 checksum). The decode side already
 * exists (nonevm Base58 + ScanRouting's checksum check); this
 * is the encode half, used for DOGE / DASH / ZEC addresses.
 */
object Base58Check {
    fun encode(versionBytes: ByteArray, payload20: ByteArray): String {
        require(payload20.size == 20) { "payload must be a 20-byte HASH160" }
        val data = versionBytes + payload20
        val digest = MessageDigest.getInstance("SHA-256")
        val checksum = digest.digest(digest.digest(data)).copyOfRange(0, 4)
        return Base58.encode(data + checksum)
    }

    /**
     * Validates a Base58Check address against one of the given
     * version-byte prefixes: decodes, checks length (version +
     * 20 + 4), the version prefix and the checksum. The checksum
     * is the same double-SHA256 the BTC track verifies in
     * ScanRouting — recomputed here, never assumed.
     */
    fun isValid(address: String, vararg versions: ByteArray): Boolean {
        val decoded = runCatching { Base58.decode(address.trim()) }.getOrNull() ?: return false
        val version = versions.firstOrNull { v ->
            decoded.size == v.size + 24 &&
                decoded.copyOfRange(0, v.size).contentEquals(v)
        } ?: return false
        val payload = decoded.copyOfRange(0, decoded.size - 4)
        val checksum = decoded.copyOfRange(decoded.size - 4, decoded.size)
        val digest = MessageDigest.getInstance("SHA-256")
        val expected = digest.digest(digest.digest(payload)).copyOfRange(0, 4)
        return checksum.contentEquals(expected)
    }
}

/**
 * CashAddr (BCH) codec — an original implementation of the
 * published CashAddr specification: the payload (version byte
 * + hash) is converted 8-bit → 5-bit, and the checksum is the
 * 40-bit polymod over the prefix expansion + payload + eight
 * zero groups, XOR 1. The test vectors are the independently
 * computed Python values (see branches/IMPORTEDB3-utxo-chains.md),
 * not copied from any implementation.
 *
 * Version byte: bits 7–3 are the type (0 = P2PKH, 1 = P2SH),
 * bits 2–0 are the hash-size code (0 = 160 bits / 20 bytes).
 * Only 20-byte hashes are supported — the wallet never builds
 * any other size.
 */
object CashAddr {
    const val PREFIX = "bitcoincash"
    private const val ALPHABET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
    private val GENERATORS = longArrayOf(
        0x98f2bc8e61L, 0x79b76d99e2L, 0xf33e5fb3c4L, 0xae2eabe2a8L, 0x1e4f43e470L,
    )

    /** Encodes a 20-byte HASH160 as a prefixed CashAddr P2PKH address. */
    fun encodeP2PKH(hash160: ByteArray): String {
        require(hash160.size == 20) { "CashAddr payload must be a 20-byte HASH160" }
        return encode(PREFIX, 0, hash160)
    }

    fun encode(prefix: String, type: Int, hash: ByteArray): String {
        require(type in 0..1) { "CashAddr type must be P2PKH (0) or P2SH (1)" }
        require(hash.size == 20) { "CashAddr payload must be a 20-byte HASH160" }
        val version = (type shl 3) or 0 // size code 0 = 20 bytes
        val payload = byteArrayOf(version.toByte()) + hash
        val prefixData = prefix.map { it.code and 31 } + 0
        val data5 = convertBits(payload, 8, 5, pad = true)
        // The checksum is the raw polymod over prefix + payload
        // + eight zero groups, XOR 1 (CashAddr spec §checksum).
        val checksum = polymod(prefixData + data5 + List(8) { 0 }) xor 1L
        val combined = data5 + (0 until 8).map { (checksum shr (5 * (7 - it))).toInt() and 31 }
        return "$prefix:" + combined.joinToString("") { ALPHABET[it].toString() }
    }

    /**
     * Decodes a CashAddr address (with or without the
     * "bitcoincash:" prefix) to its (type, hash160). Null when
     * the checksum fails, the prefix is wrong, the version byte
     * names a non-20-byte hash, or the payload is malformed —
     * never a partial decode.
     */
    fun decode(address: String): Pair<Int, ByteArray>? {
        val text = address.trim()
        val lower = text.lowercase()
        if (lower != text && text != text.uppercase()) return null // mixed case
        val (prefix, payload) = if (lower.contains(":")) {
            val parts = lower.split(":", limit = 2)
            if (parts.size != 2 || parts[0] != PREFIX) return null
            parts[0] to parts[1]
        } else {
            PREFIX to lower
        }
        if (payload.isEmpty() || payload.any { it !in ALPHABET }) return null
        val values = payload.map { ALPHABET.indexOf(it) }
        val prefixData = prefix.map { it.code and 31 } + 0
        // The verify constant is 1, not 0: the checksum was
        // built as polymod(prefix + payload + eight zeros)
        // XOR 1, so a valid address polymods to 1 (the
        // bech32 family constant — CashAddr shares it).
        if (polymod(prefixData + values) != 1L) return null
        val payload8 = convertBits(values.dropLast(8), 5, 8, pad = false) ?: return null
        if (payload8.size != 21) return null
        val version = payload8[0].toInt() and 0xff
        val type = version shr 3
        if (type !in 0..1) return null
        if (version and 0x07 != 0) return null // only 20-byte hashes
        return type to payload8.subList(1, 21).map { it.toByte() }.toByteArray()
    }

    private fun polymod(values: List<Int>): Long {
        var chk = 1L
        for (v in values) {
            val b = chk shr 35
            chk = ((chk and 0x07ffffffffL) shl 5) xor v.toLong()
            for (i in 0 until 5) {
                if ((b shr i) and 1L == 1L) chk = chk xor GENERATORS[i]
            }
        }
        return chk
    }

    /**
     * Bit-group conversion. When [pad] is false (decoding),
     * returns null on excess padding, non-zero padding bits, or
     * a leftover bit count that cannot be a complete byte —
     * the strictness the CashAddr spec requires.
     */
    private fun convertBits(data: List<Int>, fromBits: Int, toBits: Int, pad: Boolean): List<Int> {
        var acc = 0
        var bits = 0
        val out = mutableListOf<Int>()
        val maxv = (1 shl toBits) - 1
        for (value in data) {
            acc = (acc shl fromBits) or value
            bits += fromBits
            while (bits >= toBits) {
                bits -= toBits
                out.add((acc shr bits) and maxv)
            }
        }
        if (pad) {
            if (bits > 0) out.add((acc shl (toBits - bits)) and maxv)
        } else {
            if (bits >= fromBits) return emptyList()
            if (((acc shl (toBits - bits)) and maxv) != 0) return emptyList()
        }
        return out
    }

    private fun convertBits(data: ByteArray, fromBits: Int, toBits: Int, pad: Boolean): List<Int> =
        convertBits(data.map { it.toInt() and 0xff }, fromBits, toBits, pad)
}

/**
 * Per-chain recipient-address validation for the UTXO send
 * forms (pure, JVM-testable). Each chain accepts exactly the
 * address forms its own network produces — a DOGE address is
 * never a valid DASH recipient, and a BTC bc1q address is
 * never a valid LTC recipient (the hrp differs).
 *
 * Legacy forms are accepted where the network still produces
 * them (LTC "L…", BCH legacy "1…"/"3…"): a recipient's address
 * is theirs to choose, and refusing a valid legacy address
 * would strand a real payment. The planner signs the same
 * P2PKH/P2WPKH output either way — the address form is an
 * encoding of the same hash, not a different spend.
 */
object UtxoAddress {
    fun isValid(kind: String, address: String): Boolean {
        val chain = UtxoChains.byKind(kind) ?: return false
        return when (chain.addressKind) {
            UtxoAddressKind.P2WPKH_BECH32 -> isValidLitecoin(address)
            UtxoAddressKind.P2PKH_CASHADDR -> isValidBitcoinCash(address)
            UtxoAddressKind.P2PKH_LEGACY -> when (kind) {
                "DOGE" -> Base58Check.isValid(address, byteArrayOf(0x1e), byteArrayOf(0x16))
                "DASH" -> Base58Check.isValid(address, byteArrayOf(0x4c), byteArrayOf(0x10))
                "ZEC" -> Base58Check.isValid(
                    address,
                    byteArrayOf(0x1c, 0xb8.toByte()),
                    byteArrayOf(0x1c, 0xbd.toByte()),
                )
                else -> false
            }
        }
    }

    /** LTC: native-segwit bech32 ("ltc1q…") or legacy Base58Check
     *  P2PKH ("L…", version 0x30) / P2SH ("M…", version 0x32). */
    fun isValidLitecoin(address: String): Boolean {
        val a = address.trim()
        val lower = a.lowercase()
        if (lower.startsWith("ltc1")) {
            if (a != lower && a != a.uppercase()) return false
            if (!Bech32.isValidBech32(lower)) return false
            // Witness version 0 + 20-byte program: the payload
            // after "ltc1" is 39 chars (1 version char 'q' + 32
            // program chars + 6 checksum chars) for a P2WPKH
            // address — 43 chars in total.
            val data = lower.substring(4)
            return data.length == 39 && data[0] == 'q'
        }
        return Base58Check.isValid(a, byteArrayOf(0x30), byteArrayOf(0x32))
    }

    /** BCH: CashAddr (prefixed or bare, P2PKH or P2SH) or
     *  legacy Base58Check P2PKH ("1…", 0x00) / P2SH ("3…", 0x05). */
    fun isValidBitcoinCash(address: String): Boolean {
        val a = address.trim()
        if (a.lowercase().startsWith("bitcoincash:") || a.startsWith("q") || a.startsWith("p")) {
            // A CashAddr-shaped string that fails the checksum
            // is not silently a legacy address — it has no
            // legacy form, so it is simply invalid.
            return CashAddr.decode(a) != null
        }
        return Base58Check.isValid(a, byteArrayOf(0x00), byteArrayOf(0x05))
    }
}
