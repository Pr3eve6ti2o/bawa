// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import {
  WalletProvider,
  useWallet,
  REFRESH_CONCURRENCY_LIMIT,
  HISTORY_CONCURRENCY_LIMIT,
} from './wallet-context';
import type { WalletContextValue } from './wallet-context';
import { createVault, deleteVault } from '../wallet/vault';
import { setPassphraseUsed } from '../wallet/passphrase';
import { RECEIVE_DISCOVERY_KEY } from '../wallet/receive-discovery';
import { registerAdapter } from '../wallet/adapters';
import { DEVNET_ENABLED_KEY } from '../wallet/devnet';
import type { AdapterTx, ChainAdapter } from '../wallet/adapters/types';

// Lane 3C (§72 performance recovery): history is cached like balances
// (last-good `bawa:history-cache:v1`, 10-minute TTL), runs on its own
// 2-slot limiter, and only starts after balances settle at boot. The
// capability registry is mocked to verified so the adapter path is
// exercised. Only availableFor is overridden — the rest comes from the
// real module.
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
const TEST_PASSWORD = 'lane-3c-test-password-123';
const TEST_PROFILES = [
  'bawa-btc-bip84-v1',
  'bawa-evm-bip44-v1',
  'bawa-trx-bip44-v1',
  'bawa-ton-v4r2-v1',
];
const HISTORY_CACHE_KEY = 'bawa:history-cache:v1';
// TEMPORARY devnet mode: vault addresses persist under a separate key
// (wallet-context VAULT_ADDRESSES_KEY_DEVNET, not exported).
const VAULT_ADDRESSES_KEY_DEVNET = 'bawa-vault-addresses-devnet:v1';
const OTHER_ADDRESS = '0x0000000000000000000000000000000000000001';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

let latest: WalletContextValue | undefined;
const firstHistoryRenders: Array<{ status: string; stale?: boolean; txs: number }> = [];

