// The mnemonic lives in this screen's local state ONLY during write-down
// and confirmation, never in context, storage or logs. It is cleared on
// unmount, on any error path, and immediately after the vault is created.
// No secret is ever logged.
import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { BawaIcon } from '../ui/components/icons';
import { useWallet } from '../state/wallet-context';
import { createWallet } from '../wallet/core';
import { createVault, hasVault } from '../wallet/vault';
import { writeBackupDone } from '../wallet/backup-state';
import { setPassphraseUsed } from '../wallet/passphrase';
import { profileFor, SUPPORTED_CHAINS } from '../wallet/chains';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Button } from '../ui/components/button';
import { WalletReadyActions } from './wallet-ready-actions';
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
import { StepCard } from '../ui/components/step-card';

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

const MIN_PASSWORD_LENGTH = 8;
const RISK_CHECKS: readonly string[] = [
  'My recovery phrase is the only way to recover this wallet. If I lose it, no one can recover it for me. Bawa cannot reset it.',
  'I\'ll write them on paper, in order.',
  'I\'ll never photo, share or paste them.',
];
const CONFIRM_WORD_COUNT = 3;
const DISPLAY_ORDER = ['eth', 'btc', 'trx', 'ton'] as const;
const CHAIN_LABELS: Record<string, string> = {
  eth: 'Ethereum',
  btc: 'Bitcoin',
  trx: 'TRON',
  ton: 'TON',
};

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
  const { vaultAddresses, refreshVaultAccounts, resetReceiveRotation = () => {} } = useWallet();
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
    // The password is optional (owner order 2026-11-28): both fields
    // empty means no password — the wallet is then unprotected and
    // anyone with this device can open it. A password that IS set must
    // be at least 8 characters and match its repeat.
    if (password.length > 0 && password.length < MIN_PASSWORD_LENGTH) {
      setError(`Vault password must be at least ${MIN_PASSWORD_LENGTH} characters.`);
      return;
    }
    if (password !== confirmPassword) {
      setError('Passwords do not match.');
      return;
    }
    setIsBusy(true);
    try {
      setProgress('Loading wallet engine…');
      await yieldFrame();
      await loadEngineCore();

      setProgress('Generating recovery phrase…');
      await yieldFrame();
      const generated = await createWallet();
      const generatedWords = generated.split(' ');
      if (generatedWords.length !== 24) {
        throw new Error('Wallet generation returned an unexpected word count.');
      }
      setMnemonic(generated);
      setRiskChecks([false, false, false]);
      setRiskAcknowledged(false);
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
        'One or more words do not match the recovery phrase you wrote down. Check your written copy and try again.',
      );
      return;
    }
    setIsBusy(true);
    setIsSavingVault(true);
    try {
      setProgress('Encrypting vault…');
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
      <section aria-labelledby="create-wallet-title" className="space-y-6">
        <Card>
          <CardHeader>
            {/* Deep-testing fixes (A-07): the page title is an h1 —
                CardTitle renders an h2, so the page had no h1. Same
                classes as CardTitle, so the look is unchanged. */}
            <h1 id="create-wallet-title" className="font-sans text-base font-semibold leading-6 text-ink">A wallet already exists</h1>
            <CardDescription>
              Vault exists. Add an account from Wallets instead.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <p className="text-base leading-6">
              Your vault holds accounts made from one recovery phrase. To
              create another one, go to Wallets and choose how many
              accounts to create — each gets its own name, Account 2,
              Account 3, and so on, with its own addresses. To use a
              different recovery phrase instead, delete the vault first in
              security settings. Make sure you have its recovery phrase
              written down — deleting a vault without its phrase loses
              the wallet.
            </p>
            <div className="flex flex-wrap gap-3">
              <Button asChild size="wrap">
                <Link to="/wallets">Go to Wallets</Link>
              </Button>
              <Button asChild variant="secondary" size="wrap">
                <Link to="/security">Go to security settings</Link>
              </Button>
            </div>
          </CardContent>
        </Card>
      </section>
    );
  }

  return (
    <section aria-labelledby="create-wallet-title" className="space-y-8">
      <Card>
        <CardHeader>
          {/* Deep-testing fixes (A-07): the page title is an h1 —
              CardTitle renders an h2, so the page had no h1. Same
              classes as CardTitle, so the look is unchanged. */}
          <h1 id="create-wallet-title" className="font-sans text-base font-semibold leading-6 text-ink">Create a wallet</h1>
          <CardDescription>
            Made on this device, encrypted. Nothing leaves it.
          </CardDescription>
        </CardHeader>
        <CardContent>
          <ol aria-label="Creation progress" className="mb-3 flex items-center">
            {([1, 2, 3, 4] as const).map((progressStep) => (
              <li
                key={progressStep}
                aria-current={progressStep === step ? "step" : undefined}
                className="flex flex-1 items-center last:flex-none"
              >
                <span
                  className={`flex size-10 shrink-0 items-center justify-center rounded-full border border-border text-base text-ink ${
                    progressStep < step
                      ? "bg-sun"
                      : progressStep === step
                        ? "bg-coral font-bold"
                        : "bg-paper"
                  }`}
                >
                  {progressStep < step ? (
                    <>
                      <BawaIcon name="check" className="size-5" />
                      <span className="sr-only">{progressStep}</span>
                    </>
                  ) : (
                    progressStep
                  )}
                </span>
                {progressStep < 4 && (
                  <span
                    aria-hidden="true"
                    className="mx-2 flex-1 border-t border-border"
                  />
                )}
              </li>
            ))}
          </ol>
          {/* One text node on purpose: the counter used to render as
              separate JSX text/expression nodes ("Step " + {step} + " of 4:"),
              which some text extraction reads back joined as "Step2of 4".
              A single template string keeps the spaces for copy-paste and
              screen readers. */}
          <p className="mb-5 text-base font-medium text-foreground">
            {`Step ${step} of 4: ${
              {
                1: 'Choose a vault password (optional)',
                2: 'Write down 24 words',
                3: 'Confirm 3 words',
                4: 'Wallet ready',
              }[step]
            }`}
          </p>
          {/* Lane 5: on a phone the four step cards filled the whole
              first viewport and pushed the password form below the
              fold (Generate sat at y=1404 on a 390 px screen). The
              numbered row + "Step X of 4" line above already say
              where you are, so the detailed list is a disclosure on
              mobile and the full list on desktop. The list stays
              mounted either way — only its visibility changes. */}
          <details className="mb-5 lg:hidden">
            {/* Lane G2: this mobile-only summary was a 292x20 tap
                target at 390px. py-3.5 with -my-3.5 expands the hit
                area to 44px+ without changing the layout — the Lane
                4B pattern. The -14px top margin lands in the 20px
                gap under the "Step X of 4" line above. */}
            <summary className="cursor-pointer text-sm font-medium text-foreground py-3.5 -my-3.5">
              What happens next
            </summary>
            <p className="mt-2 text-base leading-6 text-ink">
              Password → 24 words → confirm 3. Done.
            </p>
          </details>
          <ol aria-label="Wallet creation steps" className="hidden space-y-5 lg:block">
            <li>
              <StepCard
                icon={<span>1</span>}
                label="Choose a vault password (optional)"
                detail="Optional — at least 8 characters when set. Without one, anyone with this device can open the wallet."
                state={step === 1 ? 'active' : step > 1 ? 'completed' : 'pending'}
              />
            </li>
            <li>
              <StepCard
                icon={<span>2</span>}
                label="Write down your recovery phrase"
                detail="Shown once, after a short risk check. Never photograph, share or store them digitally."
                state={step === 2 ? 'active' : step > 2 ? 'completed' : 'pending'}
              />
            </li>
            <li>
              <StepCard
                icon={<span>3</span>}
                label="Confirm your recovery phrase"
                detail="Re-enter three words from your written copy to prove you saved it."
                state={step === 3 ? 'active' : step > 3 ? 'completed' : 'pending'}
              />
            </li>
            <li>
              <StepCard
                icon={<span>4</span>}
                label="Wallet ready"
                detail="Your addresses are shown, Ethereum first."
                state={step === 4 ? 'completed' : 'pending'}
              />
            </li>
          </ol>
        </CardContent>
      </Card>

      <div id="create-step-panel" className="space-y-6">
      {error !== null && (
        <Alert variant="destructive" flat>
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}

      {step === 1 && (
        <Card>
          <CardHeader>
            <CardTitle>Vault password (optional)</CardTitle>
            <CardDescription>
              Forgot it? Only your phrase brings it back. Without a
              password, anyone with this device can open the wallet.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form className="space-y-4" noValidate onSubmit={(event) => void handleGenerate(event)}>
              <fieldset disabled={isBusy} className="space-y-4">
                <div className="space-y-2">
                  <Label htmlFor="vault-password">Vault password</Label>
                  <Input
                    id="vault-password"
                    type="password"
                    autoComplete="new-password"
                    value={password}
                    onChange={(event) => setPassword(event.target.value)}
                  />
                  <p className="text-base text-ink">
                    Optional — leave both fields empty for no password. A
                    password must be at least 8 characters.
                  </p>
                </div>
                <div className="space-y-2">
                  <Label htmlFor="vault-password-confirm">Repeat vault password</Label>
                  <Input
                    id="vault-password-confirm"
                    type="password"
                    autoComplete="new-password"
                    value={confirmPassword}
                    onChange={(event) => setConfirmPassword(event.target.value)}
                  />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="vault-passphrase">
                    BIP-39 passphrase (optional)
                  </Label>
                  <Input
                    id="vault-passphrase"
                    type="password"
                    autoComplete="off"
                    value={passphrase}
                    onChange={(event) => setPassphrase(event.target.value)}
                  />
                  <p className="text-base text-ink">
                    Optional extra passphrase (sometimes called the 25th
                    word). Never stored, and not your vault password: the
                    same 24 words with a different passphrase — or none —
                    open a different wallet. If you forget it, those funds
                    are unreachable.
                  </p>
                </div>
                <Button type="submit" size="lg">
                  {isBusy ? (progress ?? 'Generating…') : 'Generate recovery phrase'}
                </Button>
              </fieldset>
            </form>
            <p className="mt-4 text-base leading-6">
              No phrase?{' '}
              {/* V-9: a user with no phrase needs the watch-only tab,
                  not the phrase tab this link used to open. */}
              <Link to="/import-wallet?mode=watch-only" className="py-3.5 -my-3.5 underline">
                Import a public key.
              </Link>
            </p>
          </CardContent>
        </Card>
      )}


      {step === 2 && mnemonic !== null && !riskAcknowledged && (
        <Card>
          <CardHeader>
            <CardTitle>Check the risks first</CardTitle>
            <CardDescription>
              Shown once. Confirm these three things first.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <fieldset className="space-y-3">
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
                  <Label
                    htmlFor={`risk-check-${index}`}
                    weight="normal"
                    className="min-h-11"
                  >
                    {text}
                  </Label>
                </div>
              ))}
            </fieldset>
            {!allRisksChecked && (
              <p className="text-base text-ink">
                Tick all three boxes to continue.
              </p>
            )}
            <Button
              type="button"
              disabled={!allRisksChecked}
              size="wrap"
              flat
              onClick={() => setRiskAcknowledged(true)}
            >
              I understand — show my recovery phrase
            </Button>
            <Button
              type="button"
              variant="secondary"
              size="wrap"
              flat
              onClick={() => {
                setMnemonic(null);
                setRiskChecks([false, false, false]);
                setRiskAcknowledged(false);
                setStep(1);
              }}
            >
              Back to password
            </Button>
          </CardContent>
        </Card>
      )}

      {step === 2 && mnemonic !== null && riskAcknowledged && (
        <Card>
          <CardHeader>
            <CardTitle>Write down your recovery phrase</CardTitle>
            <CardDescription>
              Write these 24 words down on paper, in order. This is the only
              time they are shown.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            {/* P3-A (style B): the warning box is flat, like the rest
                of this screen. */}
            <Alert flat>
              <AlertDescription>
                Never photograph, share or store these words digitally. Anyone
                with them can take your wallet. Never paste them into any app
                or website.
              </AlertDescription>
            </Alert>
            {/* P3-A (style B): flat, numbered, mono tiles — the shared
                phrase grid. No wobbly radius, no 2px ink border, no
                highlighter, no Baloo 2 on the words. */}
            <RecoveryPhraseGrid words={words} />
            <div className="space-y-2">
              <CopyButton
                value={mnemonic}
                label="Copy all 24 words"
                copyLabel="Copy all 24 words"
                flat
                sensitive
              />
              {/* DA-124: the warning belongs to the copy action itself —
                  the clipboard holds all 24 words until it clears. */}
              <p className="text-sm text-muted-foreground">
                Copying puts all 24 words on the clipboard and clears it
                after 60 seconds. Only paste them somewhere safe.
              </p>
              <p className="text-sm text-muted-foreground">
                Paper beats clipboard.
              </p>
            </div>
            <Button
              type="button"
              size="wrap"
              flat
              onClick={() => setStep(3)}
            >
              I have written them down
            </Button>
            {/* V-8: the acknowledged view had no way back either — a
                user who wants to re-read the risks returns to them,
                and the phrase is still in memory there. */}
            <Button
              type="button"
              variant="secondary"
              size="wrap"
              flat
              onClick={() => setRiskAcknowledged(false)}
            >
              Back to risk check
            </Button>
          </CardContent>
        </Card>
      )}

      {step === 3 && mnemonic !== null && (
        <Card>
          <CardHeader>
            <CardTitle>Confirm your recovery phrase</CardTitle>
            <CardDescription>
              Enter the requested words from the copy you wrote down.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form className="space-y-4" noValidate onSubmit={(event) => void handleConfirm(event)}>
              <fieldset disabled={isBusy} className="space-y-4">
                {confirmPositions.map((position) => (
                  <div key={position} className="space-y-2">
                    <Label htmlFor={`confirm-word-${position}`}>
                      {`Word ${position + 1}`}
                    </Label>
                    <Input
                      id={`confirm-word-${position}`}
                      autoComplete="off"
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
                <Button type="submit" size="lg">
                  {isBusy ? (progress ?? 'Saving…') : 'Confirm and create wallet'}
                </Button>
              </fieldset>
            </form>
            {/* V-8: a miscopied word used to be a dead end — the error
                says "check your written copy", but a wrong copy can
                never pass, and the screen offered no way forward
                short of reloading. Back shows the phrase again (it
                is still in memory until the vault is created); Start
                over discards this phrase and generates a fresh one. */}
            <div className="mt-4 flex flex-wrap gap-3">
              <Button
                type="button"
                variant="secondary"
                size="wrap"
                flat
                onClick={() => setStep(2)}
              >
                Back to phrase
              </Button>
              <Button
                type="button"
                variant="secondary"
                size="wrap"
                flat
                onClick={() => {
                  setMnemonic(null);
                  setConfirmPositions([]);
                  setConfirmInputs({});
                  setRiskChecks([false, false, false]);
                  setRiskAcknowledged(false);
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
            <CardDescription>
              {createdWithoutPassword
                ? "Your recovery phrase is stored in this browser's vault without a password — anyone with this device can open it. These are your account addresses."
                : "Your recovery phrase is stored encrypted in this browser's vault. These are your account addresses."}
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <ul className="space-y-3">
              {DISPLAY_ORDER.map((chain) => (
                <li key={chain} className="space-y-1">
                  <div className="text-base font-semibold">{CHAIN_LABELS[chain]}</div>
                  <code className="block break-all rounded-flat-sm border border-ink bg-paper p-3 text-sm text-ink">
                    {vaultAddresses[chain][0] ?? 'Address unavailable.'}
                  </code>
                  {vaultAddresses[chain][0] && (
                    <CopyButton
                      value={vaultAddresses[chain][0] as string}
                      label={`Copy ${CHAIN_LABELS[chain]} address`}
                    />
                  )}
                </li>
              ))}
            </ul>
            {/* P1 (Lane S4, P0-B follow-up): the /create hub's
                honest-limit line has its home here, where the addresses
                are shown — one phrase, one account, a different address
                per network. */}
            <p className="text-base leading-6">
              There is no single address that works on every chain — each
              network has its own address, all from the same recovery
              phrase.
            </p>
            <p className="text-base leading-6">
              Lose this device? The paper is the only way back.
            </p>
            <WalletReadyActions />
          </CardContent>
        </Card>
      )}
      </div>
    </section>
  );
}
