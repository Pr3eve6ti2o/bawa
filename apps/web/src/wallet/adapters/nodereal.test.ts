/**
 * Tests for the NodeReal MegaNode (BSCTrace) history source (BSC) —
 * payment-chain allowlist lane (2026-12-04), hands-on, 0 Sol calls.
 *
 * Fixtures are built from the live `nr_getAssetTransfers` responses
 * probed 2026-12-04 against a known funded BSC address (see
 * nodereal.ts header) — no live key, no network. The two method-shape
 * facts the probes settled are pinned here: `params` is an ARRAY with
 * one object (an object `params` is rejected with -32700), and the
 * category field is singular `category` (a `categories` field is
 * ignored and the call fails with -32000 "invalid category param").
 */
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  NODEREAL_BSC_BASE,
  NODEREAL_KEY_REJECTED_REASON,
  NODEREAL_NOT_CONFIGURED_REASON,
  NODEREAL_PAGE_SIZE,
  NODEREAL_RATE_LIMIT_REASON,
  buildAssetTransfersBody,
  decodeNodeRealPageCursor,
  encodeNodeRealPageCursor,
  fetchNodeRealHistory,
  fetchNodeRealHistoryPage,
  fetchNodeRealTokenHistory,
  fetchNodeRealTokenHistoryPage,
  noderealApiKey,
  noderealEndpoint,
  parseAssetTransfers,
  parseNodeRealNextPageKey,
} from './nodereal';
import type { FetchTransport } from './types';

const ADDRESS = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
const OTHER = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const JUN_CONTRACT = '0x86d91691898c73757740450274ea8f8058b7ee6c';
const CAKE_CONTRACT = '0x0E09FaBB73Bd3Ade0a17ECC321fD13a19e81cE82';

