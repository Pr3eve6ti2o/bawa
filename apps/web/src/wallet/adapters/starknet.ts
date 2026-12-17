/**
 * Starknet adapter (payment-chain allowlist expansion, 2026-12-04).
 *
 * History only, over Starkscan's keyless JSON-RPC
 * (https://starkscan.co/rpc/v0_10/SN_MAIN) — probed live 2026-12-04
 * (programme record probe-starknet.md): `starknet_getEvents` returns
 * real Transfer events for a funded address, repeatedly (8/8 calls
 * HTTP 200, zero 429s), with cursor pagination and CORS `*`
 * (browser-usable). No other keyless source answered (Starkscan REST
 * 401, Voyager 403, Blast dead, Ankr 403, Alchemy demo 429, dRPC/1RPC
 * method unavailable, feeder gateway 404).
 *
 * CSP: https://starkscan.co is pinned in the connect-src
 * (apps/web/src/app/security-headers.ts, 211 pinned origins) —
 * without it the browser refuses the fetch before any request is
 * sent and the payer watch fails every poll with a network error
 * (caught live in the payer-page demo, 2026-12-04: every poll
 * failed while curl from the same machine returned 200).
 *
 * On Starknet there is no separate "native transfer": STRK and ETH
 * are themselves token contracts and every transfer is a Transfer
 * event emitted by a token contract. So:
 * - getHistory(address) reads the STRK contract's Transfer events
 *   (the native coin's history).
 * - getTokenHistory(contract, address) reads that contract's events.
 * Both query from=X and to=X via the `keys` filter (two getEvents
 * per poll) and dedupe on (transaction_hash, event_index).
 *
 * The `keys` filter MUST be nested lists — [[selector], [address]]
 * for from=X, [[selector], [], [address]] for to=X — per the
 * Starknet JSON-RPC spec (each element is the list of allowed
 * values for that key position; an empty list means any). The flat
 * forms ([selector, address] / [selector, [], address]) are
 * rejected by Starkscan's upstream with -32602 ("Starknet RPC
 * upstream rejected the request") while the nested forms return
 * events — verified live 2026-12-04: flat-from and flat-to both
 * -32602, nested-from and nested-to both 10 events on the same
 * window. The payer-page demo caught this: every poll's to-query
 * -32602d, so incoming transfers were never returned.
 *
 * Addresses/values in events are unpadded felts: matching is numeric
 * (BigInt), never string equality. Values are u256 [low, high].
 * Timestamps are NOT in the event: one `starknet_getBlockWithTxHashes`
 * per distinct block supplies them (cached per adapter instance; a
 * failed timestamp fetch leaves timestamp null, never hides the
 * transfer).
 *
 * Rate ceiling: 20 history reads/min per IP (x-ratelimit-limit: 20,
 * policy rpc_read_history;w=60). A single-token payment page polling
 * every 30 s needs ~4 history reads/min — inside the ceiling. The
 * payer page polls Starknet every 10 s (STARKNET_PAYMENT_POLL_INTERVAL_MS
 * in wallet/payment-pages.ts — the adapter makes two queries per poll,
 * from=X and to=X, so 10 s polling is 12/min, a safe margin inside the
 * ceiling); the honest "couldn't check" state (the S6-04 pattern) still
 * applies when the window is exhausted, and the payment is still
 * detected on the polls that succeed. The daily keyless budget is
 * unproven (no credits-remaining header) — see the probe report.
 *
 * Balance / fee-quote / tx-inputs are NOT connected: no keyless
 * balance source is wired for Starknet, and the capability registry
 * keeps balance blocked — they report 'unavailable', never a faked
 * number. Broadcast stays disabled (createDisabledBroadcast): the
 * Starknet receive address is a counterfactual Argent proxy and send
 * is blocked (see STARKNET_RECEIVE_ONLY_WARNING in
 * wallet/payment-links.ts).
 */
