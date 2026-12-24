import type { ChainId } from '../../engine/boundary';
import { BawaError, WalletErrorCodes } from '../errors';
import { readBoundedBodyJson } from '../guards';

/**
 * Shared adapter contract (Fix Lane 2, Phase 2). Adapters are read-only
 * mainnet providers: they take public addresses only and never see a seed,
 * mnemonic, private key or xpub. Chain identity is checked, never inferred
 * from an address prefix. Broadcast is built for EVM (authorised 2026-11-29, owner order;
 * see broadcastSigned) and DISABLED for the other mainnet adapters
 * (see BROADCAST_DISABLED_MESSAGE).
 */


export type AdapterResult<T> =
  | { status: 'ok'; data: T; source: string; fetchedAt: number }
  | { status: 'unavailable'; reason: string }
  | { status: 'error'; reason: string };

export interface AdapterBalance {
  chain: ChainId;
  address: string;
  networkId: string;
  /** Raw smallest-unit integer as a decimal string; never a float, never fiat. */
  valueBaseUnits: string;
  decimals: number;
  source: string;
  fetchedAt: number;
}

type TxDirection = 'in' | 'out' | 'self';
export type TxStatus = 'confirmed' | 'pending' | 'failed';

export interface AdapterTx {
  hash: string;
  chain: ChainId;
  networkId: string;
  direction: TxDirection;
  /** Raw smallest-unit integer as a decimal string. */
  amountBaseUnits: string;
  /** The other side of the transfer, or null for self / unknown. */
  counterparty: string | null;
  /** Unix epoch milliseconds, or null when unknown. */
  timestamp: number | null;
  status: TxStatus;
  explorerUrl: string | null;
  /**
   * Watch-only display programme: the token a transfer moved, when
   * the row came from a token-transfer list (getTokenHistory). The
   * amount is then in this token's smallest units, not the chain's —
   * TxRow formats it with these decimals + symbol instead of the
   * native ones. Absent for native transfers.
   */
  token?: { symbol: string; decimals: number };
  /**
   * A4 (payment wrong-network/token guard): the actual token
   * contract this transfer moved, when the adapter knows it —
   * null for a native transfer, absent when the adapter cannot
   * name it (the query scoping is then the only guarantee). The
   * payer page credits only rows whose actual contract matches
   * the invoice; it must not stamp the queried contract onto a
   * row that names a different one.
   */
  tokenContract?: string | null;
  /**
   * A4: the actual recipient this transfer paid, when the adapter
   * knows it. A history row paying a stranger (provider bug,
   * shared cache, direction defaulting to 'in') must never read
   * as a payment to the queried address.
   */
  recipient?: string | null;
}

export interface FeeEstimate {
  chain: ChainId;
  networkId: string;
  /** Fee amount in the smallest unit (see `unit`), as a decimal string. */
  feeBaseUnits: string;
  unit: string;
  note: string;
  source: string;
  fetchedAt: number;
}

/**
 * One page of history (B2): the transfers on the page, newest first,
 * plus the opaque cursor for the next page — null when there are no
 * more pages. An adapter whose source does not paginate returns the
 * whole window with a null cursor.
 */
export interface HistoryPage {
  txs: AdapterTx[];
  nextCursor: string | null;
}

/**
 * Live EVM fee data for the Slow / Standard / Fast tiers (P2-A, M2):
 * the max fee per gas and max priority fee per gas the chain's RPC
 * reports right now (viem estimateFeesPerGas), in wei. A legacy chain
 * with no EIP-1559 fees reports the gas price as the max fee and '0'
 * for the priority fee — the tier still varies the max fee, and the
 * priority row is omitted from the breakdown rather than shown as a
 * fake 0. Tiers are derived from this in wallet/fee-tiers.ts.
 */
