// Native-price fallbacks after CoinGecko (Lane C, finish-the-product).
// Every fixture below is a live provider shape captured 2026-11-23
// (see the module note in price-fallbacks.ts for the per-source
// verdicts). A token no source prices stays "unavailable" — never a
// guessed price.
import { describe, expect, it, vi } from 'vitest';
import {
  COINLORE_NATIVE_IDS,
  DEFILLAMA_NATIVE_IDS,
  NATIVE_WRAPPED_TOKENS,
  applyPriceFallbacks,
  bitstampCandlesLimit,
  bitstampCandlesStep,
  coinbaseCandlesGranularity,
  coinbaseDivergesFromCoinLore,
  fetchBitstampChartHistory,
  fetchCoinLorePrices,
  fetchCoinbaseChartHistory,
  fetchCoinbasePrice,
  fetchCoinbasePrices,
  fetchDefiLlamaPrices,
  fetchDexScreenerNativePrices,
  parseBitstampCandles,
  parseCoinLoreResponse,
  parseCoinbaseCandles,
  parseCoinbaseResponse,
  parseDefiLlamaResponse,
  parseDexScreenerNativeResponse,
} from './price-fallbacks';
import {
  PRICE_ASSET_IDS,
  idlePriceEntries,
  type PriceEntry,
  type PriceMap,
} from './prices';

const NOW_MS = Date.UTC(2026, 10, 23, 10, 0, 0);

const WFTM = '0x21be370d5312f44cB42ce377BC9b8a0cEF1A4C83';
const WETH = '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2';

// Live shape, CoinLore /api/ticker/?id=90,80, 2026-11-23: BTC
// $62,966.86, ETH $1,779.75 (CoinGecko then: $63,132 / $1,782.26).
function coinLoreBatch(): Record<string, unknown>[] {
  return [
    {
      id: '90',
      symbol: 'BTC',
      name: 'Bitcoin',
      nameid: 'bitcoin',
      rank: 1,
      price_usd: '62966.86',
      percent_change_24h: '3.34',
      price_btc: '1.00',
      market_cap_usd: '1257501768387.90',
      volume24: 98852253090.8955,
      csupply: '19970852.00',
      tsupply: '19970852',
      msupply: '21000000',
    },
    {
      id: '80',
      symbol: 'ETH',
      name: 'Ethereum',
      nameid: 'ethereum',
      rank: 2,
      price_usd: '1779.75',
      percent_change_24h: '3.55',
      price_btc: '0.029752',
      market_cap_usd: '217796057477.29',
      volume24: 12345678901.23,
      csupply: '120000000.00',
      tsupply: '120000000',
      msupply: '0',
    },
    // Lane B, live 2026-11-24: MNT $0.400541 (CoinGecko $0.400169),
    // DAI $1.00 (the xDAI price — 1:1 bridge peg), Sonic (S)
    // $0.028313 (the FTM price — 1:1 migration successor).
    {
      id: '121595',
      symbol: 'MNT',
      name: 'Mantle',
      nameid: 'mantle',
      rank: 41,
      price_usd: '0.400541',
      percent_change_24h: '3.06',
      price_btc: '0.000007',
      market_cap_usd: '1302938889.81',
      volume24: 22726855.868946888,
      csupply: '3257610944.00',
      tsupply: '6190453881',
      msupply: '6190453881',
    },
    {
      id: '32417',
      symbol: 'DAI',
      name: 'Dai',
      nameid: 'dai',
      rank: 20,
      price_usd: '1.00',
      percent_change_24h: '0.01',
      price_btc: '0.000016',
      market_cap_usd: '5360000000.00',
      volume24: 123456789.0,
      csupply: '5360000000.00',
      tsupply: '5360000000',
      msupply: '0',
    },
    {
      id: '148191',
      symbol: 'S',
      name: 'Sonic (prev. FTM)',
      nameid: 'sonic',
      rank: 147,
      price_usd: '0.028313',
      percent_change_24h: '1.12',
      price_btc: '0.00000045',
      market_cap_usd: '90000000.00',
      volume24: 12345678.0,
      csupply: '3175000000.00',
      tsupply: '3175000000',
      msupply: '0',
    },
  ];
}

// Live shape, DexScreener tokens/v1/fantom/<WFTM>, 2026-11-23: the
// single top pair is BOO/WFTM — WFTM is the QUOTE token, so priceUsd
// ($0.02610) is BOO's price, not WFTM's. The implied WFTM price is
// priceUsd / priceNative = 0.02610 / 0.8779 = $0.02973, which matches
// Sonic (S) at $0.029725 on CoinLore the same day.
function wftmPair(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    chainId: 'fantom',
    dexId: 'spookyswap',
    pairAddress: '0xEc7178F4C41f346b2721907F5cF7628E388A7a58',
    baseToken: {
      address: '0x841FAD6EAe12c286d1Fd18d1d525DFfA75C7EFFE',
      name: 'SpookyToken',
      symbol: 'BOO',
    },
    quoteToken: { address: WFTM, name: 'Wrapped Fantom', symbol: 'WFTM' },
    priceNative: '0.8779',
    priceUsd: '0.02610',
    liquidity: { usd: 54560.39, base: 2090000, quote: 1835000 },
    ...overrides,
  };
}

// Live shape, DexScreener tokens/v1/ethereum/<WETH>, 2026-11-23:
// WETH/USDC on Uniswap v3, WETH as the base token, $1,777.95.
function wethPair(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    chainId: 'ethereum',
    dexId: 'uniswap',
    pairAddress: '0x88e6A0c2dDD26FEEb64F039a2c41296FcB3f5640',
    baseToken: { address: WETH, name: 'Wrapped Ether', symbol: 'WETH' },
    quoteToken: {
      address: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      name: 'USD Coin',
      symbol: 'USDC',
    },
    priceNative: '1777.9564',
    priceUsd: '1777.95',
    liquidity: { usd: 123456789, base: 69400, quote: 123456789 },
    ...overrides,
  };
}

const WMNT = '0x78c1b0C915c4FAA5FffA6CAbf0219DA63d7f4cb8';

const WPOL = '0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270';

// Live shape, DexScreener tokens/v1/polygon/<WPOL>: WPOL is the BASE
// token, so priceUsd is WPOL's price. Fix-feeds (Lane A),
// 2026-12-08: the WPOL leg is Polygon's first fallback — it produced
// zero responses in 4/15 live loads, which is why the POL row read
// "No price" there and DefiLlama now backs it.
function wpolPair(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    chainId: 'polygon',
    dexId: 'quickswap',
    pairAddress: '0x0000000000000000000000000000000000000000',
    baseToken: { address: WPOL, name: 'Wrapped POL', symbol: 'WPOL' },
    quoteToken: {
      address: '0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359',
      name: 'USD Coin',
      symbol: 'USDC',
    },
    priceNative: '0.0601',
    priceUsd: '0.0601',
    liquidity: { usd: 5000000, base: 83190000, quote: 5000000 },
    ...overrides,
  };
}

// Live shape, DexScreener tokens/v1/mantle/<WMNT>, 2026-11-24: the
// single pair is Agni WMNT/USDT0 — WMNT is the BASE token, so
// priceUsd ($0.4010) is WMNT's price. Liquidity $2,685,603.66;
// CoinGecko MNT then: $0.400169.
function wmntPair(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    chainId: 'mantle',
    dexId: 'agni',
    pairAddress: '0x0000000000000000000000000000000000000000',
    baseToken: { address: WMNT, name: 'Wrapped Mantle', symbol: 'WMNT' },
    quoteToken: {
      address: '0x201EBa5CC46D216Ce6DC03F6a759e8E766e956aE',
      name: 'Tether USD',
      symbol: 'USDT0',
    },
    priceNative: '0.4010',
    priceUsd: '0.4010',
    liquidity: { usd: 2685603.66, base: 6698000, quote: 2685603 },
    ...overrides,
  };
}

// Live shape, Coinbase Exchange GET /products/LTC-USD/ticker,
// 2026-11-23: LTC $42.956 (Kraken $42.92, CoinGecko $42.95).
function coinbaseLtcTicker(): Record<string, unknown> {
  return {
    ask: '42.972',
    bid: '42.951',
    volume: '147494.1773326',
    trade_id: 202353916,
    price: '42.956',
    size: '4.75184314',
    time: '2026-11-23T15:11:26.468124473Z',
  };
}

type Route = { match: string; body: unknown; status?: number; throws?: boolean };

function stubFetch(routes: Route[]) {
  const calls: string[] = [];
  const fetchFn = vi.fn(async (url: RequestInfo | URL) => {
    const u = String(url);
    calls.push(u);
    const route = routes.find((r) => u.includes(r.match));
    if (route === undefined) throw new Error(`unexpected fetch: ${u}`);
    if (route.throws === true) throw new Error('boom');
    const status = route.status ?? 200;
    return {
      ok: status >= 200 && status < 300,
      status,
      json: async () => route.body,
      headers: { get: () => null },
    };
  });
  return { fetchFn: fetchFn as unknown as typeof fetch, calls };
}

function freshCg(chain: keyof PriceMap, usdPrice: string, ageMs = 30_000): PriceEntry {
  return {
    status: 'fresh',
    quote: {
      chain,
      assetId: PRICE_ASSET_IDS[chain],
      providerAssetId: 'coingecko',
      usdPrice,
      providerUpdatedAtMs: NOW_MS - ageMs,
      fetchedAtMs: NOW_MS,
      source: 'CoinGecko',
    },
  };
}

