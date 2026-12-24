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
  formatExpiryClockTime,
  formatPaymentCountdown,
  formatPaymentInvoiceText,
  groupExactAmountText,
  paymentInvoiceInstruction,
  isSupportContact,
  paymentStatusLabel,
  type PaymentInvoice,
  type PaymentStatus,
} from '../wallet/payment-pages';
import type { ChainId } from '../engine/boundary';
import { isSafeHttpsUrl } from '../wallet/guards';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { copyTextToClipboard } from '../ui/components/copy-text';
import { firstDisplayCharacters } from '../ui/components/display-text';

/**
 * Iter8 overlay sheets (iter6 idea on the iter7 base): the
 * txID help, payable invoice details and multi token chooser
 * open as bottom sheets so expanding them no longer grows the
 * page. aria-modal must behave like one — focus moves into
 * the sheet, Tab stays inside, Escape closes, and closing
 * returns focus to the opener (or, where the opener unmounts
 * while the sheet is open, to the entry control that replaces
 * it). onClose is read through a ref: callers pass inline
 * callbacks and the payer page re-renders every second.
 */
/**
 * Round14 F2: aria-modal alone does not stop screen-reader
 * browse / touch exploration of the page behind a sheet.
 * Inert every sibling on the path from the sheet up to (not
 * including) body, except the sheet's own backdrop button
 * (tabIndex -1, click-to-close stays). Returns a restore
 * function that removes only the inert attributes it set.
 */
function inertBackground(sheet: HTMLElement): () => void {
  const inerted: HTMLElement[] = [];
  let node: HTMLElement | null = sheet;
  while (node !== null && node.parentElement !== null && node.parentElement !== document.body) {
    const parent: HTMLElement = node.parentElement;
    for (const sibling of Array.from(parent.children)) {
      if (sibling === node || !(sibling instanceof HTMLElement)) continue;
      const isBackdrop =
        sibling instanceof HTMLButtonElement &&
        sibling.tabIndex === -1 &&
        sibling.classList.contains('fixed');
      if (isBackdrop || sibling.hasAttribute('inert')) continue;
      sibling.setAttribute('inert', '');
      inerted.push(sibling);
    }
    node = parent;
  }
  return () => {
    for (const el of inerted) el.removeAttribute('inert');
  };
}

export function usePaymentSheet(
  open: boolean,
  sheetRef: { current: HTMLElement | null },
  onClose: () => void,
  returnSelector?: string,
) {
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;
  useEffect(() => {
    if (!open) return;
    const opener = document.activeElement;
    const sheet = sheetRef.current;
    const focusables = () =>
      sheet === null
        ? []
        : Array.from(
            sheet.querySelectorAll<HTMLElement>(
              'button:not([disabled]), a[href], input:not([disabled]), summary, [tabindex]:not([tabindex="-1"])',
            ),
          ).filter(
            (el) =>
              el.offsetParent !== null &&
              // Round14 F1: unchecked radios are not tabbable
              // (only the checked radio is in the Tab order);
              // counting one as `last` let Tab escape the
              // chooser sheet to the page behind it.
              !(el instanceof HTMLInputElement && el.type === 'radio' && !el.checked),
          );
    const restoreBackground = sheet === null ? () => {} : inertBackground(sheet);
    focusables()[0]?.focus({ preventScroll: true });
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        onCloseRef.current();
        return;
      }
      if (event.key !== 'Tab' || sheet === null) return;
      const items = focusables();
      if (items.length === 0) return;
      const first = items[0] as HTMLElement;
      const last = items[items.length - 1] as HTMLElement;
      if (!sheet.contains(document.activeElement)) {
        event.preventDefault();
        (event.shiftKey ? last : first).focus();
      } else if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      restoreBackground();
      // Deferred a frame: the entry control that replaces the
      // opener (Change / Paid but not detected?) remounts in
      // the same commit, after this cleanup has run.
      requestAnimationFrame(() => {
        const active = document.activeElement;
        if (
          active !== null &&
          active.isConnected &&
          active !== document.body &&
          sheet !== null &&
          !sheet.contains(active)
        ) {
          return;
        }
        if (
          opener instanceof HTMLElement &&
          opener !== document.body &&
          opener.isConnected &&
          sheet !== null &&
          !sheet.contains(opener)
        ) {
          opener.focus({ preventScroll: true });
        } else if (returnSelector !== undefined) {
          document
            .querySelector<HTMLElement>(returnSelector)
            ?.focus({ preventScroll: true });
        }
      });
    };
  }, [open, sheetRef, returnSelector]);
}

// Makeover: one neutral avatar for every merchant. Random
// per-name colours read as random UI colours to the payer.
const MERCHANT_FILLS = ['bg-white/70 text-ink'] as const;

/** Deterministic themed avatar disc for a merchant name. */
export function MerchantAvatar({ merchantName, size = 40 }: { merchantName: string; size?: number }) {
  const trimmed = merchantName.trim();
  // Iter25: emoji/symbol-led names ("\U0001F381 Mug Shop") put a
  // cramped emoji+letter in the disc. Initials come from the
  // first letter/digit of each word; a name with none keeps a
  // single grapheme.
  const wordInitials = trimmed
    .split(/\s+/)
    .map((word) => word.match(/[\p{L}\p{N}]/u)?.[0] ?? '')
    .filter(Boolean);
  const initials = (
    wordInitials.length >= 2
      ? `${wordInitials[0] ?? ''}${wordInitials[1] ?? ''}`
      : wordInitials.length === 1
        ? (trimmed.match(/[\p{L}\p{N}][\p{L}\p{N}]/u)?.[0] ?? wordInitials[0] ?? '')
        : firstDisplayCharacters(trimmed, 1)
  ).toUpperCase() || '?';
  let hash = 0;
  for (let i = 0; i < trimmed.length; i += 1) hash = (hash * 31 + trimmed.charCodeAt(i)) >>> 0;
  const fill = MERCHANT_FILLS[hash % MERCHANT_FILLS.length];
  return (
    <span
      aria-hidden="true"
      className={`pay-avatar flex shrink-0 items-center justify-center rounded-full text-sm font-bold ${fill}`}
      style={{ width: size, height: size }}
    >
      {initials}
    </span>
  );
}

// P0: pill wording is the authoritative paymentStatusLabel, never a
// local synonym — badge, stepper, card and invoice must agree.
// Simplify port (2026-12-23): quiet dot + label, no fill — green
// only at Paid, red dot only on a failed attempt.
const STATUS_PILL_CLASS: Record<PaymentStatus, string> = {
  pending: 'text-muted-foreground',
  partial: 'text-muted-foreground',
  settling: 'text-muted-foreground',
  completed: 'text-success-text',
  overpaid: 'text-success-text',
  expired: 'text-muted-foreground',
};

/** Status as a pill: colour plus label, never colour alone. */
export function PaymentStatusPill({
  status,
  paidLate = false,
  paidLateObserved = false,
  balanceDetected = false,
  tone = 'light',
  failedAttempt = false,
}: {
  status: PaymentStatus;
  /** Iter33 P0-1: a failed attempt on a still-pending payment is
   * the headline, not "Waiting" — the payer must not re-pay blind
   * or walk away thinking nothing happened. */
  failedAttempt?: boolean;
  /** Iter21: 'dark' when the pill sits on the ink hero. */
  tone?: 'light' | 'dark';
  /** A15: the pill must say late too (round14 F4: it is not a
   * live region — the stepper sentence announces status once),
   * not plain "Paid" while summary/invoice name it. */
  paidLate?: boolean;
  paidLateObserved?: boolean;
  /** Balance-detected settling reads "verify on-chain", never Paid. */
  balanceDetected?: boolean;
}) {
  const failedHeadline = failedAttempt && status === 'pending';
  const pill = {
    label: failedHeadline
      ? 'Payment failed'
      : paymentStatusLabel(status, paidLate, paidLateObserved, balanceDetected),
    className: failedHeadline
      ? 'text-muted-foreground'
      : tone === 'dark' && status === 'expired'
        ? 'text-white'
        : STATUS_PILL_CLASS[status],
  };
  const dotClass = failedHeadline
    ? 'bg-error'
    : status === 'completed' || status === 'overpaid'
      ? 'bg-success'
      : 'bg-ink';
  return (
    <span
      className={`pay-status-pill ${failedHeadline ? 'pay-status-failed' : `pay-status-${status}`} ml-auto inline-flex shrink-0 items-center gap-[7px] whitespace-nowrap py-1 text-[13.5px] font-medium ${pill.className}`}
    >
      <span
        aria-hidden="true"
        className={`size-[7px] shrink-0 rounded-full ${dotClass} ${
          status === 'pending' || status === 'settling'
            ? 'motion-safe:animate-pulse'
            : ''
        }`}
      />
      {pill.label}
    </span>
  );
}

/** Simplify port: brand row — coral B mark + Bawa, quiet status
 * right, hairline under. The mark is decorative; the merchant
 * (link-supplied, not verified) is named in the meta line below,
 * never confused with Bawa itself. */
export function PaymentBrandRow({
  status,
  failedAttempt = false,
  paidLate = false,
  paidLateObserved = false,
  balanceDetected = false,
}: {
  status?: PaymentStatus;
  failedAttempt?: boolean;
  paidLate?: boolean;
  paidLateObserved?: boolean;
  balanceDetected?: boolean;
}) {
  return (
    <div className="pay-brandrow flex flex-wrap items-center justify-between gap-x-3 gap-y-1.5 border-b border-ink/[0.13] pb-3">
      <p className="flex items-center gap-[9px] text-[19px] font-bold tracking-[-0.02em] text-ink">
        <span aria-hidden="true" className="pay-brand-mark grid size-[30px] place-items-center rounded-lg bg-coral text-[18px] font-bold text-[#2b2b2b]">B</span>
        Bawa
      </p>
      {status !== undefined && (
        <PaymentStatusPill status={status} failedAttempt={failedAttempt} paidLate={paidLate} paidLateObserved={paidLateObserved} balanceDetected={balanceDetected} />
      )}
    </div>
  );
}

/** Simplify port: merchant + order as two quiet lines. The name
 * comes from the link and authenticates nothing — "Not verified"
 * stays beside it, shortened only in placement, not meaning. */
export function MerchantMetaLine({
  merchantName,
  label,
  reference,
  signedKeyId,
}: {
  merchantName?: string;
  label: string;
  reference?: string;
  /** Set only when the link signature verified. Proves the
   * params were not altered after signing — not who the
   * merchant is. Never render "Verified merchant". */
  signedKeyId?: string | null;
}) {
  const named = merchantName !== undefined && merchantName.trim() !== '';
  const borrowsBawaName = named && /bawa/i.test(merchantName);
  return (
    <div className="pay-meta min-w-0">
      {named ? (
        <p className="flex min-w-0 items-baseline gap-2">
          <span className="min-w-0 truncate text-[15px] font-semibold text-ink">
            <bdi>{merchantName}</bdi>
          </span>
          <span className="shrink-0 whitespace-nowrap text-xs text-muted-foreground">
            {'\u00b7'} {borrowsBawaName ? 'Name from the link — Bawa does not verify merchants' : signedKeyId ? `Signed \u00b7 key ${signedKeyId.slice(0, 8)}` : 'Not verified'}
          </span>
        </p>
      ) : (
        <p className="text-[15px] font-semibold text-ink">Payment request</p>
      )}
      <p className="mt-[3px] flex min-w-0 items-baseline gap-[5px] text-[13.5px] text-muted-foreground">
        <span className="min-w-16 flex-[0_1_auto] truncate">
          <bdi>{breakableContact(label)}</bdi>
        </span>
        {reference !== undefined && (
          <>
            <span aria-hidden="true">{'\u00b7'}</span>
            <span className="min-w-0 max-w-[220px] flex-[0_1_auto] break-words [overflow-wrap:anywhere]">
              Ref <bdi className="font-mono">{reference}</bdi>
            </span>
          </>
        )}
      </p>
    </div>
  );
}

/** Iter25: the summary heading carries the same shape disc as
 * the pill, so the plain summary card names its state at a
 * glance in any colour vision. */
