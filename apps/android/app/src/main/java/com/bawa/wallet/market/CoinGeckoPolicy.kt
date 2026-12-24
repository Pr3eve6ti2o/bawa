package com.bawa.wallet.market

import com.bawa.wallet.nonevm.SplTokens
import com.bawa.wallet.tokens.TokenRegistry

/**
 * Batch 1 (minor12h, audit A): CoinGecko identity — the
 * rescue tier that must be reachable for EVERY token page,
 * not only when a GeckoTerminal pool exists.
 *
 * Two CoinGecko routes, both keyless:
 *  - contract route (`/coins/{platform}/contract/{addr}`),
 *    for any contract on a chain whose asset-platform id is
 *    certain ([PLATFORMS]);
 *  - id route (`/coins/{id}/market_chart`), for an
 *    allowlisted identity: natives (including stable
 *    natives and chains with no DEX coverage), the bundled
 *    registry stables, verified majors/memecoins, known SPL
 *    mints, and non-EVM natives.
 *
 * Identity rule (same as the exchange tier): keyed by
 * (chainId, contract) / mint / native kind, NEVER by symbol
 * string. A fake ERC-20 named "PEPE" must never inherit the
 * real PEPE series; the page-price sanity gate is the
 * second lock, not the first.
 */
object CoinGeckoPolicy {

    /**
     * CoinGecko asset-platform ids by chainId — only chains
     * whose platform id is certain; absent = no contract
     * route (the id route / DEX tiers still apply). Solana
     * is here for search-platform mapping; its contract
     * chart route is not relied on (id route covers the
     * known mints, GT covers the rest).
     */
    val PLATFORMS: Map<Long, String> = mapOf(
        1L to "ethereum", 8453L to "base",
        42161L to "arbitrum-one", 10L to "optimistic-ethereum",
        137L to "polygon-pos", 56L to "binance-smart-chain",
        43114L to "avalanche", 59144L to "linea",
        534352L to "scroll", 5000L to "mantle",
        100L to "xdai", 324L to "zksync",
        42220L to "celo", 146L to "sonic",
        480L to "world-chain", 130L to "unichain",
        1329L to "sei-v2", 999L to "hyperevm",
        196L to "x-layer",
        // Batch 6: platform ids evidenced by CoinGecko's own
        // coin platform listings (chainlink/usd-coin, 19 Dec
        // 2026). HyperEVM's contract platform is "hyperevm"
        // (the usd-coin/chainlink listings), not the native
        // coin's "hyperliquid" — the reverse map below keeps
        // both spellings for search payloads.
        143L to "monad", 57073L to "ink", 2741L to "abstract",
        9745L to "plasma", 204L to "opbnb", 5042L to "arc",
        4663L to "robinhood", 988L to "stable", 4217L to "tempo",
    )

    /** Reverse platform lookup for search payloads. */
    val CHAIN_ID_BY_PLATFORM: Map<String, Long> =
        PLATFORMS.entries.associate { (chainId, platform) -> platform to chainId } +
            ("solana" to MarketService.SOLANA_CHAIN_ID) +
            ("hyperliquid" to 999L)

    /**
     * Native-asset CoinGecko ids by chainId. ETH chains map
     * to "ethereum" (ETH is ETH on every L2 — the same
     * same-asset rule the price reference uses); stable
     * natives map to their dollar token; xDAI to "dai".
     * Custom chains are absent by construction.
     */
    private val NATIVE_IDS: Map<Long, String> = mapOf(
        1L to "ethereum", 8453L to "ethereum", 42161L to "ethereum",
        10L to "ethereum", 59144L to "ethereum", 324L to "ethereum",
        534352L to "ethereum", 480L to "ethereum", 130L to "ethereum",
        57073L to "ethereum", 2741L to "ethereum", 169L to "ethereum",
        4663L to "ethereum",
        56L to "binancecoin", 204L to "binancecoin",
        137L to "polygon-ecosystem-token",
        43114L to "avalanche-2",
        5000L to "mantle",
        196L to "okb",
        100L to "dai",
        1329L to "sei-network",
        42220L to "celo",
        146L to "sonic-3",
        143L to "monad",
        999L to "hyperliquid",
        9745L to "plasma",
        // Stable natives: dollar tokens by construction.
        5042L to "usd-coin", 988L to "tether", 4217L to "usd-coin",
    )

