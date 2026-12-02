// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { formatDollarAmount, parseDollarAmount } from './use-hero-ticker';

// 1B-F01: the useAnimatedHeroValue hook was deleted — <NumberTicker>
// owns the hero's one animation now. Only the parse / format helpers
// remain, and only they are tested here.
describe('hero ticker helpers (parseDollarAmount / formatDollarAmount)', () => {
  it('parses an exact dollar total and formats it back', () => {
    expect(parseDollarAmount('$62,683.00')).toBe(62683);
    expect(formatDollarAmount(62683)).toBe('$62,683.00');
    expect(formatDollarAmount(0)).toBe('$0.00');
    expect(formatDollarAmount(187.5)).toBe('$187.50');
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
