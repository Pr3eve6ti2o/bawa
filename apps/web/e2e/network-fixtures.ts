// Deterministic network fixtures for the E2E suite (Batch 8 split).
//
// Two modes, same specs, same assertions:
// - Mocked (default, and what CI runs): every non-local request is
//   intercepted here and answered with a canned, protocol-shaped
//   response — JSON-RPC for EVM/Solana/TON, REST for TRON/UTXO
//   explorers/indexers, and price-source shapes for CoinGecko,
//   DexScreener, TonAPI, CoinLore, Coinbase and DefiLlama. Balances
//   are zero for the fresh disposable wallet (the one funded
//   watch-only fixture address answers its canned non-zero TRC-20
//   balance), prices are a flat fixture value, histories are empty.
//   The UI flows, identity checks (eth_chainId, genesis hashes, TON
//   init block), failover sweeps and honest-state rendering under
//   test are the real app code; only the network answers are canned.
// - Live (E2E_LIVE=1, explicit opt-in only): no interception is
//   installed and the same specs run against the real networks,
//   exactly as they did before the split. Live mode is never a
//   blocking CI job; it runs from the manual workflow_dispatch
//   workflow (.github/workflows/e2e-live.yml) or a local shell.
//
// Specs that install their own routes (RPC-failover aborts, the G-02
// ETH mock, the refresh-failure block) register them after this
// fixture, so Playwright's last-registered-first matching gives the
// spec's route precedence for the hosts it names; every other host
// still answers from here.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import type { Page, Route } from '@playwright/test';

/** True when the operator explicitly opted into live-network E2E. */
export function isLiveE2e(): boolean {
  return process.env.E2E_LIVE === '1';
}

// --- EVM chain-id map, parsed from the registry sources -------------
// The identity check pins eth_chainId per endpoint, so the fixture
// must answer the right id per host. Parsing chains.ts and
// devnet-endpoints.ts at runtime keeps the map in sync with the
// registry instead of duplicating 130+ hosts here.
const here = dirname(fileURLToPath(import.meta.url));

