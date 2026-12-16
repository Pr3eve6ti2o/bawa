// Cross-tab manual-lock signal (launch-loop-again iteration 21).
//
// The vault key lives in memory per tab, so "Lock now" in one tab
// used to leave every other open tab unlocked and able to send —
// verified live with two tabs. A manual lock now writes a signal
// key; other tabs hear the storage event and lock themselves.
// Auto-lock deliberately does NOT broadcast: an idle background tab
// must not lock the tab the user is actively using. The signal
// carries no secret — a timestamp and a nonce so the value changes
// on every lock (storage events only fire on change). Any
// same-origin script could write this key and lock the wallet;
// that is a denial of service only, and same-origin script is
// already trusted with far more.

export const LOCK_SIGNAL_KEY = 'bawa-lock-signal:v1';

export function broadcastManualLock(
  storage: Pick<Storage, 'setItem'>,
  now: number,
  nonce: number,
): void {
  try {
    storage.setItem(LOCK_SIGNAL_KEY, `${now}:${nonce}`);
  } catch {
    // Storage unavailable (private mode quota etc.) — the local
    // lock still happened; other tabs simply do not hear about it.
  }
}

// Iter22: deleting the wallet, changing/removing/setting its
// password, or importing a replacement phrase in one tab must also
// revoke every other tab's unlocked session — verified live, a
// deleted wallet stayed sendable in a second tab. The same signal
// key is reused: receivers lock, then refresh, which shows no-vault
// after a delete, reopens only a genuinely passwordless vault, and
// stays locked (new password required) after a password change.
export function broadcastVaultChange(
  storage: Pick<Storage, 'setItem'>,
  now: number,
  nonce: number,
): void {
  broadcastManualLock(storage, now, nonce);
}

export function isLockSignalKey(key: string | null): boolean {
  return key === LOCK_SIGNAL_KEY;
}
