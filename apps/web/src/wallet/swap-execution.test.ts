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

describe('A037/B18/A038 fee cap, 7702 refusal, simulation', () => {
  const request = {
    to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
    valueBaseUnits: '0',
    data: '0x736eac0b0000000000000000000000000000000000000000000000000000000000000001',
    gasLimitBaseUnits: '200000',
    gasPriceBaseUnits: '100000000000',
    chainId: 1,
    from: OWNER,
  };

  it('refuses a provider gas price above the cap (50000 gwei shape)', () => {
    expect(
      normalizeSwapExecution({
        ...request,
        gasPriceBaseUnits: '50000000000000',
      }),
    ).toBeNull();
    expect(normalizeSwapExecution(request)).not.toBeNull();
  });

  it('refuses a fresh max fee above the reviewed maximum', () => {
    const reviewedMax = (100000000000n * 200000n).toString();
    expect(
      normalizeSwapExecution(request, { maxFeeBaseUnits: reviewedMax }),
    ).not.toBeNull();
    expect(
      normalizeSwapExecution(
        { ...request, gasPriceBaseUnits: '200000000000' },
        { maxFeeBaseUnits: reviewedMax },
      ),
    ).toBeNull();
  });

  it('refuses type-4 / authorisation-list provider requests', () => {
    expect(
      normalizeSwapExecution({ ...request, type: 4 } as never),
    ).toBeNull();
    expect(
      normalizeSwapExecution({
        ...request,
        authorizationList: [{ address: OWNER }],
      } as never),
    ).toBeNull();
  });

  it('A031 wave 2: absent chain/from refuse when the review names them', () => {
    expect(
      normalizeSwapExecution(
        { ...request, chainId: null },
        { chainId: 1, fromAddress: OWNER },
      ),
    ).toBeNull();
    expect(
      normalizeSwapExecution(
        { ...request, from: null },
        { chainId: 1, fromAddress: OWNER },
      ),
    ).toBeNull();
    expect(
      normalizeSwapExecution(request, { chainId: 1, fromAddress: OWNER }),
    ).not.toBeNull();
  });

  it('A037 wave 2: no fresh gas price refuses against a reviewed maximum', () => {
    expect(
      normalizeSwapExecution(
        { ...request, gasPriceBaseUnits: null },
        { maxFeeBaseUnits: '1000' },
      ),
    ).toBeNull();
  });

  it('B18 wave 2: access lists and type-4 spellings refuse', () => {
    expect(
      normalizeSwapExecution({ ...request, accessList: [] } as never),
    ).toBeNull();
    expect(
      normalizeSwapExecution({ ...request, type: '0x04' } as never),
    ).toBeNull();
    expect(
      normalizeSwapExecution({ ...request, authorizationList: 'x' } as never),
    ).toBeNull();
  });

  it('B18 wave 2: delegation check reads eth_getCode', async () => {
    const { checkEip7702Delegation } = await import('./swap-execution');
    const delegatedClient = {
      request: async () =>
        '0xef0100742d35cc6634c0532925a3b844bc454e4438f44e',
    };
    const plainClient = { request: async () => '0x' };
    const downClient = {
      request: async () => {
        throw new Error('down');
      },
    };
    await expect(
      checkEip7702Delegation('eth', OWNER, {
        evmClient: delegatedClient as never,
      }),
    ).resolves.toEqual({
      status: 'delegated',
      delegate: '0x742d35cc6634c0532925a3b844bc454e4438f44e',
    });
    await expect(
      checkEip7702Delegation('eth', OWNER, {
        evmClient: plainClient as never,
      }),
    ).resolves.toEqual({ status: 'not-delegated' });
    await expect(
      checkEip7702Delegation('eth', OWNER, {
        evmClient: downClient as never,
      }),
    ).resolves.toEqual({ status: 'unavailable' });
  });

  it('detects EIP-7702 delegation code', async () => {
    const { isEip7702DelegationCode } = await import('./swap-execution');
    expect(
      isEip7702DelegationCode(
        '0xef0100742d35cc6634c0532925a3b844bc454e4438f44e',
      ),
    ).toBe(true);
    expect(isEip7702DelegationCode('0x')).toBe(false);
    expect(isEip7702DelegationCode('0x60806040')).toBe(false);
  });

  it('simulation: ok, reverted and unavailable are distinct', async () => {
    const { simulateSwapTransaction } = await import('./swap-execution');
    const input = {
      chain: 'eth' as const,
      from: OWNER,
      to: request.to,
      valueBaseUnits: '0',
      data: request.data,
    };
    const okClient = {
      request: async () => '0x',
    } as never;
    expect(
      (await simulateSwapTransaction(input, { evmClient: okClient })).status,
    ).toBe('ok');
    const revertClient = {
      request: async () => {
        throw new Error('execution reverted: STF');
      },
    } as never;
    expect(
      (await simulateSwapTransaction(input, { evmClient: revertClient }))
        .status,
    ).toBe('reverted');
    const downClient = {
      request: async () => {
        throw new Error('fetch failed');
      },
    } as never;
    expect(
      (await simulateSwapTransaction(input, { evmClient: downClient }))
        .status,
    ).toBe('unavailable');
  });
});
