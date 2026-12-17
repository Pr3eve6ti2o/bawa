import { useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router';
import { HISTORY_MAX_LIMIT, HISTORY_PAGE_SIZE, humanReasonMessage, useWallet } from '../state/wallet-context';
import type { HistoryState } from '../state/wallet-context';
import { availableFor, chainConfig } from '../wallet/chains';
import { isHistoryNotConnectedReason } from '../wallet/adapters/evm';
import { isEvmChain } from '../engine/watch-only-families';
import { watchIdentity } from '../wallet/identity';
import { identifierSearchMatches, normalizeSearchText, searchTextMatches } from '../wallet/search';
import type { ChainId } from '../engine/boundary';
import type { DerivedAddress, WatchOnlyWallet } from '@bawa/contracts';
import type { AdapterTx } from '../wallet/adapters/types';
import type { TrackerActivityResult } from '../wallet/tracker';
import { Button } from '../ui/components/button';
import { Input } from '../ui/components/input';
import { ChainSearchSelect } from './chain-search-select';
import { TxRow, txRowKey } from './tx-row';
import { Skeleton } from '../ui/components/skeleton';
import { EmptyState, PageHeader, SegmentedControl } from '../ui/components/patterns';

// Watch-only display programme: the live interval for the watched
// history fetch, the same 45 s as the balance poll.
const ACTIVITY_POLL_INTERVAL_MS = 45_000;

function readStoredActivityWallet(): string | null {
  try {
    const stored = window.localStorage.getItem(ACTIVITY_WALLET_KEY);
    // Iter47: any stored string counted as a choice, so a
    // crafted unbounded id blocked the empty-vault
    // auto-select for ever. Only real id shapes count.
    if (stored === 'vault') return stored;
    if (
      stored !== null &&
      stored.startsWith('watch:') &&
      stored.length > 'watch:'.length &&
      stored.length <= 512
    ) {
      return stored;
    }
    return null;
  } catch {
    // Best-effort only.
    return null;
  }
}

type Filter = 'all' | ChainId;

interface RowTx extends AdapterTx {
  chain: ChainId;
}

function formatLastOk(lastOkAt: number): string {
  // Iter59: a malformed stored stamp rendered "Invalid Date".
  if (!Number.isFinite(lastOkAt) || Number.isNaN(new Date(lastOkAt).getTime())) {
    return 'an unknown time';
  }
  const date = new Date(lastOkAt);
  // Iter62: without the year, last year's check read as
  // this year's; the year shows when it is not current.
  return date.toLocaleString('en-GB', {
    day: 'numeric',
    month: 'short',
    ...(date.getFullYear() === new Date().getFullYear()
      ? {}
      : { year: 'numeric' as const }),
    hour: '2-digit',
    minute: '2-digit',
  });
}

function truncateAddress(address: string): string {
  if (address.length <= 13) return address;
  return `${address.slice(0, 6)}…${address.slice(-4)}`;
}

const EVM_ADDRESS_SHAPE = /^0x[0-9a-fA-F]{40}$/;

// One entry in the Activity wallet switcher. `kind: 'vault'` is the HD
// wallet from the vault phrase; `kind: 'watch-only'` is one imported
// public address (or xpub), de-duplicated across the chains it fans out
// to — a 0x address is stored once per EVM chain, but it is one wallet.
export interface ActivityWallet {
  id: string;
  kind: 'vault' | 'watch-only';
  label: string;
  sub: string;
  chains: ChainId[];
  addressFor: (chain: ChainId) => string | undefined;
}

export function buildActivityWallets(input: {
  xpubs?: Record<string, WatchOnlyWallet | null>;
  addresses?: Record<string, DerivedAddress[]>;
  vaultAddresses?: Record<string, string[]>;
  vaultState?: string;
  vaultAccount?: { account: number; index: number };
  historyChains: ChainId[];
}): ActivityWallet[] {
  const wallets: ActivityWallet[] = [];
  const vaultAddresses = input.vaultAddresses ?? {};
  const hasVaultAddress = Object.values(vaultAddresses).some(
    (list) => Array.isArray(list) && list.length > 0,
  );
  if (input.vaultState !== 'no-vault' || hasVaultAddress) {
    const account =
      input.vaultAccount === undefined ? 1 : input.vaultAccount.account + 1;
    wallets.push({
      id: 'vault',
      kind: 'vault',
      label: 'My wallet',
      sub: `Account ${account}`,
      chains: input.historyChains,
      addressFor: (chain) => vaultAddresses[chain]?.[0],
    });
  }
  const seen = new Map<string, ActivityWallet>();
  const xpubs = input.xpubs ?? {};
  const addresses = input.addresses ?? {};
  for (const chain of Object.keys(xpubs) as ChainId[]) {
    const entry = xpubs[chain];
    if (!entry) continue;
    const value = entry.xpub.trim();
    if (value.length === 0) continue;
    const key = watchIdentity(value);
    const existing = seen.get(key);
    if (existing) {
      if (!existing.chains.includes(chain)) existing.chains.push(chain);
      continue;
    }
    const isPlainAddress =
      chain === 'sol' ||
      chain === 'ton' ||
      EVM_ADDRESS_SHAPE.test(value);
    const customLabel = entry.label.trim();
    const wallet: ActivityWallet = {
      id: `watch:${key}`,
      kind: 'watch-only',
      // With a custom label the address is the sub-line; without one
      // the address is the label and the sub-line says what it is, so
      // the option never reads the same address twice.
      label: customLabel || truncateAddress(value),
      sub: customLabel ? truncateAddress(value) : 'Watch-only',
      chains: [chain],
      addressFor: (candidate) => {
        const derived = addresses[candidate]?.[0]?.address;
        if (derived) return derived;
        // A plain 0x address is the same address on every EVM chain
        // (the watch-only fan-out), so it is usable there even before
        // the derived-address list has been populated for that chain.
        if (isPlainAddress && isEvmChain(candidate)) return value;
        return undefined;
      },
    };
    seen.set(key, wallet);
    wallets.push(wallet);
  }
  return wallets;
}

// The tracker result for one chain, in HistoryState shape so the screen
// below can render the direct-fetch path with the same rules as the
// context-history path.
function directStateFromResult(
  result: TrackerActivityResult | { status: 'error'; reason: string },
): HistoryState {
  if (result.status === 'ok') {
    return result.data.length === 0
      ? { status: 'empty', txs: [] }
      : { status: 'loaded', txs: result.data };
  }
  if (result.status === 'unavailable') {
    return { status: 'unavailable', reason: result.reason, txs: [] };
  }
  return { status: 'error', reason: result.reason, txs: [] };
}

const ACTIVITY_WALLET_KEY = 'bawa:activity-wallet';

export function TransactionHistoryScreen() {
  const {
    history,
    refreshHistory,
    historyLimit,
    loadMoreHistory,
    vaultState,
    xpubs,
    addresses,
    uiState,
    vaultAddresses,
    vaultAccount,
    devnetEnabled,
  } = useWallet();
  const [filter, setFilter] = useState<Filter>('all');
  const [direction, setDirection] = useState<'all' | 'in' | 'out'>('all');
  // Launch-loop-again iter11: text search over the loaded rows only
  // (hash, counterparty, chain, token, amount) — labelled as such,
  // never presented as a full-history search.
  const [query, setQuery] = useState('');
  const chains = availableFor('history');
  const walletOptions = useMemo(
    () =>
      buildActivityWallets({
        xpubs,
        addresses,
        vaultAddresses,
        vaultState,
        vaultAccount,
        historyChains: chains,
      }),
    // The context objects change identity on every provider update; the
    // option list only changes when a wallet is added or removed, so it
    // is keyed on the wallet values, not the object identities.
    [
      JSON.stringify(
        Object.values(xpubs ?? {})
          .filter((entry): entry is WatchOnlyWallet => entry !== null)
          .map((entry) => `${entry.chain}:${entry.xpub}:${entry.label}`),
      ),
      JSON.stringify(
        Object.entries(addresses ?? {}).map(
          ([chain, list]) => `${chain}:${list[0]?.address ?? ''}`,
        ),
      ),
      JSON.stringify(vaultAddresses ?? {}),
      vaultState,
      vaultAccount?.account,
    ],
  );
  const [selectedWalletId, setSelectedWalletId] = useState<string>(() => {
    const stored = readStoredActivityWallet();
    if (stored) return stored;
    return 'vault';
  });
  const selectedWallet =
    walletOptions.find((wallet) => wallet.id === selectedWalletId) ??
    walletOptions[0];
  const selectedId = selectedWallet?.id ?? 'vault';
  const isWatchOnly = selectedWallet?.kind === 'watch-only';

  // Direct-fetch path (watch-only wallet): the context history always
  // follows the vault address when a vault exists (wallet-context
  // prefers vaultAddresses over watch-only addresses), so a watch-only
  // wallet's history has no context source at all. This path fetches it
  // directly from the history adapters, one parallel call per chain,
  // and merges each chain's result into state the moment it settles —
  // rows stream in instead of waiting behind the slowest chain.
  // The tracker + adapter chunk are dynamically imported so the
  // default (vault) path never pays for them in tests or on first paint.
  const [direct, setDirect] = useState<Record<string, HistoryState> | null>(
    null,
  );
  const [directAttempt, setDirectAttempt] = useState(0);
  // Audit W-15: the watch-only path's page limit, widened by "Load
  // more" like the vault path's historyLimit. The vault path's limit
  // lives in the context (boot and the background poll re-fetch at
  // it); this one is screen-local because the direct fetch is.
  const [directLimit, setDirectLimit] = useState(HISTORY_PAGE_SIZE);
  const directGen = useRef(0);
  // Which wallet the direct rows belong to: a limit bump or a poll
  // retry re-fetches the SAME wallet, so the rows stay on screen
  // while the wider window loads; switching wallets clears them.
  const directWalletIdRef = useRef<string | null>(null);
  // D-05: the signature must include each wallet's RESOLVED address
  // per chain, not just the chain list. addressFor() returns undefined
  // until the watched addresses have derived, so the direct effect
  // used to run once at mount with no targets (direct={} -> "No
  // transactions yet") and never re-ran when the addresses landed —
  // the only re-trigger was the 45 s poll. With the addresses in the
  // signature the effect re-runs the moment derivation lands and the
  // fetch starts; keepRows keeps any rows already shown.
  const walletsSignature = useMemo(
    () =>
      walletOptions
        .map((wallet) =>
          `${wallet.id}:${wallet.chains
            .map((chain) => `${chain}=${wallet.addressFor(chain) ?? ''}`)
            .join(',')}`,
        )
        .join('|'),
    [walletOptions],
  );
  useEffect(() => {
    if (!isWatchOnly || !selectedWallet) {
      setDirect(null);
      return;
    }
    const wallet = selectedWallet;
    const targets = wallet.chains.filter(
      (chain) => chains.includes(chain) && wallet.addressFor(chain),
    );
    const generation = ++directGen.current;
    // Same wallet, wider window (or a poll retry): keep the rows
    // already shown while the fetch runs. A different wallet starts
    // empty — the previous wallet's rows must never linger under it.
    const keepRows = directWalletIdRef.current === selectedId;
    directWalletIdRef.current = selectedId;
    setDirect((previous) =>
      Object.fromEntries(
        targets.map((chain) => [
          chain,
          {
            status: 'loading',
            txs: keepRows ? (previous?.[chain]?.txs ?? []) : [],
          } as HistoryState,
        ]),
      ),
    );
    let cancelled = false;
    void (async () => {
      try {
        const [{ ensureAdapters, ensureDevnetAdapters }, tracker] =
          await Promise.all([
            import('../state/wallet-context'),
            import('../wallet/tracker'),
          ]);
        if (cancelled || generation !== directGen.current) return;
        await (devnetEnabled === true
          ? ensureDevnetAdapters()
          : ensureAdapters());
        if (cancelled || generation !== directGen.current) return;
        // Parallel across chains (no shared 4-slot limiter here): each
        // chain is a different indexer host, and each result merges
        // into state on arrival, so the first chain's rows show in
        // ~1–2 s instead of after the slowest chain settles.
        await Promise.all(
          targets.map(async (chain) => {
            const address = wallet.addressFor(chain);
            if (!address) return;
            let result:
              | TrackerActivityResult
              | { status: 'error'; reason: string };
            try {
              result = await tracker.getRecentActivity(chain, address, directLimit, {
                devnet: devnetEnabled === true,
              });
            } catch (error: unknown) {
              result = {
                status: 'error',
                reason:
                  error instanceof Error && error.message
                    ? error.message
                    : 'Lookup failed.',
              };
            }
            if (cancelled || generation !== directGen.current) return;
            const next = directStateFromResult(result);
            setDirect((previous) =>
              previous === null ? previous : { ...previous, [chain]: next },
            );
          }),
        );
      } catch {
        if (cancelled || generation !== directGen.current) return;
        setDirect((previous) => {
          if (previous === null) return previous;
          const next: Record<string, HistoryState> = {};
          for (const [chain, state] of Object.entries(previous)) {
            next[chain] =
              state.status === 'loading'
                ? { status: 'error', reason: 'Lookup failed.', txs: [] }
                : state;
          }
          return next;
        });
      }
    })();
    return () => {
      cancelled = true;
    };
    // Re-run when the wallet, its chains, the devnet mode, the page
    // limit, or a manual retry changes — not on every context update.
  }, [selectedId, walletsSignature, directAttempt, directLimit, devnetEnabled, isWatchOnly]);

  // Watch-only display programme: the direct watch fetch polls on the
  // same 45 s live interval as the balances, so the watched history
  // stays fresh without a manual retry.
  useEffect(() => {
    if (selectedWallet === undefined || selectedWallet.kind !== 'watch-only') return;
    const timer = window.setInterval(() => {
      if (document.hidden) return;
      setDirectAttempt((attempt) => attempt + 1);
    }, ACTIVITY_POLL_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [selectedWallet]);

  // Lane 3C: the vault path's history no longer refreshes with the
  // balances poll — boot refreshes it after balances, and this screen
  // refreshes it when it opens on the vault wallet, so a stale cache
  // still re-fetches behind the cached rows. Non-forced: fresh-cached
  // chains skip (the boot refresh ran seconds ago). Re-runs when the
  // selected wallet changes back to the vault. The watch-only path
  // keeps its direct fetch above and is untouched.
  useEffect(() => {
    if (isWatchOnly) return;
    void refreshHistory();
  }, [isWatchOnly, selectedId, refreshHistory]);

  // Lane 3C: the vault path polls on the same 45 s live interval as
  // the balances, so the vault history stays fresh without a manual
  // retry. Non-forced: within the cache TTL the poll is a no-op; it
  // re-fetches once the cache expires. Skipped while the tab is hidden.
  useEffect(() => {
    if (isWatchOnly) return;
    const timer = window.setInterval(() => {
      if (document.hidden) return;
      void refreshHistory();
    }, ACTIVITY_POLL_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [isWatchOnly, refreshHistory]);

  // Watch-only display programme (audit F4/F5): Activity defaulted to
  // the vault wallet even when it was empty and a watched wallet had
  // history — a blank screen one tap in. The stored choice is never
  // overridden; only when there is NO stored choice, the vault's
  // history has settled with zero rows, and a watched wallet exists,
  // does the screen open on the first watched wallet. The switcher
  // stays visible to flip back.
  useEffect(() => {
    if (readStoredActivityWallet() !== null) return;
    if (selectedWalletId !== 'vault') return;
    if (walletOptions.length < 2) return;
    const vaultSettled = chains.every(
      (chain) =>
        history[chain] === undefined || history[chain].status !== 'loading',
    );
    if (!vaultSettled) return;
    const vaultHasRows = chains.some(
      (chain) => (history[chain]?.txs ?? []).length > 0,
    );
    if (vaultHasRows) return;
    const firstWatched = walletOptions.find(
      (option) => option.kind === 'watch-only',
    );
    if (firstWatched === undefined) return;
    setSelectedWalletId(firstWatched.id);
  }, [selectedWalletId, walletOptions, chains, history]);

  // The source of truth for the rows below: context history for the
  // vault wallet, the direct-fetch state for a watch-only wallet.
  const source: Record<ChainId, HistoryState> =
    isWatchOnly && direct !== null
      ? (direct as Record<ChainId, HistoryState>)
      : history;
  const walletChains: ChainId[] = isWatchOnly
    ? (selectedWallet?.chains.filter((chain) => chains.includes(chain)) ??
      chains)
    : chains;
  const shownChains: ChainId[] = filter === 'all' ? walletChains : [filter];

  const allRows: RowTx[] = shownChains
    .flatMap((chain) =>
      (source[chain]?.txs ?? []).map((tx) => ({ ...tx, chain })),
    )
    .sort((a, b) => (b.timestamp ?? 0) - (a.timestamp ?? 0));
  const directionRows =
    direction === 'all'
      ? allRows
      : allRows.filter((tx) => tx.direction === direction);
  const needle = normalizeSearchText(query);
  const rows =
    needle === ''
      ? directionRows
      : directionRows.filter(
          (tx) =>
            // Iter55: hash and counterparty match as identifiers
            // (a case-variant signature finds nothing), the rest
            // as normalised text.
            identifierSearchMatches(tx.hash, query) ||
            (tx.counterparty !== undefined &&
              tx.counterparty !== null &&
              identifierSearchMatches(tx.counterparty, query)) ||
            searchTextMatches(
              [
                chainConfig(tx.chain).displayName,
                chainConfig(tx.chain).symbol,
                tx.token?.symbol ?? '',
                tx.amountBaseUnits,
                tx.status,
              ].join(' '),
              query,
            ),
        );

  const anyLoading = shownChains.some(
    (chain) => source[chain]?.status === 'loading',
  );
  const settledCount = shownChains.filter(
    (chain) =>
      source[chain] !== undefined && source[chain].status !== 'loading',
  ).length;
  // UX-major Lane 2: 'no-address' is not a failure — it is the initial
  // state before any fetch can run (wallet-context), so it is excluded
  // here, the same rule recent-activity uses. A chain that never tried
  // must not be named as failed in either block below.
  const failedChains = shownChains.filter(
    (chain) =>
      (source[chain]?.status === 'unavailable' ||
        source[chain]?.status === 'error') &&
      source[chain]?.reason !== 'no-address' &&
      // S9-F03 (devnet, 2026-12-04): in devnet mode only five chains
      // have a testnet history source — BTC, ETH (Sepolia), TRON
      // (Nile), TON and SOL (devnet RPC). Every other chain reports
      // no adapter, as 'no-adapter' on the vault path (refreshHistory
      // in wallet-context) and 'No history adapter is available for
      // this chain.' on the direct/tracker path, because there is no
      // testnet history source for it — or, since the 2026-12-08
      // devnet extension, a balance adapter with no testnet history
      // source (isHistoryNotConnectedReason: the "not connected" /
      // keyed-setup reasons). That chain was never tried, so it must
      // not be named as "temporarily unreachable" — the same rule as
      // 'no-address' above. Gated on devnet mode so mainnet
      // behaviour is byte-identical.
      !(
        devnetEnabled === true &&
        (source[chain]?.reason === 'no-adapter' ||
          source[chain]?.reason ===
            'History is not available for this chain yet.' ||
          isHistoryNotConnectedReason(source[chain]?.reason))
      ),
  );
  // Lane C: "No transactions yet" is earned only by a chain that
  // actually loaded (loaded/empty) with zero transactions. A failed
  // history is not an empty history — the two states are mutually
  // exclusive on this screen by construction: with no rows, either
  // the empty state shows (some chain loaded empty) or the
  // unavailable state shows (every shown chain failed and the
  // wallet has activity on another chain), never both — and when
  // no chain loaded and the wallet has no activity at all, nothing
  // renders below the filter. When rows exist, a failed chain is
  // disclosed in the block below the rows instead. ("Both states
  // together" is a Recent Activity behaviour, not this screen's.)
  const anyLoaded = shownChains.some(
    (chain) =>
      source[chain]?.status === 'loaded' ||
      source[chain]?.status === 'empty',
  );
  // Deep-testing fixes (D-05): a watch-only xpub whose derived
  // addresses have not landed yet has no fetchable target — the direct
  // effect sets direct={} and directHasNoTargets reads true, so "No
  // transactions yet" renders while the addresses (and the history
  // fetch behind them) are still loading. While any selected chain has
  // an xpub awaiting derivation, the screen shows the loading skeleton
  // instead of the earned empty state. A derivation that errored
  // (uiState 'error') is not pending — the empty state stays honest.
  const directPending =
    isWatchOnly &&
    direct !== null &&
    Object.keys(direct).length === 0 &&
    (selectedWallet?.chains ?? []).some(
      (chain) =>
        (xpubs?.[chain] ?? null) !== null &&
        (addresses?.[chain] ?? []).length === 0 &&
        ((uiState?.[chain] ?? 'empty') === 'loading' ||
          (uiState?.[chain] ?? 'empty') === 'empty'),
    );
  // Direct path with no fetchable chain at all (a watch-only xpub whose
  // derived addresses have not landed yet): there is nothing to wait
  // for, so the empty state is earned rather than a blank void.
  const directHasNoTargets =
    isWatchOnly && direct !== null && Object.keys(direct).length === 0 && !directPending;

  // Lane 3C: stale marker — vault path only, only once some chain has
  // loaded. The oldest saved row sets the time ("from <time>").
  const staleChains = !isWatchOnly
    ? shownChains.filter((chain) => source[chain]?.stale === true)
    : [];
  const anyRefreshing = shownChains.some(
    (chain) => source[chain]?.refreshing === true,
  );
  const oldestStaleAt = staleChains.reduce<number | undefined>(
    (oldest, chain) => {
      const at = source[chain]?.fetchedAtMs;
      if (at === undefined) return oldest;
      return oldest === undefined ? at : Math.min(oldest, at);
    },
    undefined,
  );

  // Retry only when at least one failed chain has an address to refetch:
  // a chain that failed with no-address cannot load history however often
  // it is retried, so a Retry there would be dead (same gate as the
  // balance rows and the asset detail screen).
  const retryableFailed = failedChains.filter(
    (chain) => source[chain]?.reason !== 'no-address',
  );

  // Audit W-15: paging. The window is one page (25) per chain; a
  // chain that returned a full page may hold more, so the button
  // shows while any shown chain is full — up to the four-page cap
  // (HISTORY_MAX_LIMIT), past which the explorer is the right tool.
  // Tapping widens the window by one page: the vault path widens the
  // shared context window (loadMoreHistory — boot and the poll keep
  // fetching at it), the watch-only path widens this screen's direct
  // fetch. A chain with exactly one full page of transactions shows
  // the button once and then hides it — one wasted fetch in the
  // exact-multiple case, which is the honest price of a limit-only
  // signal (the adapters expose no total count or offset).
  const pageLimit = isWatchOnly ? directLimit : historyLimit;
  const mayHaveMore =
    pageLimit < HISTORY_MAX_LIMIT &&
    shownChains.some(
      (chain) =>
        source[chain]?.status === 'loaded' &&
        (source[chain]?.txs.length ?? 0) >= pageLimit,
    );
  const [loadingMore, setLoadingMore] = useState(false);
  async function handleLoadMore(): Promise<void> {
    if (loadingMore) return;
    if (isWatchOnly) {
      // The direct-fetch effect re-runs on directLimit and keeps the
      // rows already shown while the wider window loads.
      if (directLimit >= HISTORY_MAX_LIMIT) return;
      setDirectLimit((limit) =>
        Math.min(limit + HISTORY_PAGE_SIZE, HISTORY_MAX_LIMIT),
      );
      return;
    }
    setLoadingMore(true);
    try {
      await loadMoreHistory();
    } finally {
      setLoadingMore(false);
    }
  }

  function retryDirect() {
    setDirectAttempt((attempt) => attempt + 1);
  }

  function changeWallet(nextId: string) {
    setSelectedWalletId(nextId);
    try {
      window.localStorage.setItem(ACTIVITY_WALLET_KEY, nextId);
    } catch {
      // Best-effort only.
    }
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="Activity"
        action={
          <Link to="/track" className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4">
            Track
          </Link>
        }
      />

      {walletOptions.length > 1 && selectedWallet !== undefined && (
        // Item 7 (a): Activity had no wallet switcher — a watch-only
        // wallet's history had no UI path at all (its history is never
        // in the context state, which follows the vault address). The
        // switcher lists the vault wallet plus every imported
        // watch-only wallet; picking one fetches that wallet's history
        // directly (see the effect above).
        <div className="space-y-2">
          <label htmlFor="history-wallet" className="sr-only">
            Wallet
          </label>
          <select
            id="history-wallet"
            disabled={vaultState === 'locked' && !isWatchOnly}
            value={selectedId}
            onChange={(event) => changeWallet(event.target.value)}
            className="w-full rounded-flat-lg border border-ink bg-paper px-3 py-2 text-base text-panel-text min-h-11"
          >
            {walletOptions.map((wallet) => (
              <option key={wallet.id} value={wallet.id}>
                {`${wallet.label} — ${wallet.sub}`}
              </option>
            ))}
          </select>
        </div>
      )}

      {/* Deep Audit 2 (C-F16): with a single wallet there is no
          switcher — but the screen still names whose history this
          is, so a watched address is confirmable here, not only in
          the global header. */}
      {walletOptions.length === 1 &&
        selectedWallet !== undefined &&
        selectedWallet.kind === 'watch-only' && (
          <p className="text-sm text-panel-text-muted">
            {`Watch-only · ${selectedWallet.label}`}
          </p>
        )}

      {chains.length === 0 ? (
        <EmptyState
          title="No transactions yet"
          action={
            <span className="flex flex-wrap justify-center gap-3">
              <Button type="button" size="sm" asChild>
                <Link to="/receive">Receive</Link>
              </Button>
              <Button type="button" size="sm" variant="secondary" asChild>
                <Link to="/import-wallet">Import a wallet</Link>
              </Button>
            </span>
          }
        />
      ) : (
        <>
          {/*
            Lane 2: one chain picker, not a wall of chips. The old
            filter was 17 symbol-only buttons — five of them labelled
            "ETH" (Ethereum, Arbitrum One, OP Mainnet, Base, Linea,
            Scroll, Aurora…), with no way to tell which was which, and
            it ate ~40% of the phone viewport before any content. P1
            (Lane S1): the filter is the shared searchable chain
            picker now — logo + name + family grouping, with an All
            chains row. Same filter state, same "All" default — the
            control changed, the function did not.
          */}
          {/* Detail+proportion programme: the filter is capped at
              desktop width — a 992 px select for one control reads
              stretched and empty. Full-width on phones, where the
              screen is the control's width. */}
          <div className="desktop:max-w-md">
            <ChainSearchSelect
              chains={walletChains}
              value={filter}
              onChange={setFilter}
              id="history-chain-filter"
              allowAll
              hideLabel
              disabled={vaultState === 'locked' && !isWatchOnly}
              noMatchNote="Only chains with history here are listed. A chain without history here does not show, even when it is on in Networks."
            />
          </div>
          <div className="desktop:max-w-md">
            <label htmlFor="history-search" className="sr-only">
              Search loaded activity
            </label>
            <Input
              id="history-search"
              type="search"
              enterKeyHint="search"
              placeholder="Search loaded activity…"
              disabled={vaultState === 'locked' && !isWatchOnly}
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              autoComplete="off"
            />
          </div>
          <SegmentedControl
            ariaLabel="Direction"
            value={direction}
            onChange={setDirection}
            options={[
              { value: 'all', label: 'All', disabled: vaultState === 'locked' && !isWatchOnly },
              { value: 'in', label: 'Received', disabled: vaultState === 'locked' && !isWatchOnly },
              { value: 'out', label: 'Sent', disabled: vaultState === 'locked' && !isWatchOnly },
            ]}
          />

          {/* Lane 3C: cached rows are labelled, never passed off as
              live — vault path only, only once some chain has loaded. */}
          {anyLoaded && staleChains.length > 0 && failedChains.length === 0 && (
            <p>
              <span
                className="inline-flex items-center rounded-full border border-ink bg-paper px-2 py-0.5 text-sm font-semibold text-panel-text"
                title={
                  oldestStaleAt !== undefined
                    ? `Saved activity from ${formatLastOk(oldestStaleAt)}`
                    : undefined
                }
              >
                {anyRefreshing ? 'Saved · loading' : 'Saved'}
              </span>
            </p>
          )}

          {vaultState === 'locked' && !isWatchOnly ? (
            // Launch-loop-again iter14: locked takes precedence over
            // every empty/loaded claim — a locked wallet that had
            // loaded empty history used to say "No transactions yet"
            // with a Receive action and no Locked line.
            <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
              <p className="text-base">Locked.</p>
              <Button type="button" variant="secondary" asChild>
                <Link to="/lock">Unlock</Link>
              </Button>
            </div>
          ) : ((anyLoading || directPending) && allRows.length === 0) ? (
            // P0-6: the bare skeleton loaded for 10–35 s with no words
            // at all. The labelled skeleton carries the line
            // ("Loading your activity…") inside the box; the header
            // and the chain filter above stay visible, so the screen
            // never looks blank. Rows stream in as chains settle
            // (this branch only shows while no row has landed yet).
            // Item 7 (b): the wait is counted and streams — the
            // context refresher runs history in parallel with
            // balances (4 concurrent) and merges each chain the
            // moment its fetch lands, so the count moves as chains
            // settle (including the ones that resolve at once as
            // no-adapter / no-address) and a 15–20 s wait reads as
            // progress, not a stuck spinner. The counter rides
            // inside the loading card (Skeleton children), not as a
            // detached line below it.
            <Skeleton className="h-24 w-full" label="Loading…">
              <p className="text-sm text-panel-text-muted">
                {`${settledCount}/${shownChains.length} chain${shownChains.length === 1 ? '' : 's'}…`}
              </p>
            </Skeleton>
          ) : allRows.length === 0 ? (
            vaultState === 'no-vault' && !isWatchOnly ? (
              // Lane 2: no vault, no addresses, no history can exist —
              // the old screen rendered nothing at all below the
              // filter here (a blank void at every viewport). Say so,
              // with the way out.
              <EmptyState
                title="No wallet yet"
                action={
                  <span className="flex flex-wrap justify-center gap-3">
                    <Button type="button" size="sm" asChild>
                      <Link to="/create-wallet">Create a wallet</Link>
                    </Button>
                    <Button type="button" size="sm" variant="secondary" asChild>
                      <Link to="/import-wallet">Import wallet</Link>
                    </Button>
                  </span>
                }
              />
            ) : anyLoaded || directHasNoTargets ? (
              // Lane 2: the settled empty state — a title, the honest
              // line, and the Receive action (DESIGN-SYSTEM §6). The
              // old screen showed the bare line alone.
              // F4 (I-14): the empty state teaches what comes next —
              // history appears here after the first transaction.
              // F4 (I-17): when a chain failed while others loaded
              // empty, the failure is named quietly here. This is a
              // note, not the "history unavailable" block: that block
              // (and its Retry) stays withheld while the wallet has
              // no activity at all — the Lane C merged rule, pinned
              // by test — so a fresh wallet never sees a dead Retry.
              <div className="space-y-3 rounded-flat-lg border border-ink bg-paper p-6 text-panel-text">
                <h2 className="font-semibold text-panel-text">{needle !== '' ? 'No loaded activity matches your search' : 'No transactions yet'}</h2>
                <div className="flex flex-wrap gap-3 pt-1">
                  <Button type="button" size="sm" asChild>
                    <Link to="/receive">Receive</Link>
                  </Button>
                </div>
                {failedChains.length > 0 && (
                  <p className="text-sm text-panel-text-muted">
                    Partial — couldn&apos;t check{' '}
                    {failedChains.map((chain) => chainConfig(chain).displayName).join(', ')}.
                  </p>
                )}
                {devnetEnabled === true && (
                  <p className="text-sm text-panel-text-muted">
                    Devnet testnet history only.
                  </p>
                )}
              </div>
            ) : failedChains.length > 0 &&
              walletChains.some(
                (chain) => (source[chain]?.txs ?? []).length > 0,
              ) ? (
              // UX-major Lane 2: the shown chain(s) really failed and
              // no row is shown — but the wallet HAS activity somewhere
              // (this is the filtered view: the user filtered to a
              // failed chain while another chain holds transactions).
              // The old code rendered nothing here, a blank void below
              // the filter. Lane C (merged, pinned by test) withholds
              // this block while the wallet has NO activity at all, so
              // the activity gate above keeps that rule intact. The
              // failure is named inline with the one action that can
              // help: Retry when unlocked, Unlock when locked (a Retry
              // with no address could only fail again). Chain names are
              // not repeated — the filter above already shows which
              // chain is selected.
              <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
                <p className="text-base">History unavailable.</p>
                <Button
                  type="button"
                  variant="secondary"
                  asChild={vaultState === 'locked' && !isWatchOnly}
                  onClick={
                    vaultState === 'locked' && !isWatchOnly
                      ? undefined
                      : () => {
                          if (isWatchOnly) retryDirect();
                          else void refreshHistory({ force: true });
                        }
                  }
                >
                  {vaultState === 'locked' && !isWatchOnly ? (
                    <Link to="/lock">Unlock</Link>
                  ) : (
                    'Retry'
                  )}
                </Button>
              </div>
            ) : vaultState === 'locked' && !isWatchOnly ? (
              // Lane A (A-8): a locked vault clears every address, so
              // no chain loaded and none failed — the old code fell
              // through to null and the screen was blank below the
              // filter. Match recent-activity: say so, with Unlock.
              <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
                <p className="text-base">Locked.</p>
                <Button type="button" variant="secondary" asChild>
                  <Link to="/lock">Unlock</Link>
                </Button>
              </div>
            ) : null
          ) : (
            rows.length === 0 ? (
              <EmptyState
                title={
                  needle !== ''
                    ? 'No loaded activity matches your search'
                    : direction === 'in'
                      ? 'No received transactions'
                      : 'No sent transactions'
                }
              />
            ) : (
              <ul className="space-y-3">
                {rows.map((tx) => (
                  <TxRow key={`${tx.chain}:${txRowKey(tx)}`} tx={tx} chain={tx.chain} showChainSymbol />
                ))}
              </ul>
            )
          )}

          {/* While rows are already showing, chains still in flight are
              named instead of silently spinning — partial results with
              an honest "still checking" line (item 7 (b)). */}
          {allRows.length > 0 && anyLoading && failedChains.length === 0 && (
            <p className="text-sm text-panel-text-muted">
              {`${settledCount}/${shownChains.length} chain${shownChains.length === 1 ? '' : 's'}…`}
            </p>
          )}

          {/* Audit W-15: paging — one more page per tap, per chain. */}
          {allRows.length > 0 && mayHaveMore && (
            <Button
              type="button"
              variant="secondary"
              disabled={loadingMore || anyLoading}
              onClick={() => void handleLoadMore()}
            >
              {loadingMore || anyLoading ? 'Loading…' : 'Load more'}
            </Button>
          )}

          {/* A failed history fetch is disclosed with a Retry only when
              the wallet has activity (rows loaded somewhere): a fresh
              wallet with no transactions shows "No transactions yet",
              not an error + a dead Retry for a 429 that would only 429
              again. A failed chain WITH retained transactions keeps its
              block — its rows make rows.length > 0. */}
          {allRows.length > 0 && failedChains.length > 0 && (
            <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
              {/* Text diet (Batch 1 pattern): one Partial line;
                  per-chain reasons and last-known times are detail
                  on demand, never deleted. */}
              <p className="text-base">
                {`Partial — couldn't check ${failedChains
                  .map((chain) => chainConfig(chain).displayName)
                  .join(', ')}.`}
              </p>
              <details>
                <summary className="min-h-11 cursor-pointer py-2 text-sm font-semibold text-ink">
                  Details
                </summary>
                <div className="space-y-1 pb-1">
                  {failedChains.map((chain) => (
                    <p key={`failure-reason:${chain}`} className="text-sm text-muted-foreground">
                      {`${chainConfig(chain).displayName}: ${
                        source[chain]?.reason
                          ? humanReasonMessage(source[chain].reason, 'history')
                          : 'History unavailable.'
                      }`}
                    </p>
                  ))}
                  {failedChains.map((chain) => {
                    const lastOkAt = source[chain]?.fetchedAtMs;
                    if (
                      (source[chain]?.txs ?? []).length === 0 ||
                      lastOkAt === undefined
                    )
                      return null;
                    return (
                      <p key={chain} className="text-sm text-muted-foreground">
                        Last known {chainConfig(chain).displayName} activity
                        from {formatLastOk(lastOkAt)}.
                      </p>
                    );
                  })}
                </div>
              </details>
              {retryableFailed.length > 0 && (
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => {
                    if (isWatchOnly) retryDirect();
                    else void refreshHistory({ force: true });
                  }}
                >
                  Retry
                </Button>
              )}
            </div>
          )}
        </>
      )}
    </div>
  );
}
