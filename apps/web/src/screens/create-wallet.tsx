// The mnemonic lives in this screen's local state ONLY during write-down
// and confirmation, never in context, storage or logs. It is cleared on
// unmount, on any error path, and immediately after the vault is created.
// No secret is ever logged.
import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { createWallet } from '../wallet/core';
import { createVault, hasVault } from '../wallet/vault';
import { writeBackupDone } from '../wallet/backup-state';
import {
  PASSPHRASE_NFKD_MIGRATION_WARNING,
  setPassphraseUsed,
} from '../wallet/passphrase';
import { profileFor, SUPPORTED_CHAINS } from '../wallet/chains';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Button } from '../ui/components/button';
import { WalletReadyActions } from './wallet-ready-actions';
import { useWakeLock } from './use-wake-lock';
import { useHideOnLeave } from '../ui/components/use-hide-on-leave';
import { useBeforeUnloadGuard } from './use-beforeunload-guard';
import { CopyButton } from '../ui/components/copy-button';
import { RecoveryPhraseGrid } from '../ui/components/recovery-phrase-grid';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { Checkbox } from '../ui/components/checkbox';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { passwordStrengthHint } from '../ui/password-strength';
import {
  NO_PASSWORD_ACKNOWLEDGEMENT,
  isNoPasswordChoice,
  vaultPasswordChoice,
} from '../ui/vault-password-choice';
import {
  Disclosure,
  PageHeader,
  PasswordField,
  Stepper,
} from '../ui/components/patterns';

// Lane J (perf): the wallet engine is dynamic-imported here, not
// statically imported, so the 2.9 MB engine chunk never joins the
// first-paint modulepreload graph (CreateWalletScreen is an eager
// route). The promise cache inside loadCore still shares one download
// across this mount preload and Generate (there is no idle warm-up:
// see main.tsx).
async function loadEngineCore() {
  const { loadCore } = await import('../engine/boundary');
  return loadCore();
}

function yieldFrame(): Promise<void> {
  // One macrotask yield: lets React commit the progress label before the
  // next (async) stage starts. requestAnimationFrame is deliberately NOT
  // used: it never fires in a background tab or a non-visual environment
  // (jsdom), which would stall the flow; the paint still happens while
  // the following stage awaits its (off-main-thread) work.
  return new Promise<void>((resolve) => {
    setTimeout(() => resolve(undefined), 0);
  });
}

const RISK_CHECKS: readonly string[] = [
  'Only this phrase restores my wallet. Bawa cannot reset it.',
  'I\'ll write it on paper, in order.',
  'I\'ll never photograph, share or paste it.',
];
const CREATE_STEPS = ['Password', 'Phrase', 'Confirm', 'Done'] as const;
const CONFIRM_WORD_COUNT = 3;

type Step = 1 | 2 | 3 | 4;

function pickConfirmPositions(wordCount: number, count: number): number[] {
  const positions = new Set<number>();
  const random = new Uint32Array(count * 2);
  globalThis.crypto.getRandomValues(random);
  let cursor = 0;
  while (positions.size < count && cursor < random.length) {
    positions.add(random[cursor] as number % wordCount);
    cursor += 1;
  }
  // Extremely unlikely fallback: fill from the start.
  for (let index = 0; positions.size < count && index < wordCount; index += 1) {
    positions.add(index);
  }
  return [...positions].sort((a, b) => a - b);
}

