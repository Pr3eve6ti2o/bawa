/**
 * Shared price-response helpers (Fix-all Lane H, item 12: jscpd
 * family H).
 *
 * `sameTokenAddress`, `validUsdPrice` and `liquidityUsd` were
 * byte-identical in dex-prices.ts and price-fallbacks.ts; `freshQuote`
 * differed only in the assetId it stamped (the DexScreener contract
 * vs PRICE_ASSET_IDS[chain]) — and the dex-prices freshness check is
 * trivially true at fetch time: both timestamps are nowMs, so both
 * ages are 0 and isFreshQuote always passes. That is honest for a
 * just-fetched quote — DexScreener returns no quote timestamp, so
 * the fetch time is the only stamp available and the quote then
 * expires by the 10-minute TTL — but the TTL cannot catch a pair
 * whose own data is fresh yet manipulated. That is what the
 * liquidity floor and pair-age gate below are for (audit W-09,
 * 2026-11-30): they run at parse time, on the pair, before any
 * price from it can reach a token row or the portfolio total.
 * One builder taking the assetId covers both, with no behaviour change.
 *
 * A leaf module on purpose: it imports only guards (runtime) and
 * prices/boundary (types, erased). It also holds the shared leaf
 * values PRICE_ASSET_IDS and fetchJsonWithTimeout (moved from
 * prices.ts, Fix Lane C, L-3, 2026-11-29): price-fallbacks.ts and
 * dex-prices.ts import them from here, so no module in the
 * prices/price-fallbacks/dex-prices trio imports a value from
 * prices.ts any more — the old cycle between them is broken.
 */
import type { ChainId } from '../engine/boundary';
import { isRecord, ownValue, readBoundedBodyJson } from './guards';
import type { PriceEntry, PriceQuote, PriceSource } from './prices';

// --- Shared leaf values (moved from prices.ts, Fix Lane C, L-3) ---
// price-fallbacks.ts and dex-prices.ts import these from here so
// they never import prices.ts for values: that import was the
// prices <-> price-fallbacks <-> dex-prices cycle.

