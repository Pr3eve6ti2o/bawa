# Price feed: streaming leg, fallback and token icons

Status: **built, wired into the screens, CEX streaming default-on**
(fix-everything Batch 4 built the router/adapters/merge on
2026-12-11; Batch 5a wired them into the price state the same
day; owner decision 2026-12-12 turned the CEX leg default-on,
DECISIONS section 99). REST polling (CoinGecko primary, the
fallback chain in `price-fallbacks.ts`) remains the settled
truth and runs exactly as before. The streaming leg is additive:
with `VITE_PRICE_FEED_STREAM` unset or empty the mode is `cex`
and live Binance/Bybit/OKX ticks merge into the native price
rows on every screen that reads `usePrices` — dashboard, asset
list, asset detail, send, swap and the payment pages. Explicit
`off` (or any typo) connects nothing, never loads the router
chunk, and `usePrices` returns the REST state by reference.
`cex+pools` additionally allows DEX pool legs, which stay
unconfigured until a pool is approved. Each user's browser
connects directly to the venue and the row names the venue;
Bawa does not redistribute venue data.

Live evidence (the build VM, 2026-12-11, keyless): Binance
`wss://data-stream.binance.vision` miniTicker ~1/s/symbol, latency
p50 135 ms; Bybit tickers snapshot+delta, p50 125 ms; OKX tickers,
p50 182 ms; Solana `accountSubscribe` on a 752-byte Raydium AMM v4
pool; EVM `eth_subscribe` Swap logs (3 in 12 s on USDC/WETH) plus
a `slot0()` seed pricing ETH at about $1,445.37. Raw Binance
`bookTicker` measured ~867 msg/s for BTC alone and `@trade`
~566/s with a lagging event time — neither is ever subscribed.

## Hard rules

- **Read-only.** Feed code never imports wallet, signing or engine
  runtime code (enforced by an import-graph test), never touches
  private keys, seed phrases or trading keys, and uses public
  market-data endpoints only. No API key is needed for the public
  parts.
- **Identity is chain + contract/mint**, never the ticker. The
  symbol is a display hint. (The one exception is the curated
  exchange-feed spothq icon list, recorded as such in the index.)
- **Never a false $0.00.** A tick with a non-finite, zero or
  negative price is rejected at construction. The stream never
  touches settled state (`hasSettled`): connecting, stale or
  silent stream state cannot turn a loading row into a settled
  one, and honest loading (skeleton, Partial badge, "Loading…",
  "No price") is preserved exactly as the REST feed defines it.
- **Provider terms and rate limits are respected**: one multiplexed
  socket per venue, exponential backoff with jitter, connection
  attempts far under Binance's 300-per-5-minutes-per-IP cap, no
  proxy rotation, no scraping around limits.

## Architecture

```text
requests (chain + tokenId + symbol hint [+ cexSymbol] [+ pool])
        |
  price-feed.ts  router: watchdog, backoff, dedupe/out-of-order
        |        drop, coalesce <=4/s/token, deviation guard,
        |        sticky primary venue, latency p50/p95 / 30 s,
        |        hidden-tab pause, clean shutdown
        +-- price-feed-cex.ts    Binance miniTicker / Bybit
        |                        tickers (snapshot+delta merge) /
        |                        OKX tickers (+ ping keepalive)
        +-- price-feed-pools.ts  Raydium AMM v4 vault ratio /
        |                        Uniswap v3 slot0 + Swap logs
        +-- fallback             REST polling prices pushed
                                 through the same tick interface,
                                 tagged source "fallback"
        |
  price-feed-merge.ts  tick -> PriceQuote, only when newer than
                       the current quote and inside the deviation
                       guard vs the settled REST price
        |
  price-feed-wiring.ts usePrices seam: one shared refcounted
                       router, ticks batched into an overlay over
                       the REST entries; status/hasSettled pass
                       through untouched; streamed entries expire
                       back to REST (15 s CEX, 60 s pools) and
                       yield to any newer REST quote
```

Tick type (`price-feed-types.ts`): `{chain, tokenId, symbol,
priceUsd, quoteAsset, source, pool?, exchangeTsMs, receivedTsMs,
latencyMs}`. Sources: `binance`, `bybit`, `okx`, `raydium-v4`,
`uniswap-v3`, `fallback`. Streamed rows self-label in the UI
(`Binance`, `Bybit`, `OKX`, `Raydium`, `UniswapV3` price sources);
fallback ticks keep their real REST source label. CEX ticks are
priced in USDT, treated as USD, and the tick says so
(`quoteAsset: 'USDT'`) — the assumption is labelled, not hidden.

