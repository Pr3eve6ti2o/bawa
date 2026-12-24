package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.Bech32
import java.math.BigInteger
import java.security.MessageDigest
import org.bouncycastle.crypto.digests.Blake2bDigest
import org.bouncycastle.crypto.digests.SHA512tDigest
import wallet.core.jni.CoinType

/**
 * R6 (UPSTREAM-DATA Batch 4d): the six remaining singles —
 * XRP, Near, Stellar, Algorand, Polkadot, Cardano — as
 * first-class non-EVM tracks beside nonevm/. Same mnemonic,
 * same account index, WalletCore signing; the T1 data
 * (chains/ImportedChainData.kt, taken from Upstream's MIT core data
 * in Batch 1) for the derivation path, address format and
 * decimals. The cross-check test pins every field here
 * against ImportedChainData.
 *
 * Derivation (T1 pathForAccount rule — further accounts
 * move the account axis; ed25519 paths are hardened-only):
 *  XRP  m/44'/144'/0'/0/N      (secp256k1, BIP-44)
 *  NEAR m/44'/397'/N'          (ed25519, SLIP-10)
 *  XLM  m/44'/148'/N'          (ed25519, SLIP-10)
 *  ALGO m/44'/283'/N'/0'/0'    (ed25519, SLIP-10)
 *  DOT  m/44'/354'/N'/0'/0'    (ed25519, SLIP-10 —
 *       WalletCore's Polkadot derivation is ed25519,
 *       not sr25519; B4d reconciliation probe, 10 Dec)
 *  ADA  m/1852'/1815'/N'/0/0   (ed25519, BIP32-Ed25519;
 *       stake key at .../2/0)
 *
 * Addresses (each chain's own codec, implemented here in
 * original code and pinned by JVM tests against the
 * independent Python vectors in ~/workspace/importedb4d-vectors.py
 * and published spec vectors — see the branch file):
 *  XRP  Ripple-alphabet base58check, version 0x00, of the
 *       HASH160 of the compressed secp256k1 public key.
 *  NEAR implicit account = 64 lowercase hex of the ed25519
 *       public key (named accounts are validated, never
 *       derived — the wallet only ever derives implicit
 *       accounts from the mnemonic).
 *  XLM  StrKey: base32(0x30 || pubkey || CRC16-XModem
 *       little-endian), 56 chars, "G…".
 *  ALGO base32(pubkey || last4(SHA-512/256(pubkey))),
 *       58 chars.
 *  DOT  SS58, prefix 0 (Polkadot): base58(0x00 || pubkey
 *       || first2(Blake2b-512("SS58PRE" || 0x00 || pubkey))).
 *  ADA  CIP-19 base address: bech32("addr",
 *       0x01 || Blake2b-224(payment pubkey) ||
 *       Blake2b-224(stake pubkey)).
 *
 * Balances: keyless public endpoints, each probed live
 * from the VM on 9 Dec 2026 (see the per-family service
 * headers) — never an upstream endpoint, no API key anywhere.
 * Prices come from the existing Binance keyless path.
 *
 * Send: signed via WalletCore (see NonEvmSigner) and
 * broadcast only against a verified live endpoint. The
 * test-mnemonic accounts hold no spendable funds on any
 * of the six (XRP below reserve, NEAR ~1.4 with a
 * 100-NEAR proof amount, XLM unfunded, ALGO 0, DOT 0,
 * ADA 0), so every send is proven to the Batch 3
 * standard: the node rejects the well-formed signed
 * transaction, which proves the broadcast endpoint is
 * live and the transaction parsed. Each signature is
 * verified independently in Python against the known
 * public key (see importedb4d-verify-sigs.py).
 *
 * History: unavailable on all six in this batch. No
 * history reader exists in the app for any of these
 * networks (HistoryService is Blockscout-shaped) —
 * the Batch 2 precedent is to record the state
 * honestly rather than fake it.
 *
 * Native asset only per chain in this batch. No token
 * handling. Destination tags (XRP) and memos (Stellar)
 * are first-class form fields with warnings where the
 * recipient may require them; Cardano is UTXO-based
 * (the signer plans over Koios UTXOs); Polkadot runs
 * on Asset Hub, not the relay chain (the T1 networkId
 * is "Polkadot Asset Hub" and the explorer is
 * assethub-polkadot.subscan.io — the relay chain
 * carries no user DOT since the migration).
 */
