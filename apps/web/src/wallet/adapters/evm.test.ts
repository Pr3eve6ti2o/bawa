import { afterEach, describe, expect, it, vi } from 'vitest';
import type { PublicClient } from 'viem';
import {
  clearPinnedEndpoint,
  createEvmAdapter,
  isHistoryNotConnectedReason,
  parseBlockscoutV2TokenTransfers,
  parseBlockscoutV2TxList,
  type EvmAdapterConfig,
} from './evm';
import {
  ANKR_KEY_REJECTED_REASON,
  ANKR_NOT_CONFIGURED_REASON,
  ANKR_RATE_LIMIT_REASON,
} from './ankr';
import {
  NODEREAL_KEY_REJECTED_REASON,
  NODEREAL_NOT_CONFIGURED_REASON,
  NODEREAL_RATE_LIMIT_REASON,
} from './nodereal';

const ADDRESS = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';

const BSC: EvmAdapterConfig = {
  chain: 'bsc',
  networkId: 'eip155:56',
  rpcUrl: 'https://bsc-rpc.publicnode.com',
  evmChainId: 56,
  chainName: 'BNB Smart Chain',
  nativeSymbol: 'BNB',
  source: 'publicnode',
  historyExplorerBase: 'https://bscscan.com',
};

function mockClient(overrides: Record<string, unknown> = {}): PublicClient {
  return {
    getChainId: vi.fn(async () => 56),
    getBalance: vi.fn(async () => 2000000000000000000n),
    getGasPrice: vi.fn(async () => 3000000000n),
    getTransactionCount: vi.fn(async () => 4),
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

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('evm adapter — balance', () => {
  it('returns the exact base-unit string with the chain network id', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2000000000000000000');
      expect(result.data.decimals).toBe(18);
      expect(result.data.networkId).toBe('eip155:56');
      expect(result.data.chain).toBe('bsc');
    }
  });

  it('reports an exact zero, not an error', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ getBalance: vi.fn(async () => 0n) }),
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });

  it('rejects an invalid address', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.getBalance('not-an-address');
    expect(result).toEqual({ status: 'error', reason: 'Invalid BSC address' });
  });

  it('errors when the RPC reports the wrong chain id', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ getChainId: vi.fn(async () => 1) }),
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('expected chain 56');
      expect(result.reason).toContain('got 1');
    }
  });

  it('reads the balance from the explorer first when balanceExplorerBase is set (Velas, Batch 1)', async () => {
    // Velas RPCs hang/error on state reads; the explorer balance
    // API answers. RPC getBalance throwing must not matter.
    mockFetchJson('123456789');
    const adapter = createEvmAdapter(
      {
        chain: 'velas',
        networkId: 'eip155:106',
        rpcUrl: 'https://evmexplorer.velas.com/rpc',
        evmChainId: 106,
        chainName: 'Velas',
        nativeSymbol: 'VLX',
        source: 'evmexplorer.velas.com',
        balanceExplorerBase: 'https://evmexplorer.velas.com',
      },
      {
        client: mockClient({
          getChainId: vi.fn(async () => 106),
          getBalance: vi.fn(async () => { throw new Error('rpc dead'); }),
        }),
      },
    );
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('123456789');
      expect(result.data.source).toBe('evmexplorer.velas.com');
    }
  });

  it('falls back to the RPC sweep when the explorer balance read fails (Batch 1)', async () => {
    mockFetchJson('0', '0', 'NOTOK');
    const adapter = createEvmAdapter(
      {
        chain: 'velas',
        networkId: 'eip155:106',
        rpcUrl: 'https://evmexplorer.velas.com/rpc',
        evmChainId: 106,
        chainName: 'Velas',
        nativeSymbol: 'VLX',
        source: 'evmexplorer.velas.com',
        balanceExplorerBase: 'https://evmexplorer.velas.com',
      },
      { client: mockClient({ getChainId: vi.fn(async () => 106) }) },
    );
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2000000000000000000');
    }
  });

  it('errors when the RPC throws', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ getBalance: vi.fn(async () => { throw new Error('boom'); }) }),
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result).toEqual({ status: 'error', reason: 'boom' });
  });
});

describe('isHistoryNotConnectedReason (devnet extension, 2026-12-08)', () => {
  it('recognises the keyless "not connected" reason', () => {
    expect(
      isHistoryNotConnectedReason(
        'History is not connected for BNB Smart Chain yet — no keyless indexer covers this chain, so only the balance shows here.',
      ),
    ).toBe(true);
  });

  it('recognises the keyed BSC / Base setup reasons', () => {
    expect(isHistoryNotConnectedReason(NODEREAL_NOT_CONFIGURED_REASON)).toBe(true);
    expect(isHistoryNotConnectedReason(ANKR_NOT_CONFIGURED_REASON)).toBe(true);
  });

  it('rejects real failures and missing reasons', () => {
    expect(isHistoryNotConnectedReason(undefined)).toBe(false);
    expect(isHistoryNotConnectedReason('no-adapter')).toBe(false);
    expect(
      isHistoryNotConnectedReason(
        'History could not be loaded for BNB Smart Chain right now — its indexer did not answer, so only the balance shows here.',
      ),
    ).toBe(false);
  });
});

describe('evm adapter — Ronin ronin: prefix (Lane 80-APP, 2026-11-24)', () => {
  const RONIN: EvmAdapterConfig = {
    chain: 'ronin',
    networkId: 'eip155:2020',
    rpcUrl: 'https://api.roninchain.com/rpc',
    evmChainId: 2020,
    chainName: 'Ronin',
    nativeSymbol: 'RON',
    source: 'roninchain',
  };
  // The real Ronin form: the prefix REPLACES the 0x (not prepended).
  const RONIN_ADDRESS = 'ronin:A3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';

  it('loads a balance for a ronin: address (the prefix is stripped before the RPC call)', async () => {
    const adapter = createEvmAdapter(RONIN, {
      client: mockClient({ getChainId: vi.fn(async () => 2020) }),
    });
    const result = await adapter.getBalance(RONIN_ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2000000000000000000');
      expect(result.data.chain).toBe('ronin');
      expect(result.data.networkId).toBe('eip155:2020');
    }
  });

  it('loads a balance for the ronin:0x spelling too', async () => {
    const adapter = createEvmAdapter(RONIN, {
      client: mockClient({ getChainId: vi.fn(async () => 2020) }),
    });
    const result = await adapter.getBalance('ronin:0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7');
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2000000000000000000');
    }
  });

  it('loads a balance for the bare 0x form too', async () => {
    const adapter = createEvmAdapter(RONIN, {
      client: mockClient({ getChainId: vi.fn(async () => 2020) }),
    });
    const result = await adapter.getBalance('0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7');
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2000000000000000000');
    }
  });

  it('reads tx inputs for a ronin: address', async () => {
    const adapter = createEvmAdapter(RONIN, {
      client: mockClient({ getChainId: vi.fn(async () => 2020) }),
    });
    const result = await adapter.getTxInputs(RONIN_ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toEqual({ kind: 'nonce', nonce: 4 });
    }
  });
});

describe('evm adapter — fee and tx inputs', () => {
  it('estimates a native-transfer fee at 21000 gas', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.estimateFee();
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.feeBaseUnits).toBe((3000000000n * 21000n).toString());
      expect(result.data.unit).toBe('wei');
    }
  });

  it('errors when the gas price is zero, never quoting a 0 fee', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ getGasPrice: vi.fn(async () => 0n) }),
    });
    const result = await adapter.estimateFee();
    expect(result.status).toBe('error');
  });

  it('returns the nonce for tx inputs', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result).toMatchObject({ status: 'ok', data: { kind: 'nonce', nonce: 4 } });
  });

  it('reads the nonce at the pending block tag (A-4)', async () => {
    const client = mockClient();
    const adapter = createEvmAdapter(BSC, { client });
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('ok');
    expect(client.getTransactionCount).toHaveBeenCalledWith(
      expect.objectContaining({ blockTag: 'pending' }),
    );
  });
});

