// gas.zip refuel quotes — Lane C (providers programme, Phase 2, 2026-11-26).
//
// gas.zip is gas refuel ONLY, not a swap: one deposit of a chain's
// native gas asset is split across one or more destination chains so a
// wallet with no gas on a new chain can transact there. It does not
// swap tokens, does not move stablecoins, does not do token-to-token
// trades. It appears on the Swap screen as a separate "Refuel gas"
// action, never labelled a swap.
//
// API: public GETs on https://backend.gas.zip/v2, no key, no account,
// no SDK. `GET /v2/chains` is the chain list (never hardcoded);
// `GET /v2/quotes/<deposit_chain>/<deposit_wei>/<outbound_chains>`
// is the quote + calldata. The quote response carries
// `contractDepositTxn` — its `to` is the deposit address for THAT
// deposit chain and is the only deposit address this module ever uses.
//
// Verified live first-hand from loud-stone 2026-11-26 (open
// verification #11, now closed):
// - `GET /v2/chains` returns 186 entries. Each entry carries the
//   numeric chain id, name, symbol, decimals, live USD price,
//   `inbound` / `mainnet` flags and per-chain USD min/max — but NO
//   deposit address anywhere in the response, so the docs' example
//   address (0x391E7C679d29bD940d63be94AD22A25d25b5A604) is NOT used
//   as a fallback: a quote without `contractDepositTxn.to` is
//   malformed and surfaces as unavailable.
// - Live quote, 0.005 ETH on Ethereum -> Arbitrum (chain 8453):
//   expected 4999610396600102 wei (~$8.54), speed 3 s,
//   `contractDepositTxn.to` 0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762
//   — a DIFFERENT address from the docs example, which is why the
//   quote's own address is authoritative per deposit chain.
// - Solana IS listed as a destination (chain 501474, mainnet, inbound)
//   but is NOT quotable right now: live quotes for 0.005 ETH and for
//   0.001 ETH both fail with the per-chain error "Chain Limit
//   Exceeded", and the chains entry shows maxOutbound 0. Solana is
//   therefore excluded from the destination list with that reason,
//   never offered dead.
// - The docs' example address is a well-known address that gas.zip's
//   own screening flags ("Restricted: Address has been flagged as high
//   risk") — quotes use the wallet's own addresses only.
//
// Fees — NO published schedule (verified gap, research §3.2): the fee
// lives only in the quote (deposit minus delivered amount) plus
// source-chain gas. The UI must show the quote's per-chain
// `expected`/`usd` BEFORE signing — that is the only fee disclosure
// available, and this module returns those figures untouched.
// Limits (docs overview): $0.25–$50.00 USD per destination chain.
// Quotes expire (`expires` in the response) — re-quote if stale.
//
// QUOTES ONLY in this module. Nothing here signs, sends or bridges
// anything: the deposit transaction (one user-signed transaction to
// the quote's deposit address with the returned calldata) is built
// by buildGasZipDepositTx below, signed by signEvmCallOffline in
// wallet/send.ts and broadcast by broadcastSigned there — the Swap
// screen's Refuel panel drives that path (Lane 3, 2026-11-29).
// Mainnet broadcast for the deposit follows the same owner
// authorisation as the Send screen's one-tap send.
import { chainConfig, SUPPORTED_CHAINS } from './chains';
import { isRecord, ownValue, readBoundedBodyJson } from './guards';
import {
  unverifiedPathDisabledReason,
  unverifiedPathsEnabled,
} from './unverified-paths';
import type { ChainId } from '../engine/boundary';

/** gas.zip public API base. Keyless; see the module note. */
const GASZIP_BASE_URL = 'https://backend.gas.zip/v2';
const GASZIP_CHAINS_URL = `${GASZIP_BASE_URL}/chains`;
/** Minimum refuel per destination chain, USD (docs overview). */
export const GASZIP_MIN_USD_PER_CHAIN = 0.25;
/** Maximum refuel per destination chain, USD (docs overview). */
export const GASZIP_MAX_USD_PER_CHAIN = 50;
/** gas.zip chain id for Solana (listed, but live quotes fail — see note). */
export const GASZIP_SOLANA_CHAIN_ID = 501474;
/** Quotes go stale quickly — the screen shows the age and re-quotes. */
const GASZIP_QUOTE_STALE_MS = 60_000;
/** One quote attempt gets 15 s; a hung provider must not hang the form. */
const GASZIP_QUOTE_TIMEOUT_MS = 15_000;
/** Gas-limit fallback for the deposit transaction when the chain
    cannot estimate gas for the call (eth_estimateGas failed): a cap,
    not a charge — the network burns only the gas actually used, and
    the screen says the fee is an upper bound at this limit. */
