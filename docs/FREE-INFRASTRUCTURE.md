# Free Infrastructure for a Wallet Builder

> **Scope.** This guide lists free infrastructure a builder needs to run a
> multi-chain wallet like Bawa: RPC providers, price and market-data APIs,
> explorers and indexers, testnet faucets, and file storage. Every row was
> checked against the provider's own pricing or documentation page on
> **2026-12-07**. Prices and limits change; before you budget, open the
> provider's own page and re-check the numbers.
>
> **What "free" means here.** A *free plan* costs $0 every month and does not
> expire. A *trial* is free for a fixed time and then stops. A *one-time
> credit* is a single grant that never refills. The three are not the same,
> and this guide never mixes them up: trials and one-time credits live in
> §6, not in the free tables.
>
> **What this guide is not.** It does not list an endpoint for every one of
> the 95 chains Bawa supports; the chain registry (`registry/chains.json`)
> holds those. It does not repeat the BSC and Base history lesson in full;
> that lives in `docs/FREE-PAID-GUIDE.md` §5. It lists no provider that was
> not verified on its own page. Providers that could not be verified are
> listed in §8, not in the tables.
>
> **A warning about units.** Every provider meters usage in its own unit:
> compute units (CU), request units (RU), credits, responses, or plain
> requests. One CU on Alchemy is not one credit on Helius and not one RU on
> Chainstack. Never compare two providers' headline numbers directly. The
> only honest comparison is the same workload priced on both pages.

## Contents

