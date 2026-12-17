/**
 * Price-feed streaming tests (Batch 4, 2026-12-11). Fixtures use
 * the shapes captured live from hard-stone that day: Binance
 * miniTicker keys e,E,s,c,o,h,l,v,q; Bybit snapshot then delta;
 * OKX tickers rows; the USDC/WETH slot0 sqrtPriceX96 that priced
 * ETH at about $1,445.37; a 752-byte Raydium v4 state.
 */
import { readFileSync } from 'node:fs';
import { describe, expect, it, vi } from 'vitest';
import { subscribePriceTicks } from './price-feed';
import {
  parseBinanceMiniTicker,
  parseBybitTicker,
  parseOkxTickers,
  venueSymbol,
  type FeedSocket,
} from './price-feed-cex';
import { applyTickToEntry, applyTickToPricesState } from './price-feed-merge';
import {
  base58Encode,
  decodeRaydiumV4PoolState,
  raydiumV4PriceUsd,
  sqrtPriceX96FromSwapLogData,
  uniswapV3PriceToken1PerToken0,
  uniswapV3PriceUsd,
} from './price-feed-pools';
import {
  backoffDelayMs,
  DeviationGuard,
  LatencyStats,
  makeTick,
  parsePriceFeedConfig,
  validTickPriceUsd,
  type PriceFeedRequest,
  type PriceTick,
} from './price-feed-types';
import type { PricesState } from './prices';

const BTC: PriceFeedRequest = {
  chain: 'btc',
  tokenId: 'bitcoin',
  symbol: 'BTC',
  cexSymbol: 'BTCUSDT',
};
const SOL: PriceFeedRequest = {
  chain: 'sol',
  tokenId: 'solana',
  symbol: 'SOL',
  cexSymbol: 'SOLUSDT',
};

class FakeSocket implements FeedSocket {
  onopen: (() => void) | null = null;
  onmessage: ((event: { data: unknown }) => void) | null = null;
  onclose: (() => void) | null = null;
  onerror: (() => void) | null = null;
  sent: string[] = [];
  closed = false;
  constructor(readonly url: string) {}
  send(data: string): void {
    this.sent.push(data);
  }
  close(): void {
    this.closed = true;
  }
  open(): void {
    this.onopen?.();
  }
  message(data: unknown): void {
    this.onmessage?.({ data });
  }
  drop(): void {
    this.onclose?.();
  }
}

function fakeFactory() {
  const sockets: FakeSocket[] = [];
  const factory = (url: string) => {
    const socket = new FakeSocket(url);
    sockets.push(socket);
    return socket;
  };
  return { sockets, factory };
}

const ON = parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'cex' });

function binanceFrame(symbol: string, close: string, eventMs: number): string {
  return JSON.stringify({
    stream: symbol.toLowerCase() + '@miniTicker',
    data: {
      e: '24hrMiniTicker',
      E: eventMs,
      s: symbol,
      c: close,
      o: close,
      h: close,
      l: close,
      v: '1',
      q: '1',
    },
  });
}

describe('config', () => {
  it('defaults to cex, honours explicit off, treats typos as off', () => {
    expect(parsePriceFeedConfig({}).mode).toBe('cex');
    expect(parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: '' }).mode).toBe('cex');
    expect(parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: '  ' }).mode).toBe('cex');
    expect(parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'off' }).mode).toBe('off');
    expect(parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'on' }).mode).toBe('off');
    expect(parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'cex' }).mode).toBe('cex');
    expect(
      parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'cex+pools' }).mode,
    ).toBe('cex+pools');
  });

  it('public RPC endpoints need the owner permission switch', () => {
    const without = parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'cex+pools' });
    expect(without.solanaRpcWsUrl).toBeNull();
    expect(without.evmRpcWsUrl).toBeNull();
    const withPermission = parsePriceFeedConfig({
      VITE_PRICE_FEED_STREAM: 'cex+pools',
      VITE_PRICE_FEED_PUBLIC_RPC: '1',
    });
    expect(withPermission.solanaRpcWsUrl).toBe('wss://solana-rpc.publicnode.com');
    expect(withPermission.evmRpcWsUrl).toBe('wss://ethereum-rpc.publicnode.com');
    const own = parsePriceFeedConfig({
      VITE_PRICE_FEED_STREAM: 'cex+pools',
      VITE_SOLANA_RPC_WS_URL: 'wss://example.invalid/sol',
    });
    expect(own.solanaRpcWsUrl).toBe('wss://example.invalid/sol');
  });
});

