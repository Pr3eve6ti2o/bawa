// Tests for the VeloraDEX quote + build client (swap-execution lane).
// Fixtures are the shape of real live responses fetched from
// api.velora.xyz on 2026-11-29 (0.1 ETH -> USDC on Ethereum:
// destAmount 166126609, tokenTransferProxy the AugustusSwapper,
// buildTx gas 215013, gasPrice 100579361); the figures are those
// responses' own, not invented ones. The SDK is exercised through
// an injected fetcher — no network in these tests.
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  VELORA_SLIPPAGE_BPS,
  buildVeloraSwapTx,
  fetchVeloraQuote,
  veloraChainIdFor,
  veloraTokenAddress,
  type VeloraQuote,
} from './velora-quotes';
import type { SwapTokenChoice } from './swap-quotes';

const ETH_USDC: SwapTokenChoice = {
  kind: 'token',
  contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
  symbol: 'USDC',
  decimals: 6,
};
const NATIVE_ETH: SwapTokenChoice = {
  kind: 'native',
  symbol: 'ETH',
  decimals: 18,
};
const FROM = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

const RATE_FIXTURE = {
  blockNumber: 26522213,
  destAmount: '166126609',
  destUSD: '166.08',
  srcUSD: '166.16',
  gasCostUSD: '0.5123',
  side: 'SELL',
  tokenTransferProxy: '0x6a000f20005980200259b80c5102003040001068',
  bestRoute: [],
};

const TX_FIXTURE = {
  to: '0x6a000f20005980200259b80c5102003040001068',
  from: FROM,
  value: '100000000000000000',
  data: '0x876a02f6000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e000000000000000000000000000000000000000000000000016345785d8a00000000000000000000000000000000000000000000000000000000000009cd8abe',
  chainId: 1,
  gasPrice: '100579361',
  gas: '215013',
};

type QuoteFetcher = NonNullable<
  Parameters<typeof fetchVeloraQuote>[1]
>['fetcher'];

function fetcherReturning(body: unknown) {
  return (async () => body) as unknown as QuoteFetcher;
}

function fetcherThrowing(error: unknown) {
  return (async () => {
    throw error;
  }) as unknown as QuoteFetcher;
}

describe('veloraChainIdFor', () => {
  it('maps Velora\u2019s 8 chains and nothing else', () => {
    expect(veloraChainIdFor('eth')).toBe(1);
    expect(veloraChainIdFor('matic')).toBe(137);
    expect(veloraChainIdFor('bsc')).toBe(56);
    expect(veloraChainIdFor('avax')).toBe(43114);
    expect(veloraChainIdFor('arb')).toBe(42161);
    expect(veloraChainIdFor('op')).toBe(10);
    expect(veloraChainIdFor('base')).toBe(8453);
    // Lane P2: live API refuses network 250 (Fantom) — not offered.
    expect(veloraChainIdFor('fantom')).toBeNull();
    expect(veloraChainIdFor('gnosis')).toBeNull();
    expect(veloraChainIdFor('sol')).toBeNull();
    expect(veloraChainIdFor('btc')).toBeNull();
  });
});

describe('veloraTokenAddress', () => {
  it('uses the 0xeeee placeholder for natives and the contract for tokens', () => {
    expect(veloraTokenAddress(NATIVE_ETH)).toBe(
      '0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee',
    );
    expect(veloraTokenAddress(ETH_USDC)).toBe(ETH_USDC.contract);
  });
});

