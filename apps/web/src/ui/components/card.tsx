import * as React from "react"

import { cn } from "../lib/utils"

// Lane C (token-verify programme): Card takes its overridable surface
// as props — radius, tone, borderTone — and emits exactly one class
// per property. Call sites must use the props, not a conflicting
// className. (DA-139: tailwind-merge is restored, so cn() would
// resolve a conflict — but the one-class-per-property shape stays.)
// Lane T (P1, item 3): the old
// size="sm" and padding="sm" props are deleted — one card padding
// (16px mobile / 24px desktop, all round) and one inner gap (12px).
// 1B-F05: that padding lives ONLY on the Card. CardHeader and
// CardContent used to add px-4 desktop:px-6 on top, giving a 32px
// mobile / 48px desktop inset; they add no horizontal padding now.
// (The old CardHeader padding="none" prop went with it — no call
// site used it, and a header inside a Card never needs its own
// padding.)
// P3-A (style B): radius="flat" + borderWidth="hairline" is the flat
// card the recovery-phrase screens use (uniform 12px radius, 1px
// hairline border). P3-B: flat + hairline is now the DEFAULT for
// every Card in the app — the wobbly radius + 2px ink border stay
// available as radius="bawa" / borderWidth="thick" for the QR card
// and the Welcome illustration, which own them. The radius="xl"
// branch is removed (follow-up lane): zero call sites remained.
function Card({
  className,
  radius = "flat",
  tone = "paper",
  borderTone = "ink",
  borderWidth = "hairline",
  ...props
}: React.ComponentProps<"div"> & {
  /** Corner radius: "flat" is the default (uniform 12px, P3-B style B); "bawa" is the wobbly radius (QR card / Welcome only). */
  radius?: "bawa" | "flat"
  /** Surface: "paper" is the default; "card" matches the theme card surface. */
  tone?: "paper" | "card"
  /** Border colour: "ink" is the default; "border" is the muted border; "destructive" is the delete-zone border, rendered in the link token (#C23A1D, 5.27:1 on paper) — the bright coral at 40% opacity was a faint peach far below the 3:1 non-text bar, and even full-strength coral is only 2.77:1 (same fix as the destructive icon, F4). */
  borderTone?: "ink" | "border" | "destructive"
  /** Border width: "hairline" is the 1px border (P3-B default); "thick" is the 2px ink border (QR card / Welcome only). */
  borderWidth?: "thick" | "hairline"
}) {
  return (
    <div
      data-slot="card"
      className={cn(
        "group/card flex flex-col gap-3",
        borderWidth === "hairline" ? "border" : "border-2",
        radius === "flat" ? "rounded-flat-lg" : "rounded-bawa",
        tone === "card" ? "bg-card text-foreground" : "bg-paper text-ink",
        borderTone === "border"
          ? "border-border"
          : borderTone === "destructive"
            ? "border-link"
            : "border-ink",
        // Lane T (P1, item 3): one card padding — 16px mobile,
        // 24px desktop, all round. The py-6-only default (no
        // horizontal padding) and the p-3 sm variant are retired.
        "p-4 desktop:p-6",
        className
      )}
      {...props}
    />
  )
}

function CardHeader({
  className,
  gap = "sm",
  ...props
}: React.ComponentProps<"div"> & {
  /** Row gap: "sm" is gap-2; "md" is gap-3. */
  gap?: "sm" | "md"
}) {
  return (
    <div
      data-slot="card-header"
      className={cn(
        "@container/card-header grid auto-rows-min grid-rows-[auto_auto] items-start [.border-b]:pb-6",
        gap === "md" ? "gap-3" : "gap-2",
        className
      )}
      {...props}
    />
  )
}

// L-4: a card title is a section heading, so it renders as an h2
// — the div left every section heading out of the heading outline.
// The visual style is unchanged: the text-base/leading-6 utilities
// here override the base h2 size in globals.css, as they did on the
// div. S4: the face is Inter (font-sans), not Baloo 2 — section
// headings on money screens are financial, not comic; Baloo 2 stays
// only on the Welcome hero and the QR templates.
function CardTitle({ className, ...props }: React.ComponentProps<"h2">) {
  return (
    <h2
      data-slot="card-title"
      className={cn(
        "font-sans text-base font-semibold leading-6 text-ink",
        className
      )}
      {...props}
    />
  )
}

function CardDescription({
  className,
  ...props
}: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="card-description"
      className={cn("text-base leading-6 text-ink", className)}
      {...props}
    />
  )
}

function CardContent({ className, ...props }: React.ComponentProps<"div">) {
  // 1B-F05: no padding of its own — the Card is the one layer.
  return <div data-slot="card-content" className={className} {...props} />
}

export {
  Card,
  CardHeader,
  CardTitle,
  CardDescription,
  CardContent,
}
