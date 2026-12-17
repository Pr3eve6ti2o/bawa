// Inline copy button — a small "Copy" / "Copied" text button for
// values that sit inside a row that is itself a link (the contract
// address on an asset row, §5.2). The row's link would navigate on a
// click, so the copy click stops the navigation first — copying must
// never leave the screen. The full CopyButton (ui/components/
// copy-button.tsx) is the big button for detail screens; this one is
// the inline affordance, with the same 2 s confirmation flip.
import { useEffect, useRef, useState, type MouseEvent } from 'react';
import { copyTextToClipboard } from './copy-text';

export function InlineCopyButton({
  value,
  label,
}: {
  /** The full value to copy — never the truncated display text. */
  value: string;
  /** Accessible name, e.g. "Copy contract address". */
  label: string;
}) {
  const [status, setStatus] = useState<'idle' | 'copied' | 'failed'>('idle');
  const resetTimerRef = useRef<number | null>(null);

  // The confirmation flips back after 2 s, as the big CopyButton does.
  useEffect(() => {
    if (status === 'idle') return;
    resetTimerRef.current = window.setTimeout(() => setStatus('idle'), 2000);
    return () => {
      if (resetTimerRef.current !== null) {
        window.clearTimeout(resetTimerRef.current);
      }
    };
  }, [status]);

  // A new value is a new thing to copy: drop a stale "Copied".
  useEffect(() => {
    setStatus('idle');
  }, [value]);

  useEffect(
    () => () => {
      if (resetTimerRef.current !== null) {
        window.clearTimeout(resetTimerRef.current);
      }
    },
    [],
  );

  async function copy(event: MouseEvent<HTMLButtonElement>): Promise<void> {
    // The row is a link: copying must not navigate away from it.
    event.preventDefault();
    event.stopPropagation();
    // Iter70: shared helper with an execCommand fallback.
    setStatus((await copyTextToClipboard(value)) ? 'copied' : 'failed');
  }

  return (
    <button
      type="button"
      // WCAG 2.5.3 Label in Name: the accessible name contains the
      // visible label ("Copy" in "Copy contract address"; "Copied"
      // is its own visible label while confirmed).
      aria-label={
        status === 'copied'
          ? 'Copied'
          : status === 'failed'
            ? 'Copy failed'
            : label
      }
      onClick={(event) => void copy(event)}
      // Deep Audit 2 (E-F8): the inline Copy was 38x20px — under
      // the 24px WCAG 2.2 AA minimum. min-h-6 keeps the same
      // visible label with a reachable hit area.
      className="inline-flex min-h-11 -my-2.5 shrink-0 items-center rounded-flat-sm px-2 text-sm font-semibold text-ink underline underline-offset-2 hover:bg-sun"
    >
      {status === 'copied' ? 'Copied' : status === 'failed' ? 'Copy failed' : 'Copy'}
    </button>
  );
}
