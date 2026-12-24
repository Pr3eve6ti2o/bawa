package com.bawa.wallet.chains

/**
 * EVM chain registry (v1 scope, SPEC.md). RPC endpoints are keyless public
 * endpoints, 2–3 per chain for failover; the client verifies eth_chainId
 * against [chainId] before trusting an endpoint (wrong-network guard).
 * Blockscout base URLs are used by B10 (history) — one explorer per chain.
 */
data class Chain(
    val chainId: Long,
    val name: String,
    val nativeSymbol: String,
    val nativeDecimals: Int = 18,
    val rpcUrls: List<String>,
    val blockscoutBase: String,
    val explorerBase: String,
) {
    companion object {
        val ETHEREUM = Chain(
            chainId = 1,
            name = "Ethereum",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://ethereum-rpc.publicnode.com",
                "https://eth.drpc.org",
                "https://cloudflare-eth.com",
            ),
            blockscoutBase = "https://eth.blockscout.com",
            explorerBase = "https://etherscan.io",
        )
        val BASE = Chain(
            chainId = 8453,
            name = "Base",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://mainnet.base.org",
                "https://base-rpc.publicnode.com",
                "https://base.drpc.org",
            ),
            blockscoutBase = "https://base.blockscout.com",
            explorerBase = "https://basescan.org",
        )
        val ARBITRUM = Chain(
            chainId = 42161,
            name = "Arbitrum One",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://arb1.arbitrum.io/rpc",
                "https://arbitrum-one-rpc.publicnode.com",
            ),
            blockscoutBase = "https://arbitrum.blockscout.com",
            explorerBase = "https://arbiscan.io",
        )
        val OPTIMISM = Chain(
            chainId = 10,
            name = "Optimism",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://mainnet.optimism.io",
                "https://optimism-rpc.publicnode.com",
            ),
            blockscoutBase = "https://explorer.optimism.io", // RC2: optimism.blockscout.com 301s here
            explorerBase = "https://optimistic.etherscan.io",
        )
        val POLYGON = Chain(
            chainId = 137,
            name = "Polygon",
            nativeSymbol = "POL",
            // RECHECK F2: polygon-rpc.com now answers HTTP
            // 401 ("API key disabled, tenant disabled",
            // probed live from the VM 10 Dec 2026), so the
            // working publicnode endpoint leads and the
            // 401 host stays only as a last failover (the
            // RpcClient cooldown/failover already handled
            // it, at the cost of a dead first attempt on
            // every cold call).
            rpcUrls = listOf(
                "https://polygon-bor-rpc.publicnode.com",
                "https://polygon-rpc.com",
            ),
            blockscoutBase = "https://polygon.blockscout.com",
            explorerBase = "https://polygonscan.com",
        )
        val BNB = Chain(
            chainId = 56,
            name = "BNB Chain",
            nativeSymbol = "BNB",
            rpcUrls = listOf(
                "https://bsc-dataseed.bnbchain.org",
                "https://bsc-rpc.publicnode.com",
            ),
            blockscoutBase = "", // RC2: bsc.blockscout.com 404s; honest unavailable
            explorerBase = "https://bscscan.com",
        )
        // B25 additions. RPCs verified live 2 Dec 2026 (eth_chainId
        // matches). Blockscout exists only for zkSync Era and Scroll
        // (via scrollscan.com); the others carry an empty
        // blockscoutBase, which the history layer renders as an
        // explicit "not available on this network" state.
        val AVALANCHE = Chain(
            chainId = 43114,
            name = "Avalanche",
            nativeSymbol = "AVAX",
            rpcUrls = listOf(
                "https://api.avax.network/ext/bc/C/rpc",
                "https://avalanche-c-chain-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://snowtrace.io",
        )
        val LINEA = Chain(
            chainId = 59144,
            name = "Linea",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://rpc.linea.build",
                "https://linea-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://lineascan.build",
        )
        val ZKSYNC = Chain(
            chainId = 324,
            name = "zkSync Era",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://mainnet.era.zksync.io",
                // DEEP-FIX (DL-090): a second endpoint, per
                // the registry's failover doc — VM-probed
                // 8 Dec 2026, eth_chainId 0x144.
                "https://zksync.drpc.org",
            ),
            blockscoutBase = "https://zksync.blockscout.com",
            explorerBase = "https://explorer.zksync.io",
        )
        val SCROLL = Chain(
            chainId = 534352,
            name = "Scroll",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://rpc.scroll.io",
                "https://scroll-rpc.publicnode.com",
            ),
            // DEEP-FIX (DL-091): the two roles now have
            // distinct hosts — VM-probed 8 Dec 2026:
            // scroll.blockscout.com serves the identical
            // Blockscout API v2 contract as scrollscan.com.
            blockscoutBase = "https://scrollscan.com", // RC2: scroll.blockscout.com 301s here
            explorerBase = "https://scrollscan.com",
        )
        val MANTLE = Chain(
            chainId = 5000,
            name = "Mantle",
            nativeSymbol = "MNT",
            rpcUrls = listOf(
                "https://rpc.mantle.xyz",
                "https://mantle-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://mantlescan.xyz",
        )
        val GNOSIS = Chain(
            chainId = 100,
            name = "Gnosis",
            nativeSymbol = "xDAI",
            rpcUrls = listOf(
                "https://rpc.gnosischain.com",
                "https://gnosis-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://gnosisscan.io",
        )

        // UPSTREAM-DATA Batch 2 (A2, 9 Dec 2026): 19 more EVM
        // chains as first-class built-ins. Name / chain ID /
        // native symbol / explorer come from the upstream MIT
        // core data (chains/ImportedChainData.kt, T2); RPCs are
        // keyless public endpoints, each probed live from the
        // VM on 9 Dec 2026 (eth_chainId answered the recorded
        // chain ID — see branches/IMPORTEDB2-evm-chains.md for the
        // full probe record, including the endpoints that
        // were rejected). Upstream RPC endpoints/nodes are excluded
        // everywhere, as in Batch 1. blockscoutBase is set
        // only where a Blockscout v2 instance answered the
        // app's own contract live (stats + the
        // addresses/transactions endpoint); the other fifteen
        // carry "" and the history layer renders the explicit
        // "not available on this network" state (the B25
        // rule). No token-registry entries are added for
        // these chains (then-frozen registry) — their
        // native assets are unpriced until a wrapped contract
        // is arbitrated in a later batch, and swaps fail
        // closed on them (no SpenderPolicy evidence yet —
        // the zkSync/Gnosis precedent). Batch 6 (19 Dec 2026)
        // added verified AAVE/LINK/UNI/USDC/USDT registry
        // members on these chains; natives without a wrapped
        // contract still price via the same-asset reference.
        val SEI = Chain(
            chainId = 1329,
            name = "Sei",
            nativeSymbol = "SEI",
            rpcUrls = listOf(
                "https://evm-rpc.sei-apis.com",
                "https://sei-evm-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://seiscan.io",
        )
        val CELO = Chain(
            chainId = 42220,
            name = "Celo",
            nativeSymbol = "CELO",
            rpcUrls = listOf(
                "https://forno.celo.org",
                "https://celo-rpc.publicnode.com",
            ),
            blockscoutBase = "https://celo.blockscout.com",
            explorerBase = "https://celo.blockscout.com",
        )
        val WORLD = Chain(
            chainId = 480,
            name = "World Chain",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://worldchain-mainnet.g.alchemy.com/public",
                // worldchain.drpc.org answers eth_chainId
                // only — eth_getBalance/eth_call return
                // -32601 there, so it is not a failover
                // endpoint; thirdweb serves the full API.
                "https://480.rpc.thirdweb.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://worldscan.org",
        )
        val SONIC = Chain(
            chainId = 146,
            name = "Sonic",
            nativeSymbol = "S",
            rpcUrls = listOf(
                "https://rpc.soniclabs.com",
                "https://sonic-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://sonicscan.org",
        )
        val BERACHAIN = Chain(
            chainId = 80094,
            name = "Berachain",
            nativeSymbol = "BERA",
            rpcUrls = listOf(
                "https://rpc.berachain.com",
                "https://berachain-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://berascan.com",
        )
        val UNICHAIN = Chain(
            chainId = 130,
            name = "Unichain",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://mainnet.unichain.org",
                "https://unichain-rpc.publicnode.com",
            ),
            blockscoutBase = "https://unichain.blockscout.com",
            explorerBase = "https://uniscan.xyz",
        )
        val MONAD = Chain(
            chainId = 143,
            name = "Monad",
            nativeSymbol = "MON",
            rpcUrls = listOf(
                "https://rpc.monad.xyz",
                "https://monad.drpc.org",
            ),
            blockscoutBase = "",
            explorerBase = "https://monadscan.com",
        )
        val INK = Chain(
            chainId = 57073,
            name = "Ink",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://rpc-gel.inkonchain.com",
                "https://rpc-qnd.inkonchain.com",
            ),
            blockscoutBase = "https://explorer.inkonchain.com",
            // Batch 2 deviation from Upstream's default
            // (57073.routescan.io, 403 to every probe):
            // the canonical Ink explorer, which is also
            // the Blockscout host above.
            explorerBase = "https://explorer.inkonchain.com",
        )
        val ABSTRACT = Chain(
            chainId = 2741,
            name = "Abstract",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://api.mainnet.abs.xyz",
                "https://abstract.drpc.org",
            ),
            blockscoutBase = "",
            explorerBase = "https://abscan.org",
        )
        val XLAYER = Chain(
            chainId = 196,
            name = "X Layer",
            nativeSymbol = "OKB",
            rpcUrls = listOf(
                "https://rpc.xlayer.tech",
                "https://xlayerrpc.okx.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://www.okx.com/web3/explorer/xlayer",
        )
        val PLASMA = Chain(
            chainId = 9745,
            name = "Plasma",
            nativeSymbol = "XPL",
            rpcUrls = listOf(
                "https://rpc.plasma.to",
                "https://9745.rpc.thirdweb.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://plasmascan.to",
        )
        val MANTA = Chain(
            chainId = 169,
            name = "Manta Pacific",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://pacific-rpc.manta.network/http",
                "https://manta-pacific.drpc.org",
            ),
            // RETEST10H: REST API v2 is switched off on this
            // explorer (404 live-probed 16 Dec 2026) — the
            // dead base made NFTs/history fail instead of
            // reading honestly unavailable.
            blockscoutBase = "",
            explorerBase = "https://pacific-explorer.manta.network",
        )
        val OPBNB = Chain(
            chainId = 204,
            name = "opBNB",
            nativeSymbol = "BNB",
            rpcUrls = listOf(
                "https://opbnb-mainnet-rpc.bnbchain.org",
                "https://opbnb-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            // Batch 2 deviation from Upstream's default
            // (opbnb.bscscan.com, unresolvable from the VM):
            // opbnbscan.com answered HTTP 200 live.
            explorerBase = "https://opbnbscan.com",
        )
        val FANTOM = Chain(
            chainId = 250,
            name = "Fantom",
            nativeSymbol = "FTM",
            rpcUrls = listOf(
                "https://rpcapi.fantom.network",
                "https://fantom.drpc.org",
            ),
            blockscoutBase = "",
            explorerBase = "https://explorer.fantom.network",
        )
        // Arc, Robinhood Chain, Stable and Tempo were
        // already directory entries from Batch 1; the
        // four plus HyperEVM below are the "+ others"
        // that take A2's fourteen named chains to
        // nineteen. Tempo's native asset follows Upstream's
        // row (USD, 6 decimals; Upstream records
        // hasNativeAsset = false — the gas token is the
        // USD stablecoin, not a chain-minted asset).
        val ARC = Chain(
            chainId = 5042,
            name = "Arc",
            nativeSymbol = "USDC",
            rpcUrls = listOf(
                "https://rpc.mainnet.arc.io",
                "https://rpc.drpc.mainnet.arc.io",
            ),
            blockscoutBase = "",
            explorerBase = "https://explorer.arc.io",
        )
        val ROBINHOOD = Chain(
            chainId = 4663,
            name = "Robinhood Chain",
            nativeSymbol = "ETH",
            rpcUrls = listOf(
                "https://rpc.mainnet.chain.robinhood.com",
                "https://robinhood.drpc.org",
            ),
            blockscoutBase = "",
            explorerBase = "https://robin.etherscan.io",
        )
        val STABLE = Chain(
            chainId = 988,
            name = "Stable",
            nativeSymbol = "USDT0",
            rpcUrls = listOf(
                "https://rpc.stable.xyz",
                "https://stable.drpc.org",
            ),
            blockscoutBase = "",
            explorerBase = "https://stablescan.xyz",
        )
        val TEMPO = Chain(
            chainId = 4217,
            name = "Tempo",
            nativeSymbol = "USD",
            nativeDecimals = 6,
            rpcUrls = listOf(
                "https://rpc.mainnet.tempo.xyz",
                "https://tempo-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://explore.tempo.xyz",
        )
        val HYPEREVM = Chain(
            chainId = 999,
            name = "HyperEVM",
            nativeSymbol = "HYPE",
            rpcUrls = listOf(
                "https://rpc.hyperliquid.xyz/evm",
                "https://hyperliquid-rpc.publicnode.com",
            ),
            blockscoutBase = "",
            explorerBase = "https://hyperevmscan.io",
        )

        val BUILT_INS: List<Chain> = listOf(
            ETHEREUM, BASE, ARBITRUM, OPTIMISM, POLYGON, BNB,
            AVALANCHE, LINEA, ZKSYNC, SCROLL, MANTLE, GNOSIS,
            // RETEST8H dead-chain removal (Bawa direction):
            // Berachain and Fantom (superseded by Sonic, already
            // built-in) are no longer built-ins. RETEST10H
            // SA-11: definitions live in LEGACY below so stored
            // history renders via byIdOrNull; they are never in
            // ALL/BUILT_INS, so no balances/prices/swaps run.
            SEI, CELO, WORLD, SONIC, UNICHAIN, MONAD,
            INK, ABSTRACT, XLAYER, PLASMA, MANTA, OPBNB,
            ARC, ROBINHOOD, STABLE, TEMPO, HYPEREVM,
        )

        /**
         * User-added custom networks (B25), installed at app start
         * from the wallet-settings prefs. [ALL] is a live view:
         * built-ins first, then customs. Swap deliberately
         * reads [BUILT_INS] instead.
         */
        @Volatile
        var customs: List<Chain> = emptyList()
            private set

        fun installCustoms(list: List<Chain>) {
            // SA-08 migration safety: a stored/user-added
            // network reusing a legacy id (80094/250) installs
            // as a plain generic custom — dead-chain price/
            // swap/market table entries were removed, so it
            // inherits nothing stale; stored history still
            // renders via LEGACY when no custom shadows it.
            customs = list.filter { c -> BUILT_INS.none { it.chainId == c.chainId } }
                .distinctBy { it.chainId }
        }

        val ALL: List<Chain>
            get() = BUILT_INS + customs

        /** Removed built-ins kept read-only for old history. */
        val LEGACY: List<Chain> = listOf(BERACHAIN, FANTOM)

        // DEEP-FIX (DL-089): the throwing byId was removed —
        // an unrecognised chain id in external data must never
        // become a crash (AUD-043). byIdOrNull is the only
        // lookup; callers handle the unknown-chain case.
        fun byIdOrNull(chainId: Long): Chain? =
            ALL.firstOrNull { it.chainId == chainId }
                ?: LEGACY.firstOrNull { it.chainId == chainId }
    }
}
