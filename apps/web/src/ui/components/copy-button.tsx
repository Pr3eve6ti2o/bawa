// Lane C, item 15: a small copy button for recovery phrases and
// addresses. The owner had to photograph the phrase because there was
// no way to copy it. Clicking copies the value to the clipboard and the
// button itself confirms with "Copied" (or "Copy failed"), so no
// separate status line is needed. The value is never rendered by this
// component — the caller renders it.
// P3-A (style B): `copyLabel` is the visible idle label (default
// "Copy" — the phrase screens pass "Copy all 24 words"); `label`
// stays the accessible name and is unchanged. `flat` passes the
// flat Button shape through.
// DA-124: `sensitive` marks a copy whose value must not linger in
// the clipboard — the recovery phrase. A sensitive copy is cleared
// automatically after `clearAfterMs` (default 60 s), and the button
// says so while it is copied. Non-sensitive copies (addresses)
// never clear. The callers also carry a warning on the copy action
// itself; this component only owns the clearing.
// Iter56: the pending clear lives at module level, not in the
// component — unmounting (navigating away, hiding the phrase) or a
// value change used to cancel it, so the secret lingered exactly
// when the user moved on, despite the "clears in 60 s" promise.
// Iter77: the pending clear lives in copy-text.ts, the one copy
// path, so a newer copy through any button — not only a
// CopyButton — supersedes it instead of being wiped by it.
import { useEffect, useId, useRef, useState } from 'react';
import { Button } from './button';
import { copyTextToClipboard } from './copy-text';

/** DA-124: how long a copied recovery phrase stays on the clipboard. */
export const SEED_CLIPBOARD_CLEAR_MS = 60_000;

