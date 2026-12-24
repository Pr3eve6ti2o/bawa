package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.MathContext

/**
 * RECHECK F2: the CACAO USD price. CACAO has no Binance
 * pair (probed 9 Dec 2026: "Invalid symbol") and no
 * trustworthy CoinGecko id (probed 10 Dec 2026: the
 * `cacao` simple-price id answers a figure but
 * `/coins/cacao` is "coin not found" — an unidentifiable
 * asset, never priced from). The keyless source that
 * does exist is Mayachain's own liquidity: the
 * ETH.USDC pool on mayanode (the CACAO fallback host)
 * prices CACAO against USDC directly.
 *
 * Maya pool accounting (probed live 10 Dec 2026, cross-
 * checked against the BTC.BTC and ETH.ETH pools, which
 * imply the same CACAO price within pool spread):
 * `balance_cacao` is in 10-decimal CACAO base units and
 * `balance_asset` is normalised to 8 decimals for every
 * asset (the THORChain convention), whatever the asset's
 * native decimals. So for a USD-stable pool:
 *   price = (balance_asset / 10^8) / (balance_cacao / 10^10)
 * The probed pool implied ≈ $0.080/CACAO.
 *
 * Fail-closed: a non-Available pool, a missing figure, or
 * a non-positive balance yields null (unpriced, honestly)
 * — never a stale or invented price. No 24h change is
 * claimed: the pool gives a spot figure only.
 */
object MayaPrice {

    const val POOL_URL: String =
        "https://mayanode.mayachain.info/mayachain/pool/" +
            "ETH.USDC-0XA0B86991C6218B36C1D19D4A2E9EB0CE3606EB48"

    /** The CACAO spot price in USD, or null when unreadable. */
    suspend fun cacaoUsd(): BigDecimal? = runCatching {
        val root = NonEvmHttp.parse(NonEvmHttp.getText(POOL_URL)).jsonObject
        parsePoolPrice(root)
    }.getOrNull()

    fun parsePoolPrice(root: JsonObject): BigDecimal? {
        if (root["status"]?.jsonPrimitive?.content != "Available") return null
        val balanceCacao = root["balance_cacao"]?.jsonPrimitive?.content
            ?.toBigDecimalOrNull() ?: return null
        val balanceAsset = root["balance_asset"]?.jsonPrimitive?.content
            ?.toBigDecimalOrNull() ?: return null
        if (balanceCacao.signum() <= 0 || balanceAsset.signum() <= 0) return null
        val usd = balanceAsset.movePointLeft(8)
        val cacao = balanceCacao.movePointLeft(10)
        val price = usd.divide(cacao, MathContext(12))
        // Sanity band: a pool read implying a price outside
        // a cent-to-$1000 range is a shape change, not a
        // price — refuse it rather than publish nonsense.
        if (price < BigDecimal("0.001") || price > BigDecimal("1000")) return null
        return price
    }
}
