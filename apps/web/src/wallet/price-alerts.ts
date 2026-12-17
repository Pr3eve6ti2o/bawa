// Price alerts V1 — FOREGROUND alerts (repo-survey follow-through,
// Lane 3; owner-named 24th UX point, DECISIONS.md §52).
//
// The wallet lets the user set a price alert on a held token and be
// notified when it crosses the threshold. The survey found no
// production-grade open-source price-alert implementation to adopt,
// so Bawa builds it — and V1 is foreground-only, honestly: there is
// no server to deliver a push while the app is closed, so an alert
// fires only while the app is open (see the limit note on the Price
// alerts screen and in the guide, CREATE-THIS-SPEC.md §15.3).
//
// How it works, and what it costs: NOTHING extra on the network.
// The checker evaluates alerts against the prices the wallet already
// fetches (CoinGecko, via usePrices / useTokenPrices, ~60 s refresh)
// — the same batched calls the dashboard, asset list and asset detail
// screens already make. No new endpoint, no new key, no background
// job. The checker is mounted by useLivePrices and by the asset
// detail screen, so it runs on every money screen; it never runs
// anywhere else, and it never fetches on its own.
//
// Storage is local only (same versioned-JSON pattern as
// bawa:address-book:v1): a label snapshot, a chain, a threshold, a
// direction. No secret of any kind — a threshold is public market
// data about the user's own holdings, and it never leaves the device.
//
// Firing semantics (re-arming, not one-shot): an alert fires the
// moment the live price moves onto its trigger side (at or above the
// threshold for "above", below it for "below") having not already
// been notified for that side. Once fired it stays quiet while the
// price stays on the trigger side, and re-arms the moment the price
// moves back to the other side — so a choppy price crossing the line
// five times notifies five times, once per crossing, never in a loop
// on one crossing. A new or re-targeted alert starts armed on the side
// the live price is already on (L-11), so it fires on the next fresh
// crossing — never at once for a crossing that happened before the
// alert existed. A disabled alert never fires and its state is
// frozen until it is enabled again. Only a fresh quote fires — an
// expired or missing quote is shown as "last known" in the UI but
// never triggers, so a stale price cannot fire an alert the live
// market has already moved away from.

import type { ChainId } from '../engine/boundary';
import { cleanDisplayText, isRecord } from './guards';
import { SUPPORTED_CHAINS, chainConfig } from './chains';
import { isFreshQuote, type PriceEntry } from './prices';
import { tokenKey } from './tokens';

export const PRICE_ALERTS_KEY = 'bawa:price-alerts:v1';

/** Hard cap: alerts are a short watchlist, not a dump. */
export const MAX_PRICE_ALERTS = 50;

export type PriceAlertDirection = 'above' | 'below';

export type PriceAlertTarget =
  | { kind: 'native'; chain: ChainId }
  | {
      kind: 'token';
      chain: ChainId;
      contract: string;
      symbol: string;
      name: string;
    };

export interface PriceAlert {
  id: string;
  target: PriceAlertTarget;
  direction: PriceAlertDirection;
  thresholdUsd: number;
  enabled: boolean;
  createdAtMs: number;
  lastFiredAtMs: number | null;
  lastFiredPriceUsd: number | null;
  /** Side last seen — null until the first evaluation, thereafter the
      side the price was on at the last evaluation. A firing happens
      only on a move onto the trigger side from a known other side, so
      a crossing that predates the alert never fires (1A-F13); reset
      to the off side when the price moves back, so the next crossing
      back fires. (Before 1A-F13 this was reset to null on re-arm and
      a never-armed alert fired on its first quote.) */
  lastNotifiedSide: PriceAlertDirection | null;
}

