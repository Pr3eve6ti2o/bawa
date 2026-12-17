import * as React from "react";

import { cn } from "../lib/utils";
import { Button } from "./button";
import { Card } from "./card";
import { CopyButton } from "./copy-button";
import { supersedePendingSensitiveClear } from "./copy-text";
import { Input } from "./input";
import { Label } from "./label";
import { capsLockState } from "./keyboard";
import { useHideOnLeave } from "./use-hide-on-leave";

/**
 * Shared screen patterns for the UI upgrade.
 *
 * These primitives deliberately keep copy short: a title, at most one
 * supporting line, and the action. Safety facts belong in that one
 * line or in the confirmation that guards the action, not repeated
 * in paragraphs around every control.
 */

export function PageHeader({
  title,
  description,
  action,
  className,
}: {
  title: string;
  description?: string;
  action?: React.ReactNode;
  className?: string;
}) {
  return (
    <header className={cn("flex items-start justify-between gap-4", className)}>
      <div className="min-w-0 space-y-1">
        <h1 className="text-2xl font-bold leading-8 text-ink">{title}</h1>
        {description ? (
          <p className="max-w-2xl text-sm leading-5 text-muted-foreground">{description}</p>
        ) : null}
      </div>
      {action ? <div className="shrink-0">{action}</div> : null}
    </header>
  );
}

export function SettingsSection({
  title,
  description,
  children,
  tone = "default",
  className,
}: {
  title: string;
  description?: string;
  children: React.ReactNode;
  tone?: "default" | "danger";
  className?: string;
}) {
  return (
    <Card
      borderTone={tone === "danger" ? "destructive" : "border"}
      className={cn("gap-0 p-0 desktop:p-0", className)}
    >
      <div className="space-y-1 px-4 pb-2 pt-4 desktop:px-6 desktop:pt-6">
        <h2 className="text-base font-semibold leading-6 text-ink">{title}</h2>
        {description ? (
          <p className="text-sm leading-5 text-muted-foreground">{description}</p>
        ) : null}
      </div>
      <div className="divide-y divide-border px-4 desktop:px-6">{children}</div>
    </Card>
  );
}

export function SettingsRow({
  title,
  description,
  status,
  children,
  className,
}: {
  title: string;
  description?: string;
  status?: React.ReactNode;
  children?: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={cn("flex min-h-16 flex-wrap items-center gap-x-4 gap-y-3 py-4", className)}>
      <div className="min-w-0 flex-1 basis-56 space-y-0.5">
        <div className="flex flex-wrap items-center gap-2">
          <p className="text-base font-medium leading-6 text-ink">{title}</p>
          {status}
        </div>
        {description ? (
          <p className="text-sm leading-5 text-muted-foreground">{description}</p>
        ) : null}
      </div>
      {children ? <div className="flex shrink-0 flex-wrap items-center gap-2">{children}</div> : null}
    </div>
  );
}

export function StatusChip({
  tone = "neutral",
  children,
}: {
  tone?: "neutral" | "success" | "warning" | "danger";
  children: React.ReactNode;
}) {
  return (
    <span
      className={cn(
        "inline-flex min-h-7 items-center rounded-full border px-2.5 text-sm font-semibold leading-5",
        tone === "success" && "border-success bg-success-surface text-success-text",
        tone === "warning" && "border-ink bg-sun text-ink",
        tone === "danger" && "border-link bg-paper text-link",
        tone === "neutral" && "border-border bg-paper text-muted-foreground",
      )}
    >
      {children}
    </span>
  );
}

export function EmptyState({
  title,
  description,
  action,
  className,
}: {
  title: string;
  description?: string;
  action?: React.ReactNode;
  className?: string;
}) {
  return (
    <div
      className={cn(
        "flex flex-col items-center gap-2 rounded-flat-lg border border-border bg-paper px-4 py-8 text-center",
        className,
      )}
    >
      <p className="text-base font-semibold leading-6 text-ink">{title}</p>
      {description ? (
        <p className="max-w-md text-sm leading-5 text-muted-foreground">{description}</p>
      ) : null}
      {action ? <div className="pt-2">{action}</div> : null}
    </div>
  );
}

