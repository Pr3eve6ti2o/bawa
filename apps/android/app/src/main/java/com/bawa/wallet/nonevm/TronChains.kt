package com.bawa.wallet.nonevm

import java.math.BigInteger

/**
 * R3 (UPSTREAM-DATA Batch 4b): Tron as a first-class non-EVM
 * track beside nonevm/. Same mnemonic, same account index,
 * WalletCore signing; the T1 data (chains/ImportedChainData.kt,
 * taken from Upstream's MIT core data in Batch 1) for the
 * derivation path, address format and decimals. The
 * cross-check test pins every field here against
 * ImportedChainData.
 *
 * Derivation: BIP-44 secp256k1 at m/44'/195'/0'/0/0. The
 * address is the Ethereum address (last 20 bytes of
 * keccak256 of the uncompressed public key) with the 0x41
 * version byte, Base58Check-encoded — the "T…" form. The
 * same key as the EVM test account 0xF278…1cdb, as the
 * shared key requires (the hex form 4133891d… is confirmed
 * live: TronGrid reports exactly that hex for the test
 * address TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS).
 *
 * The resource model (developers.tron.network, "Paying for
 * resources", and the live chain parameters read at
 * prepare time — see [TronService]):
 * - Bandwidth pays for the transaction's bytes: the size
 *   of the signed transaction plus a fixed 64 units for
 *   its result. A standard TRX transfer is ~265-270 units.
 * - Payment order, and each method must cover the WHOLE
 *   transaction on its own (no combining): (1) staked /
 *   delegated bandwidth, (2) the free allowance, 600 units
 *   per account per day, (3) burn TRX at getTransactionFee
 *   (1,000 sun per unit, 0.001 TRX).
 * - A transfer to an address that has never been used
 *   creates the account: +1 TRX
 *   (getCreateNewAccountFeeInSystemContract), and free
 *   bandwidth cannot be used for it — the bandwidth is paid
 *   from staked bandwidth, or 0.1 TRX
 *   (getCreateAccountFee) is burned instead.
 * The fee the review shows is computed from the actual
 * signed transaction's size, the sender's live resource
 * reads and the live chain parameters (with the documented
 * values as fallback when the parameters read fails — see
 * [TronFees]). A plain TRX transfer uses no energy at all
 * (energy is for smart-contract execution only), so no
 * energy term enters the fee.
 *
 * Balances: Trongrid v1 accounts primary, TronScan
 * api/account fallback; resources and chain parameters
 * from TronStack (TronGrid fallback); the tip block from
 * TronStack getnowblock (TronGrid fallback). All keyless
 * public endpoints, each probed live from the VM on
 * 9 Dec 2026 (see [TronEndpoints] and
 * branches/IMPORTEDB4b-ton-tron.md). No Upstream endpoint is used
 * anywhere, and no API key exists or is ever embedded.
 *
 * Send: the transaction is built from the live tip block
 * (ref_block_bytes = the block number's low 2 bytes,
 * ref_block_hash = the block ID's bytes 8..16), signed via
 * WalletCore's Tron proto, and broadcast via the full-node
 * HTTP API's broadcasttransaction. The test-mnemonic
 * account holds 0 TRX and its free bandwidth (259 units
 * remaining at probe time) does not cover a ~268-unit
 * transfer, so a send can only be proven to the Batch 3
 * standard: the node rejects the well-formed signed
 * transaction with an insufficient-balance error, which
 * proves the broadcast endpoint is live and the
 * transaction parsed. The signature is verified
 * independently in Python against the known public key
 * (see the branch file).
 *
 * History: unavailable in this batch. TronScan serves
 * transaction lists, but no Tron history reader exists in
 * the app (HistoryService is Blockscout-shaped) — building
 * one is follow-up work, and the Batch 2 precedent is to
 * record the state honestly rather than fake it.
 *
 * Confirmations: tip block number minus the
 * transaction's block number plus one, from
 * gettransactioninfobyid + getnowblock. Null whenever the
 * count cannot be derived (the PR-6 rule).
 */
object TronChains {

