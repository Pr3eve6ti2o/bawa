// @vitest-environment jsdom

import { act } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  chainFamily,
  ChainSearchSelect,
  filterChains,
  groupChainsByFamily,
  LAST_USED_CHAIN_KEY,
  MAX_RECENT_CHAINS,
  pickerFamilyTabs,
  readLastUsedChain,
  readRecentChains,
  RECENT_CHAINS_KEY,
  recordLastUsedChain,
  SEND_RECENT_CHAINS_KEY,
} from './chain-search-select';
import {
  templateAllowsAllChains,
  templateAllowsChain,
  templateExpectedChains,
} from '../wallet/template-test';
import type { ChainId } from '../engine/boundary';

// Phase 11, Lane F: where a test picks a chain, it picks Solana where
// the template offers it and Ethereum under the single-chain template —
// the interaction is the same either way, only the chain differs.
const PICKED_CHAIN: { id: ChainId; label: string; name: string; alt: string } =
  templateAllowsChain('sol')
    ? { id: 'sol', label: 'Solana SOL', name: 'Solana', alt: 'Solana logo' }
    : { id: 'eth', label: 'Ethereum ETH', name: 'Ethereum', alt: 'ETH logo' };

// UI/UX Round 2, item 3: the watch-only chain picker was one horizontal
// row of 22 pills that slid sideways and cut chains off past the edge.
// It is now a search bar that opens the full list on click, with the
// chains the user picked before in a Recent row right below it.
const CHAINS: ChainId[] = [
  'btc',
  'eth',
  'trx',
  'ton',
  'sol',
  'bsc',
  'matic',
  'arb',
  'op',
  'base',
  'avax',
  'gnosis',
  'celo',
  'linea',
  'mantle',
  'scroll',
  'opbnb',
  'metis',
  'aurora',
  'fantom',
  'ltc',
  'doge',
];

const actGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

describe('filterChains', () => {
  it('returns every chain for an empty query', () => {
    expect(filterChains(CHAINS, '')).toEqual(CHAINS);
    expect(filterChains(CHAINS, '   ')).toEqual(CHAINS);
  });

  it('matches by display name', () => {
    // 'bit' is a substring of both Bitcoin and Arbitrum — substring
    // matching is the point, the list shows the full name either way.
    expect(filterChains(CHAINS, 'bit')).toEqual(['btc', 'arb']);
    expect(filterChains(CHAINS, 'bitcoin')).toEqual(['btc']);
    expect(filterChains(CHAINS, 'SOLANA')).toEqual(['sol']);
  });

  it('matches by chain id', () => {
    expect(filterChains(CHAINS, 'opbnb')).toEqual(['opbnb']);
    expect(filterChains(CHAINS, 'matic')).toEqual(['matic']);
  });

  it('matches by symbol, including shared symbols', () => {
    // Arbitrum One, OP Mainnet, Base, Linea, Scroll and Aurora all
    // settle in ETH, so 'eth' must list them all — the row shows the
    // chain name, not just the symbol, so they stay distinguishable.
    expect(filterChains(CHAINS, 'eth')).toEqual([
      'eth',
      'arb',
      'op',
      'base',
      'linea',
      'scroll',
      'aurora',
    ]);
  });

  it('returns nothing when nothing matches', () => {
    expect(filterChains(CHAINS, 'zzz')).toEqual([]);
  });
});

