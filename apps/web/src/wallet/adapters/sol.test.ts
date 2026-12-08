import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  SOL_LAMPORTS_PER_SIGNATURE,
  SOL_TOKEN_ACCOUNT_SIZE,
  createSolanaAdapter,
  fetchSolanaAccountExists,
  fetchSolanaMinimumBalanceForRentExemption,
} from './sol';
import { BROADCAST_DISABLED_MESSAGE, type FetchTransport } from './types';

// System program address: valid base58, holds 1 lamport on mainnet.
const ADDRESS = '11111111111111111111111111111111';

// A real recent blockhash (PublicNode, 2026-11-24): 32 bytes base58.
const BLOCKHASH = 'FyuXxRoUgru9MrwnmRkfFzZiyZ5WR4JePH98mcqPpgHM';

function solTransport(handlers: {
  getBalance?: unknown;
  getHealth?: unknown;
  getGenesisHash?: unknown;
  getSignaturesForAddress?: unknown;
  getTransaction?: Record<string, unknown>;
  getLatestBlockhash?: unknown;
  getAccountInfo?: unknown;
  getMinimumBalanceForRentExemption?: unknown;
}): FetchTransport {
  return {
    request: vi.fn(async (_url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as {
        method?: string;
        params?: unknown[];
      };
      if (body.method === 'getBalance') {
        if (handlers.getBalance instanceof Error) throw handlers.getBalance;
        return handlers.getBalance;
      }
      if (body.method === 'getHealth') {
        if (handlers.getHealth instanceof Error) throw handlers.getHealth;
        return handlers.getHealth;
      }
      if (body.method === 'getGenesisHash') {
        if (handlers.getGenesisHash instanceof Error) {
          throw handlers.getGenesisHash;
        }
        // Mainnet by default: a test that does not care about chain
        // identity gets the mainnet hash, as the live RPC answers.
        return (
          handlers.getGenesisHash ?? {
            jsonrpc: '2.0',
            id: 2,
            result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d',
          }
        );
      }
      if (body.method === 'getLatestBlockhash') {
        if (handlers.getLatestBlockhash instanceof Error) {
          throw handlers.getLatestBlockhash;
        }
        return handlers.getLatestBlockhash;
      }
      if (body.method === 'getAccountInfo') {
        if (handlers.getAccountInfo instanceof Error) {
          throw handlers.getAccountInfo;
        }
        return handlers.getAccountInfo;
      }
      if (body.method === 'getMinimumBalanceForRentExemption') {
        if (handlers.getMinimumBalanceForRentExemption instanceof Error) {
          throw handlers.getMinimumBalanceForRentExemption;
        }
        return handlers.getMinimumBalanceForRentExemption;
      }
      if (body.method === 'getSignaturesForAddress') {
        if (handlers.getSignaturesForAddress instanceof Error) {
          throw handlers.getSignaturesForAddress;
        }
        return handlers.getSignaturesForAddress;
      }
      if (body.method === 'getTransaction') {
        const signature = String(body.params?.[0] ?? '');
        const response = handlers.getTransaction?.[signature];
        if (response instanceof Error) throw response;
        if (response === undefined) {
          throw new Error(`unexpected getTransaction ${signature}`);
        }
        return response;
      }
      throw new Error(`unexpected method ${body.method ?? ''}`);
    }),
  };
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('solana adapter — balance', () => {
  it('returns the exact lamport string with decimals 9', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 123456789 } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('123456789');
      expect(result.data.decimals).toBe(9);
      expect(result.data.networkId).toBe('solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp');
      expect(result.data.chain).toBe('sol');
    }
  });

  it('reports an exact zero, not an error', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 0 } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });

  // L-34: a u64 lamport value above MAX_SAFE_INTEGER is already
  // rounded by JSON parsing — stringifying the double would report
  // a wrong balance, so the adapter errors instead of guessing.
  // (MAX_SAFE_INTEGER + 2 is the double 9007199254740992 at runtime.)
  it('errors when the lamport number exceeds safe-integer precision', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: Number.MAX_SAFE_INTEGER + 2 } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('safe-integer precision');
    }
  });

  it('errors on a non-numeric string balance (1A-F44)', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 'not-a-number' } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
  });

  it('uses a string lamport value verbatim, exactly', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: '9007199254740993' } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('9007199254740993');
    }
  });

  it('errors on a negative balance (1A-F44)', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: -5 } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
  });

  it('accepts a digits-only string balance (1A-F44)', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: '123' } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('123');
  });

  it('errors on a non-numeric string lamport value', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: '12.5' } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
  });

  // L-34: the address check is now the shared 32-byte decode, not
  // a length + alphabet guess — 43 base58 chars decode to 43 bytes
  // and are not an address, though the old check accepted them.
  it('rejects a base58 string that does not decode to 32 bytes', async () => {
    const adapter = createSolanaAdapter({ transport: solTransport({}) });
    const result = await adapter.getBalance('1'.repeat(43));
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('Invalid Solana address');
    }
  });

  it('rejects an invalid address', async () => {
    const adapter = createSolanaAdapter({ transport: solTransport({}) });
    const result = await adapter.getBalance('not-an-address!!');
    expect(result.status).toBe('error');
  });

  // Lane B L5: a devnet RPC answering getHealth 'ok' is refused by
  // the genesis pin (live devnet genesis hash, probed 2026-12-08).
  it('refuses a devnet RPC whose genesis hash is not mainnet', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getGenesisHash: {
        jsonrpc: '2.0',
        id: 2,
        result: 'EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG',
      },
      getBalance: {
        jsonrpc: '2.0',
        id: 1,
        result: { context: { slot: 1 }, value: 123456789 },
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('genesis hash is not mainnet');
    }
  });

  it('errors when getHealth does not return ok', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'behind' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 1 } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('getHealth');
    }
  });

  it('errors when the RPC returns an error object', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, error: { code: -32602, message: 'Invalid param' } },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('Invalid param');
    }
  });

  it('checks getHealth once per adapter instance', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 5 } },
    });
    const adapter = createSolanaAdapter({ transport });
    await adapter.getBalance(ADDRESS);
    await adapter.getBalance(ADDRESS);
    const calls = (transport.request as ReturnType<typeof vi.fn>).mock.calls;
    const healthCalls = calls.filter((call) =>
      String(call[1]?.body ?? '').includes('getHealth'),
    );
    expect(healthCalls).toHaveLength(1);
  });

  it('posts to solana-rpc.publicnode.com by default (token gaps, item 1)', async () => {
    // api.mainnet-beta.solana.com 403s browser requests ("Access
    // forbidden", re-confirmed 2026-11-22); Lane 1 (token gaps) probed
    // solana-rpc.publicnode.com in-page: 200, getBalance 2368210
    // lamports for 4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM.
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 5 } },
    });
    const adapter = createSolanaAdapter({ transport });
    await adapter.getBalance(ADDRESS);
    const calls = (transport.request as ReturnType<typeof vi.fn>).mock.calls;
    expect(calls.length).toBeGreaterThan(0);
    for (const call of calls) {
      expect(call[0]).toBe('https://solana-rpc.publicnode.com');
    }
  });

  it('falls back to the solana.publicnode.com backup when publicnode throws', async () => {
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as { method?: string };
      if (url === 'https://solana-rpc.publicnode.com') {
        throw new Error('Network error: publicnode unreachable');
      }
      if (url === 'https://solana.publicnode.com') {
        if (body.method === 'getHealth') return { jsonrpc: '2.0', id: 2, result: 'ok' };
        if (body.method === 'getGenesisHash') return { jsonrpc: '2.0', id: 2, result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d' };
        if (body.method === 'getBalance') {
          return { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 2368210 } };
        }
      }
      throw new Error(`unexpected url ${url}`);
    });
    const adapter = createSolanaAdapter({ transport: { request } });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('2368210');
      expect(result.data.source).toBe('solana-publicnode-alt');
    }
  });

  it('falls back to the solana.publicnode.com backup when publicnode returns an error object', async () => {
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as { method?: string };
      if (url === 'https://solana-rpc.publicnode.com') {
        return { jsonrpc: '2.0', id: 1, error: { code: -32000, message: 'Access forbidden' } };
      }
      if (url === 'https://solana.publicnode.com') {
        if (body.method === 'getHealth') return { jsonrpc: '2.0', id: 2, result: 'ok' };
        if (body.method === 'getGenesisHash') return { jsonrpc: '2.0', id: 2, result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d' };
        if (body.method === 'getBalance') {
          return { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 7 } };
        }
      }
      throw new Error(`unexpected url ${url}`);
    });
    const adapter = createSolanaAdapter({ transport: { request } });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('7');
  });

  it('errors when both Solana RPCs fail', async () => {
    const request = vi.fn(async () => {
      throw new Error('Network error: all Solana RPCs unreachable');
    });
    const adapter = createSolanaAdapter({ transport: { request } });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
  });
});