describe('evm adapter — history', () => {
  it('reports history unavailable when no history endpoint is configured', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
  });

  it('reads Blockscout history when a history endpoint is configured', async () => {
    mockFetchJson([
      {
        hash: '0xabc',
        from: ADDRESS,
        to: '0x000000000000000000000000000000000000dEaD',
        value: '1000',
        timeStamp: '1700000000',
        txreceipt_status: '1',
        isError: '0',
      },
    ]);
    const adapter = createEvmAdapter(
      { ...BSC, historyBaseUrl: 'https://eth.blockscout.com/api', historyExplorerBase: 'https://eth.blockscout.com' },
      { client: mockClient() },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: '0xabc',
        direction: 'out',
        amountBaseUnits: '1000',
        explorerUrl: 'https://eth.blockscout.com/tx/0xabc',
      });
    }
  });

  it.each([
    ['missing hash', { from: ADDRESS, to: '0x000000000000000000000000000000000000dEaD', value: '500', timeStamp: '1700000001', txreceipt_status: '1', isError: '0' }],
    ['missing from', { hash: '0xdef', to: '0x000000000000000000000000000000000000dEaD', value: '500', timeStamp: '1700000001', txreceipt_status: '1', isError: '0' }],
    ['missing value', { hash: '0xdef', from: ADDRESS, to: '0x000000000000000000000000000000000000dEaD', timeStamp: '1700000001', txreceipt_status: '1', isError: '0' }],
    ['non-numeric value', { hash: '0xdef', from: ADDRESS, to: '0x000000000000000000000000000000000000dEaD', value: 'abc', timeStamp: '1700000001', txreceipt_status: '1', isError: '0' }],
  ])('fails the whole page on a v1 entry with %s (1A-F40)', async (_label, bad) => {
    mockFetchJson([
      { hash: '0xabc', from: ADDRESS, to: '0x000000000000000000000000000000000000dEaD', value: '1000', timeStamp: '1700000000', txreceipt_status: '1', isError: '0' },
      bad,
    ]);
    const adapter = createEvmAdapter(
      { ...BSC, historyBaseUrl: 'https://eth.blockscout.com/api', historyExplorerBase: 'https://eth.blockscout.com' },
      { client: mockClient() },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toContain('malformed');
  });

  it('fails the whole page on a non-record v1 entry (1A-F40)', async () => {
    mockFetchJson(['junk']);
    const adapter = createEvmAdapter(
      { ...BSC, historyBaseUrl: 'https://eth.blockscout.com/api', historyExplorerBase: 'https://eth.blockscout.com' },
      { client: mockClient() },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toContain('malformed');
  });
  // dead RPC must not hide history the indexer can still serve.
  it('reads history even when the RPC health check fails', async () => {
    mockFetchJson([
      {
        hash: '0xabc',
        from: ADDRESS,
        to: '0x000000000000000000000000000000000000dEaD',
        value: '1000',
        timeStamp: '1700000000',
        txreceipt_status: '1',
        isError: '0',
      },
    ]);
    const adapter = createEvmAdapter(
      { ...BSC, historyBaseUrl: 'https://eth.blockscout.com/api', historyExplorerBase: 'https://eth.blockscout.com' },
      {
        client: mockClient({
          getChainId: vi.fn(async () => {
            throw new Error('rpc down');
          }),
        }),
      },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
  });

  it('reads Linea history through Etherscan V2, joining params with & after ?chainid=', async () => {
    // Fix-All Lane A: the Linea base URL carries ?chainid=59144, so the
    // txlist params must join with '&' — a second '?' would make the
    // whole query one opaque parameter. The live keyless response
    // carries message "OK-Missing/Invalid API Key, rate limit of
    // 1/5sec applied" with status '1' and real transactions.
    const fetchMock = vi.fn(async (_url: string) => ({
      ok: true,
      status: 200,
      json: async () => ({
        status: '1',
        message: 'OK-Missing/Invalid API Key, rate limit of 1/5sec applied',
        result: [
          {
            hash: '0x75dfb5f5c555ec25c87e3c7d0ff5401ec84fd7129ac8cfcb1935692435e97c9c',
            from: '0x8915e470d0dd8a7830d96d6710cd2f4262dd7c40',
            to: '0xd8da6bf26964af9d7eed9e03e53415d37aa96045',
            value: '20000000000000',
            timeStamp: '1782299939',
            txreceipt_status: '1',
            isError: '0',
          },
        ],
      }),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(
      {
        chain: 'linea',
        networkId: 'eip155:59144',
        rpcUrl: 'https://linea-rpc.publicnode.com',
        evmChainId: 59144,
        chainName: 'Linea',
        nativeSymbol: 'ETH',
        source: 'publicnode',
        historyBaseUrl: 'https://api.etherscan.io/v2/api?chainid=59144',
        historyExplorerBase: 'https://lineascan.build',
      },
      { client: mockClient({ getChainId: vi.fn(async () => 59144) }) },
    );
    const result = await adapter.getHistory(
      '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045',
    );
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('etherscan-v2');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: '0x75dfb5f5c555ec25c87e3c7d0ff5401ec84fd7129ac8cfcb1935692435e97c9c',
        direction: 'in',
        amountBaseUnits: '20000000000000',
        explorerUrl:
          'https://lineascan.build/tx/0x75dfb5f5c555ec25c87e3c7d0ff5401ec84fd7129ac8cfcb1935692435e97c9c',
      });
    }
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const url = String(fetchMock.mock.calls[0]?.[0] ?? '');
    expect(url).toBe(
      'https://api.etherscan.io/v2/api?chainid=59144&module=account&action=txlist&address=0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045&page=1&offset=20&sort=desc',
    );

  });

  it('retries an Etherscan V2 keyless-quota NOTOK once after the 5 s window', async () => {
    // Merge lane (2026-11-24): the keyless tier is 1 request per 5 s
    // per IP and answers NOTOK "Missing/Invalid API Key" inside the
    // window. The app fires the refresh twice in quick succession, so
    // the second call is quota-hit; the adapter retries it once after
    // 6 s instead of returning the error. A second NOTOK is returned
    // as the error (covered by the status-'0' path, not retried).
    vi.useFakeTimers();
    try {
      const okBody = {
        status: '1',
        message: 'OK-Missing/Invalid API Key, rate limit of 1/5sec applied',
        result: [
          {
            hash: '0x75dfb5f5c555ec25c87e3c7d0ff5401ec84fd7129ac8cfcb1935692435e97c9c',
            from: '0x8915e470d0dd8a7830d96d6710cd2f4262dd7c40',
            to: '0xd8da6bf26964af9d7eed9e03e53415d37aa96045',
            value: '20000000000000',
            timeStamp: '1782299939',
            txreceipt_status: '1',
            isError: '0',
          },
        ],
      };
      // The mock returns Promise<unknown>: the two stubbed bodies carry
      // `result` as a string (NOTOK) and as an array (ok), which do not
      // unify into one mock type.
      const fetchMock = vi
        .fn(async (): Promise<unknown> => ({
          ok: true,
          status: 200,
          json: async () => ({
            status: '0',
            message: 'NOTOK',
            result: 'Missing/Invalid API Key',
          }),
        }))
        .mockResolvedValueOnce({
          ok: true,
          status: 200,
          json: async () => ({
            status: '0',
            message: 'NOTOK',
            result: 'Missing/Invalid API Key',
          }),
        })
        .mockResolvedValueOnce({
          ok: true,
          status: 200,
          json: async () => okBody,
        });
      vi.stubGlobal('fetch', fetchMock);
      const adapter = createEvmAdapter(
        {
          chain: 'linea',
          networkId: 'eip155:59144',
          rpcUrl: 'https://linea-rpc.publicnode.com',
          evmChainId: 59144,
          chainName: 'Linea',
          nativeSymbol: 'ETH',
          source: 'publicnode',
          historyBaseUrl: 'https://api.etherscan.io/v2/api?chainid=59144',
          historyExplorerBase: 'https://lineascan.build',
        },
        { client: mockClient({ getChainId: vi.fn(async () => 59144) }) },
      );
      const pending = adapter.getHistory(
        '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045',
      );
      await vi.advanceTimersByTimeAsync(6000);
      const result = await pending;
      expect(fetchMock).toHaveBeenCalledTimes(2);
      expect(result.status).toBe('ok');
      if (result.status === 'ok') {
        expect(result.data).toHaveLength(1);
        expect(result.data[0]?.hash).toBe(
          '0x75dfb5f5c555ec25c87e3c7d0ff5401ec84fd7129ac8cfcb1935692435e97c9c',
        );
      }
    } finally {
      vi.useRealTimers();
    }
  });
});

describe('evm adapter — token history', () => {
  const USDC = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';

  it('reads tokentx transfers with the token on each row', async () => {
    // Watch-only display programme: the asset-detail token route
    // shows real USDC history instead of "No history for this token
    // yet". The tokentx entry carries the token, and the amount is in
    // the token's smallest units — so the row carries the token with
    // it for formatting.
    const fetchMock = vi.fn(async (_url: string) => ({
      ok: true,
      status: 200,
      json: async () => ({
        status: '1',
        message: 'OK',
        result: [
          {
            hash: '0xtoken1',
            from: ADDRESS,
            to: '0x000000000000000000000000000000000000dEaD',
            value: '1136600000',
            timeStamp: '1700000000',
            contractAddress: USDC,
            tokenName: 'USD Coin',
            tokenSymbol: 'USDC',
            tokenDecimal: '6',
          },
        ],
      }),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(
      {
        chain: 'eth',
        networkId: 'eip155:1',
        rpcUrl: 'https://eth-rpc.publicnode.com',
        evmChainId: 1,
        chainName: 'Ethereum',
        nativeSymbol: 'ETH',
        source: 'publicnode',
        historyBaseUrl: 'https://eth.blockscout.com/api',
        historyExplorerBase: 'https://eth.blockscout.com',
      },
      { client: mockClient({ getChainId: vi.fn(async () => 1) }) },
    );
    const result = await adapter.getTokenHistory?.(USDC, ADDRESS, 5);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain('action=tokentx');
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain(`contractaddress=${USDC}`);
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: '0xtoken1',
        direction: 'out',
        amountBaseUnits: '1136600000',
        token: { symbol: 'USDC', decimals: 6 },
      });
    }
  });

  it('rejects an invalid contract address', async () => {
    const adapter = createEvmAdapter(
      { ...BSC, historyBaseUrl: 'https://eth.blockscout.com/api' },
      { client: mockClient() },
    );
    const result = await adapter.getTokenHistory?.('not-a-contract', ADDRESS);
    expect(result).toEqual({
      status: 'error',
      reason: 'Invalid token contract address',
    });
  });

  it('reports token history unavailable when no history endpoint is configured', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.getTokenHistory?.(USDC, ADDRESS);
    expect(result?.status).toBe('unavailable');
  });
});

