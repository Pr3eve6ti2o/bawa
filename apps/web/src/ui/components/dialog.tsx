import * as React from "react"
import { createPortal } from "react-dom"

import { cn } from "../lib/utils"
import { useOverlayBackToClose } from "./overlay-history"
import { BawaIcon } from "./icons"

// Minimal dialog (merge lane, bundle-size gate, 2026-11-24): replaces
// @radix-ui/react-dialog (stub-measured saving 26,572 bytes minified;
// the Radix tree pulled in remove-scroll, roving-focus,
// dismissable-layer, focus-scope and friends, all used only by this
// one dialog — the Add Token dialog). Same exports, same visuals,
// same open/close behaviour: Escape closes, clicking the overlay
// closes, focus is trapped while open and returned on close, body
// scroll is locked while open, and the content portals to
// document.body. The open animation classes still apply (data-state
// is "open" while rendered); there is no close animation — the dialog
// disappears at once instead of fading out over 200 ms.

type DialogContextValue = {
  open: boolean
  setOpen: (open: boolean) => void
  titleId: string
  descriptionId: string
}

const DialogContext = React.createContext<DialogContextValue | null>(null)

function useDialogContext(): DialogContextValue | null {
  return React.useContext(DialogContext)
}

function Dialog({
  open: openProp,
  defaultOpen = false,
  onOpenChange,
  children,
}: {
  open?: boolean
  defaultOpen?: boolean
  onOpenChange?: (open: boolean) => void
  children?: React.ReactNode
}) {
  const [uncontrolledOpen, setUncontrolledOpen] = React.useState(defaultOpen)
  const controlled = openProp !== undefined
  const open = controlled ? openProp : uncontrolledOpen
  const titleId = React.useId()
  const descriptionId = React.useId()
  const setOpen = React.useCallback(
    (next: boolean) => {
      if (!controlled) setUncontrolledOpen(next)
      onOpenChange?.(next)
    },
    [controlled, onOpenChange]
  )
  const value = React.useMemo(
    () => ({ open, setOpen, titleId, descriptionId }),
    [open, setOpen, titleId, descriptionId]
  )
  return <DialogContext.Provider value={value}>{children}</DialogContext.Provider>
}

function DialogOverlay({
  className,
  ...props
}: React.ComponentProps<"div">) {
  const ctx = useDialogContext()
  return (
    <div
      data-slot="dialog-overlay"
      data-state="open"
      aria-hidden="true"
      className={cn(
        "fixed inset-0 z-50 bg-ink/60 backdrop-blur-[2px]",
        "data-[state=open]:animate-in data-[state=closed]:animate-out",
        "data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0",
        className
      )}
      onClick={() => ctx?.setOpen(false)}
      {...props}
    />
  )
}

// DA-125: the trap's selector. [tabindex] was already here (the audit's
// claim it was missing was inaccurate at the tip); contenteditable and
// media controls were genuinely missing — a contenteditable field or a
// video with controls inside a dialog was untrappable.
// DA-125: the Trigger/Close/Overlay/Footer exports the hand-rolled
// replacement dropped, so callers hand-managed open state. Trigger
// and Close are plain buttons that open/close the dialog; Overlay is
// the existing overlay, now exported; Footer is the standard action
// row. No call site is converted here — the Add Token dialog's
// hand-managed state works and is tested — these exist so new
// callers do not have to hand-manage it again.
function DialogTrigger({
  className,
  onClick,
  ...props
}: React.ComponentProps<"button">) {
  const ctx = useDialogContext()
  return (
    <button
      type="button"
      data-slot="dialog-trigger"
      className={className}
      {...props}
      onClick={(event) => {
        onClick?.(event)
        ctx?.setOpen(true)
      }}
    />
  )
}

function DialogClose({
  className,
  onClick,
  ...props
}: React.ComponentProps<"button">) {
  const ctx = useDialogContext()
  return (
    <button
      type="button"
      data-slot="dialog-close"
      className={className}
      {...props}
      onClick={(event) => {
        onClick?.(event)
        ctx?.setOpen(false)
      }}
    />
  )
}

function DialogFooter({
  className,
  ...props
}: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="dialog-footer"
      className={cn(
        "flex flex-col-reverse gap-2 sm:flex-row sm:justify-end",
        className
      )}
      {...props}
    />
  )
}

export const FOCUSABLE_SELECTOR =
  'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"]), [contenteditable]:not([contenteditable="false"]), audio[controls], video[controls], summary'

// DA-125: is this element visible enough to trap? The old test was
// `offsetParent !== null`, which is false for every element that is
// itself position:fixed — the dialog's own content is fixed, so a
// fixed focusable inside it dropped out of the trap and the list
// could compute empty. A fixed element is visible and tabbable, so
// it counts; an element with no offsetParent that is not fixed and
// not the active element stays excluded (display:none subtree).
export function isTrapFocusable(el: HTMLElement): boolean {
  if (el === document.activeElement) return true;
  if (el.offsetParent !== null) return true;
  return getComputedStyle(el).position === 'fixed';
}

// DA-125: while any dialog is open the app behind it is inert —
// unfocusable and invisible to assistive tech. The portal lives in
// document.body, outside #root, so inerting #root never traps the
// dialog itself. A counter, not a boolean, so two stacked dialogs
// restore the background only when the last one closes.
let backgroundInertDepth = 0;

