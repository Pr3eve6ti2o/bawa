// Transaction detail screen (Phase 4, Sol p6, assembled 2026-11-19).
// Real on-chain status: refreshes the adapter-backed history on mount and
// reports the status the network reported, with the check time. A hash that
// is not in the loaded history is reported as unknown — never as a
// simulated success. Sol corrections: uses the real CHAIN_DECIMALS and
// chainConfig (display name + symbol) instead of redefining them, maps
// direction codes to words, and shows the requested ID in the not-found
// state (the pre-existing test requires it).
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Link, useLocation, useParams } from 'react-router';
import {
  humanReasonMessage,
  useWallet,
} from '../state/wallet-context';
import { CopyButton } from '../ui/components/copy-button';
import { BawaLoading } from '../ui/components/loading';
import { Button } from '../ui/components/button';
import { availableFor, chainConfig, SUPPORTED_CHAINS } from '../wallet/chains';
import { devnetChainConfigOrUndefined } from '../wallet/devnet-endpoints';
import {
  CHAIN_DECIMALS,
  formatNativeWithSymbol,
} from '../wallet/chain-amount-format';
import {
  hashShape,
  lookupTransactionAnyChain,
  type TrackedTx,
} from '../wallet/tracker';
import type { ChainId } from '../engine/boundary';
import type { AdapterTx } from '../wallet/adapters/types';
import type { WatchOnlyWallet } from '@bawa/contracts';
import { checkedAtLabel, TransactionDetails } from './track-transaction';
import { formatDateTime } from './tx-row';
import { PageHeader } from '../ui/components/patterns';
import { sameHash } from '../wallet/identity';

const STATUS_CLASSES = {
  pending: 'text-warning-text',
  confirmed: 'text-success-text',
  failed: 'text-destructive',
} as const;

type HistoryCheck = {
  checkedAt: Date;
  refreshFailed: boolean;
};

function formatTransactionDate(
  timestamp: number | string | null | undefined,
): string {
  if (timestamp == null) return 'Pending';

  const numericTimestamp = Number(timestamp);
  // Accept Unix seconds as well as millisecond timestamps.
  const date = Number.isFinite(numericTimestamp)
    ? new Date(
        Math.abs(numericTimestamp) < 1_000_000_000_000
          ? numericTimestamp * 1_000
          : numericTimestamp,
      )
    : new Date(timestamp);

  // Deep Audit 4 (C-N1): the formatting itself lives in the shared
  // formatDateTime (tx-row) now, so the Activity detail "Date" and
  // the Track result detail "Time" can never drift apart again.
  // Iter63: a zero, empty or negative stamp (Number("") is 0)
  // rendered as a 1970-or-earlier date; no transaction
  // happened then, so it names itself unknown.
  return Number.isNaN(date.getTime()) || date.getTime() <= 0
    ? 'Unknown'
    : formatDateTime(date.getTime());
}

function directionLabel(direction: 'in' | 'out' | 'self'): string {
  if (direction === 'in') return 'Received';
  if (direction === 'out') return 'Sent';
  return 'Self transfer';
}

function CheckedAt({
  check,
  lookupPending = false,
}: {
  check: HistoryCheck | null;
  lookupPending?: boolean;
}) {
  if (check === null) {
    return <span>Loading…</span>;
  }

  // P0-6: the time alone ("Checked at 08:18:24") said nothing about
  // which day was checked, or what was checked. Date + time, and the
  // not-found panel below names the check.
  const sameDay =
    check.checkedAt.toDateString() === new Date().toDateString();
  return (
    <span>
      {/* Iteration 35: the stamp names the history check only.
          While the explorer lookup is still running it must not
          read as a finished verdict next to Loading. */}
      {lookupPending ? 'History checked ' : 'Checked '}
      <time dateTime={check.checkedAt.toISOString()}>
        {check.checkedAt.toLocaleString('en-GB', {
          ...(sameDay
            ? {}
            : { day: 'numeric', month: 'short', year: 'numeric' }),
          hour: '2-digit',
          minute: '2-digit',
        })}
      </time>
    </span>
  );
}

function DetailRow({
  label,
  srOnlyLabel = false,
  children,
}: {
  label: string;
  srOnlyLabel?: boolean;
  children: ReactNode;
}) {
  return (
    <div className="grid gap-2 px-5 py-4 sm:grid-cols-[10rem_minmax(0,1fr)] sm:gap-4">
      <dt
        className={
          srOnlyLabel
            ? 'sr-only'
            : 'text-sm font-medium text-muted-foreground'
        }
      >
        {label}
      </dt>
      <dd className="min-w-0 break-words text-base">{children}</dd>
    </div>
  );
}

