// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { NetworkSelectionScreen } from './network-selection';
import { useWallet } from '../state/wallet-context';
import { SUPPORTED_CHAINS, RPC_MANAGED_CHAINS, CHAINS } from '../wallet/chains';
import {
  templateAllowsAllChains,
  templateAllowsChain,
  templateExpectedChains,
} from '../wallet/template-test';
import {
  CHAIN_FAMILY_LABELS,
  CHAIN_FAMILY_ORDER,
  chainFamilyId,
  filterChains,
} from './chain-search-select';
import type { ChainId } from '../engine/boundary';
import { DEFAULT_ENABLED_CHAINS } from '../wallet/tokens';

vi.mock('../state/wallet-context', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../state/wallet-context')>()),
  useWallet: vi.fn(),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

type Wallet = ReturnType<typeof useWallet>;

function setWallet(enabledChains: string[], overrides: Partial<Wallet> = {}) {
  const mock = {
    enabledChains,
    setChainEnabled: vi.fn(),
    customTokens: [],
    vaultState: 'unlocked',
    devnetEnabled: false,
    setDevnetEnabled: vi.fn(async () => {}),
    refreshBalances: vi.fn(async () => {}),
    refreshHistory: vi.fn(async () => {}),
    balances: {},
    history: {},
    ...overrides,
  };
  vi.mocked(useWallet).mockReturnValue(
    mock as unknown as ReturnType<typeof useWallet>,
  );
  return mock;
}


async function openDisclosures(div: HTMLDivElement, labels: string[]) {
  for (const label of labels) {
    const details = [...div.querySelectorAll('details')].find((el) =>
      el.querySelector('summary')?.textContent?.includes(label),
    );
    if (details && !details.open) {
      await act(async () => {
        details.open = true;
        details.dispatchEvent(new Event('toggle'));
      });
    }
  }
}

async function mountScreen() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter>
        <NetworkSelectionScreen />
      </MemoryRouter>,
    );
  });
  await openDisclosures(div, ['RPC endpoints', 'Price sources', 'Test networks']);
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

// The Mainnet chain list, scoped: the page also carries the Devnet
// switch and the RPC manager's own rows, which are not chain toggles.
function chainList(mounted: { div: HTMLDivElement }): HTMLUListElement {
  const list = mounted.div.querySelector('ul[aria-label="Chain list"]');
  if (!list) throw new Error('chain list not found');
  return list as HTMLUListElement;
}

// Lane 6 redesign: the RPC manager shows one chain at a time, picked
// through the search picker. Open it and click the option by name.
async function selectRpcChain(
  mounted: { div: HTMLDivElement },
  name: string,
): Promise<void> {
  const input = mounted.div.querySelector<HTMLInputElement>('#rpc-chain');
  if (!input) throw new Error('RPC chain picker not found');
  await act(async () => {
    input.focus();
    input.click();
  });
  const option = [...mounted.div.querySelectorAll('[role="option"]')].find(
    (o) => o.textContent?.includes(name),
  ) as HTMLElement | undefined;
  if (!option) throw new Error(`RPC chain option not found: ${name}`);
  await act(async () => {
    option.click();
  });
}