object SinglesChains {

    val XRP = SinglesChain(
        kind = "XRP", name = "XRP", symbol = "XRP",
        coin = CoinType.XRP,
        pathPrefix = "m/44'/144'/0'/0/0",
        slip44 = 144, decimals = 6,
        binancePair = "XRPUSDT",
        sendEnabled = true,
    )

    val NEAR = SinglesChain(
        kind = "NEAR", name = "Near", symbol = "NEAR",
        coin = CoinType.NEAR,
        pathPrefix = "m/44'/397'/0'",
        slip44 = 397, decimals = 24,
        binancePair = "NEARUSDT",
        sendEnabled = true,
    )

    val XLM = SinglesChain(
        kind = "XLM", name = "Stellar", symbol = "XLM",
        coin = CoinType.STELLAR,
        pathPrefix = "m/44'/148'/0'",
        slip44 = 148, decimals = 7,
        binancePair = "XLMUSDT",
        sendEnabled = true,
    )

    val ALGO = SinglesChain(
        kind = "ALGO", name = "Algorand", symbol = "ALGO",
        coin = CoinType.ALGORAND,
        pathPrefix = "m/44'/283'/0'/0'/0'",
        slip44 = 283, decimals = 6,
        binancePair = "ALGOUSDT",
        sendEnabled = true,
    )

    val DOT = SinglesChain(
        kind = "DOT", name = "Polkadot", symbol = "DOT",
        coin = CoinType.POLKADOT,
        pathPrefix = "m/44'/354'/0'/0'/0'",
        slip44 = 354, decimals = 10,
        binancePair = "DOTUSDT",
        sendEnabled = true,
    )

    val ADA = SinglesChain(
        kind = "ADA", name = "Cardano", symbol = "ADA",
        coin = CoinType.CARDANO,
        pathPrefix = "m/1852'/1815'/0'/0/0",
        slip44 = 1815, decimals = 6,
        binancePair = "ADAUSDT",
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: history reader built (NonEvmHistory)
    )

    val ALL: List<SinglesChain> = listOf(XRP, NEAR, XLM, ALGO, DOT, ADA)

    fun byKind(kind: String): SinglesChain? = ALL.firstOrNull { it.kind == kind }

    fun isSinglesKind(kind: String): Boolean = byKind(kind) != null

