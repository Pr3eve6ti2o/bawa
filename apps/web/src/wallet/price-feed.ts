/**
 * Price-feed router (fix-everything Batch 4, 2026-12-11).
 *
 * One socket per CEX venue, multiplexed symbols; one socket per
 * DEX pool. The router owns the resilience rules; adapters own
 * framing. Rules (Lane C plan, live-probed 2026-12-11):
 * - Watchdog: Binance/Bybit silence over 5 s reconnects. OKX gets
 *   a text ping at 25 s idle and reconnects at 35 s silence.
 *   Pool legs are event-driven — silence is normal there, so they
 *   reconnect on socket close only and staleness is tick age.
 * - Backoff: exponential 1 s to 30 s cap, full jitter, reset
 *   after 60 s healthy. Connection attempts stay far under
 *   Binance's 300-per-5-minutes-per-IP cap.
 * - Dedupe/order: a tick whose exchange timestamp is not newer
 *   than the last accepted tick for that token+source is dropped.
 * - Coalescing: at most 4 emissions per second per token to the
 *   UI, latest wins. Raw venue rates never reach React state.
 * - Deviation guard vs the last settled REST quote (see
 *   DeviationGuard): a held tick is counted, never rendered.
 * - Fallback: REST polling never stops and remains the settled
 *   truth. Fallback prices enter through pushFallbackTick, tagged
 *   source 'fallback' at tick level; the quote keeps its real
 *   REST source label. When a stream is stale, isStreamStale
 *   tells the merge layer to keep the REST entry.
 * - Latency: per-source ring buffer, p50/p95 logged every 30 s
 *   when a logger is supplied (clock-offset caveat in the docs).
 * - Shutdown closes every socket and clears every timer. A tab
 *   hidden for 60 s pauses the sockets; visible resumes them.
 *
 * Mode 'off' (the default) opens nothing and emits nothing:
 * today's polling behaviour is untouched until the owner enables
 * the stream. Read-only throughout: no wallet or signing imports.
 */
import {
  connectCexVenue,
  type CexConnection,
  type CexVenue,
  type FeedSocketFactory,
} from './price-feed-cex';
import {
  connectRaydiumV4Pool,
  connectUniswapV3Pool,
  type PoolConnection,
  type PoolLegStatus,
} from './price-feed-pools';
import {
  backoffDelayMs,
  DeviationGuard,
  LatencyStats,
  makeTick,
  tickIdentity,
  type PriceFeedConfig,
  type PriceFeedRequest,
  type PriceTick,
} from './price-feed-types';

export type PriceFeedStats = {
  accepted: number;
  droppedOutOfOrder: number;
  heldByDeviation: number;
  droppedNonPrimaryVenue: number;
  reconnects: number;
  latencyBySource: Record<
    string,
    { count: number; p50: number | null; p95: number | null }
  >;
};

export type PriceFeedHandle = {
  close(): void;
  stats(): PriceFeedStats;
  /** Pool leg statuses by token identity, for honest UI/docs. */
  poolStatuses(): Record<string, PoolLegStatus>;
  /** True when no fresh stream tick exists; REST entry governs. */
  isStreamStale(chain: string, tokenId: string, maxAgeMs?: number): boolean;
  /** Feed a REST polling price through the same tick interface. */
  pushFallbackTick(input: {
    chain: string;
    tokenId: string;
    symbol: string;
    priceUsd: string;
    providerTsMs: number;
  }): void;
};

export type PriceFeedOptions = {
  config: PriceFeedConfig;
  socketFactory?: FeedSocketFactory;
  now?: () => number;
  random?: () => number;
  /** Last settled REST price per identity, for the deviation guard. */
  settledPriceUsd?: (chain: string, tokenId: string) => string | null;
  /** Receives the 30 s latency summary; absent = no logging. */
  log?: (line: string) => void;
  venues?: CexVenue[];
};

