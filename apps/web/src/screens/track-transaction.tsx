// track-transaction.tsx — TrackTransactionScreen: hash lookup.
//
// Looks up a transaction hash (or an address's recent activity) on any
// supported chain and shows the result (TransactionDetails): status,
// amount, fee, confirmations and an explorer link. A hash the chain
// cannot resolve is reported as unavailable, never as a fabricated
// transaction.

import { useEffect, useMemo, useRef, useState } from 'react';
import { Badge } from '../ui/components/badge';
import { Link, useSearchParams } from 'react-router';
import { chainConfig, SUPPORTED_CHAINS } from '../wallet/chains';
import { CHAIN_DECIMALS, formatListAmountWithSymbol, formatNativeWithSymbol } from '../wallet/chain-amount-format';
import { formatDate, formatDateTime, txRowKey } from './tx-row';
import {
  hashShape,
  lookupTransaction,
  getRecentActivity,
  type TrackedTx,
  type TrackerLookupResult,
  type TrackerActivityResult,
} from '../wallet/tracker';
import { detectAddressFormat, shortenAddress } from '../wallet/address-detection';
import { Button } from '../ui/components/button';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { ChainSearchSelect, readLastUsedChain } from './chain-search-select';
import { Card, CardContent } from '../ui/components/card';
import { Alert, AlertDescription } from '../ui/components/alert';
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
      `That looks like an Ethereum-style transaction hash, not a ${chainLabel} one.`,
      `${chainLabel} hashes are 64 hexadecimal characters without the 0x prefix. Change the chain above, or check what you pasted.`,
    ];
  }
  if (shape === 'utxo') {
    return [
      'That looks like a 64-character hexadecimal hash, not an Ethereum-style one.',
      `On ${chainLabel}, transaction hashes start with 0x. Change the chain above, or check what you pasted.`,
    ];
  }
  if (shape === 'sol') {
    return [
      `That looks like a Solana transaction signature, not a ${chainLabel} hash.`,
      `${chainLabel} hashes are 64 hexadecimal characters (0x… on Ethereum-style chains). Change the chain above, or check what you pasted.`,
    ];
  }
  return [
    "That doesn't look like a transaction hash.",
    'Transaction hashes are 64 hexadecimal characters (0x… on Ethereum-style chains) or an 87–88 character base58 string (Solana). Check what you pasted and try again.',
  ];
}