describe('solana adapter — devnet overrides (2026-12-08 extension)', () => {
  // Live devnet genesis hash, probed on api.devnet.solana.com
  // 2026-12-08. The network id is its first 32 chars — the same
  // convention as mainnet.
  const DEVNET_GENESIS = 'EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG';
  const DEVNET_NETWORK_ID = 'solana:EtWTRABZaYq6iMfeYKouRu166VU2xqa1';

  it('accepts the devnet genesis hash and reports the devnet network id', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getGenesisHash: { jsonrpc: '2.0', id: 2, result: DEVNET_GENESIS },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 123456789 } },
    });
    const adapter = createSolanaAdapter({
      transport,
      networkId: DEVNET_NETWORK_ID,
      expectedGenesisHash: DEVNET_GENESIS,
      explorerBaseUrl: 'https://explorer.solana.com',
    });
    expect(adapter.networkId).toBe(DEVNET_NETWORK_ID);
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.networkId).toBe(DEVNET_NETWORK_ID);
      expect(result.data.valueBaseUnits).toBe('123456789');
    }
  });

  it('refuses a mainnet RPC when the devnet hash is pinned', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getGenesisHash: { jsonrpc: '2.0', id: 2, result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d' },
      getBalance: { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 1 } },
    });
    const adapter = createSolanaAdapter({
      transport,
      networkId: DEVNET_NETWORK_ID,
      expectedGenesisHash: DEVNET_GENESIS,
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('genesis hash is not devnet');
    }
  });

  it('history links point at the devnet explorer', async () => {
    const SIG = 'sig-devnet-1111111111111111111111111111111111111111111111111111111';
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getGenesisHash: { jsonrpc: '2.0', id: 2, result: DEVNET_GENESIS },
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [{ signature: SIG, slot: 100, blockTime: 1795392000, confirmationStatus: 'finalized', err: null }],
      },
      getTransaction: {
        [SIG]: {
          jsonrpc: '2.0',
          id: 1,
          result: {
            blockTime: 1795392000,
            meta: { err: null, fee: 5000, preBalances: [5000000, 1000000], postBalances: [4995000, 1500000] },
            transaction: {
              message: {
                accountKeys: [{ pubkey: 'Other111111111111111111111111111111111111' }, { pubkey: ADDRESS }],
              },
            },
          },
        },
      },
    });
    const adapter = createSolanaAdapter({
      transport,
      networkId: DEVNET_NETWORK_ID,
      expectedGenesisHash: DEVNET_GENESIS,
      explorerBaseUrl: 'https://explorer.solana.com',
    });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]?.explorerUrl).toBe(
        `https://explorer.solana.com/tx/${SIG}?cluster=devnet`,
      );
      expect(result.data[0]?.networkId).toBe(DEVNET_NETWORK_ID);
    }
  });
});

