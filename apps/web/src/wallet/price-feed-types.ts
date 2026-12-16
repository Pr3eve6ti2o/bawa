/**
 * Price-feed streaming: shared tick type, config and pure guards
 * (fix-everything Batch 4, 2026-12-11).
 *
 * Evidence: Lane C live probes from hard-stone 2026-12-11 captured
 * real ticks keyless on Binance wss://data-stream.binance.vision
 * (miniTicker ~1/s/symbol, latency p50 135 ms), Bybit tickers
 * (snapshot then deltas, p50 125 ms) and OKX tickers (p50 182 ms),
 * plus Solana accountSubscribe and EVM eth_subscribe Swap logs.
 * Raw Binance bookTicker (~867/s for BTC alone) and @trade are
 * never subscribed: the browser leg is miniTicker only.
 *
 * Hard rules, enforced by construction and by test:
 * - Read-only. This module and its siblings import nothing from
 *   wallet, signing or engine code, and never see keys or phrases.
 * - Token identity is chain + contract/mint (or the native asset
 *   id), never the ticker. The symbol is a display hint only; two
 *   tokens sharing a ticker can never alias.
 * - A tick can never manufacture a price: non-finite, zero or
 *   negative prices are rejected here, so the stream can never
 *   produce a false $0.00. Settled state (hasSettled) is owned by
 *   the REST feed and is never touched by the stream.
 * - Default-on for CEX majors (owner decision 2026-12-12, DECISIONS
 *   section 99): VITE_PRICE_FEED_STREAM unset or empty means 'cex';
 *   explicit 'off' means polling only, byte for byte; a typo means
 *   'off'. Pool legs stay opt-in ('cex+pools' plus an approved
 *   pool); no memecoin leg is configured.
 */

export type PriceTickSource =
  | 'binance'
  | 'bybit'
  | 'okx'
  | 'raydium-v4'
  | 'uniswap-v3'
  | 'fallback';

export type PriceTick = {
  /** Chain id, e.g. 'btc', 'sol', 'eth'. Part of the identity. */
  chain: string;
  /** Contract/mint address, or the native asset id for chain coins. */
  tokenId: string;
  /** Display hint only. Never used as identity. */
  symbol: string;
  /** USD price as a decimal string, finite and > 0. */
  priceUsd: string;
  /** Quote asset the venue priced in, e.g. 'USDT' (labelled, not hidden). */
  quoteAsset: string;
  source: PriceTickSource;
  /** Pool address for DEX legs; absent for CEX and fallback ticks. */
  pool?: string;
  exchangeTsMs: number;
  receivedTsMs: number;
  latencyMs: number;
};

export type PriceFeedRequest = {
  chain: string;
  tokenId: string;
  symbol: string;
  /** Venue symbol for CEX legs, e.g. 'BTCUSDT'. Absent = no CEX leg. */
  cexSymbol?: string;
  /** DEX pool descriptor; absent = no pool leg. */
  pool?: PriceFeedPoolRequest;
};

export type PriceFeedPoolRequest =
  | {
      kind: 'raydium-v4';
      poolAddress: string;
      /** USD liquidity of the pool; the $50k floor is enforced. */
      liquidityUsd: number;
      /** Which side of the pool the requested token sits on. */
      tokenSide: 'base' | 'quote';
      /** USD price of the other side (1 for a USDC quote leg). */
      otherSideUsdPrice: string;
    }
  | {
      kind: 'uniswap-v3';
      poolAddress: string;
      token0Decimals: number;
      token1Decimals: number;
      /** Which side of the pool the requested token sits on. */
      tokenSide: 'token0' | 'token1';
      /** USD price of the other side (1 for a USDC leg). */
      otherSideUsdPrice: string;
    };

export type PriceFeedMode = 'off' | 'cex' | 'cex+pools';

export type PriceFeedConfig = {
  mode: PriceFeedMode;
  /** Owner permission switch for public RPC WebSocket endpoints. */
  publicRpcAllowed: boolean;
  solanaRpcWsUrl: string | null;
  evmRpcWsUrl: string | null;
  /** Deviation vs the last settled REST quote that holds a tick. */
  deviationHoldPct: number;
};