    /**
     * Verified major/memecoin contracts (Ethereum) whose
     * CoinGecko id is certain. Addresses verified against
     * the projects'/CoinGecko's listings 18 Dec 2026
     * (LINK/UNI/AAVE/PEPE/SHIB — see batch-1 ledger).
     */
    private val CONTRACT_IDS: Map<Pair<Long, String>, String> = mapOf(
        (1L to "0x514910771af9ca656af840dff83e8264ecf986ca") to "chainlink",
        (1L to "0x1f9840a85d5af5bf1d1762f925bdaddc4201f984") to "uniswap",
        (1L to "0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9") to "aave",
        (1L to "0x6982508145454ce325ddbe47a25d4ec3d2311933") to "pepe",
        (1L to "0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce") to "shiba-inu",
        (42161L to "0x912ce59144191c1204e64559fe8253a0e49e6548") to "arbitrum",
        (10L to "0x4200000000000000000000000000000000000042") to "optimism",
    )

    /**
     * Bundled-registry stables/wrapped by symbol family: the
     * registry entry IS the identity (digest-pinned), so the
     * id follows from it without hand-copying addresses.
     * Bridged variants (USDC.e, USDT.e, USDT0, USD₮0) are
     * the same dollar asset for chart purposes.
     */
    private fun registryId(chainId: Long, contract: String): String? {
        val info = TokenRegistry.find(chainId, contract) ?: return null
        return when (info.symbol) {
            "USDC", "USDC.e" -> "usd-coin"
            "USDT", "USDT.e", "USDT0", "USD₮0", "USDt", "USD₮" -> "tether"
            // Batch 6 families: registry identity -> CG id,
            // every member chain (bridged .e included).
            "AAVE", "AAVE.e" -> "aave"
            "LINK", "LINK.e" -> "chainlink"
            "UNI", "UNI.e" -> "uniswap"
            "DAI" -> "dai"
            "WETH" -> "ethereum"
            "WBTC" -> "bitcoin"
            "WBNB" -> "binancecoin"
            "WPOL" -> "polygon-ecosystem-token"
            "WAVAX" -> "avalanche-2"
            "WXDAI" -> "dai"
            "WMNT" -> "mantle"
            "ARB" -> "arbitrum"
            "OP" -> "optimism"
            // fixall Batch B: canonical registry members.
            "PEPE" -> "pepe"
            "SHIB" -> "shiba-inu"
            else -> null
        }
    }

    /** The CoinGecko id for one EVM identity, or null. */
    fun idForEvm(chainId: Long, contract: String?): String? =
        if (contract == null) {
            NATIVE_IDS[chainId]
        } else {
            CONTRACT_IDS[chainId to contract.lowercase()]
                ?: registryId(chainId, contract)
        }

    /**
     * Known SPL mints with a certain CoinGecko id. The mint
     * comes from the bundled known-mint table (identity),
     * never from a symbol the token claims.
     */
    fun idForSolanaMint(mint: String): String? {
        val symbol = SplTokens.KNOWN_MINTS[mint]?.first ?: return null
        return when (symbol) {
            "USDC" -> "usd-coin"
            "USDT" -> "tether"
            "wSOL" -> "solana"
            "WIF" -> "dogwifcoin"
            "BONK" -> "bonk"
            "JUP" -> "jupiter-exchange-solana"
            "PYTH" -> "pyth-network"
            "RAY" -> "raydium"
            "ORCA" -> "orca"
            else -> null
        }
    }

    /** One lexicon coin: symbol, name, CoinGecko id. */
    data class LexiconCoin(
        val symbol: String,
        val name: String,
        val id: String,
    )

