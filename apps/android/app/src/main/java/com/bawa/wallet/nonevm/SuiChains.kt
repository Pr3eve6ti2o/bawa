package com.bawa.wallet.nonevm

import wallet.core.jni.CoinType

/**
 * R4 (UPSTREAM-DATA Batch 4c): Sui as a first-class non-EVM
 * track beside nonevm/. Same mnemonic, same account index,
 * WalletCore signing; the T1 data (chains/ImportedChainData.kt,
 * taken from Upstream's MIT core data in Batch 1) for the
 * derivation path, address format and decimals. The
 * cross-check test pins every field here against
 * ImportedChainData.
 *
 * Derivation: SLIP-10 ed25519 at m/44'/784'/0'/0'/0' (the
 * path is hardened-only — ed25519 has no non-hardened
 * derivation; further accounts move the account axis,
 * m/44'/784'/N'/0'/0', the T1 pathForAccount rule).
 *
 * Address: Sui addresses are NOT the public key — they are
 * Blake2b-256 of (0x00 || public_key), where 0x00 is the
 * ed25519 signature-scheme flag, rendered "0x" + 64 hex.
 * The 32-byte digest IS the address. (The same flag-byte
 * construction is how the Sui SDK derives addresses; the
 * instrumented test arbitrates it against WalletCore's own
 * getAddressForCoin(SUI) and the independent Python vector.)
 *
 * Object model (the reason Sui is not EVM-shaped): SUI
 * lives in Coin objects (0x2::coin::Coin<0x2::sui::SUI>),
 * not in an account balance field. A transfer spends
 * specific Coin objects (PaySui input_coins) and the first
 * is also the gas coin. The GraphQL balance read is the
 * SUM over the account's Coin objects — it can be positive
 * while the account holds no spendable Coin objects only
 * under SIP-58 (funds held in the address balance, which
 * WalletCore 4.8.4 cannot spend — no valid_during field in
 * its Sui proto). That case is recorded in the branch file:
 * prepare refuses with "no SUI coin objects" rather than
 * signing a transaction the node cannot fund.
 *
 * Balances: the Sui Foundation's public GraphQL service
 * (see [SuiEndpoints]) — the JSON-RPC interface the task
 * named is DEAD on every public fullnode (probed 9 Dec
 * 2026: fullnode.mainnet.sui.io:443 answers every method
 * with -32601 "JSON-RPC on public fullnodes has been
 * deprecated. Please migrate to gRPC or GraphQL", and
 * sui-rpc.publicnode.com answers the same way, pointing
 * at its gRPC endpoint). GraphQL is the Foundation's
 * replacement read API and the only keyless one the VM
 * can reach: the old beta host sui-mainnet.mystenlabs.com
 * fails the TLS handshake from the VM, Ankr demands an
 * API key, BlastAPI is shut down (moved to Alchemy,
 * keyed), dRPC serves no Sui method, 1RPC errors
 * internally. GraphQL also carries the write path
 * (executeTransaction) and the confirmation reads, so the
 * whole track runs on the one endpoint. No Upstream endpoint
 * is used anywhere, and no API key exists or is ever
 * embedded.
 *
 * Fees: a transfer reserves [GAS_BUDGET_MIST] (0.01 SUI)
 * as its gas budget at the live reference gas price (the
 * epoch query, 100 MIST at probe time). The budget is the
 * MAX the transaction can cost — the network refunds the
 * unspent part to the gas coin — so the review shows the
 * budget as the fee (the Cosmos fee-pin precedent: a
 * known up-front cap, never a guessed exact figure).
 *
 * Send: signed via WalletCore's Sui proto (PaySui over
 * the account's Coin objects) and broadcast via the
 * GraphQL executeTransaction mutation. The test-mnemonic
 * account holds no funds, so a send can only be proven
 * to the Batch 3 standard: the node rejects the
 * well-formed signed transaction, which proves the
 * broadcast endpoint is live and the transaction parsed.
 * The signature is verified independently in Python
 * against the known public key (see the branch file).
 *
 * History: unavailable in this batch. GraphQL serves
 * transaction lists, but no Sui history reader exists in
 * the app (HistoryService is Blockscout-shaped) —
 * building one is follow-up work, and the Batch 2
 * precedent is to record the state honestly rather than
 * fake it.
 *
 * Confirmations: checkpoint-based (the transaction's
 * checkpoint sequence vs the latest checkpoint, + 1) —
 * the Sui analogue of the Cosmos tip-height rule.
 *
 * Objects/tokens: native SUI only in this batch. No
 * object/token handling beyond the SUI Coin objects a
 * transfer must spend; other objects are never listed,
 * never spent, and the receive warning says SUI only.
 */
object SuiChains {

    /** The gas budget cap for a PaySui transfer, in MIST (0.01 SUI — see header). */
    const val GAS_BUDGET_MIST: Long = 10_000_000L

    /** The SUI coin type string used by the GraphQL queries. */
    const val SUI_COIN_TYPE: String = "0x2::sui::SUI"

