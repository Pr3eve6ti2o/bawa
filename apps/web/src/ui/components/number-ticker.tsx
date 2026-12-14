// NumberTicker — Magic UI Number Ticker pattern (source: RESEARCH.md
// §12, magicui.design; MIT), re-implemented for Bawa's tokens: a dollar
// total that counts to its value on load and ticks to its new value when
// it changes, instead of appearing or flashing. The hero total and the
// Watch-only section total use it — both driven by the same target, so
// they paint the same figure (Deep Audit 4, E-F4 unification); numbers
// elsewhere stay static (Magic UI is animation-first;
// Bawa's style is polished and calm, so motion is spent on the numbers
// the screen is about).
//
// Behaviour:
// - Plain dollar amounts ("$62,683.00", with an optional " (Partial)"
//   suffix kept static) show their value on mount and tick to a new
//   value only when it changes — the hero total never flashes a false
//   $0.00 on load (DA-128a).
// - Anything else ("Unavailable", "Locked", the masked "••••••") renders
//   statically — a number that is not a number never animates.
// - prefers-reduced-motion is respected (ui-ux-pro-max pre-delivery
//   checklist, RESEARCH.md §1): reduced motion, or no matchMedia API at
//   all (jsdom, SSR), renders the final value immediately with no
//   animation. That also keeps the dashboard tests deterministic: they
//   assert the settled total, and in their environment the ticker is
//   already settled.
import { useLayoutEffect, useRef, useState } from 'react';

const DURATION_MS = 700;

// DA-128(b): exact integer cents, never a JS Number. The old
// parser accepted malformed grouping ("$1,2,3.00" parsed as 123.00)
// and used Number, which loses cent precision above 2^53. The
// grouping grammar below admits only canonical thousands separators.
// 1B-F07: shared with screens/use-hero-ticker.ts, which reuses this
// parse (and the formatter + reduced-motion check below) instead of
// keeping its own looser copies.
export function parseDollarAmount(text: string): bigint | null {
  const match = /^\$(\d{1,3}(?:,\d{3})*|\d+)\.(\d{2})$/.exec(text.trim());
  if (match === null) return null;
  const intPart = match[1];
  const fracPart = match[2];
  if (intPart === undefined || fracPart === undefined) return null;
  return BigInt(intPart.replace(/,/g, '')) * 100n + BigInt(fracPart);
}

export function formatDollarAmount(cents: bigint): string {
  const negative = cents < 0n;
  const abs = negative ? -cents : cents;
  const dollars = abs / 100n;
  const remainder = abs % 100n;
  const grouped = dollars.toString().replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${negative ? '-' : ''}$${grouped}.${remainder.toString().padStart(2, '0')}`;
}

export function prefersReducedMotion(): boolean {
  // 1B-F07: no matchMedia API at all (jsdom, SSR) renders the final
  // value immediately — shared with screens/use-hero-ticker.ts.
  if (typeof window === 'undefined') return true;
  if (typeof window.matchMedia !== 'function') return true;
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

export function NumberTicker({ text }: { text: string }) {
  // A trailing " (Partial)" stays outside the animated number.
  const suffix = text.endsWith(' (Partial)') ? ' (Partial)' : '';
  const numericPart = suffix === '' ? text : text.slice(0, -suffix.length);
  const target = parseDollarAmount(numericPart);
  // DA-128(a): the first paint is the value itself. previousRef and
  // displayed both start at the target, so the mount effect below
  // takes the already-settled branch and no count-up from $0.00
  // ever runs; a null target never uses these values.
  const previousRef = useRef<bigint>(target ?? 0n);
  const [displayed, setDisplayed] = useState<bigint>(target ?? 0n);
  // DA-128(c): the value on screen right now, so an interrupted
  // animation restarts from what the user sees, not from the target
  // the previous animation never reached.
  const displayedRef = useRef<bigint>(target ?? 0n);
  const setDisplayedBoth = (value: bigint): void => {
    displayedRef.current = value;
    setDisplayed(value);
  };

  // Deep Audit 4 (E-F4 unification, Option A): the effect is a
  // LAYOUT effect, not a passive one. A passive effect fires after
  // paint, so every target change took two commits (paint the stale
  // value, effect fires, paint the new value) — the hero perpetually
  // trailed the computed total by one commit during a load burst,
  // while the plain-text section total never lagged. A layout effect
  // flushes before paint, so a target change paints in the same
  // commit; both figures, driven by the same target through this
  // same ticker, now paint the same value at the same instant.
  useLayoutEffect(() => {
    if (target === null) return;
    if (prefersReducedMotion() || previousRef.current === target) {
      previousRef.current = target;
      setDisplayedBoth(target);
      return;
    }
    const from = previousRef.current;
    const start = performance.now();
    let frame = 0;
    const tick = (now: number) => {
      // Lane G3 (D08): the frame timestamp can predate the
      // performance.now() this effect captured — a frame that started
      // before the effect ran — so an unclamped progress went
      // negative, the easing went negative with it, and the hero
      // counted DOWN through negative dollars (-$85 growing to
      // -$2,036,531 on the watch-only dashboard while balances
      // landed), compounding on every restart from the displayed
      // value. Clamp to [0, 1]: a stale frame shows `from`.
      const progress = Math.min(
        Math.max((now - start) / DURATION_MS, 0),
        1,
      );
      // easeOutCubic: fast start, gentle landing.
      const eased = 1 - Math.pow(1 - progress, 3);
      const delta = target - from;
      // The delta is a Number only for the interpolation step; a
      // delta beyond the safe integer range jumps straight to the
      // target instead of animating through a rounded value.
      const current =
        delta > BigInt(Number.MAX_SAFE_INTEGER) ||
        delta < BigInt(-Number.MAX_SAFE_INTEGER)
          ? target
          : from + BigInt(Math.trunc(Number(delta) * eased));
      setDisplayedBoth(current);
      if (progress < 1) {
        frame = requestAnimationFrame(tick);
      } else {
        previousRef.current = target;
      }
    };
    frame = requestAnimationFrame(tick);
    return () => {
      cancelAnimationFrame(frame);
      // DA-128(c): restart from the displayed value, never from the
      // target this animation was heading for.
      previousRef.current = displayedRef.current;
    };
  }, [target]);

  if (target === null) {
    return <>{text}</>;
  }
  // Batch 10 a11y: assistive tech gets the settled figure, never an
  // intermediate animation frame.
  return (
    <span role="img" aria-label={text}>
      <span aria-hidden="true">
        {formatDollarAmount(displayed)}
        {suffix}
      </span>
    </span>
  );
}
