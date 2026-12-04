# ADR-0007 — Live price feed provider (CoinGecko)

## Context

- The dashboard showed "Unavailable / No price feed" and the portfolio total was
  "Unavailable". That honesty was correct: no price feed existed.
- The adopt-libs programme added fiat display utilities in
  `apps/web/src/wallet/money.ts` (`formatFeePreview`, `fiatMinorUnits`,
  `formatFiatUSD`, `sumFiatUSD`) with no live call site. This lane wires a live
  feed into them; it does not re-implement fiat formatting.
- The other AI's guide named CoinPaprika and DexPaprika as price sources (with
  an opt-in `BAWA_PERSONAL_PRICE_BACKUP=1` flag for noncommercial dev testing
  only) and claimed "7/7 quotes" from a one-shot run on its machine. That claim
  was not taken as proof: the providers' terms and the live behaviour were
  verified first-hand on 2026-11-19/20 before any provider was chosen.
- Requirements: public USD quotes for the 4 native assets (BTC/ETH/TRX/TON)
  with exact source, asset identity and freshness; on-demand quotes, no polling
  loop; a subtotal includes only fresh-quoted balances and reads "Partial" when
  incomplete; a missing/stale/failed price is shown as unavailable/expired/an
  error, never as $0.00 and never as a fabricated price; no ticker-price
  substitution, no estimated stablecoin peg, no assumed wrapped-native
  equivalence (ETH USDC and Solana USDC are different asset IDs; WETH is not
  ETH, WTRX is not TRX).

## Decision

Use CoinGecko as the default price provider, with CoinLore, DexScreener, TonAPI and Coinbase as fallbacks (added 2026-11-23; see Provider terms):

- Endpoint (one batched call per manual refresh):
  `GET https://api.coingecko.com/api/v3/simple/price?ids=bitcoin,ethereum,tron,the-open-network&vs_currencies=usd&include_last_updated_at=true`
- Keyless by default (no account, no key). Optional free Demo key via
  `VITE_COINGECKO_DEMO_KEY`, sent as the `x-cg-demo-api-key` header; absent key
  means keyless. The key is never committed.
- CoinGecko ids: `bitcoin`, `ethereum`, `tron`, `the-open-network`. The live TON
  id is `the-open-network`: the stale id `toncoin` returns `{}` (verified live
  2026-11-19 19:15 UTC: BTC $62,683, ETH $1,774.93, TRX $0.310229, TON $1.028
  via `the-open-network`; `toncoin` alone returned `{}`).
- Freshness: a quote is fresh for at most 10 minutes from the provider's
  `last_updated_at` (`MAX_QUOTE_AGE_MS` in `apps/web/src/wallet/prices.ts`).
  A missing `last_updated_at` is "unavailable", never fresh.
- Attribution: "Powered by CoinGecko" is shown whenever a price is displayed
  (CoinGecko API Terms, section 3: prominent attribution, font size 10+).
- CSP: exactly one new pinned origin, `https://api.coingecko.com`, in
  `connect-src` (`apps/web/src/app/security-headers.ts`). No wildcard.
  (Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F12: the "exactly one" figure is the 2026-11-20 decision record — `connect-src` now pins **209** provider origins (208 https + the one wss STON.fi origin, per the `security-headers.ts` header comment), including the fallbacks added 2026-11-23: `api.coinlore.net`, `api.dexscreener.com`, `api.exchange.coinbase.com`, `tonapi.io`, plus the swap/refuel origins, plus six TEMPORARY devnet origins. `api.coingecko.com` remains the price-feed origin; the count grew, the no-wildcard rule stands.)

## Provider terms (read first-hand 2026-11-20)

### CoinGecko — CHOSEN

- API Terms of Service (`coingecko.com/en/api_terms`), Scope of Use clause 6:
  "You are entitled to charge for your services and products that incorporate
  or integrates our CoinGecko API." Only selling, renting, leasing,
  sub-licensing, re-distributing or syndicating access to the API itself is
  barred. Displaying prices inside a product is permitted.
- Clause 3: attribution "Powered by CoinGecko" must be displayed prominently
  in a legible font no smaller than font size 10.
- Clause 2: rate and monthly call limits per plan must not be exceeded or
  circumvented.
