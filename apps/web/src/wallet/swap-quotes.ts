// Swap quotes — Lane 6 (UX-major programme, 2026-11-26).
//
// READ-ONLY quotes from LI.FI's public routing API (https://li.quest/v1).
// No key, no account: LI.FI's own docs (docs.li.fi, Authentication,
// updated 2026-11-12) say "Public routing endpoints on https://li.quest
// can be used without a key, subject to their rate limits" — without a
// key /quote is 75 requests per 2 hours; a free key from the LI.FI
// Partner Portal (portal.li.fi) raises the limit. Verified live
// first-hand from loud-stone 2026-11-26, no key, no header:
//   ETH (chain 1) 0.1 -> USDC.e on Polygon (137): toAmount 167627101
//   (~$167.74) via Layerswap, LI.FI fee $0.42, gas $0.018, 15 s.
//   SOL -> USDC on Solana: toAmount 7039786 (~$7.05) via dflow,
//   gas $0.0021.
// Jupiter's api.jup.ag/swap/v1/quote was also verified live the same day
// (0.1 SOL -> 7.058749 USDC, no key) but is Solana-only, so LI.FI is the
// single quote source: it covers same-chain swaps and cross-chain
// bridges for EVM chains + Solana.
//
// EXECUTION. The LI.FI response also carries a `transactionRequest`
// (ready-to-sign calldata: to, data, value, gasPrice, gasLimit) —
// this module parses and returns it as `SwapQuote.execution`, and the
// Swap screen executes it (swap-execution programme, 2026-11-29):
// approval where the from-token is an ERC-20, then sign offline with
// the vault key and broadcast through the chain's mainnet adapter
// (wallet/send.ts `signEvmCalldataOffline` + `broadcastSigned`).
// A quote whose response carries no usable transactionRequest still
// parses for display, with `execution: null` — the screen then says
// execution is unavailable for that quote instead of guessing a
// transaction. Nothing here signs or broadcasts: this module only
// carries the provider's own payload through, validated field by
// field, so a malformed payload can never reach the signer. Since
// P2.5 (2026-12-24) the router is pinned: `to` (and the approval
// spender, when named) must equal the LiFiDiamond published for the
// source chain (wallet/lifi-diamond.ts) or execution is refused.
//
// What LI.FI cannot quote: chains it does not support (BTC, TRX, TON
// and the non-EVM expansion chains have no LI.FI chain id here), and
// pairs with no liquidity — both surface as `no-route`, never as a
// guessed number. A failed fetch surfaces as `unavailable` with a
// human sentence; the raw provider error is never rendered.
import { chainConfig } from './chains';
import { isRecord, ownValue, readBoundedBodyJson } from './guards';
import { isPinnedLifiDiamond } from './lifi-diamond';
import { isBoundSwapCalldata } from './swap-calldata';
import type { ChainId } from '../engine/boundary';

/** LI.FI public routing API base. Keyless; see the module note. */
const LIFI_QUOTE_BASE_URL = 'https://li.quest/v1';
const LIFI_QUOTE_URL = `${LIFI_QUOTE_BASE_URL}/quote`;
/** Slippage tolerance sent with every quote, as a decimal (0.01 = 1%). */
export const LIFI_SLIPPAGE = 0.01;
/**
 * Library-level slippage bound (error-fix 2026-12-25): valid
 * tolerance is a finite decimal 0–0.5 (0–50%); a negative or
 * >1 value would invert or erase the minimum-received meaning.
 */
export const LIFI_MAX_SLIPPAGE = 0.5;

export function isValidLifiSlippage(value: number): boolean {
  return Number.isFinite(value) && value >= 0 && value <= LIFI_MAX_SLIPPAGE;
}
/** A LI.FI quote is stale 60 s after it was fetched — same bar as gas.zip. */
export const SWAP_QUOTE_STALE_MS = 60_000;
/** LI.FI chain id for Solana (its non-EVM chain ids are not EVM ids). */
export const LIFI_SOLANA_CHAIN_ID = 1151111081099710;
/** Native-token placeholder LI.FI expects on EVM chains. */
const LIFI_NATIVE_EVM_ADDRESS =
  '0x0000000000000000000000000000000000000000';
