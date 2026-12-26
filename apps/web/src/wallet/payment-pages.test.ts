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
  formatHumanAmountNumber,
  formatHumanPaymentAmount,
  paymentProgressPercent,
  paymentProgressPercentText,
  formatConfirmations,
  formatLastChecked,
  formatPaymentCountdown,
  groupExactAmountText,
  groupPaymentAddresses,
  isPaymentWatchUnavailable,
  isSamePaymentToken,
  isValidMultiPaymentAddress,
  multiPriceBaseUnits,
  multiPriceDecimals,
  multiPriceSymbol,
  parseMultiPaymentPageLink,
  parsePaymentPageLinkKind,
  paymentAddressGroup,
  resolveMultiOptions,
  validateMultiPaymentPageParams,
  derivePaymentStatus as derivePaymentStatusCore,
  consumedPaymentHashesFor,
  markPaymentHashConsumed,
  formatPaymentAmount,
  explorerAddressUrl,
  incomingTxMergeKey,
  mergeIncomingTxs,
  withTransferIds,
  isSupportContact,
  newPaymentId,
  parsePaymentPageLink,
  paymentDecimals,
  paymentExpectedBaseUnits,
  paymentPageExpiryState,
  paymentSymbol,
  PAYMENT_FIRST_CHECK_DEADLINE_MS,
  PAYMENT_POLL_BUDGET_MS,
  paymentPollIntervalMs,
  paymentSetTxs,
  paymentStatusLabel,
  paymentStatusText,
  paymentBreakdownText,
  paymentOptionKey,
  canonicalPaymentAmountText,
  invoiceNumberFor,
  pinnedAllModeOptions,
  isValidProviderBaseUnits,
  safeExplorerUrl,
  readPaymentPageRecords,
  savePaymentPageRecord,
  removePaymentPageRecord,
  clearPaymentPageRecords,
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

/**
 * A003: verdicts are a required derive argument. Tests that do
 * not pass verdicts get settlement-eligible verdicts for every
 * hashed row (the confirmed-chain-view case); tests for the
 * fail-closed path pass an explicit map.
 */
