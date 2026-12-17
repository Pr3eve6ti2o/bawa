// track-transaction.tsx — TrackTransactionScreen: hash lookup.
//
// Looks up a transaction hash (or an address's recent activity) on any
// supported chain and shows the result (TransactionDetails): status,
// amount, fee, confirmations and an explorer link. A hash the chain
// cannot resolve is reported as unavailable, never as a fabricated
// transaction.

import { useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import { chainConfig, SUPPORTED_CHAINS } from '../wallet/chains';
import { CHAIN_DECIMALS, formatNativeWithSymbol } from '../wallet/chain-amount-format';
import { formatClockTime, formatDate, formatDateTime, TxRow, txRowKey } from './tx-row';
import {
  hashShape,
  lookupTransaction,
  getRecentActivity,
  type TrackedTx,
  type TrackerLookupResult,
  type TrackerActivityResult,
} from '../wallet/tracker';
import { detectAddressFormat } from '../wallet/address-detection';
import { Button } from '../ui/components/button';
import { Input } from '../ui/components/input';
import { isComposingKey } from '../ui/components/keyboard';
import { Label } from '../ui/components/label';
import { ChainSearchSelect, readLastUsedChain } from './chain-search-select';
import { Card, CardContent } from '../ui/components/card';
import { Alert, AlertDescription } from '../ui/components/alert';
import { EmptyState, PageHeader } from '../ui/components/patterns';
import { BawaLoading } from '../ui/components/loading';
import {
  ensureAdapters,
  ensureDevnetAdapters,
  humanReasonMessage,
  isTransientReason,
  useWallet,
} from '../state/wallet-context';

type ChainId = (typeof SUPPORTED_CHAINS)[number];
// Result states wrap the tracker result so the discriminant is always
// `kind`: the tracker unions discriminate on `status`, not `kind`.
type LookupState =
  | { kind: 'idle' }
  | { kind: 'loading' }
  | { kind: 'result'; result: TrackerLookupResult }
  // F4 (I-31): the pasted value was an address, not a hash — named
  // here with the chain its activity belongs on (null when no
  // supported chain can show it), instead of letting the tracker
  // mislabel it as a malformed hash.
  | { kind: 'address'; value: string; label: string; targetChain: ChainId | null }
  // F4 (I-31): the pasted value looked like a recovery phrase.
  | { kind: 'secret' }
  // S8-02b: the pasted value looked like no transaction hash at all
  // (or like another chain's hash) — named here instead of letting
  // the tracker call it a lookup failure ("Could not look up this
  // transaction. Please try again later." + a Retry that fails
  // identically). `shape` is the detected hash shape (null when the
  // value matches none); `chain` is the chain it was checked against.
  | { kind: 'invalid-hash'; shape: 'evm' | 'utxo' | 'sol' | null; chain: ChainId };
type ActivityState =
  | { kind: 'idle' }
  | { kind: 'loading'; attempt: number }
  | { kind: 'result'; result: TrackerActivityResult };

// Item 7 (c): a single 429 used to end the address lookup at once with
// "network is busy". Transient indexer failures (429 / rate-limit, 5xx,
// timeouts, network errors — the shared isTransientReason set) are now
// retried automatically with backoff before the error is shown.
const ACTIVITY_MAX_ATTEMPTS = 3;

const sleep = (ms: number): Promise<void> =>
  new Promise((resolve) => {
    setTimeout(resolve, ms);
  });

function errorReason(error: unknown): string {
  return error instanceof Error && error.message
    ? error.message
    : 'An unexpected error occurred. Please try again.';
}

// S8-02b: the tracker's invalid-format reasons, matched by shape
// rather than enumerated per chain — 'Invalid Bitcoin transaction
// hash format.', 'Invalid Ethereum transaction hash format.',
// 'Invalid transaction hash format.', and the rest.
function isInvalidHashFormatReason(reason: string): boolean {
  return /^Invalid (.* )?transaction hash format\.$/.test(reason);
}

// S8-02b: the invalid-hash copy. The shape names what the value
// actually looks like; the chain names what was expected. A shape
// that matches the chain can never reach here — the tracker accepts
// it — so each branch assumes the mismatch it describes.
function invalidHashCopy(
  shape: 'evm' | 'utxo' | 'sol' | null,
  chain: ChainId,
): [string, string] {
  const chainLabel = chainConfig(chain).displayName;
  if (shape === 'evm') {
    return [
      `Ethereum-style hash, not ${chainLabel}.`,
      `${chainLabel} hashes have no 0x prefix. Change chain or check the paste.`,
    ];
  }
  if (shape === 'utxo') {
    return [
      '64-character hash, not Ethereum-style.',
      `${chainLabel} hashes start with 0x. Change chain or check the paste.`,
    ];
  }
  if (shape === 'sol') {
    return [
      `Solana signature, not a ${chainLabel} hash.`,
      'Change chain or check the paste.',
    ];
  }
  return [
    "Not a transaction hash shape.",
    'Check what you pasted.',
  ];
}

function amountLabel(
  amount: Parameters<typeof formatNativeWithSymbol>[0] | null,
  chain: ChainId,
): string {
  if (amount === null) return 'Unavailable';
  return formatNativeWithSymbol(amount, CHAIN_DECIMALS[chain], chainConfig(chain).symbol);
}

// F4 (I-31): "a Bitcoin address" but "an Ethereum address".
function articleFor(label: string): 'a' | 'an' {
  return /^[AEIOU]/i.test(label) ? 'an' : 'a';
}

function dateLabel(value: number | string | null, short = false): string {
  if (value === null) return 'Unknown';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return 'Unknown';
  // Deep Audit 2 (U-TRACKDATE): the short form is the shared
  // spelled-out date ("4 Dec 2026"), never numeric "04/12/2026" —
  // one transaction, one date format, on every screen.
  // Deep Audit 4 (C-N1): the full form is the same human formatter
  // the Activity detail "Date" field uses ("5 Dec 2026, 22:20") —
  // the bare toLocaleString used to render numeric "05/12/2026,
  // 22:20:47" here.
  return short
    ? formatDate(date.getTime())
    : formatDateTime(date.getTime());
}

// Iter60: a count is a non-negative whole number, singular at
// one. The raw interpolation read "1 confirmations", and a
// malformed provider count (NaN, 1.5, -1) printed as-is; the
// block height had the same raw form here and on both payment
// pages. Malformed reads unknown, never a guessed count.
function wholeCount(value: number): number | null {
  return Number.isFinite(value) && value >= 0 ? Math.floor(value) : null;
}

function confirmationsLabel(value: number): string {
  const count = wholeCount(value);
  if (count === null) return 'confirmations unknown';
  return count === 1
    ? '1 confirmation'
    : `${count.toLocaleString('en-GB')} confirmations`;
}

function blockHeightLabel(value: number | null): string {
  if (value === null) return 'Not in a block yet';
  const count = wholeCount(value);
  return count === null ? 'Unknown' : count.toLocaleString('en-GB');
}

export function checkedAtLabel(fetchedAt: number): string {
  // Iter63: the time alone, with seconds ("08:18:24"), said
  // nothing about which day was checked; the date shows when
  // it is not today and seconds drop, as elsewhere.
  return formatClockTime(fetchedAt) ?? 'an unknown time';
}

// P0-6: exported so the transaction-detail route can render the same
// lookup result Track shows (one home for the lookup-result UI).
export function TransactionDetails({ data, chain, checkedAt }: {
  data: TrackedTx;
  chain: ChainId;
  checkedAt: string;
}) {
  // Deep Audit 4 (C-N2): the Fee caps at 6 decimals like every
  // other list-style amount (A-N3); the exact fee is the row's title,
  // one hover/tap away. The Amount keeps its exact figure.
  const rows: [string, string, string?][] = [
    ['Block', blockHeightLabel(data.blockHeight)],
    ['From', data.from ?? 'Unknown'],
    ['To', data.to ?? 'Unknown'],
    ['Amount', amountLabel(data.amountBaseUnits, chain)],
    ['Fee', amountLabel(data.feeBaseUnits, chain)],
    ['Time', dateLabel(data.timestamp)],
  ];

  return (
    <Card>
      <CardContent className='space-y-4 pt-6'>
        <p className='font-medium tabular-nums'>
          {data.statusLabel}{' — '}
          {data.confirmations === null
            ? 'confirmations unknown'
            : confirmationsLabel(data.confirmations)}
          <span className='font-normal text-muted-foreground'>
            {' '}(not a finality guarantee)
          </span>
        </p>
        <dl className='space-y-2 text-base'>
          {rows.map(([label, value]) => (
            <div key={label} className='grid grid-cols-[5rem_minmax(0,1fr)] gap-4'>
              <dt className='text-muted-foreground'>{label}</dt>
              {/* No truncate: on a phone there is no hover to reveal a
                  cut-off address, so From/To wrap in full (break-all)
                  instead of showing only their start. */}
              <dd className='min-w-0 break-all tabular-nums'>{value}</dd>
            </div>
          ))}
        </dl>
        <p className='text-sm text-muted-foreground' title={`Checked ${checkedAt}`}>
          {data.source}
        </p>
        <a
          href={data.explorerUrl}
          target='_blank'
          rel='noopener noreferrer'
          className='inline-flex min-h-11 items-center text-base underline underline-offset-4'
        >
          View on explorer
        {/* Iter65: a new-tab link did not say so. */}
        <span className="sr-only"> (opens in a new tab)</span>
        </a>
      </CardContent>
    </Card>
  );
}

export function TrackTransactionScreen() {
  const { devnetEnabled, enabledChains, setChainEnabled, xpubs: xpubsRaw, addresses: addressesRaw } = useWallet();
  // Older mocked contexts may not provide the new fields; default them
  // so the screen still renders.
  const xpubs = xpubsRaw ?? {};
  const addresses = addressesRaw ?? {};
  const [searchParams] = useSearchParams();
  // P1 (Lane S1): the chain starts at the last-used chain — the
  // shared last-used pick — unless the URL names one (?chain=).
  // Deep Audit 2 (C-F15): the fallback is Ethereum, matching
  // Address book and Price alerts — Track used to open on Bitcoin.
  const [chain, setChain] = useState<ChainId>(
    () =>
      SUPPORTED_CHAINS.find((id) => id === searchParams.get('chain')) ??
      readLastUsedChain(SUPPORTED_CHAINS) ??
      'eth',
  );
  // Launch-loop-again iter10: the typed hash survives in-app
  // navigation (sessionStorage, cleared while locked); a URL hash wins.
  const [hash, setHash] = useState(() => {
    // Iter44: URL and session drafts were restored unbounded
    // (a 200,000-character hash live-verified whole). Bound
    // to a real hash field size, empty otherwise.
    const fromUrl = searchParams.get('hash');
    if (fromUrl && fromUrl.length <= 512) return fromUrl;
    try {
      const draft = sessionStorage.getItem('bawa:track-draft-hash') ?? '';
      return draft.length <= 512 ? draft : '';
    } catch { return ''; }
  });
  useEffect(() => {
    try {
      if (hash === '') sessionStorage.removeItem('bawa:track-draft-hash');
      else sessionStorage.setItem('bawa:track-draft-hash', hash);
    } catch { /* storage unavailable */ }
  }, [hash]);
  const [tonAddress, setTonAddress] = useState('');
  // Watch-only display programme (audit F12): the address starts at
  // ?address= when the URL names one, and is prefilled from the first
  // watched wallet below — /track used to open on a blank generic
  // lookup (Bitcoin) that ignored the watched wallet entirely.
  const [address, setAddress] = useState(() => {
    const fromUrl = searchParams.get('address');
    if (fromUrl && fromUrl.length <= 512) return fromUrl;
    // Launch-loop-again iter12: the typed address survives in-app
    // navigation like the hash draft (session, cleared while locked).
    // Iter44: bounded like the hash draft above.
    try {
      const draft = sessionStorage.getItem('bawa:track-draft-address') ?? '';
      return draft.length <= 512 ? draft : '';
    } catch { return ''; }
  });
  useEffect(() => {
    try {
      if (address === '') sessionStorage.removeItem('bawa:track-draft-address');
      else sessionStorage.setItem('bawa:track-draft-address', address);
    } catch { /* storage unavailable */ }
  }, [address]);
  const [addressTouched, setAddressTouched] = useState(false);
  const [lookup, setLookup] = useState<LookupState>({ kind: 'idle' });
  const [activity, setActivity] = useState<ActivityState>({ kind: 'idle' });
  const lookupRequest = useRef(0);
  const activityRequest = useRef(0);
  // The first watched address, if any — the watched wallet's address
  // for its first chain in registry order. The memo's value is the
  // address string; the context objects change identity on every
  // provider update, so the effect below guards on the value, not the
  // object identity.
  const firstWatchedAddress = useMemo(() => {
    for (const id of SUPPORTED_CHAINS) {
      if (xpubs[id] === null || xpubs[id] === undefined) continue;
      const watched = addresses[id]?.[0]?.address;
      if (typeof watched === 'string' && watched !== '') {
        return { chain: id, address: watched };
      }
    }
    return null;
  }, [xpubs, addresses]);
  const autoRanFor = useRef('');
  // The hash alone is enough to submit: a TON lookup without an address
  // is answered honestly by the tracker itself ('unsupported' + reason),
  // so the form never blocks the user from seeing that explanation.
  const canLookup = Boolean(hash.trim());
  // Launch-loop-again iter9: a not-found or failed lookup still
  // offers the chain explorer for the pasted hash — a wrong-chain
  // hash is exactly when checking the explorer helps.
  const explorerBase = chainConfig(chain).historyExplorerBase;
  // Iter51: only a real-sized hash becomes a link, encoded.
  const explorerUrl =
    explorerBase !== undefined &&
    hash.trim() !== '' &&
    hash.trim().length <= 512
      ? `${explorerBase}/tx/${encodeURIComponent(hash.trim())}`
      : null;

  useEffect(() => () => {
    lookupRequest.current += 1;
    activityRequest.current += 1;
  }, []);

  function changeChain(next: ChainId) {
    if (next === chain) return;
    lookupRequest.current += 1;
    activityRequest.current += 1;
    setChain(next);
    setLookup({ kind: 'idle' });
    setActivity({ kind: 'idle' });
  }

  // Watch-only display programme (audit F12): /track opens on the
  // watched wallet's recent activity instead of a blank lookup. The
  // URL wins (?address=, ?chain=); otherwise the first watched
  // address is prefilled and its activity runs once. A 0x address
  // with no ?chain= runs on Ethereum — the address is valid on every
  // EVM chain, and the last-used chain may be a non-EVM one. A typed
  // address is never overwritten, and the run happens once per
  // address (the ref), not on every context update.
  useEffect(() => {
    const paramAddress = searchParams.get('address');
    // Iter47: the field is bounded to 512 but the auto-run
    // used the raw parameter unbounded, so an overlong link
    // ran a lookup the empty field never showed.
    const target =
      paramAddress !== null &&
      paramAddress.trim() !== '' &&
      paramAddress.trim().length <= 512
        ? {
            address: paramAddress.trim(),
            chain: searchParams.get('chain'),
          }
        : firstWatchedAddress;
    if (target === null) return;
    const key = `${target.chain ?? ''}:${target.address}`;
    if (autoRanFor.current === key) return;
    autoRanFor.current = key;
    // ?chain= wins; a 0x address with no ?chain= runs on Ethereum
    // (valid on every EVM chain, and the last-used chain may be a
    // non-EVM one); otherwise the watched wallet's own chain.
    const paramChain = searchParams.get('chain');
    const targetChain =
      paramChain !== null
        ? (SUPPORTED_CHAINS.find((id) => id === paramChain) ?? chain)
        : target.address.startsWith('0x')
          ? 'eth'
          : target.chain !== null && target.chain !== undefined
            ? (SUPPORTED_CHAINS.find((id) => id === target.chain) ?? chain)
            : chain;
    if (
      (paramAddress === null || paramAddress.trim().length > 512) &&
      !addressTouched &&
      address.trim() === ''
    ) {
      setAddress(target.address);
    }
    if (targetChain !== chain) setChain(targetChain);
    void runActivity(target.address, targetChain);
    // runActivity reads the render's state; the effect's own guards
    // (the ref key, the touched/empty checks) are what prevent a
    // second run, so it is intentionally not a dependency.
  }, [firstWatchedAddress, addressTouched, address, chain, searchParams]);

  async function runLookup(hashOverride?: string, chainOverride?: ChainId) {
    const value = (hashOverride ?? hash).trim();
    const lookupChain = chainOverride ?? chain;
    if (!value) return;
    // F4 (I-31): a pasted address or recovery phrase is not a hash —
    // name it here instead of letting the tracker mislabel it as a
    // malformed hash ("Invalid … transaction hash format."). A bare
    // 64-hex string is both a hash and a private-key shape, so it is
    // NOT treated as a secret — it stays a hash candidate (the
    // genesis example is 64 hex).
    const detected = detectAddressFormat(value);
    if (detected !== null && detected.kind === 'secret' && detected.secret === 'mnemonic') {
      setHash('');
      setLookup({ kind: 'secret' });
      return;
    }
    if (detected !== null && detected.kind !== 'secret') {
      const targetChain: ChainId | null =
        detected.kind === 'evm'
          ? 'eth'
          : (SUPPORTED_CHAINS as readonly string[]).includes(detected.chain)
            ? (detected.chain as ChainId)
            : null;
      setLookup({
        kind: 'address',
        value,
        label: detected.kind === 'evm' ? 'Ethereum' : detected.label,
        targetChain,
      });
      return;
    }
    // S8-02b: a value that matches no hash shape is not a lookup
    // failure — say so without calling the tracker. TON also takes
    // a 44-character base64 hash (43 + '='), which hashShape does
    // not cover.
    const shape = hashShape(value);
    if (
      shape === null &&
      !(lookupChain === 'ton' && /^[A-Za-z0-9+/]{43}=$/.test(value))
    ) {
      setLookup({ kind: 'invalid-hash', shape: null, chain: lookupChain });
      return;
    }
    const request = ++lookupRequest.current;
    const addressForTon = lookupChain === 'ton' ? tonAddress.trim() : undefined;
    setLookup({ kind: 'loading' });
    try {
      const result = await lookupTransaction(lookupChain, value, { address: addressForTon, devnet: devnetEnabled });
      if (request !== lookupRequest.current) return;
      // S8-02b: the tracker rejects a hash of another chain's shape
      // ("Invalid … transaction hash format.") — a wrong chain, not
      // a failed lookup. Name it instead of the generic error + Retry.
      if (result.status === 'error' && isInvalidHashFormatReason(result.reason)) {
        setLookup({ kind: 'invalid-hash', shape, chain: lookupChain });
        return;
      }
      setLookup({ kind: 'result', result });
    } catch (error: unknown) {
      if (request !== lookupRequest.current) return;
      const reason = errorReason(error);
      if (isInvalidHashFormatReason(reason)) {
        setLookup({ kind: 'invalid-hash', shape, chain: lookupChain });
        return;
      }
      setLookup({ kind: 'result', result: { status: 'error', reason } });
    }
  }

  // F4 (I-31): the pasted address becomes the activity lookup — it
  // fills the address field, moves to the address's chain (Ethereum
  // for a 0x address: valid on every EVM chain, and the last-used
  // chain may be a non-EVM one), and runs the activity. The hash
  // field is cleared: the address was never a hash.
  function showActivityForAddress(): void {
    if (lookup.kind !== 'address' || lookup.targetChain === null) return;
    const value = lookup.value;
    const targetChain = lookup.targetChain;
    setHash('');
    setAddress(value);
    setAddressTouched(true);
    if (targetChain !== chain) changeChain(targetChain);
    else setLookup({ kind: 'idle' });
    void runActivity(value, targetChain);
    document.getElementById('recent-activity-heading')?.scrollIntoView?.();
  }

  async function runActivity(addressOverride?: string, chainOverride?: ChainId) {
    const value = (addressOverride ?? address).trim();
    if (!value) return;
    const activityChain = chainOverride ?? chain;
    const request = ++activityRequest.current;
    // P0-6: the history adapters load lazily — on a cold visit to
    // /track nothing has registered them yet, so the activity call
    // would fail at once with "No history adapter…", and a Retry
    // would fail the same way. Load them first so the lookup
    // actually runs and a Retry can succeed.
    try {
      await (devnetEnabled ? ensureDevnetAdapters() : ensureAdapters());
    } catch (error: unknown) {
      if (request === activityRequest.current) {
        setActivity({
          kind: 'result',
          result: { status: 'error', reason: errorReason(error) },
        });
      }
      return;
    }
    let lastResult: TrackerActivityResult | null = null;
    for (let attempt = 0; attempt < ACTIVITY_MAX_ATTEMPTS; attempt += 1) {
      if (request !== activityRequest.current) return;
      setActivity({ kind: 'loading', attempt });
      try {
        const result = await getRecentActivity(activityChain, value, 10, {
          devnet: devnetEnabled,
        });
        if (request !== activityRequest.current) return;
        // Only a transient failure is worth another attempt: a
        // permanent one ('unavailable' — no adapter for the chain, or
        // a non-transient error) settles at once, exactly as before.
        if (
          result.status !== 'error' ||
          !isTransientReason(result.reason) ||
          attempt === ACTIVITY_MAX_ATTEMPTS - 1
        ) {
          setActivity({ kind: 'result', result });
          return;
        }
        lastResult = result;
      } catch (error: unknown) {
        if (request !== activityRequest.current) return;
        const reason = errorReason(error);
        if (
          !isTransientReason(reason) ||
          attempt === ACTIVITY_MAX_ATTEMPTS - 1
        ) {
          setActivity({ kind: 'result', result: { status: 'error', reason } });
          return;
        }
        lastResult = { status: 'error', reason };
      }
      // Transient failure, attempts left: back off (1 s, then 2 s —
      // the fetchWithRetry shape) and try again instead of handing
      // the user a dead end on a 429.
      await sleep(1000 * (attempt + 1));
    }
    // Unreachable in practice — the loop always settles a result — but
    // a terminal state beats leaving the spinner up if it ever is.
    if (request === activityRequest.current && lastResult !== null) {
      setActivity({ kind: 'result', result: lastResult });
    }
  }

  return (
    // Deep Audit 5 (F3, E-N3): the first history row sat at scroll 0
    // with its centre 3 px above the bottom nav, and the chrome
    // treatment alone does not move mid-page rows — a row's position
    // is set by the content above it, and the row height varies with
    // load (Lane E measured a 106 px row whose centre fell under the
    // nav). So the page compacts on mobile: the section gaps tighten
    // (outer, lookup, both forms, recent-activity) and the
    // recent-activity top padding drops. That moves the first row
    // ~52 px up, clear of the nav with margin even for a tall row.
    <div className='space-y-8 max-desktop:space-y-6'>
      <PageHeader title="Track" />

      <div className='space-y-6 max-desktop:space-y-4'>
        {/* Lane 6 redesign: the chain choice was an 84-button wall
            (the hash input sat ~2,100 px down at 390 px). It is now
            the same search picker Receive and Import already use —
            search by name, symbol or id, with the chains actually
            used kept in a Recent row. Same selection, same clearing
            of the results on change; nothing else about the lookup
            changes. */}
        <ChainSearchSelect
          chains={SUPPORTED_CHAINS}
          value={chain}
          onChange={changeChain}
          id='track-chain'
          hideLabel
        />
        {/* Launch-loop-again iter10: a switched-off default chain is
            named here too, as on Receive/Send/Swap. */}
        {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(chain) && (
          <p role='note' className='text-sm text-ink'>
            {chainConfig(chain).displayName} is off in Networks, so its balance stays
            hidden on Home and Assets.{' '}
            <button
              type='button'
              className='font-medium text-link underline underline-offset-4'
              onClick={() => setChainEnabled(chain, true)}
            >
              Turn {chainConfig(chain).displayName} on
            </button>
          </p>
        )}

        <form
          className='space-y-4 max-desktop:space-y-3'
          onSubmit={(event) => {
            event.preventDefault();
            void runLookup();
          }}
        >
          <div className='space-y-2'>
            <Label htmlFor='transaction-hash' className='sr-only'>Transaction hash</Label>
            <Input
              id='transaction-hash'
              placeholder='Paste hash'
              value={hash}
              onChange={(event) => { setHash(event.target.value); setLookup({ kind: 'idle' }); }}
              required
            />
          </div>
          {chain === 'ton' && (
            <div className='space-y-2'>
              {/* C-5: the label used to say "required" while the form
                  submitted without it — the tracker then answers
                  "unsupported" honestly. The field is needed for TON,
                  not required by the form, so the label says so. */}
              <Label htmlFor='ton-account-address'>Account address (needed for TON)</Label>
              <Input
                id='ton-account-address'
                placeholder='EQ… or UQ… address'
                value={tonAddress}
                onChange={(event) => { setTonAddress(event.target.value); setLookup({ kind: 'idle' }); }}
                />
            </div>
          )}
          <Button
            type='submit'
            disabled={lookup.kind === 'loading' || hash.trim() === ''}
            aria-label={
              hash.trim() === '' ? 'Look up — paste a transaction hash first' : undefined
            }
            aria-describedby={hash.trim() === '' ? 'track-hash-hint' : undefined}
          >
            Look up
          </Button>
          {/* Iter20: the disabled reason was aria-only; a first-time
              user saw a grey button with no hint. Say it visibly. */}
          {hash.trim() === '' && (
            <p id='track-hash-hint' className='text-sm text-muted-foreground'>
              Paste a transaction hash first.
            </p>
          )}
        </form>

        {lookup.kind === 'loading' && (
          <BawaLoading label="Loading…" />
        )}
        {lookup.kind === 'result' && lookup.result.status === 'ok' && (
          <TransactionDetails
            data={lookup.result.data}
            chain={chain}
            checkedAt={checkedAtLabel(lookup.result.data.fetchedAt)}
          />
        )}
        {lookup.kind === 'result' && lookup.result.status === 'not-found' && (
          <Alert>
            <AlertDescription className='space-y-2'>
              <p>Not found. Check hash and chain; indexers lag.</p>
              {lookup.result.note && <p>{lookup.result.note}</p>}
              <span className='flex flex-wrap items-center gap-3'>
                <Button type='button' variant='secondary' disabled={!canLookup} onClick={() => void runLookup()}>
                  Retry
                </Button>
                {explorerUrl !== null && (
                  <a
                    href={explorerUrl}
                    target='_blank'
                    rel='noopener noreferrer'
                    className='inline-flex min-h-11 items-center underline underline-offset-4'
                  >
                    View on explorer
                  <span className="sr-only"> (opens in a new tab)</span>
                  </a>
                )}
              </span>
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'result' && lookup.result.status === 'unsupported' && (
          <Alert>
            <AlertDescription>{humanReasonMessage(lookup.result.reason, 'track')}</AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'result' && lookup.result.status === 'error' && (
          <Alert variant='destructive'>
            <AlertDescription className='space-y-2'>
              <p>{humanReasonMessage(lookup.result.reason, 'track')}</p>
              <span className='flex flex-wrap items-center gap-3'>
                <Button type='button' variant='secondary' disabled={!canLookup} onClick={() => void runLookup()}>
                  Retry
                </Button>
                {explorerUrl !== null && (
                  <a
                    href={explorerUrl}
                    target='_blank'
                    rel='noopener noreferrer'
                    className='inline-flex min-h-11 items-center underline underline-offset-4'
                  >
                    View on explorer
                  <span className="sr-only"> (opens in a new tab)</span>
                  </a>
                )}
              </span>
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'invalid-hash' && (
          <Alert>
            <AlertDescription className='space-y-2'>
              <p>{invalidHashCopy(lookup.shape, lookup.chain).join(' ')}</p>
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'address' && (
          <Alert>
            <AlertDescription className='space-y-2'>
              <p>This looks like {articleFor(lookup.label)} {lookup.label} address, not a transaction hash.</p>
              {lookup.targetChain !== null ? (
                <Button type='button' variant='secondary' onClick={() => showActivityForAddress()}>
                  Show activity
                </Button>
              ) : (
                <p>Unavailable for {lookup.label} addresses.</p>
              )}
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'secret' && (
          <Alert variant='destructive'>
            <AlertDescription className='space-y-2'>
              <p>That looks like a recovery phrase. Cleared — never paste one here.</p>
            </AlertDescription>
          </Alert>
        )}

      </div>

      <section aria-labelledby='recent-activity-heading' className='space-y-4 max-desktop:space-y-3 border-t pt-6 max-desktop:pt-4'>
        <h2 id='recent-activity-heading' className='font-semibold'>
          Address activity
        </h2>
        {/* The activity lookup reuses the chain picked above; name it
            here, because the picker is a screen away once scrolled. */}
        <form
          className='space-y-3'
          onSubmit={(event) => {
            event.preventDefault();
            void runActivity();
          }}
        >
          <div className='space-y-2'>
            <Label htmlFor='activity-address' className='sr-only'>Address</Label>
            {/* Reverify fix: a single-line input visually clipped a
                full 42-character address at 390 px (value intact,
                display cut). The field is a wrapping textarea now —
                the whole address stays visible at every width, and
                longer addresses wrap instead of scrolling sideways.
                field-sizing grows it only when the address wraps, so
                the one-line height is unchanged where it fits. Enter
                still submits, as the input did. */}
            <textarea
              id='activity-address'
              value={address}
              rows={1}
              autoComplete='off'
              spellCheck={false}
              autoCapitalize='off'
              autoCorrect='off'
              onChange={(event) => {
                setAddressTouched(true);
                setAddress(event.target.value);
                setActivity({ kind: 'idle' });
              }}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.shiftKey && !isComposingKey(event)) {
                  event.preventDefault();
                  event.currentTarget.form?.requestSubmit();
                }
              }}
              required
              placeholder='Paste address'
              className='min-h-12 w-full min-w-0 resize-none break-all rounded-flat-sm border border-ink bg-paper px-4 py-3 text-base text-ink [field-sizing:content] focus-visible:border-ink'
            />
          </div>
          <Button
            type='submit'
            disabled={!address.trim() || activity.kind === 'loading'}
            aria-label={!address.trim() ? 'Show activity — enter an address first' : undefined}
            aria-describedby={!address.trim() ? 'track-address-hint' : undefined}
          >
            Show activity
          </Button>
          {/* P0-6 + iter20: a disabled button with no visible reason
              reads as broken. Say what unblocks it, visibly. */}
          {!address.trim() && (
            <p id='track-address-hint' className='text-sm text-muted-foreground'>
              Enter an address first.
            </p>
          )}
        </form>

        {activity.kind === 'loading' && (
          <BawaLoading
            label={
              activity.attempt > 0
                ? `Attempt ${activity.attempt + 1}/${ACTIVITY_MAX_ATTEMPTS}…`
                : 'Loading…'
            }
          />
        )}
        {activity.kind === 'result' && activity.result.status === 'ok' && activity.result.data.length === 0 && (
          <EmptyState title="No transactions found" />
        )}
        {activity.kind === 'result' && activity.result.status === 'ok' && activity.result.data.length > 0 && (
          <>
            {/* Iter64: the 10-row cap cut silently; 25
                transactions read as 10. */}
            {activity.result.data.length > 10 ? (
              <p className='text-sm text-muted-foreground'>
                Showing 10 of {activity.result.data.length}
              </p>
            ) : null}
            <ul className='space-y-2'>
              {activity.result.data.slice(0, 10).map((tx) => (
                <TxRow key={txRowKey(tx)} tx={tx} chain={chain} />
              ))}
            </ul>
            {/* Partials fix (2026-11-28): name the history source
                under the list, as the lookup above already does —
                and carry Routescan's free-plan "Powered by
                Routescan.io APIs" mention when it answered. */}
            <p className='text-sm text-muted-foreground'>
              {activity.result.source === 'routescan'
                ? 'Powered by Routescan.io APIs'
                : activity.result.source}
            </p>
          </>
        )}
        {activity.kind === 'result' && (activity.result.status === 'unavailable' || activity.result.status === 'error') && (
          <Alert variant='destructive'>
            <AlertDescription className='space-y-2'>
              <p>Unavailable. {humanReasonMessage(activity.result.reason, 'track')}</p>
              {/* Item 7 (c): a transient failure was already retried
                  automatically (up to 3 attempts with backoff) before
                  this error showed — say so, so the user knows the
                  Retry below is a fresh cycle, not the first try. */}
              {activity.result.status === 'error' &&
                isTransientReason(activity.result.reason) && (
                  <p>
                    Tried {ACTIVITY_MAX_ATTEMPTS} times.
                  </p>
                )}
              {/* P0-6: the lookup error on this screen has a Retry;
                  the activity error had none — same failure, same
                  action. Gated like the lookup Retry: disabled with
                  no address, since a refetch cannot run without one.
                  And only for a real failure ('error'): an
                  'unavailable' result means the chain has no history
                  adapter at all, so a refetch cannot succeed and no
                  Retry is shown. */}
              {activity.result.status === 'error' && (
                <Button type='button' variant='secondary' disabled={!address.trim()} onClick={() => void runActivity()}>
                  Retry
                </Button>
              )}
            </AlertDescription>
          </Alert>
        )}
      </section>

    </div>
  );
}