// PublicNode, not the Solana Foundation endpoint: the Foundation
// endpoint is documented as not for production use, while
// PublicNode explicitly permits production use (shared,
// rate-limited, no SLA). Pinned in connect-src.
export const PUBLIC_SOLANA_RPC_WS_URL = 'wss://solana-rpc.publicnode.com';
export const PUBLIC_EVM_RPC_WS_URL = 'wss://ethereum-rpc.publicnode.com';

/** The wallet's own DEX liquidity floor (dexPairQualifies). */
export const POOL_LIQUIDITY_FLOOR_USD = 50_000;

export function tickIdentity(chain: string, tokenId: string): string {
  return chain + ':' + tokenId;
}

/**
 * Parse the build-time config. Unset or empty means 'cex'
 * (default-on, owner decision 2026-12-12); explicit 'off' disables
 * the stream; 'cex+pools' additionally allows pool legs. Anything
 * else unrecognised means off: a typo in a deploy variable must
 * never silently enable more than the approved default.
 */
export function parsePriceFeedConfig(
  env: Record<string, string | undefined>,
): PriceFeedConfig {
  const rawMode = (env.VITE_PRICE_FEED_STREAM ?? '').trim().toLowerCase();
  const mode: PriceFeedMode =
    rawMode === ''
      ? 'cex'
      : rawMode === 'cex' || rawMode === 'cex+pools'
        ? rawMode
        : 'off';
  const publicRpcAllowed = env.VITE_PRICE_FEED_PUBLIC_RPC === '1';
  const solanaRpcWsUrl =
    env.VITE_SOLANA_RPC_WS_URL?.trim() ||
    (publicRpcAllowed ? PUBLIC_SOLANA_RPC_WS_URL : null);
  const evmRpcWsUrl =
    env.VITE_EVM_RPC_WS_URL?.trim() ||
    (publicRpcAllowed ? PUBLIC_EVM_RPC_WS_URL : null);
  return {
    mode,
    publicRpcAllowed,
    solanaRpcWsUrl,
    evmRpcWsUrl,
    deviationHoldPct: 20,
  };
}

/** Read the live build-time config (direct member access, house style). */
export function priceFeedConfigFromEnv(): PriceFeedConfig {
  const env = import.meta.env as Record<string, string | undefined>;
  return parsePriceFeedConfig({
    VITE_PRICE_FEED_STREAM: env.VITE_PRICE_FEED_STREAM,
    VITE_PRICE_FEED_PUBLIC_RPC: env.VITE_PRICE_FEED_PUBLIC_RPC,
    VITE_SOLANA_RPC_WS_URL: env.VITE_SOLANA_RPC_WS_URL,
    VITE_EVM_RPC_WS_URL: env.VITE_EVM_RPC_WS_URL,
  });
}

/**
 * Validate a candidate price string. Returns the normalised decimal
 * string, or null when the value cannot be a real price. This is
 * the never-false-$0.00 gate for every streamed tick.
 */
/**
 * Expand a decimal string, exponent form included, to a plain
 * decimal within 1,000 characters — or null. A tiny price
 * such as 1e-7 is a real price (the cache round-trips it);
 * it must reach quote.usdPrice in the plain form every
 * downstream parser accepts, never exponential, and a
 * crafted exponent must not expand without bound.
 */
function expandDecimalPrice(text: string): string | null {
  const match = /^(\d+)(?:\.(\d+))?(?:[eE]([+-]?\d+))?$/.exec(text);
  if (match === null) return null;
  const whole = match[1] ?? '';
  const fraction = match[2] ?? '';
  const exponent = match[3] === undefined ? 0 : Number(match[3]);
  if (!Number.isSafeInteger(exponent) || Math.abs(exponent) > 1_000) {
    return null;
  }
  const digits = whole + fraction;
  if (!/[1-9]/.test(digits)) return null;
  const point = whole.length + exponent;
  let expanded: string;
  if (point <= 0) {
    expanded = '0.' + '0'.repeat(-point) + digits;
  } else if (point >= digits.length) {
    expanded = digits + '0'.repeat(point - digits.length);
  } else {
    expanded = digits.slice(0, point) + '.' + digits.slice(point);
  }
  return expanded.length <= 1_000 ? expanded : null;
}