export function PaymentSummaryDisc({ status }: { status: PaymentStatus }) {
  const shape =
    status === 'completed' || status === 'overpaid'
      ? '\u2713'
      : status === 'expired'
        ? '\u2715'
        : '\u25cf';
  const fill =
    status === 'completed' || status === 'overpaid'
      ? 'bg-success text-white'
      : status === 'expired'
        ? 'bg-ink text-white'
        : 'bg-ink/[0.07] text-ink';
  return (
    <span
      aria-hidden="true"
      className={`flex size-7 shrink-0 items-center justify-center rounded-full text-[13px] font-bold ${fill}`}
    >
      {shape}
    </span>
  );
}

// P0: "Seen" is "Detected", and a partial payment reads as partial
// in the stepper itself, not only in the badge.
function stepperSteps(
  status: PaymentStatus,
  expiredPartial: boolean,
  failedAttempt = false,
  paidLate = false,
  paidLateObserved = false,
  balanceDetected = false,
): readonly string[] {
  return [
    // Iter33: the step the payment stopped on names what
    // happened — "Failed" / "Expired", never "Waiting".
    failedAttempt && status === 'pending'
      ? 'Failed'
      : status === 'expired' && !expiredPartial
        ? 'Expired'
        : 'Waiting',
    status === 'partial' || expiredPartial ? 'Partially paid' : 'Detected',
    // B-14: a confirmed part payment's next step is sending the
    // rest, not "Confirming" — the axes are amount, then proof.
    status === 'partial' ? 'Send rest' : balanceDetected ? 'Verify on-chain' : 'Confirming',
    // Iter38: the stepper is the one status surface (header pill
    // removed), so the last step names overpayment itself.
    status === 'overpaid'
      ? 'Overpaid'
      : balanceDetected && status === 'settling'
        ? 'Merchant verifies'
        : paidLateObserved
          ? 'Paid (seen after expiry)'
          : paidLate
            ? 'Paid (after expiry)'
            : 'Paid',
  ];
}

function stepperIndex(status: PaymentStatus, expiredPartial: boolean): number {
  switch (status) {
    case 'pending': return 0;
    case 'partial': return 1;
    case 'settling': return 2;
    case 'completed':
    case 'overpaid': return 3;
    // B-13: expiry stops where the payment stopped — an
    // expired part-payment keeps Waiting reached and marks
    // Partially paid, instead of resetting to Waiting as if
    // nothing had arrived.
    case 'expired': return expiredPartial ? 1 : 0;
  }
}

/**
 * Confirmation axis as a stepper, driven by the same authoritative
 * status as the badge, card and invoice.
 */
export function PaymentStepper({
  status,
  receivedPartial = false,
  tone = 'light',
  failedAttempt = false,
  paidLate = false,
  paidLateObserved = false,
  balanceDetected = false,
}: {
  status: PaymentStatus;
  failedAttempt?: boolean;
  paidLate?: boolean;
  paidLateObserved?: boolean;
  balanceDetected?: boolean;
  /** B-13: some payment arrived (expired part-payment). */
  receivedPartial?: boolean;
  /** Iter21: 'dark' when the stepper sits on the ink hero. */
  tone?: 'light' | 'dark';
}) {
  void tone;
  const expiredPartial = status === 'expired' && receivedPartial;
  const steps = stepperSteps(status, expiredPartial, failedAttempt, paidLate, paidLateObserved, balanceDetected);
  const current = stepperIndex(status, expiredPartial);
  const expired = status === 'expired';
  // B-14: one sr-only progress sentence; the visual list is
  // aria-hidden so a screen reader does not hear the summary,
  // four labels and the pill as three status announcements.
  return (
    <>
    <p className="sr-only" aria-live="polite">
      {expired
        ? expiredPartial
          ? 'Payment expired after a part payment'
          : 'Payment expired before completion'
        : `Payment progress: step ${current + 1} of 4, ${steps[current]}`}
    </p>
    {/* Spec D3: no visual stepper; pill + status sentence carry state. */}
    </>
  );
}

/** Iter64: a far expiry showed a bare clock time ("29 d 23 h
 * (at 12:03)") with no date — ambiguous. Date included when
 * the expiry is not today, same rule as formatExpiredAt. */
export function expiryAtText(expiresAtMs: number): string {
  const when = new Date(expiresAtMs);
  const today = new Date();
  const sameDay =
    when.getFullYear() === today.getFullYear() &&
    when.getMonth() === today.getMonth() &&
    when.getDate() === today.getDate();
  const clock = formatExpiryClockTime(expiresAtMs);
  return sameDay
    ? `at ${clock}`
    : `on ${when.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })} at ${clock}`;
}

/** Iter35 declutter: expiry lives in the pay card, beside the QR
 * the payer acts on — not buried in the summary below the fold. */
export function ExpiryLine({
  expiresInMs,
  expiresAtMs,
  compact = false,
}: {
  expiresInMs: number | null;
  expiresAtMs: number | null;
  compact?: boolean;
}) {
  if (expiresInMs === null || expiresInMs <= 0 || expiresAtMs === null) return null;
  const urgent = expiresInMs <= 59_000;
  return (
    <p aria-label={urgent ? `Link expires in ${formatPaymentCountdown(expiresInMs)} — less than a minute left` : undefined} className={`flex items-center gap-1.5 ${compact ? 'shrink-0 whitespace-nowrap ' : ''}text-[12.5px] [font-variant-numeric:tabular-nums] ${urgent ? 'font-semibold text-error-text' : 'text-muted-foreground'}`}>
      <svg aria-hidden="true" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" className="shrink-0">
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7v5l3 2" />
      </svg>
      {/* Simplify port: "Expires in" centred under the pill;
          the absolute time stays for screen readers / print. */}
      <span>Expires in {formatPaymentCountdown(expiresInMs)}{compact ? <span className="sr-only"> ({expiryAtText(expiresAtMs)})</span> : <> ({expiryAtText(expiresAtMs)})</>}</span>
      <span aria-live="polite" className="sr-only">
        {expiresInMs <= 10_000 ? 'Less than 10 seconds left to pay.' : urgent ? 'Less than a minute left to pay.' : ''}
      </span>
    </p>
  );
}

/** Iter38: when the link expired, in words — the expired page
 * named no time, so a payer could not tell a just-expired link
 * from an old one. Date included only when it is not today. */
export function formatExpiredAt(expiresAtMs: number | null): string | null {
  if (expiresAtMs === null || !Number.isFinite(expiresAtMs)) return null;
  const when = new Date(expiresAtMs);
  if (Number.isNaN(when.getTime())) return null;
  const today = new Date();
  const sameDay =
    when.getFullYear() === today.getFullYear() &&
    when.getMonth() === today.getMonth() &&
    when.getDate() === today.getDate();
  const clock = formatExpiryClockTime(expiresAtMs);
  return sameDay
    ? `Expired at ${clock}.`
    : `Expired on ${when.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })} at ${clock}.`;
}

/** Iter23: first-check card — a spinner and an empty dashed
 * plate where the code will land, instead of a blank white void.
 * No fake QR: the plate is empty and aria-hidden; the status text
 * carries the meaning. Reduced motion: spinner holds still. */
export function PaymentCheckingCard() {
  return (
    <section
      aria-label="Checking payment status"
      className="pay-checking flex min-h-[320px] flex-col items-center justify-center space-y-2.5 p-5 text-center print:hidden"
    >
      <span
        aria-hidden="true"
        className="size-9 rounded-full border-4 border-ink/10 border-t-ink motion-safe:animate-spin"
      />
      <p role="status" className="text-base font-semibold text-ink">
        Checking payment status…
      </p>
      <p className="max-w-[320px] text-sm leading-5 text-muted-foreground">
        The payment code appears once the first check finishes.
        If you already paid, don&apos;t pay again.
      </p>
      <p className="rounded-full border border-ink/25 bg-paper px-3 py-1 text-[13px] font-semibold text-ink">
        Do not pay yet
      </p>
      <span
        aria-hidden="true"
        className="flex size-[72px] items-center justify-center rounded-[20px] border-2 border-dashed border-ink/15 bg-ink/[0.03]"
      >
        <span className="size-2.5 rounded-full bg-ink/40 motion-safe:animate-pulse" />
      </span>
    </section>
  );
}

/** Iter24: "TON on TON" / "TON \u00b7 TON" read as a stutter when
 * the native symbol is the chain name. One label helper so the
 * chip, QR subline and sr-only line agree. */
export function tokenOnChainLabel(symbol: string, chainName: string): string {
  return symbol.trim().toLowerCase() === chainName.trim().toLowerCase()
    ? symbol
    : `${symbol} on ${chainName}`;
}

/** Token + chain identity as one chip with real logos. */
export function ChainTokenChip({
  chain,
  symbol,
  chainName,
  isToken = false,
  verifiedToken = true,
}: {
  chain: ChainId;
  symbol: string;
  chainName: string;
  isToken?: boolean;
  /** False for a token contract Bawa does not know: no symbol logo. */
  verifiedToken?: boolean;
}) {
  void chain; void isToken; void verifiedToken;
  return (
    <span className="inline-flex min-w-0 max-w-full items-center text-[13px] leading-[18px] text-muted-foreground">
      <span className="min-w-0 break-words [overflow-wrap:anywhere]">
        {symbol.trim().toLowerCase() === chainName.trim().toLowerCase()
          ? symbol
          : `${symbol} \u00b7 ${chainName}`}
      </span>
    </span>
  );
}

/** Copy glyph shared by the amount icon, address pill and
 * invoice address row (design: one quiet copy affordance). */
export function CopyGlyph({ size = 19 }: { size?: number }) {
  return (
    <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9">
      <rect x="9" y="9" width="11" height="11" rx="2" />
      <path d="M5 15V6a2 2 0 0 1 2-2h9" />
    </svg>
  );
}

/** Simplify port: quiet copy icon beside the amount hero —
 * copies exactly the hero number (the exact remainder in
 * partial, where copying TOTAL underpays). 44px hit area;
 * "Copied" pill feedback; no labelled copy row below. */
export function AmountCopyChip({ value, label }: { value: string; label: string }) {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle');
  useEffect(() => { setState('idle'); }, [value]);
  useEffect(() => {
    if (state === 'idle') return;
    const id = window.setTimeout(() => setState('idle'), 4000);
    return () => window.clearTimeout(id);
  }, [state]);
  return (
    <button
      type="button"
      aria-label={state === 'copied' ? 'Copied' : state === 'failed' ? 'Copy failed' : label}
      onClick={() => {
        void copyTextToClipboard(value).then((ok) => setState(ok ? 'copied' : 'failed'));
      }}
      className="pay-amount-chip relative inline-flex size-11 shrink-0 items-center justify-center rounded-full align-middle text-ink hover:bg-ink/[0.05] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
    >
      <span aria-hidden="true" className="grid place-items-center">
        {state === 'copied' ? <span className="text-lg leading-none">{'\u2713'}</span> : state === 'failed' ? <span className="text-lg leading-none">{'\u2715'}</span> : <CopyGlyph size={20} />}
      </span>
      {state !== 'idle' && (
        <span aria-hidden="true" className="absolute right-0 top-[calc(100%+3px)] z-10 whitespace-nowrap rounded-full bg-ink px-[9px] py-[3px] text-[12.5px] font-semibold text-paper">
          {state === 'copied' ? 'Copied' : 'Copy failed'}
        </span>
      )}
      <span aria-live="polite" className="sr-only">
        {state === 'copied' ? 'Copied' : state === 'failed' ? 'Copy failed' : ''}
      </span>
    </button>
  );
}

/** Simplify port: the address pill is the sole copy-address
 * control — short form visible, full address copied exactly,
 * full value in the accessibility tree and in print. */
