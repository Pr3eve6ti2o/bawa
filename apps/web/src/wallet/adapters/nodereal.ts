/**
 * NodeReal MegaNode (BSCTrace) history source for BSC — payment-chain
 * allowlist lane (2026-12-04), hands-on, 0 Sol calls.
 *
 * BSC has no keyless free history indexer (Phase 1 + Lanes B3/B4/B5,
 * 2026-12-04): Etherscan V2 is paywalled per-chain, public Blockscout
 * instances are bot-gated, Routescan does not index chain 56, and no
 * provider issues a free API key without an account. The BSC source is
 * NodeReal MegaNode's `nr_getAssetTransfers` (BSCTrace, BNB Chain's
 * official replacement for the retired BscScan API) — free tier 10M
 * CU/month, 250 CU/call — via `POST
 * https://bsc-mainnet.nodereal.io/v1/{key}`. Base uses the Ankr
 * Advanced API instead (adapters/ankr.ts); the two chains split at the
 * EVM adapter, which routes BSC here and Base to Ankr.
 *
 * Key handling follows the repo's existing shared-key-in-public-client
 * pattern (buy providers, `buy-providers.ts:79`): a build-time
 * `VITE_*` env var read via `readEnv` (trimmed; empty = unset). No
 * key is ever invented — when `VITE_NODEREAL_API_KEY` is empty the EVM
 * adapter reports history `unavailable` with an honest "not set up
 * yet" reason, exactly like a Buy row with no key. The key is visible
 * in the shipped bundle — the same trade-off the Buy providers
 * already make; a narrower-scoped key or a signing proxy remains the
 * owner's call. Never log or print the key.
 *
 * This module is history-only: balance/fees/send for BSC already work
 * through the EVM adapter's RPC path, so this plugs in as the EVM
 * adapter's BSC history source. It is NOT a standalone adapter —
 * the registry is first-registration-wins and BSC already has an EVM
 * adapter.
 *
 * Method shape (probed live 2026-12-04 against a known funded BSC
 * address — see the lane report):
 * - `params` is an ARRAY with one object. An object `params` is
 *   rejected with JSON-RPC -32700 "parse error", and the category
 *   field is singular `category`, not `categories` (a `categories`
 *   field is ignored and the call fails with -32000 "invalid category
 *   param").
 * - Categories: `external` (native BNB) + `"20"` (ERC-20, NOT
 *   `"erc20"`). `value` is a hex string (32-byte padded for tokens);
 *   `decimal` is a digit string; `blockTimeStamp` is epoch seconds;
 *   `receiptsStatus` is an int (1 = success).
 * - One page returns at most 10 rows regardless of `pageSize`
 *   (pageSize 20 still returns 10); `pageKey` paginates. The adapter
 *   reads one page per direction and slices client-side.
 * - Two calls per read (toAddress + fromAddress), merged and deduped
 *   by hash, newest-first by block number: the API returns one
 *   direction per call, and the payer watch needs incoming while the
 *   Activity list needs both. A failed direction fails the whole
 *   read (a partial page could hide a payment).
 * - CORS: the endpoint echoes the live-site origin in
 *   `access-control-allow-origin`, so the browser can call it.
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

/** Build-time env var carrying the shared NodeReal API key. */
export const NODEREAL_API_KEY_ENV = 'VITE_NODEREAL_API_KEY';

/** NodeReal BSC mainnet base — the key is the URL path segment. */
export const NODEREAL_BSC_BASE = 'https://bsc-mainnet.nodereal.io/v1';

/**
 * Honest `unavailable` reason when no NodeReal key is configured — the
 * same "not set up yet" voice as a Buy row with no key.
 */
export const NODEREAL_NOT_CONFIGURED_REASON =
  'BNB Smart Chain history is not set up in this build yet — it needs an indexer key this build does not have.';

/** NodeReal rate-limit reason — retryable; the payer 3 s poll is the retry loop. */
export const NODEREAL_RATE_LIMIT_REASON =
  'NodeReal rate limit reached — try again shortly.';

/** NodeReal key-rejected reason — a configuration error, not a retryable one. */
export const NODEREAL_KEY_REJECTED_REASON =
  'The BNB Smart Chain history indexer key in this build was rejected.';

/** NodeReal timeout reason — retryable; the payer 3 s poll is the retry loop. */
export const NODEREAL_TIMEOUT_REASON =
  'NodeReal request timed out — try again shortly.';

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

/** The configured NodeReal API key, or null when unset. */
export function noderealApiKey(): string | null {
  return readEnv(NODEREAL_API_KEY_ENV);
}

