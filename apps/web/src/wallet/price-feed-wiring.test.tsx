// @vitest-environment jsdom
/**
 * Price-feed screen wiring tests (Batch 5a, 2026-12-11): flag off
 * is a strict no-op (same state reference, no socket constructed),
 * flag on merges live ticks into the price state screens render
 * with settled state untouched, and unmount tears the shared
 * stream down.
 */
import { act, createElement } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { PRICE_IDS, idlePriceEntries, type PricesState } from './prices';
import {
  applyTicksToOverlay,
  dataSaverFrom,
  overlayStreamedState,
  pruneOverlay,
  sharedStreamOpenForTests,
  streamedNativeRequests,
  useStreamedNativePrices,
} from './price-feed-wiring';
import type { PriceTick } from './price-feed-types';

const NOW = 1_800_000_000_000;

function restState(overrides?: Partial<PricesState>): PricesState {
  const entries = idlePriceEntries();
  entries.btc = {
    status: 'fresh',
    quote: {
      chain: 'btc',
      assetId: 'bitcoin',
      providerAssetId: 'bitcoin',
      usdPrice: '46000',
      providerUpdatedAtMs: NOW - 30_000,
      fetchedAtMs: NOW - 30_000,
      source: 'CoinGecko',
      change24hPct: 1.5,
    },
  };
  return {
    status: 'ready',
    entries,
    lastFetchedAtMs: NOW - 30_000,
    hasSettled: true,
    ...overrides,
  };
}

function btcTick(priceUsd: string, exchangeTsMs = NOW - 100): PriceTick {
  return {
    chain: 'btc',
    tokenId: 'bitcoin',
    symbol: 'BTC',
    priceUsd,
    quoteAsset: 'USDT',
    source: 'binance',
    exchangeTsMs,
    receivedTsMs: NOW,
    latencyMs: 100,
  };
}

describe('streamed native requests', () => {
  it('curates majors and fans ETH/BNB/BTC across sharing chains', () => {
    const requests = streamedNativeRequests(PRICE_IDS);
    const byChain = new Map(requests.map((r) => [r.chain, r.cexSymbol]));
    expect(byChain.get('btc')).toBe('BTCUSDT');
    expect(byChain.get('rootstock')).toBe('BTCUSDT');
    expect(byChain.get('eth')).toBe('ETHUSDT');
    expect(byChain.get('arb')).toBe('ETHUSDT');
    expect(byChain.get('base')).toBe('ETHUSDT');
    expect(byChain.get('bsc')).toBe('BNBUSDT');
    expect(byChain.get('opbnb')).toBe('BNBUSDT');
    expect(byChain.get('sol')).toBe('SOLUSDT');
    // No liquid USDT pair curated: REST pricing only.
    expect(byChain.has('gnosis')).toBe(false);
    expect(byChain.has('arc')).toBe(false);
    expect(requests.length).toBeGreaterThan(40);
    // Identity is chain + native asset id, never the ticker.
    for (const request of requests) {
      expect(request.tokenId).toContain('slip44:');
    }
  });
});

describe('overlay merge', () => {
  it('tick updates the row, settled state and status untouched', () => {
    const state = restState({ status: 'loading', hasSettled: false });
    const overlay = applyTicksToOverlay({}, [btcTick('46912.88')], state.entries);
    const next = overlayStreamedState(state, overlay, NOW);
    expect(next.hasSettled).toBe(false);
    expect(next.status).toBe('loading');
    expect(next.lastFetchedAtMs).toBe(state.lastFetchedAtMs);
    const entry = next.entries.btc;
    expect(entry.status).toBe('fresh');
    if (entry.status === 'fresh') {
      expect(entry.quote.usdPrice).toBe('46912.88');
      expect(entry.quote.source).toBe('Binance');
      expect(entry.quote.change24hPct).toBe(1.5);
      expect(entry.quote.change24hStale).toBe(true);
    }
  });

  it('a bad tick never manufactures a false $0.00', () => {
    const state = restState();
    const overlay = applyTicksToOverlay({}, [btcTick('0')], state.entries);
    expect(overlayStreamedState(state, overlay, NOW)).toBe(state);
  });

  it('stale ticks expire back to the REST entry', () => {
    const state = restState();
    const overlay = applyTicksToOverlay({}, [btcTick('46912.88')], state.entries);
    expect(pruneOverlay(overlay, state.entries, NOW + 16_000)).toEqual({});
    expect(overlayStreamedState(state, overlay, NOW + 16_000)).toBe(state);
  });

  it('a newer REST quote overtakes the streamed entry', () => {
    const state = restState();
    const overlay = applyTicksToOverlay({}, [btcTick('46912.88')], state.entries);
    const refreshed = restState();
    const entry = refreshed.entries.btc;
    if (entry.status === 'fresh') {
      entry.quote = {
        ...entry.quote,
        usdPrice: '47000',
        providerUpdatedAtMs: NOW + 1_000,
        fetchedAtMs: NOW + 1_000,
      };
    }
    expect(overlayStreamedState(refreshed, overlay, NOW + 2_000)).toBe(refreshed);
  });
});

