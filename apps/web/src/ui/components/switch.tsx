import * as React from "react"
import * as SwitchPrimitive from "@radix-ui/react-switch"

import { cn } from "../lib/utils"

// Lane T (P1 UI/UX build, item 4): one switch size, 48x28px track
// (was 32x20). Lane A (wobbly-cards): flat shape — 1px hairline
// border + uniform 8px radius. Thumb is 26px border-box, so it
// fills the 26px inner track height exactly (28 - 2x1px) and
// travels 20px when checked (46px inner width - 26px thumb),
// landing flush against the inner right edge. (The old comment's
// "20px + 2px border = 24px" assumed content-box; under border-box
// the old thumb measured 20px outer with 2px top/bottom gaps and a
// 4px shortfall on the right when checked.)
// 1B-F06 (recorded exception, not a resize): the track is 28px
// tall, below the owner's 44px touch-target bar — a 44px-tall
// switch would distort the control, and the track already clears
// the WCAG 2.2 AA 24px minimum. The EFFECTIVE target clears 44px
// at every call site instead: devnet-setting and auto-lock-setting
// pair the switch with a real <label htmlFor> carrying min-h-11
// (44px), and network-selection's whole row is the target (~48px:
// 32px logo + py-2) with an onClick that toggles. A new call site
// must do the same — a bare 28px switch on its own is below the bar.
function Switch({
  className,
  ...props
}: React.ComponentProps<typeof SwitchPrimitive.Root>) {
  return (
    <SwitchPrimitive.Root
      data-slot="switch"
      className={cn(
        "peer inline-flex h-7 w-12 shrink-0 items-center rounded-flat-sm border border-ink bg-paper",
        // S4: the checked track is the deep coral, not bright coral —
        // bright coral on paper is 2.77:1, below the 3:1 UI bar for a
        // state indicator; deep coral #C23A1D is 5.27:1. The thumb
        // position still marks the state as well.
        "transition-colors data-[state=checked]:bg-coral-deep data-[state=unchecked]:bg-paper",
        "disabled:cursor-not-allowed disabled:opacity-40",
        className
      )}
      {...props}
    >
      <SwitchPrimitive.Thumb
        data-slot="switch-thumb"
        className={cn(
          "pointer-events-none block size-[26px] shrink-0 rounded-flat-sm border border-ink bg-paper",
          "transition-transform data-[state=checked]:translate-x-5 data-[state=unchecked]:translate-x-0"
        )}
      />
    </SwitchPrimitive.Root>
  )
}

export { Switch }
