import * as React from "react"
import { cva, type VariantProps } from "class-variance-authority"

import { cn } from "../lib/utils"

const alertVariants = cva(
  "relative grid w-full grid-cols-[0_1fr] items-start gap-y-0.5 rounded-flat-lg border bg-paper px-4 py-3 text-base text-ink has-[>svg]:grid-cols-[calc(var(--spacing)*4)_1fr] has-[>svg]:gap-x-3 [&>svg]:size-4 [&>svg]:translate-y-0.5",
  {
    variants: {
      variant: {
        default: "border-ink",
        // C-10: a destructive alert reads as an error, not body text —
        // the message is the error colour, as the standalone error
        // lines are. (.text-destructive is defined later than the
        // generated text-ink in globals.css, so it wins on the root;
        // AlertDescription inherits it — see below.)
        // S4: the destructive border is the error red, not bright
        // coral — coral on paper is 2.77:1, below the 3:1 non-text
        // bar; red #B42318 is 6.46:1. (The Card's destructive border
        // is the link token #C23A1D, 5.27:1 — the same fix, already
        // passing; this alert used the bright coral, not the link.)
        destructive: "border-error text-destructive [&>svg]:text-link",
      },
    },
    defaultVariants: {
      variant: "default",
    },
  }
)

// P3-A (style B): `flat` is the flat shape the recovery-phrase
// screens use — a 1px hairline border + uniform 12px radius via the
// .alert-flat utility (globals.css). It changes width + radius only,
// never the border colour, so the destructive variant keeps its
// red (border-error) border. P3-B: flat defaults to true — every Alert in the app
// is flat unless a call site opts out with flat={false}.
function Alert({
  className,
  variant = "default",
  flat = true,
  ...props
}: React.ComponentProps<"div"> & VariantProps<typeof alertVariants> & {
  /** Flat shape (P3-B default): 1px hairline border, uniform 12px radius. */
  flat?: boolean;
}) {
  // L-5: role="alert" is an assertive live region — it interrupts
  // whatever the user is doing. Only the destructive variant (a real
  // error) warrants that; an informational alert renders on page load
  // and must not announce itself as urgent. A caller that needs a
  // live role on an informational alert passes role explicitly
  // (props spread below wins).
  return (
    <div
      data-slot="alert"
      role={variant === "destructive" ? "alert" : undefined}
      className={cn(
        alertVariants({ variant }),
        flat ? "alert-flat" : undefined,
        className,
      )}
      {...props}
    />
  )
}

function AlertDescription({
  className,
  ...props
}: React.ComponentProps<"div">) {
  // C-10: no colour of its own — the description inherits the Alert's
  // (ink for informational, the error colour for destructive), so a
  // destructive message reads as an error.
  return (
    <div
      data-slot="alert-description"
      className={cn(
        "col-start-2 grid justify-items-start gap-1 text-base [&_p]:leading-6",
        className
      )}
      {...props}
    />
  )
}

export { Alert, AlertDescription }