export function CreateWalletScreen() {
  const { refreshVaultAccounts, resetReceiveRotation = () => {} } = useWallet();
  const [step, setStep] = useState<Step>(1);

  // Lane G1: each step's form is tall enough that the user clicks its
  // action from mid-page, so the next step used to land with its
  // heading cut above the viewport. Bring the step panel into view on
  // every step change — the payment-create idiom (Lane 6A).
  useEffect(() => {
    document.getElementById('create-step-panel')?.scrollIntoView?.();
  }, [step]);
  const [vaultExists, setVaultExists] = useState(false);
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  // Empty password is a deliberate, acknowledged choice — never a
  // silent default (see ui/vault-password-choice.ts).
  const [noPasswordAcknowledged, setNoPasswordAcknowledged] =
    useState(false);
  // Whether the just-created vault was created without a password, so the
  // "Your wallet is ready" card can say so plainly.
  const [createdWithoutPassword, setCreatedWithoutPassword] = useState(false);
  // Optional BIP-39 passphrase (25th word): never stored. Distinct from the vault password.
  const [passphrase, setPassphrase] = useState('');
  const [mnemonic, setMnemonic] = useState<string | null>(null);
  const [confirmPositions, setConfirmPositions] = useState<number[]>([]);
  const [confirmInputs, setConfirmInputs] = useState<Record<number, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  // Q3 (DECISIONS §61 follow-up): true only from "Confirm and create
  // wallet" until createVault settles — the window in which leaving
  // the page would silently abort vault creation. While true, the
  // browser warns before leaving; it lifts the moment the vault is
  // persisted (or creation fails), so the address derivation after it
  // is never guarded.
  const [isSavingVault, setIsSavingVault] = useState(false);
  useBeforeUnloadGuard(isSavingVault);
  const [progress, setProgress] = useState<string | null>(null);
  // Risk check (step 2, Rabby-style): the phrase is generated on password
  // submit but is NOT rendered until the user has ticked all three
  // acknowledgements and continued. Reset on every new phrase, so an
  // acknowledgement never carries over to a different phrase.
  const [riskChecks, setRiskChecks] = useState<boolean[]>([false, false, false]);
  const [riskAcknowledged, setRiskAcknowledged] = useState(false);
  const [phraseVisible, setPhraseVisible] = useState(false);
  // Iter69: keep the screen awake while the phrase is shown
  // for copying onto paper.
  useWakeLock(phraseVisible);
  // Iter79: leaving ends the reveal (see backup.tsx); the
  // phrase can be shown again with the same Reveal tap.
  useHideOnLeave(phraseVisible, () => setPhraseVisible(false));
  const [phraseSeen, setPhraseSeen] = useState(false);
  const allRisksChecked = riskChecks.every(Boolean);

  useEffect(() => {
    // Preload the engine while the user types. Failure is fine because
    // handleGenerate loads it on demand.
    void loadEngineCore().catch(() => {});

    // Clear the mnemonic when the screen unmounts.
    return () => {
      setMnemonic(null);
    };
  }, []);

  useEffect(() => {
    setVaultExists(hasVault());
  }, []);

  const words = mnemonic === null ? [] : mnemonic.split(' ');

  async function handleGenerate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isBusy) return;
    setError(null);
    if (hasVault()) {
      setVaultExists(true);
      return;
    }
    // The password is optional (owner order 2026-11-28), but both
    // fields empty now needs the explicit acknowledgement below:
    // a no-password vault can be opened (and spent from) by anyone
    // with this device or a copy of its browser storage. A password
    // that IS set must be at least 8 characters and match its repeat.
    const choice = vaultPasswordChoice(
      password,
      confirmPassword,
      noPasswordAcknowledged,
    );
    if (
      choice.state !== 'password-set' &&
      choice.state !== 'no-password-acknowledged'
    ) {
      setError(choice.error);
      return;
    }
    setIsBusy(true);
    try {
      setProgress('Preparing your wallet…');
      await yieldFrame();
      await loadEngineCore();

      setProgress('Generating phrase…');
      await yieldFrame();
      const generated = await createWallet();
      const generatedWords = generated.split(' ');
      if (generatedWords.length !== 24) {
        throw new Error('Wallet generation returned an unexpected word count.');
      }
      setMnemonic(generated);
      setRiskChecks([false, false, false]);
      setRiskAcknowledged(false);
      setPhraseVisible(false);
      setPhraseSeen(false);
      setConfirmPositions(pickConfirmPositions(24, CONFIRM_WORD_COUNT));
      setConfirmInputs({});
      setStep(2);
    } catch {
      setMnemonic(null);
      setError('The wallet could not be generated. Please try again.');
    } finally {
      setProgress(null);
      setIsBusy(false);
    }
  }

  async function handleConfirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isBusy || mnemonic === null) return;
    setError(null);
    const allCorrect = confirmPositions.every((position) => {
      const entered = (confirmInputs[position] ?? '').trim().toLowerCase();
      return entered.length > 0 && entered === words[position];
    });
    if (!allCorrect) {
      setError(
        'Those words do not match your phrase. Check your paper copy and try again.',
      );
      return;
    }
    setIsBusy(true);
    setIsSavingVault(true);
    try {
      setProgress('Encrypting wallet…');
      await yieldFrame();
      const profileIds = [...new Set(SUPPORTED_CHAINS.map((chain) => profileFor(chain)))];
      await createVault(mnemonic, password, profileIds, passphrase);
      // The vault is persisted now — the guard lifts before the
      // (recoverable on next load) address derivation below.
      setIsSavingVault(false);
      // A new phrase starts HD receive rotation at index 0.
      resetReceiveRotation();
      setMnemonic(null);
      setCreatedWithoutPassword(password.length === 0);
      setPassword('');
      setConfirmPassword('');
      setPassphraseUsed(passphrase.length > 0);
      setProgress('Deriving addresses…');
      await yieldFrame();
      await refreshVaultAccounts();
      // S3-A follow-up: the phrase was shown in step 2 and confirmed
      // in step 3, so a completed Create is itself the backup step on
      // this device — record it so Wallets shows "Backed up" instead
      // of the nudge. Only on success: a failed Create leaves the
      // flag unset.
      writeBackupDone();
      setPassphrase('');
      setStep(4);
    } catch {
      // The mnemonic is already cleared above when creation succeeded;
      // clear again on any failure so no copy lingers.
      setMnemonic(null);
      setError(
        'The wallet could not be saved. Please try again.',
      );
    } finally {
      setIsBusy(false);
      setProgress(null);
      setIsSavingVault(false);
    }
  }

  if (vaultExists) {
    return (
      <section aria-label="A wallet already exists" className="mx-auto w-full max-w-[640px] space-y-6">
        <PageHeader title="A wallet already exists" />
        <Card>
          <CardContent className="space-y-4 px-6 py-6 max-desktop:px-4">
            <p className="text-base leading-6 text-ink">
              Add an account in Wallets. Another phrase needs this wallet
              deleted in Security — without its phrase, that loses it.
            </p>
            <div className="flex flex-wrap gap-3">
              <Button asChild size="lg">
                <Link to="/wallets" aria-label="Go to Wallets">Wallets</Link>
              </Button>
              <Button asChild variant="secondary" size="lg">
                <Link to="/security">Security</Link>
              </Button>
            </div>
          </CardContent>
        </Card>
      </section>
    );
  }

  return (
    <section aria-labelledby="create-wallet-title" className="mx-auto w-full max-w-[640px] space-y-6">
      <div className="space-y-4">
        <h1 id="create-wallet-title" className="text-2xl font-bold leading-8 text-ink">
          Create a wallet
        </h1>
        <Stepper steps={CREATE_STEPS} current={step} ariaLabel="Creation progress" />
      </div>

      <div id="create-step-panel" className="space-y-4">
        {error !== null && (
          <Alert variant="destructive" flat>
            <AlertDescription>{error}</AlertDescription>
          </Alert>
        )}

        {step === 1 && (
          <Card>
            <CardHeader>
              <CardTitle>Password (optional)</CardTitle>
              <CardDescription>
                Recommended. Without one, anyone with this device or a
                copy of its browser storage can open this wallet and
                spend from it.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <form className="space-y-4" noValidate onSubmit={(event) => void handleGenerate(event)}>
                <fieldset disabled={isBusy} className="space-y-4">
                  <PasswordField
                    id="vault-password"
                    label="Password"
                    autoComplete="new-password"
                    value={password}
                    onChange={(event) => { setPassword(event.target.value); setError(null); }}
                    hint={passwordStrengthHint(password) ?? 'Empty = no password (tick below). Min. 8 characters.'}
                  />
                  <PasswordField
                    id="vault-password-confirm"
                    label="Repeat password"
                    autoComplete="new-password"
                    value={confirmPassword}
                    onChange={(event) => { setConfirmPassword(event.target.value); setError(null); }}
                  />
                  {isNoPasswordChoice(password, confirmPassword) && (
                    <label className="flex min-h-11 items-start gap-3 text-sm">
                      <input
                        id="no-password-acknowledgement"
                        type="checkbox"
                        className="mt-1 h-5 w-5 shrink-0"
                        checked={noPasswordAcknowledged}
                        onChange={(event) => {
                          setNoPasswordAcknowledged(event.target.checked);
                          setError(null);
                        }}
                      />
                      <span>{NO_PASSWORD_ACKNOWLEDGEMENT}</span>
                    </label>
                  )}
                  <Disclosure title="Advanced">
                    <PasswordField
                      id="vault-passphrase"
                      label="BIP-39 passphrase (optional)"
                      autoComplete="off"
                      value={passphrase}
                      onChange={(event) => { setPassphrase(event.target.value); setError(null); }}
                      hint={`Not your vault password, never stored. Different passphrase = different wallet; forgotten = funds unreachable. ${PASSPHRASE_NFKD_MIGRATION_WARNING}`}
                    />
                  </Disclosure>
                  <Button type="submit" size="lg" className="w-full">
                    {isBusy ? (progress ?? 'Generating…') : 'Generate recovery phrase'}
                  </Button>
                </fieldset>
              </form>
              <p className="mt-4 text-sm leading-5 text-muted-foreground">
                <Link to="/import-wallet?mode=watch-only" aria-label="Watch a wallet instead" className="font-medium text-ink underline underline-offset-4 py-3.5 -my-3.5">
                  Watch-only
                </Link>
              </p>
            </CardContent>
          </Card>
        )}

        {step === 2 && mnemonic !== null && !riskAcknowledged && (
          <Card>
            <CardHeader>
              <CardTitle>Before you see your phrase</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <fieldset className="space-y-2">
                <legend className="sr-only">Recovery phrase risks</legend>
                {RISK_CHECKS.map((text, index) => (
                  <div key={index} className="flex items-start gap-3">
                    <Checkbox
                      id={`risk-check-${index}`}
                      checked={riskChecks[index] ?? false}
                      onCheckedChange={(checked) =>
                        setRiskChecks((previous) =>
                          previous.map((value, position) =>
                            position === index ? checked === true : value,
                          ),
                        )
                      }
                      className="mt-0.5"
                    />
                    <Label htmlFor={`risk-check-${index}`} weight="normal" className="min-h-11">
                      {text}
                    </Label>
                  </div>
                ))}
              </fieldset>
              <Button
                type="button"
                disabled={!allRisksChecked}
                size="lg"
                flat
                className="w-full"
                onClick={() => setRiskAcknowledged(true)}
              >
                Show phrase
              </Button>
              <Button
                type="button"
                variant="secondary"
                size="lg"
                flat
                className="w-full"
                onClick={() => {
                  setMnemonic(null);
                  setRiskChecks([false, false, false]);
                  setRiskAcknowledged(false);
                  setPhraseVisible(false);
                  setStep(1);
                }}
                aria-label="Back to password"
              >
                Back
              </Button>
            </CardContent>
          </Card>
        )}

        {step === 2 && mnemonic !== null && riskAcknowledged && (
          <Card>
            <CardHeader>
              <CardTitle>Write down your recovery phrase</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <Alert flat>
                <AlertDescription>
                  Anyone with these words can take your funds. Never
                  photograph, share or paste them.
                </AlertDescription>
              </Alert>
              {phraseVisible ? (
                <>
                  {/* Iter22: print-hidden like the Backup reveal —
                      a revealed phrase must not reach a printer
                      spool or print-to-PDF file. */}
                  <div data-print-hide>
                    <RecoveryPhraseGrid words={words} />
                  </div>
                  <p className="bawa-print-only text-base">
                    Phrase hidden in print — write it by hand.
                  </p>
                  <div className="space-y-2">
                    <CopyButton
                      value={mnemonic}
                      label="Copy all 24 words"
                      copyLabel="Copy"
                      flat
                      sensitive
                    />
                  </div>
                </>
              ) : (
                <p className="rounded-flat-lg border border-border bg-paper px-4 py-8 text-center text-sm leading-5 text-muted-foreground">
                  Hidden — reveal only in private.
                </p>
              )}
              <Button
                type="button"
                variant="secondary"
                size="lg"
                flat
                className="w-full"
                aria-pressed={phraseVisible}
                onClick={() => { setPhraseVisible((visible) => !visible); setPhraseSeen(true); }}
              >
                {phraseVisible ? 'Hide phrase' : 'Reveal phrase'}
              </Button>
              <Button
                type="button"
                size="lg"
                flat
                className="w-full"
                disabled={!phraseSeen}
                onClick={() => setStep(3)}
              >
                Written down
              </Button>
              <Button
                type="button"
                variant="secondary"
                size="lg"
                flat
                className="w-full"
                onClick={() => {
                  setPhraseVisible(false);
                  setRiskAcknowledged(false);
                }}
                aria-label="Back to risk check"
              >
                Back
              </Button>
            </CardContent>
          </Card>
        )}

        {step === 3 && mnemonic !== null && (
          <Card>
            <CardHeader>
              <CardTitle>Confirm phrase</CardTitle>
              <CardDescription>
                From your paper copy.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <form className="space-y-4" noValidate onSubmit={(event) => void handleConfirm(event)}>
                {/* Iter22: typed confirm words are phrase words —
                    never printed. */}
                <p className="bawa-print-only text-base">
                  Confirm words hidden in print.
                </p>
                <fieldset disabled={isBusy} className="space-y-4" data-print-hide>
                  {confirmPositions.map((position) => (
                    <div key={position} className="space-y-2">
                      <Label htmlFor={`confirm-word-${position}`}>
                        {`Word ${position + 1}`}
                      </Label>
                      <Input
                        id={`confirm-word-${position}`}
                        autoComplete="off"
                        autoCapitalize="none"
                        spellCheck={false}
                        value={confirmInputs[position] ?? ''}
                        onChange={(event) =>
                          setConfirmInputs((previous) => ({
                            ...previous,
                            [position]: event.target.value,
                          }))
                        }
                      />
                    </div>
                  ))}
                  <Button type="submit" size="lg" className="w-full">
                    {isBusy ? (progress ?? 'Saving…') : 'Create wallet'}
                  </Button>
                </fieldset>
              </form>
              <div className="mt-4 flex flex-wrap gap-3">
                <Button
                  type="button"
                  variant="secondary"
                  size="lg"
                  flat
                  onClick={() => setStep(2)}
                  aria-label="Back to phrase"
                >
                  Back
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  size="lg"
                  flat
                  onClick={() => {
                    setMnemonic(null);
                    setConfirmPositions([]);
                    setConfirmInputs({});
                    setRiskChecks([false, false, false]);
                    setRiskAcknowledged(false);
                    setPhraseVisible(false);
                    setError(null);
                    setStep(1);
                  }}
                >
                  Start over
                </Button>
              </div>
            </CardContent>
          </Card>
        )}

        {step === 4 && (
          <Card>
            <CardHeader>
              <CardTitle>Your wallet is ready</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <p className="text-base leading-6 text-ink">
                {createdWithoutPassword
                  ? 'No password set: anyone with this device or a copy of its browser storage can open this wallet and spend from it. Your paper phrase is the only way back.'
                  : 'Your paper phrase is the only way back.'}
              </p>
              <div className="flex flex-col gap-3">
                <Button asChild size="lg" className="w-full">
                  <Link to="/">Go to wallet</Link>
                </Button>
                <Button asChild variant="secondary" size="lg" className="w-full">
                  <Link to="/receive">Receive</Link>
                </Button>
                <WalletReadyActions />
              </div>
            </CardContent>
          </Card>
        )}
      </div>
    </section>
  );
}
