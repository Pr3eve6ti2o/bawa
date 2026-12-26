// adapters/btc.ts — Bitcoin chain adapter (balances + history).
//
// createBtcAdapter serves native BTC balances and transaction history
// over the registry endpoints (tryEndpoints with failover). Mainnet
// broadcast always throws (non-EVM broadcast is disabled); devnet
// uses the injected devnet broadcast. Testnet address forms are
// accepted alongside mainnet ones.

import {
  createDisabledBroadcast,
  endpointHost,
  httpFetchTransport,
  messageOf,
  resolveEndpoints,
  toAdapterError,
  tryEndpoints,
  type AdapterBalance,
  type AdapterResult,
  type AdapterTx,
  type BroadcastResult,
  type ChainAdapter,
  type EndpointList,
  type FeeEstimate,
  type FetchTransport,
  type TxInput,
  type UtxoFeeTierData,
} from './types';
import { isRecord } from '../guards';
import { withRetry } from '../retry';
import {
  balanceResult,
  createMempoolReader,
  feeEstimateResult,
  mempoolHistoryResult,
  parseChainStatsBalance,
  readAddressJson,
  utxoInputsResult,
  verifyGenesisBlock,
} from './utxo-shared';

const NETWORK_ID = 'bip122:000000000019d6689c085ae165831e93';
const GENESIS_HASH = '000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f';
const BASE_URL = 'https://mempool.space/api';
// Esplora-shaped backup, verified live 2026-11-23: /blocks/0 returns the
// mainnet genesis hash, /address/ returns chain_stats, /fee-estimates
// returns the per-target sat/vB map. It has no /v1/fees/recommended
// (mempool-only), so the fee read shape-falls-back per endpoint.
const FALLBACK_URL = 'https://blockstream.info/api';
const DECIMALS = 8;
/** A037: a reported BTC fee rate above this is refused, never signed at. */
const MAX_BTC_SAT_PER_VBYTE = 2_000;
/** How long a failed identity check is re-served without re-probing
    (S10, polish lane F1 — see requireNetwork below). */
const IDENTITY_FAILURE_CACHE_MS = 60_000;

interface BtcAdapterOverrides {
  baseUrl?: string;
  /**
   * Ordered Esplora-shaped base URLs, or a resolver re-read on every
   * call (the RPC manager). Defaults to [baseUrl, blockstream] on
   * mainnet, [baseUrl] when a baseUrl override is given (devnet).
   */
  baseUrls?: EndpointList;
  /**
   * Injectable transport (item 2). Defaults to the single-attempt HTTP
   * transport; tests inject a fake instead of stubbing the global fetch.
   */
  transport?: FetchTransport;
  /**
   * Devnet overrides (temporary devnet mode): the network id, the
   * genesis hash the identity check pins, the explorer base, whether
   * testnet address forms are accepted, and the devnet broadcast.
   * Unset, the adapter is the mainnet adapter exactly as before.
   */
  networkId?: string;
  genesisHash?: string;
  explorerBaseUrl?: string;
  acceptTestnetAddresses?: boolean;
  broadcast?: (signedTx: unknown) => Promise<BroadcastResult>;
}



function isBtcAddress(address: string, acceptTestnet = false): boolean {
  if (address.length < 26) return false;
  if (acceptTestnet) {
    return (
      address.startsWith('tb1q') ||
      address.startsWith('tb1p') ||
      address.startsWith('m') ||
      address.startsWith('n') ||
      address.startsWith('2')
    );
  }
  return (
    address.startsWith('bc1q') ||
    address.startsWith('bc1p') ||
    address.startsWith('1') ||
    address.startsWith('3')
  );
}

