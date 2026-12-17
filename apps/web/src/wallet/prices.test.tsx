// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import {
  MAX_QUOTE_AGE_MS,
  PRICE_ASSET_IDS,
  PRICE_CACHE_KEY,
  PRICE_IDS,
  fetchCoinMarketStats,
  fetchPriceHistory,
  fetchPrices,
  fiatValueForBalance,
  formatChangePct,
  formatCompactUsd,
  formatSupplyAmount,
  formatUnitPriceUsd,
  isFreshQuote,
  isValidUsdPriceString,
  loadCachedPrices,
  mergePreservingFreshEntries,
  parseCoinMarketStats,
  parsePriceHistory,
  parsePriceResponse,
  portfolioTotal,
  quoteFreshnessLabel,
  resetPriceMountFreshnessForTests,
  saveCachedPrices,
  usePrices,
  unitPriceForChain,
  usdPriceToMinorUnitsPerWhole,
} from './prices';
import type { PriceEntry, PriceQuote } from './prices';
import type { BalanceState } from './balance-state';
import { SUPPORTED_CHAINS } from './chains';
import type { ChainId } from '../engine/boundary';

const NOW_MS = Date.UTC(2026, 10, 19, 19, 15, 0);
const secondsBefore = (ms: number): number => Math.floor((NOW_MS - ms) / 1000);

function freshPayload(ageMs = 30_000): Record<string, { usd: number; last_updated_at: number }> {
  return {
    bitcoin: { usd: 62683, last_updated_at: secondsBefore(ageMs) },
    ethereum: { usd: 1774.93, last_updated_at: secondsBefore(ageMs) },
    tron: { usd: 0.310229, last_updated_at: secondsBefore(ageMs) },
    'the-open-network': { usd: 1.028, last_updated_at: secondsBefore(ageMs) },
    solana: { usd: 150, last_updated_at: secondsBefore(ageMs) },
    binancecoin: { usd: 600, last_updated_at: secondsBefore(ageMs) },
    'polygon-ecosystem-token': { usd: 0.5, last_updated_at: secondsBefore(ageMs) },
    'avalanche-2': { usd: 25, last_updated_at: secondsBefore(ageMs) },
    litecoin: { usd: 80, last_updated_at: secondsBefore(ageMs) },
    dogecoin: { usd: 0.15, last_updated_at: secondsBefore(ageMs) },
    // UI/UX fixes item 14 (2026-11-23): live-verified CoinGecko ids
    // and prices for the nine new chains (probed 2026-11-23).
    xdai: { usd: 0.999932, last_updated_at: secondsBefore(ageMs) },
    celo: { usd: 0.054041, last_updated_at: secondsBefore(ageMs) },
    mantle: { usd: 0.387288, last_updated_at: secondsBefore(ageMs) },
    'metis-token': { usd: 2.18, last_updated_at: secondsBefore(ageMs) },
    fantom: { usd: 0.02543893, last_updated_at: secondsBefore(ageMs) },
    // Lane 80-APP (2026-11-24): the 46 new CoinGecko ids. Prices are
    // fixtures except the five marked live (Coinbase sample, same day);
    // the tests assert freshness and identity for these, not values.
    'crypto-com-chain': { usd: 0.04002, last_updated_at: secondsBefore(ageMs) },
    'kava': { usd: 0.0241, last_updated_at: secondsBefore(ageMs) },
    'filecoin': { usd: 0.5381, last_updated_at: secondsBefore(ageMs) },
    'frax-ether': { usd: 1.5, last_updated_at: secondsBefore(ageMs) },
    'berachain-bera': { usd: 0.07889, last_updated_at: secondsBefore(ageMs) },
    'sei-network': { usd: 0.03275, last_updated_at: secondsBefore(ageMs) },
    'apecoin': { usd: 0.5, last_updated_at: secondsBefore(ageMs) },
    'sonic-3': { usd: 0.03, last_updated_at: secondsBefore(ageMs) },
    'hyperliquid': { usd: 25, last_updated_at: secondsBefore(ageMs) },
    'monad': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'ronin': { usd: 0.08, last_updated_at: secondsBefore(ageMs) },
    'immutable-x': { usd: 0.4, last_updated_at: secondsBefore(ageMs) },
    'fuse-network-token': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'velas': { usd: 0.001, last_updated_at: secondsBefore(ageMs) },
    'syscoin': { usd: 0.05, last_updated_at: secondsBefore(ageMs) },
    'theta-fuel': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'iotex': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'okb': { usd: 50, last_updated_at: secondsBefore(ageMs) },
    'astar': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'telos': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'conflux-token': { usd: 0.1, last_updated_at: secondsBefore(ageMs) },
    'coredaoorg': { usd: 0.1, last_updated_at: secondsBefore(ageMs) },
    'songbird': { usd: 0.005, last_updated_at: secondsBefore(ageMs) },
    'pulsechain': { usd: 0.00002, last_updated_at: secondsBefore(ageMs) },
    'xdce-crowd-sale': { usd: 0.02, last_updated_at: secondsBefore(ageMs) },
    'chiliz': { usd: 0.03, last_updated_at: secondsBefore(ageMs) },
    'ethereum-classic': { usd: 15, last_updated_at: secondsBefore(ageMs) },
    'flare-networks': { usd: 0.01, last_updated_at: secondsBefore(ageMs) },
    'zetachain': { usd: 0.2, last_updated_at: secondsBefore(ageMs) },
    'flow': { usd: 0.2, last_updated_at: secondsBefore(ageMs) },
    'cosmos': { usd: 4, last_updated_at: secondsBefore(ageMs) },
    'osmosis': { usd: 0.2, last_updated_at: secondsBefore(ageMs) },
    'ripple': { usd: 1.5, last_updated_at: secondsBefore(ageMs) },
    'stellar': { usd: 0.2, last_updated_at: secondsBefore(ageMs) },
    'polkadot': { usd: 2, last_updated_at: secondsBefore(ageMs) },
    'near': { usd: 1.5, last_updated_at: secondsBefore(ageMs) },
    'aptos': { usd: 2, last_updated_at: secondsBefore(ageMs) },
    'tezos': { usd: 0.5, last_updated_at: secondsBefore(ageMs) },
    'algorand': { usd: 0.1, last_updated_at: secondsBefore(ageMs) },
    'hedera-hashgraph': { usd: 0.1, last_updated_at: secondsBefore(ageMs) },
    'injective-protocol': { usd: 5, last_updated_at: secondsBefore(ageMs) },
    'celestia': { usd: 1, last_updated_at: secondsBefore(ageMs) },
    'dydx-chain': { usd: 0.2, last_updated_at: secondsBefore(ageMs) },
    'axelar': { usd: 0.2, last_updated_at: secondsBefore(ageMs) },
    'usd-coin': { usd: 1, last_updated_at: secondsBefore(ageMs) },
    'juno-network': { usd: 0.05, last_updated_at: secondsBefore(ageMs) },
    // Lane B (OKX chains, 2026-11-25): live CoinGecko prices probed
    // 2026-11-25 (cardano $0.142504, kaspa $0.02642454,
    // starknet $0.03029977).
    cardano: { usd: 0.142504, last_updated_at: secondsBefore(ageMs) },
    kaspa: { usd: 0.02642454, last_updated_at: secondsBefore(ageMs) },
    starknet: { usd: 0.03029977, last_updated_at: secondsBefore(ageMs) },
    // Lane E (redo2, 2026-12-09): live CoinGecko prices probed
    // 2026-12-09 (plasma $0.02406414, usdt0 $0.999513,
    // sui $0.585324, hash-2 $0.00557733). Pharos was quoted here
    // as $0.00044469 for the dead id 'pharos' (last quote
    // 2024-02-16); corrected by Lane B (fix-deep-audit,
    // 2026-12-09) to 'pharos-network', probed live at $0.608291.
    // Robinhood prices as ethereum and Arc as usd-coin (already listed);
    // Hyperliquid L1 prices as hyperliquid (already listed).
    plasma: { usd: 0.02406414, last_updated_at: secondsBefore(ageMs) },
    usdt0: { usd: 0.999513, last_updated_at: secondsBefore(ageMs) },
    'pharos-network': { usd: 0.608291, last_updated_at: secondsBefore(ageMs) },
    sui: { usd: 0.585324, last_updated_at: secondsBefore(ageMs) },
    'hash-2': { usd: 0.00557733, last_updated_at: secondsBefore(ageMs) },
  };
}

function quoteAt(ageMs: number): PriceQuote {
  return {
    chain: 'btc',
    assetId: PRICE_ASSET_IDS.btc,
    providerAssetId: 'bitcoin',
    usdPrice: '62683',
    providerUpdatedAtMs: NOW_MS - ageMs,
    fetchedAtMs: NOW_MS,
    source: 'CoinGecko',
  };
}

describe('parsePriceResponse', () => {
  const expectedUsd = {
    btc: '62683',
    eth: '1774.93',
    trx: '0.310229',
    ton: '1.028',
  };

  it('returns fresh quotes with exact prices, identities, and timestamps', () => {
    const prices = parsePriceResponse(freshPayload(), NOW_MS);

    for (const chain of ['btc', 'eth', 'trx', 'ton'] as const) {
      expect(prices[chain]).toMatchObject({
        status: 'fresh',
        quote: {
          chain,
          assetId: PRICE_ASSET_IDS[chain],
          providerAssetId: PRICE_IDS[chain],
          usdPrice: expectedUsd[chain],
          providerUpdatedAtMs: secondsBefore(30_000) * 1000,
          fetchedAtMs: NOW_MS,
          source: 'CoinGecko',
        },
      });
    }
  });

  it('retains quotes when provider timestamps have expired', () => {
    const ageMs = 11 * 60 * 1000;
    const prices = parsePriceResponse(freshPayload(ageMs), NOW_MS);

    for (const chain of ['btc', 'eth', 'trx', 'ton'] as const) {
      expect(prices[chain]).toMatchObject({
        status: 'expired',
        quote: {
          chain,
          assetId: PRICE_ASSET_IDS[chain],
          providerAssetId: PRICE_IDS[chain],
          usdPrice: expectedUsd[chain],
          providerUpdatedAtMs: secondsBefore(ageMs) * 1000,
          fetchedAtMs: NOW_MS,
          source: 'CoinGecko',
        },
      });
    }
  });

  it('includes the freshness boundary and expires the next second', () => {
    const atLimit = parsePriceResponse(freshPayload(MAX_QUOTE_AGE_MS), NOW_MS);
    const pastLimit = parsePriceResponse(freshPayload(MAX_QUOTE_AGE_MS + 1000), NOW_MS);

    for (const chain of ['btc', 'eth', 'trx', 'ton'] as const) {
      expect(atLimit[chain]).toMatchObject({ status: 'fresh' });
      expect(pastLimit[chain]).toMatchObject({ status: 'expired' });
    }
  });

  it('marks a missing coin unavailable without affecting other coins', () => {
    const payload = freshPayload();
    delete payload['the-open-network'];
    const prices = parsePriceResponse(payload, NOW_MS);

    expect(prices.ton).toEqual({ status: 'unavailable', reason: 'missing' });
    for (const chain of ['btc', 'eth', 'trx'] as const) {
      expect(prices[chain]).toMatchObject({ status: 'fresh' });
    }
  });

  it('does not accept toncoin instead of the-open-network', () => {
    const payload = freshPayload();
    delete payload['the-open-network'];
    payload.toncoin = { usd: 1.028, last_updated_at: secondsBefore(30_000) };

    expect(parsePriceResponse(payload, NOW_MS).ton).toEqual({
      status: 'unavailable',
      reason: 'missing',
    });
  });

  it('prices Arbitrum and Optimism as native ETH, not their governance tokens', () => {
    // Regression: PRICE_IDS once mapped arb → `arbitrum` and op →
    // `optimism`, which are the ARB/OP governance-token prices, not the
    // native ETH the wallet holds on those chains. Both must resolve to
    // the ethereum quote.
    const prices = parsePriceResponse(freshPayload(), NOW_MS);

    for (const chain of ['arb', 'op'] as const) {
      expect(prices[chain]).toMatchObject({
        status: 'fresh',
        quote: {
          chain,
          providerAssetId: 'ethereum',
          usdPrice: '1774.93',
        },
      });
    }
  });

  it('prices Polygon as POL, not the stale MATIC listing', () => {
    // Regression: `matic-network` on CoinGecko was last updated
    // 2026-02-03 and would parse as expired forever; the live POL
    // listing is `polygon-ecosystem-token`.
    const prices = parsePriceResponse(freshPayload(), NOW_MS);

    expect(prices.matic).toMatchObject({
      status: 'fresh',
      quote: {
        chain: 'matic',
        providerAssetId: 'polygon-ecosystem-token',
        usdPrice: '0.5',
      },
    });
  });

  it('marks a price without a provider timestamp unavailable', () => {
    const prices = parsePriceResponse(
      { ...freshPayload(), bitcoin: { usd: 62683 } },
      NOW_MS,
    );

    expect(prices.btc).toEqual({
      status: 'unavailable',
      reason: 'missing-timestamp',
    });
  });

  it('rejects zero, negative, string, and missing USD prices', () => {
    for (const entry of [{ usd: 0 }, { usd: -5 }, { usd: '62683' }, {}]) {
      const payload = {
        ...freshPayload(),
        bitcoin: { ...entry, last_updated_at: secondsBefore(30_000) },
      };

      expect(parsePriceResponse(payload, NOW_MS).btc).toEqual({
        status: 'unavailable',
        reason: 'invalid-price',
      });
    }
  });

  it('returns provider errors for malformed top-level payloads', () => {
    for (const payload of [null, [], 'x']) {
      const prices = parsePriceResponse(payload, NOW_MS);

      for (const chain of ['btc', 'eth', 'trx', 'ton'] as const) {
        expect(prices[chain]).toEqual({ status: 'error', reason: 'provider' });
      }
    }
  });
});

