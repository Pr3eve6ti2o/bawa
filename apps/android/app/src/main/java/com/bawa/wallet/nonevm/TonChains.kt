package com.bawa.wallet.nonevm

import java.security.MessageDigest

/**
 * R2 (UPSTREAM-DATA Batch 4b): TON (The Open Network) as a
 * first-class non-EVM track beside nonevm/. Same mnemonic,
 * same account index, WalletCore signing; the T1 data
 * (chains/ImportedChainData.kt, taken from Upstream's MIT core data
 * in Batch 1) for the derivation path, address format and
 * decimals. The cross-check test pins every field here
 * against ImportedChainData.
 *
 * Derivation: SLIP-10 ed25519 at m/44'/607'/0' (the path is
 * hardened-only — ed25519 has no non-hardened derivation).
 * The address is the V4R2 wallet's state-init hash, encoded
 * user-friendly (base64url, EQ… bounceable / UQ…
 * non-bounceable). The app shows the UQ form (the form
 * wallet apps show for receiving); the EQ form is the same
 * hash with the bounceable flag, and both validate.
 *
 * The V4R2 wallet (docs.ton.org, the standard wallet
 * contract — the same one Tonkeeper and the @ton/ton SDK
 * use):
 * - code hash feb5ff6820e2ff0d9483e7e0d62c817d846789fb4ae580c878866d959dabd5c0
 *   (depth 7), a TON protocol constant, verified here by
 *   re-hashing the V4R2 code cell from its published BOC
 *   (see branches/IMPORTEDB4b-ton-tron.md and the independent
 *   Python BoC parser in ~/workspace/importedb4b-ton-code.py);
 * - wallet_id 0x29a9a317 (698983191), the V4R2 default;
 * - data cell: seqno(32) ‖ wallet_id(32) ‖ public_key(256)
 *   ‖ plugins (an empty dict = one 0 bit) = 321 bits, 41
 *   stored bytes (the last byte is the 0 bit + the cell
 *   completion tag 0x40);
 * - state-init cell: the StateInit struct header — five
 *   Maybe bits (split_depth 0, special 0, code 1, data 1,
 *   library 0) = 00110, stored as the byte 0x34, refs
 *   [code, data]. (An earlier revision hashed a 0-bit
 *   state-init cell — a different address no wallet
 *   recognises; the instrumented test caught it because
 *   WalletCore's signer addresses its messages to the
 *   5-bit form's hash, and the offline verifier reproduces
 *   it. The tonapi /v2/accounts read that seemed to confirm
 *   the 0-bit hash only echoed the queried address's own
 *   hash — it was never an independent check.)
 * The address is the state-init cell's hash (SHA-256 of
 * d1 ‖ d2 ‖ data ‖ ref-depths ‖ ref-hashes, per @ton/core's
 * getRepr — depths first, then hashes). The independent
 * Python vectors (~/workspace/importedb4b-vectors.py) compute
 * the same hash from the test mnemonic, WalletCore's own
 * signer produces the same state init (code hash + data
 * hash verified off-device), and tonapi.io reports the
 * corrected address as a wallet (is_wallet: true).
 *
 * Balances: toncenter v2 (getAddressBalance) primary,
 * tonapi.io v2/accounts fallback — both keyless public
 * endpoints, probed live from the VM on 9 Dec 2026 (see
 * [TonEndpoints]). No Upstream endpoint is used anywhere, and
 * no API key exists or is ever embedded.
 *
 * Fees: a transfer's fee is read live per message from
 * toncenter's estimateFee (the signed BOC is simulated
 * against the account's current state, so deployment cost
 * is included where the wallet is not yet deployed). When
 * that read fails, the prepare falls back to the
 * conservative documented pin [TON_FEE_FALLBACK_NANO] —
 * 0.05 TON, comfortably above a v4r2 transfer (~0.01 TON)
 * plus deployment (~0.01 TON) — and records the fallback
 * in the branch file. The fee is NOT part of the signed
 * message (it is deducted from the balance), so the
 * fallback can only over-require headroom, never
 * under-price the send.
 *
 * Send: signed via WalletCore's TON proto (V4R2, mode 3 =
 * pay-gas-separately + ignore-errors, the @ton/ton wallet
 * standard) and broadcast via toncenter's sendBocReturnHash
 * (fallback sendBoc). The test-mnemonic account holds no
 * funds, so a send can only be proven to the Batch 3
 * standard: the node rejects the well-formed signed
 * transaction, which proves the broadcast endpoint is live
 * and the transaction parsed. The signature is verified
 * independently in Python against the known public key
 * (see the branch file).
 *
 * History: unavailable in this batch. TonViewer serves
 * transaction lists, but no TON history reader exists in
 * the app (HistoryService is Blockscout-shaped) — building
 * one is follow-up work, and the Batch 2 precedent is to
 * record the state honestly rather than fake it.
 *
 * Confirmations: none in this batch. TON has no
 * height-based confirmation count the app can derive (no
 * block-height model is exposed by the endpoints used), so
 * tonConfirmations returns null — no line, never a guessed
 * figure (the PR-6 rule). The broadcast hash links to
 * TonViewer.
 *
 * Jettons: out of scope for this batch (native TON only).
 * A Jetton transfer is a different message (a Jetton
 * transfer cell inside the wallet message), and no Jetton
 * discovery or balance read exists here. Recorded as
 * follow-up in the branch file.
 */
