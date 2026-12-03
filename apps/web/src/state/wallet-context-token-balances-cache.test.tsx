// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import {
  WalletProvider,
  useWallet,
} from './wallet-context';
import type { WalletContextValue } from './wallet-context';
import { createVault, deleteVault } from '../wallet/vault';
import { setPassphraseUsed } from '../wallet/passphrase';
import { registerAdapter } from '../wallet/adapters';
import type { ChainAdapter } from '../wallet/adapters/types';
import { tokenKey } from '../wallet/tokens';
import type { AdapterBalance, AdapterResult } from '../wallet/adapters/types';
import {
  fetchTokenBalance,
  fetchTokenBalances,
} from '../wallet/adapters/token-balances';

// Lane W (§75 still-open (4)): token balances are cached like chain
// balances (last-good `bawa:token-balances-cache:v1`, 10-minute TTL),
// so a repeat open renders the token rows from cache first (marked
// stale) instead of loading skeletons. The capability registry is
// mocked to verified so the vault path is exercised. Only
// availableFor is overridden — the rest comes from the real module.
vi.mock('../wallet/chains', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: () => ['btc', 'eth', 'trx', 'ton'],
  };
});

// The token-balance module is dynamically imported by
// refreshTokenBalances; stub both read paths (the per-token read and
// the Multicall3 batch read — ETH carries six default tokens, so it
// takes the batch path). Every stubbed read answers 1,000,000 base
// units (1 USDC) so the cache write is observable.
const tokenCalls: Record<string, number> = {};

function okTokenBalance(): AdapterResult<AdapterBalance> {
  return {
    status: 'ok',
    data: {
      chain: 'eth',
      address: 'test',
      networkId: 'test',
      valueBaseUnits: '1000000',
      decimals: 6,
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  };
}

vi.mock('../wallet/adapters/token-balances', () => ({
  fetchTokenBalance: vi.fn(async (input: { chain: string; contract: string }) => {
    tokenCalls[`${input.chain}:${input.contract.toLowerCase()}`] =
      (tokenCalls[`${input.chain}:${input.contract.toLowerCase()}`] ?? 0) + 1;
    return okTokenBalance();
  }),
  fetchTokenBalances: vi.fn(
    async (input: { chain: string; tokens: { contract: string }[] }) => {
      for (const token of input.tokens) {
        tokenCalls[`${input.chain}:${token.contract.toLowerCase()}`] =
          (tokenCalls[`${input.chain}:${token.contract.toLowerCase()}`] ?? 0) + 1;
      }
      return input.tokens.map(() => okTokenBalance());
    },
  ),
}));

// Published wallet-core TREZOR BIP-39 vector (public test data, test-only):
// passphrase "TREZOR" derives ETH 0x27Ef5cDBe01777D62438AfFeb695e33fC2335979.
const VECTOR_MNEMONIC =
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
const VECTOR_ETH = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
const TEST_PASSWORD = 'lane-w-token-cache-test-password-123';
const TEST_PROFILES = [
  'bawa-btc-bip84-v1',
  'bawa-evm-bip44-v1',
  'bawa-trx-bip44-v1',
  'bawa-ton-v4r2-v1',
];
const TOKEN_BALANCE_CACHE_KEY = 'bawa:token-balances-cache:v1';
const USDC_KEY = tokenKey('eth', '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48');
const OTHER_ADDRESS = '0x0000000000000000000000000000000000000001';

// Native balances refresh alongside the vault (refreshVaultAccounts
// runs refreshBalances); stub adapters keep those reads hermetic —
// the token reads are stubbed at the module boundary above.
function stubAdapter(chain: ChainAdapter['chain']): ChainAdapter {
  return {
    chain,
    networkId: 'test',
    getBalance: async () => ({
      status: 'ok',
      data: {
        chain,
        address: 'test',
        networkId: 'test',
        valueBaseUnits: '0',
        decimals: 18,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    }),
    getHistory: async () => ({
      status: 'ok' as const,
      data: [],
      source: 'stub',
      fetchedAt: 0,
    }),
    estimateFee: async () => ({
      status: 'unavailable',
      reason: 'stub',
    }),
    getTxInputs: async () => ({
      status: 'unavailable',
      reason: 'stub',
    }),
    broadcast: async () => {
      throw new Error('Sending funds is switched off until it is separately approved.');
    },
  };
}

function registerStubAdapters(): void {
  registerAdapter(stubAdapter('eth'));
  registerAdapter(stubAdapter('btc'));
  registerAdapter(stubAdapter('trx'));
  registerAdapter(stubAdapter('ton'));
}

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

let latest: WalletContextValue | undefined;
const firstTokenRenders: Array<{ status: string; stale?: boolean; value?: string }> = [];

function Probe() {
  latest = useWallet();
  if (firstTokenRenders.length === 0) {
    const usdc = latest.tokenBalances[USDC_KEY];
    firstTokenRenders.push({
      status: usdc?.status ?? 'missing',
      stale: usdc?.stale,
      value: usdc?.value,
    });
  }
  return null;
}

async function mountProvider() {
  registerStubAdapters();
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <WalletProvider>
        <Probe />
      </WalletProvider>,
    );
  });
  return {
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

async function waitFor(condition: () => boolean): Promise<boolean> {
  for (let i = 0; i < 100; i += 1) {
    if (condition()) return true;
    await act(async () => {
      await new Promise((resolve) => {
        setTimeout(resolve, 100);
      });
    });
  }
  return condition();
}

function tick(): Promise<void> {
  return act(async () => {
    await new Promise((resolve) => {
      setTimeout(resolve, 0);
    });
  });
}

async function createVaultAndFetchTokens(): Promise<void> {
  // The TREZOR passphrase, as in the lane-g rehydration test: with it,
  // the vector mnemonic derives VECTOR_ETH, so the tests below can
  // assert the cache is keyed by that address.
  setPassphraseUsed(true);
  await act(async () => {
    await createVault(VECTOR_MNEMONIC, TEST_PASSWORD, TEST_PROFILES, 'TREZOR');
    await latest?.refreshVaultAccounts();
  });
  await act(async () => {
    await latest?.refreshTokenBalances();
  });
  await waitFor(() => latest?.tokenBalances[USDC_KEY]?.status === 'available');
}

function readTokenCache(): unknown {
  return JSON.parse(localStorage.getItem(TOKEN_BALANCE_CACHE_KEY) ?? '{}');
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  setPassphraseUsed(false);
  latest = undefined;
  firstTokenRenders.length = 0;
  for (const key of Object.keys(tokenCalls)) delete tokenCalls[key];
});