describe('isFreshQuote', () => {
  it('accepts a quote exactly MAX_QUOTE_AGE_MS old', () => {
    expect(isFreshQuote(quoteAt(MAX_QUOTE_AGE_MS), NOW_MS)).toBe(true);
  });

  it('rejects a quote one millisecond beyond MAX_QUOTE_AGE_MS', () => {
    expect(isFreshQuote(quoteAt(MAX_QUOTE_AGE_MS + 1), NOW_MS)).toBe(false);
  });

  it('allows a provider timestamp thirty seconds in the future', () => {
    const quote = {
      ...quoteAt(0),
      providerUpdatedAtMs: NOW_MS + 30_000,
    };

    expect(isFreshQuote(quote, NOW_MS)).toBe(true);
  });

  it('rejects a fetchedAtMs in the future', () => {
    const quote = {
      ...quoteAt(30_000),
      fetchedAtMs: NOW_MS + 1,
    };

    expect(isFreshQuote(quote, NOW_MS)).toBe(false);
  });
});

describe('mergePreservingFreshEntries (R12)', () => {
  const errorEntry: PriceEntry = { status: 'error', reason: 'network' };

  it('keeps an expired previous quote when the new fetch errors', () => {
    const previous: Record<string, PriceEntry> = {
      btc: { status: 'expired', quote: quoteAt(MAX_QUOTE_AGE_MS + 1) },
    };
    const next: Record<string, PriceEntry> = { btc: errorEntry };
    const merged = mergePreservingFreshEntries(next, previous);
    expect(merged.btc).toEqual(previous.btc);
  });

  it('keeps a fresh previous quote when the new fetch errors', () => {
    const previous: Record<string, PriceEntry> = {
      btc: { status: 'fresh', quote: quoteAt(30_000) },
    };
    const next: Record<string, PriceEntry> = { btc: errorEntry };
    const merged = mergePreservingFreshEntries(next, previous);
    expect(merged.btc).toEqual(previous.btc);
  });

  it('shows the error when there is no previous quote', () => {
    const next: Record<string, PriceEntry> = { btc: errorEntry };
    const merged = mergePreservingFreshEntries(next, {});
    expect(merged.btc).toEqual(errorEntry);
  });
});

describe('usdPriceToMinorUnitsPerWhole', () => {
  it('converts the BTC price to minor units', () => {
    expect(usdPriceToMinorUnitsPerWhole('62683')).toBe('6268300');
  });

  it('converts the ETH price exactly', () => {
    expect(usdPriceToMinorUnitsPerWhole('1774.93')).toBe('177493');
  });

  it('rounds the TRX price down to the nearest minor unit', () => {
    expect(usdPriceToMinorUnitsPerWhole('0.310229')).toBe('31');
  });

  it('rounds the TON price up to the nearest minor unit', () => {
    expect(usdPriceToMinorUnitsPerWhole('1.028')).toBe('103');
  });

  it('throws for zero, negative, and invalid input', () => {
    for (const price of ['0', '-1', 'not-a-number']) {
      expect(() => usdPriceToMinorUnitsPerWhole(price)).toThrow();
    }
  });
});


describe('price cache', () => {
  const makeStore = (initialCache?: string) => {
    const data: Record<string, string> =
      initialCache === undefined ? {} : { [PRICE_CACHE_KEY]: initialCache };

    return {
      data,
      getItem(key: string): string | null {
        return data[key] ?? null;
      },
      setItem(key: string, value: string): void {
        data[key] = value;
      },
    };
  };

  const cacheRecord = (ageMs = 30_000) => {
    const quote = quoteAt(ageMs);
    return {
      chain: 'btc',
      usdPrice: quote.usdPrice,
      providerUpdatedAtMs: quote.providerUpdatedAtMs,
      fetchedAtMs: quote.fetchedAtMs,
    };
  };

  const storeWithQuotes = (...quotes: unknown[]) =>
    makeStore(JSON.stringify({ version: 1, quotes }));

  const chains = Object.keys(PRICE_IDS) as Array<keyof typeof PRICE_IDS>;

  it('round-trips fresh quotes with exact prices and ids', () => {
    const entries = parsePriceResponse(freshPayload(), NOW_MS);
    const store = makeStore();

    saveCachedPrices(entries, NOW_MS, store);
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded).toEqual(entries);
    for (const chain of chains) {
      expect(loaded?.[chain]).toMatchObject({
        status: 'fresh',
        quote: {
          assetId: PRICE_ASSET_IDS[chain],
          providerAssetId: PRICE_IDS[chain],
          source: 'CoinGecko',
        },
      });
    }
  });

  it('round-trips the 24h change with the quote', () => {
    // P0-A: the stale fallback survives a reload — the movement rides
    // with the cached quote, so a cold start on a rate-limited feed
    // still shows the last known change with its stale marker.
    const entries = parsePriceResponse(
      {
        ...freshPayload(),
        bitcoin: {
          usd: 62683,
          last_updated_at: secondsBefore(30_000),
          usd_24h_change: 2.5,
        },
        ethereum: {
          usd: 1774.93,
          last_updated_at: secondsBefore(30_000),
          usd_24h_change: -1,
        },
      },
      NOW_MS,
    );
    const store = makeStore();

    saveCachedPrices(entries, NOW_MS, store);
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded?.btc).toMatchObject({
      status: 'fresh',
      quote: { change24hPct: 2.5 },
    });
    expect(loaded?.eth).toMatchObject({
      status: 'fresh',
      quote: { change24hPct: -1 },
    });
    // A quote without a movement loads without one — never a
    // fabricated 0.00%.
    const trx = loaded?.trx;
    expect(trx?.status).toBe('fresh');
    if (trx?.status === 'fresh') {
      expect(trx.quote).not.toHaveProperty('change24hPct');
    }
  });

  it('round-trips a carried 24h change with its stale marker (F5, L4)', () => {
    // A movement carried onto a fallback quote (see the usePrices
    // test below) must stay marked stale after a cold start — the
    // cache round-trips the flag with the figure, never silently
    // promoting it to fresh.
    const entries = parsePriceResponse(
      {
        ...freshPayload(),
        bitcoin: {
          usd: 62683,
          last_updated_at: secondsBefore(30_000),
          usd_24h_change: 2.5,
        },
      },
      NOW_MS,
    );
    const btc = entries.btc;
    expect(btc.status).toBe('fresh');
    if (btc.status !== 'fresh') throw new Error('expected a fresh BTC quote');
    const carried = {
      ...entries,
      btc: {
        status: 'fresh' as const,
        quote: {
          ...btc.quote,
          change24hStale: true as const,
        },
      },
    };
    const store = makeStore();

    saveCachedPrices(carried, NOW_MS, store);
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded?.btc).toMatchObject({
      status: 'fresh',
      quote: { change24hPct: 2.5, change24hStale: true },
    });
  });

  it('round-trips a fallback quote with its source and provider id', () => {
    const entries = parsePriceResponse(freshPayload(), NOW_MS);
    const fantomFallback = {
      status: 'fresh' as const,
      quote: {
        chain: 'fantom' as const,
        assetId: PRICE_ASSET_IDS.fantom,
        providerAssetId: '0x21be370d5312f44cB42ce377BC9b8a0cEF1A4C83',
        usdPrice: '0.02973',
        providerUpdatedAtMs: NOW_MS - 30_000,
        fetchedAtMs: NOW_MS,
        source: 'DexScreener' as const,
      },
    };
    const store = makeStore();

    saveCachedPrices({ ...entries, fantom: fantomFallback }, NOW_MS, store);
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded?.fantom).toEqual(fantomFallback);
    expect(loaded?.btc).toMatchObject({
      status: 'fresh',
      quote: { source: 'CoinGecko', providerAssetId: PRICE_IDS.btc },
    });
  });

  it('loads a pre-Lane-C record without a source as CoinGecko', () => {
    const store = storeWithQuotes(cacheRecord());
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded?.btc).toEqual({
      status: 'fresh',
      quote: {
        chain: 'btc',
        assetId: PRICE_ASSET_IDS.btc,
        providerAssetId: PRICE_IDS.btc,
        usdPrice: '62683',
        providerUpdatedAtMs: NOW_MS - 30_000,
        fetchedAtMs: NOW_MS,
        source: 'CoinGecko',
      },
    });
  });

  it('loads a 20-minute-old cache as expired quotes', () => {
    const entries = parsePriceResponse(freshPayload(), NOW_MS);
    const store = makeStore();

    saveCachedPrices(entries, NOW_MS, store);
    const loaded = loadCachedPrices(NOW_MS + 20 * 60_000, store);

    for (const chain of chains) {
      expect(loaded?.[chain]).toEqual({
        ...entries[chain],
        status: 'expired',
      });
    }
  });

  it.each([
    { name: 'an absent cache', value: undefined },
    { name: 'corrupt JSON', value: '{broken' },
    {
      name: 'a wrong version',
      value: JSON.stringify({ version: 2, quotes: [cacheRecord()] }),
    },
    {
      name: 'an empty cache',
      value: JSON.stringify({ version: 1, quotes: [] }),
    },
    {
      name: 'no usable records',
      value: JSON.stringify({
        version: 1,
        quotes: [{ ...cacheRecord(), usdPrice: '0' }],
      }),
    },
  ])('returns null for $name', ({ value }) => {
    expect(loadCachedPrices(NOW_MS, makeStore(value))).toBeNull();
  });

  it.each([
    { usdPrice: 0 },
    { usdPrice: -1 },
    { usdPrice: 1 },
    { usdPrice: '0' },
    { usdPrice: '-1' },
    { usdPrice: 'not-a-price' },
    { usdPrice: 'Infinity' },
    { usdPrice: '1e309' },
    { providerUpdatedAtMs: 'bad' },
    { fetchedAtMs: 'bad' },
    { chain: undefined },
    { usdPrice: undefined },
    { providerUpdatedAtMs: undefined },
    { fetchedAtMs: undefined },
  ])('drops invalid fields (%j) while keeping a good record', (patch) => {
    const store = storeWithQuotes(
      cacheRecord(),
      { ...cacheRecord(), chain: 'eth', ...patch },
    );
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded?.btc).toEqual({ status: 'fresh', quote: quoteAt(30_000) });
    expect(loaded?.eth).toEqual({ status: 'unavailable', reason: 'missing' });
  });

  it('ignores unknown chains and marks missing chains unavailable', () => {
    const store = storeWithQuotes(
      cacheRecord(),
      { ...cacheRecord(), chain: 'unknown' },
    );
    const loaded = loadCachedPrices(NOW_MS, store);

    expect(loaded?.btc).toEqual({ status: 'fresh', quote: quoteAt(30_000) });
    expect(loaded).not.toHaveProperty('unknown');
    for (const chain of chains.filter((chain) => chain !== 'btc')) {
      expect(loaded?.[chain]).toEqual({ status: 'unavailable', reason: 'missing' });
    }
  });

  it('round-trips an exponent-form price as a usable quote', () => {
    const entries = parsePriceResponse(freshPayload(), NOW_MS);
    const btc = {
      status: 'fresh' as const,
      quote: { ...quoteAt(30_000), usdPrice: '1e-7' },
    };
    const store = makeStore();

    saveCachedPrices({ ...entries, btc }, NOW_MS, store);

    expect(loadCachedPrices(NOW_MS, store)?.btc).toEqual(btc);
  });

  it('leaves the store untouched when there are no fresh quotes', () => {
    const entries = parsePriceResponse(
      freshPayload(MAX_QUOTE_AGE_MS + 60_000),
      NOW_MS,
    );
    const store = makeStore('existing cache');

    saveCachedPrices(entries, NOW_MS, store);

    expect(store.data).toEqual({ [PRICE_CACHE_KEY]: 'existing cache' });
  });

  it.each([
    { ...quoteAt(30_000), usdPrice: '0' },
    { ...quoteAt(30_000), usdPrice: '-1' },
    { ...quoteAt(30_000), usdPrice: 'not-a-price' },
    { ...quoteAt(30_000), usdPrice: '1e309' },
    quoteAt(MAX_QUOTE_AGE_MS + 1),
    quoteAt(-60_001),
    { ...quoteAt(30_000), fetchedAtMs: NOW_MS + 1 },
  ])('does not save invalid or stale quotes labelled fresh (%j)', (quote) => {
    const entries = {
      ...parsePriceResponse({}, NOW_MS),
      btc: { status: 'fresh' as const, quote },
    };
    const store = makeStore('existing cache');

    saveCachedPrices(entries, NOW_MS, store);

    expect(store.data).toEqual({ [PRICE_CACHE_KEY]: 'existing cache' });
  });

  it('never throws when the store throws', () => {
    const store = {
      ...makeStore(),
      getItem(): string | null {
        throw new Error('read blocked');
      },
      setItem(): void {
        throw new Error('write blocked');
      },
    };
    const entries = parsePriceResponse(freshPayload(), NOW_MS);

    expect(() => saveCachedPrices(entries, NOW_MS, store)).not.toThrow();
    expect(() => loadCachedPrices(NOW_MS, store)).not.toThrow();
    expect(loadCachedPrices(NOW_MS, store)).toBeNull();
  });

  it.each([
    { field: 'providerUpdatedAtMs', futureByMs: 60_001 },
    { field: 'fetchedAtMs', futureByMs: 1 },
  ])('loads a quote with future $field as expired', ({ field, futureByMs }) => {
    const store = storeWithQuotes({
      ...cacheRecord(),
      [field]: NOW_MS + futureByMs,
    });

    expect(loadCachedPrices(NOW_MS, store)?.btc).toEqual({
      status: 'expired',
      quote: { ...quoteAt(30_000), [field]: NOW_MS + futureByMs },
    });
  });
});

