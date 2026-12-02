import { useEffect, useRef, useState } from 'react';
// 1B-F07: the strict parse, the exact-cents formatter and the
// reduced-motion check are shared with the ui NumberTicker
// (DA-128b) instead of re-implemented here. The old local parse
// accepted malformed grouping ("$1,2,3.00") and used Number, which
// loses cent precision above 2^53; the old reduced-motion check
// returned false with no matchMedia API while NumberTicker returns
// true. One implementation, one default.
import {
  formatDollarAmount,
  parseDollarAmount,
  prefersReducedMotion,
} from '../ui/components/number-ticker';

const TICKER_MS = 600;

/**
 * Magic UI Number Ticker pattern, honest variant (Lane J): the hero
 * total counts between two settled dollar values instead of jumping.
 * It NEVER counts from $0.00 — on first load, and whenever either side
 * is not an exact dollar amount (Unavailable, Partial, Locked, masked),
 * the new value renders immediately, because there is no real previous
 * value to count from. Reduced motion also renders immediately
 * (ui-ux-pro-max pre-delivery checklist). The count runs on
 * requestAnimationFrame for 600 ms, ease-out, and is cancelled when the
 * target changes again or the screen unmounts.
 */
export function useAnimatedHeroValue(target: string): string {
  const [shown, setShown] = useState(target);
  const previousRef = useRef(target);

  useEffect(() => {
    const previous = previousRef.current;
    previousRef.current = target;
    if (previous === target) return;
    const from = parseDollarAmount(previous);
    const to = parseDollarAmount(target);
    if (from === null || to === null || prefersReducedMotion()) {
      setShown(target);
      return;
    }
    let frame = 0;
    let start: number | null = null;
    const step = (now: number) => {
      if (start === null) start = now;
      const progress = Math.min(1, (now - start) / TICKER_MS);
      const eased = 1 - Math.pow(1 - progress, 3);
      const delta = to - from;
      // The delta is a Number only for the interpolation step; a
      // delta beyond the safe integer range jumps straight to the
      // target instead of animating through a rounded value.
      const current =
        delta > BigInt(Number.MAX_SAFE_INTEGER) ||
        delta < BigInt(-Number.MAX_SAFE_INTEGER)
          ? to
          : from + BigInt(Math.trunc(Number(delta) * eased));
      setShown(formatDollarAmount(current));
      if (progress < 1) {
        frame = requestAnimationFrame(step);
      }
    };
    frame = requestAnimationFrame(step);
    return () => {
      cancelAnimationFrame(frame);
    };
  }, [target]);

  return shown;
}