// CAIP-19 native-asset ids. The slip44 is the NATIVE coin's (BNB 714,
// POL 966, AVAX 9000, CELO 527) — not ETH's 60, which the EVM chains
// that settle in ETH share. Must match chainConfig(chain).assetId;
// the wiring test pins the equality for all 95 chains.
export const PRICE_ASSET_IDS: Record<ChainId, string> = {
  btc: 'bip122:000000000019d6689c085ae165831e93/slip44:0',
  eth: 'eip155:1/slip44:60',
  trx: 'tron:0x2b6653dc/slip44:195',
  ton: 'ton:-239/slip44:607',
  sol: 'solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp/slip44:501',
  bsc: 'eip155:56/slip44:714',
  matic: 'eip155:137/slip44:966',
  arb: 'eip155:42161/slip44:60',
  op: 'eip155:10/slip44:60',
  base: 'eip155:8453/slip44:60',
  avax: 'eip155:43114/slip44:9000',
  ltc: 'bip122:12a765e31ffd4059bada1e25190f6e98c99d9714d334efa41a195a7e7e04bfe2/slip44:2',
  doge: 'bip122:1a91e3dace36e2be3bf030a65679fe821aa1d6ef92e7c9902eb318182c355691/slip44:3',
  gnosis: 'eip155:100/slip44:60',
  celo: 'eip155:42220/slip44:527',
  linea: 'eip155:59144/slip44:60',
  mantle: 'eip155:5000/slip44:60',
  scroll: 'eip155:534352/slip44:60',
  opbnb: 'eip155:204/slip44:60',
  metis: 'eip155:1088/slip44:60',
  aurora: 'eip155:1313161554/slip44:60',
  fantom: 'eip155:250/slip44:250',
  zksync: 'eip155:324/slip44:60',
  cronos: 'eip155:25/slip44:60',
  kava: 'eip155:2222/slip44:60',
  filecoin: 'eip155:314/slip44:461',
  zora: 'eip155:7777777/slip44:60',
  mode: 'eip155:34443/slip44:60',
  fraxtal: 'eip155:252/slip44:60',
  berachain: 'eip155:80094/slip44:60',
  sei: 'eip155:1329/slip44:60',
  arbnova: 'eip155:42170/slip44:60',
  worldchain: 'eip155:480/slip44:60',
  manta: 'eip155:169/slip44:60',
  unichain: 'eip155:130/slip44:60',
  ink: 'eip155:57073/slip44:60',
  abstract: 'eip155:2741/slip44:60',
  soneium: 'eip155:1868/slip44:60',
  apechain: 'eip155:33139/slip44:60',
  sonic: 'eip155:146/slip44:60',
  hyperevm: 'eip155:999/slip44:60',
  monad: 'eip155:143/slip44:60',
  ronin: 'eip155:2020/slip44:60',
  immutable: 'eip155:13371/slip44:60',
  fuse: 'eip155:122/slip44:60',
  velas: 'eip155:106/slip44:60',
  syscoin: 'eip155:57/slip44:60',
  theta: 'eip155:361/slip44:500',
  iotex: 'eip155:4689/slip44:304',
  xlayer: 'eip155:196/slip44:60',
  boba: 'eip155:288/slip44:60',
  taiko: 'eip155:167000/slip44:60',
  astar: 'eip155:592/slip44:60',
  telos: 'eip155:40/slip44:60',
  conflux: 'eip155:1030/slip44:60',
  core: 'eip155:1116/slip44:60',
  songbird: 'eip155:19/slip44:60',
  rootstock: 'eip155:30/slip44:137',
  pulsechain: 'eip155:369/slip44:60',
  xdc: 'eip155:50/slip44:60',
  chiliz: 'eip155:88888/slip44:60',
  etc: 'eip155:61/slip44:61',
  flare: 'eip155:14/slip44:60',
  zetachain: 'eip155:7000/slip44:60',
  hemi: 'eip155:43111/slip44:60',
  bob: 'eip155:60808/slip44:60',
  flowevm: 'eip155:747/slip44:60',
  cosmos: 'cosmos:cosmoshub-4/slip44:118',
  osmosis: 'cosmos:osmosis-1/slip44:118',
  xrp: 'xrpl:0/slip44:144',
  stellar: 'stellar:pubnet/slip44:148',
  polkadot: 'polkadot:91b171bb158e2d3848fa23a9f1c25182fb8e20313b2c1eb49219da7a70ce90c3/slip44:354',
  near: 'near:mainnet/slip44:397',
  aptos: 'aptos:1/slip44:637',
  tezos: 'tezos:NetXdQprcVkpaWU/slip44:1729',
  algorand: 'algorand:wGHE2Pwdvd7S12BL5FaOP20EGYesN73ktiC1qzkkit8=/slip44:283',
  hedera: 'hedera:mainnet/slip44:3030',
  injective: 'cosmos:injective-1/slip44:60',
  celestia: 'cosmos:celestia/slip44:118',
  dydx: 'cosmos:dydx-mainnet-1/slip44:118',
  seicosmos: 'cosmos:pacific-1/slip44:118',
  axelar: 'cosmos:axelar-dojo-1/slip44:118',
  noble: 'cosmos:noble-1/slip44:118',
  juno: 'cosmos:juno-1/slip44:118',
  cardano: 'cardano:mainnet/slip44:1815',
  kaspa: 'kaspa:mainnet/slip44:111111',
  starknet: 'starknet:SN_MAIN/slip44:9004',
  robinhood: 'eip155:4663/slip44:60',
  arc: 'eip155:5042/slip44:60',
  plasma: 'eip155:9745/slip44:60',
  stable: 'eip155:988/slip44:60',
  pharos: 'eip155:1672/slip44:60',
  sui: 'sui:mainnet/slip44:784',
  provenance: 'cosmos:pio-mainnet-1/slip44:505',
  hyperliquid: 'hyperliquid:mainnet/slip44:60',
};

/** Price fetch abort timeout. Pinned by test (DECISIONS
 * section 91, G12 closed unchanged; revisit on p95 data). */
export const PRICE_FETCH_TIMEOUT_MS = 10_000;

/**
 * True for an abort: the price fetch timed out (AbortController fired).
 * One definition — prices.ts, token-prices.ts and dex-prices.ts each had
 * their own copy with the same semantics (marketing-fix Lane 2).
 */
function isAbortError(error: unknown): boolean {
  return (
    typeof error === 'object' &&
    error !== null &&
    'name' in error &&
    error.name === 'AbortError'
  );
}

export type FetchJsonResult =
  | { status: 'ok'; payload: unknown }
  | { status: 'error'; error: Extract<PriceEntry, { status: 'error' }> };

