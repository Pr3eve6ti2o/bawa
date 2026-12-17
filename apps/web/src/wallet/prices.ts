/**
 * CoinGecko public API: https://api.coingecko.com/api/v3 (terms 2026-11-20).
 * GET /simple/price?ids=bitcoin,ethereum,tron,the-open-network&vs_currencies=usd&include_last_updated_at=true&include_24hr_change=true
 * IDs: btc=bitcoin; eth=ethereum; trx=tron; ton=the-open-network;
 * sol=solana; bsc=binancecoin; matic=polygon-ecosystem-token;
 * arb=ethereum (Arbitrum native asset is ETH — NOT 'arbitrum', the ARB
 * governance token); op=ethereum (OP native asset is ETH — NOT
 * 'optimism', the OP governance token); base=ethereum (Base native
 * asset is ETH); avax=avalanche-2; ltc=litecoin; doge=dogecoin.
 * gnosis=xdai; celo=celo; linea=ethereum (Linea native asset is ETH);
 * mantle=mantle; scroll=ethereum (Scroll native asset is ETH);
 * opbnb=binancecoin (opBNB native asset is BNB); metis=metis-token;
 * aurora=ethereum (Aurora native asset is ETH); fantom=fantom.
 * matic-network is the STALE MATIC listing (last updated 2026-02-03,
 * verified live 2026-11-22): its quote would parse as expired forever.
 * polygon-ecosystem-token is the live POL listing.
 * Keyless: ~5 calls/min/shared IP; back off on 429; not recommended for production.
 * Optional import.meta.env.VITE_COINGECKO_DEMO_KEY -> x-cg-demo-api-key.
 * Demo tier: 10,000 credits/month; 100 calls/min.
 * Paid integration allowed; prominent "Powered by CoinGecko" (font 10+) required.
 * CoinPaprika rejected: Free personal-use only; customer display needs Enterprise.
 * DexPaprika rejected: forbids third-party display; no BTC; ETH/TRX only WETH/WTRX.
 * Live 2026-11-19: 'toncoin' returns {}; correct TON id is 'the-open-network'.
 * Refresh ~60s; MAX_QUOTE_AGE_MS permits at most 10 minutes of quote age.
 * Fallbacks (Lane C, 2026-11-23; see wallet/price-fallbacks.ts for
 * the live evidence): when a chain's CoinGecko quote is not fresh —
 * rate-limited, error, or expired, as Fantom's `fantom` id is
 * (~8h stale live, so it read "Price expired" forever) — usePrices
 * fills the gap from CoinLore (batched, first), DexScreener wrapped
 * natives (base-side, or the exact priceUsd/priceNative implied
 * price for quote-side pairs), TonAPI for TON, Coinbase for LTC.
 * 95 of 95 chains have a fallback (Lane B, 2026-11-25: Cardano,
 * Kaspa and Starknet add CoinLore for all three and Coinbase for
 * Cardano and Starknet. Lane 80-APP, 2026-11-24: the
 * 62 expanded chains add CoinLore for 53 and Coinbase for 44.
 * Price-fix, 2026-12-08: the seven chains no other fallback covers
 * — Fraxtal, Velas, Telos, Songbird, Rootstock, PulseChain and XDC —
 * are priced by DefiLlama; token-feed follow-up, 2026-12-08: Monad
 * and ZetaChain join them (their only other leg was a Coinbase
 * ticker that lagged ~10% on ZETA live, while DefiLlama tracked
 * CoinGecko within 0.25% — the merge prefers DefiLlama over
 * Coinbase where both cover a chain); fix-feeds, 2026-12-08:
 * Polygon joins them too (its only other leg was the DexScreener
 * WPOL leg, which produced zero responses in 4/15 live loads —
 * DefiLlama POL $0.060105489, confidence 0.999, vs CoinGecko
 * $0.060073, +0.05% the same minute; the WPOL quote still wins
 * when it answers); Lane E, 2026-12-09: Plasma, Stable,
 * Provenance and Pharos join them too — fourteen chains in total
 * are now priced by DefiLlama; see
 * wallet/price-fallbacks.ts. Lane B,
 * 2026-11-24: Gnosis xDAI via
 * CoinLore DAI, Mantle MNT via CoinLore + DexScreener WMNT, Fantom
 * FTM via CoinLore Sonic (S) + DexScreener implied — see
 * wallet/price-fallbacks.ts for the live evidence). The 62 expanded
 * chains' CoinGecko ids are in PRICE_IDS below (same native-asset
 * rule — an EVM chain whose native asset is ETH/BNB/etc. maps to
 * that asset's id, never a governance token). Rejected
 * live: Binance (451 geo-block; binance.us FTM $0.4806 is a frozen
 * quote, ~16x the live ~$0.03), CoinPaprika (same frozen FTM
 * $0.4803), CoinCodex (fantom "not_trading_anymore"), Kraken (no
 * CORS header, no FTM pair). The row label shows the quote's real
 * source.
 */

import { useCallback, useEffect, useRef, useState } from 'react';
import { isPlainObject, ownValue } from './guards';
import {
  applyPriceFallbacks,
  fetchDefiLlamaChartHistory,
  fetchCoinbaseChartHistory,
} from './price-fallbacks';
import {
  multiplyByPowerOfTen,
  parseDecimalString,
  toFixedHalfUp,
  type DecimalParts,
} from './decimal';
import type { ChainId } from '../engine/boundary';
import { CHAIN_DECIMALS } from './chain-amount-format';
import { SUPPORTED_CHAINS } from './chains';
import { fiatMinorUnitsForUsdPrice, formatFiatUSD, sumFiatUSD } from './money';
import type { BalanceState } from './balance-state';

import { PRICE_ASSET_IDS, fetchJsonWithTimeout } from './price-helpers';
import { useStreamedNativePrices } from './price-feed-wiring';
// Re-exported for existing importers (chains-expanded-wiring.test.ts
// reads PRICE_ASSET_IDS from here). The definitions live in
// price-helpers.ts so the prices <-> price-fallbacks <-> dex-prices
// import cycle stays broken (Fix Lane C, L-3).
export { PRICE_ASSET_IDS, fetchJsonWithTimeout };

export const PRICE_PROVIDER_BASE_URL = 'https://api.coingecko.com/api/v3';

export const PRICE_IDS: Record<ChainId, string> = {
  btc: 'bitcoin',
  eth: 'ethereum',
  trx: 'tron',
  ton: 'the-open-network',
  sol: 'solana',
  bsc: 'binancecoin',
  matic: 'polygon-ecosystem-token',
  arb: 'ethereum',
  op: 'ethereum',
  base: 'ethereum',
  avax: 'avalanche-2',
  ltc: 'litecoin',
  doge: 'dogecoin',
  gnosis: 'xdai',
  celo: 'celo',
  linea: 'ethereum',
  mantle: 'mantle',
  scroll: 'ethereum',
  opbnb: 'binancecoin',
  metis: 'metis-token',
  aurora: 'ethereum',
  fantom: 'fantom',
  zksync: 'ethereum',
  cronos: 'crypto-com-chain',
  kava: 'kava',
  filecoin: 'filecoin',
  zora: 'ethereum',
  mode: 'ethereum',
  fraxtal: 'frax-ether',
  berachain: 'berachain-bera',
  sei: 'sei-network',
  arbnova: 'ethereum',
  worldchain: 'ethereum',
  manta: 'ethereum',
  unichain: 'ethereum',
  ink: 'ethereum',
  abstract: 'ethereum',
  soneium: 'ethereum',
  apechain: 'apecoin',
  sonic: 'sonic-3',
  hyperevm: 'hyperliquid',
  monad: 'monad',
  ronin: 'ronin',
  immutable: 'immutable-x',
  fuse: 'fuse-network-token',
  velas: 'velas',
  syscoin: 'syscoin',
  theta: 'theta-fuel',
  iotex: 'iotex',
  xlayer: 'okb',
  boba: 'ethereum',
  taiko: 'ethereum',
  astar: 'astar',
  telos: 'telos',
  conflux: 'conflux-token',
  core: 'coredaoorg',
  songbird: 'songbird',
  rootstock: 'bitcoin',
  pulsechain: 'pulsechain',
  xdc: 'xdce-crowd-sale',
  chiliz: 'chiliz',
  etc: 'ethereum-classic',
  flare: 'flare-networks',
  zetachain: 'zetachain',
  hemi: 'ethereum',
  bob: 'ethereum',
  flowevm: 'flow',
  cosmos: 'cosmos',
  osmosis: 'osmosis',
  xrp: 'ripple',
  stellar: 'stellar',
  polkadot: 'polkadot',
  near: 'near',
  aptos: 'aptos',
  tezos: 'tezos',
  algorand: 'algorand',
  hedera: 'hedera-hashgraph',
  injective: 'injective-protocol',
  celestia: 'celestia',
  dydx: 'dydx-chain',
  seicosmos: 'sei-network',
  axelar: 'axelar',
  noble: 'usd-coin',
  juno: 'juno-network',
  cardano: 'cardano',
  kaspa: 'kaspa',
  starknet: 'starknet',
  robinhood: 'ethereum',
  arc: 'usd-coin',
  plasma: 'plasma',
  stable: 'usdt0',
  pharos: 'pharos-network',
  sui: 'sui',
  provenance: 'hash-2',
  hyperliquid: 'hyperliquid',
};


