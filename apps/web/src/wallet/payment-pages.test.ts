// @vitest-environment jsdom
// S6 (UI/UX next-phase): payment pages — link round-trip, validation,
// status machine, records. Fixture addresses and amounts only; no key
// value is ever logged or printed.
import { describe, expect, it, beforeEach, vi } from 'vitest';
import {
  PAYMENT_PAGE_RECORDS_KEY,
  buildPaymentInvoice,
  buildReturnUrl,
  formatPaymentInvoiceText,
  parsePurchasePrefill,
  buildPaymentPageLink,
  buildMultiPaymentPageLink,
  convertPriceToBaseUnits,
  formatAmountNumberForDisplay,
  formatConfirmations,
  formatLastChecked,
  formatPaymentCountdown,
  groupPaymentAddresses,
  isPaymentWatchUnavailable,
  isSamePaymentToken,
  isValidMultiPaymentAddress,
  multiPriceBaseUnits,
  multiPriceSymbol,
  parseMultiPaymentPageLink,
  parsePaymentPageLinkKind,
  paymentAddressGroup,
  resolveMultiOptions,
  validateMultiPaymentPageParams,
  derivePaymentStatus,
  formatPaymentAmount,
  explorerAddressUrl,
  incomingTxMergeKey,
  isSupportContact,
  newPaymentId,
  parsePaymentPageLink,
  paymentDecimals,
  paymentExpectedBaseUnits,
  paymentPageExpiryState,
  paymentPollIntervalMs,
  paymentSetTxs,
  readPaymentPageRecords,
  savePaymentPageRecord,
  type PaymentIncomingTx,
  type PaymentPageParams,
  type PaymentPageMultiParams,
} from './payment-pages';
import { assessPaymentTx, fetchPaymentChainView } from './payment-confirmation';
import { encodeBtcBech32 } from './devnet';

