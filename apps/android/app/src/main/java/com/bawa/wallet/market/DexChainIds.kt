package com.bawa.wallet.market

/**
 * DEEP-FIX (DL-133): the ONE DexScreener chain-id map. Before,
 * PriceService and MarketService each carried an identical
 * private copy — two places to drift when a chain is added.
 * Both now read this map (each keeps its existing access
 * shapes: forward lookup, reverse lookup, dexChain()).
 */
object DexChainIds {

    /**
     * UPSTREAM-DATA Batch 2 (A2, 9 Dec 2026): DexScreener
     * slugs for the nineteen new built-ins, each verified
     * live from the VM (token-pairs or search returning
     * pairs with that chainId — see
     * branches/IMPORTEDB2-evm-chains.md). Two chains have NO
     * verified DexScreener slug and stay out: X Layer
     * (no pairs surface for any probe), Tempo (only
     * other chains' TEMPO tokens
     * surface). Their tokens price through the
     * GeckoTerminal fallback where one exists, else
     * honest absence. Slug quirks: Sei is "seiv2",
     * HyperEVM is "hyperevm" (not "hyperliquid").
     */
    val BY_CHAIN: Map<Long, String> = mapOf(
        1L to "ethereum", 8453L to "base", 42161L to "arbitrum",
        10L to "optimism", 137L to "polygon", 56L to "bsc",
        43114L to "avalanche", 59144L to "linea", 324L to "zksync",
        534352L to "scroll", 5000L to "mantle", 100L to "gnosis",
        1329L to "seiv2", 42220L to "celo", 480L to "worldchain",
        146L to "sonic", 130L to "unichain",
        143L to "monad", 57073L to "ink", 2741L to "abstract",
        9745L to "plasma", 169L to "manta", 204L to "opbnb",
        5042L to "arc", 4663L to "robinhood", 988L to "stable",
        999L to "hyperevm",
    )

    val BY_DEX: Map<String, Long> =
        BY_CHAIN.entries.associate { (chainId, dex) -> dex to chainId }
}
