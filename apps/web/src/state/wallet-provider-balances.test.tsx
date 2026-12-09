// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { WalletProvider, useWallet } from './wallet-context';
import type { WalletContextValue } from './wallet-context';
import { createVault, deleteVault } from '../wallet/vault';
import { registerAdapter } from '../wallet/adapters';
import type {
  AdapterBalance,
  AdapterResult,
  AdapterTx,
  ChainAdapter,
} from '../wallet/adapters/types';
import { TEST_VAULT_PROFILE_IDS } from './test-helpers';

// The capability registry is mocked to verified so the adapter path is
// exercised; the no-adapter gate itself is covered by wallet-context.test.tsx.
// Only availableFor is overridden — the rest (incl. pathFor, used by
// deriveAddressesAt) comes from the real module. 'sol' is included for
// 'balance'/'history' only, so the watch-only refresh test below can
// exercise the SOL balance path; it stays out of 'derive' (vault SOL
// derivation stalls in jsdom) and every other capability.
vi.mock('../wallet/chains', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: (capability: string) =>
      capability === 'balance' || capability === 'history'
        ? ['btc', 'eth', 'trx', 'ton', 'sol']
        : ['btc', 'eth', 'trx', 'ton'],
  };
});

// Standard public BIP-39 test vector — disposable test data, never a real secret.
const TEST_MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
const TEST_PASSWORD = 'correct horse battery staple';
const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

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
  return {
    div,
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

type StubBalance =
  | { status: 'ok'; value: string }
  | { status: 'unavailable'; reason: string }
  | { status: 'error'; reason: string };

function stubAdapter(
  chain: ChainAdapter['chain'],
  balance: StubBalance,
  txs: AdapterResult<AdapterTx[]>,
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
    getHistory: async () => txs,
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
const okTxs = (txs: AdapterTx[]) =>
  ({ status: 'ok' as const, data: txs, source: 'stub', fetchedAt: 0 });

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  latest = undefined;
  // The capability mock below lets 'sol' through for balance/history,
  // so the real Solana adapter would otherwise make live RPC calls in
  // jsdom (slow retries). A zero stub keeps every test in this file
  // off the network; the watch-only test re-registers the 2368210
  // stub after mount.
  registerAdapter(stubAdapter('sol', okBalance('0'), okTxs([])));
});