export function validTickPriceUsd(value: unknown): string | null {
  // Iter41: whitespace-padded and unbounded strings were
  // accepted verbatim into quote.usdPrice, and a numeric
  // value could render exponential there. Only a bounded
  // decimal is a tick price, normalised to plain form.
  if (typeof value === 'number') {
    if (!Number.isFinite(value) || value <= 0) return null;
    return expandDecimalPrice(String(value));
  }
  if (typeof value !== 'string' || value.length > 1_000) return null;
  return expandDecimalPrice(value);
}

export function makeTick(input: {
  chain: string;
  tokenId: string;
  symbol: string;
  priceUsd: unknown;
  quoteAsset: string;
  source: PriceTickSource;
  pool?: string;
  exchangeTsMs: number;
  receivedTsMs: number;
}): PriceTick | null {
  const priceUsd = validTickPriceUsd(input.priceUsd);
  if (priceUsd === null) return null;
  if (!Number.isFinite(input.exchangeTsMs) || input.exchangeTsMs <= 0) {
    return null;
  }
  if (!Number.isFinite(input.receivedTsMs) || input.receivedTsMs <= 0) {
    return null;
  }
  // Iter41: an exchange timestamp far in the future made
  // every later real tick read as not newer, freezing the
  // streamed price on one bad print. Allow a small clock
  // skew ahead of receipt, refuse beyond it.
  if (input.exchangeTsMs > input.receivedTsMs + 60_000) return null;
  if (!input.chain || !input.tokenId) return null;
  return {
    chain: input.chain,
    tokenId: input.tokenId,
    symbol: input.symbol,
    priceUsd,
    quoteAsset: input.quoteAsset,
    source: input.source,
    ...(input.pool ? { pool: input.pool } : {}),
    exchangeTsMs: input.exchangeTsMs,
    receivedTsMs: input.receivedTsMs,
    latencyMs: Math.max(0, input.receivedTsMs - input.exchangeTsMs),
  };
}

/**
 * Deviation guard vs the last settled REST quote. A tick more than
 * the hold threshold away from settled truth is held, not rendered
 * (thin-pool manipulation or a bad print). Two consecutive ticks
 * agreeing with each other within 5% release the hold, so a real
 * crash is delayed by one tick, never suppressed.
 */
export class DeviationGuard {
  private heldPrice: number | null = null;
  heldCount = 0;

  constructor(private readonly holdPct: number) {}

  /** Returns true when the tick may be rendered. */
  accept(tickPriceUsd: string, settledPriceUsd: string | null): boolean {
    const tick = Number(tickPriceUsd);
    if (!Number.isFinite(tick) || tick <= 0) return false;
    if (settledPriceUsd === null) return true;
    const settled = Number(settledPriceUsd);
    if (!Number.isFinite(settled) || settled <= 0) return true;
    const deviationPct = (Math.abs(tick - settled) / settled) * 100;
    if (deviationPct <= this.holdPct) {
      this.heldPrice = null;
      return true;
    }
    if (this.heldPrice !== null) {
      const agreementPct =
        (Math.abs(tick - this.heldPrice) / this.heldPrice) * 100;
      if (agreementPct <= 5) {
        this.heldPrice = null;
        return true;
      }
    }
    this.heldPrice = tick;
    this.heldCount += 1;
    return false;
  }
}

/** Exponential backoff with full jitter: 1 s doubling to a 30 s cap. */
export function backoffDelayMs(
  attempt: number,
  random: () => number = Math.random,
): number {
  const ceiling = Math.min(30_000, 1_000 * 2 ** Math.max(0, attempt));
  return Math.floor(random() * ceiling);
}

/** Ring-buffer latency stats with p50/p95, logged every 30 s. */
export class LatencyStats {
  private samples: number[] = [];

  constructor(private readonly capacity = 512) {}

  record(latencyMs: number): void {
    if (!Number.isFinite(latencyMs) || latencyMs < 0) return;
    this.samples.push(latencyMs);
    if (this.samples.length > this.capacity) this.samples.shift();
  }

  percentile(p: number): number | null {
    if (this.samples.length === 0) return null;
    const sorted = [...this.samples].sort((a, b) => a - b);
    const index = Math.min(
      sorted.length - 1,
      Math.floor((p / 100) * sorted.length),
    );
    return sorted[index] ?? null;
  }

  summary(): { count: number; p50: number | null; p95: number | null } {
    return {
      count: this.samples.length,
      p50: this.percentile(50),
      p95: this.percentile(95),
    };
  }
}