describe('fetchPrices', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('fetches all ninety-five fresh prices in one batch without a demo key', async () => {
    vi.stubEnv('VITE_COINGECKO_DEMO_KEY', '');
    try {
      const calls: Array<{ url: string; init: unknown }> = [];
      const fetchFn = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
        calls.push({ url: String(url), init });
        return {
          ok: true,
          status: 200,
          json: async () => freshPayload(),
          headers: { get: () => null },
        };
      });
      const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

      expect(calls).toHaveLength(1);
      expect(fetchFn).toHaveBeenCalledTimes(1);
      expect(calls[0]!.url).toBe(
        'https://api.coingecko.com/api/v3/simple/price?ids=bitcoin,ethereum,tron,the-open-network,solana,binancecoin,polygon-ecosystem-token,avalanche-2,litecoin,dogecoin,xdai,celo,mantle,metis-token,fantom,crypto-com-chain,kava,filecoin,frax-ether,berachain-bera,sei-network,apecoin,sonic-3,hyperliquid,monad,ronin,immutable-x,fuse-network-token,velas,syscoin,theta-fuel,iotex,okb,astar,telos,conflux-token,coredaoorg,songbird,pulsechain,xdce-crowd-sale,chiliz,ethereum-classic,flare-networks,zetachain,flow,cosmos,osmosis,ripple,stellar,polkadot,near,aptos,tezos,algorand,hedera-hashgraph,injective-protocol,celestia,dydx-chain,axelar,usd-coin,juno-network,cardano,kaspa,starknet,plasma,usdt0,pharos-network,sui,hash-2&vs_currencies=usd&include_last_updated_at=true&include_24hr_change=true',
      );
      const headers = (
        calls[0]!.init as { headers: Record<string, string> }
      ).headers;
      expect(headers['Accept']).toBe('application/json');
      expect(headers).not.toHaveProperty('x-cg-demo-api-key');
      expect(Object.values(prices)).toHaveLength(95);
      for (const price of Object.values(prices)) {
        expect(price).toMatchObject({ status: 'fresh' });
      }
    } finally {
      vi.unstubAllEnvs();
    }
  });

  it('reads and sends the demo key at call time', async () => {
    vi.stubEnv('VITE_COINGECKO_DEMO_KEY', 'demo-key-123');
    try {
      const fetchFn = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => ({
        ok: true,
        status: 200,
        json: async () => freshPayload(),
        headers: { get: () => null },
      }));
      await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

      const headers = fetchFn.mock.calls[0]![1]!.headers as Record<string, string>;
      expect(headers['x-cg-demo-api-key']).toBe('demo-key-123');
    } finally {
      vi.unstubAllEnvs();
    }
  });

  it('maps 429 with Retry-After seconds without retrying', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: false,
      status: 429,
      headers: { get: (name: string) => (name === 'Retry-After' ? '120' : null) },
    }));
    const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(Object.values(prices)).toHaveLength(95);
    for (const price of Object.values(prices)) {
      expect(price).toMatchObject({
        status: 'error',
        reason: 'rate-limited',
        retryAfterMs: 120_000,
      });
    }
  });

  it('maps 429 without Retry-After to an undefined retry delay', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: false,
      status: 429,
      headers: { get: () => null },
    }));
    const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(Object.values(prices)).toHaveLength(95);
    for (const price of Object.values(prices)) {
      expect(price).toMatchObject({
        status: 'error',
        reason: 'rate-limited',
      });
      expect((price as { retryAfterMs?: number }).retryAfterMs).toBeUndefined();
    }
  });

  it('maps HTTP 500 to provider errors', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: false,
      status: 500,
      headers: { get: () => null },
    }));
    const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(Object.values(prices)).toHaveLength(95);
    for (const price of Object.values(prices)) {
      expect(price).toMatchObject({
        status: 'error',
        reason: 'provider',
      });
    }
  });

  it('maps a thrown fetch to network errors', async () => {
    const fetchFn = vi.fn(async () => {
      throw new Error('down');
    });
    const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(Object.values(prices)).toHaveLength(95);
    for (const price of Object.values(prices)) {
      expect(price).toMatchObject({
        status: 'error',
        reason: 'network',
      });
    }
  });

  it('maps an AbortError to timeout errors', async () => {
    const fetchFn = vi.fn(async () => {
      throw new DOMException('aborted', 'AbortError');
    });
    const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(Object.values(prices)).toHaveLength(95);
    for (const price of Object.values(prices)) {
      expect(price).toMatchObject({
        status: 'error',
        reason: 'timeout',
      });
    }
  });

  it('maps a successful response with invalid JSON to provider errors', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => {
        throw new Error('bad json');
      },
      headers: { get: () => null },
    }));
    const prices = await fetchPrices(fetchFn as unknown as typeof fetch, NOW_MS);

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(Object.values(prices)).toHaveLength(95);
    for (const price of Object.values(prices)) {
      expect(price).toMatchObject({
        status: 'error',
        reason: 'provider',
      });
    }
  });
});

describe('fiatValueForBalance', () => {
  const fresh = parsePriceResponse(freshPayload(), NOW_MS);
  const expired = parsePriceResponse(freshPayload(11 * 60 * 1000), NOW_MS);
  const btc = { status: 'available', value: '100000000' } as const;

  it('values 1 BTC using a fresh quote', () => {
    expect(fiatValueForBalance('btc', btc, fresh.btc, NOW_MS)).toMatchObject({
      kind: 'fiat', text: '$62,683.00',
    });
  });

  it('returns zero for a zero balance', () => {
    expect(fiatValueForBalance('btc', { status: 'zero' }, fresh.btc, NOW_MS)).toEqual({ kind: 'zero' });
  });

  it('returns zero for an available balance of 0', () => {
    expect(fiatValueForBalance('btc', { status: 'available', value: '0' }, fresh.btc, NOW_MS))
      .toEqual({ kind: 'zero' });
  });

  it('returns expired for an expired entry', () => {
    expect(fiatValueForBalance('btc', btc, expired.btc, NOW_MS)).toEqual({ kind: 'expired' });
  });

  it('returns unavailable when the coin is absent', () => {
    const payload: Record<string, unknown> = { ...freshPayload() };
    delete payload.bitcoin;
    const entries = parsePriceResponse(payload, NOW_MS);
    expect(fiatValueForBalance('btc', btc, entries.btc, NOW_MS)).toEqual({ kind: 'unavailable' });
  });

  it('preserves a rate-limited error', () => {
    expect(fiatValueForBalance('btc', btc, { status: 'error', reason: 'rate-limited' }, NOW_MS))
      .toEqual({ kind: 'error', reason: 'rate-limited' });
  });

  it('returns balance-unavailable for an error balance', () => {
    expect(fiatValueForBalance('btc', { status: 'error' }, fresh.btc, NOW_MS))
      .toEqual({ kind: 'balance-unavailable' });
  });

  it('returns balance-unavailable when an available balance has no value', () => {
    expect(fiatValueForBalance('btc', { status: 'available' }, fresh.btc, NOW_MS))
      .toEqual({ kind: 'balance-unavailable' });
  });

  it('expires a fresh entry as time advances', () => {
    expect(fresh.btc.status).toBe('fresh');
    expect(fiatValueForBalance('btc', btc, fresh.btc, NOW_MS + 11 * 60 * 1000))
      .toEqual({ kind: 'expired' });
  });

  it('values a large holding at a sub-cent DefiLlama price (PLS, price-fix 2026-12-08)', () => {
    // Live harness: 72,286.375144 PLS at the DefiLlama price
    // $0.0000046879083223325536 is worth $0.34. The old path rounded
    // the per-unit price to integer cents first (0.000468… -> 0) and
    // the row read $0.00 and collapsed into the dust group.
    const pls = { status: 'available', value: '72286375144000000000000' } as const;
    const entry = {
      status: 'fresh',
      quote: {
        chain: 'pulsechain',
        assetId: PRICE_ASSET_IDS.pulsechain,
        providerAssetId: 'pulsechain',
        usdPrice: '0.0000046879083223325536',
        providerUpdatedAtMs: NOW_MS - 30_000,
        fetchedAtMs: NOW_MS,
        source: 'DefiLlama',
      },
    } as const;
    expect(
      fiatValueForBalance('pulsechain', pls, entry, NOW_MS),
    ).toMatchObject({ kind: 'fiat', minorUnits: 34, text: '$0.34' });
  });
});

describe('formatUnitPriceUsd', () => {
  it('formats whole-dollar prices with two decimals and separators', () => {
    expect(formatUnitPriceUsd('62683')).toBe('$62,683.00');
    expect(formatUnitPriceUsd('1774.93')).toBe('$1,774.93');
    expect(formatUnitPriceUsd('1000000')).toBe('$1,000,000.00');
  });

  it('rounds a price above one dollar half-up to two decimals', () => {
    expect(formatUnitPriceUsd('1.028')).toBe('$1.03');
  });

  it('keeps up to four decimals below one dollar', () => {
    expect(formatUnitPriceUsd('0.310229')).toBe('$0.3102');
    expect(formatUnitPriceUsd('0.073494')).toBe('$0.0735');
  });

  it('keeps at least two decimals when trimming trailing zeros', () => {
    expect(formatUnitPriceUsd('0.5')).toBe('$0.50');
    expect(formatUnitPriceUsd('0.310200')).toBe('$0.3102');
  });

  it('shows tiny prices with more precision instead of $0.00 (A-11)', () => {
    expect(formatUnitPriceUsd('0.0000004')).toBe('$0.0000004');
    expect(formatUnitPriceUsd('0.00000045')).toBe('$0.00000045');
    expect(formatUnitPriceUsd('0.000001')).toBe('$0.000001');
    expect(formatUnitPriceUsd('0.00000004')).toBe('$0.00000004');
    expect(formatUnitPriceUsd('0.0000000000000000001')).toBe(
      '<$0.000000000000000001',
    );
  });

  it('throws for zero, negative, and invalid input', () => {
    for (const price of ['0', '-1', 'not-a-number', '']) {
      expect(() => formatUnitPriceUsd(price)).toThrow();
    }
  });
});

