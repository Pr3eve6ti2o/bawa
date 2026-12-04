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

// S8-02a: a token batch that lands after the 5 s first-pass race
// must still reach state. Live symptom (Send step 2, probe12): every
// ERC-20 row showed "Balance unavailable" for 70+ s while the RPC
// had answered — the first pass stamped 'timeout' errors at 5 s and
// the late batch was merged into the pass-local record after the
// final update had already run, so it never reached state until a
// manual Retry. The capability registry is mocked to verified so the
// vault path is exercised. Only availableFor is overridden — the rest
// comes from the real module.
vi.mock('../wallet/chains', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: () => ['btc', 'eth', 'trx', 'ton'],
  };
});

// The token-balance module is dynamically imported by
// refreshTokenBalances; the Multicall3 batch read (ETH carries six
// default tokens, so it takes the batch path) answers after 6 s —
// past the 5 s first-pass race — with 1,000,000 base units (1 USDC).
// The per-token read stays immediate (it is not the slow path here).
const tokenCalls: Record<string, number> = {};
const BATCH_DELAY_MS = 6000;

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
      await new Promise((resolve) => {
        setTimeout(resolve, BATCH_DELAY_MS);
      });
      return input.tokens.map(() => okTokenBalance());
    },
  ),
}));

// Published wallet-core TREZOR BIP-39 vector (public test data, test-only):
// passphrase "TREZOR" derives ETH 0x27Ef5cDBe01777D62438AfFeb695e33fC2335979.
const VECTOR_MNEMONIC =
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
const TEST_PASSWORD = 'lane-w-token-cache-test-password-123';
const TEST_PROFILES = [
  'bawa-btc-bip84-v1',
  'bawa-evm-bip44-v1',
  'bawa-trx-bip44-v1',
  'bawa-ton-v4r2-v1',
];
const USDC_KEY = tokenKey('eth', '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48');

// Native balances refresh alongside the vault (refreshVaultAccounts
// runs refreshBalances); stub adapters keep those reads hermetic.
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

function Probe() {
  latest = useWallet();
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

async function waitFor(condition: () => boolean, tries = 100): Promise<boolean> {
  for (let i = 0; i < tries; i += 1) {
    if (condition()) return true;
    await act(async () => {
      await new Promise((resolve) => {
        setTimeout(resolve, 100);
      });
    });
  }
  return condition();
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
  setPassphraseUsed(false);
  latest = undefined;
  for (const key of Object.keys(tokenCalls)) delete tokenCalls[key];
  vi.mocked(fetchTokenBalance).mockClear();
  vi.mocked(fetchTokenBalances).mockClear();
});

describe('wallet context — late token batches (S8-02a)', () => {
  // 60 s, not the 20 s default: a test mounts the provider, creates
  // the vault (WASM derivation of four profiles) and waits out a
  // 6 s batch — the same 60 s precedent as the token-cache test.
  it('a token batch that lands after the 5 s first-pass race still reaches state', async () => {
    const mounted = await mountProvider();
    try {
      setPassphraseUsed(true);
      await act(async () => {
        await createVault(VECTOR_MNEMONIC, TEST_PASSWORD, TEST_PROFILES, 'TREZOR');
        await latest?.refreshVaultAccounts();
      });
      // The one token pass this test runs: the batch answers at 6 s,
      // past the 5 s race.
      await act(async () => {
        await latest?.refreshTokenBalances();
      });
      // The race stamps the timeout first — the batch has not landed yet.
      const timedOut = await waitFor(
        () =>
          latest?.tokenBalances[USDC_KEY]?.status === 'error' &&
          latest?.tokenBalances[USDC_KEY]?.reason === 'timeout',
        150,
      );
      expect(timedOut).toBe(true);
      // Then the late batch lands — with no second refresh and no
      // Retry. Before the fix this stayed 'error' (the late merge
      // was dropped after the final update); the wait times out and
      // the test fails.
      const landed = await waitFor(
        () =>
          latest?.tokenBalances[USDC_KEY]?.status === 'available' &&
          latest?.tokenBalances[USDC_KEY]?.value === '1000000',
        150,
      );
      expect(landed).toBe(true);
      expect(latest?.tokenBalances[USDC_KEY]).toMatchObject({
        status: 'available',
        value: '1000000',
      });
      // One batch call: the landing came from the first pass, not a
      // re-fetch.
      expect(tokenCalls[USDC_KEY]).toBe(1);
    } finally {
      await mounted.cleanup();
    }
  }, 60_000);
});
