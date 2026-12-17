/**
 * Screen wiring for the price-feed stream (fix-everything Batch 5a,
 * 2026-12-11). Batch 4 built the router, adapters and merge but did
 * not connect them to any screen, so enabling the flag changed
 * nothing in the UI. This module is that connection:
 *
 * - usePrices (prices.ts) passes its REST state through
 *   useStreamedNativePrices, so every screen that already reads
 *   native prices (dashboard, asset list, asset detail, send, swap,
 *   payment pages) receives streamed ticks with no screen change.
 * - Flag off (the default) is a strict no-op: the REST state object
 *   is returned by reference, no socket is constructed, and the
 *   router chunk is never even loaded (dynamic import below), so
 *   behaviour and the main bundle are unchanged.
 * - Flag on: one shared router for the whole app (refcounted across
 *   hook instances, closed when the last screen unmounts), ticks
 *   merged into an overlay over the REST entries. Status,
 *   hasSettled and lastFetchedAtMs pass through untouched — the
 *   stream can never settle a loading feed, manufacture a price, or
 *   turn a row into a false $0.00 (tick validation lives in
 *   price-feed-types; the deviation guard lives in the router).
 * - A streamed entry yields to a newer REST quote and expires back
 *   to the REST entry when ticks stop (15 s CEX, 60 s pools), so a
 *   dead stream degrades to exactly today's polling behaviour.
 * - Streamed quotes carry their venue as the price source, so the
 *   existing attribution lines name Binance/Bybit/OKX where a
 *   streamed price is shown, and change24hPct carried over from
 *   REST stays marked stale (price-feed-merge).
 *
 * Pool legs: no native-asset pool is configured (the demo memecoin
 * decision is still the owner's), so cex+pools currently streams
 * the same CEX majors as cex; pool requests join the request list
 * here when a pool is approved. Read-only throughout.
 */
import { useEffect, useMemo, useRef, useState } from 'react';
import type { ChainId } from '../engine/boundary';
import { PRICE_ASSET_IDS } from './price-helpers';
import { applyTickToEntry } from './price-feed-merge';
import {
  priceFeedConfigFromEnv,
  type PriceFeedConfig,
  type PriceFeedRequest,
  type PriceTick,
} from './price-feed-types';
import type { PriceEntry, PricesState } from './prices';

/**
 * Curated venue symbols by CoinGecko provider id (PRICE_IDS in
 * prices.ts). Chains priced as the same provider asset share the
 * venue symbol: every ETH-settling chain streams ETHUSDT, both
 * BNB chains stream BNBUSDT, Rootstock streams BTCUSDT. Only
 * majors with a liquid USDT pair on all three venues are listed;
 * anything absent keeps REST pricing only. Identity stays
 * chain + native asset id — the symbol is a venue hint.
 */
const CEX_SYMBOL_BY_PROVIDER_ID: Record<string, string> = {
  bitcoin: 'BTCUSDT',
  ethereum: 'ETHUSDT',
  binancecoin: 'BNBUSDT',
  solana: 'SOLUSDT',
  tron: 'TRXUSDT',
  'the-open-network': 'TONUSDT',
  'avalanche-2': 'AVAXUSDT',
  litecoin: 'LTCUSDT',
  dogecoin: 'DOGEUSDT',
  'polygon-ecosystem-token': 'POLUSDT',
  celo: 'CELOUSDT',
  ripple: 'XRPUSDT',
  cardano: 'ADAUSDT',
  polkadot: 'DOTUSDT',
  near: 'NEARUSDT',
  aptos: 'APTUSDT',
  sui: 'SUIUSDT',
  stellar: 'XLMUSDT',
  'hedera-hashgraph': 'HBARUSDT',
  filecoin: 'FILUSDT',
  'ethereum-classic': 'ETCUSDT',
  cosmos: 'ATOMUSDT',
  algorand: 'ALGOUSDT',
  tezos: 'XTZUSDT',
  'injective-protocol': 'INJUSDT',
  celestia: 'TIAUSDT',
  'sei-network': 'SEIUSDT',
  kaspa: 'KASUSDT',
  starknet: 'STRKUSDT',
  hyperliquid: 'HYPEUSDT',
  mantle: 'MNTUSDT',
  'crypto-com-chain': 'CROUSDT',
  kava: 'KAVAUSDT',
  flow: 'FLOWUSDT',
  'theta-fuel': 'TFUELUSDT',
  iotex: 'IOTXUSDT',
  'conflux-token': 'CFXUSDT',
  chiliz: 'CHZUSDT',
  axelar: 'AXLUSDT',
  'dydx-chain': 'DYDXUSDT',
  'immutable-x': 'IMXUSDT',
  astar: 'ASTRUSDT',
  'flare-networks': 'FLRUSDT',
};