export const MAX_QUOTE_AGE_MS = 10 * 60 * 1000;
export const PRICE_ATTRIBUTION_TEXT = 'Powered by CoinGecko';

export type PriceSource =
  | 'CoinGecko'
  | 'DexScreener'
  | 'TonAPI'
  | 'CoinLore'
  | 'Coinbase'
  | 'DefiLlama'
  // Price-feed streaming legs (Batch 4, 2026-12-11): streamed rows
  // self-label by venue; fallback ticks keep their real REST label.
  | 'Binance'
  | 'Bybit'
  | 'OKX'
  | 'Raydium'
  | 'UniswapV3'
  // Owner decision 2026-12-15: GeckoTerminal + Jupiter legs wired
  // keyless within their terms (attribution via the provenance line).
  | 'GeckoTerminal'
  | 'Jupiter';

export type PriceQuote = {
  chain: ChainId;
  assetId: string;
  providerAssetId: string;
  usdPrice: string;
  providerUpdatedAtMs: number;
  fetchedAtMs: number;
  source: PriceSource;
  /**
   * Lane 4 (UX-major, data): the 24 h price movement in percent, from
   * CoinGecko's `usd_24h_change` on /simple/price. Present only when
   * the provider returned a finite number — a fallback quote
   * (CoinLore / DexScreener / TonAPI / Coinbase) or a CoinGecko
   * response without the field carries no change, and the UI omits
   * the movement instead of showing a fabricated 0.00%.
   */
  change24hPct?: number;
  /**
   * F5 (polish, L4): true when change24hPct above was carried over
   * from an earlier CoinGecko fetch because the current quote came
   * from a fallback feed that carries no 24 h movement. Set only
   * when true — like change24hPct itself, an absent field means "no
   * movement", never "stale". The UI marks the figure "· stale"
   * instead of dropping it.
   */
  change24hStale?: boolean;
};

export type PriceEntry =
  | { status: 'fresh'; quote: PriceQuote }
  | { status: 'expired'; quote: PriceQuote }
  | {
      status: 'unavailable';
      reason: 'missing' | 'missing-timestamp' | 'invalid-price' | 'thin-liquidity';
    }
  | {
      status: 'error';
      reason: 'rate-limited' | 'network' | 'provider' | 'timeout';
      retryAfterMs?: number;
    };

export type PriceMap = Record<ChainId, PriceEntry>;

export type PricesState = {
  status: 'idle' | 'loading' | 'ready';
  entries: PriceMap;
  lastFetchedAtMs: number | null;
  /**
   * G10: true once a fetch for this feed has settled in this session
   * (or a mount starts settled inside the mount-fetch freshness
   * window). Until then the entries are the persisted cache, and an
   * expired cached quote must read as loading on the rows, never as
   * a settled "Price expired". Distinct from lastFetchedAtMs, which
   * only advances when a fetch delivers a fresh quote — a settle
   * with zero fresh quotes still settles the feed.
   */
  hasSettled: boolean;
};

export function isFreshQuote(quote: PriceQuote, nowMs: number): boolean {
  const providerAgeMs = nowMs - quote.providerUpdatedAtMs;
  const fetchAgeMs = nowMs - quote.fetchedAtMs;

  return (
    Number.isFinite(quote.providerUpdatedAtMs) &&
    providerAgeMs >= -60_000 &&
    providerAgeMs <= MAX_QUOTE_AGE_MS &&
    fetchAgeMs >= 0 &&
    fetchAgeMs <= MAX_QUOTE_AGE_MS
  );
}


/**
 * CoinGecko request headers: JSON accept plus the optional demo key.
 * Read the key with a direct member access on the cast env object.
 * Verified first-hand (2026-11-20): in this repo's Vitest, the direct form
 * `(import.meta.env as Record).VITE_...` tracks vi.stubEnv and process env,
 * while a cast on `import.meta` itself (or a bracket read) is statically
 * replaced with undefined at transform time. In a production build
 * import.meta.env is the inlined env object, so the same read works there.
 */
function coingeckoHeaders(): Record<string, string> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  const demoKey: unknown = (import.meta.env as Record<string, unknown>)
    .VITE_COINGECKO_DEMO_KEY;
  if (typeof demoKey === 'string' && demoKey.length > 0) {
    headers['x-cg-demo-api-key'] = demoKey;
  }
  return headers;
}


/**
 * One CoinGecko /simple/price entry, shared by parsePriceResponse
 * (per chain) and parseTokenPriceResponse (per token): the payload
 * shape, timestamp rule and freshness rule are identical — only the
 * quote identity (chain, asset id, provider id) differs per caller.
 * The caller checks the payload root (null means a provider error)
 * and resolves the per-key entry before calling this.
 */
export function parseCoingeckoPriceEntry(
  entry: unknown,
  identity: {
    chain: PriceQuote['chain'];
    assetId: string;
    providerAssetId: string;
  },
  nowMs: number,
): PriceEntry {
  if (!isPlainObject(entry)) {
    return { status: 'unavailable', reason: 'missing' };
  }
  // A timestamp is mandatory, regardless of whether a price is present.
  const updatedAt = ownValue(entry, 'last_updated_at');
  if (typeof updatedAt !== 'number' || !Number.isFinite(updatedAt)) {
    return { status: 'unavailable', reason: 'missing-timestamp' };
  }
  const price = ownValue(entry, 'usd');
  if (typeof price !== 'number' || !Number.isFinite(price) || price <= 0) {
    return { status: 'unavailable', reason: 'invalid-price' };
  }
  // Lane 4 (UX-major, data): the 24 h movement, when CoinGecko sent
  // it. A missing / non-numeric / non-finite value means no movement
  // is shown — never a 0.00% invented from an absent field. The field
  // is set only when finite, so existing exact-equality tests on
  // quotes without the field keep passing.
  const change24h = ownValue(entry, 'usd_24h_change');
  const quote: PriceQuote = {
    chain: identity.chain,
    assetId: identity.assetId,
    providerAssetId: identity.providerAssetId,
    usdPrice: String(price),
    // CoinGecko timestamps are seconds, not milliseconds.
    providerUpdatedAtMs: updatedAt * 1000,
    fetchedAtMs: nowMs,
    source: 'CoinGecko',
    ...(typeof change24h === 'number' && Number.isFinite(change24h)
      ? { change24hPct: change24h }
      : {}),
  };
  return isFreshQuote(quote, nowMs)
    ? { status: 'fresh', quote }
    : { status: 'expired', quote };
}

