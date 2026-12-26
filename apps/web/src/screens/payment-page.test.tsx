// @vitest-environment jsdom
// S6 (UI/UX next-phase): the public payer page. Adapters, tracker and
// price feeds are mocked; link parsing, the status machine and the
// rendering are real. Fixture addresses and amounts only; no key value
// is ever logged or printed. Fake timers control the 3 s poll and the
// 1 s countdown.
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { PaymentPageScreen, explorerAddressUrl } from './payment-page';
import { ensureAdapters } from '../state/ensure-adapters';
import {
  getPaymentHistory,
  getPaymentTokenHistory,
  getRecentActivity,
  getRecentTokenActivity,
  lookupTransaction,
} from '../wallet/tracker';
import { fetchTokenBalance } from '../wallet/adapters/token-balances';
import {
  assessPaymentTx,
  fetchPaymentChainView,
  supportsPaymentChainView,
} from '../wallet/payment-confirmation';

vi.mock('../state/ensure-adapters', () => ({
  ensureAdapters: vi.fn(async () => ({})),
}));

vi.mock('../wallet/tracker', () => ({
  getPaymentHistory: vi.fn(),
  getPaymentTokenHistory: vi.fn(),
  getRecentActivity: vi.fn(),
  getRecentTokenActivity: vi.fn(),
  lookupTransaction: vi.fn(),
}));

vi.mock('../wallet/adapters/token-balances', () => ({
  fetchTokenBalance: vi.fn(),
}));

vi.mock('../wallet/payment-confirmation', () => ({
  assessPaymentTx: vi.fn(),
  fetchPaymentChainView: vi.fn(),
  supportsPaymentChainView: vi.fn(),
}));

vi.mock('../wallet/prices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/prices')>();
  return {
    ...actual,
    usePrices: () => ({
      state: { status: 'idle', entries: {} },
      refresh: vi.fn(),
    }),
  };
});

vi.mock('../wallet/token-prices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/token-prices')>();
  return {
    ...actual,
    useTokenPrices: () => ({
      state: { status: 'idle', entries: {} },
      refresh: vi.fn(),
    }),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// Public fixture addresses — never a real wallet.
const BTC_GENESIS = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const USDC_ETH = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const USDC_SOL = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const SOL_ADDRESS = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';

function btcLink(expiresInSeconds = 1800): string {
  const exp = Math.floor(Date.now() / 1000) + expiresInSeconds;
  return `/pay?chain=btc&to=${BTC_GENESIS}&amount=0.01&label=Test%20payment&exp=${exp}&id=test-1`;
}

function historyTx(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    hash: 'f4184fc596403b9d638783cf57adfe4c75c605f6356fbc91338530e9831e9e16',
    chain: 'btc',
    networkId: 'bip122:000000000019d6689c085ae165831e93',
    direction: 'in',
    amountBaseUnits: '1000000',
    counterparty: null,
    timestamp: Date.now() - 60_000,
    status: 'confirmed',
    explorerUrl: 'https://example.invalid/tx/abc',
    ...overrides,
  };
}

function okHistory(txs: Record<string, unknown>[]): Record<string, unknown> {
  return { status: 'ok', data: txs, source: 'test', fetchedAt: Date.now() };
}

let root: Root | null = null;
let div: HTMLDivElement | null = null;

async function mount(initialEntry: string) {
  div = document.createElement('div');
  document.body.appendChild(div);
  root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root?.render(
      <MemoryRouter initialEntries={[initialEntry]}>
        <PaymentPageScreen />
      </MemoryRouter>,
    );
    await vi.advanceTimersByTimeAsync(100);
  });
  // Let the check + enrichment settle.
  await act(async () => {
    await vi.advanceTimersByTimeAsync(100);
  });
  return {
    cleanup: async () => {
      try {
        await act(async () => {
          root?.unmount();
        });
      } finally {
        root = null;
        if (div !== null) {
          div.remove();
          div = null;
        }
        testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
      }
    },
  };
}

beforeEach(() => {
  // A001: consumed-hash registry is per-device state; isolate tests.
  localStorage.removeItem('bawa-payment-consumed-hashes:v1');
  vi.useFakeTimers();
  vi.mocked(ensureAdapters).mockResolvedValue({} as never);
  // B2: the deep scan is unavailable by default, so existing tests
  // exercise the shallow poll exactly as before; tests for the scan
  // override these two mocks.
  vi.mocked(getPaymentHistory).mockResolvedValue({
    status: 'unavailable',
    reason: 'test: no deep scan',
  } as never);
  vi.mocked(getPaymentTokenHistory).mockResolvedValue({
    status: 'unavailable',
    reason: 'test: no deep scan',
  } as never);
  vi.mocked(getRecentActivity).mockResolvedValue(okHistory([]) as never);
  vi.mocked(getRecentTokenActivity).mockResolvedValue(okHistory([]) as never);
  // D4: policy verdicts confirm by default, so the existing completed
  // tests still pass; the D4 test overrides assessPaymentTx with an
  // `included` verdict to force a demotion.
  vi.mocked(supportsPaymentChainView).mockReturnValue(true);
  vi.mocked(fetchPaymentChainView).mockResolvedValue({} as never);
  vi.mocked(assessPaymentTx).mockReturnValue({
    state: 'confirmed',
    settlementEligible: true,
    confirmations: 6,
    reason: 'test: confirmed',
  } as never);
  vi.mocked(lookupTransaction).mockResolvedValue({
    status: 'ok',
    data: {
      hash: 'abc',
      chain: 'btc',
      networkId: 'test',
      status: 'confirmed',
      statusLabel: 'Confirmed',
      confirmations: 6,
      blockHeight: 123456,
      from: null,
      to: BTC_GENESIS,
      amountBaseUnits: '1000000',
      feeBaseUnits: '500',
      timestamp: Date.now(),
      explorerUrl: 'https://example.invalid/tx/abc',
      source: 'test',
      fetchedAt: Date.now(),
    },
  } as never);
  vi.mocked(fetchTokenBalance).mockResolvedValue({
    status: 'ok',
    data: {
      chain: 'sol',
      address: SOL_ADDRESS,
      networkId: 'test',
      valueBaseUnits: '0',
      decimals: 6,
      source: 'test',
      fetchedAt: Date.now(),
    },
    source: 'test',
    fetchedAt: Date.now(),
  } as never);
});