type TrackerLookupOutcome =
  | { status: 'loading' }
  | { status: 'found'; data: TrackedTx; chain: ChainId }
  | { status: 'not-found'; note?: string }
  | { status: 'error'; reason: string }
  | { status: 'unsupported'; reason: string }
  | { status: 'malformed' };

// Lane P2-B (F30): a hash's shape says which chains it can belong
// to, before any network call — a 64-hex hash is shared by Bitcoin,
// Litecoin, Dogecoin, TRON and TON, a 0x-prefixed one is EVM-shaped,
// and an 87–88 character base58 string is a Solana signature.
// Anything else is not a transaction hash at all, and no refetch can
// fix it (so it gets no Retry). The shape is the tracker's own
// classification (hashShape), so the screen and the lookup agree.
function hashChainHint(id: string): 'btc' | 'eth' | 'sol' | null {
  const shape = hashShape(id);
  if (shape === 'utxo') return 'btc';
  if (shape === 'evm') return 'eth';
  if (shape === 'sol') return 'sol';
  return null;
}

// The public explorers for a hash whose shape names its chain(s). A
// 64-hex hash is shared by Bitcoin, Litecoin, Dogecoin, TRON and TON
// — no single explorer is right, so every candidate is offered and
// none is guessed: a Litecoin or Dogecoin hash used to get a dead
// Bitcoin explorer link (T1-3). A 0x hash is the same shape of
// problem one level down — it is EVM-shaped, not Ethereum-shaped,
// so it gets every EVM chain's explorer, each labelled with its
// chain (V-4): a Base or Arbitrum hash used to get one Ethereum
// Blockscout link that 404s. The candidates come from chains.ts's
// historyExplorerBase, so a chain added there gains its link here
// with no second list to drift. The 22 links render behind a
// disclosure, not inline (1B-F11). In devnet mode there is only one
// EVM test network with an explorer — Sepolia — so the hash gets
// that one link, never a mainnet one. A Solana signature gets
// Solscan. An unshaped hash has no explorer to link to, and Track
// is the way to try other chains.
function explorerUrlsFor(
  id: string,
  devnet: boolean,
): ReadonlyArray<{ label: string; url: string }> {
  if (/^[0-9a-fA-F]{64}$/.test(id)) {
    return [
      { label: 'Bitcoin', url: `https://mempool.space/tx/${encodeURIComponent(id)}` },
      { label: 'Litecoin', url: `https://litecoinspace.org/tx/${encodeURIComponent(id)}` },
      { label: 'Dogecoin', url: `https://dogechain.info/tx/${encodeURIComponent(id)}` },
      { label: 'TRON', url: `https://tronscan.org/#/transaction/${encodeURIComponent(id)}` },
      { label: 'TON', url: `https://tonviewer.com/transaction/${encodeURIComponent(id)}` },
    ];
  }
  if (/^0x[0-9a-fA-F]{64}$/.test(id)) {
    if (devnet) {
      return [
        { label: 'Sepolia', url: `https://eth-sepolia.blockscout.com/tx/${encodeURIComponent(id)}` },
      ];
    }
    return SUPPORTED_CHAINS.filter(
      (chain) => chainConfig(chain).historyExplorerBase !== undefined,
    ).map((chain) => {
      const config = chainConfig(chain);
      return {
        label: config.displayName,
        url: `${config.historyExplorerBase as string}/tx/${encodeURIComponent(id)}`,
      };
    });
  }
  if (/^[1-9A-HJ-NP-Za-km-z]{87,88}$/.test(id)) {
    return [
      { label: 'Solana', url: `https://solscan.io/tx/${encodeURIComponent(id)}` },
    ];
  }
  return [];
}

