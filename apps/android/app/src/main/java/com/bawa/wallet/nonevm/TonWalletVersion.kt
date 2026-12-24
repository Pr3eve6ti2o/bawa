package com.bawa.wallet.nonevm

import java.security.MessageDigest

/**
 * OP-TON-V5: TON wallet-contract version as an explicit
 * derivation option. V4R2 stays the shipped default
 * (TonAddress / KeyEngine.tonAddress are unchanged); V5R1
 * is an additional address for the SAME ed25519 key at the
 * same derivation path — choosing it is a UI/account
 * decision this file deliberately does not make.
 *
 * WalletCore 4.8.4 support is real, not assumed: its proto
 * JAR's TheOpenNetwork.WalletVersion enum carries
 * WALLET_V5_R1 beside WALLET_V4_R2 (javap on
 * wallet-core-proto-4.8.4.jar, 11 Dec 2026), and
 * TonWalletSigner passes it through SigningInput.
 *
 * V5R1 constants (TON protocol constants, docs.ton.org
 * Wallet V5 / wallets-history):
 * - code hash 20834b7b…b72f, code-cell depth 6
 *   (ton-blockchain/ton benchmark contracts table);
 * - mainnet wallet_id 0x7FFFFF11 (network_global_id -239
 *   XOR the client context wc=0/version=0/counter=0);
 * - data cell: is_signature_allowed(1 bit = 1) ‖
 *   seqno(32 = 0) ‖ wallet_id(32) ‖ public_key(256) ‖
 *   extensions dict (empty = one 0 bit) = 322 bits.
 * The derivation is pinned by the tonutils-rs fixture
 * (pubkey 97f33453… → data hash 2810077a…, state-init
 * hash b3806b48…, UQCzgGtI…) in TonSuiGapTest — the same
 * fixture whose V4R2 half already pins TonAddress.
 */
enum class TonWalletVersion {
    V4R2,
    V5R1,
}

object TonWalletDerivation {

    const val V5R1_CODE_HASH_HEX =
        "20834b7b72b112147e1b2fb457b84e74d1a30f04f737d4f62a668e9552d2b72f"
    const val V5R1_CODE_DEPTH: Int = 6
    const val V5R1_WALLET_ID: Long = 0x7FFFFF11L

    fun codeHashHex(version: TonWalletVersion): String = when (version) {
        TonWalletVersion.V4R2 -> TonChains.V4R2_CODE_HASH_HEX
        TonWalletVersion.V5R1 -> V5R1_CODE_HASH_HEX
    }

    fun codeDepth(version: TonWalletVersion): Int = when (version) {
        TonWalletVersion.V4R2 -> TonChains.V4R2_CODE_DEPTH
        TonWalletVersion.V5R1 -> V5R1_CODE_DEPTH
    }

    /** Initial (seqno-0) data-cell hash for [version]. */
    fun dataCellHash(version: TonWalletVersion, pubkey32: ByteArray): ByteArray {
        require(pubkey32.size == 32) { "TON public key must be 32 bytes" }
        return when (version) {
            TonWalletVersion.V4R2 -> TonAddress.dataCellHash(pubkey32)
            TonWalletVersion.V5R1 -> v5DataCellHash(pubkey32)
        }
    }

    /** State-init hash (= address hash) for [version]. */
    fun stateInitHash(version: TonWalletVersion, pubkey32: ByteArray): ByteArray {
        require(pubkey32.size == 32) { "TON public key must be 32 bytes" }
        if (version == TonWalletVersion.V4R2) return TonAddress.stateInitHash(pubkey32)
        // Same 5-bit StateInit header as V4R2 (00110 → 0x34),
        // refs [code, data]; only the code hash/depth and the
        // data cell differ.
        return cellHash(
            data = byteArrayOf(0x34), d2 = 1,
            refs = listOf(
                TonAddress.hex(V5R1_CODE_HASH_HEX) to V5R1_CODE_DEPTH,
                v5DataCellHash(pubkey32) to 0,
            ),
        )
    }

    /** User-friendly address for [version] (UQ… unless [bounceable]). */
    fun encode(
        version: TonWalletVersion,
        pubkey32: ByteArray,
        bounceable: Boolean = false,
    ): String = TonAddress.userFriendly(stateInitHash(version, pubkey32), bounceable)

    private fun v5DataCellHash(pubkey32: ByteArray): ByteArray {
        // 322 bits: 1 ‖ seqno(32)=0 ‖ wallet_id(32) ‖
        // pubkey(256) ‖ empty extensions dict (0 bit).
        // Stored form is 41 bytes; d2 = ceil(322/8) +
        // floor(322/8) = 41 + 40 = 81.
        val bits = BooleanArray(322)
        bits[0] = true // is_signature_allowed
        val walletId = V5R1_WALLET_ID.toInt()
        for (i in 0 until 32) {
            bits[33 + i] = (walletId ushr (31 - i)) and 1 == 1
        }
        for (i in 0 until 256) {
            bits[65 + i] = (pubkey32[i / 8].toInt() ushr (7 - i % 8)) and 1 == 1
        }
        // bits[321] stays false: empty extensions dict.
        val data = ByteArray(41)
        for (i in bits.indices) {
            if (bits[i]) data[i / 8] = (data[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
        }
        // Cell completion tag after the last data bit.
        data[40] = (data[40].toInt() or (1 shl (7 - 322 % 8))).toByte()
        return cellHash(data = data, d2 = 81, refs = emptyList())
    }

    private fun cellHash(
        data: ByteArray,
        d2: Int,
        refs: List<Pair<ByteArray, Int>>,
    ): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(refs.size.toByte())
        digest.update(d2.toByte())
        digest.update(data)
        for ((_, depth) in refs) {
            digest.update((depth ushr 8).toByte())
            digest.update(depth.toByte())
        }
        for ((hash, _) in refs) digest.update(hash)
        return digest.digest()
    }
}
