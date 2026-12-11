// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter, Route, Routes } from 'react-router';
import { LAST_USED_CHAIN_KEY } from './chain-search-select';
import { ADDRESS_BOOK_KEY } from '../wallet/address-book';
import { SendScreen } from './send';
import { signEvmOffline } from '../wallet/send';
import { runSendSimulation } from '../wallet/run-send-simulation';
import { beginTxLifecycleToast } from '../wallet/tx-lifecycle-toast';
import { useWallet } from '../state/wallet-context';
import { usePrices } from '../wallet/prices';
import { getAdapterForMode, getDevnetAdapter } from '../wallet/adapters';
import type { ChainAdapter } from '../wallet/adapters/types';
import { BROADCAST_DISABLED_MESSAGE } from '../wallet/adapters/types';
import {
  templateAllowsChain,
  templateExpectedChains,
} from '../wallet/template-test';
import { SUPPORTED_CHAINS } from '../wallet/chains';
import type { ChainId } from '../engine/boundary';

vi.mock('../state/wallet-context', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../state/wallet-context')>();
  return {
    ...actual,
    useWallet: vi.fn(),
    ensureAdapters: vi.fn(async () => undefined),
    ensureDevnetAdapters: vi.fn(async () => undefined),
  };
});

const ethAdapter: ChainAdapter = {
  chain: 'eth',
  networkId: 'eip155:1',
  getBalance: async () => ({
    status: 'ok',
    data: {
      chain: 'eth',
      address: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
      networkId: 'eip155:1',
      valueBaseUnits: '1000000000000000000',
      decimals: 18,
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  }),
  getHistory: async () => ({
    status: 'ok',
    data: [],
    source: 'stub',
    fetchedAt: 0,
  }),
  estimateFee: async () => ({
    status: 'ok',
    data: {
      chain: 'eth',
      networkId: 'eip155:1',
      feeBaseUnits: '420000000000000',
      unit: 'wei',
      note: 'stub fee',
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  }),
  getTxInputs: async () => ({
    status: 'ok',
    data: { kind: 'nonce', nonce: 7 },
    source: 'stub',
    fetchedAt: 0,
  }),
  broadcast: async (): Promise<never> => {
    throw new Error('disabled');
  },
};

vi.mock('../wallet/adapters', () => ({
  getAdapter: vi.fn(() => ethAdapter),
  getAdapterForMode: vi.fn(() => ethAdapter),
  getDevnetAdapter: vi.fn(),
  registerAdapter: vi.fn(),
  registeredChains: vi.fn(() => ['eth']),
  registerAllAdapters: vi.fn(),
}));

// Lane P2-B (M4): the lifecycle toast is stubbed at the module
// boundary — the screen test asserts the screen starts/advances it;
// the toast's own stages are covered in tx-lifecycle-toast.test.ts.
vi.mock('../wallet/tx-lifecycle-toast', () => ({
  beginTxLifecycleToast: vi.fn(() => ({
    id: 1,
    submitted: vi.fn(),
    failed: vi.fn(),
  })),
}));

// G-02 Lane C: the chain simulation is mocked at the dispatch
// boundary — the engines are covered in their own tests, and the
// real engines would call live RPCs from this screen test. Default
// null (no simulation leg) so existing tests see the neutral note;
// the gate tests below override per test and restore in finally.
vi.mock('../wallet/run-send-simulation', () => ({
  runSendSimulation: vi.fn(async () => null),
}));

// Real validateRecipient/previewSendAmount; only the offline signer is
// stubbed (its real behaviour is covered in send.test.ts).
vi.mock('../wallet/send', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/send')>();
  return {
    ...actual,
    signEvmOffline: vi.fn(async () => ({
      ok: true,
      signedTxHex: '0xdeadbeef',
      txHash: '0xhash1234',
      from: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
    })),
    signEvmTokenOffline: vi.fn(async () => ({
      ok: true,
      signedTxHex: '0xdeadbeef',
      txHash: '0xhash1234',
      from: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
    })),
  };
});

// The token simulate re-reads the token balance live; stub that read
// (100 USDC) so the screen test stays hermetic — the real simulate
// is covered in send.test.ts with stub adapters.
vi.mock('../wallet/adapters/token-balances', async (importOriginal) => {
  const actual =
    await importOriginal<
      typeof import('../wallet/adapters/token-balances')
    >();
  return {
    ...actual,
    fetchTokenBalance: vi.fn(async () => ({
      status: 'ok',
      data: {
        chain: 'eth',
        address: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        networkId: 'eip155:1',
        valueBaseUnits: '100000000',
        decimals: 6,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    })),
  };
});

vi.mock('../wallet/vault', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/vault')>();
  return {
    ...actual,
    getSessionPassphrase: vi.fn(() => ''),
    withMnemonicAsync: vi.fn(
      async (fn: (mnemonic: string) => Promise<unknown>) =>
        fn(
          'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
        ),
    ),
  };
});

// Redesign Lane 3: the details step shows a fiat equivalent under the
// amount, so the screen now reads the price feeds. The native feed is
// mocked with a fresh ETH/BSC quote (real unitPriceForChain /
// isFreshQuote / fiat math — only the hook's fetch is stubbed); the
// token feed stays idle, so no token price is ever asserted here and
// no real network call fires from the test.
vi.mock('../wallet/prices', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../wallet/prices')>()),
  usePrices: vi.fn(),
}));

vi.mock('../wallet/token-prices', () => ({
  useTokenPrices: () => ({
    state: { status: 'idle', entries: {} },
    refresh: vi.fn(),
  }),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const FROM = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

function setWallet(overrides: Record<string, unknown> = {}): void {
  vi.mocked(useWallet).mockReturnValue({
    vaultState: 'unlocked',
    vaultAddresses: { btc: [], eth: [FROM], trx: [], ton: [] },
    balances: {
      btc: { status: 'unavailable', reason: 'no-adapter' },
      eth: { status: 'available', value: '1000000000000000000' },
      trx: { status: 'unavailable', reason: 'no-adapter' },
      ton: { status: 'unavailable', reason: 'no-adapter' },
    },
    selectedChain: 'eth',
    customTokens: [],
    tokenBalances: {},
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
}

function setPrices(): void {
  // Fresh quotes (10-minute max age): 0.5 ETH is $1,000, 0.5 BNB $150.
  const now = Date.now();
  const fresh = (chain: 'eth' | 'bsc', usdPrice: string) => ({
    status: 'fresh' as const,
    quote: {
      chain,
      usdPrice,
      providerUpdatedAtMs: now,
      fetchedAtMs: now,
      source: 'CoinGecko' as const,
    },
  });
  vi.mocked(usePrices).mockReturnValue({
    state: {
      status: 'ready',
      entries: { eth: fresh('eth', '2000'), bsc: fresh('bsc', '300') },
      lastFetchedAtMs: now,
    },
    refresh: vi.fn(),
  } as unknown as ReturnType<typeof usePrices>);
}

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  expect(button).not.toBeUndefined();
  return button as HTMLButtonElement;
}

async function clickLabel(div: HTMLDivElement, label: string): Promise<void> {
  const button = div.querySelector(
    `button[aria-label="${label}"]`,
  ) as HTMLButtonElement | null;
  expect(button).not.toBeNull();
  await act(async () => {
    button?.click();
  });
}

async function mountScreen(initialEntries: string[] = ['/send']) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={initialEntries}>
        <Routes>
          <Route path="/send" element={<SendScreen />} />
        </Routes>
      </MemoryRouter>,
    );
  });
  return {
    div,
    rerender: async () => {
      await act(async () => {
        root.render(
          <MemoryRouter initialEntries={initialEntries}>
            <Routes>
              <Route path="/send" element={<SendScreen />} />
            </Routes>
          </MemoryRouter>,
        );
      });
    },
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

async function click(div: HTMLDivElement, text: string): Promise<void> {
  await act(async () => {
    findButton(div, text).click();
  });
}

async function waitForInput(
  div: HTMLDivElement,
  selector: string,
  timeoutMs = 10000,
): Promise<HTMLInputElement> {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    const el = div.querySelector(selector) as HTMLInputElement | null;
    if (el) return el;
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
  }
  throw new Error(`timed out waiting for ${selector}`);
}

async function waitForText(
  div: HTMLDivElement,
  text: string,
  timeoutMs = 10000,
): Promise<void> {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    if (div.textContent?.includes(text)) return;
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
  }
  throw new Error(`timed out waiting for text: ${text}`);
}

async function clickContaining(div: HTMLDivElement, text: string): Promise<void> {
  const button = [...div.querySelectorAll('button')].find((candidate) =>
    candidate.textContent?.includes(text),
  );
  expect(button).not.toBeUndefined();
  await act(async () => {
    button?.click();
  });
}

async function openChainPicker(div: HTMLDivElement): Promise<void> {
  // Redesign Lane 3: the chain step is a search picker (role=
  // "combobox" + listbox), not a chip row. Focus (and click, for the
  // already-focused case) opens the list.
  // P1 (Lane S1): Send opens on the amount form now, so the picker is
  // not on screen at mount — step back to it first (details → token
  // → chain) when it is not there yet.
  let input = div.querySelector('#chain-search') as HTMLInputElement | null;
  if (input === null) {
    // Deep Audit 2 (B-F9): the two steps name their destination now.
    await click(div, 'Change token');
    await click(div, 'Change network');
    input = div.querySelector('#chain-search') as HTMLInputElement | null;
  }
  expect(input).not.toBeNull();
  await act(async () => {
    input?.focus();
    input?.click();
  });
}

function chainOptionNames(div: HTMLDivElement): string[] {
  // The option label reads "<Display name> <CHAIN ID>"; strip the id.
  // (P1 Lane S1: the label span carries data-chain-option-name, so the
  // row's other spans — logo, symbol, Selected — cannot be mistaken
  // for the name.)
  return [...div.querySelectorAll('[role="option"]')].map((candidate) => {
    const label =
      candidate.querySelector('[data-chain-option-name]')?.textContent ?? '';
    return label.replace(/\s+[A-Z0-9]+$/, '').trim();
  });
}

async function pickChain(div: HTMLDivElement, name: string): Promise<void> {
  await openChainPicker(div);
  const options = [...div.querySelectorAll('[role="option"]')];
  const names = chainOptionNames(div);
  const at = names.indexOf(name);
  expect(at).toBeGreaterThanOrEqual(0);
  await act(async () => {
    (options[at] as HTMLElement).click();
  });
}

async function reachReview(div: HTMLDivElement): Promise<void> {
  // Round 2, item 8: chain → token → details → review. The recipient
  // and amount share the details step; Review follows.
  // P1 (Lane S1): Send opens straight on the amount form with the
  // last-used chain pre-selected — no chain or token pick first.
  const recipient = div.querySelector(
    '#send-recipient',
  ) as HTMLInputElement;
  await act(async () => {
    setInputValue(recipient, RECIPIENT);
  });
  const amount = await waitForInput(div, '#send-amount');
  await act(async () => {
    setInputValue(amount, '0.5');
  });
  await click(div, 'Review');
  await waitForText(div, 'Review your send');
}

beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  // Recents live in localStorage and would otherwise leak between
  // tests (a Recent row changes what the chain step shows).
  localStorage.clear();
  setPrices();
  // P1 (Lane S1): Send mounts on the details step now, so the screen
  // calls getAdapterForMode more than once per mount — a one-shot fee
  // override is consumed before the fee estimate the test waits for.
  // Fee tests set a persistent override; restore the stub adapter here
  // so it cannot leak into the next test (clearAllMocks keeps
  // implementations).
  vi.mocked(getAdapterForMode).mockReturnValue(ethAdapter);
});

describe('send screen', () => {
  it('debounces the fee estimate while typing (1B-F46)', async () => {
    const estimateFeeImpl: typeof ethAdapter.estimateFee = async () => ({
      status: 'ok',
      data: {
        chain: 'eth',
        networkId: 'eip155:1',
        feeBaseUnits: '420000000000000',
        unit: 'wei',
        note: 'stub fee',
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    });
    const estimateFee = vi.fn(estimateFeeImpl);
    const previousEstimateFee = ethAdapter.estimateFee;
    ethAdapter.estimateFee = estimateFee;
    setWallet();
    const mounted = await mountScreen();
    try {
      // Let the mount estimate land first, so the delta below is
      // only the keystrokes.
      const start = Date.now();
      while (estimateFee.mock.calls.length < 1 && Date.now() - start < 5000) {
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 50));
        });
      }
      expect(estimateFee.mock.calls.length).toBeGreaterThanOrEqual(1);
      const callsAfterMount = estimateFee.mock.calls.length;
      // Three rapid keystrokes in the amount field.
      const amount = await waitForInput(mounted.div, '#send-amount');
      for (const value of ['0.1', '0.12', '0.123']) {
        await act(async () => {
          setInputValue(amount, value);
        });
      }
      // Before the 600 ms debounce elapses, no new estimate fires.
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 300));
      });
      expect(estimateFee.mock.calls.length).toBe(callsAfterMount);
      // After the quiet period, exactly one estimate fires for the
      // settled value — not one per keystroke.
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 500));
      });
      expect(estimateFee.mock.calls.length).toBe(callsAfterMount + 1);
    } finally {
      ethAdapter.estimateFee = previousEstimateFee;
      await mounted.cleanup();
    }
  });

  it('shows the no-wallet state when no vault address exists', async () => {
    setWallet({
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No wallet yet');
      expect(
        mounted.div.querySelector('a[href="/create-wallet"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('walks the ETH flow to a sent result in one tap', async () => {
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      // Send-flow fix: the entry banner states the one-tap flow —
      // tapping Send signs and broadcasts in the same tap.
      expect(mounted.div.textContent).toContain(
        'One tap sends it: tapping Send signs the transaction and broadcasts it.',
      );
      await reachReview(mounted.div);
      expect(mounted.div.textContent).toContain('Review your send');
      expect(mounted.div.textContent).toContain('0.5 ETH');
      expect(mounted.div.textContent).toContain('0.00042 ETH');
      expect(mounted.div.textContent).toContain('0.50042 ETH');
      // W-02: the review shows the preview's fee note, which states
      // the gas estimate status — the stub adapter has no estimator,
      // so the note says the estimate was unavailable and the
      // standard 21,000 limit applies (it no longer repeats the
      // adapter's own 'stub fee' note).
      expect(mounted.div.textContent).toContain('gas estimate unavailable');
      // Send-flow fix: the review warning states the one-tap flow.
      expect(mounted.div.textContent).toContain('One tap sends it.');
      expect(mounted.div.textContent).toContain(
        'Tapping Send signs the transaction with your vault key and broadcasts it in one tap',
      );
      expect(mounted.div.textContent).not.toContain('Sign offline');
      expect(mounted.div.textContent).not.toContain('Send now');
      // No broadcast before the tap: the tap is what sends.
      expect(broadcast).not.toHaveBeenCalled();
      expect(beginTxLifecycleToast).not.toHaveBeenCalled();
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      // No signed-not-sent state in between: the result is sent.
      expect(mounted.div.textContent).not.toContain('Signed — ready to send');
      expect(mounted.div.textContent).toContain('0xmainnethash');
      expect(mounted.div.textContent).toContain(
        'https://eth.blockscout.com/tx/0xmainnethash',
      );
      // The Transaction row shows the broadcast hash once submitted —
      // the signed hash (0xhash1234) is superseded by it. The signed
      // payload hex is still shown below.
      expect(mounted.div.textContent).toContain('0xdeadbeef');
      expect(mounted.div.textContent).toContain('Signed transaction (hex)');
      expect(broadcast).toHaveBeenCalledTimes(1);
      expect(broadcast).toHaveBeenCalledWith('0xdeadbeef');
      // Lane P2-B (M4): the toast starts at the Send tap and moves to
      // submitted with the hash and link.
      expect(beginTxLifecycleToast).toHaveBeenCalledTimes(1);
      const handle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(handle!.submitted).toHaveBeenCalledWith({
        chain: 'eth',
        txHash: '0xmainnethash',
        explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
        devnet: false,
      });
      expect(handle!.failed).not.toHaveBeenCalled();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  // G-02 Lane C: tap-time revert gate (R-13). The review-time run
  // already shows the revert, but the Send button stays enabled —
  // the tap-time re-run is the enforcement, and chain state may have
  // changed. A revert at tap time blocks: error + back to review +
  // failed toast, nothing signed or broadcast.
  it('G-02 tap-time gate: a reverting chain simulation blocks the send', async () => {
    vi.mocked(runSendSimulation).mockResolvedValue({
      status: 'revert',
      chain: 'eth',
      reason: 'ERC20: transfer amount exceeds balance',
    });
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      // The review-time run shows the revert prominently...
      await waitForText(
        mounted.div,
        'This send would revert: ERC20: transfer amount exceeds balance',
      );
      // ...but Send stays enabled: the tap-time re-run enforces.
      expect(findButton(mounted.div, 'Send').disabled).toBe(false);
      await click(mounted.div, 'Send');
      await waitForText(
        mounted.div,
        'This send would revert: ERC20: transfer amount exceeds balance',
      );
      // Still on review, nothing signed or broadcast.
      expect(mounted.div.textContent).toContain('Review your send');
      expect(vi.mocked(signEvmOffline).mock.calls).toHaveLength(0);
      expect(broadcast).not.toHaveBeenCalled();
      const handle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(handle!.failed).toHaveBeenCalled();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      vi.mocked(runSendSimulation).mockResolvedValue(null);
      await mounted.cleanup();
    }
  });

  // G-02 Lane C: an unavailable simulation never blocks — the
  // review-time section already warned, and the send proceeds.
  it('G-02 tap-time gate: an unavailable simulation still sends', async () => {
    vi.mocked(runSendSimulation).mockResolvedValue({
      status: 'unavailable',
      chain: 'eth',
      reason: 'The network did not answer the simulation check.',
    });
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await waitForText(
        mounted.div,
        'Simulation unavailable: The network did not answer the simulation check.',
      );
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      expect(vi.mocked(signEvmOffline).mock.calls).toHaveLength(1);
      expect(broadcast).toHaveBeenCalledTimes(1);
      expect(broadcast).toHaveBeenCalledWith('0xdeadbeef');
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      vi.mocked(runSendSimulation).mockResolvedValue(null);
      await mounted.cleanup();
    }
  });

  // G-02 Lane C: an ok simulation proceeds, and the tap-time re-run
  // refreshes the review-time result (review-time run + tap-time
  // run = at least two calls).
  it('G-02 tap-time gate: an ok simulation proceeds', async () => {
    vi.mocked(runSendSimulation).mockResolvedValue({
      status: 'ok',
      chain: 'eth',
      kind: 'native',
      amountBaseUnits: '500000000000000000',
      recipient: RECIPIENT,
      approvalsChange: 'none',
    });
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await waitForText(
        mounted.div,
        'Simulation: this send will go through.',
      );
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      expect(vi.mocked(signEvmOffline).mock.calls).toHaveLength(1);
      expect(broadcast).toHaveBeenCalledTimes(1);
      expect(vi.mocked(runSendSimulation).mock.calls.length).toBeGreaterThanOrEqual(2);
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      vi.mocked(runSendSimulation).mockResolvedValue(null);
      await mounted.cleanup();
    }
  });

  it('signs and broadcasts in the same tap, with no second confirmation', async () => {
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      // The review offers one action, Send — no Sign offline, no
      // Send now — and nothing is broadcast before it is tapped.
      expect(mounted.div.textContent).toContain(RECIPIENT);
      expect(mounted.div.textContent).toContain('0.5 ETH');
      expect(broadcast).not.toHaveBeenCalled();
      expect(beginTxLifecycleToast).not.toHaveBeenCalled();
      expect(vi.mocked(signEvmOffline).mock.calls).toHaveLength(0);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      // One tap: one sign, one broadcast of the signed payload.
      expect(vi.mocked(signEvmOffline).mock.calls).toHaveLength(1);
      expect(broadcast).toHaveBeenCalledTimes(1);
      expect(broadcast).toHaveBeenCalledWith('0xdeadbeef');
      expect(mounted.div.textContent).toContain('0xmainnethash');
      expect(mounted.div.textContent).toContain(
        'https://eth.blockscout.com/tx/0xmainnethash',
      );
      // Lane P2-B (M4): the toast starts at the tap and moves to
      // submitted with the hash and link.
      expect(beginTxLifecycleToast).toHaveBeenCalledTimes(1);
      const handle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(handle!.submitted).toHaveBeenCalledWith({
        chain: 'eth',
        txHash: '0xmainnethash',
        explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
        devnet: false,
      });
      expect(handle!.failed).not.toHaveBeenCalled();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it('leaving review without tapping Send never broadcasts', async () => {
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      expect(broadcast).not.toHaveBeenCalled();
      expect(beginTxLifecycleToast).not.toHaveBeenCalled();
      // Back to details without sending: still nothing broadcast.
      await click(mounted.div, 'Back');
      await waitForInput(mounted.div, '#send-amount');
      expect(broadcast).not.toHaveBeenCalled();
      expect(beginTxLifecycleToast).not.toHaveBeenCalled();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it('a refused broadcast keeps the hex and offers a fresh retry, not a replay', async () => {
    const broadcast = vi
      .fn()
      .mockRejectedValueOnce(
        new Error('insufficient funds for gas * price + value'),
      )
      .mockResolvedValueOnce({
        txHash: '0xmainnethash',
        explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
      });
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Send failed — not sent');
      // L-43: the refusal reason is shown specifically, but translated
      // — the provider's 'insufficient funds for gas * price + value'
      // wording never reaches the screen verbatim.
      expect(mounted.div.textContent).toContain(
        'Not enough funds to cover the amount plus the network fee.',
      );
      // The signed transaction stays available for inspection.
      expect(mounted.div.textContent).toContain('0xdeadbeef');
      // Audit W-05: the locally computed hash of the refused signed
      // transaction (0xhash1234) must NOT be shown as if it were a
      // transaction — the network refused it, so none exists.
      expect(mounted.div.textContent).not.toContain('0xhash1234');
      expect(mounted.div.textContent).toContain(
        'Not sent — no transaction exists on the network.',
      );
      expect(mounted.div.textContent).toContain(
        'the send is rebuilt from scratch with live fees',
      );
      // The retry re-runs the whole send: a fresh sign, then a fresh
      // broadcast — the refused payload is never replayed.
      await click(mounted.div, 'Try sending again');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      expect(broadcast).toHaveBeenCalledTimes(2);
      expect(vi.mocked(signEvmOffline).mock.calls).toHaveLength(2);
      expect(broadcast).toHaveBeenNthCalledWith(1, '0xdeadbeef');
      expect(broadcast).toHaveBeenNthCalledWith(2, '0xdeadbeef');
      expect(mounted.div.textContent).toContain('0xmainnethash');
      // Lane G4: the submitted-state explorer link is a 44px tap
      // target at mobile widths.
      const explorerLink = [...mounted.div.querySelectorAll('a')].find(
        (a) =>
          a.getAttribute('href') ===
          'https://eth.blockscout.com/tx/0xmainnethash',
      );
      expect(explorerLink?.classList.contains('min-h-11')).toBe(true);
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it('an unclear broadcast outcome offers no retry and says to check the network', async () => {
    const broadcast = vi.fn(async (): Promise<never> => {
      throw new Error('Network error: request timed out');
    });
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Send unclear — check the network');
      expect(mounted.div.textContent).toContain(
        'It is unclear whether the transaction was sent',
      );
      expect(mounted.div.textContent).toContain('0xdeadbeef');
      // Lane G4: the unknown-outcome explorer link is a 44px tap
      // target at mobile widths.
      const unclearLink = [...mounted.div.querySelectorAll('a')].find(
        (a) =>
          a.textContent === 'Check this transaction on the explorer',
      );
      expect(unclearLink?.classList.contains('min-h-11')).toBe(true);
      // No retry: the transaction may have landed.
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Try sending again',
        ),
      ).toBeUndefined();
      expect(broadcast).toHaveBeenCalledTimes(1);
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it('a chain without broadcast shows the guided path instead of a send', async () => {
    const broadcast = vi.fn(async (): Promise<never> => {
      throw new Error(BROADCAST_DISABLED_MESSAGE);
    });
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Signed, not sent yet');
      expect(mounted.div.textContent).toContain(
        'Broadcast is not available for Ethereum yet',
      );
      expect(mounted.div.textContent).toContain('What is the hex below?');
      expect(mounted.div.textContent).toContain('0xdeadbeef');
      // Lane G4: the unsupported-state explorer link is a 44px tap
      // target at mobile widths.
      const guidedLink = [...mounted.div.querySelectorAll('a')].find(
        (a) =>
          a.textContent === 'Check this transaction on the explorer',
      );
      expect(guidedLink?.classList.contains('min-h-11')).toBe(true);
      // No retry button: there is nothing to send with.
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Try sending again',
        ),
      ).toBeUndefined();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it('passes the review-time intent to the signer (A-7)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      // The stub adapter's broadcast throws 'disabled', so the
      // single-tap send ends at the failed-send result — after signing.
      await waitForText(mounted.div, 'Send failed — not sent');
      const calls = vi.mocked(signEvmOffline).mock.calls as unknown[][];
      expect(calls).toHaveLength(1);
      const options = calls[0]?.[7] as { intent?: unknown } | undefined;
      expect(options?.intent).toMatchObject({
        kind: 'transaction',
        chain: 'eth',
        to: RECIPIENT,
        amountBaseUnits: '500000000000000000',
        sequence: '',
      });
    } finally {
      await mounted.cleanup();
    }
  });

  it('re-reviewing after going back rebinds the intent to the new recipient (A-7)', async () => {
    const NEW_RECIPIENT = '0x0000000000000000000000000000000000000001';
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Back');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, NEW_RECIPIENT);
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      await click(mounted.div, 'Send');
      // The stub adapter's broadcast throws 'disabled', so the
      // single-tap send ends at the failed-send result — after signing.
      await waitForText(mounted.div, 'Send failed — not sent');
      const calls = vi.mocked(signEvmOffline).mock.calls as unknown[][];
      expect(calls).toHaveLength(1);
      const options = calls[0]?.[7] as { intent?: unknown } | undefined;
      expect(options?.intent).toMatchObject({
        kind: 'transaction',
        chain: 'eth',
        to: NEW_RECIPIENT,
        amountBaseUnits: '500000000000000000',
        sequence: '',
      });
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('bsc'))('walks the BSC flow to a sent result in one tap', async () => {
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://bsc.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet({
      vaultAddresses: { btc: [], eth: [FROM], trx: [], ton: [], bsc: [FROM] },
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
        bsc: { status: 'available', value: '1000000000000000000' },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'BNB Smart Chain');
      await clickContaining(mounted.div, 'BNB Smart Chain · BNB');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '0.5');
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      expect(mounted.div.textContent).toContain('Review your send');
      expect(mounted.div.textContent).toContain('BNB Smart Chain · BNB');
      expect(mounted.div.textContent).toContain('0.5 BNB');
      expect(mounted.div.textContent).toContain('0.00042 BNB');
      expect(mounted.div.textContent).toContain('0.50042 BNB');
      expect(mounted.div.textContent).not.toContain("isn't available yet");
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      expect(mounted.div.textContent).not.toContain('Signed — ready to send');
      expect(mounted.div.textContent).toContain('0xmainnethash');
      // The Transaction row shows the broadcast hash once submitted.
      expect(mounted.div.textContent).toContain('0xdeadbeef');
      expect(mounted.div.textContent).toContain('Signed transaction (hex)');
      expect(broadcast).toHaveBeenCalledTimes(1);
      // Lane P2-B (M4): the toast starts at the Send tap and moves to
      // submitted with the hash and link.
      expect(beginTxLifecycleToast).toHaveBeenCalledTimes(1);
      const handle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(handle!.submitted).toHaveBeenCalledWith({
        chain: 'bsc',
        txHash: '0xmainnethash',
        explorerUrl: 'https://bsc.blockscout.com/tx/0xmainnethash',
        devnet: false,
      });
      expect(handle!.failed).not.toHaveBeenCalled();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('cosmos'))('a still-unsupported chain (Cosmos) shows the honest unavailable state', async () => {
    // Lane 80-APP (2026-11-24): Polygon no longer qualifies — it is a
    // 60'-path EVM chain and now signs offline via the generalised EVM
    // signer. Cosmos is derive-only (no adapter, not in SIGNING_CHAINS),
    // so it is the honest still-unsupported example. The message lives
    // on the token step, so no recipient/amount is needed. The address
    // is the BIP-39 test-vector index-0 address (abandon x11 + about).
    setWallet({
      vaultAddresses: { btc: [], eth: [FROM], trx: [], ton: [], cosmos: ['cosmos19rl4cm2hmr8afy4kldpxz3fka4jguq0auqdal4'] },
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
        cosmos: { status: 'unavailable', reason: 'no-adapter' },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Cosmos Hub');
      expect(mounted.div.textContent).toContain(
        "Sending on Cosmos Hub isn't available yet",
      );
      expect(mounted.div.textContent).toContain(
        'BTC, TRX, TON, SOL and EVM chains only',
      );
      expect(mounted.div.textContent).toContain(
        'BTC, TRX, TON, SOL and EVM chains only',
      );
      expect(mounted.div.textContent).not.toContain('Review your send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('a failed devnet broadcast says so in the heading, not that it was broadcast (gap 24)', async () => {
    // Devnet mode on: the mocked adapter's broadcast throws 'disabled',
    // so broadcastSignedDevnet fails and the result screen must not
    // claim the transaction "was broadcast to the test network".
    setWallet({ devnetEnabled: true });
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Send signed — broadcast failed');
      expect(mounted.div.textContent).toContain(
        'Send signed — broadcast failed',
      );
      expect(mounted.div.textContent).not.toContain(
        'Send broadcast to the test network',
      );
      expect(mounted.div.textContent).toContain(
        'The broadcast to the Ethereum Sepolia test network failed — it was not broadcast.',
      );
      expect(mounted.div.textContent).not.toContain(
        'was signed offline with your vault key and broadcast to the',
      );
      // Audit W-05: a broadcast the node refused has no transaction —
      // the result says so instead of showing the signed payload's
      // local hash (0xhash1234) as if it were one.
      expect(mounted.div.textContent).not.toContain('0xhash1234');
      expect(mounted.div.textContent).toContain(
        'Not sent — no transaction exists on the network.',
      );
      // Lane P2-B (M4): the toast started at signing and moved to
      // failed when the broadcast failed — never to submitted.
      expect(beginTxLifecycleToast).toHaveBeenCalledTimes(1);
      const failedHandle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(failedHandle!.failed).toHaveBeenCalledTimes(1);
      expect(failedHandle!.submitted).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('a clear mainnet broadcast refusal shows no transaction hash (audit W-05)', async () => {
    // The audit's OP Mainnet case: the node refused the signed
    // transaction ("insufficient funds for gas * price + value") and
    // the UI still showed its hash as if it were a transaction. A
    // clear refusal has no transaction: the result says so, the
    // signed hash (0xhash1234) appears nowhere, and the retry is
    // offered — a clear refusal re-runs the whole send with live fees.
    const broadcast = vi.fn(async (): Promise<never> => {
      throw new Error('insufficient funds for gas * price + value');
    });
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Send failed — not sent');
      expect(mounted.div.textContent).toContain(
        'The network refused the transaction, so nothing was sent.',
      );
      expect(mounted.div.textContent).toContain(
        'Not sent — no transaction exists on the network.',
      );
      expect(mounted.div.textContent).not.toContain('0xhash1234');
      expect(mounted.div.textContent).toContain('Try sending again');
      expect(beginTxLifecycleToast).toHaveBeenCalledTimes(1);
      const handle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(handle!.failed).toHaveBeenCalledTimes(1);
      expect(handle!.submitted).not.toHaveBeenCalled();
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it('warns on a first-time recipient on the details step and again on Review (audit W-12)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      await waitForText(
        mounted.div,
        'New address — this recipient is not in your address book or history.',
      );
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '0.5');
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      expect(mounted.div.textContent).toContain('Check the recipient');
      expect(mounted.div.textContent).toContain(
        'This address is new — it is not in your address book or history. Check it carefully before sending.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('in devnet mode a successful broadcast moves the lifecycle toast to submitted (M4)', async () => {
    // The devnet adapter's broadcast resolves, so broadcastSignedDevnet
    // reports submitted — the toast must follow the transaction from
    // "Waiting for wallet…" to submitted with the hash and link.
    const devnetEthAdapter = {
      ...ethAdapter,
      networkId: 'eip155:11155111',
      broadcast: async () => ({
        txHash: '0xdevnethash',
        explorerUrl: 'https://sepolia.etherscan.io/tx/0xdevnethash',
      }),
    };
    vi.mocked(getDevnetAdapter).mockReturnValue(
      devnetEthAdapter as unknown as ChainAdapter,
    );
    setWallet({ devnetEnabled: true });
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Send broadcast to the test network');
      expect(mounted.div.textContent).toContain(
        'Send broadcast to the test network',
      );
      expect(mounted.div.textContent).toContain('0xdevnethash');
      expect(beginTxLifecycleToast).toHaveBeenCalledTimes(1);
      const submittedHandle =
        vi.mocked(beginTxLifecycleToast).mock.results[0]?.value;
      expect(submittedHandle!.submitted).toHaveBeenCalledWith({
        chain: 'eth',
        txHash: '0xdevnethash',
        explorerUrl: 'https://sepolia.etherscan.io/tx/0xdevnethash',
        devnet: true,
      });
      expect(submittedHandle!.failed).not.toHaveBeenCalled();
    } finally {
      vi.mocked(getDevnetAdapter).mockReset();
      await mounted.cleanup();
    }
  });

  it('in devnet mode the chain picker offers only the four devnet chains', async () => {
    // The crash: in devnet mode the picker offered all 22 chains, and
    // picking a non-devnet chain (BSC) crashed the details step
    // (devnetChainConfig throws for it). The picker now offers only
    // the four devnet broadcast chains (E1): devnet serves 56 test
    // networks for balances and receive, but sending works on BTC,
    // ETH (Sepolia), TRON (Nile) and TON testnet only.
    setWallet({
      devnetEnabled: true,
      vaultAddresses: {
        btc: [FROM],
        eth: [FROM],
        trx: [FROM],
        ton: [FROM],
        bsc: [FROM],
        sol: [FROM],
      },
    });
    const mounted = await mountScreen();
    try {
      // Redesign Lane 3: the picker is a search listbox now — open it
      // and read its options instead of the old chip row.
      await openChainPicker(mounted.div);
      // P1 (Lane S1): the list is family-grouped now — EVM first, then
      // Bitcoin, TRON, TON.
      // Phase 11, Lane F: the picker offers the template's share of
      // the four devnet chains, in that display order — all four
      // in-repo, only Ethereum under minimal.
      const expectedDevnet = (['eth', 'btc', 'trx', 'ton'] as const)
        .filter((chain) => templateAllowsChain(chain))
        .map(
          (chain) =>
            ({ eth: 'Ethereum', btc: 'Bitcoin', trx: 'TRON', ton: 'TON' })[chain],
        );
      expect(chainOptionNames(mounted.div)).toEqual(expectedDevnet);
    } finally {
      await mounted.cleanup();
    }
  });

  it('in devnet mode a non-devnet starting chain falls back to a devnet chain', async () => {
    // selectedChain can be a non-devnet chain (the wallet remembers the
    // last chain). Before the fix the chain-step banner called
    // devnetChainConfig on it at mount and the screen unmounted.
    setWallet({
      devnetEnabled: true,
      selectedChain: 'bsc',
      vaultAddresses: {
        btc: [FROM],
        eth: [FROM],
        trx: [],
        ton: [],
        bsc: [FROM],
      },
    });
    const mounted = await mountScreen();
    try {
      // Phase 11, Lane F: the fallback is the first devnet chain the
      // template offers — Bitcoin in-repo, Ethereum under minimal.
      const fallbackName = templateAllowsChain('btc')
        ? 'Bitcoin testnet4'
        : 'Ethereum Sepolia';
      expect(mounted.div.textContent).toContain(
        `Devnet test mode. This send broadcasts to the ${fallbackName} test network only.`,
      );
      expect(mounted.div.textContent).not.toContain('BNB Smart Chain');
    } finally {
      await mounted.cleanup();
    }
  });

  it('a devnet-mode send link for a non-broadcast chain shows an honest message, not a crash', async () => {
    // A shared send link can force a chain whose testnet cannot
    // broadcast in devnet mode (applyPrefill sets the chain and
    // jumps to the details step). BNB Smart Chain has a devnet
    // testnet for balances and receive, but sends broadcast on the
    // four E1 chains only — the banner must say so instead of
    // promising a broadcast to the BSC testnet, and instead of
    // throwing and unmounting the screen.
    setWallet({
      devnetEnabled: true,
      vaultAddresses: {
        btc: [FROM],
        eth: [FROM],
        trx: [],
        ton: [],
        bsc: [FROM],
      },
    });
    const mounted = await mountScreen([
      `/send?chain=bsc&to=${RECIPIENT}`,
    ]);
    try {
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect(amount).not.toBeNull();
      // Redesign Lane 3: the full banner shows on the chain step only;
      // the details step keeps the compact one-line devnet note.
      expect(mounted.div.textContent).toContain(
        'Devnet test mode — sending works on BTC, ETH (Sepolia), TRON (Nile) and TON testnet only.',
      );
      expect(mounted.div.textContent).toContain(
        'Step 3 of 6: Address & amount',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('refuses to send while the vault is locked', async () => {
    setWallet({ vaultState: 'locked' });
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Your vault is locked. Unlock it on the lock screen to sign.');
      expect(mounted.div.textContent).toContain('Your vault is locked. Unlock it on the lock screen to sign.');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects an invalid recipient', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, 'not-an-address');
      });
      // Recipient and amount share one step now: the amount input is
      // already there, but Review must not advance with a bad recipient.
      expect(
        mounted.div.querySelector('#send-amount'),
      ).not.toBeNull();
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Invalid Ethereum address.');
      expect(mounted.div.textContent).toContain('Invalid Ethereum address.');
      expect(mounted.div.textContent).not.toContain('Review your send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('validates the recipient on blur, before Review is pressed', async () => {
    // Redesign Lane 3: the recipient is checked when the field loses
    // focus (ui-ux-pro-max inline validation) — the user learns the
    // address is bad where they typed it, not only after Review.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, 'not-an-address');
      });
      // jsdom only fires blur on a focused element: focus first, then
      // blur, or the blur handler never runs at all.
      await act(async () => {
        recipient.focus();
      });
      await act(async () => {
        recipient.blur();
      });
      await waitForText(mounted.div, 'Invalid Ethereum address.');
      expect(mounted.div.textContent).toContain('Invalid Ethereum address.');
      expect(mounted.div.textContent).not.toContain('Review your send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a focused error summary when Review fails', async () => {    // Redesign Lane 3: the old preview error rendered below the
    // action row, where a failed Review looked like nothing had
    // happened. The summary sits at the top of the step, lists each
    // failure with a link to its field, and takes focus.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, 'not-an-address');
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Check before you review');
      const summary = mounted.div.querySelector(
        'div[role="alert"]',
      ) as HTMLDivElement | null;
      expect(summary).not.toBeNull();
      expect(summary?.textContent).toContain('Invalid Ethereum address.');
      // Lane G4: the summary's focus-jump link is a 44px tap target
      // at mobile widths (the one-line amount link measured 20px
      // before the min-h-11 fix).
      expect(summary?.querySelector('a')?.classList.contains('min-h-11')).toBe(
        true,
      );
      expect(document.activeElement).toBe(summary);
      expect(mounted.div.textContent).not.toContain('Review your send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers a Retry next to a failed balance, and none for no-adapter', async () => {
    // P0-6: a failed balance sat there as "Balance unavailable" with
    // no way back. The Retry refetches the balance; a chain with no
    // adapter gets none, since a refetch cannot succeed there.
    const refreshBalances = vi.fn(() => Promise.resolve());
    setWallet({
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'error', reason: 'down' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
      },
      refreshBalances,
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      expect(mounted.div.textContent).toContain('Balance unavailable');
      const retry = findButton(mounted.div, 'Retry');
      await act(async () => {
        retry.click();
      });
      expect(refreshBalances).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a failed balance with no Retry when the chain has no adapter', async () => {
    setWallet({
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'unavailable', reason: 'no-adapter' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      expect(mounted.div.textContent).toContain('Balance unavailable');
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Retry',
        ),
      ).toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  });

  it('flags a zero amount inline, before Review is pressed (Deep Audit 2, B-F14)', async () => {
    // The zero amount used to show no inline error at all — the
    // failure only surfaced as the "Check before you review" summary
    // after tapping Continue. It gets the same immediate inline
    // treatment as the over-balance case now.
    setWallet();
    const mounted = await mountScreen();
    try {
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '0');
      });
      await waitForText(mounted.div, 'Enter an amount greater than 0.');
      expect(mounted.div.textContent).toContain('Enter an amount greater than 0.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('flags an over-balance amount inline, before Review is pressed', async () => {
    // Redesign Lane 3: the typed amount is checked against the loaded
    // balance as soon as it parses (Bitget transfer-form pattern) —
    // the wallet holds 1 ETH, so 2 ETH is too much, and Review must
    // not need a preview call to say so.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '2');
      });
      await waitForText(mounted.div, 'Amount exceeds available balance.');
      expect(mounted.div.textContent).toContain('Amount exceeds available balance.');
      // Lane G: Review is disabled with a reason while the amount is
      // known-invalid — it no longer looks tappable and goes nowhere.
      const review = [...mounted.div.querySelectorAll('button')].find(
        (b) => b.textContent === 'Review',
      ) as HTMLButtonElement | undefined;
      expect(review?.disabled).toBe(true);
      expect(mounted.div.textContent).toContain(
        'Fix the highlighted field above to review this send.',
      );
      expect(mounted.div.textContent).not.toContain('Review your send');
    } finally {
      await mounted.cleanup();
    }
  });

  // W-03 (receive discovery): when the chain has discovered receive
  // addresses, the details step offers a From-address picker, and
  // choosing an older address shows it as the sender.
  it('offers a From-address picker when discovered receive addresses exist', async () => {
    const DISCOVERED = '0xAb5801a7D398351b8bE11C439e05C5B3259aeC9B';
    setWallet({
      discoveredReceiveAddresses: { eth: [{ index: 2, address: DISCOVERED }] },
      receiveIndexForAddress: (_chain: string, address: string) =>
        address === DISCOVERED ? 2 : 0,
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const picker = mounted.div.querySelector(
        '#send-from-address',
      ) as HTMLSelectElement | null;
      expect(picker).not.toBeNull();
      // Lane 4B (mobile shell): the picker is a 44px touch target.
      expect(picker?.className).toContain('min-h-11');
      const options = [...(picker?.querySelectorAll('option') ?? [])].map(
        (option) => option.textContent ?? '',
      );
      expect(options).toHaveLength(2);
      expect(options[0]).toContain('Receiving address 1 (main)');
      expect(options[1]).toContain('Receiving address 3');
      // Choosing the older address makes it the sender shown below.
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLSelectElement.prototype,
          'value',
        )?.set;
        setter?.call(picker, '2');
        picker?.dispatchEvent(new Event('change', { bubbles: true }));
      });
      expect(mounted.div.textContent).toContain(DISCOVERED);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no From-address picker when only the main address exists', async () => {
    setWallet({ discoveredReceiveAddresses: { eth: [] } });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      expect(mounted.div.querySelector('#send-from-address')).toBeNull();
      expect(mounted.div.textContent).toContain(FROM);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the fiat equivalent under the amount, and on review', async () => {
    // Redesign Lane 3: the mocked ETH quote is $2,000, so 0.5 ETH is
    // ≈ $1,000.00 on the details step — and the same figure under the
    // amount hero on review.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '0.5');
      });
      await waitForText(mounted.div, '≈ $1,000.00');
      expect(mounted.div.textContent).toContain('≈ $1,000.00');
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      expect(mounted.div.textContent).toContain('≈ $1,000.00');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('btc'))('a chain without a wallet stays on the chain step with the reason', async () => {
    // Redesign Lane 3: the picker offers every chain, but a chain
    // with no wallet here cannot be picked — the step says why and
    // stays put instead of advancing into a token step with nothing
    // to send from.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Bitcoin');
      expect(mounted.div.textContent).toContain(
        'No Bitcoin wallet here yet. Create or import one first.',
      );
      expect(mounted.div.textContent).toContain('Step 1 of 6: Chain');
      expect(mounted.div.querySelector('#send-recipient')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers Paste beside the recipient, and says so when the clipboard is unavailable', async () => {
    // Redesign Lane 3: Paste is a visible control now, not a hidden
    // long-press menu. jsdom has no clipboard, so the denial path —
    // an honest note, not a silent failure — is what this asserts.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      await click(mounted.div, 'Paste');
      await waitForText(
        mounted.div,
        'Clipboard paste is not available in this browser',
      );
      expect(mounted.div.textContent).toContain(
        'Clipboard paste is not available in this browser',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a camera error when the scanner cannot start', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      await clickLabel(mounted.div, 'Scan QR code');
      await waitForText(
        mounted.div,
        'Camera is not available in this browser.',
      );
      expect(mounted.div.textContent).toContain(
        'Camera is not available in this browser.',
      );
      // The panel stays open so the image upload stays available.
      expect(
        mounted.div.querySelector('input[type="file"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('toggles the scanner from the scan icon button', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      const button = mounted.div.querySelector(
        'button[aria-label="Scan QR code"]',
      ) as HTMLButtonElement | null;
      expect(button).not.toBeNull();
      expect(button?.getAttribute('aria-expanded')).toBe('false');
      await clickLabel(mounted.div, 'Scan QR code');
      await waitForText(
        mounted.div,
        'Camera is not available in this browser.',
      );
      expect(button?.getAttribute('aria-expanded')).toBe('true');
      await clickLabel(mounted.div, 'Scan QR code');
      expect(mounted.div.textContent).not.toContain(
        'Camera is not available in this browser.',
      );
      expect(button?.getAttribute('aria-expanded')).toBe('false');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows all eighty-seven chains on step 1, and the selected chain’s tokens on step 2', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Step 1 is chains only (Round 2, item 8). Redesign Lane 3: the
      // 87 chains live in the search picker's listbox now, not a chip
      // wall — open it and all 87 are there, with no token list yet.
      await openChainPicker(mounted.div);
      const names = chainOptionNames(mounted.div);
      // Phase 11, Lane F: the picker offers the template's share of
      // the registry — all 87 in-repo, only Ethereum under minimal.
      expect(names).toHaveLength(templateExpectedChains(SUPPORTED_CHAINS).length);
      for (const [name, chain] of [
        ['Bitcoin', 'btc'],
        ['Ethereum', 'eth'],
        ['TRON', 'trx'],
        ['TON', 'ton'],
        ['Solana', 'sol'],
        ['BNB Smart Chain', 'bsc'],
        ['Polygon', 'matic'],
        ['Arbitrum One', 'arb'],
        ['OP Mainnet', 'op'],
        ['Base', 'base'],
        ['Avalanche C-Chain', 'avax'],
        ['Litecoin', 'ltc'],
        ['Dogecoin', 'doge'],
        ['ZKsync Era', 'zksync'],
        ['Cronos', 'cronos'],
        ['Cosmos Hub', 'cosmos'],
        ['Stellar', 'stellar'],
        ['Ronin', 'ronin'],
        ['Filecoin', 'filecoin'],
      ] as [string, ChainId][]) {
        if (templateAllowsChain(chain)) {
          expect(names).toContain(name);
        }
      }
      expect(mounted.div.textContent).not.toContain('USD Coin');
      // Picking a chain advances to the token step: the full token list
      // for the selected chain, with no Verified mark — and each row
      // shows its balance (the native row holds the 1 ETH stub
      // balance). The short contract fragment no longer sits on the
      // rows (Redesign Lane 3); the full contract is on review.
      await pickChain(mounted.div, 'Ethereum');
      expect(mounted.div.textContent).toContain('USD Coin');
      expect(mounted.div.textContent).toContain('Tether USD');
      expect(mounted.div.textContent).toContain('ChainLink Token');
      expect(mounted.div.textContent).not.toContain('Verified');
      expect(mounted.div.textContent).not.toContain('Unverified');
      expect(mounted.div.textContent).not.toContain('0xA0b8…eB48');
      const nativeRow = [...mounted.div.querySelectorAll('li')].find((li) =>
        li.textContent?.includes('Ethereum · ETH'),
      );
      expect(nativeRow?.textContent).toContain('1 ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no Verified mark on an unlisted token in the picker or in the summary', async () => {
    // Lane 1 (follow-up): a user-added token with no CoinGecko
    // listing carries no Verified mark on its picker row — and
    // none in the footer summary once it is selected.
    setWallet({
      customTokens: [
        {
          chain: 'eth',
          contract: '0x00000000000000000000000000000000000000A1',
          name: 'Unlisted Token',
          symbol: 'UNL',
          decimals: 18,
          coingeckoId: null,
          addedAtMs: 1,
        },
      ],
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      const row = [...mounted.div.querySelectorAll('li')].find((li) =>
        li.textContent?.includes('Unlisted Token'),
      );
      expect(row?.textContent).not.toContain('Unverified');
      // 1B-F02: no 'Verified' badge (see add-token.test.tsx).
      expect(row?.textContent).not.toContain('Verified');
      await clickContaining(mounted.div, 'Unlisted Token');
      expect(mounted.div.textContent).toContain('Unlisted Token · UNL');
      expect(mounted.div.textContent).not.toContain('Unverified');
      expect(mounted.div.textContent).not.toContain('Verified');
    } finally {
      await mounted.cleanup();
    }
  });

  it('prefills chain, recipient and amount from a Bawa send link', async () => {
    setWallet();
    const mounted = await mountScreen([
      `/send?chain=eth&to=${RECIPIENT}&amount=0.5`,
    ]);
    try {
      // The link moves the flow to the amount step with both prefilled.
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect((amount as HTMLInputElement).value).toBe('0.5');
      // Redesign Lane 3: the details step no longer mirrors the
      // recipient in a "To" row — the address lives in the input, so
      // assert its value, not the page text.
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      expect(recipient.value).toBe(RECIPIENT);
    } finally {
      await mounted.cleanup();
    }
  });

  it('prefills a token payment from a Bawa send link', async () => {
    setWallet();
    const mounted = await mountScreen([
      '/send?chain=eth&to=' +
        RECIPIENT +
        '&amount=25&token=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    ]);
    try {
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect((amount as HTMLInputElement).value).toBe('25');
      expect(mounted.div.textContent).toContain('Amount (USDC)');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      expect(recipient.value).toBe(RECIPIENT);
    } finally {
      await mounted.cleanup();
    }
  });

  it('walks an ETH USDC token send to a sent result in one tap (Lane 2)', async () => {
    // Lane 2: the token send no longer shows the honest unavailable
    // state — it previews and signs offline. The stub adapter quotes
    // 420000000000000 wei (20 gwei x 21000), so the token fee is
    // 20 gwei x 100000 = 0.002 ETH.
    const broadcast = vi.fn(async () => ({
      txHash: '0xmainnethash',
      explorerUrl: 'https://eth.blockscout.com/tx/0xmainnethash',
    }));
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet({
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'available',
          value: '100000000',
        },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      const usdcButton = [...mounted.div.querySelectorAll('button')].find((button) =>
        button.textContent?.includes('USD Coin'),
      );
      expect(usdcButton).not.toBeUndefined();
      await act(async () => {
        usdcButton?.click();
      });
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect(mounted.div.textContent).toContain('Amount (USDC)');
      await act(async () => {
        setInputValue(amount, '25');
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      expect(mounted.div.textContent).toContain('Review your send');
      expect(mounted.div.textContent).toContain('25 USDC');
      expect(mounted.div.textContent).toContain('0.002 ETH');
      expect(mounted.div.textContent).toContain('25 USDC + 0.002 ETH');
      expect(mounted.div.textContent).toContain(
        '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      );
      expect(mounted.div.textContent).not.toContain("isn't available yet");
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Sent — track it on the explorer.');
      expect(mounted.div.textContent).not.toContain('Signed — ready to send');
      expect(mounted.div.textContent).toContain('0xmainnethash');
      // The Transaction row shows the broadcast hash once submitted.
      expect(mounted.div.textContent).toContain('0xdeadbeef');
      expect(mounted.div.textContent).toContain('Signed transaction (hex)');
      expect(broadcast).toHaveBeenCalledTimes(1);
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('a Polygon token send reaches review (Lane 2)', async () => {
    // Lane 2: a token transfer only needs the generalised EVM signer.
    // Lane 80-APP (2026-11-24): native Polygon signs offline too now
    // (60'-path EVM chain); the Cosmos test above keeps the native
    // refusal for a chain with no signer.
    setWallet({
      vaultAddresses: { btc: [], eth: [FROM], trx: [], ton: [], matic: [FROM] },
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'available', value: '1000000000000000000' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
        matic: { status: 'available', value: '1000000000000000000' },
      },
      tokenBalances: {
        'matic:0x3c499c542cef5e3811e1192ce70d8cc03d5c3359': {
          status: 'available',
          value: '100000000',
        },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Polygon');
      const usdcButton = [...mounted.div.querySelectorAll('button')].find((button) =>
        button.textContent?.includes('USD Coin'),
      );
      expect(usdcButton).not.toBeUndefined();
      await act(async () => {
        usdcButton?.click();
      });
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '25');
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      expect(mounted.div.textContent).toContain('Review your send');
      expect(mounted.div.textContent).toContain('25 USDC');
      expect(mounted.div.textContent).not.toContain("isn't available yet");
    } finally {
      await mounted.cleanup();
    }
  });

  it('a rate-limited fee estimate shows the human sentence, never the raw HTTP 429', async () => {
    // Lane D: a TRON getchainparameters 429 surfaced as a bare "HTTP 429"
    // on the send details step. The codebase rule (wallet-context) is
    // that no screen renders a raw reason; the fee line must use the
    // human sentence instead.
    setWallet();
    const failingAdapter = {
      ...ethAdapter,
      estimateFee: async () => ({ status: 'error', reason: 'HTTP 429' }),
    };
    // Persistent, not once: the mount itself calls the adapter for
    // the details step, so a one-shot override would be spent before
    // the fee estimate this test waits for. (P1 Lane S1.)
    vi.mocked(getAdapterForMode).mockReturnValue(
      failingAdapter as unknown as ChainAdapter,
    );
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      await waitForText(
        mounted.div,
        'Fee estimate unavailable: The network is busy or unreachable. Please try again in a moment.',
      );
      expect(mounted.div.textContent).toContain(
        'Fee estimate unavailable: The network is busy or unreachable. Please try again in a moment.',
      );
      expect(mounted.div.textContent).not.toContain('HTTP 429');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the formatted fee with its fiat value on the ETH details step', async () => {
    // Lane 6: the fee line shows the real quote (420000000000000 wei
    // = 0.00042 ETH) with the live-feed fiat value (ETH $2,000, so
    // ≈ $0.84), plus the note and the About-this-fee disclosure.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      await waitForText(mounted.div, 'Estimated fee: 0.00042 ETH');
      expect(mounted.div.textContent).toContain('Estimated fee: 0.00042 ETH');
      expect(mounted.div.textContent).toContain('(≈ $0.84)');
      expect(mounted.div.textContent).toContain('stub fee');
      expect(mounted.div.textContent).toContain('About this fee');
      expect(mounted.div.textContent).toContain('it may change before signing');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a sat/vB fee as a rate, never as an amount', async () => {
    // Lane 6: a BTC-style adapter quotes a RATE (12 sat/vB). The old
    // screen would have formatted a rate as an amount on non-ETH
    // chains; the fee line must show the rate with its note instead.
    setWallet();
    const rateAdapter = {
      ...ethAdapter,
      estimateFee: async () => ({
        status: 'ok',
        data: {
          chain: 'eth',
          networkId: 'eip155:1',
          feeBaseUnits: '12',
          unit: 'sat/vB',
          note: 'stub rate',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
    };
    // Persistent, not once — same reason as the 429 test above.
    vi.mocked(getAdapterForMode).mockReturnValue(
      rateAdapter as unknown as ChainAdapter,
    );
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      await waitForText(mounted.div, 'Network fee rate: 12 sat/vB');
      expect(mounted.div.textContent).toContain('Network fee rate: 12 sat/vB');
      expect(mounted.div.textContent).toContain('stub rate');
      expect(mounted.div.textContent).not.toContain('Estimated fee:');
    } finally {
      await mounted.cleanup();
    }
  });

  it('opens straight on the amount form — no chain or token step first', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // P1 (Lane S1): Send opens on the amount form with the last-used
      // chain pre-selected; the chain and token steps sit behind
      // Change, not in front of the form.
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.querySelector('#send-recipient')).not.toBeNull();
      expect(mounted.div.querySelector('#send-amount')).not.toBeNull();
      expect(mounted.div.textContent).not.toContain('USD Coin');
      // The chain step is two Change taps back, and the picker still
      // offers every chain there.
      await click(mounted.div, 'Change token');
      await click(mounted.div, 'Change network');
      expect(mounted.div.querySelector('#send-chain-heading')).not.toBeNull();
      await openChainPicker(mounted.div);
      // Phase 11, Lane F: the picker offers the template's chains —
      // Bitcoin in-repo, Ethereum only under minimal.
      if (templateAllowsChain('btc')) {
        expect(chainOptionNames(mounted.div)).toContain('Bitcoin');
      } else {
        expect(chainOptionNames(mounted.div)).toEqual(['Ethereum']);
      }
      expect(mounted.div.textContent).not.toContain('USD Coin');
    } finally {
      await mounted.cleanup();
    }
  });

  it('pre-selects the last-used chain on entry', async () => {
    // P1 (Lane S1): the last chain picked anywhere is the chain Send
    // opens on — here the mock wallet holds ETH only, and the last-used
    // pick was Ethereum, so the amount form opens on Ethereum.
    window.localStorage.setItem(LAST_USED_CHAIN_KEY, JSON.stringify('eth'));
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.textContent).toContain('Ethereum · ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('pre-selects the asset from the asset-detail shortcut (?chain=&token=)', async () => {
    // Lane P2-C (F7/F8): the asset-detail Send link lands on the
    // amount form with the asset pre-selected — one tap to the form,
    // not three taps back to the chain step with the native coin.
    setWallet({
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'available',
          value: '100000000',
        },
      },
    });
    const mounted = await mountScreen(['/send?chain=eth&token=usdc']);
    try {
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.querySelector('#send-recipient')).not.toBeNull();
      expect(mounted.div.querySelector('#send-amount')).not.toBeNull();
      expect(mounted.div.textContent).toContain('USD Coin · USDC');
      expect(mounted.div.textContent).toContain('Amount (USDC)');
      // Lane P2-C (M6): the From address on the amount form pairs
      // with its identicon.
      expect(
        mounted.div.querySelectorAll('svg[data-testid="address-identicon"]'),
      ).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('pre-selects the asset by contract, and falls back to native on an unknown slug', async () => {
    // The shortcut accepts the contract as well as the slug — and an
    // unknown slug never errors: the chain still pre-selects and the
    // native coin is the fallback.
    setWallet({
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'available',
          value: '100000000',
        },
      },
    });
    const byContract = await mountScreen([
      '/send?chain=eth&token=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    ]);
    try {
      expect(byContract.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(byContract.div.textContent).toContain('USD Coin · USDC');
    } finally {
      await byContract.cleanup();
    }
    setWallet();
    const unknown = await mountScreen(['/send?chain=eth&token=nope']);
    try {
      expect(unknown.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(unknown.div.textContent).toContain('Ethereum · ETH');
      expect(unknown.div.textContent).not.toContain('USD Coin');
    } finally {
      await unknown.cleanup();
    }
  });

  it('falls back to the wallet-context chain when the last-used chain has no wallet here', async () => {
    // The last-used pick was Bitcoin, but the mock wallet holds ETH
    // only — Send opens on Ethereum (the context selection) instead.
    window.localStorage.setItem(LAST_USED_CHAIN_KEY, JSON.stringify('btc'));
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.textContent).toContain('Ethereum · ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows recipient and amount together on step 3, with no separate amount step', async () => {
    // Round 2, item 8: chain → token → address + amount in one place.
    // P1 (Lane S1): Send opens on the merged details step already;
    // stepping back walks token then chain, and picking a token lands
    // back on the details step.
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.querySelector('#send-recipient')).not.toBeNull();
      expect(mounted.div.querySelector('#send-amount')).not.toBeNull();
      await click(mounted.div, 'Change token');
      expect(mounted.div.textContent).toContain('Step 2 of 6: Token');
      await click(mounted.div, 'Change network');
      expect(mounted.div.textContent).toContain('Step 1 of 6: Chain');
      await pickChain(mounted.div, 'Ethereum');
      expect(mounted.div.textContent).toContain('Step 2 of 6: Token');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.querySelector('#send-recipient')).not.toBeNull();
      expect(mounted.div.querySelector('#send-amount')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('lists non-zero assets above zero balances', async () => {
    // Item 20: DAI holds a balance, USDC does not — DAI must sort
    // above USDC even though the registry lists USDC first.
    setWallet({
      tokenBalances: {
        'eth:0x6b175474e89094c44da98b954eedeac495271d0f': {
          status: 'available',
          value: '1000000000000000000',
        },
      },
    });
    const mounted = await mountScreen();
    try {
      // The token step lists the chain's assets: pick the chain first.
      await pickChain(mounted.div, 'Ethereum');
      const list = mounted.div.querySelector(
        'section[aria-labelledby="send-token-heading"] ul',
      );
      expect(list).not.toBeNull();
      const rows = [...(list as HTMLUListElement).querySelectorAll('li')].map(
        (li) => li.textContent ?? '',
      );
      const dai = rows.findIndex((text) => text.includes('Dai Stablecoin'));
      const usdc = rows.findIndex((text) => text.includes('USD Coin'));
      expect(dai).toBeGreaterThanOrEqual(0);
      expect(usdc).toBeGreaterThanOrEqual(0);
      expect(dai).toBeLessThan(usdc);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows "0 USDC" for a zero-balance token once the token pass has settled, not "Balance unavailable" (Deep Audit 3, B-N3)', async () => {
    // The vault holds 0 of these on Ethereum: once a token pass has
    // settled, a token with no entry is a zero balance — the pass
    // produces a row for every token it attempts, so "no entry" after
    // settle means nothing to fetch, not a failure.
    setWallet({
      tokenBalances: {},
      tokenBalancesSettled: true,
      refreshTokenBalances: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      const list = mounted.div.querySelector(
        'section[aria-labelledby="send-token-heading"] ul',
      );
      expect(list).not.toBeNull();
      const rows = [...(list as HTMLUListElement).querySelectorAll('li')].map(
        (li) => li.textContent ?? '',
      );
      const usdc = rows.find((text) => text.includes('USD Coin'));
      expect(usdc).toContain('0 USDC');
      expect(usdc).not.toContain('Balance unavailable');
      const usdt = rows.find((text) => text.includes('Tether USD'));
      expect(usdt).toContain('0 USDT');
      expect(list?.textContent).not.toContain('Balance unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows "Loading balance…" for a token with no entry while the token pass has not settled (Deep Audit 3, B-N3)', async () => {
    // No entry and no settled pass means the fetch never started —
    // that is loading, never a settled-looking failure.
    setWallet({
      tokenBalances: {},
      refreshTokenBalances: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      const list = mounted.div.querySelector(
        'section[aria-labelledby="send-token-heading"] ul',
      );
      expect(list).not.toBeNull();
      const rows = [...(list as HTMLUListElement).querySelectorAll('li')].map(
        (li) => li.textContent ?? '',
      );
      const usdc = rows.find((text) => text.includes('USD Coin'));
      expect(usdc).toContain('Loading balance…');
      expect(usdc).not.toContain('Balance unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps "Balance unavailable" for a token whose balance genuinely failed (Deep Audit 3, B-N3)', async () => {
    // A row that failed to load (error/unavailable) must still say so
    // — only the never-fetched "no entry" case becomes a zero.
    setWallet({
      tokenBalances: {
        'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': {
          status: 'error',
          reason: 'rpc-down',
        },
      },
      tokenBalancesSettled: true,
      refreshTokenBalances: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      const list = mounted.div.querySelector(
        'section[aria-labelledby="send-token-heading"] ul',
      );
      expect(list).not.toBeNull();
      const rows = [...(list as HTMLUListElement).querySelectorAll('li')].map(
        (li) => li.textContent ?? '',
      );
      const usdc = rows.find((text) => text.includes('USD Coin'));
      expect(usdc).toContain('Balance unavailable');
      expect(usdc).not.toContain('0 USDC');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows "0 USDC" on the amount step for a settled token with no entry (Deep Audit 3, B-N3)', async () => {
    // The same no-entry rule applies to the selected token's balance
    // line (balanceText), not just the picker rows.
    setWallet({
      tokenBalances: {},
      tokenBalancesSettled: true,
      refreshTokenBalances: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      const usdcButton = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent?.includes('USD Coin'),
      );
      expect(usdcButton).not.toBeUndefined();
      await act(async () => {
        usdcButton?.click();
      });
      expect(mounted.div.textContent).toContain('Step 3 of 6: Address & amount');
      expect(mounted.div.textContent).toContain('0 USDC');
      expect(mounted.div.textContent).not.toContain('Balance unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the pending payment and keeps the link with no wallet yet', async () => {
    // Cold start, fresh profile (UI/UX round 2, deep-link fix): the
    // old screen said only "No wallet yet" and the link was lost.
    setWallet({
      vaultState: 'no-vault',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen([
      `/send?chain=eth&to=${RECIPIENT}&amount=0.5`,
    ]);
    try {
      expect(mounted.div.textContent).toContain('No wallet yet');
      expect(mounted.div.textContent).toContain(
        'This link asks to send 0.5 ETH',
      );
      expect(mounted.div.textContent).toContain(RECIPIENT);
      expect(
        mounted.div.querySelector('a[href="/create-wallet"]'),
      ).not.toBeNull();
      expect(
        mounted.div.querySelector('a[href="/import-wallet"]'),
      ).not.toBeNull();
      // The link survives in session storage for the create flow.
      expect(sessionStorage.getItem('bawa-pending-send-link')).toBe(
        `chain=eth&to=${RECIPIENT}&amount=0.5`,
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the unlock panel while locked, then prefills after unlock', async () => {
    // Cold start, vault locked at boot (UI/UX round 2, deep-link
    // fix): the old screen said "No wallet yet" even though the
    // header showed Account 01, and the link never retried.
    setWallet({
      vaultState: 'locked',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen([
      `/send?chain=eth&to=${RECIPIENT}&amount=0.5`,
    ]);
    try {
      expect(mounted.div.textContent).toContain(
        'This link asks to send 0.5 ETH',
      );
      expect(mounted.div.textContent).toContain('Your wallet is locked');
      expect(
        mounted.div.querySelector('a[href="/lock"]'),
      ).not.toBeNull();
      expect(mounted.div.querySelector('#send-amount')).toBeNull();
      // Unlocking (same mounted screen, new wallet snapshot) retries
      // the link instead of needing a remount.
      setWallet({ vaultState: 'unlocked' });
      await mounted.rerender();
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect((amount as HTMLInputElement).value).toBe('0.5');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      expect(recipient.value).toBe(RECIPIENT);
    } finally {
      await mounted.cleanup();
    }
  });

  it('asks which wallet to use with more than one account, then prefills from the chosen one', async () => {
    // (UI/UX round 2, deep-link fix): the old screen silently used
    // whichever account was selected; the link never asked.
    const selectVaultAccount = vi.fn(async () => undefined);
    const account2 = '0x1111111111111111111111111111111111111111';
    setWallet({
      vaultAccount: { account: 0, index: 0 },
      vaultAccounts: [0, 1],
      selectVaultAccount,
    });
    const mounted = await mountScreen([
      `/send?chain=eth&to=${RECIPIENT}&amount=0.5`,
    ]);
    try {
      await waitForText(mounted.div, 'Choose which wallet sends this payment');
      expect(mounted.div.textContent).toContain('Account 1');
      expect(mounted.div.textContent).toContain('Account 2');
      expect(mounted.div.textContent).toContain('Current wallet');
      expect(mounted.div.textContent).toContain(FROM);
      expect(mounted.div.querySelector('#send-amount')).toBeNull();
      await clickContaining(mounted.div, 'Account 2');
      expect(selectVaultAccount).toHaveBeenCalledWith(1);
      // The switch lands: the new account's addresses arrive and the
      // link prefills from the chosen wallet.
      setWallet({
        vaultAccount: { account: 1, index: 0 },
        vaultAccounts: [0, 1],
        selectVaultAccount,
        vaultAddresses: { btc: [], eth: [account2], trx: [], ton: [] },
      });
      await mounted.rerender();
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect((amount as HTMLInputElement).value).toBe('0.5');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      expect(recipient.value).toBe(RECIPIENT);
      expect(mounted.div.textContent).toContain(account2);
    } finally {
      await mounted.cleanup();
    }
  });

  it('does not show the chooser for a single account', async () => {
    setWallet({
      vaultAccount: { account: 0, index: 0 },
      vaultAccounts: [0],
      selectVaultAccount: vi.fn(async () => undefined),
    });
    const mounted = await mountScreen([
      `/send?chain=eth&to=${RECIPIENT}&amount=0.5`,
    ]);
    try {
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect((amount as HTMLInputElement).value).toBe('0.5');
      expect(mounted.div.textContent).not.toContain(
        'Choose which wallet sends this payment',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('resumes a stored link when the URL has none (back from create/import)', async () => {
    sessionStorage.setItem(
      'bawa-pending-send-link',
      `chain=eth&to=${RECIPIENT}&amount=0.5`,
    );
    setWallet();
    const mounted = await mountScreen(['/send']);
    try {
      const amount = await waitForInput(mounted.div, '#send-amount');
      expect((amount as HTMLInputElement).value).toBe('0.5');
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      expect(recipient.value).toBe(RECIPIENT);
      // Applied links clear the stored copy.
      expect(sessionStorage.getItem('bawa-pending-send-link')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('stacks the progress header above the step form in one column (S1)', async () => {
    // S1 (single-column stacked): the header + progress sit above the
    // current step in one column at every width - no sticky left rail,
    // no vertical centring.
    setWallet();
    const mounted = await mountScreen();
    try {
      const root = mounted.div.firstElementChild as Element | null;
      expect(root?.className).toContain('space-y-3');
      expect(root?.className).not.toContain('lg:grid');
      expect(root?.className).not.toContain('lg:grid-cols-5');
      expect(root?.className).not.toMatch(/(^|\s)grid-cols-5(\s|$)/);
      expect(root?.className).not.toContain('lg:min-h-[calc(100vh-7.5rem)]');
      expect(root?.className).not.toContain('lg:content-center');
      const progress = mounted.div.querySelector('[aria-label="Send progress"]');
      expect(progress).not.toBeNull();
      const rail = progress?.closest('div')?.parentElement;
      expect(rail?.querySelector('h1')).not.toBeNull();
      expect(rail?.className).not.toContain('lg:col-span-2');
      expect(rail?.className).not.toContain('lg:sticky');
      // P1 (Lane S1): Send opens on the amount form; step back to the
      // chain step for the heading check.
      await click(mounted.div, 'Change token');
      await click(mounted.div, 'Change network');
      const chainHeading = mounted.div.querySelector('#send-chain-heading');
      expect(chainHeading).not.toBeNull();
      expect(chainHeading?.closest('div')?.className).not.toContain('lg:col-span-3');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('send screen lookalike warning (survey Lane 2, Kenning)', () => {
  // A poisoned lookalike of the test wallet's own address FROM: the
  // same first 6 and last 4 characters, a different middle — the
  // classic poisoning pair (Kenning corpus case 1, 6 + 6, is the same
  // shape; here the suffix is 4, still above the 3 + 3 / 7 floor).
  const POISONED = '0x27ef5c' + 'a'.repeat(30) + '5979';

  async function enterRecipient(div: HTMLDivElement, value: string): Promise<void> {
    await pickChain(div, 'Ethereum');
    await clickContaining(div, 'Ethereum · ETH');
    const recipient = div.querySelector('#send-recipient') as HTMLInputElement;
    await act(async () => {
      setInputValue(recipient, value);
    });
  }

  it('flags a lookalike of your own address and blocks Review until it is dealt with', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await enterRecipient(mounted.div, POISONED);
      await waitForText(mounted.div, 'This is not your My wallet');
      expect(mounted.div.textContent).toContain('Matches 6 + 4 characters');
      // The full addresses are shown with the differing characters
      // marked, so the check is on the whole address.
      expect(mounted.div.textContent).toContain('You entered:');
      // Review does not advance while the warning is unacknowledged.
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '0.5');
      });
      await click(mounted.div, 'Review');
      expect(mounted.div.textContent).not.toContain('Review your send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('Use My wallet instead restores the known address and clears the warning', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await enterRecipient(mounted.div, POISONED);
      await waitForText(mounted.div, 'This is not your My wallet');
      await click(mounted.div, 'Use My wallet instead');
      const recipient = mounted.div.querySelector('#send-recipient') as HTMLInputElement;
      expect(recipient.value).toBe(FROM);
      expect(mounted.div.textContent).not.toContain('This is not your My wallet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('acknowledging the lookalike lets Review through and the warning shows again on Review', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await enterRecipient(mounted.div, POISONED);
      await waitForText(mounted.div, 'This is not your My wallet');
      await click(mounted.div, 'I checked — continue anyway');
      const amount = await waitForInput(mounted.div, '#send-amount');
      await act(async () => {
        setInputValue(amount, '0.5');
      });
      await click(mounted.div, 'Review');
      await waitForText(mounted.div, 'Review your send');
      expect(mounted.div.textContent).toContain('Check the recipient — lookalike address');
      expect(mounted.div.textContent).toContain('This is not your My wallet');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('send screen address-book picker (survey Lane 3, §75 still-open (6))', () => {
  // The browser-verified picker (Lane 3, 5/5 checks on the vault
  // profile) had no unit coverage: the picker is a plain <select>
  // fed by readAddressBook() at mount, filtered to the current chain.
  const ALICE = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
  const BOB = '0xAb5801a7D398351b8bE11C439e05C5B3259aeC9B';
  const CAROL_BSC = '0x55d398326f99059fF775485246999027B3197955';

  function seedAddressBook(
    entries: { id: string; label: string; address: string; chain: string }[],
  ): void {
    localStorage.setItem(
      ADDRESS_BOOK_KEY,
      JSON.stringify({ version: 1, entries }),
    );
  }

  function pickerOptions(div: HTMLDivElement): string[] {
    const select = div.querySelector('#send-address-book') as HTMLSelectElement | null;
    expect(select).not.toBeNull();
    return [...(select?.querySelectorAll('option') ?? [])].map(
      (option) => option.textContent ?? '',
    );
  }

  async function pickSavedAddress(div: HTMLDivElement, value: string): Promise<void> {
    const select = div.querySelector('#send-address-book') as HTMLSelectElement | null;
    expect(select).not.toBeNull();
    const setter = Object.getOwnPropertyDescriptor(
      window.HTMLSelectElement.prototype,
      'value',
    )?.set;
    expect(setter).toBeDefined();
    await act(async () => {
      setter?.call(select, value);
      select?.dispatchEvent(new Event('change', { bubbles: true }));
    });
  }

  it('lists the current chain’s saved addresses and fills the recipient on pick', async () => {
    seedAddressBook([
      { id: 'book-1', label: 'Alice', address: ALICE, chain: 'eth' },
      { id: 'book-2', label: 'Bob', address: BOB, chain: 'eth' },
      { id: 'book-3', label: 'Carol BSC', address: CAROL_BSC, chain: 'bsc' },
    ]);
    setWallet();
    const mounted = await mountScreen();
    try {
      const options = pickerOptions(mounted.div);
      // Lane G4: the saved-address picker is a 44px tap target at
      // mobile widths (it measured 40px before the min-h-11 fix).
      expect(
        mounted.div
          .querySelector('#send-address-book')
          ?.classList.contains('min-h-11'),
      ).toBe(true);
      expect(options[0]).toBe('Choose a saved address…');
      // shortAddress: first 8 + '…' + last 6.
      expect(options).toContain('Alice — 0x742d35…38f44e');
      expect(options).toContain('Bob — 0xAb5801…9aeC9B');
      // The BSC entry is not offered on the ETH send.
      expect(options.join('\n')).not.toContain('Carol BSC');
      await pickSavedAddress(mounted.div, ALICE);
      const recipient = mounted.div.querySelector('#send-recipient') as HTMLInputElement;
      expect(recipient.value).toBe(ALICE);
    } finally {
      await mounted.cleanup();
    }
  });

  it('hides the picker when the book has no entry for the current chain, but keeps the Manage link', async () => {
    seedAddressBook([
      { id: 'book-3', label: 'Carol BSC', address: CAROL_BSC, chain: 'bsc' },
    ]);
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#send-address-book')).toBeNull();
      expect(mounted.div.textContent).toContain('Manage saved addresses');
    } finally {
      await mounted.cleanup();
    }
  });

  it('hides the picker with an empty book, but keeps the Manage link', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#send-address-book')).toBeNull();
      expect(mounted.div.textContent).toContain('Manage saved addresses');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('send screen beforeunload guard (Lane G3, SE07)', () => {
  const dispatchBeforeUnload = () =>
    window.dispatchEvent(new Event('beforeunload', { cancelable: true }));

  it('does not warn on the untouched chain step or an empty details step', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Mount lands on the details step with empty fields: nothing
      // typed yet, so leaving loses nothing.
      expect(dispatchBeforeUnload()).toBe(true);
      // Step back to the chain step: still nothing to lose.
      await click(mounted.div, 'Change token');
      await click(mounted.div, 'Change network');
      expect(mounted.div.textContent).toContain('Choose a network');
      expect(dispatchBeforeUnload()).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('warns once a recipient is typed, and stops warning when it is cleared', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const recipient = mounted.div.querySelector(
        '#send-recipient',
      ) as HTMLInputElement;
      expect(recipient).not.toBeNull();
      await act(async () => {
        setInputValue(recipient, RECIPIENT);
      });
      expect(dispatchBeforeUnload()).toBe(false);
      await act(async () => {
        setInputValue(recipient, '');
      });
      expect(dispatchBeforeUnload()).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('warns on the review step', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      expect(dispatchBeforeUnload()).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives the chain-step Receive link a 44px hit area', async () => {
    // Lane G3: the footer link was a plain inline link (~24px tall).
    setWallet();
    const mounted = await mountScreen();
    try {
      await click(mounted.div, 'Change token');
      await click(mounted.div, 'Change network');
      expect(mounted.div.textContent).toContain('Choose a network');
      const receive = mounted.div.querySelector(
        'a[href="/receive"]',
      ) as HTMLAnchorElement | null;
      expect(receive).not.toBeNull();
      expect(receive?.className).toContain('min-h-11');
      // S8-02d: the link names the action, not the bare section name.
      expect(receive?.textContent).toBe('Receive funds');
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives the locked Unlock link a 44px hit area', async () => {
    // Lane G3: the locked-state link was a plain inline link (~24px tall).
    setWallet({
      vaultState: 'locked',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Your wallet is locked');
      const unlock = mounted.div.querySelector(
        'a[href="/lock"]',
      ) as HTMLAnchorElement | null;
      expect(unlock).not.toBeNull();
      expect(unlock?.className).toContain('min-h-11');
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives the result-step Back to dashboard link a 44px hit area', async () => {
    // Lane G3: the result-step link was a plain inline link (~24px
    // tall). Drive to the refused-broadcast result (ER05 path) to
    // render it, and re-check the W-05 wording on the way.
    const broadcast = vi
      .fn()
      .mockRejectedValueOnce(
        new Error('insufficient funds for gas * price + value'),
      );
    const previousBroadcast = ethAdapter.broadcast;
    ethAdapter.broadcast = broadcast;
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachReview(mounted.div);
      await click(mounted.div, 'Send');
      await waitForText(mounted.div, 'Send failed — not sent');
      expect(mounted.div.textContent).toContain(
        'Not sent — no transaction exists on the network.',
      );
      const back = [...mounted.div.querySelectorAll('a')].find(
        (candidate) => candidate.textContent === 'Back to dashboard',
      ) as HTMLAnchorElement | undefined;
      expect(back).not.toBeUndefined();
      expect(back?.className).toContain('min-h-11');
    } finally {
      ethAdapter.broadcast = previousBroadcast;
      await mounted.cleanup();
    }
  });
});

describe('send screen details staging (Deep Audit 5, F2)', () => {
  // Live-fee shape for the EVM tier toggle: 20 Gwei max fee, 1.5
  // Gwei priority, no L1 fee on Ethereum mainnet.
  const tierAdapter = {
    ...ethAdapter,
    estimateFeeTiers: async () => ({
      status: 'ok',
      data: {
        chain: 'eth',
        networkId: 'eip155:1',
        maxFeePerGasWei: '20000000000',
        maxPriorityFeePerGasWei: '1500000000',
        l1FeeNativeWei: null,
        l1FeeTokenWei: null,
      },
    }),
  };

  it('puts Review before the fee-speed toggle, the Max reason and the entry banner (B-N6)', async () => {
    // B-N6: Review sat 248–304px below the fold. The fee-speed
    // toggle, the Max-disabled reason and the entry banner are
    // refinements, not decision inputs for Review — they sit below
    // the action row now, and Review is above the fold in the empty,
    // valid and filled states. The fee line above the fold still
    // shows the fee that will sign, and the toggle still opens.
    // 20s budget: the tier fetch awaits the lazy adapter registry
    // (dynamic import), which is slower than the flat fee path.
    setWallet({
      balances: {
        btc: { status: 'unavailable', reason: 'no-adapter' },
        eth: { status: 'available', value: '0' },
        trx: { status: 'unavailable', reason: 'no-adapter' },
        ton: { status: 'unavailable', reason: 'no-adapter' },
      },
    });
    vi.mocked(getAdapterForMode).mockReturnValue(
      tierAdapter as unknown as ChainAdapter,
    );
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      // The Standard tier is 3/2 × the 20 Gwei base (30 Gwei max
      // fee × 21,000 gas = 0.00063 ETH) — not the flat stub's
      // 0.00042 ETH, which only shows when no tiers load.
      await waitForText(mounted.div, 'Estimated fee: 0.00063 ETH');
      await waitForText(mounted.div, 'Fee speed · Standard');
      // The tier path's reason names the safety reserve too (the
      // flat path's reason does not).
      await waitForText(
        mounted.div,
        'Max is unavailable: the balance does not cover the estimated fee and the safety reserve.',
      );
      const review = findButton(mounted.div, 'Review');
      const toggle = [...mounted.div.querySelectorAll('button')].find(
        (candidate) =>
          (candidate.textContent ?? '').startsWith('Fee speed ·'),
      ) as HTMLButtonElement | undefined;
      expect(toggle).not.toBeUndefined();
      const reason = [...mounted.div.querySelectorAll('p')].find(
        (candidate) =>
          (candidate.textContent ?? '').startsWith('Max is unavailable:'),
      ) as HTMLParagraphElement | undefined;
      expect(reason).not.toBeUndefined();
      const banner = mounted.div.querySelector(
        'p[role="note"]',
      ) as HTMLParagraphElement | null;
      expect(banner).not.toBeNull();
      expect(banner?.textContent).toContain('One tap sends it');
      const follows = (a: Element, b: Element): boolean =>
        Boolean(
          a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING,
        );
      expect(follows(review, toggle as HTMLButtonElement)).toBe(true);
      expect(follows(review, reason as HTMLParagraphElement)).toBe(true);
      expect(follows(review, banner as HTMLParagraphElement)).toBe(true);
      // The toggle still opens the three speed buttons.
      await act(async () => {
        toggle?.click();
      });
      const body = mounted.div.querySelector(
        '#send-fee-tier-body',
      ) as HTMLElement | null;
      expect(body).not.toBeNull();
      expect(body?.hidden).toBe(false);
      for (const label of ['Slow', 'Standard', 'Fast']) {
        expect(
          [...(body as HTMLElement).querySelectorAll('button')].some(
            (candidate) => candidate.textContent?.includes(label),
          ),
        ).toBe(true);
      }
    } finally {
      await mounted.cleanup();
    }
  }, 20000);

  it('keeps the From address behind a disclosure, closed by default', async () => {
    // B-N6: the From/Balance card cost ~102px. The summary line
    // ("From · 0x… · 0 ETH") stays visible; the full address, the
    // identicon, the Balance row and the From-address picker sit
    // inside the disclosure. The full address must stay in the DOM
    // text — the picker tests read it.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'Ethereum');
      await clickContaining(mounted.div, 'Ethereum · ETH');
      await waitForText(mounted.div, 'Estimated fee: 0.00042 ETH');
      const details = [...mounted.div.querySelectorAll('details')].find(
        (candidate) =>
          candidate
            .querySelector('summary')
            ?.textContent?.includes('From ·') ?? false,
      ) as HTMLDetailsElement | undefined;
      expect(details).not.toBeUndefined();
      expect(details?.textContent).toContain(FROM);
      expect(details?.open).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });
});