function expiredCg(chain: keyof PriceMap, usdPrice: string): PriceEntry {
  // CoinGecko's live Fantom quote, 2026-11-23: $0.02543177 with
  // last_updated_at ~8h old, far past the 10-minute window.
  return {
    status: 'expired',
    quote: {
      chain,
      assetId: PRICE_ASSET_IDS[chain],
      providerAssetId: 'fantom',
      usdPrice,
      providerUpdatedAtMs: NOW_MS - 8 * 3_600_000,
      fetchedAtMs: NOW_MS,
      source: 'CoinGecko',
    },
  };
}

describe('COINLORE_NATIVE_IDS', () => {
  it('maps each native asset to its CoinLore id — and nothing else', () => {
    expect(COINLORE_NATIVE_IDS.btc).toBe('90');
    expect(COINLORE_NATIVE_IDS.eth).toBe('80');
    // ETH-native L2s price as ETH, never as their governance tokens.
    expect(COINLORE_NATIVE_IDS.arb).toBe('80');
    expect(COINLORE_NATIVE_IDS.op).toBe('80');
    expect(COINLORE_NATIVE_IDS.base).toBe('80');
    expect(COINLORE_NATIVE_IDS.linea).toBe('80');
    expect(COINLORE_NATIVE_IDS.scroll).toBe('80');
    expect(COINLORE_NATIVE_IDS.aurora).toBe('80');
    expect(COINLORE_NATIVE_IDS.bsc).toBe('2710');
    expect(COINLORE_NATIVE_IDS.opbnb).toBe('2710');
    expect(COINLORE_NATIVE_IDS.sol).toBe('48543');
    expect(COINLORE_NATIVE_IDS.trx).toBe('2713');
    expect(COINLORE_NATIVE_IDS.doge).toBe('2');
    expect(COINLORE_NATIVE_IDS.avax).toBe('44883');
    expect(COINLORE_NATIVE_IDS.celo).toBe('44425');
    expect(COINLORE_NATIVE_IDS.metis).toBe('49563');
    // TON: CoinLore quoted $1.78 live against CoinGecko/TonAPI $1.015
    // — a stale quote, so TON is priced by TonAPI instead.
    expect(COINLORE_NATIVE_IDS.ton).toBeUndefined();
    // MATIC: CoinLore quoted $0.377 live against CoinGecko POL
    // $0.0788 — a stale legacy listing, so Polygon is priced by
    // DexScreener (WPOL) instead.
    expect(COINLORE_NATIVE_IDS.matic).toBeUndefined();
    // LTC is absent from CoinLore's top-500 tickers (live): it is
    // priced by Coinbase instead.
    expect(COINLORE_NATIVE_IDS.ltc).toBeUndefined();
    // Lane B (live 2026-11-24): Gnosis xDAI prices as DAI (1:1
    // bridge peg), Mantle is MNT, Fantom FTM prices as Sonic (S)
    // (1:1 migration successor — Opera retired 2026-06-30).
    expect(COINLORE_NATIVE_IDS.gnosis).toBe('32417');
    expect(COINLORE_NATIVE_IDS.mantle).toBe('121595');
    expect(COINLORE_NATIVE_IDS.fantom).toBe('148191');
  });
});

describe('NATIVE_WRAPPED_TOKENS', () => {
  it('maps the wrapped natives DexScreener prices live — and nothing unverified', () => {
    expect(NATIVE_WRAPPED_TOKENS.eth).toEqual({
      dexChain: 'ethereum',
      contract: WETH,
    });
    expect(NATIVE_WRAPPED_TOKENS.bsc?.contract).toBe(
      '0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173bc095c',
    );
    expect(NATIVE_WRAPPED_TOKENS.matic?.contract).toBe(
      '0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270',
    );
    expect(NATIVE_WRAPPED_TOKENS.fantom).toEqual({
      dexChain: 'fantom',
      contract: WFTM,
    });
    expect(NATIVE_WRAPPED_TOKENS.sol?.contract).toBe(
      'So11111111111111111111111111111111111111112',
    );
    expect(NATIVE_WRAPPED_TOKENS.avax?.contract).toBe(
      '0xB31f66AA3C1e785363F0875A1B74E27b85FD66c7',
    );
    // Linea and Aurora return [] from tokens/v1 for WETH (live), so
    // they have no DexScreener leg — CoinLore (ETH) covers them.
    expect(NATIVE_WRAPPED_TOKENS.linea).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.aurora).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.mantle).toEqual({
      dexChain: 'mantle',
      contract: WMNT,
    });
    // Verified live 2026-12-10 (Lane D2 R18): tokens/v1 base-side pairs.
    expect(NATIVE_WRAPPED_TOKENS.zksync).toEqual({
      dexChain: 'zksync',
      contract: '0x5AEa5775959fBC2557Cc8789bC1bf90A239D9a91',
    });
    expect(NATIVE_WRAPPED_TOKENS.cronos).toEqual({
      dexChain: 'cronos',
      contract: '0x5C7F8A570d578ED84E63fdFA7b1eE72dEae1AE23',
    });
    expect(NATIVE_WRAPPED_TOKENS.worldchain).toEqual({
      dexChain: 'worldchain',
      contract: '0x4200000000000000000000000000000000000006',
    });
    expect(NATIVE_WRAPPED_TOKENS.unichain).toEqual({
      dexChain: 'unichain',
      contract: '0x4200000000000000000000000000000000000006',
    });
    expect(NATIVE_WRAPPED_TOKENS.manta).toEqual({
      dexChain: 'manta',
      contract: '0x0Dc808adcE2099A9F62AA87D9670745AbA741746',
    });
    expect(NATIVE_WRAPPED_TOKENS.pulsechain).toEqual({
      dexChain: 'pulsechain',
      contract: '0xA1077a294dDE1B09bB078844df61a5a8796F6eeB',
    });
    // No verified wrapped contract for TRX or Metis.
    expect(NATIVE_WRAPPED_TOKENS.trx).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.metis).toBeUndefined();
    // Mode returns [] from tokens/v1 for WETH (live
    // 2026-12-10); Telos WTLOS is quote-side only below the $50k
    // liquidity floor, so it has no leg yet. (Blast is not a wallet
    // chain — no registry entry — so it has no pin here.)
    expect(NATIVE_WRAPPED_TOKENS.mode).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.telos).toBeUndefined();
    // BTC, LTC, DOGE and TON have no DEX-wrapped native.
    expect(NATIVE_WRAPPED_TOKENS.btc).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.ltc).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.doge).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.ton).toBeUndefined();
    expect(NATIVE_WRAPPED_TOKENS.gnosis).toBeUndefined();
  });

  it('covers exactly 19 chains (Lane B C2: the module comment at price-fallbacks.ts says "a wrapped contract is verified (19 chains)" — update the count there when this map grows)', () => {
    expect(Object.keys(NATIVE_WRAPPED_TOKENS)).toHaveLength(19);
  });
});

describe('parseCoinLoreResponse', () => {
  it('returns fresh CoinLore quotes for the requested chains', () => {
    const entries = parseCoinLoreResponse(coinLoreBatch(), ['btc', 'eth'], NOW_MS);
    expect(entries.btc).toEqual({
      status: 'fresh',
      quote: {
        chain: 'btc',
        assetId: PRICE_ASSET_IDS.btc,
        providerAssetId: '90',
        usdPrice: '62966.86',
        providerUpdatedAtMs: NOW_MS,
        fetchedAtMs: NOW_MS,
        source: 'CoinLore',
      },
    });
    expect(entries.eth?.status).toBe('fresh');
    if (entries.eth?.status === 'fresh') {
      expect(entries.eth.quote.usdPrice).toBe('1779.75');
      expect(entries.eth.quote.source).toBe('CoinLore');
    }
  });

  it('prices ETH-native L2s from the shared ETH id', () => {
    const entries = parseCoinLoreResponse(coinLoreBatch(), ['arb', 'base'], NOW_MS);
    expect(entries.arb?.status).toBe('fresh');
    expect(entries.base?.status).toBe('fresh');
    if (entries.arb?.status === 'fresh') {
      expect(entries.arb.quote.usdPrice).toBe('1779.75');
    }
  });

  it('marks a chain unavailable when its id is absent from the batch', () => {
    const entries = parseCoinLoreResponse(coinLoreBatch(), ['btc', 'sol'], NOW_MS);
    expect(entries.btc?.status).toBe('fresh');
    expect(entries.sol).toEqual({ status: 'unavailable', reason: 'missing' });
  });

  it('rejects zero, negative and non-numeric prices', () => {
    const payload = [
      { id: '90', symbol: 'BTC', price_usd: '0' },
      { id: '80', symbol: 'ETH', price_usd: '-5' },
      { id: '2710', symbol: 'BNB', price_usd: 'not-a-price' },
    ];
    const entries = parseCoinLoreResponse(payload, ['btc', 'eth', 'bsc'], NOW_MS);
    expect(entries.btc).toEqual({ status: 'unavailable', reason: 'invalid-price' });
    expect(entries.eth).toEqual({ status: 'unavailable', reason: 'invalid-price' });
    expect(entries.bsc).toEqual({ status: 'unavailable', reason: 'invalid-price' });
  });

  it('returns provider errors for a malformed payload', () => {
    const entries = parseCoinLoreResponse({ error: 'nope' }, ['btc'], NOW_MS);
    expect(entries.btc).toEqual({ status: 'error', reason: 'provider' });
  });
});

