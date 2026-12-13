# Free or Paid — the whole guide, both ways

> **Written:** 2026-12-05, Bawa UI + Docs 20h programme, Lane D (docs), hands-on, 0 Sol calls.
> **Checked against:** the code at main `e3b89f10` (`apps/web/src/wallet/chains.ts`, `apps/web/src/wallet/adapters/`, `registry/chains.json`, `registry/capabilities.json`) and the live wallet (live site serves `index-C4hFKQHl.js`).
> **Folded in 2026-12-05 (Lane DF):** Lane R research record — the gas-fee-optimizer verdict (§2.4) and the DeFiLlama Free rows (§2.9). The CoinGecko, DexScreener, Etherscan-free-tier, Ankr and NodeReal rows were verified against R and needed no change. awesome-coins and Luxas do not appear in this guide; their negative verdicts are recorded in Sources, and the per-finding record is in the Lane DF section report.
> **What this guide is:** every step of building and running a Bawa wallet, written twice — once for someone with no money to spend (Free) and once for someone who can pay (Paid). No step ends in a dead end. No step says "sign up for X" without saying whether X is free.
> **Prices and limits:** every figure names its check date. A figure older than its check date, or changed on the provider's page, needs a re-check before you rely on it. Never pay from a figure in this guide without opening the provider's own pricing page first.
> **Rule this guide follows:** one home per fact. The full tier detail for each service lives where a reader of that service looks — RPCs in [docs/13](13-wallet-app-architecture/README.md#live-services-the-app-is-built-from), history indexers in [docs/06](06-tracking/README.md#3-rpc-is-not-an-indexer), prices in [ADR-0007](adr/0007-price-feed-provider.md). This guide summarises those entries and links to them; it does not copy their numbers a second time. The one thing that lives only here is the per-chain decision table (§3): one row per payable chain, Free and Paid side by side.

## Who this guide is for

This guide is for a reader who builds or runs a Bawa wallet and needs every step written twice — once for someone with no money to spend (Free) and once for someone who can pay (Paid). After reading it you will be able to choose in 30 seconds, read the per-service decision tables, find your chain in the per-chain table, understand the five blocked chains and the BSC/Base lesson, copy the setup, and know what the live wallet actually uses — and the re-check rule that governs every figure.

**How to read the figures.** Every figure names its check date. A figure older than its check date, or changed on the provider's page, needs a re-check before you rely on it. Never pay from a figure in this guide without opening the provider's own pricing page first. This guide summarises the tier entries and links to them; it does not copy their numbers a second time. The one thing that lives only here is the per-chain decision table (§3).

**Scope.** This guide covers free and paid options per chain and per service for the 33 payable chains. It does not cover derivation, signing or the app architecture — those live in [docs/01](01-fundamentals/README.md), [docs/09](09-signing-and-hardware/README.md) and [docs/13](13-wallet-app-architecture/README.md). No step ends in a dead end, and no step says "sign up for X" without saying whether X is free.

## Words used in this guide

In this section you will find the words used in this guide, RPC, indexer, keyless, free key, paid, CU/credits, rate limit, SLA, CORS and self-host, defined in short before they are used.

Short meanings first. Every other word in this guide is plain English.

- **RPC.** A server that answers questions about the chain right now: "what is this address's balance?", "what is the latest block?". You send it a request, it sends back an answer. Every wallet needs one per chain.
- **Indexer / explorer API.** A server that remembers the past: "what transactions did this address ever make?" A plain RPC cannot answer that well, so wallets ask an indexer instead. An explorer website (Etherscan, Blockscout, mempool.space) usually runs one.
- **Keyless.** No account, no key, no sign-up. You just call the endpoint. Free, but the provider can throttle you (slow you down or refuse) with no warning and no one to complain to.
- **Free key.** You create a free account, get a key, and send it with each call. Still free, but with a higher limit — and the provider knows who you are.
- **Paid.** You pay money, monthly or per use, for a higher limit, a promise of uptime (an SLA), or a chain the free tier does not cover.
- **CU / credits.** How some providers count usage. One call can cost many units. A "10M CU/month" tier is not 10 million calls.
- **Rate limit.** How many calls you may make in a time window. Past it, calls fail (usually HTTP 429) until the window resets.
- **SLA.** A written promise of uptime, only on paid plans. Free tiers have no SLA: nobody owes you anything when the endpoint is down.
- **CORS.** A browser rule: a web page may only call a server that allows it. An endpoint that works from `curl` can still be blocked in a browser. The wallet runs in a browser, so CORS matters here.
- **Self-host.** Run the software yourself on your own server. Free in licence terms; you pay the server bill and the work of keeping it running.

Next: the one rule.

## The one rule

In this section you will learn the one rule: never write, or follow, a single generic 'use an RPC' line. Each chain and each service gets its own free, paid, limit and fallback.

Never write, or follow, a single generic "use an RPC" line. For each chain and each service, this guide says which option is free, which is paid, what the limit is, and what to do when the free tier runs out. The reason is the BSC and Base lesson (§5): what is free on one chain is paid on another. A generic line hides exactly the fact that decides whether your wallet works.

Next: choosing in 30 seconds.

## 1. Choose in 30 seconds

In this section you will learn to choose in 30 seconds: three questions, and the tables do the rest.

Answer three questions. The tables below do the rest.

1. **Are you spending money?** No → start on the Free column of every table. Yes → read the Paid column for the services you will lean on hardest (usually history first, then RPC, then prices).
2. **Which chains?** Find each chain in the per-chain table (§3). A chain you need that is not in §3 is either balance-only (the five blocked chains, §4) or derive-only (an address with no live data at all — see [docs/02](02-chains/README.md)).
3. **What breaks first?** For a personal wallet, history breaks first: free history indexers are the tightest free tier. For a wallet many people use, prices break first: the keyless CoinGecko pool is shared with the whole internet. Plan the paid step for the thing that breaks first, not for everything at once.

Next: the per-service decision tables.

## 2. Per-service decision tables

In this section you will find the per-service decision tables — RPC, history and explorer API, price feed, gas, token list and verification, swap quotes, buy and on-ramp keys, running your own indexer, and the free data sources the wallet does not call yet.

Each table has the same shape: what the service is, the Free way, its limit, the Paid way, and what to do when Free runs out. Full tier detail lives in the linked home doc; the figures below are the short form, with their check dates.

### 2.1 RPC — reading the chain right now

An RPC answers: balance, latest block, gas estimate, "is this transaction confirmed?". The wallet calls one per chain, and falls back to the next endpoint in the list when one fails. The exact endpoints per chain are in §3; the full provider entries are in [docs/13](13-wallet-app-architecture/README.md#live-services-the-app-is-built-from).

| Service the wallet uses | Free | Limit | Paid | When Free runs out |
| --- | --- | --- | --- | --- |
| PublicNode (Allnodes) — most EVM chains + Solana | Keyless, no account | No published number; no SLA; a busy hour can return 429 | None exists. There is no paid PublicNode tier to buy | Move to a different provider (below), or to the chain's own public endpoint in §3 |
| Chain-operated public RPCs (Forno, Gnosis, Linea, Mantle, Metis, Aurora, Fantom, Optimism, Avalanche, opBNB, Scroll) | Keyless, no account | No published per-client limit; no SLA | None attached to the public URLs | Move to a paid RPC provider, or self-host a node |
| Binance public dataseed (BSC backup) + DeFiBit dataseed | Keyless, no account | No published limit — unverified; do not quote a number for it | None found for these endpoints | Use the PublicNode BSC endpoint, or a paid BSC RPC |
| DRPC (`eth.drpc.org`, `polygon.drpc.org`, and others) | Keyless public endpoints, as listed in §3 | No tier figure is recorded in this repo for the keyless endpoints | Paid plans exist on `drpc.org` — check the provider's page before you pay | Take a paid DRPC plan, or switch the chain's primary endpoint in the RPC manager |
| Thirdweb RPC (`flare.rpc.thirdweb.com`, `57.rpc.thirdweb.com`) | Keyless public endpoints, as listed in §3 | No tier figure is recorded in this repo for the keyless endpoints | Paid plans exist on `thirdweb.com` — check the provider's page before you pay | Take a paid Thirdweb plan, or switch endpoints |
| TronGrid (TRON) | Keyless, throttled; a free key gives 3,000,000 Credits/day at 500 Credits/second (v1.12.0 meter) | Keyless is throttled. (Correction 2026-12-07: was "about 100,000 requests/day" with a disputed 5–15 requests/second — those figures describe the retired request meter; the current meter is Credits. See [`docs/FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md) §4.) | Custom plans only, negotiated with the TRON team; no public price | Take a free key first (3,000,000 Credits/day); paid is a negotiation, not a checkout |
| TonCenter (TON) | Keyless 1 request/second; a free key (from the @toncenter Telegram bot) gives 10/second | Keyless 1/second — the wallet enforces a 1,100 ms gap between its own requests for exactly this reason | Plus 25/second, Advanced 100/second; prices are quoted in GRAM and unverified on the provider's own page | Take the free key first; paid only if you need more than 10/second |
| mempool.space (Bitcoin) | Keyless, no account | No published numeric limit — the team says its limits "aren't disclosed"; a 429 means the unpublished threshold was crossed | Mempool Enterprise exists with higher contracted limits; no public price was verified | Self-host the open-source stack (AGPL-3.0) — that removes the limit entirely — or take an Enterprise contract |
| Blockstream Esplora (Bitcoin backup) | Keyless, no account | No published numeric limit found — unverified | Paid plans start at `$40`/month for 500,000 credits (secondary source — unverified on Blockstream's own pages) | Self-host Esplora (open source), or take the paid plan after checking the price |
| Litecoinspace (Litecoin) | Keyless, no account | No published limit or paid tier found — unverified | None found | Self-host, or a paid Litecoin API (none is pinned in this repo) |
| SoChain (Dogecoin) | Keyless 2,500 lookups/day per IP; a free key gives 75,000 requests/month | Past the quota, lookups carry on at the free rate (2,500/day) instead of breaking | Hobby `$35`/month (500,000/month); Starter `$149`/month; Professional `$499`/month; Behemoth `$1,999`/month (checked 2026-11-24, `sochain.com/pricing`) | Take the free key first (75,000/month); paid only past that |
| BlockCypher (Dogecoin + Litecoin fallback) | Read-only GETs need no token; 3 requests/second and 100 requests/hour | The daily figure conflicts on BlockCypher's own pages (1,000 vs 2,000/day) — rely on neither | Prototype `$150`/month (5,000/day) on the pricing page; the docs say paid plans start at `$119`/month — both figures are on BlockCypher's own pages and they disagree; rely on neither without checking | Take the paid plan only after opening the pricing page and reading the current figure |
| Solana PublicNode | Keyless, no account | No published limit or paid tier found — unverified | None found for these endpoints | Take a paid Solana RPC plan (none is pinned in this repo) |
| Alchemy / Infura / QuickNode / Chainstack / GetBlock | Free tiers exist on each provider's page | Each provider publishes its own free-tier limit — check the provider's page; no figure is recorded in this repo | Paid plans on each provider's page | These are the standard paid RPC providers. Pick one, take a key, and put it in as a custom RPC in the wallet's RPC manager |
| Self-hosted node | Free in licence terms (Bitcoin Core, an EVM client, Esplora, ElectrumX, Blockscout) | You pay the server bill, the storage, the bandwidth and the work of keeping it running | Not applicable — the cost is your infrastructure | This is the ceiling: no provider can throttle you, and no provider can see your addresses |

### 2.2 History and explorer API — what happened to an address

An RPC cannot list an address's past transactions. The wallet asks a history indexer instead. The full per-chain history record, with the live probes behind each row, is in [docs/06](06-tracking/README.md#3-rpc-is-not-an-indexer). The short form is in §3, one row per chain.

| Service the wallet uses | Free | Limit | Paid | When Free runs out |
| --- | --- | --- | --- | --- |
| Blockscout per-instance hosts (ETH via Routescan, Polygon, Arbitrum, Celo, Scroll via Scrollscan, Aurora, Optimism, and the nine Phase 1A v2 hosts) | Keyless in live probes (2026-11-23 and 2026-12-01) | Borrowed time: Blockscout moved all API traffic to its keyed Pro API on 1 July 2026 and retired the per-instance APIs. The keyless calls work today; they sit on a retired path | Pro API free tier: 100,000 credits/day at 5 requests/second, key required (most endpoints cost 20 credits, so about 5,000 calls/day). Builder `$49`/month (100 million credits, 15/second); Pro `$199`/month (500 million credits, 30/second); Enterprise custom (checked 2026-11-24) | Take a Pro key (free tier first — 100,000 credits/day is generous for a personal wallet). Note: Pro does **not** cover Base (8453) — see §5 |
| Routescan (Avalanche, Mantle, and ETH) | Keyless 2 calls/second and 10,000 calls/day; a free key raises that to 5/second and 100,000/day | Free plans need a backlink or a "Powered by Routescan.io APIs" mention, except for private use | Standard `$200`/month (10/second, 200,000/day); Advanced `$300`/month; Professional `$400`/month; Pro Plus `$550`/month (checked 2026-11-24, `routescan.io/pricing`) | Take the free key first (100,000/day); paid only past that |
| Etherscan V2 (Linea; the Etherscan family: Scrollscan, Gnosisscan) | Keyless 1 request/5 seconds (Linea, probed live 2026-11-24); Scrollscan and Gnosisscan answered keyless in live probes | 1 request/5 seconds keyless on the V2 API; the Etherscan-family free tier is 3 calls/second and 100,000 calls/day with a key (correction 2026-12-07: was 5 calls/second — the provider's own page now states 3; see [`docs/FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md) §4) | Paid tiers start at `$199`/month (secondary source — not re-verified on Etherscan's own pricing page). A paid key is also the route for chains the free tier refuses (BSC, Base — see §5) | Take a free Etherscan API key first (3/second, 100,000/day); paid only for a chain the free tier refuses, and only after checking the current price |
| NodeReal MegaNode — BSC history only | Free tier: 10,000,000 CU/month, 250 CU per call | One history read costs 2 calls (incoming + outgoing), so 500 CU per read; about 20,000 reads/month on the free tier. One page returns at most 10 rows | Paid tiers exist on `nodereal.io` — no price is recorded in this repo; check the provider's page before you pay | Take a paid NodeReal tier, or an Etherscan/BscScan API key (see §5) |
| Ankr Advanced API — Base history only | Freemium: one key, 200,000,000 credits/month, permanent, no card | The wallet makes 2 calls per read (native + token transfers) | Paid plans exist on `ankr.com` — no price is recorded in this repo; check the provider's page before you pay | Take a paid Ankr tier. Note: Blockscout PRO does **not** cover Base (8453), so Ankr (or an Etherscan key) is the route, not PRO |
| Aptos Labs indexer (Aptos history) | Keyless, anonymous: 40,000 compute units per 300 seconds per IP | 40,000 CU per 300 s per IP; the wallet uses small limits and treats 429/408 as retryable | A keyed Aptos plan raises the limit — no tier is recorded in this repo; check the Aptos developer docs before you pay | Take a keyed Aptos plan |
| Starkscan keyless JSON-RPC (Starknet history) | Keyless: `POST https://starkscan.co/rpc/v0_10/SN_MAIN`, method `starknet_getEvents` | No published limit is recorded in this repo | No paid Starkscan tier is recorded in this repo | If the keyless endpoint stops answering, Starknet history needs a new indexer — an owner decision, not a checkout |
| mempool.space / Blockstream (Bitcoin history) | Keyless, no account (see §2.1) | No published numeric limit | Mempool Enterprise (no public price); self-host removes the limit | Self-host, or Enterprise |
| TronGrid (TRON history) | Keyless throttled; free key 3,000,000 Credits/day at 500 Credits/second (see §2.1) | See §2.1 | Custom plans only, no public price | Free key first; paid is a negotiation |
| TonCenter (TON history) | Keyless 1/second; free key 10/second (see §2.1) | See §2.1 | Plus / Advanced in GRAM, unverified on the official page | Free key first |
| Solana RPC (Solana history, `getSignaturesForAddress`) | Keyless via PublicNode (see §2.1) | No published limit found | A paid Solana RPC plan (none pinned in this repo) | Paid Solana RPC |
| Litecoinspace / BlockCypher (Litecoin history) | Keyless (see §2.1) | See §2.1 | BlockCypher paid (figures disagree — check the page) | Paid BlockCypher, or self-host |
| SoChain / BlockCypher (Dogecoin history) | Keyless 2,500/day/IP; free key 75,000/month (see §2.1) | See §2.1 | SoChain Hobby `$35`/month and up | Free key first |

### 2.3 Price feed — what is it worth in dollars

The wallet shows fiat next to every balance. The order is fixed: CoinGecko first, then CoinLore, then DexScreener, then TonAPI (TON) or Coinbase (Litecoin). A chain no source prices stays "unavailable" — never a guessed price. Full detail, with the terms that were read first-hand, is in [ADR-0007](adr/0007-price-feed-provider.md).

| Service | Free | Limit | Paid | When Free runs out |
| --- | --- | --- | --- | --- |
| CoinGecko (first source, all 95 chains) | Keyless, no account; about 5 calls/minute from a shared IP pool | Shared pool — "not recommended for production environments due to shared IP rate limits". A 429 means back off. One batched call per manual refresh is far inside the budget for one person | Demo key (free, no card): 10,000 credits/month, 30 calls/minute (correction 2026-12-07: was 100 calls/minute — the provider's own page now states 30; see [`docs/FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md) §3). Basic `$35`/month (100,000 credits, 300/minute); Analyst `$129`/month (500,000 credits, 500/minute); Lite `$499`/month (2,000,000 credits, 500/minute) (checked 2026-11-24) | Take the free Demo key first (`VITE_COINGECKO_DEMO_KEY`, sent as the `x-cg-demo-api-key` header). Paid only if one deployment serves many people |
| CoinLore (first fallback, 79 of 95 chains) | No key, no registration; about 1 request/second recommended for fair use | No strict rate limit published | None. No paid tier exists | Nothing to buy — if CoinLore fails, the next fallback answers |
| DexScreener (second fallback, on-chain wrapped-native price) | No key; 300 requests/minute on pair, token and search endpoints; 60/minute on profile, boost, order and meta endpoints | No paid tier is documented for the API | None documented | Nothing to buy |
| TonAPI rates (TON fallback) | Keyless default 1 request/second (the docs disagree — 1 per 4 seconds in one place, 1 per second in another — unresolved); a free key (Start plan) gives 1/second | See the note above | Lite `$9.90`/month (10/second); Standard `$95`/month (100); Plus `$290`/month (300); Heavy `$890`/month (1,000) (checked 2026-11-24, `console.tonapi.io`) | Free key first; paid only past 1/second |
| Coinbase Exchange public ticker (Litecoin fallback) | Public endpoints 10 requests/second per IP, bursts up to 15; market data is free | No key, no account | None for public market data | Nothing to buy |
| CoinPaprika / DexPaprika | Rejected — do not use. CoinPaprika's free tier is personal-use only (showing prices to your users needs Enterprise); DexPaprika's terms forbid making its content available to a third party, and it has no Bitcoin network | — | — | — |

Two chains in the payable set have no free price fallback at all: **Songbird** and **PulseChain** are CoinGecko-only (see §3). If CoinGecko fails for them, the wallet shows "unavailable" rather than a wrong price. That is honest, and it is the only correct answer until a second free source is verified for those chains.

### 2.4 Gas — no separate service

There is no gas API to buy. The wallet estimates gas with `eth_estimateGas` against the chain's own RPC (§2.1), and reads the gas price from the same RPC. Gas costs whatever the chain charges at the time — the RPC call itself is free (it is one of the calls in §2.1's budget). If the RPC is slow or throttled, the fee preview is slow too; the fix is a better RPC, not a gas service.

The fee tiers are not missing. The wallet already has a Slow / Standard / Fast chooser on the Send screen (`apps/web/src/screens/send.tsx:528` `feeTierId`, `:3461` chooser), with the fee breakdown on the review screen (`screens/send-review.tsx:39-46`) and G-02 pre-send simulation live. Per the Lane R evaluation, the tiers are the same shape as the gas-fee-optimizer plugin's (Slow 10th percentile / Standard 50th / Fast 75th) with the same EIP-1559 maths, Max Fee = Base Fee + Priority Fee, so the plugin validates the existing design; it does not fill a gap.

The gas price can also be read with `eth_feeHistory` from any no-key public RPC. The five public endpoints the gas-fee-optimizer plugin reads that way — `eth.llamarpc.com`, `polygon-rpc.com`, `arb1.arbitrum.io`, `mainnet.optimism.io`, `mainnet.base.org` — are verified Free evidence for this guide, with the reliability caveat: public endpoints carry no SLA, and the paid reliability tier is Alchemy / Infura / QuickNode (§2.1). Three of the five are already in §3 as those chains' own public RPCs.

What a transaction costs in gas units (EVM-family reference, approximate — the chain and the contract decide the exact figure):

| Operation | Gas units |
| --- | --- |
| ETH transfer | 21,000 |
| ERC-20 transfer | about 65,000 |
| DEX swap | about 150,000 |
| NFT mint | about 200,000 |
| Complex DeFi | 300,000+ |

Two shapes from the same plugin are follow-ups, not built yet: (a) a multi-chain compare table (chain | standard | fast | source) on the Send fee step or the Swap quote screen, the wallet has no in-wallet cross-chain fee comparison today; (b) "wait vs execute now" timing advice with historical percentile context (current fee vs the 24-hour / 7-day average), the tiers are live-derived only, with no historical timing. A timing prediction must never be presented as a promise: historical patterns do not guarantee future prices.

The plugin itself was not adopted: it is a Python CLI for Claude Code, covers 5 chains against Bawa's 33 payable chains, and cannot run in the wallet — only the shapes above were taken, re-implemented against Bawa's own RPCs.

### 2.5 Token list and token verification — free, no key

The wallet checks whether a token is verified by membership in a curated list — the Uniswap token-list pattern, chain id + contract address (`apps/web/src/wallet/tokens.ts`, `isVerifiedToken`). No token-list package is imported, no key is needed, and there is nothing to pay for. Token logos are vendored copies of Trust Wallet Assets files (MIT, pinned commit `e8f61783ac6451fa8b7b1b4f72bf4a9607f6872e`) — the app never fetches a logo from the network. See [docs/12](12-chain-registry-and-assets/README.md#logos-actually-vendored-in-the-app).

### 2.6 Swap quotes — Relay, LI.FI, STON.fi

Swaps compare live quotes and the cheapest wins. The full contract is in [CREATE-THIS-SPEC §12A](CREATE-THIS-SPEC.md#12a-swaps--provider-aware-quotes-providers-programme-2026-11-26) and [docs/13](13-wallet-app-architecture/README.md#live-services-the-app-is-built-from).

| Service | Free | Limit | Paid | When Free runs out |
| --- | --- | --- | --- | --- |
| Relay (cross-chain quotes) | The quotes themselves cost nothing to ask for | You must run a proxy: the app never calls `api.relay.link` directly. It calls `POST ${proxyUrl}/quote/v3` on your proxy, which appends the secret API key server-side. The key is never in the browser | The proxy is yours — its cost is your server bill. Relay's own API key terms are Relay's, not this guide's | If you have no proxy, the Relay row says plainly it is not set up, and no Relay request is made. LI.FI and STON.fi still quote |
| LI.FI | Called directly by the app; no key in the browser | LI.FI's own rate limits apply — none is recorded in this repo | LI.FI's paid tiers, if any, are on LI.FI's own pages — check before you pay | Nothing to configure in the wallet |
| STON.fi (TON swaps) | Called directly by the app; quotes work without integrator addresses (live: 1 USDT on TON → 0.972388 USDC on Base) | No integrator-address config slot exists in the app; supplying integrator addresses is code work, not an env var | No paid tier is recorded in this repo | Nothing to configure in the wallet |

### 2.7 Buy and on-ramp keys — the provider's key, your account

Buying crypto inside the wallet goes through third-party providers (Ramp, MoonPay, Onramper, Banxa, Mercuryo, Coinbase Onramp, Transak). Each needs its own key or partner id, set as a build-time env var (`VITE_RAMP_HOST_API_KEY`, `VITE_MOONPAY_API_KEY`, `VITE_ONRAMPER_API_KEY`, `VITE_BANXA_PARTNER_REF`, `VITE_MERCURYO_WIDGET_ID`, `VITE_COINBASE_ONRAMP_APP_ID`). The keys are the provider's business terms — whether a provider charges you, and what it charges your user, is on the provider's own pages, not in this guide. Without a key, the provider's Buy row says "Not set up yet" and nothing is charged or called. Full table: [CREATE-THIS-SPEC §12.1](CREATE-THIS-SPEC.md#12-coinbase-onramp-buy--implemented-lane-d); "I have a key" procedure: [§20.2](CREATE-THIS-SPEC.md#20-owner-configured-api-keys-and-the-relay-proxy--i-have-a-key-what-do-i-do-2026-11-28-docs-audit-lane-a).

### 2.8 Running your own indexer — the paid-in-work option

If no free or paid hosted indexer covers your chain, the last option is self-hosting: Blockscout (source-available licence since 22 April 2026 — paid hosting and bundling into a product need a commercial licence), Esplora (AGPL-3.0), ElectrumX (open source). Free in licence terms; the cost is servers, an archive node, and the engineering time to keep it running. This is the only route for a chain no provider indexes — including the five blocked chains in §4, if the owner ever decides to unblock one that way.

### 2.9 Free data sources the wallet does not call yet

Two Free data sources belong in this guide even though the wallet does not call them yet: they are the verified Free answer for the next two features (cross-chain route comparison on Swap, staking data for a future Earn tab). They are listed here so a reader does not pay for what is free — and so a future lane does not re-derive them.

| Service | Free | Limit | Paid | When Free runs out |
| --- | --- | --- | --- | --- |
| DeFiLlama Bridges (bridge-route data) | No key; lists bridge routes with fee and time per route | No limit is recorded in this record — check DeFiLlama's docs before relying on one | Pro API — see [docs/DEFILLAMA.md](DEFILLAMA.md) §5 (Bawa's own probe: the bridges endpoint returns HTTP 402 on the free API) | Nothing to buy. The wallet does not call it yet; it is the Free source for comparing cross-chain routes on the Swap screen (follow-up) |
| DeFiLlama Yields (staking data) | No key; staking APY data | No limit is recorded in this record — check DeFiLlama's docs before relying on one | Pro API — see [docs/DEFILLAMA.md](DEFILLAMA.md) §5 | Nothing to buy. The wallet does not call it yet; it is the Free source for staking data, for a future Earn tab (the wallet has no staking UI) |

The full DefiLlama free-versus-paid treatment — tiers, pricing, methodology, and how Bawa uses the free API — is in [docs/DEFILLAMA.md](DEFILLAMA.md).

Next: the per-chain decision table.

## 3. Per-chain decision table — the 33 payable chains

In this section you will find the per-chain decision table for the 33 payable chains — one row per chain, Free and Paid side by side, EVM and non-EVM.

A chain is "payable" when a payment page can take it: the payer page can check the payment on that chain. That is 33 chains: the 26 with verified history at the 2026-12-04 allowlist decision, plus Aptos, Starknet, BSC and Base, which joined the same day, plus Sui, Velas and Provenance, which joined 2026-12-13 via keyless CORS-open endpoints (DECISIONS §121/§127). Arc history also joined 2026-12-13 but Arc is a testnet, so it is history-verified (34) and never payable. All 95 chains can receive; only these 33 can be checked. The set is `availableFor('history')` in `apps/web/src/wallet/chains.ts`, and the registry agrees (`registry/capabilities.json`: history `IMPLEMENTED_AND_VERIFIED` for the same set plus Arc).

How to read a row: **Free RPC** is the exact endpoint the wallet calls, in order (primary first) — from `registry/chains.json`, live-verified per [CREATE-THIS-SPEC §2.3](CREATE-THIS-SPEC.md#23-rpcs-and-explorers). **Free history** is the indexer the wallet reads, with its limit. **Paid route** is what to buy when Free stops working. **Explorer** is where a transaction link points; "—" means no explorer URL is recorded in the registry for that chain — the wallet links to the history host instead. **Prices** is the fallback chain for that chain's native asset (CoinGecko first for all of them).

### 3.1 EVM chains (23 of the 33)

| Chain | Free RPC (in order) | Free history + limit | Paid route when Free stops | Explorer | Prices |
| --- | --- | --- | --- | --- | --- |
| Ethereum (eth, 1) | `https://ethereum-rpc.publicnode.com`, `https://eth.drpc.org` | Routescan keyless, 2/second, 10,000/day; Blockscout v2 fallback | Blockscout PRO key, or a Routescan paid plan (Standard `$200`/month) | `https://eth.blockscout.com` | CoinGecko → CoinLore → DexScreener |
| BNB Smart Chain (bsc, 56) | `https://bsc-rpc.publicnode.com`, `https://bsc-dataseed.binance.org`, `https://bsc-dataseed1.defibit.io` | NodeReal MegaNode `nr_getAssetTransfers` — KEYED, free tier 10,000,000 CU/month, 250 CU/call (2 calls per read) | Paid NodeReal tier, or an Etherscan/BscScan API key (check the current price first) | `https://bscscan.com` | CoinGecko → CoinLore → DexScreener |
| Polygon (matic, 137) | `https://polygon-bor-rpc.publicnode.com`, `https://polygon.drpc.org` | `polygon.blockscout.com` keyless — borrowed time (retired path, §2.2) | Blockscout PRO key | `https://polygon.blockscout.com` | CoinGecko → DexScreener (no CoinLore — its MATIC quote is stale and excluded) |
| Arbitrum One (arb, 42161) | `https://arbitrum-rpc.publicnode.com`, `https://arb1.arbitrum.io/rpc` | `arbitrum.blockscout.com` keyless — borrowed time | Blockscout PRO key | `https://arbitrum.blockscout.com` | CoinGecko → CoinLore → DexScreener |
| OP Mainnet (op, 10) | `https://optimism-rpc.publicnode.com`, `https://mainnet.optimism.io` | `explorer.optimism.io` keyless — borrowed time | Blockscout PRO key, or a paid Etherscan API key | `https://explorer.optimism.io` | CoinGecko → CoinLore → DexScreener |
| Base (base, 8453) | `https://base-rpc.publicnode.com`, `https://mainnet.base.org` | Ankr Advanced API multichain — KEYED, Freemium 200,000,000 credits/month, permanent, no card | Paid Ankr tier, or an Etherscan API key. Blockscout PRO does **not** cover Base (8453) — do not buy PRO for Base | `https://base.blockscout.com` | CoinGecko → CoinLore → DexScreener |
| Avalanche C-Chain (avax, 43114) | `https://avalanche-rpc.publicnode.com`, `https://api.avax.network/ext/bc/C/rpc` | Routescan keyless, 2/second, 10,000/day | Routescan paid plan (Standard `$200`/month) | — | CoinGecko → CoinLore → DexScreener |
| Gnosis (gnosis, 100) | `https://gnosis-rpc.publicnode.com`, `https://rpc.gnosischain.com` | `gnosisscan.io` keyless (Etherscan v1 API) | Paid Etherscan API key (check the current price first) | `https://gnosisscan.io` | CoinGecko → CoinLore |
| Celo (celo, 42220) | `https://celo-rpc.publicnode.com`, `https://forno.celo.org` | `celo.blockscout.com` keyless — borrowed time | Blockscout PRO key | `https://celo.blockscout.com` | CoinGecko → CoinLore → DexScreener |
| Linea (linea, 59144) | `https://linea-rpc.publicnode.com`, `https://rpc.linea.build` | Etherscan V2 keyless, 1 request/5 seconds | Paid Etherscan API key (check the current price first) | `https://lineascan.build` | CoinGecko → CoinLore |
| Mantle (mantle, 5000) | `https://mantle-rpc.publicnode.com`, `https://rpc.mantle.xyz` | Routescan keyless, 2/second, 10,000/day | Routescan paid plan (Standard `$200`/month) | — | CoinGecko → CoinLore → DexScreener |
| Scroll (scroll, 534352) | `https://scroll-rpc.publicnode.com`, `https://rpc.scroll.io` | `scrollscan.com` keyless (Etherscan family) | Paid Etherscan API key (check the current price first) | `https://scrollscan.com` | CoinGecko → CoinLore → DexScreener |
| Aurora (aurora, 1313161554) | `https://mainnet.aurora.dev`, `https://aurora.drpc.org` | `explorer.aurora.dev` keyless — borrowed time | Blockscout PRO key (the explorer is a Blockscout instance) | `https://explorer.aurora.dev` | CoinGecko → CoinLore |
| Flare (flare, 14) | `https://flare-api.flare.network/ext/C/rpc`, `https://flare.rpc.thirdweb.com` | `flare-explorer.flare.network` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://flare-explorer.flare.network` | CoinGecko → CoinLore → Coinbase |
| Fuse (fuse, 122) | `https://rpc.fuse.io`, `https://fuse.drpc.org` | `explorer.fuse.io` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://explorer.fuse.io` | CoinGecko → CoinLore |
| Manta Pacific (manta, 169) | `https://pacific-rpc.manta.network/http`, `https://manta-pacific.drpc.org` | `pacific-explorer.manta.network` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://pacific-explorer.manta.network` | CoinGecko → CoinLore → Coinbase |
| PulseChain (pulsechain, 369) | `https://rpc.pulsechain.com`, `https://pulsechain-rpc.publicnode.com` | `scan.pulsechain.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://scan.pulsechain.com` | CoinGecko only — no free fallback |
| Ronin (ronin, 2020) | `https://api.roninchain.com/rpc`, `https://ronin.drpc.org` | `explorer.roninchain.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://explorer.roninchain.com` | CoinGecko → CoinLore |
| Songbird (songbird, 19) | `https://songbird-api.flare.network/ext/C/rpc`, `https://songbird-api.flare.network/ext/bc/C/rpc` | `songbird-explorer.flare.network` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://songbird-explorer.flare.network` | CoinGecko only — no free fallback |
| Syscoin (syscoin, 57) | `https://rpc.syscoin.org`, `https://57.rpc.thirdweb.com` | `explorer.syscoin.org` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://explorer.syscoin.org` | CoinGecko → CoinLore |
| Ethereum Classic (etc, 61) | `https://etc.etcdesktop.com`, `https://geth-at.etc-network.info` | `etc.blockscout.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://etc.blockscout.com` | CoinGecko → CoinLore → Coinbase |
| ZetaChain (zetachain, 7000) | `https://zetachain-evm.blockpi.network/v1/rpc/public`, `https://zetachain-mainnet.g.allthatnode.com/archive/evm` | `zetascan.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://zetascan.com` | CoinGecko → Coinbase |

| Velas (velas, 106) | `https://evmexplorer.velas.com/rpc`, `https://106.rpc.thirdweb.com` (both failing live 2026-12-13 — balances read the explorer API; sends cannot prepare until an RPC answers) | `evmexplorer.velas.com/api` Etherscan-compatible keyless, CORS `*` (back 2026-12-13, DECISIONS §127) | None recorded in this repo — if the explorer API stops answering, Velas history needs a new indexer (owner decision) | `https://evmexplorer.velas.com` | CoinGecko → CoinLore → Coinbase |

### 3.2 Non-EVM chains (10 of the 33)

| Chain | Free RPC (in order) | Free history + limit | Paid route when Free stops | Explorer | Prices |
| --- | --- | --- | --- | --- | --- |
| Bitcoin (btc) | `https://mempool.space/api`, `https://blockstream.info/api` | mempool.space / Blockstream Esplora keyless, no published limit | Mempool Enterprise (no public price), or self-host mempool/Esplora | — (history host mempool.space is the link) | CoinGecko → CoinLore |
| Litecoin (ltc) | `https://litecoinspace.org/api` (+ BlockCypher fallback in the adapter) | Litecoinspace / BlockCypher keyless | BlockCypher paid (pricing page and docs disagree — check the page) | — | CoinGecko → Coinbase (no CoinLore) |
| Dogecoin (doge) | `https://sochain.com/api/v3`, `https://api.blockcypher.com/v1/doge/main` | SoChain keyless 2,500 lookups/day per IP; free key 75,000/month | SoChain Hobby `$35`/month and up | — | CoinGecko → CoinLore |
| Solana (sol) | `https://solana-rpc.publicnode.com`, `https://solana.publicnode.com` | Solana RPC `getSignaturesForAddress`, keyless | A paid Solana RPC plan (none is pinned in this repo — check the provider's page before you pay) | — | CoinGecko → CoinLore → DexScreener |
| TRON (trx) | `https://api.trongrid.io`, `https://tron-rpc.publicnode.com` | TronGrid keyless, throttled; free key 3,000,000 Credits/day (see §2.1) | TronGrid custom plans (no public price — a negotiation, not a checkout) | — | CoinGecko → CoinLore |
| TON (ton) | `https://toncenter.com/api/v2/jsonRPC` (+ TonAPI balance fallback) | TonCenter keyless 1 request/second | TonCenter Plus / Advanced (prices in GRAM, unverified on the official page) | — | CoinGecko → TonAPI |
| Aptos (aptos) | `https://fullnode.mainnet.aptoslabs.com/v1/`, `https://api.mainnet.aptoslabs.com/v1/` | Aptos Labs indexer GraphQL (`https://api.mainnet.aptoslabs.com/v1/graphql`), keyless anonymous, 40,000 CU per 300 seconds per IP (probed 2026-12-04) | A keyed Aptos plan (no tier recorded in this repo — check the Aptos developer docs) | `https://explorer.aptoslabs.com` | CoinGecko → CoinLore → Coinbase |
| Starknet (starknet) | `https://starknet-mainnet.drpc.org`, `https://starknet.drpc.org` | Starkscan keyless JSON-RPC `starknet_getEvents` (`https://starkscan.co/rpc/v0_10/SN_MAIN`, probed 2026-12-04) | None recorded in this repo — if the keyless endpoint stops answering, Starknet history needs a new indexer (owner decision) | `https://starkscan.co` | CoinGecko → CoinLore → Coinbase |
| Sui (sui) | `https://graphql.mainnet.sui.io/graphql`, `https://fullnode.mainnet.sui.io:443` | Sui GraphQL (`https://graphql.mainnet.sui.io/graphql`), keyless, CORS `*`, signed SUI balanceChanges; native SUI only, 25-row cap, 429 is a retryable error never empty history (probed 2026-12-13) | None recorded in this repo — if the keyless endpoint stops answering, Sui history needs a new indexer (owner decision) | `https://suiscan.xyz` | CoinGecko → CoinLore → Coinbase |

| Provenance (provenance) | `https://rpc.provenance.io`, `https://provenance-rpc.kleomedes.network` | Polkachu public LCD (`https://provenance-api.polkachu.com`), keyless, CORS `*`, native HASH MsgSend rows only; the chain's own LCD (`api.provenance.io`) sends no CORS header (probed 2026-12-13, DECISIONS §127) | None recorded in this repo — if the Polkachu LCD stops answering, Provenance history needs a CORS proxy or a new indexer (owner decision) | `https://explorer.provenance.io` | CoinGecko → CoinLore |

Next: the five blocked chains.

## 4. The five blocked chains — no free history, and no verified paid route

In this section you will learn about the five blocked chains, opBNB, Metis, Fantom, Mode and Hemi, which have no free history and no verified paid route.

Five chains have no working history indexer at all, free or keyed, in this repo: **opBNB, Metis, Fantom, Mode, Hemi**. Each was probed and no keyless public history indexer answers for it (opBNB: Etherscan V2 502s; Metis: explorers 504, and the Andromeda explorer sends no CORS header so a browser cannot read it; Fantom: Etherscan V2 dropped the chain id, Blockscout 503; Mode: explorer API answered 503, probed 2026-12-01; Hemi: Blockscout 404s every `/api/v2/addresses/*` route, probed 2026-12-01). Their history stays blocked, never faked.

What works Free on those chains today: balances. The public RPCs in §3's shape exist for them (`opbnb-rpc.publicnode.com`, `metis-rpc.publicnode.com`, `rpc.fantom.network` and the rest — see [docs/13](13-wallet-app-architecture/README.md#live-services-the-app-is-built-from)), so the wallet shows a balance and lets you receive. What does not work: history, and therefore payment pages — those five chains are not in the payable set (§3) and the merchant picker never offers them.

The cheapest paid route: **none is verified in this repo, so none is named here.** The options are an Etherscan API key or another indexer — but whether a paid key covers opBNB, Metis, Fantom, Mode or Hemi at all is a coverage question, not a price question. Do not pay for a key until you have checked that it covers the exact chain id you need (opBNB 204, Metis 1088, Fantom 250, Mode 34443, Hemi 43111). Unblocking one of the five is an owner decision, because it is a keyed service, and code work: there is no env var or config file to drop a key into for these chains today. The full probe record is in [docs/06](06-tracking/README.md#3-rpc-is-not-an-indexer).

Next: the BSC and Base lesson.

## 5. The BSC and Base lesson — the same wallet, two different answers

In this section you will learn the BSC and Base lesson: what is free on one chain is paid on another, so a generic 'use an RPC' line hides exactly the fact that decides whether your wallet works.

This is the example the whole guide is built around. BSC and Base look alike, both EVM, both in the payable set, both with a free public RPC, and their history answers are completely different.

- **BSC (chain 56).** There is no keyless free history indexer. Etherscan V2 is paywalled per-chain, public Blockscout instances are bot-gated, Routescan does not index chain 56, and no provider issues a free API key without an account. The wallet's history source is NodeReal MegaNode's `nr_getAssetTransfers` (BSCTrace, BNB Chain's official replacement for the retired BscScan API): `POST https://bsc-mainnet.nodereal.io/v1/{key}`. Free tier 10,000,000 CU/month, 250 CU per call. It needs a key (`VITE_NODEREAL_API_KEY`) — a free key, but a key all the same. Without the key, BSC history reports "not set up yet" and the chain is not payable.
- **Base (chain 8453).** There is no keyless free history indexer either. Etherscan V2 is paywalled per-chain, public Blockscout instances are bot-gated, Routescan does not index the chain, and no provider issues a free API key without an account. The wallet's history source is the Ankr Advanced API multichain: `POST https://rpc.ankr.com/multichain/{token}`, methods `ankr_getTransactionsByAddress` (native) and `ankr_getTokenTransfers` (tokens). Freemium: one key, 200,000,000 credits/month, permanent, no card. It needs a key (`VITE_ANKR_API_KEY`) — a free key, but a key all the same. Without the key, Base history reports "not set up yet" and the chain is not payable.
- **The trap both chains share.** Blockscout PRO does **not** cover Base (8453): Base is a paid Featured chain on PRO, not a covered chain (checked 2026-12-04). Buying a Blockscout PRO Builder plan (`$49`/month, tier checked 2026-11-24) does not buy Base history. The same money spent on the wrong provider buys nothing on the chain you need. That is why every row in §3 names the exact provider for that exact chain.

Both chains went live the same day (2026-12-04) with keys provided by the owner, probed live against known funded addresses. The code is in `apps/web/src/wallet/adapters/nodereal.ts` (BSC) and `apps/web/src/wallet/adapters/ankr.ts` (Base); the evidence constants are `HISTORY_EVIDENCE_2026_12_04_BSC` and `HISTORY_EVIDENCE_2026_12_04_BASE` in `apps/web/src/wallet/chains.ts`.

Next: the copy-pasteable setup.

## 6. Copy-pasteable setup

In this section you will find the copy-pasteable setup: the env file with every key the wallet can take, the BSC and Base history requests, the other keyless history endpoints, and the playbook for when the free tier runs out.

### 6.1 The env file — every key the wallet can take

Copy this into `.env` at the repo root (web build) and fill in only the keys you have. Leave the rest empty: an empty value means unset, and the wallet says "not set up yet" instead of failing. Never commit `.env`. Never log or print a key.

```bash
# History keys (both free keys — see §5). Without these, BSC and Base
# history stay "not set up yet" and those chains are not payable.
VITE_NODEREAL_API_KEY=
VITE_ANKR_API_KEY=

# Price key (optional free Demo key — see §2.3). Without it, prices
# run keyless on the shared CoinGecko pool.
VITE_COINGECKO_DEMO_KEY=

# Buy-provider keys (see §2.7). Without these, each Buy row says
# "Not set up yet". MoonPay takes the publishable pk_live_ key only —
# the secret sk_live_ key is never read.
VITE_RAMP_HOST_API_KEY=
VITE_MOONPAY_API_KEY=
VITE_ONRAMPER_API_KEY=
VITE_BANXA_PARTNER_REF=
VITE_MERCURYO_WIDGET_ID=
VITE_COINBASE_ONRAMP_APP_ID=

# Relay proxy for swap quotes (see §2.6). Empty means no Relay quotes.
VITE_RELAY_PROXY_URL=
```

### 6.2 BSC history — NodeReal request (copy-pasteable)

`POST https://bsc-mainnet.nodereal.io/v1/{key}`, one call per direction (incoming + outgoing), `params` is an array with one object, the category field is singular `category`, and the token category is `"20"`, not `"erc20"`. One page returns at most 10 rows regardless of `pageSize`.

```json
{
  "jsonrpc": "2.0",
  "id": 1,
  "method": "nr_getAssetTransfers",
  "params": [
    {
      "toAddress": "0x0000000000000000000000000000000000000000",
      "category": ["external", "20"],
      "pageSize": 10
    }
  ]
}
```

Cost: 250 CU per call, 2 calls per read (one per direction) = 500 CU per read. Free tier 10,000,000 CU/month = about 20,000 reads/month. A failed direction fails the whole read — a partial page could hide a payment.

### 6.3 Base history — Ankr request (copy-pasteable)

`POST https://rpc.ankr.com/multichain/{token}`. Native transfers and token transfers are separate methods.

```json
{
  "jsonrpc": "2.0",
  "id": 1,
  "method": "ankr_getTransactionsByAddress",
  "params": {
    "blockchain": "base",
    "address": "0x0000000000000000000000000000000000000000",
    "pageSize": 10
  }
}
```

```json
{
  "jsonrpc": "2.0",
  "id": 1,
  "method": "ankr_getTokenTransfers",
  "params": {
    "blockchain": "base",
    "address": "0x0000000000000000000000000000000000000000",
    "pageSize": 10
  }
}
```

Cost: Freemium 200,000,000 credits/month, permanent, no card. The two calls per read are native + token; the adapter merges them newest-first.

### 6.4 The other keyless history endpoints (copy-pasteable)

```text
Aptos history (GraphQL, keyless, anonymous):
  POST https://api.mainnet.aptoslabs.com/v1/graphql
  Limit: 40,000 compute units per 300 seconds per IP.

Starknet history (JSON-RPC, keyless):
  POST https://starkscan.co/rpc/v0_10/SN_MAIN
  Method: starknet_getEvents (the STRK contract's Transfer events are
  the native history; each token contract's events are its token history).

Linea history (Etherscan V2, keyless):
  GET https://api.etherscan.io/v2/api?chainid=59144&module=account&action=txlist&address=0x0000000000000000000000000000000000000000
  Limit: 1 request per 5 seconds keyless.
```

### 6.5 When the free tier runs out — the playbook

Do these in order. Do not jump to paying.

1. **Read the error.** A 429 is a rate limit (wait, then retry — the wallet already retries 3 times with back-off). A 401/403 is a key problem (wrong key, or a key the provider rejected). A 402/451 is a paywall or a geo-block, not a limit.
2. **Check the free key first.** Most free tiers double or more with a free key: TronGrid (throttled → 3,000,000 Credits/day), TonCenter (1/second → 10/second), SoChain (2,500/day → 75,000/month), CoinGecko (shared pool → 10,000 credits/month), Routescan (10,000/day → 100,000/day). A free key is free.
3. **Check the second endpoint.** The wallet tries endpoints in order (§3). If the primary 429s, the backup may answer. If both fail, the chain's free tier is exhausted, not the wallet.
4. **Check the fallback source.** Prices fall back CoinGecko → CoinLore → DexScreener → TonAPI/Coinbase automatically. History has no automatic fallback — the chain has one indexer, and if it is down, history is down.
5. **Only then, pay — for the exact chain.** Buy the paid tier of the provider that serves the chain you need (§3, Paid route column). Check the provider's own pricing page on the day you pay, and check that the plan covers your chain id. The Blockscout PRO / Base trap (§5) is the mistake this step exists to prevent.
6. **Re-check the figure and re-date it.** A price or limit in this guide is a snapshot with a check date. If the provider's page disagrees with this guide, the page wins and this guide must be corrected.

Next: what the live wallet actually uses.

## 7. What the live wallet actually uses — checked, not claimed

In this section you will find what the live wallet actually uses — checked against the code and the live site, not claimed.

Checked against the code and the live site, blockers+reverify Batch 4, 2026-12-13 (counts 73 balance-verified / 34 history-verified / 33 payable):

- **33 payable chains.** 31 via verified keyless indexers, 2 via keyed ones (BSC via NodeReal, Base via Ankr). Arc adds testnet history only (34 history-verified, never payable). The other 62 chains can receive; they cannot be checked on a payment page, so the merchant picker never offers them.
- **No key is ever invented.** When `VITE_NODEREAL_API_KEY` or `VITE_ANKR_API_KEY` is empty, the adapter reports history `unavailable` with an honest "not set up yet" reason. The same holds for every Buy provider and for the Relay proxy. A missing key is a visible state, never a silent failure.
- **Keys in the shipped bundle are visible.** The two history keys and the Buy keys are build-time `VITE_*` env vars, so they ship in the client bundle — the same trade-off the Buy providers already make. A narrower-scoped key or a signing proxy remains the owner's call.
- **The wallet throttles itself.** Free tiers are tight, so the app caps itself: 4 concurrent network calls on refresh, 3 read retries then stop, 1,100 ms between TonCenter requests, prices fresh for 10 minutes with no polling timer, DexScreener batched at 30 addresses per call. Full list: [docs/13](13-wallet-app-architecture/README.md#live-services-the-app-is-built-from) ("Rate limits the app itself enforces").
- **History is never faked.** A chain with no working indexer shows history blocked. A price no source can quote shows "unavailable". A balance that cannot be read keeps the last good value and says so. Nothing in this wallet shows a zero or a made-up number where the truth is "I don't know".

Next: the re-check rule.

## 8. Re-check rule

In this section you will learn the re-check rule that governs every figure in this guide.

Every price and limit in this guide carries a check date. The rule, from [docs/03 §10](03-tools-and-repositories/README.md#10-canonical-pricing-note): a figure older than its stated check date, or changed on the vendor's page, triggers a re-check. Re-check against the vendor's current published pricing, re-date the snapshot, and never supply a revised price without a source check. If the vendor's page disagrees with this guide, the page wins.

Next: the sources.

## Sources

In this section you will find the sources for this guide, including the negative verdicts for the tools that do not appear in it.

- Code: `apps/web/src/wallet/chains.ts` (chain records, endpoints, history evidence constants), `apps/web/src/wallet/adapters/` (`nodereal.ts`, `ankr.ts`, `starknet.ts`, `evm.ts`, `index.ts`), `apps/web/src/wallet/payment-chains.ts` (the 30-chain payable set), `apps/web/src/wallet/price-fallbacks.ts` (price order), `registry/chains.json` (95 chains, 191 RPC endpoints), `registry/capabilities.json` (history `IMPLEMENTED_AND_VERIFIED` for 30 chains).
- Docs: [docs/13](13-wallet-app-architecture/README.md#live-services-the-app-is-built-from) (RPC provider entries), [docs/06](06-tracking/README.md#3-rpc-is-not-an-indexer) (history indexer entries), [ADR-0007](adr/0007-price-feed-provider.md) (price terms), [docs/03 §10](03-tools-and-repositories/README.md#10-canonical-pricing-note) (pricing rule), [CREATE-THIS-SPEC §2](CREATE-THIS-SPEC.md#2-chains--95-not-13-not-22-not-84-not-87) (chain counts and RPC verification), [CREATE-THIS-SPEC §7](CREATE-THIS-SPEC.md#7-prices--coingecko-first-never-coingecko-only) (prices), [CREATE-THIS-SPEC §20](CREATE-THIS-SPEC.md#20-owner-configured-api-keys-and-the-relay-proxy--i-have-a-key-what-do-i-do-2026-11-28-docs-audit-lane-a) (keys and proxy).
- Live probes behind the rows: 2026-11-23 (Lane B keyless history probes), 2026-11-24 (Lane C tier re-checks + Etherscan V2 Linea), 2026-11-28 (Gnosis), 2026-12-01 (Phase 1A Blockscout v2, nine chains), 2026-12-02 (Base blocked re-probe), 2026-12-04 (BSC via NodeReal, Base via Ankr, Aptos indexer, Starknet Starkscan — all probed live against known funded addresses).
- Research (Lane R, Bawa UI + Docs 20h programme, 2026-12-05; programme research record, not a file in this repo): gas-fee-optimizer evaluation, ADAPT, not adopt (§2.4); DeFiLlama Free rows (§2.9); A2UI audit, 16 findings, only the fee compare-table + historical-context follow-up applies to this guide (§2.4). Two negative verdicts, recorded so they are not re-derived: awesome-coins is stale (last commit 2022-01-11; Cryptopia/Bittrex dead) — taxonomy only, never as an API source; Luxas does not help (autonomous physics-literature → LaTeX-PDF agent, zero wallet/UI/docs relevance).