/** The NodeReal BSC endpoint for a key. */
export function noderealEndpoint(apiKey: string): string {
  return `${NODEREAL_BSC_BASE}/${apiKey}`;
}

// ---------------------------------------------------------------------------
// Small JSON guards (same shape as the Ankr parsers in ankr.ts).
// ---------------------------------------------------------------------------

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.length > 0;
}

function isHexQuantity(value: unknown): value is string {
  // Iter41: same bound for hex quantities (see isDigitString).
  return (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^0x[0-9a-fA-F]+$/.test(value)
  );
}

/** Hex quantity (e.g. `0x2386f26fc10000`) to a decimal base-units string. */
function hexToDecimal(value: string): string {
  return BigInt(value).toString(10);
}

/** Hex block number to a number, or null when absent/invalid. */
function hexBlockToNumber(value: unknown): number | null {
  if (!isHexQuantity(value)) return null;
  const n = Number(BigInt(value));
  return Number.isFinite(n) ? n : null;
}

/** Epoch seconds (number) to epoch milliseconds, or null when absent/invalid. */
function secondsToMs(value: unknown): number | null {
  if (typeof value !== 'number' || !Number.isFinite(value)) return null;
  // Iter41: a huge finite seconds value overflowed to an
  // Infinity timestamp, rendered as "Invalid Date".
  const ms = value * 1000;
  // Iter43: see ankr secondsToMs — positive, near now.
  return Number.isFinite(ms) && ms > 0 && ms <= Date.now() + 86_400_000
    ? ms
    : null;
}

// Iter43: provider pages refused beyond 10,000 rows.
const HISTORY_PAGE_MAX = 10_000;

/** Token decimals: plain digits or an integer 0-255, or null. */
function parseDecimals(value: unknown): number | null {
  // Iter43: a long digit string converted to Infinity here
  // (no finite check on that branch) and any finite number
  // passed, including negative and fractional — both make
  // the amount formatter throw in TxRow.
  if (
    typeof value === 'number' &&
    Number.isSafeInteger(value) &&
    value >= 0 &&
    value <= 255
  ) {
    return value;
  }
  if (typeof value === 'string' && value.length <= 3 && /^\d+$/.test(value)) {
    const decimals = Number(value);
    return decimals <= 255 ? decimals : null;
  }
  return null;
}

// ---------------------------------------------------------------------------
// nr_getAssetTransfers — native + token history.
// ---------------------------------------------------------------------------

/** NodeReal transfer categories the adapter reads. */
export type NodeRealCategory = 'external' | '20';

/**
 * Request body for `nr_getAssetTransfers`. `params` is an ARRAY with
 * one object (an object `params` is rejected with -32700), and the
 * category field is singular `category`. One direction per call:
 * the caller passes `toAddress` for incoming and `fromAddress` for
 * outgoing, and merges the two pages.
 */
export function buildAssetTransfersBody(
  direction: { toAddress: string } | { fromAddress: string },
  categories: NodeRealCategory[],
  pageSize: number,
  pageKey?: string,
): Record<string, unknown> {
  return {
    jsonrpc: '2.0',
    id: 1,
    method: 'nr_getAssetTransfers',
    params: [
      {
        ...direction,
        category: categories,
        pageSize,
        ...(pageKey !== undefined ? { pageKey } : {}),
      },
    ],
  };
}

export interface NodeRealTransfersParseOptions {
  /** Lowercased watched address. */
  address: string;
  /** Lowercased token contract the caller asked for, or undefined for native. */
  contract?: string;
  /** Explorer base for the tx link (undefined = no explorer link). */
  explorerBase?: string;
  /** Chain id carried on every AdapterTx row. */
  chain: ChainId;
  /** Network id carried on every AdapterTx row. */
  networkId: string;
}

/** A parsed transfer row with its block number (for newest-first merge). */
export interface NodeRealParsedRow {
  tx: AdapterTx;
  blockNum: number;
}

/**
 * Parse an `nr_getAssetTransfers` response body into adapter txs
 * (with block numbers). Returns null when the page is malformed —
 * the caller fails the whole page (the 1A-F40 strictness the
 * Etherscan parsers use), because a silently-dropped row could hide
 * a payment. When `contract` is set, only transfers of that contract
 * are kept (client-side filter — the API has no contract parameter);
 * non-matching transfers are dropped, not an error.
 *
 * `value` is a hex string (32-byte padded for tokens) — the base-units
 * amount. `decimal` is a digit string (token decimals). `receiptsStatus`
 * is an int (1 = success); absent or unrecognised means confirmed
 * (the Ankr parser's default).
 */
