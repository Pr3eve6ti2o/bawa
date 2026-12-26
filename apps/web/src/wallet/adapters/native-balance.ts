/**
 * Native balance adapters for non-EVM chains (iteration 29,
 * 2026-12-16: XRP Ledger, Stellar, NEAR, Tezos, Algorand and
 * Kaspa; iteration 30, same day: Filecoin and Polkadot;
 * iteration 31, same day: Hedera and Hyperliquid).
 * Each provider was probed live the same day with an
 * Origin header for the live site: funded and unfunded accounts,
 * CORS on the response, and a second source agreeing where one
 * exists. All are keyless. See docs/BALANCE-PROVIDERS.md for the
 * per-chain record, including reserve honesty: the figure is the
 * account total, and sending is not connected for these chains,
 * so no spendable amount is ever claimed.
 *
 * Balance only. History, fee-quote and tx inputs report
 * unavailable, never faked; broadcast stays disabled. A failed
 * or unreadable answer is an error result, never a zero. The
 * one genuine-zero shape per chain is explicit: XRP
 * actNotFound, Stellar Horizon 404 for a validated address,
 * NEAR UNKNOWN_ACCOUNT, Tezos "0", Algorand amount 0 and Kaspa
 * balance 0. Hedera: an empty mirror-node account list for the
 * derived public key (account not created yet). Hyperliquid:
 * no HYPE entry in the spot balances list.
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
import { isValidKaspaAddress } from '../../engine/kaspa-address';
import { decodeBase58 } from '../../engine/address-codecs';
import { blake2b } from '@noble/hashes/blake2.js';
import type { ChainId } from '../../engine/boundary';

export interface NativeBalanceSpec {
  chain: ChainId;
  displayName: string;
  networkId: string;
  decimals: number;
  source: string;
}

export const NATIVE_BALANCE_CHAINS: readonly NativeBalanceSpec[] = [
  { chain: 'xrp', displayName: 'XRP Ledger', networkId: 'xrpl:0', decimals: 6, source: 'xrplcluster' },
  { chain: 'stellar', displayName: 'Stellar', networkId: 'stellar:pubnet', decimals: 7, source: 'horizon' },
  { chain: 'near', displayName: 'NEAR Protocol', networkId: 'near:mainnet', decimals: 24, source: 'near-rpc' },
  { chain: 'tezos', displayName: 'Tezos', networkId: 'tezos:NetXdQprcVkpaWU', decimals: 6, source: 'tzbeta' },
  { chain: 'algorand', displayName: 'Algorand', networkId: 'algorand:wGHE2Pwdvd7S12BL5FaOP20EGYesN73ktiC1qzkkit8=', decimals: 6, source: 'algonode' },
  { chain: 'kaspa', displayName: 'Kaspa', networkId: 'kaspa:mainnet', decimals: 8, source: 'kaspa-api' },
  { chain: 'filecoin', displayName: 'Filecoin', networkId: 'eip155:314', decimals: 18, source: 'glif' },
  { chain: 'polkadot', displayName: 'Polkadot', networkId: 'polkadot:91b171bb158e2d3848fa23a9f1c25182fb8e20313b2c1eb49219da7a70ce90c3', decimals: 10, source: 'polkadot-publicnode' },
  { chain: 'hedera', displayName: 'Hedera', networkId: 'hedera:mainnet', decimals: 8, source: 'hedera-mirror' },
  { chain: 'hyperliquid', displayName: 'Hyperliquid', networkId: 'hyperliquid:mainnet', decimals: 8, source: 'hyperliquid-spot' },
];

const TIMEOUT_MS = 12_000;
const DIGITS = /^\d+$/;

/** Address-shape validation per chain, before any request. */
export function isNativeBalanceAddress(chain: ChainId, address: string): boolean {
  const value = address.trim();
  switch (chain) {
    case 'xrp':
      return /^r[1-9A-HJ-NP-Za-km-z]{25,34}$/.test(value);
    case 'stellar':
      return /^G[A-Z2-7]{55}$/.test(value);
    case 'near':
      // Implicit account (64 hex, the derived form) or a named
      // account id. Both are read the same way by view_account.
      return /^[0-9a-f]{64}$/.test(value)
        || /^[a-z0-9]+([._-][a-z0-9]+)*$/.test(value) && value.length >= 2 && value.length <= 64;
    case 'tezos':
      return /^(tz[123]|KT1)[1-9A-HJ-NP-Za-km-z]{33}$/.test(value);
    case 'algorand':
      return /^[A-Z2-7]{58}$/.test(value);
    case 'kaspa':
      return isValidKaspaAddress(value);
    case 'filecoin':
      // Derived form is f1 (secp256k1 robust); f0 ID, f2 actor and
      // f3 BLS robust forms are read the same way by WalletBalance.
      return /^f0\d+$/.test(value)
        || /^f[12][a-z2-7]{39}$/.test(value)
        || /^f3[a-z2-7]{84}$/.test(value);
    case 'polkadot':
      return polkadotAccountId(value) !== null;
    case 'hedera':
      // Derived form is 0.0.<DER-encoded Ed25519 public key>;
      // a plain account id and the base32 ECDSA alias form are
      // read the same way by the mirror node.
      return hederaPublicKey(value) !== null
        || /^0\.0\.\d+$/.test(value)
        || /^0\.0\.[A-Z2-7]{32}$/.test(value);
    case 'hyperliquid':
      return /^0x[0-9a-fA-F]{40}$/.test(value);
    default:
      return false;
  }
}

