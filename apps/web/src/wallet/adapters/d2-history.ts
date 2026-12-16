/**
 * D2 history shells for the chains whose history is blocked
 * (optional-four Item 1, 2026-12-12, hands-on Muse, 0 external-model
 * calls). OPTIONAL and config-gated OFF: this module is not imported
 * by the app, the adapter registry or any screen, so nothing here is
 * shown in the live preview. Update 2026-12-13 (enable-all Batch 2
 * item 4): Sui graduated — live history + balance via the public
 * GraphQL endpoint in sui.ts, payable count 31 — so the Sui shell
 * below is superseded reference only. Update 2026-12-13
 * (blockers+reverify Batch 2): Arc graduated too — history via
 * explorer.testnet.arc.io Blockscout v2 in the EVM adapter; Arc is
 * testnet, so it stays non-payable. Five chains remain blocked (Provenance graduated in Batch 3).
 * This module exists so a builder who obtains the keys, licences or
 * proxy named per chain below can wire history without redesigning
 * the request shapes or parsers. See the guide optional section
 * (docs/CREATE-THIS-SPEC.md section 33.3) for cost, needs and risks.
 *
 * Gate: every read refuses unless BOTH the master flag
 * `VITE_BAWA_D2_HISTORY=1` and the chain's own key/endpoint env are
 * set. Empty env (the shipped default) is an honest `unavailable`
 * "not set up yet" result, the same voice as a Buy row with no key
 * (buy-providers.ts) and the NodeReal BSC source (nodereal.ts).
 * No key is ever invented, logged or printed.
 *
 * Per-chain blockers, stated plainly:
 * - Robinhood Chain (4663): the Etherscan V2 history API covers
 *   it only on a paid tier. A free key does not work; this shell
 *   cannot work until a paid plan is bought.
 * - Arc (5042): GRADUATED 2026-12-13. explorer.testnet.arc.io
 *   Blockscout v2 answers per-address history with CORS *,
 *   probed live; the EVM adapter reads it. The shell below is
 *   kept as reference and must not be wired.
 * - Plasma (9745) and Stable (988): Etherscan V2 needs an API key
 *   and a licence that permits this use. Key alone is not permission.
 * - Pharos (1672): no public history endpoint with browser CORS was
 *   found. Even with a key there is nothing for a static page to
 *   call; a CORS-capable indexer or a proxy is required first.
 * - Sui: GRADUATED 2026-12-13. The rate-limit blocker was re-probed
 *   rather than assumed: keyless GraphQL answered real history and
 *   balances with CORS *, 20/20 in a burst. Live adapter: sui.ts.
 *   The shell below is kept as reference and must not be wired.
 * - Provenance: GRADUATED 2026-12-13 (Batch 3). The chain's own
 *   LCD sends no CORS header, but the public Polkachu LCD answers
 *   balance + per-address tx search with CORS *, probed live; the
 *   Provenance adapter (provenance.ts) reads it. The shell below
 *   is kept as reference and must not be wired.
 * - Hyperliquid: the info API returns an exchange ledger (fills and
 *   ledger updates), not chain history. Rows parsed here are ledger
 *   entries and must never be presented as on-chain transfers or
 *   used to confirm a payment page.
 */
import type { ChainId } from '../../engine/boundary';
import { isRecord } from '../guards';
import {
  httpFetchTransport,
  toAdapterError,
  type AdapterResult,
  type AdapterTx,
  type FetchTransport,
} from './types';

/** Master opt-in flag. Anything other than exactly '1' is OFF. */
export const D2_HISTORY_FLAG_ENV = 'VITE_BAWA_D2_HISTORY';
/** Etherscan V2 key for the EVM D2 chains (paid tier / licence per chain). */
export const D2_ETHERSCAN_KEY_ENV = 'VITE_ETHERSCAN_API_KEY';
/** Keyed Sui GraphQL endpoint (the public one is rate-limited). */
export const D2_SUI_ENDPOINT_ENV = 'VITE_SUI_GRAPHQL_ENDPOINT';
/** CORS proxy base for chains a static page cannot call directly. */
export const D2_PROXY_ENV = 'VITE_D2_HISTORY_PROXY';

