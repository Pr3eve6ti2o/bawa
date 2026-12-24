// Iter70: one copy path with a fallback. navigator.clipboard
// rejects where permission is denied, in non-secure contexts
// and in some Firefox configurations; the buttons used to show
// "Copy failed" for an address the user may not be able to
// select in full. Fall back to a temporary textarea and
// execCommand('copy'), and report success honestly either way.
//
// Iter77: this module also owns the pending sensitive clear
// (DA-124, iter56). The clear used to live in CopyButton, so
// only a CopyButton copy superseded it: copy the recovery
// phrase, then copy the home hero address (a direct
// navigator.clipboard call) within the minute, and the timer
// still fired - clipboard read is usually denied in a timer
// callback, so the best-effort clear wiped the address copy
// the user had just made. Every successful copy through here
// now supersedes the pending clear, a sensitive copy
// schedules its own, and selection-copy supersedes through
// supersedePendingSensitiveClear. The clear itself also runs
// through the fallback: a secret copied by execCommand where
// the async clipboard was denied was promised to clear in
// 60 s, but the clear called the async clipboard directly,
// was denied the same way, and the secret lingered. An empty
// execCommand copy reports success yet leaves the clipboard
// untouched (verified live, iter77), so the fallback clear
// writes a single space - the secret is gone, which is the
// promise; the async path still writes empty.

let sensitiveClearGeneration = 0;
let sensitiveClearTimer: number | null = null;
let sensitiveClearDeadlineMs = 0;
let sensitiveClearValue: string | null = null;
let sensitiveClearListening = false;

function onSensitiveClearReturn(): void {
  // Iter78: a bare timer is delayed by hidden-tab
  // throttling and by device sleep, so the promised 60 s
  // clear could leave the secret on the clipboard long
  // after the minute (verified live with the wall clock
  // jumped two minutes: still there on return). The
  // deadline rules on return, like auto-lock (iter69).
  if (
    sensitiveClearValue === null ||
    Date.now() < sensitiveClearDeadlineMs
  ) {
    return;
  }
  const value = sensitiveClearValue;
  const generation = sensitiveClearGeneration;
  sensitiveClearValue = null;
  stopSensitiveClearListening();
  if (sensitiveClearTimer !== null) {
    window.clearTimeout(sensitiveClearTimer);
    sensitiveClearTimer = null;
  }
  void clearSensitiveClipboard(value, generation);
}

function stopSensitiveClearListening(): void {
  if (!sensitiveClearListening) return;
  sensitiveClearListening = false;
  document.removeEventListener(
    'visibilitychange',
    onSensitiveClearReturn,
  );
  window.removeEventListener('focus', onSensitiveClearReturn);
  window.removeEventListener('pageshow', onSensitiveClearReturn);
}

function cancelPendingSensitiveClear(): void {
  sensitiveClearGeneration += 1;
  sensitiveClearValue = null;
  stopSensitiveClearListening();
  if (sensitiveClearTimer !== null) {
    window.clearTimeout(sensitiveClearTimer);
    sensitiveClearTimer = null;
  }
}

/**
 * Iter77: the clipboard now holds something other than the
 * secret a pending clear was guarding - a selection copy, for
 * instance, which writes through the copy event rather than
 * this helper. The pending clear is superseded, so it cannot
 * wipe the newer copy when clipboard read is denied.
 */
export function supersedePendingSensitiveClear(): void {
  cancelPendingSensitiveClear();
}

async function writeClipboard(value: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(value);
    return true;
  } catch {
    // Fall through to the legacy path.
  }
  if (typeof document === 'undefined') return false;
  // Iter77: copying an empty selection is a no-op that still
  // reports success, so an empty write goes out as one space.
  const text = value === '' ? ' ' : value;
  const textarea = document.createElement('textarea');
  textarea.value = text;
  textarea.setAttribute('readonly', '');
  textarea.style.position = 'fixed';
  textarea.style.opacity = '0';
  document.body.appendChild(textarea);
  try {
    textarea.select();
    textarea.setSelectionRange(0, text.length);
    return document.execCommand('copy');
  } catch {
    return false;
  } finally {
    textarea.remove();
  }
}

// DA-124: clear a sensitive copy from the clipboard. If the
// clipboard still holds the copied value, wipe it. If the
// clipboard now holds something else, leave it alone - the
// user has moved on. Reading the clipboard needs the
// clipboard-read permission, which a timer callback will
// usually not have; then the clear is best-effort (a seed
// lingering is worse than clobbering a later clipboard
// write - and iter77 superseding means a later copy made
// in Bawa is never the one clobbered). Nothing here throws.
async function clearSensitiveClipboard(
  valueToClear: string,
  generation: number,
): Promise<void> {
  if (generation !== sensitiveClearGeneration) return;
  try {
    const read = navigator.clipboard?.readText;
    if (typeof read === 'function') {
      try {
        const current = await read.call(navigator.clipboard);
        if (current !== valueToClear) return;
      } catch {
        // No read permission - fall through to the best-effort clear.
      }
    }
    if (generation !== sensitiveClearGeneration) return;
    await writeClipboard('');
  } catch {
    // Clipboard unavailable or already cleared - nothing to do.
  }
}

function scheduleSensitiveClear(valueToClear: string, clearAfterMs: number): void {
  cancelPendingSensitiveClear();
  const generation = sensitiveClearGeneration;
  sensitiveClearValue = valueToClear;
  sensitiveClearDeadlineMs = Date.now() + clearAfterMs;
  sensitiveClearTimer = window.setTimeout(() => {
    sensitiveClearTimer = null;
    sensitiveClearValue = null;
    stopSensitiveClearListening();
    void clearSensitiveClipboard(valueToClear, generation);
  }, clearAfterMs);
  if (typeof document !== 'undefined' && !sensitiveClearListening) {
    sensitiveClearListening = true;
    document.addEventListener(
      'visibilitychange',
      onSensitiveClearReturn,
    );
    window.addEventListener('focus', onSensitiveClearReturn);
    window.addEventListener('pageshow', onSensitiveClearReturn);
  }
}

// A29: copies are serialised — last tap wins. Two overlapping
// async clipboard writes could land out of order (slow first
// write finishing after the second), leaving the stale value on
// the clipboard while the newer button confirmed. Queueing each
// write behind the previous one makes completion order match
// tap order, so the final clipboard holds the last-tapped value.
let copyChain: Promise<unknown> = Promise.resolve();

export async function copyTextToClipboard(
  value: string,
  options?: { sensitiveClearMs?: number },
): Promise<boolean> {
  if (!value) return false;
  const run = copyChain.then(() => writeClipboard(value));
  // The chain itself never rejects, whatever one write does.
  copyChain = run.then(
    () => undefined,
    () => undefined,
  );
  if (!(await run)) return false;
  // Iter77: a successful copy replaces whatever the clipboard
  // held, so it settles the pending sensitive clear either
  // way - a sensitive copy schedules its own clear, any other
  // copy supersedes the one that was pending.
  if (
    options?.sensitiveClearMs !== undefined &&
    Number.isFinite(options.sensitiveClearMs) &&
    options.sensitiveClearMs > 0
  ) {
    scheduleSensitiveClear(value, options.sensitiveClearMs);
  } else if (options?.sensitiveClearMs !== undefined) {
    // A sensitive copy with no usable delay still must not
    // linger: clear on the default schedule the button names.
    scheduleSensitiveClear(value, 60_000);
  } else {
    cancelPendingSensitiveClear();
  }
  return true;
}
