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

Live evidence (hard-stone, 2026-12-11, keyless): Binance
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
  ~137 ms on hard-stone), so the p95-p50 spread is the meaningful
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