describe('evm adapter — keyed history (Ankr Base + NodeReal BSC, payment-chain allowlist lane, 2026-12-04)', () => {
  const BASE: EvmAdapterConfig = {
    chain: 'base',
    networkId: 'eip155:8453',
    rpcUrl: 'https://base-rpc.publicnode.com',
    evmChainId: 8453,
    chainName: 'Base',
    nativeSymbol: 'ETH',
    source: 'publicnode',
    historyExplorerBase: 'https://base.blockscout.com',
  };
  const USDC_BASE = '0x833589fcd6edb6e08f4c7c32d4f71b54bd029029';

  function ankrNativeBody(): unknown {
    return {
      jsonrpc: '2.0',
      id: 1,
      result: {
        transactions: [
          {
            from: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
            hash: '0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
            status: '0x1',
            timestamp: '0x3b9aca00',
            to: ADDRESS,
            value: '0x61321',
          },
        ],
      },
    };
  }

  function ankrTokenBody(): unknown {
    return {
      jsonrpc: '2.0',
      id: 1,
      result: {
        transfers: [
          {
            blockHeight: 15112582,
            blockchain: 'base',
            contractAddress: USDC_BASE,
            fromAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
            timestamp: 1511258315,
            toAddress: ADDRESS,
            tokenDecimals: 6,
            tokenName: 'USD Coin',
            tokenSymbol: 'USDC',
            transactionHash:
              '0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
            value: '25000000',
            valueRawInteger: '25000000',
          },
        ],
      },
    };
  }

  it('reads Ankr native history for Base when the key is configured', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: true,
      status: 200,
      json: async () => ankrNativeBody(),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
      historyAnkrApiKey: 'tok123',
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain(
      'rpc.ankr.com/multichain/tok123',
    );
    const sent = JSON.parse(
      (fetchMock.mock.calls[0]?.[1] as { body: string }).body,
    ) as Record<string, unknown>;
    expect(sent).toMatchObject({ method: 'ankr_getTransactionsByAddress' });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('ankr');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '398113',
        status: 'confirmed',
      });
    }
  });

  it('reads Ankr token history for Base when the key is configured', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: true,
      status: 200,
      json: async () => ankrTokenBody(),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
      historyAnkrApiKey: 'tok123',
    });
    const result = await adapter.getTokenHistory?.(USDC_BASE, ADDRESS, 5);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const sent = JSON.parse(
      (fetchMock.mock.calls[0]?.[1] as { body: string }).body,
    ) as Record<string, unknown>;
    expect(sent).toMatchObject({ method: 'ankr_getTokenTransfers' });
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.source).toBe('ankr');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '25000000',
        token: { symbol: 'USDC', decimals: 6 },
        explorerUrl: expect.stringContaining('base.blockscout.com/tx/'),
      });
    }
  });

  it('reports Ankr history unavailable without the key, naming the setup', async () => {
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toBe(ANKR_NOT_CONFIGURED_REASON);
      expect(result.reason).toContain('Base history is not set up');
    }
    const tokenResult = await adapter.getTokenHistory?.(USDC_BASE, ADDRESS);
    expect(tokenResult?.status).toBe('unavailable');
  });

  it('reports NodeReal history unavailable for BSC without the key, naming the setup', async () => {
    const adapter = createEvmAdapter(BSC, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toBe(NODEREAL_NOT_CONFIGURED_REASON);
      expect(result.reason).toContain('BNB Smart Chain history is not set up');
    }
    const tokenResult = await adapter.getTokenHistory?.(USDC_BASE, ADDRESS);
    expect(tokenResult?.status).toBe('unavailable');
  });

  it('maps an Ankr 429 to the rate-limit reason with a single attempt', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: false,
      status: 429,
      json: async () => ({}),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
      historyAnkrApiKey: 'tok123',
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe(ANKR_RATE_LIMIT_REASON);
    }
  });

  it('maps an Ankr 401 to the key-rejected reason', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: false,
      status: 401,
      json: async () => ({}),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
      historyAnkrApiKey: 'tok123',
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe(ANKR_KEY_REJECTED_REASON);
    }
  });

  // NodeReal (BSC) — the EVM adapter routes BSC here, not to Ankr.
  const JUN_CONTRACT = '0x86d91691898c73757740450274ea8f8058b7ee6c';

  function noderealNativeBody(): unknown {
    return {
      jsonrpc: '2.0',
      id: 1,
      result: {
        transfers: [
          {
            hash: '0xcccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc',
            category: 'external',
            blockNum: '0x1b6ba0d',
            from: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
            to: ADDRESS,
            value: '0x2386f26fc10000',
            asset: 'BNB',
            blockTimeStamp: 1685718068,
            receiptsStatus: 1,
          },
        ],
      },
    };
  }

  function noderealTokenBody(): unknown {
    return {
      jsonrpc: '2.0',
      id: 1,
      result: {
        transfers: [
          {
            hash: '0xdddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd',
            category: '20',
            blockNum: '0x1b6ba0d',
            from: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
            to: ADDRESS,
            value:
              '0x0000000000000000000000000000000000000000000000056bc75e2d63100000',
            asset: 'JUN',
            contractAddress: JUN_CONTRACT,
            decimal: '18',
            blockTimeStamp: 1619948361,
            receiptsStatus: 1,
          },
        ],
      },
    };
  }

  it('reads NodeReal native history for BSC when the key is configured (two direction calls, merged)', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: true,
      status: 200,
      json: async () => noderealNativeBody(),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient(),
      historyNodeRealApiKey: 'nrkey123',
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain(
      'bsc-mainnet.nodereal.io/v1/nrkey123',
    );
    const sent = JSON.parse(
      (fetchMock.mock.calls[0]?.[1] as { body: string }).body,
    ) as Record<string, unknown>;
    expect(sent).toMatchObject({ method: 'nr_getAssetTransfers' });
    // params is an array with one object, singular category.
    expect(Array.isArray(sent.params)).toBe(true);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('nodereal');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '10000000000000000',
        status: 'confirmed',
      });
    }
  });

  it('reads NodeReal token history for BSC when the key is configured', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: true,
      status: 200,
      json: async () => noderealTokenBody(),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient(),
      historyNodeRealApiKey: 'nrkey123',
    });
    const result = await adapter.getTokenHistory?.(JUN_CONTRACT, ADDRESS, 5);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.source).toBe('nodereal');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '100000000000000000000',
        token: { symbol: 'JUN', decimals: 18 },
        explorerUrl: expect.stringContaining('bscscan.com/tx/'),
      });
    }
  });

  it('maps a NodeReal 429 to the rate-limit reason with a single attempt per direction', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: false,
      status: 429,
      json: async () => ({}),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient(),
      historyNodeRealApiKey: 'nrkey123',
    });
    const result = await adapter.getHistory(ADDRESS);
    // Two direction calls, one attempt each — no retry inside the adapter.
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe(NODEREAL_RATE_LIMIT_REASON);
    }
  });

  it('maps a NodeReal 401 to the key-rejected reason', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: unknown) => ({
      ok: false,
      status: 401,
      json: async () => ({}),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient(),
      historyNodeRealApiKey: 'nrkey123',
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe(NODEREAL_KEY_REJECTED_REASON);
    }
  });
});

describe('evm adapter — paged history (B2)', () => {
  const BASE: EvmAdapterConfig = {
    chain: 'base',
    networkId: 'eip155:8453',
    rpcUrl: 'https://base-rpc.publicnode.com',
    evmChainId: 8453,
    chainName: 'Base',
    nativeSymbol: 'ETH',
    source: 'publicnode',
    historyExplorerBase: 'https://base.blockscout.com',
  };
  const USDC_BASE = '0x833589fcd6edb6e08f4c7c32d4f71b54bd029029';

  it('exposes getHistoryPage for keyed Base and walks Ankr pages', async () => {
    const fetchMock = vi.fn(async (_url: string, init?: { body: string }) => {
      const sent = JSON.parse(String(init?.body ?? '{}')) as {
        params: { pageToken?: string };
      };
      const firstPage = sent.params.pageToken === undefined;
      return {
        ok: true,
        status: 200,
        json: async () => ({
          jsonrpc: '2.0',
          id: 1,
          result: {
            transactions: [
              {
                from: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
                hash: firstPage
                  ? '0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
                  : '0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
                status: '0x1',
                timestamp: '0x3b9aca00',
                to: ADDRESS,
                value: '0x61321',
              },
            ],
            ...(firstPage ? { nextPageToken: 'tok-2' } : {}),
          },
        }),
      };
    });
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
      historyAnkrApiKey: 'tok123',
    });
    expect(adapter.getHistoryPage).toBeDefined();
    const first = await adapter.getHistoryPage?.(ADDRESS, 50);
    expect(first?.status).toBe('ok');
    if (first?.status !== 'ok') return;
    expect(first.data.txs).toHaveLength(1);
    expect(first.data.nextCursor).toBe('tok-2');
    const second = await adapter.getHistoryPage?.(
      ADDRESS,
      50,
      first.data.nextCursor as string,
    );
    expect(second?.status).toBe('ok');
    if (second?.status !== 'ok') return;
    expect(second.data.txs).toHaveLength(1);
    expect(second.data.nextCursor).toBeNull();
    const sentSecond = JSON.parse(
      (fetchMock.mock.calls[1]?.[1] as { body: string }).body,
    ) as { params: { pageToken?: string } };
    expect(sentSecond.params.pageToken).toBe('tok-2');
  });

  it('exposes getTokenHistoryPage for keyed Base (Ankr token transfers)', async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        jsonrpc: '2.0',
        id: 1,
        result: {
          transfers: [
            {
              blockHeight: 15112582,
              blockchain: 'base',
              contractAddress: USDC_BASE,
              fromAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
              timestamp: 1511258315,
              toAddress: ADDRESS,
              tokenDecimals: 6,
              tokenName: 'USD Coin',
              tokenSymbol: 'USDC',
              transactionHash:
                '0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
              value: '25000000',
              valueRawInteger: '25000000',
            },
          ],
          nextPageToken: 'tok-3',
        },
      }),
    }));
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
      historyAnkrApiKey: 'tok123',
    });
    const page = await adapter.getTokenHistoryPage?.(USDC_BASE, ADDRESS, 50);
    expect(page?.status).toBe('ok');
    if (page?.status !== 'ok') return;
    expect(page.data.txs).toHaveLength(1);
    expect(page.data.txs[0]).toMatchObject({
      amountBaseUnits: '25000000',
      token: { symbol: 'USDC', decimals: 6 },
    });
    expect(page.data.nextCursor).toBe('tok-3');
  });

  it('exposes getHistoryPage for keyed BSC and walks NodeReal pages', async () => {
    const fetchMock = vi.fn(async (_url: string, init?: { body: string }) => {
      const sent = JSON.parse(String(init?.body ?? '{}')) as {
        params: { toAddress?: string; pageKey?: string }[];
      };
      const isIncoming = sent.params[0]?.toAddress !== undefined;
      const pageKey = sent.params[0]?.pageKey;
      const row = (hash: string, from: string, to: string) => ({
        hash,
        category: 'external',
        blockNum: '0x1b6ba0d',
        from,
        to,
        value: '0x2386f26fc10000',
        asset: 'BNB',
        blockTimeStamp: 1685718068,
        receiptsStatus: 1,
      });
      return {
        ok: true,
        status: 200,
        json: async () =>
          pageKey === undefined
            ? {
                result: {
                  transfers: [
                    isIncoming
                      ? row(
                          '0xcccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc',
                          '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
                          ADDRESS,
                        )
                      : row(
                          '0xdddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd',
                          ADDRESS,
                          '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
                        ),
                  ],
                  pageKey: isIncoming ? 'in-key-2' : 'out-key-2',
                },
              }
            : {
                result: {
                  transfers: [
                    isIncoming
                      ? row(
                          '0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee',
                          '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
                          ADDRESS,
                        )
                      : row(
                          '0xffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff',
                          ADDRESS,
                          '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
                        ),
                  ],
                },
              },
      };
    });
    vi.stubGlobal('fetch', fetchMock);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient(),
      historyNodeRealApiKey: 'nrkey123',
    });
    expect(adapter.getHistoryPage).toBeDefined();
    const first = await adapter.getHistoryPage?.(ADDRESS, 50);
    expect(first?.status).toBe('ok');
    if (first?.status !== 'ok') return;
    expect(first.data.txs).toHaveLength(2);
    expect(first.data.nextCursor).not.toBeNull();
    const second = await adapter.getHistoryPage?.(
      ADDRESS,
      50,
      first.data.nextCursor as string,
    );
    expect(second?.status).toBe('ok');
    if (second?.status !== 'ok') return;
    expect(second.data.txs).toHaveLength(2);
    expect(second.data.nextCursor).toBeNull();
    // The second round carried both direction pageKeys back.
    const secondRound = fetchMock.mock.calls.slice(2);
    expect(secondRound).toHaveLength(2);
    const keys = secondRound
      .map(
        (call) =>
          (JSON.parse((call[1] as { body: string }).body) as {
            params: { pageKey?: string }[];
          }).params[0]?.pageKey,
      )
      .sort();
    expect(keys).toEqual(['in-key-2', 'out-key-2']);
  });

  it('does not expose paged history without the key (tracker falls back to the single fetch)', async () => {
    const baseAdapter = createEvmAdapter(BASE, {
      client: mockClient({ getChainId: vi.fn(async () => 8453) }),
    });
    expect(baseAdapter.getHistoryPage).toBeUndefined();
    expect(baseAdapter.getTokenHistoryPage).toBeUndefined();
    const bscAdapter = createEvmAdapter(BSC, { client: mockClient() });
    expect(bscAdapter.getHistoryPage).toBeUndefined();
    expect(bscAdapter.getTokenHistoryPage).toBeUndefined();
  });
});

