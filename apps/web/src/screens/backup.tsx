// backup.tsx — BackupScreen: mnemonic backup and backup shares.
//
// Recovery phrase / Backup shares tabs: Reveal is password-gated and
// shows the phrase (or the shares), with the backed-up state, recovery
// profiles and the redirect to the backup-shares flow. The phrase is
// only ever shown from the unlocked vault in memory — it is never
// written to disk or the network by this screen.

import { useEffect, useState, type FormEvent, type KeyboardEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import { useWakeLock } from './use-wake-lock';
import { useHideOnLeave } from '../ui/components/use-hide-on-leave';
import { useBeforeUnloadGuard } from './use-beforeunload-guard';
import { useWallet } from '../state/wallet-context';
import {
  exportUnlockedKeyBytes,
  hasVault,
  vaultProfiles,
  verifyVaultPassword,
  withMnemonic,
} from '../wallet/vault';
import {
  BACKUP_SHARE_SCHEMES,
  checkBackupShares,
  createBackupShares,
} from '../wallet/backup-shares';
import { readBackupDone, writeBackupDone } from '../wallet/backup-state';
import { isPassphraseUsed } from '../wallet/passphrase';
import { chainConfig, profileFor, SUPPORTED_CHAINS } from '../wallet/chains';
import { Badge } from '../ui/components/badge';
import { Button } from '../ui/components/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { CopyButton } from '../ui/components/copy-button';
import { RecoveryPhraseGrid } from '../ui/components/recovery-phrase-grid';
import { Label } from '../ui/components/label';
import { PasswordField } from '../ui/components/patterns';

// S3-A (P1 item 8): one Backup screen. Mnemonic backup and Backup
// shares were two routes; they are two tabs here — "Recovery phrase"
// and "Backup shares" — under /mnemonic-backup. /backup-shares
// redirects to /mnemonic-backup?tab=shares (see app.tsx), so the
// Security link and any saved link still land on the right tab.
//
// The reveal is password-gated when a password is set. With no password
// there is no password to check — the reveal asks for an explicit
// confirm instead, and says plainly that anyone with this device can see
// the words. The safety quiz is gone: its three questions always had the
// correct answer first, so it was friction without a check — Phantom and
// Trust Wallet gate the reveal on the password only. The guidance is one
// 4-line list, not the same facts twice. The "Backed up" state is set
// when the phrase is revealed or a set of shares is created, and shows
// here and on Wallets.

type BackupTab = 'phrase' | 'shares';

const BACKUP_TABS: ReadonlyArray<{ id: BackupTab; label: string }> = [
  { id: 'phrase', label: 'Recovery phrase' },
  { id: 'shares', label: 'Backup shares' },
];

const MAX_CHECK_BOXES = 5;

// One row per DISTINCT derivation profile across all 95 supported
// chains — the same dedup the create and import flows use when they
// store the vault's profileIds. The sixty-six chains with an EVM
// chain id share bawa-evm-bip44-v1, so they collapse to one "Ethereum" row; Solana,
// Litecoin and Dogecoin have their own profiles and get their own
// rows. The old four-chain list understated what the phrase
// recovers: a vault stores twenty-seven profiles, not four.
const BACKUP_PROFILES: readonly string[] = [
  ...new Set(SUPPORTED_CHAINS.map((chain) => profileFor(chain))),
];

// F3 (polish, I-07): every profile shows a human name — the display
// name of the first chain that uses it (Ethereum for the shared EVM
// profile, Cosmos Hub for bawa-cosmos-bip44-v1, and so on). Derived from
// the chain table, not a hand-kept map, so a future profile can never
// fall back to a bare internal ID. The ID stays as small secondary text
// under the name: it is what a restore log shows, and the user writing
// the profile down writes the name.
function profileLabel(profileId: string): string {
  const chain = SUPPORTED_CHAINS.find(
    (candidate) => profileFor(candidate) === profileId,
  );
  return chain !== undefined ? chainConfig(chain).displayName : profileId;
}

// Round 2: the four backup reminders are one compact list, not four
// large cards repeating the same "not verified" note. The section intro
// already says these are reminders this app cannot verify.
const guidanceItems = [
  { id: 'paper', label: 'On paper' },
  { id: 'offline', label: 'Offline, two places' },
  { id: 'sharing', label: 'Never shared' },
  { id: 'photo', label: 'Never photographed' },
];

type RevealStage = 'idle' | 'password' | 'confirm' | 'revealed';

function RecoveryPhrasePanel({
  profiles,
  onBackedUp,
}: {
  profiles: string[];
  onBackedUp: () => void;
}) {
  // Screens mocked in tests may omit this; only an explicit false means
  // "no password" — a password vault is the safe default.
  const { vaultHasPassword = true } = useWallet();
  const [stage, setStage] = useState<RevealStage>('idle');
  const [password, setPassword] = useState('');
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [revealError, setRevealError] = useState<string | null>(null);
  const [isVerifying, setIsVerifying] = useState(false);
  const [words, setWords] = useState<string[] | null>(null);
  // F3 (polish, I-08): the stored note is said once, above the list —
  // not on all 27 rows. Rows only carry a note when they are NOT
  // stored, which is the case that needs flagging.
  const storedCount = BACKUP_PROFILES.filter((profileId) =>
    profiles.includes(profileId),
  ).length;

  // Iter69: keep the screen awake while the phrase is revealed
  // for copying.
  useWakeLock(stage === 'revealed');
  // Iter79: leaving ends the reveal - switch tab or app and
  // the phrase hides; showing it again asks the password
  // again, exactly as the first reveal did.
  useHideOnLeave(stage === 'revealed', () => {
    setWords(null);
    setStage('idle');
  });

  // The phrase lives in panel state only while revealed; clear it on unmount.
  useEffect(() => () => {
    setWords(null);
  }, []);

  function handleReveal() {
    // The mnemonic is available only while the vault is unlocked (or
    // was created in this session). A vault that is locked — or that
    // could not unlock, e.g. created before the stored key existed —
    // has a verifiable password but no mnemonic in the closure, so
    // withMnemonic throws; report that instead of crashing the click.
    try {
      setWords(withMnemonic((mnemonic) => mnemonic.split(' ')));
      setRevealError(null);
      setStage('revealed');
      onBackedUp();
    } catch (cause) {
      setRevealError(
        cause instanceof Error ? cause.message : String(cause),
      );
    }
  }

  async function handleVerifyPassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isVerifying) return;
    setPasswordError(null);
    setRevealError(null);
    setIsVerifying(true);
    try {
      // The password is verified (trial decrypt, no state change) only
      // as a gate before the phrase may be shown. The BIP-39
      // passphrase is not asked for: it never leaves the session, no
      // vault API re-establishes it, and the phrase itself does not
      // depend on it.
      if (!(await verifyVaultPassword(password))) {
        setPasswordError('Incorrect password.');
        setPassword('');
        return;
      }
      setPassword('');
      // Password-only reveal (S3-A): no quiz stage. A correct
      // password shows the phrase straight away.
      handleReveal();
    } catch (cause) {
      setPasswordError(cause instanceof Error ? cause.message : String(cause));
      setPassword('');
    } finally {
      setIsVerifying(false);
    }
  }

  function handleHide() {
    setWords(null);
    setStage('idle');
  }

  // S1 (single-column stacked): intro, Reveal, Profiles and Guidance
  // stack full-width, one below another, at every width - no side by
  // side columns. The plain order-* classes govern the stack (intro,
  // reveal, profiles, guidance).
  return (
    <div className="flex flex-col space-y-4">
      {/* P3-A (style B): the phrase panel is flat — uniform radius,
          1px hairline borders. The shares panel and the tabs keep the
          existing treatment; that is P3-B. */}
      <Card className="order-1">
        <CardHeader>
          <CardDescription>
            {isPassphraseUsed()
              ? "Your words plus passphrase are the backup."
              : "Your recovery words are the only backup."}
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          <ol className="list-decimal space-y-1 pl-5 text-base leading-6">
            <li>Write them down, in order, on paper.</li>
            <li>
              Test recovery in a fresh browser profile, from{' '}
              <Link
                to="/import-wallet"
                className="font-medium underline underline-offset-4 py-3.5 -my-3.5"
              >
                Import wallet
              </Link>
              .
            </li>
          </ol>
          {isPassphraseUsed() && (
            <p className="text-base leading-6">
              Passphrase also required — words alone restore a different
              wallet. Keep both on paper.
            </p>
          )}
        </CardContent>
      </Card>

      {/* F3 (polish, I-10): at lg the Reveal column no longer sits
          beside the 27-row profiles list with a void under it. The
          grid is now intro (full width) / Reveal + Guidance side by
          side / Profiles full width below. Mobile order is unchanged
          (intro, Reveal, Profiles, Guidance) via the order-* classes;
          the lg:order-* classes place the desktop columns. */}
      <section aria-labelledby="backup-profiles" className="order-3 space-y-2">
        <h2 id="backup-profiles" className="font-semibold">
          Recovery profiles
        </h2>
          {/* Lane 5: the 27-row profile list used to sit between the
              intro and the Reveal section, pushing the reveal two
              screens down. The rows are internal derivation ids the
              user cannot act on without the words, so they collapse
              into a disclosure; the heading and the list stay in the
              DOM, unchanged. */}
          <details className="rounded-flat-lg border border-border bg-paper p-4">
            <summary className="cursor-pointer text-sm font-semibold text-ink min-h-11 py-3.5">
              Show profiles
            </summary>
            <p className="mt-2 text-base leading-6 text-ink">
              Back up the profile names with the words.
            </p>
            <p className="mt-2 text-sm leading-5 text-muted-foreground">
              {`${storedCount} of ${BACKUP_PROFILES.length} stored.`}
            </p>
            <ul className="mt-2 divide-y rounded-flat-sm border border-border bg-paper">
              {BACKUP_PROFILES.map((profileId) => {
                const stored = profiles.includes(profileId);
                return (
                  <li
                    key={profileId}
                    className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5 px-3 py-2"
                  >
                    <span className="min-w-0">
                      <span className="block text-base font-semibold text-ink">
                        {profileLabel(profileId)}
                      </span>
                      <span className="block break-all text-sm leading-relaxed text-muted-foreground">
                        {profileId}
                      </span>
                    </span>
                    {!stored && (
                      <span className="text-sm leading-relaxed text-ink">
                        Not stored — different addresses on restore.
                      </span>
                    )}
                  </li>
                );
              })}
            </ul>
          </details>
        </section>

        <section aria-label="Backup guidance" className="order-4 space-y-2">
          <p className="text-base text-ink">
            Reminders, not proof — the app can&apos;t verify them.
          </p>
          {/* S3-A: one 4-line list (Lane D §3 #170 / §4). The long
              bulleted list said the same four facts as this compact
              list, so it is deleted — not shortened. No check mark:
              these are reminders, not completed steps. F3 (polish,
              I-09): the en-dash markers are gone too — they read as
              unchecked boxes on a list the app cannot verify. */}
          <ul className="divide-y rounded-flat-sm border border-border bg-paper">
            {guidanceItems.map((item) => (
              <li
                key={item.id}
                className="px-3 py-2 text-base text-ink"
              >
                {item.label}
              </li>
            ))}
          </ul>
          {/* T43 (d): the backup screen states what an xpub alone
              cannot do. An extended public key restores watch-only
              monitoring, never spending access — spending is restored
              from the recovery words. */}
          <p className="text-base text-ink">
            An extended public key alone cannot recover spending
            access — it only restores watch-only monitoring. Spending
            access is restored from the recovery words.
          </p>
        </section>

      <section aria-labelledby="reveal-heading" className="order-2 space-y-3">
        <h2 id="reveal-heading" className="font-semibold">
          Reveal
        </h2>
        {stage === 'idle' && (
          <>
            <p className="text-sm leading-5 text-muted-foreground">
              {vaultHasPassword
                ? "Anyone with these words can spend. Check nobody is watching, recording or screen-sharing before you reveal them."
                : "Anyone with these words can spend. No password gates this reveal. Check nobody is watching, recording or screen-sharing before you reveal them."}
            </p>
            <Button
              onClick={() =>
                setStage(vaultHasPassword ? 'password' : 'confirm')
              }
              flat
            >
              Reveal phrase
            </Button>
          </>
        )}

        {stage === 'confirm' && (
          <div className="space-y-4">
            <p className="text-base leading-6">
              Anyone with this device can see the words once shown.
            </p>
            <div className="flex flex-wrap gap-3">
              <Button onClick={handleReveal} flat>
                Show words
              </Button>
              <Button
                type="button"
                variant="secondary"
                onClick={() => setStage('idle')}
                flat
              >
                Cancel
              </Button>
            </div>
            {revealError && (
              <p role="alert" className="text-base text-destructive">
                {revealError}
              </p>
            )}
          </div>
        )}

        {stage === 'password' && (
          <form onSubmit={handleVerifyPassword} className="space-y-4">
            {/* Iter57: the shared PasswordField, so this password
                gets the same Show/Hide toggle as lock, create,
                import and security — it was a raw masked input. */}
            <PasswordField
              id="reveal-password"
              label="Password"
              autoComplete="current-password"
              value={password}
              onChange={(event) => { setPassword(event.target.value); setPasswordError(null); }}
              disabled={isVerifying}
              aria-invalid={passwordError !== null}
              aria-describedby={passwordError ? 'reveal-error' : undefined}
            />

            {passwordError && (
              <p
                id="reveal-error"
                role="alert"
                className="text-base text-destructive"
              >
                {passwordError}
              </p>
            )}

            {/* L-7: the confirm stage has a Cancel back to idle; the
                password stage had none — a user who tapped Reveal by
                mistake could only leave the screen. Cancelling clears
                the typed password and both errors. */}
            <div className="flex flex-wrap gap-3">
              <Button type="submit" disabled={isVerifying} flat>
                {isVerifying ? 'Verifying…' : 'Verify'}
              </Button>
              <Button
                type="button"
                variant="secondary"
                disabled={isVerifying}
                onClick={() => {
                  setPassword('');
                  setPasswordError(null);
                  setRevealError(null);
                  setStage('idle');
                }}
                flat
              >
                Cancel
              </Button>
            </div>
            {revealError && (
              <p role="alert" className="text-base text-destructive">
                {revealError}
              </p>
            )}
          </form>
        )}

        {stage === 'revealed' && words !== null && (
          <div className="space-y-4">
            <p className="text-sm leading-5 text-muted-foreground">
              Write in order, then hide.
            </p>
            {/* P3-A (style B): flat, numbered, mono tiles — the shared
                phrase grid. Iter21: print-hidden — a revealed phrase
                must not reach a printer spool or print-to-PDF file;
                the guidance is to write it by hand. */}
            <div data-print-hide>
              <RecoveryPhraseGrid words={words} />
            </div>
            <p className="bawa-print-only text-base">
              Phrase hidden in print — write it by hand.
            </p>
            <div className="flex flex-wrap gap-3">
              <Button type="button" variant="secondary" onClick={handleHide} flat>
                Hide phrase
              </Button>
            </div>
            {/* DA-124: the warning belongs to the copy action itself —
                the clipboard holds all the words until it clears. */}
            <p className="text-sm text-muted-foreground">
              Write the words by hand. Clipboard managers and other apps can read copied text, so the phrase is not offered for copying.
            </p>
          </div>
        )}
      </section>
    </div>
  );
}

