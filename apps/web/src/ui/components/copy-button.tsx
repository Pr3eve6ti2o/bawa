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
import { useEffect, useRef, useState } from 'react';
import { Button } from './button';

export function CopyButton({
  value,
  label,
  copyLabel = 'Copy',
  flat = false,
  className,
}: {
  value: string;
  label: string;
  /** Visible idle label. Default "Copy". */
  copyLabel?: string;
  /** Flat Button shape (P3-A). */
  flat?: boolean;
  className?: string;
}) {
  const [status, setStatus] = useState<'idle' | 'copied' | 'failed'>('idle');
  const resetTimerRef = useRef<number | null>(null);

  // A new value is a new thing to copy: drop a stale "Copied".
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

  async function copy() {
    try {
      await navigator.clipboard.writeText(value);
      setStatus('copied');
    } catch {
      setStatus('failed');
    }
  }

  return (
    <Button
      type="button"
      variant="secondary"
      // C-15: the accessible name follows the visible label — the
      // button used to keep aria-label "Copy … address" while its
      // visible text read "Copied" (WCAG 2.5.3 Label in Name).
      aria-label={
        status === 'copied'
          ? 'Copied'
          : status === 'failed'
            ? 'Copy failed'
            : label
      }
      flat={flat}
      onClick={() => void copy()}
      className={className}
    >
      {status === 'copied'
        ? 'Copied'
        : status === 'failed'
          ? 'Copy failed'
          : copyLabel}
    </Button>
  );
}
