import { useCallback, useEffect, useState } from 'react';

const HIDE_ZERO_KEY = 'bawa:hide-zero:v1';

function readHideZero(): boolean {
  try {
    return window.localStorage.getItem(HIDE_ZERO_KEY) === 'true';
  } catch {
    return false;
  }
}

/**
 * Hide-zero-balances preference, shared by the Dashboard and Assets
 * screens (Phase 4, 3B F9): hiding zeros on one screen carries to the
 * other, because both read and write the same stored preference.
 */
export function useHideZero(): [
  boolean,
  (next: boolean | ((current: boolean) => boolean)) => void,
] {
  const [hideZero, setHideZeroState] = useState<boolean>(() => readHideZero());
  const setHideZero = useCallback(
    (next: boolean | ((current: boolean) => boolean)) => {
      setHideZeroState((current) => {
        const value = typeof next === 'function' ? next(current) : next;
        try {
          window.localStorage.setItem(HIDE_ZERO_KEY, value ? 'true' : 'false');
        } catch {
          // Best effort: the in-memory value still applies this session.
        }
        return value;
      });
    },
    [],
  );
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === HIDE_ZERO_KEY) {
        setHideZeroState(event.newValue === 'true');
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);
  return [hideZero, setHideZero];
}
