/**
 * DEX pool adapters: Raydium AMM v4 (Solana) and Uniswap v3 (EVM).
 * Config-gated: pool legs run only in 'cex+pools' mode and only
 * with an RPC WebSocket URL — either the owner's own endpoint or,
 * with the owner's public-RPC permission switch on, the public
 * endpoints proven keyless from hard-stone on 2026-12-11
 * (accountSubscribe on a 752-byte Raydium v4 pool; eth_subscribe
 * Swap logs, 3 in 12 s on USDC/WETH, plus a slot0 seed).
 *
 * Raydium v4 only. Pump.fun, Raydium CLMM/CPMM, Orca Whirlpools
 * and classic, Meteora DLMM/Dynamic and Uniswap v2 are unsupported
 * pool types: the router reports them as such rather than guessing
 * a price. The wallet's $50,000 liquidity floor is enforced here:
 * the best Bonk Raydium v4 pool measured $18,867 on 2026-12-11 and
 * is refused, so the demo memecoin leg stays off until the owner
 * confirms a token/pool that clears the floor (or approves
 * concentrated-liquidity decoders for Bonk's real top pools).
 *
 * No SDK dependency: the v4 layout is fixed offsets, pubkeys are
 * base58-encoded by hand, vault balances arrive jsonParsed.
 */
import {
  defaultSocketFactory,
  type FeedSocket,
  type FeedSocketFactory,
} from './price-feed-cex';
import {
  makeTick,
  POOL_LIQUIDITY_FLOOR_USD,
  validTickPriceUsd,
  type PriceFeedPoolRequest,
  type PriceFeedRequest,
  type PriceTick,
} from './price-feed-types';

export const RAYDIUM_V4_STATE_BYTES = 752;
export const UNISWAP_V3_SWAP_TOPIC =
  '0xc42079f94a6350d7e6235f29174924f928cc2ac818eb64fed8004e115fbcca67';
const SLOT0_SELECTOR = '0x3850c7bd';

const BASE58_ALPHABET =
  '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';

export function base58Encode(bytes: Uint8Array): string {
  let zeros = 0;
  while (zeros < bytes.length && bytes[zeros] === 0) zeros += 1;
  const digits: number[] = [];
  for (let i = zeros; i < bytes.length; i += 1) {
    let carry = bytes[i] ?? 0;
    for (let j = 0; j < digits.length; j += 1) {
      carry += (digits[j] ?? 0) << 8;
      digits[j] = carry % 58;
      carry = Math.floor(carry / 58);
    }
    while (carry > 0) {
      digits.push(carry % 58);
      carry = Math.floor(carry / 58);
    }
  }
  return '1'.repeat(zeros) + digits.reverse().map((d) => BASE58_ALPHABET[d]).join('');
}

export type RaydiumV4PoolState = {
  baseDecimals: number;
  quoteDecimals: number;
  baseVault: string;
  quoteVault: string;
  baseMint: string;
  quoteMint: string;
};

/**
 * Decode the fixed-offset fields of a Raydium AMM v4 pool state
 * (LIQUIDITY_STATE_LAYOUT_V4): baseDecimal u64 at 32, quoteDecimal
 * u64 at 40, baseVault pubkey at 336, quoteVault at 368, baseMint
 * at 400, quoteMint at 432. Returns null on any other size — a
 * different layout is an unsupported pool type, never a guess.
 */
export function decodeRaydiumV4PoolState(
  data: Uint8Array,
): RaydiumV4PoolState | null {
  if (data.length !== RAYDIUM_V4_STATE_BYTES) return null;
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const baseDecimals = Number(view.getBigUint64(32, true));
  const quoteDecimals = Number(view.getBigUint64(40, true));
  if (baseDecimals > 18 || quoteDecimals > 18) return null;
  const pubkey = (offset: number) =>
    base58Encode(data.slice(offset, offset + 32));
  return {
    baseDecimals,
    quoteDecimals,
    baseVault: pubkey(336),
    quoteVault: pubkey(368),
    baseMint: pubkey(400),
    quoteMint: pubkey(432),
  };
}

