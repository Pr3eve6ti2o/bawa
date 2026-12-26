import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link } from "react-router";
import { useWallet } from "../state/wallet-context";
import { Button } from "../ui/components/button";
import { BawaIcon } from "../ui/components/icons";
import { Input } from "../ui/components/input";
import { Label } from "../ui/components/label";
import {
  PageHeader,
  PasswordField,
  SettingsSection,
  StatusChip,
  StatusLine,
} from "../ui/components/patterns";
import {
  changePassword,
  deleteVault,
  verifyVaultPassword,
} from "../wallet/vault";
import { AutoLockSetting } from "./auto-lock-setting";
import {
  readStoragePersistence,
  requestStoragePersistence,
  type StoragePersistenceStatus,
} from "../wallet/storage-persistence";
import { ApiKeySection } from "./api-key-section";
import { passwordRejectionReason, passwordStrengthHint } from "../ui/password-strength";

// Keep in sync with apps/web/package.json ("version"); a test reads
// the package version and expects this screen to show it.
const APP_VERSION = "0.1.0";

// Same minimum as create/import. Empty means "no password".
const MIN_PASSWORD_LENGTH = 8;

// A settings row that expands in place: title, one-line consequence,
// status chip, and the form behind a disclosure so the screen scans
// as sections, not a wall of inputs.
function DisclosureRow({
  title,
  description,
  status,
  open,
  onToggle,
  controlsId,
  disabled = false,
  children,
}: {
  title: string;
  description: string;
  status?: ReactNode;
  open: boolean;
  onToggle: () => void;
  controlsId: string;
  disabled?: boolean;
  children: ReactNode;
}) {
  // Launch-loop-again iter10: Escape closes the disclosure, like
  // the Swap/Send/API-key disclosures.
  useEffect(() => {
    if (!open) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") onToggle();
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [open, onToggle]);
  return (
    <div className="py-2">
      <button
        type="button"
        aria-expanded={open && !disabled}
        aria-controls={controlsId}
        disabled={disabled}
        onClick={onToggle}
        className="flex min-h-11 w-full items-center justify-between gap-4 py-2 text-left"
      >
        <span className="min-w-0 space-y-0.5">
          <span className="flex flex-wrap items-center gap-2">
            <span className="text-base font-medium leading-6 text-ink">
              {title}
            </span>
            {status}
          </span>
          <span className="block text-sm leading-5 text-muted-foreground">
            {description}
          </span>
        </span>
        <BawaIcon
          name="chevron-down"
          className={`size-5 shrink-0 ${open ? "rotate-180" : ""}`}
        />
      </button>
      {open && !disabled && (
        <div id={controlsId} className="pb-4 pt-2">
          {children}
        </div>
      )}
    </div>
  );
}

function LinkRow({ to, title }: { to: string; title: string }) {
  return (
    <Link to={to} className="flex min-h-11 items-center gap-2 py-3">
      <span className="text-base font-medium leading-6 text-ink">{title}</span>
      <span aria-hidden="true" className="ml-auto text-xl font-semibold leading-none text-ink">
        ›
      </span>
    </Link>
  );
}

// Iter70: honest device-storage state. Browsers may evict
// site storage under pressure; persistent storage, where the
// browser grants it, stops that. Never claim protection the
// browser did not grant, and keep the recovery phrase as the
// restore either way.
function DeviceStorageSection() {
  const [status, setStatus] = useState<StoragePersistenceStatus | null>(null);
  const [asked, setAsked] = useState(false);
  useEffect(() => {
    let cancelled = false;
    void readStoragePersistence().then((value) => {
      if (!cancelled) setStatus(value);
    });
    return () => {
      cancelled = true;
    };
  }, []);
  async function protect() {
    setAsked(true);
    setStatus(await requestStoragePersistence());
  }
  return (
    <SettingsSection title="Device storage">
      <div className="space-y-3 py-2">
        <p role="status" className="text-sm leading-5 text-muted-foreground">
          {status === null
            ? "Checking whether this browser protects Bawa storage…"
            : status === "protected"
              ? "Protected. This browser will not clear Bawa storage to free space. Your recovery phrase is still the only restore if this device is lost."
              : status === "not-protected"
                ? "Not protected. This browser may clear Bawa storage to free space, and only your recovery phrase can restore the wallet. Installing Bawa usually helps."
                : "This browser does not report whether Bawa storage is protected. Keep your recovery phrase written down; it is the restore if storage is cleared."}
        </p>
        {status === "not-protected" && (
          <Button type="button" variant="secondary" flat onClick={() => void protect()}>
            Protect storage
          </Button>
        )}
        {asked && status === "not-protected" && (
          <p className="text-sm leading-5 text-muted-foreground">
            The browser did not grant protection. Installing Bawa
            usually helps; your recovery phrase remains the restore.
          </p>
        )}
      </div>
    </SettingsSection>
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
  } = useWallet();
  const [changeOpen, setChangeOpen] = useState(false);
  const [removeOpen, setRemoveOpen] = useState(false);
  const [deleteArmed, setDeleteArmed] = useState(false);
  // Iter16: announce cancelling the delete confirm too.
  const [deleteArmNote, setDeleteArmNote] = useState('');
  // Launch-loop-again iter14: Escape disarms the delete confirm,
  // like every other armed control. No timeout here — typing
  // DELETE is deliberate and the Cancel button stays.
  useEffect(() => {
    if (!deleteArmed) return undefined;
    // Launch-loop-again iter15: arming swaps the Delete button for
    // this panel and focus dropped to the page body; move it to
    // the confirm input, and back to Delete on Escape.
    document.getElementById("delete-vault-confirm")?.focus();
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setDeleteArmed(false);
        setDeleteArmNote('Delete wallet cancelled.');
        setDeleteConfirmText("");
        window.requestAnimationFrame(() =>
          document.getElementById("security-delete-wallet")?.focus(),
        );
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [deleteArmed]);
  const [deleteConfirmText, setDeleteConfirmText] = useState("");
  const [deleteSuccess, setDeleteSuccess] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [changeError, setChangeError] = useState<string | null>(null);
  const [changeErrorField, setChangeErrorField] = useState<
    "current" | "new" | "confirm" | null
  >(null);
  const [changeSuccess, setChangeSuccess] = useState<string | null>(null);
  const [isChanging, setIsChanging] = useState(false);
  const [removePassword, setRemovePassword] = useState("");
  const [removeError, setRemoveError] = useState<string | null>(null);
  const [removeSuccess, setRemoveSuccess] = useState<string | null>(null);
  const [isRemoving, setIsRemoving] = useState(false);

  const hasVault = vaultState !== "no-vault";

  useEffect(() => {
    setDeleteArmed(false);
    setDeleteConfirmText("");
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
    // Removal flips vaultHasPassword to false and runs this reset;
    // clearing the success line then would erase the confirmation.
    // Only clear it when a password is set again or the vault is gone.
    if (vaultHasPassword || vaultState === "no-vault") {
      setRemoveSuccess(null);
    }
  }, [vaultState, vaultHasPassword]);

  // The current password is verified by trial decrypt before anything
  // is re-encrypted. Locked vaults never reach here (iter11).
  // The same form sets a first password on a passwordless vault.
  // Setting/changing/removing re-encrypts under a new key, so existing
  // backup-share sets are cancelled.
  async function handleChangePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    // Launch-loop-again iter11: no credential write from the locked
    // state; Unlock first, like every other locked mutation.
    if (isChanging || vaultState === "locked") return;
    setChangeError(null);
    setChangeErrorField(null);
    setChangeSuccess(null);
    if (newPassword.length < MIN_PASSWORD_LENGTH) {
      setChangeError(
        `Password must be at least ${MIN_PASSWORD_LENGTH} characters.`,
      );
      setChangeErrorField("new");
      return;
    }
    const rejection = passwordRejectionReason(newPassword);
    if (rejection !== null) {
      setChangeError(rejection);
      setChangeErrorField("new");
      return;
    }
    if (newPassword !== confirmPassword) {
      setChangeError("New passwords do not match.");
      setChangeErrorField("confirm");
      return;
    }
    setIsChanging(true);
    try {
      if (vaultHasPassword) {
        if (!(await verifyVaultPassword(currentPassword))) {
          setChangeError("Incorrect password.");
          setChangeErrorField("current");
          setCurrentPassword("");
          return;
        }
      }
      await changePassword(newPassword);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      setChangeSuccess(
        vaultHasPassword
          ? "Password changed."
          : "Password set. Needed after a reload.",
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

  async function handleRemovePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isRemoving || vaultState === "locked") return;
    setRemoveError(null);
    setRemoveSuccess(null);
    setIsRemoving(true);
    try {
      if (!(await verifyVaultPassword(removePassword))) {
        setRemoveError("Incorrect password.");
        setRemovePassword("");
        return;
      }
      await changePassword("");
      setRemovePassword("");
      setRemoveSuccess(
        "Password removed. Anyone with this device can open it.",
      );
      await refreshVaultAccounts();
    } catch (cause) {
      setRemoveError(cause instanceof Error ? cause.message : String(cause));
      setRemovePassword("");
    } finally {
      setIsRemoving(false);
    }
  }

  async function handleDeleteVault() {
    setDeleteError(null);
    try {
      await deleteVault();
      resetReceiveRotation();
      await refreshVaultAccounts();
      setDeleteArmed(false);
      setDeleteConfirmText("");
      setDeleteSuccess(
        "Vault deleted, with imported keys, payment pages and address book. Your phrase can still restore the phrase wallet.",
      );
    } catch {
      setDeleteArmed(false);
      setDeleteConfirmText("");
      setDeleteError("Could not delete vault. Try again.");
    }
  }

  return (
    <section aria-label="Security and backup" className="space-y-4">
      <PageHeader title="Security & backup" />

      {!hasVault && (
        <SettingsSection title="Locking">
          <AutoLockSetting />
        </SettingsSection>
      )}

      {hasVault && (
        <SettingsSection title="Password">
          <DisclosureRow
            title={vaultHasPassword ? "Change password" : "Set a password"}
            description={
              vaultHasPassword
                ? "Old password stops working; backup shares cancelled."
                : "Anyone with this device can open the wallet."
            }
            status={
              vaultHasPassword ? undefined : (
                <StatusChip tone="warning">Not set</StatusChip>
              )
            }
            open={changeOpen}
            onToggle={() => setChangeOpen((open) => !open)}
            controlsId="change-password-panel"
            disabled={vaultState === "locked"}
          >
            <form onSubmit={handleChangePassword} className="max-w-xl space-y-4">
              {vaultHasPassword && (
                <PasswordField
                  id="change-current-password"
                  label="Current password"
                  autoComplete="current-password"
                  value={currentPassword}
                  onChange={(event) => { setCurrentPassword(event.target.value); setChangeError(null); setChangeErrorField(null); setChangeSuccess(null); }}
                  disabled={isChanging}
                  error={
                    changeErrorField === "current" ? changeError ?? undefined : undefined
                  }
                />
              )}
              <PasswordField
                id="change-new-password"
                label={vaultHasPassword ? "New password" : "Password"}
                autoComplete="new-password"
                value={newPassword}
                hint={passwordStrengthHint(newPassword) ?? undefined}
                onChange={(event) => { setNewPassword(event.target.value); setChangeError(null); setChangeErrorField(null); setChangeSuccess(null); }}
                disabled={isChanging}
                error={
                  changeErrorField === "new" ? changeError ?? undefined : undefined
                }
              />
              <PasswordField
                id="change-confirm-password"
                label="Confirm new password"
                autoComplete="new-password"
                value={confirmPassword}
                onChange={(event) => { setConfirmPassword(event.target.value); setChangeError(null); setChangeErrorField(null); setChangeSuccess(null); }}
                disabled={isChanging}
                error={
                  changeErrorField === "confirm" ? changeError ?? undefined : undefined
                }
              />
              {changeError && changeErrorField === null && (
                <StatusLine tone="danger">{changeError}</StatusLine>
              )}
              {changeSuccess && (
                <StatusLine tone="success">{changeSuccess}</StatusLine>
              )}
              <Button type="submit" disabled={isChanging} flat>
                {isChanging
                  ? "Changing…"
                  : vaultHasPassword
                    ? "Change password"
                    : "Set password"}
              </Button>
            </form>
          </DisclosureRow>

          {vaultHasPassword && (
            <DisclosureRow
              title="Remove password"
              description="Wallet unprotected; backup shares cancelled."
              open={removeOpen}
              onToggle={() => setRemoveOpen((open) => !open)}
              controlsId="remove-password-panel"
              disabled={vaultState === "locked"}
            >
              <form onSubmit={handleRemovePassword} className="max-w-xl space-y-4">
                <PasswordField
                  id="remove-current-password"
                  label="Current password"
                  autoComplete="current-password"
                  value={removePassword}
                  onChange={(event) => { setRemovePassword(event.target.value); setRemoveError(null); }}
                  disabled={isRemoving}
                  error={removeError ?? undefined}
                />
                <Button type="submit" variant="destructive" disabled={isRemoving} flat>
                  {isRemoving ? "Removing…" : "Remove password"}
                </Button>
              </form>
            </DisclosureRow>
          )}

          {/* Owner order 2026-12-15: the auto-lock on/off switch sits
              in the same place as the password controls. */}
          {vaultState === "locked" && (
            <p className="py-2 text-sm text-muted-foreground">
              Locked. Unlock to change or remove the password.
            </p>
          )}
          <AutoLockSetting />
        </SettingsSection>
      )}

      {hasVault && removeSuccess && (
        <StatusLine tone="success">{removeSuccess}</StatusLine>
      )}

      {hasVault && (
        <SettingsSection title="Backup">
          <LinkRow to="/mnemonic-backup" title="Recovery phrase" />
          <LinkRow to="/backup-shares" title="Backup shares" />
        </SettingsSection>
      )}

      {hasVault && <DeviceStorageSection />}

      {hasVault && (
        <div data-print-hide>
          <ApiKeySection />
        </div>
      )}

      {hasVault && (
        <div data-print-hide>
        <SettingsSection title="Danger zone" tone="danger">
          <div className="space-y-3 py-4">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div className="min-w-0 space-y-0.5">
                <p className="text-base font-medium leading-6 text-ink">
                  Delete wallet
                </p>
                <p className="text-sm leading-5 text-muted-foreground">
                  Removes wallet from this device, including imported
                  keys, saved payment pages and the address book. The
                  phrase restores the phrase wallet only.
                  {vaultState === 'locked'
                    ? ' Works while locked — you need the recovery phrase to restore it.'
                    : ''}
                </p>
              </div>
              <span role="status" className="sr-only">
                {deleteArmed
                  ? 'Delete wallet armed. Type DELETE to confirm, or Cancel.'
                  : deleteArmNote}
              </span>
              {!deleteArmed && (
                <Button
                  type="button"
                  id="security-delete-wallet"
                  variant="destructive"
                  onClick={() => {
                    // Iter15: a stale delete error must not greet a
                    // fresh attempt.
                    setDeleteError(null);
                    setDeleteArmNote('');
                    setDeleteArmed(true);
                  }}
                >
                  Delete
                </Button>
              )}
            </div>
            {deleteArmed && (
              <div className="max-w-xl space-y-3">
                <div className="space-y-2">
                  <Label htmlFor="delete-vault-confirm">
                    Type DELETE to confirm
                  </Label>
                  <Input
                    id="delete-vault-confirm"
                    type="text"
                    autoComplete="off"
                    spellCheck={false}
                    value={deleteConfirmText}
                    onChange={(event) => {
                      setDeleteConfirmText(event.target.value);
                      setDeleteError(null);
                    }}
                  />
                </div>
                <div className="flex flex-wrap gap-2">
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => {
                      setDeleteArmed(false);
                      setDeleteArmNote('Delete wallet cancelled.');
                      setDeleteConfirmText("");
                      // Iter15: Cancel unmounts; return focus.
                      window.requestAnimationFrame(() =>
                        document
                          .getElementById("security-delete-wallet")
                          ?.focus(),
                      );
                    }}
                  >
                    Cancel
                  </Button>
                  <Button
                    type="button"
                    variant="destructive"
                    disabled={deleteConfirmText !== "DELETE"}
                    aria-label={
                      deleteConfirmText !== "DELETE"
                        ? "Delete wallet unavailable: type DELETE to confirm"
                        : "Delete wallet"
                    }
                    onClick={() => void handleDeleteVault()}
                  >
                    Delete wallet
                  </Button>
                </div>
              </div>
            )}
            {deleteSuccess && (
              <StatusLine tone="success">{deleteSuccess}</StatusLine>
            )}
            {deleteError && (
              <StatusLine tone="danger">{deleteError}</StatusLine>
            )}
          </div>
        </SettingsSection>
        </div>
      )}

      <SettingsSection title="Preferences">
        <LinkRow to="/networks" title="Networks" />
      </SettingsSection>

      <p className="text-sm leading-5 text-muted-foreground">
        Web wallet version {APP_VERSION}
      </p>
    </section>
  );
}
