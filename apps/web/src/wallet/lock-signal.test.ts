import { describe, expect, it } from 'vitest';
import {
  LOCK_SIGNAL_KEY,
  broadcastManualLock,
  broadcastVaultChange,
  isLockSignalKey,
} from './lock-signal';

describe('lock signal', () => {
  it('writes a changing value under the signal key', () => {
    const seen: Array<[string, string]> = [];
    const storage = {
      setItem: (k: string, v: string) => {
        seen.push([k, v]);
      },
    };
    broadcastManualLock(storage, 1000, 0.5);
    broadcastManualLock(storage, 1000, 0.25);
    expect(seen).toEqual([
      [LOCK_SIGNAL_KEY, '1000:0.5'],
      [LOCK_SIGNAL_KEY, '1000:0.25'],
    ]);
  });

  it('swallows storage failures', () => {
    const storage = {
      setItem: () => {
        throw new Error('quota');
      },
    };
    expect(() => broadcastManualLock(storage, 1, 1)).not.toThrow();
  });

  it('vault-change broadcast uses the same signal key (iter22)', () => {
    const seen: Array<[string, string]> = [];
    broadcastVaultChange(
      {
        setItem: (k: string, v: string) => {
          seen.push([k, v]);
        },
      },
      2000,
      0.75,
    );
    expect(seen).toEqual([[LOCK_SIGNAL_KEY, '2000:0.75']]);
  });

  it('recognises only the signal key', () => {
    expect(isLockSignalKey(LOCK_SIGNAL_KEY)).toBe(true);
    expect(isLockSignalKey('bawa-vault')).toBe(false);
    expect(isLockSignalKey(null)).toBe(false);
  });
});