export const GASZIP_DEPOSIT_GAS_LIMIT_FALLBACK = '300000';
/** Margin on a live gas estimate for the deposit call (+20%): the
    estimate prices the call as it stands, and a deposit must not
    fail for running a little over it. */
const GASZIP_DEPOSIT_GAS_MARGIN_NUMERATOR = 6n;
const GASZIP_DEPOSIT_GAS_MARGIN_DENOMINATOR = 5n;

/** The deposit transaction a gas.zip quote describes: one payable
    contract call to the quote's own deposit address, with the
    quote's calldata, for exactly the deposit amount. Built only
    from a parsed quote — never from a raw response. */
export interface GasZipDepositTx {
  /** Deposit address for THIS deposit chain, from the live quote. */
  to: string;
  /** Deposit value, decimal base units — the quoted deposit amount. */
  valueBaseUnits: string;
  /** Calldata for the deposit transaction, from the live quote. */
  data: string;
}

/**
 * Build the deposit transaction for a live gas.zip quote (Lane 3,
 * 2026-11-29): the quote's depositTo + depositData, with the value
 * pinned to the deposit amount the user entered and was quoted for.
 * The quote's own depositValueHex must equal that amount exactly —
 * a quote whose value differs (a stale quote, a provider change) is
 * refused here, before any key is used, never silently re-priced.
 * Pure: no network, no signing.
 */
export function buildGasZipDepositTx(
  quote: GasZipQuote,
  fromAmountBaseUnits: string,
): { ok: true; tx: GasZipDepositTx } | { ok: false; reason: string } {
  // P2.4: the deposit address is provider-named per quote and
  // cannot be pinned, so building the deposit transaction is an
  // unverified path: off by default, even for a quote fetched
  // before the flag was turned off.
  if (!unverifiedPathsEnabled()) {
    return {
      ok: false,
      reason: unverifiedPathDisabledReason('gas.zip refuel'),
    };
  }
  if (!/^0x[0-9a-fA-F]{40}$/.test(quote.depositTo)) {
    return { ok: false, reason: 'The refuel quote has no valid deposit address.' };
  }
  if (!/^0x[0-9a-fA-F]*$/.test(quote.depositData)) {
    return { ok: false, reason: 'The refuel quote has no valid deposit calldata.' };
  }
  let quotedValue: bigint;
  let enteredValue: bigint;
  try {
    quotedValue = BigInt(quote.depositValueHex);
    enteredValue = BigInt(fromAmountBaseUnits);
  } catch {
    return { ok: false, reason: 'The refuel quote has no valid deposit amount.' };
  }
  if (quotedValue !== enteredValue) {
    return {
      ok: false,
      reason:
        'The refuel quote changed its deposit amount — fetch a fresh quote and try again.',
    };
  }
  if (enteredValue <= 0n) {
    return { ok: false, reason: 'Enter an amount above zero.' };
  }
  return {
    ok: true,
    tx: {
      to: quote.depositTo,
      valueBaseUnits: fromAmountBaseUnits,
      data: quote.depositData,
    },
  };
}

/**
 * Gas limit for the deposit call: a live estimate plus the margin,
 * or the fixed fallback when no estimate is available. The caller
 * reports which one it used — an estimated limit prices the fee,
 * a fallback limit prices an upper bound.
 */
