// network-selection.tsx — NetworkSelectionScreen: the Networks screen.
//
// Which of the 95 chains are enabled (22 of 95 by default), with
// search, filter chips and per-chain toggles, plus the devnet toggle.
// Toggling a chain re-derives that chain's addresses and re-runs its
// balance/history checks; disabling a chain hides it everywhere
// (Add Token re-enables a disabled chain).

import { useEffect, useMemo, useRef, useState } from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '../ui/components/card';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { Switch } from '../ui/components/switch';
import {
  ChainSearchSelect,
  CHAIN_FAMILY_LABELS,
  CHAIN_FAMILY_ORDER,
  chainFamilyId,
  filterChains,
  type ChainFamily,
} from './chain-search-select';
import { ChainLogo } from './token-logo';
import { useWallet } from '../state/wallet-context';
import {
  CHAINS,
  SUPPORTED_CHAINS,
  addCustomRpcEndpoint,
  availableFor,
  isCustomRpcOriginUsable,
  makePrimaryEndpoint,
  promoteBackupEndpoint,
  promoteBackupEndpointsAll,
  removeRpcEndpoint,
  resetAllRpcEndpoints,
  resolveRpcEndpoints,
  rpcEndpointHost,
  RPC_MANAGED_CHAINS,
  SUGGESTED_CUSTOM_RPCS,
  validateRpcEndpoint,
} from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { DEFAULT_ENABLED_CHAINS } from '../wallet/tokens';
import type { ChainId } from '../engine/boundary';
import { probeRpcEndpoint, type RpcProbeResult } from '../wallet/rpc-probe';
import { loadCachedPrices, type PriceSource } from '../wallet/prices';
import { DevnetSetting } from './devnet-setting';

// P1 item 7 (F36 / M5): chain families for the tabs — the mined
// two-level pattern (family tabs filter the list; they don't switch a
// provider connection). EVM is every chain with an EVM chain id;
// Bitcoin is the UTXO Bitcoin family (Bitcoin, Litecoin, Dogecoin);
// Solana, TON and TRON are single chains; everything else is Other.
// Counts come from the registry, never hard-coded. The family
// mapping and order live in chain-search-select (T1-8) — one shared
// implementation for the picker and this screen.
const FAMILY_TABS: readonly { id: 'all' | ChainFamily; label: string }[] = [
  { id: 'all', label: 'All' },
  ...CHAIN_FAMILY_ORDER.map((id) => ({ id, label: CHAIN_FAMILY_LABELS[id] })),
];

// Lane G6 (F1): the family strip is a horizontal scroller at phone
// widths (624px of radios in a 290px window at 390px). Selecting a
// radio must bring it fully into view — the browser's focus scroll
// left the newly-checked radio mostly off-screen after ArrowRight
// (Bitcoin: only ~28px visible; Other: ~22px). `inline: 'nearest'`
// scrolls the minimum needed and is a no-op when the radio is
// already fully visible (e.g. desktop, where all seven fit).
// Guarded: jsdom has no scrollIntoView.
function scrollFamilyRadioIntoView(familyId: 'all' | ChainFamily): void {
  const el = document.getElementById(`networks-family-${familyId}-radio`);
  if (el && typeof el.scrollIntoView === 'function') {
    el.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }
}

// One chain row in the Mainnet list: logo + name + toggle only. The
// ticker, slug, ACTIVE/DISABLED pill, Enable/Disable + View buttons
// and the "Last balance from <host>" line are gone (F36) — the toggle
// is the state, and the switch is the control. Tapping anywhere on
// the row toggles, except on the switch itself: the switch's own
// onCheckedChange does that click, and the row skips clicks that
// started on it, so a switch click toggles exactly once. (A capture
// stopPropagation on the switch does NOT work here: React's capture
// stop blocks the switch's own bubble-phase handler too, so its
// onCheckedChange never fires.)
function NetworkChainRow({
  chain,
  isEnabled,
  onToggle,
}: {
  chain: ChainId;
  isEnabled: boolean;
  onToggle: (chain: ChainId, enabled: boolean) => void;
}) {
  const config = CHAINS[chain];
  return (
    <li
      onClick={(event) => {
        if (
          (event.target as HTMLElement).closest('[role="switch"]') !== null
        ) {
          return;
        }
        onToggle(chain, !isEnabled);
      }}
      className="flex cursor-pointer items-center justify-between gap-3 rounded-flat border border-border bg-card px-3 py-2 max-desktop:py-1"
    >
      <span className="flex min-w-0 items-center gap-3">
        <ChainLogo chain={chain} size={32} />
        <span className="min-w-0 truncate font-semibold">
          {config.displayName}
        </span>
      </span>
      <Switch
        checked={isEnabled}
        onCheckedChange={(enabled) => onToggle(chain, enabled)}
        aria-label={config.displayName}
      />
    </li>
  );
}