/** A USD price string is well-formed for caching: decimal syntax within 1,000 characters, finite and positive. */
export function isValidUsdPriceString(value: string): boolean {
  // Iter41: bound the length — an unbounded string passed
  // the cache gate and bloated local storage on every save.
  // Exponent form stays usable: a tiny price such as 1e-7
  // is a real quote and round-trips through the cache.
  return (
    value.length <= 1_000 &&
    /^(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$/.test(value) &&
    Number.isFinite(Number(value)) &&
    Number(value) > 0
  );
}

/** A fresh quote with a well-formed price and finite timestamps may be cached. */
export function isCacheableQuote(quote: PriceQuote, nowMs: number): boolean {
  return (
    typeof quote.usdPrice === 'string' &&
    isValidUsdPriceString(quote.usdPrice) &&
    Number.isFinite(quote.providerUpdatedAtMs) &&
    Number.isFinite(quote.fetchedAtMs) &&
    isFreshQuote(quote, nowMs)
  );
}

/**
 * Item 11/12: a failed refresh must not blank prices already on
 * screen. Keep the last good quote for a key when the new fetch ends
 * in error; only keys with no previous quote show the error. The
 * previous quote is kept fresh OR expired (R12) — an expired quote
 * still carries the last known value, so the row shows "Price
 * expired" instead of "Price unavailable". Generic over the map type
 * so the native and token feeds share it.
 */
export function mergePreservingFreshEntries<
  T extends Record<string, PriceEntry>,
>(next: T, previous: T): T {
  // A generic map cannot be indexed for writing (TS2862), so merge over
  // a plain record and cast back: the keys are unchanged, only values
  // are carried over from the previous map.
  const merged: Record<string, PriceEntry> = { ...next };
  for (const key of Object.keys(merged)) {
    const current = merged[key];
    const prev = previous[key];
    if (
      current?.status === 'error' &&
      (prev?.status === 'fresh' || prev?.status === 'expired')
    ) {
      merged[key] = prev;
    }
    // F5 (polish, L4): a fallback quote carries no 24 h movement, so
    // a fresh CoinGecko entry it replaces would drop the figure
    // until the next successful CoinGecko fetch — the 24 h column
    // vanished at random across refreshes. When the incoming entry
    // is fresh/expired without a movement and the previous one is
    // fresh/expired WITH one, the movement carries onto the incoming
    // quote, marked stale. An incoming movement always wins and
    // drops the flag. This completes the P0-A design: the last-good
    // figure survives a 429 with a "stale" marker, never dropped.
    if (
      (current?.status === 'fresh' || current?.status === 'expired') &&
      typeof current.quote.change24hPct !== 'number' &&
      (prev?.status === 'fresh' || prev?.status === 'expired') &&
      typeof prev.quote.change24hPct === 'number'
    ) {
      merged[key] = {
        status: current.status,
        quote: {
          ...current.quote,
          change24hPct: prev.quote.change24hPct,
          change24hStale: true,
        },
      };
    }
  }
  return merged as T;
}

/**
 * Retry delay for a failed price fetch: null when the fetch settled
 * (not every entry is a retryable error, or attempts are exhausted),
 * otherwise the backoff — 1s per attempt for network/timeout.
 * Rate-limited settles immediately (blockers+reverify Batch 2,
 * 2026-12-13): retrying inside the same cycle re-fired a host
 * that had just said 429, and the per-host cooldown in
 * price-helpers.ts now blocks that host anyway — the next 60 s
 * poll is the retry, after the cooldown. Shared by usePrices
 * and useTokenPrices.
 */
function priceRetryDelayMs(
  values: readonly PriceEntry[],
  attempt: number,
): number | null {
  if (
    attempt >= 2 ||
    values.length === 0 ||
    !values.every(
      (entry) =>
        entry.status === 'error' &&
        (entry.reason === 'rate-limited' ||
          entry.reason === 'network' ||
          entry.reason === 'timeout'),
    )
  ) {
    return null;
  }
  if (
    values.some(
      (entry) => entry.status === 'error' && entry.reason === 'rate-limited',
    )
  ) {
    return null;
  }
  return 1000 * (attempt + 1);
}

/** Sleep used by the price hooks: the injected one in tests, else setTimeout. */
function resolvePriceWait(
  sleep?: (ms: number) => Promise<void>,
): (ms: number) => Promise<void> {
  return (
    sleep ??
    ((ms: number) =>
      new Promise<void>((resolve) => {
        setTimeout(resolve, ms);
      }))
  );
}

export const PRICE_CACHE_KEY = 'bawa:prices-cache:v1';

type PriceCacheStore = {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
};

export function saveCachedPrices(entries: PriceMap, nowMs: number, store?: PriceCacheStore): void {
  try {
    const quotes: Array<
      Pick<
        PriceQuote,
        | 'chain'
        | 'usdPrice'
        | 'providerUpdatedAtMs'
        | 'fetchedAtMs'
        | 'source'
        | 'providerAssetId'
        | 'change24hPct'
        | 'change24hStale'
      >
    > = [];

    for (const chain of Object.keys(PRICE_IDS) as ChainId[]) {
      const entry = entries[chain];
      if (entry?.status !== 'fresh') continue;

      const quote = entry.quote;
      if (!isCacheableQuote(quote, nowMs)) {
        continue;
      }

      quotes.push({
        chain,
        usdPrice: quote.usdPrice,
        providerUpdatedAtMs: quote.providerUpdatedAtMs,
        fetchedAtMs: quote.fetchedAtMs,
        // Lane C: a fallback quote (CoinLore/DexScreener/TonAPI/
        // Coinbase) must reload with its real source and provider
        // id, or the row would misattribute it to CoinGecko. Old
        // v1 records have neither field and still load as
        // CoinGecko below.
        source: quote.source,
        providerAssetId: quote.providerAssetId,
        // P0-A: the 24 h movement rides with the quote, so a cold
        // start on a rate-limited feed still shows the last known
        // movement with its stale marker. Old v1 records have no
        // field and load without a movement, as before.
        ...(typeof quote.change24hPct === 'number'
          ? { change24hPct: quote.change24hPct }
          : {}),
        // F5 (polish, L4): the stale marker rides with the movement
        // — a carried figure must stay marked stale after a cold
        // start, never silently become fresh.
        ...(quote.change24hStale === true
          ? { change24hStale: true as const }
          : {}),
      });
    }

    writePriceCache(store, PRICE_CACHE_KEY, 1, quotes);
  } catch {
    // Cache persistence is best-effort, including access to localStorage.
  }
}

export function loadCachedPrices(nowMs: number, store?: PriceCacheStore): PriceMap | null {
  try {
    const cacheStore = store ?? globalThis.localStorage;
    if (!cacheStore) return null;

    const serialized = cacheStore.getItem(PRICE_CACHE_KEY);
    if (serialized === null) return null;

    const parsed: unknown = JSON.parse(serialized);
    if (
      typeof parsed !== 'object' ||
      parsed === null ||
      Object.getPrototypeOf(parsed) !== Object.prototype
    ) {
      return null;
    }

    const cache = parsed as Record<string, unknown>;
    const hasOwn = Object.prototype.hasOwnProperty;
    if (
      !hasOwn.call(cache, 'version') ||
      cache.version !== 1 ||
      !hasOwn.call(cache, 'quotes') ||
      !Array.isArray(cache.quotes)
    ) {
      return null;
    }

    const entries = {} as PriceMap;
    for (const chain of Object.keys(PRICE_IDS) as ChainId[]) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
    }

    let hasUsableRecord = false;
    // Iter46: bound the walk — a crafted quotes array was
    // walked whole on every cold start.
    for (const value of (cache.quotes as unknown[]).slice(0, 1_000)) {
      if (
        typeof value !== 'object' ||
        value === null ||
        Object.getPrototypeOf(value) !== Object.prototype
      ) {
        continue;
      }

      const record = value as Record<string, unknown>;
      if (
        !['chain', 'usdPrice', 'providerUpdatedAtMs', 'fetchedAtMs'].every(
          (key) => hasOwn.call(record, key),
        )
      ) {
        continue;
      }

      const { chain, usdPrice, providerUpdatedAtMs, fetchedAtMs } = record;
      if (
        typeof chain !== 'string' ||
        !hasOwn.call(PRICE_IDS, chain) ||
        typeof usdPrice !== 'string' ||
        !isValidUsdPriceString(usdPrice) ||
        typeof providerUpdatedAtMs !== 'number' ||
        !Number.isFinite(providerUpdatedAtMs) ||
        // Iter46: stamps were any finite number, so a
        // far-future stamp parked a shown quote for ever.
        // A day of skew still loads as expired, as before.
        providerUpdatedAtMs <= 0 ||
        providerUpdatedAtMs > nowMs + 24 * 60 * 60 * 1000 ||
        typeof fetchedAtMs !== 'number' ||
        !Number.isFinite(fetchedAtMs) ||
        fetchedAtMs <= 0 ||
        fetchedAtMs > nowMs + 24 * 60 * 60 * 1000
      ) {
        continue;
      }

      const chainId = chain as ChainId;
      // Lane C: restore the cached quote's real source when the
      // record carries one (fallback quotes, written since this
      // lane). Anything else — old records, or a forged/unknown
      // value — loads as CoinGecko, which is what every record
      // written before this lane was.
      const sourceValue = record['source'];
      const source: PriceSource =
        sourceValue === 'CoinGecko' ||
        sourceValue === 'DexScreener' ||
        sourceValue === 'TonAPI' ||
        sourceValue === 'CoinLore' ||
        sourceValue === 'Coinbase' ||
        sourceValue === 'DefiLlama'
          ? sourceValue
          : 'CoinGecko';
      const providerAssetIdValue = record['providerAssetId'];
      const providerAssetId =
        typeof providerAssetIdValue === 'string' &&
        providerAssetIdValue !== '' &&
        providerAssetIdValue.length <= 128
          ? providerAssetIdValue
          : PRICE_IDS[chainId];
      // P0-A: restore the cached 24 h movement when the record
      // carries a finite one (written since this lane). Old records
      // have none and load without a movement, as before.
      const change24hPctValue = record['change24hPct'];
      // F5 (polish, L4): restore the stale marker with the movement
      // (written since this lane) — a carried figure must stay
      // marked stale after a cold start, never silently become fresh.
      const change24hStaleValue = record['change24hStale'];
      const quote: PriceQuote = {
        chain: chainId,
        assetId: PRICE_ASSET_IDS[chainId],
        providerAssetId,
        usdPrice,
        providerUpdatedAtMs,
        fetchedAtMs,
        source,
        // Iter46: any finite movement rendered (1e20% live
        // in a crafted cache); bound to a sane range.
        ...(typeof change24hPctValue === 'number' &&
        Number.isFinite(change24hPctValue) &&
        change24hPctValue >= -100 &&
        change24hPctValue <= 1_000_000
          ? { change24hPct: change24hPctValue }
          : {}),
        ...(change24hStaleValue === true
          ? { change24hStale: true as const }
          : {}),
      };

      entries[chainId] = isFreshQuote(quote, nowMs)
        ? { status: 'fresh', quote }
        : { status: 'expired', quote };
      hasUsableRecord = true;
    }

    return hasUsableRecord ? entries : null;
  } catch {
    return null;
  }
}

export function parsePriceResponse(
  payload: unknown,
  nowMs: number,
): PriceMap {
  const root = isPlainObject(payload) ? payload : null;

  const parseChain = (chain: ChainId): PriceEntry => {
    if (root === null) {
      return { status: 'error', reason: 'provider' };
    }

    return parseCoingeckoPriceEntry(ownValue(root, PRICE_IDS[chain]), {
      chain,
      assetId: PRICE_ASSET_IDS[chain],
      providerAssetId: PRICE_IDS[chain],
    }, nowMs);
  };

  // Built from PRICE_IDS (the 95-chain id map) so a new chain can never
  // silently miss its parsed entry.
  return Object.fromEntries(
    (Object.keys(PRICE_IDS) as ChainId[]).map((chain) => [
      chain,
      parseChain(chain),
    ]),
  ) as PriceMap;
}

/**
 * Shared CoinGecko /simple/price fetch: build the URL from the ids,
 * fetch with the demo-key header, map a transport failure to the
 * all-error result, parse the payload on success. fetchPrices and
 * fetchCoingeckoTokenPrices differ only in the ids, the all-error map
 * and the parse step.
 */