export function AddressCopyPill({ address, shortAddress }: { address: string; shortAddress: string }) {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle');
  useEffect(() => { setState('idle'); }, [address]);
  useEffect(() => {
    if (state === 'idle') return;
    const id = window.setTimeout(() => setState('idle'), 4000);
    return () => window.clearTimeout(id);
  }, [state]);
  return (
    <div className="flex justify-center">
      <button
        type="button"
        aria-label={state === 'copied' ? 'Copied' : state === 'failed' ? 'Copy failed' : `Copy address ${shortAddress}`}
        onClick={() => {
          void copyTextToClipboard(address).then((ok) => setState(ok ? 'copied' : 'failed'));
        }}
        className="pay-address-pill relative flex min-h-11 max-w-full items-center justify-center gap-0.5 rounded-full border border-ink/[0.13] bg-ink/[0.04] px-5 text-center hover:bg-ink/[0.07] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
      >
        <code dir="ltr" aria-hidden="true" className="min-w-0 flex-[0_1_auto] truncate text-center font-mono text-sm text-ink">
          {shortAddress}
        </code>
        <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center text-muted-foreground">
          {state === 'copied' ? <span className="text-base leading-none text-ink">{'\u2713'}</span> : state === 'failed' ? <span className="text-base leading-none">{'\u2715'}</span> : <CopyGlyph size={19} />}
        </span>
        {state !== 'idle' && (
          <span aria-hidden="true" className="absolute right-3.5 top-1/2 -translate-y-1/2 whitespace-nowrap rounded-full bg-ink px-[9px] py-[3px] text-[12.5px] font-semibold text-paper">
            {state === 'copied' ? 'Copied' : 'Copy failed'}
          </span>
        )}
        <span aria-live="polite" className="sr-only">
          {state === 'copied' ? 'Copied' : state === 'failed' ? 'Copy failed' : ''}
        </span>
      </button>
      <span className="sr-only bawa-print-full">Full address {address}</span>
    </div>
  );
}

/** Iter11 P0/P1-3/P1-4: one hero slot. The figure never wraps
 * mid-number: its size steps down with its length (and the
 * viewport) so label line + figure + copy chip always fit one
 * line each, light and dark, single and multi. Reserve covers
 * card/main padding plus the chip or status disc. */
export function payHeroFontSize(text: string, capPx = 44, reservePx = 116) {
  const len = Math.max(text.length, 1);
  return {
    fontSize: `clamp(10px, calc((100vw - ${reservePx}px) / ${(len * 0.56).toFixed(2)}), ${capPx}px)`,
  };
}

/** Iter11 P0: the CTA amount stays on one line with its label;
 * the whole label steps down for huge/tiny amounts instead of
 * wrapping the figure. */
export function payCtaFontSize(text: string) {
  const len = Math.max(text.length, 1);
  return {
    fontSize: `clamp(11px, calc((100vw - 110px) / ${(len * 0.56).toFixed(2)}), 16px)`,
  };
}

/** Iter11 P1-8: clear neutral confirming mark (the half-disc
 * glyph rendered as a clipped fragment). Never green: detected
 * is not paid. */
export function DetectedMark() {
  return (
    <span aria-hidden="true" className="flex size-8 shrink-0 items-center justify-center rounded-full bg-ink/[0.07] text-ink">
      <svg width="18" height="18" viewBox="0 0 18 18" fill="none">
        <circle cx="9" cy="9" r="7" stroke="currentColor" strokeWidth="2" />
        <path d="M9 2a7 7 0 0 1 0 14z" fill="currentColor" />
      </svg>
    </span>
  );
}

/** Merchant name with initial avatar, or the plain Bawa mark. */
export function MerchantHeader({
  merchantName,
  status,
  failedAttempt = false,
  paidLate = false,
  paidLateObserved = false,
  tone = 'light',
  compact = false,
}: {
  merchantName?: string;
  status?: PaymentStatus;
  failedAttempt?: boolean;
  paidLate?: boolean;
  paidLateObserved?: boolean;
  /** Iter21: 'dark' when the header sits on the ink hero. */
  tone?: 'light' | 'dark';
  /** Iter2 payer page: name + not-verified stacked beside the
   * avatar, one row shorter; wizard preview keeps its layout. */
  compact?: boolean;
}) {
  const dark = tone === 'dark';
  if (merchantName === undefined || merchantName.trim() === '') {
    return (
      <div className="min-w-0">
        {/* B-29: unnamed is a payment request, not "Bawa" the
            merchant — Bawa never holds the funds. Iter38: no
            status pill here or beside a named merchant — the
            stepper below is the one status surface, and the pill
            only repeated its current step while squeezing long
            merchant names into a narrow column. */}
        <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-2">
          <p className={`text-sm font-semibold ${dark ? 'text-white' : 'text-ink'}`}>Payment request</p>
          {status !== undefined && (
            <PaymentStatusPill status={status} failedAttempt={failedAttempt} paidLate={paidLate} paidLateObserved={paidLateObserved} tone={tone} />
          )}
        </div>
      </div>
    );
  }
  // A merchant name is link-supplied text and authenticates
  // nothing. B-04: say so beside the header for every named
  // merchant, not only when it borrows the Bawa name and not only
  // in the footer trust line ~1500px down.
  const borrowsBawaName = /bawa/i.test(merchantName);
  if (compact) {
    return (
      <div className="flex min-w-0 items-start gap-3">
        <MerchantAvatar merchantName={merchantName} size={36} />
        <div className="min-w-0 flex-1">
          {/* Pill shares the name row only, so the not-verified
              note below spans the full column and never wraps
              around a long status pill at 390/412. */}
          {/* Iter4: reserve the status-pill row height so the
              header does not jump 8px when the pill leaves
              (waiting -> paid/detected/overpaid). */}
          <div className="pay-merchant-name-row flex min-h-7 min-w-0 items-start gap-2">
            <p className={`min-w-0 flex-1 ${merchantName.split(/\s+/).some((word) => word.length > 38) ? 'text-xs' : merchantName.split(/\s+/).some((word) => word.length > 24) ? 'text-sm' : 'text-base'} font-semibold leading-5 ${dark ? 'text-white' : 'text-ink'}`}>
              <bdi className={`min-w-0 break-words [text-wrap:balance] ${merchantName.split(/\s+/).some((word) => word.length > 24) ? '[overflow-wrap:anywhere]' : '[overflow-wrap:normal]'}`}>{merchantName}</bdi>
            </p>
            {status !== undefined && (
              <PaymentStatusPill status={status} failedAttempt={failedAttempt} paidLate={paidLate} paidLateObserved={paidLateObserved} tone={tone} />
            )}
          </div>
          <p className={`mt-0.5 text-[13px] leading-[18px] ${dark ? 'text-white/70' : 'text-muted-foreground'}`}>
            {borrowsBawaName
              ? 'This name comes from the payment link. Bawa does not verify merchants.'
              : 'Name from the link — not verified.'}
          </p>
        </div>
      </div>
    );
  }
  return (
    <div className="min-w-0">
      {/* B-24: a long merchant name plus a long pill wraps the
          pill below instead of squeezing the name into a narrow
          mid-word column at 320px. Iter21: name + not-verified
          note stack beside the avatar, one row shorter in the
          hero so Open in wallet stays in the first viewport. */}
      {/* Iter35 P1-2: the long Detected pill crushed the merchant
          name + disclaimer into a narrow column. The disclaimer is
          its own full-width row (same height in every state) and
          the pill wraps below rather than squeezing the name. */}
      <div className="pay-merchant-row flex min-w-0 flex-wrap items-center gap-x-2 gap-y-2">
        <MerchantAvatar merchantName={merchantName} size={32} />
        <div className="min-w-0 flex-1 basis-[120px]">
          {/* Iter63: a long single-word merchant name orphaned
              its last letter ("compan/y"); shrink that form. */}
          <p className={`${merchantName.split(/\s+/).some((word) => word.length > 38) ? 'text-xs' : merchantName.split(/\s+/).some((word) => word.length > 24) ? 'text-sm' : 'text-base'} font-semibold leading-5 ${dark ? 'text-white' : 'text-ink'}`}>
            {/* B-33: link-supplied text is bidi-isolated. */}
            <bdi className={`min-w-0 break-words [text-wrap:balance] ${merchantName.split(/\s+/).some((word) => word.length > 24) ? '[overflow-wrap:anywhere]' : '[overflow-wrap:normal]'}`}>{merchantName}</bdi>
          </p>
        </div>
        {status !== undefined && (
          <PaymentStatusPill status={status} failedAttempt={failedAttempt} paidLate={paidLate} paidLateObserved={paidLateObserved} tone={tone} />
        )}
        <p className={`w-full pl-[40px] text-sm leading-5 lg:text-xs lg:leading-4 ${dark ? 'text-white/70' : 'text-muted-foreground'}`}>
          {borrowsBawaName
            ? 'This name comes from the payment link. Bawa does not verify merchants.'
            : 'Name from the link — not verified.'}
        </p>
      </div>
    </div>
  );
}

function InvoiceRow({ term, long = false, children }: { term: string; long?: boolean; children: ReactNode }) {
  // Iter49: a long value right-aligned wrapped ragged while a
  // longer one dropped below left-aligned — two alignments for
  // the same kind of row. Long values stack left, balanced.
  if (long) {
    return (
      <div className="pay-inv-row">
        <dt className="text-muted-foreground">{term}</dt>
        <dd className="min-w-0 break-words text-left text-ink [overflow-wrap:anywhere] [text-wrap:balance]">{children}</dd>
      </div>
    );
  }
  return (
    <div className="pay-inv-row flex flex-wrap items-baseline justify-between gap-x-4 gap-y-0.5">
      <dt className="shrink-0 whitespace-nowrap text-muted-foreground">{term}</dt>
      <dd className="ml-auto min-w-0 break-words text-right text-ink [overflow-wrap:anywhere]">{children}</dd>
    </div>
  );
}

function PrintRow({ term, children }: { term: string; children: ReactNode }) {
  return (
    <div className="flex break-inside-avoid items-baseline justify-between gap-8 border-b border-ink/15 py-[5px]">
      <dt className="shrink-0 text-[12px] font-semibold tracking-[0.04em] text-muted-foreground">{term}</dt>
      <dd className="min-w-0 text-right text-sm break-words text-ink [font-variant-numeric:tabular-nums] [overflow-wrap:anywhere]">
        {children}
      </dd>
    </div>
  );
}

/** Iter25: print status stamp — shape + word in a bordered pill,
 * so a black-and-white printout still names the state plainly. */
function printStatusShape(statusText: string): string {
  if (/^Paid/.test(statusText) || /Overpaid/.test(statusText)) return '\u2713';
  if (/Expired/.test(statusText)) return '\u2715';
  if (/Partially/.test(statusText)) return '\u25d0';
  if (/Detected/.test(statusText)) return '\u25d1';
  return '\u25cf';
}

/**
 * The print-only A4 invoice document. Hidden on screen; the print
 * stylesheet hides the app and shows only this. QR appears only
 * while the invoice is payable (waiting / partially paid) so a
 * printed paid or expired invoice never invites another payment.
 */