/**
 * Rate-limit discipline for price hosts (blockers+reverify Batch 2,
 * 2026-12-13). The owner-visible defect was a 429 storm: Coinbase
 * answered 429 x78 in 8 minutes because every 60 s price poll
 * re-fired ~30 cross-check tickers plus ~30 fallback tickers in
 * parallel, with no memory of the previous 429. Two rules now live
 * in the one shared price fetch, so every price leg inherits them:
 *
 * 1. Per-host cooldown. A 429 arms a cooldown for that host only:
 *    Retry-After is honoured when sent, otherwise exponential
 *    backoff (60 s, 120 s, 240 s, capped 5 min) with up to 25%
 *    jitter so many clients do not retry in lockstep. While the
 *    cooldown runs, fetches to that host resolve immediately as
 *    rate-limited with the remaining wait — no network call, so a
 *    limited host is never re-fired by the next poll, mount or leg.
 *    A success clears the host's strikes.
 * 2. In-flight coalescing. Identical concurrent GETs (the same
 *    Coinbase product asked by the cross-check and the fallback leg
 *    in the same pass) share one network call.
 */
const PRICE_HOST_COOLDOWN_BASE_MS = 60_000;
const PRICE_HOST_COOLDOWN_CAP_MS = 300_000;
const priceHostCooldowns = new Map<
  string,
  { untilMs: number; strikes: number }
>();
const priceInFlight = new Map<string, Promise<FetchJsonResult>>();

// B1: cap concurrent requests per price host. A poll fanning out
// ~30 tickers in parallel is what trips the limiter in the first
// place; queued requests re-check the cooldown before they start,
// so a 429 on an early request stops the rest of the fan-out
// without a network call.
const PRICE_HOST_MAX_CONCURRENT = 4;
const priceHostActive = new Map<string, number>();
const priceHostWaiters = new Map<string, Array<() => void>>();

async function acquirePriceHostSlot(host: string): Promise<void> {
  const active = priceHostActive.get(host) ?? 0;
  if (active < PRICE_HOST_MAX_CONCURRENT) {
    priceHostActive.set(host, active + 1);
    return;
  }
  await new Promise<void>((resolve) => {
    const waiters = priceHostWaiters.get(host) ?? [];
    waiters.push(resolve);
    priceHostWaiters.set(host, waiters);
  });
  priceHostActive.set(host, (priceHostActive.get(host) ?? 0) + 1);
}

function releasePriceHostSlot(host: string): void {
  priceHostActive.set(
    host,
    Math.max(0, (priceHostActive.get(host) ?? 1) - 1),
  );
  const waiters = priceHostWaiters.get(host);
  const next = waiters?.shift();
  if (next !== undefined) next();
}

/** Test-only: clear cooldowns/coalescing between cases. */
export function resetPriceFetchDisciplineForTests(): void {
  priceHostCooldowns.clear();
  priceInFlight.clear();
  priceHostActive.clear();
  priceHostWaiters.clear();
}

function priceHostOf(url: string): string | null {
  try {
    return new URL(url).hostname;
  } catch {
    return null;
  }
}

/**
 * One JSON GET with the price-feed timeout, shared by every price
 * fetcher (native CoinGecko, token CoinGecko, DexScreener, TonAPI):
 * 429 maps to rate-limited with Retry-After honoured, other non-OK to
 * provider, a JSON parse failure to timeout/provider, a transport
 * failure to timeout/network. The caller fans the single error entry
 * out per key and parses the payload itself, so the fetch shape lives
 * in exactly one place. Callers that need the CoinGecko demo-key header
 * pass coingeckoHeaders(); the rest take the plain JSON accept header.
 * Host cooldown + in-flight coalescing: see the note above.
 */