describe('evm adapter — broadcast (send-fix Lane D)', () => {
  it('submits the signed raw transaction and returns the hash', async () => {
    const sendRawTransaction = vi.fn(
      async () =>
        '0xabcdef0000000000000000000000000000000000000000000000000000000000' as `0x${string}`,
    );
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ sendRawTransaction }),
    });
    const result = await adapter.broadcast('0x02f801');
    expect(result).toEqual({
      txHash:
        '0xabcdef0000000000000000000000000000000000000000000000000000000000',
      // BSC carries historyExplorerBase 'https://bscscan.com' in the
      // shared config (allowlist lane, 2026-12-04), so broadcast
      // returns the explorer link, not null.
      explorerUrl:
        'https://bscscan.com/tx/0xabcdef0000000000000000000000000000000000000000000000000000000000',
    });
    expect(sendRawTransaction).toHaveBeenCalledWith({
      serializedTransaction: '0x02f801',
    });
  });

  it('builds the explorer link when the chain has an explorer base', async () => {
    const adapter = createEvmAdapter(
      { ...BSC, historyExplorerBase: 'https://bscscan.com' },
      {
        client: mockClient({
          sendRawTransaction: vi.fn(async () => '0xabc' as `0x${string}`),
        }),
      },
    );
    const result = await adapter.broadcast('0x02f801');
    expect(result).toEqual({
      txHash: '0xabc',
      explorerUrl: 'https://bscscan.com/tx/0xabc',
    });
  });

  it('rejects a payload that is not 0x hex without touching the network', async () => {
    const sendRawTransaction = vi.fn(async () => '0xabc' as `0x${string}`);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ sendRawTransaction }),
    });
    await expect(adapter.broadcast('not hex')).rejects.toThrow(
      'Invalid signed transaction: expected 0x hex.',
    );
    await expect(adapter.broadcast({})).rejects.toThrow(
      'Invalid signed transaction: expected 0x hex.',
    );
    expect(sendRawTransaction).not.toHaveBeenCalled();
  });

  it('fails over to the backup RPC when the primary is down', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        if (url.startsWith('https://bsc-primary.invalid')) {
          throw new Error('Network error: primary RPC unreachable');
        }
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          id?: unknown;
          method?: string;
        };
        const result =
          body.method === 'eth_chainId'
            ? '0x38'
            : body.method === 'eth_sendRawTransaction'
              ? '0xabc'
              : '0x0';
        return {
          ok: true,
          status: 200,
          headers: new Headers({ 'Content-Type': 'application/json' }),
          json: async () => ({ jsonrpc: '2.0', id: body.id ?? 1, result }),
          text: async () =>
            JSON.stringify({ jsonrpc: '2.0', id: body.id ?? 1, result }),
        };
      }),
    );
    const adapter = createEvmAdapter(BSC, {
      rpcUrls: ['https://bsc-primary.invalid', 'https://bsc-backup.invalid'],
    });
    const result = await adapter.broadcast('0x02f801');
    expect(result).toEqual({
      txHash: '0xabc',
      explorerUrl: 'https://bscscan.com/tx/0xabc',
    });
  });

  it('keeps an earlier timeout as unknown when a later endpoint refuses (T5)', async () => {
    // Primary accepts-or-not then the acknowledgement is lost
    // (timeout); the backup clearly refuses. The broadcast outcome
    // is still unknown — surfacing only the refusal would offer a
    // blind retry and could pay twice.
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          id?: unknown;
          method?: string;
        };
        if (body.method === 'eth_sendRawTransaction') {
          if (url.startsWith('https://bsc-primary.invalid')) {
            throw new Error('Request timed out.');
          }
          const payload = {
            jsonrpc: '2.0',
            id: body.id ?? 1,
            error: {
              code: -32000,
              message: 'insufficient funds for gas * price + value',
            },
          };
          return {
            ok: true,
            status: 200,
            headers: new Headers({ 'Content-Type': 'application/json' }),
            json: async () => payload,
            text: async () => JSON.stringify(payload),
          };
        }
        const payload = {
          jsonrpc: '2.0',
          id: body.id ?? 1,
          result: '0x38',
        };
        return {
          ok: true,
          status: 200,
          headers: new Headers({ 'Content-Type': 'application/json' }),
          json: async () => payload,
          text: async () => JSON.stringify(payload),
        };
      }),
    );
    const adapter = createEvmAdapter(BSC, {
      rpcUrls: ['https://bsc-primary.invalid', 'https://bsc-backup.invalid'],
    });
    await expect(adapter.broadcast('0x02f801')).rejects.toThrow(
      /timed out/i,
    );
  });

  it('throws a node rejection through', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        sendRawTransaction: vi.fn(async () => {
          throw new Error('insufficient funds for gas * price + value');
        }),
      }),
    });
    await expect(adapter.broadcast('0x02f801')).rejects.toThrow(
      'insufficient funds for gas * price + value',
    );
  });
});

describe('evm adapter — RPC failover (UI/UX fixes, item 19)', () => {
  /** JSON-RPC fetch stub: the primary host throws, the backup answers. */
  function mockRpcFailover(primaryHost: string, _backupHost: string): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        if (url.startsWith(primaryHost)) {
          throw new Error('Network error: primary RPC unreachable');
        }
        const body = JSON.parse(String(init?.body ?? '{}')) as {
          id?: unknown;
          method?: string;
        };
        const result =
          body.method === 'eth_chainId'
            ? '0x38'
            : body.method === 'eth_getBalance'
              ? '0x1bc16d674ec80000'
              : body.method === 'eth_gasPrice'
                ? '0x77359400'
                : body.method === 'eth_getTransactionCount'
                  ? '0x4'
                  : '0x0';
        return {
          ok: true,
          status: 200,
          headers: new Headers({ 'Content-Type': 'application/json' }),
          json: async () => ({ jsonrpc: '2.0', id: body.id ?? 1, result }),
          // viem reads the body as text first (error paths), then parses.
          text: async () =>
            JSON.stringify({ jsonrpc: '2.0', id: body.id ?? 1, result }),
        };
      }),
    );
  }

  it('loads a balance through the backup RPC when the primary is down', async () => {
    mockRpcFailover('https://bsc-primary.invalid', 'https://bsc-backup.invalid');
    const adapter = createEvmAdapter(BSC, {
      rpcUrls: ['https://bsc-primary.invalid', 'https://bsc-backup.invalid'],
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2000000000000000000');
      // The answering endpoint is named, never the dead primary.
      expect(result.data.source).toBe('bsc-backup.invalid');
    }
  });

  it('errors when every RPC is down, naming the last failure', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new Error('Network error: all RPCs unreachable');
      }),
    );
    const adapter = createEvmAdapter(BSC, {
      rpcUrls: ['https://bsc-primary.invalid', 'https://bsc-backup.invalid'],
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
  });

  it('re-reads a resolver-supplied RPC list on every call', async () => {
    mockRpcFailover('https://bsc-primary.invalid', 'https://bsc-backup.invalid');
    let urls = ['https://bsc-primary.invalid', 'https://bsc-backup.invalid'];
    const adapter = createEvmAdapter(BSC, { rpcUrls: () => urls });
    const first = await adapter.getBalance(ADDRESS);
    expect(first.status).toBe('ok');
    // The primary recovers and is put first again: the next call must
    // use it (source flips back to the primary host).
    urls = ['https://bsc-backup.invalid', 'https://bsc-primary.invalid'];
    const fetchMock = vi.mocked(globalThis.fetch);
    fetchMock.mockImplementation(async (input: string | URL | Request, init?: RequestInit) => {
      void input;
      const body = JSON.parse(String(init?.body ?? '{}')) as {
        id?: unknown;
        method?: string;
      };
      const result =
        body.method === 'eth_chainId'
          ? '0x38'
          : body.method === 'eth_getBalance'
            ? '0x1bc16d674ec80000'
            : '0x0';
      // Partial Response shape, like mockRpcFailover above: viem
      // only reads ok/status/headers/json/text from it.
      return {
        ok: true,
        status: 200,
        headers: new Headers({ 'Content-Type': 'application/json' }),
        json: async () => ({ jsonrpc: '2.0', id: body.id ?? 1, result }),
        text: async () =>
          JSON.stringify({ jsonrpc: '2.0', id: body.id ?? 1, result }),
      } as unknown as Response;
    });
    const second = await adapter.getBalance(ADDRESS);
    expect(second.status).toBe('ok');
    if (second.status === 'ok') {
      expect(second.data.source).toBe('bsc-backup.invalid');
    }
  });

  it('an injected client still wins over the RPC list', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient(),
      rpcUrls: ['https://bsc-primary.invalid'],
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.source).toBe('publicnode');
  });
});