export function createBtcAdapter(
  overrides: BtcAdapterOverrides = {},
): ChainAdapter {
  const baseUrl = overrides.baseUrl ?? BASE_URL;
  const transport = overrides.transport ?? httpFetchTransport;
  // Devnet overrides default to the mainnet values, so a mainnet
  // adapter constructed without them is byte-for-byte the old one.
  const networkId = overrides.networkId ?? NETWORK_ID;
  const genesisHash = overrides.genesisHash ?? GENESIS_HASH;
  const explorerBaseUrl = overrides.explorerBaseUrl ?? 'https://mempool.space';
  const acceptTestnet = overrides.acceptTestnetAddresses ?? false;
  // RPC failover (UI/UX fixes, item 19): every read sweeps the endpoint
  // list in order (SOL pattern). The sweep itself is a raw transport
  // call per endpoint — no per-endpoint retry — and one withRetry wraps
  // the whole sweep, so a dead primary costs one attempt, not three.
  const defaultBaseUrls =
    overrides.baseUrl !== undefined ? [baseUrl] : [BASE_URL, FALLBACK_URL];
  const resolveBaseUrls = (): string[] =>
    overrides.baseUrls !== undefined
      ? resolveEndpoints(overrides.baseUrls, defaultBaseUrls)
      : [...defaultBaseUrls];
  const readJsonFrom = createMempoolReader(transport, resolveBaseUrls);
  // Chain-identity check result, cached per instance: the genesis block
  // hash proves the endpoint serves the pinned network. The endpoint URL
  // is fixed at construction, so one check per instance is enough.
  let identityChecked = false;
  // S10 (polish lane F1): a FAILED identity check is cached briefly
  // too — same mechanism as the DOGE adapter. `identityChecked` only
  // ever latched on success, so while the mempool list was down, every
  // balance/history call re-ran the whole probe. The failure is
  // re-served for 60 s; after that the next call re-probes, so a
  // recovered source is picked up.
  let identityFailedAtMs: number | null = null;
  let lastIdentityError: AdapterResult<never> | null = null;

  const failIdentity = (
    error: AdapterResult<never>,
  ): AdapterResult<never> => {
    identityFailedAtMs = Date.now();
    lastIdentityError = error;
    return error;
  };

  const requireNetwork = async (): Promise<AdapterResult<never> | null> => {
    if (identityChecked) return null;
    if (
      lastIdentityError !== null &&
      identityFailedAtMs !== null &&
      Date.now() - identityFailedAtMs < IDENTITY_FAILURE_CACHE_MS
    ) {
      return lastIdentityError;
    }
    let raw: unknown;
    let endpoint = BASE_URL;
    try {
      // /blocks/0 is the Esplora path both mempool.space and
      // blockstream.info serve (the old /v1/blocks/0 is mempool-only).
      ({ raw, endpoint } = await readJsonFrom(
        (base) => `${base}/blocks/0`,
        'btc.identity',
      ));
    } catch (error: unknown) {
      return failIdentity(toAdapterError(error));
    }
    const verified = verifyGenesisBlock(raw, endpoint, genesisHash);
    if (verified) return failIdentity(verified);
    identityChecked = true;
    return null;
  };

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const read = await readAddressJson(
      isBtcAddress(address, acceptTestnet),
      'Invalid Bitcoin address',
      requireNetwork,
      readJsonFrom,
      (base) => `${base}/address/${encodeURIComponent(address)}`,
      'btc.getBalance',
      BASE_URL,
    );
    if (!read.ok) return read.result;
    const { raw, endpoint } = read;
    const parsed = parseChainStatsBalance(raw);
    if (!parsed.ok) {
      return { status: 'error', reason: parsed.reason };
    }
    return balanceResult(
      'btc',
      networkId,
      DECIMALS,
      parsed.balance.toString(),
      endpointHost(endpoint),
      address,
    );
  };

  const getHistory = async (
    address: string,
    limit = 25,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    const read = await readAddressJson(
      isBtcAddress(address, acceptTestnet),
      'Invalid Bitcoin address',
      requireNetwork,
      readJsonFrom,
      (base) => `${base}/address/${encodeURIComponent(address)}/txs`,
      'btc.getHistory',
      BASE_URL,
    );
    if (!read.ok) return read.result;
    const { raw, endpoint } = read;
    return mempoolHistoryResult(
      raw,
      { chain: 'btc', networkId, explorerBaseUrl, address, limit },
      endpoint,
    );
  };

  /**
   * Fee rate for one endpoint: mempool's /v1/fees/recommended first,
   * Esplora's /fee-estimates map second (blockstream has no /v1 path —
   * a 404 there is a shape miss, not a failure). Any other error
   * aborts this endpoint so the sweep can try the next one.
   */
  const readFeeFor = async (base: string): Promise<number> => {
    try {
      const raw = await transport.request(`${base}/v1/fees/recommended`);
      const fastest = isRecord(raw) ? raw['fastestFee'] : undefined;
      // 1A-F46: clamp to at least 1 sat/vB like the Esplora fallback
      // below — a zero/negative rate would show a zero fee.
      if (typeof fastest === 'number' && Number.isFinite(fastest)) {
        const rate = Math.max(1, Math.trunc(fastest));
        if (rate > MAX_BTC_SAT_PER_VBYTE) {
          throw new Error('Invalid response: fee rate above ceiling');
        }
        return rate;
      }
    } catch (error: unknown) {
      if (messageOf(error) !== 'HTTP 404') throw error;
    }
    const raw = await transport.request(`${base}/fee-estimates`);
    const one = isRecord(raw) ? raw['1'] : undefined;
    if (typeof one === 'number' && Number.isFinite(one)) {
      const rate = Math.max(1, Math.ceil(one));
      if (rate > MAX_BTC_SAT_PER_VBYTE) {
        throw new Error('Invalid response: fee rate above ceiling');
      }
      return rate;
    }
    throw new Error('Invalid response: expected a fee rate');
  };

  /**
   * Fee tiers for one endpoint (L-35): mempool's /v1/fees/recommended
   * first (fastestFee / halfHourFee / hourFee), Esplora's
   * /fee-estimates map second (targets 1 / 3 / 6). A rate is rounded
   * up to a whole satoshi, minimum 1 — a 0 sat/vB rate would never
   * confirm. A response missing any tier is a shape miss, not a
   * partial tier set: the endpoint is skipped like a 404. Kept
   * separate from readFeeFor, whose fixtures pin fastestFee-only
   * responses.
   */
  const readFeeTiersFor = async (
    base: string,
  ): Promise<{ fast: number; standard: number; slow: number }> => {
    const rate = (value: unknown): number | null => {
      if (typeof value !== 'number' || !Number.isFinite(value)) return null;
      const rounded = Math.max(1, Math.ceil(value));
      return rounded > MAX_BTC_SAT_PER_VBYTE ? null : rounded;
    };
    try {
      const raw = await transport.request(`${base}/v1/fees/recommended`);
      if (isRecord(raw)) {
        const fast = rate(raw['fastestFee']);
        const standard = rate(raw['halfHourFee']);
        const slow = rate(raw['hourFee']);
        if (fast !== null && standard !== null && slow !== null) {
          return { fast, standard, slow };
        }
      }
    } catch (error: unknown) {
      if (messageOf(error) !== 'HTTP 404') throw error;
    }
    const raw = await transport.request(`${base}/fee-estimates`);
    if (isRecord(raw)) {
      const fast = rate(raw['1']);
      const standard = rate(raw['3']);
      const slow = rate(raw['6']);
      if (fast !== null && standard !== null && slow !== null) {
        return { fast, standard, slow };
      }
    }
    throw new Error('Invalid response: expected fee tiers');
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> => {
    const identity = await requireNetwork();
    if (identity) return identity;
    let fee: number;
    let endpoint = BASE_URL;
    try {
      ({ result: fee, endpoint } = await withRetry(
        () => tryEndpoints(resolveBaseUrls(), readFeeFor),
        { operation: 'btc.estimateFee' },
      ));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    return feeEstimateResult(
      'btc',
      networkId,
      String(fee),
      'sat/vB',
      'Rate per virtual byte; multiply by the transaction size',
      endpoint,
    );
  };

  /**
   * Live fee tiers (L-35): the mempool's fast / standard / slow
   * sat/vB rates, so a BTC send can be planned at the tier the user
   * picks instead of always at the fastest fee. The flat estimateFee
   * above keeps returning the fastest rate for callers without a
   * tier choice.
   */
  const estimateUtxoFeeTiers = async (): Promise<
    AdapterResult<UtxoFeeTierData>
  > => {
    const identity = await requireNetwork();
    if (identity) return identity;
    let tiers: { fast: number; standard: number; slow: number };
    let endpoint = BASE_URL;
    try {
      ({ result: tiers, endpoint } = await withRetry(
        () => tryEndpoints(resolveBaseUrls(), readFeeTiersFor),
        { operation: 'btc.estimateUtxoFeeTiers' },
      ));
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    return {
      status: 'ok',
      data: {
        chain: 'btc',
        networkId,
        satPerVByte: {
          fast: String(tiers.fast),
          standard: String(tiers.standard),
          slow: String(tiers.slow),
        },
      },
      source: endpointHost(endpoint),
      fetchedAt: Date.now(),
    };
  };

  const getTxInputs = async (
    address: string,
  ): Promise<AdapterResult<TxInput>> => {
    const read = await readAddressJson(
      isBtcAddress(address, acceptTestnet),
      'Invalid Bitcoin address',
      requireNetwork,
      readJsonFrom,
      (base) => `${base}/address/${encodeURIComponent(address)}/utxo`,
      'btc.getTxInputs',
      BASE_URL,
    );
    if (!read.ok) return read.result;
    return utxoInputsResult(read.raw, read.endpoint);
  };

  // Mainnet: always throws. Devnet: the injected devnet broadcast.
  const broadcast: ChainAdapter['broadcast'] =
    overrides.broadcast ?? createDisabledBroadcast();

  return {
    chain: 'btc',
    networkId,
    getBalance,
    getHistory,
    estimateFee,
    estimateUtxoFeeTiers,
    getTxInputs,
    broadcast,
  };
}
