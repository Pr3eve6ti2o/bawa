package com.bawa.wallet.tokens

/**
 * CORE-065: bundled top-token icons + cache-first loading.
 *
 * What is bundled today, with provenance: the twelve chain
 * logos and the BTC/SOL brand marks (byte-for-byte Trust
 * Wallet assets, CHAIN-LOGO-MAPPING.md). Wrapped-native
 * tokens (WETH/WBNB/…) resolve to their chain's bundled
 * mark — the same mark the native row shows.
 *
 * What is NOT bundled, honestly: USDC/USDT/DAI-class token
 * PNGs. Bundling them requires the same provenance process
 * as the chain logos (byte-for-byte from the Trust Wallet
 * assets repo, hashes recorded) — copying artwork from a
 * research clone or redrawing a brand mark would break the
 * no-invented-logo rule. [TOP_TOKENS] is the exact manifest
 * to fetch; until then those tokens load cache-first
 * (below) and work offline after first fetch.
 *
 * Cache-first order ([candidates]): bundled mark, then the
 * Coil disk/memory cache (explicit ENABLED policies in the
 * TokenIcon request — a cached icon never revalidates over
 * the network), then the Trust Wallet CDN, then the
 * DexScreener image, then the initials avatar. The avatar
 * is the honest fallback, never a fabricated logo.
 */
object BundledTokenIcons {

    /** Manifest of top tokens to bundle once provenance-verified. */
    val TOP_TOKENS: List<String> = listOf(
        "USDC", "USDT", "DAI", "WETH", "WBTC", "ARB", "OP", "WPOL",
    )

    /** Wrapped-native symbol -> chainId whose bundled logo it shares. */
    private val WRAPPED_NATIVE: Map<String, Long> = mapOf(
        "WETH" to 1L, "WBNB" to 56L, "WPOL" to 137L,
        "WAVAX" to 43114L, "WMNT" to 5000L, "WXDAI" to 100L,
    )

    /**
     * The bundled chain-logo chainId for [symbol] on
     * [chainId], or null when no bundled mark exists and
     * the cache/network chain must serve it.
     */
    fun bundledChainLogoFor(symbol: String, chainId: Long): Long? =
        WRAPPED_NATIVE[symbol.uppercase()]?.takeIf { it == chainId || symbol.equals("WETH", true) }

    /**
     * Canonical registry-token families with one bundled logo
     * each (Makeover V, token-icons-research.md). Resolved by
     * (chainId, contract) through the verified registry —
     * never by runtime symbol, so a scam token calling itself
     * USDC gets the avatar, not the USDC mark. Bridged
     * variants map to their family mark; row text carries the
     * variant.
     */
    enum class TokenFamily { USDC, USDT, DAI, WBTC, ARB, OP }

    fun familyFor(chainId: Long, contract: String?): TokenFamily? {
        if (contract == null) return null
        val info = TokenRegistry.find(chainId, contract) ?: return null
        return when (info.symbol) {
            "USDC", "USDC.e" -> TokenFamily.USDC
            "USDT", "USDT0", "USD₮0", "USDT.e", "USDt", "USD₮" -> TokenFamily.USDT
            "DAI" -> TokenFamily.DAI
            "WBTC" -> TokenFamily.WBTC
            "ARB" -> TokenFamily.ARB
            "OP" -> TokenFamily.OP
            else -> null
        }
    }

    enum class Source { BUNDLED, CACHE, CDN, DEX, AVATAR }

    /** The cache-first source order for one token row. */
    fun candidates(
        symbol: String,
        chainId: Long,
        contract: String?,
        cdnUrl: String?,
        dexImageUrl: String?,
    ): List<Source> = buildList {
        if (contract == null || bundledChainLogoFor(symbol, chainId) != null || familyFor(chainId, contract) != null) add(Source.BUNDLED)
        add(Source.CACHE)
        if (!cdnUrl.isNullOrBlank()) add(Source.CDN)
        if (!dexImageUrl.isNullOrBlank()) add(Source.DEX)
        add(Source.AVATAR)
    }

    /** Whether [symbol] is on the to-bundle manifest but not yet bundled. */
    fun awaitingBundledAsset(symbol: String): Boolean =
        symbol.uppercase() in TOP_TOKENS && symbol.uppercase() !in WRAPPED_NATIVE
}