function amountLabel(
  amount: Parameters<typeof formatNativeWithSymbol>[0] | null,
  chain: ChainId,
  // Deep Audit 2 (U-AMT): the recent-activity rows are list rows —
  // cap at 6 decimals like Activity. The lookup-result table below
  // keeps the exact amount (it is a detail view) — except the Fee
  // (Deep Audit 4, C-N2), which caps at 6 decimals like the asset
  // detail balance (A-N3); the exact fee stays in the title.
  capped = false,
): string {
  if (amount === null) return 'Not reported by the indexer';
  return capped
    ? formatListAmountWithSymbol(amount, CHAIN_DECIMALS[chain], chainConfig(chain).symbol)
    : formatNativeWithSymbol(amount, CHAIN_DECIMALS[chain], chainConfig(chain).symbol);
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

function directionLabel(direction: string): string {
  if (direction === 'in' || direction === 'received') return 'Received';
  if (direction === 'out' || direction === 'sent') return 'Sent';
  return 'Self transfer';
}

// The first Bitcoin transfer — Satoshi to Hal Finney, block 170,
// 12 January 2009 (the first transaction ever sent between two
// people). Used only as the worked example in the guidance section
// below; nothing about it is presented as a result until the live
// indexer returns one. (An earlier comment called it the genesis
// block's coinbase — it is not: the genesis coinbase is 4a5e1e4b in
// block 0. The 50 BTC the lookup shows is this transaction's total
// outputs: 10 BTC to Hal Finney plus 40 BTC change.)
const GENESIS_BTC_HASH =
  'f4184fc596403b9d638783cf57adfe4c75c605f6356fbc91338530e9831e9e16';

// Guidance below the lookup form, collapsed by default (Phase 2, Lane D):
// the lookup is the job of this screen, so the tool comes first and the
// help sits behind one tap — a native details/summary, so it stays
// keyboard-accessible with no extra state. Lane X (Lane D #98/#99):
// the step cards and "what a result shows" list are gone — the form
// labels already say it. Only the first-transfer example stays,
// with its live lookup button.
function TrackGuide({ onUseExample }: { onUseExample: () => void }) {
  return (
    <section aria-labelledby="track-guide-heading" className="space-y-4 rounded-flat-lg border border-ink bg-paper p-6">
      <h2 id="track-guide-heading" className="font-semibold text-ink">
        How tracking works
      </h2>

      {/* Lane G3 (TR02): the worked example sits behind one tap —
          collapsed by default, so the lookup form stays the job of
          this screen. The summary is the 44px tap target. */}
      <details className="rounded-flat-lg border border-ink bg-paper">
        <summary className="min-h-11 cursor-pointer px-4 py-3 font-semibold text-ink">
          Try the first Bitcoin transaction
        </summary>
        <div className="space-y-3 px-4 pb-4">
          <p className="text-base text-ink">
            The first Bitcoin transaction. Try it.
          </p>
          <code className="block break-all font-mono text-sm text-panel-text">
            {GENESIS_BTC_HASH}
          </code>
          <Button type="button" variant="secondary" onClick={onUseExample}>
            Look up this example
          </Button>
        </div>
      </details>
    </section>
  );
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
    ['Block', data.blockHeight?.toLocaleString('en-GB') ?? 'Not in a block yet'],
    ['From', data.from ?? 'Unknown'],
    ['To', data.to ?? 'Unknown'],
    ['Amount', amountLabel(data.amountBaseUnits, chain)],
    ['Fee', amountLabel(data.feeBaseUnits, chain, true), amountLabel(data.feeBaseUnits, chain)],
    ['Time', dateLabel(data.timestamp)],
  ];

  return (
    <Card>
      <CardContent className='space-y-4 pt-6'>
        <p className='font-medium'>
          {data.statusLabel}{' — '}
          {data.confirmations === null
            ? 'Confirmations unknown. The indexer reports no block number'
            : `${data.confirmations.toLocaleString('en-GB')} confirmations`}
        </p>
        <p className='text-sm text-muted-foreground'>
          Confirmations shown — not a finality guarantee.
        </p>
        <dl className='space-y-2 text-base'>
          {rows.map(([label, value, title]) => (
            <div key={label} className='grid grid-cols-[5rem_minmax(0,1fr)] gap-4'>
              <dt className='text-muted-foreground'>{label}</dt>
              {/* No truncate: on a phone there is no hover to reveal a
                  cut-off address, so From/To wrap in full (break-all)
                  instead of showing only their start. */}
              <dd className='min-w-0 break-all' title={title ?? value}>{value}</dd>
            </div>
          ))}
        </dl>
        <p className='text-sm text-muted-foreground'>
          {`Source: ${data.source}, checked at ${checkedAt}`}
        </p>
        <a
          href={data.explorerUrl}
          target='_blank'
          rel='noopener noreferrer'
          className='inline-flex min-h-11 items-center text-base underline underline-offset-4'
        >
          View on explorer
        </a>
      </CardContent>
    </Card>
  );
}