/** Vault-ratio price in USD, or null when a balance is unusable. */
export function raydiumV4PriceUsd(input: {
  baseVaultUiAmount: string;
  quoteVaultUiAmount: string;
  tokenSide: 'base' | 'quote';
  otherSideUsdPrice: string;
}): string | null {
  // Iter42: Number() read hex, scientific and padded
  // strings as vault balances and parsed unbounded strings
  // whole; String(price) rendered exponential below 1e-6.
  // Only a bounded plain decimal is a figure here (the
  // tick gate, iter41), and the result returns in the
  // plain form the display boundary accepts.
  const baseText = validTickPriceUsd(input.baseVaultUiAmount);
  const quoteText = validTickPriceUsd(input.quoteVaultUiAmount);
  const otherText = validTickPriceUsd(input.otherSideUsdPrice);
  if (baseText === null || quoteText === null || otherText === null) {
    return null;
  }
  const base = Number(baseText);
  const quote = Number(quoteText);
  const other = Number(otherText);
  const price =
    input.tokenSide === 'base'
      ? (quote / base) * other
      : (base / quote) * other;
  return validTickPriceUsd(price);
}

/**
 * Uniswap v3 spot price of token1 per token0 from sqrtPriceX96:
 * (sqrtPriceX96 / 2^96)^2, decimal-adjusted. Bigint throughout so
 * the fixture from 2026-12-11 (USDC/WETH slot0) reproduces exactly:
 * sqrtPriceX96 2083965959948089176420370269188010 with 6/18
 * decimals is 0.00069187 WETH per USDC, ETH about $1,445.37.
 */
export function uniswapV3PriceToken1PerToken0(input: {
  sqrtPriceX96: bigint;
  token0Decimals: number;
  token1Decimals: number;
}): string | null {
  const { sqrtPriceX96 } = input;
  if (sqrtPriceX96 <= 0n) return null;
  const scaleDigits = 18;
  const exponent =
    input.token0Decimals - input.token1Decimals + scaleDigits;
  const numerator = sqrtPriceX96 * sqrtPriceX96;
  const denominator = 1n << 192n;
  const scaled =
    exponent >= 0
      ? (numerator * 10n ** BigInt(exponent)) / denominator
      : numerator / (denominator * 10n ** BigInt(-exponent));
  if (scaled <= 0n) return null;
  const digits = scaled.toString().padStart(scaleDigits + 1, '0');
  const whole = digits.slice(0, -scaleDigits);
  const fraction = digits.slice(-scaleDigits).replace(/0+$/, '');
  return fraction ? whole + '.' + fraction : whole;
}

/** USD price of the requested side of a Uniswap v3 pool. */
export function uniswapV3PriceUsd(input: {
  sqrtPriceX96: bigint;
  token0Decimals: number;
  token1Decimals: number;
  tokenSide: 'token0' | 'token1';
  otherSideUsdPrice: string;
}): string | null {
  const token1PerToken0 = uniswapV3PriceToken1PerToken0(input);
  if (token1PerToken0 === null) return null;
  const ratio = Number(token1PerToken0);
  // Iter42: plain bounded other-side price, plain result
  // (see raydiumV4PriceUsd).
  const otherText = validTickPriceUsd(input.otherSideUsdPrice);
  if (!Number.isFinite(ratio) || ratio <= 0) return null;
  if (otherText === null) return null;
  const other = Number(otherText);
  const price =
    input.tokenSide === 'token0' ? ratio * other : (1 / ratio) * other;
  return validTickPriceUsd(price);
}

/** sqrtPriceX96 is the third 32-byte word of a Swap log's data. */
export function sqrtPriceX96FromSwapLogData(dataHex: string): bigint | null {
  const hex = dataHex.startsWith('0x') ? dataHex.slice(2) : dataHex;
  if (hex.length < 64 * 3 || !/^[0-9a-fA-F]+$/.test(hex)) return null;
  try {
    return BigInt('0x' + hex.slice(64 * 2, 64 * 3));
  } catch {
    return null;
  }
}

export type PoolLegStatus =
  | 'connecting'
  | 'thin-pool-refused'
  | 'unsupported-pool-type'
  | 'no-rpc-url';

export type PoolConnection = {
  status: PoolLegStatus;
  close(): void;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function base64ToBytes(base64: string): Uint8Array | null {
  try {
    const binary = atob(base64);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i += 1) {
      bytes[i] = binary.charCodeAt(i);
    }
    return bytes;
  } catch {
    return null;
  }
}

