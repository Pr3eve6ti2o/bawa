import * as React from "react"

// Iter74: the browser Back button decided where you land, not what
// closes. Every modal surface (the More sheet, Dialog, the wallet
// switcher, the swap token picker) closed on Escape, backdrop tap
// and its Close button, but Back popped the route underneath: open
// More on Receive, press Back, and you were on Home with the sheet
// gone; open the swap token picker and Back left Swap entirely.
// On a phone Back is the primary "close this" gesture, so a modal
// now owns one history entry while it is open: opening pushes a
// same-URL entry carrying the overlay id, Back pops that entry and
// closes the overlay in place, and closing through the UI consumes
// the entry with history.back() so no dead stop is left behind.
// Navigating away with an overlay open (a link inside the sheet)
// leaves its entry below the new route; Back then lands once on
// the page the overlay was opened from, which is where Back would
// have gone anyway. Forward after a Back-close is a same-page
// stop and never reopens the overlay.

type OverlayEntry = {
  id: number
  close: () => void
}

const stack: OverlayEntry[] = []
let nextId = 1
let listening = false

function currentOverlayId(): number {
  const state = window.history.state as { bawaOverlay?: unknown } | null
  return typeof state?.bawaOverlay === "number" ? state.bawaOverlay : 0
}

function onPopState() {
  const landedId = currentOverlayId()
  // Close every overlay whose entry sits above the one Back landed
  // on. Entries are removed before closing so the UI-close cleanup
  // below knows the entry was already consumed by Back and does
  // not call history.back() a second time.
  while (stack.length > 0) {
    const top = stack[stack.length - 1]
    if (top === undefined || top.id <= landedId) break
    stack.pop()
    top.close()
  }
}

function ensureListener() {
  if (listening) return
  listening = true
  window.addEventListener("popstate", onPopState)
}

/**
 * While `open` is true, the browser Back button closes this overlay
 * instead of leaving the route underneath it. `onBackClose` runs
 * only for a Back-close, so callers can return focus the same way
 * their Escape path does; UI closes keep their existing handlers.
 */
export function useOverlayBackToClose(
  open: boolean,
  onBackClose: () => void
): void {
  const closeRef = React.useRef(onBackClose)
  closeRef.current = onBackClose

  React.useEffect(() => {
    if (!open) return undefined
    ensureListener()
    const entry: OverlayEntry = {
      id: nextId,
      close: () => closeRef.current(),
    }
    nextId += 1
    stack.push(entry)
    const previousState = window.history.state as Record<
      string,
      unknown
    > | null
    window.history.pushState(
      { ...(previousState ?? {}), bawaOverlay: entry.id },
      ""
    )
    return () => {
      const index = stack.indexOf(entry)
      if (index === -1) return // Back already consumed this entry.
      stack.splice(index, 1)
      // Closed through the UI (or unmounted) while our entry is
      // still current: consume it so Back does not stop on a
      // same-page entry with nothing open. If a navigation already
      // pushed a new entry above ours, leave history alone.
      if (currentOverlayId() === entry.id) {
        window.history.back()
      }
    }
  }, [open])
}