/** Native-token placeholder LI.FI expects on Solana. */
const LIFI_NATIVE_SOL_ADDRESS = '11111111111111111111111111111111';
/** One quote attempt gets 15 s; a hung provider must not hang the form. */
const LIFI_QUOTE_TIMEOUT_MS = 15_000;

/**
 * LI.FI chain id for a Bawa chain, or null when LI.FI cannot route it.
 * EVM chains use their own chain id; Solana uses its LI.FI id; every
 * other chain (BTC, TRX, TON, the non-EVM expansion chains, Cardano,
 * Kaspa, Starknet) has no LI.FI route and is honestly unquotable.
 */
export function lifiChainIdFor(chain: ChainId): number | null {
  if (chain === 'sol') return LIFI_SOLANA_CHAIN_ID;
  return chainConfig(chain).evmChainId;
}

/** One side of a swap: the native coin or one verified token. */
export type SwapTokenChoice =
  | { kind: 'native'; symbol: string; decimals: number }
  | {
      kind: 'token';
      contract: string;
      symbol: string;
      decimals: number;
    };

/** The token address LI.FI expects for a choice on a chain. */
export function lifiTokenAddress(chain: ChainId, token: SwapTokenChoice): string {
  if (token.kind === 'token') return token.contract;
  return chain === 'sol' ? LIFI_NATIVE_SOL_ADDRESS : LIFI_NATIVE_EVM_ADDRESS;
}

/** The ready-to-sign transaction LI.FI returns with a quote. */
export interface SwapExecutionRequest {
  /** Router/bridge contract the transaction calls. */
  to: string;
  /** Native value the transaction carries, in the source chain's smallest units. */
  valueBaseUnits: string;
  /** Calldata the router executes. */
  data: string;
  /** Gas limit LI.FI estimated, or null when it did not report one. */
  gasLimitBaseUnits: string | null;
  /** Gas price LI.FI quoted, or null when it did not report one. */
  gasPriceBaseUnits: string | null;
  /** Sender LI.FI priced for (the from address), or null. */
  from: string | null;
  /** Chain id LI.FI priced for, or null. */
  chainId: number | null;
}

/** A live LI.FI quote, parsed down to what the screen shows. */
export interface SwapQuote {
  /** Bridge/DEX that would execute the route (e.g. 'layerswap'). */
  tool: string;
  /** Amount the recipient would get, in the destination token's units. */
  toAmountBaseUnits: string;
  /** Minimum received at the quoted slippage, same units. */
  toAmountMinBaseUnits: string;
  /** What the sender pays, in USD (LI.FI's own figure). */
  fromAmountUsd: string | null;
  /** What the recipient gets, in USD (LI.FI's own figure). */
  toAmountUsd: string | null;
  /** Bridge + aggregator fees, in USD (sum of the response feeCosts). */
  feeUsd: string | null;
  /** Network gas for the route, in USD (sum of the response gasCosts). */
  gasUsd: string | null;
  /** Rough settlement time in seconds (LI.FI executionDuration). */
  executionDurationSeconds: number | null;
  /** Epoch ms the quote was fetched — quotes stale in ~60 s. */
  fetchedAtMs: number;
  /**
   * The ready-to-sign transaction for this quote, or null when LI.FI
   * did not return a usable one. The screen executes only a
   * non-null request, and only after the user reviews it.
   */
  execution: SwapExecutionRequest | null;
}

export type SwapQuoteResult =
  | { status: 'ok'; quote: SwapQuote }
  | { status: 'no-route' }
  | { status: 'unavailable'; reason: string };

export interface SwapQuoteInput {
  fromChain: ChainId;
  toChain: ChainId;
  fromToken: SwapTokenChoice;
  toToken: SwapTokenChoice;
  /** Amount to swap, in the source token's smallest units. */
  fromAmountBaseUnits: string;
  /** Sender address on the source chain (LI.FI needs it for the quote). */
  fromAddress: string;
  /** Recipient address on the destination chain. */
  toAddress: string;
  /** Slippage tolerance as a decimal (0.01 = 1%). Defaults to LIFI_SLIPPAGE. */
  slippage?: number;
}

