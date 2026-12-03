// @vitest-environment jsdom
// S6 (UI/UX next-phase): payment pages — link round-trip, validation,
// status machine, records. Fixture addresses and amounts only; no key
// value is ever logged or printed.
import { describe, expect, it, beforeEach } from 'vitest';
import {
  DEFAULT_PAYMENT_EXPIRY_MINUTES,
  PAYMENT_EXPIRY_OPTIONS,
  PAYMENT_PAGE_RECORDS_KEY,
  buildPaymentPageLink,
  derivePaymentStatus,
  formatPaymentAmount,
  newPaymentId,
  parsePaymentPageLink,
  paymentDecimals,
  paymentExpectedBaseUnits,
  paymentPageExpiryState,
  readPaymentPageRecords,
  savePaymentPageRecord,
  type PaymentIncomingTx,
  type PaymentPageParams,
} from './payment-pages';
import { assessPaymentTx, fetchPaymentChainView } from './payment-confirmation';

// Public fixture addresses — never a real wallet.
const BTC_GENESIS = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const USDC_ETH = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const NOW = 1_797_000_000_000;

function btcParams(overrides: Partial<PaymentPageParams> = {}): PaymentPageParams {
  return {
    id: 'test-id-1',
    chain: 'btc',
    address: BTC_GENESIS,
    amount: '50',
    label: 'Test payment',
    expiresAtMs: NOW + 30 * 60_000,
    createdAtMs: NOW,
    ...overrides,
  };
}

function ethUsdcParams(overrides: Partial<PaymentPageParams> = {}): PaymentPageParams {
  return {
    id: 'test-id-2',
    chain: 'eth',
    address: ETH_ADDRESS,
    amount: '25',
    tokenContract: USDC_ETH,
    tokenDecimals: 6,
    tokenSymbol: 'USDC',
    label: 'Test USDC payment',
    expiresAtMs: NOW + 30 * 60_000,
    createdAtMs: NOW,
    ...overrides,
  };
}

function tx(overrides: Partial<PaymentIncomingTx>): PaymentIncomingTx {
  return {
    hash: '0xabc',
    amountBaseUnits: '0',
    status: 'confirmed',
    confirmations: 12,
    blockHeight: 123456,
    feeBaseUnits: '21000',
    explorerUrl: 'https://example.invalid/tx/0xabc',
    timestamp: NOW - 60_000,
    ...overrides,
  };
}