- Keyless public API (`docs.coingecko.com/docs/keyless-public-api`): no account
  or key; about 5 calls/min from a shared IP-based pool (dynamic, varies by
  server load); a 429 means back off exponentially; "not recommended for
  production environments due to shared IP rate limits". Our use is one batched
  call per manual refresh, far inside that budget.
- Demo plan (free key, no card): 10,000 credits/month, 100 calls/min.
  CoinGecko data refreshes about every 60 seconds; it is not tick data.
- Live-verified from gray-pinee 2026-11-19 19:15 UTC: keyless
  `/simple/price` returned HTTP 200 with BTC/ETH/TRX and `the-open-network`.
- Re-checked 2026-11-24 (Lane C, FIX-ALL): the pricing page
  (`coingecko.com/en/api/pricing`, crawled 2026-10-21) lists Demo at
  10,000 call credits/month and 100 calls/minute — the 100/minute figure
  above is current; the older 30/minute figure on stale crawls is out of
  date. Paid tiers on the same page: Basic $35/month (100,000 credits,
  300/minute), Analyst $129/month (500,000 credits, 500/minute), Lite
  $499/month (2,000,000 credits, 500/minute).

### Fallback providers (added 2026-11-23, Lane C finish-the-product)

CoinGecko stays the first source. `usePrices()` fetches its batched
`/simple/price` call first, and only the chains whose quote is NOT fresh
reach these fallbacks (`apps/web/src/wallet/price-fallbacks.ts`,
`applyPriceFallbacks`). A chain no source prices stays on its CoinGecko
entry — expired, error or unavailable — never a guessed price. The row
label shows the quote's real source. Coverage after fallbacks: 20 of 22
chains have at least one fallback; Gnosis and Mantle are CoinGecko-only
(no verified keyless source). Each entry follows the same shape as the
provider terms above: what it is and how the wallet uses it, in short,
then Free / Paid.

**Amendment 2026-11-24 (FIX-ALL Lane B):** coverage is now 22 of 22 —
CoinLore covers Gnosis (id 32417), Mantle (121595) and Fantom (148191),
so no chain is CoinGecko-only. CoinLore covers 19 chains; the three it
misses (TON, Polygon, Litecoin) are covered by TonAPI, DexScreener and
Coinbase respectively.

**Amendment 2026-11-24 (Lane 80-APP, expansion to 84 chains):** coverage
is now 77 of 84 — CoinLore covers 53 of the 62 new chains (72 of 84
total) and Coinbase covers 44 of the 62 new chains (45 of 84 total
including Litecoin). Seven chains remain CoinGecko-only: fraxtal,
velas, telos, songbird, rootstock, pulsechain, xdc. (Telos and
PulseChain have DexScreener chain slugs for token lookups, but no
verified wrapped-native contract, so no native-price leg.) The live
price probe the same day priced all 62 new CoinGecko ids (62/62) and
all 53 CoinLore ids (53/53, single-ticker endpoint
`/api/ticker/?id=`).

**CoinLore — FIRST fallback.** A free public crypto price API
(`https://api.coinlore.net`). The wallet makes one batched
`/api/ticker/?id=...` call for every mapped chain. It goes first because
it is one call for many chains and its verified quotes track CoinGecko
tightest (within 0.7% live on BTC, ETH, BNB, SOL, TRX, DOGE, AVAX, CELO,
METIS, 2026-11-23). Covers BTC (id 90), ETH and the ETH-native chains
(80), BNB/opBNB (2710), SOL (48543), TRX (2713), DOGE (2), AVAX (44883),
CELO (44425), METIS (49563). It does NOT cover TON (stale $1.78 quote
excluded), MATIC (stale legacy quote excluded), LTC, FTM, XDAI or MNT.

- Free: no key, no registration; no strict rate limit, about 1 request
  per second recommended for fair use. No paid tier exists.
- Paid: none. Source: `coinlore.com/cryptocurrency-data-api`.

**DexScreener — SECOND fallback.** DEX pair data (`https://api.dexscreener.com`).
The wallet prices the wrapped native on-chain (`tokens/v1/<chain>/<wrapped>`)
and takes the implied price (`priceUsd / priceNative`) — NOT `priceUsd`
itself, which is the base token's price. It also prices unlisted tokens
the same way (`apps/web/src/wallet/dex-prices.ts`, `token-prices.ts`),
one batched call per chain, at most 30 addresses per call. Gnosis and
Aurora are NOT covered: `dexscreener.com/gnosis` and `/aurora` are 404
and `tokens/v1` returns `[]` for known tokens there.

