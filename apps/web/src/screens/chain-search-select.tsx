// Chain search select (UI/UX Round 2, item 3; P1 Lane S1: the ONE shared
// searchable chain picker).
//
// The watch-only Import screen used to show all 22 chains as one
// horizontal row of pills with no wrapping: on a phone the row slid
// sideways and the later chains (MANTLE, SCROLL, …) were cut off past
// the edge. This replaces the row with a search bar: click (or focus)
// it and the full chain list opens; typing filters it by name, symbol
// or chain id. Every chain the user picks is kept in a "Recent" row
// right below the search bar, so the chains they actually use stay one
// tap away. Recents are chain ids only — no keys, no addresses — stored
// in localStorage under RECENT_CHAINS_KEY.
//
// P1 (Lane S1): this is now the single shared picker every chain choice
// in the wallet goes through — Send, Track, Add Token, Add Chain, the
// Transactions filter, Import, Address book, Networks, and (wired by
// Lane S4) Swap and Receive. One component, one behaviour:
// - search box (name, symbol or chain id);
// - one combined alphabetical list (owner order 2026-12-15: no
//   family tabs or family sections anywhere — Send, Receive, Swap
//   and every other picker show the same single list, search
//   filters the whole of it);
// - logo + name + chain on every row (ChainLogo, the real chain mark);
// - the last-used chain is recorded on every pick (LAST_USED_CHAIN_KEY)
//   so the flows can pre-select it and the common case needs no chain
//   step at all.
//
// Accessibility follows the WAI-ARIA APG select-only combobox pattern:
// the input carries role="combobox" with aria-expanded, aria-controls
// and aria-activedescendant; the list is role="listbox" with
// role="option" rows. Arrow keys move, Enter picks, Escape closes.
import { useEffect, useMemo, useRef, useState, type FocusEvent, type KeyboardEvent } from 'react';
import type { ChainId } from '../engine/boundary';
import { chainConfig, filterChains, SUPPORTED_CHAINS } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { BawaIcon } from '../ui/components/icons';
import { isComposingKey } from '../ui/components/keyboard';
import { ChainLogo } from './token-logo';

/** Re-exported from wallet/chains (Lane 5) so existing importers keep working. */
export { filterChains };

/** localStorage key for the recently picked watch-only chains. */
export const RECENT_CHAINS_KEY = 'bawa:watch-only-recent-chains';
/** localStorage key for the recently picked Send chains. Kept apart
    from the watch-only recents: the chains a user sends on are not
    the chains they watch, and mixing the two lists would surface
    watch-only chains on the Send step (and vice versa). */
export const SEND_RECENT_CHAINS_KEY = 'bawa:send-recent-chains';
/** localStorage key for the recently picked Swap chains. Kept apart
    from the send/watch-only recents (same reason as above). */
export const SWAP_RECENT_CHAINS_KEY = 'bawa:swap-recent-chains';
/** localStorage key for the recently picked Refuel chains. Kept apart
    from the swap recents (S14): the refuel pickers used to share the
    swap key, so a refuel pick surfaced in the swap picker's Recent row
    — and, through the shared last-used chain below, moved the Swap
    screen's own default pair. Refuel picks are gas top-ups, not swaps. */
export const REFUEL_RECENT_CHAINS_KEY = 'bawa:refuel-recent-chains';
/** localStorage key for the recently picked Receive chains. Kept apart
    from the send/swap/watch-only recents (same reason as above). */
export const RECEIVE_RECENT_CHAINS_KEY = 'bawa:receive-recent-chains';
/** How many picked chains the Recent row keeps. */
export const MAX_RECENT_CHAINS = 5;
/** localStorage key for the last chain picked anywhere (P1 Lane S1):
    one shared last-used chain across Send, Receive, Swap, Track, Add
    Token and Add Chain, so the common case needs no chain step — the
    flows pre-select it on entry. A single chain id only: no keys, no
    addresses, never a balance or a secret. */
export const LAST_USED_CHAIN_KEY = 'bawa:last-used-chain';

const VALID_CHAIN_IDS = new Set<ChainId>(SUPPORTED_CHAINS);