describe('formatCompactUsd', () => {
  it('abbreviates thousands and above with one decimal', () => {
    expect(formatCompactUsd(1678.63)).toBe('$1.7K');
    expect(formatCompactUsd(62683)).toBe('$62.7K');
    expect(formatCompactUsd(12345678)).toBe('$12.3M');
    expect(formatCompactUsd(750000000000)).toBe('$750B');
    expect(formatCompactUsd(1234567890123)).toBe('$1.2T');
  });

  it('keeps two decimals below one thousand and four significant digits below one dollar', () => {
    expect(formatCompactUsd(999)).toBe('$999.00');
    expect(formatCompactUsd(1)).toBe('$1.00');
    expect(formatCompactUsd(0.2899)).toBe('$0.2899');
    expect(formatCompactUsd(0)).toBe('$0.00');
  });

  it('keeps the sign for negative values and throws for non-finite input', () => {
    expect(formatCompactUsd(-2500)).toBe('-$2.5K');
    // Iter59: boundary promotion and plain sub-dollar text.
    expect(formatCompactUsd(999950)).toBe('$1M');
    expect(formatCompactUsd(999950000)).toBe('$1B');
    expect(formatCompactUsd(0.0000001234)).toBe('$0.0000001234');
    expect(formatCompactUsd(0.99999)).toBe('$1.00');
    expect(formatCompactUsd(999_950_000_000_000)).toBe('$1Q');
    expect(formatCompactUsd(1e21)).toBe('$1,000,000Q');
    expect(() => formatCompactUsd(Number.NaN)).toThrow();
    expect(() => formatCompactUsd(Number.POSITIVE_INFINITY)).toThrow();
  });
});

describe('unitPriceForChain', () => {
  const fresh = parsePriceResponse(freshPayload(), NOW_MS);
  const expired = parsePriceResponse(freshPayload(11 * 60 * 1000), NOW_MS);

  it('returns the formatted unit price for a fresh quote', () => {
    expect(unitPriceForChain(fresh.btc, NOW_MS)).toEqual({
      kind: 'fresh', text: '$62,683.00',
    });
    expect(unitPriceForChain(fresh.trx, NOW_MS)).toEqual({
      kind: 'fresh', text: '$0.3102',
    });
  });

  it('returns missing when no price entry was passed', () => {
    expect(unitPriceForChain(undefined, NOW_MS)).toEqual({ kind: 'missing' });
  });

  it('returns expired for an expired entry', () => {
    expect(unitPriceForChain(expired.btc, NOW_MS)).toEqual({ kind: 'expired' });
  });

  it('expires a fresh entry as time advances', () => {
    expect(unitPriceForChain(fresh.btc, NOW_MS + 11 * 60 * 1000)).toEqual({ kind: 'expired' });
  });

  it('returns unavailable when the coin is absent', () => {
    const payload: Record<string, unknown> = { ...freshPayload() };
    delete payload.bitcoin;
    const entries = parsePriceResponse(payload, NOW_MS);
    expect(unitPriceForChain(entries.btc, NOW_MS)).toEqual({ kind: 'unavailable' });
  });

  it('preserves a rate-limited error', () => {
    expect(unitPriceForChain({ status: 'error', reason: 'rate-limited' }, NOW_MS))
      .toEqual({ kind: 'error', reason: 'rate-limited' });
  });
});

describe('portfolioTotal', () => {
  const fresh = parsePriceResponse(freshPayload(), NOW_MS);
  const expired = parsePriceResponse(freshPayload(11 * 60 * 1000), NOW_MS);
  const zero = { status: 'zero' } as const;
  // All 95 chains at zero: portfolioTotal takes Record<ChainId, BalanceState>.
  const zeros = Object.fromEntries(
    SUPPORTED_CHAINS.map((chain) => [chain, zero]),
  ) as Record<ChainId, BalanceState>;
  const btc = { status: 'available', value: '100000000' } as const;
  const eth = { status: 'available', value: '1500000000000000000' } as const;

  it('returns zero when all balances are zero', () => {
    expect(portfolioTotal(zeros, fresh, NOW_MS)).toEqual({
      status: 'zero', text: '$0.00', partial: false,
      minorUnits: 0,
    });
  });

  it('returns unavailable, never zero, for an empty chain list (Lane E)', () => {
    // Live-caught 2026-12-11: during hydration the watched side's
    // chain list is briefly empty and the all-zero check is
    // vacuously true, so a funded watched wallet painted a settled
    // $0.00 for one frame. No chains is undecidable, never zero.
    expect(portfolioTotal(zeros, fresh, NOW_MS, [])).toEqual({
      status: 'unavailable', text: 'Unavailable', partial: false,
      minorUnits: 0,
    });
  });

  it('totals 1 BTC alongside three zero balances', () => {
    expect(portfolioTotal({ ...zeros, btc }, fresh, NOW_MS)).toMatchObject({
      status: 'total', text: '$62,683.00',
    });
  });

  it('reports the priced subtotal in minorUnits for the combined hero', () => {
    // Watch-only display programme: the dashboard totals the vault
    // and the watched wallets separately and sums the two minorUnits,
    // so the combined hero and its split share one honest number.
    expect(portfolioTotal({ ...zeros, btc }, fresh, NOW_MS).minorUnits).toBe(6268300);
    expect(portfolioTotal(zeros, fresh, NOW_MS).minorUnits).toBe(0);
  });

  it('excludes expired ETH from the partial subtotal', () => {
    const entries = { ...fresh, eth: expired.eth };
    expect(portfolioTotal({ ...zeros, btc, eth }, entries, NOW_MS)).toEqual({
      status: 'partial', text: '$62,683.00', partial: true,
      minorUnits: 6268300,
    });
  });

  it('returns unavailable when all nonzero balances have expired quotes', () => {
    const balances = {
      ...zeros,
      btc, eth,
      trx: { status: 'available', value: '1000000' },
      ton: { status: 'available', value: '1000000000' },
    } as const;
    expect(portfolioTotal(balances, expired, NOW_MS)).toMatchObject({
      status: 'unavailable', text: 'Unavailable',
    });
  });

  it('produces a partial total over an unavailable balance (failed chain counts as 0)', () => {
    // Phase 3, Lane H: the all-or-nothing gate is gone — a failed chain
    // contributes 0 (Safe's aggregateBalance shape) and the total reads
    // Partial instead of blanking.
    const balances = { ...zeros, btc, eth: { status: 'unavailable' } } as const;
    expect(portfolioTotal(balances, fresh, NOW_MS)).toEqual({
      status: 'partial',
      text: '$62,683.00',
      partial: true,
      minorUnits: 6268300,
    });
  });

  it('produces a partial total over an error balance', () => {
    const balances = {
      ...zeros,
      btc,
      eth: { status: 'error', reason: 'rpc-error' },
    } as const;
    expect(portfolioTotal(balances, fresh, NOW_MS)).toEqual({
      status: 'partial',
      text: '$62,683.00',
      partial: true,
      minorUnits: 6268300,
    });
  });

  it('returns unavailable while any balance is loading', () => {
    const balances = { ...zeros, btc, eth: { status: 'loading' } } as const;
    expect(portfolioTotal(balances, fresh, NOW_MS).status).toBe('unavailable');
  });

  it('returns a clean $0.00 total when every loaded balance is zero and a chain failed', () => {
    // Marketing fix, Lane 1: a fresh wallet whose SOL balance errors (the
    // old 403) and DOGE flakes has every other balance zero — the loaded
    // total is genuinely $0.00, so the hero reads a clean $0.00 (the
    // failed chain is disclosed by partial: true, which the dashboard
    // renders as a quiet note under the hero, never as "$0.00 (Partial)").
    const balances = { ...zeros, sol: { status: 'error', reason: 'rpc-error' } } as const;
    expect(portfolioTotal(balances, fresh, NOW_MS)).toEqual({
      status: 'zero',
      text: '$0.00',
      partial: true,
      minorUnits: 0,
    });
  });

  it('returns unavailable when every balance failed and none loaded as zero', () => {
    const failed = Object.fromEntries(
      Object.keys(zeros).map((chain) => [chain, { status: 'unavailable' }]),
    ) as Record<string, { status: 'unavailable' }>;
    expect(portfolioTotal(failed as never, fresh, NOW_MS)).toEqual({
      status: 'unavailable',
      text: 'Unavailable',
      partial: false,
      minorUnits: 0,
    });
  });

  it('adds priced token values to the hero total', () => {
    // Token gaps, item 7: the hero totals the whole portfolio, natives
    // + tokens. 1 BTC ($62,683.00) + $25.00 of tokens = $62,708.00.
    const tokens = { minorUnits: [2500], partial: false, loadedZero: false, unpricedNonzero: false };
    expect(portfolioTotal({ ...zeros, btc }, fresh, NOW_MS, undefined, tokens)).toEqual({
      status: 'total',
      text: '$62,708.00',
      partial: false,
      minorUnits: 6270800,
    });
  });

  it('returns a clean $0.00 total when a token failed and all natives are zero', () => {
    // Same shape as the failed-chain case above: the $0.00 total is
    // clean, the failure rides on partial: true for the quiet note.
    const tokens = { minorUnits: [], partial: true, loadedZero: false, unpricedNonzero: false };
    expect(portfolioTotal(zeros, fresh, NOW_MS, undefined, tokens)).toEqual({
      status: 'zero',
      text: '$0.00',
      partial: true,
      minorUnits: 0,
    });
  });

  it('returns unavailable when a loaded non-zero token has no fresh price', () => {
    // A known non-zero amount with an unknown price must never read $0.00.
    const tokens = { minorUnits: [], partial: true, loadedZero: false, unpricedNonzero: true };
    expect(portfolioTotal(zeros, fresh, NOW_MS, undefined, tokens)).toEqual({
      status: 'unavailable',
      text: 'Unavailable',
      partial: false,
      minorUnits: 0,
    });
  });

  it('still returns zero when all natives and tokens loaded as zero', () => {
    const tokens = { minorUnits: [], partial: false, loadedZero: true, unpricedNonzero: false };
    expect(portfolioTotal(zeros, fresh, NOW_MS, undefined, tokens)).toEqual({
      status: 'zero',
      text: '$0.00',
      partial: false,
      minorUnits: 0,
    });
  });
});

describe('quoteFreshnessLabel', () => {
  function freshQuote() {
    const entry = parsePriceResponse(freshPayload(), NOW_MS).btc;
    expect(entry.status).toBe('fresh');
    if (entry.status !== 'fresh') throw new Error('Expected a fresh BTC quote');
    return entry.quote;
  }

  it('labels a 10-second-old quote as just updated', () => {
    const quote = { ...freshQuote(), providerUpdatedAtMs: NOW_MS - 10_000 };
    expect(quoteFreshnessLabel(quote, NOW_MS)).toBe('Updated just now');
  });

  it('labels a two-minute-old quote in minutes', () => {
    const quote = { ...freshQuote(), providerUpdatedAtMs: NOW_MS - 2 * 60 * 1000 };
    expect(quoteFreshnessLabel(quote, NOW_MS)).toBe('Updated 2 min ago');
  });

  it('labels a 90-minute-old quote with its provider time', () => {
    const providerUpdatedAtMs = NOW_MS - 90 * 60 * 1000;
    const quote = { ...freshQuote(), providerUpdatedAtMs };
    const time = new Date(providerUpdatedAtMs).toLocaleTimeString('en-GB', {
      hour: '2-digit', minute: '2-digit', hour12: false,
    });
    expect(quoteFreshnessLabel(quote, NOW_MS)).toBe(`Updated ${time}`);
  });

  it('iter63: a quote from another day names its date', () => {
    const providerUpdatedAtMs = NOW_MS - 26 * 3_600_000;
    const quote = { ...freshQuote(), providerUpdatedAtMs };
    const stamp = new Date(providerUpdatedAtMs).toLocaleString('en-GB', {
      day: 'numeric', month: 'short', year: 'numeric',
      hour: '2-digit', minute: '2-digit', hour12: false,
    });
    expect(quoteFreshnessLabel(quote, NOW_MS)).toBe(`Updated ${stamp}`);
  });

  it('labels a provider timestamp 30 seconds in the future as just updated', () => {
    const quote = { ...freshQuote(), providerUpdatedAtMs: NOW_MS + 30_000 };
    expect(quoteFreshnessLabel(quote, NOW_MS)).toBe('Updated just now');
  });

  it('iter60: a non-finite stamp names the time unknown, never Invalid Date', () => {
    const quote = { ...freshQuote(), providerUpdatedAtMs: Number.NaN };
    expect(quoteFreshnessLabel(quote, NOW_MS)).toBe(
      'Updated at an unknown time',
    );
    const future = { ...freshQuote(), providerUpdatedAtMs: NOW_MS + 3_600_000 };
    expect(quoteFreshnessLabel(future, NOW_MS)).not.toBe('Updated just now');
    const nearFuture = {
      ...freshQuote(),
      providerUpdatedAtMs: NOW_MS + 30 * 60_000,
    };
    expect(quoteFreshnessLabel(nearFuture, NOW_MS)).not.toBe(
      'Updated 1 min ago',
    );
  });
});

