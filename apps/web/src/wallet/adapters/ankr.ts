/**
 * Ankr Advanced API history source for Base — payment-chain allowlist
 * lane (2026-12-04), hands-on, 0 Sol calls.
 *
 * Base has no keyless free history indexer (Phase 1 + Lanes B3/B4/B5,
 * 2026-12-04): Etherscan V2 is paywalled per-chain, public Blockscout
 * instances are bot-gated, Routescan does not index the chain, and no
 * provider issues a free API key without an account. The best free
 * option is Ankr Freemium — one key, 200M credits/month, permanent,
 * no card — via the Advanced API methods
 * `ankr_getTransactionsByAddress` (native) and `ankr_getTokenTransfers`
 * (tokens), `POST https://rpc.ankr.com/multichain/{token}`.
 *
 * Key handling follows the repo's existing shared-key-in-public-client
 * pattern (buy providers, `buy-providers.ts:79`): a build-time
 * `VITE_*` env var read via `readEnv` (trimmed; empty = unset). No
 * key is ever invented — when `VITE_ANKR_API_KEY` is empty the EVM
 * adapter reports history `unavailable` with an honest "not set up
 * yet" reason, exactly like a Buy row with no key. The key is visible
 * in the shipped bundle — the same trade-off the Buy providers
 * already make; a narrower-scoped key or a signing proxy remains the
 * owner's call. Never log or print the key.
 *
 * This module is history-only: balance/fees/send for Base already
 * work through the EVM adapter's RPC path, so this plugs in as the
 * EVM adapter's fourth history source (after Etherscan-compat v1,
 * Blockscout v2, Routescan). It is NOT a standalone adapter — the
 * registry is first-registration-wins and Base already has an EVM
 * adapter. BSC was originally wired here too, but moved to NodeReal
 * (`nodereal.ts`) — the Ankr key's Advanced API access was initially
 * denied (multichain 403, -32052) and, once re-verified working on
 * Base, the lane kept BSC on NodeReal and Base on Ankr.
 *
 * Docs (read 2026-12-04; the interactive docs ship a shared demo
 * key — never used):
 * - https://www.ankr.com/docs/advanced-api/query-methods/
 * - https://www.ankr.com/docs/advanced-api/token-methods/
 * - https://www.ankr.com/docs/api-reference/aapi/query-api/
 * - https://www.ankr.com/docs/advanced-api/overview/
 *
 * Live verification (2026-12-04, see the lane report): the
 * multichain endpoint re-verified working on Base — HTTP 200, real
 * transactions for a known funded Base address, CORS
 * `access-control-allow-origin: *`. `valueRawInteger` is the
 * base-units digit string (this module prefers it when it is a
 * non-empty digit string, else `value`); the documented request
 * passes no block/timestamp range and the API returns newest-first
 * without one. The watch path is verified live in Step 3.
 */
import type { ChainId } from '../../engine/boundary';
import { isRecord } from '../guards';
import {
  toAdapterError,
  type AdapterResult,
  type AdapterTx,
  type FetchTransport,
  type HistoryPage,
} from './types';

/** Build-time env var carrying the shared Ankr Advanced API token. */
export const ANKR_API_KEY_ENV = 'VITE_ANKR_API_KEY';

/** Ankr Advanced API multichain base — the token is the URL path segment. */
export const ANKR_MULTICHAIN_BASE = 'https://rpc.ankr.com/multichain';

/**
 * Honest `unavailable` reason when no Ankr key is configured — the
 * same "not set up yet" voice as a Buy row with no key.
 */
export const ANKR_NOT_CONFIGURED_REASON =
  'Base history is not set up in this build yet — it needs an indexer key this build does not have.';

/** Ankr rate-limit reason — retryable; the payer 3 s poll is the retry loop. */
export const ANKR_RATE_LIMIT_REASON =
  'Ankr rate limit reached — try again shortly.';

/** Ankr key-rejected reason — a configuration error, not a retryable one. */
export const ANKR_KEY_REJECTED_REASON =
  'The Base history indexer key in this build was rejected.';

/** Ankr timeout reason — retryable; the payer 3 s poll is the retry loop. */
export const ANKR_TIMEOUT_REASON =
  'Ankr request timed out — try again shortly.';

/** Ankr `blockchain` aliases for the chains this lane wires (Base only — BSC moved to NodeReal). */
const ANKR_BLOCKCHAIN_ALIASES: Partial<Record<ChainId, 'base'>> = {
  base: 'base',
};