// The /networks screen reads the 95-chain registry directly and lets
// the owner enable or disable each chain (token-discovery programme).
// A disabled chain's rows are hidden from /assets and the dashboard;
// its derived addresses stay in the vault, so re-enabling restores
// them without any re-derivation. Nothing is deleted here.
//
// Lane 6 redesign: the list was one flat 95-row run of tall cards
// with the devnet switch, the RPC manager and prices buried below it.
// Now the mode switch (devnet) is first, the list is searchable and
// grouped by chain family (P1 item 7, M5), and the RPC manager and
// Prices live behind disclosures. The order on this screen is: mode,
// chains, RPC, prices.
export function NetworkSelectionScreen() {
  const { enabledChains, setChainEnabled, devnetEnabled } = useWallet();
  const enabled = new Set(enabledChains ?? SUPPORTED_CHAINS);
  const [query, setQuery] = useState('');
  const [family, setFamily] = useState<'all' | ChainFamily>('all');
  const needle = query.trim();
  // One alphabetical list per family, computed from the registry; the
  // search filters inside the active family (the same name/symbol/id
  // filter Receive's chain picker uses).
  // Phase 8: the toggle list is this build's template allowlist, not
  // the whole registry — a narrowed template must not offer a toggle
  // that would widen it again. Unrestricted builds get all 95 back.
  const familyLists = useMemo(() => {
    const sorted = filterAllowedChains(
      [...SUPPORTED_CHAINS].sort((a, b) =>
        CHAINS[a].displayName.localeCompare(CHAINS[b].displayName, 'en-GB'),
      ),
    );
    const lists: Record<ChainFamily, ChainId[]> = {
      evm: [],
      solana: [],
      bitcoin: [],
      tron: [],
      ton: [],
      // U1 (§5.4): the Cosmos family — the 9 Cosmos SDK chains land
      // here instead of Other, via the shared chainFamilyId helper.
      cosmos: [],
      other: [],
    };
    for (const chain of sorted) lists[chainFamilyId(chain)].push(chain);
    return { all: sorted, ...lists };
  }, []);
  const familyChains = familyLists[family];
  const visible =
    needle === '' ? familyChains : filterChains(familyChains, needle);
  // Reverify fix (Networks density): the flat list put 105+ visible
  // toggle buttons on this screen — every other screen is at most
  // 18. The primary list is now the chains that matter first: the
  // ones enabled plus the ones on by default (22 on a fresh wallet).
  // The rest sit behind one "More chains" disclosure — the same
  // native <details> pattern the RPC and Prices cards below use, so
  // every toggle stays in the DOM and reachable. Searching is an
  // explicit look for a chain, so search results are never folded
  // away; the family filter partitions the same way within itself.
  const defaultChains = useMemo(
    () => new Set<ChainId>(DEFAULT_ENABLED_CHAINS),
    [],
  );
  const isPrimary = (chain: ChainId) =>
    enabled.has(chain) || defaultChains.has(chain);
  const primaryChains =
    needle === '' ? visible.filter(isPrimary) : visible;
  const moreChains =
    needle === '' ? visible.filter((chain) => !isPrimary(chain)) : [];
  const rowFor = (chain: ChainId) => (
    <NetworkChainRow
      key={chain}
      chain={chain}
      isEnabled={enabled.has(chain)}
      onToggle={setChainEnabled}
    />
  );

  return (
    // Deep Audit 5 (F3, E-N4): the Aptos toggle sat at scroll 0 with
    // its centre under the bottom nav, and the chrome treatment alone
    // does not move mid-list rows — a row's position is set by the
    // rows above it. So the list compacts on mobile: the section and
    // card gaps tighten and each row loses 8 px of vertical padding
    // (the 44 px Switch still fits; the row stays a ~52 px target).
    // That moves Aptos ~64 px up, clear of the nav.
    <section className="space-y-6 max-desktop:space-y-4" aria-labelledby="networks-heading">
      <header className="space-y-2">
        <h1 id="networks-heading" className="font-bold">
          Networks
        </h1>
        <p className="text-sm text-muted-foreground">
          {devnetEnabled
            // C-20: a mode is switched off, not removed — same
            // wording as the devnet card.
            ? "Devnet on — 56 test networks with live balances and receive. Sending works on BTC, ETH (Sepolia), TRON (Nile) and TON testnet only. Switch it off anytime."
            : "Mainnet by default. Disabled chains hide from Assets."}
        </p>
        <p className="text-sm text-muted-foreground">
          {enabled.size} of {familyLists.all.length} chains enabled.
          Chains on by default are the ones checked end to end; turn on
          any others you use.
        </p>
      </header>

      <Card>
        <CardHeader>
          <CardTitle>Mainnet</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4 max-desktop:space-y-3">
          <div className="space-y-2">
            <Label htmlFor="network-search">Search chains</Label>
            <Input
              id="network-search"
              type="search"
              placeholder="Search chains"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              autoComplete="off"
            />
          </div>
          {/* P1 item 7 (M5): family tabs filter the list — one
              alphabetical list per family, counts from the registry.
              The search above filters inside the active family. */}
          {/* C-16: these filter the list — they are a radio group, not
              tabs. The old tablist/tab roles promised tabpanels that
              do not exist; the arrow-key nav is the radiogroup
              pattern, so it stays. */}
          {/* Deep Audit 2 (A-F14): the strip used to end mid-label
              with no hint it scrolls. The right-edge fade + end
              padding say so. */}
          <div className="relative">
            <div
              role="radiogroup"
              aria-label="Chain families"
              className="flex flex-nowrap gap-1 overflow-x-auto rounded-flat-lg border border-ink bg-paper p-1 pe-6"
            >
            {FAMILY_TABS.map((tab) => (
              <button
                key={tab.id}
                id={`networks-family-${tab.id}-radio`}
                type="button"
                role="radio"
                aria-checked={family === tab.id}
                tabIndex={family === tab.id ? 0 : -1}
                onClick={() => {
                  setFamily(tab.id);
                  // Lane G6 (F1): a tapped radio that was only
                  // half-visible at the strip's edge must scroll fully
                  // into view.
                  scrollFamilyRadioIntoView(tab.id);
                }}
                onKeyDown={(event) => {
                  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;

                  event.preventDefault();
                  const index = FAMILY_TABS.findIndex((entry) => entry.id === tab.id);
                  const next =
                    event.key === 'Home'
                      ? FAMILY_TABS[0]!
                      : event.key === 'End'
                        ? FAMILY_TABS[FAMILY_TABS.length - 1]!
                        : FAMILY_TABS[
                            (index + (event.key === 'ArrowRight' ? 1 : FAMILY_TABS.length - 1)) %
                              FAMILY_TABS.length
                          ]!;

                  setFamily(next.id);
                  document.getElementById(`networks-family-${next.id}-radio`)?.focus();
                  // Lane G6 (F1): .focus() alone does not reliably
                  // scroll the strip — at 390px the newly-checked
                  // radio stayed mostly off-screen (Bitcoin, Other).
                  scrollFamilyRadioIntoView(next.id);
                }}
                // 44 px options, sun = selected — the same segmented
                // pattern as the dashboard tabs were (Lane D §2).
                className={`min-h-11 shrink-0 rounded-flat-sm px-3 py-2 text-sm font-semibold transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ink ${
                  family === tab.id
                    ? 'bg-sun text-ink'
                    : 'text-ink hover:bg-sun'
                }`}
              >
                {`${tab.label} (${familyLists[tab.id].length})`}
              </button>
            ))}
            </div>
            <div aria-hidden="true" className="pointer-events-none absolute inset-y-0 right-0 w-6 rounded-r-flat-lg bg-gradient-to-l from-paper to-transparent" />
          </div>
          {/* Desktop layout (desktop-layout-v2): the Mainnet lists run
              in two columns at lg — a single 95-row column stretched
              the full width and left most of a desktop viewport empty.
              Below lg they stay single-column lists, so the mobile
              layout is untouched. */}
          {visible.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              No chains match &ldquo;{needle}&rdquo;. Try a name, symbol or
              chain ID.
            </p>
          ) : (
            <>
              <ul aria-label="Chain list" className="space-y-2 lg:grid lg:grid-cols-2 lg:gap-2 lg:space-y-0">{primaryChains.map(rowFor)}</ul>
              {moreChains.length > 0 && (
                <details className="rounded-flat-lg border border-ink bg-paper">
                  <summary className="cursor-pointer px-4 py-3 text-base font-semibold text-ink">
                    {`More chains (${moreChains.length})`}
                  </summary>
                  <div className="px-4 pb-4">
                    <p className="pb-3 text-sm text-muted-foreground">
                      Off by default. Turn on any you use — search above
                      finds a chain by name, symbol or chain ID.
                    </p>
                    <ul aria-label="More chains" className="space-y-2 lg:grid lg:grid-cols-2 lg:gap-2 lg:space-y-0">{moreChains.map(rowFor)}</ul>
                  </div>
                </details>
              )}
            </>
          )}
        </CardContent>
      </Card>

      {/* Lane G: test networks sit below Mainnet, not above it — a
          stray tap at the top of the page used to flip the wallet
          into devnet. */}
      <DevnetSetting />

      {/* P1 item 7 (F36): the RPC manager and the Prices card live
          behind disclosures now — Networks is the toggle list first.
          Native <details> keeps the content in the DOM while closed,
          so the RPC manager's state keeps working. */}
      <details className="rounded-flat-lg border border-ink bg-paper">
        <summary className="cursor-pointer px-4 py-3 text-base font-semibold text-ink">RPC endpoints</summary>
        <div className="px-4 pb-4">
          <RpcEndpointManager />
        </div>
      </details>

      <details className="rounded-flat-lg border border-ink bg-paper">
        <summary className="cursor-pointer px-4 py-3 text-base font-semibold text-ink">How prices work</summary>
        <div className="px-4 pb-4">
          <PriceSourcesCard />
        </div>
      </details>

    </section>
  );
}

