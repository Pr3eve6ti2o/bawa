import { describe, expect, it } from 'vitest';
import { cleanDisplayText, firstDisplayCharacters, hasUnsafeDisplayText, readBoundedBodyJson, readBoundedBodyText } from './guards';

// Iter50: response bodies are read with a hard cap and never
// truncated into a parse.
describe('readBoundedBodyText / readBoundedBodyJson (Iter50)', () => {
  it('reads a small streamed body whole', async () => {
    const response = new Response('{"a":1}', { status: 200 });
    await expect(readBoundedBodyJson(response, 1024)).resolves.toEqual({
      a: 1,
    });
  });

  it('rejects an oversized streamed body instead of truncating it', async () => {
    const response = new Response('x'.repeat(5000), { status: 200 });
    await expect(readBoundedBodyText(response, 1024)).rejects.toThrow(
      'Reply too large',
    );
  });

  it('caps the text() fallback for non-streaming transports', async () => {
    const response = {
      text: async () => 'x'.repeat(5000),
    } as unknown as Response;
    await expect(readBoundedBodyText(response, 1024)).rejects.toThrow(
      'Reply too large',
    );
    const ok = { text: async () => 'small' } as unknown as Response;
    await expect(readBoundedBodyText(ok, 1024)).resolves.toBe('small');
  });

  it('caps the json() fallback by serialised size', async () => {
    const response = {
      json: async () => ({ blob: 'x'.repeat(5000) }),
    } as unknown as Response;
    await expect(readBoundedBodyJson(response, 1024)).rejects.toThrow(
      'Reply too large',
    );
    const ok = { json: async () => ({ a: 1 }) } as unknown as Response;
    await expect(readBoundedBodyJson(ok, 1024)).resolves.toEqual({ a: 1 });
  });
});

describe('cleanDisplayText (iter52)', () => {
  it('strips bidi, control and zero-width formatting to one line', () => {
    expect(cleanDisplayText('Alice\u202eecila\u200b\nAmount due: 0', 120)).toBe('Alice ecila Amount due: 0');
    expect(hasUnsafeDisplayText('a\u2066b')).toBe(true);
    expect(hasUnsafeDisplayText('plain')).toBe(false);
  });
  it('keeps right-to-left letters and joiners, caps length', () => {
    expect(cleanDisplayText('  \u0645\u0631\u062d\u0628\u0627  ', 120)).toBe('\u0645\u0631\u062d\u0628\u0627');
    expect(cleanDisplayText('a\u200db', 120)).toBe('a\u200db');
    expect(cleanDisplayText('x'.repeat(200), 10)).toBe('x'.repeat(10));
    expect(cleanDisplayText(42, 10)).toBe('');
    // Iter58: the cap never ends on half a surrogate pair.
    expect(cleanDisplayText('ab\u{1F600}cd', 3)).toBe('ab');
    expect(cleanDisplayText('ab\u{1F600}cd', 4)).toBe('ab\u{1F600}');
  });
});

describe('firstDisplayCharacters (iter58)', () => {
  it('keeps astral characters and combining marks whole', () => {
    expect(firstDisplayCharacters('\u{1F600} Shop', 1)).toBe('\u{1F600}');
    expect(firstDisplayCharacters('e\u0301clair', 1)).toBe('e\u0301');
    expect(firstDisplayCharacters('\u{10400}bc', 2)).toBe('\u{10400}b');
    expect(firstDisplayCharacters('', 1)).toBe('');
  });
});
