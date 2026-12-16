// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { PriceChart, isChartStale } from './price-chart';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// TEST-DATA-006 (rule: the chart plots real CoinGecko history only —
// loading is a skeleton, a missing id / degenerate payload / failed
// fetch is an honest state, never invented points).
describe('price chart', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    // The persisted last-good chart cache must not leak between
    // cases (each case stubs its own fetch).
    try {
      const keys: string[] = [];
      for (let i = 0; i < localStorage.length; i += 1) {
        const key = localStorage.key(i);
        if (key !== null && key.startsWith('bawa:chart-cache:')) {
          keys.push(key);
        }
      }
      keys.forEach((key) => localStorage.removeItem(key));
    } catch {
      // No storage in this environment.
    }
  });

  async function mountChart(coingeckoId: string | null) {
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    await act(async () => {
      root.render(<PriceChart coingeckoId={coingeckoId} label="Bitcoin" />);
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

  async function flush() {
    // Eight ticks: the chart fetch is now a chain (CoinGecko, then
    // the Coinbase candles fallback on a 429, then the state update),
    // and each link settles on its own microtask. The markets-stats
    // call rides beside it on the same ticks.
    await act(async () => {
      for (let index = 0; index < 8; index += 1) {
        await Promise.resolve();
      }
    });
  }

  function historyPayload() {
    return {
      prices: [
        [1000, 60000],
        [2000, 61000],
        [3000, 62683],
      ],
    };
  }

  function marketsPayload() {
    return [
      {
        current_price: 62683,
        high_24h: 63000,
        low_24h: 59000,
        total_volume: 12345678901,
        market_cap: 750000000000,
      },
    ];
  }

  function clickInterval(div: HTMLElement, ariaLabel: string) {
    const button = div.querySelector(
      `button[aria-label="${ariaLabel}"]`,
    ) as HTMLButtonElement | null;
    expect(button).not.toBeNull();
    button?.click();
  }

  it('shows a skeleton while the history loads', async () => {
    const fetchStub = vi.fn(() => new Promise<Response>(() => {}));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      // Mount makes two calls: the chart history and the markets
      // stats beside it.
      expect(fetchStub).toHaveBeenCalledTimes(2);
      expect(div.textContent).toContain('Loading price chart…');
      expect(div.querySelector('polyline')).toBeNull();
      // S2: the interval control renders while loading, default 7D.
      const group = div.querySelector(
        '[role="group"][aria-label="Chart interval"]',
      );
      expect(group).not.toBeNull();
      expect(group?.querySelectorAll('button').length).toBe(4);
      expect(
        div
          .querySelector('button[aria-label="Last 7 days"]')
          ?.getAttribute('aria-pressed'),
      ).toBe('true');
    } finally {
      await cleanup();
    }
  });

  it('S4-01: renders the range switcher as one segmented control with a 280 px plot', async () => {
    // Research digest: one main chart, 280–360 tall, and the range
    // switcher as a segmented control — one joined strip, not four
    // separate buttons.
    const fetchStub = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => historyPayload(),
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const group = div.querySelector(
        '[role="group"][aria-label="Chart interval"]',
      );
      expect(group).not.toBeNull();
      expect(group?.querySelectorAll('button').length).toBe(4);
      expect(group?.className).toContain('rounded-flat');
      expect(group?.className).toContain('border');
      const buttons = [...(group?.querySelectorAll('button') ?? [])];
      for (const button of buttons) {
        // Joined strip: the buttons carry no rounded box of their
        // own — the group's single border is the control's edge.
        expect(button.className).not.toContain('rounded-flat');
      }
      const svg = div.querySelector('svg');
      expect(svg).not.toBeNull();
      expect(svg?.getAttribute('class')).toContain('h-[280px]');
    } finally {
      await cleanup();
    }
  });

  it('plots real history points with the 7-day movement', async () => {
    const fetchStub = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => historyPayload(),
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const polyline = div.querySelector('polyline');
      expect(polyline).not.toBeNull();
      expect(polyline?.getAttribute('points')?.split(' ').length).toBe(3);
      expect(div.textContent).toContain('$60,000.00');
      expect(div.textContent).toContain('$62,683.00');
      expect(div.textContent).toContain('+4.47% over 7 days');
      // F5 (polish, D3): the range parenthetical never splits across
      // lines ("7 / days") — it rides in one nowrap span. Lane 2B:
      // the price pair is a nowrap span of its own, and the space
      // before the parenthetical sits outside it, so the line can
      // break between the pair and the parenthetical instead of
      // after "→" (the 1Y Coinbase line ran 45 px past 390 px).
      const summary = [...div.querySelectorAll('p')].find((p) =>
        p.textContent?.includes('over 7 days'),
      );
      // S2: the parenthetical carries the direction glyph now.
      const nowrapSpans = summary?.querySelectorAll(
        'span.whitespace-nowrap',
      );
      expect(nowrapSpans?.[0]?.textContent).toBe(
        '$60,000.00 → $62,683.00',
      );
      expect(nowrapSpans?.[1]?.textContent).toBe(
        '(+4.47% over 7 days)',
      );
      // S2: the footer names the fetch time as well as the source.
      expect(div.textContent).toContain('Updated');
      expect(div.textContent).toContain('· CoinGecko');
    } finally {
      await cleanup();
    }
  });

  it('shows an honest rate-limit state, never invented points', async () => {
    const fetchStub = vi.fn(async () => ({
      ok: false,
      status: 429,
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.querySelector('polyline')).toBeNull();
      expect(div.textContent).toContain('rate-limiting charts');
      expect(div.textContent).not.toContain('in a minute');
    } finally {
      await cleanup();
    }
  });

  it('offers a Retry on a failed chart that refetches the chart only', async () => {
    // P0-6: the chart error said "try again" with nothing to tap.
    // The first fetch fails (rate limit); Retry refetches and the
    // chart plots. No other screen state is touched. The mount
    // itself makes three calls (CoinGecko, the markets stats beside
    // it, then the Coinbase candles fallback — all 429 here), so
    // the Retry adds two more (chart + stats).
    const calls: string[] = [];
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      calls.push(String(url));
      return {
        ok: false,
        status: 429,
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.textContent).toContain('rate-limiting charts');
      expect(calls).toContain(
        'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=3600',
      );
      const retry = Array.from(div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Retry',
      );
      expect(retry).not.toBeUndefined();
      fetchStub.mockImplementation(async (url: RequestInfo | URL) => {
        calls.push(String(url));
        return {
          ok: true,
          status: 200,
          json: async () => historyPayload(),
          headers: { get: (): string | null => null },
        };
      });
      await act(async () => {
        retry?.click();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
      });
      await flush();
      expect(fetchStub).toHaveBeenCalledTimes(5);
      expect(div.querySelector('polyline')).not.toBeNull();
      expect(div.textContent).toContain('$60,000.00');
    } finally {
      await cleanup();
    }
  });

  it('plots Coinbase fallback candles and names the source when CoinGecko rate-limits', async () => {
    // Chart reliability fix (2026-11-28): the 429 that used to be a
    // coin flip now serves daily closes from Coinbase instead.
    const nowSec = Math.floor(Date.now() / 1000);
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('api.exchange.coinbase.com')) {
        return {
          ok: true,
          status: 200,
          json: async () => [
            [nowSec, 61000, 63000, 62000, 62683, 1234],
            [nowSec - 86_400, 60000, 61500, 61000, 61000, 1234],
            [nowSec - 2 * 86_400, 59000, 60500, 60000, 60000, 1234],
          ],
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: false,
        status: 429,
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.querySelector('polyline')).not.toBeNull();
      expect(div.textContent).toContain('$60,000.00');
      expect(div.textContent).toContain('$62,683.00');
      expect(div.textContent).toContain('· Coinbase');
      // S2: the markets call 429'd too, so the rail falls back to
      // the plotted window's own range, labelled with the window.
      expect(div.textContent).toContain('High (7 days)');
      expect(div.textContent).toContain('Low (7 days)');
    } finally {
      await cleanup();
    }
  });

  it('offers no Retry when there is no CoinGecko id to fetch', async () => {
    const fetchStub = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ prices: [] }),
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart(null);
    try {
      await flush();
      expect(fetchStub).not.toHaveBeenCalled();
      expect(div.querySelector('polyline')).toBeNull();
      expect(div.textContent).toContain('No chart data yet.');
      // P0-6: no id means nothing to refetch, so no Retry either.
      expect(
        Array.from(div.querySelectorAll('button')).find(
          (button) => button.textContent === 'Retry',
        ),
      ).toBeUndefined();
    } finally {
      await cleanup();
    }
  });

  it('shows no-chart-data for a single-point payload', async () => {
    const fetchStub = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ prices: [[1000, 60000]] }),
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.querySelector('polyline')).toBeNull();
      expect(div.textContent).toContain('No chart data yet.');
    } finally {
      await cleanup();
    }
  });

  it('fetches the selected interval and caches it across toggles', async () => {
    // S2: 24H/7D/30D/1Y each cost one market_chart call; toggling
    // back to an interval already fetched serves the cache.
    const chartCalls: string[] = [];
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      if (urlString.includes('market_chart')) {
        chartCalls.push(urlString);
        return {
          ok: true,
          status: 200,
          json: async () => historyPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => marketsPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(chartCalls).toHaveLength(1);
      expect(chartCalls[0]).toContain('days=7');
      await act(async () => {
        clickInterval(div, 'Last 30 days');
      });
      await flush();
      expect(chartCalls).toHaveLength(2);
      expect(chartCalls[1]).toContain('days=30');
      expect(div.textContent).toContain('Price · 30 days');
      await act(async () => {
        clickInterval(div, 'Last 24 hours');
      });
      await flush();
      expect(chartCalls).toHaveLength(3);
      expect(chartCalls[2]).toContain('days=1');
      expect(div.textContent).toContain('Price · 24 hours');
      await act(async () => {
        clickInterval(div, 'Last 1 year');
      });
      await flush();
      expect(chartCalls).toHaveLength(4);
      expect(chartCalls[3]).toContain('days=365');
      expect(div.textContent).toContain('Price · 1 year');
      // Back to 7D: served from the cache, no new chart call.
      await act(async () => {
        clickInterval(div, 'Last 7 days');
      });
      await flush();
      expect(chartCalls).toHaveLength(4);
      expect(div.textContent).toContain('Price · 7 days');
    } finally {
      await cleanup();
    }
  });

  it('falls back to hourly Coinbase candles for 24H instead of a two-point line', async () => {
    // S4-02: the S2 no-fallback-for-24H rule is retired — its
    // "daily closes" premise died when Lane 2A made the Coinbase
    // granularity follow the window. A 24H CoinGecko 429 now serves
    // hourly candles (7 in this fixture, 24 live) and plots them,
    // naming the source — the same recovery every other window has.
    const nowSec = Math.floor(Date.now() / 1000);
    const calls: string[] = [];
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('api.exchange.coinbase.com')) {
        // Hourly closes, newest first — the 24H fallback grain.
        return {
          ok: true,
          status: 200,
          json: async () => [
            [nowSec, 61000, 63000, 62000, 62683, 1234],
            [nowSec - 3600, 60000, 61500, 61000, 62000, 1234],
            [nowSec - 2 * 3600, 59000, 60500, 60000, 61000, 1234],
            [nowSec - 3 * 3600, 58500, 60000, 59500, 60000, 1234],
            [nowSec - 4 * 3600, 58000, 59500, 59000, 59500, 1234],
            [nowSec - 5 * 3600, 57500, 59000, 58500, 59000, 1234],
            [nowSec - 6 * 3600, 57000, 58500, 58000, 58500, 1234],
          ],
          headers: { get: (): string | null => null },
        };
      }
      if (urlString.includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: false,
        status: 429,
        headers: {
          get: (): string | null => null,
        },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      // The 7D mount plots from Coinbase (CoinGecko 429'd): one
      // Coinbase call so far, and the 24H switch adds exactly one
      // more — the hourly fallback for the day.
      const coinbaseCallsAtMount = calls.filter((url) =>
        url.includes('api.exchange.coinbase.com'),
      ).length;
      expect(coinbaseCallsAtMount).toBe(1);
      expect(div.querySelector('polyline')).not.toBeNull();
      await act(async () => {
        clickInterval(div, 'Last 24 hours');
      });
      await flush();
      expect(div.querySelector('polyline')).not.toBeNull();
      expect(div.textContent).toContain('· Coinbase');
      expect(div.textContent).not.toContain('rate-limiting charts');
      expect(
        calls.filter((url) =>
          url.includes('api.exchange.coinbase.com'),
        ).length,
      ).toBe(coinbaseCallsAtMount + 1);
      expect(
        calls.filter((url) =>
          url.includes(
            'api.exchange.coinbase.com/products/BTC-USD/candles?granularity=3600',
          ),
        ).length,
      ).toBe(2);
      expect(
        calls.filter((url) => url.includes('market_chart?')).length,
      ).toBeGreaterThan(0);
      expect(
        calls.filter((url) => url.includes('days=1')).length,
      ).toBe(1);
    } finally {
      await cleanup();
    }
  });

  it('S4-02: plots DefiLlama samples for USDC 24H when CoinGecko rate-limits and Coinbase has no product', async () => {
    // The hunt's S9-F02, at the component: USDC 24H failed while
    // 7D worked, because the 24H interval had no fallback and
    // Coinbase has no USDC candles at any window. DefiLlama serves
    // both windows here (replaced the dead Bitstamp leg 2026-12-14).
    const nowSec = Math.floor(Date.now() / 1000);
    const calls: string[] = [];
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('coins.llama.fi')) {
        const step = urlString.includes('period=5m') ? 300 : 3600;
        const count = step === 300 ? 288 : 24;
        const prices = Array.from({ length: count }, (_, index) => ({
          timestamp: nowSec - (count - 1 - index) * step,
          price: 0.9995 + index * 0.000001,
        }));
        return {
          ok: true,
          status: 200,
          json: async () => ({
            coins: {
              'coingecko:usd-coin': {
                symbol: 'USDC',
                confidence: 0.99,
                prices,
              },
            },
          }),
          headers: { get: (): string | null => null },
        };
      }
      if (urlString.includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: false,
        status: 429,
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('usd-coin');
    try {
      await flush();
      // 7D served by DefiLlama (Coinbase has no USDC product).
      expect(div.querySelector('polyline')).not.toBeNull();
      expect(div.textContent).toContain('· DefiLlama');
      await act(async () => {
        clickInterval(div, 'Last 24 hours');
      });
      await flush();
      expect(div.querySelector('polyline')).not.toBeNull();
      expect(div.textContent).toContain('· DefiLlama');
      expect(div.textContent).not.toContain('rate-limiting charts');
      expect(
        calls.some((url) => url.includes('api.exchange.coinbase.com')),
      ).toBe(false);
      expect(
        calls.filter((url) => url.includes('coins.llama.fi')),
      ).toHaveLength(2);
    } finally {
      await cleanup();
    }
  });

  it('shows 24h market stats in the rail when the markets call serves', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.textContent).toContain('24h High');
      expect(div.textContent).toContain('$63,000.00');
      expect(div.textContent).toContain('24h Low');
      expect(div.textContent).toContain('$59,000.00');
      expect(div.textContent).toContain('24h Volume');
      expect(div.textContent).toContain('$12.3B');
      expect(div.textContent).toContain('Market cap');
      expect(div.textContent).toContain('$750B');
    } finally {
      await cleanup();
    }
  });

  it('taps the chart to inspect a point, and taps again to clear it', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.textContent).toContain('Hover or tap a point.');
      const svg = div.querySelector('svg');
      if (svg === null) throw new Error('no chart svg');
      // jsdom lays the svg out at zero size; stub the rect so a tap
      // at the right edge picks the last point.
      svg.getBoundingClientRect = () =>
        ({
          left: 0,
          top: 0,
          width: 640,
          height: 180,
          right: 640,
          bottom: 180,
          x: 0,
          y: 0,
          toJSON: () => ({}),
        }) as DOMRect;
      // Lane 2B: a tap is pointerdown + pointerup with no move —
      // selecting happens on pointerup, so a scroll drag starting
      // on the plot inspects no point (see the drag test below).
      const tapAt = (clientX: number) => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX }),
        );
        svg.dispatchEvent(
          new MouseEvent('pointerup', { bubbles: true, clientX }),
        );
      };
      await act(async () => {
        tapAt(640);
      });
      expect(div.textContent).toContain('$62,683.00');
      expect(div.textContent).not.toContain('Hover or tap a point.');
      expect(div.querySelector('circle[r="5"]')).not.toBeNull();
      await act(async () => {
        tapAt(640);
      });
      expect(div.textContent).toContain('Hover or tap a point.');
      expect(div.querySelector('circle[r="5"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('a scroll drag starting on the plot inspects no point', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const svg = div.querySelector('svg');
      if (svg === null) throw new Error('no chart svg');
      svg.getBoundingClientRect = () =>
        ({
          left: 0,
          top: 0,
          width: 640,
          height: 180,
          right: 640,
          bottom: 180,
          x: 0,
          y: 0,
          toJSON: () => ({}),
        }) as DOMRect;
      // A touch drag: down on the plot, move 90 px, release.
      await act(async () => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', {
            bubbles: true,
            clientX: 320,
            clientY: 90,
          }),
        );
        svg.dispatchEvent(
          new MouseEvent('pointermove', {
            bubbles: true,
            clientX: 320,
            clientY: 180,
          }),
        );
        svg.dispatchEvent(
          new MouseEvent('pointerup', {
            bubbles: true,
            clientX: 320,
            clientY: 180,
          }),
        );
      });
      expect(div.textContent).toContain('Hover or tap a point.');
      expect(div.querySelector('circle[r="5"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('tapping outside the plot dismisses the inspected point', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const svg = div.querySelector('svg');
      if (svg === null) throw new Error('no chart svg');
      svg.getBoundingClientRect = () =>
        ({
          left: 0,
          top: 0,
          width: 640,
          height: 180,
          right: 640,
          bottom: 180,
          x: 0,
          y: 0,
          toJSON: () => ({}),
        }) as DOMRect;
      await act(async () => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX: 640 }),
        );
        svg.dispatchEvent(
          new MouseEvent('pointerup', { bubbles: true, clientX: 640 }),
        );
      });
      expect(div.textContent).toContain('$62,683.00');
      await act(async () => {
        document.body.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true }),
        );
      });
      expect(div.textContent).toContain('Hover or tap a point.');
      expect(div.querySelector('circle[r="5"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('says Tap on a touch-only device', async () => {
    vi.stubGlobal('matchMedia', (query: string) => ({
      matches: query === '(hover: none)',
      media: query,
      addEventListener: () => {},
      removeEventListener: () => {},
    }));
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.textContent).toContain('Tap a point.');
      expect(div.textContent).not.toContain(
        'Hover or tap a point.',
      );
    } finally {
      await cleanup();
    }
  });

  // 1B-F31: taps map to the correct point on a stretched plot. The
  // svg stretches its viewBox to the element
  // (preserveAspectRatio="none"), so the plotted line spans the full
  // element width and the tap maps straight off the element rect —
  // the old meet/letterbox mapping retired with the stretch (see
  // nearestIndexAt in price-chart.tsx). A tap is pointerdown +
  // pointerup: selection happens on pointerup, not pointerdown.
  it('maps taps against the stretched plot when the svg is wider than the viewBox (1B-F31)', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const svg = div.querySelector('svg');
      if (svg === null) throw new Error('no chart svg');
      // A 1280x180 element against the 640x180 viewBox: the stretch
      // fills the element, so the plotted line spans x 0–1280 — the
      // first point sits at the left edge, the last at the right.
      svg.getBoundingClientRect = () =>
        ({
          left: 0,
          top: 0,
          width: 1280,
          height: 180,
          right: 1280,
          bottom: 180,
          x: 0,
          y: 0,
          toJSON: () => ({}),
        }) as DOMRect;
      const tapAt = (clientX: number) => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX }),
        );
        svg.dispatchEvent(
          new MouseEvent('pointerup', { bubbles: true, clientX }),
        );
      };
      // The left edge is the first point ($60,000); the middle of the
      // element is the middle point ($61,000); the right edge is the
      // last point ($62,683.00).
      await act(async () => {
        tapAt(0);
      });
      expect(div.textContent).toContain('$60,000.00');
      await act(async () => {
        tapAt(640);
      });
      expect(div.textContent).toContain('$61,000.00');
      await act(async () => {
        tapAt(1280);
      });
      expect(div.textContent).toContain('$62,683.00');
    } finally {
      await cleanup();
    }
  });

  it('moves the inspected point with arrow keys and clears it with Escape', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const plot = div.querySelector(
        'div[aria-label^="Chart plot"]',
      ) as HTMLElement | null;
      expect(plot).not.toBeNull();
      await act(async () => {
        plot?.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }),
        );
      });
      expect(div.textContent).toContain('$60,000.00');
      await act(async () => {
        plot?.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }),
        );
      });
      expect(div.textContent).toContain('$61,000.00');
      await act(async () => {
        plot?.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
        );
      });
      expect(div.textContent).toContain('Hover or tap a point.');
    } finally {
      await cleanup();
    }
  });

  it('labels a 1Y Coinbase chart with the days it actually covers', async () => {
    // S2: Coinbase returns about 350 daily closes, so a 1Y chart
    // served by the fallback covers ~349 days — the title says so.
    const nowSec = Math.floor(Date.now() / 1000);
    const candles = Array.from({ length: 300 }, (_, k) => {
      const close = 60000 + (299 - k);
      return [nowSec - k * 86_400, close, close, close, close, 1234];
    });
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      if (urlString.includes('api.exchange.coinbase.com')) {
        return {
          ok: true,
          status: 200,
          json: async () => candles,
          headers: { get: (): string | null => null },
        };
      }
      if (urlString.includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: false,
        status: 429,
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.querySelector('polyline')).not.toBeNull();
      await act(async () => {
        clickInterval(div, 'Last 1 year');
      });
      await flush();
      expect(div.textContent).toContain('Price · 299 days');
      expect(div.textContent).toContain('over 299 days');
      // Lane 2B: the summary is the bare span, so the svg
      // aria-label reads "over the last 299 days" — the old
      // summary wording doubled it ("over the last the last…").
      expect(
        div.querySelector('svg')?.getAttribute('aria-label'),
      ).toContain('over the last 299 days');
      expect(div.textContent).toContain('· Coinbase');
    } finally {
      await cleanup();
    }
  });

  // Lane 2A: the 7D line was sparse and angular because the plot
  // stride-sampled 169 hourly points down to ~43. The line now
  // keeps every real point the provider sent — no downsampling, no
  // smoothing, no invented points.
  it('plots every real point instead of downsampling to 48', async () => {
    const points = Array.from({ length: 200 }, (_, index) => [
      1000 + index * 3_600_000,
      60000 + index,
    ]);
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => ({ prices: points }),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const polyline = div.querySelector('polyline');
      expect(polyline).not.toBeNull();
      expect(polyline?.getAttribute('points')?.split(' ').length).toBe(200);
      expect(div.textContent).toContain('$60,000.00');
      expect(div.textContent).toContain('$60,199.00');
      // Lane 2A: a mid axis label joins first/last, so the window
      // reads at a glance instead of from its two ends.
      const axisRow = div.querySelector(
        'div.flex.justify-between.text-xs',
      );
      expect(axisRow?.querySelectorAll('span').length).toBe(3);
    } finally {
      await cleanup();
    }
  });

  it('labels the mid axis at the temporal midpoint, not the middle index (R14)', async () => {
    // Unevenly sampled: four points in the first days, one 100 days
    // later. The middle index is 3 Jan; the temporal midpoint of the
    // window is 20 Feb, whose closest point is 4 Jan.
    const day = 86_400_000;
    const base = Date.UTC(2026, 0, 1, 12);
    const points = [0, 1, 2, 3, 100].map((offset, index) => [
      base + offset * day,
      60000 + index,
    ]);
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => ({ prices: points }),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const axisRow = div.querySelector(
        'div.flex.justify-between.text-xs',
      );
      const spans = axisRow?.querySelectorAll('span');
      expect(spans?.length).toBe(3);
      expect(spans?.[0]?.textContent).toBe('1 Jan');
      expect(spans?.[1]?.textContent).toBe('4 Jan');
      expect(spans?.[2]?.textContent).toBe('11 Apr');
    } finally {
      await cleanup();
    }
  });

  // Lane 2A: when the markets call fails the rail used to shrink to
  // two rows (window High/Low) with Volume and Market cap gone.
  // The rail now keeps all four rows: window range labelled with
  // the window, the other two honestly "Not available".
  it('keeps all four rail rows when the markets call fails', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: false,
          status: 429,
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.textContent).toContain('High (7 days)');
      expect(div.textContent).toContain('Low (7 days)');
      expect(div.textContent).toContain('24h Volume');
      expect(div.textContent).toContain('Market cap');
      expect(div.textContent).toContain('Not available');
      expect(div.textContent).toContain('24h figures unavailable');
      expect(div.querySelectorAll('dl dd')).toHaveLength(4);
    } finally {
      await cleanup();
    }
  });

  it('shows Not available for a stat field the provider did not send', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => [
            { current_price: 62683, high_24h: 63000, low_24h: 59000 },
          ],
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.textContent).toContain('24h High');
      expect(div.textContent).toContain('$63,000.00');
      expect(div.textContent).toContain('24h Volume');
      expect(div.textContent).toContain('Not available');
      expect(div.querySelectorAll('dl dd')).toHaveLength(4);
    } finally {
      await cleanup();
    }
  });

  // Lane 2A: desktop hover inspects without a tap — moving the
  // mouse follows the nearest point, leaving the plot clears it.
  it('follows the mouse on hover and clears when it leaves', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const svg = div.querySelector('svg');
      if (svg === null) throw new Error('no chart svg');
      svg.getBoundingClientRect = () =>
        ({
          left: 0,
          top: 0,
          width: 640,
          height: 180,
          right: 640,
          bottom: 180,
          x: 0,
          y: 0,
          toJSON: () => ({}),
        }) as DOMRect;
      const hoverAt = (clientX: number) => {
        const event = new MouseEvent('pointermove', {
          bubbles: true,
          clientX,
        });
        Object.defineProperty(event, 'pointerType', { value: 'mouse' });
        svg.dispatchEvent(event);
      };
      await act(async () => {
        hoverAt(640);
      });
      expect(div.textContent).toContain('$62,683.00');
      await act(async () => {
        hoverAt(0);
      });
      expect(div.textContent).toContain('$60,000.00');
      const leave = new MouseEvent('pointerout', {
        bubbles: true,
        relatedTarget: document.body,
      });
      Object.defineProperty(leave, 'pointerType', { value: 'mouse' });
      await act(async () => {
        svg.dispatchEvent(leave);
      });
      expect(div.textContent).toContain(
        'Hover or tap a point.',
      );
    } finally {
      await cleanup();
    }
  });

  // Lane 2A regression: a desktop click is always preceded by a
  // mouse move, and that move already hover-selected the point —
  // the click must keep it, not toggle it off. Only a second tap
  // on the same point clears it.
  it('keeps a hover-selected point when the click lands on it', async () => {
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('coins/markets')) {
        return {
          ok: true,
          status: 200,
          json: async () => marketsPayload(),
          headers: { get: (): string | null => null },
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => historyPayload(),
        headers: { get: (): string | null => null },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      const svg = div.querySelector('svg');
      if (svg === null) throw new Error('no chart svg');
      svg.getBoundingClientRect = () =>
        ({
          left: 0,
          top: 0,
          width: 640,
          height: 180,
          right: 640,
          bottom: 180,
          x: 0,
          y: 0,
          toJSON: () => ({}),
        }) as DOMRect;
      const hoverAt = (clientX: number) => {
        const event = new MouseEvent('pointermove', {
          bubbles: true,
          clientX,
        });
        Object.defineProperty(event, 'pointerType', { value: 'mouse' });
        svg.dispatchEvent(event);
      };
      const tapAt = (clientX: number) => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX }),
        );
        svg.dispatchEvent(
          new MouseEvent('pointerup', { bubbles: true, clientX }),
        );
      };
      await act(async () => {
        hoverAt(640);
      });
      expect(div.textContent).toContain('$62,683.00');
      await act(async () => {
        tapAt(640);
      });
      expect(div.textContent).toContain('$62,683.00');
      await act(async () => {
        tapAt(640);
      });
      expect(div.textContent).toContain(
        'Hover or tap a point.',
      );
    } finally {
      await cleanup();
    }
  });

  it('isChartStale uses the 10-minute quote-age bar', () => {
    expect(isChartStale(0, 10 * 60 * 1000)).toBe(false);
    expect(isChartStale(0, 10 * 60 * 1000 + 1)).toBe(true);
    expect(isChartStale(1000, 1000)).toBe(false);
  });

  // Lane 2A: the footer says "· stale" once the snapshot passes
  // the 10-minute bar — the 60 s re-render tick keeps it honest
  // without fetching anything.
  it('marks the footer stale once the snapshot passes the 10-minute bar', async () => {
    vi.useFakeTimers();
    try {
      const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
        if (String(url).includes('coins/markets')) {
          return {
            ok: true,
            status: 200,
            json: async () => marketsPayload(),
            headers: { get: (): string | null => null },
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => historyPayload(),
          headers: { get: (): string | null => null },
        };
      });
      vi.stubGlobal('fetch', fetchStub);
      const { div, cleanup } = await mountChart('bitcoin');
      try {
        await flush();
        expect(div.textContent).toContain('· CoinGecko');
        expect(div.textContent).not.toContain('stale');
        await act(async () => {
          vi.advanceTimersByTime(11 * 60 * 1000);
        });
        expect(div.textContent).toContain('· stale');
      } finally {
        await cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  // Owner report 2026-12-14 (30D/1Y loading error): a persisted
  // last-good window renders labelled stale when the refresh is
  // rate-limited, instead of an error screen.
  it('keeps the persisted stale chart when the refresh rate-limits', async () => {
    localStorage.setItem(
      'bawa:chart-cache:v1:bitcoin:7d',
      JSON.stringify({
        status: 'ready',
        source: 'CoinGecko',
        points: [
          { timeMs: 1000, price: 60000 },
          { timeMs: 2000, price: 61000 },
          { timeMs: 3000, price: 62683 },
        ],
        fetchedAtMs: Date.now() - 60 * 60 * 1000,
      }),
    );
    const fetchStub = vi.fn(async () => ({
      ok: false,
      status: 429,
      json: async () => ({}),
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.querySelector('polyline')).not.toBeNull();
      expect(div.textContent).toContain('stale');
      expect(div.textContent).not.toContain('rate-limiting charts');
    } finally {
      await cleanup();
    }
  });

  // Iter45: a future fetchedAtMs never expired (one-sided age
  // check), so a crafted cache suppressed refresh for ever.
  it('a future-stamped persisted chart is not served', async () => {
    localStorage.setItem(
      'bawa:chart-cache:v1:bitcoin:7d',
      JSON.stringify({
        status: 'ready',
        source: 'CoinGecko',
        points: [
          { timeMs: 1000, price: 60000 },
          { timeMs: 2000, price: 61000 },
        ],
        fetchedAtMs: Date.now() + 365 * 24 * 60 * 60 * 1000,
      }),
    );
    const fetchStub = vi.fn(async () => ({
      ok: false,
      status: 429,
      json: async () => ({}),
      headers: { get: (): string | null => null },
    }));
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      expect(div.querySelector('polyline')).toBeNull();
    } finally {
      await cleanup();
    }
  });
});
