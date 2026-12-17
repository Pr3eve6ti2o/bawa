// network-selection.tsx — NetworkSelectionScreen: the Networks screen.
//
// Which of the 95 chains are enabled (22 of 95 by default), in one
// combined alphabetical list with search and per-chain toggles, plus
// the devnet toggle. Owner order 2026-12-15: all networks in one
// list, no family sections or tabs on this screen.
// Toggling a chain re-derives that chain's addresses and re-runs its
// balance/history checks; disabling a chain hides it everywhere
// (Add Token re-enables a disabled chain).

import { useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router';
import { Button } from '../ui/components/button';
import { isDoubleTap } from '../ui/components/double-tap';
import { EmptyState, PageHeader, StatusChip } from '../ui/components/patterns';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { Switch } from '../ui/components/switch';
import { ChainSearchSelect, filterChains } from './chain-search-select';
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
import type { ChainId } from '../engine/boundary';
import { probeRpcEndpoint, type RpcProbeResult } from '../wallet/rpc-probe';
import { loadCachedPrices, type PriceSource } from '../wallet/prices';
import { DevnetSetting, DevnetTestNetworkGrid } from './devnet-setting';
import { formatClockTime } from './tx-row';
import { DEVNET_CHAINS } from '../wallet/devnet-endpoints';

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
  disabled = false,
}: {
  chain: ChainId;
  isEnabled: boolean;
  onToggle: (chain: ChainId, enabled: boolean) => void;
  disabled?: boolean;
}) {
  const config = CHAINS[chain];
  return (
    <li
      onClick={(event) => {
        if (disabled) return;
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
        <span className="min-w-0">
          <span className="block truncate text-base font-semibold">
            {config.displayName}
          </span>
          <span className="block text-xs text-muted-foreground">
            {config.symbol}
            {isEnabled ? ' · On' : ' · Off'}
          </span>
        </span>
      </span>
      <Switch
        checked={isEnabled}
        disabled={disabled}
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
// Lane 6 redesign buried the RPC manager and prices below the list;
// they live behind disclosures. Owner order 2026-12-15 combined the
// family sections into one list of every network. The order on this
// screen is: chains, devnet, RPC, prices.
// Iter62: latency read as raw milliseconds up to the 10 s
// probe timeout ("8123 ms"), and a clock-skew negative
// would print as-is. Milliseconds under a second, seconds
// above, never negative.
function formatProbeLatency(latencyMs: number): string {
  if (!Number.isFinite(latencyMs) || latencyMs < 0) return 'time unknown';
  if (latencyMs < 1000) return `${Math.round(latencyMs)} ms`;
  return `${(latencyMs / 1000).toFixed(1)} s`;
}

export function NetworkSelectionScreen() {
  // Launch-loop-again iter9: while locked the chain list is
  // read-only, like every other wallet mutation.
  const { enabledChains, setChainEnabled, devnetEnabled, vaultState } = useWallet();
  const isLocked = vaultState === 'locked';
  const enabled = new Set(enabledChains ?? SUPPORTED_CHAINS);
  const [query, setQuery] = useState('');
  // Batch 9: closed disclosures do not render their content at all,
  // so the RPC manager and Prices mount on first open.
  const [rpcOpen, setRpcOpen] = useState(false);
  const [pricesOpen, setPricesOpen] = useState(false);
  const [bulkArmed, setBulkArmed] = useState<'on' | 'off' | null>(null);
  // Iter19: announce chain toggles to assistive tech; the count
  // and aria-checked changed silently before.
  const [toggleNote, setToggleNote] = useState('');
  // Iter23: a toggle that could not be saved (storage full) must
  // say so visibly, like address book and alerts — it used to show
  // "On" silently and vanish on reload (verified live under quota).
  const [saveNote, setSaveNote] = useState('');
  // Iter16: announce disarming too (see address book).
  const [bulkArmNote, setBulkArmNote] = useState('');
  // Launch-loop-again iter14: an armed two-tap confirm disarms on
  // Escape and after 8 s, like the devnet pill — a stray later tap
  // must never complete a destructive action armed minutes ago.
  useEffect(() => {
    if (bulkArmed === null) return undefined;
    const disarm = () => {
      setBulkArmed(null);
      setBulkArmNote('Bulk change cancelled.');
    };
    const timer = window.setTimeout(disarm, 8000);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') disarm();
    };
    document.addEventListener('keydown', onKey);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKey);
    };
  }, [bulkArmed]);
  const needle = query.trim();
  // One combined alphabetical list of every network (owner order
  // 2026-12-15) — no family sections, no More chains fold. Search
  // filters the whole list with the same name/symbol/id filter
  // Receive's chain picker uses.
  // Phase 8: the toggle list is this build's template allowlist, not
  // the whole registry — a narrowed template must not offer a toggle
  // that would widen it again. Unrestricted builds get all 95 back.
  const allChains = useMemo(
    () =>
      filterAllowedChains(
        [...SUPPORTED_CHAINS].sort((a, b) =>
          CHAINS[a].displayName.localeCompare(CHAINS[b].displayName, 'en-GB'),
        ),
      ),
    [],
  );
  const visible =
    needle === '' ? allChains : filterChains(allChains, needle);
  const rowFor = (chain: ChainId) => (
    <NetworkChainRow
      key={chain}
      chain={chain}
      isEnabled={enabled.has(chain)}
      onToggle={(nextChain, nextEnabled) => {
        // Iter75: the last enabled chain cannot be turned off.
        // It could before: the stored list emptied, read back
        // as corrupt, and the 22 defaults resurrected on reload
        // with no explanation (verified live).
        if (!nextEnabled && enabled.size <= 1) {
          setSaveNote('At least one chain stays on.');
          setToggleNote(
            `${CHAINS[nextChain].displayName} stays on. At least one chain stays on.`,
          );
          return;
        }
        const saved = setChainEnabled(nextChain, nextEnabled);
        const nextCount =
          enabled.size + (nextEnabled ? 1 : -1);
        setToggleNote(
          `${CHAINS[nextChain].displayName} ${nextEnabled ? 'on' : 'off'}. ${nextCount} of ${allChains.length} chains on.`,
        );
        setSaveNote(
          saved
            ? ''
            : 'Change not saved on this device — storage is full or blocked. Kept for this session only.',
        );
      }}
      disabled={isLocked}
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
    <section className="space-y-4" aria-label="Networks">
      <PageHeader
        title="Networks"
        description={
          devnetEnabled
            ? `${DEVNET_CHAINS.length} test networks. Test tokens have no value.`
            : isLocked
              ? undefined
              : `${enabled.size}/${allChains.length} on.`
        }
      />
      {saveNote !== '' && (
        <p role="status" className="text-sm text-destructive">
          {saveNote}
        </p>
      )}
      {isLocked && !devnetEnabled ? (
        // Launch-loop-again iter11: the enabled-chain set is wallet
        // metadata; locked shows no counts or on/off states.
        <p className="text-sm text-muted-foreground">
          Locked.{' '}
          <Link to="/lock" className="-mx-2 inline-flex min-h-11 items-center px-2 font-medium text-link underline underline-offset-4">
            Unlock
          </Link>{' '}
          to see or change networks.
        </p>
      ) : devnetEnabled ? (
        // Lane 3 (2026-12-14): devnet mode shows the test networks,
        // not the 95-chain mainnet toggle list. The grid is expanded
        // and searchable; switching devnet off below brings the
        // mainnet list back unchanged.
        <DevnetTestNetworkGrid />
      ) : (
      <div className="space-y-3">
          <p className="text-sm text-muted-foreground">
            Off chains are hidden, not deleted. Their balances do not
            show on Home until the chain is turned on.
          </p>
          {isLocked && (
            <p className="text-sm text-muted-foreground">
              Locked. Unlock to change networks.
            </p>
          )}
          <div>
            <Label htmlFor="network-search" className="sr-only">Search chains</Label>
            <Input
              id="network-search"
              type="search"
              enterKeyHint="search"
              aria-label="Search chains"
              placeholder="Search chains"
              value={query}
              onChange={(event) => { setQuery(event.target.value); setBulkArmed(null); }}
              autoComplete="off"
            />
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm text-muted-foreground">
              {`${visible.filter((chain) => enabled.has(chain)).length} of ${visible.length} shown ${visible.length === 1 ? 'is' : 'are'} on`}
            </span>
            <button
              type="button"
              id="networks-bulk-on"
              className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 text-sm font-semibold text-ink"
              disabled={isLocked}
              onClick={(event) => {
                if (bulkArmed !== 'on') { setBulkArmNote(''); setBulkArmed('on'); return; }
                // Iter75: a double-tap must not confirm the bulk
                // change its first tap armed (see double-tap).
                if (isDoubleTap(event)) return;
                const bulkSaved = visible.map((chain) => setChainEnabled(chain, true));
                setSaveNote(
                  bulkSaved.every(Boolean)
                    ? ''
                    : 'Changes not saved on this device — storage is full or blocked. Kept for this session only.',
                );
                setBulkArmed(null);
                setBulkArmNote('');
              }}
            >
              {bulkArmed === 'on' ? 'Confirm turn on' : 'Turn shown on'}
            </button>
            <button
              type="button"
              id="networks-bulk-off"
              className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 text-sm font-semibold text-ink"
              disabled={isLocked}
              onClick={(event) => {
                if (bulkArmed !== 'off') { setBulkArmNote(''); setBulkArmed('off'); return; }
                if (isDoubleTap(event)) return;
                // Iter75: turning off every enabled chain used to
                // do nothing at all — the stored list emptied
                // mid-walk, read back as corrupt, and the whole
                // set resurrected (verified live: 22/95 stayed
                // 22/95, no message). At least one chain stays
                // on, so bulk off keeps one and says which.
                const enabledShown = visible.filter((chain) =>
                  enabled.has(chain),
                );
                const keep: ChainId | null =
                  enabledShown.length > 0 &&
                  enabledShown.length === enabled.size
                    ? enabledShown.includes('eth')
                      ? 'eth'
                      : (enabledShown[0] as ChainId)
                    : null;
                const bulkSaved = visible
                  .filter((chain) => chain !== keep)
                  .map((chain) => setChainEnabled(chain, false));
                setSaveNote(
                  !bulkSaved.every(Boolean)
                    ? 'Changes not saved on this device — storage is full or blocked. Kept for this session only.'
                    : keep !== null
                      ? `${CHAINS[keep].displayName} stays on — at least one chain stays on.`
                      : '',
                );
                setBulkArmed(null);
                setBulkArmNote('');
              }}
            >
              {bulkArmed === 'off' ? 'Confirm turn off' : 'Turn shown off'}
            </button>
            {bulkArmed !== null && (
              <button
                type="button"
                className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 text-sm font-semibold text-ink"
                onClick={() => {
                  const armedId =
                    bulkArmed === 'on' ? 'networks-bulk-on' : 'networks-bulk-off';
                  setBulkArmed(null);
                  setBulkArmNote('Bulk change cancelled.');
                  // Iter15: Cancel unmounts; return focus.
                  document.getElementById(armedId)?.focus();
                }}
              >
                Cancel
              </button>
            )}
            {/* Launch-loop-again iter15: announce the armed bulk. */}
            <span role="status" className="sr-only">
              {bulkArmed !== null
                ? `Confirm turn ${bulkArmed} armed. Tap again to confirm, or Cancel.`
                : bulkArmNote}
            </span>
          </div>
          {/* Desktop layout (desktop-layout-v2): the Mainnet lists run
              in two columns at lg — a single 95-row column stretched
              the full width and left most of a desktop viewport empty.
              Below lg they stay single-column lists, so the mobile
              layout is untouched. */}
          {visible.length === 0 ? (
            <EmptyState
              title="No chains match"
              action={
                <Button type="button" variant="secondary" onClick={() => setQuery('')}>
                  Clear search
                </Button>
              }
            />
          ) : (
            <>
              <h2 className="sr-only">
                {needle === '' ? `All networks (${visible.length})` : `Matches (${visible.length})`}
              </h2>
              <ul aria-label="Chain list" className="space-y-2 lg:grid lg:grid-cols-2 lg:gap-2 lg:space-y-0">{visible.map(rowFor)}</ul>
            </>
          )}
      </div>
      )}

      {/* Lane G: test networks sit below Mainnet, not above it — a
          stray tap at the top of the page used to flip the wallet
          into devnet. */}
      <span role="status" className="sr-only">
        {toggleNote}
      </span>


      <DevnetSetting />

      {/* P1 item 7 (F36): the RPC manager and the Prices card live
          behind disclosures now — Networks is the toggle list first.
          Native <details> keeps the content in the DOM while closed,
          so the RPC manager's state keeps working. */}
      <details
        className="rounded-flat-lg border border-border bg-paper"
        open={rpcOpen}
        onToggle={(event) => setRpcOpen(event.currentTarget.open)}
      >
        <summary className="flex min-h-11 cursor-pointer items-center px-4 py-3 text-base font-semibold text-ink">RPC endpoints</summary>
        {rpcOpen ? (
          <div className="px-4 pb-4">
            {/* Iter19: the RPC manager mutates endpoint routing, so
                it follows the locked read-only rule like the chain
                list and devnet switch; before, anyone holding the
                locked device could repoint endpoints. */}
            {isLocked ? (
              <p className="text-sm text-muted-foreground">
                Locked.{' '}
                <Link to="/lock" className="-mx-2 inline-flex min-h-11 items-center px-2 font-medium text-link underline underline-offset-4">
                  Unlock
                </Link>{' '}
                to see or change RPC endpoints.
              </p>
            ) : (
              <RpcEndpointManager />
            )}
          </div>
        ) : null}
      </details>

      <details
        className="rounded-flat-lg border border-border bg-paper"
        open={pricesOpen}
        onToggle={(event) => setPricesOpen(event.currentTarget.open)}
      >
        <summary className="flex min-h-11 cursor-pointer items-center px-4 py-3 text-base font-semibold text-ink">Price sources</summary>
        {pricesOpen ? (
          <div className="px-4 pb-4">
            <PriceSourcesCard />
          </div>
        ) : null}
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
  // 1B-F38: resetting ALL custom RPC endpoints is destructive — the
  // button arms on the first tap and only resets on the second, like
  // Delete vault / Forget all. Lane G: "Switch all to backup" arms
  // the same way — one stray tap used to rewrite every chain's RPC
  // order with no confirmation.
  const [resetArmed, setResetArmed] = useState(false);
  const [switchArmed, setSwitchArmed] = useState(false);
  // Iter16: announce disarming too (see address book).
  const [rpcArmNote, setRpcArmNote] = useState('');
  // Launch-loop-again iter14: an armed two-tap confirm disarms on
  // Escape and after 8 s, like the devnet pill — a stray later tap
  // must never complete a destructive action armed minutes ago.
  useEffect(() => {
    if (!resetArmed && !switchArmed) return undefined;
    const disarm = () => {
      setResetArmed(false);
      setSwitchArmed(false);
      setRpcArmNote('RPC change cancelled.');
    };
    const timer = window.setTimeout(disarm, 8000);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') disarm();
    };
    document.addEventListener('keydown', onKey);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKey);
    };
  }, [resetArmed, switchArmed]);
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
    setMessage(`${note} Loading…`);
    // Force: a non-forced refresh joins the 15 s freshness window
    // and fetches nothing, so switching an endpoint right after a
    // refresh would claim "Refreshed" without ever asking
    // the new endpoint (Batch 8 E2E split found this in mocked
    // mode, where refreshes land inside the window).
    // Iteration 54: the same claim must not be made while the
    // rate-limit brake short-circuits every fetch — the brake was
    // earned by the old provider, so an endpoint change bypasses
    // it and actually asks the new host.
    await refreshBalances({ force: true, bypassRateLimitBrake: true });
    setMessage(`${note} Refreshed.`);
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
        'Not on the allowed list — the browser would block it. Use a public RPC below.',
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
      `Added ${rpcEndpointHost(url)} for ${CHAINS[selectedChain].displayName}. Tap Use to try it first.`,
    );
  };

  const addSuggestion = (url: string) => {
    if (!isCustomRpcOriginUsable(url)) {
      setMessage(
        'Not on the allowed list — the browser would block it.',
      );
      return;
    }
    const result = addCustomRpcEndpoint(selectedChain, url);
    if (!result.ok) {
      setMessage(result.reason);
      return;
    }
    void applyAndRefresh(
      `Added ${rpcEndpointHost(url)} for ${CHAINS[selectedChain].displayName}. Tap Use to try it first.`,
    );
  };

  const switchAll = () => {
    const changed = promoteBackupEndpointsAll();
    void applyAndRefresh(
      changed.length === 0
        ? 'No other RPC endpoint is available to switch to.'
        : `Switched ${changed.length} chain${changed.length === 1 ? '' : 's'} to backup.`,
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
          Automatic failover.
        </p>

        {/* Lane 6 redesign: the chain choice was a bare <select> of 83
            entries. It is now the same search picker Track and Import
            use — search by name, symbol or id. Dogecoin is not in it:
            it keeps its built-in failover pair and takes no custom RPC. */}
        <ChainSearchSelect
          chains={RPC_MANAGED_CHAINS}
          value={selectedChain}
          onChange={(next) => { setSelectedChain(next); setMessage(null); }}
          id="rpc-chain"
          // Deep Audit 2 (C-F5): the main Networks search is already
          // "Search chains" — this picker takes its own name.
          ariaLabel="Search chains for RPC settings"
          hideLabel
        />
        {/* Deep Audit 2 (C-F12): the Dogecoin note is Dogecoin-only
            — it used to show under every chain in the RPC picker. */}
        {selectedChain === 'doge' && (
          <p className="text-sm text-muted-foreground">
            Built-in failover. No custom RPC.
          </p>
        )}
        <div className="flex flex-wrap items-end gap-2">
          <label className="flex min-w-0 flex-1 flex-col gap-1 text-sm font-medium">
            <span className="sr-only">Add a custom RPC</span>
            <input
              type="text"
              inputMode="url"
              autoComplete="off"
              spellCheck={false}
              autoCapitalize="off"
              autoCorrect="off"
              placeholder="https://your-rpc.example"
              value={customUrl}
              onChange={(event) => { setCustomUrl(event.target.value); setMessage(null); }}
              className="min-w-0 rounded-flat-sm border bg-card px-3 py-2 text-base"
            />
          </label>
          <Button type="button" variant="secondary" onClick={addCustom}>
            Add RPC
          </Button>
        </div>

        {suggestions.length > 0 && (
          <p className="text-sm text-muted-foreground">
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
          Allowed addresses only.
        </p>

        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 py-2 text-sm font-semibold text-ink"
            id="rpc-switch-all"
            onClick={(event) => {
              if (switchArmed && isDoubleTap(event)) return;
              if (!switchArmed) {
                // Iter15: one arm at a time — arming this disarms
                // reset, so no timer extension and never two live
                // destructive confirms.
                setResetArmed(false);
                setRpcArmNote('');
                setSwitchArmed(true);
                return;
              }
              setSwitchArmed(false);
              setRpcArmNote('');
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
              className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 py-2 text-sm font-semibold text-ink"
              onClick={() => {
                const armedId = switchArmed ? 'rpc-switch-all' : 'rpc-reset-all';
                setResetArmed(false);
                setSwitchArmed(false);
                setRpcArmNote('RPC change cancelled.');
                // Iter15: Cancel unmounts; return focus.
                document.getElementById(armedId)?.focus();
              }}
            >
              Cancel
            </button>
          )}
          {/* Launch-loop-again iter15: announce the armed RPC action. */}
          <span role="status" className="sr-only">
            {switchArmed
              ? 'Switch all to backup armed. Tap again to confirm, or Cancel.'
              : resetArmed
                ? 'Reset all RPC endpoints armed. Tap again to confirm, or Cancel.'
                : rpcArmNote}
          </span>
          <button
            type="button"
            id="rpc-reset-all"
            aria-label={resetArmed ? 'Tap again to reset all RPC endpoints to defaults' : 'Reset all RPC endpoints to defaults'}
            className={`min-h-11 rounded-flat-sm border px-3 py-2 text-sm font-semibold ${resetArmed ? 'border-link bg-paper text-link' : 'border-border bg-paper text-ink'}`}
            onClick={(event) => {
              if (resetArmed && isDoubleTap(event)) return;
              if (!resetArmed) {
                // Iter15: one arm at a time (see switch-all).
                setSwitchArmed(false);
                setRpcArmNote('');
                setResetArmed(true);
                return;
              }
              resetAllRpcEndpoints();
              setResetArmed(false);
              setRpcArmNote('');
              void applyAndRefresh('RPC endpoints reset to defaults.');
            }}
          >
            {resetArmed ? 'Tap again to reset all' : 'Reset all to defaults'}
          </button>
          <button
            type="button"
            className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 py-2 text-sm font-semibold text-ink"
            disabled={checking.length > 0}
            onClick={() => void checkAll()}
          >
            {checkingAll
              ? `Loading… ${checkAllDone}/${SUPPORTED_CHAINS.length}`
              : checking.length > 0
                ? 'Checking…'
                : 'Check all connections'}
          </button>
          {/* L-6: the only way out of a minutes-long run. */}
          {checkingAll && (
            <button
              type="button"
              className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 py-2 text-sm font-semibold text-ink"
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
                        className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 py-2 text-sm font-semibold text-ink"
                        onClick={() => {
                          promoteBackupEndpoint(chain);
                          void applyAndRefresh(
                            `${config.displayName} switched to backup.`,
                          );
                        }}
                      >
                        Use backup
                      </button>
                    )}
                    <button
                      type="button"
                      className="min-h-11 rounded-flat-sm border border-border bg-paper px-3 py-2 text-sm font-semibold text-ink"
                      disabled={isChecking}
                      onClick={() => void checkChain(chain)}
                    >
                      {isChecking ? 'Loading…' : 'Check'}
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
                    const probe = chainProbes[url];
                    return (
                      <span
                        key={url}
                        className="flex flex-wrap items-center gap-2 rounded-flat-sm border px-2 py-1 text-base"
                      >
                        <span className="text-base">{rpcEndpointHost(url)}</span>{index === 0 && <StatusChip tone="success">Primary</StatusChip>}
                        {isCustom && (
                          <StatusChip>Custom</StatusChip>
                        )}
                        {managed && index > 0 && (
                          <button
                            type="button"
                            // V-6: 44 px hit area — these used to be
                            // bare 12 px text links (~16 px tall).
                            className="min-h-11 px-2 text-sm font-semibold underline"
                            onClick={() => {
                              makePrimaryEndpoint(chain, url);
                              void applyAndRefresh(
                                `${config.displayName} switched to ${rpcEndpointHost(url)}.`,
                              );
                            }}
                            aria-label={`Use ${rpcEndpointHost(url)} for ${config.displayName}`}
                          >
                            Use
                          </button>
                        )}
                        {isCustom && (
                          <button
                            type="button"
                            className="min-h-11 px-2 text-sm font-semibold underline"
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
                          <span className="text-sm text-muted-foreground">
                            {probe.status === 'working'
                              ? `Working · ${probe.detail} · ${formatProbeLatency(probe.latencyMs)}`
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
                <span className="block text-sm text-muted-foreground">
                  {balance?.source !== undefined &&
                    `Balance: ${balance.source}` +
                      // Iter63: a balance fetched on another
                      // day named only its clock time and
                      // read as today; the date shows then.
                      (balance.fetchedAtMs !== undefined &&
                      formatClockTime(balance.fetchedAtMs) !== null
                        ? ` · ${formatClockTime(balance.fetchedAtMs)}`
                        : '') +
                      ' · '}
                  {historySource === null
                    ? 'History unavailable.'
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
      : `Chains priced — ${PRICE_SOURCE_ORDER.filter((source) => (counts.get(source) ?? 0) > 0)
          .map((source) => `${source}: ${counts.get(source)}`)
          .join(', ')}.`;
  // P1 item 7: the card renders without its own Card now — the
  // <details> disclosure on the Networks screen is its frame, and
  // "How prices work" is the summary.
  return (
    <div className="space-y-3">
        <p className="text-sm leading-5 text-muted-foreground" role="status">
          {liveLine}
        </p>
    </div>
  );
}
