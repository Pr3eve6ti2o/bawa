import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { hexToBytes } from 'viem';
import {
  deriveAssociatedTokenAddress,
  deriveMetaplexMetadataAddress,
  evmClientForChain,
  fetchJettonWalletAddress,
  fetchTokenBalance,
  fetchTronTokenMetadata,
  isValidTronAddress,
  resetCoingeckoIdCache,
  resolveTokenCoingeckoId,
  tronAddressToHex,
  verifyEvmToken,
  verifyJettonToken,
  verifySplToken,
  verifyTronToken,
  type EvmRpcClient,
  type FetchTransportLike,
} from './token-balances';

const OWNER = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';
const USDC = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const TRON_USDT = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
const TRON_OWNER = 'TN3W4H6rK2ce4vX9YnFQHwKENnHjoxb3m9';

function uint256Hex(value: bigint): string {
  return value.toString(16).padStart(64, '0');
}

function abiStringHex(value: string): string {
  const bytes = new TextEncoder().encode(value);
  const length = bytes.length.toString(16).padStart(64, '0');
  const data = [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
  const padded = data.padEnd(Math.ceil(data.length / 64) * 64, '0');
  return '0'.repeat(62) + '20' + length + padded;
}

/**
 * Fake EVM JSON-RPC client: dispatches on the method, and for eth_call
 * on the 4-byte function selector — the same surface the implementation
 * uses (raw JSON-RPC, no viem actions). Overrides replace one response
 * (a hex string) or throw (an Error) for that selector.
 */
function mockEvmClient(overrides: {
  chainId?: string;
  code?: string;
  balanceOf?: string | Error;
  name?: string | Error;
  symbol?: string | Error;
  decimals?: string | Error;
} = {}): EvmRpcClient {
  const responses: Record<string, string | Error> = {
    '0x70a08231': overrides.balanceOf ?? `0x${uint256Hex(2500000n)}`,
    '0x06fdde03': overrides.name ?? `0x${abiStringHex('USD Coin')}`,
    '0x95d89b41': overrides.symbol ?? `0x${abiStringHex('USDC')}`,
    '0x313ce567': overrides.decimals ?? `0x${uint256Hex(6n)}`,
  };
  const request = vi.fn(async (args: { method: string; params?: unknown[] }) => {
    if (args.method === 'eth_chainId') return overrides.chainId ?? '0x1';
    if (args.method === 'eth_getCode') return overrides.code ?? '0x60006000';
    if (args.method === 'eth_call') {
      const data = String(
        (args.params?.[0] as { data?: string } | undefined)?.data ?? '',
      ).toLowerCase();
      for (const [selector, value] of Object.entries(responses)) {
        if (data.startsWith(selector)) {
          if (value instanceof Error) throw value;
          return value;
        }
      }
      throw new Error(`unexpected eth_call data ${data}`);
    }
    throw new Error(`unexpected method ${args.method}`);
  });
  return { request };
}

function tronTransport(handlers: {
  balanceOf?: string;
  name?: string;
  symbol?: string;
  decimals?: string;
  probeOk?: boolean;
}): FetchTransportLike {
  return {
    request: vi.fn(async (_url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as { function_selector?: string };
      const selector = body.function_selector ?? '';
      const ok = handlers.probeOk !== false;
      const constant = (value: string | undefined): string[] =>
        value === undefined ? [] : [value];
      if (selector === 'balanceOf(address)') {
        return { result: { result: ok }, constant_result: constant(handlers.balanceOf) };
      }
      if (selector === 'name()') {
        return { result: { result: ok }, constant_result: constant(handlers.name) };
      }
      if (selector === 'symbol()') {
        return { result: { result: ok }, constant_result: constant(handlers.symbol) };
      }
      if (selector === 'decimals()') {
        return { result: { result: ok }, constant_result: constant(handlers.decimals) };
      }
      throw new Error(`unexpected selector ${selector}`);
    }),
  };
}

const okTron = tronTransport({
  balanceOf: uint256Hex(5000000n),
  name: abiStringHex('Tether USD'),
  symbol: abiStringHex('USDT'),
  decimals: uint256Hex(6n),
});

/**
 * TRON transport for the sandbox failure mode: Trongrid's keyless tier
 * 429s the shared egress IP, PublicNode answers. Every Trongrid URL
 * throws 'HTTP 429' (retryable, like the real fetchJson failure);
 * PublicNode URLs delegate to the okTron fake.
 */
function tronTrongridDownTransport(): FetchTransportLike {
  const request = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.startsWith('https://api.trongrid.io')) {
      throw new Error('HTTP 429');
    }
    return (
      okTron.request as unknown as (
        url: string,
        init?: RequestInit,
      ) => Promise<unknown>
    )(url, init);
  });
  return { request };
}

