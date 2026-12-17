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
import { useEffect, useRef, useState } from 'react';
import { Button } from './button';
import { copyTextToClipboard } from './copy-text';

/** DA-124: how long a copied recovery phrase stays on the clipboard. */
export const SEED_CLIPBOARD_CLEAR_MS = 60_000;

export function CopyButton({
  value,
  label,
  copyLabel = 'Copy',
  flat = false,
  className,
  sensitive = false,
  clearAfterMs = SEED_CLIPBOARD_CLEAR_MS,
}: {
  value: string;
  label: string;
  /** Visible idle label. Default "Copy". */
  copyLabel?: string;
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
  const resetTimerRef = useRef<number | null>(null);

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
    resetTimerRef.current = window.setTimeout(() => setStatus('idle'), 2000);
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
    const copied = await copyTextToClipboard(
      value,
      sensitive ? { sensitiveClearMs: clearAfterMs } : undefined,
    );
    setStatus(copied ? 'copied' : 'failed');
  }

  // DA-124: a sensitive copy says how long it lingers.
  // Iter61: a malformed clearAfterMs rendered "clears in
  // NaN s" or a negative; only a real delay names seconds.
  const copiedLabel = sensitive
    ? Number.isFinite(clearAfterMs) && clearAfterMs > 0
      ? `Copied — clears in ${Math.max(1, Math.round(clearAfterMs / 1000))} s`
      : 'Copied — clears automatically'
    : 'Copied';

  return (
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
      className={className}
    >
      {status === 'copied'
        ? copiedLabel
        : status === 'failed'
          ? 'Copy failed'
          : copyLabel}
    </Button>
  );
}
