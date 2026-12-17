// Iter70: the vault and settings live in localStorage, which the
// browser may evict under storage pressure (and Safari evicts
// script-writable storage for sites that are neither installed
// nor visited). Nothing asked for persistent storage, so a user
// who treated the device copy as the wallet could lose it
// without warning; only the recovery phrase restores it.
// Request persistence once after unlock (Firefox may prompt, so
// never on every unlock), offer a manual request in Security
// settings, and never claim protection the browser did not grant.

export type StoragePersistenceStatus =
  | 'protected'
  | 'not-protected'
  | 'unknown';

export const STORAGE_PERSIST_ASKED_KEY = 'bawa-storage-persist-asked:v1';

interface StorageManagerLike {
  persisted?: () => Promise<boolean>;
  persist?: () => Promise<boolean>;
}

function defaultManager(): StorageManagerLike | null {
  try {
    return typeof navigator !== 'undefined' && navigator.storage
      ? navigator.storage
      : null;
  } catch {
    return null;
  }
}

export async function readStoragePersistence(
  manager: StorageManagerLike | null = defaultManager(),
): Promise<StoragePersistenceStatus> {
  if (!manager || typeof manager.persisted !== 'function') return 'unknown';
  try {
    return (await manager.persisted()) ? 'protected' : 'not-protected';
  } catch {
    return 'unknown';
  }
}

/** Manual request (Security settings button): always attempts. */
export async function requestStoragePersistence(
  manager: StorageManagerLike | null = defaultManager(),
): Promise<StoragePersistenceStatus> {
  if (!manager || typeof manager.persist !== 'function') return 'unknown';
  try {
    if (typeof manager.persisted === 'function' && (await manager.persisted())) {
      return 'protected';
    }
    return (await manager.persist()) ? 'protected' : 'not-protected';
  } catch {
    return 'unknown';
  }
}

/**
 * Automatic request after unlock: at most once per browser
 * profile, so a browser that prompts (Firefox) is not asked on
 * every unlock. The asked flag lives in the same evictable
 * storage; if it is evicted with everything else, asking again
 * after a restore is correct.
 */
export async function requestStoragePersistenceOnce(
  manager: StorageManagerLike | null = defaultManager(),
  flagStorage: Pick<Storage, 'getItem' | 'setItem'> | null = (() => {
    try {
      return typeof window !== 'undefined' ? window.localStorage : null;
    } catch {
      return null;
    }
  })(),
): Promise<StoragePersistenceStatus> {
  const current = await readStoragePersistence(manager);
  if (current !== 'not-protected') return current;
  try {
    if (flagStorage?.getItem(STORAGE_PERSIST_ASKED_KEY) === '1') {
      return current;
    }
    flagStorage?.setItem(STORAGE_PERSIST_ASKED_KEY, '1');
  } catch {
    // Flag storage blocked: still ask once this session.
  }
  return requestStoragePersistence(manager);
}