- [1. How to read this guide](#1-how-to-read-this-guide)
- [2. Free RPC providers](#2-free-rpc-providers)
- [3. Price and market-data APIs](#3-price-and-market-data-apis)
- [4. Explorers and indexers](#4-explorers-and-indexers)
- [5. Other free infrastructure](#5-other-free-infrastructure)
- [6. No free plan, trial only, or discontinued](#6-no-free-plan-trial-only-or-discontinued)
- [7. Choosing a stack for a wallet](#7-choosing-a-stack-for-a-wallet)
- [8. What was not verified](#8-what-was-not-verified)

## 1. How to read this guide

### 1.1 Terms, defined at first use

- **RPC (Remote Procedure Call).** The interface a wallet uses to talk to a
 blockchain node: it sends a request such as "what is the balance of this
 address" and gets an answer back. Most chains speak JSON-RPC, a
 request-and-response format carried over HTTPS.
- **Endpoint.** One URL that accepts RPC requests for one chain, for example
 `https://ethereum-rpc.publicnode.com` for Ethereum.
- **Node.** A computer running blockchain software and holding a copy of the
 chain. A *full node* holds recent state; an *archive node* holds all
 historical state as well. Reading a balance from a year ago needs an
 archive node; reading today's balance does not.
- **CU / RU / credit.** A provider's own billing unit. A cheap call such as
 "latest block number" costs few units; an expensive call such as a log
 scan costs many. The unit is defined by the provider, and the cost of each
 method is listed on the provider's pricing page.
- **Quota.** How much you may use in a period: per day, per month, or once
 ever (a lifetime allowance never refills).
- **RPS (requests per second).** How fast you may call. A quota decides how
 much you get in total; RPS decides how fast you may spend it. Both can
 stop you.
- **Rate limit.** The ceiling on speed or volume. Passing it returns an
 error instead of data: usually HTTP `429` (too many requests), HTTP `402`
 (payment required, quota spent), HTTP `418` (IP ban, Binance only), or a
 JSON-RPC error code such as `-32077` (Validation Cloud) or `-32001`
 (1RPC, daily quota spent).
- **Keyless.** No account and no API key: you call the endpoint as it is.
 Keyless endpoints are shared by every user, publish no service promise,
 and can change or disappear without notice.
- **API key.** A secret string that identifies your account. A key is
 needed for every metered free plan in this guide. Keys belong in server
 code or a proxy, never in a shipped app where anyone can read them; a key
 that can be read can be spent by anyone.
- **Free plan.** $0 per month, recurring, no expiry date. A *trial* ends
 after a fixed time. A *one-time credit* is spent once and never refills.
- **Explorer.** A website and API that shows blocks, addresses, and
 activity on one chain (Etherscan, Solscan, Tronscan). An *indexer* is a
 service that reads chain data into a database and serves it over an API
 (The Graph, Goldsky).
- **Price feed.** An API that returns market prices, usually from
 exchanges. A *faucet* gives away small amounts of testnet tokens so a
 builder can test without spending real money.
- **Testnet / mainnet.** A testnet is a copy of a chain where tokens have
 no value; mainnet is the real chain where tokens have value. Never send
 real funds to a testnet address, and never expect testnet tokens to be
 worth anything.
- **EVM.** Ethereum Virtual Machine: the execution engine Ethereum uses,
 shared by BSC, Base, Arbitrum, Optimism, Polygon, and most other chains
 in this guide. Non-EVM chains (Bitcoin, Solana, TRON, TON, Aptos,
 Starknet) speak different protocols.
- **WebSocket (WSS).** A long-lived connection over which a node pushes new
 blocks and events to you, instead of you asking again and again.
 **gRPC** is a faster binary protocol used by some providers for streaming.
- **IPFS / CID / pinning.** IPFS is a peer-to-peer file network. A file's
 address is its CID (content identifier), a hash of its contents. *Pinning*
 means paying a service to keep a copy available; unpinned files can
 vanish from the network.

### 1.2 How the tables work

Every table has the same columns:

| Column | Meaning |
| --- | --- |
| Provider | Who runs the service. |
| Endpoint | One example URL. Replace `<key>` with your own key. |
| Free plan | The name of the free tier and its price ($0). |
| Free limit | The quota: how much you get, and over what period. |
| Rate limit | The speed ceiling. |
| Chains | Which chains the free tier covers. |
| Key needed | Whether an account and key are required. |

Every provider also gets a short note: what it is good for, what breaks
first when you outgrow it, and the next paid step. Where two sources
disagree, the note says so and names the disagreement instead of picking a
winner silently.

### 1.3 The one rule that matters

**Never build a wallet on a single provider.** Keyless endpoints die
without notice (LlamaRPC answered HTTP 525 on every call in December 2026;
Ankr's keyless Ethereum endpoint started demanding a key). Free quotas
run out mid-month. Keep at least two providers per chain family, and keep
the switch as a configuration change, not a code change.

## 2. Free RPC providers

| Provider | Endpoint (example) | Free plan | Free limit | Rate limit | Chains | Key needed |
| --- | --- | --- | --- | --- | --- | --- |
| PublicNode | `https://ethereum-rpc.publicnode.com` | Keyless, $0 | No published quota | No published limit | ~62 chains | No |
| Solana Foundation | `https://api.mainnet-beta.solana.com` | Keyless, $0 | No monthly quota | 100 req / 10 s per IP; 4 req/s per method; 40 concurrent connections | Solana only | No |
| dRPC | `https://eth.drpc.org` | Free, $0/month | 50M CU / 30 days (~2.5M requests) | 25 RPS, public nodes only | 100+ chains | No for the keyless endpoint |
| Alchemy | `https://eth-mainnet.g.alchemy.com/v2/<key>` | Free, $0/month | 30M CU / month | 15 RPS (300 CU/s) | 100+ chains | Yes, no card |
| Ankr | `https://rpc.ankr.com/multichain/<token>` | Freemium, $0/month | 200M credits / month | Node API ~1,800 req/min; Advanced API 50 req/min | 45+ chains | Yes |
| Infura | `https://mainnet.infura.io/v3/<key>` | Core (Free), $0 | 3M credits / day | 500 credits/s | Ethereum, L2s, and more | Yes, 1 key |
| Chainstack | Per-chain endpoint | Developer, $0/month | 3M RU / month | 25 RPS (Solana mainnet 5 RPS) | 70+ chains | Yes, no card |
| GetBlock | Per-chain endpoint | Free, $0 | 50,000 CU / day | 20 RPS | 50+ chains | Yes, 2 tokens |
| BlockPI | Per-chain endpoint | Free, $0/month (registered) | 50M RU / month | 20 req/s, 400 RU/s | 70+ chains | Yes (registered); keyless Public RPC also exists |
| OnFinality | `https://<chain>.api.onfinality.io/public` | Developer, $0 | 400,000 RU / day | Up to 40 RU/s | 130+ networks | Yes (free key) |
| Dwellir | Per-chain endpoint | Free, $0 ongoing | 100,000 responses / day (~3M/month) | 20 RPS | 150+ networks | Yes |
| Validation Cloud | Per-chain endpoint | Free, $0 | 50M CU / month | 120 RPS, team-wide | Node API chains (see note) | Yes, no card |
| Helius | `https://mainnet.helius-rpc.com/?api-key=<key>` | Free, $0/month | 1M credits / month | 10 RPC req/s; DAS and Enhanced APIs 2 req/s | Solana only | Yes, no card |
| Tatum | `https://<chain>-mainnet.gateway.tatum.io` | Free, $0 | 100,000 credits, lifetime (never refills) | 3 RPS on full nodes | 130+ networks | Yes, 2 keys |
| 1RPC | `https://1rpc.io/eth` | Public, $0 | 200 requests / day | Not published | EVM, NEAR, Substrate, Starknet | No |
| NodeReal MegaNode | Per-chain endpoint | Free, $0 | 10M CU / month, shared across the account | 150 CUPS per key, 3 keys | BSC, ETH, Optimism, Aptos, Avalanche | Yes |
| Uniblock | `https://rpc.uniblock.dev` | Startup Free, $0/month | 40M CU / month | 1,000 CU/s | 300+ chains | Yes (X-API-Key) |
| Lava Network | Per-chain Gateway endpoint (`gateway.lavanet.xyz`) | Hobby, $0/month | 750,000 CU / month | 25 req/s | 28+ chains | Yes (1 project key) |
| SwiftNodes | `https://rpc.swiftnodes.io/rpc/<chain>?key=...` | Free, $0 | 250,000 requests / month | 20 req/s | 140 chains | Yes (free key) |

### PublicNode (Allnodes)

- **Good for:** a first connection with no signup, and as a failover leg.
 HTTPS and WebSocket both work without a key. The endpoint pattern is
 `https://<chain>-rpc.publicnode.com`.
- **What breaks first:** there is no published quota and no published rate
 limit, which cuts both ways — nothing to design against, and no promise
 that today's throughput survives tomorrow. There is no SLA. Archive and
 trace calls need a free Allnodes token; the keyless endpoint serves
 recent state only (a check on 2026-10-27 found a Solana transaction
 7 days old returned as missing). IPs are stored for at most 24 hours.
- **Failure mode:** over the unpublished limit you get HTTP `429`.
- **Next step:** a free Allnodes token raises limits and unlocks archive
 access. No paid tier is published.

### Solana Foundation public endpoint

- **Good for:** Solana development with no account at all.
- **What breaks first:** the limits are small and published in Solana's
 own cluster documentation — 100 requests per 10 seconds per IP, 4
 requests per second for any single method, 40 concurrent connections,
 100 MB per 30 seconds. The same documentation says plainly that the
 public endpoints are "not intended for production applications".
- **Failure mode:** HTTP `429` when the per-IP budget is spent.
- **Next step:** any keyed Solana provider in this table (Helius,
 Alchemy, Chainstack, Ankr).

### dRPC

- **Good for:** the largest free monthly allowance in this guide —
 50M CU per 30 days, roughly 2.5M requests — across 100+ chains, with
 archive, debug/trace, and WebSocket included on the free plan.
- **What breaks first:** the free plan runs on public nodes only, and a
 probe on 2026-12-02 found a 2-second timeout on the keyless endpoint.
 Older sources still cite 210M CU and 100 RPS; the current pricing page
 says 50M CU and 25 RPS, and the current page wins.
- **Failure mode:** quota spent means calls fail until the 30-day pool
 refills.
- **Next step:** Pro $49/month (163M CU, 300 RPS); Scale $199/month
 (664M CU, 600 RPS); pay-as-you-go $0.30 per 1M CU.
- **Source:** <https://drpc.org/pricing>

### Alchemy

- **Good for:** a permanent free plan for EVM chains with 30M CU a month at 15 RPS, with full archive access, 5 apps, and
 5 webhooks.
- **What breaks first:** no Debug/Trace methods on the free plan, and the
 throughput ceiling is 300 CU/s, so a burst of heavy calls stalls fast.
- **Failure mode:** over quota, calls fail until the monthly reset.
- **Next step:** pay-as-you-go. Note a conflict: the pricing page lists
 $0.50 per 1M CU for the first 300M a month, then $0.45, while the docs
 list a flat $0.525 per 1M CU. Check the live page before paying.
- **Source:** <https://www.alchemy.com/docs/reference/pricing-plans>

### Ankr

- **Good for:** one key across 45+ chains, and the Advanced API, which is
 the verified route for BSC and Base history (see
 `docs/FREE-PAID-GUIDE.md` §5). The same key also serves
 `ankr_getNFTsByOwner` for the wallet's NFT tab (15 EVM chains,
 DECISIONS §104): probed live 2026-12-12, HTTP 200, CORS *,
 50 assets on page 1 for a known holder, image URLs on ipfs.io.
 NFT calls share the history quota, so the tab fetches on open
 only and caches 10 minutes.
- **What breaks first:** the keyless public endpoints still exist for
 30+ chains, but Ethereum moved to the Freemium plan — `rpc.ankr.com/eth`
 now rejects keyless calls. The Advanced API is capped at 50 requests
 per minute (500 per 10 minutes) and costs 700 credits per call, so
 the 200M monthly credits buy about 285,000 Advanced API calls.
- **Failure mode:** HTTP `429` on the rate ceiling; HTTP `401` on a
 keyless call to a chain that now needs a key.
- **Next step:** Premium pay-as-you-go, $0.10 per 1M credits, $10
 minimum deposit.
- **Source:** <https://www.ankr.com/docs/rpc-service/service-plans/>

### Infura

- **Good for:** Ethereum and its L2s with a daily quota that resets at
 00:00 UTC — 3M credits a day, 500 credits a second, one API key.
- **What breaks first:** a single `eth_getLogs` call costs 255 credits
 and an `eth_call` costs 80, so log-heavy work burns the daily budget
 fast. Note a conflict: the pricing-page FAQ says 6M credits a day and
 2,000 credits a second; the docs table says 3M a day and 500 a second.
 This guide uses the docs table figure.
- **Failure mode:** HTTP `402` when the daily quota is spent; HTTP `429`
 on throughput overflow.
- **Next step:** Developer $50/month (15M credits/day, 4,000/s); Team
 $225/month (75M/day, 40,000/s).
- **Source:** <https://docs.infura.io/get-started/pricing/>

### Chainstack

- **Good for:** a flat billing model, 1 RU per call, 2 RU for archive,
 across 70+ chains, with WebSocket on the free plan and no card required.
- **What breaks first:** no archive, debug, or trace on the Developer
 plan, and `eth_getLogs` is capped at 100 blocks per call. Solana
 mainnet is capped at 5 RPS on Developer, against 25 RPS plan-wide.
- **Failure mode:** HTTP `429` past the monthly RU budget or the RPS
 ceiling.
- **Next step:** Growth $49/month (20M RU, 250 RPS); extra usage
 $20 per 1M RU.

### GetBlock

- **Good for:** a simple daily allowance, 50,000 CU a day at 20 RPS,
 with two access tokens.
- **What breaks first:** no top-ups and no archive on the free plan, so
 a busy day cannot borrow from a quiet one.
- **Failure mode:** HTTP `429` past the daily CU budget.
- **Next step:** Starter $49/month (90M CU).

### BlockPI

- **Good for:** a large free allowance with archive and debug/trace
 included — 50M RU a month at 20 requests a second for registered
 users. A keyless Public RPC also exists: 10 requests a second and
 200 RU/s, with no stated RU quota, but no WebSocket, debug, or trace.
- **What breaks first:** paid packages are prepaid and expire
 (Elementary covers 60 days, Premium 90 days), so an unused package is
 wasted money. Some chains end support on announced dates (ZetaChain
 mainnet RPC ended 2026-12-09, Abstract mainnet 2026-12-15).
- **Failure mode:** HTTP `429` past the RU or RPS ceiling.
- **Next step:** Elementary $49 for 500M RU (60 days); Premium $299 for
 4,000M RU (90 days); pay-as-you-go $0.01 per 50,000 RU.

### OnFinality

- **Good for:** a large free *daily* allowance — 400,000 response units
 a day at up to 40 RU/s — with archive access on every plan, and
 Substrate and Cosmos coverage next to EVM. Public endpoints such as
 `https://arbitrum.api.onfinality.io/public` exist, but the free public
 tier is tight (10 requests a minute reported).
- **What breaks first:** the Trace API is not on the free plan, and most
 methods cost 1 RU while `eth_getLogs` on Ethereum costs 3 RU. Note a
 conflict: OnFinality's marketing pages say "500,000 daily responses";
 the pricing page says 400,000 response units a day. This guide uses
 the pricing-page figure.
- **Failure mode:** HTTP `429` past the daily RU budget.
- **Next step:** Growth $49/month (20M RU/month, 200 RU/s, $6 per
 extra 1M); Accelerate $249/month (100M RU, 500 RU/s).
- **Source:** <https://onfinality.io/en/networks/arbitrum>

### Dwellir

- **Good for:** the simplest billing in this guide — 1 credit per
 response, the same for every method — with an ongoing free plan of
 100,000 responses a day at 20 RPS across 150+ networks, on its own
 bare-metal nodes.
- **What breaks first:** the free plan has no `eth_getLogs`, no trace,
 and no debug access, and no chat support. That rules it out as a
 history source, whatever the quota says.
- **Failure mode:** HTTP `429` past the daily response budget.
- **Next step:** Developer $49/month (25M responses, 100 RPS,
 `eth_getLogs` up to 500 blocks); Growth $299/month (150M, 500 RPS).
- **Source:** <https://www.dwellir.com/switch-from-quicknode>

### Validation Cloud

- **Good for:** the highest free RPS in this guide — 120 requests a
 second, team-wide — with 50M CU a month and no card required. Its
 self-serve chains include Hedera, XRPL, and Stellar alongside the big
 EVM chains, Solana, Aptos, Base, Berachain, Bitcoin, BSC, and Conflux.
- **What breaks first:** the 120 RPS limit is shared across the whole
 team, every endpoint, chain, and method; a batch of more than 120
 requests is rejected as a whole. The free plan has no request logs,
 no allow lists, and no Admin API.
- **Failure mode:** JSON-RPC error `-32077` over the limit; REST calls
 return HTTP `429` with a `Retry-After` header.
- **Next step:** Scale pay-as-you-go, $0.50 down to $0.35 per 1M CU by
 volume, with no team-wide limit.
- **Source:** <https://docs.validationcloud.io/nodeapi/about/billing>

### Helius

- **Good for:** Solana, and only Solana — with the best Solana free tier
 for a wallet: 1M credits a month at 10 RPC requests a second, DAS and
 Enhanced APIs at 2 requests a second, archive included, and
 LaserStream WebSocket included.
- **What breaks first:** 1M credits is small — about 1M standard calls,
 and `getProgramAccounts` costs 10 credits per call at 5 requests a
 second. Mainnet LaserStream gRPC is not on the free plan.
- **Failure mode:** HTTP `429` past the RPS ceiling or the monthly
 credit budget.
- **Next step:** Developer $49/month (10M credits, 50 RPS); Business
 $499/month (100M credits, 200 RPS, mainnet gRPC).
- **Source:** <https://www.helius.dev/docs/billing/plans>

### Tatum

- **Good for:** one key across 130+ networks, with RPC, a Data API,
 notifications, and MPC smart wallets behind it.
- **What breaks first:** the free allowance is 100,000 credits for the
 *life of the account* — it never refills. At 2 credits per standard
 call and 5 per `eth_call`, that is about 50,000 standard calls, total,
 ever, at 3 requests a second. Treat it as a trial that does not expire,
 not as a free plan.
- **Failure mode:** credits spent means calls fail until you pay; there
 is no monthly reset to wait for.
- **Next step:** Starter $49/month (4M credits/month, 200 RPS, archive
 nodes).

### 1RPC

- **Good for:** privacy, not volume. Requests pass through a relay
 running in a trusted execution environment (TEE); the service says it
 stores no request metadata. No key, no signup, 200 requests a day.
- **What breaks first:** 200 requests a day is one call every 7 minutes.
 There is no WebSocket on the public plan, and `eth_getLogs` is capped
 at 50 blocks. One probe on 2026-11-11 found `public.1rpc.io/base`
 answering HTTP `410`, "This endpoint has been discontinued" — check
 the chain list before relying on any single public URL.
- **Failure mode:** JSON-RPC error `-32001`, "You've reached the usage
 limit for your current plan"; the quota resets at 00:00 UTC.
- **Next step:** a free Starter key raises the quota to 1,000 requests
 a day; Personal is $9.90/month for 40,000 a day with WebSocket.

### NodeReal MegaNode

- **Good for:** BSC first and foremost — it is the verified source for
 BSC history via `nr_getAssetTransfers` at 250 CU per call — plus ETH,
 Optimism, Aptos, and Avalanche.
- **What breaks first:** the free 10M CU a month is shared across the
 whole account, and each key is capped at 150 CU per second. Two
 history reads per wallet (the documented pattern) cost 500 CU, so the
 free plan buys about 20,000 wallet reads a month.
- **Failure mode:** HTTP `429` past the CU or CUPS ceiling.
- **Next step:** Growth $39/month ($31.20 on annual billing) for 500M CU
 and 700 CUPS.
- **Source:** <https://docs.nodereal.io/docs/pricing-plan>

### Uniblock

- **Good for:** a single keyed RPC leg across 300+ chains, with 55+
 providers behind one gateway.
- **What breaks first:** the free plan allows 2 projects and 40M CU a
 month at 1,000 CU a second.
- **Failure mode:** HTTP `429` past the CU or per-second ceiling.
- **Next step:** Growth $49/month (500M CU, 2,000 CU/s).
- **Note:** the pricing page labels the Startup tier "Free", while the
 FAQ answers "Is there a free plan?" with "No. The entry tier is
 Startup..." The pricing page wins.
- **Source:** <https://uniblock.dev/pricing>

### Lava Network

- **Good for:** a free RPC leg on any of 28+ chains through one Gateway
 endpoint.
- **What breaks first:** 750,000 CU a month at 25 requests a second, on
 one project key.
- **Failure mode:** HTTP `429` past the monthly or per-second ceiling.
- **Next step:** Developer $29/month (50M CU, 100 RPS, archive data).
- **Note:** the access-plan docs describe a different Freemium tier (5M
 requests a month, 25 RPS, plus a public RPC at 30 RPS). The pricing
 page wins.
- **Source:** <https://www.lavanet.xyz/pricing>

### SwiftNodes

- **Good for:** a no-card, no-KYC keyed RPC leg on 140 chains, including
 WebSocket newHeads.
- **What breaks first:** 250,000 requests a month at 20 requests a
 second, with 1 WebSocket connection and 1 WS message a second for
 newHeads only.
- **Failure mode:** HTTP `429` past the monthly or per-second ceiling;
 the error message says when the limit resets.
- **Next step:** Starter $49/month (70 req/s, no monthly cap).
- **Note:** an older directory lists the free tier at 2 requests a
 second; the current site says 20. The current site wins.
- **Source:** <https://swiftnodes.io/>

## 3. Price and market-data APIs

These are the APIs that answer "what is this token worth" and "what did
this wallet hold". The wallet itself uses CoinGecko, CoinLore, DexScreener,
TonAPI, Coinbase, and DefiLlama (see `apps/web/src/wallet/price-fallbacks.ts`).
The rest are verified options a builder can add.

| Provider | Endpoint (example) | Free plan | Free limit | Rate limit | Chains / coverage | Key needed |
| --- | --- | --- | --- | --- | --- | --- |
| CoinGecko | `https://api.coingecko.com/api/v3` | Demo, $0 | 10,000 credits / month | 30 calls/min | 50+ endpoints, 1 year of history | Yes, 1 key |
| CoinLore | `https://api.coinlore.net/api/ticker/` | Free, $0 | No published limit | ~1 req/s recommended | 14,000+ coins | No |
| DexScreener | `https://api.dexscreener.com` | Free, $0 | No published quota | Pairs/tokens/search 300 req/min; profiles/boosts 60 req/min | DEX pairs, all chains | No |
| TonAPI | `https://tonapi.io` | Free, $0 | No monthly quota stated | 1 RPS REST | TON | No for keyless; key raises limits |
| Coinbase Exchange | `https://api.exchange.coinbase.com` | Public, $0 | No quota | 10 req/s per IP, bursts to 15 | Exchange market data | No for public data |
| Bitstamp | `https://www.bitstamp.net/api/v2` | Public, $0 | 10,000 req / 10 min | 400 req/s default (the 10-min cap binds first) | Exchange market data | No for public data |
| CoinMarketCap | `https://pro-api.coinmarketcap.com/v1/` | Basic, $0 | 10,000 credits / month | 30 req/min | 2.4M+ tokens, 120+ chains | Yes |
| Binance | `https://data-api.binance.vision` | Public, $0 | No quota | Spot 6,000 weight/min per IP; USD-M futures 2,400/min | Exchange market data | No for public data |
| Mobula | `https://api.mobula.io` | Free, $0 | 10,000 credits / month | 1 RPS | 96 chains | Yes |
| OKX Onchain OS (Market API) | `https://web3.okx.com` | Free, $0 | 100K Basic + 100K Premium calls / month | Not stated | 100+ chains | Yes |
| Chainbase | `https://api.chainbase.online` | Free, $0 | 200,000 credits / calendar month | 3 credits/s (Web3 API) | Omnichain data APIs + SQL | Yes |
| Zerion API (Blast) | `https://api.zerion.io` | Developer, $0 forever | 2,000 requests / day | 3 RPS | Wallet data, Blast + 40 chains | Yes |
| DeFiLlama | `https://api.llama.fi` | Free, $0 | No quota | Soft ceiling ~500 req/min | TVL, prices, stablecoins, bridges, DEX volumes | No |
| CoinStats API | `https://api.coinstats.app` | Free, $0 | 20,000 credits / month | 2 req/s | 120+ chains | Yes (free key) |
| Birdeye | `https://public-api.birdeye.so/defi/price` | Standard, $0 | 30,000 CU / month | 1 req/s | 180+ DEXes across major chains | Yes (x-api-key) |
| Codex | `https://graph.codex.io/graphql` | Almost free, $0/month | 10,000 CU / month | 5 req/s | 80+ networks | Yes (1 API key) |
| Nansen | `https://api.nansen.ai` | Free, $0/month | 100 trial credits, then 10 credits a day | 15 req/s; 300 req/min | 25+ chains | Yes |
| 1inch | `https://api.1inch.com/swap/v5.2/1/tokens` | Free, $0 | 100,000 API calls / month; 25,000 Web3 RPC calls / month | 60 calls/min | Swap on 13+ chains | Yes (Bearer or OAuth 2.1) |

### CoinGecko

- **Good for:** the default price source — the widest token coverage with
 a documented free tier, 50+ endpoints, and 1 year of history.
- **What breaks first:** 10,000 credits a month at 30 calls a minute is
 thin for a wallet that refreshes prices per token per user. The keyless
 public pool is shared and runs at about 5 calls a minute — usable for a
 demo, not for a product.
- **Note a conflict:** an older guide in this repo says the Demo plan
 allows 100 calls a minute; the provider's own page says 30. The page
 wins. One secondary source also says 100 a minute.
- **Failure mode:** HTTP `429` past the per-minute or monthly ceiling.
- **Next step:** Basic $35/month (100,000 credits, 250/min); Analyst
 $129/month (500,000 credits, 500/min).
- **Source:** <https://www.coingecko.com/en/api/acquisition/entry-plans?locale=uk>

### CoinLore

- **Good for:** a no-key, no-signup fallback when every keyed source is
 down. About 1 request a second is the recommended pace; no strict
 published limit and no paid tier exist.
- **What breaks first:** its coin IDs are CoinLore-specific integers and
 are reassigned across listings. A stale ID can silently quote the wrong
 price. Always resolve the ID fresh before you trust a quote.
- **Failure mode:** undocumented; treat any error as "fall through to
 the next source".
- **Next step:** there is none — no paid tier. It is a fallback, not a
 primary.

### DexScreener

- **Good for:** prices for DEX-traded tokens that no centralised feed
 lists, with no key and generous limits — 300 requests a minute on
 pairs, tokens, and search.
- **What breaks first:** profiles, boosts, orders, and metadata are
 capped at 60 requests a minute, and the free API covers DEX pairs
 only — it will not price a token that has never traded on a DEX.
- **Failure mode:** HTTP `429` past the per-minute ceiling.
- **Next step:** there is none documented — no paid tier is published.
- **Source:** <https://docs.dexscreener.com/api/reference>

### TonAPI

- **Good for:** TON prices, balances, and history from the TON
 ecosystem's own API. Keyless `GET /v2/accounts/{account}/nfts`
 also serves the wallet's TON NFT list (DECISIONS §104): probed
 live 2026-12-12, HTTP 200 keyless, 24 items for a known holder,
 preview thumbnails on cache.tonapi.io, trust field
 (whitelist/graylist/none/blacklist) used for spam hiding.
- **What breaks first:** the free tier is 1 request a second on REST, and
 the keyless docs disagree with each other — one page says 1 request per
 4 seconds, another says 1 per second. Assume the slower figure until
 you hold a key.
- **Failure mode:** HTTP `429` past the per-second ceiling.
- **Next step:** Lite $9.90/month (10 RPS); Standard $95/month (100 RPS).
- **Source:** <https://console.tonapi.io/>

### Coinbase Exchange

- **Good for:** exchange prices for major pairs with no key — 10 requests
 a second per IP, with bursts to 15.
- **What breaks first:** it covers listed pairs on one exchange only; a
 long-tail token is not here.
- **Failure mode:** HTTP `429` on exceed; back off and retry.
- **Next step:** private endpoints (account, orders) need a key and are
 capped at 15 requests a second per profile.
- **Source:** <https://docs.cdp.coinbase.com/exchange/rest-api/rate-limits>

### Bitstamp (retired from the wallet 2026-12-14)

- **Good for:** exchange prices with no key, at a high ceiling — 400
 requests a second by default.
- **What breaks first:** the second cap binds first: 10,000 requests per
 10 minutes. One source says 8,000 per 10 minutes; the docs page says
 10,000. This guide uses the docs figure.
- **Failure mode:** error `400.002` when the limit is exceeded.
- **Wallet status:** Bitstamp was the stablecoin chart fallback
 (USDC/USDT OHLC) until 2026-12-14, when a live-origin probe found
 its fetch failing from the wallet origin (server-side 403
 bot-wall, no CORS header that day). The leg now uses DefiLlama's
 coins chart on the already-pinned `coins.llama.fi` origin, and
 the Bitstamp origin was removed from CSP connect-src. Do not
 re-add without a fresh live-origin probe.
- **Source:** <https://www.bitstamp.net/api/>

### CoinMarketCap

- **Good for:** rankings, listings, and prices across 2.4M+ tokens on a
 documented free tier — 10,000 credits a month at 30 requests a minute.
- **What breaks first:** the free Basic plan is personal use only, covers
 30 endpoints, and includes **no historical data** — historical listing
 and quote endpoints answer HTTP `403` on the free plan. Credits are
 charged per record batch, so one call can burn several credits.
- **Failure mode:** HTTP `429` when credits or the per-minute limit run
 out; HTTP `403` on endpoints the free plan does not include.
- **Next step:** Hobbyist $29/month (110,000 credits, 12 months of
 history).
- **Source:** <https://pro.coinmarketcap.com/signup>

### Binance

- **Good for:** the highest free public market-data ceiling in this guide
, 6,000 request weight a minute per IP on Spot, with no key, on the
 market-data-only host `https://data-api.binance.vision`.
- **What breaks first:** the limit is per IP, not per key, so every
 process behind one address shares one budget. The weight of each
 endpoint differs; read the `rateLimits` array from `exchangeInfo` at
 startup instead of hard-coding numbers.
- **Failure mode:** HTTP `429` on exceed, with a `Retry-After` header.
 Keep calling after a `429` and Binance answers HTTP `418` — an IP ban
 lasting from 2 minutes to 3 days.
- **Next step:** none for market data. Account and trading endpoints need
 a key and carry order-count limits (100 orders per 10 seconds, 200,000
 a day on Spot).
- **Source:** <https://developers.binance.com/docs/binance-spot-api-docs/websocket-api/rate-limits>

### Mobula

- **Good for:** wallet-level data — portfolio, price history, OHLCV,
 token security, wallet profit-and-loss — across 96 chains on a genuine
 forever-free tier: 10,000 credits a month at 1 request a second.
- **What breaks first:** 1 request a second is slow for a wallet, and
 the credit weights bite where a wallet looks hardest: a portfolio
 lookup costs 1 credit *per chain*, price history and OHLCV cost 5,
 DeFi positions and token security cost 10. WebSocket feeds start at
 the $400 Growth plan. The docs describe a keyless demo host, but a
 probe on 2026-10-04 got HTTP `403`, "API access is unavailable on the
 Free plan" — do not rely on it. Mobula was acquired by fomo on
 2026-08-31; terms may move.
- **Failure mode:** HTTP `429` past the credit or RPS ceiling.
- **Next step:** Start-up $50/month (125,000 credits, 30 RPS).
- **Source:** <https://docs.mobula.io/pricing>

### OKX Onchain OS (Market API)

- **Good for:** market data across 100+ chains with a monthly free quota
 on both tiers, 100,000 Basic calls and 100,000 Premium calls a month,
 and some endpoints totally free.
- **What breaks first:** there is no WebSocket on the free tier, and the
 moment you pass the quota you are paying real money: Basic calls cost
 $0.0001 each and Premium $0.0002, billed through x402 in USDG or USDT
 on the X Layer network, from an OKX wallet. A runaway loop can spend
 without a second prompt.
- **Note:** an older transition-period figure said Basic included 1M free
 calls a month; the current docs table says 100,000. This guide uses the
 current table.
- **Failure mode:** past the quota, calls are charged per call instead of
 failing — set a spending cap before you ship.
- **Next step:** subscriptions from Starter $99/month (2M Basic,
 600K Premium).
- **Source:** <https://web3.okx.com/onchainos/dev-docs/market/market-api-fee>

### Chainbase

- **Good for:** structured chain data plus SQL over public datasets —
 200,000 credits a calendar month, resetting on the 1st, with 3 projects.
- **What breaks first:** the Web3 API rate limit is 3 credits a second on
 the free plan, and a SQL query costs a flat 100 credits. Unused credits
 do not roll over.
- **Failure mode:** HTTP `429` past the allowance, unless extra credits
 are enabled.
- **Next step:** Developer $99/month (10M credits, 30 credits/s);
 extra credits are $1 per 100,000 and never expire.
- **Source:** <https://docs.chainbase.com/resources/platform/credit/overview>

### Zerion API (Blast)

- **Good for:** wallet balances, history, and profit-and-loss across
 Blast and 40 other chains, on a free Developer tier that does not
 expire: 2,000 requests a day at 3 RPS.
- **What breaks first:** DeFi Positions, Wallet Portfolio Chart, and
 Wallet P&L endpoints are limited to 25% of every plan quota, so the
 free tier buys only 500 of those calls a day.
- **Note:** this is Zerion's wallet-data API. It is not the same "Blast"
 as Bware Labs' Blast API, which is discontinued (§6).
- **Failure mode:** HTTP `429` past the daily or per-second ceiling.
- **Next step:** Builder $149/month (250,000 requests/month, 10 RPS).
- **Source:** <https://zerion.io/api/blast/>

### DeFiLlama

- **Good for:** TVL, prices, stablecoins, DEX volumes and fees, and
 bridge lists, with no key and no quota — only a soft ceiling of about
 500 requests a minute.
- **What breaks first:** the ceiling is soft and sources disagree (one
 says about 500 requests a minute, another says about 500 per 5
 minutes). Yields and pools detail, unlocks, and derivatives are
 Pro-only, and the free and Pro APIs are separate services with
 different URL paths.
- **Failure mode:** HTTP `429` past the soft ceiling.
- **Next step:** Pro API $300/month or $3,000/year (1,000 req/min, 1M
 calls/month). The $49/month Pro dashboard plan does **not** include
 API access.
- **Full treatment:** free versus paid, pricing, methodology, and how Bawa uses it — see [docs/DEFILLAMA.md](DEFILLAMA.md).

### CoinStats API

- **Good for:** market, wallet, and portfolio data on 120+ chains from
 one key.
- **What breaks first:** 20,000 credits a month at 2 requests a second.
 DeFi positions, historical wallet balances, and commercial use need a
 paid plan.
- **Failure mode:** HTTP `429` past the credit or per-second ceiling.
- **Next step:** Starter about $49/month (1,000,000 credits).
- **Note:** free apps must show "Powered by CoinStats" attribution. A
 secondary source says commercial use is allowed on the free tier; the
 provider's own page says commercial use needs a paid plan. The
 provider's page wins.
- **Source:** <https://coinstats.app/api/>

### Birdeye

- **Good for:** token prices, OHLCV, token overviews, trades, and wallet
 portfolio data across 180+ DEXes.
- **What breaks first:** 30,000 CU a month. Multi-price, token security,
 search, and Smart Money endpoints need a paid plan, and the free tier
 has no overage.
- **Failure mode:** HTTP `429` past the CU or per-second ceiling.
- **Next step:** Lite $39/month (2.5M CU, 15 RPS).
- **Note:** the FAQ says Lite is 1.5M CU a month; the pricing page says
 2.5M. The pricing page wins. The 1 req/s free rate limit comes from
 secondary sources that read the pricing page (fincodelabs, 27 Nov 2026;
 cryptomarkets.tools).
- **Source:** <https://data.birdeye.so/docs/resources/faqs>

### Codex

- **Good for:** token prices, OHLCV, and on-chain data on 80+ networks
 over GraphQL.
- **What breaks first:** 10,000 CU a month at 5 requests a second, on
 1 API key.
- **Failure mode:** HTTP `429` past the CU or per-second ceiling.
- **Next step:** Growth from $360/month (3M CU).
- **Note:** the free plan carries a one-time $1 signup activation fee,
 charged once and never again. The 5 req/s rate limit and the endpoint
 come from a secondary source that read the docs (anchorterminal, 6 Nov
 2026). A keyless pay-per-request option also exists: $0.001 per query
 in USDC on Tempo, no account or key.
- **Source:** <https://www.codex.io/faq>

### Nansen

- **Good for:** wallet labels, token holdings, and on-chain activity on
 25+ chains.
- **What breaks first:** 100 trial credits, then a daily refill to 10
 credits — thin for anything beyond a few lookups a day. An
 address-labels lookup costs 10 credits.
- **Failure mode:** HTTP `429` past the 15 req/s or 300 req/min ceiling;
 calls past the credit balance fail until the next daily refill.
- **Next step:** Pro $49/month on annual billing ($69 monthly) for
 2,000 credits a month; extra credits $10 per 10,000.
- **Source:** <https://nansen.ai/api>

### 1inch

- **Good for:** swap quotes and token lists on 13+ chains, plus 25,000
 Web3 RPC calls a month from the same key.
- **What breaks first:** 100,000 API calls a month at 60 a minute, on
 1 app and 1 key.
- **Failure mode:** HTTP `429` past the monthly or per-minute ceiling.
- **Next step:** Startup $149/month on annual billing.
- **Note:** a 1inch Business account needs KYC. The Startup price comes
 from a secondary source (banklist, checked 2026-11-11); the docs page
 itself defers prices to the pricing page.
- **Source:** <https://business.1inch.com/portal/documentation/payment-methods/subscriptions>

## 4. Explorers and indexers

| Provider | Endpoint (example) | Free plan | Free limit | Rate limit | Chains | Key needed |
| --- | --- | --- | --- | --- | --- | --- |
| Etherscan V2 | `https://api.etherscan.io/v2` | Free, $0 | 100,000 calls / day | 3 calls/s | EVM chains, community endpoints only | Yes |
| Blockscout PRO | Per-chain instance API | Free, $0 | 100,000 credits / day | 5 RPS | EVM chains on Blockscout | Yes, on every tier |
| Routescan | `https://api.routescan.io` | Free no key, $0; Free with key, $0 | 10,000 / day; 100,000 / day with key | 2/s; 5/s with key | EVM chains on Routescan | No / Yes |
| Starkscan | `https://starkscan.co` | Free, $0 | 1M credits / month | Up to 120 REST req/min | Starknet | Yes (3 keys) |
| Aptos Labs | `https://fullnode.mainnet.aptoslabs.com/v1/` | Anonymous, $0 | 40,000 CU / 300 s per IP | Per-IP budget | Aptos | No |
| TronGrid | `https://api.trongrid.io` | Free key, $0 | 3,000,000 Credits / day | 500 Credits/s; keyless 100 Credits/s | TRON (mainnet, Shasta, Nile) | Yes for the full allowance |
| Tronscan | `https://apilist.tronscanapi.com` | Free key, $0 | 100,000 requests on the free-tier key | 5 req/s | TRON | Yes |
| TonCenter | TonCenter API | No key; Free key | No quota stated | 1 RPS; 10 RPS with a free key | TON | No / Yes |
| SoChain | SoChain API (v3) | No key; Free key, $0 | 2,500 lookups / day per IP; 75,000 req / month with key | Per-day / per-month quota | BTC, LTC, DOGE, ZEC + testnets | No / Yes |
| BlockCypher | `https://api.blockcypher.com` | Free, $0 | 1,000 req / day, 100 / hr | 3/s | BTC, ETH, LTC, DOGE, and more | No for read-only GETs |
| mempool.space | `https://mempool.space/api` | Keyless, $0 | No published numeric limit | Enforced with HTTP 429 | Bitcoin | No |
| Blockstream Esplora | `https://blockstream.info/api` | Keyless, $0 | No published numeric limit | Rate-limited, light use | BTC, testnet3/4, signet, Liquid | No |
| Solscan | `https://public-api.solscan.io` (public); `https://pro-api.solscan.io/v2.0` (Pro) | Public API, $0; Free key | See note — reported figures conflict | See note | Solana | No / Yes |
| The Graph | `https://gateway.thegraph.com/api/subgraphs/id/<id>` | Free, $0 | 100,000 queries / month | No published RPS | 60+ networks | Yes (Studio account) |
| Suiscan (Blockberry API) | Blockberry API | Free, $0 | No published numeric limit | Not published | Sui, Mina, IOTA | Yes (API key) |

### Etherscan V2

- **Good for:** the standard EVM explorer API — balances, history, token
 transfers, contract source and ABIs — on one key across chains.
- **What breaks first:** the free tier covers community endpoints only at
 3 calls a second and 100,000 calls a day, and **BSC and Base history are
 not on the free tier** — they need a paid plan. An older guide in this
 repo says the free tier allows 5 calls a second; the current pricing
 page says 3. The page wins.
- **Note:** the old per-explorer APIs (BscScan, PolygonScan, and the
 rest) were deprecated on 2025-08-15. One key and one base URL now cover
 every chain through the V2 API, with a `chainid` parameter. The free
 tier covers most chains, but BSC, Base, OP Mainnet, Avalanche C-Chain,
 Gnosis, HyperEVM, Robinhood Chain, and Arc are paid-only — a free key
 on those chains returns only contract source and ABI, which stay open
 on every chain at every tier. Abstract Mainnet API support was due to
 end on 2026-11-30. Full list:
 <https://docs.etherscan.io/supported-chains>
- **Failure mode:** HTTP `429` past the rate or daily ceiling; paid-only
 endpoints answer with an error on a free key.
- **Next step:** Lite $49/month (5/s, all chains); Standard $199/month
 (10/s, 200,000/day); Professional $399/month (30/s, 1M/day).
- **Source:** <https://etherscan.io/api/pricing>

### Blockscout PRO

- **Good for:** EVM chains that Etherscan does not cover, with a free
 tier of 100,000 credits a day at 5 RPS and no card required.
- **What breaks first:** a key is required on every tier, most endpoints
 cost 20 credits (about 5,000 calls a day), and Base, Polygon, and
 zkSync need a paid plan. The old per-instance keyless APIs were retired
 on 2026-07-01 — anything still calling them is on borrowed time.
- **Failure mode:** HTTP `429` past the credit or RPS ceiling; HTTP
 `401` without a key.
- **Next step:** Builder $49/month (100M credits/month, 15 RPS); Pro
 $199/month (500M, 30 RPS).
- **Source:** <https://docs.blockscout.com/devs/blockscout-api>

### Routescan

- **Good for:** EVM chains with a keyless free tier — 2 requests a second
 and 10,000 a day with no account at all — and 5 a second and 100,000 a
 day with a free key.
- **What breaks first:** the free plans require a backlink or a "Powered
 by Routescan.io APIs" mention, except for private use. The free RPC key
 covers `eth_*` methods only, at 1 RU a second and 86,400 RU a day.
- **Failure mode:** HTTP `429` past the daily or per-second ceiling.
- **Next step:** Standard $200/month (10/s, 200,000/day).

### Starkscan

- **Good for:** Starknet — the verified free route for the chain's
 history and RPC. The free tier gives 1M credits a month, up to 120 REST
 requests a minute, 3 keys, and commercial use is allowed.
- **What breaks first:** credits are weighted: a REST lookup costs 10, a
 page 30, a decoded read 50, an events or history page 50. The keyless
 RPC at `https://starkscan.co/rpc/v0_10/SN_MAIN` is capped per IP at 120
 light, 60 state, and 20 history reads a minute; a free key raises that
 to 600, 240, and 120. Only JSON-RPC v0.10 is served.
- **Failure mode:** HTTP `429` past the per-minute or credit ceiling.
- **Next step:** Developer pack $49 (10M credits, 12 months); Growth
 $149/month (40M credits).
- **Sources:** <https://starkscan.co/pricing>,
 <https://starkscan.co/docs/api/credits>,
 <https://starkscan.co/docs/rpc>

### Aptos Labs

- **Good for:** Aptos with no account at all — 40,000 CU per 300 seconds
 per IP on the full node and the indexer GraphQL endpoint alike
 (`https://api.mainnet.aptoslabs.com/v1/graphql`).
- **What breaks first:** anonymous access carries no SLA, and the budget
 is per IP, so shared networks share one allowance. A free Geomi key
 raises the limits; Geomi bills in CU on a usage-priced plan.
- **Failure mode:** HTTP `429` past the per-IP CU budget.
- **Next step:** a Geomi key (usage-priced; check the current rate on
 the Geomi pricing page before budgeting).

### TronGrid

- **Good for:** the official TRON endpoint, mainnet, Shasta, and Nile,
 with HTTP, JSON-RPC, and gRPC, plus the indexed v1 account APIs that
 carry TRC-20 history.
- **What breaks first:** version 1.12.0 (announced 2026-11-23) changed the
 meter from requests to Credits. A new free account gets 3,000,000
 Credits a day at 500 Credits a second; keyless traffic gets 100 Credits
 a second. A `getnowblock` call costs 80 Credits and a TRC-20 history
 call costs 200, so the daily budget buys about 15,000 history calls.
 Older guides still cite 100,000 requests a day and 15 QPS — those
 figures describe the old meter and are superseded.
- **Failure mode:** exceeding the limit blocks the key for 30 seconds
 with HTTP `403`; sustained excess throttles keyless traffic to
 1 request a second.
- **Next step:** paid plans are custom only — no public price. Contact
 the TRON Foundation.
- **Source:** <https://developers.tron.network/reference/rate-limits-1>

### Tronscan

- **Good for:** TRON labels, tags, risk data, and transfers — the data
 TronGrid does not carry.
- **What breaks first:** an API key has been required since mid-2025.
 The free-tier key allows 5 requests a second and 100,000 requests;
 the sources checked do not state the window for that 100,000 clearly,
 so treat it as a total allowance until the Tronscan account page says
 otherwise. Paginated endpoints cap at 200 records per request (some
 allow 500), and `start + limit` must stay at or below 10,000.
- **Failure mode:** HTTP `429` past the per-second ceiling; key
 revocation has been reported for sustained excess.
- **Next step:** paid tiers are listed on the Tronscan account page;
 no public price was verified for this guide.
- **Source:** <https://apilist.tronscanapi.com>

### TonCenter

- **Good for:** TON with no key at 1 request a second, or a free key at
 10 requests a second, one token per network.
- **What breaks first:** the free key is issued through the `@toncenter`
 Telegram bot, not a web dashboard, and prices above the free tier are
 charged in GRAM, not dollars.
- **Failure mode:** HTTP `429` past the per-second ceiling.
- **Next step:** Plus, 25 RPS for 2.5 GRAM a month; Advanced, 100 RPS
 for 25 GRAM a month.
- **Source:** <https://docs.ton.org/api/get-api-key>

### SoChain

- **Good for:** Bitcoin, Litecoin, Dogecoin, and Zcash with no key at
 2,500 lookups a day per IP, or a free key at 75,000 requests a month.
- **What breaks first:** the quota is small, but the failure mode is
 gentle — past the quota, lookups carry on at the free rate (2,500 a
 day) instead of breaking. API v2 is retired; v3 is current.
- **Failure mode:** throttling to the free rate, not an error.
- **Next step:** Hobby $35/month (500,000 requests).
- **Sources:** <https://sochain.com/pricing>,
 <https://sochain.com/docs/limits>

### BlockCypher

- **Good for:** read-only lookups with no token at all — GET requests
 need no key. A token is needed for POST and DELETE calls, confidence
 lookups, and webhooks.
- **What breaks first:** the free tier is small — 1,000 requests a day,
 100 an hour, 3 a second, 100 webhooks — and the hourly limits reset at
 the top of the hour UTC.
- **Note a conflict:** the pricing card says 1,000 requests a day and
 the FAQ on the same page says 2,000 a day; the docs say paid plans
 start at $119 a month while the pricing card lists Prototype at $150 a
 month. Both conflicts are retained here; check the live page.
- **Failure mode:** HTTP `429` past the hourly or daily ceiling.
- **Next step:** Prototype $150/month (5,000 requests a day) per the
 pricing card.

### mempool.space

- **Good for:** Bitcoin data with no key, no account, and no published
 numeric limit — the public API is free for prototyping and light use.
- **What breaks first:** there is no number to design against. The limit
 is enforced with HTTP `429`, and repeated excess can get the IP banned.
 The bulk block endpoint takes at most 10 blocks per call.
- **Failure mode:** HTTP `429`, then an IP ban for repeated excess.
- **Next step:** Enterprise — Silver $1,499/month, Gold $2,999/month,
 Platinum $5,999/month. The software is open source and self-hostable.
- **Source:** <https://mempool.space/docs/api/rest>

### Blockstream Esplora

- **Good for:** Bitcoin, testnet, signet, and Liquid with no key, on the
 public REST API at `blockstream.info`.
- **What breaks first:** no numeric limit is published for the public
 API, and it is rate-limited for prototyping and light use. The
 commercial Explorer API's free tier of 500,000 requests a month comes
 from Blockstream's own February 2025 announcement — check the current
 terms before relying on it. Self-hosting is heavy: about 600 GB for
 the node plus about 1.7 TB for the Esplora store, 16 CPUs, 64 GB RAM.
- **Failure mode:** HTTP `429` past the unpublished ceiling.
- **Next step:** Basic $40/month for 500,000 credits (secondary sources;
 verify on the current pricing page).
- **Source:** <https://blockstream.info/api>

### Solscan

- **Good for:** Solana account labels (100M+ labelled accounts), token
 holder lists, decoded activity, and CSV export — the explorer Solana
 users land on first.
- **What breaks first:** the free numbers are not published consistently.
 The public API at `https://public-api.solscan.io` needs no key and
 covers 15 endpoints; reported limits conflict (10 requests a second
 fair use, against 150 requests per 30 seconds and 100,000 a day). A
 free API key exists with "a lower rate limit" and core endpoints only,
 but no number is published. A pricing page observed in August 2026
 showed a Free API tier of 10M CU a month with attribution required,
 and Lite at $49 a month for 20M CU and 1,000 requests a minute.
- **Failure mode:** HTTP `429` past the unpublished ceiling.
- **Next step:** Lite $49/month (20M CU, 1,000 req/min). Pro pricing
 above Lite is gated behind a sales conversation, not published tiers.
- **Note:** Solscan has belonged to Etherscan since an acquisition
 announced 2024-01-03.

### The Graph

- **Good for:** custom indexing — you define a subgraph, the network
 indexes chain events into it, and your app queries it over GraphQL.
 The free tier is 100,000 queries a month, then $2 per 100,000 queries,
 payable by card or in GRT (billing settles on Arbitrum One).
- **What breaks first:** every query needs an API key from Subgraph
 Studio, and you write and deploy the subgraph yourself — there is no
 ready-made wallet-history endpoint. Substreams on the free tier covers
 7M processed blocks, 5 GiB egress, 5 workers, and 2 concurrent streams.
- **Note:** older chain docs say $4 per 100,000 queries; the current
 Studio pricing page says $2. The current page wins — 300,000 queries
 in a month costs $4 in total.
- **Failure mode:** queries past the free allowance are billed, not
 blocked — set a spending cap.
- **Next step:** Growth usage-based billing at $2 per 100,000 queries;
 no subscription to pick.
- **Source:** <https://TheGraph.com/studio-pricing/>

### Suiscan (Blockberry API)

- **Good for:** Sui accounts, transactions, coins, NFTs, and objects,
 plus Mina and IOTA data, from the same API platform. Suiscan is the
 explorer front end for the Blockberry API.
- **What breaks first:** the free plan is the default on signup, limited
 to 3 API keys per profile, with each endpoint priced in API credits —
 but no numeric credit or rate limit is published. Metadata, NFTs,
 collections, DeFi, marketplaces, and charts are paid-only.
- **Failure mode:** HTTP `429` past the unpublished ceiling; paid-only
 endpoints fail on a free key.
- **Next step:** paid pricing is not published — the docs pricing page
 reads "soon". A secondary directory lists a Pro API from $49/month
 (Lite).
- **Note:** the API key comes from the portal at `api.blockberry.one`.
 The docs pages checked publish no API base URL, so the endpoint column
 points at the API platform rather than a host.
- **Source:** <https://docs.blockberry.one/>

### Tonviewer

- **Good for:** browsing TON accounts, transactions, Jettons, and NFTs
 on the web. It has no public API — the site is a browser-only
 explorer, and its data comes from TonAPI (§3). There is no API key or
 endpoint to document, so it has a note here instead of a table row.
- **Note:** an unrelated third-party Python library on PyPI shares the
 name "Tonviewer"; it scrapes pages and is not the explorer's API.
- **Source:** <https://tonviewer.com/>

## 5. Other free infrastructure

### 5.1 Testnet faucets

A faucet sends a small amount of testnet tokens to a wallet so a builder
can pay gas and test without spending real money. Testnet tokens have no
value and cannot be moved to mainnet.

| Faucet | Networks | Amount per claim | How often | Requirements |
| --- | --- | --- | --- | --- |
| Alchemy faucets | Sepolia, Base Sepolia, Arbitrum Sepolia, Optimism Sepolia, Polygon Amoy, Solana Devnet, Monad, Ink Sepolia, Soneium Minato, Unichain Sepolia, World Chain Sepolia, ZKsync Sepolia, and more | 0.1 ETH (0.1 POL on Amoy, 0.1 SOL on Solana Devnet, 1 MON on Monad) | 1 request per wallet per 24 hours per network (12 hours on Hyperliquid) | Wallet holds at least 0.001 ETH on Ethereum mainnet, with mainnet activity and a low testnet balance. No Alchemy account. |
| Chainlink faucets | ~60 testnets, including Sepolia, Base Sepolia, Arbitrum Sepolia, Optimism Sepolia, Avalanche Fuji | 0.5 native token + 25 test LINK | Not published | Connect a wallet (MetaMask, WalletConnect, or Coinbase Wallet) and log in with GitHub for human verification. |
| Google Cloud Web3 faucet | Sepolia, Hoodi, and more | 0.05 Sepolia ETH (1 Hoodi ETH on Hoodi) | Rate-limited per Google account and address | Google account required; a 0.001 ETH mainnet balance check may apply when flagged. |
| Sepolia PoW faucet | Sepolia | Whatever you mine in the session | No fixed cooldown | None — enter an ETH address and mine in the browser. |
| QuickNode faucet | 23 blockchains, including Sepolia | Shown after entering an address (about 0.05 ETH on Sepolia) | 1 claim per network per 12 hours | Small mainnet balance on the claiming wallet. No QuickNode account, no X post. |
| thirdweb faucet | 500+ EVM testnets | 0.01 native token per chain per day | 1 claim per testnet per 24 hours | Connect a wallet and sign in to thirdweb. |
| Circle faucet | 38 testnets, including Sepolia, Base Sepolia, Arbitrum Sepolia, OP Sepolia, Polygon Amoy, Avalanche Fuji, Solana Devnet, Arc | 20 USDC (or EURC) per request | 1 request per address per token per network per 2 hours | None — no account, reCAPTCHA only. |

**Alchemy notes.** The 0.001 ETH gate applies to the same address that
receives the tokens — ETH on other networks does not count. Limits are
separate per network: a claim on Sepolia does not stop a claim on Base
Sepolia. The faucet page always shows the current list of networks and
amounts.

**Chainlink notes.** The 0.5 native token per claim is the largest single
drip of the faucets checked, and it is the only one that also sends test
LINK — needed for contracts that use oracle feeds, VRF randomness,
Automation, or CCIP. The cooldown is not published. Some regions or
periods may also require a small mainnet LINK balance as a check against
abuse.

**Google Cloud Web3 faucet notes.** 0.05 Sepolia ETH per drip,
rate-limited per Google account and address. The provider's own page is
JavaScript-rendered and returned no usable text on a direct read, so the
figures come from secondary sources that read the page (eco.com, 13 Oct
2026; onchainwiki, 8 Nov 2026; metana.io, 12 Nov 2026). Hoodi pays 1
Hoodi ETH per request.

**Sepolia PoW faucet notes.** No account, no mainnet balance, no fixed
amount: the payout scales with how long you mine in the browser tab.
Replenish it by sending unneeded Sepolia ETH to the address on the page.

**QuickNode faucet notes.** The base drip is free with no QuickNode
account and no X post; an X post doubles it, and paid QuickNode customers
double it again (up to 4x). The exact base amount is shown only after
entering an address; a secondary source that read the page measured about
0.05 ETH per 12 hours on Sepolia (datawallet). A small mainnet balance is
required on the claiming wallet.

**thirdweb faucet notes.** One universal faucet across 500+ EVM testnets,
reached from the Faucet section on any testnet chain page. The drip is
small (0.01 per chain per day), so treat it as a coverage tool, not a
volume tool. The faucet shows its remaining balance on load, so a dry tap
is obvious.

**Circle faucet notes.** 20 USDC per request, once every 2 hours per
address per token per network, across 38 testnets; EURC and cirBTC are
also available. The figures come from secondary sources that read the
provider's page (eco.com, 13 Oct 2026; metana.io, 12 Nov 2026;
datawallet, Oct 2026); the provider's own page confirms the faucet is
public and permissionless with no account required.

**Sepolia retirement.** A community-maintained faucet list claims Sepolia
is scheduled for retirement around 2026-09-30. Alchemy's faucet page still
serves Sepolia as of 2026-12-07, and the Ethereum Foundation has not named
a single successor in the sources checked. Check the Ethereum Foundation
blog before building long-lived tooling on Sepolia.

**Sources:** <https://www.alchemy.com/docs/faucets>,
<https://faucets.chain.link/sepolia>

**Sources for the new faucets:**
<https://cloud.google.com/application/web3/faucet/ethereum/sepolia>,
<https://sepolia-faucet.pk910.de/>, <https://faucet.quicknode.com/drip>,
<https://thirdweb.com>, <https://faucet.circle.com>

### 5.2 File storage (IPFS)

A wallet that shows NFT images or token icons needs somewhere to keep
files. IPFS pinning services keep a file available by its CID and serve it
through a gateway.

| Provider | Free plan | Free limit | Key needed | Notes |
| --- | --- | --- | --- | --- |
| Pinata | Free, $0/month | 1 GB storage, 500 files, 10 GB bandwidth/month, 10,000 requests/month, 1 gateway | Yes (JWT) | No card required. No private files on self-serve plans. No uptime guarantee on the free plan. No CDN on the free plan. Next step: Picnic $20/month (1 TB). |
| Storacha (web3.storage) | Mild, $0/month | 5 GB storage, 5 GB egress | Account + DID/UCAN auth, not a plain API key | Filecoin-backed hot storage. Overage $0.15/GB. Next step: Medium $10/month (100 GB). Reports conflict on whether a card is required for the free tier — one source says GitHub signup gives 100 MB free with no card, while email signup needs a card for the 5 GB. Check the signup page. |

**Pinata source:** <https://www.pinata.cloud/pricing>

### 5.3 Indexing on a one-time credit

Goldsky gives every new team a **one-time $100 credit** — not a monthly
free plan. The credit covers subgraphs, Turbo pipelines, and Feeds, needs
no card, and never refills; when it runs out, resources pause and you are
never charged. Limits on Starter: 3 subgraphs, 1 Turbo pipeline, Edge RPC
at 6,000 requests a minute in total and 500 a minute per IP, subgraph
queries at 20 per 10 seconds. Scale is usage-based: Edge RPC $5 per 1M
requests, Feeds $0.35 per 1,000 requests, subgraph worker hours $0.065 an
hour. It covers 150+ chains. Compose is Scale-only.

**Source:** <https://docs.goldsky.com/pricing/summary>

## 6. No free plan, trial only, or discontinued

These providers are named here so nobody wastes time on them expecting a
free tier. They are **not** free infrastructure.

| Provider | Status | What it actually offers | First paid step |
| --- | --- | --- | --- |
| QuickNode | Trial only | 1-month trial: 10M credits, 15 RPS, 1 endpoint, no card | Build $49/month (80M credits, 50 RPS) |
| NOWNodes | Trial only | Start: 100,000 requests, 15 RPS, 5 networks — first month only | Pro €20/month (1M requests) |
| Thirdweb | No free plan | Keyless public RPC endpoints exist in the registry with unpublished limits | Growth $99/month |
| Moralis | No free plan since 2026-09-01 | Old free plans stopped working on that date; keys and Streams were kept but paused | Starter $149/month (2M CU, 40 RPS); free trial on request only |
| Covalent GoldRush | Trial only | 14-day trial: 25,000 credits, 4 RPS, no card | Vibe Coding $10/month (10,000 credits) |
| Goldsky | One-time credit only | $100 credit once, never refills (§5.3) | Scale, usage-based |
| Blast API (Bware Labs) | Discontinued | Products no longer available; Alchemy acquired Bware Labs | None — former users get a refund or Alchemy credits with a 15% bonus |
| LlamaRPC | Dead | `eth.llamarpc.com` answered HTTP 525 on every call in December 2026 | None |
| Tenderly | No API access on the free plan | Free $0, no card, no trial — browser use only, no API access | Console (custom quote via sales; trials on request) |
| Dune | Trial only | API access needs an active trial or paid plan; free access after a trial is view-only, with no API exports, data writes, or alerts. Trial is 7 days with 2,500 credits | Analyst $75/month ($65 on annual billing), 4,000 credits |
| Dune Sim API | Discontinued | Sunset date Aug 1, 2026; signups disabled May 18, 2026 | None |
| NFT.storage | No free plan | NFT Long-Term Storage only: $4.99/GB one-time fee. The free Classic tier closed to new users; uploads ended 2024-06-30 | $4.99/GB one-time |
| Mintscan API | No free tier published | Website free to browse; API is credit-based, key by email approval (beta), no public price | No public starting price |

## 7. Choosing a stack for a wallet

These are combinations of verified rows above, not new claims. Pick one
provider per job, keep a second as failover, and keep the switch in
configuration.

- **Reading balances and sending calls on EVM chains.** Alchemy free
 (30M CU/month) as primary, dRPC keyless as failover. Add Chainstack
 Developer if you need a second keyed leg.
- **BSC and Base history.** Ankr Advanced API on the Freemium plan
 (200M credits/month) for both chains, with NodeReal `nr_getAssetTransfers`
 as the BSC-only fallback. The full lesson — why keyless scanners do not
 exist for these two chains — is in `docs/FREE-PAID-GUIDE.md` §5.
- **Solana.** Helius free (1M credits/month, DAS and Enhanced APIs
 included) as primary, Solana Foundation public endpoint as failover.
- **TRON.** TronGrid with a free key (3,000,000 Credits/day) as primary,
 Tronscan with a free key for labels and risk data.
- **TON.** TonCenter with a free key (10 RPS) for chain data, TonAPI free
 (1 RPS) for prices and history.
- **Bitcoin, Litecoin, Dogecoin.** SoChain with a free key (75,000
 requests/month) for lookups, mempool.space keyless for Bitcoin blocks
 and fees.
- **Aptos.** Aptos Labs anonymous access (40,000 CU per 300 seconds per
 IP); add a Geomi key when the per-IP budget binds.
- **Starknet.** Starkscan free (1M credits/month) for both REST and RPC.
- **Prices.** CoinGecko Demo (10,000 credits/month) as primary,
 DexScreener keyless (300 req/min) for DEX-traded tokens, Binance public
 (6,000 weight/min) for exchange pairs, CoinLore keyless as the last
 fallback. Never trust a single price source for a balance a user sees.
- **Custom indexing.** The Graph free (100,000 queries/month) when you
 need exactly the events you model; Goldsky's $100 one-time credit when
 you need managed subgraphs without a monthly bill yet.
- **Testnet work.** Chainlink faucets first (largest drip, includes test
 LINK), Alchemy faucets as the daily backup.

## 8. What was not verified

All 20 providers named during planning were verified on 2026-12-07 and
moved into the tables above or into §6. Nothing is left open from that
list.

- **RPC providers:** Uniblock, Lava Network, and SwiftNodes are in §2.
 Tenderly is in §6: its free plan has no API access.
- **Data APIs:** CoinStats API, Birdeye, Codex, Nansen, and 1inch are in
 §3. Dune is in §6 (trial only) and the Dune Sim API is in §6
 (discontinued).
- **Explorers:** Suiscan is in §4. Tonviewer has no public API, so it has
 a note in §4 instead of a row. Mintscan is in §6 (no free tier
 published). The Etherscan chain explorers are folded
 into the Etherscan V2 note in §4: the old per-explorer APIs closed in
 August 2025.
- **Storage:** NFT.storage is in §6 (no free plan).
- **Faucets:** Google Cloud Web3, Sepolia PoW, QuickNode, thirdweb, and
 Circle are in §5.1.

New providers named after this check belong here until they are verified
on their own page.

---

*Checked 2026-12-07. Every figure comes from the provider's own pricing
or documentation page, or from a secondary source that quotes that page
verbatim where the provider's own page could not be opened directly. Where
a link is shown, it is the provider's own page as returned during
checking. Prices and limits change — open the provider's page and re-check
before you budget, and never ship a key in client code.*
