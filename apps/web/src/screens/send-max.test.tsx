// @vitest-environment jsdom
// Send-flow fix, Lane A: Max leaves a safety reserve for the OP-stack
// L1 data fee. These tests render the real SendScreen (same harness
// shape as send.test.tsx) and assert what the Max button does on OP
// Mainnet: the amount it fills, and when it stays disabled.
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter, Route, Routes } from 'react-router';
import { SendScreen } from './send';
import { useWallet } from '../state/wallet-context';
import { usePrices } from '../wallet/prices';
import { getAdapterForMode } from '../wallet/adapters';
import type { ChainAdapter } from '../wallet/adapters/types';
import { templateAllowsChain } from '../wallet/template-test';

vi.mock('../state/wallet-context', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../state/wallet-context')>();
  return {
    ...actual,
    useWallet: vi.fn(),
    ensureAdapters: vi.fn(async () => undefined),
    ensureDevnetAdapters: vi.fn(async () => undefined),
  };
});

vi.mock('../wallet/adapters', () => ({
  getAdapter: vi.fn(),
  getAdapterForMode: vi.fn(),
  getDevnetAdapter: vi.fn(),
  registerAdapter: vi.fn(),
  registeredChains: vi.fn(() => ['eth']),
  registerAllAdapters: vi.fn(),
}));

vi.mock('../wallet/tx-lifecycle-toast', () => ({
  beginTxLifecycleToast: vi.fn(() => ({
    id: 1,
    submitted: vi.fn(),
    failed: vi.fn(),
  })),
}));

vi.mock('../wallet/send', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/send')>();
  return {
    ...actual,
    signEvmOffline: vi.fn(async () => ({
      ok: true,
      signedTxHex: '0xdeadbeef',
      txHash: '0xhash1234',
      from: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
    })),
    signEvmTokenOffline: vi.fn(async () => ({
      ok: true,
      signedTxHex: '0xdeadbeef',
      txHash: '0xhash1234',
      from: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
    })),
  };
});

vi.mock('../wallet/adapters/token-balances', async (importOriginal) => {
  const actual =
    await importOriginal<
      typeof import('../wallet/adapters/token-balances')
    >();
  return {
    ...actual,
    fetchTokenBalance: vi.fn(async () => ({
      status: 'ok',
      data: {
        chain: 'eth',
        address: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        networkId: 'eip155:1',
        valueBaseUnits: '100000000',
        decimals: 6,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    })),
  };
});

vi.mock('../wallet/vault', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/vault')>();
  return {
    ...actual,
    getSessionPassphrase: vi.fn(() => ''),
    withMnemonicAsync: vi.fn(
      async (fn: (mnemonic: string) => Promise<unknown>) =>
        fn(
          'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
        ),
    ),
  };
});

vi.mock('../wallet/prices', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../wallet/prices')>()),
  usePrices: vi.fn(),
}));