export async function fetchJsonWithTimeout(
  fetchFn: typeof fetch,
  url: string,
  headers: Record<string, string> = { Accept: 'application/json' },
  options?: { bypassCooldown?: boolean },
): Promise<FetchJsonResult> {
  const host = priceHostOf(url);
  // An explicit user Retry/Refresh may bypass the cooldown once:
  // the discipline stops automatic re-firing, not the user.
  const bypassCooldown = options?.bypassCooldown === true;
  if (host !== null && !bypassCooldown) {
    const cooldown = priceHostCooldowns.get(host);
    if (cooldown !== undefined && cooldown.untilMs > Date.now()) {
      return {
        status: 'error',
        error: {
          status: 'error',
          reason: 'rate-limited',
          retryAfterMs: cooldown.untilMs - Date.now(),
        },
      };
    }
  }
  const coalesceKey = `${url}|${JSON.stringify(headers)}`;
  const existing = priceInFlight.get(coalesceKey);
  if (existing !== undefined) return existing;
  const promise = (async (): Promise<FetchJsonResult> => {
    if (host === null) {
      return fetchJsonWithTimeoutOnce(fetchFn, url, headers, host);
    }
    await acquirePriceHostSlot(host);
    try {
      // Re-check after queueing: an earlier request in this
      // fan-out may have armed the cooldown while this one waited.
      const cooldown = priceHostCooldowns.get(host);
      if (
        !bypassCooldown &&
        cooldown !== undefined &&
        cooldown.untilMs > Date.now()
      ) {
        return {
          status: 'error',
          error: {
            status: 'error',
            reason: 'rate-limited',
            retryAfterMs: cooldown.untilMs - Date.now(),
          },
        };
      }
      return await fetchJsonWithTimeoutOnce(fetchFn, url, headers, host);
    } finally {
      releasePriceHostSlot(host);
    }
  })();
  priceInFlight.set(coalesceKey, promise);
  try {
    return await promise;
  } finally {
    if (priceInFlight.get(coalesceKey) === promise) {
      priceInFlight.delete(coalesceKey);
    }
  }
}

