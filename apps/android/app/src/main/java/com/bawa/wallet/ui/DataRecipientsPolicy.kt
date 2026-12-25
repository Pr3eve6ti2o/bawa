package com.bawa.wallet.ui

/**
 * RECHECK F2 (WB-24): the data-recipients note, in app.
 *
 * This wallet has no backend, no account and no analytics:
 * nothing is sent to the developer. But a keyless wallet
 * still talks to public infrastructure, and every such
 * operator can see the requester's IP address and the
 * addresses/tokens being queried. Comparison-review item #24 asks
 * for that to be stated where the user can read it; this
 * is the factual list, rendered in Settings → Security &
 * privacy → Privacy. It names categories and the actual
 * operators the shipped code contacts — if a provider is
 * added or removed, this list changes with it.
 */
object DataRecipientsPolicy {

    /** One recipient category: who, and what they can see. */
    data class Recipient(val title: String, val detail: String)

    val RECIPIENTS: List<Recipient> = listOf(
        Recipient(
            "No developer server",
            "This wallet has no backend, no account and no analytics. " +
                "Your keys, recovery phrase and password never leave the device.",
        ),
        Recipient(
            "Blockchain RPC operators",
            "Balances, sends and contract reads go to public RPC endpoints " +
                "for each network (for example PublicNode, dRPC and the " +
                "chains' own public nodes). They can see your IP address, the " +
                "addresses queried and any transaction you broadcast. You can " +
                "point any built-in network at your own node in Settings → Networks.",
        ),
        Recipient(
            "Block explorers and indexers",
            "History and NFT reads go to Blockscout instances (EVM), " +
                "mempool.space and litecoinspace (Bitcoin/Litecoin), Blockchair " +
                "and BlockCypher (Bitcoin Cash, Dogecoin, Dash, Zcash), SoChain " +
                "(Zcash), public Cosmos LCDs, tonapi/toncenter (TON), TronGrid/" +
                "TronScan (Tron), Sui GraphQL, Aptos fullnodes/indexer, Koios " +
                "(Cardano), NEAR public RPC, Stellar Horizon, Algonode " +
                "(Algorand), the XRPL cluster and Polkadot Asset Hub RPC. " +
                "They can see your IP address and the address whose " +
                "history is requested.",
        ),
        Recipient(
            "Price and market sources",
            "Prices and charts come from public exchange market data " +
                "(Binance, Coinbase, Kraken, OKX, Bybit, Bitstamp, MEXC, " +
                "KuCoin, Bitget, Gate, Crypto.com and Bitfinex — the " +
                "wallet asks one at a time and moves to the next if one " +
                "is unavailable), DexScreener, DefiLlama, " +
                "GeckoTerminal and CoinGecko; CACAO's price is read from Mayachain's public " +
                "pool data. These requests name tokens/pairs, not your addresses, " +
                "but the operators can still see your IP address.",
        ),
        Recipient(
            "Collectible indexer (some networks)",
            "On networks whose block explorer can't list collectibles " +
                "(for example Base, Arbitrum, Polygon and BNB Chain, " +
                "and as a fallback on some others), collectible " +
                "holdings are read from OpenSea's public API with a " +
                "per-device instant key. On Ethereum, Avalanche and " +
                "Mantle, Routescan's keyless public API may be asked " +
                "for collectible ownership as a fallback. Solana " +
                "collectibles are read from the public Solana RPC " +
                "(DAS) and Magic Eden's keyless public API. OpenSea, " +
                "Routescan, the Solana RPC and Magic Eden can see " +
                "your IP address and the address whose " +
                "collectibles are requested.",
        ),
        Recipient(
            "NFT marketplaces (empty gallery)",
            "When you hold no collectibles, listed NFTs for sale are " +
                "read from OpenSea (per-device instant key), Magic Eden " +
                "and TON Center (Getgems listings). These requests name " +
                "collections, not your address, but the operators can " +
                "see your IP address. Opening a listing loads that " +
                "marketplace's site in the in-app browser.",
        ),
        Recipient(
            "Swap aggregators",
            "Swap quotes are requested from LI.FI, KyberSwap " +
                "(aggregator-api.kyberswap.com) and Relay on EVM networks, " +
                "gas.zip for native gas refuel quotes, STON.fi for TON " +
                "swap quotes and Jupiter (Solana), with the token pair, " +
                "amount and your address (for the route). The swap itself " +
                "is a transaction you sign on-chain.",
        ),
        Recipient(
            "Address screening",
            "Recipient screening queries GoPlus with the address you are " +
                "about to send to. It never receives your keys or phrase.",
        ),
        Recipient(
            "Name services",
            "Resolving a name (ENS and the other supported name services) " +
                "queries that service's public contracts/endpoints with the " +
                "name you typed.",
        ),
        Recipient(
            "Token icons",
            "Most token and chain icons are bundled in the app. Others may load " +
                "from the Trust Wallet assets and SmolDapp tokenAssets " +
                "repositories on GitHub (raw.githubusercontent.com) and " +
                "DexScreener image hosts, which can see your IP address and " +
                "which token icons were requested.",
        ),
        // BUGFIX B1 (CORE-062): reconciled against every host
        // in app/src/main — the categories below were contacted
        // but unnamed.
        Recipient(
            "Currency exchange rates",
            "Fiat conversion rates come from open.er-api.com. The request " +
                "names only the base currency (USD) — no addresses — but the " +
                "operator can see your IP address.",
        ),
        Recipient(
            "Collectible images and metadata",
            "NFT pictures and descriptions are fetched from the collection's " +
                "own hosts (including the metadata address a contract " +
                "publishes), and from the ipfs.io, dweb.link, " +
                "gateway.pinata.cloud and arweave.net gateways when " +
                "a collection stores them there. Those hosts can see your IP " +
                "address and which collectible was requested.",
        ),
        // FINAL (15 Dec 2026): News (was Learn)/DApp-icon/in-app-browser
        // recipients added so app = privacy policy = data
        // safety; stale "your browser" copy fixed (links load
        // inside the wallet since RECHECK2).
        Recipient(
            "News articles",
            "Live headlines are fetched as RSS feeds from CoinDesk, " +
                "Cointelegraph, Decrypt, The Block, Bitcoin Magazine, " +
                "the Ethereum Foundation, The Defiant, Blockworks, " +
                "DL News, Bankless and Bitcoin Core, and article " +
                "images from those publishers' image hosts. They " +
                "can see your IP address " +
                "and that the feed or image was requested. Searching " +
                "News filters articles already on your device; your " +
                "search text is not sent to the publishers.",
        ),
        Recipient(
            "DApp icons",
            "Discover icons load from each DApp's own website or " +
                "content delivery network. Those hosts can see your IP " +
                "address and which icons were requested.",
        ),
        Recipient(
            "Links you open",
            "DApp, article and block-explorer links open inside the " +
                "wallet's browser unless you choose " +
                "\"Open outside\". That site then sees your IP address " +
                "and whatever you do there, and may store cookies or " +
                "site data on your device, as any website can. A DApp " +
                "site sees your account address only after you approve " +
                "connecting, and chain reads it requests go to the " +
                "network's public RPC endpoints, which can see your IP " +
                "address and the address being read. This app never " +
                "sends any site your keys, phrase or password.",
        ),
    )

    /** The section's opening line, stated before the list. */
    const val INTRO: String =
        "Who can see what when this wallet talks to the network. " +
            "Every request below also reveals your IP address to that operator."
}
