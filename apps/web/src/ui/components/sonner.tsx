// sonner.tsx — minimal Toaster (Lane C, token-verify programme).
//
// Replaces the sonner <Toaster> with a rendering of the toast store in
// ./toast. The visuals are the same as the sonner configuration this
// file carried: top-right, flat 12px radius, 1 px ink border, paper
// background, ink text, no shadow (P3-B flattened the old wobbly
// radius + 2 px border); success toasts use the light-green surface
// with a green border, error toasts the red border, warning toasts
// keep the sun background. Only the enter animation is gone (toasts
// appear at once); the auto-dismiss timing (4 s) and the placement
// are unchanged.
//
// Lane G7: the toaster no longer sits at top-4. The desktop header
// is 72 px tall and the NetworkModePill inside it spans y 14–58, so
// a toast at top-4 (y 16) covered the pill and left its top 2 px
// peeking above the toast — the faint sliver G1/G2 recorded at
// 1280 px. The toaster now starts below the header: 72 px header +
// 16 px gap, plus the safe-area inset so a notched phone's taller
// mobile header is cleared too. The toast still overlays page
// content while it is up (that is what a toast does); it just never
// covers the header chrome anymore.
//
// Lane P2-B (M4): a toast can carry an action link (the lifecycle
// toast's "View on Explorer →") and a dismiss button — the submitted
// stage stays on screen until the transaction confirms, so the user
// must be able to close it by hand. The message keeps its line breaks
// (the submitted stage shows the hash under its title).
import { cn } from '../lib/utils'
import { toast, useToasts, type ToastKind } from './toast'

const KIND_CLASSES: Record<ToastKind, string> = {
  success: 'border-success bg-success-surface text-ink',
  warning: 'border-ink bg-sun text-ink',
  error: 'border-error bg-paper text-ink',
  info: 'border-ink bg-paper text-ink',
  normal: 'border-ink bg-paper text-ink',
}

function Toaster({ className }: { className?: string }) {
  const toasts = useToasts()
  // Batch 10 a11y: the aria-live region stays mounted while empty —
  // a live region inserted together with its first message is
  // missed by some screen readers. pointer-events-none on the
  // (always-present) container, auto on each toast.
  return (
    <div
      data-slot="toaster"
      aria-live="polite"
      className={cn(
        'toaster group pointer-events-none fixed right-4 top-[calc(env(safe-area-inset-top,0px)+5.5rem)] z-[100] flex w-[calc(100vw-2rem)] max-w-sm flex-col gap-2',
        className,
      )}
    >
      {toasts.map((item) => (
        <div
          key={item.id}
          // DA-129: errors assert — role="alert" is implicitly
          // aria-live="assertive", so an error interrupts assistive
          // tech instead of queueing behind the polite region.
          // Everything else stays role="status" (polite).
          role={item.kind === 'error' ? 'alert' : 'status'}
          className={cn(
            'toast pointer-events-auto rounded-flat-lg border px-4 py-3 text-base shadow-none',
            KIND_CLASSES[item.kind],
          )}
        >
          <div className="flex items-start justify-between gap-3">
            <p className="min-w-0 whitespace-pre-line break-words">{item.message}</p>
            <button
              type="button"
              aria-label="Dismiss notification"
              onClick={() => toast.dismiss(item.id)}
              // V-7: a 44 px hit area. The transaction-lifecycle
              // toasts stay on screen until dismissed, so this tiny
              // "×" used to be the only way to clear one.
              className="flex min-h-11 min-w-11 shrink-0 items-center justify-center rounded-flat-sm text-base font-bold leading-none hover:bg-panel-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
            >
              ×
            </button>
          </div>
          {item.action && (
            <a
              href={item.action.href}
              target="_blank"
              rel="noopener noreferrer"
              className="mt-2 inline-block break-all font-medium text-link underline underline-offset-4 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
            >
              {item.action.label}
            {/* Iter65: a new-tab link did not say so. */}
            <span className="sr-only"> (opens in a new tab)</span>
            </a>
          )}
        </div>
      ))}
    </div>
  )
}

export { Toaster }