Wiring (Batch 5a): `usePrices` passes its REST state through
`useStreamedNativePrices` (`price-feed-wiring.ts`), so no screen
changed. The router is loaded by dynamic import only when the
flag is on, shared across hook instances, and closed when the
last screen unmounts; the router's hidden-tab pause applies.
Curated venue symbols cover the majors by provider id — every
ETH-settling chain streams ETHUSDT, both BNB chains BNBUSDT,
Rootstock BTCUSDT (one venue symbol fans out to every chain it
prices) — and chains without a curated pair keep REST pricing
only. No native-asset pool is configured, so `cex+pools`
currently streams the same CEX majors as `cex`; pool requests
join the wiring request list when a pool is approved. Streamed
rows name their venue in the existing price-source attribution,
and a carried-over 24 h change stays marked stale.

Merge and sanity rules:

- A tick replaces an entry only when valid, newer than the current
  quote, and within 20% of the last settled REST quote. A tick
  beyond that is held and counted, not rendered (thin-pool
  manipulation or a bad print); two consecutive agreeing ticks
  within 5% of each other release the hold, so a real crash is
  delayed by one tick, never suppressed.
- `change24hPct` carries over from the last REST quote marked
  stale; streamed ticks carry no 24 h movement.
- Watchdog: Binance/Bybit silence over 5 s reconnects; OKX gets a
  text `ping` at 25 s idle and reconnects at 35 s silence. Pool
  legs are event-driven — silence is normal, staleness is tick
  age, and the REST entry governs whenever the stream is stale.
- Dedupe: a tick whose exchange timestamp is not newer than the
  last accepted tick for that token+source is dropped. Emissions
  to the UI are coalesced to at most 4 per second per token,
  latest wins. Malformed frames are dropped, never thrown.
- Latency is `receivedTsMs - exchangeTsMs` per source, ring
  buffered, p50/p95 logged every 30 s when a logger is supplied.
  Caveat: this includes any local clock offset (measured up to
  ~137 ms on the build VM), so the p95-p50 spread is the meaningful
  jitter figure.

## Pool legs and unsupported pool types

- **Raydium AMM v4 only** (Solana): `accountSubscribe` base64 on
  the pool, fixed-offset 752-byte state decode (vaults, mints,
  decimals), then `accountSubscribe` jsonParsed on both vaults;
  price is the vault-balance ratio, decimal-adjusted, converted
  with the other side's USD price. The wallet's **$50,000
  liquidity floor is enforced**: a thinner pool is refused with
  status `thin-pool-refused`. The best Bonk Raydium v4 pool
  measured $18,867 on 2026-12-11, so the demo memecoin leg is off
  (see blocked inputs).
- **Uniswap v3** (EVM): `slot0()` `eth_call` seeds the price,
  `eth_subscribe` logs on the Swap topic carries each new
  `sqrtPriceX96`; price is `(sqrtPriceX96 / 2^96)^2`,
  decimal-adjusted, bigint throughout.
- **Unsupported, reported as such rather than guessed**: Pump.fun
  bonding curves, Raydium CLMM, Raydium CPMM, Orca Whirlpools,
  Orca classic, Meteora DLMM, Meteora Dynamic AMM, Uniswap v2.
  Each needs its own state decoder.

## Configuration

All optional; nothing needs a key for the public parts.

| Variable | Meaning |
| --- | --- |
| `VITE_PRICE_FEED_STREAM` | Unset/empty = `cex` (default-on), `off`, or `cex+pools`. Anything unrecognised means `off` — a deploy typo must never enable more than the approved default. |
| `VITE_PRICE_FEED_PUBLIC_RPC` | Owner permission switch: `1` allows the public PublicNode Solana/EVM WebSocket endpoints as pool-leg defaults. Default off. The Solana Foundation endpoint is never a shipped default (documented not for production use). |
| `VITE_SOLANA_RPC_WS_URL` | Owner's Solana RPC WebSocket URL (e.g. Helius). Unset: public endpoint only if the permission switch is on, else the Solana leg is off. |
| `VITE_EVM_RPC_WS_URL` | Owner's EVM RPC WebSocket URL. Same rule. |
| `JUPITER_API_KEY` | Build-time icon ingest only, optional, never a `VITE_` variable and never in the bundle. Keyless Jupiter allows 0.5 requests/second, enough for batch ingest. |

CSP: five pinned `wss` origins were added to `connect-src`
(301 -> 306 pinned origins): `wss://data-stream.binance.vision`,
`wss://stream.bybit.com`, `wss://ws.okx.com:8443`,
`wss://solana-rpc.publicnode.com`,
`wss://ethereum-rpc.publicnode.com`. CSP is static, so the origins
are pinned even while the stream flag is off; pinning is not
connecting. A custom RPC WebSocket origin must be pinned in
`apps/web/src/app/security-headers.ts` before use. Icon ingest is
build-time, so `img-src` gained no origin.

## Token icons (build-time ingest)

