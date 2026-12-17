// @vitest-environment jsdom
// A-F13 (Deep Audit 2 follow-up): the balance fan-out. A fresh load
// fires one native read per fetchable chain plus one token read per
// token chain, and a repeat load re-fired all of it. These tests pin
// the four mechanisms that cut the burst: the fresh-cache skip
// (repeat pass fires zero adapter reads), the forced pass (Refresh /
// Retry still re-fetches), the two-wave native pass (non-enabled
// chains wait for the enabled wave), and the rate-limit brake (a
// 429 storm short-circuits the next pass). Adapters are mocked; the
// provider, the passes and the caches are real. Fixture mnemonic is
// the standard public BIP-39 test vector — disposable test data,
// never a real secret.
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { WalletProvider, useWallet } from './wallet-context';
import type { WalletContextValue } from './wallet-context';
import {
  BALANCE_RATE_LIMITED_REASON,
  isRateLimitReason,
} from './wallet-context';
import { ensureAdapters, ensureDevnetAdapters } from './ensure-adapters';
import {
  fetchTokenBalance,
  fetchTokenBalances,
} from '../wallet/adapters/token-balances';
import type {
  AdapterBalance,
  AdapterResult,
  ChainAdapter,
} from '../wallet/adapters/types';
import type { ChainId } from '../wallet/chains';
import { ENABLED_CHAINS_KEY } from '../wallet/tokens';
import {
  createVault,
  deleteVault,
} from '../wallet/vault';
import { TEST_VAULT_PROFILE_IDS } from './test-helpers';

vi.mock('./ensure-adapters', () => ({
  ensureAdapters: vi.fn(),
  ensureDevnetAdapters: vi.fn(),
}));

vi.mock('../wallet/adapters/token-balances', () => ({
  fetchTokenBalance: vi.fn(),
  fetchTokenBalances: vi.fn(),
}));

// Standard public BIP-39 test vector — disposable test data, never a real secret.
const TEST_MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
const TEST_PASSWORD = 'test-password-123';
const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const sleep = (ms: number): Promise<void> =>
  new Promise((resolve) => {
    setTimeout(resolve, ms);
  });

function okBalance(chain: ChainId): AdapterResult<AdapterBalance> {
  return {
    status: 'ok',
    data: {
      chain,
      address: '0x0000000000000000000000000000000000000001',
      networkId: 'eip155:1',
      valueBaseUnits: '1000000000000000000',
      decimals: 18,
      source: 'test',
      fetchedAt: Date.now(),
    },
    source: 'test',
    fetchedAt: Date.now(),
  } as unknown as AdapterResult<AdapterBalance>;
}

function rateLimitBalance(): AdapterResult<AdapterBalance> {
  return {
    status: 'error',
    reason: 'HTTP 429 Too Many Requests',
  } as unknown as AdapterResult<AdapterBalance>;
}

type BehaviorMode = 'ok' | 'rate-limit' | 'hold-wave-1';
const behavior: { mode: BehaviorMode } = { mode: 'ok' };
// One held promise per getBalance call, not one per chain:
// refreshVaultAccounts starts a background refreshBalances pass
// when derivation finishes, so a test pass can run beside it and
// the same chain can hold two promises at once. Keeping only the
// last one would strand the first until its 5 s first-pass
// timeout — the wave test proved it (5,687 ms alone).
const held = new Map<ChainId, Array<(value: AdapterResult<AdapterBalance>) => void>>();

function holdableBalance(chain: ChainId): Promise<AdapterResult<AdapterBalance>> {
  return new Promise((resolve) => {
    const list = held.get(chain) ?? [];
    list.push(resolve);
    held.set(chain, list);
  });
}

function releaseHeld(): void {
  for (const [chain, resolvers] of held) {
    for (const resolve of resolvers) resolve(okBalance(chain));
  }
}

const fakeAdapters: Partial<Record<ChainId, { getBalance: ReturnType<typeof vi.fn> }>> = {};