describe('tick validation: never a false $0.00', () => {
  it('rejects zero, negative, NaN and junk prices', () => {
    for (const bad of ['0', '0.00', '-1', 'NaN', '', 'abc', 0, -5, Number.NaN]) {
      expect(validTickPriceUsd(bad)).toBeNull();
    }
    expect(validTickPriceUsd('46912.88000000')).toBe('46912.88000000');
    expect(validTickPriceUsd('0.000001856')).toBe('0.000001856');
  });

  it('makeTick rejects bad prices and timestamps', () => {
    const base = {
      chain: 'btc',
      tokenId: 'bitcoin',
      symbol: 'BTC',
      quoteAsset: 'USDT',
      source: 'binance' as const,
      exchangeTsMs: 1_000,
      receivedTsMs: 1_135,
    };
    expect(makeTick({ ...base, priceUsd: '0' })).toBeNull();
    expect(makeTick({ ...base, priceUsd: '100', exchangeTsMs: Number.NaN })).toBeNull();
    const tick = makeTick({ ...base, priceUsd: '100' });
    expect(tick?.latencyMs).toBe(135);
  });
});

describe('CEX parsers', () => {
  it('parses Binance miniTicker and ignores other streams', () => {
    const bySymbol = new Map([['BTCUSDT', [BTC]]]);
    const frame = JSON.parse(binanceFrame('BTCUSDT', '46912.88', 5_000)) as unknown;
    const [tick] = parseBinanceMiniTicker(frame, bySymbol, 5_135);
    expect(tick?.priceUsd).toBe('46912.88');
    expect(tick?.source).toBe('binance');
    expect(tick?.quoteAsset).toBe('USDT');
    expect(parseBinanceMiniTicker({ data: { e: 'aggTrade' } }, bySymbol, 1)).toEqual([]);
    expect(parseBinanceMiniTicker('junk', bySymbol, 1)).toEqual([]);
  });

  it('fans one venue symbol out to every chain it prices', () => {
    const arb = { chain: 'arb', tokenId: 'arb-eth', symbol: 'ETH', cexSymbol: 'ETHUSDT' };
    const base = { chain: 'base', tokenId: 'base-eth', symbol: 'ETH', cexSymbol: 'ETHUSDT' };
    const bySymbol = new Map([['ETHUSDT', [arb, base]]]);
    const frame = JSON.parse(binanceFrame('ETHUSDT', '1445.37', 5_000)) as unknown;
    const ticks = parseBinanceMiniTicker(frame, bySymbol, 5_135);
    expect(ticks.map((t) => t.chain)).toEqual(['arb', 'base']);
    expect(ticks.every((t) => t.priceUsd === '1445.37')).toBe(true);
  });

  it('merges Bybit snapshot then delta', () => {
    const bySymbol = new Map([['BTCUSDT', [BTC]]]);
    const state = new Map();
    const snapshot = {
      topic: 'tickers.BTCUSDT',
      type: 'snapshot',
      ts: 1_000,
      data: { symbol: 'BTCUSDT', lastPrice: '46948.9', bid1Price: '46948.8' },
    };
    expect(parseBybitTicker(snapshot, bySymbol, state, 1_125)[0]?.priceUsd).toBe('46948.9');
    const delta = {
      topic: 'tickers.BTCUSDT',
      type: 'delta',
      ts: 2_000,
      data: { symbol: 'BTCUSDT', bid1Price: '46950.0' },
    };
    // Delta without lastPrice reuses the snapshot value.
    expect(parseBybitTicker(delta, bySymbol, state, 2_125)[0]?.priceUsd).toBe('46948.9');
    const delta2 = {
      topic: 'tickers.BTCUSDT',
      type: 'delta',
      ts: 3_000,
      data: { symbol: 'BTCUSDT', lastPrice: '46951.0' },
    };
    expect(parseBybitTicker(delta2, bySymbol, state, 3_125)[0]?.priceUsd).toBe('46951.0');
  });

  it('parses OKX tickers and maps venue symbols', () => {
    expect(venueSymbol('okx', 'SOLUSDT')).toBe('SOL-USDT');
    expect(venueSymbol('binance', 'SOLUSDT')).toBe('SOLUSDT');
    const bySymbol = new Map([['SOL-USDT', [SOL]]]);
    const ticks = parseOkxTickers(
      {
        arg: { channel: 'tickers', instId: 'SOL-USDT' },
        data: [{ instId: 'SOL-USDT', last: '56.82', bidPx: '56.81', askPx: '56.82', ts: '1000' }],
      },
      bySymbol,
      1_182,
    );
    expect(ticks).toHaveLength(1);
    expect(ticks[0]?.priceUsd).toBe('56.82');
    expect(ticks[0]?.latencyMs).toBe(182);
  });
});

