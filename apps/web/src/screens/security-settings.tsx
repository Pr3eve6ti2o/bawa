import { useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { useWallet } from "../state/wallet-context";
import { Button } from "../ui/components/button";
import { BawaIcon } from "../ui/components/icons";
import { Input } from "../ui/components/input";
import { Label } from "../ui/components/label";
import {
  changePassword,
  deleteVault,
  verifyVaultPassword,
} from "../wallet/vault";
import { AutoLockSetting } from "./auto-lock-setting";
import { ApiKeySection } from "./api-key-section";

// Keep in sync with apps/web/package.json ("version"). There is a test
// that reads the package version and expects this screen to show it, so
// a bump that forgets this line fails loudly instead of going stale.
const APP_VERSION = "0.1.0";

// Same minimum as the create and import flows: a password that is set
// must meet the same bar everywhere. An empty password means "no
// password" — see the set/remove flows below.
const MIN_PASSWORD_LENGTH = 8;

// P1 (S3-B, item 9 — F34): Security is a flat settings list, not nine
// cards. The one real setting (auto-lock) is the first row; Mnemonic
// backup, Backup shares and Networks are link rows; WalletConnect is
// one greyed row, not a setup manual — it needs a Reown Cloud
// project ID that does not exist. The Connected-wallets and
// Connections link-cards are gone (the sidebar already links to
// Wallets and Networks on desktop; the Networks row below restores
// the mobile path — Lane T2 T2-2), the version is
// one line under the list, and "What this wallet does" is folded into
// one short line: it no longer duplicates Welcome (P0 cut it there),
// so the facts stay and the essay goes. Single column at every width;
// rows are 12px vertical / 16px horizontal (plan §c).
// Deep Audit 2 (C U1): show/hide toggle for a password field —
// the same pattern as the lock screen, so a mistyped password can
// be checked before submitting.
function PasswordVisibilityToggle({
  shown,
  onToggle,
  label,
  disabled,
}: {
  shown: boolean;
  onToggle: () => void;
  /** The field this toggle shows, e.g. "current password". */
  label: string;
  disabled?: boolean;
}) {
  return (
    <button
      type="button"
      aria-pressed={shown}
      aria-label={shown ? `Hide ${label}` : `Show ${label}`}
      title={shown ? `Hide ${label}` : `Show ${label}`}
      onClick={onToggle}
      disabled={disabled}
      className="flex min-h-11 min-w-11 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-paper text-ink"
    >
      {shown ? (
        <BawaIcon name="eye-off" className="size-5" aria-hidden="true" />
      ) : (
        <BawaIcon name="eye" className="size-5" aria-hidden="true" />
      )}
    </button>
  );
}

export function SecuritySettingsScreen() {
  const {
    vaultState,
    // Screens mocked in tests may omit this; only an explicit false
    // means "no password" — a password vault is the safe default.
    vaultHasPassword = true,
    refreshVaultAccounts,
    resetReceiveRotation = () => {},
    unlockVault,
  } = useWallet();
  const [deleteArmed, setDeleteArmed] = useState(false);
  const [deleteSuccess, setDeleteSuccess] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  // Deep Audit 2 (C U1): show/hide for each password field.
  const [showCurrentPassword, setShowCurrentPassword] = useState(false);
  const [showNewPassword, setShowNewPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [changeError, setChangeError] = useState<string | null>(null);
  // L-1: which field the change error is about — "New passwords do
  // not match" is about the new/confirm fields, never the current
  // password. null = the error is about no single field (e.g. the
  // re-encryption itself failed).
  const [changeErrorField, setChangeErrorField] = useState<
    'current' | 'new' | 'confirm' | null
  >(null);
  const [changeSuccess, setChangeSuccess] = useState<string | null>(null);
  const [isChanging, setIsChanging] = useState(false);
  const [removePassword, setRemovePassword] = useState("");
  // Deep Audit 2 (C U1): show/hide for the remove form's field.
  const [showRemovePassword, setShowRemovePassword] = useState(false);
  const [removeError, setRemoveError] = useState<string | null>(null);
  const [removeSuccess, setRemoveSuccess] = useState<string | null>(null);
  const [isRemoving, setIsRemoving] = useState(false);

  const hasVault = vaultState !== "no-vault";

  useEffect(() => {
    setDeleteArmed(false);
    setCurrentPassword("");
    setNewPassword("");
    setConfirmPassword("");
    setChangeError(null);
    setChangeErrorField(null);
    setChangeSuccess(null);
    setIsChanging(false);
    setRemovePassword("");
    setRemoveError(null);
    setIsRemoving(false);
    // F1: the remove-success line is hoisted outside the remove form so
    // it stays visible after removal. Removal flips vaultHasPassword to
    // false, which runs this reset — clearing the line here would erase
    // the confirmation the moment it succeeds. Only clear it when a
    // password is set again (or the vault is gone), so a stale line
    // never survives re-setting a password.
    if (vaultHasPassword || vaultState === "no-vault") {
      setRemoveSuccess(null);
    }
  }, [vaultState, vaultHasPassword]);

  // Lane E item 1e (broken): there was no change-password control
  // anywhere in the app — rotating the vault password meant deleting
  // the vault and starting over. The current password is verified by
  // trial decrypt (no state change) before anything is re-encrypted,
  // so a wrong current password fails honestly and leaves the vault
  // untouched. A locked vault is unlocked through the context first,
  // because changePassword needs the mnemonic in the closure.
  //
  // The password is optional (owner order 2026-11-28): the same form
  // sets a first password on a passwordless vault (no current password
  // to check — there is none) and changes it on a password vault.
  // Setting, changing, or removing the password re-encrypts under a new
  // key, so every existing Shamir backup-share set is cancelled —
  // create fresh shares afterwards.
  async function handleChangePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isChanging) return;
    setChangeError(null);
    setChangeErrorField(null);
    setChangeSuccess(null);
    if (newPassword.length < MIN_PASSWORD_LENGTH) {
      setChangeError(
        `Vault password must be at least ${MIN_PASSWORD_LENGTH} characters.`,
      );
      setChangeErrorField('new');
      return;
    }
    if (newPassword !== confirmPassword) {
      setChangeError("New passwords do not match.");
      setChangeErrorField('confirm');
      return;
    }
    setIsChanging(true);
    try {
      if (vaultHasPassword) {
        if (!(await verifyVaultPassword(currentPassword))) {
          setChangeError("Incorrect password.");
          setChangeErrorField('current');
          setCurrentPassword("");
          return;
        }
        if (vaultState === "locked") {
          await unlockVault(currentPassword);
        }
      } else if (vaultState === "locked") {
        // A passwordless vault never locks; this is defence in depth.
        await unlockVault("");
      }
      await changePassword(newPassword);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      setChangeSuccess(
        vaultHasPassword
          ? "Password changed."
          : "Password set. Your wallet now locks — you will need this password after a reload.",
      );
      await refreshVaultAccounts();
    } catch (cause) {
      setChangeError(cause instanceof Error ? cause.message : String(cause));
      setChangeErrorField(null);
      setCurrentPassword("");
    } finally {
      setIsChanging(false);
    }
  }

  // Removing the password is explicit: the user must type the current
  // password (proving they own the vault) and the copy states the
  // consequence — the wallet becomes unprotected, anyone with the device
  // can open it, and the existing backup shares are cancelled because
  // the vault is re-encrypted under a new key.
  async function handleRemovePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isRemoving) return;
    setRemoveError(null);
    setRemoveSuccess(null);
    setIsRemoving(true);
    try {
      if (!(await verifyVaultPassword(removePassword))) {
        setRemoveError("Incorrect password.");
        setRemovePassword("");
        return;
      }
      if (vaultState === "locked") {
        await unlockVault(removePassword);
      }
      await changePassword("");
      setRemovePassword("");
      setRemoveSuccess(
        "Password removed. Your wallet is now unprotected — anyone with this device can open it.",
      );
      await refreshVaultAccounts();
    } catch (cause) {
      setRemoveError(cause instanceof Error ? cause.message : String(cause));
      setRemovePassword("");
    } finally {
      setIsRemoving(false);
    }
  }

  return (
    <section
      aria-labelledby="security-heading"
    >
      <h1 id="security-heading" className="font-bold">
        Security &amp; backup
      </h1>

      <ul className="mt-4 divide-y divide-border overflow-hidden rounded-flat-lg border border-ink bg-paper">
        <li>
          <AutoLockSetting />
        </li>

        {/* Deep Audit 2 (C-F9): these lead to the backup empty state
            with no vault — the sidebar already hides Mnemonic backup
            then, so the Security list gates them the same way. */}
        {hasVault && (
          <li>
            <Link
              to="/mnemonic-backup"
              className="flex min-h-11 items-center justify-between gap-4 px-4 py-3 text-base font-medium text-ink"
            >
              Mnemonic backup
              <BawaIcon name="chevron-down" className="size-5 shrink-0 -rotate-90" />
            </Link>
          </li>
        )}

        {hasVault && (
          <li>
            <Link
              to="/backup-shares"
              className="flex min-h-11 items-center justify-between gap-4 px-4 py-3 text-base font-medium text-ink"
            >
              Backup shares
              <BawaIcon name="chevron-down" className="size-5 shrink-0 -rotate-90" />
            </Link>
          </li>
        )}

        <li>
          <Link
            to="/networks"
            className="flex min-h-11 items-center justify-between gap-4 px-4 py-3 text-base font-medium text-ink"
          >
            Networks
            <BawaIcon name="chevron-down" className="size-5 shrink-0 -rotate-90" />
          </Link>
        </li>

        {hasVault && (
          <li className="px-4 py-3">
            {/* Deep Audit 2 (C-F6): the password inputs stretched
                ~950px wide on desktop — capped at max-w-xl so they
                read as a form. Same cap on the remove form below. */}
            <form onSubmit={handleChangePassword} className="max-w-xl space-y-4">
              <div>
                <p className="text-base font-medium text-ink">
                  {vaultHasPassword ? "Change password" : "Set a password"}
                </p>
                <p className="mt-1 text-sm text-muted-foreground">
                  {vaultHasPassword
                    ? "Re-encrypts the vault with a new password. The old password stops working. Changing the password cancels your backup shares — create fresh shares afterwards."
                    : "No password is set: anyone with this device can open the wallet. Setting one locks the vault — you will need it after a reload. Setting a password cancels your backup shares — create fresh shares afterwards."}
                </p>
              </div>

              {vaultHasPassword && (
                <div className="space-y-2">
                  <Label htmlFor="change-current-password">
                    Current password
                  </Label>
                  <div className="flex items-center gap-2">
                    <Input
                      id="change-current-password"
                      type={showCurrentPassword ? "text" : "password"}
                      autoComplete="current-password"
                      value={currentPassword}
                      onChange={(event) => setCurrentPassword(event.target.value)}
                      disabled={isChanging}
                      aria-invalid={changeErrorField === 'current'}
                      aria-describedby={
                        changeErrorField === 'current' ? "change-password-error" : undefined
                      }
                      className="min-w-0 flex-1"
                    />
                    <PasswordVisibilityToggle
                      shown={showCurrentPassword}
                      onToggle={() => setShowCurrentPassword((current) => !current)}
                      label="current password"
                      disabled={isChanging}
                    />
                  </div>
                </div>
              )}

              <div className="space-y-2">
                <Label htmlFor="change-new-password">
                  {vaultHasPassword ? "New password" : "Password"}
                </Label>
                <div className="flex items-center gap-2">
                  <Input
                    id="change-new-password"
                    type={showNewPassword ? "text" : "password"}
                    autoComplete="new-password"
                    value={newPassword}
                    onChange={(event) => setNewPassword(event.target.value)}
                    disabled={isChanging}
                    // L-1: a too-short new password marks this field.
                    aria-invalid={changeErrorField === 'new'}
                    aria-describedby={
                      changeErrorField === 'new' ? "change-password-error" : undefined
                    }
                    className="min-w-0 flex-1"
                  />
                  <PasswordVisibilityToggle
                    shown={showNewPassword}
                    onToggle={() => setShowNewPassword((current) => !current)}
                    label="new password"
                    disabled={isChanging}
                  />
                </div>
              </div>

              <div className="space-y-2">
                <Label htmlFor="change-confirm-password">
                  Confirm new password
                </Label>
                <div className="flex items-center gap-2">
                  <Input
                    id="change-confirm-password"
                    type={showConfirmPassword ? "text" : "password"}
                    autoComplete="new-password"
                    value={confirmPassword}
                    onChange={(event) => setConfirmPassword(event.target.value)}
                    disabled={isChanging}
                    // L-1: a mismatch marks the confirm field, not the
                    // current password.
                    aria-invalid={changeErrorField === 'confirm'}
                    aria-describedby={
                      changeErrorField === 'confirm' ? "change-password-error" : undefined
                    }
                    className="min-w-0 flex-1"
                  />
                  <PasswordVisibilityToggle
                    shown={showConfirmPassword}
                    onToggle={() => setShowConfirmPassword((current) => !current)}
                    label="confirm password"
                    disabled={isChanging}
                  />
                </div>
              </div>

              {changeError && (
                <p
                  id="change-password-error"
                  role="alert"
                  className="text-base text-destructive"
                >
                  {changeError}
                </p>
              )}

              {changeSuccess && (
                <p role="status" className="text-base leading-6">
                  {changeSuccess}
                </p>
              )}

              <Button type="submit" disabled={isChanging} flat>
                {isChanging
                  ? "Changing…"
                  : vaultHasPassword
                    ? "Change password"
                    : "Set password"}
              </Button>
            </form>
          </li>
        )}

        {hasVault && vaultHasPassword && (
          <li className="px-4 py-3">
            <form onSubmit={handleRemovePassword} className="max-w-xl space-y-4">
              <div>
                <p className="text-base font-medium text-ink">
                  Remove password
                </p>
                <p className="mt-1 text-sm text-muted-foreground">
                  Removes the password entirely. Your wallet will be
                  unprotected — anyone with this device can open it, with
                  no password prompt. Removing the password cancels your
                  backup shares — create fresh shares afterwards.
                </p>
              </div>

              <div className="space-y-2">
                <Label htmlFor="remove-current-password">
                  Current password
                </Label>
                <div className="flex items-center gap-2">
                  <Input
                    id="remove-current-password"
                    type={showRemovePassword ? "text" : "password"}
                    autoComplete="current-password"
                    value={removePassword}
                    onChange={(event) => setRemovePassword(event.target.value)}
                    disabled={isRemoving}
                    aria-invalid={removeError !== null}
                    aria-describedby={
                      removeError ? "remove-password-error" : undefined
                    }
                    className="min-w-0 flex-1"
                  />
                  <PasswordVisibilityToggle
                    shown={showRemovePassword}
                    onToggle={() => setShowRemovePassword((current) => !current)}
                    label="current password"
                    disabled={isRemoving}
                  />
                </div>
              </div>

              {removeError && (
                <p
                  id="remove-password-error"
                  role="alert"
                  className="text-base text-destructive"
                >
                  {removeError}
                </p>
              )}

              <Button type="submit" disabled={isRemoving} flat>
                {isRemoving ? "Removing…" : "Remove password"}
              </Button>
            </form>
          </li>
        )}

        {/* S5 (UI/UX next-phase): the per-phrase API key, grouped with
            the other credentials (password forms above, delete below).
            Gated on hasVault like the password forms; the section
            itself handles the locked state. */}
        {hasVault && <ApiKeySection />}

        {/* F3 (polish, I-02/I-03): the label carries the name, so the
            button is just "Delete" — the old row read "Delete vault …
            [Delete vault]". The armed state is danger: Primary (coral)
            is the button system's danger colour (button.tsx: danger =
            Primary), not the sun-yellow the armed button wore, and a
            Cancel disarms it — the only exit used to be navigating
            away. The subtext says what delete does not do: the phrase
            still restores the wallet. */}
        {hasVault && (
          <li className="flex min-h-11 flex-wrap items-center justify-between gap-4 px-4 py-3">
            <span className="text-base font-medium text-ink">
              Delete vault
              <span className="mt-0.5 block text-sm font-normal text-muted-foreground">
                Removes the wallet from this device. Your recovery phrase
                can still restore it.
              </span>
            </span>
            <span className="flex flex-wrap items-center gap-2">
              {deleteArmed && (
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => setDeleteArmed(false)}
                >
                  Cancel
                </Button>
              )}
              <Button
                type="button"
                variant={deleteArmed ? "primary" : "secondary"}
                onClick={async () => {
                  if (!deleteArmed) {
                    setDeleteArmed(true);
                    return;
                  }

                  // 1B-F19: a failed delete used to be an unhandled
                  // rejection with no feedback — the button stayed
                  // armed and nothing was shown. Catch it, show the
                  // error and disarm.
                  setDeleteError(null);
                  try {
                    await deleteVault();
                    // The deleted vault's HD receive rotation goes with it.
                    resetReceiveRotation();
                    await refreshVaultAccounts();
                    setDeleteArmed(false);
                    setDeleteSuccess(
                      'Vault deleted from this device. Your recovery phrase can still restore it.',
                    );
                  } catch {
                    setDeleteArmed(false);
                    setDeleteError(
                      'The vault could not be deleted. Please try again.',
                    );
                  }
                }}
              >
                {deleteArmed ? "Tap again to confirm" : "Delete"}
              </Button>
            </span>
          </li>
        )}
        {deleteSuccess && (
          <p role="status" className="px-4 pb-3 text-base leading-6">
            {deleteSuccess}
          </p>
        )}
        {deleteError && (
          <p role="alert" className="px-4 pb-3 text-base text-destructive">
            {deleteError}
          </p>
        )}
      </ul>

      {/* F1: section-level, not inside the password-gated remove form —
          that form unmounts the moment removal succeeds, taking the
          success line with it. Placed just below the list, where the
          remove form was, so it is in view right after removal. Gated
          on hasVault so a stale line never shows after the vault is
          deleted. */}
      {hasVault && removeSuccess && (
        <p role="status" className="mt-4 text-base leading-6">
          {removeSuccess}
        </p>
      )}

      {/* Detail+proportion programme: WalletConnect is a status, not a
          setting row — it left the mixed list (toggle / nav / status
          in one border) and joins the version line in one muted
          footer group, so the list holds only rows that act and the
          version no longer floats alone between the card and the
          footer. F3 (polish, I-04) still holds: one muted line, no
          row mimicry, no chevron, goes nowhere. */}
      <div className="mt-4 space-y-1 text-sm text-muted-foreground">
        <p>WalletConnect — Not set up</p>
        <p>
          Bawa Web Wallet · Version {APP_VERSION}
        </p>
      </div>
      {/* F3 (polish, I-01/I-05) + send-fix merge-time fix (upstream
          section 59): the no-password warning is said once, in the
          Set-a-password form above - not repeated here - but the
          sending sentence stays, corrected to the live semantics:
          sending is on, one tap sends (Send signs offline and
          broadcasts in the same tap). What stays is the one short
          encryption line, passworded vaults only. */}
      {hasVault && vaultHasPassword && (
        <p className="mt-2 text-sm text-muted-foreground">
          Your phrase stays encrypted on this device. Keys never leave it.
          Sending is on: tapping Send signs the transaction offline and
          broadcasts it in one tap.
        </p>
      )}

    </section>
  );
}
