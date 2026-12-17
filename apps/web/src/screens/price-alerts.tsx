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
import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { amountPasteHandler } from './amount-paste';
import { Link, useSearchParams } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { chainConfig, SUPPORTED_CHAINS, type ChainId } from '../wallet/chains';
import { DEFAULT_TOKENS, tokenKey, type TokenRecord } from '../wallet/tokens';
import { sameContract } from '../wallet/identity';
import {
  MAX_PRICE_ALERTS,
  PRICE_ALERTS_KEY,
  formatUsdAmount,
  mergePriceAlerts,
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
import { canonicalDecimalAmountText } from '../wallet/chain-amount-format';
import { Button } from '../ui/components/button';
import { isDoubleTap } from '../ui/components/double-tap';
import { Card, CardContent, CardHeader, CardTitle } from '../ui/components/card';
import { formatLastChecked } from '../wallet/payment-pages';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { ChainSearchSelect, readLastUsedChain } from './chain-search-select';
import { EmptyState, PageHeader, SegmentedControl } from '../ui/components/patterns';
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
  // Iter59: a malformed stored stamp rendered "Invalid Date".
  if (!Number.isFinite(ms) || Number.isNaN(new Date(ms).getTime())) {
    return 'on an unknown date';
  }
  const date = new Date(ms);
  // Iter62: without the year, last year's firing read as
  // this year's; the year shows when it is not current.
  return date.toLocaleString('en-GB', {
    day: 'numeric',
    month: 'short',
    ...(date.getFullYear() === new Date().getFullYear()
      ? {}
      : { year: 'numeric' as const }),
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function PriceAlertsScreen() {
  // Launch-loop-again iter9: while locked alerts are read-only,
  // like every other wallet mutation.
  const { customTokens, vaultState, enabledChains, setChainEnabled, devnetEnabled } = useWallet();
  const isLocked = vaultState === 'locked';
  const { pricesState, tokenPricesState } = useLivePrices();
  const [searchParams] = useSearchParams();

  const [alerts, setAlerts] = useState<PriceAlert[]>(() => readPriceAlerts());
  const [chain, setChain] = useState<ChainId>(() => readLastUsedChain(SUPPORTED_CHAINS) ?? 'eth');
  const [assetChoice, setAssetChoice] = useState<AssetChoice>(() => ({
    kind: 'native',
    chain: readLastUsedChain(SUPPORTED_CHAINS) ?? 'eth',
  }));
  const [direction, setDirection] = useState<PriceAlertDirection>('above');
  // Launch-loop-again iter10: the typed threshold survives in-app
  // navigation (sessionStorage, cleared while locked).
  const [threshold, setThreshold] = useState(() => {
    // Iter44: bound the restored draft to a real price field.
    try {
      const draft = sessionStorage.getItem('bawa:alert-draft-threshold') ?? '';
      return draft.length <= 64 ? draft : '';
    } catch { return ''; }
  });
  useEffect(() => {
    try {
      if (threshold === '') sessionStorage.removeItem('bawa:alert-draft-threshold');
      else sessionStorage.setItem('bawa:alert-draft-threshold', threshold);
    } catch { /* storage unavailable */ }
  }, [threshold]);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [errorField, setErrorField] = useState<'threshold' | 'asset' | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  // Iter16: announce disarming too (see address book).
  const [armNote, setArmNote] = useState('');
  // Launch-loop-again iter14: an armed two-tap confirm disarms on
  // Escape and after 8 s, like the devnet pill — a stray later tap
  // must never complete a destructive action armed minutes ago.
  useEffect(() => {
    if (confirmDeleteId === null) return undefined;
    const disarm = () => {
      setConfirmDeleteId(null);
      setArmNote('Remove cancelled.');
    };
    const timer = window.setTimeout(disarm, 8000);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') disarm();
    };
    document.addEventListener('keydown', onKey);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKey);
    };
  }, [confirmDeleteId]);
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
      // Batch 10 perf: no storage re-read / re-render while hidden;
      // the focus listener and next visible tick catch up.
      if (document.hidden) return;
      // Iter23: keep session-only (quota-refused) alerts across
      // the tick instead of wiping them within 10 s.
      setAlerts((session) =>
        mergePriceAlerts(
          session.filter((alert) =>
            sessionOnlyIds.current.has(alert.id),
          ),
          readPriceAlerts(),
        ),
      );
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
          sameContract(candidate.chain, candidate.contract, parsed.contract),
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
      (candidate) => sameContract(candidate.chain, candidate.contract, choice.contract),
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

  // Iter23: session-only ids after a quota refusal (see address
  // book) — deleted-elsewhere alerts must not resurrect.
  const sessionOnlyIds = useRef<ReadonlySet<string>>(new Set());
  const mergedAlerts = () =>
    mergePriceAlerts(
      alerts.filter((alert) => sessionOnlyIds.current.has(alert.id)),
      readPriceAlerts(),
    );

  // Iter23: apply the change to the merged stored+session list,
  // never to this tab's possibly stale in-memory list alone.
  function persist(
    update: (current: PriceAlert[]) => PriceAlert[],
  ): boolean {
    const stored = readPriceAlerts();
    const next = update(
      mergePriceAlerts(
        alerts.filter((alert) => sessionOnlyIds.current.has(alert.id)),
        stored,
      ),
    );
    setAlerts(next);
    const saved = writePriceAlerts(next);
    const storedIds = new Set(stored.map((alert) => alert.id));
    sessionOnlyIds.current = saved
      ? new Set()
      : new Set(
          next
            .filter((alert) => !storedIds.has(alert.id))
            .map((alert) => alert.id),
        );
    return saved;
  }

  // Iter23: follow other tabs at once (the focus/10 s tick below
  // already re-reads, but a stale tab could still overwrite a
  // just-added alert before its next tick).
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === PRICE_ALERTS_KEY) {
        setAlerts((session) =>
          mergePriceAlerts(
            session.filter((alert) =>
              sessionOnlyIds.current.has(alert.id),
            ),
            readPriceAlerts(),
          ),
        );
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);

  function resetForm() {
    setThreshold('');
    setDirection('above');
    setEditingId(null);
  }

  function handleChainChange(nextChain: ChainId) {
    setChain(nextChain);
    setAssetChoice({ kind: 'native', chain: nextChain });
    setNote(null);
  }

  async function handleRequestPermission() {
    const result = await requestNotificationPermission();
    setNotificationPermission(result);
    if (result === 'granted') {
      setNote('Browser notifications on.');
    } else if (result === 'denied') {
      setError(
        'Notifications blocked — in-app alerts still work.',
      );
      setErrorField(null);
    }
  }

  function handleSave(event: FormEvent<HTMLFormElement>) {
    if (isLocked) return;
    event.preventDefault();
    if (isSaving) return;
    const target = targetForChoice(assetChoice);
    if (target === null) {
      setError('Pick an asset to watch first.');
      setErrorField('asset');
      setNote(null);
      return;
    }
    const canonicalThreshold = canonicalDecimalAmountText(
      threshold.trim().replace(/^\$/, ''),
    );
    const thresholdUsd =
      canonicalThreshold === null ? Number.NaN : Number(canonicalThreshold);
    if (threshold.trim() === '' || !Number.isFinite(thresholdUsd)) {
      setError('Enter a price as a number — for example 100 or 0.5.');
      setErrorField('threshold');
      setNote(null);
      return;
    }
    if (thresholdUsd <= 0) {
      setError('Enter a price above $0 — for example 100 or 0.5.');
      setErrorField('threshold');
      setNote(null);
      return;
    }
    if (
      editingId === null &&
      mergedAlerts().length >= MAX_PRICE_ALERTS
    ) {
      setError(
        `Limit ${MAX_PRICE_ALERTS} alerts. Remove one first.`,
      );
      setErrorField(null);
      setNote(null);
      return;
    }
    const key = priceAlertKey(target, direction);
    const duplicate = mergedAlerts().find(
      (entry) => entry.id !== editingId && priceAlertKey(entry.target, entry.direction) === key,
    );
    if (duplicate !== undefined) {
      setError(
        `One ${duplicate.direction} alert per asset — you already watch ${priceAlertTargetLabel(duplicate.target)} ${duplicate.direction} ${formatUsdAmount(duplicate.thresholdUsd)}. Edit that alert instead.`,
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
        const saved = persist((current) =>
          current.map((entry) =>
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
          ),
        );
        // Iter17: the already-passed hint vanished on save, leaving
        // a plain success note for an alert that will not fire until
        // the price crosses back.
        const alreadyPassed =
          currentPrice !== undefined &&
          ((direction === 'above' && currentPrice >= thresholdUsd) ||
            (direction === 'below' && currentPrice < thresholdUsd));
        setNote(
          saved
            ? `Alert updated — ${priceAlertTargetLabel(target)} ${direction === 'above' ? 'Above' : 'Below'} ${formatUsdAmount(thresholdUsd)}.${alreadyPassed ? ' Already passed — fires on next crossing back.' : ''}`
            : 'Alert not saved on this device — storage is full or blocked. Kept for this session only.',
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
        const saved = persist((current) => [...current, entry]);
        const alreadyPassed =
          currentPrice !== undefined &&
          ((direction === 'above' && currentPrice >= thresholdUsd) ||
            (direction === 'below' && currentPrice < thresholdUsd));
        setNote(
          saved
            ? `Watching ${priceAlertTargetLabel(target)} ${direction} ${formatUsdAmount(thresholdUsd)}.${alreadyPassed ? ' Already passed — fires on next crossing back.' : ''}`
            : 'Alert not saved on this device — storage is full or blocked. Kept for this session only.',
        );
      }
      resetForm();
    } finally {
      setIsSaving(false);
    }
  }

  function handleEdit(entry: PriceAlert) {
    if (isLocked) return;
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
    if (isLocked) return;
    const saved = persist((current) =>
      current.map((candidate) =>
        candidate.id === entry.id
          ? { ...candidate, enabled: !candidate.enabled }
          : candidate,
      ),
    );
    setNote(
      !saved
        ? 'Change not saved on this device — storage is full or blocked. Kept for this session only.'
        : entry.enabled
          ? `${priceAlertTargetLabel(entry.target)} alerts paused.`
          : `${priceAlertTargetLabel(entry.target)} alerts on again.`,
    );
  }

  function handleDelete(entry: PriceAlert, event: { detail: number }) {
    if (isLocked) return;
    // Iter75: see address book — a double-tap must not confirm
    // the remove its first tap armed.
    if (confirmDeleteId === entry.id && isDoubleTap(event)) return;
    if (confirmDeleteId !== entry.id) {
      setArmNote('');
      setConfirmDeleteId(entry.id);
      return;
    }
    const saved = persist((current) =>
      current.filter((candidate) => candidate.id !== entry.id),
    );
    setConfirmDeleteId(null);
    setArmNote('');
    setNote(
      saved
        ? `${priceAlertTargetLabel(entry.target)} alert removed.`
        : 'Alert removed for this session only — storage is full or blocked, so it may return after reload.',
    );
    // Launch-loop-again iter15: the row unmounts; focus the form.
    document.getElementById('price-alert-add')?.focus();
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
      <PageHeader
        title="In-app price alerts"
        description="Only while Bawa is open."
      />
      {isLocked && (
        <p className="text-sm text-muted-foreground">
          Locked. <Link to="/lock" className="-mx-1 inline-flex min-h-11 items-center px-1 font-medium text-ink underline underline-offset-4">Unlock</Link> to
          change alerts.
        </p>
      )}

      {/* Deep Audit 5 (F3, C-N3): the Notifications card used to sit
          above the form, pushing the token picker chips to the fold
          where the bottom row sat under the bottom nav (load-
          dependent — Lane C measured it 76 px lower). The form is
          the primary action, so it comes first now; Notifications
          moves below it. The chips land ~150 px higher, clear of
          the nav with margin to spare. */}
      {/* Iter20: locked shows the locked copy and the locked list
          only, like Networks — not the full form disabled. */}
      {!isLocked && (
      <Card>
        {editingId !== null && (
          <CardHeader>
            <CardTitle>Edit alert</CardTitle>
          </CardHeader>
        )}
        <CardContent className={editingId === null ? 'pt-6' : undefined}>
          <form onSubmit={(event) => void handleSave(event)} className="space-y-4">
            <ChainSearchSelect
              chains={SUPPORTED_CHAINS}
              value={chain}
              onChange={handleChainChange}
              id="price-alert-chain"
              recentKey={RECENT_KEY}
              hideLabel
              disabled={isLocked}
            />
            {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(chain) && (
              <p role="note" className="text-sm text-ink">
                {chainConfig(chain).displayName} is off in Networks, so its balance stays
                hidden on Home and Assets.{' '}
                <button
                  type="button"
                  className="font-medium text-link underline underline-offset-4"
                  disabled={isLocked}
                  onClick={() => setChainEnabled(chain, true)}
                >
                  Turn {chainConfig(chain).displayName} on
                </button>
              </p>
            )}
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
                  disabled={isLocked}
                  onClick={() => {
                    setAssetChoice({ kind: 'native', chain });
                    setNote(null);
                  }}
                >
                  {chainConfig(chain).symbol}
                </Button>
                {tokensOnChain.map((token) => (
                  <Button
                    key={tokenKey(token.chain, token.contract)}
                    type="button"
                    variant={
                      assetChoice.kind === 'token' &&
                      sameContract(
                        token.chain,
                        assetChoice.contract,
                        token.contract,
                      )
                        ? 'primary'
                        : 'secondary'
                    }
                    size="sm"
                    aria-pressed={
                      assetChoice.kind === 'token' &&
                      sameContract(
                        token.chain,
                        assetChoice.contract,
                        token.contract,
                      )
                    }
                    disabled={isLocked}
                    onClick={() => {
                      setAssetChoice({
                        kind: 'token',
                        chain,
                        contract: token.contract,
                      });
                      setNote(null);
                    }}
                  >
                    {token.symbol}
                  </Button>
                ))}
              </div>
              {tokensOnChain.length === 0 && (
                <p className="text-sm text-muted-foreground">
                  No other tokens on this chain — add in{' '}
                  <Link
                    to="/assets"
                    className="text-panel-accent underline underline-offset-4"
                  >
                    Assets
                  </Link>
                  .
                </p>
              )}
              {selectedTarget !== null && (
                <p className="text-sm text-muted-foreground">
                  {selectedPrice !== undefined
                    ? `Now ${formatUsdAmount(selectedPrice)}`
                    : 'Unavailable — alert still saves.'}
                  {/* S8-02c (S6-04 pattern): a duration, never a clock time. */}
                  {lastCheckMs !== null &&
                    ` · ${formatLastChecked(lastCheckMs, nowMs).replace(/^Checked /, '')}.`}
                </p>
              )}
            </div>
            <div className="space-y-2">
              <Label id="price-alert-direction-label">Tell me when it goes</Label>
              <SegmentedControl
                ariaLabel="Tell me when it goes"
                value={direction}
                onChange={(next) => { setDirection(next); setNote(null); }}
                options={[
                  { value: 'above', label: 'Above', disabled: isLocked },
                  { value: 'below', label: 'Below', disabled: isLocked },
                ]}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="price-alert-threshold">Price (USD)</Label>
              <Input
                id="price-alert-threshold"
                type="text"
                inputMode="decimal"
                placeholder="100"
                value={threshold}
                disabled={isLocked}
                onPaste={amountPasteHandler((value) => {
                  setThreshold(value);
                  setNote(null);
                })}
                onChange={(event) => {
                  setThreshold(event.target.value);
                  setNote(null);
                  if (errorField === 'threshold') {
                    setError(null);
                    setErrorField(null);
                  }
                }}
                autoComplete="off"
                aria-invalid={errorField === 'threshold'}
                aria-describedby={errorField === 'threshold' ? 'price-alert-error' : undefined}
              />
              {selectedTarget !== null &&
              selectedPrice !== undefined &&
              errorField !== 'threshold' &&
              (canonicalDecimalAmountText(threshold.trim().replace(/^\$/, '')) !== null &&
                Number(canonicalDecimalAmountText(threshold.trim().replace(/^\$/, ''))) > 0) &&
              ((direction === 'above' &&
                selectedPrice >=
                  Number(canonicalDecimalAmountText(threshold.trim().replace(/^\$/, '')))) ||
                (direction === 'below' &&
                  selectedPrice <
                    Number(canonicalDecimalAmountText(threshold.trim().replace(/^\$/, ''))))) ? (
                <p className="text-sm text-muted-foreground">
                  Already passed — fires on next crossing back.
                </p>
              ) : null}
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
            {/* Launch-loop-again iter15: announce the armed remove. */}
            <span role="status" className="sr-only">
              {confirmDeleteId !== null
                ? 'Remove armed. Confirm remove, or Keep to cancel.'
                : armNote}
            </span>
            <div className="flex flex-wrap gap-2">
              <Button type="submit" id="price-alert-add" size="md" disabled={isSaving || isLocked}>
                {isSaving ? 'Saving…' : editingId === null ? 'Add alert' : 'Save changes'}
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
      )}

      {/* Text diet: one line, no card. Blocked/unsupported keep the
          honesty clause — alerts still show here. */}
      <div className="flex flex-wrap items-center gap-3">
        <p className="text-sm text-muted-foreground">
          {notificationPermission === 'granted'
            ? 'Notifications on.'
            : notificationPermission === 'denied'
              ? 'Notifications blocked — alerts show here.'
              : notificationPermission === 'unsupported'
                ? 'Notifications unsupported — alerts show here.'
                : 'Notifications off.'}
        </p>
        {notificationPermission === 'default' && (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            aria-label="Enable notifications"
            onClick={() => void handleRequestPermission()}
          >
            Enable
          </Button>
        )}
      </div>

      <div className="space-y-3">
        <h2 className="font-semibold">
          Alerts {!isLocked && alerts.length > 0 ? `(${alerts.length})` : ''}
        </h2>
        {isLocked ? (
          // Launch-loop-again iter10: alert thresholds are the user's
          // own data; while locked they hide like saved addresses
          // instead of listing in full.
          <EmptyState title="Locked" description="Unlock to see your alerts." />
        ) : alerts.length === 0 ? (
          <EmptyState
            title="No alerts yet"
            action={
              <Button type="button" size="sm" asChild>
                <Link to="/assets">Assets</Link>
              </Button>
            }
          />
        ) : (
          <ul className="divide-y divide-border overflow-hidden rounded-flat-lg border border-border bg-paper">
            {alerts.map((entry) => {
              const current = currentPriceFor(entry.target);
              const confirming = confirmDeleteId === entry.id;
              return (
                <li key={entry.id} className="space-y-2 px-4 py-3">
                  <span className="flex flex-wrap items-center gap-2">
                    <span className="min-w-0 flex-1">
                      <span className="block font-semibold">
                        {priceAlertTargetLabel(entry.target)}
                        {!entry.enabled && (
                          <span className="ml-2 text-sm font-medium text-muted-foreground">Paused</span>
                        )}
                      </span>
                      <span className="block text-sm text-muted-foreground tabular-nums">
                        {priceAlertConditionText(entry)}
                        {current !== undefined
                          ? ` · now ${formatUsdAmount(current)}`
                          : ' · price unavailable'}
                        {current !== undefined &&
                        ((entry.direction === 'above' &&
                          current >= entry.thresholdUsd) ||
                          (entry.direction === 'below' &&
                            current < entry.thresholdUsd))
                          ? ' · already passed'
                          : ''}
                      </span>
                      {entry.lastFiredAtMs !== null && (
                        <span className="block text-sm text-muted-foreground tabular-nums">
                          {`Last fired ${formatFiredAt(entry.lastFiredAtMs)}${entry.lastFiredPriceUsd !== null ? ` at ${formatUsdAmount(entry.lastFiredPriceUsd)}` : ''}`}
                        </span>
                      )}
                    </span>
                  </span>
                  <span className="flex flex-wrap gap-2">
                    <Button type="button" variant="secondary" size="sm" disabled={isLocked} onClick={() => handleEdit(entry)}>
                      Edit
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      size="sm"
                      aria-pressed={entry.enabled}
                      disabled={isLocked}
                      onClick={() => handleToggle(entry)}
                    >
                      {entry.enabled ? 'Pause' : 'Resume'}
                    </Button>
                    {/* Launch-loop-again iter15: one button element
                        for both states — swapping elements dropped
                        keyboard focus to the page body on arming. */}
                    <Button
                      type="button"
                      id={`price-alert-remove-${entry.id}`}
                      variant={confirming ? 'destructive' : 'secondary'}
                      size="sm"
                      aria-label={
                        confirming
                          ? `Confirm remove ${priceAlertTargetLabel(entry.target)} alert`
                          : `Remove ${priceAlertTargetLabel(entry.target)} alert`
                      }
                      disabled={isLocked}
                      onClick={(event) => handleDelete(entry, event)}
                    >
                      {confirming ? 'Confirm remove' : 'Remove'}
                    </Button>
                    {confirming && (
                      <Button
                        type="button"
                        variant="secondary"
                        size="sm"
                        onClick={() => {
                          setConfirmDeleteId(null);
                          setArmNote('Remove cancelled.');
                          document.getElementById(`price-alert-remove-${entry.id}`)?.focus();
                        }}
                      >
                        Keep
                      </Button>
                    )}
                  </span>
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </section>
  );
}
