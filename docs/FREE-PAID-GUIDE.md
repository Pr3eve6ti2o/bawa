# Paid and free — what Bawa costs to run

This is the canonical Paid/Free guide. If another Bawa document disagrees
with this one about what is free, what needs a key, or what is paid, this
guide wins and the other document needs correcting.

- **Checked:** 2026-12-25, against the code and registry in this repository
  (95 chains, 94 balance-verified, 34 history-verified, 33 payable;
  registry updated 2026-12-25).
- **Provider figures are snapshots.** Each figure names where it was
  recorded and when. Most tier figures come from
  [FREE-INFRASTRUCTURE.md](FREE-INFRASTRUCTURE.md) (checked 2026-12-07);
  older figures keep their own date. A figure marked **unverified** has no
  dated provider source in this repository — do not budget or pay from it.
- **Re-check rule:** never pay from a figure in this guide without opening
  the provider's own pricing page first, on the day you pay, and checking
  that the plan covers the exact chain you need. If the provider's page
  disagrees with this guide, the page wins and this guide must be corrected
  and re-dated.

Related documents: [README](../README.md) ·
[BUILD-WITH-PROMPTS.md](BUILD-WITH-PROMPTS.md) ·
[FREE-INFRASTRUCTURE.md](FREE-INFRASTRUCTURE.md) (47-provider tier detail) ·
[PRICE-FEED.md](PRICE-FEED.md) · [DEFILLAMA.md](DEFILLAMA.md) ·
[CREATE-THIS-SPEC.md](CREATE-THIS-SPEC.md) (§12 Buy, §20 keys and proxy,
§33.3 optional features) · [CREDITS.md](CREDITS.md) (licences)

## The answer in 30 seconds

1. **Bawa itself is free** (MIT). Running it as shipped costs **$0 in
   provider fees**: balances, most history, prices, LI.FI, Velora and STON.fi quotes and NFTs on 25 chains run
   on keyless public endpoints or free keys.
2. **Exactly two features that run as shipped need a free key:** BSC
   history (NodeReal) and Base history plus 15-chain EVM NFTs (Ankr).
   Without those keys the wallet says "not set up yet" for those features
   instead of showing made-up data. Every other feature that runs as shipped works with no account and no key; gated features are in point 3.
3. **Everything paid is optional and gated.** Buy providers are shells
   whose keys have not been provided. Relay swap quotes need a secret key
   behind your own proxy. Solana NFTs need a DAS key. Five D2 history
   chains sit behind a gate, unimported. Audits and a bug bounty are
   external money, unpriced. None of these blocks the free wallet.
4. **Hosting can be $0** on a free static host. Network gas and swap fees are separate; they are not provider fees. No hosting price is recorded in this repository;
   see §6.

## 1. The Paid/Free table (25 rows)

Legend: **Free–keyless** = no account, no key. **Free–key** = a free
account and key are required. **Paid** = money required for that route.
**Backend** = needs a server or proxy you run; its cost is your hosting.
"Recorded" = the figure is in this repository with a check date; re-verify
before paying.

