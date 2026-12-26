// Tests for the LI.FI quote client (Lane 6). The ok fixture is the
// shape of a real live response fetched from li.quest on 2026-11-26
// (0.1 ETH -> USDC.e on Polygon via Layerswap); the amounts are that
// response's own figures, not invented ones.
import { describe, expect, it } from 'vitest';
import {
  LIFI_SOLANA_CHAIN_ID,
  fetchSwapQuote,
  formatQuoteUsd,
  isSwapQuoteStale,
  lifiChainIdFor,
  lifiTokenAddress,
  microUnitsToUsd,
  usdToMicroUnits,
  type SwapQuoteInput,
} from './swap-quotes';

const LIFI_OK_FIXTURE = {
  type: 'lifi',
  id: 'e6034cd8-d905-4d81-a8af-e4aff4e411bc:0',
  tool: 'layerswap',
  action: {
    fromToken: { address: '0x0000000000000000000000000000000000000000', chainId: 1, symbol: 'ETH', decimals: 18 },
    toToken: { address: '0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174', chainId: 137, symbol: 'USDC.e', decimals: 6 },
    fromAmount: '100000000000000000',
    toAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
  },
  estimate: {
    tool: 'layerswap',
    approvalAddress: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
    toAmountMin: '166163059',
    toAmount: '167627101',
    fromAmount: '100000000000000000',
    feeCosts: [
      {
        name: 'LIFI Fixed Fee',
        token: { symbol: 'ETH', decimals: 18 },
        amount: '250000000000000',
        amountUSD: '0.4207',
        percentage: '0.0025',
        included: true,
      },
      {
        name: 'LayerSwap fee',
        token: { symbol: 'ETH', decimals: 18 },
        amount: '13520000000000',
        amountUSD: '0.022754',
        percentage: '0.0001',
        included: true,
      },
    ],
    gasCosts: [
      {
        type: 'SEND',
        price: '59722428',
        estimate: '179005',
        limit: '232707',
        amount: '10690613224140',
        amountUSD: '0.0180',
        token: { symbol: 'ETH', decimals: 18 },
      },
    ],
    executionDuration: 15,
    fromAmountUSD: '168.2710',
    toAmountUSD: '167.7414',
    skipApproval: true,
  },
};

const INPUT: SwapQuoteInput = {
  fromChain: 'eth',
  toChain: 'matic',
  fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
  toToken: {
    kind: 'token',
    contract: '0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174',
    symbol: 'USDC.e',
    decimals: 6,
  },
  fromAmountBaseUnits: '100000000000000000',
  fromAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
  toAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
};

function fetchJson(body: unknown, status = 200): typeof fetch {
  return (async () =>
    new Response(JSON.stringify(body), {
      status,
      headers: { 'content-type': 'application/json' },
    })) as unknown as typeof fetch;
}

describe('lifiChainIdFor', () => {
  it('maps EVM chains to their own chain id and Solana to its LI.FI id', () => {
    expect(lifiChainIdFor('eth')).toBe(1);
    expect(lifiChainIdFor('matic')).toBe(137);
    expect(lifiChainIdFor('sol')).toBe(LIFI_SOLANA_CHAIN_ID);
  });

  it('returns null for chains LI.FI cannot route', () => {
    expect(lifiChainIdFor('btc')).toBeNull();
    expect(lifiChainIdFor('trx')).toBeNull();
    expect(lifiChainIdFor('ton')).toBeNull();
    expect(lifiChainIdFor('cardano')).toBeNull();
  });

});

describe('lifiTokenAddress', () => {
  it('uses the zero address for EVM natives and the system address for SOL', () => {
    expect(
      lifiTokenAddress('eth', { kind: 'native', symbol: 'ETH', decimals: 18 }),
    ).toBe('0x0000000000000000000000000000000000000000');
    expect(
      lifiTokenAddress('sol', { kind: 'native', symbol: 'SOL', decimals: 9 }),
    ).toBe('11111111111111111111111111111111');
    expect(
      lifiTokenAddress('matic', {
        kind: 'token',
        contract: '0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174',
        symbol: 'USDC.e',
        decimals: 6,
      }),
    ).toBe('0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174');
  });
});