    /**
     * Batch 5: canonical lexicon for typo resolution.
     * CoinGecko search answers typos with an empty list
     * (live 19 Dec: etherum/bitcon/dogwifht/solanna/
     * chainlnk/pepee all empty), and Dex/GT fuzzy returns
     * the typo clones themselves — so a one/two-edit typo
     * of a major/memecoin resolves locally to its
     * CoinGecko id, then the exact platform route runs.
     * Identity-keyed ids only, never a symbol guess at a
     * contract. Obscure tokens stay unresolvable by typo:
     * honest empty/clones, never a guessed identity.
     */
    val LEXICON: List<LexiconCoin> = listOf(
        LexiconCoin("BTC", "Bitcoin", "bitcoin"),
        LexiconCoin("ETH", "Ethereum", "ethereum"),
        LexiconCoin("SOL", "Solana", "solana"),
        LexiconCoin("USDC", "USD Coin", "usd-coin"),
        LexiconCoin("USDT", "Tether", "tether"),
        LexiconCoin("BNB", "BNB", "binancecoin"),
        LexiconCoin("XRP", "XRP", "ripple"),
        LexiconCoin("DOGE", "Dogecoin", "dogecoin"),
        LexiconCoin("ADA", "Cardano", "cardano"),
        LexiconCoin("LINK", "Chainlink", "chainlink"),
        LexiconCoin("UNI", "Uniswap", "uniswap"),
        LexiconCoin("AAVE", "Aave", "aave"),
        LexiconCoin("PEPE", "Pepe", "pepe"),
        LexiconCoin("SHIB", "Shiba Inu", "shiba-inu"),
        LexiconCoin("WIF", "dogwifhat", "dogwifcoin"),
        LexiconCoin("BONK", "Bonk", "bonk"),
        LexiconCoin("JUP", "Jupiter", "jupiter-exchange-solana"),
        LexiconCoin("PYTH", "Pyth Network", "pyth-network"),
        LexiconCoin("RAY", "Raydium", "raydium"),
        LexiconCoin("ORCA", "Orca", "orca"),
        LexiconCoin("ARB", "Arbitrum", "arbitrum"),
        LexiconCoin("OP", "Optimism", "optimism"),
        LexiconCoin("POL", "Polygon Ecosystem Token", "polygon-ecosystem-token"),
        LexiconCoin("AVAX", "Avalanche", "avalanche-2"),
        LexiconCoin("NEAR", "NEAR Protocol", "near"),
        LexiconCoin("SUI", "Sui", "sui"),
        LexiconCoin("APT", "Aptos", "aptos"),
        LexiconCoin("INJ", "Injective", "injective-protocol"),
        LexiconCoin("TIA", "Celestia", "celestia"),
        LexiconCoin("DAI", "Dai", "dai"),
        LexiconCoin("POPCAT", "Popcat", "popcat"),
        LexiconCoin("MEW", "cat in a dogs world", "cat-in-a-dogs-world"),
        LexiconCoin("FARTCOIN", "Fartcoin", "fartcoin"),
        LexiconCoin("SPX", "SPX6900", "spx6900"),
        LexiconCoin("MOG", "Mog Coin", "mog-coin"),
        LexiconCoin("BRETT", "Brett", "based-brett"),
        LexiconCoin("DEGEN", "Degen", "degen-base"),
        LexiconCoin("TOSHI", "Toshi", "toshi"),
        LexiconCoin("TURBO", "Turbo", "turbo"),
        LexiconCoin("FLOKI", "FLOKI", "floki"),
        LexiconCoin("USELESS", "Useless Coin", "the-useless-coin"),
        LexiconCoin("FWOG", "Fwog", "fwog"),
        LexiconCoin("GIGA", "Gigachad", "gigachad-2"),
        LexiconCoin("LTC", "Litecoin", "litecoin"),
        LexiconCoin("BCH", "Bitcoin Cash", "bitcoin-cash"),
        LexiconCoin("TRX", "TRON", "tron"),
        LexiconCoin("TON", "Toncoin", "the-open-network"),
        LexiconCoin("DOT", "Polkadot", "polkadot"),
        LexiconCoin("ATOM", "Cosmos Hub", "cosmos"),
        LexiconCoin("XLM", "Stellar", "stellar"),
        LexiconCoin("ALGO", "Algorand", "algorand"),
        LexiconCoin("SEI", "Sei", "sei-network"),
        LexiconCoin("MNT", "Mantle", "mantle"),
        LexiconCoin("OKB", "OKB", "okb"),
        LexiconCoin("HYPE", "Hyperliquid", "hyperliquid"),
        LexiconCoin("MON", "Monad", "monad"),
        LexiconCoin("CELO", "Celo", "celo"),
        LexiconCoin("S", "Sonic", "sonic-3"),
    )

    /** Non-EVM native CoinGecko ids by wallet kind. */
    fun idForNonEvmKind(kind: String): String? = when (kind) {
        "BTC" -> "bitcoin"
        "SOL" -> "solana"
        "XRP" -> "ripple"
        "DOGE" -> "dogecoin"
        "ADA" -> "cardano"
        "LTC" -> "litecoin"
        "BCH" -> "bitcoin-cash"
        "DASH" -> "dash"
        "ZEC" -> "zcash"
        "TRX" -> "tron"
        "TON" -> "the-open-network"
        "NEAR" -> "near"
        "XLM" -> "stellar"
        "ALGO" -> "algorand"
        "DOT" -> "polkadot"
        "SUI" -> "sui"
        "APT" -> "aptos"
        "ATOM" -> "cosmos"
        "SEI" -> "sei-network"
        "INJ" -> "injective-protocol"
        "TIA" -> "celestia"
        "OSMO" -> "osmosis"
        "RUNE" -> "thorchain"
        // Mega token-chart live-verified 19 Dec: Noble USDC
        // charts under its IBC-bridged CoinGecko id; CACAO
        // has no CoinGecko listing (search empty) and keeps
        // the honest no-chart state.
        "NOBLE" -> "ibc-bridged-usdc"
        else -> null
    }
}