/** TRON transport where every endpoint 429s (no fallback can answer). */
function tronAllDownTransport(): FetchTransportLike {
  return {
    request: vi.fn(async () => {
      throw new Error('HTTP 429');
    }),
  };
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('ERC-20 balanceOf', () => {
  it('returns the exact base-unit balance with the token decimals', async () => {
    const result = await fetchTokenBalance(
      { chain: 'eth', contract: USDC, ownerAddress: OWNER },
      { evmClient: mockEvmClient() },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2500000');
      expect(result.data.decimals).toBe(6);
      expect(result.data.chain).toBe('eth');
    }
  });

  it('reports an exact zero balance, not an error', async () => {
    // A balance must never fail just because another read is
    // unavailable: for USDC the decimals come from the default-token
    // table, so no decimals read happens at all.
    const client = mockEvmClient({
      balanceOf: `0x${uint256Hex(0n)}`,
      name: new Error('unexpected'),
      symbol: new Error('unexpected'),
      decimals: new Error('unexpected'),
    });
    const result = await fetchTokenBalance(
      { chain: 'eth', contract: USDC, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });

  it('rejects an on-chain decimals() above 36 in the balance fallback (A-5)', async () => {
    // A token outside the default-token table, so the on-chain
    // decimals() read is the only source — an absurd value must fail
    // the balance read instead of reaching the formatter.
    const client = mockEvmClient({ decimals: `0x${uint256Hex(100n)}` });
    const result = await fetchTokenBalance(
      {
        chain: 'eth',
        contract: '0x1234567890123456789012345678901234567890',
        ownerAddress: OWNER,
      },
      { evmClient: client },
    );
    expect(result.status).toBe('error');
  });

  it('accepts an on-chain decimals() of 36 in the balance fallback (A-5)', async () => {
    const client = mockEvmClient({ decimals: `0x${uint256Hex(36n)}` });
    const result = await fetchTokenBalance(
      {
        chain: 'eth',
        contract: '0x1234567890123456789012345678901234567890',
        ownerAddress: OWNER,
      },
      { evmClient: client },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.decimals).toBe(36);
  });

  it('errors when the RPC reports the wrong chain id', async () => {
    const client = mockEvmClient({ chainId: '0x38' });
    const result = await fetchTokenBalance(
      { chain: 'eth', contract: USDC, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(result.status).toBe('error');
  });

  it('reads a Ronin token for a ronin: owner (C-M06)', async () => {
    // Ronin wallets present their address as `ronin:0x…`; the
    // native-RON path already normalised it, but the token path
    // rejected it at isAddress — so user-added Ronin tokens never
    // loaded. The adapter normalises the owner first, so the
    // balanceOf calldata and the returned address are canonical 0x.
    const client = mockEvmClient({ chainId: '0x7e4' });
    const result = await fetchTokenBalance(
      {
        chain: 'ronin',
        contract: USDC,
        ownerAddress: `ronin:${OWNER}`,
      },
      { evmClient: client },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2500000');
      expect(result.data.address).toBe(OWNER);
      expect(result.data.chain).toBe('ronin');
    }
  });
});

describe('verifyEvmToken', () => {
  it('verifies a real token with metadata and a real balance', async () => {
    const result = await verifyEvmToken({
      chain: 'eth',
      contract: USDC,
      ownerAddress: OWNER,
      evmClient: mockEvmClient(),
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'USD Coin', symbol: 'USDC', decimals: 6 },
      balanceBaseUnits: '2500000',
    });
  });

  it('decodes a bytes32 name from an older token', async () => {
    // Some older tokens return name() as a bare 32-byte word instead
    // of an ABI-encoded string.
    const bytes32 = (value: string): string =>
      `0x${[...new TextEncoder().encode(value)]
        .map((b) => b.toString(16).padStart(2, '0'))
        .join('')}`.padEnd(66, '0');
    const client = mockEvmClient({ name: bytes32('MKR') });
    const result = await verifyEvmToken({
      chain: 'eth',
      contract: USDC,
      ownerAddress: OWNER,
      evmClient: client,
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'MKR', symbol: 'USDC', decimals: 6 },
      balanceBaseUnits: '2500000',
    });
  });

  it('rejects a non-contract address', async () => {
    const client = mockEvmClient({ code: '0x' });
    const result = await verifyEvmToken({
      chain: 'eth',
      contract: USDC,
      ownerAddress: OWNER,
      evmClient: client,
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('not a token contract');
    }
  });

  it('rejects a bad-format address without touching the network', async () => {
    const client = mockEvmClient();
    const result = await verifyEvmToken({
      chain: 'eth',
      contract: '0x1234',
      ownerAddress: OWNER,
      evmClient: client,
    });
    expect(result.ok).toBe(false);
    expect((client.request as ReturnType<typeof vi.fn>).mock.calls).toHaveLength(0);
  });

  it('rejects a token whose metadata cannot be read', async () => {
    const client = mockEvmClient({ name: new Error('reverted') });
    const result = await verifyEvmToken({
      chain: 'eth',
      contract: USDC,
      ownerAddress: OWNER,
      evmClient: client,
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('Could not read this token');
    }
  });

  it('rejects metadata with decimals outside 0-36', async () => {
    const client = mockEvmClient({
      balanceOf: `0x${uint256Hex(0n)}`,
      decimals: `0x${uint256Hex(37n)}`,
    });
    const result = await verifyEvmToken({
      chain: 'eth',
      contract: USDC,
      ownerAddress: OWNER,
      evmClient: client,
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('decimals');
    }
  });
});

describe('TRC-20 balanceOf', () => {
  it('returns the exact base-unit balance with the token decimals', async () => {
    const result = await fetchTokenBalance(
      { chain: 'trx', contract: TRON_USDT, ownerAddress: TRON_OWNER },
      { transport: okTron },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('5000000');
      expect(result.data.decimals).toBe(6);
      expect(result.data.chain).toBe('trx');
    }
  });

  it('reads the balance from PublicNode when Trongrid 429s', async () => {
    // Fix programme, 2026-11-28: TRON USDT went missing in 3/10
    // baseline runs on Trongrid triggerconstantcontract 429s while
    // native TRX survived via its PublicNode fallback. The token
    // read now sweeps Trongrid -> PublicNode in the same order.
    const transport = tronTrongridDownTransport();
    const result = await fetchTokenBalance(
      { chain: 'trx', contract: TRON_USDT, ownerAddress: TRON_OWNER },
      { transport },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('5000000');
      expect(result.data.decimals).toBe(6);
      expect(result.data.chain).toBe('trx');
      // The answering endpoint is the source — never the dead primary.
      expect(result.data.source).toBe('tron-rpc.publicnode.com');
      expect(result.source).toBe('tron-rpc.publicnode.com');
    }
    const urls = (
      transport.request as ReturnType<typeof vi.fn>
    ).mock.calls.map((call) => String(call[0]));
    expect(urls.some((url) => url.includes('api.trongrid.io'))).toBe(true);
    expect(urls.some((url) => url.includes('tron-rpc.publicnode.com'))).toBe(true);
    expect(urls.every((url) => url.endsWith('/wallet/triggerconstantcontract'))).toBe(true);
  });

  it('errors when every TRON endpoint 429s', async () => {
    const result = await fetchTokenBalance(
      { chain: 'trx', contract: TRON_USDT, ownerAddress: TRON_OWNER },
      { transport: tronAllDownTransport() },
    );
    expect(result.status).toBe('error');
  });
});

describe('verifyTronToken', () => {
  it('verifies a real TRC-20 token with metadata and a real balance', async () => {
    const result = await verifyTronToken({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport: okTron,
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'Tether USD', symbol: 'USDT', decimals: 6 },
      balanceBaseUnits: '5000000',
    });
  });

  it('verifies via PublicNode when Trongrid 429s', async () => {
    // Add Token by contract must not fail with "Could not read this
    // token" while Trongrid throttles: metadata + balance both fall
    // through to PublicNode.
    const result = await verifyTronToken({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport: tronTrongridDownTransport(),
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'Tether USD', symbol: 'USDT', decimals: 6 },
      balanceBaseUnits: '5000000',
    });
  });

  it('rejects a non-contract address', async () => {
    const transport = tronTransport({ probeOk: false });
    const result = await verifyTronToken({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport,
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('not a token contract');
    }
  });

  it('rejects a bad-format address without touching the network', async () => {
    const transport = tronTransport({});
    const result = await verifyTronToken({
      contract: 'not-a-tron-address',
      ownerAddress: TRON_OWNER,
      transport,
    });
    expect(result.ok).toBe(false);
    expect((transport.request as ReturnType<typeof vi.fn>).mock.calls).toHaveLength(0);
  });
});

describe('fetchTronTokenMetadata', () => {
  it('decodes name, symbol and decimals from triggerconstantcontract', async () => {
    const result = await fetchTronTokenMetadata({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport: okTron,
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'Tether USD', symbol: 'USDT', decimals: 6 },
    });
  });

  it('reads metadata from PublicNode when Trongrid 429s', async () => {
    // The Add Token probe (decimals) and the name/symbol reads each
    // sweep Trongrid -> PublicNode, so verification survives a
    // Trongrid 429 exactly like the balance read does.
    const transport = tronTrongridDownTransport();
    const result = await fetchTronTokenMetadata({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport,
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'Tether USD', symbol: 'USDT', decimals: 6 },
    });
    const urls = (
      transport.request as ReturnType<typeof vi.fn>
    ).mock.calls.map((call) => String(call[0]));
    expect(urls.some((url) => url.includes('api.trongrid.io'))).toBe(true);
    expect(urls.some((url) => url.includes('tron-rpc.publicnode.com'))).toBe(true);
  });

  // Lane B L8: when every TRON endpoint is down, the probe reports
  // the token as unreadable — not as "not a token contract".
  it('reports an unreadable token when every TRON endpoint is down', async () => {
    const result = await fetchTronTokenMetadata({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport: tronAllDownTransport(),
    });
    expect(result).toEqual({
      ok: false,
      error: 'Could not read this token \u2014 check the address and try again',
    });
  });

  // Lane B L8: a probe that answers with no constant result is still
  // a non-contract address, not a transport failure.
  it('still reports a non-contract address as not a token contract', async () => {
    const result = await fetchTronTokenMetadata({
      contract: TRON_USDT,
      ownerAddress: TRON_OWNER,
      transport: tronTransport({}),
    });
    expect(result).toEqual({
      ok: false,
      error: 'This address is not a token contract on TRON',
    });
  });
});

describe('resolveTokenCoingeckoId', () => {
  // Deep Audit 2 (D-F18): the id cache is module state, so each test
  // starts clean — otherwise a cached id from one fixture would
  // answer the next test's lookup.
  beforeEach(() => {
    resetCoingeckoIdCache();
  });

  it('returns the CoinGecko id for a known contract', async () => {
    const fetchFn = vi.fn(async (url: string) => {
      expect(url).toContain('/coins/ethereum/contract/0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48');
      return { ok: true, status: 200, json: async () => ({ id: 'usd-coin' }) };
    });
    const result = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(result).toEqual({ id: 'usd-coin', image: null });
  });

  it('returns the CoinGecko image alongside the id when the listing has one', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        id: 'usd-coin',
        image: {
          small:
            'https://coin-images.coingecko.com/coins/images/6319/small/usdc.png',
        },
      }),
    }));
    const result = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(result).toEqual({
      id: 'usd-coin',
      image: 'https://coin-images.coingecko.com/coins/images/6319/small/usdc.png',
    });
  });

  it('returns the CoinGecko id for a Jetton via the-open-network', async () => {
    const NOT_MASTER = 'EQAvlWFDxGF2lXm67y4yzC17wYKD9A0guwPkMs1gOsM__NOT';
    const fetchFn = vi.fn(async (url: string) => {
      // Lane B L19: the TON address keeps its case — only 0x-hex
      // addresses are lowercased.
      expect(url).toContain(
        '/coins/the-open-network/contract/EQAvlWFDxGF2lXm67y4yzC17wYKD9A0guwPkMs1gOsM__NOT',
      );
      return { ok: true, status: 200, json: async () => ({ id: 'notcoin' }) };
    });
    const result = await resolveTokenCoingeckoId({
      platform: 'the-open-network',
      contract: NOT_MASTER,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(result).toEqual({ id: 'notcoin', image: null });
  });

  // Lane B L19: only 0x-hex addresses are lowercased. TON addresses
  // are case-sensitive base64url and Solana mints are case-sensitive
  // base58 — both keep their exact case in the lookup URL.
  it('lowercases only 0x addresses, never TON or Solana contracts', async () => {
    const seen: string[] = [];
    const fetchFn = vi.fn(async (url: string) => {
      seen.push(url);
      return { ok: true, status: 200, json: async () => ({ id: 'some-token' }) };
    });
    await resolveTokenCoingeckoId({
      platform: 'the-open-network',
      contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    await resolveTokenCoingeckoId({
      platform: 'solana',
      contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: '0xA0B86991C6218B36C1D19D4A2E9EB0CE3606EB48',
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(seen).toEqual([
      expect.stringContaining(
        '/coins/the-open-network/contract/EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      ),
      expect.stringContaining(
        '/coins/solana/contract/EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      ),
      expect.stringContaining(
        '/coins/ethereum/contract/0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
      ),
    ]);
  });

  it('returns null on 404 (unknown token still addable, price unavailable)', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: false,
      status: 404,
      json: async () => ({}),
    }));
    const result = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(result).toBeNull();
  });

  it('returns null when the network fails', async () => {
    const fetchFn = vi.fn(async () => {
      throw new Error('fetch failed');
    });
    const result = await resolveTokenCoingeckoId({
      platform: 'tron',
      contract: TRON_USDT,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(result).toBeNull();
  });

  // Lane B L9: a hung CoinGecko lookup returns null after 10 s instead
  // of hanging Add Token.
  it('returns null when the contract lookup hangs', async () => {
    vi.useFakeTimers();
    try {
      const fetchFn = vi.fn(() => new Promise<Response>(() => {}));
      const resultPromise = resolveTokenCoingeckoId({
        platform: 'ethereum',
        contract: USDC,
        fetchFn: fetchFn as unknown as typeof fetch,
      });
      await vi.advanceTimersByTimeAsync(10_000);
      await expect(resultPromise).resolves.toBeNull();
    } finally {
      vi.useRealTimers();
    }
  });

  // Iter37: headers land but the body stalls — the deadline race
  // must cover response.json(), settle null, and release the
  // session-cache entry so the next preview retries.
  it('returns null when the body stalls and releases the cache', async () => {
    vi.useFakeTimers();
    try {
      const fetchFn = vi.fn(async () => ({
        ok: true,
        status: 200,
        json: () => new Promise<never>(() => {}),
      }));
      const resultPromise = resolveTokenCoingeckoId({
        platform: 'ethereum',
        contract: USDC,
        fetchFn: fetchFn as unknown as typeof fetch,
      });
      await vi.advanceTimersByTimeAsync(10_000);
      await expect(resultPromise).resolves.toBeNull();
    } finally {
      vi.useRealTimers();
    }
    const good = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ id: 'usd-coin' }),
    }));
    const second = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: good as unknown as typeof fetch,
    });
    expect(second).toEqual({ id: 'usd-coin', image: null });
    expect(good).toHaveBeenCalledTimes(1);
  });

  // Deep Audit 2 (D-F18): a resolved id is cached for the page load —
  // the (platform, contract) -> id mapping is immutable, so a later
  // preview keeps the id (and the 'coingecko' verification source +
  // CoinGecko price/24h line) even when CoinGecko 429s that run,
  // instead of flipping to Unverified with a DexScreener price.
  it('keeps a resolved id when a later lookup 429s (no re-fetch)', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ id: 'usd-coin' }),
    }));
    const first = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(first).toEqual({ id: 'usd-coin', image: null });
    const rateLimited = vi.fn(async () => ({
      ok: false,
      status: 429,
      json: async () => ({}),
    }));
    const second = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: rateLimited as unknown as typeof fetch,
    });
    expect(second).toEqual({ id: 'usd-coin', image: null });
    expect(rateLimited).not.toHaveBeenCalled();
    expect(fetchFn).toHaveBeenCalledTimes(1);
  });

  it('does not cache a null — a 429 is retried on the next preview', async () => {
    const rateLimited = vi.fn(async () => ({
      ok: false,
      status: 429,
      json: async () => ({}),
    }));
    const first = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: rateLimited as unknown as typeof fetch,
    });
    expect(first).toBeNull();
    const fetchFn = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ id: 'usd-coin' }),
    }));
    const second = await resolveTokenCoingeckoId({
      platform: 'ethereum',
      contract: USDC,
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(second).toEqual({ id: 'usd-coin', image: null });
    expect(fetchFn).toHaveBeenCalledTimes(1);
  });

  it('shares one in-flight lookup between concurrent previews', async () => {
    const fetchFn = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ id: 'usd-coin' }),
    }));
    const [first, second] = await Promise.all([
      resolveTokenCoingeckoId({
        platform: 'ethereum',
        contract: USDC,
        fetchFn: fetchFn as unknown as typeof fetch,
      }),
      resolveTokenCoingeckoId({
        platform: 'ethereum',
        contract: USDC,
        fetchFn: fetchFn as unknown as typeof fetch,
      }),
    ]);
    expect(first).toEqual({ id: 'usd-coin', image: null });
    expect(second).toEqual({ id: 'usd-coin', image: null });
    expect(fetchFn).toHaveBeenCalledTimes(1);
  });
});