// Lane B (Finish the Product, 2026-11-23): Routescan history for
// Avalanche/Mantle must report its own source label, not 'blockscout',
// and parse the same Etherscan-compatible txlist shape.
// (Appended to wallet/adapters/evm.test.ts.)
describe('evm adapter — history source labels (Lane B)', () => {
  it('reads Routescan history and reports source routescan', async () => {
    mockFetchJson([
      {
        hash: '0xabc',
        from: ADDRESS,
        to: '0x000000000000000000000000000000000000dEaD',
        value: '1000',
        timeStamp: '1700000000',
        txreceipt_status: '1',
        isError: '0',
      },
    ]);
    const adapter = createEvmAdapter(
      {
        ...BSC,
        chain: 'avax',
        networkId: 'eip155:43114',
        evmChainId: 43114,
        chainName: 'Avalanche C-Chain',
        nativeSymbol: 'AVAX',
        historyBaseUrl:
          'https://api.routescan.io/v2/network/mainnet/evm/43114/etherscan/api',
      },
      { client: mockClient({ getChainId: vi.fn(async () => 43114) }) },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('routescan');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: '0xabc',
        direction: 'out',
        amountBaseUnits: '1000',
      });
    }
  });

  it('reports source blockscout for a Blockscout history endpoint', async () => {
    mockFetchJson([
      {
        hash: '0xabc',
        from: ADDRESS,
        to: '0x000000000000000000000000000000000000dEaD',
        value: '1000',
        timeStamp: '1700000000',
        txreceipt_status: '1',
        isError: '0',
      },
    ]);
    const adapter = createEvmAdapter(
      { ...BSC, historyBaseUrl: 'https://eth.blockscout.com/api', historyExplorerBase: 'https://eth.blockscout.com' },
      { client: mockClient() },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('blockscout');
    }
  });
});

// P2-A, M2: live fee data for the Slow / Standard / Fast tiers.
describe('evm adapter — estimateFeeTiers', () => {
  const OP: EvmAdapterConfig = {
    chain: 'op',
    networkId: 'eip155:10',
    rpcUrl: 'https://optimism-rpc.publicnode.com',
    evmChainId: 10,
    chainName: 'OP Mainnet',
    nativeSymbol: 'ETH',
    source: 'publicnode',
  };

  const encodeUint256 = (value: bigint): string =>
    '0x' + value.toString(16).padStart(64, '0');

  // The GasPriceOracle read (viem estimateL1Fee -> readContract ->
  // eth_call) answers with one 32-byte word. The token template's
  // serialised tx is longer than the native template's, so the
  // oracle calldata length tells the shapes apart: native ~266
  // chars, token ~394 chars.
  const mockOracleRequest = (nativeWei: bigint, tokenWei: bigint) =>
    vi.fn(async (args: { params?: unknown[] }) => {
      const params = args.params ?? [];
      const first = params[0] as { data?: string } | undefined;
      const data = first?.data ?? '';
      return encodeUint256(data.length > 300 ? tokenWei : nativeWei);
    });

  const opClient = (overrides: Record<string, unknown> = {}) =>
    mockClient({
      getChainId: vi.fn(async () => 10),
      chain: { id: 10 },
      uid: 'op-test',
      estimateFeesPerGas: vi.fn(async () => ({
        maxFeePerGas: 1028660n,
        maxPriorityFeePerGas: 1000000n,
      })),
      ...overrides,
    });

  it('returns the live max fee and priority fee from estimateFeesPerGas', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        estimateFeesPerGas: vi.fn(async () => ({
          maxFeePerGas: 50000000000n,
          maxPriorityFeePerGas: 50000000n,
        })),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.data.chain).toBe('bsc');
      expect(result.data.maxFeePerGasWei).toBe('50000000000');
      expect(result.data.maxPriorityFeePerGasWei).toBe('50000000');
      expect(result.data.l1FeeNativeWei).toBeUndefined();
      expect(result.data.l1FeeUnavailable).toBeUndefined();
    }
  });

  it('falls back to the gas price with a zero priority fee when EIP-1559 fees are unsupported', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        estimateFeesPerGas: vi.fn(async () => {
          throw new Error('EIP-1559 fees are not supported');
        }),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.data.maxFeePerGasWei).toBe('3000000000');
      expect(result.data.maxPriorityFeePerGasWei).toBe('0');
    }
  });

  it('errors when both fee reads fail, never guessing tiers', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        estimateFeesPerGas: vi.fn(async () => {
          throw new Error('fee history down');
        }),
        getGasPrice: vi.fn(async () => {
          throw new Error('gas price down');
        }),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('error');
  });

  it('errors when estimateFeesPerGas reports a zero max fee', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        estimateFeesPerGas: vi.fn(async () => ({
          maxFeePerGas: 0n,
          maxPriorityFeePerGas: 0n,
        })),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('error');
  });

  it('errors when the gas-price fallback is also zero', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        estimateFeesPerGas: vi.fn(async () => {
          throw new Error('EIP-1559 fees are not supported');
        }),
        getGasPrice: vi.fn(async () => 0n),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('error');
  });

  it('reads the L1 data fee from the GasPriceOracle on OP-stack chains', async () => {
    // Live-shape values (OP GasPriceOracle, probed 2026-11-29):
    // the native template answers 601,445,581 wei; the token
    // template answers a different value here so the test proves
    // the shapes are mapped to the right fields.
    const adapter = createEvmAdapter(OP, {
      client: opClient({
        request: mockOracleRequest(601445581n, 700000000n),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.data.chain).toBe('op');
      expect(result.data.maxFeePerGasWei).toBe('1028660');
      expect(result.data.maxPriorityFeePerGasWei).toBe('1000000');
      expect(result.data.l1FeeNativeWei).toBe('601445581');
      expect(result.data.l1FeeTokenWei).toBe('700000000');
      expect(result.data.l1FeeUnavailable).toBeUndefined();
    }
  });

  it('still returns L2 tiers with l1FeeUnavailable when the oracle cannot be read', async () => {
    const adapter = createEvmAdapter(OP, {
      client: opClient({
        request: vi.fn(async () => {
          throw new Error('oracle down');
        }),
      }),
    });
    const result = await adapter.estimateFeeTiers?.();
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.data.maxFeePerGasWei).toBe('1028660');
      expect(result.data.l1FeeNativeWei).toBeUndefined();
      expect(result.data.l1FeeTokenWei).toBeUndefined();
      expect(result.data.l1FeeUnavailable).toBe(true);
    }
  });
});