export function PrintInvoiceDocument({ invoice }: { invoice: PaymentInvoice }) {
  const payable =
    invoice.status === 'pending' ||
    invoice.status === 'partial' ||
    invoice.statusText === 'Waiting' ||
    invoice.statusText === 'Partially paid';
  // Fix loop 2 (2026-12-14): an all-payable payment link exceeds QR
  // capacity and QRCodeSVG threw uncaught from this print document
  // (portalled, always mounted), crashing creation and the payer
  // page. A too-long link falls back to the pay-to address QR; the
  // full link still prints above. SafeQrCode never throws.
  const linkFitsQr =
    invoice.paymentLink !== null && fitsQrPayload(invoice.paymentLink);
  // Iter5: prefer the exact payment URI (remaining amount + network)
  // over the page link, and over the bare-address fallback which
  // carries neither amount nor chain (wrong-network risk in print).
  const paymentUriValue = invoice.paymentUri ?? null;
  const uriFitsQr =
    paymentUriValue !== null && fitsQrPayload(paymentUriValue);
  // Iter18: the print QR obeys the same gate as the screen. Before
  // the first check settles the paymentUri is withheld (B-01), but
  // the link/address fallback still printed a scannable code with a
  // send-exactly caption — a second payment invited on paper. An
  // unavailable converted amount likewise printed "send exactly
  // Amount unavailable…". Both now print no code and the shared
  // instruction sends the reader back to the payment page. With no
  // token chosen yet the link code stays: it opens the chooser.
  const instruction = paymentInvoiceInstruction(invoice);
  const sendExactly = instruction.startsWith('Send exactly');
  const chooseOnPage = payable && invoice.address === null &&
    invoice.statusAsOfText !== 'not checked yet' &&
    /^\d/.test(invoice.amountRemainingText ?? invoice.amountDueText);
  const qrValue = sendExactly || chooseOnPage
    ? uriFitsQr
      ? paymentUriValue
      : linkFitsQr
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
      {/* Iter25 print polish: coral rule, INVOICE kicker, status
          stamp and an amount box — the sheet reads as a document,
          not a webpage screenshot, in colour or black-and-white. */}
      <div aria-hidden="true" className="h-[6px] bg-ink" />
      <div className="flex items-start justify-between gap-8 border-b-2 border-ink pb-3 pt-3">
        <div className="min-w-0">
          <p className="text-[11px] font-bold uppercase tracking-[0.22em] text-muted-foreground">
            Invoice
          </p>
          <p className="mt-1 break-words text-[24px] font-bold leading-tight text-ink [overflow-wrap:anywhere]">
            {invoice.merchantName !== null ? (
              <bdi>{invoice.merchantName}</bdi>
            ) : (
              'Payment request'
            )}
          </p>
          <p className="mt-1 break-all font-mono text-[13px] text-muted-foreground">
            Number {invoice.number}
          </p>
          {invoice.devnet && (
            <p className="mt-1 text-sm font-bold text-ink">
              DEVNET — test payment request. Not real funds.
            </p>
          )}
        </div>
        <div className="min-w-0 shrink-0 text-right">
          <p className="inline-flex items-center gap-1.5 rounded-full border-2 border-ink px-3 py-1 text-sm font-bold text-ink">
            <span aria-hidden="true">{printStatusShape(invoice.statusText)}</span>
            Status {invoice.statusText}
          </p>
          <dl className="mt-2 text-sm">
            {invoice.createdText !== null && (
              <div>
                <dt className="inline text-muted-foreground">Date </dt>
                <dd className="inline text-ink">{invoice.createdText}</dd>
              </div>
            )}
            {invoice.expiresText && (
              <div>
                <dt className="inline text-muted-foreground">Expires </dt>
                <dd className="inline text-ink">{invoice.expiresText}</dd>
              </div>
            )}
          </dl>
        </div>
      </div>

      <div className="mt-3 flex break-inside-avoid flex-wrap items-baseline justify-between gap-x-8 gap-y-1 rounded-[14px] border border-ink/25 px-4 py-2">
        <p className="text-[11px] font-bold uppercase tracking-[0.18em] text-muted-foreground">
          {invoice.amountRemainingText !== null
            ? 'Still to send'
            : sendExactly
              ? 'Send exactly'
              : 'Total'}
        </p>
        <p className="text-[24px] font-bold leading-tight text-ink [font-variant-numeric:tabular-nums]">
          {invoice.amountRemainingText ?? invoice.amountDueText}
          {invoice.amountRemainingText === null && invoice.fiatText !== null && (
            <span className="text-base font-normal text-muted-foreground"> ({invoice.fiatText})</span>
          )}
        </p>
      </div>

      <dl className="mt-1">
        {invoice.devnet && (
          <PrintRow term="Network type">
            <span className="font-bold">
              DEVNET — test payment request. Not real funds.
            </span>
          </PrintRow>
        )}
        <PrintRow term="Item"><bdi>{invoice.label}</bdi></PrintRow>
        {invoice.reference !== null && (
          <PrintRow term="Reference"><bdi>{invoice.reference}</bdi></PrintRow>
        )}
        <PrintRow term="Total">
          <span className="text-base font-bold">{invoice.amountDueText}</span>
          {invoice.fiatText !== null && (
            <span className="text-muted-foreground"> ({invoice.fiatText})</span>
          )}
        </PrintRow>
        {invoice.amountPaidText !== null && (
          <PrintRow term={invoice.balanceDetected ? 'Detected' : 'Paid'}>{invoice.amountPaidText}</PrintRow>
        )}
        {invoice.amountRemainingText !== null && (
          <PrintRow term="Remaining">{invoice.amountRemainingText}</PrintRow>
        )}
        {invoice.toleranceNote && (
          <PrintRow term="Tolerance">{invoice.toleranceNote}</PrintRow>
        )}
        {invoice.statusAsOfText && (
          <PrintRow term="Status as of">{invoice.statusAsOfText}</PrintRow>
        )}
        {invoice.failedPaymentText && (
          <PrintRow term="Failed">{invoice.failedPaymentText}</PrintRow>
        )}
        {invoice.unverifiedTokenContract && (
          <PrintRow term="Token contract">
            {invoice.unverifiedTokenContract} (not in Bawa&apos;s verified
            list — check it before paying)
          </PrintRow>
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
          <div className="break-inside-avoid border-b border-ink/15 py-[5px]">
            <dt className="text-[12px] font-semibold tracking-[0.04em] text-muted-foreground">
              Payment page
            </dt>
            <dd className="mt-1 text-sm text-ink">
            {invoice.paymentLink.length <= 300 ? (
              <>
                {/* Iter25: the link is a full-width left-aligned
                    block — in the right column it wrapped ragged
                    and could not be typed or checked. */}
                <span className="block break-all rounded-[10px] border border-ink/20 px-3 py-2 text-left font-mono text-[11px] leading-5">
                  {invoice.paymentLink}
                </span>
                <span className="mt-1 block text-muted-foreground">
                  Anyone with the link can view status and pay.
                </span>
              </>
            ) : (
              // Iter17: an all-payable link is thousands of
              // characters; printing it filled the invoice with
              // wrapped URL text nobody can type. The QR (or the
              // pay-to address above) carries the payment; the full
              // link stays copyable on screen. Iter18: only name
              // the QR when one is actually printed — a paid or
              // expired sheet has no code to scan.
              <span>
                {qrValue !== null
                  ? 'Link too long to print — scan the QR code or copy the link from the payment page.'
                  : 'Link too long to print — copy the link from the payment page.'}
              </span>
            )}
            </dd>
          </div>
        )}
      </dl>

      {/* Iter18: print carries the same instruction as copy. A
          payable sheet's caption already says send exactly; every
          other state (paid, expired, detected, unchecked, amount
          unavailable, nothing chosen) states its instruction in
          bold instead of leaving a bare pay-to address to invite
          another payment. */}
      {!sendExactly && (
        <p className="mt-4 break-inside-avoid text-base font-bold text-ink">
          {instruction}
        </p>
      )}

      {qrValue !== null && (
        <figure className="mt-4 flex break-inside-avoid flex-col items-center gap-2">
          <span className="rounded-[16px] border border-ink/25 bg-white p-3">
          <SafeQrCode
            value={qrValue}
            size={164}
            level="Q"
            fgColor="#111111"
            bgColor="#ffffff"
            title={
              chooseOnPage
                ? `Open the payment page for invoice ${invoice.number} and choose how to pay`
                : uriFitsQr || linkFitsQr
                  ? `Pay ${invoice.amountRemainingText ?? invoice.amountDueText} for invoice ${invoice.number}`
                  : `Address only for invoice ${invoice.number} — no amount or network in this code`
            }
            fallback={null}
          />
          </span>
          <figcaption className="max-w-[130mm] text-center text-sm text-muted-foreground">
            {uriFitsQr ? (
              <>
                Scan to pay.{' '}
                {invoice.amountRemainingText !== null
                  ? 'Still to send \u2014 send exactly '
                  : 'Send exactly '}
                {invoice.amountRemainingText ?? invoice.amountDueText}
                {invoice.networkName !== null
                  ? ` on ${invoice.networkName}`
                  : ''}
                .
              </>
            ) : linkFitsQr ? (
              chooseOnPage ? (
                <>Scan to open the payment page and choose how to pay.</>
              ) : (
                <>
                  Scan to open the payment page.{' '}
                  {invoice.amountRemainingText !== null
                    ? 'Still to send \u2014 send exactly '
                    : 'Send exactly '}
                  {invoice.amountRemainingText ?? invoice.amountDueText}
                  {invoice.networkName !== null
                    ? ` on ${invoice.networkName}`
                    : ''}
                  .
                </>
              )
            ) : (
              // A17: the bare-address fallback carries neither
              // amount nor network — the caption must not imply
              // the code encodes the exact payment.
              <>
                This QR code holds the address only — no amount, no
                network.{' '}
                {invoice.networkName !== null
                  ? `Check your wallet is on ${invoice.networkName}, then `
                  : 'Check the network above, then '}
                send exactly{' '}
                {invoice.amountRemainingText ?? invoice.amountDueText}.
              </>
            )}
          </figcaption>
        </figure>
      )}

      <div className="mt-4 break-inside-avoid border-t border-ink/20 pt-3 text-sm text-muted-foreground">
        {/* B-23: the printed sheet carries the same network-only
            warning as the screen, not only in the QR caption.
            Iter18: only when the sheet actually asks for payment. */}
        {sendExactly && invoice.networkName !== null && (
          <p className="font-semibold text-ink">
            {invoice.networkName} only — other networks can lose funds.
            Network fees are paid separately.
          </p>
        )}
        <p className="mt-1">Paid directly to the merchant wallet. Bawa never holds funds.</p>
        <p className="mt-1">
          Printed {printedText}. Status is as shown above; a payment is
          final only once confirmed on-chain.
        </p>
        <p className="mt-2 font-semibold text-ink">Powered by Bawa</p>
      </div>
    </article>
  );
}

/**
 * The invoice card: number, item, reference, total/paid/
 * remaining, network, status, date, transaction. Copy gives the
 * plain-text invoice; Print prints the dedicated A4 document.
 */