afterEach(async () => {
  if (root !== null) {
    await act(async () => {
      root?.unmount();
    });
    root = null;
  }
  if (div !== null) {
    div.remove();
    div = null;
  }
  vi.clearAllMocks();
  vi.useRealTimers();
});

describe('explorerAddressUrl (1B-F36)', () => {
  it('builds the address URL on each balance-watch chain explorer', () => {
    expect(explorerAddressUrl('sol', SOL_ADDRESS)).toBe(
      `https://explorer.solana.com/address/${SOL_ADDRESS}`,
    );
    expect(explorerAddressUrl('ton', 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn')).toBe(
      'https://tonviewer.com/UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
    );
    expect(explorerAddressUrl('trx', 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c')).toBe(
      'https://tronscan.org/#/address/TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
    );
    expect(explorerAddressUrl('eth', ETH_ADDRESS)).toBeNull();
  });
});

describe('payer page', () => {
  it('rejects an invalid link with a reason, not a blank page', async () => {
    const { cleanup } = await mount('/pay?chain=nope&to=x&amount=1&label=x&exp=1&id=1');
    try {
      expect(document.body.textContent).toContain("Invalid payment link");
      expect(document.body.textContent).toContain('Ask the merchant for a new link.');
    } finally {
      await cleanup();
    }
  });

  it('waits for payment on a fresh link: amount, QR, address, countdown, non-custodial line', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Test payment');
      expect(document.body.textContent).toContain('0.01 BTC');
      expect(document.body.textContent).toContain('Waiting');
      expect(document.body.textContent).toContain('Expires in');
      expect(document.body.textContent).toContain('Bawa never holds funds');
      expect(document.querySelector('.pay-warning')).toBeNull(); // print sheet text stays, screen box gone
      expect(document.body.textContent).toContain('Copy');
      expect(
        document.querySelector('button[aria-label^="Copy address"]'),
      ).not.toBeNull();
      // Simplify: no Check again button on the happy path.
      expect(document.body.textContent).not.toContain('Check again');
      expect(document.querySelector('svg')).not.toBeNull();
      // While the payment is still wanted, the QR + address are shown.
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith('btc', BTC_GENESIS, 10);
    } finally {
      await cleanup();
    }
  });

  it('P3 clean UI: unknown-age link shows no warning box while waiting (logic behind scenes)', async () => {
    // btcLink carries no iat: unknown-age legacy link, 0 received.
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Waiting');
      expect(document.body.textContent).not.toContain('Older link');
      expect(document.querySelector('.pay-warning')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('P3 clean UI: known-age link shows no warning box while waiting', async () => {
    const iat = Math.floor(Date.now() / 1000);
    const { cleanup } = await mount(`${btcLink()}&iat=${iat}`);
    try {
      expect(document.body.textContent).toContain('Waiting');
      expect(document.body.textContent).not.toContain('Older link');
    } finally {
      await cleanup();
    }
  });

  it('P3 clean UI: unknown-age expired link shows no warning box', async () => {
    const { cleanup } = await mount(btcLink(-60));
    try {
      expect(document.body.textContent).toContain('Link expired');
      expect(document.body.textContent).not.toContain('Older link');
      expect(document.querySelector('.pay-warning')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('shows completed with confirmations once the exact payment confirms', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(okHistory([historyTx()]) as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Paid');
      expect(document.body.textContent).toContain('6 confirmations');
      expect(document.body.textContent).toContain('Confirmed on-chain');
      // Final state: the QR + address come down, with "do not send more".
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(document.body.textContent).toContain('Do not send more to this address');
      // Simplify paid: Copy invoice/transaction only; explorer
      // URL remains in the invoice record.
      expect(document.body.textContent).toContain('https://example.invalid/tx/abc');
      expect(vi.mocked(lookupTransaction)).toHaveBeenCalled();
    } finally {
      await cleanup();
    }
  });

  it('shows partial with the remaining amount when underpaid', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '400000' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).toContain('Still to send');
      // Iter80 preview: human amount in the body; the remaining
      // amount here is already exact, so technical details do
      // not repeat it as "Remaining (exact)"; base units nowhere.
      expect(document.body.textContent).toContain('Remaining0.006 BTC');
      expect(document.body.textContent).toContain('Remaining0.006 BTC');
      expect(document.body.textContent).not.toContain('Remaining (exact)');
      expect(document.body.textContent).not.toContain('(600000)');
      // Partial still wants the rest: the QR + address stay up.
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('shows settling while the exact payment is unconfirmed', async () => {
    // A6: verdicts now fetch for settling too; an unconfirmed
    // payment's verdict is included/not-eligible, not the default
    // confirmed mock.
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included', settlementEligible: false,
      confirmations: 1, reason: 'test: included',
    } as never);
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ status: 'pending' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).toContain("don't resend");
      // Seen but unconfirmed: the QR + address come down so the payer
      // cannot pay twice while the first payment settles.
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('shows the confirmations-only reason while a Fuse payment settles (R20)', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([
        historyTx({
          chain: 'fuse',
          hash: `0x${'ab'.repeat(32)}`,
          amountBaseUnits: '1000000000000000000',
        }),
      ]) as never,
    );
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included',
      settlementEligible: false,
      confirmations: 3,
      reason:
        'Fuse: 3 of 12 confirmations, no finalised source; confirmations-only policy not met yet.',
      finalitySource: 'confirmations-only',
    } as never);
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const { cleanup } = await mount(
      `/pay?chain=fuse&to=${ETH_ADDRESS}&amount=1&label=Test%20payment&exp=${exp}&id=test-fuse`,
    );
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).toContain(
        'Fuse: 3 of 12 confirmations, no finalised source',
      );
      expect(document.body.textContent).not.toContain('StatusPaid');
    } finally {
      await cleanup();
    }
  });

  it('shows expired once the link passes its expiry unpaid', async () => {
    const { cleanup } = await mount(btcLink(-60));
    try {
      expect(document.body.textContent).toContain('Expired');
      expect(document.body.textContent).toContain('ask the merchant for a new link');
      // Expired: no scannable QR above "do not send more".
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('shows overpaid with no QR when more than the amount arrives', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '2000000' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Overpaid');
      expect(document.body.textContent).toContain('Contact the merchant');
      expect(document.body.textContent).toContain("Don't send more");
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('pauses auto-check after the 60 s budget and offers Check again', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      await act(async () => {
        await vi.advanceTimersByTimeAsync(61_000);
      });
      expect(document.body.textContent).toContain('Auto-checking paused — use Check again');
      const callsBefore = vi.mocked(getRecentActivity).mock.calls.length;
      const checkAgain = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check again',
      );
      await act(async () => {
        checkAgain?.click();
        await vi.advanceTimersByTimeAsync(100);
      });
      expect(vi.mocked(getRecentActivity).mock.calls.length).toBeGreaterThan(callsBefore);
    } finally {
      await cleanup();
    }
  });

  it('watches EVM token payments through token history', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const link =
      `/pay?chain=eth&to=${ETH_ADDRESS}&amount=25&token=${USDC_ETH}` +
      `&dec=6&sym=USDC&label=USDC%20payment&exp=${exp}&id=test-2`;
    vi.mocked(getRecentTokenActivity).mockResolvedValue(
      okHistory([
        historyTx({ chain: 'eth', amountBaseUnits: '25000000' }),
      ]) as never,
    );
    const { cleanup } = await mount(link);
    try {
      expect(document.body.textContent).toContain('Paid');
      expect(vi.mocked(getRecentTokenActivity)).toHaveBeenCalledWith(
        'eth',
        USDC_ETH,
        ETH_ADDRESS,
        10,
      );
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
    } finally {
      await cleanup();
    }
  });

  it('watches SPL token payments through the token balance, detected never Paid', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const link =
      `/pay?chain=sol&to=${SOL_ADDRESS}&amount=25&token=${USDC_SOL}` +
      `&dec=6&sym=USDC&label=SOL%20USDC%20payment&exp=${exp}&iat=${exp - 1800}&id=test-3`;
    vi.mocked(fetchTokenBalance).mockResolvedValue({
      status: 'ok',
      data: {
        chain: 'sol',
        address: SOL_ADDRESS,
        networkId: 'test',
        valueBaseUnits: '25000000',
        decimals: 6,
        source: 'test',
        fetchedAt: Date.now(),
      },
      source: 'test',
      fetchedAt: Date.now(),
    } as never);
    const { cleanup } = await mount(link);
    try {
      // Balance detection is not confirmation: never Paid, the
      // merchant must verify on-chain. No QR either — a second
      // payment must not be invited while detection stands.
      expect(document.body.textContent).toContain('Detected — verify on-chain');
      expect(document.body.textContent).not.toContain('Paid 25');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(vi.mocked(fetchTokenBalance)).toHaveBeenCalledWith({
        chain: 'sol',
        contract: USDC_SOL,
        ownerAddress: SOL_ADDRESS,
        decimals: 6,
      });
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
    } finally {
      await cleanup();
    }
  });

  it('links the address on the explorer when the balance watch detects (1B-F36)', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const link =
      `/pay?chain=sol&to=${SOL_ADDRESS}&amount=25&token=${USDC_SOL}` +
      `&dec=6&sym=USDC&label=SOL%20USDC%20payment&exp=${exp}&iat=${exp - 1800}&id=test-3`;
    vi.mocked(fetchTokenBalance).mockResolvedValue({
      status: 'ok',
      data: {
        chain: 'sol',
        address: SOL_ADDRESS,
        networkId: 'test',
        valueBaseUnits: '25000000',
        decimals: 6,
        source: 'test',
        fetchedAt: Date.now(),
      },
      source: 'test',
      fetchedAt: Date.now(),
    } as never);
    const { cleanup } = await mount(link);
    try {
      expect(document.body.textContent).toContain('Detected — verify on-chain');
      // The balance watch has no transaction hash, so there is no
      // transaction link — the address itself must link out.
      const explorerLink = document.body.querySelector(
        `a[href="https://explorer.solana.com/address/${SOL_ADDRESS}"]`,
      );
      expect(explorerLink).not.toBeNull();
      expect(explorerLink?.textContent).toBe('explorer (opens in a new tab)');
    } finally {
      await cleanup();
    }
  });

  it('says so when the watcher cannot check this network', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'History is not available for this chain yet.',
    } as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain("Couldn't check right now");
      // The page still shows the payment itself.
      expect(document.body.textContent).toContain('0.01 BTC');
      expect(document.body.textContent).toContain('Waiting');
    } finally {
      await cleanup();
    }
  });

  it('maps a raw watch error through the human reason message (1B-F35)', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'HTTP 429',
    } as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain(
        "Couldn't check right now",
      );
      // The raw adapter reason never reaches the user.
      expect(document.body.textContent).not.toContain('HTTP 429');
      expect(document.body.textContent).toContain(
        'The network is busy or unreachable. Please try again in a moment.',
      );
    } finally {
      await cleanup();
    }
  });

  it('polls quietly, then shows a duration once paused, never a clock time (S6-04)', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      // B-16: last-checked is always shown (never a clock time).
      expect(document.body.textContent).toContain('Checked just now');
      expect(document.body.textContent).not.toMatch(/Last checked \d{2}:\d{2}/);
      // The 60 s budget pauses the poller; the clock keeps ticking,
      // so the last successful check ages in seconds, then minutes.
      await act(async () => {
        await vi.advanceTimersByTimeAsync(61_000);
      });
      expect(document.body.textContent).toContain('Auto-checking paused — use Check again');
      await act(async () => {
        await vi.advanceTimersByTimeAsync(30_000);
      });
      expect(document.body.textContent).toMatch(/Checked \d+ seconds ago/);
      await act(async () => {
        await vi.advanceTimersByTimeAsync(60_000);
      });
      expect(document.body.textContent).toContain('Checked 1 minute ago');
    } finally {
      await cleanup();
    }
  });

  it('states the pinned policy on BTC and the singular on ETH (S6-04)', async () => {
    // BTC, 6 confirmations: "6 of 6 confirmations", not a bare count.
    vi.mocked(getRecentActivity).mockResolvedValue(okHistory([historyTx()]) as never);
    const first = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('6 of 6 confirmations');
    } finally {
      await first.cleanup();
    }
    // ETH, 1 confirmation: "1 confirmation", never "1 confirmations".
    vi.mocked(lookupTransaction).mockResolvedValue({
      status: 'ok',
      data: {
        hash: 'abc',
        chain: 'eth',
        networkId: 'test',
        status: 'confirmed',
        statusLabel: 'Confirmed',
        confirmations: 1,
        blockHeight: 123456,
        from: null,
        to: ETH_ADDRESS,
        amountBaseUnits: '10000000000000000',
        feeBaseUnits: '500',
        timestamp: Date.now(),
        explorerUrl: 'https://example.invalid/tx/abc',
        source: 'test',
        fetchedAt: Date.now(),
      },
    } as never);
    const exp = Math.floor(Date.now() / 1000) + 1800;
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([
        historyTx({
          // A001: a distinct hash — the BTC part's completing
          // hash is consumed and cannot complete this invoice.
          hash: 'e4184fc596403b9d638783cf57adfe4c75c605f6356fbc91338530e9831e9e16',
          chain: 'eth',
          amountBaseUnits: '10000000000000000',
        }),
      ]) as never,
    );
    const second = await mount(
      `/pay?chain=eth&to=${ETH_ADDRESS}&amount=0.01&label=ETH%20payment&exp=${exp}&id=test-eth-1`,
    );
    try {
      expect(document.body.textContent).toContain('Paid');
      expect(document.body.textContent).toContain('1 confirmation');
      expect(document.body.textContent).not.toContain('1 confirmations');
    } finally {
      await second.cleanup();
    }
  });

  it('says what to do next when the check fails (S6-04)', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'History is not available for this chain yet.',
    } as never);
    const first = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain(
        "Ask the merchant for a new link on another network.",
      );
    } finally {
      await first.cleanup();
    }
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'HTTP 429',
    } as never);
    const second = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain(
        'Check your connection.',
      );
    } finally {
      await second.cleanup();
    }
  });

  it('disables Check again while a check is running, honestly (S6-04)', async () => {
    let resolveCheck: (value: unknown) => void = () => {};
    vi.mocked(getRecentActivity).mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveCheck = resolve as (value: unknown) => void;
        }) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      // Simplify: no Check again button on the happy path; the
      // checking state is announced, never a fake enabled button.
      expect(document.body.textContent).toContain('Checking');
      expect(
        Array.from(document.querySelectorAll('button')).find(
          (button) => button.textContent === 'Check again',
        ),
      ).toBeUndefined();
      await act(async () => {
        resolveCheck(okHistory([]));
        await vi.advanceTimersByTimeAsync(100);
      });
      expect(document.body.textContent).toContain('Checked just now');
    } finally {
      await cleanup();
    }
  });

  it('sandbox=detected shows the payment as detected, sandbox=confirmed completes the purchase (Deep Audit 2, D-F1)', async () => {
    // The legacy page used to ignore ?sandbox= entirely — the multi
    // page's fixture, mirrored here (dev only: the page gates it on
    // import.meta.env.DEV, so a live link can never fake a payment).
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const first = await mount(
      `/pay?chain=eth&to=${ETH_ADDRESS}&amount=0.01&label=ETH%20payment&exp=${exp}&id=test-eth-sandbox-1&sandbox=detected`,
    );
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).toContain("don't resend");
      // No network calls in sandbox mode.
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
      expect(vi.mocked(ensureAdapters)).not.toHaveBeenCalled();
    } finally {
      await first.cleanup();
    }
    const second = await mount(
      `/pay?chain=eth&to=${ETH_ADDRESS}&amount=0.01&label=ETH%20payment&exp=${exp}&id=test-eth-sandbox-2&sandbox=confirmed`,
    );
    try {
      expect(document.body.textContent).toContain('Paid');
      expect(document.body.textContent).toMatch(/Confirmed on-chain( on [^.]+)?\. Do not send more/);
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
    } finally {
      await second.cleanup();
    }
  });

  it('shows the pay-to address short until tapped, full on tap (Deep Audit 2, D-F17)', async () => {
    // The full address used to wrap mid-string and leave a 2-char
    // orphan line — short form now, full on tap.
    vi.mocked(getRecentActivity).mockResolvedValue(okHistory([]) as never);
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const { cleanup } = await mount(
      `/pay?chain=eth&to=${ETH_ADDRESS}&amount=0.01&label=ETH%20payment&exp=${exp}&id=test-eth-addr-1`,
    );
    try {
      const addressButton = [...document.querySelectorAll('button')].find((button) =>
        button.textContent?.includes('0x742d35…38f44e'),
      );
      expect(addressButton).not.toBeUndefined();
      expect(addressButton?.textContent).not.toContain(ETH_ADDRESS);
      await act(async () => {
        addressButton?.click();
      });
      // Simplify: pill copies the full address; full value stays
      // in the invoice / accessibility tree, not expanded inline.
      expect(addressButton?.getAttribute('aria-label')).toMatch(/Copy address|Copied|Copy failed/);
      expect(document.body.textContent).toContain(ETH_ADDRESS);
    } finally {
      await cleanup();
    }
  });

  it('D2: a failed check never stamps "Last checked" (S6-04 regression)', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'HTTP 429',
    } as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Not checked yet');
      expect(document.body.textContent).not.toContain('Checked just now');
      // The poller retries on its 3 s tick and still fails — the
      // stamp stays absent, it never claims a check happened.
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(document.body.textContent).toContain('Not checked yet');
      expect(document.body.textContent).not.toContain('Checked just now');
    } finally {
      await cleanup();
    }
  });

  it('B2: the deep scan finds a payment the 10-row shallow poll misses, once per run', async () => {
    // A6: verdicts now fetch for settling too; an unconfirmed
    // payment's verdict is included/not-eligible, not the default
    // confirmed mock.
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included', settlementEligible: false,
      confirmations: 1, reason: 'test: included',
    } as never);
    // The shallow poll sees nothing (busy address, payment below the
    // window); the deep scan returns the covering transfer, still
    // unconfirmed so the page keeps polling instead of going terminal.
    vi.mocked(getPaymentHistory).mockResolvedValue(
      okHistory([historyTx({ status: 'pending' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(vi.mocked(getPaymentHistory)).toHaveBeenCalledTimes(1);
      expect(vi.mocked(getPaymentHistory)).toHaveBeenCalledWith(
        'btc',
        BTC_GENESIS,
        '1000000',
      );
      // The deep scan answered the first check, so the shallow poll
      // did not run on mount.
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
      // Later ticks run the shallow poll, not another deep scan.
      const deepCalls = vi.mocked(getPaymentHistory).mock.calls.length;
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(vi.mocked(getPaymentHistory).mock.calls.length).toBe(deepCalls);
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith('btc', BTC_GENESIS, 10);
    } finally {
      await cleanup();
    }
  });

  it('B2: Check again re-runs the deep scan', async () => {
    // A6: verdicts now fetch for settling too; an unconfirmed
    // payment's verdict is included/not-eligible, not the default
    // confirmed mock.
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included', settlementEligible: false,
      confirmations: 1, reason: 'test: included',
    } as never);
    // A pending (unconfirmed) deep-found transfer keeps the page
    // non-terminal, so Check again stays available.
    vi.mocked(getPaymentHistory).mockResolvedValue(
      okHistory([historyTx({ status: 'pending' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(vi.mocked(getPaymentHistory)).toHaveBeenCalledTimes(1);
      const checkAgain = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check again',
      );
      await act(async () => {
        checkAgain?.click();
        await vi.advanceTimersByTimeAsync(100);
      });
      expect(vi.mocked(getPaymentHistory)).toHaveBeenCalledTimes(2);
    } finally {
      await cleanup();
    }
  });

  it('D4: a verdict demotion out of terminal re-arms auto-polling', async () => {
    // The payment reaches the amount, so the preliminary status is
    // completed (terminal — polling stops); the policy verdict then
    // comes back `included`, demoting the page to settling. Polling
    // must resume instead of dying at the momentary terminal flip.
    vi.mocked(getRecentActivity).mockResolvedValue(okHistory([historyTx()]) as never);
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included',
      settlementEligible: false,
      confirmations: 1,
      reason: 'test: included, not settled',
    } as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).not.toContain('StatusPaid');
      const callsAfterDemotion = vi.mocked(getRecentActivity).mock.calls.length;
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(vi.mocked(getRecentActivity).mock.calls.length).toBeGreaterThan(callsAfterDemotion);
    } finally {
      await cleanup();
    }
  });
});

