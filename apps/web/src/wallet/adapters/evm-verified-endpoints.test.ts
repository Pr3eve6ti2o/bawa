// @vitest-environment jsdom
// A-F13 (Deep Audit 2 follow-up): the EVM chain-id verification is
// persisted per endpoint for 24 h, so a repeat load pays one RPC
// call per EVM chain instead of two (eth_chainId + eth_getBalance).
// The behaviour test drives two fresh adapter modules against a
// stubbed fetch transport: the first instance verifies the endpoint
// (chainId + balance), the second instance — fresh in-memory cache,
// same localStorage record — reads the balance with no chainId call.
// No real network, no real wallet: the RPC URL and address are
// fixtures.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  deleteVerifiedChainEndpoint,
  deleteVerifiedChainEndpointsForNetwork,
  readVerifiedChainEndpoints,
  VERIFIED_CHAIN_ENDPOINT_TTL_MS,
  writeVerifiedChainEndpoint,
  type EvmAdapterConfig,
} from './evm';

const RPC_URL = 'https://evm.test/rpc';
const KEY = 'eip155:56|' + RPC_URL;
const BSC: EvmAdapterConfig = {
  chain: 'bsc',
  networkId: 'eip155:56',
  rpcUrl: RPC_URL,
  evmChainId: 56,
  chainName: 'BNB Smart Chain',
  nativeSymbol: 'BNB',
  source: 'test',
  historyExplorerBase: 'https://bscscan.com',
};
const ADDRESS = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';

const VERIFIED_KEY = 'bawa:verified-evm-endpoints:v1';

// The viem http transport POSTs JSON-RPC over global fetch. The stub
// answers eth_chainId (0x38 = 56) and eth_getBalance (2 BNB) and
// counts the calls per method, so the test can tell a verification
// read from a balance read.
function stubRpcTransport(chainIdHex = '0x38'): { calls: { chainId: number; balance: number } } {
  const calls = { chainId: 0, balance: 0 };
  vi.stubGlobal(
    'fetch',
    vi.fn(async (_url: unknown, init?: { body?: unknown }) => {
      const body = typeof init?.body === 'string' ? JSON.parse(init.body) as { id?: unknown; method?: string } : {};
      const payload = { jsonrpc: '2.0', id: body.id ?? 1, result: '0x0' };
      if (body.method === 'eth_chainId') {
        calls.chainId += 1;
        payload.result = chainIdHex;
      } else if (body.method === 'eth_getBalance') {
        calls.balance += 1;
        payload.result = '0x1bc16d674ec80000';
      }
      const text = JSON.stringify(payload);
      return {
        ok: true,
        status: 200,
        headers: new Headers({ 'Content-Type': 'application/json' }),
        json: async () => JSON.parse(text) as unknown,
        text: async () => text,
      };
    }),
  );
  return { calls };
}

beforeEach(() => {
  window.localStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  vi.resetModules();
});

describe('verified EVM endpoints — persisted record', () => {
  it('round-trips a verification and deletes it', () => {
    expect(readVerifiedChainEndpoints()).toEqual({});
    writeVerifiedChainEndpoint(KEY, 56);
    const read = readVerifiedChainEndpoints();
    expect(read[KEY]?.chainId).toBe(56);
    expect(typeof read[KEY]?.verifiedAtMs).toBe('number');
    deleteVerifiedChainEndpoint(KEY);
    expect(readVerifiedChainEndpoints()).toEqual({});
  });

  it('drops only the named network on reorder', () => {
    writeVerifiedChainEndpoint('eip155:56|https://a.test', 56);
    writeVerifiedChainEndpoint('eip155:1|https://b.test', 1);
    deleteVerifiedChainEndpointsForNetwork('eip155:56');
    const read = readVerifiedChainEndpoints();
    expect(read['eip155:56|https://a.test']).toBeUndefined();
    expect(read['eip155:1|https://b.test']?.chainId).toBe(1);
  });

  it('ignores a corrupt record instead of throwing', () => {
    window.localStorage.setItem(VERIFIED_KEY, 'not json');
    expect(readVerifiedChainEndpoints()).toEqual({});
    window.localStorage.setItem(VERIFIED_KEY, JSON.stringify({ [KEY]: { chainId: '56' } }));
    expect(readVerifiedChainEndpoints()).toEqual({});
  });

  it('the TTL is one day', () => {
    expect(VERIFIED_CHAIN_ENDPOINT_TTL_MS).toBe(24 * 60 * 60 * 1000);
  });
});