| # | Capability | Free route (as shipped) | Key needed? | Paid / gated route (optional) | Evidence and date |
| --- | --- | --- | --- | --- | --- |
| 1 | Bawa code (web + integrated Android wallet) | MIT, $0 under the root `LICENSE`; the Android app is the integrated full wallet, not a starter. One non-OSS runtime dependency: ML Kit barcode scanning (proprietary SDK terms, on-device; §8) | No | — | `LICENSE`; `apps/web/package.json`; `apps/android/README.md`; `apps/android/DEPENDENCY-LICENCES.md` |
| 2 | Balances (94 balance-verified of 95 chains) | Free–keyless public RPCs (PublicNode, chain-operated endpoints, dataseeds) | No | Paid RPC (Alchemy, Infura, Chainstack and GetBlock free tiers exist; paid tiers recorded in FREE-INFRASTRUCTURE §2) or a self-hosted node — licence-free, you pay for the server | `README.md`; FREE-INFRASTRUCTURE §2, checked 2026-12-07 |
| 3 | History — 31 of 33 payable chains | Free–keyless indexers (Blockscout instances, Routescan, Etherscan V2 keyless on Linea, Aptos indexer, Starkscan, mempool.space, TronGrid and TonCenter keyless-throttled, Solana RPC, and others; per-chain detail in the appendix) | No. A free key raises TronGrid, TonCenter, Routescan and SoChain limits | Explorer paid tiers in §5.1. Warning: per-instance Blockscout APIs were retired 2026-07-01, so keyless Blockscout history runs on borrowed time; the keyed Pro fallback is priced in §5.1 | Appendix; FREE-INFRASTRUCTURE §4, checked 2026-12-07 |
| 4 | History — BSC | NodeReal MegaNode free tier: 10M CU/month at 250 CU/call, about 20,000 history reads/month | **Yes — free key** `VITE_NODEREAL_API_KEY`. Without it BSC history is "not set up yet" and BSC is not payable | NodeReal Growth $39/month recorded. Blockscout PRO is not the BSC route in the shipped wallet | `apps/web/src/wallet/adapters/nodereal.ts`; FREE-INFRASTRUCTURE, checked 2026-12-07 |
| 5 | History — Base | Ankr Advanced API freemium: 200M credits/month, no card; 700 credits/call at 50 requests/min, about 285k Advanced calls/month | **Yes — free key** `VITE_ANKR_API_KEY`. Without it Base history is "not set up yet" and Base is not payable | Ankr Premium pay-as-you-go $0.10 per 1M credits, $10 minimum deposit, recorded. Blockscout PRO does **not** cover Base — do not buy it for Base | `apps/web/src/wallet/adapters/ankr.ts`; FREE-INFRASTRUCTURE, checked 2026-12-07 |
| 6 | History — five blocked chains (opBNB, Metis, Fantom, Mode, Hemi) | Balances only. History is blocked and never faked; these chains are not payable | No slot exists — there is no env var to drop a key into | **No verified paid route is recorded.** Coverage, not price, is the open question; unblocking is an owner decision plus code work | §5.1; CREATE-THIS-SPEC §20.1 |
| 7 | History — five D2 chains (Robinhood, Plasma, Stable, Pharos, Hyperliquid) | Shell built, gated OFF, not imported by the app or registry. Nothing here runs as shipped | Gated env names exist in the shell only (§7); they are not shipped configuration | Plasma and Stable: one free Etherscan V2 key (3 calls/s, 100k/day, re-probed 2026-12-15). Robinhood: Etherscan paid-only, or a free Blockscout Pro key (5 RPS, 100k credits/day). Pharos: no route recorded (proxy, indexer, or partial log scan). Hyperliquid: keyless, but it is an exchange ledger, never payment proof | `apps/web/src/wallet/adapters/d2-history.ts` (only its test imports it); CREATE-THIS-SPEC §33.3 |
| 8 | Prices — primary (CoinGecko) | Free–keyless, about 5 calls/min from a shared IP pool; the provider calls this "not recommended for production". Attribution "Powered by CoinGecko" is required | No. Optional free Demo key `VITE_COINGECKO_DEMO_KEY`: 10,000 credits/month, 30 calls/min per the provider page (checked 2026-12-07). A code comment and PRICE-FEED still say 100/min — that figure is stale, do not rely on it | Basic $35/month and Analyst $129/month recorded (FREE-INFRASTRUCTURE §3). An older record adds Lite $499/month (checked 2026-11-24) and conflicts on the Basic rate (300/min vs 250/min) — re-check before paying | `apps/web/src/wallet/prices.ts`; FREE-INFRASTRUCTURE §3, checked 2026-12-07 |
| 9 | Prices — fallbacks | Free–keyless: CoinLore (about 1 request/s, no paid tier), DexScreener (300/min on pair endpoints, no documented paid tier), TonAPI (1 RPS keyless), Coinbase public (10 requests/s), DefiLlama (soft ceiling about 500/min, sources disagree), GeckoTerminal and Jupiter (keyless, throttled, wired 2026-12-15, terms accepted) | No | TonAPI Lite $9.90/month recorded; DefiLlama Pro API $300/month recorded (the $49 dashboard Pro does not include API access). CoinLore, DexScreener and Coinbase public have nothing to buy | `apps/web/src/wallet/prices.ts`; PRICE-FEED.md; FREE-INFRASTRUCTURE §3 |
| 10 | Prices — streaming | Default ON (`cex`): Binance, Bybit and OKX public streams, keyless. Pool legs are opt-in (`cex+pools`, plus public-RPC permission or your own WebSocket URLs) | No for the CEX legs. Your own Solana or EVM WebSocket URL is your cost if you supply one | No paid feed is wired; paid feeds were surveyed only (PRICE-FEED P22–P30) | `README.md` env table; `apps/web/src/wallet/price-feed-types.ts` |
| 11 | Swap quotes — keyless routes (LI.FI, Velora, STON.fi, gas.zip) | LI.FI keyless public routing (quote endpoint 75 requests/2 hours without a key); Velora no key, 8 EVM chains same-chain; STON.fi no key and no account, quotes work without integrator addresses; gas.zip public GETs, no key | No. A free LI.FI Partner Portal key raises its limit, but no config slot for it is wired in the app. STON.fi integrator fee addresses have no config slot either — that is code work, do not invent an env var | LI.FI and STON.fi paid tiers are not recorded in this repository — check the provider. Velora and gas.zip have no paid tier recorded; swap fees sit inside the quoted output (STON.fi DEX pool fee default 0.3% recorded in the code header) | `apps/web/src/wallet/swap-quotes.ts`, `velora-quotes.ts`, `stonfi-quotes.ts`, `gaszip-refuel.ts` |
| 12 | Swap quotes — Relay | **Not free as shipped.** Every Relay quote needs a secret API key or a short-lived token, so the app calls your proxy (`VITE_RELAY_PROXY_URL`, empty by default, which means "not set up" and no request is made) | **Backend plus secret key.** The secret never goes in the browser | Proxy hosting is your cost (§6). Relay key terms are Relay's. Recorded fee shape from Relay's docs: 0.00% bridge, 0.01–0.15% swaps, plus $0.02 flat (2026-11-26) — re-check before relying on it | `apps/web/src/wallet/relay-quotes.ts`; CREATE-THIS-SPEC §20.3 |
| 13 | Buy (fiat on-ramp) | **Nothing works free as shipped.** Seven providers are wired as shells and their keys have not been provided, so the Buy tile stays hidden until one is configured | Per provider (§4). Transak always needs a backend | Provider fees are charged to the buyer; the fee percentages in code have no dated source and are **unverified** (§4). The only operator-side figure recorded is Onramper go-live at $199/month, an **unverified** third-party figure recorded in code, undated | `apps/web/src/wallet/buy-providers.ts`; CREATE-THIS-SPEC §20.2, §33.3 |
| 14 | NFTs — 15 EVM chains | Ankr `ankr_getNFTsByOwner`, on the same free key and quota as Base history (row 5) | **Yes — free key** `VITE_ANKR_API_KEY`. Without it the wallet says EVM NFT lookup is not set up in this build | Same Ankr Premium route as row 5 | `apps/web/src/wallet/nfts/index.ts`; FREE-INFRASTRUCTURE, checked 2026-12-07 |
| 15 | NFTs — 25 more chains | Free–keyless: 19 EVM chains via Blockscout instances, TON via TonAPI, and Tezos, Hedera, XRP, Aptos and NEAR via their keyless indexers | No | Borrowed-time warning as row 3: per-instance Blockscout APIs retired 2026-07-01. Blockscout Pro free tier 100k credits/day keyed; Builder $49/month and Pro $199/month recorded | `apps/web/src/wallet/nfts/index.ts`; FREE-INFRASTRUCTURE, checked 2026-12-07 |
| 16 | NFTs — Solana | Wired but key-gated OFF. There is no reliable keyless DAS route; Solana is named unchecked, never shown as "none held" | **Free DAS key plus a flag.** Recorded free routes: Helius 1M credits/month, DAS 2 requests/s; QuickNode, Shyft and Alchemy free routes in CREATE-THIS-SPEC §33.3 (re-probed 2026-12-15). No account has been created | Helius Developer $49/month recorded. The spec warns a shipped wallet may need a paid tier or a proxy — check current pricing before deciding | `apps/web/src/wallet/nfts/solana-nfts.ts`; FREE-INFRASTRUCTURE; CREATE-THIS-SPEC §33.3 |
| 17 | NFTs — remaining 55 chains | No source wired. The chains are named unchecked in code (95 − 15 − 19 − 1 − 5 = 55), never shown as "none held" | — | A per-chain indexer is code work plus possibly a key or a paid plan. **Unpriced** — no figure is recorded | `apps/web/src/wallet/nfts/index.ts` (`NFT_UNCHECKED_CHAINS`) |
| 18 | Token list, verification, logos, gas estimation | Free, no key. Logos are vendored Trust Wallet Assets files (MIT, pinned commit), never fetched at runtime. Gas estimation uses `eth_estimateGas` and `eth_feeHistory` on the chain RPC; gas itself is a chain cost, not a service | No | Nothing to buy. A better RPC (row 2) is the only paid lever | `apps/web/src/wallet/tokens.ts`; §5.2 |
| 19 | Payment pages and the `bwk_` API key | Self-contained payer link with polling through the history routes above. No server required, links do not expire, the API key has no expiry and gates nothing server-side | No — but the row 4 and row 5 history keys still gate BSC and Base payment checks. A republish built with zero keys silently breaks those checks; the build guard is `BAWA_REQUIRE_PAYER_KEYS=1` | Optional self-hosted watch-only server and webhooks are your hosting cost (§6), decision-gated and not built | `README.md`; CREATE-THIS-SPEC §32–§33 |
| 20 | WalletConnect / dapp connection | Removed. Restoring it needs a free Reown Cloud project ID; no WalletConnect env var exists in `apps/web/.env.example` | Free account plus project ID | Licence trap: SDK 2.22.0 and later is under Reown's custom licence, with a commercial licence recorded above 500 MAU or 2.5M RPC/month; 2.21.0 is the last Apache-2.0 release. Either route needs an owner decision | `README.md`; CREATE-THIS-SPEC §33.3 |
| 21 | Hosting the static site and a domain | The wallet is static files. Any static host works, including a free tier. **No hosting or domain price is recorded in this repository — unverified; check your host and registrar** | No | Paid static hosting, a custom domain, and their renewals are your provider's prices. Nothing in Bawa requires a paid host | `README.md` (live site); §6 |
| 22 | Backend and proxy hosting | Not required for the free wallet. A backend becomes necessary only for Relay quotes (row 12), Transak or signing-based Buy pre-fill (row 13), or payment webhooks (row 19) | Secret keys live server-side only | **Your hosting cost; no figure is recorded in this repository — unverified.** Budget from your host's pricing page, not from this guide | CREATE-THIS-SPEC §20; §6 |
| 23 | Self-hosted node or indexer | Licence-free routes exist: Esplora (AGPL-3.0), ElectrumX (open source). Blockscout is source-available since 2026-04-22 — paid hosting or bundling needs a commercial licence | No | You pay for servers, archive storage, bandwidth and engineering time. **No figure is recorded — unverified** | §6; `docs/06-tracking/README.md` |
| 24 | Audits and bug bounty | Not done. Optional and external | — | **External money, unpriced in this repository.** The spec's position stands: need quotes, not estimates, plus owner word and funding | CREATE-THIS-SPEC §33.3 |
| 25 | Optional features (35) and required-build items (5) | 28 of the 35 optional features are builder time only, with no external cost recorded. The 5 required-build items are builder time only | Two optional features are free-account or licence-gated (WalletConnect, row 20; hardware wallets, per-vendor SDK licences to check). Four need external money, keys or a backend: audits (row 24), Buy setup (row 13), D2 history (row 7) and Solana NFT DAS (row 16). A fifth spec row, streaming, has since shipped keyless (row 10), so that row is stale | Builder-time estimates in the spec are planning figures, not commitments, and nothing optional is a build order | CREATE-THIS-SPEC §33.3 (40 rows = 5 + 35, counted 2026-12-23) |