describe('P1 payer layout (iter2)', () => {
  it('Total wording, status once, clean UI no warning box, copy labels visible', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('Total');
      expect(text).not.toContain('Amount due');
      expect(text).toContain('Payment summary');
      // Simplify: address pill + amount copy icon, no copy row,
      // no Download (.txt) button.
      expect(document.querySelector('button[aria-label^="Copy address"]')).not.toBeNull();
      expect(document.querySelector('button[aria-label="Copy amount"]')).not.toBeNull();
      expect(text).not.toContain('Download (.txt)');
      expect(text).toContain('Invoice');
      // Status pill once in the summary area: invoice card carries
      // no Status row and no second pill.
      expect(text).not.toContain('StatusWaiting');
      const qr = document.querySelector('[aria-label="Payment QR code"]');
      expect(document.querySelector('.pay-warning')).toBeNull();
      expect(qr?.textContent).toContain('BTC on Bitcoin');
    } finally {
      await cleanup();
    }
  });
});

describe('P2 QR update, reopen, expired-late (iter3, items 21-22)', () => {
  function qrAmountLabel(): string {
    return document.querySelector('[aria-label^="QR code to pay"]')?.getAttribute('aria-label') ?? '';
  }
  function walletHref(): string {
    const link = Array.from(document.querySelectorAll('a')).find(
      (a) => a.textContent === 'Open in wallet',
    );
    return link?.getAttribute('href') ?? '';
  }

  it('QR and Open-in-wallet amount drop after every partial, then QR comes down when paid', async () => {
    let txs: Record<string, unknown>[] = [];
    vi.mocked(getRecentActivity).mockImplementation(async () => okHistory(txs) as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Waiting');
      expect(qrAmountLabel()).toContain('0.01 BTC');
      expect(walletHref()).toContain('0.01');

      txs = [historyTx({ hash: 'p2-a', amountBaseUnits: '400000' })];
      await act(async () => { await vi.advanceTimersByTimeAsync(3_100); });
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).toContain('Still to send');
      expect(qrAmountLabel()).toContain('0.006 BTC');
      expect(qrAmountLabel()).not.toContain('0.01 BTC');
      expect(walletHref()).toContain('0.006');
      expect(walletHref()).not.toContain('amount=0.01');

      txs = [
        historyTx({ hash: 'p2-a', amountBaseUnits: '400000' }),
        historyTx({ hash: 'p2-b', amountBaseUnits: '400000', timestamp: Date.now() - 30_000 }),
      ];
      await act(async () => { await vi.advanceTimersByTimeAsync(3_100); });
      expect(qrAmountLabel()).toContain('0.002 BTC');
      expect(walletHref()).toContain('0.002');

      txs = [
        historyTx({ hash: 'p2-a', amountBaseUnits: '400000' }),
        historyTx({ hash: 'p2-b', amountBaseUnits: '400000', timestamp: Date.now() - 30_000 }),
        historyTx({ hash: 'p2-c', amountBaseUnits: '200000', timestamp: Date.now() - 10_000 }),
      ];
      await act(async () => { await vi.advanceTimersByTimeAsync(3_100); });
      expect(document.body.textContent).toContain('Paid');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('payment received while the page was closed shows Paid on reopen, no QR', async () => {
    const first = await mount(btcLink());
    expect(document.body.textContent).toContain('Waiting');
    await first.cleanup();
    vi.mocked(getRecentActivity).mockResolvedValue(okHistory([historyTx()]) as never);
    const second = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Paid');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await second.cleanup();
    }
  });

  it('reopening mid-partial restores Partially paid with the remainder QR', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ hash: 'p2-d', amountBaseUnits: '400000' })]) as never,
    );
    const first = await mount(btcLink());
    expect(document.body.textContent).toContain('Partially paid');
    await first.cleanup();
    const second = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Partially paid');
      expect(qrAmountLabel()).toContain('0.006 BTC');
      expect(walletHref()).toContain('0.006');
    } finally {
      await second.cleanup();
    }
  });

  it('expired link paid in full late reads Paid (after expiry), merchant must confirm', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ hash: 'p2-e', timestamp: Date.now() })]) as never,
    );
    const { cleanup } = await mount(btcLink(-60));
    try {
      expect(document.body.textContent).toContain('Paid (after expiry)');
      expect(document.body.textContent).toContain('merchant must confirm');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('expired link part-paid late says including after expiry, no QR', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ hash: 'p2-f', amountBaseUnits: '400000', timestamp: Date.now() })]) as never,
    );
    const { cleanup } = await mount(btcLink(-60));
    try {
      expect(document.body.textContent).toContain('Expired');
      expect(document.body.textContent).toContain('including after expiry');
      expect(document.body.textContent).not.toContain('arrived before expiry');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });
});