describe('fetchVeloraQuote', () => {
  const input = {
    fromChain: 'eth' as const,
    toChain: 'eth' as const,
    fromToken: NATIVE_ETH,
    toToken: ETH_USDC,
    fromAmountBaseUnits: '100000000000000000',
    fromAddress: FROM,
  };

  it('parses a live-shaped Velora rate into the screen fields', async () => {
    // The SDK's getRate returns data.priceRoute, so the fetcher
    // answers with the API body, not the bare route.
    const result = await fetchVeloraQuote(input, {
      fetcher: fetcherReturning({ priceRoute: RATE_FIXTURE }),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.toAmountBaseUnits).toBe('166126609');
    // 1% slippage floor: 166126609 * 9900 / 10000, floored.
    expect(result.quote.toAmountMinBaseUnits).toBe('164465342');
    expect(result.quote.toAmountUsd).toBe('166.08');
    expect(result.quote.gasUsd).toBe('0.5123');
    expect(result.quote.tokenTransferProxy).toBe(
      '0x6a000f20005980200259b80c5102003040001068',
    );
    expect(result.quote.priceRoute.destAmount).toBe('166126609');
  });

  it('floors the minimum at the caller slippage, not the module default', async () => {
    const result = await fetchVeloraQuote(
      { ...input, slippageBps: 50 },
      { fetcher: fetcherReturning({ priceRoute: RATE_FIXTURE }) },
    );
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    // 0.5% slippage floor: 166126609 * 9950 / 10000, floored.
    expect(result.quote.toAmountMinBaseUnits).toBe('165295975');
  });

  it('refuses out-of-range slippage at the library level without calling the network', async () => {
    // Error-fix 2026-12-25: >10000 bps made the minimum negative,
    // negative bps put the minimum above the quote.
    for (const slippageBps of [-1, 5_001, 10_001, 50.5, Number.NaN]) {
      let called = false;
      const spy = (async () => {
        called = true;
        return RATE_FIXTURE;
      }) as unknown as QuoteFetcher;
      const result = await fetchVeloraQuote(
        { ...input, slippageBps },
        { fetcher: spy },
      );
      expect(result.status).toBe('unavailable');
      expect(called).toBe(false);
    }
  });

  it('returns no-route for a cross-chain pair without calling the network', async () => {
    let called = false;
    const spy = (async () => {
      called = true;
      return RATE_FIXTURE;
    }) as unknown as QuoteFetcher;
    const result = await fetchVeloraQuote(
      { ...input, toChain: 'matic' as const },
      { fetcher: spy },
    );
    expect(result).toEqual({ status: 'no-route' });
    expect(called).toBe(false);
  });

  it('returns no-route for a chain Velora does not serve without calling the network', async () => {
    let called = false;
    const spy = (async () => {
      called = true;
      return RATE_FIXTURE;
    }) as unknown as QuoteFetcher;
    const result = await fetchVeloraQuote(
      { ...input, fromChain: 'gnosis' as const, toChain: 'gnosis' as const },
      { fetcher: spy },
    );
    expect(result).toEqual({ status: 'no-route' });
    expect(called).toBe(false);
  });

  it('maps a 429 to the rate-limited sentence, never the raw code', async () => {
    // The SDK's FetcherError shape, read structurally (see
    // mapVeloraError): status + response.data.message.
    const error = {
      status: 429,
      response: { data: { message: 'Too Many Requests' } },
      message: 'Too Many Requests',
    };
    const result = await fetchVeloraQuote(input, {
      fetcher: fetcherThrowing(error),
    });
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain('rate-limited');
      expect(result.reason).not.toContain('429');
    }
  });

  it('treats a malformed rate as unavailable, never a partial quote', async () => {
    const result = await fetchVeloraQuote(input, {
      fetcher: fetcherReturning({ destAmount: 'not-a-number' }),
    });
    expect(result.status).toBe('unavailable');
  });
});