    /** AssetKeys chain-id sentinel (BTC -1, SOL -2, SPL -3,
     *  R7 UTXO -4…-8, R1 Cosmos -9…-16, R2/R3 -17/-18,
     *  R4 Sui -19, R5 Aptos -20 are taken; R6 continues
     *  the run in the REGISTER.md order). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "XRP" -> -21L
        "NEAR" -> -22L
        "XLM" -> -23L
        "ALGO" -> -24L
        "DOT" -> -25L
        "ADA" -> -26L
        else -> throw IllegalArgumentException("not an R6 singles kind: $kind")
    }
}

data class SinglesChain(
    /** The NonEvmUi kind string ("XRP", "NEAR", …). */
    val kind: String,
    val name: String,
    val symbol: String,
    /** The WalletCore coin type used for key derivation and signing. */
    val coin: CoinType,
    /** The full account-0 derivation path (the T1 form). */
    val pathPrefix: String,
    val slip44: Int,
    val decimals: Int,
    /** Binance spot pair for price + 24h change. */
    val binancePair: String,
    /** False where no live-verifiable broadcast endpoint
     *  exists: the send form explains itself and refuses. */
    val sendEnabled: Boolean,
    /** History availability (Batch 2 precedent: honest). */
    val historyAvailable: Boolean = false,
) {
    /** The full account-0 derivation path (the T1 form). */
    fun pathForAccount0(): String = pathPrefix

    // Identity is the kind string, as in SuiChain.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SinglesChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

/**
 * Fee / reserve pins for the six singles. A pin is a
 * floor or a protocol constant, never a guessed exact
 * figure: live fees are read from the node at prepare
 * time and the pin is the floor the review shows when
 * the live read is lower (XRP open_ledger_fee, Stellar
 * last_ledger_base_fee, Algorand min-fee, NEAR gas price
 * × the transfer gas cap, Cardano the WalletCore plan,
 * Polkadot payment_queryInfo on the signed extrinsic).
 */
object SinglesFees {
    /** XRP account reserve: 1 XRP = 1,000,000 drops. A
     *  send from an account below the reserve cannot
     *  execute — the balance gate fails closed. */
    const val XRP_RESERVE_DROPS: Long = 1_000_000L
    /** XRP fee floor: 12 drops (the network minimum is
     *  10; the floor keeps a send above it even if the
     *  live open_ledger_fee read is stale-low). */
    const val XRP_MIN_FEE_DROPS: Long = 12L
    /** A destination tag is a uint32. */
    const val XRP_MAX_DESTINATION_TAG: Long = 4_294_967_295L

    /** NEAR transfer gas cap: 10^12 gas units. A plain
     *  transfer costs ~4.7×10^11; the cap is the
     *  Cosmos fee-pin precedent (a known up-front cap,
     *  never a guessed exact figure). */
    const val NEAR_GAS_FOR_TRANSFER: Long = 1_000_000_000_000L

    /** Stellar base reserve: 1 XLM = 10,000,000 stroops.
     *  A new account needs at least this as its starting
     *  balance (create-account op). */
    const val XLM_MIN_BALANCE_STROOPS: Long = 1_000_000L
    /** Stellar fee floor: 100 stroops (the network base
     *  fee at probe time; the live last_ledger_base_fee
     *  is read at prepare time). */
    const val XLM_MIN_FEE_STROOPS: Long = 100L

    /** Algorand minimum fee: 1000 microAlgos (the
     *  network min-fee at probe time). */
    const val ALGO_MIN_FEE_MICRO: Long = 1_000L
    /** Algorand minimum balance: 100,000 microAlgos.
     *  A send to an absent account must carry at least
     *  this much or the node rejects it. */
    const val ALGO_MIN_BALANCE_MICRO: Long = 100_000L

    /** Polkadot Asset Hub existential deposit: 0.1 DOT
     *  = 10^9 plancks. A transfer to a zero-balance
     *  account below this is reaped by the node — the
     *  prepare gate refuses it. */
    val DOT_EXISTENTIAL_DEPOSIT: BigInteger = BigInteger.valueOf(1_000_000_000L)

    /** Cardano minimum UTXO: 1,000,000 lovelace (1 ADA).
     *  The WalletCore plan enforces the protocol
     *  min-UTXO; this is the form-level floor. */
    const val ADA_MIN_UTXO_LOVELACE: Long = 1_000_000L
}

/** Shared hash helpers for the singles codecs (BouncyCastle Blake2b + SHA-512/256, JDK SHA-256/512). */
object SinglesHash {
    fun blake2b(data: ByteArray, digestSizeBits: Int): ByteArray {
        val digest = Blake2bDigest(digestSizeBits)
        digest.update(data, 0, data.size)
        return ByteArray(digest.digestSize).also { digest.doFinal(it, 0) }
    }

    fun blake2b256(data: ByteArray): ByteArray = blake2b(data, 256)

    fun blake2b512(data: ByteArray): ByteArray = blake2b(data, 512)

    fun blake2b224(data: ByteArray): ByteArray = blake2b(data, 224)

    fun blake2b128(data: ByteArray): ByteArray = blake2b(data, 128)

    fun sha512Half(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data).copyOfRange(0, 32)

    /**
     * SHA-512/256 via BouncyCastle's SHA512tDigest — the
     * JDK provider name "SHA-512/256" is NOT available on
     * Android (NoSuchAlgorithmException at runtime; found
     * by the B4d instrumented run), so the JDK call is
     * never used here. Algorand address checksums and
     * Algorand txids depend on this.
     */
    fun sha512256(data: ByteArray): ByteArray {
        val digest = SHA512tDigest(256)
        digest.update(data, 0, data.size)
        return ByteArray(digest.digestSize).also { digest.doFinal(it, 0) }
    }

    fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.removePrefix("0x")
        require(clean.length % 2 == 0) { "hex must have an even length" }
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }
}