describe('P2 long strings, extreme amounts, a11y (iter4, items 23-25)', () => {
  function ethLink(extra: string): string {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    return `/pay?chain=eth&to=${ETH_ADDRESS}&exp=${exp}&id=iter4-page&${extra}`;
  }

  it('long merchant, label and reference render in full; reference chip wraps', async () => {
    const name = 'The Very Long Named Merchant Trading Company Limited 42';
    const ref = 'R'.repeat(64);
    const label = 'L'.repeat(80);
    const { cleanup } = await mount(
      ethLink(
        `amount=0.01&label=${label}&name=${encodeURIComponent(name)}&ref=${ref}`,
      ),
    );
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain(name);
      expect(text).toContain(ref);
      expect(text).toContain(label);
      const chip = Array.from(document.querySelectorAll('span')).find(
        (span) => span.textContent === `Ref ${ref}`,
      );
      expect(chip?.className).toContain('[overflow-wrap:anywhere]');
      expect(chip?.className).toContain('max-w-[220px]');
      // One live region: pill announces, summary heading does not repeat.
      expect(
        document.querySelector('[aria-live="polite"]')?.textContent,
      ).toContain('Waiting');
      expect(
        document
          .querySelector('#pay-status-heading')
          ?.getAttribute('aria-live'),
      ).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('very large amount: headline grouped, QR label exact', async () => {
    const { cleanup } = await mount(
      ethLink('amount=123456789.123456789123456789&label=Huge'),
    );
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('123,456,789');
      const qr = document.querySelector('[aria-label^="QR code to pay"]');
      expect(qr?.getAttribute('aria-label')).toContain(
        '123,456,789.123456789123456789 ETH',
      );
    } finally {
      await cleanup();
    }
  });

  it('1 wei amount reads exact in headline and QR label', async () => {
    const { cleanup } = await mount(
      ethLink('amount=0.000000000000000001&label=Tiny'),
    );
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('0.000000000000000001 ETH');
      const qr = document.querySelector('[aria-label^="QR code to pay"]');
      expect(qr?.getAttribute('aria-label')).toContain(
        '0.000000000000000001 ETH',
      );
    } finally {
      await cleanup();
    }
  });

  it('tiny partial: progressbar speaks less than 1%, amounts exact', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ hash: 'iter4-tiny', amountBaseUnits: '1' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('Partially paid');
      expect(text).toContain('0.00000001 BTC of 0.01 BTC received');
      expect(text).toContain('0.00000001 BTC');
      expect(text).toContain('0.00999999 BTC');
      const bar = document.querySelector('[role="progressbar"]');
      expect(bar?.getAttribute('aria-valuetext')).toBe('<0.1% received');
      expect(bar?.getAttribute('aria-valuenow')).toBe('0');
    } finally {
      await cleanup();
    }
  });

  it('failed payment alert uses AA error text, not coral destructive', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([
        historyTx({ hash: 'iter4-failed', status: 'failed' }),
      ]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      const alert = Array.from(document.querySelectorAll('[role="alert"]')).find(
        (node) => node.textContent?.includes('payment attempt'),
      );
      expect(alert).toBeDefined();
      expect(alert?.className).toContain('text-error-text');
      expect(alert?.className).not.toContain('text-destructive');
    } finally {
      await cleanup();
    }
  });

  it('expired part-paid copy invoice states Paid, Remaining and Expired', async () => {
    const writeText = vi.fn(async (_text: string) => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([
        historyTx({
          hash: 'iter4-expired-partial',
          amountBaseUnits: '400000',
          timestamp: Date.now(),
        }),
      ]) as never,
    );
    const { cleanup } = await mount(btcLink(-60));
    try {
      expect(document.body.textContent).toContain('Expired');
      const copy = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Copy invoice',
      );
      await act(async () => {
        copy?.click();
        await vi.advanceTimersByTimeAsync(10);
      });
      expect(writeText).toHaveBeenCalledTimes(1);
      const copied = writeText.mock.calls[0]?.[0] ?? '';
      expect(copied).toContain('Status: Expired');
      expect(copied).toContain('Paid: 0.004 BTC');
      expect(copied).toContain('Remaining: 0.006 BTC');
      expect(copied).toContain('Total: 0.01 BTC');
      // Print portal agrees with the copied text.
      const printed =
        document.body.querySelector('.bawa-print-invoice')?.textContent ?? '';
      expect(printed).toContain('Expired');
      expect(printed).toContain('Remaining');
      expect(printed).toContain('0.006 BTC');
    } finally {
      await cleanup();
    }
  });

  it('address toggle and technical summary are keyboard focusable', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      const toggle = document.querySelector<HTMLButtonElement>(
        'button[aria-expanded]',
      );
      expect(toggle).not.toBeNull();
      toggle?.focus();
      expect(document.activeElement).toBe(toggle);
      // B-15/B-22: payer invoice starts collapsed behind a
      // focusable Show toggle; no permanent Technical details
      // disclosure duplicating the address.
      expect(document.body.textContent).not.toContain('Technical details');
      const showInvoice = Array.from(document.querySelectorAll('button')).find(
        (button) => button.getAttribute('aria-label') === 'Show invoice details',
      );
      expect(showInvoice).toBeDefined();
      showInvoice?.focus();
      expect(document.activeElement).toBe(showInvoice);
    } finally {
      await cleanup();
    }
  });
});

