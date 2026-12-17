// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { probeRpcEndpoint } from './rpc-probe';

type Handler = (body: unknown) => unknown;

function stubFetch(handlers: Handler[], failWith?: Error) {
  return async (input: string, init?: RequestInit): Promise<Response> => {
    if (failWith !== undefined) throw failWith;
    let parsed: unknown = undefined;
    if (typeof init?.body === 'string' && init.body.length > 0) {
      parsed = JSON.parse(init.body) as unknown;
    }
    const handler = handlers.shift();
    if (handler === undefined) {
      return new Response('no handler', { status: 500 });
    }
    const result = handler(parsed);
    if (typeof result === 'string') {
      return new Response(result, { status: 200 });
    }
    return new Response(JSON.stringify(result), { status: 200 });
  };
}

function jsonRpc(result: unknown) {
  return { jsonrpc: '2.0', result, id: 1 };
}

describe('probeRpcEndpoint (Lane F, FIX-ALL)', () => {
  it('proves an EVM endpoint with its chain id and block height', async () => {
    const fetchFn = stubFetch([
      () => jsonRpc('0x1'),
      () => jsonRpc('0x0'),
      () => jsonRpc('0x1940ddc'),
    ]);
    const result = await probeRpcEndpoint(
      'eth',
      'https://ethereum-rpc.publicnode.com',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe(
        `block ${Number.parseInt('0x1940ddc', 16).toLocaleString('en-GB')}`,
      );
      expect(result.latencyMs).toBeGreaterThanOrEqual(0);
    }
  });

  it('fails an EVM endpoint answering as the wrong chain', async () => {
    const fetchFn = stubFetch([() => jsonRpc('0x38')]);
    const result = await probeRpcEndpoint(
      'eth',
      'https://bsc-rpc.publicnode.com',
      fetchFn,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toMatch(/expected 1/);
    }
  });

  it('still counts an EVM endpoint as working when it refuses the block height (Cloudflare shape)', async () => {
    const fetchFn = stubFetch([
      () => jsonRpc('0x1'),
      () => jsonRpc('0x0'),
      () => ({
        jsonrpc: '2.0',
        error: { code: -32046, message: 'Cannot fulfill request' },
        id: 3,
      }),
    ]);
    const result = await probeRpcEndpoint(
      'eth',
      'https://cloudflare-eth.com',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe('chain 1 confirmed');
    }
  });

  it('fails an EVM endpoint whose chain id errors (1rpc usage-limit shape)', async () => {
    const fetchFn = stubFetch([
      () => ({
        jsonrpc: '2.0',
        error: { code: -32001, message: 'usage limit' },
        id: 1,
      }),
    ]);
    const result = await probeRpcEndpoint(
      'aurora',
      'https://1rpc.io/aurora',
      fetchFn,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toMatch(/usage limit/);
    }
  });

  // Bug Hunt 2 (2026-12-08): World Chain Sepolia's dRPC endpoint
  // answered eth_chainId and eth_blockNumber yet refused
  // eth_getBalance (-32601), failing one balance on every Assets
  // pass while the probe called it working. The probe now gates on
  // the balance read, so that shape fails here. The chain-id answer
  // is World Chain's mainnet id (480): the probe reads the mainnet
  // registry, and this test pins the balance-refusal shape, not the
  // devnet network.
  it('fails an EVM endpoint that answers chain id but refuses eth_getBalance (dRPC World Chain shape)', async () => {
    const seenMethods: string[] = [];
    const fetchFn = stubFetch([
      (parsed) => {
        seenMethods.push(
          (parsed as { method?: string }).method ?? '',
        );
        return jsonRpc('0x1e0');
      },
      (parsed) => {
        seenMethods.push(
          (parsed as { method?: string }).method ?? '',
        );
        return {
          jsonrpc: '2.0',
          error: {
            code: -32601,
            message:
              'the method eth_getBalance does not exist/is not available',
          },
          id: 2,
        };
      },
    ]);
    const result = await probeRpcEndpoint(
      'worldchain',
      'https://worldchain-sepolia.drpc.org',
      fetchFn,
    );
    expect(seenMethods).toEqual(['eth_chainId', 'eth_getBalance']);
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toMatch(/eth_getBalance refused/);
      expect(result.reason).toMatch(/does not exist/);
    }
  });

  it('proves Solana with its slot', async () => {
    const fetchFn = stubFetch([() => jsonRpc(473069044)]);
    const result = await probeRpcEndpoint(
      'sol',
      'https://solana-rpc.publicnode.com',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe(
        `slot ${(473069044).toLocaleString('en-GB')}`,
      );
    }
  });

  it('proves Bitcoin with its tip height', async () => {
    const fetchFn = stubFetch([() => '977262']);
    const result = await probeRpcEndpoint(
      'btc',
      'https://mempool.space/api',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe(
        `block ${(977262).toLocaleString('en-GB')}`,
      );
    }
  });

  it('proves TRON with its current block', async () => {
    const fetchFn = stubFetch([
      () => ({
        blockID: 'abc',
        block_header: { raw_data: { number: 88263304 } },
      }),
    ]);
    const result = await probeRpcEndpoint(
      'trx',
      'https://api.trongrid.io',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe(
        `block ${(88263304).toLocaleString('en-GB')}`,
      );
    }
  });

  it('proves TON with its masterchain seqno', async () => {
    const fetchFn = stubFetch([
      () => jsonRpc({ last: { seqno: 107351869 } }),
    ]);
    const result = await probeRpcEndpoint(
      'ton',
      'https://toncenter.com/api/v2/jsonRPC',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe(
        `seqno ${(107351869).toLocaleString('en-GB')}`,
      );
    }
  });

  it('proves Dogecoin through BlockCypher and leaves SoChain unchecked', async () => {
    const blockcypher = stubFetch([() => ({ height: 6469965 })]);
    const bc = await probeRpcEndpoint(
      'doge',
      'https://api.blockcypher.com/v1/doge/main',
      blockcypher,
    );
    expect(bc.status).toBe('working');
    if (bc.status === 'working') {
      expect(bc.detail).toBe(`block ${(6469965).toLocaleString('en-GB')}`);
    }
    const sochain = stubFetch([]);
    const sc = await probeRpcEndpoint(
      'doge',
      'https://sochain.com/api/v3',
      sochain,
    );
    expect(sc.status).toBe('unchecked');
    if (sc.status === 'unchecked') {
      expect(sc.reason).toMatch(/balance reads/);
    }
  });

  it('reports a dead endpoint as failed, never throws', async () => {
    const fetchFn = stubFetch([], new TypeError('fetch failed'));
    const result = await probeRpcEndpoint(
      'eth',
      'https://dead.invalid',
      fetchFn,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toMatch(/fetch failed/);
    }
  });

  it('reports an HTTP error as failed', async () => {
    const fetchFn = async (): Promise<Response> =>
      new Response('error code: 525', { status: 525 });
    const result = await probeRpcEndpoint(
      'eth',
      'https://eth.llamarpc.com',
      fetchFn,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toBe('HTTP 525');
    }
  });

  // 1A-F05: an unknown chain fails with a plain reason, not the
  // internal "Cannot read properties of undefined" TypeError text.
  it('reports an unknown chain as failed with a plain reason', async () => {
    const fetchFn = stubFetch([]);
    const result = await probeRpcEndpoint(
      'not-a-chain' as never,
      'https://example.invalid',
      fetchFn,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toBe('Unknown chain');
    }
  });
});