describe('iter60 formatSupplyAmount', () => {
  it('keeps significant digits below one instead of reading zero', () => {
    expect(formatSupplyAmount(0.000123)).toBe('0.000123');
    expect(formatSupplyAmount(0.0009)).toBe('0.0009');
    expect(formatSupplyAmount(0.5)).toBe('0.5');
    expect(formatSupplyAmount(1e-13)).toBe('<0.000000000001');
  });
  it('groups whole supplies and refuses non-positive figures', () => {
    expect(formatSupplyAmount(50_000_000_000)).toBe('50,000,000,000');
    expect(formatSupplyAmount(1234.5678)).toBe('1,234.568');
    expect(formatSupplyAmount(0)).toBeNull();
    expect(formatSupplyAmount(Number.NaN)).toBeNull();
    expect(formatSupplyAmount(-5)).toBeNull();
  });
});

describe('usePrices', () => {
  let originalFetch: typeof globalThis.fetch;
  let latest: ReturnType<typeof usePrices> | null = null;
  function Probe(): null { latest = usePrices(); return null; }

  beforeEach(() => {
    vi.clearAllMocks();
    resetPriceMountFreshnessForTests();
    originalFetch = globalThis.fetch;
    latest = null;
    vi.spyOn(Date, 'now').mockReturnValue(NOW_MS);
  });
  afterEach(() => {
    globalThis.fetch = originalFetch;
    vi.restoreAllMocks();
  });

  // Lane C: the hook now fetches the keyless fallbacks (CoinLore,
  // DexScreener, TonAPI, Coinbase) for any chain whose CoinGecko
  // quote is not fresh, so a stub must route by URL — a
  // sequence-based stub would hand the CoinGecko payload to a
  // fallback call (or vice versa). Fallback URLs answer with an
  // empty body here (no pair / no coin), so the fallback resolves
  // honestly unavailable and the test observes the CoinGecko path.
  // Lane C: the stubbed fetch response shape. The explicit return
  // type keeps tsc from inferring the multi-branch stub literals
  // circularly (TS2577/TS7023 on the inline `headers.get`).
  type StubPriceResponse = {
    ok: boolean;
    status: number;
    json?: () => Promise<unknown>;
    headers?: { get: (name: string) => string | null };
  };
  const isCoinGeckoCall = (call: unknown[]): boolean =>
    typeof call[0] === 'string' &&
    (call[0] as string).includes('api.coingecko.com');
  const coinGeckoCalls = (stub: {
    mock: { calls: unknown[][] };
  }): unknown[][] => stub.mock.calls.filter(isCoinGeckoCall);
  const fallbackEmptyResponse = (): StubPriceResponse => ({
    ok: true,
    status: 200,
    json: async () => [],
    headers: { get: () => null },
  });

  async function mount() {
    const div = document.createElement('div');
    document.body.appendChild(div);
    (globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;
    const root = createRoot(div);
    await act(async () => { root.render(<Probe />); });
    return {
      div, root,
      cleanup: async () => {
        await act(async () => { root.unmount(); });
        div.remove();
      },
    };
  }

  function ProbeWithSleep({
    sleep,
  }: {
    sleep: (ms: number) => Promise<void>;
  }) {
    latest = usePrices({ sleep });
    return null;
  }

  async function mountWithSleep(sleep: (ms: number) => Promise<void>) {
    const { createElement } = await import('react');
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);

    await act(async () => {
      root.render(createElement(ProbeWithSleep, { sleep }));
    });

    return {
      div,
      root,
      cleanup: async () => {
        await act(async () => {
          root.unmount();
        });
        div.remove();
      },
    };
  }

  it('stays idle on mount and loads fresh prices on refresh', async () => {
    const stub = vi.fn(async () => ({
      ok: true, status: 200,
      json: async () => freshPayload(),
      headers: { get: () => null },
    }));
    vi.stubGlobal('fetch', stub);
    const { cleanup } = await mount();
    try {
      expect(latest!.state).toMatchObject({ status: 'idle', lastFetchedAtMs: null });
      expect(stub).not.toHaveBeenCalled();
      await act(async () => {
        latest?.refresh();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
      });
      expect(latest!.state.status).toBe('ready');
      const entries = Object.values(latest!.state.entries);
      expect(entries).toHaveLength(95);
      for (const entry of entries) expect(entry).toMatchObject({ status: 'fresh' });
      expect(Number.isFinite(latest!.state.lastFetchedAtMs)).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('skips the mount fetch when the same feed fetched inside the freshness window', async () => {
    // Mount-fetch freshness guard (fix-everything-remaining, Lane B,
    // item 5): a remount seconds after a fetch settles starts 'ready'
    // on the cached entries instead of re-firing the whole feed, so a
    // failing leg is retried once per interval, not once per mount.
    localStorage.removeItem(PRICE_CACHE_KEY);
    const cleanups: Array<() => void | Promise<void>> = [];
    try {
      const stub = vi.fn(async () => ({
        ok: true,
        status: 200,
        json: async () => freshPayload(),
        headers: { get: () => null },
      }));
      vi.stubGlobal('fetch', stub);
      cleanups.push((await mount()).cleanup);
      await act(async () => {
        latest?.refresh();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
      });
      expect(latest!.state.status).toBe('ready');
      expect(stub).toHaveBeenCalled();

      const secondStub = vi.fn();
      vi.stubGlobal('fetch', secondStub);
      cleanups.push((await mount()).cleanup);
      // Same frozen clock, so the first fetch is inside the window:
      // the remount starts settled and fetches nothing.
      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.lastFetchedAtMs).toBe(NOW_MS);
      expect(secondStub).not.toHaveBeenCalled();

      // Past the window the remount starts idle again (and may fetch).
      vi.spyOn(Date, 'now').mockReturnValue(NOW_MS + 61_000);
      cleanups.push((await mount()).cleanup);
      expect(latest!.state.status).toBe('idle');
      expect(secondStub).not.toHaveBeenCalled();
    } finally {
      for (const cleanup of cleanups) {
        try {
          await cleanup();
        } catch {
          // Best-effort test teardown.
        }
      }
      localStorage.removeItem(PRICE_CACHE_KEY);
    }
  });

  // 15 s budget: the fixed 4 s back-off wait measures ~4.06 s in CI,
  // too close to the 5 s default under load. Assertions unchanged.
  it('reports network errors when fetch throws', async () => {
    // No previous quotes: the refresh must settle with network errors.
    localStorage.removeItem(PRICE_CACHE_KEY);
    const stub = vi.fn(async () => { throw new Error('down'); });
    vi.stubGlobal('fetch', stub);
    const { cleanup } = await mount();
    try {
      await act(async () => {
        latest?.refresh();
        // The hook retries transient failures twice (1000 ms + 2000 ms
        // back-off) before settling on network errors; wait it out.
        await new Promise((resolve) => setTimeout(resolve, 4000));
      });
      expect(latest!.state.status).toBe('ready');
      const entries = Object.values(latest!.state.entries);
      expect(entries).toHaveLength(95);
      for (const entry of entries) expect(entry).toMatchObject({ status: 'error', reason: 'network' });
      // Three CoinGecko attempts. The fallback calls throw too (the
      // same dead network) and are not CoinGecko attempts.
      expect(coinGeckoCalls(stub)).toHaveLength(3);
    } finally {
      await cleanup();
    }
  }, 15_000);

  // 15 s budget: same fixed 4 s back-off wait as above.
  it('does not stamp an update or arm the mount guard when a fetch delivers no fresh quote (Lane D)', async () => {
    // Lane D (price-loading fix, 2026-12-11): a settle with zero fresh
    // entries — CoinGecko 429s and every fallback leg answers empty —
    // must not claim "Prices updated HH:MM" and must not suppress the
    // next mount's retry for 60 s. The stamp and the guard advance
    // only on a fetch that delivered a fresh quote.
    localStorage.removeItem(PRICE_CACHE_KEY);
    const stub = vi.fn(async (url: unknown): Promise<StubPriceResponse> => {
      if (typeof url === 'string' && url.includes('api.coingecko.com')) {
        return {
          ok: false,
          status: 429,
          headers: {
            get: (name: string) =>
              name.toLowerCase() === 'retry-after' ? '1' : null,
          },
        };
      }
      return fallbackEmptyResponse();
    });
    vi.stubGlobal('fetch', stub);
    const { cleanup } = await mount();
    try {
      await act(async () => {
        latest?.refresh();
        // The hook retries a rate-limited fetch twice (1 s + 2 s
        // back-off) before settling on the errors; wait it out.
        await new Promise((resolve) => setTimeout(resolve, 4000));
      });
      expect(latest!.state.status).toBe('ready');
      const entries = Object.values(latest!.state.entries);
      expect(entries).toHaveLength(95);
      for (const entry of entries) expect(entry.status).not.toBe('fresh');
      // One CoinGecko attempt (Batch 2: no in-cycle 429 retry), and still no update stamp: the
      // fetch delivered nothing fresh.
      expect(coinGeckoCalls(stub)).toHaveLength(1);
      expect(latest!.state.lastFetchedAtMs).toBeNull();
    } finally {
      await cleanup();
    }
    // A remount right after the failed fetch starts idle and may
    // retry — the guard was not armed by a fetch that delivered
    // nothing fresh.
    const secondStub = vi.fn();
    vi.stubGlobal('fetch', secondStub);
    const second = await mount();
    try {
      expect(latest!.state.status).toBe('idle');
      expect(latest!.state.lastFetchedAtMs).toBeNull();
      expect(secondStub).not.toHaveBeenCalled();
    } finally {
      await second.cleanup();
    }
  }, 15_000);

  it('keeps the last update stamp when a fetch throws or fetch is unavailable (Lane E, G5)', async () => {
    // Lane E (G5): after one good fetch, a thrown fetch (and the
    // no-fetch branch) must keep the last real "Prices updated"
    // stamp and the last-good entries, not blank the stamp.
    localStorage.removeItem(PRICE_CACHE_KEY);
    const good = vi.fn(async (url: unknown): Promise<StubPriceResponse> => {
      if (typeof url === 'string' && url.includes('api.coingecko.com')) {
        return { ok: true, status: 200, json: async () => freshPayload(), headers: { get: () => null } };
      }
      return fallbackEmptyResponse();
    });
    vi.stubGlobal('fetch', good);
    const { cleanup } = await mountWithSleep(async () => {});
    try {
      await act(async () => {
        latest?.refresh();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
      });
      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.lastFetchedAtMs).toBe(NOW_MS);

      // Five seconds later the network dies: the stamp stays at the
      // last real update, and last-good quotes are kept.
      vi.spyOn(Date, 'now').mockReturnValue(NOW_MS + 5_000);
      const down = vi.fn(async () => { throw new Error('down'); });
      vi.stubGlobal('fetch', down);
      await act(async () => {
        latest?.refresh();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
      });
      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.lastFetchedAtMs).toBe(NOW_MS);
      expect(
        Object.values(latest!.state.entries).some((entry) => entry.status === 'fresh'),
      ).toBe(true);

      // The no-fetch branch keeps the stamp too.
      vi.stubGlobal('fetch', undefined);
      delete (globalThis as Record<string, unknown>).fetch;
      await act(async () => { latest?.refresh(); });
      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.lastFetchedAtMs).toBe(NOW_MS);
    } finally {
      await cleanup();
      localStorage.removeItem(PRICE_CACHE_KEY);
    }
  });

  it('stamps a minority-fresh settle but does not arm the mount guard (Lane E, partial-fresh)', async () => {
    // Partial-fresh decision: the stamp advances on at least one
    // fresh quote (one real quote is a real update), but the
    // mount-fetch guard arms only on a majority-fresh settle, so a
    // mostly-failed feed retries on remount instead of sitting on
    // stale entries for 60 s.
    localStorage.removeItem(PRICE_CACHE_KEY);
    const stub = vi.fn(async (url: unknown): Promise<StubPriceResponse> => {
      if (typeof url === 'string' && url.includes('api.coingecko.com')) {
        return {
          ok: true,
          status: 200,
          json: async () => ({
            bitcoin: { usd: 62683, last_updated_at: secondsBefore(30_000) },
          }),
          headers: { get: () => null },
        };
      }
      return fallbackEmptyResponse();
    });
    vi.stubGlobal('fetch', stub);
    const first = await mount();
    try {
      await act(async () => {
        latest?.refresh();
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
      });
      expect(latest!.state.status).toBe('ready');
      const fresh = Object.values(latest!.state.entries).filter(
        (entry) => entry.status === 'fresh',
      );
      expect(fresh.length).toBeGreaterThan(0);
      expect(fresh.length * 2).toBeLessThanOrEqual(95);
      expect(latest!.state.lastFetchedAtMs).toBe(NOW_MS);
    } finally {
      await first.cleanup();
    }
    // A remount right after starts idle and may retry — the guard
    // was not armed by a minority-fresh settle.
    const secondStub = vi.fn();
    vi.stubGlobal('fetch', secondStub);
    const second = await mount();
    try {
      expect(latest!.state.status).toBe('idle');
      expect(secondStub).not.toHaveBeenCalled();
    } finally {
      await second.cleanup();
      localStorage.removeItem(PRICE_CACHE_KEY);
    }
  });

  it('ignores duplicate refresh calls while loading', async () => {
    const stub = vi.fn(() => new Promise(() => {}));
    vi.stubGlobal('fetch', stub);
    const { cleanup } = await mount();
    try {
      await act(async () => {
        latest?.refresh();
        latest?.refresh();
      });
      expect(stub).toHaveBeenCalledTimes(1);
    } finally {
      await cleanup();
    }
  });

  it('reports network errors when fetch is unavailable', async () => {
    // No previous quotes: the refresh must settle with network errors.
    localStorage.removeItem(PRICE_CACHE_KEY);
    vi.stubGlobal('fetch', undefined);
    delete (globalThis as Record<string, unknown>).fetch;
    const { cleanup } = await mount();
    try {
      await act(async () => { latest?.refresh(); });
      expect(latest!.state.status).toBe('ready');
      const entries = Object.values(latest!.state.entries);
      expect(entries).toHaveLength(95);
      for (const entry of entries) expect(entry).toMatchObject({ status: 'error', reason: 'network' });
    } finally {
      await cleanup();
    }
  });

  it('seeds fresh entries from cache on mount without fetching', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const cached = parsePriceResponse(freshPayload(), NOW_MS);
      saveCachedPrices(cached, NOW_MS);
      expect(loadCachedPrices(NOW_MS)).toEqual(cached);

      const fetchStub = vi.fn();
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mount());

      expect(latest!.state.status).toBe('idle');
      expect(latest!.state.entries).toEqual(cached);
      for (const entry of Object.values(latest!.state.entries)) {
        expect(entry.status).toBe('fresh');
      }
      expect(fetchStub).not.toHaveBeenCalled();
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('settles a 429 without an in-cycle retry (Batch 2: the next poll retries after cooldown)', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const payload = freshPayload();
      const sleep = vi.fn((_ms: number) => Promise.resolve());
      let coinGeckoCallCount = 0;
      const fetchStub = vi.fn(async (url: RequestInfo | URL): Promise<StubPriceResponse> => {
        if (!String(url).includes('api.coingecko.com')) {
          return fallbackEmptyResponse();
        }
        coinGeckoCallCount += 1;
        if (coinGeckoCallCount === 1) {
          return {
            ok: false,
            status: 429,
            headers: { get: () => '30' },
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => payload,
        };
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });

      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.entries.eth.status).toBe('error');
      expect(coinGeckoCalls(fetchStub)).toHaveLength(1);
      expect(sleep.mock.calls.map(([ms]) => ms)).toEqual([]);
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('retries a thrown fetch after 1000 ms and settles with fresh entries', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const payload = freshPayload();
      const sleep = vi.fn((_ms: number) => Promise.resolve());
      let coinGeckoCallCount = 0;
      const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
        if (!String(url).includes('api.coingecko.com')) {
          return fallbackEmptyResponse();
        }
        coinGeckoCallCount += 1;
        if (coinGeckoCallCount === 1) {
          throw new TypeError('Network request failed');
        }
        return {
          ok: true,
          status: 200,
          json: async () => payload,
        };
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });

      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.entries).toEqual(
        parsePriceResponse(payload, NOW_MS),
      );
      expect(coinGeckoCalls(fetchStub)).toHaveLength(2);
      expect(sleep.mock.calls.map(([ms]) => ms)).toEqual([1000]);
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('settles after one 429 attempt with rate-limited errors (Batch 2 cooldown)', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const sleep = vi.fn((_ms: number) => Promise.resolve());
      const fetchStub = vi.fn().mockResolvedValue({
        ok: false,
        status: 429,
        headers: { get: () => '30' },
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });

      expect(latest!.state.status).toBe('ready');
      expect(Object.values(latest!.state.entries)).toHaveLength(95);
      for (const entry of Object.values(latest!.state.entries)) {
        expect(entry).toMatchObject({
          status: 'error',
          reason: 'rate-limited',
        });
      }
      // One CoinGecko attempt; a rate-limited host is not
      // re-fired inside the cycle (Batch 2).
      expect(coinGeckoCalls(fetchStub)).toHaveLength(1);
      expect(sleep).toHaveBeenCalledTimes(0);
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('keeps the last good quotes when a refresh ends rate-limited', async () => {
    // Item 11/12: a 429 after a good load used to blank every price on
    // screen ("Price error" on all rows). The settled quotes stay until
    // a newer fetch replaces them.
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const payload = freshPayload();
      const expected = parsePriceResponse(payload, NOW_MS);
      const sleep = vi.fn((_ms: number) => Promise.resolve());
      let coinGeckoCallCount = 0;
      const fetchStub = vi.fn(async (url: RequestInfo | URL): Promise<StubPriceResponse> => {
        if (!String(url).includes('api.coingecko.com')) {
          return fallbackEmptyResponse();
        }
        coinGeckoCallCount += 1;
        if (coinGeckoCallCount === 1) {
          return {
            ok: true,
            status: 200,
            json: async () => payload,
            headers: { get: () => null },
          };
        }
        return {
          ok: false,
          status: 429,
          headers: { get: () => '30' },
        };
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });
      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.entries).toEqual(expected);

      await act(async () => {
        latest!.refresh();
      });
      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.entries).toEqual(expected);
      expect(coinGeckoCalls(fetchStub)).toHaveLength(2);
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('carries the last-good 24h change onto a fallback quote with a stale marker (F5, L4)', async () => {
    // A fallback quote (DexScreener here) carries no 24 h movement,
    // so a refresh that falls back after a good CoinGecko load used
    // to drop the figure until the next successful CoinGecko fetch —
    // the 24 h column vanished at random across refreshes. The
    // movement carries onto the fallback quote, marked stale.
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      // Phase 1: CoinGecko fresh, Fantom with a 24 h movement.
      const payload = {
        ...freshPayload(),
        fantom: {
          usd: 0.02543177,
          last_updated_at: secondsBefore(30_000),
          usd_24h_change: 1.5,
        },
      };
      const sleep = vi.fn((_ms: number) => Promise.resolve());
      // Live shape, DexScreener tokens/v1/fantom/<WFTM>, 2026-11-23:
      // the top pair is BOO/WFTM, WFTM as the quote token.
      const wftmPair = {
        chainId: 'fantom',
        dexId: 'spookyswap',
        pairAddress: '0xEc7178F4C41f346b2721907F5cF7628E388A7a58',
        baseToken: {
          address: '0x841FAD6EAe12c286d1Fd18d1d525DFfA75C7EFFE',
          name: 'SpookyToken',
          symbol: 'BOO',
        },
        quoteToken: {
          address: '0x21be370d5312f44cB42ce377BC9b8a0cEF1A4C83',
          name: 'Wrapped Fantom',
          symbol: 'WFTM',
        },
        priceNative: '0.8779',
        priceUsd: '0.02610',
        liquidity: { usd: 54560.39, base: 2090000, quote: 1835000 },
      };
      let coinGeckoCallCount = 0;
      const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
        const u = String(url);
        if (u.includes('tokens/v1/fantom')) {
          return {
            ok: true,
            status: 200,
            json: async () => [wftmPair],
            headers: { get: () => null },
          };
        }
        if (!u.includes('api.coingecko.com')) {
          return fallbackEmptyResponse();
        }
        coinGeckoCallCount += 1;
        if (coinGeckoCallCount === 1) {
          return {
            ok: true,
            status: 200,
            json: async () => payload,
            headers: { get: () => null },
          };
        }
        return {
          ok: false,
          status: 429,
          headers: { get: () => '30' },
        };
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });
      expect(latest!.state.status).toBe('ready');
      const first = latest!.state.entries.fantom;
      expect(first.status).toBe('fresh');
      if (first.status === 'fresh') {
        expect(first.quote.source).toBe('CoinGecko');
        expect(first.quote.change24hPct).toBe(1.5);
        expect(first.quote.change24hStale).toBeUndefined();
      }

      await act(async () => {
        latest!.refresh();
      });
      expect(latest!.state.status).toBe('ready');
      const second = latest!.state.entries.fantom;
      expect(second.status).toBe('fresh');
      if (second.status === 'fresh') {
        // The fallback answered the price; the movement is the
        // carried last-good one, marked stale — never dropped.
        expect(second.quote.source).toBe('DexScreener');
        expect(second.quote.change24hPct).toBe(1.5);
        expect(second.quote.change24hStale).toBe(true);
      }
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('accepts a mixed fresh/unavailable result without retrying', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const payload = Object.fromEntries(
        Object.entries(freshPayload()).slice(1),
      );
      // Dropping the first entry (bitcoin) leaves two chains
      // unavailable, not one: rootstock is priced via the bitcoin
      // CoinGecko id (RBTC tracks BTC), so it goes unavailable too.
      const mixed = parsePriceResponse(payload, NOW_MS);
      expect(
        Object.values(mixed).filter((entry) => entry.status === 'fresh'),
      ).toHaveLength(93);
      expect(
        Object.values(mixed).filter(
          (entry) => entry.status === 'unavailable',
        ),
      ).toHaveLength(2);

      const sleep = vi.fn((_ms: number) => Promise.resolve());
      const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
        if (!String(url).includes('api.coingecko.com')) {
          return fallbackEmptyResponse();
        }
        return {
          ok: true,
          status: 200,
          json: async () => payload,
        };
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });

      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.entries).toEqual(mixed);
      expect(coinGeckoCalls(fetchStub)).toHaveLength(1);
      expect(sleep).not.toHaveBeenCalled();
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('fills an expired Fantom quote from the DexScreener fallback (Lane C)', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      // CoinGecko's live Fantom quote: $0.02543177, ~8h stale, so it
      // parses as expired while every other chain is fresh.
      const payload = {
        ...freshPayload(),
        fantom: {
          usd: 0.02543177,
          last_updated_at: secondsBefore(8 * 3_600_000),
        },
      };
      const sleep = vi.fn((_ms: number) => Promise.resolve());
      // Live shape, DexScreener tokens/v1/fantom/<WFTM>, 2026-11-23:
      // the top pair is BOO/WFTM, WFTM as the quote token.
      const wftmPair = {
        chainId: 'fantom',
        dexId: 'spookyswap',
        pairAddress: '0xEc7178F4C41f346b2721907F5cF7628E388A7a58',
        baseToken: {
          address: '0x841FAD6EAe12c286d1Fd18d1d525DFfA75C7EFFE',
          name: 'SpookyToken',
          symbol: 'BOO',
        },
        quoteToken: {
          address: '0x21be370d5312f44cB42ce377BC9b8a0cEF1A4C83',
          name: 'Wrapped Fantom',
          symbol: 'WFTM',
        },
        priceNative: '0.8779',
        priceUsd: '0.02610',
        liquidity: { usd: 54560.39, base: 2090000, quote: 1835000 },
      };
      const fetchStub = vi.fn(async (url: RequestInfo | URL) => {
        const u = String(url);
        if (u.includes('api.coingecko.com')) {
          return { ok: true, status: 200, json: async () => payload };
        }
        if (u.includes('tokens/v1/fantom')) {
          return {
            ok: true,
            status: 200,
            json: async () => [wftmPair],
            headers: { get: () => null },
          };
        }
        return fallbackEmptyResponse();
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mountWithSleep(sleep));

      await act(async () => {
        latest!.refresh();
      });

      expect(latest!.state.status).toBe('ready');
      const fantom = latest!.state.entries.fantom;
      expect(fantom.status).toBe('fresh');
      if (fantom.status === 'fresh') {
        expect(fantom.quote.source).toBe('DexScreener');
        expect(Number(fantom.quote.usdPrice)).toBeCloseTo(0.02973, 4);
      }
      expect(latest!.state.entries.btc?.status).toBe('fresh');
      if (latest!.state.entries.btc?.status === 'fresh') {
        expect(latest!.state.entries.btc.quote.source).toBe('CoinGecko');
      }
      expect(
        fetchStub.mock.calls.some(([u]) =>
          String(u).includes('tokens/v1/fantom'),
        ),
      ).toBe(true);
      expect(sleep).not.toHaveBeenCalled();
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });

  it('writes successful refresh results to localStorage', async () => {
    localStorage.removeItem(PRICE_CACHE_KEY);
    let cleanup: (() => void | Promise<void>) | undefined;

    try {
      const payload = freshPayload();
      const expected = parsePriceResponse(payload, NOW_MS);
      const fetchStub = vi.fn().mockResolvedValue({
        ok: true,
        status: 200,
        json: async () => payload,
      });
      vi.stubGlobal('fetch', fetchStub);

      ({ cleanup } = await mount());

      await act(async () => {
        latest!.refresh();
      });

      expect(latest!.state.status).toBe('ready');
      expect(latest!.state.entries).toEqual(expected);
      expect(localStorage.getItem(PRICE_CACHE_KEY)).not.toBeNull();
      expect(loadCachedPrices(NOW_MS)).toEqual(expected);
    } finally {
      try {
        await cleanup?.();
      } finally {
        localStorage.removeItem(PRICE_CACHE_KEY);
      }
    }
  });
});

