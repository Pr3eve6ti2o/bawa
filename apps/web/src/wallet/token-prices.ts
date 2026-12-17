/**
 * Token prices (token discovery).
 *
 * prices.ts is chain-keyed (PriceMap); token prices need a parallel
 * token-keyed map keyed by tokenKey (`${chain}:${contract}`). Same
 * keyless budget shape, same 10-minute freshness, same 429/backoff
 * shape — one batched /simple/price call per refresh for the default
 * 23 tokens. User-added tokens resolve their CoinGecko id once at add
 * time (token-balances resolveTokenCoingeckoId) and join the batch.
 *
 * Tokens CoinGecko does NOT list are priced by the fallback in
 * dex-prices.ts instead (README showcase + Add Token, item D):
 * DexScreener for EVM/Solana/TRON tokens, TonAPI rates for TON
 * Jettons. Lane B (2026-11-24): the same legs now back up the
 * CoinGecko-LISTED tokens too — before this, a blocked CoinGecko
 * took down all 23 default token prices while the natives fell
 * back; a listed token whose CoinGecko quote is not fresh is
 * priced from DexScreener / TonAPI instead (see fetchTokenPrices).
 * Token-feed follow-up (2026-12-08): DefiLlama backs the listed
 * tokens too — one batched coins.llama.fi/prices/current call for
 * the ids still unpriced after the DexScreener / TonAPI legs, the
 * same 0.9 confidence floor as the native leg, only fresh quotes
 * replace the CoinGecko entry. Before this, a blocked CoinGecko
 * left every token on a chain DexScreener does not index
 * (ZetaChain, Gnosis, Aurora) with no price at all. Verified live
 * 2026-12-08: all twelve default-token ids answer with confidence
 * 0.95+ and within 0.25% of CoinGecko the same minute. A token no
 * source prices stays "Price unavailable" — the feed never invents
 * a price. The row label shows the quote's real source (see
 * asset-rows / asset-detail), never a hardcoded provider.
 */
import { useRef } from 'react';
import { isPlainObject, ownValue } from './guards';
import {
  PRICE_ATTRIBUTION_TEXT,
  fetchCoingeckoSimplePrices,
  fetchJsonWithTimeout,
  fiatValueForPricedBalance,
  isCacheableQuote,
  isFreshQuote,
  isValidUsdPriceString,
  parseCoingeckoPriceEntry,
  usePriceRefresh,
  writePriceCache,
  type FiatValueResult,
  type PriceEntry,
  type PriceQuote,
  type PriceSource,
} from './prices';
import {
  DEFILLAMA_BASE_URL,
  DEFILLAMA_MIN_CONFIDENCE,
} from './price-fallbacks';
import { buildFreshQuote, validUsdPrice } from './price-helpers';
import {
  DEXSCREENER_CHAIN_FOR_CHAIN,
  fetchDexScreenerPrices,
  fetchTonJettonPrices,
} from './dex-prices';
import type { BalanceState } from './balance-state';
import { SUPPORTED_CHAINS } from './chains';
import { DEFAULT_TOKENS, tokenKey, type TokenRecord } from './tokens';

export { PRICE_ATTRIBUTION_TEXT };

export type TokenPriceMap = Record<string, PriceEntry>;

export type TokenPriceEntry = PriceEntry;

export const TOKEN_PRICE_IDS: Record<string, string> = Object.fromEntries(
  DEFAULT_TOKENS.map((token) => [
    tokenKey(token.chain, token.contract),
    token.coingeckoId as string,
  ]),
);

// Iteration 54: token identity keys changed; v2 entries are abandoned.
export const TOKEN_PRICE_CACHE_KEY = 'bawa:token-prices-cache:v3';

export function tokenPriceEntries(keys: readonly string[]): TokenPriceMap {
  const entries: TokenPriceMap = {};
  for (const key of keys) {
    entries[key] = { status: 'unavailable', reason: 'missing' };
  }
  return entries;
}

/**
 * One price request per token. CoinGecko first (a token with an id is
 * priced there and never reaches the fallback); without an id, the
 * DexScreener chain map decides (EVM/Solana/TRON), then TonAPI for
 * TON Jettons. A token on a chain no fallback covers (Gnosis, Aurora
 * — DexScreener does not index them) gets no request and stays
 * "Price unavailable" (see tokenPriceEntries / fiatValueForTokenBalance).
 */