/**
 * Which host serves a chain's history, in plain words (Lane F,
 * FIX-ALL, 2026-11-24). Only chains whose history is verified count:
 * a pinned history URL with an unverified capability (Linea) is not
 * shown as a working source — the wallet never reads history from
 * it. Chains without a pinned indexer (Bitcoin, TRON, TON, Solana,
 * Litecoin, Dogecoin) read history from their own API host, which is
 * their first RPC endpoint. Null means no working history source:
 * history is unavailable for that chain, never faked.
 */
function historySourceFor(chain: ChainId): string | null {
  if (!availableFor('history').includes(chain)) return null;
  const config = CHAINS[chain];
  if (config.historyBaseUrl !== undefined) {
    return rpcEndpointHost(config.historyBaseUrl);
  }
  const first = resolveRpcEndpoints(chain)[0];
  return first === undefined ? null : rpcEndpointHost(first);
}

/**
 * R21 (Lane B): Base (Ankr) and BSC (NodeReal) history need a
 * build-time API key — without it the adapter reports unavailable
 * and history refresh fails honestly. The Networks row names the
 * key so these two are not presented as ordinary keyless sources.
 */
const HISTORY_KEY_GATED: Partial<Record<ChainId, string>> = {
  base: 'an Ankr',
  bsc: 'a NodeReal',
};

