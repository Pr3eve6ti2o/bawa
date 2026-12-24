package com.bawa.wallet.nonevm

import wallet.core.jni.CoinType

/**
 * R5 (UPSTREAM-DATA Batch 4c): Aptos as a first-class non-EVM
 * track beside nonevm/. Same mnemonic, same account index,
 * WalletCore signing; the T1 data (chains/ImportedChainData.kt,
 * taken from Upstream's MIT core data in Batch 1) for the
 * derivation path, address format and decimals. The
 * cross-check test pins every field here against
 * ImportedChainData.
 *
 * Derivation: SLIP-10 ed25519 at m/44'/637'/0'/0'/0' (the
 * path is hardened-only — ed25519 has no non-hardened
 * derivation; further accounts move the account axis,
 * m/44'/637'/N'/0'/0', the T1 pathForAccount rule).
 *
 * Address: Aptos addresses are SHA3-256 of the public key
 * WITH the 0x00 Ed25519 scheme byte appended (the NIST
 * SHA3 padding — NOT Keccak, which differs in the padding
 * and gives a different address), rendered "0x" + 64 hex.
 * For a single-key account the address IS its
 * authentication key (auth_key = SHA3-256(pubkey ||
 * scheme), address = auth_key). The bare SHA3-256(pubkey)
 * form is a different address no key of ours can ever
 * authenticate as (the first revision of this file used
 * it; the instrumented test caught it via WalletCore's
 * own default derivation). Short forms ("0x1") are the
 * same address with leading zeroes stripped; the app
 * stores and shows the full 64-hex form, and accepts
 * short forms as recipients.
 *
 * Resource model (the reason Aptos is not EVM-shaped):
 * APT lives in a CoinStore resource
 * (0x1::coin::CoinStore<0x1::aptos_coin::AptosCoin>) under
 * the account — an account that has never held APT has
 * NO CoinStore resource at all, and the fullnode answers
 * that read with 404 resource_not_found. That 404 is the
 * attestation of a zero balance (probed live 9 Dec 2026),
 * not a failed read: the service maps exactly that 404
 * to zero and throws on every other failure (the AUD-016
 * discipline — unknown, never a fabricated zero). The
 * same 404 discipline applies to the account read itself:
 * an account that has never existed has sequence 0.
 *
 * Balances: the Aptos Labs public fullnodes (see
 * [AptosEndpoints]) — keyless REST, probed live from the
 * VM on 9 Dec 2026 (ledger info, account, CoinStore,
 * gas-price estimate, garbage-submit rejection, by_hash
 * not-found shape). No Upstream endpoint is used anywhere, and
 * no API key exists or is ever embedded.
 *
 * Fees: a transfer's gas is max_gas_amount (20,000 units)
 * at the live gas-unit price (the estimate_gas_price
 * endpoint, 100 octas at probe time) — a 0.02 APT max.
 * The review shows the max (the Cosmos fee-pin
 * precedent: a known up-front cap, never a guessed exact
 * figure); the network charges only what the execution
 * uses. The cap is NOT the 2,000 of the first revision:
 * probed live 9 Dec 2026, the fullnode rejects max_gas
 * 2,000–5,100 with MAX_GAS_UNITS_BELOW_MIN_TRANSACTION_
 * GAS_UNITS (the intrinsic minimum for a transfer is
 * between 5,100 and 5,300 units) and only reaches the
 * fee check at 5,300+, so a 2,000 cap could never submit
 * a transfer at all. 20,000 is ~4x the intrinsic
 * minimum and covers a transfer to a not-yet-created
 * account too.
 *
 * Send: signed via WalletCore's Aptos proto (a
 * 0x1::aptos_account::transfer entry-function call) and
 * broadcast via the fullnode's POST /v1/transactions.
 * The test-mnemonic account holds no funds, so a send
 * can only be proven to the Batch 3 standard — the
 * broadcast-attempt proof signs the LIVE sequence with
 * the corrected gas cap and the node rejects it with
 * INSUFFICIENT_BALANCE_FOR_TRANSACTION_FEE (a fast,
 * parseable vm_error that is only reached after the
 * signature verifies). The earlier design — a fabricated
 * too-new sequence — was wrong: probed live, the
 * fullnode ACCEPTS future-sequence transactions into the
 * mempool (signature verified, balance an execution-time
 * check), so a too-new sequence proves nothing. The
 * signature is verified independently in Python against
 * the known public key, over the aptos-core signing
 * message SHA3-256("APTOS::RawTransaction") ||
 * raw-transaction-bytes (the domain-separator hash
 * CONCATENATED with the raw bytes, unhashed — the hashed
 * form is wrong; see [AptosAddress.signingMessage]).
 *
 * History: unavailable in this batch. The fullnode serves
 * per-account transaction lists, but no Aptos history
 * reader exists in the app (HistoryService is
 * Blockscout-shaped) — building one is follow-up work,
 * and the Batch 2 precedent is to record the state
 * honestly rather than fake it.
 *
 * Confirmations: version-based (the transaction's ledger
 * version vs the latest ledger version, + 1) — the Aptos
 * analogue of the Cosmos tip-height rule.
 *
 * Fungible assets: native APT only in this batch. No
 * fungible-asset / token handling; the receive warning
 * says APT only.
 */
