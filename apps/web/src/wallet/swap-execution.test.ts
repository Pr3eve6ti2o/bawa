// Tests for the swap execution engine (swap-execution lane).
// Calldata vectors are hand-computed from the ABI encoding (selector
// + 32-byte words) and cross-checked against the repo's ERC-20
// transfer encoding in wallet/send.ts; the allowance value vector
// is the uint256 1,000,000 (0xF4240) left-padded.
import { describe, expect, it } from 'vitest';
import {
  allowanceCovers,
  buildErc20AllowanceData,
  buildErc20ApproveData,
  fetchErc20Allowance,
  normalizeSwapExecution,
  waitForSwapConfirmation,
} from './swap-execution';

const SPENDER = '0x6a000f20005980200259b80c5102003040001068';
const OWNER = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const TOKEN = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';

describe('normalizeSwapExecution', () => {
  const request = {
    to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
    valueBaseUnits: '100000000000000000',
    data: '0x736eac0b0000000000000000000000000000000000000000000000000000000000000000',
    gasLimitBaseUnits: '215013',
    gasPriceBaseUnits: '100579361',
    chainId: 1,
    from: OWNER,
  };

  it('normalises a provider transaction for the signer', () => {
    expect(normalizeSwapExecution(request)).toEqual(request);
  });

  it('keeps a null gas price for the screen to fill from live fees', () => {
    expect(
      normalizeSwapExecution({ ...request, gasPriceBaseUnits: null }),
    ).toEqual({ ...request, gasPriceBaseUnits: null });
  });

  it('refuses a bad router address, bad calldata or a bad value', () => {
    expect(
      normalizeSwapExecution({ ...request, to: 'not-an-address' }),
    ).toBeNull();
    expect(normalizeSwapExecution({ ...request, data: '0xzz' })).toBeNull();
    expect(
      normalizeSwapExecution({ ...request, valueBaseUnits: '1.5' }),
    ).toBeNull();
  });

  it('refuses a provider transaction that does not match the swap', () => {
    const expected = {
      chainId: 1,
      fromAddress: OWNER,
      valueBaseUnits: '100000000000000000',
      to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
    };
    expect(normalizeSwapExecution(request, expected)).toEqual(request);
    expect(
      normalizeSwapExecution(request, { ...expected, chainId: 137 }),
    ).toBeNull();
    expect(
      normalizeSwapExecution(request, {
        ...expected,
        fromAddress: '0x0000000000000000000000000000000000000001',
      }),
    ).toBeNull();
    expect(
      normalizeSwapExecution(request, {
        ...expected,
        valueBaseUnits: '200000000000000000',
      }),
    ).toBeNull();
    expect(
      normalizeSwapExecution(request, {
        ...expected,
        to: '0x0000000000000000000000000000000000000001',
      }),
    ).toBeNull();
  });

  it('refuses a missing gas limit or one outside the sane band', () => {
    expect(
      normalizeSwapExecution({ ...request, gasLimitBaseUnits: null }),
    ).toBeNull();
    expect(
      normalizeSwapExecution({ ...request, gasLimitBaseUnits: '20000' }),
    ).toBeNull();
    expect(
      normalizeSwapExecution({ ...request, gasLimitBaseUnits: '20000000' }),
    ).toBeNull();
  });
});

describe('ERC-20 approval / allowance calldata', () => {
  it('encodes approve(spender, amount) for the exact swap amount', () => {
    expect(buildErc20ApproveData(SPENDER, '1000000')).toBe(
      '0x095ea7b3' +
        '0000000000000000000000006a000f20005980200259b80c5102003040001068' +
        '00000000000000000000000000000000000000000000000000000000000f4240',
    );
  });

  it('encodes allowance(owner, spender)', () => {
    expect(buildErc20AllowanceData(OWNER, SPENDER)).toBe(
      '0xdd62ed3e' +
        '000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e' +
        '0000000000000000000000006a000f20005980200259b80c5102003040001068',
    );
  });

  it('throws on a bad spender or amount instead of encoding garbage', () => {
    expect(() => buildErc20ApproveData('nope', '1000')).toThrow();
    expect(() => buildErc20ApproveData(SPENDER, '1.5')).toThrow();
    expect(() => buildErc20AllowanceData(OWNER, 'nope')).toThrow();
  });
});

describe('allowanceCovers', () => {
  it('compares exact BigInts, never floats', () => {
    expect(allowanceCovers('1000000', '1000000')).toBe(true);
    expect(allowanceCovers('999999', '1000000')).toBe(false);
    expect(
      allowanceCovers('10000000000000000000000000', '9999999999999999999'),
    ).toBe(true);
    expect(allowanceCovers('not-a-number', '1')).toBe(false);
  });
});

