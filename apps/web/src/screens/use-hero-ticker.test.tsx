// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { formatDollarAmount, parseDollarAmount } from './use-hero-ticker';

// 1B-F01: the useAnimatedHeroValue hook was deleted — <NumberTicker>
// owns the hero's one animation now. Only the parse / format helpers
// remain, and only they are tested here.
describe('hero ticker helpers (parseDollarAmount / formatDollarAmount)', () => {
  it('parses an exact dollar total and formats it back', () => {
    // 1B-F07: exact integer cents (bigint) — the shared
    // NumberTicker parse, not a Number.
    expect(parseDollarAmount('$62,683.00')).toBe(6268300n);
    expect(formatDollarAmount(6268300n)).toBe('$62,683.00');
    expect(formatDollarAmount(0n)).toBe('$0.00');
    expect(formatDollarAmount(18750n)).toBe('$187.50');
  });

  it('rejects malformed grouping and keeps exact cents above 2^53', () => {
    expect(parseDollarAmount('$1,2,3.00')).toBeNull();
    expect(parseDollarAmount('$12,34.00')).toBeNull();
    const huge = parseDollarAmount('$9,007,199,254,740,992.00');
    expect(huge).toBe(900719925474099200n);
    expect(formatDollarAmount(huge!)).toBe('$9,007,199,254,740,992.00');
  });

  it('rejects anything that is not an exact dollar total', () => {
    expect(parseDollarAmount('$62,683.00 (Partial)')).toBeNull();
    expect(parseDollarAmount('Unavailable')).toBeNull();
    expect(parseDollarAmount('Locked')).toBeNull();
    expect(parseDollarAmount('••••••')).toBeNull();
    expect(parseDollarAmount('')).toBeNull();
    expect(parseDollarAmount('$62,683')).toBeNull();
  });
});
