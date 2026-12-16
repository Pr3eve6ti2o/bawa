import { useCallback, useEffect, useRef, useState } from 'react';

const KEY = 'bawa:hide-zero:v1';
function readValue(): boolean {
  try {
    // Hide-zero defaults ON; a stored 'false' still wins.
    const stored = window.localStorage.getItem(KEY);
    return stored === null ? true : stored === 'true';
  } catch {
    return true;
  }
}

/**
 * Hide-zero-balances preference, shared by Home and Assets:
 * one stored preference, both surfaces.
 * Iter27: a change that cannot be stored is refused with a plain
 * not-saved error (third return value) and the state is left
 * unchanged, so this tab, other tabs and a reload agree — the
 * auto-lock/devnet pattern from iter26.
 */
export function useHideZero(): [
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
        window.localStorage.setItem(KEY, nextValue ? 'true' : 'false');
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
