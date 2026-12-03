package com.bawa.wallet.core

/**
 * The engine boundary. The app talks ONLY to this interface; the only
 * implementation is CoreWalletEngine (:core module, Trust Wallet Core
 * 4.8.4). No other module imports Core types.
 *
 * Rules carried by every implementation:
 * - Fixture gate runs lazily on first derivation (AddressDeriver, 60 s
 *   retry after a failure), NOT at startup — MainActivity deliberately
 *   does not run it. Any failure blocks all wallet actions (no bypass).
 * - Secrets never leave this boundary: methods return public data,
 *   opaque wallet IDs, or signature material — never mnemonics, seeds,
 *   private keys, or native handles.
 * - Native/Core objects: unlocked HDWallet references are dropped on
 *   lockWallet and on every failure path, but native cleanup runs only
 *   through Core's phantom-reference mechanism when the Java wrapper
 *   is collected — the 4.8.4 generated HDWallet binding exposes NO
 *   public delete(), so prompt disposal is not guaranteed and there
 *   is no auto-lock timeout: an unlocked wallet's keys stay in memory
 *   until the wrapper is collected (fix-audit-2 L-20; auto-lock is a
 *   separate owner decision, not implemented here).
 * - TON: single deposit address only, full TonConfig recorded.
 */
/**
 * Public wallet material. [walletId] is assigned by the caller's store
 * (WalletStore row id) when the wallet is persisted; engines return ""
 * here because they do not own storage.
 */
data class PublicWallet(
    val walletId: String,
    val btcZpub: String,
    val ethXpub: String,
    val trxXpub: String,
    val tonConfig: TonConfig,
)

data class DerivedAddress(
    val chain: Chain,
    val index: Int,
    val address: String,
    val fullPath: String,
)

interface WalletEngine {
    /** Runs the full fixture gate (pure + Core derivation checks). */
    fun runFixtureGate(): Result<List<Fixtures.FixtureCheck>>

    /** True only when the last fixture gate passed for this engine. */
    val gatePassed: Boolean

    /**
     * Create a wallet from fresh secure-random entropy (256-bit ->
     * 24 words, empty passphrase). Returns public material only; the
     * caller must seal the phrase via the vault before reporting
     * success, and the phrase itself is delivered through [onPhrase]
     * exactly once (backup screen), never stored in this object.
     * [tonConfig] is the user-chosen TON wallet contract, recorded at
     * creation (TON has no xpub; the deposit address comes from Core).
     */
    fun createWallet(
        tonConfig: TonConfig,
        onPhrase: (List<String>) -> Unit,
    ): Result<PublicWallet>

    /**
     * Unlock a wallet into engine memory from its vault-decrypted
     * phrase. The phrase lives only inside the Core object for this
     * session; [lockWallet] drops it. The caller must wipe its own
     * copy after this call returns.
     */
    fun unlockWallet(walletId: String, mnemonicWords: List<String>): Result<Unit>

    /** Drop an unlocked wallet from engine memory. */
    fun lockWallet(walletId: String)

    /**
     * Import from a mnemonic. Validates wordlist/count/checksum via
     * Core, rejects any non-empty passphrase under the empty-passphrase
     * policy, and returns public material + a public-address preview
     * for user confirmation before the caller seals the wallet.
     */
    fun previewImport(mnemonicWords: List<String>, passphrase: String): Result<PublicWallet>

    /** Watch-only derivation: validated address or typed error. */
    fun deriveAddress(chain: Chain, xpub: String, index: Int): Result<DerivedAddress>

    /** TON deposit address for a wallet (no xpub exists for TON). */
    fun tonDepositAddress(walletId: String): Result<String>