export function ErrorState({
  title = "Something went wrong",
  description,
  onRetry,
  retryLabel = "Retry",
  className,
}: {
  title?: string;
  description?: string;
  onRetry?: () => void;
  retryLabel?: string;
  className?: string;
}) {
  return (
    <div
      role="alert"
      className={cn(
        "flex flex-col items-start gap-2 rounded-flat-lg border border-link bg-paper px-4 py-4",
        className,
      )}
    >
      <p className="text-base font-semibold leading-6 text-ink">{title}</p>
      {description ? <p className="text-sm leading-5 text-muted-foreground">{description}</p> : null}
      {onRetry ? (
        <Button variant="secondary" onClick={onRetry}>
          {retryLabel}
        </Button>
      ) : null}
    </div>
  );
}

export type SegmentedOption<T extends string> = {
  value: T;
  label: string;
  disabled?: boolean;
};

export function SegmentedControl<T extends string>({
  ariaLabel,
  options,
  value,
  onChange,
  className,
}: {
  ariaLabel: string;
  options: readonly SegmentedOption<T>[];
  value: T;
  onChange: (value: T) => void;
  className?: string;
}) {
  const refs = React.useRef<Array<HTMLButtonElement | null>>([]);
  // Iter71: the arrow-key pattern implies one tab stop. Every
  // segment used to be tabbable, so Tokens/NFTs/Activity each
  // took a Tab unlike the chart interval group, which roves.
  // The selected option (or the first enabled one) is the stop.
  const selectedIndex = options.findIndex(
    (option) => option.value === value && !option.disabled,
  );
  const tabbableIndex =
    selectedIndex >= 0
      ? selectedIndex
      : options.findIndex((option) => !option.disabled);

  function onKeyDown(event: React.KeyboardEvent, index: number) {
    // Batch 10 a11y: Home/End jump to the first/last enabled option,
    // completing the arrow-key pattern.
    if (event.key === "Home" || event.key === "End") {
      event.preventDefault();
      const order =
        event.key === "Home"
          ? options.map((_, i) => i)
          : options.map((_, i) => options.length - 1 - i);
      for (const next of order) {
        const option = options[next];
        if (option && !option.disabled) {
          onChange(option.value);
          refs.current[next]?.focus();
          return;
        }
      }
      return;
    }
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault();
    const step = event.key === "ArrowRight" ? 1 : -1;
    for (let offset = 1; offset <= options.length; offset += 1) {
      const next = (index + step * offset + options.length) % options.length;
      const option = options[next];
      if (option && !option.disabled) {
        onChange(option.value);
        refs.current[next]?.focus();
        return;
      }
    }
  }

  return (
    <div
      role="group"
      aria-label={ariaLabel}
      // Iter16: wrap instead of overflowing at 200% text scaling —
      // shrink-0 segments pushed Activity off a 412 px screen.
      className={cn("inline-flex max-w-full flex-wrap rounded-full border border-border bg-paper p-1", className)}
    >
      {options.map((option, index) => {
        const selected = option.value === value;
        return (
          <button
            key={option.value}
            ref={(node) => {
              refs.current[index] = node;
            }}
            type="button"
            aria-pressed={selected}
            tabIndex={index === tabbableIndex ? 0 : -1}
            disabled={option.disabled}
            onClick={() => onChange(option.value)}
            onKeyDown={(event) => onKeyDown(event, index)}
            className={cn(
              "min-h-11 min-w-0 rounded-full px-4 text-sm font-semibold text-ink transition-colors disabled:cursor-not-allowed disabled:opacity-40",
              selected ? "bg-sun" : "bg-transparent hover:bg-paper",
            )}
          >
            {option.label}
          </button>
        );
      })}
    </div>
  );
}

