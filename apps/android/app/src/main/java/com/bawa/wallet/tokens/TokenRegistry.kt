package com.bawa.wallet.tokens

import com.bawa.wallet.data.TokenRef

data class TokenInfo(
    val chainId: Long,
    val contract: String,
    val symbol: String,
    val name: String,
    val decimals: Int,
) {
    // DEEP-FIX (DL-108): the ref's contract is normalised to
    // lowercase at this single construction site — every
    // consumer (BalanceService persistence/comparison,
    // PriceService keys) already lowercases before use, and
    // refs are only ever built here, so equality and keying
    // are case-stable by construction.
    fun toRef(): TokenRef = TokenRef(chainId, contract.lowercase(), symbol, decimals)
}

/**
 * Bundled token registry. Every entry is verified live against the chain by
 * TokenRegistryLiveTest (on-chain symbol() + decimals() must match) — an
 * entry that fails verification fails the build's test suite, so this list
 * cannot silently rot or carry a wrong contract.
 */
object TokenRegistry {
    val BUNDLED: List<TokenInfo> = listOf(
        // Ethereum (1)
        TokenInfo(1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", "USDC", "USD Coin", 6),
        TokenInfo(1, "0xdAC17F958D2ee523a2206206994597C13D831ec7", "USDT", "Tether USD", 6),
        TokenInfo(1, "0x6B175474E89094C44Da98b954EedeAC495271d0F", "DAI", "Dai Stablecoin", 18),
        TokenInfo(1, "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", "WETH", "Wrapped Ether", 18),
        TokenInfo(1, "0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599", "WBTC", "Wrapped BTC", 8),
        // BH-102/701 (fixall Batch B): canonical PEPE/SHIB.
        // Contracts are the ones already verified in this
        // tree (CoinGeckoPolicy CONTRACT_IDS / ExchangeChart
        // identity, 18 Dec 2026; bughunt W2/W7/W10 paste and
        // picker evidence). Without registry membership the
        // canonical token ranked below payload-"verified"
        // impostors and wore the Unverified label itself.
        // TokenRegistryLiveTest arbitrates symbol/decimals.
        TokenInfo(1, "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "Pepe", 18),
        TokenInfo(1, "0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce", "SHIB", "SHIBA INU", 18),
        // Base (8453)
        TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6),
        TokenInfo(8453, "0x4200000000000000000000000000000000000006", "WETH", "Wrapped Ether", 18),
        TokenInfo(8453, "0x50c5725949A6F0c72E6C4a641F24049A917DB0Cb", "DAI", "Dai Stablecoin", 18),
        // Arbitrum One (42161)
        TokenInfo(42161, "0xaf88d065e77c8cC2239327C5EDb3A432268e5831", "USDC", "USD Coin", 6),
        // Arbitrum's bridged USDT genuinely reports name/symbol "USD₮0" on-chain (verified live).
        TokenInfo(42161, "0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9", "USD₮0", "USD₮0 (Tether USD, bridged)", 6),
        TokenInfo(42161, "0x82aF49447D8a07e3bd95BD0d56f35241523fBab1", "WETH", "Wrapped Ether", 18),
        TokenInfo(42161, "0x912CE59144191C1204E64559FE8253a0e49E6548", "ARB", "Arbitrum", 18),
        // Optimism (10)
        TokenInfo(10, "0x0b2C639c533813f4Aa9D7837CAf62653d097Ff85", "USDC", "USD Coin", 6),
        TokenInfo(10, "0x94b008aA00579c1307B0EF2c499aD98a8ce58e58", "USDT", "Tether USD", 6),
        TokenInfo(10, "0x4200000000000000000000000000000000000006", "WETH", "Wrapped Ether", 18),
        TokenInfo(10, "0x4200000000000000000000000000000000000042", "OP", "Optimism", 18),
        // Polygon (137)
        TokenInfo(137, "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359", "USDC", "USD Coin", 6),
        // Polygon's bridged USDT likewise reports "USDT0" on-chain (verified live).
        TokenInfo(137, "0xc2132D05D31c914a87C6611C10748AEb04B58e8F", "USDT0", "USDT0 (Tether USD, bridged)", 6),
        TokenInfo(137, "0x7ceB23fD6bC0adD59E62ac25578270cFf1b9f619", "WETH", "Wrapped Ether", 18),
        TokenInfo(137, "0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270", "WPOL", "Wrapped Polygon Ecosystem Token", 18),
        // BNB Chain (56) — note: BSC stablecoins use 18 decimals, unlike other chains.
        TokenInfo(56, "0x55d398326f99059fF775485246999027B3197955", "USDT", "Tether USD", 18),
        TokenInfo(56, "0x8AC76a51cc950d9822D68b83fE1Ad97B32Cd580d", "USDC", "USD Coin", 18),
        TokenInfo(56, "0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173bc095c", "WBNB", "Wrapped BNB", 18),
        // B25 chains (added 2 Dec 2026; every entry arbitrated by
        // TokenRegistryLiveTest against the live chains).
        // Avalanche (43114)
        TokenInfo(43114, "0xB97EF9Ef8734C71904D8002F8b6Bc66Dd9c48a6E", "USDC", "USD Coin", 6),
        // The widely listed "native USDT" address has no code on-chain
        // (verified 2 Dec 2026); the bridged USDT.e is the live one.
        TokenInfo(43114, "0xc7198437980c041c805A1EDcbA50c1Ce5db95118", "USDT.e", "Tether USD (bridged)", 6),
        TokenInfo(43114, "0xB31f66AA3C1e785363F0875A1B74E27b85FD66c7", "WAVAX", "Wrapped AVAX", 18),
        // Linea (59144)
        TokenInfo(59144, "0x176211869cA2b568f2A7D4EE941E073a821EE1ff", "USDC", "USD Coin", 6),
        TokenInfo(59144, "0xe5D7C2a44FfDDf6b295A15c148167daaAf5Cf34f", "WETH", "Wrapped Ether", 18),
        // zkSync Era (324)
        TokenInfo(324, "0x5AEa5775959fBC2557Cc8789bC1bf90A239D9a91", "WETH", "Wrapped Ether", 18),
        // Bridged USDC.e — the native-USDC candidate address has no
        // code on-chain (verified 2 Dec 2026).
        TokenInfo(324, "0x3355df6D4c9C3035724Fd0e3914dE96A5a83aaf4", "USDC.e", "USD Coin (bridged)", 6),
        // Scroll (534352)
        TokenInfo(534352, "0x5300000000000000000000000000000000000004", "WETH", "Wrapped Ether", 18),
        TokenInfo(534352, "0x06eFdBFf2a14a7c8E15944D1F4A48F9F95F663A4", "USDC", "USD Coin", 6),
        // Mantle (5000) — the B25 pass found no verified WMNT
        // and native MNT stayed unpriced. RP2-7 re-arbitration
        // (5 Dec 2026): 0x78c1b0…f4cb8 is attested as WMNT /
        // "Wrapped Mantle" / 18 by three independent sources
        // (DexScreener Mantle pair data, GeckoTerminal's token
        // record, CoinGecko's wrapped-mantle platform listing),
        // its EIP-55 casing verified against a vector-checked
        // Keccak implementation; direct RPC arbitration from
        // the investigating machine timed out on both bundled
        // Mantle endpoints, so the binding on-chain check is
        // TokenRegistryLiveTest, as for every entry here.
        TokenInfo(5000, "0x09Bc4E0D864854c6aFB6eB9A9cdF58aC190D0dF9", "USDC", "USD Coin", 6),
        TokenInfo(5000, "0x78c1b0C915c4FAA5FffA6CAbf0219DA63d7f4cb8", "WMNT", "Wrapped Mantle", 18),
        // Gnosis (100)
        TokenInfo(100, "0xe91D153E0b41518A2Ce8Dd3D7944Fa863463a97d", "WXDAI", "Wrapped XDAI", 18),
        TokenInfo(100, "0xDDAfbb505ad214D7b80b1f830fcCc89B60fb7A83", "USDC", "USD Coin", 6),
        // Batch 6 (minor12h, 19 Dec 2026): AAVE/LINK/UNI families
        // + USDC/USDT on World/Linea/Gnosis/Sonic and every other
        // built-in chain with a verified member. Candidates came
        // from CoinGecko platform listings and/or the LI.FI token
        // list; every entry below was verified on-chain
        // (symbol()/decimals()/name() eth_call, totalSupply > 0
        // unless both listings agreed and the supply read alone
        // failed). Rejected: CG's BSC/Polygon UNI contract is
        // NUNI (synthetic), UNI on Celo/X Layer has zero supply,
        // LINK on Unichain conflicts between listings, LINK on
        // World name() unread, Arc/Stable/Tempo stable contracts
        // are native-asset interfaces (double-count risk).
        // Record: minor12h/batch6/verified-candidates.json.
        // AAVE family
        TokenInfo(1, "0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9", "AAVE", "Aave", 18),
        TokenInfo(10, "0x76fb31fb4af56892a25e32cfc43de717950c9278", "AAVE", "Aave", 18),
        TokenInfo(56, "0xfb6115445bff7b52feb98650c87f44907e58f802", "AAVE", "Aave", 18),
        TokenInfo(100, "0xDF613aF6B44a31299E48131e9347F034347E2F00", "AAVE", "Aave", 18),
        TokenInfo(130, "0x02a24C380dA560E4032Dc6671d8164cfbEEAAE1e", "AAVE", "Aave", 18),
        TokenInfo(137, "0xd6df932a45c0f255f85145f286ea0b292b21c90b", "AAVE", "Aave", 18),
        TokenInfo(8453, "0x63706e401c06ac8513145b7687a14804d17f814b", "AAVE", "Aave", 18),
        TokenInfo(42161, "0xba5ddd1f9d7f570dc94a51479a000e3bce967196", "AAVE", "Aave", 18),
        TokenInfo(43114, "0x63a72806098bd3d9520cc43356dd78afe5d386d9", "AAVE.e", "Aave (bridged)", 18),
        // LINK family
        TokenInfo(1, "0x514910771af9ca656af840dff83e8264ecf986ca", "LINK", "Chainlink", 18),
        TokenInfo(10, "0x350a791bfc2c21f9ed5d10980dad2e2638ffa7f6", "LINK", "Chainlink", 18),
        TokenInfo(56, "0xf8a0bf9cf54bb92f17374d9e9a321e6a111a51bd", "LINK", "Chainlink", 18),
        TokenInfo(100, "0xe2e73a1c69ecf83f464efce6a5be353a37ca09b2", "LINK", "Chainlink", 18),
        TokenInfo(137, "0x53e0bca35ec356bd5dddfebbd1fc0fd03fabad39", "LINK", "Chainlink", 18),
        TokenInfo(143, "0x76f257b1dda5cc71bee4ef637fbdde4c801310a9", "LINK", "Chainlink", 18),
        TokenInfo(146, "0x71052bae71c25c78e37fd12e5ff1101a71d9018f", "LINK", "Chainlink", 18),
        TokenInfo(196, "0x8af9711b44695a5a081f25ab9903ddb73acf8fa9", "LINK", "Chainlink", 18),
        TokenInfo(204, "0x99f0d88b81b758ab07e22c7aba00e0121a882dea", "LINK", "Chainlink", 18),
        TokenInfo(324, "0x52869bae3e091e36b0915941577f2d47d8d8b534", "LINK", "Chainlink", 18),
        TokenInfo(988, "0x985fb0821eef0056ec26dd8b33dc61b9415b7f4b", "LINK", "Chainlink", 18),
        TokenInfo(999, "0x1ac2ee68b8d038c982c1e1f73f596927dd70de59", "LINK", "Chainlink", 18),
        TokenInfo(1329, "0x71052bae71c25c78e37fd12e5ff1101a71d9018f", "LINK", "Chainlink", 18),
        TokenInfo(2741, "0x2ea38d6cdb6774992d4a62fe622f4405663729dd", "LINK", "Chainlink", 18),
        TokenInfo(4217, "0x15c03488b29e27d62baf10e30b0c474bf60e0264", "LINK", "Chainlink", 18),
        TokenInfo(4663, "0x492641f648a4986844848e0befe66d14817bce34", "LINK", "Chainlink", 18),
        TokenInfo(5000, "0xfe36cf0b43aae49fbc5cfc5c0af22a623114e043", "LINK", "Chainlink", 18),
        TokenInfo(5042, "0x76a443768a5e3b8d1aed0105fc250877841deb40", "LINK", "Chainlink", 18),
        TokenInfo(8453, "0x88fb150bdc53a65fe94dea0c9ba0a6daf8c6e196", "LINK", "Chainlink", 18),
        TokenInfo(9745, "0x76a443768a5e3b8d1aed0105fc250877841deb40", "LINK", "Chainlink", 18),
        TokenInfo(42161, "0xf97f4df75117a78c1a5a0dbb814af92458539fb4", "LINK", "Chainlink", 18),
        TokenInfo(42220, "0xd07294e6e917e07dfdcee882dd1e2565085c2ae0", "LINK", "Chainlink", 18),
        TokenInfo(43114, "0x5947bb275c521040051d82396192181b413227a3", "LINK.e", "Chainlink (bridged)", 18),
        TokenInfo(57073, "0x71052bae71c25c78e37fd12e5ff1101a71d9018f", "LINK", "Chainlink", 18),
        TokenInfo(59144, "0xa18152629128738a5c081eb226335fed4b9c95e9", "LINK", "Chainlink", 18),
        TokenInfo(534352, "0x548c6944cba02b9d1c0570102c89de64d258d3ac", "LINK", "Chainlink", 18),
        // UNI family
        TokenInfo(1, "0x1f9840a85d5af5bf1d1762f925bdaddc4201f984", "UNI", "Uniswap", 18),
        TokenInfo(10, "0x6fd9d7ad17242c41f7131d257212c54a0e816691", "UNI", "Uniswap", 18),
        TokenInfo(56, "0xBf5140A22578168FD562DCcF235E5D43A02ce9B1", "UNI", "Uniswap", 18),
        TokenInfo(100, "0x4537e328bf7e4efa29d05caea260d7fe26af9d74", "UNI", "Uniswap", 18),
        TokenInfo(130, "0x8f187aa05619a017077f5308904739877ce9ea21", "UNI", "Uniswap", 18),
        TokenInfo(137, "0xb33EaAd8d922B1083446DC23f610c2567fB5180f", "UNI", "Uniswap", 18),
        TokenInfo(480, "0x6fd31f56eb971113bea12c5883dec68337b3b7b5", "UNI", "Uniswap", 18),
        TokenInfo(4663, "0xf177d86a28b520e3e396e4f3b96cd8e72d7dabd8", "UNI", "Uniswap", 18),
        TokenInfo(8453, "0xc3de830ea07524a0761646a6a4e4be0e114a3c83", "UNI", "Uniswap", 18),
        TokenInfo(42161, "0xfa7f8980b0f1e64a2062791cc3b0871572f1f7f0", "UNI", "Uniswap", 18),
        TokenInfo(43114, "0x8ebaf22b6f053dffeaf46f4dd9efa95d89ba8580", "UNI.e", "Uniswap (bridged)", 18),
        // USDC family
        TokenInfo(10, "0x7F5c764cBc14f9669B88837ca1490cCa17c31607", "USDC", "USD Coin (bridged)", 6),
        TokenInfo(100, "0x2a22f9c3b484c3629090FeED35F17Ff8F88f76F0", "USDC.e", "USD Coin (bridged)", 6),
        TokenInfo(130, "0x078d782b760474a361dda0af3839290b0ef57ad6", "USDC", "USD Coin", 6),
        TokenInfo(137, "0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174", "USDC", "USD Coin (bridged)", 6),
        TokenInfo(143, "0x754704bc059f8c67012fed69bc8a327a5aafb603", "USDC", "USD Coin", 6),
        TokenInfo(146, "0x29219dd400f2bf60e5a23d13be72b486d4038894", "USDC", "USD Coin", 6),
        TokenInfo(196, "0xb6ceceab302e2e4948951ee7843fc24e92933061", "USDC", "USD Coin", 6),
        TokenInfo(324, "0x1d17cbcf0d6d143135ae902365d2e5e2a16538d4", "USDC", "USD Coin", 6),
        TokenInfo(480, "0x79a02482a880bce3f13e09da970dc34db4cd24d1", "USDC", "USD Coin", 6),
        TokenInfo(999, "0xb88339cb7199b77e23db6e890353e22632ba630f", "USDC", "USD Coin", 6),
        TokenInfo(1329, "0xe15fc38f6d8c56af07bbcbe3baf5708a2bf42392", "USDC", "USD Coin", 6),
        TokenInfo(9745, "0x2d661c89d812261039af9764eceaaee884f5f67f", "USDC", "USD Coin", 6),
        TokenInfo(42161, "0xFF970A61A04b1cA14834A43f5dE4533eBDDB5CC8", "USDC", "USD Coin (bridged)", 6),
        TokenInfo(42220, "0xceba9300f2b948710d2653dd7b07f33a8b32118c", "USDC", "USD Coin", 6),
        TokenInfo(43114, "0xA7D7079b0FEaD91F3e65f86E8915Cb59c1a4C664", "USDC.e", "USD Coin (bridged)", 6),
        TokenInfo(57073, "0x2d270e6886d130d724215a266106e6832161eaed", "USDC", "USD Coin", 6),
        TokenInfo(57073, "0xF1815bd50389c46847f0Bda824eC8da914045D14", "USDC.e", "USD Coin (bridged)", 6),
        // USDT family
        TokenInfo(10, "0x01bFF41798a0BcF287b996046Ca68b395DbC1071", "USD₮0", "USD₮0 (Tether USD, bridged)", 6),
        TokenInfo(100, "0x4ECaBa5870353805a9F068101A40E0f32ed605C6", "USDT", "Tether USD", 6),
        TokenInfo(143, "0xe7cd86e13AC4309349F30B3435a9d337750fC82D", "USDT0", "USDT0 (Tether USD, bridged)", 6),
        TokenInfo(146, "0x6047828dc181963ba44974801FF68e538dA5eaF9", "USDT", "Tether USD", 6),
        TokenInfo(196, "0x1E4a5963aBFD975d8c9021ce480b42188849D41d", "USDT", "Tether USD", 6),
        TokenInfo(324, "0x493257fD37EDB34451f62EDf8D2a0C418852bA4C", "USDT", "Tether USD", 6),
        TokenInfo(1329, "0xB75D0B03c06A926e488e2659DF1A861F860bD3d1", "USDT", "Tether USD (bridged)", 6),
        TokenInfo(5000, "0x201EBa5CC46D216Ce6DC03F6a759e8E766e956aE", "USDT", "Tether USD", 6),
        TokenInfo(5000, "0x779Ded0c9e1022225f8E0630b35a9b54bE713736", "USDT0", "USDT0 (Tether USD, bridged)", 6),
        TokenInfo(8453, "0xfde4C96c8593536E31F229EA8f37b2ADa2699bb2", "USDT", "Tether USD", 6),
        TokenInfo(9745, "0xB8CE59FC3717ada4C02eaDF9682A9e934F625ebb", "USDT0", "USDT0 (Tether USD, bridged)", 6),
        TokenInfo(42220, "0x48065fbbe25f71c9282ddf5e1cd6d6a887483d5e", "USD₮", "Tether USD (bridged)", 6),
        TokenInfo(43114, "0x9702230a8ea53601f5cd2dc00fdbc13d4df4a8c7", "USDt", "Tether USD", 6),
        TokenInfo(59144, "0xA219439258ca9da29E9Cc4cE5596924745e12B93", "USDT", "Tether USD", 6),
        TokenInfo(534352, "0xf55BEC9cafDbE8730f096Aa55dad6D22d44099Df", "USDT", "Tether USD", 6),
    )

    init {
        // B17 digest pin: fail closed if the bundled registry is altered.
        com.bawa.wallet.data.DigestPins.verifyRegistry(BUNDLED)
    }

    fun forChain(chainId: Long): List<TokenInfo> = BUNDLED.filter { it.chainId == chainId }

    fun find(chainId: Long, contract: String): TokenInfo? =
        BUNDLED.firstOrNull { it.chainId == chainId && it.contract.equals(contract, ignoreCase = true) }
}