/** The Ankr `blockchain` alias for a chain, or null when Ankr is not wired for it. */
export function ankrBlockchainAlias(chain: ChainId): 'base' | null {
  return ANKR_BLOCKCHAIN_ALIASES[chain] ?? null;
}

/**
 * Build-time env reader — the buy-provider pattern
 * (`buy-providers.ts:79`): trims whitespace, empty = unset.
 */
function readEnv(name: string): string | null {
  const value = (import.meta.env as Record<string, unknown>)[name];
  if (typeof value !== 'string') return null;
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}

/** The configured Ankr Advanced API token, or null when unset. */
export function ankrApiKey(): string | null {
  return readEnv(ANKR_API_KEY_ENV);
}

/** The Ankr multichain endpoint for a token. */
export function ankrEndpoint(apiKey: string): string {
  return `${ANKR_MULTICHAIN_BASE}/${apiKey}`;
}

// ---------------------------------------------------------------------------
// Small JSON guards (same shape as the Etherscan parsers in evm.ts).
// ---------------------------------------------------------------------------

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.length > 0;
}

function isDigitString(value: unknown): value is string {
  // Iter41: 1,000-digit bound, as in tryBigInt — a crafted
  // provider string must fail fast, never freeze rendering
  // in an unbounded BigInt conversion.
  return (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^[0-9]+$/.test(value)
  );
}

function isHexQuantity(value: unknown): value is string {
  // Iter41: same bound for hex quantities (see isDigitString).
  return (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^0x[0-9a-fA-F]+$/.test(value)
  );
}

/** Hex quantity (e.g. `0x61321`) to a decimal base-units string. */
function hexToDecimal(value: string): string {
  return BigInt(value).toString(10);
}

/** Hex seconds (e.g. `0x61321`) to epoch milliseconds, or null when absent/invalid. */
function hexSecondsToMs(value: unknown): number | null {
  if (!isHexQuantity(value)) return null;
  // Iter41: refuse a non-finite result (see secondsToMs).
  // Iter43: pre-epoch and far-future times sort first for
  // ever; a real block time is positive and near now.
  const ms = Number(BigInt(value)) * 1000;
  return Number.isFinite(ms) && ms > 0 && ms <= Date.now() + 86_400_000
    ? ms
    : null;
}

/** Numeric seconds (token transfers) to epoch milliseconds, or null when absent/invalid. */
function secondsToMs(value: unknown): number | null {
  if (typeof value !== 'number' || !Number.isFinite(value)) return null;
  // Iter41: a huge finite seconds value overflowed to an
  // Infinity timestamp, rendered as "Invalid Date".
  const ms = value * 1000;
  return Number.isFinite(ms) && ms > 0 && ms <= Date.now() + 86_400_000
    ? ms
    : null;
}

// Iter43: provider pages are refused beyond 10,000 rows
// (chart precedent, iteration 42), never truncated.
const HISTORY_PAGE_MAX = 10_000;

// ---------------------------------------------------------------------------
// ankr_getTransactionsByAddress — native history.
// ---------------------------------------------------------------------------

/**
 * Request body for `ankr_getTransactionsByAddress`. `address` is a
 * single string (one address per request — the API answers -32602
 * for more than one, Sept 2026 changelog). No block/timestamp range:
 * the documented request example passes only address + blockchain +
 * pageSize + descOrder, so the adapter follows that shape; whether a
 * range is required is a live-verification item.
 *
 * B2: `pageToken` walks the history — the token the previous page
 * returned as `nextPageToken` fetches the next (older) page. Omitted
 * on the first page.
 */
export function buildTransactionsByAddressBody(
  address: string,
  blockchain: 'base',
  pageSize: number,
  pageToken?: string,
): Record<string, unknown> {
  return {
    jsonrpc: '2.0',
    id: 1,
    method: 'ankr_getTransactionsByAddress',
    params: {
      address,
      blockchain: [blockchain],
      descOrder: true,
      pageSize,
      ...(pageToken !== undefined ? { pageToken } : {}),
    },
  };
}

export interface AnkrHistoryParseOptions {
  /** Lowercased watched address. */
  address: string;
  /** Explorer base for the tx link, or undefined when the chain has none. */
  explorerBase?: string;
  /** The Ankr `blockchain` alias the call was scoped to. */
  blockchain: 'base';
  /** Chain id carried on every AdapterTx row. */
  chain: ChainId;
  /** Network id carried on every AdapterTx row. */
  networkId: string;
}