describe('TRON address helpers', () => {
  it('validates the USDT contract address and converts it to hex', () => {
    expect(isValidTronAddress(TRON_USDT)).toBe(true);
    // 21-byte address hex (0x41 + 20-byte hash); the 4-byte base58check
    // checksum is verified, not part of the address.
    expect(tronAddressToHex(TRON_USDT)).toBe('41a614f803b6fd780986a42c78ec9c7f77e6ded13c');
  });

  it('rejects a corrupted checksum', () => {
    expect(isValidTronAddress('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6u')).toBe(false);
    expect(tronAddressToHex('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6u')).toBeNull();
  });
});

describe('evmClientForChain — RPC failover (UI/UX fixes, item 19)', () => {
  it('reads a token balance through the backup RPC when the primary is down', async () => {
    const transport: FetchTransportLike = {
      request: vi.fn(async (url: string, init?: RequestInit) => {
        if (url.startsWith('https://ethereum-rpc.publicnode.com')) {
          throw new Error('Network error: primary down');
        }
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          method?: string;
          id?: unknown;
        };
        const result =
          body.method === 'eth_chainId'
            ? '0x1'
            : body.method === 'eth_call'
              ? `0x${uint256Hex(2500000n)}`
              : '0x0';
        return { jsonrpc: '2.0', id: body.id ?? 1, result };
      }),
    };
    const client = evmClientForChain('eth', undefined, transport);
    const result = await fetchTokenBalance(
      { chain: 'eth', contract: USDC, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2500000');
      expect(result.data.source).toBe('eth.drpc.org');
    }
  });

  it('errors when every RPC is down', async () => {
    const transport: FetchTransportLike = {
      request: vi.fn(async () => {
        throw new Error('Network error: all RPCs down');
      }),
    };
    const client = evmClientForChain('eth', undefined, transport);
    const result = await fetchTokenBalance(
      { chain: 'eth', contract: USDC, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(result.status).toBe('error');
  });

  it('sweeps past a pruned (null) receipt on the primary to the backup receipt', async () => {
    // Error-fix 2026-12-25: the primary public RPC prunes old
    // receipts and answers result:null for a mined transaction;
    // accepting that null as mempool-only stuck payments at
    // "Detected" forever. The backup's full receipt must win.
    const receipt = {
      blockHash: `0x${'11'.repeat(32)}`,
      blockNumber: '0x64',
      status: '0x1',
    };
    const seen: string[] = [];
    const transport: FetchTransportLike = {
      request: vi.fn(async (url: string, init?: RequestInit) => {
        seen.push(url);
        const body = JSON.parse(String(init?.body ?? '{}')) as { id?: unknown };
        const result = url.startsWith('https://ethereum-rpc.publicnode.com')
          ? null
          : receipt;
        return { jsonrpc: '2.0', id: body.id ?? 1, result };
      }),
    };
    const client = evmClientForChain('eth', undefined, transport);
    const result = await client.request({
      method: 'eth_getTransactionReceipt',
      params: [`0x${'ab'.repeat(32)}`],
    });
    expect(result).toEqual(receipt);
    expect(seen.length).toBeGreaterThan(1);
    expect(client.lastEndpoint?.()).toBe('https://eth.drpc.org');
  });

  it('returns null only when every endpoint answers a null receipt', async () => {
    const transport: FetchTransportLike = {
      request: vi.fn(async (_url: string, init?: RequestInit) => {
        const body = JSON.parse(String(init?.body ?? '{}')) as { id?: unknown };
        return { jsonrpc: '2.0', id: body.id ?? 1, result: null };
      }),
    };
    const client = evmClientForChain('eth', undefined, transport);
    const result = await client.request({
      method: 'eth_getTransactionReceipt',
      params: [`0x${'ab'.repeat(32)}`],
    });
    expect(result).toBeNull();
  });

  it('verifies CAKE on BSC through the third RPC when the first two 429', async () => {
    // Lane 1 (2026-11-28): BSC's first two endpoints (PublicNode,
    // Binance dataseed) 429 the shared sandbox egress, so Add Token
    // by contract failed with "Could not read this token". The third
    // endpoint (DeFiBit dataseed, probed live from loud-stone) answers
    // the same CAKE contract read — the sweep must reach it, and the
    // token must verify with its real on-chain metadata.
    const CAKE = '0x0E09FaBB73Bd3Ade0a17ECC321fD13a19e81cE82';
    const transport: FetchTransportLike = {
      request: vi.fn(async (url: string, init?: RequestInit) => {
        if (url !== 'https://bsc-dataseed1.defibit.io') {
          throw new Error('HTTP 429 Too Many Requests');
        }
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          method?: string;
          params?: unknown[];
          id?: unknown;
        };
        let result: string;
        if (body.method === 'eth_getCode') {
          result = '0x60006000';
        } else if (body.method === 'eth_chainId') {
          result = '0x38';
        } else if (body.method === 'eth_call') {
          const data = String(
            (body.params?.[0] as { data?: string } | undefined)?.data ?? '',
          ).toLowerCase();
          if (data.startsWith('0x06fdde03')) {
            result = `0x${abiStringHex('PancakeSwap Token')}`;
          } else if (data.startsWith('0x95d89b41')) {
            result = `0x${abiStringHex('Cake')}`;
          } else if (data.startsWith('0x313ce567')) {
            result = `0x${uint256Hex(18n)}`;
          } else if (data.startsWith('0x70a08231')) {
            result = `0x${uint256Hex(0n)}`;
          } else {
            throw new Error(`unexpected eth_call data ${data}`);
          }
        } else {
          throw new Error(`unexpected method ${body.method}`);
        }
        return { jsonrpc: '2.0', id: body.id ?? 1, result };
      }),
    };
    const client = evmClientForChain('bsc', undefined, transport);
    const result = await verifyEvmToken({
      chain: 'bsc',
      contract: CAKE,
      ownerAddress: OWNER,
      evmClient: client,
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'PancakeSwap Token', symbol: 'Cake', decimals: 18 },
      balanceBaseUnits: '0',
    });
    expect(client.lastEndpoint?.()).toBe('https://bsc-dataseed1.defibit.io');
  });

  it('preserves JSON-RPC error data on the thrown error (G-02 revert reasons)', async () => {
    // G-02: a revert's reason lives in error.data (an Error(string)
    // payload); the client used to drop it, so the simulation could
    // only read the message. The data must survive to the caller.
    const revertData =
      '0x08c379a000000000000000000000000000000000000000000000000000000000000000200000000000000000000000000000000000000000000000000000000000000014496e73756666696369656e742062616c616e63650000000000000000000000000000';
    const transport: FetchTransportLike = {
      request: vi.fn(async (url: string, init?: RequestInit) => {
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          id?: unknown;
        };
        return {
          jsonrpc: '2.0',
          id: body.id ?? 1,
          error: {
            code: 3,
            message: 'execution reverted: Insufficient balance',
            data: revertData,
          },
        };
      }),
    };
    const client = evmClientForChain('eth', undefined, transport);
    let caught: unknown;
    try {
      await client.request({
        method: 'eth_call',
        params: [{ to: USDC, data: '0x' }, 'latest'],
      });
    } catch (error) {
      caught = error;
    }
    expect(caught).toBeInstanceOf(Error);
    expect((caught as Error).message).toBe(
      'execution reverted: Insufficient balance',
    );
    expect((caught as { data?: unknown }).data).toBe(revertData);
  });
});