Two labels to keep apart: there are **two different "five blocked chains"
sets**. Rows 6 and 7 name them. Never write just "the five blocked chains"
without saying which set — opBNB, Metis, Fantom, Mode and Hemi (no slot, no
verified paid route), or Robinhood, Plasma, Stable, Pharos and Hyperliquid
(gated shell, key routes recorded).

## 2. The free keyless default

With zero configuration — no accounts, no keys, no backend — the shipped
wallet provides balances on the balance-verified chains, history on 31 of
the 33 payable chains, prices with fallbacks and streaming, keyless swap
quotes (LI.FI, Velora, STON.fi, gas.zip), NFTs on 25 chains, token
verification and logos, gas estimation, and payment pages on the keyless
payable chains. That is the default this project is built around: paid
services are an upgrade path, never a requirement.

What keyless costs you is headroom, not money:

- **No SLA.** Free and keyless endpoints can throttle (HTTP 429) or go down
  with no one obliged to fix it. The wallet retries reads 3 times with
  back-off, caps itself at 4 concurrent network calls on refresh, spaces
  TonCenter requests by 1,100 ms, and treats prices as fresh for 10 minutes and polls about every 60 seconds while the tab is visible, so one person's use stays inside free limits.
- **Shared pools.** Keyless CoinGecko (about 5 calls/min, shared IP pool)
  is the tightest limit for a deployment many people use. The free Demo
  key (row 8) is the first step, not a paid plan.
- **Borrowed time on Blockscout.** Keyless per-instance Blockscout APIs
  were retired on 2026-07-01 and still answer today. History (row 3) and
  19-chain NFT lookups (row 15) sit on that retired path; the keyed Pro
  fallback is priced in §5.1 so the step is known before it is needed.
- **Nothing is faked when a source is missing.** A chain with no working
  indexer shows history blocked. A price no source can quote shows
  unavailable, never $0.00 and never a guess. A missing key is a visible
  "not set up yet" state. A balance that cannot be read keeps the last
  good value and says so.

## 3. The two free keys that matter: BSC and Base

BSC and Base look alike — both EVM, both payable, both with a free public
RPC — and their history answers are different. Neither has a keyless free
history indexer: Etherscan V2 is paywalled per chain, public Blockscout
instances are bot-gated, and Routescan does not index either chain.

- **BSC (chain 56)** reads history from NodeReal MegaNode
  (`nr_getAssetTransfers`). Free tier 10M CU/month at 250 CU/call; one
  read is 2 calls (incoming and outgoing), so about 20,000 reads/month,
  at most 10 rows per page. Key: `VITE_NODEREAL_API_KEY`. Paid step:
  Growth $39/month recorded (FREE-INFRASTRUCTURE, checked 2026-12-07).