`tools/icon-service/icon-service.mjs` runs at build time only —
never in the browser, never generating icons, never hotlinking at
render. Resolver order: local cache, DexScreener
`info.imageUrl`, Jupiter v2 search `icon`, Trust Wallet assets
(checksummed EVM address), spothq (exchange-feed tokens only,
never DEX tokens), Metaplex metadata URI (Solana), then the
wallet's existing placeholder/link-mark fallback.

Untrusted URL rules: https only; per-source host allowlist
(Metaplex URIs are creator-controlled, any https host, recorded);
5 s timeout; ~512 KB cap enforced while streaming; image
content-type **and** matching magic bytes; at most 3 redirects
with each hop re-checked; dimensions at most 4096x4096; SVG
accepted only from the curated spothq/Trust Wallet repos and
rasterised on ingest, never stored raw. Conversion is ImageMagick
`convert` to a 128x128 PNG; with no converter available the icon
is a recorded miss, never a raw copy.

Storage: `apps/web/public/icons/<chain>/<address>.png` plus
`apps/web/public/icons/index.json` mapping `<chain>:<address>` to
`{source, fetched_at, source_url_host, sha256, path}`. Misses are
recorded with `source: "miss"` and `fetched_at`; a miss is due
for re-check after 7 days (`isMissDueForRecheck`), because Trust
Wallet/Jupiter listings can appear later. Runtime rendering stays
same-origin through the existing token-logo path; no new
`img-src` origin is needed.

## Demo

`node tools/price-feed-demo.mjs [seconds]` prints live BTC/USDT
and SOL/USDT tick counts and latency p50/p95 per venue, keyless.
The memecoin pool leg is deliberately not in the demo (below).

## Why native adapters, not CCXT Pro

The 2026-12-09 re-verification recommended CCXT Pro. For this
repo it no longer fits: a browser app on GitHub Pages with a
pinned-origin CSP. CCXT Pro would add a large dependency, open
venue endpoints chosen by the library (fighting the pinned-origin
discipline), and still need the same watchdog/dedupe/coalesce
layer. The live probes proved three native adapters are each
small against documented public streams, with zero new runtime
dependencies. Recorded in `docs/DECISIONS.md` §95. CCXT Pro
remains the right call only if a Node price service appears later.

## Decisions recorded 2026-12-12

1. **Memecoin leg: Option A, no leg.** Bonk's best Raydium v4
   pool ($18,867 on 2026-12-11) fails the wallet's own $50,000
   liquidity floor, and the floor stays enforced — no demo-only
   thin-pool labelling. Bonk's real top pools are Orca Whirlpool
   / Meteora DLMM, which need new decoders and their own batch
   if the owner ever orders one. Until then no memecoin pool is
   configured and `cex+pools` streams the same CEX majors as
   `cex`.
2. **Public endpoints: PublicNode only.** The Solana public
   default is `wss://solana-rpc.publicnode.com` (production use
   explicitly permitted, shared and rate-limited, no SLA),
   pinned in `connect-src`; the Solana Foundation endpoint is
   documented as not intended for production and is never a
   shipped default. The EVM public default stays
   `wss://ethereum-rpc.publicnode.com`. Both remain behind the
   `VITE_PRICE_FEED_PUBLIC_RPC=1` permission switch or
   owner-supplied RPC URLs, and pool legs remain opt-in.
3. **`JUPITER_API_KEY`** — optional; keyless 0.5 requests/second
   suffices for icon ingest. Blocks nothing.
4. **Stream default-on: done.** Unset/empty means `cex` in code
   (not a republish variable, so a forgetful republish cannot
   silently turn it off); explicit `off` disables it.

## Reference addendum check (2026-12-12)

The rest of this file is research notes, not a description of the
shipped feature. The IDs come from an external list supplied by the
project owner.

Checked ID by ID against the owner-supplied live-price / RPC /
icon reference (A1-A8, P1-P30, I1-I12, R1-R15, conflicts C1-C13).
Already covered above and left unchanged: A1-A5, A7, P1 (native
adapters, see "Why native adapters"), P10, P12-P13 in substance,
I1-I3, I8-I9, R15 in substance. Everything below was missing or
materially incomplete and is added here; nothing was deleted or
duplicated. Numbers are as collected 2026-12-12, mostly from
vendor-written sources: re-check the provider's own pricing/docs
page on the day of use, and keep every CONFLICT / UNVERIFIED note.
No source guarantees millisecond latency; measure received minus
exchange time instead of assuming it.

### Corrections and reconciliations

