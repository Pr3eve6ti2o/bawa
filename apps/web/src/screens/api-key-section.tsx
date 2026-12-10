// S5 (UI/UX next-phase): the per-phrase API key on the Security page,
// as a stepped form (digest: stepped form, ≤ 4 steps, stepper atop the
// form in single-column).
//
// Three steps, free navigation — these are three jobs on one key, not
// a sequence that must be done in order, so every step is reachable
// from the stepper and from Back/Next, and switching steps never
// clears anything (reveal state, the pasted verify candidate, the
// regenerate notice all live at section level and survive a step
// change, per form-cro's back-preserves-data rule).
//
//   Step 1 Your key — the masked key (eye reveal + copy beside it),
//     alongside that phrase's account xpub, with Created date and the
//     link to create a payment page from this key (the S6 entry point).
//   Step 2 Verify a key — check whether a key pasted into a server or
//     integration is still the current key for this phrase.
//   Step 3 Regenerate — revoke by regenerating, with a confirm dialog.
//
// One row per phrase: the vault holds one phrase today, so there is
// one key; a second phrase adds a second key here, it does not need a
// new section.
//
// The key is derived one-way from the phrase (wallet/api-key.ts) — a
// restored phrase yields the same key, a new phrase a different one —
// and it is shown persistently, masked by default: show-once is
// meaningless for a derived key, and the owner spec says "show the key
// with copy". Copy is sensitive (60 s clipboard auto-clear, same as
// the recovery phrase). No scopes, no rate limit: there is no server
// API to enforce either, so neither is invented.
//
// REVOKE (Lane 5A): there is no separate Revoke button, deliberately.
// A derived key cannot be revoked without rotating — re-deriving the
// phrase would resurrect the same key, so a revoke-only action would
// be fiction. Regenerate IS the revoke: the old key stops working
// immediately and can never be restored, and the dialog and the line
// under Regenerate say exactly that.
//
// VERIFY (Lane 5A): verifyApiKeyForVault had no product caller — the
// Verify step is its first one. A merchant who pasted the key into a
// server or integration can check whether that copy is still the
// current key for this phrase. The pasted candidate lives in component
// state only, is cleared when the vault locks, and is never logged or
// persisted.
//
// SECRET HANDLING (dashboard-ui): the stored key is never rendered —
// the masked display is prefix + dots + last 4, and the full value
// appears only behind the eye toggle (an explicit reveal action) or
// in the clipboard via Copy. The verify candidate is stored on paste
// (typing into the field) and cleared when the vault locks, never persisted.
//
// MOTION: there is no animation library in this app and step changes
// render instantly (no entrance replay, no poll-driven animation —
// dashboard-ui's transform/opacity-only rule is satisfied by having no
// motion at all, so there is nothing for reduced motion to reduce).
// The step title takes focus on a step change (tabIndex -1), so
// keyboard users land on the new step instead of staying on the
// stepper button they just left.
import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '../ui/components/dialog';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { BawaIcon } from '../ui/components/icons';
import {
  deriveApiKeyForVault,
  maskApiKey,
  regenerateApiKeyForVault,
  verifyApiKeyForVault,
  type ApiKeyIssue,
} from '../wallet/api-key';

// The xpub shown alongside the key: the vault phrase's account-level
// xpub, Ethereum (the primary EVM chain; the same export the bot
// use-case already offers). Truncated like asset-detail; the copy
// button carries the full value. An xpub is public data — it reveals
// addresses, never signing power — so its copy is not sensitive.
function truncateXpub(xpub: string): string {
  if (xpub.length <= 24) return xpub;
  return `${xpub.slice(0, 12)}…${xpub.slice(-8)}`;
}

