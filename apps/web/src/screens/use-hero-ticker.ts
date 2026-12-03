// Hero dollar-amount helpers (parse / format an exact "$1,234.56"
// total). The animation itself lives in <NumberTicker> (1B-F01):
// the old useAnimatedHeroValue hook counted the hero first and the
// ticker counted it again, so the hero settled at twice the intended
// time — the hook was deleted and the settled text goes straight to
// the ticker, which owns the one animation.

/**
 * Parse an exact "$1,234.56" hero string, or null for anything else
 * ("Unavailable", "$1,234.56 (Partial)", "Locked", "••••••"). Only an
 * exact dollar total is a value the ticker may count from or to.
 */
export function parseDollarAmount(text: string): number | null {
  const match = /^\$([\d,]+\.\d{2})$/.exec(text);
  if (match === null) return null;
  const value = Number(match[1]?.replace(/,/g, ''));
  return Number.isFinite(value) ? value : null;
}

/** Format exactly as the hero does: "$1,234.56". */
export function formatDollarAmount(value: number): string {
  return `$${value.toLocaleString('en-US', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}
