// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter, Route, Routes } from 'react-router';
import { AssetDetailScreen } from './asset-detail';
import { useWallet } from '../state/wallet-context';
import { usePrices } from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import { availableFor, chainConfig } from '../wallet/chains';
import { getRecentTokenActivity } from '../wallet/tracker';
import type { ChainId } from '../engine/boundary';
import type { BalanceState, HistoryState } from '../state/wallet-context';

vi.mock('../state/wallet-context', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../state/wallet-context')>()),
  useWallet: vi.fn(),
}));

vi.mock('../wallet/prices', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../wallet/prices')>()),
  usePrices: vi.fn(),
}));

vi.mock('../wallet/token-prices', async (importOriginal) => {
  // Lane 1: the token price feed is stubbed idle — the detail tests
  // assert the header, never a live price, and the token route must
  // not fire real network calls from the test. The real module stays
  // underneath, so the grouped detail's fiat helpers
  // (fiatValueForTokenBalance) keep working.
  const actual = await importOriginal<typeof import('../wallet/token-prices')>();
  return {
    ...actual,
    // Deep Audit 3 (A-N1): a vi.fn so a test can drive the feed's
    // status (loading vs settled) — the default stays idle + empty.
    useTokenPrices: vi.fn(() => ({
      state: { status: 'idle', entries: {} },
      refresh: vi.fn(),
    })),
  };
});

vi.mock('../wallet/chains', async (importOriginal) => {
  // P1 (Lane S1): the import graph loads the shared chain picker,
  // which reads SUPPORTED_CHAINS at module level — the mock must
  // carry the real module underneath the stubbed helpers.
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: vi.fn(),
    // Lane P2-C: asset-detail now imports swap-providers, which
    // computes COMPARE_CHAINS at module load by calling chainConfig
    // for every supported chain — the mock must answer before any
    // beforeEach runs, so it defaults to the real registry (the
    // per-test stub below still overrides it).
    chainConfig: vi.fn((chain: ChainId) => actual.chainConfig(chain)),
  };
});

// Lane 4 (UX-major, data): the lazy chart is stubbed here so the
// detail tests never fire a live CoinGecko market-chart fetch; the
// chart's own states are covered by price-chart.test.tsx
// (TEST-DATA-006). Calls are recorded so the grouped detail can
// assert which CoinGecko id its chart receives (Deep Audit 2, A UG-1).
const priceChartCalls = vi.hoisted(
  () => [] as Array<{ coingeckoId: string | null; label: string }>,
);
vi.mock('./price-chart', () => ({
  PriceChart: (props: { coingeckoId: string | null; label: string }) => {
    priceChartCalls.push(props);
    return null;
  },
}));

// F5 (polish, D6): the token-history direct fetch is stubbed — the
// detail tests never fire a live indexer call. The default answers
// an empty history (the same text the live tests saw); the D6 test
// below overrides it with a 429 to pin the human error sentence.
vi.mock('../wallet/tracker', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/tracker')>();
  const okEmpty = {
    status: 'ok',
    data: [],
    source: 'etherscan',
  } as unknown as Awaited<ReturnType<typeof actual.getRecentTokenActivity>>;
  return {
    ...actual,
    getRecentTokenActivity: vi.fn(async () => okEmpty),
    getRecentActivity: vi.fn(async () => okEmpty),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const CHAINS = {
  btc: { displayName: 'Bitcoin', symbol: 'BTC' },
  eth: { displayName: 'Ethereum', symbol: 'ETH' },
  trx: { displayName: 'TRON', symbol: 'TRX' },
  ton: { displayName: 'TON', symbol: 'TON' },
  sol: {
    displayName: 'Solana',
    symbol: 'SOL',
    // S4-01: the derivation section falls back to the registry
    // pathFor for chains outside DERIVATION_PATHS (sol) — the stub
    // carries Solana's standard path shape so a sol detail mounts.
    pathFor: (account: number, index: number) =>
      `m/44'/501'/${account}'/0/${index}`,
  },
  bsc: { displayName: 'BNB Smart Chain', symbol: 'BNB' },
  matic: { displayName: 'Polygon', symbol: 'POL' },
  arb: { displayName: 'Arbitrum One', symbol: 'ETH' },
  op: { displayName: 'OP Mainnet', symbol: 'ETH' },
  base: { displayName: 'Base', symbol: 'ETH' },
  avax: { displayName: 'Avalanche C-Chain', symbol: 'AVAX' },
  gnosis: { displayName: 'Gnosis', symbol: 'XDAI' },
  celo: { displayName: 'Celo', symbol: 'CELO' },
  linea: { displayName: 'Linea', symbol: 'ETH' },
  mantle: { displayName: 'Mantle', symbol: 'MNT' },
  scroll: { displayName: 'Scroll', symbol: 'ETH' },
  opbnb: { displayName: 'opBNB', symbol: 'BNB' },
  metis: { displayName: 'Metis', symbol: 'METIS' },
  aurora: { displayName: 'Aurora', symbol: 'ETH' },
  fantom: { displayName: 'Fantom', symbol: 'FTM' },
  ltc: { displayName: 'Litecoin', symbol: 'LTC' },
  doge: { displayName: 'Dogecoin', symbol: 'DOGE' },
  // Lane P2-C: a chain no swap provider covers, for the disabled-Swap
  // test — pathFor is the real registry shape (the mock's other
  // entries omit it only because DERIVATION_PATHS covers them).
  cosmos: {
    displayName: 'Cosmos',
    symbol: 'ATOM',
    pathFor: (account: number, index: number) =>
      `m/44'/118'/${account}'/0/${index}`,
  },
} as const;

type ChainKey = keyof typeof CHAINS;

function perChain<T>(value: T): Record<ChainKey, T> {
  return { btc: value, eth: value, trx: value, ton: value, sol: value, bsc: value, matic: value, arb: value, op: value, base: value, avax: value, gnosis: value, celo: value, linea: value, mantle: value, scroll: value, opbnb: value, metis: value, aurora: value, fantom: value, ltc: value, doge: value, cosmos: value };
}

const unavailablePrices = perChain({ status: 'unavailable', reason: 'missing' } as const);

function setPrices(
  entries: Record<ChainKey, unknown>,
  status: 'ready' | 'loading' = 'ready',
): void {
  vi.mocked(usePrices).mockReturnValue({
    state: { status, entries, lastFetchedAtMs: Date.now() },
    refresh: vi.fn(),
  } as unknown as ReturnType<typeof usePrices>);
}

// Deep Audit 3 (A-N1): drives the mocked token feed's status, so a
// test can pin loading vs settled. beforeEach resets it to idle.
function setTokenPrices(
  state: { status: 'idle' | 'loading' | 'ready'; entries: Record<string, unknown> },
): void {
  vi.mocked(useTokenPrices).mockReturnValue({
    state: { ...state, lastFetchedAtMs: Date.now() },
    refresh: vi.fn(),
  } as unknown as ReturnType<typeof useTokenPrices>);
}

function setWallet(
  balances: Record<ChainKey, BalanceState>,
  history: Record<ChainKey, HistoryState>,
  overrides?: {
    vaultAddresses?: Record<ChainKey, string[]>;
    addresses?: Record<ChainKey, { index: number; address: string }[]>;
    uiState?: Record<ChainKey, string>;
    xpubs?: Record<string, { xpub: string } | null>;
    vaultState?: 'locked' | 'unlocked' | 'no-vault';
    refreshChain?: () => Promise<void>;
    refreshBalances?: () => Promise<void>;
    refreshHistory?: () => Promise<void>;
  },
): void {
  vi.mocked(useWallet).mockReturnValue({
    xpubs: overrides?.xpubs ?? {
      eth: { xpub: 'xpub6TestWallet1234567890abcdef' },
      btc: null,
      trx: null,
      ton: null,
    },
    addresses: overrides?.addresses ?? perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
    vaultAddresses: overrides?.vaultAddresses ?? perChain([] as string[]),
    vaultState: overrides?.vaultState ?? 'unlocked',
    hydrating: false,
    uiState: (overrides?.uiState ?? perChain('loaded')) as unknown as Record<ChainKey, never>,
    errors: perChain(null),
    balances,
    history,
    refreshChain: overrides?.refreshChain ?? vi.fn(async () => {}),
    refreshBalances: overrides?.refreshBalances ?? vi.fn(async () => {}),
    refreshHistory: overrides?.refreshHistory ?? vi.fn(async () => {}),
    setSelectedChain: vi.fn(),
  } as unknown as ReturnType<typeof useWallet>);
}

async function mountScreen(path: string) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/assets/:chain" element={<AssetDetailScreen />} />
          <Route path="/assets/:chain/:token" element={<AssetDetailScreen />} />
        </Routes>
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

beforeEach(() => {
  vi.clearAllMocks();
  // Iteration 29: the detail reads evmChainId and capabilities
  // (balance-only label, Send/Payment gating) and availableFor
  // (payable set via payment-chains). The stub chains carry
  // neither, so answer with the real shapes: EVM stubs are EVM,
  // Cosmos is balance-only, the rest are balance+history.
  const EVM_STUBS = new Set([
    'eth', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'gnosis',
    'celo', 'linea', 'mantle', 'scroll', 'opbnb', 'metis',
    'aurora', 'fantom',
  ]);
  const configCache = new Map<string, unknown>();
  vi.mocked(chainConfig).mockImplementation((chain: ChainId) => {
    // Stable identity per chain: effects depend on config, and a
    // fresh object per call would re-run them on every render.
    if (!configCache.has(chain)) {
      configCache.set(chain, {
        ...CHAINS[chain as ChainKey],
        evmChainId: EVM_STUBS.has(chain) ? 1 : null,
        capabilities: {
          balance: { status: 'verified' },
          history: { status: chain === 'cosmos' ? 'blocked' : 'verified' },
        },
      });
    }
    return configCache.get(chain) as ReturnType<typeof chainConfig>;
  });
  vi.mocked(availableFor).mockImplementation(
    (capability: string) =>
      (Object.keys(CHAINS) as ChainKey[]).filter(
        (chain) => capability !== 'history' || chain !== 'cosmos',
      ) as ReturnType<typeof availableFor>,
  );
  setPrices(unavailablePrices);
  setTokenPrices({ status: 'idle', entries: {} });
  // S4-01: the Market data section fetches /coins/markets on mount
  // — the default answers it, so no test fires a live CoinGecko
  // call and the section renders fixture figures. Tests that need
  // another answer re-stub fetch themselves.
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => marketsFixture(),
      headers: { get: () => null },
    })),
  );
});