/**
 * Parse an `ankr_getTransactionsByAddress` response body into
 * adapter txs. Returns null when the page is malformed — the caller
 * fails the whole page (the 1A-F40 strictness the Etherscan parsers
 * use), because a silently-dropped row could hide a payment.
 *
 * The method returns ALL txs involving the address, including
 * zero-native-value contract calls (the docs example tx is a USDC
 * transfer with `value: "0x0"` whose `to` is the USDC contract) —
 * zero-value rows are kept, matching the Etherscan mapper, and the
 * payment watcher only counts value > 0 natively. A token transfer
 * TO the watched address does not appear here as a native row (its
 * `to` is the token contract and the watched address is only in the
 * logs), so native and token paths stay cleanly separated.
 */
export function parseTransactionsByAddress(
  body: unknown,
  options: AnkrHistoryParseOptions,
): AdapterTx[] | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const transactions = body.result.transactions;
  if (!Array.isArray(transactions) || transactions.length > HISTORY_PAGE_MAX) return null;
  const rows: AdapterTx[] = [];
  for (const entry of transactions) {
    if (!isRecord(entry)) return null;
    const hash = entry.hash;
    const from = entry.from;
    const to = entry.to;
    const value = entry.value;
    if (!isNonEmptyString(hash)) return null;
    if (!isNonEmptyString(from)) return null;
    // `to` is null on contract creation — allowed; an empty string
    // is treated the same way.
    const toValue = typeof to === 'string' ? to : null;
    if (!isHexQuantity(value)) return null;
    const fromSelf = from.toLowerCase() === options.address;
    const toSelf = toValue !== null && toValue.toLowerCase() === options.address;
    // A tx where the address is in neither from nor to is valid but
    // not a native transfer for this address (e.g. a token transfer
    // whose `to` is the token contract and the watched address is only
    // in the logs — the token leg is handled by
    // ankr_getTokenTransfers). Drop it; failing the page here would
    // break the watcher whenever the address has received a token.
    if (!fromSelf && !toSelf) continue;
    const direction: AdapterTx['direction'] =
      fromSelf && toSelf ? 'self' : fromSelf ? 'out' : 'in';
    // `status` is "0x1" (success) / "0x0" (failed); absent means
    // confirmed (the Etherscan mapper's default).
    const status = entry.status;
    const confirmed =
      status === undefined || status === '0x1' || status === '1';
    rows.push({
      hash,
      chain: options.chain,
      networkId: options.networkId,
      direction,
      amountBaseUnits: hexToDecimal(value),
      timestamp: hexSecondsToMs(entry.timestamp),
      status: confirmed ? 'confirmed' : 'failed',
      counterparty:
        fromSelf && toSelf ? null : fromSelf ? toValue : from,
      explorerUrl:
        options.explorerBase !== undefined
          ? `${options.explorerBase}/tx/${encodeURIComponent(hash)}`
          : null,
    });
  }
  return rows;
}

// ---------------------------------------------------------------------------
// ankr_getTokenTransfers — token history.
// ---------------------------------------------------------------------------

/**
 * Request body for `ankr_getTokenTransfers`. `address` is an array
 * of strings (the documented type — the docs example passes a single
 * string, but the parameter is an array). There is NO
 * `contractAddress` parameter, so the adapter filters client-side by
 * contract (case-insensitive) after the call.
 *
 * B2: `pageToken` walks the transfers the same way as the native
 * history (see buildTransactionsByAddressBody).
 */
export function buildTokenTransfersBody(
  address: string,
  blockchain: 'base',
  pageSize: number,
  pageToken?: string,
): Record<string, unknown> {
  return {
    jsonrpc: '2.0',
    id: 1,
    method: 'ankr_getTokenTransfers',
    params: {
      address: [address],
      blockchain: [blockchain],
      descOrder: true,
      pageSize,
      ...(pageToken !== undefined ? { pageToken } : {}),
    },
  };
}

export interface AnkrTokenTransfersParseOptions {
  /** Lowercased watched address. */
  address: string;
  /** Lowercased token contract the caller asked for. */
  contract: string;
  /** Explorer base for the tx link, or undefined when the chain has none. */
  explorerBase?: string;
  /** The Ankr `blockchain` alias the call was scoped to. */
  blockchain: 'base';
  /** Chain id carried on every AdapterTx row. */
  chain: ChainId;
  /** Network id carried on every AdapterTx row. */
  networkId: string;
}

/**
 * Parse an `ankr_getTokenTransfers` response body into adapter txs,
 * keeping only transfers of the requested contract. Returns null
 * when the page is malformed — the caller fails the whole page.
 *
 * Units: the docs example leaves `valueRawInteger` an empty string
 * while `value` carries the base-units amount, so which field is
 * base units is ambiguous from the docs alone. This module prefers
 * `valueRawInteger` when it is a non-empty digit string, else
 * `value` when it is a digit string, else the page is malformed.
 * Settled by live verification 2026-12-04 (see the module header):
 * `valueRawInteger` is the base-units digit string, and the
 * capability has already flipped.
 */