interface PriceAlertStore {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

function defaultStore(): PriceAlertStore | null {
  try {
    if (typeof globalThis.localStorage === 'undefined') return null;
    return globalThis.localStorage;
  } catch {
    return null;
  }
}

function isChain(value: unknown): value is ChainId {
  return (
    typeof value === 'string' &&
    (SUPPORTED_CHAINS as readonly string[]).includes(value)
  );
}

function isTarget(value: unknown): value is PriceAlertTarget {
  if (!isRecord(value)) return false;
  if (value.kind === 'native') {
    return isChain(value.chain);
  }
  if (value.kind === 'token') {
    // Iter44: contract, symbol and name were unbounded stored
    // strings rendered in the alerts list. Bound them to real
    // field sizes (symbol as validateTokenMetadata does).
    return (
      isChain(value.chain) &&
      typeof value.contract === 'string' &&
      value.contract.trim().length > 0 &&
      value.contract.trim().length <= 256 &&
      typeof value.symbol === 'string' &&
      value.symbol.trim().length > 0 &&
      value.symbol.trim().length <= 11 &&
      typeof value.name === 'string' &&
      value.name.length <= 128
    );
  }
  return false;
}

function isAlert(value: unknown): value is PriceAlert {
  if (!isRecord(value)) return false;
  // Iter44: id was unbounded, thresholdUsd any finite positive
  // number (1e308 renders absurdly and can never fire), and
  // the time fields any finite number, negative or far-future
  // included. Bound them; times allow a day of clock skew.
  const skewLimit = Date.now() + 24 * 60 * 60 * 1000;
  return (
    typeof value.id === 'string' &&
    value.id.length > 0 &&
    value.id.length <= 128 &&
    isTarget(value.target) &&
    (value.direction === 'above' || value.direction === 'below') &&
    typeof value.thresholdUsd === 'number' &&
    Number.isFinite(value.thresholdUsd) &&
    value.thresholdUsd > 0 &&
    value.thresholdUsd <= 1_000_000_000_000 &&
    typeof value.enabled === 'boolean' &&
    typeof value.createdAtMs === 'number' &&
    Number.isFinite(value.createdAtMs) &&
    value.createdAtMs > 0 &&
    value.createdAtMs <= skewLimit &&
    (value.lastFiredAtMs === null ||
      (typeof value.lastFiredAtMs === 'number' &&
        Number.isFinite(value.lastFiredAtMs) &&
        value.lastFiredAtMs > 0 &&
        value.lastFiredAtMs <= skewLimit)) &&
    (value.lastFiredPriceUsd === null ||
      (typeof value.lastFiredPriceUsd === 'number' &&
        Number.isFinite(value.lastFiredPriceUsd) &&
        value.lastFiredPriceUsd > 0)) &&
    (value.lastNotifiedSide === null ||
      value.lastNotifiedSide === 'above' ||
      value.lastNotifiedSide === 'below')
  );
}

function cleanAlert(value: PriceAlert): PriceAlert {
  return {
    id: value.id,
    target:
      value.target.kind === 'native'
        ? { kind: 'native', chain: value.target.chain }
        : {
            kind: 'token',
            chain: value.target.chain,
            contract: value.target.contract.trim(),
            symbol: cleanDisplayText(value.target.symbol, 11).replace(/\s+/g, ''),
            name: cleanDisplayText(value.target.name, 128),
          },
    direction: value.direction,
    thresholdUsd: value.thresholdUsd,
    enabled: value.enabled,
    createdAtMs: value.createdAtMs,
    lastFiredAtMs: value.lastFiredAtMs,
    lastFiredPriceUsd: value.lastFiredPriceUsd,
    lastNotifiedSide: value.lastNotifiedSide,
  };
}

export function readPriceAlerts(store?: PriceAlertStore): PriceAlert[] {
  const storage = store ?? defaultStore();
  try {
    const raw = storage?.getItem(PRICE_ALERTS_KEY);
    if (raw === null || raw === undefined || raw.length > 262_144) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !Array.isArray(parsed.alerts)) {
      return [];
    }
    // Iter44: the stored array was unbounded with duplicate
    // ids possible, although the UI caps at MAX_PRICE_ALERTS.
    // Refuse an absurd array, dedupe by id (first wins, the
    // stored-wins merge rule) and cap at the UI limit.
    if ((parsed.alerts as unknown[]).length > 10_000) return [];
    const seen = new Set<string>();
    return (parsed.alerts as unknown[])
      .filter(isAlert)
      .filter((alert) => {
        if (seen.has(alert.id)) return false;
        seen.add(alert.id);
        return true;
      })
      .slice(0, MAX_PRICE_ALERTS)
      .map(cleanAlert);
  } catch {
    return [];
  }
}

