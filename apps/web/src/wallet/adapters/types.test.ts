import { afterEach, describe, expect, it, vi } from 'vitest';
import { BawaError, WalletErrorCodes } from '../errors';
import {
  assertNetworkId,
  assertTonWalletVersion,
  BROADCAST_DISABLED_MESSAGE,
  DEFAULT_TON_WALLET_VERSION,
  fetchJson,
  httpFetchTransport,
  TON_WALLET_VERSIONS,
  tryEndpoints,
  type AdapterResult,
  type AdapterBalance,
  type ChainAdapter,
  type TonWalletVersion,
  type TxInput,
} from './types';
import { registerAdapter, getAdapter, registeredChains } from './index';

const okBalance = (valueBaseUnits: string): AdapterResult<AdapterBalance> => ({
  status: 'ok',
  data: {
    chain: 'eth',
    address: '0x0000000000000000000000000000000000000000',
    networkId: 'eip155:1',
    valueBaseUnits,
    decimals: 18,
    source: 'test',
    fetchedAt: 0,
  },
  source: 'test',
  fetchedAt: 0,
});

function stubAdapter(
  balance: AdapterResult<AdapterBalance> = okBalance('42'),
): ChainAdapter {
  return {
    chain: 'eth',
    networkId: 'eip155:1',
    getBalance: async () => balance,
    getHistory: async () => ({ status: 'ok', data: [], source: 'test', fetchedAt: 0 }),
    estimateFee: async () => ({
      status: 'ok',
      data: {
        chain: 'eth',
        networkId: 'eip155:1',
        feeBaseUnits: '21000',
        unit: 'wei',
        note: 'stub',
        source: 'test',
        fetchedAt: 0,
      },
      source: 'test',
      fetchedAt: 0,
    }),
    getTxInputs: async () => ({
      status: 'ok',
      data: { kind: 'nonce', nonce: 0 },
      source: 'test',
      fetchedAt: 0,
    }),
    broadcast: async () => {
      throw new Error(BROADCAST_DISABLED_MESSAGE);
    },
  };
}

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('fetchJson', () => {
  it('returns parsed JSON on 2xx', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: true, status: 200, json: async () => ({ a: 1 }) })),
    );
    await expect(fetchJson('https://example.invalid/x')).resolves.toEqual({ a: 1 });
  });

  it('throws HTTP <status> on non-2xx', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: false, status: 503, json: async () => ({}) })),
    );
    await expect(fetchJson('https://example.invalid/x')).rejects.toThrow('HTTP 503');
  });

  it('throws Invalid response on bad JSON', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        json: async () => {
          throw new Error('not json');
        },
      })),
    );
    await expect(fetchJson('https://example.invalid/x')).rejects.toThrow(
      'Invalid response',
    );
  });

  it('times out and calls fetch exactly once (no retry)', async () => {
    const fetchMock = vi.fn(
      (_url: string, init?: RequestInit) =>
        new Promise<Response>((_resolve, reject) => {
          init?.signal?.addEventListener('abort', () =>
            reject(new DOMException('aborted', 'AbortError')),
          );
        }),
    );
    vi.stubGlobal('fetch', fetchMock);
    await expect(fetchJson('https://example.invalid/x', undefined, 5)).rejects.toThrow(
      'Network error: request timed out',
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  // Iteration 36: the deadline covers the body read. Headers
  // land, the body stalls, the abort fires at timeoutMs —
  // named a timeout, and the coalescing entry is released so
  // the next same-URL GET is a fresh request, not the dead
  // promise held for the session.
  it('times out a stalled body and releases the coalescing entry', async () => {
    let calls = 0;
    const fetchMock = vi.fn((_url: string, init?: RequestInit) => {
      calls += 1;
      if (calls > 1) {
        return Promise.resolve({
          ok: true,
          status: 200,
          json: async () => ({ a: 2 }),
        } as unknown as Response);
      }
      return Promise.resolve({
        ok: true,
        status: 200,
        json: () =>
          new Promise((_resolve, reject) => {
            init?.signal?.addEventListener('abort', () =>
              reject(new DOMException('aborted', 'AbortError')),
            );
          }),
      } as unknown as Response);
    });
    vi.stubGlobal('fetch', fetchMock);
    await expect(
      fetchJson('https://example.invalid/stall', undefined, 5),
    ).rejects.toThrow('Network error: request timed out');
    await expect(
      fetchJson('https://example.invalid/stall', undefined, 5),
    ).resolves.toEqual({ a: 2 });
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('throws Network error on a rejected fetch', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new Error('boom'); }));
    await expect(fetchJson('https://example.invalid/x')).rejects.toThrow(
      'Network error: boom',
    );
  });
});

describe('assertNetworkId', () => {
  it('passes on a match', () => {
    expect(() => assertNetworkId('eip155:1', 'eip155:1', 'test')).not.toThrow();
  });

  it('throws naming expected vs actual on mismatch', () => {
    expect(() => assertNetworkId('eip155:11155111', 'eip155:1', 'test')).toThrow(
      /expected eip155:1, got eip155:11155111/,
    );
  });
});

describe('broadcast disabled', () => {
  it('throws the disabled message and never sends', async () => {
    await expect(stubAdapter().broadcast({})).rejects.toThrow(
      BROADCAST_DISABLED_MESSAGE,
    );
  });
});


