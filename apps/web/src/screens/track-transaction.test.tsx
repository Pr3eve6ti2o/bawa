// @vitest-environment jsdom

import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { TrackTransactionScreen } from './track-transaction';
import { LAST_USED_CHAIN_KEY } from './chain-search-select';
import { getRecentActivity, lookupTransaction } from '../wallet/tracker';
import { ensureAdapters, useWallet } from '../state/wallet-context';
import { templateAllowsChain } from '../wallet/template-test';

// S8-02b: hashShape stays real — the screen's invalid-hash gate uses
// the tracker's own shape definition, so the mock keeps everything
// except the two network calls.
vi.mock('../wallet/tracker', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/tracker')>();
  return {
    ...actual,
    lookupTransaction: vi.fn(),
    getRecentActivity: vi.fn(),
  };
});

// The screen reads devnetEnabled from the wallet context; the tracker
// tests run with devnet off unless a test flips it. The adapter
// loaders are stubbed: the real ones would import the ~3 MB adapter
// chunk and register real adapters in jsdom.
vi.mock('../state/wallet-context', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../state/wallet-context')>();
  return {
    ...actual,
    useWallet: vi.fn(() => ({ devnetEnabled: false })),
    ensureAdapters: vi.fn(() => Promise.resolve()),
    ensureDevnetAdapters: vi.fn(() => Promise.resolve()),
  };
});

const btcHash =
  'f4184fc596403b9d638783cf57adfe4c75c605f6356fbc91338530e9831e9e16';
const btcTx = {
  hash: btcHash,
  chain: 'btc',
  networkId: 'bip122:000000000019d6689c085ae165831e93',
  status: 'confirmed',
  statusLabel: 'confirmed',
  confirmations: 976455,
  blockHeight: 170,
  blockHash: '00000000d1145790a8694403d4063f323d499e655c83426834d4ce2f8dd4a2ee',
  tipHeight: 976624,
  from: null,
  to: null,
  amountBaseUnits: '5000000000',
  feeBaseUnits: '0',
  timestamp: 1231731025 * 1000,
  explorerUrl:
    'https://mempool.space/tx/f4184fc596403b9d638783cf57adfe4c75c605f6356fbc91338530e9831e9e16',
  source: 'mempool.space',
  fetchedAt: 1231731025000,
} as const;
const btcAddress = 'bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh';

function mount(entries: string[] = ['/track']) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  (globalThis as unknown as { IS_REACT_ACT_ENVIRONMENT: boolean }).IS_REACT_ACT_ENVIRONMENT = true;
  const root = createRoot(div);

  act(() => {
    root.render(
      <MemoryRouter initialEntries={entries}>
        <TrackTransactionScreen />
      </MemoryRouter>,
    );
  });

  return {
    div,
    cleanup() {
      act(() => root.unmount());
      div.remove();
    },
  };
}

let mounted: ReturnType<typeof mount> | undefined;

beforeEach(() => {
  // P1 (Lane S1): the chain starts at the last-used chain now, so a
  // pick in one test must not leak into the next.
  localStorage.clear();
  // afterEach resets all mocks, so restore the devnet-off default here.
  vi.mocked(useWallet).mockReturnValue({
    devnetEnabled: false,
  } as ReturnType<typeof useWallet>);
});

afterEach(() => {
  mounted?.cleanup();
  mounted = undefined;
  vi.resetAllMocks();
});

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = Array.from(div.querySelectorAll('button')).find(
    b => b.textContent?.includes(text),
  );
  if (!button) {
    throw new Error(`Button not found: ${text}`);
  }
  return button;
}