export async function fetchCoingeckoSimplePrices<T>(
  fetchFn: typeof fetch,
  ids: string,
  allError: (entry: Extract<PriceEntry, { status: 'error' }>) => T,
  parse: (payload: unknown) => T,
): Promise<T> {
  const url =
    `${PRICE_PROVIDER_BASE_URL}/simple/price?ids=${ids}` +
    // Lane 4 (UX-major, data): the 24 h movement rides on the same
    // call — one extra query flag, no extra request against the
    // keyless ~5 calls/min budget.
    '&vs_currencies=usd&include_last_updated_at=true&include_24hr_change=true';
  const result = await fetchJsonWithTimeout(fetchFn, url, coingeckoHeaders());
  if (result.status === 'error') {
    return allError(result.error);
  }
  return parse(result.payload);
}

/** Shared last-good-cache write tail (native v1, token v2). */
export function writePriceCache(
  store: PriceCacheStore | undefined,
  key: string,
  version: number,
  quotes: unknown[],
): void {
  if (quotes.length === 0) return;
  const cacheStore = store ?? globalThis.localStorage;
  if (!cacheStore) return;
  cacheStore.setItem(key, JSON.stringify({ version, quotes }));
}

export async function fetchPrices(
  fetchFn: typeof fetch,
  nowMs?: number,
): Promise<PriceMap> {
  // Lane 80-APP (2026-11-24): the error map used to hardcode the 22
  // pre-expansion chains, so any CoinGecko outage silently dropped the
  // 62 new chains' quotes (and "keeps the last good quotes" lost them
  // after a 429). It now covers every priced chain, like
  // idlePriceEntries() below.
  const chains = Object.keys(PRICE_IDS) as ChainId[];
  const allError = (
    entry: Extract<PriceEntry, { status: 'error' }>,
  ): PriceMap =>
    Object.fromEntries(chains.map((chain) => [chain, { ...entry }])) as PriceMap;

  const resolvedNowMs = nowMs ?? Date.now();
  return fetchCoingeckoSimplePrices(
    fetchFn,
    [...new Set(Object.values(PRICE_IDS))].join(','),
    allError,
    (payload) => parsePriceResponse(payload, resolvedNowMs),
  );
}

/**
 * Lane 4 (UX-major, data): a price movement as the UI shows it —
 * signed, two decimals (`+2.34%`, `-1.20%`, `0.00%`). The caller
 * decides whether a movement exists at all; this formats a known one.
 */
export function formatChangePct(pct: number): string {
  // Iter58: a non-finite movement is unknown, never
  // "+NaN%" or "+Infinity%" (one caller checks only
  // undefined, so the guard lives in the formatter).
  if (!Number.isFinite(pct)) return '—';
  // Round half away from zero, so -2.345% and +2.345% round symmetrically
  // (Math.round rounds -2.345 to -2.34 but +2.345 to +2.35).
  const rounded = (Math.sign(pct) * Math.round(Math.abs(pct) * 100)) / 100;
  // Iter61: a nonzero movement under half a hundredth
  // rounded to "0.00%" and lost its direction, like the
  // tiny share that read "0.0%" before iter60.
  if (rounded === 0 && pct !== 0) return pct > 0 ? '+<0.01%' : '-<0.01%';
  // Iter59: toFixed turns exponential at 1e21 ("+1e+21%") and
  // never groups; a huge provider movement reads in full.
  const text =
    Math.abs(rounded) >= 10_000
      ? Math.abs(rounded).toLocaleString('en-GB', {
          minimumFractionDigits: 2,
          maximumFractionDigits: 2,
        })
      : Math.abs(rounded).toFixed(2);
  if (rounded > 0) return `+${text}%`;
  if (rounded < 0) return `-${text}%`;
  return '0.00%';
}

/** One point of a CoinGecko market chart: epoch ms + USD price. */
export type PriceHistoryPoint = { timeMs: number; price: number };

export type PriceHistoryResult =
  | {
      status: 'ok';
      source: 'CoinGecko' | 'Coinbase' | 'DefiLlama';
      points: PriceHistoryPoint[];
    }
  | { status: 'unavailable' }
  | {
      status: 'error';
      reason: 'rate-limited' | 'network' | 'provider' | 'timeout';
    };

/**
 * Lane 4 (UX-major, data): parse a CoinGecko /market_chart payload
 * (`{ prices: [[ms, usd], …] }`) into chart points. Only finite
 * [time, price] pairs with a positive price survive; fewer than two
 * points is not a chart — `unavailable`, never a line through one
 * point or a flat line invented from a single price.
 */
export function parsePriceHistory(payload: unknown): PriceHistoryResult {
  if (!isPlainObject(payload)) return { status: 'unavailable' };
  const raw = ownValue(payload, 'prices');
  // Iter42: a crafted payload of any length was iterated
  // whole, and points at any time (far future, pre-epoch)
  // plotted, unlike the windowed sibling parsers. Refuse
  // beyond a generous bound — never truncate silently —
  // and only plot real epoch times up to a small skew.
  if (!Array.isArray(raw) || raw.length > 10_000) {
    return { status: 'unavailable' };
  }
  const latestMs = Date.now() + 60_000;
  const points: PriceHistoryPoint[] = [];
  for (const pair of raw) {
    if (!Array.isArray(pair) || pair.length < 2) continue;
    const timeMs = pair[0];
    const price = pair[1];
    if (
      typeof timeMs !== 'number' ||
      !Number.isFinite(timeMs) ||
      timeMs <= 0 ||
      timeMs > latestMs ||
      typeof price !== 'number' ||
      !Number.isFinite(price) ||
      price <= 0
    ) {
      continue;
    }
    points.push({ timeMs, price });
  }
  if (points.length < 2) return { status: 'unavailable' };
  return { status: 'ok', source: 'CoinGecko', points };
}

/**
 * One CoinGecko /market_chart attempt, keeping the provider's
 * Retry-After (when it sent one) for the caller's backoff. The `ok`
 * result carries its source so the chart can label it.
 */
async function fetchCoinGeckoHistory(
  fetchFn: typeof fetch,
  coingeckoId: string,
  days: number,
  bypassCooldown = false,
): Promise<{
  result: PriceHistoryResult;
  retryAfterMs?: number;
}> {
  const url =
    `${PRICE_PROVIDER_BASE_URL}/coins/${encodeURIComponent(coingeckoId)}` +
    `/market_chart?vs_currency=usd&days=${days}`;
  const result = await fetchJsonWithTimeout(fetchFn, url, coingeckoHeaders(), {
    bypassCooldown,
  });
  if (result.status === 'error') {
    return {
      result: { status: 'error', reason: result.error.reason },
      ...(typeof result.error.retryAfterMs === 'number'
        ? { retryAfterMs: result.error.retryAfterMs }
        : {}),
    };
  }
  return { result: parsePriceHistory(result.payload) };
}

/**
 * Lane 4 (UX-major, data): price history for one CoinGecko id
 * (a native asset's PRICE_IDS id, or a token's coingeckoId) — the
 * chart's data source, now with retry + a second source (chart
 * reliability fix, 2026-11-28). Lane B measured the chart loading
 * only ~3 of 7 visits: a single CoinGecko /market_chart call with
 * no retry, so a 429 on the keyless ~5 calls/min shared budget was
 * a coin flip. The order below spends the CoinGecko budget
 * sparingly and recovers fast on the failure the lane saw:
 * 1. CoinGecko once. A success returns immediately — one call, the
 *    same as before — and the chart labels its source CoinGecko.
 * 2. A 429 goes straight to the Coinbase candles fallback (no
 *    re-hit of a rate-limited endpoint: the budget is spent, waiting
 *    on it is not a recovery). A network / timeout / provider
 *    failure retries CoinGecko once after a 1 s backoff, then falls
 *    back. An id with no fallback product reports the 429
 *    honestly with no in-cycle retry (Batch 2 cooldown).
 * 3. The fallback is Coinbase Exchange candles (keyless,
 *    CORS `*`, already in CSP connect-src, verified live
 *    2026-11-28) — see fetchCoinbaseChartHistory in
 *    price-fallbacks.ts for the verified product map. Lane 2A: the
 *    granularity follows the window (hourly for 7D, six-hourly for
 *    30D, daily beyond), so the fallback line is real sampling,
 *    not a handful of daily closes — and the component labels the
 *    source Coinbase when it serves.
 * 4. When the fallback also fails, the CoinGecko failure is what
 *    the chart reports — the primary source's reason, never a
 *    blended one. No invented points anywhere: fewer than two
 *    points from either source is `unavailable`, and the chart says
 *    so honestly. The sleep is injectable so tests never wait.
 * 5. S4-02 (UI/UX REDO 2): the fallback covers days <= 1 too — the
 *    S2 skip is retired. Its premise was that the fallback was
 *    daily closes, which cannot fill an intraday window; Lane 2A
 *    made the Coinbase granularity follow the window (hourly for
 *    days <= 7), so a 24H fallback is 24 honest hourly candles,
 *    not a two-point line. The chain is Coinbase first, then
 *    DefiLlama's coins chart for the ids Coinbase has no candles
 *    for (usd-coin, tether — USDC-USD/USDT both 404; see
 *    fetchDefiLlamaChartHistory in price-fallbacks.ts; this leg
 *    replaced the dead Bitstamp OHLC leg on 2026-12-14). A leg
 *    with no mapped product answers
 *    unavailable without a fetch. The windows the chart offers
 *    (24H/7D/30D/1Y) are the ones CoinGecko fills honestly,
 *    measured live 2026-12-02: days=1 gives 288 five-minute
 *    points, days=7 gives 169 hourly, days=30 gives 721 hourly,
 *    days=365 gives 366 daily — and the fallbacks match that grain
 *    (24H Coinbase hourly, DefiLlama five-minute).
 */