/**
 * Solana leg: accountSubscribe (base64) on the pool to learn its
 * vaults, then accountSubscribe (jsonParsed) on both vaults; each
 * balance change reprices the vault ratio. Event-driven: silence
 * is normal on a quiet pool, staleness is judged by tick age.
 */
export function connectRaydiumV4Pool(input: {
  request: PriceFeedRequest;
  pool: Extract<PriceFeedPoolRequest, { kind: 'raydium-v4' }>;
  rpcWsUrl: string | null;
  onTick: (tick: PriceTick) => void;
  onClose: () => void;
  socketFactory?: FeedSocketFactory;
  now?: () => number;
}): PoolConnection {
  if (input.pool.liquidityUsd < POOL_LIQUIDITY_FLOOR_USD) {
    return { status: 'thin-pool-refused', close() {} };
  }
  if (!input.rpcWsUrl) return { status: 'no-rpc-url', close() {} };
  const factory = input.socketFactory ?? defaultSocketFactory;
  const now = input.now ?? Date.now;
  const socket: FeedSocket = factory(input.rpcWsUrl);
  let closed = false;
  let nextId = 1;
  let state: RaydiumV4PoolState | null = null;
  const vaultAmounts = new Map<string, string>();
  const subscriptionVault = new Map<number, string>();

  const send = (method: string, params: unknown): number => {
    const id = nextId;
    nextId += 1;
    socket.send(JSON.stringify({ jsonrpc: '2.0', id, method, params }));
    return id;
  };
  const emit = () => {
    if (!state) return;
    const base = vaultAmounts.get(state.baseVault);
    const quote = vaultAmounts.get(state.quoteVault);
    if (base === undefined || quote === undefined) return;
    const priceUsd = raydiumV4PriceUsd({
      baseVaultUiAmount: base,
      quoteVaultUiAmount: quote,
      tokenSide: input.pool.tokenSide,
      otherSideUsdPrice: input.pool.otherSideUsdPrice,
    });
    if (priceUsd === null) return;
    const ts = now();
    const tick = makeTick({
      chain: input.request.chain,
      tokenId: input.request.tokenId,
      symbol: input.request.symbol,
      priceUsd,
      quoteAsset: 'USD',
      source: 'raydium-v4',
      pool: input.pool.poolAddress,
      exchangeTsMs: ts,
      receivedTsMs: ts,
    });
    if (tick) input.onTick(tick);
  };

  socket.onopen = () => {
    send('accountSubscribe', [
      input.pool.poolAddress,
      { encoding: 'base64', commitment: 'confirmed' },
    ]);
  };
  socket.onmessage = (event) => {
    // Iter47: socket frames were JSON-parsed at any size.
    if (closed || typeof event.data !== 'string' || event.data.length > 262_144) return;
    let frame: unknown;
    try {
      frame = JSON.parse(event.data) as unknown;
    } catch {
      return;
    }
    if (!isRecord(frame)) return;
    // Subscription ack: { result: <subscription id>, id: <request id> }
    if (typeof frame.result === 'number' && typeof frame.id === 'number') {
      const pending = pendingVaultByRequestId.get(frame.id);
      if (pending) {
        subscriptionVault.set(frame.result, pending);
        pendingVaultByRequestId.delete(frame.id);
      }
      return;
    }
    if (frame.method !== 'accountNotification' || !isRecord(frame.params)) {
      return;
    }
    const subscription = frame.params.subscription;
    const result = isRecord(frame.params.result) ? frame.params.result : null;
    const value = result && isRecord(result.value) ? result.value : null;
    if (!value) return;
    try {
      if (!state) {
        const data = Array.isArray(value.data) ? value.data[0] : null;
        if (typeof data !== 'string') return;
        const bytes = base64ToBytes(data);
        state = bytes ? decodeRaydiumV4PoolState(bytes) : null;
        if (!state) return;
        for (const vault of [state.baseVault, state.quoteVault]) {
          const id = send('accountSubscribe', [
            vault,
            { encoding: 'jsonParsed', commitment: 'confirmed' },
          ]);
          pendingVaultByRequestId.set(id, vault);
        }
        return;
      }
      if (typeof subscription !== 'number') return;
      const vault = subscriptionVault.get(subscription);
      if (!vault || !isRecord(value.data) || !isRecord(value.data.parsed)) {
        return;
      }
      const info = isRecord(value.data.parsed.info)
        ? value.data.parsed.info
        : null;
      const tokenAmount =
        info && isRecord(info.tokenAmount) ? info.tokenAmount : null;
      const uiAmountString =
        tokenAmount && typeof tokenAmount.uiAmountString === 'string'
          ? tokenAmount.uiAmountString
          : null;
      if (uiAmountString === null) return;
      vaultAmounts.set(vault, uiAmountString);
      emit();
    } catch {
      // A malformed notification is dropped; the feed survives it.
    }
  };
  const pendingVaultByRequestId = new Map<number, string>();
  const handleClose = () => {
    if (closed) return;
    closed = true;
    input.onClose();
  };
  socket.onclose = handleClose;
  socket.onerror = handleClose;

  return {
    status: 'connecting',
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
  };
}