- **P8 cryptofeed is not archived.** The reference file says
  archived 2026-07-07; the GitHub API on 2026-12-12 reports
  `archived: false`, last push 2026-12-04, agreeing with the
  2026-12-09 re-verification that found it active. Treat it as a
  live design reference (feed handler + callback pattern,
  https://github.com/bmoscon/cryptofeed), not a dead dependency
  warning. Python, so not a browser dependency here either way.
- **P2 Binance hosts.** Binance documents
  `wss://stream.binance.com:9443` (raw `/ws/<stream>`, combined
  `/stream?streams=a/b/c`, lowercase symbols, 24 h connection
  life, ~300 new connections / 5 min / IP, server ping ~20 s,
  possible HTTP 451 by region) and a market-data-only host. This
  wallet pins and live-verified `wss://data-stream.binance.vision`
  (miniTicker ~1/s/symbol, p50 135 ms on 2026-12-11); the
  reference file names `wss://data-stream.binance.com`. These are
  the same market-data-only service family on different domains:
  keep the verified, CSP-pinned `.vision` host, and do not switch
  hosts without re-probing latency, region behaviour and CSP.
  Docs: https://github.com/binance/binance-spot-api-docs/blob/master/web-socket-streams.md
- **P1 CCXT proof.** CCXT 4.5.97 was installed and run on
  the build VM 2026-12-12: 105 exchanges listed, Binance constructor
  present, keyless public data. It remains the right call only if
  a Node price service appears (see above); the browser keeps
  native adapters. https://github.com/ccxt/ccxt/

### Architecture additions (A6, A8)

- A6 RPC pooling: run 3-4 free providers behind a proxy with
  caching; prefer WebSocket subscriptions for hot tokens only
  (streams consume quota, R1); batch calls; stay under documented
  per-provider caps; on HTTP 429 back off exponentially with
  jitter and honour Retry-After; on reconnect resubscribe and
  backfill over REST (no replay is documented on aggregated
  feeds); reset backoff only after a connection actually opens;
  Binance closes connections at 24 h, so reconnect
  make-before-break.
- A8 cost order (opinion, not a source): cheapest upgrade is a
  small RPC plan (Solana Tracker Developer EUR 35/mo, Helius
  Developer $49/mo) before a $250-400/mo data stream (Birdeye
  Premium Plus $250, Codex Growth $350, Solana Tracker Datastream
  EUR 397). Aggregated streams push on a multi-second cadence
  (CoinMarketCap ~5 s top-500, ~15 s others); millisecond-class
  latency needs exchange or on-chain streams.

### Free price feeds added (P3-P7, P9, P11, P14-P21)

| ID | Name / URL | Role, cost, limits, caveats |
| --- | --- | --- |
| P3 | binance-connector-typescript, https://github.com/binance/binance-connector-typescript | Official Binance TS client with WebSocket module. Free, public streams keyless. Only if Binance alone suffices; otherwise CCXT/native. |
| P4 | Coinbase `wss://advanced-trade-ws.coinbase.com`; Kraken `wss://ws.kraken.com/v2`; Bitstamp `wss://ws.bitstamp.net` | Free keyless single-venue streams. Coinbase disconnects if unsubscribed within 5 s, sequence numbers allow gap detection; Kraken sends a snapshot on subscribe (reconnect self-heals); Binance raw trades carry trade IDs, no snapshot. No commercial licence stated; multi-venue needs a normalisation layer. |
| P5 | ccxws, https://github.com/altangent/ccxws | JS realtime public exchange WebSockets, auto + silent reconnect. Free. Older project: check last commit before depending on it. |
| P6 | barter-data-rs (repository gone, HTTP 404 checked 2026-12-16; successor org repo https://github.com/barter-rs/barter-rs answers 200) | Rust normalised tick-by-tick public data (Binance, Bybit, Coinbase, Kraken, OKX). MIT, free. |
| P7 | XChange-stream, https://github.com/matejsp/xchange-stream | Java/RxJava streaming market data. UNVERIFIED: URL is a search listing; original may live under another owner. Verify before use. |
| P9 | Pool-streaming reference code: Raydium v4 gist https://gist.github.com/rubpy/6b474669a4ddb82277edaaf3f1748b59 ; pumpfun-rs https://github.com/nhuxhr/pumpfun-rs ; Chainstack pump-fun listener https://docs.chainstack.com/docs/solana-listening-to-pumpfun-migrations-to-raydium ; Helius WebSocket quickstart https://www.helius.dev/docs/rpc/websocket/quickstart | Memecoin pool decoding patterns (vault ratio, bonding-curve virtual reserves, migration watching). Free. pump-realtime-prices and pump-swap-rust-sdk are UNVERIFIED quality; the Chainstack repo is a trading bot — reuse listener/decoding only. Unsupported pool types here stay listed above, never guessed. |
| P10+ | DexScreener limits, https://docs.dexscreener.com/api/reference | REST only, no official WebSocket. ~300 req/min pair endpoints, ~60 req/min token-profile/boost. Discovery + icon, cached. |
| P11 | GeckoTerminal, https://api.geckoterminal.com/api/v2 | Free keyless on-chain DEX pools/tokens/trades/OHLCV with `image_url`; multi-token up to 30 addresses. CONFLICT: ~10 calls/min in current CoinGecko docs vs 30/min in older docs. Not for production; attribution required. WIRED 2026-12-15 (owner decision, terms accepted): last-resort native-price leg in `price-fallbacks.ts`, keyless `simple/networks/{network}/token_price/{contract}` for 13 mapped chains via wrapped contracts, throttled to one call per 15 s and at most 4 chains per run (keyless limit ~5 calls/min per IP, dynamic); quotes self-label GeckoTerminal in the Price sources provenance line. CORS `*` verified live 2026-12-15. No server key ships in the bundle. |
| P12+ | CoinGecko Demo, https://www.coingecko.com/en/api/pricing | Free Demo key 10,000 credits/mo, 100 calls/min, attribution, no WebSocket; ~60 s refresh, not a live feed. CONFLICT: keyless ~5 calls/min in one doc version, 10-30 in another. |
| P13+ | Jupiter Tokens API v2, https://developers.jup.ag/docs/api/token-api/token-information | Solana icon/name/decimals/price by mint, up to 100 mints/call. Keyless 0.5 req/s; free key ~1 req/s (verify). Look up by mint, never symbol. WIRED 2026-12-15 (owner decision, terms accepted): Jupiter Price API v3 `https://api.jup.ag/price/v3?ids={mint}` as the Solana native-price leg (wrapped-SOL mint), keyless, throttled to one call per 2 s; quotes self-label Jupiter in the Price sources provenance line ("Powered by Jupiter"). CORS verified live 2026-12-15. No server key ships in the bundle; a publishable key would give only keyless limits. |
| P14 | DefiLlama coins API, https://coins.llama.fi/prices/current/ plus https://api-docs.defillama.com/ | Free keyless DEX-derived prices, poll 30-60 s. ~300 req/min ceiling UNVERIFIED; fresh-memecoin coverage UNVERIFIED. |
| P15 | CoinMarketCap free, https://coinmarketcap.com/api/keyless/ | Keyless public API (35 REST endpoints) and Basic free plan 15,000 credits/mo, 50 req/min, no WebSocket. |
| P16 | CoinPaprika free | 20,000 calls/mo, subset of assets, personal/non-commercial only, slow refresh. Vendor-comparison source. |
| P17 | CoinLore | Keyless, no quota, ~15,000 coins. Commercial use may need written consent per one comparison: check terms before commercial use. |
| P18 | Birdeye free Standard, https://docs.birdeye.so/docs/pricing | 30,000 compute units, 1 req/s, key required, no WebSocket (P26). |
| P19 | Mobula free 10,000 credits/mo https://docs.mobula.io/pricing ; Codex free 10,000 req/mo at 5 req/s https://codex.io/pricing ; Solana Tracker Data API free https://docs.solanatracker.io/pricing | Small free REST tiers. CONFLICT: Solana Tracker free quota 2,500 vs 10,000 req/mo across doc versions. |
| P20 | Pyth, https://docs.pyth.network/documentation/pythnet-price-feeds/hermes | No longer keyless: since the 2026-08-26 Pyth Core upgrade Hermes needs an API key (free trial, then paid, P30). On-chain Pyth contract reads need no key. Oracle-listed assets only, not arbitrary memecoins. |
| P21 | Dead/retired: CoinCap v2 keyless (DNS gone), CoinDesk Data free tier (retired 2026-05-21), Nomics (defunct) | Do not build on these. |

### Paid price feeds added (P22-P30)

| ID | Name / URL | Role, cost, limits, caveats |
| --- | --- | --- |
| P22 | CoinGecko WebSocket, https://www.coingecko.com/en/api/pricing | From Basic $35/mo (~1M messages, 5 sockets); Analyst $129/mo (10 sockets). Coin + on-chain price/trade/OHLCV channels. Beta, outside SLA, no replay: backfill over REST. |
| P23 | CoinMarketCap WebSocket, https://pro.coinmarketcap.com/api/documentation/pro-api-websocket/overview | From Startup $79/mo, `wss://pro-stream.coinmarketcap.com/v1`, header key (browser cannot send it: relay server-side). 10 connections x 100 subscriptions, 0.025 credits/message, ~5 s / ~15 s cadence. Beta, outside SLA. |
| P24 | CoinAPI WebSocket | Trade data from $79/mo, quotes $249/mo, order book $599/mo, published 99.9% WebSocket SLA. |
| P25 | Solana Tracker Datastream, https://docs.solanatracker.io/pricing | Solana memecoin specialist, Premium EUR 397/mo+, unlimited messages, token/pool/aggregated rooms. Free-Pro are REST only. |
| P26 | Birdeye WebSocket, https://docs.birdeye.so/docs/pricing | CONFLICT: pricing docs say Premium Plus $250/mo, other pages Premium+ or Business+. Test with a real key before stating a tier. |
| P27 | Codex WebSocket, https://docs.codex.io/concepts/subscriptions | Growth $350/mo (1M req/mo, 300 req/s, 300 connections); each message counts as a request; ~100 tokens/connection planning figure. |
| P28 | Mobula WebSocket, https://docs.mobula.io/pricing | CONFLICT: third-party summary says Growth (~$400/mo), Mobula docs say Enterprise-only. ~50 ms latency claim UNVERIFIED. |
| P29 | Bitquery streaming, https://www.bitquery.io/pricing | No permanent free plan; 7-day trial with streaming; Pro ~$99/mo. CONFLICT: Personal price $29 vs $49 across pages. GraphQL subscriptions, 300+ DEX protocols. |
| P30 | Pyth paid | See P20: key required after free trial. |

### Token images added (I4-I7, I10-I12)

Resolver order above stands. Additions: I4 Helius DAS
`getAssetBatch` (https://docs.helius.dev/docs/api-reference/das/getassetbatch,
up to 1,000 assets/request, `content.links.image` and CDN
`cdn_uri`; free DAS 2 req/s, 10 credits/call). I5 Alchemy Solana
DAS v2 (image links; its `price_info` is cached up to 600 s and
top-10,000 only — icons, never live prices). I6 SmolDapp
tokenAssets (https://github.com/SmolDapp/tokenAssets, CDN
`assets.smold.app/api/token/[chainID]/[address]/[file]`, PNG
32/128 or SVG, EVM lowercase, Solana case-sensitive,
community-curated so memecoins may miss). I7 Sequence
token-directory (https://github.com/0xsequence/token-directory,
Uniswap-schema token lists with `logoURI`, MIT, bulk/offline
matching). I10 DefiLlama icon CDN (`icons.llamao.fi` /
`icons.llama.fi`): protocol/chain logos; UNVERIFIED for arbitrary
token logos by address. I11 wsrv.nl image proxy
(https://wsrv.nl, free open-source resize/cache proxy, no SLA,
self-hostable) for broken/huge/slow icons — ingest-time only
here, never a render-time hotlink. I12 paid icons: nothing is
worth buying just for icons; the free chain covers it. A5 rules
stand: never ticker-match DEX tokens, treat icon URLs as
untrusted, cache by chain/address with source and fetched_at.

### RPC and failover added (R1-R14)

- R1 why free tiers fail: per-second caps (Helius Free 10 req/s;
  Chainstack Developer 5 req/s on Solana mainnet — CONFLICT C7:
  plan-wide figure is 25), heavy methods blocked/throttled,
  WebSocket data metered (Helius 2 credits per 0.1 MB; Alchemy by
  bandwidth), quota behaviour differs (429 most, Helius 429 on
  credit exhaustion, Infura 402 until 00:00 UTC, Alchemy/Tatum
  403), frontend keys are shared by all visitors (R15).
- R2 Solana public RPC: per IP 100 req/10 s, 40/10 s per method,
  40 concurrent connections; not for production, limits may
  change without notice. Never a shipped default here.
- R3 free Solana providers (2026-11-30, vendor comparison —
  confirm on each pricing page): Helius Free 1M credits/mo,
  10 req/s, DAS 2 req/s; Alchemy Free 30M CU/mo, 300 CU/s
  (CONFLICT C6: ~15 req/s vs 25 in one table); Chainstack
  Developer 3M units/mo, 5 req/s Solana; GetBlock Free 50k CU/day;
  PublicNode keyless incl. WebSocket, no published quota or SLA
  (Yellowstone gRPC free token, limits UNVERIFIED); Solana
  Tracker RPC Free 500k credits, 5 RPS; Shyft Free 10 req/s, no
  WebSocket; Tatum Free 100k credits, 3 req/s; dRPC Free
  (CONFLICT C8: 50M vs 210M CU; keyless Solana refused the free
  plan 2026-11-30); Ankr Freemium ~400k Solana calls/mo, HTTPS
  only; Infura Core 3M credits/day, HTTPS only; QuickNode is a
  one-month trial, not a permanent free plan; Syndica Solana RPC
  retired 2026-02-17; Triton One has no free plan ($50 prepaid
  entry). Instanodes claims UNVERIFIED (vendor blog).
- R4 free EVM notes: keyless public endpoints are shrinking
  (LlamaRPC stopped, Ankr keyless now needs a key, Cloudflare
  gateway deprecated); PublicNode keyless incl. WebSocket,
  production allowed, no SLA; dRPC keyless batches limited to 3,
  `eth_getLogs` ~100 blocks; 1RPC public WebSocket handshake
  refused in testing; Alchemy Free `eth_getLogs` only 10
  blocks/query; Infura/Chainstack/Ankr limits as R3.
- R5 Grove (Pocket Network) public no-key endpoints, 60+ chains
  incl. Solana, throttled per IP, development-grade; WebSocket
  support UNVERIFIED. https://grove.city/pricing
- R6 directories: Chainlist https://chainlist.org ;
  chainlist-rpcs https://github.com/actuallymentor/chainlist-rpcs
  (daily list, no uptime guarantee; viem `fallback([...])`
  transport pattern); ethereum-lists/chains canonical metadata;
  Solana provider-choice guide https://solana.com/docs/rpc/providers
- R7 Solana proxy/failover (open source): solana-rpc-proxy
  https://github.com/NETCATSRL/solana-rpc-proxy (round-robin/
  weighted, rate limits, health checks, Prometheus, Apache-2.0);
  solproxy https://github.com/HowRareIs/solproxy ; smart-rpc
  https://github.com/tensor-foundation/smart-rpc (weights,
  throttling, failover, race connections).
