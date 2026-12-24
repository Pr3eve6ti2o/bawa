// @vitest-environment jsdom
// Batch B print invoice document: a dedicated A4 document, never a
// webpage screenshot. QR only while payable, full address and
// transaction hash, honest status (never Paid before confirmation),
// no API-key expiry anywhere.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';
import { ChainTokenChip, InvoiceCard, MerchantHeader, PaymentStatusPill, PaymentStepper, PrintInvoiceDocument, parseTransactionIdInput, ReturnToMerchant } from './payment-invoice';
import { buildPaymentInvoice } from '../wallet/payment-pages';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};
const mounted: Array<{
  root: ReturnType<typeof createRoot>;
  div: HTMLDivElement;
}> = [];

async function mount(node: ReactElement): Promise<HTMLDivElement> {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  mounted.push({ root, div });
  await act(async () => {
    root.render(node);
  });
  return div;
}

afterEach(async () => {
  for (const { root, div } of mounted.splice(0)) {
    await act(async () => root.unmount());
    div.remove();
  }
  document
    .querySelectorAll('.bawa-print-invoice')
    .forEach((node) => node.remove());
});

const ADDRESS = '0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf';
const TX = '0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05';

function invoice(status: 'pending' | 'settling' | 'completed' | 'expired') {
  return buildPaymentInvoice({
    id: 'pay_12345678',
    label: 'Sample mug',
    reference: 'ORD-42',
    merchantName: 'Test Shop',
    amountDueText: '25 USDC',
    fiatText: '≈ $25.00',
    networkName: 'Base',
    address: ADDRESS,
    status,
    createdAtMs: Date.UTC(2026, 11, 13),
    paymentLink: 'https://example.invalid/pay/123',
    txHash: status === 'completed' ? TX : null,
    explorerUrl:
      status === 'completed' ? `https://basescan.org/tx/${TX}` : null,
  });
}

