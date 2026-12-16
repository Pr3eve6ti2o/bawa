/**
 * Aptos adapter (payment-chain allowlist expansion, Lane B2, 2026-12-04).
 *
 * Native APT history + balance via the Aptos Labs indexer GraphQL API
 * (https://api.mainnet.aptoslabs.com/v1/graphql, keyless, anonymous).
 * History reads `fungible_asset_activities` for the watched address
 * filtered to the APT asset (0x1::aptos_coin::AptosCoin): Deposit is an
 * incoming transfer, Withdraw and the gas-fee event are outgoing. The
 * rows are finalised ledger entries, so they report `confirmed`.
 *
 * Probe evidence (2026-12-04, live mainnet, mild-elm): the indexer
 * returns real activities for a known funded address (owner filter
 * proven); the Deposit type filter lists real incoming transfers
 * (global query returned Deposit rows with owner, asset, amount,
 * version and timestamp); and the rows cross-check against the
 * fullnode transaction by version — version 8348668460 is tx
 * 0x71a8d6954d90900c7dc23e5403722cb118a9e7bec4fa98787fbb0b089ce724f2
 * whose stablecoin Deposit events carry exactly the indexer's
 * amounts and owners (1051915 to 0x704370ac6f54..., 8860 to
 * 0xfe38671ae717...). The owner+type filter executes correctly (it
 * returns the correct empty set for an address with no deposits).
 *
 * Rate limit (anonymous, per IP): 40,000 compute units per 300 s.
 * A limit-50 query timed out upstream (HTTP 408) and the shared
 * egress IP hit 429 repeatedly during probing, so the adapter uses
 * small limits (at most 10 rows per history call — the payment watch
 * asks for 10) and makes ONE attempt per call: the payer-page poll
 * (every 3 s) is the retry loop, and an immediate retry would only
 * burn the anonymous budget. A 429 or 408 is returned as an error
 * result with a retryable reason, never as an empty history.
 *
 * Scope: APT only. No Aptos tokens are registered in this repo, so
 * the only Aptos payment option is native APT and getHistory reads
 * the APT asset only. The fullnode REST API cannot power this
 * adapter: FA-migrated accounts have no CoinStore (404), the legacy
 * coin::balance view returns a false 0 for a funded trader, and the
 * primary_fungible_store::balance view aborts (4016) for every
 * address tried — see lane-aptos.md for the full evaluation.
 *
 * Hash limitation: fungible_asset_activities carries no transaction
 * hash in the fields this adapter reads, so entries report hash ''
 * (like the SPL/Jetton/TRC-20 synthetic balance entries the payer
 * page already handles: the policy-verdict fetch is skipped and the
 * status still completes on the confirmed amount). The hash is
 * obtainable per version from the fullnode
 * (/v1/transactions/by_version/{v}); wiring that enrichment is a
 * follow-up, not a blocker for the payment watch.
 *
 * Fee-quote and tx inputs are not built — they report unavailable,
 * never faked. Broadcast stays disabled. Aptos sending is
 * capability-blocked, so the send flow never calls this adapter's
 * tx inputs.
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

const NETWORK_ID = 'aptos:1';
const INDEXER_URL = 'https://api.mainnet.aptoslabs.com/v1/graphql';
const APT_ASSET = '0x1::aptos_coin::AptosCoin';
const APT_DECIMALS = 8;
const SOURCE = 'aptos-indexer';
const FULLNODE_URL = 'https://fullnode.mainnet.aptoslabs.com/v1';
const FULLNODE_SOURCE = 'aptos-fullnode';
const GRAPHQL_TIMEOUT_MS = 10_000;
const MAX_HISTORY_LIMIT = 10;

const DEPOSIT_TYPE = '0x1::fungible_asset::Deposit';
const WITHDRAW_TYPE = '0x1::fungible_asset::Withdraw';
const GAS_FEE_TYPE = '0x1::aptos_coin::GasFeeEvent';

const RATE_LIMIT_REASON =
  'Aptos indexer rate limit reached — try again shortly.';
const INDEXER_TIMEOUT_REASON =
  'Aptos indexer timed out — try again shortly.';

export interface AptosAdapterOverrides {
  indexerUrl?: string;
  fullnodeUrl?: string;
  transport?: FetchTransport;
}

/**
 * Normalise an Aptos address to lowercase full 0x + 64 hex. Accepts
 * the short form (0x1) and expands it; rejects non-hex, over-long or
 * empty input. The indexer stores full-form lowercase addresses, so
 * every comparison uses this form.
 */