/** RFC 4648 base32 without padding (Stellar StrKey, Algorand). */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder()
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                bitsLeft -= 5
                out.append(ALPHABET[(buffer shr bitsLeft) and 31])
            }
        }
        if (bitsLeft > 0) out.append(ALPHABET[(buffer shl (5 - bitsLeft)) and 31])
        return out.toString()
    }

    /** Returns null on any character outside the alphabet. */
    fun decode(text: String): ByteArray? {
        val out = ArrayList<Byte>()
        var buffer = 0
        var bitsLeft = 0
        for (c in text) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) return null
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer shr bitsLeft) and 0xff).toByte())
            }
        }
        // A valid encoding leaves fewer than 5 leftover
        // bits, all zero — a non-zero tail is a malformed
        // string, never silently discarded data.
        if (bitsLeft >= 5) return null
        if (bitsLeft > 0 && (buffer and ((1 shl bitsLeft) - 1)) != 0) return null
        return out.toByteArray()
    }
}

/** XRP's Ripple-alphabet base58check. The Ripple alphabet
 *  differs from Bitcoin's — using the Bitcoin alphabet
 *  produces addresses starting with "1" no XRP wallet
 *  recognises (caught by the JVM vector test). */
object XrpAddress {
    const val ALPHABET = "rpshnaf39wBUDNEGHJKLM4PQRST7VWXYZ2bcdeCg65jkm8oFqi1tuvAxyz"
    private const val VERSION_ACCOUNT_ID: Byte = 0x00

    fun encode(hash160: ByteArray): String {
        require(hash160.size == 20) { "XRP account ID must be 20 bytes" }
        val payload = byteArrayOf(VERSION_ACCOUNT_ID) + hash160
        val checksum = SinglesHash.sha256(SinglesHash.sha256(payload)).copyOfRange(0, 4)
        return encodeBase58(payload + checksum)
    }

    /** Decodes to the 20-byte account ID, or null when the
     *  checksum, version or length is wrong. */
    fun decode(address: String): ByteArray? {
        val bytes = decodeBase58(address) ?: return null
        if (bytes.size != 25) return null
        if (bytes[0] != VERSION_ACCOUNT_ID) return null
        val checksum = SinglesHash.sha256(SinglesHash.sha256(bytes.copyOfRange(0, 21))).copyOfRange(0, 4)
        if (!checksum.contentEquals(bytes.copyOfRange(21, 25))) return null
        return bytes.copyOfRange(1, 21)
    }

    fun isValid(address: String): Boolean = decode(address) != null

    private fun encodeBase58(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val leadingZeros = bytes.takeWhile { it == 0.toByte() }.size
        var num = BigInteger(1, bytes)
        val base = BigInteger.valueOf(58)
        val out = StringBuilder()
        while (num > BigInteger.ZERO) {
            val (quotient, remainder) = num.divideAndRemainder(base)
            out.append(ALPHABET[remainder.toInt()])
            num = quotient
        }
        repeat(leadingZeros) { out.append(ALPHABET[0]) }
        return out.reverse().toString()
    }

    private fun decodeBase58(text: String): ByteArray? {
        if (text.isEmpty()) return ByteArray(0)
        var num = BigInteger.ZERO
        val base = BigInteger.valueOf(58)
        for (c in text) {
            val digit = ALPHABET.indexOf(c)
            if (digit < 0) return null
            num = num.multiply(base).add(BigInteger.valueOf(digit.toLong()))
        }
        val leadingZeros = text.takeWhile { it == ALPHABET[0] }.length
        val body = if (num == BigInteger.ZERO) {
            ByteArray(0)
        } else {
            val raw = num.toByteArray()
            if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
        }
        return ByteArray(leadingZeros) + body
    }
}

