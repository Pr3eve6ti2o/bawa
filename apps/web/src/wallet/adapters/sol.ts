/**
 * Solana adapter (token gaps, item 1).
 *
 * Native SOL balance via JSON-RPC getBalance. Primary endpoint is
 * https://solana-rpc.publicnode.com (Lane 1, 2026-11-22: in-page 200,
 * getBalance 2368210 lamports for
 * 4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM, re-confirmed at a later
 * slot with the identical value); fallback is
 * https://solana.publicnode.com (same call, same value).
 * api.mainnet-beta.solana.com is RETIRED: it 403s browser requests
 * ("Access forbidden", re-confirmed for getBalance and getHealth).
 * Chain identity rests on getHealth returning 'ok' plus the mainnet
 * genesis-hash pin (cached per instance). History is built on the same RPC: getSignaturesForAddress
 * plus getTransaction (jsonParsed), with direction and amount from the
 * address's pre/post balance delta and the counterparty from the
 * largest opposite move (L-34). Fee-quote is the protocol
 * constant (5,000 lamports per signature); tx inputs are the live
 * recent blockhash via getLatestBlockhash. Broadcast stays disabled.
 */
import {
  createDisabledBroadcast,
  endpointHost,
  httpFetchTransport,
  resolveEndpoints,
  toAdapterError,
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
import { decodeBase58 } from '../../engine/address-codecs';
import { withRetry } from '../retry';
import { DEFAULT_TOKENS, shortContract } from '../tokens';

const NETWORK_ID = 'solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp';
const PRIMARY_URL = 'https://solana-rpc.publicnode.com';
const FALLBACK_URL = 'https://solana.publicnode.com';
/** Mainnet genesis hash, pinned by the identity check (Lane B L5). */
const MAINNET_GENESIS_HASH = '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d';
/** Bounded concurrency for the per-signature history fetches (Lane B L4). */
const SOL_HISTORY_CONCURRENCY = 6;
const PRIMARY_SOURCE = 'solana-publicnode';
const FALLBACK_SOURCE = 'solana-publicnode-alt';
const DECIMALS = 9;

/**
 * Base fee: 5,000 lamports per signature (Solana fee docs,
 * `lamports_per_signature`). A legacy transfer carries one signature,
 * so a SOL or SPL send costs 5,000 lamports plus, for a new token
 * account, the rent-exempt minimum — never a priority fee.
 */
export const SOL_LAMPORTS_PER_SIGNATURE = 5000;

/** SPL Token account size in bytes (the Account struct). */
export const SOL_TOKEN_ACCOUNT_SIZE = 165;

/**
 * One JSON-RPC call against the Solana endpoints, with the same sweep
 * as the adapter: endpoints in order, JSON-RPC error objects treated
 * as a failure of that endpoint, withRetry bounding the sweep. Throws
 * on failure — the standalone helpers below surface the reason to
 * their caller, which reports it instead of guessing.
 */
async function solanaRpcCall(
  overrides: SolanaAdapterOverrides,
  method: string,
  params: unknown[],
  operation: string,
): Promise<{ raw: unknown; source: string }> {
  const baseUrl = overrides.baseUrl ?? PRIMARY_URL;
  const fallbackUrl = overrides.fallbackUrl ?? FALLBACK_URL;
  const transport = overrides.transport ?? httpFetchTransport;
  const post = (url: string): Promise<unknown> =>
    transport.request(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }),
    });
  const labelForEndpoint = (url: string): string => {
    if (url === PRIMARY_URL) return PRIMARY_SOURCE;
    if (url === FALLBACK_URL) return FALLBACK_SOURCE;
    return endpointHost(url);
  };
  const urls = resolveEndpoints(overrides.rpcUrls, [baseUrl, fallbackUrl]);
  return withRetry(
    async () => {
      let lastError: unknown = new Error('No Solana endpoints configured.');
      for (const url of urls) {
        let raw: unknown;
        try {
          raw = await post(url);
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
}

/**
 * True when the address holds an account on Solana (getAccountInfo
 * returns a value). Used by the SPL send path: a missing recipient
 * token account must be created in the same transaction, funded with
 * the rent-exempt minimum. Throws on RPC failure — a missing answer
 * is not proof the account is missing.
 */
export async function fetchSolanaAccountExists(
  address: string,
  overrides: SolanaAdapterOverrides = {},
): Promise<boolean> {
  const { raw } = await solanaRpcCall(
    overrides,
    'getAccountInfo',
    [address],
    'sol.accountExists',
  );
  const result = isRecord(raw) ? raw['result'] : undefined;
  // getAccountInfo returns { context, value: null | account }.
  return (
    isRecord(result) && result['value'] !== null && result['value'] !== undefined
  );
}

/**
 * Rent-exempt minimum in lamports for an account of `bytes` bytes
 * (getMinimumBalanceForRentExemption). A token account is 165 bytes;
 * live 2026-11-24 on PublicNode that is 1,488,440 lamports — the
 * 2,039,280 figure in older SPL docs is stale. Always read live, never
 * hardcode: the number moves as rent parameters change. Throws on RPC
 * failure or an unusable response.
 */
export async function fetchSolanaMinimumBalanceForRentExemption(
  bytes: number,
  overrides: SolanaAdapterOverrides = {},
): Promise<number> {
  if (!Number.isSafeInteger(bytes) || bytes < 0) {
    throw new Error('Account size must be a non-negative safe integer.');
  }
  const { raw } = await solanaRpcCall(
    overrides,
    'getMinimumBalanceForRentExemption',
    [bytes],
    'sol.rentExemption',
  );
  const value = isRecord(raw) ? raw['result'] : undefined;
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) {
    throw new Error(
      'Invalid response: expected a lamport rent-exemption minimum',
    );
  }
  return value;
}

interface SolanaAdapterOverrides {
  baseUrl?: string;
  fallbackUrl?: string;
  /**
   * Ordered RPC list, or a resolver re-read on every call (the RPC
   * manager). Defaults to [baseUrl, fallbackUrl].
   */
  rpcUrls?: EndpointList;
  /** Injectable transport; defaults to the single-attempt HTTP transport. */
  transport?: FetchTransport;
  /**
   * Devnet overrides (temporary devnet mode): the CAIP-2 network id,
   * the genesis hash the identity check pins, and the explorer base
   * for history links. Unset, the adapter is the mainnet adapter
   * exactly as before — a devnet RPC is refused by the genesis pin.
   */
  networkId?: string;
  expectedGenesisHash?: string;
  explorerBaseUrl?: string;
}


// A Solana address is exactly 32 bytes, base58-encoded — the shared
// decoder (L-34) is the check, not a local alphabet + length guess:
// the old local test accepted any 32–44 base58 chars, including
// strings that decode to 31 or 33 bytes and are not addresses.
function isSolanaAddress(address: string): boolean {
  const decoded = decodeBase58(address);
  return decoded !== null && decoded.length === 32;
}

/**
 * Largest token leg for one address in a getTransaction meta: the
 * per-mint post-minus-pre delta across preTokenBalances /
 * postTokenBalances, for entries owned by the address. Null when no
 * token balance moved. Only the largest leg renders — a swap moves
 * two tokens, and the row shows the larger one. The counterparty is
 * the other owner whose balance for the same mint moved the other
 * way by the most (the sender of an incoming transfer, the
 * recipient of an outgoing one); null when no other owner moved
 * that mint — e.g. a mint, where the counterparty is the programme,
 * not an address.
 */
function largestTokenLeg(
  meta: Record<string, unknown>,
  address: string,
): {
  direction: 'in' | 'out';
  amountBaseUnits: string;
  token: { symbol: string; decimals: number };
  counterparty: string | null;
} | null {
  const pre = Array.isArray(meta['preTokenBalances'])
    ? meta['preTokenBalances']
    : null;
  const post = Array.isArray(meta['postTokenBalances'])
    ? meta['postTokenBalances']
    : null;
  if (pre === null || post === null) return null;
  // Per mint: each owner's net delta (post minus pre) and decimals.
  const byMint = new Map<
    string,
    { net: Map<string, bigint>; decimals: number }
  >();
  const accumulate = (entries: unknown[], side: 'pre' | 'post'): void => {
    for (const entry of entries) {
      if (!isRecord(entry)) continue;
      const owner =
        typeof entry['owner'] === 'string' ? entry['owner'] : null;
      const mint = typeof entry['mint'] === 'string' ? entry['mint'] : null;
      const ui = isRecord(entry['uiTokenAmount'])
        ? entry['uiTokenAmount']
        : null;
      const raw =
        ui !== null && typeof ui['amount'] === 'string' ? ui['amount'] : null;
      const decimals =
        ui !== null && typeof ui['decimals'] === 'number' ? ui['decimals'] : null;
      if (owner === null || mint === null || raw === null || !/^\d+$/.test(raw) || decimals === null) {
        continue;
      }
      const slot = byMint.get(mint) ?? { net: new Map(), decimals };
      const signed = side === 'post' ? BigInt(raw) : -BigInt(raw);
      slot.net.set(owner, (slot.net.get(owner) ?? 0n) + signed);
      slot.decimals = decimals;
      byMint.set(mint, slot);
    }
  };
  accumulate(pre, 'pre');
  accumulate(post, 'post');
  let best: {
    mint: string;
    delta: bigint;
    decimals: number;
    counterparty: string | null;
  } | null = null;
  for (const [mint, slot] of byMint) {
    const delta = slot.net.get(address) ?? 0n;
    if (delta === 0n) continue;
    const size = delta < 0n ? -delta : delta;
    let counterparty: string | null = null;
    let bestOpposite = 0n;
    for (const [owner, net] of slot.net) {
      if (owner === address) continue;
      if ((delta > 0n && net < 0n) || (delta < 0n && net > 0n)) {
        const opposite = net < 0n ? -net : net;
        if (opposite > bestOpposite) {
          bestOpposite = opposite;
          counterparty = owner;
        }
      }
    }
    if (best === null) {
      best = { mint, delta, decimals: slot.decimals, counterparty };
      continue;
    }
    const bestSize = best.delta < 0n ? -best.delta : best.delta;
    if (size > bestSize) {
      best = { mint, delta, decimals: slot.decimals, counterparty };
    }
  }
  if (best === null) return null;
  const known = DEFAULT_TOKENS.find(
    (token) => token.chain === 'sol' && token.contract === best.mint,
  );
  return {
    direction: best.delta > 0n ? 'in' : 'out',
    amountBaseUnits: (best.delta < 0n ? -best.delta : best.delta).toString(),
    token: {
      symbol: known !== undefined ? known.symbol : shortContract(best.mint),
      decimals: best.decimals,
    },
    counterparty: best.counterparty,
  };
}

/**
 * The pubkey string for one jsonParsed accountKeys entry — a bare
 * string, or a { pubkey } record. Null when the entry names no
 * address (an unparsed account, never a counterparty).
 */
function accountKeyPubkey(key: unknown): string | null {
  if (typeof key === 'string') return key;
  if (isRecord(key) && typeof key['pubkey'] === 'string') return key['pubkey'];
  return null;
}

/**
 * Counterparty for a native SOL leg (L-34): the other account whose
 * lamports moved the other way by the most — the sender of an
 * incoming transfer, the recipient of an outgoing one. A fee-only
 * move by the other account still names it (the fee payer is
 * usually the sender); with no opposite move — a self transfer,
 * or a transaction where only our balance moved — the row stays
 * null rather than naming an unrelated account.
 */
function counterpartyForNativeDelta(
  accountKeys: unknown[],
  preBalances: unknown[],
  postBalances: unknown[],
  index: number,
  delta: bigint,
): string | null {
  if (delta === 0n) return null;
  let counterparty: string | null = null;
  let bestOpposite = 0n;
  for (let i = 0; i < accountKeys.length; i += 1) {
    if (i === index) continue;
    const pre = preBalances[i];
    const post = postBalances[i];
    if (typeof pre !== 'number' || typeof post !== 'number') continue;
    const other = BigInt(Math.trunc(post)) - BigInt(Math.trunc(pre));
    if ((delta > 0n && other < 0n) || (delta < 0n && other > 0n)) {
      const size = other < 0n ? -other : other;
      if (size > bestOpposite) {
        const pubkey = accountKeyPubkey(accountKeys[i]);
        if (pubkey !== null) {
          bestOpposite = size;
          counterparty = pubkey;
        }
      }
    }
  }
  return counterparty;
}

/**
 * Parse one getTransaction (jsonParsed) result into an AdapterTx.
 * Direction and amount come from the address's pre/post balance delta
 * in the transaction's meta — the only per-address amounts the RPC
 * reports. Returns null when the shape is unusable (a skipped entry,
 * never a faked one).
 */
function solTx(
  raw: unknown,
  address: string,
  signature: string,
  signatureBlockTime: number,
  networkId: string,
  explorerBaseUrl: string,
): AdapterTx | null {
  // A devnet signature only resolves on the explorer with
  // ?cluster=devnet; a mainnet signature needs no suffix.
  const explorerSuffix =
    networkId === NETWORK_ID ? '' : '?cluster=devnet';
  const explorerUrl = `${explorerBaseUrl}/tx/${encodeURIComponent(signature)}${explorerSuffix}`;
  if (!isRecord(raw) || isRecord(raw['error'])) return null;
  const result = isRecord(raw['result']) ? raw['result'] : null;
  if (result === null) return null;
  const meta = isRecord(result['meta']) ? result['meta'] : null;
  const transaction = isRecord(result['transaction'])
    ? result['transaction']
    : null;
  const message =
    transaction !== null && isRecord(transaction['message'])
      ? transaction['message']
      : null;
  const accountKeys =
    message !== null && Array.isArray(message['accountKeys'])
      ? message['accountKeys']
      : null;
  if (meta === null || accountKeys === null) return null;
  const preBalances = Array.isArray(meta['preBalances'])
    ? meta['preBalances']
    : null;
  const postBalances = Array.isArray(meta['postBalances'])
    ? meta['postBalances']
    : null;
  if (preBalances === null || postBalances === null) return null;
  const index = accountKeys.findIndex(
    (key) => accountKeyPubkey(key) === address,
  );
  if (index === -1) return null;
  const pre = preBalances[index];
  const post = postBalances[index];
  if (typeof pre !== 'number' || typeof post !== 'number') return null;
  const delta = BigInt(Math.trunc(post)) - BigInt(Math.trunc(pre));
  const failed = meta['err'] !== null && meta['err'] !== undefined;
  const blockTime =
    typeof result['blockTime'] === 'number'
      ? result['blockTime']
      : signatureBlockTime;
  // Lane B V2: an SPL transfer moves token, not SOL — the SOL delta
  // is only the fee + rent dust. When the token balances moved, the
  // largest token leg is the transfer; otherwise the SOL delta stands.
  const tokenLeg = largestTokenLeg(meta, address);
  if (tokenLeg !== null) {
    return {
      hash: signature,
      chain: 'sol',
      networkId,
      direction: tokenLeg.direction,
      amountBaseUnits: tokenLeg.amountBaseUnits,
      token: tokenLeg.token,
      counterparty: tokenLeg.counterparty,
      timestamp: Number.isFinite(blockTime) ? blockTime * 1000 : null,
      status: failed ? 'failed' : 'confirmed',
      explorerUrl,
    };
  }
  return {
    hash: signature,
    chain: 'sol',
    networkId,
    direction: delta > 0n ? 'in' : delta < 0n ? 'out' : 'self',
    amountBaseUnits: (delta < 0n ? -delta : delta).toString(),
    counterparty: counterpartyForNativeDelta(
      accountKeys,
      preBalances,
      postBalances,
      index,
      delta,
    ),
    timestamp: Number.isFinite(blockTime) ? blockTime * 1000 : null,
    status: failed ? 'failed' : 'confirmed',
    explorerUrl,
  };
}

export function createSolanaAdapter(
  overrides: SolanaAdapterOverrides = {},
): ChainAdapter {
  const baseUrl = overrides.baseUrl ?? PRIMARY_URL;
  const fallbackUrl = overrides.fallbackUrl ?? FALLBACK_URL;
  const transport = overrides.transport ?? httpFetchTransport;
  // Devnet overrides: unset means the mainnet adapter exactly as
  // before. A devnet registration passes all three, so the identity
  // check pins the devnet genesis hash and history links point at the
  // devnet explorer.
  const networkId = overrides.networkId ?? NETWORK_ID;
  const expectedGenesisHash =
    overrides.expectedGenesisHash ?? MAINNET_GENESIS_HASH;
  const explorerBaseUrl =
    overrides.explorerBaseUrl ?? 'https://explorer.solana.com';
  const networkLabel = overrides.networkId === undefined ? 'mainnet' : 'devnet';
  const post = (url: string, method: string, params: unknown[]): Promise<unknown> =>
    transport.request(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }),
    });
  // Each RPC call tries the endpoints in order — on a transport
  // failure or a JSON-RPC error object — and reports the endpoint that
  // answered (UI/UX fixes, item 19: the list is resolver-supplied, so
  // the RPC manager's list applies without rebuilding the adapter).
  // The withRetry wrapper still bounds the whole sweep.
  const labelForEndpoint = (url: string): string => {
    if (url === PRIMARY_URL) return PRIMARY_SOURCE;
    if (url === FALLBACK_URL) return FALLBACK_SOURCE;
    return endpointHost(url);
  };
  const resolveRpcUrls = (): string[] =>
    resolveEndpoints(overrides.rpcUrls, [baseUrl, fallbackUrl]);
  const rpc = (
    method: string,
    params: unknown[],
    operation: string,
  ): Promise<{ raw: unknown; source: string }> =>
    withRetry(
      async () => {
        let lastError: unknown = new Error('No Solana endpoints configured.');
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

  const requireNetwork = async (): Promise<AdapterResult<never> | null> => {
    if (identityChecked) return null;
    let raw: unknown;
    try {
      ({ raw } = await rpc('getHealth', [], 'sol.identity'));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    if (!isRecord(raw) || raw['result'] !== 'ok') {
      const message =
        isRecord(raw) && isRecord(raw['error']) && typeof raw['error']['message'] === 'string'
          ? raw['error']['message']
          : 'Solana getHealth did not return ok.';
      return { status: 'error', reason: `Network identity check failed: ${message}` };
    }
    // Lane B L5: getHealth alone does not prove the network — a
    // devnet RPC answers 'ok' too. Pin the expected genesis hash, as
    // BTC/LTC pin theirs: a misconfigured RPC pointing at another
    // network is refused. Mainnet is the default; a devnet
    // registration passes its own hash via expectedGenesisHash.
    try {
      ({ raw } = await rpc('getGenesisHash', [], 'sol.identity'));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    if (!isRecord(raw) || raw['result'] !== expectedGenesisHash) {
      return {
        status: 'error',
        reason: `Network identity check failed: Solana genesis hash is not ${networkLabel}.`,
      };
    }
    identityChecked = true;
    return null;
  };

  // Fix-all Lane H, item 12: getBalance/getHistory open identically
  // (address check + mainnet identity + the same RPC-error record
  // shape) — one helper each, so the shape is stated once.
  const checkAddress = async (
    address: string,
  ): Promise<AdapterResult<never> | null> => {
    if (!isSolanaAddress(address)) {
      return { status: 'error', reason: 'Invalid Solana address' };
    }
    return requireNetwork();
  };

  const rpcErrorMessage = (raw: unknown): string | null => {
    if (isRecord(raw) && isRecord(raw['error'])) {
      const message =
        typeof raw['error']['message'] === 'string' ? raw['error']['message'] : 'RPC error';
      return message;
    }
    return null;
  };

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const blocked = await checkAddress(address);
    if (blocked) return blocked;
    let raw: unknown;
    let source = PRIMARY_SOURCE;
    try {
      ({ raw, source } = await rpc('getBalance', [address], 'sol.getBalance'));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    const rpcErr = rpcErrorMessage(raw);
    if (rpcErr !== null) return { status: 'error', reason: rpcErr };
    const result = isRecord(raw) ? raw['result'] : undefined;
    const value = isRecord(result) ? result['value'] : undefined;
    // L-34: the old code stringified whatever the transport handed
    // back. A lamport value is a u64, and the transport parses JSON
    // with response.json() — above MAX_SAFE_INTEGER the double no
    // longer holds the RPC's digits, so String(value) would report
    // a wrong balance. A string value is exact and used verbatim;
    // a number must be a safe non-negative integer, else the
    // balance is an error, never a rounded guess.
    let valueBaseUnits: string;
    if (typeof value === 'string') {
      if (!/^\d+$/.test(value)) {
        return { status: 'error', reason: 'Invalid response: expected a lamport balance' };
      }
      valueBaseUnits = value;
    } else if (typeof value === 'number') {
      if (!Number.isSafeInteger(value) || value < 0) {
        return {
          status: 'error',
          reason: 'Invalid response: lamport balance exceeds safe-integer precision',
        };
      }
      valueBaseUnits = String(value);
    } else {
      return { status: 'error', reason: 'Invalid response: expected a lamport balance' };
    }
    return {
      status: 'ok',
      data: {
        chain: 'sol',
        address,
        networkId,
        valueBaseUnits,
        decimals: DECIMALS,
        source,
        fetchedAt: Date.now(),
      },
      source,
      fetchedAt: Date.now(),
    };
  };

  const getHistory = async (
    address: string,
    limit = 25,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const blocked = await checkAddress(address);
    if (blocked) return blocked;
    let raw: unknown;
    let source = PRIMARY_SOURCE;
    try {
      ({ raw, source } = await rpc(
        'getSignaturesForAddress',
        [address, { limit }],
        'sol.getHistory',
      ));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    const rpcErr = rpcErrorMessage(raw);
    if (rpcErr !== null) return { status: 'error', reason: rpcErr };
    const signatures =
      isRecord(raw) && Array.isArray(raw['result']) ? raw['result'] : null;
    if (signatures === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a signature list',
      };
    }
    // The RPC returns newest first; that order is kept. One unreadable
    // transaction must not hide the rest, so failures are skipped.
    // Lane B L4: the per-signature fetches run concurrently, bounded
    // to SOL_HISTORY_CONCURRENCY in flight — the serial loop cost
    // ~25x the slowest call for one refresh.
    const wanted = signatures.flatMap((entry) => {
      if (!isRecord(entry)) return [];
      const signature =
        typeof entry['signature'] === 'string' ? entry['signature'] : '';
      if (signature === '') return [];
      const blockTime =
        typeof entry['blockTime'] === 'number' ? entry['blockTime'] : NaN;
      return [{ signature, blockTime }];
    });
    const txs: AdapterTx[] = [];
    for (let i = 0; i < wanted.length; i += SOL_HISTORY_CONCURRENCY) {
      const batch = wanted.slice(i, i + SOL_HISTORY_CONCURRENCY);
      const parsed = await Promise.all(
        batch.map(async ({ signature, blockTime }) => {
          let txRaw: unknown;
          try {
            ({ raw: txRaw } = await rpc(
              'getTransaction',
              [
                signature,
                { encoding: 'jsonParsed', maxSupportedTransactionVersion: 0 },
              ],
              'sol.getHistory',
            ));
          } catch {
            return null;
          }
          return solTx(txRaw, address, signature, blockTime, networkId, explorerBaseUrl);
        }),
      );
      for (const tx of parsed) {
        if (tx !== null) txs.push(tx);
      }
    }
    return { status: 'ok', data: txs, source, fetchedAt: Date.now() };
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> => {
    // The fee is the protocol constant, not an RPC quote: a legacy
    // transaction costs 5,000 lamports per signature and this wallet
    // never adds a priority fee, so a one-signature SOL or SPL send
    // costs exactly 5,000 lamports. getFeeForMessage would return the
    // same number for the built message; quoting the constant keeps
    // the preview honest without building the transaction twice.
    const now = Date.now();
    return {
      status: 'ok',
      data: {
        chain: 'sol',
        networkId,
        feeBaseUnits: String(SOL_LAMPORTS_PER_SIGNATURE),
        unit: 'lamports',
        note: 'Base fee of 5,000 lamports for one signature; no priority fee is added.',
        source: 'solana-protocol',
        fetchedAt: now,
      },
      source: 'solana-protocol',
      fetchedAt: now,
    };
  };

  const getTxInputs = async (
    address: string,
  ): Promise<AdapterResult<TxInput>> => {
    const blocked = await checkAddress(address);
    if (blocked) return blocked;
    let raw: unknown;
    let source = PRIMARY_SOURCE;
    try {
      ({ raw, source } = await rpc(
        'getLatestBlockhash',
        [],
        'sol.getTxInputs',
      ));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    const rpcErr = rpcErrorMessage(raw);
    if (rpcErr !== null) return { status: 'error', reason: rpcErr };
    const result = isRecord(raw) ? raw['result'] : undefined;
    const value = isRecord(result) ? result['value'] : undefined;
    const blockhash = isRecord(value) ? value['blockhash'] : undefined;
    if (typeof blockhash !== 'string' || blockhash.length === 0) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a recent blockhash',
      };
    }
    return {
      status: 'ok',
      data: { kind: 'blockhash', blockhash },
      source,
      fetchedAt: Date.now(),
    };
  };

  const broadcast = createDisabledBroadcast();

  return {
    chain: 'sol',
    networkId,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast,
  };
}