export function normaliseAptosAddress(address: string): string | null {
  const trimmed = address.trim().toLowerCase();
  if (!trimmed.startsWith('0x')) return null;
  const hex = trimmed.slice(2);
  if (hex.length === 0 || hex.length > 64 || !/^[0-9a-f]+$/.test(hex)) {
    return null;
  }
  return '0x' + hex.padStart(64, '0');
}

function graphqlQuery(query: string): string {
  return JSON.stringify({ query });
}

function historyQuery(owner: string, limit: number): string {
  return `query { fungible_asset_activities(where: {owner_address: {_eq: "${owner}"}, asset_type: {_eq: "${APT_ASSET}"}}, order_by: {transaction_version: desc}, limit: ${limit}) { owner_address asset_type amount type transaction_version transaction_timestamp } }`;
}

function balanceQuery(owner: string): string {
  return `query { current_fungible_asset_balances(where: {owner_address: {_eq: "${owner}"}, asset_type: {_eq: "${APT_ASSET}"}}) { amount } }`;
}

function reasonForIndexerError(error: unknown): string {
  const message = error instanceof Error ? error.message : String(error);
  if (/429/.test(message)) return RATE_LIMIT_REASON;
  if (/408|timed out/i.test(message)) return INDEXER_TIMEOUT_REASON;
  return toAdapterError(error).reason;
}

function parseAmount(value: unknown): string | null {
  if (typeof value === 'number') {
    if (!Number.isSafeInteger(value) || value < 0) return null;
    return String(value);
  }
  // Iter43: 1,000-digit bound, as in tryBigInt.
  if (typeof value === 'string' && value.length <= 1_000 && /^\d+$/.test(value)) return value;
  return null;
}

function parseTimestamp(value: unknown): number | null {
  if (typeof value !== 'string') return null;
  const ms = Date.parse(value);
  // Iter43: positive and near now, like the other history
  // parsers — far-future rows sort first for ever.
  return Number.isFinite(ms) && ms > 0 && ms <= Date.now() + 86_400_000
    ? ms
    : null;
}

/**
 * Map one fungible_asset_activities row to an AdapterTx. Returns null
 * for rows that are not APT movements (other assets are filtered by
 * the query, but a defensive check stays) or for unknown event types
 * — a direction must never be guessed.
 */
function aptActivityToTx(row: unknown): AdapterTx | null {
  if (!isRecord(row)) return null;
  if (row['asset_type'] !== APT_ASSET) return null;
  const type = row['type'];
  let direction: 'in' | 'out';
  if (type === DEPOSIT_TYPE) {
    direction = 'in';
  } else if (type === WITHDRAW_TYPE || type === GAS_FEE_TYPE) {
    direction = 'out';
  } else {
    return null;
  }
  const amount = parseAmount(row['amount']);
  if (amount === null) return null;
  return {
    hash: '',
    chain: 'aptos',
    networkId: NETWORK_ID,
    direction,
    amountBaseUnits: amount,
    counterparty: null,
    timestamp: parseTimestamp(row['transaction_timestamp']),
    status: 'confirmed',
    explorerUrl: null,
  };
}

function parseActivities(raw: unknown): AdapterTx[] | null {
  if (!isRecord(raw)) return null;
  const data = raw['data'];
  if (!isRecord(data)) return null;
  const rows = data['fungible_asset_activities'];
  // Iter43: provider pages refused beyond 10,000 rows.
  if (!Array.isArray(rows) || rows.length > 10_000) return null;
  const txs: AdapterTx[] = [];
  for (const row of rows as unknown[]) {
    const tx = aptActivityToTx(row);
    if (tx !== null) txs.push(tx);
  }
  return txs;
}

/**
 * Fullnode REST balance: a bare JSON number of octas. Beyond the
 * safe-integer range JSON parsing has already lost precision, so
 * that is unreadable (the indexer fallback, whose amount can be
 * a digit string, decides) — never a rounded balance.
 */
export function parseFullnodeBalance(raw: unknown): string | null {
  if (typeof raw === 'number') {
    return Number.isSafeInteger(raw) && raw >= 0 ? String(raw) : null;
  }
  if (typeof raw === 'string' && raw.length <= 1_000 && /^\d+$/.test(raw)) return raw;
  return null;
}

function parseBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  const data = raw['data'];
  if (!isRecord(data)) return null;
  const rows = data['current_fungible_asset_balances'];
  if (!Array.isArray(rows)) return null;
  if (rows.length === 0) return '0';
  return parseAmount((rows[0] as Record<string, unknown>)['amount']);
}

/**
 * Builds the Aptos ChainAdapter: native APT balance + history via the
 * Aptos Labs indexer GraphQL API. Overrides inject a different indexer
 * URL or fetch transport (tests); defaults are the keyless mainnet
 * indexer and httpFetchTransport. History is capped at 10 rows with one
 * attempt per call — the payer-page poll is the retry loop. Receive and
 * history only: fee-quote and tx inputs report unavailable and
 * broadcast stays disabled (Aptos sending is capability-blocked).
 */
export function createAptosAdapter(
  overrides: AptosAdapterOverrides = {},
): ChainAdapter {
  const indexerUrl = overrides.indexerUrl ?? INDEXER_URL;
  const fullnodeUrl = overrides.fullnodeUrl ?? FULLNODE_URL;
  const transport = overrides.transport ?? httpFetchTransport;

  const postGraphql = async (query: string): Promise<unknown> => {
    const raw = await transport.request(
      indexerUrl,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: graphqlQuery(query),
      },
      GRAPHQL_TIMEOUT_MS,
    );
    if (isRecord(raw) && Array.isArray(raw['errors'])) {
      const first = raw['errors'][0];
      const message =
        isRecord(first) && typeof first['message'] === 'string'
          ? first['message']
          : 'Indexer query failed';
      throw new Error(message);
    }
    return raw;
  };

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const owner = normaliseAptosAddress(address);
    if (owner === null) {
      return { status: 'error', reason: 'Invalid Aptos address' };
    }
    // Iteration 30 (2026-12-16, probed live): the fullnode REST
    // balance endpoint answers keyless with CORS, a genuine 0
    // for an unfunded address, and figures identical to the
    // indexer for the three largest holders. It is the primary
    // source now; the indexer GraphQL read (rate-limited
    // anonymously) is the fallback, and both failing is an
    // error, never a zero.
    let value: string | null = null;
    let source = FULLNODE_SOURCE;
    let fullnodeError: unknown = null;
    try {
      const raw = await transport.request(
        fullnodeUrl + '/accounts/' + owner + '/balance/' + APT_ASSET,
        undefined,
        GRAPHQL_TIMEOUT_MS,
      );
      value = parseFullnodeBalance(raw);
      if (value === null) {
        fullnodeError = new Error('Invalid fullnode balance response');
      }
    } catch (error: unknown) {
      fullnodeError = error;
    }
    if (value === null) {
      try {
        const raw = await postGraphql(balanceQuery(owner));
        value = parseBalance(raw);
        source = SOURCE;
      } catch (error: unknown) {
        return { status: 'error', reason: reasonForIndexerError(error) };
      }
    }
    if (value === null) {
      return {
        status: 'error',
        reason: fullnodeError !== null
          ? toAdapterError(fullnodeError).reason
          : 'Invalid response: expected a fungible-asset balance',
      };
    }
    const now = Date.now();
    return {
      status: 'ok',
      data: {
        chain: 'aptos',
        address,
        networkId: NETWORK_ID,
        valueBaseUnits: value,
        decimals: APT_DECIMALS,
        source,
        fetchedAt: now,
      },
      source,
      fetchedAt: now,
    };
  };

  const getHistory = async (
    address: string,
    limit = 25,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const owner = normaliseAptosAddress(address);
    if (owner === null) {
      return { status: 'error', reason: 'Invalid Aptos address' };
    }
    const clamped = Math.max(
      1,
      Math.min(MAX_HISTORY_LIMIT, Math.trunc(limit)),
    );
    let raw: unknown;
    try {
      raw = await postGraphql(historyQuery(owner, clamped));
    } catch (error: unknown) {
      return { status: 'error', reason: reasonForIndexerError(error) };
    }
    const txs = parseActivities(raw);
    if (txs === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a fungible-asset activity list',
      };
    }
    return { status: 'ok', data: txs, source: SOURCE, fetchedAt: Date.now() };
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> =>
    unavailableResult('Fee-quote is not connected for Aptos yet.');

  const getTxInputs = async (
    _address: string,
  ): Promise<AdapterResult<TxInput>> =>
    unavailableResult('Transaction inputs are not connected for Aptos yet.');

  const broadcast = createDisabledBroadcast();

  return {
    chain: 'aptos',
    networkId: NETWORK_ID,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast,
  };
}
