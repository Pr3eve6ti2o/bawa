// Remote ticker/name search (token gaps, item 2; Lane 1).
//
// Resolves a ticker or name through CoinGecko's keyless public API:
// /search for candidate coins, then /coins/{id} for each hit's
// contract addresses per platform (detail_platforms, which carries
// decimal_place). Only platforms this wallet supports are kept — the
// canonical map in wallet/tokens.ts (all 95 chains: 66 EVM platforms
// + Solana + TRON + TON; Bob has no CoinGecko platform); a
// platform without known decimals is skipped rather than invented.
// A query that resolves to nothing returns not-found honestly.
//
// Lane 1: every candidate here is CoinGecko-confirmed — the contract
// came from CoinGecko's own detail_platforms for that exact coin —
// so every remote candidate is VERIFIED by the isVerifiedToken rule
// (coingeckoId set, see wallet/tokens.ts). Detail fetches run
// exact-symbol first, then exact-name, then search order, so a
// rate limit that bites mid-way still leaves the coin the user asked
// for. And a detail fetch that fails (429 / 5xx / network) is an
// ERROR, never not-found: the search found coins but their details
// could not be read, and saying "no token found" for a real token is
// a false negative. Not-found is returned only when the search finds
// no coins at all, or when every detail fetch succeeds yet yields
// nothing usable (no supported platform, no decimals).
//
// The local half — matching against the in-repo registry — is
// resolveTokenByTickerOrName in tokens.ts. The Add Token dialog tries
// the local registry first, then this remote search.
//
// Add Token §5.3: a pasted contract address resolves to its chain(s)
// through DexScreener's keyless search (searchTokensByContractAddress
// below) — the same pinned origin as the price fallback, no new
// source, no new key. A DexScreener match is never a verified mark
// (a pair exists for scam tokens too) and carries no decimals; both
// are settled by the on-chain verification when the token is
// previewed.
import type { ChainId } from './chains';
import { cleanDisplayText, isRecord, readBoundedBodyJson } from './guards';
import { COINGECKO_PLATFORM_FOR_CHAIN, type TokenIconSource } from './tokens';
import { contractIdentity } from './identity';
import {
  DEXSCREENER_BASE_URL,
  DEXSCREENER_CHAIN_FOR_CHAIN,
} from './dex-prices';

/** CoinGecko timeout, same 10 s as prices.ts fetchJsonWithTimeout. */
const TOKEN_SEARCH_TIMEOUT_MS = 10_000;

/**
 * Fetch and read the JSON body under deadlines that always
 * settle: the AbortSignal cancels a real fetch, and the race
 * rejects even if the transport ignores the signal (a hung
 * lookup must never hang Add Token — Lane B L16). Iteration
 * 36: the deadline used to stop at headers, so a stalled
 * body never settled underneath Add Token's 45 s UI race.
 * Headers and body each get the 10 s budget; search/detail
 * payloads are small, unlike token lists.
 */
async function fetchJsonWithTimeout(
  fetchFn: typeof fetch,
  url: string,
  init: RequestInit,
  // Deep Audit 4 (D-N2): the abort used to name CoinGecko for every
  // fetch — a DexScreener timeout reported itself as a CoinGecko one.
  // The label names the feed that actually stalled; the wording keeps
  // 'timed out', which searchFailureMessage maps to the D-F7 message.
  source: 'CoinGecko' | 'DexScreener' = 'CoinGecko',
): Promise<{ response: Response; payload: unknown }> {
  const controller = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  const deadline = (): Promise<never> =>
    new Promise<never>((_resolve, reject) => {
      timer = setTimeout(() => {
        controller.abort();
        reject(
          new Error(`${source} search timed out — try again in a moment.`),
        );
      }, TOKEN_SEARCH_TIMEOUT_MS);
    });
  try {
    const response = await Promise.race([
      fetchFn(url, { ...init, signal: controller.signal }),
      deadline(),
    ]);
    clearTimeout(timer);
    // Callers name HTTP errors from the status alone; only a
    // successful body is read, and a parse failure propagates
    // as the callers' existing error, never a false not-found.
    // Iter50: search/detail payloads are small; cap the body
    // read inside the same deadline race.
    const payload: unknown = response.ok
      ? await Promise.race([
          readBoundedBodyJson(response, 2_000_000),
          deadline(),
        ])
      : null;
    return { response, payload };
  } finally {
    clearTimeout(timer);
  }
}

