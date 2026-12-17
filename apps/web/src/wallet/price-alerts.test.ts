// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import {
  MAX_PRICE_ALERTS,
  PRICE_ALERTS_KEY,
  evaluatePriceAlerts,
  formatUsdAmount,
  mergePriceAlerts,
  newPriceAlertId,
  parsePriceAlertTargetParam,
  priceAlertConditionText,
  priceAlertKey,
  priceAlertTargetLabel,
  priceAlertTargetParam,
  priceSide,
  priceUsdForEntry,
  readPriceAlerts,
  writePriceAlerts,
  type PriceAlert,
  type PriceAlertTarget,
} from './price-alerts';
import type { PriceEntry } from './prices';

function memoryStore(initial: Record<string, string> = {}) {
  const data: Record<string, string> = { ...initial };
  return {
    getItem: (key: string) => data[key] ?? null,
    setItem: (key: string, value: string) => {
      data[key] = value;
    },
  };
}

const NOW = 1_700_000_000_000;

function alert(
  overrides: Partial<PriceAlert> & {
    target?: PriceAlertTarget;
    direction?: 'above' | 'below';
  } = {},
): PriceAlert {
  return {
    id: 'alert-1',
    target: { kind: 'native', chain: 'eth' },
    direction: 'above',
    thresholdUsd: 100,
    enabled: true,
    createdAtMs: NOW - 1000,
    lastFiredAtMs: null,
    lastFiredPriceUsd: null,
    lastNotifiedSide: null,
    ...overrides,
  };
}

function freshEntry(price: string, fetchedAtMs = NOW): PriceEntry {
  return {
    status: 'fresh',
    quote: {
      chain: 'eth',
      assetId: 'ethereum',
      providerAssetId: 'ethereum',
      usdPrice: price,
      providerUpdatedAtMs: fetchedAtMs,
      fetchedAtMs,
      source: 'CoinGecko',
    },
  };
}

describe('price-alerts storage', () => {
  it('starts empty when nothing is stored', () => {
    expect(readPriceAlerts(memoryStore())).toEqual([]);
  });

  it('round-trips alerts through the versioned key', () => {
    const store = memoryStore();
    writePriceAlerts([alert()], store);
    expect(readPriceAlerts(store)).toEqual([alert()]);
    const raw = store.getItem(PRICE_ALERTS_KEY);
    expect(raw).not.toBeNull();
    expect((JSON.parse(raw as string) as { version: number }).version).toBe(1);
  });

  it('falls back to empty on corrupt JSON, a wrong version, or a bad alert', () => {
    expect(
      readPriceAlerts(memoryStore({ [PRICE_ALERTS_KEY]: 'not json' })),
    ).toEqual([]);
    expect(
      readPriceAlerts(
        memoryStore({
          [PRICE_ALERTS_KEY]: JSON.stringify({ version: 2, alerts: [] }),
        }),
      ),
    ).toEqual([]);
    expect(
      readPriceAlerts(
        memoryStore({
          [PRICE_ALERTS_KEY]: JSON.stringify({
            version: 1,
            alerts: [{ ...alert(), thresholdUsd: -5 }],
          }),
        }),
      ),
    ).toEqual([]);
    expect(
      readPriceAlerts(
        memoryStore({
          [PRICE_ALERTS_KEY]: JSON.stringify({
            version: 1,
            alerts: [{ ...alert(), target: { kind: 'native', chain: 'nope' } }],
          }),
        }),
      ),
    ).toEqual([]);
  });

  it('keeps the good alerts and drops the bad ones', () => {
    const store = memoryStore();
    writePriceAlerts([alert(), alert({ id: 'alert-2' })], store);
    const raw = JSON.parse(store.getItem(PRICE_ALERTS_KEY) as string) as {
      alerts: unknown[];
    };
    raw.alerts.push({ id: 'bad', direction: 'sideways' });
    store.setItem(PRICE_ALERTS_KEY, JSON.stringify(raw));
    expect(readPriceAlerts(store).map((entry) => entry.id)).toEqual([
      'alert-1',
      'alert-2',
    ]);
  });

  it('exposes the cap', () => {
    expect(MAX_PRICE_ALERTS).toBe(50);
  });

  it('mints distinct ids', () => {
    expect(newPriceAlertId()).not.toBe(newPriceAlertId());
  });
});