object AptosChains {

    /** The Aptos mainnet chain id (the fullnode reports chain_id 1). */
    const val CHAIN_ID: Int = 1

    /** The gas-unit cap for a transfer: 20,000 units.
     *  Probed live 9 Dec 2026 — the fullnode rejects
     *  max_gas 2,000–5,100 with MAX_GAS_UNITS_BELOW_MIN_
     *  TRANSACTION_GAS_UNITS (the intrinsic minimum for a
     *  transfer is 5,100–5,300 units); 20,000 is ~4x that
     *  minimum and covers a transfer to a not-yet-created
     *  account. At the probed gas price of 100 octas the
     *  max fee is 0.02 APT; the network charges only what
     *  the execution uses. */
    const val MAX_GAS_AMOUNT: Long = 20_000L

    /** Seconds a signed Aptos transaction stays valid. */
    const val TX_TTL_SECONDS: Long = 600L

    /** The APT CoinStore resource tag. */
    const val APT_COIN_STORE: String = "0x1::coin::CoinStore<0x1::aptos_coin::AptosCoin>"

    val APTOS = AptosChain(
        kind = "APT", name = "Aptos", symbol = "APT",
        coin = CoinType.APTOS,
        pathPrefix = "m/44'/637'/0'/0'/0'",
        slip44 = 637, decimals = 8,
        binancePair = "APTUSDT",
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: history reader built (NonEvmHistory)
    )

    fun byKind(kind: String): AptosChain? = if (kind == "APT") APTOS else null

    fun isAptosKind(kind: String): Boolean = kind == "APT"

