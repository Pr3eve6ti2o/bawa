// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { WalletProvider, useWallet } from './wallet-context';

vi.mock('../wallet/adapters', () => ({
  getAdapter: vi.fn(() => undefined),
  getDevnetAdapter: vi.fn(() => undefined),
  getAdapterForMode: vi.fn(() => undefined),
  registerAdapter: vi.fn(),
  registerDevnetAdapter: vi.fn(),
  registeredChains: vi.fn(() => []),
  registeredDevnetChains: vi.fn(() => []),
  registerAllAdapters: vi.fn(),
  registerDevnetAdapters: vi.fn(),
}));

// The derivation is held open by the test: the mock's current
// implementation is swapped per test, so the loading window between
// setChain('loading') and the derivation landing is observable.
const mockDeriveImpl = {
  current: (_chain: unknown, xpub: string, _count: number): Promise<string[]> =>
    Promise.resolve([xpub]),
};

vi.mock('../engine/boundary', () => ({
  deriveAddresses: vi.fn(
    (chain: unknown, xpub: string, count: number) =>
      mockDeriveImpl.current(chain, xpub, count),
  ),
  validateWatchOnlyImport: vi.fn(async () => ({
    ok: true,
    kind: 'address',
  })),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// Watch-only harness address (public test data, no funds on the
// chains this test touches): the same address the live probes use.
const WATCH_ADDRESS = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';

let exposed: ReturnType<typeof useWallet> | undefined;

function Probe() {
  exposed = useWallet();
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

beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
  exposed = undefined;
  mockDeriveImpl.current = (_chain: unknown, xpub: string) =>
    Promise.resolve([xpub]);
});

afterEach(() => {
  vi.clearAllMocks();
});

describe('refreshChain — balance-loading fix (2026-12-08)', () => {
  it('keeps the previous addresses while a re-derivation is in flight', async () => {
    // The old code cleared addresses[chain] on setChain('loading'),
    // and a balance pass running alongside (the asset-detail mount
    // effect fires refreshChain and refreshBalances together) read
    // the cleared list and resolved the chain to
    // 'unavailable'/'no-address' — every detail page showed "Balance
    // unavailable" for ~45 s, on funded chains too.
    const mounted = await mountProvider();
    try {
      await act(async () => {
        await exposed?.addWatchOnlyAddress('eth', WATCH_ADDRESS, 'harness');
      });
      expect(
        exposed?.addresses.eth.map((entry) => entry.address),
      ).toEqual([WATCH_ADDRESS]);

      // Hold the re-derivation open.
      let release!: (addresses: string[]) => void;
      const held = new Promise<string[]>((resolve) => {
        release = resolve;
      });
      mockDeriveImpl.current = () => held;
      let refreshDone = false;
      const refreshPromise = exposed
        ?.refreshChain('eth')
        .then(() => {
          refreshDone = true;
        });
      expect(refreshPromise).toBeDefined();
      // Flush the synchronous setChain('loading') update while the
      // derivation is still held open.
      await act(async () => {});
      expect(refreshDone).toBe(false);
      expect(exposed?.uiState.eth).toBe('loading');
      expect(
        exposed?.addresses.eth.map((entry) => entry.address),
      ).toEqual([WATCH_ADDRESS]);

      // Release the derivation: the same addresses land and the
      // chain is ready.
      await act(async () => {
        release([WATCH_ADDRESS]);
        await refreshPromise;
      });
      expect(exposed?.uiState.eth).toBe('ready');
      expect(
        exposed?.addresses.eth.map((entry) => entry.address),
      ).toEqual([WATCH_ADDRESS]);
    } finally {
      await mounted.cleanup();
    }
  });
});