import {
  createDisabledBroadcast,
  endpointHost,
  httpFetchTransport,
  resolveEndpoints,
  toAdapterError,
  unavailableResult,
  type AdapterBalance,
  type AdapterResult,
  type AdapterTx,
  type ChainAdapter,
  type EndpointList,
  type FeeEstimate,
  type FetchTransport,
  type TxInput,
} from './types';
import { isRecord } from '../guards';
import { isValidStarknetAddress } from '../../engine/starknet-derive';
import { DEFAULT_TOKENS } from '../tokens';
import { withRetry } from '../retry';

const NETWORK_ID = 'starknet:SN_MAIN';
const PRIMARY_URL = 'https://starkscan.co/rpc/v0_10/SN_MAIN';
const PRIMARY_SOURCE = 'starkscan-rpc';
/**
 * Iteration 30 (2026-12-16, probed live): STRK balanceOf over
 * starknet_call. PublicNode answers keyless with CORS * and
 * agrees with Starkscan on totalSupply, decimals (18) and a
 * funded balance; an unfunded account answers [0x0, 0x0], a
 * genuine zero. dRPC does not serve starknet_call.
 */
const BALANCE_URL = 'https://starknet-rpc.publicnode.com';
const BALANCE_SOURCE = 'starknet-publicnode';
/** balanceOf selector (starknet_keccak of "balanceOf"). */
const BALANCE_OF_SELECTOR =
  '0x2e4263afad30923c891518314c3c95dbe830a16874e8abc5777a9a20b54c76e';
const STRK_DECIMALS = 18;
/** Chain id the identity check pins (starknet_chainId, probed live). */
const MAINNET_CHAIN_ID = '0x534e5f4d41494e';
/** ERC-20 Transfer selector (keccak of "Transfer(address,address,uint256)"). */
const TRANSFER_SELECTOR =
  '0x99cd8bde557814842a3121e8ddfd433a539b8c9f14bf31ebf108d12e6196e9';
/** STRK token contract — the native coin's history source. */
const STRK_CONTRACT =
  '0x04718f5a0fc34cc1af16a1cdee98ffb20c31f5cd61d6ab07201858f4287c938d';
/** Block window per history call (the probe's proven range). */
const HISTORY_BLOCK_WINDOW = 100;
/** Events per getEvents page (the probe's proven chunk). */
const HISTORY_CHUNK_SIZE = 10;
/** Iter37: page cap per direction. Limit clamps to 100 and a page
 * carries 10 events, so 40 pages scans 400 events — generous slack
 * for rejected or duplicate rows, while a repeated continuation
 * token or endless duplicate pages settle as an honest error
 * instead of paging forever. */
const HISTORY_MAX_PAGES = 40;
const EXPLORER_BASE = 'https://starkscan.co';

/** u256 [low, high] felts to a base-unit digit string. */
export function parseStarknetBalance(raw: unknown): string | null {
  if (!isRecord(raw) || raw['error'] !== undefined) return null;
  const result = raw['result'];
  if (!Array.isArray(result) || result.length !== 2) return null;
  const [low, high] = result as unknown[];
  const felt = (value: unknown): bigint | null =>
    // Iter41: a felt is at most 64 hex digits; bound the
    // string before converting, as in tryBigInt.
    typeof value === 'string' &&
    value.length <= 66 &&
    /^0x[0-9a-fA-F]+$/.test(value)
      ? BigInt(value)
      : null;
  const lowValue = felt(low);
  const highValue = felt(high);
  if (lowValue === null || highValue === null) return null;
  if (lowValue >= (1n << 128n) || highValue >= (1n << 128n)) return null;
  return (lowValue + (highValue << 128n)).toString();
}

/** Parse a 0x-hex felt to bigint, or null when it is not one. */
function feltToBigInt(value: unknown): bigint | null {
  // Iter41: felt width bound (see parseStarknetBalance).
  if (
    typeof value !== 'string' ||
    value.length > 66 ||
    !/^0x[0-9a-fA-F]+$/.test(value)
  ) {
    return null;
  }
  try {
    return BigInt(value);
  } catch {
    return null;
  }
}