describe('A2/B-01 watcher integrity (iter7)', () => {
  it('B-01: no QR before the first check settles, checking state instead', async () => {
    let resolveCheck: (value: unknown) => void = () => undefined;
    vi.mocked(getRecentActivity).mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveCheck = resolve as (value: unknown) => void;
        }) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      // First check still in flight: no scannable code, no
      // open-in-wallet, an honest checking state.
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(document.body.textContent).toContain('Checking payment status');
      expect(document.body.textContent).toContain("don't pay again");
      await act(async () => {
        resolveCheck(okHistory([]));
        await vi.advanceTimersByTimeAsync(100);
      });
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(document.body.textContent).toContain('Scan to pay');
    } finally {
      await cleanup();
    }
  });

  it('iter17: a hung first check settles at the deadline, QR + last-known, late success clears', async () => {
    let resolveCheck: (value: unknown) => void = () => undefined;
    vi.mocked(getRecentActivity).mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveCheck = resolve as (value: unknown) => void;
        }) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      await act(async () => {
        await vi.advanceTimersByTimeAsync(20_000);
      });
      // Deadline: gate settles as a failed check, not a blank wait.
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(document.body.textContent).toContain("Couldn't check");
      expect(document.body.textContent).toContain('last known');
      await act(async () => {
        resolveCheck(okHistory([]));
        await vi.advanceTimersByTimeAsync(100);
      });
      expect(document.body.textContent).not.toContain("Couldn't check");
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('A2: a transient watch error keeps a partial payment and its remainder QR', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '665600' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).toContain('Remaining0.003344 BTC');
      // Next poll fails (429): the known partial must not blank
      // back to Waiting with the full-amount QR.
      vi.mocked(getRecentActivity).mockResolvedValue({
        status: 'unavailable',
        reason: 'HTTP 429',
      } as never);
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).toContain('Remaining0.003344 BTC');
      expect(document.body.textContent).toContain("Couldn't check");
      expect(document.body.textContent).toContain('last known');
      const qr = document.querySelector('[aria-label^="QR code to pay"]');
      expect(qr?.getAttribute('aria-label')).toContain('0.003344 BTC');
      // Recovery: the next good read clears the error, same state.
      vi.mocked(getRecentActivity).mockResolvedValue(
        okHistory([historyTx({ amountBaseUnits: '665600' })]) as never,
      );
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).not.toContain("Couldn't check");
    } finally {
      await cleanup();
    }
  });

  it('A2: a transient error keeps a detected payment detected, no QR', async () => {
    // A6: verdicts now fetch for settling too; an unconfirmed
    // payment's verdict is included/not-eligible, not the default
    // confirmed mock.
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included', settlementEligible: false,
      confirmations: 1, reason: 'test: included',
    } as never);
    // Completed is terminal (polling stops, no Check again), so the
    // reachable demotion is settling -> error -> Waiting + QR.
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ status: 'pending' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      vi.mocked(getRecentActivity).mockResolvedValue({
        status: 'unavailable',
        reason: 'HTTP 429',
      } as never);
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).toContain("don't resend");
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });
});