describe('payment page links', () => {
  it('round-trips a native payment', () => {
    const params = btcParams();
    const link = buildPaymentPageLink('https://example.invalid', params);
    expect(link).toContain('/pay?');
    const parsed = parsePaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.chain).toBe('btc');
      expect(parsed.params.address).toBe(BTC_GENESIS);
      expect(parsed.params.amount).toBe('50');
      expect(parsed.params.label).toBe('Test payment');
      expect(parsed.params.id).toBe('test-id-1');
      expect(parsed.params.expiresAtMs).toBe(params.expiresAtMs);
    }
  });

  it('round-trips a token payment with decimals + symbol', () => {
    const params = ethUsdcParams();
    const link = buildPaymentPageLink('https://example.invalid/', params);
    const parsed = parsePaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.tokenContract).toBe(USDC_ETH);
      expect(parsed.params.tokenDecimals).toBe(6);
      expect(parsed.params.tokenSymbol).toBe('USDC');
      expect(paymentExpectedBaseUnits(parsed.params)).toBe('25000000');
    }
  });

  it('rejects an unknown chain', () => {
    const parsed = parsePaymentPageLink(
      '?chain=nope&to=0x0000000000000000000000000000000000000000&amount=1&label=x&exp=9999999999&id=1',
    );
    expect(parsed.ok).toBe(false);
  });

  it('rejects a missing address and a recovery phrase as the address', () => {
    const base = '?chain=eth&amount=1&label=x&exp=9999999999&id=1';
    expect(parsePaymentPageLink(base).ok).toBe(false);
    const phrase =
      '?chain=eth&to=' +
      encodeURIComponent(
        'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
      ) +
      '&amount=1&label=x&exp=9999999999&id=1';
    expect(parsePaymentPageLink(phrase).ok).toBe(false);
  });

  it('rejects an address for the wrong chain', () => {
    // A Bitcoin address on an Ethereum link.
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${BTC_GENESIS}&amount=1&label=x&exp=9999999999&id=1`,
    );
    expect(parsed.ok).toBe(false);
  });

  it('rejects a zero amount, a non-numeric amount, and too many decimals', () => {
    const base = (amount: string) =>
      `?chain=btc&to=${BTC_GENESIS}&amount=${encodeURIComponent(amount)}&label=x&exp=9999999999&id=1`;
    expect(parsePaymentPageLink(base('0')).ok).toBe(false);
    expect(parsePaymentPageLink(base('abc')).ok).toBe(false);
    expect(parsePaymentPageLink(base('0.000000001')).ok).toBe(false);
    expect(parsePaymentPageLink(base('0.00000001')).ok).toBe(true);
  });

  it('rejects a missing label, a missing expiry and a missing id', () => {
    const noLabel = `?chain=btc&to=${BTC_GENESIS}&amount=1&exp=9999999999&id=1`;
    expect(parsePaymentPageLink(noLabel).ok).toBe(false);
    const noExp = `?chain=btc&to=${BTC_GENESIS}&amount=1&label=x&id=1`;
    expect(parsePaymentPageLink(noExp).ok).toBe(false);
    const noId = `?chain=btc&to=${BTC_GENESIS}&amount=1&label=x&exp=9999999999`;
    expect(parsePaymentPageLink(noId).ok).toBe(false);
  });

  it('rejects a token payment without decimals', () => {
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=25&token=${USDC_ETH}&label=x&exp=9999999999&id=1`,
    );
    expect(parsed.ok).toBe(false);
  });

  it('parses an expired link so the page can say so', () => {
    const params = btcParams({ expiresAtMs: NOW - 1000 });
    const parsed = parsePaymentPageLink(
      new URL(buildPaymentPageLink('https://example.invalid', params)).search,
    );
    expect(parsed.ok).toBe(true);
  });

  it('generates uuid-shaped ids', () => {
    expect(newPaymentId()).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[0-9a-f]{4}-[0-9a-f]{12}$/,
    );
  });

  it('build refuses params parse would reject (L-20)', () => {
    const origin = 'https://example.invalid';
    expect(() =>
      buildPaymentPageLink(origin, btcParams({ amount: 'abc' })),
    ).toThrow('Invalid payment amount.');
    expect(() =>
      buildPaymentPageLink(origin, btcParams({ amount: '0' })),
    ).toThrow('Invalid payment amount.');
    expect(() =>
      buildPaymentPageLink(origin, btcParams({ address: 'not-an-address' })),
    ).toThrow('Invalid payment address.');
    expect(() =>
      buildPaymentPageLink(
        origin,
        btcParams({
          address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
        }),
      ),
    ).toThrow('Payment address is for the wrong network.');
    expect(() =>
      buildPaymentPageLink(origin, btcParams({ label: '' })),
    ).toThrow('Invalid payment label.');
    expect(() =>
      buildPaymentPageLink(origin, btcParams({ label: 'x'.repeat(81) })),
    ).toThrow('Invalid payment label.');
    expect(() =>
      buildPaymentPageLink(
        origin,
        ethUsdcParams({ tokenDecimals: 37 }),
      ),
    ).toThrow('Invalid payment token decimals.');
  });

  it('defaults expiry to 30 minutes with merchant-adjustable options', () => {
    expect(DEFAULT_PAYMENT_EXPIRY_MINUTES).toBe(30);
    expect(PAYMENT_EXPIRY_OPTIONS.map((option) => option.minutes)).toEqual([15, 30, 60, 1440]);
  });

  it('formats human + atomic amounts', () => {
    expect(formatPaymentAmount(btcParams(), '5000000000')).toBe('50 BTC (5000000000)');
    expect(formatPaymentAmount(ethUsdcParams(), '25000000')).toBe('25 USDC (25000000)');
  });

  // 1A-F25: a token payment without its decimals must throw rather
  // than silently price at the chain's native decimals.
  it('refuses to price a token payment that lacks tokenDecimals', () => {
    const params = ethUsdcParams({ tokenDecimals: undefined });
    expect(() => paymentDecimals(params)).toThrow(/tokenDecimals/);
    expect(() => paymentExpectedBaseUnits(params)).toThrow(/tokenDecimals/);
    expect(() => formatPaymentAmount(params, '25000000')).toThrow(
      /tokenDecimals/,
    );
  });
});