describe('parseCoinLoreResponse Lane B rows', () => {
  it('prices Gnosis xDAI from the DAI peg, Mantle MNT and Fantom from Sonic (S)', () => {
    const entries = parseCoinLoreResponse(
      coinLoreBatch(),
      ['gnosis', 'mantle', 'fantom'],
      NOW_MS,
    );
    expect(entries.gnosis).toEqual({
      status: 'fresh',
      quote: {
        chain: 'gnosis',
        assetId: PRICE_ASSET_IDS.gnosis,
        providerAssetId: '32417',
        usdPrice: '1',
        providerUpdatedAtMs: NOW_MS,
        fetchedAtMs: NOW_MS,
        source: 'CoinLore',
      },
    });
    expect(entries.mantle?.status).toBe('fresh');
    if (entries.mantle?.status === 'fresh') {
      expect(entries.mantle.quote.usdPrice).toBe('0.400541');
      expect(entries.mantle.quote.source).toBe('CoinLore');
    }
    expect(entries.fantom?.status).toBe('fresh');
    if (entries.fantom?.status === 'fresh') {
      expect(entries.fantom.quote.usdPrice).toBe('0.028313');
      expect(entries.fantom.quote.source).toBe('CoinLore');
    }
  });
});

describe('parseDexScreenerNativeResponse', () => {
  it('returns a fresh DexScreener quote when the wrapped token is the base token', () => {
    const entry = parseDexScreenerNativeResponse([wethPair()], 'eth', WETH, NOW_MS);
    expect(entry).toEqual({
      status: 'fresh',
      quote: {
        chain: 'eth',
        assetId: PRICE_ASSET_IDS.eth,
        providerAssetId: WETH,
        usdPrice: '1777.95',
        providerUpdatedAtMs: NOW_MS,
        fetchedAtMs: NOW_MS,
        source: 'DexScreener',
      },
    });
  });

  it('derives the quote-side price for WFTM instead of misreading the base price', () => {
    // The trap: priceUsd $0.02610 is BOO's price. The implied WFTM
    // price is 0.02610 / 0.8779 = $0.02973 (live, matches Sonic S).
    const entry = parseDexScreenerNativeResponse([wftmPair()], 'fantom', WFTM, NOW_MS);
    expect(entry.status).toBe('fresh');
    if (entry.status === 'fresh') {
      expect(entry.quote.source).toBe('DexScreener');
      expect(Number(entry.quote.usdPrice)).toBeCloseTo(0.02973, 4);
      expect(entry.quote.usdPrice).not.toBe('0.02610');
    }
  });

  it('returns a fresh DexScreener quote when WMNT is the base token', () => {
    const entry = parseDexScreenerNativeResponse([wmntPair()], 'mantle', WMNT, NOW_MS);
    expect(entry).toEqual({
      status: 'fresh',
      quote: {
        chain: 'mantle',
        assetId: PRICE_ASSET_IDS.mantle,
        providerAssetId: WMNT,
        usdPrice: '0.401',
        providerUpdatedAtMs: NOW_MS,
        fetchedAtMs: NOW_MS,
        source: 'DexScreener',
      },
    });
  });

  it('marks the chain unavailable when no pair involves the wrapped token', () => {
    expect(parseDexScreenerNativeResponse([], 'linea', WETH, NOW_MS)).toEqual({
      status: 'unavailable',
      reason: 'missing',
    });
  });

  it('returns a provider error for a malformed payload', () => {
    expect(parseDexScreenerNativeResponse({ nope: true }, 'eth', WETH, NOW_MS)).toEqual({
      status: 'error',
      reason: 'provider',
    });
  });

  it('rejects a quote-side pair with an unusable priceNative', () => {
    const entry = parseDexScreenerNativeResponse(
      [wftmPair({ priceNative: '0' })],
      'fantom',
      WFTM,
      NOW_MS,
    );
    expect(entry).toEqual({ status: 'unavailable', reason: 'invalid-price' });
  });

  it('refuses a wrapped-native pair below the $50,000 liquidity floor (audit W-09)', () => {
    expect(
      parseDexScreenerNativeResponse(
        [wethPair({ liquidity: { usd: 49999 } })],
        'eth',
        WETH,
        NOW_MS,
      ),
    ).toEqual({ status: 'unavailable', reason: 'thin-liquidity' });
    expect(
      parseDexScreenerNativeResponse(
        [wethPair({ liquidity: undefined })],
        'eth',
        WETH,
        NOW_MS,
      ),
    ).toEqual({ status: 'unavailable', reason: 'thin-liquidity' });
    expect(
      parseDexScreenerNativeResponse(
        [wethPair({ liquidity: { usd: 50000 } })],
        'eth',
        WETH,
        NOW_MS,
      ).status,
    ).toBe('fresh');
  });

  it('refuses a wrapped-native pair created less than an hour ago (audit W-09)', () => {
    expect(
      parseDexScreenerNativeResponse(
        [wftmPair({ pairCreatedAt: NOW_MS - 30 * 60 * 1000 })],
        'fantom',
        WFTM,
        NOW_MS,
      ),
    ).toEqual({ status: 'unavailable', reason: 'thin-liquidity' });
    expect(
      parseDexScreenerNativeResponse(
        [wftmPair({ pairCreatedAt: NOW_MS - 61 * 60 * 1000 })],
        'fantom',
        WFTM,
        NOW_MS,
      ).status,
    ).toBe('fresh');
  });
});

describe('parseCoinbaseResponse', () => {
  it('returns a fresh Coinbase quote for LTC', () => {
    const entry = parseCoinbaseResponse(coinbaseLtcTicker(), 'ltc', NOW_MS);
    expect(entry).toEqual({
      status: 'fresh',
      quote: {
        chain: 'ltc',
        assetId: PRICE_ASSET_IDS.ltc,
        providerAssetId: 'LTC-USD',
        usdPrice: '42.956',
        providerUpdatedAtMs: NOW_MS,
        fetchedAtMs: NOW_MS,
        source: 'Coinbase',
      },
    });
  });

  it('marks the chain unavailable for a delisted product', () => {
    expect(parseCoinbaseResponse({ message: 'NotFound' }, 'ltc', NOW_MS)).toEqual({
      status: 'unavailable',
      reason: 'missing',
    });
  });

  it('rejects a missing or invalid price', () => {
    expect(parseCoinbaseResponse({ price: '0' }, 'ltc', NOW_MS)).toEqual({
      status: 'unavailable',
      reason: 'invalid-price',
    });
    expect(parseCoinbaseResponse({}, 'ltc', NOW_MS)).toEqual({
      status: 'unavailable',
      reason: 'missing',
    });
  });
});

describe('fetchCoinLorePrices', () => {
  it('batches the requested ids into one keyless call', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.coinlore.net', body: coinLoreBatch() },
    ]);
    const entries = await fetchCoinLorePrices(fetchFn, ['btc', 'eth'], NOW_MS);
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe('https://api.coinlore.net/api/ticker/?id=90,80');
    expect(entries.btc?.status).toBe('fresh');
    expect(entries.eth?.status).toBe('fresh');
  });

  it('deduplicates ids shared by ETH-native chains', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.coinlore.net', body: coinLoreBatch() },
    ]);
    await fetchCoinLorePrices(fetchFn, ['eth', 'arb', 'op'], NOW_MS);
    expect(calls[0]).toBe('https://api.coinlore.net/api/ticker/?id=80');
  });

  it('maps a 429 to rate-limited entries', async () => {
    const { fetchFn } = stubFetch([
      { match: 'api.coinlore.net', body: { error: 'slow down' }, status: 429 },
    ]);
    const entries = await fetchCoinLorePrices(fetchFn, ['btc'], NOW_MS);
    expect(entries.btc).toEqual({ status: 'error', reason: 'rate-limited' });
  });
});

describe('fetchDexScreenerNativePrices', () => {
  it('prices natives from their wrapped-token pairs, one call per chain', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'tokens/v1/ethereum', body: [wethPair()] },
      { match: 'tokens/v1/fantom', body: [wftmPair()] },
    ]);
    const entries = await fetchDexScreenerNativePrices(fetchFn, ['eth', 'fantom'], NOW_MS);
    expect(calls).toHaveLength(2);
    expect(calls.some((u) => u.includes('tokens/v1/ethereum/0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2'))).toBe(true);
    expect(calls.some((u) => u.includes('tokens/v1/fantom/0x21be370d5312f44cB42ce377BC9b8a0cEF1A4C83'))).toBe(true);
    expect(entries.eth?.status).toBe('fresh');
    expect(entries.fantom?.status).toBe('fresh');
    if (entries.fantom?.status === 'fresh') {
      expect(Number(entries.fantom.quote.usdPrice)).toBeCloseTo(0.02973, 4);
    }
  });
});

describe('fetchCoinbasePrice', () => {
  it('fetches the product ticker for the given chain', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.exchange.coinbase.com', body: { price: '0.123456' } },
    ]);
    const entry = await fetchCoinbasePrice(fetchFn, 'monad', NOW_MS);
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe('https://api.exchange.coinbase.com/products/MON-USD/ticker');
    expect(entry.status).toBe('fresh');
  });

  it('returns unavailable for a chain with no Coinbase product', async () => {
    const { fetchFn } = stubFetch([]);
    const entry = await fetchCoinbasePrice(fetchFn, 'eth', NOW_MS);
    expect(entry).toEqual({ status: 'unavailable', reason: 'missing' });
    expect(fetchFn).not.toHaveBeenCalled();
  });
});

