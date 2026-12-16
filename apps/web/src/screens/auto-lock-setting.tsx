import { useState } from 'react';
import { Link } from 'react-router';
import { Button } from '../ui/components/button';
import { Label } from '../ui/components/label';
import { StatusLine } from '../ui/components/patterns';
import { Switch } from '../ui/components/switch';
import { AUTO_LOCK_OPTIONS, AUTO_LOCK_LABELS } from '../wallet/auto-lock';
import { useWallet } from '../state/wallet-context';

// Locking controls for the Security screen. The switch and the
// minutes select carry the state; a hint appears only where it
// prevents a mistake (no password, or off). Toggling is a
// preference flip only — no key is stored or deleted anywhere.
export function AutoLockSetting() {
  const {
    vaultState,
    // Screens mocked in tests may omit this; only an explicit false
    // means "no password" — a password vault is the safe default.
    vaultHasPassword = true,
    autoLockEnabled,
    autoLockMinutes,
    setAutoLockMinutes,
    setAutoLockEnabled,
    lockVault,
  } = useWallet();

  const [isToggling, setIsToggling] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const isLocked = vaultState === 'locked';
  const hasVault = vaultState !== 'no-vault';
  // With no password there is nothing to lock: the switch is disabled
  // until a password is set.
  const hasPassword = hasVault && vaultHasPassword;
  // Launch-loop-again iter9: the auto-lock preference cannot be
  // weakened (or changed at all) while the vault is locked.
  const controlsDisabled = !hasVault || !hasPassword || isToggling || isLocked;

  async function handleToggle(enabled: boolean) {
    if (controlsDisabled) return;
    setActionError(null);
    setIsToggling(true);
    try {
      await setAutoLockEnabled(enabled);
    } catch (error) {
      setActionError(error instanceof Error ? error.message : String(error));
    } finally {
      setIsToggling(false);
    }
  }

  const hint = !hasVault
    ? 'Unavailable until a wallet is created or imported.'
    : !vaultHasPassword
      ? 'Set a password above to enable locking.'
      : isLocked || autoLockEnabled
        ? null
        : 'Unlocked until locked or reload.';

  return (
    <div className="space-y-3 py-4">
      <div className="flex min-h-11 flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="min-w-0 space-y-0.5">
          <Label htmlFor="auto-lock-enabled" className="min-h-11">
            Auto-lock
          </Label>
          {!autoLockEnabled && (
            <p className="text-sm leading-5 text-muted-foreground">
              {autoLockMinutes === 0
                ? 'When on, locks when you leave the page.'
                : `When on, locks after ${AUTO_LOCK_LABELS[autoLockMinutes]} idle.`}
            </p>
          )}
        </div>
        <Switch
          id="auto-lock-enabled"
          checked={autoLockEnabled}
          onCheckedChange={(enabled) => {
            void handleToggle(enabled);
          }}
          disabled={controlsDisabled}
          aria-label={
            !hasVault
              ? 'Auto-lock unavailable: no wallet yet'
              : !vaultHasPassword
                ? 'Auto-lock unavailable: set a password first'
                : isLocked
                  ? 'Auto-lock unavailable: wallet locked'
                  : 'Auto-lock'
          }
        />
      </div>

      {hint !== null && (
        <p className="text-sm leading-5 text-muted-foreground">{hint}</p>
      )}

      {!hasVault && (
        <Button type="button" variant="secondary" asChild>
          <Link to="/create-wallet">Create wallet</Link>
        </Button>
      )}

      {isLocked && (
        <p className="text-sm leading-5 text-ink">
          Wallet locked.{' '}
          <Link
            to="/lock"
            className="py-3.5 -my-3.5 font-medium text-ink underline underline-offset-4"
            aria-disabled={isToggling}
            tabIndex={isToggling ? -1 : undefined}
            onClick={(event) => {
              if (isToggling) event.preventDefault();
            }}
          >
            Unlock
          </Link>
        </p>
      )}

      {hasPassword && autoLockEnabled && (
        <div className="space-y-2">
          <Label htmlFor="auto-lock">Lock after</Label>
          <select
            id="auto-lock"
            aria-label="Lock after inactivity"
            className="h-12 w-full max-w-xl rounded-flat-sm border border-ink bg-paper px-4 text-base text-ink"
            value={autoLockMinutes}
            disabled={controlsDisabled}
            onChange={(event) => {
              try {
                setAutoLockMinutes(Number(event.target.value));
                setActionError(null);
              } catch (error) {
                setActionError(
                  error instanceof Error ? error.message : String(error),
                );
              }
            }}
          >
            {AUTO_LOCK_OPTIONS.map((minutes) => (
              <option key={minutes} value={minutes}>
                {AUTO_LOCK_LABELS[minutes]}
              </option>
            ))}
          </select>
        </div>
      )}

      {vaultState === 'unlocked' && hasPassword && (
        <Button type="button" variant="secondary" onClick={() => lockVault()}>
          Lock now
        </Button>
      )}

      {actionError && <StatusLine tone="danger">{actionError}</StatusLine>}
    </div>
  );
}