/** NEAR accounts. The wallet derives implicit accounts
 *  only: the address IS the 64 lowercase hex of the
 *  ed25519 public key. Named accounts (alice.near) are
 *  validated for the recipient field but never derived
 *  — a named account the user does not control cannot be
 *  produced from the mnemonic, and accepting one as a
 *  destination is exactly what the form is for. */
object NearAddress {
    fun encode(pubkey32: ByteArray): String {
        require(pubkey32.size == 32) { "NEAR public key must be 32 bytes" }
        return SinglesHash.hex(pubkey32)
    }

    /** Whether [address] is a valid NEAR recipient: a
     *  64-hex implicit account, or a named account
     *  (2–64 chars, [a-z0-9._-], no leading/trailing or
     *  doubled separators, per the NEAR account-ID
     *  rules). */
    fun isValid(address: String): Boolean {
        val text = address.trim()
        if (text.isEmpty()) return false
        if (text.length == 64 && text.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return true
        if (text.length !in 2..64) return false
        if (!text.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' }) return false
        if (text.first() in "._-" || text.last() in "._-") return false
        var previousSeparator = false
        for (c in text) {
            val separator = c in "._-"
            if (separator && previousSeparator) return false
            previousSeparator = separator
        }
        return true
    }
}

/** Stellar StrKey (SEP-0023): base32(0x30 || pubkey ||
 *  CRC16-XModem little-endian), 56 chars, "G…". The
 *  version byte is 6 << 3 = 0x30. */
object StellarAddress {
    private const val VERSION_BYTE: Byte = 0x30

    fun encode(pubkey32: ByteArray): String {
        require(pubkey32.size == 32) { "Stellar public key must be 32 bytes" }
        val payload = byteArrayOf(VERSION_BYTE) + pubkey32
        val crc = TonAddress.crc16Xmodem(payload)
        val full = payload + byteArrayOf((crc and 0xff).toByte(), ((crc shr 8) and 0xff).toByte())
        return Base32.encode(full)
    }

    /** Decodes to the 32-byte public key, or null when the
     *  checksum, version or length is wrong. */
    fun decode(address: String): ByteArray? {
        val bytes = Base32.decode(address.trim()) ?: return null
        if (bytes.size != 35) return null
        if (bytes[0] != VERSION_BYTE) return null
        val payload = bytes.copyOfRange(0, 33)
        val crc = TonAddress.crc16Xmodem(payload)
        val expected = byteArrayOf((crc and 0xff).toByte(), ((crc shr 8) and 0xff).toByte())
        if (!expected.contentEquals(bytes.copyOfRange(33, 35))) return null
        return bytes.copyOfRange(1, 33)
    }

    fun isValid(address: String): Boolean = decode(address) != null
}

/** Algorand addresses: base32(pubkey || last4(
 *  SHA-512/256(pubkey))), 58 chars. The checksum is the
 *  last four bytes of the SHA-512/256 digest — not a
 *  truncated SHA-256, and not the first four bytes. */
object AlgorandAddress {
    fun encode(pubkey32: ByteArray): String {
        require(pubkey32.size == 32) { "Algorand public key must be 32 bytes" }
        val checksum = SinglesHash.sha512256(pubkey32).copyOfRange(28, 32)
        return Base32.encode(pubkey32 + checksum)
    }

    /** Decodes to the 32-byte public key, or null when the
     *  checksum or length is wrong. */
    fun decode(address: String): ByteArray? {
        val bytes = Base32.decode(address.trim()) ?: return null
        if (bytes.size != 36) return null
        val pubkey = bytes.copyOfRange(0, 32)
        val checksum = SinglesHash.sha512256(pubkey).copyOfRange(28, 32)
        if (!checksum.contentEquals(bytes.copyOfRange(32, 36))) return null
        return pubkey
    }

    fun isValid(address: String): Boolean = decode(address) != null
}

/** SS58 addresses (Polkadot, prefix 0). The checksum is
 *  the first two bytes of Blake2b-512("SS58PRE" ||
 *  payload) — the "SS58PRE" domain separator is part of
 *  the hash, not a prefix of the encoded string. Only
 *  the single-byte prefix form (prefix < 64) is
 *  implemented: the wallet only ever emits prefix 0. */
object Ss58Address {
    const val POLKADOT_PREFIX: Int = 0
    private const val PREFIX_DOMAIN: String = "SS58PRE"

    fun encode(prefix: Int, pubkey32: ByteArray): String {
        require(prefix in 0..63) { "only single-byte SS58 prefixes are supported" }
        require(pubkey32.size == 32) { "SS58 public key must be 32 bytes" }
        val payload = byteArrayOf(prefix.toByte()) + pubkey32
        val checksum = SinglesHash.blake2b512(PREFIX_DOMAIN.toByteArray(Charsets.UTF_8) + payload)
            .copyOfRange(0, 2)
        return Base58.encode(payload + checksum)
    }

    /** Decodes to (prefix, 32-byte public key), or null
     *  when the checksum, prefix form or length is wrong. */
    fun decode(address: String): Pair<Int, ByteArray>? {
        val bytes = runCatching { Base58.decode(address.trim()) }.getOrNull() ?: return null
        if (bytes.size != 35) return null
        val prefix = bytes[0].toInt() and 0xff
        if (prefix !in 0..63) return null
        val payload = bytes.copyOfRange(0, 33)
        val checksum = SinglesHash.blake2b512(PREFIX_DOMAIN.toByteArray(Charsets.UTF_8) + payload)
            .copyOfRange(0, 2)
        if (!checksum.contentEquals(bytes.copyOfRange(33, 35))) return null
        return prefix to bytes.copyOfRange(1, 33)
    }

    fun isValidPolkadot(address: String): Boolean {
        val decoded = decode(address) ?: return false
        return decoded.first == POLKADOT_PREFIX
    }
}

/** Cardano addresses (CIP-19). Base address: header
 *  0x01 || payment key hash (Blake2b-224 of the payment
 *  public key) || stake key hash (Blake2b-224 of the
 *  stake public key), bech32 "addr". Enterprise address
 *  (no stake key): header 0x61 || payment key hash.
 *  Both are accepted as recipients; the wallet only
 *  ever emits base addresses. */
object CardanoAddress {
    private const val HEADER_BASE: Byte = 0x01
    private const val HEADER_ENTERPRISE: Byte = 0x61

    fun encodeBase(paymentPubkey32: ByteArray, stakePubkey32: ByteArray): String {
        require(paymentPubkey32.size == 32) { "Cardano payment key must be 32 bytes" }
        require(stakePubkey32.size == 32) { "Cardano stake key must be 32 bytes" }
        val payload = byteArrayOf(HEADER_BASE) +
            SinglesHash.blake2b224(paymentPubkey32) +
            SinglesHash.blake2b224(stakePubkey32)
        return Bech32.encodePayload("addr", payload)
    }

    fun encodeEnterprise(paymentPubkey32: ByteArray): String {
        require(paymentPubkey32.size == 32) { "Cardano payment key must be 32 bytes" }
        val payload = byteArrayOf(HEADER_ENTERPRISE) + SinglesHash.blake2b224(paymentPubkey32)
        return Bech32.encodePayload("addr", payload)
    }

    /** Decodes to (header, payment key hash, stake key
     *  hash or null), or null when the checksum, hrp,
     *  header or length is wrong. The maxLength 128 is
     *  the CIP-19 bound: a base address is 103 chars, and
     *  the longest CIP-19 form (a pointer address) stays
     *  below 128 — the BIP-173 90-char bound is a Bitcoin
     *  segwit rule, not a Cardano one. */
    fun decode(address: String): Triple<Byte, ByteArray, ByteArray?>? {
        val (hrp, payload) = Bech32.decodeBech32(address.trim(), maxLength = 128) ?: return null
        if (hrp != "addr") return null
        return when {
            payload.size == 57 && payload[0] == HEADER_BASE ->
                Triple(payload[0], payload.copyOfRange(1, 29), payload.copyOfRange(29, 57))
            payload.size == 29 && payload[0] == HEADER_ENTERPRISE ->
                Triple(payload[0], payload.copyOfRange(1, 29), null)
            else -> null
        }
    }

    fun isValid(address: String): Boolean = decode(address) != null
}