export interface FeeTierData {
  chain: ChainId;
  networkId: string;
  maxFeePerGasWei: string;
  maxPriorityFeePerGasWei: string;
  /**
   * OP-stack chains only: the live L1 data fee, in wei, for a native
   * transfer (empty calldata) and for an ERC-20 transfer (68-byte
   * transfer calldata), read from the chain's GasPriceOracle. Absent
   * on chains with no L1 data fee.
   */
  l1FeeNativeWei?: string;
  l1FeeTokenWei?: string;
  /**
   * True on an OP-stack chain whose L1 oracle could not be read on
   * any endpoint: the tiers carry L2-only totals, and the UI must
   * say the L1 data fee is not included rather than imply the total
   * is complete.
   */
  l1FeeUnavailable?: boolean;
}

/**
 * Live UTXO fee data for the Slow / Standard / Fast tiers (L-35):
 * the mempool's own fee targets in sat/vB — fastest (next block),
 * half-hour and hour — as the explorer reports them right now.
 * A separate shape from FeeTierData, which is wei-per-gas: a sat/vB
 * rate is not a gas price, and stuffing one into maxFeePerGasWei
 * would be a fake number. Tiers are derived from this in
 * wallet/fee-tiers.ts (deriveUtxoFeeTiers). Only BTC/LTC implement
 * it; the flat estimateFee keeps returning the fastest rate.
 */
export interface UtxoFeeTierData {
  chain: ChainId;
  networkId: string;
  /** Live rates in sat/vB (decimal strings, whole satoshis). */
  satPerVByte: {
    /** Next block (mempool fastestFee / target 1). */
    fast: string;
    /** ~30 min (mempool halfHourFee / target 3). */
    standard: string;
    /** ~60 min (mempool hourFee / target 6). */
    slow: string;
  };
}

export interface UtxoInput {
  txid: string;
  vout: number;
  valueBaseUnits: string;
}

/** Transaction-construction inputs for Phase 4. One shape per chain family. */
export type TxInput =
  | { kind: 'utxo'; utxos: UtxoInput[] }
  | { kind: 'nonce'; nonce: number }
  | { kind: 'account'; balanceSun: string }
  | {
      kind: 'blockhash';
      /**
       * Solana recent blockhash (base58, 32 bytes): the transaction's
       * expiry proof, fetched live via getLatestBlockhash. A legacy
       * Solana transaction is only valid against a recent blockhash,
       * so the signer takes it as an input exactly like an EVM nonce.
       */
      blockhash: string;
    }
  | {
      kind: 'seqno';
      seqno: number;
      /**
       * TON wallet contract version the seqno was read for (item 4).
       * Present when the adapter was configured with a version; the
       * send flow passes it to signTonOffline / signJettonOffline
       * (R45, Lane D2, 2026-12-10 — P3 item 8 wired), which sign
       * V4R2 only and refuse any other version loudly instead of
       * assuming V4R2.
       */
      walletVersion?: TonWalletVersion;
    };

/**
 * TON wallet contract versions the adapter understands (item 4, adapter
 * half). V4R2 is the default and the only version `send.ts` pins today;
 * V3R2 and V5R1 are the other versioned contracts in ton-org/ton
 * (`WalletContractV3R2`, `WalletContractV4`, `WalletContractV5R1`).
 * Unknown versions fail loudly at adapter construction — the wallet must
 * never silently disagree with itself about which contract an address
 * belongs to. The send-side dispatch is P3's (item 8); this lane only
 * records the version here and in the adapter.
 */
export type TonWalletVersion = 'v3r2' | 'v4r2' | 'v5r1';

export const TON_WALLET_VERSIONS: readonly TonWalletVersion[] = [
  'v3r2',
  'v4r2',
  'v5r1',
];

export const DEFAULT_TON_WALLET_VERSION: TonWalletVersion = 'v4r2';

/** Returns the version, or throws INVALID_INPUT on an unknown version. */
export function assertTonWalletVersion(version: string): TonWalletVersion {
  if (
    version === 'v3r2' ||
    version === 'v4r2' ||
    version === 'v5r1'
  ) {
    return version;
  }
  throw new BawaError(WalletErrorCodes.INVALID_INPUT, {
    operation: 'ton.version',
  });
}

/**
 * Shared transport interface (item 2, viem V3, small form). One interface
 * plus a registry-free default: http today, ws/fallback tomorrow, without
 * a client-composition rewrite. A transport performs one single-attempt
 * request; retry lives above it in `wallet/retry.ts` (`withRetry`), never
 * inside the transport. Adapters accept an optional `transport` override
 * so tests can inject a fake without stubbing the global `fetch`.
 */