export function parseAssetTransfers(
  body: unknown,
  options: NodeRealTransfersParseOptions,
): NodeRealParsedRow[] | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const transfers = body.result.transfers;
  if (!Array.isArray(transfers) || transfers.length > HISTORY_PAGE_MAX) return null;
  const rows: NodeRealParsedRow[] = [];
  for (const entry of transfers) {
    if (!isRecord(entry)) return null;
    const hash = entry.hash;
    const from = entry.from;
    const to = entry.to;
    const value = entry.value;
    const blockNum = entry.blockNum;
    if (!isNonEmptyString(hash)) return null;
    if (!isNonEmptyString(from)) return null;
    // `to` is null on contract creation — allowed; an empty string
    // is treated the same way.
    const toValue = typeof to === 'string' ? to : null;
    if (!isHexQuantity(value)) return null;
    const blockNumber = hexBlockToNumber(blockNum);
    if (blockNumber === null) return null;
    // Token filter — the API has no contractAddress parameter.
    // Non-matching transfers are dropped, not an error.
    if (options.contract !== undefined) {
      const contractAddress = entry.contractAddress;
      if (
        typeof contractAddress !== 'string' ||
        contractAddress.toLowerCase() !== options.contract
      ) {
        continue;
      }
    }
    const fromSelf = from.toLowerCase() === options.address;
    const toSelf = toValue !== null && toValue.toLowerCase() === options.address;
    // A transfer where the address is in neither party is valid but
    // not a transfer for this address — drop it rather than failing
    // the page; it cannot be a payment to or from this address.
    if (!fromSelf && !toSelf) continue;
    const direction: AdapterTx['direction'] =
      fromSelf && toSelf ? 'self' : fromSelf ? 'out' : 'in';
    const receiptsStatus = entry.receiptsStatus;
    const failed =
      receiptsStatus === 0 ||
      receiptsStatus === '0x0' ||
      receiptsStatus === '0';
    const asset = entry.asset;
    const decimals = parseDecimals(entry.decimal);
    const token =
      options.contract !== undefined &&
      typeof asset === 'string' &&
      asset !== '' &&
      asset.length <= 64 &&
      ![...asset].some((ch) => ch.charCodeAt(0) < 32 || ch.charCodeAt(0) === 127) &&
      decimals !== null
        ? { symbol: asset, decimals }
        : undefined;
    rows.push({
      tx: {
        hash,
        chain: options.chain,
        networkId: options.networkId,
        direction,
        amountBaseUnits: hexToDecimal(value),
        timestamp: secondsToMs(entry.blockTimeStamp),
        status: failed ? 'failed' : 'confirmed',
        counterparty:
          fromSelf && toSelf ? null : fromSelf ? toValue : from,
        explorerUrl:
          options.explorerBase !== undefined
            ? `${options.explorerBase}/tx/${encodeURIComponent(hash)}`
            : null,
        ...(token !== undefined ? { token } : {}),
      },
      blockNum: blockNumber,
    });
  }
  return rows;
}

// ---------------------------------------------------------------------------
// Fetchers — single attempt per call. NodeReal is CU-metered (250
// CU/call on the free tier) and rate-limited, so a retry inside the
// adapter would burn budget on a limit that is still in force; the
// payer 3 s poll is the retry loop (the Aptos precedent).
// ---------------------------------------------------------------------------

const NODEREAL_TIMEOUT_MS = 10000;

/** One page is at most 10 rows regardless of `pageSize` (probed live). */
export const NODEREAL_PAGE_SIZE = 10;

function classifyNodeRealError(error: unknown): string {
  const message = toAdapterError(error).reason;
  if (/HTTP 429|rate limit/i.test(message)) return NODEREAL_RATE_LIMIT_REASON;
  if (/HTTP 401|HTTP 403/.test(message)) return NODEREAL_KEY_REJECTED_REASON;
  if (/HTTP 408|timed out/i.test(message)) return NODEREAL_TIMEOUT_REASON;
  return message;
}

/** One `nr_getAssetTransfers` page for one direction. Single attempt. */
async function fetchAssetTransfersPage(
  apiKey: string,
  direction: { toAddress: string } | { fromAddress: string },
  categories: NodeRealCategory[],
  pageSize: number,
  options: NodeRealTransfersParseOptions,
  transport: FetchTransport,
  pageKey?: string,
): Promise<
  AdapterResult<{ rows: NodeRealParsedRow[]; nextPageKey: string | null }>
