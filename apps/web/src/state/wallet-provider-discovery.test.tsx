// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import {
  REFRESH_CONCURRENCY_LIMIT,
  WalletProvider,
  useWallet,
} from './wallet-context';
import type { WalletContextValue } from './wallet-context';
import { createVault, deleteVault } from '../wallet/vault';
import { registerAdapter } from '../wallet/adapters';
import type {
  AdapterResult,
  AdapterTx,
  ChainAdapter,
} from '../wallet/adapters/types';
import { deriveAddressesAt } from '../wallet/core';
import type { ReceiveScanResult } from '../wallet/receive-discovery';
import { TEST_VAULT_PROFILE_IDS } from './test-helpers';

// Same capability mock as wallet-provider-balances.test.tsx: the
// capability registry is mocked to verified so the adapter path is
// exercised. Only availableFor is overridden — the rest (incl.
// pathFor, used by deriveAddressesAt) comes from the real module.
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
const TEST_PASSWORD = 'w03-discovery-test-password';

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

const makeTx = (hash: string, timestamp: number): AdapterTx => ({
  hash,
  chain: 'eth',
  networkId: 'eip155:1',
  direction: 'in',
  amountBaseUnits: '1000',
  counterparty: null,
  timestamp,
  status: 'confirmed',
  explorerUrl: null,
});

const okTxs = (txs: AdapterTx[]): AdapterResult<AdapterTx[]> =>
  ({ status: 'ok' as const, data: txs, source: 'stub', fetchedAt: 0 });