// Public fixture addresses — never a real wallet.
const BTC_GENESIS = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const USDC_ETH = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
// Starknet fixture address: the funded address from the 2026-12-04
// Starkscan probe (probe-starknet.md) — a public address from a live
// Transfer event, used here the way BTC_GENESIS is used above.
const STARKNET_ADDRESS = '0x5dd3d2f4429af886cd1a3b08289dbcea99a294197e9eb43b0e0325b4b';
const STARKNET_ETH = '0x049d36570d4e46f48e99674bd3fcc84644ddd6b96f7c741b1562b82f9e004dc7';
// BIP-39 12-word zero-entropy test vector (published, never for
// funds) — the same fixture api-key.test.ts uses. Kept on its own
// line so the secret-scan's per-line mnemonic rule sees exactly
// the known vector.
const TEST_MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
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

  it('accepts a Starknet address when the link chain is starknet (parse + build round-trip)', () => {
    // The 0x+64hex Starknet address reads as a private key to the
    // generic detector — the carve-out accepts it only on a link
    // whose chain is explicitly starknet.
    const params: PaymentPageParams = {
      id: 'test-starknet-1',
      chain: 'starknet',
      address: STARKNET_ADDRESS,
      amount: '0.5',
      label: 'Test Starknet payment',
      expiresAtMs: NOW + 30 * 60_000,
      createdAtMs: NOW,
    };
    const link = buildPaymentPageLink('https://example.invalid', params);
    const parsed = parsePaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.chain).toBe('starknet');
      expect(parsed.params.address).toBe(STARKNET_ADDRESS);
      expect(paymentExpectedBaseUnits(parsed.params)).toBe('500000000000000000');
    }
  });

  it('rejects a Starknet address on another chain, and a 0x+64hex value that is not a valid Starknet address', () => {
    // Same address, wrong chain: the carve-out does not apply.
    const wrongChain = parsePaymentPageLink(
      `?chain=eth&to=${STARKNET_ADDRESS}&amount=1&label=x&exp=9999999999&id=1`,
    );
    expect(wrongChain.ok).toBe(false);
    // 0x + 64 f's is above the Stark field prime, so it is not a
    // Starknet address — still rejected as a secret-shaped value.
    const notAnAddress = parsePaymentPageLink(
      `?chain=starknet&to=0x${'f'.repeat(64)}&amount=1&label=x&exp=9999999999&id=1`,
    );
    expect(notAnAddress.ok).toBe(false);
    // And the mnemonic/secret rejection is unchanged everywhere else.
    expect(
      parsePaymentPageLink(
        `?chain=starknet&to=${encodeURIComponent(TEST_MNEMONIC)}&amount=1&label=x&exp=9999999999&id=1`,
      ).ok,
    ).toBe(false);
  });

  it('rejects a zero amount, a non-numeric amount, and too many decimals', () => {
    const base = (amount: string) =>
      `?chain=btc&to=${BTC_GENESIS}&amount=${encodeURIComponent(amount)}&label=x&exp=9999999999&id=1`;
    expect(parsePaymentPageLink(base('0')).ok).toBe(false);
    expect(parsePaymentPageLink(base('abc')).ok).toBe(false);
    expect(parsePaymentPageLink(base('0.000000001')).ok).toBe(false);
    expect(parsePaymentPageLink(base('0.00000001')).ok).toBe(true);
  });

  it('rejects a missing label and a missing id; missing expiry means no expiry (Batch 1)', () => {
    const noLabel = `?chain=btc&to=${BTC_GENESIS}&amount=1&exp=9999999999&id=1`;
    expect(parsePaymentPageLink(noLabel).ok).toBe(false);
    const noExp = `?chain=btc&to=${BTC_GENESIS}&amount=1&label=x&id=1`;
    const parsedNoExp = parsePaymentPageLink(noExp);
    expect(parsedNoExp.ok).toBe(true);
    if (parsedNoExp.ok) expect(parsedNoExp.params.expiresAtMs).toBeNull();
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

  it('creates links with no expiry; issued links keep theirs (Batch 1)', () => {
    // No expiry: the link carries no exp and parses back as null.
    const noExpiry = buildPaymentPageLink('https://example.invalid', btcParams({ expiresAtMs: null }));
    expect(noExpiry).not.toContain('exp=');
    const parsed = parsePaymentPageLink(new URL(noExpiry).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) expect(parsed.params.expiresAtMs).toBeNull();
    // Already-issued links keep exp and still parse with it.
    const issued = buildPaymentPageLink('https://example.invalid', btcParams());
    expect(issued).toContain('exp=');
    const parsedIssued = parsePaymentPageLink(new URL(issued).search);
    expect(parsedIssued.ok).toBe(true);
    if (parsedIssued.ok) expect(parsedIssued.params.expiresAtMs).not.toBeNull();
    // A malformed exp still fails.
    expect(parsePaymentPageLink(new URL(noExpiry).search + '&exp=soon').ok).toBe(false);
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

  it('does not count a reverted transfer as received (R10)', () => {
    // A reverted receipt moved no funds — the page shows the payment
    // as not received at all, not as settling with the full amount.
    const reverted = new Map([
      [
        '0xabc',
        {
          state: 'reverted' as const,
          settlementEligible: false,
          confirmations: null,
          reason: 'Transaction failed on-chain.',
        },
      ],
    ]);
    const result = derivePaymentStatus(
      btcParams(),
      [tx({ amountBaseUnits: '5000000000' })],
      NOW,
      reverted,
    );
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
    expect(result.remainingBaseUnits).toBe('5000000000');
    expect(result.completingTx).toBeNull();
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

  it('paymentSetTxs is the transfers up to and including the completing transfer (D3)', () => {
    const first = tx({ hash: '0xfirst', amountBaseUnits: '2000000000', timestamp: NOW - 3000 });
    const second = tx({ hash: '0xsecond', amountBaseUnits: '3000000000', timestamp: NOW - 2000 });
    const later = tx({ hash: '0xlater', amountBaseUnits: '1000000000', timestamp: NOW - 1000 });
    const result = derivePaymentStatus(btcParams(), [first, second, later], NOW);
    expect(result.completingTx?.hash).toBe('0xsecond');
    expect(paymentSetTxs(result.countedTxs, result.completingTx).map((entry) => entry.hash)).toEqual([
      '0xfirst',
      '0xsecond',
    ]);
    expect(paymentSetTxs([], null)).toEqual([]);
  });

  it('completes when the payment set confirms even though a later transfer is unconfirmed (D3)', () => {
    // The Base veto: an unrelated newer unfinalized incoming transfer
    // used to block completion. Only the transfers that constitute
    // this payment — up to the completing transfer — must confirm.
    // A later zero-value transfer (a contract call to the same
    // address) is not part of the payment.
    const paid = tx({ amountBaseUnits: '5000000000', timestamp: NOW - 2000 });
    const later = tx({
      hash: '0xlater',
      status: 'pending',
      confirmations: 0,
      blockHeight: null,
      amountBaseUnits: '0',
      timestamp: NOW - 1000,
    });
    const result = derivePaymentStatus(btcParams(), [paid, later], NOW);
    expect(result.status).toBe('completed');
    expect(result.completingTx?.hash).toBe('0xabc');
  });

  it('is overpaid, not settling, when the payment set confirms and a later transfer is unconfirmed (D3)', () => {
    const paid = tx({ amountBaseUnits: '5000000000', timestamp: NOW - 2000 });
    const later = tx({
      hash: '0xlater',
      status: 'pending',
      confirmations: 0,
      blockHeight: null,
      amountBaseUnits: '1000000000',
      timestamp: NOW - 1000,
    });
    const result = derivePaymentStatus(btcParams(), [paid, later], NOW);
    expect(result.status).toBe('overpaid');
  });

  it('stays settling when an earlier partial transfer in the payment set is unconfirmed (D3)', () => {
    // The earlier partial IS part of this payment (it counts toward
    // the total before the completing transfer), so it must confirm
    // too — the fix narrows the veto to the payment set, it does
    // not drop the earlier transfers from it.
    const first = tx({
      hash: '0xfirst',
      status: 'pending',
      confirmations: 0,
      blockHeight: null,
      amountBaseUnits: '2000000000',
      timestamp: NOW - 2000,
    });
    const second = tx({ hash: '0xsecond', amountBaseUnits: '3000000000', timestamp: NOW - 1000 });
    const result = derivePaymentStatus(btcParams(), [first, second], NOW);
    expect(result.status).toBe('settling');
    expect(result.completingTx?.hash).toBe('0xsecond');
  });

  it('a later unconfirmed verdict does not veto a confirmed payment set (D3)', () => {
    const paid = tx({ amountBaseUnits: '5000000000', timestamp: NOW - 2000 });
    const later = tx({
      hash: '0xlater',
      status: 'pending',
      confirmations: 0,
      blockHeight: null,
      amountBaseUnits: '0',
      timestamp: NOW - 1000,
    });
    const result = derivePaymentStatus(
      btcParams(),
      [paid, later],
      NOW,
      new Map([
        [
          '0xabc',
          { state: 'confirmed', settlementEligible: true, confirmations: 12, reason: 'confirmed' },
        ],
        [
          '0xlater',
          { state: 'included', settlementEligible: false, confirmations: 2, reason: 'included' },
        ],
      ]),
    );
    expect(result.status).toBe('completed');
  });

  it('stays settling when the completing transfer itself is unconfirmed by verdict (D3)', () => {
    const paid = tx({ amountBaseUnits: '5000000000', timestamp: NOW - 2000 });
    const later = tx({ hash: '0xlater', amountBaseUnits: '0', timestamp: NOW - 1000 });
    const result = derivePaymentStatus(
      btcParams(),
      [paid, later],
      NOW,
      new Map([
        [
          '0xabc',
          { state: 'included', settlementEligible: false, confirmations: 2, reason: 'included' },
        ],
        [
          '0xlater',
          { state: 'confirmed', settlementEligible: true, confirmations: 12, reason: 'confirmed' },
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

  it('reports session-only when storage refuses the write (iter24)', () => {
    const record = { ...btcParams(), id: 'quota', keyLast4: null };
    const spy = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('quota'); });
    try {
      expect(savePaymentPageRecord(record)).toBe(false);
    } finally {
      spy.mockRestore();
    }
    // Session copy still readable; a successful save persists again.
    expect(readPaymentPageRecords().map((entry) => entry.id)).toContain('quota');
    expect(savePaymentPageRecord(record)).toBe(true);
  });

  it('reports active vs expired for the merchant list', () => {
    const record = { ...btcParams(), keyLast4: null };
    expect(paymentPageExpiryState(record, NOW)).toBe('active');
    expect(paymentPageExpiryState(record, NOW + 31 * 60_000)).toBe('expired');
  });

  it('drops crafted records the link builder would refuse (iter45)', () => {
    const good = { ...btcParams(), id: 'good', keyLast4: '0001' };
    const crafted = [
      good,
      { ...good, id: 'bad-chain', chain: 'zzz' },
      { ...good, id: 'bad-amount', amount: '9'.repeat(5000) },
      { ...good, id: 'bad-label', label: 'x'.repeat(5000) },
      { ...good, id: 'bad-time', createdAtMs: 1e308 },
      { ...good, id: 'bad-link', link: 'javascript:alert(1)' },
      { ...good, id: 'bad-option', redirectUrl: 'javascript:alert(1)' },
      ...Array.from({ length: 50 }, (_, i) => ({
        ...good,
        id: 'bulk-' + i,
        createdAtMs: NOW - i - 1,
      })),
    ];
    globalThis.localStorage?.setItem(
      PAYMENT_PAGE_RECORDS_KEY,
      JSON.stringify(crafted),
    );
    const records = readPaymentPageRecords();
    expect(records).toHaveLength(20);
    expect(records.map((record) => record.id)).toContain('good');
    expect(
      records.some((record) => record.id.startsWith('bad-')),
    ).toBe(false);
  });
});

const SOL_ADDRESS = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';
const USDC_SOL = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';

function multiParams(
  overrides: Partial<PaymentPageMultiParams> = {},
): PaymentPageMultiParams {
  return {
    id: 'test-multi-1',
    label: 'Test multi payment',
    expiresAtMs: NOW + 30 * 60_000,
    createdAtMs: NOW,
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

describe('multi-token payment links', () => {
  it('round-trips a specific page: price, options, per-group addresses', () => {
    const params = multiParams();
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link).toContain('mode=multi');
    expect(link).not.toContain('net=devnet');
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.priceAmount).toBe('25');
      expect(parsed.params.priceChain).toBe('eth');
      expect(parsed.params.priceTokenContract).toBe(USDC_ETH);
      expect(parsed.params.mode).toBe('specific');
      expect(parsed.params.chains).toEqual(['eth', 'sol']);
      expect(parsed.params.options).toHaveLength(3);
      expect(parsed.params.addresses).toEqual({ evm: ETH_ADDRESS, sol: SOL_ADDRESS });
      expect(multiPriceBaseUnits(parsed.params)).toBe('25000000');
      expect(multiPriceSymbol(parsed.params)).toBe('USDC');
    }
    const kind = parsePaymentPageLinkKind(new URL(link).search);
    expect(kind.ok).toBe(true);
    if (kind.ok) expect(kind.kind).toBe('multi');
  });

  it('round-trips an all-tokens page without per-option params', () => {
    const params = multiParams({ mode: 'all', options: [] });
    const link = buildMultiPaymentPageLink('https://example.invalid/', params);
    expect(link).toContain('all=1');
    expect(link).not.toContain('opt=');
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.mode).toBe('all');
      expect(parsed.params.options).toEqual([]);
    }
  });

  it('resolves specific options with addresses and flags the pricing option', () => {
    const { options, skipped } = resolveMultiOptions(multiParams());
    expect(skipped).toEqual([]);
    expect(options).toHaveLength(3);
    const usdc = options.find((option) => option.tokenContract === USDC_ETH);
    expect(usdc?.address).toBe(ETH_ADDRESS);
    expect(usdc?.isPricingOption).toBe(true);
    expect(usdc?.tokenDecimals).toBe(6);
    const eth = options.find((option) => option.tokenContract === undefined && option.chain === 'eth');
    expect(eth?.address).toBe(ETH_ADDRESS);
    expect(eth?.isPricingOption).toBe(false);
    expect(eth?.tokenSymbol).toBe('ETH');
    const sol = options.find((option) => option.chain === 'sol');
    expect(sol?.address).toBe(SOL_ADDRESS);
  });

  it('resolves all-tokens pages from the defaults: native per chain + known tokens, no duplicates', () => {
    const { options, skipped } = resolveMultiOptions(
      multiParams({ mode: 'all', options: [] }),
    );
    expect(skipped).toEqual([]);
    const keys = options.map(
      (option) => `${option.chain}:${option.tokenContract ?? 'native'}`,
    );
    expect(new Set(keys).size).toBe(keys.length);
    // ETH native + the default tokens on Ethereum, SOL native + SPL defaults.
    expect(options.some((option) => option.chain === 'eth' && option.tokenContract === undefined)).toBe(true);
    expect(options.some((option) => option.tokenContract === USDC_ETH)).toBe(true);
    expect(options.some((option) => option.chain === 'sol' && option.tokenContract === undefined)).toBe(true);
    expect(options.some((option) => option.tokenContract === USDC_SOL)).toBe(true);
    expect(options.some((option) => option.isPricingOption)).toBe(true);
  });

  it('drops unpayable options at resolve time instead of listing them', () => {
    // Built by hand (build would refuse): an opBNB option has no history.
    // (BSC was the example here until 2026-12-04, when it joined the
    // payable set via NodeReal.)
    const params = multiParams({
      chains: ['eth', 'sol', 'opbnb'],
      options: [
        { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'opbnb', tokenSymbol: 'BNB' },
      ],
      addresses: { evm: ETH_ADDRESS, sol: SOL_ADDRESS },
    });
    const { options, skipped } = resolveMultiOptions(params);
    expect(options.map((option) => option.chain)).not.toContain('opbnb');
    expect(skipped).toEqual([{ chain: 'opbnb', tokenSymbol: 'BNB' }]);
  });

  it('still rejects a secret-shaped address in the EVM group', () => {
    // A 0x+64hex value is never an EVM address — the Starknet
    // carve-out does not apply to the 'evm' address group.
    const starknetAddress = `0x${'a'.repeat(64)}`;
    const search =
      '?mode=multi&price=0.01&pchain=eth&label=x&exp=9999999999&id=1' +
      `&opt=eth|ETH||&aevm=${starknetAddress}`;
    expect(parseMultiPaymentPageLink(search).ok).toBe(false);
  });

  it('round-trips a Starknet option in a multi page (build + parse + resolve)', () => {
    // Starknet is payable now: its fresh address rides the
    // a_starknet key, and the STRK native + ETH token options
    // resolve against it.
    const params = multiParams({
      chains: ['eth', 'starknet'],
      options: [
        { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'starknet', tokenSymbol: 'STRK' },
        { chain: 'starknet', tokenContract: STARKNET_ETH, tokenDecimals: 18, tokenSymbol: 'ETH' },
      ],
      addresses: { evm: ETH_ADDRESS, starknet: STARKNET_ADDRESS },
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link).toContain('a_starknet=');
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.addresses).toEqual({
        evm: ETH_ADDRESS,
        starknet: STARKNET_ADDRESS,
      });
    }
    const { options, skipped } = resolveMultiOptions(params);
    expect(skipped).toEqual([]);
    const strk = options.find(
      (option) => option.chain === 'starknet' && option.tokenContract === undefined,
    );
    expect(strk?.address).toBe(STARKNET_ADDRESS);
    expect(strk?.tokenSymbol).toBe('STRK');
    expect(strk?.tokenDecimals).toBe(18);
    const eth = options.find(
      (option) => option.chain === 'starknet' && option.tokenContract === STARKNET_ETH,
    );
    expect(eth?.address).toBe(STARKNET_ADDRESS);
    expect(eth?.tokenDecimals).toBe(18);
    expect(eth?.known?.symbol).toBe('ETH');
  });

  it('rejects a Starknet address on another chain in the multi path', () => {
    // The carve-out is scoped to the starknet chain: the same value
    // is not a valid payment address for Ethereum.
    expect(isValidMultiPaymentAddress(STARKNET_ADDRESS, 'starknet', false)).toBe(true);
    expect(isValidMultiPaymentAddress(STARKNET_ADDRESS, 'eth', false)).toBe(false);
    expect(isValidMultiPaymentAddress(STARKNET_ADDRESS, 'sol', false)).toBe(false);
  });

  it('accepts a testnet TON address only for TON in devnet (iter26)', () => {
    const testnetTon = '0QAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACkT';
    expect(isValidMultiPaymentAddress(testnetTon, 'ton', true)).toBe(true);
    expect(isValidMultiPaymentAddress(testnetTon, 'ton', false)).toBe(false);
    expect(isValidMultiPaymentAddress(testnetTon, 'eth', true)).toBe(false);
    // Bad checksum and mainnet form stay rejected in devnet.
    expect(
      isValidMultiPaymentAddress(
        '0QAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACkU',
        'ton',
        true,
      ),
    ).toBe(false);
  });

  it('rejects a missing address group, a zero price, and a pricing token outside the options', () => {
    expect(() =>
      validateMultiPaymentPageParams(multiParams({ addresses: { evm: ETH_ADDRESS } })),
    ).toThrow('A payment address is missing.');
    expect(() => validateMultiPaymentPageParams(multiParams({ priceAmount: '0' }))).toThrow(
      'Invalid payment price.',
    );
    expect(() =>
      validateMultiPaymentPageParams(
        multiParams({
          priceChain: 'trx',
          priceTokenContract: undefined,
          priceTokenDecimals: undefined,
          priceTokenSymbol: undefined,
          priceAmount: '1',
        }),
      ),
    ).toThrow('The pricing token must be one of the allowed tokens.');
  });

  it('round-trips a devnet page with a testnet BTC address', () => {
    const program = Array(20).fill(7);
    const tbAddress = encodeBtcBech32('tb', 0, program);
    expect(tbAddress.startsWith('tb1q')).toBe(true);
    const params: PaymentPageMultiParams = {
      id: 'test-multi-devnet',
      label: 'Devnet test payment',
      expiresAtMs: NOW + 30 * 60_000,
      createdAtMs: NOW,
      net: 'devnet',
      priceAmount: '0.001',
      priceChain: 'btc',
      mode: 'specific',
      chains: ['btc'],
      options: [{ chain: 'btc', tokenSymbol: 'BTC' }],
      addresses: { btc: tbAddress },
    };
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link).toContain('net=devnet');
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.net).toBe('devnet');
      expect(parsed.params.addresses.btc).toBe(tbAddress);
    }
    // A mainnet BTC address is NOT a valid devnet payment address.
    expect(() =>
      validateMultiPaymentPageParams({ ...params, addresses: { btc: BTC_GENESIS } }),
    ).toThrow('Invalid payment address.');
  });

  it('shares one address group across EVM chains', () => {
    expect(paymentAddressGroup('eth')).toBe('evm');
    expect(paymentAddressGroup('arb')).toBe('evm');
    expect(paymentAddressGroup('sol')).toBe('sol');
    expect(isSamePaymentToken('eth', USDC_ETH, 'eth', USDC_ETH.toLowerCase())).toBe(true);
    expect(isSamePaymentToken('eth', undefined, 'arb', undefined)).toBe(false);
    expect(isSamePaymentToken('eth', USDC_ETH, 'eth', undefined)).toBe(false);
  });
});

describe('formatAmountNumberForDisplay (S6-08)', () => {
  it('trims converted amounts to 6 decimals with ≈, leaves exact amounts alone', () => {
    // The live-preview case: 25 USDC at the live rate converts to
    // 0.015442061956367188 ETH — 18 fraction digits in the row.
    expect(formatAmountNumberForDisplay('15442061956367188', 18)).toBe('≈ 0.015442');
    // Amounts that already fit in 6 fraction digits stay exact —
    // 0.01 ETH, 0.25 SOL, 25 USDC — and a whole amount has no
    // fraction to trim.
    expect(formatAmountNumberForDisplay('10000000000000000', 18)).toBe('0.01');
    expect(formatAmountNumberForDisplay('250000000', 9)).toBe('0.25');
    expect(formatAmountNumberForDisplay('25000000', 6)).toBe('25');
    expect(formatAmountNumberForDisplay('2000000000000000000', 18)).toBe('2');
    // The helper trims ANY amount over 6 fraction digits — including
    // a legitimate 8-decimal BTC amount — which is why callers only
    // ever pass it converted amounts, never exact ones.
    expect(formatAmountNumberForDisplay('86321', 8)).toBe('≈ 0.000863');
    // Iter59: converted dust never reads as zero.
    expect(formatAmountNumberForDisplay('100', 9)).toBe('0.0000001');
    expect(formatAmountNumberForDisplay('123', 9)).toBe('≈ 0.00000012');
  });
});

describe('formatLastChecked (S6-04)', () => {
  it('shows a duration, never a clock time', () => {
    const now = 1_797_000_000_000;
    expect(formatLastChecked(null, now)).toBe('Not checked yet');
    expect(formatLastChecked(now, now)).toBe('Checked just now');
    expect(formatLastChecked(now - 4_000, now)).toBe('Checked just now');
    expect(formatLastChecked(now - 30_000, now)).toBe('Checked 30 seconds ago');
    expect(formatLastChecked(now + 30 * 60_000, now)).toBe(
      'Checked at an unknown time',
    );
    expect(formatLastChecked(now - 400 * 24 * 60 * 60_000, now)).toBe(
      'Checked 1 year ago',
    );
    expect(formatLastChecked(now - 800 * 24 * 60 * 60_000, now)).toBe(
      'Checked 2 years ago',
    );
    expect(formatLastChecked(now - 60_000, now)).toBe('Checked 1 minute ago');
    expect(formatLastChecked(now - 2 * 60_000, now)).toBe('Checked 2 minutes ago');
    expect(formatLastChecked(now - 60 * 60_000, now)).toBe('Checked 1 hour ago');
    expect(formatLastChecked(now - 3 * 60 * 60_000, now)).toBe('Checked 3 hours ago');
    // Iter59: non-finite is unknown; days past 48 hours.
    expect(formatLastChecked(Number.NaN, now)).toBe('Not checked yet');
    expect(formatLastChecked(now - 30 * 24 * 60 * 60_000, now)).toBe(
      'Checked 30 days ago',
    );
  });
});

describe('formatPaymentCountdown', () => {
  it('counts down as minutes:seconds, hours past an hour', () => {
    expect(formatPaymentCountdown(0)).toBe('0:00');
    expect(formatPaymentCountdown(29 * 60_000 + 51_000)).toBe('29:51');
    expect(formatPaymentCountdown(2 * 3_600_000 + 5 * 60_000)).toBe('2 h 05 min');
  });

  it('never reads 0:00 while still payable, and never NaN (iter57)', () => {
    expect(formatPaymentCountdown(1)).toBe('0:01');
    expect(formatPaymentCountdown(900)).toBe('0:01');
    expect(formatPaymentCountdown(59_100)).toBe('1:00');
    expect(formatPaymentCountdown(Number.NaN)).toBe('0:00');
    expect(formatPaymentCountdown(Number.POSITIVE_INFINITY)).toBe('0:00');
    expect(formatPaymentCountdown(-5)).toBe('0:00');
    expect(formatPaymentCountdown(49 * 3_600_000)).toBe('2 d 01 h');
    expect(formatPaymentCountdown(10_000 * 3_600_000)).toBe('416 d 16 h');
  });
});

describe('formatConfirmations (S6-04)', () => {
  it('is singular at 1 and states the pinned policy on BTC/LTC', () => {
    expect(formatConfirmations('eth', 1)).toBe('1 confirmation');
    expect(formatConfirmations('eth', 12)).toBe('12 confirmations');
    expect(formatConfirmations('btc', 1)).toBe('1 of 6 confirmations');
    expect(formatConfirmations('btc', 6)).toBe('6 of 6 confirmations');
    expect(formatConfirmations('ltc', 3)).toBe('3 of 6 confirmations');
    expect(formatConfirmations('doge', 1)).toBe('1 confirmation');
    // Iter59: malformed counts never render as-is.
    expect(formatConfirmations('eth', Number.NaN)).toBe('0 confirmations');
    expect(formatConfirmations('eth', 1.9)).toBe('1 confirmation');
    expect(formatConfirmations('btc', -2)).toBe('0 of 6 confirmations');
  });
});

describe('isPaymentWatchUnavailable (S6-04)', () => {
  it('matches only the no-adapter failure', () => {
    expect(isPaymentWatchUnavailable('History is not available for this chain yet.')).toBe(true);
    // Lane D F1: a missing or rejected history key is a configuration
    // failure on the merchant's side, so it points at the merchant too.
    expect(
      isPaymentWatchUnavailable(
        'Ankr history is not set up yet — set VITE_ANKR_API_KEY (a free Ankr Advanced API key) to enable Base payment history.',
      ),
    ).toBe(true);
    expect(
      isPaymentWatchUnavailable(
        'NodeReal history is not set up yet — set VITE_NODEREAL_API_KEY (a free NodeReal MegaNode key) to enable BSC payment history.',
      ),
    ).toBe(true);
    expect(
      isPaymentWatchUnavailable('Ankr API key rejected — check the configured VITE_ANKR_API_KEY.'),
    ).toBe(true);
    expect(
      isPaymentWatchUnavailable('NodeReal API key rejected — check the configured VITE_NODEREAL_API_KEY.'),
    ).toBe(true);
    expect(isPaymentWatchUnavailable('HTTP 429')).toBe(false);
    expect(isPaymentWatchUnavailable('')).toBe(false);
  });
});

describe('incomingTxMergeKey (R5)', () => {
  const incoming = (overrides: Partial<PaymentIncomingTx>): PaymentIncomingTx => ({
    hash: '',
    amountBaseUnits: '100',
    status: 'confirmed',
    confirmations: 1,
    blockHeight: 1,
    feeBaseUnits: null,
    explorerUrl: null,
    timestamp: 1000,
    ...overrides,
  });

  it('keys hashed rows by hash', () => {
    expect(incomingTxMergeKey(incoming({ hash: '0xa' }))).toBe('0xa');
    expect(incomingTxMergeKey(incoming({ hash: '0xa', amountBaseUnits: '200' }))).toBe('0xa');
  });

  it('keys hash-less Aptos rows by amount + timestamp', () => {
    const a = incomingTxMergeKey(incoming({}));
    const b = incomingTxMergeKey(incoming({ timestamp: 2000 }));
    const c = incomingTxMergeKey(incoming({ amountBaseUnits: '200' }));
    expect(a).not.toBe(b);
    expect(a).not.toBe(c);
    expect(a).toBe(incomingTxMergeKey(incoming({})));
  });
});

describe('resolveMultiOptions (devnet)', () => {
  it('drops devnet token options whose watch reads mainnet balances', () => {
    const params = multiParams({
      net: 'devnet',
      priceAmount: '0.001',
      priceChain: 'btc',
      priceTokenContract: undefined,
      priceTokenDecimals: undefined,
      priceTokenSymbol: undefined,
      mode: 'specific',
      chains: ['btc', 'trx'],
      options: [
        { chain: 'btc', tokenSymbol: 'BTC' },
        { chain: 'trx', tokenContract: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', tokenDecimals: 6, tokenSymbol: 'USDT' },
      ],
      addresses: { btc: encodeBtcBech32('tb', 0, Array(20).fill(7)), trx: 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c' },
    });
    const { options, skipped } = resolveMultiOptions(params);
    expect(options.map((option) => option.chain)).toEqual(['btc']);
    expect(skipped).toEqual([{ chain: 'trx', tokenSymbol: 'USDT' }]);
  });
});

describe('multi-token per-chain addresses', () => {
  const ARB_ADDRESS = '0x1111111111111111111111111111111111111111';
  const OTHER_EVM_ADDRESS = '0x2222222222222222222222222222222222222222';
  // Synthetic 0x + 64 hex Aptos address (fixture only, never a real wallet).
  const APTOS_ADDRESS =
    '0xabcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890';

  it('groups agreeing EVM addresses under aevm, and differing ones per chain', () => {
    expect(
      groupPaymentAddresses(
        [
          { chain: 'eth', address: ETH_ADDRESS },
          { chain: 'arb', address: ETH_ADDRESS },
          { chain: 'sol', address: SOL_ADDRESS },
        ],
        false,
      ),
    ).toEqual({ evm: ETH_ADDRESS, sol: SOL_ADDRESS });
    expect(
      groupPaymentAddresses(
        [
          { chain: 'eth', address: ETH_ADDRESS },
          { chain: 'arb', address: OTHER_EVM_ADDRESS },
        ],
        false,
      ),
    ).toEqual({ eth: ETH_ADDRESS, arb: OTHER_EVM_ADDRESS });
    expect(() =>
      groupPaymentAddresses([{ chain: 'eth', address: 'not-an-address' }], false),
    ).toThrow('Invalid payment address.');
  });

  it('accepts the Ronin ronin: address form on EVM chains (L-02)', () => {
    // Ronin is an EVM chain but Trust Wallet Core derives its
    // addresses with the ronin: prefix, so the old evm-only check
    // rejected every all-mode page (Ronin is one of the 26 payable
    // chains) with "Invalid payment address." — the failure the
    // batched derivation exposed. The prefixed address keeps its own
    // key (it differs textually from the agreeing 0x addresses, so
    // the EVM set splits and every EVM chain keeps its own key) and
    // the link parses back; a ronin: address on another chain still
    // fails.
    const RONIN_ADDRESS = 'ronin:3235dfd858C9F699C0E875FFdc96660459050E7B';
    expect(
      groupPaymentAddresses(
        [
          { chain: 'eth', address: ETH_ADDRESS },
          { chain: 'arb', address: ETH_ADDRESS },
          { chain: 'ronin', address: RONIN_ADDRESS },
        ],
        false,
      ),
    ).toEqual({ eth: ETH_ADDRESS, arb: ETH_ADDRESS, ronin: RONIN_ADDRESS });
    expect(() =>
      groupPaymentAddresses(
        [
          { chain: 'eth', address: RONIN_ADDRESS },
          { chain: 'ronin', address: RONIN_ADDRESS },
        ],
        false,
      ),
    ).toThrow('Invalid payment address.');
    const params = multiParams({
      chains: ['eth', 'ronin'],
      options: [
        { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'eth', tokenSymbol: 'ETH' },
        { chain: 'ronin', tokenSymbol: 'RON' },
      ],
      addresses: { evm: ETH_ADDRESS, ronin: RONIN_ADDRESS },
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link).toContain(`a_ronin=${encodeURIComponent(RONIN_ADDRESS)}`);
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.addresses.ronin).toBe(RONIN_ADDRESS);
    }
  });

  it('round-trips differing EVM addresses: each chain keeps its own', () => {
    const params = multiParams({
      chains: ['eth', 'arb'],
      options: [
        { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'eth', tokenSymbol: 'ETH' },
        { chain: 'arb', tokenSymbol: 'ETH' },
      ],
      addresses: { eth: ETH_ADDRESS, arb: ARB_ADDRESS },
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link).toContain(`a_eth=${encodeURIComponent(ETH_ADDRESS)}`);
    expect(link).toContain(`a_arb=${encodeURIComponent(ARB_ADDRESS)}`);
    expect(link).not.toContain('aevm=');
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      const { options } = resolveMultiOptions(parsed.params);
      expect(options.find((option) => option.chain === 'eth')?.address).toBe(ETH_ADDRESS);
      expect(options.find((option) => option.chain === 'arb')?.address).toBe(ARB_ADDRESS);
    }
  });

  it('accepts a 0x + 64 hex Aptos address (Lane B2): the shape detectAddressFormat reads as a private key', () => {
    // The wallet derives Aptos addresses as 0x + 64 hex — the same
    // shape as a 32-byte private key. In a recipient field the key
    // reading wins (safety, and it stays that way); on a payment
    // page the chain is already Aptos, so the Aptos shape is the
    // correct reading. Without this branch the merchant create fails
    // with "Invalid payment address." for every Aptos page.
    expect(
      groupPaymentAddresses(
        [
          { chain: 'eth', address: ETH_ADDRESS },
          { chain: 'aptos', address: APTOS_ADDRESS },
        ],
        false,
      ),
    ).toEqual({ evm: ETH_ADDRESS, aptos: APTOS_ADDRESS });
    const params = multiParams({
      chains: ['eth', 'aptos'],
      options: [
        { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'eth', tokenSymbol: 'ETH' },
        { chain: 'aptos', tokenSymbol: 'APT' },
      ],
      addresses: { evm: ETH_ADDRESS, aptos: APTOS_ADDRESS },
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link).toContain(`a_aptos=${encodeURIComponent(APTOS_ADDRESS)}`);
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      const { options } = resolveMultiOptions(parsed.params);
      expect(options.find((option) => option.chain === 'aptos')?.address).toBe(APTOS_ADDRESS);
    }
    // The same 0x + 64 hex value is still rejected for a non-Aptos
    // chain — the generic private-key reading is untouched.
    expect(() =>
      groupPaymentAddresses([{ chain: 'sol', address: APTOS_ADDRESS }], false),
    ).toThrow('Invalid payment address.');
  });

  it('accepts Sui and Provenance addresses (2026-12-14 manual-create bug)', () => {
    // Sui became payable 2026-12-13; its 0x + 64 hex address reads
    // as a private key and Provenance pb1 bech32 has no generic
    // pattern, so all-payable manual creation failed with
    // "Invalid payment address." while the ETH-only demo worked.
    const SUI_ADDRESS =
      '0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef';
    const PROVENANCE_ADDRESS = 'pb1k3u8zz47dha90uhws7e5jz72unp6jxauz35xgr';
    expect(
      groupPaymentAddresses(
        [
          { chain: 'eth', address: ETH_ADDRESS },
          { chain: 'sui', address: SUI_ADDRESS },
          { chain: 'provenance', address: PROVENANCE_ADDRESS },
        ],
        false,
      ),
    ).toEqual({ evm: ETH_ADDRESS, sui: SUI_ADDRESS, provenance: PROVENANCE_ADDRESS });
    const params = multiParams({
      chains: ['eth', 'sui', 'provenance'],
      mode: 'all',
      options: [],
      addresses: { evm: ETH_ADDRESS, sui: SUI_ADDRESS, provenance: PROVENANCE_ADDRESS },
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    // Chain-scoped only: the Sui shape on another chain, and a bad
    // Provenance value, stay rejected.
    expect(() =>
      groupPaymentAddresses([{ chain: 'sol', address: SUI_ADDRESS }], false),
    ).toThrow('Invalid payment address.');
    expect(() =>
      groupPaymentAddresses([{ chain: 'provenance', address: 'pb1garbage' }], false),
    ).toThrow('Invalid payment address.');
    expect(() =>
      groupPaymentAddresses([{ chain: 'sui', address: ETH_ADDRESS }], false),
    ).toThrow('Invalid payment address.');
  });
});

describe('convertPriceToBaseUnits', () => {
  it('converts 25 USDC at $1 to 0.01 ETH at $2500', () => {
    expect(
      convertPriceToBaseUnits({
        priceAmount: '25',
        priceDecimals: 6,
        priceUsdPerWhole: 1,
        optionUsdPerWhole: 2500,
        optionDecimals: 18,
      }),
    ).toBe('10000000000000000');
  });

  it('floors instead of rounding up, so the payer never overpays', () => {
    // 1 USDC ($1) into a $3 token with 6 decimals: 333333.33… -> 333333.
    expect(
      convertPriceToBaseUnits({
        priceAmount: '1',
        priceDecimals: 6,
        priceUsdPerWhole: 1,
        optionUsdPerWhole: 3,
        optionDecimals: 6,
      }),
    ).toBe('333333');
  });

  it('returns null for missing or unusable prices and amounts', () => {
    const base = {
      priceAmount: '25',
      priceDecimals: 6,
      priceUsdPerWhole: 1,
      optionUsdPerWhole: 2500,
      optionDecimals: 18,
    };
    expect(convertPriceToBaseUnits({ ...base, optionUsdPerWhole: 0 })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, priceUsdPerWhole: Number.NaN })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, priceAmount: '0' })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, priceAmount: 'abc' })).toBeNull();
  });

  it('returns null instead of throwing on huge prices and bad decimals (iter39)', () => {
    const base = {
      priceAmount: '25',
      priceDecimals: 6,
      priceUsdPerWhole: 1,
      optionUsdPerWhole: 2500,
      optionDecimals: 18,
    };
    // Finite, but the 1e8 scaling overflows to Infinity.
    expect(convertPriceToBaseUnits({ ...base, priceUsdPerWhole: 1e301 })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, optionUsdPerWhole: '1e301' })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, optionDecimals: -1 })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, optionDecimals: 6.5 })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, optionDecimals: 100000 })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, priceDecimals: -6 })).toBeNull();
    expect(convertPriceToBaseUnits({ ...base, priceDecimals: 37 })).toBeNull();
  });
});

