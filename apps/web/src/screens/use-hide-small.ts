import { useCallback, useEffect, useState } from 'react';

const HIDE_SMALL_KEY = 'bawa:hide-small:v1';

/** Small-balance threshold in fiat minor units (cents): under $1. */
export const SMALL_BALANCE_MINOR_UNITS = 100;

function readHideSmall(): boolean {
  try {
    return window.localStorage.getItem(HIDE_SMALL_KEY) === 'true';
  } catch {
    return false;
  }
}

/**
 * Hide-small-balances preference (Batch 5), shared by Home and the
 * Assets screen like useHideZero: one stored preference, both
 * surfaces. Default off — hiding funded rows is opt-in. Rows whose
 * value is unknown (loading, failed, no price) are never hidden by
 * this filter; see AssetRows.
 */
export function useHideSmall(): [
  boolean,
  (next: boolean | ((current: boolean) => boolean)) => void,
] {
  const [hideSmall, setHideSmallState] = useState<boolean>(() =>
    readHideSmall(),
  );
  const setHideSmall = useCallback(
    (next: boolean | ((current: boolean) => boolean)) => {
      setHideSmallState((current) => {
        const value = typeof next === 'function' ? next(current) : next;
        try {
          window.localStorage.setItem(HIDE_SMALL_KEY, value ? 'true' : 'false');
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
      if (event.key === HIDE_SMALL_KEY) {
        setHideSmallState(event.newValue === 'true');
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);
  return [hideSmall, setHideSmall];
}