object TonChains {

    /** The V4R2 wallet code hash (TON protocol constant). */
    const val V4R2_CODE_HASH_HEX =
        "feb5ff6820e2ff0d9483e7e0d62c817d846789fb4ae580c878866d959dabd5c0"

    /** The V4R2 wallet code cell depth. */
    const val V4R2_CODE_DEPTH: Int = 7

    /** The V4R2 default wallet_id. */
    const val V4R2_WALLET_ID: Long = 0x29a9a317L

    /** The send mode: pay gas separately + ignore errors. */
    const val SEND_MODE: Int = 3

    /** The fee fallback pin in nano-TON (0.05 TON — see header). */
    const val TON_FEE_FALLBACK_NANO: Long = 50_000_000L

    /** Seconds a signed TON message stays valid. */
    const val MESSAGE_TTL_SECONDS: Long = 60L

    val TON = TonChain(
        kind = "TON", name = "The Open Network", symbol = "TON",
        coin = wallet.core.jni.CoinType.TON,
        pathPrefix = "m/44'/607'/0'",
        slip44 = 607, decimals = 9,
        binancePair = "TONUSDT",
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: history reader built (NonEvmHistory)
    )

    fun byKind(kind: String): TonChain? = if (kind == "TON") TON else null

    fun isTonKind(kind: String): Boolean = kind == "TON"

    /** AssetKeys chain-id sentinel (BTC -1, SOL -2, SPL -3,
     *  R7 UTXO -4…-8, R1 Cosmos -9…-16 are taken; TON
     *  continues the run). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "TON" -> -17L
        else -> throw IllegalArgumentException("not an R2 TON kind: $kind")
    }
}

data class TonChain(
    /** The NonEvmUi kind string ("TON"). */
    val kind: String,
    val name: String,
    val symbol: String,
    /** The WalletCore coin type used for key derivation and signing. */
    val coin: wallet.core.jni.CoinType,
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

    // Identity is the kind string, as in CosmosChain.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TonChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

/**
 * The keyless public TON endpoints, one auditable place.
 * Every base URL was probed live from the VM on 9 Dec 2026
 * (full log in branches/IMPORTEDB4b-ton-tron.md): toncenter
 * answered getAddressBalance/getAddressInformation for the
 * test address and rejected a garbage BOC at sendBoc with
 * a deserialisation error (the endpoint validating, not
 * dead); tonapi answered /v2/accounts and /v2/wallet/seqno
 * for the same address. No Upstream endpoint is used anywhere,
 * and no API key exists or is ever embedded.
 */
object TonEndpoints {
    const val TONCENTER = "https://toncenter.com/api/v2"
    const val TONAPI = "https://tonapi.io/v2"

