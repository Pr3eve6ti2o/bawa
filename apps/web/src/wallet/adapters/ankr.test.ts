/**
 * Tests for the Ankr Advanced API history source (Base) —
 * payment-chain allowlist lane (2026-12-04), hands-on, 0 Sol calls.
 *
 * Fixtures are built from the Ankr docs' own example responses
 * (https://www.ankr.com/docs/advanced-api/query-methods/ and
 * https://www.ankr.com/docs/advanced-api/token-methods/) — no live
 * key, no demo key, no network. Live verification against a known
 * funded address on both chains is still owed (see ankr.ts header).
 */
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  ANKR_KEY_REJECTED_REASON,
  ANKR_MULTICHAIN_BASE,
  ANKR_NOT_CONFIGURED_REASON,
  ANKR_RATE_LIMIT_REASON,
  ankrApiKey,
  ankrBlockchainAlias,
  ankrEndpoint,
  buildTokenTransfersBody,
  buildTransactionsByAddressBody,
  fetchAnkrHistory,
  fetchAnkrHistoryPage,
  fetchAnkrTokenHistory,
  fetchAnkrTokenHistoryPage,
  parseAnkrNextPageToken,
  parseTokenTransfers,
  parseTransactionsByAddress,
} from './ankr';
import type { FetchTransport } from './types';

const ADDRESS = '0xa3dcd899c0f3832dfdfed9479a9d828c6a4eb2a7';
const OTHER = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const USDC_BASE = '0x833589fCD6eDb6E08f4c7C32D4f71b54bd029029';
const KNC_CONTRACT = '0xdefa4e8a7bcba345f687a2f1456f5edd9ce97202';

