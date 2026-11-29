import { afterEach, describe, expect, it, vi } from 'vitest';
import type { PublicClient } from 'viem';
import { createEthAdapter } from './eth';

const ADDRESS = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';
const OTHER = '0x000000000000000000000000000000000000dEaD';

function mockClient(overrides: Record<string, unknown> = {}): PublicClient {
  return {
    getChainId: vi.fn(async () => 1),
    getBalance: vi.fn(async () => 1000000000000000000n),
    getGasPrice: vi.fn(async () => 20000000000n),
    getTransactionCount: vi.fn(async () => 7),
    ...overrides,
  } as unknown as PublicClient;
}

function mockFetchJson(result: unknown, status = '1', message = 'OK'): void {
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ status, message, result }),
    })),
  );
}

type RawResponse = { ok: boolean; status: number; body: unknown };

/** Raw HTTP responses (ok/status), for retry tests where fetch must fail. */
function mockFetchRawSequence(responses: RawResponse[]): ReturnType<typeof vi.fn> {
  const queue = [...responses];
  const fetchMock = vi.fn(async () => {
    const next = queue.shift();
    if (!next) throw new Error('fetch queue exhausted');
    return { ok: next.ok, status: next.status, json: async () => next.body };
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const okBlockscout = (result: unknown): RawResponse => ({
  ok: true,
  status: 200,
  body: { status: '1', message: 'OK', result },
});
const http503 = (): RawResponse => ({ ok: false, status: 503, body: {} });
const http404 = (): RawResponse => ({ ok: false, status: 404, body: {} });

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('eth adapter — balance', () => {
  it('returns the exact wei string with decimals 18', async () => {
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('1000000000000000000');
      expect(result.data.decimals).toBe(18);
      expect(result.data.networkId).toBe('eip155:1');
    }
  });

  it('reports an exact zero, not an error', async () => {
    const adapter = createEthAdapter({
      client: mockClient({ getBalance: vi.fn(async () => 0n) }),
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });

  it('rejects an invalid address', async () => {
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getBalance('not-an-address');
    expect(result.status).toBe('error');
  });

  it('fails closed when the RPC reports another chain', async () => {
    const adapter = createEthAdapter({
      client: mockClient({ getChainId: vi.fn(async () => 11155111) }),
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toMatch(/identity/i);
  });

  it('returns an error result (never throws) when the RPC throws', async () => {
    const adapter = createEthAdapter({
      client: mockClient({
        getBalance: vi.fn(async () => { throw new Error('rpc down'); }),
      }),
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toMatch(/rpc down/);
  });
});

describe('eth adapter — history', () => {
  it('maps in/out/self and a failed status', async () => {
    mockFetchJson([
      {
        hash: '0xout',
        from: ADDRESS,
        to: OTHER,
        value: '1000',
        timeStamp: '1700000000',
        txreceipt_status: '1',
        isError: '0',
      },
      {
        hash: '0xin',
        from: OTHER,
        to: ADDRESS,
        value: '2000',
        timeStamp: '1700000001',
        txreceipt_status: '1',
        isError: '0',
      },
      {
        hash: '0xself',
        from: ADDRESS,
        to: ADDRESS,
        value: '0',
        timeStamp: '1700000002',
        txreceipt_status: '0',
        isError: '1',
      },
    ]);
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(3);
      expect(result.data[0]?.direction).toBe('out');
      expect(result.data[0]?.counterparty).toBe(OTHER);
      expect(result.data[1]?.direction).toBe('in');
      expect(result.data[1]?.amountBaseUnits).toBe('2000');
      expect(result.data[1]?.timestamp).toBe(1700000001000);
      expect(result.data[2]?.direction).toBe('self');
      expect(result.data[2]?.counterparty).toBeNull();
      expect(result.data[2]?.status).toBe('failed');
      expect(result.data[0]?.explorerUrl).toBe('https://eth.blockscout.com/tx/0xout');
    }
  });

  it('returns an empty list when Blockscout finds nothing', async () => {
    mockFetchJson([], '0', 'No transactions found');
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result).toEqual(
      expect.objectContaining({ status: 'ok', data: [] }),
    );
  });
});

describe('eth adapter — history retry (item 2)', () => {
  // Only the Blockscout history read is retried. The viem client calls
  // (balance, nonce, fee) keep viem's own retry policy and are untouched.
  const ONE_TX = [
    {
      hash: '0xout',
      from: ADDRESS,
      to: OTHER,
      value: '1000',
      timeStamp: '1700000000',
      txreceipt_status: '1',
      isError: '0',
    },
  ];

  it('retries a transient 503 and then succeeds', async () => {
    const fetchMock = mockFetchRawSequence([
      http503(),
      http503(),
      okBlockscout(ONE_TX),
    ]);
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]?.hash).toBe('0xout');
    }
    // 3 attempts: the two 503s were retried, not lost.
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it('does not retry a terminal 404', async () => {
    const fetchMock = mockFetchRawSequence([http404()]);
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});

describe('eth adapter — fee, nonce, broadcast', () => {
  it('estimates a native-transfer fee as gasPrice * 21000', async () => {
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.estimateFee();
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.feeBaseUnits).toBe((20000000000n * 21000n).toString());
      expect(result.data.unit).toBe('wei');
    }
  });

  it('returns the nonce as tx inputs', async () => {
    const adapter = createEthAdapter({ client: mockClient() });
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data).toEqual({ kind: 'nonce', nonce: 7 });
  });

  it('broadcasts the signed raw transaction (send-fix Lane D)', async () => {
    const sendRawTransaction = vi.fn(async () => '0xabc' as `0x${string}`);
    const adapter = createEthAdapter({
      client: mockClient({ sendRawTransaction }),
    });
    const result = await adapter.broadcast('0x02f801');
    expect(result).toEqual({
      txHash: '0xabc',
      explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
    });
    expect(sendRawTransaction).toHaveBeenCalledWith({
      serializedTransaction: '0x02f801',
    });
  });
});