export interface FetchTransport {
  request(url: string, init?: RequestInit, timeoutMs?: number): Promise<unknown>;
}

/** Default transport: one single-attempt `fetchJson` call, no retries. */
export const httpFetchTransport: FetchTransport = {
  request: (url, init, timeoutMs) => fetchJson(url, init, timeoutMs),
};

export const BROADCAST_DISABLED_MESSAGE =
  'Sending funds is switched off until it is separately approved.';

/**
 * Broadcast that always throws: used by the non-EVM mainnet adapters,
 * whose broadcast stays disabled until separately authorised (EVM
 * broadcasts via its own implementation, owner order 2026-11-29).
 * One definition — seven adapters had
 * their own copy of the same throw (marketing-fix Lane 2).
 */
export function createDisabledBroadcast(): ChainAdapter['broadcast'] {
  return async (_signedTx: unknown): Promise<never> => {
    throw new Error(BROADCAST_DISABLED_MESSAGE);
  };
}

/**
 * What a broadcast returns. Non-EVM mainnet adapters never return one:
 * their broadcast() always throws BROADCAST_DISABLED_MESSAGE. The EVM
 * adapter returns one on a successful broadcast (owner order 2026-11-29).
 * Devnet adapters (temporary, see wallet/devnet-endpoints.ts) return this
 * on success.
 */
export interface BroadcastResult {
  txHash: string;
  explorerUrl: string | null;
}

/**
 * Gas estimate for one EVM contract call (eth_estimateGas): the gas
 * limit the call needs, in the chain's smallest unit as a decimal
 * string. Optional: only the EVM adapter implements it. Absent, a
 * caller that needs a call limit falls back to a fixed limit and
 * says so — the limit is never guessed silently.
 */
export interface CallGasEstimate {
  /** Estimated gas limit, decimal string. */
  gasLimitBaseUnits: string;
}

