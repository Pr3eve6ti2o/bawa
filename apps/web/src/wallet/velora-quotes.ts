// VeloraDEX quotes + swap transactions — swap-execution lane, 2026-11-29.
//
// Velora (formerly ParaSwap) is the no-key EVM swap source Bawa
// lacked: MultiPath routing across DEXs, MEV-aware, no API key.
// Verified live first-hand from loud-stone 2026-11-29, no key:
//   0.1 ETH -> 166.126609 USDC (block 26522213, uniswapv3) and
//   0.1 ETH -> 2173.5137855914268 POL, via getRate; buildTx for the
//   same quote returns a ready-to-sign transaction (to
//   0x6a000f20005980200259b80c5102003040001068, value 0.1 ETH,
//   gas 215013, gasPrice 100579361, 1034-char calldata).
//
// Dependency: `@velora-dex/sdk` 11.0.2, exact pin, MIT (LICENSE in
// the package; repo https://github.com/VeloraDEX/sdk). Used as a
// dependency only — no code copied from it. Only its swap methods
// are constructed (`constructGetRate`, `constructBuildTx`), with the
// SDK's own fetch fetcher (`constructFetchFetcher`) — no axios in
// this tree, no contract caller: approvals are built by hand in
// swap-execution.ts (raw calldata, repo style), and signing stays
// with the vault key (wallet/send.ts `signEvmCalldataOffline`).
//
// Scope: same-chain EVM swaps on Velora's 7 chains (Ethereum,
// Polygon, BSC, Avalanche, Arbitrum, Optimism, Base). Fantom was
// dropped 2026-12-24: a live api.velora.xyz probe answered
// "Invalid network. Supported chains: 1, 10, 56, 100, 130, 137,
// 146, 999, 4663, 8453, 42161, 43114" for network 250, so offering
// Fantom as a Velora pair was a dead, unverified path.
// Cross-chain pairs are not Velora's — they return `no-route`
// without touching the network, and the comparison says so.
//
// Router/spender pinning (Lane P2, 2026-12-24): the AugustusSwapper
// below is pinned from REAL live fixtures, not provider trust —
// getRate native->stable on all 7 chains plus an ERC-20-source
// quote (100 USDC -> ETH, block 26695927) each returned
// tokenTransferProxy 0x6a000f20005980200259b80c5102003040001068
// (blocks: eth 26695926, matic 99571844, bsc 141101131, avax
// 103922345, arb 536099188, op 161232259, base 74364608). A quote
// naming any other proxy, or a buildTx calling any other contract,
// is refused in this library — so the ERC-20 approval spender
// (the built transaction's `to`) is the pinned router, never a
// provider-named address. buildTx itself could not be re-fixtured
// live that day (it balance-checks the sender; the fixture address
// is unfunded) — the 2026-11-29 buildTx fixture above already
// shows `to` = this same address on Ethereum.
// Slippage is 1% (100 bps) by default, the same as LI.FI's
// LIFI_SLIPPAGE — the caller may pass its own tolerance instead.
import {
  constructBuildTx,
  constructFetchFetcher,
  constructGetRate,
  type OptimalRate,
} from '@velora-dex/sdk';
import { isRecord, ownValue } from './guards';
import { isBoundSwapCalldata } from './swap-calldata';
import type { ChainId } from '../engine/boundary';
import type { SwapTokenChoice } from './swap-quotes';

/** Velora (ParaSwap) public API base — the SDK's own default. */
export const VELORA_API_URL = 'https://api.velora.xyz';
/** Slippage sent with every Velora quote/build, in basis points (100 = 1%). */
export const VELORA_SLIPPAGE_BPS = 100;
/**
 * Library-level slippage bound (error-fix 2026-12-25): the screen
 * already limits custom slippage, but a library caller could pass
 * >10000 bps (negative minimum received) or a negative value
 * (minimum above the quote). Valid tolerance is an integer
 * 0–5000 bps (0–50%); anything else is refused before the network.
 */
export const VELORA_MAX_SLIPPAGE_BPS = 5_000;

export function isValidSlippageBps(value: number): boolean {
  return (
    Number.isInteger(value) && value >= 0 && value <= VELORA_MAX_SLIPPAGE_BPS
  );
}
/** One quote/build attempt gets 15 s; a hung provider must not hang the form. */
const VELORA_TIMEOUT_MS = 15_000;
/** Native-token placeholder Velora expects on EVM chains. */
const VELORA_NATIVE_EVM_ADDRESS =
  '0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee';