describe('buildVeloraSwapTx', () => {
  const quote: VeloraQuote = {
    toAmountBaseUnits: '166126609',
    toAmountMinBaseUnits: '164465342',
    toAmountUsd: '166.08',
    gasUsd: '0.5123',
    tokenTransferProxy: '0x6a000f20005980200259b80c5102003040001068',
    priceRoute: RATE_FIXTURE as unknown as VeloraQuote['priceRoute'],
    fetchedAtMs: Date.now(),
  };
  const input = {
    fromChain: 'eth' as const,
    quote,
    fromToken: NATIVE_ETH,
    toToken: ETH_USDC,
    fromAmountBaseUnits: '100000000000000000',
    fromAddress: FROM,
    toAddress: FROM,
  };

  it('builds the ready-to-sign transaction from the price route', async () => {
    const result = await buildVeloraSwapTx(input, {
      fetcher: fetcherReturning(TX_FIXTURE),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.execution.to).toBe(
      '0x6a000f20005980200259b80c5102003040001068',
    );
    expect(result.execution.valueBaseUnits).toBe('100000000000000000');
    expect(result.execution.data.startsWith('0x876a02f6')).toBe(true);
    expect(result.execution.gasLimitBaseUnits).toBe('215013');
    expect(result.execution.gasPriceBaseUnits).toBe('100579361');
    // C-M03: chain id and sender are read from the provider
    // response, not stamped from the request.
    expect(result.execution.chainId).toBe(1);
    expect(result.execution.from).toBe(FROM);
  });

  it('refuses a built transaction for another chain (C-M03)', async () => {
    const result = await buildVeloraSwapTx(input, {
      fetcher: fetcherReturning({ ...TX_FIXTURE, chainId: 137 }),
    });
    expect(result.status).toBe('unavailable');
  });

  it('refuses a built transaction for another sender (C-M03)', async () => {
    const result = await buildVeloraSwapTx(input, {
      fetcher: fetcherReturning({
        ...TX_FIXTURE,
        from: '0x1111111111111111111111111111111111111111',
      }),
    });
    expect(result.status).toBe('unavailable');
  });

  it('refuses a built transaction pointing at a different contract than the quote proxy (C-M03)', async () => {
    const result = await buildVeloraSwapTx(input, {
      fetcher: fetcherReturning({
        ...TX_FIXTURE,
        to: '0x2222222222222222222222222222222222222222',
      }),
    });
    expect(result.status).toBe('unavailable');
  });

  it('refuses a built transaction that omits the chain id or sender (C-M03)', async () => {
    const { chainId: _chainId, ...noChain } = TX_FIXTURE;
    void _chainId;
    expect(
      (await buildVeloraSwapTx(input, { fetcher: fetcherReturning(noChain) })).status,
    ).toBe('unavailable');
    const { from: _from, ...noFrom } = TX_FIXTURE;
    void _from;
    expect(
      (await buildVeloraSwapTx(input, { fetcher: fetcherReturning(noFrom) })).status,
    ).toBe('unavailable');
  });

  it('uses the module slippage of 1%', () => {
    expect(VELORA_SLIPPAGE_BPS).toBe(100);
  });

  it('sends the caller slippage to the build, defaulting to 1%', async () => {
    const seen: unknown[] = [];
    const recording = (async (arg: unknown) => {
      seen.push(arg);
      return TX_FIXTURE;
    }) as unknown as NonNullable<
      Parameters<typeof buildVeloraSwapTx>[1]
    >['fetcher'];
    const custom = await buildVeloraSwapTx(
      { ...input, slippageBps: 50 },
      { fetcher: recording },
    );
    expect(custom.status).toBe('ok');
    expect(seen).toHaveLength(1);
    expect(
      (seen[0] as { data: { slippage: number } }).data.slippage,
    ).toBe(50);
    const fallback = await buildVeloraSwapTx(input, {
      fetcher: recording,
    });
    expect(fallback.status).toBe('ok');
    expect(seen).toHaveLength(2);
    expect(
      (seen[1] as { data: { slippage: number } }).data.slippage,
    ).toBe(100);
  });

  it('refuses a built transaction whose calldata pays a stranger (Lane B)', async () => {
    const stranger = {
      ...TX_FIXTURE,
      data:
        '0x876a02f6' +
        '0'.repeat(24) +
        '1111111111111111111111111111111111111111' +
        '16345785d8a0000'.padStart(64, '0'),
    };
    const result = await buildVeloraSwapTx(input, {
      fetcher: fetcherReturning(stranger),
    });
    expect(result.status).toBe('unavailable');
  });

  it('reports unavailable when the built transaction is malformed', async () => {
    const result = await buildVeloraSwapTx(input, {
      fetcher: fetcherReturning({ to: 'not-an-address', data: '0x00' }),
    });
    expect(result.status).toBe('unavailable');
  });
});

describe('Velora timeouts are cleared on success (L-25)', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('clears the quote timeout once the quote lands', async () => {
    vi.useFakeTimers();
    const input = {
      fromChain: 'eth' as const,
      toChain: 'eth' as const,
      fromToken: NATIVE_ETH,
      toToken: ETH_USDC,
      fromAmountBaseUnits: '100000000000000000',
      fromAddress: FROM,
    };
    const promise = fetchVeloraQuote(input, {
      fetcher: fetcherReturning({ priceRoute: RATE_FIXTURE }),
      timeoutMs: 60_000,
    });
    await vi.advanceTimersByTimeAsync(0);
    const result = await promise;
    expect(result.status).toBe('ok');
    // Without the clearTimeout the 60 s timer would still be pending
    // here — and would fire later into a race nobody listens to.
    expect(vi.getTimerCount()).toBe(0);
  });

  it('clears the build timeout once the transaction lands', async () => {
    vi.useFakeTimers();
    const quote: VeloraQuote = {
      toAmountBaseUnits: '166126609',
      toAmountMinBaseUnits: '164465342',
      toAmountUsd: '166.08',
      gasUsd: '0.5123',
      tokenTransferProxy: '0x6a000f20005980200259b80c5102003040001068',
      priceRoute: RATE_FIXTURE as unknown as VeloraQuote['priceRoute'],
      fetchedAtMs: Date.now(),
    };
    const promise = buildVeloraSwapTx(
      {
        fromChain: 'eth' as const,
        quote,
        fromToken: NATIVE_ETH,
        toToken: ETH_USDC,
        fromAmountBaseUnits: '100000000000000000',
        fromAddress: FROM,
        toAddress: FROM,
      },
      {
        fetcher: fetcherReturning(TX_FIXTURE),
        timeoutMs: 60_000,
      },
    );
    await vi.advanceTimersByTimeAsync(0);
    const result = await promise;
    expect(result.status).toBe('ok');
    expect(vi.getTimerCount()).toBe(0);
  });
});