- R8 EVM proxy/failover: eRPC https://github.com/erpc/erpc
  (reorg-aware caching, circuit breakers, hedged requests,
  Apache-2.0; CONFLICT C12: older README copies said
  testnet/fallback only, current README does not — check status
  before production); viem fallback transport (R6).
- R9 proxy design reference
  https://guidebee.github.io/docs/28-solana-rpc-proxy-design :
  least-connections + health awareness, adaptive 429 backoff
  (1 min rising to 30 min) with circuit breaker; lesson: 70+
  endpoints at 25 req/s each still rate-limited until load was
  spread by health.
- R10 Helius paid: Developer $49/mo (10M credits, 50 req/s,
  enhanced WebSocket); Business $499/mo (LaserStream gRPC starts
  here; CONFLICT C5: 100M vs 200M credits across Helius pages);
  Professional $999/mo. Streaming metered 2 credits/0.1 MB.
  https://www.helius.dev/pricing
- R11 Solana Tracker RPC paid: Developer EUR 35/mo (15M credits,
  60 RPS), Business EUR 399/mo (Yellowstone gRPC), Professional
  EUR 799/mo; annual billing -15%. https://docs.solanatracker.io/pricing
- R12 Alchemy paid: pay-as-you-go from $0.50/1M CU; Solana gRPC
  from $75/TB; WebSocket by bandwidth. https://www.alchemy.com/pricing
