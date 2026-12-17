// toast.tsx — minimal toast store (Lane C, token-verify programme).
//
// The store started as a one-toast replacement ('Watch-only wallet
// added.', from import-wallet.tsx), so the 32 KB sonner library was
// replaced with this ~1 KB store + the Toaster in sonner.tsx. It now
// also serves the transaction-lifecycle toasts (Lane P2-B below), so
// "exactly one toast" no longer holds. Same behaviour for the original
// call site: a toast appears top-right and dismisses itself after 4
// seconds (sonner's default duration). The API mirrors the sonner
// surface the app used (toast(), toast.success/error/info/warning(),
// toast.dismiss()) so call sites do not change.
//
// Lane P2-B (M4): the transaction lifecycle needs more than a
// fire-and-forget message — one toast per transaction, updated in
// place across its stages, with an explorer link and per-stage
// auto-dismiss times. The store gains exactly that, and nothing
// else: an optional action link and duration per toast, update(id)
// that rewrites a toast in place (resetting its timer), and
// dismiss(id) for one toast. push() without options behaves exactly
// as before, so the existing call site is untouched.
import { useSyncExternalStore } from 'react';
import { cleanDisplayText } from './display-text';
import { hasUnsafeUrlChars, isSafeHttpsUrl } from './safe-url';

export type ToastKind = 'success' | 'error' | 'info' | 'warning' | 'normal';

export type ToastAction = {
  label: string;
  href: string;
};

export type ToastItem = {
  id: number;
  message: string;
  kind: ToastKind;
  action?: ToastAction;
  /** Auto-dismiss delay in ms. 0 means the toast stays until dismissed or updated. */
  durationMs: number;
};

export type ToastOptions = {
  action?: ToastAction;
  /** Auto-dismiss delay in ms. Defaults to 4000 (sonner's default). 0 stays. */
  durationMs?: number;
};

/** Auto-dismiss delay in ms (sonner's default). */
const TOAST_DURATION_MS = 4000;

/** DA-129: the store is capped — past this many toasts the oldest
    is dismissed when a new one arrives, so a retry storm cannot
    stack unbounded toasts. */
const MAX_TOASTS = 5;

/**
 * DA-129: an action link is rendered as a real <a>, so its href is
 * validated at the store boundary — only http(s) and same-site
 * relative paths. A `javascript:` (or any other scheme) from a future
 * caller is dropped with the action, never rendered.
 */
export function isSafeToastActionHref(href: string): boolean {
  // Iter51: bound the href before URL-parsing or rendering it.
  // Iter53: a single-slash check alone is not same-site — a
  // backslash resolves as a slash, so /\evil.example is
  // protocol-relative. Reject unsafe characters, resolve
  // relative hrefs against a dummy origin, and require
  // absolute hrefs to be https with no credentials (the only
  // caller passes an explorer URL).
  if (href.length > 2_048 || hasUnsafeUrlChars(href)) return false;
  if (href.startsWith('/')) {
    try {
      return new URL(href, 'https://bawa.invalid').origin === 'https://bawa.invalid';
    } catch {
      return false;
    }
  }
  return isSafeHttpsUrl(href);
}

function sanitizeAction(
  action: ToastAction | undefined,
): ToastAction | undefined {
  if (action === undefined) return undefined;
  if (!isSafeToastActionHref(action.href)) return undefined;
  // Iter51: bound the rendered label at the store boundary.
  // Iter52: provider text can carry bidi/control characters.
  return { ...action, label: cleanDisplayText(action.label, 80) };
}

/** Iter51: bound the retained/rendered message and duration. */
function boundMessage(message: string): string {
  // Iter60: slicing the capped text to 511 split a surrogate
  // pair at the boundary (a replacement glyph), and when the
  // cleaner had already shortened the text below 512 the
  // truncation lost its ellipsis and read as the whole
  // message. Compare against the uncapped cleaned text and
  // never end on half a pair.
  const full = cleanDisplayText(message, 8192);
  if (full.length <= 512) return full;
  const sliced = full.slice(0, 511);
  const last = sliced.charCodeAt(sliced.length - 1);
  const whole =
    last >= 0xd800 && last <= 0xdbff ? sliced.slice(0, -1) : sliced;
  return `${whole.trimEnd()}…`;
}