const COALESCE_MS = 250;
const CEX_STALE_MS = 5_000;
const OKX_PING_IDLE_MS = 25_000;
const OKX_STALE_MS = 35_000;
const HEALTHY_RESET_MS = 60_000;
const HIDDEN_PAUSE_MS = 60_000;

type Leg = {
  key: string;
  connect: () => { close(): void; ping?: () => void };
  connection: { close(): void; ping?: () => void } | null;
  attempt: number;
  connectedAtMs: number;
  lastTickAtMs: number;
  lastPingAtMs: number;
  staleMs: number;
  pingIdleMs: number | null;
  reconnectTimer: ReturnType<typeof setTimeout> | null;
  stopped: boolean;
};

export function subscribePriceTicks(
  requests: PriceFeedRequest[],
  onTick: (tick: PriceTick) => void,
  options: PriceFeedOptions,
): PriceFeedHandle {
  const now = options.now ?? Date.now;
  const random = options.random ?? Math.random;
  const { config } = options;
  const counters = {
    accepted: 0,
    droppedOutOfOrder: 0,
    heldByDeviation: 0,
    droppedNonPrimaryVenue: 0,
    reconnects: 0,
  };
  const latency = new Map<string, LatencyStats>();
  const lastExchangeTs = new Map<string, number>();
  const lastStreamTickAt = new Map<string, number>();
  const guards = new Map<string, DeviationGuard>();
  const poolStatusByIdentity = new Map<string, PoolLegStatus>();
  // Sticky primary CEX venue per token: Binance first, Bybit/OKX
  // take over only when the primary has been silent past the
  // stale window, so rows never flicker between venues.
  const primaryVenue = new Map<string, { source: string; atMs: number }>();
  const legs: Leg[] = [];
  let closed = false;
  let paused = false;

  // Coalescing state per identity: latest pending tick + timer.
  const lastEmitAt = new Map<string, number>();
  const pending = new Map<string, PriceTick>();
  const pendingTimers = new Map<string, ReturnType<typeof setTimeout>>();

  const emit = (tick: PriceTick) => {
    lastEmitAt.set(tickIdentity(tick.chain, tick.tokenId), now());
    onTick(tick);
  };

  const acceptTick = (tick: PriceTick, leg?: Leg) => {
    if (closed) return;
    // Any arriving tick proves the leg is alive, even one the
    // primary-venue rule drops: the watchdog must not kill a
    // healthy backup venue for being a backup.
    if (leg) leg.lastTickAtMs = now();
    const identity = tickIdentity(tick.chain, tick.tokenId);
    const dedupeKey = identity + '|' + tick.source;
    const lastTs = lastExchangeTs.get(dedupeKey);
    if (lastTs !== undefined && tick.exchangeTsMs <= lastTs) {
      counters.droppedOutOfOrder += 1;
      return;
    }
    if (
      tick.source === 'binance' ||
      tick.source === 'bybit' ||
      tick.source === 'okx'
    ) {
      const primary = primaryVenue.get(identity);
      const priority: Record<string, number> = { binance: 0, bybit: 1, okx: 2 };
      if (
        primary &&
        primary.source !== tick.source &&
        (priority[tick.source] ?? 9) > (priority[primary.source] ?? 9) &&
        now() - primary.atMs <= CEX_STALE_MS
      ) {
        counters.droppedNonPrimaryVenue += 1;
        return;
      }
      primaryVenue.set(identity, { source: tick.source, atMs: now() });
    }
    if (tick.source !== 'fallback') {
      let guard = guards.get(identity);
      if (!guard) {
        guard = new DeviationGuard(config.deviationHoldPct);
        guards.set(identity, guard);
      }
      const settled =
        options.settledPriceUsd?.(tick.chain, tick.tokenId) ?? null;
      if (!guard.accept(tick.priceUsd, settled)) {
        counters.heldByDeviation += 1;
        return;
      }
    }
    lastExchangeTs.set(dedupeKey, tick.exchangeTsMs);
    counters.accepted += 1;
    let stats = latency.get(tick.source);
    if (!stats) {
      stats = new LatencyStats();
      latency.set(tick.source, stats);
    }
    stats.record(tick.latencyMs);
    if (tick.source !== 'fallback') {
      lastStreamTickAt.set(identity, tick.receivedTsMs);
    }
    if (leg && now() - leg.connectedAtMs >= HEALTHY_RESET_MS) {
      leg.attempt = 0;
    }
    const sinceEmit = now() - (lastEmitAt.get(identity) ?? 0);
    if (sinceEmit >= COALESCE_MS) {
      emit(tick);
      return;
    }
    pending.set(identity, tick);
    if (!pendingTimers.has(identity)) {
      const timer = setTimeout(() => {
        pendingTimers.delete(identity);
        const latest = pending.get(identity);
        pending.delete(identity);
        if (latest && !closed) emit(latest);
      }, COALESCE_MS - sinceEmit);
      pendingTimers.set(identity, timer);
    }
  };

  const scheduleReconnect = (leg: Leg) => {
    if (closed || leg.stopped || paused) return;
    if (leg.reconnectTimer) return;
    const delay = backoffDelayMs(leg.attempt, random);
    leg.attempt += 1;
    counters.reconnects += 1;
    leg.reconnectTimer = setTimeout(() => {
      leg.reconnectTimer = null;
      startLeg(leg);
    }, delay);
  };

  const startLeg = (leg: Leg) => {
    if (closed || leg.stopped || paused) return;
    leg.connectedAtMs = now();
    leg.lastTickAtMs = now();
    leg.lastPingAtMs = now();
    leg.connection = leg.connect();
  };

  const makeLeg = (
    key: string,
    staleMs: number,
    pingIdleMs: number | null,
    connect: (leg: Leg) => { close(): void; ping?: () => void },
  ): Leg => {
    const leg: Leg = {
      key,
      connect: () => connect(leg),
      connection: null,
      attempt: 0,
      connectedAtMs: 0,
      lastTickAtMs: 0,
      lastPingAtMs: 0,
      staleMs,
      pingIdleMs,
      reconnectTimer: null,
      stopped: false,
    };
    legs.push(leg);
    return leg;
  };

  if (config.mode !== 'off') {
    const cexRequests = requests.filter((r) => r.cexSymbol);
    const venues = options.venues ?? ['binance', 'bybit', 'okx'];
    for (const venue of venues) {
      if (cexRequests.length === 0) break;
      const leg = makeLeg(
        'cex:' + venue,
        venue === 'okx' ? OKX_STALE_MS : CEX_STALE_MS,
        venue === 'okx' ? OKX_PING_IDLE_MS : null,
        (self) =>
          connectCexVenue({
            venue,
            requests: cexRequests,
            onTick: (tick) => acceptTick(tick, self),
            onClose: () => scheduleReconnect(self),
            socketFactory: options.socketFactory,
            now,
          }) as CexConnection,
      );
      startLeg(leg);
    }

    if (config.mode === 'cex+pools') {
      for (const request of requests) {
        if (!request.pool) continue;
        const identity = tickIdentity(request.chain, request.tokenId);
        const pool = request.pool;
        const leg = makeLeg('pool:' + identity, Number.POSITIVE_INFINITY, null, (self) => {
          const connection: PoolConnection =
            pool.kind === 'raydium-v4'
              ? connectRaydiumV4Pool({
                  request,
                  pool,
                  rpcWsUrl: config.solanaRpcWsUrl,
                  onTick: (tick) => acceptTick(tick, self),
                  onClose: () => scheduleReconnect(self),
                  socketFactory: options.socketFactory,
                  now,
                })
              : connectUniswapV3Pool({
                  request,
                  pool,
                  rpcWsUrl: config.evmRpcWsUrl,
                  onTick: (tick) => acceptTick(tick, self),
                  onClose: () => scheduleReconnect(self),
                  socketFactory: options.socketFactory,
                  now,
                });
          poolStatusByIdentity.set(identity, connection.status);
          if (connection.status !== 'connecting') self.stopped = true;
          return connection;
        });
        startLeg(leg);
      }
    }
  }

  // Watchdog + latency logging on one 1 s beat.
  let beatCount = 0;
  const beat = setInterval(() => {
    if (closed || paused) return;
    beatCount += 1;
    const at = now();
    for (const leg of legs) {
      if (leg.stopped || !leg.connection) continue;
      const silentMs = at - leg.lastTickAtMs;
      if (
        leg.pingIdleMs !== null &&
        silentMs >= leg.pingIdleMs &&
        at - leg.lastPingAtMs >= leg.pingIdleMs
      ) {
        leg.lastPingAtMs = at;
        leg.connection.ping?.();
      }
      if (silentMs > leg.staleMs) {
        const connection = leg.connection;
        leg.connection = null;
        connection.close();
        scheduleReconnect(leg);
      }
    }
    if (options.log && beatCount % 30 === 0) {
      for (const [source, stats] of latency) {
        const summary = stats.summary();
        options.log(
          'price-feed ' +
            source +
            ' ticks=' +
            String(summary.count) +
            ' latency p50=' +
            String(summary.p50) +
            'ms p95=' +
            String(summary.p95) +
            'ms',
        );
      }
    }
  }, 1_000);

  // Hidden-tab pause: 60 s hidden closes sockets, visible resumes.
  let hiddenTimer: ReturnType<typeof setTimeout> | null = null;
  const onVisibility = () => {
    if (typeof document === 'undefined') return;
    if (document.hidden) {
      hiddenTimer = setTimeout(() => {
        paused = true;
        for (const leg of legs) {
          leg.connection?.close();
          leg.connection = null;
          if (leg.reconnectTimer) {
            clearTimeout(leg.reconnectTimer);
            leg.reconnectTimer = null;
          }
        }
      }, HIDDEN_PAUSE_MS);
    } else {
      if (hiddenTimer) clearTimeout(hiddenTimer);
      hiddenTimer = null;
      if (paused && !closed) {
        paused = false;
        for (const leg of legs) {
          if (!leg.stopped) startLeg(leg);
        }
      }
    }
  };
  if (typeof document !== 'undefined') {
    document.addEventListener('visibilitychange', onVisibility);
  }

  return {
    close() {
      if (closed) return;
      closed = true;
      clearInterval(beat);
      if (hiddenTimer) clearTimeout(hiddenTimer);
      if (typeof document !== 'undefined') {
        document.removeEventListener('visibilitychange', onVisibility);
      }
      for (const timer of pendingTimers.values()) clearTimeout(timer);
      pendingTimers.clear();
      pending.clear();
      for (const leg of legs) {
        leg.stopped = true;
        if (leg.reconnectTimer) clearTimeout(leg.reconnectTimer);
        leg.connection?.close();
        leg.connection = null;
      }
    },
    stats() {
      const latencyBySource: PriceFeedStats['latencyBySource'] = {};
      for (const [source, stats] of latency) {
        latencyBySource[source] = stats.summary();
      }
      return { ...counters, latencyBySource };
    },
    poolStatuses() {
      return Object.fromEntries(poolStatusByIdentity);
    },
    isStreamStale(chain, tokenId, maxAgeMs = CEX_STALE_MS) {
      const last = lastStreamTickAt.get(tickIdentity(chain, tokenId));
      if (last === undefined) return true;
      return now() - last > maxAgeMs;
    },
    pushFallbackTick(input) {
      const tick = makeTick({
        chain: input.chain,
        tokenId: input.tokenId,
        symbol: input.symbol,
        priceUsd: input.priceUsd,
        quoteAsset: 'USD',
        source: 'fallback',
        exchangeTsMs: input.providerTsMs,
        receivedTsMs: now(),
      });
      if (tick) acceptTick(tick);
    },
  };
}
