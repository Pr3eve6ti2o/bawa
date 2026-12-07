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

In December 2026 Bawa pulled a full snapshot of the free API: 10.74 GB,
9,741 files, covering 9,197 protocols, 441 chains, and 444 stablecoins.
The top chains by TVL in that snapshot were Ethereum `$69.88`B, Solana
`$8.41`B, Tron `$6.42`B, and Base `$5.59`B. The top protocols were
Binance CEX `$97.63`B, OKX `$24.13`B, Lido `$14.06`B, and Aave V3
`$12.68`B. The harvest lives on the build machine, not in this repo —
10 GB cannot live in git — and the figures above are a 2026-12-07
snapshot, not live data.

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

## Sources

- Pricing and tiers: [docs.llama.fi](https://docs.llama.fi/pro-api)
- Free versus Pro API, hosts, and endpoints:
  [api-docs.defillama.com](https://api-docs.defillama.com)
- Methodology: [docs.llama.fi](https://docs.llama.fi)
- Upgrade and billing:
  [defillama.com/subscription](https://defillama.com/subscription)
- Bawa's own harvest: the free-API snapshot described in §7 above;
  the harvest record is `~/workspace/defillama-harvest/REPORT.md`.