function Probe() {
  latest = useWallet();
  if (firstHistoryRenders.length === 0) {
    const eth = latest.history.eth;
    firstHistoryRenders.push({ status: eth.status, stale: eth.stale, txs: eth.txs.length });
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
  txs: AdapterTx[],
  calls: Record<string, number>,
): ChainAdapter {
  return {
    chain,
    networkId: 'test',
    getBalance: async () => {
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
    getHistory: async () => {
      calls[chain] = (calls[chain] ?? 0) + 1;
      return {
        status: 'ok' as const,
        data: txs,
        source: 'stub',
        fetchedAt: 0,
      };
    },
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

// M-26: a stub whose history always fails (but whose balance is
// fine), so the cooldown test can watch the fetch count. The reason
// is deliberately NON-transient ('HTTP 400'): fetchWithRetry retries
// a transient reason 3x with 1 s / 2 s delays, so a transient failure
// would leave boot passes still settling seconds after the error
// state appears and the count would never sit still for the test.
function failingHistoryStubAdapter(
  chain: ChainAdapter['chain'],
  calls: Record<string, number>,
): ChainAdapter {
  const stub = countingStubAdapter(chain, okBalance('0'), [], calls);
  return {
    ...stub,
    getHistory: async () => {
      calls[chain] = (calls[chain] ?? 0) + 1;
      return { status: 'error' as const, reason: 'HTTP 400' };
    },
  };
}

function makeTx(hash: string, chain: ChainAdapter['chain']): AdapterTx {
  return {
    hash,
    chain,
    networkId: 'eip155:1',
    direction: 'in',
    amountBaseUnits: '1000',
    counterparty: null,
    timestamp: 1700000000000,
    status: 'confirmed',
    explorerUrl: null,
  };
}

function registerCountingStubs(calls: Record<string, number>): void {
  registerAdapter(countingStubAdapter('eth', okBalance('0'), [makeTx('0xabc', 'eth')], calls));
  registerAdapter(countingStubAdapter('btc', okBalance('0'), [], calls));
  registerAdapter(countingStubAdapter('trx', okBalance('0'), [], calls));
  registerAdapter(countingStubAdapter('ton', okBalance('0'), [], calls));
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
  await waitFor(() => latest?.history.eth.status === 'loaded');
}

function readHistoryCache(): unknown {
  return JSON.parse(localStorage.getItem(HISTORY_CACHE_KEY) ?? '{}');
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  setPassphraseUsed(false);
  latest = undefined;
  firstHistoryRenders.length = 0;
});

describe('wallet context — history cache (Lane 3C)', () => {
  it('writes fetched history to the cache, keyed by address', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(latest?.history.eth.txs).toHaveLength(1);
      const raw = localStorage.getItem(HISTORY_CACHE_KEY);
      expect(raw).not.toBeNull();
      const stored = readHistoryCache() as {
        version: number;
        history: Record<string, { address: string; status: string; txs: AdapterTx[]; fetchedAtMs: number; addresses?: string[]; mode?: string }>;
      };
      expect(stored.version).toBe(1);
      expect(stored.history.eth?.address).toBe(VECTOR_ETH);
      expect(stored.history.eth?.status).toBe('loaded');
      expect(stored.history.eth?.txs[0]?.hash).toBe('0xabc');
      // W-03: the row records the owned set it was fetched for.
      expect(stored.history.eth?.addresses).toEqual([VECTOR_ETH]);
      // L-07: the row records the mode it was fetched in.
      expect(stored.history.eth?.mode).toBe('mainnet');
      expect(Date.now() - (stored.history.eth?.fetchedAtMs ?? 0)).toBeLessThan(60_000);
      // Addresses are public; the mnemonic must never be persisted.
      expect(raw).not.toContain('ripple');
      expect(raw).not.toContain('scissors');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('rehydrates cached history as stale on remount without a new fetch', async () => {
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
    // history (labelled stale) with no new history fetch.
    firstHistoryRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstHistoryRenders[0]).toEqual({ status: 'loaded', stale: true, txs: 1 });
      await waitFor(() => latest?.hydrating === false);
      // Let the boot refresh run: balances re-fetch, but history must
      // not — its cache entry is still fresh.
      await tick();
      await tick();
      expect(calls.eth).toBe(1);
      expect(latest?.history.eth.status).toBe('loaded');
      expect(latest?.history.eth.txs).toHaveLength(1);
      expect(latest?.history.eth.stale).toBe(true);
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  it('skips a fresh cache on a plain refresh; a forced refresh re-fetches', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);

      await act(async () => {
        await latest?.refreshHistory();
      });
      await tick();
      expect(calls.eth).toBe(1);

      await act(async () => {
        await latest?.refreshHistory({ force: true });
      });
      expect(
        await waitFor(() => (calls.eth ?? 0) === 2),
      ).toBe(true);
      expect(calls.eth).toBe(2);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('does not re-fetch a failed chain on a plain refresh; a forced refresh re-fetches (M-26)', async () => {
    const calls: Record<string, number> = {};
    registerAdapter(failingHistoryStubAdapter('eth', calls));
    registerAdapter(countingStubAdapter('btc', okBalance('0'), [], calls));
    registerAdapter(countingStubAdapter('trx', okBalance('0'), [], calls));
    registerAdapter(countingStubAdapter('ton', okBalance('0'), [], calls));
    const mounted = await mountProvider();
    try {
      // createVaultAndFetch waits for history.eth 'loaded', which a
      // failing chain never reaches — create the vault directly and
      // wait for the error state instead.
      setPassphraseUsed(true);
      await act(async () => {
        await createVault(VECTOR_MNEMONIC, TEST_PASSWORD, TEST_PROFILES, 'TREZOR');
        await latest?.refreshVaultAccounts();
      });
      expect(await waitFor(() => latest?.history.eth.status === 'error')).toBe(true);
      // The boot sequence fires refreshHistory more than once (vault
      // creation + accounts refresh + effects); a failing chain has
      // no cache row to satisfy the later passes, so the count is
      // still climbing when the error state first appears — that is
      // the storm this cooldown tames. Wait for it to settle (ten
      // quiet ticks) before recording the baseline, so a late boot
      // fetch cannot masquerade as a refresh under test.
      let bootCalls = calls.eth ?? 0;
      expect(bootCalls).toBeGreaterThan(0);
      let quiet = 0;
      for (let i = 0; i < 100 && quiet < 10; i += 1) {
        await tick();
        if ((calls.eth ?? 0) === bootCalls) quiet += 1;
        else {
          bootCalls = calls.eth ?? 0;
          quiet = 0;
        }
      }
      expect(quiet).toBe(10);

      await act(async () => {
        await latest?.refreshHistory();
      });
      await tick();
      expect(calls.eth).toBe(bootCalls);
      expect(latest?.history.eth.status).toBe('error');

      await act(async () => {
        await latest?.refreshHistory({ force: true });
      });
      expect(
        await waitFor(() => (calls.eth ?? 0) === bootCalls + 1),
      ).toBe(true);
      expect(calls.eth).toBe(bootCalls + 1);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('ignores an expired cache entry at boot and re-fetches', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    localStorage.setItem(
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: VECTOR_ETH,
            status: 'loaded',
            txs: [makeTx('0xstale', 'eth')],
            fetchedAtMs: Date.now() - 11 * 60 * 1000,
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
      // The expired row never renders: the fresh fetch's tx wins.
      expect(latest?.history.eth.txs[0]?.hash).toBe('0xabc');
      expect(latest?.history.eth.stale).not.toBe(true);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('a fresh cache row for fewer addresses does not satisfy a refresh after rotation (W-03)', async () => {
    // The cache row covers the owned set it was fetched for. A fresh
    // row for the main address alone must not satisfy a refresh once a
    // discovered address has joined the set — otherwise the payment to
    // the rotated address would stay hidden until the 10-minute TTL
    // expired (the exact W-03 failure: the refresh cache-hit on the
    // pre-rotation row and the in-flight merged fetch was dropped by
    // the request guard).
    const DISCOVERED = '0xAb5801a7D398351b8bE11C439e05C5B3259aeC9B';
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    registerAdapter({
      ...countingStubAdapter('eth', okBalance('0'), [], calls),
      getHistory: async (address: string) => {
        calls.eth = (calls.eth ?? 0) + 1;
        const txs =
          address.toLowerCase() === VECTOR_ETH.toLowerCase()
            ? [makeTx('0xabc', 'eth')]
            : address.toLowerCase() === DISCOVERED.toLowerCase()
              ? [makeTx('0xdef', 'eth')]
              : [];
        return { status: 'ok' as const, data: txs, source: 'stub', fetchedAt: 0 };
      },
    });
    const mounted = await mountProvider();
    try {
      setPassphraseUsed(true);
      await act(async () => {
        await createVault(VECTOR_MNEMONIC, TEST_PASSWORD, TEST_PROFILES, 'TREZOR');
      });
      const vaultAccount = latest?.vaultAccount ?? { account: 0, index: 0 };
      // A fresh cache row for the main address alone (as a
      // pre-discovery write would leave), plus a persisted discovered
      // address for this vault account.
      localStorage.setItem(
        HISTORY_CACHE_KEY,
        JSON.stringify({
          version: 1,
          history: {
            eth: {
              address: VECTOR_ETH,
              status: 'loaded',
              txs: [makeTx('0xabc', 'eth')],
              fetchedAtMs: Date.now(),
            },
          },
        }),
      );
      localStorage.setItem(
        RECEIVE_DISCOVERY_KEY,
        JSON.stringify({
          version: 1,
          account: vaultAccount.account,
          index: vaultAccount.index,
          chains: { eth: [{ index: 2, address: DISCOVERED }] },
        }),
      );
      await act(async () => {
        await latest?.refreshVaultAccounts();
      });
      // The explicit refresh must fetch (the fresh row covers fewer
      // addresses) and merge both addresses' rows.
      await act(async () => {
        await latest?.refreshHistory();
      });
      expect(latest?.history.eth.txs.map((tx) => tx.hash).sort()).toEqual([
        '0xabc',
        '0xdef',
      ]);
      expect(calls.eth ?? 0).toBeGreaterThanOrEqual(1);
      const stored = readHistoryCache() as {
        history: Record<string, { addresses?: string[] }>;
      };
      expect(stored.history.eth?.addresses).toEqual([VECTOR_ETH, DISCOVERED]);
    } finally {
      await mounted.cleanup();
    }
    // Vault creation + HD derivation + refreshes run the WASM core
    // several times; a timed debug run of the same flow measured ~109 s
    // on this shared sandbox (10 lanes contending for 1.5 CPUs).
  }, 120000);

  it('ignores a cache entry for another address', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    localStorage.setItem(
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: OTHER_ADDRESS,
            status: 'loaded',
            txs: [makeTx('0xother', 'eth')],
            fetchedAtMs: Date.now(),
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
      expect(latest?.history.eth.txs[0]?.hash).toBe('0xabc');
      expect(latest?.history.eth.txs.map((tx) => tx.hash)).not.toContain('0xother');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('a corrupt cache never breaks boot (replaced by a good write)', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    localStorage.setItem(HISTORY_CACHE_KEY, 'not json{{{');
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(latest?.history.eth.status).toBe('loaded');
      expect(latest?.history.eth.txs).toHaveLength(1);
      const stored = readHistoryCache() as {
        version: number;
        history: Record<string, { address: string; txs: AdapterTx[] }>;
      };
      expect(stored.version).toBe(1);
      expect(stored.history.eth?.address).toBe(VECTOR_ETH);
      expect(stored.history.eth?.txs[0]?.hash).toBe('0xabc');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('a mainnet cache row does not rehydrate in devnet mode (L-07)', async () => {
    // S9 (SG-QA L-07): a mainnet row rehydrated into devnet state —
    // the ETH testnet address is the same 0x address as mainnet — so
    // Activity showed "Showing saved activity from 4 Dec, 02:20." in
    // the devnet empty state. The row below is a legacy mainnet row
    // (no `mode` field, as written before the tag existed).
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
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: VECTOR_ETH,
            status: 'loaded',
            txs: [makeTx('0xabc', 'eth')],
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

    firstHistoryRenders.length = 0;
    const remounted = await mountProvider();
    try {
      // No stale mainnet row renders in devnet: the first paint is
      // the pending state, never the saved mainnet activity.
      expect(firstHistoryRenders[0]).toEqual({
        status: 'loading',
        stale: undefined,
        txs: 0,
      });
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  it('a devnet cache row rehydrates in devnet mode (L-07)', async () => {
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
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: VECTOR_ETH,
            status: 'loaded',
            txs: [makeTx('0xabc', 'eth')],
            fetchedAtMs: Date.now(),
            addresses: [VECTOR_ETH],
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

    firstHistoryRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstHistoryRenders[0]).toEqual({
        status: 'loaded',
        stale: true,
        txs: 1,
      });
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  it('an explicit mainnet cache row still rehydrates on mainnet (L-07)', async () => {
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
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: VECTOR_ETH,
            status: 'loaded',
            txs: [makeTx('0xabc', 'eth')],
            fetchedAtMs: Date.now(),
            addresses: [VECTOR_ETH],
            mode: 'mainnet',
          },
        },
      }),
    );

    firstHistoryRenders.length = 0;
    const remounted = await mountProvider();
    try {
      expect(firstHistoryRenders[0]).toEqual({
        status: 'loaded',
        stale: true,
        txs: 1,
      });
    } finally {
      await remounted.cleanup();
    }
  }, 20000);

  // Lane D (devnet residuals): two concurrent forced refreshes must
  // join one in-flight pass instead of firing two. Before the guard,
  // a detail mount's forced pass landing while the previous screen's
  // was still running re-hit a 429ing indexer 3x per pass — 6
  // identical Sepolia txlist requests for one navigation, measured
  // live. A forced caller joins only a forced in-flight pass (a
  // background pass skips fresh-cached chains); two forced callers
  // for the same inputs share the one pass.
  it('concurrent forced refreshes join one in-flight pass instead of firing two (Lane D)', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);

      await act(async () => {
        await Promise.all([
          latest?.refreshHistory({ force: true }),
          latest?.refreshHistory({ force: true }),
        ]);
      });
      expect(calls.eth).toBe(2);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('history stays on its own 2-slot limiter, apart from the 4-slot balance limiter', () => {
    expect(REFRESH_CONCURRENCY_LIMIT).toBe(4);
    expect(HISTORY_CONCURRENCY_LIMIT).toBe(2);
  });

  it('keeps a just-fetched row fresh when a plain refresh skips it', async () => {
    // Regression test (a9da2cb4): a plain refresh that skips a
    // fresh-cached chain used to re-mark the just-fetched row stale —
    // a force refresh followed by a poll tick labelled seconds-old
    // rows "saved activity".
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      const fetchedAtMs = latest?.history.eth.fetchedAtMs;
      expect(latest?.history.eth.status).toBe('loaded');
      expect(latest?.history.eth.stale).not.toBe(true);
      expect(typeof fetchedAtMs).toBe('number');

      await act(async () => {
        await latest?.refreshHistory();
      });
      await tick();
      expect(calls.eth).toBe(1);
      expect(latest?.history.eth.status).toBe('loaded');
      expect(latest?.history.eth.stale).not.toBe(true);
      expect(latest?.history.eth.fetchedAtMs).toBe(fetchedAtMs);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);
});

describe('Iter43 cached-row shape bounds', () => {
  it('drops a non-digit cached amount and bad token decimals, never the good row', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    localStorage.setItem(
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: VECTOR_ETH,
            status: 'loaded',
            txs: [
              { ...makeTx('0xbad', 'eth'), amountBaseUnits: 'abc' },
              { ...makeTx('0xgood', 'eth'), token: { symbol: 'USDC', decimals: 999 } },
            ],
            fetchedAtMs: Date.now(),
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(latest?.history.eth.txs.map((tx) => tx.hash)).toEqual(['0xgood']);
      expect(latest?.history.eth.txs[0]?.token).toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('a far-future fetchedAtMs does not suppress refresh', async () => {
    const calls: Record<string, number> = {};
    registerCountingStubs(calls);
    localStorage.setItem(
      HISTORY_CACHE_KEY,
      JSON.stringify({
        version: 1,
        history: {
          eth: {
            address: VECTOR_ETH,
            status: 'loaded',
            txs: [makeTx('0xstale', 'eth')],
            fetchedAtMs: Date.now() + 365 * 24 * 60 * 60 * 1000,
          },
        },
      }),
    );
    const mounted = await mountProvider();
    try {
      await createVaultAndFetch();
      expect(calls.eth).toBe(1);
      expect(latest?.history.eth.txs[0]?.hash).toBe('0xabc');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);
});