describe('httpFetchTransport', () => {
  it('returns parsed JSON and forwards the init through to fetch', async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ a: 1 }),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const init = { method: 'POST', body: '{}' };
    await expect(
      httpFetchTransport.request('https://example.invalid/x', init),
    ).resolves.toEqual({ a: 1 });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    // fetchJson forwards the init fields and adds its own abort signal.
    expect(fetchMock).toHaveBeenCalledWith(
      'https://example.invalid/x',
      expect.objectContaining({
        method: 'POST',
        body: '{}',
        signal: expect.any(AbortSignal),
      }),
    );
  });

  it('throws HTTP <status> on non-2xx, exactly once (no retry)', async () => {
    const fetchMock = vi.fn(async () => ({
      ok: false,
      status: 503,
      json: async () => ({}),
    }));
    vi.stubGlobal('fetch', fetchMock);
    await expect(
      httpFetchTransport.request('https://example.invalid/x'),
    ).rejects.toThrow('HTTP 503');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});

describe('TON wallet versions (item 4)', () => {
  it('defaults to v4r2 and lists exactly the three supported versions', () => {
    expect(DEFAULT_TON_WALLET_VERSION).toBe('v4r2');
    expect([...TON_WALLET_VERSIONS]).toEqual(['v3r2', 'v4r2', 'v5r1']);
  });

  it('accepts each supported version', () => {
    for (const version of TON_WALLET_VERSIONS) {
      expect(assertTonWalletVersion(version)).toBe(version);
    }
  });

  it('rejects an unknown version as a validation error (code 3002)', () => {
    let thrown: unknown;
    try {
      assertTonWalletVersion('v9' as unknown as TonWalletVersion);
    } catch (error: unknown) {
      thrown = error;
    }
    expect(thrown).toBeInstanceOf(BawaError);
    expect((thrown as BawaError).code).toBe(WalletErrorCodes.INVALID_INPUT);
  });

  it('a seqno TxInput carries the wallet version (item 4)', () => {
    const input: TxInput = { kind: 'seqno', seqno: 0, walletVersion: 'v4r2' };
    expect(input).toEqual({ kind: 'seqno', seqno: 0, walletVersion: 'v4r2' });
  });
});

describe('adapter registry', () => {
  it('register/get/registeredChains round-trip', () => {
    registerAdapter(stubAdapter());
    expect(getAdapter('eth')).toBeDefined();
    expect(getAdapter('eth')?.networkId).toBe('eip155:1');
    expect(registeredChains()).toContain('eth');
    expect(getAdapter('btc')).toBeUndefined();
  });
});

describe('tryEndpoints — RPC failover (UI/UX fixes, item 19)', () => {
  it('returns the first endpoint that succeeds', async () => {
    const attempt = vi.fn(async (endpoint: string) => {
      if (endpoint === 'https://a.invalid') throw new Error('a down');
      return `ok:${endpoint}`;
    });
    const result = await tryEndpoints(
      ['https://a.invalid', 'https://b.invalid'],
      attempt,
    );
    expect(result).toEqual({ result: 'ok:https://b.invalid', endpoint: 'https://b.invalid' });
    expect(attempt).toHaveBeenCalledTimes(2);
  });

  it('returns the first endpoint without trying the rest', async () => {
    const attempt = vi.fn(async (endpoint: string) => `ok:${endpoint}`);
    const result = await tryEndpoints(
      ['https://a.invalid', 'https://b.invalid'],
      attempt,
    );
    expect(result.endpoint).toBe('https://a.invalid');
    expect(attempt).toHaveBeenCalledTimes(1);
  });

  it('throws the last error when every endpoint fails', async () => {
    const attempt = vi.fn(async (endpoint: string) => {
      throw new Error(`down: ${endpoint}`);
    });
    await expect(
      tryEndpoints(['https://a.invalid', 'https://b.invalid'], attempt),
    ).rejects.toThrow('down: https://b.invalid');
    expect(attempt).toHaveBeenCalledTimes(2);
  });

  it('carries every endpoint error on the surfaced last error (R20)', async () => {
    const attempt = vi.fn(async (endpoint: string) => {
      throw new Error(`down: ${endpoint}`);
    });
    const error = await tryEndpoints(
      ['https://a.invalid', 'https://b.invalid'],
      attempt,
    ).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(Error);
    const carried = (error as { endpointErrors?: unknown[] }).endpointErrors;
    expect(carried).toHaveLength(2);
    expect((carried?.[0] as Error).message).toBe('down: https://a.invalid');
    expect((carried?.[1] as Error).message).toBe('down: https://b.invalid');
  });

  it('throws on an empty endpoint list', async () => {
    await expect(tryEndpoints([], async () => 'x')).rejects.toThrow(
      /no .*endpoint/i,
    );
  });
});

describe('fetchJson body cap (Iter50)', () => {
  it('rejects an oversized body as an invalid response', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(JSON.stringify({ blob: 'x'.repeat(10_100_000) }), {
          status: 200,
        }),
      ),
    );
    await expect(
      fetchJson('https://example.invalid/huge'),
    ).rejects.toThrow('Invalid response: expected JSON');
  });
});