export type D2ChainId =
  | 'robinhood'
  | 'arc'
  | 'plasma'
  | 'stable'
  | 'pharos'
  | 'sui'
  | 'provenance'
  | 'hyperliquid';

export interface D2ChainShell {
  chain: D2ChainId;
  displayName: string;
  networkId: string;
  /** EVM chain id for Etherscan V2 `chainid`, else null. */
  evmChainId: number | null;
  source: 'etherscan-v2' | 'sui-graphql' | 'cosmos-lcd' | 'hyperliquid-info';
  /** The exact blocker today, in plain words. */
  blocker: string;
  /** True only when a key/endpoint alone could make this work in a browser. */
  worksWithKeyOnly: boolean;
  /** Env vars that must be set (with the master flag) to attempt a read. */
  requiredEnv: readonly string[];
}

export const D2_CHAIN_SHELLS: readonly D2ChainShell[] = [
  {
    chain: 'robinhood',
    displayName: 'Robinhood Chain',
    networkId: 'eip155:4663',
    evmChainId: 4663,
    source: 'etherscan-v2',
    blocker: 'Etherscan V2 covers Robinhood Chain only on a paid tier; a free key is refused.',
    worksWithKeyOnly: false,
    requiredEnv: [D2_ETHERSCAN_KEY_ENV],
  },
  {
    chain: 'arc',
    displayName: 'Arc',
    networkId: 'eip155:5042',
    evmChainId: 5042,
    source: 'etherscan-v2',
    blocker: 'Graduated 2026-12-13: history is live via explorer.testnet.arc.io Blockscout v2 in the EVM adapter; this shell is superseded reference only.',
    worksWithKeyOnly: false,
    requiredEnv: [D2_ETHERSCAN_KEY_ENV],
  },
  {
    chain: 'plasma',
    displayName: 'Plasma',
    networkId: 'eip155:9745',
    evmChainId: 9745,
    source: 'etherscan-v2',
    blocker: 'Etherscan V2 needs an API key and a licence permitting this use; neither is in place.',
    worksWithKeyOnly: true,
    requiredEnv: [D2_ETHERSCAN_KEY_ENV],
  },
  {
    chain: 'stable',
    displayName: 'Stable',
    networkId: 'eip155:988',
    evmChainId: 988,
    source: 'etherscan-v2',
    blocker: 'Etherscan V2 needs an API key and a licence permitting this use; neither is in place.',
    worksWithKeyOnly: true,
    requiredEnv: [D2_ETHERSCAN_KEY_ENV],
  },
  {
    chain: 'pharos',
    displayName: 'Pharos',
    networkId: 'eip155:1672',
    evmChainId: 1672,
    source: 'etherscan-v2',
    blocker: 'No public Pharos history endpoint with browser CORS was found; a key alone cannot fix that — an indexer or proxy must exist first.',
    worksWithKeyOnly: false,
    requiredEnv: [D2_PROXY_ENV],
  },
  {
    chain: 'sui',
    displayName: 'Sui',
    networkId: 'sui:mainnet',
    evmChainId: null,
    source: 'sui-graphql',
    blocker: 'The public Sui GraphQL endpoint is rate-limited; payer polling would throttle, so Sui stays non-payable until a keyed endpoint is live-verified.',
    worksWithKeyOnly: true,
    requiredEnv: [D2_SUI_ENDPOINT_ENV],
  },
  {
    chain: 'provenance',
    displayName: 'Provenance',
    networkId: 'cosmos:pio-mainnet-1',
    evmChainId: null,
    source: 'cosmos-lcd',
    blocker: 'Graduated 2026-12-13: balance + history are live via the Polkachu LCD (CORS *) in provenance.ts; this shell is superseded reference only.',
    worksWithKeyOnly: false,
    requiredEnv: [D2_PROXY_ENV],
  },
  {
    chain: 'hyperliquid',
    displayName: 'Hyperliquid',
    networkId: 'hyperliquid:mainnet',
    evmChainId: null,
    source: 'hyperliquid-info',
    blocker: 'The Hyperliquid info API is an exchange ledger, not chain history; its rows must never confirm a payment or be shown as on-chain transfers.',
    worksWithKeyOnly: false,
    requiredEnv: [D2_PROXY_ENV],
  },
];

