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
import { DEVNET_ENABLED_KEY } from '../wallet/devnet';
import type { ChainAdapter } from '../wallet/adapters/types';

// Balances-cache cross-mode leak (follow-ups, 2026-12-04): balances are
// cached like history (last-good `bawa:balances-cache:v1`, 10-minute
// TTL), and the cache is one shared key for both modes. The ETH/TRX/TON
// testnet address is the same address as mainnet, so a mainnet row used
// to rehydrate into devnet state. Each row records the mode it was
// fetched in; only rows for the current mode are ever reused (same
// approach as the history cache, L-07). The capability registry is
// mocked to verified so the adapter path is exercised. Only
// availableFor is overridden — the rest comes from the real module.
vi.mock('../wallet/chains', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: () => ['btc', 'eth', 'trx', 'ton'],
  };
});

// Published wallet-core TREZOR BIP-39 vector (public test data, test-only):
// passphrase "TREZOR" derives ETH 0x27Ef5cDBe01777D62438AfFeb695e33fC2335979.
const VECTOR_MNEMONIC =
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
const VECTOR_ETH = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
const TEST_PASSWORD = 'test-password-123';
const TEST_PROFILES = [
  'bawa-btc-bip84-v1',
  'bawa-evm-bip44-v1',
  'bawa-trx-bip44-v1',
  'bawa-ton-v4r2-v1',
];
const BALANCE_CACHE_KEY = 'bawa:balances-cache:v1';
// TEMPORARY devnet mode: vault addresses persist under a separate key
// (wallet-context VAULT_ADDRESSES_KEY_DEVNET, not exported).
const VAULT_ADDRESSES_KEY_DEVNET = 'bawa-vault-addresses-devnet:v1';
// A non-zero ETH balance, so the rehydrated row is 'available' with a
// visible value (a zero balance would read 'zero' and hide the leak).
const VECTOR_ETH_BALANCE = '1234567890123456789';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

let latest: WalletContextValue | undefined;
const firstBalanceRenders: Array<{
  status: string;
  stale?: boolean;
  value?: string;
}> = [];

