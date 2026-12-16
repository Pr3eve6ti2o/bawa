/**
 * Provenance adapter (blockers+reverify Batch 3, 2026-12-13).
 *
 * Native HASH balance + history via a public Cosmos LCD endpoint
 * with browser CORS: https://provenance-api.polkachu.com (keyless,
 * `access-control-allow-origin: *`, probed live 2026-12-13). The
 * chain's own LCD (api.provenance.io) answers server-side but sends
 * no CORS header, which is why Provenance history stayed blocked
 * until this route was probed; no proxy and no key are needed now.
 *
 * Probe evidence (2026-12-13, live mainnet): node_info reports
 * pio-mainnet-1; bank balances answer per address (empty list for a
 * fresh address, distinct from a funded one); tx search
 * `query=message.sender='pb1…'` returns that sender's real
 * transactions newest-first with tx_responses (hash, height, code,
 * timestamp) and full messages; an unseen address returns an empty
 * list, not an error. The nhash supply read (9.5e19) pins HASH at
 * 9 decimals against the 100B max supply.
 *
 * History scope: native HASH transfers only. Rows come from
 * /cosmos.bank.v1beta1.MsgSend messages carrying nhash, read from
 * two searches (message.sender and transfer.recipient) merged and
 * deduped by hash. Contract calls and other message types that
 * move no HASH to or from the address are not native-transfer rows
 * and are dropped, never dressed up with a guessed amount — the
 * same rule the Sui adapter applies to balance changes. A failed
 * transaction (code != 0) reports `failed`.
 *
 * Single source, stated plainly: if the Polkachu LCD is down,
 * balance and history report an error result, never an empty
 * history or a zero balance. Fee-quote and tx inputs are not
 * built — they report unavailable. Broadcast stays disabled.
 */
import {
  createDisabledBroadcast,
  httpFetchTransport,
  toAdapterError,
  unavailableResult,
  type AdapterBalance,
  type AdapterResult,
  type AdapterTx,
  type ChainAdapter,
  type FeeEstimate,
  type FetchTransport,
  type TxInput,
} from './types';
import { isRecord } from '../guards';

const NETWORK_ID = 'cosmos:pio-mainnet-1';
const LCD_BASE = 'https://provenance-api.polkachu.com';
const HASH_DENOM = 'nhash';
const HASH_DECIMALS = 9;
const SOURCE = 'provenance-lcd';
const LCD_TIMEOUT_MS = 12_000;
const MAX_HISTORY_LIMIT = 25;

export interface ProvenanceAdapterOverrides {
  lcdBase?: string;
  transport?: FetchTransport;
}

/** True for a Provenance bech32 account address (pb1…). */
export function isProvenanceAddress(address: string): boolean {
  return /^pb1[023456789acdefghjklmnpqrstuvwxyz]{38,58}$/.test(address.trim());
}

/**
 * Parse a bank balances body into the nhash amount. An address with
 * no balances answers an empty list — a genuine zero, distinct
 * from an unreadable body (null).
 */
export function parseProvenanceBalance(raw: unknown): string | null {
  if (!isRecord(raw) || !Array.isArray(raw['balances'])) return null;
  for (const entry of raw['balances'] as unknown[]) {
    if (!isRecord(entry)) return null;
    if (entry['denom'] === HASH_DENOM) {
      const amount = entry['amount'];
      return typeof amount === 'string' && /^\d+$/.test(amount)
        ? amount
        : null;
    }
  }
  return '0';
}

/**
 * Map one tx-search response pair (tx + tx_response, same index)
 * to the native HASH transfer rows involving `owner`. A MsgSend
 * from the owner is `out`, to the owner is `in`; a self-send is
 * `out` with the owner as counterparty, matching the EVM rows.
 */
export function provenanceTxToAdapterTxs(
  tx: unknown,
  response: unknown,
  owner: string,
): AdapterTx[] {
  if (!isRecord(response)) return [];
  const hash = response['txhash'];
  if (typeof hash !== 'string' || hash === '' || hash.length > 256) return [];
  const tsRaw = response['timestamp'];
  const parsedTs = typeof tsRaw === 'string' ? Date.parse(tsRaw) : NaN;
  // Iter43: positive and near now, like the other history
  // parsers — far-future rows sort first for ever.
  const timestamp =
    Number.isFinite(parsedTs) && parsedTs > 0 && parsedTs <= Date.now() + 86_400_000
      ? parsedTs
      : null;
  const failed = !(response['code'] === 0 || response['code'] === '0');
  const body = isRecord(tx) && isRecord(tx['body']) ? tx['body'] : null;
  const messages =
    body !== null && Array.isArray(body['messages'])
      ? (body['messages'] as unknown[])
      : [];
  // Iter43: provider arrays refused beyond 10,000 entries.
  if (messages.length > 10_000) return [];
  const rows: AdapterTx[] = [];
  for (const message of messages) {
    if (!isRecord(message)) continue;
    if (message['@type'] !== '/cosmos.bank.v1beta1.MsgSend') continue;
    const from = message['from_address'];
    const to = message['to_address'];
    if (typeof from !== 'string' || typeof to !== 'string') continue;
    if (from !== owner && to !== owner) continue;
    const coins = Array.isArray(message['amount'])
      ? (message['amount'] as unknown[])
      : [];
    if (coins.length > 10_000) continue;
    let amount: bigint | null = null;
    for (const coin of coins) {
      if (!isRecord(coin) || coin['denom'] !== HASH_DENOM) continue;
      const value = coin['amount'];
      // Iter41: 1,000-digit bound, as in tryBigInt.
      if (
        typeof value === 'string' &&
        value.length <= 1_000 &&
        /^\d+$/.test(value)
      ) {
        amount = (amount ?? 0n) + BigInt(value);
      }
    }
    if (amount === null) continue;
    const direction = from === owner ? 'out' : 'in';
    rows.push({
      hash,
      chain: 'provenance',
      networkId: NETWORK_ID,
      direction,
      amountBaseUnits: amount.toString(),
      counterparty: direction === 'out' ? to : from,
      timestamp,
      status: failed ? 'failed' : 'confirmed',
      explorerUrl: `https://explorer.provenance.io/tx/${encodeURIComponent(hash)}`,
    });
  }
  return rows;
}

