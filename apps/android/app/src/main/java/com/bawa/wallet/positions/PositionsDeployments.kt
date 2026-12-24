package com.bawa.wallet.positions

/**
 * G29: the DeFi positions allowlist — the ONLY deployments the
 * positions reader will ever call. Scoped per the gap audit's
 * F4 / GPT-04 §3 model: Aave v3 Core lending, Lido stETH/wstETH
 * and Uniswap v3 liquidity NFTs, all on Ethereum mainnet. Other
 * markets, networks and protocols are not read at all, and the
 * Positions screen's coverage line says exactly that.
 *
 * Every address here is arbitrated on-chain in the VM stage
 * (code exists at the address + a live read through the
 * production path — the TokenRegistryLiveTest discipline); the
 * function selectors are pinned against their signatures by a
 * keccak test (PositionsCodecTest), so a misremembered selector
 * fails the unit suite rather than the user.
 */
object PositionsDeployments {

    /** Aave v3 Pool, Ethereum Core market. */
    const val AAVE_V3_POOL = "0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2"

    /** Aave v3 RewardsController (claimable incentives read). */
    const val AAVE_REWARDS_CONTROLLER = "0x8164Cc65827dcFe994AB23944CBC90e0aa80bFcb"

    /** Lido stETH (rebasing). */
    const val STETH = "0xae7ab96520DE3A18E5e111B5EaAb095312D7fE84"

    /** Lido wstETH (wrapped, conversion-rate accrual). */
    const val WSTETH = "0x7f39C581F595B53c5cb19bD0b3f8dA6c935E2Ca0"

    /** Uniswap v3 NonfungiblePositionManager. */
    const val UNISWAP_V3_NPM = "0xC36442b4a4522E871399CD717ABDD847Ab11FE88"

    /** Uniswap v3 Factory (pool lookup by token pair + fee). */
    const val UNISWAP_V3_FACTORY = "0x1F98431c8aD98523631AE4a59f267346ea31F984"

    /**
     * Contracts whose value the positions layer reads as a
     * position rather than a plain token balance — the
     * count-once set (GPT-04 §3: exclusion is by contract
     * address, never by symbol). Aave receipt/debt tokens are
     * per-reserve and discovered at read time; the static part
     * of the set is the two Lido wrappers plus the Uniswap v3
     * position NFT contract (whose NFTs the B26 gallery lists
     * as collectibles — the gallery carries no valuation, so
     * nothing is double-counted there; the positions layer is
     * the only place an LP NFT is valued).
     */
    val POSITION_CONTRACTS: Set<String> = setOf(
        STETH.lowercase(),
        WSTETH.lowercase(),
        UNISWAP_V3_NPM.lowercase(),
    )

    /**
     * Display names for the wrapper contracts, for the
     * count-once notice (the Lido pair is not in the token
     * registry, so the registry cannot name them).
     */
    val WRAPPER_SYMBOLS: Map<String, String> = mapOf(
        STETH.lowercase() to "stETH",
        WSTETH.lowercase() to "wstETH",
    )

    /** Display names used by the "Couldn't check … · Retry" rows. */
    const val AAVE_NAME = "Aave v3"
    const val LIDO_NAME = "Lido"
    const val UNISWAP_NAME = "Uniswap v3"
}