describe('fetchCoinbasePrices', () => {
  it('fetches each distinct product once for chains that share it', async () => {
    // Fix-everything-remaining, Lane B, item 5: ~15 chains share
    // ETH-USD, so a per-chain fan-out fired the hottest ticker 15x
    // per price fetch. The batch dedupes by product (like the
    // cross-check leg already does) — one ETH-USD call for three
    // ETH chains, one MON-USD call, and no call for a chain with no
    // product.
    const { fetchFn, calls } = stubFetch([
      { match: 'api.exchange.coinbase.com', body: { price: '1774.93' } },
    ]);
    const entries = await fetchCoinbasePrices(
      fetchFn,
      ['zksync', 'zora', 'mode', 'monad', 'eth'],
      NOW_MS,
    );
    expect(calls).toHaveLength(2);
    expect(calls).toContain('https://api.exchange.coinbase.com/products/ETH-USD/ticker');
    expect(calls).toContain('https://api.exchange.coinbase.com/products/MON-USD/ticker');
    for (const chain of ['zksync', 'zora', 'mode', 'monad'] as const) {
      expect(entries[chain]?.status).toBe('fresh');
      if (entries[chain]?.status === 'fresh') {
        expect(Number(entries[chain].quote.usdPrice)).toBeCloseTo(1774.93, 2);
      }
    }
    expect(entries.eth).toEqual({ status: 'unavailable', reason: 'missing' });
  });

  it('yields the error entry for every chain sharing a failed product', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.exchange.coinbase.com', status: 429, body: {} },
    ]);
    const entries = await fetchCoinbasePrices(fetchFn, ['zksync', 'zora'], NOW_MS);
    expect(calls).toHaveLength(1);
    expect(entries.zksync?.status).toBe('error');
    expect(entries.zora?.status).toBe('error');
  });
});

// Live shape, DefiLlama /prices/current/coingecko:<id>, 2026-12-08:
// frax-ether $1,440.03, velas $0.00003408, telos $0.011796, songbird
// $0.00067844, bitcoin $47,683.13 (rootstock), pulsechain $0.00000469,
// xdc $0.025789 — each checked against CoinGecko the same day (within
// 1.2%). Token-feed follow-up, 2026-12-08: monad $0.00765259 and
// zetachain $0.06405488, checked against CoinGecko the same minute
// (15:08 UTC: $0.00763352, +0.25%; $0.064055, 0.00%). Fix-feeds
// (Lane A), 2026-12-08: polygon-ecosystem-token $0.060105489,
// checked against CoinGecko $0.060073 the same minute (+0.05%).
// Lane A (fix-remain-copy), 2026-12-09: plasma $0.02406414, usdt0
// $0.999513, hash-2 $0.00557733 (live CoinGecko probes recorded in
// prices.test.tsx, 2026-12-09 — stub quotes, not DefiLlama probes)
// and pharos-network $0.608502 (DefiLlama probe, 2026-12-09 — see
// DEFILLAMA_NATIVE_IDS).
// Confidence 0.99+ on every coin.
function defillamaBatch(): Record<string, unknown> {
  const timestamp = Date.UTC(2026, 11, 8, 13, 0, 0) / 1000;
  const coin = (price: number) => ({
    price,
    timestamp,
    confidence: 0.99,
  });
  return {
    coins: {
      'coingecko:frax-ether': { ...coin(1440.03), symbol: 'frxETH' },
      'coingecko:velas': { ...coin(0.00003408), symbol: 'VLX' },
      'coingecko:telos': { ...coin(0.011796), symbol: 'TLOS' },
      'coingecko:songbird': { ...coin(0.00067844), symbol: 'SGB' },
      'coingecko:bitcoin': { ...coin(47683.13), symbol: 'BTC' },
      'coingecko:pulsechain': { ...coin(0.00000469), symbol: 'PLS' },
      'coingecko:xdce-crowd-sale': { ...coin(0.025789), symbol: 'XDC' },
      'coingecko:monad': { ...coin(0.00765259), symbol: 'MON' },
      'coingecko:zetachain': { ...coin(0.06405488), symbol: 'ZETA' },
      'coingecko:polygon-ecosystem-token': { ...coin(0.060105489), symbol: 'POL' },
      'coingecko:plasma': { ...coin(0.02406414), symbol: 'XPL' },
      'coingecko:usdt0': { ...coin(0.999513), symbol: 'USDT0' },
      'coingecko:hash-2': { ...coin(0.00557733), symbol: 'HASH' },
      'coingecko:pharos-network': { ...coin(0.608502), symbol: 'PROS' },
    },
  };
}

const DEFILLAMA_CHAINS = [
  'fraxtal',
  'velas',
  'telos',
  'songbird',
  'rootstock',
  'pulsechain',
  'xdc',
  'monad',
  'zetachain',
  'matic',
  'plasma',
  'stable',
  'provenance',
  'pharos',
] as const;

describe('DEFILLAMA_NATIVE_IDS', () => {
    it('maps exactly the fourteen DefiLlama chains — and nothing else', () => {
    expect(DEFILLAMA_NATIVE_IDS).toEqual({
      fraxtal: 'frax-ether',
      velas: 'velas',
      telos: 'telos',
      songbird: 'songbird',
      rootstock: 'bitcoin',
      pulsechain: 'pulsechain',
      xdc: 'xdce-crowd-sale',
      monad: 'monad',
      zetachain: 'zetachain',
      matic: 'polygon-ecosystem-token',
      plasma: 'plasma',
      stable: 'usdt0',
      provenance: 'hash-2',
      pharos: 'pharos-network',
    });
    // Rootstock prices as bitcoin: RBTC is BTC locked 1:1 in the
    // Rootstock bridge, the same shape as ETH-native chains pricing
    // as ETH. A new chain here must be verified live first, never
    // added on a guess.
    expect(Object.keys(DEFILLAMA_NATIVE_IDS)).toHaveLength(14);
  });
});

describe('parseDefiLlamaResponse', () => {
  it('parses fresh quotes for all fourteen chains with the DefiLlama source', () => {
    const entries = parseDefiLlamaResponse(defillamaBatch(), [...DEFILLAMA_CHAINS], NOW_MS);
    expect(entries.fraxtal?.status).toBe('fresh');
    if (entries.fraxtal?.status === 'fresh') {
      expect(entries.fraxtal.quote.source).toBe('DefiLlama');
      expect(entries.fraxtal.quote.usdPrice).toBe('1440.03');
      expect(entries.fraxtal.quote.providerAssetId).toBe('frax-ether');
    }
    expect(entries.velas?.status).toBe('fresh');
    if (entries.velas?.status === 'fresh') {
      expect(entries.velas.quote.usdPrice).toBe('0.00003408');
    }
    expect(entries.telos?.status).toBe('fresh');
    if (entries.telos?.status === 'fresh') {
      expect(entries.telos.quote.usdPrice).toBe('0.011796');
    }
    expect(entries.songbird?.status).toBe('fresh');
    if (entries.songbird?.status === 'fresh') {
      expect(entries.songbird.quote.usdPrice).toBe('0.00067844');
    }
    expect(entries.rootstock?.status).toBe('fresh');
    if (entries.rootstock?.status === 'fresh') {
      expect(entries.rootstock.quote.usdPrice).toBe('47683.13');
      expect(entries.rootstock.quote.providerAssetId).toBe('bitcoin');
    }
    expect(entries.pulsechain?.status).toBe('fresh');
    if (entries.pulsechain?.status === 'fresh') {
      expect(entries.pulsechain.quote.usdPrice).toBe('0.00000469');
    }
    expect(entries.xdc?.status).toBe('fresh');
    if (entries.xdc?.status === 'fresh') {
      expect(entries.xdc.quote.usdPrice).toBe('0.025789');
    }
    expect(entries.monad?.status).toBe('fresh');
    if (entries.monad?.status === 'fresh') {
      expect(entries.monad.quote.usdPrice).toBe('0.00765259');
    }
    expect(entries.zetachain?.status).toBe('fresh');
    if (entries.zetachain?.status === 'fresh') {
      expect(entries.zetachain.quote.usdPrice).toBe('0.06405488');
    }
    expect(entries.matic?.status).toBe('fresh');
    if (entries.matic?.status === 'fresh') {
      expect(entries.matic.quote.source).toBe('DefiLlama');
      expect(entries.matic.quote.usdPrice).toBe('0.060105489');
      expect(entries.matic.quote.providerAssetId).toBe('polygon-ecosystem-token');
    }
    expect(entries.plasma?.status).toBe('fresh');
    if (entries.plasma?.status === 'fresh') {
      expect(entries.plasma.quote.usdPrice).toBe('0.02406414');
      expect(entries.plasma.quote.providerAssetId).toBe('plasma');
    }
    expect(entries.stable?.status).toBe('fresh');
    if (entries.stable?.status === 'fresh') {
      expect(entries.stable.quote.usdPrice).toBe('0.999513');
      expect(entries.stable.quote.providerAssetId).toBe('usdt0');
    }
    expect(entries.provenance?.status).toBe('fresh');
    if (entries.provenance?.status === 'fresh') {
      expect(entries.provenance.quote.usdPrice).toBe('0.00557733');
      expect(entries.provenance.quote.providerAssetId).toBe('hash-2');
    }
    expect(entries.pharos?.status).toBe('fresh');
    if (entries.pharos?.status === 'fresh') {
      expect(entries.pharos.quote.usdPrice).toBe('0.608502');
      expect(entries.pharos.quote.providerAssetId).toBe('pharos-network');
    }
  });

  it('leaves a coin the payload does not carry unavailable (missing)', () => {
    const entries = parseDefiLlamaResponse(
      { coins: { 'coingecko:frax-ether': { price: 1440.03, timestamp: 1, confidence: 0.99 } } },
      ['fraxtal', 'telos'],
      NOW_MS,
    );
    expect(entries.fraxtal?.status).toBe('fresh');
    expect(entries.telos).toEqual({ status: 'unavailable', reason: 'missing' });
  });

  it('leaves a non-positive or non-finite price unavailable (invalid-price)', () => {
    const entries = parseDefiLlamaResponse(
      {
        coins: {
          'coingecko:telos': { price: 0, timestamp: 1, confidence: 0.99 },
          'coingecko:songbird': { price: 'not-a-price', timestamp: 1, confidence: 0.99 },
        },
      },
      ['telos', 'songbird'],
      NOW_MS,
    );
    expect(entries.telos).toEqual({ status: 'unavailable', reason: 'invalid-price' });
    expect(entries.songbird).toEqual({ status: 'unavailable', reason: 'invalid-price' });
  });

  it('leaves a low-confidence price unavailable (thin-liquidity) — never shown', () => {
    const entries = parseDefiLlamaResponse(
      {
        coins: {
          'coingecko:pulsechain': { price: 0.00000469, timestamp: 1, confidence: 0.5 },
        },
      },
      ['pulsechain'],
      NOW_MS,
    );
    expect(entries.pulsechain).toEqual({ status: 'unavailable', reason: 'thin-liquidity' });
  });

  it('maps a malformed payload to a provider error for every chain', () => {
    for (const bad of [null, 'nope', { coins: 'nope' }, {}]) {
      const entries = parseDefiLlamaResponse(bad, ['fraxtal', 'telos'], NOW_MS);
      expect(entries.fraxtal).toEqual({ status: 'error', reason: 'provider' });
      expect(entries.telos).toEqual({ status: 'error', reason: 'provider' });
    }
  });

  it('leaves a chain with no DefiLlama id unavailable (missing)', () => {
    const entries = parseDefiLlamaResponse(defillamaBatch(), ['eth'], NOW_MS);
    expect(entries.eth).toEqual({ status: 'unavailable', reason: 'missing' });
  });
});