interface SwapQuoteDeps {
  fetchFn?: typeof fetch;
}

function asDecimalString(value: unknown): string | null {
  // Iter40: bound the total length like money.ts/decimal.ts
  // (1,000 digits) — an unbounded provider string must fail
  // fast, never freeze the swap screen in a BigInt conversion.
  if (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^-?\d+(\.\d+)?$/.test(value)
  ) {
    return value;
  }
  if (typeof value === 'number' && Number.isFinite(value)) {
    const text = String(value);
    return /^-?\d+(\.\d+)?$/.test(text) ? text : null;
  }
  return null;
}

function asBaseUnits(value: unknown): string | null {
  // Iter40: 1,000-digit bound, as in asDecimalString above.
  if (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^\d+$/.test(value)
  ) {
    return value;
  }
  if (typeof value === 'number' && Number.isSafeInteger(value) && value >= 0) {
    return String(value);
  }
  return null;
}

/** A 0x hex quantity ("0x16345785d8a0000") as a decimal string, or null. */
function asHexQuantity(value: unknown): string | null {
  if (typeof value !== 'string' || !/^0x[0-9a-fA-F]+$/.test(value)) return null;
  try {
    return BigInt(value).toString();
  } catch {
    return null;
  }
}

function isHexData(value: unknown): value is string {
  // Iter48: bound calldata before the regex and retention.
  return (
    typeof value === 'string' &&
    value.length <= 200_002 &&
    /^0x([0-9a-fA-F]{2})*$/.test(value)
  );
}

function isEvmAddress(value: unknown): value is string {
  return typeof value === 'string' && /^0x[0-9a-fA-F]{40}$/.test(value);
}

/**
 * Parse LI.FI's `transactionRequest` into the ready-to-sign
 * transaction, or null when the response carries none — or one too
 * malformed to sign (a bad `to` or `data` must never reach the
 * signer; the quote itself still parses for display, with
 * `execution: null`). Hex quantities become decimal strings, the
 * same units the signer takes.
 *
 * Router pinning (P2.5, 2026-12-24): `to` must equal the pinned
 * LiFiDiamond for the source chain (wallet/lifi-diamond.ts), and
 * `estimate.approvalAddress`, when the response carries one, must
 * equal it too — the approval spender is the diamond, so a quote
 * naming any other spender is refused execution. A source chain
 * with no pinned diamond (including Solana) fails closed.
 */