export function parseTokenTransfers(
  body: unknown,
  options: AnkrTokenTransfersParseOptions,
): AdapterTx[] | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const transfers = body.result.transfers;
  if (!Array.isArray(transfers) || transfers.length > HISTORY_PAGE_MAX) return null;
  const rows: AdapterTx[] = [];
  for (const entry of transfers) {
    if (!isRecord(entry)) return null;
    const transactionHash = entry.transactionHash;
    const fromAddress = entry.fromAddress;
    const toAddress = entry.toAddress;
    const contractAddress = entry.contractAddress;
    if (!isNonEmptyString(transactionHash)) return null;
    if (!isNonEmptyString(fromAddress)) return null;
    if (!isNonEmptyString(toAddress)) return null;
    if (!isNonEmptyString(contractAddress)) return null;
    // Client-side contract filter — the API has no contractAddress
    // parameter. Non-matching transfers are dropped, not an error.
    if (contractAddress.toLowerCase() !== options.contract) continue;
    // The call is scoped to one blockchain, but a row carrying a
    // different one is dropped defensively rather than trusted.
    if (
      typeof entry.blockchain === 'string' &&
      entry.blockchain !== options.blockchain
    ) {
      continue;
    }
    const valueRawInteger = entry.valueRawInteger;
    const value = entry.value;
    let amountBaseUnits: string | null = null;
    if (isDigitString(valueRawInteger)) amountBaseUnits = valueRawInteger;
    else if (isDigitString(value)) amountBaseUnits = value;
    if (amountBaseUnits === null) return null;
    const fromSelf = fromAddress.toLowerCase() === options.address;
    const toSelf = toAddress.toLowerCase() === options.address;
    // A transfer where the address is in neither party is valid but
    // not a transfer for this address — drop it rather than failing
    // the page; it cannot be a payment to or from this address.
    if (!fromSelf && !toSelf) continue;
    const direction: AdapterTx['direction'] =
      fromSelf && toSelf ? 'self' : fromSelf ? 'out' : 'in';
    const symbol = entry.tokenSymbol;
    const decimals = entry.tokenDecimals;
    // Iter43: decimals outside integer 0-255 make the amount
    // formatter throw in TxRow; symbol is bounded too.
    const token =
      typeof symbol === 'string' &&
      symbol !== '' &&
      symbol.length <= 64 &&
      ![...symbol].some((ch) => ch.charCodeAt(0) < 32 || ch.charCodeAt(0) === 127) &&
      typeof decimals === 'number' &&
      Number.isSafeInteger(decimals) &&
      decimals >= 0 &&
      decimals <= 255
        ? { symbol, decimals }
        : undefined;
    rows.push({
      hash: transactionHash,
      chain: options.chain,
      networkId: options.networkId,
      direction,
      amountBaseUnits,
      timestamp: secondsToMs(entry.timestamp),
      status: 'confirmed',
      counterparty:
        fromSelf && toSelf ? null : fromSelf ? toAddress : fromAddress,
      explorerUrl:
        options.explorerBase !== undefined
          ? `${options.explorerBase}/tx/${encodeURIComponent(transactionHash)}`
          : null,
      ...(token !== undefined ? { token } : {}),
    });
  }
  return rows;
}

// ---------------------------------------------------------------------------
// Fetchers — single attempt per call. Ankr is credit-metered (700
// credits/call on Freemium) and rate-limited (50 req/min), so a retry
// inside the adapter would burn credits on a limit that is still in
// force; the payer 3 s poll is the retry loop (the Aptos precedent).
// ---------------------------------------------------------------------------

const ANKR_TIMEOUT_MS = 10000;

function classifyAnkrError(error: unknown): string {
  const message = toAdapterError(error).reason;
  if (/HTTP 429|rate limit/i.test(message)) return ANKR_RATE_LIMIT_REASON;
  if (/HTTP 401|HTTP 403/.test(message)) return ANKR_KEY_REJECTED_REASON;
  if (/HTTP 408|timed out/i.test(message)) return ANKR_TIMEOUT_REASON;
  return message;
}

/**
 * B2: the cursor for the next page — `result.nextPageToken`, a
 * non-empty string (Ankr docs: "a current page token provided at
 * the end of the response body"). Absent, empty or mistyped means
 * no more pages: a missing token is the last page, never an error,
 * so the walk ends cleanly instead of failing the read.
 */