afterEach(() => {
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

describe('ankr key + alias', () => {
  it('reads VITE_ANKR_API_KEY', () => {
    vi.stubEnv('VITE_ANKR_API_KEY', 'tok123');
    expect(ankrApiKey()).toBe('tok123');
  });

  it('treats a missing or blank key as unset', () => {
    expect(ankrApiKey()).toBeNull();
    vi.stubEnv('VITE_ANKR_API_KEY', '   ');
    expect(ankrApiKey()).toBeNull();
  });

  it('maps the base alias and nothing else (BSC moved to NodeReal)', () => {
    expect(ankrBlockchainAlias('base')).toBe('base');
    expect(ankrBlockchainAlias('bsc')).toBeNull();
    expect(ankrBlockchainAlias('eth')).toBeNull();
    expect(ankrBlockchainAlias('sol')).toBeNull();
  });

  it('builds the multichain endpoint with the token as the path segment', () => {
    expect(ankrEndpoint('tok123')).toBe(
      `${ANKR_MULTICHAIN_BASE}/tok123`,
    );
  });

  it('names the setup in the not-configured reason', () => {
    expect(ANKR_NOT_CONFIGURED_REASON).toContain('Base history is not set up');
    expect(ANKR_NOT_CONFIGURED_REASON).not.toContain('VITE_');
  });
});

describe('ankr_getTransactionsByAddress request', () => {
  it('sends one address, the chain alias, descOrder and pageSize', () => {
    const body = buildTransactionsByAddressBody(ADDRESS, 'base', 10);
    expect(body).toMatchObject({
      jsonrpc: '2.0',
      method: 'ankr_getTransactionsByAddress',
      params: {
        address: ADDRESS,
        blockchain: ['base'],
        descOrder: true,
        pageSize: 10,
      },
    });
  });

  it('sends the base alias for Base', () => {
    const body = buildTransactionsByAddressBody(ADDRESS, 'base', 10);
    expect(
      (body.params as Record<string, unknown>).blockchain,
    ).toEqual(['base']);
  });

  it('carries a pageToken when one is given, and omits it otherwise (B2)', () => {
    const withToken = buildTransactionsByAddressBody(ADDRESS, 'base', 50, 'tok-page-2');
    expect((withToken.params as Record<string, unknown>).pageToken).toBe('tok-page-2');
    const withoutToken = buildTransactionsByAddressBody(ADDRESS, 'base', 50);
    expect((withoutToken.params as Record<string, unknown>).pageToken).toBeUndefined();
  });
});

describe('ankr_getTransactionsByAddress parser', () => {
  // Docs example shape: a USDC transfer whose `to` is the token
  // contract and whose native value is zero.
  const docsTx = {
    blockHash: '0x3f8a9c1d2e4b5a6c7d8e9f0a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0',
    blockNumber: '0x1f2a3b4',
    blockchain: 'base',
    from: ADDRESS,
    gas: '0x186a0',
    gasPrice: '0x12a05f200',
    gasUsed: '0x186a0',
    hash: '0x4a04db35cd6dfdf1b8fb00b6c4e5e6a3fb8cdfe51d4b28b2e8e9d5c6a4b3d2f1',
    input: '0xa9059cbb0000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e0000000000000000000000000000000000000000000000000000000000000001',
    nonce: '0x1',
    status: '0x1',
    timestamp: '0x3b9aca00',
    to: USDC_BASE,
    transactionIndex: '0x0',
    value: '0x0',
  };

  it('maps the docs example tx (zero native value, contract call) as an outgoing confirmed row', () => {
    const rows = parseTransactionsByAddress(
      { jsonrpc: '2.0', id: 1, result: { transactions: [docsTx] } },
      { address: ADDRESS.toLowerCase(), blockchain: 'base', chain: 'base', networkId: 'eip155:8453' },
    );
    expect(rows).toHaveLength(1);
    expect(rows?.[0]).toMatchObject({
      hash: docsTx.hash,
      direction: 'out',
      amountBaseUnits: '0',
      status: 'confirmed',
      timestamp: 1000000000000,
      counterparty: USDC_BASE,
      explorerUrl: null,
    });
  });

  it('maps an incoming native transfer with a hex value', () => {
    const rows = parseTransactionsByAddress(
      {
        jsonrpc: '2.0',
        id: 1,
        result: {
          transactions: [
            {
              ...docsTx,
              hash: '0x2222222222222222222222222222222222222222222222222222222222222222',
              from: OTHER,
              to: ADDRESS,
              value: '0x61321',
              input: '0x',
            },
          ],
        },
      },
      { address: ADDRESS.toLowerCase(), blockchain: 'base', chain: 'base', networkId: 'eip155:8453' },
    );
    expect(rows).toHaveLength(1);
    expect(rows?.[0]).toMatchObject({
      direction: 'in',
      amountBaseUnits: '398113',
      counterparty: OTHER,
    });
  });

  it('maps a failed tx and a contract creation', () => {
    const rows = parseTransactionsByAddress(
      {
        jsonrpc: '2.0',
        id: 1,
        result: {
          transactions: [
            { ...docsTx, status: '0x0' },
            {
              ...docsTx,
              hash: '0x3333333333333333333333333333333333333333333333333333333333333333',
              to: null,
              value: '0x1',
            },
          ],
        },
      },
      { address: ADDRESS.toLowerCase(), blockchain: 'base', chain: 'base', networkId: 'eip155:8453' },
    );
    expect(rows).toHaveLength(2);
    expect(rows?.[0]?.status).toBe('failed');
    expect(rows?.[1]).toMatchObject({
      direction: 'out',
      counterparty: null,
    });
  });

  it('builds the explorer link when an explorer base is given', () => {
    const rows = parseTransactionsByAddress(
      { jsonrpc: '2.0', id: 1, result: { transactions: [docsTx] } },
      {
        address: ADDRESS.toLowerCase(),
        blockchain: 'base',
        explorerBase: 'https://base.blockscout.com',
        chain: 'base',
        networkId: 'eip155:8453',
      },
    );
    expect(rows?.[0]?.explorerUrl).toBe(
      `https://base.blockscout.com/tx/${docsTx.hash}`,
    );
  });

  it('drops a tx where the address is in neither from nor to (token transfer seen as a contract call)', () => {
    const rows = parseTransactionsByAddress(
      {
        jsonrpc: '2.0',
        id: 1,
        result: {
          transactions: [
            { ...docsTx, from: OTHER, to: USDC_BASE, value: '0x0' },
            docsTx,
          ],
        },
      },
      { address: ADDRESS.toLowerCase(), blockchain: 'base', chain: 'base', networkId: 'eip155:8453' },
    );
    expect(rows).toHaveLength(1);
    expect(rows?.[0]?.hash).toBe(docsTx.hash);
  });

  it.each([
    ['missing result', { jsonrpc: '2.0', id: 1 }],
    ['non-array transactions', { result: { transactions: 'junk' } }],
    [
      'missing hash',
      { result: { transactions: [{ ...docsTx, hash: undefined }] } },
    ],
    [
      'missing from',
      { result: { transactions: [{ ...docsTx, from: undefined }] } },
    ],
    [
      'non-hex value',
      { result: { transactions: [{ ...docsTx, value: 'abc' }] } },
    ],
    [
      'non-record entry',
      { result: { transactions: ['junk'] } },
    ],
  ])('fails the whole page on %s', (_label, body) => {
    const rows = parseTransactionsByAddress(body, {
      address: ADDRESS.toLowerCase(),
      blockchain: 'base',
      chain: 'base',
      networkId: 'eip155:8453',
    });
    expect(rows).toBeNull();
  });
});

describe('ankr_getTokenTransfers request', () => {
  it('sends the address as an array, the chain alias, descOrder and pageSize', () => {
    const body = buildTokenTransfersBody(ADDRESS, 'base', 20);
    expect(body).toMatchObject({
      jsonrpc: '2.0',
      method: 'ankr_getTokenTransfers',
      params: {
        address: [ADDRESS],
        blockchain: ['base'],
        descOrder: true,
        pageSize: 20,
      },
    });
  });
});

describe('ankr_getTokenTransfers parser', () => {
  // Docs example shapes (KNC + BNBw on Ethereum; the fields are
  // chain-agnostic, so the fixtures use them verbatim).
  const knc = {
    blockHeight: 15112582,
    blockchain: 'base',
    contractAddress: KNC_CONTRACT,
    fromAddress: '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed',
    thumbnail: '',
    timestamp: 1511258315,
    toAddress: ADDRESS,
    tokenDecimals: 18,
    tokenName: 'Kyber Network Crystal',
    tokenSymbol: 'KNC',
    transactionHash:
      '0x55a34d5d25f9b5a9b5c6d0a5b0a1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9',
    value: '3420332',
    valueRawInteger: '3420332',
  };
  const bnbw = {
    blockHeight: 15112600,
    blockchain: 'base',
    contractAddress: '0xB8c77482e45F1F44dE1745F52C74426C631bDD52',
    fromAddress: '0x1f9840a85d5aF5bf1D1762F925BDADdC4201F984',
    thumbnail: '',
    timestamp: 1511258320,
    toAddress: ADDRESS,
    tokenDecimals: 18,
    tokenName: 'Binance Coin (Wormhole)',
    tokenSymbol: 'BNBw',
    transactionHash:
      '0x66b45e6e36f0a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5b6c',
    value: '21131181',
    valueRawInteger: '21131181',
  };

  it('keeps only the requested contract and maps token + units', () => {
    const rows = parseTokenTransfers(
      { jsonrpc: '2.0', id: 1, result: { transfers: [knc, bnbw] } },
      {
        address: ADDRESS.toLowerCase(),
        contract: KNC_CONTRACT.toLowerCase(),
        blockchain: 'base',
        chain: 'base',
        networkId: 'eip155:8453',
      },
    );
    expect(rows).toHaveLength(1);
    expect(rows?.[0]).toMatchObject({
      hash: knc.transactionHash,
      direction: 'in',
      amountBaseUnits: '3420332',
      timestamp: 1511258315000,
      status: 'confirmed',
      counterparty: knc.fromAddress,
      token: { symbol: 'KNC', decimals: 18 },
    });
  });

  it('prefers valueRawInteger, falls back to value when it is empty', () => {
    const rows = parseTokenTransfers(
      {
        jsonrpc: '2.0',
        id: 1,
        result: {
          transfers: [
            { ...knc, valueRawInteger: '999', value: '3420332' },
            { ...knc, transactionHash: '0x7777777777777777777777777777777777777777777777777777777777777777', valueRawInteger: '', value: '555' },
          ],
        },
      },
      {
        address: ADDRESS.toLowerCase(),
        contract: KNC_CONTRACT.toLowerCase(),
        blockchain: 'base',
        chain: 'base',
        networkId: 'eip155:8453',
      },
    );
    expect(rows).toHaveLength(2);
    expect(rows?.[0]?.amountBaseUnits).toBe('999');
    expect(rows?.[1]?.amountBaseUnits).toBe('555');
  });

  it('drops a transfer where the address is in neither party', () => {
    const rows = parseTokenTransfers(
      {
        jsonrpc: '2.0',
        id: 1,
        result: {
          transfers: [
            { ...knc, fromAddress: OTHER, toAddress: '0x000000000000000000000000000000000000dEaD' },
            knc,
          ],
        },
      },
      {
        address: ADDRESS.toLowerCase(),
        contract: KNC_CONTRACT.toLowerCase(),
        blockchain: 'base',
        chain: 'base',
        networkId: 'eip155:8453',
      },
    );
    expect(rows).toHaveLength(1);
  });

  it.each([
    ['missing result', { jsonrpc: '2.0', id: 1 }],
    ['non-array transfers', { result: { transfers: 'junk' } }],
    [
      'missing transactionHash',
      { result: { transfers: [{ ...knc, transactionHash: undefined }] } },
    ],
    [
      'missing contractAddress',
      { result: { transfers: [{ ...knc, contractAddress: undefined }] } },
    ],
    [
      'neither value field numeric',
      {
        result: {
          transfers: [{ ...knc, valueRawInteger: '', value: '1.5' }],
        },
      },
    ],
    ['non-record entry', { result: { transfers: ['junk'] } }],
  ])('fails the whole page on %s', (_label, body) => {
    const rows = parseTokenTransfers(body, {
      address: ADDRESS.toLowerCase(),
      contract: KNC_CONTRACT.toLowerCase(),
      blockchain: 'base',
      chain: 'base',
      networkId: 'eip155:8453',
    });
    expect(rows).toBeNull();
  });
});

describe('fetchAnkrHistory', () => {
  function mockTransport(body: unknown): FetchTransport {
    return {
      request: vi.fn(async () => body),
    } as unknown as FetchTransport;
  }

  const nativeBody = {
    jsonrpc: '2.0',
    id: 1,
    result: {
      transactions: [
        {
          from: OTHER,
          hash: '0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
          status: '0x1',
          timestamp: '0x3b9aca00',
          to: ADDRESS,
          value: '0x61321',
        },
      ],
    },
  };

  it('posts to the multichain endpoint and maps the response', async () => {
    const transport = mockTransport(nativeBody);
    const result = await fetchAnkrHistory(
      'tok123',
      'base',
      ADDRESS,
      10,
      'base',
      'eip155:8453',
      transport,
    );
    expect(transport.request).toHaveBeenCalledWith(
      'https://rpc.ankr.com/multichain/tok123',
      expect.objectContaining({
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
      }),
      10000,
    );
    const init = (
      transport.request as unknown as { mock: { calls: unknown[][] } }
    ).mock.calls[0]?.[1] as { body: string };
    const sent = JSON.parse(init.body) as Record<string, unknown>;
    expect(sent).toMatchObject({
      method: 'ankr_getTransactionsByAddress',
    });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '398113',
      });
    }
  });

  it('maps a 429 to the rate-limit reason (retryable, poll is the retry loop)', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => {
        throw new Error('HTTP 429 https://rpc.ankr.com/multichain/tok123');
      }),
    } as unknown as FetchTransport;
    const result = await fetchAnkrHistory('tok123', 'base', ADDRESS, 10, 'base', 'eip155:8453', transport);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toBe(ANKR_RATE_LIMIT_REASON);
  });

  it('maps a 401 to the key-rejected reason', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => {
        throw new Error('HTTP 401 https://rpc.ankr.com/multichain/tok123');
      }),
    } as unknown as FetchTransport;
    const result = await fetchAnkrHistory('tok123', 'base', ADDRESS, 10, 'base', 'eip155:8453', transport);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toBe(ANKR_KEY_REJECTED_REASON);
  });

  it('surfaces a JSON-RPC error object with its code and message', async () => {
    const transport = mockTransport({
      jsonrpc: '2.0',
      id: 1,
      error: { code: -32602, message: 'Invalid params: address' },
    });
    const result = await fetchAnkrHistory('tok123', 'base', ADDRESS, 10, 'base', 'eip155:8453', transport);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('-32602');
      expect(result.reason).toContain('Invalid params');
    }
  });

  it('errors on a malformed page', async () => {
    const transport = mockTransport({ result: { transactions: 'junk' } });
    const result = await fetchAnkrHistory('tok123', 'base', ADDRESS, 10, 'base', 'eip155:8453', transport);
    expect(result.status).toBe('error');
  });
});