// Partials fix (2026-11-28): Blockscout v2 REST history fallback.
// Ethereum history is Routescan-primary (eth.ts / chains.ts); when
// the primary errors, the adapter falls back to Blockscout v2 on the
// explorer host — the v1/v2 buckets are separate (10 vs 180, probed
// live 2026-11-28). Fixtures below are the live v2 shapes, trimmed.
describe('evm adapter — Blockscout v2 history fallback', () => {
  const ETH: EvmAdapterConfig = {
    chain: 'eth',
    networkId: 'eip155:1',
    rpcUrl: 'https://ethereum-rpc.publicnode.com',
    evmChainId: 1,
    chainName: 'Ethereum',
    nativeSymbol: 'ETH',
    source: 'publicnode',
    historyBaseUrl:
      'https://api.routescan.io/v2/network/mainnet/evm/1/etherscan/api',
    historyExplorerBase: 'https://eth.blockscout.com',
  };
  const USDC = '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48';
  const ethClient = (): PublicClient =>
    mockClient({ getChainId: vi.fn(async () => 1) });

  // Live v2 transactions item (eth.blockscout.com, EF address,
  // 2026-11-28): newest row, hash 0x986656a4… at block 26475533.
  const V2_TX = {
    hash: '0x986656a45d8e5be5faf91af9ebda32aeb27493555fb77cda4e980045c4536455',
    block_number: 26475533,
    timestamp: '2026-11-23T04:46:47.000000Z',
    status: 'ok',
    value: '0',
    from: { hash: '0x74bfc11416e3443a5f3ff85f71acfb503216a165' },
    to: { hash: ADDRESS },
    fee: { value: '13433138658240' },
  };
  // Live v2 token-transfers items (same probe): the USDT row first,
  // then the USDC row at block 26163453, 115.68205 USDC.
  const V2_USDT_TRANSFER = {
    transaction_hash:
      '0xfb5fed09a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c7d8',
    block_number: 26331158,
    timestamp: '2026-11-03T02:03:47.000000Z',
    from: { hash: '0x1e459CEB323152F1F5d6A7639f46E287CE8423b3' },
    to: { hash: ADDRESS },
    token: {
      address_hash: '0xdAC17F958D2ee523a2206206994597C13D831ec7',
      symbol: 'USDT',
      decimals: '6',
    },
    total: { value: '10000000', decimals: '6' },
    token_type: 'ERC-20',
  };
  const V2_USDC_TRANSFER = {
    transaction_hash:
      '0x9d0afd8e33eebbbde1b5ae5eceeb1dc1c84f9fd7171ebe9f06121b14aab07f5a',
    block_number: 26163453,
    timestamp: '2026-10-10T17:13:35.000000Z',
    from: { hash: '0xee7ae85f2fe2239e27d9c1e23fffe168d63b4055' },
    to: { hash: ADDRESS },
    token: {
      address_hash: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      symbol: 'USDC',
      decimals: '6',
    },
    total: { value: '115682050', decimals: '6' },
    token_type: 'ERC-20',
  };

  function mockRoutedFetch(
    handler: (url: string) => { ok: boolean; status: number; body?: unknown },
  ): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        const res = handler(url);
        return {
          ok: res.ok,
          status: res.status,
          json: async () => res.body ?? {},
        };
      }),
    );
  }

  it('reads Routescan history as the primary and labels the source routescan', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return {
        ok: true,
        status: 200,
        body: {
          status: '1',
          message: 'OK',
          result: [
            {
              hash: '0xabc',
              from: ADDRESS,
              to: '0x000000000000000000000000000000000000dEaD',
              value: '1000',
              timeStamp: '1700000000',
              txreceipt_status: '1',
              isError: '0',
            },
          ],
        },
      };
    });
    const adapter = createEvmAdapter(ETH, { client: ethClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('routescan');
      expect(result.data).toHaveLength(1);
    }
    expect(seen).toHaveLength(1);
    expect(seen[0]).toContain('api.routescan.io');
    expect(seen[0]).toContain('action=txlist');
  });

  it('falls back to Blockscout v2 txlist when the primary 429s', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      if (url.includes('api.routescan.io')) {
        return { ok: false, status: 429 };
      }
      return {
        ok: true,
        status: 200,
        body: { items: [V2_TX], next_page_params: null },
      };
    });
    const adapter = createEvmAdapter(ETH, { client: ethClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('blockscout-v2');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: V2_TX.hash,
        direction: 'in',
        amountBaseUnits: '0',
        explorerUrl: `https://eth.blockscout.com/tx/${V2_TX.hash}`,
      });
    }
    expect(seen.some((url) => url.includes('eth.blockscout.com/api/v2/addresses'))).toBe(true);
    expect(seen.some((url) => url.includes('transactions?items_count='))).toBe(true);
  });

  it('falls back to Blockscout v2 token-transfers with a client-side USDC filter', async () => {
    mockRoutedFetch((url) => {
      if (url.includes('api.routescan.io')) {
        return { ok: false, status: 429 };
      }
      return {
        ok: true,
        status: 200,
        body: {
          items: [V2_USDT_TRANSFER, V2_USDC_TRANSFER],
          next_page_params: null,
        },
      };
    });
    const adapter = createEvmAdapter(ETH, { client: ethClient() });
    const result = await adapter.getTokenHistory?.(USDC, ADDRESS, 5);
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.source).toBe('blockscout-v2');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: V2_USDC_TRANSFER.transaction_hash,
        direction: 'in',
        amountBaseUnits: '115682050',
        token: { symbol: 'USDC', decimals: 6 },
      });
    }
  });

  it('does not fall back on a terminal primary 404', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return { ok: false, status: 404 };
    });
    const adapter = createEvmAdapter(ETH, { client: ethClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    // Item 2: a terminal error is the indexer's settled answer — no
    // fallback attempt, so exactly one fetch.
    expect(seen).toHaveLength(1);
  });

  it('keeps the primary error when the v2 fallback 404s on a non-V2 chain (S9-F01 scope)', async () => {
    // S9-F01 maps a v2-list 404 to empty ONLY for V2-primary chains.
    // Ethereum is not one: its v2 404 stays inconclusive, so the
    // transient primary error is what the caller sees.
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      if (url.includes('api.routescan.io')) {
        return { ok: false, status: 429 };
      }
      return { ok: false, status: 404, body: { message: 'Not found' } };
    });
    const adapter = createEvmAdapter(ETH, { client: ethClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('429');
    }
    expect(seen.some((url) => url.includes('eth.blockscout.com/api/v2/addresses'))).toBe(true);
  });

  it('keeps the primary error when there is no Blockscout host to fall back to', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return { ok: false, status: 429 };
    });
    const adapter = createEvmAdapter(
      { ...ETH, historyExplorerBase: 'https://routescan.io' },
      { client: ethClient() },
    );
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('429');
    }
    expect(seen.some((url) => url.includes('blockscout.com'))).toBe(false);
    // Deep Audit 4 (A-F13): the primary fires exactly once — the
    // adapter must not retry a 429 itself, because the caller
    // (wallet-context fetchWithRetry) already retries up to 3x; an
    // inner 3x retry made one failing read fire 9 identical
    // requests (3 x 3).
    expect(seen).toHaveLength(1);
  });

  it('keeps the primary error when the v2 token walk finds no match in its bounded pages', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      if (url.includes('api.routescan.io')) {
        return { ok: false, status: 429 };
      }
      // One USDT row per page, always another page — inconclusive,
      // so the walk must stop after its bounded pages, not page on.
      return {
        ok: true,
        status: 200,
        body: {
          items: [V2_USDT_TRANSFER],
          next_page_params: { index: 6, block_number: 26163453 },
        },
      };
    });
    const adapter = createEvmAdapter(ETH, { client: ethClient() });
    const result = await adapter.getTokenHistory?.(USDC, ADDRESS, 5);
    expect(result?.status).toBe('error');
    if (result?.status === 'error') {
      expect(result.reason).toContain('429');
    }
    // Deep Audit 4 (A-F13): the primary fires once, then the bounded
    // 3-page v2 walk — the primary no longer retries 3x itself.
    expect(seen.filter((url) => url.includes('api.routescan.io'))).toHaveLength(1);
    expect(seen.filter((url) => url.includes('token-transfers'))).toHaveLength(3);
  });

  it('parses the v2 txlist shape and rejects a wrong shape', () => {
    const parsed = parseBlockscoutV2TxList(
      { items: [V2_TX], next_page_params: null },
      {
        chain: 'eth',
        networkId: 'eip155:1',
        address: ADDRESS,
        explorerBase: 'https://eth.blockscout.com',
      },
    );
    expect(parsed).toHaveLength(1);
    expect(parsed?.[0]).toMatchObject({
      hash: V2_TX.hash,
      direction: 'in',
      status: 'confirmed',
    });
    expect(parseBlockscoutV2TxList(null, {
      chain: 'eth',
      networkId: 'eip155:1',
      address: ADDRESS,
    })).toBeNull();
    expect(parseBlockscoutV2TxList({ items: [{ hash: '0xabc' }] }, {
      chain: 'eth',
      networkId: 'eip155:1',
      address: ADDRESS,
    })).toBeNull();
  });

  it('parses v2 token-transfers with a client-side filter and keyset params', () => {
    const parsed = parseBlockscoutV2TokenTransfers(
      {
        items: [V2_USDT_TRANSFER, V2_USDC_TRANSFER],
        next_page_params: { index: 6, block_number: 26163453 },
      },
      {
        chain: 'eth',
        networkId: 'eip155:1',
        address: ADDRESS,
        explorerBase: 'https://eth.blockscout.com',
        contract: USDC,
      },
    );
    expect(parsed?.txs).toHaveLength(1);
    expect(parsed?.txs[0]).toMatchObject({
      hash: V2_USDC_TRANSFER.transaction_hash,
      amountBaseUnits: '115682050',
    });
    expect(parsed?.nextPageParams).toEqual({
      index: 6,
      block_number: 26163453,
    });
    const empty = parseBlockscoutV2TokenTransfers(
      { items: [V2_USDT_TRANSFER], next_page_params: null },
      {
        chain: 'eth',
        networkId: 'eip155:1',
        address: ADDRESS,
        contract: USDC,
      },
    );
    expect(empty?.txs).toHaveLength(0);
    expect(empty?.nextPageParams).toBeNull();
  });
});

describe('evm adapter — estimateCallGas (Lane 3, refuel deposit)', () => {
  const CALL = {
    from: ADDRESS,
    to: '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762',
    valueBaseUnits: '5000000000000000',
    data: '0xc9630cb00000000000000000000000000000000000000000000000000000000000000036',
  };

  it('returns the eth_estimateGas result as a decimal string', async () => {
    const estimateGas = vi.fn(async () => 150000n);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ estimateGas }),
    });
    const result = await adapter.estimateCallGas!(CALL);
    expect(estimateGas).toHaveBeenCalled();
    expect(result).toEqual({
      status: 'ok',
      data: { gasLimitBaseUnits: '150000' },
      source: 'publicnode',
      fetchedAt: expect.any(Number),
    });
  });

  it('rejects an invalid address and bad calldata without calling the network', async () => {
    const estimateGas = vi.fn(async () => 150000n);
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ estimateGas }),
    });
    expect(
      await adapter.estimateCallGas!({ ...CALL, to: 'not-an-address' }),
    ).toEqual({ status: 'error', reason: 'Invalid BSC address' });
    expect(await adapter.estimateCallGas!({ ...CALL, data: 'zz' })).toEqual({
      status: 'error',
      reason: 'Invalid contract-call input',
    });
    expect(estimateGas).not.toHaveBeenCalled();
  });

  it('maps a failed estimate to an error result, never a guessed limit', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        estimateGas: vi.fn(async () => {
          throw new Error('execution reverted');
        }),
      }),
    });
    const result = await adapter.estimateCallGas!(CALL);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('execution reverted');
    }
  });

  it('rejects a zero estimate — a 0 gas limit would never confirm', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ estimateGas: vi.fn(async () => 0n) }),
    });
    const result = await adapter.estimateCallGas!(CALL);
    expect(result.status).toBe('error');
  });
});

describe('evm adapter — getCode (W-02)', () => {
  const TO = '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762';
  it('returns the deployed code, and 0x for an externally owned account', async () => {
    const getCode = vi.fn(async () => '0x60006000');
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ getCode }),
    });
    const result = await adapter.getCode!(TO);
    expect(getCode).toHaveBeenCalled();
    expect(result).toEqual({
      status: 'ok',
      data: { code: '0x60006000' },
      source: 'publicnode',
      fetchedAt: expect.any(Number),
    });
    const eoa = createEvmAdapter(BSC, {
      client: mockClient({ getCode: vi.fn(async () => '0x') }),
    });
    await expect(eoa.getCode!(TO)).resolves.toEqual({
      status: 'ok',
      data: { code: '0x' },
      source: 'publicnode',
      fetchedAt: expect.any(Number),
    });
  });

  it('rejects an invalid address without calling the network', async () => {
    const getCode = vi.fn(async () => '0x60006000');
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({ getCode }),
    });
    expect(await adapter.getCode!('not-an-address')).toEqual({
      status: 'error',
      reason: 'Invalid BSC address',
    });
    expect(getCode).not.toHaveBeenCalled();
  });

  it('maps a failed code read to an error result, never a guessed 0x', async () => {
    const adapter = createEvmAdapter(BSC, {
      client: mockClient({
        getCode: vi.fn(async () => {
          throw new Error('code read failed');
        }),
      }),
    });
    const result = await adapter.getCode!(TO);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('code read failed');
    }
  });
});

// --- Performance programme, Lane 3B (Rank 2) ------------------------------
// Real viem clients against local HTTP servers: the timeout lives in
// the transport, so only a real client proves a hung endpoint fails
// fast. Servers bind 127.0.0.1 on an ephemeral port; every test closes
// its servers (closeAllConnections first — a hung request holds its
// socket open until the transport timeout aborts it).
import { createServer, type Server } from 'node:http';

interface LocalRpc {
  url: string;
  requests: Array<{ method: string; params?: unknown }>;
  close: () => Promise<void>;
}

