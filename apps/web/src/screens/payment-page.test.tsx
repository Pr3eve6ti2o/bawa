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
  getRecentActivity,
  getRecentTokenActivity,
  lookupTransaction,
} from '../wallet/tracker';
import { fetchTokenBalance } from '../wallet/adapters/token-balances';

vi.mock('../state/ensure-adapters', () => ({
  ensureAdapters: vi.fn(async () => ({})),
}));

vi.mock('../wallet/tracker', () => ({
  getRecentActivity: vi.fn(),
  getRecentTokenActivity: vi.fn(),
  lookupTransaction: vi.fn(),
}));

vi.mock('../wallet/adapters/token-balances', () => ({
  fetchTokenBalance: vi.fn(),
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
  vi.useFakeTimers();
  vi.mocked(ensureAdapters).mockResolvedValue({} as never);
  vi.mocked(getRecentActivity).mockResolvedValue(okHistory([]) as never);
  vi.mocked(getRecentTokenActivity).mockResolvedValue(okHistory([]) as never);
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
      expect(document.body.textContent).toContain("This payment link isn't valid");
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
      expect(document.body.textContent).toContain('Waiting for payment');
      expect(document.body.textContent).toContain('Expires in');
      expect(document.body.textContent).toContain('Bawa never holds funds');
      expect(document.body.textContent).toContain('Pay on Bitcoin only');
      expect(document.body.textContent).toContain('Copy');
      expect(
        document.querySelector('button[aria-label="Copy address"]'),
      ).not.toBeNull();
      expect(document.body.textContent).toContain('Check again');
      expect(document.querySelector('svg')).not.toBeNull();
      // While the payment is still wanted, the QR + address are shown.
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith('btc', BTC_GENESIS, 10);
    } finally {
      await cleanup();
    }
  });

  it('shows completed with confirmations once the exact payment confirms', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(okHistory([historyTx()]) as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Payment received');
      expect(document.body.textContent).toContain('6 confirmations');
      expect(document.body.textContent).toContain('Block');
      // Final state: the QR + address come down, with "do not send more".
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(document.body.textContent).toContain('Do not send more to this address');
      // The explorer link for the completing transaction is a 44px target.
      const explorerLink = document.querySelector('a[href="https://example.invalid/tx/abc"]');
      expect(explorerLink?.classList.contains('min-h-11')).toBe(true);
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
      expect(document.body.textContent).toContain('Partial payment received');
      expect(document.body.textContent).toContain('Send the remaining');
      expect(document.body.textContent).toContain('0.006 BTC (600000)');
      // Partial still wants the rest: the QR + address stay up.
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('shows settling while the exact payment is unconfirmed', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([historyTx({ status: 'pending' })]) as never,
    );
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain('Payment detected');
      expect(document.body.textContent).toContain('do not send it again');
      // Seen but unconfirmed: the QR + address come down so the payer
      // cannot pay twice while the first payment settles.
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('shows expired once the link passes its expiry unpaid', async () => {
    const { cleanup } = await mount(btcLink(-60));
    try {
      expect(document.body.textContent).toContain('This link has expired');
      expect(document.body.textContent).toContain('Ask the merchant for a new link');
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
      expect(document.body.textContent).toContain('Do not send more to this address');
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
      expect(document.body.textContent).toContain('Auto-check paused after 60 s');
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
      expect(document.body.textContent).toContain('Payment received');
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

  it('watches SPL token payments through the confirmed token balance', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const link =
      `/pay?chain=sol&to=${SOL_ADDRESS}&amount=25&token=${USDC_SOL}` +
      `&dec=6&sym=USDC&label=SOL%20USDC%20payment&exp=${exp}&id=test-3`;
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
      expect(document.body.textContent).toContain('Payment received');
      // Balance-watched completion is final too: no QR, no second payment.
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

  it('links the address on the explorer when the balance watch completes (1B-F36)', async () => {
    const exp = Math.floor(Date.now() / 1000) + 1800;
    const link =
      `/pay?chain=sol&to=${SOL_ADDRESS}&amount=25&token=${USDC_SOL}` +
      `&dec=6&sym=USDC&label=SOL%20USDC%20payment&exp=${exp}&id=test-3`;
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
      expect(document.body.textContent).toContain('Payment received');
      // The balance watch has no transaction hash, so there is no
      // transaction link — the address itself must link out.
      const explorerLink = document.body.querySelector(
        `a[href="https://explorer.solana.com/address/${SOL_ADDRESS}"]`,
      );
      expect(explorerLink).not.toBeNull();
      expect(explorerLink?.textContent).toBe('explorer');
    } finally {
      await cleanup();
    }
  });

  it('says so when the watcher cannot check this network', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'No history adapter is available for this chain.',
    } as never);
    const { cleanup } = await mount(btcLink());
    try {
      expect(document.body.textContent).toContain("Couldn't check the payment right now");
      // The page still shows the payment itself.
      expect(document.body.textContent).toContain('0.01 BTC');
      expect(document.body.textContent).toContain('Waiting for payment');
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
        "Couldn't check the payment right now",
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
});