export interface ChainAdapter {
  chain: ChainId;
  /** CAIP-2 mainnet network identifier (see chains.ts). */
  networkId: string;
  /**
   * Performance programme Lane 3B: optional first-paint hint. When
   * `firstPaint` is true the adapter tries only the pinned (or first)
   * endpoint once with the short first-paint timeout and does NOT sweep
   * the remaining endpoints — retries happen in the background poll.
   * Absent, the adapter tries the pinned endpoint first, then sweeps
   * the rest once each. Adapters that do not implement the hint may
   * ignore it.
   */
  getBalance(
    address: string,
    opts?: { firstPaint?: boolean },
  ): Promise<AdapterResult<AdapterBalance>>;
  getHistory(
    address: string,
    limit?: number,
  ): Promise<AdapterResult<AdapterTx[]>>;
  /**
   * One page of history plus the cursor for the next page (null = no
   * more pages). Optional: only adapters whose source paginates
   * implement it (Ankr `pageToken`, NodeReal `pageKey`). The payer
   * deep scan (B2) walks pages through it; other callers keep using
   * getHistory / getTokenHistory. The cursor is opaque — the caller
   * passes back exactly what the previous page returned.
   */
  getHistoryPage?(
    address: string,
    limit?: number,
    cursor?: string,
  ): Promise<AdapterResult<HistoryPage>>;
  /**
   * Watch-only display programme: the transfers of one token for one
   * address (Etherscan-compatible `tokentx`), so an asset-detail
   * token route can show real history instead of "No history for this
   * token yet". Optional: only the EVM adapter implements it. Absent,
   * the detail shows the honest "not available for this chain" note.
   * The returned txs carry `token` (symbol + decimals) so the amount
   * formats in the token's units, not the chain's.
   */
  getTokenHistory?(
    contract: string,
    address: string,
    limit?: number,
  ): Promise<AdapterResult<AdapterTx[]>>;
  /**
   * One page of token history plus the cursor for the next page
   * (null = no more pages). The token-history twin of
   * getHistoryPage — same contract, same opaque cursor.
   */
  getTokenHistoryPage?(
    contract: string,
    address: string,
    limit?: number,
    cursor?: string,
  ): Promise<AdapterResult<HistoryPage>>;
  estimateFee(): Promise<AdapterResult<FeeEstimate>>;
  /**
   * Gas estimate for one EVM contract call (Lane 3, refuel deposit):
   * eth_estimateGas for a payable call to `to` with `data`, from
   * `from`. Optional: only the EVM adapter implements it. A failed
   * estimate is an error result, never a guessed limit — the caller
   * decides the fallback and says so.
   */
  estimateCallGas?: (input: {
    from: string;
    to: string;
    valueBaseUnits: string;
    data: string;
  }) => Promise<AdapterResult<CallGasEstimate>>;
  /**
   * Deployed code at an address (W-02, eth_getCode): '0x' when the
   * address is an externally owned account, non-empty hex when it is
   * a contract. Optional: only the EVM adapter implements it. The
   * send preview uses it to tell a contract recipient from an EOA —
   * a failed gas estimate falls back to the standard limit for an
   * EOA, but refuses for a contract recipient, where the limit
   * cannot be guessed.
   */
  getCode?: (address: string) => Promise<AdapterResult<{ code: string }>>;
  /**
   * Live fee data for the Slow / Standard / Fast tiers (P2-A, M2).
   * Optional: only the EVM adapter implements it. Absent, the send
   * screen shows the single flat fee exactly as before — tiers are
   * never derived from a guessed number.
   */
  estimateFeeTiers?: () => Promise<AdapterResult<FeeTierData>>;
  /**
   * Live UTXO fee tiers (L-35): the mempool's fast / standard /
   * slow sat/vB rates. Optional: only the BTC and LTC adapters
   * implement it. Absent, the send screen shows the single flat fee
   * exactly as before — tiers are never derived from a guessed
   * number. LTC exposes the same data, but has no send path yet, so
   * the screen offers the choice on BTC only.
   */
  estimateUtxoFeeTiers?: () => Promise<AdapterResult<UtxoFeeTierData>>;
  getTxInputs(address: string): Promise<AdapterResult<TxInput>>;
  /**
   * Non-EVM mainnet adapters: built but DISABLED, always throws
   * BROADCAST_DISABLED_MESSAGE. The EVM adapter broadcasts on mainnet
   * (owner order 2026-11-29). Devnet adapters: broadcasts on the
   * devnet only and returns the transaction hash.
   */
  broadcast(signedTx: unknown): Promise<BroadcastResult>;
}

/**
 * Host failure discipline for adapter reads (blockers+reverify
 * Batch 2, 2026-12-13). A dead or throttling host used to be
 * re-fired by every 45 s balance poll and every history refresh:
 * Velas explorer 503 x12 + RPC aborts x12 and TronGrid 429 x6 in
 * one 8-minute watch, with the Partial chip as the visible symptom.
 * Now a GET that answers 429 arms a per-host cooldown on the
 * first strike, and a 503 arms it from the third consecutive
 * failure (Retry-After honoured on 429; otherwise 60 s doubling to a
 * 5-minute cap, plus jitter). While it runs, GETs to that host
 * fail fast with the same HTTP status and no network call, so
 * callers keep their honest error/stale handling and the fallback
 * legs (PublicNode for TRON, RPC sweep for Velas) still run.
 * A success clears the host. POSTs are never cooled down or
 * coalesced — a broadcast or RPC write must always be attempted.
 * Identical concurrent GETs share one call.
 */
const HOST_COOLDOWN_BASE_MS = 60_000;
const HOST_COOLDOWN_CAP_MS = 300_000;
const hostCooldowns = new Map<
  string,
  { untilMs: number; strikes: number; status: number }
>();
const getInFlight = new Map<string, Promise<unknown>>();

/** Test-only: clear host cooldowns/coalescing between cases. */
export function resetHostCooldownsForTests(): void {
  hostCooldowns.clear();
  getInFlight.clear();
}

function hostOf(url: string): string | null {
  try {
    return new URL(url).hostname;
  } catch {
    return null;
  }
}