describe('fetchDefiLlamaPrices', () => {
  it('batches the requested ids into one keyless call', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'coins.llama.fi', body: defillamaBatch() },
    ]);
    const entries = await fetchDefiLlamaPrices(fetchFn, [...DEFILLAMA_CHAINS], NOW_MS);
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe(
      'https://coins.llama.fi/prices/current/coingecko:frax-ether,coingecko:velas,coingecko:telos,coingecko:songbird,coingecko:bitcoin,coingecko:pulsechain,coingecko:xdce-crowd-sale,coingecko:monad,coingecko:zetachain,coingecko:polygon-ecosystem-token,coingecko:plasma,coingecko:usdt0,coingecko:hash-2,coingecko:pharos-network',
    );
    for (const chain of DEFILLAMA_CHAINS) {
      expect(entries[chain]?.status).toBe('fresh');
    }
  });

  it('maps a 429 to rate-limited entries', async () => {
    const { fetchFn } = stubFetch([
      { match: 'coins.llama.fi', body: { error: 'slow down' }, status: 429 },
    ]);
    const entries = await fetchDefiLlamaPrices(fetchFn, ['fraxtal'], NOW_MS);
    expect(entries.fraxtal).toEqual({ status: 'error', reason: 'rate-limited' });
  });

  it('returns unavailable (missing) for chains with no DefiLlama id and calls nothing', async () => {
    const { fetchFn } = stubFetch([]);
    const entries = await fetchDefiLlamaPrices(fetchFn, ['eth'], NOW_MS);
    expect(entries.eth).toEqual({ status: 'unavailable', reason: 'missing' });
    expect(fetchFn).not.toHaveBeenCalled();
  });
});