export async function fetchPriceHistory(
  fetchFn: typeof fetch,
  coingeckoId: string,
  days = 7,
  sleep: (ms: number) => Promise<void> = resolvePriceWait(),
  options?: { bypassCooldown?: boolean },
): Promise<PriceHistoryResult> {
  const bypassCooldown = options?.bypassCooldown === true;
  // S4-02: the fallback chain — Coinbase first, then DefiLlama for
  // the ids Coinbase cannot serve. Either leg serving ends the
  // chain; a leg with no mapped product is unavailable without a
  // fetch. When both legs miss, the result is unavailable (so the
  // caller retries CoinGecko once); when a leg errors, its error
  // is what the chain reports, and the caller reports the primary
  // CoinGecko failure instead — never a blended reason.
  const fetchFallback = async (): Promise<PriceHistoryResult> => {
    const coinbase = await fetchCoinbaseChartHistory(
      fetchFn,
      coingeckoId,
      days,
    );
    if (coinbase.status === 'ok') return coinbase;
    const defiLlama = await fetchDefiLlamaChartHistory(
      fetchFn,
      coingeckoId,
      days,
    );
    if (defiLlama.status === 'ok') return defiLlama;
    if (coinbase.status === 'error') return coinbase;
    return defiLlama;
  };
  const first = await fetchCoinGeckoHistory(fetchFn, coingeckoId, days, bypassCooldown);
  if (first.result.status === 'ok') return first.result;
  if (first.result.status === 'unavailable') {
    const fallback = await fetchFallback();
    return fallback.status === 'ok' ? fallback : first.result;
  }
  const firstError = first.result;
  if (firstError.reason === 'rate-limited') {
    const fallback = await fetchFallback();
    if (fallback.status === 'ok') return fallback;
    if (fallback.status === 'unavailable') {
      // No fallback product for this id. Blockers+reverify
      // Batch 2 (2026-12-13): no in-cycle CoinGecko retry —
      // the host cooldown blocks it anyway, and sleeping on a
      // skeleton to re-hit a rate-limited host is the storm
      // this batch removes. Report the rate limit honestly.
      return firstError;
    }
    return firstError;
  }
  // Transient failure (network / timeout / provider): one retry
  // after a 1 s backoff, then the fallback.
  await sleep(1_000);
  const second = await fetchCoinGeckoHistory(fetchFn, coingeckoId, days, bypassCooldown);
  if (second.result.status === 'ok') return second.result;
  if (second.result.status === 'unavailable') {
    const fallback = await fetchFallback();
    return fallback.status === 'ok' ? fallback : second.result;
  }
  const fallback = await fetchFallback();
  return fallback.status === 'ok' ? fallback : second.result;
}

/**
 * S2: 24 h market stats for one CoinGecko id, from /coins/markets —
 * one call, no retry: the stats ride beside the chart and must never
 * block it. High/low/volume/market-cap are returned only when the
 * provider sent finite positive numbers; a field the provider did
 * not send is absent, so the UI shows "Not available" for that row
 * instead of a fabricated 0. No stats at all is `unavailable`, never zeroes.
 * Measured live 2026-12-02: the endpoint answers keyless (200) with
 * high_24h, low_24h, total_volume and market_cap present.
 * S4-01: the same call also carries the range changes
 * (price_change_percentage=24h,7d,30d,1y), the all-time high/low
 * and the circulating/total supplies — verified live 2026-12-04 on
 * usd-coin — so the token detail's Market data section costs zero
 * extra calls. Changes read signed: a 0% move and a fall are real
 * values, and the > 0 reader used for prices would drop them.
 */
export type CoinMarketStats = {
  high24h?: number;
  low24h?: number;
  volume24hUsd?: number;
  marketCapUsd?: number;
  athUsd?: number;
  atlUsd?: number;
  circulatingSupply?: number;
  totalSupply?: number;
  change24hPct?: number;
  change7dPct?: number;
  change30dPct?: number;
  change1yPct?: number;
};

export type CoinMarketStatsResult =
  | { status: 'ok'; stats: CoinMarketStats }
  | { status: 'unavailable' }
  | {
      status: 'error';
      reason: 'rate-limited' | 'network' | 'provider' | 'timeout';
    };

export function parseCoinMarketStats(
  payload: unknown,
): CoinMarketStatsResult {
  if (!Array.isArray(payload) || payload.length === 0) {
    return { status: 'unavailable' };
  }
  const entry = payload[0];
  if (!isPlainObject(entry)) return { status: 'unavailable' };
  const readNumber = (key: string): number | undefined => {
    const value = ownValue(entry, key);
    return typeof value === 'number' && Number.isFinite(value) && value > 0
      ? value
      : undefined;
  };
  const readSignedNumber = (key: string): number | undefined => {
    const value = ownValue(entry, key);
    return typeof value === 'number' && Number.isFinite(value)
      ? value
      : undefined;
  };
  const high24h = readNumber('high_24h');
  const low24h = readNumber('low_24h');
  const volume24hUsd = readNumber('total_volume');
  const marketCapUsd = readNumber('market_cap');
  const athUsd = readNumber('ath');
  const atlUsd = readNumber('atl');
  const circulatingSupply = readNumber('circulating_supply');
  const totalSupply = readNumber('total_supply');
  const change24hPct = readSignedNumber('price_change_percentage_24h');
  const change7dPct = readSignedNumber(
    'price_change_percentage_7d_in_currency',
  );
  const change30dPct = readSignedNumber(
    'price_change_percentage_30d_in_currency',
  );
  const change1yPct = readSignedNumber(
    'price_change_percentage_1y_in_currency',
  );
  if (
    high24h === undefined &&
    low24h === undefined &&
    volume24hUsd === undefined &&
    marketCapUsd === undefined &&
    athUsd === undefined &&
    atlUsd === undefined &&
    circulatingSupply === undefined &&
    totalSupply === undefined &&
    change24hPct === undefined &&
    change7dPct === undefined &&
    change30dPct === undefined &&
    change1yPct === undefined
  ) {
    return { status: 'unavailable' };
  }
  return {
    status: 'ok',
    stats: {
      ...(high24h !== undefined ? { high24h } : {}),
      ...(low24h !== undefined ? { low24h } : {}),
      ...(volume24hUsd !== undefined ? { volume24hUsd } : {}),
      ...(marketCapUsd !== undefined ? { marketCapUsd } : {}),
      ...(athUsd !== undefined ? { athUsd } : {}),
      ...(atlUsd !== undefined ? { atlUsd } : {}),
      ...(circulatingSupply !== undefined ? { circulatingSupply } : {}),
      ...(totalSupply !== undefined ? { totalSupply } : {}),
      ...(change24hPct !== undefined ? { change24hPct } : {}),
      ...(change7dPct !== undefined ? { change7dPct } : {}),
      ...(change30dPct !== undefined ? { change30dPct } : {}),
      ...(change1yPct !== undefined ? { change1yPct } : {}),
    },
  };
}

export async function fetchCoinMarketStats(
  fetchFn: typeof fetch,
  coingeckoId: string,
  options?: { bypassCooldown?: boolean },
): Promise<CoinMarketStatsResult> {
  const url =
    `${PRICE_PROVIDER_BASE_URL}/coins/markets?vs_currency=usd&ids=${encodeURIComponent(coingeckoId)}&price_change_percentage=24h,7d,30d,1y`;
  const result = await fetchJsonWithTimeout(fetchFn, url, coingeckoHeaders(), {
    bypassCooldown: options?.bypassCooldown === true,
  });
  if (result.status === 'error') {
    return { status: 'error', reason: result.error.reason };
  }
  return parseCoinMarketStats(result.payload);
}

// Price-fix (2026-12-08): this rounds the per-unit price to integer
// cents, so it must NEVER feed a fiat value — any price under $0.005
// rounds to 0 and the holding reads $0.00 (a 72,286 PLS holding at
// $0.00000469 read $0.00). Fiat values go through
// fiatMinorUnitsForUsdPrice (money.ts), which rounds once at the end.
// Kept exported and tested as the cents-per-whole conversion; do not
// add new call sites.
export function usdPriceToMinorUnitsPerWhole(usdPrice: string): string {
  const invalidMessage =
    'Invalid USD price: expected a finite decimal string greater than zero.';
  let price: DecimalParts;
  try {
    price = parseDecimalString(usdPrice);
  } catch {
    throw new Error(invalidMessage);
  }
  if (price.isZero || price.neg) {
    throw new Error(invalidMessage);
  }

  // Exact BigInt arithmetic: price * 100, rounded half-up to an integer.
  return toFixedHalfUp(multiplyByPowerOfTen(price, 2), 0);
}

// Per-unit price for display (Lane A): the price of one whole unit of the
// chain's native asset, e.g. "$61,706.00" for BTC. Shown on every asset
// row regardless of balance, so the feed is observable even on a
// zero-balance or locked wallet — previously no surface rendered a
// per-unit price at all, and a working feed looked identical to a dead
// one. Never a balance value: it is shown bare at the call site
// (Lane D #49: no "per <symbol>" label), and it is never used in totals.
export type UnitPrice =
  | { kind: 'fresh'; text: string }
  | { kind: 'expired' }
  | { kind: 'unavailable' }
  | {
      kind: 'error';
      reason: 'rate-limited' | 'network' | 'provider' | 'timeout';
    }
  | { kind: 'missing' };