/** Parse one tx-search body into rows for `owner`; null = unreadable. */
export function parseProvenanceHistory(
  raw: unknown,
  owner: string,
): AdapterTx[] | null {
  if (!isRecord(raw)) return null;
  const txs = raw['txs'];
  const responses = raw['tx_responses'];
  if (!Array.isArray(txs) || !Array.isArray(responses)) return null;
  if (txs.length > 10_000 || responses.length > 10_000) return null;
  const rows: AdapterTx[] = [];
  for (let i = 0; i < responses.length; i += 1) {
    rows.push(...provenanceTxToAdapterTxs(txs[i], responses[i], owner));
  }
  return rows;
}

/**
 * Builds the Provenance ChainAdapter: native HASH balance +
 * history via the public LCD. Overrides inject a different base or
 * transport (tests). Receive and history only: fee-quote and tx
 * inputs report unavailable and broadcast stays disabled.
 */
export function createProvenanceAdapter(
  overrides: ProvenanceAdapterOverrides = {},
): ChainAdapter {
  const lcdBase = (overrides.lcdBase ?? LCD_BASE).replace(/\/$/, '');
  const transport = overrides.transport ?? httpFetchTransport;

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const owner = address.trim();
    if (!isProvenanceAddress(owner)) {
      return { status: 'error', reason: 'Invalid Provenance address' };
    }
    let raw: unknown;
    try {
      raw = await transport.request(
        `${lcdBase}/cosmos/bank/v1beta1/balances/${encodeURIComponent(owner)}`,
        undefined,
        LCD_TIMEOUT_MS,
      );
    } catch (error: unknown) {
      return { status: 'error', reason: toAdapterError(error).reason };
    }
    const value = parseProvenanceBalance(raw);
    if (value === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a HASH balance',
      };
    }
    const now = Date.now();
    return {
      status: 'ok',
      data: {
        chain: 'provenance',
        address,
        networkId: NETWORK_ID,
        valueBaseUnits: value,
        decimals: HASH_DECIMALS,
        source: SOURCE,
        fetchedAt: now,
      },
      source: SOURCE,
      fetchedAt: now,
    };
  };

  const search = async (
    query: string,
    limit: number,
  ): Promise<unknown> =>
    transport.request(
      `${lcdBase}/cosmos/tx/v1beta1/txs?query=${encodeURIComponent(query)}` +
        `&order_by=ORDER_BY_DESC&pagination.limit=${limit}`,
      undefined,
      LCD_TIMEOUT_MS,
    );

  const getHistory = async (
    address: string,
    limit = 25,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const owner = address.trim();
    if (!isProvenanceAddress(owner)) {
      return { status: 'error', reason: 'Invalid Provenance address' };
    }
    const clamped = Math.max(1, Math.min(MAX_HISTORY_LIMIT, Math.trunc(limit)));
    let sentRaw: unknown;
    let receivedRaw: unknown;
    try {
      sentRaw = await search(`message.sender='${owner}'`, clamped);
      receivedRaw = await search(`transfer.recipient='${owner}'`, clamped);
    } catch (error: unknown) {
      return { status: 'error', reason: toAdapterError(error).reason };
    }
    const sent = parseProvenanceHistory(sentRaw, owner);
    const received = parseProvenanceHistory(receivedRaw, owner);
    if (sent === null || received === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a Provenance transaction list',
      };
    }
    const seen = new Set<string>();
    const merged: AdapterTx[] = [];
    for (const row of [...sent, ...received]) {
      const key = `${row.hash}:${row.direction}:${row.amountBaseUnits}:${row.counterparty ?? ''}`;
      if (seen.has(key)) continue;
      seen.add(key);
      merged.push(row);
    }
    merged.sort((a, b) => (b.timestamp ?? 0) - (a.timestamp ?? 0));
    return {
      status: 'ok',
      data: merged.slice(0, clamped),
      source: SOURCE,
      fetchedAt: Date.now(),
    };
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> =>
    unavailableResult('Fee-quote is not connected for Provenance yet.');

  const getTxInputs = async (
    _address: string,
  ): Promise<AdapterResult<TxInput>> =>
    unavailableResult('Transaction inputs are not connected for Provenance yet.');

  const broadcast = createDisabledBroadcast();

  return {
    chain: 'provenance',
    networkId: NETWORK_ID,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast,
  };
}