function parseExecutionRequest(
  raw: unknown,
  fromChainId: number,
  approvalAddress: unknown,
  bound: {
    fromAmountBaseUnits: string;
    toAmountBaseUnits: string;
    toAmountMinBaseUnits: string;
    recipient: string;
    /** ERC-20 from-token: approvalAddress must be named and pinned. */
    requireApprovalAddress: boolean;
  },
): SwapExecutionRequest | null {
  if (!isRecord(raw)) return null;
  const to = ownValue(raw, 'to');
  const data = ownValue(raw, 'data');
  if (!isEvmAddress(to) || !isHexData(data)) return null;
  if (!isPinnedLifiDiamond(fromChainId, to)) return null;
  // Lane B calldata guard: pinning proves where the call goes, not
  // what it asks. Empty/selector-only payloads, ERC-20
  // approve/transfer selectors (top-level or nested), and
  // payloads not carrying the reviewed amount and recipient as
  // head argument words are refused execution (the quote stays
  // display-only). Presence check, not a facet decode.
  if (
    !isBoundSwapCalldata(data, {
      fromAmountBaseUnits: bound.fromAmountBaseUnits,
      toAmountBaseUnits: bound.toAmountBaseUnits,
      toAmountMinBaseUnits: bound.toAmountMinBaseUnits,
      recipient: bound.recipient,
    })
  ) {
    return null;
  }
  if (
    approvalAddress !== undefined &&
    approvalAddress !== null &&
    (!isEvmAddress(approvalAddress) ||
      !isPinnedLifiDiamond(fromChainId, approvalAddress))
  ) {
    return null;
  }
  // A031 (2026-12-26): an ERC-20 source token needs an
  // approval spender; when the response does not name one,
  // execution is refused rather than assuming the diamond.
  // (Velora already required its spender; LI.FI now matches.)
  if (
    bound.requireApprovalAddress &&
    (approvalAddress === undefined || approvalAddress === null)
  ) {
    return null;
  }
  const value = asHexQuantity(ownValue(raw, 'value'));
  if (value === null) return null;
  const gasLimitRaw = ownValue(raw, 'gasLimit');
  const gasPriceRaw = ownValue(raw, 'gasPrice');
  const gasLimit =
    gasLimitRaw === undefined || gasLimitRaw === null
      ? null
      : asHexQuantity(gasLimitRaw);
  const gasPrice =
    gasPriceRaw === undefined || gasPriceRaw === null
      ? null
      : asHexQuantity(gasPriceRaw);
  if (gasLimitRaw !== undefined && gasLimitRaw !== null && gasLimit === null) {
    return null;
  }
  if (gasPriceRaw !== undefined && gasPriceRaw !== null && gasPrice === null) {
    return null;
  }
  const from = ownValue(raw, 'from');
  const chainId = ownValue(raw, 'chainId');
  // A transaction priced for another chain must never be signed here.
  if (
    chainId !== undefined &&
    chainId !== null &&
    chainId !== fromChainId
  ) {
    return null;
  }
  return {
    to,
    valueBaseUnits: value,
    data,
    gasLimitBaseUnits: gasLimit,
    gasPriceBaseUnits: gasPrice,
    from: isEvmAddress(from) ? from : null,
    chainId:
      typeof chainId === 'number' && Number.isSafeInteger(chainId)
        ? chainId
        : null,
  };
}

/** One decimal USD figure, rounded half-up to 4 decimals, as integer
 * micro-units (1 unit = $0.0001), or null when not a decimal string.
 * L-24/L-26: USD sums must be exact — 0.1 + 0.2 is 0.3000, never
 * 0.30000000000000004 — so every figure is rounded once to the
 * 4-decimal display precision and summed as BigInt below. */
export function usdToMicroUnits(value: string): bigint | null {
  if (value.length > 1_000) return null;
  const match = /^(-?)(\d+)(?:\.(\d+))?$/.exec(value);
  if (match === null) return null;
  const sign = match[1] === '-' ? -1n : 1n;
  const whole = BigInt(match[2] ?? '0');
  let fraction = match[3] ?? '';
  let carry = 0n;
  if (fraction.length > 4) {
    if (Number(fraction[4]) >= 5) carry = 1n;
    fraction = fraction.slice(0, 4);
  }
  fraction = fraction.padEnd(4, '0');
  return sign * (whole * 10000n + BigInt(fraction) + carry);
}

/** Format integer micro-units as a 4-decimal USD string. */
export function microUnitsToUsd(total: bigint): string {
  const sign = total < 0n ? '-' : '';
  const abs = total < 0n ? -total : total;
  return `${sign}${(abs / 10000n).toString()}.${(abs % 10000n).toString().padStart(4, '0')}`;
}

/** Sum the amountUSD fields of a LI.FI cost list, or null when none. Exact (L-24): integer micro-units, never floats. */
function sumUsdCosts(costs: unknown): string | null {
  if (!Array.isArray(costs) || costs.length > 100) return null;
  let total = 0n;
  let seen = false;
  for (const cost of costs) {
    if (!isRecord(cost)) continue;
    const usd = asDecimalString(ownValue(cost, 'amountUSD'));
    if (usd === null) continue;
    const micro = usdToMicroUnits(usd);
    if (micro === null) continue;
    total += micro;
    seen = true;
  }
  return seen ? microUnitsToUsd(total) : null;
}

