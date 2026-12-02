// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { PriceChart } from './price-chart';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// TEST-DATA-006 (rule: the chart plots real CoinGecko history only —
// loading is a skeleton, a missing id / degenerate payload / failed
// fetch is an honest state, never invented points).
describe('price chart', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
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

  async function waitReal(ms: number) {
    // A real-timer wait inside act, for the fetchPriceHistory retry
    // backoff (a setTimeout sleep no microtask flush can advance).
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, ms));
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
      // lines ("7 / days") — it rides in one nowrap span.
      const summary = [...div.querySelectorAll('p')].find((p) =>
        p.textContent?.includes('over 7 days'),
      );
      // S2: the parenthetical carries the direction glyph now.
      expect(
        summary?.querySelector('span.whitespace-nowrap')?.textContent,
      ).toBe(' (▲ +4.47% over 7 days)');
      // S2: the footer names the fetch time as well as the source.
      expect(div.textContent).toContain('Updated');
      expect(div.textContent).toContain('Prices from CoinGecko.');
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
        'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=86400',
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
      expect(div.textContent).toContain('Prices from Coinbase.');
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
      expect(div.textContent).toContain('No chart data for this asset yet.');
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
      expect(div.textContent).toContain('No chart data for this asset yet.');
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
      expect(div.textContent).toContain('Price · last 30 days');
      await act(async () => {
        clickInterval(div, 'Last 24 hours');
      });
      await flush();
      expect(chartCalls).toHaveLength(3);
      expect(chartCalls[2]).toContain('days=1');
      expect(div.textContent).toContain('Price · last 24 hours');
      await act(async () => {
        clickInterval(div, 'Last 1 year');
      });
      await flush();
      expect(chartCalls).toHaveLength(4);
      expect(chartCalls[3]).toContain('days=365');
      expect(div.textContent).toContain('Price · last 1 year');
      // Back to 7D: served from the cache, no new chart call.
      await act(async () => {
        clickInterval(div, 'Last 7 days');
      });
      await flush();
      expect(chartCalls).toHaveLength(4);
      expect(div.textContent).toContain('Price · last 7 days');
    } finally {
      await cleanup();
    }
  });

  it('shows the 24h rate-limit state instead of a two-point Coinbase line', async () => {
    // S2: daily closes cannot fill an intraday window, so the 24H
    // interval never falls back to Coinbase — a CoinGecko 429 stays
    // an honest rate-limit state, and no Coinbase URL is called.
    const nowSec = Math.floor(Date.now() / 1000);
    const calls: string[] = [];
    const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('api.exchange.coinbase.com')) {
        return {
          ok: true,
          status: 200,
          json: async () => [
            [nowSec, 61000, 63000, 62000, 62683, 1234],
            [nowSec - 86_400, 60000, 61500, 61000, 61000, 1234],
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
          // Retry-After 0: the 24H retry backoff is a real timer,
          // and a zero wait keeps the test fast.
          get: (name: string) => (name === 'Retry-After' ? '0' : null),
        },
      };
    });
    vi.stubGlobal('fetch', fetchStub);
    const { div, cleanup } = await mountChart('bitcoin');
    try {
      await flush();
      // The 7D mount plots from Coinbase (CoinGecko 429'd): one
      // Coinbase call so far, and the 24H switch must not add one.
      const coinbaseCallsAtMount = calls.filter((url) =>
        url.includes('api.exchange.coinbase.com'),
      ).length;
      expect(coinbaseCallsAtMount).toBe(1);
      expect(div.querySelector('polyline')).not.toBeNull();
      await act(async () => {
        clickInterval(div, 'Last 24 hours');
      });
      // The 24H retry backoff is a real setTimeout(0): let it fire.
      await waitReal(50);
      await flush();
      expect(div.querySelector('polyline')).toBeNull();
      expect(div.textContent).toContain('rate-limiting charts');
      expect(
        calls.filter((url) =>
          url.includes('api.exchange.coinbase.com'),
        ).length,
      ).toBe(coinbaseCallsAtMount);
      expect(
        calls.filter((url) => url.includes('market_chart?')).length,
      ).toBeGreaterThan(0);
      expect(
        calls.filter((url) => url.includes('days=1')).length,
      ).toBe(2);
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
      expect(div.textContent).toContain('Market stats');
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
      expect(div.textContent).toContain('Tap a point to see its price.');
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
      await act(async () => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX: 640 }),
        );
      });
      expect(div.textContent).toContain('$62,683.00');
      expect(div.textContent).not.toContain('Tap a point to see its price.');
      expect(div.querySelector('circle[r="5"]')).not.toBeNull();
      await act(async () => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX: 640 }),
        );
      });
      expect(div.textContent).toContain('Tap a point to see its price.');
      expect(div.querySelector('circle[r="5"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('maps taps against the letterboxed content when the svg is wider than the viewBox (1B-F31)', async () => {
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
      // A 1280x180 element against the 640x180 viewBox: meet scales
      // by 1 and centres the content, so the plotted line spans
      // x 320–960 and the 320 px bands on either side are empty.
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
      // The content's left edge is the first point ($60,000). Against
      // the element width it would read as ratio 0.25 — the middle
      // point ($61,000).
      await act(async () => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX: 320 }),
        );
      });
      expect(div.textContent).toContain('$60,000.00');
      // The content's right edge is the last point.
      await act(async () => {
        svg.dispatchEvent(
          new MouseEvent('pointerdown', { bubbles: true, clientX: 960 }),
        );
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
      expect(div.textContent).toContain('Tap a point to see its price.');
    } finally {
      await cleanup();
    }
  });

  it('labels a 1Y Coinbase chart with the days it actually covers', async () => {
    // S2: Coinbase returns at most 300 daily closes, so a 1Y chart
    // served by the fallback covers ~300 days — the title says so.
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
      expect(div.textContent).toContain('Price · last 299 days');
      expect(div.textContent).toContain('over the last 299 days');
      expect(div.textContent).toContain('Prices from Coinbase.');
    } finally {
      await cleanup();
    }
  });
});