export function d2ShellFor(chain: ChainId): D2ChainShell | null {
  return D2_CHAIN_SHELLS.find((shell) => shell.chain === chain) ?? null;
}

/** Build-time env reader — the buy-provider pattern: trimmed, empty = unset. */
function readEnv(name: string): string | null {
  const value = (import.meta.env as Record<string, unknown>)[name];
  if (typeof value !== 'string') return null;
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}

/** True only when the master flag is exactly '1'. Default OFF. */
export function d2HistoryFlagOn(): boolean {
  return readEnv(D2_HISTORY_FLAG_ENV) === '1';
}

/**
 * Why a chain's shell cannot read right now, or null when the gate
 * and its required env are all set. The shipped build always returns
 * a reason here — that is the honest not-configured state.
 */
export function d2NotConfiguredReason(chain: D2ChainId): string | null {
  const shell = d2ShellFor(chain);
  if (shell === null) return 'Unknown D2 chain.';
  if (!d2HistoryFlagOn()) {
    return `${shell.displayName} history is an optional extra and is switched off — set ${D2_HISTORY_FLAG_ENV}=1 only with the keys, licence or proxy its guide entry names. ${shell.blocker}`;
  }
  const missing = shell.requiredEnv.filter((name) => readEnv(name) === null);
  if (missing.length > 0) {
    return `${shell.displayName} history is not set up yet — set ${missing.join(', ')} to enable it. ${shell.blocker}`;
  }
  return null;
}

/** True when a read may be attempted. Never true in the shipped build. */
export function d2HistoryEnabled(chain: D2ChainId): boolean {
  return d2NotConfiguredReason(chain) === null;
}

// ---------------------------------------------------------------------------
// Request shaping (pure; pinned by tests with fixtures, no network).
// ---------------------------------------------------------------------------

/** Etherscan V2 txlist URL for one EVM D2 chain. */
export function buildEtherscanTxlistUrl(
  shell: D2ChainShell,
  address: string,
  apiKey: string,
  limit: number,
): string {
  if (shell.evmChainId === null) throw new Error('Not an EVM D2 chain.');
  const url = new URL('https://api.etherscan.io/v2/api');
  url.searchParams.set('chainid', String(shell.evmChainId));
  url.searchParams.set('module', 'account');
  url.searchParams.set('action', 'txlist');
  url.searchParams.set('address', address);
  url.searchParams.set('page', '1');
  url.searchParams.set('offset', String(Math.max(1, Math.min(limit, 100))));
  url.searchParams.set('sort', 'desc');
  url.searchParams.set('apikey', apiKey);
  return url.toString();
}

/** Sui GraphQL request body: transactions touching one address. */
export function buildSuiHistoryBody(address: string, limit: number): Record<string, unknown> {
  return {
    query:
      'query ($address: SuiAddress!, $first: Int!) { address(address: $address) { transactions(first: $first) { nodes { digest sender { address } effects { timestamp status } } } } }',
    variables: { address, first: Math.max(1, Math.min(limit, 50)) },
  };
}

/** Provenance LCD transaction-search path (proxy base is prepended by the caller). */
export function buildProvenanceTxSearchPath(address: string, limit: number): string {
  const params = new URLSearchParams({
    query: `message.sender='${address}'`,
    order_by: 'ORDER_BY_DESC',
    'pagination.limit': String(Math.max(1, Math.min(limit, 100))),
  });
  return `/cosmos/tx/v1beta1/txs?${params.toString()}`;
}

/** Hyperliquid info request body for ledger fills (NOT chain history). */
export function buildHyperliquidFillsBody(address: string): Record<string, unknown> {
  return { type: 'userFills', user: address };
}

// ---------------------------------------------------------------------------
// Parsers (strict: a malformed page fails whole, never drops a row
// silently — a dropped row could hide a payment).
// ---------------------------------------------------------------------------

function isDigitString(value: unknown): value is string {
  // Iter43: 1,000-digit bound, as in tryBigInt.
  return typeof value === 'string' && value.length <= 1_000 && /^[0-9]+$/.test(value);
}

// Iter43: provider pages refused beyond 10,000 rows, and
// timestamps must be positive and near now — pre-epoch or
// far-future times sort first for ever.
const HISTORY_PAGE_MAX = 10_000;