/**
 * Iter72: a shortened value must never be what selection-copy
 * puts on the clipboard. Selecting the hero address copied
 * "0x2F2A…dCad" — ellipsis and all — while the full value sat in
 * a hover-only title touch users never see. Any element showing
 * a shortened form of a copyable value carries this handler, so
 * copy puts the whole value on the clipboard instead.
 */
export function copyFullValue(value: string) {
  return (event: React.ClipboardEvent) => {
    event.preventDefault();
    event.clipboardData.setData("text/plain", value);
    // Iter77: selection-copy replaces the clipboard just as a
    // Copy button does, so it supersedes a pending sensitive
    // clear instead of being wiped by it a minute later.
    supersedePendingSensitiveClear();
  };
}

export function middleTruncate(value: string, head = 10, tail = 8): string {
  if (value.length <= head + tail + 1) return value;
  return `${value.slice(0, head)}…${value.slice(-tail)}`;
}

export function AddressField({
  value,
  label = "Address",
  copyLabel,
  className,
}: {
  value: string;
  label?: string;
  copyLabel?: string;
  className?: string;
}) {
  return (
    <div className={cn("flex min-w-0 items-center gap-2", className)}>
      <code
        title={value}
        onCopy={copyFullValue(value)}
        className="min-w-0 flex-1 truncate rounded-flat-sm border border-border bg-paper px-3 py-2.5 font-mono text-sm leading-5 text-ink"
      >
        {/* Batch 10 a11y: aria-label on <code> is not reliably
            announced; the full value is real (sr-only) text and the
            truncated form is visual only. */}
        <span aria-hidden="true" className="print:hidden">{middleTruncate(value)}</span>
        <span className="sr-only bawa-print-full">{`${label}: ${value}`}</span>
      </code>
      <CopyButton value={value} label={copyLabel ?? `Copy ${label.toLowerCase()}`} />
    </div>
  );
}

/**
 * Iter71: Caps Lock warning state for a password field. No
 * field read getModifierState, so unlocking or setting a
 * password with Caps Lock on read as a wrong password, or set
 * one the user cannot reproduce. The hint clears on blur and
 * as soon as a key event reports Caps Lock off.
 */
export function useCapsLockWarning() {
  const [capsLock, setCapsLock] = React.useState(false);
  const onKeyEvent = React.useCallback(
    (event: React.KeyboardEvent<HTMLInputElement>) => {
      const state = capsLockState(event);
      if (state !== null) setCapsLock(state);
    },
    [],
  );
  const onBlur = React.useCallback(() => setCapsLock(false), []);
  return { capsLock, onKeyEvent, onBlur };
}

export function PasswordField({
  id,
  label,
  error,
  hint,
  className,
  ...props
}: Omit<React.ComponentProps<"input">, "type" | "height" | "width"> & {
  id: string;
  label: string;
  error?: string;
  hint?: string;
}) {
  const [visible, setVisible] = React.useState(false);
  // Iter79: leaving re-masks a shown password; the typed
  // value stays, only the showing ends.
  useHideOnLeave(visible, () => setVisible(false));
  const caps = useCapsLockWarning();
  // Batch 10 a11y: merge a caller-supplied aria-describedby instead
  // of overwriting it, and never reference the hint id while an
  // error replaces the hint (dangling IDREF).
  const describedBy = [
    props["aria-describedby"],
    caps.capsLock ? `${id}-caps-lock` : null,
    hint && !error ? `${id}-hint` : null,
    error ? `${id}-error` : null,
  ]
    .filter(Boolean)
    .join(" ");

  return (
    <div className={cn("space-y-2", className)}>
      <Label htmlFor={id}>{label}</Label>
      <div className="flex gap-2">
        <Input
          {...props}
          id={id}
          type={visible ? "text" : "password"}
          onKeyDown={(event) => {
            caps.onKeyEvent(event);
            props.onKeyDown?.(event);
          }}
          onKeyUp={(event) => {
            caps.onKeyEvent(event);
            props.onKeyUp?.(event);
          }}
          onBlur={(event) => {
            caps.onBlur();
            props.onBlur?.(event);
          }}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy || undefined}
        />
        <Button
          variant="secondary"
          aria-pressed={visible}
          aria-label={visible ? `Hide ${label.toLowerCase()}` : `Show ${label.toLowerCase()}`}
          onClick={() => setVisible((current) => !current)}
        >
          {visible ? "Hide" : "Show"}
        </Button>
      </div>
      {caps.capsLock ? (
        <p
          id={`${id}-caps-lock`}
          role="status"
          className="text-sm font-medium leading-5 text-ink"
        >
          Caps Lock is on.
        </p>
      ) : null}
      {hint && !error ? (
        <p id={`${id}-hint`} className="text-sm leading-5 text-muted-foreground">
          {hint}
        </p>
      ) : null}
      {error ? (
        <p id={`${id}-error`} role="alert" className="text-sm font-medium leading-5 text-error-text">
          {error}
        </p>
      ) : null}
    </div>
  );
}

