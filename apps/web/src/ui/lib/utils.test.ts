// @vitest-environment node
// DA-139: cn() resolves conflicting Tailwind classes (the later class
// wins) — the plain-join behaviour, where stylesheet order decided
// silently, must not come back.
import { describe, expect, it } from 'vitest';

import { cn } from './utils';

describe('cn (DA-139)', () => {
  it('resolves a conflicting class in favour of the later one', () => {
    expect(cn('flex', 'contents')).toBe('contents');
    expect(cn('bg-coral', 'bg-paper')).toBe('bg-paper');
    expect(cn('px-2', 'px-4')).toBe('px-4');
  });

  it('keeps non-conflicting classes and falsy inputs', () => {
    expect(cn('flex', undefined, false, 'gap-2')).toBe('flex gap-2');
    expect(cn('text-base', { 'font-bold': true })).toBe(
      'text-base font-bold',
    );
  });
});
