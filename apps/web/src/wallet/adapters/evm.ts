/**
 * Generalised EVM adapter (token discovery).
 *
 * One factory for the 65 EVM chains that share the eth.ts pattern:
 * a viem public client on the chain's pinned RPC, chain-id checked on
 * every call, native balance via getBalance, nonce tx inputs, and a
 * 21000-gas native-transfer fee estimate. History reads the
 * Etherscan-compatible txlist API whenever a history endpoint is
 * configured — Ethereum via Routescan (partials fix, 2026-11-28:
 * Blockscout v1 429s on the shared egress IP, and its tokentx +
 * contract filter hangs; Blockscout v2 REST is the fallback when
 * the primary errors), Optimism, Scroll, Celo and Aurora via
 * Blockscout instances, Avalanche and Mantle via Routescan (Lane B,
 * 2026-11-23), Linea via Etherscan's V2 API keyless (Fix-All Lane A,
 * 2026-11-24: api.etherscan.io/v2/api?chainid=59144 answers real
 * transactions with no key, rate-limited to 1 req/5s — the base URL
 * carries the chainid query, so the txlist params join with '&');
 * the other EVM chains report history unavailable — never faked.
 * The nine explorer-only chains in V2_PRIMARY_HISTORY_CHAINS read
 * history from their explorers' Blockscout v2 API as the primary
 * source (Lane 1A, 2026-12-01) — still never faked.
 * Broadcast is implemented for EVM chains via broadcastSigned (live
 * since 2026-11-29, first live mainnet send OP Mainnet); disabled on
 * non-EVM chains. (Corrected 2026-12-02, fix-audit-3 C-M50.)
 */
import {
  createPublicClient,
  defineChain,
  encodeFunctionData,
  getAddress,
  http,
  isAddress,
  type PublicClient,
} from 'viem';
import { estimateL1Fee } from 'viem/op-stack';
import { isRecord } from '../guards';
import { isUnknownBroadcastOutcome } from '../broadcast-outcome';
import type { ChainId } from '../../engine/boundary';
import {
  assertNetworkId,
  endpointHost,
  httpFetchTransport,
  resolveEndpoints,
  toAdapterError,
  type AdapterBalance,
  type AdapterResult,
  type AdapterTx,
  type BroadcastResult,
  type CallGasEstimate,
  type ChainAdapter,
  type EndpointList,
  type FeeEstimate,
  type FeeTierData,
  type FetchTransport,
  type HistoryPage,
  type TxInput,
} from './types';
import { withRetry } from '../retry';
import {
  ANKR_NOT_CONFIGURED_REASON,
  ankrBlockchainAlias,
  fetchAnkrHistory,
  fetchAnkrHistoryPage,
  fetchAnkrTokenHistory,
  fetchAnkrTokenHistoryPage,
} from './ankr';
import {
  NODEREAL_NOT_CONFIGURED_REASON,
  fetchNodeRealHistory,
  fetchNodeRealHistoryPage,
  fetchNodeRealTokenHistory,
  fetchNodeRealTokenHistoryPage,
} from './nodereal';
import {
  QUORUM_BALANCE_THRESHOLD_WEI,
  quorumRead,
} from '../rpc-quorum';

// Devnet extension (2026-12-08): the reason a chain's history is
// unavailable because no history source exists for it — the keyless
// "not connected" reason (balance-only chains), or the keyed BSC /
// Base setup reasons when no key is configured. A chain reporting
// one of these was never going to load history: it is not a failure
// and must not be named as "temporarily unreachable" (the
// transaction-history screen excludes these reasons in devnet mode,
// where the new devnet chains report them by design). Deliberately
// not a status — the adapter already returns `unavailable` with the
// human reason; this predicate only recognises that reason.
export function isHistoryNotConnectedReason(
  reason: string | undefined,
): boolean {
  if (reason === undefined) return false;
  if (
    reason === NODEREAL_NOT_CONFIGURED_REASON ||
    reason === ANKR_NOT_CONFIGURED_REASON
  ) {
    return true;
  }
  return (
    reason.startsWith('History is not connected for ') &&
    reason.includes('no keyless indexer covers this chain')
  );
}

// OP-stack L2s (2026-11-29): on these chains the L2 gas price is
// only part of the fee — the L1 data fee is charged on top, via the
// GasPriceOracle predeploy at 0x4200...000F (viem's op-stack
// estimateL1Fee reads its getL1Fee). Every chain below answered
// getL1Fee live on 2026-11-29 with a real value for a native
// transfer (OP 6.0e8 wei, Base 4.3e8, opBNB 5.5e9, Zora 7.3e9, Mode
// 7.4e9, Soneium 1.0e9, Boba 3.7e10, Ink 4.9e8, World Chain 8.3e8,
// Unichain 3.4e8, Manta 1.9e9 wei — on Boba the L1 fee is 174% of
// the L2 fee, on OP 2.8%). A chain joins this list only with a live
// probe: chains NOT listed either have no L1 data fee (Ethereum,
// Polygon, BSC, Avalanche...) or bake it into the gas price
// (zkSync, Linea, Scroll, Mantle...). Fraxtal (252), Hemi (43111)
// and BOB (60808) joined 2026-12-01 (Phase 4, 3A F1): live RPC +
// receipt probes show a real L1 fee on all three (Fraxtal up to
// 290x the L2 fee on the native template), so fee previews and the
// Max guard must reserve it. Arbitrum was probed live too
// (NodeInterface precompile): its L1 component is ~1.3e8 wei, 0.03%
// of its L2 fee — negligible, so no separate estimate there.
const OP_STACK_CHAIN_IDS: ReadonlySet<number> = new Set([
  10, 8453, 204, 7777777, 34443, 1868, 288, 57073, 480, 130, 169,
  252, 43111, 60808,
]);

/**
 * True when the EVM chain id is an OP-stack chain whose sends carry
 * a separate L1 data fee on top of the L2 gas price (see
 * OP_STACK_CHAIN_IDS). Exported for the send screen's Max guard: on
 * the flat-quote path the L1 fee is unknown, so Max stays disabled
 * there instead of guessing a reserve.
 */
export function isOpStackChainId(evmChainId: number): boolean {
  return OP_STACK_CHAIN_IDS.has(evmChainId);
}

/** GasPriceOracle predeploy, the same address on every OP-stack chain. */
const GAS_PRICE_ORACLE_ADDRESS =
  '0x420000000000000000000000000000000000000F' as const;

/**
 * Representative 20-byte address for the L1-fee template
 * transactions below. Only its length feeds the oracle (getL1Fee
 * prices the serialised bytes); the address itself is never sent
 * anywhere, and no real recipient or amount is known yet at
 * estimate time.
 */
const L1_FEE_TEMPLATE_ADDRESS =
  '0x000000000000000000000000000000000000dEaD' as const;

const ERC20_TRANSFER_ABI = [
  {
    name: 'transfer',
    type: 'function',
    stateMutability: 'nonpayable',
    inputs: [
      { name: 'to', type: 'address' },
      { name: 'amount', type: 'uint256' },
    ],
    outputs: [{ name: '', type: 'bool' }],
  },
] as const;

/**
 * The L1 data fee for the two shapes the wallet sends, from the
 * chain's GasPriceOracle: a native transfer (empty calldata, a
 * representative 0.001 ETH value) and an ERC-20 transfer (68-byte
 * transfer calldata for 1,000,000 base units to a representative
 * address, 0 native value). viem's estimateL1Fee serialises each
 * template and calls the oracle's getL1Fee — the same call any
 * OP-stack wallet makes. Read-only eth_calls; nothing is signed
 * or broadcast.
 */
async function estimateL1Fees(
  client: PublicClient,
  maxFeePerGas: bigint,
  maxPriorityFeePerGas: bigint,
): Promise<{ native: string; token: string }> {
  const [native, token] = await Promise.all([
    estimateL1Fee(client, {
      account: L1_FEE_TEMPLATE_ADDRESS,
      // viem's op-stack types require the chain key; undefined keeps
      // the client's own chain (the adapter's defineChain chain).
      chain: undefined,
      to: L1_FEE_TEMPLATE_ADDRESS,
      value: 1000000000000000n,
      data: '0x',
      maxFeePerGas,
      maxPriorityFeePerGas,
      gasPriceOracleAddress: GAS_PRICE_ORACLE_ADDRESS,
    }),
    estimateL1Fee(client, {
      account: L1_FEE_TEMPLATE_ADDRESS,
      chain: undefined,
      to: L1_FEE_TEMPLATE_ADDRESS,
      value: 0n,
      data: encodeFunctionData({
        abi: ERC20_TRANSFER_ABI,
        functionName: 'transfer',
        args: [L1_FEE_TEMPLATE_ADDRESS, 1000000n],
      }),
      maxFeePerGas,
      maxPriorityFeePerGas,
      gasPriceOracleAddress: GAS_PRICE_ORACLE_ADDRESS,
    }),
  ]);
  return { native: native.toString(), token: token.toString() };
}

export interface EvmAdapterConfig {
  chain: ChainId;
  networkId: string;
  rpcUrl: string;
  evmChainId: number;
  chainName: string;
  /** Native asset symbol, e.g. ETH, BNB, POL, AVAX. */
  nativeSymbol: string;
  source: string;
  /** Etherscan-compatible history base URL (Ethereum via Routescan, the rest via Blockscout instances). */
  historyBaseUrl?: string;
  /** Explorer base for history links, e.g. https://eth.blockscout.com. */
  historyExplorerBase?: string;
  /**
   * Blockscout v2 API base, when it differs from historyExplorerBase
   * (PulseChain: api.scan.pulsechain.com). The adapter derives the v2
   * base from historyExplorerBase unless this is set.
   */
  historyApiBase?: string;
  /**
   * Label for the history source in adapter results, e.g. 'blockscout'.
   * Defaults to 'blockscout'; Optimism reports 'optimism-explorer' and
   * Scroll 'scrollscan' so the result names the host that answered.
   */
  historySource?: string;
  /**
   * Ankr Advanced API token for Base history (payment-chain
   * allowlist lane, 2026-12-04). The token is a build-time env var
   * (`VITE_ANKR_API_KEY`, the buy-provider pattern); empty = the
   * adapter reports history `unavailable`. Never a key value — the
   * token is read at registration, never stored in the repo.
   */
  historyAnkrApiKey?: string;
  /**
   * NodeReal MegaNode API key for BSC history (payment-chain
   * allowlist lane, 2026-12-04). The key is a build-time env var
   * (`VITE_NODEREAL_API_KEY`, the buy-provider pattern); empty = the
   * adapter reports history `unavailable`. Never a key value — the
   * key is read at registration, never stored in the repo.
   */
  historyNodeRealApiKey?: string;
  /**
   * Explorer base whose account/balance API is tried BEFORE the RPC
   * sweep for native balances (chains.ts balanceExplorerBase).
   * Set only where the public RPCs were probed unable to answer
   * state reads while the explorer balance API answers (Velas,
   * Batch 1 2026-12-13). RPC remains the fallback.
   */
  balanceExplorerBase?: string;
}