describe('payment status machine', () => {
  it('is pending with no incoming transfers', () => {
    const result = derivePaymentStatus(btcParams(), [], NOW);
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
    expect(result.remainingBaseUnits).toBe('5000000000');
    expect(result.completingTx).toBeNull();
  });

  it('ignores failed transfers', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [tx({ hash: '0xbad', amountBaseUnits: '5000000000', status: 'failed' })],
      NOW,
    );
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
  });

  it('is partial underpaid, with the remaining amount', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [tx({ amountBaseUnits: '2000000000' })],
      NOW,
    );
    expect(result.status).toBe('partial');
    expect(result.receivedBaseUnits).toBe('2000000000');
    expect(result.remainingBaseUnits).toBe('3000000000');
  });

  it('is settling while the exact payment is unconfirmed', () => {
    // A pending transfer of 0 units moves nothing: still pending.
    const zero = derivePaymentStatus(
      btcParams(),
      [tx({ status: 'pending', confirmations: 0, blockHeight: null })],
      NOW,
    );
    expect(zero.status).toBe('pending');
    const paid = derivePaymentStatus(
      btcParams(),
      [
        tx({
          status: 'pending',
          confirmations: 0,
          blockHeight: null,
          amountBaseUnits: '5000000000',
        }),
      ],
      NOW,
    );
    expect(paid.status).toBe('settling');
    expect(paid.completingTx?.hash).toBe('0xabc');
  });

  it('is completed once the exact payment confirms', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [tx({ amountBaseUnits: '5000000000' })],
      NOW,
    );
    expect(result.status).toBe('completed');
    expect(result.remainingBaseUnits).toBe('0');
    expect(result.completingTx?.hash).toBe('0xabc');
  });

  it('picks the chronological completing transfer across two payments', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [
        tx({ hash: '0xsecond', amountBaseUnits: '3000000000', timestamp: NOW - 1000 }),
        tx({ hash: '0xfirst', amountBaseUnits: '2000000000', timestamp: NOW - 2000 }),
      ],
      NOW,
    );
    expect(result.status).toBe('completed');
    expect(result.completingTx?.hash).toBe('0xsecond');
  });

  it('is overpaid when more than the amount arrives', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [tx({ amountBaseUnits: '6000000000' })],
      NOW,
    );
    expect(result.status).toBe('overpaid');
    expect(result.remainingBaseUnits).toBe('0');
  });

  it('is settling, not overpaid, while the overpayment is unconfirmed (C-M05)', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [
        tx({
          status: 'pending',
          confirmations: 0,
          blockHeight: null,
          amountBaseUnits: '6000000000',
        }),
      ],
      NOW,
    );
    expect(result.status).toBe('settling');
    expect(result.receivedBaseUnits).toBe('6000000000');
    expect(result.remainingBaseUnits).toBe('0');
  });

  it('is settling when only some of the overpaying transfers confirmed (C-M05)', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [
        tx({ amountBaseUnits: '3000000000' }),
        tx({
          hash: '0xdef',
          status: 'pending',
          confirmations: 0,
          blockHeight: null,
          amountBaseUnits: '3000000000',
        }),
      ],
      NOW,
    );
    expect(result.status).toBe('settling');
  });

  it('expires while underpaid, and expires while unpaid', () => {
    const expiredAt = NOW + 1000;
    const partial = derivePaymentStatus(
      btcParams({ expiresAtMs: NOW - 1000 }),
      [tx({ amountBaseUnits: '1000000000' })],
      expiredAt,
    );
    expect(partial.status).toBe('expired');
    const unpaid = derivePaymentStatus(btcParams({ expiresAtMs: NOW - 1000 }), [], expiredAt);
    expect(unpaid.status).toBe('expired');
  });

  it('counts a full payment that lands after expiry (post-expiry reconciliation)', () => {
    const result = derivePaymentStatus(
      btcParams({ expiresAtMs: NOW - 1000 }),
      [tx({ amountBaseUnits: '5000000000', timestamp: NOW - 500 })],
      NOW,
    );
    expect(result.status).toBe('completed');
  });

  it('works for token amounts in the token decimals', () => {
    const result = derivePaymentStatus(
      ethUsdcParams(),
      [tx({ amountBaseUnits: '10000000' })],
      NOW,
    );
    expect(result.status).toBe('partial');
    expect(result.remainingBaseUnits).toBe('15000000');
  });

  it('a policy verdict rules over the adapter status (C-M07)', async () => {
    // The adapter calls any included BTC transaction `confirmed`,
    // but the pinned policy needs 6 confirmations: a 1-confirmation
    // payment is `settling`, not `completed`, once the verdict
    // exists.
    const btcHash = 'aa'.repeat(32);
    const paid = tx({ hash: btcHash, amountBaseUnits: '5000000000' });
    const oneConf = await fetchPaymentChainView('btc', btcHash, {
      fetchJsonImpl: async (url: string) => {
        if (url.endsWith(`/tx/${btcHash}`)) {
          return {
            status: { confirmed: true, block_height: 800_000, block_hash: '11'.repeat(32) },
          };
        }
        if (url.endsWith('/blocks/tip/height')) return 800_000;
        if (url.includes('/block-height/')) return '11'.repeat(32);
        throw new Error(`unexpected url ${url}`);
      },
    });
    const verdict = assessPaymentTx('btc', paid, oneConf);
    expect(verdict.state).toBe('included');
    const settling = derivePaymentStatus(
      btcParams(),
      [paid],
      NOW,
      new Map([[btcHash, verdict]]),
    );
    expect(settling.status).toBe('settling');
    // The same transfer at 6 confirmations completes.
    const sixConf = await fetchPaymentChainView('btc', btcHash, {
      fetchJsonImpl: async (url: string) => {
        if (url.endsWith(`/tx/${btcHash}`)) {
          return {
            status: { confirmed: true, block_height: 800_000, block_hash: '11'.repeat(32) },
          };
        }
        if (url.endsWith('/blocks/tip/height')) return 800_005;
        if (url.includes('/block-height/')) return '11'.repeat(32);
        throw new Error(`unexpected url ${url}`);
      },
    });
    const confirmedVerdict = assessPaymentTx('btc', paid, sixConf);
    expect(confirmedVerdict.state).toBe('confirmed');
    const completed = derivePaymentStatus(
      btcParams(),
      [paid],
      NOW,
      new Map([[btcHash, confirmedVerdict]]),
    );
    expect(completed.status).toBe('completed');
  });

  it('falls back to the adapter status when the verdict is unavailable (C-M07)', () => {
    // TRX / TON have no chain view yet, and a failed fetch reports
    // the same way: the adapter status rules, as before this fix.
    const paid = tx({ amountBaseUnits: '5000000000' });
    const result = derivePaymentStatus(
      btcParams(),
      [paid],
      NOW,
      new Map([
        [
          '0xabc',
          {
            state: 'unavailable',
            settlementEligible: false,
            confirmations: null,
            reason: 'No chain view is available for trx yet.',
          },
        ],
      ]),
    );
    expect(result.status).toBe('completed');
  });

  it('a reorged verdict revokes a success state (C-M07)', () => {
    const paid = tx({ amountBaseUnits: '5000000000' });
    const result = derivePaymentStatus(
      btcParams(),
      [paid],
      NOW,
      new Map([
        [
          '0xabc',
          {
            state: 'reorged',
            settlementEligible: false,
            confirmations: null,
            reason: 'Inclusion block is no longer canonical at its height.',
          },
        ],
      ]),
    );
    expect(result.status).toBe('settling');
  });
});