/** Iter23: merge this tab's session alerts with the stored list
 * before a whole-blob write (see mergeAddressBookEntries — the
 * same cross-tab loss, verified live for alerts too). Stored
 * alerts win by id, so a firing recorded by the checker or
 * another tab is never rolled back. */
export function mergePriceAlerts(
  session: readonly PriceAlert[],
  stored: readonly PriceAlert[],
): PriceAlert[] {
  const storedIds = new Set(stored.map((alert) => alert.id));
  return [
    ...stored,
    ...session.filter((alert) => !storedIds.has(alert.id)),
  ];
}

export function writePriceAlerts(
  alerts: readonly PriceAlert[],
  store?: PriceAlertStore,
): boolean {
  const storage = store ?? defaultStore();
  try {
    if (storage === null) return false;
    storage.setItem(
      PRICE_ALERTS_KEY,
      JSON.stringify({ version: 1, alerts: [...alerts] }),
    );
    return true;
  } catch {
    // Iter16: report the failure (see writeAddressBook).
    return false;
  }
}

/** Stable-enough id for a user-created alert (never a secret). */
export function newPriceAlertId(): string {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 10);
}

/** Identity key: one alert per asset + direction — the same asset
    with an above and a below alert is two alerts, not a duplicate. */
export function priceAlertKey(
  target: PriceAlertTarget,
  direction: PriceAlertDirection,
): string {
  return target.kind === 'native'
    ? `native:${target.chain}:${direction}`
    : `${tokenKey(target.chain, target.contract)}:${direction}`;
}

/** Human label for the alerted asset: symbol first, chain second —
    "ETH (Ethereum)", "USDC on Base". */
export function priceAlertTargetLabel(target: PriceAlertTarget): string {
  if (target.kind === 'native') {
    const config = chainConfig(target.chain);
    return `${config.symbol} (${config.displayName})`;
  }
  return `${target.symbol} on ${chainConfig(target.chain).displayName}`;
}

/** The deep-link form: `native:eth`, `token:eth:0x…`. The screen
    resolves a token's symbol/name from the token records; the param
    itself carries only identity. */
export function priceAlertTargetParam(target: PriceAlertTarget): string {
  return target.kind === 'native'
    ? `native:${target.chain}`
    : `token:${target.chain}:${target.contract}`;
}

export type ParsedAlertTarget =
  | { kind: 'native'; chain: ChainId }
  | { kind: 'token'; chain: ChainId; contract: string };

export function parsePriceAlertTargetParam(
  raw: string | null,
): ParsedAlertTarget | null {
  // Iter51: bound the parameter before regex/retention.
  if (raw === null || raw === '' || raw.length > 512) return null;
  const native = raw.match(/^native:([a-z0-9]+)$/);
  if (native !== null) {
    const chain = native[1];
    return chain !== undefined && isChain(chain)
      ? { kind: 'native', chain }
      : null;
  }
  const token = raw.match(/^token:([a-z0-9]+):(.+)$/);
  if (token !== null) {
    const chain = token[1];
    const contract = token[2];
    if (
      chain !== undefined &&
      contract !== undefined &&
      contract.length <= 256 &&
      contract.trim() !== '' &&
      isChain(chain)
    ) {
      return { kind: 'token', chain, contract: contract.trim() };
    }
  }
  return null;
}

/** Which side of the threshold a price sits on. At the threshold
    counts as above — "alert me at $100" fires when the price reaches
    $100, not a cent past it. */
export function priceSide(
  priceUsd: number,
  thresholdUsd: number,
): PriceAlertDirection {
  return priceUsd >= thresholdUsd ? 'above' : 'below';
}