/**
 * The pinned Velora router (AugustusSwapper) on every chain this
 * wallet offers Velora on — see the fixture evidence in the module
 * note. The quote's tokenTransferProxy, the built transaction's
 * `to`, and therefore the ERC-20 approval spender must all be this
 * address; anything else is refused before any key is used.
 */
export const VELORA_ROUTER_ADDRESS =
  '0x6a000f20005980200259b80c5102003040001068';

/** True only for the pinned Velora address — the router the swap
 * calls and, separately checked, the approval spender allowed to
 * spend the token; the fixtures show both roles at this address. */
export function isPinnedVeloraRouter(address: unknown): address is string {
  return (
    typeof address === 'string' &&
    address.toLowerCase() === VELORA_ROUTER_ADDRESS
  );
}

/**
 * Velora chain id for a Bawa chain, or null when Velora does not
 * serve it. Explicit allowlist — only the 7 chains with a live
 * pinned-router fixture (module note) are offered; Fantom (250)
 * is refused by the live API and must not be offered.
 */
export function veloraChainIdFor(chain: ChainId): number | null {
  switch (chain) {
    case 'eth':
      return 1;
    case 'matic':
      return 137;
    case 'bsc':
      return 56;
    case 'avax':
      return 43114;
    case 'arb':
      return 42161;
    case 'op':
      return 10;
    case 'base':
      return 8453;
    default:
      return null;
  }
}

/** The token address Velora expects for a choice on an EVM chain. */
export function veloraTokenAddress(token: SwapTokenChoice): string {
  return token.kind === 'token'
    ? token.contract
    : VELORA_NATIVE_EVM_ADDRESS;
}

/** A live Velora quote, parsed down to what the screen shows + needs to execute. */
export interface VeloraQuote {
  /** Amount the recipient would get, in the destination token's units. */
  toAmountBaseUnits: string;
  /**
   * Minimum received at the quoted slippage, same units — the
   * quoted amount scaled down by the slippage, floored, exactly
   * what the built transaction enforces on-chain.
   */
  toAmountMinBaseUnits: string;
  /** What the recipient gets, in USD (Velora's own figure). */
  toAmountUsd: string | null;
  /** Network gas for the route, in USD (Velora's own figure). */
  gasUsd: string | null;
  /**
   * The contract the swap (and any approval) targets — the
   * AugustusSwapper from the price route. The approval spender
   * and the built transaction's `to` are this address.
   */
  tokenTransferProxy: string;
  /**
   * The SDK price route, kept for buildTx. Opaque to the screen —
   * the screen shows the parsed amounts above, never this object.
   */
  priceRoute: OptimalRate;
  /** Epoch ms the quote was fetched — quotes stale in ~60 s. */
  fetchedAtMs: number;
}

export type VeloraQuoteResult =
  | { status: 'ok'; quote: VeloraQuote }
  | { status: 'no-route' }
  | { status: 'unavailable'; reason: string };

export interface VeloraQuoteInput {
  fromChain: ChainId;
  toChain: ChainId;
  fromToken: SwapTokenChoice;
  toToken: SwapTokenChoice;
  /** Amount to swap, in the source token's smallest units. */
  fromAmountBaseUnits: string;
  /** Sender address on the source chain (Velora needs it for the quote). */
  fromAddress: string;
  /** Slippage tolerance in basis points (100 = 1%). Defaults to VELORA_SLIPPAGE_BPS. */
  slippageBps?: number;
}