function derivePaymentStatus(
  params: PaymentPageParams,
  incoming: readonly PaymentIncomingTx[],
  nowMs: number,
  verdicts?: ReadonlyMap<
    string,
    import('./payment-confirmation').PaymentPolicyVerdict
  >,
  consumedHashes?: ReadonlySet<string>,
) {
  const map =
    verdicts ??
    new Map(
      incoming
        .filter((row) => row.hash !== '')
        .map((row) => [
          row.hash.toLowerCase(),
          {
            state: row.status === 'confirmed' ? ('confirmed' as const) : ('seen' as const),
            settlementEligible: row.status === 'confirmed',
            confirmations: 12,
            reason: 'test verdict',
          },
        ]),
    );
  return derivePaymentStatusCore(params, incoming, nowMs, map, consumedHashes);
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

  it('validates a known token amount at verified decimals, not a spoofed dec', () => {
    const base = (amount: string, dec: string) =>
      `?chain=eth&to=${ETH_ADDRESS}&amount=${amount}&token=${USDC_ETH}` +
      `&dec=${dec}&sym=BTC&label=x&id=1`;
    // 7 fraction digits is valid at a spoofed dec=18 but not at
    // USDC's verified 6 — it must not parse and then price to 0.
    expect(parsePaymentPageLink(base('25.1234567', '18')).ok).toBe(false);
    // A spoofed low dec must not falsely reject a valid amount.
    const parsed = parsePaymentPageLink(base('25.5', '0'));
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(paymentExpectedBaseUnits(parsed.params)).toBe('25500000');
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
    ).toThrow(/Invalid payment address/);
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

  it('P3: unavailable or missing verdict on a chain-view chain fails closed (C-M07)', () => {
    // A failed chain-view fetch must not fall back to the adapter's
    // any-depth confirmed: settling, and no paid return, until a
    // settlement-eligible verdict lands. Same for a verdict that
    // has not landed yet (empty map — the payer pages' first paint).
    const paid = tx({ amountBaseUnits: '5000000000' });
    const unavailable = derivePaymentStatus(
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
            reason: 'Chain view fetch failed.',
          },
        ],
      ]),
    );
    expect(unavailable.status).toBe('settling');
    expect(unavailable.autoRedirectAllowed).toBe(false);
    const missing = derivePaymentStatus(btcParams(), [paid], NOW, new Map());
    expect(missing.status).toBe('settling');
    expect(missing.autoRedirectAllowed).toBe(false);
    // Hash-less balance-watch rows have no verdict to fetch and no
    // synthetic timestamp. Detection is not confirmation (README):
    // even stamped 'confirmed' by a watcher, a balance-detected
    // token payment never completes, never auto-redirects, and
    // reads "Detected — verify on-chain".
    const balanceWatch = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null }),
      [tx({ hash: '', amountBaseUnits: '25000000', timestamp: null, status: 'confirmed', detection: 'balance' })],
      NOW,
      new Map(),
    );
    expect(balanceWatch.status).toBe('settling');
    expect(balanceWatch.balanceDetected).toBe(true);
    expect(balanceWatch.autoRedirectAllowed).toBe(false);
    expect(balanceWatch.completingTx?.timestamp).toBeNull();
    expect(
      paymentStatusLabel(balanceWatch.status, false, false, balanceWatch.balanceDetected),
    ).toBe('Detected — verify on-chain');
    // The shape backstop: a caller that forgets the provenance
    // flag still cannot complete on a hash-less, timestamp-less
    // token row.
    const unflagged = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null }),
      [tx({ hash: '', amountBaseUnits: '25000000', timestamp: null, status: 'confirmed' })],
      NOW,
      new Map(),
    );
    expect(unflagged.status).toBe('settling');
    expect(unflagged.balanceDetected).toBe(true);
    // Overpayment by balance is settling too, never overpaid.
    const over = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null }),
      [tx({ hash: '', amountBaseUnits: '30000000', timestamp: null, status: 'confirmed', detection: 'balance' })],
      NOW,
      new Map(),
    );
    expect(over.status).toBe('settling');
    expect(over.autoRedirectAllowed).toBe(false);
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
    const first = { ...btcParams(), createdAtMs: NOW, id: 'one', keyLast4: '0001' };
    const second = { ...btcParams(), createdAtMs: NOW, id: 'two', keyLast4: '0002' };
    savePaymentPageRecord(first);
    savePaymentPageRecord(second);
    const records = readPaymentPageRecords();
    expect(records.map((record) => record.id)).toEqual(['two', 'one']);
    expect(records[0]?.keyLast4).toBe('0002');
  });

  it('re-saving the same id replaces it instead of duplicating', () => {
    const record = { ...btcParams(), createdAtMs: NOW, id: 'one', keyLast4: '0001' };
    savePaymentPageRecord(record);
    savePaymentPageRecord({ ...record, label: 'Updated label' });
    const records = readPaymentPageRecords();
    expect(records).toHaveLength(1);
    expect(records[0]?.label).toBe('Updated label');
  });

  it('reports session-only when storage refuses the write (iter24)', () => {
    const record = { ...btcParams(), createdAtMs: NOW, id: 'quota', keyLast4: null };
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
    const record = { ...btcParams(), createdAtMs: NOW, keyLast4: null };
    expect(paymentPageExpiryState(record, NOW)).toBe('active');
    expect(paymentPageExpiryState(record, NOW + 31 * 60_000)).toBe('expired');
  });

  it('drops crafted records the link builder would refuse (iter45)', () => {
    const good = { ...btcParams(), createdAtMs: NOW, id: 'good', keyLast4: '0001' };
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

  it('a known pricing token cannot be relabelled or redenominated by psym/pdec', () => {
    const spoofed = multiParams({
      priceTokenDecimals: 18,
      priceTokenSymbol: 'BTC',
    });
    expect(multiPriceDecimals(spoofed)).toBe(6);
    expect(multiPriceSymbol(spoofed)).toBe('USDC');
    expect(multiPriceBaseUnits(spoofed)).toBe('25000000');
    // Build writes the verified values, and a hand-edited price
    // valid only at the spoofed pdec is rejected at parse.
    const link = buildMultiPaymentPageLink('https://example.invalid', spoofed);
    expect(link).toContain('pdec=6');
    expect(link).toContain('psym=USDC');
    const edited = link.replace('price=25', 'price=25.1234567');
    expect(parseMultiPaymentPageLink(new URL(edited).search).ok).toBe(false);
  });

  it('round-trips an all-tokens page with its pinned option set (A31)', () => {
    const params = multiParams({ mode: 'all', options: [] });
    const link = buildMultiPaymentPageLink('https://example.invalid/', params);
    expect(link).toContain('all=1');
    expect(link).not.toContain('opt=');
    expect(link).toContain('pin=');
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.mode).toBe('all');
      expect(parsed.params.options).toEqual([]);
      expect(parsed.params.pinnedOptions?.length).toBeGreaterThan(0);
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
    ).toThrow(/Invalid payment address/);
  });

  it('refuses a devnet single link instead of paying it as mainnet', () => {
    const single =
      '?chain=eth&net=devnet&to=0x8f3e2a1b4c5d6e7f8091a2b3c4d5e6f708192a3b&amount=0.01&label=Sample+order&name=Sample+Shop&ref=ORD-42&id=pay-dev-single';
    const parsed = parsePaymentPageLink(single);
    expect(parsed.ok).toBe(false);
    if (!parsed.ok) expect(parsed.reason).toContain('devnet test link');
    expect(parsePaymentPageLink(single.replace('devnet', 'testnet')).ok).toBe(false);
    expect(parsePaymentPageLink(single.replace('net=devnet&', '')).ok).toBe(true);
  });

  it('refuses the zero address and a token listed twice (round 89)', () => {
    const zero = '0x0000000000000000000000000000000000000000';
    const single = `?chain=eth&to=${zero}&amount=0.01&label=Order&id=r89-zero`;
    const parsed = parsePaymentPageLink(single);
    expect(parsed.ok).toBe(false);
    if (!parsed.ok) expect(parsed.reason).toContain('zero address');
    const multi =
      '?mode=multi&price=25&pchain=eth&ptoken=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48&pdec=6&psym=USDC' +
      '&opt=eth%7CETH%7C%7C&opt=eth%7CETH%7C%7C&aevm=0x8f3e2a1b4c5d6e7f8091a2b3c4d5e6f708192a3b&label=Order&id=r89-dup';
    const parsedMulti = parseMultiPaymentPageLink(multi);
    expect(parsedMulti.ok).toBe(false);
    if (!parsedMulti.ok) expect(parsedMulti.reason).toContain('twice');
    const multiZero = multi.replace(
      '&opt=eth%7CETH%7C%7C&opt=eth%7CETH%7C%7C&aevm=0x8f3e2a1b4c5d6e7f8091a2b3c4d5e6f708192a3b',
      `&opt=eth%7CETH%7C%7C&aevm=${zero}`,
    );
    expect(parseMultiPaymentPageLink(multiZero).ok).toBe(false);
    const roninZero =
      '?chain=ronin&to=ronin%3A0000000000000000000000000000000000000000&amount=1&label=Order&id=r92-ronin0';
    expect(parsePaymentPageLink(roninZero).ok).toBe(false);
    for (const [chain, to] of [
      ['trx', 'T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb'],
      ['btc', '1111111111111111111114oLvT2'],
      ['sol', '11111111111111111111111111111111'],
      ['ton', 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c'],
    ] as const) {
      const link = `?chain=${chain}&to=${to}&amount=1&label=Order&id=r94-${chain}0`;
      expect(parsePaymentPageLink(link).ok).toBe(false);
    }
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
    ).toThrow(/Invalid payment address/);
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
    ).toThrow(/Invalid payment address/);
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
    ).toThrow(/Invalid payment address/);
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
    ).toThrow(/Invalid payment address/);
    expect(() =>
      groupPaymentAddresses([{ chain: 'provenance', address: 'pb1garbage' }], false),
    ).toThrow(/Invalid payment address/);
    expect(() =>
      groupPaymentAddresses([{ chain: 'sui', address: ETH_ADDRESS }], false),
    ).toThrow(/Invalid payment address/);
  });

  it('single-chain links round-trip for aptos/sui/provenance/starknet/ronin (iter16)', () => {
    const cases = [
      ['aptos', '0xabcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890'],
      ['sui', '0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef'],
      ['provenance', 'pb1k3u8zz47dha90uhws7e5jz72unp6jxauz35xgr'],
      ['starknet', STARKNET_ADDRESS],
      ['ronin', 'ronin:3235dfd858C9F699C0E875FFdc96660459050E7B'],
    ] as const;
    for (const [chain, address] of cases) {
      const link = buildPaymentPageLink(
        'https://example.invalid',
        btcParams({ chain, address, amount: '1.5' }),
      );
      const parsed = parsePaymentPageLink(new URL(link).search);
      expect(parsed.ok, chain).toBe(true);
      if (parsed.ok) {
        expect(parsed.params.chain, chain).toBe(chain);
        expect(parsed.params.address, chain).toBe(address);
        expect(parsed.params.amount, chain).toBe('1.5');
      }
    }
    // Chain-scoped only: an Aptos-shaped value on eth stays refused.
    expect(() =>
      buildPaymentPageLink(
        'https://example.invalid',
        btcParams({
          chain: 'eth',
          address: '0xabcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
          amount: '1.5',
        }),
      ),
    ).toThrow();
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
      createdAtMs: NOW,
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

describe('iter17 first-check deadline', () => {
  it('bounds the B-01 gate inside the poll budget', () => {
    expect(PAYMENT_FIRST_CHECK_DEADLINE_MS).toBe(20_000);
    expect(PAYMENT_FIRST_CHECK_DEADLINE_MS).toBeLessThan(PAYMENT_POLL_BUDGET_MS);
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
    expect(invoice.number).toBe('INV-ABCD1234000040008000000000000000');
    expect(invoice.statusText).toBe('Paid');
    const text = formatPaymentInvoiceText(invoice);
    expect(text).toContain('Invoice INV-ABCD1234000040008000000000000000');
    expect(text).toContain('Reference: ORD-42');
    expect(text).toContain('Total: 0.02 ETH (≈ $50.00)');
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
    // A first item name at the label cap plus " + N more" stays
    // inside the cap, so the prefilled form can create as filled.
    const capped = parsePurchasePrefill(
      '?items=' + 'x'.repeat(80) + ':1;Card:1',
    );
    expect(capped.label).not.toBeNull();
    expect((capped.label ?? '').length).toBeLessThanOrEqual(80);
    expect(capped.label).toContain('+ 1 more');
  });

  it('carries the unverified token contract in the copied invoice', () => {
    const invoice = buildPaymentInvoice({
      id: 'pay-unknown-token',
      label: 'Sample order',
      amountDueText: '25 Token',
      networkName: 'Ethereum',
      status: 'pending',
      unverifiedTokenContract: '0x1111111111111111111111111111111111111111',
    });
    expect(formatPaymentInvoiceText(invoice)).toContain(
      "Token contract (not in Bawa's verified list — check it before paying): 0x1111111111111111111111111111111111111111",
    );
    const verified = buildPaymentInvoice({
      id: 'pay-verified-token',
      label: 'Sample order',
      amountDueText: '25 USDC',
      status: 'pending',
    });
    expect(formatPaymentInvoiceText(verified)).not.toContain('Token contract');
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
  it('refuses an unknown payment mode instead of reinterpreting it', () => {
    const legacy =
      'chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e' +
      '&amount=0.01&label=Test&id=abc';
    expect(parsePaymentPageLinkKind(legacy).ok).toBe(true);
    const unknown = parsePaymentPageLinkKind('mode=banana&' + legacy);
    expect(unknown.ok).toBe(false);
    if (!unknown.ok) expect(unknown.reason).toContain('unknown payment mode');
    expect(parsePaymentPageLinkKind('mode=&' + legacy).ok).toBe(false);
    expect(parsePaymentPageLinkKind('mode=MULTI&' + legacy).ok).toBe(false);
  });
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
    const facts = { id: 'pay-1', status: 'paid' as const };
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


describe('iter80 human payment amount (preview)', () => {
  it('caps an 18-decimal remainder at 6 fraction digits with approx', () => {
    expect(formatHumanAmountNumber('3343011664638323', 18)).toBe('\u2248 0.003343');
  });
  it('keeps a tiny amount exact instead of shrinking it', () => {
    expect(formatHumanAmountNumber('1234', 8)).toBe('0.00001234');
  });
  it('leaves a human amount untouched, grouped', () => {
    expect(formatHumanAmountNumber('12500000000000000000000', 18)).toBe('12,500');
    expect(formatHumanAmountNumber('10000000000000000', 18)).toBe('0.01');
  });
  it('never rounds up', () => {
    expect(formatHumanAmountNumber('1999999999999999999', 18)).toBe('\u2248 1.999999');
  });
  it('adds the symbol', () => {
    expect(
      formatHumanPaymentAmount({ chain: 'eth' }, '3343011664638323'),
    ).toBe('\u2248 0.003343 ETH');
  });
  it('a known token contract cannot be relabelled by the link', () => {
    const spoofed = {
      chain: 'eth' as const,
      tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      tokenDecimals: 18,
      tokenSymbol: 'BTC',
    };
    expect(paymentDecimals(spoofed as never)).toBe(6);
    expect(formatHumanPaymentAmount(spoofed, '25000000')).toBe('25 USDC');
  });
  it('groups exact amount text; long fractions group in fours (B-25)', () => {
    expect(groupExactAmountText('12500 ETH')).toBe('12,500 ETH');
    expect(groupExactAmountText('1000000.123456789 USDC')).toBe(
      '1,000,000.1234\u20095678\u20099 USDC',
    );
    expect(groupExactAmountText('0.000000000000000001 ETH')).toBe(
      '0.0000\u20090000\u20090000\u20090000\u200901 ETH',
    );
    // Short fractions stay exactly as written.
    expect(groupExactAmountText('0.006656 ETH')).toBe('0.006656 ETH');
    expect(groupExactAmountText('0.01 ETH')).toBe('0.01 ETH');
    expect(groupExactAmountText('25 USDC')).toBe('25 USDC');
    expect(groupExactAmountText('00012500 ETH')).toBe('12,500 ETH');
    expect(groupExactAmountText('0000.5000 ETH')).toBe('0.5000 ETH');
  });
  it('B-25: percent text floors to one decimal, never overstates', () => {
    expect(paymentProgressPercentText('9999', '10000')).toBe('99.9');
    expect(paymentProgressPercentText('6656', '10000')).toBe('66.6');
    expect(paymentProgressPercentText('1', '100000')).toBe('<0.1');
    expect(paymentProgressPercentText('5000', '10000')).toBe('50');
    expect(paymentProgressPercentText('10000', '10000')).toBe('100');
  });
  it('progress percent floors and caps', () => {
    expect(paymentProgressPercent('6656988335361677', '10000000000000000')).toBe(66);
    expect(paymentProgressPercent('0', '100')).toBe(0);
    expect(paymentProgressPercent('150', '100')).toBe(100);
    expect(paymentProgressPercent('1', '0')).toBe(0);
    expect(paymentProgressPercent('x', '100')).toBe(0);
  });
});

describe('iter80 cleaned-empty display text (preview round 54)', () => {
  it('build refuses bidi-only label, merchant, reference and symbol', () => {
    const bidi = '\u202e';
    expect(() =>
      buildPaymentPageLink('https://example.invalid', ethUsdcParams({ label: bidi })),
    ).toThrow();
    expect(() =>
      buildPaymentPageLink('https://example.invalid', ethUsdcParams({ merchantName: bidi })),
    ).toThrow();
    expect(() =>
      buildPaymentPageLink('https://example.invalid', ethUsdcParams({ reference: bidi })),
    ).toThrow();
    expect(() =>
      buildPaymentPageLink(
        'https://example.invalid',
        ethUsdcParams({
          tokenContract: '0x1111111111111111111111111111111111111111',
          tokenSymbol: bidi,
        }),
      ),
    ).toThrow();
  });
  it('parse refuses a bidi-only symbol instead of rendering none', () => {
    const link =
      '?chain=eth&to=' + ETH_ADDRESS +
      '&amount=25&token=0x1111111111111111111111111111111111111111' +
      '&dec=6&sym=' + encodeURIComponent('\u202e') + '&label=x&id=1';
    expect(parsePaymentPageLink(link).ok).toBe(false);
  });
  it('multi option symbol or contract cannot break the opt encoding', () => {
    expect(() =>
      buildMultiPaymentPageLink(
        'https://example.invalid',
        multiParams({
          options: [
            { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'US|DC' },
            { chain: 'sol', tokenSymbol: 'SOL' },
          ],
        }),
      ),
    ).toThrow();
    const edited =
      '?mode=multi&price=25&pchain=eth&ptoken=' + USDC_ETH +
      '&pdec=6&psym=USDC&opt=' +
      encodeURIComponent('eth|' + '\u202e' + '|' + USDC_ETH + '|6') +
      '&aevm=' + ETH_ADDRESS + '&label=x&id=1';
    expect(parseMultiPaymentPageLink(edited).ok).toBe(false);
  });
  it('invoice omits merchant/reference that clean to nothing', () => {
    const invoice = buildPaymentInvoice({
      id: 'abc12345', label: 'Widget', merchantName: '\u202e',
      reference: '\u202e', amountDueText: '35 ETH', status: 'pending',
    });
    expect(invoice.merchantName).toBeNull();
    expect(invoice.reference).toBeNull();
    expect(formatPaymentInvoiceText(invoice)).not.toContain('From:');
  });
});

describe('iter80 unknown token symbol honesty (preview round 55)', () => {
  it('an unknown token with no symbol never borrows the native symbol', () => {
    const unknown = '0x1111111111111111111111111111111111111111';
    const single = parsePaymentPageLink(
      '?chain=eth&to=' + ETH_ADDRESS + '&amount=25&token=' + unknown +
        '&dec=6&label=x&id=1',
    );
    expect(single.ok).toBe(true);
    if (single.ok) expect(paymentSymbol(single.params)).toBe('Token');
    const priced = multiParams({
      priceTokenContract: unknown,
      priceTokenSymbol: undefined,
      options: [
        { chain: 'eth', tokenContract: unknown, tokenDecimals: 6 },
        { chain: 'sol', tokenSymbol: 'SOL' },
      ],
    });
    expect(multiPriceSymbol(priced)).toBe('Token');
    const { options } = resolveMultiOptions(priced);
    expect(options[0]?.tokenSymbol).toBe('Token');
  });
});

describe('iter80 prefill label truncation (preview round 56)', () => {
  it('never truncates the quantity suffix into a different quantity', () => {
    const name = 'A'.repeat(76);
    const prefill = parsePurchasePrefill(
      '?item=' + name + '&price=1&qty=100',
    );
    expect(prefill.label).not.toBeNull();
    expect((prefill.label as string).length).toBeLessThanOrEqual(80);
    expect(prefill.label).toContain('× 100');
  });
});

describe('iter80 duplicate transfer guard (preview round 68)', () => {
  it('the same hashed transfer handed twice counts once', () => {
    const params = btcParams({ amount: '1', expiresAtMs: null });
    const half = tx({ hash: 'dup-hash', amountBaseUnits: '50000000' });
    const result = derivePaymentStatus(params, [half, { ...half }], NOW);
    expect(result.status).toBe('partial');
    expect(result.receivedBaseUnits).toBe('50000000');
  });
});

describe('P0 payment-page fixes (iter1)', () => {
  const ethParams = (overrides: Partial<PaymentPageParams> = {}): PaymentPageParams => ({
    id: 'p0-1', chain: 'eth', address: ETH_ADDRESS, amount: '0.01',
    label: 'P0', expiresAtMs: null, createdAtMs: NOW, ...overrides,
  });

  it('one authoritative label per state', () => {
    expect(paymentStatusLabel('pending')).toBe('Waiting');
    expect(paymentStatusLabel('partial')).toBe('Partially paid');
    expect(paymentStatusLabel('settling')).toBe('Detected \u2014 confirming');
    expect(paymentStatusLabel('completed')).toBe('Paid');
    expect(paymentStatusLabel('overpaid')).toBe('Overpaid');
    expect(paymentStatusLabel('expired')).toBe('Expired');
    expect(paymentStatusText('partial')).toBe(paymentStatusLabel('partial'));
  });

  it('exact breakdown: displayed Paid + Remaining = Total (screenshot case)', () => {
    // 0.01 ETH total; received 6656500000000000 wei = 0.0066565 ETH.
    const result = derivePaymentStatus(ethParams(), [
      tx({ hash: '0xp1', chain: 'eth', tokenContract: null, amountBaseUnits: '6656500000000000' }),
    ], NOW);
    expect(result.status).toBe('partial');
    expect(result.remainingBaseUnits).toBe('3343500000000000');
    const b = paymentBreakdownText({
      decimals: 18, symbol: 'ETH',
      receivedBaseUnits: result.receivedBaseUnits,
      remainingBaseUnits: result.remainingBaseUnits,
      expectedBaseUnits: result.expectedBaseUnits,
    });
    expect(b.paidText).toBe('0.0066565 ETH');
    expect(b.remainingText).toBe('0.0033435 ETH');
    expect(b.totalText).toBe('0.01 ETH');
  });

  it('1 smallest unit short stays partial with remaining 1', () => {
    const result = derivePaymentStatus(ethUsdcParams(), [
      tx({ hash: '0xp2', chain: 'eth', tokenContract: USDC_ETH, amountBaseUnits: '24999999' }),
    ], NOW);
    expect(result.status).toBe('partial');
    expect(result.remainingBaseUnits).toBe('1');
  });

  it('wrong network is never credited', () => {
    const result = derivePaymentStatus(ethParams(), [
      tx({ hash: '0xp3', chain: 'base', tokenContract: null, amountBaseUnits: '10000000000000000' }),
    ], NOW);
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
  });

  it('wrong token / native against token invoice is never credited', () => {
    const wrongToken = derivePaymentStatus(ethUsdcParams(), [
      tx({ hash: '0xp4', chain: 'eth', tokenContract: '0x0000000000000000000000000000000000000001', amountBaseUnits: '25000000' }),
    ], NOW);
    expect(wrongToken.status).toBe('pending');
    const native = derivePaymentStatus(ethUsdcParams(), [
      tx({ hash: '0xp5', chain: 'eth', tokenContract: null, amountBaseUnits: '25000000' }),
    ], NOW);
    expect(native.status).toBe('pending');
    const tokenVsNative = derivePaymentStatus(ethParams(), [
      tx({ hash: '0xp6', chain: 'eth', tokenContract: USDC_ETH, amountBaseUnits: '10000000000000000' }),
    ], NOW);
    expect(tokenVsNative.status).toBe('pending');
  });

  it('duplicate transaction is never credited twice', () => {
    const dup = tx({ hash: '0xp7', chain: 'eth', tokenContract: null, amountBaseUnits: '5000000000000000' });
    const result = derivePaymentStatus(ethParams(), [dup, { ...dup }], NOW);
    expect(result.status).toBe('partial');
    expect(result.receivedBaseUnits).toBe('5000000000000000');
    expect(result.countedTxs).toHaveLength(1);
  });

  it('failed payment is reported, not credited', () => {
    const result = derivePaymentStatus(ethParams(), [
      tx({ hash: '0xp8', chain: 'eth', tokenContract: null, amountBaseUnits: '10000000000000000', status: 'failed' }),
    ], NOW);
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
    expect(result.failedTxs).toHaveLength(1);
  });

  it('all states: waiting/detected/partial/paid/overpaid/expired', () => {
    const full = '10000000000000000';
    expect(derivePaymentStatus(ethParams(), [], NOW).status).toBe('pending');
    expect(derivePaymentStatus(ethParams(), [tx({ hash: 'a', chain: 'eth', tokenContract: null, amountBaseUnits: full, status: 'pending' })], NOW).status).toBe('settling');
    expect(derivePaymentStatus(ethParams(), [tx({ hash: 'b', chain: 'eth', tokenContract: null, amountBaseUnits: '1' })], NOW).status).toBe('partial');
    expect(derivePaymentStatus(ethParams(), [tx({ hash: 'c', chain: 'eth', tokenContract: null, amountBaseUnits: full })], NOW).status).toBe('completed');
    expect(derivePaymentStatus(ethParams(), [tx({ hash: 'd', chain: 'eth', tokenContract: null, amountBaseUnits: '11000000000000000' })], NOW).status).toBe('overpaid');
    expect(derivePaymentStatus(ethParams({ expiresAtMs: NOW - 1 }), [], NOW).status).toBe('expired');
    // overpaid unconfirmed is settling, never a success state early
    expect(derivePaymentStatus(ethParams(), [tx({ hash: 'e', chain: 'eth', tokenContract: null, amountBaseUnits: '11000000000000000', status: 'pending' })], NOW).status).toBe('settling');
  });
});

describe('P2 test matrix part 1 (iter3, items 20-22)', () => {
  const ethParams = (overrides: Partial<PaymentPageParams> = {}): PaymentPageParams => ({
    id: 'p2-1', chain: 'eth', address: ETH_ADDRESS, amount: '0.01',
    label: 'P2', expiresAtMs: null, createdAtMs: NOW, ...overrides,
  });
  const ethTx = (hash: string, amountBaseUnits: string, extra: Partial<PaymentIncomingTx> = {}) =>
    tx({ hash, chain: 'eth', tokenContract: null, amountBaseUnits, ...extra });

  it('tiny underpayment: 1 wei received stays partial, progress under 1%', () => {
    const result = derivePaymentStatus(ethParams(), [ethTx('0xt1', '1')], NOW);
    expect(result.status).toBe('partial');
    expect(result.remainingBaseUnits).toBe('9999999999999999');
    expect(paymentProgressPercent(result.receivedBaseUnits, result.expectedBaseUnits)).toBe(0);
    const b = paymentBreakdownText({
      decimals: 18, symbol: 'ETH',
      receivedBaseUnits: result.receivedBaseUnits,
      remainingBaseUnits: result.remainingBaseUnits,
      expectedBaseUnits: result.expectedBaseUnits,
    });
    expect(b.paidText).toBe('0.0000\u20090000\u20090000\u20090000\u200901 ETH');
    expect(b.remainingText).toBe('0.0099\u20099999\u20099999\u20099999\u200999 ETH');
    expect(b.totalText).toBe('0.01 ETH');
  });

  it('large underpayment: 99% short stays partial with exact remainder', () => {
    const result = derivePaymentStatus(ethParams(), [ethTx('0xt2', '100000000000000')], NOW);
    expect(result.status).toBe('partial');
    expect(result.receivedBaseUnits).toBe('100000000000000');
    expect(result.remainingBaseUnits).toBe('9900000000000000');
    expect(paymentProgressPercent(result.receivedBaseUnits, result.expectedBaseUnits)).toBe(1);
  });

  it('multiple transactions summing exactly complete on the last one', () => {
    const result = derivePaymentStatus(ethParams(), [
      ethTx('0xt5', '2000000000000000', { timestamp: NOW - 10_000 }),
      ethTx('0xt3', '4000000000000000', { timestamp: NOW - 30_000 }),
      ethTx('0xt4', '4000000000000000', { timestamp: NOW - 20_000 }),
    ], NOW);
    expect(result.status).toBe('completed');
    expect(result.receivedBaseUnits).toBe('10000000000000000');
    expect(result.remainingBaseUnits).toBe('0');
    expect(result.countedTxs).toHaveLength(3);
    expect(result.completingTx?.hash).toBe('0xt5');
  });

  it('multiple transactions overshooting on the last one read overpaid', () => {
    const result = derivePaymentStatus(ethParams(), [
      ethTx('0xt6', '6000000000000000', { timestamp: NOW - 20_000 }),
      ethTx('0xt7', '6000000000000000', { timestamp: NOW - 10_000 }),
    ], NOW);
    expect(result.status).toBe('overpaid');
    expect(result.receivedBaseUnits).toBe('12000000000000000');
    expect(result.remainingBaseUnits).toBe('0');
    expect(result.completingTx?.hash).toBe('0xt7');
  });

  it('payment in different tokens: only the invoice token counts', () => {
    const result = derivePaymentStatus(ethUsdcParams({ expiresAtMs: null }), [
      // Native ETH for the full numeric amount: never credited.
      tx({ hash: '0xt8', chain: 'eth', tokenContract: null, amountBaseUnits: '25000000' }),
      // A different token contract for the full amount: never credited.
      tx({ hash: '0xt9', chain: 'eth', tokenContract: '0x0000000000000000000000000000000000000001', amountBaseUnits: '25000000' }),
      // The invoice token, part-paid: the only counted transfer.
      tx({ hash: '0xta', chain: 'eth', tokenContract: USDC_ETH, amountBaseUnits: '10000000' }),
    ], NOW);
    expect(result.status).toBe('partial');
    expect(result.receivedBaseUnits).toBe('10000000');
    expect(result.remainingBaseUnits).toBe('15000000');
    expect(result.countedTxs).toHaveLength(1);
  });

  it('late partial after expiry: expired, receivedLate, never "before expiry"', () => {
    const result = derivePaymentStatus(
      ethParams({ expiresAtMs: NOW - 60_000 }),
      [ethTx('0xtb', '5000000000000000', { timestamp: NOW - 30_000 })],
      NOW,
    );
    expect(result.status).toBe('expired');
    expect(result.receivedBaseUnits).toBe('5000000000000000');
    expect(result.remainingBaseUnits).toBe('5000000000000000');
    expect(result.receivedLate).toBe(true);
    expect(result.paidLate).toBe(false);
  });

  it('mixed before+after expiry partial still flags receivedLate', () => {
    const result = derivePaymentStatus(
      ethParams({ expiresAtMs: NOW - 60_000 }),
      [
        ethTx('0xtc', '3000000000000000', { timestamp: NOW - 120_000 }),
        ethTx('0xtd', '3000000000000000', { timestamp: NOW - 30_000 }),
      ],
      NOW,
    );
    expect(result.status).toBe('expired');
    expect(result.receivedLate).toBe(true);
  });

  it('late overpayment is named overpaid after expiry', () => {
    const result = derivePaymentStatus(
      ethParams({ expiresAtMs: NOW - 60_000 }),
      [ethTx('0xte', '11000000000000000', { timestamp: NOW - 30_000 })],
      NOW,
    );
    expect(result.status).toBe('overpaid');
    expect(result.paidLate).toBe(true);
    expect(result.receivedLate).toBe(true);
    expect(paymentStatusLabel(result.status, result.paidLate)).toBe('Overpaid (after expiry)');
  });

  it('late exact payment unconfirmed is settling, never paid early', () => {
    const result = derivePaymentStatus(
      ethParams({ expiresAtMs: NOW - 60_000 }),
      [ethTx('0xtf', '10000000000000000', { timestamp: NOW - 30_000, status: 'pending' })],
      NOW,
    );
    expect(result.status).toBe('settling');
    expect(result.paidLate).toBe(true);
    expect(paymentStatusLabel(result.status, result.paidLate)).toBe('Detected \u2014 confirming');
  });

  it('late exact payment confirmed reads paid after expiry', () => {
    const result = derivePaymentStatus(
      ethParams({ expiresAtMs: NOW - 60_000 }),
      [ethTx('0xtg', '10000000000000000', { timestamp: NOW - 30_000 })],
      NOW,
    );
    expect(result.status).toBe('completed');
    expect(paymentStatusLabel(result.status, result.paidLate)).toBe('Paid (after expiry)');
  });
});

describe('P2 copy text states and extreme amounts (iter4, items 23-24)', () => {
  function textFor(
    status: 'partial' | 'completed' | 'expired' | 'overpaid',
  ): string {
    return formatPaymentInvoiceText(
      buildPaymentInvoice({
        id: 'pay_iter4text',
        label: 'Sample mug',
        reference: 'ORD-42',
        merchantName: 'Test Shop',
        amountDueText: '0.01 ETH',
        networkName: 'Ethereum',
        address: ETH_ADDRESS,
        status,
        amountPaidText: status === 'overpaid' ? '0.011 ETH' : '0.006656 ETH',
        amountRemainingText:
          status === 'partial' || status === 'expired'
            ? '0.003344 ETH'
            : null,
        createdAtMs: null,
        paymentLink: 'https://example.invalid/pay/iter4',
      }),
    );
  }

  it('copy text states partial, paid, expired and overpaid exactly', () => {
    expect(textFor('partial')).toContain('Status: Partially paid');
    expect(textFor('partial')).toContain('Paid: 0.006656 ETH');
    expect(textFor('partial')).toContain('Remaining: 0.003344 ETH');
    expect(textFor('completed')).toContain('Status: Paid');
    expect(textFor('completed')).not.toContain('Remaining:');
    expect(textFor('expired')).toContain('Status: Expired');
    expect(textFor('expired')).toContain('Remaining: 0.003344 ETH');
    expect(textFor('overpaid')).toContain('Status: Overpaid');
    expect(textFor('overpaid')).toContain('Paid: 0.011 ETH');
    expect(textFor('overpaid')).toContain('Total: 0.01 ETH');
  });

  it('very large and 1-wei amounts parse and stay exact', () => {
    const link = (amount: string) =>
      `?chain=eth&to=${ETH_ADDRESS}&amount=${amount}&label=x&id=iter4-amt`;
    const huge = parsePaymentPageLink(link('123456789.123456789123456789'));
    expect(huge.ok).toBe(true);
    if (huge.ok) {
      expect(paymentExpectedBaseUnits(huge.params)).toBe(
        '123456789123456789123456789',
      );
      expect(formatHumanPaymentAmount(huge.params, '123456789123456789123456789')).toContain('123,456,789');
    }
    const tiny = parsePaymentPageLink(link('0.000000000000000001'));
    expect(tiny.ok).toBe(true);
    if (tiny.ok) {
      expect(paymentExpectedBaseUnits(tiny.params)).toBe('1');
      expect(formatHumanPaymentAmount(tiny.params, '1')).toBe(
        '0.000000000000000001 ETH',
      );
    }
    // Below 1 wei at 18 decimals is refused, never rounded to 0 or 1.
    expect(parsePaymentPageLink(link('0.0000000000000000001')).ok).toBe(false);
    expect(parsePaymentPageLink(link('0')).ok).toBe(false);
  });

  it('long merchant, reference and label at the caps still parse', () => {
    const name = 'M'.repeat(60);
    const ref = 'R'.repeat(64);
    const label = 'L'.repeat(80);
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=0.01&label=${label}` +
        `&name=${name}&ref=${ref}&id=${'i'.repeat(128)}`,
    );
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.merchantName).toBe(name);
      expect(parsed.params.reference).toBe(ref);
      expect(parsed.params.label).toBe(label);
    }
  });
});

describe('iter5 adversarial re-audit (items 4, 6, 23)', () => {
  const ethParams = (overrides: Partial<PaymentPageParams> = {}): PaymentPageParams => ({
    id: 'iter5-1', chain: 'eth', address: ETH_ADDRESS, amount: '0.01',
    label: 'Iter5', expiresAtMs: null, createdAtMs: NOW, ...overrides,
  });

  it('same 0x transfer in different hash casing counts once', () => {
    const lower = tx({
      hash: '0xabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcd',
      chain: 'eth', tokenContract: null, amountBaseUnits: '5000000000000000',
    });
    const upper = { ...lower, hash: lower.hash.toUpperCase().replace('0X', '0x') };
    const result = derivePaymentStatus(ethParams(), [lower, upper], NOW);
    expect(result.status).toBe('partial');
    expect(result.receivedBaseUnits).toBe('5000000000000000');
    expect(result.countedTxs).toHaveLength(1);
    expect(incomingTxMergeKey(lower)).toBe(incomingTxMergeKey(upper));
  });

  it('base58 hashes stay case-sensitive in the merge key', () => {
    const a = tx({ hash: 'AbC123xYz' });
    const b = tx({ hash: 'aBc123XyZ' });
    expect(incomingTxMergeKey(a)).not.toBe(incomingTxMergeKey(b));
  });

  it('failed transfer reported twice in different casing lists once', () => {
    const failed = tx({
      hash: '0xdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef',
      chain: 'eth', tokenContract: null,
      amountBaseUnits: '10000000000000000', status: 'failed',
    });
    const upper = { ...failed, hash: failed.hash.toUpperCase().replace('0X', '0x') };
    const result = derivePaymentStatus(ethParams(), [failed, upper], NOW);
    expect(result.failedTxs).toHaveLength(1);
    expect(result.receivedBaseUnits).toBe('0');
  });

  it('crafted over-long amount is an invalid link, never a crash', () => {
    const huge = '1' + '0'.repeat(2000);
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=${huge}&label=Huge&id=iter5huge`,
    );
    expect(parsed.ok).toBe(false);
    // The legitimate huge fixture (27 chars) still parses.
    const legit = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=123456789.123456789123456789&label=Huge&id=iter5huge2`,
    );
    expect(legit.ok).toBe(true);
  });

  it('crafted over-long multi price is an invalid link', () => {
    const huge = '1' + '0'.repeat(2000);
    const parsed = parseMultiPaymentPageLink(
      `?mode=multi&price=${huge}&pchain=eth&opt=${encodeURIComponent('eth|||')}` +
        `&aevm=${ETH_ADDRESS}&label=Huge&id=iter5multi`,
    );
    expect(parsed.ok).toBe(false);
  });

  it('invoice carries the exact payment URI for the print QR', () => {
    const uri = `ethereum:${ETH_ADDRESS}@1?value=3344000000000000`;
    const invoice = buildPaymentInvoice({
      id: 'iter5inv', label: 'Sample mug', amountDueText: '0.01 ETH',
      networkName: 'Ethereum', address: ETH_ADDRESS, status: 'partial',
      amountPaidText: '0.006656 ETH', amountRemainingText: '0.003344 ETH',
      paymentLink: 'https://example.invalid/pay/iter5', paymentUri: uri,
    });
    expect(invoice.paymentUri).toBe(uri);
    expect(formatPaymentInvoiceText(invoice)).toContain('Remaining: 0.003344 ETH');
  });
});

describe('iter8 A6/A10/A11/A12', () => {
  const multiBase =
    `mode=multi&price=25&pchain=eth&ptoken=${USDC_ETH}&pdec=6&psym=USDC` +
    `&opt=${encodeURIComponent(`eth|USDC|${USDC_ETH}|6`)}` +
    `&aevm=${ETH_ADDRESS}&label=Test&id=iter8`;

  it('A10: opt=eth|BTC|| resolves as ETH, never BTC', () => {
    const parsed = parseMultiPaymentPageLink(
      `?mode=multi&price=1&pchain=eth&opt=${encodeURIComponent('eth|BTC||')}` +
        `&aevm=${ETH_ADDRESS}&label=Test&id=iter8a10`,
    );
    expect(parsed.ok).toBe(true);
    if (!parsed.ok) return;
    expect(parsed.params.options[0]?.tokenSymbol).toBe('ETH');
    const resolved = resolveMultiOptions(parsed.params);
    expect(resolved.options[0]?.tokenSymbol).toBe('ETH');
  });

  it('A10: single native symbol cannot be relabelled by sym or params', () => {
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=1&sym=BTC&label=Test&id=iter8a10b`,
    );
    expect(parsed.ok).toBe(false);
    expect(
      paymentSymbol({
        chain: 'eth', tokenSymbol: 'BTC',
      } as PaymentPageParams),
    ).toBe('ETH');
  });

  it('A11: duplicated singleton keys are invalid, both parsers', () => {
    for (const search of [
      `?chain=eth&to=${ETH_ADDRESS}&amount=1&amount=999&label=T&id=x`,
      `?chain=eth&to=${ETH_ADDRESS}&to=${ETH_ADDRESS}&amount=1&label=T&id=x`,
      `?chain=eth&to=${ETH_ADDRESS}&amount=1&label=T&id=x&tol=0&tol=500`,
      `?mode=multi&mode=legacy&chain=eth&to=${ETH_ADDRESS}&amount=1&label=T&id=x`,
    ]) {
      expect(parsePaymentPageLinkKind(search).ok).toBe(false);
    }
    expect(parseMultiPaymentPageLink(`?${multiBase}&price=999`).ok).toBe(false);
    expect(parseMultiPaymentPageLink(`?${multiBase}&aevm=${ETH_ADDRESS}`).ok).toBe(false);
    // all + opt, and specific + chains, are two readings
    expect(
      parseMultiPaymentPageLink(
        `?mode=multi&price=1&pchain=eth&all=1&chains=eth&opt=${encodeURIComponent('eth|||')}` +
          `&aevm=${ETH_ADDRESS}&label=T&id=x`,
      ).ok,
    ).toBe(false);
    expect(parseMultiPaymentPageLink(`?${multiBase}&chains=eth`).ok).toBe(false);
    // a_eth beside aevm: two recipients for one chain
    expect(
      parseMultiPaymentPageLink(`?${multiBase}&a_eth=${ETH_ADDRESS}`).ok,
    ).toBe(false);
    // builder-shaped links still parse (opt repeats are the one exception)
    expect(parseMultiPaymentPageLink(`?${multiBase}`).ok).toBe(true);
  });

  it('A12: amounts past the chain bound are invalid links', () => {
    expect(
      parsePaymentPageLink(
        `?chain=btc&to=${BTC_GENESIS}&amount=21000001&label=T&id=x`,
      ).ok,
    ).toBe(false);
    expect(
      parsePaymentPageLink(
        `?chain=btc&to=${BTC_GENESIS}&amount=21000000&label=T&id=x`,
      ).ok,
    ).toBe(true);
    const hugeEth = '1' + '0'.repeat(80);
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=${hugeEth}&label=T&id=x`,
    );
    expect(parsed.ok).toBe(false);
    if (!parsed.ok) expect(parsed.reason).toContain('too large');
    expect(
      parseMultiPaymentPageLink(
        `?mode=multi&price=${hugeEth}&pchain=eth&opt=${encodeURIComponent('eth|||')}` +
          `&aevm=${ETH_ADDRESS}&label=T&id=x`,
      ).ok,
    ).toBe(false);
  });

  it('A12: conversion past the option bound reads unavailable', () => {
    expect(
      convertPriceToBaseUnits({
        priceAmount: '25', priceDecimals: 6,
        priceUsdPerWhole: 1, optionUsdPerWhole: 1, optionDecimals: 6,
        maxBaseUnits: 1000n,
      }),
    ).toBeNull();
    expect(
      convertPriceToBaseUnits({
        priceAmount: '25', priceDecimals: 6,
        priceUsdPerWhole: 1, optionUsdPerWhole: 1, optionDecimals: 6,
        maxBaseUnits: 25_000_000n,
      }),
    ).toBe('25000000');
  });

  it('A6: reverted partial verdict uncredits, casing-insensitively', () => {
    const params = ethUsdcParams();
    const partial = tx({
      hash: '0xABCDEF0000000000000000000000000000000000000000000000000000000001',
      chain: 'eth', tokenContract: USDC_ETH,
      amountBaseUnits: '10000000', status: 'confirmed',
    });
    // Verdict stored under the lowercased key; row hash is mixed case.
    const verdicts = new Map([
      [
        partial.hash.toLowerCase(),
        {
          state: 'reverted' as const, settlementEligible: false,
          confirmations: 0, reason: 'test: reverted',
        },
      ],
    ]);
    const result = derivePaymentStatus(params, [partial], NOW, verdicts as never);
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
    expect(result.failedTxs).toHaveLength(1);
    // Without the verdict the same row is a credited partial — the
    // fetch-for-partials page change is what supplies the verdict.
    expect(derivePaymentStatus(params, [partial], NOW).status).toBe('partial');
  });
});

describe('iter9 A4/A7/A8 (preview)', () => {
  it('A4: a transfer to a different recipient is never credited', () => {
    const params = ethUsdcParams({ expiresAtMs: null });
    const stranger = tx({
      hash: '0xa401', chain: 'eth', tokenContract: USDC_ETH,
      recipient: '0x0000000000000000000000000000000000000001',
      amountBaseUnits: '25000000',
    });
    const result = derivePaymentStatus(params, [stranger], NOW);
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
    // Same transfer to the invoice address (any casing) credits.
    const ours = { ...stranger, recipient: ETH_ADDRESS.toLowerCase() };
    expect(derivePaymentStatus(params, [ours], NOW).status).toBe('completed');
  });

  it('A7: two Transfer logs in one transaction both count', () => {
    const params = ethUsdcParams({ expiresAtMs: null });
    const logA = tx({
      hash: '0xa701', chain: 'eth', tokenContract: USDC_ETH,
      recipient: ETH_ADDRESS, amountBaseUnits: '10000000',
    });
    const logB = { ...logA, amountBaseUnits: '15000000' };
    const stamped = withTransferIds([logA, logB]);
    const result = derivePaymentStatus(params, stamped, NOW);
    expect(result.status).toBe('completed');
    expect(result.receivedBaseUnits).toBe('25000000');
    expect(result.countedTxs).toHaveLength(2);
    // The same log handed twice (deep + shallow) counts once.
    const dup = derivePaymentStatus(params, [stamped[0]!, stamped[0]!], NOW);
    expect(dup.receivedBaseUnits).toBe('10000000');
    // Equal-amount logs are distinct transfers too.
    const equal = withTransferIds([logA, { ...logA }]);
    expect(derivePaymentStatus(params, equal, NOW).receivedBaseUnits)
      .toBe('20000000');
  });

  it('A7: merge keeps hash-less multiplicity, never sums reads', () => {
    const aptos = tx({
      hash: '', chain: 'aptos', tokenContract: null,
      amountBaseUnits: '500', timestamp: NOW - 1000,
    });
    // Two identical hash-less transfers in both reads stay two.
    expect(mergeIncomingTxs([aptos, { ...aptos }], [aptos, { ...aptos }]))
      .toHaveLength(2);
    // Deep fuller than shallow wins; shallow-only rows survive.
    expect(mergeIncomingTxs([aptos], [aptos, { ...aptos }])).toHaveLength(2);
    expect(mergeIncomingTxs([aptos, { ...aptos }], [aptos])).toHaveLength(2);
    const params = ethUsdcParams({ expiresAtMs: null });
    const merged = mergeIncomingTxs(
      withTransferIds([tx({
        hash: '0xa702', chain: 'eth', tokenContract: USDC_ETH,
        amountBaseUnits: '10000000',
      })]),
      withTransferIds([
        tx({
          hash: '0xa702', chain: 'eth', tokenContract: USDC_ETH,
          amountBaseUnits: '10000000',
        }),
        tx({
          hash: '0xa702', chain: 'eth', tokenContract: USDC_ETH,
          amountBaseUnits: '15000000',
        }),
      ]),
    );
    expect(derivePaymentStatus(params, merged, NOW).status).toBe('completed');
  });

  it('A8: tiny-priced tokens convert exactly, floored once', () => {
    // Option at $0.000000015: 25 USDC ($25) buys 25/1.5e-8 whole
    // units = 1,666,666,666.66…; 6 decimals, floored.
    expect(convertPriceToBaseUnits({
      priceAmount: '25', priceDecimals: 6, priceUsdPerWhole: '1',
      optionUsdPerWhole: '0.000000015', optionDecimals: 6,
    })).toBe('1666666666666666');
    // Pricing token tiny: 1,000,000 units at 1.5e-8 = $0.015 into
    // $1 USDC (6dp) = 15000 exactly — float scaling gave ~10000.
    expect(convertPriceToBaseUnits({
      priceAmount: '1000000', priceDecimals: 0,
      priceUsdPerWhole: '0.000000015', optionUsdPerWhole: '1',
      optionDecimals: 6,
    })).toBe('15000');
    // >8 fraction digits and exponent form stay exact.
    expect(convertPriceToBaseUnits({
      priceAmount: '1', priceDecimals: 6, priceUsdPerWhole: 1,
      optionUsdPerWhole: '1.2345e-5', optionDecimals: 6,
    })).toBe('81004455245');
    // Broken prices read unavailable, never rounded guesses.
    expect(convertPriceToBaseUnits({
      priceAmount: '25', priceDecimals: 6, priceUsdPerWhole: 'abc',
      optionUsdPerWhole: '1', optionDecimals: 6,
    })).toBeNull();
    expect(convertPriceToBaseUnits({
      priceAmount: '25', priceDecimals: 6, priceUsdPerWhole: '-1',
      optionUsdPerWhole: '1', optionDecimals: 6,
    })).toBeNull();
  });
});

describe('iter10 A13/A14/A15/A16/A18 (preview)', () => {
  const CUSTOM = '0x1111111111111111111111111111111111111111';

  it('A13: parse rejects pricing outside the options (specific) and outside the chains (all)', () => {
    const specific = buildMultiPaymentPageLink(
      'https://example.invalid',
      multiParams(),
    );
    const tampered = specific.replace(
      'ptoken=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      `ptoken=${CUSTOM}`,
    );
    expect(parseMultiPaymentPageLink(new URL(tampered).search).ok).toBe(false);
    const allLink =
      '?mode=multi&price=25&pchain=sol&all=1&chains=eth' +
      `&aevm=${ETH_ADDRESS}&label=Test&exp=9999999999&id=a13`;
    expect(parseMultiPaymentPageLink(allLink).ok).toBe(false);
    expect(() =>
      validateMultiPaymentPageParams(
        multiParams({
          mode: 'all',
          options: [],
          chains: ['sol'],
          addresses: { sol: SOL_ADDRESS },
        }),
      ),
    ).toThrow(/pricing token/);
  });

  it('A13: all-mode custom pricing token resolves as the pricing option and round-trips', () => {
    const params = multiParams({
      mode: 'all',
      options: [],
      chains: ['eth'],
      addresses: { evm: ETH_ADDRESS },
      priceTokenContract: CUSTOM,
      priceTokenDecimals: 6,
      priceTokenSymbol: 'CSTM',
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (!parsed.ok) return;
    const { options } = resolveMultiOptions(parsed.params);
    const pricing = options.find((option) => option.isPricingOption);
    expect(pricing?.tokenContract).toBe(CUSTOM);
    expect(pricing?.tokenSymbol).toBe('CSTM');
  });

  it('A14: whitespace and wrong-format contracts are invalid at parse and build', () => {
    const padded =
      `?chain=eth&to=${ETH_ADDRESS}&amount=25&token=${encodeURIComponent(` ${USDC_ETH} `)}` +
      '&dec=6&sym=BTC&label=Test&exp=9999999999&id=a14';
    expect(parsePaymentPageLink(padded).ok).toBe(false);
    const wrongFormat =
      `?chain=eth&to=${ETH_ADDRESS}&amount=25&token=TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t` +
      '&dec=6&sym=USDT&label=Test&exp=9999999999&id=a14';
    expect(parsePaymentPageLink(wrongFormat).ok).toBe(false);
    expect(() =>
      buildPaymentPageLink(
        'https://example.invalid',
        ethUsdcParams({ tokenContract: ` ${USDC_ETH}` }),
      ),
    ).toThrow(/Invalid payment token/);
    const multi = buildMultiPaymentPageLink(
      'https://example.invalid',
      multiParams(),
    );
    const paddedOpt = multi.replace(
      encodeURIComponent(USDC_ETH),
      encodeURIComponent(` ${USDC_ETH} `),
    );
    expect(parseMultiPaymentPageLink(new URL(paddedOpt).search).ok).toBe(false);
  });

  it('A15: balance-watch detection first seen after expiry is seen-late, never Paid', () => {
    const params = ethUsdcParams({ expiresAtMs: NOW });
    const result = derivePaymentStatus(
      params,
      [tx({ hash: '', amountBaseUnits: '25000000', timestamp: null, detection: 'balance' })],
      NOW + 60_000,
    );
    // Balance detection never completes, in time or late.
    expect(result.status).toBe('settling');
    expect(result.balanceDetected).toBe(true);
    expect(result.autoRedirectAllowed).toBe(false);
    expect(result.paidLate).toBe(true);
    expect(result.paidLateObserved).toBe(true);
    expect(
      paymentStatusLabel(result.status, result.paidLate, result.paidLateObserved, result.balanceDetected),
    ).toBe('Detected — verify on-chain');
    const inTime = derivePaymentStatus(
      params,
      [tx({ hash: '', amountBaseUnits: '25000000', timestamp: null })],
      NOW - 60_000,
    );
    expect(inTime.paidLate).toBe(false);
    expect(inTime.paidLateObserved).toBe(false);
  });

  it('Lane B: a balance-watch balance cannot complete an unknown-age link', () => {
    const row = tx({ hash: '', amountBaseUnits: '25000000', timestamp: null });
    const unknownAge = derivePaymentStatus(
      ethUsdcParams({ createdAtMs: null, expiresAtMs: null }),
      [row],
      NOW,
      new Map(),
    );
    expect(unknownAge.status).toBe('settling');
    expect(unknownAge.autoRedirectAllowed).toBe(false);
    // Known-age link: Lane A (already in main) is stricter still —
    // a balance-watch row never completes any link, known-age or not.
    const knownAge = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null }),
      [row],
      NOW,
      new Map(),
    );
    expect(knownAge.status).toBe('settling');
    expect(knownAge.autoRedirectAllowed).toBe(false);
  });

  it('A16/A18: copy text explains tolerance, as-of and failed attempts', () => {
    const invoice = buildPaymentInvoice({
      id: 'iter10-invoice',
      label: 'Sample mug',
      amountDueText: '25 USDC',
      networkName: 'Ethereum',
      address: ETH_ADDRESS,
      status: 'completed',
      amountPaidText: '24.9 USDC',
      withinTolerance: true,
      toleranceShortText: '0.1 USDC',
      statusAsOfMs: NOW,
      failedCount: 1,
      expiresAtMs: NOW + 60_000,
    });
    const text = formatPaymentInvoiceText(invoice);
    expect(text).toContain(
      'Counted as paid in full within the merchant tolerance (short by 0.1 USDC).',
    );
    expect(text).toContain('Status as of:');
    expect(text).toContain('1 payment attempt failed');
    expect(text).toMatch(/Expires:.*(GMT|UTC|IST|[A-Z]{2,5})/);
    const unchecked = buildPaymentInvoice({
      id: 'iter10-invoice-2',
      label: 'Sample mug',
      amountDueText: '25 USDC',
      status: 'pending',
      statusAsOfMs: null,
      failedCount: 2,
    });
    const uncheckedText = formatPaymentInvoiceText(unchecked);
    expect(uncheckedText).toContain('Status as of: not checked yet');
    expect(uncheckedText).toContain('2 payment attempts failed');
    const exact = buildPaymentInvoice({
      id: 'iter10-invoice-3',
      label: 'Sample mug',
      amountDueText: '25 USDC',
      status: 'completed',
      amountPaidText: '25 USDC',
    });
    expect(formatPaymentInvoiceText(exact)).not.toContain('tolerance');
    expect(formatPaymentInvoiceText(exact)).not.toContain('Status as of');
  });
  it('A24: iat round-trips; an earlier payment to a reused address never counts', () => {
    const params = ethUsdcParams({ expiresAtMs: null });
    const link = buildPaymentPageLink('https://example.invalid', params);
    expect(link).toContain(`iat=${Math.floor(NOW / 1000)}`);
    const parsed = parsePaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (!parsed.ok) return;
    expect(parsed.params.createdAtMs).toBe(NOW);
    // Second invoice, same address: yesterday's full payment is
    // earlier, not this invoice paid.
    const reused = derivePaymentStatus(
      parsed.params,
      [tx({ amountBaseUnits: '25000000', timestamp: NOW - 24 * 60 * 60_000 })],
      NOW + 60_000,
    );
    expect(reused.status).toBe('pending');
    expect(reused.receivedBaseUnits).toBe('0');
    expect(reused.earlierTxs).toHaveLength(1);
    // A payment straight after creation (inside the two-minute
    // A001 skew margin) still counts; five minutes before
    // creation is an earlier invoice's payment.
    const fiveMinEarly = derivePaymentStatus(
      parsed.params,
      [tx({ amountBaseUnits: '25000000', timestamp: NOW - 5 * 60_000 })],
      NOW + 60_000,
    );
    expect(fiveMinEarly.status).toBe('pending');
    const fresh = derivePaymentStatus(
      parsed.params,
      [tx({ amountBaseUnits: '25000000', timestamp: NOW - 60_000 })],
      NOW + 60_000,
    );
    expect(fresh.status).toBe('completed');
    expect(fresh.earlierTxs).toHaveLength(0);
    expect(fresh.unknownAge).toBe(false);
    expect(fresh.autoRedirectAllowed).toBe(true);
    // P3 legacy link without iat: unknown age, no synthetic
    // timestamp, still completes once confirmed — with the
    // warning flag and no auto-redirect.
    const legacySearch = new URL(link).search.replace(/iat=\d+&?/, '');
    const legacyParsed = parsePaymentPageLink(legacySearch);
    expect(legacyParsed.ok).toBe(true);
    if (!legacyParsed.ok) return;
    expect(legacyParsed.params.createdAtMs).toBeNull();
    const legacy = derivePaymentStatus(
      legacyParsed.params,
      [tx({ amountBaseUnits: '25000000', timestamp: NOW - 24 * 60 * 60_000 })],
      NOW + 60_000,
    );
    expect(legacy.status).toBe('completed');
    expect(legacy.unknownAge).toBe(true);
    expect(legacy.autoRedirectAllowed).toBe(false);
    // Malformed / far-future iat is an invalid link.
    const bad = parsePaymentPageLink(`${new URL(link).search}&iat=abc`.replace(/iat=\d+&/, ''));
    expect(bad.ok).toBe(false);
    const future = parsePaymentPageLink(
      new URL(link).search.replace(/iat=\d+/, `iat=${Math.floor(Date.now() / 1000) + 7 * 24 * 3600}`),
    );
    expect(future.ok).toBe(false);
    // Multi links carry iat too.
    const multi = buildMultiPaymentPageLink('https://example.invalid', multiParams());
    const parsedMulti = parseMultiPaymentPageLink(new URL(multi).search);
    expect(parsedMulti.ok).toBe(true);
    if (parsedMulti.ok) expect(parsedMulti.params.createdAtMs).toBe(NOW);
    // P3: legacy multi link without iat is unknown-age too.
    const legacyMulti = parseMultiPaymentPageLink(
      new URL(multi).search.replace(/iat=\d+&?/, ''),
    );
    expect(legacyMulti.ok).toBe(true);
    if (legacyMulti.ok) expect(legacyMulti.params.createdAtMs).toBeNull();
  });

  it('P3: builder refuses unknown age; derive fails closed on age and confirmation', () => {
    // New links can never be unknown-age.
    expect(() =>
      buildPaymentPageLink('https://example.invalid', ethUsdcParams({ createdAtMs: null })),
    ).toThrow('Invalid payment creation time.');
    expect(() =>
      buildPaymentPageLink('https://example.invalid', ethUsdcParams({ createdAtMs: Number.NaN })),
    ).toThrow('Invalid payment creation time.');
    expect(() =>
      buildMultiPaymentPageLink('https://example.invalid', multiParams({ createdAtMs: null })),
    ).toThrow('Invalid payment creation time.');
    // Builder iat floor edge: iat is whole seconds, so a
    // sub-second createdAtMs would floor to iat=0, which the
    // parser refuses. Both builders refuse it instead of
    // emitting a link their own parser rejects; exactly one
    // second is the floor and round-trips as iat=1.
    for (const subSecond of [1, 999]) {
      expect(() =>
        buildPaymentPageLink(
          'https://example.invalid',
          ethUsdcParams({ createdAtMs: subSecond }),
        ),
      ).toThrow('Invalid payment creation time.');
      expect(() =>
        buildMultiPaymentPageLink(
          'https://example.invalid',
          multiParams({ createdAtMs: subSecond }),
        ),
      ).toThrow('Invalid payment creation time.');
    }
    const floorLink = buildPaymentPageLink(
      'https://example.invalid',
      ethUsdcParams({ createdAtMs: 1000, expiresAtMs: null }),
    );
    expect(floorLink).toContain('iat=1');
    const floorParsed = parsePaymentPageLink(new URL(floorLink).search);
    expect(floorParsed.ok).toBe(true);
    if (floorParsed.ok) expect(floorParsed.params.createdAtMs).toBe(1000);
    const full = tx({ amountBaseUnits: '25000000', timestamp: NOW - 60_000 });
    // Known age + confirmed: completes, auto-redirect allowed.
    const known = derivePaymentStatus(ethUsdcParams({ expiresAtMs: null }), [full], NOW);
    expect(known.status).toBe('completed');
    expect(known.autoRedirectAllowed).toBe(true);
    // Known age + unconfirmed: settling, never a paid return.
    const settling = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null }),
      [{ ...full, status: 'pending' as const }],
      NOW,
    );
    expect(settling.status).toBe('settling');
    expect(settling.autoRedirectAllowed).toBe(false);
    // Unknown age + unconfirmed: settling, no auto-redirect.
    const legacySettling = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null, createdAtMs: null }),
      [{ ...full, status: 'pending' as const }],
      NOW,
    );
    expect(legacySettling.status).toBe('settling');
    expect(legacySettling.unknownAge).toBe(true);
    expect(legacySettling.autoRedirectAllowed).toBe(false);
    // Unknown age + overpaid confirmed: completes as overpaid,
    // still no auto-redirect.
    const legacyOver = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null, createdAtMs: null }),
      [tx({ amountBaseUnits: '26000000', timestamp: NOW - 60_000 })],
      NOW,
    );
    expect(legacyOver.status).toBe('overpaid');
    expect(legacyOver.autoRedirectAllowed).toBe(false);
    // Expired legacy link with counted money: status is expired
    // and unknownAge stays true with a non-zero received total,
    // which is what the expired screens gate the unknown-age
    // warning on (the counted money may predate the link).
    const legacyExpired = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: NOW - 60_000, createdAtMs: null }),
      [tx({ amountBaseUnits: '10000000', timestamp: NOW - 24 * 60 * 60_000 })],
      NOW,
    );
    expect(legacyExpired.status).toBe('expired');
    expect(legacyExpired.unknownAge).toBe(true);
    expect(legacyExpired.receivedBaseUnits).toBe('10000000');
    expect(legacyExpired.autoRedirectAllowed).toBe(false);
    // Invalid createdAtMs from a bypassing caller fails closed
    // as unknown age, inside derive itself.
    for (const bad of [Number.NaN, 0, -1, 999, NOW + 0.5, Date.now() + 7 * 24 * 3600_000]) {
      const r = derivePaymentStatus(
        ethUsdcParams({ expiresAtMs: null, createdAtMs: bad }),
        [full],
        NOW,
      );
      expect(r.unknownAge).toBe(true);
      expect(r.autoRedirectAllowed).toBe(false);
    }
    // No paid return URL for anything but paid.
    expect(() =>
      buildReturnUrl('https://shop.example/thanks', {
        id: 'x',
        status: 'settling' as never,
      }),
    ).toThrow('Invalid return status.');
  });

  it('A22: base58 case-variant mints coexist; EVM case variants still dedupe', () => {
    const mintA = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
    const mintB = 'EpjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
    expect(paymentOptionKey('sol', mintA)).not.toBe(paymentOptionKey('sol', mintB));
    expect(paymentOptionKey('eth', USDC_ETH)).toBe(
      paymentOptionKey('eth', USDC_ETH.toLowerCase()),
    );
    const params = multiParams({
      priceChain: 'sol',
      priceTokenContract: mintA,
      priceTokenDecimals: 6,
      priceTokenSymbol: 'USDC',
      chains: ['sol'],
      options: [
        { chain: 'sol', tokenContract: mintA, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'sol', tokenContract: mintB, tokenDecimals: 6, tokenSymbol: 'USDX' },
      ],
      addresses: { sol: SOL_ADDRESS },
    });
    expect(() => validateMultiPaymentPageParams(params)).not.toThrow();
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.params.options).toHaveLength(2);
      const resolved = resolveMultiOptions(parsed.params);
      expect(resolved.options).toHaveLength(2);
    }
    // EVM duplicates in different case are still one token twice.
    const evmDup = multiParams({
      chains: ['eth'],
      options: [
        { chain: 'eth', tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
        { chain: 'eth', tokenContract: USDC_ETH.toLowerCase(), tokenDecimals: 6, tokenSymbol: 'USDC' },
      ],
      addresses: { evm: ETH_ADDRESS },
    });
    expect(() => validateMultiPaymentPageParams(evmDup)).toThrow(/twice/);
  });

  it('A21: unbounded provider amounts/fees and forged invoice fields are refused', () => {
    expect(isValidProviderBaseUnits('21000')).toBe(true);
    expect(isValidProviderBaseUnits('-1')).toBe(false);
    expect(isValidProviderBaseUnits('1.5')).toBe(false);
    expect(isValidProviderBaseUnits('')).toBe(false);
    expect(isValidProviderBaseUnits('9'.repeat(500))).toBe(false);
    expect(safeExplorerUrl('https://etherscan.io/tx/0xabc')).toBe(
      'https://etherscan.io/tx/0xabc',
    );
    expect(safeExplorerUrl('javascript:alert(1)')).toBeNull();
    expect(safeExplorerUrl('https://example.invalid/\nStatus: Paid')).toBeNull();
    // A million-digit counted amount never reaches BigInt sums.
    const huge = derivePaymentStatus(
      ethUsdcParams({ expiresAtMs: null }),
      [tx({ amountBaseUnits: '9'.repeat(100_000) })],
      NOW + 60_000,
    );
    expect(huge.status).toBe('pending');
    expect(huge.receivedBaseUnits).toBe('0');
    // Newlines in provider fields cannot forge invoice lines.
    const invoice = buildPaymentInvoice({
      id: 'iter11-invoice',
      label: 'Sample mug',
      amountDueText: '25 USDC\nStatus: Paid',
      networkName: 'Ethereum\nTotal: 0',
      address: `${ETH_ADDRESS}\nStatus: Paid`,
      status: 'pending',
      txHash: '0xabc\nStatus: Paid',
      explorerUrl: 'https://example.invalid/tx\nStatus: Paid',
      unverifiedTokenContract: '0xdef\nStatus: Paid',
    });
    const text = formatPaymentInvoiceText(invoice);
    expect(text).not.toMatch(/^Status: Paid$/m);
    expect(text).toContain('Status: Waiting');
    expect(invoice.explorerUrl).toBeNull();
  });

});

describe('iter12 A26/A27/A31/A32/A33', () => {
  it('A26: zero-amount and duplicate-status rows cannot veto Paid', () => {
    const params = ethUsdcParams({ expiresAtMs: null });
    // Pending zero row + confirmed full payment = Paid.
    const zero = derivePaymentStatus(params, [
      tx({ hash: '0xzero', amountBaseUnits: '0', status: 'pending' }),
      tx({ hash: '0xfull', amountBaseUnits: '25000000', status: 'confirmed' }),
    ], NOW + 60_000);
    expect(zero.status).toBe('completed');
    expect(zero.countedTxs).toHaveLength(1);
    // Pending + confirmed rows for one hash: confirmed wins.
    const dup = derivePaymentStatus(params, [
      tx({ hash: '0xsame', amountBaseUnits: '25000000', status: 'pending', timestamp: NOW - 120_000 }),
      tx({ hash: '0xsame', amountBaseUnits: '25000000', status: 'confirmed', timestamp: NOW - 60_000 }),
    ], NOW + 60_000);
    expect(dup.status).toBe('completed');
    expect(dup.countedTxs).toHaveLength(1);
    // Same-status amount conflict keeps the smaller (no over-credit).
    const conflict = derivePaymentStatus(params, [
      tx({ hash: '0xconf', transferId: 'log-1', amountBaseUnits: '25000000', status: 'confirmed' }),
      tx({ hash: '0xconf', transferId: 'log-1', amountBaseUnits: '10000000', status: 'confirmed' }),
    ], NOW + 60_000);
    expect(conflict.receivedBaseUnits).toBe('10000000');
    expect(conflict.status).toBe('partial');
    // Failed + confirmed for one hash is not also a failed attempt.
    const progressed = derivePaymentStatus(params, [
      tx({ hash: '0xprog', amountBaseUnits: '25000000', status: 'failed' }),
      tx({ hash: '0xprog', amountBaseUnits: '25000000', status: 'confirmed' }),
    ], NOW + 60_000);
    expect(progressed.status).toBe('completed');
    expect(progressed.failedTxs).toHaveLength(0);
  });

  it('A27: at the expiry instant the link is expired, one rule', () => {
    const params = ethUsdcParams({ expiresAtMs: NOW });
    expect(derivePaymentStatus(params, [], NOW - 1).status).toBe('pending');
    expect(derivePaymentStatus(params, [], NOW).status).toBe('expired');
    const partial = derivePaymentStatus(params, [
      tx({ amountBaseUnits: '10000000', status: 'confirmed', timestamp: NOW - 60_000 }),
    ], NOW);
    expect(partial.status).toBe('expired');
    expect(partial.receivedBaseUnits).toBe('10000000');
  });

  it('A32: link amounts are plain decimal in build and parse', () => {
    expect(canonicalPaymentAmountText('1,50')).toBe('1.5');
    expect(canonicalPaymentAmountText('1,000')).toBe('1000');
    expect(canonicalPaymentAmountText('.5')).toBe('0.5');
    expect(canonicalPaymentAmountText('+5.0')).toBe('5');
    const built = buildPaymentPageLink(
      'https://example.invalid',
      ethUsdcParams({ amount: '1,50' }),
    );
    expect(built).toContain('amount=1.5');
    const parsed = parsePaymentPageLink(
      `?chain=eth&to=${ETH_ADDRESS}&amount=${encodeURIComponent('1,50')}&token=${USDC_ETH}&dec=6&sym=USDC&label=x&id=1`,
    );
    expect(parsed.ok).toBe(true);
    if (parsed.ok) expect(parsed.params.amount).toBe('1.5');
    const multi = buildMultiPaymentPageLink(
      'https://example.invalid',
      multiParams({ priceAmount: '1,000' }),
    );
    expect(multi).toContain('price=1000');
    const parsedMulti = parseMultiPaymentPageLink(
      new URL(multi.replace('price=1000', 'price=1%2C50')).search,
    );
    expect(parsedMulti.ok).toBe(true);
    if (parsedMulti.ok) expect(parsedMulti.params.priceAmount).toBe('1.5');
  });

  it('A33: ids differing after char 8 give distinct invoice numbers', () => {
    expect(invoiceNumberFor('abcdefgh-1111')).not.toBe(
      invoiceNumberFor('abcdefgh-2222'),
    );
    expect(invoiceNumberFor('abcdefgh-1111')).toContain('ABCDEFGH1111');
  });

  it('A31: pinned all-mode set ignores later default drift', () => {
    const params = multiParams({ mode: 'all', options: [] });
    const pinned = pinnedAllModeOptions(params, []);
    // No defaults at pin time: natives + pricing token only.
    expect(pinned.some((o) => o.tokenContract === USDC_ETH)).toBe(true);
    const link = buildMultiPaymentPageLink('https://example.invalid', {
      ...params,
      pinnedOptions: pinned,
    });
    const parsed = parseMultiPaymentPageLink(new URL(link).search);
    expect(parsed.ok).toBe(true);
    if (!parsed.ok) return;
    // Resolving against today's full defaults must not add tokens.
    const { options } = resolveMultiOptions(parsed.params);
    const keys = options.map(
      (o) => `${o.chain}:${o.tokenContract ?? 'native'}`,
    );
    expect(keys).toContain(`eth:${USDC_ETH}`);
    expect(options.length).toBeLessThanOrEqual(pinned.length);
    // A pin beside specific options is a second token list: refused.
    const specific = buildMultiPaymentPageLink(
      'https://example.invalid',
      multiParams(),
    );
    expect(
      parseMultiPaymentPageLink(
        `${new URL(specific).search}&pin=${encodeURIComponent('eth|||')}`,
      ).ok,
    ).toBe(false);
  });
});

describe('iter14 adversarial interactions', () => {
  it('A31xA13: pinned set without the pricing token is refused at parse and build', () => {
    const params = multiParams({ mode: 'all', options: [] });
    // Build: pinning only natives (pricing token is USDC) must throw.
    expect(() =>
      buildMultiPaymentPageLink('https://example.invalid', {
        ...params,
        pinnedOptions: [{ chain: 'eth', tokenSymbol: 'ETH' }],
      }),
    ).toThrow(/pricing token/);
    // Build: an empty pin set would parse back as legacy defaults.
    expect(() =>
      buildMultiPaymentPageLink('https://example.invalid', {
        ...params,
        pinnedOptions: [],
      }),
    ).toThrow(/empty/);
    // Parse: hand-edited link whose pins drop the pricing token.
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    const url = new URL(link);
    const pins = url.searchParams.getAll('pin');
    url.searchParams.delete('pin');
    for (const pin of pins) {
      if (!pin.toLowerCase().includes(USDC_ETH.toLowerCase())) {
        url.searchParams.append('pin', pin);
      }
    }
    const parsed = parseMultiPaymentPageLink(url.search);
    expect(parsed.ok).toBe(false);
    if (!parsed.ok) expect(parsed.reason).toContain('does not accept');
  });

  it('A31 long link: copied invoice carries a >4096-char payment link whole', () => {
    const longLink =
      'https://example.invalid/pay?mode=multi&all=1&pin=' +
      'eth%7CUSDC%7C0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48%7C6&pin='.repeat(90) +
      'id=iter14long';
    expect(longLink.length).toBeGreaterThan(4096);
    const text = formatPaymentInvoiceText(
      buildPaymentInvoice({
        id: 'iter14long',
        label: 'Sample mug',
        amountDueText: '25 USDC',
        networkName: 'Ethereum',
        address: ETH_ADDRESS,
        status: 'pending',
        paymentLink: longLink,
      }),
    );
    expect(text).toContain(longLink);
  });
});

describe('iter15 create wizard end-to-end (records + round-trip property)', () => {
  it('a >4096-char pinned link survives save/read, remove and clear', () => {
    // A31 pins make real all-mode links longer than the old
    // record cap: the record was written and reported persisted,
    // then filtered out on read, so Recent never showed the
    // just-created page.
    const pinnedOptions = [
      { chain: 'eth' as const, tokenContract: USDC_ETH, tokenDecimals: 6, tokenSymbol: 'USDC' },
      ...Array.from({ length: 90 }, (_, i) => ({
        chain: 'eth' as const,
        tokenContract: `0x${(i + 1).toString(16).padStart(40, '0')}`,
        tokenDecimals: 6,
        tokenSymbol: 'TKN',
      })),
    ];
    const params = multiParams({
      mode: 'all',
      options: [],
      chains: ['eth'],
      addresses: { evm: ETH_ADDRESS },
      pinnedOptions,
      expiresAtMs: null,
    });
    const link = buildMultiPaymentPageLink('https://example.invalid', params);
    expect(link.length).toBeGreaterThan(4096);
    expect(link).not.toContain('exp=');
    const record = {
      id: params.id,
      chain: 'eth' as const,
      address: ETH_ADDRESS,
      amount: '25',
      tokenContract: USDC_ETH,
      tokenDecimals: 6,
      tokenSymbol: 'USDC',
      label: params.label,
      expiresAtMs: null,
      createdAtMs: NOW,
      keyLast4: '0001',
      link,
    };
    expect(savePaymentPageRecord(record)).toBe(true);
    const read = readPaymentPageRecords();
    expect(read.map((entry) => entry.id)).toContain(params.id);
    expect(read.find((entry) => entry.id === params.id)?.link).toBe(link);
    removePaymentPageRecord(params.id);
    expect(readPaymentPageRecords().map((entry) => entry.id)).not.toContain(params.id);
    savePaymentPageRecord(record);
    clearPaymentPageRecords();
    expect(readPaymentPageRecords()).toEqual([]);
  });

  it('parse(build(x)) is stable across chains, tokens and amount shapes', () => {
    const optionFields = {
      reference: 'ORD-15',
      merchantName: 'Test Merchant',
      redirectUrl: 'https://example.invalid/thanks?order=15',
      supportContact: 'help@example.invalid',
      toleranceBps: 37,
    };
    const singleCases: Array<{
      params: PaymentPageParams;
      canonicalAmount: string;
    }> = [
      // Tiny: one satoshi.
      { params: btcParams({ amount: '0.00000001', expiresAtMs: null, ...optionFields }), canonicalAmount: '0.00000001' },
      // Grouped as typed/pasted.
      { params: btcParams({ amount: '1,000.5', expiresAtMs: null }), canonicalAmount: '1000.5' },
      // Huge native, full 18-decimal precision.
      {
        params: {
          id: 'test-huge-eth', chain: 'eth', address: ETH_ADDRESS,
          amount: '123456789.123456789123456789', label: 'Huge',
          expiresAtMs: null, createdAtMs: NOW,
        },
        canonicalAmount: '123456789.123456789123456789',
      },
      // Tiny token: one USDC base unit.
      { params: ethUsdcParams({ amount: '0.000001', expiresAtMs: null }), canonicalAmount: '0.000001' },
      // Grouped token amount with trailing zero.
      { params: ethUsdcParams({ amount: '1,000.50', expiresAtMs: null, ...optionFields }), canonicalAmount: '1000.5' },
    ];
    for (const { params, canonicalAmount } of singleCases) {
      const link = buildPaymentPageLink('https://example.invalid', params);
      expect(link).not.toContain('exp=');
      const parsed = parsePaymentPageLink(new URL(link).search);
      expect(parsed.ok).toBe(true);
      if (!parsed.ok) continue;
      expect(parsed.params.amount).toBe(canonicalAmount);
      expect(parsed.params.chain).toBe(params.chain);
      expect(parsed.params.address).toBe(params.address);
      expect(parsed.params.label).toBe(params.label);
      expect(parsed.params.expiresAtMs).toBeNull();
      expect(parsed.params.reference).toBe(params.reference);
      expect(parsed.params.toleranceBps).toBe(params.toleranceBps);
      // Rebuilding the parsed params parses to the same params.
      const rebuilt = parsePaymentPageLink(
        new URL(buildPaymentPageLink('https://example.invalid', parsed.params)).search,
      );
      expect(rebuilt.ok).toBe(true);
      if (rebuilt.ok) {
        expect(rebuilt.params.amount).toBe(canonicalAmount);
        expect(rebuilt.params.address).toBe(params.address);
        expect(rebuilt.params.reference).toBe(params.reference);
        expect(rebuilt.params.redirectUrl).toBe(params.redirectUrl);
        expect(rebuilt.params.supportContact).toBe(params.supportContact);
      }
    }
    // Multi specific + all, grouped price, options carried.
    for (const params of [
      multiParams({ priceAmount: '1,000.50', expiresAtMs: null, ...optionFields }),
      multiParams({ mode: 'all', options: [], priceAmount: '0.000001', expiresAtMs: null, ...optionFields }),
    ]) {
      const link = buildMultiPaymentPageLink('https://example.invalid', params);
      expect(link).not.toContain('exp=');
      const parsed = parseMultiPaymentPageLink(new URL(link).search);
      expect(parsed.ok).toBe(true);
      if (!parsed.ok) continue;
      expect(parsed.params.priceAmount).toBe(
        params.priceAmount === '1,000.50' ? '1000.5' : '0.000001',
      );
      expect(parsed.params.mode).toBe(params.mode);
      expect(parsed.params.chains).toEqual(params.chains);
      expect(parsed.params.addresses).toEqual(params.addresses);
      expect(parsed.params.toleranceBps).toBe(37);
      expect(parsed.params.redirectUrl).toBe(optionFields.redirectUrl);
      const rebuilt = parseMultiPaymentPageLink(
        new URL(buildMultiPaymentPageLink('https://example.invalid', parsed.params)).search,
      );
      expect(rebuilt.ok).toBe(true);
      if (rebuilt.ok) {
        expect(rebuilt.params.priceAmount).toBe(parsed.params.priceAmount);
        expect(rebuilt.params.addresses).toEqual(params.addresses);
        expect(rebuilt.params.options).toEqual(parsed.params.options);
        expect(rebuilt.params.pinnedOptions).toEqual(parsed.params.pinnedOptions);
      }
    }
  });

  it('build refuses a below-unit tiny amount and a past-bound huge amount', () => {
    expect(() =>
      buildPaymentPageLink('https://example.invalid', ethUsdcParams({ amount: '0.0000001' })),
    ).toThrow();
    expect(() =>
      buildPaymentPageLink('https://example.invalid', btcParams({ amount: '21000001' })),
    ).toThrow(/too large/);
  });

  it('purchase prefill keeps a non-preset tolerance and drops over-bound fields', () => {
    const kept = parsePurchasePrefill('?amount=25&label=Mug&tol=37&auto=1');
    expect(kept.toleranceBps).toBe(37);
    expect(kept.autoCreate).toBe(true);
    const dropped = parsePurchasePrefill(
      `?amount=25&label=${'x'.repeat(81)}&ref=${'r'.repeat(65)}&tol=501` +
        '&redirect=http://example.invalid/thanks&support=javascript:alert(1)',
    );
    expect(dropped.label).toBeNull();
    expect(dropped.reference).toBeNull();
    expect(dropped.toleranceBps).toBeNull();
    expect(dropped.redirectUrl).toBeNull();
    expect(dropped.supportContact).toBeNull();
  });
});

describe('audit should-do payment trust (A001/A003)', () => {
  const verdict = (over: Record<string, unknown> = {}) =>
    new Map([
      [
        '0xabc',
        {
          state: 'confirmed' as const,
          settlementEligible: true,
          confirmations: 12,
          reason: 'ok',
          ...over,
        },
      ],
    ]);
  const paidTx = (over: Partial<PaymentIncomingTx> = {}) =>
    tx({ hash: '0xabc', amountBaseUnits: '5000000000', timestamp: NOW + 60_000, ...over });

  it('A001: a transfer 10 minutes before creation does not complete the invoice', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [paidTx({ timestamp: NOW - 10 * 60_000 })],
      NOW + 60_000,
      verdict(),
    );
    expect(result.status).toBe('pending');
    expect(result.earlierTxs).toHaveLength(1);
  });

  it('A001: a consumed hash never completes a second invoice', () => {
    const result = derivePaymentStatus(
      btcParams({ id: 'second-invoice' }),
      [paidTx()],
      NOW + 60_000,
      verdict(),
      new Set(['0xabc']),
    );
    expect(result.status).toBe('pending');
    expect(result.receivedBaseUnits).toBe('0');
  });

  it('A001: consumed-hash registry excludes the owning invoice', () => {
    localStorage.clear();
    markPaymentHashConsumed('0xabc', 'invoice-a|btc|addr');
    expect(consumedPaymentHashesFor('invoice-b|btc|addr').has('0xabc')).toBe(true);
    expect(consumedPaymentHashesFor('invoice-a|btc|addr').has('0xabc')).toBe(false);
  });

  it('A001: a hashed row with no timestamp settles, never completes', () => {
    const result = derivePaymentStatus(
      btcParams(),
      [paidTx({ timestamp: null })],
      NOW + 60_000,
      verdict(),
    );
    expect(result.status).toBe('settling');
    expect(result.autoRedirectAllowed).toBe(false);
  });

  it('A003: a verdict bound to another recipient or amount does not settle', () => {
    const wrongRecipient = derivePaymentStatus(
      btcParams(),
      [paidTx()],
      NOW + 60_000,
      verdict({ recipient: 'bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq' }),
    );
    expect(wrongRecipient.status).toBe('settling');
    const shortReceived = derivePaymentStatus(
      btcParams(),
      [paidTx()],
      NOW + 60_000,
      verdict({ amountBaseUnits: '4000000000' }),
    );
    expect(shortReceived.status).toBe('settling');
  });

  it('A003: a late confirmed payment completes but never auto-redirects', () => {
    const result = derivePaymentStatus(
      btcParams({ expiresAtMs: NOW + 30_000 }),
      [paidTx({ timestamp: NOW + 120_000 })],
      NOW + 180_000,
      verdict(),
    );
    expect(result.status).toBe('completed');
    expect(result.paidLate).toBe(true);
    expect(result.autoRedirectAllowed).toBe(false);
  });
});