    /** The most Coin objects one PaySui spends (the node allows more; this keeps the tx small). */
    const val MAX_INPUT_COINS: Int = 10

    val SUI = SuiChain(
        kind = "SUI", name = "Sui", symbol = "SUI",
        coin = CoinType.SUI,
        pathPrefix = "m/44'/784'/0'/0'/0'",
        slip44 = 784, decimals = 9,
        binancePair = "SUIUSDT",
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: history reader built (NonEvmHistory)
    )

    fun byKind(kind: String): SuiChain? = if (kind == "SUI") SUI else null

    fun isSuiKind(kind: String): Boolean = kind == "SUI"

    /** AssetKeys chain-id sentinel (BTC -1, SOL -2, SPL -3,
     *  R7 UTXO -4…-8, R1 Cosmos -9…-16, R2/R3 -17/-18 are
     *  taken; Sui continues the run). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "SUI" -> -19L
        else -> throw IllegalArgumentException("not an R4 Sui kind: $kind")
    }
}

data class SuiChain(
    /** The NonEvmUi kind string ("SUI"). */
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

    // Identity is the kind string, as in CosmosChain.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SuiChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

/**
 * The keyless public Sui endpoint, one auditable place.
 * The Foundation's GraphQL service at
 * graphql.mainnet.sui.io/graphql was probed live from the
 * VM on 9 Dec 2026 (chainIdentifier 4btiuiMP…, epoch 1336,
 * reference gas price 100 MIST, balance + objects +
 * checkpoint reads, and the executeTransaction mutation
 * answering a garbage BCS with BAD_USER_INPUT "Invalid
 * BCS-encoded TransactionData" — the mutation validating,
 * not dead). There is NO verified fallback host: the
 * candidates are dead, keyed, or unreachable from the VM
 * (see the file header). A failed read is an unknown
 * balance under the AUD-016 discipline, never a
 * fabricated zero. No Upstream endpoint is used anywhere, and
 * no API key exists or is ever embedded.
 */
object SuiEndpoints {
    const val GRAPHQL = "https://graphql.mainnet.sui.io/graphql"

    /**
     * RECHECK F2: the second keyless host. The Foundation
     * fullnode and PublicNode JSON-RPC are deprecated
     * (probed 10 Dec 2026: "JSON-RPC on public fullnodes
     * has been deprecated"), Ankr demands a key, Shinami/
     * BlockVision/OnFinality are keyed or dead — but the
     * Suiet public JSON-RPC answered keyless
     * (sui_getChainIdentifier 35834a8a = mainnet,
     * suix_getBalance). It serves as the read/broadcast
     * fallback when GraphQL is unreachable; a GraphQL
     * rejection (definitive) is never retried there.
     */
    const val JSON_RPC_FALLBACK = "https://mainnet.suiet.app"

    /** Every Sui base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(GRAPHQL, JSON_RPC_FALLBACK)
}

/**
 * Sui addresses + the transaction digest. Pure Kotlin (no
 * Android APIs) so the JVM test pins the vectors directly.
 *
 * Address = "0x" + hex(Blake2b-256(0x00 || pubkey32)).
 * The 0x00 is the ed25519 scheme flag (Sui's address
 * derivation hashes flag || public key, not the key
 * alone — hashing the bare key gives a different address
 * no wallet recognises).
 *
 * Transaction digest = base58(Blake2b-256(intent ||
 * tx_bytes)), where intent is the three bytes
 * [TransactionData scope 0, version 0, app 0]. The digest
 * is what GraphQL reports and what the signature signs
 * over (the signature itself is over the 32 digest bytes).
 */
object SuiAddress {

    /** Blake2b-256 (BouncyCastle — the same provider KeyEngine already uses for Keccak). */
    fun blake2b256(data: ByteArray): ByteArray {
        val digest = org.bouncycastle.crypto.digests.Blake2bDigest(256)
        digest.update(data, 0, data.size)
        return ByteArray(digest.digestSize).also { digest.doFinal(it, 0) }
    }

    /** The Sui address for a 32-byte ed25519 public key. */
    fun encode(pubkey32: ByteArray): String {
        require(pubkey32.size == 32) { "Sui public key must be 32 bytes" }
        val hashed = blake2b256(byteArrayOf(0x00) + pubkey32)
        return "0x" + hashed.joinToString("") { "%02x".format(it) }
    }

    /** The transaction digest for signed [txBytes] (BCS TransactionData). */
    fun txDigest(txBytes: ByteArray): String {
        val intent = byteArrayOf(0x00, 0x00, 0x00)
        return Base58.encode(blake2b256(intent + txBytes))
    }

    /** Whether [address] is a valid Sui recipient: "0x" + exactly 64 hex chars. */
    fun isValid(address: String): Boolean {
        val text = address.trim()
        if (!text.startsWith("0x") || text.length != 66) return false
        return text.substring(2).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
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