afterEach(() => {
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

describe('nodereal key + endpoint', () => {
  it('reads VITE_NODEREAL_API_KEY', () => {
    vi.stubEnv('VITE_NODEREAL_API_KEY', 'nrkey123');
    expect(noderealApiKey()).toBe('nrkey123');
  });

  it('treats a missing or blank key as unset', () => {
    expect(noderealApiKey()).toBeNull();
    vi.stubEnv('VITE_NODEREAL_API_KEY', '   ');
    expect(noderealApiKey()).toBeNull();
  });

  it('builds the BSC endpoint with the key as the path segment', () => {
    expect(noderealEndpoint('nrkey123')).toBe(
      `${NODEREAL_BSC_BASE}/nrkey123`,
    );
  });

  it('names the setup in the not-configured reason', () => {
    expect(NODEREAL_NOT_CONFIGURED_REASON).toContain('BNB Smart Chain history is not set up');
    expect(NODEREAL_NOT_CONFIGURED_REASON).not.toContain('VITE_');
  });

  it('caps one page at ten rows regardless of the requested limit', () => {
    expect(NODEREAL_PAGE_SIZE).toBe(10);
  });
});

describe('nr_getAssetTransfers request', () => {
  it('sends params as an array with one object, singular category', () => {
    const body = buildAssetTransfersBody(
      { toAddress: ADDRESS },
      ['external', '20'],
      10,
    );
    expect(body).toMatchObject({
      jsonrpc: '2.0',
      method: 'nr_getAssetTransfers',
      params: [
        {
          toAddress: ADDRESS,
          category: ['external', '20'],
          pageSize: 10,
        },
      ],
    });
  });

  it('carries a pageKey when one is given', () => {
    const body = buildAssetTransfersBody(
      { fromAddress: ADDRESS },
      ['external'],
      10,
      'page-key-abc',
    );
    expect(body).toMatchObject({
      params: [{ pageKey: 'page-key-abc' }],
    });
  });
});

function nativeRow(overrides: Record<string, unknown> = {}) {
  return {
    hash: '0x144bf655f6ad276c42e6380997db73eff30725923a2c089fb7e57b3e3d07a32b',
    category: 'external',
    blockNum: '0x1b6ba0d',
    from: OTHER,
    to: ADDRESS,
    value: '0x2386f26fc10000',
    asset: 'BNB',
    blockTimeStamp: 1685718068,
    receiptsStatus: 1,
    ...overrides,
  };
}

function tokenRow(overrides: Record<string, unknown> = {}) {
  return {
    hash: '0x0c93295bbe941c5cc0c98c5e4eb3bde5181e79bc36a5972ce6b20ebbf255cafa',
    category: '20',
    blockNum: '0x1b6ba0d',
    from: OTHER,
    to: ADDRESS,
    value:
      '0x0000000000000000000000000000000000000000000000056bc75e2d63100000',
    asset: 'JUN',
    contractAddress: JUN_CONTRACT,
    decimal: '18',
    blockTimeStamp: 1619948361,
    receiptsStatus: 1,
    ...overrides,
  };
}

describe('parseAssetTransfers', () => {
  it('parses a native incoming transfer (hex value, epoch timestamp)', () => {
    const rows = parseAssetTransfers(
      { result: { transfers: [nativeRow()] } },
      {
        address: ADDRESS.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows).not.toBeNull();
    expect(rows).toHaveLength(1);
    const [row] = rows ?? [];
    expect(row?.tx).toMatchObject({
      hash: '0x144bf655f6ad276c42e6380997db73eff30725923a2c089fb7e57b3e3d07a32b',
      chain: 'bsc',
      networkId: 'eip155:56',
      direction: 'in',
      // 0x2386f26fc10000 = 10^16 wei = 0.01 BNB.
      amountBaseUnits: '10000000000000000',
      timestamp: 1685718068 * 1000,
      status: 'confirmed',
      counterparty: OTHER,
      explorerUrl:
        'https://bscscan.com/tx/0x144bf655f6ad276c42e6380997db73eff30725923a2c089fb7e57b3e3d07a32b',
    });
    expect(row?.blockNum).toBe(0x1b6ba0d);
    // Native rows carry no token field.
    expect(row?.tx.token).toBeUndefined();
  });

  it('parses a token transfer with the contract decimals (digit string)', () => {
    const rows = parseAssetTransfers(
      { result: { transfers: [tokenRow()] } },
      {
        address: ADDRESS.toLowerCase(),
        contract: JUN_CONTRACT.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows).not.toBeNull();
    expect(rows).toHaveLength(1);
    const [row] = rows ?? [];
    expect(row?.tx).toMatchObject({
      direction: 'in',
      // 32-byte padded hex value = 10^20 base units = 100 JUN.
      amountBaseUnits: '100000000000000000000',
      timestamp: 1619948361 * 1000,
      status: 'confirmed',
      token: { symbol: 'JUN', decimals: 18 },
    });
  });

  it('drops transfers of another contract instead of failing the page', () => {
    const rows = parseAssetTransfers(
      { result: { transfers: [tokenRow()] } },
      {
        address: ADDRESS.toLowerCase(),
        contract: CAKE_CONTRACT.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows).toEqual([]);
  });

  it('drops transfers where the address is in neither party', () => {
    const rows = parseAssetTransfers(
      {
        result: {
          transfers: [
            nativeRow({
              from: OTHER,
              to: '0x000000000000000000000000000000000000dEaD',
            }),
          ],
        },
      },
      {
        address: ADDRESS.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows).toEqual([]);
  });

  it('marks a failed receipt (receiptsStatus 0) as failed', () => {
    const rows = parseAssetTransfers(
      { result: { transfers: [nativeRow({ receiptsStatus: 0 })] } },
      {
        address: ADDRESS.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows?.[0]?.tx.status).toBe('failed');
  });

  it('fails the whole page on a malformed row', () => {
    const rows = parseAssetTransfers(
      { result: { transfers: [nativeRow({ value: 'not-hex' })] } },
      {
        address: ADDRESS.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows).toBeNull();
  });

  it('fails the whole page when transfers is not a list', () => {
    const rows = parseAssetTransfers(
      { result: { transfers: 'junk' } },
      {
        address: ADDRESS.toLowerCase(),
        explorerBase: 'https://bscscan.com',
        chain: 'bsc',
        networkId: 'eip155:56',
      },
    );
    expect(rows).toBeNull();
  });
});

function mockTransport(body: unknown): FetchTransport {
  return {
    request: vi.fn(async () => body),
  } as unknown as FetchTransport;
}

describe('fetchNodeRealHistory', () => {
  it('merges incoming + outgoing, dedupes by hash, newest block first', async () => {
    const incoming = {
      result: {
        transfers: [
          nativeRow({ blockNum: '0x1b6ba0d' }),
          nativeRow({
            hash: '0xb9a6d15d80fb793ef016e23d259fe4d0ebe519cf0cfa38c44e29624369e797fc',
            blockNum: '0x1b6bd3b',
            value: '0x3882acde851a76',
          }),
        ],
      },
    };
    const outgoing = {
      result: {
        transfers: [
          // Same hash as the incoming page's first row (one tx, both
          // directions list it) — deduped, not doubled.
          nativeRow({ blockNum: '0x1b6ba0d', from: ADDRESS, to: OTHER }),
          nativeRow({
            hash: '0x464312b4a08b3996f39f8fd1222c0ef10a9578cc44a2bf97fb4f9e09f74fbb3a',
            blockNum: '0x1b6b900',
            from: ADDRESS,
            to: OTHER,
            value: '0x174876e800',
          }),
        ],
      },
    };
    let call = 0;
    const transport: FetchTransport = {
      request: vi.fn(async (_url: string, init?: RequestInit) => {
        call += 1;
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          params: { toAddress?: string }[];
        };
        return body.params[0]?.toAddress !== undefined ? incoming : outgoing;
      }),
    } as unknown as FetchTransport;
    const result = await fetchNodeRealHistory(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(call).toBe(2);
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('nodereal');
    // Newest block first: 0x1b6bd3b, then 0x1b6ba0d, then 0x1b6b900.
    expect(result.data.map((tx) => tx.hash)).toEqual([
      '0xb9a6d15d80fb793ef016e23d259fe4d0ebe519cf0cfa38c44e29624369e797fc',
      '0x144bf655f6ad276c42e6380997db73eff30725923a2c089fb7e57b3e3d07a32b',
      '0x464312b4a08b3996f39f8fd1222c0ef10a9578cc44a2bf97fb4f9e09f74fbb3a',
    ]);
    expect(result.data[0]?.direction).toBe('in');
    expect(result.data[2]?.direction).toBe('out');
  });

  it('fails the whole read when one direction errors (no partial page)', async () => {
    let call = 0;
    const transport: FetchTransport = {
      request: vi.fn(async () => {
        call += 1;
        if (call === 1) return { result: { transfers: [nativeRow()] } };
        throw new Error('HTTP 429 https://bsc-mainnet.nodereal.io/v1/nrkey123');
      }),
    } as unknown as FetchTransport;
    const result = await fetchNodeRealHistory(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe(NODEREAL_RATE_LIMIT_REASON);
    }
  });

  it('maps a 401 to the key-rejected reason', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => {
        throw new Error('HTTP 401 https://bsc-mainnet.nodereal.io/v1/nrkey123');
      }),
    } as unknown as FetchTransport;
    const result = await fetchNodeRealHistory(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe(NODEREAL_KEY_REJECTED_REASON);
    }
  });

  it('surfaces a JSON-RPC error object with its code and message', async () => {
    const transport = mockTransport({
      jsonrpc: '2.0',
      id: 1,
      error: { code: -32000, message: 'invalid category param' },
    });
    const result = await fetchNodeRealHistory(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('-32000');
      expect(result.reason).toContain('invalid category param');
    }
  });

  it('errors on a malformed page', async () => {
    const transport = mockTransport({ result: { transfers: 'junk' } });
    const result = await fetchNodeRealHistory(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(result.status).toBe('error');
  });
});

describe('fetchNodeRealTokenHistory', () => {
  it('posts category 20 and filters by contract', async () => {
    const seen: unknown[] = [];
    const transport: FetchTransport = {
      request: vi.fn(async (_url: string, init?: RequestInit) => {
        seen.push(JSON.parse(String(init?.body ?? '{}')));
        return {
          jsonrpc: '2.0',
          id: 1,
          result: { transfers: [tokenRow()] },
        };
      }),
    } as unknown as FetchTransport;
    const result = await fetchNodeRealTokenHistory(
      'nrkey123',
      JUN_CONTRACT,
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    expect(result.data[0]?.token).toEqual({ symbol: 'JUN', decimals: 18 });
    // Both direction calls used category ["20"].
    expect(seen).toHaveLength(2);
    for (const body of seen as { params: { category: string[] }[] }[]) {
      expect(body.params[0]?.category).toEqual(['20']);
    }
  });
});

describe('NodeReal pagination (B2)', () => {
  it('reads pageKey from the response, null when absent', () => {
    expect(
      parseNodeRealNextPageKey({ result: { transfers: [], pageKey: 'key-2' } }),
    ).toBe('key-2');
    expect(parseNodeRealNextPageKey({ result: { transfers: [] } })).toBeNull();
    expect(
      parseNodeRealNextPageKey({ result: { transfers: [], pageKey: '' } }),
    ).toBeNull();
    expect(
      parseNodeRealNextPageKey({ result: { transfers: [], pageKey: 7 } }),
    ).toBeNull();
    expect(parseNodeRealNextPageKey({})).toBeNull();
  });

  it('encodes and decodes the two-direction page cursor, null when both sides end', () => {
    expect(encodeNodeRealPageCursor(null, null)).toBeNull();
    const cursor = encodeNodeRealPageCursor('in-key', null);
    expect(cursor).not.toBeNull();
    expect(decodeNodeRealPageCursor(cursor as string)).toEqual({ inKey: 'in-key', outKey: null });
    expect(decodeNodeRealPageCursor('not-json')).toBeNull();
    expect(decodeNodeRealPageCursor('{"inKey":7}')).toBeNull();
  });

  it('fetchNodeRealHistoryPage returns the merged page and null when neither side paginates', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async (_url: string, init?: RequestInit) => {
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          params: { toAddress?: string }[];
        };
        return {
          result: {
            transfers: [
              body.params[0]?.toAddress !== undefined
                ? nativeRow()
                : nativeRow({
                    hash: '0x464312b4a08b3996f39f8fd1222c0ef10a9578cc44a2bf97fb4f9e09f74fbb3a',
                    from: ADDRESS,
                    to: OTHER,
                  }),
            ],
          },
        };
      }),
    } as unknown as FetchTransport;
    const page = await fetchNodeRealHistoryPage(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(page.status).toBe('ok');
    if (page.status !== 'ok') return;
    expect(page.data.txs).toHaveLength(2);
    expect(page.data.nextCursor).toBeNull();
  });

  it('fetchNodeRealHistoryPage walks to the next page with the returned pageKeys', async () => {
    const seen: unknown[] = [];
    const transport: FetchTransport = {
      request: vi.fn(async (_url: string, init?: RequestInit) => {
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          params: { toAddress?: string; pageKey?: string }[];
        };
        seen.push(body);
        const isIncoming = body.params[0]?.toAddress !== undefined;
        const pageKey = body.params[0]?.pageKey;
        if (pageKey === undefined) {
          // First round: one row per direction, each side offers a next page.
          return {
            result: {
              transfers: [
                isIncoming
                  ? nativeRow()
                  : nativeRow({
                      hash: '0x464312b4a08b3996f39f8fd1222c0ef10a9578cc44a2bf97fb4f9e09f74fbb3a',
                      from: ADDRESS,
                      to: OTHER,
                    }),
              ],
              pageKey: isIncoming ? 'in-key-2' : 'out-key-2',
            },
          };
        }
        // Second round: one more row per direction, no further pages.
        return {
          result: {
            transfers: [
              isIncoming
                ? nativeRow({
                    hash: '0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
                    blockNum: '0x1b6b800',
                  })
                : nativeRow({
                    hash: '0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
                    blockNum: '0x1b6b700',
                    from: ADDRESS,
                    to: OTHER,
                  }),
            ],
          },
        };
      }),
    } as unknown as FetchTransport;
    const first = await fetchNodeRealHistoryPage(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(first.status).toBe('ok');
    if (first.status !== 'ok') return;
    expect(first.data.txs).toHaveLength(2);
    expect(first.data.nextCursor).not.toBeNull();
    const second = await fetchNodeRealHistoryPage(
      'nrkey123',
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
      first.data.nextCursor as string,
    );
    expect(second.status).toBe('ok');
    if (second.status !== 'ok') return;
    expect(second.data.txs).toHaveLength(2);
    expect(second.data.nextCursor).toBeNull();
    // The second round carried both pageKeys back to the API.
    const secondRound = (seen as { params: { pageKey?: string }[] }[]).slice(2);
    expect(secondRound.map((body) => body.params[0]?.pageKey).sort()).toEqual([
      'in-key-2',
      'out-key-2',
    ]);
  });

  it('fetchNodeRealTokenHistoryPage returns token rows plus the next cursor', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        jsonrpc: '2.0',
        id: 1,
        result: { transfers: [tokenRow()], pageKey: 'tok-key-2' },
      })),
    } as unknown as FetchTransport;
    const page = await fetchNodeRealTokenHistoryPage(
      'nrkey123',
      JUN_CONTRACT,
      ADDRESS,
      10,
      'bsc',
      'eip155:56',
      transport,
      'https://bscscan.com',
    );
    expect(page.status).toBe('ok');
    if (page.status !== 'ok') return;
    expect(page.data.txs).toHaveLength(1);
    expect(page.data.txs[0]?.token).toEqual({ symbol: 'JUN', decimals: 18 });
    expect(page.data.nextCursor).not.toBeNull();
  });
});

