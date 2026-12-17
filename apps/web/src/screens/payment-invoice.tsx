// Batch 4 (enable-all payment/invoice remake): shared invoice UI for
// the payer pages and the create wizard. One invoice, generated from
// the same data as the payment page — summary first (Stripe shape),
// exact amount and network impossible to miss (BTCPay shape), honest
// footer, printable + copyable. Bounded branding only: merchant name
// with an initial avatar, no free-form CSS or logo URLs.
//
// Batch B (16h programme, DECISIONS §130): printing renders a
// dedicated A4 invoice document (PrintInvoiceDocument, portalled
// beside #root and shown only by the print stylesheet in
// globals.css) — never a screenshot of the webpage. The document
// carries issuer, item, reference, exact amount/token/network,
// pay-to address in full, a payment QR while payable, status,
// dates and the full transaction hash once confirmed. Status text
// is the honest paymentStatusText: never "Paid" before on-chain
// confirmation. No animation, no app chrome, no buttons.
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { SafeQrCode, fitsQrPayload } from './qr-frame';
import {
  buildReturnUrl,
  formatPaymentInvoiceText,
  isSupportContact,
  type PaymentInvoice,
} from '../wallet/payment-pages';
import { isSafeHttpsUrl } from '../wallet/guards';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { firstDisplayCharacters } from '../ui/components/display-text';

/** Merchant name with initial avatar, or the plain Bawa mark. */
export function MerchantHeader({ merchantName }: { merchantName?: string }) {
  if (merchantName === undefined || merchantName.trim() === '') {
    return <p className="text-sm font-semibold text-ink">Bawa</p>;
  }
  const initial = firstDisplayCharacters(merchantName.trim(), 1).toUpperCase();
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

function PrintRow({ term, children }: { term: string; children: ReactNode }) {
  return (
    <div className="flex items-baseline justify-between gap-8 border-b border-ink/20 py-2">
      <dt className="shrink-0 text-sm text-muted-foreground">{term}</dt>
      <dd className="min-w-0 text-right text-sm break-words text-ink">
        {children}
      </dd>
    </div>
  );
}

/**
 * The print-only A4 invoice document. Hidden on screen; the print
 * stylesheet hides the app and shows only this. QR appears only
 * while the invoice is payable (waiting / partially paid) so a
 * printed paid or expired invoice never invites another payment.
 */
export function PrintInvoiceDocument({ invoice }: { invoice: PaymentInvoice }) {
  const payable =
    invoice.statusText === 'Waiting for payment' ||
    invoice.statusText === 'Partially paid';
  // Fix loop 2 (2026-12-14): an all-payable payment link exceeds QR
  // capacity and QRCodeSVG threw uncaught from this print document
  // (portalled, always mounted), crashing creation and the payer
  // page. A too-long link falls back to the pay-to address QR; the
  // full link still prints above. SafeQrCode never throws.
  const linkFitsQr =
    invoice.paymentLink !== null && fitsQrPayload(invoice.paymentLink);
  const qrValue = payable
    ? linkFitsQr
      ? invoice.paymentLink
      : invoice.address
    : null;
  const printedText = new Date().toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
  return (
    <article
      aria-label={`Invoice ${invoice.number} (print)`}
      className="bawa-print-invoice mx-auto max-w-[170mm] bg-white font-sans"
    >
      <div className="flex items-start justify-between gap-8 border-b-2 border-ink pb-4">
        <div>
          <p className="text-xl font-bold text-ink">
            {invoice.merchantName ?? 'Bawa'}
          </p>
          <p className="mt-1 text-sm text-muted-foreground">Invoice</p>
          {invoice.devnet && (
            <p className="mt-1 text-sm font-bold text-ink">
              DEVNET — test payment request. Not real funds.
            </p>
          )}
        </div>
        <dl className="text-right text-sm">
          <div>
            <dt className="inline text-muted-foreground">Number </dt>
            <dd className="inline font-mono font-semibold text-ink">
              {invoice.number}
            </dd>
          </div>
          {invoice.createdText !== null && (
            <div>
              <dt className="inline text-muted-foreground">Date </dt>
              <dd className="inline text-ink">{invoice.createdText}</dd>
            </div>
          )}
          <div>
            <dt className="inline text-muted-foreground">Status </dt>
            <dd className="inline font-semibold text-ink">
              {invoice.statusText}
            </dd>
          </div>
        </dl>
      </div>

      <dl className="mt-2">
        {invoice.devnet && (
          <PrintRow term="Network type">
            <span className="font-bold">
              DEVNET — test payment request. Not real funds.
            </span>
          </PrintRow>
        )}
        <PrintRow term="Item">{invoice.label}</PrintRow>
        {invoice.reference !== null && (
          <PrintRow term="Reference">{invoice.reference}</PrintRow>
        )}
        <PrintRow term="Amount due">
          <span className="text-base font-bold">{invoice.amountDueText}</span>
          {invoice.fiatText !== null && (
            <span className="text-muted-foreground"> ({invoice.fiatText})</span>
          )}
        </PrintRow>
        {invoice.amountPaidText !== null && (
          <PrintRow term="Amount paid">{invoice.amountPaidText}</PrintRow>
        )}
        {invoice.amountRemainingText !== null && (
          <PrintRow term="Remaining">{invoice.amountRemainingText}</PrintRow>
        )}
        {invoice.networkName !== null && (
          <PrintRow term="Network">{invoice.networkName}</PrintRow>
        )}
        {invoice.address !== null && (
          <PrintRow term="Pay to">
            <span className="font-mono text-[13px] break-all">
              {invoice.address}
            </span>
          </PrintRow>
        )}
        {invoice.txHash !== null && (
          <PrintRow term="Transaction">
            <span className="font-mono text-[13px] break-all">
              {invoice.txHash}
            </span>
          </PrintRow>
        )}
        {invoice.explorerUrl !== null && (
          <PrintRow term="Explorer">
            <span className="font-mono text-[13px] break-all">
              {invoice.explorerUrl}
            </span>
          </PrintRow>
        )}
        {invoice.paymentLink !== null && (
          <PrintRow term="Payment page">
            {invoice.paymentLink.length <= 300 ? (
              <span className="font-mono text-[13px] break-all">
                {invoice.paymentLink}
              </span>
            ) : (
              // Iter17: an all-payable link is thousands of
              // characters; printing it filled the invoice with
              // wrapped URL text nobody can type. The QR (or the
              // pay-to address above) carries the payment; the full
              // link stays copyable on screen.
              <span>Link too long to print — scan the QR code or copy the link from the payment page.</span>
            )}
          </PrintRow>
        )}
      </dl>

      {qrValue !== null && (
        <figure className="mt-6 flex flex-col items-center gap-2">
          <SafeQrCode
            value={qrValue}
            size={180}
            level="Q"
            fgColor="#111111"
            bgColor="#ffffff"
            title={`Pay ${invoice.amountDueText} for invoice ${invoice.number}`}
            fallback={null}
          />
          <figcaption className="text-center text-sm text-muted-foreground">
            {linkFitsQr
              ? 'Scan to open the payment page.'
              : 'Scan to pay the address above.'}{' '}
            Send exactly {invoice.amountDueText}
            {invoice.networkName !== null ? ` on ${invoice.networkName}` : ''}.
          </figcaption>
        </figure>
      )}

      <div className="mt-8 border-t border-ink/20 pt-3 text-sm text-muted-foreground">
        <p>Paid directly to the merchant wallet. Bawa never holds funds.</p>
        <p className="mt-1">
          Printed {printedText}. Status is as shown above; a payment is
          final only once confirmed on-chain.
        </p>
      </div>
    </article>
  );
}

/**
 * The invoice card: number, item, reference, amount due/paid/
 * remaining, network, status, date, transaction. Copy gives the
 * plain-text invoice; Print prints the dedicated A4 document.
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
      {invoice.devnet && (
        <p className="text-sm font-bold text-ink">
          DEVNET — test payment request. Not real funds.
        </p>
      )}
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
                <span className="sr-only">View transaction on explorer: </span>
                {invoice.txHash.length > 20
                  ? `${invoice.txHash.slice(0, 10)}…${invoice.txHash.slice(-8)}`
                  : invoice.txHash}
              {/* Iter65: a new-tab link did not say so. */}
              <span className="sr-only"> (opens in a new tab)</span>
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
      {typeof document !== 'undefined'
        ? createPortal(
            <PrintInvoiceDocument invoice={invoice} />,
            document.body,
          )
        : null}
    </section>
  );
}