export function TransactionDetailScreen() {
  const { id } = useParams<{ id: string }>();
  const { history, refreshHistory, devnetEnabled, xpubs, addresses } =
    useWallet();
  // Deep Audit 2 (C-F2): the row that linked here may carry the
  // transaction in router state (see TxRow) — read once, at the top,
  // like every other hook.
  const location = useLocation();
  const [check, setCheck] = useState<HistoryCheck | null>(null);
  const checkPromiseRef = useRef<Promise<HistoryCheck> | null>(null);
  // P0-6: the not-found state used to be a dead end even for a real,
  // confirmed hash. Once the wallet-history check is done and the
  // hash is not in it, the same public-indexer lookup Track uses runs
  // here and a found transaction renders Track's own result card.
  // Lane P2-B (F30): the lookup is now the any-chain lookup — a 0x
  // hash is tried on every Blockscout chain, a 64-hex hash on BTC,
  // TRON, Litecoin and Dogecoin — with the devnet flag Track passes,
  // so a devnet hash resolves here too instead of 404ing on mainnet.
  const [lookup, setLookup] = useState<TrackerLookupOutcome | null>(null);
  const [retryNonce, setRetryNonce] = useState(0);
  const lookupKeyRef = useRef<string | null>(null);
  // Lane B (history lag, 2026-12-08): a transaction on a watched
  // wallet, found in that wallet's own history (see the effect below).
  // It renders through the same `found` card as a context-history hit.
  const [watchFound, setWatchFound] = useState<{
    tx: AdapterTx;
    chain: ChainId;
  } | null>(null);
  const watchKeyRef = useRef<string | null>(null);
  // T1-2: the hash in the URL can change without a remount (Back /
  // Forward, direct URL edit). Remember the last hash so the mount
  // effect below can drop the previous hash's check/lookup instead of
  // painting them under the new hash's "Transaction hash" for a frame.
  const prevIdRef = useRef<string | undefined>(id);

  function handleRetry(): void {
    // Re-run both checks: the mount refresh (reset its cached promise
    // so it really refetches) and the indexer lookup (via retryNonce).
    checkPromiseRef.current = null;
    setCheck(null);
    setLookup(null);
    setWatchFound(null);
    watchKeyRef.current = null;
    setRetryNonce((nonce) => nonce + 1);
  }

  useEffect(() => {
    let active = true;

    // T1-2: a new hash drops the previous hash's check/lookup and
    // refetches — the lookup effect below is keyed to id, but without
    // this reset the old result paints under the new "Transaction hash".
    if (prevIdRef.current !== id) {
      prevIdRef.current = id;
      checkPromiseRef.current = null;
      setCheck(null);
      setLookup(null);
      setWatchFound(null);
      watchKeyRef.current = null;
    }

    // Reuse the mount refresh during Strict Mode effect replays and rerenders.
    if (checkPromiseRef.current === null) {
      checkPromiseRef.current = (async (): Promise<HistoryCheck> => {
        let refreshFailed = false;

        try {
          // Lane 3C: forced — the lookup is an explicit ask for this
          // hash, and a non-forced refresh would no-op on a
          // fresh-cached chain.
          await refreshHistory({ force: true });
        } catch {
          refreshFailed = true;
        }

        return {
          checkedAt: new Date(),
          refreshFailed,
        };
      })();
    }

    void checkPromiseRef.current.then((result) => {
      if (active) setCheck(result);
    });

    return () => {
      active = false;
    };
  }, [id, refreshHistory, retryNonce]);

  const contextFound = (() => {
    if (!id) return null;
    // Deep Audit 2 (C-F2): the row that linked here already holds
    // the transaction — in watch-only-only state the list renders
    // from the direct-fetch history, which this screen never
    // consults, so the detail used to say "Not in loaded history"
    // about a row the user just saw. The link carries the row
    // (TxRow state); it wins when its hash matches the URL, and the
    // context-history lookup below stays the fallback for direct
    // visits and refreshes.
    const carried = location.state as
      | { tx?: AdapterTx; chain?: ChainId }
      | null;
    if (
      carried !== null &&
      typeof carried === 'object' &&
      carried.tx?.hash === id &&
      typeof carried.chain === 'string'
    ) {
      return { tx: carried.tx, chain: carried.chain as ChainId };
    }
    // Lane J: look up the hash on every history-verified chain, not
    // just the original four. refreshHistory loads history for all of
    // these (SOL, LTC and DOGE included), and transaction-history.tsx
    // already lists the same set — a Dogecoin transaction in loaded
    // history used to report "not in the loaded history" here.
    for (const chain of availableFor('history')) {
      const tx = history[chain]?.txs.find((candidate) => candidate.hash === id);
      if (tx) return { tx, chain };
    }
    return null;
  })();

  // Lane B (history lag, 2026-12-08): the watched wallets' histories
  // are the targets the Activity screen's direct fetch reads — one
  // derived address per chain that has a watch-only entry. Memoised
  // on the wallet values (the transaction-history signature pattern),
  // not the context object identities, so the effect below does not
  // re-run on every provider update.
  const watchedHistoryTargets = useMemo(() => {
    const targets: Array<{ chain: ChainId; address: string }> = [];
    for (const chain of availableFor('history')) {
      if ((xpubs?.[chain] ?? null) === null) continue;
      const address = addresses?.[chain]?.[0]?.address;
      if (address) targets.push({ chain, address });
    }
    return targets;
  }, [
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
  ]);

  // The hit, wherever it came from: router state or context history
  // above, or a watched wallet's own history below. The lookup effect
  // and the render both read this one value, so a watched hit renders
  // the full in-history card instead of the indexer's
  // "not in this wallet's loaded history" note.
  const found = contextFound ?? watchFound;

  // Lane B (history lag): the context history above follows the vault
  // address when a vault exists, so a watched wallet's transaction is
  // never in it — the detail page used to report "not in this
  // wallet's loaded history" for a receipt the Activity list already
  // shows. When the hash is not in context history, ask each watched
  // wallet's own history (the same tracker read the Activity screen's
  // direct fetch uses) before the any-chain indexer lookup below
  // labels it. Runs once per hash; a miss leaves `found` null and the
  // indexer lookup still runs.
  useEffect(() => {
    if (check === null || contextFound !== null || !id) return;
    const key = `${id}:${retryNonce}`;
    if (watchKeyRef.current === key) return;
    watchKeyRef.current = key;
    if (watchedHistoryTargets.length === 0) return;
    let cancelled = false;
    void (async () => {
      try {
        const [{ ensureAdapters, ensureDevnetAdapters }, tracker] =
          await Promise.all([
            import('../state/wallet-context'),
            import('../wallet/tracker'),
          ]);
        if (cancelled) return;
        await (devnetEnabled === true
          ? ensureDevnetAdapters()
          : ensureAdapters());
        if (cancelled) return;
        const settled = await Promise.all(
          watchedHistoryTargets.map(async (target) => {
            try {
              const result = await tracker.getRecentActivity(
                target.chain,
                target.address,
                25,
                { devnet: devnetEnabled === true },
              );
              if (result.status !== 'ok') return null;
              const tx = result.data.find(
                (candidate) => sameHash(candidate.hash, id),
              );
              return tx ? { tx, chain: target.chain } : null;
            } catch {
              return null;
            }
          }),
        );
        if (cancelled) return;
        const hit = settled.find((entry) => entry !== null) ?? null;
        if (hit !== null) setWatchFound(hit);
      } catch {
        // No watched hit — the indexer lookup below still runs.
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [check, contextFound, id, retryNonce, devnetEnabled, watchedHistoryTargets]);

  useEffect(() => {
    if (check === null || found !== null || !id) return;
    const key = `${id}:${retryNonce}`;
    if (lookupKeyRef.current === key) return;
    lookupKeyRef.current = key;
    const hint = hashChainHint(id);
    if (hint === null) {
      setLookup({ status: 'malformed' });
      return;
    }
    let cancelled = false;
    setLookup({ status: 'loading' });
    void (async () => {
      // TON needs an account address, so it is not tried here — its
      // lookup lives on Track, linked below with the hash carried
      // along. Solana has no lookup yet (the tracker says so), and
      // that outcome renders its own honest panel below.
      const result = await lookupTransactionAnyChain(id, {
        devnet: devnetEnabled === true,
      });
      if (cancelled) return;
      if (result.status === 'ok') {
        setLookup({ status: 'found', data: result.data, chain: result.chain });
      } else if (result.status === 'not-found') {
        setLookup({ status: 'not-found', note: result.note });
      } else if (result.status === 'unsupported') {
        setLookup({ status: 'unsupported', reason: result.reason });
      } else {
        setLookup({ status: 'error', reason: result.reason });
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [check, found, id, retryNonce, devnetEnabled]);

  // P0-6: the Track link carries the hash (and the chain its shape
  // names, so Track opens on the right network); the explorer links
  // go to the public explorers for that shape. Computed once, so
  // the render below stays readable.
  const trackHref = (() => {
    if (id === undefined) return '/track';
    const hint = hashChainHint(id);
    const params = new URLSearchParams();
    if (hint !== null) params.set('chain', hint);
    params.set('hash', id);
    return `/track?${params.toString()}`;
  })();
  const explorerUrls = id === undefined ? [] : explorerUrlsFor(id, devnetEnabled === true);

  // Iteration 35: a malformed hash needs no network and cannot
  // be in loaded history, so its verdict renders immediately
  // instead of after the forced history refresh (named only at
  // about 17 s live). A Solana signature still waits for the
  // history check: it can be a real row in loaded history.
  const shownLookup: TrackerLookupOutcome | null =
    id !== undefined && hashShape(id) === null
      ? { status: 'malformed' }
      : lookup;

  return (
    // Desktop layout (desktop-layout-v2): the detail lays out in two
    // columns at lg (the wrapper below), so the outer cap no longer
    // constrains it there. Below lg it stays a single max-w-2xl
    // column, so the mobile layout is untouched.
    <div className="mx-auto w-full max-w-2xl px-4 py-8 text-foreground lg:max-w-none">
      <header className="mb-6">
        <Link
          to="/transactions"
          className="inline-flex min-h-11 items-center text-base font-medium text-link hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
        >
          Activity
        </Link>
        <PageHeader title="Transaction" className="mt-3" />
      </header>

      {check?.refreshFailed && (
        <p
          role="alert"
          className="mb-4 rounded-flat border border-warning-border bg-warning-surface p-4 text-base text-warning-text"
        >
          Partial — loaded history only.
        </p>
      )}

      {found ? (
        // S1 (single-column stacked): the detail lists read as one
        // continuous card at every width - no two-column split.
        <div className="divide-y divide-border overflow-hidden rounded-flat-lg border border-border bg-card">
          <dl className="divide-y divide-border">
            <DetailRow label="Chain">
              {/* V-3: devnet-aware, as asset-detail's networkLabel is —
                  a Sepolia transaction used to read "Ethereum mainnet".
                  The mainnet suffix is skipped when the display name
                  already ends in "Mainnet" ("OP Mainnet mainnet"). */}
              {(() => {
                if (devnetEnabled === true) {
                  const devnetConfig = devnetChainConfigOrUndefined(found.chain);
                  return devnetConfig !== undefined
                    ? devnetConfig.devnetName
                    : `${chainConfig(found.chain).displayName} test network`;
                }
                const displayName = chainConfig(found.chain).displayName;
                return /mainnet$/i.test(displayName)
                  ? displayName
                  : `${displayName} mainnet`;
              })()}
            </DetailRow>

            <DetailRow label="Direction">
              <span className="capitalize">
                {directionLabel(found.tx.direction)}
              </span>
            </DetailRow>

            <DetailRow label="Amount">
              <span className="font-semibold tabular-nums">
                {formatNativeWithSymbol(
                  found.tx.amountBaseUnits,
                  CHAIN_DECIMALS[found.chain],
                  chainConfig(found.chain).symbol,
                )}
              </span>
            </DetailRow>

            <DetailRow label="Counterparty">
              {found.tx.counterparty ? (
                <span className="flex items-start justify-between gap-3">
                  <span className="min-w-0 break-all font-mono">{found.tx.counterparty}</span>
                  <CopyButton value={found.tx.counterparty} label="Copy counterparty address" />
                </span>
              ) : (
                '—'
              )}
            </DetailRow>
          </dl>

          <dl className="divide-y divide-border">
            <DetailRow label="Date">
              {formatTransactionDate(found.tx.timestamp)}
            </DetailRow>

            <DetailRow label="Status">
              <div aria-live="polite">
                <p
                  className={`font-medium ${STATUS_CLASSES[found.tx.status]}`}
                >
                  {found.tx.status.charAt(0).toUpperCase() + found.tx.status.slice(1)}
                </p>
                <p className="mt-2 text-sm text-muted-foreground">
                  <CheckedAt check={check} />
                </p>
              </div>
            </DetailRow>

            <DetailRow label="Hash">
              <span className="flex items-start justify-between gap-3">
                <span className="min-w-0 break-all font-mono">{found.tx.hash}</span>
                <CopyButton value={found.tx.hash} label="Copy transaction hash" />
              </span>
            </DetailRow>

            {found.tx.explorerUrl && (
              <DetailRow label="Explorer" srOnlyLabel>
                <a
                  href={found.tx.explorerUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex min-h-11 items-center font-medium text-link hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
                >
                  View on explorer
                {/* Iter65: a new-tab link did not say so. */}
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              </DetailRow>
            )}
          </dl>
        </div>
      ) : shownLookup !== null && shownLookup.status === 'found' ? (
        // P0-6: a real hash resolves here now, via the same public-
        // indexer lookup Track uses — the transaction is shown with
        // its on-chain status instead of the "unknown" dead end.
        <div className="space-y-4">
          <p className="text-sm text-muted-foreground">
            {devnetEnabled === true
              ? `Found on ${chainConfig(shownLookup.chain).displayName} test network — not in your history.`
              : `Found on ${chainConfig(shownLookup.chain).displayName} — not in your history.`}
          </p>
          <TransactionDetails
            data={shownLookup.data}
            chain={shownLookup.chain}
            checkedAt={checkedAtLabel(shownLookup.data.fetchedAt)}
          />
        </div>
      ) : (
        <section className="rounded-flat-lg border border-border bg-card p-5">
          <div>
            <p>
              Not in loaded history.
            </p>
            <dl className="mt-3 space-y-1">
              <dt className="sr-only">Hash</dt>
              <dd className="break-all">
                <code className="text-sm">{id ?? 'No hash'}</code>
              </dd>
            </dl>
            {shownLookup !== null && shownLookup.status === 'loading' && (
              <div className="mt-4">
                <BawaLoading label="Loading…" />
              </div>
            )}
            {shownLookup !== null && shownLookup.status === 'error' && (
              <p role="alert" className="mt-4 text-base text-ink">
                {`Unavailable: ${humanReasonMessage(shownLookup.reason, 'track')}`}
              </p>
            )}
            {shownLookup !== null && shownLookup.status === 'unsupported' && (
              <p className="mt-4 text-sm text-muted-foreground">
                {humanReasonMessage(shownLookup.reason, 'track')}
              </p>
            )}
            {shownLookup !== null && shownLookup.status === 'not-found' && (
              <>
                {shownLookup.note !== undefined && (
                  <p className="mt-4 text-sm text-muted-foreground">
                    {shownLookup.note}
                  </p>
                )}
                {id !== undefined && hashShape(id) === 'utxo' && (
                  <p className="mt-4 text-sm text-muted-foreground">
                    Could be TON — Track needs the account too.
                  </p>
                )}
              </>
            )}
            {shownLookup !== null && shownLookup.status === 'malformed' && (
              <p className="mt-4 text-sm text-muted-foreground">
                Not a transaction hash. Check it.
              </p>
            )}
          </div>
          <div>
            <p className="mt-3 text-sm text-muted-foreground lg:mt-0">
              {shownLookup?.status !== 'malformed' && (
              <CheckedAt
                check={check}
                lookupPending={shownLookup?.status === 'loading'}
              />
            )}
            </p>
            {/* P0-6: the dead end is gone. Look it up on Track (the
                hash rides along, with the chain its shape names), check
                the explorer, or retry both checks — except for a
                malformed hash, where a refetch cannot succeed, and an
                unsupported one (Solana), where no lookup exists yet
                to retry. The explorer links stay for unsupported:
                they are the way forward there. */}
            {shownLookup !== null && shownLookup.status !== 'loading' && (
              <div className="mt-5 flex flex-wrap items-center gap-3">
                <Link
                  to={trackHref}
                  className="inline-flex min-h-11 items-center text-base font-medium text-link hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
                >
                  Track
                </Link>
                {shownLookup.status !== 'malformed' &&
                  explorerUrls.length > 0 &&
                  explorerUrls.length <= 5 &&
                  explorerUrls.map((explorer) => (
                    <a
                      key={explorer.url}
                      href={explorer.url}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex min-h-11 items-center text-base font-medium text-link hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
                    >
                      {explorer.label}
                    <span className="sr-only"> (opens in a new tab)</span>
                    </a>
                  ))}
                {shownLookup.status !== 'malformed' && explorerUrls.length > 5 && (
                  // 1B-F11: a 0x hash could belong to any of the 21 EVM
                  // chains with an explorer, so the links collapse
                  // behind a disclosure instead of flooding the panel
                  // with 21 links for one hash.
                  <details>
                    <summary className="min-h-11 cursor-pointer py-3 text-base font-medium text-link hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4">
                      {`Explorers (${explorerUrls.length})`}
                    </summary>
                    <div className="mt-3 flex flex-wrap items-center gap-3">
                      {explorerUrls.map((explorer) => (
                        <a
                          key={explorer.url}
                          href={explorer.url}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex min-h-11 items-center text-base font-medium text-link hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
                        >
                          {explorer.label}
                        <span className="sr-only"> (opens in a new tab)</span>
                        </a>
                      ))}
                    </div>
                  </details>
                )}
                {shownLookup.status !== 'malformed' &&
                  shownLookup.status !== 'unsupported' && (
                    <Button type="button" variant="secondary" onClick={handleRetry}>
                      Retry
                    </Button>
                  )}
              </div>
            )}
          </div>
        </section>
      )}
    </div>
  );
}