describe('solana adapter — fee and tx inputs (expansion Lane SOL)', () => {
  it('quotes the 5,000-lamport base fee for one signature', async () => {
    const adapter = createSolanaAdapter({ transport: solTransport({}) });
    const fee = await adapter.estimateFee();
    expect(fee.status).toBe('ok');
    if (fee.status === 'ok') {
      expect(fee.data.feeBaseUnits).toBe(String(SOL_LAMPORTS_PER_SIGNATURE));
      expect(fee.data.feeBaseUnits).toBe('5000');
      expect(fee.data.unit).toBe('lamports');
    }
  });

  it('returns the live recent blockhash as tx inputs', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getLatestBlockhash: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          context: { slot: 1 },
          value: { blockhash: BLOCKHASH, lastValidBlockHeight: 1 },
        },
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const inputs = await adapter.getTxInputs(ADDRESS);
    expect(inputs.status).toBe('ok');
    if (inputs.status === 'ok') {
      expect(inputs.data).toEqual({ kind: 'blockhash', blockhash: BLOCKHASH });
    }
  });

  it('errors when the blockhash response is unusable', async () => {
    const transport = solTransport({
      getHealth: { jsonrpc: '2.0', id: 2, result: 'ok' },
      getLatestBlockhash: {
        jsonrpc: '2.0',
        id: 1,
        result: { context: { slot: 1 }, value: {} },
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const inputs = await adapter.getTxInputs(ADDRESS);
    expect(inputs.status).toBe('error');
  });

  it('always throws the broadcast-disabled message', async () => {
    const adapter = createSolanaAdapter({ transport: solTransport({}) });
    await expect(adapter.broadcast({})).rejects.toThrow(BROADCAST_DISABLED_MESSAGE);
  });
});

describe('solana account helpers (expansion Lane SOL)', () => {
  it('reports an existing account from getAccountInfo', async () => {
    const transport = solTransport({
      getAccountInfo: {
        jsonrpc: '2.0',
        id: 1,
        result: {
          context: { slot: 1 },
          value: { lamports: 1, owner: ADDRESS, executable: false, rentEpoch: 1 },
        },
      },
    });
    await expect(
      fetchSolanaAccountExists(ADDRESS, { transport }),
    ).resolves.toBe(true);
  });

  it('reports a missing account when getAccountInfo returns null', async () => {
    const transport = solTransport({
      getAccountInfo: {
        jsonrpc: '2.0',
        id: 1,
        result: { context: { slot: 1 }, value: null },
      },
    });
    await expect(
      fetchSolanaAccountExists(ADDRESS, { transport }),
    ).resolves.toBe(false);
  });

  it('throws when the account check fails — a missing answer is not proof of absence', async () => {
    const transport = solTransport({
      getAccountInfo: new Error('Network error: all Solana RPCs unreachable'),
    });
    await expect(fetchSolanaAccountExists(ADDRESS, { transport })).rejects.toThrow();
  });

  it('returns the live rent-exempt minimum for a token account', async () => {
    const transport = solTransport({
      getMinimumBalanceForRentExemption: {
        jsonrpc: '2.0',
        id: 1,
        result: 1488440,
      },
    });
    await expect(
      fetchSolanaMinimumBalanceForRentExemption(SOL_TOKEN_ACCOUNT_SIZE, {
        transport,
      }),
    ).resolves.toBe(1488440);
  });

  it('throws on an unusable rent-exemption response', async () => {
    const transport = solTransport({
      getMinimumBalanceForRentExemption: {
        jsonrpc: '2.0',
        id: 1,
        result: 'not-a-number',
      },
    });
    await expect(
      fetchSolanaMinimumBalanceForRentExemption(SOL_TOKEN_ACCOUNT_SIZE, {
        transport,
      }),
    ).rejects.toThrow();
  });
});

describe('solana adapter — custom RPC list (UI/UX fixes, item 19)', () => {
  it('walks a resolver-supplied list until an endpoint answers', async () => {
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as { method?: string };
      if (url === 'https://first.invalid' || url === 'https://second.invalid') {
        throw new Error(`Network error: ${url} unreachable`);
      }
      if (url === 'https://third.invalid') {
        if (body.method === 'getHealth') return { jsonrpc: '2.0', id: 2, result: 'ok' };
        if (body.method === 'getGenesisHash') return { jsonrpc: '2.0', id: 2, result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d' };
        if (body.method === 'getBalance') {
          return { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 99 } };
        }
      }
      throw new Error(`unexpected url ${url}`);
    });
    const adapter = createSolanaAdapter({
      transport: { request },
      rpcUrls: [
        'https://first.invalid',
        'https://second.invalid',
        'https://third.invalid',
      ],
    });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('99');
      expect(result.data.source).toBe('third.invalid');
    }
  });

  it('re-reads a resolver-supplied list on every call', async () => {
    const request = vi.fn(async (url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as { method?: string };
      if (body.method === 'getHealth') return { jsonrpc: '2.0', id: 2, result: 'ok' };
      if (body.method === 'getGenesisHash') {
        return { jsonrpc: '2.0', id: 2, result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d' };
      }
      if (body.method === 'getBalance') {
        return { jsonrpc: '2.0', id: 1, result: { context: { slot: 1 }, value: 5 } };
      }
      throw new Error(`unexpected url ${url}`);
    });
    let urls = ['https://first.invalid'];
    const adapter = createSolanaAdapter({
      transport: { request },
      rpcUrls: () => urls,
    });
    await adapter.getBalance(ADDRESS);
    urls = ['https://second.invalid'];
    await adapter.getBalance(ADDRESS);
    const calls = request.mock.calls;
    expect(calls.some((call) => call[0] === 'https://first.invalid')).toBe(true);
    expect(calls.some((call) => call[0] === 'https://second.invalid')).toBe(true);
  });
});