export function gasZipDepositGasLimit(
  estimatedBaseUnits: string | null,
): { gasLimitBaseUnits: string; estimated: boolean } {
  if (
    estimatedBaseUnits !== null &&
    estimatedBaseUnits.length <= 1_000 &&
    /^[0-9]+$/.test(estimatedBaseUnits)
  ) {
    const estimated = BigInt(estimatedBaseUnits);
    if (estimated > 0n) {
      return {
        gasLimitBaseUnits: (
          (estimated * GASZIP_DEPOSIT_GAS_MARGIN_NUMERATOR) /
          GASZIP_DEPOSIT_GAS_MARGIN_DENOMINATOR
        ).toString(),
        estimated: true,
      };
    }
  }
  return {
    gasLimitBaseUnits: GASZIP_DEPOSIT_GAS_LIMIT_FALLBACK,
    estimated: false,
  };
}

const GASZIP_NOT_COVERED_SOLANA_MESSAGE =
  'Solana is listed by gas.zip but live quotes fail there right now ' +
  '(“Chain Limit Exceeded”), so it is not offered as a refuel destination.';
const GASZIP_UNAVAILABLE_MESSAGE =
  'Refuel quotes are unavailable right now. Check your connection and try again.';
const GASZIP_RATE_LIMITED_MESSAGE =
  'Refuel quotes are rate-limited right now. Try again in a little while.';

/** One chain from the live `GET /v2/chains` list. */
export interface GasZipChain {
  /** Numeric chain id gas.zip uses in quote URLs. */
  chainId: number;
  name: string;
  symbol: string;
  decimals: number;
  /** Live USD price of one native unit (CoinGecko, via gas.zip). */
  priceUsd: number | null;
  /** True when the chain can be a deposit (source) chain. */
  inbound: boolean;
  /** True for mainnet entries (devnet/testnet rows are excluded). */
  mainnet: boolean;
  /** Per-chain USD floor / cap from the live list, when reported. */
  minOutboundUsd: number | null;
  maxOutboundUsd: number | null;
}

/** One destination line of a live gas.zip quote. */
interface GasZipQuoteLine {
  chainId: number;
  /** Delivered amount, in the destination chain's smallest units. */
  expectedBaseUnits: string;
  /** Delivered amount, in the destination chain's smallest units
   * (base units — the API's `expectedNative` value is parsed through
   * asBaseUnits, so the stored value is base units, not the native
   * decimal the field name suggests). */
  expectedNative: string;
  /** Destination gas, in wei (0 for non-EVM destinations). */
  gasWei: string | null;
  /** Rough settlement time in seconds. */
  speedSeconds: number | null;
  /** Delivered value in USD — the only fee disclosure available. */
  usd: number | null;
}

/** A live gas.zip refuel quote, parsed down to what the screen shows. */
export interface GasZipQuote {
  /** Deposit address for THIS deposit chain, from the live quote. */
  depositTo: string;
  /** Calldata for the deposit transaction (shown truncated, never sent). */
  depositData: string;
  /** Deposit value, hex wei, as the quote reports it. */
  depositValueHex: string;
  /** Epoch ms the quote expires (from the response `expires`). */
  expiresAtMs: number;
  quotes: GasZipQuoteLine[];
  /** Epoch ms the quote was fetched — quotes stale quickly. */
  fetchedAtMs: number;
}

type GasZipChainsResult =
  | { status: 'ok'; chains: GasZipChain[] }
  | { status: 'unavailable'; reason: string };

type GasZipQuoteResult =
  | { status: 'ok'; quote: GasZipQuote }
  | { status: 'no-route'; reason: string }
  | { status: 'unavailable'; reason: string };

interface GasZipDeps {
  fetchFn?: typeof fetch;
}

function asNonNegativeInt(value: unknown): number | null {
  if (typeof value === 'number' && Number.isSafeInteger(value) && value >= 0) {
    return value;
  }
  return null;
}

function asDecimalNumber(value: unknown): number | null {
  // Iter42: every figure this reads (price, limits, speed,
  // usd, expiry) is non-negative by meaning, and a digit
  // string of any length was parsed whole. Negative figures
  // are malformed here, and the string form is bounded
  // like the quote parsers (iter40).
  if (typeof value === 'number' && Number.isFinite(value) && value >= 0) {
    return value;
  }
  if (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^\d+(\.\d+)?$/.test(value)
  ) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : null;
  }
  return null;
}

