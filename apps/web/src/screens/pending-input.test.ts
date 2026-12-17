import { describe, expect, it } from 'vitest';
import { extractSharedPayload } from './pending-input';

describe('extractSharedPayload (iter69)', () => {
  it('prefers a shared URL, then a link inside shared text', () => {
    expect(
      extractSharedPayload({ url: 'https://example.com/pay', text: 'hi' }),
    ).toBe('https://example.com/pay');
    expect(
      extractSharedPayload({
        text: 'Pay me here: https://pr3eve6ti2o.github.io/bawa/send?chain=eth&to=0x0000000000000000000000000000000000000000.',
      }),
    ).toBe(
      'https://pr3eve6ti2o.github.io/bawa/send?chain=eth&to=0x0000000000000000000000000000000000000000',
    );
  });

  it('finds a payment URI or an address inside a sentence', () => {
    expect(
      extractSharedPayload({ text: 'scan ethereum:0x0000000000000000000000000000000000000000?value=1 please' }),
    ).toBe('ethereum:0x0000000000000000000000000000000000000000?value=1');
    expect(
      extractSharedPayload({
        text: 'my address is 0x0000000000000000000000000000000000000000 thanks',
      }),
    ).toBe('0x0000000000000000000000000000000000000000');
  });

  it('passes a bare address through and rejects emptiness', () => {
    expect(extractSharedPayload({ text: '  bc1qexample  ' })).toBe(
      'bc1qexample',
    );
    expect(extractSharedPayload({})).toBeNull();
    expect(extractSharedPayload({ text: '   ' })).toBeNull();
  });
});