// Address-aware ETH stub: each address reads its own balance and
// history (other addresses read zero / empty), so the test can tell
// whether a rotated or scanned address was actually included.
function ethStub(
  balancesByAddress: Record<string, string>,
  txsByAddress: Record<string, AdapterTx[]>,
): ChainAdapter {
  return {
    chain: 'eth',
    networkId: 'eip155:1',
    getBalance: async (address: string) => ({
      status: 'ok' as const,
      data: {
        chain: 'eth' as const,
        address,
        networkId: 'eip155:1',
        valueBaseUnits: balancesByAddress[address] ?? '0',
        decimals: 18,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    }),
    getHistory: async (address: string) => okTxs(txsByAddress[address] ?? []),
    estimateFee: async () => ({
      status: 'unavailable' as const,
      reason: 'stub',
    }),
    getTxInputs: async () => ({
      status: 'unavailable' as const,
      reason: 'stub',
    }),
    broadcast: async () => {
      throw new Error('Sending funds is switched off until it is separately approved.');
    },
  };
}

function zeroSolStub(): ChainAdapter {
  return {
    chain: 'sol',
    networkId: 'test',
    getBalance: async (address: string) => ({
      status: 'ok' as const,
      data: {
        chain: 'sol' as const,
        address,
        networkId: 'test',
        valueBaseUnits: '0',
        decimals: 9,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    }),
    getHistory: async () => okTxs([]),
    estimateFee: async () => ({
      status: 'unavailable' as const,
      reason: 'stub',
    }),
    getTxInputs: async () => ({
      status: 'unavailable' as const,
      reason: 'stub',
    }),
    broadcast: async () => {
      throw new Error('Sending funds is switched off until it is separately approved.');
    },
  };
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  latest = undefined;
  // The capability mock lets 'sol' through for balance/history, so
  // the real Solana adapter would otherwise make live RPC calls in
  // jsdom. A zero stub keeps every test in this file off the network.
  registerAdapter(zeroSolStub());
});

describe('W-03 receive discovery — provider aggregation and scan', () => {
  it('a mocked balance at receive index 2 shows in the dashboard total and history', async () => {
    const mounted = await mountProvider();
    try {
      const index0 = (await deriveAddressesAt(TEST_MNEMONIC, '', 0, 0)).eth;
      const index2 = (await deriveAddressesAt(TEST_MNEMONIC, '', 0, 2)).eth;
      const tx0 = makeTx('0xaaa', 1700000000000);
      const tx2 = makeTx('0xbbb', 1700000001000);
      registerAdapter(
        ethStub(
          { [index0]: '1000000000000000000', [index2]: '2000000000000000000' },
          { [index0]: [tx0], [index2]: [tx2] },
        ),
      );
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // Rotate twice. Index 2 is already funded (another device
      // used it), so the H3 candidate probe skips it and the
      // second rotation lands on index 3; the skipped index 2 is
      // recorded as discovered, never re-issued.
      await act(async () => {
        await latest?.nextReceiveAddress('eth');
      });
      await act(async () => {
        await latest?.nextReceiveAddress('eth');
      });
      expect(latest?.receiveIndices.eth).toBe(3);
      await act(async () => {
        await latest?.refreshVaultAccounts();
        await latest?.refreshBalances();
        await latest?.refreshHistory();
      });
      expect(
        (latest?.discoveredReceiveAddresses.eth ?? []).map((entry) => entry.index),
      ).toEqual([1, 2, 3]);
      // Acceptance (W-03): the index-2 balance is in the dashboard total.
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('3000000000000000000');
      // …and its history is merged in.
      expect(latest?.history.eth.status).toBe('loaded');
      expect((latest?.history.eth.txs ?? []).map((tx) => tx.hash).sort()).toEqual([
        '0xaaa',
        '0xbbb',
      ]);
      // The send screen resolves the signing index from the address.
      expect(latest?.receiveIndexForAddress('eth', index0)).toBe(0);
      expect(latest?.receiveIndexForAddress('eth', index2)).toBe(2);
      expect(
        latest?.receiveIndexForAddress('eth', '0x0000000000000000000000000000000000000000'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
    // Vault creation + HD derivation + three refresh passes run the
    // WASM core several times; a timed debug run of this exact flow
    // measured 109 s on this shared sandbox (10 lanes contending for
    // 1.5 CPUs), so the budget is 180 s. The timeout is a harness
    // budget for the sandbox, not a product gate — the same reason
    // send.test.ts carries 60 s on its slow signing tests.
  }, 180000);

  it('the on-demand scan finds a funded address past the rotation index', async () => {
    const mounted = await mountProvider();
    try {
      const index0 = (await deriveAddressesAt(TEST_MNEMONIC, '', 0, 0)).eth;
      const index2 = (await deriveAddressesAt(TEST_MNEMONIC, '', 0, 2)).eth;
      const index3 = (await deriveAddressesAt(TEST_MNEMONIC, '', 0, 3)).eth;
      registerAdapter(
        ethStub(
          {
            [index0]: '1000000000000000000',
            [index2]: '2000000000000000000',
            // Index 3 holds funds the wallet never rotated to.
            [index3]: '500000000000000000',
          },
          {},
        ),
      );
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // Rotate once only: indices 2 and 3 are funded past the
      // rotation index for the scan to find (rotating onto them
      // would now skip them via the H3 probe instead).
      await act(async () => {
        await latest?.nextReceiveAddress('eth');
      });
      let scanResult: ReceiveScanResult | undefined;
      await act(async () => {
        scanResult = await latest?.discoverReceiveAddresses('eth');
      });
      expect(scanResult?.stopped).toBe('gap');
      expect((scanResult?.found ?? []).map((entry) => entry.index)).toEqual([2, 3]);
      expect(
        (latest?.discoveredReceiveAddresses.eth ?? []).map((entry) => entry.index),
      ).toEqual([1, 2, 3]);
      // The scanned balance joins the total at once.
      expect(latest?.balances.eth.status).toBe('available');
      expect(latest?.balances.eth.value).toBe('3500000000000000000');
    } finally {
      await mounted.cleanup();
    }
    // See the timeout note on the test above.
  }, 180000);

  it('caps concurrent balance reads at the limiter with many owned addresses (1C-F05)', async () => {
    const mounted = await mountProvider();
    try {
      let inFlight = 0;
      let maxInFlight = 0;
      const stub = ethStub({}, {});
      const innerGetBalance = stub.getBalance;
      if (innerGetBalance === undefined) throw new Error('stub has no getBalance');
      stub.getBalance = async (address: string) => {
        inFlight += 1;
        maxInFlight = Math.max(maxInFlight, inFlight);
        try {
          await new Promise((resolve) => setTimeout(resolve, 20));
          return await innerGetBalance(address);
        } finally {
          inFlight -= 1;
        }
      };
      registerAdapter(stub);
      // The capability mock lets btc/trx/ton through too, and their
      // real adapters would make live RPC calls in jsdom — each with
      // the bounded retry's 1 s + 2 s delays, queuing slow work ahead
      // of the measured pass and starving the aggregate past its 5 s
      // first-pass race (the same reason beforeEach registers the
      // zero SOL stub). Zero stubs keep the measured pass clean.
      const zeroChainStub = (
        chain: 'btc' | 'trx' | 'ton',
        decimals: number,
      ): ChainAdapter => ({
        chain,
        networkId: 'test',
        getBalance: async (address: string) => ({
          status: 'ok' as const,
          data: {
            chain,
            address,
            networkId: 'test',
            valueBaseUnits: '0',
            decimals,
            source: 'stub',
            fetchedAt: 0,
          },
          source: 'stub',
          fetchedAt: 0,
        }),
        getHistory: async () => okTxs([]),
        estimateFee: async () => ({
          status: 'unavailable' as const,
          reason: 'stub',
        }),
        getTxInputs: async () => ({
          status: 'unavailable' as const,
          reason: 'stub',
        }),
        broadcast: async () => {
          throw new Error('Sending funds is switched off until it is separately approved.');
        },
      });
      registerAdapter(zeroChainStub('btc', 8));
      registerAdapter(zeroChainStub('trx', 6));
      registerAdapter(zeroChainStub('ton', 9));
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      // Five rotations: the wallet now owns receive indices 1–5 on
      // ETH — main index 0 plus five discovered, six owned addresses.
      for (let i = 0; i < 5; i += 1) {
        await act(async () => {
          await latest?.nextReceiveAddress('eth');
        });
      }
      expect(
        (latest?.discoveredReceiveAddresses.eth ?? []).map((entry) => entry.index),
      ).toEqual([1, 2, 3, 4, 5]);
      // One forced pass to settle the state. The counter measures the
      // whole run — background rotation refreshes included — because
      // the limiter is shared across passes: any burst anywhere in
      // the run would show up here. (Do NOT reset the counters
      // mid-run: a reset while background calls are still in flight
      // drives the in-flight count negative and corrupts the max.)
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(maxInFlight).toBeGreaterThan(1);
      expect(maxInFlight).toBeLessThanOrEqual(REFRESH_CONCURRENCY_LIMIT);
      // …and the aggregate still sums all six (zero) addresses.
      expect(latest?.balances.eth.status).toBe('zero');
      expect(latest?.balances.eth.value).toBe('0');
    } finally {
      await mounted.cleanup();
    }
    // See the timeout note on the test above.
  }, 180000);

  it('H3: rotation fails closed and rolls back when the probe errors', async () => {
    const mounted = await mountProvider();
    try {
      const stub = ethStub({}, {});
      stub.getBalance = async () =>
        ({ status: 'error' as const, reason: 'provider down' }) as never;
      registerAdapter(stub);
      await act(async () => {
        await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
        await latest?.refreshVaultAccounts();
      });
      const before = latest?.receiveIndices.eth ?? 0;
      let thrown: unknown;
      await act(async () => {
        try {
          await latest?.nextReceiveAddress('eth');
        } catch (cause) {
          thrown = cause;
        }
      });
      expect(thrown).toBeInstanceOf(Error);
      expect((thrown as Error).message).toContain('Could not check');
      // Rolled back: the unchecked candidate was never issued.
      expect(latest?.receiveIndices.eth ?? 0).toBe(before);
      expect(latest?.discoveredReceiveAddresses.eth ?? []).toEqual([]);
      // Payment issuance fails closed the same way.
      await act(async () => {
        await expect(
          latest?.createFreshReceiveAddresses(['eth']),
        ).rejects.toThrow('Could not check');
      });
      expect(latest?.receiveIndices.eth ?? 0).toBe(before);
    } finally {
      await mounted.cleanup();
    }
  }, 180000);
});