describe('fetchErc20Allowance', () => {
  const input = {
    chain: 'eth' as const,
    tokenContract: TOKEN,
    owner: OWNER,
    spender: SPENDER,
  };
  type AllowanceClient = NonNullable<
    Parameters<typeof fetchErc20Allowance>[1]
  >['evmClient'];

  it('reads the allowance with one eth_call and returns base units', async () => {
    const client = {
      request: async () => '0xf4240',
    } as unknown as AllowanceClient;
    const result = await fetchErc20Allowance(input, { evmClient: client });
    expect(result).toEqual({ status: 'ok', allowanceBaseUnits: '1000000' });
  });

  it('reports unavailable when the RPC does not answer', async () => {
    const client = {
      request: async () => {
        throw new Error('RPC error');
      },
    } as unknown as AllowanceClient;
    const result = await fetchErc20Allowance(input, { evmClient: client });
    expect(result.status).toBe('unavailable');
  });

  it('reports unavailable on a malformed eth_call result', async () => {
    const client = {
      request: async () => 'not-hex',
    } as unknown as AllowanceClient;
    const result = await fetchErc20Allowance(input, { evmClient: client });
    expect(result.status).toBe('unavailable');
  });
});

describe('waitForSwapConfirmation', () => {
  type LookupFn = NonNullable<
    Parameters<typeof waitForSwapConfirmation>[2]
  >['lookup'];

  it('returns confirmed when the tracker reports it', async () => {
    const lookup = (async () => ({
      status: 'ok',
      data: { status: 'confirmed' },
    })) as unknown as LookupFn;
    const result = await waitForSwapConfirmation(
      'eth',
      '0x1234',
      { lookup, pollIntervalMs: 1, maxPolls: 3 },
    );
    expect(result).toBe('confirmed');
  });

  it('returns failed when the transaction failed on-chain', async () => {
    const lookup = (async () => ({
      status: 'ok',
      data: { status: 'failed' },
    })) as unknown as LookupFn;
    const result = await waitForSwapConfirmation(
      'eth',
      '0x1234',
      { lookup, pollIntervalMs: 1, maxPolls: 3 },
    );
    expect(result).toBe('failed');
  });

  it('returns unknown when the chain cannot be polled', async () => {
    const lookup = (async () => ({
      status: 'unsupported',
    })) as unknown as LookupFn;
    const result = await waitForSwapConfirmation(
      'eth',
      '0x1234',
      { lookup, pollIntervalMs: 1, maxPolls: 3 },
    );
    expect(result).toBe('unknown');
  });

  it('returns unknown when the budget runs out while still pending', async () => {
    let calls = 0;
    const lookup = (async () => {
      calls += 1;
      return { status: 'ok', data: { status: 'pending' } };
    }) as unknown as LookupFn;
    const result = await waitForSwapConfirmation(
      'eth',
      '0x1234',
      { lookup, pollIntervalMs: 1, maxPolls: 3 },
    );
    expect(result).toBe('unknown');
    expect(calls).toBe(3);
  });
});

describe('unbounded execution fields (iter49)', () => {
  const request = {
    to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
    valueBaseUnits: '100000000000000000',
    data: '0x736eac0b0000000000000000000000000000000000000000000000000000000000000000',
    gasLimitBaseUnits: '215013',
    gasPriceBaseUnits: '100579361',
    chainId: 1,
    from: OWNER,
  };

  it('refuses oversized calldata and amounts', () => {
    expect(
      normalizeSwapExecution({
        ...request,
        data: '0x' + 'ab'.repeat(100_001),
      }),
    ).toBeNull();
    expect(
      normalizeSwapExecution({
        ...request,
        valueBaseUnits: '9'.repeat(1_001),
      }),
    ).toBeNull();
    expect(
      normalizeSwapExecution({
        ...request,
        gasLimitBaseUnits: '9'.repeat(1_001),
      }),
    ).toBeNull();
  });

  it('refuses an approve amount above uint256', () => {
    expect(() =>
      buildErc20ApproveData(SPENDER, (2n ** 256n).toString()),
    ).toThrow();
    expect(
      buildErc20ApproveData(SPENDER, (2n ** 256n - 1n).toString()),
    ).toHaveLength(138);
  });

  it('does not compare unbounded allowances', () => {
    expect(allowanceCovers('9'.repeat(1_001), '1')).toBe(false);
    expect(allowanceCovers('100', '9'.repeat(1_001))).toBe(false);
  });
});
