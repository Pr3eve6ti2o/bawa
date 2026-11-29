import * as React from "react"
import { Slot, Slottable } from "@radix-ui/react-slot"
import { cva, type VariantProps } from "class-variance-authority"

import { cn } from "../lib/utils"

const badgeVariants = cva(
  // C-14: the text and border colours live in the variants, not the
  // shared base — cn() is a plain join, so a variant colour could not
  // override a base one. The destructive variant used to be identical
  // to default (both bg-coral); it is now the error colour on paper.
  "inline-flex w-fit shrink-0 items-center justify-center whitespace-nowrap rounded-flat-sm border font-medium transition-colors [&>svg]:pointer-events-none [&>svg]:shrink-0",
  {
    variants: {
      variant: {
        default: "border-ink bg-coral text-ink",
        secondary: "border-ink bg-paper text-ink",
        destructive: "border-error bg-error text-paper",
        outline: "border-ink bg-paper text-ink",
        primary: "border-ink bg-sun text-ink",
        // P3-B (style B): success/positive is the light-green tint,
        // not sun — success and warning were the same yellow. Ink
        // text on the tint is 12.41:1.
        success: "border-ink bg-success-surface text-ink",
        neutral: "border-ink bg-paper text-ink",
        positive: "border-ink bg-success-surface text-ink",
      },
      size: {
        sm: "gap-1 px-2 py-0.5 text-xs [&>svg]:size-4",
        md: "gap-1.5 px-3 py-1 text-sm [&>svg]:size-4",
        lg: "gap-2 px-4 py-1.5 text-base [&>svg]:size-5",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "md",
    },
  }
)

function Badge({
  className,
  variant = "default",
  size = "md",
  icon,
  asChild = false,
  children,
  ...props
}: React.ComponentProps<"span"> &
  VariantProps<typeof badgeVariants> & {
    icon?: React.ReactNode
    asChild?: boolean
  }) {
  const Comp = asChild ? Slot : "span"

  return (
    <Comp
      data-slot="badge"
      data-variant={variant}
      data-size={size}
      className={cn(badgeVariants({ variant, size }), className)}
      {...props}
    >
      {icon}
      <Slottable>{children}</Slottable>
    </Comp>
  )
}

export { Badge }
