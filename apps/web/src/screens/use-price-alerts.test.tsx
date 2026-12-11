// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  checkPriceAlerts,
  getNotificationPermission,
  notifyPriceAlert,
  requestNotificationPermission,
} from './use-price-alerts';
import {
  PRICE_ALERTS_KEY,
  readPriceAlerts,
  type PriceAlert,
} from '../wallet/price-alerts';
import type { PriceEntry, PriceMap, PricesState } from '../wallet/prices';
import type { TokenPriceMap } from '../wallet/token-prices';

vi.mock('../ui/components/toast', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
    warning: vi.fn(),
    dismiss: vi.fn(),
    update: vi.fn(),
    exists: vi.fn(() => false),
  },
  useToasts: () => [],
}));

import { toast } from '../ui/components/toast';

const mockedToastSuccess = vi.mocked(toast.success);

/** The global object as a plain record, so tests can stub and restore
    the Notification constructor without fighting lib.dom's required
    typing for it. */
function globalRecord(): Record<string, unknown> {
  return globalThis as unknown as Record<string, unknown>;
}

const NOW = 1_800_000_000_000;

function freshEntry(price: string, chain: 'eth' | 'base' = 'eth'): PriceEntry {
  return {
    status: 'fresh',
    quote: {
      chain,
      assetId: 'ethereum',
      providerAssetId: 'ethereum',
      usdPrice: price,
      providerUpdatedAtMs: NOW,
      fetchedAtMs: NOW,
      source: 'CoinGecko',
    },
  };
}

function pricesState(entries: PriceMap): PricesState {
  return { status: 'ready', entries, lastFetchedAtMs: NOW, hasSettled: true };
}

function tokenPricesState(entries: TokenPriceMap): {
  status: PricesState['status'];
  entries: TokenPriceMap;
} {
  return { status: 'ready', entries };
}

function seedAlert(alert: PriceAlert): void {
  globalThis.localStorage.setItem(
    PRICE_ALERTS_KEY,
    JSON.stringify({ version: 1, alerts: [alert] }),
  );
}