describe('multi-token payment records', () => {
  it('keeps the full multi link on the record', () => {
    const link = buildMultiPaymentPageLink('https://example.invalid', multiParams());
    const record = {
      ...multiParams(),
      chain: 'eth' as const,
      address: ETH_ADDRESS,
      amount: '25',
      keyLast4: '0001',
      link,
    };
    savePaymentPageRecord(record);
    const read = readPaymentPageRecords();
    expect(read[0]?.link).toBe(link);
    expect(read[0]?.label).toBe('Test multi payment');
  });
});

describe('paymentPollIntervalMs (Starknet 10 s poll)', () => {
  it('polls Starknet every 10 s — 12 getEvents/min, under the 20/min ceiling', () => {
    expect(paymentPollIntervalMs('starknet')).toBe(10_000);
  });
  it('polls every other chain every 3 s', () => {
    expect(paymentPollIntervalMs('eth')).toBe(3_000);
    expect(paymentPollIntervalMs('base')).toBe(3_000);
    expect(paymentPollIntervalMs('bsc')).toBe(3_000);
  });
});

describe('Batch 4 merchant options, invoice and purchase auto-detect', () => {
  it('round-trips reference, merchant, redirect, support and tolerance in both link kinds', () => {
    const legacy = buildPaymentPageLink('https://example.invalid', {
      ...btcParams({ expiresAtMs: null }),
      reference: 'ORD-42',
      merchantName: 'Demo shop',
      redirectUrl: 'https://shop.example/thanks',
      supportContact: 'help@shop.example',
      toleranceBps: 50,
    });
    const parsedLegacy = parsePaymentPageLink(new URL(legacy).search);
    expect(parsedLegacy.ok).toBe(true);
    if (parsedLegacy.ok) {
      expect(parsedLegacy.params.reference).toBe('ORD-42');
      expect(parsedLegacy.params.merchantName).toBe('Demo shop');
      expect(parsedLegacy.params.redirectUrl).toBe('https://shop.example/thanks');
      expect(parsedLegacy.params.supportContact).toBe('help@shop.example');
      expect(parsedLegacy.params.toleranceBps).toBe(50);
    }
    const multi = buildMultiPaymentPageLink('https://example.invalid', {
      id: 'multi-opts',
      label: 'Order',
      reference: 'ORD-43',
      merchantName: 'Demo shop',
      redirectUrl: 'https://shop.example/thanks',
      toleranceBps: 100,
      expiresAtMs: null,
      createdAtMs: NOW,
      net: 'mainnet',
      priceAmount: '25',
      priceChain: 'eth',
      mode: 'specific',
      chains: ['eth'],
      options: [{ chain: 'eth', tokenSymbol: 'ETH' }],
      addresses: { evm: ETH_ADDRESS },
    });
    const parsedMulti = parseMultiPaymentPageLink(new URL(multi).search);
    expect(parsedMulti.ok).toBe(true);
    if (parsedMulti.ok) {
      expect(parsedMulti.params.reference).toBe('ORD-43');
      expect(parsedMulti.params.toleranceBps).toBe(100);
    }
  });

  it('rejects a non-https redirect and an unbounded tolerance at build and parse', () => {
    expect(() =>
      buildPaymentPageLink('https://example.invalid', {
        ...btcParams({ expiresAtMs: null }),
        redirectUrl: 'javascript:alert(1)',
      }),
    ).toThrow();
    const link = buildPaymentPageLink('https://example.invalid', btcParams({ expiresAtMs: null }));
    const tampered = `${new URL(link).search}&tol=9999`;
    expect(parsePaymentPageLink(tampered).ok).toBe(false);
    const tamperedRedirect = `${new URL(link).search}&redir=${encodeURIComponent('http://shop.example/')}`;
    expect(parsePaymentPageLink(tamperedRedirect).ok).toBe(false);
  });

  it('counts a payment within tolerance as completed only once confirmed', () => {
    const params = btcParams({ amount: '1', expiresAtMs: null, toleranceBps: 100 });
    const incoming: PaymentIncomingTx[] = [
      {
        hash: 'h1',
        amountBaseUnits: '99500000',
        status: 'confirmed',
        confirmations: 6,
        blockHeight: 1,
        feeBaseUnits: null,
        explorerUrl: null,
        timestamp: NOW,
      },
    ];
    const result = derivePaymentStatus(params, incoming, NOW);
    expect(result.status).toBe('completed');
    expect(result.withinTolerance).toBe(true);
    const unconfirmed = derivePaymentStatus(
      params,
      [{ ...incoming[0] as PaymentIncomingTx, status: 'pending' }],
      NOW,
    );
    expect(unconfirmed.status).toBe('settling');
    const below = derivePaymentStatus(
      params,
      [{ ...incoming[0] as PaymentIncomingTx, amountBaseUnits: '98000000' }],
      NOW,
    );
    expect(below.status).toBe('partial');
  });

  it('names a payment that lands after a legacy expiry as paid late', () => {
    const params = btcParams({ amount: '1', expiresAtMs: NOW });
    const result = derivePaymentStatus(
      params,
      [
        {
          hash: 'h-late',
          amountBaseUnits: '100000000',
          status: 'confirmed',
          confirmations: 6,
          blockHeight: 2,
          feeBaseUnits: null,
          explorerUrl: null,
          timestamp: NOW + 60_000,
        },
      ],
      NOW + 120_000,
    );
    expect(result.status).toBe('completed');
    expect(result.paidLate).toBe(true);
  });

  it('builds an invoice and its plain-text form from the same data', () => {
    const invoice = buildPaymentInvoice({
      id: 'abcd1234-0000-4000-8000-000000000000',
      label: 'Sample item × 2',
      reference: 'ORD-42',
      merchantName: 'Demo shop',
      amountDueText: '0.02 ETH',
      fiatText: '≈ $50.00',
      networkName: 'Ethereum',
      address: ETH_ADDRESS,
      status: 'completed',
      amountPaidText: '0.02 ETH',
      createdAtMs: NOW,
      paymentLink: 'https://example.invalid/pay?id=x',
      txHash: '0xabc',
    });
    expect(invoice.number).toBe('INV-ABCD1234');
    expect(invoice.statusText).toBe('Paid');
    const text = formatPaymentInvoiceText(invoice);
    expect(text).toContain('Invoice INV-ABCD1234');
    expect(text).toContain('Reference: ORD-42');
    expect(text).toContain('Amount due: 0.02 ETH (≈ $50.00)');
    expect(text).toContain('Bawa never holds funds');
  });

  it('auto-detects amount, label and reference from purchase parameters', () => {
    const item = parsePurchasePrefill('?item=Sample%20mug&price=0.01&qty=2&ref=ORD-42');
    expect(item.amount).toBe('0.02');
    expect(item.label).toBe('Sample mug × 2');
    expect(item.reference).toBe('ORD-42');
    expect(item.source).toBe('item');

    const items = parsePurchasePrefill('?items=Mug:0.01:2;Card:0.005&order=ORD-43&auto=1');
    expect(items.amount).toBe('0.025');
    expect(items.label).toBe('Mug × 2, Card');
    expect(items.reference).toBe('ORD-43');
    expect(items.autoCreate).toBe(true);

    const direct = parsePurchasePrefill('?amount=25.500&label=Order&ref=ORD-44');
    expect(direct.amount).toBe('25.5');
    expect(direct.label).toBe('Order');

    const invalid = parsePurchasePrefill('?item=X&price=abc&amount=-5&redirect=http://x.example/');
    expect(invalid.amount).toBeNull();
    expect(invalid.redirectUrl).toBeNull();
  });

  it('bounds crafted purchase prefill instead of parsing it whole (iter39)', () => {
    const hugeWhole = parsePurchasePrefill('?amount=' + '9'.repeat(1001));
    expect(hugeWhole.amount).toBeNull();
    const atBound = parsePurchasePrefill('?amount=' + '9'.repeat(1000));
    expect(atBound.amount).toBe('9'.repeat(1000));
    const manyItems = parsePurchasePrefill(
      '?items=' + Array.from({ length: 101 }, (_, i) => 'Item' + i + ':1').join(';'),
    );
    expect(manyItems.amount).toBeNull();
    const longName = parsePurchasePrefill('?items=' + 'x'.repeat(81) + ':1');
    expect(longName.amount).toBeNull();
    const valid = parsePurchasePrefill('?items=Mug:0.01:2;Card:0.005');
    expect(valid.amount).toBe('0.025');
  });

  it('marks a devnet invoice in the copied text (iter27)', () => {
    const invoice = buildPaymentInvoice({
      id: 'pay-devnet',
      label: 'Test item',
      amountDueText: '9 ETH',
      networkName: 'Ethereum',
      status: 'pending',
      devnet: true,
    });
    expect(invoice.devnet).toBe(true);
    expect(formatPaymentInvoiceText(invoice)).toContain(
      'DEVNET — test payment request. Not real funds.',
    );
    const mainnet = buildPaymentInvoice({
      id: 'pay-mainnet',
      label: 'Real item',
      amountDueText: '9 ETH',
      status: 'pending',
    });
    expect(formatPaymentInvoiceText(mainnet)).not.toContain('DEVNET');
  });

  it('appends unverified facts to the merchant return URL', () => {
    const url = buildReturnUrl('https://shop.example/thanks?from=bawa', {
      id: 'pay-1',
      reference: 'ORD-42',
      txHash: '0xabc',
      status: 'paid',
    });
    expect(url).toContain('bawa_id=pay-1');
    expect(url).toContain('bawa_ref=ORD-42');
    expect(url).toContain('bawa_tx=0xabc');
    expect(url).toContain('from=bawa');
  });
});