export function InvoiceCard({
  invoice,
  summaryOnly = false,
  pricedTotalText = null,
}: {
  invoice: PaymentInvoice;
  /** Iter13 F6: converted multi only — the priced total the
   * payable figure was converted from, one quiet row so the
   * receipt matches what was priced. No fiat/rate figure. */
  pricedTotalText?: string | null;
  /**
   * P1: on payer pages the status already sits in the top pill and
   * stepper, Paid/Remaining in the payment summary, and the merchant
   * at the top — the invoice keeps only Invoice, Item, Reference,
   * Total and Network (plus transaction proof and technical detail).
   * The create-wizard preview keeps the full card.
   */
  summaryOnly?: boolean;
}) {
  const [downloadedName, setDownloadedName] = useState<string | null>(null);
  // B-15: on payer pages the header + summary already carry the
  // invoice rows, so the card starts collapsed to its heading;
  // the create-wizard preview keeps the full card open.
  // Iter38: once paid, the invoice is the receipt — open it so
  // date, status, paid figure and transaction proof are on the
  // surface without a tap. Payable states stay collapsed.
  // Iter40: detected (settling) and expired are not payable
  // either — there is no QR to protect, and the collapsed card
  // left the lower half of the phone empty. Open the record.
  // Simplify port: detected keeps the invoice behind its footer
  // link (sheet), like payable states — two tappables there.
  const invoiceIsRecord =
    invoice.status === 'completed' ||
    invoice.status === 'overpaid' ||
    invoice.status === 'expired';
  const [expanded, setExpanded] = useState(invoiceIsRecord);
  const [invoiceTouched, setInvoiceTouched] = useState(false);
  const invoiceSheetRef = useRef<HTMLDivElement | null>(null);
  const invoiceSheetOpen = summaryOnly && expanded && !invoiceIsRecord;
  usePaymentSheet(
    invoiceSheetOpen,
    invoiceSheetRef,
    () => {
      setInvoiceTouched(true);
      setExpanded(false);
    },
    '[data-sheet-return="invoice"]',
  );
  useEffect(() => {
    if (!invoiceTouched && invoiceIsRecord) {
      setExpanded(true);
    }
  }, [invoiceIsRecord, invoiceTouched]);
  // P0: exact figures on the invoice card — the capped human form
  // truncates paid and remaining down independently, so the three
  // displayed numbers did not add up.
  const paidHuman = invoice.amountPaidText;
  const remainingHuman = invoice.amountRemainingText;
  // Once money has arrived the total is exact too, so the three
  // figures add up; before that a converted total may stay human.
  const dueHuman =
    paidHuman !== null
      ? groupExactAmountText(invoice.amountDueText)
      : (invoice.amountDueHumanText ?? groupExactAmountText(invoice.amountDueText));
  const hasExactAmounts =
    groupExactAmountText(invoice.amountDueText) !== dueHuman ||
    (invoice.amountPaidText !== null &&
      groupExactAmountText(invoice.amountPaidText) !==
        groupExactAmountText(paidHuman ?? '')) ||
    (invoice.amountRemainingText !== null &&
      groupExactAmountText(invoice.amountRemainingText) !==
        groupExactAmountText(remainingHuman ?? ''));
  // B-22: on payer pages the address already has its own Show
  // row in the payment card, so a disclosure holding only a
  // duplicated address is permanent noise there. The wizard
  // preview has no Show row and keeps it.
  // Iter54: record states (paid/detected/expired/overpaid)
  // have no payment card and no Show row, so the B-22
  // rationale fails there — the pay-to address was nowhere
  // on the page. The record invoice offers it again, still
  // behind the disclosure; payable states stay decluttered.
  const hasTechnical =
    hasExactAmounts ||
    (!summaryOnly && invoice.address !== null) ||
    (invoiceIsRecord && invoice.address !== null);
  return (
    <section className={summaryOnly ? (expanded ? (invoiceIsRecord ? 'pay-invoice-record w-full basis-full space-y-1 border-t border-ink/[0.13] px-0.5 pb-0 pt-3.5' : 'w-full basis-full space-y-2.5') : 'flex min-w-0 items-start justify-end') : 'pay-card-soft space-y-2.5 p-4 lg:space-y-1.5 lg:p-3.5'}>
      {!summaryOnly && (
      <div className="flex min-w-0 items-center justify-between gap-3 border-b border-ink/10 pb-3">
        {invoice.merchantName !== null ? (
          <p className="flex min-w-0 flex-1 items-center gap-2.5 text-base font-semibold text-ink">
            <MerchantAvatar merchantName={invoice.merchantName} size={32} />
            <bdi className="min-w-0 break-words [overflow-wrap:anywhere]">
              {invoice.merchantName}
            </bdi>
          </p>
        ) : (
          <p className="text-base font-semibold text-ink">Payment request</p>
        )}
        {invoice.status !== undefined ? (
          <PaymentStatusPill
            status={invoice.status}
            paidLate={invoice.paidLate ?? false}
            paidLateObserved={invoice.paidLateObserved ?? false}
            balanceDetected={invoice.balanceDetected ?? false}
          />
        ) : null}
      </div>
      )}
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        {summaryOnly && !expanded ? (
          <h2 className="min-w-0">
            <button
              type="button"
              data-sheet-return="invoice"
              aria-expanded={false}
              aria-label="Show invoice details"
              onClick={() => { setInvoiceTouched(true); setExpanded(true); }}
              className="pay-disclosure inline-flex min-h-11 items-center whitespace-nowrap text-[13.5px] font-medium text-muted-foreground underline underline-offset-[3px] hover:text-ink focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
            >
              Invoice
            </button>
          </h2>
        ) : (
        <h2 className={`flex min-w-0 flex-1 flex-wrap items-center justify-between gap-x-2 gap-y-0.5 ${summaryOnly ? 'text-[13px] font-semibold text-muted-foreground' : 'text-base font-semibold text-ink'}`}>
          <span>Invoice</span>
          {/* Iter41: the number is what the payer quotes back —
              middle-ellipsis hid it and read as
              broken. Always full; long numbers just set smaller.
              Iter46: past 36 chars it wrapped inside the header
              with an orphan tail (257/33) — it takes its own
              full-width line below instead, still full. */}
          {(!summaryOnly || expanded) && invoice.number.length <= 36 && (
            <span title={invoice.number} className={`min-w-0 break-all text-right font-mono font-normal leading-5 tracking-tight text-muted-foreground ${invoice.number.length > 16 ? 'text-[11px]' : 'text-[13px]'}`}>{invoice.number}</span>
          )}
        </h2>
        )}
        {(!summaryOnly || expanded) && invoice.number.length > 36 && (
          // Iter65: a 59-char number at 11px wrapped 343/40px,
          // orphaning "RALONG". Past 48 chars it sets at 10px
          // and balances, so the tail is never a stub line.
          // Iter66: at the 62-char cap 10px still wraps two
          // balanced lines splitting a word (174/174px); past
          // 58 chars 9px keeps the whole number on one line.
          <p title={invoice.number} className={`order-3 w-full break-all font-mono font-normal leading-5 tracking-tight text-muted-foreground [text-wrap:balance] ${invoice.number.length > 58 ? 'text-[9px]' : invoice.number.length > 48 ? 'text-[10px]' : 'text-[11px]'}`}>{invoice.number}</p>
        )}
        {summaryOnly && expanded && !invoiceIsRecord && (
          <button
            type="button"
            data-sheet-return="invoice"
            aria-expanded={expanded}
            aria-label="Hide invoice details"
            onClick={() => { setInvoiceTouched(true); setExpanded(false); }}
            className="sr-only"
          >
            Hide
          </button>
        )}
      </div>
      {invoiceSheetOpen && (
        <button type="button" tabIndex={-1} aria-label="Close invoice details" onClick={() => { setInvoiceTouched(true); setExpanded(false); }} className="pay-backdrop fixed inset-0 z-40 bg-ink/50 print:hidden" />
      )}
      <div ref={invoiceSheetRef} hidden={summaryOnly && !expanded} role={invoiceSheetOpen ? 'dialog' : undefined} aria-modal={invoiceSheetOpen ? true : undefined} aria-label={invoiceSheetOpen ? 'Invoice details' : undefined} className={invoiceSheetOpen ? 'fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[86dvh] w-full max-w-[460px] overflow-y-auto rounded-t-3xl pay-sheet bg-paper px-5 pb-6 pt-5 shadow-2xl print:hidden lg:bottom-6 lg:rounded-3xl space-y-3' : 'space-y-1'}>
      {invoiceSheetOpen && (
          <div className="flex items-center gap-x-2">
            <p className="text-lg font-semibold tracking-[-0.01em] text-ink">Invoice</p>
            <p className={`min-w-0 break-all font-mono leading-5 tracking-tight text-muted-foreground ${invoice.number.length > 16 ? 'text-[11px]' : 'text-[12.5px]'}`}>{invoice.number}</p>
            <button type="button" aria-expanded={true} aria-label="Close invoice details" onClick={() => { setInvoiceTouched(true); setExpanded(false); }} className="ml-auto inline-flex size-11 shrink-0 items-center justify-center rounded-full text-lg text-ink hover:bg-ink/[0.05] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2">
              <span aria-hidden="true">{'\u2715'}</span>
            </button>
          </div>
      )}
      <div className={invoiceSheetOpen ? 'rounded-2xl border border-ink/[0.13] p-4' : ''}>
      {invoice.devnet && (
        <p className="text-sm font-bold text-ink">
          DEVNET — test payment request. Not real funds.
        </p>
      )}
      <dl className={summaryOnly ? 'text-[13.5px] leading-5' : 'space-y-1.5 text-sm leading-5'}>
        {summaryOnly && invoice.merchantName !== null && (
          <InvoiceRow term="Merchant">
            <span className="font-semibold"><bdi>{invoice.merchantName}</bdi></span>
            <span className="block text-xs font-normal text-muted-foreground">Not verified</span>
          </InvoiceRow>
        )}
        <InvoiceRow term="Item" long={invoice.label.length > 28}><bdi>{breakableContact(invoice.label)}</bdi></InvoiceRow>
        {invoice.reference !== null && (
          <InvoiceRow term="Reference" long={invoice.reference.length > 28}><bdi>{invoice.reference}</bdi></InvoiceRow>
        )}
        {invoiceSheetOpen && (
          <InvoiceRow term="Status">{invoice.statusText}</InvoiceRow>
        )}
        {(!summaryOnly || invoice.status === 'completed' || invoice.status === 'overpaid') && invoice.createdText !== null && (
          <InvoiceRow term="Date">{invoice.createdText}</InvoiceRow>
        )}
        {!summaryOnly && invoice.expiresText && (
          <InvoiceRow term="Expires">{invoice.expiresText}</InvoiceRow>
        )}
        <InvoiceRow term="Total">
          <span className="text-base font-semibold [font-variant-numeric:tabular-nums]">{dueHuman}</span>
          {invoice.fiatText !== null && (
            <span className="text-muted-foreground"> ({invoice.fiatText})</span>
          )}
        </InvoiceRow>
        {pricedTotalText !== null && (
          <InvoiceRow term="Priced total">
            <span className="text-muted-foreground">{pricedTotalText}</span>
          </InvoiceRow>
        )}
        {/* Iter43: on the payer record view a Paid row equal to
            Total repeats the same figure (header + status +
            Total already say it); overpaid differs and stays.
            Copy/download text is unchanged. */}
        {/* Iter60: an expired part-payment's invoice showed
            only Total — Paid/Remaining lived in banner prose,
            unlike overpaid's Paid row. The record carries the
            figures; copy/download text is unchanged. */}
        {(!summaryOnly || invoice.status === 'overpaid' || invoice.status === 'expired' || (invoice.status === 'completed' && paidHuman !== dueHuman)) && paidHuman !== null && (
          <InvoiceRow term={summaryOnly ? 'Received' : invoice.balanceDetected ? 'Detected' : 'Paid'}>{paidHuman}</InvoiceRow>
        )}
        {(!summaryOnly || invoice.status === 'expired') && remainingHuman !== null && (
          <InvoiceRow term="Remaining">{remainingHuman}</InvoiceRow>
        )}
        {invoice.unverifiedTokenContract && (
          // Iter50: technical identifiers stack left like long
          // Item/Reference (iter49) — right-aligned they wrapped
          // ragged (contract in three fragments, hash tail
          // right-aligned). One record layout for long values.
          <InvoiceRow term="Token contract" long>
            <span className="break-all font-mono text-xs">
              {invoice.unverifiedTokenContract}
            </span>
            {/* Iter51: the note glued onto the address tail
                ("111 (not verified…") read as part of the
                contract. Own line; copy text unchanged. */}
            <span className="block">(not verified — check before paying)</span>
          </InvoiceRow>
        )}
        {invoice.networkName !== null && (
          <InvoiceRow term="Network">{invoice.networkName}</InvoiceRow>
        )}
        {summaryOnly && invoice.address !== null && (
          <div className="pay-inv-addr-row py-[5px]">
            <dt className="text-muted-foreground">Full address</dt>
            <dd className="mt-[3px] flex min-w-0 items-center gap-2 text-left">
              <span dir="ltr" className="min-w-0 flex-1 break-all font-mono text-[11px] leading-[1.5] tracking-[-0.02em] text-ink [user-select:text]">
                {invoice.address}
              </span>
              {invoiceSheetOpen && (
                <CopyButton
                  value={invoice.address}
                  label="Copy address"
                  copyLabel="Copy"
                  copiedLabel="Copied"
                  className="pay-quiet-link min-h-11 shrink-0 px-1 text-sm font-medium print:hidden"
                />
              )}
            </dd>
          </div>
        )}
        {/* Iter44: a Status row equal to the status already on
            screen is a pure duplicate — payer completed repeats
            the stepper + banner (detected/expired invoices never
            had the row), and the wizard full card repeats its own
            status pill directly above. Overpaid on the payer
            record and a pill-less full card keep the row.
            Copy/download/print text is unchanged. */}
        {((summaryOnly && invoice.status === 'overpaid' && !invoiceSheetOpen) ||
          (!summaryOnly && invoice.status === undefined)) && (
          <InvoiceRow term="Status">{invoice.statusText}</InvoiceRow>
        )}
        {!summaryOnly && invoice.toleranceNote && (
          <InvoiceRow term="Tolerance">{invoice.toleranceNote}</InvoiceRow>
        )}
        {!summaryOnly && invoice.statusAsOfText && (
          <InvoiceRow term="Status as of">{invoice.statusAsOfText}</InvoiceRow>
        )}
        {!summaryOnly && invoice.failedPaymentText && (
          <InvoiceRow term="Failed">{invoice.failedPaymentText}</InvoiceRow>
        )}
        {/* Iter2: on the payer record the summary above already
            shows this transaction with Copy/explorer — repeating
            it in the invoice was pure duplication. Copy/download
            text is unchanged and still carries the full hash. */}
        {summaryOnly && invoiceIsRecord && invoice.txHash !== null && (
          <div className="mt-2.5 flex items-center gap-2 border-t border-ink/[0.13] pt-2.5 text-[13.5px]">
            <dt className="shrink-0 text-muted-foreground">Transaction</dt>
            <dd className="min-w-0 flex-1 truncate font-mono text-[12.5px] tracking-[-0.02em] text-ink">
              <span className="sr-only">Full transaction ID {invoice.txHash}</span>
              <span aria-hidden="true">{invoice.txHash.length > 20 ? `${invoice.txHash.slice(0, 10)}\u2026${invoice.txHash.slice(-8)}` : invoice.txHash}</span>
              <span className="sr-only bawa-print-full">{invoice.txHash}</span>
            </dd>
          </div>
        )}
        {invoice.txHash !== null &&
          !(summaryOnly && (invoice.status === 'completed' || invoice.status === 'overpaid' || invoice.status === 'settling')) && (
          <InvoiceRow term="Transaction" long>
            {invoice.explorerUrl !== null ? (
              <a
                href={invoice.explorerUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex min-h-11 items-center break-all font-mono underline"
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
      {(summaryOnly ? hasExactAmounts : hasTechnical) && (
        <details className="text-sm">
          <summary className="flex min-h-11 cursor-pointer items-center font-medium text-ink">
            {/* Iter53: the label promised exact amounts even when
                the disclosure held only the address (exact rows
                render only when they differ from the human form).
                Name only what is inside. */}
            {summaryOnly
              ? 'Exact amounts'
              : hasExactAmounts && invoice.address !== null
                ? 'Full address & exact amounts'
                : hasExactAmounts
                  ? 'Exact amounts'
                  : 'Full address'}
          </summary>
          <dl className="space-y-1 pb-1">
            {groupExactAmountText(invoice.amountDueText) !== dueHuman && (
              <InvoiceRow term="Total (exact)">
                {groupExactAmountText(invoice.amountDueText)}
              </InvoiceRow>
            )}
            {invoice.amountPaidText !== null &&
              groupExactAmountText(invoice.amountPaidText) !==
                groupExactAmountText(paidHuman ?? '') && (
              <InvoiceRow term="Paid (exact)">
                {groupExactAmountText(invoice.amountPaidText)}
              </InvoiceRow>
            )}
            {invoice.amountRemainingText !== null &&
              groupExactAmountText(invoice.amountRemainingText) !==
                groupExactAmountText(remainingHuman ?? '') && (
              <InvoiceRow term="Remaining (exact)">
                {groupExactAmountText(invoice.amountRemainingText)}
              </InvoiceRow>
            )}
            {!summaryOnly && invoice.address !== null && (
              <div>
                {/* Iter55: the opened record address (iter54)
                    was bare text — Transaction beside it has
                    Copy and the scan card has Copy address, but
                    the receipt address could only be selected
                    by hand. Same Copy pill, exact value.
                    Iter56: the pill trailing the address wrapped
                    it to two lines with the pill after the second
                    fragment. Label + pill share one line; the
                    address takes the full width below it. */}
                <dt className="flex items-center justify-between gap-3 text-muted-foreground">
                  Pay to
                  <CopyButton
                    value={invoice.address}
                    label="Copy address"
                    copyLabel="Copy"
                    copiedLabel="Copied"
                    className="pay-copy-pill min-h-11 px-3 text-sm print:hidden"
                  />
                </dt>
                <dd className="min-w-0 break-all text-left font-mono text-[13px] text-ink">
                  {invoice.address}
                </dd>
              </div>
            )}
          </dl>
        </details>
      )}
      {summaryOnly ? (
      <div className="pay-invoice-actions flex flex-wrap items-center justify-between gap-x-8 print:hidden">
        <CopyButton
          value={formatPaymentInvoiceText(invoice)}
          label="Copy invoice"
          copyLabel="Copy invoice"
          copiedLabel="Copied"
          className="pay-quiet-link min-h-11 px-0.5 text-sm font-medium"
        />
        {invoiceSheetOpen && typeof window !== 'undefined' && (
          <CopyButton
            value={window.location.href}
            label="Copy link"
            copyLabel="Copy link"
            copiedLabel="Copied"
            className="pay-quiet-link min-h-11 px-0.5 text-sm font-medium"
          />
        )}
        {invoiceIsRecord && invoice.txHash !== null && (
          <CopyButton
            value={invoice.txHash}
            label="Copy transaction ID"
            copyLabel="Copy transaction"
            copiedLabel="Copied"
            className="pay-quiet-link min-h-11 px-0.5 text-sm font-medium"
          />
        )}
      </div>
      ) : (
      <div className="pay-invoice-actions flex flex-wrap gap-2 print:hidden">
        <CopyButton
          value={formatPaymentInvoiceText(invoice)}
          label="Copy invoice"
          copyLabel="Copy invoice"
          className="min-w-[150px] flex-1"
        />
        {/* P1: Print on desktop; on mobile, where printing is rare,
            Download saves the same invoice text as a file. Both read
            the same authoritative invoice, so status stays current. */}
        <Button
          type="button"
          variant="secondary"
          className="hidden min-w-[150px] flex-1 whitespace-nowrap sm:inline-flex"
          onClick={() => window.print()}
        >
          Print invoice
        </Button>
        <Button
          type="button"
          variant="secondary"
          className="min-w-[150px] flex-1 whitespace-nowrap sm:hidden"
          onClick={() => {
            setDownloadedName(`${invoice.number}.txt`);
            // Iter25: download stays byte-identical to Copy —
            // one authoritative invoice text everywhere.
            const blob = new Blob([formatPaymentInvoiceText(invoice)], {
              type: 'text/plain;charset=utf-8',
            });
            const url = URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.download = `${invoice.number}.txt`;
            document.body.appendChild(link);
            link.click();
            link.remove();
            window.setTimeout(() => URL.revokeObjectURL(url), 1000);
          }}
        >
          Download (.txt)
        </Button>
        {/* B-17: download confirms with the filename. Round14
            F4: always-mounted sr-only mirror announces it; the
            visual text is not itself a live region. */}
        <span aria-live="polite" className="sr-only">
          {downloadedName !== null ? `Downloaded ${downloadedName}` : ''}
        </span>
        {downloadedName !== null && (
          <span className="inline-flex min-h-11 items-center text-sm text-muted-foreground">
            Downloaded {downloadedName}
          </span>
        )}
      </div>
      )}
      </div>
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

/** Share the payment link where the platform offers a share sheet. */
export function SharePaymentButton({ title, compact = false }: { title: string; compact?: boolean }) {
  const [shareState, setShareState] = useState<'idle' | 'shared' | 'failed'>('idle');
  // B-17: "Shared" resets after a few seconds instead of
  // sticking for the life of the page. Iter14: a share that
  // fails for a real reason (not the payer dismissing the
  // sheet) says so instead of silently doing nothing.
  useEffect(() => {
    if (shareState === 'idle') return;
    const id = window.setTimeout(() => setShareState('idle'), 4000);
    return () => window.clearTimeout(id);
  }, [shareState]);
  if (compact || typeof navigator === 'undefined' || typeof navigator.share !== 'function') {
    // Iter26: no share sheet (most desktops, in-app webviews)
    // used to mean no way to pass the link on at all. The
    // fallback is the same row copying the exact page link;
    // CopyButton names the result and offers the link
    // manually if the clipboard itself is blocked.
    if (typeof window === 'undefined') return null;
    return (
      <CopyButton
        value={window.location.href}
        label={compact ? 'Copy link' : 'Copy payment link'}
        copyLabel="Copy link"
        copiedLabel={'\u2713 Copied'}
        className={compact ? 'min-h-11 min-w-0 flex-1 whitespace-nowrap px-1 text-[13px] font-medium' : 'pay-quiet-button mx-auto flex min-h-11 w-fit max-w-full px-3 text-[13px] font-normal underline underline-offset-4'}
      />
    );
  }
  return (
    // B-10: its own row under the copy pair — inside that flex
    // row it squeezed Copy amount/Copy address on the real
    // phones where share exists (never in headless shots).
    // Iter58: the row hugs its label, centred — full width, the
    // copied feedback filled a grey bar across the card and
    // read as a disabled button.
    <Button
      type="button"
      variant="secondary"
      className={compact ? 'min-h-11 min-w-0 flex-1 whitespace-nowrap px-1 text-[13px] font-medium' : 'pay-quiet-button mx-auto flex min-h-11 w-fit max-w-full whitespace-normal px-3 text-[13px] font-normal underline underline-offset-4'}
      onClick={() => {
        void navigator
          .share({ title, url: window.location.href })
          .then(() => setShareState('shared'))
          .catch((cause: unknown) => {
            // Dismissing the share sheet is not a failure.
            // Name check, not instanceof: the rejection can
            // come from another realm (in-app webviews).
            if (
              typeof cause === 'object' && cause !== null &&
              (cause as { name?: unknown }).name === 'AbortError'
            ) return;
            setShareState('failed');
          });
      }}
    >
      {shareState === 'shared'
        ? '\u2713 Shared'
        : shareState === 'failed'
          ? 'Share failed — copy the link from the address bar'
          : compact ? 'Copy link' : 'Share payment link'}
    </Button>
  );
}

/**
 * Iter51: a long support email/URL broke mid-word
 * ("merchan / tdomain") — break opportunities after @, dots
 * and slashes so it wraps at its own separators first.
 * overflow-wrap:anywhere still covers a single over-long segment.
 */
export function breakableContact(value: string) {
  // Iter65: a WhatsApp/query support URL broke "...%20O / RD-42"
  // (94/311/38px) — no break points at hyphens, underscores,
  // plus signs or %20 escapes. Offer those too.
  // Iter66: colon-port/tilde/comma support and %2F-escaped
  // paths still had no break points at those separators;
  // offer every separator and any %XX escape. Also used for
  // the label heading, where a URL broke "ite/ms".
  const parts = value.split(/(?<=[@./?&=#\-_+:~,;])|(?<=%[0-9A-Fa-f]{2})/);
  return parts.map((part, index) => (
    <span key={index}>
      {part}
      {index < parts.length - 1 ? <wbr /> : null}
    </span>
  ));
}

/** Support contact line for the states where payers need help. */
export function SupportLine({
  supportContact,
  prominent = false,
}: {
  supportContact?: string;
  /** B-30: expired/overpaid — contacting the merchant is the
   * primary next step, not a small inline link. */
  prominent?: boolean;
}) {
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
  // Iter62: size by length on every support surface. Iter60/61
  // set every prominent contact at 12px, so a short contact was
  // tiny text lost in a full-width black bar (117px of text in a
  // 346px button) — the primary next step read as fine print.
  // Short contacts keep the base size, mid-length 14px, only
  // genuinely long contacts drop to 12px.
  // The button system sets its own text size; the important
  // modifier is what makes the length sizing actually win on
  // the prominent form (measured 14px for a short contact
  // without it).
  const sizeClass =
    value.length > 38
      ? 'text-xs! leading-4!'
      : value.length > 32
        ? 'text-sm! leading-5!'
        : 'text-base! leading-6!';
  if (prominent && href !== null) {
    return (
      <div className="space-y-2">
        <p className="text-base leading-6 text-ink">
          Need help? Contact the merchant:
        </p>
        {/* Iter54: a long support URL wraps to three lines;
            the default fixed-height size clipped the first
            and last lines half-height. size="wrap" is the
            button system's multi-line form (grows, min 44). */}
        <Button type="button" variant="primary" size="wrap" asChild className="w-full">
          {/* Iter60: a long support email was a 66px centred
              two-line block; left-aligned at 12px it reads as
              an address and fits one line at 412. Iter61: a
              long support URL was the same block at 14px over
              three lines (86px); at 12px it balances over two.
              Iter62: only the long email keeps that left-aligned
              address form; short/mid contacts centre like the
              button they are, at readable size. */}
          {/* Iter63: this long-email branch lacked the important
              modifiers, so the button system overrode it to 14px
              centred — a 39-char email wrapped two lines in a
              66px bar while the 45-char one sat left on one line. */}
          <a
            href={href}
            className={
              href.startsWith('mailto:') && value.length > 38
                ? 'justify-start! px-2! text-left! text-xs! leading-4! [overflow-wrap:anywhere] [text-wrap:balance]'
                : // Iter63: button padding narrows the line, so
                  // 37-38 chars at 14px wrapped two lines in a
                  // 66px bar; prominent drops to 12px past 36.
                  `${value.length > 36 ? 'text-xs! leading-4!' : sizeClass} [overflow-wrap:anywhere] [text-wrap:balance]`
            }
          >
            <bdi>{breakableContact(value)}</bdi>
            <span className="sr-only">
              {href.startsWith('mailto:')
                ? ' (opens your email app)'
                : ' (leaves this payment page)'}
            </span>
          </a>
        </Button>
      </div>
    );
  }
  // Iter50: text-link is deep coral — the sole red link on the
  // payer surface, reading as an error beside ink Copy/Clear/
  // explorer links. Inline support is ink + underline.
  // Iter56: the full-size ink label plus the link on its own
  // line read as a primary block, bare on grey in
  // waiting/failed. Secondary help gets a small muted label;
  // same words, same href, same order.
  // Iter61: inline long contacts wrapped at 16px — a long
  // email over two lines with an orphan domain tail, a long
  // URL over three. Size by length like the invoice number:
  // long contacts 12px (email one line, URL two balanced
  // lines); short contacts keep the base size. Tap height
  // stays 44px. Iter62: mid-length contacts (33–38) were
  // dropped straight to 12px though 14px fits one line; plain
  // text (invalid-link page) now sizes down too instead of a
  // bold 16px block competing with the error message.
  return (
    <p className="text-base leading-6 text-ink">
      <span className="block text-sm leading-5 text-muted-foreground">
        Need help? Contact the merchant:
      </span>
      {href === null ? (
        <bdi
          className={`block font-semibold [overflow-wrap:anywhere] [text-wrap:balance] ${
            value.length > 32 ? 'text-sm leading-5' : ''
          }`}
        >
          {breakableContact(value)}
        </bdi>
      ) : (
        <a
          href={href}
          className={`inline-flex min-h-11 items-center font-semibold [overflow-wrap:anywhere] text-ink underline [text-wrap:balance] ${sizeClass}`}
        >
          <bdi>{breakableContact(value)}</bdi>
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
 * Return-to-merchant after a confirmed payment: a button plus,
 * when allowed, a 30-second auto-redirect countdown the payer
 * can cancel. The appended facts are labelled unverified — the
 * merchant verifies on-chain, this redirect is navigation, not
 * proof of payment.
 *
 * P3, fail-closed: `confirmed` and `autoRedirect` both default
 * false. Unconfirmed renders nothing — no paid return exists
 * before confirmation, whatever the caller does. Confirmed
 * without autoRedirect (unknown-age legacy link) offers the
 * manual Return button only, with no countdown.
 */
export function ReturnToMerchant({
  redirectUrl,
  id,
  reference,
  txHash,
  confirmed = false,
  autoRedirect = false,
}: {
  redirectUrl?: string;
  id: string;
  reference?: string;
  txHash: string | null;
  confirmed?: boolean;
  autoRedirect?: boolean;
}) {
  const [secondsLeft, setSecondsLeft] = useState(30);
  const [cancelled, setCancelled] = useState(false);
  // B-34: reading the invoice/summary with keyboard or screen
  // reader must not be interrupted by the redirect — focus
  // anywhere outside this control pauses the countdown.
  const [focusPaused, setFocusPaused] = useState(false);
  const containerRef = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    const onFocusIn = (event: FocusEvent) => {
      const inside =
        containerRef.current !== null &&
        event.target instanceof Node &&
        containerRef.current.contains(event.target);
      setFocusPaused(!inside);
    };
    const onFocusOut = (event: FocusEvent) => {
      if (event.relatedTarget === null) setFocusPaused(false);
    };
    document.addEventListener('focusin', onFocusIn);
    document.addEventListener('focusout', onFocusOut);
    return () => {
      document.removeEventListener('focusin', onFocusIn);
      document.removeEventListener('focusout', onFocusOut);
    };
  }, []);
  // A caller bypassing link parsing must not crash the paid
  // page: an unsafe return URL simply offers no return.
  let target: string | null = null;
  if (confirmed && redirectUrl !== undefined) {
    try {
      target = buildReturnUrl(redirectUrl, { id, reference, txHash, status: 'paid' });
    } catch {
      target = null;
    }
  }

  // Iter78: the countdown decremented once per timer tick,
  // so hidden-tab throttling and sleep stretched the stated
  // seconds and the text was wrong on return. Count
  // visible seconds from a deadline instead: hiding the tab
  // pauses what is left (the payer may be checking their
  // wallet app), returning resumes it, and the number on
  // screen is always the seconds the payer actually has.
  const remainingMsRef = useRef(30_000);
  useEffect(() => {
    if (target === null || !autoRedirect || cancelled || focusPaused) return undefined;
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
  }, [target, autoRedirect, cancelled, focusPaused]);

  if (target === null) return null;
  return (
    <div ref={containerRef} className="space-y-2">
      {/* B-34: the polite announcement lives in an
          always-mounted mirror on the page (round14 F4); the
          per-second text below stays out of live regions. */}
      <div className="flex flex-wrap items-center gap-2">
        <Button type="button" variant="primary" asChild className="min-h-11 min-w-[140px] flex-1 whitespace-nowrap">
          <a href={target}>Return to merchant</a>
        </Button>
        {autoRedirect && !cancelled && (
          <Button type="button" variant="secondary" onClick={() => setCancelled(true)} className="min-h-11 min-w-[140px] flex-1 whitespace-nowrap">
            Stay on this page
          </Button>
        )}
      </div>
      {/* Round11 P1-1: the return destination comes from the
          link and is not verified — labelled whenever the
          Return button is, including after Stay cancels the
          countdown. Replaces the old second sentence. */}
      <p className="text-sm text-muted-foreground">
        {!autoRedirect
          ? 'Return when ready — no automatic return on this older link. Link not verified — merchant verifies on-chain.'
          : cancelled
            ? 'Link not verified — merchant verifies on-chain.'
          : secondsLeft <= 0
            ? 'Returning now. Link not verified — merchant verifies on-chain.'
            : focusPaused
              ? 'Returning is paused while you read this page. Link not verified — merchant verifies on-chain.'
              : `Returning in ${secondsLeft} second${secondsLeft === 1 ? '' : 's'}. Link not verified — merchant verifies on-chain.`}
      </p>
    </div>
  );
}

/**
 * B-28: tap-to-enlarge QR. A dense token-transfer code at
 * 192-208px is hard to scan off a desktop screen at arm's
 * length or a dim/cracked phone screen; the enlarged code
 * carries the amount + network caption so the payer can check
 * what they are about to scan. Escape or Close dismisses.
 */
export function QrEnlargeDialog({
  value,
  title,
  caption,
  onClose,
}: {
  value: string;
  title: string;
  caption: string;
  onClose: () => void;
}) {
  const dialogRef = useRef<HTMLDivElement | null>(null);
  // Captured at first render: the Close button's autoFocus
  // runs before effects, so reading activeElement in the
  // effect would capture Close itself, not the opener.
  const [opener] = useState(() =>
    typeof document === 'undefined' ? null : document.activeElement,
  );
  // Iter21: callers pass an inline onClose, so its identity changes
  // on every parent re-render (the payer page ticks each second).
  // With onClose in the effect deps, the cleanup ran on each tick
  // and restored focus to the opener while the dialog was still
  // open — Tab then appeared to escape the trap (audit iter15,
  // intermittent). The handler reads the latest callback through
  // a ref; the effect itself runs once.
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;
  useEffect(() => {
    // Iter14: aria-modal must behave like one — Tab stays
    // inside the dialog (it used to walk the page behind it,
    // where a token switch could even happen under the code),
    // and closing returns focus to the Enlarge button instead
    // of dropping it to body (B-03 covered status transitions
    // only, not this dialog).
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onCloseRef.current();
      if (event.key === 'Tab' && dialogRef.current !== null) {
        const focusables = dialogRef.current.querySelectorAll<HTMLElement>(
          'button, a[href], input, [tabindex]:not([tabindex="-1"])',
        );
        if (focusables.length === 0) return;
        const first = focusables[0] as HTMLElement;
        const last = focusables[focusables.length - 1] as HTMLElement;
        // Focus outside the dialog (autoFocus race, click on
        // the backdrop) is pulled back in, not allowed to
        // walk the page behind the modal.
        if (!dialogRef.current.contains(document.activeElement)) {
          event.preventDefault();
          (event.shiftKey ? last : first).focus();
        } else if (event.shiftKey && document.activeElement === first) {
          event.preventDefault();
          last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault();
          first.focus();
        }
      }
    };
    // Iter26: autoFocus alone loses to the click that opened
    // the dialog — measured focus still on the Enlarge button
    // behind the modal after a mouse/tap open, so Tab walked
    // the page underneath. Focus Close explicitly on mount.
    const restoreBackground =
      dialogRef.current === null ? () => {} : inertBackground(dialogRef.current);
    dialogRef.current?.querySelector<HTMLElement>('button')?.focus();
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      restoreBackground();
      if (
        opener instanceof HTMLElement &&
        opener !== document.body &&
        opener.isConnected
      ) {
        opener.focus({ preventScroll: true });
      } else {
        // Round14 F3: tap-open never focused the Enlarge
        // button, so the captured opener is body — fall back
        // to the Enlarge control itself.
        document
          .querySelector<HTMLElement>('[data-sheet-return="qr"]')
          ?.focus({ preventScroll: true });
      }
    };
  }, [opener]);
  return (
    <div
      ref={dialogRef}
      role="dialog"
      aria-modal="true"
      aria-label="Enlarged payment QR code"
      className="pay-qr-dialog fixed inset-0 z-50 flex items-center justify-center bg-ink/70 p-4 print:hidden"
      onClick={onClose}
    >
      <div
        className="pay-card relative flex max-h-full flex-col items-center gap-3 overflow-auto rounded-[20px] bg-white p-[18px]"
        onClick={(event) => event.stopPropagation()}
      >
        {/* Iter14: cap by viewport height too — in landscape
            (844x412) a 360px code pushed caption + Close below
            the fold inside the dialog. */}
        <div className="w-[min(80vw,360px,62dvh)] [&>svg]:h-auto [&>svg]:w-full">
          <SafeQrCode
            value={value}
            size={360}
            level="Q"
            fgColor="#111111"
            bgColor="#ffffff"
            title={title}
            fallback={null}
          />
        </div>
        <p dir="ltr" className="max-w-[360px] text-center text-[13.5px] font-medium text-muted-foreground [text-wrap:balance]">
          {caption}
        </p>
        <Button type="button" variant="secondary" autoFocus onClick={onClose} aria-label="Close enlarged QR code" className="pay-qr-close absolute right-2 top-2 min-h-11 min-w-11 rounded-full px-0 text-[17px]">
          <span aria-hidden="true">{'\u2715'}</span>
        </Button>
      </div>
    </div>
  );
}

export type PaymentTxIdChainFamily = 'evm' | 'non-evm';

/** Extract a transaction ID from a pasted ID or explorer URL.
 * The pasted URL is parsed only — never fetched or rendered as a
 * link. Returns null for anything that is not ID-shaped FOR THIS
 * CHAIN FAMILY (round4 D1): on an EVM page only 0x+64-hex and
 * bare 64-hex qualify, so a bare Solana signature (or any other
 * base58/bech32 ID) is refused instead of being checked on the
 * wrong network; non-EVM pages keep the wider acceptance. */
export function parseTransactionIdInput(
  raw: string,
  chainFamily: PaymentTxIdChainFamily,
): string | null {
  const value = raw.trim();
  if (value === '' || value.length > 512) return null;
  let candidate = value;
  if (/^https?:\/\//i.test(value)) {
    try {
      const url = new URL(value);
      const parts = url.pathname.split('/').filter(Boolean);
      candidate = decodeURIComponent(parts[parts.length - 1] ?? '');
    } catch {
      return null;
    }
  }
  // EVM hash: exactly 0x + 64 hex, normalised. A 20-byte address
  // (0x + 40 hex) is not a transaction and is rejected.
  if (/^0x[0-9a-fA-F]{64}$/i.test(candidate)) {
    return '0x' + candidate.slice(2).toLowerCase();
  }
  if (/^[0-9a-fA-F]{64}$/.test(candidate)) {
    return '0x' + candidate.toLowerCase();
  }
  // D1: nothing else is an EVM transaction ID.
  if (chainFamily === 'evm') return null;
  if (/^0x/i.test(candidate)) return null;
  // Base58 / bech32-style IDs on non-EVM chains (43+ chars; an
  // address-length string alone does not qualify).
  if (/^[A-Za-z0-9][A-Za-z0-9_-]{42,127}$/.test(candidate)) return candidate;
  return null;
}

/** Iter33 P0-1: a failed attempt is a banner above the QR /
 * retry action, not a box buried in the summary under the copy
 * buttons. One component so single and multi agree. */
export function PaymentFailedBanner({
  count,
  status,
}: {
  count: number;
  status: PaymentStatus;
}) {
  if (count === 0 || status === 'completed' || status === 'overpaid') return null;
  return (
    <p role="alert" className="pay-alert-error flex items-start gap-[9px] rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-error-text print:hidden">
      <span aria-hidden="true" className="mt-px flex size-[19px] shrink-0 items-center justify-center rounded-full bg-error text-[11px] font-bold text-white">{'\u2715'}</span>
      <span>
        <span className="font-semibold">
          {count} payment attempt{count === 1 ? '' : 's'} failed —
          amount did not arrive.
        </span>{' '}
        A network fee may still have been charged.{' '}
        {status === 'settling'
          ? 'Another payment was detected — do not resend.'
          : status === 'expired'
            ? 'Ask the merchant for a new link before paying again.'
            : ''}
      </span>
    </p>
  );
}


/** Iter33: known explorer hosts mapped to the chain they belong
 * to. A pasted link warns only on a KNOWN chain mismatch and
 * names that chain; a same-chain explorer (etherscan.io on an
 * Ethereum page) and an unknown host stay silent — host equality
 * against Bawa's own explorer false-positived the canonical
 * explorer. Multi-chain explorers are deliberately absent. */
const EXPLORER_HOST_CHAINS: Record<string, string> = {
  'etherscan.io': 'Ethereum',
  'eth.blockscout.com': 'Ethereum',
  'basescan.org': 'Base',
  'base.blockscout.com': 'Base',
  'arbiscan.io': 'Arbitrum',
  'arbitrum.blockscout.com': 'Arbitrum',
  'optimistic.etherscan.io': 'Optimism',
  'optimism.blockscout.com': 'Optimism',
  'polygonscan.com': 'Polygon',
  'polygon.blockscout.com': 'Polygon',
  'bscscan.com': 'BNB Chain',
  'snowtrace.io': 'Avalanche',
  'avascan.info': 'Avalanche',
  'ftmscan.com': 'Fantom',
  'lineascan.build': 'Linea',
  'scrollscan.com': 'Scroll',
  'celoscan.io': 'Celo',
  'gnosisscan.io': 'Gnosis',
  'blastscan.io': 'Blast',
  'mantlescan.xyz': 'Mantle',
  'zksync.blockscout.com': 'zkSync Era',
  'explorer.zksync.io': 'zkSync Era',
  'solscan.io': 'Solana',
  'explorer.solana.com': 'Solana',
  'solana.fm': 'Solana',
  'tronscan.org': 'TRON',
  'tonviewer.com': 'TON',
  'tonscan.org': 'TON',
  'mempool.space': 'Bitcoin',
  'blockstream.info': 'Bitcoin',
  'litecoinspace.org': 'Litecoin',
  'dogechain.info': 'Dogecoin',
  'aptoscan.com': 'Aptos',
  'suiscan.xyz': 'Sui',
  'suivision.xyz': 'Sui',
  'starkscan.co': 'Starknet',
  'voyager.online': 'Starknet',
  'xrpscan.com': 'XRP Ledger',
  'cardanoscan.io': 'Cardano',
  'nearblocks.io': 'NEAR',
  'subscan.io': 'Polkadot',
};

function chainKey(name: string): string {
  const n = name.trim().toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
  const aliases: Record<string, string> = {
    'eth': 'ethereum',
    'arbitrum one': 'arbitrum',
    'op mainnet': 'optimism',
    'bnb smart chain': 'bnb chain',
    'binance smart chain': 'bnb chain',
    'avalanche c chain': 'avalanche',
    'zksync': 'zksync era',
    'xrp': 'xrp ledger',
  };
  return aliases[n] ?? n;
}

export function explorerHostChain(host: string): string | null {
  const h = host.trim().toLowerCase().replace(/^www\./, '');
  return EXPLORER_HOST_CHAINS[h] ?? null;
}

/** "Paid but not detected?" — paste a transaction ID or explorer
 * link. Checking runs the same on-chain watcher as automatic
 * detection; pasting alone never marks anything paid, and the
 * direct explorer link is built by Bawa from its own explorer
 * base plus the validated ID, never from the pasted URL. */
export function PaymentTxIdHelp({
  chainName,
  chainFamily,
  explorerTxBase,
  checking,
  onCheck,
  variant = 'not-detected',
  compact = false,
}: {
  chainName: string;
  /** Round4 D1: the parser is chain-aware — an EVM page accepts
   * only EVM-shaped IDs, never a bare non-EVM signature. */
  chainFamily: PaymentTxIdChainFamily;
  explorerTxBase?: string | null;
  checking: boolean;
  onCheck: () => void;
  /** Iter33: the entry wording matches the state above it —
   * a detected or expired payment was not "not detected". */
  variant?: 'not-detected' | 'detected' | 'expired';
  compact?: boolean;
}) {
  const [open, setOpen] = useState(false);
  const [value, setValue] = useState('');
  const txSheetRef = useRef<HTMLElement | null>(null);
  usePaymentSheet(open, txSheetRef, () => setOpen(false), '[data-sheet-return="txid"]');
  const inputRef = useRef<HTMLInputElement>(null);
  // Iter35 P2-7: a pasted hash left the field scrolled to its tail
  // (no 0x visible, looks like garbage). Show the start again.
  useEffect(() => {
    if (value.length > 40 && inputRef.current !== null) {
      inputRef.current.scrollLeft = 0;
    }
  }, [value]);
  const [message, setMessage] = useState<string | null>(null);
  const txId = parseTransactionIdInput(value, chainFamily);
  // D1: an ID-shaped paste for the OTHER family (bare Solana
  // signature on an EVM page) is refused by name, not checked on
  // the wrong network; it also keeps the known-explorer
  // wrong-chain alert firing now that the strict parser returns
  // null for that link's ID.
  const anyFamilyTxId =
    parseTransactionIdInput(value, 'evm') ??
    parseTransactionIdInput(value, 'non-evm');
  const pastedChain = (() => {
    try {
      return /^https?:\/\//i.test(value.trim())
        ? explorerHostChain(new URL(value.trim()).host)
        : null;
    } catch {
      return null;
    }
  })();
  const wrongChain =
    pastedChain !== null && chainKey(pastedChain) !== chainKey(chainName);
  const showWrongChain = wrongChain && anyFamilyTxId !== null;
  const wrongFamilyId =
    !showWrongChain && txId === null && anyFamilyTxId !== null;
  useEffect(() => {
    if (message === null || !message.startsWith('Checking on-chain')) return;
    const timer = setTimeout(() => {
      setMessage(
        'Still not detected. The check could not confirm this transaction yet — open the explorer link to see it, or share the transaction ID with the merchant. Do not pay again until you are sure.',
      );
    }, 20000);
    return () => clearTimeout(timer);
  }, [message]);
  const directUrl =
    txId !== null && explorerTxBase && !wrongChain
      ? `${explorerTxBase.replace(/\/$/, '')}/tx/${encodeURIComponent(txId)}`
      : null;
  const entryLabel =
    variant === 'detected'
      ? 'Check your transaction'
      : variant === 'expired'
        ? 'Already paid? Check your transaction'
        : 'Paid but not detected?';
  if (!open) {
    return (
      <button
        type="button"
        data-sheet-return="txid"
        aria-expanded={false}
        onClick={() => setOpen(true)}
        className={compact ? `pay-disclosure flex min-h-11 shrink-0 items-center whitespace-nowrap text-left print:hidden ${variant === 'expired' ? 'text-[15px] font-semibold text-ink' : 'text-[13.5px] font-medium text-muted-foreground hover:text-ink'}` : 'pay-disclosure flex min-h-11 w-full items-center gap-3 border-t border-ink/10 px-1 py-2 text-left print:hidden'}
      >
        <span className="min-w-0 underline underline-offset-[3px] [text-wrap:balance]">{entryLabel}</span>
      </button>
    );
  }
  return (
    <>
    <button type="button" tabIndex={-1} aria-label="Close transaction check" onClick={() => setOpen(false)} className="pay-backdrop fixed inset-0 z-40 bg-ink/50 print:hidden" />
    <section ref={txSheetRef} aria-label="Check your transaction" role="dialog" aria-modal="true" className="fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[86dvh] w-full max-w-[460px] overflow-y-auto rounded-t-3xl pay-sheet bg-paper px-5 pb-6 pt-5 shadow-2xl print:hidden lg:bottom-6 lg:rounded-3xl space-y-4">
      <div className="flex items-center gap-3">
        <h2 className="min-w-0 flex-1 text-lg font-semibold tracking-[-0.01em] text-ink [text-wrap:balance]">{entryLabel}</h2>
        <button
          type="button"
          aria-expanded={true}
          aria-label="Close transaction check"
          onClick={() => setOpen(false)}
          className="inline-flex size-11 shrink-0 items-center justify-center rounded-full text-lg text-ink hover:bg-ink/[0.05] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
        >
          <span aria-hidden="true">{'\u2715'}</span>
        </button>
      </div>
      {/* Iter47: help was squeezed in the column beside Hide,
          orphaning "key." on a fourth line with void under Hide.
          Full width under the heading row: three lines, no orphan. */}
      <p className="text-sm leading-[1.55] text-muted-foreground [text-wrap:balance]">
        Paste the transaction ID or explorer link — only {chainName} payments
        count here. <strong className="font-semibold text-ink">Never paste a private key or recovery phrase.</strong>
      </p>
      <div className="space-y-1.5">
        <label htmlFor="pay-txid-input" className="text-[13px] font-semibold text-ink">
          Transaction ID or link
        </label>
        <div className="flex gap-2">
          <input
            ref={inputRef}
            id="pay-txid-input"
            value={value}
            onChange={(event) => {
              setValue(event.target.value);
              setMessage(null);
            }}
            placeholder="0x… or https://…"
            autoComplete="off"
            spellCheck={false}
            aria-invalid={showWrongChain || wrongFamilyId || (value.trim() !== '' && txId === null) || undefined}
            aria-describedby={showWrongChain ? 'pay-txid-wrong-chain' : wrongFamilyId ? 'pay-txid-wrong-family' : value.trim() !== '' && txId === null ? 'pay-txid-invalid' : undefined}
            className="min-h-[50px] min-w-0 flex-1 rounded-[13px] border border-ink/40 bg-paper px-[13px] font-mono text-base text-ink placeholder:text-muted-foreground focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
          />
        </div>
        {showWrongChain && (
          <p id="pay-txid-wrong-chain" role="alert" className="pay-alert-error px-3.5 py-2.5 text-sm leading-5 text-error-text">
            That link is from the {pastedChain} explorer. This page
            checks {chainName} only — a payment on {pastedChain} will
            not be credited here. Do not pay again until you are sure;
            share the transaction ID with the merchant.
          </p>
        )}
        {wrongFamilyId && (
          <p id="pay-txid-wrong-family" role="alert" className="pay-alert-error px-3.5 py-2.5 text-sm leading-5 text-error-text">
            That is not a valid {chainName} transaction ID. This page
            checks {chainName} only — a payment on another network
            will not be credited here. Do not pay again until you are
            sure; share the transaction ID with the merchant.
          </p>
        )}
        {value.trim() !== '' && txId === null && !showWrongChain && !wrongFamilyId && (
          <p id="pay-txid-invalid" role="alert" className="text-sm leading-5 text-error-text [text-wrap:balance]">
            That does not look like a transaction ID. Check it and try again.
          </p>
        )}
      </div>
      <div className="flex flex-col gap-2">
        <Button
          type="button"
          variant="primary"
          className="pay-cta-pill min-h-[52px] w-full text-base font-semibold"
          disabled={txId === null || checking || wrongChain}
          onClick={() => {
            setMessage(
              'Checking on-chain now. If this transaction paid the address above, the status on this page will update — do not pay again.',
            );
            onCheck();
          }}
        >
          {checking ? 'Checking…' : 'Check transaction'}
        </Button>
        {directUrl !== null && (
          <a
            href={directUrl}
            target="_blank"
            rel="noreferrer"
            className="inline-flex min-h-11 w-full items-center justify-center px-4 text-sm font-medium text-muted-foreground underline underline-offset-[3px] hover:text-ink focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
          >
            View transaction on explorer
            <span className="sr-only"> (opens in a new tab)</span>
          </a>
        )}
      </div>
      {/* Round14 F4: always-mounted sr-only mirror; visual
          message text is not itself a live region. */}
      <p aria-live="polite" className="sr-only">
        {message ?? ''}
      </p>
      {message !== null && (
        <p className="text-sm leading-5 text-muted-foreground">
          {message}
        </p>
      )}
    </section>
    </>
  );
}