describe('router', () => {
  it('opens nothing when mode is off', () => {
    const { sockets, factory } = fakeFactory();
    const handle = subscribePriceTicks([BTC], () => {}, {
      config: parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'off' }),
      socketFactory: factory,
    });
    expect(sockets).toHaveLength(0);
    expect(handle.isStreamStale('btc', 'bitcoin')).toBe(true);
    handle.close();
  });

  it('dedupes, drops out-of-order, coalesces to at most 4/s', () => {
    vi.useFakeTimers();
    try {
      let nowMs = 10_000;
      const { sockets, factory } = fakeFactory();
      const received: PriceTick[] = [];
      const handle = subscribePriceTicks([BTC], (t) => received.push(t), {
        config: ON,
        socketFactory: factory,
        now: () => nowMs,
        venues: ['binance'],
      });
      const socket = sockets[0];
      if (!socket) throw new Error('no socket');
      socket.open();
      socket.message(binanceFrame('BTCUSDT', '100', 9_900));
      expect(received).toHaveLength(1);
      // Duplicate exchange timestamp: dropped.
      socket.message(binanceFrame('BTCUSDT', '101', 9_900));
      // Out of order: dropped.
      socket.message(binanceFrame('BTCUSDT', '102', 9_800));
      // Newer but inside the coalesce window: held, latest wins.
      nowMs += 50;
      socket.message(binanceFrame('BTCUSDT', '103', 9_950));
      nowMs += 50;
      socket.message(binanceFrame('BTCUSDT', '104', 9_990));
      expect(received).toHaveLength(1);
      nowMs += 200;
      vi.advanceTimersByTime(250);
      expect(received).toHaveLength(2);
      expect(received[1]?.priceUsd).toBe('104');
      expect(handle.stats().droppedOutOfOrder).toBe(2);
      handle.close();
      expect(socket.closed).toBe(true);
    } finally {
      vi.useRealTimers();
    }
  });

  it('survives malformed messages', () => {
    const { sockets, factory } = fakeFactory();
    const received: PriceTick[] = [];
    const handle = subscribePriceTicks([BTC], (t) => received.push(t), {
      config: ON,
      socketFactory: factory,
      venues: ['binance'],
    });
    const socket = sockets[0];
    if (!socket) throw new Error('no socket');
    socket.open();
    socket.message('not json{{{');
    socket.message(JSON.stringify({ data: { e: '24hrMiniTicker', s: 'BTCUSDT', c: '0', E: 1 } }));
    socket.message(binanceFrame('BTCUSDT', '100', Date.now()));
    expect(received).toHaveLength(1);
    handle.close();
  });

  it('watchdog reconnects after 5 s silence with backoff', () => {
    vi.useFakeTimers();
    try {
      let nowMs = 100_000;
      const { sockets, factory } = fakeFactory();
      const handle = subscribePriceTicks([BTC], () => {}, {
        config: ON,
        socketFactory: factory,
        now: () => nowMs,
        random: () => 0.5,
        venues: ['binance'],
      });
      expect(sockets).toHaveLength(1);
      nowMs += 6_000;
      vi.advanceTimersByTime(1_000);
      expect(sockets[0]?.closed).toBe(true);
      // Backoff attempt 0: floor(0.5 * 1000) = 500 ms.
      vi.advanceTimersByTime(500);
      expect(sockets).toHaveLength(2);
      expect(handle.stats().reconnects).toBe(1);
      handle.close();
    } finally {
      vi.useRealTimers();
    }
  });

  it('tags fallback ticks and never lets them mark the stream fresh', () => {
    const { factory } = fakeFactory();
    const received: PriceTick[] = [];
    const handle = subscribePriceTicks([BTC], (t) => received.push(t), {
      config: ON,
      socketFactory: factory,
      venues: ['binance'],
    });
    handle.pushFallbackTick({
      chain: 'btc',
      tokenId: 'bitcoin',
      symbol: 'BTC',
      priceUsd: '46900',
      providerTsMs: Date.now(),
    });
    expect(received).toHaveLength(1);
    expect(received[0]?.source).toBe('fallback');
    expect(handle.isStreamStale('btc', 'bitcoin')).toBe(true);
    handle.close();
  });

  it('holds deviation ticks vs settled REST price, releases on agreement', () => {
    const { sockets, factory } = fakeFactory();
    const received: PriceTick[] = [];
    const handle = subscribePriceTicks([BTC], (t) => received.push(t), {
      config: ON,
      socketFactory: factory,
      venues: ['binance'],
      settledPriceUsd: () => '100',
    });
    const socket = sockets[0];
    if (!socket) throw new Error('no socket');
    socket.open();
    const at = Date.now();
    socket.message(binanceFrame('BTCUSDT', '150', at));
    expect(received).toHaveLength(0);
    expect(handle.stats().heldByDeviation).toBe(1);
    socket.message(binanceFrame('BTCUSDT', '151', at + 1_000));
    expect(received).toHaveLength(1);
    expect(received[0]?.priceUsd).toBe('151');
    handle.close();
  });

  it('refuses a thin Raydium pool and reports no-rpc-url honestly', () => {
    const { sockets, factory } = fakeFactory();
    const bonk: PriceFeedRequest = {
      chain: 'sol',
      tokenId: 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263',
      symbol: 'BONK',
      pool: {
        kind: 'raydium-v4',
        poolAddress: 'G7mw1d83ismcQJKkzt62Ug4noXCjVhu3eV7U5EMgge6Z',
        liquidityUsd: 18_867.23,
        tokenSide: 'base',
        otherSideUsdPrice: '1',
      },
    };
    const handle = subscribePriceTicks([bonk], () => {}, {
      config: parsePriceFeedConfig({
        VITE_PRICE_FEED_STREAM: 'cex+pools',
        VITE_PRICE_FEED_PUBLIC_RPC: '1',
      }),
      socketFactory: factory,
      venues: [],
    });
    expect(handle.poolStatuses()['sol:DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263']).toBe(
      'thin-pool-refused',
    );
    expect(sockets).toHaveLength(0);
    handle.close();

    const noRpc = subscribePriceTicks(
      [
        {
          ...bonk,
          pool: { ...bonk.pool, kind: 'raydium-v4', liquidityUsd: 100_000 } as PriceFeedRequest['pool'],
        },
      ],
      () => {},
      {
        config: parsePriceFeedConfig({ VITE_PRICE_FEED_STREAM: 'cex+pools' }),
        socketFactory: factory,
        venues: [],
      },
    );
    expect(Object.values(noRpc.poolStatuses())).toEqual(['no-rpc-url']);
    noRpc.close();
  });
});