function formatCreatedAt(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

// The steps, in order. Short labels sit under the stepper circles
// (they must fit three-across at 390 px); the full name is the
// "Step N of 3" line under the stepper.
const STEPS = [
  { id: 'key', number: 1, short: 'Your key', name: 'Your key' },
  { id: 'verify', number: 2, short: 'Verify', name: 'Verify a key' },
  { id: 'regenerate', number: 3, short: 'Regenerate', name: 'Regenerate key' },
] as const;

type StepId = (typeof STEPS)[number]['id'];

export function ApiKeySection() {
  const { vaultState, exportAccountExtendedPublicKey } = useWallet();
  const [status, setStatus] = useState<'loading' | 'ready' | 'locked' | 'error'>(
    'loading',
  );
  const [issued, setIssued] = useState<ApiKeyIssue | null>(null);
  const [xpub, setXpub] = useState<string | null>(null);
  const [xpubFailed, setXpubFailed] = useState(false);
  const [revealed, setRevealed] = useState(false);
  const [regenOpen, setRegenOpen] = useState(false);
  const [regenError, setRegenError] = useState<string | null>(null);
  const [isRegenerating, setIsRegenerating] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  // 1B-F17: the load effect re-runs when this changes, so the error
  // state can offer a Retry instead of only a page reload.
  const [retryNonce, setRetryNonce] = useState(0);
  const [verifyInput, setVerifyInput] = useState('');
  const [verifyResult, setVerifyResult] = useState<
    'match' | 'nomatch' | 'error' | null
  >(null);
  // Deep Audit 2 (C-F11): the key that was just checked, so the
  // result line can name it — the input used to be cleared on every
  // check, leaving an unattributable result.
  const [verifiedCandidate, setVerifiedCandidate] = useState('');
  const [isVerifying, setIsVerifying] = useState(false);
  // S5-01: the stepped form. Steps are places, not tasks to complete —
  // `visited` only styles steps the user has opened (sun fill); it is
  // never shown as a check, because nothing here is "done" by visiting.
  const [step, setStep] = useState<StepId>('key');
  const [visited, setVisited] = useState<ReadonlySet<StepId>>(
    () => new Set<StepId>(['key']),
  );
  const stepTitleRef = useRef<HTMLParagraphElement>(null);
  const firstStepRender = useRef(true);

  function goToStep(next: StepId): void {
    setStep(next);
    setVisited((previous) => new Set(previous).add(next));
  }

  // Focus the step title on a step change (not on first render), so
  // keyboard users land on the new step.
  useEffect(() => {
    if (firstStepRender.current) {
      firstStepRender.current = false;
      return;
    }
    stepTitleRef.current?.focus();
  }, [step]);

  useEffect(() => {
    if (vaultState !== 'unlocked') {
      setStatus('locked');
      setIssued(null);
      setXpub(null);
      setXpubFailed(false);
      setRevealed(false);
      setNotice(null);
      setVerifyInput('');
      setVerifyResult(null);
      return;
    }
    let cancelled = false;
    setStatus('loading');
    setNotice(null);
    setVerifyResult(null);
    void (async () => {
      try {
        const [keyIssue, accountXpub] = await Promise.all([
          deriveApiKeyForVault(),
          exportAccountExtendedPublicKey('eth').catch(() => null),
        ]);
        if (cancelled) return;
        setIssued(keyIssue);
        setXpub(accountXpub);
        setXpubFailed(accountXpub === null);
        setStatus('ready');
      } catch {
        if (cancelled) return;
        setStatus('error');
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [vaultState, exportAccountExtendedPublicKey, retryNonce]);

  async function handleRegenerate() {
    if (isRegenerating) return;
    setRegenError(null);
    setIsRegenerating(true);
    try {
      const rotated = await regenerateApiKeyForVault();
      setIssued(rotated);
      setRevealed(false);
      setRegenOpen(false);
      setNotice('New API key created. The old key no longer works.');
      // The new key lives on step 1 — take the user back to it so the
      // notice and the new key are seen together.
      goToStep('key');
    } catch (cause) {
      setRegenError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setIsRegenerating(false);
    }
  }

  async function handleVerify() {
    const candidate = verifyInput.trim();
    if (candidate === '' || isVerifying) return;
    setIsVerifying(true);
    setVerifyResult(null);
    setVerifiedCandidate(candidate);
    try {
      const matches = await verifyApiKeyForVault(candidate);
      setVerifyResult(matches ? 'match' : 'nomatch');
    } catch {
      setVerifyResult('error');
    } finally {
      // Deep Audit 2 (C-F11): the pasted key stays in the input
      // after the check — clearing it left the result unattributable
      // and forced a re-paste to check again. (The vaultState effect
      // above still clears it when the vault locks.)
      setIsVerifying(false);
    }
  }

  const stepIndex = STEPS.findIndex((entry) => entry.id === step);
  const currentStep = STEPS[stepIndex] ?? STEPS[0];
  const previousStep = stepIndex > 0 ? STEPS[stepIndex - 1] : undefined;
  const nextStep = stepIndex < STEPS.length - 1 ? STEPS[stepIndex + 1] : undefined;

  return (
    <li className="px-4 py-3">
      <div className="space-y-4">
        <div>
          <p className="text-base font-medium text-ink">API key</p>
          <p className="mt-1 text-sm text-muted-foreground">
            Create payment pages without sharing your recovery phrase. This
            key cannot move funds or recover a wallet.
          </p>
          <p className="mt-1 text-sm text-muted-foreground">
            One key per recovery phrase: every wallet from this phrase
            shares this key. A wallet created with a new phrase gets a new
            key. No email setup: the key is derived from your recovery
            phrase.
          </p>
        </div>

        {status === 'locked' && (
          <p className="text-sm text-muted-foreground">
            Unlock the vault to view your API key.
          </p>
        )}

        {status === 'loading' && (
          <p className="text-sm text-muted-foreground">Loading API key…</p>
        )}

        {status === 'error' && (
          <div className="space-y-2">
            <p role="alert" className="text-base text-destructive">
              Could not load the API key.
            </p>
            <Button
              variant="secondary"
              onClick={() => setRetryNonce((nonce) => nonce + 1)}
            >
              Retry
            </Button>
          </div>
        )}

        {status === 'ready' && issued !== null && (
          <div className="space-y-4">
            {/* Stepper atop the form (create-wallet's numbered-circle
                pattern, as step buttons — these steps are places, so
                every step is reachable directly, not only in order).
                No connector lines: the labels sit under the circles,
                and the "Step N of 3" line below names the current step. */}
            <ol aria-label="API key steps" className="flex items-start">
              {STEPS.map((entry) => {
                const isCurrent = entry.id === step;
                const isVisited = visited.has(entry.id);
                return (
                  <li key={entry.id} className="min-w-0 flex-1">
                    <button
                      type="button"
                      aria-current={isCurrent ? 'step' : undefined}
                      aria-label={`Step ${entry.number}: ${entry.name}`}
                      onClick={() => goToStep(entry.id)}
                      className="flex w-full flex-col items-center gap-1.5 rounded-flat-sm px-1 py-1 hover:bg-sun/50"
                    >
                      <span
                        aria-hidden="true"
                        className={`flex size-10 shrink-0 items-center justify-center rounded-full border border-border text-base text-ink ${
                          isCurrent
                            ? 'bg-coral font-bold'
                            : isVisited
                              ? 'bg-sun'
                              : 'bg-paper'
                        }`}
                      >
                        {entry.number}
                      </span>
                      <span
                        className={`text-center text-sm leading-5 ${
                          isCurrent
                            ? 'font-semibold text-ink'
                            : 'text-muted-foreground'
                        }`}
                      >
                        {entry.short}
                      </span>
                    </button>
                  </li>
                );
              })}
            </ol>
            {/* One text node on purpose: the counter used to render as
                separate JSX text/expression nodes, which some text
                extraction reads back joined as "Step1of 3". A single
                template string keeps the spaces for copy-paste and
                screen readers (create-wallet's lesson). */}
            <p
              ref={stepTitleRef}
              tabIndex={-1}
              className="text-base font-medium text-foreground"
            >
              {`Step ${currentStep.number} of 3: ${currentStep.name}`}
            </p>

            {step === 'key' && (
              <div className="space-y-4">
                <div className="space-y-2">
                  <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-0.5">
                    <p className="text-base font-medium text-ink">Phrase 1</p>
                    <p className="text-sm text-muted-foreground">
                      Created {formatCreatedAt(issued.createdAt)}
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    <code
                      data-api-key-value
                      className="min-w-0 flex-1 break-all font-mono text-sm text-ink"
                    >
                      {revealed ? issued.key : maskApiKey(issued.key)}
                    </code>
                    {/* Eye toggle: the dashboard hero's pattern (plain
                        button, size-11, sun hover, aria-pressed) — not a
                        Button, which would add a second filled control
                        next to Copy. */}
                    <button
                      type="button"
                      aria-pressed={revealed}
                      aria-label={revealed ? 'Hide API key' : 'Show API key'}
                      title={revealed ? 'Hide API key' : 'Show API key'}
                      onClick={() => setRevealed((value) => !value)}
                      className="flex size-11 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-paper text-ink hover:bg-sun"
                    >
                      {revealed ? (
                        <BawaIcon name="eye-off" className="size-5" />
                      ) : (
                        <BawaIcon name="eye" className="size-5" />
                      )}
                    </button>
                    <CopyButton
                      value={issued.key}
                      label="Copy API key"
                      sensitive
                    />
                  </div>
                </div>

                {xpub !== null && (
                  <div className="space-y-2">
                    <p className="text-sm text-muted-foreground">
                      Account xpub · Ethereum
                    </p>
                    <p className="text-sm text-muted-foreground">
                      Your payment addresses are derived from this. It can show
                      your addresses, never spend from them.
                    </p>
                    <div className="flex items-center gap-2">
                      <code className="min-w-0 flex-1 break-all font-mono text-sm text-ink">
                        {truncateXpub(xpub)}
                      </code>
                      <CopyButton value={xpub} label="Copy account xpub" />
                    </div>
                  </div>
                )}
                {xpub === null && xpubFailed && (
                  <p className="text-sm text-muted-foreground">
                    Account xpub could not be loaded.
                  </p>
                )}

                {/* S6 (UI/UX next-phase): the key's one job is payment
                    pages — the create form, from this phrase. */}
                <p>
                  <Link to="/pay/create" className="inline-flex min-h-11 items-center text-base font-semibold text-link underline">
                    Create a payment page
                  </Link>
                </p>
              </div>
            )}

            {step === 'verify' && (
              <div className="space-y-4">
                <p className="text-sm text-muted-foreground">
                  Check whether a key copied into a server or integration is
                  still the current one for this phrase.
                </p>
                <div className="space-y-2">
                  <Label htmlFor="verify-api-key">
                    Paste an API key to check it
                  </Label>
                  <Input
                    id="verify-api-key"
                    type="text"
                    autoComplete="off"
                    spellCheck={false}
                    placeholder="bwk_…"
                    value={verifyInput}
                    onChange={(event) => setVerifyInput(event.target.value)}
                    disabled={isVerifying}
                    aria-describedby={
                      verifyResult !== null ? 'verify-api-key-result' : undefined
                    }
                  />
                </div>
                <div>
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={verifyInput.trim() === '' || isVerifying}
                    onClick={() => void handleVerify()}
                  >
                    {isVerifying ? 'Checking…' : 'Check key'}
                  </Button>
                </div>
                {verifyResult === 'match' && (
                  <p
                    id="verify-api-key-result"
                    role="status"
                    className="text-base leading-6"
                  >
                    This matches your current API key.
                  </p>
                )}
                {verifyResult === 'nomatch' && (
                  <p
                    id="verify-api-key-result"
                    role="status"
                    className="text-base leading-6"
                  >
                    {verifiedCandidate.length > 8
                      ? `${verifiedCandidate.slice(0, 4)}…${verifiedCandidate.slice(-4)} does not match your current API key. It may be an old key from before a regeneration, or from a different phrase.`
                      : 'This does not match your current API key. It may be an old key from before a regeneration, or from a different phrase.'}
                  </p>
                )}
                {verifyResult === 'error' && (
                  <p
                    id="verify-api-key-result"
                    role="alert"
                    className="text-base text-destructive"
                  >
                    Could not check the key.
                  </p>
                )}
              </div>
            )}

            {step === 'regenerate' && (
              <div className="space-y-4">
                <p className="text-sm text-muted-foreground">
                  Regenerating creates a new key for this phrase. Payment
                  pages you already shared keep working — a link carries
                  only that payment&apos;s details, never the key.
                </p>
                <div>
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => {
                      setRegenError(null);
                      setRegenOpen(true);
                    }}
                  >
                    Regenerate
                  </Button>
                  <p className="mt-2 text-sm text-muted-foreground">
                    To revoke this key, regenerate it — the old key stops
                    working immediately and cannot be restored.
                  </p>
                </div>
              </div>
            )}

            {/* Back / Next: every step is reachable, and moving never
                clears step state (reveal, the pasted candidate, the
                result all survive). */}
            <div className="flex flex-wrap gap-2">
              {previousStep !== undefined && (
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => goToStep(previousStep.id)}
                >
                  Back
                </Button>
              )}
              {nextStep !== undefined && (
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => goToStep(nextStep.id)}
                >
                  Next
                </Button>
              )}
            </div>

            {notice !== null && (
              <p role="status" className="text-base leading-6">
                {notice}
              </p>
            )}
          </div>
        )}
      </div>

      <Dialog open={regenOpen} onOpenChange={setRegenOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Regenerate API key</DialogTitle>
            <DialogDescription>
              Regenerating revokes the current key permanently — it stops
              working immediately and cannot be restored. Payment pages
              you already shared keep working — a link carries only that
              payment&apos;s details, never the key.
            </DialogDescription>
          </DialogHeader>
          {regenError !== null && (
            <p role="alert" className="text-base text-destructive">
              {regenError}
            </p>
          )}
          <DialogFooter>
            <Button
              type="button"
              variant="secondary"
              disabled={isRegenerating}
              onClick={() => setRegenOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="button"
              variant="primary"
              disabled={isRegenerating}
              onClick={() => void handleRegenerate()}
            >
              {isRegenerating ? 'Regenerating…' : 'Regenerate key'}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </li>
  );
}