    /** The Tron address version byte (Base58Check). */
    const val ADDRESS_VERSION: Byte = 0x41

    /** The transaction's lifetime after the tip block's timestamp. */
    const val TX_EXPIRATION_MS: Long = 60_000L

    val TRON = TronChain(
        kind = "TRX", name = "TRON", symbol = "TRX",
        coin = wallet.core.jni.CoinType.TRON,
        pathPrefix = "m/44'/195'/0'/0",
        slip44 = 195, decimals = 6,
        binancePair = "TRXUSDT",
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: history reader built (NonEvmHistory)
    )

    fun byKind(kind: String): TronChain? = if (kind == "TRX") TRON else null

    fun isTronKind(kind: String): Boolean = kind == "TRX"

    /** AssetKeys chain-id sentinel (BTC -1, SOL -2, SPL -3,
     *  R7 UTXO -4…-8, R1 Cosmos -9…-16, TON -17 are taken;
     *  TRON continues the run). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "TRX" -> -18L
        else -> throw IllegalArgumentException("not an R3 Tron kind: $kind")
    }
}

data class TronChain(
    /** The NonEvmUi kind string ("TRX"). */
    val kind: String,
    val name: String,
    val symbol: String,
    /** The WalletCore coin type used for key derivation and signing. */
    val coin: wallet.core.jni.CoinType,
    /** Derivation-path prefix with the account/address index
     *  as the trailing component, e.g. "m/44'/195'/0'/0". */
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
    fun pathForAccount0(): String = "$pathPrefix/0"

    /** The derivation path for account/address [index]. */
    fun pathForIndex(index: Int): String = "$pathPrefix/$index"

    // Identity is the kind string, as in CosmosChain.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TronChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

/**
 * The keyless public Tron endpoints, one auditable place.
 * Every base URL was probed live from the VM on 9 Dec 2026
 * (full log in branches/IMPORTEDB4b-ton-tron.md): TronStack
 * answered getnowblock (block 88,711,243), getaccount and
 * getaccountresource for the test address, and
 * getchainparameters with the documented rates; TronScan
 * answered /api/account for the same address (balance "0",
 * 37 outgoing transactions); Trongrid answered
 * /v1/accounts (the account hex 4133891d…, free_net_usage
 * 345) but rate-limited one getnowblock call ("request
 * credit rate exceeded … suspended for 5 s") — it is the
 * fallback for the block read, never the primary. No Upstream
 * endpoint is used anywhere, and no API key exists or is
 * ever embedded.
 */
object TronEndpoints {
    /** TronStack — the full-node HTTP API mirror (primary
     *  for node calls: getnowblock, getaccount,
     *  getaccountresource, getchainparameters,
     *  broadcasttransaction, gettransactioninfobyid). */
    const val TRONSTACK = "https://api.tronstack.io"
    /** TronGrid — the official public full-node API
     *  (primary for the v1 accounts balance read; fallback
     *  for the node calls). */
    const val TRONGRID = "https://api.trongrid.io"
    /** TronScan — the public explorer API (fallback for the
     *  balance read). */
    const val TRONSCAN_API = "https://apilist.tronscanapi.com"

    /** Every Tron base URL the services use — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(TRONSTACK, TRONGRID, TRONSCAN_API)
}

/**
 * The Tron fee model — the documented chain parameters
 * (developers.tron.network) and the bandwidth arithmetic
 * the prepare applies. All four rates are read live at
 * prepare time ([TronService.chainParameters]); the values
 * below are the documented fallbacks when that read fails
 * (they have been stable for 5+ years and are the values
 * the live read returned on 9 Dec 2026).
 */
object TronFees {
    /** Sun burned per bandwidth unit (0.001 TRX). */
    const val TRANSACTION_FEE_SUN_PER_UNIT: Long = 1_000L
    /** Free bandwidth units per account per day. */
    const val FREE_NET_LIMIT: Long = 600L
    /** Sun charged to create a brand-new account (1 TRX). */
    const val CREATE_NEW_ACCOUNT_FEE_SUN: Long = 1_000_000L
    /** Sun burned for a creation transaction's bandwidth when
     *  no staked bandwidth covers it (0.1 TRX). */
    const val CREATE_ACCOUNT_FEE_SUN: Long = 100_000L
    /** The fixed bandwidth units added for a transaction's result. */
    const val RESULT_UNITS: Long = 64L
    /**
     * The framing between the raw_data bytes and the
     * serialised transaction: the raw_data field tag +
     * length varint, the signature field tag + length
     * varint + 65 signature bytes. The bandwidth is the
     * serialised transaction's size plus [RESULT_UNITS].
     */
    const val TX_FRAMING_BYTES: Long = 3L + 67L

