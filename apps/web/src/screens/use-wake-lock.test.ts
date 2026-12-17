import { afterEach, describe, expect, it, vi } from 'vitest';
import { requestScreenWakeLock } from './use-wake-lock';

describe('requestScreenWakeLock (iter69)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('returns null where the API is absent', async () => {
    vi.stubGlobal('navigator', {});
    await expect(requestScreenWakeLock()).resolves.toBeNull();
  });

  it('returns null when the browser refuses', async () => {
    vi.stubGlobal('navigator', {
      wakeLock: { request: async () => { throw new Error('denied'); } },
    });
    await expect(requestScreenWakeLock()).resolves.toBeNull();
  });

  it('returns the sentinel when granted', async () => {
    const sentinel = { release: async () => undefined };
    vi.stubGlobal('navigator', {
      wakeLock: { request: async () => sentinel },
    });
    await expect(requestScreenWakeLock()).resolves.toBe(sentinel);
  });
});