describe('verified EVM endpoints — balance reads', () => {
  it('a fresh adapter module skips eth_chainId within the TTL', async () => {
    const { calls } = stubRpcTransport();
    const modA = await import('./evm');
    const first = modA.createEvmAdapter(BSC, { rpcUrl: RPC_URL });
    const firstResult = await first.getBalance(ADDRESS);
    expect(firstResult.status).toBe('ok');
    expect(calls).toEqual({ chainId: 1, balance: 1 });

    // A reload: fresh module (empty in-memory cache), same storage.
    vi.resetModules();
    const modB = await import('./evm');
    expect(modB.readVerifiedChainEndpoints()[KEY]?.chainId).toBe(56);
    const second = modB.createEvmAdapter(BSC, { rpcUrl: RPC_URL });
    const secondResult = await second.getBalance(ADDRESS);
    expect(secondResult.status).toBe('ok');
    expect(calls).toEqual({ chainId: 1, balance: 2 });
  });

  it('an expired verification re-verifies', async () => {
    const { calls } = stubRpcTransport();
    const modA = await import('./evm');
    const first = modA.createEvmAdapter(BSC, { rpcUrl: RPC_URL });
    await first.getBalance(ADDRESS);
    expect(calls).toEqual({ chainId: 1, balance: 1 });

    // Age the record past the TTL, then reload the module.
    const record = JSON.parse(
      window.localStorage.getItem(VERIFIED_KEY) as string,
    ) as Record<string, { chainId: number; verifiedAtMs: number }>;
    record[KEY] = {
      chainId: 56,
      verifiedAtMs: Date.now() - VERIFIED_CHAIN_ENDPOINT_TTL_MS - 1000,
    };
    window.localStorage.setItem(VERIFIED_KEY, JSON.stringify(record));
    vi.resetModules();
    const modB = await import('./evm');
    const second = modB.createEvmAdapter(BSC, { rpcUrl: RPC_URL });
    await second.getBalance(ADDRESS);
    expect(calls).toEqual({ chainId: 2, balance: 2 });
  });

  it('a chain-id mismatch evicts the persisted entry', async () => {
    const { calls } = stubRpcTransport('0x38');
    const modA = await import('./evm');
    const first = modA.createEvmAdapter(BSC, { rpcUrl: RPC_URL });
    await first.getBalance(ADDRESS);
    expect(calls).toEqual({ chainId: 1, balance: 1 });
    expect(readVerifiedChainEndpoints()[KEY]?.chainId).toBe(56);

    // The endpoint now serves another chain: the read must fail and
    // the stale verification must be gone. Within the TTL the
    // persisted record is trusted by design, so age it past the
    // TTL first — otherwise no re-verification runs and the
    // mismatch is never seen.
    const record = JSON.parse(
      window.localStorage.getItem(VERIFIED_KEY) as string,
    ) as Record<string, { chainId: number; verifiedAtMs: number }>;
    record[KEY] = {
      chainId: 56,
      verifiedAtMs: Date.now() - VERIFIED_CHAIN_ENDPOINT_TTL_MS - 1000,
    };
    window.localStorage.setItem(VERIFIED_KEY, JSON.stringify(record));
    vi.resetModules();
    stubRpcTransport('0x1');
    const modB = await import('./evm');
    const second = modB.createEvmAdapter(BSC, { rpcUrl: RPC_URL });
    const result = await second.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    expect(modB.readVerifiedChainEndpoints()[KEY]).toBeUndefined();
  });
});

describe('verified endpoints stored shape (iter44)', () => {
  it('drops far-future stamps and negative chain ids', () => {
    window.localStorage.setItem(
      VERIFIED_KEY,
      JSON.stringify({
        good: { chainId: 56, verifiedAtMs: Date.now() },
        future: { chainId: 56, verifiedAtMs: Date.now() + 10 ** 12 },
        negative: { chainId: -1, verifiedAtMs: Date.now() },
      }),
    );
    expect(Object.keys(readVerifiedChainEndpoints())).toEqual(['good']);
  });
});
