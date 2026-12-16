// @vitest-environment jsdom
// Batch B print invoice document: a dedicated A4 document, never a
// webpage screenshot. QR only while payable, full address and
// transaction hash, honest status (never Paid before confirmation),
// no API-key expiry anywhere.
import { afterEach, describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';
import { InvoiceCard, PrintInvoiceDocument } from './payment-invoice';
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
    expect(text).toContain('Waiting for payment');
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
    expect(text).toContain('Scan to pay the address above.');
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