describe('Iter43 history shape bounds', () => {
  const opts = {
    address: ADDRESS.toLowerCase(),
    contract: JUN_CONTRACT.toLowerCase(),
    explorerBase: 'https://bscscan.com',
    chain: 'bsc' as const,
    networkId: 'eip155:56',
  };

  it('refuses Infinity-producing and fractional decimals', () => {
    const long = parseAssetTransfers(
      { result: { transfers: [tokenRow({ decimal: '9'.repeat(400) })] } },
      opts,
    );
    expect(long?.[0]?.tx.token).toBeUndefined();
    const fractional = parseAssetTransfers(
      { result: { transfers: [tokenRow({ decimal: 18.5 })] } },
      opts,
    );
    expect(fractional?.[0]?.tx.token).toBeUndefined();
    const good = parseAssetTransfers(
      { result: { transfers: [tokenRow()] } },
      opts,
    );
    expect(good?.[0]?.tx.token).toEqual({ symbol: 'JUN', decimals: 18 });
  });

  it('refuses an oversized page', () => {
    expect(
      parseAssetTransfers(
        { result: { transfers: Array.from({ length: 10001 }, () => tokenRow()) } },
        opts,
      ),
    ).toBeNull();
  });
});

describe('page cursor raw-size cap (Iter50)', () => {
  it('refuses an oversized cursor without parsing it', () => {
    expect(decodeNodeRealPageCursor('x'.repeat(9_000))).toBeNull();
    const ok = encodeNodeRealPageCursor('a', 'b');
    expect(ok).not.toBeNull();
    expect(decodeNodeRealPageCursor(ok as string)).toEqual({
      inKey: 'a',
      outKey: 'b',
    });
  });
});
