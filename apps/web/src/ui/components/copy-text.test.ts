// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  copyTextToClipboard,
  supersedePendingSensitiveClear,
} from './copy-text';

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

describe('copyTextToClipboard sensitive clear (iter77)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('a later ordinary copy supersedes the pending clear', async () => {
    const writeText = vi.fn(async () => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText,
        // Clipboard read is denied in the timer callback, so
        // the clear would be best-effort - and used to wipe
        // the address copied after the phrase.
        readText: async () => {
          throw new Error('denied');
        },
      },
      configurable: true,
    });
    expect(
      await copyTextToClipboard('seed words here', {
        sensitiveClearMs: 1000,
      }),
    ).toBe(true);
    expect(await copyTextToClipboard('0xAddress')).toBe(true);
    await vi.advanceTimersByTimeAsync(5000);
    expect(writeText).toHaveBeenCalledTimes(2);
    expect(writeText).not.toHaveBeenCalledWith('');
  });

  it('selection-copy supersedes the pending clear', async () => {
    const writeText = vi.fn(async () => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText,
        readText: async () => {
          throw new Error('denied');
        },
      },
      configurable: true,
    });
    expect(
      await copyTextToClipboard('seed words here', {
        sensitiveClearMs: 1000,
      }),
    ).toBe(true);
    supersedePendingSensitiveClear();
    await vi.advanceTimersByTimeAsync(5000);
    expect(writeText).toHaveBeenCalledTimes(1);
    expect(writeText).not.toHaveBeenCalledWith('');
  });

  it('clears through the fallback when the async clipboard is denied', async () => {
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText: vi.fn(async () => {
          throw new Error('denied');
        }),
        readText: async () => {
          throw new Error('denied');
        },
      },
      configurable: true,
    });
    const copied: string[] = [];
    document.execCommand = (() => {
      const area = document.querySelector('textarea');
      copied.push(area?.value ?? '');
      return true;
    }) as typeof document.execCommand;
    expect(
      await copyTextToClipboard('seed words here', {
        sensitiveClearMs: 1000,
      }),
    ).toBe(true);
    await vi.advanceTimersByTimeAsync(1000);
    // The secret went out by fallback and the clear followed
    // the same path; an empty fallback copy is a no-op, so
    // the clear writes a single space.
    expect(copied).toEqual(['seed words here', ' ']);
    expect(document.querySelector('textarea')).toBeNull();
  });

  it('clears on return when the wall clock passed the deadline', async () => {
    // Iter78: hidden-tab throttling and sleep delay the
    // bare timer; the secret must still go on return.
    const writeText = vi.fn(async () => undefined);
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText,
        readText: async () => {
          throw new Error('denied');
        },
      },
      configurable: true,
    });
    expect(
      await copyTextToClipboard('seed words here', {
        sensitiveClearMs: 1000,
      }),
    ).toBe(true);
    vi.setSystemTime(Date.now() + 120_000);
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.advanceTimersByTimeAsync(0);
    expect(writeText).toHaveBeenCalledWith('');
  });
});

describe('copyTextToClipboard sequencing (A29)', () => {
  it('last tap wins even when the first write is slow', async () => {
    const writes: string[] = [];
    let releaseFirst: (() => void) | null = null;
    const writeText = vi.fn((value: string) => {
      writes.push(value);
      if (value === 'stale-amount') {
        return new Promise<void>((resolve) => {
          releaseFirst = resolve;
        });
      }
      return Promise.resolve();
    });
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    const first = copyTextToClipboard('stale-amount');
    const second = copyTextToClipboard('fresh-address');
    // The second write must not start (and land) before the first.
    await Promise.resolve();
    expect(writes).toEqual(['stale-amount']);
    (releaseFirst as unknown as () => void)();
    expect(await first).toBe(true);
    expect(await second).toBe(true);
    expect(writes).toEqual(['stale-amount', 'fresh-address']);
  });
});