describe('backoff and latency stats', () => {
  it('backoff doubles to a 30 s cap with full jitter', () => {
    expect(backoffDelayMs(0, () => 1)).toBe(1_000);
    expect(backoffDelayMs(1, () => 1)).toBe(2_000);
    expect(backoffDelayMs(10, () => 1)).toBe(30_000);
    expect(backoffDelayMs(3, () => 0)).toBe(0);
  });

  it('p50/p95 from the ring buffer', () => {
    const stats = new LatencyStats();
    for (let i = 1; i <= 100; i += 1) stats.record(i);
    expect(stats.summary()).toEqual({ count: 100, p50: 51, p95: 96 });
  });

  it('deviation guard unit behaviour', () => {
    const guard = new DeviationGuard(20);
    expect(guard.accept('110', '100')).toBe(true);
    expect(guard.accept('150', '100')).toBe(false);
    expect(guard.accept('200', '100')).toBe(false);
    expect(guard.accept('201', '100')).toBe(true);
    expect(guard.accept('0', '100')).toBe(false);
    expect(guard.accept('50', null)).toBe(true);
  });
});

describe('pool math', () => {
  it('decodes a 752-byte Raydium v4 state and refuses other sizes', () => {
    const data = new Uint8Array(752);
    const view = new DataView(data.buffer);
    view.setBigUint64(32, 5n, true);
    view.setBigUint64(40, 6n, true);
    data.fill(7, 336, 368);
    const state = decodeRaydiumV4PoolState(data);
    expect(state?.baseDecimals).toBe(5);
    expect(state?.quoteDecimals).toBe(6);
    expect(state?.baseVault).toBe(base58Encode(new Uint8Array(32).fill(7)));
    expect(decodeRaydiumV4PoolState(new Uint8Array(100))).toBeNull();
  });

  it('vault-ratio price both sides, refuses empty vaults', () => {
    expect(
      raydiumV4PriceUsd({
        baseVaultUiAmount: '1000000',
        quoteVaultUiAmount: '2',
        tokenSide: 'base',
        otherSideUsdPrice: '1',
      }),
    ).toBe('0.000002');
    expect(
      raydiumV4PriceUsd({
        baseVaultUiAmount: '0',
        quoteVaultUiAmount: '2',
        tokenSide: 'base',
        otherSideUsdPrice: '1',
      }),
    ).toBeNull();
    // Iter42: hex/scientific/padded figures are not vault
    // balances, and a tiny price returns plain, not 2e-7.
    expect(
      raydiumV4PriceUsd({
        baseVaultUiAmount: '0x10',
        quoteVaultUiAmount: '2',
        tokenSide: 'base',
        otherSideUsdPrice: '1',
      }),
    ).toBeNull();
    expect(
      raydiumV4PriceUsd({
        baseVaultUiAmount: '10000000',
        quoteVaultUiAmount: '2',
        tokenSide: 'base',
        otherSideUsdPrice: '1',
      }),
    ).toBe('0.0000002');
  });

  it('Uniswap v3 slot0 fixture prices ETH at about $1,445.37', () => {
    const sqrtPriceX96 = 2083965959948089176420370269188010n;
    const wethPerUsdc = uniswapV3PriceToken1PerToken0({
      sqrtPriceX96,
      token0Decimals: 6,
      token1Decimals: 18,
    });
    expect(Number(wethPerUsdc)).toBeCloseTo(0.00069187, 7);
    const ethUsd = uniswapV3PriceUsd({
      sqrtPriceX96,
      token0Decimals: 6,
      token1Decimals: 18,
      tokenSide: 'token1',
      otherSideUsdPrice: '1',
    });
    expect(Number(ethUsd)).toBeCloseTo(1445.37, 1);
    expect(
      uniswapV3PriceUsd({
        sqrtPriceX96: 0n,
        token0Decimals: 6,
        token1Decimals: 18,
        tokenSide: 'token1',
        otherSideUsdPrice: '1',
      }),
    ).toBeNull();
  });

  it('extracts sqrtPriceX96 from Swap log data', () => {
    const word = (value: bigint) => value.toString(16).padStart(64, '0');
    const data = '0x' + word(1n) + word(2n) + word(12345n) + word(3n);
    expect(sqrtPriceX96FromSwapLogData(data)).toBe(12345n);
    expect(sqrtPriceX96FromSwapLogData('0x1234')).toBeNull();
  });
});