describe('wallet context — token-balances cache (Lane W, §75 still-open (4))', () => {
  // Each test gets 60 s, not the 20 s default: a test mounts the
  // provider, creates the vault (WASM derivation of four profiles) and
  // refreshes every default token — under a loaded sandbox that flow
  // alone runs 9–15 s, and the 20 s budget timed out at mount when the
  // machine was busy (2026-11-30: 5/6 failed on timeouts, then 6/6
  // green alone). Same 60 s precedent as import-wallet.test.tsx.
  it('writes fetched token balances to the cache, keyed by token + address', async () => {
    const mounted = await mountProvider();
    try {
      await createVaultAndFetchTokens();
      expect(latest?.tokenBalances[USDC_KEY]).toMatchObject({
        status: 'available',
        value: '1000000',
      });
      const raw = localStorage.getItem(TOKEN_BALANCE_CACHE_KEY);
      expect(raw).not.toBeNull();
      const stored = readTokenCache() as {
        version: number;
        tokenBalances: Record<string, { address: string; status: string; value: string; fetchedAtMs: number }>;
      };
      expect(stored.version).toBe(1);
      expect(stored.tokenBalances[USDC_KEY]?.address).toBe(VECTOR_ETH);
      expect(stored.tokenBalances[USDC_KEY]?.status).toBe('available');
      expect(stored.tokenBalances[USDC_KEY]?.value).toBe('1000000');
      expect(Date.now() - (stored.tokenBalances[USDC_KEY]?.fetchedAtMs ?? 0)).toBeLessThan(60_000);
      // Addresses are public; the mnemonic must never be persisted.
      expect(raw).not.toContain('ripple');
      expect(raw).not.toContain('scissors');
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);

  it('rehydrates cached token balances as stale on remount without a new fetch', async () => {
    const mounted = await mountProvider();
    try {
      await createVaultAndFetchTokens();
      expect(tokenCalls[USDC_KEY]).toBe(1);
    } finally {
      await mounted.cleanup();
    }

    // Remount without clearing storage: a reload rehydrates the cached
    // token balance (labelled stale) with no new token fetch — the
    // provider does not boot-wire token refreshes, so nothing re-fetches
    // until a screen mounts.
    firstTokenRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstTokenRenders[0]).toEqual({ status: 'available', stale: true, value: '1000000' });
      await waitFor(() => latest?.hydrating === false);
      await tick();
      await tick();
      expect(tokenCalls[USDC_KEY]).toBe(1);
      expect(latest?.tokenBalances[USDC_KEY]?.status).toBe('available');
      expect(latest?.tokenBalances[USDC_KEY]?.value).toBe('1000000');
      expect(latest?.tokenBalances[USDC_KEY]?.stale).toBe(true);
    } finally {
      await remounted.cleanup();
    }
  }, 60_000);

  it('ignores an expired cache entry at boot and re-fetches', async () => {
    localStorage.setItem(
      TOKEN_BALANCE_CACHE_KEY,
      JSON.stringify({
        version: 1,
        tokenBalances: {
          [USDC_KEY]: {
            address: VECTOR_ETH,
            status: 'available',
            value: '999999',
            fetchedAtMs: Date.now() - 11 * 60 * 1000,
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      // The expired row never renders: the first paint has no cached
      // value, and the fresh fetch's value wins.
      expect(firstTokenRenders[0]?.status).not.toBe('available');
      await createVaultAndFetchTokens();
      expect(latest?.tokenBalances[USDC_KEY]?.value).toBe('1000000');
      expect(latest?.tokenBalances[USDC_KEY]?.stale).not.toBe(true);
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);

  it('ignores a cache entry for another address', async () => {
    localStorage.setItem(
      TOKEN_BALANCE_CACHE_KEY,
      JSON.stringify({
        version: 1,
        tokenBalances: {
          [USDC_KEY]: {
            address: OTHER_ADDRESS,
            status: 'available',
            value: '999999',
            fetchedAtMs: Date.now(),
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      expect(firstTokenRenders[0]?.value).not.toBe('999999');
      await createVaultAndFetchTokens();
      expect(latest?.tokenBalances[USDC_KEY]?.value).toBe('1000000');
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);

  it('a corrupt cache never breaks boot (replaced by a good write)', async () => {
    localStorage.setItem(TOKEN_BALANCE_CACHE_KEY, 'not json{{{');
    const mounted = await mountProvider();
    try {
      await createVaultAndFetchTokens();
      expect(latest?.tokenBalances[USDC_KEY]?.status).toBe('available');
      expect(latest?.tokenBalances[USDC_KEY]?.value).toBe('1000000');
      const stored = readTokenCache() as {
        version: number;
        tokenBalances: Record<string, { address: string; value: string }>;
      };
      expect(stored.version).toBe(1);
      expect(stored.tokenBalances[USDC_KEY]?.address).toBe(VECTOR_ETH);
      expect(stored.tokenBalances[USDC_KEY]?.value).toBe('1000000');
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);

  it('never seeds a mainnet token balance while devnet is on', async () => {
    // TEMPORARY devnet mode: token balances are mainnet reads, so the
    // refresh resolves devnet-no-tokens — the cache must not smuggle a
    // mainnet value onto the first paint either (same leakage rule).
    localStorage.setItem('bawa-devnet-enabled', '1');
    localStorage.setItem(
      TOKEN_BALANCE_CACHE_KEY,
      JSON.stringify({
        version: 1,
        tokenBalances: {
          [USDC_KEY]: {
            address: VECTOR_ETH,
            status: 'available',
            value: '1000000',
            fetchedAtMs: Date.now(),
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      expect(firstTokenRenders[0]?.value).not.toBe('1000000');
      expect(firstTokenRenders[0]?.status).not.toBe('available');
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);

  it('a throwing batch read stores an error, not a stuck loading state, and the pass re-runs (1C-F06)', async () => {
    const mounted = await mountProvider();
    try {
      await createVaultAndFetchTokens();
      expect(latest?.tokenBalances[USDC_KEY]?.status).toBe('available');
      // ETH carries several default tokens, so it takes the
      // Multicall3 batch path. Make the batch throw from here on.
      // (Six chains batch — eth, base, matic, arb, op, avax — so the
      // count below is the ETH batch only, one call per pass.)
      let ethBatchCalls = 0;
      vi.mocked(fetchTokenBalances).mockImplementation(async (input: {
        chain: string;
        tokens: { contract: string }[];
        ownerAddress: string;
      }) => {
        if (input.chain === 'eth') ethBatchCalls += 1;
        throw new Error('boom');
      });
      try {
        // The rejection contract is preserved: the refresh rejects
        // with the batch's error, after the other tokens land.
        await act(async () => {
          await expect(
            latest?.refreshTokenBalances({ force: true }),
          ).rejects.toThrow('boom');
        });
        expect(ethBatchCalls).toBe(1);
        // …but the tokens are not left in their start state
        // (refreshing with last-good data): the throw is stored like
        // a failed result — stale-available with the house reason,
        // the same shape an error result stores.
        expect(latest?.tokenBalances[USDC_KEY]).toMatchObject({
          status: 'available',
          stale: true,
          refreshing: false,
          reason: 'fetch-failed',
        });
        // …and the pass is stamped failed, so the immediate
        // non-forced refresh re-runs the batch instead of the
        // freshness guard suppressing it. The re-run throws again.
        await act(async () => {
          await latest?.refreshTokenBalances().catch(() => {});
        });
        expect(ethBatchCalls).toBe(2);
      } finally {
        // Restore the counting ok implementation for the next test
        // in this file (beforeEach clears the counts, not the mocks).
        vi.mocked(fetchTokenBalances).mockImplementation(async (input: {
          chain: string;
          tokens: { contract: string }[];
        }) => {
          for (const token of input.tokens) {
            tokenCalls[`${input.chain}:${token.contract.toLowerCase()}`] =
              (tokenCalls[`${input.chain}:${token.contract.toLowerCase()}`] ?? 0) + 1;
          }
          return input.tokens.map(() => okTokenBalance());
        });
      }
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);

  it('a throwing per-token read stores an error, not a stuck loading state, and the pass re-runs (1C-F06)', async () => {
    const TRX_USDT_KEY = tokenKey('trx', 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t');
    const mounted = await mountProvider();
    try {
      await createVaultAndFetchTokens();
      expect(latest?.tokenBalances[TRX_USDT_KEY]?.status).toBe('available');
      // TRX carries one default token, so it takes the per-token
      // path. Make the per-token read throw from here on. (TRX, TON
      // and BSC take this path, so the count below is the TRX read
      // only, one call per pass.)
      let trxTokenCalls = 0;
      vi.mocked(fetchTokenBalance).mockImplementation(async (input: {
        chain: string;
        contract: string;
      }) => {
        if (input.chain === 'trx') trxTokenCalls += 1;
        throw new Error('boom');
      });
      try {
        await act(async () => {
          await expect(
            latest?.refreshTokenBalances({ force: true }),
          ).rejects.toThrow('boom');
        });
        expect(trxTokenCalls).toBe(1);
        expect(latest?.tokenBalances[TRX_USDT_KEY]).toMatchObject({
          status: 'available',
          stale: true,
          refreshing: false,
          reason: 'fetch-failed',
        });
        await act(async () => {
          await latest?.refreshTokenBalances().catch(() => {});
        });
        expect(trxTokenCalls).toBe(2);
      } finally {
        vi.mocked(fetchTokenBalance).mockImplementation(async (input: {
          chain: string;
          contract: string;
        }) => {
          tokenCalls[`${input.chain}:${input.contract.toLowerCase()}`] =
            (tokenCalls[`${input.chain}:${input.contract.toLowerCase()}`] ?? 0) + 1;
          return okTokenBalance();
        });
      }
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);
});
