// The per-phrase API key: one card, no stepper. Masked by default,
// Show/Hide + Copy beside it, Regenerate behind a confirm that names
// the consequence once. Verify and the account xpub sit under an
// Advanced disclosure — support tools, not equal rank with the key.
//
// The key is derived one-way from the phrase (wallet/api-key.ts), so
// it is shown persistently, masked: show-once is meaningless for a
// derived key. Regenerate IS the revoke — a derived key cannot be
// revoked without rotating. Copy is sensitive (60 s clipboard
// auto-clear). No scopes or rate limit are shown: there is no server
// API to enforce either, and the scope line says so plainly.
//
// The pasted verify candidate lives in component state only, is
// cleared when the vault locks, and is never logged or persisted.
import { useEffect, useState } from 'react';
import { Link } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { useHideOnLeave } from '../ui/components/use-hide-on-leave';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '../ui/components/dialog';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import {
  ErrorState,
  SettingsSection,
  StatusLine,
} from '../ui/components/patterns';
import {
  deriveApiKeyForVault,
  maskApiKey,
  regenerateApiKeyForVault,
  verifyApiKeyForVault,
  type ApiKeyIssue,
} from '../wallet/api-key';

// The vault phrase's account-level xpub, Ethereum (the primary EVM
// chain). Public data: it reveals addresses, never signing power, so
// its copy is not sensitive.
function truncateXpub(xpub: string): string {
  if (xpub.length <= 24) return xpub;
  return `${xpub.slice(0, 12)}…${xpub.slice(-8)}`;
}