describe('iter8 A1/A6/B-02/B-03/B-05', () => {
  function link(chain: string, to: string, amount: string): string {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    return `/pay?chain=${chain}&to=${to}&amount=${amount}&label=Test&exp=${exp}&id=iter8-page`;
  }
  function mockClipboard() {
    const writeText = vi.fn(async (_text: string) => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText }, configurable: true,
    });
    return writeText;
  }
  async function clickCopyAmount() {
    const copy = Array.from(document.querySelectorAll('button')).find(
      (button) => button.getAttribute('aria-label') === 'Copy amount',
    );
    await act(async () => {
      copy?.click();
      await vi.advanceTimersByTimeAsync(10);
    });
  }

  it('A1: >=1000 amount — headline grouped, Copy amount and Open URI ungrouped', async () => {
    const writeText = mockClipboard();
    const { cleanup } = await mount(link('eth', ETH_ADDRESS, '1000.5'));
    try {
      expect(document.body.textContent).toContain('1,000.5');
      const open = Array.from(document.querySelectorAll('a')).find(
        (a) => a.textContent === 'Open in wallet',
      );
      expect(open?.getAttribute('href')).toContain('value=1000500000000000000000');
      await clickCopyAmount();
      expect(writeText.mock.calls[0]?.[0]).toBe('1000.5');
    } finally { await cleanup(); }
  });

  it('A1: DOGE BIP-21 URI amount ungrouped; TRX copy amount ungrouped', async () => {
    const writeText = mockClipboard();
    const doge = await mount(link('doge', 'DU5VEHzdNfQWUnonpHkXVchYqi1mqC3S8K', '1000.5'));
    try {
      const open = Array.from(document.querySelectorAll('a')).find(
        (a) => a.textContent === 'Open in wallet',
      );
      expect(open?.getAttribute('href')).toContain('amount=1000.5');
      expect(open?.getAttribute('href')).not.toContain('1%2C000');
    } finally { await doge.cleanup(); }
    const trx = await mount(link('trx', 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', '1000.5'));
    try {
      await clickCopyAmount();
      expect(writeText.mock.calls.at(-1)?.[0]).toBe('1000.5');
    } finally { await trx.cleanup(); }
  });

  it('A6: verdict is fetched for a partial; a reverted partial is uncredited', async () => {
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'reverted', settlementEligible: false,
      confirmations: 0, reason: 'test: reverted',
    } as never);
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '665600' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(vi.mocked(fetchPaymentChainView)).toHaveBeenCalled();
      const text = document.body.textContent ?? '';
      expect(text).not.toContain('Partially paid');
      expect(text).toContain('1 payment attempt failed');
      expect(text).toContain('network fee may still have');
    } finally { await cleanup(); }
  });

  it('A6: pending partial names that Remaining assumes confirmation', async () => {
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included', settlementEligible: false,
      confirmations: 1, reason: 'test: included',
    } as never);
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '665600', status: 'pending' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('Partially paid');
      expect(text).toContain('still confirming');
    } finally { await cleanup(); }
  });

  it('B-05: address pill copies; no Show/Hide toggle (simplify)', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      const pill = document.querySelector('button[aria-label^="Copy address"]');
      expect(pill).not.toBeNull();
      expect(document.body.textContent).not.toContain('Show');
      expect(document.body.textContent).toContain(BTC_GENESIS);
    } finally { await cleanup(); }
  });

  it('B-03: focus moves to the summary heading when the QR card unmounts', async () => {
    // A6: verdicts now fetch for settling too; an unconfirmed
    // payment's verdict is included/not-eligible, not the default
    // confirmed mock.
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included', settlementEligible: false,
      confirmations: 1, reason: 'test: included',
    } as never);
    const { cleanup } = await mount(btcLink());
    try {
      const open = Array.from(document.querySelectorAll('a')).find(
        (a) => a.textContent === 'Open in wallet',
      ) as HTMLAnchorElement | undefined;
      open?.focus();
      expect(document.activeElement).toBe(open);
      vi.mocked(getRecentActivity).mockResolvedValue(
        okHistory([historyTx({ status: 'pending' })]) as never,
      );
      await act(async () => { await vi.advanceTimersByTimeAsync(3_000); });
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.activeElement?.id).toBe('pay-status-heading');
    } finally { await cleanup(); }
  });

  it('B-03: loading into a partial does not grab focus', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '665600' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.activeElement).toBe(document.body);
    } finally { await cleanup(); }
  });

  it('B-02: waiting pauses at 60s with a plain sentence, not "updates itself"', async () => {
    const { cleanup } = await mount(btcLink());
    try {
      await act(async () => { await vi.advanceTimersByTimeAsync(63_000); });
      const text = document.body.textContent ?? '';
      expect(text).toContain('Auto-checking paused — use Check again');
      expect(text).not.toContain('updates itself');
    } finally { await cleanup(); }
  });

  it('B-02: part-paid keeps auto-checking past 60s', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ amountBaseUnits: '665600' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Partially paid');
      await act(async () => { await vi.advanceTimersByTimeAsync(120_000); });
      const text = document.body.textContent ?? '';
      expect(text).toContain('Partially paid');
      expect(text).not.toContain('Auto-checking paused');
    } finally { await cleanup(); }
  });
});