    /** Every TON base URL the services use — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(TONCENTER, TONAPI)
}

/**
 * TON user-friendly addresses + the V4R2 state-init hash.
 * Pure Kotlin (no Android APIs) so the JVM test pins the
 * vectors directly.
 *
 * The user-friendly form is 36 bytes, base64url, 48 chars:
 * flag ‖ workchain ‖ 32-byte hash ‖ CRC16-XMODEM (big-endian).
 * Flags: 0x11 bounceable, 0x51 non-bounceable (mainnet;
 * testnet adds 0x80). The app encodes non-bounceable (UQ…)
 * and accepts both forms plus the raw "0:hex" form as
 * recipients.
 *
 * The CRC is CRC-16/XMODEM (poly 0x1021, init 0x0000) —
 * verified against the tonutils-rs documented fixture
 * address UQCQqH256ZpSbHiVgQznxnScA0fc67PntxMZjQzAtFUsslON
 * (its tail bytes are the big-endian CRC 0x538d).
 */
object TonAddress {

    const val FLAG_BOUNCEABLE: Int = 0x11
    const val FLAG_NON_BOUNCEABLE: Int = 0x51

    private val CODE_HASH: ByteArray by lazy { hex(TonChains.V4R2_CODE_HASH_HEX) }

    /** The V4R2 data-cell hash for [pubkey32] (a 32-byte ed25519 public key). */
    fun dataCellHash(pubkey32: ByteArray): ByteArray {
        require(pubkey32.size == 32) { "TON public key must be 32 bytes" }
        // Data cell bits: seqno(32) = 0 ‖ wallet_id(32) ‖
        // pubkey(256) ‖ plugins (one 0 bit) = 321 bits. The
        // stored form is 41 bytes: the first 40 are the
        // 320 bits, the 41st is the 0 bit + the cell
        // completion tag (0x40). d2 = ceil(321/8) +
        // floor(321/8) = 41 + 40 = 0x51.
        val data = ByteArray(41)
        data[0] = 0; data[1] = 0; data[2] = 0; data[3] = 0 // seqno = 0
        val walletId = TonChains.V4R2_WALLET_ID.toInt()
        data[4] = (walletId ushr 24).toByte()
        data[5] = (walletId ushr 16).toByte()
        data[6] = (walletId ushr 8).toByte()
        data[7] = walletId.toByte()
        System.arraycopy(pubkey32, 0, data, 8, 32)
        data[40] = 0x40
        return cellHash(data, d2 = 0x51, refs = emptyList())
    }

    /** The V4R2 state-init hash for [pubkey32] — the address hash. */
    fun stateInitHash(pubkey32: ByteArray): ByteArray {
        val dataHash = dataCellHash(pubkey32)
        // State-init cell: the StateInit struct header — five
        // Maybe bits (split_depth 0, special 0, code 1, data 1,
        // library 0) = 00110, stored as the single byte 0x34
        // (the five bits + the cell completion tag) — refs
        // [code, data]. d1 = 2 (two refs), d2 = 1 (5 bits:
        // ceil(5/8) + floor(5/8)). The 0-bit form hashes to a
        // different address no wallet recognises: the
        // instrumented test caught it — WalletCore's signer
        // addresses its messages to this 5-bit form's hash,
        // and the independent Python verifier reproduces it
        // from the same header (see branches/IMPORTEDB4b-ton-tron.md).
        return cellHash(
            data = byteArrayOf(0x34), d2 = 1,
            refs = listOf(
                CODE_HASH to TonChains.V4R2_CODE_DEPTH,
                dataHash to 0,
            ),
            d1Override = 2,
        )
    }

    /** The user-friendly (UQ…) address for [pubkey32]. */
    fun encode(pubkey32: ByteArray, bounceable: Boolean = false): String =
        userFriendly(stateInitHash(pubkey32), bounceable)

    /** The user-friendly address for a 32-byte state-init hash. */
    fun userFriendly(hash32: ByteArray, bounceable: Boolean = false): String {
        require(hash32.size == 32) { "TON address hash must be 32 bytes" }
        val flag = if (bounceable) FLAG_BOUNCEABLE else FLAG_NON_BOUNCEABLE
        val payload = byteArrayOf(flag.toByte(), 0) + hash32
        val crc = crc16Xmodem(payload)
        val raw = payload + byteArrayOf((crc ushr 8).toByte(), crc.toByte())
        return base64UrlEncode(raw)
    }

