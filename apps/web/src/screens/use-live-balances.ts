/**
 * Live balances (watch-only display programme, 2026-11-28): balances
 * refresh once on mount and then on a ~45 s poll while a portfolio
 * screen is mounted — the 30–60 s cadence the polling guide
 * recommends for token balances and portfolio values — plus a
 * refresh when the tab becomes visible again. Prices already poll on
 * ~60 s (use-live-prices); this is the balances half. No websocket,
 * no push service: Bawa has no backend and no keys in the browser.
 * Polling pauses while the tab is hidden. The mount fetch is what
 * keeps token gaps item 6 (a wallet added after boot shows its
 * balances with no reload or manual refresh) now that the import
 * flow itself issues no network requests.
 *
 * Lane 3C (§72 performance recovery): the poll no longer fires
 * refreshHistory on every portfolio-screen mount and tick — history
 * refreshes on its own schedule now (after balances at boot; on
 * Activity open). History no longer rides the balances' critical
 * path, and the dashboard settle is never behind indexer calls.
 *
 * Lane B (history lag, 2026-12-08): that decoupling left portfolio
 * screens with no history refresh at all after boot — a receipt
 * mined after boot never reached Home Recent Activity, however long
 * the user waited, while the balance updated within one tick. The
 * poll below now fires a non-forced refreshHistory after each
 * balance pass settles (never on the mount tick, which the boot
 * effect owns, and never before balances settle), so history rides
 * the same 45 s cadence without ever blocking the dashboard settle;
 * the TTL skip keeps a quiet portfolio at zero extra indexer calls.
 *
 * The poll re-runs the refreshers, which is also the bounded
 * auto-retry for failed fetches: a chain that 429'd on load recovers
 * on the next tick, and its last-good value stays visible meanwhile
 * (stale) — a failed fetch never silently counts as $0.
 */
import { useEffect, useRef } from 'react';
import { useWallet } from '../state/wallet-context';

export const BALANCE_POLL_INTERVAL_MS = 45_000;

export function useLiveBalances(enabled = true): void {
  const { refreshBalances, refreshTokenBalances, refreshHistory } =
    useWallet();
  const refreshRef = useRef({
    refreshBalances,
    refreshTokenBalances,
    refreshHistory,
  });
  useEffect(() => {
    refreshRef.current = {
      refreshBalances,
      refreshTokenBalances,
      refreshHistory,
    };
  });
  // Lane V (still-open programme, 2026-11-30): never overlap refresh
  // passes. A pass over all balance chains takes ~5 s per 4-slot
  // round through the shared limiter (first-pass timeout), so on a
  // slow or dead network one pass runs far longer than the 45 s poll
  // interval — and every new pass bumps every chain's request counter
  // (orphaning the previous pass's late results) and resets
  // not-last-good rows to loading. Measured in headless Chromium
  // with every external request hanging: without this guard all 44
  // rows stayed loading for the full 220 s observation window while
  // the request count grew past 1,000. A tick that lands while a
  // refresh is still running is skipped; the next tick after the
  // pass settles runs the fresh pass, so a slow chain still recovers
  // on the following tick instead of never settling at all.
  const inFlightRef = useRef<Promise<void> | null>(null);
  // Lane B (history lag, 2026-12-08): whether the mount tick has run.
  // The boot effect already refreshes history after balances, so the
  // mount tick must not fire a second concurrent pass over the same
  // chains (their cache rows have not landed yet, so the TTL skip
  // could not dedupe it). Later ticks own the history refresh.
  const didMountTickRef = useRef(false);
  useEffect(() => {
    if (!enabled) return;
    const tick = () => {
      if (typeof document !== 'undefined' && document.hidden) return;
      if (inFlightRef.current !== null) return;
      const {
        refreshBalances: runBalances,
        refreshTokenBalances: runTokens,
        refreshHistory: runHistory,
      } = refreshRef.current;
      const isMountTick = !didMountTickRef.current;
      didMountTickRef.current = true;
      const done = Promise.allSettled([runBalances?.(), runTokens?.()]).then(
        () => {
          // Lane B: history refreshes on the same live cadence as the
          // balances, after the balance pass settles — never on its
          // critical path, so the dashboard settle is never behind
          // indexer calls (the Lane 3C rule this keeps). Non-forced:
          // within the 10-min cache TTL the per-chain skip makes this
          // a no-op, so a quiet portfolio costs no extra indexer
          // calls; a receipt mined after boot reaches Home Recent
          // Activity within one TTL window even when the balance did
          // not move (a token receipt), and the balance-change
          // trigger in wallet-context covers the prompt native case.
          if (!isMountTick && runHistory !== undefined) {
            void runHistory().catch(() => {});
          }
        },
      );
      inFlightRef.current = done;
      void done.finally(() => {
        if (inFlightRef.current === done) inFlightRef.current = null;
      });
    };
    // Fetch on mount, not only on the 45 s tick: a screen that
    // shows balances fetches them when it appears.
    tick();
    const interval = setInterval(tick, BALANCE_POLL_INTERVAL_MS);
    const onVisibilityChange = () => {
      if (!document.hidden) tick();
    };
    document.addEventListener('visibilitychange', onVisibilityChange);
    return () => {
      clearInterval(interval);
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, [enabled]);
}