describe('fetchAnkrTokenHistory', () => {
  it('posts the token-transfers method and filters by contract', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        jsonrpc: '2.0',
        id: 1,
        result: {
          transfers: [
            {
              blockHeight: 15112582,
              blockchain: 'base',
              contractAddress: KNC_CONTRACT,
              fromAddress: OTHER,
              timestamp: 1511258315,
              toAddress: ADDRESS,
              tokenDecimals: 18,
              tokenName: 'Kyber Network Crystal',
              tokenSymbol: 'KNC',
              transactionHash:
                '0x55a34d5d25f9b5a9b5c6d0a5b0a1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9',
              value: '3420332',
              valueRawInteger: '3420332',
            },
          ],
        },
      })),
    } as unknown as FetchTransport;
    const result = await fetchAnkrTokenHistory(
      'tok123',
      'base',
      KNC_CONTRACT,
      ADDRESS,
      20,
      'base',
      'eip155:8453',
      transport,
    );
    const init = (
      transport.request as unknown as { mock: { calls: unknown[][] } }
    ).mock.calls[0]?.[1] as { body: string };
    const sent = JSON.parse(init.body) as Record<string, unknown>;
    expect(sent).toMatchObject({ method: 'ankr_getTokenTransfers' });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        amountBaseUnits: '3420332',
        token: { symbol: 'KNC', decimals: 18 },
      });
    }
  });
});