/**
 * The live USD price for one feed entry, or undefined when there is
 * no price to act on. Only a FRESH quote fires: an expired, missing
 * or errored entry is not a price, and an alert must never fire on a
 * stale one.
 */
export function priceUsdForEntry(
  entry: PriceEntry | undefined,
  nowMs: number,
): number | undefined {
  if (entry === undefined || entry.status !== 'fresh') return undefined;
  if (!isFreshQuote(entry.quote, nowMs)) return undefined;
  const price = Number(entry.quote.usdPrice);
  return Number.isFinite(price) && price > 0 ? price : undefined;
}

export interface FiredPriceAlert {
  alert: PriceAlert;
  priceUsd: number;
}

export interface PriceAlertEvaluation {
  fired: FiredPriceAlert[];
  /** The alerts after firing/re-arming — persist this, even when
      nothing fired, so a re-arm (side moved back) is not lost. */
  next: PriceAlert[];
}

/**
 * Evaluate every alert against the current prices. Pure: the caller
 * supplies the price lookup, the time, and persists `next`.
 * A fired alert is returned once per crossing (see the module note);
 * an alert whose price is unknown is left exactly as it was.
 */
export function evaluatePriceAlerts(
  alerts: readonly PriceAlert[],
  priceUsdFor: (target: PriceAlertTarget) => number | undefined,
  nowMs: number,
): PriceAlertEvaluation {
  const fired: FiredPriceAlert[] = [];
  const next = alerts.map((alert) => {
    if (!alert.enabled) return alert;
    const priceUsd = priceUsdFor(alert.target);
    if (priceUsd === undefined) return alert;
    const side = priceSide(priceUsd, alert.thresholdUsd);
    if (alert.lastNotifiedSide === null) {
      // 1A-F13: first evaluation with no prior side — arm on the
      // current side without firing, so a crossing that happened
      // before the alert existed never fires at once. (The screen
      // arms at creation when a live price is known; this covers
      // creation with no live price.)
      return { ...alert, lastNotifiedSide: side };
    }
    if (side === alert.direction && alert.lastNotifiedSide !== side) {
      const firedAlert: PriceAlert = {
        ...alert,
        lastFiredAtMs: nowMs,
        lastFiredPriceUsd: priceUsd,
        lastNotifiedSide: side,
      };
      fired.push({ alert: firedAlert, priceUsd });
      return firedAlert;
    }
    if (side !== alert.direction && alert.lastNotifiedSide !== side) {
      // Moved back off the trigger side — re-arm by recording the
      // side, so the next crossing back onto the trigger side fires.
      return { ...alert, lastNotifiedSide: side };
    }
    return alert;
  });
  return { fired, next };
}

/** Format a USD threshold/price the way the app formats money: `$`
    + grouped thousands, up to 8 decimals for sub-cent prices, no
    invented precision — a threshold the user typed is shown exactly
    as typed where it fits. */
export function formatUsdAmount(value: number): string {
  if (!Number.isFinite(value) || value <= 0) return '$0';
  if (value >= 0.01) {
    // Iter62: two decimals rounded a typed $0.014 threshold
    // to $0.01, contradicting the exact-as-typed promise
    // above; keep up to eight decimals, at least two.
    return (
      '$' +
      value.toLocaleString('en-GB', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 8,
      })
    );
  }
  // Sub-cent: show up to 8 decimals, trimming trailing zeros so
  // $0.0001 does not read $0.00 and $0.005 does not read $0.00500000.
  // 1A-F14: a real positive threshold below 0.000000005 would
  // otherwise round to "$0" — show it as under one hundred-millionth.
  const text = value.toFixed(8).replace(/0+$/, '').replace(/\.$/, '');
  if (text === '0') return '<$0.00000001';
  return '$' + text;
}

/** "Above $100.00" / "Below $0.50" — the alert's condition in one line. */
export function priceAlertConditionText(alert: PriceAlert): string {
  return `${alert.direction === 'above' ? 'Above' : 'Below'} ${formatUsdAmount(alert.thresholdUsd)}`;
}