describe('usePrices devnet (temporary devnet mode)', () => {
  let devnetLatest: ReturnType<typeof usePrices> | null = null;

  function ProbeDevnet(): null {
    // Round 2, item 6: the devnet option is gone — the feed is public
    // market data, so it loads in devnet mode exactly as on mainnet.
    devnetLatest = usePrices();
    return null;
  }

  beforeEach(() => {
    vi.clearAllMocks();
    resetPriceMountFreshnessForTests();
    devnetLatest = null;
    localStorage.clear();
    vi.spyOn(Date, 'now').mockReturnValue(NOW_MS);
  });

  afterEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  async function mountDevnet() {
    const div = document.createElement('div');
    document.body.appendChild(div);
    (globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;
    const root = createRoot(div);
    await act(async () => {
      root.render(<ProbeDevnet />);
    });
    return {
      div,
      root,
      cleanup: async () => {
        await act(async () => {
          root.unmount();
        });
        div.remove();
      },
    };
  }

  it('loads cached prices and fetches live prices in devnet mode', async () => {
    // Seed a fresh cache: the probe shows it, as on mainnet — the
    // per-unit price is public market data for the native asset, and
    // the devnet gate that starved the feed is gone (Round 2, item 6).
    // Fiat valuation of test balances stays off at the display layer
    // (dashboard hero, asset rows), not by starving this feed.
    saveCachedPrices(parsePriceResponse(freshPayload(), NOW_MS), NOW_MS);
    expect(loadCachedPrices(NOW_MS)).not.toBeNull();
    const stub = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
      headers: { get: () => null },
    }));
    vi.stubGlobal('fetch', stub);
    const { cleanup } = await mountDevnet();
    try {
      expect(devnetLatest!.state).toMatchObject({
        status: 'idle',
        lastFetchedAtMs: null,
      });
      // The seeded cache is visible immediately.
      expect(devnetLatest!.state.entries.btc).toMatchObject({
        status: 'fresh',
      });
      await act(async () => {
        devnetLatest?.refresh();
        await Promise.resolve();
      });
      expect(stub).toHaveBeenCalled();
      expect(devnetLatest!.state.status).toBe('ready');
      for (const entry of Object.values(devnetLatest!.state.entries)) {
        expect(entry).toMatchObject({ status: 'fresh' });
      }
    } finally {
      await cleanup();
    }
  });
});