describe('Ankr pagination (B2)', () => {
  it('reads nextPageToken from the response, null when absent', () => {
    expect(
      parseAnkrNextPageToken({ result: { transactions: [], nextPageToken: 'tok-2' } }),
    ).toBe('tok-2');
    expect(parseAnkrNextPageToken({ result: { transactions: [] } })).toBeNull();
    expect(
      parseAnkrNextPageToken({ result: { transactions: [], nextPageToken: '' } }),
    ).toBeNull();
    expect(parseAnkrNextPageToken({ result: { transactions: [], nextPageToken: 7 } })).toBeNull();
    expect(parseAnkrNextPageToken({})).toBeNull();
  });

  it('carries a pageToken on the token-transfers body when one is given', () => {
    const body = buildTokenTransfersBody(ADDRESS, 'base', 50, 'tok-page-2');
    expect((body.params as Record<string, unknown>).pageToken).toBe('tok-page-2');
    expect(
      (buildTokenTransfersBody(ADDRESS, 'base', 50).params as Record<string, unknown>).pageToken,
    ).toBeUndefined();
  });

  it('fetchAnkrHistoryPage returns the page rows plus the next cursor', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        jsonrpc: '2.0',
        id: 1,
        result: {
          transactions: [
            {
              from: OTHER,
              hash: '0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
              status: '0x1',
              timestamp: '0x3b9aca00',
              to: ADDRESS,
              value: '0x61321',
            },
          ],
          nextPageToken: 'tok-2',
        },
      })),
    } as unknown as FetchTransport;
    const page = await fetchAnkrHistoryPage(
      'tok123',
      'base',
      ADDRESS,
      50,
      'base',
      'eip155:8453',
      transport,
    );
    expect(page.status).toBe('ok');
    if (page.status === 'ok') {
      expect(page.data.txs).toHaveLength(1);
      expect(page.data.txs[0]).toMatchObject({ direction: 'in', amountBaseUnits: '398113' });
      expect(page.data.nextCursor).toBe('tok-2');
    }
  });

  it('fetchAnkrHistoryPage sends the given pageToken and reports null at the last page', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        jsonrpc: '2.0',
        id: 1,
        result: { transactions: [] },
      })),
    } as unknown as FetchTransport;
    const page = await fetchAnkrHistoryPage(
      'tok123',
      'base',
      ADDRESS,
      50,
      'base',
      'eip155:8453',
      transport,
      undefined,
      'tok-2',
    );
    const init = (
      transport.request as unknown as { mock: { calls: unknown[][] } }
    ).mock.calls[0]?.[1] as { body: string };
    const sent = JSON.parse(init.body) as Record<string, unknown>;
    expect((sent.params as Record<string, unknown>).pageToken).toBe('tok-2');
    expect(page.status).toBe('ok');
    if (page.status === 'ok') {
      expect(page.data.txs).toHaveLength(0);
      expect(page.data.nextCursor).toBeNull();
    }
  });

  it('fetchAnkrTokenHistoryPage returns token rows plus the next cursor', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        jsonrpc: '2.0',
        id: 1,
        result: {
          transfers: [
            {
              blockHeight: 15112582,
              blockchain: 'base',
              contractAddress: KNC_CONTRACT,
              fromAddress: OTHER,
              timestamp: 1511258315,
              toAddress: ADDRESS,
              tokenDecimals: 18,
              tokenName: 'Kyber Network Crystal',
              tokenSymbol: 'KNC',
              transactionHash:
                '0x55a34d5d25f9b5a9b5c6d0a5b0a1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9',
              value: '3420332',
              valueRawInteger: '3420332',
            },
          ],
          nextPageToken: 'tok-3',
        },
      })),
    } as unknown as FetchTransport;
    const page = await fetchAnkrTokenHistoryPage(
      'tok123',
      'base',
      KNC_CONTRACT,
      ADDRESS,
      50,
      'base',
      'eip155:8453',
      transport,
    );
    expect(page.status).toBe('ok');
    if (page.status === 'ok') {
      expect(page.data.txs).toHaveLength(1);
      expect(page.data.nextCursor).toBe('tok-3');
    }
  });
});

describe('Iter43 history shape bounds', () => {
  it('drops token info for out-of-range decimals and refuses oversized pages', () => {
    const row = {
      blockchain: 'base',
      contractAddress: KNC_CONTRACT,
      fromAddress: '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed',
      timestamp: 1511258315,
      toAddress: ADDRESS,
      tokenDecimals: 999,
      tokenSymbol: 'KNC',
      transactionHash: '0xabc',
      value: '100',
      valueRawInteger: '100',
    };
    const opts = {
      address: ADDRESS.toLowerCase(),
      contract: KNC_CONTRACT.toLowerCase(),
      blockchain: 'base' as const,
      chain: 'base' as const,
      networkId: 'eip155:8453',
    };
    const rows = parseTokenTransfers(
      { result: { transfers: [row] } },
      opts,
    );
    expect(rows?.[0]?.token).toBeUndefined();
    expect(
      parseTokenTransfers(
        { result: { transfers: Array.from({ length: 10001 }, () => row) } },
        opts,
      ),
    ).toBeNull();
    const future = parseTokenTransfers(
      { result: { transfers: [{ ...row, tokenDecimals: 18, timestamp: 9999999999 }] } },
      opts,
    );
    expect(future?.[0]?.timestamp).toBeNull();
  });
});
