// Lane 3A (perf, Rank 6): last-good hero total cache.
//
// The dashboard hero total is computed live from balances + prices,
// so on a repeat open it used to sit on a skeleton until every hero
// chain settled (15–25 s on the vault profile) — and Lane 1 measured
// it showing a wrong $0.00 for 10–20 s. This cache persists the last
// settled 'All wallets' figure alongside the existing balance/price
// caches (same localStorage, same 10-minute max age), so the hero
// renders an exact cached dollar figure (marked stale) instead of a
// skeleton on repeat opens. The live figure replaces it in place
// when it lands — the hero ticker counts between two exact dollar
// amounts, so the figure never jumps.
//
// Scope: the 'All wallets' combined total only (the default view);
// per-wallet totals are never cached. Devnet totals are never cached
// (test tokens have no market value). A cached figure is only used
// when its fingerprint matches the portfolio it was computed for, so
// a different vault account or a changed address set never shows a
// stale figure as its own.
import { sumFiatUSD } from '../wallet/money';
import { watchIdentity } from '../wallet/identity';
// 1B-F07: the strict dollar parse lives in the ui NumberTicker now.
import { parseDollarAmount } from '../ui/components/number-ticker';

export const HERO_TOTAL_CACHE_KEY = 'bawa:hero-total-cache:v1';

// Same max age as the balance cache (bawa:balances-cache:v1) and the
// price quotes (MAX_QUOTE_AGE_MS): the hero is only as fresh as the
// balances and prices it was computed from.
export const HERO_TOTAL_CACHE_MAX_AGE_MS = 10 * 60 * 1000;

export interface CachedHeroTotal {
  /** Exact "$1,234.56" figure, as rendered. */
  text: string;
  /** Priced subtotal in fiat minor units. */
  minorUnits: number;
  /** True when the figure was a Partial total. */
  partial: boolean;
  /** Epoch ms when the figure was computed. */
  fetchedAtMs: number;
  /** Portfolio identity the figure belongs to (see heroTotalFingerprint). */
  fingerprint: string;
}

/**
 * Portfolio identity for the hero cache: the vault account plus every
 * vault and watched address, sorted and deduplicated so the order the
 * maps iterate in cannot change it. Any address change (account
 * switch, wallet added/removed) yields a different fingerprint and
 * the cached figure is ignored. A missing vault account (the
 * dashboard can render before hydration, and test harnesses render
 * with no vault at all) is the distinct 'no-vault' segment, never a
 * throw — the context types vaultAccount as non-nullable but the
 * runtime value can be undefined.
 */
export function heroTotalFingerprint(
  vaultAccount: { account: number; index: number } | null | undefined,
  vaultAddresses: Partial<Record<string, readonly string[]>>,
  watchedAddresses: Partial<Record<string, readonly { address: string }[]>>,
): string {
  const seen = new Set<string>();
  const collect = (list: readonly string[] | undefined): void => {
    for (const address of list ?? []) {
      if (typeof address === 'string' && address !== '') {
        seen.add(watchIdentity(address));
      }
    }
  };
  for (const chain of Object.keys(vaultAddresses)) {
    collect(vaultAddresses[chain]);
  }
  for (const chain of Object.keys(watchedAddresses)) {
    collect(
      (watchedAddresses[chain] ?? []).map((entry) => entry?.address ?? ''),
    );
  }
  const addresses = [...seen].sort().join(',');
  const accountSegment =
    vaultAccount === null || vaultAccount === undefined
      ? 'no-vault'
      : `${vaultAccount.account}:${vaultAccount.index}`;
  return `${accountSegment}|${addresses}`;
}

function isCachedHeroTotal(value: unknown): value is CachedHeroTotal {
  if (typeof value !== 'object' || value === null) return false;
  const record = value as Record<string, unknown>;
  // Iter47: text and fingerprint were unbounded strings and
  // minorUnits any finite number; equality/reformat checks
  // limited use, not parse or scan cost.
  return (
    record.version === 1 &&
    typeof record.text === 'string' &&
    record.text.length <= 64 &&
    typeof record.minorUnits === 'number' &&
    Number.isSafeInteger(record.minorUnits) &&
    record.minorUnits >= 0 &&
    typeof record.partial === 'boolean' &&
    typeof record.fetchedAtMs === 'number' &&
    Number.isFinite(record.fetchedAtMs) &&
    record.fetchedAtMs > 0 &&
    typeof record.fingerprint === 'string' &&
    record.fingerprint.length <= 32_768
  );
}

export function readCachedHeroTotal(
  fingerprint: string,
  nowMs: number = Date.now(),
): CachedHeroTotal | null {
  try {
    if (fingerprint === '') return null;
    if (typeof window === 'undefined') return null;
    const raw = window.localStorage.getItem(HERO_TOTAL_CACHE_KEY);
    if (raw === null || raw.length > 65_536) return null;
    const parsed: unknown = JSON.parse(raw);
    if (!isCachedHeroTotal(parsed)) return null;
    if (parsed.fingerprint !== fingerprint) return null;
    if (nowMs - parsed.fetchedAtMs > HERO_TOTAL_CACHE_MAX_AGE_MS) return null;
    if (nowMs - parsed.fetchedAtMs < 0) return null;
    // The figure must be an exact dollar amount that re-formats from
    // its own minor units — a record whose text and value disagree is
    // corrupt, never a figure to show.
    if (parseDollarAmount(parsed.text) === null) return null;
    if (sumFiatUSD([parsed.minorUnits]) !== parsed.text) return null;
    return {
      text: parsed.text,
      minorUnits: parsed.minorUnits,
      partial: parsed.partial,
      fetchedAtMs: parsed.fetchedAtMs,
      fingerprint: parsed.fingerprint,
    };
  } catch {
    return null;
  }
}

export function saveCachedHeroTotal(entry: CachedHeroTotal): void {
  try {
    if (typeof window === 'undefined') return;
    if (parseDollarAmount(entry.text) === null) return;
    window.localStorage.setItem(
      HERO_TOTAL_CACHE_KEY,
      JSON.stringify({ version: 1, ...entry }),
    );
  } catch {
    // Cache writes are best-effort.
  }
}

/**
 * The held-hero object a cached figure seeds: the figure, its
 * Partial badge, the freshness stamps, and the stale marker. The
 * dashboard holds this shape in lastHeroRef; the live figure
 * replaces it in place when it settles (see dashboard.tsx).
 */
export interface HeldHeroSeed {
  text: string;
  noPriceFeed: boolean;
  partialNote: boolean;
  quietNote: boolean;
  freshZeroNote: boolean;
  showAttribution: boolean;
  isPartial: boolean;
  showTimestamps: boolean;
  priceError: null;
  balancesFailed: boolean;
  stale: true;
}

export function heldHeroFromCachedTotal(cached: CachedHeroTotal): HeldHeroSeed {
  return {
    text: cached.text,
    noPriceFeed: false,
    partialNote: cached.partial,
    quietNote: false,
    freshZeroNote: false,
    showAttribution: true,
    isPartial: cached.partial,
    showTimestamps: true,
    priceError: null,
    balancesFailed: false,
    stale: true,
  };
}
