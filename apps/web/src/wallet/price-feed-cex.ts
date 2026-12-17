/**
 * CEX WebSocket adapters: Binance, Bybit, OKX (native WebSocket,
 * no CCXT — see docs/DECISIONS.md for the deviation rationale:
 * pinned-origin CSP and bundle size; each native adapter is small
 * against documented public streams, proven live 2026-12-11).
 *
 * Public market data only: no API keys, no trading endpoints, one
 * multiplexed socket per venue. USDT is treated as USD and the
 * tick says so (quoteAsset 'USDT'); the docs label the assumption.
 *
 * Binance uses @miniTicker (~1/s/symbol, carries event time E).
 * Raw @bookTicker measured ~867 msg/s for BTC alone and @trade
 * ~566/s with a lagging E — neither is ever subscribed here.
 * Bybit sends a snapshot then deltas; the adapter merges deltas
 * into the last snapshot. OKX needs a text 'ping' when idle ~30 s;
 * the router watchdog drives it through ping().
 *
 * Malformed messages are dropped, never thrown: one bad frame must
 * not kill the feed.
 */
import {
  makeTick,
  type PriceFeedRequest,
  type PriceTick,
} from './price-feed-types';

export type FeedSocket = {
  send(data: string): void;
  close(): void;
  onopen: (() => void) | null;
  onmessage: ((event: { data: unknown }) => void) | null;
  onclose: (() => void) | null;
  onerror: (() => void) | null;
};

export type FeedSocketFactory = (url: string) => FeedSocket;

export const defaultSocketFactory: FeedSocketFactory = (url) =>
  new WebSocket(url) as unknown as FeedSocket;

export type CexVenue = 'binance' | 'bybit' | 'okx';

export const CEX_WS_URLS: Record<CexVenue, string> = {
  binance: 'wss://data-stream.binance.vision',
  bybit: 'wss://stream.bybit.com/v5/public/spot',
  okx: 'wss://ws.okx.com:8443/ws/v5/public',
};