> {
  let body: unknown;
  try {
    body = await transport.request(
      noderealEndpoint(apiKey),
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(
          buildAssetTransfersBody(direction, categories, pageSize, pageKey),
        ),
      },
      NODEREAL_TIMEOUT_MS,
    );
  } catch (error) {
    return { status: 'error', reason: classifyNodeRealError(error) };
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
          ? `NodeReal error ${String(code)}: ${detail}`
          : `NodeReal error: ${detail}`,
    };
  }
  const rows = parseAssetTransfers(body, options);
  if (rows === null) {
    return {
      status: 'error',
      reason: 'NodeReal returned malformed history — a row failed validation.',
    };
  }
  return {
    status: 'ok',
    data: { rows, nextPageKey: parseNodeRealNextPageKey(body) },
    source: 'nodereal',
    fetchedAt: Date.now(),
  };
}

/**
 * B2: the cursor for the next page — `result.pageKey`, a non-empty
 * string. Absent, empty or mistyped means no more pages: a missing
 * key is the last page, never an error, so the walk ends cleanly
 * instead of failing the read. (The API's pageKey shape is the one
 * live-probed 2026-12-04; whether the field is present on every
 * response is a live-verification item.)
 */
export function parseNodeRealNextPageKey(body: unknown): string | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const key = body.result.pageKey;
  return typeof key === 'string' && key !== '' ? key : null;
}

/**
 * B2: the two direction pageKeys travel as one opaque cursor — a
 * JSON string of `{ inKey, outKey }`. One page round fetches both
 * directions, so the cursor must carry both; null means that side
 * has no further pages. A cursor that encodes both nulls is itself
 * null (no more pages), and a malformed cursor decodes to null so
 * the caller can report it instead of silently re-fetching page 1.
 */
export function encodeNodeRealPageCursor(
  inKey: string | null,
  outKey: string | null,
): string | null {
  if (inKey === null && outKey === null) return null;
  return JSON.stringify({ inKey, outKey });
}

export function decodeNodeRealPageCursor(
  cursor: string,
): { inKey: string | null; outKey: string | null } | null {
  // Iter50: a page cursor is two short keys; bound the parse.
  if (cursor.length > 8_192) return null;
  let parsed: unknown;
  try {
    parsed = JSON.parse(cursor) as unknown;
  } catch {
    return null;
  }
  if (!isRecord(parsed)) return null;
  const inKey = parsed.inKey;
  const outKey = parsed.outKey;
  if (
    (inKey !== null && typeof inKey !== 'string') ||
    (outKey !== null && typeof outKey !== 'string')
  ) {
    return null;
  }
  return { inKey: inKey as string | null, outKey: outKey as string | null };
}

/**
 * Merge two direction pages (incoming + outgoing) into one
 * newest-first list, deduped by hash, plus the cursor for the next
 * round (null when both sides are exhausted). A failed direction
 * fails the whole read — a partial page could hide a payment.
 *
 * No slicing here: a page round is at most 10 rows per direction,
 * and the paged callers accumulate whole rounds. The single-page
 * callers slice to their limit after the merge.
 */
function mergeDirectionPages(
  incoming: AdapterResult<{ rows: NodeRealParsedRow[]; nextPageKey: string | null }>,
  outgoing: AdapterResult<{ rows: NodeRealParsedRow[]; nextPageKey: string | null }>,
): AdapterResult<{ rows: NodeRealParsedRow[]; nextCursor: string | null }> {
  if (incoming.status !== 'ok') return incoming;
  if (outgoing.status !== 'ok') return outgoing;
  const seen = new Set<string>();
  const merged: NodeRealParsedRow[] = [];
  for (const row of [...incoming.data.rows, ...outgoing.data.rows]) {
    if (seen.has(row.tx.hash)) continue;
    seen.add(row.tx.hash);
    merged.push(row);
  }
  // Stable sort, newest block first; within a block the API's
  // newest-first page order is kept.
  merged.sort((a, b) => b.blockNum - a.blockNum);
  return {
    status: 'ok',
    data: {
      rows: merged,
      nextCursor: encodeNodeRealPageCursor(
        incoming.data.nextPageKey,
        outgoing.data.nextPageKey,
      ),
    },
    source: 'nodereal',
    fetchedAt: Date.now(),
  };
}