describe('PrintInvoiceDocument', () => {
  it('partial print caption asks for the remaining amount, not the total', async () => {
    const partial = buildPaymentInvoice({
      id: 'pay_partial1',
      label: 'Sample mug',
      reference: 'ORD-42',
      merchantName: 'Test Shop',
      amountDueText: '0.01 ETH',
      fiatText: null,
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'partial',
      amountPaidText: '0.006656988335361677 ETH',
      amountRemainingText: '0.003343011664638323 ETH',
      createdAtMs: Date.UTC(2026, 11, 13),
      paymentLink: 'https://example.invalid/pay/partial',
      txHash: null,
      explorerUrl: null,
    });
    const div = await mount(<PrintInvoiceDocument invoice={partial} />);
    const text = div.textContent ?? '';
    expect(text).toContain(
      'Still to send \u2014 send exactly 0.003343011664638323 ETH',
    );
    expect(text).not.toContain('send exactly 0.01 ETH');
  });

  it('screen due is human, technical and print due stay exact', async () => {
    const converted = buildPaymentInvoice({
      id: 'pay_converted1',
      label: 'Sample mug',
      merchantName: 'Test Shop',
      amountDueText: '0.015442061956367188 ETH',
      amountDueHumanText: '\u2248 0.015442 ETH',
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'pending',
      createdAtMs: null,
      paymentLink: 'https://example.invalid/pay/converted',
    });
    const div = await mount(<InvoiceCard invoice={converted} />);
    const text = div.textContent ?? '';
    expect(text).toContain('\u2248 0.015442 ETH');
    expect(text).toContain('Total (exact)');
    expect(text).not.toContain('Amount due');
    // B-25: exact figure grouped in fours for reading.
    expect(text).toContain('0.0154\u20094206\u20091956\u20093671\u200988 ETH');
    expect(text).not.toContain('Send exactly \u2248');
    expect(text).not.toContain('send exactly \u2248');
    const printed =
      document.body.querySelector('.bawa-print-invoice')?.textContent ?? '';
    expect(printed).toContain(
      'Send exactly 0.015442061956367188 ETH',
    );
    // No creation date was supplied, so no Date row is invented.
    expect(text).not.toContain('Date');
  });

  it('payable invoice: issuer, amount, full address, QR, reference', async () => {
    const div = await mount(<PrintInvoiceDocument invoice={invoice('pending')} />);
    const text = div.textContent ?? '';
    expect(text).toContain('Test Shop');
    expect(text).toContain('INV-PAY12345');
    expect(text).toContain('Sample mug');
    expect(text).toContain('ORD-42');
    expect(text).toContain('25 USDC');
    expect(text).toContain('Base');
    expect(text).toContain(ADDRESS);
    expect(text).toContain('Waiting');
    expect(text).toContain('Bawa never holds funds');
    expect(div.querySelector('svg')).not.toBeNull();
    expect(text.toLowerCase()).not.toContain('expir');
  });

  it('settling is never printed as paid', async () => {
    const div = await mount(
      <PrintInvoiceDocument invoice={invoice('settling')} />,
    );
    expect(div.textContent).toContain('Detected — confirming');
    expect(div.textContent).not.toContain('Status Paid');
    // No QR while confirming: do not invite a second payment.
    expect(div.querySelector('svg')).toBeNull();
  });

  it('paid invoice: full transaction hash, no QR', async () => {
    const div = await mount(
      <PrintInvoiceDocument invoice={invoice('completed')} />,
    );
    expect(div.textContent).toContain(TX);
    expect(div.textContent).toContain('Paid');
    expect(div.querySelector('svg')).toBeNull();
  });

  it('expired invoice prints expired with no QR', async () => {
    const div = await mount(
      <PrintInvoiceDocument invoice={invoice('expired')} />,
    );
    expect(div.textContent).toContain('Expired');
    expect(div.querySelector('svg')).toBeNull();
  });

  it('over-capacity payment link falls back to the address QR, never throws (fix loop 2)', async () => {
    // Live 2026-12-14: an all-payable link overflowed this QR and
    // crashed payment creation; the print document is portalled and
    // always mounted, so the throw took the whole screen down.
    const longLink = `https://example.invalid/bawa/pay?mode=multi&all=1&${'a_eth=0x0000000000000000000000000000000000000000&'.repeat(40)}label=Manual+test+item`;
    const div = await mount(
      <PrintInvoiceDocument
        invoice={buildPaymentInvoice({
          id: 'pay_12345678',
          label: 'Manual test item',
          amountDueText: '0.001 ETH',
          networkName: 'Ethereum',
          address: ADDRESS,
          status: 'pending',
          createdAtMs: Date.UTC(2026, 11, 14),
          paymentLink: longLink,
        })}
      />,
    );
    const text = div.textContent ?? '';
    expect(text).toContain('Manual test item');
    // Iter17: the over-long link no longer floods the printout.
    expect(text).not.toContain(longLink);
    expect(text).toContain('Link too long to print');
    // A17: bare-address QR caption names what the code holds.
    expect(text).toContain('This QR code holds the address only');
    expect(div.querySelector('svg')).not.toBeNull();
  });

  it('InvoiceCard portals the print document beside the app root', async () => {
    await mount(<InvoiceCard invoice={invoice('pending')} />);
    const printed = document.body.querySelector('.bawa-print-invoice');
    expect(printed).not.toBeNull();
    expect(printed?.textContent).toContain('25 USDC');
    expect(document.body.textContent).toContain('Print invoice');
  });
});


describe('iter80 payer identity components (preview)', () => {
  it('status pill labels every state in words', async () => {
    const div = await mount(
      <div>
        <PaymentStatusPill status="pending" />
        <PaymentStatusPill status="partial" />
        <PaymentStatusPill status="settling" />
        <PaymentStatusPill status="completed" />
        <PaymentStatusPill status="overpaid" />
        <PaymentStatusPill status="expired" />
      </div>,
    );
    const text = div.textContent ?? '';
    for (const label of ['Waiting', 'Partially paid', 'Detected \u2014 confirming', 'Paid', 'Overpaid', 'Expired']) {
      expect(text).toContain(label);
    }
  });

  it('stepper names the current step for screen readers', async () => {
    const div = await mount(<PaymentStepper status="settling" />);
    // B-14: one sr-only sentence; the visual list is hidden from SR.
    expect(div.textContent).toContain('step 3 of 4, Confirming');
    // Cryptomus-idea spec D3: no visual stepper; sr-only sentence only.
    expect(div.querySelector('ol')).toBeNull();
    expect(div.textContent).not.toContain('Seen');
  });

  it('stepper shows partial as partial, not Seen (P0)', async () => {
    const div = await mount(<PaymentStepper status="partial" />);
    expect(div.textContent).toContain('Partially paid');
    expect(div.textContent).not.toContain('Seen');
    expect(div.textContent).toContain('step 2 of 4, Partially paid');
  });

  it('expired stepper says expired, not waiting step 1', async () => {
    const div = await mount(<PaymentStepper status="expired" />);
    expect(div.textContent).toContain('expired');
    expect(div.querySelector('[aria-current]')).toBeNull();
  });

  it('merchant header wraps a long name in full, pill is the status (spec D3)', async () => {
    const div = await mount(
      <MerchantHeader
        merchantName="The Very Long Named Merchant Trading Company Limited"
        status="pending"
      />,
    );
    expect(div.textContent).toContain('Waiting');
    // The full name is visible text, never clipped behind a tooltip.
    expect(div.textContent).toContain(
      'The Very Long Named Merchant Trading Company Limited',
    );
    expect(div.querySelector('.truncate')).toBeNull();
  });

  it('merchant header flags a name borrowing the Bawa name', async () => {
    const div = await mount(
      <MerchantHeader merchantName="Bawa Official Support" status="pending" />,
    );
    expect(div.textContent).toContain('does not verify');
    const plain = await mount(
      <MerchantHeader merchantName="Sample Shop" status="pending" />,
    );
    expect(plain.textContent).not.toContain('does not verify');
  });

  it('chain token chip carries symbol and chain name with a logo', async () => {
    const div = await mount(
      <ChainTokenChip chain="eth" symbol="ETH" chainName="Ethereum" />,
    );
    expect(div.textContent).toContain('ETH');
    expect(div.textContent).toContain('Ethereum');
    expect(div.textContent).toContain('ETH');
  });
});

