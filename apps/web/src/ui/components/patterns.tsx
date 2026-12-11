import * as React from "react";

import { cn } from "../lib/utils";
import { Button } from "./button";
import { Card } from "./card";
import { CopyButton } from "./copy-button";
import { Input } from "./input";
import { Label } from "./label";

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
        "inline-flex min-h-6 items-center rounded-full border px-2 text-xs font-semibold leading-4",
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
  retryLabel = "Try again",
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

  function onKeyDown(event: React.KeyboardEvent, index: number) {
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
      className={cn("inline-flex max-w-full rounded-full border border-border bg-paper p-1", className)}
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
            disabled={option.disabled}
            onClick={() => onChange(option.value)}
            onKeyDown={(event) => onKeyDown(event, index)}
            className={cn(
              "min-h-11 shrink-0 rounded-full px-4 text-sm font-semibold text-ink transition-colors disabled:cursor-not-allowed disabled:opacity-40",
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
        aria-label={`${label}: ${value}`}
        className="min-w-0 flex-1 truncate rounded-flat-sm border border-border bg-paper px-3 py-2.5 font-mono text-sm leading-5 text-ink"
      >
        {middleTruncate(value)}
      </code>
      <CopyButton value={value} label={copyLabel ?? `Copy ${label.toLowerCase()}`} />
    </div>
  );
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
  const describedBy = [hint ? `${id}-hint` : null, error ? `${id}-error` : null]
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
