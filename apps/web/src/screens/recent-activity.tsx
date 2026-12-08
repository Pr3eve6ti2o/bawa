import { Link } from 'react-router';
import { useWallet } from '../state/wallet-context';
import type { ChainId } from '../engine/boundary';
import { availableFor, chainConfig } from '../wallet/chains';
import { Button } from '../ui/components/button';
import { Skeleton } from '../ui/components/skeleton';
import { TxRow } from './tx-row';

/**
 * Recent activity — the real per-chain transaction history, extracted
 * verbatim from the dashboard Activity tab (Lane F, 2026-11-20) so the
 * dashboard can show it beside the asset list on desktop widths without
 * rendering a duplicate feed. P1 item 6 removed the Activity tab
 * itself (the one Activity destination is /transactions now); this
 * desktop column is the only inline rendering left, and only one
 * instance is ever visible at a time.
 *
 * The list is capped (1B-F08): a dashboard preview shows the latest
 * few rows, never all ~425; the full list lives at /transactions
 * (the "See all" link in the header).
 */
export const RECENT_ACTIVITY_ROW_LIMIT = 10;
export function RecentActivity({
  limit = RECENT_ACTIVITY_ROW_LIMIT,
  hideBalance,
  chains: chainsFilter,
}: {
  limit?: number;
  /**
   * Lane C (H-02): the dashboard's live eye-toggle state — the
   * amounts mask with the hero instead of leaking beside it. The
   * TxRow default (stored value) covers every other caller.
   */
  hideBalance?: boolean;
  /**
   * Lane C (F-01): the viewed wallet's chains (the dashboard hero
   * switcher's partition). Without it the rail always showed the
   * union of every watched wallet's history — viewing a $0.00 BTC
   * wallet still showed the first wallet's 16 ETH transactions.
   * When given, only those chains' rows (and their loading /
   * failure lines) render; the counts read against the filtered
   * set, never the full 30.
   */
  chains?: readonly ChainId[];
} = {}) {
  const { history, refreshHistory, vaultState } = useWallet();
  // While the vault is locked there is no derived address in state, so
  // a history refetch can only fail again with no-address (see
  // refreshHistory in state/wallet-context) — the same dead-Retry
  // mechanism as the balance rows. The per-chain Retry is suppressed
  // while locked and no Retry is offered: the hero's Unlock is the one
  // action while locked (S2-03), so this section names the lock only.
  // 'no-vault' keeps its Retry: a watch-only xpub address can still
  // load history. A chain whose own reason is no-address has no Retry
  // either — with no address to fetch for, a refetch cannot run.
  const isLocked = vaultState === 'locked';

  // `history` is optional-chained throughout: the dashboard tests mock a
  // wallet without history for the Tokens view, and the old dashboard
  // never read history there. A missing history reads as "no activity",
  // never a crash. The real provider always supplies it.

  return (
    <section aria-label="Activity" className="space-y-3">
      {/* H1 (S1 H7): the one Activity destination lives here now —
          the Assets header's ghost "Activity" control is gone, so a
          navigation link no longer masquerades as a filter. */}
      <div className="flex items-center justify-between gap-3">
        <h2 className="font-semibold text-panel-text">Recent activity</h2>
        <Link
          to="/transactions"
          className="inline-flex min-h-11 items-center text-sm font-semibold text-ink underline underline-offset-4"
        >
          See all
        </Link>
      </div>

      {(() => {
        // Lane C (F-01): a viewed-wallet filter narrows the chain
        // set itself — rows, loading, settled counts and failure
        // lines all read against the filtered set, so a BTC view
        // counts "Checked 1 of 1 chains", never "of 30". An empty
        // intersection (a wallet with no history-capable chain)
        // reads as loaded-empty, never as a bare header.
        const allHistoryChains = availableFor('history');
        const chains =
          chainsFilter === undefined
            ? allHistoryChains
            : allHistoryChains.filter((chain) => chainsFilter.includes(chain));

        const timestampMs = (timestamp: number | string | null | undefined) => {
          if (timestamp == null) return null;

          const value =
            typeof timestamp === 'number' && timestamp < 1_000_000_000_000
              ? timestamp * 1000
              : timestamp;
          const time = new Date(value).getTime();

          return Number.isFinite(time) ? time : null;
        };

        const rows = chains
          .flatMap((chain) =>
            (history?.[chain]?.txs ?? []).map((tx) => ({ chain, tx })),
          )
          .sort(
            (a, b) =>
              (timestampMs(b.tx.timestamp) ?? 0) -
              (timestampMs(a.tx.timestamp) ?? 0),
          );

        const loading = chains.some(
          (chain) => history?.[chain]?.status === 'loading',
        );

        // Item 7 (b): same counted wait as /transactions — chains that
        // already settled are named, so the 15–20 s history wait reads
        // as progress, not a stuck spinner.
        const settledCount = chains.filter(
          (chain) =>
            history?.[chain] !== undefined &&
            history[chain].status !== 'loading',
        ).length;

        const unavailableChains = chains.filter(
          (chain) =>
            (history?.[chain]?.status === 'unavailable' ||
              history?.[chain]?.status === 'error') &&
            // 1B-F09: 'no-address' is not a failure — it is the initial
            // state for a chain with no address to fetch for, so it is
            // excluded here, as transaction-history.tsx excludes it
            // from failedChains. A chain that never tried must not be
            // named as unavailable.
            history?.[chain]?.reason !== 'no-address',
        );

        // The locked Unlock prompt (below) still needs the unfiltered
        // set: while locked every chain reads unavailable/no-address,
        // and the prompt — not a per-chain row — is what says so.
        const anyUnavailable = chains.some(
          (chain) =>
            history?.[chain]?.status === 'unavailable' ||
            history?.[chain]?.status === 'error',
        );

        // Merge decision (Lane C + marketing-fix, both tests kept): the
        // unavailable block renders when the wallet has activity, while
        // locked, or when any chain's history REALLY failed. 'no-address'
        // is not a failure — it is the initial state for every chain
        // (wallet-context.tsx:205-206: no fetch can run yet) — so a
        // fresh wallet whose only failed chain is 'no-address' shows
        // the empty state only, never a dead Retry (dashboard.test.tsx),
        // and a no-address chain never renders an "X history
        // unavailable" row at all (1B-F09). A failed fetch ('down' and
        // friends) is different: when every chain failed the
        // unavailable rows win over "No activity yet"
        // (text-spacing.test.tsx, Lane C). While locked the per-chain
        // text stays, with the locked notice below it — the vault must
        // open before any history can load at all.
        const hasActivity = rows.length > 0;
        // 1B-F08: the preview shows the latest few rows only; the full
        // list is one tap away at /transactions ("See all" above).
        // Detail+proportion programme: the dashboard passes a wider
        // limit (16) — the desktop rail is 26rem and the activity
        // column is the short one, so the preview earns more rows;
        // the default (10) is unchanged for every other caller and
        // for the tests that pin the constant.
        const visibleRows = rows.slice(0, limit);
        const showUnavailable =
          hasActivity ||
          isLocked ||
          unavailableChains.length > 0;

        // Lane C: "No activity yet" is earned only by a chain that
        // actually loaded (loaded/empty) with zero transactions. A
        // failed history is not an empty history — when every chain
        // failed, the unavailable rows below win. An absent record
        // (no history mocked/supplied at all) keeps the old "no
        // activity" reading: the real provider always supplies
        // history, so an absent record is a mock, not a failure.
        const anyLoaded =
          chains.length === 0 ||
          chains.some((chain) => {
            const status = history?.[chain]?.status;
            return (
              status === undefined ||
              status === 'loaded' ||
              status === 'empty'
            );
          });

        // Deep Audit 2 (A-F6): fast-path the empty case — when every
        // chain that has answered so far is empty and no rows exist
        // yet, the screen can already say "No activity yet" instead
        // of churning on the slowest chains. The counted line stays,
        // so the ongoing check is disclosed, and rows arriving later
        // replace the card as before.
        const settledEmpty =
          settledCount > 0 &&
          chains.every((chain) => {
            const entry = history?.[chain];
            if (entry === undefined || entry.status === 'loading') return true;
            return (
              (entry.status === 'loaded' || entry.status === 'empty') &&
              (entry.txs ?? []).length === 0
            );
          });

        return (
          <>
            {rows.length > 0 ? (
              <>
                {/* Lane 3C: cached rows are labelled, never passed off
                    as live — the same stale-marker language as the
                    failure block on /transactions. */}
                {chains.some((chain) => history?.[chain]?.stale === true) && (
                  <p className="text-sm text-panel-text-muted">
                    {chains.some((chain) => history?.[chain]?.refreshing === true)
                      ? 'Showing saved activity — refreshing…'
                      : 'Showing saved activity.'}
                  </p>
                )}
                <ul className="divide-y divide-panel-border overflow-hidden rounded-flat-lg border border-ink bg-paper">
                  {/*
                    Lane 2: the rows are the shared TxRow (direction tile,
                    counterparty, amount, date + status) — the old inline
                    row showed direction · symbol / amount / date with no
                    counterparty and no status word. The row's outer shape
                    is the list's own (padding, no border): the card +
                    dividers provide the container.
                  */}
                  {visibleRows.map(({ chain, tx }) => (
                    <TxRow
                      key={`${chain}:${tx.hash}`}
                      tx={tx}
                      chain={chain}
                      showChainSymbol
                      className="px-4 py-2"
                      hideBalance={hideBalance}
                    />
                  ))}
                </ul>
                {/* 1B-F08: the preview is capped — say so, and point at
                    the full list. */}
                {rows.length > limit && (
                  <p className="text-sm text-panel-text-muted">
                    {`Showing the latest ${limit} of ${rows.length} — `}
                    <Link
                      to="/transactions"
                      // Deep Audit 2 (E-F10): the footer link was
                      // 45x17px while the header link is 44px tall —
                      // same hit area on both now.
                      className="inline-flex min-h-6 items-center font-semibold text-ink underline underline-offset-4"
                    >
                      See all
                    </Link>
                  </p>
                )}
                {/* H1 (S1 H8): rows land per chain now (refreshHistory
                    merges each chain as it settles), so a list that is
                    still growing says so — the counted line used to
                    appear only while zero rows existed. */}
                {loading ? (
                  <p className="text-sm text-panel-text-muted">
                    {`Checked ${settledCount} of ${chains.length} chains…`}
                  </p>
                ) : null}
              </>
            ) : loading ? (
              settledEmpty ? (
                // Deep Audit 2 (A-F6): the fast empty path — every
                // chain that answered is empty, so the screen already
                // says so instead of waiting on the slowest chains.
                // The counted line stays, so the ongoing check is
                // disclosed; rows arriving later replace the card.
                <>
                  <div className="rounded-flat-lg border border-ink bg-paper p-4">
                    <p className="text-base font-semibold text-panel-text">No activity yet</p>
                    <p className="mt-1 text-sm text-panel-text-soft">
                      Transactions you send or receive will appear here.
                    </p>
                  </div>
                  <p className="text-sm text-panel-text-muted">
                    {`Checked ${settledCount} of ${chains.length} chains…`}
                  </p>
                </>
              ) : (
                // P0-6: the loading state was a plain bordered box with
                // no words (a Skeleton overflowed here first-hand, so a
                // bare div replaced it). The labelled Skeleton renders
                // the compact loader — spinner + dots + the line — inside
                // the box, so the wait is named.
                // The counter rides inside the loading card
                // (Skeleton children), not as a detached line below it.
                <Skeleton className="h-20 w-full" label="Loading recent activity…">
                  <p className="text-sm text-panel-text-muted">
                    {`Checked ${settledCount} of ${chains.length} chains…`}
                  </p>
                </Skeleton>
              )
            ) : anyLoaded ? (
              <div className="rounded-flat-lg border border-ink bg-paper p-4">
                <p className="text-base font-semibold text-panel-text">No activity yet</p>
                {/* C-6: the subline used to repeat the heading ("No
                    transactions yet."). It now says what will appear
                    here instead. */}
                <p className="mt-1 text-sm text-panel-text-soft">
                  Transactions you send or receive will appear here.
                </p>
              </div>
            ) : null}

            {/* Deep Audit 2 (A-F6): one collapsed line instead of a
                stack of full-width error cards — the per-chain names
                stay in the sentence (so "TON history unavailable"
                still reads), with a single Retry. */}
            {showUnavailable && unavailableChains.length > 0 ? (
              <div className="flex items-center justify-between gap-3 rounded-flat-lg border border-ink bg-paper px-4 py-3">
                <p className="text-sm text-panel-text-soft">
                  {`History incomplete — ${unavailableChains.map((chain) => `${chainConfig(chain).displayName} history unavailable`).join('; ')}.`}
                </p>
                {!isLocked && (
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => void refreshHistory({ force: true })}
                    size="sm"
                  >
                    Retry
                  </Button>
                )}
              </div>
            ) : null}
            {/* S2-03: the locked notice names the lock only — no
                second Unlock button. The hero above carries the
                dashboard's one Unlock action. */}
            {isLocked && anyUnavailable && (
              <div className="rounded-flat-lg border border-ink bg-paper px-4 py-3">
                <p className="text-sm text-panel-text-soft">Locked. Unlock above to see activity.</p>
              </div>
            )}
          </>
        );
      })()}
    </section>
  );
}