const SOL_USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const SOL_OWNER = 'DFeDnNjEonL96pQywDtanNuVGxSnjjq1aHjGGLjtxset';
/** The owner's USDC associated token account (verified PDA utility). */
const SOL_USDC_ATA = deriveAssociatedTokenAddress(SOL_OWNER, SOL_USDC_MINT)!;
const TON_USDT_MASTER = 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs';
const TON_OWNER = 'UQBfcPvE9ZZ0VXxBN_8zs7oJpf9q6ta8p7GZaaB97uWzvH5M';
const TOKEN_PROGRAM = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA';
const METAPLEX_PROGRAM = 'metaqbxxUerdq28cj1RbAWkYQm3ybzjb6a8bt518x1s';

/** Tiny base58 decode for building the Metaplex fixture (test-only). */
function decodeBase58Test(value: string): Uint8Array {
  const alphabet =
    '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';
  let n = 0n;
  for (const ch of value) n = n * 58n + BigInt(alphabet.indexOf(ch));
  let hex = n.toString(16);
  if (hex.length % 2 === 1) hex = `0${hex}`;
  const bytes = new Uint8Array(32);
  const raw = hex === '00' ? new Uint8Array(0) : hexToBytes(`0x${hex}`);
  bytes.set(raw, 32 - raw.length);
  return bytes;
}

