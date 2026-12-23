// Lane P2 split tests: Velora router/spender pinning.
// The pinned AugustusSwapper comes from real live fixtures
// (2026-12-24, all 7 offered chains + an ERC-20-source quote —
// see velora-quotes.ts module note). A provider response naming
// any other router/spender must refuse in the library itself.
import { describe, expect, it, vi } from 'vitest';
import {
  VELORA_ROUTER_ADDRESS,
  buildVeloraSwapTx,
  fetchVeloraQuote,
  isPinnedVeloraRouter,
  type VeloraQuote,
} from './velora-quotes';
import type { SwapTokenChoice } from './swap-quotes';

const NATIVE: SwapTokenChoice = { kind: 'native', symbol: 'ETH', decimals: 18 };
const USDC: SwapTokenChoice = {
  kind: 'token',
  contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
  symbol: 'USDC',
  decimals: 6,
};
const FROM = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const EVIL = '0x1111111111111111111111111111111111111111';

type QuoteFetcher = NonNullable<Parameters<typeof fetchVeloraQuote>[1]>['fetcher'];
const fetcherReturning = (body: unknown) =>
  (async () => body) as unknown as QuoteFetcher;

function quoteWithProxy(proxy: string): VeloraQuote {
  return {
    toAmountBaseUnits: '152223999',
    toAmountMinBaseUnits: '150701759',
    toAmountUsd: null,
    gasUsd: null,
    tokenTransferProxy: proxy,
    priceRoute: {} as VeloraQuote['priceRoute'],
    fetchedAtMs: Date.now(),
  };
}

describe('Velora router pinning (Lane P2)', () => {
  it('pins exactly the live-fixture AugustusSwapper', () => {
    expect(VELORA_ROUTER_ADDRESS).toBe(
      '0x6a000f20005980200259b80c5102003040001068',
    );
    expect(isPinnedVeloraRouter(VELORA_ROUTER_ADDRESS)).toBe(true);
    expect(
      isPinnedVeloraRouter('0x6A000F20005980200259B80C5102003040001068'),
    ).toBe(true);
    expect(isPinnedVeloraRouter(EVIL)).toBe(false);
    expect(isPinnedVeloraRouter(null)).toBe(false);
  });

  it('refuses a quote naming a non-pinned spender', async () => {
    const result = await fetchVeloraQuote(
      {
        fromChain: 'eth',
        toChain: 'eth',
        fromToken: NATIVE,
        toToken: USDC,
        fromAmountBaseUnits: '100000000000000000',
        fromAddress: FROM,
      },
      {
        fetcher: fetcherReturning({
          priceRoute: {
            destAmount: '152223999',
            tokenTransferProxy: EVIL,
            bestRoute: [],
          },
        }),
      },
    );
    expect(result.status).toBe('unavailable');
  });

  it('accepts the pinned proxy from a live-shaped quote', async () => {
    const result = await fetchVeloraQuote(
      {
        fromChain: 'eth',
        toChain: 'eth',
        fromToken: NATIVE,
        toToken: USDC,
        fromAmountBaseUnits: '100000000000000000',
        fromAddress: FROM,
      },
      {
        fetcher: fetcherReturning({
          priceRoute: {
            destAmount: '152213446',
            tokenTransferProxy: VELORA_ROUTER_ADDRESS,
            bestRoute: [],
          },
        }),
      },
    );
    expect(result.status).toBe('ok');
  });

  it('refuses to build from a hand-made quote with a non-pinned proxy, without network', async () => {
    const fetcher = vi.fn(async () => ({}));
    const result = await buildVeloraSwapTx(
      {
        fromChain: 'eth',
        quote: quoteWithProxy(EVIL),
        fromToken: NATIVE,
        toToken: USDC,
        fromAmountBaseUnits: '100000000000000000',
        fromAddress: FROM,
        toAddress: FROM,
      },
      { fetcher: fetcher as unknown as QuoteFetcher },
    );
    expect(result.status).toBe('unavailable');
    expect(fetcher).not.toHaveBeenCalled();
  });

  it('refuses a buildTx whose `to` is not the pinned router', async () => {
    const result = await buildVeloraSwapTx(
      {
        fromChain: 'eth',
        quote: quoteWithProxy(VELORA_ROUTER_ADDRESS),
        fromToken: NATIVE,
        toToken: USDC,
        fromAmountBaseUnits: '100000000000000000',
        fromAddress: FROM,
        toAddress: FROM,
      },
      {
        fetcher: fetcherReturning({
          to: EVIL,
          from: FROM,
          value: '100000000000000000',
          data: '0x876a02f6',
          chainId: 1,
          gas: '215013',
          gasPrice: '100579361',
        }),
      },
    );
    expect(result.status).toBe('unavailable');
  });

  it('offers no Velora route on Fantom (live API refuses network 250)', async () => {
    const fetcher = vi.fn(async () => ({}));
    const result = await fetchVeloraQuote(
      {
        fromChain: 'fantom',
        toChain: 'fantom',
        fromToken: NATIVE,
        toToken: USDC,
        fromAmountBaseUnits: '100000000000000000',
        fromAddress: FROM,
      },
      { fetcher: fetcher as unknown as QuoteFetcher },
    );
    expect(result).toEqual({ status: 'no-route' });
    expect(fetcher).not.toHaveBeenCalled();
  });
});
