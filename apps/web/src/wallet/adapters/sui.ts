/**
 * Sui adapter (enable-all Batch 2 item 4, 2026-12-13).
 *
 * Native SUI history + balance via the public Sui GraphQL endpoint
 * (https://graphql.mainnet.sui.io/graphql, keyless, CORS *). History
 * reads `address.transactions(last: N)` with each transaction's
 * effects balanceChanges: a positive SUI change for the watched
 * address is an incoming transfer (the payment-confirmation proof),
 * a negative change is outgoing (amount includes gas, as on every
 * chain where the sender pays the fee). Rows are finalised effects,
 * so SUCCESS reports `confirmed` and FAILURE reports `failed`.
 *
 * Probe evidence (2026-12-13, live mainnet, hard-stone): the
 * endpoint answers keyless with `access-control-allow-origin: *`;
 * `transactions(last: 3)` returns the newest transactions with
 * digest, sender, effects timestamp/status and signed SUI
 * balanceChanges (real rows, e.g. -98900099 for a sender); the
 * balances query returns totalBalance per coin type; a 20-request
 * burst answered 20/20 HTTP 200. The older blocker note ("public
 * GraphQL is rate-limited") was re-probed rather than assumed:
 * small limits (at most 25 rows, one attempt per call — the
 * payer-page poll is the retry loop) keep the watch well inside
 * the observed behaviour, and a 429 returns an error result with a
 * retryable reason, never an empty history.
 *
 * Scope: native SUI only. No Sui tokens are registered in this
 * repo, so the only Sui payment option is native SUI
 * (payment-chains.ts: native-only) and getHistory reads SUI
 * balance changes only. Fee-quote and tx inputs are not built —
 * they report unavailable, never faked. Broadcast stays disabled.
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

const NETWORK_ID = 'sui:mainnet';
const GRAPHQL_URL = 'https://graphql.mainnet.sui.io/graphql';
const SUI_COIN_TYPE_SUFFIX = '::sui::SUI';
const SUI_DECIMALS = 9;
const SOURCE = 'sui-graphql';
const GRAPHQL_TIMEOUT_MS = 10_000;
const MAX_HISTORY_LIMIT = 25;

const RATE_LIMIT_REASON = 'Sui GraphQL rate limit reached — try again shortly.';

export interface SuiAdapterOverrides {
  graphqlUrl?: string;
  transport?: FetchTransport;
}

/**
 * Normalise a Sui address to lowercase 0x + 64 hex. Accepts the
 * short form and expands it; rejects non-hex, over-long or empty
 * input.
 */
export function normaliseSuiAddress(address: string): string | null {
  const trimmed = address.trim().toLowerCase();
  if (!trimmed.startsWith('0x')) return null;
  const hex = trimmed.slice(2);
  if (hex.length === 0 || hex.length > 64 || !/^[0-9a-f]+$/.test(hex)) {
    return null;
  }
  return '0x' + hex.padStart(64, '0');
}

function historyQuery(): string {
  return `query ($address: SuiAddress!, $last: Int!) {
    address(address: $address) {
      transactions(last: $last) {
        nodes {
          digest
          sender { address }
          effects {
            timestamp
            status
            balanceChanges {
              nodes { amount owner { address } coinType { repr } }
            }
          }
        }
      }
    }
  }`;
}

function balanceQuery(): string {
  return `query ($address: SuiAddress!) {
    address(address: $address) {
      balances { nodes { coinType { repr } totalBalance } }
    }
  }`;
}

function reasonForError(error: unknown): string {
  const message = error instanceof Error ? error.message : String(error);
  if (/429/.test(message)) return RATE_LIMIT_REASON;
  return toAdapterError(error).reason;
}

function parseSignedAmount(value: unknown): bigint | null {
  // Iter41: 1,000-digit bound (plus sign), as in tryBigInt.
  if (
    typeof value !== 'string' ||
    value.length > 1_001 ||
    !/^-?\d+$/.test(value)
  ) {
    return null;
  }
  try {
    return BigInt(value);
  } catch {
    return null;
  }
}

/**
 * Map one GraphQL transaction node to an AdapterTx for `owner`.
 * Returns null when the transaction carries no SUI balance change
 * for the owner (a contract call that moved no SUI is not a native
 * transfer row) — a direction and amount are never guessed. The
 * counterparty is the other SUI balance-change owner when exactly
 * one exists, else the sender for incoming rows, else null.
 */
export function suiTxToAdapterTx(node: unknown, owner: string): AdapterTx | null {
  if (!isRecord(node)) return null;
  const digest = node['digest'];
  if (typeof digest !== 'string' || digest === '') return null;
  const effects = isRecord(node['effects']) ? node['effects'] : null;
  if (effects === null) return null;
  const changes = isRecord(effects['balanceChanges'])
    ? effects['balanceChanges']['nodes']
    : null;
  if (!Array.isArray(changes)) return null;

  let ownChange: bigint | null = null;
  const others: string[] = [];
  for (const change of changes as unknown[]) {
    if (!isRecord(change)) continue;
    const coinType = isRecord(change['coinType'])
      ? change['coinType']['repr']
      : null;
    if (typeof coinType !== 'string' || !coinType.endsWith(SUI_COIN_TYPE_SUFFIX)) {
      continue;
    }
    const changeOwner = isRecord(change['owner'])
      ? change['owner']['address']
      : null;
    if (typeof changeOwner !== 'string') continue;
    const amount = parseSignedAmount(change['amount']);
    if (amount === null) continue;
    if (normaliseSuiAddress(changeOwner) === owner) {
      ownChange = (ownChange ?? 0n) + amount;
    } else {
      others.push(changeOwner);
    }
  }
  if (ownChange === null || ownChange === 0n) return null;

  const sender =
    isRecord(node['sender']) && typeof node['sender']['address'] === 'string'
      ? (node['sender']['address'] as string)
      : null;
  const direction = ownChange > 0n ? 'in' : 'out';
  const statusRaw = effects['status'];
  const timestampRaw = effects['timestamp'];
  const timestamp =
    typeof timestampRaw === 'string' && Number.isFinite(Date.parse(timestampRaw))
      ? Date.parse(timestampRaw)
      : null;
  return {
    hash: digest,
    chain: 'sui',
    networkId: NETWORK_ID,
    direction,
    amountBaseUnits: (ownChange > 0n ? ownChange : -ownChange).toString(),
    counterparty:
      others.length === 1
        ? (others[0] as string)
        : direction === 'in'
          ? sender
          : null,
    timestamp,
    status: statusRaw === 'FAILURE' ? 'failed' : 'confirmed',
    explorerUrl: `https://suiscan.xyz/mainnet/tx/${encodeURIComponent(digest)}`,
  };
}

