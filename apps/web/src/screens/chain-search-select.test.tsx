// @vitest-environment jsdom

import { act } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  ChainSearchSelect,
  filterChains,
  LAST_USED_CHAIN_KEY,
  MAX_RECENT_CHAINS,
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

  it('shows no family tabs or family headings — one combined list (owner order 2026-12-15)', () => {
    renderSelect();
    openList();
    expect(container.querySelector('[role="radiogroup"]')).toBeNull();
    expect(container.querySelectorAll('[role="radio"]')).toHaveLength(0);
    expect(container.querySelectorAll('[role="presentation"]')).toHaveLength(0);
    expect(options().length).toBeGreaterThan(0);
  });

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
    // Focus opens with the current chain active; one ArrowDown moves
    // to the next chain in the combined alphabetical list — Bitcoin
    // is followed by BNB Smart Chain (owner order 2026-12-15: no
    // family grouping).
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
    expect(onChange).toHaveBeenCalledWith('bsc');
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

  it('IME composition keys do not pick or close, and the listbox is not a tab stop (iter71)', () => {
    const onChange = vi.fn();
    renderSelect('btc', onChange);
    openList();
    const listbox = container.querySelector('[role="listbox"]');
    expect(listbox).not.toBeNull();
    expect((listbox as HTMLElement).tabIndex).toBe(-1);
    act(() => {
      input().dispatchEvent(
        new KeyboardEvent('keydown', {
          key: 'Enter',
          bubbles: true,
          isComposing: true,
        }),
      );
    });
    expect(onChange).not.toHaveBeenCalled();
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
    act(() => {
      input().dispatchEvent(
        new KeyboardEvent('keydown', {
          key: 'Escape',
          bubbles: true,
          isComposing: true,
        }),
      );
    });
    expect(container.querySelector('[role="listbox"]')).not.toBeNull();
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
    expect(onChange).toHaveBeenCalledWith('arb');
    expect(container.querySelector('[role="listbox"]')).toBeNull();
  });

  it.skipIf(!templateAllowsChain('sol'))('lists every chain once, alphabetical, no family sections', () => {
    window.localStorage.setItem(RECENT_CHAINS_KEY, JSON.stringify(['sol', 'eth']));
    renderSelect('btc');
    openList();
    expect(container.querySelectorAll('[role="presentation"]')).toHaveLength(0);
    const texts = [...container.querySelectorAll('[role="option"]')].map(
      (option) => option.textContent ?? '',
    );
    // Recent picks stay in the combined list exactly once (the Recent
    // chips below the field are the one-tap path).
    expect(texts.filter((text) => text.startsWith('Solana SOL'))).toHaveLength(1);
    expect(texts.filter((text) => text.startsWith('Ethereum ETH'))).toHaveLength(1);
    const names = texts.map((text) => text.replace(/ Selected$/, ''));
    const sorted = [...names].sort((a, b) => a.localeCompare(b));
    expect(names).toEqual(sorted);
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

  it.skipIf(!templateAllowsAllChains(['btc', 'ltc', 'doge']))('search filters the whole combined list', () => {
    renderSelect();
    openList();
    // 'bit' matches Bitcoin and Arbitrum One in the one list — no
    // family tab narrows it first (owner order 2026-12-15).
    setInputValue('bit');
    const texts = options().map((option) => option.textContent ?? '');
    expect(texts.some((text) => text.includes('Bitcoin BTC'))).toBe(true);
    expect(texts.some((text) => text.includes('Arbitrum One'))).toBe(true);
  });
});

describe('readRecentChains bounds (iter42)', () => {
  it('dedupes and caps a crafted stored list at MAX_RECENT_CHAINS', () => {
    localStorage.setItem(
      RECENT_CHAINS_KEY,
      JSON.stringify([
        'eth', 'eth', 'sol', 'btc', 'base', 'arb', 'op', 'matic', 'eth',
      ]),
    );
    const recent = readRecentChains();
    expect(recent).toHaveLength(MAX_RECENT_CHAINS);
    expect(recent).toEqual(['eth', 'sol', 'btc', 'base', 'arb']);
    localStorage.removeItem(RECENT_CHAINS_KEY);
  });
});

describe('recent chain raw bounds (iter47)', () => {
  it('refuses an oversized stored list without walking it', () => {
    localStorage.setItem(
      RECENT_CHAINS_KEY,
      JSON.stringify(Array.from({ length: 5000 }, () => 'nope')),
    );
    expect(readRecentChains()).toEqual([]);
    localStorage.removeItem(RECENT_CHAINS_KEY);
  });
});