/** The stored recents, newest first, with stale ids dropped. */
export function readRecentChains(key: string = RECENT_CHAINS_KEY): ChainId[] {
  try {
    const raw = globalThis.localStorage?.getItem(key);
    // Iter47: a crafted list was parsed and walked whole in
    // every picker although writes cap at MAX_RECENT_CHAINS.
    if (!raw || raw.length > 4_096) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    // Iter42: the write path caps at MAX_RECENT_CHAINS,
    // but the read path returned every stored valid id,
    // so a crafted stored list rendered an unbounded
    // Recent row in every chain picker. Dedupe and cap
    // on read, newest first as stored.
    const seen = new Set<ChainId>();
    const recent: ChainId[] = [];
    for (const entry of parsed.slice(0, 1_000)) {
      if (
        typeof entry !== 'string' ||
        !VALID_CHAIN_IDS.has(entry as ChainId) ||
        seen.has(entry as ChainId)
      ) {
        continue;
      }
      seen.add(entry as ChainId);
      recent.push(entry as ChainId);
      if (recent.length >= MAX_RECENT_CHAINS) break;
    }
    return recent;
  } catch {
    return [];
  }
}

function storeRecentChains(recent: ChainId[], key: string = RECENT_CHAINS_KEY): void {
  try {
    globalThis.localStorage?.setItem(key, JSON.stringify(recent));
  } catch {
    // Recent picks are a convenience, never load-bearing: a full or
    // unavailable store must not break the picker.
  }
}

/** The last chain picked anywhere, or null when none was recorded, the
    stored value is stale, or it is outside `chains` when given. */
export function readLastUsedChain(chains?: readonly ChainId[]): ChainId | null {
  try {
    const raw = globalThis.localStorage?.getItem(LAST_USED_CHAIN_KEY);
    if (!raw || raw.length > 64) return null;
    const parsed: unknown = JSON.parse(raw);
    if (typeof parsed !== 'string' || !VALID_CHAIN_IDS.has(parsed as ChainId)) {
      return null;
    }
    const chain = parsed as ChainId;
    if (chains !== undefined && !chains.includes(chain)) return null;
    return chain;
  } catch {
    return null;
  }
}

/** Record a chain as the last-used one. A convenience, never
    load-bearing: a full or unavailable store must not break the
    picker or the caller. */
export function recordLastUsedChain(chain: ChainId): void {
  try {
    globalThis.localStorage?.setItem(LAST_USED_CHAIN_KEY, JSON.stringify(chain));
  } catch {
    // Last-used is a convenience, never load-bearing.
  }
}

/** A picker value: one chain, or 'all' for the Transactions filter
    (the only call site that filters rather than picks). */
type ChainPickerValue = ChainId | 'all';