afterEach(() => {
  vi.unstubAllGlobals();
});

// S4-01: the /coins/markets entry the default fetch stub answers
// with — USDC-shaped figures, so the Market data rows are
// distinguishable from the chart's BTC-shaped fixtures elsewhere.
function marketsFixture() {
  return [
    {
      id: 'usd-coin',
      current_price: 0.9993,
      high_24h: 1.0,
      low_24h: 0.9989,
      total_volume: 1234567890,
      market_cap: 50000000000,
      ath: 1.17,
      atl: 0.8774,
      circulating_supply: 50000000000,
      total_supply: 50000000000,
      price_change_percentage_24h: -0.02,
      price_change_percentage_7d_in_currency: 0.01,
      price_change_percentage_30d_in_currency: -0.15,
      price_change_percentage_1y_in_currency: 0.05,
    },
  ];
}

async function flush() {
  // Microtask ticks for the market-stats fetch chain.
  await act(async () => {
    for (let index = 0; index < 8; index += 1) {
      await Promise.resolve();
    }
  });
}

const emptyHistory: HistoryState = { status: 'empty', txs: [] };

describe('asset detail screen', () => {
  it('shows the real balance and the top transactions', async () => {
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        eth: { xpub: 'xpub6TestWallet1234567890abcdef' },
        btc: null,
        trx: null,
        ton: null,
      },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      history: {
        ...perChain(emptyHistory),
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'in',
              amountBaseUnits: '1000000000000000000',
              counterparty: '0xSender',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
      },
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    // Live per-unit price for ETH: the Details block shows it, never invented.
    setPrices({
      ...unavailablePrices,
      eth: {
        status: 'fresh',
        quote: {
          chain: 'eth',
          assetId: 'eip155:1/slip44:60',
          providerAssetId: 'ethereum',
          usdPrice: '2000',
          providerUpdatedAtMs: Date.now(),
          fetchedAtMs: Date.now(),
          source: 'CoinGecko',
        },
      },
    });
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('1.5 ETH');
      expect(mounted.div.textContent).toContain('Received');
      // Lane 2: the row shows the counterparty, not the hash — the
      // hash lives one tap away on the detail screen, via this link.
      expect(
        mounted.div.querySelector('a[href="/transactions/0xabc"]'),
      ).not.toBeNull();
      expect(mounted.div.textContent).not.toContain('Demo balance');
      // The live per-unit price renders in the Details block.
      expect(mounted.div.textContent).toContain('$2,000.00');
      expect(mounted.div.textContent).not.toContain('per ETH');
      // Lane 2: the hero shows the holding's fiat value (1.5 ETH at
      // $2,000), not just the native amount — the same live feed as
      // the rows, so the number cannot disagree with the list.
      expect(mounted.div.textContent).toContain('$3,000.00');
      // Lane 2: the Details card carries the receiving address with
      // a copy button, and the history block links to the full list.
      expect(mounted.div.querySelector('button[aria-label="Copy address"]')).not.toBeNull();
      expect(mounted.div.textContent).toContain('View all');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows an exact zero balance and the empty history state', async () => {
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        btc: { status: 'zero', value: '0' },
      },
      perChain(emptyHistory),
    );
    const mounted = await mountScreen('/assets/btc');
    try {
      expect(mounted.div.textContent).toContain('0 BTC');
      // C-7: the redundant "Zero balance" line is gone — "0 BTC" +
      // "$0.00" already say it.
      expect(mounted.div.textContent).not.toContain('Zero balance');
      // Lane 2: a genuine zero is worth $0.00 in the hero too.
      expect(mounted.div.textContent).toContain('$0.00');
      expect(mounted.div.textContent).toContain('No transactions yet.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a spaced zero TON heading and a Send button for TON', async () => {
    // F5 (polish, D5): at an exact zero the Send button is disabled
    // with the reason — never a live link to a Send that can only
    // dead-end at amount entry. The mock is a vault view (a vault
    // address for TON), so the disable reason is the zero balance,
    // not watch-only.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        ton: { status: 'zero', value: '0' },
      },
      perChain(emptyHistory),
      {
        vaultAddresses: {
          ...perChain([] as string[]),
          ton: ['0x2222222222222222222222222222222222222222'],
        },
      },
    );
    const mounted = await mountScreen('/assets/ton');
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('0 TON');
      expect(text).not.toContain('0TON');
      expect(text).not.toContain('0BTC');
      const send = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Send',
      ) as HTMLButtonElement | undefined;
      expect(send).not.toBeUndefined();
      expect(send?.disabled).toBe(true);
      expect(send?.getAttribute('aria-label')).toBe(
        'Send — Nothing to send — this wallet holds 0 TON',
      );
      const receive = mounted.div.querySelector('a[href="/receive?chain=ton"]');
      expect(receive).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows unavailable, never zero, on a failed balance fetch', async () => {
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'error', reason: 'boom' },
      },
      perChain(emptyHistory),
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('Unavailable');
      // Machine-readable reasons never reach the UI: no raw code, only
      // the human sentence.
      expect(mounted.div.textContent).not.toContain('boom');
      expect(mounted.div.textContent).toContain('Please try again later.');
      expect(mounted.div.textContent).not.toContain('1.5 ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('never shows the raw history reason', async () => {
    // The ETH failure keeps its block (and its Retry) only because the
    // chain has a retained transaction: a failed fetch with no known
    // activity reads as the empty state instead.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      {
        ...perChain(emptyHistory),
        eth: {
          status: 'error',
          reason: 'no-adapter',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'in',
              amountBaseUnits: '1000000000000000000',
              counterparty: '0xSender',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
      },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('Could not load.');
      expect(mounted.div.textContent).not.toContain('no-adapter');
      expect(mounted.div.textContent).toContain(
        'Transaction history is not connected for this chain yet.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a vault address instead of "No wallet imported"', async () => {
    setWallet(
      perChain({ status: 'unavailable', reason: 'no-adapter' }),
      perChain(emptyHistory),
      {
        vaultAddresses: {
          ...perChain([] as string[]),
          eth: ['0x27Ef5cDBe01777D62438AfFeb695e33fC2335979'],
        },
        addresses: perChain([] as { index: number; address: string }[]),
        uiState: perChain('empty'),
        xpubs: { eth: null, btc: null, trx: null, ton: null },
      },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).not.toContain('No wallet imported for this chain');
      expect(mounted.div.textContent).toContain('0x27Ef5cDBe01777D62438AfFeb695e33fC2335979');
      // Lane X (Lane D #56): the import-source card is a Derivation
      // disclosure now — the vault address shows under "Address".
      expect(mounted.div.textContent).toContain('Address');
    } finally {
      await mounted.cleanup();
    }
  });

  it('while locked, an unavailable balance offers Unlock instead of a dead Retry', async () => {
    // While the vault is locked there is no derived address in state,
    // so a balance refetch can only fail again with no-address.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'error', reason: 'no-address' },
      },
      perChain(emptyHistory),
      { vaultState: 'locked' },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('Locked');
      expect(mounted.div.textContent).not.toContain('Not imported');
      expect(mounted.div.textContent).not.toContain('No wallet for this chain');
      expect(mounted.div.textContent).not.toContain('No address is available');
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(0);
      expect(mounted.div.textContent).toContain('Locked. Unlock to see balances.');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('retries an unavailable balance while unlocked', async () => {
    const mockRefreshBalances = vi.fn(async () => {});
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'error', reason: 'rpc-error' },
      },
      perChain(emptyHistory),
      { vaultState: 'unlocked', refreshBalances: mockRefreshBalances },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      // The mount effect already called refreshBalances once; clear it
      // so the click below is the only call counted.
      mockRefreshBalances.mockClear();
      const retry = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Retry',
      ) as HTMLButtonElement;
      expect(retry).not.toBeUndefined();
      await act(async () => {
        retry.click();
      });
      expect(mockRefreshBalances).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('while unlocked, a no-adapter balance shows no Retry', async () => {
    // Lane C (C-5): a chain with no balance adapter can never succeed
    // on refresh, so the balance section shows "Balance unavailable"
    // with no Retry — the same as the dashboard rows.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'unavailable', reason: 'no-adapter' },
      },
      perChain(emptyHistory),
      { vaultState: 'unlocked' },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('Unavailable');
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(0);
    } finally {
      await mounted.cleanup();
    }
  });

  it('while locked, unavailable history offers Unlock instead of a dead Retry', async () => {
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      {
        ...perChain(emptyHistory),
        eth: { status: 'error', reason: 'no-address', txs: [] },
      },
      { vaultState: 'locked' },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('History is hidden while the wallet is locked.');
      expect(mounted.div.textContent).not.toContain('No address is available');
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(0);
      expect(mounted.div.textContent).toContain('Locked. Unlock to see activity.');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('names a failed history fetch with Retry instead of the empty state (1B-F27)', async () => {
    const refreshHistory = vi.fn(async () => {});
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      {
        ...perChain(emptyHistory),
        eth: { status: 'error', reason: 'rpc-error', txs: [] },
      },
      { refreshHistory },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      // A failed fetch with no cached txs is not a genuinely empty
      // chain — the user must be able to tell the two apart.
      expect(mounted.div.textContent).toContain('Could not load.');
      expect(mounted.div.textContent).not.toContain(
        'No transactions yet.',
      );
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(1);
      await act(async () => {
        retryButtons[0]?.click();
      });
      expect(refreshHistory).toHaveBeenCalledWith({ force: true });
    } finally {
      await mounted.cleanup();
    }
  });

  it('while locked, the sticky Refresh is replaced by Unlock', async () => {
    // Same class as the dead Retry: while the vault is locked there is no
    // derived address in state, so refreshAll can only fail again with
    // no-address. The sticky bar must offer Unlock instead of Refresh.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'error', reason: 'no-address' },
      },
      perChain(emptyHistory),
      { vaultState: 'locked' },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      const refreshButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Refresh',
      );
      expect(refreshButtons).toHaveLength(0);
      const sticky = mounted.div.querySelector('.sticky');
      expect(sticky).not.toBeNull();
      expect(sticky?.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('while unlocked, the sticky Refresh calls refreshAll', async () => {
    const mockRefreshChain = vi.fn(async () => {});
    const mockRefreshBalances = vi.fn(async () => {});
    const mockRefreshHistory = vi.fn(async () => {});
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      perChain(emptyHistory),
      {
        vaultState: 'unlocked',
        refreshChain: mockRefreshChain,
        refreshBalances: mockRefreshBalances,
        refreshHistory: mockRefreshHistory,
      },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      // The mount effect already called all three once; clear it so the
      // click below is the only call counted.
      mockRefreshChain.mockClear();
      mockRefreshBalances.mockClear();
      mockRefreshHistory.mockClear();
      const refresh = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Refresh',
      ) as HTMLButtonElement;
      expect(refresh).not.toBeUndefined();
      await act(async () => {
        refresh.click();
      });
      expect(mockRefreshChain).toHaveBeenCalledTimes(1);
      expect(mockRefreshBalances).toHaveBeenCalledTimes(1);
      expect(mockRefreshHistory).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps the sticky Refresh when there is no vault', async () => {
    // Watch-only xpubs can still load with no vault, so Refresh stays.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      perChain(emptyHistory),
      { vaultState: 'no-vault' },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      const refreshButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Refresh',
      );
      expect(refreshButtons).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the truncated import-source xpub on a native chain detail', async () => {
    // T1-12: Lane X #56 deleted the only truncated-xpub display; the
    // row is restored inside the Import source & derivation disclosure
    // on the native chain detail (token routes do not render it).
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      perChain(emptyHistory),
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('xpub6TestWal…90abcdef');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no verification mark on a token detail header', async () => {
    // §5.3 (U2a): the mark is gone from the detail too — USDC is a
    // curated default, and the header is the bare title now. The
    // mark lives only in the Add Token flow.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      const heading = mounted.div.querySelector('h1');
      expect(heading?.textContent).toContain('USDC');
      // §5.3 (U2a): no Verified mark, no Unverified text, no rule
      // paragraph — the detail shows the contract, not a verdict.
      expect(heading?.textContent).not.toContain('Verified');
      expect(heading?.textContent).not.toContain('Unverified');
      expect(heading?.textContent).not.toContain('(Curated list)');
      expect(mounted.div.textContent).not.toContain(
        "Verified means this token is on Bawa's curated list",
      );
      expect(mounted.div.textContent).not.toContain(
        'This one is verified by Curated list.',
      );
      expect(mounted.div.textContent).not.toContain(
        "Unverified — this token is not on Bawa's curated list",
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a Remove control for a user-added token, not for a default token', async () => {
    // Lane C §6b fix: the Remove control exists only on a custom
    // token's detail — the curated defaults can never be removed.
    const customToken = {
      chain: 'eth',
      contract: '0x7Fc66500c84A76Ad7e9c93437bFc5Ac33E2DDaE9',
      name: 'Aave Token',
      symbol: 'AAVE',
      decimals: 18,
      coingeckoId: 'aave',
      addedAtMs: 1,
    };
    const baseWallet = {
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      tokenBalances: {
        'eth:0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9': {
          status: 'zero',
          value: '0',
        },
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    };
    vi.mocked(useWallet).mockReturnValue({
      ...baseWallet,
      customTokens: [customToken],
      removeCustomToken: vi.fn(() => ({ ok: true as const })),
    } as unknown as ReturnType<typeof useWallet>);
    const customMounted = await mountScreen(
      '/assets/eth/0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9',
    );
    try {
      const removeButton = [...customMounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Remove token',
      );
      expect(removeButton).not.toBeUndefined();
    } finally {
      await customMounted.cleanup();
    }
    vi.mocked(useWallet).mockReturnValue({
      ...baseWallet,
      customTokens: [],
      removeCustomToken: vi.fn(() => ({ ok: true as const })),
    } as unknown as ReturnType<typeof useWallet>);
    const defaultMounted = await mountScreen('/assets/eth/usdc');
    try {
      const removeButton = [...defaultMounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Remove token',
      );
      expect(removeButton).toBeUndefined();
    } finally {
      await defaultMounted.cleanup();
    }
  });

  it('removes a user-added token on the second tap and leaves the detail', async () => {
    // Lane C §6b fix: first tap arms ("Tap again to remove"), second
    // tap removes via the wallet context and navigates to /assets.
    const mockRemoveCustomToken = vi.fn(() => ({ ok: true as const }));
    const customToken = {
      chain: 'eth',
      contract: '0x7Fc66500c84A76Ad7e9c93437bFc5Ac33E2DDaE9',
      name: 'Aave Token',
      symbol: 'AAVE',
      decimals: 18,
      coingeckoId: 'aave',
      addedAtMs: 1,
    };
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [customToken],
      tokenBalances: {
        'eth:0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
      removeCustomToken: mockRemoveCustomToken,
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen(
      '/assets/eth/0x7fc66500c84a76ad7e9c93437bfc5ac33e2ddae9',
    );
    try {
      const findRemove = () =>
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) =>
            candidate.textContent === 'Remove token' ||
            candidate.textContent === 'Tap again to remove',
        ) as HTMLButtonElement;
      const first = findRemove();
      expect(first).not.toBeUndefined();
      expect(first.textContent).toBe('Remove token');
      await act(async () => {
        first.click();
      });
      expect(mockRemoveCustomToken).not.toHaveBeenCalled();
      const armed = findRemove();
      expect(armed.textContent).toBe('Tap again to remove');
      await act(async () => {
        armed.click();
      });
      expect(mockRemoveCustomToken).toHaveBeenCalledTimes(1);
      expect(mockRemoveCustomToken).toHaveBeenCalledWith(
        'eth',
        '0x7Fc66500c84A76Ad7e9c93437bFc5Ac33E2DDaE9',
      );
      // Navigated to /assets, which has no route in this harness —
      // the detail screen is gone.
      expect(mounted.div.querySelector('h1')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no verification mark on an unlisted token detail header', async () => {
    // §5.3 (U2a): a user-added token with no CoinGecko listing says
    // nothing about verification on its detail header — the mark
    // lives only in the Add Token flow.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [
        {
          chain: 'eth',
          contract: '0x00000000000000000000000000000000000000A1',
          name: 'Unlisted Token',
          symbol: 'UNL',
          decimals: 18,
          coingeckoId: null,
          addedAtMs: 1,
        },
      ],
      tokenBalances: {
        'eth:0x00000000000000000000000000000000000000a1': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen(
      '/assets/eth/0x00000000000000000000000000000000000000a1',
    );
    try {
      const heading = mounted.div.querySelector('h1');
      expect(heading?.textContent).toContain('UNL');
      // §5.3 (U2a): no mark on the header, no rule paragraph.
      expect(heading?.textContent).not.toContain('Unverified');
      expect(heading?.textContent).not.toContain('Verified');
      expect(mounted.div.textContent).not.toContain(
        "Unverified — this token is not on Bawa's curated list",
      );
    } finally {
      await mounted.cleanup();
    }
  });

  // TEST-DATA-009 (rule: the 24 h movement shows next to the holding
  // when the feed sent one, and is omitted — never 0.00% — when it
  // did not).
  it('shows the 24h movement when the feed sent one, and omits it otherwise', async () => {
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1000000000000000000' },
      },
      perChain(emptyHistory),
    );
    setPrices({
      ...unavailablePrices,
      eth: {
        status: 'fresh',
        quote: {
          chain: 'eth',
          assetId: 'eip155:1/slip44:60',
          providerAssetId: 'ethereum',
          usdPrice: '2000',
          providerUpdatedAtMs: Date.now(),
          fetchedAtMs: Date.now(),
          source: 'CoinGecko',
          change24hPct: 2.5,
        },
      },
    });
    const mounted = await mountScreen('/assets/eth');
    try {
      // S2: the 24h line carries the direction glyph (▲ up) as well
      // as the sign — the same rule S1 put on the asset rows.
      expect(mounted.div.textContent).toContain('24h +2.50%');
    } finally {
      await mounted.cleanup();
    }
    setPrices({
      ...unavailablePrices,
      eth: {
        status: 'fresh',
        quote: {
          chain: 'eth',
          assetId: 'eip155:1/slip44:60',
          providerAssetId: 'ethereum',
          usdPrice: '2000',
          providerUpdatedAtMs: Date.now(),
          fetchedAtMs: Date.now(),
          source: 'CoinGecko',
        },
      },
    });
    const mountedWithout = await mountScreen('/assets/eth');
    try {
      // S4-01: the Market data section now carries its own '24h
      // change' row from /coins/markets, so the no-change assertion
      // scopes to the hero card — the hero's 24h line itself must
      // still be omitted, never a fabricated 0.00%.
      const heroCard = mountedWithout.div
        .querySelector('h1')
        ?.closest('div.rounded-flat-lg');
      expect(heroCard?.textContent).not.toContain('24h');
      expect(mountedWithout.div.textContent).not.toContain('24h 0.00%');
    } finally {
      await mountedWithout.cleanup();
    }
  });

  it('stacks Details and activity above addresses in one column (S1)', async () => {
    // S1 (single-column stacked): Details, Recent transactions, Derived
    // addresses and the import source stack full-width, one below
    // another, at every width - no right column. The sticky bar itself
    // is not part of the stack: it stays full-width above it.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      {
        ...perChain(emptyHistory),
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'in',
              amountBaseUnits: '1000000000000000000',
              counterparty: '0xSender',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
      },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      const details = mounted.div.querySelector('#asset-details-heading');
      expect(details).not.toBeNull();
      const grid = details?.closest('section')?.parentElement
        ?.parentElement as Element | null;
      expect(grid?.className).toContain('space-y-8');
      expect(grid?.className).not.toContain('lg:grid');
      expect(grid?.className).not.toContain('lg:grid-cols-2');
      // S1: the wrapper is a vertical stack at every width, with no
      // grid class at all.
      expect(grid?.className).not.toMatch(/(^|\s)grid-cols-2(\s|$)/);
      expect(grid?.className).not.toMatch(/(^|\s)grid(\s|$)/);
      // The sticky actions bar sits outside the stack, above it.
      const sticky = mounted.div.querySelector('.sticky');
      expect(sticky).not.toBeNull();
      expect(grid?.contains(sticky)).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });

  it('carries the native asset to Send, Receive and Swap', async () => {
    // Lane P2-C (F7/F8): the detail owns its actions — the links
    // carry the asset, so Send lands on the amount form and Receive
    // on the QR with it pre-selected, and Swap opens on the From side.
    // F5 (polish, D1): the mock is a vault view (a vault address for
    // ETH) — a watched view disables Send/Swap, so the links only
    // exist for the wallet being viewed.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      {
        ...perChain(emptyHistory),
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'in',
              amountBaseUnits: '1000000000000000000',
              counterparty: '0xSender',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
      },
      {
        vaultAddresses: {
          ...perChain([] as string[]),
          eth: ['0x27Ef5cDBe01777D62438AfFeb695e33fC2335979'],
        },
      },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      const send = mounted.div.querySelector('a[href="/send?chain=eth"]');
      expect(send).not.toBeNull();
      expect(send?.textContent).toContain('Send');
      const receive = mounted.div.querySelector('a[href="/receive?chain=eth"]');
      expect(receive).not.toBeNull();
      expect(receive?.textContent).toContain('Receive');
      const swap = mounted.div.querySelector('a[href="/swap?from=eth"]');
      expect(swap).not.toBeNull();
      expect(swap?.textContent).toContain('Swap');
    } finally {
      await mounted.cleanup();
    }
  });

  it('carries a token to Send, Receive and Swap with its slug', async () => {
    // Lane P2-C (F7/F8): a token detail gets Send too — the old
    // "No Send for tokens" guard was stale (token sends exist) — and
    // all three links carry the token slug, not just the chain.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      // F5 (polish, D1): a vault address for ETH, so this is a vault
      // view — a watched view disables Send/Swap. The USDC balance
      // is non-zero, so the D5 zero-disable does not apply either:
      // this test pins that the links carry the token slug.
      vaultAddresses: {
        ...perChain([] as string[]),
        eth: ['0x27Ef5cDBe01777D62438AfFeb695e33fC2335979'],
      },
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'available',
          value: '1000000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      expect(mounted.div.querySelector('a[href="/send?chain=eth&token=usdc"]')).not.toBeNull();
      expect(mounted.div.querySelector('a[href="/receive?chain=eth&token=usdc"]')).not.toBeNull();
      expect(mounted.div.querySelector('a[href="/swap?from=eth&token=usdc"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('disables Swap with its reason on a chain no provider covers', async () => {
    // Lane P2-C (F7): Cosmos is in no provider's coverage, so the
    // Swap button is disabled with the reason — never a live button
    // to a screen that cannot swap this asset. Iteration 29:
    // Cosmos is balance-only, so Send and Payment page are also
    // disabled with their reasons and the detail says so;
    // Receive still carries the chain.
    // F5 (polish, D1): the mock is a vault view (a vault address for
    // Cosmos) — a watched view would disable Swap with the watch-only
    // reason instead of the coverage reason, and Send with it too.
    setWallet(
      perChain({ status: 'unavailable', reason: 'no-adapter' }),
      perChain(emptyHistory),
      {
        vaultAddresses: {
          ...perChain([] as string[]),
          cosmos: ['0x3333333333333333333333333333333333333333'],
        },
      },
    );
    const mounted = await mountScreen('/assets/cosmos');
    try {
      expect(mounted.div.querySelector('a[href^="/swap"]')).toBeNull();
      const swap = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Swap',
      ) as HTMLButtonElement | undefined;
      expect(swap).not.toBeUndefined();
      expect(swap?.disabled).toBe(true);
      expect(swap?.getAttribute('aria-label')).toBe(
        "Swap — doesn't cover Cosmos yet",
      );
      expect(mounted.div.querySelector('a[href="/send?chain=cosmos"]')).toBeNull();
      expect(mounted.div.querySelector('a[href^="/pay/create"]')).toBeNull();
      expect(mounted.div.textContent).toContain('Balance only');
      expect(mounted.div.querySelector('a[href="/receive?chain=cosmos"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the watched wallet on the detail when the row links with ?wallet=watch: (F5, D1)', async () => {
    // D1: the detail used to always show the vault's balance, even
    // when the row that led here showed the watched balance. A watch
    // row links with ?wallet=watch:<address>, and the detail shows
    // that wallet's balance, address and banner — with a selector to
    // switch back to the vault.
    const vaultAddress = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
    const watchAddress = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: watchAddress }]),
      vaultAddresses: {
        ...perChain([] as string[]),
        eth: [vaultAddress],
      },
      vaultAccount: { account: 0, index: 0 },
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      watchBalances: {
        ...perChain({ status: 'loading' as const }),
        eth: { status: 'available', value: '2500000000000000000' },
      },
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/eth?wallet=watch:0xa3dcd899c0f3832dfdfed9479a9d828c6a4eb2a7');
    try {
      const text = mounted.div.textContent ?? '';
      // The watched balance, not the vault's 1.5 ETH.
      expect(text).toContain('2.5 ETH');
      expect(text).not.toContain('1.5 ETH');
      expect(text).toContain('Watching 0xA3Dc…B2A7 — view-only, can\'t send.');
      // Send is disabled for the watched wallet.
      const send = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Send',
      ) as HTMLButtonElement | undefined;
      expect(send).not.toBeUndefined();
      expect(send?.disabled).toBe(true);
      expect(send?.getAttribute('aria-label')).toBe('Send — unavailable for watch-only wallets');
      // The selector offers both wallets, with the watch selected.
      const select = mounted.div.querySelector('#detail-wallet') as HTMLSelectElement | null;
      expect(select).not.toBeNull();
      // Lane G4: the wallet selector is a 44px tap target at mobile
      // widths (it measured 40px before the min-h-11 fix).
      expect(select?.classList.contains('min-h-11')).toBe(true);
      expect(select?.value).toBe(`watch:${watchAddress.toLowerCase()}`);
      // The Details Address row is the watched address.
      expect(text).toContain('0xA3Dcd899…6A4EB2A7');
    } finally {
      await mounted.cleanup();
    }
    // No param means the vault, as before.
    const vaultMounted = await mountScreen('/assets/eth');
    try {
      const text = vaultMounted.div.textContent ?? '';
      expect(text).toContain('1.5 ETH');
      expect(text).not.toContain('2.5 ETH');
      expect(text).not.toContain('Watching 0xA3Dc');
    } finally {
      await vaultMounted.cleanup();
    }
  });

  it('shows address rows without decorative identicons (text diet)', async () => {
    // Lane P2-C (M6): the Details Address row and each derived
    // address carry the deterministic identicon beside the address.
    // The import-source xpub is a key, not an address — it gets none.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      perChain(emptyHistory),
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      const addressTerm = [...mounted.div.querySelectorAll('dt')].find(
        (dt) => dt.textContent === 'Address',
      );
      const addressRow = addressTerm?.parentElement?.querySelector('dd');
      expect(addressRow?.querySelector('svg[data-testid="address-identicon"]')).toBeNull();
      const derived = mounted.div.querySelector('#derived-addresses-heading');
      const derivedSection = derived?.closest('section');
      expect(
        derivedSection?.querySelectorAll('svg[data-testid="address-identicon"]').length,
      ).toBe(0);
      const importSource = mounted.div.querySelector('details');
      expect(
        importSource?.querySelector('svg[data-testid="address-identicon"]'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the locked state instead of an empty derived-addresses list (L-25)', async () => {
    // L-25: a locked vault clears the vault addresses (lockVault),
    // so the section fell through to an empty <ul> with no message.
    // The locked state now says so and offers Unlock, as the
    // balance and history sections already do.
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'unavailable', reason: 'no-address' },
      },
      perChain(emptyHistory),
      {
        vaultState: 'locked',
        addresses: perChain([] as { index: number; address: string }[]),
        vaultAddresses: perChain([] as string[]),
      },
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      const derived = mounted.div.querySelector('#derived-addresses-heading');
      const derivedSection = derived?.closest('section');
      expect(derivedSection?.textContent).toContain('Locked. Unlock to see addresses.');
      expect(derivedSection?.querySelector('a[href="/lock"]')).not.toBeNull();
      expect(derivedSection?.querySelectorAll('ul li')).toHaveLength(0);
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the gate-failed, stale and ready-empty states in derived addresses (L-25)', async () => {
    // L-25: the same wordless empty list covered the other
    // fall-through states. Each now names itself; stale offers a
    // Retry through refreshChain.
    const cases = [
      { uiState: 'gate-failed', message: 'Could not load addresses.' },
      { uiState: 'stale', message: 'Addresses may be out of date.' },
      { uiState: 'ready', message: 'No addresses for this chain.' },
    ] as const;
    for (const { uiState, message } of cases) {
      setWallet(
        perChain({ status: 'unavailable', reason: 'no-adapter' }),
        perChain(emptyHistory),
        {
          addresses: perChain([] as { index: number; address: string }[]),
          vaultAddresses: perChain([] as string[]),
          uiState: perChain(uiState),
        },
      );
      const mounted = await mountScreen('/assets/eth');
      try {
        const derived = mounted.div.querySelector('#derived-addresses-heading');
        const derivedSection = derived?.closest('section');
        expect(derivedSection?.textContent).toContain(message);
        expect(derivedSection?.querySelectorAll('ul li')).toHaveLength(0);
      } finally {
        await mounted.cleanup();
      }
    }
  });

  it('never shows the raw token-history reason on a 429 (F5, D6)', async () => {
    // D6: a rate-limited token history used to render the raw
    // "HTTP 429" after "Could not load token transactions." — the
    // Lane G rule says no screen renders a raw reason. The human
    // sentence replaces it, and the raw code never appears.
    // (The two one-time errors cover the fetch + its delayed retry.)
    const rateLimited = {
      status: 'error',
      reason: 'HTTP 429',
    } as unknown as Awaited<ReturnType<typeof getRecentTokenActivity>>;
    vi.mocked(getRecentTokenActivity)
      .mockResolvedValueOnce(rateLimited)
      .mockResolvedValueOnce(rateLimited);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: {
        ...perChain([] as string[]),
        eth: ['0x27Ef5cDBe01777D62438AfFeb695e33fC2335979'],
      },
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      // The first fetch fails, the effect retries once after 6 s,
      // then the error state renders.
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 8000));
      });
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('Could not load.');
      expect(text).not.toContain('HTTP 429');
      expect(text).toContain(
        'The network is busy or unreachable. Please try again in a moment.',
      );
    } finally {
      await mounted.cleanup();
    }
    // The fetch + its 6 s delayed retry need more than the 5 s
    // default test timeout.
  }, 15000);

  it('S4-01: shows market data across ranges, ATH/ATL and supplies on a token detail', async () => {
    // The section renders the fields the chart's own rail does not
    // show — range changes, all-time extremes, supplies — from the
    // same /coins/markets call, with the source named.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      await flush();
      const section = mounted.div.querySelector(
        'section[aria-labelledby="market-data-heading"]',
      );
      expect(section).not.toBeNull();
      const text = section?.textContent ?? '';
      expect(text).not.toContain('24h change');
      expect(text).not.toContain('-0.02%');
      expect(text).toContain('7d');
      expect(text).toContain('+0.01%');
      expect(text).toContain('30d');
      expect(text).toContain('-0.15%');
      expect(text).toContain('1y');
      expect(text).toContain('+0.05%');
      expect(text).toContain('ATH');
      expect(text).toContain('$1.17');
      expect(text).toContain('ATL');
      expect(text).toContain('$0.8774');
      expect(text).toContain('Supply');
      expect(text).toContain('50,000,000,000 USDC');
      expect(text).toContain('Total supply');
      expect(text).toContain('Source: CoinGecko');
      // One markets call for the section — the chart's own call is
      // stubbed out with it here, so the detail owns this one.
      const fetchMock = vi.mocked(globalThis.fetch);
      expect(fetchMock).toHaveBeenCalledTimes(1);
      expect(String(fetchMock.mock.calls[0]?.[0])).toContain(
        'coins/markets?vs_currency=usd&ids=usd-coin',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('S4-01: shows an honest market-data error with Retry, and Retry recovers', async () => {
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: false,
        status: 429,
        headers: { get: () => null },
      })),
    );
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      await flush();
      const section = mounted.div.querySelector(
        'section[aria-labelledby="market-data-heading"]',
      );
      // Deep Audit 2 (A-F10): the error names the figures that are
      // actually missing (CoinGecko volume/market cap/supply), not a
      // blanket "Market data unavailable" while the chart renders.
      expect(section?.textContent).toContain('Market figures unavailable');
      expect(section?.textContent).toContain('rate-limiting market data');
      const retry = [...(section?.querySelectorAll('button') ?? [])].find(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retry).not.toBeUndefined();
      // Retry with a live answer recovers the rows.
      vi.stubGlobal(
        'fetch',
        vi.fn(async () => ({
          ok: true,
          status: 200,
          json: async () => marketsFixture(),
          headers: { get: () => null },
        })),
      );
      await act(async () => {
        retry?.click();
      });
      await flush();
      expect(section?.textContent).toContain('ATH');
      expect(section?.textContent).toContain('$1.17');
    } finally {
      await mounted.cleanup();
    }
  });

  it('S4-01: shows no market data for a token with no CoinGecko listing', async () => {
    // A token with no listing has no market data to show — the
    // section says so instead of borrowing another token's figures.
    const customToken = {
      chain: 'eth',
      contract: '0x1111111111111111111111111111111111111111',
      name: 'Unlisted Token',
      symbol: 'UNL',
      decimals: 18,
      coingeckoId: null,
      addedAtMs: 1,
    };
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [customToken],
      tokenBalances: {
        'eth:0x1111111111111111111111111111111111111111': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen(
      '/assets/eth/0x1111111111111111111111111111111111111111',
    );
    try {
      await flush();
      const section = mounted.div.querySelector(
        'section[aria-labelledby="market-data-heading"]',
      );
      expect(section?.textContent).toContain(
        'No market data.',
      );
      expect(globalThis.fetch).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('S4-01: shows no market data when the provider sends no usable fields', async () => {
    // An empty markets entry is 'unavailable', not an error — the
    // section says so and offers no Retry (there is nothing to
    // refetch into existence).
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        json: async () => [{ id: 'usd-coin' }],
        headers: { get: () => null },
      })),
    );
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      await flush();
      const section = mounted.div.querySelector(
        'section[aria-labelledby="market-data-heading"]',
      );
      expect(section?.textContent).toContain(
        'No market data.',
      );
      expect(section?.textContent).not.toContain('Market data unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  it('S4-01: offers a contract Copy button and an explorer link on a token detail', async () => {
    vi.mocked(chainConfig).mockImplementation(
      (chain: ChainId) =>
        ({
          ...CHAINS[chain as ChainKey],
          historyExplorerBase: 'https://eth.blockscout.com',
        }) as unknown as ReturnType<typeof chainConfig>,
    );
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/eth/usdc');
    try {
      const copy = mounted.div.querySelector(
        'button[aria-label="Copy contract address"]',
      );
      expect(copy).not.toBeNull();
      const link = mounted.div.querySelector(
        'a[href="https://eth.blockscout.com/token/0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"]',
      );
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('View on Ethereum explorer');
      expect(link?.getAttribute('target')).toBe('_blank');
    } finally {
      await mounted.cleanup();
    }
  });

  it('S4-01: links a Solana token to Solscan and a TRON token to Tronscan, and no explorer link on TON', async () => {
    const baseWallet = {
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    };
    // Solana USDC → Solscan.
    vi.mocked(useWallet).mockReturnValue({
      ...baseWallet,
      customTokens: [],
      tokenBalances: {
        'sol:EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v': {
          status: 'zero',
          value: '0',
        },
      },
    } as unknown as ReturnType<typeof useWallet>);
    const solMounted = await mountScreen('/assets/sol/usdc');
    try {
      const link = solMounted.div.querySelector(
        'a[href="https://solscan.io/token/EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"]',
      );
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('View on Solscan');
    } finally {
      await solMounted.cleanup();
    }
    // TRON USDT → Tronscan.
    vi.mocked(useWallet).mockReturnValue({
      ...baseWallet,
      customTokens: [],
      tokenBalances: {
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'zero',
          value: '0',
        },
      },
    } as unknown as ReturnType<typeof useWallet>);
    const trxMounted = await mountScreen('/assets/trx/usdt');
    try {
      const link = trxMounted.div.querySelector(
        'a[href="https://tronscan.org/#/token/TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"]',
      );
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('View on Tronscan');
    } finally {
      await trxMounted.cleanup();
    }
    // TON has no verified token-page pattern, so no explorer link.
    const tonToken = {
      chain: 'ton',
      contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 6,
      coingeckoId: 'tether',
      addedAtMs: 1,
    };
    vi.mocked(useWallet).mockReturnValue({
      ...baseWallet,
      customTokens: [tonToken],
      tokenBalances: {
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'zero',
          value: '0',
        },
      },
    } as unknown as ReturnType<typeof useWallet>);
    const tonMounted = await mountScreen(
      '/assets/ton/eqcxe6mutqjkfngfarotkot1lzbdiix1kcixrv7nw2id_sds',
    );
    try {
      const link = tonMounted.div.querySelector('a[href*="token/"]');
      expect(link).toBeNull();
    } finally {
      await tonMounted.cleanup();
    }
  });

  it('shows the grouped detail for a token on three chains: All + chain chips, per-chain cards (§5.8)', async () => {
    // USDT on Ethereum + TRON + TON is one detail at
    // /assets/token/usdt: the total is the exact sum (1 + 2 + 0.5 =
    // 3.5 USDT), All + one chip per chain filter the cards, and each
    // card shows that chain's balance, contract and a link to its
    // single-chain detail. No verification mark anywhere.
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      const heading = mounted.div.querySelector('h1');
      expect(heading?.textContent).toBe('USDT');
      // Deep Audit 2 (A UG-1): the grouped detail renders the
      // 7-day price chart for the group's CoinGecko id — USDT's
      // first member record carries 'tether'.
      expect(priceChartCalls.at(-1)).toEqual({
        coingeckoId: 'tether',
        label: 'Tether USD',
      });
      expect(mounted.div.textContent).toContain('Tether USD');
      expect(mounted.div.textContent).toContain('3.5 USDT');
      expect(mounted.div.textContent).toContain('3 holdings · 3 chains');
      expect(mounted.div.textContent).not.toContain('Verified');
      expect(mounted.div.textContent).not.toContain('Unverified');
      // All + one chip per chain.
      const chips = [...mounted.div.querySelectorAll('[role="group"] button')].map(
        (button) => button.textContent,
      );
      expect(chips).toEqual(['All', 'Ethereum', 'TRON', 'TON']);
      // Deep Audit 2 (E-F13): an inactive chip must not hover sun —
      // the sun fill read as a second selected filter next to the
      // coral active chip. Inactive chips use the filter variant
      // (paper hover + offset shadow); the active chip stays coral.
      const chipButtons = [...mounted.div.querySelectorAll('[role="group"] button')];
      const allChipBefore = chipButtons.find((button) => button.textContent === 'All');
      expect(allChipBefore?.className).toContain('bg-coral');
      for (const button of chipButtons.filter((candidate) => candidate.textContent !== 'All')) {
        // Token-exact: the filter variant also carries
        // `aria-pressed:hover:bg-sun` (a pressed chip keeps its sun
        // fill on hover), which contains the substring
        // 'hover:bg-sun' — an unpressed chip must not carry the
        // plain hover fill itself.
        expect(button.className.split(/\s+/)).not.toContain('hover:bg-sun');
        expect(button.className).toContain('hover:shadow-');
      }
      // One card per chain: balance, full contract, detail link.
      expect(mounted.div.textContent).toContain('1 USDT');
      expect(mounted.div.textContent).toContain('2 USDT');
      expect(mounted.div.textContent).toContain('0.5 USDT');
      expect(mounted.div.textContent).toContain('0xdAC17F958D2ee523a2206206994597C13D831ec7');
      expect(mounted.div.textContent).toContain('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t');
      expect(mounted.div.textContent).toContain('EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs');
      expect(mounted.div.querySelector('a[href="/assets/eth/usdt"]')).not.toBeNull();
      expect(mounted.div.querySelector('a[href="/assets/trx/usdt"]')).not.toBeNull();
      // The TON record's symbol is USD₮, so its slug is usd₮ — the
      // same link the list itself produces for it.
      expect(mounted.div.querySelector('a[href="/assets/ton/usd₮"]')).not.toBeNull();
      // Filtering to one chain hides the other cards.
      const tronChip = [...mounted.div.querySelectorAll('[role="group"] button')].find(
        (button) => button.textContent === 'TRON',
      ) as HTMLButtonElement | undefined;
      expect(tronChip).not.toBeUndefined();
      await act(async () => {
        tronChip?.click();
      });
      expect(mounted.div.textContent).toContain('2 USDT');
      expect(mounted.div.textContent).not.toContain('1 USDT');
      expect(mounted.div.textContent).not.toContain('0.5 USDT');
      const allChip = [...mounted.div.querySelectorAll('[role="group"] button')].find(
        (button) => button.textContent === 'All',
      ) as HTMLButtonElement | undefined;
      await act(async () => {
        allChip?.click();
      });
      expect(mounted.div.textContent).toContain('1 USDT');
      expect(mounted.div.textContent).toContain('0.5 USDT');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane C (E-03): the grouped detail's own Refresh used to be the
  // price chart's — it re-fetched the chart and 0 balance RPCs, so a
  // received token waited for the ~45 s poll. The "Refresh balances"
  // button re-reads balances and token balances (forced), plus both
  // price feeds, and disables while running.
  it('offers a Refresh balances button on the grouped detail that force-refreshes balances (Lane C, E-03)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
    const refreshBalances = vi.fn(async () => {});
    const refreshTokenBalances = vi.fn(async () => {});
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
      },
      refreshTokenBalances,
      refreshChain: vi.fn(async () => {}),
      refreshBalances,
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Refresh',
      ) as HTMLButtonElement | undefined;
      expect(button).not.toBeUndefined();
      // The mount effects already called the refreshers — clear
      // them so the click below is the only call counted.
      refreshBalances.mockClear();
      refreshTokenBalances.mockClear();
      await act(async () => {
        button?.click();
      });
      expect(refreshBalances).toHaveBeenCalledWith({ force: true });
      expect(refreshTokenBalances).toHaveBeenCalledWith({ force: true });
    } finally {
      await mounted.cleanup();
    }
  });

  // Token-sort programme: tapping a chain card's Balance figure sorts
  // the cards by amount, highest first — and a second tap restores
  // the chain order. The sort runs on the exact amounts, so TRON's
  // 2 USDT outranks Ethereum's 1 USDT even though Ethereum's card
  // comes first in chain order.
  it('sorts the chain cards by amount on a Balance tap, highest first, and restores the chain order on a second tap (token-sort)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      const balanceButtons = () =>
        [...mounted.div.querySelectorAll('button[title*="amount"]')].map(
          (button) => (button.textContent ?? '').trim(),
        );
      // Chain order first: Ethereum 1, TRON 2, TON 0.5.
      expect(balanceButtons()).toEqual(['1 USDT', '2 USDT', '0.5 USDT']);
      const firstButton = mounted.div.querySelector(
        'button[title="Sort chains by amount, highest first"]',
      ) as HTMLButtonElement | null;
      expect(firstButton).not.toBeNull();
      await act(async () => {
        firstButton?.click();
      });
      // Highest amount first, with the sort arrow on each figure.
      expect(balanceButtons()).toEqual(['2 USDT ↓', '1 USDT ↓', '0.5 USDT ↓']);
      expect(firstButton?.getAttribute('aria-pressed')).toBe('true');
      // A second tap restores the chain order.
      await act(async () => {
        firstButton?.click();
      });
      expect(balanceButtons()).toEqual(['1 USDT', '2 USDT', '0.5 USDT']);
      expect(firstButton?.getAttribute('aria-pressed')).toBe('false');
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 3 (A-N1): a grouped member whose balance is known to
  // be zero is worth $0.00 — it used to read "Value unavailable",
  // while the same zero balance on the single TRON detail correctly
  // read $0.00. The funded members, whose prices have not arrived
  // yet (token feed idle), read as loading, never "unavailable".
  it('shows $0.00, never "Value unavailable", for zero-balance grouped members (Deep Audit 3, A-N1)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton', 'sol']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'zero',
          value: '0',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
        'sol:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      expect(mounted.div.textContent).toContain('4 holdings · 4 chains');
      // Two zero members (TRON, Solana) — two $0.00 values.
      expect(mounted.div.textContent.match(/\$0\.00/g)?.length).toBe(2);
      // The funded members' prices have not arrived yet: loading,
      // never the final-sounding "unavailable".
      expect(mounted.div.textContent).toContain('Loading…');
      expect(mounted.div.textContent).not.toContain('Value unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 3 (A-N1): while the price feeds are still loading, a
  // funded member and the total card read as loading — the transient
  // sibling of the zero bug, where both read "Value unavailable".
  it('shows Loading…, never "Value unavailable", for funded grouped members while prices load (Deep Audit 3, A-N1)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton', 'sol']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
        'sol:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB': {
          status: 'available',
          value: '1000000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    setPrices(unavailablePrices, 'loading');
    setTokenPrices({ status: 'loading', entries: {} });
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      // Four member values + the total card, all loading.
      expect(mounted.div.textContent.match(/Loading…/g)?.length).toBe(5);
      expect(mounted.div.textContent).not.toContain('Value unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 3 (A-N1): "Value unavailable" survives only where the
  // value genuinely cannot be computed — settled feeds, no price.
  it('keeps "Value unavailable" for a funded grouped member with no price once the feeds settle (Deep Audit 3, A-N1)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton', 'sol']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
        'sol:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB': {
          status: 'available',
          value: '1000000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    setTokenPrices({ status: 'ready', entries: {} });
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      // Four member values + the total card, all genuinely unpriceable.
      expect(mounted.div.textContent.match(/Value unavailable/g)?.length).toBe(5);
      expect(mounted.div.textContent).not.toContain('Loading…');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane D (devnet residuals): a grouped member with no adapter —
  // Scroll in devnet mode — is unavailable, not failed. The member
  // card used to read "Could not load balance" for it, the same words
  // as a genuinely failed fetch, while the Assets list correctly said
  // "Balance unavailable". The card now says the same honest thing
  // the list says.
  it('says "Balance unavailable", never "Could not load balance", for a grouped member with no adapter (Lane D)', async () => {
    vi.mocked(availableFor).mockReturnValue(['eth', 'arb', 'op', 'base', 'scroll', 'linea', 'aurora']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1500000000000000000' },
      },
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {},
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/token/eth');
    try {
      // The bare mount has no <main> landmark (the shell provides it),
      // so the card is found by its own detail link, not by a main
      // scope — the same link the live preview's member card carries.
      const scrollCard = [...mounted.div.querySelectorAll('ul li')].find(
        (li) => li.querySelector('a[href="/assets/scroll"]') !== null,
      );
      expect(scrollCard).not.toBeUndefined();
      expect(scrollCard?.textContent).toContain('Unavailable');
      expect(scrollCard?.textContent).not.toContain('Could not load balance');
      // No member failed, so nothing on the page may claim a load failed.
      expect(mounted.div.textContent).not.toContain('Could not load balance');
      expect(mounted.div.querySelector('a[href="/assets/scroll"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 4 (A-N4): while one member's fiat is still unsettled,
  // the grouped total card holds on "Loading…" — a sum of only the
  // priced members is partial, and a partial sum must never present
  // as the final total. Here the Ethereum member is priced at $1.00
  // while the token feed is still loading: the $1.00 appears exactly
  // once (the member row), never as the card total.
  it('holds the grouped total on Loading… while one member is still unsettled (Deep Audit 4, A-N4)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton', 'sol']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
        'sol:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB': {
          status: 'available',
          value: '1000000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    setTokenPrices({
      status: 'loading',
      entries: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'fresh',
          quote: {
            chain: 'eth',
            assetId: 'eip155:1/erc20:0xdac17f958d2ee523a2206206994597c13d831ec7',
            providerAssetId: 'tether',
            usdPrice: '1',
            providerUpdatedAtMs: Date.now(),
            fetchedAtMs: Date.now(),
            source: 'CoinGecko',
          },
        },
      },
    });
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      // Three unsettled member values + the total card, all loading.
      expect(mounted.div.textContent.match(/Loading…/g)?.length).toBe(4);
      expect(mounted.div.textContent).not.toContain('Value unavailable');
      expect(mounted.div.textContent).not.toContain('Partial');
      // The priced member's $1.00 reads once (its row), never as the
      // card total — the partial sum is held, not presented.
      expect(mounted.div.textContent.match(/\$1\.00/g)?.length).toBe(1);
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 4 (A-N4): once every member has settled, a sum that
  // excludes an unpriced member is partial — the card shows the sum
  // WITH the dashboard's Partial badge, never a bare partial sum.
  // This is the live-observed case: members reading "Value
  // unavailable" while the card showed $1,320.06 as final.
  it('marks the grouped total Partial when a settled member is unpriced (Deep Audit 4, A-N4)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton', 'sol']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'available',
          value: '1000000',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'available',
          value: '2000000',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'available',
          value: '500000',
        },
        'sol:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB': {
          status: 'available',
          value: '1000000',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    setTokenPrices({
      status: 'ready',
      entries: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'fresh',
          quote: {
            chain: 'eth',
            assetId: 'eip155:1/erc20:0xdac17f958d2ee523a2206206994597c13d831ec7',
            providerAssetId: 'tether',
            usdPrice: '1',
            providerUpdatedAtMs: Date.now(),
            fetchedAtMs: Date.now(),
            source: 'CoinGecko',
          },
        },
      },
    });
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      // Three settled-unpriced members, and the total is marked.
      expect(mounted.div.textContent.match(/Value unavailable/g)?.length).toBe(3);
      expect(mounted.div.textContent).not.toContain('Loading…');
      expect(mounted.div.textContent).toContain('Partial');
      // The $1.00 sum reads twice: the priced member row and the
      // (Partial-marked) card total.
      expect(mounted.div.textContent.match(/\$1\.00/g)?.length).toBe(2);
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 3 (A-N1): an all-zero group totals $0.00, not
  // "Value unavailable" — the priced total is null when no member
  // contributes fiat, but every member is a genuine zero.
  it('totals an all-zero group at $0.00 (Deep Audit 3, A-N1)', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton', 'sol']);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { eth: { xpub: 'xpub6TestWallet1234567890abcdef' } },
      addresses: perChain([{ index: 0, address: '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7' }]),
      vaultAddresses: perChain([] as string[]),
      hydrating: false,
      uiState: perChain('loaded'),
      errors: perChain(null),
      balances: perChain({ status: 'unavailable', reason: 'no-adapter' }),
      history: perChain(emptyHistory),
      vaultState: 'unlocked',
      customTokens: [],
      tokenBalances: {
        'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
          status: 'zero',
          value: '0',
        },
        'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
          status: 'zero',
          value: '0',
        },
        'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
          status: 'zero',
          value: '0',
        },
        'sol:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB': {
          status: 'zero',
          value: '0',
        },
      },
      refreshTokenBalances: vi.fn(async () => {}),
      refreshChain: vi.fn(async () => {}),
      refreshBalances: vi.fn(async () => {}),
      refreshHistory: vi.fn(async () => {}),
      setSelectedChain: vi.fn(),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen('/assets/token/usdt');
    try {
      // Four member values + the total card, all $0.00.
      expect(mounted.div.textContent.match(/\$0\.00/g)?.length).toBe(5);
      expect(mounted.div.textContent).not.toContain('Value unavailable');
      expect(mounted.div.textContent).not.toContain('Loading…');
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 3 (A-N3): the single detail caps the balance at 6
  // decimals — the full 18-decimal figure wrapped mid-number on
  // phones. The exact value stays in the title attribute.
  it('caps the single-detail balance at 6 decimals and keeps the full value in the title (Deep Audit 3, A-N3)', async () => {
    setWallet(
      {
        ...perChain({ status: 'unavailable', reason: 'no-adapter' }),
        eth: { status: 'available', value: '1468927766030343079' },
      } as Record<ChainKey, BalanceState>,
      perChain(emptyHistory),
    );
    const mounted = await mountScreen('/assets/eth');
    try {
      expect(mounted.div.textContent).toContain('1.468927 ETH');
      expect(mounted.div.textContent).not.toContain('1.468927766030343079');
      const hero = [...mounted.div.querySelectorAll('p[title]')].find(
        (p) => p.textContent === '1.468927 ETH',
      );
      expect(hero?.getAttribute('title')).toBe('1.468927766030343079 ETH');
    } finally {
      await mounted.cleanup();
    }
  });
});