export interface TokenSearchCandidate {
  chain: ChainId;
  contract: string;
  name: string;
  symbol: string;
  /** Decimals when the source knows them (CoinGecko detail_platforms);
   * null for a DexScreener contract match — a pair carries no
   * decimals, and they are read on-chain when the token is previewed,
   * never guessed. */
  decimals: number | null;
  coingeckoId: string;
  /** Lane 1: true for every remote candidate — its contract was
   * confirmed by CoinGecko for this exact coin (see the header). */
  verified: boolean;
  /** Lane A: the CoinGecko token image (image.small), when the
   * detail response carries one — the candidate's icon, shown in
   * the search results instead of the link mark. */
  iconUrl?: string | null;
  /** Lane A: which source the icon came from. */
  iconSource?: TokenIconSource | null;
}

type TokenSearchResult =
  | {
      status: 'found';
      candidates: TokenSearchCandidate[];
      /** Iter64: the contract lookup caps its chains; the
          count must not read as the whole total. */
      truncated?: boolean;
    }
  | { status: 'not-found' }
  | { status: 'error'; reason: string };

/**
 * CoinGecko platform id -> wallet chain (inverse of the canonical
 * map in wallet/tokens.ts — the single source of truth, so a new
 * chain's platform is added once and search, Add Token and the
 * contract lookup all see it). Bob (60808) has no CoinGecko
 * platform, so it never appears here.
 */
const CHAIN_FOR_PLATFORM: Partial<Record<string, ChainId>> = Object.fromEntries(
  Object.entries(COINGECKO_PLATFORM_FOR_CHAIN).map(([chain, platform]) => [
    platform as string,
    chain as ChainId,
  ]),
);

/** At most this many search hits get a detail fetch (bounds the calls). */
const MAX_DETAIL_FETCHES = 3;