interface EvmAdapterOverrides {
  client?: PublicClient;
  rpcUrl?: string;
  /**
   * Ordered RPC list, or a resolver re-read on every call (the RPC
   * manager in Networks writes the owner's list to localStorage; the
   * adapter picks it up without being rebuilt). Defaults to [rpcUrl].
   */
  rpcUrls?: EndpointList;
  historyBaseUrl?: string;
  historyApiBase?: string;
  /** Ankr Advanced API token for Base history (tests inject it here). */
  historyAnkrApiKey?: string;
  /** NodeReal MegaNode API key for BSC history (tests inject it here). */
  historyNodeRealApiKey?: string;
  /** Injectable transport for the Blockscout history read. */
  transport?: FetchTransport;
  /**
   * Devnet overrides (temporary devnet mode, via eth.ts): the network
   * id, the chain id the identity check pins, the explorer base for
   * history links, and the devnet broadcast. Unset, the adapter is
   * the configured mainnet adapter exactly as before.
   */
  networkId?: string;
  evmChainId?: number;
  historyExplorerBase?: string;
  broadcast?: (signedTx: unknown) => Promise<BroadcastResult>;
}
/**
 * Ronin addresses arrive in Trust Wallet Core's `ronin:<40 hex>` form
 * (the wallet's own derived address — the prefix REPLACES the 0x, it
 * is not prepended to it; probe-proven 2026-11-24 with the test-vector
 * address ronin:9858EfFD232B4033E47d90003D41EC34EcaEda94). The EVM RPCs
 * and viem take the bare 0x form, so restore the 0x here, at the
 * adapter boundary, and the adapter serves Ronin exactly like the
 * other 0x EVM chains. A `ronin:0x…` spelling is accepted too.
 * Every other chain passes through unchanged.
 * Exported for the send path (wallet/send.ts): the UI validates a
 * `ronin:` recipient as correct — it is the wallet's own address
 * form — so signing must accept it too instead of failing on the
 * non-0x `to` (Lane B, token-verify, 2026-11-24).
 */
export function normalizeEvmAddress(address: string): string {
  const trimmed = address.trim();
  if (!trimmed.startsWith('ronin:')) return trimmed;
  const stripped = trimmed.slice('ronin:'.length);
  return stripped.startsWith('0x') ? stripped : `0x${stripped}`;
}

interface BlockscoutV2ParseOpts {
  chain: ChainId;
  networkId: string;
  address: string;
  explorerBase?: string;
}

// Partials fix (2026-11-28): Blockscout v2 REST parsers, for the
// fallback in createEvmAdapter. The v2 shapes were probed live from
// loud-stone (eth.blockscout.com/api/v2): the transactions list is
// {items, next_page_params} with per-item {hash, block_number,
// timestamp (ISO), status ('ok'|'error'), value (string),
// from/to: {hash} (to is null on contract creation), fee: {value}};
// the token-transfers list is the same envelope with per-item
// {transaction_hash, block_number, timestamp (ISO), from/to: {hash},
// token: {address_hash, symbol, decimals (string)}, total: {value}}.
// Strict, like parseEthTx in tracker.ts: a malformed item fails the
// whole page (null) so the caller keeps the primary error instead of
// showing invented rows. A `to` of null is valid (contract creation),
// not malformed.
function blockscoutV2Tx(
  hash: string,
  fromRaw: string,
  toRaw: string,
  value: string,
  timestampMs: number | null,
  failed: boolean,
  opts: BlockscoutV2ParseOpts,
  token?: { symbol: string; decimals: number },
  tokenContract?: string | null,
): AdapterTx {
  const lower = opts.address.toLowerCase();
  const from = fromRaw.toLowerCase();
  const to = toRaw.toLowerCase();
  const fromSelf = from === lower;
  const toSelf = to === lower;
  return {
    hash,
    chain: opts.chain,
    networkId: opts.networkId,
    direction: fromSelf && toSelf ? 'self' : fromSelf ? 'out' : 'in',
    amountBaseUnits: value,
    counterparty:
      fromSelf && toSelf ? null : fromSelf ? toRaw || null : fromRaw || null,
    timestamp: timestampMs,
    status: failed ? 'failed' : 'confirmed',
    explorerUrl:
      opts.explorerBase !== undefined
        ? `${opts.explorerBase}/tx/${encodeURIComponent(hash)}`
        : null,
    ...(token !== undefined ? { token } : {}),
    // A4: actual recipient + token contract travel with the row;
    // direction defaults to 'in' for a stranger-to-stranger row,
    // so the payer page needs the recipient to refuse it.
    recipient: toRaw || null,
    ...(tokenContract !== undefined ? { tokenContract } : {}),
  };
}

// Iter43: history amounts, timestamps, token info and page
// sizes were trusted by type only. A non-digit amount or
// decimals outside integer 0-255 makes the amount formatter
// throw in TxRow, a far-future timestamp sorts first for
// ever, and a provider page of any length was walked whole
// although the app keeps at most 100 rows (chart parsers
// capped at 10,000 in iteration 42; same bound here).
const HISTORY_PAGE_MAX = 10_000;

function isHistoryAmount(value: unknown): value is string {
  return typeof value === 'string' && value.length <= 1_000 && /^\d+$/.test(value);
}

function historyTimestampMs(value: unknown): number | null {
  if (typeof value !== 'string') return null;
  const ms = Date.parse(value);
  return Number.isFinite(ms) && ms > 0 && ms <= Date.now() + 86_400_000
    ? ms
    : null;
}

function historySecondsMs(value: unknown): number | null {
  if (typeof value !== 'string' || value.length > 15 || !/^\d+$/.test(value)) {
    return null;
  }
  const ms = Number(value) * 1000;
  return ms > 0 && ms <= Date.now() + 86_400_000 ? ms : null;
}

function historyToken(
  symbol: unknown,
  decimalsRaw: unknown,
): { symbol: string; decimals: number } | undefined {
  if (
    typeof symbol !== 'string' ||
    symbol === '' ||
    symbol.length > 64 ||
    [...symbol].some((ch) => ch.charCodeAt(0) < 32 || ch.charCodeAt(0) === 127) ||
    typeof decimalsRaw !== 'string' ||
    decimalsRaw.length > 3 ||
    !/^\d+$/.test(decimalsRaw)
  ) {
    return undefined;
  }
  const decimals = Number(decimalsRaw);
  return decimals <= 255 ? { symbol, decimals } : undefined;
}

export function parseBlockscoutV2TxList(
  raw: unknown,
  opts: BlockscoutV2ParseOpts,
): AdapterTx[] | null {
  if (!isRecord(raw) || !Array.isArray(raw['items'])) return null;
  if (raw['items'].length > HISTORY_PAGE_MAX) return null;
  const txs: AdapterTx[] = [];
  for (const item of raw['items']) {
    if (!isRecord(item)) return null;
    const hash = typeof item['hash'] === 'string' ? item['hash'] : null;
    const value = typeof item['value'] === 'string' ? item['value'] : null;
    if (hash === null || !isHistoryAmount(value)) return null;
    const from = isRecord(item['from']) ? item['from'] : null;
    const to = isRecord(item['to']) ? item['to'] : null;
    if (from === null || typeof from['hash'] !== 'string') return null;
    const toRaw =
      to !== null && typeof to['hash'] === 'string' ? to['hash'] : '';
    const parsedTime = historyTimestampMs(item['timestamp']);
    txs.push(
      blockscoutV2Tx(
        hash,
        from['hash'],
        toRaw,
        value,
        parsedTime,
        item['status'] === 'error',
        opts,
        undefined,
        null,
      ),
    );
  }
  return txs;
}

export interface BlockscoutV2TokenTransfersPage {
  txs: AdapterTx[];
  nextPageParams: Record<string, string | number> | null;
}

export function parseBlockscoutV2TokenTransfers(
  raw: unknown,
  opts: BlockscoutV2ParseOpts & { contract: string },
): BlockscoutV2TokenTransfersPage | null {
  if (!isRecord(raw) || !Array.isArray(raw['items'])) return null;
  if (raw['items'].length > HISTORY_PAGE_MAX) return null;
  // The server-side ?token= filter hangs (probed live 2026-11-28,
  // same slow path as v1's contractaddress filter), so the token is
  // filtered client-side on token.address_hash.
  const contract = opts.contract.toLowerCase();
  const txs: AdapterTx[] = [];
  for (const item of raw['items']) {
    if (!isRecord(item)) return null;
    const token = isRecord(item['token']) ? item['token'] : null;
    const tokenAddress =
      token !== null && typeof token['address_hash'] === 'string'
        ? token['address_hash']
        : '';
    if (tokenAddress.toLowerCase() !== contract) continue;
    const hash =
      typeof item['transaction_hash'] === 'string'
        ? item['transaction_hash']
        : null;
    const total = isRecord(item['total']) ? item['total'] : null;
    const value =
      total !== null && typeof total['value'] === 'string'
        ? total['value']
        : null;
    if (hash === null || !isHistoryAmount(value)) return null;
    const from = isRecord(item['from']) ? item['from'] : null;
    const to = isRecord(item['to']) ? item['to'] : null;
    if (from === null || typeof from['hash'] !== 'string') return null;
    const toRaw =
      to !== null && typeof to['hash'] === 'string' ? to['hash'] : '';
    const parsedTime = historyTimestampMs(item['timestamp']);
    txs.push(
      blockscoutV2Tx(
        hash,
        from['hash'],
        toRaw,
        value,
        parsedTime,
        false,
        opts,
        historyToken(token?.['symbol'], token?.['decimals']),
        tokenAddress,
      ),
    );
  }
  // Keyset pagination for the next page, or null at the end of the
  // list. Only string/number params survive — anything else cannot
  // be a query param, so a page carrying none is the end.
  const next = isRecord(raw['next_page_params'])
    ? raw['next_page_params']
    : null;
  let nextPageParams: Record<string, string | number> | null = null;
  if (next !== null) {
    const params: Record<string, string | number> = {};
    for (const [key, value] of Object.entries(next)) {
      if (typeof value === 'string' || typeof value === 'number') {
        params[key] = value;
      }
    }
    nextPageParams =
      Object.keys(params).length > 0 ? params : null;
  }
  return { txs, nextPageParams };
}