/** One page round (both directions) of native (BNB) history for one address on BSC. Single attempt per direction. */
export async function fetchNodeRealHistoryPage(
  apiKey: string,
  address: string,
  limit: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
  cursor?: string,
): Promise<AdapterResult<HistoryPage>> {
  const options: NodeRealTransfersParseOptions = {
    address: address.toLowerCase(),
    explorerBase,
    chain,
    networkId,
  };
  const pageSize = Math.min(Math.max(limit, 1), NODEREAL_PAGE_SIZE);
  let keys: { inKey: string | null; outKey: string | null } = {
    inKey: null,
    outKey: null,
  };
  if (cursor !== undefined) {
    const decoded = decodeNodeRealPageCursor(cursor);
    if (decoded === null) {
      return { status: 'error', reason: 'NodeReal page cursor is invalid.' };
    }
    keys = decoded;
  }
  const [incoming, outgoing] = await Promise.all([
    fetchAssetTransfersPage(
      apiKey,
      { toAddress: address },
      ['external'],
      pageSize,
      options,
      transport,
      keys.inKey ?? undefined,
    ),
    fetchAssetTransfersPage(
      apiKey,
      { fromAddress: address },
      ['external'],
      pageSize,
      options,
      transport,
      keys.outKey ?? undefined,
    ),
  ]);
  const merged = mergeDirectionPages(incoming, outgoing);
  if (merged.status !== 'ok') return merged;
  return {
    status: 'ok',
    data: {
      txs: merged.data.rows.map((row) => row.tx),
      nextCursor: merged.data.nextCursor,
    },
    source: 'nodereal',
    fetchedAt: Date.now(),
  };
}

/** Native (BNB) history for one address on BSC. Single attempt per direction. */
export async function fetchNodeRealHistory(
  apiKey: string,
  address: string,
  limit: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
): Promise<AdapterResult<AdapterTx[]>> {
  const page = await fetchNodeRealHistoryPage(
    apiKey,
    address,
    limit,
    chain,
    networkId,
    transport,
    explorerBase,
  );
  if (page.status !== 'ok') return page;
  return {
    status: 'ok',
    data: page.data.txs.slice(0, limit),
    source: 'nodereal',
    fetchedAt: Date.now(),
  };
}

/** One page round (both directions) of token history for one contract + address on BSC. Single attempt per direction. */
export async function fetchNodeRealTokenHistoryPage(
  apiKey: string,
  contract: string,
  address: string,
  limit: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
  cursor?: string,
): Promise<AdapterResult<HistoryPage>> {
  const options: NodeRealTransfersParseOptions = {
    address: address.toLowerCase(),
    contract: contract.toLowerCase(),
    explorerBase,
    chain,
    networkId,
  };
  const pageSize = Math.min(Math.max(limit, 1), NODEREAL_PAGE_SIZE);
  let keys: { inKey: string | null; outKey: string | null } = {
    inKey: null,
    outKey: null,
  };
  if (cursor !== undefined) {
    const decoded = decodeNodeRealPageCursor(cursor);
    if (decoded === null) {
      return { status: 'error', reason: 'NodeReal page cursor is invalid.' };
    }
    keys = decoded;
  }
  const [incoming, outgoing] = await Promise.all([
    fetchAssetTransfersPage(
      apiKey,
      { toAddress: address },
      ['20'],
      pageSize,
      options,
      transport,
      keys.inKey ?? undefined,
    ),
    fetchAssetTransfersPage(
      apiKey,
      { fromAddress: address },
      ['20'],
      pageSize,
      options,
      transport,
      keys.outKey ?? undefined,
    ),
  ]);
  const merged = mergeDirectionPages(incoming, outgoing);
  if (merged.status !== 'ok') return merged;
  return {
    status: 'ok',
    data: {
      txs: merged.data.rows.map((row) => row.tx),
      nextCursor: merged.data.nextCursor,
    },
    source: 'nodereal',
    fetchedAt: Date.now(),
  };
}

/** Token history for one contract + address on BSC. Single attempt per direction. */
export async function fetchNodeRealTokenHistory(
  apiKey: string,
  contract: string,
  address: string,
  limit: number,
  chain: ChainId,
  networkId: string,
  transport: FetchTransport,
  explorerBase?: string,
): Promise<AdapterResult<AdapterTx[]>> {
  const page = await fetchNodeRealTokenHistoryPage(
    apiKey,
    contract,
    address,
    limit,
    chain,
    networkId,
    transport,
    explorerBase,
  );
  if (page.status !== 'ok') return page;
  return {
    status: 'ok',
    data: page.data.txs.slice(0, limit),
    source: 'nodereal',
    fetchedAt: Date.now(),
  };
}