- Free: no key; 300 requests/minute on pair, token and search endpoints,
  60/minute on profile, boost, order and meta endpoints. No paid tier is
  documented for the API.
- Paid: none documented. Source: `docs.dexscreener.com/api/reference`.

**TonAPI rates — TON fallback.** TonAPI's rates endpoint
(`https://tonapi.io/v2/rates?tokens={masters}&currencies=usd`) prices
TON and TON Jettons, which DexScreener does not cover. It is the TON
balance fallback too (see docs/13).

- Free: keyless default 1 request/second (the docs disagree — 1 request
  per 4 seconds in one place, 1 per second in another — unresolved); a
  free key (Start plan) gives 1 request/second.
- Paid: Lite $9.90/month, 10 requests/second; Standard $95/month, 100;
  Plus $290/month, 300; Heavy $890/month, 1,000. Source:
  `console.tonapi.io` pricing.

**Coinbase Exchange — LTC fallback.** The public ticker
(`https://api.exchange.coinbase.com/products/LTC-USD/ticker`) prices
Litecoin, the one chain CoinLore cannot cover that has no DexScreener
pair. No key, no account; the wallet calls the public market-data
endpoint only.

- Free: public endpoints 10 requests/second per IP, bursts up to 15;
  market data is free.
- Paid: none for public market data. Source:
  `docs.cdp.coinbase.com/exchange/rest-api/rate-limits`.

**Rejected live (do not re-add without fresh evidence):** Binance
(`api.binance.com` returns HTTP 451, geo-blocked; `api.binance.us`
quotes a frozen pre-delisting FTM at $0.4806 against a live ~$0.03);
CoinPaprika (same frozen FTM $0.4803, and its free tier is personal-use
only — see above); CoinCodex (its Fantom endpoint returns a
"not_trading_anymore" record, not a price); Kraken (no
`Access-Control-Allow-Origin` header, so a browser fetch is CORS-blocked,
and it has no FTM pair at all).

### CoinPaprika — REJECTED as default

- Pricing page (`coinpaprika.com/api/pricing`, read first-hand): Free is
  "Personal use only" — 20,000 calls/month per IP, 2,000 assets, 10
  requests/second per IP, attribution "Powered by CoinPaprika" required on
  every plan. Paid self-serve plans (Starter $99/mo and up) are "Internal
  commercial" only; "Showing the data to your customers or redistributing it
  needs Enterprise" (custom contract). No self-serve plan permits displaying
  prices in this wallet. Live endpoint works (BTC ticker returned $62,682.23
  at 2026-11-19 19:15 UTC) but the licence forbids the use.

### DexPaprika — REJECTED as default

- Terms of Use (`dexpaprika.com/terms`, section 4, read first-hand): the user
  must not "copy, manipulate or aggregate any Content (including data) for the
  purpose of making it available to any third party" nor "trade, sell, rent,
  loan, lease or license any Content ... whether commercially or free of
  charge". Displaying DexPaprika prices in a wallet UI is making content
  available to a third party. Section 6: the API is beta, no warranty, "should
  not be used for any critical applications".
- Pricing (`dexpaprika.com/api/pricing`): Free key 100K credits/month at
  30 req/min; keyless 15 req/min and 10K credits per IP over a rolling 30 days;
  free-tier data delayed up to 60 seconds, best effort, no SLA.
- Coverage gap (verified live from the `/networks` endpoint): 32 networks,
  no Bitcoin — BTC native cannot be priced. ETH and TRX exist only as wrapped
  WETH (`0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2`) and WTRX
  (`TNUC9Qb1rRpS5CbWLmNMxXBjyFoydXjWFR`), which would violate the
  no-wrapped-native-equivalence rule. TON native is indexed
  (`EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c`).

## Alternatives Considered

- CoinPaprika free tier — rejected: personal-use only; customer display needs
  an Enterprise contract (see above).
- DexPaprika free tier — rejected: terms forbid third-party display; no
  Bitcoin network; wrapped-only ETH/TRX (see above).