export function parseAnkrNextPageToken(body: unknown): string | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const token = body.result.nextPageToken;
  return typeof token === 'string' && token !== '' ? token : null;
}

/** One page of native history for one address on one Ankr chain. Single attempt. */
export async function fetchAnkrHistoryPage(
  apiKey: string,
  blockchain: 'base',
  address: string,
  pageSize: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
  pageToken?: string,
): Promise<AdapterResult<HistoryPage>> {
  let body: unknown;
  try {
    body = await transport.request(
      ankrEndpoint(apiKey),
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(
          buildTransactionsByAddressBody(address, blockchain, pageSize, pageToken),
        ),
      },
      ANKR_TIMEOUT_MS,
    );
  } catch (error) {
    return { status: 'error', reason: classifyAnkrError(error) };
  }
  if (isRecord(body) && isRecord(body.error)) {
    const code = body.error.code;
    const message = body.error.message;
    const detail =
      typeof message === 'string' && message !== '' ? message : 'unknown error';
    return {
      status: 'error',
      reason:
        typeof code === 'number' || typeof code === 'string'
          ? `Ankr error ${String(code)}: ${detail}`
          : `Ankr error: ${detail}`,
    };
  }
  const rows = parseTransactionsByAddress(body, {
    address: address.toLowerCase(),
    explorerBase,
    blockchain,
    chain,
    networkId,
  });
  if (rows === null) {
    return {
      status: 'error',
      reason: 'Ankr returned malformed history — a row failed validation.',
    };
  }
  return {
    status: 'ok',
    data: { txs: rows, nextCursor: parseAnkrNextPageToken(body) },
    source: 'ankr',
    fetchedAt: Date.now(),
  };
}

/** Native history for one address on one Ankr chain. Single attempt. */
export async function fetchAnkrHistory(
  apiKey: string,
  blockchain: 'base',
  address: string,
  limit: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
): Promise<AdapterResult<AdapterTx[]>> {
  const page = await fetchAnkrHistoryPage(
    apiKey,
    blockchain,
    address,
    limit,
    chain,
    networkId,
    transport,
    explorerBase,
  );
  if (page.status !== 'ok') return page;
  return { status: 'ok', data: page.data.txs, source: 'ankr', fetchedAt: Date.now() };
}

/** One page of token history for one contract + address on one Ankr chain. Single attempt. */
export async function fetchAnkrTokenHistoryPage(
  apiKey: string,
  blockchain: 'base',
  contract: string,
  address: string,
  pageSize: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
  pageToken?: string,
): Promise<AdapterResult<HistoryPage>> {
  let body: unknown;
  try {
    body = await transport.request(
      ankrEndpoint(apiKey),
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(
          buildTokenTransfersBody(address, blockchain, pageSize, pageToken),
        ),
      },
      ANKR_TIMEOUT_MS,
    );
  } catch (error) {
    return { status: 'error', reason: classifyAnkrError(error) };
  }
  if (isRecord(body) && isRecord(body.error)) {
    const code = body.error.code;
    const message = body.error.message;
    const detail =
      typeof message === 'string' && message !== '' ? message : 'unknown error';
    return {
      status: 'error',
      reason:
        typeof code === 'number' || typeof code === 'string'
          ? `Ankr error ${String(code)}: ${detail}`
          : `Ankr error: ${detail}`,
    };
  }
  const rows = parseTokenTransfers(body, {
    address: address.toLowerCase(),
    contract: contract.toLowerCase(),
    explorerBase,
    blockchain,
    chain,
    networkId,
  });
  if (rows === null) {
    return {
      status: 'error',
      reason: 'Ankr returned malformed history — a row failed validation.',
    };
  }
  return {
    status: 'ok',
    data: { txs: rows, nextCursor: parseAnkrNextPageToken(body) },
    source: 'ankr',
    fetchedAt: Date.now(),
  };
}

/** Token history for one contract + address on one Ankr chain. Single attempt. */
export async function fetchAnkrTokenHistory(
  apiKey: string,
  blockchain: 'base',
  contract: string,
  address: string,
  limit: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
): Promise<AdapterResult<AdapterTx[]>> {
  const page = await fetchAnkrTokenHistoryPage(
    apiKey,
    blockchain,
    contract,
    address,
    limit,
    chain,
    networkId,
    transport,
    explorerBase,
  );
  if (page.status !== 'ok') return page;
  return { status: 'ok', data: page.data.txs, source: 'ankr', fetchedAt: Date.now() };
}