/**
 * Backup shares (N-of-M) for the vault key.
 *
 * The shares split the vault's raw key, never the recovery words. Creating a
 * set needs the vault unlocked; checking a set only needs the stored
 * envelope, so it works while the vault is locked too — the pasted
 * shares are proven by trial-decrypting the real vault, which is the
 * only verdict combine() cannot give on its own. Shares live in panel
 * state only: leaving the screen drops them, and nothing here writes a
 * share, a key, or a word to storage or logs.
 */
function BackupSharesPanel({ onBackedUp }: { onBackedUp: () => void }) {
  const { vaultState, vaultHasPassword = true } = useWallet();
  // A007: creating shares exports the vault key in split form, so it
  // asks again — the vault password when one is set, otherwise a
  // typed confirmation, mirroring the phrase-reveal gate.
  const [sharePassword, setSharePassword] = useState('');
  const [shareConfirm, setShareConfirm] = useState('');
  const [scheme, setScheme] = useState({ total: 3, threshold: 2 });
  const [shares, setShares] = useState<string[] | null>(null);
  // Iter79: shares show once and never again, so they are
  // not auto-hidden on leave like the phrase - that would
  // destroy the only copy mid-copy. A reload or tab close
  // while they are on screen warns first instead.
  useBeforeUnloadGuard(shares !== null);
  const [createError, setCreateError] = useState<string | null>(null);
  const [isCreating, setIsCreating] = useState(false);
  const [checkThreshold, setCheckThreshold] = useState(2);
  const [checkInputs, setCheckInputs] = useState<string[]>(['', '']);
  const [checkResult, setCheckResult] = useState<
    { ok: true } | { ok: false; reason: string } | null
  >(null);
  const [isChecking, setIsChecking] = useState(false);
  // Batch 13: a new set replaces the shares on screen, which then
  // never show again — that overwrite asks first.
  const [confirmReplace, setConfirmReplace] = useState(false);

  async function handleCreate() {
    if (isCreating) return;
    setCreateError(null);
    if (vaultHasPassword) {
      if (!(await verifyVaultPassword(sharePassword))) {
        setCreateError('Enter your vault password to create shares.');
        setSharePassword('');
        return;
      }
      setSharePassword('');
    } else if (shareConfirm !== 'CREATE SHARES') {
      setCreateError('Type CREATE SHARES to confirm creating shares.');
      return;
    }
    setShareConfirm('');
    setIsCreating(true);
    try {
      const keyBytes = await exportUnlockedKeyBytes();
      if (keyBytes === null) {
        // exportUnlockedKeyBytes returns null both when the vault is
        // locked and when the key export itself fails, so the vault
        // state at click time decides which message is honest. This
        // branch only renders while unlocked, so a null here is
        // normally an export failure, not a locked vault.
        setCreateError(
          vaultState === 'locked'
            ? 'Locked. Unlock, then create shares.'
            : 'Could not read vault key. Lock, unlock, retry.',
        );
        return;
      }
      try {
        const made = await createBackupShares(
          keyBytes,
          scheme.total,
          scheme.threshold,
        );
        setShares(made);
        setConfirmReplace(false);
        // S3-A: the check form defaults to the scheme just created
        // instead of asking again (Lane D §3, shares row).
        handleCheckThreshold(scheme.threshold);
        onBackedUp();
      } finally {
        // Wipe the raw key bytes as soon as the shares exist (or the
        // split failed): this local is the only copy, and letting it
        // go out of scope alone would leave the bytes in the buffer.
        keyBytes.fill(0);
      }
    } catch (cause) {
      setCreateError(
        cause instanceof Error ? cause.message : 'Could not create shares.',
      );
    } finally {
      setIsCreating(false);
    }
  }

  function handleHideShares() {
    setShares(null);
    setConfirmReplace(false);
  }

  function handleCheckThreshold(value: number) {
    setCheckThreshold(value);
    setCheckResult(null);
    setCheckInputs((previous) => {
      if (previous.length >= value) return previous;
      return [
        ...previous,
        ...Array<string>(value - previous.length).fill(''),
      ];
    });
  }

  function handleCheckInput(index: number, value: string) {
    setCheckInputs((previous) =>
      previous.map((entry, entryIndex) =>
        entryIndex === index ? value : entry,
      ),
    );
  }

  function handleAddCheckBox() {
    if (checkInputs.length >= MAX_CHECK_BOXES) return;
    setCheckInputs((previous) => [...previous, '']);
  }

  function handleRemoveCheckBox(index: number) {
    if (checkInputs.length <= 2) return;
    setCheckInputs((previous) =>
      previous.filter((_, entryIndex) => entryIndex !== index),
    );
  }

  async function handleCheck(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isChecking) return;
    setIsChecking(true);
    setCheckResult(null);
    try {
      setCheckResult(await checkBackupShares(checkInputs, checkThreshold));
    } catch (cause) {
      setCheckResult({
        ok: false,
        reason:
          cause instanceof Error
            ? cause.message
            : 'Those shares could not be checked.',
      });
    } finally {
      setIsChecking(false);
    }
  }

  // S1 (single-column stacked): the intro sits above Create / Check,
  // stacked full-width - no side-by-side columns.
  return (
    <div className="space-y-4">
      <Card>
        <CardHeader>
          <CardDescription>
            {'Backup key, split: any ' + scheme.threshold + ' of ' + scheme.total + ' shares verify this backup; one alone cannot.'}
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          {/* S3-A: the intro was four bullets; the first three are
              deleted (Lane D §4) and only the fourth stays, shortened
              to one line. The header already says the shares split
              the key, not the words. */}
          {/* F3 (polish, I-13): the password-change consequence voids
              every share about to be created, so it is its own callout,
              not a second sentence in a housekeeping note. */}
          <p
            role="note"
            className="rounded-flat-sm border border-ink bg-sun/40 px-3 py-2 text-base leading-6 text-ink"
          >
            Password change cancels all sets; new sets don&apos;t cancel old.
            Create fresh shares after.
          </p>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Create shares</CardTitle>
          {vaultState === 'locked' && (
            <CardDescription>
              Locked. Unlock to create; checking works locked.
            </CardDescription>
          )}
        </CardHeader>
        <CardContent className="space-y-4">
          {vaultState === 'locked' ? (
            <Button asChild size="wrap">
              <Link to="/lock">Unlock</Link>
            </Button>
          ) : (
            <>
              <fieldset disabled={isCreating} className="space-y-2">
                <legend className="text-sm font-semibold">Shares</legend>
                {BACKUP_SHARE_SCHEMES.map((option) => (
                  <label
                    key={option.label}
                    className="flex min-h-11 cursor-pointer items-center gap-2 rounded-flat-sm border border-ink bg-paper px-3 text-base text-ink hover:bg-sun"
                  >
                    <input
                      type="radio"
                      name="backup-share-scheme"
                      value={option.label}
                      checked={
                        scheme.total === option.total &&
                        scheme.threshold === option.threshold
                      }
                      onChange={() =>
                        setScheme({
                          total: option.total,
                          threshold: option.threshold,
                        })
                      }
                      className="size-5 shrink-0 accent-ink"
                    />
                    {/* F3 (polish, I-11): the tail ("any 2 verify the
                        vault") never wraps — it orphaned "vault" alone
                        on line 2 at mobile. The whole label text is one
                        span inside the flex label: bare text runs would
                        become separate anonymous flex items and sit
                        side by side instead of wrapping as a sentence. */}
                    <span>{option.label}</span>
                  </label>
                ))}
              </fieldset>
              {vaultHasPassword ? (
                <PasswordField
                  id="backup-shares-password"
                  label="Vault password"
                  autoComplete="current-password"
                  value={sharePassword}
                  onChange={(event) => setSharePassword(event.target.value)}
                  hint="Asked again before shares are created, like revealing the phrase."
                />
              ) : (
                <div className="space-y-2">
                  <Label htmlFor="backup-shares-confirm">
                    Type CREATE SHARES to confirm
                  </Label>
                  <input
                    id="backup-shares-confirm"
                    type="text"
                    value={shareConfirm}
                    onChange={(event) => setShareConfirm(event.target.value)}
                    autoComplete="off"
                    autoCapitalize="characters"
                    className="min-h-11 w-full rounded-flat-sm border border-ink bg-paper px-3 text-base text-ink"
                  />
                </div>
              )}
              {confirmReplace ? (
                <div className="space-y-3">
                  <p role="alert" className="text-base leading-6 text-ink">
                    Replace the shares shown below? They won&apos;t show again.
                  </p>
                  <div className="flex flex-wrap gap-3">
                    <Button
                      type="button"
                      variant="destructive"
                      onClick={handleCreate}
                      disabled={isCreating}
                    >
                      {isCreating ? 'Creating…' : 'Replace shares'}
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      onClick={() => setConfirmReplace(false)}
                      disabled={isCreating}
                    >
                      Cancel
                    </Button>
                  </div>
                </div>
              ) : (
                <Button
                  type="button"
                  onClick={() =>
                    shares !== null ? setConfirmReplace(true) : void handleCreate()
                  }
                  disabled={isCreating}
                >
                  {isCreating ? 'Creating…' : 'Create shares'}
                </Button>
              )}
            </>
          )}
          {createError && (
            <p role="alert" className="text-base text-destructive">
              {createError}
            </p>
          )}
          {shares !== null && (
            <>
            <p className="bawa-print-only text-base">
              Backup shares hidden in print — save them by hand.
            </p>
            <div className="space-y-3" data-print-hide>
              <p className="text-sm leading-5 text-muted-foreground">
                Save now — won&apos;t show again. Clipboard clears in 60
                seconds.
              </p>
              <ol className="space-y-4">
                {shares.map((share, index) => (
                  <li
                    key={`${index}-${share.slice(0, 12)}`}
                    className="space-y-2 rounded-flat-sm border border-ink bg-paper p-3"
                  >
                    <p className="text-base font-semibold">
                      Share {index + 1}/{shares.length}
                    </p>
                    <QRCodeSVG
                      value={share}
                      size={128}
                      marginSize={2}
                      level="M"
                      fgColor="#2B2B2B"
                      bgColor="#FFFDF7"
                      title={`Backup share ${index + 1} of ${shares.length}`}
                      aria-label={`QR code for backup share ${index + 1} of ${shares.length}`}
                    />
                    <label
                      className="sr-only"
                      htmlFor={`backup-share-${index}`}
                    >
                      Share {index + 1} of {shares.length} text
                    </label>
                    <textarea
                      id={`backup-share-${index}`}
                      readOnly
                      translate="no"
                      autoComplete="off"
                      spellCheck={false}
                      autoCapitalize="off"
                      autoCorrect="off"
                      rows={3}
                      value={share}
                      className="w-full rounded-flat-sm border border-ink bg-paper px-3 py-2 font-mono text-sm break-all"
                    />
                    {/* M-06: a share is key material — it copies
                        through the sensitive CopyButton, which clears
                        the clipboard after 60 seconds like the
                        recovery-phrase copy above. */}
                    <CopyButton
                      value={share}
                      label={`Copy share ${index + 1}`}
                      sensitive
                    />
                  </li>
                ))}
              </ol>
              <Button type="button" variant="secondary" onClick={handleHideShares}>
                Hide shares
              </Button>
            </div>
            </>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Check shares</CardTitle>
        </CardHeader>
        <CardContent>
          <form onSubmit={handleCheck} className="space-y-4">
            <div className="space-y-2">
              <Label htmlFor="check-threshold">Shares needed</Label>
              <select
                id="check-threshold"
                value={checkThreshold}
                onChange={(event) =>
                  handleCheckThreshold(Number(event.target.value))
                }
                disabled={isChecking}
                className="min-h-11 w-full rounded-flat-sm border border-ink bg-paper px-3 py-2 text-base"
              >
                <option value={2}>2</option>
                <option value={3}>3</option>
              </select>
            </div>
            {checkInputs.map((value, index) => (
              <div key={index} className="space-y-2">
                <div className="flex items-baseline justify-between gap-2">
                  <Label htmlFor={`check-share-${index}`}>
                    Share {index + 1}
                  </Label>
                  {checkInputs.length > 2 && (
                    <Button
                      type="button"
                      variant="secondary"
                      size="wrap"
                      onClick={() => handleRemoveCheckBox(index)}
                    >
                      Remove
                    </Button>
                  )}
                </div>
                <textarea
                  id={`check-share-${index}`}
                  autoComplete="off"
                  spellCheck={false}
                  autoCapitalize="off"
                  autoCorrect="off"
                  rows={3}
                  value={value}
                  onChange={(event) =>
                    handleCheckInput(index, event.target.value)
                  }
                  disabled={isChecking}
                  // Editable paste box stays text-base: below 16px
                  // iOS Safari zooms on focus. Read-only share boxes
                  // are text-sm (the 14px floor).
                  className="w-full rounded-flat-sm border border-ink bg-paper px-3 py-2 font-mono text-base break-all"
                />
              </div>
            ))}
            {checkInputs.length < MAX_CHECK_BOXES && (
              <Button
                type="button"
                variant="secondary"
                onClick={handleAddCheckBox}
                disabled={isChecking}
              >
                Add share
              </Button>
            )}
            <Button type="submit" disabled={isChecking}>
              {isChecking ? 'Checking…' : 'Check shares'}
            </Button>
            {checkResult !== null && (
              <p
                role={checkResult.ok ? 'status' : 'alert'}
                className={
                  checkResult.ok
                    ? 'text-base text-ink'
                    : 'text-base text-destructive'
                }
              >
                {checkResult.ok
                  ? 'Shares match this vault.'
                  : checkResult.reason}
              </p>
            )}
          </form>
        </CardContent>
      </Card>
    </div>
  );
}

export function BackupScreen() {
  const [searchParams, setSearchParams] = useSearchParams();
  const activeTab: BackupTab =
    searchParams.get('tab') === 'shares' ? 'shares' : 'phrase';
  // The gate reads storage directly, like the old mnemonic screen:
  // the tabs and both panels only exist with a vault.
  const [profiles] = useState<string[] | null>(() =>
    hasVault() ? vaultProfiles() : null,
  );
  const [backedUp, setBackedUp] = useState<boolean>(() => readBackupDone());

  function setTab(tab: BackupTab): void {
    setSearchParams(
      tab === 'phrase' ? {} : { tab: 'shares' },
      { replace: true },
    );
  }

  // Lane G1: the phrase tab is long (profiles disclosure, guidance),
  // so switching tabs from mid-page used to land with the panel
  // heading cut above the viewport. Bring the panel into view on
  // every tab change — the payment-create idiom (Lane 6A).
  useEffect(() => {
    document.getElementById('backup-panel')?.scrollIntoView?.();
  }, [activeTab]);

  function markBackedUp(): void {
    writeBackupDone();
    setBackedUp(true);
  }

  function handleTabKeyDown(
    event: KeyboardEvent<HTMLButtonElement>,
    tab: BackupTab,
  ): void {
    if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
    event.preventDefault();
    const index = BACKUP_TABS.findIndex((entry) => entry.id === tab);
    const next =
      event.key === 'Home'
        ? BACKUP_TABS[0]!
        : event.key === 'End'
          ? BACKUP_TABS[BACKUP_TABS.length - 1]!
          : BACKUP_TABS[
              (index + (event.key === 'ArrowRight' ? 1 : BACKUP_TABS.length - 1)) %
                BACKUP_TABS.length
            ]!;
    setTab(next.id);
    document.getElementById(`backup-${next.id}-tab`)?.focus();
  }

  // One shared empty state (Lane D §3 #170): both old screens had
  // the same "nothing to back up" copy. No tabs without a vault.
  if (profiles === null) {
    return (
      <div className="space-y-4">
        <h1 className="text-2xl font-bold leading-8 text-ink">Backup</h1>
        <p className="text-base leading-6">Nothing to back up yet.</p>
        <Button asChild size="lg">
          <Link to="/create-wallet">Create wallet</Link>
        </Button>
      </div>
    );
  }

  return (
    <div id="backup-panel" className="space-y-4">
      <div className="flex flex-wrap items-center gap-2">
        <h1 className="text-2xl font-bold leading-8 text-ink">Backup</h1>
        {backedUp && (
          <Badge variant="success">Backup step done</Badge>
        )}
      </div>
      {/* Tabs use the Networks family-tabs pattern (role=tablist,
          roving tabIndex, arrow-key nav, 44px, sun = selected). */}
      <div
        role="tablist"
        aria-label="Backup"
        className="flex flex-wrap gap-1 rounded-flat-lg border border-ink bg-paper p-1"
      >
        {BACKUP_TABS.map((tab) => (
          <button
            key={tab.id}
            id={`backup-${tab.id}-tab`}
            type="button"
            role="tab"
            aria-selected={activeTab === tab.id}
            aria-controls={`backup-${tab.id}-panel`}
            tabIndex={activeTab === tab.id ? 0 : -1}
            onClick={() => setTab(tab.id)}
            onKeyDown={(event) => handleTabKeyDown(event, tab.id)}
            className={`min-h-11 rounded-flat-sm px-3 py-2 text-sm font-semibold transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ink ${
              activeTab === tab.id
                ? 'bg-sun text-ink'
                : 'text-ink hover:bg-sun'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'phrase' ? (
        <div
          role="tabpanel"
          id="backup-phrase-panel"
          aria-labelledby="backup-phrase-tab"
        >
          <RecoveryPhrasePanel profiles={profiles} onBackedUp={markBackedUp} />
        </div>
      ) : (
        <div
          role="tabpanel"
          id="backup-shares-panel"
          aria-labelledby="backup-shares-tab"
        >
          <BackupSharesPanel onBackedUp={markBackedUp} />
        </div>
      )}

      <Link to="/" className="inline-flex min-h-11 items-center text-sm underline underline-offset-4">
        Back
      </Link>
    </div>
  );
}