describe('priceAlertKey / labels / params', () => {
  it('keys by asset + direction, so above and below are two alerts', () => {
    const target: PriceAlertTarget = { kind: 'native', chain: 'eth' };
    expect(priceAlertKey(target, 'above')).toBe('native:eth:above');
    expect(priceAlertKey(target, 'above')).not.toBe(
      priceAlertKey(target, 'below'),
    );
    expect(
      priceAlertKey(
        {
          kind: 'token',
          chain: 'eth',
          contract: '0xABC',
          symbol: 'USDC',
          name: 'USD Coin',
        },
        'above',
      ),
    ).toBe('eth:0xabc:above');
  });

  it('labels a native asset and a token', () => {
    expect(priceAlertTargetLabel({ kind: 'native', chain: 'eth' })).toBe(
      'ETH (Ethereum)',
    );
    expect(
      priceAlertTargetLabel({
        kind: 'token',
        chain: 'base',
        contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bd029029',
        symbol: 'USDC',
        name: 'USD Coin',
      }),
    ).toBe('USDC on Base');
  });

  it('round-trips the deep-link param', () => {
    expect(priceAlertTargetParam({ kind: 'native', chain: 'eth' })).toBe(
      'native:eth',
    );
    expect(parsePriceAlertTargetParam('native:eth')).toEqual({
      kind: 'native',
      chain: 'eth',
    });
    expect(parsePriceAlertTargetParam('token:eth:0xABC')).toEqual({
      kind: 'token',
      chain: 'eth',
      contract: '0xABC',
    });
    expect(parsePriceAlertTargetParam(null)).toBeNull();
    expect(parsePriceAlertTargetParam('')).toBeNull();
    expect(parsePriceAlertTargetParam('native:nope')).toBeNull();
    expect(parsePriceAlertTargetParam('token:eth:')).toBeNull();
    expect(parsePriceAlertTargetParam('eth')).toBeNull();
  });

  it('formats the condition line', () => {
    expect(priceAlertConditionText(alert())).toBe('Above $100.00');
    expect(
      priceAlertConditionText(alert({ direction: 'below', thresholdUsd: 0.5 })),
    ).toBe('Below $0.50');
  });
});

describe('formatUsdAmount', () => {
  it('formats whole dollars with two decimals and grouping', () => {
    expect(formatUsdAmount(100)).toBe('$100.00');
    expect(formatUsdAmount(1234567.89)).toBe('$1,234,567.89');
  });

  it('formats sub-dollar prices with two decimals down to a cent', () => {
    expect(formatUsdAmount(0.5)).toBe('$0.50');
    // Iter62: a typed sub-cent-step threshold keeps its
    // decimals instead of rounding to the nearest cent.
    expect(formatUsdAmount(0.014)).toBe('$0.014');
    expect(formatUsdAmount(1.234)).toBe('$1.234');
    expect(formatUsdAmount(0.0001)).toBe('$0.0001');
    expect(formatUsdAmount(0.005)).toBe('$0.005');
  });

  // 1A-F14: a real positive threshold below 0.000000005 must not
  // render as "$0".
  it('never renders a real positive threshold as $0', () => {
    expect(formatUsdAmount(0.000000001)).toBe('<$0.00000001');
    expect(formatUsdAmount(0.00000001)).toBe('$0.00000001');
  });

  it('never formats a bad value as a price', () => {
    expect(formatUsdAmount(0)).toBe('$0');
    expect(formatUsdAmount(-3)).toBe('$0');
    expect(formatUsdAmount(Number.NaN)).toBe('$0');
  });
});

describe('priceSide', () => {
  it('counts the threshold itself as above', () => {
    expect(priceSide(100, 100)).toBe('above');
    expect(priceSide(99.99, 100)).toBe('below');
    expect(priceSide(100.01, 100)).toBe('above');
  });
});