- R13 other paid RPCs: QuickNode from $49/mo (gRPC $499 add-on
  below Scale); Chainstack from $49/mo (Yellowstone add-on from
  Growth); Triton One $50 prepaid entry; RPC Fast gRPC from $299
  (vendor blog); Instanodes paid from $29/mo UNVERIFIED.
- R14 gRPC: no documented free mainnet Yellowstone except
  PublicNode (unpublished limits); paid entries Solana Tracker
  Business EUR 399, Helius Business $499, QuickNode $499 add-on,
  Alchemy $75/TB, Chainstack add-on, RPC Fast from $299.

### Conflicts kept (C1-C13) and gaps

C1 Birdeye WebSocket tier; C2 GeckoTerminal 10 vs 30/min; C3
CoinGecko keyless 5 vs 10-30/min; C4 Solana Tracker free quota;
C5 Helius Business credits; C6 Alchemy free rate; C7 Chainstack
Developer rate; C8 dRPC quota + keyless Solana refusal; C9
Mobula WebSocket tier; C10 Bitquery Personal price; C11 Pyth
keyless-to-keyed change; C12 eRPC maturity note; C13 Trust
Wallet acceptance rules (established project, 500+ holders —
re-check). UNVERIFIED: DefiLlama fresh-memecoin and icon-CDN
coverage, Grove WebSocket, Instanodes claims, vendor latency
claims, XChange-stream ownership, pump-realtime-prices /
pump-swap-rust-sdk quality, PublicNode gRPC limits. Not checked
(gaps, named not filled): memecoin feeds on BNB/Base/Tron/Sui/
TON, Moralis, DexTools, CryptoCompare, Chainlink/RedStone/
Switchboard oracles, QuickNode Streams / Helius / Alchemy
webhooks, Jupiter Price API beyond Tokens v2, The Graph,
bulk token-list logo sources beyond I6-I8, IPFS gateway
fallbacks. Before relying on any number: re-open the provider
pricing page that day, test free keys at sustained rate, measure
latency locally, monitor 429s and credit burn, confirm licence/
attribution (CoinGecko/GeckoTerminal attribution, CoinPaprika
personal use, CoinLore consent), test region availability.