function applyBackgroundInert(): () => void {
  const root = document.getElementById('root');
  if (root === null) return () => {};
  if (backgroundInertDepth === 0) root.setAttribute('inert', '');
  backgroundInertDepth += 1;
  let released = false;
  return () => {
    if (released) return;
    released = true;
    backgroundInertDepth -= 1;
    if (backgroundInertDepth === 0) root.removeAttribute('inert');
  };
}

function DialogContent({
  className,
  children,
  showCloseButton = true,
  ...props
}: React.ComponentProps<"div"> & {
  showCloseButton?: boolean
}) {
  const ctx = useDialogContext()
  const contentRef = React.useRef<HTMLDivElement | null>(null)
  // Iter74: Back closes the dialog instead of leaving the route
  // underneath it (see overlay-history).
  useOverlayBackToClose(ctx?.open ?? false, () => ctx?.setOpen(false))

  React.useEffect(() => {
    if (!ctx?.open) return
    const content = contentRef.current
    if (!content) return
    const previouslyFocused = document.activeElement as HTMLElement | null
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = "hidden"
    const releaseInert = applyBackgroundInert()
    content.focus()
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.stopPropagation()
        ctx.setOpen(false)
        return
      }
      if (event.key !== "Tab") return
      const focusable = Array.from(content.querySelectorAll(FOCUSABLE_SELECTOR)).filter(
        (el) => isTrapFocusable(el as HTMLElement),
      ) as HTMLElement[]
      if (focusable.length === 0) return
      const first = focusable[0]
      const last = focusable[focusable.length - 1]
      if (first === undefined || last === undefined) return
      // Batch 10 a11y: focus starts on the dialog container itself
      // (tabIndex -1, outside the focusable list) — Tab/Shift+Tab
      // from there must enter the trap, not leave it.
      if (document.activeElement === content) {
        event.preventDefault()
        ;(event.shiftKey ? last : first).focus()
      } else if (event.shiftKey && document.activeElement === first) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault()
        first.focus()
      }
    }
    document.addEventListener("keydown", onKeyDown, true)
    return () => {
      releaseInert()
      document.removeEventListener("keydown", onKeyDown, true)
      document.body.style.overflow = previousOverflow
      if (previouslyFocused && document.contains(previouslyFocused)) {
        previouslyFocused.focus()
      }
    }
  }, [ctx?.open])

  if (!ctx?.open) return null
  return createPortal(
    <>
      <DialogOverlay />
      <div
        ref={contentRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={ctx.titleId}
        aria-describedby={ctx.descriptionId}
        data-slot="dialog-content"
        data-state="open"
        tabIndex={-1}
        className={cn(
          // Lane A (mobile overflow, 2026-11-28): two guards the Add
          // Token dialog needed. (1) grid-cols-[minmax(0,1fr)]: the
          // single implicit `auto` column let a grid item's min-content
          // (the search-result rows: long token name + Verified badge
          // on one nowrap line) stretch the dialog to 617 px in a
          // 390 px viewport — the fixed box stayed 358 px, so every
          // child overflowed right and the Use buttons were
          // unreachable. A 0-minimum track caps items at the box.
          // (2) max-h + overflow-y-auto: with results the dialog is
          // ~970 px tall, so a centred dialog cut its title off the
          // top of a phone with no way to scroll to it (body scroll
          // is locked while open). The dialog now scrolls itself.
          "fixed top-[50%] left-[50%] z-50 grid w-full max-w-[calc(100%-2rem)] grid-cols-[minmax(0,1fr)] max-h-[calc(100dvh-2rem)] overflow-y-auto overscroll-contain translate-x-[-50%] translate-y-[-50%] gap-4 p-6 sm:max-w-lg",
          "rounded-flat-lg border border-ink bg-paper text-ink",
          "duration-200 data-[state=open]:animate-in data-[state=closed]:animate-out",
          "data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0",
          "data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95",
          className
        )}
        {...props}
      >
        {children}
        {showCloseButton && (
          <button
            type="button"
            data-slot="dialog-close"
            className="absolute top-4 right-4 inline-flex size-11 items-center justify-center rounded-flat-sm text-ink transition-colors hover:bg-sun disabled:pointer-events-none [&_svg]:pointer-events-none [&_svg]:shrink-0"
            onClick={() => ctx.setOpen(false)}
          >
            <BawaIcon name="close" className="size-4" aria-hidden="true" />
            <span className="sr-only">Close</span>
          </button>
        )}
      </div>
    </>,
    document.body
  )
}

function DialogHeader({
  className,
  ...props
}: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="dialog-header"
      className={cn(
        "flex flex-col gap-2 text-center sm:text-left",
        className
      )}
      {...props}
    />
  )
}

function DialogTitle({
  className,
  ...props
}: React.ComponentProps<"h2">) {
  const ctx = useDialogContext()
  return (
    <h2
      id={ctx?.titleId}
      data-slot="dialog-title"
      className={cn(
        // S4: Inter, not Baloo 2 — dialog titles are functional
        // headings on money/security screens (see the type-scale note
        // in globals.css); the QR templates own the display face.
        "font-sans text-xl font-semibold leading-7 text-ink",
        className
      )}
      {...props}
    />
  )
}

function DialogDescription({
  className,
  ...props
}: React.ComponentProps<"p">) {
  const ctx = useDialogContext()
  return (
    <p
      id={ctx?.descriptionId}
      data-slot="dialog-description"
      className={cn("text-base text-ink", className)}
      {...props}
    />
  )
}

export {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogOverlay,
  DialogTitle,
  DialogTrigger,
}