/**
 * EVM leg: slot0() eth_call seeds the price, then eth_subscribe
 * logs on the pool's Swap topic carries each new sqrtPriceX96.
 */
export function connectUniswapV3Pool(input: {
  request: PriceFeedRequest;
  pool: Extract<PriceFeedPoolRequest, { kind: 'uniswap-v3' }>;
  rpcWsUrl: string | null;
  onTick: (tick: PriceTick) => void;
  onClose: () => void;
  socketFactory?: FeedSocketFactory;
  now?: () => number;
}): PoolConnection {
  if (!input.rpcWsUrl) return { status: 'no-rpc-url', close() {} };
  const factory = input.socketFactory ?? defaultSocketFactory;
  const now = input.now ?? Date.now;
  const socket: FeedSocket = factory(input.rpcWsUrl);
  let closed = false;
  let nextId = 1;
  let slot0RequestId = -1;

  const send = (method: string, params: unknown): number => {
    const id = nextId;
    nextId += 1;
    socket.send(JSON.stringify({ jsonrpc: '2.0', id, method, params }));
    return id;
  };
  const emit = (sqrtPriceX96: bigint) => {
    const priceUsd = uniswapV3PriceUsd({
      sqrtPriceX96,
      token0Decimals: input.pool.token0Decimals,
      token1Decimals: input.pool.token1Decimals,
      tokenSide: input.pool.tokenSide,
      otherSideUsdPrice: input.pool.otherSideUsdPrice,
    });
    if (priceUsd === null) return;
    const ts = now();
    const tick = makeTick({
      chain: input.request.chain,
      tokenId: input.request.tokenId,
      symbol: input.request.symbol,
      priceUsd,
      quoteAsset: 'USD',
      source: 'uniswap-v3',
      pool: input.pool.poolAddress,
      exchangeTsMs: ts,
      receivedTsMs: ts,
    });
    if (tick) input.onTick(tick);
  };

  socket.onopen = () => {
    slot0RequestId = send('eth_call', [
      { to: input.pool.poolAddress, data: SLOT0_SELECTOR },
      'latest',
    ]);
    send('eth_subscribe', [
      'logs',
      { address: input.pool.poolAddress, topics: [UNISWAP_V3_SWAP_TOPIC] },
    ]);
  };
  socket.onmessage = (event) => {
    if (closed || typeof event.data !== 'string' || event.data.length > 262_144) return;
    let frame: unknown;
    try {
      frame = JSON.parse(event.data) as unknown;
    } catch {
      return;
    }
    if (!isRecord(frame)) return;
    try {
      if (frame.id === slot0RequestId && typeof frame.result === 'string') {
        const hex = frame.result.startsWith('0x')
          ? frame.result.slice(2)
          : frame.result;
        if (hex.length >= 64 && /^[0-9a-fA-F]+$/.test(hex)) {
          emit(BigInt('0x' + hex.slice(0, 64)));
        }
        return;
      }
      if (frame.method !== 'eth_subscription' || !isRecord(frame.params)) {
        return;
      }
      const result = isRecord(frame.params.result) ? frame.params.result : null;
      if (!result || typeof result.data !== 'string') return;
      const sqrtPriceX96 = sqrtPriceX96FromSwapLogData(result.data);
      if (sqrtPriceX96 !== null) emit(sqrtPriceX96);
    } catch {
      // A malformed notification is dropped; the feed survives it.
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
    status: 'connecting',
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
  };
}