export type TokenPriceRequest =
  | { kind: 'coingecko'; key: string; coingeckoId: string }
  | { kind: 'dexscreener'; key: string; chain: TokenRecord['chain']; contract: string }
  | { kind: 'tonapi'; key: string; contract: string };

export function tokenPriceRequests(tokens: readonly TokenRecord[]): TokenPriceRequest[] {
  const requests: TokenPriceRequest[] = [];
  for (const token of tokens) {
    const key = tokenKey(token.chain, token.contract);
    const coingeckoId =
      token.coingeckoId ?? TOKEN_PRICE_IDS[key];
    if (typeof coingeckoId === 'string' && coingeckoId !== '') {
      requests.push({ kind: 'coingecko', key, coingeckoId });
    } else if (DEXSCREENER_CHAIN_FOR_CHAIN[token.chain] !== undefined) {
      requests.push({ kind: 'dexscreener', key, chain: token.chain, contract: token.contract });
    } else if (token.chain === 'ton') {
      requests.push({ kind: 'tonapi', key, contract: token.contract });
    }
  }
  return requests;
}

/** The provider id a request is priced by (CoinGecko id, or the contract for the fallback). */
function tokenPriceRequestKey(request: TokenPriceRequest): string {
  return request.kind === 'coingecko'
    ? `${request.key}=coingecko:${request.coingeckoId}`
    : `${request.key}=${request.kind}:${request.contract}`;
}

function parseToken(
  root: Record<string, unknown> | null,
  request: Extract<TokenPriceRequest, { kind: 'coingecko' }>,
  token: TokenRecord | undefined,
  nowMs: number,
): PriceEntry {
  if (root === null) {
    return { status: 'error', reason: 'provider' };
  }
  return parseCoingeckoPriceEntry(ownValue(root, request.coingeckoId), {
    chain: (token?.chain ?? 'eth') as PriceQuote['chain'],
    assetId: token?.contract ?? request.key,
    providerAssetId: request.coingeckoId,
  }, nowMs);
}

export function parseTokenPriceResponse(
  payload: unknown,
  requests: TokenPriceRequest[],
  nowMs: number,
  tokens?: readonly TokenRecord[],
): TokenPriceMap {
  const root = isPlainObject(payload) ? payload : null;
  const entries: TokenPriceMap = {};
  for (const request of requests) {
    // Only CoinGecko requests are priced from this payload; fallback
    // requests are priced by fetchDexScreenerPrices / fetchTonJettonPrices.
    if (request.kind !== 'coingecko') continue;
    const token = tokens?.find(
      (candidate) => tokenKey(candidate.chain, candidate.contract) === request.key,
    );
    entries[request.key] = parseToken(root, request, token, nowMs);
  }
  return entries;
}

/**
 * One batched CoinGecko /simple/price call for the CoinGecko requests.
 * Unchanged behaviour: a single call carrying every distinct id, 429 /
 * provider / network errors reported per token. Only called when at
 * least one request is a CoinGecko request.
 */
async function fetchCoingeckoTokenPrices(
  fetchFn: typeof fetch,
  requests: Extract<TokenPriceRequest, { kind: 'coingecko' }>[],
  nowMs: number,
  tokens?: readonly TokenRecord[],
): Promise<TokenPriceMap> {
  const allError = (entry: Extract<PriceEntry, { status: 'error' }>): TokenPriceMap =>
    Object.fromEntries(requests.map((request) => [request.key, { ...entry }]));

  return fetchCoingeckoSimplePrices(
    fetchFn,
    [...new Set(requests.map((request) => request.coingeckoId))].join(','),
    allError,
    (payload) => parseTokenPriceResponse(payload, requests, nowMs, tokens),
  );
}