function parseChainIdMap(): Map<string, number> {
  const map = new Map<string, number>();
  const add = (url: string, chainId: number) => {
    try {
      const parsed = new URL(url);
      const key = `${parsed.host}${parsed.pathname.replace(/\/$/, '')}`;
      if (!map.has(key)) map.set(key, chainId);
      // Host-only fallback, only while unambiguous.
      const hostKey = parsed.host;
      const existing = map.get(hostKey);
      if (existing === undefined) map.set(hostKey, chainId);
      else if (existing !== chainId) map.set(hostKey, -1);
    } catch {
      // Not a URL literal; ignore.
    }
  };
  try {
    const chains = readFileSync(join(here, '../src/wallet/chains.ts'), 'utf8');
    const blockRe = /rpcEndpoints:\s*\[([\s\S]*?)\][\s\S]*?evmChainId:\s*(\d+|null)/g;
    for (const match of chains.matchAll(blockRe)) {
      if (match[2] === 'null') continue;
      const chainId = Number(match[2]);
      for (const url of (match[1] ?? '').matchAll(/https:\/\/[^'"]+/g)) {
        add(url[0], chainId);
      }
    }
  } catch {
    // Registry unreadable: eth_chainId falls back to 1 below and the
    // affected rows settle unavailable rather than fabricating.
  }
  try {
    const devnet = readFileSync(
      join(here, '../src/wallet/devnet-endpoints.ts'),
      'utf8',
    );
    for (const entry of devnet.matchAll(/\{\s*\n\s*id:[\s\S]*?\n\s*\},/g)) {
      const idMatch = /evmChainId:\s*(\d+)/.exec(entry[0]);
      if (!idMatch) continue;
      const chainId = Number(idMatch[1]);
      for (const url of entry[0].matchAll(/https:\/\/[^'"]+/g)) {
        add(url[0], chainId);
      }
    }
  } catch {
    // As above.
  }
  return map;
}

const CHAIN_IDS = parseChainIdMap();

function chainIdFor(url: URL): number {
  const exact = CHAIN_IDS.get(`${url.host}${url.pathname.replace(/\/$/, '')}`);
  if (exact !== undefined && exact > 0) return exact;
  const byHost = CHAIN_IDS.get(url.host);
  if (byHost !== undefined && byHost > 0) return byHost;
  // Custom RPCs the specs add by hand (Flashbots) are Ethereum.
  return 1;
}

// --- Known token metadata (the contracts the specs add) -------------
interface TokenMeta {
  name: string;
  symbol: string;
  decimals: number;
  /** EVM home chain id, for contract-existence answers. */
  chainId?: number;
  /** DexScreener chain id when a pair exists; absent = no pair. */
  dexChain?: string;
}
const EVM_TOKEN_META: Record<string, TokenMeta> = {
  '0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce': {
    name: 'SHIBA INU',
    symbol: 'SHIB',
    decimals: 18,
    chainId: 1,
    dexChain: 'ethereum',
  },
  '0x0e09fabb73bd3ade0a17ecc321fd13a19e81ce82': {
    name: 'PancakeSwap Token',
    symbol: 'Cake',
    decimals: 18,
    chainId: 56,
    dexChain: 'bsc',
  },
  '0x74346ae29a2823da37695d35a6d47cc4f57c06b4': {
    name: '蚂蚁',
    symbol: 'ANTS',
    decimals: 18,
    chainId: 56,
  },
  '0x3fdcec11b4f15c79d483aedc56f37d302837cf4d': {
    name: 'Aave Gnosis GHO',
    symbol: 'aGnoGHO',
    decimals: 18,
    chainId: 100,
  },
};
const SPL_TOKEN_META: Record<string, TokenMeta> = {
  '4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R': {
    name: 'Raydium',
    symbol: 'RAY',
    decimals: 6,
  },
  Goei8BRx9vyPLsXgsqEBamQtVea1AML1qaXr978yPtDD: {
    name: 'Disclosure Token',
    symbol: 'DISC',
    decimals: 9,
  },
};
const JETTON_META: Record<string, TokenMeta> = {
  EQAvlWFDxGF2lXm67y4yzC17wYKD9A0guwPkMs1gOsM__NOT: {
    name: 'Notcoin',
    symbol: 'NOT',
    decimals: 9,
  },
  'EQCFVNlRb-NHHDQfv3Q9xvDXBLJlay855_xREsq5ZDX6KN-w': {
    name: 'My Wallet Coin',
    symbol: 'MY',
    decimals: 9,
  },
};
// CoinGecko contract lookups that resolve in the specs; every other
// contract lookup 404s (the unlisted-token cases).
const COINGECKO_CONTRACT_IDS: Record<string, string> = {
  '0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce': 'shiba-inu',
  eqavlwfdxgf2lxm67y4yzc17wykd9a0guwpkms1gosm__not: 'notcoin',
  '4k3dyjzvzp8emzwuxbbcjfvwskkk59s5icnly3qrkx6r': 'raydium',
};
// DexScreener pairs that must NOT price: no pair, or thin liquidity
// below the app's floor (the ANTS / DISC / aGnoGHO cases).
const DEX_UNPRICED = new Set([
  '0x74346ae29a2823da37695d35a6d47cc4f57c06b4',
  'goei8brx9vyplsxgsqebamqtvea1aml1qaxr978yptdd',
  '0x3fdcec11b4f15c79d483aedc56f37d302837cf4d',
]);
// The funded public watch-only address the TRON spec watches; in
// mocked mode its TRC-20 balance is this canned fixture value.
const TRON_WATCH_ADDRESS = 'TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5';
const TRON_WATCH_USDT_BASE_UNITS = 258_880_897n;

const FIXTURE_PRICE_USD = 1;

// --- ABI helpers ------------------------------------------------------
function abiWord(value: bigint): string {
  return value.toString(16).padStart(64, '0');
}
function abiString(value: string): string {
  const bytes = Buffer.from(value, 'utf8');
  const data = bytes.toString('hex').padEnd(Math.ceil(bytes.length / 32) * 64, '0');
  return `0x${abiWord(32n)}${abiWord(BigInt(bytes.length))}${data}`;
}
function abiUint(value: bigint): string {
  return `0x${abiWord(value)}`;
}
/** tryAggregate return: (bool, bytes)[] with a zero word per call. */
function abiTryAggregate(count: number): string {
  // Element: success word + data-offset word (64) + length word (32)
  // + 32 bytes of return data = 128 bytes.
  let out = abiWord(32n) + abiWord(BigInt(count));
  for (let i = 0; i < count; i += 1) out += abiWord(BigInt(count * 32 + i * 128));
  for (let i = 0; i < count; i += 1) {
    out += abiWord(1n) + abiWord(64n) + abiWord(32n) + abiWord(0n);
  }
  return `0x${out}`;
}

function base58Decode(value: string): Buffer | null {
  const alphabet = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';
  let num = 0n;
  for (const ch of value) {
    const digit = alphabet.indexOf(ch);
    if (digit < 0) return null;
    num = num * 58n + BigInt(digit);
  }
  let hex = num.toString(16);
  if (hex.length % 2) hex = `0${hex}`;
  const leading = value.length - value.replace(/^1+/, '').length;
  return Buffer.concat([Buffer.alloc(leading), Buffer.from(hex, 'hex')]);
}
/** TRON base58check address -> 41-prefixed hex (no checksum). */
function tronHex(address: string): string | null {
  const decoded = base58Decode(address);
  if (decoded === null || decoded.length < 25) return null;
  return decoded.subarray(0, 21).toString('hex');
}
const TRON_WATCH_HEX = tronHex(TRON_WATCH_ADDRESS);

// --- Response plumbing ------------------------------------------------
async function fulfillJson(route: Route, body: unknown, status = 200): Promise<void> {
  await route.fulfill({
    status,
    contentType: 'application/json',
    headers: { 'access-control-allow-origin': '*' },
    body: JSON.stringify(body),
  });
}

interface RpcCall {
  method?: string;
  params?: unknown;
  id?: unknown;
}

// Per-page fixture state: the last SPL mint whose info was read, so
// the following Metaplex metadata read answers for the same mint.
interface FixtureState {
  lastSplMint: string | null;
}

function evmResult(url: URL, call: RpcCall): unknown {
  const method = call.method ?? '';
  const params = Array.isArray(call.params) ? call.params : [];
  const chainId = chainIdFor(url);
  switch (method) {
    case 'eth_chainId':
      return `0x${chainId.toString(16)}`;
    case 'net_version':
      return String(chainId);
    case 'eth_blockNumber':
      return '0x1312d00';
    case 'eth_getBalance':
      return '0x0';
    case 'eth_gasPrice':
    case 'eth_maxPriorityFeePerGas':
      return '0x4a817c800';
    case 'eth_feeHistory':
      return {
        oldestBlock: '0x1312cf0',
        baseFeePerGas: ['0x4a817c800', '0x4a817c800'],
        gasUsedRatio: [0.5],
        reward: [['0x3b9aca00']],
      };
    case 'eth_getBlockByNumber':
    case 'eth_getBlockByHash':
      return {
        number: '0x1312d00',
        hash: `0x${'cd'.repeat(32)}`,
        parentHash: `0x${'ef'.repeat(32)}`,
        baseFeePerGas: '0x4a817c800',
        gasLimit: '0x1c9c380',
        gasUsed: '0x0',
        timestamp: `0x${Math.floor(Date.now() / 1000).toString(16)}`,
        transactions: [],
      };
    case 'eth_estimateGas':
      return '0x5208';
    case 'eth_getTransactionCount':
      return '0x0';
    case 'eth_getCode': {
      const address = typeof params[0] === 'string' ? params[0].toLowerCase() : '';
      if (address === '0xca11bde05977b3631167028862be2a173976ca11') {
        return '0x60006000'; // Multicall3, deployed on every EVM chain.
      }
      const meta = EVM_TOKEN_META[address];
      // A known token contract exists only on its home chain; every
      // other address is not a contract in the fixture world. This
      // is what lets the Add Token chain-probing fallback resolve
      // exactly one chain for a pair-less contract.
      return meta !== undefined && meta.chainId === chainId ? '0x60006000' : '0x';
    }
    case 'eth_getStorageAt':
      return abiUint(0n);
    case 'eth_getTransactionReceipt':
    case 'eth_getTransactionByHash':
      return null;
    case 'eth_getLogs':
      return [];
    case 'eth_syncing':
      return false;
    case 'web3_clientVersion':
      return 'bawa-e2e-fixture';
    case 'eth_call': {
      const tx = (params[0] ?? {}) as { to?: string; data?: string };
      const to = (tx.to ?? '').toLowerCase();
      const data = (tx.data ?? '0x').toLowerCase();
      const selector = data.slice(0, 10);
      const meta = EVM_TOKEN_META[to];
      if (selector === '0x06fdde03') return abiString(meta?.name ?? 'Fixture Token');
      if (selector === '0x95d89b41') return abiString(meta?.symbol ?? 'FIX');
      if (selector === '0x313ce567') return abiUint(BigInt(meta?.decimals ?? 18));
      if (selector === '0xbce38bd7') {
        // tryAggregate: selector + requireSuccess + offset + length.
        const lengthWord = data.slice(10 + 64 * 2, 10 + 64 * 3);
        const count = lengthWord.length === 64 ? Number(BigInt(`0x${lengthWord}`)) : 0;
        return abiTryAggregate(Math.min(count, 100));
      }
      // balanceOf and every other read: a zero word.
      return abiUint(0n);
    }
    default:
      return '0x0';
  }
}

const SOL_MAINNET_GENESIS = '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d';
const SOL_DEVNET_GENESIS = 'EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG';
const SOL_TOKEN_PROGRAM = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA';

function metaplexAccount(meta: TokenMeta): string {
  const parts: Buffer[] = [Buffer.from([4]), Buffer.alloc(64)];
  for (const value of [meta.name, meta.symbol, '']) {
    const bytes = Buffer.from(value, 'utf8');
    const len = Buffer.alloc(4);
    len.writeUInt32LE(bytes.length, 0);
    parts.push(len, bytes);
  }
  return Buffer.concat(parts).toString('base64');
}

function solanaResult(url: URL, call: RpcCall, state: FixtureState): unknown {
  const method = call.method ?? '';
  const params = Array.isArray(call.params) ? call.params : [];
  const context = { slot: 1 };
  switch (method) {
    case 'getHealth':
      return 'ok';
    case 'getGenesisHash':
      return url.hostname.includes('devnet')
        ? SOL_DEVNET_GENESIS
        : SOL_MAINNET_GENESIS;
    case 'getBalance':
      return { context, value: 0 };
    case 'getAccountInfo': {
      const address = typeof params[0] === 'string' ? params[0] : '';
      const opts = (params[1] ?? {}) as { encoding?: string };
      if (opts.encoding === 'base64') {
        // Metaplex metadata account for the mint read just before.
        const meta =
          (state.lastSplMint !== null
            ? SPL_TOKEN_META[state.lastSplMint]
            : undefined) ?? { name: 'Fixture Token', symbol: 'FIX', decimals: 6 };
        return {
          context,
          value: {
            data: [metaplexAccount(meta), 'base64'],
            executable: false,
            lamports: 1,
            owner: 'metaqbxxUerdq28cj1RbAWkYQm3ybzjb6a8bt518x1s',
            rentEpoch: 0,
          },
        };
      }
      const mint = SPL_TOKEN_META[address];
      if (mint !== undefined) {
        state.lastSplMint = address;
        return {
          context,
          value: {
            data: {
              parsed: {
                info: { decimals: mint.decimals, isInitialized: true },
                type: 'mint',
              },
              program: 'spl-token',
              space: 82,
            },
            executable: false,
            lamports: 1,
            owner: SOL_TOKEN_PROGRAM,
            rentEpoch: 0,
          },
        };
      }
      // Associated token account (or any other account): absent = zero.
      return { context, value: null };
    }
    case 'getMultipleAccounts': {
      const addresses = Array.isArray(params[0]) ? params[0] : [];
      return { context, value: addresses.map(() => null) };
    }
    case 'getTokenAccountsByOwner':
    case 'getParsedTokenAccountsByOwner':
      return { context, value: [] };
    case 'getSignaturesForAddress':
      return [];
    case 'getTransaction':
      return null;
    case 'getLatestBlockhash':
    case 'getRecentBlockhash':
      return {
        context,
        value: {
          blockhash: '11111111111111111111111111111111',
          lastValidBlockHeight: 1,
        },
      };
    case 'getFeeForMessage':
      return { context, value: 5000 };
    case 'getMinimumBalanceForRentExemption':
      return 890880;
    case 'getSlot':
    case 'getBlockHeight':
      return 1;
    case 'getEpochInfo':
      return {
        absoluteSlot: 1,
        blockHeight: 1,
        epoch: 1,
        slotIndex: 1,
        slotsInEpoch: 432000,
        transactionCount: 1,
      };
    case 'getVersion':
      return { 'solana-core': '0.0.0-fixture' };
    case 'simulateTransaction':
      return { context, value: { err: null, logs: [], unitsConsumed: 0 } };
    default:
      return { context, value: null };
  }
}

const TON_MAINNET_INIT = {
  root_hash: 'F6OpKZKqvqeFp6CQmFomXNMfMj2EnaUSOXN+Mh+wVWk=',
  file_hash: 'XplPz01CXAps5qeSWUtxcyBfdAo5zVb1N979KLSKD24=',
};
const TON_TESTNET_INIT = {
  root_hash: 'gj+B8wb/AmlPk1z1AhVI484rhrUpgSr2oSFIh56VoSg=',
  file_hash: 'Z+IKwYS54DmmJmesw/nAD5DzWadnOCMzee+kdgSYDOg=',
};

function tonResult(url: URL, call: RpcCall): unknown {
  const init = url.hostname.includes('testnet')
    ? TON_TESTNET_INIT
    : TON_MAINNET_INIT;
  switch (call.method) {
    case 'getMasterchainInfo':
      return {
        last: { workchain: -1, shard: '0', seqno: 1000, ...init },
        init: { workchain: -1, shard: '0', seqno: 0, ...init },
      };
    case 'getAddressBalance':
      return '0';
    case 'getTransactions':
      return [];
    case 'getAddressInformation':
      return { balance: '0', state: 'uninitialized' };
    case 'runGetMethod':
      return { exit_code: 0, stack: [['num', '0x0']] };
    default:
      return null;
  }
}

function isSolanaHost(url: URL): boolean {
  return /solana|solana-rpc/.test(url.hostname);
}
function isTonHost(url: URL): boolean {
  return url.hostname.includes('toncenter');
}

async function handleRpc(
  route: Route,
  url: URL,
  body: unknown,
  state: FixtureState,
): Promise<boolean> {
  const calls: RpcCall[] = Array.isArray(body)
    ? (body as RpcCall[])
    : [body as RpcCall];
  if (calls.length === 0 || typeof calls[0]?.method !== 'string') return false;
  const answer = (call: RpcCall) => {
    if (isTonHost(url)) {
      return { ok: true, result: tonResult(url, call) };
    }
    const method = call.method ?? '';
    const result =
      isSolanaHost(url) || (!method.startsWith('eth_') && !method.startsWith('net_') && !method.startsWith('web3_'))
        ? solanaResult(url, call, state)
        : evmResult(url, call);
    return { jsonrpc: '2.0', id: call.id ?? 1, result };
  };
  await fulfillJson(route, Array.isArray(body) ? calls.map(answer) : answer(calls[0] as RpcCall));
  return true;
}

// --- REST shapes --------------------------------------------------------
async function handleRest(
  route: Route,
  url: URL,
  body: Record<string, unknown> | null,
): Promise<void> {
  const host = url.hostname;
  const path = url.pathname;

  // Price sources.
  if (host === 'api.coingecko.com') {
    const contractMatch = /\/coins\/[^/]+\/contract\/(.+)$/.exec(path);
    if (contractMatch) {
      const id = COINGECKO_CONTRACT_IDS[(contractMatch[1] ?? '').toLowerCase()];
      if (id === undefined) {
        await fulfillJson(route, { error: 'coin not found' }, 404);
        return;
      }
      await fulfillJson(route, { id, symbol: id, name: id });
      return;
    }
    if (path.endsWith('/simple/price')) {
      const ids = (url.searchParams.get('ids') ?? '').split(',').filter(Boolean);
      const out: Record<string, unknown> = {};
      for (const id of ids) {
        out[id] = {
          usd: FIXTURE_PRICE_USD,
          usd_24h_change: 0,
          last_updated_at: Math.floor(Date.now() / 1000),
        };
      }
      await fulfillJson(route, out);
      return;
    }
    if (path.includes('/market_chart') || path.includes('/ohlc')) {
      const now = Date.now();
      await fulfillJson(route, {
        prices: [
          [now - 60_000, FIXTURE_PRICE_USD],
          [now, FIXTURE_PRICE_USD],
        ],
      });
      return;
    }
    await fulfillJson(route, {});
    return;
  }
  if (host === 'api.dexscreener.com') {
    if (path === '/latest/dex/search') {
      const query = (url.searchParams.get('q') ?? '').toLowerCase();
      const meta = EVM_TOKEN_META[query];
      const pairs =
        meta !== undefined && meta.dexChain !== undefined
          ? [
              {
                chainId: meta.dexChain,
                dexId: 'fixture',
                pairAddress: '0x0000000000000000000000000000000000000001',
                baseToken: { address: query, name: meta.name, symbol: meta.symbol },
                quoteToken: {
                  address: '0x0000000000000000000000000000000000000002',
                  name: 'USD',
                  symbol: 'USD',
                },
                priceUsd: String(FIXTURE_PRICE_USD),
                liquidity: { usd: 1_000_000 },
              },
            ]
          : [];
      await fulfillJson(route, { pairs });
      return;
    }
    // /tokens/v1/{chain}/{address[,address...]}
    const tail = decodeURIComponent(path.split('/').pop() ?? '');
    const addresses = tail.split(',').filter(Boolean);
    const pairs = addresses
      .filter((address) => !DEX_UNPRICED.has(address.toLowerCase()))
      .map((address) => ({
        chainId: path.split('/')[3] ?? 'ethereum',
        dexId: 'fixture',
        pairAddress: '0x0000000000000000000000000000000000000001',
        baseToken: { address, name: 'Fixture', symbol: 'FIX' },
        quoteToken: { address: '0x0', name: 'USD', symbol: 'USD' },
        priceUsd: String(FIXTURE_PRICE_USD),
        liquidity: { usd: 1_000_000 },
        volume: { h24: 100_000 },
      }));
    await fulfillJson(route, pairs);
    return;
  }
  if (host === 'api.coinlore.net') {
    const ids = (url.searchParams.get('id') ?? '').split(',').filter(Boolean);
    await fulfillJson(
      route,
      ids.map((id) => ({
        id,
        symbol: 'FIX',
        price_usd: String(FIXTURE_PRICE_USD),
        percent_change_24h: '0',
      })),
    );
    return;
  }
  if (host === 'api.exchange.coinbase.com') {
    if (path.endsWith('/ticker')) {
      await fulfillJson(route, {
        price: String(FIXTURE_PRICE_USD),
        time: new Date().toISOString(),
      });
      return;
    }
    if (path.includes('/candles')) {
      const now = Math.floor(Date.now() / 1000) - 60;
      await fulfillJson(route, [[now, 1, 1, 1, 1, 1]]);
      return;
    }
    await fulfillJson(route, {});
    return;
  }
  if (host === 'coins.llama.fi') {
    const keys = decodeURIComponent(path.replace(/^\/prices\/current\//, ''))
      .split(',')
      .filter(Boolean);
    const coins: Record<string, unknown> = {};
    for (const key of keys) {
      coins[key] = {
        price: FIXTURE_PRICE_USD,
        symbol: 'FIX',
        timestamp: Math.floor(Date.now() / 1000),
        confidence: 1,
      };
    }
    await fulfillJson(route, { coins });
    return;
  }
  if (host.includes('bitstamp')) {
    const now = Math.floor(Date.now() / 1000) - 60;
    await fulfillJson(route, {
      data: {
        ohlc: [
          {
            timestamp: String(now),
            open: '1',
            high: '1',
            low: '1',
            close: '1',
            volume: '1',
          },
        ],
      },
    });
    return;
  }

  // TON: TonAPI REST.
  if (host === 'tonapi.io') {
    if (path === '/v2/blockchain/masterchain-head') {
      await fulfillJson(route, { seqno: 1000 });
      return;
    }
    if (path === '/v2/rates') {
      const tokens = (url.searchParams.get('tokens') ?? 'ton')
        .split(',')
        .filter(Boolean);
      const rates: Record<string, unknown> = {};
      for (const token of tokens) {
        rates[token] = {
          prices: { USD: FIXTURE_PRICE_USD },
          diff_24h: { USD: '0%' },
        };
      }
      await fulfillJson(route, { rates });
      return;
    }
    const jettonMatch = /^\/v2\/jettons\/(.+)$/.exec(path);
    if (jettonMatch) {
      const master = decodeURIComponent(jettonMatch[1] ?? '');
      const meta = JETTON_META[master];
      if (meta === undefined) {
        await fulfillJson(route, { error: 'not found' }, 404);
        return;
      }
      await fulfillJson(route, {
        metadata: {
          name: meta.name,
          symbol: meta.symbol,
          decimals: String(meta.decimals),
        },
      });
      return;
    }
    if (/^\/v2\/accounts\/[^/]+\/jettons\/.+$/.test(path)) {
      await fulfillJson(route, { balance: '0' });
      return;
    }
    if (/^\/v2\/accounts\/[^/]+$/.test(path)) {
      await fulfillJson(route, { balance: '0' });
      return;
    }
    await fulfillJson(route, {});
    return;
  }

  // TRON full-node + Trongrid + TronScan.
  if (path.endsWith('/wallet/getnowblock')) {
    await fulfillJson(route, {
      block_header: { raw_data: { number: 1000, timestamp: Date.now() } },
    });
    return;
  }
  if (path.endsWith('/wallet/getaccount')) {
    const address = typeof body?.address === 'string' ? body.address : '';
    await fulfillJson(
      route,
      address === TRON_WATCH_ADDRESS
        ? { address, balance: 20_934_815_452_437 }
        : {},
    );
    return;
  }
  if (path.endsWith('/wallet/triggerconstantcontract')) {
    const selector =
      typeof body?.function_selector === 'string' ? body.function_selector : '';
    const owner =
      typeof body?.owner_address === 'string' ? body.owner_address.toLowerCase() : '';
    let result: string;
    if (selector === 'decimals()') result = abiWord(6n);
    else if (selector === 'name()') result = abiString('Tether USD').slice(2);
    else if (selector === 'symbol()') result = abiString('USDT').slice(2);
    else if (
      selector === 'balanceOf(address)' &&
      TRON_WATCH_HEX !== null &&
      owner === TRON_WATCH_HEX
    ) {
      result = abiWord(TRON_WATCH_USDT_BASE_UNITS);
    } else result = abiWord(0n);
    await fulfillJson(route, {
      result: { result: true },
      constant_result: [result],
    });
    return;
  }
  if (host === 'api.trongrid.io' || host.includes('trongrid') || host.includes('nileex')) {
    if (/\/v1\/accounts\/[^/]+\/transactions/.test(path)) {
      await fulfillJson(route, { data: [], success: true });
      return;
    }
    if (/\/v1\/accounts\/[^/]+$/.test(path)) {
      const address = decodeURIComponent(path.split('/').pop() ?? '');
      await fulfillJson(route, {
        data:
          address === TRON_WATCH_ADDRESS
            ? [{ address, balance: 20_934_815_452_437 }]
            : [],
        success: true,
      });
      return;
    }
    await fulfillJson(route, { data: [], success: true });
    return;
  }
  if (host.includes('tronscan')) {
    if (path.includes('/api/account')) {
      const address = url.searchParams.get('address') ?? '';
      await fulfillJson(route, {
        address,
        balance: address === TRON_WATCH_ADDRESS ? 20_934_815_452_437 : 0,
      });
      return;
    }
    await fulfillJson(route, { data: [], total: 0 });
    return;
  }

  // UTXO explorers (Esplora-shaped: mempool.space, blockstream.info,
  // litecoinspace.org and the devnet testnet4 path).
  if (path.includes('/blocks/0') || path.endsWith('/blocks/tip/height')) {
    const genesis = path.includes('testnet4')
      ? '00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043'
      : host.includes('litecoin')
        ? '12a765e31ffd4059bada1e25190f6e98c99d9714d334efa41a195a7e7e04bfe2'
        : '000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f';
    await fulfillJson(route, [
      {
        id: genesis,
        height: 0,
        timestamp: 1231006505,
        tx_count: 1,
      },
    ]);
    return;
  }
  if (/\/address\/[^/]+\/txs/.test(path) || /\/address\/[^/]+\/utxo/.test(path)) {
    await fulfillJson(route, []);
    return;
  }
  if (/\/address\/[^/]+$/.test(path)) {
    await fulfillJson(route, {
      chain_stats: {
        funded_txo_count: 0,
        funded_txo_sum: 0,
        spent_txo_count: 0,
        spent_txo_sum: 0,
        tx_count: 0,
      },
      mempool_stats: {
        funded_txo_count: 0,
        funded_txo_sum: 0,
        spent_txo_count: 0,
        spent_txo_sum: 0,
        tx_count: 0,
      },
    });
    return;
  }
  if (path.includes('/fee-estimates')) {
    await fulfillJson(route, { '1': 1, '6': 1, '144': 1 });
    return;
  }
  if (path.includes('/v1/fees/recommended')) {
    await fulfillJson(route, {
      fastestFee: 1,
      halfHourFee: 1,
      hourFee: 1,
      economyFee: 1,
      minimumFee: 1,
    });
    return;
  }

  // BlockCypher / SoChain (DOGE, LTC fallbacks).
  if (host === 'api.blockcypher.com') {
    if (/\/addrs\/[^/]+\/balance/.test(path)) {
      await fulfillJson(route, { final_balance: 0, balance: 0 });
      return;
    }
    if (/\/addrs\//.test(path)) {
      await fulfillJson(route, { final_balance: 0, balance: 0, txrefs: [] });
      return;
    }
    const name = path.includes('/doge/')
      ? 'DOGE.main'
      : path.includes('/ltc/')
        ? 'LTC.main'
        : 'BTC.main';
    await fulfillJson(route, { name, height: 1000 });
    return;
  }
  if (host === 'sochain.com') {
    if (path.includes('/network_info/')) {
      await fulfillJson(route, {
        status: 'success',
        data: { network: 'DOGE', block_count: 1000 },
      });
      return;
    }
    await fulfillJson(route, {
      status: 'success',
      data: { confirmed: '0', transactions: [] },
    });
    return;
  }

  // EVM history indexers: Blockscout v2, Etherscan-shaped APIs
  // (routescan, gnosisscan, optimism explorer, blockscout /api).
  if (/\/api\/v2\/addresses\/[^/]+\/transactions/.test(path)) {
    await fulfillJson(route, { items: [], next_page_params: null });
    return;
  }
  if (path.endsWith('/api') || path.includes('/etherscan/api')) {
    await fulfillJson(route, { status: '1', message: 'OK', result: [] });
    return;
  }

  // Everything else external (swap quotes, ENS, misc indexers): an
  // empty JSON object, answered immediately instead of hanging or
  // retrying against a live service. Callers treat it as no data.
  await fulfillJson(route, {});
}

/**
 * Installs the deterministic network fixture on a page. No-op in
 * live mode (E2E_LIVE=1): the operator opted into real networks.
 */
export async function installDeterministicNetwork(page: Page): Promise<void> {
  if (isLiveE2e()) return;
  const state: FixtureState = { lastSplMint: null };
  // Price-feed WebSockets are live connections too: close them so
  // mocked mode never leaks a real socket (the feed falls back to
  // its REST legs, which this fixture answers).
  await page.routeWebSocket(/.*/, (ws) => {
    void ws.close();
  });
  await page.route('**/*', async (route) => {
   try {
    const request = route.request();
    const url = new URL(request.url());
    if (url.hostname === '127.0.0.1' || url.hostname === 'localhost') {
      await route.continue();
      return;
    }
    if (request.method() === 'OPTIONS') {
      await route.fulfill({
        status: 204,
        headers: {
          'access-control-allow-origin': '*',
          'access-control-allow-methods': '*',
          'access-control-allow-headers': '*',
        },
      });
      return;
    }
    let body: unknown = null;
    try {
      body = request.postDataJSON() as unknown;
    } catch {
      body = null;
    }
    if (body !== null && (await handleRpc(route, url, body, state))) return;
    await handleRest(
      route,
      url,
      body !== null && typeof body === 'object' && !Array.isArray(body)
        ? (body as Record<string, unknown>)
        : null,
    );
   } catch {
     // A fixture bug must never hang the app under test: answer with
     // an empty object (callers read it as no data) instead of
     // leaving the request unfulfilled until the app times out.
     try {
       await fulfillJson(route, {});
     } catch {
       // Route already handled; nothing more to do.
     }
   }
  });
}