vi.mock('../wallet/token-prices', () => ({
  useTokenPrices: () => ({
    state: { status: 'idle', entries: {} },
    refresh: vi.fn(),
  }),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const FROM = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';

// Live OP Mainnet shape, probed 2026-11-29: maxFeePerGas 1,019,844
// wei; L1 fee min 599,840,970 wei over 4 samples in ~60s (max
// 686,387,396, spread 86,546,426 = 14.42% of min).
const OP_TIER_DATA = {
  chain: 'op' as const,
  networkId: 'eip155:10',
  maxFeePerGasWei: '1019844',
  maxPriorityFeePerGasWei: '1000000',
  l1FeeNativeWei: '599840970',
  l1FeeTokenWei: '686387396',
};

function stubAdapter(overrides: Partial<ChainAdapter>): ChainAdapter {
  return {
    chain: 'op',
    networkId: 'eip155:10',
    getBalance: async () => ({
      status: 'ok',
      data: {
        chain: 'op',
        address: FROM,
        networkId: 'eip155:10',
        valueBaseUnits: '50000000000000',
        decimals: 18,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    }),
    getHistory: async () => ({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 0,
    }),
    estimateFee: async () => ({
      status: 'ok',
      data: {
        chain: 'op',
        networkId: 'eip155:10',
        // Flat quote is L2-only: gas price x 21000, no L1 fee.
        feeBaseUnits: '21416724000',
        unit: 'wei',
        note: 'stub fee',
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    }),
    getTxInputs: async () => ({
      status: 'ok',
      data: { kind: 'nonce', nonce: 7 },
      source: 'stub',
      fetchedAt: 0,
    }),
    broadcast: async (): Promise<never> => {
      throw new Error('disabled');
    },
    ...overrides,
  } as ChainAdapter;
}

// OP adapter with live fee tiers (L1 fee read from the oracle).
const opTierAdapter = stubAdapter({
  estimateFeeTiers: async () => ({
    status: 'ok',
    data: OP_TIER_DATA,
    source: 'stub',
    fetchedAt: 0,
  }),
});

// OP adapter whose L1 oracle could not be read: tiers are L2-only.
const opTierUnavailableAdapter = stubAdapter({
  estimateFeeTiers: async () => ({
    status: 'ok',
    data: {
      chain: 'op',
      networkId: 'eip155:10',
      maxFeePerGasWei: '1019844',
      maxPriorityFeePerGasWei: '1000000',
      l1FeeUnavailable: true,
    },
    source: 'stub',
    fetchedAt: 0,
  }),
});

// OP adapter with no tiers at all: only the flat L2-only quote.
const opFlatAdapter = stubAdapter({});

// ETH adapter with tiers and no L1 fee (reserve 0).
const ethTierAdapter = stubAdapter({
  chain: 'eth',
  networkId: 'eip155:1',
  estimateFeeTiers: async () => ({
    status: 'ok',
    data: {
      chain: 'eth',
      networkId: 'eip155:1',
      maxFeePerGasWei: '58575359000',
      maxPriorityFeePerGasWei: '4709',
    },
    source: 'stub',
    fetchedAt: 0,
  }),
}) as ChainAdapter;

function setWallet(overrides: Record<string, unknown> = {}): void {
  vi.mocked(useWallet).mockReturnValue({
    vaultState: 'unlocked',
    vaultAddresses: { btc: [], eth: [FROM], trx: [], ton: [], op: [FROM] },
    balances: {
      btc: { status: 'unavailable', reason: 'no-adapter' },
      eth: { status: 'unavailable', reason: 'no-adapter' },
      trx: { status: 'unavailable', reason: 'no-adapter' },
      ton: { status: 'unavailable', reason: 'no-adapter' },
      op: { status: 'available', value: '50000000000000' },
    },
    selectedChain: 'op',
    customTokens: [],
    tokenBalances: {},
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
}

function setPrices(): void {
  const now = Date.now();
  const fresh = (chain: 'eth' | 'op', usdPrice: string) => ({
    status: 'fresh' as const,
    quote: {
      chain,
      usdPrice,
      providerUpdatedAtMs: now,
      fetchedAtMs: now,
      source: 'CoinGecko' as const,
    },
  });
  vi.mocked(usePrices).mockReturnValue({
    state: {
      status: 'ready',
      entries: { eth: fresh('eth', '2000'), op: fresh('op', '2000') },
      lastFetchedAtMs: now,
    },
    refresh: vi.fn(),
  } as unknown as ReturnType<typeof usePrices>);
}

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  expect(button).not.toBeUndefined();
  return button as HTMLButtonElement;
}

async function mountScreen(initialEntries: string[] = ['/send']) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={initialEntries}>
        <Routes>
          <Route path="/send" element={<SendScreen />} />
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

async function waitFor(
  div: HTMLDivElement,
  predicate: () => boolean,
  timeoutMs = 10000,
): Promise<void> {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    if (predicate()) return;
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
  }
  throw new Error('timed out waiting for condition');
}

async function clickMax(div: HTMLDivElement): Promise<void> {
  const maxButton = findButton(div, 'Max');
  await act(async () => {
    maxButton.click();
  });
}

beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  localStorage.clear();
  setPrices();
  vi.mocked(getAdapterForMode).mockReturnValue(opTierAdapter);
});

describe.skipIf(!templateAllowsChain('op'))('send screen Max (L1 safety reserve)', () => {
  it('leaves a reserve equal to the L1 fee on OP Mainnet', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Standard tier fee: 1,529,766 wei x 21000 + L1 599,840,970
      // = 32,724,926,970. Max = 0.00005 ETH - fee - reserve
      // (599,840,970) = 49,966,675,232,060 wei.
      await waitFor(
        mounted.div,
        () => !findButton(mounted.div, 'Max').disabled,
      );
      const maxButton = findButton(mounted.div, 'Max');
      expect(maxButton.getAttribute('aria-label')).toBe(
        'Max — full balance minus fee and L1 reserve',
      );
      await clickMax(mounted.div);
      const amount = mounted.div.querySelector(
        '#send-amount',
      ) as HTMLInputElement;
      expect(amount.value).toBe('0.00004996667523206');
    } finally {
      await mounted.cleanup();
    }
  });

  it('disables Max when the L1 fee is unavailable', async () => {
    setWallet();
    vi.mocked(getAdapterForMode).mockReturnValue(opTierUnavailableAdapter);
    const mounted = await mountScreen();
    try {
      await waitFor(
        mounted.div,
        () =>
          findButton(mounted.div, 'Max').getAttribute('aria-label')?.includes(
            'L1 data fee could not be read',
          ) ?? false,
      );
      expect(findButton(mounted.div, 'Max').disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('disables Max on an OP-stack chain with only a flat fee quote', async () => {
    setWallet();
    vi.mocked(getAdapterForMode).mockReturnValue(opFlatAdapter);
    const mounted = await mountScreen();
    try {
      await waitFor(
        mounted.div,
        () =>
          findButton(mounted.div, 'Max').getAttribute('aria-label')?.includes(
            'L1 data fee is unknown',
          ) ?? false,
      );
      expect(findButton(mounted.div, 'Max').disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('leaves Max unchanged on a chain with no L1 fee', async () => {
    setWallet({
      vaultAddresses: { btc: [], eth: [FROM], trx: [], ton: [], op: [FROM] },
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
        op: { status: 'available', value: '50000000000000' },
      },
      selectedChain: 'eth',
    });
    vi.mocked(getAdapterForMode).mockReturnValue(ethTierAdapter);
    const mounted = await mountScreen();
    try {
      // Standard tier fee: 87,863,038,500 wei x 21000, no L1 fee,
      // no reserve. Max = 1 ETH - 1,845,123,808,500,000 wei.
      await waitFor(
        mounted.div,
        () => !findButton(mounted.div, 'Max').disabled,
      );
      const maxButton = findButton(mounted.div, 'Max');
      expect(maxButton.getAttribute('aria-label')).toBe(
        'Max — full balance minus fee',
      );
      await clickMax(mounted.div);
      const amount = mounted.div.querySelector(
        '#send-amount',
      ) as HTMLInputElement;
      expect(amount.value).toBe('0.9981548761915');
    } finally {
      await mounted.cleanup();
    }
  });
});