/**
 * RPC endpoints (UI/UX fixes, item 19; extended Lane F, FIX-ALL,
 * 2026-11-24): automatic failover plus a manual manager. Every
 * balance read tries the chain's endpoints in order, so a dead
 * primary falls back on its own. The owner can also add a custom RPC
 * (https only, never keyed), promote a backup to primary for one
 * chain or for all chains, make any listed endpoint the one tried
 * first ("Use this one"), remove a custom RPC, or reset everything
 * to the registry defaults. Changes are stored in localStorage and
 * the screen refreshes balances straight away, so the switch is
 * visible at once — the manager's entry for each chain shows which
 * host answered its last balance ("Last balance from …"), and
 * "Check" probes each endpoint live from this browser. Dogecoin
 * keeps its built-in SoChain /
 * BlockCypher pair (different API shapes): it takes no custom RPC.
 *
 * One honest limit, stated on the screen: the browser only allows
 * connections to the addresses in the wallet's built-in allowed
 * list, so a custom RPC outside that list cannot be used — the
 * screen says so instead of storing a dead entry. The well-known
 * public RPCs that are allowed are offered as one-tap buttons.
 */
function RpcEndpointManager() {
  const { refreshBalances, balances, history } = useWallet();
  const [version, setVersion] = useState(0);
  const [selectedChain, setSelectedChain] = useState<ChainId>('eth');
  const [customUrl, setCustomUrl] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [probes, setProbes] = useState<
    Partial<Record<ChainId, Partial<Record<string, RpcProbeResult>>>>
  >({});
  const [checking, setChecking] = useState<readonly ChainId[]>([]);
  const [refreshing, setRefreshing] = useState(false);
  // 1B-F38: resetting ALL custom RPC endpoints is destructive — the
  // button arms on the first tap and only resets on the second, like
  // Delete vault / Forget all. Lane G: "Switch all to backup" arms
  // the same way — one stray tap used to rewrite every chain's RPC
  // order with no confirmation.
  const [resetArmed, setResetArmed] = useState(false);
  const [switchArmed, setSwitchArmed] = useState(false);
  // L-6: progress + cancel for the all-chains run (see checkAll).
  const [checkAllDone, setCheckAllDone] = useState(0);
  const [checkingAll, setCheckingAll] = useState(false);
  const checkAllCancelRef = useRef(false);
  // Leaving mid-run cancels it: the probes would otherwise keep
  // landing on an unmounted tree.
  useEffect(() => {
    return () => {
      checkAllCancelRef.current = true;
    };
  }, []);
  // Re-reads localStorage on every render after a mutation bumps this.
  void version;
  const refresh = () => setVersion((value) => value + 1);

  /** Applies a change, then refreshes balances so the effect is visible at once. */
  const applyAndRefresh = async (note: string) => {
    refresh();
    setRefreshing(true);
    setMessage(`${note} Refreshing balance…`);
    try {
      // Force: a non-forced refresh joins the 15 s freshness window
      // and fetches nothing, so switching an endpoint right after a
      // refresh would claim "Balance refreshed" without ever asking
      // the new endpoint (Batch 8 E2E split found this in mocked
      // mode, where refreshes land inside the window).
      await refreshBalances({ force: true });
      setMessage(`${note} Balance refreshed.`);
    } finally {
      setRefreshing(false);
    }
  };

  const addCustom = () => {
    const url = customUrl.trim();
    // Shape first (https, no credentials, no query): a malformed URL
    // gets the shape error, not the allowlist one.
    const invalid = validateRpcEndpoint(url);
    if (invalid !== null) {
      setMessage(invalid);
      return;
    }
    if (!isCustomRpcOriginUsable(url)) {
      setMessage(
        'That address is not on the wallet’s allowed connection list, so the browser would block it. Use one of the well-known public RPCs below.',
      );
      return;
    }
    const result = addCustomRpcEndpoint(selectedChain, url);
    if (!result.ok) {
      setMessage(result.reason);
      return;
    }
    setCustomUrl('');
    void applyAndRefresh(
      `Added ${rpcEndpointHost(url)} for ${CHAINS[selectedChain].displayName}. It is last in line — use “Use this one” to make it the one tried first.`,
    );
  };

  const addSuggestion = (url: string) => {
    if (!isCustomRpcOriginUsable(url)) {
      setMessage(
        'That address is not on the wallet’s allowed connection list, so the browser would block it.',
      );
      return;
    }
    const result = addCustomRpcEndpoint(selectedChain, url);
    if (!result.ok) {
      setMessage(result.reason);
      return;
    }
    void applyAndRefresh(
      `Added ${rpcEndpointHost(url)} for ${CHAINS[selectedChain].displayName}. It is last in line — use “Use this one” to make it the one tried first.`,
    );
  };

  const switchAll = () => {
    const changed = promoteBackupEndpointsAll();
    void applyAndRefresh(
      changed.length === 0
        ? 'No chain has a backup endpoint to switch to.'
        : `Switched ${changed.length} chain${changed.length === 1 ? '' : 's'} to their backup endpoints.`,
    );
  };

  const checkChain = async (chain: ChainId) => {
    const endpoints = resolveRpcEndpoints(chain);
    setChecking((previous) => [...previous, chain]);
    try {
      const results = await Promise.all(
        endpoints.map((url) => probeRpcEndpoint(chain, url)),
      );
      const next: Partial<Record<string, RpcProbeResult>> = {};
      endpoints.forEach((url, index) => {
        next[url] = results[index] as RpcProbeResult;
      });
      setProbes((previous) => ({ ...previous, [chain]: next }));
    } finally {
      setChecking((previous) => previous.filter((entry) => entry !== chain));
    }
  };

  const checkAll = async () => {
    // L-6: the all-chains run is sequential and can take minutes, so
    // it reports progress ("Checking 12 of 95") and cancels — the
    // button used to read only "Checking…" with no way out.
    checkAllCancelRef.current = false;
    setCheckAllDone(0);
    setCheckingAll(true);
    setChecking(SUPPORTED_CHAINS);
    try {
      for (const chain of SUPPORTED_CHAINS) {
        if (checkAllCancelRef.current) break;
        // Sequential per chain, parallel per endpoint: one burst of
        // ~40 live fetches would swamp the small hosts.
        const endpoints = resolveRpcEndpoints(chain);
        const results = await Promise.all(
          endpoints.map((url) => probeRpcEndpoint(chain, url)),
        );
        const next: Partial<Record<string, RpcProbeResult>> = {};
        endpoints.forEach((url, index) => {
          next[url] = results[index] as RpcProbeResult;
        });
        setProbes((previous) => ({ ...previous, [chain]: next }));
        setCheckAllDone((done) => done + 1);
      }
    } finally {
      setCheckingAll(false);
      setChecking([]);
    }
  };

  const suggestions = SUGGESTED_CUSTOM_RPCS.filter(
    (suggestion) => suggestion.chain === selectedChain,
  );

  // P1 item 7: the manager renders without its own Card now — the
  // <details> disclosure on the Networks screen is its frame, and
  // "RPC endpoints" is the summary.
  return (
    <div className="space-y-4">
        <p className="text-sm text-muted-foreground">
          If an RPC is down, the next one is tried automatically.
        </p>

        {/* Lane 6 redesign: the chain choice was a bare <select> of 83
            entries. It is now the same search picker Track and Import
            use — search by name, symbol or id. Dogecoin is not in it:
            it keeps its built-in failover pair and takes no custom RPC. */}
        <ChainSearchSelect
          chains={RPC_MANAGED_CHAINS}
          value={selectedChain}
          onChange={setSelectedChain}
          id="rpc-chain"
          // Deep Audit 2 (C-F5): the main Networks search is already
          // "Search chains" — this picker takes its own name.
          ariaLabel="Search chains for RPC settings"
        />
        {/* Deep Audit 2 (C-F12): the Dogecoin note is Dogecoin-only
            — it used to show under every chain in the RPC picker. */}
        {selectedChain === 'doge' && (
          <p className="text-sm text-muted-foreground">
            Dogecoin: built-in failover, no custom RPC.
          </p>
        )}
        <div className="flex flex-wrap items-end gap-2">
          <label className="flex min-w-0 flex-1 flex-col gap-1 text-sm font-medium">
            Custom RPC URL
            <input
              type="text"
              inputMode="url"
              autoComplete="off"
              placeholder="https://your-rpc.example"
              value={customUrl}
              onChange={(event) => setCustomUrl(event.target.value)}
              className="min-w-0 rounded-flat-sm border bg-card px-3 py-2 text-base"
            />
          </label>
          <button
            type="button"
            className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
            onClick={addCustom}
          >
            Add RPC
          </button>
        </div>

        {suggestions.length > 0 && (
          <p className="text-sm text-muted-foreground">
            Well-known public RPCs for {CHAINS[selectedChain].displayName}{' '}
            that the browser allows:{' '}
            {suggestions.map((suggestion) => (
              <button
                key={suggestion.url}
                type="button"
                // V-6: 44 px, like every other button on this screen.
                className="mr-2 min-h-11 rounded-flat-sm border px-3 py-2 text-base font-medium"
                onClick={() => addSuggestion(suggestion.url)}
              >
                Add {suggestion.label}
              </button>
            ))}
          </p>
        )}
        <p className="text-sm text-muted-foreground">
          Only addresses on the wallet’s allowed connection list can be
          used — the browser blocks any other address, so it cannot be
          added here.
        </p>

        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
            onClick={() => {
              if (!switchArmed) {
                setSwitchArmed(true);
                return;
              }
              setSwitchArmed(false);
              switchAll();
            }}
          >
            {switchArmed
              ? 'Tap again to switch all to backup'
              : 'Switch all to backup'}
          </button>
          {(resetArmed || switchArmed) && (
            <button
              type="button"
              className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
              onClick={() => {
                setResetArmed(false);
                setSwitchArmed(false);
              }}
            >
              Cancel
            </button>
          )}
          <button
            type="button"
            className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
            onClick={() => {
              if (!resetArmed) {
                setResetArmed(true);
                return;
              }
              resetAllRpcEndpoints();
              setResetArmed(false);
              void applyAndRefresh('All RPC endpoints reset to the defaults.');
            }}
          >
            {resetArmed ? 'Tap again to reset all' : 'Reset all to defaults'}
          </button>
          <button
            type="button"
            className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
            disabled={checking.length > 0}
            onClick={() => void checkAll()}
          >
            {checkingAll
              ? `Checking… ${checkAllDone} of ${SUPPORTED_CHAINS.length}`
              : checking.length > 0
                ? 'Checking…'
                : 'Check all connections'}
          </button>
          {/* L-6: the only way out of a minutes-long run. */}
          {checkingAll && (
            <button
              type="button"
              className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
              onClick={() => {
                checkAllCancelRef.current = true;
              }}
            >
              Cancel
            </button>
          )}
        </div>

        {message !== null && (
          <p className="text-sm text-muted-foreground" role="status">
            {message}
          </p>
        )}
        {refreshing && (
          <p className="text-sm text-muted-foreground" role="status">
            Refreshing balances…
          </p>
        )}

        {/* Lane 6 redesign: this list repeated all 95 chains a second
            time (the Mainnet list above already shows every chain).
            It now shows the one chain picked above; the global
            actions (switch all, reset all, check all) still cover
            every chain. */}
        <ul className="space-y-3">
          {[selectedChain].map((chain) => {
            const config = CHAINS[chain];
            const endpoints = resolveRpcEndpoints(chain);
            const managed = (RPC_MANAGED_CHAINS as readonly ChainId[]).includes(
              chain,
            );
            const chainProbes = probes[chain] ?? {};
            const isChecking = checking.includes(chain);
            const balance = balances[chain];
            const historyState = history[chain];
            const historySource = historySourceFor(chain);
            return (
              <li
                key={chain}
                className="space-y-2 rounded-flat-lg border border-border bg-card p-3"
              >
                <span className="flex flex-wrap items-center justify-between gap-3">
                  <span>
                    <span className="font-semibold">{config.displayName}</span>{' '}
                    <span className="text-sm text-muted-foreground">
                      {config.symbol}
                    </span>
                  </span>
                  <span className="flex flex-wrap gap-2">
                    {managed && endpoints.length >= 2 && (
                      <button
                        type="button"
                        className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
                        onClick={() => {
                          promoteBackupEndpoint(chain);
                          void applyAndRefresh(
                            `Switched ${config.displayName} to its backup endpoint.`,
                          );
                        }}
                      >
                        Use backup
                      </button>
                    )}
                    <button
                      type="button"
                      className="min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-medium"
                      disabled={isChecking}
                      onClick={() => void checkChain(chain)}
                    >
                      {isChecking ? 'Checking…' : 'Check'}
                    </button>
                  </span>
                </span>
                <span className="flex flex-wrap gap-2">
                  {endpoints.map((url, index) => {
                    const isCustom = !config.rpcEndpoints.includes(url);
                    // The first entry is always the Primary — the one
                    // the wallet tries first — even when it is a custom
                    // address the owner added. Custom is a second
                    // marker, not a replacement: without it, making a
                    // custom RPC primary would leave the row with no
                    // Primary at all.
                    const badge = index === 0 ? 'Primary' : 'Backup';
                    const probe = chainProbes[url];
                    return (
                      <span
                        key={url}
                        className="flex flex-wrap items-center gap-2 rounded-flat-sm border px-2 py-1 text-base"
                      >
                        <span>{rpcEndpointHost(url)}</span><span className="text-xs font-bold text-muted-foreground">{badge}</span>
                        {isCustom && (
                          <span className="text-xs font-bold text-muted-foreground">Custom</span>
                        )}
                        {managed && index > 0 && (
                          <button
                            type="button"
                            // V-6: 44 px hit area — these used to be
                            // bare 12 px text links (~16 px tall).
                            className="min-h-11 px-2 text-xs font-medium underline"
                            onClick={() => {
                              makePrimaryEndpoint(chain, url);
                              void applyAndRefresh(
                                `Switched ${config.displayName} to ${rpcEndpointHost(url)}.`,
                              );
                            }}
                          >
                            Use this one
                          </button>
                        )}
                        {isCustom && (
                          <button
                            type="button"
                            className="min-h-11 px-2 text-xs font-medium underline"
                            onClick={() => {
                              removeRpcEndpoint(chain, url);
                              void applyAndRefresh(
                                `Removed ${rpcEndpointHost(url)} from ${config.displayName}.`,
                              );
                            }}
                          >
                            Remove
                          </button>
                        )}
                        {probe !== undefined && (
                          <span className="text-xs text-muted-foreground">
                            {probe.status === 'working'
                              ? `Working · ${probe.detail} · ${probe.latencyMs} ms`
                              : probe.status === 'unchecked'
                                ? `No direct check · ${probe.reason}`
                                : `Not answering · ${probe.reason}`}
                          </span>
                        )}
                      </span>
                    );
                  })}
                  {!managed && (
                    <span className="text-sm text-muted-foreground">
                      Built-in failover
                    </span>
                  )}
                </span>
                {balance?.source !== undefined && (
                  <span className="block text-sm text-muted-foreground">
                    Last balance from {balance.source}
                    {balance.fetchedAtMs !== undefined &&
                      ` · ${new Date(balance.fetchedAtMs).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}`}
                  </span>
                )}
                <span className="block text-sm text-muted-foreground">
                  {historySource === null
                    ? 'History: no working source — history unavailable for this chain.'
                    : `History: ${historySource}` +
                      (HISTORY_KEY_GATED[chain] !== undefined
                        ? ` · needs ${HISTORY_KEY_GATED[chain]} API key`
                        : '') +
                      (historyState?.status === 'error'
                        ? ' · failed to load'
                        : historyState?.status === 'loaded' ||
                            historyState?.status === 'empty'
                          ? ' · working'
                          : '')}
                </span>
              </li>
            );
          })}
        </ul>
    </div>
  );
}