export function formatUnitPriceUsd(usdPrice: string): string {
  const invalidPriceMessage =
    'Invalid USD price: expected a finite decimal string greater than zero.';

  if (
    typeof usdPrice !== 'string' ||
    !/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d+)?$/i.test(usdPrice)
  ) {
    throw new Error(invalidPriceMessage);
  }

  let price: DecimalParts;
  try {
    price = parseDecimalString(usdPrice);
  } catch {
    throw new Error(invalidPriceMessage);
  }

  if (price.isZero || price.neg) {
    throw new Error(invalidPriceMessage);
  }

  // Exact BigInt arithmetic: two decimals at or above $1; below $1,
  // four decimals, extended just far enough to show two significant
  // digits (capped at 18) so a sub-$0.0001 price never renders as
  // "$0.00" — a token worth $0.0000004 shows as $0.0000004. (P0-A:
  // 6-decimal prices round to 2–4 decimals — $0.985873 reads $0.9859.)
  const places =
    price.exp >= 0 ? 2 : Math.min(18, Math.max(4, 1 - price.exp));
  const fixed = toFixedHalfUp(price, places);
  const [whole = '0', fraction = ''] = fixed.split('.');
  // Iter61: places caps at 18, so a positive price under
  // about 5e-19 rounded to "$0.00" — a real price shown
  // as nothing. Name it as under the smallest shown unit.
  if (whole === '0' && !/[1-9]/.test(fraction)) {
    return `<$0.${'0'.repeat(Math.max(0, places - 1))}1`;
  }
  const groupedWhole = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const trimmedFraction = fraction.replace(/0+$/, '').padEnd(2, '0');

  return `$${groupedWhole}.${trimmedFraction}`;
}

/**
 * S2: a USD amount abbreviated for axis labels and big-number stats
 * ($1.68K, $12.4M, $2.5B) — the chart-visualization rule for axis
 * labels, applied to the rail too. Full precision lives in the
 * summary line (formatUnitPriceUsd); this is display-only shortening,
 * never a rounded value used in maths. Non-finite input throws, like
 * formatUnitPriceUsd on invalid input — callers pass validated
 * numbers only, and a missing stat is an omitted row, never a
 * fabricated $0.00.
 */
export function formatCompactUsd(value: number): string {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    throw new Error('Invalid USD value: expected a finite number.');
  }
  const abs = Math.abs(value);
  const sign = value < 0 ? '-' : '';
  const oneDecimal = (scaled: number): string => {
    // Iter61: at the top unit the scaled figure itself
    // reached four digits and read ungrouped
    // ("$1000000000T" at 1e21); group its integer part.
    const text = scaled.toFixed(1).replace(/\.0$/, '');
    const [whole = '0', fraction] = text.split('.');
    const groupedWhole = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
    return fraction === undefined ? groupedWhole : `${groupedWhole}.${fraction}`;
  };
  const grouped = (amount: number): string =>
    amount.toLocaleString('en-GB', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    });
  // Iter59: rounding at a unit boundary promoted nothing, so
  // 999950 read "$1000K" and 999950000 read "$1000M"; when the
  // rounded figure reaches 1000 of its unit, move up a unit.
  const units: ReadonlyArray<readonly [number, string]> = [
    // Iter61: without a unit above trillions, 999.95T
    // read "$1000T" instead of promoting.
    [1e15, 'Q'],
    [1e12, 'T'],
    [1e9, 'B'],
    [1e6, 'M'],
    [1e3, 'K'],
  ];
  for (let index = 0; index < units.length; index += 1) {
    const [threshold, suffix] = units[index] as readonly [number, string];
    if (abs < threshold) continue;
    const rounded = Math.round((abs / threshold) * 10) / 10;
    if (rounded >= 1000 && index > 0) {
      const [higher, higherSuffix] = units[index - 1] as readonly [
        number,
        string,
      ];
      return `${sign}$${oneDecimal(abs / higher)}${higherSuffix}`;
    }
    return `${sign}$${oneDecimal(abs / threshold)}${suffix}`;
  }
  if (abs >= 1) return `${sign}$${grouped(abs)}`;
  if (abs === 0) return '$0.00';
  // Iter59: below a dollar the precision text could turn
  // exponential ("$1.234e-7") or round up to a bare "$1";
  // expand the exponent and keep cents at a whole dollar.
  let text = abs.toPrecision(4);
  const exponentMatch = /^([0-9]+(?:\.[0-9]+)?)e([+-]?[0-9]+)$/.exec(text);
  if (exponentMatch !== null) {
    const mantissa = exponentMatch[1] as string;
    const exponent = Number(exponentMatch[2]);
    const digits = mantissa.replace('.', '');
    const point = (mantissa.split('.')[0] as string).length + exponent;
    text =
      point <= 0
        ? `0.${'0'.repeat(-point)}${digits}`
        : point >= digits.length
          ? digits + '0'.repeat(point - digits.length)
          : `${digits.slice(0, point)}.${digits.slice(point)}`;
  }
  if (text.includes('.')) text = text.replace(/0+$/, '').replace(/\.$/, '');
  if (Number(text) >= 1) return `${sign}$1.00`;
  return `${sign}$${text}`;
}

export function unitPriceForChain(
  entry: PriceEntry | undefined,
  nowMs: number,
): UnitPrice {
  if (entry === undefined) {
    return { kind: 'missing' };
  }

  switch (entry.status) {
    case 'error':
      return { kind: 'error', reason: entry.reason };
    case 'unavailable':
      return { kind: 'unavailable' };
    case 'expired':
      return { kind: 'expired' };
    case 'fresh':
      return isFreshQuote(entry.quote, nowMs)
        ? {
            kind: 'fresh',
            text: formatUnitPriceUsd(entry.quote.usdPrice),
          }
        : { kind: 'expired' };
  }
}

export type FiatValueResult =
  | { kind: 'zero' }
  | { kind: 'fiat'; minorUnits: number; text: string }
  | { kind: 'unavailable' }
  | { kind: 'expired' }
  | {
      kind: 'error';
      reason: 'rate-limited' | 'network' | 'provider' | 'timeout';
    }
  | { kind: 'balance-unavailable' };

/**
 * Fiat value of a priced balance, shared by fiatValueForBalance
 * (native: decimals from the chain) and fiatValueForTokenBalance
 * (token: decimals from the token record). An entry of undefined
 * means the token was never fetched — unavailable, not an error.
 */
export function fiatValueForPricedBalance(
  balance: BalanceState,
  decimals: number,
  entry: PriceEntry | undefined,
  nowMs: number,
): FiatValueResult {
  if (
    balance.status === 'loading' ||
    balance.status === 'unavailable' ||
    balance.status === 'error'
  ) {
    return { kind: 'balance-unavailable' };
  }

  if (
    balance.status === 'zero' ||
    (balance.status === 'available' && balance.value === '0')
  ) {
    return { kind: 'zero' };
  }
  if (balance.value === undefined) {
    return { kind: 'balance-unavailable' };
  }

  if (entry === undefined) {
    return { kind: 'unavailable' };
  }
  if (entry.status === 'error') {
    return { kind: 'error', reason: entry.reason };
  }
  if (entry.status === 'unavailable') {
    return { kind: 'unavailable' };
  }
  if (entry.status === 'expired' || !isFreshQuote(entry.quote, nowMs)) {
    return { kind: 'expired' };
  }

  // Price-fix (2026-12-08): balance x price x 100, rounded once at
  // the end — the old path rounded the per-unit price to integer cents
  // first, which zeroed any price under $0.005 (a 72,286 PLS holding
  // at $0.00000469 read $0.00).
  const minorUnits = fiatMinorUnitsForUsdPrice(
    balance.value,
    decimals,
    entry.quote.usdPrice,
  );
  // L-28: a balance too large to price safely is unavailable, not a
  // crash — the value is genuinely unknown, same as no fresh price.
  if (minorUnits === null) {
    return { kind: 'unavailable' };
  }
  return { kind: 'fiat', minorUnits, text: formatFiatUSD(minorUnits) };
}

export function fiatValueForBalance(
  chain: ChainId,
  balance: BalanceState,
  entry: PriceEntry,
  nowMs: number,
): FiatValueResult {
  return fiatValueForPricedBalance(balance, CHAIN_DECIMALS[chain], entry, nowMs);
}

/** Token fiat folded into the hero portfolio total (token gaps, item 7). */
export interface PortfolioTokenContribution {
  /** Fiat minor units of priced, non-zero token balances. */
  minorUnits: number[];
  /** True when a token balance failed to load or has no fresh price. */
  partial: boolean;
  /** True when at least one token balance loaded as zero. */
  loadedZero: boolean;
  /** True when a loaded non-zero token balance has no fresh price. */
  unpricedNonzero: boolean;
}