function parseHistory(raw: unknown, owner: string): AdapterTx[] | null {
  if (!isRecord(raw) || !isRecord(raw['data'])) return null;
  const address = raw['data']['address'];
  if (address === null) return [];
  if (!isRecord(address)) return null;
  const transactions = address['transactions'];
  if (!isRecord(transactions) || !Array.isArray(transactions['nodes'])) {
    return null;
  }
  const txs: AdapterTx[] = [];
  for (const node of transactions['nodes'] as unknown[]) {
    const tx = suiTxToAdapterTx(node, owner);
    if (tx !== null) txs.push(tx);
  }
  // GraphQL `last:` returns ascending order; history is newest first.
  txs.reverse();
  return txs;
}

function parseBalance(raw: unknown): string | null {
  if (!isRecord(raw) || !isRecord(raw['data'])) return null;
  const address = raw['data']['address'];
  if (address === null) return '0';
  if (!isRecord(address)) return null;
  const balances = address['balances'];
  if (!isRecord(balances) || !Array.isArray(balances['nodes'])) return null;
  for (const node of balances['nodes'] as unknown[]) {
    if (!isRecord(node)) continue;
    const coinType = isRecord(node['coinType']) ? node['coinType']['repr'] : null;
    if (typeof coinType === 'string' && coinType.endsWith(SUI_COIN_TYPE_SUFFIX)) {
      const total = node['totalBalance'];
      return typeof total === 'string' && /^\d+$/.test(total) ? total : null;
    }
  }
  return '0';
}

/**
 * Builds the Sui ChainAdapter: native SUI balance + history via the
 * public GraphQL endpoint. Overrides inject a different URL or
 * transport (tests). Receive and history only: fee-quote and tx
 * inputs report unavailable and broadcast stays disabled.
 */
export function createSuiAdapter(
  overrides: SuiAdapterOverrides = {},
): ChainAdapter {
  const graphqlUrl = overrides.graphqlUrl ?? GRAPHQL_URL;
  const transport = overrides.transport ?? httpFetchTransport;

  const postGraphql = async (
    query: string,
    variables: Record<string, unknown>,
  ): Promise<unknown> => {
    const raw = await transport.request(
      graphqlUrl,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ query, variables }),
      },
      GRAPHQL_TIMEOUT_MS,
    );
    if (isRecord(raw) && Array.isArray(raw['errors']) && raw['errors'].length > 0) {
      const first = raw['errors'][0];
      const message =
        isRecord(first) && typeof first['message'] === 'string'
          ? first['message']
          : 'Sui GraphQL query failed';
      throw new Error(message);
    }
    return raw;
  };

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const owner = normaliseSuiAddress(address);
    if (owner === null) {
      return { status: 'error', reason: 'Invalid Sui address' };
    }
    let raw: unknown;
    try {
      raw = await postGraphql(balanceQuery(), { address: owner });
    } catch (error: unknown) {
      return { status: 'error', reason: reasonForError(error) };
    }
    const value = parseBalance(raw);
    if (value === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a SUI balance',
      };
    }
    const now = Date.now();
    return {
      status: 'ok',
      data: {
        chain: 'sui',
        address,
        networkId: NETWORK_ID,
        valueBaseUnits: value,
        decimals: SUI_DECIMALS,
        source: SOURCE,
        fetchedAt: now,
      },
      source: SOURCE,
      fetchedAt: now,
    };
  };

  const getHistory = async (
    address: string,
    limit = 25,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const owner = normaliseSuiAddress(address);
    if (owner === null) {
      return { status: 'error', reason: 'Invalid Sui address' };
    }
    const clamped = Math.max(1, Math.min(MAX_HISTORY_LIMIT, Math.trunc(limit)));
    let raw: unknown;
    try {
      raw = await postGraphql(historyQuery(), { address: owner, last: clamped });
    } catch (error: unknown) {
      return { status: 'error', reason: reasonForError(error) };
    }
    const txs = parseHistory(raw, owner);
    if (txs === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a Sui transaction list',
      };
    }
    return { status: 'ok', data: txs, source: SOURCE, fetchedAt: Date.now() };
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> =>
    unavailableResult('Fee-quote is not connected for Sui yet.');

  const getTxInputs = async (
    _address: string,
  ): Promise<AdapterResult<TxInput>> =>
    unavailableResult('Transaction inputs are not connected for Sui yet.');

  const broadcast = createDisabledBroadcast();

  return {
    chain: 'sui',
    networkId: NETWORK_ID,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast,
  };
}