interface VeloraQuoteDeps {
  /** Fetcher override (tests); otherwise the SDK's fetch fetcher. */
  fetcher?: Parameters<typeof constructGetRate>[0]['fetcher'];
  /** Quote wait budget override (tests); default VELORA_TIMEOUT_MS. */
  timeoutMs?: number;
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

function isEvmAddress(value: unknown): value is string {
  return typeof value === 'string' && /^0x[0-9a-fA-F]{40}$/.test(value);
}

function parseVeloraQuote(
  raw: unknown,
  slippageBps: number,
): VeloraQuote | null {
  if (!isValidSlippageBps(slippageBps)) return null;
  if (!isRecord(raw)) return null;
  const destAmount = asBaseUnits(ownValue(raw, 'destAmount'));
  const proxy = ownValue(raw, 'tokenTransferProxy');
  // Lane P2: the proxy is the approval spender — it must be the
  // pinned AugustusSwapper from the live fixtures, not merely a
  // well-formed provider-named address.
  if (destAmount === null || !isPinnedVeloraRouter(proxy)) return null;
  // L-25 (minimum): the provider returns NO minimum to read — the
  // SDK's OptimalRate (@paraswap/core, via @velora-dex/sdk 11.0.2)
  // carries destAmount / destAmountAfterFee / destUSD and no minimum
  // field, and getRate returns that type. So the minimum is the
  // quoted amount scaled down by the same slippage the built
  // transaction enforces (buildVeloraSwapTx passes
  // VELORA_SLIPPAGE_BPS to buildTx), floored, in exact BigInt —
  // never a float, never a second slippage constant.
  // Iter49: the raw route is retained for the build call;
  // cap its serialised size so a provider cannot park an
  // unbounded object in swap state for the quote lifetime.
  try {
    if (JSON.stringify(raw).length > 1_000_000) return null;
  } catch {
    return null;
  }
  let toAmountMin: string;
  try {
    toAmountMin = (
      (BigInt(destAmount) * BigInt(10_000 - slippageBps)) /
      10_000n
    ).toString();
  } catch {
    return null;
  }
  return {
    toAmountBaseUnits: destAmount,
    toAmountMinBaseUnits: toAmountMin,
    toAmountUsd: asDecimalString(ownValue(raw, 'destUSD')),
    gasUsd: asDecimalString(ownValue(raw, 'gasCostUSD')),
    tokenTransferProxy: proxy,
    priceRoute: raw as OptimalRate,
    fetchedAtMs: Date.now(),
  };
}

const RATE_LIMITED_MESSAGE =
  'Velora quotes are rate-limited right now. Try again in a little while.';
const UNAVAILABLE_MESSAGE =
  'Velora quotes are unavailable right now. Check your connection and try again.';

function mapVeloraError(error: unknown): VeloraQuoteResult {
  const message = error instanceof Error ? error.message : '';
  // Iter49: never regex-scan an unbounded provider message.
  if (
    message.length <= 4_096 &&
    /no route|no-route|no quotes|price route not found/i.test(message)
  ) {
    return { status: 'no-route' };
  }
  // The SDK throws its FetcherError (an instanceof check the SDK
  // owns); read the same fields structurally instead, so the
  // mapping also holds for the fetch fetcher's plain failures and
  // stays testable without constructing the SDK's class.
  if (isRecord(error)) {
    const status = ownValue(error, 'status');
    if (status === 429) {
      return { status: 'unavailable', reason: RATE_LIMITED_MESSAGE };
    }
    const response = ownValue(error, 'response');
    if (isRecord(response)) {
      const data = ownValue(response, 'data');
      if (isRecord(data)) {
        const dataMessage = ownValue(data, 'message');
        if (
          typeof dataMessage === 'string' &&
          dataMessage.length <= 4_096 &&
          /no route/i.test(dataMessage)
        ) {
          return { status: 'no-route' };
        }
      }
    }
  }
  return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
}

/**
 * Fetch one Velora quote. Same-chain EVM pairs only — a cross-chain
 * pair, or a chain Velora does not serve, returns `no-route`
 * without touching the network. The result is the provider's own
 * numbers or an honest no-route/unavailable — never a fallback or
 * invented figure.
 */
export async function fetchVeloraQuote(
  input: VeloraQuoteInput,
  deps: VeloraQuoteDeps = {},
): Promise<VeloraQuoteResult> {
  const chainId = veloraChainIdFor(input.fromChain);
  if (
    chainId === null ||
    input.fromChain !== input.toChain ||
    veloraChainIdFor(input.toChain) === null
  ) {
    return { status: 'no-route' };
  }
  const slippageBps = input.slippageBps ?? VELORA_SLIPPAGE_BPS;
  if (!isValidSlippageBps(slippageBps)) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  const timeoutMs = deps.timeoutMs ?? VELORA_TIMEOUT_MS;
  const fetcher = deps.fetcher ?? constructFetchFetcher(typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  const { getRate } = constructGetRate({
    chainId,
    apiURL: VELORA_API_URL,
    fetcher,
  });
  let raw: unknown;
  // L-25: the timeout is cleared when the quote lands — without this
  // the timer fires 15 s later and rejects a promise nobody listens
  // to (an unhandled rejection), and keeps the event loop alive.
  let timeoutId: ReturnType<typeof setTimeout> | undefined;
  try {
    raw = await Promise.race([
      getRate({
        srcToken: veloraTokenAddress(input.fromToken),
        destToken: veloraTokenAddress(input.toToken),
        amount: input.fromAmountBaseUnits,
        userAddress: input.fromAddress,
        side: 'SELL',
        srcDecimals: input.fromToken.decimals,
        destDecimals: input.toToken.decimals,
      }),
      new Promise<never>((_resolve, reject) => {
        timeoutId = setTimeout(
          () => reject(new Error('Velora quote timed out.')),
          timeoutMs,
        );
      }),
    ]);
  } catch (error: unknown) {
    return mapVeloraError(error);
  } finally {
    if (timeoutId !== undefined) clearTimeout(timeoutId);
  }
  const quote = parseVeloraQuote(raw, slippageBps);
  if (quote === null) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  return { status: 'ok', quote };
}

/** The ready-to-sign transaction Velora builds for a quote. */
export interface VeloraExecutionRequest {
  /** AugustusSwapper — the contract the transaction calls. */
  to: string;
  /** Native value the transaction carries, in the source chain's smallest units. */
  valueBaseUnits: string;
  /** Calldata the router executes. */
  data: string;
  /** Gas limit Velora estimated, or null when it did not report one. */
  gasLimitBaseUnits: string | null;
  /** Gas price Velora quoted (legacy, or the max fee when EIP-1559), or null. */
  gasPriceBaseUnits: string | null;
  /**
   * EVM chain id the provider built the transaction for — read from
   * the buildTx response, never stamped from the request (C-M03).
   */
  chainId: number;
  /**
   * Sender the provider built the transaction for — read from the
   * buildTx response, never stamped from the request (C-M03).
   */
  from: string;
}

export interface VeloraBuildTxInput {
  fromChain: ChainId;
  /** The quote the transaction is built from (carries the price route). */
  quote: VeloraQuote;
  fromToken: SwapTokenChoice;
  toToken: SwapTokenChoice;
  /** Amount to swap, in the source token's smallest units. */
  fromAmountBaseUnits: string;
  /** Sender address on the source chain. */
  fromAddress: string;
  /** Recipient address on the destination chain (same chain here). */
  toAddress: string;
  /** Slippage tolerance in basis points (100 = 1%). Defaults to VELORA_SLIPPAGE_BPS. */
  slippageBps?: number;
}

export type VeloraBuildTxResult =
  | { status: 'ok'; execution: VeloraExecutionRequest }
  | { status: 'unavailable'; reason: string };

interface VeloraBuildTxDeps {
  /** Fetcher override (tests); otherwise the SDK's fetch fetcher. */
  fetcher?: Parameters<typeof constructBuildTx>[0]['fetcher'];
  /** Build wait budget override (tests); default VELORA_TIMEOUT_MS. */
  timeoutMs?: number;
}

function asGasQuantity(value: unknown): string | null {
  // Iter49: 1,000-character bound before regex or BigInt,
  // as in asBaseUnits above.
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
  if (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^0x[0-9a-fA-F]+$/.test(value)
  ) {
    try {
      return BigInt(value).toString();
    } catch {
      return null;
    }
  }
  return null;
}

function parseVeloraExecution(raw: unknown): VeloraExecutionRequest | null {
  if (!isRecord(raw)) return null;
  const to = ownValue(raw, 'to');
  const data = ownValue(raw, 'data');
  if (!isEvmAddress(to)) return null;
  if (
    typeof data !== 'string' ||
    // Iter49: bound calldata before the regex and retention
    // (100 KB, as in the LI.FI parser).
    data.length > 200_002 ||
    !/^0x([0-9a-fA-F]{2})*$/.test(data)
  ) {
    return null;
  }
  const value = asGasQuantity(ownValue(raw, 'value'));
  if (value === null) return null;
  const gas = asGasQuantity(ownValue(raw, 'gas'));
  const gasPrice =
    asGasQuantity(ownValue(raw, 'gasPrice')) ??
    asGasQuantity(ownValue(raw, 'maxFeePerGas'));
  // C-M03: chainId and from come from the provider response, not
  // the request. The SDK's TransactionParams carries both, and the
  // downstream re-check in normalizeSwapExecution is vacuous when
  // they are stamped from the input instead — a buildTx response
  // built for another chain/sender would pass it.
  const chainId = ownValue(raw, 'chainId');
  if (
    typeof chainId !== 'number' ||
    !Number.isSafeInteger(chainId) ||
    chainId <= 0
  ) {
    return null;
  }
  const from = ownValue(raw, 'from');
  if (!isEvmAddress(from)) return null;
  return {
    to,
    valueBaseUnits: value,
    data,
    gasLimitBaseUnits: gas,
    gasPriceBaseUnits: gasPrice,
    chainId,
    from,
  };
}

/**
 * Build the ready-to-sign transaction for a Velora quote. The
 * price route comes from `fetchVeloraQuote`; the slippage is the
 * caller's tolerance (default the module's 1%) — the built
 * transaction enforces the minimum the quote showed. The response
 * is checked against the request before it is returned (C-M03):
 * its chain id and sender must be the ones requested, and its `to`
 * must be the quote's tokenTransferProxy. Nothing here signs or
 * broadcasts.
 */
export async function buildVeloraSwapTx(
  input: VeloraBuildTxInput,
  deps: VeloraBuildTxDeps = {},
): Promise<VeloraBuildTxResult> {
  const chainId = veloraChainIdFor(input.fromChain);
  if (chainId === null) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  // Lane P2: a quote object handed in by any caller (not only one
  // fetchVeloraQuote parsed) must name the pinned router before the
  // network is touched — library-level gating, not screen trust.
  if (!isPinnedVeloraRouter(input.quote.tokenTransferProxy)) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  if (!isValidSlippageBps(input.slippageBps ?? VELORA_SLIPPAGE_BPS)) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  const timeoutMs = deps.timeoutMs ?? VELORA_TIMEOUT_MS;
  const fetcher = deps.fetcher ?? constructFetchFetcher(typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  const { buildTx } = constructBuildTx({
    chainId,
    apiURL: VELORA_API_URL,
    fetcher,
  });
  let raw: unknown;
  // L-25: the timeout is cleared when the build lands (same leak as
  // the quote race above).
  let timeoutId: ReturnType<typeof setTimeout> | undefined;
  try {
    raw = await Promise.race([
      buildTx({
        priceRoute: input.quote.priceRoute,
        srcToken: veloraTokenAddress(input.fromToken),
        destToken: veloraTokenAddress(input.toToken),
        srcAmount: input.fromAmountBaseUnits,
        userAddress: input.fromAddress,
        receiver: input.toAddress,
        slippage: input.slippageBps ?? VELORA_SLIPPAGE_BPS,
      }),
      new Promise<never>((_resolve, reject) => {
        timeoutId = setTimeout(
          () => reject(new Error('Velora transaction build timed out.')),
          timeoutMs,
        );
      }),
    ]);
  } catch {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  } finally {
    if (timeoutId !== undefined) clearTimeout(timeoutId);
  }
  const execution = parseVeloraExecution(raw);
  if (execution === null) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  // C-M03: the built transaction must be for this chain, this sender,
  // and the router the quote named. A buildTx response built for
  // another chain/sender, or pointing `to` at a different contract
  // than the quote's tokenTransferProxy (AugustusSwapper), is refused
  // here — previously chainId/from were stamped from the request and
  // `to` was never checked against the proxy, so a provider response
  // pointing at another contract would have been executed.
  if (
    execution.chainId !== chainId ||
    execution.from.toLowerCase() !== input.fromAddress.toLowerCase() ||
    execution.to.toLowerCase() !== input.quote.tokenTransferProxy.toLowerCase() ||
    // Lane P2: and that router is the pinned AugustusSwapper — the
    // approval spender can never be a provider-substituted address.
    !isPinnedVeloraRouter(execution.to) ||
    // Lane B calldata guard: the Augustus call must carry the
    // reviewed source amount (or minimum-out) and the reviewed
    // recipient as head argument words, and must never be an
    // empty, selector-only, or ERC-20 approve/transfer payload
    // (top-level or nested). Presence check, not a decode.
    !isBoundSwapCalldata(execution.data, {
      fromAmountBaseUnits: input.fromAmountBaseUnits,
      toAmountBaseUnits: input.quote.toAmountBaseUnits,
      toAmountMinBaseUnits: input.quote.toAmountMinBaseUnits,
      recipient: input.toAddress,
    })
  ) {
    return { status: 'unavailable', reason: UNAVAILABLE_MESSAGE };
  }
  return {
    status: 'ok',
    execution,
  };
}