/** Minimal Metaplex metadata account: key + update authority + mint +
 *  length-prefixed name/symbol/uri — with the legacy fixed-width
 *  padding real mints use (name 32, symbol 10, uri 200) and the length
 *  prefix recording the PADDED length, exactly as the live USDC
 *  metadata account reads (verified 2026-11-23). The implementation
 *  reads only the name and symbol; the rest is present so the layout
 *  is honest. */
function metaplexMetadataBase64(name: string, symbol: string, mint: string): string {
  const mintBytes = decodeBase58Test(mint);
  const nameBytes = new TextEncoder().encode(name);
  const symbolBytes = new TextEncoder().encode(symbol);
  const paddedName = new Uint8Array(32);
  paddedName.set(nameBytes);
  const paddedSymbol = new Uint8Array(10);
  paddedSymbol.set(symbolBytes);
  const out = new Uint8Array(1 + 32 + 32 + 4 + 32 + 4 + 10 + 4 + 200);
  const view = new DataView(out.buffer);
  let offset = 0;
  out[offset] = 4; // MetadataV1 key
  offset += 1 + 32; // update authority (zeros)
  out.set(mintBytes, offset);
  offset += 32;
  view.setUint32(offset, 32, true);
  offset += 4;
  out.set(paddedName, offset);
  offset += 32;
  view.setUint32(offset, 10, true);
  offset += 4;
  out.set(paddedSymbol, offset);
  offset += 10;
  view.setUint32(offset, 200, true); // empty uri, padded to 200
  return Buffer.from(out).toString('base64');
}

function mockSolTransport(overrides: {
  mintNull?: boolean;
  ataNull?: boolean;
  ataMalformed?: boolean;
  ataValueNotObject?: boolean;
  noMetadata?: boolean;
  primaryDown?: boolean;
} = {}): FetchTransportLike {
  return {
    request: vi.fn(async (url: string, init?: RequestInit) => {
      if (overrides.primaryDown === true && url.includes('solana-rpc.publicnode.com')) {
        throw new Error('Network error: primary down');
      }
      const body = JSON.parse(String(init?.body ?? '{}')) as {
        method?: string;
        params?: unknown[];
      };
      if (body.method === 'getAccountInfo') {
        const address = String(body.params?.[0] ?? '');
        // Lane A: the metadata read targets the mint's Metaplex
        // metadata PDA (getAccountInfo, base64) — never
        // getProgramAccounts: PublicNode refuses indexed requests
        // (-32602), so the old lookup failed for every mint.
        if (address === deriveMetaplexMetadataAddress(SOL_USDC_MINT)) {
          if (overrides.noMetadata === true) return { result: { value: null } };
          return {
            result: {
              value: {
                data: [
                  metaplexMetadataBase64('USD Coin', 'USDC', SOL_USDC_MINT),
                  'base64',
                ],
                executable: false,
                lamports: 0,
                owner: METAPLEX_PROGRAM,
                rentEpoch: 0,
              },
            },
          };
        }
        // The balance read targets the ATA; the metadata read targets
        // the mint. The mock answers each with its own shape.
        if (address === SOL_USDC_ATA) {
          if (overrides.ataNull === true) return { result: { value: null } };
          // L-18: a malformed answer — no `value` key at all, or a
          // present-but-not-an-object `value` — is an error, never a zero.
          if (overrides.ataMalformed === true) return { result: {} };
          if (overrides.ataValueNotObject === true) {
            return { result: { value: 'not-an-object' } };
          }
          return {
            result: {
              value: {
                data: {
                  parsed: {
                    info: {
                      isNative: false,
                      mint: SOL_USDC_MINT,
                      owner: SOL_OWNER,
                      state: 'initialized',
                      tokenAmount: {
                        amount: '2500000',
                        decimals: 6,
                        uiAmount: 2.5,
                      },
                    },
                    type: 'account',
                  },
                  program: 'spl-token',
                  space: 165,
                },
                executable: false,
                lamports: 2039280,
                owner: TOKEN_PROGRAM,
                rentEpoch: 361,
              },
            },
          };
        }
        if (overrides.mintNull === true) return { result: { value: null } };
        return {
          result: {
            value: {
              data: {
                parsed: {
                  info: {
                    decimals: 6,
                    isInitialized: true,
                    mintAuthority: SOL_USDC_MINT,
                    supply: '1000000000000',
                  },
                  program: 'spl-token',
                  type: 'mint',
                },
                program: 'spl-token',
                space: 82,
              },
              executable: false,
              lamports: 2039280,
              owner: TOKEN_PROGRAM,
              rentEpoch: 361,
            },
          },
        };
      }
      // No getProgramAccounts handler: the metadata read must use the
      // PDA getAccountInfo (PublicNode refuses indexed requests,
      // -32602). An unexpected call throws below, which fails the
      // test loudly.
      throw new Error(`unexpected Solana method ${body.method ?? ''}`);
    }),
  };
}

function mockTonApiTransport(overrides: { unknownMaster?: boolean } = {}): FetchTransportLike {
  return {
    request: vi.fn(async (url: string) => {
      if (url.includes(`/v2/jettons/${TON_USDT_MASTER}`)) {
        if (overrides.unknownMaster === true) throw new Error('HTTP 404');
        return {
          metadata: { name: 'Tether USD', symbol: 'USD₮', decimals: 6 },
          total_supply: '1000000000000000',
        };
      }
      if (url.includes(`/v2/accounts/${TON_OWNER}/jettons/${TON_USDT_MASTER}`)) {
        return { balance: '1000000' };
      }
      throw new Error(`unexpected TonAPI url ${url}`);
    }),
  };
}

