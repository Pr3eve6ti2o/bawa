import type { ComponentProps, ReactNode } from "react";

import { cn } from "../lib/utils";
import { BawaIcon } from "./icons";

type StepState = "pending" | "active" | "completed";

type StepCardProps = ComponentProps<"div"> & {
  icon: ReactNode;
  label: string;
  detail?: string;
  state?: StepState;
};

const stateClasses: Record<StepState, string> = {
  pending: "border-ink bg-paper",
  // S4: the active border is the deep coral, not bright coral —
  // bright coral on paper is 2.77:1, below the 3:1 UI bar for a state
  // indicator; deep coral #C23A1D is 5.27:1.
  active: "border-coral-deep bg-paper",
  completed: "border-ink bg-sun/20",
};

// P3-A (style B): StepCard is used ONLY by the Create flow
// (screens/create-wallet.tsx), so its flat treatment is the phrase
// screen's treatment — uniform 10px radius, 1px hairline border,
// and the yellow highlighter is off the active label (money and
// security copy must not look highlighted). State fills stay: sun
// tint for completed, coral border for active — the palette is kept.
function StepCard({
  icon,
  label,
  detail,
  state = "pending",
  className,
  ...props
}: StepCardProps) {
  return (
    <div
      {...props}
      data-slot="step-card"
      data-state={state}
      // DA-132: step state is conveyed to assistive tech, not only
      // visually — the active step is the current step, and every
      // step carries its state as text.
      aria-current={state === "active" ? "step" : undefined}
      className={cn(
        "flex items-start gap-3 rounded-flat border p-4 text-ink",
        stateClasses[state],
        className,
      )}
    >
      <div
        aria-hidden="true"
        className={cn(
          "flex size-10 shrink-0 items-center justify-center rounded-flat-sm border border-border text-ink [&_svg]:size-5",
          state === "completed" ? "bg-sun" : "bg-paper",
        )}
      >
        {state === "completed" ? (
          <BawaIcon
            name="check"
            aria-hidden="true"
            className="size-5 text-ink"
          />
        ) : (
          icon
        )}
      </div>
      {' '}
      <div className="min-w-0 flex-1">
        <p className="text-base font-bold text-ink">
          {label}
          <span className="sr-only">
            {state === "active"
              ? " (current step)"
              : state === "completed"
                ? " (completed)"
                : " (not started)"}
          </span>
        </p>
        {' '}
        {detail != null && (
          <p className="mt-1 text-base text-ink">{detail}</p>
        )}
      </div>
    </div>
  );
}

export { StepCard };