function parseQuote(
  raw: unknown,
  fromChainId: number,
  bound: {
    fromAmountBaseUnits: string;
    recipient: string;
    toChainId: number;
    fromTokenAddress: string;
    toTokenAddress: string;
    requireApprovalAddress: boolean;
  },
): SwapQuote | null {
  // A031 (2026-12-26): bind the response identity to the
  // request. The action block must name the same source and
  // destination chains, the same source and destination
  // tokens, the same source amount and the same recipient
  // the user asked for — a response for a different swap is
  // not a quote for this one, however well-formed its
  // amounts look. Native tokens compare by the placeholder
  // address LI.FI itself uses for them.
  const action = isRecord(raw) ? ownValue(raw, 'action') : null;
  if (!isRecord(action)) return null;
  const actionFromToken = ownValue(action, 'fromToken');
  const actionToToken = ownValue(action, 'toToken');
  if (!isRecord(actionFromToken) || !isRecord(actionToToken)) return null;
  const sameAddress = (a: unknown, b: string): boolean =>
    typeof a === 'string' &&
    (isEvmAddress(a) && isEvmAddress(b)
      ? a.toLowerCase() === b.toLowerCase()
      : a === b);
  if (
    ownValue(actionFromToken, 'chainId') !== fromChainId ||
    ownValue(actionToToken, 'chainId') !== bound.toChainId ||
    !sameAddress(ownValue(actionFromToken, 'address'), bound.fromTokenAddress) ||
    !sameAddress(ownValue(actionToToken, 'address'), bound.toTokenAddress) ||
    asBaseUnits(ownValue(action, 'fromAmount')) !== bound.fromAmountBaseUnits ||
    !sameAddress(ownValue(action, 'toAddress'), bound.recipient)
  ) {
    return null;
  }
  if (!isRecord(raw)) return null;
  const estimate = ownValue(raw, 'estimate');
  if (!isRecord(estimate)) return null;
  const tool = ownValue(raw, 'tool');
  const toAmount = asBaseUnits(ownValue(estimate, 'toAmount'));
  const toAmountMin = asBaseUnits(ownValue(estimate, 'toAmountMin'));
  if (typeof tool !== 'string' || tool.length === 0 || tool.length > 128) return null;
  if (toAmount === null || toAmountMin === null) return null;
  // L-24: a minimum above the quoted amount is an inconsistent
  // quote — the screen would show a guarantee the route cannot meet.
  if (BigInt(toAmountMin) > BigInt(toAmount)) return null;
  const duration = ownValue(estimate, 'executionDuration');
  return {
    tool,
    toAmountBaseUnits: toAmount,
    toAmountMinBaseUnits: toAmountMin,
    fromAmountUsd: asDecimalString(ownValue(estimate, 'fromAmountUSD')),
    toAmountUsd: asDecimalString(ownValue(estimate, 'toAmountUSD')),
    feeUsd: sumUsdCosts(ownValue(estimate, 'feeCosts')),
    gasUsd: sumUsdCosts(ownValue(estimate, 'gasCosts')),
    executionDurationSeconds:
      typeof duration === 'number' &&
      Number.isFinite(duration) &&
      duration >= 0 &&
      duration <= 604_800
        ? Math.round(duration)
        : null,
    fetchedAtMs: Date.now(),
    execution: parseExecutionRequest(
      ownValue(raw, 'transactionRequest'),
      fromChainId,
      ownValue(estimate, 'approvalAddress'),
      {
        fromAmountBaseUnits: bound.fromAmountBaseUnits,
        toAmountBaseUnits: toAmount,
        toAmountMinBaseUnits: toAmountMin,
        recipient: bound.recipient,
        requireApprovalAddress: bound.requireApprovalAddress,
      },
    ),
  };
}

const RATE_LIMITED_MESSAGE =
  'Swap quotes are rate-limited right now. Try again in a little while.';
const UNAVAILABLE_MESSAGE =
  'Swap quotes are unavailable right now. Check your connection and try again.';

/**
 * True when a LI.FI quote is older than the staleness bar — the screen
 * says so instead of showing a minute-old price as live.
 */
export function isSwapQuoteStale(
  quote: SwapQuote,
  nowMs = Date.now(),
): boolean {
  return nowMs - quote.fetchedAtMs > SWAP_QUOTE_STALE_MS;
}

/**
 * Fetch one LI.FI quote. The caller passes real addresses and a real
 * amount; the result is the provider's own numbers or an honest
 * no-route/unavailable — never a fallback or invented figure.
 */