describe('applyPriceFallbacks', () => {
  function cgEntries(overrides: Partial<PriceMap>): PriceMap {
    return { ...idlePriceEntries(), ...overrides };
  }

  it('replaces an expired Fantom quote with the live DexScreener implied price', async () => {
    const { fetchFn } = stubFetch([
      { match: 'tokens/v1/fantom', body: [wftmPair()] },
    ]);
    const merged = await applyPriceFallbacks(
      fetchFn,
      cgEntries({ fantom: expiredCg('fantom', '0.02543177') }),
      NOW_MS,
    );
    expect(merged.fantom?.status).toBe('fresh');
    if (merged.fantom?.status === 'fresh') {
      expect(merged.fantom.quote.source).toBe('DexScreener');
      expect(Number(merged.fantom.quote.usdPrice)).toBeCloseTo(0.02973, 4);
    }
  });

  it('fills a fully rate-limited CoinGecko map from CoinLore, TonAPI and Coinbase', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({
      btc: errorEntry,
      eth: errorEntry,
      ton: errorEntry,
      ltc: errorEntry,
      gnosis: errorEntry,
      mantle: errorEntry,
      fantom: errorEntry,
    });
    const { fetchFn, calls } = stubFetch([
      { match: 'api.coinlore.net', body: coinLoreBatch() },
      {
        match: 'tonapi.io',
        body: { rates: { TON: { prices: { USD: 1.0150255754475703 } } } },
      },
      // Deep Audit 2 (U-PRICE): the CoinLore/Coinbase cross-check
      // fetches the BTC and ETH tickers too — the per-product prices
      // agree with CoinLore here (within 5%), so CoinLore stands.
      // stubFetch matches first-route-wins, so these come before
      // the generic Coinbase route below (which is the LTC ticker).
      { match: 'products/BTC-USD/ticker', body: { price: '62966.86' } },
      { match: 'products/ETH-USD/ticker', body: { price: '1779.75' } },
      { match: 'products/MANTLE-USD/ticker', body: { price: '0.400541' } },
      { match: 'api.exchange.coinbase.com', body: coinbaseLtcTicker() },
      // Every other needing chain falls through to DexScreener, which
      // has no pair for it in this stub — honestly unavailable.
      { match: 'tokens/v1', body: [] },
      // Price-fix (2026-12-08): the fourteen chains in the DefiLlama map
      // are priced by DefiLlama in the same pass.
      { match: 'coins.llama.fi', body: defillamaBatch() },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.btc?.status).toBe('fresh');
    if (merged.btc?.status === 'fresh') {
      expect(merged.btc.quote.source).toBe('CoinLore');
      expect(merged.btc.quote.usdPrice).toBe('62966.86');
    }
    expect(merged.eth?.status).toBe('fresh');
    if (merged.eth?.status === 'fresh') {
      expect(merged.eth.quote.source).toBe('CoinLore');
    }
    expect(merged.ton?.status).toBe('fresh');
    if (merged.ton?.status === 'fresh') {
      expect(merged.ton.quote.source).toBe('TonAPI');
      expect(merged.ton.quote.usdPrice).toBe('1.0150255754475703');
    }
    expect(merged.ltc?.status).toBe('fresh');
    if (merged.ltc?.status === 'fresh') {
      expect(merged.ltc.quote.source).toBe('Coinbase');
      expect(merged.ltc.quote.usdPrice).toBe('42.956');
    }
    // Lane B: Gnosis, Mantle and Fantom now have CoinLore fallbacks
    // (DAI peg, MNT, Sonic (S)) — the CoinGecko error is replaced by
    // a live quote with its real source, never an invented price.
    expect(merged.gnosis?.status).toBe('fresh');
    if (merged.gnosis?.status === 'fresh') {
      expect(merged.gnosis.quote.source).toBe('CoinLore');
      expect(merged.gnosis.quote.usdPrice).toBe('1');
    }
    expect(merged.mantle?.status).toBe('fresh');
    if (merged.mantle?.status === 'fresh') {
      expect(merged.mantle.quote.source).toBe('CoinLore');
      expect(merged.mantle.quote.usdPrice).toBe('0.400541');
    }
    expect(merged.fantom?.status).toBe('fresh');
    if (merged.fantom?.status === 'fresh') {
      expect(merged.fantom.quote.source).toBe('CoinLore');
      expect(merged.fantom.quote.usdPrice).toBe('0.028313');
    }
    expect(calls.some((u) => u.includes('api.coinlore.net'))).toBe(true);
    expect(calls.some((u) => u.includes('tonapi.io'))).toBe(true);
    expect(calls.some((u) => u.includes('api.exchange.coinbase.com'))).toBe(true);
    expect(calls.some((u) => u.includes('coins.llama.fi'))).toBe(true);
    // Price-fix (2026-12-08): the fourteen DefiLlama chains are priced
    // in the same pass — no chain in the map is left unpriced.
    for (const chain of DEFILLAMA_CHAINS) {
      expect(merged[chain]?.status).toBe('fresh');
      if (merged[chain]?.status === 'fresh') {
        expect(merged[chain].quote.source).toBe('DefiLlama');
      }
    }
    if (merged.fraxtal?.status === 'fresh') {
      expect(merged.fraxtal.quote.usdPrice).toBe('1440.03');
    }
  });

  // Token-feed follow-up (2026-12-08): Monad and ZetaChain have no
  // CoinLore id and no DexScreener leg, so Coinbase used to be their
  // only fallback — and its ZETA-USD last-trade ticker lagged the
  // market ~10% live (ZETA $0.069331 vs CoinGecko $0.077089). Each
  // product gets its own ticker (stubFetch matches first-route-wins,
  // so the specific products come first), and DefiLlama answers too:
  // the merge prefers DefiLlama over Coinbase where both cover a
  // chain, so the rows show the DefiLlama price, not the lagging
  // ticker — while Coinbase still fills them when DefiLlama is down
  // (see the next test).
  it('prefers DefiLlama over a lagging Coinbase ticker for Monad and ZetaChain', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({ monad: errorEntry, zetachain: errorEntry });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'monad' && chain !== 'zetachain') cg[chain] = freshCg(chain, '1');
    }
    const { fetchFn, calls } = stubFetch([
      { match: 'products/MON-USD/ticker', body: { price: '0.007619' } },
      { match: 'products/ZETA-USD/ticker', body: { price: '0.069331' } },
      { match: 'coins.llama.fi', body: defillamaBatch() },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.monad?.status).toBe('fresh');
    if (merged.monad?.status === 'fresh') {
      expect(merged.monad.quote.source).toBe('DefiLlama');
      expect(merged.monad.quote.usdPrice).toBe('0.00765259');
    }
    expect(merged.zetachain?.status).toBe('fresh');
    if (merged.zetachain?.status === 'fresh') {
      expect(merged.zetachain.quote.source).toBe('DefiLlama');
      expect(merged.zetachain.quote.usdPrice).toBe('0.06405488');
    }
    // Both legs ran (two Coinbase tickers + one batched DefiLlama
    // call); the merge, not the call order, picks the winner.
    expect(calls).toHaveLength(3);
    expect(calls.some((u) => u.includes('products/MON-USD/ticker'))).toBe(true);
    expect(calls.some((u) => u.includes('products/ZETA-USD/ticker'))).toBe(true);
    expect(calls.some((u) => u.includes('coins.llama.fi'))).toBe(true);
  });

  it('still prices Monad and ZetaChain from Coinbase when DefiLlama is down', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({ monad: errorEntry, zetachain: errorEntry });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'monad' && chain !== 'zetachain') cg[chain] = freshCg(chain, '1');
    }
    const { fetchFn, calls } = stubFetch([
      { match: 'products/MON-USD/ticker', body: { price: '0.007619' } },
      { match: 'products/ZETA-USD/ticker', body: { price: '0.069331' } },
      { match: 'coins.llama.fi', body: { error: 'slow down' }, status: 429 },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.monad?.status).toBe('fresh');
    if (merged.monad?.status === 'fresh') {
      expect(merged.monad.quote.source).toBe('Coinbase');
      expect(merged.monad.quote.usdPrice).toBe('0.007619');
    }
    expect(merged.zetachain?.status).toBe('fresh');
    if (merged.zetachain?.status === 'fresh') {
      expect(merged.zetachain.quote.source).toBe('Coinbase');
      expect(merged.zetachain.quote.usdPrice).toBe('0.069331');
    }
    expect(calls).toHaveLength(3);
  });

  // Fix-feeds (Lane A, 2026-12-08): Polygon's only fallback was the
  // DexScreener WPOL leg, which produced zero responses in 4/15 live
  // loads — the POL row read "No price" in those loads. DefiLlama
  // now backs it: when the WPOL leg returns nothing, the row prices
  // from coingecko:polygon-ecosystem-token with the same 0.9
  // confidence floor as the native leg.
  it('prices Polygon from DefiLlama when the DexScreener WPOL leg returns nothing', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({ matic: errorEntry });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'matic') cg[chain] = freshCg(chain, '1');
    }
    const { fetchFn, calls } = stubFetch([
      { match: 'tokens/v1/polygon', body: [] },
      { match: 'coins.llama.fi', body: defillamaBatch() },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.matic?.status).toBe('fresh');
    if (merged.matic?.status === 'fresh') {
      expect(merged.matic.quote.source).toBe('DefiLlama');
      expect(merged.matic.quote.usdPrice).toBe('0.060105489');
      expect(merged.matic.quote.providerAssetId).toBe('polygon-ecosystem-token');
    }
    expect(calls).toHaveLength(2);
  });

  it('keeps the DexScreener WPOL quote when it answers — DefiLlama only fills the gap', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({ matic: errorEntry });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'matic') cg[chain] = freshCg(chain, '1');
    }
    const { fetchFn, calls } = stubFetch([
      { match: 'tokens/v1/polygon', body: [wpolPair()] },
      { match: 'coins.llama.fi', body: defillamaBatch() },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.matic?.status).toBe('fresh');
    if (merged.matic?.status === 'fresh') {
      expect(merged.matic.quote.source).toBe('DexScreener');
      expect(merged.matic.quote.usdPrice).toBe('0.0601');
    }
    // Both legs ran; the merge order, not the call order, picks the winner.
    expect(calls).toHaveLength(2);
  });

  it('leaves a fresh CoinGecko quote untouched and tries no fallback', async () => {
    const { fetchFn } = stubFetch([]);
    // Every chain is fresh except the two under test — nothing needs
    // a fallback, so no provider is called at all.
    const cg = cgEntries({ btc: freshCg('btc', '62683'), eth: freshCg('eth', '1774.93') });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'btc' && chain !== 'eth') cg[chain] = freshCg(chain, '1');
    }
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.btc).toEqual(freshCg('btc', '62683'));
    expect(merged.eth).toEqual(freshCg('eth', '1774.93'));
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('prices Mantle from DexScreener WMNT when CoinLore fails', async () => {
    const { fetchFn } = stubFetch([
      { match: 'api.coinlore.net', body: {}, throws: true },
      { match: 'tokens/v1/mantle', body: [wmntPair()] },
      { match: 'tokens/v1', body: [] },
    ]);
    const cg = cgEntries({ mantle: { status: 'error', reason: 'rate-limited' } });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'mantle') cg[chain] = freshCg(chain, '1');
    }
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.mantle?.status).toBe('fresh');
    if (merged.mantle?.status === 'fresh') {
      expect(merged.mantle.quote.source).toBe('DexScreener');
      expect(merged.mantle.quote.usdPrice).toBe('0.401');
    }
  });

  it('prices Fantom from CoinLore Sonic (S) and never reaches DexScreener', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.coinlore.net', body: coinLoreBatch() },
      { match: 'tokens/v1', body: [] },
    ]);
    const cg = cgEntries({ fantom: expiredCg('fantom', '0.02543177') });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'fantom') cg[chain] = freshCg(chain, '1');
    }
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.fantom?.status).toBe('fresh');
    if (merged.fantom?.status === 'fresh') {
      expect(merged.fantom.quote.source).toBe('CoinLore');
      expect(merged.fantom.quote.usdPrice).toBe('0.028313');
    }
    expect(calls.some((u) => u.includes('tokens/v1/fantom'))).toBe(false);
  });

  it('keeps the original CoinGecko entry when every fallback fails', async () => {
    const { fetchFn } = stubFetch([
      { match: 'tokens/v1/fantom', body: [], status: 200, throws: true },
    ]);
    const original = expiredCg('fantom', '0.02543177');
    const merged = await applyPriceFallbacks(
      fetchFn,
      cgEntries({ fantom: original }),
      NOW_MS,
    );
    expect(merged.fantom).toEqual(original);
  });

  it('prefers CoinLore over DexScreener when both could price the chain', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.coinlore.net', body: coinLoreBatch() },
      { match: 'tokens/v1/ethereum', body: [wethPair()] },
    ]);
    // Only ETH needs a fallback — every other chain is fresh, so no
    // other provider is called for any other chain either.
    const cg = cgEntries({ eth: { status: 'error', reason: 'network' } });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'eth') cg[chain] = freshCg(chain, '1');
    }
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.eth?.status).toBe('fresh');
    if (merged.eth?.status === 'fresh') {
      expect(merged.eth.quote.source).toBe('CoinLore');
      expect(merged.eth.quote.usdPrice).toBe('1779.75');
    }
    // CoinLore filled ETH, so no DexScreener call for it at all.
    expect(calls.some((u) => u.includes('tokens/v1'))).toBe(false);
  });

  // Deep Audit 2 (U-PRICE): the live 2026-12-05 case — CoinLore
  // served the ~4 Dec ETH close ($1,643.95) while the market had
  // fallen to ~$1,340. The cross-check replaces the stale CoinLore
  // quote with the live Coinbase ticker when they diverge > 5%.
  it('replaces a stale CoinLore ETH quote with the live Coinbase ticker', async () => {
    const { fetchFn } = stubFetch([
      {
        match: 'api.coinlore.net',
        body: [{ id: '80', price_usd: '1643.95' }],
      },
      { match: 'products/ETH-USD/ticker', body: { price: '1340.12' } },
    ]);
    const cg = cgEntries({ eth: { status: 'error', reason: 'rate-limited' } });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'eth') cg[chain] = freshCg(chain, '1');
    }
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.eth?.status).toBe('fresh');
    if (merged.eth?.status === 'fresh') {
      expect(merged.eth.quote.source).toBe('Coinbase');
      expect(merged.eth.quote.usdPrice).toBe('1340.12');
    }
  });

  it('keeps a CoinLore quote that agrees with Coinbase within 5%', async () => {
    const { fetchFn } = stubFetch([
      {
        match: 'api.coinlore.net',
        body: [{ id: '80', price_usd: '1340.12' }],
      },
      { match: 'products/ETH-USD/ticker', body: { price: '1338.79' } },
    ]);
    const cg = cgEntries({ eth: { status: 'error', reason: 'rate-limited' } });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'eth') cg[chain] = freshCg(chain, '1');
    }
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.eth?.status).toBe('fresh');
    if (merged.eth?.status === 'fresh') {
      expect(merged.eth.quote.source).toBe('CoinLore');
      expect(merged.eth.quote.usdPrice).toBe('1340.12');
    }
  });

  // Price-fix (2026-12-08): the fourteen chains in the DefiLlama map
  // are priced by DefiLlama when CoinGecko rate-limits. Polygon
  // (fix-feeds, 2026-12-08) joins them: its DexScreener leg returns
  // nothing here, so DefiLlama fills it like the other thirteen.
  // Lane E redo2 (2026-12-09) added Plasma, Stable and Provenance;
  // Lane B fix-deep-audit (2026-12-09) added Pharos.
  it('prices the fourteen DefiLlama chains when CoinGecko is rate-limited', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({
      fraxtal: errorEntry,
      velas: errorEntry,
      telos: errorEntry,
      songbird: errorEntry,
      rootstock: errorEntry,
      pulsechain: errorEntry,
      xdc: errorEntry,
      monad: errorEntry,
      zetachain: errorEntry,
      matic: errorEntry,
      plasma: errorEntry,
      stable: errorEntry,
      provenance: errorEntry,
      pharos: errorEntry,
    });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (!(DEFILLAMA_CHAINS as readonly string[]).includes(chain)) cg[chain] = freshCg(chain, '1');
    }
    const { fetchFn, calls } = stubFetch([
      { match: 'tokens/v1/polygon', body: [] },
      // R18 (2026-12-10): pulsechain has a DexScreener wrapped entry
      // now, so its leg runs first and returns nothing here.
      { match: 'tokens/v1/pulsechain', body: [] },
      { match: 'coins.llama.fi', body: defillamaBatch() },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    // One batched DefiLlama call prices all fourteen. Coinbase is also
    // called for Monad, ZetaChain, Plasma and Pharos (their second leg
    // — the stub throws for it, which the leg catches), but the merge
    // prefers DefiLlama, so the rows show the DefiLlama price. The
    // DexScreener WPOL call returns nothing, so DefiLlama fills
    // Polygon too; the PulseChain DexScreener call likewise returns
    // nothing, so DefiLlama fills it too.
    expect(calls).toHaveLength(7);
    expect(calls.some((u) => u.includes('coins.llama.fi'))).toBe(true);
    expect(calls.some((u) => u.includes('products/MON-USD/ticker'))).toBe(true);
    expect(calls.some((u) => u.includes('products/ZETA-USD/ticker'))).toBe(true);
    expect(calls.some((u) => u.includes('products/XPL-USD/ticker'))).toBe(true);
    expect(calls.some((u) => u.includes('products/PROS-USD/ticker'))).toBe(true);
    expect(calls.some((u) => u.includes('tokens/v1/polygon'))).toBe(true);
    for (const chain of DEFILLAMA_CHAINS) {
      expect(merged[chain]?.status).toBe('fresh');
      if (merged[chain]?.status === 'fresh') {
        expect(merged[chain].quote.source).toBe('DefiLlama');
      }
    }
    if (merged.pulsechain?.status === 'fresh') {
      expect(merged.pulsechain.quote.usdPrice).toBe('0.00000469');
    }
    if (merged.monad?.status === 'fresh') {
      expect(merged.monad.quote.usdPrice).toBe('0.00765259');
    }
    if (merged.zetachain?.status === 'fresh') {
      expect(merged.zetachain.quote.usdPrice).toBe('0.06405488');
    }
    if (merged.matic?.status === 'fresh') {
      expect(merged.matic.quote.usdPrice).toBe('0.060105489');
    }
    if (merged.plasma?.status === 'fresh') {
      expect(merged.plasma.quote.usdPrice).toBe('0.02406414');
    }
    if (merged.stable?.status === 'fresh') {
      expect(merged.stable.quote.usdPrice).toBe('0.999513');
    }
    if (merged.provenance?.status === 'fresh') {
      expect(merged.provenance.quote.usdPrice).toBe('0.00557733');
    }
    if (merged.pharos?.status === 'fresh') {
      expect(merged.pharos.quote.usdPrice).toBe('0.608502');
    }
  });

  it('keeps the honest CoinGecko error when DefiLlama is rate-limited too', async () => {
    const errorEntry: PriceEntry = { status: 'error', reason: 'rate-limited' };
    const cg = cgEntries({
      fraxtal: errorEntry,
      telos: errorEntry,
    });
    for (const chain of Object.keys(cg) as Array<keyof PriceMap>) {
      if (chain !== 'fraxtal' && chain !== 'telos') cg[chain] = freshCg(chain, '1');
    }
    const { fetchFn } = stubFetch([
      { match: 'coins.llama.fi', body: { error: 'slow down' }, status: 429 },
    ]);
    const merged = await applyPriceFallbacks(fetchFn, cg, NOW_MS);
    expect(merged.fraxtal).toEqual(errorEntry);
    expect(merged.telos).toEqual(errorEntry);
  });
});