describe('wallet context — adapter-backed balances and history', () => {
  it('maps adapter ok/zero/unavailable/error to balance states', async () => {
    const mounted = await mountProvider();
    try {
      registerAdapter(
        stubAdapter('eth', okBalance('1500000000000000000'), okTxs([])),
      );
      registerAdapter(
        stubAdapter('btc', okBalance('0'), okTxs([])),
      );
      registerAdapter(
        stubAdapter('trx', { status: 'unavailable', reason: 'no-network' }, okTxs([])),
      );
      registerAdapter(
        stubAdapter('ton', { status: 'error', reason: 'boom' }, okTxs([])),
      );
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('1500000000000000000');
      expect(latest?.balances.btc.status).toBe('zero');
      expect(latest?.balances.btc.value).toBe('0');
      expect(latest?.balances.trx.status).toBe('unavailable');
      expect(latest?.balances.trx.reason).toBe('no-network');
      expect(latest?.balances.ton.status).toBe('error');
      expect(latest?.balances.ton.reason).toBe('boom');
    } finally {
      await mounted.cleanup();
    }
  });

  it('maps adapter history to loaded/empty/unavailable/error', async () => {
    const mounted = await mountProvider();
    try {
      const tx: AdapterTx = {
        hash: '0xabc',
        chain: 'eth',
        networkId: 'eip155:1',
        direction: 'in',
        amountBaseUnits: '1000',
        counterparty: null,
        timestamp: 1700000000000,
        status: 'confirmed',
        explorerUrl: null,
      };
      registerAdapter(stubAdapter('eth', okBalance('1'), okTxs([tx])));
      registerAdapter(stubAdapter('btc', okBalance('0'), okTxs([])));
      registerAdapter(
        stubAdapter('trx', okBalance('0'), { status: 'unavailable', reason: 'down' }),
      );
      registerAdapter(
        stubAdapter('ton', okBalance('0'), { status: 'error', reason: 'boom' }),
      );
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // Refresh already refreshed history via refreshVaultAccounts; verify.
      expect(latest?.history.eth.status).toBe('loaded');
      expect(latest?.history.eth.txs).toHaveLength(1);
      expect(latest?.history.eth.txs[0]?.hash).toBe('0xabc');
      expect(latest?.history.btc.status).toBe('empty');
      expect(latest?.history.trx.status).toBe('unavailable');
      expect(latest?.history.trx.reason).toBe('down');
      expect(latest?.history.ton.status).toBe('error');
      await act(async () => {
        await latest?.refreshHistory();
      });
      expect(latest?.history.eth.status).toBe('loaded');
    } finally {
      await mounted.cleanup();
    }
  });

  it('a throwing history adapter stores an error, not a stuck loading state (1C-F06)', async () => {
    const mounted = await mountProvider();
    try {
      let ethHistoryCalls = 0;
      const throwing = stubAdapter('eth', okBalance('0'), okTxs([]));
      throwing.getHistory = async () => {
        ethHistoryCalls += 1;
        throw new Error('boom');
      };
      registerAdapter(throwing);
      registerAdapter(stubAdapter('btc', okBalance('0'), okTxs([])));
      registerAdapter(stubAdapter('trx', okBalance('0'), okTxs([])));
      registerAdapter(stubAdapter('ton', okBalance('0'), okTxs([])));
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // The rejection contract is preserved: the refresh rejects
      // with the adapter's error, after the other chains land.
      await act(async () => {
        await expect(
          latest?.refreshHistory({ force: true }),
        ).rejects.toThrow('boom');
      });
      // …but the chain is not left in its start state: the throw is
      // stored like a failed result, with the house reason.
      expect(latest?.history.eth.status).toBe('error');
      expect(latest?.history.eth.reason).toBe('fetch-failed');
      // M-26: the failed chain is on cooldown — the next automatic
      // pass does not re-fire it.
      const callsAfterThrow = ethHistoryCalls;
      await act(async () => {
        await latest?.refreshHistory();
      });
      expect(ethHistoryCalls).toBe(callsAfterThrow);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  // DA-150: the 'clears balances and history on vault lock' test was
  // deleted with the 2026-11-20 lock removal — but the lock has since
  // returned under the password-only order (2026-11-28), and lockVault
  // EXISTS again (wallet-context.test.tsx exercises it; the auto-lock
  // setting calls it). The old comment's "lockVault no longer exists"
  // is wrong. This test stays deleted (its clear-on-lock behaviour is
  // not re-pinned here); lock behaviour is pinned by
  // wallet-context.test.tsx and E2E-02.

  it('issues no balance fetch at addXpub; an explicit refresh loads it', async () => {
    // fix-import-err-name-not-resolved (2026-11-29): adding a
    // watch-only wallet is a local operation and must issue no
    // network request — the old add-time refresh fanned one address
    // out to every chain's RPC endpoint, and any one host's DNS
    // failure logged a console error on the import screen. Token
    // gaps, item 6 still holds — the balance shows without a reload
    // or a manual refresh — but it is kept by the viewing screens
    // now: useLiveBalances refreshes on mount, and the explicit
    // refreshBalances below is what that mount tick does. The SOL
    // address is the public Lane 1 address (live balance
    // 0.00236821 SOL = 2368210 lamports).
    const SOL_ADDRESS = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
    const mounted = await mountProvider();
    try {
      let balanceCalls = 0;
      const counting = stubAdapter('sol', okBalance('2368210'), okTxs([]));
      const originalGetBalance = counting.getBalance;
      counting.getBalance = async (address) => {
        balanceCalls += 1;
        return originalGetBalance(address);
      };
      registerAdapter(counting);
      expect(latest?.balances.sol.status).toBe('unavailable');
      await act(async () => {
        await latest?.addXpub('sol', SOL_ADDRESS, '');
      });
      // Let any fire-and-forget work settle: no fetch may be issued.
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 500));
      });
      expect(balanceCalls).toBe(0);
      expect(latest?.balances.sol.status).toBe('unavailable');
      // The viewing screen's mount tick is an explicit refresh: it loads.
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(balanceCalls).toBeGreaterThan(0);
      expect(latest?.balances.sol.status).toBe('available');
      expect(latest?.balances.sol.value).toBe('2368210');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps the watched balance in watchBalances when a vault exists', async () => {
    // Watch-only display programme: refreshBalances used to pick the
    // vault address first per chain, so a watched balance never
    // entered the hero total (or any row) while a vault existed. The
    // vault and the watched address now fetch side by side — the
    // vault's balance stays in balances, the watched one in
    // watchBalances — so the dashboard can total them separately.
    const WATCHED = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    // Address-aware stub: the watched address reads 222, every other
    // address (including the vault's) reads 111. Registered before
    // mount: the boot refresh runs on mount, and the adapter registry
    // is module-level — registering after mount would let the boot
    // refresh fetch with whatever adapter an earlier test left
    // registered, and the fresh-cache skip would then serve that
    // stale value instead of this stub's.
    registerAdapter({
      ...stubAdapter('eth', okBalance('0'), okTxs([])),
      getBalance: async (address: string) => ({
        status: 'ok' as const,
        data: {
          chain: 'eth' as const,
          address,
          networkId: 'test',
          valueBaseUnits:
            address.toLowerCase() === WATCHED.toLowerCase() ? '222' : '111',
          decimals: 18,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
    });
    const mounted = await mountProvider();
    try {
      await act(async () => {
        await latest?.unlockVault(TEST_PASSWORD);
      });
      const vaultAddress = latest?.vaultAddresses.eth?.[0];
      expect(typeof vaultAddress).toBe('string');
      expect(vaultAddress?.toLowerCase()).not.toBe(WATCHED.toLowerCase());
      await act(async () => {
        await latest?.addWatchOnlyAddress('eth', WATCHED, '');
      });
      // fix-import-err-name-not-resolved: the add no longer refreshes
      // (import is local); the viewing screen's mount tick does — the
      // explicit refreshBalances here is that tick.
      await act(async () => {
        await latest?.refreshBalances();
      });
      await act(async () => {
        for (
          let i = 0;
          i < 100 && latest?.watchBalances.eth.status !== 'available';
          i++
        ) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('111');
      expect(latest?.watchBalances.eth.status).toBe('available');
      expect(latest?.watchBalances.eth.value).toBe('222');
    } finally {
      await mounted.cleanup();
    }
  });

  it('restores a stored watch-only Solana wallet on boot (hydration covers all 13 chains)', async () => {
    // Token gaps, item 6 + item 8: the boot hydration effect iterated
    // a stale four-chain list, so a SOL watch-only wallet persisted in
    // localStorage was dropped on every reload — the Wallets screen
    // showed "No wallets imported" and the Assets row stayed
    // "Balance unavailable" until the wallet was re-added. Seeding
    // storage before mount reproduces the reload: the provider must
    // restore xpubs.sol, derive its address, and load its balance.
    const SOL_ADDRESS = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
    localStorage.setItem(
      'bawa-watch-only-xpubs',
      JSON.stringify({
        btc: null, eth: null, trx: null, ton: null,
        sol: { chain: 'sol', xpub: SOL_ADDRESS, label: '', derivedCount: 5 },
        bsc: null, matic: null, arb: null, op: null, base: null,
        avax: null, ltc: null, doge: null,
      }),
    );
    registerAdapter(stubAdapter('sol', okBalance('2368210'), okTxs([])));
    const mounted = await mountProvider();
    try {
      await act(async () => {
        for (let i = 0; i < 200 && latest?.balances.sol.status !== 'available'; i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(latest?.xpubs.sol).not.toBeNull();
      expect(latest?.xpubs.sol?.xpub).toBe(SOL_ADDRESS);
      expect(latest?.balances.sol.status).toBe('available');
      expect(latest?.balances.sol.value).toBe('2368210');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet context — watch-only address fan-out (Lane B)', () => {
  // BIP-39 test-vector EVM address (wallet/core.test.ts). One 0x address
  // is the same address on all sixty-four EVM chains, so importing it must
  // create a watch entry on every one of them.
  const EVM_ADDRESS = '0x9858EfFD232B4033E47d90003D41EC34EcaEda94';
  const ETH_XPUB =
    'xpub6BsRBaXawwf5vGydzpBSDXrQJ5rZKrZQGPTWkXRTWXz1KZ11D8TixEwX3uBWHwZE1DzQJuyLT9hgZcp4bFKfYNCx5cYCYBQqP5jbxcVQumc';
  const EVM_CHAINS = [
    'eth', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'gnosis',
    'celo', 'linea', 'mantle', 'scroll', 'opbnb', 'metis', 'aurora', 'fantom',
    'zksync', 'cronos', 'kava', 'zora', 'mode', 'fraxtal', 'berachain', 'sei',
    'arbnova', 'worldchain', 'manta', 'unichain', 'ink', 'abstract', 'soneium', 'apechain',
    'sonic', 'hyperevm', 'monad', 'immutable', 'fuse', 'velas', 'syscoin', 'theta',
    'iotex', 'xlayer', 'boba', 'taiko', 'astar', 'telos', 'conflux', 'core',
    'songbird', 'rootstock', 'pulsechain', 'xdc', 'chiliz', 'etc', 'flare', 'zetachain',
    'hemi', 'bob', 'flowevm', 'robinhood', 'arc', 'plasma', 'stable', 'pharos',
  ] as const;

  it('fans one EVM address out to all sixty-four EVM chains', async () => {
    const mounted = await mountProvider();
    try {
      const result = await act(async () =>
        latest?.addWatchOnlyAddress('eth', EVM_ADDRESS, ''),
      );
      expect(result?.added).toEqual([...EVM_CHAINS]);
      expect(result?.skipped).toEqual([]);
      for (const chain of EVM_CHAINS) {
        const entry = latest?.xpubs[chain];
        expect(entry).not.toBeNull();
        expect(entry?.xpub).toBe(EVM_ADDRESS);
        expect(entry?.derivedCount).toBe(1);
      }
      // The derived address is the address itself, at index 0.
      await act(async () => {
        for (
          let i = 0;
          i < 100 &&
          latest?.addresses.eth[0]?.address !== EVM_ADDRESS;
          i++
        ) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(latest?.addresses.eth[0]?.address).toBe(EVM_ADDRESS);
    } finally {
      await mounted.cleanup();
    }
  });

  it('loads the fanned-out ETH balance on refresh, not at add', async () => {
    // fix-import-err-name-not-resolved: the add issues no fetch; the
    // balance loads on the viewing screen's mount tick, which the
    // explicit refreshBalances below stands in for.
    const mounted = await mountProvider();
    try {
      registerAdapter(stubAdapter('eth', okBalance('123'), okTxs([])));
      await act(async () => {
        await latest?.addWatchOnlyAddress('eth', EVM_ADDRESS, '');
      });
      expect(latest?.balances.eth.status).toBe('unavailable');
      await act(async () => {
        await latest?.refreshBalances();
      });
      await act(async () => {
        for (
          let i = 0;
          i < 100 && latest?.balances.eth.status !== 'available';
          i++
        ) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('123');
    } finally {
      await mounted.cleanup();
    }
  });

  it('skips chains that already have a watch-only entry, never overwriting them', async () => {
    const mounted = await mountProvider();
    try {
      // Import the same address once: all sixty-four chains are taken.
      await act(async () => {
        await latest?.addWatchOnlyAddress('eth', EVM_ADDRESS, '');
      });
      // A second import of the same address adds nothing and skips all.
      const result = await act(async () =>
        latest?.addWatchOnlyAddress('bsc', EVM_ADDRESS, ''),
      );
      expect(result?.added).toEqual([]);
      expect(result?.skipped).toEqual([...EVM_CHAINS]);
      expect(latest?.xpubs.eth?.xpub).toBe(EVM_ADDRESS);
      expect(latest?.xpubs.eth?.derivedCount).toBe(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects an extended key through the address path', async () => {
    const mounted = await mountProvider();
    try {
      await expect(
        act(async () => {
          await latest?.addWatchOnlyAddress('eth', ETH_XPUB, '');
        }),
      ).rejects.toThrow('Expected a public address');
      expect(latest?.xpubs.eth).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet context — Lane 3A streaming balances', () => {
  it('streams a fast chain before a slow chain settles; a failed chain does not block the others', async () => {
    const mounted = await mountProvider();
    try {
      // btc resolves only when the test releases it; eth and trx
      // resolve at once. Before Lane 3A the merge waited for
      // allSettled, so eth's balance was held until btc settled.
      let releaseBtc!: (result: AdapterResult<AdapterBalance>) => void;
      const btcGate = new Promise<AdapterResult<AdapterBalance>>(
        (resolve) => {
          releaseBtc = resolve;
        },
      );
      const btcOk = (value: string): AdapterResult<AdapterBalance> => ({
        status: 'ok',
        data: {
          chain: 'btc',
          address: 'test',
          networkId: 'test',
          valueBaseUnits: value,
          decimals: 8,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      });
      registerAdapter({
        ...stubAdapter('btc', okBalance('0'), okTxs([])),
        getBalance: () => btcGate,
      });
      registerAdapter(stubAdapter('eth', okBalance('111'), okTxs([])));
      registerAdapter(
        stubAdapter('trx', { status: 'error', reason: 'boom' }, okTxs([])),
      );
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // The fast chain and the failed chain land while the slow chain
      // is still fetching. The loop is long because vault derivation
      // runs first; eth lands within ~1 s of the refresh starting,
      // well inside btc's 5 s first-pass timeout.
      // Poll outside act(): state set by background timers (the
      // streaming flush, the first-pass timeout) does not re-render
      // inside an async act scope — the loop would read a stale
      // `latest` until the scope exits (verified first-hand).
      for (
        let i = 0;
        i < 200 && latest?.balances.eth.status !== 'available';
        i++
      ) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('111');
      expect(latest?.balances.trx.status).toBe('error');
      expect(latest?.balances.trx.reason).toBe('boom');
      // btc's fetch is still outstanding: still loading, or already
      // resolved as a first-pass timeout (slow setup can let the 5 s
      // window pass before the poll runs) — either way its VALUE has
      // not landed while eth's has.
      expect(latest?.balances.btc.status).not.toBe('available');
      if (latest?.balances.btc.status === 'error') {
        expect(latest?.balances.btc.reason).toBe('timeout');
      }
      // Releasing the slow chain lands it through the stream.
      releaseBtc(btcOk('222'));
      // Poll outside act(): state set by background timers (the
      // streaming flush, the first-pass timeout) does not re-render
      // inside an async act scope — the loop would read a stale
      // `latest` until the scope exits (verified first-hand).
      for (
        let i = 0;
        i < 100 && latest?.balances.btc.status !== 'available';
        i++
      ) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
      expect(latest?.balances.btc.status).toBe('available');
      expect(latest?.balances.btc.value).toBe('222');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('first pass exhausts the bounded retry, then resolves the failed chain without blocking the others', async () => {
    const mounted = await mountProvider();
    try {
      let calls = 0;
      const counting = stubAdapter(
        'eth',
        { status: 'unavailable', reason: 'rate-limited' },
        okTxs([]),
      );
      const originalGetBalance = counting.getBalance;
      counting.getBalance = async (...args) => {
        calls += 1;
        return originalGetBalance(...args);
      };
      registerAdapter(counting);
      registerAdapter(stubAdapter('btc', okBalance('222'), okTxs([])));
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // The first pass still runs the bounded retry (Lane G's 429
      // contract): three attempts, then the chain resolves as an
      // error — while the healthy chain lands through the stream.
      // Poll for the reason, not the status: the initial state is
      // already 'unavailable' (reason 'no-address'), so polling for
      // the status would exit before any refresh ran.
      // Poll outside act(): state set by background timers (the
      // streaming flush, the first-pass timeout) does not re-render
      // inside an async act scope — the loop would read a stale
      // `latest` until the scope exits (verified first-hand).
      for (
        let i = 0;
        i < 200 && latest?.balances.eth.reason !== 'rate-limited';
        i++
      ) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
      expect(latest?.balances.eth.status).toBe('unavailable');
      expect(latest?.balances.eth.reason).toBe('rate-limited');
      expect(calls).toBe(3);
      expect(latest?.balances.btc.status).toBe('available');
      expect(latest?.balances.btc.value).toBe('222');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('first-pass timeout resolves the chain as an error and the late result still lands', async () => {
    // Takes ~6 s by construction (5 s first-pass timeout + late
    // fetch), so the timeout is raised above vitest's 5 s default.
    const mounted = await mountProvider();
    try {
      registerAdapter({
        ...stubAdapter('eth', okBalance('0'), okTxs([])),
        getBalance: async () => {
          await new Promise((resolve) => setTimeout(resolve, 6000));
          return {
            status: 'ok' as const,
            data: {
              chain: 'eth' as const,
              address: 'test',
              networkId: 'test',
              valueBaseUnits: '333',
              decimals: 18,
              source: 'stub',
              fetchedAt: 0,
            },
            source: 'stub',
            fetchedAt: 0,
          };
        },
      });
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // The timeout resolves the chain as an error instead of holding
      // the hero and the rows behind it.
      // Poll outside act(): state set by background timers (the
      // streaming flush, the first-pass timeout) does not re-render
      // inside an async act scope — the loop would read a stale
      // `latest` until the scope exits (verified first-hand).
      for (
        let i = 0;
        i < 240 && latest?.balances.eth.reason !== 'timeout';
        i++
      ) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
      expect(latest?.balances.eth.status).toBe('error');
      expect(latest?.balances.eth.reason).toBe('timeout');
      // The fetch still lands a second later and overwrites the error.
      // Poll outside act(): state set by background timers (the
      // streaming flush, the first-pass timeout) does not re-render
      // inside an async act scope — the loop would read a stale
      // `latest` until the scope exits (verified first-hand).
      for (
        let i = 0;
        i < 100 && latest?.balances.eth.status !== 'available';
        i++
      ) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('333');
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  // Phase 7 (7B-3, mount-fetch freshness guard): a second refresh
  // for the same addresses immediately after a clean pass issues no
  // new adapter call — the mount tick of the next portfolio screen
  // shares the pass instead of re-firing one. Two concurrent
  // refreshes share one pass (the second joins the in-flight one).
  // `force: true` (the Refresh / Retry buttons, a confirmed swap)
  // always re-runs. A pass that ended with a chain in 'error' is
  // never fresh: the next refresh re-runs it instead of waiting out
  // the window.
  it('skips a second immediate refresh; concurrent calls share one pass; force re-runs; a failed pass re-runs', async () => {
    const mounted = await mountProvider();
    try {
      let ethCalls = 0;
      let btcCalls = 0;
      const eth = stubAdapter('eth', okBalance('1500000000000000000'), okTxs([]));
      const originalEthGetBalance = eth.getBalance;
      eth.getBalance = async (address) => {
        ethCalls += 1;
        return originalEthGetBalance(address);
      };
      const btc = stubAdapter('btc', okBalance('0'), okTxs([]));
      const originalBtcGetBalance = btc.getBalance;
      btc.getBalance = async (address) => {
        btcCalls += 1;
        return originalBtcGetBalance(address);
      };
      registerAdapter(eth);
      registerAdapter(btc);
      // All five capability chains get an ok stub here: adapter
      // registrations are module-global, so a stub from an earlier
      // test in this file (e.g. the ton 'boom' stub in the first
      // test) would otherwise leak into this test's background pass
      // and mark it failed, which the guard then rightly refuses to
      // treat as fresh.
      registerAdapter(stubAdapter('trx', okBalance('0'), okTxs([])));
      registerAdapter(stubAdapter('ton', okBalance('0'), okTxs([])));
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // Let the background passes from vault creation settle
      // first, and read the baseline counts after they are quiet:
      // vault creation can fire more than one background pass (the
      // refresh inside refreshVaultAccounts and the boot effect that
      // re-fires when the accounts land), so the assertions below are
      // deltas from a quiet baseline, not absolute counts.
      let quiet = 0;
      let lastEthCalls = -1;
      for (
        let i = 0;
        i < 100 && (latest?.balances.eth.status !== 'available' || quiet < 2);
        i++
      ) {
        await new Promise((resolve) => setTimeout(resolve, 50));
        quiet = ethCalls === lastEthCalls ? quiet + 1 : 0;
        lastEthCalls = ethCalls;
      }
      expect(latest?.balances.eth.status).toBe('available');
      const baseEth = ethCalls;
      const baseBtc = btcCalls;
      expect(baseEth).toBeGreaterThan(0);
      expect(baseBtc).toBeGreaterThan(0);
      // Second immediate refresh, same addresses, clean pass: no new calls.
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(ethCalls).toBe(baseEth);
      expect(btcCalls).toBe(baseBtc);
      // Concurrent refreshes share one pass: the forced pass starts,
      // the plain call joins it instead of starting a second.
      await act(async () => {
        await Promise.all([
          latest?.refreshBalances({ force: true }),
          latest?.refreshBalances(),
        ]);
      });
      expect(ethCalls).toBe(baseEth + 1);
      expect(btcCalls).toBe(baseBtc + 1);
      // Force re-runs both chains.
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(ethCalls).toBe(baseEth + 2);
      expect(btcCalls).toBe(baseBtc + 2);
      // A failed pass is never fresh, even with a last-good value
      // (the chain stores stale-available, not 'error').
      const failing = stubAdapter('eth', { status: 'error', reason: 'boom' }, okTxs([]));
      const originalFailingGetBalance = failing.getBalance;
      failing.getBalance = async (address) => {
        ethCalls += 1;
        return originalFailingGetBalance(address);
      };
      registerAdapter(failing);
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(ethCalls).toBe(baseEth + 3);
      expect(btcCalls).toBe(baseBtc + 3);
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.stale).toBe(true);
      // Immediate re-run after the failed pass: re-fetches.
      await act(async () => {
        await latest?.refreshBalances();
      });
      expect(ethCalls).toBe(baseEth + 4);
      expect(btcCalls).toBe(baseBtc + 4);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('a throwing adapter stores an error, not a stuck loading state, and the pass re-runs (1C-F06)', async () => {
    const mounted = await mountProvider();
    try {
      let ethCalls = 0;
      const throwing = stubAdapter('eth', okBalance('0'), okTxs([]));
      throwing.getBalance = async () => {
        ethCalls += 1;
        throw new Error('boom');
      };
      registerAdapter(throwing);
      registerAdapter(stubAdapter('btc', okBalance('0'), okTxs([])));
      registerAdapter(stubAdapter('trx', okBalance('0'), okTxs([])));
      registerAdapter(stubAdapter('ton', okBalance('0'), okTxs([])));
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // The rejection contract is preserved: the refresh rejects
      // with the adapter's error, after the other chains land.
      await act(async () => {
        await expect(
          latest?.refreshBalances({ force: true }),
        ).rejects.toThrow('boom');
      });
      // …but the chain is not left in its start state: the throw is
      // stored like a failed result, with the house reason.
      expect(latest?.balances.eth.status).toBe('error');
      expect(latest?.balances.eth.reason).toBe('fetch-failed');
      // …and the pass is stamped failed, so the immediate non-forced
      // refresh re-runs the fetch instead of the 15 s guard
      // suppressing it. The re-run throws again — swallowed here.
      const callsAfterThrow = ethCalls;
      expect(callsAfterThrow).toBeGreaterThan(0);
      await act(async () => {
        await latest?.refreshBalances().catch(() => {});
      });
      expect(ethCalls).toBeGreaterThan(callsAfterThrow);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);
});