export async function fetchSwapQuote(
  input: SwapQuoteInput,
  deps: SwapQuoteDeps = {},
): Promise<SwapQuoteResult> {
  const fromChainId = lifiChainIdFor(input.fromChain);
  const toChainId = lifiChainIdFor(input.toChain);
  if (fromChainId === null || toChainId === null) return { status: 'no-route' };
  if (!isValidLifiSlippage(input.slippage ?? LIFI_SLIPPAGE)) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  const fetchFn = deps.fetchFn ?? (typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  const params = new URLSearchParams({
    fromChain: String(fromChainId),
    toChain: String(toChainId),
    fromToken: lifiTokenAddress(input.fromChain, input.fromToken),
    toToken: lifiTokenAddress(input.toChain, input.toToken),
    fromAmount: input.fromAmountBaseUnits,
    fromAddress: input.fromAddress,
    toAddress: input.toAddress,
    slippage: String(input.slippage ?? LIFI_SLIPPAGE),
  });
  let response: Response;
  try {
    response = await fetchFn(`${LIFI_QUOTE_URL}?${params.toString()}`, {
      signal: AbortSignal.timeout(LIFI_QUOTE_TIMEOUT_MS),
    });
  } catch {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  let raw: unknown = null;
  try {
    // Iter50: cap the quote body before parsing; oversized
    // reads as unavailable below, never truncated.
    raw = await readBoundedBodyJson(response, 4_000_000);
  } catch {
    raw = null;
  }
  if (!response.ok) {
    if (response.status === 429) {
      return { status: 'unavailable', reason: RATE_LIMITED_MESSAGE };
    }
    const message =
      isRecord(raw) && typeof ownValue(raw, 'message') === 'string'
        ? (ownValue(raw, 'message') as string)
        : '';
    if (message.length <= 512 && /no route/i.test(message)) return { status: 'no-route' };
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  const quote = parseQuote(raw, fromChainId, {
    fromAmountBaseUnits: input.fromAmountBaseUnits,
    recipient: input.toAddress,
    toChainId,
    fromTokenAddress: lifiTokenAddress(input.fromChain, input.fromToken),
    toTokenAddress: lifiTokenAddress(input.toChain, input.toToken),
    requireApprovalAddress: input.fromToken.kind === 'token',
  });
  // A 200 whose body does not parse is a provider hiccup, not proof
  // that no route exists — Relay maps the same case to unavailable,
  // and so must LI.FI (A-6).
  if (quote === null) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  return { status: 'ok', quote };
}

/**
 * Format a LI.FI USD figure ("167.7414") as "$167.74". Null in, null
 * out — a missing USD figure renders as no dollar value, never $0.00.
 */
export function formatQuoteUsd(value: string | null | undefined): string | null {
  if (value === null || value === undefined) return null;
  // Iter39: read the figure as an exact decimal string, never
  // through Number. Number('') is 0, so a blank provider figure
  // rendered as a false $0.00; hex and scientific strings
  // parsed as numbers; a positive sub-cent figure rounded to
  // $0.00; and a huge figure rendered exponential ($1e+21).
  // A genuine zero still shows $0.00.
  if (value.length > 1_000) return null;
  const match = /^(\d+)(?:\.(\d+))?$/.exec(value.trim());
  if (match === null) return null;
  const whole = (match[1] as string).replace(/^0+(?=\d)/, '');
  const fraction = match[2] ?? '';
  const positive = whole !== '0' || /[1-9]/.test(fraction);
  if (!positive) return '$0.00';
  const centsText = (fraction + '00').slice(0, 2);
  const roundUp = fraction.length > 2 && Number(fraction[2]) >= 5;
  let cents = BigInt(whole) * 100n + BigInt(centsText) + (roundUp ? 1n : 0n);
  if (cents === 0n) return '<$0.01';
  const dollars = cents / 100n;
  cents %= 100n;
  // Iter59: group thousands like every other dollar figure
  // ("$1234567.89" read ungrouped beside grouped totals).
  const groupedDollars = dollars
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `$${groupedDollars}.${cents.toString().padStart(2, '0')}`;
}