function findInputByLabel(div: HTMLDivElement, text: string): HTMLInputElement {
  const label = Array.from(div.querySelectorAll('label')).find(
    l => l.textContent?.includes(text),
  );
  const labelledInput = label?.htmlFor
    ? div.querySelector<HTMLInputElement>(`input[id="${label.htmlFor}"]`)
    : label?.querySelector('input');
  const input = labelledInput
    ?? div.querySelector<HTMLInputElement>('input[placeholder*="EQ"]')
    ?? label?.parentElement?.querySelector('input');
  if (!input) {
    throw new Error(`Input not found: ${text}`);
  }
  return input;
}

function setInputValue(
  input: HTMLInputElement | HTMLTextAreaElement | null | undefined,
  value: string,
): void {
  if (!input) {
    throw new Error('Input not found');
  }
  act(() => {
    // The activity address field is a wrapping textarea (a full
    // address must stay visible at 390 px); the rest are inputs.
    const prototype =
      input instanceof window.HTMLTextAreaElement
        ? window.HTMLTextAreaElement.prototype
        : window.HTMLInputElement.prototype;
    const setter = Object.getOwnPropertyDescriptor(prototype, 'value')?.set;
    if (!setter) {
      throw new Error('Native input value setter not found');
    }
    setter.call(input, value);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

async function clickButton(div: HTMLDivElement, text: string): Promise<void> {
  await act(async () => {
    findButton(div, text).click();
    await Promise.resolve();
  });
}

// Lane 6 redesign: chains are picked through the search picker, not a
// wall of buttons. Open the picker and click the option by name.
async function pickChain(div: HTMLDivElement, name: string): Promise<void> {
  const input = div.querySelector<HTMLInputElement>('#track-chain');
  if (!input) throw new Error('Chain picker not found');
  await act(async () => {
    input.focus();
    input.click();
  });
  const option = [...div.querySelectorAll('[role="option"]')].find((o) =>
    o.textContent?.includes(name),
  ) as HTMLElement | undefined;
  if (!option) throw new Error(`Chain option not found: ${name}`);
  await act(async () => {
    option.click();
  });
}

describe('TrackTransactionScreen', () => {
  it('renders the heading and offers every chain through the search picker', async () => {
    mounted = mount();
    const { div } = mounted;
    const heading = Array.from(div.querySelectorAll('h1, h2, h3')).find(
      h => h.textContent?.includes('Track a transaction'),
    );

    expect(heading).toBeDefined();
    const input = div.querySelector<HTMLInputElement>('#track-chain');
    expect(input).not.toBeNull();
    // Closed, the picker shows only the selected chain.
    // Deep Audit 2 (C-F15): the default chain is Ethereum now, not
    // Bitcoin — the genesis-BTC example handler still picks BTC.
    expect(input?.value).toBe('Ethereum');
    await act(async () => {
      input!.focus();
      input!.click();
    });
    const options = [...div.querySelectorAll('[role="option"]')].map(
      (o) => o.textContent,
    );
    // Phase 11, Lane F: the picker offers the template's chains —
    // all four in-repo, only Ethereum under minimal.
    for (const [chain, id] of [
      ['Bitcoin', 'btc'],
      ['Ethereum', 'eth'],
      ['TRON', 'trx'],
      ['TON', 'ton'],
    ] as const) {
      if (templateAllowsChain(id)) {
        expect(options.join(' ')).toContain(chain);
      } else {
        expect(options.join(' ')).not.toContain(chain);
      }
    }
  });

  it('keeps a full address visible in a wrapping field, never clipped (reverify fix)', async () => {
    mounted = mount();
    const field = mounted.div.querySelector('#activity-address');
    // A single-line input clipped a 42-character address at 390 px;
    // the field wraps instead, so the whole address stays visible.
    expect(field?.tagName).toBe('TEXTAREA');
    expect(field?.className).toContain('break-all');
    expect(field?.className).toContain('[field-sizing:content]');
  });

  it('compacts the page on mobile so the first history row clears the bottom nav (Deep Audit 5, E-N3)', async () => {
    // E-N3: the first history row sat at scroll 0 with its centre
    // 3 px above the bottom nav, and the chrome treatment alone does
    // not move mid-page rows — a row's position is set by the content
    // above it, and the row height varies with load (Lane E measured
    // a 106 px row whose centre fell under the nav). The section gaps
    // tighten and the recent-activity top padding drops below
    // desktop (jsdom has no layout, so the compaction is asserted
    // on the class).
    mounted = mount();
    const { div } = mounted;
    const outer = div.querySelector('div.space-y-8');
    expect(outer?.className).toContain('max-desktop:space-y-6');
    const section = div.querySelector('section[aria-labelledby="recent-activity-heading"]');
    expect(section?.className).toContain('max-desktop:space-y-3');
    expect(section?.className).toContain('max-desktop:pt-4');
  });

  it('shows the confirmed BTC transaction and its explorer link', async () => {
    vi.mocked(lookupTransaction).mockResolvedValue({
      status: 'ok',
      data: btcTx,
    });
    mounted = mount();
    const { div } = mounted;

    // Deep Audit 2 (C-F15): the default chain is Ethereum now, so
    // this BTC lookup picks Bitcoin first.
    await pickChain(div, 'Bitcoin');
    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), btcHash);
    await clickButton(div, 'Look up');

    expect(lookupTransaction).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain('976,455');
    expect(div.textContent).toContain('50 BTC');
    const explorer = div.querySelector('a[href*="mempool.space/tx/f4184fc5"]');
    expect(explorer?.getAttribute('href')).toContain('mempool.space/tx/f4184fc5');
  });

  it('shows a missing transaction without fabricating an amount or explorer link', async () => {
    vi.mocked(lookupTransaction).mockResolvedValue({ status: 'not-found' });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), '0'.repeat(64));
    await clickButton(div, 'Look up');

    expect(lookupTransaction).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain('Transaction not found');
    expect(div.textContent).not.toMatch(/\b\d[\d,.]*\s+BTC\b/);
    expect(div.querySelector('a[href*="/tx/"]')).toBeNull();
  });

  it('distinguishes a lookup failure from a missing transaction', async () => {
    vi.mocked(lookupTransaction).mockResolvedValue({
      status: 'error',
      reason: 'Network error: boom',
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), '0'.repeat(64));
    await clickButton(div, 'Look up');

    expect(div.textContent).toContain('Could not look up this transaction');
    expect(div.textContent).toContain(
      'The network is busy or unreachable. Please try again in a moment.',
    );
    expect(div.textContent).not.toContain('Transaction not found');
  });

  it.skipIf(!templateAllowsChain('ton'))('shows the TON account field and passes its address on resubmission', async () => {
    vi.mocked(lookupTransaction)
      .mockResolvedValueOnce({
        status: 'unsupported',
        // The real lookupTon reason (tracker.ts) — the full sentence.
        reason: 'TON lookups need the account address: TonCenter identifies a transaction by account, lt and hash, so paste the account address as well as the hash.',
      })
      .mockResolvedValueOnce({
        status: 'not-found',
        note: 'Checked the 10 most recent transactions',
      });
    mounted = mount();
    const { div } = mounted;

    await pickChain(div, 'TON');
    const accountInput = findInputByLabel(div, 'Account address');
    expect(accountInput).toBeInstanceOf(window.HTMLInputElement);
    expect(accountInput.value).toBe('');

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), btcHash);
    await clickButton(div, 'Look up');
    expect(lookupTransaction).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain('TON lookups need the account address');

    const address = 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c';
    setInputValue(accountInput, address);
    await clickButton(div, 'Look up');

    expect(lookupTransaction).toHaveBeenCalledTimes(2);
    expect(JSON.stringify(vi.mocked(lookupTransaction).mock.calls[1])).toContain(address);
    expect(div.textContent).toContain('Transaction not found');
    expect(div.textContent).toContain('Checked the 10 most recent transactions');
  });

  it('reports empty recent activity without calling the address unused', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 1,
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
    await clickButton(div, 'Show recent activity');

    expect(getRecentActivity).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain('No transactions found for this address');
    expect(div.textContent).not.toMatch(/unused address/i);
  });

  it('shows the reason recent activity could not be loaded', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'error',
      reason: 'Indexer unavailable',
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
    await clickButton(div, 'Show recent activity');

    expect(getRecentActivity).toHaveBeenCalledTimes(1);
    expect(div.textContent).toMatch(/could not be loaded/i);
    expect(div.textContent).toContain('Indexer unavailable');
  });

  it('offers a Retry on the activity error that refetches it', async () => {
    // P0-6: the lookup error on this screen has a Retry; the
    // activity error had none. Same failure, same action.
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'error',
      reason: 'Indexer unavailable',
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
    await clickButton(div, 'Show recent activity');
    expect(getRecentActivity).toHaveBeenCalledTimes(1);

    await clickButton(div, 'Retry');
    expect(getRecentActivity).toHaveBeenCalledTimes(2);
  });

  it('retries a transient activity failure automatically and recovers', async () => {
    // Item 7 (c): a 429 used to end the lookup at once. The first
    // attempt fails transiently, the second succeeds — the screen
    // retries on its own, so the user never sees the error.
    vi.useFakeTimers();
    try {
      vi.mocked(getRecentActivity)
        .mockResolvedValueOnce({
          status: 'error',
          reason: 'HTTP 429 Too Many Requests',
        })
        .mockResolvedValue({
          status: 'ok',
          data: [],
          source: 'stub',
          fetchedAt: 1,
        });
      mounted = mount();
      const { div } = mounted;

      setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
      await clickButton(div, 'Show recent activity');
      expect(getRecentActivity).toHaveBeenCalledTimes(1);
      // The 1 s backoff is a fake timer: advance past it for attempt 2.
      await act(async () => {
        await vi.advanceTimersByTimeAsync(1000);
      });
      expect(getRecentActivity).toHaveBeenCalledTimes(2);
      expect(div.textContent).toContain('No transactions found for this address');
      expect(div.textContent).not.toMatch(/could not be loaded/i);
    } finally {
      vi.useRealTimers();
    }
  });

  it('gives up after 3 transient failures and says it retried', async () => {
    // Item 7 (c): the error only shows after the automatic retries
    // are spent — and says so, so the manual Retry reads as a fresh
    // cycle, not the first try.
    vi.useFakeTimers();
    try {
      vi.mocked(getRecentActivity).mockResolvedValue({
        status: 'error',
        reason: 'HTTP 429 Too Many Requests',
      });
      mounted = mount();
      const { div } = mounted;

      setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
      await clickButton(div, 'Show recent activity');
      await act(async () => {
        await vi.advanceTimersByTimeAsync(1000);
      });
      await act(async () => {
        await vi.advanceTimersByTimeAsync(2000);
      });
      expect(getRecentActivity).toHaveBeenCalledTimes(3);
      expect(div.textContent).toMatch(/could not be loaded/i);
      expect(div.textContent).toContain('Tried 3 times');
      expect(
        [...div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Retry',
        ),
      ).toBeDefined();
    } finally {
      vi.useRealTimers();
    }
  });

  it('does not auto-retry a non-transient activity failure', async () => {
    // 'Indexer unavailable' is not transient: one attempt, then the
    // error + manual Retry, exactly as before.
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'error',
      reason: 'Indexer unavailable',
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
    await clickButton(div, 'Show recent activity');

    expect(getRecentActivity).toHaveBeenCalledTimes(1);
    expect(div.textContent).toMatch(/could not be loaded/i);
    expect(div.textContent).not.toContain('Tried 3 times');
  });

  it('loads the adapters before the activity lookup, and hides the Retry when the chain has none', async () => {
    // CDP first-hand: on a cold visit to /track the activity call
    // ran before any adapter was registered and failed at once with
    // "No history adapter…", and the Retry could never succeed
    // because the retry path registered nothing either. The screen
    // now loads the adapters first; a chain with genuinely no
    // adapter still gets the reason, but no dead Retry.
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'No history adapter is available for this chain.',
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#activity-address'), btcAddress);
    await clickButton(div, 'Show recent activity');
    expect(vi.mocked(ensureAdapters)).toHaveBeenCalledTimes(1);
    expect(getRecentActivity).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain(
      'No history adapter is available for this chain.',
    );
    expect(div.textContent).toContain('Recent activity could not be loaded.');
    expect(
      [...div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Retry',
      ),
    ).toBeUndefined();
  });

  it('says what unblocks the disabled Show recent activity button', async () => {
    // P0-6: with no address the button rendered as a dashed outline
    // and read as broken. It now says what to do instead.
    mounted = mount();
    const { div } = mounted;

    expect(div.textContent).toContain(
      'Enter an address above to see its recent activity.',
    );
    const button = findButton(div, 'Show recent activity');
    expect(button.disabled).toBe(true);
  });

  it('fills the bottom of the page with honest guidance and a real example', async () => {
    vi.mocked(lookupTransaction).mockResolvedValue({
      status: 'ok',
      data: btcTx,
    });
    mounted = mount();
    const { div } = mounted;

    expect(div.textContent).toContain('How tracking works');
    // Lane X (Lane D #98/#99/#103): the step cards and "what a result
    // shows" are gone; the lag note is the "Indexers may lag" badge.
    expect(div.textContent).toContain('Try the first Bitcoin transaction');
    expect(div.textContent).toContain('Indexers may lag');
    expect(div.textContent).toContain(btcHash);

    // Lane G3 (TR02): the worked example sits behind one tap — the
    // guidance is collapsed by default, so open it first.
    const summary = div.querySelector('summary');
    expect(summary).not.toBeNull();
    await act(async () => {
      summary?.click();
    });

    await clickButton(div, 'Look up this example');

    expect(lookupTransaction).toHaveBeenCalledTimes(1);
    expect(lookupTransaction).toHaveBeenCalledWith('btc', btcHash, { address: undefined, devnet: false });
    expect(div.textContent).toContain('50 BTC');
    // Lane G3 (F6): the result's explorer link is a 44px hit area.
    const explorer = [...div.querySelectorAll('a')].find(
      (candidate) => candidate.textContent === 'View on explorer',
    );
    expect(explorer?.className).toContain('min-h-11');
  });

  it('shows the guide with the example only, no step cards', () => {
    // Lane X (Lane D #98/#99): the step cards and "what a result
    // shows" list are gone — the form labels already say it. Only the
    // first-transfer example stays.
    mounted = mount();
    const { div } = mounted;
    // Lane G3 (TR02): the guidance is collapsed by default — one
    // details, closed, holding the worked example only. (Lane X pinned
    // "no details" when the step cards were removed; the collapse is
    // the standing Phase 2 Lane D design and the brief's TR02, so the
    // pin moves with it.)
    const details = div.querySelector('details');
    expect(details).not.toBeNull();
    expect(details?.open).toBe(false);
    const guide = div.querySelector('[aria-labelledby="track-guide-heading"]');
    expect(guide).not.toBeNull();
    expect(guide?.textContent).toContain('Try the first Bitcoin transaction');
    expect(guide?.textContent).toContain('The first Bitcoin transaction. Try it.');
    expect(guide?.textContent).not.toContain('Search for the chain.');
    expect(guide?.textContent).not.toContain('What a result shows');
    const grey = guide?.querySelectorAll('[class*="text-muted-foreground"], [class*="text-gray"]');
    expect(grey?.length).toBe(0);
  });

  it('passes the devnet flag to the tracker when devnet is on', async () => {
    vi.mocked(useWallet).mockReturnValue({ devnetEnabled: true } as ReturnType<typeof useWallet>);
    vi.mocked(lookupTransaction).mockResolvedValue({
      status: 'not-found',
      networkId: 'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
      explorerUrl: null,
    } as never);
    mounted = mount();
    const { div } = mounted;
    // Deep Audit 2 (C-F15): the default chain is Ethereum now, so
    // this BTC lookup picks Bitcoin first.
    await pickChain(div, 'Bitcoin');
    const input = findInputByLabel(div, 'Transaction hash');
    setInputValue(input, btcHash);
    await act(async () => {
      findButton(div, 'Look up').click();
    });
    expect(lookupTransaction).toHaveBeenCalledWith('btc', btcHash, { address: undefined, devnet: true });
  });

  it('pre-selects the last-used chain', () => {
    // P1 (Lane S1): the tracker opens on the last chain picked anywhere.
    window.localStorage.setItem(LAST_USED_CHAIN_KEY, JSON.stringify('eth'));
    mounted = mount();
    const input = mounted.div.querySelector<HTMLInputElement>('#track-chain');
    expect(input).not.toBeNull();
    expect(input!.value).toBe('Ethereum');
  });

  it('lets the ?chain= parameter win over the last-used chain', () => {
    // The URL is the explicit choice; last-used is only the default.
    window.localStorage.setItem(LAST_USED_CHAIN_KEY, JSON.stringify('eth'));
    mounted = mount(['/track?chain=sol']);
    const input = mounted.div.querySelector<HTMLInputElement>('#track-chain');
    expect(input).not.toBeNull();
    expect(input!.value).toBe('Solana');
  });

  it('prefills the first watched address and runs its activity on mount', async () => {
    // Watch-only display programme (audit F12): /track opens on the
    // watched wallet's recent activity instead of a blank lookup. A
    // 0x address with no ?chain= runs on Ethereum.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    vi.mocked(useWallet).mockReturnValue({
      devnetEnabled: false,
      xpubs: {
        eth: { chain: 'eth', xpub: EF_ADDRESS, label: 'Ethereum Foundation', derivedCount: 1 },
      },
      addresses: { eth: [{ chain: 'eth', index: 0, address: EF_ADDRESS }] },
    } as ReturnType<typeof useWallet>);
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 1,
    });
    mounted = mount();
    for (let i = 0; i < 5; i++) {
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
    }
    const input = mounted.div.querySelector<HTMLInputElement>('#activity-address');
    expect(input?.value).toBe(EF_ADDRESS);
    expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
      'eth',
      EF_ADDRESS,
      10,
      { devnet: false },
    );
  });

  it('runs the ?address= lookup on mount', async () => {
    // Watch-only display programme: the URL names the address, so it
    // is the lookup — no watched wallet needed.
    const EF_ADDRESS = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 1,
    });
    mounted = mount([`/track?address=${EF_ADDRESS}`]);
    for (let i = 0; i < 5; i++) {
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
    }
    const input = mounted.div.querySelector<HTMLInputElement>('#activity-address');
    expect(input?.value).toBe(EF_ADDRESS);
    expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
      'eth',
      EF_ADDRESS,
      10,
      { devnet: false },
    );
  });
});