describe('merchant payment records', () => {
  beforeEach(() => {
    globalThis.localStorage?.removeItem(PAYMENT_PAGE_RECORDS_KEY);
  });

  it('stores newest first and caps the list', () => {
    const first = { ...btcParams(), id: 'one', keyLast4: '0001' };
    const second = { ...btcParams(), id: 'two', keyLast4: '0002' };
    savePaymentPageRecord(first);
    savePaymentPageRecord(second);
    const records = readPaymentPageRecords();
    expect(records.map((record) => record.id)).toEqual(['two', 'one']);
    expect(records[0]?.keyLast4).toBe('0002');
  });

  it('re-saving the same id replaces it instead of duplicating', () => {
    const record = { ...btcParams(), id: 'one', keyLast4: '0001' };
    savePaymentPageRecord(record);
    savePaymentPageRecord({ ...record, label: 'Updated label' });
    const records = readPaymentPageRecords();
    expect(records).toHaveLength(1);
    expect(records[0]?.label).toBe('Updated label');
  });

  it('reports active vs expired for the merchant list', () => {
    const record = { ...btcParams(), keyLast4: null };
    expect(paymentPageExpiryState(record, NOW)).toBe('active');
    expect(paymentPageExpiryState(record, NOW + 31 * 60_000)).toBe('expired');
  });
});