export async function searchTokensByNameOrTicker(
  query: string,
  fetchFn: typeof fetch,
): Promise<TokenSearchResult> {
  const needle = query.trim();
  // Iter48: bound the query and every provider field below
  // to real token shapes before walks, sorts or rendering.
  if (needle === '' || needle.length > 256) return { status: 'not-found' };
  let searchJson: unknown;
  try {
    const { response, payload } = await fetchJsonWithTimeout(
      fetchFn,
      `https://api.coingecko.com/api/v3/search?query=${encodeURIComponent(needle)}`,
      { headers: { Accept: 'application/json' } },
    );
    if (!response.ok) {
      return {
        status: 'error',
        reason:
          response.status === 429
            ? 'CoinGecko is rate-limiting searches right now — try again in a minute, or add the token by contract address.'
            : `CoinGecko search failed: HTTP ${response.status}`,
      };
    }
    searchJson = payload;
  } catch (error: unknown) {
    return {
      status: 'error',
      reason: error instanceof Error ? error.message : 'CoinGecko search failed.',
    };
  }
  const coins = isRecord(searchJson) && Array.isArray(searchJson['coins'])
    ? searchJson['coins'].slice(0, 1_000)
    : [];
  if (coins.length === 0) return { status: 'not-found' };

  // Lane 1: detail fetches run exact-symbol first, then exact-name,
  // then search order — the coin the user asked for is fetched first,
  // so a rate limit that bites mid-way still leaves its candidates.
  const lowerNeedle = needle.toLowerCase();
  const coinRank = (coin: unknown): number => {
    if (!isRecord(coin)) return 2;
    if (
      typeof coin['symbol'] === 'string' &&
      coin['symbol'].length <= 64 &&
      coin['symbol'].toLowerCase() === lowerNeedle
    ) {
      return 0;
    }
    if (
      typeof coin['name'] === 'string' &&
      coin['name'].length <= 256 &&
      coin['name'].toLowerCase() === lowerNeedle
    ) {
      return 1;
    }
    return 2;
  };
  const ordered = coins
    .map((coin, index) => ({ coin, index }))
    .sort((a, b) => coinRank(a.coin) - coinRank(b.coin) || a.index - b.index)
    .map(({ coin }) => coin);

  const candidates: TokenSearchCandidate[] = [];
  const seen = new Set<string>();
  // Lane 1: a detail fetch that fails is not "no token" (see the
  // header). Only a clean run that yields nothing usable is not-found.
  let detailFailed = false;
  let detailRateLimited = false;
  // Deep Audit 4 (D-N3): the loop used to swallow every detail error,
  // so a timeout surfaced as the generic "Please try again later."
  // Keep the underlying cause — a timeout maps to the D-F7 message.
  let detailTimedOut = false;
  for (const coin of ordered.slice(0, MAX_DETAIL_FETCHES)) {
    if (!isRecord(coin) || typeof coin['id'] !== 'string') continue;
    const id = coin['id'];
    if (id === '' || id.length > 128) continue;
    let detail: unknown;
    try {
      const { response, payload } = await fetchJsonWithTimeout(
        fetchFn,
        `https://api.coingecko.com/api/v3/coins/${encodeURIComponent(id)}?localization=false&tickers=false&market_data=false&community_data=false&developer_data=false&sparkline=false`,
        { headers: { Accept: 'application/json' } },
      );
      if (!response.ok) {
        detailFailed = true;
        if (response.status === 429) detailRateLimited = true;
        continue;
      }
      detail = payload;
    } catch (error: unknown) {
      detailFailed = true;
      if (
        error instanceof Error &&
        error.message.toLowerCase().includes('timed out')
      ) {
        detailTimedOut = true;
      }
      continue;
    }
    if (!isRecord(detail)) continue;
    const platforms = detail['detail_platforms'];
    if (!isRecord(platforms) || Object.keys(platforms).length > 500) continue;
    const name =
      typeof detail['name'] === 'string' && detail['name'].length <= 256
        ? cleanDisplayText(detail['name'], 120)
        : '';
    const symbol = cleanDisplayText(
      typeof coin['symbol'] === 'string' &&
      coin['symbol'] !== '' &&
      coin['symbol'].length <= 64
        ? coin['symbol'].toUpperCase()
        : typeof detail['symbol'] === 'string' &&
            detail['symbol'].length <= 64
          ? detail['symbol'].toUpperCase()
          : '',
      32,
    ).replace(/\s+/g, '');
    if (name === '' || symbol === '') continue;
    // Lane A: the CoinGecko token image, when the detail carries
    // one — the search candidate's icon (source: CoinGecko).
    const image = isRecord(detail['image']) ? detail['image']['small'] : undefined;
    const iconUrl =
      typeof image === 'string' && image !== '' && image.length <= 2_048
        ? image
        : null;
    for (const [platform, info] of Object.entries(platforms)) {
      const chain = CHAIN_FOR_PLATFORM[platform];
      if (chain === undefined) continue;
      if (!isRecord(info)) continue;
      const contract = info['contract_address'];
      const decimals = info['decimal_place'];
      // Decimals unknown -> skip the platform; never invent them.
      if (
        typeof contract !== 'string' ||
        contract === '' ||
        contract.length > 256
      ) continue;
      if (
        typeof decimals !== 'number' ||
        !Number.isInteger(decimals) ||
        decimals < 0 ||
        decimals > 36
      ) continue;
      const key = `${chain}:${contractIdentity(chain, contract)}`;
      if (seen.has(key)) continue;
      seen.add(key);
      // Lane 1: CoinGecko-confirmed contract — verified (see header).
      candidates.push({ chain, contract, name, symbol, decimals, coingeckoId: id, verified: true, iconUrl, iconSource: iconUrl === null ? null : 'coingecko' });
    }
  }
  if (candidates.length === 0) {
    if (detailFailed) {
      return {
        status: 'error',
        // Deep Audit 4 (D-N3): the reason names the cause — a timeout
        // carries 'timed out', which searchFailureMessage maps to the
        // D-F7 "Search is unavailable right now…" message instead of
        // the generic "Please try again later."
        reason: detailRateLimited
          ? 'CoinGecko is rate-limiting searches right now — try again in a minute, or add the token by contract address.'
          : detailTimedOut
            ? 'CoinGecko token details timed out — try again, or add the token by contract address.'
            : 'CoinGecko token details could not be loaded — try again, or add the token by contract address.',
      };
    }
    return { status: 'not-found' };
  }
  // Exact symbol first, then exact name, then search order.
  const rank = (candidate: TokenSearchCandidate): number => {
    if (candidate.symbol.toLowerCase() === needle.toLowerCase()) return 0;
    if (candidate.name.toLowerCase() === needle.toLowerCase()) return 1;
    return 2;
  };
  candidates.sort((a, b) => rank(a) - rank(b));
  return { status: 'found', candidates };
}

/**
 * DexScreener chainId -> wallet chain (inverse of the price map in
 * dex-prices.ts — the single source of truth, so a new chain's
 * DexScreener id is added once and prices + contract detection see
 * it). A DexScreener chain the wallet does not support is dropped.
 */
const CHAIN_FOR_DEXSCREENER_CHAIN: Partial<Record<string, ChainId>> =
  Object.fromEntries(
    Object.entries(DEXSCREENER_CHAIN_FOR_CHAIN).map(([chain, dexChain]) => [
      dexChain as string,
      chain as ChainId,
    ]),
  );

/** At most this many chains one pasted contract can resolve to — one
    candidate per chain, best-liquidity first. */
const MAX_CONTRACT_CHAINS = 10;