function ethAlert(overrides: Partial<PriceAlert> = {}): PriceAlert {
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

const EMPTY_PRICES = pricesState({} as PriceMap);
const EMPTY_TOKENS = tokenPricesState({});

describe('checkPriceAlerts', () => {
  beforeEach(() => {
    globalThis.localStorage.clear();
    mockedToastSuccess.mockClear();
  });

  afterEach(() => {
    globalThis.localStorage.clear();
  });

  it('fires a native alert on a fresh crossing and persists the firing', () => {
    // 1A-F13: the alert starts armed on the off side ('below') — a
    // never-armed alert arms silently on its first evaluation and a
    // crossing that predates the alert never fires.
    seedAlert(ethAlert({ lastNotifiedSide: 'below' }));
    const notify = vi.fn();
    const fired = checkPriceAlerts(
      pricesState({ eth: freshEntry('150') } as PriceMap),
      EMPTY_TOKENS,
      NOW,
      notify,
    );
    expect(fired).toHaveLength(1);
    expect(fired[0]?.priceUsd).toBe(150);
    expect(notify).toHaveBeenCalledTimes(1);
    const stored = readPriceAlerts();
    expect(stored[0]?.lastFiredAtMs).toBe(NOW);
    expect(stored[0]?.lastFiredPriceUsd).toBe(150);
    expect(stored[0]?.lastNotifiedSide).toBe('above');
  });

  it('does not fire twice for the same crossing (StrictMode-safe)', () => {
    seedAlert(ethAlert({ lastNotifiedSide: 'below' }));
    const notify = vi.fn();
    const state = pricesState({ eth: freshEntry('150') } as PriceMap);
    checkPriceAlerts(state, EMPTY_TOKENS, NOW, notify);
    const second = checkPriceAlerts(state, EMPTY_TOKENS, NOW + 1000, notify);
    expect(second).toHaveLength(0);
    expect(notify).toHaveBeenCalledTimes(1);
  });

  it('re-arms and fires again on the next crossing', () => {
    seedAlert(ethAlert({ lastNotifiedSide: 'below' }));
    const notify = vi.fn();
    const state = (price: string) =>
      pricesState({ eth: freshEntry(price) } as PriceMap);
    checkPriceAlerts(state('150'), EMPTY_TOKENS, NOW, notify);
    checkPriceAlerts(state('90'), EMPTY_TOKENS, NOW + 60_000, notify);
    const third = checkPriceAlerts(state('120'), EMPTY_TOKENS, NOW + 120_000, notify);
    expect(third).toHaveLength(1);
    expect(notify).toHaveBeenCalledTimes(2);
  });

  it('fires a token alert from the token feed', () => {
    seedAlert(
      ethAlert({
        id: 'alert-token',
        target: {
          kind: 'token',
          chain: 'eth',
          contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
          symbol: 'USDC',
          name: 'USD Coin',
        },
        direction: 'below',
        thresholdUsd: 0.99,
        // 1A-F13: armed on the off side ('above') — the price is
        // already below the threshold, so it fires only as a crossing
        // from the armed side.
        lastNotifiedSide: 'above',
      }),
    );
    const notify = vi.fn();
    const fired = checkPriceAlerts(
      EMPTY_PRICES,
      tokenPricesState({
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': freshEntry('0.98'),
      }),
      NOW,
      notify,
    );
    expect(fired).toHaveLength(1);
    expect(notify).toHaveBeenCalledTimes(1);
  });

  it('does nothing when neither feed is ready', () => {
    seedAlert(ethAlert());
    const notify = vi.fn();
    const fired = checkPriceAlerts(
      { status: 'idle', entries: {} as PriceMap, lastFetchedAtMs: null, hasSettled: false },
      { status: 'idle', entries: {} },
      NOW,
      notify,
    );
    expect(fired).toHaveLength(0);
    expect(notify).not.toHaveBeenCalled();
  });

  it('does nothing with no alerts stored', () => {
    const notify = vi.fn();
    const fired = checkPriceAlerts(
      pricesState({ eth: freshEntry('150') } as PriceMap),
      EMPTY_TOKENS,
      NOW,
      notify,
    );
    expect(fired).toHaveLength(0);
    expect(notify).not.toHaveBeenCalled();
  });

  it('does not fire on an expired quote', () => {
    seedAlert(ethAlert());
    const notify = vi.fn();
    const quote = {
      chain: 'eth' as const,
      assetId: 'ethereum',
      providerAssetId: 'ethereum',
      usdPrice: '150',
      providerUpdatedAtMs: NOW,
      fetchedAtMs: NOW,
      source: 'CoinGecko' as const,
    };
    const fired = checkPriceAlerts(
      pricesState({ eth: { status: 'expired', quote } } as PriceMap),
      EMPTY_TOKENS,
      NOW,
      notify,
    );
    expect(fired).toHaveLength(0);
    expect(notify).not.toHaveBeenCalled();
    expect(readPriceAlerts()[0]?.lastFiredAtMs).toBeNull();
  });

  it('does not write storage when nothing changed', () => {
    // 1A-F13: the alert starts armed on the side the price is on, so
    // this evaluation changes nothing — a fresh (never-armed) alert
    // would write the arming itself. See the arming test below.
    seedAlert(ethAlert({ lastNotifiedSide: 'below' }));
    const before = globalThis.localStorage.getItem(PRICE_ALERTS_KEY);
    checkPriceAlerts(
      pricesState({ eth: freshEntry('50') } as PriceMap),
      EMPTY_TOKENS,
      NOW,
      vi.fn(),
    );
    expect(globalThis.localStorage.getItem(PRICE_ALERTS_KEY)).toBe(before);
  });

  it('arms a fresh alert silently on the first evaluation (1A-F13)', () => {
    seedAlert(ethAlert());
    const notify = vi.fn();
    const fired = checkPriceAlerts(
      pricesState({ eth: freshEntry('150') } as PriceMap),
      EMPTY_TOKENS,
      NOW,
      notify,
    );
    // The price is already past the threshold, but the alert never
    // saw the other side — it arms, it does not fire.
    expect(fired).toHaveLength(0);
    expect(notify).not.toHaveBeenCalled();
    expect(readPriceAlerts()[0]?.lastNotifiedSide).toBe('above');
  });
});

describe('notifyPriceAlert', () => {
  beforeEach(() => {
    mockedToastSuccess.mockClear();
  });

  it('always toasts, with a message naming the asset and both prices', () => {
    notifyPriceAlert({
      alert: ethAlert({ lastFiredAtMs: NOW, lastFiredPriceUsd: 150, lastNotifiedSide: 'above' }),
      priceUsd: 150,
    });
    expect(mockedToastSuccess).toHaveBeenCalledTimes(1);
    const message = mockedToastSuccess.mock.calls[0]?.[0] as string;
    expect(message).toContain('ETH (Ethereum)');
    expect(message).toContain('above $100.00');
    expect(message).toContain('now $150.00');
    expect(mockedToastSuccess.mock.calls[0]?.[1]).toEqual({ durationMs: 0 });
  });

  it('also raises a system notification when permission is granted', () => {
    const constructed: Array<{ title: string; body?: string; tag?: string }> =
      [];
    const NotificationStub = class {
      static permission: NotificationPermission = 'granted';
      constructor(
        title: string,
        options?: { body?: string; tag?: string },
      ) {
        constructed.push({
          title,
          body: options?.body,
          tag: options?.tag,
        });
      }
      static requestPermission = async (): Promise<NotificationPermission> =>
        'granted';
    };
    const previous = globalRecord().Notification;
    globalRecord().Notification = NotificationStub;
    try {
      notifyPriceAlert({
        alert: ethAlert(),
        priceUsd: 150,
      });
      expect(constructed).toHaveLength(1);
      expect(constructed[0]?.title).toBe('Bawa price alert');
      expect(constructed[0]?.body).toContain('ETH (Ethereum)');
      // 1B-F16: tagged per alert, so a repeat replaces the previous
      // notification for the same alert instead of stacking.
      expect(constructed[0]?.tag).toBe('bawa-price-alert-alert-1');
    } finally {
      if (previous === undefined) {
        delete globalRecord().Notification;
      } else {
        globalRecord().Notification = previous;
      }
    }
  });
});

describe('notification permission helpers', () => {
  const previousDescriptor = Object.getOwnPropertyDescriptor(
    globalThis,
    'Notification',
  );

  afterEach(() => {
    if (previousDescriptor === undefined) {
      delete globalRecord().Notification;
    } else {
      Object.defineProperty(globalThis, 'Notification', previousDescriptor);
    }
  });

  it('reports unsupported where the API does not exist', () => {
    delete globalRecord().Notification;
    expect(getNotificationPermission()).toBe('unsupported');
  });

  it('reports the current permission and requests it', async () => {
    const NotificationStub = class {
      static permission: NotificationPermission = 'default';
      static requestPermission = vi.fn(
        async (): Promise<NotificationPermission> => 'granted',
      );
    };
    globalRecord().Notification = NotificationStub;
    expect(getNotificationPermission()).toBe('default');
    await expect(requestNotificationPermission()).resolves.toBe('granted');
    expect(NotificationStub.requestPermission).toHaveBeenCalledTimes(1);
  });

  it('does not request when already denied', async () => {
    const requestPermission = vi.fn(
      async (): Promise<NotificationPermission> => 'granted',
    );
    const NotificationStub = class {
      static permission: NotificationPermission = 'denied';
      static requestPermission = requestPermission;
    };
    globalRecord().Notification = NotificationStub;
    await expect(requestNotificationPermission()).resolves.toBe('denied');
    expect(requestPermission).not.toHaveBeenCalled();
  });
});