function asBaseUnits(value: unknown): string | null {
  // Iter40: 1,000-digit bound, as in the quote parsers.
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

function parseChain(raw: unknown): GasZipChain | null {
  if (!isRecord(raw)) return null;
  const chainId = asNonNegativeInt(ownValue(raw, 'chain'));
  const name = ownValue(raw, 'name');
  const symbol = ownValue(raw, 'symbol');
  const decimals = asNonNegativeInt(ownValue(raw, 'decimals'));
  if (chainId === null) return null;
  // Iter48: bound chain fields to real shapes.
  if (typeof name !== 'string' || name.length === 0 || name.length > 128) return null;
  if (typeof symbol !== 'string' || symbol.length === 0 || symbol.length > 32) return null;
  if (decimals === null || decimals > 36) return null;
  return {
    chainId,
    name,
    symbol,
    decimals,
    priceUsd: asDecimalNumber(ownValue(raw, 'price')),
    inbound: ownValue(raw, 'inbound') === true,
    mainnet: ownValue(raw, 'mainnet') === true,
    minOutboundUsd: asDecimalNumber(ownValue(raw, 'minOutbound')),
    maxOutboundUsd: asDecimalNumber(ownValue(raw, 'maxOutbound')),
  };
}

/**
 * Fetch the live gas.zip chain list. The list is the authority for
 * which chains can be deposit/destination chains — it is never
 * hardcoded. It carries no deposit address (verified live): the
 * quote response is the only source for that.
 */
export async function fetchGasZipChains(
  deps: GasZipDeps = {},
): Promise<GasZipChainsResult> {
  // P2.4: gas.zip is an unverified path (provider-named deposit
  // address); off by default before any network call.
  if (!unverifiedPathsEnabled()) {
    return {
      status: 'unavailable',
      reason: unverifiedPathDisabledReason('gas.zip refuel'),
    };
  }
  const fetchFn = deps.fetchFn ?? (typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  let response: Response;
  try {
    response = await fetchFn(GASZIP_CHAINS_URL, {
      signal: AbortSignal.timeout(GASZIP_QUOTE_TIMEOUT_MS),
    });
  } catch {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  let raw: unknown = null;
  try {
    // Iter50: 186 real chain entries; cap the body read.
    raw = await readBoundedBodyJson(response, 2_000_000);
  } catch {
    raw = null;
  }
  if (!response.ok) {
    if (response.status === 429) {
      return { status: 'unavailable', reason: GASZIP_RATE_LIMITED_MESSAGE };
    }
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  if (!isRecord(raw)) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  const entries = ownValue(raw, 'chains');
  // Iter48: 186 real entries; reject an oversized list whole.
  if (!Array.isArray(entries) || entries.length > 1_000) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  const chains = entries
    .map((entry) => parseChain(entry))
    .filter((entry): entry is GasZipChain => entry !== null);
  if (chains.length === 0) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  return { status: 'ok', chains };
}

/**
 * gas.zip chain id for a Bawa chain, or null when gas.zip has no such
 * chain. EVM chains use their own chain id; Solana uses its gas.zip
 * id (listed, but live quotes fail — the screen excludes it with the
 * reason). Every other chain has no gas.zip route.
 */
export function gasZipChainIdFor(chain: ChainId): number | null {
  if (chain === 'sol') return GASZIP_SOLANA_CHAIN_ID;
  return chainConfig(chain).evmChainId;
}

/**
 * Bawa chains that can be gas.zip deposit chains, from the live list:
 * mainnet entries flagged inbound, that Bawa knows. The wallet must
 * also hold an address on the chain — the screen checks that.
 */
export function gasZipDepositChains(
  live: readonly GasZipChain[],
): readonly ChainId[] {
  const ids = new Set(
    live
      .filter((entry) => entry.inbound && entry.mainnet)
      .map((entry) => entry.chainId),
  );
  return SUPPORTED_CHAINS.filter((chain) => {
    const id = gasZipChainIdFor(chain);
    return id !== null && ids.has(id);
  });
}


/** USD value of a refuel, against the $0.25–$50 per-chain limits. */
export function gasZipLimitCheck(
  usd: number | null | undefined,
): 'ok' | 'below-minimum' | 'above-maximum' | 'unknown' {
  if (usd === null || usd === undefined) return 'unknown';
  if (!Number.isFinite(usd) || usd < 0) return 'unknown';
  if (usd < GASZIP_MIN_USD_PER_CHAIN) return 'below-minimum';
  if (usd > GASZIP_MAX_USD_PER_CHAIN) return 'above-maximum';
  return 'ok';
}

export function gasZipLimitMessage(
  check: ReturnType<typeof gasZipLimitCheck>,
): string | null {
  if (check === 'below-minimum') {
    return `Below the $${GASZIP_MIN_USD_PER_CHAIN.toFixed(2)} minimum per destination chain.`;
  }
  if (check === 'above-maximum') {
    return `Above the $${GASZIP_MAX_USD_PER_CHAIN.toFixed(2)} maximum per destination chain.`;
  }
  return null;
}

/** True when the quote must be re-fetched (60 s old, or past `expires`). */
export function isGasZipQuoteStale(quote: GasZipQuote, nowMs = Date.now()): boolean {
  if (nowMs - quote.fetchedAtMs > GASZIP_QUOTE_STALE_MS) return true;
  return nowMs >= quote.expiresAtMs;
}

function parseQuoteLine(raw: unknown): GasZipQuoteLine | null {
  if (!isRecord(raw)) return null;
  const chainId = asNonNegativeInt(ownValue(raw, 'chain'));
  const expected = asBaseUnits(ownValue(raw, 'expected'));
  const expectedNative = asBaseUnits(ownValue(raw, 'expectedNative'));
  if (chainId === null || expected === null || expectedNative === null) {
    return null;
  }
  const speed = asDecimalNumber(ownValue(raw, 'speed'));
  const gas = ownValue(raw, 'gas');
  return {
    chainId,
    expectedBaseUnits: expected,
    expectedNative,
    gasWei:
      // Iter42: bounded like every sibling amount (iter41).
      typeof gas === 'string' && gas.length <= 1_000 && /^\d+$/.test(gas)
        ? gas
        : typeof gas === 'number' && Number.isSafeInteger(gas) && gas >= 0
          ? String(gas)
          : null,
    // Iter57: capped like the sibling quote parsers (604800 s);
    // an unbounded speed rendered millions of minutes.
    speedSeconds:
      speed === null || speed > 604_800 ? null : Math.round(speed),
    usd: asDecimalNumber(ownValue(raw, 'usd')),
  };
}

export interface GasZipQuoteInput {
  fromChain: ChainId;
  toChain: ChainId;
  /** Deposit amount, in the deposit chain's native smallest units. */
  fromAmountBaseUnits: string;
  /** Sender address on the deposit chain. */
  fromAddress: string;
  /** Recipient address on the destination chain. */
  toAddress: string;
}

/**
 * Fetch one gas.zip refuel quote. One destination chain per call, so
 * the $0.25–$50 per-chain limit is exact. A per-chain provider error
 * (e.g. "Chain Limit Exceeded" for Solana) is `no-route` with the
 * provider's own words — never a guessed figure.
 */
export async function fetchGasZipQuote(
  input: GasZipQuoteInput,
  deps: GasZipDeps = {},
): Promise<GasZipQuoteResult> {
  // P2.4: see fetchGasZipChains — off by default, no network call.
  if (!unverifiedPathsEnabled()) {
    return {
      status: 'unavailable',
      reason: unverifiedPathDisabledReason('gas.zip refuel'),
    };
  }
  const fromChainId = gasZipChainIdFor(input.fromChain);
  const toChainId = gasZipChainIdFor(input.toChain);
  if (fromChainId === null || toChainId === null) {
    return {
      status: 'no-route',
      reason: 'gas.zip does not list one of these chains.',
    };
  }
  if (input.toChain === 'sol') {
    return { status: 'no-route', reason: GASZIP_NOT_COVERED_SOLANA_MESSAGE };
  }
  const fetchFn = deps.fetchFn ?? (typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  const url =
    `${GASZIP_BASE_URL}/quotes/${fromChainId}/${input.fromAmountBaseUnits}/${toChainId}` +
    `?from=${encodeURIComponent(input.fromAddress)}` +
    `&to=${encodeURIComponent(input.toAddress)}`;
  let response: Response;
  try {
    response = await fetchFn(url, {
      signal: AbortSignal.timeout(GASZIP_QUOTE_TIMEOUT_MS),
    });
  } catch {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  let raw: unknown = null;
  try {
    // Iter50: cap the quote body before parsing.
    raw = await readBoundedBodyJson(response, 2_000_000);
  } catch {
    raw = null;
  }
  if (!response.ok) {
    if (response.status === 429) {
      return { status: 'unavailable', reason: GASZIP_RATE_LIMITED_MESSAGE };
    }
    const perChainError = perChainErrorMessage(raw);
    if (perChainError !== null) {
      return { status: 'no-route', reason: `gas.zip could not quote this refuel: ${perChainError}` };
    }
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  if (!isRecord(raw)) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  const perChainError = perChainErrorMessage(raw);
  if (perChainError !== null) {
    return { status: 'no-route', reason: `gas.zip could not quote this refuel: ${perChainError}` };
  }
  const deposit = ownValue(raw, 'contractDepositTxn');
  if (!isRecord(deposit)) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  const depositTo = ownValue(deposit, 'to');
  const depositData = ownValue(deposit, 'data');
  const depositValue = ownValue(deposit, 'value');
  const expires = asDecimalNumber(ownValue(raw, 'expires'));
  const lines = ownValue(raw, 'quotes');
  // Iter42: expires was multiplied by 1000 unchecked, so a
  // huge finite expiry became Infinity and the quote never
  // expired. Calldata, value and the quote-line count are
  // bounded generously so a crafted body fails fast.
  const expiresAtMs = expires === null ? null : Math.round(expires * 1000);
  if (
    typeof depositTo !== 'string' ||
    !/^0x[0-9a-fA-F]{40}$/.test(depositTo) ||
    typeof depositData !== 'string' ||
    depositData.length > 200_002 ||
    !/^0x[0-9a-fA-F]*$/.test(depositData) ||
    typeof depositValue !== 'string' ||
    depositValue.length > 66 ||
    !/^0x[0-9a-fA-F]+$/.test(depositValue) ||
    expiresAtMs === null ||
    !Number.isFinite(expiresAtMs) ||
    expiresAtMs <= 0 ||
    !Array.isArray(lines) ||
    lines.length > 1_000
  ) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  const parsed = lines
    .map((line) => parseQuoteLine(line))
    .filter((line): line is GasZipQuoteLine => line !== null);
  if (parsed.length === 0) {
    return { status: 'unavailable', reason: GASZIP_UNAVAILABLE_MESSAGE };
  }
  return {
    status: 'ok',
    quote: {
      depositTo,
      depositData,
      depositValueHex: depositValue,
      expiresAtMs,
      quotes: parsed,
      fetchedAtMs: Date.now(),
    },
  };
}

/** The provider's own per-chain error, if the body carries one.
    Cleaned for display before it reaches the screen: gas.zip's own
    wording ships a misspelling ("Insufficent Liquidity") and a raw
    "Quote: " prefix that reads like an error key, not user copy (S4).
    Whether the typo originates in gas.zip or upstream, it is what the
    user reads — so the display text is fixed here, at the boundary,
    and the raw provider string is never shown. */
function perChainErrorMessage(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  const quotes = ownValue(raw, 'quotes');
  if (!Array.isArray(quotes) || quotes.length > 1_000) return null;
  for (const line of quotes) {
    if (!isRecord(line)) continue;
    const error = ownValue(line, 'error');
    if (typeof error === 'string' && error.length > 0 && error.length <= 512) {
      return cleanProviderErrorMessage(error);
    }
  }
  return null;
}

/** Display-safe form of a provider error string: drop a leading
    "Quote: " key prefix and fix the provider's own "Insufficent"
    misspelling. Nothing else is rewritten — the meaning stays the
    provider's. */
export function cleanProviderErrorMessage(error: string): string {
  // Iter48: never regex-replace an unbounded provider string.
  if (error.length > 512) return 'Refuel quote failed.';
  return error
    .replace(/^Quote:\s*/i, '')
    .replace(/Insufficent/g, 'Insufficient')
    .replace(/insufficent/g, 'insufficient');
}
