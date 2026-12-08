// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { RecentActivity, RECENT_ACTIVITY_ROW_LIMIT } from './recent-activity';
import { useWallet } from '../state/wallet-context';
import { availableFor, chainConfig } from '../wallet/chains';
import type { HistoryState } from '../state/wallet-context';
import type { ChainId } from '../engine/boundary';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

vi.mock('../wallet/chains', () => ({
  availableFor: vi.fn(),
  chainConfig: vi.fn(),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const CHAINS = {
  btc: { displayName: 'Bitcoin', symbol: 'BTC' },
  eth: { displayName: 'Ethereum', symbol: 'ETH' },
  trx: { displayName: 'TRON', symbol: 'TRX' },
  ton: { displayName: 'TON', symbol: 'TON' },
} as const;

type ChainKey = keyof typeof CHAINS;

const mockRefreshHistory = vi.fn();

function setWallet(
  history: Record<ChainKey, HistoryState>,
  vaultState: 'locked' | 'unlocked' | 'no-vault' = 'unlocked',
): void {
  vi.mocked(useWallet).mockReturnValue({
    history,
    refreshHistory: mockRefreshHistory,
    vaultState,
  } as unknown as ReturnType<typeof useWallet>);
}

async function mountComponent(props?: {
  hideBalance?: boolean;
  chains?: readonly ChainId[];
}) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter>
        <RecentActivity
          hideBalance={props?.hideBalance}
          chains={props?.chains}
        />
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
  mockRefreshHistory.mockResolvedValue(undefined);
  vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
  vi.mocked(chainConfig).mockImplementation(
    (chain: ChainId) =>
      CHAINS[chain as ChainKey] as unknown as ReturnType<typeof chainConfig>,
  );
});

const emptyHistory: HistoryState = { status: 'empty', txs: [] };

function historyFor(
  overrides: Partial<Record<ChainKey, HistoryState>>,
): Record<ChainKey, HistoryState> {
  return { btc: emptyHistory, eth: emptyHistory, trx: emptyHistory, ton: emptyHistory, ...overrides };
}

function retryButtons(div: HTMLDivElement): HTMLButtonElement[] {
  return [...div.querySelectorAll('button')].filter(
    (candidate) => candidate.textContent === 'Retry',
  ) as HTMLButtonElement[];
}

describe('recent activity', () => {
  it('shows no Retry when every unavailable chain has no address', async () => {
    // The no-address chains render no per-row Retry (the gate hides
    // Retry where there is no address to retry for); the screen shows
    // the heading only, with no dead Retry buttons.
    setWallet(
      historyFor({
        btc: { status: 'unavailable', reason: 'no-address', txs: [] },
        eth: { status: 'unavailable', reason: 'no-address', txs: [] },
        trx: { status: 'unavailable', reason: 'no-address', txs: [] },
        ton: { status: 'unavailable', reason: 'no-address', txs: [] },
      }),
    );
    const mounted = await mountComponent();
    try {
      expect(retryButtons(mounted.div)).toHaveLength(0);
    } finally {
      await mounted.cleanup();
    }
  });

  it('collapses several failed chains into one line with a single Retry (Deep Audit 2, A-F6)', async () => {
    // The old code rendered one full-width error card per failed
    // chain, each with its own Retry — a 9-chain failure pushed the
    // rows off screen. Now the names stay in one sentence with one
    // Retry; no-address chains still render no line at all.
    setWallet(
      historyFor({
        btc: { status: 'error', reason: 'down', txs: [] },
        eth: { status: 'error', reason: 'down', txs: [] },
        trx: { status: 'unavailable', reason: 'no-address', txs: [] },
      }),
    );
    const mounted = await mountComponent();
    try {
      expect(mounted.div.textContent).toContain('History incomplete');
      expect(mounted.div.textContent).toContain('Bitcoin history unavailable');
      expect(mounted.div.textContent).toContain('Ethereum history unavailable');
      expect(mounted.div.textContent).not.toContain('TRON history unavailable');
      expect(retryButtons(mounted.div)).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows one Retry for the failed chain and no row at all for no-address chains', async () => {
    // 1B-F09: a no-address chain is not a failure — it renders no
    // "X history unavailable" line at all (the old code named it,
    // with no Retry). Deep Audit 2 (A-F6): the failed chains share
    // one collapsed line with a single Retry.
    setWallet(
      historyFor({
        btc: { status: 'error', reason: 'down', txs: [] },
        eth: { status: 'unavailable', reason: 'no-address', txs: [] },
      }),
    );
    const mounted = await mountComponent();
    try {
      expect(mounted.div.textContent).toContain('Bitcoin history unavailable');
      expect(mounted.div.textContent).not.toContain('Ethereum history unavailable');
      expect(retryButtons(mounted.div)).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('caps the rows at the preview limit and points at the full list (1B-F08)', async () => {
    const txs = Array.from({ length: RECENT_ACTIVITY_ROW_LIMIT + 3 }, (_, i) => ({
      hash: `0x${i.toString(16).padStart(3, '0')}`,
      chain: 'eth' as const,
      networkId: 'eip155:1',
      direction: 'out' as const,
      amountBaseUnits: '100000000000000000',
      counterparty: '0xRecipient',
      timestamp: 1700000000000 - i * 1000,
      status: 'confirmed' as const,
      explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
    }));
    setWallet(
      historyFor({
        eth: { status: 'loaded', txs },
      }),
    );
    const mounted = await mountComponent();
    try {
      expect(mounted.div.textContent).toContain(
        `Showing the latest ${RECENT_ACTIVITY_ROW_LIMIT} of ${RECENT_ACTIVITY_ROW_LIMIT + 3}`,
      );
      // Only the capped rows render: the oldest tx's hash is absent.
      expect(mounted.div.innerHTML).not.toContain(
        `0x${(RECENT_ACTIVITY_ROW_LIMIT + 2).toString(16).padStart(3, '0')}`,
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('links the section header to /transactions', async () => {
    // H1 (S1 H7): the single Activity destination is the "See all"
    // link in the Recent activity header — the preview now renders
    // at every width, so the link must live here, not only in a
    // desktop column.
    setWallet(
      historyFor({
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'out',
              amountBaseUnits: '250000000000000000',
              counterparty: '0xRecipient',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
      }),
    );
    const mounted = await mountComponent();
    try {
      const link = mounted.div.querySelector(
        'section[aria-label="Activity"] a[href="/transactions"]',
      ) as HTMLAnchorElement | null;
      expect(link).not.toBeNull();
      expect(link?.textContent).toBe('See all');
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the chains still loading under the rows (H1 H8)', async () => {
    // H1 (S1 H8): history lands per chain, so the preview shows its
    // rows as soon as the first chain answers — and says plainly
    // which chains are still being checked, instead of leaving the
    // preview blank until the slowest chain settles.
    setWallet(
      historyFor({
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'out',
              amountBaseUnits: '250000000000000000',
              counterparty: '0xRecipient',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
        btc: { status: 'loading', txs: [] },
        trx: { status: 'loading', txs: [] },
        ton: { status: 'loading', txs: [] },
      }),
    );
    const mounted = await mountComponent();
    try {
      expect(mounted.div.textContent).toContain('0.25 ETH');
      expect(mounted.div.textContent).toContain('Checked 1 of 4 chains…');
    } finally {
      await mounted.cleanup();
    }
  });

  it('while locked, unavailable history names the lock without its own Unlock button', async () => {
    // S2-03: RecentActivity carries no Unlock of its own — the
    // dashboard hero above it is the one Unlock action. The locked
    // notice names the lock only, and no Retry is offered.
    setWallet(
      historyFor({
        btc: { status: 'unavailable', reason: 'no-address', txs: [] },
        eth: { status: 'unavailable', reason: 'no-address', txs: [] },
      }),
      'locked',
    );
    const mounted = await mountComponent();
    try {
      expect(retryButtons(mounted.div)).toHaveLength(0);
      expect(mounted.div.textContent).toContain('Locked. Unlock above to see activity.');
      expect(mounted.div.querySelector('a[href="/lock"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('masks activity amounts when hide-balance is on (Lane C, H-02)', async () => {
    // The hero and the asset rows masked while the rail still
    // printed real amounts — the privacy toggle leaked exactly
    // where a bystander would see transaction sizes.
    setWallet(
      historyFor({
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'out',
              amountBaseUnits: '250000000000000000',
              counterparty: '0xRecipient',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
      }),
    );
    const mounted = await mountComponent({ hideBalance: true });
    try {
      expect(mounted.div.textContent).toContain('••••••');
      expect(mounted.div.textContent).not.toContain('0.25 ETH');
      // Direction, counterparty, date and status stay visible —
      // only the amount masks.
      expect(mounted.div.textContent).toContain('Sent');
      expect(mounted.div.textContent).toContain('Confirmed');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows only the viewed wallet’s chains when a chain filter is passed (Lane C, F-01)', async () => {
    // Viewing one watched wallet must not show another wallet's
    // history: a BTC view filters the rail to BTC's chains, so the
    // first wallet's ETH rows vanish and the empty state reads.
    setWallet(
      historyFor({
        eth: {
          status: 'loaded',
          txs: [
            {
              hash: '0xabc',
              chain: 'eth',
              networkId: 'eip155:1',
              direction: 'out',
              amountBaseUnits: '250000000000000000',
              counterparty: '0xRecipient',
              timestamp: 1700000000000,
              status: 'confirmed',
              explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
            },
          ],
        },
        btc: { status: 'empty', txs: [] },
      }),
    );
    const mounted = await mountComponent({ chains: ['btc'] });
    try {
      expect(mounted.div.textContent).not.toContain('0.25 ETH');
      expect(mounted.div.textContent).toContain('No activity yet');
    } finally {
      await mounted.cleanup();
    }
  });
});
