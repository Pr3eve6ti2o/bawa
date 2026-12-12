import { useState } from 'react';
import { Link } from 'react-router';
import { Button } from '../ui/components/button';
import { Label } from '../ui/components/label';
import { StatusChip, StatusLine } from '../ui/components/patterns';
import { Switch } from '../ui/components/switch';
import { AUTO_LOCK_OPTIONS, AUTO_LOCK_LABELS } from '../wallet/auto-lock';
import { useWallet } from '../state/wallet-context';

// Locking controls for the Security screen. One status chip, one
// one-line hint: the state is named once, not explained in a
// paragraph per state. Toggling is a preference flip only — no key
// is stored or deleted anywhere.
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
  const controlsDisabled = !hasVault || !hasPassword || isToggling;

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

  const chip = !hasVault ? (
    <StatusChip>No vault</StatusChip>
  ) : !vaultHasPassword ? (
    <StatusChip tone="warning">No password</StatusChip>
  ) : isLocked ? (
    <StatusChip tone="warning">Locked</StatusChip>
  ) : autoLockEnabled ? (
    <StatusChip tone="success">
      {autoLockMinutes > 0
        ? `On · ${AUTO_LOCK_LABELS[autoLockMinutes]}`
        : 'On · immediately'}
    </StatusChip>
  ) : (
    <StatusChip>Off</StatusChip>
  );

  const hint = !hasVault
    ? 'No vault yet.'
    : !vaultHasPassword
      ? 'Set a password below to enable locking.'
      : isLocked
        ? null
        : autoLockEnabled
          ? autoLockMinutes > 0
            ? `Locks after ${AUTO_LOCK_LABELS[autoLockMinutes]} without activity.`
            : 'Locks immediately when you leave this page.'
          : 'Stays unlocked until you lock it or reload.';

  return (
    <div className="space-y-3 py-4">
      <div className="flex min-h-11 flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <Label htmlFor="auto-lock-enabled" className="min-h-11">
            Auto-lock
          </Label>
          {chip}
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
              ? 'Auto-lock unavailable: no vault yet'
              : !vaultHasPassword
                ? 'Auto-lock unavailable: set a password first'
                : `Auto-lock ${autoLockEnabled ? 'on' : 'off'}`
          }
        />
      </div>

      {hint !== null && (
        <p className="text-sm leading-5 text-muted-foreground">{hint}</p>
      )}

      {!hasVault && (
        <Button type="button" variant="secondary" asChild>
          <Link to="/create-wallet">Create a wallet</Link>
        </Button>
      )}

      {isLocked && (
        <p className="text-sm leading-5 text-ink">
          Vault locked.{' '}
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
          <Label htmlFor="auto-lock">Lock after inactivity</Label>
          <select
            id="auto-lock"
            aria-label="Lock after inactivity"
            className="h-12 w-full max-w-xl rounded-flat-sm border border-ink bg-paper px-4 text-base text-ink"
            value={autoLockMinutes}
            disabled={controlsDisabled}
            onChange={(event) => {
              void setAutoLockMinutes(Number(event.target.value));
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