/**
 * Performance programme, Lane 3B (Rank 2 — bound every fetch).
 *
 * viem's http() transport already defaults to a 10 s timeout
 * (viem 2.58.0: `timeout ?? 10_000`), so a hung RPC was bounded, not
 * unbounded — but the bound was implicit (a viem upgrade could move
 * it) and 10 s per call x 2 calls (getChainId + read) x N endpoints
 * serially x 3 caller retries is still a 60 s+ slot occupation.
 * The timeouts below are pinned explicitly, and balance reads — the
 * first-paint path — use the short 5 s timeout. Every other read
 * keeps the 10 s bound (the ens.ts precedent for pinning it).
 */
export const EVM_BALANCE_TIMEOUT_MS = 5000;
export const EVM_READ_TIMEOUT_MS = 10000;

/**
 * localStorage pin: the full URL of the last answering RPC endpoint
 * per chain. v2: v1 stored only the hostname, which collides when
 * two endpoints share a host (different ports/paths — and the lane's
 * own pin test, two 127.0.0.1 servers) — the pin then could not tell
 * the dead endpoint from the live one, so the dead one was retried
 * on every read. A v1 hostname value never equals a URL, so old
 * pins are silently ignored. `source` (the hostname) stays the
 * display label; the pin keys on the URL.
 */
const PINNED_ENDPOINT_KEY = 'bawa:evm-pinned-endpoint:v2';

/** The pinned endpoint URL for a chain, when one was remembered. */
function readPinnedUrl(chain: ChainId): string | null {
  try {
    if (typeof window === 'undefined') return null;
    const raw = window.localStorage.getItem(PINNED_ENDPOINT_KEY);
    if (raw === null || raw.length > 1_000_000) return null;
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed)) return null;
    const url = parsed[chain];
    // Iter44: the pinned URL was any unbounded string.
    return typeof url === 'string' && url !== '' && url.length <= 2048
      ? url
      : null;
  } catch {
    return null;
  }
}

// Iter46: write/clear re-persisted the whole stored map
// unchecked, so crafted keys and values survived every pin
// update for ever. Rebuild from chain-shaped keys with
// bounded URL values only.
function sanitisePinnedMap(value: unknown): Record<string, string> {
  const out: Record<string, string> = {};
  if (!isRecord(value)) return out;
  for (const [key, url] of Object.entries(value).slice(0, 10_000)) {
    if (!/^[a-z0-9-]{1,32}$/.test(key)) continue;
    if (typeof url !== 'string' || url === '' || url.length > 2048) continue;
    out[key] = url;
    if (Object.keys(out).length >= 256) break;
  }
  return out;
}

/** Remember the endpoint URL that answered for a chain (best-effort). */
function writePinnedUrl(chain: ChainId, url: string): void {
  try {
    if (typeof window === 'undefined') return;
    const raw = window.localStorage.getItem(PINNED_ENDPOINT_KEY);
    let parsed: Record<string, string> = {};
    if (raw !== null && raw.length <= 1_000_000) {
      parsed = sanitisePinnedMap(JSON.parse(raw) as unknown);
    }
    parsed[chain] = url;
    window.localStorage.setItem(PINNED_ENDPOINT_KEY, JSON.stringify(parsed));
  } catch {
    // Pinning is best-effort; a failed write changes nothing.
  }
}

/**
 * Live adapters register a pin-clear callback here so an
 * owner-initiated endpoint reorder can drop the in-memory pin at
 * once. The pin lives in two places — the adapter closure (set at
 * construction and on every successful read) and localStorage
 * (survives reloads) — and clearing only the stored copy would
 * leave a live adapter reading the stale in-memory value until
 * reload, so the owner's switch would never take effect on reads.
 * Lane 1B: the Networks screen's "Use backup" / "Use this one"
 * wrote the new order and the row showed the new primary, but the
 * Lane 3B pin kept the old primary first on every balance read.
 */
const pinClearCallbacks = new Map<ChainId, Set<() => void>>();

/**
 * Phase 7 (performance): endpoints whose chain identity was already
 * verified on this page lifetime, keyed by network id + URL.
 * runOnHealthyClient used to call eth_chainId before EVERY read
 * (native balance, token multicall, history) — two RPC round-trips
 * per read, roughly half the requests in a balance pass (measured:
 * ~10 requests per EVM chain per Home pass, 2 of them eth_chainId
 * per read). An endpoint's chain id cannot change without the
 * operator redeploying the endpoint behind the URL, so the first
 * read on an endpoint still verifies it and every later read on
 * the same endpoint skips the check. A mismatch evicts the entry
 * (the endpoint is then tried no further on that call). A-F13: the
 * verification is also persisted (see
 * VERIFIED_CHAIN_ENDPOINT_TTL_MS below), so a reload within 24 h
 * does not re-verify; clearPinnedEndpoint drops a chain's entries
 * at once, so an owner-initiated endpoint reorder re-verifies on
 * the next read. Injected clients (tests, devnet Sepolia) have no
 * URL and never enter the cache — they verify on every call, as
 * before.
 */
const verifiedChainEndpoints = new Map<string, number>();

function verifiedEndpointKey(networkId: string, url: string): string {
  return networkId + '|' + url;
}

// A-F13 (Deep Audit 2 follow-up): the same verification, persisted
// across loads. The page-lifetime cache above still does the work
// within a load, but every reload re-verified every EVM endpoint —
// one eth_chainId per chain per load, roughly half the balance burst
// on a repeat load. The record below remembers a verification for
// VERIFIED_CHAIN_ENDPOINT_TTL_MS, keyed by the same network id + URL
// string as the page-lifetime cache, with the chain id it verified as.
//
// Safety trade-off, stated plainly: within the TTL a read trusts
// that the URL still serves the chain it served when verified. An
// endpoint's chain id cannot change without the operator redeploying
// the endpoint behind the URL, and the pin already trusts the same
// URL across loads for endpoint choice; a re-verification after the
// TTL (or after a reorder, which clears the record) still catches a
// redeploy, and a mismatch evicts the entry at once. The TTL bounds
// the stale-trust window to a day. The record is capped (expired
// entries pruned first, then oldest) so a long registry cannot grow
// it without bound. Injected clients (tests, devnet Sepolia) have no
// URL and never enter either cache. Best-effort throughout: a failed
// read behaves as "not verified", a failed write changes nothing.
const VERIFIED_CHAIN_ENDPOINTS_KEY = 'bawa:verified-evm-endpoints:v1';
export const VERIFIED_CHAIN_ENDPOINT_TTL_MS = 24 * 60 * 60 * 1000;
const VERIFIED_CHAIN_ENDPOINTS_MAX_ENTRIES = 256;

interface VerifiedChainEndpointEntry {
  chainId: number;
  verifiedAtMs: number;
}

export function readVerifiedChainEndpoints(): Record<string, VerifiedChainEndpointEntry> {
  try {
    if (typeof window === 'undefined') return {};
    const raw = window.localStorage.getItem(VERIFIED_CHAIN_ENDPOINTS_KEY);
    if (raw === null || raw.length > 1_000_000) return {};
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed)) return {};
    const out: Record<string, VerifiedChainEndpointEntry> = {};
    // Iter44: verifiedAtMs was only finite-checked and
    // freshness is now - verifiedAtMs <= TTL, so a far-future
    // stamp stayed verified until that date plus a day,
    // skipping eth_chainId re-verification indefinitely.
    // chainId could be negative and entries/keys were
    // unbounded on read (the cap existed only on write).
    const entries = Object.entries(parsed);
    if (entries.length > 10_000) return {};
    for (const [key, entry] of entries) {
      if (key.length > 2048) continue;
      if (!isRecord(entry)) continue;
      if (
        typeof entry.chainId !== 'number' ||
        !Number.isSafeInteger(entry.chainId) ||
        entry.chainId <= 0
      ) {
        continue;
      }
      if (
        typeof entry.verifiedAtMs !== 'number' ||
        !Number.isFinite(entry.verifiedAtMs) ||
        entry.verifiedAtMs <= 0 ||
        entry.verifiedAtMs > Date.now() + 60_000
      ) {
        continue;
      }
      out[key] = { chainId: entry.chainId, verifiedAtMs: entry.verifiedAtMs };
      if (Object.keys(out).length >= VERIFIED_CHAIN_ENDPOINTS_MAX_ENTRIES) {
        break;
      }
    }
    return out;
  } catch {
    return {};
  }
}

function writeVerifiedChainEndpoints(
  entries: Record<string, VerifiedChainEndpointEntry>,
): void {
  try {
    if (typeof window === 'undefined') return;
    window.localStorage.setItem(
      VERIFIED_CHAIN_ENDPOINTS_KEY,
      JSON.stringify(entries),
    );
  } catch {
    // Persistence is best-effort; a failed write changes nothing.
  }
}

export function writeVerifiedChainEndpoint(key: string, chainId: number): void {
  const entries = readVerifiedChainEndpoints();
  entries[key] = { chainId, verifiedAtMs: Date.now() };
  const keys = Object.keys(entries);
  if (keys.length > VERIFIED_CHAIN_ENDPOINTS_MAX_ENTRIES) {
    // Prune oldest first (expired entries are the oldest by
    // verifiedAtMs, so they go first). The just-written entry is
    // newest, so the loop never removes it.
    const sorted = keys
      .map((entryKey) => ({ entryKey, atMs: entries[entryKey]?.verifiedAtMs ?? 0 }))
      .sort((a, b) => a.atMs - b.atMs);
    for (const { entryKey } of sorted) {
      if (Object.keys(entries).length <= VERIFIED_CHAIN_ENDPOINTS_MAX_ENTRIES) break;
      delete entries[entryKey];
    }
  }
  writeVerifiedChainEndpoints(entries);
}

export function deleteVerifiedChainEndpoint(key: string): void {
  const entries = readVerifiedChainEndpoints();
  if (entries[key] === undefined) return;
  delete entries[key];
  writeVerifiedChainEndpoints(entries);
}

// Drops every persisted verification for one network id (the
// prefix is `networkId|`), used when the owner's endpoint reorder
// clears the in-memory verifications for the same chain.
export function deleteVerifiedChainEndpointsForNetwork(networkId: string): void {
  const entries = readVerifiedChainEndpoints();
  const prefix = networkId + '|';
  let changed = false;
  for (const key of Object.keys(entries)) {
    if (key.startsWith(prefix)) {
      delete entries[key];
      changed = true;
    }
  }
  if (changed) writeVerifiedChainEndpoints(entries);
}

/**
 * Drops the remembered healthy endpoint for a chain, in memory
 * and in storage, so the next read follows the owner's current
 * endpoint order. Called when the endpoint list is reordered or
 * changed (chains.ts persistRpcEndpoints). The pin is re-learned
 * from the next successful read, so the fast-path benefit is kept
 * after one read. Best-effort: a failed storage write still clears
 * every live adapter's in-memory pin.
 */