describe('iter80 invoice exact rows (preview round 59)', () => {
  it('technical details do not repeat paid/remaining already exact on screen', async () => {
    const partial = buildPaymentInvoice({
      id: 'pay_partial2',
      label: 'Sample mug',
      amountDueText: '0.01 ETH',
      amountDueHumanText: '0.01 ETH',
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'partial',
      amountPaidText: '0.006 ETH',
      amountPaidHumanText: '0.006 ETH',
      amountRemainingText: '0.004 ETH',
      amountRemainingHumanText: '0.004 ETH',
      createdAtMs: null,
      paymentLink: 'https://example.invalid/pay/partial2',
    });
    const div = await mount(<InvoiceCard invoice={partial} />);
    const text = div.textContent ?? '';
    expect(text).not.toContain('Paid (exact)');
    expect(text).not.toContain('Remaining (exact)');
    expect(text).toContain('Pay to');
  });
});

describe('iter80 return guard (preview round 59)', () => {
  it('an unsafe redirect offers no return instead of throwing', async () => {
    const div = await mount(
      <ReturnToMerchant redirectUrl="javascript:alert(1)" id="pay-1" txHash={null} confirmed autoRedirect />,
    );
    expect(div.textContent ?? '').not.toContain('Return to merchant');
  });
});

describe('P1 invoice simplification (iter2)', () => {
  it('summaryOnly keeps Invoice/Item/Reference/Total/Network, drops status and paid rows', async () => {
    const partial = buildPaymentInvoice({
      id: 'pay_p1summary',
      label: 'Sample mug',
      reference: 'ORD-42',
      merchantName: 'Test Shop',
      amountDueText: '0.01 ETH',
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'partial',
      amountPaidText: '0.006 ETH',
      amountRemainingText: '0.004 ETH',
      createdAtMs: Date.UTC(2026, 11, 13),
      paymentLink: 'https://example.invalid/pay/p1',
    });
    const div = await mount(<InvoiceCard invoice={partial} summaryOnly />);
    const section = div.querySelector('section');
    const text = section?.textContent ?? '';
    for (const kept of ['Invoice', 'Sample mug', 'ORD-42', 'Total', '0.01 ETH', 'Ethereum']) {
      expect(text).toContain(kept);
    }
    expect(text).not.toContain('Amount due');
    expect(text).not.toContain('Status');
    expect(text).not.toContain('Partially paid');
    expect(text).not.toContain('0.006 ETH');
    expect(text).toContain('Copy invoice');
    expect(text).not.toContain('Download (.txt)');
    // Print document still carries the full authoritative record.
    const printed = document.body.querySelector('.bawa-print-invoice')?.textContent ?? '';
    expect(printed).toContain('Total');
    expect(printed).toContain('Partially paid');
  });
});