describe('NetworkSelectionScreen', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('lists all 87 registry chains with a toggle each', async () => {
    // P1 item 7 (F36): rows are logo + name + toggle only — no
    // ticker, slug, ACTIVE/DISABLED pill, Enable/Disable or View.
    setWallet([...SUPPORTED_CHAINS].filter((chain) => chain !== 'sol'));
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: the list is the template's share of the
      // registry — all 87 in-repo, only Ethereum under minimal.
      const offered = templateExpectedChains(SUPPORTED_CHAINS);
      for (const [name, chain] of [
        ['Bitcoin', 'btc'],
        ['Ethereum', 'eth'],
        ['TRON', 'trx'],
        ['TON', 'ton'],
        ['Solana', 'sol'],
        ['BNB Smart Chain', 'bsc'],
        ['Polygon', 'matic'],
        ['Arbitrum One', 'arb'],
        ['OP Mainnet', 'op'],
        ['Base', 'base'],
        ['Avalanche C-Chain', 'avax'],
        ['Litecoin', 'ltc'],
        ['Dogecoin', 'doge'],
      ] as [string, ChainId][]) {
        if (templateAllowsChain(chain)) {
          expect(mounted.div.textContent).toContain(name);
        }
      }
      expect(mounted.div.textContent).not.toContain('DISABLED');
      expect(mounted.div.textContent).not.toContain('ACTIVE');
      expect(mounted.div.textContent).not.toContain('Last balance from');
      // Scoped to the chain list: the page also carries the Devnet
      // switch, which is not a chain toggle.
      expect(
        chainList(mounted).querySelectorAll('[role="switch"]'),
      ).toHaveLength(offered.length);
      // Family filter options (M5, C-16: a radiogroup, not tabs) with
      // registry counts — the counts are the template's share per
      // family, and every family tab renders even at zero.
      const familyCounts = new Map<string, number>();
      for (const chain of offered) {
        const family = chainFamilyId(chain);
        familyCounts.set(family, (familyCounts.get(family) ?? 0) + 1);
      }
      const tabs = [...mounted.div.querySelectorAll('[role="radio"]')].map(
        (tab) => tab.textContent,
      );
      expect(tabs).toEqual([
        `All (${offered.length})`,
        ...CHAIN_FAMILY_ORDER.map(
          (id) => `${CHAIN_FAMILY_LABELS[id]} (${familyCounts.get(id) ?? 0})`,
        ),
      ]);
    } finally {
      await mounted.cleanup();
    }
  });

  it('default view carries only enabled/default switches, no RPC buttons (Batch 9)', async () => {
    setWallet([...DEFAULT_ENABLED_CHAINS]);
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    await act(async () => {
      root.render(
        <MemoryRouter>
          <NetworkSelectionScreen />
        </MemoryRouter>,
      );
    });
    try {
      const switches = div.querySelectorAll('[role="switch"]');
      // 22 enabled chains + devnet switch; More/RPC/Prices closed
      // render nothing.
      expect(switches.length).toBeLessThanOrEqual(DEFAULT_ENABLED_CHAINS.length + 1);
      expect(div.textContent).not.toContain('Check all connections');
      expect(div.textContent).not.toContain('Add RPC');
    } finally {
      await act(async () => root.unmount());
      div.remove();
    }
  });

  it('keeps non-default chains behind a More chains disclosure on a fresh wallet', async () => {
    // Reverify fix (Networks density): 105+ visible toggles became
    // the enabled-or-default chains up front, the rest behind one
    // disclosure. Every toggle stays in the DOM and reachable.
    setWallet([...DEFAULT_ENABLED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const offered = templateExpectedChains(SUPPORTED_CHAINS);
      const primary = chainList(mounted).querySelectorAll('[role="switch"]');
      expect(mounted.div.querySelector('ul[aria-label="More chains"]')).toBeNull();
      await openDisclosures(mounted.div, ['More chains']);
      const moreList = mounted.div.querySelector('ul[aria-label="More chains"]');
      const more = moreList?.querySelectorAll('[role="switch"]') ?? [];
      expect(primary.length + more.length).toBe(offered.length);
      if (offered.length > DEFAULT_ENABLED_CHAINS.length) {
        expect(primary.length).toBeLessThan(offered.length);
        expect(more.length).toBeGreaterThan(0);
        const details = moreList?.closest('details');
        expect(details).not.toBeNull();
        expect(details?.open).toBe(true);
        expect(details?.querySelector('summary')?.textContent).toContain(
          `More chains (${more.length})`,
        );
        // No enabled chain is folded away.
        for (const toggle of more) {
          expect(toggle.getAttribute('aria-checked')).toBe('false');
        }
      }
      // Diet: short count line up front.
      expect(mounted.div.textContent).toMatch(/\d+\/\d+ on\./);
      expect(mounted.div.textContent).not.toContain('Off chains hide');
    } finally {
      await mounted.cleanup();
    }
  });

  it('toggling a chain off calls setChainEnabled with false, exactly once', async () => {
    const wallet = setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const switches = chainList(mounted).querySelectorAll('[role="switch"]');
      expect(switches).toHaveLength(templateExpectedChains(SUPPORTED_CHAINS).length);
      // Phase 11, Lane F: toggle Bitcoin where offered, Ethereum under
      // the single-chain template — the toggle behaviour is the same.
      const toggled: { id: ChainId; name: string } = templateAllowsChain('btc')
        ? { id: 'btc', name: 'Bitcoin' }
        : { id: 'eth', name: 'Ethereum' };
      const button = chainList(mounted).querySelector(
        `[aria-label^="${toggled.name} "]`,
      ) as HTMLButtonElement | null;
      expect(button).not.toBeNull();
      expect(button?.getAttribute('aria-checked')).toBe('true');
      await act(async () => {
        button!.click();
      });
      expect(wallet.setChainEnabled).toHaveBeenCalledTimes(1);
      expect(wallet.setChainEnabled).toHaveBeenCalledWith(toggled.id, false);
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives every chain row a 44px-tall click target (1B-F06)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      // The switch itself is 28px tall, below the 44px bar — the
      // row is the touch target: 32px logo + py-2 (16px) + border.
      const rows = [...chainList(mounted).querySelectorAll('li')];
      expect(rows.length).toBeGreaterThan(0);
      for (const row of rows) {
        expect(row.className).toContain('py-2');
        expect(
          row.querySelector('img[width="32"], [style*="width: 32px"]'),
        ).not.toBeNull();
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('compacts the list on mobile so the Aptos toggle clears the bottom nav (Deep Audit 5, E-N4)', async () => {
    // E-N4: the Aptos toggle sat at scroll 0 with its centre under
    // the bottom nav, and the chrome treatment alone does not move
    // mid-list rows — a row's position is set by the rows above it.
    // The section/card gaps tighten and each row loses 8px of
    // vertical padding below desktop (jsdom has no layout, so the
    // compaction is asserted on the class; the 44px Switch still
    // fits, so every row stays a >=44px target).
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const section = mounted.div.querySelector(
        'section[aria-label="Networks"]',
      );
      expect(section?.className).toContain('space-y-4');
      const rows = [...chainList(mounted).querySelectorAll('li')];
      expect(rows.length).toBeGreaterThan(0);
      for (const row of rows) {
        expect(row.className).toContain('max-desktop:py-1');
        // The desktop padding stays (1B-F06's 44px bar is unchanged).
        expect(row.className).toContain('py-2');
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('clicking a chain row toggles it once', async () => {
    const wallet = setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: the row is Bitcoin where offered, Ethereum
      // under the single-chain template.
      const toggled: { id: ChainId; name: string } = templateAllowsChain('btc')
        ? { id: 'btc', name: 'Bitcoin' }
        : { id: 'eth', name: 'Ethereum' };
      const row = chainList(mounted)
        .querySelector(`[aria-label^="${toggled.name} "]`)
        ?.closest('li');
      expect(row).not.toBeNull();
      await act(async () => {
        (row as HTMLLIElement).click();
      });
      expect(wallet.setChainEnabled).toHaveBeenCalledTimes(1);
      expect(wallet.setChainEnabled).toHaveBeenCalledWith(toggled.id, false);
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('sol'))('enabling a disabled chain calls setChainEnabled with true', async () => {
    const wallet = setWallet([...SUPPORTED_CHAINS].filter((chain) => chain !== 'sol'));
    const mounted = await mountScreen();
    try {
      const off = [...chainList(mounted).querySelectorAll('[role="switch"]')].filter(
        (entry) => entry.getAttribute('aria-checked') === 'false',
      );
      expect(off).toHaveLength(1);
      const sol = chainList(mounted).querySelector(
        '[aria-label^="Solana "]',
      ) as HTMLButtonElement | null;
      expect(sol).not.toBeNull();
      await act(async () => {
        sol!.click();
      });
      expect(wallet.setChainEnabled).toHaveBeenCalledTimes(1);
      expect(wallet.setChainEnabled).toHaveBeenCalledWith('sol', true);
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsAllChains(['btc', 'ltc', 'doge']))('the Bitcoin family option shows only Bitcoin, not Litecoin or Dogecoin', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const tab = [...mounted.div.querySelectorAll('[role="radio"]')].find(
        (entry) => entry.textContent === 'Bitcoin (1)',
      ) as HTMLButtonElement | undefined;
      expect(tab).not.toBeUndefined();
      await act(async () => {
        tab!.click();
      });
      // Scoped to the chain list: the "Bitcoin (1)" tab label itself
      // is outside it, and so is the Devnet switch.
      const list = chainList(mounted);
      expect(list.querySelectorAll('[role="switch"]')).toHaveLength(1);
      expect(list.textContent).toContain('Bitcoin');
      expect(list.textContent).not.toContain('Litecoin');
      expect(list.textContent).not.toContain('Dogecoin');
      expect(list.textContent).not.toContain('Ethereum');
    } finally {
      await mounted.cleanup();
    }
  });

  it('search filters inside the active family option', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: the EVM tab label carries the template's
      // EVM count, and 'arbi' matches the Arbitrum chains the template
      // offers (both in-repo, neither under minimal).
      const offered = templateExpectedChains(SUPPORTED_CHAINS);
      const evmOffered = offered.filter((chain) => chainFamilyId(chain) === 'evm');
      const tab = [...mounted.div.querySelectorAll('[role="radio"]')].find(
        (entry) => entry.textContent === `EVM (${evmOffered.length})`,
      ) as HTMLButtonElement | undefined;
      expect(tab).not.toBeUndefined();
      await act(async () => {
        tab!.click();
      });
      const input = mounted.div.querySelector(
        '#network-search',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        if (input) {
          const setter = Object.getOwnPropertyDescriptor(
            window.HTMLInputElement.prototype,
            'value',
          )?.set;
          setter?.call(input, 'arbi');
          input.dispatchEvent(new Event('input', { bubbles: true }));
        }
      });
      const arbiMatches = filterChains(evmOffered, 'arbi');
      for (const chain of arbiMatches) {
        expect(mounted.div.textContent).toContain(CHAINS[chain].displayName);
      }
      // Scoped to the chain list: "Bitcoin" still appears in the
      // family option label and the RPC manager's Dogecoin note.
      // Phase 11, Lane F: with no match the screen renders its empty
      // state instead of the list — there is no list to count.
      if (arbiMatches.length > 0) {
        const list = chainList(mounted);
        expect(list.querySelectorAll('[role="switch"]')).toHaveLength(arbiMatches.length);
        expect(list.textContent).not.toContain('Bitcoin');
      } else {
        expect(mounted.div.textContent).toContain('No chains match');
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('states mainnet by default and shows the devnet switch when devnet is off', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      // Lane C: "Mainnet only. This wallet never connects to a test
      // network." was false — the devnet switch sits on this very
      // screen. The copy must say mainnet is the default, not the
      // only mode.
      // Lane X (Lane D #132): "Mainnet by default. Disabled chains hide
      // from Assets."
      expect(mounted.div.textContent).toMatch(/\d+\/\d+ on\./);
      expect(mounted.div.textContent).not.toContain(
        'Mainnet only. This wallet never connects to a test network.',
      );
      expect(mounted.div.textContent).toContain('Devnet test mode');
      expect(mounted.div.textContent).not.toContain('Devnet test mode is on.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps the search placeholder short enough for a phone (F4, I-21)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      expect(
        mounted.div.querySelector<HTMLInputElement>('#network-search')?.placeholder,
      ).toBe('Search chains');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps family options on one scrollable row (F4, I-22)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const tablist = mounted.div.querySelector('[role="radiogroup"]'); // (radiogroup, C-16)
      expect(tablist?.className).toContain('flex-wrap');
      expect(tablist?.className).not.toContain('overflow-x-auto');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane G6 (F1): at 390px the strip holds 624px of radios in a
  // 290px window, and the browser's focus scroll left the
  // newly-checked radio mostly off-screen after ArrowRight (Bitcoin:
  // only ~28px visible; Other: ~22px). The handler must scroll the
  // newly-checked radio fully into view. jsdom has no layout and no
  // scrollIntoView, so the pin is the call itself (stubbed here) on
  // the right element with the minimum-scroll options.
  it('scrolls the newly-checked family radio into view on arrow-key nav (Lane G6 F1)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const scrollIntoView = vi.fn();
    const original = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = scrollIntoView as unknown as typeof HTMLElement.prototype.scrollIntoView;
    const mounted = await mountScreen();
    try {
      const all = mounted.div.querySelector(
        '[role="radio"][aria-checked="true"]',
      ) as HTMLButtonElement;
      expect(all.textContent).toContain('All (');
      await act(async () => {
        all.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }),
        );
      });
      const evm = mounted.div.querySelector(
        '#networks-family-evm-radio',
      ) as HTMLButtonElement;
      expect(evm.getAttribute('aria-checked')).toBe('true');
      expect(scrollIntoView).toHaveBeenCalledWith({
        block: 'nearest',
        inline: 'nearest',
      });
      expect(scrollIntoView.mock.instances).toContain(evm);
    } finally {
      await mounted.cleanup();
      HTMLElement.prototype.scrollIntoView = original;
    }
  });

  it('scrolls a tapped family radio into view (Lane G6 F1)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const scrollIntoView = vi.fn();
    const original = HTMLElement.prototype.scrollIntoView;
    HTMLElement.prototype.scrollIntoView = scrollIntoView as unknown as typeof HTMLElement.prototype.scrollIntoView;
    const mounted = await mountScreen();
    try {
      const solana = mounted.div.querySelector(
        '#networks-family-solana-radio',
      ) as HTMLButtonElement;
      await act(async () => {
        solana.click();
      });
      expect(solana.getAttribute('aria-checked')).toBe('true');
      expect(scrollIntoView).toHaveBeenCalledWith({
        block: 'nearest',
        inline: 'nearest',
      });
      expect(scrollIntoView.mock.instances).toContain(solana);
    } finally {
      await mounted.cleanup();
      HTMLElement.prototype.scrollIntoView = original;
    }
  });

  it('states devnet test mode and lists the test networks when devnet is on', async () => {
    setWallet([...SUPPORTED_CHAINS], { devnetEnabled: true });
    const mounted = await mountScreen();
    try {
      // Fix-audit-2 Lane C (L-16): the copy names what devnet
      // actually covers instead of overstating it. Devnet extension
      // (2026-12-08): 56 test networks with live balances and
      // receive; sending works on the four broadcast chains only.
      expect(mounted.div.textContent).not.toContain(
        'Devnet on — test networks only. Switch it off below.',
      );
      expect(mounted.div.textContent).toContain(
        'Test tokens have no value.',
      );
      expect(mounted.div.textContent).not.toContain(
        'Mainnet only. This wallet never connects to a test network.',
      );
      expect(mounted.div.textContent).toContain('Bitcoin testnet4');
      // Lane 3 (2026-12-14): devnet mode shows the compact test
      // network grid instead of the 95-chain mainnet toggle list.
      expect(mounted.div.textContent).toContain('Test networks (56)');
      expect(
        mounted.div.querySelector('ul[aria-label="Chain list"]'),
      ).toBeNull();
      expect(
        mounted.div.querySelectorAll(
          'ul[aria-label="Test network list"] li',
        ).length,
      ).toBe(56);
      expect(mounted.div.querySelector('#network-search')).toBeNull();
      expect(mounted.div.querySelector('#devnet-search')).not.toBeNull();
      // The switch back to mainnet stays on the screen.
      expect(mounted.div.textContent).toContain('Devnet test mode');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('NetworkSelectionScreen — RPC endpoints (UI/UX fixes, item 19)', () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  /** Rows of the RPC card: the Mainnet card rows never mention Primary. */
  function rpcRows(mounted: { div: HTMLDivElement }): HTMLLIElement[] {
    return [...mounted.div.querySelectorAll('li')].filter((li) =>
      li.textContent?.includes('Primary'),
    );
  }

  function rowFor(
    mounted: { div: HTMLDivElement },
    chainName: string,
  ): HTMLLIElement {
    const row = rpcRows(mounted).find((li) =>
      li.textContent?.includes(chainName),
    );
    if (!row) throw new Error(`no RPC row for ${chainName}`);
    return row;
  }

  async function clickButton(button: HTMLButtonElement): Promise<void> {
    await act(async () => {
      button.click();
    });
  }

  it('lists each managed chain with its primary and backup endpoints', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('RPC endpoints');
      const eth = rowFor(mounted, 'Ethereum');
      expect(eth.textContent).toContain('ethereum-rpc.publicnode.com');
      expect(eth.textContent).toContain('eth.drpc.org');
      expect(eth.textContent).toContain('Primary');
      // Diet: Backup chip gone — order implies it.
      expect(
        [...eth.querySelectorAll('span')].some(
          (span) => span.textContent === 'Backup',
        ),
      ).toBe(false);
      // Phase 11, Lane F: the Bitcoin row only exists where the
      // template offers Bitcoin — the Ethereum row above is always
      // present. (Deep Audit 2, C-F12: the Dogecoin note is no
      // longer static text under every chain.)
      if (templateAllowsChain('btc')) {
        await selectRpcChain(mounted, 'Bitcoin');
        const btc = rowFor(mounted, 'Bitcoin');
        expect(btc.textContent).toContain('mempool.space');
        expect(btc.textContent).toContain('blockstream.info');
      }
      // Deep Audit 2 (C-F12): the Dogecoin note is Dogecoin-only —
      // it used to show under every chain in the RPC picker. Dogecoin
      // is not an RPC-managed chain (its adapters do not consume
      // resolveRpcEndpoints), so it can never be the selection and
      // the note shows for no chain here; assert it stays absent
      // for the Ethereum default and for Bitcoin.
      expect(mounted.div.textContent).not.toContain(
        'Dogecoin: built-in failover, no custom RPC.',
      );
      if (templateAllowsChain('btc')) {
        await selectRpcChain(mounted, 'Bitcoin');
        expect(mounted.div.textContent).not.toContain(
          'Dogecoin: built-in failover, no custom RPC.',
        );
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('Use backup swaps the primary and backup for one chain', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const ethRow = rowFor(mounted, 'Ethereum');
      const button = [...ethRow.querySelectorAll('button')].find(
        (b) => b.textContent === 'Use backup',
      );
      expect(button).toBeDefined();
      await clickButton(button!);
      const updated = rowFor(mounted, 'Ethereum');
      // The badge span's own text is exactly "Primary" — the outer
      // endpoint container also contains it, but is not the badge.
      const primary = [...updated.querySelectorAll('span')].find(
        (s) => s.textContent === 'Primary',
      );
      expect(updated.textContent).toContain('eth.drpc.org');
      expect(primary?.previousSibling?.textContent).toContain(
        'eth.drpc.org',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('adds a custom RPC and lists it as Custom', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        'input[placeholder^="https://"]',
      ) as HTMLInputElement | null;
      const add = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Add RPC',
      );
      expect(input).not.toBeNull();
      expect(add).toBeDefined();
      await act(async () => {
        if (input) {
          const setter = Object.getOwnPropertyDescriptor(
            window.HTMLInputElement.prototype,
            'value',
          )?.set;
          // Lane F: only origins on the wallet's allowed connection
          // list can be added — Flashbots is one of the one-tap
          // suggestions, so it is accepted.
          setter?.call(input, 'https://rpc.flashbots.net');
          input.dispatchEvent(new Event('input', { bubbles: true }));
        }
      });
      await clickButton(add!);
      const eth = rowFor(mounted, 'Ethereum');
      expect(eth.textContent).toContain('rpc.flashbots.net');
      expect(eth.textContent).toContain('Custom');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no custom-RPC marker on the Mainnet row', async () => {
    // P1 item 7 (F36): the Mainnet row is logo + name + toggle only,
    // so a custom RPC no longer shows there — this reverses the Lane 5
    // marker the previous version of this test pinned. The custom
    // entry is still marked 'Custom' on the RPC manager's own row
    // (behind the "RPC endpoints" disclosure).
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      // The Mainnet list row (not the RPC manager's 'Custom RPC URL'
      // label, which always contains those words): find the row for
      // Ethereum that is not the RPC-manager row.
      const mainnetRow = () =>
        [...mounted.div.querySelectorAll('li')].find(
          (li) =>
            li.textContent?.includes('Ethereum') &&
            !li.textContent?.includes('Primary'),
        );
      expect(mainnetRow()?.textContent).not.toContain('Custom RPC');
      const input = mounted.div.querySelector(
        'input[placeholder^="https://"]',
      ) as HTMLInputElement | null;
      const add = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Add RPC',
      );
      await act(async () => {
        if (input) {
          const setter = Object.getOwnPropertyDescriptor(
            window.HTMLInputElement.prototype,
            'value',
          )?.set;
          setter?.call(input, 'https://rpc.flashbots.net');
          input.dispatchEvent(new Event('input', { bubbles: true }));
        }
      });
      await clickButton(add!);
      expect(mainnetRow()?.textContent).not.toContain('Custom RPC');
      const eth = rowFor(mounted, 'Ethereum');
      expect(eth.textContent).toContain('Custom');
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects a custom RPC outside the allowed connection list and stores nothing', async () => {
    // Lane F: the browser refuses fetches to origins outside the CSP
    // connect-src allowlist, so such a URL is rejected with a plain
    // message instead of being stored as a dead entry.
    const wallet = setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        'input[placeholder^="https://"]',
      ) as HTMLInputElement | null;
      const add = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Add RPC',
      );
      await act(async () => {
        if (input) {
          const setter = Object.getOwnPropertyDescriptor(
            window.HTMLInputElement.prototype,
            'value',
          )?.set;
          setter?.call(input, 'https://custom.invalid/eth');
          input.dispatchEvent(new Event('input', { bubbles: true }));
        }
      });
      await clickButton(add!);
      expect(mounted.div.textContent).toMatch(/not on the allowed list/i);
      const eth = rowFor(mounted, 'Ethereum');
      expect(eth.textContent).not.toContain('custom.invalid');
      expect(wallet.refreshBalances).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects a non-https custom RPC with an error and stores nothing', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        'input[placeholder^="https://"]',
      ) as HTMLInputElement | null;
      const add = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Add RPC',
      );
      await act(async () => {
        if (input) {
          const setter = Object.getOwnPropertyDescriptor(
            window.HTMLInputElement.prototype,
            'value',
          )?.set;
          setter?.call(input, 'http://plain.invalid');
          input.dispatchEvent(new Event('input', { bubbles: true }));
        }
      });
      await clickButton(add!);
      expect(mounted.div.textContent).toMatch(/https/i);
      const eth = rowFor(mounted, 'Ethereum');
      expect(eth.textContent).not.toContain('plain.invalid');
    } finally {
      await mounted.cleanup();
    }
  });

  it('the chain picker excludes Dogecoin', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector<HTMLInputElement>('#rpc-chain');
      expect(input).not.toBeNull();
      await act(async () => {
        input!.focus();
        input!.click();
      });
      const options = [...mounted.div.querySelectorAll('[role="option"]')].map(
        (o) => o.textContent,
      );
      expect(options.join(' ')).toContain('Ethereum');
      expect(options.join(' ')).not.toContain('Dogecoin');
      // Phase 11, Lane F: the picker offers the managed chains this
      // build's template allows — all 86 in-repo, only Ethereum under
      // minimal.
      expect(options).toHaveLength(templateExpectedChains(RPC_MANAGED_CHAINS).length);
    } finally {
      await mounted.cleanup();
    }
  });

  it('switch all to backup and reset all to defaults work across chains', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const switchAll = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Switch all to backup',
      );
      expect(switchAll).toBeDefined();
      // Lane G: switch-all is two-tap now — first tap only arms.
      await clickButton(switchAll!);
      const switchConfirm = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Tap again to switch all to backup',
      );
      expect(switchConfirm).toBeDefined();
      await clickButton(switchConfirm!);
      expect(rowFor(mounted, 'Ethereum').textContent).toContain(
        'eth.drpc.org',
      );
      // Phase 11, Lane F: the Bitcoin row only exists where the
      // template offers Bitcoin.
      if (templateAllowsChain('btc')) {
        await selectRpcChain(mounted, 'Bitcoin');
        expect(rowFor(mounted, 'Bitcoin').textContent).toContain('blockstream.info');
      }
      const resetAll = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Reset all to defaults',
      );
      expect(resetAll).toBeDefined();
      // 1B-F38: resetting all endpoints is two-tap now — the first
      // tap arms, the second resets.
      await clickButton(resetAll!);
      const resetConfirm = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Tap again to reset all',
      );
      expect(resetConfirm).toBeDefined();
      await clickButton(resetConfirm!);
      await selectRpcChain(mounted, 'Ethereum');
      const eth = rowFor(mounted, 'Ethereum');
      expect(eth.textContent).toContain('ethereum-rpc.publicnode.com');
    } finally {
      await mounted.cleanup();
    }
  });

  it('reset all to defaults needs two taps (1B-F38)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const switchAll = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Switch all to backup',
      );
      await clickButton(switchAll!);
      const switchConfirm2 = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Tap again to switch all to backup',
      );
      await clickButton(switchConfirm2!);
      expect(rowFor(mounted, 'Ethereum').textContent).toContain(
        'eth.drpc.org',
      );
      const resetAll = () =>
        [...mounted.div.querySelectorAll('button')].find((b) =>
          (b.textContent ?? '').toLowerCase().includes('reset all'),
        );
      // First tap only arms — nothing resets yet.
      await clickButton(resetAll()!);
      expect(rowFor(mounted, 'Ethereum').textContent).toContain(
        'eth.drpc.org',
      );
      expect(resetAll()?.textContent).toBe('Tap again to reset all');
      // Cancel disarms without resetting.
      const cancel = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Cancel',
      );
      expect(cancel).toBeDefined();
      await clickButton(cancel!);
      expect(resetAll()?.textContent).toBe('Reset all to defaults');
      expect(rowFor(mounted, 'Ethereum').textContent).toContain(
        'eth.drpc.org',
      );
      // Two taps execute.
      await clickButton(resetAll()!);
      await clickButton(resetAll()!);
      await selectRpcChain(mounted, 'Ethereum');
      expect(rowFor(mounted, 'Ethereum').textContent).toContain(
        'ethereum-rpc.publicnode.com',
      );
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('NetworkSelectionScreen — Lane F, FIX-ALL', () => {
  beforeEach(() => {
    window.localStorage.clear();
    vi.unstubAllGlobals();
  });

  /** The RPC row for a chain: the Mainnet card rows never mention Primary. */
  function rpcRow(mounted: { div: HTMLDivElement }, chainName: string): HTMLLIElement {
    const rows = [...mounted.div.querySelectorAll('li')].filter((li) =>
      li.textContent?.includes('Primary'),
    );
    const row = rows.find((li) => li.textContent?.includes(chainName));
    if (!row) throw new Error(`no RPC row for ${chainName}`);
    return row;
  }

  async function fillCustomRpc(
    mounted: { div: HTMLDivElement },
    url: string,
  ): Promise<void> {
    const input = mounted.div.querySelector(
      'input[placeholder^="https://"]',
    ) as HTMLInputElement | null;
    const add = [...mounted.div.querySelectorAll('button')].find(
      (b) => b.textContent === 'Add RPC',
    );
    expect(input).not.toBeNull();
    expect(add).toBeDefined();
    await act(async () => {
      if (input) {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(input, url);
        input.dispatchEvent(new Event('input', { bubbles: true }));
      }
    });
    await act(async () => {
      add!.click();
    });
  }

  it('Use backup refreshes balances straight away', async () => {
    const wallet = setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const ethRow = rpcRow(mounted, 'Ethereum');
      const button = [...ethRow.querySelectorAll('button')].find(
        (b) => b.textContent === 'Use backup',
      );
      expect(button).toBeDefined();
      await act(async () => {
        button!.click();
      });
      await vi.waitFor(() =>
        expect(wallet.refreshBalances).toHaveBeenCalled(),
      );
      expect(mounted.div.textContent).toMatch(
        /Ethereum switched to backup\. Refreshed\./,
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('Use moves a custom endpoint to primary and refreshes balances', async () => {
    const wallet = setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      await fillCustomRpc(mounted, 'https://rpc.flashbots.net');
      const eth = rpcRow(mounted, 'Ethereum');
      expect(eth.textContent).toContain('rpc.flashbots.net');
      // The Flashbots chip is the span holding its host text: the
      // inner host span's parent is the chip. (The endpoint wrapper
      // span also contains the host text, so an includes-match would
      // find the wrapper and its first "Use" — the wrong
      // chain's button.)
      const host = [...eth.querySelectorAll('span')].find(
        (s) => s.textContent === 'rpc.flashbots.net',
      );
      const chip = host?.parentElement ?? undefined;
      const useThisOne = [...(chip?.querySelectorAll('button') ?? [])].find(
        (b) => b.textContent === 'Use',
      );
      expect(useThisOne).toBeDefined();
      await act(async () => {
        useThisOne!.click();
      });
      await vi.waitFor(() =>
        expect(wallet.refreshBalances).toHaveBeenCalled(),
      );
      const updated = rpcRow(mounted, 'Ethereum');
      const primary = [...updated.querySelectorAll('span')].find(
        (s) => s.textContent === 'Primary',
      );
      expect(primary?.previousSibling?.textContent).toContain(
        'rpc.flashbots.net',
      );
      expect(mounted.div.textContent).toMatch(
        /Ethereum switched to rpc\.flashbots\.net\. Refreshed\./,
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('the one-tap suggestion adds the well-known public RPC', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      const suggestion = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Add Flashbots',
      );
      expect(suggestion).toBeDefined();
      await act(async () => {
        suggestion!.click();
      });
      const eth = rpcRow(mounted, 'Ethereum');
      expect(eth.textContent).toContain('rpc.flashbots.net');
      expect(eth.textContent).toContain('Custom');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows which host answered the last balance, and the history source per chain', async () => {
    setWallet(
      [...SUPPORTED_CHAINS],
      {
        balances: {
          eth: { status: 'zero', value: '0', fetchedAtMs: 1795446545000, source: '1rpc.io' },
        },
        history: {
          eth: { status: 'loaded', txs: [], fetchedAtMs: 1795446545000 },
        },
      } as unknown as Partial<Wallet>,
    );
    const mounted = await mountScreen();
    try {
      const eth = rpcRow(mounted, 'Ethereum');
      expect(eth.textContent).toContain('Balance: 1rpc.io');
      // Partials fix (2026-11-28): Ethereum history moved from
      // eth.blockscout.com to Routescan (api.routescan.io).
      expect(eth.textContent).toContain('History: api.routescan.io');
      expect(eth.textContent).toContain('working');
      // Phase 11, Lane F: the Gnosis row only exists where the
      // template offers Gnosis.
      if (templateAllowsChain('gnosis')) {
        await selectRpcChain(mounted, 'Gnosis');
        const gnosis = rpcRow(mounted, 'Gnosis');
        // Gnosis history wired 2026-11-28 via gnosisscan.io (keyless,
        // browser fetch; plain curl is 403 Cloudflare).
        expect(gnosis.textContent).toContain('History: gnosisscan.io');
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('marks Base and BSC history as needing an API key (R21)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      await selectRpcChain(mounted, 'Base');
      const base = rpcRow(mounted, 'Base');
      expect(base.textContent).toContain('needs an Ankr API key');
      await selectRpcChain(mounted, 'BNB Smart Chain');
      const bsc = rpcRow(mounted, 'BNB Smart Chain');
      expect(bsc.textContent).toContain('needs a NodeReal API key');
    } finally {
      await mounted.cleanup();
    }
  });

  it('Price sources shows the live line only (diet)', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #137): "Prices: CoinGecko first, then CoinLore,
      // DexScreener, TonAPI, DefiLlama, Coinbase. Never guessed." —
      // R54 (Lane D2): the order is the code's merge order
      // (price-fallbacks.ts: DexScreener, TonAPI, DefiLlama, Coinbase);
      // DefiLlama moved before Coinbase in the 2026-12-08 token-feed
      // follow-up, TonAPI stays before DefiLlama.
      // Diet: static source-order paragraph gone; the live line
      // names the pricing sources when prices exist.
      expect(mounted.div.textContent).toContain('Price sources');
      expect(mounted.div.textContent).not.toContain('CoinGecko first');
      // Lane X (Lane D #138): "No prices yet — open Assets."
      expect(mounted.div.textContent).toContain('No prices yet — open Assets.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('Check probes each endpoint and reports working with the block height', async () => {
    setWallet([...SUPPORTED_CHAINS]);
    const stub = vi.fn(async (_url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as {
        method?: string;
      };
      if (body.method === 'eth_chainId') {
        return new Response(
          JSON.stringify({ jsonrpc: '2.0', result: '0x1', id: 1 }),
          { status: 200 },
        );
      }
      return new Response(
        JSON.stringify({ jsonrpc: '2.0', result: '0x1940ddc', id: 2 }),
        { status: 200 },
      );
    });
    vi.stubGlobal('fetch', stub);
    const mounted = await mountScreen();
    try {
      const ethRow = rpcRow(mounted, 'Ethereum');
      const check = [...ethRow.querySelectorAll('button')].find(
        (b) => b.textContent === 'Check',
      );
      expect(check).toBeDefined();
      await act(async () => {
        check!.click();
      });
      await vi.waitFor(() =>
        expect(mounted.div.textContent).toContain('Working · block'),
      );
      expect(stub).toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
      vi.unstubAllGlobals();
    }
  });
});
