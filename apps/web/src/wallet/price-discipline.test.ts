import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  fetchJsonWithTimeout,
  resetPriceFetchDisciplineForTests,
} from './price-helpers';
import {
  applyPriceFallbacks,
  resetCrosscheckThrottleForTests,
} from './price-fallbacks';
import type { PriceMap } from './prices';
import { SUPPORTED_CHAINS } from './chains';

// Blockers+reverify Batch 2 (2026-12-13): the 429 storm fix.
// A limited price host must not be re-fired by the next poll,
// identical concurrent GETs share one call, and the Coinbase
// cross-check runs at most once per 10 minutes.

function response(status: number, body: unknown, retryAfter?: string) {
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: {
      get: (name: string) =>
        name === 'Retry-After' && retryAfter !== undefined
          ? retryAfter
          : null,
    },
    json: async () => body,
  } as unknown as Response;
}

describe('price fetch discipline', () => {
  beforeEach(() => {
    resetPriceFetchDisciplineForTests();
    resetCrosscheckThrottleForTests();
  });

  it('a 429 arms a per-host cooldown: the next fetch makes no network call', async () => {
    const fetchFn = vi.fn(async () => response(429, {}, '120'));
    const first = await fetchJsonWithTimeout(
      fetchFn as typeof fetch,
      'https://api.exchange.coinbase.com/products/ETH-USD/ticker',
    );
    expect(first.status).toBe('error');
    // Third consecutive 429 arms the cooldown (the first two
    // leave room for one bounded retry or a user Retry tap).
    await fetchJsonWithTimeout(
      fetchFn as typeof fetch,
      'https://api.exchange.coinbase.com/products/BTC-USD/ticker',
    );
    await fetchJsonWithTimeout(
      fetchFn as typeof fetch,
      'https://api.exchange.coinbase.com/products/ADA-USD/ticker',
    );
    const second = await fetchJsonWithTimeout(
      fetchFn as typeof fetch,
      'https://api.exchange.coinbase.com/products/SOL-USD/ticker',
    );
    expect(second.status).toBe('error');
    if (second.status === 'error') {
      expect(second.error.reason).toBe('rate-limited');
      expect(second.error.retryAfterMs).toBeGreaterThan(60_000);
    }
    expect(fetchFn).toHaveBeenCalledTimes(3);
    // A different host is unaffected.
    const other = vi.fn(async () => response(200, { ok: true }));
    const third = await fetchJsonWithTimeout(
      other as typeof fetch,
      'https://api.coinlore.net/api/ticker/?id=80',
    );
    expect(third.status).toBe('ok');
  });

  it('identical concurrent GETs coalesce into one network call', async () => {
    let calls = 0;
    const fetchFn = vi.fn(async () => {
      calls += 1;
      await new Promise((resolve) => setTimeout(resolve, 10));
      return response(200, { price: '1' });
    });
    const url = 'https://api.exchange.coinbase.com/products/ETH-USD/ticker';
    const [a, b] = await Promise.all([
      fetchJsonWithTimeout(fetchFn as typeof fetch, url),
      fetchJsonWithTimeout(fetchFn as typeof fetch, url),
    ]);
    expect(a.status).toBe('ok');
    expect(b.status).toBe('ok');
    expect(calls).toBe(1);
  });

  it('applyPriceFallbacks asks Coinbase only for chains earlier legs left unpriced, and cross-checks at most once per 10 minutes', async () => {
    const coinbaseCalls: string[] = [];
    const fetchFn = vi.fn(async (url: string) => {
      if (url.includes('api.coinlore.net')) {
        return response(200, [
          { id: '80', price_usd: '3000' },
          { id: '90', price_usd: '90000' },
        ]);
      }
      if (url.includes('api.exchange.coinbase.com')) {
        coinbaseCalls.push(url);
        return response(200, { price: '3000' });
      }
      if (url.includes('coins.llama.fi')) {
        return response(200, { coins: {} });
      }
      if (url.includes('api.dexscreener.com')) {
        return response(200, []);
      }
      if (url.includes('tonapi.io')) {
        return response(200, { rates: {} });
      }
      return response(404, {});
    });
    const entries = Object.fromEntries(
      SUPPORTED_CHAINS.map((chain) => [
        chain,
        { status: 'error', reason: 'rate-limited' },
      ]),
    ) as unknown as PriceMap;
    const now = 1_800_000_000_000;
    await applyPriceFallbacks(fetchFn as typeof fetch, entries, now);
    const firstPassCoinbase = coinbaseCalls.length;
    // Cross-check tickers (ETH/BTC products) plus fallback
    // tickers for still-unpriced chains — but NOT one per chain:
    // CoinLore priced eth/btc, so their fallback tickers are
    // never asked. The old parallel shape asked ~55.
    expect(firstPassCoinbase).toBeLessThan(40);
    coinbaseCalls.length = 0;
    await applyPriceFallbacks(fetchFn as typeof fetch, entries, now + 60_000);
    // Second poll inside 10 minutes: no cross-check tickers.
    const crosscheckProducts = ['BTC-USD', 'ETH-USD'];
    const secondCrosscheck = coinbaseCalls.filter((url) =>
      crosscheckProducts.some((product) => url.includes(product)),
    );
    expect(secondCrosscheck.length).toBe(0);
  });
});