// TEST-DATA-001 (rule: 24 h movement comes from CoinGecko's
// usd_24h_change on the same /simple/price call; no movement is ever
// invented): parses the field onto the quote when present.
describe('24h change (Lane 4, UX-major data)', () => {
  it('parses usd_24h_change onto the quote when CoinGecko sends it', () => {
    const payload = {
      ...freshPayload(),
      bitcoin: {
        usd: 62683,
        last_updated_at: secondsBefore(30_000),
        usd_24h_change: 2.3456,
      },
    };
    const entry = parsePriceResponse(payload, NOW_MS).btc;
    expect(entry).toMatchObject({
      status: 'fresh',
      quote: { usdPrice: '62683', change24hPct: 2.3456 },
    });
  });

  // TEST-DATA-002 (regression: a missing / non-finite change must
  // read as no movement, never 0.00%).
  it('omits the change, never 0.00%, when the field is absent or not a finite number', () => {
    const without = parsePriceResponse(freshPayload(), NOW_MS).btc;
    expect(without.status).toBe('fresh');
    if (without.status === 'fresh') {
      expect(without.quote.change24hPct).toBeUndefined();
      expect('change24hPct' in without.quote).toBe(false);
    }
    for (const change of ['2.3', Number.NaN, Number.POSITIVE_INFINITY]) {
      const payload = {
        ...freshPayload(),
        bitcoin: {
          usd: 62683,
          last_updated_at: secondsBefore(30_000),
          usd_24h_change: change,
        },
      };
      const entry = parsePriceResponse(payload, NOW_MS).btc;
      expect(entry.status).toBe('fresh');
      if (entry.status === 'fresh') {
        expect(entry.quote.change24hPct).toBeUndefined();
      }
    }
  });

  // TEST-DATA-003 (rule: movements render signed, two decimals).
  it('formats a movement signed with two decimals', () => {
    expect(formatChangePct(2.3456)).toBe('+2.35%');
    expect(formatChangePct(-1.2)).toBe('-1.20%');
    expect(formatChangePct(0)).toBe('0.00%');
    expect(formatChangePct(-0.001)).toBe('-<0.01%');
    expect(formatChangePct(0.001)).toBe('+<0.01%');
    // Lane B C6: exact halves round symmetrically (0.125 is exactly
    // representable, so this pins the tie-break, not float noise).
    expect(formatChangePct(0.125)).toBe('+0.13%');
    expect(formatChangePct(-0.125)).toBe('-0.13%');
    // Iter58: non-finite is unknown, never +NaN% / +Infinity%.
    expect(formatChangePct(Number.NaN)).toBe('—');
    expect(formatChangePct(Number.POSITIVE_INFINITY)).toBe('—');
    // Iter59: huge movements group, never exponential.
    expect(formatChangePct(1e21)).not.toContain('e+');
    expect(formatChangePct(1234567.891)).toBe('+1,234,567.89%');
  });
});

// TEST-DATA-004 (rule: the chart plots real CoinGecko market-chart
// points only; fewer than two valid points is not a chart).
describe('price history (Lane 4, UX-major data)', () => {
  it('parses a market_chart payload into time-ordered points', () => {
    const result = parsePriceHistory({
      prices: [
        [NOW_MS - 6 * 3_600_000, 60000],
        [NOW_MS - 3 * 3_600_000, 61000],
        [NOW_MS, 62683],
      ],
    });
    expect(result).toEqual({
      status: 'ok',
      source: 'CoinGecko',
      points: [
        { timeMs: NOW_MS - 6 * 3_600_000, price: 60000 },
        { timeMs: NOW_MS - 3 * 3_600_000, price: 61000 },
        { timeMs: NOW_MS, price: 62683 },
      ],
    });
  });

  it('drops non-finite pairs and reports unavailable under two points', () => {
    expect(
      parsePriceHistory({
        prices: [
          [NOW_MS, 62683],
          ['bad', 61000],
          [NOW_MS - 1000, Number.NaN],
          [NOW_MS - 2000, 0],
        ],
      }),
    ).toEqual({ status: 'unavailable' });
    expect(parsePriceHistory({ prices: [] })).toEqual({ status: 'unavailable' });
    // Iter42: far-future and pre-epoch points do not plot,
    // and an oversized array is refused, never truncated.
    expect(
      parsePriceHistory({
        prices: [
          [Date.now() + 86_400_000, 1],
          [-1, 1],
          [0, 1],
        ],
      }),
    ).toEqual({ status: 'unavailable' });
    expect(
      parsePriceHistory({
        prices: Array.from({ length: 10_001 }, () => [Date.now(), 1]),
      }),
    ).toEqual({ status: 'unavailable' });
    expect(parsePriceHistory(null)).toEqual({ status: 'unavailable' });
    expect(parsePriceHistory({})).toEqual({ status: 'unavailable' });
  });

  // TEST-DATA-005 (rule: one on-demand 7-day market_chart call per
  // asset; a 429 is a rate-limited error, never invented points).
  it('fetches the 7-day market chart for one CoinGecko id', async () => {
    const calls: string[] = [];
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      calls.push(String(url));
      return {
        ok: true,
        status: 200,
        json: async () => ({
          prices: [
            [NOW_MS - 3_600_000, 60000],
            [NOW_MS, 62683],
          ],
        }),
        headers: { get: () => null },
      };
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
    );
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe(
      'https://api.coingecko.com/api/v3/coins/bitcoin/market_chart?vs_currency=usd&days=7',
    );
    expect(result).toEqual({
      status: 'ok',
      source: 'CoinGecko',
      points: [
        { timeMs: NOW_MS - 3_600_000, price: 60000 },
        { timeMs: NOW_MS, price: 62683 },
      ],
    });
  });

  it('maps a 429 to a rate-limited chart error, never invented points', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: false,
      status: 429,
      headers: { get: () => null },
    }));
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
    );
    expect(result).toEqual({ status: 'error', reason: 'rate-limited' });
  });

  // Chart reliability fix (2026-11-28): a 429 goes straight to the
  // Coinbase candles fallback — no re-hit of a rate-limited endpoint.
  // Lane 2A: the 7D fallback is hourly candles now, so the fixture
  // spaces its closes an hour apart.
  function coinbaseCandles(): unknown[][] {
    // Newest candle 60 s in the past, never the current second: the
    // parser captures nowMs before the fetch and drops future points,
    // so a current-second stamp flakes to 6 points when a second
    // boundary crosses mid-test (CI run 48851317367).
    const nowSec = Math.floor(Date.now() / 1000) - 60;
    const closes = [59000, 59500, 60000, 60500, 61000, 61500, 62000];
    return closes
      .map((close, index) => {
        const hoursAgo = closes.length - 1 - index;
        return [
          nowSec - hoursAgo * 3600,
          close - 100,
          close + 100,
          close - 50,
          close,
          1234,
        ];
      })
      .reverse();
  }

  function okJson(payload: unknown) {
    return {
      ok: true,
      status: 200,
      json: async () => payload,
      headers: { get: () => null },
    };
  }

  function rateLimited(retryAfter: string | null = null) {
    return {
      ok: false,
      status: 429,
      headers: {
        get: (name: string) =>
          name === 'Retry-After' ? retryAfter : null,
      },
    };
  }

  it('falls back to Coinbase candles when CoinGecko rate-limits, without re-hitting CoinGecko', async () => {
    const calls: string[] = [];
    const sleep = vi.fn(async () => {});
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('api.exchange.coinbase.com')) {
        return okJson(coinbaseCandles());
      }
      return rateLimited();
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
      7,
      sleep,
    );
    expect(calls).toHaveLength(2);
    expect(calls[0]).toContain('api.coingecko.com');
    expect(calls[1]).toBe(
      'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=3600',
    );
    // No backoff sleep: a 429 with a live fallback is not retried.
    expect(sleep).not.toHaveBeenCalled();
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('Coinbase');
    expect(result.points.map((point) => point.price)).toEqual([
      59000, 59500, 60000, 60500, 61000, 61500, 62000,
    ]);
    // Points are oldest first even though the candles arrive
    // newest first.
    expect(result.points[0]?.timeMs).toBeLessThan(
      result.points[result.points.length - 1]?.timeMs ?? 0,
    );
  });

  it('retries CoinGecko once after a transient failure, then falls back', async () => {
    const calls: string[] = [];
    const sleeps: number[] = [];
    const sleep = vi.fn(async (ms: number) => {
      sleeps.push(ms);
    });
    let coingeckoCalls = 0;
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('api.exchange.coinbase.com')) {
        return okJson(coinbaseCandles());
      }
      coingeckoCalls += 1;
      throw new Error('network down');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'ethereum',
      7,
      sleep,
    );
    expect(coingeckoCalls).toBe(2);
    expect(sleeps).toEqual([1_000]);
    expect(calls.some((url) => url.includes('api.exchange.coinbase.com'))).toBe(
      true,
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.source).toBe('Coinbase');
  });

  it('does not retry CoinGecko after a 429 when no fallback product exists (Batch 2)', async () => {
    const calls: string[] = [];
    const sleeps: number[] = [];
    const sleep = vi.fn(async (ms: number) => {
      sleeps.push(ms);
    });
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      calls.push(String(url));
      return rateLimited('60');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'fantom',
      7,
      sleep,
    );
    // One CoinGecko attempt, no fallback call (fantom is
    // unmapped), no sleep-and-retry (Batch 2 cooldown).
    expect(calls).toHaveLength(1);
    expect(calls.every((url) => url.includes('api.coingecko.com'))).toBe(true);
    expect(sleeps).toEqual([]);
    expect(result).toEqual({ status: 'error', reason: 'rate-limited' });
  });

  it('falls back to Coinbase candles on an empty CoinGecko payload', async () => {
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('api.exchange.coinbase.com')) {
        return okJson(coinbaseCandles());
      }
      return okJson({ prices: [] });
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.source).toBe('Coinbase');
  });

  it('reports the CoinGecko failure when both sources fail', async () => {
    const sleep = vi.fn(async () => {});
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('api.exchange.coinbase.com')) {
        return rateLimited();
      }
      throw new Error('network down');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
      7,
      sleep,
    );
    expect(result).toEqual({ status: 'error', reason: 'network' });
  });

  it('falls back to hourly Coinbase candles for the 24H window instead of a two-point line', async () => {
    // S4-02: the S2 skip is retired — its "daily closes" premise
    // died when Lane 2A made the Coinbase granularity follow the
    // window. A 24H fallback is hourly candles (7 in this fixture,
    // 24 live), real intraday sampling — not a line through two
    // daily closes, which is what the old skip was guarding.
    const calls: string[] = [];
    const sleep = vi.fn(async () => {});
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('api.exchange.coinbase.com')) {
        return okJson(coinbaseCandles());
      }
      return rateLimited('60');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
      1,
      sleep,
    );
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('Coinbase');
    expect(result.points).toHaveLength(7);
    expect(
      calls.filter((url) => url.includes('api.exchange.coinbase.com')),
    ).toHaveLength(1);
    expect(calls[1]).toBe(
      'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=3600',
    );
    // No CoinGecko retry: a 429 with a live fallback is not retried.
    expect(sleep).not.toHaveBeenCalled();
  });

  it('falls back to Coinbase candles on an empty 24H CoinGecko payload', async () => {
    // S4-02: same retirement as the 429 case above — an empty 24H
    // payload falls back to the hourly candles, like every window.
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      if (String(url).includes('api.exchange.coinbase.com')) {
        return okJson(coinbaseCandles());
      }
      return okJson({ prices: [] });
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
      1,
      vi.fn(async () => {}),
    );
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('Coinbase');
    expect(result.points).toHaveLength(7);
    expect(fetchFn).toHaveBeenCalledTimes(2);
  });

  // S4-02 (UI/UX REDO 2): the 24H window MUST fall back like the
  // others. Reproduction of the hunt's S9-F02 (USDC 24H fails while
  // 7D works): the S2 skip assumed the Coinbase fallback was daily
  // closes, but Lane 2A made it hourly for days <= 7 — 24 honest
  // hourly candles, not a two-point line. And USDC has no Coinbase
  // candles at all (USDC-USD/USDT both 404), so it needs the
  // DefiLlama leg (replaced the dead Bitstamp leg 2026-12-14).
  // for days <= 1.
  it('S4-02: falls back to Coinbase hourly candles for the 24H window when CoinGecko rate-limits', async () => {
    // 60 s in the past: see coinbaseCandles above (future-filter race).
    const nowSec = Math.floor(Date.now() / 1000) - 60;
    const calls: string[] = [];
    const sleep = vi.fn(async () => {});
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('api.exchange.coinbase.com')) {
        // 24 hourly candles, newest first, closes 59000..61300.
        const candles = Array.from({ length: 24 }, (_, index) => {
          const close = 59000 + index * 100;
          return [
            nowSec - (23 - index) * 3600,
            close - 100,
            close + 100,
            close - 50,
            close,
            1234,
          ];
        }).reverse();
        return okJson(candles);
      }
      return rateLimited('60');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
      1,
      sleep,
    );
    expect(calls).toHaveLength(2);
    expect(calls[1]).toBe(
      'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=3600',
    );
    expect(sleep).not.toHaveBeenCalled();
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('Coinbase');
    expect(result.points).toHaveLength(24);
  });

  it('S4-02: falls back to DefiLlama 5-minute samples for the 24H window when CoinGecko rate-limits and Coinbase has no product', async () => {
    // 60 s in the past: see coinbaseCandles above (future-filter race);
    // the oldest candle stays 240 s inside the 24H window.
    const nowSec = Math.floor(Date.now() / 1000) - 60;
    const calls: string[] = [];
    const sleep = vi.fn(async () => {});
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('coins.llama.fi')) {
        // 288 five-minute samples, oldest first — the live
        // /chart/coingecko:usd-coin shape (2026-12-14).
        const prices = Array.from({ length: 288 }, (_, index) => ({
          timestamp: nowSec - (287 - index) * 300,
          price: 0.9995 + index * 0.000001,
        }));
        return okJson({
          coins: {
            'coingecko:usd-coin': { symbol: 'USDC', confidence: 0.99, prices },
          },
        });
      }
      return rateLimited('60');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'usd-coin',
      1,
      sleep,
    );
    // CoinGecko once, then DefiLlama — no Coinbase call (usd-coin
    // is unmapped there) and no CoinGecko retry.
    expect(calls).toHaveLength(2);
    expect(calls[0]).toContain('api.coingecko.com');
    expect(calls[1]).toBe(
      'https://coins.llama.fi/chart/coingecko:usd-coin?span=288&period=5m',
    );
    expect(sleep).not.toHaveBeenCalled();
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('DefiLlama');
    expect(result.points).toHaveLength(288);
  });

  it('S4-02: serves the 24H chart from the fallback when the CoinGecko call fails at the transport layer (the CORS-masked 429)', async () => {
    // The hunt's exact failure shape: a CoinGecko 429 carries no
    // CORS headers, so the browser fetch rejects with a TypeError
    // and the app sees 'network', not 'rate-limited' — the
    // rate-limited branch never runs. The fallback must still
    // serve the chart after the one transient retry.
    // 60 s in the past: see coinbaseCandles above (future-filter race).
    const nowSec = Math.floor(Date.now() / 1000) - 60;
    const calls: string[] = [];
    const sleeps: number[] = [];
    const sleep = vi.fn(async (ms: number) => {
      sleeps.push(ms);
    });
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      const urlString = String(url);
      calls.push(urlString);
      if (urlString.includes('coins.llama.fi')) {
        return okJson({
          coins: {
            'coingecko:usd-coin': {
              symbol: 'USDC',
              confidence: 0.99,
              prices: [
                { timestamp: nowSec - 300, price: 0.99979 },
                { timestamp: nowSec, price: 0.9998 },
              ],
            },
          },
        });
      }
      throw new TypeError('Failed to fetch');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'usd-coin',
      1,
      sleep,
    );
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('DefiLlama');
    expect(result.points).toHaveLength(2);
    // One transient retry of CoinGecko, then the fallback.
    expect(
      calls.filter((url) => url.includes('api.coingecko.com')),
    ).toHaveLength(2);
    expect(sleeps).toEqual([1_000]);
  });

  it('S4-02: does not retry CoinGecko after a 429 for 24H when no fallback product exists (Batch 2)', async () => {
    const calls: string[] = [];
    const sleeps: number[] = [];
    const sleep = vi.fn(async (ms: number) => {
      sleeps.push(ms);
    });
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      calls.push(String(url));
      return rateLimited('60');
    });
    const result = await fetchPriceHistory(
      fetchFn as unknown as typeof fetch,
      'fantom',
      1,
      sleep,
    );
    expect(calls).toHaveLength(1);
    expect(calls.every((url) => url.includes('api.coingecko.com'))).toBe(
      true,
    );
    expect(sleeps).toEqual([]);
    expect(result).toEqual({ status: 'error', reason: 'rate-limited' });
  });
});