export function portfolioTotal(
  balances: Record<ChainId, BalanceState>,
  entries: PriceMap,
  nowMs: number,
  // Chains to total. Defaults to all 95 registry chains; the dashboard
  // passes availableFor('balance') so the hero totals exactly the chains
  // its loading/failed detection counts (in the screen tests that mock
  // is the original 4, which keeps the hero's 4-chain expectations).
  // Token values ARE in this total (token gaps, item 7): the hero is the
  // whole portfolio — natives plus the priced token balances the caller
  // folds in via tokenContribution. Token fiat values also show on
  // their own rows.
  chains: readonly ChainId[] = SUPPORTED_CHAINS,
  tokenContribution?: PortfolioTokenContribution,
): {
  status: 'zero' | 'total' | 'partial' | 'unavailable';
  text: string;
  partial: boolean;
  // Priced subtotal in fiat minor units (0 when nothing priced).
  // Watch-only display programme (2026-11-28): the dashboard totals
  // the vault and the watched wallets separately and sums the two, so
  // the combined hero and its "Your wallets $X · Watched $Y" split
  // share one honest number.
  minorUnits: number;
} {
  const list = chains.map((chain) => balances[chain]);
  // Lane E (live-caught, 2026-12-11): an empty chain list must not
  // total as $0.00. The all-zero check below is vacuously true for
  // no chains, and during hydration the watched side's chain list
  // is briefly empty (every balance still never-fetchable), so a
  // funded watched wallet painted a settled $0.00 for one frame
  // before its balances started loading. No chains and no priced
  // token contribution is undecidable, never zero.
  if (
    chains.length === 0 &&
    (tokenContribution === undefined ||
      (tokenContribution.minorUnits.length === 0 &&
        !tokenContribution.loadedZero))
  ) {
    return { status: 'unavailable', text: 'Unavailable', partial: false, minorUnits: 0 };
  }
  // A chain still loading means the total is not decidable yet; the
  // dashboard holds the previous hero text in that case. Loading is not
  // a failure, so it is the one status that still yields 'unavailable'.
  if (list.some((balance) => balance?.status === 'loading')) {
    return { status: 'unavailable', text: 'Unavailable', partial: false, minorUnits: 0 };
  }
  const tokensSettledZero =
    tokenContribution === undefined ||
    (tokenContribution.minorUnits.length === 0 &&
      !tokenContribution.partial &&
      !tokenContribution.unpricedNonzero);
  if (
    tokensSettledZero &&
    list.every(
      (balance) =>
        balance !== undefined &&
        (balance.status === 'zero' || (balance.status === 'available' && balance.value === '0')),
    )
  ) {
    return { status: 'zero', text: '$0.00', partial: false, minorUnits: 0 };
  }

  // Partial total (Safe's aggregateBalance shape): sum the chains that
  // loaded; a failed chain contributes 0 and marks the total partial.
  // No all-or-nothing gate — one chain's failure never blanks the total.
  // A missing balance record counts as a failed chain, never as zero.
  const contributed: number[] = [];
  let partial = false;
  // A loaded non-zero balance whose price is not fresh: its value is
  // genuinely unknown, so the total is undecidable (unlike a failed
  // load, which the partial shape treats as 0 and discloses).
  let hasUnpricedNonzero = false;
  let loadedZero =
    tokenContribution !== undefined && tokenContribution.loadedZero;
  for (const chain of chains) {
    const balance = balances[chain];
    if (balance === undefined) {
      partial = true;
      continue;
    }
    if (balance.status === 'zero' || balance.value === '0') {
      loadedZero = true;
      continue;
    }
    if (balance.status === 'unavailable' || balance.status === 'error') {
      partial = true;
      continue;
    }
    const entry = entries[chain];
    if (
      balance.value === undefined ||
      entry === undefined ||
      entry.status !== 'fresh' ||
      !isFreshQuote(entry.quote, nowMs)
    ) {
      partial = true;
      if (balance.value !== undefined && balance.value !== '0') {
        hasUnpricedNonzero = true;
      }
      continue;
    }
    // L-28: a balance too large to price safely contributes nothing
    // and marks the total partial — its value is genuinely unknown,
    // same as a loaded non-zero balance with no fresh price.
    const minorUnits = fiatMinorUnitsForUsdPrice(
      balance.value,
      CHAIN_DECIMALS[chain],
      entry.quote.usdPrice,
    );
    if (minorUnits === null) {
      partial = true;
      hasUnpricedNonzero = true;
      continue;
    }
    contributed.push(minorUnits);
  }
  if (tokenContribution !== undefined) {
    contributed.push(...tokenContribution.minorUnits);
    partial = partial || tokenContribution.partial;
    hasUnpricedNonzero = hasUnpricedNonzero || tokenContribution.unpricedNonzero;
  }
  if (contributed.length === 0) {
    // Nothing priced. A known non-zero amount with no fresh price makes
    // the total undecidable — never report $0.00 for it. But when every
    // balance that did load is zero and only failed loads are unknown,
    // the loaded total is genuinely $0.00: report it as a clean zero
    // total with partial: true (the dashboard shows the plain $0.00
    // hero plus a quiet "couldn't check every balance" note, never the
    // alarming "$0.00 (Partial)" a fresh wallet used to see). Nothing
    // loaded at all stays 'unavailable'.
    if (hasUnpricedNonzero || !loadedZero) {
      return { status: 'unavailable', text: 'Unavailable', partial: false, minorUnits: 0 };
    }
    return { status: 'zero', text: '$0.00', partial: true, minorUnits: 0 };
  }
  return {
    status: partial ? 'partial' : 'total',
    text: sumFiatUSD(contributed),
    partial,
    minorUnits: contributed.reduce((sum, value) => sum + value, 0),
  };
}

/**
 * Iter60: a supply figure with its significant digits kept.
 * The default locale form caps at three fraction digits, so
 * a positive supply under 0.0005 read "0" and 0.0009 read
 * "0.001" — a real supply shown as nothing, or rounded up
 * past itself. Whole supplies group thousands as before;
 * sub-unit supplies keep their first significant digits.
 * Null for a figure that is not a positive finite number.
 */
export function formatSupplyAmount(value: number): string | null {
  if (!Number.isFinite(value) || value <= 0) return null;
  if (value >= 1) {
    return value.toLocaleString('en-GB', { maximumFractionDigits: 3 });
  }
  if (value < 0.000000000001) return '<0.000000000001';
  const decimals = Math.min(
    12,
    Math.max(3, -Math.floor(Math.log10(value)) + 2),
  );
  return value
    .toFixed(decimals)
    .replace(/0+$/, '')
    .replace(/\.$/, '');
}

