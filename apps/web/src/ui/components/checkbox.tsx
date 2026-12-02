import * as React from "react"
import * as CheckboxPrimitive from "@radix-ui/react-checkbox"

import { cn } from "../lib/utils"
import { BawaIcon } from "./icons"

// Lane T (P1 UI/UX build, item 4): one checkbox size, 24x24px
// (was 16x16). The check glyph is 16px — the smallest BawaIcon size.
// Lane A (wobbly-cards): flat shape — 1px hairline border + uniform
// 8px radius.
// 1B-F06 (recorded exception, not a resize): the box is 24px, below
// the owner's 44px touch-target bar — a 44px checkbox would distort
// the control, and the box already meets the WCAG 2.2 AA 24px
// minimum. The EFFECTIVE target clears 44px at the call site:
// create-wallet pairs each risk checkbox with a real <label
// htmlFor> carrying min-h-11 (44px). A new call site must do the
// same — a bare 24px checkbox on its own is below the bar.
function Checkbox({
  className,
  ...props
}: React.ComponentProps<typeof CheckboxPrimitive.Root>) {
  return (
    <CheckboxPrimitive.Root
      data-slot="checkbox"
      className={cn(
        "peer size-6 shrink-0 rounded-flat-sm border border-ink bg-paper text-ink",
        "transition-colors data-[state=checked]:bg-coral",
        "disabled:cursor-not-allowed disabled:opacity-40",
        className
      )}
      {...props}
    >
      <CheckboxPrimitive.Indicator
        data-slot="checkbox-indicator"
        className="flex items-center justify-center text-ink transition-none"
      >
        <BawaIcon name="check" className="size-4" aria-hidden="true" />
      </CheckboxPrimitive.Indicator>
    </CheckboxPrimitive.Root>
  )
}

export { Checkbox }
