// @vitest-environment jsdom
// S6 (UI/UX REDO 2): the multi-token payer page. Adapters, tracker
// and price feeds are mocked; link parsing, option resolution, price
// conversion, the status machine and the rendering are real. Fixture
// addresses and amounts only; no key value is ever logged or printed.
// Fake timers control the 3 s poll and the 1 s countdown.
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { PaymentPageScreen } from './payment-page';
import { ensureAdapters, ensureDevnetAdapters } from '../state/ensure-adapters';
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
import { buildMultiPaymentPageLink, type PaymentPageMultiParams } from '../wallet/payment-pages';
import { encodeBtcBech32 } from '../wallet/devnet';
import { formatPaymentRate } from './payment-page-multi';

vi.mock('../state/ensure-adapters', () => ({
  ensureAdapters: vi.fn(async () => ({})),
  ensureDevnetAdapters: vi.fn(async () => ({})),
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

function freshQuote(usdPrice: string) {
  const now = Date.now();
  return {
    status: 'fresh',
    quote: { usdPrice, providerUpdatedAtMs: now, fetchedAtMs: now },
  };
}

// Module state for the price mock above (default ETH $2500, as the
// other tests assume). One test reprices ETH to prove the row trim.
let ethUsdPrice = '2500';

vi.mock('../wallet/prices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/prices')>();
  return {
    ...actual,
    usePrices: () => ({
      state: {
        status: 'idle',
        entries: {
          // ethUsdPrice is module state so one test can price ETH at
          // a rate that converts to a long fraction (S6-08 trim test).
          eth: freshQuote(ethUsdPrice),
          sol: freshQuote('100'),
        },
      },
      refresh: vi.fn(),
    }),
  };
});

vi.mock('../wallet/token-prices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/token-prices')>();
  return {
    ...actual,
    useTokenPrices: () => ({
      state: {
        status: 'idle',
        // tokenKey('eth', USDC) = 'eth:<lowercase contract>' — inlined
        // so the hoisted mock factory never touches an import.
        entries: {
          'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48': freshQuote('1'),
        },
      },
      refresh: vi.fn(),
    }),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// Public fixture addresses — never a real wallet.
const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const USDC_ETH = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const SOL_ADDRESS = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';

function multiParams(
  overrides: Partial<PaymentPageMultiParams> = {},
): PaymentPageMultiParams {
  return {
    id: 'test-multi-1',
    label: 'Test multi payment',
    expiresAtMs: Date.now() + 30 * 60_000,
    createdAtMs: Date.now(),
    net: 'mainnet',
    priceAmount: '25',
    priceChain: 'eth',
    priceTokenContract: USDC_ETH,
    priceTokenDecimals: 6,
    priceTokenSymbol: 'USDC',
    mode: 'specific',
    chains: ['eth', 'sol'],
    options: [
      { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
      { chain: 'eth', tokenSymbol: 'ETH' },
      { chain: 'sol', tokenSymbol: 'SOL' },
    ],
    addresses: { evm: ETH_ADDRESS, sol: SOL_ADDRESS },
    ...overrides,
  };
}

function multiLink(params: PaymentPageMultiParams, extra = ''): string {
  const link = buildMultiPaymentPageLink('http://localhost', params);
  const search = new URL(link).search;
  return `/pay${search}${extra}`;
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

async function selectToken(labelPart: string): Promise<void> {
  await act(async () => {
    const radio = document.querySelector<HTMLInputElement>(
      `input[aria-label*="${labelPart}"]`,
    );
    radio?.click();
    await vi.advanceTimersByTimeAsync(100);
  });
  await act(async () => {
    await vi.advanceTimersByTimeAsync(100);
  });
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.mocked(ensureAdapters).mockResolvedValue({} as never);
  vi.mocked(ensureDevnetAdapters).mockResolvedValue({} as never);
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
    confirmations: 12,
    reason: 'test: confirmed',
  } as never);
  vi.mocked(lookupTransaction).mockResolvedValue({
    status: 'ok',
    data: {
      hash: 'abc',
      chain: 'eth',
      networkId: 'test',
      status: 'confirmed',
      statusLabel: 'Confirmed',
      confirmations: 12,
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

describe('multi-token payer page', () => {
  it('lists the allowed tokens per chain with live-converted amounts', async () => {
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      expect(document.body.textContent).toContain('Test multi payment');
      expect(document.body.textContent).toContain('25 USDC');
      expect(document.body.textContent).toContain('Pay with');
      // ETH is a distinct row per chain — the Ethereum ETH row and
      // the Solana SOL row are separate labelled radios.
      expect(
        document.querySelector('input[aria-label="ETH · Ethereum"]'),
      ).not.toBeNull();
      expect(
        document.querySelector('input[aria-label="SOL · Solana"]'),
      ).not.toBeNull();
      // The pricing option is exact; the others convert live:
      // 25 USDC ($1) = 0.01 ETH ($2500) and 0.25 SOL ($100).
      expect(document.body.textContent).toContain('25 USDC');
      expect(document.body.textContent).toContain('0.01 ETH');
      expect(document.body.textContent).toContain('0.25 SOL');
      // Nothing is watched before a token is picked: no QR yet.
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('trims a converted row amount to 6 decimals with ≈, never the pricing row', async () => {
    // At ETH $1621.50, 25 USDC converts to 0.015417823… ETH — the
    // live-preview case (18 fraction digits in the row). The row shows
    // the trimmed ≈ form; the pricing row (25 USDC, exact) never gains
    // a ≈, and the full fraction never appears.
    ethUsdPrice = '1621.5';
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      expect(document.body.textContent).toContain('≈ 0.015417 ETH');
      expect(document.body.textContent).not.toContain('0.015417823');
      expect(document.body.textContent).toContain('25 USDC');
      expect(document.body.textContent).not.toContain('≈ 25 USDC');
    } finally {
      await cleanup();
      ethUsdPrice = '2500';
    }
  });

  it('shows the QR + address after a token is picked, and watches it', async () => {
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(document.body.textContent).toContain('Waiting for payment');
      expect(document.body.textContent).toContain('1 USDC ≈ 0.0004 ETH');
      expect(document.body.textContent).toContain('Change token');
      expect(document.body.textContent).toContain('Ethereum only');
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'eth',
        ETH_ADDRESS,
        10,
        { devnet: false },
      );
    } finally {
      await cleanup();
    }
  });

  it('auto-selects the only option, so the QR shows at once', async () => {
    const params = multiParams({
      chains: ['eth'],
      options: [{ chain: 'eth', tokenSymbol: 'ETH' }],
      priceAmount: '0.01',
      priceChain: 'eth',
      priceTokenContract: undefined,
      priceTokenDecimals: undefined,
      priceTokenSymbol: undefined,
    });
    const { cleanup } = await mount(multiLink(params));
    try {
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(document.body.textContent).toContain('0.01 ETH');
    } finally {
      await cleanup();
    }
  });

  it('says so when no token on the page can be checked', async () => {
    // opBNB is the unpayable EVM example now — BSC joined the
    // payable set 2026-12-04 (allowlist lane), so it no longer
    // proves the unpayable path.
    const search =
      '?mode=multi&price=1&pchain=opbnb&label=Unpayable&exp=9999999999&id=test-opbnb' +
      '&opt=opbnb|BNB||' +
      `&aevm=${ETH_ADDRESS}`;
    const { cleanup } = await mount(`/pay${search}`);
    try {
      expect(document.body.textContent).toContain("This page can't be paid");
      expect(document.body.textContent).toContain('Ask the merchant for a new link.');
    } finally {
      await cleanup();
    }
  });

  it('names unpayable tokens instead of listing them', async () => {
    // Hand-built: the builder refuses unpayable chains, but a link
    // shared before a chain lost its history must still parse —
    // the unpayable option is dropped at resolve time, not at parse.
    // opBNB is the unpayable example now — BSC joined the payable
    // set 2026-12-04 (allowlist lane).
    const search =
      '?mode=multi&price=25&pchain=eth' +
      `&ptoken=${USDC_ETH}&pdec=6&psym=USDC` +
      `&opt=eth|USDC|${USDC_ETH}|6&opt=opbnb|BNB||` +
      `&aevm=${ETH_ADDRESS}&label=Test%20multi%20payment&exp=9999999999&id=test-multi-1`;
    const { cleanup } = await mount(`/pay${search}`);
    try {
      expect(document.body.textContent).toContain(
        "1 token unavailable",
      );
      expect(document.querySelector('input[aria-label*="BNB"]')).toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('lists BSC and Base options now that both are payable (allowlist lane 2026-12-04)', async () => {
    // BSC (NodeReal) and Base (Ankr Advanced API) joined the payable
    // set 2026-12-04 — the payer page lists them and watches them
    // like any other payable chain. Previously both were the
    // unpayable examples in the two tests above. The price is in
    // USDC (mocked), so the BNB/ETH rows convert live; the watch
    // itself is the mocked tracker.
    const params = multiParams({
      chains: ['bsc', 'base'],
      options: [
        { chain: 'bsc', tokenSymbol: 'BNB' },
        { chain: 'base', tokenSymbol: 'ETH' },
      ],
      // The pricing token must be one of the allowed tokens: price
      // in native BNB on BSC (the BSC row is then exact; the Base
      // ETH row converts live and shows "Price unavailable" for the
      // amount when the feed has no BNB price — the radio still
      // renders, which is what this test asserts).
      priceAmount: '1',
      priceChain: 'bsc',
      priceTokenContract: undefined,
      priceTokenDecimals: undefined,
      priceTokenSymbol: undefined,
    });
    const { cleanup } = await mount(multiLink(params));
    try {
      // Substring match: the Base row's converted amount needs a BNB
      // price the mock does not provide, so its label gains the
      // " · Price unavailable" suffix — the radio still renders.
      expect(
        document.querySelector('input[aria-label*="BNB · BNB Smart Chain"]'),
      ).not.toBeNull();
      expect(
        document.querySelector('input[aria-label*="ETH · Base"]'),
      ).not.toBeNull();
      // Picking the BSC option starts the watch for BSC.
      await selectToken('BNB · BNB Smart Chain');
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(document.body.textContent).toContain('Waiting for payment');
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'bsc',
        ETH_ADDRESS,
        10,
        { devnet: false },
      );
    } finally {
      await cleanup();
    }
  });

  it('sandbox=detected shows the payment as detected, sandbox=confirmed completes the purchase', async () => {
    const first = await mount(multiLink(multiParams(), '&sandbox=detected'));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).toContain("don't resend");
      // No network calls in sandbox mode.
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
      expect(vi.mocked(ensureAdapters)).not.toHaveBeenCalled();
    } finally {
      await first.cleanup();
    }
    const second = await mount(multiLink(multiParams(), '&sandbox=confirmed'));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.body.textContent).toContain('Payment received');
      expect(document.body.textContent).toContain('Paid 0.01 ETH on Ethereum');
      expect(document.body.textContent).toContain('Do not send more to this address');
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
    } finally {
      await second.cleanup();
    }
  });

  it('labels a devnet page as a test page and watches Sepolia (S6-06)', async () => {
    const tbAddress = encodeBtcBech32('tb', 0, Array(20).fill(7));
    const params: PaymentPageMultiParams = {
      id: 'test-multi-devnet',
      label: 'Devnet test payment',
      expiresAtMs: Date.now() + 30 * 60_000,
      createdAtMs: Date.now(),
      net: 'devnet',
      priceAmount: '0.001',
      priceChain: 'btc',
      mode: 'specific',
      chains: ['btc'],
      options: [{ chain: 'btc', tokenSymbol: 'BTC' }],
      addresses: { btc: tbAddress },
    };
    const { cleanup } = await mount(multiLink(params));
    try {
      expect(document.body.textContent).toContain('Devnet — test funds only');
      expect(document.body.textContent).toContain('Test payment');
      // One option: auto-selected, QR up, devnet watch.
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(vi.mocked(ensureDevnetAdapters)).toHaveBeenCalled();
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'btc',
        tbAddress,
        10,
        { devnet: true },
      );
    } finally {
      await cleanup();
    }
  });

  it('choosing a different token restarts the watch for the new option', async () => {
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      await act(async () => {
        const button = Array.from(document.querySelectorAll('button')).find(
          (item) => item.textContent === 'Change token',
        );
        button?.click();
        await vi.advanceTimersByTimeAsync(100);
      });
      expect(document.querySelector('[aria-label="Payment QR code"]')).toBeNull();
      expect(document.body.textContent).toContain('Pay with');
      await selectToken('SOL · Solana');
      expect(document.querySelector('[aria-label="Payment QR code"]')).not.toBeNull();
      expect(document.body.textContent).toContain('Solana only');
    } finally {
      await cleanup();
    }
  });

  it('D2: a failed check never stamps "Last checked" (S6-04 regression)', async () => {
    vi.mocked(getRecentActivity).mockResolvedValue({
      status: 'unavailable',
      reason: 'HTTP 429',
    } as never);
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.body.textContent).toContain('Not checked yet');
      expect(document.body.textContent).not.toContain('Checked just now');
    } finally {
      await cleanup();
    }
  });

  it('B2: the deep scan finds a payment the 10-row shallow poll misses, once per selection', async () => {
    // The shallow poll sees nothing (busy address, payment below the
    // window); the deep scan returns the covering transfer, still
    // unconfirmed so the page keeps polling instead of going terminal.
    vi.mocked(getPaymentHistory).mockResolvedValue(
      okHistory([
        {
          hash: '0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee',
          chain: 'eth',
          networkId: 'eip155:1',
          direction: 'in',
          amountBaseUnits: '10000000000000000',
          counterparty: null,
          timestamp: Date.now() - 60_000,
          status: 'pending',
          explorerUrl: 'https://example.invalid/tx/abc',
        },
      ]) as never,
    );
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(vi.mocked(getPaymentHistory)).toHaveBeenCalledTimes(1);
      expect(vi.mocked(getPaymentHistory)).toHaveBeenCalledWith(
        'eth',
        ETH_ADDRESS,
        '10000000000000000',
        { devnet: false },
      );
      // The deep scan answered the first check, so the shallow poll
      // did not run on selection.
      expect(vi.mocked(getRecentActivity)).not.toHaveBeenCalled();
      // Later ticks run the shallow poll, not another deep scan.
      const deepCalls = vi.mocked(getPaymentHistory).mock.calls.length;
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      expect(vi.mocked(getPaymentHistory).mock.calls.length).toBe(deepCalls);
      expect(vi.mocked(getRecentActivity)).toHaveBeenCalledWith(
        'eth',
        ETH_ADDRESS,
        10,
        { devnet: false },
      );
    } finally {
      await cleanup();
    }
  });

  it('D4: a verdict demotion out of terminal re-arms auto-polling', async () => {
    // The payment reaches the amount, so the preliminary status is
    // completed (terminal — polling stops); the policy verdict then
    // comes back `included`, demoting the page to settling. Polling
    // must resume instead of dying at the momentary terminal flip.
    vi.mocked(getRecentActivity).mockResolvedValue(
      okHistory([
        {
          hash: '0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee',
          chain: 'eth',
          networkId: 'eip155:1',
          direction: 'in',
          amountBaseUnits: '10000000000000000',
          counterparty: null,
          timestamp: Date.now() - 60_000,
          status: 'confirmed',
          explorerUrl: 'https://example.invalid/tx/abc',
        },
      ]) as never,
    );
    vi.mocked(assessPaymentTx).mockReturnValue({
      state: 'included',
      settlementEligible: false,
      confirmations: 1,
      reason: 'test: included, not settled',
    } as never);
    const { cleanup } = await mount(multiLink(multiParams()));
    try {
      await selectToken('ETH · Ethereum');
      expect(document.body.textContent).toContain('Detected — confirming');
      expect(document.body.textContent).not.toContain('Payment received');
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

describe('formatPaymentRate (iter59)', () => {
  it('keeps whole rates whole and groups thousands', () => {
    expect(formatPaymentRate('100000', '1', 'BTC', 'USDC')).toBe(
      '1 BTC \u2248 100,000 USDC',
    );
    expect(formatPaymentRate('120000', '1', 'BTC', 'USDC')).toBe(
      '1 BTC \u2248 120,000 USDC',
    );
    expect(formatPaymentRate('1000000', '1', 'BTC', 'USDC')).toBe(
      '1 BTC \u2248 1,000,000 USDC',
    );
  });

  it('expands tiny rates to plain decimal', () => {
    expect(formatPaymentRate('0.000000123', '1', 'SHIB', 'USDC')).toBe(
      '1 SHIB \u2248 0.000000123 USDC',
    );
    expect(formatPaymentRate('1', '3', 'ETH', 'USDC')).toBe(
      '1 ETH \u2248 0.333333 USDC',
    );
  });
});