function armHostCooldown(
  host: string,
  status: number,
  retryAfterMs: number | null,
): void {
  const strikes = (hostCooldowns.get(host)?.strikes ?? 0) + 1;
  const backoff = Math.min(
    HOST_COOLDOWN_CAP_MS,
    HOST_COOLDOWN_BASE_MS * 2 ** (strikes - 1),
  );
  const waitMs =
    retryAfterMs !== null
      ? Math.min(HOST_COOLDOWN_CAP_MS, Math.max(retryAfterMs, 1000))
      : backoff + Math.floor(Math.random() * backoff * 0.25);
  // A 429 arms on the FIRST strike (16h bug hunt B1,
  // 2026-12-14): the host has explicitly said it is
  // throttling, so bounded retries to the same host only
  // add to the storm — callers fail fast and their
  // fallback legs (other hosts) still run. A 503 keeps
  // the older discipline: arm from the third consecutive
  // failure, since one bounded retry may still succeed.
  const armed = status === 429 || strikes >= 3;
  hostCooldowns.set(host, {
    untilMs: armed ? Date.now() + waitMs : 0,
    strikes,
    status,
  });
}

/**
 * Single-attempt JSON fetch with a timeout. No retries: a failed fetch is
 * reported (unavailable/error), never silently retried or replaced.
 * GETs pass through the host cooldown/coalescing above.
 */
export async function fetchJson(
  url: string,
  init?: RequestInit,
  timeoutMs = 10000,
): Promise<unknown> {
  const isGet = init?.method === undefined || init.method === 'GET';
  if (!isGet) return fetchJsonOnce(url, init, timeoutMs);
  const existing = getInFlight.get(url);
  if (existing !== undefined) return existing;
  const promise = fetchJsonOnce(url, init, timeoutMs);
  getInFlight.set(url, promise);
  try {
    return await promise;
  } finally {
    if (getInFlight.get(url) === promise) getInFlight.delete(url);
  }
}

async function fetchJsonOnce(
  url: string,
  init?: RequestInit,
  timeoutMs = 10000,
): Promise<unknown> {
  const response = await fetchWithTimeout(url, init, timeoutMs);
  try {
    // Iter50: the default transport for nearly every adapter
    // read the body whole; a hostile or broken endpoint
    // (including a user-added RPC) could stream an unbounded
    // body into memory before any field bound applied.
    // History pages are the largest legitimate replies, so
    // the cap carries generous headroom over them; oversized
    // fails as the existing invalid-response error below.
    return await readBoundedBodyJson(response, 10_000_000);
  } catch (error: unknown) {
    // Iteration 36: the abort deadline now covers the body
    // read, so a body that stalls past timeoutMs aborts here.
    // That is a timeout, not malformed JSON.
    if (error instanceof Error && error.name === 'AbortError') {
      throw new Error('Network error: request timed out');
    }
    throw new Error('Invalid response: expected JSON');
  }
}

/**
 * Single-attempt fetch with a timeout, returning the Response.
 * Fix-all Lane H, item 12: fetchJson above and the devnet BTC
 * broadcast each had this same timeout/abort/HTTP-error shape inline
 * — one helper now owns it; callers only differ in how they read
 * the body (JSON here, plain text there).
 */