async function startLocalRpc(
  handler: (body: { method: string; params?: unknown[] }) => unknown,
  opts: { hang?: boolean } = {},
): Promise<LocalRpc> {
  const requests: Array<{ method: string; params?: unknown }> = [];
  const server: Server = createServer((req, res) => {
    let raw = '';
    req.on('data', (chunk) => {
      raw += String(chunk);
    });
    req.on('end', () => {
      let body: { method: string; params?: unknown[]; id?: unknown };
      try {
        body = JSON.parse(raw) as {
          method: string;
          params?: unknown[];
          id?: unknown;
        };
      } catch {
        res.writeHead(400);
        res.end();
        return;
      }
      requests.push({ method: body.method, params: body.params });
      // The black hole: accept the request and never answer it.
      if (opts.hang === true) return;
      const result = handler(body);
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ jsonrpc: '2.0', id: body.id ?? 1, result }));
    });
  });
  await new Promise<void>((resolve) => {
    server.listen(0, '127.0.0.1', () => resolve());
  });
  const address = server.address();
  const port =
    typeof address === 'object' && address !== null ? address.port : 0;
  return {
    url: 'http://127.0.0.1:' + port,
    requests,
    close: async () => {
      server.closeAllConnections();
      await new Promise<void>((resolve) => {
        server.close(() => resolve());
      });
    },
  };
}

/** Healthy BSC-shaped RPC: chain id 56, balance 2 BNB. */
function healthyBscHandler(body: {
  method: string;
  params?: unknown[];
}): unknown {
  if (body.method === 'eth_chainId') return '0x38';
  if (body.method === 'eth_getBalance') return '0x1bc16d674ec80000';
  throw new Error('unexpected method ' + body.method);
}

describe('evm adapter — Lane 3B bound fetches (Rank 2)', () => {
  it(
    'a hung endpoint fails fast on getBalance (5 s timeout, not a hang)',
    { timeout: 20000 },
    async () => {
      const dead = await startLocalRpc(healthyBscHandler, { hang: true });
      try {
        const adapter = createEvmAdapter(BSC, { rpcUrl: dead.url });
        const startedAt = Date.now();
        const result = await adapter.getBalance(ADDRESS);
        const elapsedMs = Date.now() - startedAt;
        expect(result.status).toBe('error');
        // 5 s timeout, with slack for a loaded runner: a 10 s bound
        // (viem's default) would fail this upper bound.
        expect(elapsedMs).toBeLessThan(9000);
        // One attempt only: no transport retry, no endpoint sweep.
        expect(dead.requests).toHaveLength(1);
        expect(dead.requests[0]?.method).toBe('eth_chainId');
      } finally {
        await dead.close();
      }
    },
  );

  it(
    'firstPaint tries only the first endpoint (dead endpoint not retried serially)',
    { timeout: 20000 },
    async () => {
      const dead = await startLocalRpc(healthyBscHandler, { hang: true });
      const live = await startLocalRpc(healthyBscHandler);
      try {
        const adapter = createEvmAdapter(BSC, {
          rpcUrls: [dead.url, live.url],
        });
        const result = await adapter.getBalance(ADDRESS, {
          firstPaint: true,
        });
        expect(result.status).toBe('error');
        expect(dead.requests).toHaveLength(1);
        // The live endpoint is never touched on first paint.
        expect(live.requests).toHaveLength(0);
      } finally {
        await dead.close();
        await live.close();
      }
    },
  );

  it(
    'background reads fail over, then pin the healthy endpoint (no re-try of the dead one)',
    { timeout: 30000 },
    async () => {
      const dead = await startLocalRpc(healthyBscHandler, { hang: true });
      const live = await startLocalRpc(healthyBscHandler);
      try {
        const adapter = createEvmAdapter(BSC, {
          rpcUrls: [dead.url, live.url],
        });
        const first = await adapter.getBalance(ADDRESS);
        expect(first.status).toBe('ok');
        if (first.status === 'ok') {
          expect(first.data.valueBaseUnits).toBe('2000000000000000000');
          expect(first.source).toBe('127.0.0.1');
        }
        expect(dead.requests).toHaveLength(1);
        expect(live.requests.length).toBeGreaterThanOrEqual(1);
        // Second read: the pinned live endpoint is tried first and
        // answers, so the dead endpoint is never retried.
        const startedAt = Date.now();
        const second = await adapter.getBalance(ADDRESS);
        const elapsedMs = Date.now() - startedAt;
        expect(second.status).toBe('ok');
        expect(dead.requests).toHaveLength(1);
        expect(elapsedMs).toBeLessThan(2000);
      } finally {
        await dead.close();
        await live.close();
      }
    },
  );

  it(
    'an owner-initiated reorder takes effect on reads once the pin is cleared',
    { timeout: 30000 },
    async () => {
      const first = await startLocalRpc(healthyBscHandler);
      const second = await startLocalRpc(healthyBscHandler);
      try {
        // Start clean: an earlier test in this file may have pinned
        // bsc to a server that has since closed.
        clearPinnedEndpoint('bsc');
        let urls = [first.url, second.url];
        const adapter = createEvmAdapter(BSC, {
          rpcUrls: () => [...urls],
        });
        const one = await adapter.getBalance(ADDRESS);
        expect(one.status).toBe('ok');
        // First read pins the endpoint that answered. The mock
        // balance (2 native) is above the quorum threshold
        // (audit B40), so the second endpoint is cross-checked:
        // chain id + balance on both.
        expect(first.requests).toHaveLength(2);
        expect(second.requests).toHaveLength(2);
        // The owner swaps the order (Networks "Use backup").
        urls = [second.url, first.url];
        const two = await adapter.getBalance(ADDRESS);
        expect(two.status).toBe('ok');
        // Without a clear, the pin wins over the reordered list:
        // the pinned endpoint answers first and the other is only
        // the quorum cross-check. Phase 7: each read is 1 request
        // per endpoint, not 2 — chain ids were verified on the
        // first read, so only balances are fetched.
        expect(first.requests).toHaveLength(3);
        expect(second.requests).toHaveLength(3);
        // Clearing the pin (what persistRpcEndpoints now does with
        // every reorder) makes the next read follow the new order:
        // the new primary answers first, the old one cross-checks.
        // The clear also drops chain-id verifications, so both
        // endpoints pay chain id + balance again.
        clearPinnedEndpoint('bsc');
        const three = await adapter.getBalance(ADDRESS);
        expect(three.status).toBe('ok');
        expect(second.requests).toHaveLength(5);
        expect(first.requests).toHaveLength(5);
      } finally {
        await first.close();
        await second.close();
      }
    },
  );
});

describe('evm adapter — Phase 7 verified-endpoint chain-id cache', () => {
  it(
    'skips eth_chainId on later reads to the same endpoint',
    { timeout: 30000 },
    async () => {
      const rpc = await startLocalRpc(healthyBscHandler);
      try {
        clearPinnedEndpoint('bsc');
        const adapter = createEvmAdapter(BSC, { rpcUrls: [rpc.url] });
        expect((await adapter.getBalance(ADDRESS)).status).toBe('ok');
        // First read verifies the endpoint: chain id + balance.
        expect(rpc.requests.map((r) => r.method)).toEqual([
          'eth_chainId',
          'eth_getBalance',
        ]);
        expect((await adapter.getBalance(ADDRESS)).status).toBe('ok');
        // Second read skips the check: balance only.
        expect(rpc.requests.map((r) => r.method)).toEqual([
          'eth_chainId',
          'eth_getBalance',
          'eth_getBalance',
        ]);
      } finally {
        await rpc.close();
      }
    },
  );

  it(
    'trusts the verified identity within the page lifetime, then re-verifies after a pin clear',
    { timeout: 30000 },
    async () => {
      // The endpoint starts serving BSC, then is redeployed behind
      // the same URL serving chain 1. The cache trusts the first
      // verification until the pin is cleared — the documented
      // trade-off (see verifiedChainEndpoints): identity is
      // operator-controlled, and a reload or a pin clear
      // re-verifies.
      let servedChain = '0x38';
      const rpc = await startLocalRpc((body) => {
        if (body.method === 'eth_chainId') return servedChain;
        if (body.method === 'eth_getBalance') return '0x1bc16d674ec80000';
        throw new Error('unexpected method ' + body.method);
      });
      try {
        clearPinnedEndpoint('bsc');
        const adapter = createEvmAdapter(BSC, { rpcUrls: [rpc.url] });
        expect((await adapter.getBalance(ADDRESS)).status).toBe('ok');
        servedChain = '0x1';
        expect((await adapter.getBalance(ADDRESS)).status).toBe('ok');
        expect(rpc.requests.map((r) => r.method)).toEqual([
          'eth_chainId',
          'eth_getBalance',
          'eth_getBalance',
        ]);
        clearPinnedEndpoint('bsc');
        const third = await adapter.getBalance(ADDRESS);
        expect(third.status).toBe('error');
        if (third.status === 'error') {
          expect(third.reason).toContain('expected chain 56');
          expect(third.reason).toContain('got 1');
        }
        expect(rpc.requests.map((r) => r.method)).toEqual([
          'eth_chainId',
          'eth_getBalance',
          'eth_getBalance',
          'eth_chainId',
        ]);
      } finally {
        await rpc.close();
      }
    },
  );
});

