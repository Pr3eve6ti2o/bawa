# DefiLlama — free and paid, and what Bawa uses it for

DefiLlama is the open DeFi data aggregator Bawa uses as ground truth for
what the wallet must cover: which chains matter, which protocols are
biggest, which stablecoins people actually hold, and where the yield is.
It tracks decentralised finance across chains, protocols, and tokens, and
it publishes both a free public API and paid tiers. This doc says what each
tier gives you, what it costs, and how Bawa uses the free tier — from the
official docs, not from memory.

All prices and limits below were read from the official docs on
2026-12-07. DefiLlama changes its pricing; check the docs before you buy.
All TVL figures from Bawa's own harvest are a 2026-12-07 snapshot — TVL
moves daily, so treat them as a snapshot, not a live quote.

## 1. What DefiLlama tracks

DefiLlama tracks more than total value locked. The metrics it publishes
are:

| Metric | What it measures |
| --- | --- |
| TVL | Value locked in protocol smart contracts |
| RWA | Real-world assets on chain |
| Fees and revenue | What protocols earn |
| DEX volume | Decentralised exchange trading volume |
| Perp volume | Perpetuals trading volume |
| Options volume | Options trading volume |
| Aggregator volume | DEX aggregator volume |
| Bridge aggregator volume | Bridge aggregator volume |
| Yields | Staking and lending yields across pools |
| Stablecoins | Stablecoin supply and peg data |
| Emissions | Token emissions |
| Oracles TVS | Total value secured by oracles |
| Coin prices | Token prices |
| Bridges | Cross-chain bridge volumes and routes |
| Token rights | Token holder rights data |
| Equities | Tokenised equities |
| Pre-IPO | Pre-IPO token data |

Each metric has an open-source adapter repository. Anyone can contribute
an adapter or list a project by pull request — the data is community
maintained, not a black box.

## 2. How TVL is counted

TVL is the value locked in a protocol's smart contracts, priced via
CoinGecko, with on-chain methods for illiquid tokens. The rules that
matter for reading the numbers:

- No double-counting within a protocol. A dollar locked in one protocol
  is counted once, even if it passes through several of its contracts.
- Native token staking is **not** counted. Staking a chain's own token
  does not add to that chain's TVL.
- Bridges are counted, but **not** attributed to any chain. Bridge TVL
  sits outside the per-chain totals.
- Smart-contract wallets (Argent, Gnosis Safe) are **not** counted.
- TVL is counted on the chain where users deposited, not where the
  protocol's contracts live.

If two sources give different TVL figures for the same chain, the
difference is usually one of these rules. Check which rule applies before
assuming either figure is wrong.

## 3. Free — Open, `$0`

The free tier is called Open. It costs nothing and needs no account.

- **What you get:** TVL, revenue and fees, and prices. LlamaFeed, the
  free insights feed. Support by email and on the public Discord.
- **The public API:** four hosts, no key, rate limited —
  `api.llama.fi`, `coins.llama.fi`, `stablecoins.llama.fi`, and
  `yields.llama.fi`. About 31 free endpoints. Send a request and it
  answers; no registration, no header, no token.
- **Rate limit:** a soft ceiling of about 500 requests a minute. The
  sources disagree on the exact figure — one says about 500 a minute,
  another says about 500 per 5 minutes — so treat 500 a minute as the
  working ceiling and back off on HTTP `429`. Bawa's own harvest ran 8
  concurrent workers against the free API and hit no `429`.
- **What free does not give:** yields and pools detail, unlocks, and
  derivatives are Pro-only. Bawa's own probe confirmed that bridges,
  oracles, raises, and derivatives return HTTP `402` on the free API —
  they are paid endpoints, not free ones you have misspelt.
- **Free and Pro are separate services.** The free and Pro APIs have
  different URL paths. Free `/protocols` becomes Pro `/api/protocols`.
  Do not point a free client at the Pro host, or a Pro client at the
  free host; neither will work.

Free is enough for the wallet build. Bawa's entire harvest ran on the
free API.

