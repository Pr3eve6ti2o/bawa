/**
 * Token balances and token verification (token discovery).
 *
 * - ERC-20 `balanceOf` via raw JSON-RPC `eth_call` on the token chain's
 *   pinned RPC (the repo's own raw-RPC style, as in `eth.ts` — NOT
 *   viem `readContract`: the `call` action pulls viem's ABI coder +
 *   CCIP machinery into the shared chunks and blew the bundle budget
 *   by ~73 KB, measured 2026-11-22). Calldata is encoded by hand
 *   (4-byte selectors + 32-byte words) and returns are decoded with
 *   the small helpers below.
 * - TRC-20 `balanceOf` via TronGrid `triggerconstantcontract` (the
 *   read-only simulation path proven by the 2026-11-12 USDT dry run in
 *   docs/mainnet/MAINNET-GUIDE.md), sweeping Trongrid -> PublicNode
 *   (fix programme, 2026-11-28): Trongrid's keyless tier 429s the
 *   shared egress IP, so the token read falls through to PublicNode's
 *   full node the same way native TRX already does (adapters/trx.ts).
 * - Token verification for the Add Token flow: format + checksum,
 *   is-it-a-contract, on-chain name/symbol/decimals, balance sanity.
 *   Nothing is added until every check passes.
 * - CoinGecko contract lookup for the added token's price id (404 →
 *   null: the token is still added; its price then comes from the
 *   DexScreener / TonAPI fallback in token-prices, or shows
 *   "Price unavailable" when no source has it).
 *
 * Read-only throughout. No signing, no broadcast, no funds moved.
 */
import { hexToBytes, isAddress, sha256 } from 'viem';
import { decodeBase58, encodeBase58 } from '../../engine/address-codecs';
import { isRecord, readBoundedBodyJson } from '../guards';
import { CHAINS, resolveRpcEndpoints } from '../chains';
import type { ChainId } from '../../engine/boundary';
import { PRICE_PROVIDER_BASE_URL } from '../prices';
import {
  base64ToBytes,
  DEFAULT_TOKENS,
  isValidTronAddress,
  tokenKey,
  tronAddressToHex,
  validateEvmContractAddress,
  validateSolMintAddress,
  validateTokenMetadata,
  validateTonJettonAddress,
  validateTronContractAddress,
} from '../tokens';
import {
  endpointHost,
  httpFetchTransport,
  messageOf,
  toAdapterError,
  tryEndpoints,
  type AdapterBalance,
  type AdapterResult,
  type FetchTransport,
} from './types';
import { withRetry } from '../retry';
import { normalizeEvmAddress } from './evm';

export { isValidTronAddress, tronAddressToHex };
export type FetchTransportLike = FetchTransport;

/** Minimal EVM JSON-RPC client: only `request` is needed. viem's
 * PublicClient satisfies this structurally; tests inject a fake that
 * dispatches on the JSON-RPC method and the calldata selector. */
export interface EvmRpcClient {
  request(args: { method: string; params?: unknown[] }): Promise<unknown>;
  /** The endpoint that answered the last request, when known. */
  lastEndpoint?: () => string | undefined;
}

const TRONGRID_BASE_URL = 'https://api.trongrid.io';
// PublicNode TRON full node (fix programme, 2026-11-28): the second
// registry TRON endpoint and the TRC-20 fallback. Probed live
// 2026-11-28: POST /wallet/triggerconstantcontract answers 200 with
// the same shape as Trongrid — balanceOf for USDT
// TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t / owner
// TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5 returned 258880897 base units
// on both hosts, decimals() 6, and an OPTIONS preflight answers 204
// with access-control-allow-origin: *, so the browser POST passes
// CORS. TronScan cannot join this sweep: its API has no
// triggerconstantcontract (POST /api/triggerconstantcontract
// answers 405, probed the same day).
const PUBLIC_NODE_TRON_BASE_URL = 'https://tron-rpc.publicnode.com';

/** Ordered Trongrid-shaped base URLs for TRON token reads: an explicit
 * override wins, else the owner's resolved TRON endpoint list
 * (registry Trongrid -> PublicNode, or the owner's overrides), else
 * the two known hosts in that order. */
function tronTokenBaseUrls(baseUrl?: string): string[] {
  if (baseUrl !== undefined) return [baseUrl];
  const resolved = resolveRpcEndpoints('trx');
  if (resolved.length > 0) return resolved;
  return [TRONGRID_BASE_URL, PUBLIC_NODE_TRON_BASE_URL];
}

interface TokenBalanceInput {
  chain: ChainId;
  contract: string;
  ownerAddress: string;
  /** Known decimals (from the token record); read on-chain when omitted. */
  decimals?: number;
}

interface TokenBalanceDeps {
  evmClient?: EvmRpcClient;
  /** Injectable transport for TronGrid calls. */
  transport?: FetchTransport;
  tronBaseUrl?: string;
}

interface TokenMetadata {
  name: string;
  symbol: string;
  decimals: number;
}

type TokenVerification =
  | { ok: true; metadata: TokenMetadata; balanceBaseUnits: string }
  | { ok: false; error: string };

type MetadataResult =
  | { ok: true; metadata: TokenMetadata }
  | { ok: false; error: string };


/** Builds a minimal JSON-RPC client for an EVM chain from its pinned
 * RPC. Plain fetch on the repo's httpFetchTransport (10 s timeout),
 * not a viem client: the token path only needs `request`, and a viem
 * PublicClient's narrow method union is not assignable to EvmRpcClient
 * — and the viem client would pull the `call` action machinery back
 * into the shared chunks. RPC failover (UI/UX fixes, item 19): each
 * request sweeps the chain's resolved endpoint list (registry +
 * owner's overrides) in order and reports the answering endpoint
 * through lastEndpoint, so a balance that came through the backup
 * never claims the primary. */
/**
 * Shared JSON-RPC request loop behind evmClientForChain and
 * solRpcClient: sweep the chain's endpoints with withRetry, parse the
 * JSON-RPC envelope, remember the endpoint that answered.
 */
function createJsonRpcClient(
  urls: string[],
  operation: string,
  transport: FetchTransport,
): {
  request: (args: { method: string; params?: unknown[] }) => Promise<unknown>;
  lastEndpoint: () => string | undefined;
} {
  let id = 0;
  let lastEndpoint: string | undefined;
  return {
    request: async ({ method, params }) => {
      // Error-fix 2026-12-25 (pruned receipt/block): a null
      // eth_getTransactionReceipt or eth_getBlockByNumber
      // from one endpoint is not
      // proof the transaction is mempool-only — public RPCs
      // prune old receipts, so the primary can answer null
      // for a years-old mined transaction while a backup
      // still holds the receipt. A null receipt therefore
      // fails over like an error; only a null from EVERY
      // endpoint is returned as the mempool-only answer.
      // The counter resets per sweep so a withRetry re-sweep
      // re-checks every endpoint.
      let receiptAttempts = 0;
      const { result, endpoint } = await withRetry(
        () => {
          receiptAttempts = 0;
          return tryEndpoints(urls, async (url) => {
            receiptAttempts += 1;
            const body = await transport.request(url, {
              method: 'POST',
              headers: {
                'Content-Type': 'application/json',
                Accept: 'application/json',
              },
              body: JSON.stringify({
                jsonrpc: '2.0',
                id: (id += 1),
                method,
                params: params ?? [],
              }),
            });
            if (!isRecord(body)) throw new Error('Invalid RPC response');
            if ('error' in body) {
              const error = body['error'];
              const message =
                isRecord(error) && typeof error['message'] === 'string'
                  ? error['message']
                  : 'RPC error';
              // G-02: preserve the JSON-RPC error data (revert data) on
              // the thrown error so the pre-send simulation can decode
              // Error(string)/Panic reasons — the message alone often
              // carries no reason. withRetry re-throws this same
              // object, so the data reaches the caller.
              const thrown = new Error(message);
              if (isRecord(error) && typeof error['data'] === 'string') {
                (thrown as Error & { data?: string }).data = error['data'];
              }
              // R20: preserve the JSON-RPC error code too, so a
              // caller can pin an exact unsupported-feature shape
              // (code + message) instead of matching message text
              // alone. Additive: existing callers read message/data.
              if (isRecord(error) && typeof error['code'] === 'number') {
                (thrown as Error & { code?: number }).code = error['code'];
              }
              throw thrown;
            }
            const result = body['result'];
            if (
              result === null &&
              (method === 'eth_getTransactionReceipt' ||
                method === 'eth_getBlockByNumber') &&
              urls.length > 1
            ) {
              if (receiptAttempts < urls.length) {
                throw new Error(
                  'Receipt/block not found on this endpoint (possibly pruned); trying the next endpoint.',
                );
              }
            }
            return result;
          });
        },
        { operation },
      );
      lastEndpoint = endpoint;
      return result;
    },
    lastEndpoint: () => lastEndpoint,
  };
}