describe('P2 long strings, copy/print status, live region (iter4, items 23-25)', () => {
  const LONG_MERCHANT = 'A'.repeat(60);
  const LONG_REFERENCE = 'R'.repeat(64);

  function stateInvoice(
    status: 'partial' | 'completed' | 'expired' | 'overpaid',
  ) {
    return buildPaymentInvoice({
      id: 'pay_iter4state',
      label: 'L'.repeat(80),
      reference: LONG_REFERENCE,
      merchantName: LONG_MERCHANT,
      amountDueText: '0.01 ETH',
      networkName: 'Ethereum',
      address: ADDRESS,
      status,
      amountPaidText:
        status === 'overpaid' ? '0.011 ETH' : '0.006656 ETH',
      amountRemainingText:
        status === 'partial' || status === 'expired'
          ? '0.003344 ETH'
          : null,
      createdAtMs: null,
      paymentLink: 'https://example.invalid/pay/iter4',
      txHash: status === 'completed' || status === 'overpaid' ? TX : null,
    });
  }

  it('long merchant/reference/label wrap anywhere on card and print doc', async () => {
    const div = await mount(<InvoiceCard invoice={stateInvoice('partial')} />);
    const text = div.textContent ?? '';
    expect(text).toContain(LONG_MERCHANT);
    expect(text).toContain(LONG_REFERENCE);
    expect(div.querySelector('.truncate')).toBeNull();
    const printed = document.body.querySelector('.bawa-print-invoice');
    expect(printed?.textContent).toContain(LONG_MERCHANT);
    expect(printed?.textContent).toContain(LONG_REFERENCE);
    expect(printed?.innerHTML).toContain('overflow-wrap:anywhere');
    expect(printed?.innerHTML).toContain('break-all');
  });

  it('print doc carries latest status per state; QR only while payable', async () => {
    const cases = [
      ['partial', 'Partially paid', true],
      ['completed', 'Paid', false],
      ['expired', 'Expired', false],
      ['overpaid', 'Overpaid', false],
    ] as const;
    for (const [status, label, payable] of cases) {
      const div = await mount(
        <PrintInvoiceDocument invoice={stateInvoice(status)} />,
      );
      const text = div.textContent ?? '';
      expect(text).toContain(label);
      expect(text).toContain('Total');
      expect(text).toContain('0.01 ETH');
      const hasQr = div.querySelector('svg') !== null;
      expect(hasQr).toBe(payable);
      if (status === 'partial' || status === 'expired') {
        expect(text).toContain('Remaining');
        expect(text).toContain('0.003344 ETH');
      }
      if (status === 'overpaid') {
        expect(text).toContain('0.011 ETH');
      }
    }
  });

  it('copy and download reflect the latest status after a rerender', async () => {
    const writeText = vi.fn(async (_text: string) => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    let downloaded: Blob | null = null;
    const urlStub = URL as unknown as Record<string, unknown>;
    const originalCreate = urlStub.createObjectURL;
    const originalRevoke = urlStub.revokeObjectURL;
    urlStub.createObjectURL = (blob: Blob) => {
      downloaded = blob;
      return 'blob:iter4';
    };
    urlStub.revokeObjectURL = () => undefined;
    const clickSpy = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    try {
      const div = document.createElement('div');
      document.body.appendChild(div);
      const root = createRoot(div);
      mounted.push({ root, div });
      testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
      await act(async () => {
        root.render(<InvoiceCard invoice={stateInvoice('partial')} />);
      });
      const buttonByText = (label: string) =>
        Array.from(div.querySelectorAll('button')).find(
          (button) => button.textContent === label,
        );
      await act(async () => {
        buttonByText('Copy invoice')?.click();
      });
      expect(writeText).toHaveBeenCalledTimes(1);
      expect(writeText.mock.calls[0]?.[0]).toContain(
        'Status: Partially paid',
      );
      expect(writeText.mock.calls[0]?.[0]).toContain(
        'Remaining: 0.003344 ETH',
      );
      // Status moves on; the same buttons must now copy/download Paid.
      await act(async () => {
        root.render(<InvoiceCard invoice={stateInvoice('completed')} />);
      });
      await act(async () => {
        buttonByText('Copy invoice')?.click();
      });
      expect(writeText.mock.calls[1]?.[0]).toContain('Status: Paid');
      expect(writeText.mock.calls[1]?.[0]).not.toContain('Remaining:');
      await act(async () => {
        buttonByText('Download (.txt)')?.click();
      });
      expect(downloaded).not.toBeNull();
      const downloadedText = await (downloaded as unknown as Blob).text();
      expect(downloadedText).toContain('Status: Paid');
      expect(downloadedText).toContain('Total: 0.01 ETH');
      // The print portal followed the same rerender.
      const printed =
        document.body.querySelector('.bawa-print-invoice')?.textContent ?? '';
      expect(printed).toContain('Paid');
      expect(printed).not.toContain('Partially paid');
    } finally {
      clickSpy.mockRestore();
      urlStub.createObjectURL = originalCreate;
      urlStub.revokeObjectURL = originalRevoke;
    }
  });

  it('status pill names the state in words (announced once by page live region)', async () => {
    const div = await mount(<PaymentStatusPill status="partial" />);
    expect(div.textContent).toContain('Partially paid');
  });
});

describe('iter5 adversarial re-audit (items 3, 19, 24, 25)', () => {
  it('print QR prefers the exact payment URI over a too-long link', async () => {
    const invoice = buildPaymentInvoice({
      id: 'pay_iter5print',
      label: 'Sample mug',
      amountDueText: '0.01 ETH',
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'partial',
      amountPaidText: '0.006656 ETH',
      amountRemainingText: '0.003344 ETH',
      paymentLink: `https://example.invalid/pay/${'x'.repeat(1500)}`,
      paymentUri: `ethereum:${ADDRESS}@1?value=3344000000000000`,
    });
    const div = await mount(<PrintInvoiceDocument invoice={invoice} />);
    const text = div.textContent ?? '';
    expect(div.querySelector('svg')).not.toBeNull();
    expect(text).toContain('Scan to pay.');
    expect(text).not.toContain('Scan to pay the address above.');
    expect(text).toContain('send exactly 0.003344 ETH on Ethereum');
  });

  it('download does not revoke the blob URL in the same tick', async () => {
    const urlStub = URL as unknown as Record<string, unknown>;
    const originalCreate = urlStub.createObjectURL;
    const originalRevoke = urlStub.revokeObjectURL;
    const revoke = vi.fn();
    urlStub.createObjectURL = () => 'blob:iter5';
    urlStub.revokeObjectURL = revoke;
    const clickSpy = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    vi.useFakeTimers();
    try {
      const div = await mount(
        <InvoiceCard
          invoice={buildPaymentInvoice({
            id: 'pay_iter5dl', label: 'Sample mug', amountDueText: '0.01 ETH',
            networkName: 'Ethereum', address: ADDRESS, status: 'pending',
            paymentLink: 'https://example.invalid/pay/iter5dl',
          })}
        />,
      );
      const button = Array.from(div.querySelectorAll('button')).find(
        (b) => b.textContent === 'Download (.txt)',
      );
      await act(async () => {
        button?.click();
      });
      expect(clickSpy).toHaveBeenCalled();
      // Same-tick revoke cancelled the download in Chromium (iter5).
      expect(revoke).not.toHaveBeenCalled();
      await act(async () => {
        vi.advanceTimersByTime(1000);
      });
      expect(revoke).toHaveBeenCalledWith('blob:iter5');
    } finally {
      vi.useRealTimers();
      clickSpy.mockRestore();
      urlStub.createObjectURL = originalCreate;
      urlStub.revokeObjectURL = originalRevoke;
    }
  });

  it('return countdown is not a per-second live region', async () => {
    const div = await mount(
      <ReturnToMerchant
        redirectUrl="https://example.invalid/return"
        id="pay_iter5return"
        txHash={TX}
        confirmed
        autoRedirect
      />,
    );
    expect(div.textContent).toContain('Returning in 30 seconds');
    // B-34: announcement mirror lives on the page; the
    // per-second countdown itself is not a live region.
    const live = div.querySelectorAll('[aria-live]');
    expect(live).toHaveLength(0);
    expect(div.textContent).toContain('Stay on this page');
  });

  it('P3: no paid return before confirmation; unknown-age return is manual only', async () => {
    // Unconfirmed (defaults): renders nothing at all.
    const unconfirmed = await mount(
      <ReturnToMerchant
        redirectUrl="https://example.invalid/return"
        id="pay_p3unconfirmed"
        txHash={TX}
      />,
    );
    expect(unconfirmed.textContent).not.toContain('Return to merchant');
    expect(unconfirmed.querySelector('a')).toBeNull();
    // Confirmed, no auto-redirect: manual button, no countdown,
    // no Stay control, plain older-link note.
    const manual = await mount(
      <ReturnToMerchant
        redirectUrl="https://example.invalid/return"
        id="pay_p3manual"
        txHash={TX}
        confirmed
      />,
    );
    expect(manual.textContent).toContain('Return to merchant');
    expect(manual.textContent).toContain('no automatic return');
    expect(manual.textContent).not.toContain('Returning in');
    expect(manual.textContent).not.toContain('Stay on this page');
    const href = manual.querySelector('a')?.getAttribute('href') ?? '';
    expect(href).toContain('bawa_status=paid');
  });
});

describe('iter10 A15/A17 print + pill (preview)', () => {
  it('A15: pill names seen-after-expiry, matching the invoice status', async () => {
    const div = await mount(
      <PaymentStatusPill status="completed" paidLate paidLateObserved />,
    );
    expect(div.textContent).toContain('Paid (seen after expiry)');
    const header = await mount(
      <PaymentStepper status="completed" paidLate />,
    );
    expect(header.textContent).toContain('Paid (after expiry)');
  });

  it('A17: bare-address print QR caption says address-only, no exact-amount claim for the code', async () => {
    const longLink = `https://example.invalid/pay?x=${'a'.repeat(4000)}`;
    const inv = buildPaymentInvoice({
      id: 'iter10-print',
      label: 'Sample mug',
      amountDueText: '25 USDC',
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'pending',
      paymentLink: longLink,
      paymentUri: null,
      statusAsOfMs: Date.UTC(2026, 11, 19, 6, 0),
      failedCount: 1,
    });
    const div = await mount(<PrintInvoiceDocument invoice={inv} />);
    expect(div.textContent).toContain(
      'This QR code holds the address only — no amount, no network.',
    );
    expect(div.textContent).toContain('Check your wallet is on Ethereum');
    expect(div.textContent).not.toContain('Scan to pay.');
    expect(div.textContent).toContain('Status as of');
    expect(div.textContent).toContain('1 payment attempt failed');
  });

  it('A16: print document carries the tolerance note', async () => {
    const inv = buildPaymentInvoice({
      id: 'iter10-print-2',
      label: 'Sample mug',
      amountDueText: '25 USDC',
      networkName: 'Ethereum',
      address: ADDRESS,
      status: 'completed',
      amountPaidText: '24.9 USDC',
      withinTolerance: true,
      toleranceShortText: '0.1 USDC',
    });
    const div = await mount(<PrintInvoiceDocument invoice={inv} />);
    expect(div.textContent).toContain(
      'Counted as paid in full within the merchant tolerance (short by 0.1 USDC).',
    );
  });
});

describe('iter11 B-13 stepper', () => {
  it('expired part-payment keeps reached steps and marks Partially paid', async () => {
    const div = await mount(
      <PaymentStepper status="expired" receivedPartial />,
    );
    expect(div.textContent).toContain(
      'Payment expired after a part payment',
    );
  });

  it('expired with nothing received still stops at Waiting', async () => {
    const div = await mount(<PaymentStepper status="expired" />);
    expect(div.textContent).toContain(
      'Payment expired before completion',
    );
  });
});

describe('iter13 lane B (preview)', () => {
  it('B-23: copy text puts status + send-exactly under Total, warns network, notes link', async () => {
    const { formatPaymentInvoiceText } = await import('../wallet/payment-pages');
    const text = formatPaymentInvoiceText(buildPaymentInvoice({
      id: 'pay_iter13b23', label: 'Sample mug', reference: 'ORD-42',
      merchantName: 'Test Shop', amountDueText: '0.01 ETH',
      amountPaidText: '0.006656 ETH', amountRemainingText: '0.003344 ETH',
      networkName: 'Ethereum', address: ADDRESS, status: 'partial',
      paymentLink: 'https://example.invalid/pay/iter13',
    }));
    const lines = text.split('\n');
    const totalAt = lines.findIndex((l) => l.startsWith('Total:'));
    expect(lines[totalAt + 1]).toBe('Status: Partially paid');
    expect(lines[totalAt + 2]).toContain('Send exactly 0.003344 ETH on Ethereum only');
    expect(lines[totalAt + 2]).toContain('other networks can lose funds');
    expect(text).toContain('anyone with this link can view the status and pay');
  });

  it('B-15: payer invoice starts collapsed, Show expands it', async () => {
    const div = await mount(<InvoiceCard invoice={invoice('pending')} summaryOnly />);
    const toggle = div.querySelector('button[aria-label="Show invoice details"]');
    expect(toggle).not.toBeNull();
    expect(toggle?.getAttribute('aria-expanded')).toBe('false');
    await act(async () => { (toggle as HTMLButtonElement).click(); });
    const hide = div.querySelector('button[aria-label="Hide invoice details"]');
    expect(hide?.getAttribute('aria-expanded')).toBe('true');
  });

  it('B-29: unnamed merchant reads Payment request, not Bawa', async () => {
    const div = await mount(<MerchantHeader status="pending" />);
    expect(div.textContent).toContain('Payment request');
    expect(div.textContent).not.toContain('Bawa');
  });

  it('B-10: share button is a full-width row of its own', async () => {
    const share = vi.fn(async () => undefined);
    Object.defineProperty(navigator, 'share', { value: share, configurable: true });
    const { SharePaymentButton } = await import('./payment-invoice');
    const div = await mount(<SharePaymentButton title="Pay 25 USDC" />);
    const button = div.querySelector('button');
    expect(button?.textContent).toBe('Share payment link');
    expect(button?.className).toContain('w-full');
    await act(async () => { button?.click(); });
    expect(share).toHaveBeenCalledTimes(1);
  });
});

describe('iter14 adversarial interactions', () => {
  it('enlarge dialog traps Tab and returns focus to the opener', async () => {
    const { QrEnlargeDialog } = await import('./payment-invoice');
    const opener = document.createElement('button');
    opener.textContent = 'Enlarge QR code';
    document.body.appendChild(opener);
    opener.focus();
    let closed = false;
    const div = await mount(
      <QrEnlargeDialog
        value="ethereum:0x742d35Cc6634C0532925a3b844Bc454e4438f44e@1?value=1"
        title="Pay"
        caption="Send exactly 0.01 ETH on Ethereum only"
        onClose={() => { closed = true; }}
      />,
    );
    const close = div.querySelector('button');
    expect(close?.getAttribute('aria-label') ?? close?.textContent).toContain('Close');
    close?.focus();
    // Tab from the only focusable control stays inside.
    await act(async () => {
      document.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }),
      );
    });
    expect(document.activeElement).toBe(close);
    expect(closed).toBe(false);
    // Escape closes; unmount returns focus to the opener.
    await act(async () => {
      document.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
      );
    });
    expect(closed).toBe(true);
    const entry = mounted.pop();
    if (entry) {
      await act(async () => entry.root.unmount());
      entry.div.remove();
    }
    expect(document.activeElement).toBe(opener);
    opener.remove();
  });

  it('iter21: a parent re-render does not steal focus from the open dialog', async () => {
    const { QrEnlargeDialog } = await import('./payment-invoice');
    const opener = document.createElement('button');
    opener.textContent = 'Enlarge QR code';
    document.body.appendChild(opener);
    opener.focus();
    const div = await mount(
      <QrEnlargeDialog
        value="ethereum:0x742d35Cc6634C0532925a3b844Bc454e4438f44e@1?value=1"
        title="Pay"
        caption="Send exactly 0.01 ETH on Ethereum only"
        onClose={() => undefined}
      />,
    );
    const close = div.querySelector('button');
    close?.focus();
    expect(document.activeElement).toBe(close);
    // The payer page re-renders every second with a fresh inline
    // onClose; that must not run the focus-restore cleanup.
    const entry = mounted[mounted.length - 1];
    await act(async () => {
      entry?.root.render(
        <QrEnlargeDialog
          value="ethereum:0x742d35Cc6634C0532925a3b844Bc454e4438f44e@1?value=1"
          title="Pay"
          caption="Send exactly 0.01 ETH on Ethereum only"
          onClose={() => undefined}
        />,
      );
    });
    expect(document.activeElement).toBe(close);
    opener.remove();
  });

  it('share failure is named; dismissing the sheet is not', async () => {
    const { SharePaymentButton } = await import('./payment-invoice');
    const failing = vi.fn(async () => { throw new Error('denied'); });
    Object.defineProperty(navigator, 'share', { value: failing, configurable: true });
    const div = await mount(<SharePaymentButton title="Pay 25 USDC" />);
    await act(async () => { div.querySelector('button')?.click(); });
    expect(div.querySelector('button')?.textContent).toContain('Share failed');
    const abort = new Error('dismissed');
    abort.name = 'AbortError';
    Object.defineProperty(navigator, 'share', {
      value: vi.fn(async () => { throw abort; }),
      configurable: true,
    });
    const div2 = await mount(<SharePaymentButton title="Pay 25 USDC" />);
    await act(async () => { div2.querySelector('button')?.click(); });
    expect(div2.querySelector('button')?.textContent).toBe('Share payment link');
  });
});

