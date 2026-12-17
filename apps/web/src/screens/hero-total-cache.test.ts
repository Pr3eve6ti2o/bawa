// @vitest-environment jsdom
import { beforeEach, describe, expect, it } from 'vitest';
import {
  HERO_TOTAL_CACHE_KEY,
  HERO_TOTAL_CACHE_MAX_AGE_MS,
  heldHeroFromCachedTotal,
  heroTotalFingerprint,
  readCachedHeroTotal,
  saveCachedHeroTotal,
  type CachedHeroTotal,
} from './hero-total-cache';

const ACCOUNT = { account: 0, index: 0 };
const VAULT = { eth: ['0xAbC123'], op: ['0xAbC123'], btc: ['bc1qtest'] };
const WATCHED = { eth: [{ address: '0xDeF456' }] };

function entry(overrides: Partial<CachedHeroTotal> = {}): CachedHeroTotal {
  return {
    text: '$0.08',
    minorUnits: 8,
    partial: true,
    fetchedAtMs: Date.now(),
    fingerprint: heroTotalFingerprint(ACCOUNT, VAULT, WATCHED),
    ...overrides,
  };
}

beforeEach(() => {
  localStorage.clear();
});

describe('hero total cache (Lane 3A, Rank 6)', () => {
  it('round-trips a saved figure for the same portfolio', () => {
    saveCachedHeroTotal(entry());
    const read = readCachedHeroTotal(
      heroTotalFingerprint(ACCOUNT, VAULT, WATCHED),
    );
    expect(read).not.toBeNull();
    expect(read?.text).toBe('$0.08');
    expect(read?.minorUnits).toBe(8);
    expect(read?.partial).toBe(true);
  });

  it('ignores a figure saved for a different portfolio', () => {
    saveCachedHeroTotal(entry());
    // A different vault account: same addresses, different identity.
    expect(
      readCachedHeroTotal(
        heroTotalFingerprint({ account: 1, index: 0 }, VAULT, WATCHED),
      ),
    ).toBeNull();
    // A changed address set: same account, different addresses.
    expect(
      readCachedHeroTotal(
        heroTotalFingerprint(ACCOUNT, { eth: ['0xOther'] }, WATCHED),
      ),
    ).toBeNull();
    // The original portfolio still reads.
    expect(
      readCachedHeroTotal(heroTotalFingerprint(ACCOUNT, VAULT, WATCHED)),
    ).not.toBeNull();
  });

  it('ignores a figure older than the 10-minute max age', () => {
    saveCachedHeroTotal(
      entry({ fetchedAtMs: Date.now() - HERO_TOTAL_CACHE_MAX_AGE_MS - 1000 }),
    );
    expect(
      readCachedHeroTotal(heroTotalFingerprint(ACCOUNT, VAULT, WATCHED)),
    ).toBeNull();
  });

  it('ignores a figure stamped in the future', () => {
    saveCachedHeroTotal(entry({ fetchedAtMs: Date.now() + 60_000 }));
    expect(
      readCachedHeroTotal(heroTotalFingerprint(ACCOUNT, VAULT, WATCHED)),
    ).toBeNull();
  });

  it('ignores a record whose text and minor units disagree', () => {
    // $0.08 is 8 minor units; 9 minor units would format as $0.09.
    saveCachedHeroTotal(entry({ minorUnits: 9 }));
    expect(
      readCachedHeroTotal(heroTotalFingerprint(ACCOUNT, VAULT, WATCHED)),
    ).toBeNull();
  });

  it('ignores corrupt, wrong-version and non-dollar records', () => {
    const fingerprint = heroTotalFingerprint(ACCOUNT, VAULT, WATCHED);
    localStorage.setItem(HERO_TOTAL_CACHE_KEY, '{not json');
    expect(readCachedHeroTotal(fingerprint)).toBeNull();
    localStorage.setItem(
      HERO_TOTAL_CACHE_KEY,
      JSON.stringify({ version: 2, ...entry() }),
    );
    expect(readCachedHeroTotal(fingerprint)).toBeNull();
    localStorage.setItem(
      HERO_TOTAL_CACHE_KEY,
      JSON.stringify({ version: 1, ...entry(), text: 'Unavailable' }),
    );
    expect(readCachedHeroTotal(fingerprint)).toBeNull();
    localStorage.setItem(
      HERO_TOTAL_CACHE_KEY,
      JSON.stringify({ version: 1, ...entry(), text: '$0.08 (Partial)' }),
    );
    expect(readCachedHeroTotal(fingerprint)).toBeNull();
  });

  it('refuses to save a non-dollar figure', () => {
    saveCachedHeroTotal(entry({ text: 'Unavailable' }));
    expect(localStorage.getItem(HERO_TOTAL_CACHE_KEY)).toBeNull();
  });

  it('returns null for an empty fingerprint', () => {
    saveCachedHeroTotal(entry());
    expect(readCachedHeroTotal('')).toBeNull();
  });

  it('does not throw for a missing vault account and keeps it distinct', () => {
    const without = heroTotalFingerprint(undefined, {}, {});
    const withAccount = heroTotalFingerprint(
      { account: 0, index: 0 },
      {},
      {},
    );
    expect(without).toContain('no-vault');
    expect(without).not.toBe(withAccount);
    expect(heroTotalFingerprint(null, { eth: ['0xabc'] }, {})).toBe(
      'no-vault|0xabc',
    );
  });

  it('fingerprints are order-independent and case-insensitive', () => {
    const a = heroTotalFingerprint(
      ACCOUNT,
      { eth: ['0xAbC123'], btc: ['bc1qtest'] },
      { eth: [{ address: '0xDeF456' }] },
    );
    const b = heroTotalFingerprint(
      ACCOUNT,
      { btc: ['bc1qtest'], eth: ['0xabc123'] },
      { eth: [{ address: '0xdef456' }] },
    );
    expect(a).toBe(b);
  });

  it('heldHeroFromCachedTotal seeds a stale hero with its Partial badge', () => {
    const held = heldHeroFromCachedTotal(entry({ partial: true }));
    expect(held.text).toBe('$0.08');
    expect(held.stale).toBe(true);
    expect(held.isPartial).toBe(true);
    expect(held.partialNote).toBe(true);
    expect(held.showTimestamps).toBe(true);
    const zero = heldHeroFromCachedTotal(
      entry({ text: '$0.00', minorUnits: 0, partial: false }),
    );
    expect(zero.text).toBe('$0.00');
    expect(zero.isPartial).toBe(false);
    expect(zero.stale).toBe(true);
  });
});

describe('hero cache bounds (iter47)', () => {
  it('refuses an oversized stored record', () => {
    localStorage.setItem(
      HERO_TOTAL_CACHE_KEY,
      JSON.stringify({
        version: 1,
        text: '$0.08',
        minorUnits: 8,
        partial: false,
        fetchedAtMs: Date.now(),
        fingerprint: 'x'.repeat(100000),
      }),
    );
    expect(readCachedHeroTotal('x'.repeat(100000))).toBeNull();
  });
});