describe('priceUsdForEntry', () => {
  it('reads a fresh quote', () => {
    expect(priceUsdForEntry(freshEntry('2500.5'), NOW)).toBe(2500.5);
  });

  it('ignores expired, missing and error entries', () => {
    const quote = {
      chain: 'eth' as const,
      assetId: 'ethereum',
      providerAssetId: 'ethereum',
      usdPrice: '2500.5',
      providerUpdatedAtMs: NOW,
      fetchedAtMs: NOW,
      source: 'CoinGecko' as const,
    };
    expect(priceUsdForEntry({ status: 'expired', quote }, NOW)).toBeUndefined();
    expect(priceUsdForEntry(undefined, NOW)).toBeUndefined();
    expect(priceUsdForEntry({ status: 'error', reason: 'network' }, NOW)).toBeUndefined();
    expect(
      priceUsdForEntry({ status: 'unavailable', reason: 'missing' }, NOW),
    ).toBeUndefined();
  });

  it('ignores a quote whose price is not a positive number', () => {
    expect(priceUsdForEntry(freshEntry('0'), NOW)).toBeUndefined();
    expect(priceUsdForEntry(freshEntry('-5'), NOW)).toBeUndefined();
    expect(priceUsdForEntry(freshEntry('abc'), NOW)).toBeUndefined();
  });
});

describe('evaluatePriceAlerts', () => {
  const priceFor =
    (price: number | undefined) =>
    (_target: PriceAlertTarget): number | undefined =>
      price;

  // 1A-F13: a new alert created with no live price must not fire at
  // once for a crossing that happened before it existed — the first
  // evaluation arms it on the current side, and only a subsequent
  // crossing fires.
  it('arms silently on the first evaluation instead of firing for a pre-existing crossing', () => {
    const { fired, next } = evaluatePriceAlerts([alert()], priceFor(150), NOW);
    expect(fired).toHaveLength(0);
    expect(next[0]?.lastNotifiedSide).toBe('above');
    expect(next[0]?.lastFiredAtMs).toBeNull();
    // The cycle still completes: drop back, then cross again — the
    // fresh crossing fires.
    const rearmed = evaluatePriceAlerts(next, priceFor(90), NOW + 60_000);
    expect(rearmed.fired).toHaveLength(0);
    expect(rearmed.next[0]?.lastNotifiedSide).toBe('below');
    const third = evaluatePriceAlerts(rearmed.next, priceFor(120), NOW + 120_000);
    expect(third.fired).toHaveLength(1);
    expect(third.next[0]?.lastFiredAtMs).toBe(NOW + 120_000);
  });

  it('fires once when the price crosses onto the trigger side', () => {
    // Armed on the other side at creation (the screen arms on the
    // live price) — the crossing is fresh, so it fires.
    const armed = alert({ lastNotifiedSide: 'below' });
    const { fired, next } = evaluatePriceAlerts([armed], priceFor(150), NOW);
    expect(fired).toHaveLength(1);
    expect(fired[0]?.priceUsd).toBe(150);
    expect(next[0]?.lastFiredAtMs).toBe(NOW);
    expect(next[0]?.lastFiredPriceUsd).toBe(150);
    expect(next[0]?.lastNotifiedSide).toBe('above');
  });

  it('does not fire again while the price stays on the trigger side', () => {
    const first = evaluatePriceAlerts(
      [alert({ lastNotifiedSide: 'below' })],
      priceFor(150),
      NOW,
    );
    const second = evaluatePriceAlerts(first.next, priceFor(160), NOW + 60_000);
    expect(second.fired).toHaveLength(0);
    expect(second.next[0]?.lastFiredAtMs).toBe(NOW);
  });

  it('re-arms when the price moves back, then fires on the next crossing', () => {
    const first = evaluatePriceAlerts(
      [alert({ lastNotifiedSide: 'below' })],
      priceFor(150),
      NOW,
    );
    const rearmed = evaluatePriceAlerts(first.next, priceFor(90), NOW + 60_000);
    expect(rearmed.fired).toHaveLength(0);
    expect(rearmed.next[0]?.lastNotifiedSide).toBe('below');
    expect(rearmed.next[0]?.lastFiredAtMs).toBe(NOW);
    const third = evaluatePriceAlerts(rearmed.next, priceFor(120), NOW + 120_000);
    expect(third.fired).toHaveLength(1);
    expect(third.next[0]?.lastFiredAtMs).toBe(NOW + 120_000);
  });

  it('fires a below alert when the price drops under the threshold', () => {
    const { fired } = evaluatePriceAlerts(
      [alert({ direction: 'below', lastNotifiedSide: 'above' })],
      priceFor(50),
      NOW,
    );
    expect(fired).toHaveLength(1);
    expect(fired[0]?.alert.lastNotifiedSide).toBe('below');
  });

  it('does not fire when the price is on the wrong side', () => {
    expect(evaluatePriceAlerts([alert()], priceFor(50), NOW).fired).toHaveLength(0);
    expect(
      evaluatePriceAlerts([alert({ direction: 'below' })], priceFor(150), NOW)
        .fired,
    ).toHaveLength(0);
  });

  it('does not fire a disabled alert, and freezes its state', () => {
    const disabled = alert({ enabled: false });
    const { fired, next } = evaluatePriceAlerts([disabled], priceFor(150), NOW);
    expect(fired).toHaveLength(0);
    expect(next[0]).toEqual(disabled);
  });

  it('does not fire when there is no price', () => {
    const { fired, next } = evaluatePriceAlerts(
      [alert()],
      priceFor(undefined),
      NOW,
    );
    expect(fired).toHaveLength(0);
    expect(next[0]).toEqual(alert());
  });

  it('evaluates each alert on its own price', () => {
    const two = [
      alert({ id: 'a', direction: 'above', thresholdUsd: 100 }),
      alert({
        id: 'b',
        direction: 'below',
        thresholdUsd: 50,
        lastNotifiedSide: 'above',
      }),
    ];
    // Native at $40: above-$100 silent, below-$50 fires (armed above).
    const { fired } = evaluatePriceAlerts(
      two,
      (target) => (target.kind === 'native' ? 40 : undefined),
      NOW,
    );
    expect(fired.map((entry) => entry.alert.id)).toEqual(['b']);
  });
});