describe('iter9 A5/B-04 (preview)', () => {
  const solBalance = (valueBaseUnits: string) => ({
    status: 'ok',
    data: {
      chain: 'sol', address: SOL_ADDRESS, networkId: 'test',
      valueBaseUnits, decimals: 6, source: 'test',
      fetchedAt: Date.now(),
    },
    source: 'test', fetchedAt: Date.now(),
  }) as never;
  const solLink = () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    return `/pay?chain=sol&to=${SOL_ADDRESS}&amount=25&token=${USDC_SOL}` +
      `&dec=6&sym=USDC&label=SOL%20USDC%20payment&exp=${exp}&id=iter9-a5`;
  };

  it('A5: merchant collecting a detected balance-watch invoice keeps Detected, no QR', async () => {
    vi.mocked(fetchTokenBalance).mockResolvedValue(solBalance('25000000'));
    const { cleanup } = await mount(solLink());
    try {
      expect(document.body.textContent).toContain('Detected — verify on-chain');
      // Merchant sweeps: balance drops to zero, page re-polls.
      // The peak latch keeps the detection standing (never Paid).
      vi.mocked(fetchTokenBalance).mockResolvedValue(solBalance('0'));
      await act(async () => {
        await vi.advanceTimersByTimeAsync(10_000);
      });
      expect(document.body.textContent).toContain('Detected — verify on-chain');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('A5: a swept partial keeps its received floor', async () => {
    vi.mocked(fetchTokenBalance).mockResolvedValue(solBalance('10000000'));
    const { cleanup } = await mount(solLink());
    try {
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).toContain('15 USDC');
      vi.mocked(fetchTokenBalance).mockResolvedValue(solBalance('0'));
      await act(async () => {
        await vi.advanceTimersByTimeAsync(10_000);
      });
      expect(document.body.textContent).toContain('Partially paid');
      expect(document.body.textContent).toContain('15 USDC');
    } finally {
      await cleanup();
    }
  });

  it('B-04 clean UI: no network warning box; merchant line under header', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const link = `/pay?chain=eth&to=${ETH_ADDRESS}&amount=0.01` +
      `&label=Sample%20mug&name=Test%20Merchant&exp=${exp}&id=iter9-b04`;
    const { cleanup } = await mount(link);
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('Not verified');
      // Clean UI (owner 2026-12-24): no warning boxes displayed;
      // network safety logic stays behind the scenes.
      expect(document.querySelector('.pay-warning')).toBeNull();
      expect(text).toContain('Open in wallet');
    } finally {
      await cleanup();
    }
  });
});