describe('fetchSwapQuote', () => {
  it('parses a live-shaped LI.FI quote into the screen fields', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson(LIFI_OK_FIXTURE),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.tool).toBe('layerswap');
    expect(result.quote.toAmountBaseUnits).toBe('167627101');
    expect(result.quote.toAmountMinBaseUnits).toBe('166163059');
    expect(result.quote.toAmountUsd).toBe('167.7414');
    expect(result.quote.fromAmountUsd).toBe('168.2710');
    // 0.4207 LI.FI fee + 0.0228 bridge fee, summed to 4 decimals.
    expect(result.quote.feeUsd).toBe('0.4435');
    expect(result.quote.gasUsd).toBe('0.0180');
    expect(result.quote.executionDurationSeconds).toBe(15);
  });

  it('sends the caller slippage, defaulting to 1% when none is passed', async () => {
    const seen: string[] = [];
    const capturing = (async (url: unknown) => {
      seen.push(String(url));
      return new Response(JSON.stringify(LIFI_OK_FIXTURE), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }) as unknown as typeof fetch;
    await fetchSwapQuote({ ...INPUT, slippage: 0.005 }, { fetchFn: capturing });
    expect(seen).toHaveLength(1);
    expect(seen[0]).toContain('slippage=0.005');
    await fetchSwapQuote(INPUT, { fetchFn: capturing });
    expect(seen[1]).toContain('slippage=0.01');
  });

  it('refuses out-of-range slippage at the library level without calling the network', async () => {
    for (const slippage of [-0.01, 0.51, 1.5, Number.NaN, Number.POSITIVE_INFINITY]) {
      let called = false;
      const spy = (async () => {
        called = true;
        return new Response('{}', { status: 200 });
      }) as unknown as typeof fetch;
      const result = await fetchSwapQuote(
        { ...INPUT, slippage },
        { fetchFn: spy },
      );
      expect(result.status).toBe('unavailable');
      expect(called).toBe(false);
    }
  });

  it('surfaces the executable transactionRequest (swap-execution lane)', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({
        ...LIFI_OK_FIXTURE,
        transactionRequest: {
          to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
          data: '0x736eac0b000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e000000000000000000000000000000000000000000000000016345785d8a00000000000000000000000000000000000000000000000000000000000009e77273',
          value: '0x16345785d8a0000',
          gasPrice: '0x5f5e100',
          gasLimit: '0x30d40',
          from: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
          chainId: 1,
        },
      }),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toEqual({
      to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
      valueBaseUnits: '100000000000000000',
      data: '0x736eac0b000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e000000000000000000000000000000000000000000000000016345785d8a00000000000000000000000000000000000000000000000000000000000009e77273',
      gasLimitBaseUnits: '200000',
      gasPriceBaseUnits: '100000000',
      from: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
      chainId: 1,
    });
  });

  it('keeps the quote when the transactionRequest is malformed, with execution null', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({
        ...LIFI_OK_FIXTURE,
        transactionRequest: { to: 'not-an-address', data: '0xdeadbeef' },
      }),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toBeNull();
    expect(result.quote.toAmountBaseUnits).toBe('167627101');
  });

  it('refuses execution for empty, approve-selector, or stranger-paying calldata (Lane B)', async () => {
    const base = {
      to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
      value: '0x16345785d8a0000',
      gasLimit: '0x30d40',
      chainId: 1,
    };
    for (const data of [
      '0x',
      '0xdeadbeef',
      // approve(spender, amount) aimed at the diamond
      '0x095ea7b3' + '0'.repeat(24) + '742d35cc6634c0532925a3b844bc454e4438f44e' + '16345785d8a0000'.padStart(64, '0'),
      // well-shaped but pays a stranger
      '0x736eac0b' + '0'.repeat(24) + '1111111111111111111111111111111111111111' + '16345785d8a0000'.padStart(64, '0'),
    ]) {
      const result = await fetchSwapQuote(INPUT, {
        fetchFn: fetchJson({
          ...LIFI_OK_FIXTURE,
          transactionRequest: { ...base, data },
        }),
      });
      expect(result.status).toBe('ok');
      if (result.status === 'ok') expect(result.quote.execution).toBeNull();
    }
  });

  it('reports execution null when LI.FI returns no transactionRequest', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson(LIFI_OK_FIXTURE),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toBeNull();
  });

  it('A031: refuses a quote whose action identity differs from the request', async () => {
    const variants = [
      { ...LIFI_OK_FIXTURE.action, fromAmount: '200000000000000000' },
      { ...LIFI_OK_FIXTURE.action, toAddress: '0x1111111111111111111111111111111111111111' },
      {
        ...LIFI_OK_FIXTURE.action,
        toToken: { ...LIFI_OK_FIXTURE.action.toToken, address: '0x1111111111111111111111111111111111111111' },
      },
      {
        ...LIFI_OK_FIXTURE.action,
        fromToken: { ...LIFI_OK_FIXTURE.action.fromToken, chainId: 137 },
      },
    ];
    for (const action of variants) {
      const result = await fetchSwapQuote(INPUT, {
        fetchFn: fetchJson({ ...LIFI_OK_FIXTURE, action }),
      });
      expect(result.status).toBe('unavailable');
    }
    const noAction = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({ ...LIFI_OK_FIXTURE, action: undefined }),
    });
    expect(noAction.status).toBe('unavailable');
  });

  it('A031: ERC-20 source without approvalAddress is display-only', async () => {
    const tokenInput: SwapQuoteInput = {
      ...INPUT,
      fromToken: {
        kind: 'token',
        contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        symbol: 'USDC',
        decimals: 6,
      },
      fromAmountBaseUnits: '100000000',
    };
    const fixture = {
      ...LIFI_OK_FIXTURE,
      action: {
        ...LIFI_OK_FIXTURE.action,
        fromToken: { address: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48', chainId: 1, symbol: 'USDC', decimals: 6 },
        fromAmount: '100000000',
      },
      estimate: { ...LIFI_OK_FIXTURE.estimate, approvalAddress: undefined },
      transactionRequest: {
        to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
        data:
          '0x736eac0b' +
          '742d35cc6634c0532925a3b844bc454e4438f44e'.padStart(64, '0') +
          (100000000).toString(16).padStart(64, '0') +
          (166163059).toString(16).padStart(64, '0'),
        value: '0x0',
        gasLimit: '0x30d40',
        chainId: 1,
      },
    };
    const result = await fetchSwapQuote(tokenInput, { fetchFn: fetchJson(fixture) });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.quote.execution).toBeNull();
  });

  it('reports no-route when LI.FI says there is none, never a guessed quote', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({ message: 'No route found', code: 1001 }, 400),
    });
    expect(result).toEqual({ status: 'no-route' });
  });

  it('reports no-route for an unroutable chain without calling the network', async () => {
    let called = false;
    const spy = (async () => {
      called = true;
      return new Response('{}', { status: 200 });
    }) as unknown as typeof fetch;
    const result = await fetchSwapQuote(
      { ...INPUT, fromChain: 'btc', toChain: 'eth' },
      { fetchFn: spy },
    );
    expect(result).toEqual({ status: 'no-route' });
    expect(called).toBe(false);
  });

  it('maps a 429 to the rate-limited sentence, never the raw code', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({ message: 'Rate limit exceeded', code: 1005 }, 429),
    });
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain('rate-limited');
      expect(result.reason).not.toContain('1005');
    }
  });

  it('maps a network failure to unavailable, never a thrown error', async () => {
    const failing = (async () => {
      throw new TypeError('Failed to fetch');
    }) as unknown as typeof fetch;
    const result = await fetchSwapQuote(INPUT, { fetchFn: failing });
    expect(result.status).toBe('unavailable');
  });

  it('treats a malformed success body as unavailable, never a partial quote (A-6)', async () => {
    // A 200 that does not parse is a provider hiccup, not proof that
    // no route exists — the same case maps to unavailable for Relay.
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({ estimate: { toAmount: 'not-a-number' } }),
    });
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain('unavailable');
    }
  });

  it('sums fee USD exactly, never as floats (L-24)', async () => {
    // 0.1 + 0.2 is 0.3000 exactly — float addition gives
    // 0.30000000000000004, which toFixed(4) only hides by luck.
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({
        ...LIFI_OK_FIXTURE,
        estimate: {
          ...LIFI_OK_FIXTURE.estimate,
          feeCosts: [
            { name: 'A', amountUSD: '0.1' },
            { name: 'B', amountUSD: '0.2' },
          ],
          gasCosts: [],
        },
      }),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.feeUsd).toBe('0.3000');
    expect(result.quote.gasUsd).toBeNull();
  });

  it('treats a minimum above the quoted amount as unavailable (L-24)', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson({
        ...LIFI_OK_FIXTURE,
        estimate: {
          ...LIFI_OK_FIXTURE.estimate,
          toAmountMin: '167627102',
        },
      }),
    });
    expect(result.status).toBe('unavailable');
  });
});