describe('mergePriceAlerts (iter23 cross-tab race)', () => {
  it('keeps an alert another tab added; stored firing state wins by id', () => {
    const session = [
      alert({ id: 'mine', thresholdUsd: 888888 }),
      alert({ id: 'shared', thresholdUsd: 100, lastFiredAtMs: null }),
    ];
    const stored = [
      alert({ id: 'theirs', thresholdUsd: 999999 }),
      alert({ id: 'shared', thresholdUsd: 100, lastFiredAtMs: 123 }),
    ];
    const merged = mergePriceAlerts(session, stored);
    expect(merged.map((row) => row.id)).toEqual([
      'theirs',
      'shared',
      'mine',
    ]);
    expect(
      merged.find((row) => row.id === 'shared')?.lastFiredAtMs,
    ).toBe(123);
  });
});

describe('readPriceAlerts stored shape (iter44)', () => {
  it('drops absurd thresholds and times, dedupes and caps', () => {
    const rows = [
      alert({ id: 'keep' }),
      alert({ id: 'keep', thresholdUsd: 200 }),
      alert({ id: 'huge', thresholdUsd: 1e308 }),
      alert({ id: 'future', createdAtMs: Date.now() + 10 ** 12 }),
      alert({ id: 'x'.repeat(200) }),
      ...Array.from({ length: 60 }, (_, i) => alert({ id: 'a' + i })),
    ];
    const store = memoryStore({
      [PRICE_ALERTS_KEY]: JSON.stringify({ version: 1, alerts: rows }),
    });
    const read = readPriceAlerts(store);
    expect(read).toHaveLength(MAX_PRICE_ALERTS);
    expect(read.filter((row) => row.id === 'keep')).toHaveLength(1);
    expect(read.some((row) => row.id === 'huge')).toBe(false);
    expect(read.some((row) => row.id === 'future')).toBe(false);
  });
});

describe('iter51 alert target bounds', () => {
  it('refuses overlong target parameters', () => {
    expect(parsePriceAlertTargetParam('native:' + 'a'.repeat(600))).toBeNull();
    expect(parsePriceAlertTargetParam('token:eth:' + 'a'.repeat(300))).toBeNull();
    expect(parsePriceAlertTargetParam('native:eth')).toEqual({ kind: 'native', chain: 'eth' });
  });
});