    /** The live chain parameters (or the documented fallbacks). */
    data class ChainParameters(
        val transactionFeeSunPerUnit: Long = TRANSACTION_FEE_SUN_PER_UNIT,
        val freeNetLimit: Long = FREE_NET_LIMIT,
        val createNewAccountFeeSun: Long = CREATE_NEW_ACCOUNT_FEE_SUN,
        val createAccountFeeSun: Long = CREATE_ACCOUNT_FEE_SUN,
    )

    /** A sender's bandwidth position, from getaccountresource. */
    data class Bandwidth(
        /** Free units remaining today. */
        val freeRemaining: Long,
        /** Staked/delegated units remaining. */
        val stakedRemaining: Long,
    )

    /**
     * The bandwidth units a signed transaction consumes:
     * the serialised size (raw_data + framing) plus the
     * result units.
     */
    fun unitsFor(rawDataBytes: Int): Long =
        rawDataBytes + TX_FRAMING_BYTES + RESULT_UNITS

    /**
     * The fee in sun for a transfer of [units] bandwidth to
     * a recipient that [recipientExists], given the sender's
     * [bandwidth] and the live [params]. Each payment method
     * must cover the whole transaction on its own — a
     * shortfall burns for ALL units, never the remainder.
     * A new account costs the creation fee on top, and its
     * bandwidth cannot come from the free allowance.
     */
    fun feeSun(
        units: Long,
        recipientExists: Boolean,
        bandwidth: Bandwidth,
        params: ChainParameters = ChainParameters(),
    ): Long {
        if (!recipientExists) {
            val bandwidthFee = if (bandwidth.stakedRemaining >= units) 0L else params.createAccountFeeSun
            return params.createNewAccountFeeSun + bandwidthFee
        }
        if (bandwidth.stakedRemaining >= units) return 0L
        if (bandwidth.freeRemaining >= units) return 0L
        return units * params.transactionFeeSunPerUnit
    }
}

/**
 * Tron addresses: Base58Check of 0x41 ‖ the Ethereum
 * address (keccak256 of the uncompressed public key, last
 * 20 bytes). Pure, JVM-testable.
 */
object TronAddress {

    /** Encodes a 20-byte Ethereum address as a "T…" Tron address. */
    fun encode(eth20: ByteArray): String {
        require(eth20.size == 20) { "Tron address payload must be a 20-byte Ethereum address" }
        return Base58Check.encode(byteArrayOf(TronChains.ADDRESS_VERSION), eth20)
    }

    /** The 20 payload bytes of a valid "T…" address, or null. */
    fun payload(address: String): ByteArray? {
        val decoded = runCatching { Base58.decode(address.trim()) }.getOrNull() ?: return null
        if (decoded.size != 25) return null
        if (decoded[0] != TronChains.ADDRESS_VERSION) return null
        val payload = decoded.copyOfRange(0, 21)
        val checksum = decoded.copyOfRange(21, 25)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val expected = digest.digest(digest.digest(payload)).copyOfRange(0, 4)
        if (!checksum.contentEquals(expected)) return null
        return decoded.copyOfRange(1, 21)
    }

    /** Whether [address] is a valid "T…" Tron address (version 0x41 + checksum). */
    fun isValid(address: String): Boolean = payload(address) != null

    /** The hex form ("41" + 40 hex) of a valid "T…" address, or null. */
    fun toHex(address: String): String? {
        val payload = payload(address) ?: return null
        return "41" + payload.joinToString("") { "%02x".format(it) }
    }
}
