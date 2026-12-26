// LI.FI diamond pinning tests — lane P2.5 completion, 2026-12-24.
// Attacker-variant refusals: a quote naming any router or approval
// spender other than the pinned LiFiDiamond for the source chain
// must parse display-only (execution null), never signable.
import { describe, expect, it } from 'vitest';
import {
  LIFI_DIAMOND_BY_CHAIN_ID,
  isPinnedLifiDiamond,
  lifiDiamondFor,
} from './lifi-diamond';
import { fetchSwapQuote, type SwapQuoteInput } from './swap-quotes';

const CANONICAL = '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE';
const ATTACKER = '0x000000000000000000000000000000000000dEaD';

const INPUT: SwapQuoteInput = {
  fromChain: 'eth',
  toChain: 'matic',
  fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
  toToken: {
    kind: 'token',
    contract: '0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359',
    symbol: 'USDC',
    decimals: 6,
  },
  fromAmountBaseUnits: '100000000000000000',
  fromAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
  toAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
};

function quoteFetch(body: Record<string, unknown>): typeof fetch {
  return (async () =>
    new Response(JSON.stringify(body), {
      status: 200,
      headers: { 'content-type': 'application/json' },
    })) as unknown as typeof fetch;
}

function lifiBody(
  to: string,
  extra: Record<string, unknown> = {},
  estimateExtra: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    tool: 'across',
    // A031: provider echoes the request identity.
    action: {
      fromToken: {
        address: '0x0000000000000000000000000000000000000000',
        chainId: 1,
        symbol: 'ETH',
        decimals: 18,
      },
      toToken: {
        address: '0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359',
        chainId: 137,
        symbol: 'USDC',
        decimals: 6,
      },
      fromAmount: INPUT.fromAmountBaseUnits,
      toAddress: INPUT.toAddress,
    },
    estimate: {
      toAmount: '167627101',
      toAmountMin: '165950830',
      approvalAddress: CANONICAL,
      ...estimateExtra,
    },
    transactionRequest: {
      to,
      data: '0x736eac0b000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e000000000000000000000000000000000000000000000000016345785d8a00000000000000000000000000000000000000000000000000000000000009e4356e',
      value: '0x16345785d8a0000',
      gasPrice: '0x5f5e100',
      gasLimit: '0x30d40',
      from: INPUT.fromAddress,
      chainId: 1,
      ...extra,
    },
  };
}

describe('lifi diamond table', () => {
  it('pins the canonical diamond on Ethereum, Base and Arbitrum', () => {
    expect(lifiDiamondFor(1)).toBe(CANONICAL);
    expect(lifiDiamondFor(8453)).toBe(CANONICAL);
    expect(lifiDiamondFor(42161)).toBe(CANONICAL);
  });

  it('pins the non-canonical Linea and zkSync diamonds', () => {
    expect(lifiDiamondFor(59144)).toBe(
      '0xDE1E598b81620773454588B85D6b5D4eEC32573e',
    );
    expect(lifiDiamondFor(324)).toBe(
      '0x341e94069f53234fE6DabeF707aD424830525715',
    );
  });

  it('has no pin for chains LI.FI publishes no diamond for', () => {
    expect(lifiDiamondFor(250)).toBeNull();
    expect(lifiDiamondFor(999999)).toBeNull();
    expect(isPinnedLifiDiamond(250, CANONICAL)).toBe(false);
  });

  it('every entry is a well-formed address', () => {
    for (const address of Object.values(LIFI_DIAMOND_BY_CHAIN_ID)) {
      expect(address).toMatch(/^0x[0-9a-fA-F]{40}$/);
    }
    expect(Object.keys(LIFI_DIAMOND_BY_CHAIN_ID)).toHaveLength(44);
  });
});

describe('lifi quote execution pinning', () => {
  it('accepts the pinned diamond as router and spender', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: quoteFetch(lifiBody(CANONICAL)),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution?.to).toBe(CANONICAL);
  });

  it('accepts the pinned diamond in lower case', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: quoteFetch(lifiBody(CANONICAL.toLowerCase())),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).not.toBeNull();
  });

  it('refuses an attacker-named router, quote stays display-only', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: quoteFetch(lifiBody(ATTACKER)),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toBeNull();
    expect(result.quote.toAmountBaseUnits).toBe('167627101');
  });

  it('refuses an attacker approval spender even with the pinned router', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: quoteFetch(
        lifiBody(CANONICAL, {}, { approvalAddress: ATTACKER }),
      ),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toBeNull();
  });

  it('refuses a transaction priced for another chain', async () => {
    const result = await fetchSwapQuote(INPUT, {
      fetchFn: quoteFetch(lifiBody(CANONICAL, { chainId: 137 })),
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toBeNull();
  });

  it('refuses execution from a chain with no pinned diamond', async () => {
    // Fantom (250): Bawa supports it, LI.FI publishes no diamond.
    const body = lifiBody(CANONICAL, { chainId: 250 });
    (body.action as { fromToken: { chainId: number } }).fromToken.chainId =
      250;
    const result = await fetchSwapQuote(
      { ...INPUT, fromChain: 'fantom' },
      { fetchFn: quoteFetch(body) },
    );
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.quote.execution).toBeNull();
  });
});