describe('SPL balanceOf — UI/UX fixes, item 13', () => {
  it('returns the exact base-unit balance with the token decimals', async () => {
    const result = await fetchTokenBalance(
      { chain: 'sol', contract: SOL_USDC_MINT, ownerAddress: SOL_OWNER },
      { transport: mockSolTransport() },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2500000');
      expect(result.data.decimals).toBe(6);
    }
  });

  it('reads the balance through the backup RPC when the primary is down', async () => {
    const result = await fetchTokenBalance(
      { chain: 'sol', contract: SOL_USDC_MINT, ownerAddress: SOL_OWNER },
      { transport: mockSolTransport({ primaryDown: true }) },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.source).toBe('solana.publicnode.com');
    }
  });

  it('reports an error, never a zero, when the answer has no value key (L-18)', async () => {
    const result = await fetchTokenBalance(
      { chain: 'sol', contract: SOL_USDC_MINT, ownerAddress: SOL_OWNER },
      { transport: mockSolTransport({ ataMalformed: true }) },
    );
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe('Invalid response: expected a balance');
    }
  });

  it('reports an error, never a zero, when value is present but not an object (L-18)', async () => {
    const result = await fetchTokenBalance(
      { chain: 'sol', contract: SOL_USDC_MINT, ownerAddress: SOL_OWNER },
      { transport: mockSolTransport({ ataValueNotObject: true }) },
    );
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe('Invalid response: expected a balance');
    }
  });

  it('reports an exact zero balance when the owner has no token account', async () => {
    const result = await fetchTokenBalance(
      { chain: 'sol', contract: SOL_USDC_MINT, ownerAddress: SOL_OWNER },
      { transport: mockSolTransport({ ataNull: true }) },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });
});

describe('verifySplToken — UI/UX fixes, item 13', () => {
  it('verifies USDC with on-chain metadata and a real balance', async () => {
    const result = await verifySplToken({
      contract: SOL_USDC_MINT,
      ownerAddress: SOL_OWNER,
      transport: mockSolTransport(),
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'USD Coin', symbol: 'USDC', decimals: 6 },
      balanceBaseUnits: '2500000',
    });
  });

  it('rejects a mint with no account', async () => {
    const result = await verifySplToken({
      contract: SOL_USDC_MINT,
      ownerAddress: SOL_OWNER,
      transport: mockSolTransport({ mintNull: true }),
    });
    expect(result.ok).toBe(false);
  });

  it('rejects a mint with no Metaplex metadata', async () => {
    const result = await verifySplToken({
      contract: SOL_USDC_MINT,
      ownerAddress: SOL_OWNER,
      transport: mockSolTransport({ noMetadata: true }),
    });
    expect(result.ok).toBe(false);
  });

  it('rejects a bad-format mint without touching the network', async () => {
    const transport = mockSolTransport();
    const result = await verifySplToken({
      contract: 'not-a-mint',
      ownerAddress: SOL_OWNER,
      transport,
    });
    expect(result.ok).toBe(false);
    expect(transport.request).not.toHaveBeenCalled();
  });
});

