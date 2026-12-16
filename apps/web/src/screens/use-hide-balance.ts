import { useCallback, useEffect, useRef, useState } from 'react';

export const HIDE_BALANCE_KEY =
  'bawa:hide-balance:v1';
const KEY = 'bawa:hide-balance:v1';
function readValue(): boolean {
  try {
    return globalThis.localStorage?.getItem(KEY) === '1';
  } catch {
    return false;
  }
}

/**
 * Hide-balance preference (the dashboard eye toggle), shared by
 * Home, Assets and activity rows; syncs across tabs (iter23).
 * Iter27: a change that cannot be stored is refused with a plain
 * not-saved error (third return value) and the state is left
 * unchanged, so this tab, other tabs and a reload agree — the
 * auto-lock/devnet pattern from iter26.
 */
export function useHideBalance(): [
  boolean,
  (next: boolean | ((current: boolean) => boolean)) => void,
  string,
] {
  const [value, setValueState] = useState<boolean>(() => readValue());
  const [error, setError] = useState('');
  const valueRef = useRef(value);
  const setValue = useCallback(
    (next: boolean | ((current: boolean) => boolean)) => {
      const nextValue =
        typeof next === 'function' ? next(valueRef.current) : next;
      try {
        window.localStorage.setItem(KEY, nextValue ? '1' : '0');
      } catch {
        setError('Not saved — storage is full or blocked on this device.');
        return;
      }
      setError('');
      valueRef.current = nextValue;
      setValueState(nextValue);
    },
    [],
  );
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === KEY) {
        const nextValue = readValue();
        valueRef.current = nextValue;
        setValueState(nextValue);
        setError('');
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);
  return [value, setValue, error];
}
