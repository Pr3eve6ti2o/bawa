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
// when the user moved on, despite the "clears in 60 s" promise. A
// newer copy through any CopyButton supersedes the pending clear.
import { useEffect, useRef, useState } from 'react';
import { Button } from './button';
import { copyTextToClipboard } from './copy-text';

/** DA-124: how long a copied recovery phrase stays on the clipboard. */
export const SEED_CLIPBOARD_CLEAR_MS = 60_000;

// Iter56: one pending sensitive clear for the whole app. Every
// copy bumps the generation; a pending clear from an older copy is
// void once a newer copy happens.
let sensitiveClearGeneration = 0;
let sensitiveClearTimer: number | null = null;

function cancelPendingSensitiveClear(): void {
  sensitiveClearGeneration += 1;
  if (sensitiveClearTimer !== null) {
    window.clearTimeout(sensitiveClearTimer);
    sensitiveClearTimer = null;
  }
}

// DA-124: clear a sensitive copy from the clipboard. If the
// clipboard still holds the copied value, wipe it. If the clipboard
// now holds something else, leave it alone — the user has moved
// on. Reading the clipboard needs the clipboard-read permission,
// which a timer callback will usually not have; then the clear is
// best-effort (a seed lingering is worse than clobbering a later
// clipboard write). Nothing here throws.
async function clearSensitiveClipboard(
  valueToClear: string,
  generation: number,
): Promise<void> {
  if (generation !== sensitiveClearGeneration) return;
  try {
    const read = navigator.clipboard.readText;
    if (typeof read === 'function') {
      try {
        const current = await read.call(navigator.clipboard);
        if (current !== valueToClear) return;
      } catch {
        // No read permission — fall through to the best-effort clear.
      }
    }
    await navigator.clipboard.writeText('');
  } catch {
    // Clipboard unavailable or already cleared — nothing to do.
  }
}

function scheduleSensitiveClear(valueToClear: string, clearAfterMs: number): void {
  cancelPendingSensitiveClear();
  const generation = sensitiveClearGeneration;
  sensitiveClearTimer = window.setTimeout(() => {
    sensitiveClearTimer = null;
    void clearSensitiveClipboard(valueToClear, generation);
  }, clearAfterMs);
}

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

  // Iter56: no unmount cleanup for the sensitive clear — it is
  // module-level and must fire after this button unmounts.

  async function copy() {
    // Iter70: shared helper with an execCommand fallback where
    // the async clipboard rejects.
    if (await copyTextToClipboard(value)) {
      setStatus('copied');
      if (sensitive) {
        scheduleSensitiveClear(value, clearAfterMs);
      } else {
        // The clipboard now holds this value, not any earlier
        // secret: the pending clear is superseded.
        cancelPendingSensitiveClear();
      }
    } else {
      setStatus('failed');
    }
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