### Reference re-check (2026-12-14)

The owner file was re-read ID by ID (A1-A8, P1-P30, I1-I12,
R1-R15, C1-C13, gaps, verification checklist) against this
document. Everything above already covers the substance; the
items below were the only missing URLs and details, added here
without deleting or duplicating anything. CONFLICT and
UNVERIFIED marks above stand unchanged.

- A3 measurement: one recorded comparison had a Binance BTC
  trade stream delivering 1,382 messages in a minute versus 136
  for a Coinbase ticker — the reason the display pipeline
  coalesces to a few UI updates per second per token.
- P4 source: the single-venue endpoint notes come from a
  CoinMarketCap comparison (vendor, verified Aug 2026):
  https://coinmarketcap.com/api/resources/crypto-websocket-apis-compared-latency-limits-and-reconnects
  Bitstamp's stream is `wss://ws.bitstamp.net` with
  `bts:subscribe` event names. Note the wallet's Bitstamp REST
  chart leg is retired: a live-origin probe on 2026-12-14 found
  its fetch failing from the wallet origin, and the stablecoin
  chart fallback now uses DefiLlama's coins chart
  (`coins.llama.fi/chart/coingecko:<id>?span=&period=`, keyless,
  CORS reflects the wallet origin, verified live 2026-12-14 at
  5m/1h/6h/1d periods; see `fetchDefiLlamaChartHistory` in
  `price-fallbacks.ts`). The Bitstamp origin was removed from
  CSP connect-src (251 pinned provider origins; GeckoTerminal and Jupiter added 2026-12-15).