/**
 * Parse a DefiLlama /prices/current payload into per-token entries.
 * Shape: { coins: { 'coingecko:<id>': { price, timestamp,
 * confidence, symbol } } } — the same shape as the native leg
 * (parseDefiLlamaResponse in price-fallbacks.ts), keyed by token
 * instead of chain. A coin the payload does not carry is
 * unavailable (missing); a non-positive or non-finite price is
 * invalid-price; a price whose confidence is present and below
 * DEFILLAMA_MIN_CONFIDENCE is thin-liquidity — the price exists
 * but DefiLlama does not trust it, so it must never set the price
 * a row or the total shows. A malformed payload is a provider
 * error for every requested token. Like every other fallback, the
 * quote is stamped at fetch time and expires on the same
 * 10-minute rule.
 */
export function parseDefiLlamaTokenResponse(
  payload: unknown,
  requests: Extract<TokenPriceRequest, { kind: 'coingecko' }>[],
  nowMs: number,
  tokens?: readonly TokenRecord[],
): TokenPriceMap {
  const coins = isPlainObject(payload) ? ownValue(payload, 'coins') : undefined;
  const entries: TokenPriceMap = {};
  for (const request of requests) {
    const token = tokens?.find(
      (candidate) => tokenKey(candidate.chain, candidate.contract) === request.key,
    );
    if (!isPlainObject(coins)) {
      entries[request.key] = { status: 'error', reason: 'provider' };
      continue;
    }
    const coin = ownValue(coins, `coingecko:${request.coingeckoId}`);
    if (!isPlainObject(coin)) {
      entries[request.key] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const price = validUsdPrice(ownValue(coin, 'price'));
    if (price === null) {
      entries[request.key] = { status: 'unavailable', reason: 'invalid-price' };
      continue;
    }
    const confidence = ownValue(coin, 'confidence');
    if (
      typeof confidence === 'number' &&
      Number.isFinite(confidence) &&
      confidence < DEFILLAMA_MIN_CONFIDENCE
    ) {
      entries[request.key] = { status: 'unavailable', reason: 'thin-liquidity' };
      continue;
    }
    entries[request.key] = buildFreshQuote(
      (token?.chain ?? 'eth') as PriceQuote['chain'],
      token?.contract ?? request.key,
      request.coingeckoId,
      price,
      'DefiLlama',
      nowMs,
    );
  }
  return entries;
}

/**
 * One batched DefiLlama /prices/current call for the CoinGecko
 * requests. Same shape as fetchCoingeckoTokenPrices: a failed
 * fetch maps to per-token error entries (a 429 is rate-limited
 * with Retry-After honoured), a good payload parses per token.
 * Keyless, CORS `access-control-allow-origin: *`, and the origin
 * is pinned in CSP connect-src (see the native leg).
 */
export async function fetchDefiLlamaTokenPrices(
  fetchFn: typeof fetch,
  requests: Extract<TokenPriceRequest, { kind: 'coingecko' }>[],
  nowMs: number,
  tokens?: readonly TokenRecord[],
): Promise<TokenPriceMap> {
  const allError = (entry: Extract<PriceEntry, { status: 'error' }>): TokenPriceMap =>
    Object.fromEntries(requests.map((request) => [request.key, { ...entry }]));
  if (requests.length === 0) return {};
  const keys = [...new Set(requests.map((request) => request.coingeckoId))];
  const result = await fetchJsonWithTimeout(
    fetchFn,
    `${DEFILLAMA_BASE_URL}/prices/current/${keys.map((id) => `coingecko:${id}`).join(',')}`,
  );
  if (result.status === 'error') {
    return allError(result.error);
  }
  return parseDefiLlamaTokenResponse(result.payload, requests, nowMs, tokens);
}

/**
 * Prices every requested token: CoinGecko for listed tokens, DexScreener
 * for unlisted EVM/Solana/TRON tokens, TonAPI rates for unlisted TON
 * Jettons — the three fetches run in parallel and merge by tokenKey.
 * A source that fails reports errors only for its own tokens; the other
 * sources' quotes are unaffected. Lane B: a listed token whose
 * CoinGecko quote is not fresh then falls back to the same
 * DexScreener / TonAPI legs (only fresh fallback quotes replace the
 * CoinGecko entry); Gnosis and Aurora tokens have no DexScreener leg
 * (no pairs indexed live) and keep their honest CoinGecko state.
 */
export async function fetchTokenPrices(
  fetchFn: typeof fetch,
  requests: TokenPriceRequest[],
  nowMs?: number,
  tokens?: readonly TokenRecord[],
): Promise<TokenPriceMap> {
  const resolvedNowMs = nowMs ?? Date.now();
  if (requests.length === 0) return {};

  const coingecko = requests.filter(
    (request): request is Extract<TokenPriceRequest, { kind: 'coingecko' }> =>
      request.kind === 'coingecko',
  );
  const dex = requests.filter(
    (request): request is Extract<TokenPriceRequest, { kind: 'dexscreener' }> =>
      request.kind === 'dexscreener',
  );
  const ton = requests.filter(
    (request): request is Extract<TokenPriceRequest, { kind: 'tonapi' }> =>
      request.kind === 'tonapi',
  );

  const [coingeckoEntries, dexEntries, tonEntries] = await Promise.all([
    coingecko.length > 0
      ? fetchCoingeckoTokenPrices(fetchFn, coingecko, resolvedNowMs, tokens)
      : Promise.resolve({} as TokenPriceMap),
    dex.length > 0
      ? fetchDexScreenerPrices(fetchFn, dex, resolvedNowMs)
      : Promise.resolve({} as TokenPriceMap),
    ton.length > 0
      ? fetchTonJettonPrices(fetchFn, ton, resolvedNowMs)
      : Promise.resolve({} as TokenPriceMap),
  ]);
  const merged: TokenPriceMap = { ...coingeckoEntries, ...dexEntries, ...tonEntries };

  // Lane B (2026-11-24): back up the CoinGecko-listed tokens from
  // DexScreener / TonAPI when their CoinGecko quote is not fresh —
  // a blocked CoinGecko used to take down all 23 default token
  // prices while the natives fell back. Only a fresh fallback quote
  // replaces the CoinGecko entry; a token no fallback prices keeps
  // its honest CoinGecko error / unavailable state. Needs the token
  // records to resolve chain + contract, so a call without them
  // (unit tests) simply skips this leg.
  const staleListed = coingecko.filter(
    (request) => merged[request.key]?.status !== 'fresh',
  );
  if (staleListed.length > 0 && tokens !== undefined) {
    const dexFallback: Array<{
      key: string;
      chain: TokenRecord['chain'];
      contract: string;
    }> = [];
    const tonFallback: Array<{ key: string; contract: string }> = [];
    for (const request of staleListed) {
      const token = tokens.find(
        (candidate) =>
          tokenKey(candidate.chain, candidate.contract) === request.key,
      );
      if (token === undefined) continue;
      if (token.chain === 'ton') {
        tonFallback.push({ key: request.key, contract: token.contract });
      } else if (DEXSCREENER_CHAIN_FOR_CHAIN[token.chain] !== undefined) {
        dexFallback.push({
          key: request.key,
          chain: token.chain,
          contract: token.contract,
        });
      }
    }
    const [dexFallbackEntries, tonFallbackEntries] = await Promise.all([
      dexFallback.length > 0
        ? fetchDexScreenerPrices(fetchFn, dexFallback, resolvedNowMs)
        : Promise.resolve({} as TokenPriceMap),
      tonFallback.length > 0
        ? fetchTonJettonPrices(fetchFn, tonFallback, resolvedNowMs)
        : Promise.resolve({} as TokenPriceMap),
    ]);
    for (const entries of [dexFallbackEntries, tonFallbackEntries]) {
      for (const [key, value] of Object.entries(entries)) {
        if (value?.status === 'fresh') merged[key] = value;
      }
    }
  }

  // Token-feed follow-up (2026-12-08): DefiLlama backs the listed
  // tokens too — a CoinGecko 429 used to leave every token on a
  // chain DexScreener does not index (ZetaChain, Gnosis, Aurora)
  // with no price at all, and a thin DexScreener pair left the
  // rest unpriced. Only a fresh DefiLlama quote replaces the
  // CoinGecko entry; a token DefiLlama does not price keeps its
  // honest CoinGecko error / unavailable state. Needs the token
  // records to resolve chain + contract, so a call without them
  // (unit tests) simply skips this leg, like the Lane B leg above.
  if (tokens !== undefined) {
    const stillStale = coingecko.filter(
      (request) => merged[request.key]?.status !== 'fresh',
    );
    if (stillStale.length > 0) {
      const llamaEntries = await fetchDefiLlamaTokenPrices(
        fetchFn,
        stillStale,
        resolvedNowMs,
        tokens,
      );
      for (const [key, value] of Object.entries(llamaEntries)) {
        if (value?.status === 'fresh') merged[key] = value;
      }
    }
  }
  return merged;
}

/**
 * Fiat value of a token balance, mirroring fiatValueForBalance in prices.ts.
 * Implemented by the shared fiatValueForPricedBalance — same balance,
 * entry and freshness rules, decimals from the token record.
 */
export function fiatValueForTokenBalance(
  balance: BalanceState,
  decimals: number,
  entry: PriceEntry | undefined,
  nowMs: number,
): FiatValueResult {
  return fiatValueForPricedBalance(balance, decimals, entry, nowMs);
}

type TokenPriceCacheStore = {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
};

export function saveCachedTokenPrices(
  entries: TokenPriceMap,
  nowMs: number,
  tokens?: readonly TokenRecord[],
  store?: TokenPriceCacheStore,
): void {
  try {
    const quotes: Array<{
      tokenKey: string;
      chain: string;
      contract: string;
      providerAssetId: string;
      source: PriceSource;
      usdPrice: string;
      providerUpdatedAtMs: number;
      fetchedAtMs: number;
      change24hPct?: number;
    }> = [];
    for (const [key, entry] of Object.entries(entries)) {
      if (entry?.status !== 'fresh') continue;
      const quote = entry.quote;
      if (!isCacheableQuote(quote, nowMs)) {
        continue;
      }
      const token = tokens?.find(
        (candidate) => tokenKey(candidate.chain, candidate.contract) === key,
      );
      quotes.push({
        tokenKey: key,
        chain: String(quote.chain),
        contract: token?.contract ?? quote.assetId,
        providerAssetId: quote.providerAssetId,
        source: quote.source,
        usdPrice: quote.usdPrice,
        providerUpdatedAtMs: quote.providerUpdatedAtMs,
        fetchedAtMs: quote.fetchedAtMs,
        // P0-A: the 24 h movement rides with the quote (see
        // saveCachedPrices) — a cold start on a rate-limited feed
        // still shows the last known movement with its stale marker.
        ...(typeof quote.change24hPct === 'number'
          ? { change24hPct: quote.change24hPct }
          : {}),
      });
    }
    writePriceCache(store, TOKEN_PRICE_CACHE_KEY, 3, quotes);
  } catch {
    // Cache persistence is best-effort, including access to localStorage.
  }
}

export function loadCachedTokenPrices(
  nowMs: number,
  keys: readonly string[],
  store?: TokenPriceCacheStore,
): TokenPriceMap | null {
  try {
    const cacheStore = store ?? globalThis.localStorage;
    if (!cacheStore) return null;
    const serialized = cacheStore.getItem(TOKEN_PRICE_CACHE_KEY);
    if (serialized === null) return null;
    const parsed: unknown = JSON.parse(serialized);
    if (!isPlainObject(parsed)) return null;
    if (parsed.version !== 3 || !Array.isArray(parsed.quotes)) return null;
    const entries = tokenPriceEntries(keys);
    let hasUsableRecord = false;
    // Iter46: bound the walk like the native price cache.
    for (const value of (parsed.quotes as unknown[]).slice(0, 10_000)) {
      if (!isPlainObject(value)) continue;
      const {
        tokenKey: key,
        chain,
        contract,
        providerAssetId,
        source,
        usdPrice,
        providerUpdatedAtMs,
        fetchedAtMs,
      } = value;
      if (
        typeof key !== 'string' ||
        !keys.includes(key) ||
        typeof chain !== 'string' ||
        // Lane B C10: a cached record for an unknown chain is skipped,
        // like the native loader (prices.ts loadCachedPrices) skips a
        // chain outside its price-id map — a forged or stale record
        // must not mint a price row for a chain Bawa does not know.
        !(SUPPORTED_CHAINS as readonly string[]).includes(chain) ||
        typeof contract !== 'string' ||
        contract === '' ||
        contract.length > 256 ||
        typeof providerAssetId !== 'string' ||
        providerAssetId === '' ||
        providerAssetId.length > 128 ||
        (source !== 'CoinGecko' && source !== 'DexScreener' && source !== 'TonAPI' && source !== 'DefiLlama') ||
        typeof usdPrice !== 'string' ||
        !isValidUsdPriceString(usdPrice) ||
        typeof providerUpdatedAtMs !== 'number' ||
        !Number.isFinite(providerUpdatedAtMs) ||
        providerUpdatedAtMs <= 0 ||
        providerUpdatedAtMs > nowMs + 24 * 60 * 60 * 1000 ||
        typeof fetchedAtMs !== 'number' ||
        !Number.isFinite(fetchedAtMs) ||
        fetchedAtMs <= 0 ||
        fetchedAtMs > nowMs + 24 * 60 * 60 * 1000
      ) {
        continue;
      }
      const quote: PriceQuote = {
        chain: chain as PriceQuote['chain'],
        assetId: contract,
        providerAssetId,
        usdPrice,
        providerUpdatedAtMs,
        fetchedAtMs,
        source: source as PriceSource,
        // P0-A: restore the cached 24 h movement when the record
        // carries a finite one (see saveCachedTokenPrices).
        ...(typeof value['change24hPct'] === 'number' &&
        Number.isFinite(value['change24hPct']) &&
        (value['change24hPct'] as number) >= -100 &&
        (value['change24hPct'] as number) <= 1_000_000
          ? { change24hPct: value['change24hPct'] as number }
          : {}),
      };
      entries[key] = isFreshQuote(quote, nowMs)
        ? { status: 'fresh', quote }
        : { status: 'expired', quote };
      hasUsableRecord = true;
    }
    return hasUsableRecord ? entries : null;
  } catch {
    return null;
  }
}

type TokenPricesState = {
  status: 'idle' | 'loading' | 'ready';
  entries: TokenPriceMap;
  lastFetchedAtMs: number | null;
  /** G10: see PricesState.hasSettled in prices.ts. */
  hasSettled: boolean;
};

/**
 * Token price hook, mirroring usePrices: idle → loading → ready, up to
 * 3 attempts on rate-limit/network/timeout with the same backoff, last
 * settled entries kept while refetching. The token list is an argument
 * so user-added tokens join the batch; the hook refetches when the set
 * of requested ids changes.
 */

export function useTokenPrices(
  tokens: readonly TokenRecord[],
  options?: { sleep?: (ms: number) => Promise<void> },
): { state: TokenPricesState; refresh: () => void } {
  // Round 2, item 6: same as usePrices — token prices are public market
  // data, so they load in devnet mode too and the token rows show their
  // per-unit price. In devnet mode token balances stay unavailable
  // ('devnet-no-tokens'), so no fiat value is ever computed from a
  // devnet token balance; the hero total never sees token prices either
  // (see dashboard.tsx).
  const requests = tokenPriceRequests(tokens);
  const requestKey = requests.map((r) => tokenPriceRequestKey(r)).sort().join('|');
  const requestsRef = useRef(requests);
  requestsRef.current = requests;
  const tokensRef = useRef(tokens);
  tokensRef.current = tokens;
  return usePriceRefresh<TokenPriceMap>({
    initialEntries: () => {
      const keys = requests.map((r) => r.key);
      try {
        return loadCachedTokenPrices(Date.now(), keys) ?? tokenPriceEntries(keys);
      } catch {
        return tokenPriceEntries(keys);
      }
    },
    networkEntries: () => {
      const currentRequests = requestsRef.current;
      const keys = currentRequests.map((r) => r.key);
      const entries = tokenPriceEntries(keys);
      for (const key of keys) {
        entries[key] = { status: 'error', reason: 'network' };
      }
      return entries;
    },
    fetchEntries: () =>
      fetchTokenPrices(globalThis.fetch, requestsRef.current, Date.now(), tokensRef.current),
    saveCache: (entries) => {
      saveCachedTokenPrices(entries, Date.now(), tokensRef.current);
    },
    sleep: options?.sleep,
    refreshKey: requestKey,
  });
}
