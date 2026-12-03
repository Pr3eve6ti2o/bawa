import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { checkSwapTokenRisk } from './swap-risk';
import { resetTokenVerificationCaches } from './token-verification';

// Phase 4 (3B F15): the pre-swap risk check — a banned token refuses
// the quote, an unverified token warns, a verified token passes.
const BANNED_MINT = `B${'1'.repeat(43)}`;
const VERIFIED_MINT = `V${'1'.repeat(43)}`;
const UNKNOWN_MINT = `U${'1'.repeat(43)}`;

function stubFetch(): ReturnType<typeof vi.fn> {
  return vi.fn(async (url: string) => {
    if (url.includes('banned-tokens.csv')) {
      return {
        ok: true,
        status: 200,
        text: async () => `Mint\n${BANNED_MINT}\n`,
      };
    }
    if (url.includes('validated-tokens.csv')) {
      return {
        ok: true,
        status: 200,
        text: async () =>
          `Name,Symbol,Mint,Decimals,LogoURI,Community Validated\nVerified Token,VT,${VERIFIED_MINT},6,https://example.com/icon.png,true\n`,
      };
    }
    return { ok: false, status: 404, text: async () => '' };
  });
}

beforeEach(() => {
  resetTokenVerificationCaches();
  vi.stubGlobal('fetch', stubFetch());
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('checkSwapTokenRisk', () => {
  it('passes a native-to-native swap without touching the lists', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'matic',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: { kind: 'native', symbol: 'MATIC', decimals: 18 },
    });
    expect(risk).toEqual({ status: 'ok' });
  });

  it('blocks a swap receiving a banned token', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'sol',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: {
        kind: 'token',
        contract: BANNED_MINT,
        symbol: 'BAD',
        decimals: 6,
      },
    });
    expect(risk.status).toBe('blocked');
    if (risk.status === 'blocked') {
      expect(risk.reason).toContain('banned-token list');
    }
  });

  it('blocks a swap selling a banned token', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'sol',
      toChain: 'eth',
      fromToken: {
        kind: 'token',
        contract: BANNED_MINT,
        symbol: 'BAD',
        decimals: 6,
      },
      toToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
    });
    expect(risk.status).toBe('blocked');
  });

  // 1A-F17: when the banned list cannot be fetched the swap is
  // still refused (fail closed), but the reason must say the list
  // could not be checked — the token is not known-banned.
  it('blocks a swap when the banned list cannot be checked, without calling the token banned', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new Error('fetch failed');
      }),
    );
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'sol',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: {
        kind: 'token',
        contract: VERIFIED_MINT,
        symbol: 'VT',
        decimals: 6,
      },
    });
    expect(risk.status).toBe('blocked');
    if (risk.status === 'blocked') {
      expect(risk.reason).toContain('could not be checked');
      expect(risk.reason).not.toContain('is on the banned-token list');
    }
  });

  it('warns on a swap receiving an unverified token', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'sol',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: {
        kind: 'token',
        contract: UNKNOWN_MINT,
        symbol: 'NEW',
        decimals: 6,
      },
    });
    expect(risk.status).toBe('unverified');
    if (risk.status === 'unverified') {
      expect(risk.reason).toContain('not on any verified token list');
    }
  });

  it('passes a swap receiving a verified token', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'sol',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: {
        kind: 'token',
        contract: VERIFIED_MINT,
        symbol: 'VT',
        decimals: 6,
      },
    });
    expect(risk).toEqual({ status: 'ok' });
  });

  // L-30: the old gate was "any EVM chain", so a token received on
  // one of the 43 EVM chains no trusted list covers warned as
  // unverified even though no list could ever have verified it.
  // PulseChain (369) is in no list: 1inch, Uniswap, PancakeSwap
  // and Bitget all skip it — the quote must pass without a warning.
  it('passes a swap receiving a token on a chain no list covers', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'pulsechain',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: {
        kind: 'token',
        contract: `0x${'1234'.repeat(10)}`,
        symbol: 'PLS',
        decimals: 18,
      },
    });
    expect(risk).toEqual({ status: 'ok' });
  });

  it('warns on a swap receiving an unverified token on a covered EVM chain', async () => {
    const risk = await checkSwapTokenRisk({
      fromChain: 'eth',
      toChain: 'eth',
      fromToken: { kind: 'native', symbol: 'ETH', decimals: 18 },
      toToken: {
        kind: 'token',
        contract: `0x${'1234'.repeat(10)}`,
        symbol: 'NEW',
        decimals: 18,
      },
    });
    expect(risk.status).toBe('unverified');
    if (risk.status === 'unverified') {
      expect(risk.reason).toContain('not on any verified token list');
    }
  });
});