describe('TrackTransactionScreen — pasted values (F4, I-31)', () => {
  // vitalik.eth — a public address, used only as a paste shape.
  const evmAddress = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
  // The standard BIP39 test phrase — public, never funded, used only
  // as a paste shape.
  const testPhrase =
    'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';

  it('names a pasted EVM address and offers its recent activity', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 1,
    });
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), evmAddress);
    await clickButton(div, 'Look up');

    expect(vi.mocked(lookupTransaction)).not.toHaveBeenCalled();
    expect(div.textContent).toContain('This looks like an Ethereum address, not a transaction hash.');
    expect(div.textContent).not.toContain('Invalid transaction hash format.');

    await clickButton(div, 'Show recent activity for this address');

    expect(div.querySelector<HTMLInputElement>('#activity-address')?.value).toBe(evmAddress);
    expect(div.querySelector<HTMLInputElement>('#transaction-hash')?.value).toBe('');
    expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
      'eth',
      evmAddress,
      10,
      { devnet: false },
    );
  });

  it('names a pasted Bitcoin address instead of calling it a bad hash', async () => {
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), btcAddress);
    await clickButton(div, 'Look up');

    expect(vi.mocked(lookupTransaction)).not.toHaveBeenCalled();
    expect(div.textContent).toContain('This looks like a Bitcoin address, not a transaction hash.');
  });

  it('clears a pasted recovery phrase and warns, without looking anything up', async () => {
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), testPhrase);
    await clickButton(div, 'Look up');

    expect(vi.mocked(lookupTransaction)).not.toHaveBeenCalled();
    expect(div.querySelector<HTMLInputElement>('#transaction-hash')?.value).toBe('');
    expect(div.textContent).toContain('That looks like a recovery phrase, not a transaction hash.');
  });

  it('keeps the "Indexers may lag" badge quiet, not coral (F4, I-33)', async () => {
    mounted = mount();
    const { div } = mounted;

    const badge = [...div.querySelectorAll('span')].find(
      (el) => el.textContent === 'Indexers may lag',
    );
    expect(badge).not.toBeUndefined();
    expect(badge?.className).toContain('bg-paper');
    expect(badge?.className).not.toContain('bg-coral');
  });
});