function historyTimestampMs(value: unknown): number | null {
  if (typeof value !== 'string') return null;
  const ms = Date.parse(value);
  return Number.isFinite(ms) && ms > 0 && ms <= Date.now() + 86_400_000
    ? ms
    : null;
}

function historySecondsMs(value: string): number | null {
  if (value.length > 15) return null;
  const ms = Number(value) * 1000;
  return ms > 0 && ms <= Date.now() + 86_400_000 ? ms : null;
}

function directionOf(from: string, to: string, address: string): 'in' | 'out' | 'self' {
  const a = address.toLowerCase();
  const f = from.toLowerCase() === a;
  const t = to.toLowerCase() === a;
  if (f && t) return 'self';
  return t ? 'in' : 'out';
}

/** Parse an Etherscan V2 txlist body. Null when malformed or refused. */
export function parseEtherscanTxlist(
  body: unknown,
  shell: D2ChainShell,
  address: string,
): AdapterTx[] | null {
  if (!isRecord(body) || !Array.isArray(body.result)) return null;
  if (body.result.length > HISTORY_PAGE_MAX) return null;
  const txs: AdapterTx[] = [];
  for (const entry of body.result) {
    if (!isRecord(entry)) return null;
    const { hash, from, to, value, timeStamp, isError } = entry;
    if (
      typeof hash !== 'string' || hash === '' ||
      typeof from !== 'string' || typeof to !== 'string' ||
      !isDigitString(value) || !isDigitString(timeStamp)
    ) return null;
    const direction = directionOf(from, to, address);
    txs.push({
      hash,
      chain: shell.chain,
      networkId: shell.networkId,
      direction,
      amountBaseUnits: value,
      counterparty: direction === 'self' ? null : direction === 'in' ? from : to,
      timestamp: historySecondsMs(timeStamp),
      status: isError === '1' ? 'failed' : 'confirmed',
      explorerUrl: null,
    });
  }
  return txs;
}

/** Parse a Sui GraphQL transactions body. Amounts are not in this
 * shape, so amountBaseUnits is '0' and the row must not be used for
 * payment confirmation until a balance-change leg is added. */
export function parseSuiHistory(body: unknown, address: string): AdapterTx[] | null {
  if (!isRecord(body) || !isRecord(body.data) || !isRecord(body.data.address)) return null;
  const transactions = body.data.address.transactions;
  if (!isRecord(transactions) || !Array.isArray(transactions.nodes)) return null;
  if (transactions.nodes.length > HISTORY_PAGE_MAX) return null;
  const txs: AdapterTx[] = [];
  for (const node of transactions.nodes) {
    if (!isRecord(node) || typeof node.digest !== 'string' || node.digest === '') return null;
    const sender = isRecord(node.sender) && typeof node.sender.address === 'string'
      ? node.sender.address : null;
    const effects = isRecord(node.effects) ? node.effects : null;
    const ts = effects ? historyTimestampMs(effects.timestamp) : null;
    const statusRaw = effects && typeof effects.status === 'string' ? effects.status : '';
    txs.push({
      hash: node.digest,
      chain: 'sui',
      networkId: 'sui:mainnet',
      direction: sender !== null && sender.toLowerCase() === address.toLowerCase() ? 'out' : 'in',
      amountBaseUnits: '0',
      counterparty: sender,
      timestamp: ts,
      status: /fail/i.test(statusRaw) ? 'failed' : 'confirmed',
      explorerUrl: null,
    });
  }
  return txs;
}

/** Parse a Provenance LCD tx-search body (hash + time + code only;
 * amounts need a message-level leg before any payment use). */
export function parseProvenanceHistory(body: unknown): AdapterTx[] | null {
  if (!isRecord(body) || !Array.isArray(body.tx_responses)) return null;
  if (body.tx_responses.length > HISTORY_PAGE_MAX) return null;
  const txs: AdapterTx[] = [];
  for (const entry of body.tx_responses) {
    if (!isRecord(entry) || typeof entry.txhash !== 'string' || entry.txhash === '') return null;
    const ts = historyTimestampMs(entry.timestamp);
    txs.push({
      hash: entry.txhash,
      chain: 'provenance',
      networkId: 'cosmos:pio-mainnet-1',
      direction: 'out',
      amountBaseUnits: '0',
      counterparty: null,
      timestamp: ts,
      status: entry.code === 0 || entry.code === '0' ? 'confirmed' : 'failed',
      explorerUrl: null,
    });
  }
  return txs;
}

