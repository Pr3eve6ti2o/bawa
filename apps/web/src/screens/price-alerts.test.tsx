// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { PriceAlertsScreen } from './price-alerts';
import { useLivePrices } from './use-live-prices';
import { useWallet } from '../state/wallet-context';
import {
  evaluatePriceAlerts,
  readPriceAlerts,
} from '../wallet/price-alerts';
import type { PriceEntry, PriceMap, PricesState } from '../wallet/prices';
import type { TokenPriceMap } from '../wallet/token-prices';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

vi.mock('./use-live-prices', () => ({
  useLivePrices: vi.fn(),
  usePriceFeedAutoRefresh: vi.fn(),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

/** The global object as a plain record, so tests can stub and restore
    the Notification constructor without fighting lib.dom's required
    typing for it. */
function globalRecord(): Record<string, unknown> {
  return globalThis as unknown as Record<string, unknown>;
}

// The screen reads the live clock (Date.now) for freshness, so the
// fixture quotes are stamped at the real now — a fixed far-future or
// far-past stamp would read expired and the screen would show
// "Price unavailable".
const NOW = Date.now();

function freshEntry(price: string): PriceEntry {
  return {
    status: 'fresh',
    quote: {
      chain: 'eth',
      assetId: 'ethereum',
      providerAssetId: 'ethereum',
      usdPrice: price,
      providerUpdatedAtMs: NOW,
      fetchedAtMs: NOW,
      source: 'CoinGecko',
    },
  };
}

function mockPrices(
  price: string,
  nativeAt: number = NOW,
  tokenAt: number = NOW,
): void {
  vi.mocked(useLivePrices).mockReturnValue({
    pricesState: {
      status: 'ready',
      entries: { eth: freshEntry(price) } as PriceMap,
      lastFetchedAtMs: nativeAt,
      hasSettled: true,
    } satisfies PricesState,
    pricesLoading: false,
    refreshPrices: vi.fn(),
    tokenPricesState: {
      status: 'ready',
      entries: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': freshEntry('1.00'),
      } as TokenPriceMap,
      lastFetchedAtMs: tokenAt,
    },
    tokenPricesLoading: false,
    refreshTokenPrices: vi.fn(),
    tokenList: [],
  } as unknown as ReturnType<typeof useLivePrices>);
}

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  if (!button) throw new Error('button not found: ' + text);
  return button as HTMLButtonElement;
}

async function mountScreen(initialEntry = '/alerts') {
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={[initialEntry]}>
        <PriceAlertsScreen />
      </MemoryRouter>,
    );
  });
  return {
    div,
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

async function createEthAlert(
  div: HTMLDivElement,
  threshold: string,
): Promise<void> {
  const input = div.querySelector(
    '#price-alert-threshold',
  ) as HTMLInputElement;
  await act(async () => {
    setInputValue(input, threshold);
  });
  await act(async () => {
    findButton(div, 'Add alert').click();
  });
}

describe('PriceAlertsScreen', () => {
  beforeEach(() => {
    window.localStorage.clear();
    vi.mocked(useWallet).mockReturnValue({
      customTokens: [],
    } as unknown as ReturnType<typeof useWallet>);
    mockPrices('2500');
  });

  afterEach(() => {
    window.localStorage.clear();
    vi.clearAllMocks();
  });

  it('states the foreground-only limit and shows the empty state', async () => {
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Only while Bawa is open.');
      expect(mounted.div.textContent).toContain('No alerts yet');
      expect(mounted.div.textContent).toContain('Now $2,500.00');
    } finally {
      await mounted.cleanup();
    }
  });

  it('puts the alert form above the Notifications line so the token picker clears the bottom nav (Deep Audit 5, C-N3)', async () => {
    // C-N3: Notifications sat above the form, pushing the token
    // picker chips to the fold. The form is the primary action, so
    // it comes first; jsdom has no layout, so the order is asserted
    // on document position. Text diet: no card titles — the submit
    // button and the notifications line mark the two blocks.
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      const formIdx = text.indexOf('Add alert');
      const notifIdx = text.indexOf('Notifications');
      expect(formIdx).toBeGreaterThanOrEqual(0);
      expect(notifIdx).toBeGreaterThanOrEqual(0);
      expect(formIdx).toBeLessThan(notifIdx);
      expect(text).not.toContain('Watch a price');
    } finally {
      await mounted.cleanup();
    }
  });

  it('creates a native alert and stores it', async () => {
    const mounted = await mountScreen();
    try {
      await createEthAlert(mounted.div, '3000');
      expect(mounted.div.textContent).toContain('ETH (Ethereum)');
      expect(mounted.div.textContent).toContain('Above $3,000.00');
      expect(mounted.div.textContent).not.toContain('Never fired');
      // Lane G6 (F2): the status note wraps whole words — break-all
      // split "told" mid-word at 390px.
      const note = [...mounted.div.querySelectorAll('[role="status"]')].find(
        (el) => el.textContent?.includes('Watching ETH'),
      ) as HTMLElement | undefined;
      expect(note).toBeDefined();
      expect(note?.className).toContain('break-words');
      expect(note?.className).not.toContain('break-all');
      const stored = readPriceAlerts();
      expect(stored).toHaveLength(1);
      expect(stored[0]?.target).toEqual({ kind: 'native', chain: 'eth' });
      expect(stored[0]?.thresholdUsd).toBe(3000);
      expect(stored[0]?.enabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('an alert created while the price is already past its threshold does not fire at once', async () => {
    // L-11: ETH is $2,500 in the fixture. An "above $2,000" alert is
    // already past its threshold at creation — it must start armed on
    // the above side and fire only on the next fresh crossing.
    const mounted = await mountScreen();
    try {
      await createEthAlert(mounted.div, '2000');
      const stored = readPriceAlerts();
      expect(stored).toHaveLength(1);
      expect(stored[0]?.lastNotifiedSide).toBe('above');
      const nowMs = Date.now();
      // Still above: no fire.
      expect(
        evaluatePriceAlerts(stored, () => 2500, nowMs).fired,
      ).toHaveLength(0);
      // Dips below and re-arms, still no fire.
      const rearmed = evaluatePriceAlerts(stored, () => 1900, nowMs).next;
      // 1A-F13 fallout: re-arm records the side last seen ('below'),
      // not null — null means "never evaluated", and this alert has
      // been evaluated. (The old expectation predates the F13 model.)
      expect(rearmed[0]?.lastNotifiedSide).toBe('below');
      // Crosses up again: fires exactly once.
      const crossed = evaluatePriceAlerts(rearmed, () => 2100, nowMs);
      expect(crossed.fired).toHaveLength(1);
      expect(crossed.fired[0]?.priceUsd).toBe(2100);
    } finally {
      await mounted.cleanup();
    }
  });

  it('creates a token alert from the asset buttons', async () => {
    const mounted = await mountScreen();
    try {
      await act(async () => {
        findButton(mounted.div, 'USDC').click();
      });
      await createEthAlert(mounted.div, '0.99');
      expect(mounted.div.textContent).toContain('USDC on Ethereum');
      const stored = readPriceAlerts();
      expect(stored).toHaveLength(1);
      expect(stored[0]?.target).toEqual({
        kind: 'token',
        chain: 'eth',
        contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        symbol: 'USDC',
        name: 'USD Coin',
      });
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the watched feed check time, not always the native feed (1B-F29)', async () => {
    // Times are taken at test time, not module load: the label is a
    // duration from now (S8-02c), so a stale module NOW would drift
    // it into another band.
    const nativeAt = Date.now() - 60_000;
    const tokenAt = Date.now();
    mockPrices('2500', nativeAt, tokenAt);
    const mounted = await mountScreen();
    try {
      // Watching the native asset: the native feed's check, as a duration.
      expect(mounted.div.textContent).toContain('· 1 minute ago.');
      expect(mounted.div.textContent).not.toContain('Prices checked');
      await act(async () => {
        findButton(mounted.div, 'USDC').click();
      });
      // Watching the token: the token feed's check, not the native one.
      expect(mounted.div.textContent).toContain('· just now.');
      expect(mounted.div.textContent).not.toContain('1 minute ago.');
      expect(mounted.div.textContent).not.toContain('Prices checked');
    } finally {
      await mounted.cleanup();
    }
  });

  it('links "add one from Assets" to /assets (1B-F30)', async () => {
    const mounted = await mountScreen('/alerts?asset=native:btc');
    try {
      const note = [...mounted.div.querySelectorAll('p')].find((p) =>
        p.textContent?.includes('No other tokens on this chain — add in'),
      );
      expect(note).not.toBeUndefined();
      const link = note?.querySelector('a[href="/assets"]');
      expect(link?.textContent).toBe('Assets');
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects an empty threshold and a duplicate alert', async () => {
    const mounted = await mountScreen();
    try {
      await act(async () => {
        findButton(mounted.div, 'Add alert').click();
      });
      expect(mounted.div.textContent).toContain('Enter a price as a number');
      await createEthAlert(mounted.div, '3000');
      await createEthAlert(mounted.div, '3000');
      expect(mounted.div.textContent).toContain('already watch');
      expect(readPriceAlerts()).toHaveLength(1);
      // Iter75: a different price is refused by the
      // one-per-asset-and-direction limit, and says so.
      await createEthAlert(mounted.div, '3500');
      expect(mounted.div.textContent).toContain(
        'One above alert per asset',
      );
      expect(readPriceAlerts()).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('edits, pauses, resumes and deletes an alert', async () => {
    const mounted = await mountScreen();
    try {
      await createEthAlert(mounted.div, '3000');
      await act(async () => {
        findButton(mounted.div, 'Edit').click();
      });
      const input = mounted.div.querySelector(
        '#price-alert-threshold',
      ) as HTMLInputElement;
      expect(input.value).toBe('3000');
      await act(async () => {
        setInputValue(input, '3500');
      });
      await act(async () => {
        findButton(mounted.div, 'Save changes').click();
      });
      expect(mounted.div.textContent).toContain('Above $3,500.00');
      expect(readPriceAlerts()[0]?.thresholdUsd).toBe(3500);

      await act(async () => {
        findButton(mounted.div, 'Pause').click();
      });
      expect(readPriceAlerts()[0]?.enabled).toBe(false);
      // No On/Paused chip (text diet): the Resume button + note say it.
      expect(findButton(mounted.div, 'Resume')).toBeDefined();
      expect(mounted.div.textContent).toContain('alerts paused.');
      await act(async () => {
        findButton(mounted.div, 'Resume').click();
      });
      expect(readPriceAlerts()[0]?.enabled).toBe(true);

      await act(async () => {
        findButton(mounted.div, 'Remove').click();
      });
      expect(readPriceAlerts()).toHaveLength(1);
      await act(async () => {
        findButton(mounted.div, 'Confirm remove').click();
      });
      expect(readPriceAlerts()).toHaveLength(0);
      expect(mounted.div.textContent).toContain('No alerts yet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('prefills the asset from the ?asset= deep link', async () => {
    const mounted = await mountScreen(
      '/alerts?asset=token:eth:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    );
    try {
      const usdc = findButton(mounted.div, 'USDC');
      expect(usdc.getAttribute('aria-pressed')).toBe('true');
      await createEthAlert(mounted.div, '1.01');
      expect(readPriceAlerts()[0]?.target).toEqual({
        kind: 'token',
        chain: 'eth',
        contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        symbol: 'USDC',
        name: 'USD Coin',
      });
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers browser notifications when permission is still default', async () => {
    const requestPermission = vi.fn(
      async (): Promise<NotificationPermission> => 'granted',
    );
    const NotificationStub = class {
      static permission: NotificationPermission = 'default';
      static requestPermission = requestPermission;
    };
    const previous = globalRecord().Notification;
    globalRecord().Notification = NotificationStub;
    try {
      const mounted = await mountScreen();
      try {
        await act(async () => {
          findButton(mounted.div, 'Enable').click();
        });
        expect(requestPermission).toHaveBeenCalledTimes(1);
        expect(mounted.div.textContent).toContain(
          'Browser notifications on',
        );
      } finally {
        await mounted.cleanup();
      }
    } finally {
      if (previous === undefined) {
        delete globalRecord().Notification;
      } else {
        globalRecord().Notification = previous;
      }
    }
  });

  it('keeps the alert when delete is armed then kept (Batch 8)', async () => {
    const mounted = await mountScreen();
    try {
      await createEthAlert(mounted.div, '3000');
      await act(async () => {
        findButton(mounted.div, 'Remove').click();
      });
      expect(readPriceAlerts()).toHaveLength(1);
      await act(async () => {
        findButton(mounted.div, 'Keep').click();
      });
      expect(readPriceAlerts()).toHaveLength(1);
      expect(mounted.div.textContent).not.toContain('Confirm remove');
    } finally {
      await mounted.cleanup();
    }
  });
});