/** XRP account_info: drops string; actNotFound is a genuine zero. */
export function parseXrpBalance(raw: unknown): string | null {
  if (!isRecord(raw) || !isRecord(raw['result'])) return null;
  const result = raw['result'];
  if (result['error'] === 'actNotFound') return '0';
  if (result['error'] !== undefined) return null;
  const data = result['account_data'];
  if (!isRecord(data)) return null;
  const balance = data['Balance'];
  return typeof balance === 'string' && DIGITS.test(balance) ? balance : null;
}

/**
 * Stellar Horizon account: the native balance is a decimal
 * string with 7 places; convert to stroops with string maths
 * only, never a float.
 */
export function parseStellarBalance(raw: unknown): string | null {
  if (!isRecord(raw) || !Array.isArray(raw['balances'])) return null;
  for (const entry of raw['balances'] as unknown[]) {
    if (!isRecord(entry)) return null;
    if (entry['asset_type'] !== 'native') continue;
    const balance = entry['balance'];
    if (typeof balance !== 'string') return null;
    const match = /^(\d+)(?:\.(\d{1,7}))?$/.exec(balance);
    if (match === null) return null;
    const whole = (match[1] as string).replace(/^0+(?=\d)/, '');
    const fraction = ((match[2] ?? '') + '0000000').slice(0, 7);
    const stroops = (whole === '0' ? '' : whole) + fraction;
    return stroops.replace(/^0+(?=\d)/, '');
  }
  return null;
}

/** NEAR view_account: yoctoNEAR string; UNKNOWN_ACCOUNT is zero. */
export function parseNearBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  if (isRecord(raw['error'])) {
    const cause = raw['error']['cause'];
    if (isRecord(cause) && cause['name'] === 'UNKNOWN_ACCOUNT') return '0';
    return null;
  }
  if (!isRecord(raw['result'])) return null;
  const amount = raw['result']['amount'];
  return typeof amount === 'string' && DIGITS.test(amount) ? amount : null;
}

/** Tezos contract balance: a mutez string, "0" when unfunded. */
export function parseTezosBalance(raw: unknown): string | null {
  if (typeof raw === 'string' && DIGITS.test(raw)) return raw;
  if (typeof raw === 'number' && Number.isSafeInteger(raw) && raw >= 0) {
    return String(raw);
  }
  return null;
}

/**
 * Algorand account: amount in microAlgos as a JSON number. A
 * value beyond the safe-integer range would already have lost
 * precision in JSON parsing, so it is an error, never a
 * rounded balance.
 */
export function parseAlgorandBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  const amount = raw['amount'];
  return typeof amount === 'number'
    && Number.isSafeInteger(amount)
    && amount >= 0
    ? String(amount)
    : null;
}

/** Kaspa address balance: sompi as a JSON number, same rule. */
export function parseKaspaBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  const balance = raw['balance'];
  return typeof balance === 'number'
    && Number.isSafeInteger(balance)
    && balance >= 0
    ? String(balance)
    : null;
}

/**
 * Filecoin WalletBalance: attoFIL digit string; an unfunded f1
 * answers "0" (probed live), a malformed address is an RPC error,
 * never a zero. Filfox fallback: the same figure as `balance`.
 */
export function parseFilecoinBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  if (raw['error'] !== undefined) return null;
  const result = raw['result'];
  return typeof result === 'string' && DIGITS.test(result) ? result : null;
}

export function parseFilfoxBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  const balance = raw['balance'];
  if (typeof balance === 'string' && DIGITS.test(balance)) return balance;
  // An address Filfox has never seen answers with no balance
  // field; that alone is not proof of zero, so it is unreadable
  // here and the Glif answer (or an error) decides.
  return null;
}

