import { describe, expect, it } from 'vitest';
import { isDoubleTap } from './double-tap';

// Iter75: the second tap of a double-tap gesture must not
// confirm an armed two-tap action; deliberate taps and
// keyboard activation must.
describe('isDoubleTap', () => {
  it('flags the second and later taps of one gesture', () => {
    expect(isDoubleTap({ detail: 2 })).toBe(true);
    expect(isDoubleTap({ detail: 3 })).toBe(true);
  });

  it('passes a deliberate single tap', () => {
    expect(isDoubleTap({ detail: 1 })).toBe(false);
  });

  it('passes keyboard activation', () => {
    expect(isDoubleTap({ detail: 0 })).toBe(false);
  });
});
