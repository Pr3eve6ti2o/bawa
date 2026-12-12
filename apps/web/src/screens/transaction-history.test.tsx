// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { TransactionHistoryScreen } from './transaction-history';
import { useWallet } from '../state/wallet-context';
import { availableFor, chainConfig } from '../wallet/chains';
import { getRecentActivity } from '../wallet/tracker';
import type { ChainId } from '../engine/boundary';
import type { HistoryState } from '../state/wallet-context';
import type { AdapterTx } from '../wallet/adapters/types';

vi.mock('../state/wallet-context', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../state/wallet-context')>()),
  useWallet: vi.fn(),
  // The watch-only path dynamically imports these; the real ones would
  // pull the ~3 MB adapter chunk into jsdom.
  ensureAdapters: vi.fn(() => Promise.resolve()),
  ensureDevnetAdapters: vi.fn(() => Promise.resolve()),
}));

// The watch-only path dynamically imports the tracker; the real module
// would register live adapters in jsdom.
vi.mock('../wallet/tracker', () => ({
  getRecentActivity: vi.fn(),
}));

vi.mock('../wallet/chains', async (importOriginal) => {
  // P1 (Lane S1): the chain filter is the shared search picker now,
  // which reads the real filterChains and SUPPORTED_CHAINS — only
  // chainConfig and availableFor stay stubbed.
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: vi.fn(),
    chainConfig: vi.fn(),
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
  sol: { displayName: 'Solana', symbol: 'SOL' },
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
} as const;

type ChainKey = keyof typeof CHAINS;

const mockRefreshHistory = vi.fn();
const mockLoadMoreHistory = vi.fn();

function tx(
  hash: string,
  chain: ChainKey,
  direction: AdapterTx['direction'],
  amount: string,
): AdapterTx {
  return {
    hash,
    chain,
    networkId: 'test',
    direction,
    amountBaseUnits: amount,
    counterparty: null,
    timestamp: 1700000000000,
    status: 'confirmed',
    explorerUrl: null,
  };
}

function setWallet(
  history: Record<ChainKey, HistoryState>,
  vaultState?: string,
  extra?: {
    historyLimit?: number;
    loadMoreHistory?: unknown;
    devnetEnabled?: boolean;
  },
): void {
  vi.mocked(useWallet).mockReturnValue({
    history,
    refreshHistory: mockRefreshHistory,
    historyLimit: extra?.historyLimit ?? 25,
    loadMoreHistory: extra?.loadMoreHistory ?? mockLoadMoreHistory,
    ...(vaultState === undefined ? {} : { vaultState }),
    ...(extra?.devnetEnabled === undefined
      ? {}
      : { devnetEnabled: extra.devnetEnabled }),
  } as unknown as ReturnType<typeof useWallet>);
}

async function mountScreen() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={['/transactions']}>
        <TransactionHistoryScreen />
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
  // P1 (Lane S1): the filter starts at the last-used chain now, so a
  // pick in one test must not leak into the next.
  localStorage.clear();
  mockRefreshHistory.mockResolvedValue(undefined);
  mockLoadMoreHistory.mockResolvedValue(undefined);
  vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
  vi.mocked(chainConfig).mockImplementation((chain: ChainId) => {
    const known = CHAINS[chain as ChainKey];
    if (known) return known as unknown as ReturnType<typeof chainConfig>;
    // The filter is the shared picker over all 87 chains now; chains
    // outside this test's 22 get a plain label.
    return {
      displayName: chain,
      symbol: chain.toUpperCase(),
    } as unknown as ReturnType<typeof chainConfig>;
  });
});

const emptyHistory: HistoryState = { status: 'empty', txs: [] };
const perChainEmpty = (): Record<ChainKey, HistoryState> => ({
  btc: emptyHistory,
  eth: emptyHistory,
  trx: emptyHistory,
  ton: emptyHistory,
  sol: emptyHistory,
  bsc: emptyHistory,
  matic: emptyHistory,
  arb: emptyHistory,
  op: emptyHistory,
  base: emptyHistory,
  avax: emptyHistory,
  gnosis: emptyHistory,
  celo: emptyHistory,
  linea: emptyHistory,
  mantle: emptyHistory,
  scroll: emptyHistory,
  opbnb: emptyHistory,
  metis: emptyHistory,
  aurora: emptyHistory,
  fantom: emptyHistory,
  ltc: emptyHistory,
  doge: emptyHistory,
});

