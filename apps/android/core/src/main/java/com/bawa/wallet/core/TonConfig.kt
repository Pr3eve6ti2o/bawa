package com.bawa.wallet.core

/**
 * TON wallet configuration. TON cross-wallet compatibility is NOT
 * established (audit §b, docs 02): the address depends on contract
 * version, wallet_id/subwallet, workchain, and network, and Core's TON
 * result was never compared with another TON wallet. The app MUST
 * record this full config at creation and MUST NOT promise that
 * another TON wallet importing the same phrase yields the same address.
 */
data class TonConfig(
    /** e.g. "v4r2" — the wallet contract version Core used. */
    val contractVersion: String,
    /** Wallet id / subwallet id used by the contract. */
    val walletId: Long,
    /** Workchain: 0 (basechain) or -1 (masterchain). */
    val workchain: Int,
    /** "mainnet" or "testnet" — which network the wallet was created on. */
    val network: String,
    /** Path recorded from Core at generation (e.g. m/44'/607'/0'). */
    val tonPath: String,
    /** The single deposit address for this wallet. */
    val depositAddress: String,
) {
    /**
     * Creation-time check: everything except the deposit address,
     * which is unknown until Core derives it. The full [validate]
     * must still pass on the final config before it is stored.
     */
    fun validateBasics(): Result<Unit> {
        if (contractVersion.isBlank()) return Result.failure(EngineError.InvalidTonConfig("contractVersion is blank"))
        // The version is a wallet contract version, not free text:
        // v3r1, v3r2, v4r1, v4r2, v5r1 ... — the web narrowed its own
        // TonWalletVersion to "v4r2" alone. Anything else (including
        // the old import-preview sentinel "unknown-import", 1E-F06:
        // CoreWalletEngine.publicMaterial placeholder) refuses.
        if (!Regex("^v[0-9]+r[0-9]+$").matches(contractVersion)) return Result.failure(EngineError.InvalidTonConfig("contractVersion must be a wallet version like v4r2"))
        // The contract stores wallet_id as a signed 32-bit integer;
        // a Long outside that range cannot be represented on chain.
        // (The mainnet default is 698983191.) Negative ids are
        // impossible (1E-F06); 0 is NOT rejected — it is the standard
        // v4r2 default subwallet id, and the existing fixtures (and
        // any real default wallet) use it.
        if (walletId < 0 || walletId > Int.MAX_VALUE) return Result.failure(EngineError.InvalidTonConfig("walletId must be a non-negative signed 32-bit integer"))
        if (workchain != 0 && workchain != -1) return Result.failure(EngineError.InvalidTonConfig("workchain must be 0 or -1"))
        if (network != "testnet" && network != "mainnet") return Result.failure(EngineError.InvalidTonConfig("network must be mainnet or testnet"))
        if (tonPath.isBlank()) return Result.failure(EngineError.InvalidTonConfig("tonPath is blank"))
        return Result.success(Unit)
    }

    /**
     * Full check: the creation-time checks plus the deposit address.
     * Delegates to [validateBasics] instead of duplicating its checks.
     */
    fun validate(): Result<Unit> {
        val basics = validateBasics()
        if (basics.isFailure) return basics
        if (!Validation.isValidTon(depositAddress)) {
            return Result.failure(EngineError.InvalidTonConfig("depositAddress is not a valid TON address"))
        }
        // 1E-F06: the recorded network and workchain must agree with
        // the address Core derived. The import-preview placeholder
        // claims "testnet" while Core derives a mainnet address, so
        // it fails here even though the address itself is valid.
        // Raw-form addresses carry no network flag, so the check
        // applies to friendly addresses only.
        val decoded = Validation.tonFriendlyNetworkAndWorkchain(depositAddress)
        if (decoded != null) {
            val (addressNetwork, addressWorkchain) = decoded
            if (addressNetwork != network) {
                return Result.failure(EngineError.InvalidTonConfig("depositAddress is a $addressNetwork address but network is $network"))
            }
            if (addressWorkchain != workchain) {
                return Result.failure(EngineError.InvalidTonConfig("depositAddress workchain is $addressWorkchain but workchain is $workchain"))
            }
        }
        return Result.success(Unit)
    }
}