function makeFakeAdapter(chain: ChainId): { getBalance: ReturnType<typeof vi.fn> } {
  const getBalance = vi.fn(async () => {
    if (behavior.mode === 'rate-limit') return rateLimitBalance();
    if (
      behavior.mode === 'hold-wave-1'
      && (chain === 'btc' || chain === 'trx' || chain === 'ton')
    ) {
      return holdableBalance(chain);
    }
    return okBalance(chain);
  });
  return { getBalance };
}

function totalGetBalanceCalls(): number {
  let total = 0;
  for (const adapter of Object.values(fakeAdapters)) {
    total += (adapter?.getBalance.mock.calls.length ?? 0);
  }
  return total;
}

function fetchableChains(): ChainId[] {
  return (Object.keys(fakeAdapters) as ChainId[]).filter(
    (chain) => (fakeAdapters[chain]?.getBalance.mock.calls.length ?? 0) > 0,
  );
}

let latest: WalletContextValue | undefined;

function Probe() {
  latest = useWallet();
  return null;
}

async function mountProvider() {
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
  let cleaned = false;
  return {
    div,
    cleanup: async () => {
      if (cleaned) return;
      cleaned = true;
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

async function mountVault() {
  const mounted = await mountProvider();
  await act(async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    await latest?.refreshVaultAccounts();
  });
  // Let the derivation hydration settle so vaultAddresses are in state.
  await act(async () => {
    await sleep(100);
  });
  return mounted;
}

// Wait until a condition holds, polling on real timers. Used to let
// the background pass refreshVaultAccounts starts (it fires
// refreshBalances once derivation finishes) settle before a test
// arms its own behaviour — otherwise the background pass and the
// test pass race on the same chains and the same brake.
async function waitFor(condition: () => boolean, timeoutMs = 5000): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  while (!condition()) {
    if (Date.now() >= deadline) return false;
    await act(async () => {
      await sleep(50);
    });
  }
  return true;
}

function clearAdapterCalls(): void {
  for (const adapter of Object.values(fakeAdapters)) {
    adapter?.getBalance.mockClear();
  }
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  latest = undefined;
  behavior.mode = 'ok';
  held.clear();
  for (const key of Object.keys(fakeAdapters) as ChainId[]) {
    delete fakeAdapters[key];
  }
  for (const chain of ['btc', 'eth', 'trx', 'ton', 'sol', 'base'] as ChainId[]) {
    fakeAdapters[chain] = makeFakeAdapter(chain);
  }
  vi.mocked(ensureAdapters).mockResolvedValue({
    getAdapter: ((chain: ChainId) => fakeAdapters[chain]) as unknown as ChainAdapter,
    getDevnetAdapter: (() => undefined) as unknown as ChainAdapter,
  } as unknown as Awaited<ReturnType<typeof ensureAdapters>>);
  vi.mocked(ensureDevnetAdapters).mockResolvedValue({
    getAdapter: (() => undefined) as unknown as ChainAdapter,
    getDevnetAdapter: (() => undefined) as unknown as ChainAdapter,
  } as unknown as Awaited<ReturnType<typeof ensureDevnetAdapters>>);
  vi.mocked(fetchTokenBalance).mockImplementation(async () => okBalance('eth'));
  vi.mocked(fetchTokenBalances).mockImplementation(async ({ tokens }) =>
    (tokens as unknown[]).map(() => okBalance('eth')),
  );
});

describe('isRateLimitReason', () => {
  it('matches 429 and rate-limit wording only', () => {
    expect(isRateLimitReason('HTTP 429 Too Many Requests')).toBe(true);
    expect(isRateLimitReason('Rate limited — try again in a minute.')).toBe(true);
    expect(isRateLimitReason('rate-limited')).toBe(true);
    expect(isRateLimitReason(BALANCE_RATE_LIMITED_REASON)).toBe(true);
    expect(isRateLimitReason('timeout')).toBe(false);
    expect(isRateLimitReason('HTTP 500 Internal Server Error')).toBe(false);
    expect(isRateLimitReason('network error')).toBe(false);
    expect(isRateLimitReason(undefined)).toBe(false);
    expect(isRateLimitReason('')).toBe(false);
  });
});

