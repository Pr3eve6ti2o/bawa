// Batch 4 (enable-all payment/invoice remake): shared invoice UI for
// the payer pages and the create wizard. One invoice, generated from
// the same data as the payment page — summary first (Stripe shape),
// exact amount and network impossible to miss (BTCPay shape), honest
// footer, printable + copyable. Bounded branding only: merchant name
// with an initial avatar, no free-form CSS or logo URLs.
import { useEffect, useState, type ReactNode } from 'react';
import {
  buildReturnUrl,
  formatPaymentInvoiceText,
  type PaymentInvoice,
} from '../wallet/payment-pages';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';

/** Merchant name with initial avatar, or the plain Bawa mark. */
export function MerchantHeader({ merchantName }: { merchantName?: string }) {
  if (merchantName === undefined || merchantName.trim() === '') {
    return <p className="text-sm font-semibold text-ink">Bawa</p>;
  }
  const initial = merchantName.trim().charAt(0).toUpperCase();
  return (
    <p className="flex items-center gap-2 text-base font-semibold text-ink">
      <span
        aria-hidden="true"
        className="flex size-8 shrink-0 items-center justify-center rounded-full border border-ink bg-sun text-sm font-bold"
      >
        {initial}
      </span>
      <span className="min-w-0 truncate">{merchantName}</span>
    </p>
  );
}

function InvoiceRow({ term, children }: { term: string; children: ReactNode }) {
  return (
    <div className="flex items-baseline justify-between gap-4">
      <dt className="shrink-0 text-muted-foreground">{term}</dt>
      <dd className="min-w-0 break-words text-right text-ink">{children}</dd>
    </div>
  );
}

/**
 * The invoice card: number, item, reference, amount due/paid/
 * remaining, network, status, date, transaction. Copy gives the
 * plain-text invoice; Print prints the page with this card on it.
 */
export function InvoiceCard({ invoice }: { invoice: PaymentInvoice }) {
  return (
    <section
      aria-label={`Invoice ${invoice.number}`}
      className="space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
    >
      <h2 className="flex items-baseline justify-between gap-4 text-base font-semibold text-ink">
        <span>Invoice</span>
        <span className="font-mono text-sm font-normal">{invoice.number}</span>
      </h2>
      <dl className="space-y-1 text-sm">
        {invoice.merchantName !== null && (
          <InvoiceRow term="From">{invoice.merchantName}</InvoiceRow>
        )}
        <InvoiceRow term="Item">{invoice.label}</InvoiceRow>
        {invoice.reference !== null && (
          <InvoiceRow term="Reference">{invoice.reference}</InvoiceRow>
        )}
        {invoice.createdText !== null && (
          <InvoiceRow term="Date">{invoice.createdText}</InvoiceRow>
        )}
        <InvoiceRow term="Amount due">
          <span className="font-semibold">{invoice.amountDueText}</span>
          {invoice.fiatText !== null && (
            <span className="text-muted-foreground"> ({invoice.fiatText})</span>
          )}
        </InvoiceRow>
        {invoice.amountPaidText !== null && (
          <InvoiceRow term="Amount paid">{invoice.amountPaidText}</InvoiceRow>
        )}
        {invoice.amountRemainingText !== null && (
          <InvoiceRow term="Remaining">{invoice.amountRemainingText}</InvoiceRow>
        )}
        {invoice.networkName !== null && (
          <InvoiceRow term="Network">{invoice.networkName}</InvoiceRow>
        )}
        <InvoiceRow term="Status">{invoice.statusText}</InvoiceRow>
        {invoice.txHash !== null && (
          <InvoiceRow term="Transaction">
            {invoice.explorerUrl !== null ? (
              <a
                href={invoice.explorerUrl}
                target="_blank"
                rel="noreferrer"
                className="break-all font-mono underline"
              >
                {invoice.txHash.length > 20
                  ? `${invoice.txHash.slice(0, 10)}…${invoice.txHash.slice(-8)}`
                  : invoice.txHash}
              </a>
            ) : (
              <span className="break-all font-mono">{invoice.txHash}</span>
            )}
          </InvoiceRow>
        )}
      </dl>
      <div className="flex flex-wrap gap-2 print:hidden">
        <CopyButton
          value={formatPaymentInvoiceText(invoice)}
          label="Copy invoice"
          copyLabel="Copy invoice"
        />
        <Button
          type="button"
          variant="secondary"
          onClick={() => window.print()}
        >
          Print invoice
        </Button>
      </div>
    </section>
  );
}

/** Support contact line for the states where payers need help. */
export function SupportLine({ supportContact }: { supportContact?: string }) {
  if (supportContact === undefined || supportContact.trim() === '') return null;
  const value = supportContact.trim();
  const href = value.includes('@') && !value.startsWith('https://')
    ? `mailto:${value}`
    : value;
  return (
    <p className="text-base leading-6 text-ink">
      Need help? Contact the merchant:{' '}
      <a href={href} className="break-all font-semibold text-link underline">
        {value}
      </a>
    </p>
  );
}

/**
 * Return-to-merchant after a confirmed payment: a button plus a
 * 10-second auto-redirect countdown the payer can cancel. The
 * appended facts are labelled unverified — the merchant verifies
 * on-chain, this redirect is navigation, not proof of payment.
 */
export function ReturnToMerchant({
  redirectUrl,
  id,
  reference,
  txHash,
}: {
  redirectUrl?: string;
  id: string;
  reference?: string;
  txHash: string | null;
}) {
  const [secondsLeft, setSecondsLeft] = useState(10);
  const [cancelled, setCancelled] = useState(false);
  const target =
    redirectUrl === undefined
      ? null
      : buildReturnUrl(redirectUrl, { id, reference, txHash, status: 'paid' });

  useEffect(() => {
    if (target === null || cancelled) return undefined;
    if (secondsLeft <= 0) {
      window.location.assign(target);
      return undefined;
    }
    const timer = setTimeout(() => setSecondsLeft((value) => value - 1), 1000);
    return () => clearTimeout(timer);
  }, [target, cancelled, secondsLeft]);

  if (target === null) return null;
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2">
        <Button type="button" variant="primary" asChild>
          <a href={target}>Return to merchant</a>
        </Button>
        {!cancelled && (
          <Button type="button" variant="secondary" onClick={() => setCancelled(true)}>
            Stay on this page
          </Button>
        )}
      </div>
      {!cancelled && (
        <p className="text-sm text-muted-foreground" aria-live="polite">
          Returning in {secondsLeft} seconds. The merchant verifies payment on-chain.
        </p>
      )}
    </div>
  );
}
