import { describe, expect, it, vi } from 'vitest';
import {
  readStoragePersistence,
  requestStoragePersistence,
  requestStoragePersistenceOnce,
  STORAGE_PERSIST_ASKED_KEY,
} from './storage-persistence';

function flagStorage(initial: Record<string, string> = {}) {
  const map = new Map(Object.entries(initial));
  return {
    getItem: (key: string) => map.get(key) ?? null,
    setItem: (key: string, value: string) => void map.set(key, value),
    map,
  };
}

describe('storage persistence (iter70)', () => {
  it('reports unknown without the API', async () => {
    expect(await readStoragePersistence(null)).toBe('unknown');
    expect(await requestStoragePersistence(null)).toBe('unknown');
    expect(await readStoragePersistence({})).toBe('unknown');
  });

  it('reads protected and not-protected honestly', async () => {
    expect(
      await readStoragePersistence({ persisted: async () => true }),
    ).toBe('protected');
    expect(
      await readStoragePersistence({ persisted: async () => false }),
    ).toBe('not-protected');
    expect(
      await readStoragePersistence({
        persisted: async () => {
          throw new Error('blocked');
        },
      }),
    ).toBe('unknown');
  });

  it('manual request reports the browser verdict', async () => {
    const granted = {
      persisted: async () => false,
      persist: vi.fn(async () => true),
    };
    expect(await requestStoragePersistence(granted)).toBe('protected');
    const refused = {
      persisted: async () => false,
      persist: vi.fn(async () => false),
    };
    expect(await requestStoragePersistence(refused)).toBe('not-protected');
  });

  it('automatic request asks at most once per profile', async () => {
    const manager = {
      persisted: async () => false,
      persist: vi.fn(async () => false),
    };
    const flags = flagStorage();
    expect(await requestStoragePersistenceOnce(manager, flags)).toBe(
      'not-protected',
    );
    expect(manager.persist).toHaveBeenCalledTimes(1);
    expect(flags.map.get(STORAGE_PERSIST_ASKED_KEY)).toBe('1');
    expect(await requestStoragePersistenceOnce(manager, flags)).toBe(
      'not-protected',
    );
    expect(manager.persist).toHaveBeenCalledTimes(1);
  });

  it('automatic request skips when already protected', async () => {
    const manager = {
      persisted: async () => true,
      persist: vi.fn(async () => true),
    };
    expect(
      await requestStoragePersistenceOnce(manager, flagStorage()),
    ).toBe('protected');
    expect(manager.persist).not.toHaveBeenCalled();
  });
});