describe('coinbaseDivergesFromCoinLore', () => {
  it('flags a 19% gap and passes a 1% gap', () => {
    expect(coinbaseDivergesFromCoinLore('1643.95', '1340.12')).toBe(true);
    expect(coinbaseDivergesFromCoinLore('1340.12', '1338.79')).toBe(false);
    expect(coinbaseDivergesFromCoinLore('100', '105')).toBe(false);
    expect(coinbaseDivergesFromCoinLore('100', '106')).toBe(true);
  });

  it('never flags an unparseable or non-positive comparison', () => {
    expect(coinbaseDivergesFromCoinLore('abc', '1340.12')).toBe(false);
    expect(coinbaseDivergesFromCoinLore('1643.95', '0')).toBe(false);
  });
});

// Chart reliability fix (2026-11-28): Coinbase candles as the
// chart fallback when CoinGecko rate-limits. Live shape, Coinbase
// /products/BTC-USD/candles, 2026-11-28: newest
// first, [time (seconds), low, high, open, close, volume]. Lane 2A:
// the granularity follows the window (hourly for 7D, six-hourly
// for 30D, daily beyond) — see coinbaseCandlesGranularity.
describe('parseCoinbaseCandles', () => {
  const DAY_S = 86_400;

  function candles(): unknown[][] {
    const nowSec = Math.floor(NOW_MS / 1000);
    const closes = [59000, 59500, 60000, 60500, 61000, 61500, 62000];
    return closes
      .map((close, index) => {
        const daysAgo = closes.length - 1 - index;
        return [
          nowSec - daysAgo * DAY_S,
          close - 100,
          close + 100,
          close - 50,
          close,
          1234,
        ];
      })
      .reverse();
  }

  it('plots daily closes oldest first from newest-first candles', () => {
    const result = parseCoinbaseCandles(candles(), NOW_MS);
    expect(result).toEqual({
      status: 'ok',
      source: 'Coinbase',
      points: [59000, 59500, 60000, 60500, 61000, 61500, 62000].map(
        (price, index) => ({
          timeMs: NOW_MS - (6 - index) * DAY_S * 1000,
          price,
        }),
      ),
    });
  });

  it('drops bad rows and candles outside the 7-day window', () => {
    const payload = [
      ...candles(),
      [NOW_MS / 1000 - 30 * DAY_S, 1, 2, 3, 58000, 1], // 30 days old
      ['bad', 1, 2, 3, 4, 5],
      [NOW_MS / 1000, 1, 2, 3, Number.NaN, 5],
      [NOW_MS / 1000, 1, 2, 3, 0, 5],
      [NOW_MS / 1000, 1, 2, 3],
    ];
    const result = parseCoinbaseCandles(payload, NOW_MS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.points).toHaveLength(7);
      expect(result.points.map((point) => point.price)).not.toContain(58000);
    }
  });

  it('reports unavailable for a NotFound payload or fewer than two points', () => {
    expect(parseCoinbaseCandles({ message: 'NotFound' }, NOW_MS)).toEqual({
      status: 'unavailable',
    });
    expect(parseCoinbaseCandles([], NOW_MS)).toEqual({
      status: 'unavailable',
    });
    expect(
      parseCoinbaseCandles(
        [[Math.floor(NOW_MS / 1000), 1, 2, 3, 60000, 1]],
        NOW_MS,
      ),
    ).toEqual({ status: 'unavailable' });
  });
});

describe('coinbaseCandlesGranularity', () => {
  it('is hourly for a week, six-hourly for a month, daily beyond', () => {
    expect(coinbaseCandlesGranularity(1)).toBe(3600);
    expect(coinbaseCandlesGranularity(7)).toBe(3600);
    expect(coinbaseCandlesGranularity(8)).toBe(21600);
    expect(coinbaseCandlesGranularity(30)).toBe(21600);
    expect(coinbaseCandlesGranularity(31)).toBe(86400);
    expect(coinbaseCandlesGranularity(365)).toBe(86400);
  });
});