/** Venue symbol for a request, e.g. BTCUSDT (Binance/Bybit), BTC-USDT (OKX). */
export function venueSymbol(venue: CexVenue, cexSymbol: string): string {
  if (venue !== 'okx') return cexSymbol;
  return cexSymbol.endsWith('USDT')
    ? cexSymbol.slice(0, -4) + '-USDT'
    : cexSymbol;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function parseJson(data: unknown): unknown {
  // Iter47: socket frames were JSON-parsed at any size.
  if (typeof data !== 'string' || data.length > 262_144) return null;
  try {
    return JSON.parse(data) as unknown;
  } catch {
    return null;
  }
}

/** Binance combined-stream miniTicker frame -> tick (pure). */
export function parseBinanceMiniTicker(
  frame: unknown,
  requestsBySymbol: Map<string, PriceFeedRequest[]>,
  receivedTsMs: number,
): PriceTick[] {
  if (!isRecord(frame)) return [];
  const data = isRecord(frame.data) ? frame.data : frame;
  if (data.e !== '24hrMiniTicker') return [];
  const symbol = typeof data.s === 'string' ? data.s : '';
  const requests = requestsBySymbol.get(symbol);
  if (!requests) return [];
  // One venue symbol can price several chains (ETHUSDT prices every
  // ETH-settling chain): fan out one tick per request identity.
  const ticks: PriceTick[] = [];
  for (const request of requests) {
    const tick = makeTick({
      chain: request.chain,
      tokenId: request.tokenId,
      symbol: request.symbol,
      priceUsd: data.c,
      quoteAsset: 'USDT',
      source: 'binance',
      exchangeTsMs: typeof data.E === 'number' ? data.E : Number.NaN,
      receivedTsMs,
    });
    if (tick) ticks.push(tick);
  }
  return ticks;
}

export type BybitTickerState = Map<string, Record<string, unknown>>;

/**
 * Bybit tickers frame -> tick (pure, with snapshot/delta merge).
 * The first frame per symbol is a snapshot; later frames carry
 * only changed fields, so lastPrice may be absent on a delta —
 * the merged state supplies it.
 */
export function parseBybitTicker(
  frame: unknown,
  requestsBySymbol: Map<string, PriceFeedRequest[]>,
  state: BybitTickerState,
  receivedTsMs: number,
): PriceTick[] {
  if (!isRecord(frame) || typeof frame.topic !== 'string') return [];
  if (!frame.topic.startsWith('tickers.') || frame.topic.length > 80) return [];
  const symbol = frame.topic.slice('tickers.'.length);
  const requests = requestsBySymbol.get(symbol);
  if (!requests || !isRecord(frame.data)) return [];
  // Iter47: merged state retained every key and value a
  // frame sent for the socket lifetime. Only the used field
  // is kept across snapshot/delta frames.
  const lastPrice =
    frame.data.lastPrice ?? state.get(symbol)?.lastPrice;
  const merged: Record<string, unknown> =
    lastPrice === undefined ? {} : { lastPrice };
  state.set(symbol, merged);
  const ticks: PriceTick[] = [];
  for (const request of requests) {
    const tick = makeTick({
      chain: request.chain,
      tokenId: request.tokenId,
      symbol: request.symbol,
      priceUsd: merged.lastPrice,
      quoteAsset: 'USDT',
      source: 'bybit',
      exchangeTsMs: typeof frame.ts === 'number' ? frame.ts : Number.NaN,
      receivedTsMs,
    });
    if (tick) ticks.push(tick);
  }
  return ticks;
}

/** OKX tickers frame -> ticks (pure; data is an array). */
export function parseOkxTickers(
  frame: unknown,
  requestsBySymbol: Map<string, PriceFeedRequest[]>,
  receivedTsMs: number,
): PriceTick[] {
  // Iter47: the data array was walked whole per frame.
  if (!isRecord(frame) || !Array.isArray(frame.data) || frame.data.length > 1_000) return [];
  const ticks: PriceTick[] = [];
  for (const row of frame.data) {
    if (!isRecord(row) || typeof row.instId !== 'string') continue;
    const requests = requestsBySymbol.get(row.instId);
    if (!requests) continue;
    for (const request of requests) {
      const tick = makeTick({
        chain: request.chain,
        tokenId: request.tokenId,
        symbol: request.symbol,
        priceUsd: row.last,
        quoteAsset: 'USDT',
        source: 'okx',
        // Iter41: plain digits only — Number() also accepted
        // hex and scientific timestamps.
        exchangeTsMs:
          typeof row.ts === 'string' && row.ts.length <= 16 && /^\d+$/.test(row.ts)
            ? Number(row.ts)
            : Number.NaN,
        receivedTsMs,
      });
      if (tick) ticks.push(tick);
    }
  }
  return ticks;
}

export type CexConnection = {
  close(): void;
  /** OKX idle keepalive; a no-op on venues that ping from the server. */
  ping(): void;
};

/**
 * Open one venue socket for the given requests. The router owns
 * reconnect/backoff; this layer owns framing and parsing only.
 * onClose fires once for any close or error so the router can
 * schedule the next attempt.
 */
export function connectCexVenue(input: {
  venue: CexVenue;
  requests: PriceFeedRequest[];
  onTick: (tick: PriceTick) => void;
  onClose: () => void;
  socketFactory?: FeedSocketFactory;
  now?: () => number;
}): CexConnection {
  const factory = input.socketFactory ?? defaultSocketFactory;
  const now = input.now ?? Date.now;
  const bySymbol = new Map<string, PriceFeedRequest[]>();
  for (const request of input.requests) {
    if (request.cexSymbol) {
      const symbol = venueSymbol(input.venue, request.cexSymbol);
      const existing = bySymbol.get(symbol);
      if (existing) existing.push(request);
      else bySymbol.set(symbol, [request]);
    }
  }
  const symbols = [...bySymbol.keys()];
  const url =
    input.venue === 'binance'
      ? CEX_WS_URLS.binance +
        '/stream?streams=' +
        symbols.map((s) => s.toLowerCase() + '@miniTicker').join('/')
      : CEX_WS_URLS[input.venue];
  const socket = factory(url);
  const bybitState: BybitTickerState = new Map();
  let closed = false;

  socket.onopen = () => {
    if (input.venue === 'bybit') {
      socket.send(
        JSON.stringify({
          op: 'subscribe',
          args: symbols.map((s) => 'tickers.' + s),
        }),
      );
    } else if (input.venue === 'okx') {
      socket.send(
        JSON.stringify({
          op: 'subscribe',
          args: symbols.map((instId) => ({ channel: 'tickers', instId })),
        }),
      );
    }
  };
  socket.onmessage = (event) => {
    if (closed) return;
    if (event.data === 'pong') return;
    const frame = parseJson(event.data);
    if (frame === null) return;
    const receivedTsMs = now();
    try {
      if (input.venue === 'binance') {
        for (const tick of parseBinanceMiniTicker(frame, bySymbol, receivedTsMs)) {
          input.onTick(tick);
        }
      } else if (input.venue === 'bybit') {
        for (const tick of parseBybitTicker(frame, bySymbol, bybitState, receivedTsMs)) {
          input.onTick(tick);
        }
      } else {
        for (const tick of parseOkxTickers(frame, bySymbol, receivedTsMs)) {
          input.onTick(tick);
        }
      }
    } catch {
      // A malformed frame is dropped; the feed survives it.
    }
  };
  const handleClose = () => {
    if (closed) return;
    closed = true;
    input.onClose();
  };
  socket.onclose = handleClose;
  socket.onerror = handleClose;

  return {
    close() {
      if (closed) return;
      closed = true;
      socket.onmessage = null;
      socket.onclose = null;
      socket.onerror = null;
      try {
        socket.close();
      } catch {
        // Already gone; shutdown stays clean.
      }
    },
    ping() {
      if (closed || input.venue !== 'okx') return;
      try {
        socket.send('ping');
      } catch {
        handleClose();
      }
    },
  };
}