class FakeWebSocket {
  static instances: FakeWebSocket[] = [];
  onopen: (() => void) | null = null;
  onmessage: ((event: { data: unknown }) => void) | null = null;
  onclose: (() => void) | null = null;
  onerror: (() => void) | null = null;
  closed = false;
  sent: string[] = [];
  constructor(public url: string) {
    FakeWebSocket.instances.push(this);
  }
  send(data: string): void {
    this.sent.push(data);
  }
  close(): void {
    this.closed = true;
  }
}

describe('useStreamedNativePrices hook', () => {
  let latest: PricesState | null = null;
  let input: PricesState = restState();

  function Probe(): null {
    latest = useStreamedNativePrices(input, PRICE_IDS);
    return null;
  }

  async function mount() {
    const div = document.createElement('div');
    document.body.appendChild(div);
    (globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;
    const root = createRoot(div);
    await act(async () => {
      root.render(createElement(Probe));
    });
    // Let the dynamic router import resolve and subscribe.
    await act(async () => {
      await Promise.resolve();
      await Promise.resolve();
    });
    return {
      cleanup: async () => {
        await act(async () => {
          root.unmount();
        });
        div.remove();
      },
    };
  }

  beforeEach(() => {
    FakeWebSocket.instances = [];
    latest = null;
    input = restState({ status: 'loading', hasSettled: false });
    vi.stubGlobal('WebSocket', FakeWebSocket);
    vi.spyOn(Date, 'now').mockReturnValue(NOW);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.unstubAllEnvs();
    vi.restoreAllMocks();
  });

  it('flag off: same state reference, no socket constructed', async () => {
    vi.stubEnv('VITE_PRICE_FEED_STREAM', 'off');
    const { cleanup } = await mount();
    expect(latest).toBe(input);
    expect(FakeWebSocket.instances).toHaveLength(0);
    expect(sharedStreamOpenForTests()).toBe(false);
    await cleanup();
  });

  it('flag on: live tick updates the row, unmount tears down', async () => {
    vi.stubEnv('VITE_PRICE_FEED_STREAM', 'cex');
    const { cleanup } = await mount();
    // One multiplexed socket per venue (router chunk loads async).
    await vi.waitFor(() => expect(FakeWebSocket.instances).toHaveLength(3));
    expect(sharedStreamOpenForTests()).toBe(true);
    const binance = FakeWebSocket.instances.find((s) =>
      s.url.includes('binance'),
    );
    expect(binance?.url).toContain('btcusdt@miniTicker');
    expect(binance?.url).toContain('ethusdt@miniTicker');

    await act(async () => {
      binance?.onmessage?.({
        data: JSON.stringify({
          stream: 'btcusdt@miniTicker',
          data: {
            e: '24hrMiniTicker',
            E: NOW - 100,
            s: 'BTCUSDT',
            c: '46912.88',
            o: '46000',
            h: '47000',
            l: '45500',
            v: '1',
            q: '1',
          },
        }),
      });
      // Tick batching flush (100 ms).
      await new Promise((resolve) => setTimeout(resolve, 150));
    });

    const entry = latest?.entries.btc;
    expect(entry?.status).toBe('fresh');
    if (entry?.status === 'fresh') {
      expect(entry.quote.usdPrice).toBe('46912.88');
      expect(entry.quote.source).toBe('Binance');
      expect(entry.quote.change24hStale).toBe(true);
    }
    // Settled state is the REST feed's, untouched by the stream.
    expect(latest?.hasSettled).toBe(false);
    expect(latest?.status).toBe('loading');

    await cleanup();
    expect(FakeWebSocket.instances.every((s) => s.closed)).toBe(true);
    expect(sharedStreamOpenForTests()).toBe(false);
  });

  it('flag on: deviation guard holds a wild tick off the row', async () => {
    vi.stubEnv('VITE_PRICE_FEED_STREAM', 'cex');
    const { cleanup } = await mount();
    await vi.waitFor(() => expect(FakeWebSocket.instances).toHaveLength(3));
    const binance = FakeWebSocket.instances.find((s) =>
      s.url.includes('binance'),
    );
    await act(async () => {
      binance?.onmessage?.({
        data: JSON.stringify({
          stream: 'btcusdt@miniTicker',
          data: {
            e: '24hrMiniTicker',
            E: NOW - 100,
            s: 'BTCUSDT',
            c: '20000',
            o: '46000',
            h: '47000',
            l: '45500',
            v: '1',
            q: '1',
          },
        }),
      });
      await new Promise((resolve) => setTimeout(resolve, 150));
    });
    const entry = latest?.entries.btc;
    if (entry?.status === 'fresh') {
      // Settled REST price still shows; the wild tick was held.
      expect(entry.quote.usdPrice).toBe('46000');
      expect(entry.quote.source).toBe('CoinGecko');
    } else {
      throw new Error('expected fresh REST entry');
    }
    await cleanup();
  });
});


describe('dataSaverFrom (iter70)', () => {
  it('gates the stream on save-data or reduced-data only', () => {
    expect(dataSaverFrom(true, false)).toBe(true);
    expect(dataSaverFrom(false, true)).toBe(true);
    expect(dataSaverFrom(undefined, true)).toBe(true);
    expect(dataSaverFrom(false, false)).toBe(false);
    expect(dataSaverFrom(undefined, false)).toBe(false);
  });
});