export function evmClientForChain(
  chain: ChainId,
  rpcUrl?: string,
  transport: FetchTransport = httpFetchTransport,
): EvmRpcClient {
  const urls =
    rpcUrl !== undefined ? [rpcUrl] : resolveRpcEndpoints(chain);
  return createJsonRpcClient(urls, `token-balances.${chain}.request`, transport);
}

const UNREADABLE_TOKEN = 'Could not read this token — check the address and try again';

// ERC-20 function selectors (first 4 bytes of keccak256(signature)).
const BALANCE_OF_SELECTOR = '0x70a08231';
const NAME_SELECTOR = '0x06fdde03';
const SYMBOL_SELECTOR = '0x95d89b41';
const DECIMALS_SELECTOR = '0x313ce567';

/**
 * Multicall3 batching (performance programme, Lane 3B, Rank 5).
 *
 * Multicall3 is a deployed contract interface, not code to copy —
 * no licence issue. One `tryAggregate(false, calls)` eth_call reads
 * every token's balanceOf in a single RPC round-trip; per-call
 * success flags mean one reverting token cannot fail the batch
 * (that token falls back to its own eth_call). A chain without a
 * Multicall3 deployment (eth_getCode returns 0x) falls back to
 * per-token reads entirely. Any batch-level failure — the chain-id
 * read, the deployment probe, the aggregate call, a malformed
 * return — falls back to the proven per-token path for every token,
 * so the batch is purely an optimisation: it can only save calls,
 * never change an answer.
 */

/** Multicall3 deployment: the same address on every EVM chain that has it. */
export const MULTICALL3_ADDRESS =
  '0xcA11bde05977b3631167028862bE2a173976CA11';

/** tryAggregate(bool,(address,bytes)[]) — verified against viem's toFunctionSelector. */
const TRY_AGGREGATE_SELECTOR = '0xbce38bd7';

/** Chains whose Multicall3 deployment was already proven live (eth_getCode). */
const multicallChains = new Set<ChainId>();

/** One 32-byte ABI word for a small integer. */
function abiWord(value: bigint): string {
  return value.toString(16).padStart(64, '0');
}

/**
 * tryAggregate calldata for balanceOf(owner) on each contract.
 * Hand-encoded, the file's own style: selector, requireSuccess
 * (false), the array offset, then one 160-byte tuple per call
 * (32 target + 32 calldata offset + 32 calldata length + 64
 * 36-byte calldata padded to a word). All calldatas are the same
 * length, so every tuple is exactly 160 bytes.
 *
 * CORRECTION (recovery, 2026-11-30): the lane's first draft used a
 * 128-byte stride and counted the length word in the offset base —
 * both wrong. Element offsets in a dynamic array are relative to
 * the array data AFTER the length word (the ABI convention viem's
 * encoder follows, and the decoder below assumes), and each tuple
 * is 160 bytes, not 128. The viem cross-check in the batch test
 * caught this: offsets must be count*32 + i*160 (96/256/416 for
 * three calls), not 32 + count*32 + i*128. With the wrong offsets
 * a real Multicall3 would misparse the calls, so the batch would
 * have failed on every live chain and silently fallen back.
 */
function encodeTryAggregateBalanceOf(
  contracts: string[],
  ownerAddress: string,
): string {
  const callData = `${BALANCE_OF_SELECTOR}${paddedAddress(ownerAddress)}`;
  // 0x + 4-byte selector + 32-byte word, padded to a 64-byte word.
  const callDataWord = callData.slice(2).padEnd(128, '0');
  const count = contracts.length;
  let out = TRY_AGGREGATE_SELECTOR;
  out += abiWord(0n); // requireSuccess = false
  out += abiWord(64n); // offset to the calls array
  out += abiWord(BigInt(count)); // array length
  // Offset table: tuple i starts at count * 32 (table) + i * 160
  // (tuple size), relative to the array data after the length word.
  for (let i = 0; i < count; i += 1) {
    out += abiWord(BigInt(count * 32 + i * 160));
  }
  for (let i = 0; i < count; i += 1) {
    const contract = contracts[i] as string;
    out += paddedAddress(contract); // target
    out += abiWord(64n); // calldata offset within the tuple
    out += abiWord(36n); // calldata length (4 selector + 32 word)
    out += callDataWord;
  }
  return out;
}

/**
 * Decode a tryAggregate return into per-call { success, returnData }
 * (returnData as a 0x hex string), or null when the shape is wrong.
 * Offsets are read from the table, never computed: a reverted call
 * returns empty bytes, so elements have different sizes.
 *
 * Coordinate system (ABI convention, verified against viem's
 * encoder): the return data is [array offset 0x20][length][offset
 * table][elements]. Element offsets are relative to the array data
 * AFTER the length word — i.e. relative to byte 64, where the table
 * starts — so an element's absolute position is 64 + its table
 * offset.
 *
 * CORRECTION (recovery, 2026-11-30): the lane's first draft used
 * 32 + elementOffset, counting the length word in the base — the
 * same off-by-32 error as the request encoder's first draft, and
 * the test's response helper shared it, so the two agreed with each
 * other while both disagreeing with real ABI encoding (viem rejects
 * the old hand-built response outright). With the wrong base the
 * decoder reads every element 32 bytes early and returns null on a
 * real Multicall3 return, so the batch would always have fallen
 * back to per-token reads — never wrong balances (the slice-length
 * check returns null), but the optimisation would never have run.
 * The response-side viem cross-check in the batch test pins this
 * convention now.
 */
function decodeTryAggregate(
  hex: string,
): { success: boolean; returnData: string }[] | null {
  const clean = hex.startsWith('0x') ? hex.slice(2) : hex;
  if (clean.length < 128 || clean.length % 2 !== 0) return null;
  const wordAt = (byteOffset: number): bigint | null => {
    const word = clean.slice(byteOffset * 2, byteOffset * 2 + 64);
    if (word.length !== 64 || !/^[0-9a-fA-F]+$/.test(word)) return null;
    try {
      return BigInt(`0x${word}`);
    } catch {
      return null;
    }
  };
  const arrayOffset = wordAt(0);
  if (arrayOffset === null || arrayOffset !== 32n) return null;
  const count = wordAt(32);
  if (count === null || count > 10000n) return null;
  const n = Number(count);
  const results: { success: boolean; returnData: string }[] = [];
  for (let i = 0; i < n; i += 1) {
    const elementOffset = wordAt(64 + i * 32);
    if (elementOffset === null) return null;
    // Element offsets are relative to the array data after the
    // length word (byte 64) — see the header comment above.
    const base = 64 + Number(elementOffset);
    const success = wordAt(base);
    const dataOffset = wordAt(base + 32);
    if (success === null || dataOffset === null) return null;
    const dataAt = base + Number(dataOffset);
    const length = wordAt(dataAt);
    if (length === null || length > 100000n) return null;
    const dataLen = Number(length);
    const data = clean.slice((dataAt + 32) * 2, (dataAt + 32 + dataLen) * 2);
    if (data.length !== dataLen * 2) return null;
    results.push({ success: success !== 0n, returnData: `0x${data}` });
  }
  return results;
}

/** 20-byte address hex (no 0x) left-padded to a 32-byte ABI word. */
function paddedAddress(address: string): string {
  return address.toLowerCase().replace(/^0x/, '').padStart(64, '0');
}

/** One read-only eth_call. Returns the raw hex result, or null. */
async function ethCall(
  client: EvmRpcClient,
  to: string,
  data: string,
): Promise<string | null> {
  const raw = await client.request({
    method: 'eth_call',
    params: [{ to, data }, 'latest'],
  });
  return typeof raw === 'string' ? raw : null;
}

/** Raw eth_getCode (the contract check). */
async function ethGetCode(client: EvmRpcClient, address: string): Promise<string | null> {
  const raw = await client.request({
    method: 'eth_getCode',
    params: [address, 'latest'],
  });
  return typeof raw === 'string' ? raw : null;
}

/** Raw eth_chainId, as a number, or null when unparsable. */
async function ethChainId(client: EvmRpcClient): Promise<number | null> {
  const raw = await client.request({ method: 'eth_chainId', params: [] });
  // Iter41: parseInt stops at the first bad character, so a
  // malformed identity answer such as "0x1junk" or "1junk"
  // read as chain 1 and gated balance reads as if the
  // endpoint had proved its chain. Only a plain bounded hex
  // quantity naming a positive safe integer is an identity,
  // as in the payment-confirmation and rpc-probe parsers.
  if (
    typeof raw !== 'string' ||
    raw.length > 66 ||
    !/^0x[0-9a-fA-F]+$/.test(raw)
  ) {
    return null;
  }
  const value = Number.parseInt(raw, 16);
  return Number.isSafeInteger(value) && value > 0 ? value : null;
}