/** Stream requests for every native asset with a curated venue pair. */
export function streamedNativeRequests(
  providerIds: Record<ChainId, string>,
): PriceFeedRequest[] {
  const requests: PriceFeedRequest[] = [];
  for (const chain of Object.keys(providerIds) as ChainId[]) {
    const cexSymbol = CEX_SYMBOL_BY_PROVIDER_ID[providerIds[chain]];
    if (!cexSymbol) continue;
    requests.push({
      chain,
      tokenId: PRICE_ASSET_IDS[chain],
      symbol: cexSymbol.replace(/USDT$/, ''),
      cexSymbol,
    });
  }
  return requests;
}

/** Streamed entries by chain, laid over the REST entries. */
export type StreamedOverlay = Partial<Record<ChainId, PriceEntry>>;

const CEX_TICK_FRESH_MS = 15_000;
const POOL_TICK_FRESH_MS = 60_000;

function overlayFreshMs(entry: PriceEntry): number {
  if (entry.status !== 'fresh' && entry.status !== 'expired') return 0;
  return entry.quote.source === 'Raydium' ||
    entry.quote.source === 'UniswapV3'
    ? POOL_TICK_FRESH_MS
    : CEX_TICK_FRESH_MS;
}

/**
 * Fold ticks into the overlay. The router's stateful deviation
 * guard has already accepted these ticks, so the merge is called
 * with no settled reference: re-guarding here with a fresh guard
 * would re-hold the second agreeing tick the router just released.
 * Returns the same overlay reference when nothing changed.
 */
export function applyTicksToOverlay(
  overlay: StreamedOverlay,
  ticks: readonly PriceTick[],
  restEntries: PricesState['entries'],
): StreamedOverlay {
  let next = overlay;
  for (const tick of ticks) {
    const chain = tick.chain as ChainId;
    const current = next[chain] ?? restEntries[chain];
    if (!current) continue;
    const merged = applyTickToEntry(current, tick, chain, null);
    if (merged === current && next[chain]) continue;
    if (merged === current) continue;
    if (next === overlay) next = { ...overlay };
    next[chain] = merged;
  }
  return next;
}

/** Drop overlay entries whose ticks have stopped or REST overtook. */
export function pruneOverlay(
  overlay: StreamedOverlay,
  restEntries: PricesState['entries'],
  nowMs: number,
): StreamedOverlay {
  let next = overlay;
  for (const chain of Object.keys(overlay) as ChainId[]) {
    const entry = overlay[chain];
    if (!entry || (entry.status !== 'fresh' && entry.status !== 'expired')) {
      continue;
    }
    const rest = restEntries[chain];
    const restQuote =
      rest && (rest.status === 'fresh' || rest.status === 'expired')
        ? rest.quote
        : null;
    const stale = nowMs - entry.quote.fetchedAtMs > overlayFreshMs(entry);
    const overtaken =
      restQuote !== null &&
      restQuote.providerUpdatedAtMs >= entry.quote.providerUpdatedAtMs &&
      restQuote.source !== entry.quote.source;
    if (stale || overtaken) {
      if (next === overlay) next = { ...overlay };
      delete next[chain];
    }
  }
  return next;
}

/**
 * The state screens render: REST state with fresh streamed entries
 * laid over it. Status, hasSettled and lastFetchedAtMs are the REST
 * feed's, untouched. Empty overlay returns the REST state itself.
 */
export function overlayStreamedState(
  state: PricesState,
  overlay: StreamedOverlay,
  nowMs: number,
): PricesState {
  const live = pruneOverlay(overlay, state.entries, nowMs);
  const chains = Object.keys(live) as ChainId[];
  if (chains.length === 0) return state;
  const entries = { ...state.entries };
  for (const chain of chains) {
    const entry = live[chain];
    if (entry) entries[chain] = entry;
  }
  return { ...state, entries };
}

// --- Shared router (one per app, refcounted) ---

type TickListener = (tick: PriceTick) => void;

const shared = {
  listeners: new Set<TickListener>(),
  close: null as (() => void) | null,
  starting: false,
  /** Last settled REST price per chain, for the deviation guard. */
  settledByChain: new Map<string, string>(),
};

const STREAMED_SOURCES = new Set([
  'Binance',
  'Bybit',
  'OKX',
  'Raydium',
  'UniswapV3',
]);

/** Remember settled REST prices; streamed quotes never feed the guard. */
export function noteSettledRestPrices(state: PricesState): void {
  for (const chain of Object.keys(state.entries) as ChainId[]) {
    const entry = state.entries[chain];
    if (
      entry &&
      entry.status === 'fresh' &&
      !STREAMED_SOURCES.has(entry.quote.source)
    ) {
      shared.settledByChain.set(chain, entry.quote.usdPrice);
    }
  }
}