describe('garbage heights (iter40)', () => {
  it('falls back to chain confirmed on a non-hex block height', async () => {
    const fetchFn = stubFetch([
      () => jsonRpc('0x1'),
      () => jsonRpc('0x0'),
      () => jsonRpc('garbage'),
    ]);
    const result = await probeRpcEndpoint(
      'eth',
      'https://ethereum-rpc.publicnode.com',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe('chain 1 confirmed');
    }
  });

  it('renders a huge hex height exactly, never Infinity', async () => {
    const fetchFn = stubFetch([
      () => jsonRpc('0x1'),
      () => jsonRpc('0x0'),
      () => jsonRpc('0xfffffffffffffffff'),
    ]);
    const result = await probeRpcEndpoint(
      'eth',
      'https://ethereum-rpc.publicnode.com',
      fetchFn,
    );
    expect(result.status).toBe('working');
    if (result.status === 'working') {
      expect(result.detail).toBe('block 295,147,905,179,352,825,855');
    }
  });
});

describe('untrusted endpoint replies (iter49)', () => {
  it('fails an oversized reply body instead of parsing it whole', async () => {
    const fetchFn = async (): Promise<Response> =>
      new Response('x'.repeat(1_000_001), { status: 200 });
    const result = await probeRpcEndpoint(
      'eth',
      'https://example.invalid',
      fetchFn,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toBe('Reply too large');
    }
  });

  it('bounds the reason and never echoes a non-canonical chain id', async () => {
    const wrong = stubFetch([() => jsonRpc('x'.repeat(5_000))]);
    const result = await probeRpcEndpoint(
      'eth',
      'https://example.invalid',
      wrong,
    );
    expect(result.status).toBe('failed');
    if (result.status === 'failed') {
      expect(result.reason).toBe(
        'Answered as an unexpected chain id, expected 1',
      );
    }
    const noisy = stubFetch([
      () => ({
        jsonrpc: '2.0',
        error: { code: -32000, message: 'e'.repeat(5_000) },
        id: 1,
      }),
    ]);
    const failed = await probeRpcEndpoint(
      'eth',
      'https://example.invalid',
      noisy,
    );
    expect(failed.status).toBe('failed');
    if (failed.status === 'failed') {
      expect(failed.reason.length).toBeLessThanOrEqual(512);
    }
  });

  it('refuses NaN, negative and fractional heights', async () => {
    const tron = stubFetch([
      () => ({ block_header: { raw_data: { number: -1.5 } } }),
    ]);
    expect(
      (await probeRpcEndpoint('trx', 'https://api.trongrid.io', tron))
        .status,
    ).toBe('failed');
    const ton = stubFetch([() => jsonRpc({ last: { seqno: Number.NaN } })]);
    expect(
      (
        await probeRpcEndpoint(
          'ton',
          'https://toncenter.com/api/v2/jsonRPC',
          ton,
        )
      ).status,
    ).toBe('failed');
    const doge = stubFetch([() => ({ height: Number.POSITIVE_INFINITY })]);
    expect(
      (
        await probeRpcEndpoint(
          'doge',
          'https://api.blockcypher.com/v1/doge/main',
          doge,
        )
      ).status,
    ).toBe('failed');
  });
});