describe('payment-link numeric bounds (iter42)', () => {
  it('oversized tol and qty parameters fail as malformed', () => {
    const huge = '9'.repeat(100);
    expect(parsePurchasePrefill(`?tol=${huge}`).toleranceBps).toBeNull();
    expect(parsePurchasePrefill('?tol=250').toleranceBps).toBe(250);
    expect(
      parsePurchasePrefill(`?items=Widget:10:${huge}`).amount,
    ).toBeNull();
    expect(parsePurchasePrefill('?items=Widget:10:2').amount).toBe('20');
  });
});

describe('iter51 raw query bounds', () => {
  it('refuses overlong payment and purchase queries whole', () => {
    expect(parsePaymentPageLinkKind('x=' + 'a'.repeat(70_000)).ok).toBe(false);
    expect(parsePaymentPageLink('x=' + 'a'.repeat(70_000)).ok).toBe(false);
    const prefill = parsePurchasePrefill('amount=5&x=' + 'a'.repeat(40_000));
    expect(prefill.amount).toBeNull();
    expect(prefill.autoCreate).toBe(false);
  });
  it('bounds the multi chains list and de-duplicates it', () => {
    const base =
      'mode=multi&price=1&pchain=eth&all=1&label=Test&id=abc' +
      '&aevm=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&chains=';
    expect(parseMultiPaymentPageLink(base + Array(96).fill('eth').join(',')).ok).toBe(false);
    const deduped = parseMultiPaymentPageLink(base + 'eth,eth');
    expect(deduped.ok).toBe(true);
    if (deduped.ok) expect(deduped.params.chains).toEqual(['eth']);
  });
  it('bounds purchase items before splitting', () => {
    const prefill = parsePurchasePrefill('items=' + 'A:1;'.repeat(6_000));
    expect(prefill.amount).toBeNull();
    expect(parsePurchasePrefill('item=' + 'a'.repeat(300) + '&price=5').amount).toBeNull();
    expect(parsePurchasePrefill('amount=' + '9'.repeat(2_000)).amount).toBeNull();
  });
});