describe('merge: honesty preserved', () => {
  const tick: PriceTick = {
    chain: 'btc',
    tokenId: 'bitcoin',
    symbol: 'BTC',
    priceUsd: '46912.88',
    quoteAsset: 'USDT',
    source: 'binance',
    exchangeTsMs: 2_000,
    receivedTsMs: 2_135,
    latencyMs: 135,
  };

  it('tick replaces a fresh entry, carrying change24h as stale', () => {
    const entry = {
      status: 'fresh' as const,
      quote: {
        chain: 'btc' as const,
        assetId: 'bitcoin',
        providerAssetId: 'bitcoin',
        usdPrice: '46000',
        providerUpdatedAtMs: 1_000,
        fetchedAtMs: 1_000,
        source: 'CoinGecko' as const,
        change24hPct: 1.5,
      },
    };
    const next = applyTickToEntry(entry, tick, 'btc', '46000');
    expect(next.status).toBe('fresh');
    if (next.status === 'fresh') {
      expect(next.quote.source).toBe('Binance');
      expect(next.quote.usdPrice).toBe('46912.88');
      expect(next.quote.change24hPct).toBe(1.5);
      expect(next.quote.change24hStale).toBe(true);
    }
  });

  it('fallback ticks and older ticks never replace an entry', () => {
    const entry = { status: 'unavailable' as const, reason: 'missing' as const };
    expect(
      applyTickToEntry(entry, { ...tick, source: 'fallback' }, 'btc', null),
    ).toBe(entry);
    const fresh = applyTickToEntry(entry, tick, 'btc', null);
    expect(
      applyTickToEntry(fresh, { ...tick, exchangeTsMs: 1_500 }, 'btc', null),
    ).toBe(fresh);
  });

  it('hasSettled and status pass through untouched', () => {
    const state = {
      status: 'loading',
      entries: { btc: { status: 'unavailable', reason: 'missing' } },
      lastFetchedAtMs: null,
      hasSettled: false,
    } as unknown as PricesState;
    const next = applyTickToPricesState(state, tick, 'btc', null);
    expect(next.hasSettled).toBe(false);
    expect(next.status).toBe('loading');
    expect(next.entries.btc?.status).toBe('fresh');
  });
});