/**
 * Prices — where they come from, in order (Lane F, FIX-ALL,
 * 2026-11-24). The wallet tries CoinGecko first for every chain,
 * then the next source in line when a price is stale or missing —
 * never a guessed price. The live line below counts, from the last
 * fetched prices on this device, which source is pricing each chain
 * right now; each asset row also names the source that priced it.
 * Every chain now has a second source (price-fix, 2026-12-08): when
 * CoinGecko has no price for one, the next source in line prices it;
 * a chain no source prices reads as unavailable.
 */
const PRICE_SOURCE_ORDER: readonly PriceSource[] = [
  'CoinGecko',
  'CoinLore',
  'DexScreener',
  'TonAPI',
  'Coinbase',
  'DefiLlama',
];

function PriceSourcesCard() {
  let cached: ReturnType<typeof loadCachedPrices> = null;
  try {
    cached = loadCachedPrices(Date.now());
  } catch {
    cached = null;
  }
  const counts = new Map<PriceSource, number>();
  let priced = 0;
  if (cached !== null) {
    for (const chain of SUPPORTED_CHAINS) {
      const entry = cached[chain];
      if (entry?.status === 'fresh') {
        priced += 1;
        counts.set(
          entry.quote.source,
          (counts.get(entry.quote.source) ?? 0) + 1,
        );
      }
    }
  }
  const liveLine =
    priced === 0
      ? 'No prices yet — open Assets.'
      : `Right now: ${PRICE_SOURCE_ORDER.filter((source) => (counts.get(source) ?? 0) > 0)
          .map(
            (source) =>
              `${counts.get(source)} chain${(counts.get(source) ?? 0) === 1 ? '' : 's'} priced by ${source}`,
          )
          .join(', ')}.`;
  // P1 item 7: the card renders without its own Card now — the
  // <details> disclosure on the Networks screen is its frame, and
  // "How prices work" is the summary.
  return (
    <div className="space-y-3">
        <p className="text-sm text-muted-foreground">
          Prices: CoinGecko first, then CoinLore, DexScreener, TonAPI, DefiLlama, Coinbase. Never guessed.
        </p>
        <ol className="list-decimal space-y-1 pl-5 text-base">
          <li>
            <span className="font-medium">CoinGecko</span> — first for
            every chain.
          </li>
          <li>
            <span className="font-medium">CoinLore</span> — next for 79
            chains.
          </li>
          <li>
            <span className="font-medium">DexScreener</span> — next for
            19 chains, from the on-chain price of the wrapped coin.
          </li>
          <li>
            <span className="font-medium">TonAPI</span> for TON — its
            only second source.
          </li>
          <li>
            <span className="font-medium">DefiLlama</span> — next for
            Fraxtal, Velas, Telos, Songbird, Rootstock, PulseChain, XDC,
            Stable, Provenance, Monad, ZetaChain, Plasma, Pharos and
            Polygon, the fourteen chains CoinLore cannot cover that it
            prices from its public prices API — the eight no other source
            covers, plus Monad, ZetaChain, Plasma and Pharos, where it is
            preferred over Coinbase because its quotes track CoinGecko
            within 0.25% live, plus Polygon, where it backs the
            DexScreener WPOL leg.
          </li>
          <li>
            <span className="font-medium">Coinbase</span> for Litecoin, Monad,
            ZetaChain, Plasma and Pharos, and{' '}
            <span className="font-medium">DexScreener</span> for Polygon —
            the six of the sixteen chains CoinLore cannot cover that still
            have a second source.
          </li>
        </ol>
        <p className="text-sm text-muted-foreground">
          Every chain now has a second source — DefiLlama prices
          fourteen chains CoinLore cannot cover (Fraxtal, Velas, Telos,
          Songbird, Rootstock, PulseChain, XDC, Stable, Provenance,
          Monad, ZetaChain, Plasma, Pharos, Polygon). Each asset row
          also names the source that priced it.
        </p>
        <p className="text-sm text-muted-foreground" role="status">
          {liveLine}
        </p>
    </div>
  );
}