export function TrackTransactionScreen() {
  const { devnetEnabled, xpubs: xpubsRaw, addresses: addressesRaw } = useWallet();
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
  const [hash, setHash] = useState(() => searchParams.get('hash') ?? '');
  const [tonAddress, setTonAddress] = useState('');
  // Watch-only display programme (audit F12): the address starts at
  // ?address= when the URL names one, and is prefilled from the first
  // watched wallet below — /track used to open on a blank generic
  // lookup (Bitcoin) that ignored the watched wallet entirely.
  const [address, setAddress] = useState(() => searchParams.get('address') ?? '');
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
    const target =
      paramAddress !== null && paramAddress.trim() !== ''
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
    if (paramAddress === null && !addressTouched && address.trim() === '') {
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

  // Fills the form with the real genesis-transaction example and runs a
  // live lookup against the indexer; the result is whatever the indexer
  // returns, shown in the lookup area above.
  function useExample() {
    setChain('btc');
    setHash(GENESIS_BTC_HASH);
    setTonAddress('');
    void runLookup(GENESIS_BTC_HASH, 'btc');
    document.getElementById('transaction-hash')?.scrollIntoView?.();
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
      <header className='space-y-2 max-desktop:space-y-1'>
        <h1 className=' font-bold'>Track a transaction</h1>
        <p className='text-sm text-muted-foreground'>
          Look up a hash, or recent activity for an address.
        </p>
        <p>
          <Badge variant="secondary">Indexers may lag</Badge>
        </p>
      </header>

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
        />

        <form
          className='space-y-4 max-desktop:space-y-3'
          onSubmit={(event) => {
            event.preventDefault();
            void runLookup();
          }}
        >
          <div className='space-y-2'>
            <Label htmlFor='transaction-hash'>Transaction hash</Label>
            <Input
              id='transaction-hash'
              placeholder='Paste a transaction hash'
              value={hash}
              onChange={(event) => setHash(event.target.value)}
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
                onChange={(event) => setTonAddress(event.target.value)}
                aria-describedby='ton-address-note'
              />
              <p id='ton-address-note' className='text-sm text-muted-foreground'>
                TON needs the account address too.
              </p>
            </div>
          )}
          <Button type='submit' disabled={lookup.kind === 'loading'}>
            Look up
          </Button>
        </form>

        {lookup.kind === 'loading' && (
          <BawaLoading label="Looking up…" />
        )}
        {lookup.kind === 'result' && lookup.result.status === 'ok' && (
          <TransactionDetails
            data={lookup.result.data}
            chain={chain}
            checkedAt={new Date(lookup.result.data.fetchedAt).toLocaleTimeString('en-GB')}
          />
        )}
        {lookup.kind === 'result' && lookup.result.status === 'not-found' && (
          <Alert>
            <AlertDescription className='space-y-2'>
              <p>Transaction not found.</p>
              {lookup.result.note && <p>{lookup.result.note}</p>}
              <p>Check the hash and chain, or try again later. Indexers can lag.</p>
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
              <p>Could not look up this transaction.</p>
              <p>{humanReasonMessage(lookup.result.reason, 'track')}</p>
              <Button type='button' variant='secondary' disabled={!canLookup} onClick={() => void runLookup()}>
                Retry
              </Button>
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'invalid-hash' && (
          <Alert>
            <AlertDescription className='space-y-2'>
              <p>{invalidHashCopy(lookup.shape, lookup.chain)[0]}</p>
              <p>{invalidHashCopy(lookup.shape, lookup.chain)[1]}</p>
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'address' && (
          <Alert>
            <AlertDescription className='space-y-2'>
              <p>This looks like {articleFor(lookup.label)} {lookup.label} address, not a transaction hash.</p>
              {lookup.targetChain !== null ? (
                <Button type='button' variant='secondary' onClick={() => showActivityForAddress()}>
                  Show recent activity for this address
                </Button>
              ) : (
                <p>Recent activity for {lookup.label} addresses isn&apos;t available here yet.</p>
              )}
            </AlertDescription>
          </Alert>
        )}
        {lookup.kind === 'secret' && (
          <Alert variant='destructive'>
            <AlertDescription className='space-y-2'>
              <p>That looks like a recovery phrase, not a transaction hash. It was cleared — never paste a recovery phrase here.</p>
            </AlertDescription>
          </Alert>
        )}

      </div>

      <section aria-labelledby='recent-activity-heading' className='space-y-4 max-desktop:space-y-3 border-t pt-6 max-desktop:pt-4'>
        <h2 id='recent-activity-heading' className=' font-semibold'>
          Recent activity for an address
        </h2>
        {/* The activity lookup reuses the chain picked above; name it
            here, because the picker is a screen away once scrolled. */}
        <p className='text-sm text-muted-foreground'>
          On {chainConfig(chain).displayName}.
        </p>
        <form
          className='space-y-3'
          onSubmit={(event) => {
            event.preventDefault();
            void runActivity();
          }}
        >
          <div className='space-y-2'>
            <Label htmlFor='activity-address'>Address</Label>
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
              }}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.shiftKey) {
                  event.preventDefault();
                  event.currentTarget.form?.requestSubmit();
                }
              }}
              required
              className='min-h-12 w-full min-w-0 resize-none break-all rounded-flat-sm border border-ink bg-paper px-4 py-3 text-base text-ink [field-sizing:content] focus-visible:border-ink'
            />
          </div>
          <Button
            type='submit'
            disabled={!address.trim() || activity.kind === 'loading'}
          >
            Show recent activity
          </Button>
          {/* P0-6: a disabled button with no reason reads as broken.
              Say what unblocks it. */}
          {!address.trim() && activity.kind !== 'loading' && (
            <p className='text-sm text-muted-foreground'>
              Enter an address above to see its recent activity.
            </p>
          )}
        </form>

        {activity.kind === 'loading' && (
          <BawaLoading
            label={
              activity.attempt > 0
                ? `Loading recent activity… Retrying, attempt ${activity.attempt + 1} of ${ACTIVITY_MAX_ATTEMPTS}.`
                : 'Loading recent activity…'
            }
          />
        )}
        {activity.kind === 'result' && activity.result.status === 'ok' && activity.result.data.length === 0 && (
          <div className='space-y-1 text-base'>
            <p>No transactions found for this address.</p>
          </div>
        )}
        {activity.kind === 'result' && activity.result.status === 'ok' && activity.result.data.length > 0 && (
          <>
            <ul className='space-y-2'>
              {activity.result.data.slice(0, 10).map((tx) => (
                <li key={txRowKey(tx)}>
                  <Link
                    to={`/transactions/${encodeURIComponent(tx.hash)}`}
                    className='flex flex-wrap items-center justify-between gap-2 rounded-flat-sm border p-3 text-base hover:bg-panel-hover'
                  >
                    {/* Deep Audit 2 (C-F13): the row used to show
                        only direction | amount | numeric date — no
                        counterparty, no status — while Activity rows
                        show both. The date was already spelled out
                        (Batch 1 U-TRACKDATE); counterparty + status
                        join it here. Full TxRow unification stays a
                        follow-up (C U4). */}
                    <span className='font-medium'>{directionLabel(tx.direction)}</span>
                    {' '}
                    <span className='font-mono text-sm text-muted-foreground'>
                      {tx.hash.length > 14
                        ? `${tx.hash.slice(0, 8)}…${tx.hash.slice(-6)}`
                        : tx.hash}
                    </span>
                    {' '}
                    <span>{amountLabel(tx.amountBaseUnits, chain, true)}</span>
                    {' '}
                    <span className='text-muted-foreground'>
                      {tx.counterparty !== null && tx.counterparty !== ''
                        ? `${tx.direction === 'in' ? 'From ' : tx.direction === 'out' ? 'To ' : ''}${shortenAddress(tx.counterparty)} · `
                        : ''}
                      {dateLabel(tx.timestamp, true)}
                      {` · ${tx.status === 'failed' ? 'Failed' : tx.status === 'pending' ? 'Pending' : 'Confirmed'}`}
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
            {/* Partials fix (2026-11-28): name the history source
                under the list, as the lookup above already does —
                and carry Routescan's free-plan "Powered by
                Routescan.io APIs" mention when it answered. */}
            <p className='text-sm text-muted-foreground'>
              {`Data: public indexers (${activity.result.source})`}
              {activity.result.source === 'routescan'
                ? ' — Powered by Routescan.io APIs'
                : ''}
            </p>
          </>
        )}
        {activity.kind === 'result' && (activity.result.status === 'unavailable' || activity.result.status === 'error') && (
          <Alert variant='destructive'>
            <AlertDescription className='space-y-2'>
              <p>{humanReasonMessage(activity.result.reason, 'track')}</p>
              <p>Recent activity could not be loaded.</p>
              {/* Item 7 (c): a transient failure was already retried
                  automatically (up to 3 attempts with backoff) before
                  this error showed — say so, so the user knows the
                  Retry below is a fresh cycle, not the first try. */}
              {activity.result.status === 'error' &&
                isTransientReason(activity.result.reason) && (
                  <p>
                    Tried {ACTIVITY_MAX_ATTEMPTS} times — the indexer
                    stayed unreachable.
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

      <div>
        <TrackGuide onUseExample={useExample} />
      </div>
    </div>
  );
}