describe('isSwapQuoteStale', () => {
  it('is fresh inside 60 s and stale past it', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson(LIFI_OK_FIXTURE),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    const fetchedAt = result.quote.fetchedAtMs;
    expect(isSwapQuoteStale(result.quote, fetchedAt + 60_000)).toBe(false);
    expect(isSwapQuoteStale(result.quote, fetchedAt + 60_001)).toBe(true);
  });
});

describe('formatQuoteUsd', () => {
  it('formats LI.FI dollar figures to cents and passes null through', () => {
    expect(formatQuoteUsd('167.7414')).toBe('$167.74');
    expect(formatQuoteUsd('0.0180')).toBe('$0.02');
    expect(formatQuoteUsd(null)).toBeNull();
    expect(formatQuoteUsd(undefined)).toBeNull();
    expect(formatQuoteUsd('not-a-number')).toBeNull();
  });

  it('never renders a false or exponential dollar figure (iter39)', () => {
    expect(formatQuoteUsd('')).toBeNull();
    expect(formatQuoteUsd('   ')).toBeNull();
    expect(formatQuoteUsd('0x10')).toBeNull();
    expect(formatQuoteUsd('1e3')).toBeNull();
    expect(formatQuoteUsd('-5')).toBeNull();
    expect(formatQuoteUsd('0')).toBe('$0.00');
    expect(formatQuoteUsd('0.0000')).toBe('$0.00');
    expect(formatQuoteUsd('0.0001')).toBe('<$0.01');
    expect(formatQuoteUsd('0.0049')).toBe('<$0.01');
    expect(formatQuoteUsd('0.005')).toBe('$0.01');
    expect(formatQuoteUsd('167.745')).toBe('$167.75');
    // Iter59: thousands group like every other dollar figure.
    expect(formatQuoteUsd('1234567.89')).toBe('$1,234,567.89');
    expect(formatQuoteUsd('1000000000000000000000.005')).toBe(
      '$1,000,000,000,000,000,000,000.01',
    );
  });
});

