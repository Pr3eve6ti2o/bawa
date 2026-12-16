import { useCallback, useEffect, useState } from 'react';

export const HIDE_BALANCE_KEY = 'bawa:hide-balance:v1';

function readHideBalance(): boolean {
  try {
    return globalThis.localStorage?.getItem(HIDE_BALANCE_KEY) === '1';
  } catch {
    return false;
  }
}

/**
 * Hide-balance preference (the dashboard eye toggle), shared by
 * Home, Assets and activity rows. Iter23: it syncs across tabs
 * like hide-zero/hide-small already did — hiding the balance in
 * one tab left every other tab showing the total (verified live),
 * which defeats a privacy control.
 */
export function useHideBalance(): [
  boolean,
  (next: boolean | ((current: boolean) => boolean)) => void,
] {
  const [hideBalance, setHideBalanceState] =
    useState<boolean>(() => readHideBalance());
  const setHideBalance = useCallback(
    (next: boolean | ((current: boolean) => boolean)) => {
      setHideBalanceState((current) => {
        const value = typeof next === 'function' ? next(current) : next;
        try {
          globalThis.localStorage?.setItem(
            HIDE_BALANCE_KEY,
            value ? '1' : '0',
          );
        } catch {
          // Persistence is best-effort; the toggle still works in memory.
        }
        return value;
      });
    },
    [],
  );
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === HIDE_BALANCE_KEY) {
        setHideBalanceState(event.newValue === '1');
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);
  return [hideBalance, setHideBalance];
}