- CoinPaprika/DexPaprika as an opt-in personal-dev backup behind
  `BAWA_PERSONAL_PRICE_BACKUP=1` (the other AI's flag) — not implemented in
  this lane. The flag's own guide limits it to noncommercial dev testing; the
  shipped default must use a permitted plan, and adding a second provider,
  CSP origin and code path for a backup the product cannot use was out of
  scope. If a backup is ever wanted, it needs its own terms check first.
- CoinGecko Demo key as the default — not used: a Demo key is per-user
  provisioning, and embedding one in the shipped client would expose it. The
  key stays an optional per-deployment upgrade; keyless is the default.

## Status

accepted

Amendment (2026-11-20): the live price feed now covers all 13 chains in the chain registry (apps/web/src/wallet/prices.ts), using 12 unique CoinGecko ids — Base shares Ethereum's id (ethereum). The 4-native-asset scope stated above is the scope at the time this ADR was written, not the current coverage. No other part of this record changes.

Amendment (2026-11-23): the live price feed now covers all 22 chains in the chain registry (apps/web/src/wallet/prices.ts), using 15 unique CoinGecko ids — Base, Arbitrum One, OP Mainnet, Linea, Scroll and Aurora share Ethereum's id (ethereum), and opBNB shares BNB Smart Chain's id (binancecoin). No other part of this record changes.

Amendment (2026-11-24): the live price feed now covers all 84 chains in the chain registry (apps/web/src/wallet/prices.ts), using 61 unique CoinGecko ids — most ETH-native chains share Ethereum's id (ethereum); opBNB shares BNB Smart Chain's id (binancecoin); Rootstock shares Bitcoin's id (bitcoin); Noble shares USD Coin's id (usd-coin); Sei EVM and Sei Cosmos share Sei's id (sei-network). No other part of this record changes.

Amendment (2026-11-26, guide-update pass): the live price feed now covers all 87 chains in the chain registry (apps/web/src/wallet/prices.ts), using 64 unique CoinGecko ids — counted first-hand from `PRICE_IDS` (`prices.ts:80`, 87 entries; duplicates: ethereum ×21, bitcoin ×2, binancecoin ×2, sei-network ×2). (Line corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F13; was `:70`.) The 2026-11-24 amendment's "61 unique ids" was a miscount, corrected here. No other part of this record changes.

Amendment (2026-11-28, Lane A docs audit): the seven CoinGecko-only chains from the 2026-11-24 amendment are unchanged at 87 chains — `registry/chains.json` coverage at token-gaps `ceade79` records `chainsWithSecondPriceSource: 80` with `coingeckoAloneChains: [fraxtal, velas, telos, songbird, rootstock, pulsechain, xdc]`. No other part of this record changes.

## Consequences

- `apps/web/src/wallet/prices.ts` is the feed: one batched CoinGecko call per
  manual refresh, strict boundary validation of the provider payload, per-chain
  fresh/expired/unavailable/error states, exact Decimal fiat math through
  `money.ts`, portfolio totals that include only fresh-quoted balances and
  read "Partial" when incomplete. The `money.ts` fiat utilities now have their
  live call site (closing ADR-0005's open consequence).
- The dashboard hero and asset rows show real prices with source
  ("CoinGecko") and freshness ("Updated just now / N min ago / HH:MM"). No
  polling loop exists anywhere in the feed.
- The asset-list screen shares `AssetRows` and now passes prices (`apps/web/src/screens/asset-list.tsx:284` — `prices={pricesState.entries}`, `pricesLoading`, `tokenPrices={tokenPricesState.entries}` with freshness and refresh; the screen uses `useLivePrices` and `AssetRows` renders price cells), so its rows show fiat alongside native balances. (The open follow-up above is done — corrected 2026-12-02, fix-audit-3 Lane D.)
- Known limitation: fiat display rounds to whole cents (the `money.ts`
  semantics). A sub-cent dust balance can round to $0.00; that is exact
  rounding of a true sub-cent value, not a missing price shown as zero — the
  four in-scope assets all price above $0.30, so a whole-unit price never
  rounds to zero.
- Known limitation: keyless CoinGecko shares an IP pool at about 5 calls/min
  and is not recommended for production. If the wallet ships to production
  traffic, the deployment must provision a Demo or paid CoinGecko key (or a
  different permitted provider) — the code already accepts
  `VITE_COINGECKO_DEMO_KEY`.
- Live checks: `scripts/check-live-prices.mjs` queries the real provider
  (4/4 fresh quotes + a forced-failure check that shows no price). The vitest
  suite uses recorded fixtures only and never touches the network.
