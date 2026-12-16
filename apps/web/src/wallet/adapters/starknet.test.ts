// @vitest-environment jsdom
// Starknet history adapter (payment-chain allowlist expansion,
// 2026-12-04): Starkscan keyless JSON-RPC starknet_getEvents.
// Fixtures are the probe's real records (probe-starknet.md,
// 2026-12-04): the ETH Transfer event for funded address X, the
// block timestamp, the rate-limit shape. No network calls.
import { describe, expect, it, vi } from 'vitest';
import {
  STARKNET_HISTORY_BLOCK_WINDOW,
  STARKNET_HISTORY_MAX_PAGES,
  STARKNET_HISTORY_RPC_URL,
  STARKNET_STRK_CONTRACT,
  STARKNET_TRANSFER_SELECTOR,
  createStarknetAdapter,
  parseStarknetBalance,
} from './starknet';
import { BROADCAST_DISABLED_MESSAGE, type FetchTransport } from './types';

// Funded address from the probe (57 hex chars — unpadded felt).
const X = '0x5dd3d2f4429af886cd1a3b08289dbcea99a294197e9eb43b0e0325b4b';
const Y = '0x453e6119f1535d73620152bcd4fb5822963c9cfa98e32fa32c032911b10d9b5';
const ETH_CONTRACT =
  '0x049d36570d4e46f48e99674bd3fcc84644ddd6b96f7c741b1562b82f9e004dc7';
const TX_OUT = '0x652368cd555527b191c95a9a16b13b0b21768210eb7f7816444f9330e6dbc50';
const TX_IN = '0x3d98dfb2112fa5cd0000000000000000000000000000000000000000000001';
const BLOCK = 18967379;
const BLOCK_TIMESTAMP_S = 1796365313;
const TIP = 18967459;
const VALUE_LOW = '0x1c8a6e7aba161aa';
// Exact u256 value of the probe event (low + high * 2^128, high 0).
const VALUE_BASE_UNITS = '128536103327195562';

function transferEvent(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    from_address: ETH_CONTRACT,
    transaction_hash: TX_OUT,
    block_number: BLOCK,
    block_hash: '0x605db68c7c6e72094b4bd9334e9b320fdbcfee4462737c4efa7f00569d79506',
    keys: [STARKNET_TRANSFER_SELECTOR, X, Y],
    data: [VALUE_LOW, '0x0'],
    event_index: 6,
    transaction_index: 0,
    ...overrides,
  };
}

interface StubHandlers {
  chainId?: unknown;
  blockNumber?: unknown;
  eventsOut?: unknown;
  eventsOutPage2?: unknown;
  eventsIn?: unknown;
  blockTimestamp?: unknown;
  eventsError?: unknown;
  balanceCall?: unknown;
  eventsPage?: (query: Record<string, unknown>) => unknown;
}

