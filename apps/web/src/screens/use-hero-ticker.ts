// Hero dollar-amount helpers (parse / format an exact "$1,234.56"
// total). The animation itself lives in <NumberTicker> (1B-F01):
// the old useAnimatedHeroValue hook counted the hero first and the
// ticker counted it again, so the hero settled at twice the intended
// time — the hook was deleted and the settled text goes straight to
// the ticker, which owns the one animation.
// 1B-F07: the strict parse and the exact-cents formatter are shared
// with the ui NumberTicker (DA-128b) instead of re-implemented here.
// The old local parse accepted malformed grouping ("$1,2,3.00") and
// used Number, which loses cent precision above 2^53. One
// implementation, one default.
export { formatDollarAmount, parseDollarAmount } from '../ui/components/number-ticker';
