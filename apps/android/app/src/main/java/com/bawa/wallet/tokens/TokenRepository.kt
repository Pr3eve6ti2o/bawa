package com.bawa.wallet.tokens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.data.CustomTokenEntity
import com.bawa.wallet.data.TokenRef
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.TokenScreen

/**
 * Bundled registry + user-added custom tokens.
 *
 * Add Token flow: [previewCustomToken] reads metadata from the contract
 * itself and runs the GoPlus screen; nothing is saved until the user has
 * seen both and confirmed, at which point the UI calls [saveCustomToken].
 */
class TokenRepository(
    private val db: AppDatabase,
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
) {
    data class CustomTokenPreview(
        val info: TokenInfo,
        /** Null when the Defense System screening check is toggled off
         *  and the screen was deliberately not run (B17). */
        val screen: ScreenResult?,
    )

    suspend fun previewCustomToken(chain: Chain, contract: String, screen: Boolean = true): CustomTokenPreview {
        require(AddressValidation.isValidEvmAddress(contract)) {
            "Contract address is invalid or has a corrupted checksum."
        }
        val info = TokenMetadata.fetch(rpcFor(chain), chain, contract)
        val result = if (screen) TokenScreen.screen(chain.chainId, contract) else null
        return CustomTokenPreview(info, result)
    }

    suspend fun saveCustomToken(info: TokenInfo) {
        // DEEPTEST: EVM only — this path lowercases the
        // contract, which would corrupt a case-sensitive
        // base58 mint. SPL customs go through saveSplCustomToken.
        require(info.chainId > 0) { "Not an EVM chain: ${info.chainId}" }
        // RETEST10H: the save boundary re-checks what the
        // fetch boundary proved (decimals range, real
        // contract) — a caller bypassing preview must not
        // persist a token that mis-scales every amount.
        require(info.decimals in 0..36) { "Implausible token decimals." }
        require(AddressValidation.isValidEvmAddress(info.contract)) {
            "Contract address is invalid or has a corrupted checksum."
        }
        db.customTokenDao().upsert(
            CustomTokenEntity(
                chainId = info.chainId,
                contract = info.contract.lowercase(),
                symbol = info.symbol,
                name = info.name,
                decimals = info.decimals,
                addedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun removeCustomToken(chainId: Long, contract: String) {
        db.customTokenDao().remove(chainId, contract.lowercase())
        // AUD-023: the balance rows go with the token — leaving
        // them behind kept the removed token's balance in every
        // unfiltered sum over the balances table.
        db.balanceDao().deleteForTokenAllAccounts(chainId, contract.lowercase())
        // DL-117: the cached price row goes too.
        db.priceDao().deleteFor(chainId, contract.lowercase())
    }

    suspend fun customTokens(): List<TokenInfo> = db.customTokenDao().all()
        // DEEPTEST: Solana customs share the table under the
        // sentinel chainId; they must never enter the EVM
        // tracked/balance/price paths that read this list.
        .filter { it.chainId != SOLANA_CHAIN_ID }
        // RETEST10H: a corrupt/legacy row with out-of-range
        // decimals never reaches amount math.
        .filter { it.decimals in 0..36 }
        .map { TokenInfo(it.chainId, it.contract, it.symbol, it.name, it.decimals) }

    // ---------- DEEPTEST: SPL add-by-mint persistence ----------

    /** Persist (or re-add/refresh) a user-added Solana mint.
     *  The mint is stored EXACTLY — base58 is case-sensitive,
     *  unlike the lowercased EVM contract column convention. */
    suspend fun saveSplCustomToken(token: com.bawa.wallet.nonevm.CustomSplToken) {
        require(com.bawa.wallet.nonevm.SplTokens.isValidMint(token.mint)) {
            "Not a valid Solana mint address."
        }
        require(token.decimals in 0..18) { "Implausible token decimals." }
        db.customTokenDao().upsert(
            CustomTokenEntity(
                chainId = SOLANA_CHAIN_ID,
                contract = token.mint,
                symbol = token.symbol,
                name = token.name,
                decimals = token.decimals,
                addedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun splCustomTokens(): List<com.bawa.wallet.nonevm.CustomSplToken> =
        db.customTokenDao().all()
            .filter { it.chainId == SOLANA_CHAIN_ID }
            .filter { it.decimals in 0..18 }
            .map {
                com.bawa.wallet.nonevm.CustomSplToken(
                    mint = it.contract,
                    symbol = it.symbol,
                    name = it.name,
                    decimals = it.decimals,
                    named = it.name !=
                        com.bawa.wallet.nonevm.SplTokens.unnamedLabel(it.contract),
                )
            }

    suspend fun isSplCustomToken(mint: String): Boolean =
        splCustomTokens().any { it.mint == mint }

    /** Remove a user-added mint (exact case). A discovered
     *  holding of the same mint is untouched — it simply
     *  stops being flagged custom and, at zero balance,
     *  stops being listed. Re-adding is saveSplCustomToken. */
    suspend fun removeSplCustomToken(mint: String) {
        db.customTokenDao().remove(SOLANA_CHAIN_ID, mint)
    }

    /** DL-020: is this contract one of the user's own added
     *  tokens on this chain? The token page's remove action
     *  keys on exactly this — bundled tokens never count. */
    suspend fun isCustomToken(chainId: Long, contract: String): Boolean =
        customTokens().any {
            it.chainId == chainId && it.contract.equals(contract, ignoreCase = true)
        }

    /** Bundled + custom, deduplicated — the set balances are tracked for. */
    suspend fun trackedTokens(): List<TokenInfo> {
        val custom = customTokens()
        val customKeys = custom.map { it.chainId to it.contract.lowercase() }.toSet()
        return TokenRegistry.BUNDLED.filter { (it.chainId to it.contract.lowercase()) !in customKeys } + custom
    }

    suspend fun trackedRefs(): List<TokenRef> = trackedTokens().map { it.toRef() }

    /**
     * Combined lookup: the user's custom tokens FIRST, then
     * the bundled registry — the trackedTokens precedence
     * (DL-107): a token the user added for a contract is their
     * override of the bundled entry for it, so the two lookups
     * can no longer disagree about which entry a contract
     * resolves to. DL-106: the old doc claimed this backs the
     * QR scan-to-pay resolution — it does not; the scan flow
     * resolves through TokenRegistry directly, so a custom
     * token is not resolvable on that path, and this
     * repository lookup currently has no production caller
     * (it is exercised by AddTokenRepositoryLiveTest).
     */
    suspend fun find(chainId: Long, contract: String): TokenInfo? =
        customTokens().firstOrNull {
            it.chainId == chainId && it.contract.equals(contract, ignoreCase = true)
        } ?: TokenRegistry.find(chainId, contract)

    companion object {
        /** Solana sentinel, matching AssetKeys.SOL_CHAIN_ID /
         *  the Widgets non-EVM row sentinel (-2). Never a real
         *  EVM chainId, so customs can share the table safely. */
        const val SOLANA_CHAIN_ID: Long = -2L
    }
}