/** Parse Hyperliquid userFills. These are exchange-ledger rows, not
 * chain transfers; hash carries the ledger tid and amount stays '0'
 * so no caller can mistake a fill for a received payment. */
export function parseHyperliquidFills(body: unknown): AdapterTx[] | null {
  if (!Array.isArray(body) || body.length > HISTORY_PAGE_MAX) return null;
  const txs: AdapterTx[] = [];
  for (const entry of body) {
    if (!isRecord(entry)) return null;
    const tid = entry.tid;
    if (
      !(typeof tid === 'number' && Number.isSafeInteger(tid)) &&
      !(typeof tid === 'string' && tid !== '' && tid.length <= 64)
    ) return null;
    const time =
      typeof entry.time === 'number' &&
      Number.isFinite(entry.time) &&
      entry.time > 0 &&
      entry.time <= Date.now() + 86_400_000
        ? entry.time
        : null;
    txs.push({
      hash: `hyperliquid-ledger-${String(tid)}`,
      chain: 'hyperliquid',
      networkId: 'hyperliquid:mainnet',
      direction: entry.side === 'B' ? 'in' : 'out',
      amountBaseUnits: '0',
      counterparty: null,
      timestamp: time,
      status: 'confirmed',
      explorerUrl: null,
    });
  }
  return txs;
}

// ---------------------------------------------------------------------------
// Gated read. Refuses while OFF; never called by the shipped app.
// ---------------------------------------------------------------------------

export async function fetchD2History(
  chain: D2ChainId,
  address: string,
  limit = 25,
  transport: FetchTransport = httpFetchTransport,
): Promise<AdapterResult<AdapterTx[]>> {
  const shell = d2ShellFor(chain);
  if (shell === null) return { status: 'unavailable', reason: 'Unknown D2 chain.' };
  const reason = d2NotConfiguredReason(chain);
  if (reason !== null) return { status: 'unavailable', reason };
  try {
    let txs: AdapterTx[] | null;
    if (shell.source === 'etherscan-v2' && shell.chain !== 'pharos') {
      const key = readEnv(D2_ETHERSCAN_KEY_ENV) ?? '';
      const body = await transport.request(buildEtherscanTxlistUrl(shell, address, key, limit));
      txs = parseEtherscanTxlist(body, shell, address);
    } else if (shell.source === 'sui-graphql') {
      const endpoint = readEnv(D2_SUI_ENDPOINT_ENV) ?? '';
      const body = await transport.request(endpoint, {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(buildSuiHistoryBody(address, limit)),
      });
      txs = parseSuiHistory(body, address);
    } else {
      const proxy = (readEnv(D2_PROXY_ENV) ?? '').replace(/\/$/, '');
      if (shell.chain === 'provenance') {
        const body = await transport.request(proxy + buildProvenanceTxSearchPath(address, limit));
        txs = parseProvenanceHistory(body);
      } else if (shell.chain === 'hyperliquid') {
        const body = await transport.request(proxy + '/info', {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify(buildHyperliquidFillsBody(address)),
        });
        txs = parseHyperliquidFills(body);
      } else {
        // Pharos via proxy: the proxy is expected to expose the same
        // Etherscan-shaped txlist; until one exists this stays a shell.
        const url = new URL(proxy + '/v2/api');
        url.searchParams.set('chainid', String(shell.evmChainId));
        url.searchParams.set('module', 'account');
        url.searchParams.set('action', 'txlist');
        url.searchParams.set('address', address);
        url.searchParams.set('sort', 'desc');
        const body = await transport.request(url.toString());
        txs = parseEtherscanTxlist(body, shell, address);
      }
    }
    if (txs === null) {
      return { status: 'error', reason: `${shell.displayName} history source returned an unreadable page.` };
    }
    return { status: 'ok', data: txs, source: `d2-${shell.source}`, fetchedAt: Date.now() };
  } catch (error) {
    return toAdapterError(error);
  }
}