export function StatusLine({
  tone = "neutral",
  children,
  className,
}: {
  tone?: "neutral" | "success" | "warning" | "danger";
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <p
      role={tone === "danger" ? "alert" : "status"}
      className={cn(
        "text-sm leading-5",
        tone === "success" && "text-success-text",
        tone === "warning" && "font-medium text-ink",
        tone === "danger" && "font-medium text-error-text",
        tone === "neutral" && "text-muted-foreground",
        className,
      )}
    >
      {children}
    </p>
  );
}

export function Stepper({
  steps,
  current,
  ariaLabel,
  className,
}: {
  steps: readonly string[];
  /** 1-based index of the active step. */
  current: number;
  ariaLabel: string;
  className?: string;
}) {
  const clamped = Math.min(Math.max(current, 1), steps.length);
  return (
    <div className={className}>
      <ol
        aria-label={ariaLabel}
        className="grid gap-2"
        style={{ gridTemplateColumns: `repeat(${steps.length}, minmax(0, 1fr))` }}
      >
        {steps.map((label, index) => {
          const step = index + 1;
          const state = step < clamped ? "done" : step === clamped ? "current" : "todo";
          return (
            <li
              key={label}
              aria-current={state === "current" ? "step" : undefined}
              className="flex min-w-0 flex-col items-center gap-1.5 text-center"
            >
              <span
                aria-hidden="true"
                className={cn(
                  "flex size-9 shrink-0 items-center justify-center rounded-full border text-sm font-semibold",
                  state === "done" && "border-border bg-sun text-ink",
                  state === "current" && "border-ink bg-coral text-ink",
                  state === "todo" && "border-border bg-paper text-muted-foreground",
                )}
              >
                {state === "done" ? "✓" : step}
              </span>
              <span
                className={cn(
                  "text-sm leading-5",
                  state === "current"
                    ? "font-semibold text-ink"
                    : "text-muted-foreground",
                )}
              >
                {label}
              </span>
            </li>
          );
        })}
      </ol>
      {/* Text diet: circles + labels already encode progress; the
          bar was a third visual encoding. Semantics stay for AT. */}
      <div
        role="progressbar"
        aria-label={`${ariaLabel}: step ${clamped} of ${steps.length}, ${steps[clamped - 1]}`}
        aria-valuemin={1}
        aria-valuemax={steps.length}
        aria-valuenow={clamped}
        className="sr-only"
      />
    </div>
  );
}

export function Disclosure({
  title,
  children,
  className,
}: {
  title: string;
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <details className={cn("rounded-flat-lg border border-border bg-paper px-4", className)}>
      <summary className="flex min-h-11 cursor-pointer items-center text-sm font-semibold text-ink">
        {title}
      </summary>
      <div className="space-y-3 pb-4">{children}</div>
    </details>
  );
}