describe('iter18 print/copy instruction (preview)', () => {
  it('paid, expired and detected print the do-not-send instruction copy already had', async () => {
    for (const [status, needle] of [
      ['completed', 'Do not send more to this address.'],
      ['expired', 'Do not send more to this address.'],
      ['settling', 'Payment detected — do not resend.'],
    ] as const) {
      const div = await mount(<PrintInvoiceDocument invoice={invoice(status)} />);
      expect(div.textContent).toContain(needle);
      expect(div.querySelector('svg')).toBeNull();
    }
  });

  it('unchecked payable invoice prints no QR and no send-exactly (B-01 on paper)', async () => {
    const { formatPaymentInvoiceText } = await import('../wallet/payment-pages');
    const inv = buildPaymentInvoice({
      id: 'iter18-unchecked', label: 'Sample mug', amountDueText: '0.01 ETH',
      networkName: 'Ethereum', address: ADDRESS, status: 'pending',
      statusAsOfMs: null,
      paymentLink: 'https://example.invalid/pay/iter18',
    });
    const div = await mount(<PrintInvoiceDocument invoice={inv} />);
    expect(div.querySelector('svg')).toBeNull();
    expect(div.textContent).toContain('Status not checked yet');
    expect(div.textContent).not.toContain('Send exactly');
    expect(div.textContent).not.toContain('send exactly');
    const text = formatPaymentInvoiceText(inv);
    expect(text).toContain('Status not checked yet');
    expect(text).not.toContain('Send exactly');
  });

  it('amount-unavailable invoice never says send exactly the sentence', async () => {
    const { formatPaymentInvoiceText } = await import('../wallet/payment-pages');
    const inv = buildPaymentInvoice({
      id: 'iter18-unavailable', label: 'Sample mug',
      amountDueText: 'Amount unavailable in ETH — price could not be shown',
      networkName: 'Ethereum', address: ADDRESS, status: 'pending',
      statusAsOfMs: Date.UTC(2026, 11, 19),
      paymentLink: 'https://example.invalid/pay/iter18',
    });
    const div = await mount(<PrintInvoiceDocument invoice={inv} />);
    expect(div.querySelector('svg')).toBeNull();
    expect(div.textContent).toContain('Amount could not be shown');
    expect(div.textContent).not.toContain('Send exactly Amount');
    expect(formatPaymentInvoiceText(inv)).toContain('Do not send yet');
    expect(formatPaymentInvoiceText(inv)).not.toContain('Send exactly Amount');
  });

  it('no token chosen: link QR opens the chooser, caption never send-exactly', async () => {
    const { formatPaymentInvoiceText } = await import('../wallet/payment-pages');
    const inv = buildPaymentInvoice({
      id: 'iter18-choose', label: 'Sample mug', amountDueText: '25 USDC',
      networkName: null, address: null, status: 'pending',
      statusAsOfMs: Date.UTC(2026, 11, 19),
      paymentLink: 'https://example.invalid/pay/iter18',
    });
    const div = await mount(<PrintInvoiceDocument invoice={inv} />);
    expect(div.querySelector('svg')).not.toBeNull();
    expect(div.textContent).toContain('choose how to pay');
    expect(div.textContent).not.toContain('Send exactly');
    expect(formatPaymentInvoiceText(inv)).toContain('choose how to pay');
    expect(formatPaymentInvoiceText(inv)).not.toContain('Send exactly');
  });

  it('expired long link does not tell the reader to scan a QR that is not printed', async () => {
    const longLink = `https://example.invalid/bawa/pay?mode=multi&${'opt=eth%7C%7C%7C&'.repeat(40)}id=iter18`;
    const div = await mount(
      <PrintInvoiceDocument
        invoice={buildPaymentInvoice({
          id: 'iter18-long-expired', label: 'Sample mug',
          amountDueText: '25 USDC', networkName: 'Ethereum',
          address: ADDRESS, status: 'expired',
          statusAsOfMs: Date.UTC(2026, 11, 19), paymentLink: longLink,
        })}
      />,
    );
    expect(div.querySelector('svg')).toBeNull();
    expect(div.textContent).toContain('Link too long to print');
    expect(div.textContent).not.toContain('scan the QR');
    expect(div.textContent).toContain('Do not send more');
  });
});

describe('parseTransactionIdInput (paid but not detected)', () => {
  const hash = '0x' + 'ab'.repeat(32);
  it('accepts a raw EVM hash and an explorer URL carrying it', () => {
    expect(parseTransactionIdInput(hash, 'evm')).toBe(hash);
    expect(parseTransactionIdInput(`https://eth.blockscout.com/tx/${hash}`, 'evm')).toBe(hash);
    expect(parseTransactionIdInput(`  ${hash}  `, 'evm')).toBe(hash);
  });
  it('accepts a non-EVM ID shape and rejects garbage', () => {
    expect(parseTransactionIdInput('5'.repeat(64), 'evm')).toBe('0x' + '5'.repeat(64));
    expect(parseTransactionIdInput('0x742d35Cc6634C0532925a3b844Bc454e4438f44e', 'evm')).toBeNull();
    expect(parseTransactionIdInput('hello world', 'non-evm')).toBeNull();
    expect(parseTransactionIdInput('', 'evm')).toBeNull();
    expect(parseTransactionIdInput('https://example.com/', 'evm')).toBeNull();
    expect(parseTransactionIdInput('x'.repeat(600), 'non-evm')).toBeNull();
  });
});
