// Price alerts screen (repo-survey follow-through, Lane 3 — the
// owner's named 24th UX point, DECISIONS.md §52).
//
// V1 is FOREGROUND alerts, and the screen says so plainly: an alert
// fires only while Bawa is open, because there is no server to push
// one while the app is closed. What the screen does offer is the
// whole foreground loop — set an alert on a held token (or any priced
// asset), watch the live price beside it, get told in-app (toast)
// and, where allowed, by a system notification the moment it crosses.
//
// No extra network cost: the screen reads the same live price feeds
// as the dashboard (useLivePrices), and the checker mounted there
// evaluates the alerts on every refresh. The alerts themselves live
// in localStorage only (bawa:price-alerts:v1) — thresholds are public
// market data about the user's own holdings and never leave the
// device. A token alert snapshots the token's symbol/name at creation,
// so the alert still reads sensibly if the token is later removed.
import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { chainConfig, SUPPORTED_CHAINS, type ChainId } from '../wallet/chains';
import { DEFAULT_TOKENS, tokenKey, type TokenRecord } from '../wallet/tokens';
import {
  MAX_PRICE_ALERTS,
  formatUsdAmount,
  newPriceAlertId,
  parsePriceAlertTargetParam,
  priceAlertConditionText,
  priceAlertKey,
  priceAlertTargetLabel,
  priceSide,
  priceUsdForEntry,
  readPriceAlerts,
  writePriceAlerts,
  type PriceAlert,
  type PriceAlertDirection,
  type PriceAlertTarget,
} from '../wallet/price-alerts';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Button } from '../ui/components/button';
import { Card, CardContent, CardHeader, CardTitle } from '../ui/components/card';
import { formatLastChecked } from '../wallet/payment-pages';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { ChainSearchSelect, readLastUsedChain } from './chain-search-select';
import { useLivePrices } from './use-live-prices';
import {
  getNotificationPermission,
  requestNotificationPermission,
  type NotificationPermissionState,
} from './use-price-alerts';

const RECENT_KEY = 'bawa:price-alerts-recent-chains';

type AssetChoice =
  | { kind: 'native'; chain: ChainId }
  | { kind: 'token'; chain: ChainId; contract: string };