function boundDuration(durationMs: number): number {
  if (durationMs === 0) return 0;
  if (!Number.isFinite(durationMs) || durationMs < 0) return TOAST_DURATION_MS;
  return Math.min(durationMs, 600_000);
}

let nextId = 1;
let items: ToastItem[] = [];
const listeners = new Set<() => void>();
const timers = new Map<number, ReturnType<typeof setTimeout>>();

function emit(): void {
  listeners.forEach((listener) => listener());
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function clearTimer(id: number): void {
  const timer = timers.get(id);
  if (timer !== undefined) {
    clearTimeout(timer);
    timers.delete(id);
  }
}

function scheduleDismiss(id: number, durationMs: number): void {
  clearTimer(id);
  if (durationMs <= 0) return;
  timers.set(
    id,
    setTimeout(() => {
      timers.delete(id);
      items = items.filter((item) => item.id !== id);
      emit();
    }, durationMs),
  );
}

function push(kind: ToastKind, rawMessage: string, options?: ToastOptions): number {
  const message = boundMessage(rawMessage);
  const action = sanitizeAction(options?.action);
  // DA-129: identical toasts coalesce — a retry storm re-fires the
  // same toast (and restarts its timer) instead of stacking it.
  const existing = items.find(
    (item) =>
      item.kind === kind &&
      item.message === message &&
      item.action?.href === action?.href,
  );
  if (existing !== undefined) {
    scheduleDismiss(existing.id, existing.durationMs);
    return existing.id;
  }
  const id = nextId++;
  const durationMs = boundDuration(options?.durationMs ?? TOAST_DURATION_MS);
  items = [
    ...items,
    {
      id,
      message,
      kind,
      action,
      durationMs,
    },
  ];
  // DA-129: cap — dismiss the oldest when a new toast arrives past
  // the cap.
  while (items.length > MAX_TOASTS) {
    const oldest = items[0];
    if (oldest === undefined) break;
    clearTimer(oldest.id);
    items = items.slice(1);
  }
  emit();
  scheduleDismiss(id, durationMs);
  return id;
}

/** Rewrite a toast in place — same id, new stage — and restart its timer. */
function update(
  id: number,
  patch: {
    message?: string;
    kind?: ToastKind;
    action?: ToastAction | null;
    durationMs?: number;
  },
): void {
  const existing = items.find((item) => item.id === id);
  if (existing === undefined) return;
  const durationMs = boundDuration(patch.durationMs ?? existing.durationMs);
  items = items.map((item) =>
    item.id === id
      ? {
          ...item,
          message: patch.message === undefined ? item.message : boundMessage(patch.message),
          kind: patch.kind ?? item.kind,
          action:
            patch.action === undefined
              ? item.action
              : sanitizeAction(patch.action ?? undefined),
          durationMs,
        }
      : item,
  );
  emit();
  scheduleDismiss(id, durationMs);
}

function dismiss(id?: number): void {
  if (id === undefined) {
    for (const timer of timers.values()) clearTimeout(timer);
    timers.clear();
    items = [];
  } else {
    clearTimer(id);
    items = items.filter((item) => item.id !== id);
  }
  emit();
}

/** True while the toast is still on screen — the lifecycle poll stops when it is not. */
function exists(id: number): boolean {
  return items.some((item) => item.id === id);
}

export const toast = Object.assign(
  (message: string, options?: ToastOptions): number => push('normal', message, options),
  {
    success: (message: string, options?: ToastOptions): number =>
      push('success', message, options),
    error: (message: string, options?: ToastOptions): number =>
      push('error', message, options),
    info: (message: string, options?: ToastOptions): number =>
      push('info', message, options),
    warning: (message: string, options?: ToastOptions): number =>
      push('warning', message, options),
    update,
    dismiss,
    exists,
  },
);

/** The live toast list, for the Toaster component. */
export function useToasts(): ToastItem[] {
  return useSyncExternalStore(subscribe, () => items);
}
