// S6 (UI/UX REDO 2): the payer-page status dot — the digest's
// "status via StatusDot + text with aria-live" rule. The dot is
// decorative (aria-hidden); the status text next to it carries the
// meaning for assistive tech, and the section wraps it in
// aria-live="polite". Colours reuse the existing tokens only:
// waiting is hollow, settling/partial is sun, completed is the solid
// success green (the pale success surface read as hollow at 10px in
// the S6-08 preview — a status dot has to read as a solid indicator,
// like the sun/coral/error dots), expired/overpaid is coral, error is
// the error red. No hue gradients anywhere.
import type { PaymentStatusResult } from '../wallet/payment-pages';

export type PaymentStatusDotState = PaymentStatusResult['status'] | 'error';

export function PaymentStatusDot({ state }: { state: PaymentStatusDotState }) {
  const fill =
    state === 'completed'
      ? 'border-ink bg-success'
      : state === 'settling' || state === 'partial'
        ? 'border-ink bg-sun'
        : state === 'expired' || state === 'overpaid'
          ? 'border-ink bg-coral'
          : state === 'error'
            ? 'border-ink bg-error'
            : 'border-ink bg-paper';
  return (
    <span
      aria-hidden="true"
      className={`inline-block size-2.5 shrink-0 rounded-full border ${fill}`}
    />
  );
}