export function clearPinnedEndpoint(chain: ChainId): void {
  try {
    if (typeof window !== 'undefined') {
      const raw = window.localStorage.getItem(PINNED_ENDPOINT_KEY);
      if (raw !== null && raw.length <= 1_000_000) {
        const value = sanitisePinnedMap(JSON.parse(raw) as unknown);
        delete value[chain];
        window.localStorage.setItem(
          PINNED_ENDPOINT_KEY,
          JSON.stringify(value),
        );
      }
    }
  } catch {
    // Pinning is best-effort; a failed write changes nothing.
  }
  for (const clear of pinClearCallbacks.get(chain) ?? []) clear();
}

// DA-122: an EVM-chain address failure used to be labelled 'Invalid
// Ethereum address' for every chain, including BSC, Polygon and
// Arbitrum. The reason names the chain the adapter is actually on.
function invalidEvmAddressReason(chain: ChainId): string {
  return `Invalid ${chain === 'eth' ? 'Ethereum' : chain.toUpperCase()} address`;
}


/**
 * Per-chain balance failure cooldown (blockers+reverify Batch 2,
 * 2026-12-13). A chain whose explorer and every RPC fail (Velas:
 * explorer 503, official RPC hangs, thirdweb errors) was re-fired
 * three times per 45 s poll by the caller's bounded retry — the
 * aborted-request traffic behind the persistent Partial chip.
 * After two consecutive failures the chain fast-fails with the
 * last honest reason for 3 minutes, doubling to a 10-minute cap;
 * a success clears it. The row still reads Unavailable and the
 * Partial chip still names the chain — only the retry storm ends.
 */
const BALANCE_FAILURE_COOLDOWN_BASE_MS = 180_000;
const BALANCE_FAILURE_COOLDOWN_CAP_MS = 600_000;
const balanceFailureCooldowns = new Map<
  string,
  { untilMs: number; strikes: number; reason: string }
>();

/** Test-only: clear balance failure cooldowns between cases. */
export function resetBalanceFailureCooldownsForTests(): void {
  balanceFailureCooldowns.clear();
}

