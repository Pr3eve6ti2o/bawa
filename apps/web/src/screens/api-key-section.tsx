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
import {
  deriveApiKeyForVault,
  maskApiKey,
  regenerateApiKeyForVault,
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

  useEffect(() => {
    if (vaultState !== 'unlocked') {
      setStatus('locked');
      setIssued(null);
      setXpub(null);
      setXpubFailed(false);
      setRevealed(false);
      setNotice(null);
      return;
    }
    let cancelled = false;
    setStatus('loading');
    setNotice(null);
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

  return (
    <li className="px-4 py-3">
      <div className="space-y-4">
        <div>
          <p className="text-base font-medium text-ink">API key</p>
          <p className="mt-1 text-sm text-muted-foreground">
            Create payment pages without sharing your recovery phrase. This
            key cannot move funds or recover a wallet.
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
            </div>

            {/* S6 (UI/UX next-phase): the key's one job is payment
                pages — the create form, from this phrase. */}
            <p>
              <Link to="/pay/create" className="text-base font-semibold text-coral underline">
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
              The current key stops working immediately. Payment pages you
              already shared keep working — a link carries only that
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