export function CopyButton({
  value,
  label,
  copyLabel = 'Copy',
  copiedLabel: copiedLabelProp,
  flat = false,
  className,
  sensitive = false,
  clearAfterMs = SEED_CLIPBOARD_CLEAR_MS,
}: {
  value: string;
  label: string;
  /** Visible idle label. Default "Copy". */
  copyLabel?: string;
  /**
   * Iter56: visible copied label override for small pills that
   * sit beside their value (transaction hash, record address).
   * The default "<Item> copied" widened those pills until the
   * row wrapped and the pill dropped below it; beside the
   * value itself a bare "Copied" needs no mapping back.
   */
  copiedLabel?: string;
  /** Flat Button shape (P3-A). */
  flat?: boolean;
  className?: string;
  /**
   * DA-124: true for values that must not linger on the clipboard
   * (the recovery phrase). A sensitive copy is cleared
   * automatically after `clearAfterMs`.
   */
  sensitive?: boolean;
  /** DA-124: milliseconds until a sensitive copy is cleared. */
  clearAfterMs?: number;
}) {
  const [status, setStatus] = useState<'idle' | 'copied' | 'failed'>('idle');
  // Iter40: only the latest copy confirms. Amount + address + link
  // used to read "copied" at once for ~4 s, so the payer could not
  // tell which value the clipboard actually held (it holds the
  // last one). A copy anywhere resets every other button.
  const instanceId = useId();
  useEffect(() => {
    const onOtherCopy = (event: Event) => {
      if ((event as CustomEvent<string>).detail !== instanceId) {
        setStatus('idle');
      }
    };
    window.addEventListener('bawa-copy-feedback', onOtherCopy);
    return () => window.removeEventListener('bawa-copy-feedback', onOtherCopy);
  }, [instanceId]);
  const resetTimerRef = useRef<number | null>(null);
  // Iter5: clipboard exactness — if the value changes while a copy
  // is in flight (partial payment lands, remaining drops), the
  // clipboard holds the old value; never confirm the new one.
  const valueRef = useRef(value);
  valueRef.current = value;

  // A new value is a new thing to copy: drop a stale "Copied". The
  // pending sensitive clear for the old value still stands
  // (iter56): the clipboard may still hold that secret.
  useEffect(() => {
    setStatus('idle');
  }, [value]);

  // C-15: the confirmation resets after 2 s, as the backup shares
  // panel's copy does — the button used to read "Copied" until the
  // value changed. The timer is cleared on unmount / value change.
  useEffect(() => {
    if (status === 'idle') return;
    // B-17: hold the confirmation ~4 s — a glance at the wallet
    // app and back used to miss the 2 s confirmation entirely.
    resetTimerRef.current = window.setTimeout(() => setStatus('idle'), 4000);
    return () => {
      if (resetTimerRef.current !== null) {
        window.clearTimeout(resetTimerRef.current);
        resetTimerRef.current = null;
      }
    };
  }, [status]);

  // Iter56/77: no unmount cleanup for the sensitive clear — it
  // is module-level in copy-text.ts and must fire after this
  // button unmounts.

  async function copy() {
    // Iter70: shared helper with an execCommand fallback where
    // the async clipboard rejects. Iter77: the helper owns the
    // pending sensitive clear — a sensitive copy schedules it,
    // any other copy supersedes the one that was pending.
    const copiedValue = value;
    const copied = await copyTextToClipboard(
      copiedValue,
      sensitive ? { sensitiveClearMs: clearAfterMs } : undefined,
    );
    if (valueRef.current !== copiedValue) return;
    window.dispatchEvent(
      new CustomEvent('bawa-copy-feedback', { detail: instanceId }),
    );
    setStatus(copied ? 'copied' : 'failed');
  }

  // DA-124: a sensitive copy says how long it lingers.
  // Iter61: a malformed clearAfterMs rendered "clears in
  // NaN s" or a negative; only a real delay names seconds.
  // B-17: confirm with the item — "Amount copied", not a bare
  // "Copied" the payer must map back to a button. The item is
  // the label minus its leading Copy, capitalised.
  const item = label.replace(/^copy\s+/i, '').trim();
  const itemCopied =
    item === '' || item.toLowerCase() === 'copy'
      ? 'Copied'
      : `${item.charAt(0).toUpperCase()}${item.slice(1)} copied`;
  const copiedLabel = sensitive
    ? Number.isFinite(clearAfterMs) && clearAfterMs > 0
      ? `${itemCopied} — clears in ${Math.max(1, Math.round(clearAfterMs / 1000))} s`
      : `${itemCopied} — clears automatically`
    : (copiedLabelProp ?? itemCopied);

  return (
    <>
    {/* Item 25: the label change alone is not announced; a polite
        live region speaks the copy result. */}
    <span aria-live="polite" className="sr-only">
      {status === 'copied' ? copiedLabel : status === 'failed' ? 'Copy failed' : ''}
    </span>
    <Button
      type="button"
      variant="secondary"
      // C-15: the accessible name follows the visible label — the
      // button used to keep aria-label "Copy … address" while its
      // visible text read "Copied" (WCAG 2.5.3 Label in Name).
      aria-label={
        status === 'copied'
          ? copiedLabel
          : status === 'failed'
            ? 'Copy failed'
            : label
      }
      flat={flat}
      onClick={() => void copy()}
      // Iter44: copied/failed feedback must not depend on hover —
      // the quiet payment-link button read as a grey pill under a
      // mouse and plain text on a phone. The class lets the
      // pay-page quiet style hold the pill while feedback shows.
      className={`${className ?? ''} ${status !== 'idle' ? 'pay-copy-done' : ''}`}
    >
      {status === 'copied'
        ? copiedLabel
        : status === 'failed'
          ? 'Copy failed'
          : copyLabel}
    </Button>
    {/* B-17: a clipboard failure (in-app webview) offers the
        manual path — the full value, selectable. Never for a
        sensitive value: the caller already shows that behind
        its own reveal. */}
    {status === 'failed' && !sensitive && (
      <span className="mt-1 block select-all break-all text-sm text-muted-foreground">
        Copy it manually: {value}
      </span>
    )}
    </>
  );
}
