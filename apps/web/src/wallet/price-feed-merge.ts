/**
 * Tick -> quote merge (fix-everything Batch 4, 2026-12-11).
 *
 * The stream is a third leg behind the existing entry union, never
 * a replacement for REST polling:
 * - A tick replaces an entry only when it is valid (finite, > 0 —
 *   enforced in makeTick), newer than the current quote, and
 *   inside the deviation guard vs the settled REST price.
 * - hasSettled and feed status are never touched: stream state
 *   cannot turn a loading row into a settled one, and a connecting
 *   or stale stream changes nothing the user sees. Honest loading
 *   (skeleton, Partial badge, never a false $0.00) is preserved
 *   exactly as the REST feed defines it.
 * - change24hPct carries over from the last REST quote marked
 *   change24hStale, because streamed ticks carry no 24 h movement.
 * - Fallback ticks never overwrite an entry: the REST quote they
 *   came from already is the entry, with its real source label.
 */
import type { ChainId } from '../engine/boundary';
import type { PriceEntry, PriceQuote, PriceSource, PricesState } from './prices';
import {
  DeviationGuard,
  validTickPriceUsd,
  type PriceTick,
} from './price-feed-types';

const TICK_SOURCE_LABELS: Partial<Record<PriceTick['source'], PriceSource>> = {
  binance: 'Binance',
  bybit: 'Bybit',
  okx: 'OKX',
  'raydium-v4': 'Raydium',
  'uniswap-v3': 'UniswapV3',
};

export function tickToQuote(
  tick: PriceTick,
  chain: ChainId,
  previous: PriceQuote | null,
): PriceQuote | null {
  const source = TICK_SOURCE_LABELS[tick.source];
  if (!source) return null;
  // Defence in depth: makeTick already rejects bad prices, but a
  // tick object built elsewhere must never render a false $0.00.
  if (validTickPriceUsd(tick.priceUsd) === null) return null;
  return {
    chain,
    assetId: tick.tokenId,
    providerAssetId: tick.symbol,
    usdPrice: tick.priceUsd,
    providerUpdatedAtMs: tick.exchangeTsMs,
    fetchedAtMs: tick.receivedTsMs,
    source,
    ...(previous?.change24hPct !== undefined
      ? { change24hPct: previous.change24hPct, change24hStale: true }
      : {}),
  };
}

/**
 * Apply one tick to one entry. Returns the same entry reference
 * when the tick must not render (fallback tag, not newer, held by
 * the deviation guard), so React state identity is preserved.
 */
export function applyTickToEntry(
  entry: PriceEntry,
  tick: PriceTick,
  chain: ChainId,
  settledPriceUsd: string | null,
  deviationHoldPct = 20,
): PriceEntry {
  if (tick.source === 'fallback') return entry;
  const previous =
    entry.status === 'fresh' || entry.status === 'expired'
      ? entry.quote
      : null;
  if (previous && tick.exchangeTsMs <= previous.providerUpdatedAtMs) {
    return entry;
  }
  const guard = new DeviationGuard(deviationHoldPct);
  if (!guard.accept(tick.priceUsd, settledPriceUsd)) return entry;
  const quote = tickToQuote(tick, chain, previous);
  if (!quote) return entry;
  return { status: 'fresh', quote };
}

/**
 * Apply one tick to the whole feed state. Status and hasSettled
 * pass through untouched by construction.
 */
export function applyTickToPricesState(
  state: PricesState,
  tick: PriceTick,
  chain: ChainId,
  settledPriceUsd: string | null,
): PricesState {
  const entry = state.entries[chain];
  if (!entry) return state;
  const next = applyTickToEntry(entry, tick, chain, settledPriceUsd);
  if (next === entry) return state;
  return { ...state, entries: { ...state.entries, [chain]: next } };
}