export function quoteFreshnessLabel(quote: PriceQuote, nowMs: number): string {
  const ageMs = nowMs - quote.providerUpdatedAtMs;
  // Iter60: a non-finite provider stamp made ageMs NaN, fell
  // through both branches and read "Updated Invalid Date"; a
  // stamp far in the future read "just now" however wrong the
  // clock was. Unknown and future stamps name the clock time.
  if (
    !Number.isFinite(quote.providerUpdatedAtMs) ||
    !Number.isFinite(nowMs) ||
    Number.isNaN(new Date(quote.providerUpdatedAtMs).getTime())
  ) {
    return 'Updated at an unknown time';
  }
  if (ageMs >= -60_000 && ageMs < 60_000) {
    return 'Updated just now';
  }
  // Iter61: a stamp up to an hour in the future also fell
  // into this branch and Math.max(1, negative) read
  // "Updated 1 min ago" — the opposite direction. Only a
  // real past age names minutes ago; a future stamp shows
  // its clock time below.
  if (ageMs >= 60_000 && ageMs < 3_600_000) {
    return `Updated ${Math.floor(ageMs / 60_000)} min ago`;
  }
  // Iter63: the clock time alone read as today however old
  // the quote was; another day names its date, as the
  // transaction detail's CheckedAt already does.
  const stamp = new Date(quote.providerUpdatedAtMs);
  const sameDay = stamp.toDateString() === new Date(nowMs).toDateString();
  const time = stamp.toLocaleString('en-GB', {
    ...(sameDay
      ? {}
      : { day: 'numeric', month: 'short', year: 'numeric' }),
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
  return `Updated ${time}`;
}

/**
 * The all-unavailable price map (idle / no feed yet). Exported for the
 * dashboard: in devnet mode the hero total is computed against idle
 * entries, so test balances are never valued at mainnet prices.
 */
export function idlePriceEntries(): PriceMap {
  return Object.fromEntries(
    (Object.keys(PRICE_IDS) as ChainId[]).map((chain) => [
      chain,
      { status: 'unavailable', reason: 'missing' } as const,
    ]),
  ) as PriceMap;
}


type PriceRefreshState<E extends Record<string, PriceEntry>> = {
  status: 'idle' | 'loading' | 'ready';
  entries: E;
  lastFetchedAtMs: number | null;
  /** G10: see PricesState.hasSettled. */
  hasSettled: boolean;
};

/**
 * Shared refresh loop for usePrices and useTokenPrices (Fix-all Lane H,
 * item 12: jscpd family R). The two hooks were the same scaffolding —
 * idle/loading/ready, mounted + in-flight guards, a network-error
 * state when fetch is absent, 3 attempts with the same backoff, fresh
 * entries merged over the previous set, cache saved when anything is
 * fresh — and differed only in four injected pieces: the initial
 * entries (with cache load), the network-error entries, the
 * per-attempt fetch, and the cache save.
 *
 * The injected pieces are read through a ref so the refresh callback
 * keeps the callers' exact dependencies (state.status, sleep, and the
 * token requestKey) instead of being recreated every render. One
 * deliberate micro-difference: the native hook used to check mounted
 * between its two per-attempt fetches (CoinGecko, then fallbacks);
 * the shared loop checks before and after the combined fetch. The
 * only effect is one fallback fetch still firing after an unmount —
 * its result is discarded by the post-fetch mounted check, so no
 * state update and no cache write can follow an unmount in either
 * version.
 */

/**
 * Mount-fetch freshness (fix-everything-remaining, Lane B, item 5):
 * the price feed had no mount guard — every screen mount re-fired the
 * full CoinGecko + fallback fetch (including ~34 Coinbase tickers)
 * even seconds after the previous mount, so a failing leg was retried
 * once per mount instead of once per interval (probe1: 76x 429 from
 * Coinbase across three mounts minutes apart). Balances already have
 * this guard (BALANCE_REFRESH_FRESHNESS_MS, 15 s); prices get the same
 * shape at the 60 s refresh interval, keyed by the feed (the native
 * feed's constant key, the token feed's request key — a changed token
 * list still fetches immediately). A mount inside the window starts
 * 'ready' on the cached entries instead of 'idle', so the mount
 * auto-fetch skips; the 60 s interval and manual refresh still run.
 * The stamp is set only when a fetch settles with entries — a total
 * failure (throw) leaves the next mount free to retry.
 */
const PRICE_MOUNT_FETCH_FRESH_MS = 60_000;
const lastPriceFetchCompletedAtMs = new Map<string, number>();

function priceFetchCompletedRecently(key: string, nowMs: number): boolean {
  const at = lastPriceFetchCompletedAtMs.get(key);
  return at !== undefined && nowMs - at < PRICE_MOUNT_FETCH_FRESH_MS;
}

function notePriceFetchCompleted(key: string, nowMs: number): void {
  for (const [storedKey, at] of lastPriceFetchCompletedAtMs) {
    if (nowMs - at >= PRICE_MOUNT_FETCH_FRESH_MS) {
      lastPriceFetchCompletedAtMs.delete(storedKey);
    }
  }
  lastPriceFetchCompletedAtMs.set(key, nowMs);
}

/**
 * Test-only: clears the mount-fetch freshness stamps. Vitest module
 * state persists across tests in a file (and the price tests freeze
 * Date.now), so a fetch in one test would otherwise make every later
 * mount in the file start 'ready' instead of 'idle'.
 */
export function resetPriceMountFreshnessForTests(): void {
  lastPriceFetchCompletedAtMs.clear();
}

export function usePriceRefresh<E extends Record<string, PriceEntry>>(args: {
  initialEntries: () => E;
  networkEntries: () => E;
  fetchEntries: () => Promise<E>;
  saveCache: (entries: E) => void;
  sleep?: (ms: number) => Promise<void>;
  refreshKey?: string;
}): { state: PriceRefreshState<E>; refresh: () => void } {
  const implRef = useRef(args);
  implRef.current = args;
  const [state, setState] = useState<PriceRefreshState<E>>(() => {
    const entries = implRef.current.initialEntries();
    const key = implRef.current.refreshKey ?? 'native';
    const nowMs = Date.now();
    // Mount-fetch freshness guard (see above): a fetch for this feed
    // completed inside the window, so this mount starts settled on the
    // cached entries instead of re-firing the whole feed.
    if (priceFetchCompletedRecently(key, nowMs)) {
      return {
        status: 'ready',
        entries,
        lastFetchedAtMs: lastPriceFetchCompletedAtMs.get(key) ?? null,
        // A fetch for this feed settled inside the freshness window,
        // so the cached entries are a settled state, not a cold start.
        hasSettled: true,
      };
    }
    return { status: 'idle', entries, lastFetchedAtMs: null, hasSettled: false };
  });

  const inFlight = useRef(false);
  const mounted = useRef(true);
  const sleep = args.sleep;
  const refreshKey = args.refreshKey;

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const refresh = useCallback(() => {
    const impl = implRef.current;
    if (!mounted.current || state.status === 'loading' || inFlight.current) return;

    const network = impl.networkEntries();
    const networkError: PriceRefreshState<E> = {
      status: 'ready',
      entries: network,
      lastFetchedAtMs: null,
      // The fetch attempt has settled (failed): rows may now name an
      // expired quote as expired instead of still loading (G10).
      hasSettled: true,
    };

    if (typeof globalThis.fetch !== 'function') {
      // Lane E (G5): keep the last real update stamp — a fetch that
      // never ran must not blank "Prices updated HH:MM".
      setState((previous) => ({
        ...networkError,
        entries: mergePreservingFreshEntries(network, previous.entries),
        lastFetchedAtMs: previous.lastFetchedAtMs,
      }));
      return;
    }

    const wait = resolvePriceWait(sleep);

    inFlight.current = true;
    setState((previous) => ({ ...previous, status: 'loading' }));

    void (async () => {
      try {
        for (let attempt = 0; attempt < 3; attempt += 1) {
          if (!mounted.current) return;

          const entries = await impl.fetchEntries();
          if (!mounted.current) return;

          const values = Object.values(entries);
          const retryDelayMs = priceRetryDelayMs(values, attempt);
          if (retryDelayMs !== null) {
            await wait(retryDelayMs);
            continue;
          }

          // Lane D (price-loading fix, 2026-12-11): the "Prices
          // updated HH:MM" stamp advances only when this fetch
          // actually delivered at least one fresh quote. A settle
          // with zero fresh entries — a 429 after retries, every
          // fallback leg down — keeps the previous stamp (the last
          // time prices really updated), instead of claiming an
          // update that never happened. The displayed entries are
          // unchanged: the merge above still keeps the last-good
          // quotes.
          // Lane E (partial-fresh decision, 2026-12-11): the stamp
          // keeps the at-least-one-fresh rule — one real quote is a
          // real update — but the mount-fetch freshness guard arms
          // only when a MAJORITY of entries are fresh. One fresh
          // quote out of 95 must not suppress a remount retry for
          // the other 94 error/stale entries for 60 s; the 60 s
          // interval still retries either way.
          const freshCount = values.filter(
            (entry) => entry.status === 'fresh',
          ).length;
          const deliveredFresh = freshCount > 0;
          const majorityFresh = freshCount * 2 > values.length;
          setState((previous) => ({
            status: 'ready',
            hasSettled: true,
            entries: mergePreservingFreshEntries(entries, previous.entries),
            lastFetchedAtMs: deliveredFresh
              ? Date.now()
              : previous.lastFetchedAtMs,
          }));
          // Mount-fetch freshness guard (see above): this fetch
          // settled with a majority of fresh quotes, so a mount of
          // the same feed inside the window skips its own. A
          // minority-fresh settle leaves the next mount free to
          // retry the mostly-failed feed.
          if (majorityFresh) {
            notePriceFetchCompleted(impl.refreshKey ?? 'native', Date.now());
          }

          if (deliveredFresh) {
            try {
              impl.saveCache(entries);
            } catch {
              // Cache writes are best-effort.
            }
          }
          return;
        }
      } catch {
        if (mounted.current) {
          // Lane E (G5): a thrown fetch keeps the last real update
          // stamp and the last-good entries — it must not blank
          // "Prices updated HH:MM" after one good fetch.
          setState((previous) => ({
            ...networkError,
            entries: mergePreservingFreshEntries(network, previous.entries),
            lastFetchedAtMs: previous.lastFetchedAtMs,
          }));
        }
      } finally {
        inFlight.current = false;
      }
    })();
  }, [state.status, sleep, refreshKey]);

  return { state, refresh };
}

export function usePrices(
  options?: { sleep?: (ms: number) => Promise<void> },
): { state: PricesState; refresh: () => void } {
  // Round 2, item 6: the price feed is public market data for the native
  // asset, so it loads in devnet mode too — a testnet BTC balance is
  // still priced per BTC, and the rows show that per-unit price. What
  // stays off in devnet is the FIAT VALUATION of test balances: the
  // dashboard hero totals against idle entries, and the asset rows show
  // the per-unit price instead of a fiat value (see dashboard.tsx and
  // asset-rows.tsx). Test tokens are valueless, so no dollar value is
  // ever computed from a devnet balance.
  const rest = usePriceRefresh<PriceMap>({
    initialEntries: () => {
      try {
        return loadCachedPrices(Date.now()) ?? idlePriceEntries();
      } catch {
        return idlePriceEntries();
      }
    },
    networkEntries: () => {
      const entries: PriceMap = { ...idlePriceEntries() };
      for (const chain of Object.keys(entries) as Array<keyof PriceMap>) {
        entries[chain] = { status: 'error', reason: 'network' };
      }
      return entries;
    },
    fetchEntries: async () => {
      // Lane C: CoinGecko first, then the keyless fallbacks
      // (price-fallbacks.ts) for every chain whose quote is
      // not fresh — a 429, an error, or an expired quote such
      // as Fantom's. A chain no fallback prices keeps its
      // CoinGecko entry, so the retry/backoff below still sees
      // the real all-error state when nothing resolved.
      const cgEntries = await fetchPrices(globalThis.fetch, Date.now());
      return applyPriceFallbacks(globalThis.fetch, cgEntries, Date.now());
    },
    saveCache: (entries) => {
      saveCachedPrices(entries, Date.now());
    },
    sleep: options?.sleep,
  });
  // Batch 5a: streamed ticks overlay the REST state when
  // VITE_PRICE_FEED_STREAM enables them; explicit off returns
  // the REST state by reference and opens no socket. Every screen
  // reading usePrices gets the stream through this one seam.
  const state = useStreamedNativePrices(rest.state, PRICE_IDS);
  return { state, refresh: rest.refresh };
}