describe('hard rules by construction', () => {
  it('feed modules import no wallet, signing or engine runtime code', () => {
    for (const file of [
      'price-feed.ts',
      'price-feed-types.ts',
      'price-feed-cex.ts',
      'price-feed-pools.ts',
      'price-feed-merge.ts',
      'price-feed-wiring.ts',
    ]) {
      const source = readFileSync(new URL('./' + file, import.meta.url), 'utf8');
      const imports = [...source.matchAll(/^import[^;]+;/gm)].map((m) => m[0]);
      for (const statement of imports) {
        expect(statement).not.toMatch(/sign|vault|seed|mnemonic|wallet-context/);
        if (statement.includes('../engine/') || statement.includes('./prices')) {
          expect(statement).toMatch(/^import type/);
        }
      }
    }
  });
});

describe('tick intake gates (Iter41)', () => {
  it('refuses padded and unbounded prices, expands exponent form', () => {
    for (const bad of [' 100 ', '9'.repeat(1_001), '0.00', '1e1001']) {
      expect(validTickPriceUsd(bad)).toBeNull();
    }
    expect(validTickPriceUsd('100.50')).toBe('100.50');
    expect(validTickPriceUsd(100.5)).toBe('100.5');
    // A tiny price is real: exponent form expands to plain.
    expect(validTickPriceUsd('1e-7')).toBe('0.0000001');
    expect(validTickPriceUsd(0.0000001)).toBe('0.0000001');
    expect(validTickPriceUsd('1.5e3')).toBe('1500');
  });

  it('refuses a far-future exchange timestamp, allows small skew', () => {
    const base = {
      chain: 'btc',
      tokenId: 'bitcoin',
      symbol: 'BTC',
      quoteAsset: 'USDT',
      source: 'binance' as const,
      receivedTsMs: 1_000_000,
    };
    expect(
      makeTick({ ...base, priceUsd: '100', exchangeTsMs: 1_000_000 + 3_600_000 }),
    ).toBeNull();
    expect(
      makeTick({ ...base, priceUsd: '100', exchangeTsMs: 1_000_000 + 30_000 }),
    ).not.toBeNull();
  });

  it('refuses a hex or scientific OKX timestamp', () => {
    const requests = new Map([['BTC-USDT', [BTC]]]);
    for (const ts of ['0x123', '1e12', ' 1000 ']) {
      const ticks = parseOkxTickers(
        { data: [{ instId: 'BTC-USDT', last: '100', ts }] },
        requests,
        1_000_000,
      );
      expect(ticks).toEqual([]);
    }
    const ticks = parseOkxTickers(
      { data: [{ instId: 'BTC-USDT', last: '100', ts: '999000' }] },
      requests,
      1_000_000,
    );
    expect(ticks).toHaveLength(1);
  });
});

describe('price-feed frame bounds (iter47)', () => {
  it('refuses oversized OKX frames and retains only Bybit lastPrice', () => {
    const requests = new Map([['BTC-USDT', [BTC]]]);
    expect(
      parseOkxTickers(
        { data: Array.from({ length: 1001 }, () => ({})) },
        requests,
        1_000_000,
      ),
    ).toEqual([]);
    const bybitRequests = new Map([['BTCUSDT', [BTC]]]);
    const state = new Map<string, Record<string, unknown>>();
    parseBybitTicker(
      {
        topic: 'tickers.BTCUSDT',
        type: 'snapshot',
        ts: 999000,
        data: { lastPrice: '100', junk: 'x'.repeat(100000) },
      },
      bybitRequests,
      state,
      1_000_000,
    );
    expect(state.get('BTCUSDT')).toEqual({ lastPrice: '100' });
  });
});