describe('coin market stats (S2)', () => {
  function marketsEntry() {
    return [
      {
        id: 'bitcoin',
        current_price: 62683,
        high_24h: 63000,
        low_24h: 59000,
        total_volume: 12345678901,
        market_cap: 750000000000,
        // S4-01: the same call also carries the range changes, the
        // all-time extremes and the supplies — no extra call.
        ath: 69000,
        atl: 67.81,
        circulating_supply: 19800000,
        total_supply: 21000000,
        price_change_percentage_24h: 1.23,
        price_change_percentage_7d_in_currency: -2.5,
        price_change_percentage_30d_in_currency: 12.75,
        price_change_percentage_1y_in_currency: 150.4,
      },
    ];
  }

  it('parses high/low/volume/market-cap plus changes, ATH/ATL and supplies from a markets entry', () => {
    expect(parseCoinMarketStats(marketsEntry())).toEqual({
      status: 'ok',
      stats: {
        high24h: 63000,
        low24h: 59000,
        volume24hUsd: 12345678901,
        marketCapUsd: 750000000000,
        athUsd: 69000,
        atlUsd: 67.81,
        circulatingSupply: 19800000,
        totalSupply: 21000000,
        change24hPct: 1.23,
        change7dPct: -2.5,
        change30dPct: 12.75,
        change1yPct: 150.4,
      },
    });
  });

  it('keeps a zero or negative range change instead of dropping it', () => {
    // A 0% change and a fall are real values — the > 0 reader used
    // for prices would silently drop them, so changes read signed.
    const entry = marketsEntry();
    (entry[0] as Record<string, unknown>).price_change_percentage_24h = 0;
    (entry[0] as Record<string, unknown>).price_change_percentage_7d_in_currency =
      -0.5;
    const result = parseCoinMarketStats(entry);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.stats.change24hPct).toBe(0);
      expect(result.stats.change7dPct).toBe(-0.5);
    }
  });

  it('drops a non-finite range change instead of inventing one', () => {
    const entry = marketsEntry();
    (entry[0] as Record<string, unknown>).price_change_percentage_24h =
      Number.NaN;
    (entry[0] as Record<string, unknown>).price_change_percentage_7d_in_currency =
      'up';
    const result = parseCoinMarketStats(entry);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.stats.change24hPct).toBeUndefined();
      expect(result.stats.change7dPct).toBeUndefined();
      expect(result.stats.change30dPct).toBe(12.75);
    }
  });

  it('omits a field the provider did not send instead of inventing a zero', () => {
    const entry = marketsEntry();
    delete (entry[0] as Record<string, unknown>).total_volume;
    delete (entry[0] as Record<string, unknown>).market_cap;
    expect(parseCoinMarketStats(entry)).toEqual({
      status: 'ok',
      stats: {
        high24h: 63000,
        low24h: 59000,
        athUsd: 69000,
        atlUsd: 67.81,
        circulatingSupply: 19800000,
        totalSupply: 21000000,
        change24hPct: 1.23,
        change7dPct: -2.5,
        change30dPct: 12.75,
        change1yPct: 150.4,
      },
    });
  });

  it('is unavailable when no field is usable', () => {
    expect(parseCoinMarketStats([])).toEqual({ status: 'unavailable' });
    expect(parseCoinMarketStats([{ id: 'bitcoin' }])).toEqual({
      status: 'unavailable',
    });
    expect(parseCoinMarketStats(null)).toEqual({ status: 'unavailable' });
    expect(
      parseCoinMarketStats([
        { high_24h: '63000', low_24h: -5, total_volume: 0, market_cap: 0 },
      ]),
    ).toEqual({ status: 'unavailable' });
  });

  it('fetches one markets entry for the id', async () => {
    const calls: string[] = [];
    const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
      calls.push(String(url));
      return {
        ok: true,
        status: 200,
        json: async () => marketsEntry(),
        headers: { get: () => null },
      };
    });
    const result = await fetchCoinMarketStats(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
    );
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe(
      'https://api.coingecko.com/api/v3/coins/markets?vs_currency=usd&ids=bitcoin&price_change_percentage=24h,7d,30d,1y',
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.stats.marketCapUsd).toBe(750000000000);
    }
  });

  it('maps a 429 to a rate-limited stats error', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: false,
      status: 429,
      headers: { get: () => null },
    }));
    const result = await fetchCoinMarketStats(
      fetchFn as unknown as typeof fetch,
      'bitcoin',
    );
    expect(result).toEqual({ status: 'error', reason: 'rate-limited' });
  });
});

describe('isValidUsdPriceString (Iter41)', () => {
  it('bounds the length, keeps exponent form usable', () => {
    expect(isValidUsdPriceString('100.50')).toBe(true);
    expect(isValidUsdPriceString('1e-7')).toBe(true);
    for (const bad of [' 100', '100 ', '0', '0.00', '1e309', '9'.repeat(1_001)]) {
      expect(isValidUsdPriceString(bad)).toBe(false);
    }
  });
});

describe('price cache bounds (Iter46)', () => {
  it('drops absurd movement and future stamps, bounds provider id', () => {
    const now = Date.UTC(2026, 10, 22, 12, 0, 0);
    const store = {
      data: JSON.stringify({
        version: 1,
        quotes: [
          {
            chain: 'btc',
            usdPrice: '60000',
            providerUpdatedAtMs: now,
            fetchedAtMs: now,
            providerAssetId: 'x'.repeat(500),
            change24hPct: 1e20,
          },
          {
            chain: 'eth',
            usdPrice: '3000',
            providerUpdatedAtMs: now + 10 ** 12,
            fetchedAtMs: now + 10 ** 12,
          },
        ],
      }),
      getItem(key: string): string | null {
        return key === PRICE_CACHE_KEY ? this.data : null;
      },
      setItem(): void {},
    };
    const loaded = loadCachedPrices(now, store as never);
    const btc = loaded?.btc;
    expect(btc?.status).toBe('fresh');
    if (btc?.status === 'fresh') {
      expect(btc.quote).not.toHaveProperty('change24hPct');
      expect(btc.quote.providerAssetId).toBe(PRICE_IDS.btc);
    }
    expect(loaded?.eth?.status).toBe('unavailable');
  });
});