function formatCreatedAt(iso: string): string {
  const date = new Date(iso);
  // Iter62: a malformed stored stamp printed raw where
  // every other date names itself unknown.
  if (Number.isNaN(date.getTime())) return 'an unknown date';
  return date.toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

export function ApiKeySection() {
  const { vaultState, vaultAccount, exportAccountExtendedPublicKey } =
    useWallet();
  const [status, setStatus] = useState<'loading' | 'ready' | 'locked' | 'error'>(
    'loading',
  );
  const [issued, setIssued] = useState<ApiKeyIssue | null>(null);
  const [xpub, setXpub] = useState<string | null>(null);
  const [xpubFailed, setXpubFailed] = useState(false);
  const [revealed, setRevealed] = useState(false);
  // Iter79: leaving re-masks the key (see use-hide-on-leave).
  useHideOnLeave(revealed, () => setRevealed(false));
  const [advancedOpen, setAdvancedOpen] = useState(false);
  // Launch-loop-again iter10: Escape closes the Advanced
  // disclosure, like the Swap/Send disclosures.
  useEffect(() => {
    if (!advancedOpen) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setAdvancedOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [advancedOpen]);
  const [regenOpen, setRegenOpen] = useState(false);
  const [regenError, setRegenError] = useState<string | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isRegenerating, setIsRegenerating] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [retryNonce, setRetryNonce] = useState(0);
  const [verifyInput, setVerifyInput] = useState('');
  const [verifyResult, setVerifyResult] = useState<
    'match' | 'nomatch' | 'error' | null
  >(null);
  const [verifiedCandidate, setVerifiedCandidate] = useState('');
  const [isVerifying, setIsVerifying] = useState(false);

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
      } catch (cause) {
        if (cancelled) return;
        setLoadError(
          cause instanceof Error ? cause.message : null,
        );
        setStatus('error');
      }
    })();
    return () => {
      cancelled = true;
    };
    // Iter57: the xpub is per-account and the export callback is
    // stable, so an account switch must re-run this load or the
    // previous account's xpub stays copyable as current.
  }, [vaultState, vaultAccount?.account, exportAccountExtendedPublicKey, retryNonce]);

  async function handleRegenerate() {
    if (isRegenerating) return;
    setRegenError(null);
    setIsRegenerating(true);
    try {
      const rotated = await regenerateApiKeyForVault();
      setIssued(rotated);
      setRevealed(false);
      setRegenOpen(false);
      setNotice('New key created. Old key no longer works.');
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
      // The pasted key stays in the input after the check, so the
      // result stays attributable to what was pasted.
      setIsVerifying(false);
    }
  }

  return (
    <SettingsSection
      title="API key"
      description="For payment pages. It cannot move funds or unlock anything."
    >
      <div className="space-y-4 py-4">
        {status === 'locked' && (
          <p className="text-sm leading-5 text-muted-foreground">
            Unlock to view your API key.
          </p>
        )}

        {status === 'loading' && (
          <StatusLine>Loading…</StatusLine>
        )}

        {status === 'error' && (
          <ErrorState
            title="Could not load API key."
            description={loadError ?? undefined}
            onRetry={() => setRetryNonce((nonce) => nonce + 1)}
            retryLabel="Retry"
          />
        )}

        {status === 'ready' && issued !== null && (
          <>
            <div className="space-y-2">
              <p className="text-sm leading-5 text-muted-foreground">
                Created {formatCreatedAt(issued.createdAt)}
              </p>
              {/* Audit A014: state the generation rule where the key
                  is shown. The key is derived from the recovery
                  phrase, so wiping this wallet and importing the
                  same phrase re-issues the first key; regenerating
                  after a re-import is what retires a shared key. */}
              <p className="text-sm leading-5 text-muted-foreground">
                Derived from your recovery phrase: wiping this wallet
                and importing the same phrase again re-issues the
                first key. Regenerate after re-importing to retire a
                key you shared.
              </p>
              <div className="flex items-center gap-2">
                <code
                  data-api-key-value
                  translate="no"
                  // Iter72: selection-copy of the masked form read
                  // as the key, and of the revealed form bypassed
                  // the sensitive Copy button's clipboard clear.
                  // The Copy button is the only copy path.
                  className={`min-w-0 flex-1 select-none rounded-flat-sm border border-border bg-paper px-3 py-2.5 font-mono text-sm leading-5 tabular-nums text-ink ${
                    revealed ? 'break-all' : 'truncate'
                  }`}
                >
                  {revealed ? issued.key : maskApiKey(issued.key)}
                </code>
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
                <CopyButton value={issued.key} label="Copy API key" sensitive />
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <Button type="button" variant="secondary" asChild>
                <Link to="/pay/create">Create payment page</Link>
              </Button>
              <Button
                type="button"
                variant="destructive"
                onClick={() => {
                  setRegenError(null);
                  setRegenOpen(true);
                }}
              >
                Regenerate
              </Button>
            </div>

            {notice !== null && (
              <StatusLine tone="success">{notice}</StatusLine>
            )}

            <div>
              <button
                type="button"
                aria-expanded={advancedOpen}
                aria-controls="api-key-advanced"
                onClick={() => setAdvancedOpen((open) => !open)}
                className="flex min-h-11 items-center gap-2 text-sm font-semibold text-ink"
              >
                Advanced
                <BawaIcon
                  name="chevron-down"
                  className={`size-5 shrink-0 ${advancedOpen ? 'rotate-180' : ''}`}
                />
              </button>
              {advancedOpen && (
                <div id="api-key-advanced" className="space-y-5 pb-1 pt-2">
                  <div className="space-y-3">
                    <div className="space-y-2">
                      <Label htmlFor="verify-api-key">Check a key</Label>
                      <Input
                        id="verify-api-key"
                        type="text"
                        autoComplete="off"
                        spellCheck={false}
                        placeholder="bwk_…"
                        value={verifyInput}
                        onChange={(event) => { setVerifyInput(event.target.value); setRegenError(null); }}
                        disabled={isVerifying}
                        aria-describedby={
                          verifyResult !== null
                            ? 'verify-api-key-result'
                            : undefined
                        }
                      />
                    </div>
                    <Button
                      type="button"
                      variant="secondary"
                      disabled={verifyInput.trim() === '' || isVerifying}
                      onClick={() => void handleVerify()}
                    >
                      {isVerifying ? 'Checking…' : 'Check key'}
                    </Button>
                    {verifyResult === 'match' && (
                      <p
                        id="verify-api-key-result"
                        role="status"
                        className="text-sm leading-5 text-ink"
                      >
                        Matches your key.
                      </p>
                    )}
                    {verifyResult === 'nomatch' && (
                      <p
                        id="verify-api-key-result"
                        role="status"
                        className="text-sm leading-5 text-ink"
                      >
                        {verifiedCandidate.length > 8
                          ? `${verifiedCandidate.slice(0, 4)}…${verifiedCandidate.slice(-4)} — no match. Old or different-phrase key.`
                          : 'No match. Old or different-phrase key.'}
                      </p>
                    )}
                    {verifyResult === 'error' && (
                      <p
                        id="verify-api-key-result"
                        role="alert"
                        className="text-sm font-medium leading-5 text-error-text"
                      >
                        Could not check the key.
                      </p>
                    )}
                  </div>

                  {xpub !== null && (
                    <div className="space-y-2">
                      <p className="text-sm leading-5 text-muted-foreground">
                        Ethereum xpub — addresses only, never spends.
                      </p>
                      <div className="flex items-center gap-2">
                        <code className="min-w-0 flex-1 truncate rounded-flat-sm border border-border bg-paper px-3 py-2.5 font-mono text-sm leading-5 tabular-nums text-ink">
                          {truncateXpub(xpub)}
                        </code>
                        <CopyButton value={xpub} label="Copy account xpub" />
                      </div>
                    </div>
                  )}
                  {xpub === null && xpubFailed && (
                    <p className="text-sm leading-5 text-muted-foreground">
                      xpub could not be loaded.
                    </p>
                  )}
                </div>
              )}
            </div>
          </>
        )}
      </div>

      <Dialog open={regenOpen} onOpenChange={setRegenOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Regenerate API key</DialogTitle>
            <DialogDescription>
              Old key stops now, cannot be restored; anything using it
              breaks. Shared payment links keep working.
            </DialogDescription>
          </DialogHeader>
          {regenError !== null && (
            <p role="alert" className="text-sm font-medium leading-5 text-error-text">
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
              variant="destructive"
              disabled={isRegenerating}
              onClick={() => void handleRegenerate()}
            >
              {isRegenerating ? 'Regenerating…' : 'Regenerate key'}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </SettingsSection>
  );
}
