// Price-alert checker (repo-survey follow-through, Lane 3).
//
// Mounted by useLivePrices (dashboard, asset list) and by the asset
// detail screen, so it runs on every money screen the app already
// keeps a live price feed on. It adds NO network call of its own:
// it evaluates the alerts against the prices those screens already
// fetch (CoinGecko, ~60 s refresh) and notifies in-app (toast) and,
// where the user allowed it, via the Notification API.
//
// The check reads the alerts fresh from localStorage on every run
// and persists the evaluated list — the screen and the checker never
// share React state, so an alert created on the Price alerts screen
// is picked up by the next price refresh on any screen, and a firing
// is never lost when the user navigates away. StrictMode double
// effects are harmless: a firing is recorded (lastNotifiedSide) in
// the same write that notifies, so the second run sees nothing new
// to fire.

import { useEffect, useRef } from 'react';
import { toast } from '../ui/components/toast';
import {
  evaluatePriceAlerts,
  formatUsdAmount,
  priceAlertTargetLabel,
  priceUsdForEntry,
  readPriceAlerts,
  writePriceAlerts,
  type FiredPriceAlert,
} from '../wallet/price-alerts';
import type { PricesState, PriceMap } from '../wallet/prices';
import { tokenKey } from '../wallet/tokens';
import type { TokenPriceMap } from '../wallet/token-prices';

export type NotificationPermissionState =
  | NotificationPermission
  | 'unsupported';

/** The browser Notification permission, or 'unsupported' where the
    API does not exist (tests, old browsers, insecure contexts). */
export function getNotificationPermission(): NotificationPermissionState {
  try {
    if (typeof globalThis.Notification === 'undefined') return 'unsupported';
    return globalThis.Notification.permission;
  } catch {
    return 'unsupported';
  }
}

/**
 * Ask for browser notifications. Call only from a user gesture (the
 * "Enable browser notifications" button on the Price alerts screen)
 * — browsers ignore or penalise permission prompts fired on load.
 * Returns the resulting permission, or 'unsupported'.
 */
export async function requestNotificationPermission(): Promise<NotificationPermissionState> {
  try {
    if (typeof globalThis.Notification === 'undefined') return 'unsupported';
    if (globalThis.Notification.permission === 'granted') return 'granted';
    if (globalThis.Notification.permission === 'denied') return 'denied';
    return await globalThis.Notification.requestPermission();
  } catch {
    return 'unsupported';
  }
}

function notificationMessage(fired: FiredPriceAlert): string {
  return (
    `${priceAlertTargetLabel(fired.alert.target)} is ` +
    `${fired.alert.direction === 'above' ? 'above' : 'below'} ` +
    `${formatUsdAmount(fired.alert.thresholdUsd)} — now ` +
    `${formatUsdAmount(fired.priceUsd)}`
  );
}

/**
 * Notify one fired alert: always in-app (a toast that stays until
 * dismissed — a 4-second toast is too easy to miss for a price move
 * the user asked to be told about), plus a system notification where
 * the user granted permission. Never throws: a failed Notification
 * constructor must not break the price feed.
 */
export function notifyPriceAlert(fired: FiredPriceAlert): void {
  const message = notificationMessage(fired);
  toast.success(message, { durationMs: 0 });
  try {
    if (
      typeof globalThis.Notification !== 'undefined' &&
      globalThis.Notification.permission === 'granted'
    ) {
      // 1B-F16: tag per alert, so a repeat notification for the same
      // alert replaces the previous one instead of stacking.
      new globalThis.Notification('Bawa price alert', {
        body: message,
        tag: `bawa-price-alert-${fired.alert.id}`,
      });
    }
  } catch {
    // The toast above already carried the alert.
  }
}

/**
 * One evaluation pass over the stored alerts against the given price
 * states. Pure except for storage + notify: reads, evaluates,
 * persists (only when something changed), notifies each firing.
 * Returns the fired alerts, so tests and callers can assert on them
 * without spying on storage.
 */
export function checkPriceAlerts(
  pricesState: PricesState,
  tokenPricesState: { status: PricesState['status']; entries: TokenPriceMap },
  nowMs: number,
  notify: (fired: FiredPriceAlert) => void = notifyPriceAlert,
): FiredPriceAlert[] {
  if (pricesState.status !== 'ready' && tokenPricesState.status !== 'ready') {
    return [];
  }
  const alerts = readPriceAlerts();
  if (alerts.length === 0) return [];
  const priceEntries: PriceMap = pricesState.entries;
  const { fired, next } = evaluatePriceAlerts(
    alerts,
    (target) =>
      target.kind === 'native'
        ? priceUsdForEntry(priceEntries[target.chain], nowMs)
        : priceUsdForEntry(
            tokenPricesState.entries[tokenKey(target.chain, target.contract)],
            nowMs,
          ),
    nowMs,
  );
  const changed = next.some((entry, index) => entry !== alerts[index]);
  if (changed) {
    writePriceAlerts(next);
  }
  for (const entry of fired) {
    notify(entry);
  }
  return fired;
}

/**
 * Run the check whenever either price feed lands new entries.
 * Mounted in useLivePrices and in the asset detail screen — never
 * anywhere else, and never with its own fetch.
 */
export function usePriceAlertCheck(
  pricesState: PricesState,
  tokenPricesState: { status: PricesState['status']; entries: TokenPriceMap },
): void {
  const statesRef = useRef({ pricesState, tokenPricesState });
  statesRef.current = { pricesState, tokenPricesState };
  useEffect(() => {
    const { pricesState: prices, tokenPricesState: tokenPrices } =
      statesRef.current;
    checkPriceAlerts(prices, tokenPrices, Date.now());
    // Re-run when the entries change — that is the ~60 s price
    // refresh landing, and the only moment a crossing can appear.
  }, [pricesState.entries, tokenPricesState.entries]);
}