async function fetchJsonWithTimeoutOnce(
  fetchFn: typeof fetch,
  url: string,
  headers: Record<string, string>,
  host: string | null,
): Promise<FetchJsonResult> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), PRICE_FETCH_TIMEOUT_MS);
  try {
    const response = await fetchFn(url, {
      method: 'GET',
      headers,
      signal: controller.signal,
    });
    if (response.status === 429) {
      const retryAfter = response.headers?.get('Retry-After');
      // Iter42: Number() honoured hex, scientific and
      // padded Retry-After values and parsed unbounded
      // digit strings whole, and the honoured value
      // returned to callers was uncapped. Plain digits
      // only, capped at the cooldown cap; the HTTP-date
      // form stays unhonoured (backoff applies), as before.
      const retryText = retryAfter?.trim() ?? '';
      const honoured =
        /^\d+$/.test(retryText)
          ? retryText.length > 10
            ? PRICE_HOST_COOLDOWN_CAP_MS
            : Math.min(PRICE_HOST_COOLDOWN_CAP_MS, Number(retryText) * 1000)
          : null;
      if (host !== null) {
        const strikes = (priceHostCooldowns.get(host)?.strikes ?? 0) + 1;
        const backoff = Math.min(
          PRICE_HOST_COOLDOWN_CAP_MS,
          PRICE_HOST_COOLDOWN_BASE_MS * 2 ** (strikes - 1),
        );
        const waitMs =
          honoured !== null
            ? Math.min(PRICE_HOST_COOLDOWN_CAP_MS, Math.max(honoured, 1000))
            : backoff + Math.floor(Math.random() * backoff * 0.25);
        // Arm on the FIRST 429 (16h bug hunt B1, 2026-12-13):
        // arming only from the third strike let every navigation
        // and poll re-fire a limited host twice more before the
        // cooldown ever engaged — 429s returned under normal
        // route churn even though a settled view was quiet. A
        // limited host is now left alone immediately; callers
        // keep their honest stale/error handling and fallback
        // legs on other hosts still run.
        priceHostCooldowns.set(host, {
          untilMs: Date.now() + waitMs,
          strikes,
        });
      }
      return {
        status: 'error',
        error: {
          status: 'error',
          reason: 'rate-limited',
          ...(honoured !== null ? { retryAfterMs: honoured } : {}),
        },
      };
    }
    if (!response.ok) {
      return {
        status: 'error',
        error: { status: 'error', reason: 'provider' },
      };
    }
    try {
      // Iter50: price payloads are small maps; never read an
      // unbounded body before the field bounds apply.
      const payload = await readBoundedBodyJson(response, 2_000_000);
      if (host !== null) priceHostCooldowns.delete(host);
      return { status: 'ok', payload };
    } catch (error: unknown) {
      return {
        status: 'error',
        error: {
          status: 'error',
          reason: isAbortError(error) ? 'timeout' : 'provider',
        },
      };
    }
  } catch (error: unknown) {
    return {
      status: 'error',
      error: {
        status: 'error',
        reason: isAbortError(error) ? 'timeout' : 'network',
      },
    };
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Same token address: EVM hex compares case-insensitively (checksummed
 * vs lowercase), base58 (Solana/TRON) compares exactly — lowercasing
 * two different base58 strings could falsely equate them.
 */
export function sameTokenAddress(left: string, right: string): boolean {
  // Iter48: never case-fold an unbounded provider address.
  if (left.length > 512 || right.length > 512) return false;
  if (left.startsWith('0x') && right.startsWith('0x')) {
    return left.toLowerCase() === right.toLowerCase();
  }
  return left === right;
}

/** A provider USD price: a plain positive decimal, string or numeric. */
export function validUsdPrice(value: unknown): string | null {
  // Iter40: Number() accepted hex (0x10 -> $16), scientific
  // (1e3 -> $1,000) and whitespace-padded strings, and a huge
  // finite figure came back exponential. Only a plain decimal
  // string within the usual 1,000-digit bound is a price; a
  // numeric value must render as one too.
  if (typeof value === 'string') {
    if (
      value.length > 1_000 ||
      !/^\d+(\.\d+)?$/.test(value) ||
      !/[1-9]/.test(value)
    ) {
      return null;
    }
    // Normalise exactly, as String(Number(...)) did for plain
    // decimals: 1.00 -> 1, 0.4010 -> 0.401, 007.50 -> 7.5.
    const [whole = '0', fraction = ''] = value.split('.');
    const cleanWhole = whole.replace(/^0+(?=\d)/, '');
    const cleanFraction = fraction.replace(/0+$/, '');
    return cleanFraction === ''
      ? cleanWhole
      : `${cleanWhole}.${cleanFraction}`;
  }
  if (typeof value === 'number' && Number.isFinite(value) && value > 0) {
    const text = String(value);
    return /^\d+(\.\d+)?$/.test(text) ? text : null;
  }
  return null;
}

/** A fresh quote for a just-fetched price: both timestamps are now. */
export function buildFreshQuote(
  chain: ChainId,
  assetId: string,
  providerAssetId: string,
  usdPrice: string,
  source: PriceSource,
  nowMs: number,
): PriceEntry {
  const quote: PriceQuote = {
    chain,
    assetId,
    providerAssetId,
    usdPrice,
    providerUpdatedAtMs: nowMs,
    fetchedAtMs: nowMs,
    source,
  };
  return { status: 'fresh', quote };
}

export function liquidityUsd(pair: Record<string, unknown>): number {
  const liquidity = ownValue(pair, 'liquidity');
  if (!isRecord(liquidity)) return 0;
  const usd = ownValue(liquidity, 'usd');
  return typeof usd === 'number' && Number.isFinite(usd) && usd > 0 ? usd : 0;
}

/**
 * DexScreener liquidity floor (audit W-09, 2026-11-30): a pair needs
 * at least this much USD liquidity to price a token. Below it — or
 * with liquidity missing (liquidityUsd returns 0) — the pair is a
 * dust or manipulable pool and must never set the price a token row
 * or the portfolio total shows. A pair that fails the floor leaves
 * its token { status: 'unavailable', reason: 'thin-liquidity' },
 * never a guessed price.
 */
export const DEX_MIN_LIQUIDITY_USD = 50_000;

/**
 * Minimum age of a DexScreener pair (audit W-09): a pair created
 * less than this long ago is a fresh pool — the honeypot / pump
 * window — and must not price a token yet. Applies only when
 * pairCreatedAt is present and a finite number; a pair without the
 * field is gated on liquidity alone. DexScreener always sends the
 * field for real pairs (verified live 2026-11-30 on WBNB:
 * pairCreatedAt 1680703943000), so a missing field is test data,
 * not a live pair.
 */
export const DEX_MIN_PAIR_AGE_MS = 60 * 60 * 1000;

/**
 * True when a DexScreener pair may price its token: liquid enough
 * and old enough. Both thresholds are overridable per parse call so
 * tests can pin the boundary without waiting an hour.
 */
export function dexPairQualifies(
  pair: Record<string, unknown>,
  nowMs: number,
  minLiquidityUsd: number = DEX_MIN_LIQUIDITY_USD,
  minPairAgeMs: number = DEX_MIN_PAIR_AGE_MS,
): boolean {
  if (liquidityUsd(pair) < minLiquidityUsd) return false;
  const createdAt = ownValue(pair, 'pairCreatedAt');
  if (typeof createdAt !== 'number' || !Number.isFinite(createdAt)) return true;
  return nowMs - createdAt >= minPairAgeMs;
}
