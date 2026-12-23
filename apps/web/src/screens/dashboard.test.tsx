// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { DashboardScreen } from './dashboard';
import { useWallet } from '../state/wallet-context';
import { availableFor, chainConfig } from '../wallet/chains';
import { DEFAULT_TOKENS, tokenKeyOf } from '../wallet/tokens';
import {
  resetPriceMountFreshnessForTests,
  saveCachedPrices,
  type PriceMap,
} from '../wallet/prices';
import type { ChainId } from '../engine/boundary';
import type { BalanceState } from '../state/wallet-context';
import { templateAllowsFeature } from '../wallet/template-test';

vi.mock('../state/wallet-context', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../state/wallet-context')>()),
  useWallet: vi.fn(),
}));

vi.mock('../wallet/chains', () => {
  const chainConfig = vi.fn();
  return {
    availableFor: vi.fn(),
    chainConfig,
    // P1 Lane S1: add-token now statically imports the shared
    // ChainSearchSelect, which reads SUPPORTED_CHAINS at module scope
    // — the mock must provide it or the suite fails to collect. The
    // dashboard's own 22-chain fixture set, not the full 95.
    SUPPORTED_CHAINS: [
      'btc', 'eth', 'trx', 'ton', 'sol', 'bsc', 'matic', 'arb', 'op',
      'base', 'avax', 'gnosis', 'celo', 'linea', 'mantle', 'scroll',
      'opbnb', 'metis', 'aurora', 'fantom', 'ltc', 'doge',
    ],
    // Merge fix (Lane 5 moved filterChains here from
    // chain-search-select): the mock must provide it, because the
    // dashboard's import graph loads the picker, which re-exports it.
    // Same rule as the real helper, driven by the mocked chainConfig.
    filterChains: (chains: readonly ChainId[], query: string): ChainId[] => {
      const needle = String(query).trim().toLowerCase();
      if (needle === '') return [...chains];
      return chains.filter((chain) => {
        const config = chainConfig(chain);
        return (
          config.displayName.toLowerCase().includes(needle) ||
          config.symbol.toLowerCase().includes(needle) ||
          chain.toLowerCase().includes(needle)
        );
      });
    },
    // F5 (polish, D2): the mock must provide mainnetLabel — the
    // asset rows call it for the detail line. Same rule as the real
    // helper: a name that already ends in "Mainnet" stands as-is.
    mainnetLabel: (displayName: string): string =>
      /mainnet$/i.test(displayName.trim()) ? displayName : `${displayName} mainnet`,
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

function balancesFor(
  overrides: Partial<Record<ChainKey, BalanceState>>,
): Record<ChainKey, BalanceState> {
  const base: Record<ChainKey, BalanceState> = {
    btc: { status: 'unavailable', reason: 'no-adapter' },
    eth: { status: 'unavailable', reason: 'no-adapter' },
    trx: { status: 'unavailable', reason: 'no-adapter' },
    ton: { status: 'unavailable', reason: 'no-adapter' },
    sol: { status: 'unavailable', reason: 'no-adapter' },
    bsc: { status: 'unavailable', reason: 'no-adapter' },
    matic: { status: 'unavailable', reason: 'no-adapter' },
    arb: { status: 'unavailable', reason: 'no-adapter' },
    op: { status: 'unavailable', reason: 'no-adapter' },
    base: { status: 'unavailable', reason: 'no-adapter' },
    avax: { status: 'unavailable', reason: 'no-adapter' },
    gnosis: { status: 'unavailable', reason: 'no-adapter' },
    celo: { status: 'unavailable', reason: 'no-adapter' },
    linea: { status: 'unavailable', reason: 'no-adapter' },
    mantle: { status: 'unavailable', reason: 'no-adapter' },
    scroll: { status: 'unavailable', reason: 'no-adapter' },
    opbnb: { status: 'unavailable', reason: 'no-adapter' },
    metis: { status: 'unavailable', reason: 'no-adapter' },
    aurora: { status: 'unavailable', reason: 'no-adapter' },
    fantom: { status: 'unavailable', reason: 'no-adapter' },
    ltc: { status: 'unavailable', reason: 'no-adapter' },
    doge: { status: 'unavailable', reason: 'no-adapter' },
  };
  return { ...base, ...overrides };
}

const mockRefreshBalances = vi.fn();

function setWallet(balances: Record<ChainKey, BalanceState>, extra: Record<string, unknown> = {}): void {
  vi.mocked(useWallet).mockReturnValue({
    balances,
    refreshBalances: mockRefreshBalances,
    vaultState: 'unlocked',
    ...extra,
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
      <MemoryRouter initialEntries={['/']}>
        <DashboardScreen />
      </MemoryRouter>,
    );
  });
  return {
    div,
    rerender: async () => {
      await act(async () => {
        root.render(
          <MemoryRouter initialEntries={['/']}>
            <DashboardScreen />
          </MemoryRouter>,
        );
      });
    },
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
  // Mount-fetch freshness guard (fix-everything-remaining, Lane B,
  // item 5): the price-feed module remembers a recent fetch, so each
  // test — a fresh session with its own fetch stub — resets it, or
  // mounts after the first fetch would start 'ready' and never fetch.
  resetPriceMountFreshnessForTests();
  // Lane E: the hero-total cache persists in localStorage across
  // tests in this file, so a settled figure saved by one test
  // seeded the next test's hero (the Lane D skeleton test failed
  // in the full file while passing alone). Each test is a fresh
  // session with no last-known total unless it seeds one itself.
  window.localStorage.removeItem('bawa:hero-total-cache:v1');
  // Phase 4 (3B F9): the hide-zero preference persists in
  // localStorage. Deep Audit 2 (A UG-3) made hide-zero default ON,
  // so the suite pins it OFF here — most tests assert on zero rows.
  // The UG-3 test itself removes the key to exercise the default.
  window.localStorage.setItem('bawa:hide-zero:v1', 'false');
  mockRefreshBalances.mockResolvedValue(undefined);
  vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
  vi.mocked(chainConfig).mockImplementation(
    (chain: ChainId) => CHAINS[chain as ChainKey] as unknown as ReturnType<typeof chainConfig>,
  );
});

describe('dashboard screen', () => {
  // The dashboard fetches prices on mount now, so every test stubs the
  // price feed with fresh prices by default — no test ever hits the real
  // CoinGecko API. Tests that need a different feed re-stub it themselves.
  let fetchMock: ReturnType<typeof vi.fn>;
  beforeEach(() => {
    fetchMock = stubPriceFetch({ ok: true, status: 200, json: async () => freshPayload() });
  });
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows skeletons while balances load', async () => {
    setWallet(balancesFor({ btc: { status: 'loading' } }));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('[role="status"]')).not.toBeNull();
      expect(mounted.div.textContent).toContain('Loading Bitcoin balance');
    } finally {
      await mounted.cleanup();
    }
  });

  it('stacks the hero and actions in one column with no stretch (S1)', async () => {
    // S1 (single-column stacked): the hero grid is gone - hero and
    // actions stack in one column, so there is no taller column to
    // stretch against and no dead space below the price card.
    const mounted = await mountScreen();
    try {
      const root = mounted.div.firstElementChild as Element | null;
      expect(root?.className).toContain('space-y-6');
      expect(root?.className).not.toContain('lg:grid');
      expect(root?.className).not.toContain('lg:grid-cols-[7fr_5fr]');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows an exact zero; list controls live on Assets, not Home (Batch 1)', async () => {
    // Deep Audit 2 (A UG-3): hide-zero now defaults ON, so this
    // test pins the stored preference off first — it tests the
    // toggle from off, not the default.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'available', value: '1500000000000000000' },
      }),
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('0 BTC');
      expect(mounted.div.textContent).toContain('1.5 ETH');
      // Batch 1 button sweep: Add token / Hide zero / Hide small
      // duplicated the Assets filter bar and are gone from Home.
      // The persisted hide state still applies to the rows.
      const labels = [...mounted.div.querySelectorAll('button')].map(
        (candidate) => candidate.textContent,
      );
      expect(labels).not.toContain('Add token');
      expect(labels).not.toContain('Hide zero');
      expect(labels).not.toContain('Hide small');
    } finally {
      await mounted.cleanup();
    }
  });

  it('hides zero balances by default and summarises an all-zero wallet (Deep Audit 2, A UG-3 + A-F9)', async () => {
    // No stored preference: zero rows are hidden from the first
    // paint, and "Show all" reveals them under the summary line —
    // never a bare wall of $0.00 rows. The key is removed here
    // (the suite pins it off by default) so this test exercises the
    // true default. Token balances are settled to zero too — an
    // unsettled (loading) token row keeps the list non-empty, and
    // neither the "No non-zero balances" note nor the "No funds
    // yet" summary renders while anything is still loading.
    window.localStorage.removeItem('bawa:hide-zero:v1');
    const zeroTokenBalances = Object.fromEntries(
      DEFAULT_TOKENS.map((token) => [
        tokenKeyOf(token),
        { status: 'zero', value: '0' },
      ]),
    );
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      { tokenBalances: zeroTokenBalances },
    );
    const mounted = await mountScreen();
    try {
      // Loading settles fast (everything is mocked), but the note
      // only appears once it has — poll briefly, well inside the
      // test timeout, so a slow settle fails the assertion instead
      // of timing the test out (a timeout mid-act poisons the
      // tests that follow in this file).
      const start = Date.now();
      while (
        Date.now() - start < 4000 &&
        !(mounted.div.textContent ?? '').includes('No non-zero balances')
      ) {
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(mounted.div.textContent).toContain('No non-zero balances');
      expect(mounted.div.textContent).not.toContain('0 BTC');
      const showAll = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Show all',
      ) as HTMLButtonElement;
      expect(showAll).not.toBeUndefined();
      await act(async () => {
        showAll.click();
      });
      // The summary judges balances, not fiat values (A-F9), so it
      // fires here even though the mocked feed carries no token
      // prices — Show all reveals the rows under the summary line.
      expect(mounted.div.textContent).not.toContain('No funds yet');
      expect(mounted.div.textContent).toContain('0 BTC');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows unavailable, never zero, on a failed fetch', async () => {
    setWallet(balancesFor({ btc: { status: 'error', reason: 'boom' } }));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).not.toContain('0 BTC');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a $0.00 Partial total hero when every loaded balance is zero and a chain failed', async () => {
    // Marketing fix, Lane 1: a fresh wallet whose only failure is one
    // chain (the old SOL 403 / DOGE 429 shape) must not read the
    // alarming "$0.00 (Partial)" — the loaded total is genuinely $0.00,
    // so the hero is clean and the failure is a quiet note underneath.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'error', reason: 'rpc-error' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    window.localStorage.setItem('bawa:hide-zero:v1', 'true');
    const mounted = await mountScreen();
    try {
      // Owner order 2026-12-14: no '+' suffix on the figure; the
      // Partial total chip carries the lower-bound honesty.
      expect(heroAmount(mounted)).toBe('$0.00');
      expect(mounted.div.textContent).toContain('Partial');
      expect(mounted.div.textContent).not.toContain('Partial total');
      expect(mounted.div.textContent).not.toContain('Nothing here yet');
      // Diet: no collapsed-failure count line on the surface; the
      // detail is behind the Partial chip.
      expect(mounted.div.textContent).not.toContain("couldn't be checked");
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain("Some balances couldn't be checked.");
      expect(mounted.div.textContent).toContain("1 balance couldn't be checked. Affected: Ethereum");
      expect(mounted.div.querySelector('a[href="/assets/eth"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a genuinely fresh $0.00 with no status chip', async () => {
    // Fix-all Lane H, item 4b: every balance loaded as zero and nothing
    // failed — the hero is a clean $0.00, and the note under it says the
    // wallet holds nothing yet (as opposed to the partial case above,
    // where the same $0.00 carries the failure note instead).
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    const mounted = await mountScreen();
    try {
      expect(heroAmount(mounted)).toBe('$0.00');
      expect(mounted.div.textContent).not.toContain('(Partial)');
      expect(mounted.div.textContent).not.toContain('Nothing here yet.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('adds priced token values to the hero total', async () => {
    // Token gaps, item 7: 1 BTC ($62,683.00) + 25 USDC ($25.00).
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => ({
        ok: true,
        status: 200,
        json: async () =>
          url.includes('usd-coin')
            ? {
                ...freshPayload(),
                'usd-coin': { usd: 1, last_updated_at: Math.floor(Date.now() / 1000) - 30 },
              }
            : freshPayload(),
        headers: { get: () => null },
      })),
    );
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        tokenBalances: {
          'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
            status: 'available',
            value: '25000000',
          },
        },
      },
    );
    const mounted = await mountScreen();
    try {
      const start = Date.now();
      while (Date.now() - start < 10_000) {
        if (heroAmount(mounted) === '$62,708.00') break;
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(heroAmount(mounted)).toBe('$62,708.00');
    } finally {
      await mounted.cleanup();
    }
  });

  it('totals the vault and the watched wallet together, with the watched part shown separately', async () => {
    // Watch-only display programme (audit F2): a fresh HD wallet
    // ($0.00) plus a watched wallet holding 1 ETH ($1,774.93). The
    // hero used to be HD-only — $0.00 while the watched wallet held
    // real funds. Now it totals both, names the watched part, and
    // offers the switcher to view either wallet alone.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        watchBalances: balancesFor({
          eth: { status: 'available', value: '1000000000000000000' },
        }),
        watchTokenBalances: {},
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
        },
        vaultAddresses: {
          eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        },
        vaultAccount: { account: 0, index: 0 },
      },
    );
    const mounted = await mountScreen();
    try {
      const start = Date.now();
      while (Date.now() - start < 10_000) {
        if (heroAmount(mounted) === '$1,774.93') break;
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(heroAmount(mounted)).toBe('$1,774.93');
      expect(mounted.div.textContent).toContain('Your wallets $0.00');
      expect(mounted.div.textContent).toContain('Watched $1,774.93');
      // The switcher offers All wallets / the vault / the watched
      // wallet; switching to the watched wallet keeps the same total
      // and shows the view-only banner (without repeating the
      // address — the button and the address row already name it).
      expect(heroButtonLabel(mounted)).toContain('All wallets');
      await selectHeroWallet(mounted, 'Ethereum Foundation');
      expect(heroAmount(mounted)).toBe('$1,774.93');
      expect(heroButtonLabel(mounted)).toContain('Ethereum Foundation');
      expect(mounted.div.textContent).toContain('Watch-only');
      expect(mounted.div.textContent).not.toContain('View-only wallet');
    } finally {
      await mounted.cleanup();
    }
  });

  it("shows each watched wallet's own total when switched (hero-switcher fix, D1)", async () => {
    // Lane 1 D1: with EF (1 ETH) and BTC (1 BTC) watched, selecting
    // either wallet used to leave the figure at the combined
    // aggregate — the switcher promised what it could not deliver.
    // Each watched wallet now totals its own chains, so the figure
    // follows the selection.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    const BTC_ADDRESS = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        watchBalances: balancesFor({
          btc: { status: 'available', value: '100000000' },
          eth: { status: 'available', value: '1000000000000000000' },
        }),
        watchTokenBalances: {},
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
          btc: [{ index: 0, address: BTC_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
          btc: {
            chain: 'btc',
            xpub: BTC_ADDRESS,
            label: 'Satoshi',
            derivedCount: 1,
          },
        },
        vaultAddresses: {
          eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        },
        vaultAccount: { account: 0, index: 0 },
      },
    );
    const mounted = await mountScreen();
    try {
      const start = Date.now();
      while (Date.now() - start < 10_000) {
        if (heroAmount(mounted) === '$64,457.93') break;
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(heroAmount(mounted)).toBe('$64,457.93');
      expect(mounted.div.textContent).toContain('Watched $64,457.93');
      // The menu lists each wallet with its own total.
      await act(async () => {
        mounted.div.querySelector<HTMLButtonElement>('#hero-wallet')?.click();
      });
      const menuText = mounted.div.querySelector('#hero-wallet-menu')?.textContent ?? '';
      expect(menuText).toContain('Ethereum Foundation');
      expect(menuText).toContain('$1,774.93');
      expect(menuText).toContain('Satoshi');
      expect(menuText).toContain('$62,683.00');
      await act(async () => {
        // Close the menu again before selecting via the helper.
        mounted.div.querySelector<HTMLButtonElement>('#hero-wallet')?.click();
      });
      await selectHeroWallet(mounted, 'Ethereum Foundation');
      await waitForHeroAmount(mounted, '$1,774.93');
      expect(heroAmount(mounted)).toBe('$1,774.93');
      await selectHeroWallet(mounted, 'Satoshi');
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(heroAmount(mounted)).toBe('$62,683.00');
      await selectHeroWallet(mounted, 'All wallets');
      await waitForHeroAmount(mounted, '$64,457.93');
      expect(heroAmount(mounted)).toBe('$64,457.93');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a loading skeleton, never Unavailable, before the first settle (hero-switcher fix, D8)', async () => {
    setWallet(balancesFor({ btc: { status: 'loading' } }));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('[aria-label="Loading balances"]')).not.toBeNull();
      expect(mounted.div.querySelector('[data-hero-total]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 4 (A-N5): a very large total shrinks the hero figure
  // instead of wrapping mid-number — 1,000,000 BTC at the stubbed
  // $62,683 is $62,683,000,000.00 (18 characters), which wrapped
  // across 3 lines at the full display size on a 390 px phone.
  it('shrinks the hero figure for a very large total instead of wrapping it (Deep Audit 4, A-N5)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000000000' },
      }),
    );
    const mounted = await mountScreen();
    try {
      await waitForHeroAmount(mounted, '$62,683,000,000.00');
      expect(heroAmount(mounted)).toBe('$62,683,000,000.00');
      const figure = mounted.div.querySelector('[data-hero-total]');
      expect(figure).not.toBeNull();
      expect(figure?.className).toContain('text-title-lg');
      expect(figure?.className).not.toContain('text-display-lg');
    } finally {
      await mounted.cleanup();
    }
  });

  // Phase 7 (7B-2, progressive hero): once one native balance has
  // landed, the hero shows the settled-subset total at once instead
  // of holding the skeleton until the slowest chain settles — here
  // 1 BTC (≈ $62,683.00) while ETH is still loading.
  // Lane E (G6) deliberately reverses the old expectation: the
  // subset is a partial sum, so it carries the Partial badge and
  // the still-loading note from the first paint instead of
  // presenting as final with only an "Loading…" line.
  // Freshness stamps still wait for the first settle (no last-good
  // stamps exist yet); the full total replaces it in place.
  it('shows the settled-subset total with an updating note while one chain still loads (Phase 7, 7B-2)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'loading' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('[aria-label="Loading balances"]')).toBeNull();
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(heroAmount(mounted)).toBe('$62,683.00');
      expect(mounted.div.textContent).toContain('Partial');
      // Diet: still-loading detail behind the chip; no stamps.
      expect(mounted.div.textContent).not.toContain('Still loading, so this total may rise');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('Still loading, so this total may rise');
      expect(mounted.div.textContent).not.toContain('Prices updated');
      expect(mounted.div.textContent).not.toContain('Balances updated');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane D (price-loading fix, 2026-12-11): the progressive hero must
  // never show $0.00 while a viewed balance is still loading — the
  // settled subset is only the chains that have landed, so a funded
  // chain that has not landed yet would read as a false $0.00 in
  // 36px bold with only an "Loading…" line beneath it.
  // Here BTC, TRX and TON have landed as zero while ETH still loads:
  // the hero holds the loading skeleton until something real lands
  // or loading completes.
  it('holds the loading skeleton instead of a $0.00 progressive total while a chain still loads (Lane D)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'loading' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('[aria-label="Loading balances"]')).not.toBeNull();
      expect(mounted.div.querySelector('[data-hero-total]')).toBeNull();
      // Batch 5: one Loading signal (the skeleton), no status chip yet.
      expect(mounted.div.querySelector('[data-hero-status]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane E (G2, dust): a landed dust balance priced under half a
  // cent totals status 'total' with minorUnits 0 and text '$0.00' —
  // the progressive hero must hold the skeleton for it exactly as
  // for a zero subset, or a funded chain still loading reads as an
  // empty wallet.
  it('holds the skeleton for a dust-priced subset that rounds to $0.00 while a chain loads (Lane E, G2)', async () => {
    // The vault-only view takes its side total directly (the
    // combined view already collapses a zero-minor total to
    // Unavailable), so that is where dust painted $0.00.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '1' },
        eth: { status: 'loading' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        watchBalances: balancesFor({
          eth: { status: 'zero', value: '0' },
        }),
        watchTokenBalances: {},
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
        },
        vaultAddresses: {
          eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        },
        vaultAccount: { account: 0, index: 0 },
      },
    );
    const mounted = await mountScreen();
    try {
      // Wait for prices to land (the list provenance line), so the
      // subset total is really the dust $0.00, then assert the hero
      // never painted it.
      const start = Date.now();
      while (Date.now() - start < 4_000) {
        if (mounted.div.textContent?.includes('Updated just now')) break;
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(mounted.div.textContent).toContain('Updated just now');
      await selectHeroWallet(mounted, 'My wallet');
      expect(mounted.div.querySelector('[aria-label="Loading balances"]')).not.toBeNull();
      expect(mounted.div.querySelector('[data-hero-total]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane E (G1, cache poisoning): the hero-total cache must only
  // ever hold a settled total. While the watched side still loads,
  // the progressive figure shows but nothing is persisted — the
  // full-input total in that window understates (or reads $0.00),
  // and persisting it would seed the next open with a false
  // "Last known total". Once settled, the figure is saved.
  it('never caches a progressive hero total, only the settled one (Lane E, G1)', async () => {
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    window.localStorage.removeItem('bawa:hero-total-cache:v1');
    const extra = {
      watchTokenBalances: {},
      addresses: {
        eth: [{ index: 0, address: EF_ADDRESS }],
      },
      xpubs: {
        eth: {
          chain: 'eth',
          xpub: EF_ADDRESS,
          label: 'Ethereum Foundation',
          derivedCount: 1,
        },
      },
      vaultAddresses: {
        eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
      },
      vaultAccount: { account: 0, index: 0 },
    };
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        ...extra,
        watchBalances: balancesFor({
          eth: { status: 'loading' },
        }),
      },
    );
    const mounted = await mountScreen();
    try {
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(heroAmount(mounted)).toBe('$62,683.00');
      expect(hasPartialBadge(mounted)).toBe(true);
      expect(window.localStorage.getItem('bawa:hero-total-cache:v1')).toBeNull();
      // The watched side settles at zero: now the settled total is
      // cached for the next open.
      setWallet(
        balancesFor({
          btc: { status: 'available', value: '100000000' },
          eth: { status: 'zero', value: '0' },
          trx: { status: 'zero', value: '0' },
          ton: { status: 'zero', value: '0' },
        }),
        {
          ...extra,
          watchBalances: balancesFor({
            eth: { status: 'zero', value: '0' },
          }),
        },
      );
      await mounted.rerender();
      await waitForHeroAmount(mounted, '$62,683.00');
      const cached = window.localStorage.getItem('bawa:hero-total-cache:v1');
      expect(cached).not.toBeNull();
      expect(cached).toContain('$62,683.00');
    } finally {
      window.localStorage.removeItem('bawa:hero-total-cache:v1');
      await mounted.cleanup();
    }
  });

  // Lane E (G4): the switcher menu must not print a loading side's
  // total — a zero vault beside a still-loading watched wallet used
  // to read "All wallets $0.00". The combined line reads
  // "Loading…" while the settled vault keeps its honest $0.00.
  it('shows Loading… in the switcher menu for a loading side, never $0.00 (Lane E, G4)', async () => {
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        watchBalances: balancesFor({
          eth: { status: 'loading' },
        }),
        watchTokenBalances: {},
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
        },
        vaultAddresses: {
          eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        },
        vaultAccount: { account: 0, index: 0 },
      },
    );
    const mounted = await mountScreen();
    try {
      await act(async () => {
        mounted.div.querySelector<HTMLButtonElement>('#hero-wallet')?.click();
      });
      const items = [...mounted.div.querySelectorAll('#hero-wallet-menu button')];
      const allItem = items.find((item) => item.textContent?.includes('All wallets'));
      expect(allItem?.textContent).toContain('Loading…');
      expect(allItem?.textContent).not.toContain('$0.00');
      const vaultItem = items.find((item) => item.textContent?.includes('My wallet'));
      expect(vaultItem?.textContent).toContain('$0.00');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane E (G3): switching from a settled $0.00 vault view to a
  // still-loading watched view must not keep painting the vault's
  // $0.00 as the watched wallet's figure — the hero shows the
  // loading skeleton until something of the viewed wallet lands.
  it('shows the skeleton, not the previous wallet figure, after switching to a loading wallet (Lane E, G3)', async () => {
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    const extra = {
      watchTokenBalances: {},
      addresses: {
        eth: [{ index: 0, address: EF_ADDRESS }],
      },
      xpubs: {
        eth: {
          chain: 'eth',
          xpub: EF_ADDRESS,
          label: 'Ethereum Foundation',
          derivedCount: 1,
        },
      },
      vaultAddresses: {
        eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
      },
      vaultAccount: { account: 0, index: 0 },
    };
    const zeroVault = balancesFor({
      btc: { status: 'zero', value: '0' },
      eth: { status: 'zero', value: '0' },
      trx: { status: 'zero', value: '0' },
      ton: { status: 'zero', value: '0' },
    });
    setWallet(zeroVault, {
      ...extra,
      watchBalances: balancesFor({
        eth: { status: 'zero', value: '0' },
      }),
    });
    const mounted = await mountScreen();
    try {
      await waitForHeroAmount(mounted, '$0.00');
      await selectHeroWallet(mounted, 'My wallet');
      expect(heroAmount(mounted)).toBe('$0.00');
      // The watched side starts loading again (a poll with no
      // last-good value), then the owner switches to it.
      setWallet(zeroVault, {
        ...extra,
        watchBalances: balancesFor({
          eth: { status: 'loading' },
        }),
      });
      await mounted.rerender();
      await selectHeroWallet(mounted, 'Ethereum Foundation');
      expect(mounted.div.querySelector('[aria-label="Loading balances"]')).not.toBeNull();
      expect(mounted.div.querySelector('[data-hero-total]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane E (G7): across a re-poll the freshness stamps and the
  // "At a glance" panel hold their last settled state (with the
  // Updating marker) instead of blanking/unmounting for the poll.
  it('holds Portfolio details across a re-poll with no stamps (diet)', async () => {
    const settled = balancesFor({
      btc: { status: 'available', value: '100000000' },
      eth: { status: 'zero', value: '0' },
      trx: { status: 'zero', value: '0' },
      ton: { status: 'zero', value: '0' },
    });
    setWallet(settled, { balancesUpdatedAtMs: Date.now() });
    const mounted = await mountScreen();
    try {
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(mounted.div.textContent).not.toContain('Prices updated');
      expect(mounted.div.textContent).not.toContain('Balances updated');
      expect(mounted.div.textContent).toContain('Portfolio details');
      // Owner order 2026-12-14: inside the balance card, before
      // quick actions, one instance only. The disclosure's card
      // ancestor also holds the hero figure.
      const text = mounted.div.textContent ?? ' ';
      expect(text.split('Portfolio details').length - 1).toBe(1);
      expect(text.indexOf('Portfolio details')).toBeLessThan(text.indexOf('Send'));
      const aside = mounted.div.querySelector('[data-hero-stats]');
      expect(aside?.textContent).toContain('Portfolio details');
      expect(aside?.textContent).toContain('Chains with funds');
      let card: Element | null = aside;
      while (card !== null && card.querySelector('[data-hero-total]') === null) {
        card = card.parentElement;
      }
      expect(card).not.toBeNull();
      expect(card?.textContent).toContain('$62,683.00');
      // A poll resets the ETH balance to loading (no last-good).
      setWallet(
        balancesFor({
          btc: { status: 'available', value: '100000000' },
          eth: { status: 'loading' },
          trx: { status: 'zero', value: '0' },
          ton: { status: 'zero', value: '0' },
        }),
        { balancesUpdatedAtMs: Date.now() },
      );
      await mounted.rerender();
      expect(mounted.div.textContent).toContain('Partial');
      expect(mounted.div.textContent).not.toContain('Prices updated');
      expect(mounted.div.textContent).not.toContain('Balances updated');
      expect(mounted.div.textContent).toContain('Portfolio details');
      expect(mounted.div.textContent).toContain('Chains with funds');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane E (live-caught): during hydration every viewed balance
  // can still be never-fetchable with nothing loading, and the
  // total reads zero over that empty set. The hero must hold the
  // skeleton until a viewed balance actually lands, never paint a
  // settled $0.00 for a wallet whose balances have not started.
  it('holds the skeleton when no viewed balance has landed yet (Lane E)', async () => {
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    setWallet(balancesFor({}), {
      vaultState: 'no-vault',
      watchTokenBalances: {},
      addresses: {
        eth: [{ index: 0, address: EF_ADDRESS }],
      },
      xpubs: {
        eth: {
          chain: 'eth',
          xpub: EF_ADDRESS,
          label: 'Ethereum Foundation',
          derivedCount: 1,
        },
      },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('[aria-label="Loading balances"]')).not.toBeNull();
      expect(mounted.div.querySelector('[data-hero-total]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 3 (E-F4): the Watch-only section total must carry its
  // "Loading…" marker while the HERO is still updating, even when no
  // row is loading. The hero's loading signal covers more than the
  // rows — here a BSC USDT token balance is still loading, and BSC
  // has no row (it is outside the mocked balance chains), so the rows
  // all settle while the hero total is still updating. Before the fix
  // the marker was gated on row loading alone and never showed in
  // this window (1/50 dense samples live). Every token on a row
  // chain is settled to zero below — a token with no balance record
  // renders as a loading row, which would hide the point.
  it('keeps the Watch-only total quiet while the hero updates (diet)', async () => {
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    // Settled zero balances for every default token on a mocked
    // row chain (Ethereum × 7, TRON USDT, TON USDT).
    const zeroTokens: Record<string, BalanceState> = {
      'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': { status: 'zero', value: '0' },
      'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': { status: 'zero', value: '0' },
      'eth:0x6b175474e89094c44da98b954eedeac495271d0f': { status: 'zero', value: '0' },
      'eth:0x514910771af9ca656af840dff83e8264ecf986ca': { status: 'zero', value: '0' },
      'eth:0x1f9840a85d5af5bf1d1762f925bdaddc4201f984': { status: 'zero', value: '0' },
      'eth:0x2260fac5e5542a773aa44fbcfedf7c193bc2c599': { status: 'zero', value: '0' },
      'eth:0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2': { status: 'zero', value: '0' },
      'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': { status: 'zero', value: '0' },
      'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': { status: 'zero', value: '0' },
    };
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        watchBalances: balancesFor({
          eth: { status: 'available', value: '1000000000000000000' },
        }),
        watchTokenBalances: zeroTokens,
        // BSC USDT (a default token) still loading — BSC is outside
        // the mocked balance chains, so no row model is loading.
        tokenBalances: {
          ...zeroTokens,
          'bsc:0x55d398326f99059ff775485246999027b3197955': { status: 'loading' },
        },
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
        },
        vaultAddresses: {
          eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        },
        vaultAccount: { account: 0, index: 0 },
      },
    );
    const mounted = await mountScreen();
    try {
      await waitForHeroAmount(mounted, '$1,774.93');
      expect(heroAmount(mounted)).toBe('$1,774.93');
      // Diet: no Loading marker beside the watch total; the hero
      // Partial chip is the one status signal.
      expect(
        mounted.div.querySelector('[data-hero-status]')?.textContent,
      ).toContain('Partial');
      const watchSection = mounted.div.querySelector(
        'section[aria-label="Watch-only balances"]',
      );
      expect(watchSection?.textContent).toContain('$1,774.93');
      expect(watchSection?.textContent).not.toContain('Loading…');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no single-wallet address or banner on All wallets with two watched wallets and no vault (hero-switcher fix, D5)', async () => {
    // Lane 1 D5: All wallets used to show the chain-order-first
    // wallet's address and a "Watching <that>" banner while the
    // figure was both wallets. The aggregate view now shows no
    // single wallet's address at all.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    const BTC_ADDRESS = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        vaultState: 'no-vault',
        watchTokenBalances: {},
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
          btc: [{ index: 0, address: BTC_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
          btc: {
            chain: 'btc',
            xpub: BTC_ADDRESS,
            label: 'Satoshi',
            derivedCount: 1,
          },
        },
      },
    );
    const mounted = await mountScreen();
    try {
      const start = Date.now();
      while (Date.now() - start < 10_000) {
        if (heroAmount(mounted) === '$64,457.93') break;
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(heroAmount(mounted)).toBe('$64,457.93');
      const header = mounted.div.querySelector('[data-hero-total]');
      const card = header?.closest('div[class*="rounded"]');
      expect(card).not.toBeUndefined();
      const cardText = card?.textContent ?? '';
      expect(cardText).not.toContain('View-only wallet');
      expect(cardText).not.toContain('0xde0B');
      expect(cardText).not.toContain('1A1zP1');
      // Selecting one watched wallet shows its address exactly once
      // (the address row) — the banner no longer repeats it.
      await selectHeroWallet(mounted, 'Ethereum Foundation');
      await waitForHeroAmount(mounted, '$1,774.93');
      expect(heroAmount(mounted)).toBe('$1,774.93');
      const cardTextAfter = header?.closest('div[class*="rounded"]')?.textContent ?? '';
      expect(cardTextAfter).toContain('Watch-only');
      expect(cardTextAfter).not.toContain('View-only wallet');
      expect((cardTextAfter.match(/0xde0B…7BAe/g) ?? []).length).toBe(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('has no price-card scan icon (diet)', async () => {
    // The icon used to link to /send?scan=1, where the Send screen
    // says sending is impossible and no scanner opens. Same rule as
    // the Send/Swap tiles: a disabled control with the reason.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        vaultState: 'no-vault',
        watchTokenBalances: {},
        addresses: {
          eth: [{ index: 0, address: EF_ADDRESS }],
        },
        xpubs: {
          eth: {
            chain: 'eth',
            xpub: EF_ADDRESS,
            label: 'Ethereum Foundation',
            derivedCount: 1,
          },
        },
      },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('a[href="/send?scan=1"]')).toBeNull();
      expect(
        mounted.div.querySelector('button[aria-label^="Scan QR code"]'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('states the hero total covers tracked holdings only (Lane C, F-03)', async () => {
    // The total sums tracked holdings only — an address that also
    // holds untracked tokens reads far below its real net worth, so
    // the scope is labelled on the hero instead of presenting as
    // the whole net worth.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        balancesUpdatedAtMs: Date.now(),
      },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        'Tracked tokens only.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no updated stamp on a settled $0.00 vault view (diet)', async () => {
    // Lane 1 D9: the $0.00 view never got a freshness stamp, so it
    // looked stuck with Loading… pills and no finish time. The
    // stamps now show for every settled hero, including $0.00.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        balancesUpdatedAtMs: Date.now(),
      },
    );
    const mounted = await mountScreen();
    try {
      expect(heroAmount(mounted)).toBe('$0.00');
      expect(mounted.div.textContent).not.toContain('Balances updated');
      expect(mounted.div.textContent).not.toContain('Prices updated');
    } finally {
      await mounted.cleanup();
    }
  });

  it('always shows the wallet name in the hero, even with one wallet (hero-switcher fix)', async () => {
    // Lane 2: Phantom / Trust / OKX always show the wallet name —
    // Bawa hid the switcher entirely with one wallet, so a
    // single-wallet user saw no wallet identity in the hero.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        vaultAddresses: {
          eth: ['0x5Cdd0fBa789b1BCcaab1CC6cEdFe8D9742077E26'],
        },
        vaultAccount: { account: 0, index: 0 },
      },
    );
    const mounted = await mountScreen();
    try {
      expect(heroButtonLabel(mounted)).toContain('My wallet — Account 1');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the full token name on the row, not just the symbol (Lane 4)', async () => {
    // Owner report: the complete token name was not displayed on the
    // mobile homepage — a token row showed only its symbol (USDC),
    // never its name (USD Coin). The row title is the full name; §5.2
    // (U2a) puts the ticker and the chain chip on the title line too,
    // and the short contract alone on the subline. The title element
    // must not truncate: a name that does not fit wraps instead of
    // hiding behind an ellipsis.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        tokenBalances: {
          'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
            status: 'zero',
            value: '0',
          },
          'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': {
            status: 'zero',
            value: '0',
          },
          // §5.8 (U2a): the USDT members on TRON and TON are settled
          // too — a group with any member still loading renders
          // skeleton bars with no title text at all, so the name
          // assertion below needs a settled group.
          'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': {
            status: 'zero',
            value: '0',
          },
          'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': {
            status: 'zero',
            value: '0',
          },
        },
      },
    );
    const mounted = await mountScreen();
    try {
      const rows = [...mounted.div.querySelectorAll('[data-slot="asset-row"]')];
      const usdcRow = rows.find((row) =>
        (row.textContent ?? '').includes('USDC')
        && (row.textContent ?? '').includes('Ethereum'),
      );
      expect(usdcRow).not.toBeUndefined();
      // The first .text-base in the row is the title (the value is the
      // second): it carries the full name, in full, with no truncate.
      const title = usdcRow?.querySelectorAll('.text-base')[0] as HTMLElement | undefined;
      expect(title?.textContent).toContain('USD Coin');
      expect(title?.className).not.toContain('truncate');
      // §5.2 (U2a): name + ticker + chain chip on the title line, the
      // short contract on the subline — the parts are separate now.
      expect(usdcRow?.textContent).toContain('USD Coin');
      expect(usdcRow?.textContent).toContain('USDC');
      expect(usdcRow?.textContent).toContain('Ethereum');
      expect(usdcRow?.textContent).toContain('0xA0b8…eB48');
      const usdtRow = rows.find((row) =>
        (row.textContent ?? '').includes('Tether USD')
        && (row.textContent ?? '').includes('3 chains'),
      );
      expect(usdtRow).not.toBeUndefined();
      const usdtTitle = usdtRow?.querySelectorAll('.text-base')[0] as HTMLElement | undefined;
      expect(usdtTitle?.textContent).toContain('Tether USD');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the empty state when no balances are available', async () => {
    vi.mocked(availableFor).mockReturnValue([]);
    setWallet(balancesFor({}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain("Balances aren't available yet.");
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no onboarding banner when there is no vault', async () => {
    // Lane C (spec §5): the locked/no-vault banners were removed from the
    // dashboard — onboarding lives on the Welcome screen now.
    setWallet(balancesFor({}), { vaultState: 'no-vault' });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('No wallet yet');
      expect(mounted.div.textContent).not.toContain('Create wallet');
      expect(mounted.div.textContent).not.toContain('Vault locked');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows real unit prices on failed balances without fabricating a total', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(balancesFor({}));
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      // Failed balances must not be blamed on the price feed and no
      // fiat total may be fabricated: the hero stays Unavailable.
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).not.toContain('No prices loaded yet');
      expect(mounted.div.textContent).not.toContain('No fresh prices');
      expect(mounted.div.textContent).not.toContain('$0.00');
      // But the live market price per unit IS real public data, not a
      // balance value: each row shows it bare (the "per <symbol>"
      // label lives only on a ready row's detail line — P0-A, Lane D
      // #49 — never on a failed row's price block).
      expect(mounted.div.textContent).toContain('$62,683.00');
      expect(mounted.div.textContent).not.toContain('per BTC');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('fetches prices on mount without waiting for the Refresh button', async () => {
    setWallet(balancesFor({}));
    const mounted = await mountScreen();
    try {
      // Two CoinGecko feeds now: native prices and token prices
      // (token discovery), each auto-fetching on mount.
      // Lane C: the native hook also runs the price-fallback chain
      // (CoinLore + DexScreener + Coinbase) through this same stub
      // for the chains the stub's 4-coin payload leaves missing, so
      // the total call count is 11, not 2. Count CoinGecko calls
      // only — the fallback legs are asserted in
      // price-fallbacks.test.ts and prices.test.tsx.
      const cgCalls = fetchMock.mock.calls.filter(([url]) =>
        String(url).includes('api.coingecko.com'),
      );
      expect(cgCalls).toHaveLength(2);
      const urls = cgCalls.map((call) => String(call[0]));
      expect(urls.every((url) => url.includes('api.coingecko.com'))).toBe(true);
      expect(urls.some((url) => url.includes('ids=bitcoin,ethereum'))).toBe(true);
      expect(urls.some((url) => url.includes('ids=usd-coin,tether'))).toBe(true);
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows the real unit price on a zero balance, never a silent empty', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      // The portfolio total is honestly $0.00 (every balance is zero),
      // but each row still shows the live market price per unit.
      expect(mounted.div.textContent).toContain('$0.00');
      expect(mounted.div.textContent).not.toContain('Zero balance');
      expect(mounted.div.textContent).toContain('$62,683.00');
      expect(mounted.div.textContent).not.toContain('per BTC');
      expect(mounted.div.textContent).toContain('$1,774.93');
      expect(mounted.div.textContent).not.toContain('per ETH');
      expect(mounted.div.textContent).toContain('Updated just now');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows no price banner on a settled all-zero wallet when the feed is rate-limited (Lane E, G8)', async () => {
    // Lane E (G8) deliberately reverses the F4 expectation for this
    // case: every settled visible balance is zero, so no holding's
    // value is misstated by the missing prices and the banner is
    // noise on an empty wallet. A funded wallet keeps the banner
    // (next test); an unknown/failed balance keeps it too.
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        tokenBalances: {
          'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': { status: 'zero', value: '0' },
          'eth:0xdac17f958d2ee523a2206206994597c13d831ec7': { status: 'zero', value: '0' },
          'eth:0x6b175474e89094c44da98b954eedeac495271d0f': { status: 'zero', value: '0' },
          'eth:0x514910771af9ca656af840dff83e8264ecf986ca': { status: 'zero', value: '0' },
          'eth:0x1f9840a85d5af5bf1d1762f925bdaddc4201f984': { status: 'zero', value: '0' },
          'eth:0x2260fac5e5542a773aa44fbcfedf7c193bc2c599': { status: 'zero', value: '0' },
          'eth:0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2': { status: 'zero', value: '0' },
          'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t': { status: 'zero', value: '0' },
          'ton:0:b113a994b5024a16719f69139328eb759596c38a25f59028b146fecdc3621dfe': { status: 'zero', value: '0' },
        },
      },
    );
    // No Retry-After header, so the hook's back-off is 1000 ms then
    // 2000 ms and the auto-fetch settles within the 4 s wait below.
    stubPriceFetch({
      ok: false,
      status: 429,
      headers: { get: () => null },
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        await new Promise<void>((resolve) => setTimeout(resolve, 4_000));
      });
      expect(mounted.div.textContent).not.toContain("Prices couldn't be loaded");
      expect(mounted.div.textContent).not.toContain('Price error');
      expect(mounted.div.textContent).toContain('$0.00');
      expect(mounted.div.textContent).not.toContain('$62,683.00');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('keeps a failed price quiet behind Unavailable on a funded wallet (diet)', async () => {
    // The G8 suppression is only for a settled all-zero wallet: a
    // funded holding whose price failed keeps the banner + Retry.
    window.localStorage.clear();
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: false,
      status: 429,
      headers: { get: () => null },
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        await new Promise<void>((resolve) => setTimeout(resolve, 4_000));
      });
      expect(mounted.div.textContent).not.toContain("Prices couldn't be loaded");
      expect(mounted.div.textContent).toContain('Unavailable');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('rate-limited');
      expect(mounted.div.textContent).not.toContain('Price error');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows balance, fiat value and per-unit price on a non-zero row', async () => {
    // Item 12: a funded row must show all three — the balance (0.5 BTC),
    // its current value ($31,341.50) and the current price per unit
    // ($62,683.00, labelled per BTC). The row is named Bitcoin, not just
    // BTC: OP Mainnet and Base natives are ETH too, so the symbol alone
    // cannot tell them apart.
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '50000000' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      const rows = [...mounted.div.querySelectorAll('[data-slot="asset-row"]')];
      const btcRow = rows.find((row) => row.textContent?.includes('0.5 BTC'));
      expect(btcRow).not.toBeUndefined();
      expect(btcRow?.textContent).toContain('0.5 BTC');
      expect(btcRow?.textContent).toContain('$31,341.50');
      expect(btcRow?.textContent).toContain('$62,683.00');
      expect(btcRow?.textContent).not.toContain('per BTC');
      expect(btcRow?.textContent).toContain('Bitcoin');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  function stubPriceFetch(response: {
    ok: boolean;
    status: number;
    json?: () => Promise<unknown>;
    headers?: { get: (name: string) => string | null };
  }): ReturnType<typeof vi.fn> {
    const mock = vi.fn(async () => ({
      ok: response.ok,
      status: response.status,
      json: response.json ?? (async () => ({})),
      headers: response.headers ?? { get: () => null },
    }));
    vi.stubGlobal('fetch', mock);
    return mock;
  }
  function freshPayload(ageSeconds = 30): Record<string, { usd: number; last_updated_at: number }> {
    const lastUpdatedAt = Math.floor(Date.now() / 1000) - ageSeconds;
    return {
      bitcoin: { usd: 62683, last_updated_at: lastUpdatedAt },
      ethereum: { usd: 1774.93, last_updated_at: lastUpdatedAt },
      tron: { usd: 0.310229, last_updated_at: lastUpdatedAt },
      'the-open-network': { usd: 1.028, last_updated_at: lastUpdatedAt },
    };
  }
  async function clickRefreshPrices(mounted: { div: HTMLDivElement }): Promise<void> {
    // Batch 5: no manual refresh control — prices load in the
    // background on mount. Flush the in-flight fetch instead.
    expect(
      mounted.div.querySelector('button[aria-label="Refresh prices and balances"]'),
    ).toBeNull();
    await act(async () => {
      await Promise.resolve();
      await Promise.resolve();
      await Promise.resolve();
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
  }

  async function openActivityTab(mounted: { div: HTMLDivElement }): Promise<void> {
    const tab = [...mounted.div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === 'Activity',
    ) as HTMLButtonElement | undefined;
    expect(tab).not.toBeUndefined();
    await act(async () => {
      tab?.click();
    });
  }

  // The hero total element (the big display figure), so a test can assert
  // on the hero alone without the asset rows' fiat values interfering.
  // Selected by its data attribute, not its size class — Deep Audit 4
  // (A-N5) shrinks the figure for very long totals, so the class varies.
  function heroAmount(mounted: { div: HTMLDivElement }): string | null {
    return mounted.div.querySelector('[data-hero-total]')?.textContent ?? null;
  }

  // Hero-switcher fix: the switcher is a borderless button opening a
  // menu, not a native select — open it, then click the menu item
  // whose label matches.
  async function selectHeroWallet(mounted: { div: HTMLDivElement }, label: string): Promise<void> {
    const button = mounted.div.querySelector<HTMLButtonElement>('#hero-wallet');
    expect(button).not.toBeNull();
    await act(async () => {
      button?.click();
    });
    const item = [...mounted.div.querySelectorAll('#hero-wallet-menu button')].find(
      (candidate) => candidate.textContent?.includes(label),
    ) as HTMLButtonElement | undefined;
    expect(item).not.toBeUndefined();
    await act(async () => {
      item?.click();
    });
  }

  function heroButtonLabel(mounted: { div: HTMLDivElement }): string | null {
    return mounted.div.querySelector<HTMLButtonElement>('#hero-wallet')?.textContent ?? null;
  }

  // Hero-switcher fix (D4): the Partial state is a badge under the
  // figure now, never a " (Partial)" suffix inside the number.
  // Diet: hero status detail is on demand behind the chip button.
  async function openHeroStatus(mounted: { div: HTMLDivElement }): Promise<void> {
    const chip = mounted.div.querySelector(
      '[data-hero-status]',
    ) as HTMLButtonElement | null;
    expect(chip).not.toBeNull();
    expect(chip?.getAttribute('aria-expanded')).toBe('false');
    await act(async () => {
      chip?.click();
    });
    expect(chip?.getAttribute('aria-expanded')).toBe('true');
  }

  function hasPartialBadge(mounted: { div: HTMLDivElement }): boolean {
    const status = mounted.div.querySelector('[data-hero-status]');
    return status?.textContent?.startsWith('Partial') === true;
  }

  // The hero figure counts to its value (NumberTicker), so a test
  // asserting a settled figure waits for it instead of reading a
  // mid-count value.
  async function waitForHeroAmount(mounted: { div: HTMLDivElement }, expected: string): Promise<void> {
    const start = Date.now();
    while (Date.now() - start < 10_000) {
      if (heroAmount(mounted) === expected) return;
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 50));
      });
    }
  }

  it('shows the live portfolio total with source and freshness after refreshing prices', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(mounted.div.textContent).toContain('$62,683.00');
      expect(mounted.div.textContent).toContain('Powered by CoinGecko');
      expect(mounted.div.textContent).toContain('Updated just now');
      // Lane X (Lane D #50): the sources sit behind a "Price sources"
      // disclosure now; the line itself is just the freshness label.
      expect(mounted.div.textContent).toContain('Price sources');
      expect(mounted.div.textContent).not.toContain('(Partial)');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows a Partial total when one balance has failed', async () => {
    // Phase 3, Lane H: one chain's failure no longer blanks the hero —
    // the loaded chains sum to a partial total and only the failed row
    // is marked. (Lane J: the 'Unavailable' wording used to come from
    // the removed Popular chains strip; the row itself says
    // 'Unavailable'.)
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'error', reason: 'rpc-error' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(heroAmount(mounted)).toBe('$62,683.00');
      expect(hasPartialBadge(mounted)).toBe(true);
      // Diet: detail behind the chip, incl. the understate warning
      // and the failed count/name with one Retry.
      expect(mounted.div.textContent).not.toContain('Failed balances count as 0');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('Partial');
      expect(mounted.div.textContent).not.toContain('Partial total');
      expect(mounted.div.textContent).toContain('Failed balances count as 0');
      expect(mounted.div.textContent).toContain("1 balance couldn't be checked. Affected: Ethereum");
      expect(mounted.div.textContent).toContain('Powered by CoinGecko');
      // Only the failed chain is marked; the hero itself is a total.
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).not.toContain('Balances could not be loaded');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows a clean total (never Partial) for a watch-only wallet when the only unloaded chains have no address', async () => {
    // Watch-only display programme: chains with no watched address
    // sit at 'unavailable/no-address', which is not a failure — the
    // watched wallet simply has no address there. Before this fix
    // the watch-only-only hero totalled all hero chains, so it was
    // Partial forever for that reason alone, with a Missing note
    // that could name nothing.
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'unavailable', reason: 'no-address' },
        ton: { status: 'unavailable', reason: 'no-address' },
      }),
      {
        vaultState: 'no-vault',
        addresses: {
          eth: [{ address: '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe' }],
        },
        // A token on a chain with no watched address: refresh
        // stores 'unavailable/no-address' for it, and the hero
        // must not count that as a failure either (same rule as
        // the natives above — the token memo used to count it).
        tokenBalances: {
          'sol:EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v': {
            status: 'unavailable',
            reason: 'no-address',
          },
        },
      },
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(heroAmount(mounted)).toBe('$62,683.00');
      expect(mounted.div.textContent).not.toContain('(Partial)');
      expect(mounted.div.textContent).not.toContain('Partial total');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('persists the hide-balance toggle across mounts', async () => {
    // Phase 3, Lane H: the toggle is persisted in localStorage (Rabby
    // persists it). Clear first so no earlier test can leak a value in,
    // and clear again at the end so no later test inherits the hidden
    // state.
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(heroAmount(mounted)).toBe('$62,683.00');
      const hideButton = mounted.div.querySelector(
        'button[aria-label="Hide balance on Home and Assets"]',
      ) as HTMLButtonElement;
      expect(hideButton).not.toBeNull();
      await act(async () => {
        hideButton.click();
      });
      // H1 (S1 H3): the toggle masks EVERYTHING that names the
      // money — the hero figure, the split line, the switcher menu
      // totals, and the rows' amounts and fiat values. The old shape
      // masked the hero only and left the exact total readable one
      // line down. The per-unit price stays: it is public market
      // data, not the user's money, so '$62,683.00' still appears
      // on the page as the BTC price — assert on the row cells,
      // not on the whole page.
      expect(heroAmount(mounted)).toBe('••••••');
      expect(window.localStorage.getItem('bawa:hide-balance:v1')).toBe('1');
      const rowCells = (root: HTMLDivElement): string[] =>
        [...root.querySelectorAll('[data-slot="asset-row"]')].flatMap((row) => {
          // Token-sort programme: the amount is a <button> when the
          // sort toggle is offered, a plain <div> otherwise — the
          // masked text is the same either way.
          const amount = row.querySelector('div.text-base.text-ink, button.text-base.text-ink');
          const right = row.querySelector('div[class*="max-w-"]');
          const value = right?.querySelector('div.text-base.font-semibold');
          return [
            amount?.textContent ?? '',
            value?.textContent ?? '',
          ];
        });
      const hiddenCells = rowCells(mounted.div);
      expect(hiddenCells.length).toBeGreaterThan(0);
      expect(hiddenCells.every((cell) => cell === '••••••')).toBe(true);
      expect(mounted.div.textContent).toContain('$62,683.00');
    } finally {
      await mounted.cleanup();
    }
    // A fresh mount reads the persisted value: the total stays hidden.
    const remounted = await mountScreen();
    try {
      await clickRefreshPrices(remounted);
      expect(heroAmount(remounted)).toBe('••••••');
      expect(
        remounted.div.querySelector('button[aria-label="Show balance on Home and Assets"]'),
      ).not.toBeNull();
      const remountedCells = [...remounted.div.querySelectorAll('[data-slot="asset-row"]')].flatMap((row) => {
        // Token-sort programme: see rowCells above — the amount is a
        // <button> when the sort toggle is offered.
        const amount = row.querySelector('div.text-base.text-ink, button.text-base.text-ink');
        const right = row.querySelector('div[class*="max-w-"]');
        const value = right?.querySelector('div.text-base.font-semibold');
        return [amount?.textContent ?? '', value?.textContent ?? ''];
      });
      expect(remountedCells.length).toBeGreaterThan(0);
      expect(remountedCells.every((cell) => cell === '••••••')).toBe(true);
    } finally {
      vi.unstubAllGlobals();
      await remounted.cleanup();
      window.localStorage.clear();
      // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
      window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    }
  });

  it('shows a Partial total when one price is expired', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '1500000000000000000' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    const payload = freshPayload(11 * 60);
    payload.bitcoin!.last_updated_at = Math.floor(Date.now() / 1000) - 30;
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => payload,
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(heroAmount(mounted)).toBe('$62,683.00');
      expect(hasPartialBadge(mounted)).toBe(true);
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('Partial');
      expect(mounted.div.textContent).not.toContain('Partial total');
      expect(mounted.div.textContent).toContain('Powered by CoinGecko');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows expired prices as expired, never as current', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(11 * 60),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).not.toContain('$62,683.00');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('reads an expired cached price as loading on cold start until the first fetch settles (G10)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    // A price cache older than the 10-minute freshness rule: the
    // cold-start rows hold an expired quote while the first fetch
    // is still in flight.
    const cachedAtMs = Date.now() - 11 * 60_000;
    saveCachedPrices(
      {
        btc: {
          status: 'fresh',
          quote: {
            chain: 'btc',
            assetId: 'bitcoin',
            providerAssetId: 'bitcoin',
            usdPrice: '62683',
            providerUpdatedAtMs: cachedAtMs,
            fetchedAtMs: cachedAtMs,
            source: 'CoinGecko',
          },
        },
      } as PriceMap,
      cachedAtMs,
    );
    // Every fetch (native, token, fallback legs) parks until the
    // test releases it, so the first settle is fully controlled.
    const pendingFetches: Array<(response: unknown) => void> = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(
        () =>
          new Promise((resolve) => {
            pendingFetches.push(resolve);
          }),
      ),
    );
    const mounted = await mountScreen();
    try {
      // First fetch still pending: loading, never a settled
      // "Unavailable", and never the stale figure as fresh.
      // Cold start: Loading, never a settled Unavailable chip.
      expect(
        mounted.div.querySelector('[data-hero-status]')?.textContent,
      ).toContain('Loading…');
      expect(mounted.div.textContent).toContain('Loading…');
      expect(mounted.div.textContent).not.toContain('$62,683.00');
      // The fetch settles with the quote still expired: the label
      // returns — it is a settled state now.
      for (let round = 0; round < 20; round += 1) {
        if (mounted.div.textContent?.includes('Unavailable')) break;
        await act(async () => {
          for (const resolveFetch of pendingFetches.splice(0)) {
            resolveFetch({
              ok: true,
              status: 200,
              json: async () => freshPayload(11 * 60),
              headers: { get: () => null },
            });
          }
          await new Promise((resolve) => setTimeout(resolve, 0));
        });
      }
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).not.toContain('$62,683.00');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
      window.localStorage.clear();
      window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    }
  });

  it('shows an honest error on a rate-limited price feed, never $0.00', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    // No Retry-After header, so the hook's back-off is 1000 ms then
    // 2000 ms and the auto-fetch settles within the 4 s wait below.
    stubPriceFetch({
      ok: false,
      status: 429,
      headers: { get: () => null },
    });
    const mounted = await mountScreen();
    try {
      // The auto-fetch on mount produces the error state; no click needed.
      await act(async () => {
        await new Promise<void>((resolve) => setTimeout(resolve, 4_000));
      });
      expect(mounted.div.textContent).toContain('Unavailable');
      expect(mounted.div.textContent).not.toContain('$');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('Price feed rate-limited');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('names the asset when the hero is Unavailable because no market price exists (I-18)', async () => {
    // I-18: a funded holding no provider prices must not be blamed
    // on a transient feed failure — the feed settled fine, TRON
    // simply has no market price, so the hero says so instead of
    // 'No fresh prices'. The figure itself stays 'Unavailable': a
    // funded wallet is never $0.00.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'available', value: '100000000' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => {
        const payload = freshPayload();
        delete payload.tron;
        return payload;
      },
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      await waitForHeroAmount(mounted, 'Unavailable');
      expect(heroAmount(mounted)).toBe('Unavailable');
      expect(mounted.div.textContent).not.toContain('No market price is available');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain(
        'No market price is available for TRON',
      );
      expect(mounted.div.textContent).not.toContain('No fresh prices');
      expect(mounted.div.textContent).toContain('Unavailable');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('keeps the No fresh prices copy when a funded holding is expired (I-18 boundary)', async () => {
    // I-18 boundary: the missing-price note must never mislabel a
    // transient failure — an expired price keeps 'No fresh prices'.
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(11 * 60),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      await waitForHeroAmount(mounted, 'Unavailable');
      expect(heroAmount(mounted)).toBe('Unavailable');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('No fresh prices');
      expect(mounted.div.textContent).not.toContain(
        'No market price is available',
      );
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('names the token when the hero is Unavailable because no market price exists for it (I-18)', async () => {
    // I-18, token side: 25 USDC with no price from any provider (the
    // stub payload carries no usd-coin quote) and zero natives — the
    // hero stays 'Unavailable' and names the token instead of
    // blaming the feed.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        tokenBalances: {
          'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
            status: 'available',
            value: '25000000',
          },
        },
      },
    );
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      await waitForHeroAmount(mounted, 'Unavailable');
      expect(heroAmount(mounted)).toBe('Unavailable');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain(
        'No market price is available for USD Coin (Ethereum)',
      );
      expect(mounted.div.textContent).not.toContain('No fresh prices');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('loads the portfolio total on mount without clicking', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        await Promise.resolve();
        await Promise.resolve();
        await Promise.resolve();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(mounted.div.textContent).toContain('$62,683.00');
      expect(mounted.div.textContent).toContain('Powered by CoinGecko');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('retries the price fetch about every minute while mounted', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    vi.useFakeTimers();
    try {
      setWallet(
        balancesFor({
          btc: { status: 'available', value: '100000000' },
          eth: { status: 'available', value: '0' },
          trx: { status: 'available', value: '0' },
          ton: { status: 'available', value: '0' },
        }),
      );
      stubPriceFetch({
        ok: true,
        status: 200,
        json: async () => freshPayload(),
      });
      const mounted = await mountScreen();
      try {
        await act(async () => {
          await vi.advanceTimersByTimeAsync(0);
        });
        // Two CoinGecko feeds (native + token) on mount. Lane C:
        // count CoinGecko calls only — the fallback chain rides the
        // same stub (see the mount test above).
        const cgCalls = () =>
          (globalThis.fetch as ReturnType<typeof vi.fn>).mock.calls.filter(
            ([url]) => String(url).includes('api.coingecko.com'),
          );
        expect(cgCalls()).toHaveLength(2);

        await act(async () => {
          await vi.advanceTimersByTimeAsync(60_000);
        });
        // Both feeds retry about every minute.
        expect(cgCalls()).toHaveLength(4);
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.unstubAllGlobals();
      vi.useRealTimers();
    }
  });

  it('shows the rate-limited line even when a balance has failed', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'error', reason: 'rpc-error' },
      }),
    );
    stubPriceFetch({
      ok: false,
      status: 429,
      headers: { get: () => null },
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        await new Promise<void>((resolve) => setTimeout(resolve, 4_000));
      });
      expect(mounted.div.textContent).toContain('Unavailable');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain(
        'Price feed rate-limited — try again shortly.',
      );
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows a missing price as No price, never $0.00 (diet)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '1000000000' },
      }),
    );
    const payload = freshPayload();
    delete payload['the-open-network'];
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => payload,
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(mounted.div.textContent).toContain('No price');
      await waitForHeroAmount(mounted, '$62,683.00');
      expect(heroAmount(mounted)).toBe('$62,683.00');
      expect(hasPartialBadge(mounted)).toBe(true);
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows Activity as a segment with a See all link to /transactions', async () => {
    // P1 item 6 (F5): one Activity destination — the tab is gone.
    // H1 (S1 H7): the destination lives in the Recent activity
    // section's own "See all" link now, at every width — the Assets
    // header no longer carries a ghost "Activity" control in its
    // filter row, and the preview renders on mobile too (it used to
    // be hidden below lg).
    setWallet(balancesFor({}), {
      history: {
        btc: { status: 'empty', txs: [] },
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
        trx: { status: 'empty', txs: [] },
        ton: { status: 'empty', txs: [] },
      },
      refreshHistory: vi.fn(),
    });
    const mounted = await mountScreen();
    try {
      // Batch 5: Tokens / NFTs / Activity segmented control.
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Activity',
        ),
      ).not.toBeUndefined();
      // §5.6 (U2a): the Tokens/NFTs switch IS a tablist now — Tokens
      // selected by default, NFTs the Batch 6 panel (this mock wallet
      // has no addresses, so the display section shows), back to
      // Tokens. The display section lives on the NFTs tab only.
      const tablist = mounted.div.querySelector('[role="group"][aria-label="Assets"]');
      expect(tablist).not.toBeNull();
      expect(mounted.div.textContent).not.toContain('You do not hold these NFTs');
      const nftTab = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'NFTs',
      ) as HTMLButtonElement | undefined;
      expect(nftTab).not.toBeUndefined();
      await act(async () => {
        nftTab?.click();
      });
      expect(mounted.div.textContent).toContain('You do not hold these NFTs — shown from a watch address');
      const tokensTab = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Tokens',
      ) as HTMLButtonElement | undefined;
      expect(tokensTab).not.toBeUndefined();
      await act(async () => {
        tokensTab?.click();
      });
      expect(mounted.div.textContent).not.toContain('You do not hold these NFTs');
      await openActivityTab(mounted);
      const link = mounted.div.querySelector(
        'section[aria-label="Activity"] a[href="/transactions"]',
      ) as HTMLAnchorElement | null;
      expect(link).not.toBeNull();
      expect(link?.textContent).toBe('See all');
      // The Recent activity section still shows the real tx.
      expect(mounted.div.textContent).toContain('Recent activity');
      expect(mounted.div.textContent).toContain('Sent');
      expect(mounted.div.textContent).toContain('0.25 ETH');
      expect(
        mounted.div.querySelector('a[href="/transactions/0xabc"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the empty activity state when there is no history', async () => {
    setWallet(balancesFor({}), {
      history: {
        btc: { status: 'empty', txs: [] },
        eth: { status: 'empty', txs: [] },
        trx: { status: 'empty', txs: [] },
        ton: { status: 'empty', txs: [] },
      },
      refreshHistory: vi.fn(),
    });
    const mounted = await mountScreen();
    try {
      await openActivityTab(mounted);
      expect(mounted.div.textContent).toContain('No activity yet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('renders the wallet real state on the layout page, never fixtures', async () => {
    // Layout-page correctness (§6 item 5): the home screen shows the
    // context's real balances and history — no demo total, no testnet label.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'available', value: '1500000000000000000' },
      }),
      {
        history: {
          btc: { status: 'empty', txs: [] },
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
          trx: { status: 'empty', txs: [] },
          ton: { status: 'empty', txs: [] },
        },
        refreshHistory: vi.fn(),
      },
    );
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      // Real balances from the context, formatted from base units.
      expect(text).toContain('1.5 ETH');
      expect(text).toContain('0 BTC');
      // Real actions exist: Send / Receive / Swap / Copy (P1 item
      // 6). The Buy tile is hidden while no provider is configured
      // (DECISIONS section 86); the /buy route stays for
      // deep links. Scan lives in the price card now, not a tile.
      // Phase 11, Lane F: Send and Swap render only where the template
      // keeps their feature on; Receive is never gated.
      if (templateAllowsFeature('send')) {
        expect(text).toContain('Send');
      } else {
        expect(mounted.div.querySelector('a[href="/send"]')).toBeNull();
      }
      expect(text).toContain('Receive');
      if (templateAllowsFeature('swap')) {
        expect(text).toContain('Swap');
        expect(mounted.div.querySelector('a[href="/swap"]')).not.toBeNull();
      } else {
        expect(mounted.div.querySelector('a[href="/swap"]')).toBeNull();
      }
      expect(mounted.div.querySelector('a[href="/buy"]')).toBeNull();
      expect(mounted.div.querySelector('a[href="/send?scan=1"]')).toBeNull();
      // No fixture or demo content anywhere on the page.
      expect(text).not.toContain('$12,480');
      expect(text).not.toContain('Testnet');
      expect(text).not.toContain('TESTNET');
      expect(text).not.toContain('demo');
      // Real history, linked to the detail page, in the Recent
      // activity section; the See all link goes to /transactions.
      await openActivityTab(mounted);
      expect(
        mounted.div.querySelector('a[href="/transactions"]'),
      ).not.toBeNull();
      expect(mounted.div.textContent).toContain('0.25 ETH');
      expect(
        mounted.div.querySelector('a[href="/transactions/0xabc"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no per-row Retry and no banner; Partial Retry re-fetches (diet)', async () => {
    // Lane J: the failed ETH row shows "Unavailable" with
    // no Retry button on the row itself. P1 (Lane S4, P0-C follow-up):
    // the retry lives one level up — one line above the list naming
    // the failed balance, with a Retry that re-fetches. The hero's
    // The hero's reload icon is the same refetch by another name (the
    // hero is a Partial total here, so its reload icon refreshes
    // balances, never "Retry").
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'error', reason: 'rpc-error' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Unavailable');
      // Diet: no failure banner and no Retry until Partial is opened.
      expect(mounted.div.textContent).not.toContain('Ethereum balance failed');
      expect(
        [...mounted.div.querySelectorAll('button')].filter(
          (candidate) => candidate.textContent === 'Retry',
        ),
      ).toHaveLength(0);
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain("1 balance couldn't be checked. Affected: Ethereum");
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(1);
      await act(async () => {
        retryButtons[0]?.click();
      });
      // Mount tick called it once; the disclosure Retry is the second.
      expect(mockRefreshBalances).toHaveBeenCalledTimes(2);
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the failing chains in the Partial disclosure (diet)', async () => {
    // Balance-loading fix (2026-12-08): "1 balance failed" names
    // nothing — a user cannot act on a count with no chain. Two
    // failures name both chains.
    setWallet(
      balancesFor({
        btc: { status: 'error', reason: 'rpc-error' },
        eth: { status: 'error', reason: 'rpc-error' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toMatch(/\d+ balances failed/);
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain("2 balances couldn't be checked. Affected: Bitcoin, Ethereum");
    } finally {
      await mounted.cleanup();
    }
  });

  it('links every asset row in every state, so the row count never drops on a failed fetch', async () => {
    // Lane 2 (dashboard row count): the settled linked-row count varied
    // 41–43 live because failed rows rendered as a plain <li> with no
    // link — a Dogecoin 429 and a TRON USDT 429 left them unlinked, so
    // any count of navigable rows dropped with the network. Every
    // main-list row is a link in every state now (ready, failed, still
    // loading), so the count is the full list whatever the network does.
    // The mock's 4 balance chains + the 9 default tokens on them = 13 rows
    // before grouping; §5.8 (U2a) folds the three USDT rows (Ethereum,
    // TRON, TON — USD₮ canonicalises to USDT) into one grouped row, so
    // the list is 11 links. USDC stays single-chain here.
    setWallet(
      balancesFor({
        btc: { status: 'error', reason: 'rpc-error' },
        eth: { status: 'available', value: '1500000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'loading' },
      }),
    );
    const mounted = await mountScreen();
    try {
      const assetsSection = mounted.div.querySelector(
        'section[aria-label="Assets"]',
      );
      const links = [...(assetsSection?.querySelectorAll('a[href^="/assets/"]') ?? [])];
      expect(links).toHaveLength(11);
      // The failed row links to its detail page (which shows the same
      // honest failure), and a still-loading token row links too.
      expect(assetsSection?.querySelector('a[href="/assets/btc"]')).not.toBeNull();
      expect(assetsSection?.querySelector('a[href="/assets/eth/usdc"]')).not.toBeNull();
      expect(assetsSection?.querySelector('a[href="/assets/eth/weth"]')).not.toBeNull();
      expect(assetsSection?.querySelector('a[href="/assets/ton"]')).not.toBeNull();
      // §5.8 (U2a): the three USDT rows are one grouped link now.
      expect(assetsSection?.querySelector('a[href="/assets/token/usdt"]')).not.toBeNull();
      expect(assetsSection?.querySelector('a[href="/assets/eth/usdt"]')).toBeNull();
      expect(assetsSection?.querySelector('a[href="/assets/trx/usdt"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows four money actions on the homepage while no buy provider is configured: Send, Receive, Swap, Track', async () => {
    // P1 item 6 (F1/F3): the dashboard action row is the money
    // actions. Buy is a tile now (Lane 1A, Q1): the Buy provider
    // picker lives at /buy, so the tile points there
    // of leaving Buy reachable only by typing the URL. Scan lives in
    // the price card now (a small icon linking to /send?scan=1), not
    // a tile. Activity left the row (the one Activity destination is
    // the /transactions link). Copy copies the hero's primary address
    // in one tap.
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: the action row is the template's money
      // actions — Send and Swap only where their feature is on,
      // Receive always, Copy always (a button, not a link). Buy is
      // hidden while no provider is configured (DECISIONS section
      // 86); its route stays for deep links. The grid is three
      // columns below desktop and one row of four at desktop.
      const expectedLinks = [
        ...(templateAllowsFeature('send')
          ? [{ to: '/send', label: 'Send' }]
          : []),
        { to: '/receive', label: 'Receive' },
        ...(templateAllowsFeature('swap')
          ? [{ to: '/swap', label: 'Swap' }]
          : []),
      ];
      for (const { to, label } of expectedLinks) {
        const link = mounted.div.querySelector(
          `a[href="${to}"]`,
        ) as HTMLAnchorElement | null;
        expect(link).not.toBeNull();
        expect(link?.textContent).toContain(label);
      }
      if (!templateAllowsFeature('send')) {
        expect(mounted.div.querySelector('a[href="/send"]')).toBeNull();
      }
      if (!templateAllowsFeature('swap')) {
        expect(mounted.div.querySelector('a[href="/swap"]')).toBeNull();
      }
      const actions = [...mounted.div.querySelectorAll('a')].filter(
        (candidate) =>
          candidate.textContent === 'Send' ||
          candidate.textContent === 'Receive' ||
          candidate.textContent === 'Swap' ||
          candidate.textContent === 'Buy' ||
          candidate.textContent === 'Track',
      );
      // Batch 5: exactly four actions; Track stands in for Buy.
      expect(actions).toHaveLength(expectedLinks.length + 1);
      expect(mounted.div.querySelector('a[href="/track"]')).not.toBeNull();
      // The sixth action is a Copy button, not a link — it copies
      // the hero's primary address. Scoped to the actions grid: the
      // hero carries its own Copy button above. Anchor on the Receive
      // link, which is never gated off.
      const actionsGrid = mounted.div.querySelector(
        'a[href="/receive"]',
      )?.parentElement;
      expect(actionsGrid?.className).toContain('grid-cols-4');
      const copyTiles = [...(actionsGrid?.querySelectorAll('button') ?? [])].filter(
        (candidate) => candidate.textContent === 'Copy',
      );
      expect(copyTiles).toHaveLength(0);
      expect(mounted.div.querySelector('a[href="/buy"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the Buy tile again once a buy provider is configured', async () => {
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'ramp-key');
    try {
      setWallet(
        balancesFor({
          btc: { status: 'available', value: '100000000' },
          eth: { status: 'available', value: '0' },
          trx: { status: 'available', value: '0' },
          ton: { status: 'available', value: '0' },
        }),
      );
      const mounted = await mountScreen();
      try {
        const buy = mounted.div.querySelector('a[href="/buy"]');
        expect(buy).not.toBeNull();
        expect(buy?.textContent).toContain('Buy');
        const actionsGrid = mounted.div.querySelector(
          'a[href="/receive"]',
        )?.parentElement;
        expect(actionsGrid?.className).toContain('grid-cols-4');
        expect(mounted.div.querySelector('a[href="/track"]')).toBeNull();
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.unstubAllEnvs();
    }
  });

  it('while locked, the dashboard offers one Unlock and the asset rows name the lock without a second button', async () => {
    // While the vault is locked there is no derived address in state,
    // so a balance refetch can only fail again with no-address: the
    // per-row Retry must not be offered. S2-03: the hero's Unlock is
    // the dashboard's ONE Unlock action (primary) — the asset rows
    // name the lock only ("Unlock above"), with no second button.
    setWallet(
      balancesFor({
        btc: { status: 'error', reason: 'no-address' },
        eth: { status: 'error', reason: 'no-address' },
        trx: { status: 'error', reason: 'no-address' },
        ton: { status: 'error', reason: 'no-address' },
      }),
      { vaultState: 'locked' },
    );
    const mounted = await mountScreen();
    try {
      // Launch-loop-again iter10: locked asset rows stay hidden.
      expect(mounted.div.textContent).toContain('Locked. Unlock above to see balances.');
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(0);
      // fix-import-err-name-not-resolved: the mount tick refreshes once
      // on mount; no Retry button is offered while locked.
      expect(mockRefreshBalances).toHaveBeenCalledTimes(1);
      const unlockLinks = [...mounted.div.querySelectorAll('a[href="/lock"]')];
      expect(unlockLinks).toHaveLength(1);
      // The one Unlock is the hero's primary action (coral), not a
      // secondary button repeated down the page.
      expect(unlockLinks[0]?.className).toContain('bg-coral');
      expect(mounted.div.textContent).toContain('Locked. Unlock above to see balances.');
      expect(mounted.div.textContent).toContain('Locked. Unlock above to see balances.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('while locked, a zero partial total does not claim balances could not be checked', async () => {
    // S2-03: while locked the vault's balances cannot load by
    // definition, so the zero hero's quiet failure note would blame
    // a check failure for what the lock causes. The locked hero
    // names the lock (figure + Unlock) instead.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'error', reason: 'rpc-error' },
      }),
      { vaultState: 'locked' },
    );
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain("Some balances couldn't be checked.");
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows only the empty state for unavailable history when the wallet has no activity', async () => {
    // Marketing fix, Lane 1: a fresh wallet with no transactions must
    // not show "history unavailable" + a dead Retry for a 429 that
    // would only 429 again — just "No activity yet".
    const mockRefreshHistory = vi.fn().mockResolvedValue(undefined);
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        history: {
          btc: { status: 'unavailable', reason: 'no-address', txs: [] },
          eth: { status: 'empty', txs: [] },
          trx: { status: 'empty', txs: [] },
          ton: { status: 'empty', txs: [] },
        },
        refreshHistory: mockRefreshHistory,
      },
    );
    const mounted = await mountScreen();
    try {
      await openActivityTab(mounted);
      expect(mounted.div.textContent).toContain('No activity yet');
      expect(mounted.div.textContent).not.toContain('history unavailable');
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(0);
      // Lane 3C: the mount tick refreshes balances only now — history
      // refreshes on its own schedule, so the dashboard mount no
      // longer calls refreshHistory; no Retry button is offered for
      // the empty state.
      expect(mockRefreshHistory).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('while locked, history adds no second Unlock button', async () => {
    // History refresh needs a derived address too, so while locked
    // it fails the same way balances do: no Retry. S2-03: the hero's
    // Unlock is the dashboard's one Unlock action — Recent activity
    // adds no Locked card or button of its own (text diet).
    const mockRefreshHistory = vi.fn().mockResolvedValue(undefined);
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        vaultState: 'locked',
        history: {
          btc: { status: 'unavailable', reason: 'no-address', txs: [] },
          eth: { status: 'empty', txs: [] },
          trx: { status: 'empty', txs: [] },
          ton: { status: 'empty', txs: [] },
        },
        refreshHistory: mockRefreshHistory,
      },
    );
    const mounted = await mountScreen();
    try {
      await openActivityTab(mounted);
      // 1B-F09: the no-address Bitcoin chain renders no "history
      // unavailable" row at all — only the Unlock prompt below says
      // history cannot load while locked.
      const retryButtons = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) => candidate.textContent === 'Retry',
      );
      expect(retryButtons).toHaveLength(0);
      // Lane 3C: the mount tick refreshes balances only now — history
      // refreshes on its own schedule, so the dashboard mount no
      // longer calls refreshHistory; no Retry button is offered while
      // locked.
      expect(mockRefreshHistory).not.toHaveBeenCalled();
      expect(mounted.div.querySelectorAll('a[href="/lock"]')).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows live per-unit prices in devnet mode but never values test balances', async () => {
    // Round 2, item 6: the price feed loads in devnet mode too — the
    // per-unit price is public market data. What stays off is the fiat
    // valuation: 1.5 test ETH must never read as $2,662.40, and the
    // hero shows no dollar total at all.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'available', value: '1500000000000000000' },
      }),
      { devnetEnabled: true },
    );
    const mounted = await mountScreen();
    try {
      // Wait for the price fetch to land (auto-fetch on mount).
      const start = Date.now();
      while (
        !(mounted.div.textContent ?? '').includes('$1,774.93') &&
        Date.now() - start < 5000
      ) {
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      const text = mounted.div.textContent ?? '';
      // Real balances from the context, formatted from base units.
      expect(text).toContain('1.5 ETH');
      expect(text).toContain('0 BTC');
      // The feed IS hit in devnet mode now, and the live per-unit
      // price shows on the row and the strip.
      expect(fetchMock).toHaveBeenCalled();
      expect(text).toContain('$1,774.93');
      expect(text).not.toContain('per ETH');
      // ...but the test balance is never valued: no fiat value for the
      // 1.5 ETH row, and no dollar total in the hero.
      expect(text).not.toContain('$2,662.40');
      expect(heroAmount(mounted)).toBe('Unavailable');
      // Diet: short devnet banner; full meaning behind the chip.
      expect(text).toContain('Devnet — test tokens, no value.');
      await openHeroStatus(mounted);
      expect(mounted.div.textContent).toContain('test tokens have no market value');
      // The dashboard itself never invents a testnet label; the only
      // devnet marker is the app header pill.
      expect(text).not.toContain('Testnet');
      expect(text).not.toContain('TESTNET');
    } finally {
      await mounted.cleanup();
    }
  });

  it('suppresses fiat on token rows in devnet mode but keeps the live per-unit price', async () => {
    // Fix-all Lane H, item 2: token rows had the devnet suppression
    // missing (they hardcoded devnet=false in fiatDetail), so 25 test
    // USDC would have read as $25.00. Same rule as the native rows:
    // the per-unit price is public market data and shows; the test
    // balance is never valued.
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => ({
        ok: true,
        status: 200,
        json: async () =>
          url.includes('usd-coin')
            ? {
                ...freshPayload(),
                'usd-coin': { usd: 1, last_updated_at: Math.floor(Date.now() / 1000) - 30 },
              }
            : freshPayload(),
        headers: { get: () => null },
      })),
    );
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'zero', value: '0' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
      {
        devnetEnabled: true,
        tokenBalances: {
          'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
            status: 'available',
            value: '25000000',
          },
        },
      },
    );
    const mounted = await mountScreen();
    try {
      const start = Date.now();
      while (
        !(mounted.div.textContent ?? '').includes('$1.00') &&
        Date.now() - start < 5000
      ) {
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('25 USDC');
      expect(text).toContain('$1.00');
      expect(text).not.toContain('per USDC');
      expect(text).not.toContain('$25.00');
      // All-zero natives + a valueless test token: the hero is a clean
      // $0.00 (the same rule as the natives in devnet — zero values to
      // $0.00, only a nonzero test balance reads Unavailable), with the
      // fresh-wallet note, never a $25.00 valuation of the test token.
      expect(heroAmount(mounted)).toBe('$0.00');
      expect(text).not.toContain('Nothing here yet.');
    } finally {
      await mounted.cleanup();
    }
  });

  // §5.5 (U2a): the portfolio Breakdown section is REMOVED. It
  // duplicated the asset list above — the same holdings, largest
  // first, with the same values — and its only unique content was
  // each holding's share of the portfolio plus a zero-balance count.
  // The list itself still shows both holdings with their values, and
  // the failure information lives on the list as the retry line and
  // each failed row's own state.
  it('has no portfolio breakdown section', async () => {
    window.localStorage.clear();
    // Deep Audit 2 (A UG-3): clear() also wipes the hide-zero pin the suite sets — re-pin it off so these tests keep the old default-off behaviour they were written against.
    window.localStorage.setItem('bawa:hide-zero:v1', 'false');
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    const lastUpdatedAt = Math.floor(Date.now() / 1000) - 30;
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => ({
        bitcoin: { usd: 62683, last_updated_at: lastUpdatedAt, usd_24h_change: 2.5 },
        ethereum: { usd: 1774.93, last_updated_at: lastUpdatedAt, usd_24h_change: -1 },
        tron: { usd: 0.310229, last_updated_at: lastUpdatedAt },
        'the-open-network': { usd: 1.028, last_updated_at: lastUpdatedAt },
      }),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(
        mounted.div.querySelector('[aria-label="Portfolio breakdown"]'),
      ).toBeNull();
      expect(mounted.div.textContent).not.toContain('of portfolio');
      expect(mounted.div.textContent).not.toContain('Nothing to break down yet');
      // The holdings themselves still show on the list, with values.
      expect(mounted.div.textContent).toContain('Bitcoin');
      expect(mounted.div.textContent).toContain('Ethereum');
      expect(mounted.div.textContent).toContain('$62,683.00');
      expect(mounted.div.textContent).toContain('$1,774.93');
      // §5.6 (U2a): the NFT line lives on the NFTs tab now, not under
      // the list.
      expect(mounted.div.textContent).not.toContain(
        "NFTs this wallet holds will appear here.",
      );
      expect(mounted.div.querySelector('[role="group"][aria-label="Assets"]')).not.toBeNull();
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('copies the receiving address from the hero Copy button in one tap', async () => {
    // P0-A (plan P0-1, Lane E M8): copy address is 1 tap from Home —
    // the hero carries its own Copy button beside the shortened
    // address, and the button itself flips to "Copied" for 2 s on
    // success, not a status line elsewhere. Receive keeps its own
    // copy button.
    const address = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
    const writeText = vi.fn().mockResolvedValue(undefined);
    type ClipboardStub = {
      clipboard?: { writeText: (value: string) => Promise<void> };
    };
    const navigatorStub = navigator as unknown as ClipboardStub;
    const previousClipboard = navigatorStub.clipboard;
    navigatorStub.clipboard = { writeText };
    setWallet(balancesFor({}), {
      vaultAddresses: { eth: [address] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('0x742d…f44e');
      const copy = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Copy',
      ) as HTMLButtonElement | undefined;
      expect(copy).not.toBeUndefined();
      await act(async () => {
        copy?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(writeText).toHaveBeenCalledWith(address);
      expect(copy?.textContent).toBe('Copied');
      // The label flips back after 2 s.
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 2100));
      });
      expect(copy?.textContent).toBe('Copy');
    } finally {
      navigatorStub.clipboard = previousClipboard;
      await mounted.cleanup();
    }
  });

  it('copies the receiving address from the hero Copy button in one tap', async () => {
    // P1 item 6: the sixth money action is a Copy tile — same
    // address, same one-tap copy as the hero button, same "Copied"
    // flip. The tile is disabled with no address to copy.
    const address = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
    const writeText = vi.fn().mockResolvedValue(undefined);
    type ClipboardStub = {
      clipboard?: { writeText: (value: string) => Promise<void> };
    };
    const navigatorStub = navigator as unknown as ClipboardStub;
    const previousClipboard = navigatorStub.clipboard;
    navigatorStub.clipboard = { writeText };
    setWallet(balancesFor({}), {
      vaultAddresses: { eth: [address] },
    });
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: anchor on the Receive link, which is never
      // gated off — the Swap link the old code anchored on is gone
      // under a narrowed template.
      const tile = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Copy',
      ) as HTMLButtonElement | undefined;
      expect(tile).not.toBeUndefined();
      expect(tile?.disabled).toBe(false);
      await act(async () => {
        tile?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(writeText).toHaveBeenCalledWith(address);
      expect(tile?.textContent).toBe('Copied');
    } finally {
      navigatorStub.clipboard = previousClipboard;
      await mounted.cleanup();
    }
  });

  it('shows the 24h change on its own line under the price (F4, I-20)', async () => {
    // P0-A (plan P0-2, Lane A F2): the movement the feed already
    // carries shows on the row's existing detail line — no extra row
    // height, no new fetch. The sign carries it; the palette cap
    // allows no green/red class in the app.
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    const lastUpdatedAt = Math.floor(Date.now() / 1000) - 30;
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => ({
        bitcoin: { usd: 62683, last_updated_at: lastUpdatedAt, usd_24h_change: 2.5 },
        ethereum: { usd: 1774.93, last_updated_at: lastUpdatedAt, usd_24h_change: -1 },
        tron: { usd: 0.310229, last_updated_at: lastUpdatedAt },
        'the-open-network': { usd: 1.028, last_updated_at: lastUpdatedAt },
      }),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      const rows = [...mounted.div.querySelectorAll('[data-slot="asset-row"]')];
      const btc = rows.find((row) => row.textContent?.includes('Bitcoin'));
      expect(btc).not.toBeUndefined();
      // F4 (I-20): price and 24h change are separate block lines
      // now (the single line wrapped inside the 7rem mobile cap), so
      // the joined "price · 24h" string no longer appears.
      expect(btc?.textContent).toContain('$62,683.00');
      expect(btc?.textContent).toContain('24h +2.50%');
      expect(btc?.textContent).not.toContain('$62,683.00 · 24h +2.50%');
      const eth = rows.find((row) => row.textContent?.includes('Ethereum'));
      expect(eth).not.toBeUndefined();
      expect(eth?.textContent).toContain('$1,774.93');
      expect(eth?.textContent).toContain('24h -1.00%');
      expect(eth?.textContent).not.toContain('$1,774.93 · 24h -1.00%');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows "0 BTC" as the amount with no "Zero balance" subline', async () => {
    // P0-A double-zero (Lane A asset-list audit, Lane D #49): one
    // balance line per row — the list variant matches the table.
    setWallet(
      balancesFor({
        btc: { status: 'zero', value: '0' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => freshPayload(),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      const rows = [...mounted.div.querySelectorAll('[data-slot="asset-row"]')];
      const btc = rows.find((row) => row.textContent?.includes('Bitcoin'));
      expect(btc).not.toBeUndefined();
      expect(btc?.textContent).toContain('0 BTC');
      // Lane X (Lane D #49): no "Zero balance" subline any more —
      // the amount line ("0 BTC") is the only balance line.
      expect(btc?.textContent).not.toContain('Zero balance');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('falls back to the last known 24h change when the quote ages out', async () => {
    // P0-A stale fallback: when CoinGecko 429s, the row keeps the
    // last known movement and says it is stale, rather than dropping
    // the line. The aged-out price itself is never shown as current.
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'available', value: '0' },
        ton: { status: 'available', value: '0' },
      }),
    );
    const lastUpdatedAt = Math.floor(Date.now() / 1000) - 11 * 60;
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => ({
        bitcoin: { usd: 62683, last_updated_at: lastUpdatedAt, usd_24h_change: 2.5 },
        ethereum: { usd: 1774.93, last_updated_at: lastUpdatedAt, usd_24h_change: -1 },
        tron: { usd: 0.310229, last_updated_at: lastUpdatedAt },
        'the-open-network': { usd: 1.028, last_updated_at: lastUpdatedAt },
      }),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      const rows = [...mounted.div.querySelectorAll('[data-slot="asset-row"]')];
      const btc = rows.find((row) => row.textContent?.includes('Bitcoin'));
      expect(btc).not.toBeUndefined();
      // F4 (I-20): price and 24h change are separate block lines now.
      expect(btc?.textContent).toContain('No price');
      expect(btc?.textContent).toContain('24h +2.50%');
      expect(btc?.textContent).not.toContain('stale');
      expect(btc?.textContent).not.toContain('Unavailable · 24h +2.50%');
      expect(btc?.textContent).not.toContain('$62,683.00');
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('stacks the hero and quick actions in one column (S1)', async () => {
    // S1 (single-column stacked): the hero and the quick actions stack
    // in one column at every width - no 7fr/5fr grid, no baseline
    // alignment. S2-01: the money actions (Send / Receive / Swap /
    // Buy / Copy) sit in one labelled "Quick actions" section below
    // the hero — one row of five at desktop, two rows (three + two)
    // below it. This pins S1's single-column arrangement plus the
    // S2-01 section shape.
    setWallet(balancesFor({}));
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: anchor on the Receive link, which is never
      // gated off — the Send link the old code anchored on is gone
      // where the template switches send off. The link count is the
      // template's action set; the Copy button is always the last child.
      const firstAction = mounted.div.querySelector('a[href="/receive"]');
      expect(firstAction).not.toBeNull();
      const actions = firstAction?.parentElement;
      expect(actions?.className).toContain('grid-cols-4');
      expect(actions?.className).not.toContain('lg:self-end');
      // S2-01: the grid lives in its own labelled section with a
      // visible heading, not as a bare grid under the hero.
      const section = actions?.parentElement;
      expect(section?.tagName).toBe('SECTION');
      expect(section?.getAttribute('aria-label')).toBe('Quick actions');
      expect(section?.querySelector('h2')).toBeNull();
      const heroGrid = section?.parentElement;
      expect(heroGrid?.className).toContain('space-y-6');
      expect(heroGrid?.className).not.toContain('lg:grid-cols-[7fr_5fr]');
      // The whole actions column is the template's money actions: the
      // gated links and the Copy button, nothing added or removed
      // (Buy hidden while unconfigured, DECISIONS section 86).
      const expectedLinks =
        (templateAllowsFeature('send') ? 1 : 0) +
        1 +
        (templateAllowsFeature('swap') ? 1 : 0);
      // Batch 5: Track is the fourth action while Buy is unusable.
      expect(actions?.querySelectorAll(':scope > a')).toHaveLength(expectedLinks + 1);
      expect(actions?.querySelectorAll(':scope > button')).toHaveLength(0);
      expect(actions?.children).toHaveLength(expectedLinks + 1);
    } finally {
      await mounted.cleanup();
    }
  });
  it('searches assets; hide-small state applies without a Home toggle (Batch 1)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '1000' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    stubPriceFetch({ ok: true, status: 200, json: async () => freshPayload() });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      expect(mounted.div.textContent).toContain('Bitcoin');
      const search = mounted.div.querySelector(
        'input[aria-label="Search your assets"]',
      ) as HTMLInputElement;
      expect(search).not.toBeNull();
      const setter = Object.getOwnPropertyDescriptor(
        HTMLInputElement.prototype,
        'value',
      )?.set;
      await act(async () => {
        setter?.call(search, 'ethereum');
        search.dispatchEvent(new Event('input', { bubbles: true }));
      });
      expect(mounted.div.textContent).not.toContain('Bitcoin');
      expect(mounted.div.textContent).toContain('Ethereum');
      await act(async () => {
        setter?.call(search, '');
        search.dispatchEvent(new Event('input', { bubbles: true }));
      });
      // Batch 1: no Hide small toggle on Home (it lives on
      // Assets); search alone filters here.
      const labels = [...mounted.div.querySelectorAll('button')].map(
        (candidate) => candidate.textContent,
      );
      expect(labels).not.toContain('Hide small');
      expect(mounted.div.textContent).toContain('Bitcoin');
      expect(mounted.div.textContent).toContain('Ethereum');
    } finally {
      window.localStorage.removeItem('bawa:hide-small:v1');
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

  it('shows the weighted day change and at most one hero status (Batch 5)', async () => {
    setWallet(
      balancesFor({
        btc: { status: 'available', value: '100000000' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'zero', value: '0' },
        ton: { status: 'zero', value: '0' },
      }),
    );
    const lastUpdatedAt = Math.floor(Date.now() / 1000) - 30;
    stubPriceFetch({
      ok: true,
      status: 200,
      json: async () => ({
        bitcoin: { usd: 62683, usd_24h_change: 2, last_updated_at: lastUpdatedAt },
        ethereum: { usd: 1774.93, usd_24h_change: -10, last_updated_at: lastUpdatedAt },
        tron: { usd: 0.310229, usd_24h_change: 0, last_updated_at: lastUpdatedAt },
        'the-open-network': { usd: 1.028, usd_24h_change: 0, last_updated_at: lastUpdatedAt },
      }),
    });
    const mounted = await mountScreen();
    try {
      await clickRefreshPrices(mounted);
      const day = mounted.div.querySelector('[data-day-change]');
      expect(day?.textContent).toContain('1.7% today');
      expect(mounted.div.querySelectorAll('[data-hero-status]')).toHaveLength(0);
    } finally {
      vi.unstubAllGlobals();
      await mounted.cleanup();
    }
  });

});

