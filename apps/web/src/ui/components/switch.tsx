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
//
// Lane 4A (Section 4, desktop shell): the hit area is 44px tall —
// the 48x28 track was under the 44px touch rule on all 95
// /networks toggles + Devnet + Auto-lock (Section 0 inventory).
// The root is the hit area (h-11) and the inner span is the visual
// track (still 48x28, same thumb travel); -my-2 keeps the layout
// height at 28px, so the 95-row Networks list does not grow a row.
// The checked fill lives on the track span via group-data (the
// Radix data-state is on the root, which carries `group`); the
// thumb keeps its own data-state translate, as before. `peer` is
// kept: Label's peer-disabled rule keys off it.
function Switch({
  className,
  ...props
}: React.ComponentProps<typeof SwitchPrimitive.Root>) {
  return (
    <SwitchPrimitive.Root
      data-slot="switch"
      className={cn(
        "group peer inline-flex h-11 w-12 shrink-0 -my-2 items-center justify-center",
        "disabled:cursor-not-allowed disabled:opacity-40",
        className
      )}
      {...props}
    >
      <span
        data-slot="switch-track"
        aria-hidden="true"
        className={cn(
          "pointer-events-none flex h-7 w-12 items-center rounded-flat-sm border border-ink bg-paper",
          // Batch 9: checked = success green (#177245, >5:1 on
          // paper). The old deep-coral track read as off/danger at
          // phone widths even with the thumb right; green + thumb
          // position now agree. Applies app-wide (Networks,
          // auto-lock, devnet) through this one component.
          "transition-colors group-data-[state=checked]:bg-success"
        )}
      >
        <SwitchPrimitive.Thumb
          data-slot="switch-thumb"
          className={cn(
            "pointer-events-none block size-[26px] shrink-0 rounded-flat-sm border border-ink bg-paper",
            "transition-transform data-[state=checked]:translate-x-5 data-[state=unchecked]:translate-x-0"
          )}
        />
      </span>
    </SwitchPrimitive.Root>
  )
}

export { Switch }