    /** AssetKeys chain-id sentinel (BTC -1, SOL -2, SPL -3,
     *  R7 UTXO -4…-8, R1 Cosmos -9…-16, R2/R3 -17/-18, R4
     *  Sui -19 are taken; Aptos continues the run). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "APT" -> -20L
        else -> throw IllegalArgumentException("not an R5 Aptos kind: $kind")
    }
}

data class AptosChain(
    /** The NonEvmUi kind string ("APT"). */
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
        if (other !is AptosChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

/**
 * The keyless public Aptos endpoints, one auditable place.
 * Every base URL was probed live from the VM on 9 Dec 2026
 * (full log in branches/IMPORTEDB4c-sui-aptos.md): the primary
 * answered ledger info (chain_id 1, epoch 18295), the test
 * account (sequence 0, authentication key == the vector's
 * address hash), the CoinStore 404 for the unfunded
 * account, the gas-price estimate (100), a garbage-submit
 * vm_error INVALID_SIGNATURE rejection, and the by_hash
 * transaction_not_found shape; the fallback answered the
 * same account read. No Upstream endpoint is used anywhere,
 * and no API key exists or is ever embedded.
 */
object AptosEndpoints {
    const val FULLNODE = "https://fullnode.mainnet.aptoslabs.com/v1"
    const val API_MAINNET = "https://api.mainnet.aptoslabs.com/v1"
    // RECHECK F2: the indexer GraphQL (history reader) —
    // keyless, probed live from the VM 10 Dec 2026.
    const val INDEXER_GRAPHQL = "https://api.mainnet.aptoslabs.com/v1/graphql"

    /** Every Aptos base URL the service uses — pinned by
     *  test to contain no Upstream service string. */
    val ALL = listOf(FULLNODE, API_MAINNET, INDEXER_GRAPHQL)

    /** The fullnode hosts, primary first. */
    val HOSTS = listOf(FULLNODE, API_MAINNET)
}

/**
 * Aptos addresses + the transaction hash. Pure Kotlin (no
 * Android APIs) so the JVM test pins the vectors directly.
 *
 * Address = "0x" + hex(SHA3-256(pubkey32 || 0x00)) — NIST
 * SHA3, BouncyCastle's SHA3Digest(256). The 0x00 is the
 * Ed25519 single-key authentication-scheme byte: for a
 * single-key account the address IS its authentication
 * key (auth_key = SHA3-256(pubkey || scheme), address =
 * auth_key), so the scheme byte belongs in the hash. The
 * bare SHA3-256(pubkey) form is a different address that
 * no key of ours can ever authenticate as — the first
 * revision of this file used it, and the instrumented
 * test caught it: WalletCore's own default derivation
 * returns the auth-key form (see branches/
 * IMPORTEDB4c-sui-aptos.md). Keccak-256 (the Ethereum hasher,
 * different padding) gives a different address again:
 * the JVM test pins SHA3-256 against its known vectors
 * ("" and "abc") so the two hashers can never be
 * confused here.
 *
 * Transaction hash: NOT computed locally, ever. The
 * formula this file once stated — SHA3-256(BCS-encoded
 * signed transaction) — was disproven live (11 Dec 2026
 * probe round, bugfix-ui/fragments/fixall-probes.md
 * OP-APTOS-HASH): three accepted testnet submissions,
 * zero matches across every salted/authenticator variant
 * tried, while the node-reported hash answered
 * by_hash. The only authoritative Aptos hash is the one
 * the fullnode returns at broadcast; tracking, history
 * and explorer links use that and nothing else. What
 * the signer produces locally is a [localPlanId] — a
 * correlation key for the pending-journal lookup,
 * deliberately not hash-shaped so it can never be
 * mistaken for, or tracked as, a transaction hash.
 * The signature signs over SHA3-256("APTOS::RawTransaction"
 * || BCS-encoded raw transaction) — the domain-separated
 * signing message (verified off-device in Python).
 */
object AptosAddress {

    /** SHA3-256 (NIST padding — NOT Keccak). */
    fun sha3_256(data: ByteArray): ByteArray {
        val digest = org.bouncycastle.crypto.digests.SHA3Digest(256)
        digest.update(data, 0, data.size)
        return ByteArray(digest.digestSize).also { digest.doFinal(it, 0) }
    }

    /**
     * The Aptos address for a 32-byte ed25519 public key:
     * the authentication-key form, SHA3-256(pubkey ||
     * 0x00). The 0x00 is the Ed25519 scheme byte — see the
     * file header. (The Sui encoder's 0x00 is the same
     * idea in the other position: Sui prepends the flag,
     * Aptos appends the scheme.)
     */
    fun encode(pubkey32: ByteArray): String {
        require(pubkey32.size == 32) { "Aptos public key must be 32 bytes" }
        return "0x" + sha3_256(pubkey32 + byteArrayOf(0x00)).joinToString("") { "%02x".format(it) }
    }

    /**
     * A LOCAL correlation id for a prepared (signed, not
     * yet broadcast) transaction: domain-separated digest
     * of the encoded bytes, prefixed so it cannot be
     * confused with a node transaction hash (0x + 64 hex).
     * Its only job is keying the pending-journal entry
     * between prepare and broadcast; the journal record
     * itself is written under the node-reported hash.
     * Never display it as a hash, never look it up
     * on-chain, never track by it.
     */
    fun localPlanId(signedTxBytes: ByteArray): String =
        "local-plan-" + sha3_256(
            "bawa-wallet:aptos-local-plan:".toByteArray(Charsets.UTF_8) +
                signedTxBytes,
        ).joinToString("") { "%02x".format(it) }

    /** The signing message for BCS-encoded raw-transaction bytes:
     *  the aptos-core form — SHA3-256("APTOS::RawTransaction")
     *  CONCATENATED with the raw bytes, unhashed. Proved live
     *  9 Dec 2026: a Python signature over this exact message
     *  was accepted by the fullnode (and a garbage signature
     *  over it rejected INVALID_SIGNATURE); the hashed forms
     *  SHA3-256(prefix || raw) and SHA3-256(SHA3-256(prefix)
     *  || raw) both fail verification. The first revision of
     *  this function computed the hashed form — wrong; no
     *  shipped code signs through it (the signer uses
     *  WalletCore's own output), but the helper must still
     *  be right for any caller. */
    fun signingMessage(rawTxBytes: ByteArray): ByteArray =
        sha3_256("APTOS::RawTransaction".toByteArray(Charsets.UTF_8)) + rawTxBytes

    /**
     * Whether [address] is a valid Aptos recipient: "0x" +
     * 1–64 hex chars. Short forms ("0x1") are valid — they
     * are the same address with leading zeroes stripped.
     * The signer normalises through WalletCore, which
     * accepts the short form (the instrumented test signs
     * to the full form; the JVM test pins the short form
     * as valid input).
     */
    fun isValid(address: String): Boolean {
        val text = address.trim()
        if (!text.startsWith("0x")) return false
        val hexPart = text.substring(2)
        if (hexPart.isEmpty() || hexPart.length > 64) return false
        return hexPart.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    /** The full 64-hex form of [address] (short forms zero-padded on the left). */
    fun normalise(address: String): String? {
        if (!isValid(address)) return null
        return "0x" + address.trim().substring(2).lowercase().padStart(64, '0')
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