- **Base (chain 8453)** reads history from the Ankr Advanced API
  (`ankr_getTransactionsByAddress` plus `ankr_getTokenTransfers`).
  Freemium 200M credits/month, permanent, no card. The same key also
  serves 15-chain EVM NFT lookups (row 14), sharing one quota. Key:
  `VITE_ANKR_API_KEY`. Paid step: Premium pay-as-you-go $0.10 per 1M
  credits with a $10 minimum deposit, recorded 2026-12-07.
- **The trap:** Blockscout PRO does not cover Base. Buying a Pro Builder
  plan ($49/month recorded) buys no Base history at all. Spend on the
  provider that serves the exact chain you need, and confirm coverage of
  the chain id before paying.

Both chains went live on 2026-12-04 with owner-provided free keys, probed
against known funded addresses (`apps/web/src/wallet/adapters/nodereal.ts`
and `ankr.ts`). Without the keys, BSC and Base history report "not set up
yet" and neither chain is payable — including on payment pages (row 19).

**Keys in the bundle are visible.** Every `VITE_*` value is inlined into
the shipped JavaScript at build time, so treat each one as public: scope
it narrowly, origin-restrict it where the provider allows, or put it
behind your own proxy. Secret keys (Relay, Transak, MoonPay's secret)
never go in a `VITE_*` variable at all.

## 4. Buy providers: shells, keys not provided

Buy is seven wired shells and no live provider. Six report
`not-configured` and Transak reports `needs-backend`;
`anyBuyProviderUsable()` is false, so the Buy tile is hidden until the
owner configures one. "Free to integrate" is not "free to the user":
provider fees are charged to the buyer, and whether a provider also
charges the operator is on the provider's own pages, not in this
repository.

| Provider | Env var | Readiness with a key | What the owner must provide | Fee copy in code — **unverified**, no dated source |
| --- | --- | --- | --- | --- |
| Ramp | `VITE_RAMP_HOST_API_KEY` | `ready` (public by Ramp's design, no server) | Onboarding and KYB for a production host API key | From 1.40%, bank transfer |
| MoonPay | `VITE_MOONPAY_API_KEY` (publishable `pk_` only; the secret is never read) | `ready-no-prefill` | Dashboard account, Account Review and Business Verification (KYB); a signing backend for address pre-fill | Up to 4.5%, card |
| Onramper | `VITE_ONRAMPER_API_KEY` | `ready-no-prefill` | Account and API key; go-live signing key pair plus a $199/month business plan (**unverified**: third-party figure recorded in code, undated) | Provider quotes per purchase |
| Banxa | `VITE_BANXA_PARTNER_REF` (a subdomain, not a key) | `ready` | Partner reference from Banxa onboarding | 1.99% card and Apple Pay; 0% other methods |
| Transak | None — no env var, no builder | Always `needs-backend` (the widget URL is minted server-side with the API secret, 5-minute single-use session) | A backend, with the API key and secret held server-side | Card 3.99% + $1; bank 2% + $1 |
| Mercuryo | `VITE_MERCURYO_WIDGET_ID` | `ready-no-prefill` (secret server-side) | Widget via an integration manager, plus the widget ID | Up to 5.5% card; 3% bank |
| Coinbase Onramp | `VITE_COINBASE_ONRAMP_APP_ID` (read in `onramp.ts`) | `ready` (session token server-side for secure init) | Onboarding and API keys | About 2.5%, card |

Do not republish the fee percentages as current pricing. They are planning
figures with no check date in the tree. Date and source them from the
provider before showing them to users as fact. KYC requirements, country
coverage and minimum purchase amounts are likewise provider terms that are
not recorded here — **unverified** until checked with each provider.

## 5. Service detail: history, prices, swaps, NFTs

### 5.1 History and explorer APIs

Recorded tiers below are from FREE-INFRASTRUCTURE §4 (checked 2026-12-07)
unless another date is given. The per-chain routes are in the appendix.

- **Etherscan V2.** Free key: 3 calls/s, 100k/day, community endpoints
  only. BSC, Base, OP Mainnet, Avalanche C-Chain, Gnosis, HyperEVM,
  Robinhood and Arc are paid-only — a free key returns only contract
  source and ABI there. Paid: Lite $49/month (all chains), Standard
  $199/month, Professional $399/month. Keyless Linea runs at 1 request
  per 5 seconds, probed live.
- **Blockscout PRO.** A key is required on every tier. Free: 100k
  credits/day at 5 RPS (about 5,000 calls/day at 20 credits per call).
  Builder $49/month, Pro $199/month. Base, Polygon and zkSync are paid
  chains on Pro. Per-instance keyless APIs retired 2026-07-01 — see the
  borrowed-time warning in §2.
- **Blockscout migration, verified 2026-12-26 (audit A063).** The
  yearless "July 1" deprecation is 1 July 2026: Blockscout moved all
  API traffic to the Pro API that day, legacy per-instance keys became
  inactive, and every call is meant to carry a Pro key
  (`proapi_` prefix, from dev.blockscout.com). The migration itself is
  a base-URL swap: `https://eth.blockscout.com/api/v2/...` becomes
  `https://api.blockscout.com/1/api/v2/...?apikey=...` — chain id in
  the path, key as a query parameter, same REST shapes. Per-instance
  hosts still answer keyless today (the §2 borrowed-time state), so
  history and NFT lookups keep working, but the plan is settled:
  when a per-instance host stops answering, add an optional
  build-time `VITE_BLOCKSCOUT_API_KEY` and route the Blockscout
  history/NFT bases through `api.blockscout.com/<chainid>` with the
  key attached; chains Pro does not cover (Base) stay on their
  existing routes (§3). Keyless limits recorded for the other
  metered providers: Velora free 1 RPS and 5,000/day, Koios public
  5,000/day and 100 per 10s (CORS-restricted), Routescan keyless 2/s
  and 10,000/day; STON.fi DEX API and Gas.zip publish no rate limit.
- **Routescan.** Keyless 2/s and 10k/day; free key 5/s and 100k/day.
  Free plans need a backlink or "Powered by" mention except for private
  use. Paid Standard $200/month recorded; an older record (checked
  2026-11-24) adds Advanced $300, Professional $400 and Pro Plus $550.
- **NodeReal and Ankr.** See §3. Older text saying their paid tiers had
  "no price recorded" is superseded: NodeReal Growth $39/month and Ankr
  Premium $0.10 per 1M credits are the recorded figures.
- **Others recorded:** Starkscan free 1M credits/month keyed (Developer
  pack $49 per 12 months, Growth $149/month); Aptos Labs anonymous 40k
  compute units per 300s per IP, keyed usage pricing with no rate
  recorded; TronGrid free key 3M Credits/day at 500/s, keyless 100
  Credits/s, paid custom only with no public price; TonCenter keyless
  1 RPS, free key 10 RPS, paid tiers priced in GRAM (Plus 2.5, Advanced
  25 — treat GRAM prices as **unverified** until read on the provider's
  page); SoChain keyless 2,500/day per IP, free key 75k/month, Hobby
  $35/month; BlockCypher read-only keyless, but its own pages conflict
  (1,000 vs 2,000/day free; $119 vs $150 paid) — rely on neither figure;
  mempool.space keyless with no published limit, Enterprise
  $1,499/$2,999/$5,999 recorded; Blockstream Esplora keyless, paid
  $40/month from a secondary source — **unverified**; The Graph free
  100k queries/month keyed (surveyed, not a shipped history route).

### 5.2 Prices

Shipped sources only; full terms and rate evidence are in
[PRICE-FEED.md](PRICE-FEED.md) and [DEFILLAMA.md](DEFILLAMA.md).

- **CoinGecko** is primary (row 8). The Demo-key rate conflict is
  resolved in favour of the provider page: 30 calls/min (checked
  2026-12-07), not the 100/min still written in a code comment and in
  PRICE-FEED. Paid Basic rate also conflicts between records (250/min vs
  300/min) — **unverified** until re-checked.
- **Fallbacks** (row 9) include the DefiLlama leg, which prices 14
  chains no other fallback covers. Older text calling Songbird and
  PulseChain "CoinGecko-only, no free fallback" is superseded.
- **GeckoTerminal** (keyless, wired 2026-12-15, throttled to 1 call per
  15s, at most 4 chains per run, 13 mapped chains, attribution required,
  "not for production" per CoinGecko's docs) and **Jupiter Price v3**
  (keyless, wired 2026-12-15, 1 call per 2s, Solana leg) postdate the
  FREE-INFRASTRUCTURE price table, which does not list them yet.
  `JUPITER_API_KEY` is a build-time icon-ingest key only, never a
  `VITE_` variable.
- **Streaming** (row 10) is shipped and default-on. Older spec text
  calling it "plan only" is stale.
- **Rejected on terms, not price:** CoinPaprika (free tier is
  personal-use only; showing prices to users needs Enterprise) and
  DexPaprika (terms forbid third-party display). CoinMarketCap's free
  Basic tier is personal-use only with no historical data; Hobbyist
  $29/month recorded — surveyed, not wired. CoinLore carries a terms
  caveat: commercial use may need written consent — check its terms
  before commercial use.

### 5.3 Swaps

- **LI.FI** quotes keyless (75 quote requests per 2 hours without a
  key). A free Partner Portal key raises the limit but has no wired
  config slot. Paid tiers: not recorded — check the provider.
- **Velora** quotes with no key on 8 EVM chains, same-chain only. SDK
  licence MIT. Fees sit inside the quoted output.
- **STON.fi** quotes with no key and no account, including without
  integrator addresses. There is no config slot for integrator fee
  addresses; adding one is code work. DEX pool fee default 0.3%
  recorded in the code header. Omniston SDK 0.8.13, MIT, verified
  2026-11-27.
- **Relay** is the gated route (row 12): secret key behind your proxy,
  or no Relay quotes. Recorded fee shape 0.00% bridge, 0.01–0.15%
  swaps, plus $0.02 flat, from Relay's docs dated 2026-11-26 —
  re-check before relying on it.
- **gas.zip** refuel quotes are public GETs, no key, no account.
- No provider fee or spread comparison across swap routes is recorded in
  this repository. Quotes are compared live in the wallet; do not claim
  a cheapest provider from this guide.

### 5.4 NFTs

NFT lookup is wired on 40 chains (39 checked live on 2026-12-15) and 55 are named unchecked (rows 14–17): 15 via
Ankr on the Base-history free key (fetched on open, 10-minute cache), 19
via keyless Blockscout instances, TON via keyless TonAPI, and Tezos,
Hedera, XRP, Aptos and NEAR via keyless indexers. Solana is unchecked
because its DAS route is key-gated off (row 16); Sui is deliberately
unwired because its GraphQL API cannot separate collectibles from coins
cleanly. Unchecked always means "not checked", never "none held".

A DAS or Ankr key in a static bundle is visible to anyone who loads the
page. Scope it narrowly, origin-restrict it, or proxy it (§3).

## 6. Hosting and running costs

The wallet itself needs no server, but running a public deployment
has cost lines this repository does not price. Every figure in this
section is **unverified — no price recorded**; take numbers from your own
providers' pages.

- **Static hosting.** The web wallet is static files and runs on any
  static host, including free tiers. Paid hosting buys bandwidth,
  domains, and support — none of it is required by Bawa. Host limits
  (bandwidth, build minutes, file counts) are the host's terms.
- **Custom domain.** Registrar and renewal fees are yours. No domain is
  required; the live site runs on its host's default address.
- **Backend or proxy.** Needed only for Relay quotes, Transak, signing
  backends for Buy pre-fill, or payment webhooks (rows 12, 13, 19). A
  small always-on server or serverless functions cover it; the cost is
  your host's pricing, plus keeping secret keys server-side.
- **Self-hosted node or indexer.** The ceiling option (row 23): servers,
  archive storage, bandwidth, and the engineering time to keep it
  running. Licence-free for Esplora and ElectrumX; Blockscout paid
  hosting or bundling needs a commercial licence (source-available since
  2026-04-22).
- **Android distribution.** Store accounts, signing, and review are
  outside this repository's records — **unverified, no figure recorded**.
  The integrated Android wallet's licence position is in §8.
- **Monitoring and uptime checks.** Optional, unpriced here. Free tiers
  exist on most monitors; nothing in Bawa requires one.
- **Chain costs are not service costs.** Gas and network fees are paid
  by the transacting user to the chain, at the chain's rate at the time.
  No gas API needs buying (row 18).

## 7. Configuration: what you can set, and what you cannot

The shipped build reads **23** `VITE_*` variables, all optional, all
defaulting to unset (see `apps/web/.env.example`; the README has no
configuration table). An empty value means unset, and the affected
feature says "not set up yet" instead of failing. Never commit a filled
`.env`, and never log or print a key value.

```bash
# Free history keys (§3). Without these, BSC and Base history stay
# "not set up yet" and those chains are not payable.
VITE_NODEREAL_API_KEY=
VITE_ANKR_API_KEY=

# Optional free price key (§5.2). Without it, prices run keyless.
VITE_COINGECKO_DEMO_KEY=

# Relay proxy for swap quotes (row 12). Empty means no Relay quotes.
VITE_RELAY_PROXY_URL=

# Buy-provider shells (§4). Keys have not been provided; leave empty
# until the owner configures a provider. MoonPay takes the publishable
# pk_ key only — the secret is never read.
VITE_RAMP_HOST_API_KEY=
VITE_MOONPAY_API_KEY=
VITE_ONRAMPER_API_KEY=
VITE_BANXA_PARTNER_REF=
VITE_MERCURYO_WIDGET_ID=
VITE_COINBASE_ONRAMP_APP_ID=

# Price streaming (row 10) and your own WebSocket endpoints.
VITE_PRICE_FEED_STREAM=
VITE_PRICE_FEED_PUBLIC_RPC=
VITE_SOLANA_RPC_WS_URL=
VITE_EVM_RPC_WS_URL=

# Gated shells / flags (see below). Leave unset unless ordered.
VITE_BAWA_D2_HISTORY=
VITE_ETHERSCAN_API_KEY=
VITE_SUI_GRAPHQL_ENDPOINT=
VITE_D2_HISTORY_PROXY=
VITE_BAWA_SOLANA_NFT=
VITE_HELIUS_API_KEY=
VITE_SOLANA_DAS_ENDPOINT=
VITE_BAWA_PRIVATE_KEY_IMPORT=
VITE_ENABLE_UNVERIFIED_PATHS=
```

Nine of the 23 names sit **only inside gated shells/flags** and are not
live shipped configuration, even though they are listed in
`apps/web/.env.example`: `VITE_BAWA_D2_HISTORY`, `VITE_ETHERSCAN_API_KEY`,
`VITE_SUI_GRAPHQL_ENDPOINT` (stale — Sui graduated through a separate
adapter) and `VITE_D2_HISTORY_PROXY` in the unimported D2 history module;
`VITE_BAWA_SOLANA_NFT`, `VITE_HELIUS_API_KEY` and
`VITE_SOLANA_DAS_ENDPOINT` in the flag-gated Solana NFT module;
`VITE_BAWA_PRIVATE_KEY_IMPORT` and `VITE_ENABLE_UNVERIFIED_PATHS` as
gated flags. Do not
present these as settings a builder can use today, and do not invent
slots that do not exist — there is no env var for STON.fi integrator
addresses, none for Transak, and none for the five blocked chains in
row 6. Each of those is code work behind an owner decision.

## 8. Licences that affect cost

- **Bawa:** root `LICENSE` is MIT and covers the integrated Android
  full wallet in `apps/android` (not a starter; no separate Android
  licence file). The one non-OSS runtime dependency is ML Kit barcode
  scanning (`com.google.mlkit:barcode-scanning`, ML Kit Terms of
  Service, proprietary on-device SDK) — see
  `apps/android/DEPENDENCY-LICENCES.md` (40 declared dependencies
  mapped; not a transitive-closure audit).
- **Engine:** Trust Wallet Core's repository licence is Apache-2.0; its
  npm metadata says MIT, and the repository licence governs. Web pins
  wallet-core 4.11.1 and Android uses AAR 4.8.4. `docs/CREDITS.md` does
  not mention wallet-core at all, although the README credits it as the
  engine — a missing licence notice that is still open.
- **Shipped SDKs and assets:** Velora SDK MIT; STON.fi Omniston SDK
  0.8.13 MIT (verified 2026-11-27); Trust Wallet Assets logos MIT at a
  pinned commit; ethereum-lists/chains MIT; ERC-7730 registry CC0-1.0.
- **Credits discipline:** [CREDITS.md](CREDITS.md) separates uses,
  learns-from, study-only and not-adopted. GPL and AGPL code is
  study-only and never bundled; a project with no licence file is not
  reused. Paid Android UI kits are buy-only; copyleft kits are
  study-only; no-licence resources are not reused.
- **Service terms that act like licences:** CoinGecko and GeckoTerminal
  attribution; Routescan free-plan backlink; CoinPaprika and DexPaprika
  rejected on display terms (§5.2); Reown's custom licence from SDK
  2.22.0 (row 20); Blockscout source-available terms for paid hosting
  or bundling (row 23).

## 9. When the free tier runs out

In order. Do not jump to paying.

1. **Read the error.** 429 is a rate limit — wait and retry (the wallet
   already retries 3 times). 401 or 403 is a key problem. 402 or 451 is
   a paywall or geo-block, not a limit.
2. **Check for a free key.** As shipped, only CoinGecko has a slot
   (`VITE_COINGECKO_DEMO_KEY`). TronGrid, TonCenter, SoChain and
   Routescan offer higher free limits, but using their keys needs code
   work — there is no env var to set.
3. **Check the second endpoint.** RPCs are tried in order (appendix).
   If the primary throttles, the backup may answer. If both fail, the
   chain's free tier is exhausted, not the wallet.
4. **Check the fallback source.** Prices fall back automatically across
   the sources in §5.2. History has no automatic fallback — one indexer
   per chain, and if it is down, history is down and says so.
5. **Only then, pay — for the exact chain.** Buy the paid tier of the
   provider that serves the chain you need, confirm the plan covers your
   chain id, and read the price on the provider's page that day. The
   Blockscout PRO and Base trap (§3) is the mistake this step prevents.
6. **Re-date the figure here.** If a provider's page disagrees with this
   guide, the page wins; correct this guide and its check date.

## Appendix: per-chain routes for the 33 payable chains

A chain is payable when a payment page can check a payment on it: 33
chains, being the 34 history-verified chains minus Arc (a testnet, never
payable). All 95 chains can receive; only these 33 can be checked. Free
RPC endpoints are listed in the order the wallet calls them, from
`registry/chains.json`. Prices for every chain follow §5.2. An explorer
shown as "—" means no explorer URL is recorded in the registry; the
wallet links to the history host instead.

### EVM chains (23)

| Chain | Free RPC (in order) | Free history and limit | Paid route when free stops | Explorer |
| --- | --- | --- | --- | --- |
| Ethereum (eth, 1) | `https://ethereum-rpc.publicnode.com`, `https://eth.drpc.org` | Routescan keyless, 2/s, 10k/day; Blockscout v2 fallback | Blockscout PRO key, or Routescan Standard $200/month recorded | `https://eth.blockscout.com` |
| BNB Smart Chain (bsc, 56) | `https://bsc-rpc.publicnode.com`, `https://bsc-dataseed.binance.org`, `https://bsc-dataseed1.defibit.io` | NodeReal MegaNode — **free key required**, 10M CU/month, 250 CU/call (§3) | NodeReal Growth $39/month recorded, or a paid Etherscan-family key | `https://bscscan.com` |
| Polygon (matic, 137) | `https://polygon-bor-rpc.publicnode.com`, `https://polygon.drpc.org` | `polygon.blockscout.com` keyless — borrowed time (§2) | Blockscout PRO key | `https://polygon.blockscout.com` |
| Arbitrum One (arb, 42161) | `https://arbitrum-rpc.publicnode.com`, `https://arb1.arbitrum.io/rpc` | `arbitrum.blockscout.com` keyless — borrowed time | Blockscout PRO key | `https://arbitrum.blockscout.com` |
| OP Mainnet (op, 10) | `https://optimism-rpc.publicnode.com`, `https://mainnet.optimism.io` | `explorer.optimism.io` keyless — borrowed time | Blockscout PRO key, or a paid Etherscan key | `https://explorer.optimism.io` |
| Base (base, 8453) | `https://base-rpc.publicnode.com`, `https://mainnet.base.org` | Ankr Advanced API — **free key required**, 200M credits/month (§3) | Ankr Premium recorded in §3, or a paid Etherscan key. Blockscout PRO does not cover Base | `https://base.blockscout.com` |
| Avalanche C-Chain (avax, 43114) | `https://avalanche-rpc.publicnode.com`, `https://api.avax.network/ext/bc/C/rpc` | Routescan keyless, 2/s, 10k/day | Routescan Standard $200/month recorded | — |
| Gnosis (gnosis, 100) | `https://gnosis-rpc.publicnode.com`, `https://rpc.gnosischain.com` | `gnosisscan.io` keyless (Etherscan-family API) | Paid Etherscan key (Lite $49/month recorded, §5.1) | `https://gnosisscan.io` |
| Celo (celo, 42220) | `https://celo-rpc.publicnode.com`, `https://forno.celo.org` | `celo.blockscout.com` keyless — borrowed time | Blockscout PRO key | `https://celo.blockscout.com` |
| Linea (linea, 59144) | `https://linea-rpc.publicnode.com`, `https://rpc.linea.build` | Etherscan V2 keyless, 1 request per 5 seconds | Paid Etherscan key (Lite $49/month recorded) | `https://lineascan.build` |
| Mantle (mantle, 5000) | `https://mantle-rpc.publicnode.com`, `https://rpc.mantle.xyz` | Routescan keyless, 2/s, 10k/day | Routescan Standard $200/month recorded | — |
| Scroll (scroll, 534352) | `https://scroll-rpc.publicnode.com`, `https://rpc.scroll.io` | `scrollscan.com` keyless (Etherscan family) | Paid Etherscan key (Lite $49/month recorded) | `https://scrollscan.com` |
| Aurora (aurora, 1313161554) | `https://mainnet.aurora.dev`, `https://aurora.drpc.org` | `explorer.aurora.dev` keyless — borrowed time | Blockscout PRO key | `https://explorer.aurora.dev` |
| Flare (flare, 14) | `https://flare-api.flare.network/ext/C/rpc`, `https://flare.rpc.thirdweb.com` | `flare-explorer.flare.network` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://flare-explorer.flare.network` |
| Fuse (fuse, 122) | `https://rpc.fuse.io`, `https://fuse.drpc.org` | `explorer.fuse.io` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://explorer.fuse.io` |
| Manta Pacific (manta, 169) | `https://pacific-rpc.manta.network/http`, `https://manta-pacific.drpc.org` | `pacific-explorer.manta.network` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://pacific-explorer.manta.network` |
| PulseChain (pulsechain, 369) | `https://rpc.pulsechain.com`, `https://pulsechain-rpc.publicnode.com` | `scan.pulsechain.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://scan.pulsechain.com` |
| Ronin (ronin, 2020) | `https://api.roninchain.com/rpc`, `https://ronin.drpc.org` | `explorer.roninchain.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://explorer.roninchain.com` |
| Songbird (songbird, 19) | `https://songbird-api.flare.network/ext/C/rpc`, `https://songbird-api.flare.network/ext/bc/C/rpc` | `songbird-explorer.flare.network` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://songbird-explorer.flare.network` |
| Syscoin (syscoin, 57) | `https://rpc.syscoin.org`, `https://57.rpc.thirdweb.com` | `explorer.syscoin.org` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://explorer.syscoin.org` |
| Ethereum Classic (etc, 61) | `https://etc.etcdesktop.com`, `https://geth-at.etc-network.info` | `etc.blockscout.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://etc.blockscout.com` |
| ZetaChain (zetachain, 7000) | `https://zetachain-evm.blockpi.network/v1/rpc/public`, `https://zetachain-mainnet.g.allthatnode.com/archive/evm` | `zetascan.com` Blockscout v2 keyless (probed 2026-12-01) | Blockscout PRO key | `https://zetascan.com` |
| Velas (velas, 106) | `https://evmexplorer.velas.com/rpc`, `https://106.rpc.thirdweb.com` (both failing live 2026-12-13 — balances read the explorer API; sends cannot prepare until an RPC answers) | `evmexplorer.velas.com/api` Etherscan-compatible keyless (back 2026-12-13) | None recorded. If the explorer API stops answering, Velas history needs a new indexer — an owner decision | `https://evmexplorer.velas.com` |

### Non-EVM chains (10)

| Chain | Free RPC (in order) | Free history and limit | Paid route when free stops | Explorer |
| --- | --- | --- | --- | --- |
| Bitcoin (btc) | `https://mempool.space/api`, `https://blockstream.info/api` | mempool.space and Blockstream Esplora keyless, no published limit | mempool.space Enterprise recorded in §5.1, or self-host mempool or Esplora | — (history host is the link) |
| Litecoin (ltc) | `https://litecoinspace.org/api` (BlockCypher fallback in the adapter) | Litecoinspace and BlockCypher keyless | BlockCypher paid — its figures conflict, check the page (§5.1) | — |
| Dogecoin (doge) | `https://sochain.com/api/v3`, `https://api.blockcypher.com/v1/doge/main` | SoChain keyless 2,500 lookups/day per IP; free key 75k/month | SoChain Hobby $35/month recorded, and up | — |
| Solana (sol) | `https://solana-rpc.publicnode.com`, `https://solana.publicnode.com` | Solana RPC `getSignaturesForAddress`, keyless | A paid Solana RPC plan — none is pinned in this repository, check the provider | — |
| TRON (trx) | `https://api.trongrid.io`, `https://tron-rpc.publicnode.com` | TronGrid keyless throttled; free key 3M Credits/day (§5.1) | TronGrid custom plans, no public price — a negotiation, not a checkout | — |
| TON (ton) | `https://toncenter.com/api/v2/jsonRPC` (TonAPI balance fallback) | TonCenter keyless 1 request/s; free key 10/s | TonCenter paid tiers in GRAM — **unverified** (§5.1) | — |
| Aptos (aptos) | `https://fullnode.mainnet.aptoslabs.com/v1/`, `https://api.mainnet.aptoslabs.com/v1/` | Aptos Labs indexer GraphQL, keyless anonymous, 40k compute units per 300s per IP (probed 2026-12-04) | A keyed Aptos plan — no tier recorded, check the Aptos developer docs | `https://explorer.aptoslabs.com` |
| Starknet (starknet) | `https://starknet-mainnet.drpc.org`, `https://starknet.drpc.org` | Starkscan keyless JSON-RPC `starknet_getEvents` (probed 2026-12-04) | None recorded. If the keyless endpoint stops, Starknet history needs a new indexer — an owner decision | `https://starkscan.co` |
| Sui (sui) | `https://graphql.mainnet.sui.io/graphql`, `https://fullnode.mainnet.sui.io:443` | Sui GraphQL keyless, signed SUI balance changes, native SUI only, 25-row cap; 429 is a retryable error, never empty history (probed 2026-12-13) | None recorded. If the keyless endpoint stops, Sui history needs a new indexer — an owner decision | `https://suiscan.xyz` |
| Provenance (provenance) | `https://rpc.provenance.io`, `https://provenance-rpc.kleomedes.network` | Polkachu public LCD keyless, native HASH MsgSend rows only; the chain's own LCD sends no CORS header (probed 2026-12-13) | None recorded. If the Polkachu LCD stops, Provenance history needs a CORS proxy or a new indexer — an owner decision | `https://explorer.provenance.io` |

## Restored facts (audit A112, 2026-12-26)

Four facts the 25-row restructure dropped, restored from the
pre-restructure guide and re-checked against current code:

- **NodeReal token category is `"20"`, not `"erc20"`.** BSC history
  posts to `https://bsc-mainnet.nodereal.io/v1/{key}`, one call per
  direction (incoming + outgoing); `params` is an array with one
  object, the category field is singular `category`, and the token
  category value is `"20"`. One page returns at most 10 rows
  regardless of `pageSize` (§3).
- **DeFiLlama Bridges** is a free, keyless source listing bridge
  routes with fee and time per route. No rate limit is recorded —
  check DeFiLlama's docs before relying on one. The wallet does not
  call it yet; it is the free source for comparing cross-chain
  routes on the Swap screen (follow-up), and there is nothing to buy.
- **Gas fee tiers already match the gas-fee-optimizer shape.** The
  Send screen has a Slow / Standard / Fast chooser
  (`apps/web/src/screens/send.tsx:702` `feeTierId`, chooser at
  `:3911`), the same percentile shape as the gas-fee-optimizer
  plugin (Slow 10th / Standard 50th / Fast 75th percentile) with the
  same EIP-1559 maths — Max Fee = Base Fee + Priority Fee — so the
  plugin validates the existing design; it does not fill a gap, and
  no gas API needs buying. The A2UI audit's one applicable follow-up
  for this guide is the fee compare-table plus historical-context
  shape on the Send fee step; the plugin itself (a Python CLI
  covering 5 chains) was not adopted.
- **Free gas-price evidence:** `eth_feeHistory` answers from any
  no-key public RPC. The five endpoints the plugin reads that way —
  `eth.llamarpc.com`, `polygon-rpc.com`, `arb1.arbitrum.io`,
  `mainnet.optimism.io`, `mainnet.base.org` — carry no SLA; the paid
  reliability tier is Alchemy / Infura / QuickNode.

## Sources

- Code: `apps/web/src/wallet/prices.ts`, `price-feed-types.ts`,
  `swap-quotes.ts`, `velora-quotes.ts`, `stonfi-quotes.ts`,
  `relay-quotes.ts`, `gaszip-refuel.ts`, `buy-providers.ts`, `onramp.ts`,
  `tokens.ts`, `adapters/nodereal.ts`, `adapters/ankr.ts`,
  `adapters/d2-history.ts`, `nfts/index.ts`, `nfts/solana-nfts.ts`,
  `apps/web/.env.example`.
- Registry: `registry/chains.json` (95 chains, 191 RPC endpoints),
  `registry/capabilities.json` (94 balance-verified, 34
  history-verified), generated 2026-12-24.
- Documents: [FREE-INFRASTRUCTURE.md](FREE-INFRASTRUCTURE.md) (tier
  detail, checked 2026-12-07), [PRICE-FEED.md](PRICE-FEED.md),
  [DEFILLAMA.md](DEFILLAMA.md), [CREATE-THIS-SPEC.md](CREATE-THIS-SPEC.md)
  (§12 Buy and swaps, §20 keys and proxy, §33.3 optional features),
  [CREDITS.md](CREDITS.md), [README](../README.md).
- Probe and check dates cited in the text: tier re-checks 2026-11-24;
  Relay fee shape 2026-11-26; STON.fi SDK licence 2026-11-27; Blockscout
  v2 keyless probes 2026-12-01; BSC, Base, Aptos and Starknet live probes
  2026-12-04; FREE-INFRASTRUCTURE check 2026-12-07; Sui, Velas and
  Provenance probes 2026-12-13; GeckoTerminal and Jupiter wiring
  2026-12-15; D2 and Solana DAS re-probes 2026-12-15; this edition
  checked 2026-12-25.