/** Support contact line for the states where payers need help. */
export function SupportLine({ supportContact }: { supportContact?: string }) {
  if (supportContact === undefined || supportContact.trim() === '') return null;
  const value = supportContact.trim();
  // Iter53: revalidate at render. An https support URL must
  // carry no credentials; an email is encoded so it cannot
  // inject mailto headers; anything else is plain text.
  const href = isSafeHttpsUrl(value, 200)
    ? value
    : isSupportContact(value) && !value.includes('://')
      ? 'mailto:' + encodeURIComponent(value)
      : null;
  return (
    <p className="text-base leading-6 text-ink">
      Need help? Contact the merchant:{' '}
      {href === null ? (
        <span className="break-all font-semibold">{value}</span>
      ) : (
        <a href={href} className="break-all font-semibold text-link underline">
          {value}
          {/* Iter65: this link leaves the payment page (or
              opens the email app) without saying so. */}
          <span className="sr-only">
            {href.startsWith('mailto:')
              ? ' (opens your email app)'
              : ' (leaves this payment page)'}
          </span>
        </a>
      )}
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

  // Iter78: the countdown decremented once per timer tick,
  // so hidden-tab throttling and sleep stretched the stated
  // 10 seconds and the text was wrong on return. Count
  // visible seconds from a deadline instead: hiding the tab
  // pauses what is left (the payer may be checking their
  // wallet app), returning resumes it, and the number on
  // screen is always the seconds the payer actually has.
  const remainingMsRef = useRef(10_000);
  useEffect(() => {
    if (target === null || cancelled) return undefined;
    let deadlineMs = Date.now() + remainingMsRef.current;
    let timer: number | undefined;
    const tick = () => {
      const leftMs = deadlineMs - Date.now();
      remainingMsRef.current = Math.max(0, leftMs);
      setSecondsLeft(Math.ceil(Math.max(0, leftMs) / 1000));
      if (leftMs <= 0) {
        window.location.assign(target);
        return;
      }
      timer = window.setTimeout(tick, Math.min(1000, leftMs));
    };
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') {
        remainingMsRef.current = Math.max(
          0,
          deadlineMs - Date.now(),
        );
        if (timer !== undefined) window.clearTimeout(timer);
        timer = undefined;
      } else if (timer === undefined) {
        deadlineMs = Date.now() + remainingMsRef.current;
        tick();
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    if (document.visibilityState !== 'hidden') tick();
    return () => {
      if (timer !== undefined) window.clearTimeout(timer);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [target, cancelled]);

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
          {secondsLeft <= 0
            ? 'Returning now. The merchant verifies payment on-chain.'
            : `Returning in ${secondsLeft} second${secondsLeft === 1 ? '' : 's'}. The merchant verifies payment on-chain.`}
        </p>
      )}
    </div>
  );
}
