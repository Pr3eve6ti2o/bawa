// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { copyTextToClipboard } from './copy-text';

afterEach(() => {
  vi.restoreAllMocks();
  Object.defineProperty(navigator, 'clipboard', {
    value: undefined,
    configurable: true,
  });
});

describe('copyTextToClipboard (iter70)', () => {
  it('uses the async clipboard when it works', async () => {
    const writeText = vi.fn(async () => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    expect(await copyTextToClipboard('0xabc')).toBe(true);
    expect(writeText).toHaveBeenCalledWith('0xabc');
  });

  it('falls back to execCommand when the clipboard rejects', async () => {
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText: vi.fn(async () => {
          throw new Error('denied');
        }),
      },
      configurable: true,
    });
    const exec = vi.fn(() => true);
    document.execCommand = exec as typeof document.execCommand;
    expect(await copyTextToClipboard('0xabc')).toBe(true);
    expect(exec).toHaveBeenCalledWith('copy');
    // The temporary textarea never lingers in the page.
    expect(document.querySelector('textarea')).toBeNull();
  });

  it('reports failure honestly when both paths fail', async () => {
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText: vi.fn(async () => {
          throw new Error('denied');
        }),
      },
      configurable: true,
    });
    document.execCommand = (() => false) as typeof document.execCommand;
    expect(await copyTextToClipboard('0xabc')).toBe(false);
    expect(document.querySelector('textarea')).toBeNull();
  });
});