describe('balance burst — fresh-cache skip', () => {
  it('a repeat pass fires zero adapter reads while the cache is fresh', async () => {
    const first = await mountVault();
    try {
      await act(async () => {
        await latest?.refreshBalances();
      });
      const fetched = fetchableChains();
      expect(fetched.length).toBeGreaterThan(0);
      expect(totalGetBalanceCalls()).toBeGreaterThan(0);
      expect(latest?.balances.eth.status).toBe('available');

      // A reload: a fresh provider instance, same localStorage cache.
      await first.cleanup();
      const second = await mountProvider();
      try {
        // The boot rehydrates the cached rows as stale; the pass
        // must resolve from them with no adapter read.
        expect(latest?.balances.eth.status).toBe('available');
        for (const adapter of Object.values(fakeAdapters)) {
          adapter?.getBalance.mockClear();
        }
        await act(async () => {
          await latest?.refreshBalances();
        });
        expect(totalGetBalanceCalls()).toBe(0);
        expect(latest?.balances.eth.status).toBe('available');
      } finally {
        await second.cleanup();
      }
    } finally {
      await first.cleanup();
    }
  });

  it('a cleared cache re-fetches, proving the skip is cache-driven', async () => {
    const first = await mountVault();
    try {
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(totalGetBalanceCalls()).toBeGreaterThan(0);
      for (const adapter of Object.values(fakeAdapters)) {
        adapter?.getBalance.mockClear();
      }
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(totalGetBalanceCalls()).toBe(0);

      // The 15 s pass-level freshness guard stamps the pass clean,
      // so a same-instance call after clearing the cache would still
      // return early. A reload (fresh provider, fresh guard) proves
      // the skip is cache-driven, not guard-driven.
      window.localStorage.removeItem('bawa:balances-cache:v1');
      for (const adapter of Object.values(fakeAdapters)) {
        adapter?.getBalance.mockClear();
      }
      await first.cleanup();
      const second = await mountProvider();
      try {
        await act(async () => {
          await latest?.refreshBalances();
        });
        expect(totalGetBalanceCalls()).toBeGreaterThan(0);
      } finally {
        await second.cleanup();
      }
    } finally {
      await first.cleanup();
    }
  });

  it('a forced pass re-fetches even while the cache is fresh', async () => {
    const mounted = await mountVault();
    try {
      await act(async () => {
        await latest?.refreshBalances();
      });
      const firstCount = totalGetBalanceCalls();
      expect(firstCount).toBeGreaterThan(0);
      for (const adapter of Object.values(fakeAdapters)) {
        adapter?.getBalance.mockClear();
      }
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(totalGetBalanceCalls()).toBe(0);
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(totalGetBalanceCalls()).toBe(firstCount);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('balance burst — two waves', () => {
  it('non-enabled chains wait for the enabled wave', async () => {
    // eth is fetchable (vault address) but not enabled: it is the
    // wave-2 chain; btc/trx/ton are the enabled wave-1 chains.
    window.localStorage.setItem(
      ENABLED_CHAINS_KEY,
      JSON.stringify({ version: 1, chains: ['btc', 'trx', 'ton'] }),
    );
    const mounted = await mountVault();
    try {
      expect(latest?.enabledChains).not.toContain('eth');
      expect(latest?.enabledChains).toContain('btc');
      // Let the background pass refreshVaultAccounts starts settle
      // first (mode 'ok', so it fetches cleanly), then arm the hold
      // and clear its counts — the forced pass below is measured
      // alone. Arming before mountVault held the background pass
      // too, and its stranded promises waited out the 5 s timeout.
      expect(await waitFor(() => latest?.balances.eth.status === 'available')).toBe(true);
      await act(async () => {
        await sleep(200);
      });
      clearAdapterCalls();
      behavior.mode = 'hold-wave-1';
      let pass: Promise<void> | undefined;
      await act(async () => {
        pass = latest?.refreshBalances({ force: true });
      });
      expect(pass).toBeDefined();
      // Let the wave-1 fetches start; the wave-2 gate is still shut.
      await act(async () => {
        await sleep(100);
      });
      expect(fakeAdapters.btc?.getBalance.mock.calls.length).toBeGreaterThan(0);
      expect(fakeAdapters.trx?.getBalance.mock.calls.length).toBeGreaterThan(0);
      expect(fakeAdapters.ton?.getBalance.mock.calls.length).toBeGreaterThan(0);
      expect(fakeAdapters.eth?.getBalance.mock.calls.length).toBe(0);
      // Release wave 1; wave 2 must start only after it settles.
      releaseHeld();
      await act(async () => {
        await pass;
      });
      expect(fakeAdapters.eth?.getBalance.mock.calls.length).toBeGreaterThan(0);
      expect(latest?.balances.eth.status).toBe('available');
    } finally {
      behavior.mode = 'ok';
      await mounted.cleanup();
    }
  }, 20000);
});

describe('balance burst — rate-limit brake', () => {
  it('a 429 storm short-circuits the next pass with zero adapter reads', async () => {
    const mounted = await mountVault();
    try {
      // Let the background pass refreshVaultAccounts starts settle
      // first (mode 'ok'), then arm the 429 storm: arming before
      // mount would brake the background pass itself, and the
      // forced pass below would short-circuit with zero reads.
      expect(await waitFor(() => latest?.balances.eth.status === 'available')).toBe(true);
      await act(async () => {
        await sleep(200);
      });
      clearAdapterCalls();
      behavior.mode = 'rate-limit';
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(totalGetBalanceCalls()).toBeGreaterThan(0);
      for (const adapter of Object.values(fakeAdapters)) {
        adapter?.getBalance.mockClear();
      }
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(totalGetBalanceCalls()).toBe(0);
      // The braked fetch keeps the last-good value from the
      // background pass: status stays 'available' but stale, with
      // the brake reason — a failure never wipes a good row.
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.stale).toBe(true);
      expect(latest?.balances.eth.reason).toBe(BALANCE_RATE_LIMITED_REASON);
      // Iteration 54: an endpoint change bypasses the brake and
      // actually asks the new host, even mid-brake.
      await act(async () => {
        await latest?.refreshBalances({ force: true, bypassRateLimitBrake: true });
      });
      expect(totalGetBalanceCalls()).toBeGreaterThan(0);
    } finally {
      behavior.mode = 'ok';
      await mounted.cleanup();
    }
  }, 20000);
});

describe('balance burst — token fresh-cache skip', () => {
  it('a repeat token pass fires zero token reads while the cache is fresh', async () => {
    const first = await mountVault();
    try {
      await act(async () => {
        await latest?.refreshTokenBalances();
      });
      // The default token set spans many chains: the EVM chains
      // with two or more tokens read as one Multicall3 batch each,
      // the single-token chains read per-token. Assert the shape
      // (batches used, both paths taken) and reuse the first-pass
      // counts below, rather than hardcoding a registry count.
      const firstBatches = vi.mocked(fetchTokenBalances).mock.calls.length;
      const firstSingular = vi.mocked(fetchTokenBalance).mock.calls.length;
      expect(firstBatches).toBeGreaterThan(0);
      expect(firstSingular).toBeGreaterThan(0);
      const usdcKey = 'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48';
      expect(latest?.tokenBalances[usdcKey]?.status).toBe('available');

      // A reload: a fresh provider instance, same localStorage cache.
      await first.cleanup();
      const second = await mountProvider();
      try {
        expect(latest?.tokenBalances[usdcKey]?.status).toBe('available');
        vi.mocked(fetchTokenBalances).mockClear();
        vi.mocked(fetchTokenBalance).mockClear();
        await act(async () => {
          await latest?.refreshTokenBalances();
        });
        expect(vi.mocked(fetchTokenBalances).mock.calls.length).toBe(0);
        expect(vi.mocked(fetchTokenBalance).mock.calls.length).toBe(0);
        expect(latest?.tokenBalances[usdcKey]?.status).toBe('available');

        await act(async () => {
          await latest?.refreshTokenBalances({ force: true });
        });
        expect(vi.mocked(fetchTokenBalances).mock.calls.length).toBe(firstBatches);
        expect(vi.mocked(fetchTokenBalance).mock.calls.length).toBe(firstSingular);
      } finally {
        await second.cleanup();
      }
    } finally {
      await first.cleanup();
    }
  });
});