function starknetTransport(handlers: StubHandlers = {}): {
  transport: FetchTransport;
  calls: Array<{ method: string; params: unknown[] }>;
} {
  const calls: Array<{ method: string; params: unknown[] }> = [];
  const transport: FetchTransport = {
    request: vi.fn(async (url: string, init?: RequestInit) => {
      expect([
        STARKNET_HISTORY_RPC_URL,
        'https://starknet-rpc.publicnode.com',
      ]).toContain(url);
      const body = JSON.parse(String(init?.body ?? '{}')) as {
        method?: string;
        params?: unknown[];
      };
      const method = body.method ?? '';
      const params = body.params ?? [];
      calls.push({ method, params });
      if (method === 'starknet_chainId') {
        if (handlers.chainId instanceof Error) throw handlers.chainId;
        return handlers.chainId ?? { jsonrpc: '2.0', id: 1, result: '0x534e5f4d41494e' };
      }
      if (method === 'starknet_blockNumber') {
        if (handlers.blockNumber instanceof Error) throw handlers.blockNumber;
        // Live shape (verified 2026-12-04): a JSON number, not hex.
        return handlers.blockNumber ?? { jsonrpc: '2.0', id: 1, result: TIP };
      }
      if (method === 'starknet_getEvents') {
        if (handlers.eventsError instanceof Error) throw handlers.eventsError;
        const query = (params[0] ?? {}) as Record<string, unknown>;
        if (handlers.eventsPage) return handlers.eventsPage(query);
        const keys = (query['keys'] ?? []) as unknown[];
        const continuation = query['continuation_token'];
        // Nested-list keys (spec form): from=X is [[selector], [X]]
        // (two positions); to=X is [[selector], [], [X]] (three
        // positions, empty list = any sender). Flat forms are
        // rejected -32602 by Starkscan's upstream.
        const fromQuery =
          keys.length === 2 &&
          Array.isArray(keys[1]) &&
          (keys[1] as unknown[]).length > 0;
        if (typeof continuation === 'string' && continuation !== '') {
          return (
            handlers.eventsOutPage2 ?? {
              jsonrpc: '2.0',
              id: 1,
              result: { events: [], continuation_token: null },
            }
          );
        }
        if (fromQuery) {
          return (
            handlers.eventsOut ?? {
              jsonrpc: '2.0',
              id: 1,
              result: { events: [transferEvent()], continuation_token: null },
            }
          );
        }
        return (
          handlers.eventsIn ?? {
            jsonrpc: '2.0',
            id: 1,
            result: { events: [], continuation_token: null },
          }
        );
      }
      if (method === 'starknet_getBlockWithTxHashes') {
        if (handlers.blockTimestamp instanceof Error) throw handlers.blockTimestamp;
        return (
          handlers.blockTimestamp ?? {
            jsonrpc: '2.0',
            id: 1,
            result: { block_number: BLOCK, timestamp: BLOCK_TIMESTAMP_S, transactions: [] },
          }
        );
      }
      if (method === 'starknet_call') {
        if (handlers.balanceCall instanceof Error) throw handlers.balanceCall;
        return handlers.balanceCall ?? {
          jsonrpc: '2.0', id: 1, result: ['0x0', '0x0'],
        };
      }
      throw new Error(`unexpected method ${method}`);
    }),
  };
  return { transport, calls };
}