## 4. Pro — `$49` a month or `$490` a year

Pro is the paid dashboard plan, for people who analyse DeFi rather than
call an API. It has a 7-day free trial.

What Pro adds over Open:

- LlamaAI conversational analysis — ask questions about the data in
  plain language. Deep research is 5 questions a day, 3 a day during
  the trial.
- Pro custom dashboards, with custom columns.
- CSV downloads (disabled during the trial).
- LlamaFeed premium insights.
- DefiLlama Sheets — the data in Google Sheets and Excel.
- Access to upcoming products.

The common purchasing mistake, stated plainly: **API access is not
included in the Pro plan.** That is verbatim from the official docs. If
you buy Pro expecting to call the API, you will be disappointed — Pro
gives you the dashboard, not the API. The API is the next tier.

## 5. API — `$300` a month or `$3,000` a year

The API tier is for people who call the data from code. It includes
everything in Pro, plus:

- TVL, revenue and fees, and prices API endpoints.
- All data categories — unlocks, active users, token liquidity, and
  more.
- Priority support.

Limits: 1,000 requests a minute, 1 million calls a month, and `$0.60`
per 1,000 additional calls after the 1 million limit.

Authentication: send every request to `pro-api.llama.fi` with the
`x-api-key` header carrying your API key. About 38 Pro-exclusive
endpoints, plus all the free ones. The API reference is at
[api-docs.defillama.com](https://api-docs.defillama.com).

## 6. Enterprise — custom pricing

Enterprise is a negotiated plan for teams that need more than the API
tier. It includes everything in Pro and API, plus:

- Direct raw database access.
- Custom bespoke solutions.
- Hourly data.
- Non-public data — for example, TVL breakdowns by token address.
- Custom data licensing.

Contact [sales@defillama.com](mailto:sales@defillama.com) for pricing.

Payment for the paid tiers is by crypto or credit card, with monthly and
yearly billing. Upgrade at
[defillama.com/subscription](https://defillama.com/subscription).

## 7. What Bawa uses DefiLlama for

Bawa uses the free tier, and only the free tier. No paid DefiLlama plan
has been bought for this repo.

In December 2026 Bawa pulled a full snapshot of the free API: 11.66 GB,
15,101 files, covering 9,197 protocols, 441 chains, 476 stablecoins, and
4,978 yield-pool charts. The top chains by TVL in that snapshot were
Ethereum `$69.88`B, Solana `$8.41`B, Tron `$6.42`B, and Base `$5.59`B.
The top protocols were Binance CEX `$97.63`B, OKX `$24.13`B, Lido
`$14.06`B, and Aave V3 `$12.68`B. The harvest lives on the build
machine, not in this repo — 11 GB cannot live in git — and the figures
above are a 2026-12-07 snapshot, not live data.

The purpose of that harvest is the reason this doc exists. The data is
ground truth for **building the wallet**: which chains, protocols,
stablecoins, tokens, and yields the wallet must cover. When building, an
AI misses the main pointers and forgets some of them — the harvest is the
checklist that stops that happening. A builder working from this data
does not have to guess which chains matter or which stablecoins to
support; the TVL ranking says so, with numbers.

The Pro-gated endpoints Bawa's probe confirmed — bridges, oracles,
raises, and derivatives — stay out of the wallet until a paid tier is
bought. Nothing in the wallet depends on them today.

The wallet also uses DefiLlama's free prices API live:
`coins.llama.fi/prices/current/coingecko:<id>` is the price fallback
for the seven chains no other source covers (Fraxtal, Velas, Telos,
Songbird, Rootstock, PulseChain, XDC), added 2026-12-08 after each
price was verified live against CoinGecko the same day. A price is
used only when DefiLlama reports confidence 0.9 or above.

## 8. What the data shows — the harvest findings

This section is what the harvest actually found. Every figure is from
Bawa's own pull of the free API, a **2026-12-07 snapshot** — TVL, APY,
and supply move daily, so read them as a snapshot, not a live quote.
The full rankings (top 30 chains, top 50 protocols, top 20 stablecoins,
top 20 yield pools) are in the harvest record,
`~/workspace/defillama-harvest/data/GUIDE-SUMMARY.md`, and the
wallet-builder checklist is in
`~/workspace/defillama-harvest/data/WALLET-BUILD-POINTERS.md`. The
endpoint reference for every figure below is the DefiLlama API
documentation at
[api-docs.defillama.com](https://api-docs.defillama.com), which lists
the free endpoints (no key) and the Pro endpoints (key required)
separately.

### Top 10 chains by TVL

| # | Chain | TVL |
| --- | --- | --- |
| 1 | Ethereum | $69.88B |
| 2 | Solana | $8.41B |
| 3 | Tron | $6.42B |
| 4 | Base | $5.59B |
| 5 | Binance | $5.05B |
| 6 | Hyperliquid L1 | $3.01B |
| 7 | Bitcoin | $1.98B |
| 8 | Ink | $1.75B |
| 9 | Arbitrum | $1.67B |
| 10 | Robinhood Chain | $1.51B |

Ethereum alone holds more TVL than the next nine chains combined. A
wallet that covers the top 10 covers the overwhelming majority of
value locked in DeFi.

### Top 10 protocols by TVL

| # | Protocol | TVL | Category |
| --- | --- | --- | --- |
| 1 | Binance CEX | $97.63B | CEX |
| 2 | OKX | $24.13B | CEX |
| 3 | Lido Liquid Staking | $14.06B | Liquid Staking |
| 4 | Aave V3 | $12.68B | Lending |
| 5 | Bybit | $12.35B | CEX |
| 6 | Bitfinex | $9.88B | CEX |
| 7 | Robinhood | $8.77B | CEX |
| 8 | Morpho Blue | $8.19B | Lending |
| 9 | SSV Network | $7.62B | Staking Pool |
| 10 | LayerZero V2 | $6.70B | Bridge |

Note the shape of this list: six of the top 10 are centralised exchanges
(CEX), not on-chain protocols. Their TVL is exchange-held value counted
by DefiLlama, and it dwarfs the largest on-chain lending and staking
protocols. A wallet builder should not read this as "support Binance CEX
first" — it is a reminder that most value in the DefiLlama ranking sits
in venues the wallet does not custody, while the on-chain protocols the
wallet does touch (Lido, Aave V3, Morpho Blue, LayerZero V2) are the
ones to get right.

### Top 10 stablecoins by circulating supply

| # | Stablecoin | Symbol | Circulating |
| --- | --- | --- | --- |
| 1 | Tether | USDT | 172.25B |
| 2 | USD Coin | USDC | 69.26B |
| 3 | Ethena USDe | USDe | 4.59B |
| 4 | Sky Dollar | USDS | 4.19B |
| 5 | Dai | DAI | 3.59B |
| 6 | Ripple USD | RLUSD | 2.77B |
| 7 | Global Dollar | USDG | 2.51B |
| 8 | PayPal USD | PYUSD | 2.35B |
| 9 | World Liberty Financial USD | USD1 | 2.12B |
| 10 | United Stables | U | 1.61B |

USDT and USDC together are about 241.5B of circulating supply — more
than fifty times the third-largest stablecoin. The wallet must support
USDT and USDC on every chain it lists, before anything else. The rest
of the top 10 are worth supporting where their chains are supported,
but none of them is close to the top two in size.

### Top 10 yield pools by APY — read with care

| # | Project | Chain | APY | Pool TVL |
| --- | --- | --- | --- | --- |
| 1 | dedust | TON | 992898.22% | $49.1K |
| 2 | blackhole-clmm | Avalanche | 826577.18% | $11.0K |
| 3 | ekubo | Starknet | 262384.10% | $21.4K |
| 4 | meteora-dlmm | Solana | 93253.68% | $12.1K |
| 5 | ekubo | Starknet | 82495.66% | $20.7K |
| 6 | ekubo | Starknet | 52829.63% | $10.2K |
| 7 | meteora-dlmm | Solana | 50891.87% | $10.4K |
| 8 | meteora-dlmm | Solana | 41404.01% | $10.3K |
| 9 | supernova-cl | Ethereum | 39309.00% | $175.8K |
| 10 | meteora-dlmm | Solana | 39007.39% | $27.4K |

Do not take this table at face value. Every pool in it holds tens of
thousands of dollars — the largest is $175.8K — and the APYs are
six-figure percentages on tiny, illiquid pools. They are not sustainable
yields and not a guide to where real yield is. A wallet builder should
rank yield by TVL-weighted APY, not raw APY, and should treat any pool
under about $1M TVL as noise. The table is kept here because it is what
the data says, and because it shows the trap: sorting by APY alone
surfaces the smallest pools first.

### Coverage the wallet must not miss

Cross-checking the top 30 chains by TVL against Bawa's 87-chain
registry found **9 chains missing**, plus one partial. Lane E (redo2,
2026-12-09) decided all ten: 8 added to the 95-chain registry, 2
still out with the reasons recorded in
`~/workspace/bawa-redo2-fixes/lane-e/REPORT.md`:

| Chain | TVL | Status |
| --- | --- | --- |
| Robinhood Chain | $1.51B | Added 2026-12-09 (3 live RPCs, ETH, TWC coin 10004663) |
| Arc | $795.20M | Added 2026-12-09 (2 live RPCs, USDC, TWC coin 10005042) |
| Plasma | $455.46M | Added 2026-12-09 (2 live RPCs, XPL, TWC coin 9745) |
| Anubis | $425.70M | Still out — single live RPC and no price leg for the native gas asset (see REPORT.md) |
| Stable | $415.14M | Added 2026-12-09 (2 live RPCs, USDT0) |
| Sui | $409.49M | Added 2026-12-09 (GraphQL endpoint; JSON-RPC deprecated) |
| Bittensor | $288.70M | Still out — no Wallet Core coin and no in-app sr25519 derivation (see REPORT.md) |
| Provenance | $203.14M | Added 2026-12-09 (2 live RPCs, HASH, in-app bech32 derivation) |
| Pharos | $167.25M | Added 2026-12-09 (3 live RPCs, PROS) |
| Hyperliquid L1 | $3.01B | Added 2026-12-09 (info API; the registry now has the L1 as well as `hyperevm`) |

This is exactly the kind of pointer the harvest exists to catch: nine
of the thirty largest chains by TVL were not in the wallet's registry,
and the sixth-largest chain was only half represented. Eight are now
in; the two still out have their reasons recorded, not left open.
The full per-chain checklist is in
`~/workspace/defillama-harvest/data/WALLET-BUILD-POINTERS.md`.

### What the harvest could not get

Two gaps are worth recording so nobody re-proves them:

- **Pro-gated endpoints (HTTP 402):** bridges, oracles, raises, and
  derivatives. They need the API tier (§5), not the Pro dashboard
  plan (§4). The account's plan was never confirmed, so they stay
  gated.
- **Lending and perps overviews (HTTP 500):** both return a server
  error from DefiLlama's side on every attempt. They are unavailable,
  not merely ungated. The yields API also rate-limits hard (about 50%
  HTTP `429` even at one request a second); the 4,978 yield charts on
  disk are the top 5,000 pools by TVL, with 22 still failing.

## Sources

- Pricing and tiers: [docs.llama.fi](https://docs.llama.fi/pro-api)
- Free versus Pro API, hosts, and endpoints:
  [api-docs.defillama.com](https://api-docs.defillama.com)
- Methodology: [docs.llama.fi](https://docs.llama.fi)
- Upgrade and billing:
  [defillama.com/subscription](https://defillama.com/subscription)
- Bawa's own harvest: the free-API snapshot described in §7 above;
  the harvest record is `~/workspace/defillama-harvest/REPORT.md`.
  The rankings and the wallet-builder checklist are in
  `~/workspace/defillama-harvest/data/GUIDE-SUMMARY.md` and
  `~/workspace/defillama-harvest/data/WALLET-BUILD-POINTERS.md`.