/**
 * Polkadot SS58 (format 0) to the 32-byte account id, checksum
 * verified: blake2b-512("SS58PRE" + prefix + account), first two
 * bytes. Null for any other shape or a bad checksum.
 */
export function polkadotAccountId(address: string): Uint8Array | null {
  const decoded = decodeBase58(address.trim());
  if (decoded === null || decoded.length !== 35) return null;
  if (decoded[0] !== 0) return null;
  const account = decoded.subarray(1, 33);
  const checksum = decoded.subarray(33, 35);
  const preimage = new Uint8Array([
    ...new TextEncoder().encode('SS58PRE'),
    0,
    ...account,
  ]);
  const expected = blake2b(preimage, { dkLen: 64 }).subarray(0, 2);
  if (checksum[0] !== expected[0] || checksum[1] !== expected[1]) {
    return null;
  }
  return account;
}

function bytesToHex(bytes: Uint8Array): string {
  return [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
}

/**
 * System.Account storage key: twox128("System") +
 * twox128("Account") (pinned prefix, verified live against
 * state_getKeysPaged) + blake2b-128(account) + account
 * (Blake2_128Concat).
 */
export function polkadotAccountStorageKey(address: string): string | null {
  const account = polkadotAccountId(address);
  if (account === null) return null;
  const hash = blake2b(account, { dkLen: 16 });
  return '0x26aa394eea5630e07c48ae0c9558cef7b99d880ec681799c0cf30e8886371da9'
    + bytesToHex(hash)
    + bytesToHex(account);
}

/**
 * AccountInfo SCALE: nonce/consumers/providers/sufficients
 * (4 x u32), then AccountData free/reserved/frozen (3 x u128)
 * and flags. The balance total is free + reserved; frozen is a
 * subset of free, never added again. A null result is an
 * account that does not exist: a genuine zero.
 */
export function parsePolkadotBalance(raw: unknown): string | null {
  if (!isRecord(raw)) return null;
  if (raw['error'] !== undefined) return null;
  const result = raw['result'];
  if (result === null) return '0';
  if (typeof result !== 'string' || !/^0x[0-9a-fA-F]+$/.test(result)) {
    return null;
  }
  const hex = result.slice(2);
  if (hex.length < 128 || hex.length % 2 !== 0) return null;
  const bytes = new Uint8Array(hex.length / 2);
  for (let i = 0; i < bytes.length; i++) {
    bytes[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  const u128le = (offset: number): bigint => {
    let value = 0n;
    for (let i = 15; i >= 0; i--) {
      value = (value << 8n) | BigInt(bytes[offset + i] as number);
    }
    return value;
  };
  return (u128le(16) + u128le(32)).toString();
}


/**
 * Hedera derived address to its DER-encoded Ed25519 public key:
 * 0.0.302a300506032b6570032100<64 hex>. The mirror node rejects
 * that form as an account id (400, probed live iteration 31),
 * but its account.publickey query resolves it. Null for the
 * account-id and alias forms, which are read directly.
 */
export function hederaPublicKey(address: string): string | null {
  const match = /^0\.0\.(302a300506032b6570032100[0-9a-f]{64})$/
    .exec(address.trim());
  return match === null ? null : (match[1] as string);
}

function hederaTinybars(raw: unknown): bigint | null {
  if (!isRecord(raw) || !isRecord(raw['balance'])) return null;
  const balance = raw['balance']['balance'];
  return typeof balance === 'number'
    && Number.isSafeInteger(balance)
    && balance >= 0
    ? BigInt(balance)
    : null;
}

/**
 * Mirror-node account list for one public key: the total is the
 * sum over the live accounts that key controls (a key can
 * control more than one; probed live). An empty list is an
 * account not created yet: a genuine zero. A next page is
 * unreadable here, never a partial sum.
 */
export function parseHederaAccountsBalance(raw: unknown): string | null {
  if (!isRecord(raw) || !Array.isArray(raw['accounts'])) return null;
  const links = raw['links'];
  if (isRecord(links) && links['next'] !== null
    && links['next'] !== undefined) {
    return null;
  }
  let total = 0n;
  for (const entry of raw['accounts'] as unknown[]) {
    if (!isRecord(entry)) return null;
    if (entry['deleted'] === true) continue;
    const value = hederaTinybars(entry);
    if (value === null) return null;
    total += value;
  }
  return total.toString();
}

/** Mirror-node single account (account id or alias form). */
export function parseHederaAccountBalance(raw: unknown): string | null {
  const value = hederaTinybars(raw);
  return value === null ? null : value.toString();
}

/**
 * Hyperliquid spot balances: the native figure for this chain
 * is spot HYPE (token 150, probed live iteration 31), not the
 * perp account value in USD and not HyperEVM native HYPE,
 * which is a separate chain here. The total is a decimal
 * string with up to 8 places (weiDecimals); convert with
 * string maths only. No HYPE entry is a genuine zero.
 */
export function parseHyperliquidBalance(raw: unknown): string | null {
  if (!isRecord(raw) || !Array.isArray(raw['balances'])) return null;
  for (const entry of raw['balances'] as unknown[]) {
    if (!isRecord(entry)) return null;
    if (entry['coin'] !== 'HYPE' || entry['token'] !== 150) continue;
    const total = entry['total'];
    if (typeof total !== 'string') return null;
    const match = /^(\d+)(?:\.(\d{1,8}))?$/.exec(total);
    if (match === null) return null;
    const whole = (match[1] as string).replace(/^0+(?=\d)/, '');
    const fraction = ((match[2] ?? '') + '00000000').slice(0, 8);
    const base = (whole === '0' ? '' : whole) + fraction;
    return base.replace(/^0+(?=\d)/, '');
  }
  return '0';
}

interface Attempt {
  value: string | null;
  source: string;
}

function postJson(body: unknown): RequestInit {
  return {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  };
}

/**
 * One balance read against the primary source, then the
 * fallback source when the primary fails or answers unreadably.
 * Stellar is the special case: Horizon answers 404 for an
 * account that does not exist, which for a validated address
 * is a genuine zero, not a failure to retry elsewhere.
 */
async function readBalance(
  spec: NativeBalanceSpec,
  address: string,
  transport: FetchTransport,
): Promise<Attempt> {
  const encoded = encodeURIComponent(address);
  const attempts: Array<{
    source: string;
    url: string;
    init?: RequestInit;
    parse: (raw: unknown) => string | null;
    notFoundIsZero?: boolean;
  }> = [];
  switch (spec.chain) {
    case 'xrp': {
      const body = {
        method: 'account_info',
        params: [{ account: address, ledger_index: 'validated' }],
      };
      attempts.push(
        { source: 'xrplcluster', url: 'https://xrplcluster.com', init: postJson(body), parse: parseXrpBalance },
      );
      break;
    }
    case 'stellar':
      attempts.push(
        { source: 'horizon', url: 'https://horizon.stellar.org/accounts/' + encoded, parse: parseStellarBalance, notFoundIsZero: true },
        { source: 'horizon-lobstr', url: 'https://horizon.stellar.lobstr.co/accounts/' + encoded, parse: parseStellarBalance, notFoundIsZero: true },
      );
      break;
    case 'near': {
      const body = {
        jsonrpc: '2.0',
        id: '1',
        method: 'query',
        params: { request_type: 'view_account', finality: 'final', account_id: address },
      };
      attempts.push(
        { source: 'near-rpc', url: 'https://rpc.mainnet.near.org', init: postJson(body), parse: parseNearBalance },
        { source: 'near-drpc', url: 'https://near.drpc.org', init: postJson(body), parse: parseNearBalance },
      );
      break;
    }
    case 'tezos':
      attempts.push(
        { source: 'tzbeta', url: 'https://rpc.tzbeta.net/chains/main/blocks/head/context/contracts/' + encoded + '/balance', parse: parseTezosBalance },
        { source: 'tzkt', url: 'https://rpc.tzkt.io/mainnet/chains/main/blocks/head/context/contracts/' + encoded + '/balance', parse: parseTezosBalance },
      );
      break;
    case 'algorand':
      attempts.push(
        { source: 'algonode', url: 'https://mainnet-api.algonode.cloud/v2/accounts/' + encoded, parse: parseAlgorandBalance },
        { source: 'nodely', url: 'https://mainnet-api.4160.nodely.dev/v2/accounts/' + encoded, parse: parseAlgorandBalance },
      );
      break;
    case 'kaspa':
      attempts.push(
        { source: 'kaspa-api', url: 'https://api.kaspa.org/addresses/' + encoded + '/balance', parse: parseKaspaBalance },
      );
      break;
    case 'filecoin': {
      const body = {
        jsonrpc: '2.0',
        id: 1,
        method: 'Filecoin.WalletBalance',
        params: [address],
      };
      attempts.push(
        { source: 'glif', url: 'https://api.node.glif.io/rpc/v1', init: postJson(body), parse: parseFilecoinBalance },
        { source: 'filfox', url: 'https://filfox.info/api/v1/address/' + encoded, parse: parseFilfoxBalance },
      );
      break;
    }
    case 'polkadot': {
      const key = polkadotAccountStorageKey(address);
      const body = {
        jsonrpc: '2.0',
        id: 1,
        method: 'state_getStorage',
        params: [key, null],
      };
      attempts.push(
        { source: 'polkadot-publicnode', url: 'https://polkadot-rpc.publicnode.com', init: postJson(body), parse: parsePolkadotBalance },
        { source: 'polkadot-io', url: 'https://rpc.polkadot.io', init: postJson(body), parse: parsePolkadotBalance },
      );
      break;
    }
    case 'hedera': {
      const publicKey = hederaPublicKey(address);
      if (publicKey !== null) {
        const query = '/api/v1/accounts?account.publickey='
          + publicKey + '&limit=100';
        attempts.push(
          { source: 'hedera-mirror', url: 'https://mainnet-public.mirrornode.hedera.com' + query, parse: parseHederaAccountsBalance },
          { source: 'hedera-mirror-2', url: 'https://mainnet.mirrornode.hedera.com' + query, parse: parseHederaAccountsBalance },
        );
      } else {
        // Account id or alias form. A 404 for a validated form
        // is an account not created yet: a genuine zero.
        attempts.push(
          { source: 'hedera-mirror', url: 'https://mainnet-public.mirrornode.hedera.com/api/v1/accounts/' + encoded, parse: parseHederaAccountBalance, notFoundIsZero: true },
          { source: 'hedera-mirror-2', url: 'https://mainnet.mirrornode.hedera.com/api/v1/accounts/' + encoded, parse: parseHederaAccountBalance, notFoundIsZero: true },
        );
      }
      break;
    }
    case 'hyperliquid': {
      const body = { type: 'spotClearinghouseState', user: address };
      // Single source: the api-ui host is the same operator,
      // probed agreeing live, but it is not an independent
      // fallback and would widen the CSP for no resilience.
      attempts.push(
        { source: 'hyperliquid-spot', url: 'https://api.hyperliquid.xyz/info', init: postJson(body), parse: parseHyperliquidBalance },
      );
      break;
    }
    default:
      break;
  }
  let lastError: unknown = new Error('No balance source configured.');
  for (const attempt of attempts) {
    try {
      const raw = await transport.request(attempt.url, attempt.init, TIMEOUT_MS);
      const value = attempt.parse(raw);
      if (value !== null) return { value, source: attempt.source };
      lastError = new Error(
        'Invalid response: expected a ' + spec.displayName + ' balance',
      );
    } catch (error: unknown) {
      if (attempt.notFoundIsZero === true
        && error instanceof Error
        && error.message === 'HTTP 404') {
        return { value: '0', source: attempt.source };
      }
      lastError = error;
    }
  }
  throw lastError;
}

export interface NativeBalanceOverrides {
  transport?: FetchTransport;
}

/** Builds the balance-only ChainAdapter for one native-balance chain. */
export function createNativeBalanceAdapter(
  spec: NativeBalanceSpec,
  overrides: NativeBalanceOverrides = {},
): ChainAdapter {
  const transport = overrides.transport ?? httpFetchTransport;

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const owner = address.trim();
    if (!isNativeBalanceAddress(spec.chain, owner)) {
      return { status: 'error', reason: 'Invalid ' + spec.displayName + ' address' };
    }
    let attempt: Attempt;
    try {
      attempt = await readBalance(spec, owner, transport);
    } catch (error: unknown) {
      return { status: 'error', reason: toAdapterError(error).reason };
    }
    if (attempt.value === null) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a ' + spec.displayName + ' balance',
      };
    }
    const now = Date.now();
    return {
      status: 'ok',
      data: {
        chain: spec.chain,
        address,
        networkId: spec.networkId,
        valueBaseUnits: attempt.value,
        decimals: spec.decimals,
        source: attempt.source,
        fetchedAt: now,
      },
      source: attempt.source,
      fetchedAt: now,
    };
  };

  const getHistory = async (): Promise<AdapterResult<AdapterTx[]>> =>
    unavailableResult('History is not connected for ' + spec.displayName + ' yet.');

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> =>
    unavailableResult('Fee-quote is not connected for ' + spec.displayName + ' yet.');

  const getTxInputs = async (
    _address: string,
  ): Promise<AdapterResult<TxInput>> =>
    unavailableResult('Transaction inputs are not connected for ' + spec.displayName + ' yet.');

  return {
    chain: spec.chain,
    networkId: spec.networkId,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast: createDisabledBroadcast(),
  };
}