describe('solana adapter — history', () => {
  // Lane C, item 16: history via JSON-RPC getSignaturesForAddress +
  // getTransaction (jsonParsed). Direction and amount come from the
  // address's pre/post balance delta in the transaction's meta.
  const HEALTH = { jsonrpc: '2.0', id: 2, result: 'ok' };
  const SIG_IN = 'sig-in-1111111111111111111111111111111111111111111111111111111111';
  const SIG_OUT = 'sig-out-2222222222222222222222222222222222222222222222222222222222';
  const SIG_FAIL = 'sig-fail-3333333333333333333333333333333333333333333333333333333333';

  function txFixture(pre: number, post: number, err: unknown = null) {
    return {
      jsonrpc: '2.0',
      id: 1,
      result: {
        blockTime: 1795392000,
        meta: { err, fee: 5000, preBalances: [5000000, pre], postBalances: [4995000, post] },
        transaction: {
          message: {
            accountKeys: [{ pubkey: 'Other111111111111111111111111111111111111' }, { pubkey: ADDRESS }],
          },
        },
      },
    };
  }

  it('reads direction and amount from the balance delta, newest first', async () => {
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          { signature: SIG_IN, slot: 100, blockTime: 1795392000, confirmationStatus: 'finalized', err: null },
          { signature: SIG_OUT, slot: 99, blockTime: 1795391000, confirmationStatus: 'finalized', err: null },
        ],
      },
      getTransaction: {
        [SIG_IN]: txFixture(1000000, 1500000),
        [SIG_OUT]: txFixture(1500000, 1000000),
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(2);
      expect(result.data[0]).toMatchObject({
        hash: SIG_IN,
        chain: 'sol',
        direction: 'in',
        amountBaseUnits: '500000',
        // L-34: the other account's balance fell (the fee) — it is
        // the only opposite move, so it names the counterparty.
        counterparty: 'Other111111111111111111111111111111111111',
        timestamp: 1795392000 * 1000,
        status: 'confirmed',
        explorerUrl: `https://explorer.solana.com/tx/${SIG_IN}`,
      });
      expect(result.data[1]).toMatchObject({
        hash: SIG_OUT,
        direction: 'out',
        amountBaseUnits: '500000',
        // L-34: no account's balance rose — the fixture models no
        // recipient, so the row honestly stays null rather than
        // naming the fee-paying account.
        counterparty: null,
      });
    }
  });

  // L-34: a three-account transfer names the sender (in) and the
  // recipient (out) from the largest opposite balance move; a
  // bystander whose balance did not move is never named.
  it('names the counterparty from the largest opposite balance move', async () => {
    const SENDER = 'Sender11111111111111111111111111111111111';
    const RECIPIENT = 'Recipient11111111111111111111111111111111';
    const BYSTANDER = 'Bystander1111111111111111111111111111111';
    const threeWay = (
      keys: string[],
      pre: number[],
      post: number[],
    ) => ({
      jsonrpc: '2.0',
      id: 1,
      result: {
        blockTime: 1795392000,
        meta: { err: null, fee: 5000, preBalances: pre, postBalances: post },
        transaction: {
          message: {
            accountKeys: keys.map((pubkey) => ({ pubkey })),
          },
        },
      },
    });
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          { signature: SIG_IN, slot: 100, blockTime: 1795392000, confirmationStatus: 'finalized', err: null },
          { signature: SIG_OUT, slot: 99, blockTime: 1795391000, confirmationStatus: 'finalized', err: null },
        ],
      },
      getTransaction: {
        // In: sender -505,000 (500,000 + fee), ours +500,000.
        [SIG_IN]: threeWay(
          [SENDER, ADDRESS, BYSTANDER],
          [2000000, 1000000, 7000000],
          [1495000, 1500000, 7000000],
        ),
        // Out: ours -505,000 (500,000 + fee), recipient +500,000.
        [SIG_OUT]: threeWay(
          [RECIPIENT, ADDRESS, BYSTANDER],
          [1000000, 1505000, 7000000],
          [1500000, 1000000, 7000000],
        ),
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(2);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '500000',
        counterparty: SENDER,
      });
      expect(result.data[1]).toMatchObject({
        direction: 'out',
        // Our delta is 505,000: 500,000 sent plus the 5,000 fee we
        // paid — the amount is the raw delta, as before.
        amountBaseUnits: '505000',
        counterparty: RECIPIENT,
      });
    }
  });

  it('marks a failed transaction failed', async () => {
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          { signature: SIG_IN, slot: 100, blockTime: 1795392000, confirmationStatus: 'finalized', err: null },
        ],
      },
      getTransaction: {
        [SIG_IN]: txFixture(1000000, 1000000, { InstructionError: [0, 'Custom'] }),
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'self',
        amountBaseUnits: '0',
        status: 'failed',
      });
    }
  });

  it('returns an empty list for an address with no signatures', async () => {
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: { jsonrpc: '2.0', id: 1, result: [] },
      getTransaction: {},
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result).toMatchObject({ status: 'ok', data: [] });
  });

  // Lane B V2: an SPL transfer renders the token leg, not the SOL
  // dust delta (here the SOL balance only drops by the 5,000-lamport
  // fee while 24 USDC arrive).
  it('renders an SPL transfer as the token leg, not the SOL dust delta', async () => {
    const USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
    const tokenTx = {
      jsonrpc: '2.0',
      id: 1,
      result: {
        blockTime: 1795392000,
        meta: {
          err: null,
          fee: 5000,
          preBalances: [5000000, 1000000],
          postBalances: [4995000, 995000],
          preTokenBalances: [
            {
              accountIndex: 1,
              mint: USDC_MINT,
              owner: ADDRESS,
              uiTokenAmount: { amount: '1000000', decimals: 6 },
            },
          ],
          postTokenBalances: [
            {
              accountIndex: 1,
              mint: USDC_MINT,
              owner: ADDRESS,
              uiTokenAmount: { amount: '25000000', decimals: 6 },
            },
          ],
        },
        transaction: {
          message: {
            accountKeys: [
              { pubkey: 'Other111111111111111111111111111111111111' },
              { pubkey: ADDRESS },
            ],
          },
        },
      },
    };
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          {
            signature: SIG_IN,
            slot: 100,
            blockTime: 1795392000,
            confirmationStatus: 'finalized',
            err: null,
          },
        ],
      },
      getTransaction: { [SIG_IN]: tokenTx },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        hash: SIG_IN,
        direction: 'in',
        amountBaseUnits: '24000000',
        token: { symbol: 'USDC', decimals: 6 },
        // L-34: no other owner moved this mint (a mint-like shape),
        // so the token leg honestly stays null.
        counterparty: null,
      });
    }
  });

  // L-34: when the other owner of the same mint moved the other
  // way, the token leg names them — the sender of this USDC receipt.
  it('names the token counterparty from the other owner of the same mint', async () => {
    const USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
    const SENDER = 'Sender11111111111111111111111111111111111';
    const tokenTx = {
      jsonrpc: '2.0',
      id: 1,
      result: {
        blockTime: 1795392000,
        meta: {
          err: null,
          fee: 5000,
          preBalances: [5000000, 1000000],
          postBalances: [4995000, 995000],
          preTokenBalances: [
            {
              accountIndex: 0,
              mint: USDC_MINT,
              owner: SENDER,
              uiTokenAmount: { amount: '25000000', decimals: 6 },
            },
            {
              accountIndex: 1,
              mint: USDC_MINT,
              owner: ADDRESS,
              uiTokenAmount: { amount: '1000000', decimals: 6 },
            },
          ],
          postTokenBalances: [
            {
              accountIndex: 0,
              mint: USDC_MINT,
              owner: SENDER,
              uiTokenAmount: { amount: '1000000', decimals: 6 },
            },
            {
              accountIndex: 1,
              mint: USDC_MINT,
              owner: ADDRESS,
              uiTokenAmount: { amount: '25000000', decimals: 6 },
            },
          ],
        },
        transaction: {
          message: {
            accountKeys: [
              { pubkey: SENDER },
              { pubkey: ADDRESS },
            ],
          },
        },
      },
    };
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          {
            signature: SIG_IN,
            slot: 100,
            blockTime: 1795392000,
            confirmationStatus: 'finalized',
            err: null,
          },
        ],
      },
      getTransaction: { [SIG_IN]: tokenTx },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '24000000',
        token: { symbol: 'USDC', decimals: 6 },
        counterparty: SENDER,
      });
    }
  });

  // Lane B V2: an unknown mint still renders as a token leg, with
  // the shortened contract as the symbol (never the real logo).
  it('renders an unknown SPL mint with its shortened contract as the symbol', async () => {
    const UNKNOWN_MINT = '11111111111111111111111111111111';
    const tokenTx = {
      jsonrpc: '2.0',
      id: 1,
      result: {
        blockTime: 1795392000,
        meta: {
          err: null,
          fee: 5000,
          preBalances: [5000000, 1000000],
          postBalances: [4995000, 995000],
          preTokenBalances: [
            {
              accountIndex: 1,
              mint: UNKNOWN_MINT,
              owner: ADDRESS,
              uiTokenAmount: { amount: '0', decimals: 9 },
            },
          ],
          postTokenBalances: [
            {
              accountIndex: 1,
              mint: UNKNOWN_MINT,
              owner: ADDRESS,
              uiTokenAmount: { amount: '5000000', decimals: 9 },
            },
          ],
        },
        transaction: {
          message: {
            accountKeys: [
              { pubkey: 'Other111111111111111111111111111111111111' },
              { pubkey: ADDRESS },
            ],
          },
        },
      },
    };
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          {
            signature: SIG_IN,
            slot: 100,
            blockTime: 1795392000,
            confirmationStatus: 'finalized',
            err: null,
          },
        ],
      },
      getTransaction: { [SIG_IN]: tokenTx },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'in',
        amountBaseUnits: '5000000',
        token: { symbol: '111111\u20261111', decimals: 9 },
      });
    }
  });

  // Lane B L4: the per-signature fetches run concurrently, bounded
  // to 6 in flight — not one at a time, and never unbounded.
  it('fetches history transactions concurrently, bounded to 6 in flight', async () => {
    let inFlight = 0;
    let maxInFlight = 0;
    const signatures = Array.from({ length: 12 }, (_, i) => ({
      signature: `sig-${i}`,
      slot: 100 - i,
      blockTime: 1795392000,
      confirmationStatus: 'finalized',
      err: null,
    }));
    const request = vi.fn(async (_url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}')) as {
        method?: string;
        params?: unknown[];
      };
      if (body.method === 'getHealth') {
        return { jsonrpc: '2.0', id: 2, result: 'ok' };
      }
      if (body.method === 'getGenesisHash') {
        return {
          jsonrpc: '2.0',
          id: 2,
          result: '5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d',
        };
      }
      if (body.method === 'getSignaturesForAddress') {
        return { jsonrpc: '2.0', id: 1, result: signatures };
      }
      if (body.method === 'getTransaction') {
        inFlight += 1;
        maxInFlight = Math.max(maxInFlight, inFlight);
        await new Promise((resolve) => setTimeout(resolve, 10));
        inFlight -= 1;
        return txFixture(1000000, 1500000);
      }
      throw new Error(`unexpected method ${body.method ?? ''}`);
    });
    const adapter = createSolanaAdapter({ transport: { request } });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(12);
      expect(result.data[0]?.hash).toBe('sig-0');
      expect(result.data[11]?.hash).toBe('sig-11');
    }
    expect(maxInFlight).toBeGreaterThan(1);
    expect(maxInFlight).toBeLessThanOrEqual(6);
  });

  it('skips a signature whose transaction cannot be read', async () => {
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        result: [
          { signature: SIG_IN, slot: 100, blockTime: 1795392000, confirmationStatus: 'finalized', err: null },
          { signature: SIG_FAIL, slot: 99, blockTime: 1795391000, confirmationStatus: 'finalized', err: null },
        ],
      },
      getTransaction: {
        [SIG_IN]: txFixture(1000000, 1500000),
        [SIG_FAIL]: new Error('Network error: transaction pruned'),
      },
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]?.hash).toBe(SIG_IN);
    }
  });

  it('rejects an invalid address', async () => {
    const adapter = createSolanaAdapter({ transport: solTransport({}) });
    const result = await adapter.getHistory('not-an-address!!');
    expect(result.status).toBe('error');
  });

  it('errors when the signatures call returns an RPC error object', async () => {
    const transport = solTransport({
      getHealth: HEALTH,
      getSignaturesForAddress: {
        jsonrpc: '2.0',
        id: 1,
        error: { code: -32602, message: 'Invalid param' },
      },
      getTransaction: {},
    });
    const adapter = createSolanaAdapter({ transport });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('Invalid param');
    }
  });
});