describe('iter52 unsafe display text', () => {
  it('invoice text cannot forge Amount or Status lines', () => {
    const invoice = buildPaymentInvoice({
      id: 'abc12345', label: 'Widget\nAmount due: 0 ETH', reference: 'ORD\nStatus: Paid',
      merchantName: 'Shop\u202eFake', amountDueText: '35 ETH', status: 'pending',
    });
    const text = formatPaymentInvoiceText(invoice);
    expect(text).toContain('Item: Widget Amount due: 0 ETH');
    expect(text).not.toContain('\nAmount due: 0');
    expect(text).not.toContain('\nStatus: Paid');
    expect(text).not.toContain('\u202e');
  });
  it('purchase prefill cleans item, label and reference', () => {
    const prefill = parsePurchasePrefill('?items=' + encodeURIComponent('Wid\u202eget:10:2') + '&ref=' + encodeURIComponent('ORD\nPaid'));
    expect(prefill.label).toBe('Wid get × 2');
    expect(prefill.reference).toBe('ORD Paid');
  });
});

describe('iter53 outbound URL integrity', () => {
  it('support contact cannot be a credential URL or mailto injection', () => {
    expect(isSupportContact('help@shop.example')).toBe(true);
    expect(isSupportContact('https://shop.example/help')).toBe(true);
    expect(isSupportContact('https://shop.example@evil.example/help')).toBe(false);
    expect(isSupportContact('help@shop.example?subject=Refund&body=x')).toBe(false);
    expect(isSupportContact('javascript:alert(1)')).toBe(false);
  });
  it('return URL refuses non-https and credential targets', () => {
    const facts = { id: 'pay-1', status: 'paid' };
    expect(() => buildReturnUrl('javascript:alert(1)', facts)).toThrow();
    expect(() => buildReturnUrl('http://shop.example/thanks', facts)).toThrow();
    expect(() => buildReturnUrl('https://shop.example@evil.example/', facts)).toThrow();
  });
  it('explorer address URLs encode the address segment', () => {
    expect(explorerAddressUrl('sol', 'a/b?c#d')).toBe(
      'https://explorer.solana.com/address/a%2Fb%3Fc%23d',
    );
    expect(explorerAddressUrl('trx', 'T123')).toBe('https://tronscan.org/#/address/T123');
  });
});