    /**
     * Sign a FROZEN payload. The caller must have completed review;
     * this method verifies the payload binding (PayloadBinding) and
     * returns SIGNATURE MATERIAL ONLY. Any undecodable action is
     * refused, never signed.
     *
     * The binding, verified against the protobuf bytes before
     * anything is signed:
     * - derivationPath matches the wallet policy for the chain
     *   (account 0, receiving branch 0, only the final index
     *   varying; BTC purposes 44/49/84). Any other path refuses
     *   before any key is fetched.
     * - network is "mainnet" or the chain's testnet name
     *   ("testnet4" / "sepolia" / "nile").
     * - assetId names the chain's native asset (the chain id or the
     *   registry CAIP id). Token transfers refuse: their recipient
     *   and amount live in calldata / smart-contract fields this
     *   binding cannot see.
     * - amount is a positive decimal integer exactly equal to the
     *   amount in the protobuf bytes.
     * - feeEstimate <= maxFee, and the most the bytes can spend
     *   (ETH gas price or maxFeePerGas x gas limit, TRX feeLimit,
     *   the BTC caller plan's fee when a plan is present) fits the
     *   max.
     * - senderAddress equals the address derived from the key's
     *   public key at derivationPath, and recipientAddress equals
     *   the recipient in the bytes (case-insensitive for ETH,
     *   normalised 21-byte hex for TRX). For BTC the address
     *   network shape must also match the payload network.
     * Inputs the binding cannot see refuse rather than sign:
     * Bitcoin extra outputs / OP_RETURN / use-max-amount,
     * non-Transfer Ethereum transactions and non-Legacy/Enveloped
     * modes, non-TransferContract TRON transactions.
     */
    fun signFrozenPayload(payload: FrozenPayload): Result<ByteArray>
}

/**
 * The frozen, reviewed transaction intent. Any change to any field
 * after approval invalidates it and restarts review.
 * The signer verifies these fields against the bytes it will sign
 * (see signFrozenPayload / PayloadBinding): the derivation path must
 * match the wallet policy, the network must be a recognised name
 * for the chain, the asset must be the chain's native asset, the
 * amount must equal the amount in the bytes, the fees must fit the
 * reviewed max, the sender must be the key at the path, and (BTC)
 * the spent outpoints must be exactly the reviewed set.
 */
data class FrozenPayload(
    val walletId: String,
    val chain: Chain,
    val network: String,
    val senderAddress: String,
    val derivationPath: String, // full path of the sender key, e.g. m/84'/0'/0'/0/3
    val recipientAddress: String,
    val assetId: String,
    val amount: String, // decimal string in the asset's smallest unit
    val feeEstimate: String,
    val maxFee: String,
    // BTC only: "txid:vout" of every UTXO the input spends, txid in
    // display form (reversed hash, as explorers show it). Empty for
    // non-BTC payloads and for BTC payloads that spend nothing yet.
    // The binding refuses when the input's outpoints differ from
    // this reviewed set, so a different coin cannot be substituted
    // after review.
    val utxoOutpoints: List<String> = emptyList(),
    val signingInputBytes: ByteArray, // chain-specific protobuf input, WITHOUT any private key
    val decodedSummary: String, // human-readable decode of the payload
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FrozenPayload) return false
        return walletId == other.walletId && chain == other.chain &&
            network == other.network &&
            senderAddress == other.senderAddress &&
            derivationPath == other.derivationPath &&
            recipientAddress == other.recipientAddress &&
            assetId == other.assetId && amount == other.amount &&
            feeEstimate == other.feeEstimate && maxFee == other.maxFee &&
            utxoOutpoints == other.utxoOutpoints &&
            signingInputBytes.contentEquals(other.signingInputBytes) &&
            decodedSummary == other.decodedSummary
    }

    override fun hashCode(): Int {
        var result = walletId.hashCode()
        result = 31 * result + chain.hashCode()
        result = 31 * result + network.hashCode()
        result = 31 * result + senderAddress.hashCode()
        result = 31 * result + derivationPath.hashCode()
        result = 31 * result + recipientAddress.hashCode()
        result = 31 * result + assetId.hashCode()
        result = 31 * result + amount.hashCode()
        result = 31 * result + feeEstimate.hashCode()
        result = 31 * result + maxFee.hashCode()
        result = 31 * result + utxoOutpoints.hashCode()
        result = 31 * result + signingInputBytes.contentHashCode()
        result = 31 * result + decodedSummary.hashCode()
        return result
    }
}