describe('createStarknetAdapter', () => {
  it('pins the probe-verified RPC URL, STRK contract and selector', () => {
    expect(STARKNET_HISTORY_RPC_URL).toBe('https://starkscan.co/rpc/v0_10/SN_MAIN');
    expect(STARKNET_STRK_CONTRACT).toBe(
      '0x04718f5a0fc34cc1af16a1cdee98ffb20c31f5cd61d6ab07201858f4287c938d',
    );
    expect(STARKNET_TRANSFER_SELECTOR).toBe(
      '0x99cd8bde557814842a3121e8ddfd433a539b8c9f14bf31ebf108d12e6196e9',
    );
    expect(STARKNET_HISTORY_BLOCK_WINDOW).toBe(100);
  });

  it('accepts a hex block number too (fallback for a hex-shaped tip)', async () => {
    const { transport } = starknetTransport({
      blockNumber: { jsonrpc: '2.0', id: 1, result: `0x${TIP.toString(16)}` },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getHistory?.(X, 10);
    expect(result?.status).toBe('ok');
  });

  it('reads native STRK history from the STRK contract (getHistory)', async () => {
    const { transport, calls } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent({ from_address: STARKNET_STRK_CONTRACT })],
          continuation_token: null,
        },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getHistory(X, 10);
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    const [tx] = result.data;
    expect(tx).toMatchObject({
      hash: TX_OUT,
      chain: 'starknet',
      networkId: 'starknet:SN_MAIN',
      direction: 'out',
      amountBaseUnits: VALUE_BASE_UNITS,
      counterparty: `0x${Y.slice(2).padStart(64, '0')}`,
      timestamp: BLOCK_TIMESTAMP_S * 1000,
      status: 'confirmed',
      explorerUrl: `https://starkscan.co/tx/${TX_OUT}`,
    });
    expect(tx?.token).toBeUndefined();
    // The STRK contract is the queried emitter; the window is the
    // latest 100 blocks from the live tip. Two queries per poll
    // (from=X then to=X); the first carries the window + chunk.
    const getEvents = calls.filter((call) => call.method === 'starknet_getEvents');
    expect(getEvents).toHaveLength(2);
    const query = getEvents[0]?.params[0] as Record<string, unknown>;
    expect(query['address']).toBe(STARKNET_STRK_CONTRACT);
    expect(query['from_block']).toEqual({ block_number: TIP - 99 });
    expect(query['to_block']).toEqual({ block_number: TIP });
    expect(query['chunk_size']).toBe(10);
    // Nested-list keys (spec form — flat forms are rejected -32602
    // by Starkscan's upstream, verified live 2026-12-04).
    expect(query['keys']).toEqual([[STARKNET_TRANSFER_SELECTOR], [X]]);
    const toQuery = getEvents[1]?.params[0] as Record<string, unknown>;
    expect(toQuery['keys']).toEqual([[STARKNET_TRANSFER_SELECTOR], [], [X]]);
  });

  it('reads token history per contract with the token field (getTokenHistory)', async () => {
    const { transport } = starknetTransport();
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    expect(result.data[0]).toMatchObject({
      hash: TX_OUT,
      direction: 'out',
      amountBaseUnits: VALUE_BASE_UNITS,
      token: { symbol: 'ETH', decimals: 18 },
    });
  });

  it('matches unpadded felts numerically (padded watched address)', async () => {
    const { transport } = starknetTransport();
    const adapter = createStarknetAdapter({ transport });
    const padded = `0x${X.slice(2).padStart(64, '0')}`;
    expect(padded).not.toBe(X);
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, padded, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    expect(result.data[0]?.direction).toBe('out');
  });

  it('reports incoming transfers and dedupes a self-transfer across both queries', async () => {
    const { transport } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent({ keys: [STARKNET_TRANSFER_SELECTOR, X, X] })],
          continuation_token: null,
        },
      },
      eventsIn: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent({ keys: [STARKNET_TRANSFER_SELECTOR, X, X] })],
          continuation_token: null,
        },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    // R46 (Lane D2): a self-transfer names no counterparty.
    expect(result.data[0]).toMatchObject({ direction: 'self', hash: TX_OUT, counterparty: null });
  });

  it('reports an incoming transfer with the sender as counterparty', async () => {
    const { transport } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: { events: [], continuation_token: null },
      },
      eventsIn: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent({ transaction_hash: TX_IN })],
          continuation_token: null,
        },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, Y, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    expect(result.data[0]).toMatchObject({
      hash: TX_IN,
      direction: 'in',
      counterparty: `0x${X.slice(2).padStart(64, '0')}`,
    });
  });

  it('pages with the continuation token until the limit is met', async () => {
    const { transport, calls } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent()],
          continuation_token: '18967395-78',
        },
      },
      eventsOutPage2: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent({ transaction_hash: TX_IN, event_index: 7 })],
          continuation_token: null,
        },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    expect(result.data).toHaveLength(2);
    // Newest first: both events share one block, so the higher
    // event_index (7, page 2) sorts before the lower (6, page 1).
    expect(result.data.map((tx) => tx.hash)).toEqual([TX_IN, TX_OUT]);
    // Two pages on the from-query, then the to-query (empty).
    const getEvents = calls.filter((call) => call.method === 'starknet_getEvents');
    expect(getEvents).toHaveLength(3);
    const second = getEvents[1]?.params[0] as Record<string, unknown>;
    expect(second['continuation_token']).toBe('18967395-78');
  });

  // Iter37: a repeated continuation token must settle as an honest
  // error, never page forever.
  it('errors instead of looping on a repeated continuation token', async () => {
    const { transport, calls } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent()],
          continuation_token: 'loop-1',
        },
      },
      eventsOutPage2: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [transferEvent({ transaction_hash: TX_IN, event_index: 7 })],
          continuation_token: 'loop-1',
        },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('error');
    const getEvents = calls.filter((call) => call.method === 'starknet_getEvents');
    expect(getEvents).toHaveLength(2);
  });

  // Iter37: endless duplicate pages hit the page cap and settle.
  it('errors at the page cap on endless duplicate pages', async () => {
    let page = 0;
    const { transport, calls } = starknetTransport({
      eventsPage: () => {
        page += 1;
        return {
          jsonrpc: '2.0',
          id: 1,
          result: {
            events: [transferEvent()],
            continuation_token: 'page-' + page,
          },
        };
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('error');
    const getEvents = calls.filter((call) => call.method === 'starknet_getEvents');
    expect(getEvents).toHaveLength(STARKNET_HISTORY_MAX_PAGES);
  });

  it('parses the u256 high limb and fetches one timestamp per block (cached)', async () => {
    const { transport, calls } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          events: [
            transferEvent({ data: ['0x0', '0x1'] }),
            transferEvent({ transaction_hash: TX_IN, event_index: 7, data: ['0x5', '0x0'] }),
          ],
          continuation_token: null,
        },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    // Newest first within the block: the '5' event (index 7) sorts
    // before the high-limb event (index 6).
    expect(result.data[0]?.amountBaseUnits).toBe('5');
    expect(result.data[1]?.amountBaseUnits).toBe('340282366920938463463374607431768211456');
    // Two events in one block: exactly one block-timestamp read.
    expect(calls.filter((call) => call.method === 'starknet_getBlockWithTxHashes')).toHaveLength(1);
  });

  it('returns an empty ok list when the address has no transfers in the window', async () => {
    const { transport } = starknetTransport({
      eventsOut: {
        jsonrpc: '2.0',
        id: 1,
        result: { events: [], continuation_token: null },
      },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getHistory(X, 10);
    expect(result).toEqual(
      expect.objectContaining({ status: 'ok', data: [] }),
    );
  });

  it('keeps timestamp null when the block read fails (never hides the transfer)', async () => {
    const { transport } = starknetTransport({
      blockTimestamp: new Error('boom'),
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('ok');
    if (result?.status !== 'ok') return;
    expect(result.data[0]?.timestamp).toBeNull();
  });

  it('rejects an invalid watched address and an invalid token contract', async () => {
    const { transport } = starknetTransport();
    const adapter = createStarknetAdapter({ transport });
    const badAddress = await adapter.getHistory('not-an-address', 10);
    expect(badAddress).toEqual({ status: 'error', reason: 'Invalid Starknet address' });
    const badContract = await adapter.getTokenHistory?.('not-a-contract', X, 10);
    expect(badContract).toEqual({ status: 'error', reason: 'Invalid Starknet token contract' });
  });

  it('reports an RPC error object instead of guessing', async () => {
    const { transport } = starknetTransport({
      eventsError: new Error('transport down'),
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getTokenHistory?.(ETH_CONTRACT, X, 10);
    expect(result?.status).toBe('error');
  });

  it('refuses a non-mainnet chain id (identity check)', async () => {
    const { transport } = starknetTransport({
      chainId: { jsonrpc: '2.0', id: 1, result: '0x534e5f5345504f4c4941' },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getHistory(X, 10);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('Network identity check failed');
    }
  });

  it('reads STRK balance via balanceOf u256; zero is genuine', async () => {
    expect(parseStarknetBalance({ result: ['0xdcfa9f289981a814980', '0x0'] }))
      .toBe('65221486302186411477376');
    expect(parseStarknetBalance({ result: ['0x0', '0x1'] }))
      .toBe('340282366920938463463374607431768211456');
    expect(parseStarknetBalance({ error: { message: 'no' } })).toBeNull();
    expect(parseStarknetBalance({ result: ['0x0'] })).toBeNull();
    const { transport } = starknetTransport({
      balanceCall: { jsonrpc: '2.0', id: 1, result: ['0x5f5e100', '0x0'] },
    });
    const adapter = createStarknetAdapter({ transport });
    const result = await adapter.getBalance(X);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('100000000');
      expect(result.data.decimals).toBe(18);
      expect(result.data.source).toBe('starknet-publicnode');
    }
  });

  it('leaves fee-quote and tx-inputs unavailable (never faked)', async () => {
    const { transport } = starknetTransport();
    const adapter = createStarknetAdapter({ transport });
    expect(await adapter.estimateFee()).toEqual(
      expect.objectContaining({ status: 'unavailable' }),
    );
    expect(await adapter.getTxInputs(X)).toEqual(
      expect.objectContaining({ status: 'unavailable' }),
    );
    await expect(adapter.broadcast({})).rejects.toThrow(BROADCAST_DISABLED_MESSAGE);
  });
});

describe('parseStarknetBalance — felt width bound (Iter41)', () => {
  it('refuses a felt wider than 64 hex digits', () => {
    expect(
      parseStarknetBalance({ result: ['0x' + 'f'.repeat(65), '0x0'] }),
    ).toBeNull();
    expect(parseStarknetBalance({ result: ['0x1', '0x0'] })).toBe('1');
  });
});