// Deep Verification Phase 1, Lane 1A (2026-12-01): Blockscout v2 as the
// PRIMARY history source for the nine explorer-only chains. Each
// explorer answered the v2 address-transactions and token-transfers
// lists with real items, probed live 2026-12-01 (Manta, Ronin, Fuse,
// Syscoin, Songbird, PulseChain, Ethereum Classic, Flare, ZetaChain).
// Fixtures below are the live v2 shapes, trimmed — the same shapes as
// the fallback describe above. Mode and Hemi stay unavailable: Mode's
// explorer API answered 503 twice that day, and Hemi's Blockscout 404s
// every /api/v2/addresses/* route.
describe('evm adapter — Blockscout v2 primary history (explorer-only chains)', () => {
  // Batch 2 (2026-12-13): Manta left the v2-primary set (its
  // Caldera explorer 404s v2; history reads the Etherscan-
  // compatible txlist) and Arc joined it (arcscan v2 probed
  // live). The fixture shapes are unchanged.
  const MANTA: EvmAdapterConfig = {
    chain: 'arc',
    networkId: 'eip155:5042',
    rpcUrl: 'https://rpc.mainnet.arc.io',
    evmChainId: 5042,
    chainName: 'Arc',
    nativeSymbol: 'USDC',
    source: 'arc',
    historyExplorerBase: 'https://explorer.testnet.arc.io',
  };
  const PULSECHAIN: EvmAdapterConfig = {
    chain: 'pulsechain',
    networkId: 'eip155:369',
    rpcUrl: 'https://rpc.pulsechain.com',
    evmChainId: 369,
    chainName: 'PulseChain',
    nativeSymbol: 'PLS',
    source: 'pulsechain',
    historyExplorerBase: 'https://scan.pulsechain.com',
    historyApiBase: 'https://api.scan.pulsechain.com',
  };
  const HEMI: EvmAdapterConfig = {
    chain: 'hemi',
    networkId: 'eip155:43111',
    rpcUrl: 'https://rpc.hemi.network/rpc',
    evmChainId: 43111,
    chainName: 'Hemi',
    nativeSymbol: 'ETH',
    source: 'hemi',
    historyExplorerBase: 'https://explorer.hemi.xyz',
  };
  const MODE: EvmAdapterConfig = {
    chain: 'mode',
    networkId: 'eip155:34443',
    rpcUrl: 'https://mainnet.mode.network',
    evmChainId: 34443,
    chainName: 'Mode',
    nativeSymbol: 'ETH',
    source: 'mode',
    historyExplorerBase: 'https://explorer.mode.network',
  };
  const BASE: EvmAdapterConfig = {
    chain: 'base',
    networkId: 'eip155:8453',
    rpcUrl: 'https://base-rpc.publicnode.com',
    evmChainId: 8453,
    chainName: 'Base',
    nativeSymbol: 'ETH',
    source: 'base',
    historyExplorerBase: 'https://base.blockscout.com',
  };
  const USDC = '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48';

  const V2_MANTA_TX = {
    hash: '0x1e6c1aa13a958ff0c9de7cd873e4aff6a1c1191069242e64e9432da895d9db2d',
    block_number: 6099599,
    timestamp: '2026-11-30T00:00:00.000000Z',
    status: 'ok',
    value: '0',
    from: { hash: '0x378476669E891dA8289B326286d907Fb9917b359' },
    to: { hash: ADDRESS },
    fee: { value: '1376750000000000' },
  };
  const V2_MANTA_TRANSFER = {
    transaction_hash:
      '0x9d0afd8e33eebbbde1b5ae5eceeb1dc1c84f9fd7171ebe9f06121b14aab07f5a',
    block_number: 6099599,
    timestamp: '2026-11-30T00:00:00.000000Z',
    from: { hash: '0x378476669E891dA8289B326286d907Fb9917b359' },
    to: { hash: ADDRESS },
    token: {
      address_hash: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      symbol: 'USDC',
      decimals: '6',
    },
    total: { value: '25000000', decimals: '6' },
    token_type: 'ERC-20',
  };

  function mockRoutedFetch(
    handler: (url: string) => { ok: boolean; status: number; body?: unknown },
  ): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        const res = handler(url);
        return {
          ok: res.ok,
          status: res.status,
          json: async () => res.body ?? {},
        };
      }),
    );
  }

  it('reads v2 txlist as the primary source when no v1 history base is configured', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return {
        ok: true,
        status: 200,
        body: { items: [V2_MANTA_TX], next_page_params: null },
      };
    });
    const adapter = createEvmAdapter(MANTA, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('blockscout-v2');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: V2_MANTA_TX.hash,
        direction: 'in',
        amountBaseUnits: '0',
        explorerUrl: `https://explorer.testnet.arc.io/tx/${V2_MANTA_TX.hash}`,
      });
    }
    expect(seen).toHaveLength(1);
    expect(seen[0]).toContain('explorer.testnet.arc.io/api/v2/addresses');
    expect(seen[0]).toContain('transactions?items_count=');
  });

  it('reads v2 token-transfers as the primary source for token history', async () => {
    mockRoutedFetch(() => ({
      ok: true,
      status: 200,
      body: { items: [V2_MANTA_TRANSFER], next_page_params: null },
    }));
    const adapter = createEvmAdapter(MANTA, { client: mockClient() });
    const result = await adapter.getTokenHistory?.(USDC, ADDRESS, 5);
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.source).toBe('blockscout-v2');
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: V2_MANTA_TRANSFER.transaction_hash,
        direction: 'in',
        amountBaseUnits: '25000000',
        token: { symbol: 'USDC', decimals: 6 },
      });
    }
  });

  it('reads PulseChain v2 from historyApiBase, not the explorer host', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return {
        ok: true,
        status: 200,
        body: { items: [V2_MANTA_TX], next_page_params: null },
      };
    });
    const adapter = createEvmAdapter(PULSECHAIN, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    expect(seen).toHaveLength(1);
    expect(seen[0]).toContain('api.scan.pulsechain.com/api/v2/addresses');
    // The api host contains the explorer host as a substring
    // (api.scan.pulsechain.com), so the negative check must
    // anchor on the scheme + host, not the bare hostname.
    expect(seen[0]).not.toContain('://scan.pulsechain.com/api/v2');
  });

  it('stays unavailable for Hemi without touching the network', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return { ok: true, status: 200, body: { items: [], next_page_params: null } };
    });
    const adapter = createEvmAdapter(HEMI, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
    // Hemi's Blockscout 404s every /addresses/ route (probed live
    // 2026-12-01), so the adapter must not even attempt the v2 read.
    expect(seen).toHaveLength(0);
  });

  it('stays unavailable for Mode without touching the network', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return { ok: true, status: 200, body: { items: [], next_page_params: null } };
    });
    const adapter = createEvmAdapter(MODE, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
    // Mode's explorer API answered 503 twice on 2026-12-01.
    expect(seen).toHaveLength(0);
  });

  it('stays unavailable for Base without touching the network (M-26)', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      return { ok: true, status: 200, body: { items: [], next_page_params: null } };
    });
    const adapter = createEvmAdapter(BASE, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
    // base.blockscout.com answers no CORS headers at all (probed live
    // 2026-12-02: v1 txlist, v2 address list and v2 single-tx lookup
    // all fail in the browser), so the adapter must not even attempt
    // the v2 read it derives from the explorer base — and there is no
    // v1 history base any more. Payment-chain allowlist lane
    // (2026-12-04): the reason now names the Ankr setup instead of
    // "not connected" — Base's indexer is keyed, not absent; the
    // history stays unavailable until VITE_ANKR_API_KEY is set.
    if (result.status === 'unavailable') {
      expect(result.reason).toBe(ANKR_NOT_CONFIGURED_REASON);
    }
    expect(seen).toHaveLength(0);
  });

  it('reports unavailable, not an error, when the v2 primary does not answer', async () => {
    mockRoutedFetch(() => ({ ok: false, status: 503 }));
    const adapter = createEvmAdapter(MANTA, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain('did not answer');
    }
  });

  it('reports an empty history, not unavailable, when the v2 list 404s an unseen address (S9-F01)', async () => {
    const seen: string[] = [];
    mockRoutedFetch((url) => {
      seen.push(url);
      // Blockscout v2 404s an unseen address: {"message":"Not found"}
      // (fresh PulseChain address, probed live 2026-12-04).
      return { ok: false, status: 404, body: { message: 'Not found' } };
    });
    const adapter = createEvmAdapter(PULSECHAIN, { client: mockClient() });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.source).toBe('blockscout-v2');
      expect(result.data).toHaveLength(0);
    }
    expect(seen).toHaveLength(1);
    expect(seen[0]).toContain('api.scan.pulsechain.com/api/v2/addresses');
  });

  it('reports an empty token history when the v2 token-transfers list 404s (S9-F01)', async () => {
    mockRoutedFetch(() => ({
      ok: false,
      status: 404,
      body: { message: 'Not found' },
    }));
    const adapter = createEvmAdapter(PULSECHAIN, { client: mockClient() });
    const result = await adapter.getTokenHistory?.(USDC, ADDRESS, 5);
    expect(result?.status).toBe('ok');
    if (result?.status === 'ok') {
      expect(result.source).toBe('blockscout-v2');
      expect(result.data).toHaveLength(0);
    }
  });
});

describe('Iter43 history shape bounds', () => {
  const opts = { chain: 'eth' as const, networkId: 'eip155:1', address: ADDRESS };
  const item = {
    hash: '0xabc',
    timestamp: '2026-01-01T00:00:00Z',
    status: 'ok',
    value: '1000',
    from: { hash: '0x74bfc11416e3443a5f3ff85f71acfb503216a165' },
    to: { hash: ADDRESS },
  };

  it('refuses a non-digit or oversized v2 amount and an oversized page', () => {
    expect(parseBlockscoutV2TxList({ items: [{ ...item, value: 'abc' }] }, opts)).toBeNull();
    expect(
      parseBlockscoutV2TxList({ items: [{ ...item, value: '9'.repeat(1001) }] }, opts),
    ).toBeNull();
    expect(
      parseBlockscoutV2TxList({ items: Array.from({ length: 10001 }, () => item) }, opts),
    ).toBeNull();
  });

  it('nulls a far-future v2 timestamp instead of sorting it first', () => {
    const rows = parseBlockscoutV2TxList(
      { items: [{ ...item, timestamp: '9999-01-01T00:00:00Z' }] },
      opts,
    );
    expect(rows?.[0]?.timestamp).toBeNull();
  });

  it('drops token info for hex or out-of-range decimals', () => {
    const transfer = {
      transaction_hash: '0xdef',
      timestamp: '2026-01-01T00:00:00Z',
      from: { hash: '0x74bfc11416e3443a5f3ff85f71acfb503216a165' },
      to: { hash: ADDRESS },
      token: {
        address_hash: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        symbol: 'USDC',
        decimals: '0x6',
      },
      total: { value: '1000', decimals: '6' },
    };
    const parsed = parseBlockscoutV2TokenTransfers(
      { items: [transfer], next_page_params: null },
      { ...opts, contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48' },
    );
    expect(parsed?.txs[0]?.token).toBeUndefined();
    const good = parseBlockscoutV2TokenTransfers(
      {
        items: [{ ...transfer, token: { ...transfer.token, decimals: '6' } }],
        next_page_params: null,
      },
      { ...opts, contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48' },
    );
    expect(good?.txs[0]?.token).toEqual({ symbol: 'USDC', decimals: 6 });
  });
});