/** Canonical 0x + 64 hex spelling of a felt value. */
function padFelt(value: bigint): string {
  return `0x${value.toString(16).padStart(64, '0')}`;
}

/** u256 [low, high] data pair to a base-units decimal string, or null. */
function u256ToBaseUnits(data: unknown): string | null {
  if (!Array.isArray(data) || data.length < 2) return null;
  const low = feltToBigInt(data[0]);
  const high = feltToBigInt(data[1]);
  if (low === null || high === null) return null;
  return (low + high * 2n ** 128n).toString();
}

export interface StarknetAdapterOverrides {
  baseUrl?: string;
  transport?: FetchTransport;
  rpcUrls?: EndpointList;
}

/**
 * Builds the Starknet ChainAdapter: STRK balance + history via Starkscan
 * RPC (getEvents, 100-block windows, 10 events per page). Overrides
 * inject a different RPC base URL, fetch transport or endpoint list
 * (tests); defaults are the Starkscan RPC URL and httpFetchTransport.
 * Receive and history only: broadcast stays disabled and send is
 * blocked — the receive address is a counterfactual Argent proxy.
 */
export function createStarknetAdapter(
  overrides: StarknetAdapterOverrides = {},
): ChainAdapter {
  const baseUrl = overrides.baseUrl ?? PRIMARY_URL;
  const transport = overrides.transport ?? httpFetchTransport;
  const post = (url: string, method: string, params: unknown[]): Promise<unknown> =>
    transport.request(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }),
    });
  const labelForEndpoint = (url: string): string => {
    if (url === PRIMARY_URL) return PRIMARY_SOURCE;
    return endpointHost(url);
  };
  const resolveRpcUrls = (): string[] =>
    resolveEndpoints(overrides.rpcUrls, [baseUrl]);
  const rpc = (
    method: string,
    params: unknown[],
    operation: string,
  ): Promise<{ raw: unknown; source: string }> =>
    withRetry(
      async () => {
        let lastError: unknown = new Error('No Starknet endpoints configured.');
        for (const url of resolveRpcUrls()) {
          let raw: unknown;
          try {
            raw = await post(url, method, params);
          } catch (error: unknown) {
            lastError = error;
            continue;
          }
          if (isRecord(raw) && isRecord(raw['error'])) {
            lastError = new Error(
              typeof raw['error']['message'] === 'string'
                ? raw['error']['message']
                : 'RPC error',
            );
            continue;
          }
          return { raw, source: labelForEndpoint(url) };
        }
        throw lastError;
      },
      { operation },
    );

  let identityChecked = false;

  const requireMainnet = async (): Promise<AdapterResult<never> | null> => {
    if (identityChecked) return null;
    let raw: unknown;
    try {
      ({ raw } = await rpc('starknet_chainId', [], 'starknet.identity'));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    if (!isRecord(raw) || raw['result'] !== MAINNET_CHAIN_ID) {
      const message =
        isRecord(raw) && isRecord(raw['error']) && typeof raw['error']['message'] === 'string'
          ? raw['error']['message']
          : 'Starknet chainId is not SN_MAIN.';
      return { status: 'error', reason: `Network identity check failed: ${message}` };
    }
    identityChecked = true;
    return null;
  };

  const checkAddress = async (
    address: string,
  ): Promise<AdapterResult<never> | null> => {
    if (!isValidStarknetAddress(address)) {
      return { status: 'error', reason: 'Invalid Starknet address' };
    }
    return requireMainnet();
  };

  const rpcErrorMessage = (raw: unknown): string | null => {
    if (isRecord(raw) && isRecord(raw['error'])) {
      const message =
        typeof raw['error']['message'] === 'string' ? raw['error']['message'] : 'RPC error';
      return message;
    }
    return null;
  };

  /** Block-number -> timestamp ms, cached per instance (one light read per block). */
  const BLOCK_TIMESTAMP_CACHE_MAX = 1_000;
  const blockTimestamps = new Map<number, number>();
  const blockTimestamp = async (blockNumber: number): Promise<number | null> => {
    const cached = blockTimestamps.get(blockNumber);
    if (cached !== undefined) return cached;
    let raw: unknown;
    try {
      ({ raw } = await rpc(
        'starknet_getBlockWithTxHashes',
        [{ block_number: blockNumber }],
        'starknet.getBlockTimestamp',
      ));
    } catch {
      return null;
    }
    if (rpcErrorMessage(raw) !== null) return null;
    const result = isRecord(raw) ? raw['result'] : null;
    const timestamp =
      result !== null && isRecord(result) && typeof result['timestamp'] === 'number'
        ? result['timestamp']
        : null;
    if (timestamp === null) return null;
    const ms = timestamp * 1000;
    // R46 (Lane D2): the cache is bounded — a long watch keeps adding
    // distinct blocks, so the oldest entry is evicted past the cap
    // (Map keeps insertion order).
    if (blockTimestamps.size >= BLOCK_TIMESTAMP_CACHE_MAX) {
      const oldest = blockTimestamps.keys().next().value;
      if (oldest !== undefined) blockTimestamps.delete(oldest);
    }
    blockTimestamps.set(blockNumber, ms);
    return ms;
  };

  /**
   * One Transfer event -> AdapterTx, or null when the event is not a
   * transfer for the watched address. Direction and counterparty are
   * matched numerically (unpadded felts); the amount is the u256
   * [low, high] pair. Status is 'confirmed': getEvents returns events
   * from accepted blocks (the SOL precedent — in a block means
   * confirmed), and no Starknet confirmation-policy view exists, so
   * the adapter status is the documented payment fallback (see
   * wallet/payment-confirmation.ts).
   */
  function transferTx(
    event: unknown,
    watched: bigint,
    contract: string,
    withToken: boolean,
  ): { tx: AdapterTx; blockNumber: number; eventIndex: number } | null {
    if (!isRecord(event)) return null;
    const keys = Array.isArray(event['keys']) ? event['keys'] : null;
    const data = event['data'];
    if (keys === null || keys.length < 3) return null;
    const from = feltToBigInt(keys[1]);
    const to = feltToBigInt(keys[2]);
    if (from === null || to === null) return null;
    const amountBaseUnits = u256ToBaseUnits(data);
    if (amountBaseUnits === null) return null;
    const hash = typeof event['transaction_hash'] === 'string' ? event['transaction_hash'] : '';
    const blockNumber =
      typeof event['block_number'] === 'number' ? event['block_number'] : null;
    const eventIndex =
      typeof event['event_index'] === 'number' ? event['event_index'] : 0;
    if (hash === '' || blockNumber === null) return null;
    const isOut = from === watched;
    const isIn = to === watched;
    if (!isOut && !isIn) return null;
    const tx: AdapterTx = {
      hash,
      chain: 'starknet',
      networkId: NETWORK_ID,
      direction: isOut && isIn ? 'self' : isOut ? 'out' : 'in',
      amountBaseUnits,
      // R46 (Lane D2): a self-transfer names no counterparty — the
      // watched address is both sides (the TON adapter's precedent).
      counterparty: isOut && isIn ? null : padFelt(isOut ? to : from),
      timestamp: null,
      status: 'confirmed',
      explorerUrl: `${EXPLORER_BASE}/tx/${encodeURIComponent(hash)}`,
    };
    if (withToken) {
      const known = DEFAULT_TOKENS.find(
        (token) =>
          token.chain === 'starknet' &&
          token.contract.toLowerCase() === contract.toLowerCase(),
      );
      if (known !== undefined) {
        tx.token = { symbol: known.symbol, decimals: known.decimals };
      }
    }
    // The block + index ride alongside the tx for the caller's
    // newest-first sort — never attached to the AdapterTx itself.
    return { tx, blockNumber, eventIndex };
  }

  /**
   * Transfer events for one address on one token contract, newest
   * first, up to `limit`. Two getEvents queries (from=X and to=X via
   * the keys filter), each paged by continuation_token, over the
   * latest HISTORY_BLOCK_WINDOW blocks. A self-transfer appears in
   * both queries and is deduped on (hash, event_index). Timestamps
   * are filled per distinct block (cached); a block whose timestamp
   * cannot be read keeps timestamp null.
   */
  const fetchTransferEvents = async (
    contract: string,
    address: string,
    limit: number,
    withToken: boolean,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const watched = feltToBigInt(address);
    if (watched === null) {
      return { status: 'error', reason: 'Invalid Starknet address' };
    }
    let tipRaw: unknown;
    let source = PRIMARY_SOURCE;
    try {
      ({ raw: tipRaw, source } = await rpc('starknet_blockNumber', [], 'starknet.getHistory'));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    const tipErr = rpcErrorMessage(tipRaw);
    if (tipErr !== null) return { status: 'error', reason: tipErr };
    // starknet_blockNumber answers a JSON number, not a hex string
    // (verified live 2026-12-04: {"result":18968962}).
    const tipResult = isRecord(tipRaw) ? tipRaw['result'] : null;
    const tip =
      typeof tipResult === 'number' &&
      Number.isSafeInteger(tipResult) &&
      tipResult >= 0
        ? BigInt(tipResult)
        : feltToBigInt(tipResult);
    if (tip === null || tip > BigInt(Number.MAX_SAFE_INTEGER)) {
      return { status: 'error', reason: 'Invalid response: expected a block number' };
    }
    const tipNumber = Number(tip);
    const fromBlock = Math.max(0, tipNumber - HISTORY_BLOCK_WINDOW + 1);
    const toBlock = tipNumber;
    const seen = new Set<string>();
    const collected: Array<{ tx: AdapterTx; blockNumber: number; eventIndex: number }> = [];
    // One direction query: pages until `limit` events or no more pages.
    const queryDirection = async (keys: unknown[]): Promise<AdapterResult<AdapterTx[]> | null> => {
      let continuation: string | undefined;
      const seenTokens = new Set<string>();
      let pages = 0;
      for (;;) {
        if (pages >= HISTORY_MAX_PAGES) {
          return {
            status: 'error',
            reason: 'Starknet history paging did not finish. Retry may help.',
          };
        }
        pages += 1;
        const params: Record<string, unknown> = {
          from_block: { block_number: fromBlock },
          to_block: { block_number: toBlock },
          address: contract,
          keys,
          chunk_size: HISTORY_CHUNK_SIZE,
        };
        if (continuation !== undefined) params['continuation_token'] = continuation;
        let raw: unknown;
        try {
          ({ raw } = await rpc('starknet_getEvents', [params], 'starknet.getHistory'));
        } catch (error: unknown) {
          return toAdapterError(error);
        }
        const err = rpcErrorMessage(raw);
        if (err !== null) return { status: 'error', reason: err };
        const result = isRecord(raw) ? raw['result'] : null;
        const events =
          result !== null && isRecord(result) && Array.isArray(result['events'])
            ? result['events']
            : null;
        if (events === null) {
          return { status: 'error', reason: 'Invalid response: expected an event list' };
        }
        for (const event of events) {
          const found = transferTx(event, watched, contract, withToken);
          if (found === null) continue;
          const { tx, blockNumber, eventIndex } = found;
          const key = `${tx.hash}:${eventIndex}`;
          if (seen.has(key)) continue;
          seen.add(key);
          collected.push({ tx, blockNumber, eventIndex });
          if (collected.length >= limit) return null;
        }
        const next =
          result !== null && isRecord(result) ? result['continuation_token'] : undefined;
        if (typeof next !== 'string' || next === '') return null;
        if (seenTokens.has(next)) {
          return {
            status: 'error',
            reason: 'Starknet history paging did not finish. Retry may help.',
          };
        }
        seenTokens.add(next);
        continuation = next;
      }
    };
    const outError = await queryDirection([[TRANSFER_SELECTOR], [address]]);
    if (outError !== null) return outError;
    if (collected.length < limit) {
      const inError = await queryDirection([[TRANSFER_SELECTOR], [], [address]]);
      if (inError !== null) return inError;
    }
    // Newest first (the other adapters' order); timestamps per block.
    collected.sort(
      (a, b) => b.blockNumber - a.blockNumber || b.eventIndex - a.eventIndex,
    );
    const sliced = collected.slice(0, limit);
    const blockNumbers = [...new Set(sliced.map((tx) => tx.blockNumber))];
    const stamps = new Map<number, number | null>();
    for (const blockNumber of blockNumbers) {
      stamps.set(blockNumber, await blockTimestamp(blockNumber));
    }
    const txs: AdapterTx[] = sliced.map(({ tx, blockNumber }) => ({
      ...tx,
      timestamp: stamps.get(blockNumber) ?? null,
    }));
    return { status: 'ok', data: txs, source, fetchedAt: Date.now() };
  };

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const blocked = await checkAddress(address);
    if (blocked) return blocked;
    const params = [
      {
        contract_address: STRK_CONTRACT,
        entry_point_selector: BALANCE_OF_SELECTOR,
        calldata: [address],
      },
      'latest',
    ];
    const attempts = [
      { url: BALANCE_URL, source: BALANCE_SOURCE },
      { url: PRIMARY_URL, source: PRIMARY_SOURCE },
    ];
    let lastError: unknown = new Error('No Starknet balance source answered.');
    for (const attempt of attempts) {
      try {
        const raw = await post(attempt.url, 'starknet_call', params);
        const value = parseStarknetBalance(raw);
        if (value !== null) {
          const now = Date.now();
          return {
            status: 'ok',
            data: {
              chain: 'starknet',
              address,
              networkId: NETWORK_ID,
              valueBaseUnits: value,
              decimals: STRK_DECIMALS,
              source: attempt.source,
              fetchedAt: now,
            },
            source: attempt.source,
            fetchedAt: now,
          };
        }
        lastError = new Error(
          rpcErrorMessage(raw) ?? 'Invalid Starknet balance response',
        );
      } catch (error: unknown) {
        lastError = error;
      }
    }
    return { status: 'error', reason: toAdapterError(lastError).reason };
  };

  const getHistory = async (
    address: string,
    limit = 25,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const blocked = await checkAddress(address);
    if (blocked) return blocked;
    const clamped = Math.max(1, Math.min(100, Math.trunc(Number.isNaN(limit) ? 25 : limit)));
    // Native STRK history is the STRK contract's Transfer events.
    return fetchTransferEvents(STRK_CONTRACT, address, clamped, false);
  };

  const getTokenHistory = async (
    contract: string,
    address: string,
    limit = 10,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const blocked = await checkAddress(address);
    if (blocked) return blocked;
    if (!isValidStarknetAddress(contract)) {
      return { status: 'error', reason: 'Invalid Starknet token contract' };
    }
    const clamped = Math.max(1, Math.min(20, Math.trunc(Number.isNaN(limit) ? 10 : limit)));
    return fetchTransferEvents(contract, address, clamped, true);
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> => {
    return unavailableResult('Fee-quote is not connected for Starknet yet.');
  };

  const getTxInputs = async (
    _address: string,
  ): Promise<AdapterResult<TxInput>> => {
    return unavailableResult('Transaction inputs are not connected for Starknet yet.');
  };

  const broadcast = createDisabledBroadcast();

  return {
    chain: 'starknet',
    networkId: NETWORK_ID,
    getBalance,
    getHistory,
    getTokenHistory,
    estimateFee,
    getTxInputs,
    broadcast,
  };
}

// Re-exported for tests: the probe-verified constants (contracts,
// selector, RPC URL, window) so the test pins the live values.
export const STARKNET_HISTORY_RPC_URL = PRIMARY_URL;
export const STARKNET_STRK_CONTRACT = STRK_CONTRACT;
export const STARKNET_TRANSFER_SELECTOR = TRANSFER_SELECTOR;
export const STARKNET_HISTORY_BLOCK_WINDOW = HISTORY_BLOCK_WINDOW;
export const STARKNET_HISTORY_MAX_PAGES = HISTORY_MAX_PAGES;