function acquireStream(
  config: PriceFeedConfig,
  providerIds: Record<ChainId, string>,
  listener: TickListener,
): () => void {
  shared.listeners.add(listener);
  if (!shared.close && !shared.starting) {
    shared.starting = true;
    // Dynamic import: with the flag off this chunk is never loaded
    // and no socket code runs at all.
    void import('./price-feed')
      .then(({ subscribePriceTicks }) => {
        shared.starting = false;
        if (shared.listeners.size === 0) return;
        const handle = subscribePriceTicks(
          streamedNativeRequests(providerIds),
          (tick) => {
            for (const fn of shared.listeners) fn(tick);
          },
          {
            config,
            settledPriceUsd: (chain) =>
              shared.settledByChain.get(chain) ?? null,
          },
        );
        shared.close = () => handle.close();
      })
      .catch(() => {
        // Chunk failed to load: REST polling remains the truth.
        shared.starting = false;
      });
  }
  return () => {
    shared.listeners.delete(listener);
    if (shared.listeners.size === 0 && shared.close) {
      shared.close();
      shared.close = null;
    }
  };
}

/** Iter70: pure data-saver verdict for tests. */
export function dataSaverFrom(
  saveData: boolean | undefined,
  reducedData: boolean,
): boolean {
  return saveData === true || reducedData;
}

export function dataSaverActive(): boolean {
  try {
    const connection = (
      navigator as Navigator & { connection?: { saveData?: boolean } }
    ).connection;
    const reduced =
      typeof window !== 'undefined' && typeof window.matchMedia === 'function'
        ? window.matchMedia('(prefers-reduced-data: reduce)').matches
        : false;
    return dataSaverFrom(connection?.saveData, reduced);
  } catch {
    return false;
  }
}

/** Test-only: is a shared stream currently open? */
export function sharedStreamOpenForTests(): boolean {
  return shared.close !== null;
}

/**
 * Overlay streamed ticks on a REST prices state. Flag off returns
 * the state unchanged (same reference) and opens nothing.
 */
export function useStreamedNativePrices(
  state: PricesState,
  providerIds: Record<ChainId, string>,
): PricesState {
  const config = useMemo(priceFeedConfigFromEnv, []);
  // Iter70: a user who told the browser to save data (Data
  // Saver / Lite mode, or prefers-reduced-data) still held open
  // streaming sockets. Gate the stream; REST prices continue.
  const [dataSaver, setDataSaver] = useState(dataSaverActive);
  useEffect(() => {
    const connection = (
      navigator as Navigator & {
        connection?: {
          saveData?: boolean;
          addEventListener?: (type: string, fn: () => void) => void;
          removeEventListener?: (type: string, fn: () => void) => void;
        };
      }
    ).connection;
    const reduced =
      typeof window !== 'undefined' && typeof window.matchMedia === 'function'
        ? window.matchMedia('(prefers-reduced-data: reduce)')
        : null;
    const update = () => setDataSaver(dataSaverActive());
    connection?.addEventListener?.('change', update);
    reduced?.addEventListener?.('change', update);
    update();
    return () => {
      connection?.removeEventListener?.('change', update);
      reduced?.removeEventListener?.('change', update);
    };
  }, []);
  const enabled = config.mode !== 'off' && !dataSaver;
  const [overlay, setOverlay] = useState<StreamedOverlay>({});
  const stateRef = useRef(state);
  stateRef.current = state;

  useEffect(() => {
    if (enabled) noteSettledRestPrices(state);
  }, [enabled, state]);

  useEffect(() => {
    if (!enabled) return;
    // Batch ticks (an ETH tick fans out to every ETH chain) into
    // one state update per 100 ms at most.
    let pending: PriceTick[] = [];
    let timer: ReturnType<typeof setTimeout> | null = null;
    const flush = () => {
      timer = null;
      const ticks = pending;
      pending = [];
      setOverlay((previous) =>
        applyTicksToOverlay(previous, ticks, stateRef.current.entries),
      );
    };
    const release = acquireStream(config, providerIds, (tick) => {
      pending.push(tick);
      if (!timer) timer = setTimeout(flush, 100);
    });
    // Expire streamed entries back to REST when ticks stop.
    const pruneTimer = setInterval(() => {
      setOverlay((previous) =>
        pruneOverlay(previous, stateRef.current.entries, Date.now()),
      );
    }, 5_000);
    return () => {
      if (timer) clearTimeout(timer);
      clearInterval(pruneTimer);
      release();
      setOverlay({});
    };
    // providerIds is the module-level PRICE_IDS record; config is
    // read once per mount from the build-time env.
  }, [enabled]);

  if (!enabled) return state;
  return overlayStreamedState(state, overlay, Date.now());
}