function formatFiredAt(ms: number): string {
  return new Date(ms).toLocaleString('en-GB', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function PriceAlertsScreen() {
  const { customTokens } = useWallet();
  const { pricesState, tokenPricesState } = useLivePrices();
  const [searchParams] = useSearchParams();

  const [alerts, setAlerts] = useState<PriceAlert[]>(() => readPriceAlerts());
  const [chain, setChain] = useState<ChainId>(() => readLastUsedChain(SUPPORTED_CHAINS) ?? 'eth');
  const [assetChoice, setAssetChoice] = useState<AssetChoice>(() => ({
    kind: 'native',
    chain: readLastUsedChain(SUPPORTED_CHAINS) ?? 'eth',
  }));
  const [direction, setDirection] = useState<PriceAlertDirection>('above');
  const [threshold, setThreshold] = useState('');
  const [editingId, setEditingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [errorField, setErrorField] = useState<'threshold' | 'asset' | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  const [notificationPermission, setNotificationPermission] =
    useState<NotificationPermissionState>(() => getNotificationPermission());
  // S8-02c: the "checked" label is a duration (S6-04's
  // formatLastChecked), so it needs a ticking now — the 10 s refresh
  // below updates it.
  const [nowMs, setNowMs] = useState(() => Date.now());

  // The checker (mounted by useLivePrices) can fire an alert while
  // this screen is open — re-read storage on focus and on a slow
  // tick, so the list shows the firing without a navigation.
  useEffect(() => {
    const refresh = () => {
      setAlerts(readPriceAlerts());
      setNowMs(Date.now());
    };
    window.addEventListener('focus', refresh);
    const interval = setInterval(refresh, 10_000);
    return () => {
      window.removeEventListener('focus', refresh);
      clearInterval(interval);
    };
  }, []);

  const tokensOnChain: TokenRecord[] = useMemo(() => {
    const all = [...DEFAULT_TOKENS, ...(customTokens ?? [])];
    return all.filter((token) => token.chain === chain);
  }, [chain, customTokens]);

  // Deep link from asset detail (?asset=native:eth or
  // ?asset=token:eth:0x…): prefill the form for that asset once.
  useEffect(() => {
    const parsed = parsePriceAlertTargetParam(searchParams.get('asset'));
    if (parsed === null) return;
    setChain(parsed.chain);
    if (parsed.kind === 'token') {
      const known = [...DEFAULT_TOKENS, ...(customTokens ?? [])].some(
        (candidate) =>
          candidate.chain === parsed.chain &&
          candidate.contract.toLowerCase() ===
            parsed.contract.toLowerCase(),
      );
      if (!known) {
        // Phase 4 (3B F25): the linked token is no longer saved —
        // watch the native asset instead and say so, rather than
        // pre-filling a token the form cannot resolve.
        setAssetChoice({ kind: 'native', chain: parsed.chain });
        setNote(
          'That token is no longer saved, so the alert will watch the native asset instead.',
        );
        return;
      }
    }
    setAssetChoice(
      parsed.kind === 'native'
        ? { kind: 'native', chain: parsed.chain }
        : { kind: 'token', chain: parsed.chain, contract: parsed.contract },
    );
    // Mount-only on purpose: the deep link prefills the form once.
    // Re-running it on later renders would reset a form the user is
    // already editing. (No exhaustive-deps rule is configured in
    // this repo, so there is no disable comment to keep in sync.)
  }, []);

  function currentPriceFor(target: PriceAlertTarget): number | undefined {
    const nowMs = Date.now();
    return target.kind === 'native'
      ? priceUsdForEntry(pricesState.entries[target.chain], nowMs)
      : priceUsdForEntry(
          tokenPricesState.entries[tokenKey(target.chain, target.contract)],
          nowMs,
        );
  }

  function targetForChoice(choice: AssetChoice): PriceAlertTarget | null {
    if (choice.kind === 'native') {
      return { kind: 'native', chain: choice.chain };
    }
    const record = tokensOnChain.find(
      (candidate) => candidate.contract.toLowerCase() === choice.contract.toLowerCase(),
    );
    if (record === undefined) return null;
    return {
      kind: 'token',
      chain: record.chain,
      contract: record.contract,
      symbol: record.symbol,
      name: record.name,
    };
  }

  function persist(next: PriceAlert[]) {
    setAlerts(next);
    writePriceAlerts(next);
  }

  function resetForm() {
    setThreshold('');
    setDirection('above');
    setEditingId(null);
  }

  function handleChainChange(nextChain: ChainId) {
    setChain(nextChain);
    setAssetChoice({ kind: 'native', chain: nextChain });
  }

  async function handleRequestPermission() {
    const result = await requestNotificationPermission();
    setNotificationPermission(result);
    if (result === 'granted') {
      setNote('Browser notifications on — fired alerts will also appear as system notifications.');
    } else if (result === 'denied') {
      setError(
        'Browser notifications are blocked for Bawa. In-app alerts still work — allow notifications in your browser settings to get system ones too.',
      );
      setErrorField(null);
    }
  }

  function handleSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isSaving) return;
    const target = targetForChoice(assetChoice);
    if (target === null) {
      setError('Pick an asset to watch first.');
      setErrorField('asset');
      setNote(null);
      return;
    }
    const thresholdUsd = Number(threshold.trim());
    if (threshold.trim() === '' || !Number.isFinite(thresholdUsd) || thresholdUsd <= 0) {
      setError('Enter a price above $0 — for example 100 or 0.5.');
      setErrorField('threshold');
      setNote(null);
      return;
    }
    if (editingId === null && alerts.length >= MAX_PRICE_ALERTS) {
      setError(
        `You can watch ${MAX_PRICE_ALERTS} prices at once. Remove one before adding another.`,
      );
      setErrorField(null);
      setNote(null);
      return;
    }
    const key = priceAlertKey(target, direction);
    const duplicate = alerts.find(
      (entry) => entry.id !== editingId && priceAlertKey(entry.target, entry.direction) === key,
    );
    if (duplicate !== undefined) {
      setError(
        `You already watch ${priceAlertTargetLabel(duplicate.target)} ${duplicate.direction === 'above' ? 'above' : 'below'} ${formatUsdAmount(duplicate.thresholdUsd)}. Edit that alert instead.`,
      );
      setErrorField('asset');
      setNote(null);
      return;
    }
    setError(null);
    setErrorField(null);
    setNote(null);
    // M-09 (waived, Redo 2 residuals): the save below is a synchronous
    // localStorage write, so setIsSaving(true/false) batch in one
    // handler and "Saving…" never paints. Deliberate, not a bug: a
    // synchronous handler cannot double-submit, and the isSaving guard
    // above is the real protection. Do NOT make this artificially async
    // just to paint the indicator — that would add fake latency to an
    // instant save for no user benefit.
    setIsSaving(true);
    try {
      // L-11: arm the alert on the side the live price is already on,
      // so a price that is past the threshold when the alert is created
      // does not fire at once — it fires on the next fresh crossing.
      // With no live price the side is unknown and the alert starts
      // un-fired, as before.
      const currentPrice = currentPriceFor(target);
      const lastNotifiedSide =
        currentPrice === undefined
          ? null
          : priceSide(currentPrice, thresholdUsd);
      if (editingId !== null) {
        const next = alerts.map((entry) =>
          entry.id === editingId
            ? {
                ...entry,
                target,
                direction,
                thresholdUsd,
                // A re-targeted or re-thresholded alert starts
                // armed on the current side (L-11): its old crossing
                // belongs to the old condition, not the new one, and
                // a price already past the new threshold must not
                // fire at once.
                lastFiredAtMs: null,
                lastFiredPriceUsd: null,
                lastNotifiedSide,
              }
            : entry,
        );
        persist(next);
        setNote(
          `Alert updated — ${priceAlertTargetLabel(target)} ${direction === 'above' ? 'Above' : 'Below'} ${formatUsdAmount(thresholdUsd)}.`,
        );
      } else {
        const entry: PriceAlert = {
          id: newPriceAlertId(),
          target,
          direction,
          thresholdUsd,
          enabled: true,
          createdAtMs: Date.now(),
          lastFiredAtMs: null,
          lastFiredPriceUsd: null,
          lastNotifiedSide,
        };
        persist([...alerts, entry]);
        setNote(
          `Watching ${priceAlertTargetLabel(target)} — you will be told here when it goes ${direction === 'above' ? 'above' : 'below'} ${formatUsdAmount(thresholdUsd)}.`,
        );
      }
      resetForm();
    } finally {
      setIsSaving(false);
    }
  }

  function handleEdit(entry: PriceAlert) {
    setChain(entry.target.chain);
    setAssetChoice(
      entry.target.kind === 'native'
        ? { kind: 'native', chain: entry.target.chain }
        : {
            kind: 'token',
            chain: entry.target.chain,
            contract: entry.target.contract,
          },
    );
    setDirection(entry.direction);
    setThreshold(String(entry.thresholdUsd));
    setEditingId(entry.id);
    setError(null);
    setNote(null);
    setConfirmDeleteId(null);
  }

  function handleToggle(entry: PriceAlert) {
    persist(
      alerts.map((candidate) =>
        candidate.id === entry.id
          ? { ...candidate, enabled: !candidate.enabled }
          : candidate,
      ),
    );
    setNote(
      entry.enabled
        ? `${priceAlertTargetLabel(entry.target)} alerts paused.`
        : `${priceAlertTargetLabel(entry.target)} alerts on again.`,
    );
  }

  function handleDelete(entry: PriceAlert) {
    if (confirmDeleteId !== entry.id) {
      setConfirmDeleteId(entry.id);
      return;
    }
    persist(alerts.filter((candidate) => candidate.id !== entry.id));
    setConfirmDeleteId(null);
    setNote(`${priceAlertTargetLabel(entry.target)} alert removed.`);
    if (editingId === entry.id) resetForm();
  }

  const selectedTarget = targetForChoice(assetChoice);
  const selectedPrice =
    selectedTarget === null ? undefined : currentPriceFor(selectedTarget);
  // 1B-F29: the check time belongs to the watched feed — the token
  // feed has its own refresh time, so a token watch must not show
  // the native feed's time.
  const lastCheckMs =
    selectedTarget?.kind === 'token'
      ? tokenPricesState.lastFetchedAtMs
      : pricesState.lastFetchedAtMs;

  return (
    <section className="space-y-6" aria-labelledby="price-alerts-heading">
      <header className="space-y-2">
        <h1 id="price-alerts-heading" className="font-bold">
          Price alerts
        </h1>
        <p className="text-sm text-muted-foreground">
          Get told when a token crosses a price you pick.
        </p>
      </header>

      <Alert>
        <AlertDescription>
          Alerts work while Bawa is open. There is no server to push one
          while the app is closed, so an alert can only fire while you
          have Bawa open — keep it open while you wait for a price. No
          wallet is needed: alerts watch public prices.
        </AlertDescription>
      </Alert>

      {/* Deep Audit 5 (F3, C-N3): the Notifications card used to sit
          above the form, pushing the token picker chips to the fold
          where the bottom row sat under the bottom nav (load-
          dependent — Lane C measured it 76 px lower). The form is
          the primary action, so it comes first now; Notifications
          moves below it. The chips land ~150 px higher, clear of
          the nav with margin to spare. */}
      <Card>
        <CardHeader>
          <CardTitle>{editingId === null ? 'Watch a price' : 'Edit alert'}</CardTitle>
        </CardHeader>
        <CardContent>
          <form onSubmit={(event) => void handleSave(event)} className="space-y-4">
            <ChainSearchSelect
              chains={SUPPORTED_CHAINS}
              value={chain}
              onChange={handleChainChange}
              id="price-alert-chain"
              recentKey={RECENT_KEY}
            />
            <div className="space-y-2">
              <Label id="price-alert-asset-label">Asset</Label>
              <div
                className="flex flex-wrap gap-2"
                role="group"
                aria-labelledby="price-alert-asset-label"
              >
                <Button
                  type="button"
                  variant={
                    assetChoice.kind === 'native' ? 'primary' : 'secondary'
                  }
                  size="sm"
                  aria-pressed={assetChoice.kind === 'native'}
                  onClick={() =>
                    setAssetChoice({ kind: 'native', chain })
                  }
                >
                  {chainConfig(chain).symbol} — native
                </Button>
                {tokensOnChain.map((token) => (
                  <Button
                    key={tokenKey(token.chain, token.contract)}
                    type="button"
                    variant={
                      assetChoice.kind === 'token' &&
                      assetChoice.contract.toLowerCase() ===
                        token.contract.toLowerCase()
                        ? 'primary'
                        : 'secondary'
                    }
                    size="sm"
                    aria-pressed={
                      assetChoice.kind === 'token' &&
                      assetChoice.contract.toLowerCase() ===
                        token.contract.toLowerCase()
                    }
                    onClick={() =>
                      setAssetChoice({
                        kind: 'token',
                        chain,
                        contract: token.contract,
                      })
                    }
                  >
                    {token.symbol}
                  </Button>
                ))}
              </div>
              {tokensOnChain.length === 0 && (
                <p className="text-sm text-muted-foreground">
                  No tokens on {chainConfig(chain).displayName} yet — add
                  one from{' '}
                  <Link
                    to="/assets"
                    className="text-panel-accent underline underline-offset-4"
                  >
                    Assets
                  </Link>{' '}
                  to watch it too.
                </p>
              )}
              {selectedTarget !== null && (
                <p className="text-sm text-muted-foreground">
                  {selectedPrice !== undefined
                    ? `Now ${formatUsdAmount(selectedPrice)}`
                    : 'Price unavailable right now — the alert still saves, and checks on the next price refresh.'}
                  {/* S8-02c (S6-04 pattern): a duration, never a clock time. */}
                  {lastCheckMs !== null &&
                    ` · ${formatLastChecked(lastCheckMs, nowMs)}.`}
                </p>
              )}
            </div>
            <div className="space-y-2">
              <Label id="price-alert-direction-label">Tell me when it goes</Label>
              <div
                className="flex flex-wrap gap-2"
                role="group"
                aria-labelledby="price-alert-direction-label"
              >
                <Button
                  type="button"
                  variant={direction === 'above' ? 'primary' : 'secondary'}
                  size="sm"
                  aria-pressed={direction === 'above'}
                  onClick={() => setDirection('above')}
                >
                  Above
                </Button>
                <Button
                  type="button"
                  variant={direction === 'below' ? 'primary' : 'secondary'}
                  size="sm"
                  aria-pressed={direction === 'below'}
                  onClick={() => setDirection('below')}
                >
                  Below
                </Button>
              </div>
            </div>
            <div className="space-y-2">
              <Label htmlFor="price-alert-threshold">Price (USD)</Label>
              <Input
                id="price-alert-threshold"
                type="text"
                inputMode="decimal"
                placeholder="100"
                value={threshold}
                onChange={(event) => setThreshold(event.target.value)}
                autoComplete="off"
                aria-invalid={errorField === 'threshold'}
                aria-describedby={errorField === 'threshold' ? 'price-alert-error' : undefined}
              />
              <p className="text-sm text-muted-foreground">
                {selectedTarget !== null && selectedPrice !== undefined
                  ? direction === 'above'
                    ? selectedPrice >= Number(threshold) && threshold.trim() !== ''
                      // 1B-F28: the old copy promised the alert fires on
                      // the next price refresh — false: handleSave arms
                      // it on the current side, so it fires only on the
                      // next fresh crossing (after the price drops back
                      // below it and crosses it again).
                      ? 'That price is already passed — the alert fires when the price drops back below it and crosses it again.'
                      : 'The alert fires when the price reaches this and stays quiet until it drops back.'
                    : selectedPrice < Number(threshold) && threshold.trim() !== ''
                      // 1B-F28: same as above, mirrored — the alert
                      // fires on the next fresh crossing, after the
                      // price climbs back above it and crosses it again.
                      ? 'That price is already passed — the alert fires when the price climbs back above it and crosses it again.'
                      : 'The alert fires when the price drops to this and stays quiet until it climbs back.'
                  : 'The alert fires when the price crosses this, once per crossing.'}
              </p>
            </div>
            {error !== null && (
              <p id="price-alert-error" role="alert" className="text-base text-destructive">
                {error}
              </p>
            )}
            {note !== null && (
              // Lane G6 (F2): break-words, not break-all — the note is
              // prose ("Watching ETH … you will be told here …") and
              // break-all split "told" mid-word at 390px. break-words
              // still breaks an overlong token if one ever appears.
              <p role="status" className="break-words text-sm text-muted-foreground">
                {note}
              </p>
            )}
            <div className="flex flex-wrap gap-2">
              <Button type="submit" size="md" disabled={isSaving}>
                {isSaving ? 'Saving…' : editingId === null ? 'Watch this price' : 'Save changes'}
              </Button>
              {editingId !== null && (
                <Button type="button" variant="secondary" size="md" onClick={resetForm}>
                  Cancel
                </Button>
              )}
            </div>
          </form>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Notifications</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          <p className="text-sm text-muted-foreground">
            {notificationPermission === 'granted'
              ? 'Browser notifications are on — a fired alert also appears as a system notification.'
              : notificationPermission === 'denied'
                ? 'Browser notifications are blocked for Bawa. Fired alerts still appear here, in the app.'
                : notificationPermission === 'unsupported'
                  ? 'This browser does not offer system notifications. Fired alerts still appear here, in the app.'
                  : 'Fired alerts appear here, in the app. Allow browser notifications to also get them as system notifications.'}
          </p>
          {notificationPermission === 'default' && (
            <div>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => void handleRequestPermission()}
              >
                Enable browser notifications
              </Button>
            </div>
          )}
        </CardContent>
      </Card>

      <div className="space-y-3">
        <h2 className="font-semibold">
          Your alerts {alerts.length > 0 ? `(${alerts.length})` : ''}
        </h2>
        {alerts.length === 0 ? (
          <Card>
            <CardContent className="space-y-3">
              <p className="font-semibold">No price alerts yet.</p>
              <p className="text-sm text-muted-foreground">
                Pick a token and a price above — Bawa will tell you here
                when it crosses, while the app is open.
              </p>
              <div>
                <Button type="button" size="sm" asChild>
                  <Link to="/assets">Browse assets</Link>
                </Button>
              </div>
            </CardContent>
          </Card>
        ) : (
          <ul className="space-y-3">
            {alerts.map((entry) => {
              const current = currentPriceFor(entry.target);
              return (
                <li key={entry.id}>
                  <Card>
                    <CardContent className="space-y-2">
                      <span className="flex flex-wrap items-center gap-2">
                        <span className="min-w-0 flex-1">
                          <span className="block font-semibold">
                            {priceAlertTargetLabel(entry.target)}
                          </span>
                          <span className="block text-sm text-muted-foreground">
                            {priceAlertConditionText(entry)}
                            {current !== undefined
                              ? ` · now ${formatUsdAmount(current)}`
                              : ' · price unavailable'}
                          </span>
                          <span className="block text-sm text-muted-foreground">
                            {entry.enabled ? 'On' : 'Paused'}
                            {entry.lastFiredAtMs !== null
                              ? ` · last fired ${formatFiredAt(entry.lastFiredAtMs)}${entry.lastFiredPriceUsd !== null ? ` at ${formatUsdAmount(entry.lastFiredPriceUsd)}` : ''}`
                              : ' · never fired'}
                          </span>
                        </span>
                      </span>
                      <span className="flex flex-wrap gap-2">
                        <Button
                          type="button"
                          variant="secondary"
                          size="sm"
                          onClick={() => handleEdit(entry)}
                        >
                          Edit
                        </Button>
                        <Button
                          type="button"
                          variant="secondary"
                          size="sm"
                          aria-pressed={entry.enabled}
                          onClick={() => handleToggle(entry)}
                        >
                          {entry.enabled ? 'Pause' : 'Resume'}
                        </Button>
                        <Button
                          type="button"
                          variant="secondary"
                          size="sm"
                          onClick={() => handleDelete(entry)}
                        >
                          {confirmDeleteId === entry.id
                            ? 'Tap again to remove'
                            : 'Remove'}
                        </Button>
                      </span>
                    </CardContent>
                  </Card>
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </section>
  );
}