describe('ChainSearchSelect', () => {
  let container: HTMLDivElement;
  let root: Root;
  let previousActEnvironment: boolean | undefined;

  function renderSelect(
    value: ChainId = 'btc',
    onChange: (chain: ChainId) => void = () => {},
  ) {
    act(() => {
      root.render(
        <ChainSearchSelect
          chains={CHAINS}
          value={value}
          onChange={onChange}
          id="test-chain-search"
        />,
      );
    });
    return container;
  }

  function input(): HTMLInputElement {
    const found = container.querySelector<HTMLInputElement>('#test-chain-search');
    if (!found) throw new Error('chain search input not found');
    return found;
  }

  function options(): Element[] {
    return [...container.querySelectorAll('[role="option"]')];
  }

  function openList(): void {
    if (!open) return;
    act(() => {
      input().blur();
      input().focus();
      input().click();
    });
  }

  function setInputValue(value: string): void {
    const setter = Object.getOwnPropertyDescriptor(
      window.HTMLInputElement.prototype,
      'value',
    )?.set;
    if (!setter) throw new Error('no input value setter');
    act(() => {
      setter.call(input(), value);
      input().dispatchEvent(new Event('input', { bubbles: true }));
    });
  }

  beforeEach(() => {
    previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
    actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    container = document.createElement('div');
    document.body.appendChild(container);
    root = createRoot(container);
    window.localStorage.clear();
  });

  afterEach(async () => {
    await act(async () => {
      root.unmount();
    });
    container.remove();
    window.localStorage.clear();
    if (previousActEnvironment === undefined) {
      delete actGlobal.IS_REACT_ACT_ENVIRONMENT;
    } else {
      actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
    }
  });

  it('shows the selected chain name while closed and no list', () => {
    renderSelect('sol');
    expect(input().value).toBe('Solana');
    expect(container.querySelector('[role="listbox"]')).toBeNull();
    expect(container.textContent).not.toContain('Recent');
  });

  it('opens the full list on click, with every chain as an option', () => {
    renderSelect();
    openList();
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
    // Phase 11, Lane F: the picker offers the chains this build's
    // template allows — every chain in-repo, only Ethereum under the
    // minimal template.
    expect(options()).toHaveLength(templateExpectedChains(CHAINS).length);
    expect(options().map((option) => option.textContent)).toContain('Ethereum ETH');
    if (templateAllowsChain('sol')) {
      expect(options().map((option) => option.textContent)).toContain('Solana SOL');
    }
    if (templateAllowsChain('doge')) {
      expect(options().map((option) => option.textContent)).toContain('Dogecoin DOGE');
    }
  });

  it.skipIf(!templateAllowsChain('sol'))('filters the list as the user types', () => {
    renderSelect();
    openList();
    setInputValue('sol');
    expect(options().map((option) => option.textContent)).toEqual(['Solana SOL']);
  });

  it('says so honestly when nothing matches', () => {
    renderSelect();
    openList();
    setInputValue('zzz');
    expect(options()).toHaveLength(0);
    expect(container.textContent).toContain('No chains match');
  });

  it('closes on a pointerdown outside the dropdown (F4, I-32)', () => {
    renderSelect();
    openList();
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
    act(() => {
      document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true }));
    });
    expect(container.querySelector('[role="listbox"]')).toBeNull();
  });

  it.skipIf(groupChainsByFamily(templateExpectedChains(CHAINS)).length < 2)(
    'wraps family tabs with no horizontal scrollbar (owner screenshot 2026-12-14)',
    () => {
      renderSelect();
      openList();
      const tablist = container.querySelector('[role="radiogroup"]');
      expect(tablist?.className).toContain('flex-wrap');
      expect(tablist?.className).not.toContain('overflow-x-auto');
    },
  );

  it.skipIf(pickerFamilyTabs(templateExpectedChains(CHAINS)).length <= 2)(
    'marks the selected family tab with an ink border hover does not have (S4)',
    () => {
      // A hovered tab used to read as selected: hover and selected
      // shared the bare sun fill (proven live — a hovered Bitcoin tab
      // computed sun with aria-checked=false). The selected tab now
      // also carries an ink border, so selected ≠ hover.
      renderSelect();
      openList();
      const tabs = [...container.querySelectorAll('[role="radio"]')];
      expect(tabs.length).toBeGreaterThan(2);
      const selected = tabs.filter(
        (tab) => tab.getAttribute('aria-checked') === 'true',
      );
      expect(selected).toHaveLength(1);
      // Token-exact: the unselected tabs carry `hover:bg-sun`, which
      // contains the substring 'bg-sun' — a substring assertion
      // cannot tell hover from selected.
      expect(selected[0]?.className.split(' ')).toContain('bg-sun');
      expect(selected[0]?.className).toContain('border-ink');
      for (const tab of tabs.filter(
        (tab) => tab.getAttribute('aria-checked') !== 'true',
      )) {
        expect(tab.className).toContain('border-transparent');
        expect(tab.className.split(' ')).not.toContain('bg-sun');
      }
    },
  );

  it('renders Recent pills as flat ink controls, not pill-shaped grey chips (S4)', () => {
    window.localStorage.setItem(
      RECENT_CHAINS_KEY,
      JSON.stringify(['sol', 'eth']),
    );
    renderSelect('btc');
    const pills = [
      ...container.querySelectorAll('[role="group"] button'),
    ];
    expect(pills.length).toBeGreaterThan(0);
    for (const pill of pills) {
      expect(pill.className).toContain('rounded-flat-sm');
      expect(pill.className).not.toContain('rounded-full');
      expect(pill.className).toContain('text-ink');
    }
  });

  it('picks a chain on click, closes, and remembers it in Recent', () => {
    const onChange = vi.fn();
    renderSelect('btc', onChange);
    openList();
    const picked = options().find(
      (option) => option.textContent === PICKED_CHAIN.label,
    );
    expect(picked).not.toBeUndefined();
    act(() => {
      picked!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (picked as HTMLElement).click();
    });
    expect(onChange).toHaveBeenCalledWith(PICKED_CHAIN.id);
    expect(container.querySelector('[role="listbox"]')).toBeNull();
    expect(container.textContent).toContain('Recent');
    expect(container.textContent).toContain(PICKED_CHAIN.name);
    expect(readRecentChains()).toEqual([PICKED_CHAIN.id]);
    expect(JSON.parse(window.localStorage.getItem(RECENT_CHAINS_KEY) ?? '[]')).toEqual([
      PICKED_CHAIN.id,
    ]);
  });

  it.skipIf(!templateAllowsChain('sol'))('keeps the most recent picks first, capped, without the current chain', () => {
    const onChange = vi.fn();
    renderSelect('btc', onChange);
    // Pick SOL, then ETH, then SOL again: SOL moves back to the front.
    for (const name of ['Solana SOL', 'Ethereum ETH', 'Solana SOL']) {
      openList();
      const option = options().find((candidate) => candidate.textContent === name);
      expect(option).not.toBeUndefined();
      act(() => {
        option!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
        (option as HTMLElement).click();
      });
    }
    expect(readRecentChains()).toEqual(['sol', 'eth']);
    // The current chain (BTC) never appears in its own Recent row, and
    // the row lists the picks newest first.
    const recentGroup = container.querySelector('[role="group"]');
    expect(recentGroup).not.toBeNull();
    expect([...(recentGroup as Element).querySelectorAll('button')].map((button) => button.textContent)).toEqual([
      'Solana',
      'Ethereum',
    ]);
    expect(MAX_RECENT_CHAINS).toBe(5);
  });

  it('picks a recent chain straight from the Recent row', () => {
    const onChange = vi.fn();
    window.localStorage.setItem(RECENT_CHAINS_KEY, JSON.stringify(['sol', 'eth']));
    renderSelect('btc', onChange);
    const recentSol = [...container.querySelectorAll('[role="group"] button')].find(
      (button) => button.textContent === 'Solana',
    );
    expect(recentSol).not.toBeUndefined();
    act(() => {
      (recentSol as HTMLButtonElement).click();
    });
    expect(onChange).toHaveBeenCalledWith('sol');
  });

  it('drops stale ids stored under the recent key', () => {
    window.localStorage.setItem(
      RECENT_CHAINS_KEY,
      JSON.stringify(['sol', 'not-a-chain', 42, 'eth']),
    );
    expect(readRecentChains()).toEqual(['sol', 'eth']);
  });

  it('keeps Send recents under the Send key, apart from watch-only recents', () => {
    // Redesign Lane 3 (Send): Send passes SEND_RECENT_CHAINS_KEY so
    // the chains a user sends on never mix with the chains they watch
    // — and a watch-only recent never surfaces on the Send step.
    window.localStorage.setItem(RECENT_CHAINS_KEY, JSON.stringify(['eth']));
    const onChange = vi.fn();
    act(() => {
      root.render(
        <ChainSearchSelect
          chains={CHAINS}
          value="btc"
          onChange={onChange}
          id="test-chain-search"
          recentKey={SEND_RECENT_CHAINS_KEY}
        />,
      );
    });
    // No Recent row from the watch-only key.
    expect(container.textContent).not.toContain('Recent');
    openList();
    const picked = options().find(
      (option) => option.textContent === PICKED_CHAIN.label,
    );
    expect(picked).not.toBeUndefined();
    act(() => {
      picked!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (picked as HTMLElement).click();
    });
    expect(onChange).toHaveBeenCalledWith(PICKED_CHAIN.id);
    expect(readRecentChains(SEND_RECENT_CHAINS_KEY)).toEqual([PICKED_CHAIN.id]);
    expect(readRecentChains()).toEqual(['eth']);
    expect(
      JSON.parse(
        window.localStorage.getItem(SEND_RECENT_CHAINS_KEY) ?? '[]',
      ),
    ).toEqual([PICKED_CHAIN.id]);
  });

  it.skipIf(!templateAllowsAllChains(CHAINS))('selects with ArrowDown and Enter, and closes with Escape', () => {
    const onChange = vi.fn();
    renderSelect('btc', onChange);
    openList();
    // Focus opens with the current chain active; one ArrowDown moves to
    // the next chain in group order — EVM first, then Solana, then
    // Bitcoin — so BTC is followed by LTC, not ETH.
    // (P1 Lane S1: the list is family-grouped now.)
    act(() => {
      input().dispatchEvent(
        new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }),
      );
    });
    act(() => {
      input().dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }),
      );
    });
    expect(onChange).toHaveBeenCalledWith('ltc');
    expect(container.querySelector('[role="listbox"]')).toBeNull();

    // Escape closes the open list without picking anything.
    openList();
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
    act(() => {
      input().dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
      );
    });
    expect(container.querySelector('[role="listbox"]')).toBeNull();
    expect(onChange).toHaveBeenCalledTimes(1);
  });

  it('Enter picks the first match when nothing is active (1B-F39)', () => {
    const onChange = vi.fn();
    act(() => {
      root.render(
        <ChainSearchSelect
          chains={['eth', 'arb'] as ChainId[]}
          value={'btc' as ChainId}
          onChange={onChange}
          id="test-chain-search"
        />,
      );
    });
    openList();
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
    // No arrow navigation: the active row is the current value
    // ('btc'), which is not among the offered chains, so nothing is
    // active — Enter must pick the first match, not nothing.
    act(() => {
      input().dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }),
      );
    });
    expect(onChange).toHaveBeenCalledWith('eth');
    expect(container.querySelector('[role="listbox"]')).toBeNull();
  });

  it.skipIf(!templateAllowsChain('sol'))('groups the list by chain family, Recent first', () => {
    window.localStorage.setItem(RECENT_CHAINS_KEY, JSON.stringify(['sol', 'eth']));
    renderSelect('btc');
    openList();
    const headings = [...container.querySelectorAll('[role="presentation"]')].map(
      (el) => el.textContent,
    );
    expect(headings).toEqual(['Recent', 'EVM', 'Bitcoin', 'Litecoin', 'Dogecoin', 'TRON', 'TON']);
    // The Recent group leads with the recent picks, newest first, and
    // a recent chain never repeats in its family group.
    const texts = [...container.querySelectorAll('[role="option"]')].map(
      (option) => option.textContent,
    );
    expect(texts[0]).toBe('Solana SOL');
    expect(texts[1]).toBe('Ethereum ETH');
    expect(texts.filter((text) => text === 'Solana SOL')).toHaveLength(1);
  });

  it('shows the real chain logo on every row', () => {
    renderSelect();
    openList();
    // Phase 11, Lane F: the row checked is the picked chain's — Solana
    // where the template offers it, Ethereum under the single-chain
    // template (a chain without a logo asset renders the fallback mark,
    // not an img, so the check stays on one known-logo row).
    const picked = options().find(
      (option) => option.textContent === PICKED_CHAIN.label,
    );
    expect(picked).not.toBeUndefined();
    const img = picked!.querySelector('img');
    expect(img).not.toBeNull();
    // Phase 11, Lane F: the picked row's mark — Solana's real chain
    // logo under the full wallet, Ethereum's TokenLogo fallback
    // (alt "ETH logo") under the single-chain template, where the
    // chain has no logo asset of its own.
    expect(img?.getAttribute('alt')).toBe(PICKED_CHAIN.alt);
  });

  it('records the last-used chain on every pick', () => {
    const onChange = vi.fn();
    renderSelect('btc', onChange);
    openList();
    const picked = options().find(
      (option) => option.textContent === PICKED_CHAIN.label,
    );
    expect(picked).not.toBeUndefined();
    act(() => {
      picked!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (picked as HTMLElement).click();
    });
    expect(onChange).toHaveBeenCalledWith(PICKED_CHAIN.id);
    expect(readLastUsedChain()).toBe(PICKED_CHAIN.id);
    expect(JSON.parse(window.localStorage.getItem(LAST_USED_CHAIN_KEY) ?? '[]')).toBe(
      PICKED_CHAIN.id,
    );
  });

  it('drops a stale last-used chain', () => {
    window.localStorage.setItem(LAST_USED_CHAIN_KEY, JSON.stringify('not-a-chain'));
    expect(readLastUsedChain()).toBeNull();
    window.localStorage.setItem(LAST_USED_CHAIN_KEY, JSON.stringify(['sol']));
    expect(readLastUsedChain()).toBeNull();
    recordLastUsedChain('eth');
    expect(readLastUsedChain()).toBe('eth');
    expect(readLastUsedChain(['btc', 'sol'])).toBeNull();
    expect(readLastUsedChain(['btc', 'eth'])).toBe('eth');
  });

  it('groups chains by family, EVM first', () => {
    expect(chainFamily('eth')).toBe('EVM');
    expect(chainFamily('sol')).toBe('Solana');
    expect(chainFamily('btc')).toBe('Bitcoin');
    // Owner decision 2026-12-15: Litecoin and Dogecoin are their own
    // families, never grouped under Bitcoin.
    expect(chainFamily('ltc')).toBe('Litecoin');
    expect(chainFamily('doge')).toBe('Dogecoin');
    expect(chainFamily('provenance')).toBe('Cosmos');
    expect(chainFamily('trx')).toBe('TRON');
    expect(chainFamily('ton')).toBe('TON');
    // §5.4: the Cosmos SDK chains are their own family — Cosmos Hub,
    // Osmosis, Injective, Celestia, dYdX, Axelar, Noble and Juno, and
    // Sei's Cosmos side. A chain that shares nothing with them
    // (Starknet) stays in Other, and Sei's EVM side stays EVM.
    expect(chainFamily('cosmos')).toBe('Cosmos');
    expect(chainFamily('osmosis')).toBe('Cosmos');
    expect(chainFamily('injective')).toBe('Cosmos');
    expect(chainFamily('celestia')).toBe('Cosmos');
    expect(chainFamily('dydx')).toBe('Cosmos');
    expect(chainFamily('axelar')).toBe('Cosmos');
    expect(chainFamily('noble')).toBe('Cosmos');
    expect(chainFamily('juno')).toBe('Cosmos');
    expect(chainFamily('seicosmos')).toBe('Cosmos');
    expect(chainFamily('sei')).toBe('EVM');
    expect(chainFamily('starknet')).toBe('Other');
    expect(chainFamily('cardano')).toBe('Other');
    expect(
      groupChainsByFamily(['ton', 'btc', 'eth', 'sol']).map((group) => group.heading),
    ).toEqual(['EVM', 'Solana', 'Bitcoin', 'TON']);
    expect(
      groupChainsByFamily(['starknet', 'cosmos', 'osmosis', 'eth']).map(
        (group) => group.heading,
      ),
    ).toEqual(['EVM', 'Cosmos', 'Other']);
  });

  it('offers an All chains row when allowAll', () => {
    const onChange = vi.fn();
    act(() => {
      root.render(
        <ChainSearchSelect
          chains={CHAINS}
          value="all"
          onChange={onChange}
          id="test-chain-search"
          allowAll
        />,
      );
    });
    expect(input().value).toBe('All chains');
    openList();
    const all = options().find((option) =>
      option.textContent?.startsWith('All chains'),
    );
    expect(all).not.toBeUndefined();
    act(() => {
      all!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (all as HTMLElement).click();
    });
    expect(onChange).toHaveBeenCalledWith('all');
  });

  it.skipIf(!templateAllowsChain('sol'))('shows a disabled chain with its reason and never picks it', () => {
    const onChange = vi.fn();
    act(() => {
      root.render(
        <ChainSearchSelect
          chains={CHAINS}
          value="btc"
          onChange={onChange}
          id="test-chain-search"
          isDisabled={(chain) => (chain === 'sol' ? 'No token standard' : null)}
        />,
      );
    });
    openList();
    const solana = options().find((option) =>
      option.textContent?.includes('Solana'),
    );
    expect(solana).not.toBeUndefined();
    expect(solana?.getAttribute('aria-disabled')).toBe('true');
    expect(solana?.textContent).toContain('No token standard');
    act(() => {
      solana!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (solana as HTMLElement).click();
    });
    expect(onChange).not.toHaveBeenCalled();
  });

  it('counts family tabs from the offered chains, omitting empty families', () => {
    expect(pickerFamilyTabs(CHAINS)).toEqual([
      { id: 'all', label: 'All', count: 22 },
      { id: 'evm', label: 'EVM', count: 16 },
      { id: 'solana', label: 'Solana', count: 1 },
      { id: 'bitcoin', label: 'Bitcoin', count: 1 },
      { id: 'litecoin', label: 'Litecoin', count: 1 },
      { id: 'dogecoin', label: 'Dogecoin', count: 1 },
      { id: 'tron', label: 'TRON', count: 1 },
      { id: 'ton', label: 'TON', count: 1 },
    ]);
    expect(pickerFamilyTabs(['eth', 'base'])).toEqual([
      { id: 'all', label: 'All', count: 2 },
      { id: 'evm', label: 'EVM', count: 2 },
    ]);
    // §5.4: Cosmos splits out of Other — two Cosmos chains and one
    // true Other (Starknet) tabulate separately.
    expect(
      pickerFamilyTabs(['cosmos', 'osmosis', 'starknet', 'eth']),
    ).toEqual([
      { id: 'all', label: 'All', count: 4 },
      { id: 'evm', label: 'EVM', count: 1 },
      { id: 'cosmos', label: 'Cosmos', count: 2 },
      { id: 'other', label: 'Other', count: 1 },
    ]);
  });

  it.skipIf(!templateAllowsAllChains(CHAINS))('shows family tabs with counts, All selected, when the list opens', () => {
    renderSelect();
    openList();
    const tablist = container.querySelector('[role="radiogroup"]');
    expect(tablist).not.toBeNull();
    expect(tablist?.getAttribute('aria-label')).toBe('Filter chains by family');
    const tabs = [...container.querySelectorAll('[role="radio"]')].map(
      (tab) => tab.textContent,
    );
    expect(tabs).toEqual([
      'All (22)',
      'EVM (16)',
      'Solana (1)',
      'Bitcoin (1)',
      'Litecoin (1)',
      'Dogecoin (1)',
      'TRON (1)',
      'TON (1)',
    ]);
    const selected = container.querySelector('[role="radio"][aria-checked="true"]');
    expect(selected?.textContent).toBe('All (22)');
    // Roving tabindex: only the selected tab is in the tab order.
    expect(
      [...container.querySelectorAll('[role="radio"]')].map((tab) =>
        tab.getAttribute('tabindex'),
      ),
    ).toEqual(['0', '-1', '-1', '-1', '-1', '-1', '-1', '-1']);
  });

  it.skipIf(!templateAllowsAllChains(CHAINS))('filters the list to one family on tab click, and back on All', () => {
    renderSelect();
    openList();
    const evmTab = [...container.querySelectorAll('[role="radio"]')].find(
      (tab) => tab.textContent === 'EVM (16)',
    );
    expect(evmTab).not.toBeUndefined();
    act(() => {
      evmTab!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (evmTab as HTMLButtonElement).click();
    });
    // Still open, EVM only — the EVM rows are the sub-chain selector.
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
    expect(options()).toHaveLength(16);
    expect(options().map((option) => option.textContent)).not.toContain('Solana SOL');
    expect(options().map((option) => option.textContent)).not.toContain('Bitcoin BTC');
    expect(options().map((option) => option.textContent)).toContain('Ethereum ETH');
    // The tab already names the family, so the group headings are gone.
    expect(container.querySelectorAll('[role="presentation"]')).toHaveLength(0);
    const allTab = [...container.querySelectorAll('[role="radio"]')].find(
      (tab) => tab.textContent === 'All (22)',
    );
    act(() => {
      allTab!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (allTab as HTMLButtonElement).click();
    });
    expect(options()).toHaveLength(CHAINS.length);
    expect(container.querySelectorAll('[role="presentation"]').length).toBeGreaterThan(0);
  });

  it.skipIf(!templateAllowsAllChains(['btc', 'ltc', 'doge']))('searches inside the active family, not the whole list', () => {
    renderSelect();
    openList();
    const bitcoinTab = [...container.querySelectorAll('[role="radio"]')].find(
      (tab) => tab.textContent === 'Bitcoin (1)',
    );
    act(() => {
      bitcoinTab!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (bitcoinTab as HTMLButtonElement).click();
    });
    // 'bit' matches Bitcoin and Arbitrum in the whole list — under the
    // Bitcoin tab only Bitcoin stays. (The row also carries the
    // 'Selected' marker: the fixture's current chain is Bitcoin.)
    setInputValue('bit');
    expect(options()).toHaveLength(1);
    expect(options()[0]?.textContent).toContain('Bitcoin BTC');
    expect(options().map((option) => option.textContent)).not.toContain(
      'Arbitrum One ETH',
    );
  });

  it.skipIf(!templateAllowsAllChains(CHAINS))('moves between family tabs with arrow keys', () => {
    renderSelect();
    openList();
    const allTab = container.querySelector(
      '[role="radio"][aria-checked="true"]',
    ) as HTMLButtonElement;
    act(() => {
      allTab.focus();
      allTab.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }),
      );
    });
    const evmTab = document.getElementById('test-chain-search-family-evm-radio');
    expect(document.activeElement).toBe(evmTab);
    expect(evmTab?.getAttribute('aria-checked')).toBe('true');
    expect(options()).toHaveLength(16);
    act(() => {
      evmTab!.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Home', bubbles: true }),
      );
    });
    expect(document.activeElement?.getAttribute('aria-checked')).toBe('true');
    expect(document.activeElement?.textContent).toBe('All (22)');
    expect(options()).toHaveLength(CHAINS.length);
  });

  it('hides the tab row when the offered chains span one family', () => {
    const onChange = vi.fn();
    act(() => {
      root.render(
        <ChainSearchSelect
          chains={['eth', 'base']}
          value="eth"
          onChange={onChange}
          id="test-chain-search"
        />,
      );
    });
    openList();
    expect(container.querySelector('[role="radiogroup"]')).toBeNull();
    // Phase 11, Lane F: the row count is the template's share of the
    // two offered chains — both in-repo, only Ethereum under minimal.
    expect(options()).toHaveLength(templateExpectedChains(['eth', 'base']).length);
  });
});