export async function fetchWithTimeout(
  url: string,
  init?: RequestInit,
  timeoutMs = 10000,
): Promise<Response> {
  const isGet = init?.method === undefined || init.method === 'GET';
  const host = isGet ? hostOf(url) : null;
  if (host !== null) {
    const cooldown = hostCooldowns.get(host);
    if (cooldown !== undefined && cooldown.untilMs > Date.now()) {
      throw new Error(`HTTP ${cooldown.status}`);
    }
  }
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), timeoutMs);
  // Iteration 36: the deadline covers headers AND body. The
  // timer used to clear as soon as fetch() resolved, so a
  // response whose body then stalled never settled — and
  // fetchJson's in-flight coalescing held that URL's promise
  // for the rest of the session. The timer now stays armed
  // until it fires; aborting after a fully-read body is a
  // no-op, and unref keeps a settled call from holding a
  // Node process (tests) open for the remaining window.
  (timeout as { unref?: () => void }).unref?.();
  let bodyPending = false;
  try {
    let response: Response;
    try {
      response = await fetch(url, { ...init, signal: controller.signal });
    } catch (error: unknown) {
      clearTimeout(timeout);
      if (error instanceof Error && error.name === 'AbortError') {
        throw new Error('Network error: request timed out');
      }
      throw new Error(
        `Network error: ${error instanceof Error ? error.message : String(error)}`,
      );
    }
    if (!response.ok) {
      if (host !== null && (response.status === 429 || response.status === 503)) {
        const retryAfter = response.headers?.get('Retry-After');
        const seconds =
          retryAfter != null && retryAfter.trim() !== ''
            ? Number(retryAfter)
            : NaN;
        armHostCooldown(
          host,
          response.status,
          Number.isFinite(seconds) && seconds >= 0 ? seconds * 1000 : null,
        );
      }
      throw new Error(`HTTP ${response.status}`);
    }
    if (host !== null) hostCooldowns.delete(host);
    bodyPending = true;
    return response;
  } finally {
    if (!bodyPending) clearTimeout(timeout);
  }
}

/** Throws naming expected vs actual when the network identity differs. */
export function assertNetworkId(
  actual: string,
  expected: string,
  source: string,
): void {
  if (actual !== expected) {
    throw new Error(
      `Network identity mismatch from ${source}: expected ${expected}, got ${actual}.`,
    );
  }
}

// Single shared error-message helper for adapters and state.
export function messageOf(error: unknown): string {
  if (error instanceof Error) {
    return error.message;
  }

  if (
    typeof error === 'object' &&
    error !== null &&
    'message' in error &&
    typeof error.message === 'string'
  ) {
    return error.message;
  }

  return String(error);
}

export function toAdapterError(
  error: unknown,
): { status: 'error'; reason: string } {
  return { status: 'error', reason: messageOf(error) };
}

/** Unavailable result for a not-connected adapter capability (DOGE/SOL fee-quote and tx-input stubs). */
export function unavailableResult<T>(reason: string): AdapterResult<T> {
  return { status: 'unavailable', reason };
}

/**
 * RPC failover (UI/UX fixes, item 19): tries each endpoint in order
 * for one read and returns the first success with the endpoint that
 * answered. A per-endpoint failure is swallowed and the next endpoint
 * is tried; only when every endpoint fails does the last error surface,
 * so the caller's withRetry can retry the whole sweep. The Solana
 * adapter's per-call primary→fallback is the pattern this generalises.
 * Never returns a partial result.
 *
 * R20: the surfaced last error also carries `endpointErrors` (every
 * endpoint's error, in order). Without it, a pinned error shape from
 * an early endpoint is masked by a later endpoint's transient failure
 * — exactly the ETC finalised-block case, where the primary answers
 * the pinned unsupported shape and the fallback times out.
 */
export async function tryEndpoints<T>(
  endpoints: string[],
  attempt: (endpoint: string) => Promise<T>,
): Promise<{ result: T; endpoint: string }> {
  let lastError: unknown = new Error('No RPC endpoints configured.');
  const endpointErrors: unknown[] = [];
  for (const endpoint of endpoints) {
    try {
      return { result: await attempt(endpoint), endpoint };
    } catch (error: unknown) {
      lastError = error;
      endpointErrors.push(error);
    }
  }
  if (typeof lastError === 'object' && lastError !== null) {
    (lastError as { endpointErrors?: unknown[] }).endpointErrors =
      endpointErrors;
  }
  throw lastError;
}

/** An endpoint list, or a resolver that returns the current list. */
export type EndpointList = string[] | (() => string[]);

/** Resolves an EndpointList to the concrete list for this call. */
export function resolveEndpoints(list: EndpointList | undefined, fallback: string[]): string[] {
  if (list === undefined) return [...fallback];
  const resolved = typeof list === 'function' ? list() : list;
  return resolved.length > 0 ? [...resolved] : [...fallback];
}

/** The hostname of an endpoint URL, or the raw string when unparseable. */
export function endpointHost(url: string): string {
  try {
    return new URL(url).hostname;
  } catch {
    return url;
  }
}
