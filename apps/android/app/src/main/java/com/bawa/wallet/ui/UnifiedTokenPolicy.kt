package com.bawa.wallet.ui

/**
 * Compatibility facade over [AssetFamily] — the one family
 * registry/policy (batch 2, minor12h item 7). The old
 * symbol-only fold that lived here (Home-only, >=2 visible
 * rows, bridged/custom/non-EVM singles, custom-chain native
 * joining by symbol) is gone; every call delegates to the
 * explicit member registry. New code should use AssetFamily
 * directly.
 */
object UnifiedTokenPolicy {

    /**
     * Display canonicalisation for wrapped symbols only.
     * NEVER an identity: grouping is AssetFamily's exact
     * member list, so MATIC/lookalikes do not fold by text.
     */
    fun canonicalSymbol(symbol: String): String =
        when (val s = symbol.trim().uppercase()) {
            "WETH" -> "ETH"
            "WBTC" -> "BTC"
            "WSOL" -> "SOL"
            "WMATIC", "WPOL" -> "POL"
            "WBNB" -> "BNB"
            "WAVAX" -> "AVAX"
            "WMNT" -> "MNT"
            "WXDAI" -> "XDAI"
            else -> s
        }

    /** True when the row is an exact bundled family member. */
    fun evmGroupable(row: AssetRow): Boolean =
        AssetFamily.memberForEvm(row.chain.chainId, row.contract) != null

    fun groups(
        evm: List<AssetRow>,
        nonEvm: List<WalletViewModel.NonEvmUi>,
        absentCheckedZero: Boolean = false,
    ): Map<String, AssetFamily.Unified> = AssetFamily.groups(evm, nonEvm, absentCheckedZero)

    fun isFolded(row: AssetRow, groups: Map<String, AssetFamily.Unified>): Boolean =
        AssetFamily.isFolded(row, groups)

    fun isFolded(entry: WalletViewModel.NonEvmUi, groups: Map<String, AssetFamily.Unified>): Boolean =
        AssetFamily.isFolded(entry, groups)
}