describe('fetchCoinbaseChartHistory', () => {
  it('fetches BTC-USD hourly candles for the bitcoin id over 7 days', async () => {
    const nowSec = Math.floor(NOW_MS / 1000);
    const { fetchFn, calls } = stubFetch([
      {
        match: 'api.exchange.coinbase.com',
        body: [
          [nowSec, 59000, 60000, 59500, 59800, 10],
          [nowSec - 3600, 58000, 59500, 59000, 59200, 10],
        ],
      },
    ]);
    const result = await fetchCoinbaseChartHistory(fetchFn, 'bitcoin', 7, NOW_MS);
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe(
      'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=3600',
    );
    expect(result).toEqual({
      status: 'ok',
      source: 'Coinbase',
      points: [
        { timeMs: (nowSec - 3600) * 1000, price: 59200 },
        { timeMs: nowSec * 1000, price: 59800 },
      ],
    });
  });

  it('fetches six-hourly candles for 30 days and daily candles for a year', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'api.exchange.coinbase.com', body: [] },
    ]);
    await fetchCoinbaseChartHistory(fetchFn, 'bitcoin', 30, NOW_MS);
    expect(calls[0]).toBe(
      'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=21600',
    );
    await fetchCoinbaseChartHistory(fetchFn, 'bitcoin', 365, NOW_MS);
    expect(calls[1]).toBe(
      'https://api.exchange.coinbase.com/products/BTC-USD/candles?granularity=86400',
    );
  });

  it('does not fetch for an id with no mapped product', async () => {
    const { fetchFn, calls } = stubFetch([]);
    const result = await fetchCoinbaseChartHistory(fetchFn, 'fantom', 7, NOW_MS);
    expect(calls).toHaveLength(0);
    expect(result).toEqual({ status: 'unavailable' });
  });

  it('maps a 429 to a rate-limited chart error', async () => {
    const { fetchFn } = stubFetch([
      { match: 'api.exchange.coinbase.com', body: null, status: 429 },
    ]);
    const result = await fetchCoinbaseChartHistory(fetchFn, 'bitcoin', 7, NOW_MS);
    expect(result).toEqual({ status: 'error', reason: 'rate-limited' });
  });
});

// S4-02 (UI/UX REDO 2): Bitstamp OHLC as the second chart fallback,
// for the ids Coinbase has no candles for (usd-coin, tether).
// Live shape, Bitstamp /v2/ohlc/usdcusd/?step=300&limit=288,
// 2026-12-04: { data: { pair: 'USDC/USD', ohlc: [{ timestamp
// (string seconds), open, high, low, close, volume (strings) }] } },
// oldest first, 288 five-minute closes, CORS *. USDC-USD and
// USDC-USDT candles on Coinbase both 404; DAI/USD 404s on Bitstamp
// too, so dai stays unmapped. These tests FAIL until the Bitstamp
// leg exists.
describe('parseBitstampCandles', () => {
  function payload(): Record<string, unknown> {
    const nowSec = Math.floor(NOW_MS / 1000);
    const closes = ['0.99980', '0.99979', '0.99978'];
    const ohlc = closes.map((close, index) => ({
      timestamp: String(nowSec - (closes.length - 1 - index) * 300),
      open: close,
      high: close,
      low: close,
      close,
      volume: '100.00000',
    }));
    return { data: { pair: 'USDC/USD', ohlc } };
  }

  it('plots five-minute closes oldest first from the live shape', () => {
    const nowSec = Math.floor(NOW_MS / 1000);
    const result = parseBitstampCandles(payload(), NOW_MS, 1);
    expect(result).toEqual({
      status: 'ok',
      source: 'Bitstamp',
      points: ['0.99980', '0.99979', '0.99978'].map((price, index) => ({
        timeMs: (nowSec - (2 - index) * 300) * 1000,
        price: Number(price),
      })),
    });
  });

  it('drops bad rows and candles outside the 24-hour window', () => {
    const nowSec = Math.floor(NOW_MS / 1000);
    const base = payload().data as { ohlc: Record<string, unknown>[] };
    const ohlc = [
      ...base.ohlc,
      {
        timestamp: String(nowSec - 30 * 86_400),
        open: '0.5',
        high: '0.5',
        low: '0.5',
        close: '0.5',
        volume: '1',
      },
      {
        timestamp: 'bad',
        open: '1',
        high: '1',
        low: '1',
        close: '1',
        volume: '1',
      },
      {
        timestamp: String(nowSec),
        open: '1',
        high: '1',
        low: '1',
        close: 'NaN',
        volume: '1',
      },
      {
        timestamp: String(nowSec),
        open: '1',
        high: '1',
        low: '1',
        close: '0',
        volume: '1',
      },
    ];
    const result = parseBitstampCandles(
      { data: { pair: 'USDC/USD', ohlc } },
      NOW_MS,
      1,
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.points).toHaveLength(3);
      expect(result.points.map((point) => point.price)).not.toContain(0.5);
    }
  });

  it('reports unavailable for a non-object payload or fewer than two points', () => {
    expect(parseBitstampCandles(null, NOW_MS, 1)).toEqual({
      status: 'unavailable',
    });
    expect(parseBitstampCandles({ data: { pair: 'USDC/USD', ohlc: [] } }, NOW_MS, 1)).toEqual({
      status: 'unavailable',
    });
    const nowSec = Math.floor(NOW_MS / 1000);
    expect(
      parseBitstampCandles(
        {
          data: {
            pair: 'USDC/USD',
            ohlc: [
              {
                timestamp: String(nowSec),
                open: '0.99980',
                high: '0.99980',
                low: '0.99980',
                close: '0.99980',
                volume: '1',
              },
            ],
          },
        },
        NOW_MS,
        1,
      ),
    ).toEqual({ status: 'unavailable' });
  });
});

describe('bitstampCandlesStep', () => {
  it('is five-minute for a day, hourly for a week, six-hourly for a month, daily beyond', () => {
    expect(bitstampCandlesStep(1)).toBe(300);
    expect(bitstampCandlesStep(7)).toBe(3600);
    expect(bitstampCandlesStep(8)).toBe(21600);
    expect(bitstampCandlesStep(30)).toBe(21600);
    expect(bitstampCandlesStep(31)).toBe(86400);
    expect(bitstampCandlesStep(365)).toBe(86400);
  });
});

describe('bitstampCandlesLimit', () => {
  it('covers the window at the step without over-fetching', () => {
    expect(bitstampCandlesLimit(1)).toBe(288);
    expect(bitstampCandlesLimit(7)).toBe(168);
    expect(bitstampCandlesLimit(30)).toBe(120);
    expect(bitstampCandlesLimit(365)).toBe(365);
  });
});

describe('fetchBitstampChartHistory', () => {
  function ohlcPayload(): Record<string, unknown> {
    const nowSec = Math.floor(NOW_MS / 1000);
    return {
      data: {
        pair: 'USDC/USD',
        ohlc: [
          {
            timestamp: String(nowSec),
            open: '0.99980',
            high: '0.99980',
            low: '0.99980',
            close: '0.99980',
            volume: '10.00000',
          },
          {
            timestamp: String(nowSec - 300),
            open: '0.99979',
            high: '0.99979',
            low: '0.99979',
            close: '0.99979',
            volume: '10.00000',
          },
        ],
      },
    };
  }

  it('fetches USDC/USD five-minute candles for the usd-coin id over 1 day', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'www.bitstamp.net', body: ohlcPayload() },
    ]);
    const result = await fetchBitstampChartHistory(fetchFn, 'usd-coin', 1, NOW_MS);
    expect(calls).toHaveLength(1);
    expect(calls[0]).toBe(
      'https://www.bitstamp.net/api/v2/ohlc/usdcusd/?step=300&limit=288',
    );
    expect(result).toEqual({
      status: 'ok',
      source: 'Bitstamp',
      points: [
        {
          timeMs: (Math.floor(NOW_MS / 1000) - 300) * 1000,
          price: 0.99979,
        },
        { timeMs: Math.floor(NOW_MS / 1000) * 1000, price: 0.9998 },
      ],
    });
  });

  it('fetches hourly candles for 7 days for the tether id', async () => {
    const { fetchFn, calls } = stubFetch([
      { match: 'www.bitstamp.net', body: ohlcPayload() },
    ]);
    const result = await fetchBitstampChartHistory(fetchFn, 'tether', 7, NOW_MS);
    expect(calls[0]).toBe(
      'https://www.bitstamp.net/api/v2/ohlc/usdtusd/?step=3600&limit=168',
    );
    expect(result.status).toBe('ok');
  });

  it('does not fetch for an id with no mapped pair', async () => {
    const { fetchFn, calls } = stubFetch([]);
    const result = await fetchBitstampChartHistory(fetchFn, 'bitcoin', 1, NOW_MS);
    expect(calls).toHaveLength(0);
    expect(result).toEqual({ status: 'unavailable' });
  });

  it('maps a 429 to a rate-limited chart error', async () => {
    const { fetchFn } = stubFetch([
      { match: 'www.bitstamp.net', body: null, status: 429 },
    ]);
    const result = await fetchBitstampChartHistory(fetchFn, 'usd-coin', 1, NOW_MS);
    expect(result).toEqual({ status: 'error', reason: 'rate-limited' });
  });
});