/**
 * Resolve a pasted contract address to its chain(s) — Add Token
 * §5.3, the detection half: the dialog no longer asks for the chain,
 * so a contract has to say which chain(s) it lives on. DexScreener's
 * keyless search (same pinned origin as the price fallback, already
 * in the CSP) returns the pairs for the address across chains; the
 * pair's own token entry carries the name and symbol, and the
 * highest-liquidity pair orders the chains. A DexScreener match is
 * NOT a verified mark — a pair exists for scam tokens too — so
 * these candidates are unverified with no CoinGecko id; the
 * verification step (CoinGecko contract lookup / trusted lists)
 * still runs when the token is previewed, and decimals are read
 * on-chain there (a pair carries none, so they stay null here).
 * A search that finds no pair is not-found; a failed request is an
 * error, never not-found.
 */
export async function searchTokensByContractAddress(
  address: string,
  fetchFn: typeof fetch,
): Promise<TokenSearchResult> {
  const needle = address.trim();
  if (needle === '' || needle.length > 256) return { status: 'not-found' };
  let searchJson: unknown;
  try {
    const { response, payload } = await fetchJsonWithTimeout(
      fetchFn,
      `${DEXSCREENER_BASE_URL}/latest/dex/search?q=${encodeURIComponent(needle)}`,
      { headers: { Accept: 'application/json' } },
      'DexScreener',
    );
    if (!response.ok) {
      return {
        status: 'error',
        reason:
          response.status === 429
            ? 'DexScreener is rate-limiting searches right now — try again in a minute.'
            : `DexScreener search failed: HTTP ${response.status}`,
      };
    }
    searchJson = payload;
  } catch (error: unknown) {
    return {
      status: 'error',
      reason:
        error instanceof Error ? error.message : 'DexScreener search failed.',
    };
  }
  const pairs =
    isRecord(searchJson) && Array.isArray(searchJson['pairs'])
      ? searchJson['pairs'].slice(0, 1_000)
      : [];
  const lowerNeedle = needle.toLowerCase();
  const byChain = new Map<
    string,
    { candidate: TokenSearchCandidate; liquidity: number }
  >();
  for (const pair of pairs) {
    if (!isRecord(pair)) continue;
    const dexChain = pair['chainId'];
    if (typeof dexChain !== 'string') continue;
    const chain = CHAIN_FOR_DEXSCREENER_CHAIN[dexChain];
    if (chain === undefined) continue;
    const baseToken = isRecord(pair['baseToken']) ? pair['baseToken'] : null;
    const quoteToken = isRecord(pair['quoteToken'])
      ? pair['quoteToken']
      : null;
    const baseAddress =
      baseToken !== null &&
      typeof baseToken['address'] === 'string' &&
      baseToken['address'].length <= 256
        ? baseToken['address']
        : '';
    const quoteAddress =
      quoteToken !== null &&
      typeof quoteToken['address'] === 'string' &&
      quoteToken['address'].length <= 256
        ? quoteToken['address']
        : '';
    // The queried address is one side of the pair — the other side
    // is a different token, never a match. Compare case-insensitively
    // (EVM checksums vary by source); the candidate keeps the
    // address as DexScreener returned it.
    const matched =
      baseAddress.toLowerCase() === lowerNeedle
        ? { token: baseToken, address: baseAddress }
        : quoteAddress.toLowerCase() === lowerNeedle
          ? { token: quoteToken, address: quoteAddress }
          : null;
    if (matched === null || matched.token === null) continue;
    const name =
      typeof matched.token['name'] === 'string' &&
      matched.token['name'].length <= 256
        ? cleanDisplayText(matched.token['name'], 120)
        : '';
    const symbol =
      typeof matched.token['symbol'] === 'string' &&
      matched.token['symbol'].length <= 64
        ? cleanDisplayText(matched.token['symbol'], 32).replace(/\s+/g, '')
        : '';
    if (name === '' || symbol === '') continue;
    const liquidity =
      isRecord(pair['liquidity']) &&
      typeof pair['liquidity']['usd'] === 'number' &&
      Number.isFinite(pair['liquidity']['usd']) &&
      pair['liquidity']['usd'] >= 0
        ? pair['liquidity']['usd']
        : 0;
    const key = `${chain}:${lowerNeedle}`;
    const existing = byChain.get(key);
    if (existing === undefined || liquidity > existing.liquidity) {
      byChain.set(key, {
        candidate: {
          chain,
          contract: matched.address,
          name,
          symbol,
          decimals: null,
          coingeckoId: '',
          verified: false,
        },
        liquidity,
      });
    }
  }
  if (byChain.size === 0) return { status: 'not-found' };
  const candidates = [...byChain.values()]
    .sort((a, b) => b.liquidity - a.liquidity)
    .slice(0, MAX_CONTRACT_CHAINS)
    .map((entry) => entry.candidate);
  return {
    status: 'found',
    candidates,
    truncated: byChain.size > MAX_CONTRACT_CHAINS,
  };
}