export function createEvmAdapter(
  config: EvmAdapterConfig,
  overrides: EvmAdapterOverrides = {},
): ChainAdapter {
  const rpcUrl = overrides.rpcUrl ?? config.rpcUrl;
  // Devnet overrides fall back to the configured mainnet values, so a
  // mainnet adapter constructed without them is byte-for-byte the old one.
  const networkId = overrides.networkId ?? config.networkId;
  const evmChainId = overrides.evmChainId ?? config.evmChainId;
  // RPC failover (UI/UX fixes, item 19): one viem client per endpoint,
  // built lazily and rebuilt only when the resolved list changes, so a
  // manager change applies on the next call. An injected client (tests,
  // devnet Sepolia) is the only client and keeps the configured source
  // label; a URL-built client reports its own hostname as the source, so
  // a balance that came through the backup never claims the primary.
  interface EndpointClient {
    client: PublicClient;
    source: string;
    /** Full RPC URL, for the health pin. Absent for injected clients. */
    url?: string;
  }
  // One client set per timeout bucket: balance reads use the short
  // first-paint timeout, every other read the 10 s bound. The timeout
  // is pinned explicitly (viem's default is also 10 s, so a viem
  // upgrade cannot silently leave a hung read — the ens.ts precedent).
  const cachedClientsByTimeout = new Map<
    number,
    { key: string; clients: EndpointClient[] }
  >();
  const getClients = (timeoutMs: number): EndpointClient[] => {
    if (overrides.client !== undefined) {
      return [{ client: overrides.client, source: config.source }];
    }
    const urls = resolveEndpoints(overrides.rpcUrls, [rpcUrl]);
    const key = urls.join('\n');
    const cached = cachedClientsByTimeout.get(timeoutMs);
    if (cached !== undefined && cached.key === key) return cached.clients;
    const clients = urls.map((url) => ({
      client: createPublicClient({
        chain: defineChain({
          id: evmChainId,
          name: config.chainName,
          nativeCurrency: {
            name: config.chainName,
            symbol: config.nativeSymbol,
            decimals: 18,
          },
          rpcUrls: { default: { http: [url] } },
        }),
        transport: http(url, {
          // No per-transport retries: the adapter's own endpoint loop
          // is the failover. A dead endpoint must fail fast (one
          // attempt) instead of burning 4 attempts × retryDelay here.
          retryCount: 0,
          timeout: timeoutMs,
        }),
      }),
      source: endpointHost(url),
      url,
    }));
    cachedClientsByTimeout.set(timeoutMs, { key, clients });
    return clients;
  };
  const historyBaseUrl = overrides.historyBaseUrl ?? config.historyBaseUrl;
  const historyExplorerBase =
    overrides.historyExplorerBase ?? config.historyExplorerBase;
  const historyApiBase = overrides.historyApiBase ?? config.historyApiBase;
  // Payment-chain allowlist lane (2026-12-04): the NodeReal API key
  // for BSC history and the Ankr Advanced API token for Base history.
  // NodeReal is the fifth history source (after Etherscan-compat v1,
  // Blockscout v2, Routescan, Ankr) and Ankr the fourth — BSC and
  // Base have no keyless indexer, so without the key the adapter
  // reports history `unavailable` (see fetchAccountTransactions).
  const historyNodeRealApiKey =
    overrides.historyNodeRealApiKey ?? config.historyNodeRealApiKey;
  const historyAnkrApiKey =
    overrides.historyAnkrApiKey ?? config.historyAnkrApiKey;
  const ankrBlockchain = ankrBlockchainAlias(config.chain);
  // The history source label names the indexer that answered: an
  // explicit config label wins (Lane D: optimism-explorer, scrollscan);
  // otherwise derive it from the URL — Routescan for Ethereum/
  // Avalanche/Mantle, Blockscout v2 ('blockscout-v2') is set by the
  // fallback below, not derived here.
  // Etherscan V2 for Linea, gnosisscan for Gnosis (Etherscan v1 API,
  // 2026-11-28), Blockscout instances for the rest (Lane B).
  const historySource =
    config.historySource ??
    (historyNodeRealApiKey !== undefined && config.chain === 'bsc'
      ? 'nodereal'
      : historyAnkrApiKey !== undefined && ankrBlockchain !== null
        ? 'ankr'
        : historyBaseUrl?.includes('routescan')
          ? 'routescan'
          : historyBaseUrl?.includes('etherscan.io')
            ? 'etherscan-v2'
            : historyBaseUrl?.includes('gnosisscan.io')
              ? 'gnosisscan'
              : 'blockscout');
  const transport = overrides.transport ?? httpFetchTransport;
  // Deep Audit 4 (A-F13): one attempt only. The caller
  // (wallet-context fetchWithRetry) already retries a transient
  // history failure up to 3x; an inner 3x retry here made one
  // failing read fire 9 identical requests (3 x 3) and worsen the
  // rate-limiting that triggered it. Same pattern readV2Page uses
  // below (maxAttempts: 1). The 6 s Etherscan-V2 quota loop in
  // fetchEtherscanCompatible is untouched — it re-calls readJson
  // itself, so the quota retry still works.
  const readJson = (url: string, operation: string): Promise<unknown> =>
    withRetry(() => transport.request(url), { operation, maxAttempts: 1 });

  /**
   * Explorer-only chains whose history the adapter reads from Blockscout
   * v2 as the PRIMARY source (no Etherscan-compatible v1 indexer covers
   * them). Membership is probe-gated: each chain's explorer answered
   * the v2 address-transactions list — and the token-transfers list —
   * with real items, probed live 2026-12-01 (Lane 1A; evidence in
   * chains.ts HISTORY_EVIDENCE_2026_12_01_V2).
   */
  const V2_PRIMARY_HISTORY_CHAINS: ReadonlySet<ChainId> = new Set([
    // Manta left this set 2026-12-13: its explorer moved to
    // Caldera, whose Blockscout v2 404s — history reads the
    // Etherscan-compatible txlist there instead (chains.ts).
    // Arc joined the same day on the arcscan v2 probe.
    'arc',
    'ronin',
    'fuse',
    'syscoin',
    'songbird',
    'pulsechain',
    'etc',
    'flare',
    'zetachain',
  ]);

  // Partials fix (2026-11-28): the Blockscout v2 REST fallback base.
  // The v1 Etherscan-compatible API and the v2 REST API live on
  // separate rate-limit buckets on the same host (v1: 10, v2: 180 —
  // probed live 2026-11-28, v1 429ing while v2 answered 200), so when
  // the primary errors the v2 read can still answer. Only chains whose
  // explorer base is a Blockscout host get one (eth, matic, base, arb,
  // celo); Routescan/Etherscan/scrollscan hosts have no v2 endpoint
  // here, and their primary is the only path.
  //
  // Deep Verification Phase 1, Lane 1A (2026-12-01): the same v2 base
  // is also the PRIMARY history source for the nine explorer-only
  // chains in V2_PRIMARY_HISTORY_CHAINS — their explorers answer the
  // v2 address-transactions and token-transfers lists with real items
  // (probed live 2026-12-01; see chains.ts
  // HISTORY_EVIDENCE_2026_12_01_V2). Mode is NOT in the set: its
  // explorer API answered 503 twice that day. Hemi is NOT in the set
  // either: its Blockscout answers /api/v2/stats and single-tx lookups
  // but 404s every /api/v2/addresses/* route, so no address history
  // exists there. A chain joins this set only with a live probe.
  // PulseChain's v2 API lives on historyApiBase
  // (api.scan.pulsechain.com), not on the explorer host.
  const blockscoutV2Base: string | undefined = (() => {
    if (historyExplorerBase === undefined) return undefined;
    if (historyApiBase !== undefined) {
      return V2_PRIMARY_HISTORY_CHAINS.has(config.chain)
        ? `${historyApiBase}/api/v2`
        : undefined;
    }
    let host: string;
    try {
      host = new URL(historyExplorerBase).hostname;
    } catch {
      return undefined;
    }
    if (host === 'blockscout.com' || host.endsWith('.blockscout.com')) {
      // Fix-audit-2 Lane C (M-26): base.blockscout.com answers no
      // CORS headers at all (probed live 2026-12-02: v1 txlist, v2
      // address list and v2 single-tx lookup all fail in the
      // browser), so no v2 read is attempted for it — Base is
      // history-blocked (see chains.ts), not retried. Any other
      // Blockscout host joins this exclusion only with its own
      // live probe.
      if (host === 'base.blockscout.com') return undefined;
      return `${historyExplorerBase}/api/v2`;
    }
    return V2_PRIMARY_HISTORY_CHAINS.has(config.chain)
      ? `${historyExplorerBase}/api/v2`
      : undefined;
  })();

  // Runs after the Etherscan-compatible primary errors transiently,
  // and only then (a terminal primary error never reaches here).
  // Returns null when there is no v2 endpoint, when a v2 page fails,
  // or when a token walk finds nothing in its bounded pages — all
  // inconclusive, so the caller keeps the primary error instead of
  // showing a false "no transactions". A v2 success is a real answer
  // with source 'blockscout-v2' (an empty txlist page is conclusive:
  // the list is newest-first, so empty means no transactions at all).
  // S9-F01 (2026-12-04): the same holds for a v2-list HTTP 404 on a
  // V2-primary chain — Blockscout v2 404s an unseen address
  // ({"message":"Not found"} for a fresh PulseChain address, probed
  // live; a funded address answers 200), so the 404 is the settled
  // "no transactions" answer, not a failure to answer. It maps to an
  // empty ok result, never to unavailable. The mapping is gated on
  // V2_PRIMARY_HISTORY_CHAINS membership: a 404 elsewhere stays
  // inconclusive (Hemi's Blockscout 404s every /addresses/ route
  // even for funded addresses, so a blanket mapping would invent a
  // false empty there — though Hemi never reaches this read anyway,
  // its v2 base is undefined).
  const fetchBlockscoutV2 = async (
    action: 'txlist' | 'tokentx',
    address: string,
    limit: number,
    contract?: string,
  ): Promise<AdapterResult<AdapterTx[]> | null> => {
    if (blockscoutV2Base === undefined) return null;
    const normalized = normalizeEvmAddress(address);
    // Sentinel for the S9-F01 settled-empty case: a v2 list that 404s
    // for an unseen address on a V2-primary chain. Kept distinct from
    // null (inconclusive) and from a parsed page.
    const V2_NOT_FOUND = Symbol('blockscout-v2-not-found');
    // The v2 token-transfers list is slow (13–30 s a page, probed
    // live 2026-11-28) — one attempt per page with a 30 s timeout, no
    // retry loop: retrying a slow endpoint only burns the UI's
    // patience, and the primary already spent its own retries.
    const readV2Page = async (
      url: string,
    ): Promise<unknown | null | typeof V2_NOT_FOUND> => {
      try {
        return await withRetry(
          () => transport.request(url, undefined, 30000),
          { operation: `${config.chain}.blockscoutV2`, maxAttempts: 1 },
        );
      } catch (error) {
        // S9-F01: the transport throws Error(`HTTP ${status}`) on a
        // non-2xx response, so a v2-list 404 arrives here as
        // 'HTTP 404'. On a V2-primary chain that is the indexer's
        // settled answer for an unseen address — empty, not failed.
        // Every other failure stays inconclusive (null).
        const message =
          error instanceof Error ? error.message : String(error);
        if (
          V2_PRIMARY_HISTORY_CHAINS.has(config.chain) &&
          message.includes('HTTP 404')
        ) {
          return V2_NOT_FOUND;
        }
        return null;
      }
    };
    if (action === 'txlist') {
      const raw = await readV2Page(
        `${blockscoutV2Base}/addresses/${normalized}/transactions?items_count=${limit}`,
      );
      if (raw === V2_NOT_FOUND) {
        // S9-F01: unseen address — settled empty, not unreachable.
        return {
          status: 'ok',
          data: [],
          source: 'blockscout-v2',
          fetchedAt: Date.now(),
        };
      }
      if (raw === null) return null;
      const txs = parseBlockscoutV2TxList(raw, {
        chain: config.chain,
        networkId,
        address: normalized,
        explorerBase: historyExplorerBase,
      });
      return txs === null
        ? null
        : {
            status: 'ok',
            data: txs,
            source: 'blockscout-v2',
            fetchedAt: Date.now(),
          };
    }
    if (contract === undefined) return null;
    const found: AdapterTx[] = [];
    let url =
      `${blockscoutV2Base}/addresses/${normalized}/token-transfers` +
      `?type=ERC-20&items_count=50`;
    // Bounded walk: at most 3 pages, stopping early once `limit`
    // matching transfers are found. The list is newest-first and a
    // token's transfers may sit pages deep (the EF address's newest
    // USDC transfer is on the first 50-page; the older two are not),
    // so one page is not enough — but an unbounded walk would page
    // through the address's whole ERC-20 history at ~20 s a page.
    for (let page = 0; page < 3 && found.length < limit; page += 1) {
      const raw = await readV2Page(url);
      if (raw === V2_NOT_FOUND) {
        // S9-F01: page 0 means the address is unseen — no transfers
        // at all. A later page means the address exists (page 1
        // answered), so only transfers already found are a settled
        // answer; with none found the walk stays inconclusive.
        if (page === 0) {
          return {
            status: 'ok',
            data: [],
            source: 'blockscout-v2',
            fetchedAt: Date.now(),
          };
        }
        return found.length > 0
          ? {
              status: 'ok',
              data: found,
              source: 'blockscout-v2',
              fetchedAt: Date.now(),
            }
          : null;
      }
      if (raw === null) return null;
      const parsed = parseBlockscoutV2TokenTransfers(raw, {
        chain: config.chain,
        networkId,
        address: normalized,
        explorerBase: historyExplorerBase,
        contract,
      });
      if (parsed === null) return null;
      found.push(...parsed.txs.slice(0, limit - found.length));
      if (found.length >= limit) break;
      if (parsed.nextPageParams === null) {
        // Walked to the end of the list: zero matches is a settled
        // empty answer, not an inconclusive one.
        return {
          status: 'ok',
          data: found,
          source: 'blockscout-v2',
          fetchedAt: Date.now(),
        };
      }
      const query = new URLSearchParams();
      for (const [key, value] of Object.entries(parsed.nextPageParams)) {
        query.set(key, String(value));
      }
      url =
        `${blockscoutV2Base}/addresses/${normalized}/token-transfers` +
        `?type=ERC-20&items_count=50&${query.toString()}`;
    }
    // Matches found are a real answer; none after the bounded walk
    // proves nothing (more pages may hold the token's transfers), so
    // the caller keeps the primary error.
    return found.length > 0
      ? {
          status: 'ok',
          data: found,
          source: 'blockscout-v2',
          fetchedAt: Date.now(),
        }
      : null;
  };

  /**
   * Runs one read on the first endpoint that is both reachable and
   * serving the expected chain, and returns the answering endpoint's
   * source with the value. A wrong chain id is a failure for that
   * endpoint (the next one is tried); when every endpoint fails, the
   * last error surfaces — a wrong-chain error when that is what every
   * endpoint reported, a transport error when the network is down.
   * Chain identity is verified on the first call per endpoint per
   * page lifetime (Phase 7: verifiedChainEndpoints); later calls on
   * the same endpoint skip the eth_chainId round-trip.
   */
  // Health-pinned endpoint (Lane 3B): the last URL that answered a
  // read for this chain is tried first on every later call, and the
  // pin survives reloads in localStorage. A pin that is no longer in
  // the resolved list is ignored (the owner's RPC-manager list wins).
  // The pin is learned from successful reads only — health is never
  // probed out of band on the user's first paint.
  let pinnedUrl: string | null = readPinnedUrl(config.chain);
  // Lane 1B: register the in-memory half of the pin so
  // clearPinnedEndpoint (called on an owner-initiated reorder)
  // drops it at once, without waiting for a reload.
  let pinCallbacks = pinClearCallbacks.get(config.chain);
  if (pinCallbacks === undefined) {
    pinCallbacks = new Set();
    pinClearCallbacks.set(config.chain, pinCallbacks);
  }
  pinCallbacks.add(() => {
    pinnedUrl = null;
  });
  // Phase 7: an endpoint reorder also drops this chain's verified
  // chain-id entries, so the next read re-verifies the endpoints
  // instead of trusting a pre-reorder verification. A-F13: the
  // persisted record goes with them — a reorder must never leave a
  // stale cross-load verification behind.
  pinCallbacks.add(() => {
    const prefix = networkId + '|';
    for (const key of [...verifiedChainEndpoints.keys()]) {
      if (key.startsWith(prefix)) verifiedChainEndpoints.delete(key);
    }
    deleteVerifiedChainEndpointsForNetwork(networkId);
  });
  const orderedClients = (timeoutMs: number): EndpointClient[] => {
    const clients = getClients(timeoutMs);
    if (pinnedUrl === null) return clients;
    const pinnedIndex = clients.findIndex(
      ({ url }) => url !== undefined && url === pinnedUrl,
    );
    if (pinnedIndex <= 0) return clients;
    const ordered = [...clients];
    const [pinned] = ordered.splice(pinnedIndex, 1);
    if (pinned !== undefined) ordered.unshift(pinned);
    return ordered;
  };

  // One endpoint, chain-verified, then the operation. Extracted
  // from runOnHealthyClient (audit B40) so the balance quorum can
  // ask specific endpoints independently; every quorum reader goes
  // through the same eth_chainId assertion as the failover sweep,
  // so a wrong-chain (lying) provider never counts as an answer.
  // Endpoint failure memory (audit B40): an endpoint that just
  // failed is not asked again as a quorum cross-check for a
  // minute — the pin already routes reads around it, and quorum
  // must not resurrect a hanging endpoint on every funded read.
  const endpointFailedAtMs = new Map<string, number>();
  const runOnClient = async <T>(
    entry: EndpointClient,
    operation: (client: PublicClient) => Promise<T>,
    opts: { pin?: boolean } = {},
  ): Promise<{ value: T; source: string; url?: string }> => {
    const { url } = entry;
    try {
      return await runOnClientInner(entry, operation, opts);
    } catch (error: unknown) {
      if (url !== undefined) endpointFailedAtMs.set(url, Date.now());
      throw error;
    }
  };
  const runOnClientInner = async <T>(
    entry: EndpointClient,
    operation: (client: PublicClient) => Promise<T>,
    opts: { pin?: boolean } = {},
  ): Promise<{ value: T; source: string; url?: string }> => {
    const { client, source, url } = entry;
    // Phase 7: skip eth_chainId when this endpoint's chain
    // identity was already verified this page lifetime (see
    // verifiedChainEndpoints). The first read on an endpoint
    // still verifies it; a mismatch evicts the entry below.
    const cacheKey =
      url === undefined
        ? undefined
        : verifiedEndpointKey(networkId, url);
    if (cacheKey === undefined || verifiedChainEndpoints.get(cacheKey) !== evmChainId) {
      // A-F13: the persisted record is the second check. A
      // verification within the TTL seeds the page-lifetime
      // cache and skips the eth_chainId round-trip, so a repeat
      // load pays one RPC call per EVM chain instead of two. A
      // stale or mismatched record falls through to the live
      // verification below, exactly as before.
      const persisted = cacheKey === undefined
        ? undefined
        : readVerifiedChainEndpoints()[cacheKey];
      const persistedFresh =
        persisted !== undefined
        && persisted.chainId === evmChainId
        && Date.now() - persisted.verifiedAtMs <= VERIFIED_CHAIN_ENDPOINT_TTL_MS;
      if (persistedFresh && cacheKey !== undefined) {
        verifiedChainEndpoints.set(cacheKey, evmChainId);
      } else {
        const chainId = await client.getChainId();
        if (chainId !== evmChainId) {
          if (cacheKey !== undefined) {
            verifiedChainEndpoints.delete(cacheKey);
            deleteVerifiedChainEndpoint(cacheKey);
          }
          throw new Error(
            `Network identity mismatch: expected chain ${evmChainId} ` +
              `(${networkId}), got ${chainId}.`,
          );
        }
        assertNetworkId(`eip155:${chainId}`, networkId, source);
        if (cacheKey !== undefined) {
          verifiedChainEndpoints.set(cacheKey, chainId);
          writeVerifiedChainEndpoint(cacheKey, chainId);
        }
      }
    }
    const value = await operation(client);
    if (url !== undefined) endpointFailedAtMs.delete(url);
    // The endpoint URL that answered becomes the pin for the
    // next call. An injected client (tests, devnet Sepolia) has
    // no URL to pin — its source is a label, not an endpoint.
    // Quorum cross-check readers pass pin:false: only the agreed
    // outcome may move the pin, never a parallel reader racing it.
    if (
      opts.pin !== false &&
      overrides.client === undefined &&
      url !== undefined
    ) {
      pinnedUrl = url;
      writePinnedUrl(config.chain, url);
    }
    return { value, source, url };
  };

  const runOnHealthyClient = async <T>(
    operation: (client: PublicClient) => Promise<T>,
    opts: {
      timeoutMs?: number;
      firstPaint?: boolean;
      // Broadcast only: an earlier endpoint may have accepted the
      // transaction before its acknowledgement was lost, so an
      // unknown-outcome failure must never be overwritten by a
      // later endpoint's clear refusal (that would offer a blind
      // retry and could pay twice — claim T5).
      preserveUnknownOutcome?: boolean;
    } = {},
  ): Promise<{ value: T; source: string }> => {
    const timeoutMs = opts.timeoutMs ?? EVM_READ_TIMEOUT_MS;
    // First paint: one attempt on the pinned (or first) endpoint only.
    // A dead pinned endpoint fails in ~5 s and is NOT retried serially
    // here — the background poll (which calls without firstPaint)
    // sweeps the rest. Without the flag, the pinned endpoint is tried
    // first and the remaining endpoints are swept once each.
    const clients =
      opts.firstPaint === true
        ? orderedClients(timeoutMs).slice(0, 1)
        : orderedClients(timeoutMs);
    let lastError: unknown = new Error('No RPC endpoints configured.');
    let firstUnknownError: unknown = null;
    for (const entry of clients) {
      try {
        return await runOnClient(entry, operation);
      } catch (error: unknown) {
        lastError = error;
        if (
          opts.preserveUnknownOutcome === true &&
          firstUnknownError === null &&
          error instanceof Error &&
          isUnknownBroadcastOutcome(error.message)
        ) {
          firstUnknownError = error;
        }
      }
    }
    throw firstUnknownError ?? lastError;
  };

  // Batch 1 (enable-all, 2026-12-13): explorer balance read for
  // chains whose public RPCs cannot answer state reads (Velas:
  // eth_chainId answers in ~200 ms but eth_getBalance hangs past
  // 15 s on the official RPC and errors upstream on thirdweb, so
  // every balance pass timed out and the hero stayed Partial with
  // Velas named forever — measured live, 60 s settle, 1 failed
  // chain). The explorer's Etherscan-compatible account/balance
  // API answered in ~60 ms with CORS *. Strict shape check: only
  // status '1' with a decimal-string result counts; anything else
  // falls through to the RPC sweep, which also remains the path
  // when the explorer read itself fails. The source label names
  // the explorer host that answered.
  const explorerBalance = async (
    normalized: string,
  ): Promise<{ value: bigint; source: string } | null> => {
    const base = config.balanceExplorerBase;
    if (base === undefined) return null;
    try {
      const url =
        `${base}/api?module=account&action=balance&address=` +
        encodeURIComponent(getAddress(normalized));
      const body: unknown = await transport.request(
        url,
        undefined,
        EVM_BALANCE_TIMEOUT_MS,
      );
      if (!isRecord(body)) return null;
      if (body.status !== '1' || typeof body.result !== 'string') return null;
      // Iter41: 1,000-digit bound, as in tryBigInt.
      if (body.result.length > 1_000 || !/^\d+$/.test(body.result)) {
        return null;
      }
      return { value: BigInt(body.result), source: new URL(base).hostname };
    } catch {
      return null;
    }
  };

  const getBalance = async (
    address: string,
    opts?: { firstPaint?: boolean },
  ): Promise<AdapterResult<AdapterBalance>> => {
    const normalized = normalizeEvmAddress(address);
    if (!isAddress(normalized)) {
      return { status: 'error', reason: invalidEvmAddressReason(config.chain) };
    }
    const cooldown = balanceFailureCooldowns.get(config.chain);
    if (cooldown !== undefined && cooldown.untilMs > Date.now()) {
      return { status: 'error', reason: cooldown.reason };
    }
    const fromExplorer = await explorerBalance(normalized);
    if (fromExplorer !== null) {
      balanceFailureCooldowns.delete(config.chain);
      return {
        status: 'ok',
        data: {
          chain: config.chain,
          address: getAddress(normalized),
          networkId,
          valueBaseUnits: fromExplorer.value.toString(),
          decimals: 18,
          source: fromExplorer.source,
          fetchedAt: Date.now(),
        },
        source: fromExplorer.source,
        fetchedAt: Date.now(),
      };
    }
    try {
      // Audit B40: a native balance at or above the quorum
      // threshold is decision-relevant, so up to three
      // chain-verified endpoints must agree 2-of-3 before the
      // number is shown; total disagreement fails closed as an
      // unavailable read instead of displaying one provider's
      // claim. Below the threshold, on first paint, or with a
      // single endpoint, the failover sweep answers as before.
      // The explorer-balance path above stays single-source (its
      // chains' RPCs cannot answer state reads; docs/RPC-TRUST.md).
      const readBalance = (client: PublicClient) =>
        client.getBalance({ address: getAddress(normalized) });
      const clients =
        opts?.firstPaint === true || overrides.client !== undefined
          ? []
          : orderedClients(EVM_BALANCE_TIMEOUT_MS);
      let balance: bigint;
      let source: string;
      if (clients.length >= 2) {
        const outcome = await quorumRead(
          clients.map(
            (entry, index) => () => {
              // Cross-check readers skip endpoints that failed
              // within the last minute; the first reader is the
              // failover sweep and always tries.
              if (
                index > 0 &&
                entry.url !== undefined &&
                Date.now() - (endpointFailedAtMs.get(entry.url) ?? 0) <
                  60_000
              ) {
                return Promise.reject(
                  new Error('endpoint recently failed; skipped for quorum'),
                );
              }
              return runOnClient(entry, readBalance, { pin: false });
            },
          ),
          {
            aboveThreshold: (result) =>
              result.value >= QUORUM_BALANCE_THRESHOLD_WEI,
            equals: (a, b) => a.value === b.value,
          },
        );
        if (outcome.status !== 'disagreement' && outcome.value.url !== undefined) {
          pinnedUrl = outcome.value.url;
          writePinnedUrl(config.chain, outcome.value.url);
        }
        if (outcome.status === 'disagreement') {
          throw new Error(
            'RPC providers disagree on this balance; ' +
              'showing it as unavailable rather than guessing.',
          );
        }
        balance = outcome.value.value;
        // Source stays the answering endpoint's hostname: the
        // label is a contract other screens parse, and quorum
        // agreement is recorded in docs/RPC-TRUST.md, not by
        // mutating the label.
        source = outcome.value.source;
      } else {
        ({ value: balance, source } = await runOnHealthyClient(
          readBalance,
          {
            timeoutMs: EVM_BALANCE_TIMEOUT_MS,
            firstPaint: opts?.firstPaint,
          },
        ));
      }
      balanceFailureCooldowns.delete(config.chain);
      return {
        status: 'ok',
        data: {
          chain: config.chain,
          address: getAddress(normalized),
          networkId,
          valueBaseUnits: balance.toString(),
          decimals: 18,
          source,
          fetchedAt: Date.now(),
        },
        source,
        fetchedAt: Date.now(),
      };
    } catch (error: unknown) {
      const failure = toAdapterError(error);
      const strikes =
        (balanceFailureCooldowns.get(config.chain)?.strikes ?? 0) + 1;
      balanceFailureCooldowns.set(config.chain, {
        // First failure stays retryable at once (the caller's
        // bounded retry); from the second, fast-fail on cooldown.
        untilMs:
          strikes >= 2
            ? Date.now() +
              Math.min(
                BALANCE_FAILURE_COOLDOWN_CAP_MS,
                BALANCE_FAILURE_COOLDOWN_BASE_MS * 2 ** (strikes - 2),
              )
            : 0,
        strikes,
        reason: failure.reason,
      });
      return failure;
    }
  };

  // Watch-only display programme: the txlist and tokentx calls share
  // one fetch + parse (same host, same quota window, same entry shape);
  // only the action and the token field differ.
  const fetchAccountTransactions = async (
    action: 'txlist' | 'tokentx',
    address: string,
    limit: number,
    contract?: string,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const normalized = normalizeEvmAddress(address);
    if (!isAddress(normalized)) {
      return { status: 'error', reason: invalidEvmAddressReason(config.chain) };
    }
    if (!historyBaseUrl) {
      // Payment-chain allowlist lane (2026-12-04): BSC history via
      // NodeReal (`nr_getAssetTransfers`) when the key is configured,
      // Base history via the Ankr Advanced API when the key is
      // configured. No keyless indexer covers either chain (Phase 1 +
      // Lanes B3/B4/B5), so without the key the adapter reports
      // `unavailable` with the honest setup reason below — never a
      // fake "no history" and never a key value. Single attempt per
      // call (the payer 3 s poll is the retry loop); see
      // adapters/nodereal.ts and adapters/ankr.ts.
      if (config.chain === 'bsc' && historyNodeRealApiKey !== undefined) {
        // The fetcher returns the full AdapterResult (source
        // 'nodereal', fetchedAt included); pass it through unchanged.
        return contract === undefined
          ? await fetchNodeRealHistory(
              historyNodeRealApiKey,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
            )
          : await fetchNodeRealTokenHistory(
              historyNodeRealApiKey,
              contract,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
            );
      }
      if (historyAnkrApiKey !== undefined && ankrBlockchain !== null) {
        // The fetcher returns the full AdapterResult (source 'ankr',
        // fetchedAt included); pass it through unchanged.
        return contract === undefined
          ? await fetchAnkrHistory(
              historyAnkrApiKey,
              ankrBlockchain,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
            )
          : await fetchAnkrTokenHistory(
              historyAnkrApiKey,
              ankrBlockchain,
              contract,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
            );
      }
      // Lane 1A (2026-12-01): explorer-only chains in
      // V2_PRIMARY_HISTORY_CHAINS read history from Blockscout v2 as
      // their primary source — the v2 read below is the real answer,
      // not a fallback. A null v2 result (page failed, or the bounded
      // token walk found nothing) is inconclusive, so the history is
      // unavailable rather than a false "no transactions".
      if (blockscoutV2Base !== undefined) {
        const v2 = await fetchBlockscoutV2(action, address, limit, contract);
        if (v2 !== null) return v2;
        return {
          status: 'unavailable',
          reason: `History could not be loaded for ${config.chainName} right now — its indexer did not answer, so only the balance shows here.`,
        };
      }
      return {
        status: 'unavailable',
        // Fix-all Lane H, item 6: the remaining chains stay
        // balance-only — no keyless indexer covers them — so the
        // reason says so, and that the balance still loads. Shown
        // as-is by humanReasonMessage. (Gnosis left this set
        // 2026-11-28: gnosisscan.io answers keyless. Nine
        // explorer-only chains left it 2026-12-01: their Blockscout
        // v2 address lists are the primary source — see
        // V2_PRIMARY_HISTORY_CHAINS above. Mode and Hemi stay here:
        // Mode's explorer API was down (503) and Hemi's Blockscout
        // 404s every /addresses/ route, both probed 2026-12-01.)
        // Payment-chain allowlist lane (2026-12-04): BSC names the
        // NodeReal setup and Base the Ankr setup instead — their
        // indexers are keyed, not absent.
        reason:
          config.chain === 'bsc'
            ? NODEREAL_NOT_CONFIGURED_REASON
            : config.chain === 'base'
              ? ANKR_NOT_CONFIGURED_REASON
              : `History is not connected for ${config.chainName} yet — no keyless indexer covers this chain, so only the balance shows here.`,
      };
    }
    // Lane B L3: no RPC health gate here. History reads come from
    // the indexer, not the RPC — a dead RPC must not hide history
    // the indexer can still serve. The balance path keeps its gate.
    // The primary Etherscan-compatible read, extracted so the v2
    // fallback below can run when it errors — a primary 'ok' (rows
    // or an empty list) is never second-guessed.
    const fetchEtherscanCompatible = async (): Promise<
      AdapterResult<AdapterTx[]>
    > => {
      // A history base URL may already carry a query string (Linea's
      // Etherscan V2 base carries ?chainid=59144): join with '&' then,
      // '?' otherwise. A second '?' would make the whole query one
      // opaque parameter and Etherscan would ignore the txlist module.
      const separator = historyBaseUrl.includes('?') ? '&' : '?';
      const operation = action === 'tokentx' ? 'getTokenHistory' : 'getHistory';
      const contractParam =
        contract !== undefined ? `&contractaddress=${contract}` : '';
      const url =
        `${historyBaseUrl}${separator}module=account&action=${action}` +
        `&address=${normalized}${contractParam}&page=1&offset=${limit}&sort=desc`;
      // Merge lane (2026-11-24): Etherscan V2's keyless tier allows 1
      // request per 5 s per IP, and answers NOTOK "Missing/Invalid API
      // Key" inside the window — the same message as a missing key, so
      // it looks like keyless access ended when it did not (proven live:
      // a quiet call without any apikey parameter returns status 1 with
      // real transactions). The app fires the history refresh twice in
      // quick succession (boot + page), so the second Linea call lands
      // inside the window, and the store's request counter discards the
      // first (good) result — the page ends on "No transactions yet".
      // One retry after 6 s clears the window; a second NOTOK is
      // returned as the error, as before. No key is used or needed.
      let raw: unknown;
      for (let attempt = 1; ; attempt += 1) {
        try {
          raw = await readJson(url, `${config.chain}.${operation}`);
        } catch (error: unknown) {
          return toAdapterError(error);
        }
        // The quota signal is in `result`, not `message`: Etherscan
        // answers { status: '0', message: 'NOTOK', result:
        // 'Missing/Invalid API Key' } inside the 5 s window. (isRecord
        // narrows `raw` first — it is still `unknown` here.)
        const quotaHit =
          historySource === 'etherscan-v2' &&
          attempt === 1 &&
          isRecord(raw) &&
          raw['status'] !== '1' &&
          ((typeof raw['message'] === 'string' &&
            raw['message'].includes('Missing/Invalid API Key')) ||
            (typeof raw['result'] === 'string' &&
              raw['result'].includes('Missing/Invalid API Key')));
        if (!quotaHit) break;
        await new Promise((resolve) => setTimeout(resolve, 6000));
      }
      if (!isRecord(raw)) {
        return { status: 'error', reason: 'Invalid response: expected an object' };
      }
      if (raw['status'] !== '1') {
        const message = typeof raw['message'] === 'string' ? raw['message'] : '';
        if (message.includes('No transactions found')) {
          return { status: 'ok', data: [], source: historySource, fetchedAt: Date.now() };
        }
        return { status: 'error', reason: message || 'History request failed' };
      }
      if (!Array.isArray(raw['result']) || raw['result'].length > HISTORY_PAGE_MAX) {
        return { status: 'error', reason: 'Invalid response: expected a result list' };
      }
      const lower = normalized.toLowerCase();
      const txs: AdapterTx[] = [];
      for (const entry of raw['result']) {
        // 1A-F40: strict, like the v2 parser and parseEthTx — a
        // malformed entry fails the whole page instead of rendering
        // a phantom row (empty hash, zero amount, an explorer link
        // to .../tx/ with no hash). `to` may be empty (contract
        // creation); hash/from/value may not, and the value must be
        // a digit string.
        if (!isRecord(entry)) {
          return { status: 'error', reason: 'Invalid response: malformed transaction entry' };
        }
        const hash = typeof entry['hash'] === 'string' ? entry['hash'] : '';
        const fromRaw = typeof entry['from'] === 'string' ? entry['from'] : '';
        const toRaw = typeof entry['to'] === 'string' ? entry['to'] : '';
        const value = typeof entry['value'] === 'string' ? entry['value'] : '';
        if (hash === '' || fromRaw === '' || !isHistoryAmount(value)) {
          return { status: 'error', reason: 'Invalid response: malformed transaction entry' };
        }
        const from = fromRaw.toLowerCase();
        const to = toRaw.toLowerCase();
        const timeStampMs = historySecondsMs(entry['timeStamp']);
        const receiptStatus = entry['txreceipt_status'];
        const isError = entry['isError'];
        const failed = receiptStatus === '0' || isError === '1';
        const fromSelf = from === lower;
        const toSelf = to === lower;
        const tokenInfo =
          action === 'tokentx'
            ? historyToken(entry['tokenSymbol'], entry['tokenDecimal'])
            : undefined;
        txs.push({
          hash,
          chain: config.chain,
          networkId,
          direction: fromSelf && toSelf ? 'self' : fromSelf ? 'out' : 'in',
          amountBaseUnits: value,
          counterparty:
            fromSelf && toSelf ? null : fromSelf ? toRaw || null : fromRaw || null,
          timestamp: timeStampMs,
          status: failed ? 'failed' : 'confirmed',
          explorerUrl:
            historyExplorerBase !== undefined
              ? `${historyExplorerBase}/tx/${encodeURIComponent(hash)}`
              : null,
          // A tokentx entry names its token; the amount is in that
          // token's smallest units, so the row carries the token with it.
          ...(tokenInfo !== undefined
            ? { token: tokenInfo }
            : {}),
          // A4: actual recipient, and for tokentx the actual
          // contract the entry names (absent field = unknown,
          // never stamped from the query here).
          recipient: toRaw || null,
          ...(action === 'tokentx'
            ? typeof entry['contractAddress'] === 'string' &&
              entry['contractAddress'] !== ''
              ? { tokenContract: entry['contractAddress'] }
              : {}
            : { tokenContract: null }),
        });
      }
      return { status: 'ok', data: txs, source: historySource, fetchedAt: Date.now() };
    };
    const primary = await fetchEtherscanCompatible();
    if (primary.status !== 'error') return primary;
    // Item 2 ("does not retry a terminal 404"): a terminal primary
    // error is the indexer's settled answer, not a reason to try
    // another endpoint. Only transient failures fall back — the same
    // signals withRetry retries on (429 / 5xx / timeouts / network
    // errors, per classifyRetryableError), plus a rate-limit message
    // in the body. toAdapterError keeps the thrown message verbatim
    // as the reason, so the reason string carries the signal.
    const transient =
      /^(HTTP (?:429|502|503|504)|Network error: )/.test(primary.reason) ||
      /rate limit/i.test(primary.reason);
    if (!transient) return primary;
    return (
      await fetchBlockscoutV2(action, address, limit, contract)
    ) ?? primary;
  };

  const getHistory = async (
    address: string,
    limit = 20,
  ): Promise<AdapterResult<AdapterTx[]>> =>
    fetchAccountTransactions('txlist', address, limit);

  // Watch-only display programme: the transfers of one token
  // (Etherscan-compatible `tokentx`, same host as txlist), so the
  // asset-detail token route can show real history.
  const getTokenHistory = async (
    contract: string,
    address: string,
    limit = 20,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    if (!isAddress(contract)) {
      return { status: 'error', reason: 'Invalid token contract address' };
    }
    return fetchAccountTransactions('tokentx', address, limit, contract);
  };

  // B2: one page of history for the payer's deep scan. Only the
  // keyed sources paginate — Ankr (Base, pageToken) and NodeReal
  // (BSC, pageKey per direction). Every other chain has no paginating
  // source, so the page call reports unavailable and the caller falls
  // back to the single getHistory/getTokenHistory fetch. The keyed
  // routing mirrors fetchAccountTransactions above exactly (same
  // !historyBaseUrl gate, same chain/key order); a chain whose key
  // is not configured never reaches this method — see
  // pagedHistorySupported below, which leaves the methods undefined
  // there instead of reporting unavailable on every page.
  const fetchAccountTransactionsPage = async (
    action: 'txlist' | 'tokentx',
    address: string,
    limit: number,
    cursor?: string,
    contract?: string,
  ): Promise<AdapterResult<HistoryPage>> => {
    const normalized = normalizeEvmAddress(address);
    if (!isAddress(normalized)) {
      return { status: 'error', reason: invalidEvmAddressReason(config.chain) };
    }
    if (!historyBaseUrl) {
      if (config.chain === 'bsc' && historyNodeRealApiKey !== undefined) {
        return contract === undefined
          ? await fetchNodeRealHistoryPage(
              historyNodeRealApiKey,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
              cursor,
            )
          : await fetchNodeRealTokenHistoryPage(
              historyNodeRealApiKey,
              contract,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
              cursor,
            );
      }
      if (historyAnkrApiKey !== undefined && ankrBlockchain !== null) {
        return contract === undefined
          ? await fetchAnkrHistoryPage(
              historyAnkrApiKey,
              ankrBlockchain,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
              cursor,
            )
          : await fetchAnkrTokenHistoryPage(
              historyAnkrApiKey,
              ankrBlockchain,
              contract,
              address,
              limit,
              config.chain,
              networkId,
              transport,
              historyExplorerBase,
              cursor,
            );
      }
    }
    return {
      status: 'unavailable',
      reason: `Paged history is not available for ${config.chainName} — this chain has no paginating history source.`,
    };
  };

  const getHistoryPage = async (
    address: string,
    limit = 20,
    cursor?: string,
  ): Promise<AdapterResult<HistoryPage>> =>
    fetchAccountTransactionsPage('txlist', address, limit, cursor);

  const getTokenHistoryPage = async (
    contract: string,
    address: string,
    limit = 20,
    cursor?: string,
  ): Promise<AdapterResult<HistoryPage>> => {
    if (!isAddress(contract)) {
      return { status: 'error', reason: 'Invalid token contract address' };
    }
    return fetchAccountTransactionsPage(
      'tokentx',
      address,
      limit,
      cursor,
      contract,
    );
  };

  // B2: paged history exists only where a keyed source paginates
  // (NodeReal on BSC, Ankr on Base) and the key is configured. An
  // unkeyed chain leaves the methods undefined so the tracker falls
  // back to the single-page fetch instead of failing the deep scan
  // with an unavailable on every page.
  const pagedHistorySupported =
    historyBaseUrl === undefined &&
    ((config.chain === 'bsc' && historyNodeRealApiKey !== undefined) ||
      (historyAnkrApiKey !== undefined && ankrBlockchain !== null));

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> => {
    try {
      const { value: gasPrice, source } = await runOnHealthyClient(
        async (client) => {
          const gasPrice = await client.getGasPrice();
          // A zero gas price is never a fee: it would never confirm,
          // and it means the read failed or the RPC lied. Fail this
          // endpoint so the next one is tried; if every endpoint
          // reports zero, the estimate is unavailable, never 0.
          if (gasPrice === 0n) {
            throw new Error(
              'Gas price is zero: the network reported a 0 gas price.',
            );
          }
          return gasPrice;
        },
      );
      return {
        status: 'ok',
        data: {
          chain: config.chain,
          networkId,
          feeBaseUnits: (gasPrice * 21000n).toString(),
          unit: 'wei',
          note: 'Native-transfer estimate at current gas price, 21000 gas; not a final fee',
          source,
          fetchedAt: Date.now(),
        },
        source,
        fetchedAt: Date.now(),
      };
    } catch (error: unknown) {
      return toAdapterError(error);
    }
  };

  // P2-A, M2: live fee data for the Slow / Standard / Fast tiers.
  // estimateFeesPerGas reads the chain's fee market (eth_feeHistory
  // + priority-fee estimation) on the same healthy client the flat
  // fee uses. A chain without EIP-1559 fees throws there, so fall
  // back to the gas price as the max fee with a zero priority fee —
  // the tier still varies a real number, and the priority row is
  // omitted downstream rather than shown as a fake 0. A zero max fee
  // from either read is rejected (a 0 Gwei fee would never confirm):
  // the endpoint is retried, and if every endpoint reports zero the
  // tiers are unavailable, never zero. On OP-stack chains the L1
  // data fee is read from the GasPriceOracle on the same healthy
  // client and added to the tier totals downstream (fee-tiers.ts);
  // when the oracle cannot be read on any endpoint the tiers still
  // return with l1FeeUnavailable set, so the UI can say the L1 fee
  // is not included instead of implying the L2-only total is the
  // whole fee. Both reads failing means the tiers are unavailable,
  // never guessed.
  const estimateFeeTiers = async (): Promise<
    AdapterResult<FeeTierData>
  > => {
    try {
      const { value, source } = await runOnHealthyClient(async (client) => {
        let fees: {
          maxFeePerGas: bigint;
          maxPriorityFeePerGas: bigint;
        };
        try {
          fees = await client.estimateFeesPerGas();
        } catch {
          const gasPrice = await client.getGasPrice();
          fees = { maxFeePerGas: gasPrice, maxPriorityFeePerGas: 0n };
        }
        if (fees.maxFeePerGas === 0n) {
          throw new Error(
            'Max fee per gas is zero: the network reported a 0 gas price.',
          );
        }
        return {
          maxFeePerGasWei: fees.maxFeePerGas.toString(),
          maxPriorityFeePerGasWei: fees.maxPriorityFeePerGas.toString(),
        };
      });
      const data: FeeTierData = {
        chain: config.chain,
        networkId,
        maxFeePerGasWei: value.maxFeePerGasWei,
        maxPriorityFeePerGasWei: value.maxPriorityFeePerGasWei,
      };
      if (OP_STACK_CHAIN_IDS.has(evmChainId)) {
        try {
          const { value: l1 } = await runOnHealthyClient((client) =>
            estimateL1Fees(
              client,
              BigInt(value.maxFeePerGasWei),
              BigInt(value.maxPriorityFeePerGasWei),
            ),
          );
          data.l1FeeNativeWei = l1.native;
          data.l1FeeTokenWei = l1.token;
        } catch {
          data.l1FeeUnavailable = true;
        }
      }
      return {
        status: 'ok',
        data,
        source,
        fetchedAt: Date.now(),
      };
    } catch (error: unknown) {
      return toAdapterError(error);
    }
  };

  // Lane 3 (refuel deposit): gas for one payable contract call —
  // eth_estimateGas for the exact call (sender, target, value,
  // calldata) the wallet is about to sign, on the same healthy
  // client the fee and nonce reads use. A zero estimate is never a
  // limit: it would never confirm, so it fails the endpoint like a
  // zero gas price does. A failed estimate is an error result, never
  // a guessed limit — the caller decides the fallback and says so.
  const estimateCallGas = async (input: {
    from: string;
    to: string;
    valueBaseUnits: string;
    data: string;
  }): Promise<AdapterResult<CallGasEstimate>> => {
    const from = normalizeEvmAddress(input.from);
    const to = normalizeEvmAddress(input.to);
    if (!isAddress(from) || !isAddress(to)) {
      return { status: 'error', reason: invalidEvmAddressReason(config.chain) };
    }
    if (
      !/^[0-9]+$/.test(input.valueBaseUnits) ||
      !/^0x[0-9a-fA-F]*$/.test(input.data)
    ) {
      return { status: 'error', reason: 'Invalid contract-call input' };
    }
    try {
      const { value: gas, source } = await runOnHealthyClient((client) =>
        client.estimateGas({
          account: getAddress(from),
          to: getAddress(to),
          value: BigInt(input.valueBaseUnits),
          data: input.data as `0x${string}`,
        }),
      );
      if (gas === 0n) {
        throw new Error(
          'Gas estimate is zero: the network reported a 0 gas estimate.',
        );
      }
      return {
        status: 'ok',
        data: { gasLimitBaseUnits: gas.toString() },
        source,
        fetchedAt: Date.now(),
      };
    } catch (error: unknown) {
      return toAdapterError(error);
    }
  };

  // W-02: deployed code at an address (eth_getCode), on the same
  // healthy client the fee and nonce reads use. '0x' means an
  // externally owned account; anything longer means a contract. A
  // failed read is an error result, never a guessed '0x' — the
  // caller treats an unknown recipient as an EOA only for the
  // fallback path and says so.
  const getCode = async (
    address: string,
  ): Promise<AdapterResult<{ code: string }>> => {
    const normalized = normalizeEvmAddress(address);
    if (!isAddress(normalized)) {
      return { status: 'error', reason: invalidEvmAddressReason(config.chain) };
    }
    try {
      const { value: code, source } = await runOnHealthyClient((client) =>
        client.getCode({ address: getAddress(normalized) }),
      );
      return {
        status: 'ok',
        data: { code: code ?? '0x' },
        source,
        fetchedAt: Date.now(),
      };
    } catch (error: unknown) {
      return toAdapterError(error);
    }
  };

  const getTxInputs = async (
    address: string,
  ): Promise<AdapterResult<TxInput>> => {
    const normalized = normalizeEvmAddress(address);
    if (!isAddress(normalized)) {
      return { status: 'error', reason: invalidEvmAddressReason(config.chain) };
    }
    try {
      const { value: nonce, source } = await runOnHealthyClient((client) =>
        // 'pending' counts transactions already in the mempool: with
        // the default 'latest' a second send made while the first is
        // still pending reuses its nonce and replaces it (A-4).
        client.getTransactionCount({
          address: getAddress(normalized),
          blockTag: 'pending',
        }),
      );
      return {
        status: 'ok',
        data: { kind: 'nonce', nonce },
        source,
        fetchedAt: Date.now(),
      };
    } catch (error: unknown) {
      return toAdapterError(error);
    }
  };

  // Mainnet broadcast (owner order 2026-11-29, send-fix Lane D):
  // submits the signed raw transaction through the adapter's own
  // failover clients — runOnHealthyClient checks chain identity per
  // endpoint before the submit, and the endpoint loop is the failover
  // (a dead primary falls through to the backup). An injected
  // override (devnet Sepolia, tests) still wins. Nothing is retried
  // here beyond that loop: one submit per endpoint. A resubmit of
  // the identical signed payload cannot double-spend — same nonce,
  // same hash — so an endpoint that accepted the transaction but lost
  // the acknowledgement is safe to follow with the next endpoint.
  const broadcast: ChainAdapter['broadcast'] =
    overrides.broadcast ??
    (async (signedTx: unknown): Promise<BroadcastResult> => {
      if (
        typeof signedTx !== 'string' ||
        !/^0x[0-9a-fA-F]+$/.test(signedTx) ||
        signedTx.length % 2 !== 0
      ) {
        throw new Error('Invalid signed transaction: expected 0x hex.');
      }
      const { value: txHash } = await runOnHealthyClient(
        (client) =>
          client.sendRawTransaction({
            serializedTransaction: signedTx as `0x${string}`,
          }),
        { preserveUnknownOutcome: true },
      );
      return {
        txHash,
        explorerUrl:
          historyExplorerBase !== undefined
            ? `${historyExplorerBase}/tx/${encodeURIComponent(txHash)}`
            : null,
      };
    });

  return {
    chain: config.chain,
    networkId,
    getBalance,
    getHistory,
    getTokenHistory,
    ...(pagedHistorySupported ? { getHistoryPage, getTokenHistoryPage } : {}),
    estimateFee,
    estimateFeeTiers,
    estimateCallGas,
    getCode,
    getTxInputs,
    broadcast,
  };
}