describe('TrackTransactionScreen — malformed hashes (S8-02b)', () => {
  it('names a value that looks like no hash, without calling the tracker', async () => {
    mounted = mount();
    const { div } = mounted;

    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), 'not-a-hash');
    await clickButton(div, 'Look up');

    expect(vi.mocked(lookupTransaction)).not.toHaveBeenCalled();
    expect(div.textContent).toContain("That doesn't look like a transaction hash.");
    expect(div.textContent).toContain('64 hexadecimal characters');
    expect(div.textContent).not.toContain('Could not look up this transaction');
    expect(div.textContent).not.toContain('Please try again later.');
    expect(
      [...div.querySelectorAll('button')].some((b) => b.textContent === 'Retry'),
    ).toBe(false);
  });

  it('names an Ethereum-shaped hash pasted on Bitcoin as the wrong chain', async () => {
    vi.mocked(lookupTransaction).mockResolvedValue({
      status: 'error',
      reason: 'Invalid Bitcoin transaction hash format.',
    });
    mounted = mount();
    const { div } = mounted;

    // Deep Audit 2 (C-F15): the default chain is Ethereum now, so
    // this wrong-chain case picks Bitcoin first.
    await pickChain(div, 'Bitcoin');
    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), `0x${'ab'.repeat(32)}`);
    await clickButton(div, 'Look up');

    expect(vi.mocked(lookupTransaction)).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain(
      'That looks like an Ethereum-style transaction hash, not a Bitcoin one.',
    );
    expect(div.textContent).toContain('without the 0x prefix');
    expect(div.textContent).not.toContain('Could not look up this transaction');
    expect(
      [...div.querySelectorAll('button')].some((b) => b.textContent === 'Retry'),
    ).toBe(false);
  });

  it.skipIf(!templateAllowsChain('ton'))('lets a TON base64 hash through to the tracker', async () => {
    vi.mocked(lookupTransaction).mockResolvedValue({ status: 'not-found' });
    mounted = mount();
    const { div } = mounted;

    await pickChain(div, 'TON');
    setInputValue(div.querySelector<HTMLInputElement>('#transaction-hash'), `${'A'.repeat(43)}=`);
    await clickButton(div, 'Look up');

    expect(vi.mocked(lookupTransaction)).toHaveBeenCalledTimes(1);
    expect(div.textContent).toContain('Transaction not found');
    expect(div.textContent).not.toContain("That doesn't look like a transaction hash.");
  });
});
