import { describe, expect, it } from 'vitest';
import { readBoundedBodyJson, readBoundedBodyText } from './guards';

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
