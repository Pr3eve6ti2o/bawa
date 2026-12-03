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
        // 1E-F06: "unknown-import" is the import-preview placeholder
        // (CoreWalletEngine.publicMaterial), not a contract version —
        // it must never pass validation towards storage.
        if (contractVersion == "unknown-import") return Result.failure(EngineError.InvalidTonConfig("contractVersion is the import-preview placeholder"))
        // Negative ids are impossible; 0 is NOT rejected — it is the
        // standard v4r2 default subwallet id, and the existing
        // fixtures (and any real default wallet) use it. The
        // placeholder is caught by the sentinel above and by the
        // network cross-check in validate(), not by the id.
        if (walletId < 0) return Result.failure(EngineError.InvalidTonConfig("walletId must not be negative"))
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
