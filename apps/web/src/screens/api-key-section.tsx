// S5 (UI/UX next-phase): the per-phrase API key on the Security page.
//
// One row per phrase: the masked key (eye reveal + copy beside it,
// SecretField shape from the research brief) alongside that phrase's
// account xpub, with Created date and Regenerate (revokes the old key,
// needs a confirm). The vault holds one phrase today, so there is one
// row; a second phrase adds a second row here, it does not need a new
// section.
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
// "Verify a key" disclosure below is its first one. A merchant who
// pasted the key into a server or integration can check whether that
// copy is still the current key for this phrase. The pasted candidate
// lives in component state only, is cleared after every check, and is
// never logged or persisted.
import { useEffect, useState } from 'react';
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
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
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
    try {
      const matches = await verifyApiKeyForVault(candidate);
      setVerifyResult(matches ? 'match' : 'nomatch');
    } catch {
      setVerifyResult('error');
    } finally {
      // The pasted key is cleared after every check — it lives in
      // memory only, for the check itself.
      setVerifyInput('');
      setIsVerifying(false);
    }
  }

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
            key.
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

            {/* Lane 5A: the first product caller of
                verifyApiKeyForVault — check whether a key pasted into
                a server or integration is still the current key for
                this phrase. Disclosure, so the section stays short
                until the merchant needs it. */}
            <details>
              {/* Lane 3B pattern: min-h-11 + py-3.5 makes the summary
                  a 44px target. No display:flex: that would drop the
                  disclosure marker. */}
              <summary className="min-h-11 cursor-pointer py-3.5 text-sm font-medium text-foreground">
                Verify a key
              </summary>
              <p className="mt-2 text-sm text-muted-foreground">
                Check whether a key copied into a server or integration is
                still the current one for this phrase.
              </p>
              <div className="mt-2 space-y-2">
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
              <div className="mt-2">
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
                  className="mt-2 text-base leading-6"
                >
                  This matches your current API key.
                </p>
              )}
              {verifyResult === 'nomatch' && (
                <p
                  id="verify-api-key-result"
                  role="status"
                  className="mt-2 text-base leading-6"
                >
                  This does not match your current API key. It may be an old
                  key from before a regeneration, or from a different phrase.
                </p>
              )}
              {verifyResult === 'error' && (
                <p
                  id="verify-api-key-result"
                  role="alert"
                  className="mt-2 text-base text-destructive"
                >
                  Could not check the key.
                </p>
              )}
            </details>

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

            {/* S6 (UI/UX next-phase): the key's one job is payment
                pages — the create form, from this phrase. */}
            <p>
              <Link to="/pay/create" className="inline-flex min-h-11 items-center text-base font-semibold text-link underline">
                Create a payment page
              </Link>
            </p>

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
