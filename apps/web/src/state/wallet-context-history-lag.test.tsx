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
import type { AdapterTx, ChainAdapter } from '../wallet/adapters/types';

// Lane B (history lag, 2026-12-08): a settled native balance that
// changes value means a receipt (or a send) landed — history must
// re-fetch for exactly those chains, promptly, instead of waiting
// for the next boot or Activity open. The capability registry is
// mocked to verified so the adapter path is exercised. Only
// availableFor is overridden — the rest comes from the real module.
vi.mock('../wallet/chains', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: () => ['btc', 'eth'],
  };
});

// Published wallet-core TREZOR BIP-39 vector (public test data, test-only):
// passphrase "TREZOR" derives ETH 0x27Ef5cDBe01777D62438AfFeb695e33fC2335979.
const VECTOR_MNEMONIC =
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
const TEST_PASSWORD = 'lane-b-test-password-123';
const TEST_PROFILES = [
  'bawa-btc-bip84-v1',
  'bawa-evm-bip44-v1',
  'bawa-trx-bip44-v1',
  'bawa-ton-v4r2-v1',
];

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

// A stub whose native balance the test can move mid-run, with a
// counted getHistory per chain, so the trigger can be observed.
function mutableStubAdapter(
  chain: ChainAdapter['chain'],
  getValue: () => string,
  txs: AdapterTx[],
  calls: Record<string, number>,
): ChainAdapter {
  return {
    chain,
    networkId: 'test',
    getBalance: async () => ({
      status: 'ok' as const,
      data: {
        chain,
        address: 'test',
        networkId: 'test',
        valueBaseUnits: getValue(),
        decimals: 18,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    }),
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

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  setPassphraseUsed(false);
  latest = undefined;
});

describe('wallet context — balance-change history trigger (Lane B)', () => {
  it('force-refreshes history for exactly the chains whose balance moved', async () => {
    const mounted = await mountProvider();
    try {
      const calls: Record<string, number> = {};
      let ethValue = '0';
      registerAdapter(
        mutableStubAdapter('eth', () => ethValue, [makeTx('0xabc', 'eth')], calls),
      );
      registerAdapter(
        mutableStubAdapter('btc', () => '0', [], calls),
      );

      setPassphraseUsed(true);
      await act(async () => {
        await createVault(VECTOR_MNEMONIC, TEST_PASSWORD, TEST_PROFILES, 'TREZOR');
        await latest?.refreshVaultAccounts();
      });
      expect(
        await waitFor(() => latest?.history.eth.status === 'loaded'),
      ).toBe(true);
      expect(
        await waitFor(
          () =>
            latest?.balances.eth.status === 'available' ||
            latest?.balances.eth.status === 'zero',
        ),
      ).toBe(true);
      // Let any boot history pass settle, then take the baseline.
      await act(async () => {
        await new Promise((resolve) => {
          setTimeout(resolve, 500);
        });
      });
      const ethCallsAtBaseline = calls['eth'] ?? 0;
      const btcCallsAtBaseline = calls['btc'] ?? 0;
      expect(ethCallsAtBaseline).toBeGreaterThan(0);

      // The receipt: ETH moves 0 -> 0.00001 ETH while BTC sits still.
      ethValue = '10000000000000';
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      expect(
        await waitFor(() => latest?.balances.eth.value === '10000000000000'),
      ).toBe(true);
      // The trigger fires a forced, eth-scoped history refresh.
      expect(
        await waitFor(() => (calls['eth'] ?? 0) > ethCallsAtBaseline),
      ).toBe(true);
      expect(calls['eth']).toBe(ethCallsAtBaseline + 1);
      // BTC did not move, so its history was not re-fetched.
      expect(calls['btc'] ?? 0).toBe(btcCallsAtBaseline);

      // An unchanged balance pass fires nothing.
      await act(async () => {
        await latest?.refreshBalances({ force: true });
      });
      await act(async () => {
        await new Promise((resolve) => {
          setTimeout(resolve, 500);
        });
      });
      expect(calls['eth']).toBe(ethCallsAtBaseline + 1);
      expect(calls['btc'] ?? 0).toBe(btcCallsAtBaseline);
    } finally {
      await mounted.cleanup();
    }
  });
});