/** ERC-20 metadata via raw eth_call. All three reads must succeed. */
async function fetchEvmTokenMetadata(input: {
  chain: ChainId;
  contract: string;
  evmClient?: EvmRpcClient;
}): Promise<MetadataResult> {
  const { chain, contract } = input;
  const config = CHAINS[chain];
  const client = input.evmClient ?? evmClientForChain(chain);
  let code: string | null;
  try {
    code = await ethGetCode(client, contract);
  } catch {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  if (code === null || code === '0x') {
    return {
      ok: false,
      error: `This address is not a token contract on ${config.displayName}`,
    };
  }
  try {
    const [nameRaw, symbolRaw, decimalsRaw] = await Promise.all([
      ethCall(client, contract, NAME_SELECTOR),
      ethCall(client, contract, SYMBOL_SELECTOR),
      ethCall(client, contract, DECIMALS_SELECTOR),
    ]);
    if (nameRaw === null || symbolRaw === null || decimalsRaw === null) {
      return { ok: false, error: UNREADABLE_TOKEN };
    }
    const name = decodeAbiString(nameRaw);
    const symbol = decodeAbiString(symbolRaw);
    const decimalsValue = decodeUint256Hex(decimalsRaw);
    if (name === null || symbol === null || decimalsValue === null) {
      return { ok: false, error: UNREADABLE_TOKEN };
    }
    const metadata = { name, symbol, decimals: Number(decimalsValue) };
    const problem = validateTokenMetadata(metadata.name, metadata.symbol, metadata.decimals);
    if (problem !== null) return { ok: false, error: problem };
    return { ok: true, metadata };
  } catch {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
}

/** One triggerconstantcontract read (bounded retry, read-only),
 * sweeping the TRON token endpoints in order (Trongrid -> PublicNode)
 * and reporting the one that answered. A per-endpoint failure — an
 * HTTP 429 from Trongrid, a malformed body, a reverted call — throws
 * inside the attempt so tryEndpoints moves on; only when every
 * endpoint fails does the whole sweep throw, and withRetry then
 * retries the sweep. This is the same shape as the EVM sweep in
 * createJsonRpcClient above (one withRetry around the whole sweep,
 * one raw attempt per endpoint), so a dead primary fails over after
 * one attempt, not nine. */
async function triggerConstant(input: {
  contract: string;
  ownerAddress: string;
  functionSelector: string;
  parameter: string;
  transport: FetchTransport;
  baseUrls: string[];
}): Promise<{
  ok: boolean;
  constantResult: string[];
  endpoint?: string;
  transportFailed: boolean;
}> {
  const ownerHex = tronAddressToHex(input.ownerAddress);
  const contractHex = tronAddressToHex(input.contract);
  if (ownerHex === null || contractHex === null) {
    return { ok: false, constantResult: [], transportFailed: false };
  }
  // Lane B L8: set when the transport itself throws on any endpoint.
  // An invalid response (a successful "no contract" answer) leaves it
  // false — the probe got an answer, the address is not a contract.
  let transportFailed = false;
  const attempt = async (baseUrl: string): Promise<string[]> => {
    let raw: unknown;
    try {
      raw = await input.transport.request(
        `${baseUrl}/wallet/triggerconstantcontract`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify({
            owner_address: ownerHex,
            contract_address: contractHex,
            function_selector: input.functionSelector,
            parameter: input.parameter,
            visible: false,
          }),
        },
      );
    } catch (error) {
      transportFailed = true;
      throw error;
    }
    if (!isRecord(raw)) {
      throw new Error('Invalid TRON triggerconstantcontract response');
    }
    const result = isRecord(raw['result']) ? raw['result']['result'] : undefined;
    const constant = raw['constant_result'];
    if (result !== true || !Array.isArray(constant)) {
      throw new Error('Invalid TRON triggerconstantcontract response');
    }
    return constant.filter((entry): entry is string => typeof entry === 'string');
  };
  try {
    const { result, endpoint } = await withRetry(
      () => tryEndpoints(input.baseUrls, attempt),
      { operation: 'trx.triggerconstantcontract' },
    );
    return { ok: true, constantResult: result, endpoint, transportFailed };
  } catch {
    return { ok: false, constantResult: [], transportFailed };
  }
}

/** 20-byte TRON address hex (no 0x41 prefix) left-padded to 32 bytes. */
function tronAddressParameter(ownerAddress: string): string | null {
  const hex = tronAddressToHex(ownerAddress);
  if (hex === null || !hex.startsWith('41')) return null;
  return hex.slice(2).padStart(64, '0');
}

function decodeUint256Hex(hex: string): bigint | null {
  const clean = hex.startsWith('0x') ? hex.slice(2) : hex;
  if (!/^[0-9a-fA-F]*$/.test(clean) || clean === '') return null;
  try {
    return BigInt(`0x${clean}`);
  } catch {
    return null;
  }
}

/** ABI-encoded string return: 32-byte offset, 32-byte length, UTF-8 data.
 * Some older tokens return a bare 32-byte word instead (bytes32 name /
 * symbol, e.g. MKR) — that decodes as UTF-8 with trailing NULs trimmed. */
function decodeAbiString(hex: string): string | null {
  const clean = hex.startsWith('0x') ? hex.slice(2) : hex;
  let bytes: Uint8Array;
  try {
    bytes = hexToBytes(`0x${clean}`);
  } catch {
    return null;
  }
  if (bytes.length === 32) {
    let end = bytes.length;
    while (end > 0 && bytes[end - 1] === 0) end -= 1;
    try {
      return new TextDecoder('utf-8', { fatal: true }).decode(bytes.subarray(0, end));
    } catch {
      return null;
    }
  }
  if (bytes.length < 64) return null;
  const lengthHex = [...bytes.subarray(32, 64)]
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
  const length = Number(decodeUint256Hex(lengthHex) ?? -1n);
  if (!Number.isSafeInteger(length) || length < 0 || length > 10000) return null;
  if (bytes.length < 64 + length) return null;
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes.subarray(64, 64 + length));
  } catch {
    return null;
  }
}