describe('transaction history screen', () => {
  it('names the wait while history loads, with the header visible', async () => {
    // P0-6: the loading state was one bare skeleton, no words at all.
    const loading: HistoryState = { status: 'loading', txs: [] };
    setWallet({
      ...perChainEmpty(),
      btc: loading,
      eth: loading,
      trx: loading,
      ton: loading,
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Activity');
      expect(mounted.div.textContent).toContain('Loading…');
      expect(mounted.div.querySelector('[data-slot="skeleton"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('lists transactions across chains, newest first', async () => {
    setWallet({
      ...perChainEmpty(),
      eth: { status: 'loaded', txs: [tx('0xeth1', 'eth', 'in', '1000000000000000000')] },
      btc: { status: 'loaded', txs: [tx('btctx1', 'btc', 'out', '50000')] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('0xeth1');
      expect(mounted.div.textContent).toContain('btctx1');
      expect(mounted.div.textContent).toContain('1 ETH');
      expect(mounted.div.textContent).toContain('0.0005 BTC');
      // Lane G3 (T02): each row link is the tap target — its two-line
      // content is only 42px tall, so the link carries min-h-11.
      const rowLink = mounted.div.querySelector(
        'a[href$="/transactions/0xeth1"]',
      ) as HTMLAnchorElement | null;
      expect(rowLink).not.toBeNull();
      expect(rowLink?.className).toContain('min-h-11');
    } finally {
      await mounted.cleanup();
    }
  });

  it('filters by chain when the chain picker changes', async () => {
    setWallet({
      ...perChainEmpty(),
      eth: { status: 'loaded', txs: [tx('0xeth1', 'eth', 'in', '1000000000000000000')] },
      btc: { status: 'loaded', txs: [tx('btctx1', 'btc', 'out', '50000')] },
    });
    const mounted = await mountScreen();
    try {
      // P1 (Lane S1): the filter is the shared search picker now, not
      // a native select — open it and pick Ethereum by label; the
      // Bitcoin row must go.
      const input = mounted.div.querySelector<HTMLInputElement>(
        '#history-chain-filter',
      );
      expect(input).not.toBeNull();
      await act(async () => {
        input?.focus();
        input?.click();
      });
      const option = [...mounted.div.querySelectorAll('[role="option"]')].find(
        (candidate) =>
          candidate
            .querySelector('[data-chain-option-name]')
            ?.textContent?.startsWith('Ethereum '),
      );
      expect(option).not.toBeUndefined();
      await act(async () => {
        (option as HTMLElement).click();
      });
      expect(mounted.div.textContent).toContain('0xeth1');
      expect(mounted.div.textContent).not.toContain('btctx1');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the empty state when every chain has no transactions', async () => {
    setWallet(perChainEmpty());
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      // Lane X (Lane D #111): the repeat line under the heading is gone
      // — the heading already says it.
      expect(mounted.div.querySelector('a[href="/receive"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the no-wallet empty state when there is no vault', async () => {
    // Lane 2: with no vault every chain fails with no-address, and the
    // old screen rendered nothing below the filter — a blank void.
    // Now it says so, with the way out.
    setWallet(
      {
        ...perChainEmpty(),
        btc: { status: 'unavailable', reason: 'no-address', txs: [] },
        eth: { status: 'unavailable', reason: 'no-address', txs: [] },
        trx: { status: 'unavailable', reason: 'no-address', txs: [] },
        ton: { status: 'unavailable', reason: 'no-address', txs: [] },
      },
      'no-vault',
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No wallet yet');
      // Lane X (Lane D #106): the repeat line under the heading is gone
      // — the heading already says it.
      expect(mounted.div.querySelector('a[href="/create-wallet"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the unavailable note and a retry for a failed chain when the wallet has activity', async () => {
    // The Retry appears because the wallet HAS activity (a loaded BTC
    // transaction), so the failed TRON fetch is a real failure worth
    // retrying.
    setWallet({
      ...perChainEmpty(),
      btc: { status: 'loaded', txs: [tx('btctx1', 'btc', 'out', '50000')] },
      trx: { status: 'unavailable', reason: 'down', txs: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain("Partial — couldn't check TRON.");
      expect(mounted.div.textContent).toContain('Details');
      expect(mounted.div.textContent).toContain('Retry');
    } finally {
      await mounted.cleanup();
    }
  });

  it('never shows "No transactions yet" when every shown chain failed (Lane C, merged)', async () => {
    // Merged (Lane C + marketing-fix): a failed history is not an empty
    // history, so the empty message must not show - and the unavailable
    // block is withheld while the wallet has no activity, so neither
    // state shows here.
    setWallet({
      ...perChainEmpty(),
      btc: { status: 'unavailable', reason: 'down', txs: [] },
      eth: { status: 'unavailable', reason: 'down', txs: [] },
      trx: { status: 'error', reason: 'down', txs: [] },
      ton: { status: 'unavailable', reason: 'down', txs: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain('history unavailable');
      expect(mounted.div.textContent).not.toContain('Retry');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows neither state when filtered to a failed chain with no activity (Lane C, merged)', async () => {
    // Merged: filtered to the failed chain, nothing loaded - no empty
    // message (nothing earned it) and no unavailable block (no activity).
    setWallet({
      ...perChainEmpty(),
      eth: { status: 'unavailable', reason: 'down', txs: [] },
    });
    const mounted = await mountScreen();
    try {
      // P1 (Lane S1): the filter is the shared search picker now, not
      // a native select — open it and pick Ethereum by label.
      const input = mounted.div.querySelector<HTMLInputElement>(
        '#history-chain-filter',
      );
      expect(input).not.toBeNull();
      await act(async () => {
        input?.focus();
        input?.click();
      });
      const option = [...mounted.div.querySelectorAll('[role="option"]')].find(
        (candidate) =>
          candidate
            .querySelector('[data-chain-option-name]')
            ?.textContent?.startsWith('Ethereum '),
      );
      expect(option).not.toBeUndefined();
      await act(async () => {
        (option as HTMLElement).click();
      });
      expect(mounted.div.textContent).not.toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain('history unavailable');
      expect(mounted.div.textContent).not.toContain('Retry');
    } finally {
      await mounted.cleanup();
    }
  });

  // NOTE (merge): Lane C's "shows both states when one chain loaded empty
  // and another failed" is dropped - on this screen the two states are
  // mutually exclusive by construction (the empty message renders only
  // when rows.length === 0; the unavailable block only when rows.length
  // > 0). The same scenario is covered by the test below, which asserts
  // only the empty state. "Both states together" is a Recent Activity
  // behaviour, where the gates are independent.
  it('shows only the empty state for a failed chain when the wallet has no activity', async () => {
    // Marketing fix, Lane 1: a fresh wallet with no transactions shows
    // "No transactions yet", not "history unavailable" + a dead Retry.
    setWallet({
      ...perChainEmpty(),
      trx: { status: 'unavailable', reason: 'down', txs: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain('history unavailable');
      expect(mounted.div.textContent).not.toContain('Retry');
    } finally {
      await mounted.cleanup();
    }
  });

  it('names a failed chain quietly in the empty state (F4, I-17)', async () => {
    // One chain failed while the rest loaded empty: the empty state
    // carries a quiet note naming it — no error block, no dead Retry
    // on a fresh wallet (the Lane C merged rule still holds).
    setWallet({
      ...perChainEmpty(),
      trx: { status: 'unavailable', reason: 'down', txs: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).toContain("couldn't check TRON");
      expect(mounted.div.textContent).not.toContain('history unavailable');
      expect(mounted.div.textContent).not.toContain('Retry');
    } finally {
      await mounted.cleanup();
    }
  });

  it('does not name chains without a devnet adapter as failed in devnet mode (S9-F03)', async () => {
    // In devnet mode only five chains have a testnet history source
    // (BTC, ETH Sepolia, TRON Nile, TON, SOL devnet); a chain with
    // no devnet adapter at all — Litecoin here, which has mainnet
    // history but no devnet adapter — reports 'No history adapter
    // is available for this chain.' because there is no testnet
    // history source for it. Those chains were never tried, so the
    // empty state must not name them as "temporarily unreachable" —
    // it names the devnet scope honestly instead.
    vi.mocked(availableFor).mockReturnValue([
      'btc',
      'eth',
      'trx',
      'ton',
      'sol',
      'ltc',
    ]);
    setWallet(
      {
        ...perChainEmpty(),
        ltc: {
          status: 'unavailable',
          reason: 'No history adapter is available for this chain.',
          txs: [],
        },
      },
      undefined,
      { devnetEnabled: true },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain("couldn't check");
      expect(mounted.div.textContent).toContain(
        'Devnet testnet history only.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('does not name vault-path no-adapter chains as failed in devnet mode (S9-F03)', async () => {
    // The vault path (refreshHistory) reports a missing adapter as
    // 'no-adapter', not the tracker's sentence — the exclusion must
    // cover both literals (probe 3 caught the first version missing
    // this one live: the 22-chain note survived the fix).
    vi.mocked(availableFor).mockReturnValue([
      'btc',
      'eth',
      'trx',
      'ton',
      'sol',
      'ltc',
    ]);
    setWallet(
      {
        ...perChainEmpty(),
        ltc: { status: 'unavailable', reason: 'no-adapter', txs: [] },
      },
      undefined,
      { devnetEnabled: true },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain("couldn't check");
      expect(mounted.div.textContent).toContain('Devnet testnet history only.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('does not name devnet chains with no testnet history source as failed (S9-F03 extension)', async () => {
    // Devnet extension (2026-12-08): the new devnet chains have a
    // balance adapter but no testnet history source, so their
    // history reports unavailable with the "not connected" reason —
    // BNB Smart Chain here. That is by design, not a failure, so
    // the empty state must not name it "temporarily unreachable".
    vi.mocked(availableFor).mockReturnValue([
      'btc',
      'eth',
      'trx',
      'ton',
      'sol',
      'bsc',
    ]);
    setWallet(
      {
        ...perChainEmpty(),
        bsc: {
          status: 'unavailable',
          reason:
            'History is not connected for BNB Smart Chain yet — no keyless indexer covers this chain, so only the balance shows here.',
          txs: [],
        },
      },
      undefined,
      { devnetEnabled: true },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain("couldn't check");
      expect(mounted.div.textContent).toContain('Devnet testnet history only.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('still names a genuinely failed devnet chain in devnet mode (S9-F03)', async () => {
    // The exclusion is only for chains with no devnet adapter: a
    // devnet chain that really failed (Sepolia 429) is still named.
    setWallet(
      {
        ...perChainEmpty(),
        eth: { status: 'unavailable', reason: 'down', txs: [] },
      },
      undefined,
      { devnetEnabled: true },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).toContain("couldn't check Ethereum");
      expect(mounted.div.textContent).toContain('Devnet testnet history only.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('names no-adapter chains on mainnet as before (S9-F03 scope guard)', async () => {
    // The devnet exclusion is gated on devnet mode: on mainnet the
    // same unavailable states are still named (mainnet behaviour
    // byte-identical).
    vi.mocked(availableFor).mockReturnValue([
      'btc',
      'eth',
      'trx',
      'ton',
      'sol',
      'matic',
    ]);
    setWallet({
      ...perChainEmpty(),
      sol: { status: 'unavailable', reason: 'no-adapter', txs: [] },
      matic: {
        status: 'unavailable',
        reason: 'No history adapter is available for this chain.',
        txs: [],
      },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain("couldn't check Solana, Polygon");
      expect(mounted.div.textContent).not.toContain('Devnet —');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the last-known time from fetchedAtMs for a failed chain with cached transactions', async () => {
    setWallet({
      ...perChainEmpty(),
      trx: {
        status: 'error',
        reason: 'down',
        txs: [tx('0xtrx1', 'trx', 'in', '1000000')],
        stale: true,
        fetchedAtMs: 1700000000000,
      },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain("Partial — couldn't check TRON.");
      expect(mounted.div.textContent).toContain('Details');
      expect(mounted.div.textContent).toContain('Last known TRON activity from');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the empty state when no transaction history is available', async () => {
    vi.mocked(availableFor).mockReturnValue([]);
    setWallet(perChainEmpty());
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #109): "No history on any chain yet."
      expect(mounted.div.textContent).toContain('No transactions yet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the unlock prompt when the vault is locked and no chain loaded (A-8)', async () => {
    // Locked vault: every chain fails with no-address and none loads,
    // so the old screen rendered nothing below the filter.
    setWallet(
      {
        ...perChainEmpty(),
        btc: { status: 'unavailable', reason: 'no-address', txs: [] },
        eth: { status: 'unavailable', reason: 'no-address', txs: [] },
        trx: { status: 'unavailable', reason: 'no-address', txs: [] },
        ton: { status: 'unavailable', reason: 'no-address', txs: [] },
      },
      'locked',
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Locked.');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('counts the chains already checked while history loads', async () => {
    // Item 7 (b): the wait is counted, not a bare spinner.
    const loading: HistoryState = { status: 'loading', txs: [] };
    setWallet({
      ...perChainEmpty(),
      btc: loading,
      eth: loading,
      trx: loading,
      ton: loading,
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Loading…');
      expect(mounted.div.textContent).toContain('0/4 chains…');
    } finally {
      await mounted.cleanup();
    }
  });

  // Item 7 (a): the wallet switcher. The public Ethereum Foundation
  // address is used as the watch-only wallet (public, read-only).
  const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';

  function setWalletWithWatchOnly(): void {
    vi.mocked(useWallet).mockReturnValue({
      history: perChainEmpty(),
      refreshHistory: mockRefreshHistory,
      vaultState: 'unlocked',
      vaultAccount: { account: 0, index: 0 },
      devnetEnabled: false,
      vaultAddresses: {
        btc: [],
        eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        trx: [],
        ton: [],
      },
      addresses: {
        eth: [{ chain: 'eth', index: 0, address: EF_ADDRESS }],
        bsc: [{ chain: 'bsc', index: 0, address: EF_ADDRESS }],
      },
      // One 0x address stored once per EVM chain (the fan-out): the
      // switcher must still show it as ONE wallet, not two.
      xpubs: {
        eth: {
          chain: 'eth',
          xpub: EF_ADDRESS,
          label: 'Ethereum Foundation',
          derivedCount: 1,
        },
        bsc: {
          chain: 'bsc',
          xpub: EF_ADDRESS,
          label: 'Ethereum Foundation',
          derivedCount: 1,
        },
      },
    } as unknown as ReturnType<typeof useWallet>);
  }

  async function flushDirectFetch(): Promise<void> {
    // The direct path dynamically imports the tracker, then awaits one
    // adapter call per chain — several macrotasks, flushed in act.
    for (let i = 0; i < 5; i += 1) {
      await act(async () => {
        await new Promise((resolve) => {
          setTimeout(resolve, 0);
        });
      });
    }
  }

  async function selectWallet(
    div: HTMLDivElement,
    value: string,
  ): Promise<void> {
    const select = div.querySelector<HTMLSelectElement>('#history-wallet');
    expect(select).not.toBeNull();
    await act(async () => {
      const setter = Object.getOwnPropertyDescriptor(
        window.HTMLSelectElement.prototype,
        'value',
      )?.set;
      setter?.call(select, value);
      select?.dispatchEvent(new Event('change', { bubbles: true }));
    });
    await flushDirectFetch();
  }

  it('shows one switcher option per watch-only wallet and opens on it when the vault is empty', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [tx('0xef1', 'eth', 'in', '1000000000000000000')],
      source: 'stub',
      fetchedAt: 1,
    });
    setWalletWithWatchOnly();
    const mounted = await mountScreen();
    try {
      const select = mounted.div.querySelector<HTMLSelectElement>('#history-wallet');
      expect(select).not.toBeNull();
      // Lane 4B (mobile shell): the wallet switcher is a 44px touch
      // target, and so is the track link above it. jsdom does no
      // layout, so the tests assert the classes that set the height.
      expect(select?.className).toContain('min-h-11');
      const trackLink = mounted.div.querySelector('a[href="/track"]');
      expect(trackLink?.textContent).toContain('Track');
      expect(trackLink?.className).toContain('min-h-11');
      // Vault + ONE watch-only option (not one per fanned-out chain).
      expect(select?.querySelectorAll('option').length).toBe(2);
      expect(select?.textContent).toContain('Ethereum Foundation');
      // Labelled wallet: "Name — address", never the address twice.
      expect(select?.textContent).toContain(
        'Ethereum Foundation — 0xde0B…7BAe',
      );
      // Watch-only display programme (audit F4/F5): the vault wallet
      // has no transactions in the mocked context, so the screen opens
      // on the watched wallet instead of a blank vault — its history
      // shows at 0 taps, no switcher tap needed.
      const watchId = `watch:${EF_ADDRESS.toLowerCase()}`;
      await flushDirectFetch();
      expect(select?.value).toBe(watchId);
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'eth',
        EF_ADDRESS,
        25,
        { devnet: false },
      );
      expect(mounted.div.textContent).toContain('0xef1');
      expect(mounted.div.textContent).not.toContain('Watch-only.');
      // Flipping back to the vault shows its empty state.
      await selectWallet(mounted.div, 'vault');
      expect(mounted.div.textContent).toContain('No transactions yet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps a stored wallet choice instead of auto-selecting the watched wallet', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [tx('0xef1', 'eth', 'in', '1000000000000000000')],
      source: 'stub',
      fetchedAt: 1,
    });
    window.localStorage.setItem('bawa:activity-wallet', 'vault');
    setWalletWithWatchOnly();
    const mounted = await mountScreen();
    try {
      const select = mounted.div.querySelector<HTMLSelectElement>('#history-wallet');
      expect(select?.value).toBe('vault');
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain('0xef1');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the honest empty state for a watch-only wallet with no transactions', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 1,
    });
    setWalletWithWatchOnly();
    const mounted = await mountScreen();
    try {
      const watchId = `watch:${EF_ADDRESS.toLowerCase()}`;
      await selectWallet(mounted.div, watchId);
      expect(mounted.div.textContent).toContain('No transactions yet');
      expect(mounted.div.textContent).not.toContain('0xef1');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no wallet switcher when there is only the vault wallet', async () => {
    setWallet(perChainEmpty(), 'unlocked');
    const mounted = await mountScreen();
    try {
      expect(
        mounted.div.querySelector('#history-wallet'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers Load more when a chain returned a full page, and widens the window on tap (audit W-15)', async () => {
    const fullPage = Array.from({ length: 25 }, (_, index) =>
      tx(`0xeth${index}`, 'eth', 'in', '1000000000000000000'),
    );
    setWallet({
      ...perChainEmpty(),
      eth: { status: 'loaded', txs: fullPage },
    });
    const mounted = await mountScreen();
    try {
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Load more',
      );
      expect(button).not.toBeUndefined();
      await act(async () => {
        (button as HTMLButtonElement).click();
      });
      expect(mockLoadMoreHistory).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('hides Load more when no chain returned a full page (audit W-15)', async () => {
    setWallet({
      ...perChainEmpty(),
      eth: { status: 'loaded', txs: [tx('0xeth1', 'eth', 'in', '1000000000000000000')] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('0xeth1');
      expect(mounted.div.textContent).not.toContain('Load more');
    } finally {
      await mounted.cleanup();
    }
  });

  it('widens the watch-only fetch window on Load more (audit W-15)', async () => {
    const fullPage = Array.from({ length: 25 }, (_, index) =>
      tx(`0xef${index}`, 'eth', 'in', '1000000000000000000'),
    );
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: fullPage,
      source: 'stub',
      fetchedAt: 1,
    });
    setWalletWithWatchOnly();
    const mounted = await mountScreen();
    try {
      await flushDirectFetch();
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'eth',
        EF_ADDRESS,
        25,
        { devnet: false },
      );
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Load more',
      );
      expect(button).not.toBeUndefined();
      await act(async () => {
        (button as HTMLButtonElement).click();
      });
      await flushDirectFetch();
      // The wider window re-fetches at 50, and the rows already
      // shown stay on screen while it loads.
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'eth',
        EF_ADDRESS,
        50,
        { devnet: false },
      );
      expect(mounted.div.textContent).toContain('0xef0');
    } finally {
      await mounted.cleanup();
    }
  });

  it('filters by direction with the segmented control (Batch 8)', async () => {
    setWallet({
      ...perChainEmpty(),
      eth: {
        status: 'loaded',
        txs: [
          tx('0xin1', 'eth', 'in', '1000000000000000000'),
          tx('0xout1', 'eth', 'out', '500000000000000000'),
        ],
      },
    });
    const mounted = await mountScreen();
    try {
      const sent = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Sent',
      );
      expect(sent).not.toBeUndefined();
      await act(async () => {
        (sent as HTMLButtonElement).click();
      });
      expect(sent?.getAttribute('aria-pressed')).toBe('true');
      expect(mounted.div.textContent).toContain('0xout1');
      expect(mounted.div.textContent).not.toContain('0xin1');
      const received = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Received',
      );
      await act(async () => {
        (received as HTMLButtonElement).click();
      });
      expect(mounted.div.textContent).toContain('0xin1');
      expect(mounted.div.textContent).not.toContain('0xout1');
    } finally {
      await mounted.cleanup();
    }
  });
});