function Probe() {
  latest = useWallet();
  if (firstBalanceRenders.length === 0) {
    const eth = latest.balances.eth;
    firstBalanceRenders.push({
      status: eth.status,
      stale: eth.stale,
      value: eth.value,
    });
  }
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

type StubBalance =
  | { status: 'ok'; value: string }
  | { status: 'unavailable'; reason: string }
  | { status: 'error'; reason: string };

function countingStubAdapter(
  chain: ChainAdapter['chain'],
  balance: StubBalance,
  calls: Record<string, number>,
): ChainAdapter {
  return {
    chain,
    networkId: 'test',
    getBalance: async () => {
      calls[chain] = (calls[chain] ?? 0) + 1;
      if (balance.status !== 'ok') return balance;
      return {
        status: 'ok',
        data: {
          chain,
          address: 'test',
          networkId: 'test',
          valueBaseUnits: balance.value,
          decimals: 18,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      };
    },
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

const okBalance = (value: string): StubBalance => ({ status: 'ok', value });

function registerCountingStubs(calls: Record<string, number>): void {
  registerAdapter(countingStubAdapter('eth', okBalance(VECTOR_ETH_BALANCE), calls));
  registerAdapter(countingStubAdapter('btc', okBalance('0'), calls));
  registerAdapter(countingStubAdapter('trx', okBalance('0'), calls));
  registerAdapter(countingStubAdapter('ton', okBalance('0'), calls));
}

async function createVaultAndFetch(): Promise<void> {
  // The TREZOR passphrase, as in the lane-g rehydration test: with it,
  // the vector mnemonic derives VECTOR_ETH, so the tests below can
  // assert the cache is keyed by that address.
  setPassphraseUsed(true);
  await act(async () => {
    await createVault(VECTOR_MNEMONIC, TEST_PASSWORD, TEST_PROFILES, 'TREZOR');
    await latest?.refreshVaultAccounts();
  });
  await waitFor(() => latest?.balances.eth.status === 'available');
}

function readBalancesCache(): unknown {
  return JSON.parse(localStorage.getItem(BALANCE_CACHE_KEY) ?? '{}');
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  setPassphraseUsed(false);
  latest = undefined;
  firstBalanceRenders.length = 0;
});

describe('wallet context — balances cache (Lane G, follow-ups)', () => {
  it('writes fetched balances to the cache, keyed by address, tagged with the mode', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe(VECTOR_ETH_BALANCE);
      const raw = localStorage.getItem(BALANCE_CACHE_KEY);
      expect(raw).not.toBeNull();
      const stored = readBalancesCache() as {
        version: number;
        balances: Record<string, { address: string; status: string; value: string; fetchedAtMs: number; mode?: string }>;
      };
      expect(stored.version).toBe(1);
      expect(stored.balances.eth?.address).toBe(VECTOR_ETH);
      expect(stored.balances.eth?.status).toBe('available');
      expect(stored.balances.eth?.value).toBe(VECTOR_ETH_BALANCE);
      // Follow-ups: the row records the mode it was fetched in.
      expect(stored.balances.eth?.mode).toBe('mainnet');
      expect(Date.now() - (stored.balances.eth?.fetchedAtMs ?? 0)).toBeLessThan(60_000);
      // Addresses are public; the mnemonic must never be persisted.
      expect(raw).not.toContain('ripple');
      expect(raw).not.toContain('scissors');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('rehydrates cached balances as stale on remount', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
    } finally {
      await mounted.cleanup();
    }

    // Remount without clearing storage: a reload rehydrates the cached
    // balance (labelled stale) at first paint.
    firstBalanceRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstBalanceRenders[0]).toEqual({
        status: 'available',
        stale: true,
        value: VECTOR_ETH_BALANCE,
      });
      await waitFor(() => latest?.hydrating === false);
      await tick();
      await tick();
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe(VECTOR_ETH_BALANCE);
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  it('a mainnet cache row does not rehydrate in devnet mode (follow-ups)', async () => {
    // Same leak as history (L-07): a mainnet row rehydrated into
    // devnet state — the ETH testnet address is the same 0x address
    // as mainnet — so a devnet boot showed the mainnet balance. The
    // row below is a legacy mainnet row (no `mode` field, as written
    // before the tag existed).
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
    } finally {
      await mounted.cleanup();
    }

    // Simulate a prior devnet session: devnet addresses persisted
    // under the devnet key, devnet mode on, legacy mainnet cache row
    // intact.
    localStorage.setItem(
      BALANCE_CACHE_KEY,
      JSON.stringify({
        version: 1,
        balances: {
          eth: {
            address: VECTOR_ETH,
            status: 'available',
            value: VECTOR_ETH_BALANCE,
            fetchedAtMs: Date.now(),
          },
        },
      }),
    );
    localStorage.setItem(
      VAULT_ADDRESSES_KEY_DEVNET,
      JSON.stringify({
        version: 1,
        account: 0,
        index: 0,
        addresses: { eth: [VECTOR_ETH] },
      }),
    );
    localStorage.setItem(DEVNET_ENABLED_KEY, '1');

    firstBalanceRenders.length = 0;
    const remounted = await mountProvider();
    try {
      // No stale mainnet balance renders in devnet: the first paint
      // is the pending state, never the saved mainnet value.
      expect(firstBalanceRenders[0]).toEqual({
        status: 'loading',
        stale: undefined,
        value: undefined,
      });
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  it('a devnet cache row rehydrates in devnet mode (follow-ups)', async () => {
    // The mode scope keeps devnet's own last-good data: a row
    // fetched in devnet still renders at once (labelled stale) on a
    // devnet reload.
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
    } finally {
      await mounted.cleanup();
    }

    localStorage.setItem(
      BALANCE_CACHE_KEY,
      JSON.stringify({
        version: 1,
        balances: {
          eth: {
            address: VECTOR_ETH,
            status: 'available',
            value: VECTOR_ETH_BALANCE,
            fetchedAtMs: Date.now(),
            mode: 'devnet',
          },
        },
      }),
    );
    localStorage.setItem(
      VAULT_ADDRESSES_KEY_DEVNET,
      JSON.stringify({
        version: 1,
        account: 0,
        index: 0,
        addresses: { eth: [VECTOR_ETH] },
      }),
    );
    localStorage.setItem(DEVNET_ENABLED_KEY, '1');

    firstBalanceRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstBalanceRenders[0]).toEqual({
        status: 'available',
        stale: true,
        value: VECTOR_ETH_BALANCE,
      });
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  it('an explicit mainnet cache row still rehydrates on mainnet (follow-ups)', async () => {
    // The tag must not break the mainnet path: a row fetched on
    // mainnet still renders at once (labelled stale) on a mainnet
    // reload.
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
    } finally {
      await mounted.cleanup();
    }

    localStorage.setItem(
      BALANCE_CACHE_KEY,
      JSON.stringify({
        version: 1,
        balances: {
          eth: {
            address: VECTOR_ETH,
            status: 'available',
            value: VECTOR_ETH_BALANCE,
            fetchedAtMs: Date.now(),
            mode: 'mainnet',
          },
        },
      }),
    );

    firstBalanceRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstBalanceRenders[0]).toEqual({
        status: 'available',
        stale: true,
        value: VECTOR_ETH_BALANCE,
      });
    } finally {
      await remounted.cleanup();
    }
  }, 20000);
});