/** TRC-20 metadata via triggerconstantcontract. All three reads must succeed. */
export async function fetchTronTokenMetadata(input: {
  contract: string;
  ownerAddress: string;
  transport?: FetchTransport;
  baseUrl?: string;
  baseUrls?: string[];
}): Promise<MetadataResult> {
  const transport = input.transport ?? httpFetchTransport;
  // The owner's RPC list applies here too (item 19): a custom
  // Trongrid-shaped endpoint replaces the default for token reads.
  // The list is swept in order (Trongrid -> PublicNode), so a
  // Trongrid 429 falls through to PublicNode instead of failing the
  // metadata read.
  const baseUrls = input.baseUrls ?? tronTokenBaseUrls(input.baseUrl);
  // Probe first: a non-contract / nonexistent address fails here.
  const probe = await triggerConstant({
    contract: input.contract,
    ownerAddress: input.ownerAddress,
    functionSelector: 'decimals()',
    parameter: '',
    transport,
    baseUrls,
  });
  // Lane B L8: a probe that never got an answer is "could not read",
  // not "not a token contract". An empty constant result on a probe
  // that answered is still a non-contract address.
  if (!probe.ok) {
    return {
      ok: false,
      error: probe.transportFailed
        ? UNREADABLE_TOKEN
        : 'This address is not a token contract on TRON',
    };
  }
  if (probe.constantResult.length === 0) {
    return {
      ok: false,
      error: 'This address is not a token contract on TRON',
    };
  }
  const decimalsValue = decodeUint256Hex(probe.constantResult[0] ?? '');
  const [nameResult, symbolResult] = await Promise.all([
    triggerConstant({
      contract: input.contract,
      ownerAddress: input.ownerAddress,
      functionSelector: 'name()',
      parameter: '',
      transport,
      baseUrls,
    }),
    triggerConstant({
      contract: input.contract,
      ownerAddress: input.ownerAddress,
      functionSelector: 'symbol()',
      parameter: '',
      transport,
      baseUrls,
    }),
  ]);
  const name =
    nameResult.ok && nameResult.constantResult[0] !== undefined
      ? decodeAbiString(nameResult.constantResult[0])
      : null;
  const symbol =
    symbolResult.ok && symbolResult.constantResult[0] !== undefined
      ? decodeAbiString(symbolResult.constantResult[0])
      : null;
  if (name === null || symbol === null || decimalsValue === null) {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  const decimals = Number(decimalsValue);
  const metadata = { name, symbol, decimals };
  const problem = validateTokenMetadata(metadata.name, metadata.symbol, metadata.decimals);
  if (problem !== null) return { ok: false, error: problem };
  return { ok: true, metadata };
}

/** Host of a chain's pinned RPC, used as the balance source label. */
function rpcHost(chain: ChainId): string {
  const url = CHAINS[chain].rpcEndpoints[0];
  if (url === undefined) return 'evm-rpc';
  try {
    return new URL(url).hostname;
  } catch {
    return url;
  }
}

/** Decimals of a default token, by chain + contract (case-insensitive key). */
function defaultTokenDecimals(chain: ChainId, contract: string): number | undefined {
  const key = tokenKey(chain, contract);
  return DEFAULT_TOKENS.find(
    (candidate) => tokenKey(candidate.chain, candidate.contract) === key,
  )?.decimals;
}

/**
 * Decimals for an ERC-20 balance: caller-known first, then the
 * verified default-token table, then an on-chain read — a balance
 * must never fail just because the decimals read is unavailable.
 * Returns undefined when no source has them; the caller reports an
 * unreadable token (or falls back per-token, in the batch path).
 */
async function resolveErc20Decimals(input: {
  chain: ChainId;
  contract: string;
  decimals?: number;
  evmClient: EvmRpcClient;
}): Promise<number | undefined> {
  let decimals = input.decimals ?? defaultTokenDecimals(input.chain, input.contract);
  if (decimals === undefined) {
    const decimalsRaw = await ethCall(input.evmClient, input.contract, DECIMALS_SELECTOR);
    const decimalsValue = decimalsRaw === null ? null : decodeUint256Hex(decimalsRaw);
    // The on-chain read is untrusted input like any other: accept
    // only the 0-36 range the metadata path validates, so an absurd
    // decimals() cannot reach the formatter's padStart (A-5). An
    // out-of-range value leaves decimals undefined.
    if (decimalsValue !== null && decimalsValue <= 36n) {
      decimals = Number(decimalsValue);
    }
  }
  return decimals;
}

/** ERC-20 balanceOf via raw eth_call. */
async function fetchErc20Balance(input: {
  chain: ChainId;
  contract: string;
  ownerAddress: string;
  decimals?: number;
  evmClient?: EvmRpcClient;
}): Promise<AdapterResult<AdapterBalance>> {
  const { chain, contract } = input;
  // C-M06: Ronin wallets present their address as `ronin:0x…` — a
  // valid owner, but `isAddress` rejects it and `paddedAddress`
  // would encode the prefix into the balanceOf calldata. Normalise
  // once here so every EVM read path (and the returned `address:`)
  // uses the canonical 0x form; native RON already worked, this
  // fixes user-added Ronin tokens.
  const ownerAddress = normalizeEvmAddress(input.ownerAddress);
  const config = CHAINS[chain];
  if (!isAddress(ownerAddress)) {
    return { status: 'error', reason: 'Invalid owner address' };
  }
  const client = input.evmClient ?? evmClientForChain(chain);
  try {
    const chainId = await ethChainId(client);
    if (chainId === null) {
      return { status: 'error', reason: 'Invalid response: expected a chain id' };
    }
    if (config.evmChainId !== null && chainId !== config.evmChainId) {
      return {
        status: 'error',
        reason:
          `Network identity mismatch: expected chain ${config.evmChainId} ` +
          `(${config.networkId}), got ${chainId}.`,
      };
    }
    const balanceRaw = await ethCall(
      client,
      contract,
      `${BALANCE_OF_SELECTOR}${paddedAddress(ownerAddress)}`,
    );
    const balance = balanceRaw === null ? null : decodeUint256Hex(balanceRaw);
    if (balance === null) {
      return { status: 'error', reason: 'Invalid response: expected a balance' };
    }
    const decimals = await resolveErc20Decimals({
      chain,
      contract,
      decimals: input.decimals,
      evmClient: client,
    });
    if (decimals === undefined) {
      return { status: 'error', reason: UNREADABLE_TOKEN };
    }
    const lastEndpoint = client.lastEndpoint?.();
    const source =
      lastEndpoint !== undefined ? endpointHost(lastEndpoint) : rpcHost(chain);
    return {
      status: 'ok',
      data: {
        chain,
        address: ownerAddress,
        networkId: config.networkId,
        valueBaseUnits: balance.toString(),
        decimals,
        source,
        fetchedAt: Date.now(),
      },
      source,
      fetchedAt: Date.now(),
    };
  } catch (error: unknown) {
    return toAdapterError(error);
  }
}

export interface TokenBalanceBatchToken {
  contract: string;
  decimals?: number;
}

export interface TokenBalanceBatchInput {
  chain: ChainId;
  tokens: TokenBalanceBatchToken[];
  ownerAddress: string;
}

/**
 * Token balances for several ERC-20 tokens on one EVM chain in ONE
 * Multicall3 tryAggregate call (see the header above). Results are
 * aligned with `tokens` by index. A token whose call reverts falls
 * back to its own eth_call; a batch-level failure falls back to
 * per-token reads for every token. Non-EVM chains are not batched
 * (they have their own read paths) and fall straight through to the
 * per-token reads.
 */
export async function fetchTokenBalances(
  input: TokenBalanceBatchInput,
  deps: TokenBalanceDeps = {},
): Promise<AdapterResult<AdapterBalance>[]> {
  const { chain, tokens } = input;
  // C-M06: as in fetchErc20Balance — a `ronin:0x…` owner must be
  // normalised before the Multicall3 calldata is built, or the
  // batch encodes the prefix into the balanceOf argument.
  const ownerAddress = normalizeEvmAddress(input.ownerAddress);
  const perToken = (): Promise<AdapterResult<AdapterBalance>[]> =>
    Promise.all(
      tokens.map((token) =>
        fetchErc20Balance({
          chain,
          contract: token.contract,
          ownerAddress,
          decimals: token.decimals,
          evmClient: deps.evmClient,
        }),
      ),
    );
  if (tokens.length === 0) return [];
  const config = CHAINS[chain];
  if (config.evmChainId === null) return perToken();
  const client = deps.evmClient ?? evmClientForChain(chain);
  try {
    const chainId = await ethChainId(client);
    if (chainId === null) return perToken();
    if (chainId !== config.evmChainId) return perToken();
    if (!multicallChains.has(chain)) {
      const code = await ethGetCode(client, MULTICALL3_ADDRESS);
      if (code === null || code === '0x') return perToken();
      multicallChains.add(chain);
    }
    const raw = await ethCall(
      client,
      MULTICALL3_ADDRESS,
      encodeTryAggregateBalanceOf(
        tokens.map((token) => token.contract),
        ownerAddress,
      ),
    );
    if (raw === null) return perToken();
    const decoded = decodeTryAggregate(raw);
    if (decoded === null || decoded.length !== tokens.length) {
      return perToken();
    }
    const lastEndpoint = client.lastEndpoint?.();
    const source =
      lastEndpoint !== undefined ? endpointHost(lastEndpoint) : rpcHost(chain);
    return await Promise.all(
      tokens.map(async (token, index) => {
        const call = decoded[index] as {
          success: boolean;
          returnData: string;
        };
        const fallback = (): Promise<AdapterResult<AdapterBalance>> =>
          fetchErc20Balance({
            chain,
            contract: token.contract,
            ownerAddress,
            decimals: token.decimals,
            evmClient: deps.evmClient,
          });
        if (!call.success) {
          // One reverting token must not fail the batch.
          return fallback();
        }
        const balance = decodeUint256Hex(call.returnData);
        if (balance === null) return fallback();
        const decimals = await resolveErc20Decimals({
          chain,
          contract: token.contract,
          decimals: token.decimals,
          evmClient: client,
        });
        if (decimals === undefined) {
          return { status: 'error', reason: UNREADABLE_TOKEN };
        }
        return {
          status: 'ok',
          data: {
            chain,
            address: ownerAddress,
            networkId: config.networkId,
            valueBaseUnits: balance.toString(),
            decimals,
            source,
            fetchedAt: Date.now(),
          },
          source,
          fetchedAt: Date.now(),
        };
      }),
    );
  } catch {
    return perToken();
  }
}

/** TRC-20 balanceOf via triggerconstantcontract, sweeping the TRON
 * token endpoints in order (Trongrid -> PublicNode). */
async function fetchTrc20Balance(input: {
  contract: string;
  ownerAddress: string;
  decimals?: number;
  transport?: FetchTransport;
  baseUrl?: string;
}): Promise<AdapterResult<AdapterBalance>> {
  const transport = input.transport ?? httpFetchTransport;
  // The owner's RPC list applies here too (item 19): a custom
  // Trongrid-shaped endpoint replaces the default for token reads.
  // The list is swept in order (Trongrid -> PublicNode), so a
  // Trongrid 429 falls through to PublicNode instead of dropping
  // the balance.
  const baseUrls = tronTokenBaseUrls(input.baseUrl);
  const parameter = tronAddressParameter(input.ownerAddress);
  if (parameter === null) {
    return { status: 'error', reason: 'Invalid owner address' };
  }
  const result = await triggerConstant({
    contract: input.contract,
    ownerAddress: input.ownerAddress,
    functionSelector: 'balanceOf(address)',
    parameter,
    transport,
    baseUrls,
  });
  if (!result.ok || result.constantResult.length === 0) {
    return { status: 'error', reason: UNREADABLE_TOKEN };
  }
  const balance = decodeUint256Hex(result.constantResult[0] ?? '');
  if (balance === null) {
    return { status: 'error', reason: 'Invalid response: expected a balance' };
  }
  let decimals = input.decimals ?? defaultTokenDecimals('trx', input.contract);
  if (decimals === undefined) {
    const metadata = await fetchTronTokenMetadata({
      contract: input.contract,
      ownerAddress: input.ownerAddress,
      transport,
      baseUrls,
    });
    if (!metadata.ok) {
      return { status: 'error', reason: metadata.error };
    }
    decimals = metadata.metadata.decimals;
  }
  // The source is the endpoint that actually answered — a balance
  // that came through PublicNode must never claim Trongrid (the
  // same rule as the EVM client's lastEndpoint).
  const source =
    result.endpoint !== undefined
      ? endpointHost(result.endpoint)
      : endpointHost(baseUrls[0] ?? TRONGRID_BASE_URL);
  return {
    status: 'ok',
    data: {
      chain: 'trx',
      address: input.ownerAddress,
      networkId: CHAINS.trx.networkId,
      valueBaseUnits: balance.toString(),
      decimals,
      source,
      fetchedAt: Date.now(),
    },
    source,
    fetchedAt: Date.now(),
  };
}

/**
 * Token balance for one token record + owner address. EVM chains read
 * ERC-20 balanceOf on the token chain's pinned RPC; TRON reads TRC-20
 * balanceOf via TronGrid; Solana reads SPL token accounts on the SOL
 * RPC; TON reads the Jetton balance via TonAPI. A zero balance is a
 * real balance (status ok).
 */
export async function fetchTokenBalance(
  input: TokenBalanceInput,
  deps: TokenBalanceDeps = {},
): Promise<AdapterResult<AdapterBalance>> {
  if (input.chain === 'sol') {
    return fetchSplTokenBalance({
      contract: input.contract,
      ownerAddress: input.ownerAddress,
      decimals: input.decimals,
      transport: deps.transport,
    });
  }
  if (input.chain === 'ton') {
    return fetchJettonTokenBalance({
      contract: input.contract,
      ownerAddress: input.ownerAddress,
      decimals: input.decimals,
      transport: deps.transport,
    });
  }
  if (input.chain === 'trx') {
    return fetchTrc20Balance({
      contract: input.contract,
      ownerAddress: input.ownerAddress,
      decimals: input.decimals,
      transport: deps.transport,
      baseUrl: deps.tronBaseUrl,
    });
  }
  return fetchErc20Balance({
    chain: input.chain,
    contract: input.contract,
    ownerAddress: input.ownerAddress,
    decimals: input.decimals,
    evmClient: deps.evmClient,
  });
}

// --- Solana SPL tokens (UI/UX fixes, item 13) ---------------------------
// Read-only JSON-RPC against the SOL endpoints (primary + fallback,
// item-19 sweep): the mint account proves the mint exists and carries
// the decimals; the Metaplex metadata account carries the name/symbol;
// the balance is read from the owner's associated token account
// (ATA) via getAccountInfo — getTokenAccountsByOwner is an indexed
// method PublicNode refuses (-32602, "Indexed requests require a
// personal token", probed live 2026-11-24) and the fallback endpoint
// is down, so the indexed read cannot work here at all.

const SOL_TOKEN_PROGRAM = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA';
const SOL_TOKEN_2022_PROGRAM = 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb';
const METAPLEX_METADATA_PROGRAM =
  'metaqbxxUerdq28cj1RbAWkYQm3ybzjb6a8bt518x1s';

/** Minimal Solana JSON-RPC client, mirroring evmClientForChain. */
function solRpcClient(transport: FetchTransport = httpFetchTransport): {
  request: (args: { method: string; params?: unknown[] }) => Promise<unknown>;
  lastEndpoint: () => string | undefined;
} {
  return createJsonRpcClient(
    resolveRpcEndpoints('sol'),
    'token-balances.sol.request',
    transport,
  );
}

/** Base64 → bytes (atob is standard base64 only). Returns null on bad input. */
function decodeBase64(value: string): Uint8Array | null {
  try {
    return base64ToBytes(atob(value));
  } catch {
    return null;
  }
}

/**
 * One length-prefixed (u32 LE + bytes) string from a Metaplex metadata
 * account: name at offset 65, symbol after it, uri after that. The
 * offsets are the field starts (length prefix included). Real accounts
 * pad the strings to fixed widths (name 32, symbol 10, uri 200) with
 * trailing NUL bytes — the length prefix records the padded length, so
 * the decoded value is stripped of trailing NULs (verified live
 * against the real USDC metadata account, 2026-11-23).
 */
function parseMetaplexString(
  data: Uint8Array,
  offset: number,
): { value: string; next: number } | null {
  if (offset + 4 > data.length) return null;
  const length = new DataView(
    data.buffer,
    data.byteOffset + offset,
    4,
  ).getUint32(0, true);
  if (length > 200 || offset + 4 + length > data.length) return null;
  try {
    const raw = new TextDecoder('utf-8', { fatal: true }).decode(
      data.subarray(offset + 4, offset + 4 + length),
    );
    const value = raw.replace(/\0+$/, '');
    if (value === '') return null;
    return { value, next: offset + 4 + length };
  } catch {
    return null;
  }
}

/** SPL metadata: the mint account's decimals + the Metaplex name/symbol. */
async function fetchSplTokenMetadata(input: {
  contract: string;
  transport?: FetchTransport;
}): Promise<MetadataResult> {
  const { contract } = input;
  const client = solRpcClient(input.transport);
  let account: unknown;
  try {
    account = await client.request({
      method: 'getAccountInfo',
      params: [contract, { encoding: 'jsonParsed' }],
    });
  } catch {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  const value = isRecord(account) ? account['value'] : undefined;
  if (!isRecord(value)) {
    return {
      ok: false,
      error: 'This address is not a token mint on Solana',
    };
  }
  const owner = typeof value['owner'] === 'string' ? value['owner'] : '';
  if (owner === SOL_TOKEN_2022_PROGRAM) {
    // Phase 4 (3A F17): Token-2022 is out of scope — the balance and
    // send paths assume the classic SPL program, so a 2022 mint would
    // show balance 0 and its send would fail. It is refused here
    // instead of being added unusable.
    return {
      ok: false,
      error: 'Token-2022 mints are not supported yet — only classic SPL tokens can be added.',
    };
  }
  if (owner !== SOL_TOKEN_PROGRAM) {
    return {
      ok: false,
      error: 'This address is not a token mint on Solana',
    };
  }
  const data = isRecord(value['data']) ? value['data'] : undefined;
  const parsed = isRecord(data) ? data['parsed'] : undefined;
  const info = isRecord(parsed) ? parsed['info'] : undefined;
  const decimals =
    isRecord(info) && typeof info['decimals'] === 'number'
      ? info['decimals']
      : undefined;
  if (decimals === undefined) {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  // Lane A: the metadata account is read by its program-derived
  // address (seeds ["metadata", program, mint]) with a plain
  // getAccountInfo — NOT getProgramAccounts. The wallet's primary
  // Solana RPC (PublicNode) refuses indexed requests ("Indexed
  // requests require a personal token", -32602), so the old
  // getProgramAccounts lookup failed for EVERY mint, real or fake,
  // and no SPL token could ever be added by contract (found live,
  // 2026-11-24: real BONK refused with "Could not read this token").
  // The PDA derivation is the same pure math as the ATA derivation
  // below (deriveAssociatedTokenAddress) — no new dependency, and
  // the balance read already avoided indexed methods for the same
  // reason (see the getTokenAccountsByOwner note in the tests).
  const metadataAddress = deriveMetaplexMetadataAddress(contract);
  if (metadataAddress === null) {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  let metadataAccount: unknown;
  try {
    metadataAccount = await client.request({
      method: 'getAccountInfo',
      params: [metadataAddress, { encoding: 'base64' }],
    });
  } catch {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  const metadataValue = isRecord(metadataAccount)
    ? metadataAccount['value']
    : undefined;
  if (metadataValue === null || metadataValue === undefined) {
    return {
      ok: false,
      error: 'No Metaplex metadata found for this mint',
    };
  }
  const accountData = isRecord(metadataValue)
    ? metadataValue['data']
    : undefined;
  if (
    !Array.isArray(accountData) ||
    typeof accountData[0] !== 'string'
  ) {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  const bytes = decodeBase64(accountData[0]);
  // Metaplex MetadataV1: 1-byte key (4), 32-byte update authority,
  // 32-byte mint, then length-prefixed name, symbol, uri. The PDA
  // seeds include this mint, so the account can only be this mint's
  // metadata.
  if (bytes === null || bytes.length < 69 || bytes[0] !== 4) {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  const name = parseMetaplexString(bytes, 65);
  if (name === null) return { ok: false, error: UNREADABLE_TOKEN };
  const symbol = parseMetaplexString(bytes, name.next);
  if (symbol === null) return { ok: false, error: UNREADABLE_TOKEN };
  const metadata = { name: name.value, symbol: symbol.value, decimals };
  const problem = validateTokenMetadata(
    metadata.name,
    metadata.symbol,
    metadata.decimals,
  );
  if (problem !== null) return { ok: false, error: problem };
  return { ok: true, metadata };
}

/** SPL balanceOf: the owner's associated token account (ATA) for the mint. */
/**
 * SPL balanceOf: the owner's associated token account (ATA) for the
 * mint, read with getAccountInfo (jsonParsed). The ATA derivation is
 * the verified pure-PDA function below; no indexed RPC is involved.
 * No account at the ATA means the owner holds none of this token —
 * an exact zero, not an error. The send path spends from this same
 * ATA, so this is the spendable balance (auxiliary non-ATA token
 * accounts are out of scope: the wallet only ever receives into the
 * ATA). A token account whose parsed owner is not the queried owner
 * is a derivation drift, not a balance — it fails loudly.
 */
async function fetchSplTokenBalance(input: {
  contract: string;
  ownerAddress: string;
  decimals?: number;
  transport?: FetchTransport;
}): Promise<AdapterResult<AdapterBalance>> {
  const ata = deriveAssociatedTokenAddress(input.ownerAddress, input.contract);
  if (ata === null) {
    return {
      status: 'error',
      reason: 'Invalid Solana owner or token mint address.',
    };
  }
  const client = solRpcClient(input.transport);
  try {
    const raw = await client.request({
      method: 'getAccountInfo',
      params: [ata, { encoding: 'jsonParsed' }],
    });
    // L-18: a present-but-null `value` is the RPC's no-account signal
    // — an exact zero. A missing `value` key (or a non-object answer,
    // or a present-but-not-an-object `value`) is a malformed answer,
    // not a balance, and must never read as zero.
    if (!isRecord(raw) || !('value' in raw)) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a balance',
      };
    }
    const value = raw['value'];
    if (value !== null && !isRecord(value)) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a balance',
      };
    }
    let amount = 0n;
    if (isRecord(value)) {
      const data = isRecord(value['data']) ? value['data'] : undefined;
      const parsed = isRecord(data) ? data['parsed'] : undefined;
      const info = isRecord(parsed) ? parsed['info'] : undefined;
      const tokenAmount = isRecord(info) ? info['tokenAmount'] : undefined;
      const amountStr =
        isRecord(tokenAmount) && typeof tokenAmount['amount'] === 'string'
          ? tokenAmount['amount']
          : undefined;
      const owner =
        isRecord(info) && typeof info['owner'] === 'string'
          ? info['owner']
          : undefined;
      if (
        amountStr === undefined ||
        !/^[0-9]+$/.test(amountStr) ||
        owner !== input.ownerAddress
      ) {
        return {
          status: 'error',
          reason: 'Invalid response: expected a balance',
        };
      }
      amount = BigInt(amountStr);
    }
    let decimals = input.decimals;
    if (decimals === undefined) {
      const metadata = await fetchSplTokenMetadata({
        contract: input.contract,
        transport: input.transport,
      });
      if (!metadata.ok) {
        return { status: 'error', reason: metadata.error };
      }
      decimals = metadata.metadata.decimals;
    }
    const source =
      client.lastEndpoint() !== undefined
        ? endpointHost(client.lastEndpoint() as string)
        : rpcHost('sol');
    return {
      status: 'ok',
      data: {
        chain: 'sol',
        address: input.ownerAddress,
        networkId: CHAINS.sol.networkId,
        valueBaseUnits: amount.toString(),
        decimals,
        source,
        fetchedAt: Date.now(),
      },
      source,
      fetchedAt: Date.now(),
    };
  } catch (error: unknown) {
    return toAdapterError(error);
  }
}

/** Full SPL verification for the Add Token flow (same checks as EVM). */
/**
 * Shared tail of the four Add Token verifications (SPL, Jetton, EVM,
 * TRON): a failed balance read is reported, never mapped to zero.
 */
function verificationOutcome(
  metadata: TokenMetadata,
  balance: AdapterResult<AdapterBalance>,
): TokenVerification {
  if (balance.status !== 'ok') {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  return {
    ok: true,
    metadata,
    balanceBaseUnits: balance.data.valueBaseUnits,
  };
}

export async function verifySplToken(input: {
  contract: string;
  ownerAddress: string;
  transport?: FetchTransport;
}): Promise<TokenVerification> {
  const format = validateSolMintAddress(input.contract);
  if (!format.ok) return { ok: false, error: format.error };
  const metadata = await fetchSplTokenMetadata({
    contract: format.normalized,
    transport: input.transport,
  });
  if (!metadata.ok) return { ok: false, error: metadata.error };
  const balance = await fetchSplTokenBalance({
    contract: format.normalized,
    ownerAddress: input.ownerAddress,
    decimals: metadata.metadata.decimals,
    transport: input.transport,
  });
  return verificationOutcome(metadata.metadata, balance);
}

// --- TON Jettons (UI/UX fixes, item 13) ---------------------------------
// TonAPI (keyless, already the TON balance fallback in item 19 and
// already in the CSP): structured Jetton metadata + the owner's Jetton
// balance, no BOC cell parsing. TonCenter runGetMethod would return the
// metadata as a BOC cell needing a full cell parser; TonAPI answers the
// same facts as JSON.

const TONAPI_BASE_URL = 'https://tonapi.io';

async function tonApiGet(
  path: string,
  transport: FetchTransport,
): Promise<unknown> {
  return withRetry(
    () =>
      transport.request(`${TONAPI_BASE_URL}${path}`, {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }),
    { operation: 'token-balances.tonapi' },
  );
}

/** Jetton metadata from TonAPI. 404 → not a Jetton master. */
async function fetchJettonTokenMetadata(input: {
  contract: string;
  transport?: FetchTransport;
}): Promise<MetadataResult> {
  const transport = input.transport ?? httpFetchTransport;
  let body: unknown;
  try {
    body = await tonApiGet(`/v2/jettons/${input.contract}`, transport);
  } catch (error: unknown) {
    if (messageOf(error).includes('HTTP 404')) {
      return {
        ok: false,
        error: 'This address is not a Jetton master on TON',
      };
    }
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  if (!isRecord(body)) return { ok: false, error: UNREADABLE_TOKEN };
  const metadata = isRecord(body['metadata']) ? body['metadata'] : undefined;
  const name =
    metadata !== undefined && typeof metadata['name'] === 'string'
      ? metadata['name']
      : undefined;
  const symbol =
    metadata !== undefined && typeof metadata['symbol'] === 'string'
      ? metadata['symbol']
      : undefined;
  const decimalsRaw = metadata !== undefined ? metadata['decimals'] : undefined;
  const decimals =
    typeof decimalsRaw === 'number'
      ? decimalsRaw
      : typeof decimalsRaw === 'string'
        ? Number(decimalsRaw)
        : undefined;
  if (
    name === undefined ||
    symbol === undefined ||
    decimals === undefined ||
    !Number.isInteger(decimals)
  ) {
    return { ok: false, error: UNREADABLE_TOKEN };
  }
  const meta = { name, symbol, decimals };
  const problem = validateTokenMetadata(meta.name, meta.symbol, meta.decimals);
  if (problem !== null) return { ok: false, error: problem };
  return { ok: true, metadata: meta };
}

/** Jetton balanceOf via TonAPI. A missing jetton wallet is a real zero. */
async function fetchJettonTokenBalance(input: {
  contract: string;
  ownerAddress: string;
  decimals?: number;
  transport?: FetchTransport;
}): Promise<AdapterResult<AdapterBalance>> {
  const transport = input.transport ?? httpFetchTransport;
  let balance = '0';
  try {
    const body = await tonApiGet(
      `/v2/accounts/${input.ownerAddress}/jettons/${input.contract}`,
      transport,
    );
    const raw = isRecord(body) ? body['balance'] : undefined;
    if (typeof raw !== 'string' || !/^[0-9]+$/.test(raw)) {
      return { status: 'error', reason: 'Invalid response: expected a balance' };
    }
    balance = raw;
  } catch (error: unknown) {
    if (messageOf(error).includes('HTTP 404')) {
      balance = '0';
    } else {
      return toAdapterError(error);
    }
  }
  let decimals = input.decimals;
  if (decimals === undefined) {
    const metadata = await fetchJettonTokenMetadata({
      contract: input.contract,
      transport,
    });
    if (!metadata.ok) {
      return { status: 'error', reason: metadata.error };
    }
    decimals = metadata.metadata.decimals;
  }
  return {
    status: 'ok',
    data: {
      chain: 'ton',
      address: input.ownerAddress,
      networkId: CHAINS.ton.networkId,
      valueBaseUnits: balance,
      decimals,
      source: 'tonapi',
      fetchedAt: Date.now(),
    },
    source: 'tonapi',
    fetchedAt: Date.now(),
  };
}

/** Full Jetton verification for the Add Token flow (same checks as EVM). */
export async function verifyJettonToken(input: {
  contract: string;
  ownerAddress: string;
  transport?: FetchTransport;
}): Promise<TokenVerification> {
  const format = validateTonJettonAddress(input.contract);
  if (!format.ok) return { ok: false, error: format.error };
  const metadata = await fetchJettonTokenMetadata({
    contract: format.normalized,
    transport: input.transport,
  });
  if (!metadata.ok) return { ok: false, error: metadata.error };
  const balance = await fetchJettonTokenBalance({
    contract: format.normalized,
    ownerAddress: input.ownerAddress,
    decimals: metadata.metadata.decimals,
    transport: input.transport,
  });
  return verificationOutcome(metadata.metadata, balance);
}

/**
 * Full EVM verification for the Add Token flow: format + checksum,
 * is-it-a-contract, on-chain metadata, balance sanity. Nothing is
 * added until every check passes; a failed read is reported, never
 * mapped to zero.
 */
export async function verifyEvmToken(input: {
  chain: ChainId;
  contract: string;
  ownerAddress: string;
  evmClient?: EvmRpcClient;
}): Promise<TokenVerification> {
  const format = validateEvmContractAddress(input.contract);
  if (!format.ok) return { ok: false, error: format.error };
  const metadata = await fetchEvmTokenMetadata({
    chain: input.chain,
    contract: format.normalized,
    evmClient: input.evmClient,
  });
  if (!metadata.ok) return { ok: false, error: metadata.error };
  const balance = await fetchErc20Balance({
    chain: input.chain,
    contract: format.normalized,
    ownerAddress: input.ownerAddress,
    decimals: metadata.metadata.decimals,
    evmClient: input.evmClient,
  });
  return verificationOutcome(metadata.metadata, balance);
}

/** Full TRON verification for the Add Token flow (same checks as EVM). */
export async function verifyTronToken(input: {
  contract: string;
  ownerAddress: string;
  transport?: FetchTransport;
  baseUrl?: string;
}): Promise<TokenVerification> {
  const format = validateTronContractAddress(input.contract);
  if (!format.ok) return { ok: false, error: format.error };
  const metadata = await fetchTronTokenMetadata({
    contract: format.normalized,
    ownerAddress: input.ownerAddress,
    transport: input.transport,
    baseUrl: input.baseUrl,
  });
  if (!metadata.ok) return { ok: false, error: metadata.error };
  const balance = await fetchTrc20Balance({
    contract: format.normalized,
    ownerAddress: input.ownerAddress,
    decimals: metadata.metadata.decimals,
    transport: input.transport,
    baseUrl: input.baseUrl,
  });
  return verificationOutcome(metadata.metadata, balance);
}

/**
 * Resolves a token's CoinGecko id via /coins/{platform}/contract/{address}.
 * 404 (unknown token) → null: the token is still added, its price shows
 * "Price unavailable" unless the DexScreener / TonAPI fallback has it
 * (see token-prices). Never throws: network failure also yields null.
 * Platform ids are CoinGecko's per-chain slugs — the canonical map is
 * COINGECKO_PLATFORM_FOR_CHAIN in wallet/tokens.ts (token-verify Lane A:
 * 66 EVM platforms + solana/tron/the-open-network; 'metis-andromeda', not
 * the nonexistent 'metis'). The endpoint accepts the lowercased
 * address for every platform — verified live 2026-11-23 for Solana,
 * TRON and TON (the friendly EQ… form lowercased still resolves).
 * The response's image.small is returned alongside the id: it is the
 * token's CoinGecko image, the second icon source after Trust Wallet
 * Assets (see resolveTokenIcon in wallet/token-verification.ts).
 *
 * Deep Audit 2 (D-F18): a resolved id is cached for the page load (see
 * coingeckoIdCache below). The (platform, contract) -> id mapping is an
 * immutable fact — a contract belongs to one coin — so a cached success
 * cannot go stale, and a later preview keeps the id (and the
 * 'coingecko' verification source + CoinGecko price/24h line) even when
 * CoinGecko 429s that run. Without the cache the lookup re-fetched on
 * every preview and a 429 flipped the preview to Unverified with a
 * DexScreener price for the same token.
 */
export async function resolveTokenCoingeckoId(input: {
  platform: string;
  contract: string;
  fetchFn?: typeof fetch;
}): Promise<{ id: string; image: string | null } | null> {
  const fetchFn = input.fetchFn ?? globalThis.fetch;
  if (typeof fetchFn !== 'function') return null;
  // CoinGecko contract endpoints take the lowercase hex address —
  // but only for 0x-hex addresses (Lane B L19). TON addresses are
  // case-sensitive base64url and Solana mints are case-sensitive
  // base58: lowercasing them can 404 a lookup the exact form
  // resolves. The lowercased-TON probe is still open (CoinGecko 429s
  // the shared egress, 2026-11-29); Solana is verified to resolve
  // either way, so only 0x addresses are lowercased.
  const contract = input.contract.startsWith('0x')
    ? input.contract.toLowerCase()
    : input.contract;
  const cacheKey = `${input.platform}:${contract}`;
  const cached = coingeckoIdCache.get(cacheKey);
  if (cached !== undefined) return cached;
  const pending = resolveTokenCoingeckoIdUncached({
    platform: input.platform,
    contract,
    fetchFn,
  });
  coingeckoIdCache.set(cacheKey, pending);
  const result = await pending;
  if (result === null) {
    // A null is never cached (same rule as the token-verification
    // list caches): 404, 429, timeout or network failure is retried
    // on the next preview instead of trusted for the session.
    coingeckoIdCache.delete(cacheKey);
  }
  return result;
}

// --- CoinGecko id session cache (Deep Audit 2 D-F18) --------------------
// (platform, contract) -> CoinGecko id, successes only: the mapping is
// immutable, so a resolved id stays true for the page load, and the
// in-flight promise is shared so concurrent previews fetch once.
// resetCoingeckoIdCache clears it; it exists for the unit tests (fresh
// fixtures per test), not for the app.
type CoingeckoIdResult = { id: string; image: string | null } | null;
const coingeckoIdCache = new Map<string, Promise<CoingeckoIdResult>>();

/** Test-only: clear the CoinGecko id session cache. */
export function resetCoingeckoIdCache(): void {
  coingeckoIdCache.clear();
}

/** The uncached contract lookup: one CoinGecko call, 10 s timeout. */
async function resolveTokenCoingeckoIdUncached(input: {
  platform: string;
  contract: string;
  fetchFn: typeof fetch;
}): Promise<CoingeckoIdResult> {
  const { fetchFn } = input;
  const url = `${PRICE_PROVIDER_BASE_URL}/coins/${input.platform}/contract/${input.contract}`;
  // 10 s timeout, same as prices.ts fetchJsonWithTimeout (Lane B L9):
  // one timer both aborts the fetch and rejects the race, so the call
  // settles even if the transport ignores the abort signal. Iter37:
  // the race covers the body read too — headers alone settling left
  // response.json() unbounded and the session-cache promise stuck.
  const controller = new AbortController();
  let timeoutTimer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<never>((_resolve, reject) => {
    timeoutTimer = setTimeout(() => {
      controller.abort();
      reject(new Error('CoinGecko contract lookup timed out.'));
    }, 10_000);
  });
  const operation = (async (): Promise<CoingeckoIdResult> => {
    const response = await fetchFn(url, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal: controller.signal,
    });
    if (!response.ok) return null;
    // Iter50: one coin's contract reply is small; cap the
    // body, and bound the id/image retained in the session
    // cache (both were any unbounded string).
    const payload: unknown = await readBoundedBodyJson(response, 1_000_000);
    if (
      isRecord(payload) &&
      typeof payload['id'] === 'string' &&
      payload['id'] !== '' &&
      payload['id'].length <= 256
    ) {
      const image = isRecord(payload['image']) ? payload['image']['small'] : undefined;
      return {
        id: payload['id'],
        image:
          typeof image === 'string' && image !== '' && image.length <= 2_048
            ? image
            : null,
      };
    }
    return null;
  })();
  try {
    return await Promise.race([operation, timeout]);
  } catch {
    return null;
  } finally {
    clearTimeout(timeoutTimer);
  }
}

// --- Token-transfer inputs (Lane 2: token sending) -----------------------
// Read-only helpers the Send flow needs to build a token transfer: the
// sender's Jetton wallet on TON, and the SPL token accounts + blockhash
// on Solana. Nothing here signs, broadcasts, or moves funds.

// --- TON Jettons ----------------------------------------------------------

/**
 * The sender's Jetton wallet address for a (master, owner) pair, or
 * null when the owner has no Jetton wallet for the master yet (TonAPI
 * 404 — a zero balance, never an error). TonAPI returns the wallet
 * address as an object ({ address: '0:...', ... }); the raw '0:'
 * form is what Wallet Core's TON signer takes as the message
 * destination (verified by the signJettonOffline test). A transport
 * failure other than 404 throws — the caller reports it, never a
 * guessed address. Read-only.
 */
export async function fetchJettonWalletAddress(input: {
  contract: string;
  ownerAddress: string;
  transport?: FetchTransport;
}): Promise<string | null> {
  const transport = input.transport ?? httpFetchTransport;
  let body: unknown;
  try {
    body = await tonApiGet(
      `/v2/accounts/${input.ownerAddress}/jettons/${input.contract}`,
      transport,
    );
  } catch (error: unknown) {
    if (messageOf(error).includes('HTTP 404')) return null;
    throw error;
  }
  if (!isRecord(body)) return null;
  const wallet = isRecord(body['wallet_address'])
    ? body['wallet_address']
    : undefined;
  const address =
    wallet !== undefined && typeof wallet['address'] === 'string'
      ? wallet['address']
      : undefined;
  if (address === undefined || !/^0:[0-9a-fA-F]{64}$/.test(address)) {
    return null;
  }
  return address;
}

// --- Solana associated token accounts -------------------------------------
// The ATAs are derived with pure PDA math below — no
// getTokenAccountsByOwner, which PublicNode refuses (-32602, indexed
// methods need a personal token, probed live 2026-11-24) and whose
// fallback endpoint is down. The derivation is used by the balance
// read (fetchSplTokenBalance reads the ATA with getAccountInfo) and
// by the SPL send path (expansion Lane SOL: signSplOffline spends
// from the sender ATA and creates the recipient ATA when missing).

/** Associated Token Program id (the program that owns ATAs). */
const SOL_ASSOCIATED_TOKEN_PROGRAM =
  'ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL';

/** Ed25519 field prime p = 2^255 - 19. */
const ED25519_P = (1n << 255n) - 19n;

function modPow(base: bigint, exponent: bigint, modulus: bigint): bigint {
  let result = 1n;
  let b = ((base % modulus) + modulus) % modulus;
  let e = exponent;
  while (e > 0n) {
    if ((e & 1n) === 1n) result = (result * b) % modulus;
    b = (b * b) % modulus;
    e >>= 1n;
  }
  return result;
}

function modInverse(value: bigint, modulus: bigint): bigint {
  return modPow(value, modulus - 2n, modulus);
}

/** Ed25519 curve constant d = -121665/121666 mod p. */
const ED25519_D =
  ((ED25519_P - 121665n) * modInverse(121666n, ED25519_P)) % ED25519_P;

/**
 * True when the 32-byte candidate is NOT a valid ed25519 curve point
 * — the program-derived-address test (Solana's find_program_address:
 * the first bump whose hash is off the curve wins). y is the
 * little-endian 255-bit value (the top bit is the x-sign and plays no
 * part); x^2 = (y^2-1)/(d*y^2+1) has a solution exactly when that
 * quotient is a quadratic residue (Euler's criterion).
 */
function isOffEd25519Curve(candidate: Uint8Array): boolean {
  if (candidate.length !== 32) return false;
  let y = 0n;
  for (let i = 31; i >= 0; i -= 1) {
    y = (y << 8n) | BigInt(candidate[i] as number);
  }
  y &= (1n << 255n) - 1n;
  // y >= p is not a valid field element at all — no curve point, so
  // the candidate is off the curve by definition.
  if (y >= ED25519_P) return true;
  const y2 = (y * y) % ED25519_P;
  const u = (y2 - 1n + ED25519_P) % ED25519_P;
  const v = (ED25519_D * y2 + 1n) % ED25519_P;
  if (u === 0n) return false; // x = 0: on the curve.
  const legendre = modPow(
    (u * modInverse(v, ED25519_P)) % ED25519_P,
    (ED25519_P - 1n) / 2n,
    ED25519_P,
  );
  return legendre === ED25519_P - 1n;
}

/**
 * Solana program-derived address (find_program_address): the first
 * bump, 255 down to 0, whose sha256(seeds + bump + program +
 * "ProgramDerivedAddress") is off the ed25519 curve wins. Pure math,
 * no RPC — shared by the ATA and the Metaplex metadata derivations.
 */
function findProgramAddress(
  seeds: Uint8Array[],
  programId: string,
): string | null {
  const program = decodeBase58(programId);
  if (program === null || program.length !== 32) return null;
  let seedBytes = 0;
  for (const pdaSeed of seeds) seedBytes += pdaSeed.length;
  const suffix = new TextEncoder().encode('ProgramDerivedAddress');
  for (let bump = 255; bump >= 0; bump -= 1) {
    const input = new Uint8Array(seedBytes + 1 + 32 + suffix.length);
    let at = 0;
    for (const pdaSeed of seeds) {
      input.set(pdaSeed, at);
      at += pdaSeed.length;
    }
    input[at] = bump;
    at += 1;
    input.set(program, at);
    at += 32;
    input.set(suffix, at);
    const hash = hexToBytes(sha256(input));
    if (isOffEd25519Curve(hash)) return encodeBase58(hash);
  }
  return null;
}

/**
 * Derive an associated token account (ATA) address — pure PDA math,
 * no RPC. Seeds are [owner, token program, mint], the program is the
 * Associated Token Program, and the bump runs 255 down to 0
 * (spl-associated-token-account's find_program_address). Returns null
 * on a malformed address. Verified against @solana/spl-token's
 * getAssociatedTokenAddressSync (see token-balances.test.ts).
 */
export function deriveAssociatedTokenAddress(
  ownerAddress: string,
  mintAddress: string,
  tokenProgramId: string = SOL_TOKEN_PROGRAM,
): string | null {
  const owner = decodeBase58(ownerAddress);
  const mint = decodeBase58(mintAddress);
  const program = decodeBase58(tokenProgramId);
  if (
    owner === null ||
    owner.length !== 32 ||
    mint === null ||
    mint.length !== 32 ||
    program === null ||
    program.length !== 32
  ) {
    return null;
  }
  return findProgramAddress(
    [owner, program, mint],
    SOL_ASSOCIATED_TOKEN_PROGRAM,
  );
}

/**
 * Derive a mint's Metaplex metadata account — pure PDA math, no RPC.
 * Seeds are ["metadata", metadata program, mint], the program is the
 * Metaplex Token Metadata program. Verified against the live chain:
 * BONK's metadata account is FDZZbyY9XGpL3CNKUZxLk3wFTTQYL3TkDiDzqxrizcPN
 * (api.mainnet-beta.solana.com getProgramAccounts, 2026-11-24; see
 * token-balances.test.ts). Returns null on a malformed mint.
 */
export function deriveMetaplexMetadataAddress(
  mintAddress: string,
): string | null {
  const mint = decodeBase58(mintAddress);
  const program = decodeBase58(METAPLEX_METADATA_PROGRAM);
  if (
    mint === null ||
    mint.length !== 32 ||
    program === null ||
    program.length !== 32
  ) {
    return null;
  }
  return findProgramAddress(
    [new TextEncoder().encode('metadata'), program, mint],
    METAPLEX_METADATA_PROGRAM,
  );
}