    /** The (flag, workchain, hash) of a user-friendly address, or null. */
    fun decodeUserFriendly(address: String): Triple<Int, Int, ByteArray>? {
        val raw = runCatching { base64UrlDecode(address.trim()) }.getOrNull() ?: return null
        if (raw.size != 36) return null
        val crc = ((raw[34].toInt() and 0xff) shl 8) or (raw[35].toInt() and 0xff)
        if (crc16Xmodem(raw.copyOfRange(0, 34)) != crc) return null
        return Triple(raw[0].toInt() and 0xff, raw[1].toInt(), raw.copyOfRange(2, 34))
    }

    /**
     * The raw "workchain:hex" form of a user-friendly
     * address (what tonapi reports), or null.
     */
    fun toRaw(address: String): String? {
        val decoded = decodeUserFriendly(address) ?: return null
        return "${decoded.second}:${decoded.third.joinToString("") { "%02x".format(it) }}"
    }

    /** Whether [address] is a valid TON recipient: a UQ…/EQ… user-friendly address or a raw "0:hex" address. */
    fun isValid(address: String): Boolean {
        val text = address.trim()
        if (text.isEmpty()) return false
        if (decodeUserFriendly(text) != null) return true
        // Raw form: "0:" + 64 hex chars (workchain 0 only —
        // the wallet never sends to another workchain).
        if (text.startsWith("0:")) {
            val hexPart = text.removePrefix("0:")
            return hexPart.length == 64 && hexPart.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        }
        return false
    }

    /** Whether [address] is bounceable (EQ… form, or a raw address — raw defaults bounceable). */
    fun isBounceable(address: String): Boolean {
        val text = address.trim()
        val decoded = decodeUserFriendly(text) ?: return true
        return decoded.first == FLAG_BOUNCEABLE
    }

    /** CRC-16/XMODEM (poly 0x1021, init 0x0000). */
    fun crc16Xmodem(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xff) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xffff else (crc shl 1) and 0xffff
            }
        }
        return crc
    }

    /** A TON cell hash: SHA-256 of d1 ‖ d2 ‖ data ‖ ref depths ‖ ref hashes. */
    private fun cellHash(
        data: ByteArray,
        d2: Int,
        refs: List<Pair<ByteArray, Int>>,
        d1Override: Int? = null,
    ): ByteArray {
        val d1 = d1Override ?: refs.size
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(d1.toByte())
        digest.update(d2.toByte())
        digest.update(data)
        for ((_, depth) in refs) {
            digest.update((depth ushr 8).toByte())
            digest.update(depth.toByte())
        }
        for ((hash, _) in refs) digest.update(hash)
        return digest.digest()
    }

    private val B64URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** Base64url without padding (pure Kotlin — android.util.Base64 is unavailable to JVM tests). */
    fun base64UrlEncode(data: ByteArray): String {
        val out = StringBuilder()
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xff
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xff else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xff else 0
            out.append(B64URL_ALPHABET[b0 ushr 2])
            out.append(B64URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (i + 1 < data.size) out.append(B64URL_ALPHABET[((b1 and 0x0f) shl 2) or (b2 ushr 6)])
            if (i + 2 < data.size) out.append(B64URL_ALPHABET[b2 and 0x3f])
            i += 3
        }
        return out.toString()
    }

    /** Base64url decode (accepts unpadded input; throws on a bad character). */
    fun base64UrlDecode(text: String): ByteArray {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "empty base64url input" }
        val values = clean.map { c ->
            when (c) {
                in 'A'..'Z' -> c - 'A'
                in 'a'..'z' -> c - 'a' + 26
                in '0'..'9' -> c - '0' + 52
                '-' -> 62
                '_' -> 63
                else -> throw IllegalArgumentException("bad base64url character: $c")
            }
        }
        val out = mutableListOf<Byte>()
        var i = 0
        while (i + 1 < values.size) {
            val v0 = values[i]
            val v1 = values[i + 1]
            out.add(((v0 shl 2) or (v1 ushr 4)).toByte())
            if (i + 2 < values.size) {
                val v2 = values[i + 2]
                out.add((((v1 and 0x0f) shl 4) or (v2 ushr 2)).toByte())
                if (i + 3 < values.size) {
                    val v3 = values[i + 3]
                    out.add((((v2 and 0x03) shl 6) or v3).toByte())
                }
            }
            i += 4
        }
        return out.toByteArray()
    }

    fun hex(s: String): ByteArray {
        require(s.length % 2 == 0) { "hex must have an even length" }
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}