describe('iter10 B-11/B-12 (preview)', () => {
  it('B-11: TRON QR names Bawa Send, with an Open Bawa Send primary action', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const { cleanup } = await mount(
      `/pay?chain=trx&to=TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t&amount=10&label=Test&exp=${exp}&id=iter10-b11`,
    );
    try {
      const text = document.body.textContent ?? '';
      expect(text).toContain('Scan to open Bawa Send');
      expect(text).toContain('has no wallet payment code');
      expect(text).toContain('copy the amount and address');
      const open = Array.from(document.querySelectorAll('a')).find(
        (a) => a.textContent === 'Open Bawa Send',
      );
      expect(open?.getAttribute('href')).toContain('/send?');
      expect(
        Array.from(document.querySelectorAll('a')).some(
          (a) => a.textContent === 'Open in wallet',
        ),
      ).toBe(false);
      const qr = document.querySelector('svg[aria-label*="Bawa Send"]');
      expect(qr).not.toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('B-12: expiry shows absolute time and warns under a minute', async () => {
    const exp = Math.floor(Date.now() / 1000) + 45;
    const { cleanup } = await mount(
      `/pay?chain=eth&to=${ETH_ADDRESS}&amount=0.01&label=Test&exp=${exp}&id=iter10-b12`,
    );
    try {
      const text = document.body.textContent ?? '';
      expect(text).toMatch(/Expires in 0:\d\d \(at \d\d:\d\d\)/);
      expect(text).toContain('Less than a minute left');
    } finally {
      await cleanup();
    }
  });
});