describe('unbounded provider fields (iter49)', () => {
  const input = {
    fromChain: 'eth' as const,
    toChain: 'eth' as const,
    fromToken: NATIVE_ETH,
    toToken: ETH_USDC,
    fromAmountBaseUnits: '100000000000000000',
    fromAddress: FROM,
  };

  it('refuses a quote whose retained route is oversized', async () => {
    const result = await fetchVeloraQuote(input, {
      fetcher: fetcherReturning({
        priceRoute: { ...RATE_FIXTURE, bestRoute: ['x'.repeat(1_000_001)] },
      }),
    });
    expect(result.status).toBe('unavailable');
  });

  it('does not scan an unbounded error message for no-route', async () => {
    const result = await fetchVeloraQuote(input, {
      fetcher: fetcherThrowing(new Error('x'.repeat(5_000) + ' no route')),
    });
    expect(result.status).toBe('unavailable');
  });

  it('refuses oversized execution calldata and quantities', async () => {
    const quote: VeloraQuote = {
      toAmountBaseUnits: '166126609',
      toAmountMinBaseUnits: '164465342',
      toAmountUsd: '166.08',
      gasUsd: '0.5123',
      tokenTransferProxy: '0x6a000f20005980200259b80c5102003040001068',
      priceRoute: RATE_FIXTURE as unknown as VeloraQuote['priceRoute'],
      fetchedAtMs: Date.now(),
    };
    const buildInput = {
      fromChain: 'eth' as const,
      quote,
      fromToken: NATIVE_ETH,
      toToken: ETH_USDC,
      fromAmountBaseUnits: '100000000000000000',
      fromAddress: FROM,
      toAddress: FROM,
    };
    const bigData = await buildVeloraSwapTx(buildInput, {
      fetcher: fetcherReturning({
        ...TX_FIXTURE,
        data: '0x' + 'ab'.repeat(100_001),
      }),
    });
    expect(bigData.status).toBe('unavailable');
    const bigValue = await buildVeloraSwapTx(buildInput, {
      fetcher: fetcherReturning({ ...TX_FIXTURE, value: '9'.repeat(1_001) }),
    });
    expect(bigValue.status).toBe('unavailable');
    // An oversized gas estimate is dropped to null (the
    // screen fills it from live fees), never converted whole.
    const bigGas = await buildVeloraSwapTx(buildInput, {
      fetcher: fetcherReturning({ ...TX_FIXTURE, gas: '9'.repeat(1_001) }),
    });
    expect(bigGas.status).toBe('ok');
    if (bigGas.status === 'ok') {
      expect(bigGas.execution.gasLimitBaseUnits).toBeNull();
    }
  });
});
