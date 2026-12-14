// GeckoTerminal + Jupiter price legs (owner decision 2026-12-15).
// Fixtures are the live shapes probed 2026-12-15.
import { describe, expect, it, vi } from 'vitest';
import {
  fetchGeckoTerminalPrices,
  fetchJupiterSolPrice,
  parseGeckoTerminalResponse,
  parseJupiterResponse,
  priceFallbackSourcesFor,
  resetGeckoJupiterThrottleForTests,
  JUPITER_SOL_MINT,
} from './price-fallbacks';

const NOW_MS = Date.UTC(2026, 11, 15, 1, 30, 0);
const WETH = '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2';

describe('GeckoTerminal leg', () => {
  it('parses the live token_prices shape (string values, lowercase key)', () => {
    const entry = parseGeckoTerminalResponse(
      {
        data: {
          attributes: {
            token_prices: { [WETH.toLowerCase()]: '1445.3' },
          },
        },
      },
      'eth',
      WETH,
      NOW_MS,
    );
    expect(entry.status).toBe('fresh');
    if (entry.status === 'fresh') {
      expect(entry.quote.usdPrice).toBe('1445.3');
      expect(entry.quote.source).toBe('GeckoTerminal');
    }
  });

  it('absent address is missing, never a guessed price', () => {
    const entry = parseGeckoTerminalResponse(
      { data: { attributes: { token_prices: {} } } },
      'eth',
      WETH,
      NOW_MS,
    );
    expect(entry).toEqual({ status: 'unavailable', reason: 'missing' });
  });

  it('fetches the mapped network and throttles repeat calls', async () => {
    resetGeckoJupiterThrottleForTests();
    const fetchFn = vi.fn(async (_url: string) =>
      new Response(
        JSON.stringify({
          data: {
            attributes: {
              token_prices: { [WETH.toLowerCase()]: '1445.3' },
            },
          },
        }),
        { status: 200, headers: { 'content-type': 'application/json' } },
      ),
    );
    const first = await fetchGeckoTerminalPrices(
      fetchFn as never,
      ['eth'],
      NOW_MS,
    );
    expect(first['eth']?.status).toBe('fresh');
    expect(String(fetchFn.mock.calls[0]?.[0])).toContain(
      '/simple/networks/eth/token_price/',
    );
    const second = await fetchGeckoTerminalPrices(
      fetchFn as never,
      ['eth'],
      NOW_MS + 1_000,
    );
    expect(second['eth']).toEqual({
      status: 'error',
      reason: 'rate-limited',
    });
    expect(fetchFn).toHaveBeenCalledTimes(1);
  });

  it('unmapped chains are missing without a fetch', async () => {
    resetGeckoJupiterThrottleForTests();
    const fetchFn = vi.fn();
    const entries = await fetchGeckoTerminalPrices(
      fetchFn as never,
      ['btc'],
      NOW_MS,
    );
    expect(entries['btc']).toEqual({
      status: 'unavailable',
      reason: 'missing',
    });
    expect(fetchFn).not.toHaveBeenCalled();
  });
});

describe('Jupiter leg', () => {
  it('parses the live v3 shape with 24h change', () => {
    const entry = parseJupiterResponse(
      {
        [JUPITER_SOL_MINT]: {
          usdPrice: 56.994642787976964,
          priceChange24h: -1.396052295285655,
          liquidity: 673579225.2993757,
          decimals: 9,
        },
      },
      NOW_MS,
    );
    expect(entry.status).toBe('fresh');
    if (entry.status === 'fresh') {
      expect(entry.quote.source).toBe('Jupiter');
      expect(entry.quote.chain).toBe('sol');
      expect(entry.quote.change24hPct).toBeCloseTo(-1.396, 3);
    }
  });

  it('absent mint is missing', () => {
    expect(parseJupiterResponse({}, NOW_MS)).toEqual({
      status: 'unavailable',
      reason: 'missing',
    });
  });

  it('fetches keyless and throttles to one call per interval', async () => {
    resetGeckoJupiterThrottleForTests();
    const fetchFn = vi.fn(async (_url: string) =>
      new Response(
        JSON.stringify({ [JUPITER_SOL_MINT]: { usdPrice: 57 } }),
        { status: 200, headers: { 'content-type': 'application/json' } },
      ),
    );
    const first = await fetchJupiterSolPrice(fetchFn as never, NOW_MS);
    expect(first.status).toBe('fresh');
    expect(String(fetchFn.mock.calls[0]?.[0])).toContain(
      'https://api.jup.ag/price/v3?ids=',
    );
    const second = await fetchJupiterSolPrice(
      fetchFn as never,
      NOW_MS + 500,
    );
    expect(second).toEqual({ status: 'error', reason: 'rate-limited' });
    expect(fetchFn).toHaveBeenCalledTimes(1);
  });
});

describe('fallback source lists', () => {
  it('names Jupiter for Solana and GeckoTerminal for mapped chains', () => {
    expect(priceFallbackSourcesFor('sol')).toContain('Jupiter');
    expect(priceFallbackSourcesFor('sol')).toContain('GeckoTerminal');
    expect(priceFallbackSourcesFor('eth')).toContain('GeckoTerminal');
    expect(priceFallbackSourcesFor('btc')).not.toContain('GeckoTerminal');
    expect(priceFallbackSourcesFor('btc')).not.toContain('Jupiter');
  });
});