describe('exact USD micro-units (L-24/L-26)', () => {
  it('sums 0.1 + 0.2 to 0.3000, never a float artefact', () => {
    const a = usdToMicroUnits('0.1');
    const b = usdToMicroUnits('0.2');
    expect(a).toBe(1000n);
    expect(b).toBe(2000n);
    expect(microUnitsToUsd((a ?? 0n) + (b ?? 0n))).toBe('0.3000');
  });

  it('rounds half-up at the fifth decimal and rejects non-decimals', () => {
    expect(usdToMicroUnits('0.022754')).toBe(228n);
    expect(usdToMicroUnits('1.00004')).toBe(10000n);
    expect(usdToMicroUnits('1.00005')).toBe(10001n);
    expect(usdToMicroUnits('abc')).toBeNull();
    expect(microUnitsToUsd(-15000n)).toBe('-1.5000');
  });
});

describe('unbounded provider figures (iter40)', () => {
  it('refuses a quote whose amount or USD figure exceeds 1,000 digits', async () => {
    const huge = '9'.repeat(1_001);
    const byAmount = JSON.parse(JSON.stringify(LIFI_OK_FIXTURE)) as {
      estimate: Record<string, unknown>;
    };
    byAmount.estimate.toAmount = huge;
    byAmount.estimate.toAmountMin = '1';
    const amountResult = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson(byAmount),
    });
    expect(amountResult.status).not.toBe('ok');
    const byUsd = JSON.parse(JSON.stringify(LIFI_OK_FIXTURE)) as {
      estimate: Record<string, unknown>;
    };
    byUsd.estimate.toAmountUSD = huge;
    const usdResult = await fetchSwapQuote(INPUT, {
      fetchFn: fetchJson(byUsd),
    });
    expect(usdResult.status).toBe('ok');
    if (usdResult.status === 'ok') {
      expect(usdResult.quote.toAmountUsd).toBeNull();
    }
  });
});

describe('unbounded quote fields (iter48)', () => {
  it('bounds USD conversion and formatting inputs', () => {
    expect(usdToMicroUnits('9'.repeat(1_001))).toBeNull();
    expect(formatQuoteUsd('9'.repeat(1_001))).toBeNull();
  });

  it('rejects an oversized tool name', async () => {
    const body = JSON.parse(JSON.stringify(LIFI_OK_FIXTURE)) as Record<string, unknown>;
    body.tool = 'x'.repeat(129);
    const result = await fetchSwapQuote(INPUT, { fetchFn: fetchJson(body) });
    expect(result.status).toBe('unavailable');
  });
});
