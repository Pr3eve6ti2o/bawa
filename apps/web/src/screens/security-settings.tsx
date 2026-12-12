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
import { ApiKeySection } from "./api-key-section";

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
  children,
}: {
  title: string;
  description: string;
  status?: ReactNode;
  open: boolean;
  onToggle: () => void;
  controlsId: string;
  children: ReactNode;
}) {
  return (
    <div className="py-2">
      <button
        type="button"
        aria-expanded={open}
        aria-controls={controlsId}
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
      {open && (
        <div id={controlsId} className="pb-4 pt-2">
          {children}
        </div>
      )}
    </div>
  );
}

function LinkRow({
  to,
  title,
  description,
}: {
  to: string;
  title: string;
  description: string;
}) {
  return (
    <Link
      to={to}
      className="flex min-h-11 items-center justify-between gap-4 py-3"
    >
      <span className="min-w-0 space-y-0.5">
        <span className="block text-base font-medium leading-6 text-ink">
          {title}
        </span>
        <span className="block text-sm leading-5 text-muted-foreground">
          {description}
        </span>
      </span>
      <BawaIcon name="chevron-down" className="size-5 shrink-0 -rotate-90" />
    </Link>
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
  const [changeOpen, setChangeOpen] = useState(false);
  const [removeOpen, setRemoveOpen] = useState(false);
  const [deleteArmed, setDeleteArmed] = useState(false);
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
  // is re-encrypted. A locked vault is unlocked through the context
  // first, because changePassword needs the mnemonic in the closure.
  // The same form sets a first password on a passwordless vault.
  // Setting/changing/removing re-encrypts under a new key, so existing
  // backup-share sets are cancelled.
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
        if (vaultState === "locked") {
          await unlockVault(currentPassword);
        }
      } else if (vaultState === "locked") {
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

  async function handleDeleteVault() {
    setDeleteError(null);
    try {
      await deleteVault();
      resetReceiveRotation();
      await refreshVaultAccounts();
      setDeleteArmed(false);
      setDeleteConfirmText("");
      setDeleteSuccess(
        "Vault deleted from this device. Your recovery phrase can still restore it.",
      );
    } catch {
      setDeleteArmed(false);
      setDeleteConfirmText("");
      setDeleteError("The vault could not be deleted. Please try again.");
    }
  }

  return (
    <section aria-label="Security and backup" className="space-y-4">
      <PageHeader title="Security & backup" />

      <SettingsSection title="Locking">
        <AutoLockSetting />
      </SettingsSection>

      {hasVault && (
        <SettingsSection title="Password">
          <DisclosureRow
            title={vaultHasPassword ? "Change password" : "Set a password"}
            description={
              vaultHasPassword
                ? "The old password stops working. Backup shares are cancelled."
                : "No password is set: anyone with this device can open the wallet."
            }
            status={
              vaultHasPassword ? (
                <StatusChip tone="success">Set</StatusChip>
              ) : (
                <StatusChip tone="warning">Not set</StatusChip>
              )
            }
            open={changeOpen}
            onToggle={() => setChangeOpen((open) => !open)}
            controlsId="change-password-panel"
          >
            <form onSubmit={handleChangePassword} className="max-w-xl space-y-4">
              {vaultHasPassword && (
                <PasswordField
                  id="change-current-password"
                  label="Current password"
                  autoComplete="current-password"
                  value={currentPassword}
                  onChange={(event) => setCurrentPassword(event.target.value)}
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
                onChange={(event) => setNewPassword(event.target.value)}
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
                onChange={(event) => setConfirmPassword(event.target.value)}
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
              description="Your wallet will be unprotected. Backup shares are cancelled."
              open={removeOpen}
              onToggle={() => setRemoveOpen((open) => !open)}
              controlsId="remove-password-panel"
            >
              <form onSubmit={handleRemovePassword} className="max-w-xl space-y-4">
                <PasswordField
                  id="remove-current-password"
                  label="Current password"
                  autoComplete="current-password"
                  value={removePassword}
                  onChange={(event) => setRemovePassword(event.target.value)}
                  disabled={isRemoving}
                  error={removeError ?? undefined}
                />
                <Button type="submit" variant="destructive" disabled={isRemoving} flat>
                  {isRemoving ? "Removing…" : "Remove password"}
                </Button>
              </form>
            </DisclosureRow>
          )}
        </SettingsSection>
      )}

      {hasVault && removeSuccess && (
        <StatusLine tone="success">{removeSuccess}</StatusLine>
      )}

      {hasVault && (
        <SettingsSection title="Backup">
          <LinkRow
            to="/mnemonic-backup"
            title="Mnemonic backup"
            description="View your recovery phrase."
          />
          <LinkRow
            to="/backup-shares"
            title="Backup shares"
            description="Split the phrase into shares."
          />
        </SettingsSection>
      )}

      {hasVault && <ApiKeySection />}

      {hasVault && (
        <SettingsSection title="Danger zone" tone="danger">
          <div className="space-y-3 py-4">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div className="min-w-0 space-y-0.5">
                <p className="text-base font-medium leading-6 text-ink">
                  Delete vault
                </p>
                <p className="text-sm leading-5 text-muted-foreground">
                  Removes the wallet from this device. Your recovery phrase
                  can still restore it.
                </p>
              </div>
              {!deleteArmed && (
                <Button
                  type="button"
                  variant="destructive"
                  onClick={() => setDeleteArmed(true)}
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
                    onChange={(event) =>
                      setDeleteConfirmText(event.target.value)
                    }
                  />
                </div>
                <div className="flex flex-wrap gap-2">
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => {
                      setDeleteArmed(false);
                      setDeleteConfirmText("");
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
                        ? "Delete vault unavailable: type DELETE to confirm"
                        : "Delete vault"
                    }
                    onClick={() => void handleDeleteVault()}
                  >
                    Delete vault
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
      )}

      <SettingsSection title="Preferences">
        <LinkRow
          to="/networks"
          title="Networks"
          description="Chains and connections."
        />
      </SettingsSection>

      <div className="space-y-1 text-sm leading-5 text-muted-foreground">
        <p>Bawa Web Wallet · Version {APP_VERSION}</p>
        {hasVault && vaultHasPassword && (
          <p>Keys never leave this device.</p>
        )}
      </div>
    </section>
  );
}