- P9 remaining reference-code URLs: pump-fun-bot
  https://github.com/chainstacklabs/pump-fun-bot/ (trading bot —
  reuse listener/decoding only); pump-realtime-prices
  https://github.com/eduardo-yuschuk/pump-realtime-prices
  (UNVERIFIED quality); pump-swap-rust-sdk
  jongan69/pump-swap-rust-sdk (repository gone, HTTP 404 checked 2026-12-16; UNVERIFIED
  quality); solanatracker/examples
  https://github.com/solanatracker/examples (its price example
  uses the paid Datastream, P25). A third-party feed description
  says new pump.fun tokens (create_v2) are Token-2022 mints,
  which matters when decoding.
- I4 endpoint: `https://mainnet.helius-rpc.com/?api-key=<KEY>`.
  I5 docs: https://www.alchemy.com/docs/reference/alchemy-das-apis-for-solana-v2/solana-das-api-v2-endpoints/get-asset-v-2
  I8 pattern:
  `https://raw.githubusercontent.com/trustwallet/assets/master/blockchains/<chain>/assets/<address>/logo.png`
  (EVM addresses in checksum format; chains such as ethereum,
  smartchain, solana, tron). I9: https://github.com/spothq/cryptocurrency-icons
  (about 500 major coins, CC0, static set, last release 0.18.1;
  pattern `.../master/svg/color/<lowercase ticker>.svg`; majors
  only, never DEX tokens).
- R3 provider URLs: Helius https://www.helius.dev/pricing ;
  Alchemy https://www.alchemy.com/pricing ; Chainstack
  https://chainstack.com/pricing/ ; GetBlock
  https://getblock.io/pricing/ ; PublicNode
  https://solana.publicnode.com/ ; Solana Tracker RPC
  https://www.solanatracker.io/account/rpc ; Shyft
  https://shyft.to/solana-rpc-grpc-pricing ; Tatum
  https://docs.tatum.io/docs/plans-limits ; dRPC
  https://drpc.org/pricing ; Ankr
  https://www.ankr.com/docs/rpc-service/service-plans/ ; Infura
  https://docs.infura.io/get-started/pricing/ ; QuickNode
  https://www.quicknode.com/pricing ; Triton One
  https://triton.one/pricing ; Instanodes claims UNVERIFIED
  (vendor blog). Source note: the R3/R4 numbers come mainly
  from Chainstack's comparisons (Solana read 2026-11-30,
  Ethereum updated 2026-12-02); Chainstack discloses it is one
  of the providers listed — confirm on each pricing page.
- R10 extras: streaming data add-on bundles 5 TB $500, 10 TB
  $900, 25 TB $2,000, 50 TB $3,500, 100 TB $6,000
  (https://www.helius.dev/solana-rpcs); credits doc
  https://www.helius.dev/docs/billing/credits ; dedicated nodes
  listed from $2,900/mo (verify); enhanced WebSocket
  (transactionSubscribe, up to 100 subscriptions per connection)
  on Developer since 2026-04-07
  (https://www.helius.dev/blog/laserstream-websockets).
- R11 extras: 11 regions (New York, Los Angeles, Utah,
  St. Louis, Chicago, Frankfurt, Strasbourg, Amsterdam,
  Siauliai, Tokyo, Singapore); annual billing saves 15% on RPC
  plans.
- R13 extra: RPC Fast free tier 1.5M CU at 15 requests/second
  with 4 heavy methods blocked (vendor blog:
  https://rpcfast.com/blog/free-solana-rpc-endpoints).
- R14 comparison: https://chainstack.com/learn/compare/best-yellowstone-grpc-providers-solana-2026/