describe('Jetton balanceOf — UI/UX fixes, item 13', () => {
  it('returns the exact base-unit balance with the token decimals', async () => {
    const result = await fetchTokenBalance(
      { chain: 'ton', contract: TON_USDT_MASTER, ownerAddress: TON_OWNER },
      { transport: mockTonApiTransport() },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('1000000');
      expect(result.data.decimals).toBe(6);
    }
  });

  it('reports an exact zero balance when the owner has no jetton wallet', async () => {
    const transport: FetchTransportLike = {
      request: vi.fn(async (url: string) => {
        if (url.includes('/v2/jettons/')) {
          return { metadata: { name: 'Tether USD', symbol: 'USD₮', decimals: 6 } };
        }
        throw new Error('HTTP 404');
      }),
    };
    const result = await fetchTokenBalance(
      { chain: 'ton', contract: TON_USDT_MASTER, ownerAddress: TON_OWNER },
      { transport },
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });
});

describe('verifyJettonToken — UI/UX fixes, item 13', () => {
  it('verifies USDT with TonAPI metadata and a real balance', async () => {
    const result = await verifyJettonToken({
      contract: TON_USDT_MASTER,
      ownerAddress: TON_OWNER,
      transport: mockTonApiTransport(),
    });
    expect(result).toEqual({
      ok: true,
      metadata: { name: 'Tether USD', symbol: 'USD₮', decimals: 6 },
      balanceBaseUnits: '1000000',
    });
  });

  it('rejects an unknown master (TonAPI 404)', async () => {
    const result = await verifyJettonToken({
      contract: TON_USDT_MASTER,
      ownerAddress: TON_OWNER,
      transport: mockTonApiTransport({ unknownMaster: true }),
    });
    expect(result.ok).toBe(false);
  });

  it('rejects a bad-format master without touching the network', async () => {
    const transport = mockTonApiTransport();
    const result = await verifyJettonToken({
      contract: 'not-a-master',
      ownerAddress: TON_OWNER,
      transport,
    });
    expect(result.ok).toBe(false);
    expect(transport.request).not.toHaveBeenCalled();
  });
});

// --- Token-transfer inputs (Lane 2) ----------------------------------------

describe('fetchJettonWalletAddress (Lane 2)', () => {
  // The USDT Jetton wallet of the tether treasury (TonAPI, live
  // 2026-11-24): a real Jetton wallet in raw '0:' form.
  const TREASURY_JETTON_WALLET =
    '0:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002';

  function mockJettonWalletTransport(
    walletAddress: string | null,
  ): FetchTransportLike {
    return {
      request: vi.fn(async (url: string) => {
        if (
          url.includes(
            `/v2/accounts/${TON_OWNER}/jettons/${TON_USDT_MASTER}`,
          )
        ) {
          if (walletAddress === null) throw new Error('HTTP 404');
          return {
            balance: '1000000',
            wallet_address: {
              address: walletAddress,
              is_scam: false,
              is_wallet: true,
            },
            jetton: {
              address: TON_USDT_MASTER,
              name: 'Tether USD',
              symbol: 'USD₮',
              decimals: 6,
            },
          };
        }
        throw new Error(`unexpected TonAPI url ${url}`);
      }),
    };
  }

  it('returns the raw 0: wallet address from the TonAPI wallet_address object', async () => {
    await expect(
      fetchJettonWalletAddress({
        contract: TON_USDT_MASTER,
        ownerAddress: TON_OWNER,
        transport: mockJettonWalletTransport(TREASURY_JETTON_WALLET),
      }),
    ).resolves.toBe(TREASURY_JETTON_WALLET);
  });

  it('returns null when the owner has no jetton wallet (TonAPI 404)', async () => {
    await expect(
      fetchJettonWalletAddress({
        contract: TON_USDT_MASTER,
        ownerAddress: TON_OWNER,
        transport: mockJettonWalletTransport(null),
      }),
    ).resolves.toBeNull();
  });

  it('throws on a non-404 transport failure', async () => {
    const transport: FetchTransportLike = {
      request: vi.fn(async () => {
        throw new Error('HTTP 500');
      }),
    };
    await expect(
      fetchJettonWalletAddress({
        contract: TON_USDT_MASTER,
        ownerAddress: TON_OWNER,
        transport,
      }),
    ).rejects.toThrow('HTTP 500');
  });
});

describe('deriveAssociatedTokenAddress (Lane 2)', () => {
  const USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
  const TOKEN_PROGRAM = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA';
  const TOKEN_2022_PROGRAM = 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb';
  const OWNER_A = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
  const OWNER_B = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';

  it('matches @solana/spl-token getAssociatedTokenAddressSync (token program)', () => {
    // Vectors from an independent @solana/spl-token 0.4.9 oracle,
    // 2026-11-24 (scratch only, never a runtime dependency).
    expect(
      deriveAssociatedTokenAddress(OWNER_A, USDC_MINT, TOKEN_PROGRAM),
    ).toBe('BGDSeeSBbHKvgtUiz1oqv3rJtDJvTwc8ToDqiRiSJpYj');
    expect(
      deriveAssociatedTokenAddress(OWNER_B, USDC_MINT, TOKEN_PROGRAM),
    ).toBe('6wzzozWHyumGXyBgFpxnYkpoPN2fserASyYW3Yj882Br');
  });

  it('matches the oracle for the Token-2022 program', () => {
    expect(
      deriveAssociatedTokenAddress(OWNER_A, USDC_MINT, TOKEN_2022_PROGRAM),
    ).toBe('EaM8iM6b7pRm7BUkmHWy3EB4WnKhhnRnwdJfecNjciYi');
  });

  it('returns null on a malformed address', () => {
    expect(
      deriveAssociatedTokenAddress('not-an-address', USDC_MINT),
    ).toBeNull();
    expect(deriveAssociatedTokenAddress(OWNER_A, 'not-a-mint')).toBeNull();
  });
});

describe('deriveMetaplexMetadataAddress (Lane A)', () => {
  it('matches the live chain for BONK', () => {
    // Ground truth: api.mainnet-beta.solana.com getProgramAccounts
    // on the Metaplex program filtered to the BONK mint, 2026-11-24
    // — the returned account pubkey is this PDA.
    expect(
      deriveMetaplexMetadataAddress(
        'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263',
      ),
    ).toBe('FDZZbyY9XGpL3CNKUZxLk3wFTTQYL3TkDiDzqxrizcPN');
  });

  it('returns null on a malformed mint', () => {
    expect(deriveMetaplexMetadataAddress('not-a-mint')).toBeNull();
  });
});

// --- Performance programme, Lane 3B (Rank 5) ------------------------------
// Multicall3 batching: a fake EVM client that answers tryAggregate
// with a hand-encoded return, so the batch path is exercised without
// a live chain. The aggregate calldata is cross-checked against
// viem's own ABI encoder — the implementation hand-encodes, so the
// cross-check is the independent verification.
import { decodeFunctionResult, encodeFunctionData } from 'viem';
import {
  fetchTokenBalances,
  MULTICALL3_ADDRESS,
} from './token-balances';

const DAI = '0x6B175474E89094C44Da98b954EedeAC495271d0F';
const LINK = '0x514910771AF9Ca656af840dff83E8264EcF986CA';

function batchUint256Hex(value: bigint): string {
  return '0x' + uint256Hex(value);
}

/**
 * tryAggregate return for the given per-token balances: null means
 * that call reverted (success=false, empty returnData). Hand-encoded
 * to the same ABI shape the implementation decodes. Element offsets
 * are relative to the array data after the length word (byte 64):
 * element i starts at n*32 (table) + i*128 (tuple size) — a
 * response tuple is 128 bytes (success + returnData offset +
 * length + 32-byte uint256).
 *
 * CORRECTION (recovery, 2026-11-30): the first draft used
 * 32 + n*32 + i*128, counting the length word in the base — the
 * same off-by-32 error as the implementation's decoder first draft,
 * so the two agreed while both disagreeing with real ABI encoding.
 * A viem cross-check on the response (see the first batch test)
 * pins the convention now.
 */
function tryAggregateResponse(
  balances: Array<bigint | null>,
): string {
  const n = balances.length;
  let out = '0x';
  out += '0'.repeat(62) + '20'; // offset to the array
  out += uint256Hex(BigInt(n)); // array length
  for (let i = 0; i < n; i += 1) {
    out += uint256Hex(BigInt(n * 32 + i * 128));
  }
  for (let i = 0; i < n; i += 1) {
    // noUncheckedIndexedAccess: the index is in range (i < n), so
    // undefined cannot occur; ?? null keeps the type exact.
    const balance = balances[i] ?? null;
    out += uint256Hex(balance === null ? 0n : 1n); // success
    out += uint256Hex(64n); // offset to returnData
    if (balance === null) {
      out += uint256Hex(0n); // empty returnData
    } else {
      out += uint256Hex(32n);
      out += uint256Hex(balance);
    }
  }
  return out;
}

/**
 * Fake client for the batch tests: records every request, answers
 * eth_chainId / eth_getCode / eth_call (balanceOf, tryAggregate,
 * decimals) from the given per-token balances. tryAggregate behaviour
 * is overridden per test via `aggregate`.
 */
function mockBatchClient(opts: {
  chainId?: string;
  code?: string;
  aggregate: string | Error;
  balances?: Record<string, bigint>;
}): EvmRpcClient & {
  requests: Array<{ method: string; params?: unknown[] }>;
} {
  const requests: Array<{ method: string; params?: unknown[] }> = [];
  const balances = opts.balances ?? {
    [USDC.toLowerCase()]: 2500000n,
    [DAI.toLowerCase()]: 1000000000000000000n,
    [LINK.toLowerCase()]: 5000000000000000000n,
  };
  const request = vi.fn(async (args: { method: string; params?: unknown[] }) => {
    requests.push({ method: args.method, params: args.params });
    if (args.method === 'eth_chainId') return opts.chainId ?? '0x1';
    if (args.method === 'eth_getCode') return opts.code ?? '0x60006000';
    if (args.method === 'eth_call') {
      const call = args.params?.[0] as { to?: string; data?: string } | undefined;
      const data = String(call?.data ?? '').toLowerCase();
      const to = String(call?.to ?? '').toLowerCase();
      if (data.startsWith('0xbce38bd7')) {
        if (to !== MULTICALL3_ADDRESS.toLowerCase()) {
          throw new Error('aggregate call to ' + to);
        }
        if (opts.aggregate instanceof Error) throw opts.aggregate;
        return opts.aggregate;
      }
      if (data.startsWith('0x70a08231')) {
        const contract = String(call?.to ?? '').toLowerCase();
        const balance = balances[contract];
        if (balance === undefined) throw new Error('unexpected token ' + contract);
        return batchUint256Hex(balance);
      }
      if (data.startsWith('0x313ce567')) return batchUint256Hex(6n);
      throw new Error('unexpected eth_call data ' + data);
    }
    throw new Error('unexpected method ' + args.method);
  });
  return { request, requests };
}

/** tryAggregate ABI, shared by the request and response viem cross-checks. */
const TRY_AGGREGATE_ABI = [
  {
    name: 'tryAggregate',
    type: 'function',
    stateMutability: 'view',
    inputs: [
      { name: 'requireSuccess', type: 'bool' },
      {
        name: 'calls',
        type: 'tuple[]',
        components: [
          { name: 'target', type: 'address' },
          { name: 'callData', type: 'bytes' },
        ],
      },
    ],
    outputs: [
      {
        name: 'returnData',
        type: 'tuple[]',
        components: [
          { name: 'success', type: 'bool' },
          { name: 'returnData', type: 'bytes' },
        ],
      },
    ],
  },
] as const;

describe('fetchTokenBalances — Lane 3B Multicall3 batching (Rank 5)', () => {
  const TOKENS = [
    { contract: USDC, decimals: 6 },
    { contract: DAI, decimals: 18 },
    { contract: LINK, decimals: 18 },
  ];

  it('batches three balances into one aggregate call (one chainId + one getCode + one eth_call)', async () => {
    const aggregate = tryAggregateResponse([2500000n, 1000000000000000000n, 5000000000000000000n]);
    // Independent cross-check on the RESPONSE side too: viem must
    // decode the hand-built aggregate return to the same balances.
    // (The request side has this check already; the response side
    // needs it as well — a hand encoder and a hand decoder can share
    // one wrong convention and still agree with each other, which is
    // exactly how the off-by-32 base survived the first draft.)
    const decodedByViem = decodeFunctionResult({
      abi: TRY_AGGREGATE_ABI,
      functionName: 'tryAggregate',
      data: aggregate as `0x${string}`,
    });
    expect(decodedByViem).toHaveLength(3);
    expect(
      decodedByViem.map((entry) =>
        entry.success ? BigInt(entry.returnData).toString() : null,
      ),
    ).toEqual(['2500000', '1000000000000000000', '5000000000000000000']);
    const client = mockBatchClient({ aggregate });
    const results = await fetchTokenBalances(
      { chain: 'eth', tokens: TOKENS, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(results).toHaveLength(3);
    expect(results.map((r) => r.status)).toEqual(['ok', 'ok', 'ok']);
    expect(
      results.map((r) => (r.status === 'ok' ? r.data.valueBaseUnits : null)),
    ).toEqual(['2500000', '1000000000000000000', '5000000000000000000']);
    const methods = client.requests.map((r) => r.method);
    expect(methods.filter((m) => m === 'eth_chainId')).toHaveLength(1);
    expect(methods.filter((m) => m === 'eth_getCode')).toHaveLength(1);
    const calls = client.requests.filter((r) => r.method === 'eth_call');
    expect(calls).toHaveLength(1);
    const call = calls[0]?.params?.[0] as { to?: string; data?: string };
    expect(call?.to?.toLowerCase()).toBe(MULTICALL3_ADDRESS.toLowerCase());
    // Independent cross-check: viem's ABI encoder must produce the
    // exact calldata the hand-encoder built.
    const ownerWord = OWNER.toLowerCase().replace(/^0x/, '').padStart(64, '0');
    const expected = encodeFunctionData({
      abi: TRY_AGGREGATE_ABI,
      functionName: 'tryAggregate',
      args: [
        false,
        TOKENS.map((t) => ({
          target: t.contract as `0x${string}`,
          callData: ('0x70a08231' + ownerWord) as `0x${string}`,
        })),
      ],
    });
    expect(call?.data?.toLowerCase()).toBe(expected.toLowerCase());
  });

  it('a reverting token falls back per-token without failing the batch', async () => {
    const aggregate = tryAggregateResponse([2500000n, null, 5000000000000000000n]);
    const client = mockBatchClient({ aggregate });
    const results = await fetchTokenBalances(
      { chain: 'eth', tokens: TOKENS, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(results.map((r) => r.status)).toEqual(['ok', 'ok', 'ok']);
    expect(
      results.map((r) => (r.status === 'ok' ? r.data.valueBaseUnits : null)),
    ).toEqual(['2500000', '1000000000000000000', '5000000000000000000']);
    // Exactly one per-token balanceOf: the reverting middle token.
    const balanceOfs = client.requests.filter(
      (r) =>
        r.method === 'eth_call' &&
        String(
          (r.params?.[0] as { data?: string } | undefined)?.data ?? '',
        )
          .toLowerCase()
          .startsWith('0x70a08231'),
    );
    expect(balanceOfs).toHaveLength(1);
  });

  it('a chain without Multicall3 falls back to per-token reads', async () => {
    const client = mockBatchClient({
      chainId: '0x38',
      code: '0x',
      aggregate: tryAggregateResponse([2500000n, 1000000000000000000n, 5000000000000000000n]),
    });
    const results = await fetchTokenBalances(
      { chain: 'bsc', tokens: TOKENS, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(results.map((r) => r.status)).toEqual(['ok', 'ok', 'ok']);
    const calls = client.requests.filter((r) => r.method === 'eth_call');
    // No aggregate call at all: three per-token balanceOf reads.
    expect(calls).toHaveLength(3);
    expect(
      calls.every((r) =>
        String(
          (r.params?.[0] as { data?: string } | undefined)?.data ?? '',
        )
          .toLowerCase()
          .startsWith('0x70a08231'),
      ),
    ).toBe(true);
  });

  it('an aggregate RPC failure falls back to per-token reads', async () => {
    const client = mockBatchClient({ aggregate: new Error('boom') });
    const results = await fetchTokenBalances(
      { chain: 'eth', tokens: TOKENS, ownerAddress: OWNER },
      { evmClient: client },
    );
    expect(results.map((r) => r.status)).toEqual(['ok', 'ok', 'ok']);
    const balanceOfs = client.requests.filter(
      (r) =>
        r.method === 'eth_call' &&
        String(
          (r.params?.[0] as { data?: string } | undefined)?.data ?? '',
        )
          .toLowerCase()
          .startsWith('0x70a08231'),
    );
    expect(balanceOfs).toHaveLength(3);
  });

  it('batches Ronin tokens for a ronin: owner (C-M06)', async () => {
    // The Multicall3 path built its calldata from the raw owner, so
    // a `ronin:` prefix was encoded into the balanceOf argument.
    // The batch normalises first: the aggregate calldata must carry
    // the stripped 0x owner word, and the returned addresses too.
    const aggregate = tryAggregateResponse([2500000n, 1000000000000000000n, 5000000000000000000n]);
    const client = mockBatchClient({ chainId: '0x7e4', aggregate });
    const results = await fetchTokenBalances(
      { chain: 'ronin', tokens: TOKENS, ownerAddress: `ronin:${OWNER}` },
      { evmClient: client },
    );
    expect(results.map((r) => r.status)).toEqual(['ok', 'ok', 'ok']);
    expect(
      results.map((r) =>
        r.status === 'ok' ? r.data.address : null,
      ),
    ).toEqual([OWNER, OWNER, OWNER]);
    const calls = client.requests.filter((r) => r.method === 'eth_call');
    expect(calls).toHaveLength(1);
    const call = calls[0]?.params?.[0] as { to?: string; data?: string };
    const ownerWord = OWNER.toLowerCase().replace(/^0x/, '').padStart(64, '0');
    const expected = encodeFunctionData({
      abi: TRY_AGGREGATE_ABI,
      functionName: 'tryAggregate',
      args: [
        false,
        TOKENS.map((t) => ({
          target: t.contract as `0x${string}`,
          callData: ('0x70a08231' + ownerWord) as `0x${string}`,
        })),
      ],
    });
    expect(call?.data?.toLowerCase()).toBe(expected.toLowerCase());
  });
});

describe('fetchTokenBalances — malformed chain identity (Iter41)', () => {
  it('refuses a chain id answer that only prefix-matches the chain', async () => {
    for (const chainId of ['0x1junk', '1junk', ' 0x1 ', '-1', '0x0']) {
      const client = mockBatchClient({
        chainId,
        aggregate: tryAggregateResponse([2500000n]),
      });
      const results = await fetchTokenBalances(
        {
          chain: 'eth',
          tokens: [{ contract: USDC, decimals: 6 }],
          ownerAddress: OWNER,
        },
        { evmClient: client },
      );
      expect(results.map((r) => r.status)).toEqual(['error']);
    }
  });
});