export function ChainSearchSelect<T extends ChainPickerValue = ChainId>({
  chains,
  value,
  onChange,
  id = 'chain-search',
  disabled = false,
  recentKey = RECENT_CHAINS_KEY,
  allowAll = false,
  isDisabled,
  recordLastUsed = true,
  ariaLabel = 'Search chains',
  placeholder = 'Search chains…',
  hideLabel = false,
  inlineDropdown = false,
  noMatchNote,
}: {
  /** Every chain the picker may offer, in display order. */
  chains: readonly ChainId[];
  /** The currently selected chain (or 'all' when allowAll). */
  value: T;
  onChange: (chain: T) => void;
  id?: string;
  disabled?: boolean;
  /** localStorage key for this picker's Recent row. The watch-only
      default stays for the watch-only caller; Send passes
      SEND_RECENT_CHAINS_KEY so the two lists never mix. */
  recentKey?: string;
  /** When true, an "All chains" row leads the list and the value may
      be 'all'. Only the Transactions filter uses this. */
  allowAll?: boolean;
  /** When set, a chain that returns a reason renders disabled with
      the reason shown, and cannot be picked (Add Token: chains with
      no token standard). */
  isDisabled?: (chain: ChainId) => string | null;
  /** Record the pick as the shared last-used chain (default true).
      False for pickers whose choice must not re-aim the next screen
      — the Swap screen's Refuel pickers (S14): picking a refuel
      chain used to rewrite `bawa:last-used-chain`, so the Swap
      screen's own From default moved with no Swap action at all. */
  recordLastUsed?: boolean;
  /** Accessible name for the search combobox. The Networks screen
      renders two "Search chains" controls (the main search and the
      RPC manager's picker), so the RPC one takes its own name. */
  ariaLabel?: string;
  /** Visible placeholder; the accessible name stays ariaLabel. */
  placeholder?: string;
  /** Hide the visible "Chain" label (label-beside-value diet);
      the combobox keeps its ariaLabel. */
  hideLabel?: boolean;
  /** Render the dropdown in-flow instead of absolutely positioned.
      Inside a scrolling dialog (Swap token picker) an absolute
      sheet is clipped by the dialog and adds a second scrollbar
      beside the list's own; in-flow, the dialog is the only
      scroller. */
  inlineDropdown?: boolean;
  /** Launch-loop-again iter12: why a chain may be absent from this
      picker's list (Activity history filter), shown on no match. */
  noMatchNote?: string;
}) {
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState(false);
  // Lane A (mobile overflow, 2026-11-28): the Add Token dialog now
  // scrolls itself (max-h + overflow-y-auto), so a dropdown opened
  // near its bottom edge sits below the fold until the user scrolls.
  // Bring the open dropdown into view instead — block: 'nearest'
  // is a no-op when it already fits (every full-page use), and only
  // scrolls the nearest scrollable ancestor when it must.
  const dropdownRef = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!open) return;
    const el = dropdownRef.current;
    // Guard: jsdom (vitest) and older engines do not implement
    // scrollIntoView — an unguarded call crashes every screen that
    // mounts the picker (2026-11-28: 115 tests failed on it).
    if (el && typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'nearest' });
  }, [open]);
  // F4 (I-32): the open dropdown used to sit over the form until the
  // input blurred — and a pointer click on it never blurs the input —
  // so Look up stayed covered. A pointerdown outside the dropdown
  // closes it (pointerdown fires before click, so the tap underneath
  // still lands on its target; a tap on the input itself reopens it
  // through onFocus, so typing is unaffected).
  useEffect(() => {
    if (!open) return;
    const onPointerDown = (event: PointerEvent) => {
      if (dropdownRef.current?.contains(event.target as Node)) return;
      setOpen(false);
    };
    document.addEventListener('pointerdown', onPointerDown);
    return () => document.removeEventListener('pointerdown', onPointerDown);
  }, [open]);
  const [activeId, setActiveId] = useState<ChainPickerValue | null>(null);
  const [recent, setRecent] = useState<ChainId[]>(() => readRecentChains(recentKey));
  const listboxId = `${id}-listbox`;
  // Phase 8: the picker offers only chains this build's template
  // allows. Unrestricted builds (the full wallet) get the input back
  // unchanged, so every existing call site behaves exactly as before;
  // a narrowed template (e.g. the minimal starter) can no longer offer
  // a chain it was generated without. The same rule is applied at the
  // call sites that also use the list for non-picker purposes (token
  // lists, the Networks toggles); this is the choke point for the
  // picker itself.
  const offered = useMemo(() => filterAllowedChains(chains), [chains]);
  const filtered = useMemo(() => filterChains(offered, query), [offered, query]);
  // One combined list, alphabetical by display name — the same order
  // as the Networks screen. No family tabs, no family headings
  // (owner order 2026-12-15).
  const sortedChains = useMemo(
    () =>
      [...filtered].sort((a, b) =>
        chainConfig(a).displayName.localeCompare(chainConfig(b).displayName, 'en-GB'),
      ),
    [filtered],
  );
  // Closed, the field shows the selected chain's name, so the current
  // choice is always visible. Open, it shows what the user typed.
  const inputValue = open
    ? query
    : value === 'all'
      ? 'All chains'
      : chainConfig(value as ChainId).displayName;
  // The current chain is already the selection; the Recent row only
  // needs the other chains the user picked before.
  const recentVisible = recent.filter((chain) => chain !== value);
  // What the keyboard can land on: the All row first when present,
  // then the combined list in order. Disabled chains are shown,
  // never landed on.
  const navigable: ChainPickerValue[] = [];
  if (allowAll) navigable.push('all');
  for (const chain of sortedChains) {
    if (isDisabled?.(chain) == null) navigable.push(chain);
  }

  function select(chain: ChainId): void {
    if (disabled) return;
    if (isDisabled?.(chain) != null) return;
    onChange(chain as T);
    if (recordLastUsed) recordLastUsedChain(chain);
    const next = [chain, ...recent.filter((entry) => entry !== chain)].slice(
      0,
      MAX_RECENT_CHAINS,
    );
    setRecent(next);
    storeRecentChains(next, recentKey);
    setQuery('');
    setOpen(false);
    setActiveId(null);
  }

  function selectAll(): void {
    if (disabled || !allowAll) return;
    onChange('all' as T);
    setQuery('');
    setOpen(false);
    setActiveId(null);
  }

  function openList(): void {
    if (disabled) return;
    setQuery('');
    setOpen(true);
    setActiveId(value);
  }

  // The first row the keyboard lands on for a fresh filter: the All
  // row when present, else the first pickable chain in list order.
  function firstPickable(nextFiltered: ChainId[]): ChainPickerValue | null {
    if (allowAll) return 'all';
    const ordered = [...nextFiltered].sort((a, b) =>
      chainConfig(a).displayName.localeCompare(chainConfig(b).displayName, 'en-GB'),
    );
    return ordered.find((chain) => isDisabled?.(chain) == null) ?? null;
  }

  function closeList(): void {
    setQuery('');
    setOpen(false);
    setActiveId(null);
  }

  // Focus leaving the whole picker (input, list or Recent row) closes
  // the list. Focus moving between the picker's own parts keeps it open.
  function handleBlur(event: FocusEvent<HTMLDivElement>): void {
    const next = event.relatedTarget as Node | null;
    if (next !== null && event.currentTarget.contains(next)) return;
    closeList();
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>): void {
    // Iter71: Enter/Escape/arrows during IME composition belong
    // to the composition, not the picker.
    if (isComposingKey(event)) return;
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!open) {
        openList();
        return;
      }
      if (navigable.length === 0) return;
      const at = activeId === null ? -1 : navigable.indexOf(activeId);
      const step = event.key === 'ArrowDown' ? 1 : -1;
      const next = (at + step + navigable.length) % navigable.length;
      setActiveId(navigable[next] ?? null);
      return;
    }
    if (event.key === 'Enter') {
      // Open: Enter picks, it must not submit the surrounding form.
      // Closed: Enter falls through and submits, as before.
      if (!open) return;
      event.preventDefault();
      // 1B-F39: with nothing active (or a stale active row that is
      // no longer navigable), Enter picks the first match — the old
      // code only auto-picked when exactly one row remained, so
      // Enter did nothing on a multi-match list.
      const pick =
        activeId !== null && navigable.includes(activeId)
          ? activeId
          : navigable[0] ?? null;
      if (pick === null) return;
      if (pick === 'all') selectAll();
      else select(pick);
      return;
    }
    if (event.key === 'Escape') {
      if (!open) return;
      event.preventDefault();
      closeList();
    }
  }

  return (
    <div className="space-y-2" onBlur={handleBlur}>
      <Label htmlFor={id} className={hideLabel ? 'sr-only' : undefined}>Chain</Label>
      <div className="relative">
        <Input
          id={id}
          type="text"
          role="combobox"
          aria-expanded={open}
          aria-controls={listboxId}
          aria-activedescendant={
            open && activeId !== null ? `${id}-option-${activeId}` : undefined
          }
          aria-autocomplete="list"
          aria-label={ariaLabel}
          value={inputValue}
          onChange={(event) => {
            const nextQuery = event.target.value;
            setQuery(nextQuery);
            setOpen(true);
            setActiveId(firstPickable(filterChains(offered, nextQuery)));
          }}
          onFocus={openList}
          // After a pick the field keeps focus, so a later click would
          // fire no focus event: reopen the list on click too. Clicking
          // while it is already open leaves the typed query alone.
          onClick={() => {
            if (!open) openList();
          }}
          onKeyDown={handleKeyDown}
          autoComplete="off"
          autoCapitalize="none"
          spellCheck={false}
          placeholder={placeholder}
          disabled={disabled}
        />
        <span
          aria-hidden="true"
          className="pointer-events-none absolute right-4 top-1/2 -translate-y-1/2 text-ink"
        >
          <BawaIcon
            name="chevron-down"
            className={`size-4 transition-transform ${open ? 'rotate-180' : ''}`}
          />
        </span>
        {open && (
          <div
            ref={dropdownRef}
            className={
              inlineDropdown
                ? 'mt-1 border border-ink bg-paper'
                : 'absolute left-0 right-0 top-full z-10 mt-1 border border-ink bg-paper shadow-lg'
            }
          >
            <ul
              id={listboxId}
              role="listbox"
              aria-label="Chains"
              // Iter71: a scrollable listbox becomes a tab stop in
              // Chromium/Firefox, but arrows there only scroll and
              // Enter cannot select. Selection stays in the
              // combobox input, whose arrows scroll the active row.
              tabIndex={-1}
              // Square corners on purpose: the list floats over the form
              // below it, and any radius lets the fields beneath show
              // through the corners (the wobbly radius left the xpub
              // label's "A" visible; rounded-xl still let the coral Add
              // button peek through the bottom corner). A dropdown that
              // overlaps form content has to be opaque to its edges.
              className={
                inlineDropdown
                  ? 'rounded-none'
                  : 'max-h-64 overflow-y-auto overflow-x-hidden overscroll-contain rounded-none'
              }
            >
            {allowAll && (
              <li
                key="all"
                id={`${id}-option-all`}
                role="option"
                aria-selected={value === 'all'}
                onMouseDown={(event) => {
                  // Keep focus in the search field: without this the
                  // input blurs and the list closes before click.
                  event.preventDefault();
                }}
                onClick={() => selectAll()}
                className={`flex w-full cursor-pointer items-center gap-3 px-4 py-3 text-base ${
                  // S4: the keyboard-active row is sun, not muted —
                  // --muted IS paper, so the old bg-muted highlight
                  // was invisible and keyboard navigation had no
                  // visible position at all.
                  activeId === 'all' ? 'bg-sun' : ''
                } ${value === 'all' ? 'font-semibold' : ''}`}
              >
                <span data-chain-option-name className="min-w-0 flex-1 truncate">
                  All chains
                </span>
                {value === 'all' && (
                  <span className="shrink-0 text-sm text-muted-foreground">
                    Selected
                  </span>
                )}
              </li>
            )}
            {sortedChains.map((chain) => {

                  const config = chainConfig(chain);
                  const isSelected = chain === value;
                  const isActive = chain === activeId;
                  const disabledReason = isDisabled?.(chain) ?? null;
                  return (
                    <li
                      key={chain}
                      id={`${id}-option-${chain}`}
                      role="option"
                      aria-selected={isSelected}
                      aria-disabled={disabledReason !== null ? true : undefined}
                      onMouseDown={(event) => {
                        // Keep focus in the search field: without this the
                        // input blurs and the list closes before click.
                        event.preventDefault();
                      }}
                      onClick={() => select(chain)}
                      className={`flex w-full cursor-pointer items-center gap-3 px-4 py-3 text-base ${
                        isActive ? 'bg-sun' : ''
                      } ${isSelected ? 'font-semibold' : ''} ${
                        disabledReason !== null
                          ? 'cursor-not-allowed opacity-40'
                          : ''
                      }`}
                    >
                      <ChainLogo chain={chain} size={32} />
                      <span
                        data-chain-option-name
                        className="min-w-0 flex-1 truncate"
                      >
                        {config.displayName}{' '}
                        <span className="text-muted-foreground">
                          {config.symbol}
                        </span>
                      </span>
                      {disabledReason !== null ? (
                        <span className="shrink-0 text-sm text-muted-foreground">
                          {disabledReason}
                        </span>
                      ) : isSelected ? (
                        <span className="shrink-0 text-sm text-muted-foreground">
                          Selected
                        </span>
                      ) : null}
                    </li>
                  );
            })}
            {sortedChains.length === 0 && (
              <li className="px-4 py-3 text-sm text-muted-foreground">
                {`No chains match “${query.trim()}”.`}
                {noMatchNote !== undefined ? ' ' + noMatchNote : ''}
              </li>
            )}
            </ul>
          </div>
        )}
      </div>
      {recentVisible.length > 0 && (
        <div className="space-y-1">
          <p
            id={`${id}-recent-label`}
            className="text-sm font-medium text-muted-foreground"
          >
            Recent
          </p>
          <div
            className="flex flex-wrap gap-2"
            role="group"
            aria-labelledby={`${id}-recent-label`}
          >
            {recentVisible.map((chain) => (
              <button
                key={chain}
                type="button"
                disabled={disabled}
                onClick={() => select(chain)}
                // S4: the pills are flat 8px controls in ink, not
                // pill-shaped grey chips — radius discipline (no
                // pill-everything) and the 12px grey text read washed
                // out next to the search field. Hover is the sun
                // fill; focus is the global 2px ink outline (the old
                // coral ring was 2.77:1, below the 3:1 bar).
                className="h-11 rounded-flat-sm border border-border bg-card px-3 text-sm font-semibold text-ink hover:bg-sun"
              >
                {chainConfig(chain).displayName}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
