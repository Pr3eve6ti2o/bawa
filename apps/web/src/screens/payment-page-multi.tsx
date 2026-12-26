// S6 (UI/UX REDO 2): the multi-token payer page — route /pay?mode=multi.
//
// The payer picks one of the merchant's allowed tokens, sees its
// amount (the merchant's price, converted live from the public
// price feeds — floored, so the payer never overpays on rounding),
// then the QR + token address for that token/chain, and the same
// watch → detected → confirmed → purchase-finished flow as the
// legacy page. The converted amount follows the live rate (the
// rate is disclosed beside the priced total (AP02: live public
// feed, rounded down, locks at detection); locking it at pick
// time is an owner decision, not current behaviour. "Change token" starts
// over with a fresh watch for the new option.
//
// The watcher duplicates the legacy page's check logic,
// parameterised by the selected option — deliberate duplication, not
// a shared helper: the legacy path stays untouched and tested, and
// the shared pure core (derivePaymentStatus) is the single source of
// truth for what counts as paid. The differences are the option
// parameter, the devnet branch, and the sandbox fixture.
//
// Devnet (net=devnet): the devnet adapters are ensured, tracker
// calls pass devnet:true, and no fiat value is shown ("Test payment
// — no fiat value"); the conversion still uses the public feeds
// internally, and the amounts are test amounts on test networks.
//
// Sandbox (S6-07, dev only): ?sandbox=detected|confirmed, gated on
// import.meta.env.DEV in the parent, fakes one incoming transfer for
// the selected option — no network calls, no verdict fetch, no
// enrichment. A production build ignores the param entirely.
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { CHAINS, chainConfig } from '../wallet/chains';
import { normalizeSearchText, searchTextMatches } from '../wallet/search';
import { paymentTokenWatch } from '../wallet/payment-chains';
import {
  formatMachineAmount,
  formatNativeAmount,
} from '../wallet/chain-amount-format';
import {
  isFreshQuote,
  usePrices,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import { tokenKey, tokenKeyOf, type TokenRecord } from '../wallet/tokens';
import {
  getPaymentHistory,
  getPaymentTokenHistory,
  getRecentActivity,
  getRecentTokenActivity,
  lookupTransaction,
} from '../wallet/tracker';
import { ensureAdapters, ensureDevnetAdapters } from '../state/ensure-adapters';
import { humanReasonMessage } from '../state/wallet-context';
import { fetchTokenBalance } from '../wallet/adapters/token-balances';
import type { AdapterTx } from '../wallet/adapters/types';
import {
  buildBawaSendLink,
  buildPaymentUri,
  maxPaymentBaseUnits,
} from '../wallet/payment-links';
import {
  assessPaymentTx,
  fetchPaymentChainView,
  supportsPaymentChainView,
  type PaymentPolicyVerdict,
} from '../wallet/payment-confirmation';
import {
  PAYMENT_FIRST_CHECK_DEADLINE_MS,
  PAYMENT_POLL_BUDGET_MS,
  PAYMENT_POLL_EXTENDED_BUDGET_MS,
  buildPaymentInvoice,
  convertPriceToBaseUnits,
  derivePaymentStatus,
  isKnownCreatedAtMs,
  explorerAddressUrl,
  formatHumanAmountNumber,
  formatLastChecked,
  formatPaymentCountdown,
  paymentProgressPercent,
  paymentProgressPercentText,
  paymentStatusLabel,
  groupExactAmountText,
  paymentBreakdownText,
  mergeIncomingTxs,
  withTransferIds,
  isPaymentWatchUnavailable,
  multiPriceBaseUnits,
  multiPriceDecimals,
  multiPriceSymbol,
  paymentPollIntervalMs,
  paymentOptionKey,
  paymentSetTxs,
  paymentTxHashKey,
  consumedPaymentHashesFor,
  markPaymentHashConsumed,
  paymentInvoiceKey,
  resolveMultiOptions,
  safeExplorerUrl,
  type PaymentIncomingTx,
  type PaymentPageMultiParams,
  type PaymentPageMultiResolvedOption,
  type PaymentStatusResult,
  formatConfirmations,
} from '../wallet/payment-pages';
import { Button } from '../ui/components/button';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { ChainLogo } from './token-logo';
import { fitsQrPayload } from './qr-frame';
import {
  payHeroFontSize,
  tokenOnChainLabel,
  InvoiceCard,
  PaymentTxIdHelp,
  ExpiryLine,
  expiryAtText,
  PaymentBrandRow,
  MerchantMetaLine,
  AmountCopyChip,
  AddressCopyPill,
  PaymentCheckingCard,
  PaymentStepper,
  PaymentFailedBanner,
  QrEnlargeDialog,
  usePaymentSheet,
  ReturnToMerchant,
  SupportLine,
} from './payment-invoice';

function shortAddress(address: string): string {
  return address.length > 20
    ? `${address.slice(0, 8)}\u2026${address.slice(-6)}`
    : address;
}

/** "1 USDC ≈ 0.0004 ETH" — the rate the locked amount was computed at, trimmed to 6 significant digits. */
export function formatPaymentRate(
  priceUsdPerWhole: string,
  optionUsdPerWhole: string,
  priceSymbol: string,
  optionSymbol: string,
): string {
  const rate = Number(priceUsdPerWhole) / Number(optionUsdPerWhole);
  if (!Number.isFinite(rate) || rate <= 0) return '';
  // Iter59: the trailing-zero trim ate whole rates (100000 read
  // as "1", 120000 as "12") and left exponent form for large
  // and tiny rates ("1.00000e+6", "1.23000e-7"). Expand any
  // exponent to plain decimal, trim zeros only after a decimal
  // point, and group thousands like every other figure.
  let text = rate.toPrecision(6);
  const exponentMatch = /^([0-9]+(?:\.[0-9]+)?)e([+-]?[0-9]+)$/.exec(text);
  if (exponentMatch !== null) {
    const mantissa = exponentMatch[1] as string;
    const exponent = Number(exponentMatch[2]);
    const digits = mantissa.replace('.', '');
    const point = (mantissa.split('.')[0] as string).length + exponent;
    text =
      point <= 0
        ? `0.${'0'.repeat(-point)}${digits}`
        : point >= digits.length
          ? digits + '0'.repeat(point - digits.length)
          : `${digits.slice(0, point)}.${digits.slice(point)}`;
  }
  if (text.includes('.')) text = text.replace(/0+$/, '').replace(/\.$/, '');
  const [whole = '0', fraction] = text.split('.');
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  text = fraction === undefined ? grouped : `${grouped}.${fraction}`;
  return `1 ${priceSymbol} ≈ ${text} ${optionSymbol}`;
}

function adapterTxToIncoming(
  tx: AdapterTx,
  chain?: PaymentPageMultiResolvedOption['chain'],
  tokenContract?: string,
): PaymentIncomingTx {
  return {
    hash: tx.hash,
    // A4: the row's ACTUAL chain/contract/recipient rule, not the
    // query's. Stamping the invoice's chain and token onto every
    // adapter row made the wrong-network/token guard untestable in
    // production — a wrong-chain row, a native transfer inside
    // token history, or a transfer to a stranger was credited at
    // face value. Only when the adapter cannot name the contract
    // does the query scoping stand in.
    chain: tx.chain ?? chain,
    tokenContract:
      tx.tokenContract !== undefined ? tx.tokenContract : (tokenContract ?? null),
    recipient: tx.recipient ?? null,
    amountBaseUnits: tx.amountBaseUnits,
    status: tx.status,
    confirmations: null,
    blockHeight: null,
    feeBaseUnits: null,
    explorerUrl: tx.explorerUrl,
    timestamp: tx.timestamp,
  };
}

/** Token record for the price feed: the verified default when known, else the option's own symbol/decimals. */
function tokenRecordForOption(option: PaymentPageMultiResolvedOption): TokenRecord | null {
  if (option.tokenContract === undefined) return null;
  if (option.known !== undefined) return option.known;
  return {
    chain: option.chain,
    contract: option.tokenContract,
    name: option.tokenSymbol,
    symbol: option.tokenSymbol,
    decimals: option.tokenDecimals,
    coingeckoId: null,
    addedAtMs: 0,
  };
}

interface EnrichedTx {
  hash: string;
  confirmations: number | null;
  blockHeight: number | null;
  feeBaseUnits: string | null;
  explorerUrl: string;
}

export function MultiPayerPage({
  params,
  sandbox,
  signedKeyId,
}: {
  params: PaymentPageMultiParams;
  sandbox: 'detected' | 'confirmed' | 'partial' | 'overpaid' | 'failed' | 'waiting' | null;
  signedKeyId?: string | null;
}) {
  const devnet = params.net === 'devnet';
  const resolved = useMemo(() => resolveMultiOptions(params), [params]);
  const { options, skipped } = resolved;
  const skippedNames = [
    ...new Set(
      skipped.map(
        (entry) =>
          `${entry.tokenSymbol ?? chainConfig(entry.chain).symbol} on ${chainConfig(entry.chain).displayName}`,
      ),
    ),
  ];
  const priceSymbol = multiPriceSymbol(params);
  const priceDecimals = multiPriceDecimals(params);
  const priceBaseUnits = multiPriceBaseUnits(params);
  // Human headline from base units, never the link's typed price
  // ("00025", "1,000", 18 fraction digits) verbatim.
  const priceHumanText =
    priceBaseUnits !== null
      ? `${formatHumanAmountNumber(priceBaseUnits, priceDecimals)} ${priceSymbol}`
      : `${params.priceAmount} ${priceSymbol}`;
  const priceExactText =
    priceBaseUnits !== null
      ? `${formatNativeAmount(priceBaseUnits, priceDecimals)} ${priceSymbol}`
      : `${params.priceAmount} ${priceSymbol}`;
  const [selected, setSelected] = useState<PaymentPageMultiResolvedOption | null>(null);
  // Batch 4 remake: token groups collapse like the create wizard —
  // an all-tokens page lists 31 networks, and every group expanded
  // buried the QR thousands of pixels down. The pricing chain and
  // the selected chain start open; search opens matching groups.
  // Options stay mounted (hidden), so the radiogroup is unchanged.
  const [expandedChains, setExpandedChains] = useState<ReadonlySet<string>>(new Set());
  const [tokenFilter, setTokenFilter] = useState('');
  // B-06: once a token is preselected the whole chooser (search
  // + every chain group) collapses behind a one-line summary, so
  // the QR and Open in wallet are not buried below 31 group rows
  // on mobile. Options stay mounted (hidden) while collapsed.
  const [chooserOpen, setChooserOpen] = useState(false);
  const chooserSheetRef = useRef<HTMLElement | null>(null);
  usePaymentSheet(
    selected !== null && chooserOpen,
    chooserSheetRef,
    () => setChooserOpen(false),
    '[data-sheet-return="chooser"]',
  );

  const pricingOption = options.find((option) => option.isPricingOption) ?? null;

  // P1: preselect the default (the pricing option) so the headline
  // amount, the checked radio and the QR always agree — the payer
  // can still pick another token while waiting. No state shows an
  // amount with nothing selected.
  useEffect(() => {
    if (selected === null && pricingOption !== null) {
      setSelected(pricingOption);
    }
  }, [pricingOption, selected]);
  const selectedKey =
    selected === null
      ? null
      : paymentOptionKey(selected.chain, selected.tokenContract);

  // --- Live prices: natives for every chain, tokens for the options ---
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  const optionTokens = useMemo(() => {
    const tokens = new Map<string, TokenRecord>();
    for (const option of options) {
      const record = tokenRecordForOption(option);
      if (record !== null) tokens.set(tokenKeyOf(record), record);
    }
    return [...tokens.values()];
  }, [options]);
  const { state: tokenPricesState, refresh: refreshTokenPrices } =
    useTokenPrices(optionTokens);
  useEffect(() => {
    if (pricesState.status === 'idle') refreshPrices();
  }, [pricesState.status, refreshPrices]);
  useEffect(() => {
    if (tokenPricesState.status === 'idle') refreshTokenPrices();
  }, [tokenPricesState.status, refreshTokenPrices]);

  function usdPriceOf(option: PaymentPageMultiResolvedOption): string | null {
    let entry: PriceEntry | undefined;
    if (option.tokenContract === undefined) {
      entry = pricesState.entries[option.chain];
    } else {
      const record = tokenRecordForOption(option);
      entry =
        record === null
          ? undefined
          : tokenPricesState.entries[tokenKey(record.chain, record.contract)];
    }
    if (entry === undefined || entry.status !== 'fresh') return null;
    if (!isFreshQuote(entry.quote, Date.now())) return null;
    return entry.quote.usdPrice;
  }
  const priceUsd =
    pricingOption === null ? null : usdPriceOf(pricingOption);

  // --- Amounts: the pricing option is exact; every other option is
  // the price converted live (floored), or null when unpriceable. ---
  const amounts = useMemo(() => {
    // The USD lookup, inline so the memo's deps stay honest (the
    // same lookup is a component-level helper below for the rate line).
    function usdOf(option: PaymentPageMultiResolvedOption): string | null {
      let entry: PriceEntry | undefined;
      if (option.tokenContract === undefined) {
        entry = pricesState.entries[option.chain];
      } else {
        const record = tokenRecordForOption(option);
        entry =
          record === null
            ? undefined
            : tokenPricesState.entries[tokenKey(record.chain, record.contract)];
      }
      if (entry === undefined || entry.status !== 'fresh') return null;
      if (!isFreshQuote(entry.quote, Date.now())) return null;
      return entry.quote.usdPrice;
    }
    const map = new Map<string, string | null>();
    for (const option of options) {
      const key = paymentOptionKey(option.chain, option.tokenContract);
      if (option.isPricingOption) {
        map.set(key, priceBaseUnits);
        continue;
      }
      if (priceUsd === null) {
        map.set(key, null);
        continue;
      }
      const optionUsd = usdOf(option);
      if (optionUsd === null) {
        map.set(key, null);
        continue;
      }
      map.set(
        key,
        convertPriceToBaseUnits({
          priceAmount: params.priceAmount,
          priceDecimals,
          priceUsdPerWhole: priceUsd,
          optionUsdPerWhole: optionUsd,
          optionDecimals: option.tokenDecimals,
          // A12: a conversion past the chain bound is unpayable —
          // it reads unavailable, never an exact QR.
          maxBaseUnits: maxPaymentBaseUnits(option.chain, option.tokenContract),
        }),
      );
    }
    return map;
  }, [options, priceBaseUnits, priceDecimals, priceUsd, pricesState, tokenPricesState]);

  const rawSelectedAmountBaseUnits =
    selectedKey === null ? null : (amounts.get(selectedKey) ?? null);
  // Watched incoming for the current selection (declared here: the
  // A9 amount freeze below reads it). handleSelect clears it, and
  // the A3 generation guard keeps a stale check from refilling it.
  const [incoming, setIncoming] = useState<PaymentIncomingTx[]>([]);
  // P0: once a payment is detected the converted amount locks. The
  // live-rate conversion kept recomputing the expected total after a
  // partial payment, so Remaining and the QR amount drifted under
  // the payer. (Locking at pick time remains an owner decision.)
  const [lockedAmount, setLockedAmount] = useState<{
    key: string;
    baseUnits: string;
  } | null>(null);
  // A9: remember the last converted amount shown for the selection.
  // If the price then goes stale after a payment was made but
  // before it is detected, the raw amount turns null and the page
  // used to read Waiting with received 0, unlock the chooser and
  // pair the pricing-token total with this token's network/address
  // on the invoice. Once incoming is observed for the selection,
  // the remembered amount stands until the detection lock takes it.
  const [lastKnownAmount, setLastKnownAmount] = useState<{
    key: string;
    baseUnits: string;
  } | null>(null);
  useEffect(() => {
    if (
      selectedKey !== null &&
      rawSelectedAmountBaseUnits !== null &&
      (lastKnownAmount?.key !== selectedKey ||
        lastKnownAmount.baseUnits !== rawSelectedAmountBaseUnits)
    ) {
      setLastKnownAmount({
        key: selectedKey,
        baseUnits: rawSelectedAmountBaseUnits,
      });
    }
  }, [selectedKey, rawSelectedAmountBaseUnits, lastKnownAmount]);
  // A9: a non-failed incoming transfer observed for this selection
  // means money may already have moved — the chooser locks and the
  // amount freezes even while the price feed is stale.
  const observedIncoming = incoming.some(
    (tx) =>
      tx.status !== 'failed' &&
      /^\d+$/.test(tx.amountBaseUnits) &&
      tx.amountBaseUnits !== '0',
  );
  const selectedAmountBaseUnits =
    lockedAmount !== null && lockedAmount.key === selectedKey
      ? lockedAmount.baseUnits
      : rawSelectedAmountBaseUnits !== null
        ? rawSelectedAmountBaseUnits
        : observedIncoming &&
            lastKnownAmount !== null &&
            lastKnownAmount.key === selectedKey
          ? lastKnownAmount.baseUnits
          : null;
  const selectedHumanAmount =
    selected !== null && selectedAmountBaseUnits !== null
      ? formatNativeAmount(selectedAmountBaseUnits, selected.tokenDecimals)
      : null;
  // Display form of the selected amount: the pricing option is exact
  // and shown in full; a converted option is trimmed to 6 decimals
  // with ≈ when the trim shortens it (S6-08 preview: 18 decimals in
  // the row). The URI, the watcher and the rate line keep using
  // selectedHumanAmount (exact) — this is display only.
  const selectedDisplayAmount =
    selected !== null &&
    selectedHumanAmount !== null &&
    selectedAmountBaseUnits !== null
      ? selected.isPricingOption
        ? selectedHumanAmount
        : formatHumanAmountNumber(selectedAmountBaseUnits, selected.tokenDecimals)
      : null;
  // --- Status watcher (legacy logic, parameterised by the selection) ---
  // B-01: checking from the first paint; the QR is withheld until
  // the first check for the selection settles.
  const [checking, setChecking] = useState(true);
  const [firstCheckSettled, setFirstCheckSettled] = useState(false);
  const [watchError, setWatchError] = useState<string | null>(null);
  const [lastCheckedMs, setLastCheckedMs] = useState<number | null>(null);
  const [autoPolling, setAutoPolling] = useState(true);
  const [enriched, setEnriched] = useState<EnrichedTx | null>(null);
  const [nowMs, setNowMs] = useState(() => Date.now());
  // Deep Audit 2 (D-F17): the pay-to address wrapped mid-string and
  // left a 2-char orphan line — short form until tapped, full on tap
  // (the Add Token preview's pattern), Copy still copies the full
  // address. The full value stays in the DOM for screen readers.
  const [qrEnlarged, setQrEnlarged] = useState(false);
  const checkingRef = useRef(false);
  // A2: mirror of the last known incoming (see single page).
  const incomingRef = useRef<PaymentIncomingTx[]>([]);
  incomingRef.current = incoming;
  // A3: bumped on every token switch. A check that completes for an
  // older generation discards everything it found — its deep-found
  // rows used to be re-stamped as the new token on the next poll.
  const selectionGenRef = useRef(0);
  const budgetStartRef = useRef(Date.now());
  // B-02/B-03: see single page — status mirror for the poll
  // budget, summary heading for focus rescue on transitions.
  const statusKindRef = useRef<string>('pending');
  const balanceDetectedRef = useRef(false);
  const statusHeadingRef = useRef<HTMLHeadingElement | null>(null);
  const prevStatusKindRef = useRef<string | null>(null);
  const hadFocusRef = useRef(false);
  useEffect(() => {
    const onFocusIn = () => { hadFocusRef.current = true; };
    document.addEventListener('focusin', onFocusIn);
    return () => document.removeEventListener('focusin', onFocusIn);
  }, []);
  // B2: the deep scan runs once per selection — deepDoneRef marks it
  // done for this run, deepFoundRef holds the incoming transfers it
  // found so later shallow polls merge them in instead of re-scanning.
  const deepDoneRef = useRef(false);
  const deepFoundRef = useRef<AdapterTx[]>([]);
  // A25: bounded deep-scan retry (see single page).
  const deepAttemptsRef = useRef(0);
  const deepRetryAtRef = useRef(0);
  const lastReturnCheckRef = useRef(0);
  // B-16: manual-check result mirrors (see single page).
  const lastCheckedRef = useRef<number | null>(null);
  const watchErrorRef = useRef<string | null>(null);
  const [manualCheckNote, setManualCheckNote] = useState<string | null>(null);
  // Round11 P0-1: the manual-check note must not stand as
  // "Checked just now" minutes later. It expires after ~10s
  // and the row reverts to the ageing last-checked text.
  useEffect(() => {
    if (manualCheckNote === null) return undefined;
    const id = setTimeout(() => setManualCheckNote(null), 10_000);
    return () => clearTimeout(id);
  }, [manualCheckNote]);
  lastCheckedRef.current = lastCheckedMs;
  watchErrorRef.current = watchError;
  // B-18: groups the payer has toggled by hand — their choice
  // wins over the default-open rules from then on.
  const [touchedChains, setTouchedChains] = useState<ReadonlySet<string>>(new Set());
  // A5: balance-watch peak latch (SPL/Jetton/TRC-20). The watch
  // reads the current balance, so when the merchant collects a
  // paid invoice the balance drops to 0 and the page demoted
  // Paid -> Waiting with the full-amount QR back. Latch the peak
  // observed balance per address like A2 latches known incoming:
  // received never demotes in this session, and a swept partial
  // keeps its received floor. (A reload after collection still
  // reads the bare balance — no history exists to prove it.)
  const balancePeakRef = useRef(new Map<string, string>());
  // D4: whether polling was stopped by a terminal state (as opposed
  // to the 60 s budget). A demotion out of terminal re-arms it.
  const terminalStopRef = useRef(false);
  const [verdicts, setVerdicts] = useState<Map<string, PaymentPolicyVerdict>>(
    new Map(),
  );
  const verdictsRef = useRef(new Map<string, PaymentPolicyVerdict>());

  const checkNowRef = useRef<(forceVerdicts?: boolean) => Promise<void>>(
    async () => undefined,
  );
  const checkNow = useCallback(
    async (forceVerdicts = false) => {
      if (selected === null || checkingRef.current) return;
      checkingRef.current = true;
      setChecking(true);
      setWatchError(null);
      // A3: this check belongs to the selection generation at its
      // start; a token switch mid-flight makes it stale.
      const generation = selectionGenRef.current;
      const isStale = () => generation !== selectionGenRef.current;
      try {
        // Sandbox fixture: one incoming transfer for the selected
        // option, already "confirmed" by the fixture when
        // sandbox=confirmed. No network calls at all.
        if (import.meta.env.DEV && sandbox !== null) {
          if (selectedAmountBaseUnits === null) {
            setWatchError('The price for this token could not be shown.');
          } else {
            const expected = BigInt(selectedAmountBaseUnits);
            setIncoming(sandbox === 'waiting' ? [] : [
              {
                hash: '0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90',
                chain: selected.chain,
                tokenContract: selected.tokenContract ?? null,
                amountBaseUnits:
                  sandbox === 'partial'
                    ? ((expected * 6656n) / 10000n).toString()
                    : sandbox === 'overpaid'
                      ? ((expected * 110n) / 100n).toString()
                      : selectedAmountBaseUnits,
                status:
                  sandbox === 'confirmed' || sandbox === 'partial' || sandbox === 'overpaid'
                    ? 'confirmed'
                    : sandbox === 'failed'
                      ? 'failed'
                      : 'pending',
                confirmations: null,
                blockHeight: null,
                feeBaseUnits: null,
                // Round13 P0 fixture: see single page.
                explorerUrl:
                  chainConfig(selected.chain).historyExplorerBase != null
                    ? `${chainConfig(selected.chain).historyExplorerBase?.replace(/\/$/, '')}/tx/0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90`
                    : null,
                timestamp: Date.now(),
              },
            ]);
            // P3: explicit DEV verdict, as on the single page —
            // no sandbox bypass inside derivePaymentStatus.
            if (sandbox !== 'waiting') {
              const verdict: PaymentPolicyVerdict =
                sandbox === 'confirmed' || sandbox === 'partial' || sandbox === 'overpaid'
                  ? { state: 'confirmed', settlementEligible: true, confirmations: null, reason: 'sandbox fixture (dev only)' }
                  : { state: 'seen', settlementEligible: false, confirmations: null, reason: 'sandbox fixture (dev only)' };
              verdictsRef.current.set(
                paymentTxHashKey('0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90'),
                verdict,
              );
              setVerdicts(new Map(verdictsRef.current));
            }
            setLastCheckedMs(Date.now());
          }
          return;
        }
        if (devnet) {
          await ensureDevnetAdapters();
        } else {
          await ensureAdapters();
        }
        if (isStale()) return;
        let nextIncoming: PaymentIncomingTx[] = [];
        // D2: stamped only when a history/balance read below returns
        // ok — a failed check leaves "Not checked yet" in place.
        let succeeded = false;
        // B2: the deep scan runs once per selection, before the
        // shallow poll: it walks the history pages until the incoming
        // transfers cover the expected amount, so a payment to a
        // busy/reused address is found even when it sits below the
        // 10-row window. A failed scan still marks the run done (no
        // 3 s retry hammering) and falls through to the shallow poll
        // below; a successful scan answers this check on its own.
        // When the price has not loaded yet the expected amount is
        // unknown, so the scan is skipped this check and retried on
        // a later tick. Balance-watch chains (SPL/Jetton/TRC-20)
        // have no transfer history, so they never scan.
        const useHistory =
          selected.tokenContract === undefined ||
          CHAINS[selected.chain].evmChainId !== null ||
          selected.chain === 'starknet';
        let deepRanOk = false;
        if (
          useHistory &&
          !deepDoneRef.current &&
          Date.now() >= deepRetryAtRef.current &&
          selectedAmountBaseUnits !== null &&
          selectedAmountBaseUnits !== '0'
        ) {
          const deep =
            selected.tokenContract !== undefined
              ? await getPaymentTokenHistory(
                  selected.chain,
                  selected.tokenContract,
                  selected.address,
                  selectedAmountBaseUnits,
                  { devnet },
                )
              : await getPaymentHistory(selected.chain, selected.address, selectedAmountBaseUnits, {
                  devnet,
                });
          if (isStale()) return;
          if (deep.status === 'ok') {
            deepDoneRef.current = true;
            deepFoundRef.current = deep.data;
            succeeded = true;
            deepRanOk = true;
            nextIncoming = withTransferIds(deep.data
              .filter((tx) => tx.direction === 'in')
              .map((tx) => adapterTxToIncoming(tx, selected.chain, selected.tokenContract)));
          } else {
            // A25: bounded retry with backoff (see single page).
            deepAttemptsRef.current += 1;
            if (deepAttemptsRef.current >= 4) {
              deepDoneRef.current = true;
            } else {
              deepRetryAtRef.current =
                Date.now() + deepAttemptsRef.current * 15_000;
            }
          }
        }
        if (!deepRanOk) {
          if (selected.tokenContract !== undefined) {
            // Starknet token history rides the same path: its adapter
            // implements getTokenHistory over starknet_getEvents (the
            // EVM branch is the token-history branch, not an EVM-only
            // one — paymentTokenWatch('starknet') is 'history').
            if (CHAINS[selected.chain].evmChainId !== null || selected.chain === 'starknet') {
              const result = await getRecentTokenActivity(
                selected.chain,
                selected.tokenContract,
                selected.address,
                10,
                { devnet },
              );
              if (isStale()) return;
              if (result.status !== 'ok') {
                setWatchError(result.reason);
              } else {
                succeeded = true;
                nextIncoming = withTransferIds(result.data
                  .filter((tx) => tx.direction === 'in')
                  .map((tx) => adapterTxToIncoming(tx, selected.chain, selected.tokenContract)));
              }
            } else {
              // SPL / Jetton / TRC-20: no token-transfer history exists,
              // so watch the token balance of the fresh address. The
              // address starts at zero, so any balance is this payment
              // detected — not confirmed; the core never completes a
              // payment on a balance-detected row (see single page).
              // (Devnet token options on these chains never resolve —
              // their balance watch reads mainnet — so this is mainnet only.)
              const result = await fetchTokenBalance({
                chain: selected.chain,
                contract: selected.tokenContract,
                ownerAddress: selected.address,
                decimals: selected.tokenDecimals,
              });
              if (isStale()) return;
              if (result.status !== 'ok') {
                setWatchError(result.reason);
              } else {
                succeeded = true;
                const peakKey = `${selected.chain}|${selected.tokenContract}|${selected.address}`;
                const seenBalance = /^\d+$/.test(result.data.valueBaseUnits)
                  ? BigInt(result.data.valueBaseUnits)
                  : 0n;
                const prevPeak = balancePeakRef.current.get(peakKey);
                const peakBalance =
                  prevPeak !== undefined && BigInt(prevPeak) > seenBalance
                    ? prevPeak
                    : seenBalance.toString();
                balancePeakRef.current.set(peakKey, peakBalance);
                if (peakBalance !== '0') {
                  nextIncoming = [
                    {
                      hash: '',
                      chain: selected.chain,
                      tokenContract: selected.tokenContract,
                      recipient: selected.address,
                      amountBaseUnits: peakBalance,
                      status: 'pending',
                      detection: 'balance',
                      confirmations: null,
                      blockHeight: null,
                      feeBaseUnits: null,
                      explorerUrl: null,
                      timestamp: null,
                    },
                  ];
                }
              }
            }
          } else {
            const result = await getRecentActivity(selected.chain, selected.address, 10, {
              devnet,
            });
            if (isStale()) return;
            if (result.status !== 'ok') {
              setWatchError(result.reason);
            } else {
              succeeded = true;
              nextIncoming = withTransferIds(result.data
                .filter((tx) => tx.direction === 'in')
                .map((tx) => adapterTxToIncoming(tx, selected.chain, selected.tokenContract)));
            }
          }
          // Merge the deep scan's finds into the shallow poll (union
          // by merge key; the shallow row wins on conflict — it is the
          // newest read). A failed shallow check keeps the deep-found
          // transfers visible instead of blanking the payment.
          // R5: the key is the hash for hashed rows, amount+timestamp
          // for hash-less Aptos rows — keying on hash alone collapsed
          // multiple Aptos transfers into one.
          if (deepFoundRef.current.length > 0) {
            // A7: multiset merge — identical hash-less rows and
            // same-hash logs keep their multiplicity.
            nextIncoming = mergeIncomingTxs(
              nextIncoming,
              withTransferIds(
                deepFoundRef.current
                  .filter((tx) => tx.direction === 'in')
                  .map((tx) =>
                    adapterTxToIncoming(tx, selected.chain, selected.tokenContract),
                  ),
              ),
            );
          }
        }
        // A2: only a successful read replaces the known incoming;
        // a transient failure keeps the last known payment and
        // names the staleness instead of reverting to Waiting with
        // the full-amount QR back (see single page).
        if (succeeded) {
          setIncoming(nextIncoming);
          // Iter17: a late success clears the deadline error.
          setWatchError(null);
          // S6-04: "Last checked" moves ONLY on a successful check.
          setLastCheckedMs(Date.now());
        } else {
          nextIncoming = incomingRef.current;
        }
        // C-M07: when the amount has been reached, a success state is
        // at stake — fetch the policy verdict for every counted
        // transfer that needs one, so the pinned policy (BTC 6 /
        // ETH finalised + 12) rules instead of the adapter's
        // any-depth `confirmed`.
        const preliminary = derivePaymentStatus(
          {
            id: params.id,
            chain: selected.chain,
            address: selected.address,
            amount: selectedHumanAmount ?? params.priceAmount,
            tokenContract: selected.tokenContract,
            tokenDecimals: selected.tokenDecimals,
            tokenSymbol: selected.tokenSymbol,
            label: params.label,
            expiresAtMs: params.expiresAtMs,
            createdAtMs: params.createdAtMs,
            toleranceBps: params.toleranceBps,
          },
          nextIncoming,
          Date.now(),
          new Map(),
          consumedPaymentHashesFor(
            paymentInvoiceKey({ id: params.id, chain: selected.chain, address: selected.address }),
          ),
        );
        // A6: verdicts for counted partials/settling too, not only
        // at the full threshold (see single page).
        if (
          preliminary.countedTxs.length > 0 &&
          preliminary.status !== 'pending'
        ) {
          const paymentSet =
            preliminary.completingTx !== null
              ? paymentSetTxs(preliminary.countedTxs, preliminary.completingTx)
              : preliminary.countedTxs;
          const missing = paymentSet.filter((tx) => {
            if (tx.hash === '' || !supportsPaymentChainView(selected.chain)) {
              return false;
            }
            if (forceVerdicts) return true;
            const cached = verdictsRef.current.get(paymentTxHashKey(tx.hash));
            return cached === undefined || cached.state !== 'confirmed';
          });
          if (missing.length > 0) {
            const fetched = await Promise.all(
              missing.map(async (tx) => {
                const view = await fetchPaymentChainView(selected.chain, tx.hash);
                return [
                paymentTxHashKey(tx.hash),
                assessPaymentTx(selected.chain, tx, view),
              ] as const;
              }),
            );
            if (isStale()) return;
            let changed = false;
            for (const [hash, verdict] of fetched) {
              if (verdictsRef.current.get(hash)?.state !== verdict.state) {
                verdictsRef.current.set(hash, verdict);
                changed = true;
              }
            }
            if (changed) setVerdicts(new Map(verdictsRef.current));
          }
        }
      } catch (cause) {
        if (!isStale()) {
          setWatchError(cause instanceof Error ? cause.message : 'Could not check the payment.');
        }
      } finally {
        checkingRef.current = false;
        if (isStale()) {
          // A3: the selection changed under this check and its
          // results were discarded; check the new selection now
          // instead of waiting for the next poll tick.
          void checkNowRef.current();
        } else {
          setChecking(false);
          setFirstCheckSettled(true);
        }
      }
    },
    [
      selected,
      selectedAmountBaseUnits,
      selectedHumanAmount,
      sandbox,
      devnet,
      params.id,
      params.label,
      params.priceAmount,
      params.expiresAtMs,
      params.createdAtMs,
    ],
  );

  checkNowRef.current = checkNow;

  // Auto-poll: every 3 s (10 s on Starknet) for a 60 s budget, then pause for "Check again".
  // The budget restarts when the selection changes.
  useEffect(() => {
    if (!autoPolling || selected === null) return undefined;
    budgetStartRef.current = Date.now();
    void checkNowRef.current();
    const id = setInterval(() => {
      if (document.hidden) return;
      const budget =
        statusKindRef.current === 'settling' ||
        statusKindRef.current === 'partial'
          ? PAYMENT_POLL_EXTENDED_BUDGET_MS
          : PAYMENT_POLL_BUDGET_MS;
      if (checkingRef.current) return;
      if (Date.now() - budgetStartRef.current >= budget) {
        // One final check before pausing: the budget is wall-clock,
        // so it often expires while the payer is in their wallet
        // app — returning must refresh once, not just pause.
        void checkNowRef.current();
        setAutoPolling(false);
        return;
      }
      void checkNowRef.current();
    }, paymentPollIntervalMs(selected.chain));
    return () => clearInterval(id);
  }, [autoPolling, selectedKey]);

  // Iter17: first-check deadline — a hung RPC must not hold the
  // QR (and the whole page) hostage. Settling here is the failed-
  // check shape: QR plus the couldn't-check / last-known wording;
  // the in-flight check still updates state when it lands.
  useEffect(() => {
    if (firstCheckSettled) return undefined;
    const id = setTimeout(() => {
      setWatchError('The first check is taking too long.');
      setFirstCheckSettled(true);
    }, PAYMENT_FIRST_CHECK_DEADLINE_MS);
    return () => clearTimeout(id);
  }, [firstCheckSettled, selectedKey]);

  // The selected option's status, derived from the watched incoming
  // transfers against the locked amount.
  const status: PaymentStatusResult = useMemo(() => {
    if (selected === null || selectedAmountBaseUnits === null) {
      return {
        // An expired link reads expired before a token is picked
        // too — never Waiting on a link that can no longer be paid.
        status:
          params.expiresAtMs !== null && params.expiresAtMs <= nowMs
            ? 'expired'
            : 'pending',
        receivedBaseUnits: '0',
        expectedBaseUnits: '0',
        remainingBaseUnits: '0',
        completingTx: null,
        countedTxs: [],
        paidLate: false,
        paidLateObserved: false,
        receivedLate: false,
        withinTolerance: false,
        earlierTxs: [],
        failedTxs: [],
        // P3: full age check, same as derivePaymentStatus — a
        // null-only test read an invalid createdAtMs (fraction,
        // sub-second, far-future) as known age before a token
        // was picked, while the selected-option status failed
        // closed as unknown age.
        unknownAge: !isKnownCreatedAtMs(params.createdAtMs),
        autoRedirectAllowed: false,
        balanceDetected: false,
      } satisfies PaymentStatusResult;
    }
    return derivePaymentStatus(
      {
        id: params.id,
        chain: selected.chain,
        address: selected.address,
        amount: selectedHumanAmount ?? params.priceAmount,
        tokenContract: selected.tokenContract,
        tokenDecimals: selected.tokenDecimals,
        tokenSymbol: selected.tokenSymbol,
        label: params.label,
        expiresAtMs: params.expiresAtMs,
        createdAtMs: params.createdAtMs,
        toleranceBps: params.toleranceBps,
      },
      incoming,
      nowMs,
      verdicts,
      consumedPaymentHashesFor(
        paymentInvoiceKey({ id: params.id, chain: selected.chain, address: selected.address }),
      ),
    );
  }, [
    selected,
    selectedAmountBaseUnits,
    selectedHumanAmount,
    incoming,
    nowMs,
    verdicts,
    params.id,
    params.label,
    params.priceAmount,
    params.expiresAtMs,
    params.createdAtMs,
    params.toleranceBps,
  ]);

  statusKindRef.current = status.status;
  balanceDetectedRef.current = status.balanceDetected;
  // A001: record the completing hash against this invoice (see
  // single page) so it cannot complete a second invoice here.
  useEffect(() => {
    if (
      selected !== null &&
      (status.status === 'completed' || status.status === 'overpaid') &&
      status.completingTx !== null &&
      status.completingTx.hash !== ''
    ) {
      markPaymentHashConsumed(
        status.completingTx.hash,
        paymentInvoiceKey({ id: params.id, chain: selected.chain, address: selected.address }),
      );
    }
  }, [status.status, status.completingTx, selected, params.id]);
  // Prof iter5: see single page — latch what this session saw
  // before expiry so the clock crossing cannot re-label it
  // "first seen after expiry". Keyed by the selected option:
  // received amounts are not comparable across tokens.
  const seenBeforeExpiryRef = useRef({ key: '', received: '0', completed: false });
  const seenKey =
    selected === null
      ? ''
      : `${selected.chain}|${selected.tokenContract ?? ''}|${selected.address}`;
  if (seenBeforeExpiryRef.current.key !== seenKey) {
    seenBeforeExpiryRef.current = { key: seenKey, received: '0', completed: false };
  }
  if (params.expiresAtMs !== null && nowMs < params.expiresAtMs) {
    if (BigInt(status.receivedBaseUnits) > BigInt(seenBeforeExpiryRef.current.received)) {
      seenBeforeExpiryRef.current.received = status.receivedBaseUnits;
    }
    if (status.status === 'completed' || status.status === 'overpaid') {
      seenBeforeExpiryRef.current.completed = true;
    }
  }
  const paidLateObserved =
    status.paidLateObserved && !seenBeforeExpiryRef.current.completed;
  const paidLate = status.paidLate && !seenBeforeExpiryRef.current.completed;
  const receivedLate =
    status.receivedLate &&
    BigInt(status.receivedBaseUnits) > BigInt(seenBeforeExpiryRef.current.received);
  // B-26: title carries status + merchant/item (no amount or
  // address) so payment tabs/history are distinguishable.
  useEffect(() => {
    const who = params.merchantName ?? params.label;
    document.title =
      `${paymentStatusLabel(status.status, paidLate, paidLateObserved, status.balanceDetected)} — Pay ${who.slice(0, 60)} — Bawa Web Wallet`;
  }, [status.status, paidLate, paidLateObserved, params.merchantName, params.label]);
  // B-03: focus rescue on transitions (see single page). The
  // locked chooser disabling the focused radio lands here too.
  useEffect(() => {
    const prev = prevStatusKindRef.current;
    prevStatusKindRef.current = status.status;
    if (prev === null || prev === status.status) return;
    // Only rescue a payer who had focus somewhere — the initial
    // pending -> partial detection on load must not grab focus
    // (visible heading outline, SR jump) from nobody.
    if (
      hadFocusRef.current &&
      (document.activeElement === null ||
        document.activeElement === document.body)
    ) {
      statusHeadingRef.current?.focus({ preventScroll: true });
    }
  }, [status.status]);
  const partialUnconfirmed =
    status.status === 'partial' &&
    status.countedTxs.some((tx) => {
      const verdict =
        tx.hash === '' ? undefined : verdicts.get(paymentTxHashKey(tx.hash));
      return verdict !== undefined && verdict.state !== 'unavailable'
        ? !verdict.settlementEligible
        : tx.status !== 'confirmed';
    });

  useEffect(() => {
    if (
      selectedKey !== null &&
      selectedAmountBaseUnits !== null &&
      status.receivedBaseUnits !== '0' &&
      lockedAmount?.key !== selectedKey
    ) {
      setLockedAmount({ key: selectedKey, baseUnits: selectedAmountBaseUnits });
    }
    // A34: the transfer reverted/dropped and received returned
    // to zero — release the lock so the amount reconverts live
    // instead of asking a stale frozen figure indefinitely.
    if (
      lockedAmount !== null &&
      lockedAmount.key === selectedKey &&
      status.receivedBaseUnits === '0' &&
      status.status === 'pending'
    ) {
      setLockedAmount(null);
    }
  }, [selectedKey, selectedAmountBaseUnits, status.receivedBaseUnits, status.status, lockedAmount]);

  // Terminal states stop auto-polling; the payer can still check again.
  // D4: a demotion out of terminal (a verdict demotion, or a late
  // partial payment after expiry) re-arms polling — the old effect
  // only ever stopped it, so polling died on the first detecting
  // check and never resumed. The 60 s budget path sets autoPolling
  // false without touching terminalStopRef, so "paused after 60 s"
  // stays paused until a manual "Check again".
  // Iter14: enlarged QR never reopens unasked (see single page).
  useEffect(() => {
    if (status.status !== 'pending' && status.status !== 'partial') {
      setQrEnlarged(false);
    }
  }, [status.status]);

  const isTerminal =
    status.status === 'completed' || status.status === 'expired' || status.status === 'overpaid';
  useEffect(() => {
    // P2 (iter3): before a token is selected the status is a
    // fallback (expired on an expired link) — stopping polling
    // then meant a reopened expired multi link never ran its
    // first check, so a late payment stayed invisible until
    // "Check again". Only a real selected-option status stops it.
    if (isTerminal && selected !== null) {
      terminalStopRef.current = true;
      setAutoPolling(false);
    } else if (!isTerminal && terminalStopRef.current) {
      terminalStopRef.current = false;
      setAutoPolling(true);
    }
  }, [isTerminal, selected]);

  // Batch 4: the QR amount is the amount still owed — after a
  // partial payment the code asks for the remainder only, never the
  // full price again (a stale full-amount QR is a wrong-amount
  // generator). Open-in-wallet uses the same URI when the chain has
  // a payment-request standard; TRON/Starknet fall back to Bawa's
  // own Send screen, which is not offered as a wallet deep link.
  const owedHumanAmount =
    selected !== null && status.status === 'partial'
      ? formatNativeAmount(status.remainingBaseUnits, selected.tokenDecimals)
      : selectedHumanAmount;
  // A1: QR/Open/Copy carry the ungrouped machine form (see single).
  const owedMachineAmount =
    selected !== null &&
    (status.status === 'partial' || selectedAmountBaseUnits !== null)
      ? formatMachineAmount(
          status.status === 'partial'
            ? status.remainingBaseUnits
            : (selectedAmountBaseUnits as string),
          selected.tokenDecimals,
        )
      : null;
  const paymentUri = useMemo(() => {
    if (selected === null || owedMachineAmount === null) return null;
    const built = buildPaymentUri({
      chain: selected.chain,
      address: selected.address,
      amount: owedMachineAmount,
      tokenContract: selected.tokenContract,
      tokenDecimals: selected.tokenDecimals,
      label: params.label,
      reference: params.reference,
      devnet,
    });
    // A23: on devnet, only a URI that itself names the test
    // network may be shown as a QR/Open action — Sepolia's
    // chain id (eth) and a testnet BTC address form do; every
    // other devnet URI (sol/ton/ltc/doge) and the Bawa Send
    // fallback would open as a MAINNET payment to the devnet
    // address. Those show copy-only below, never a code.
    if (devnet && selected.chain !== 'eth' && selected.chain !== 'btc') {
      return null;
    }
    if (built.ok) return { uri: built.uri, walletDeepLink: true };
    if (devnet) return null;
    return {
      uri: buildBawaSendLink(window.location.origin, {
        chain: selected.chain,
        to: selected.address,
        amount: owedMachineAmount,
        token: selected.tokenContract,
      }),
      walletDeepLink: false,
    };
  }, [selected, owedMachineAmount, params.label, devnet]);

  // B2: a new selection starts a fresh deep scan.
  useEffect(() => {
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    deepAttemptsRef.current = 0;
    deepRetryAtRef.current = 0;
    terminalStopRef.current = false;
  }, [selectedKey]);

  // Enrich the completing transfer with confirmations / block / fee.
  // Sandbox fixture hashes are not real transactions — never look them up.
  useEffect(() => {
    const hash = status.completingTx?.hash;
    if (
      hash === undefined ||
      hash === '' ||
      hash === '0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90' ||
      enriched?.hash === hash ||
      selected === null
    ) {
      return;
    }
    let cancelled = false;
    void (async () => {
      try {
        const result = await lookupTransaction(selected.chain, hash, { devnet });
        if (cancelled || result.status !== 'ok') return;
        setEnriched({
          hash,
          confirmations: result.data.confirmations,
          blockHeight: result.data.blockHeight,
          feeBaseUnits: result.data.feeBaseUnits,
          explorerUrl: result.data.explorerUrl,
        });
      } catch {
        // Enrichment is display-only: the status stands without it.
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [status.completingTx?.hash, enriched?.hash, selected, devnet]);

  // Expiry countdown, ticking once a second.
  useEffect(() => {
    const id = setInterval(() => {
      // Batch 10 perf: the countdown derives from Date.now, so
      // skipping hidden ticks loses nothing.
      if (!document.hidden) setNowMs(Date.now());
    }, 1000);
    // Iter78: expiry is wall-clock. On return from a hidden
    // tab or sleep, refresh at once so a link that expired
    // while away reads expired immediately, not whenever
    // the throttled interval next fires.
    const onReturn = () => {
      if (document.hidden) return;
      setNowMs(Date.now());
      // A25: check at once on return from a wallet app.
      const kind = statusKindRef.current;
      if (
        (kind === 'pending' || kind === 'partial' || kind === 'settling') &&
        Date.now() - lastReturnCheckRef.current >= 5_000
      ) {
        lastReturnCheckRef.current = Date.now();
        deepRetryAtRef.current = 0;
        void checkNowRef.current();
      }
    };
    document.addEventListener('visibilitychange', onReturn);
    window.addEventListener('focus', onReturn);
    window.addEventListener('pageshow', onReturn);
    return () => {
      clearInterval(id);
      document.removeEventListener('visibilitychange', onReturn);
      window.removeEventListener('focus', onReturn);
      window.removeEventListener('pageshow', onReturn);
    };
  }, []);

  function handleCheckAgain() {
    if (checking) return;
    budgetStartRef.current = Date.now();
    setAutoPolling(true);
    // B2: a manual check re-runs the deep scan, so a payment that
    // landed after the first scan is found on the wider window too.
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    deepAttemptsRef.current = 0;
    deepRetryAtRef.current = 0;
    // C-M07: a manual check re-fetches every verdict, including
    // cached `confirmed` ones, so a reorg after settlement is not
    // hidden by the cache.
    // B-16: report the manual check's result (see single page).
    setManualCheckNote(null);
    const beforeChecked = lastCheckedRef.current;
    void checkNowRef.current(true).then(() => {
      if (watchErrorRef.current !== null && lastCheckedRef.current === beforeChecked) {
        setManualCheckNote('Checked just now — the check could not complete.');
        return;
      }
      const kind = statusKindRef.current;
      setManualCheckNote(
        kind === 'pending'
          ? 'Checked just now — still waiting.'
          : kind === 'partial'
            ? 'Checked just now — part payment received.'
            : kind === 'settling'
              ? balanceDetectedRef.current
                ? 'Checked just now — payment detected from the balance; the merchant must verify it on-chain.'
                : 'Checked just now — payment detected, confirming.'
              : 'Checked just now.',
      );
    });
  }

  function handleSelect(option: PaymentPageMultiResolvedOption): void {
    // A new option starts a fresh watch: the old incoming transfers,
    // verdicts and check time belong to the previous token. QR and
    // amount refresh together from the new selection. A3: the
    // generation bump makes any in-flight check for the old token
    // discard its results; B-01: the QR waits for the new
    // selection's first check.
    selectionGenRef.current += 1;
    setQrEnlarged(false);
    setFirstCheckSettled(false);
    setChecking(true);
    setLastKnownAmount(null);
    setLockedAmount(null);
    setSelected(option);
    setChooserOpen(false);
    setIncoming([]);
    setVerdicts(new Map());
    verdictsRef.current = new Map();
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    deepAttemptsRef.current = 0;
    deepRetryAtRef.current = 0;
    setManualCheckNote(null);
    setEnriched(null);
    setWatchError(null);
    setLastCheckedMs(null);
    setAutoPolling(true);
    budgetStartRef.current = Date.now();
  }

  const expiresInMs =
    params.expiresAtMs === null ? null : params.expiresAtMs - nowMs;
  const selectedConfig = selected === null ? null : chainConfig(selected.chain);
  // R6 (Lane B): the balance watch covers sol/ton/trx token payments
  // only. Starknet tokens use token history (paymentTokenWatch is
  // 'history'), so a completed Starknet token payment HAS a hash and
  // must not show the "details aren't shown" note alongside it.
  const isTokenBalanceWatch =
    selected !== null &&
    selected.tokenContract !== undefined &&
    paymentTokenWatch(selected.chain, devnet) === 'balance';
  const completingTx = status.completingTx;
  // R20: on Fuse/ETC there is no finalised source, so the verdict
  // reason naming the confirmations-only rule is shown on the page
  // — the weaker rule is never silent.
  const completingVerdict =
    completingTx !== null
      ? verdicts.get(paymentTxHashKey(completingTx.hash))
      : undefined;
  const confirmationsOnlyReason =
    completingVerdict?.finalitySource === 'confirmations-only'
      ? completingVerdict.reason
      : null;
  // A21: provider explorer URLs are https-only before href/copy.
  const explorerUrl = safeExplorerUrl(enriched?.explorerUrl ?? completingTx?.explorerUrl);
  const addressExplorerUrl =
    isTokenBalanceWatch && selected !== null
      ? explorerAddressUrl(selected.chain, selected.address)
      : null;

  // --- Invalid / unpayable states (the link parsed, but nothing on it can be paid) ---
  if (options.length === 0 || pricingOption === null || priceBaseUnits === null) {
    return (
      <div className="pay-page min-h-dvh text-ink">
        <main className="pay-wrap mx-auto flex min-h-dvh w-full max-w-[460px] flex-col px-3 pb-3.5 pt-2.5">
          <section aria-label="Payment" className="pay-main-card my-auto w-full space-y-3 px-5 pb-4 pt-4">
          <PaymentBrandRow />
          <span aria-hidden="true" className="pay-invalid-disc flex size-[38px] items-center justify-center rounded-full bg-ink/[0.05] text-lg font-bold text-ink">{'\u2715'}</span>
          <h1 className="text-2xl font-semibold text-ink">
            This page can&apos;t be paid
          </h1>
          {/* Iter45: balanced wrap, same orphan family as the single
              invalid card. Wording unchanged. */}
          <p className="text-base leading-6 text-ink [text-wrap:balance]">
            {options.length === 0
              ? 'No tokens on this link can be checked right now. This can be temporary — try again, or ask the merchant for a new link.'
              : 'The price for this link can’t be shown right now. This can be temporary — try again, or ask the merchant for a new link.'}
          </p>
          <p className="text-base leading-6 text-ink">
            Nothing was paid from this page. Don&apos;t send funds
            using this link.
          </p>
          {params.merchantName !== undefined && (
            <p className="text-base leading-6 text-ink">
              Merchant named in the link: <bdi className="font-semibold">{params.merchantName}</bdi>
            </p>
          )}
          {params.reference !== undefined && (
            <p className="text-base leading-6 text-ink">
              Quote this reference:{' '}
              <bdi className="break-all font-mono font-semibold">{params.reference}</bdi>
            </p>
          )}
          <SupportLine supportContact={params.supportContact} />
          <p>
            <Button type="button" variant="secondary" onClick={() => window.location.reload()}>
              Try again
            </Button>
          </p>
          </section>
        </main>
      </div>
    );
  }

  const groupedChains = [...new Set(options.map((option) => option.chain))];
  const filter = normalizeSearchText(tokenFilter);
  // Round 106: a search with no match left a blank chooser —
  // the payer could not tell whether tokens were loading or
  // the search was wrong. Name the empty state.
  const filterMatchCount = options.filter(
    (option) =>
      searchTextMatches(chainConfig(option.chain).displayName, tokenFilter) ||
      searchTextMatches(option.tokenSymbol, tokenFilter),
  ).length;
  const filterMatchesAny =
    filter === '' ||
    filterMatchCount > 0 ||
    options.some(
      (option) =>
        selectedKey ===
          paymentOptionKey(option.chain, option.tokenContract),
    );
  const breakdown =
    selected !== null && selectedAmountBaseUnits !== null
      ? paymentBreakdownText({
          decimals: selected.tokenDecimals,
          symbol: selected.tokenSymbol,
          receivedBaseUnits: status.receivedBaseUnits,
          remainingBaseUnits: status.remainingBaseUnits,
          expectedBaseUnits: selectedAmountBaseUnits,
        })
      : null;
  const invoice = buildPaymentInvoice({
    id: params.id,
    label: params.label,
    reference: params.reference,
    merchantName: params.merchantName,
    // Exact due for print/copy (a converted amount in full);
    // the rounded display form is screen-only, never beside
    // "send exactly" in the print caption.
    // A9: never pair the pricing-token total with another token's
    // network and address. While the selected amount cannot be
    // shown, the invoice says so in the selected token.
    amountDueText:
      selected !== null && selectedHumanAmount !== null
        ? `${selectedHumanAmount} ${selected.tokenSymbol}`
        : selected !== null
          ? `Amount unavailable in ${selected.tokenSymbol} — price could not be shown`
          : priceExactText,
    // B-08: one precision rule — the invoice total is the exact
    // selected amount in every state, never the ≈ capped form
    // while waiting switching to exact once part-paid.
    amountDueHumanText:
      selected !== null && selectedHumanAmount !== null
        ? `${selectedHumanAmount} ${selected.tokenSymbol}`
        : selected !== null
          ? `Amount unavailable in ${selected.tokenSymbol}`
          : priceHumanText,
    // D4: never a live-rate fiat estimate in the invoice.
    fiatText: null,
    devnet,
    networkName: selectedConfig?.displayName ?? null,
    address: selected?.address ?? null,
    status: status.status,
    paidLate,
    paidLateObserved,
    balanceDetected: status.balanceDetected,
    withinTolerance: status.withinTolerance,
    toleranceShortText:
      status.withinTolerance && selected !== null
        ? `${formatNativeAmount(status.remainingBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    statusAsOfMs: lastCheckedMs,
    failedCount: status.failedTxs.length,
    amountPaidText:
      selected !== null && status.receivedBaseUnits !== '0'
        ? `${formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    // Item 24: expired part-paid keeps its Remaining line in
    // copy/print, matching the summary (see single page).
    amountRemainingText:
      selected !== null &&
      (status.status === 'partial' ||
        (status.status === 'expired' && status.receivedBaseUnits !== '0'))
        ? `${formatNativeAmount(status.remainingBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    amountPaidHumanText:
      selected !== null && status.receivedBaseUnits !== '0'
        ? `${formatHumanAmountNumber(status.receivedBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    amountRemainingHumanText:
      selected !== null &&
      (status.status === 'partial' ||
        (status.status === 'expired' && status.receivedBaseUnits !== '0'))
        ? `${formatHumanAmountNumber(status.remainingBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    // P3/A24: known-age links show their Date; unknown-age
    // legacy links show none rather than a synthetic parse time.
    createdAtMs: params.createdAtMs,
    expiresAtMs: params.expiresAtMs,
    paymentLink: typeof window === 'undefined' ? null : window.location.href,
    // B-01: no exact-pay URI in copy/print before the first check
    // for this selection settles (see single page).
    paymentUri:
      firstCheckSettled &&
      (status.status === 'pending' || status.status === 'partial')
        ? (paymentUri?.uri ?? null)
        : null,
    txHash: completingTx !== null && completingTx.hash !== '' ? completingTx.hash : null,
    explorerUrl,
    unverifiedTokenContract:
      selected !== null &&
      selected.tokenContract !== undefined &&
      selected.known === undefined
        ? selected.tokenContract
        : null,
  });

  // Round4 D2: a converted selection makes the PAYABLE amount the
  // hero (copy chip attached); the priced total demotes to one
  // quiet subline. No second hero above the QR, no rate line.
  const convertedPayable =
    selected !== null && !selected.isPricingOption && owedHumanAmount !== null;
  const heroAmountText =
    selected !== null && !selected.isPricingOption && owedHumanAmount !== null
      ? groupExactAmountText(`${owedHumanAmount} ${selected.tokenSymbol}`)
      : groupExactAmountText(priceHumanText);

  // Simplify port (2026-12-23): one card, design layout (see
  // single page). Chooser, conversion, polling and money maths
  // above are unchanged; only presentation moves.
  const payable = status.status === 'pending' || status.status === 'partial';
  const paidState = status.status === 'completed' || status.status === 'overpaid';
  const checkAgainFooter =
    payable && selected !== null && firstCheckSettled && (watchError !== null || !autoPolling);
  const chainLine = selected !== null && selectedConfig !== null ? (
    <p className="mt-[5px] flex min-h-[34px] flex-wrap items-center gap-x-1.5 text-[13.5px] font-medium text-muted-foreground">
      <span>{selectedConfig.displayName}</span>
      {status.status === 'partial' ? (
        <span>— locked<span className="sr-only">. Token locked — part payment received.</span></span>
      ) : status.status === 'pending' && !observedIncoming && !chooserOpen ? (
        <button type="button" data-sheet-return="chooser" aria-expanded={false} onClick={() => setChooserOpen(true)} className="-my-[5px] inline-flex h-11 items-center px-0.5 font-semibold text-ink underline underline-offset-[3px]">Change</button>
      ) : null}
      <span className="sr-only">. Paying with {tokenOnChainLabel(selected.tokenSymbol, selectedConfig.displayName)}</span>
    </p>
  ) : null;

  return (
    <div className={`pay-page min-h-dvh text-ink ${devnet ? 'pay-devnet' : ''} ${status.status === 'expired' ? 'pay-expired' : ''}`}>
      <main className="pay-wrap mx-auto flex min-h-dvh w-full max-w-[460px] flex-col px-3 pb-3.5 pt-2.5">
        <section aria-label="Payment" className="pay-main-card my-auto w-full px-5 pb-3 pt-4">
          <PaymentBrandRow
            status={paidState || status.status === 'expired' ? undefined : status.status}
            failedAttempt={status.failedTxs.length > 0}
            paidLate={paidLate}
            paidLateObserved={paidLateObserved}
            balanceDetected={status.balanceDetected}
          />
          <h2 id="pay-status-heading" ref={statusHeadingRef} tabIndex={-1} className="sr-only">
            {'Payment summary'}
          </h2>
          <p aria-live="polite" className="sr-only">
            {status.status === 'pending' ? 'Waiting' : status.status === 'partial' ? 'Partially paid' : status.status === 'settling' ? (status.balanceDetected ? 'Detected, verify on-chain' : 'Detected, confirming') : status.status === 'expired' ? 'Link expired' : 'Paid'}
            {status.autoRedirectAllowed && params.redirectUrl
              ? 'Returning to the merchant in 30 seconds. Choose Stay on this page to cancel.'
              : ''}
          </p>
          <p aria-live="polite" className="sr-only">{manualCheckNote ?? ''}</p>

          {payable && selected !== null && selectedConfig !== null && (
            <>
            <div className="pay-layout">
              <div className="pay-col-main">
                <div className="pay-area-meta">
                  <MerchantMetaLine merchantName={params.merchantName} label={params.label} reference={params.reference} signedKeyId={signedKeyId} />
                </div>
                <div className="pay-area-amount">
                  {status.status === 'partial' && breakdown !== null ? (
                    <>
                      <p className="text-[13px] font-semibold text-ink">Still to send</p>
                      <h1 className="mt-1 flex items-center gap-1.5 font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(breakdown.remainingText) }}>
                        <span className="min-w-0 whitespace-nowrap">{breakdown.remainingText}</span>
                        {owedMachineAmount !== null && <AmountCopyChip value={owedMachineAmount} label="Copy amount" />}
                      </h1>
                      <p className="mt-1.5 text-[13.5px] font-medium text-ink [font-variant-numeric:tabular-nums]">
                        {breakdown.paidText} of {breakdown.totalText} received
                      </p>
                      <div
                        role="progressbar"
                        aria-label="Share of the total received"
                        aria-valuemin={0}
                        aria-valuemax={100}
                        aria-valuenow={paymentProgressPercent(status.receivedBaseUnits, status.expectedBaseUnits)}
                        aria-valuetext={`${paymentProgressPercentText(status.receivedBaseUnits, status.expectedBaseUnits)}% received`}
                        className="pay-progress mt-2 h-[7px] overflow-hidden rounded-full bg-ink/10"
                      >
                        <div className="pay-progress-fill h-full rounded-full" style={{ width: `${paymentProgressPercent(status.receivedBaseUnits, status.expectedBaseUnits)}%` }} />
                      </div>
                      {partialUnconfirmed && (
                        <p className="mt-1.5 text-sm leading-5 text-ink">
                          Part payment detected — still confirming. Remaining assumes it confirms.
                        </p>
                      )}
                    </>
                  ) : (
                    <>
                      <p className="sr-only">{convertedPayable ? 'Total' : selected !== null && !selected.isPricingOption ? `Total (priced in ${priceSymbol})` : 'Total'}</p>
                      <h1 className="mt-1 flex items-center gap-1.5 font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(heroAmountText) }}>
                        <span className="min-w-0 whitespace-nowrap">{heroAmountText}</span>
                        {owedMachineAmount !== null && <AmountCopyChip value={owedMachineAmount} label="Copy amount" />}
                      </h1>
                      {convertedPayable && (
                        <p className="mt-1 text-sm text-muted-foreground [font-variant-numeric:tabular-nums]">
                          Priced total {priceHumanText}. Converted at the
                          live public price feed rate when you opened
                          this page, rounded down; the amount locks
                          once your payment is detected.
                        </p>
                      )}
                    </>
                  )}
                  {chainLine}
                </div>
                <div className="pay-area-banner space-y-2.5 empty:hidden">
                  {devnet && (
                    <p className="pay-alert-neutral rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                      <strong className="font-semibold">Devnet</strong> — test funds only. Never pay real funds.
                    </p>
                  )}
                  <PaymentFailedBanner count={status.failedTxs.length} status={status.status} />
                  {watchError !== null && firstCheckSettled && (
                    <p role="alert" className="pay-alert-neutral flex items-start gap-[9px] rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                      <span aria-hidden="true" className="mt-px grid size-[19px] shrink-0 place-items-center rounded-full bg-ink text-xs font-bold text-paper">i</span>
                      <span>
                        <span className="font-semibold">Couldn&apos;t check right now</span> —{' '}
                        {humanReasonMessage(watchError, 'history')}{' '}
                        {isPaymentWatchUnavailable(watchError)
                          ? 'Ask the merchant for a new link on another network.'
                          : 'Check your connection. Your payment may still be detected. Showing the last known status.'}
                      </span>
                    </p>
                  )}
                  {firstCheckSettled && (paymentUri === null || !paymentUri.walletDeepLink || (selectedDisplayAmount !== null && selectedDisplayAmount.startsWith('\u2248') && status.status !== 'partial')) && (
                    <p className="pay-alert-neutral rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                      {paymentUri === null
                        ? 'Copy the exact amount and address into a wallet set to the devnet test network — no payment code can name this test network, so none is shown. Network fees are paid separately.'
                        : !paymentUri.walletDeepLink
                          ? `This code opens Bawa Send with the exact ${status.status === 'partial' ? 'remaining ' : ''}amount filled in — ${selectedConfig.displayName} has no wallet payment code. To pay from your own wallet, copy the amount and address. Network fees are paid separately.`
                          : 'Exact amount shown — the token list rounds it.'}
                    </p>
                  )}
                  {status.earlierTxs.length > 0 && (
                    <p className="text-sm leading-5 text-ink">
                      {status.earlierTxs.length} earlier payment
                      {status.earlierTxs.length === 1 ? '' : 's'} to this address
                      arrived before this link was created and{' '}
                      {status.earlierTxs.length === 1 ? 'is' : 'are'} not counted
                      for this invoice.
                    </p>
                  )}
                </div>
                {firstCheckSettled && (
                  <>
                    {paymentUri !== null && owedHumanAmount !== null && (
                      <div className="pay-area-cta">
                        <Button type="button" variant="primary" size="md" asChild className="pay-cta-pill min-h-[52px] w-full whitespace-nowrap px-4 text-base font-semibold">
                          <a
                            href={paymentUri.uri}
                            aria-label={`${paymentUri.walletDeepLink ? 'Open in wallet' : 'Open Bawa Send'}, pay ${groupExactAmountText(owedHumanAmount)} ${selected.tokenSymbol}`}
                            className="flex items-center justify-center gap-[9px]"
                          >
                            <svg aria-hidden="true" width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" className="shrink-0">
                              <path d="M3 8a2 2 0 0 1 2-2h13a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z" />
                              <path d="M3 8l14-3v3" />
                              <circle cx="16.5" cy="13.5" r="1.1" fill="currentColor" />
                            </svg>
                            {paymentUri.walletDeepLink ? 'Open in wallet' : 'Open Bawa Send'}
                          </a>
                        </Button>
                      </div>
                    )}
                  </>
                )}
              </div>
              <div className="pay-col-side">
                {!firstCheckSettled ? (
                  <div className="pay-area-qr">
                    <PaymentCheckingCard />
                  </div>
                ) : (
                  <>
                    {paymentUri !== null && owedHumanAmount !== null && (
                      <section aria-label="Payment QR code" className="pay-area-qr print:hidden">
                        <h2 className="sr-only">
                          {status.failedTxs.length > 0 ? 'Try again' : status.status === 'partial' ? 'Still to send' : !paymentUri.walletDeepLink ? 'Scan to open Bawa Send' : 'Scan to pay'}
                        </h2>
                        <div className="flex justify-center px-0 py-1.5">
                          <div className="pay-qr-plate relative max-w-full rounded-[20px] border border-ink/[0.13] bg-white p-3.5">
                            {fitsQrPayload(paymentUri.uri) ? (
                              <button
                                type="button"
                                aria-label="Enlarge QR code"
                                data-sheet-return="qr"
                                onClick={() => setQrEnlarged(true)}
                                className="pay-qr-button block cursor-pointer"
                              >
                                <QRCodeSVG
                                  value={paymentUri.uri}
                                  size={204}
                                  className="h-auto w-[min(204px,62vw)]"
                                  marginSize={4}
                                  level="Q"
                                  fgColor="#111111"
                                  bgColor="#ffffff"
                                  title={
                                    paymentUri.walletDeepLink
                                      ? `Pay ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName} to ${selected.address}`
                                      : `Open Bawa Send to pay ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName}`
                                  }
                                  aria-label={
                                    paymentUri.walletDeepLink
                                      ? `QR code to pay ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName}`
                                      : `QR code to open Bawa Send with ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName} filled in`
                                  }
                                />
                              </button>
                            ) : (
                              <p className="max-w-[208px] text-center text-sm text-ink">
                                This amount is too long for a QR code — use{' '}
                                {paymentUri.walletDeepLink ? 'Open in wallet' : 'Open Bawa Send'}{' '}
                                or copy the exact amount and address.
                              </p>
                            )}
                          </div>
                        </div>
                        {qrEnlarged && fitsQrPayload(paymentUri.uri) && (
                          <QrEnlargeDialog
                            value={paymentUri.uri}
                            title={`Pay ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName}`}
                            caption={`${status.status === 'partial' ? 'Still to send ' : 'Send exactly '}${groupExactAmountText(owedHumanAmount)} ${selected.tokenSymbol} on ${selectedConfig.displayName} only`}
                            onClose={() => setQrEnlarged(false)}
                          />
                        )}
                      </section>
                    )}
                    <div className="pay-area-addr">
                      <AddressCopyPill address={selected.address} shortAddress={shortAddress(selected.address)} />
                    </div>
                    <div className="pay-area-metarow flex min-h-7 flex-wrap items-center justify-center gap-x-2">
                      <ExpiryLine compact expiresInMs={expiresInMs} expiresAtMs={params.expiresAtMs} />
                      <span className="sr-only">
                        {checking ? 'Checking…' : lastCheckedMs !== null ? formatLastChecked(lastCheckedMs, nowMs) : 'Not checked yet'}
                      </span>
                    </div>
                  </>
                )}
              </div>
            </div>
            {status.status !== 'expired' && status.status !== 'completed' && status.status !== 'overpaid' && status.status !== 'settling' && (
        <>
        {selected !== null && chooserOpen && (
          <button type="button" tabIndex={-1} aria-label="Close token list" onClick={() => setChooserOpen(false)} className="pay-backdrop fixed inset-0 z-40 bg-ink/50 print:hidden" />
        )}
        <section ref={chooserSheetRef} hidden={selected !== null && !chooserOpen} aria-labelledby="pay-token-heading" role={selected !== null && chooserOpen ? 'dialog' : undefined} aria-modal={selected !== null && chooserOpen ? true : undefined} className={selected !== null && chooserOpen ? 'pay-chooser-sheet fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[86dvh] w-full max-w-[460px] overflow-y-auto rounded-t-3xl pay-sheet bg-paper px-5 pb-6 pt-5 shadow-2xl print:hidden lg:bottom-6 lg:rounded-3xl space-y-2.5' : 'space-y-2.5 print:hidden'}>
          {/* Iter45: heading and Hide share one row (like Invoice
              + Show) — stacked, the right half of both rows was
              empty and the chooser started ~32px lower at 412. */}
          {selected !== null && chooserOpen ? (
            <>
            <div className="flex min-h-11 items-center justify-between gap-2">
              <h2 id="pay-token-heading" className="text-lg font-semibold tracking-[-0.01em] text-ink">
                Pay with
              </h2>
              <button
                type="button"
                aria-expanded={true}
                aria-label="Close token list"
                onClick={() => setChooserOpen(false)}
                className="inline-flex size-11 shrink-0 items-center justify-center rounded-full text-lg text-ink hover:bg-ink/[0.05]"
              >
                <span aria-hidden="true">{'\u2715'}</span>
              </button>
            </div>
            <p className="text-sm leading-[1.55] text-muted-foreground">Same total, converted when you choose.</p>
            </>
          ) : (
            <h2
              id="pay-token-heading"
              className={
                selected !== null && !chooserOpen
                  ? 'sr-only'
                  : 'font-semibold text-ink'
              }
            >
              Pay with
            </h2>
          )}
          {selected === null &&
            expiresInMs !== null &&
            expiresInMs > 0 &&
            params.expiresAtMs !== null && (
              <p
                className={
                  expiresInMs <= 59_000
                    ? 'text-base font-semibold leading-6 text-error-text [font-variant-numeric:tabular-nums]'
                    : 'text-base leading-6 text-ink [font-variant-numeric:tabular-nums]'
                }
              >
                Expires in {formatPaymentCountdown(expiresInMs)} (
                {expiryAtText(params.expiresAtMs)})
              </p>
            )}
          {/* B-06: collapsed summary once preselected — the QR
              follows immediately instead of below every group. */}
          <div hidden={selected !== null && !chooserOpen} className="space-y-3 lg:space-y-2">
          {options.length > 6 && (
            <div>
              <label htmlFor="pay-token-filter" className="sr-only">
                Find a token by ticker or network
              </label>
              <div className="flex items-center gap-2">
                <div className="min-w-0 flex-1">
                  <Input
                    id="pay-token-filter"
                    type="search"
                    enterKeyHint="search"
                    value={tokenFilter}
                    onChange={(event) => setTokenFilter(event.target.value)}
                    placeholder="Find a token — e.g. USDC"
                    height="md"
                  />
                </div>
                {tokenFilter !== '' && (
                  <button
                    type="button"
                    onClick={() => setTokenFilter('')}
                    className="inline-flex min-h-11 shrink-0 items-center text-base font-semibold text-ink underline"
                  >
                    Clear
                  </button>
                )}
              </div>
              {/* B-18: the filter result is announced, not silent. */}
              <p aria-live="polite" className="mt-1 text-sm text-muted-foreground">
                {filter === ''
                  ? ''
                  : filterMatchCount === 0
                    ? selected !== null
                      ? 'No other tokens match your search.'
                      : 'No tokens match your search.'
                    : `${filterMatchCount} token${filterMatchCount === 1 ? ' matches' : 's match'} your search.`}
              </p>
            </div>
          )}
          {/* Iter40: a "Loading price…" row is a dead tap with no
              reason given. Name why it cannot be chosen yet —
              once, above the list, not on every row. Iter51:
              only when such a row is actually visible — with a
              filter hiding every loading row the hint explained
              rows that were not on screen. */}
          {(pricesState.status !== 'ready' ||
            tokenPricesState.status !== 'ready') &&
            options.some(
              (option) =>
                !option.isPricingOption &&
                (amounts.get(
                  paymentOptionKey(option.chain, option.tokenContract),
                ) ?? null) === null &&
                (filter === '' ||
                  searchTextMatches(
                    chainConfig(option.chain).displayName,
                    tokenFilter,
                  ) ||
                  searchTextMatches(option.tokenSymbol, tokenFilter) ||
                  selectedKey ===
                    paymentOptionKey(option.chain, option.tokenContract)),
            ) && (
              <p className="text-sm leading-5 text-muted-foreground [text-wrap:balance]">
                Tokens showing “Loading price…” become selectable once
                their price arrives.
              </p>
            )}
          <fieldset className="min-w-0 space-y-3 lg:space-y-2">
            <legend className="sr-only">Choose a token to pay with</legend>
            {!filterMatchesAny && (
              <p className="text-base leading-6 text-muted-foreground">
                No tokens match your search.
              </p>
            )}
            {groupedChains.map((chain) => {
              const config = chainConfig(chain);
              // Search filters rows, not only chains: searching
              // USDC used to expand every matching chain with all
              // its tokens. The checked row stays visible.
              const chainOptions = options.filter(
                (option) =>
                  option.chain === chain &&
                  (filter === '' ||
                    searchTextMatches(config.displayName, tokenFilter) ||
                    searchTextMatches(option.tokenSymbol, tokenFilter) ||
                    selectedKey ===
                      paymentOptionKey(option.chain, option.tokenContract)),
              );
              if (chainOptions.length === 0) return null;
              // B-18: once the payer toggles a group, their
              // choice wins over every default-open rule.
              const expanded = options.length <= 6 ? true : touchedChains.has(chain)
                ? expandedChains.has(chain)
                : filter !== '' ||
                  expandedChains.has(chain) ||
                  (selected as { chain: string } | null)?.chain === chain ||
                  (selected === null && pricingOption?.chain === chain) ||
                  groupedChains.length === 1;
              return (
                <section key={chain} aria-label={`${config.displayName} tokens`} className="space-y-2 lg:space-y-1.5">
                  <button
                    type="button"
                    aria-expanded={expanded}
                    aria-label={`${config.displayName} tokens`}
                    onClick={() => {
                      setTouchedChains((current) => new Set(current).add(chain));
                      setExpandedChains((current) => {
                        const next = new Set(current);
                        if (expanded) next.delete(chain);
                        else next.add(chain);
                        return next;
                      });
                    }}
                    className={options.length <= 6 ? 'sr-only' : 'flex min-h-11 w-full items-center gap-2.5 text-left text-[15px] font-semibold leading-[22px] text-ink'}
                  >
                    <span className={`pay-chain-mark flex size-5 shrink-0 overflow-hidden rounded-full ${chain === 'base' ? 'pay-chain-mark-base' : ''}`}><ChainLogo chain={chain} size={20} /></span>
                    <span className="min-w-0 flex-1 break-words">{config.displayName}</span>
                    <BawaIcon
                      name="chevron-down"
                      aria-hidden="true"
                      className={expanded ? 'size-5 shrink-0 rotate-180' : 'size-5 shrink-0'}
                    />
                  </button>
                  <ul className="space-y-2 lg:space-y-1.5" hidden={!expanded}>
                    {chainOptions
                      .map((option) => {
                        const key = paymentOptionKey(option.chain, option.tokenContract);
                        // A9: the selected row shows its locked or
                        // frozen amount while the price is stale,
                        // never "Unavailable" beside a live QR.
                        const baseUnits =
                          key === selectedKey &&
                          selectedAmountBaseUnits !== null
                            ? selectedAmountBaseUnits
                            : (amounts.get(key) ?? null);
                        // B-07: while part-paid the checked row
                        // shows what is left, not the total —
                        // the total beside Still to send read as
                        // the amount owed.
                        const rowBaseUnits =
                          key === selectedKey && status.status === 'partial'
                            ? status.remainingBaseUnits
                            : baseUnits;
                        const unavailable = baseUnits === null;
                        // Once any payment is seen — partial
                        // included (round 74: part-paid in one
                        // token, switching and paying the full
                        // amount in another is the double-pay
                        // path) — switching token would reset
                        // the watch; the chooser locks.
                        const chooserLocked =
                          selected !== null &&
                          (status.status !== 'pending' || observedIncoming);
                        const checked = selectedKey === key;
                        // B-09: the accessible name carries the
                        // visible text plus the amount — the
                        // deciding fact a screen-reader payer
                        // arrows through.
                        // B-19: loading is not unavailable — while
                        // prices load the row says so; only a
                        // settled feed with no usable quote reads
                        // Unavailable.
                        const pricesLoading =
                          pricesState.status !== 'ready' ||
                          tokenPricesState.status !== 'ready';
                        const rowAmountText = unavailable
                          ? pricesLoading && !option.isPricingOption
                            ? 'Loading price…'
                            : 'Unavailable'
                          : `${
                              option.isPricingOption
                                ? formatNativeAmount(
                                    rowBaseUnits as string,
                                    option.tokenDecimals,
                                  )
                                : formatHumanAmountNumber(
                                    rowBaseUnits as string,
                                    option.tokenDecimals,
                                  )
                            } ${option.tokenSymbol}${
                              checked && status.status === 'partial'
                                ? ' left'
                                : ''
                            }`;
                        return (
                          <li key={key}>
                            <label
                              className={`pay-token-row flex min-h-[58px] items-center justify-between gap-3 rounded-[15px] border px-[15px] py-3.5 text-left text-ink focus-within:outline focus-within:outline-2 focus-within:outline-offset-2 ${
                                checked ? 'border-2 border-ink/55 bg-ink/[0.04]' : 'border-ink/40 bg-paper hover:bg-ink/[0.03]'
                              } ${unavailable ? 'bg-ink/[0.02] text-muted-foreground' : chooserLocked && !checked ? 'text-muted-foreground' : ''} ${
                                unavailable ? 'cursor-not-allowed' : chooserLocked ? 'cursor-default' : 'cursor-pointer'
                              }`}
                            >
                              <input
                                type="radio"
                                name="payment-token"
                                checked={checked}
                                disabled={unavailable || chooserLocked}
                                onChange={() => handleSelect(option)}
                                onClick={() => {
                                  // Iter3: re-tapping the selected row
                                  // fires no onChange, so the sheet
                                  // stayed open with no feedback.
                                  // Confirming the current choice
                                  // closes it like any selection.
                                  if (checked && chooserOpen) {
                                    setChooserOpen(false);
                                  }
                                }}
                                aria-label={`${option.tokenSymbol}${
                                  option.tokenContract === undefined
                                    ? ` · Native coin on ${config.displayName}`
                                    : ` on ${config.displayName}`
                                }, ${rowAmountText}`}
                                className="sr-only"
                              />
                              {/* Iter60: the loading row wrapped
                                  "ETH · Native coin" to two lines
                                  (66px vs 48px selected) once the
                                  chooser card padding landed. The
                                  label stays one line; the loading
                                  amount below shrinks instead. */}
                              <span
                                className={`min-w-0 flex-1 ${
                                  rowAmountText === 'Loading price…'
                                    ? 'whitespace-nowrap'
                                    : 'break-words'
                                }`}
                              >
                                <span className="text-[15px] font-semibold">{option.tokenSymbol}</span>
                                <span className="text-[15px] font-normal text-muted-foreground">
                                  {' \u00b7 '}{config.displayName}
                                  {option.tokenContract === undefined ? <span className="sr-only"> · Native coin</span> : null}
                                </span>
                                {checked && (
                                  <span className="ml-1.5 whitespace-nowrap text-[12.5px] font-semibold text-ink">{'\u2713'} Current</span>
                                )}
                              </span>
                              <span
                                className={
                                  rowAmountText === 'Loading price…'
                                    ? 'shrink-0 whitespace-nowrap text-right text-sm'
                                    : 'min-w-0 break-words text-right text-[15px] font-bold [overflow-wrap:anywhere]'
                                }
                              >
                                {rowAmountText}
                              </span>
                            </label>
                          </li>
                        );
                      })}
                  </ul>
                </section>
              );
            })}
          </fieldset>
          {skipped.length > 0 && (
            <p className="break-words text-sm text-muted-foreground">
              {/* B-19: skipped means uncheckable here, a different
                  fact from an unpriced row's Unavailable. */}
              Can’t be checked on this page: {skippedNames.slice(0, 6).join(', ')}
              {skippedNames.length > 6
                ? ` and ${skippedNames.length - 6} more`
                : ''}
            </p>
          )}
          {pricesState.status === 'ready' &&
            tokenPricesState.status === 'ready' &&
            options.some(
              (option) =>
                !option.isPricingOption &&
                (amounts.get(paymentOptionKey(option.chain, option.tokenContract)) ?? null) === null,
            ) && (
              <p className="text-sm text-muted-foreground">
                Some tokens could not be priced right now, so they show
                Unavailable.{' '}
                <button
                  type="button"
                  onClick={() => {
                    refreshPrices();
                    refreshTokenPrices();
                  }}
                  className="inline-flex min-h-11 items-center font-semibold text-ink underline"
                >
                  Retry prices
                </button>
              </p>
            )}
          </div>
        </section>
        </>)}
            </>
          )}

          {payable && selected === null && (
            <div className="space-y-3.5 pt-3.5">
              <MerchantMetaLine merchantName={params.merchantName} label={params.label} reference={params.reference} signedKeyId={signedKeyId} />
              <div>
                <p className="sr-only">Total</p>
                <h1 className="mt-1 font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(heroAmountText) }}>
                  <span className="whitespace-nowrap">{heroAmountText}</span>
                </h1>
              </div>
              {devnet && (
                <p className="pay-alert-neutral rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                  <strong className="font-semibold">Devnet</strong> — test funds only. Never pay real funds.
                </p>
              )}
              {status.status !== 'expired' && status.status !== 'completed' && status.status !== 'overpaid' && status.status !== 'settling' && (
        <>
        {selected !== null && chooserOpen && (
          <button type="button" tabIndex={-1} aria-label="Close token list" onClick={() => setChooserOpen(false)} className="pay-backdrop fixed inset-0 z-40 bg-ink/50 print:hidden" />
        )}
        <section ref={chooserSheetRef} hidden={selected !== null && !chooserOpen} aria-labelledby="pay-token-heading" role={selected !== null && chooserOpen ? 'dialog' : undefined} aria-modal={selected !== null && chooserOpen ? true : undefined} className={selected !== null && chooserOpen ? 'pay-chooser-sheet fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[86dvh] w-full max-w-[460px] overflow-y-auto rounded-t-3xl pay-sheet bg-paper px-5 pb-6 pt-5 shadow-2xl print:hidden lg:bottom-6 lg:rounded-3xl space-y-2.5' : 'space-y-2.5 print:hidden'}>
          {/* Iter45: heading and Hide share one row (like Invoice
              + Show) — stacked, the right half of both rows was
              empty and the chooser started ~32px lower at 412. */}
          {selected !== null && chooserOpen ? (
            <>
            <div className="flex min-h-11 items-center justify-between gap-2">
              <h2 id="pay-token-heading" className="text-lg font-semibold tracking-[-0.01em] text-ink">
                Pay with
              </h2>
              <button
                type="button"
                aria-expanded={true}
                aria-label="Close token list"
                onClick={() => setChooserOpen(false)}
                className="inline-flex size-11 shrink-0 items-center justify-center rounded-full text-lg text-ink hover:bg-ink/[0.05]"
              >
                <span aria-hidden="true">{'\u2715'}</span>
              </button>
            </div>
            <p className="text-sm leading-[1.55] text-muted-foreground">Same total, converted when you choose.</p>
            </>
          ) : (
            <h2
              id="pay-token-heading"
              className={
                selected !== null && !chooserOpen
                  ? 'sr-only'
                  : 'font-semibold text-ink'
              }
            >
              Pay with
            </h2>
          )}
          {selected === null &&
            expiresInMs !== null &&
            expiresInMs > 0 &&
            params.expiresAtMs !== null && (
              <p
                className={
                  expiresInMs <= 59_000
                    ? 'text-base font-semibold leading-6 text-error-text [font-variant-numeric:tabular-nums]'
                    : 'text-base leading-6 text-ink [font-variant-numeric:tabular-nums]'
                }
              >
                Expires in {formatPaymentCountdown(expiresInMs)} (
                {expiryAtText(params.expiresAtMs)})
              </p>
            )}
          {/* B-06: collapsed summary once preselected — the QR
              follows immediately instead of below every group. */}
          <div hidden={selected !== null && !chooserOpen} className="space-y-3 lg:space-y-2">
          {options.length > 6 && (
            <div>
              <label htmlFor="pay-token-filter" className="sr-only">
                Find a token by ticker or network
              </label>
              <div className="flex items-center gap-2">
                <div className="min-w-0 flex-1">
                  <Input
                    id="pay-token-filter"
                    type="search"
                    enterKeyHint="search"
                    value={tokenFilter}
                    onChange={(event) => setTokenFilter(event.target.value)}
                    placeholder="Find a token — e.g. USDC"
                    height="md"
                  />
                </div>
                {tokenFilter !== '' && (
                  <button
                    type="button"
                    onClick={() => setTokenFilter('')}
                    className="inline-flex min-h-11 shrink-0 items-center text-base font-semibold text-ink underline"
                  >
                    Clear
                  </button>
                )}
              </div>
              {/* B-18: the filter result is announced, not silent. */}
              <p aria-live="polite" className="mt-1 text-sm text-muted-foreground">
                {filter === ''
                  ? ''
                  : filterMatchCount === 0
                    ? selected !== null
                      ? 'No other tokens match your search.'
                      : 'No tokens match your search.'
                    : `${filterMatchCount} token${filterMatchCount === 1 ? ' matches' : 's match'} your search.`}
              </p>
            </div>
          )}
          {/* Iter40: a "Loading price…" row is a dead tap with no
              reason given. Name why it cannot be chosen yet —
              once, above the list, not on every row. Iter51:
              only when such a row is actually visible — with a
              filter hiding every loading row the hint explained
              rows that were not on screen. */}
          {(pricesState.status !== 'ready' ||
            tokenPricesState.status !== 'ready') &&
            options.some(
              (option) =>
                !option.isPricingOption &&
                (amounts.get(
                  paymentOptionKey(option.chain, option.tokenContract),
                ) ?? null) === null &&
                (filter === '' ||
                  searchTextMatches(
                    chainConfig(option.chain).displayName,
                    tokenFilter,
                  ) ||
                  searchTextMatches(option.tokenSymbol, tokenFilter) ||
                  selectedKey ===
                    paymentOptionKey(option.chain, option.tokenContract)),
            ) && (
              <p className="text-sm leading-5 text-muted-foreground [text-wrap:balance]">
                Tokens showing “Loading price…” become selectable once
                their price arrives.
              </p>
            )}
          <fieldset className="min-w-0 space-y-3 lg:space-y-2">
            <legend className="sr-only">Choose a token to pay with</legend>
            {!filterMatchesAny && (
              <p className="text-base leading-6 text-muted-foreground">
                No tokens match your search.
              </p>
            )}
            {groupedChains.map((chain) => {
              const config = chainConfig(chain);
              // Search filters rows, not only chains: searching
              // USDC used to expand every matching chain with all
              // its tokens. The checked row stays visible.
              const chainOptions = options.filter(
                (option) =>
                  option.chain === chain &&
                  (filter === '' ||
                    searchTextMatches(config.displayName, tokenFilter) ||
                    searchTextMatches(option.tokenSymbol, tokenFilter) ||
                    selectedKey ===
                      paymentOptionKey(option.chain, option.tokenContract)),
              );
              if (chainOptions.length === 0) return null;
              // B-18: once the payer toggles a group, their
              // choice wins over every default-open rule.
              const expanded = options.length <= 6 ? true : touchedChains.has(chain)
                ? expandedChains.has(chain)
                : filter !== '' ||
                  expandedChains.has(chain) ||
                  (selected as { chain: string } | null)?.chain === chain ||
                  (selected === null && pricingOption?.chain === chain) ||
                  groupedChains.length === 1;
              return (
                <section key={chain} aria-label={`${config.displayName} tokens`} className="space-y-2 lg:space-y-1.5">
                  <button
                    type="button"
                    aria-expanded={expanded}
                    aria-label={`${config.displayName} tokens`}
                    onClick={() => {
                      setTouchedChains((current) => new Set(current).add(chain));
                      setExpandedChains((current) => {
                        const next = new Set(current);
                        if (expanded) next.delete(chain);
                        else next.add(chain);
                        return next;
                      });
                    }}
                    className={options.length <= 6 ? 'sr-only' : 'flex min-h-11 w-full items-center gap-2.5 text-left text-[15px] font-semibold leading-[22px] text-ink'}
                  >
                    <span className={`pay-chain-mark flex size-5 shrink-0 overflow-hidden rounded-full ${chain === 'base' ? 'pay-chain-mark-base' : ''}`}><ChainLogo chain={chain} size={20} /></span>
                    <span className="min-w-0 flex-1 break-words">{config.displayName}</span>
                    <BawaIcon
                      name="chevron-down"
                      aria-hidden="true"
                      className={expanded ? 'size-5 shrink-0 rotate-180' : 'size-5 shrink-0'}
                    />
                  </button>
                  <ul className="space-y-2 lg:space-y-1.5" hidden={!expanded}>
                    {chainOptions
                      .map((option) => {
                        const key = paymentOptionKey(option.chain, option.tokenContract);
                        // A9: the selected row shows its locked or
                        // frozen amount while the price is stale,
                        // never "Unavailable" beside a live QR.
                        const baseUnits =
                          key === selectedKey &&
                          selectedAmountBaseUnits !== null
                            ? selectedAmountBaseUnits
                            : (amounts.get(key) ?? null);
                        // B-07: while part-paid the checked row
                        // shows what is left, not the total —
                        // the total beside Still to send read as
                        // the amount owed.
                        const rowBaseUnits =
                          key === selectedKey && status.status === 'partial'
                            ? status.remainingBaseUnits
                            : baseUnits;
                        const unavailable = baseUnits === null;
                        // Once any payment is seen — partial
                        // included (round 74: part-paid in one
                        // token, switching and paying the full
                        // amount in another is the double-pay
                        // path) — switching token would reset
                        // the watch; the chooser locks.
                        const chooserLocked =
                          selected !== null &&
                          (status.status !== 'pending' || observedIncoming);
                        const checked = selectedKey === key;
                        // B-09: the accessible name carries the
                        // visible text plus the amount — the
                        // deciding fact a screen-reader payer
                        // arrows through.
                        // B-19: loading is not unavailable — while
                        // prices load the row says so; only a
                        // settled feed with no usable quote reads
                        // Unavailable.
                        const pricesLoading =
                          pricesState.status !== 'ready' ||
                          tokenPricesState.status !== 'ready';
                        const rowAmountText = unavailable
                          ? pricesLoading && !option.isPricingOption
                            ? 'Loading price…'
                            : 'Unavailable'
                          : `${
                              option.isPricingOption
                                ? formatNativeAmount(
                                    rowBaseUnits as string,
                                    option.tokenDecimals,
                                  )
                                : formatHumanAmountNumber(
                                    rowBaseUnits as string,
                                    option.tokenDecimals,
                                  )
                            } ${option.tokenSymbol}${
                              checked && status.status === 'partial'
                                ? ' left'
                                : ''
                            }`;
                        return (
                          <li key={key}>
                            <label
                              className={`pay-token-row flex min-h-[58px] items-center justify-between gap-3 rounded-[15px] border px-[15px] py-3.5 text-left text-ink focus-within:outline focus-within:outline-2 focus-within:outline-offset-2 ${
                                checked ? 'border-2 border-ink/55 bg-ink/[0.04]' : 'border-ink/40 bg-paper hover:bg-ink/[0.03]'
                              } ${unavailable ? 'bg-ink/[0.02] text-muted-foreground' : chooserLocked && !checked ? 'text-muted-foreground' : ''} ${
                                unavailable ? 'cursor-not-allowed' : chooserLocked ? 'cursor-default' : 'cursor-pointer'
                              }`}
                            >
                              <input
                                type="radio"
                                name="payment-token"
                                checked={checked}
                                disabled={unavailable || chooserLocked}
                                onChange={() => handleSelect(option)}
                                onClick={() => {
                                  // Iter3: re-tapping the selected row
                                  // fires no onChange, so the sheet
                                  // stayed open with no feedback.
                                  // Confirming the current choice
                                  // closes it like any selection.
                                  if (checked && chooserOpen) {
                                    setChooserOpen(false);
                                  }
                                }}
                                aria-label={`${option.tokenSymbol}${
                                  option.tokenContract === undefined
                                    ? ` · Native coin on ${config.displayName}`
                                    : ` on ${config.displayName}`
                                }, ${rowAmountText}`}
                                className="sr-only"
                              />
                              {/* Iter60: the loading row wrapped
                                  "ETH · Native coin" to two lines
                                  (66px vs 48px selected) once the
                                  chooser card padding landed. The
                                  label stays one line; the loading
                                  amount below shrinks instead. */}
                              <span
                                className={`min-w-0 flex-1 ${
                                  rowAmountText === 'Loading price…'
                                    ? 'whitespace-nowrap'
                                    : 'break-words'
                                }`}
                              >
                                <span className="text-[15px] font-semibold">{option.tokenSymbol}</span>
                                <span className="text-[15px] font-normal text-muted-foreground">
                                  {' \u00b7 '}{config.displayName}
                                  {option.tokenContract === undefined ? <span className="sr-only"> · Native coin</span> : null}
                                </span>
                                {checked && (
                                  <span className="ml-1.5 whitespace-nowrap text-[12.5px] font-semibold text-ink">{'\u2713'} Current</span>
                                )}
                              </span>
                              <span
                                className={
                                  rowAmountText === 'Loading price…'
                                    ? 'shrink-0 whitespace-nowrap text-right text-sm'
                                    : 'min-w-0 break-words text-right text-[15px] font-bold [overflow-wrap:anywhere]'
                                }
                              >
                                {rowAmountText}
                              </span>
                            </label>
                          </li>
                        );
                      })}
                  </ul>
                </section>
              );
            })}
          </fieldset>
          {skipped.length > 0 && (
            <p className="break-words text-sm text-muted-foreground">
              {/* B-19: skipped means uncheckable here, a different
                  fact from an unpriced row's Unavailable. */}
              Can’t be checked on this page: {skippedNames.slice(0, 6).join(', ')}
              {skippedNames.length > 6
                ? ` and ${skippedNames.length - 6} more`
                : ''}
            </p>
          )}
          {pricesState.status === 'ready' &&
            tokenPricesState.status === 'ready' &&
            options.some(
              (option) =>
                !option.isPricingOption &&
                (amounts.get(paymentOptionKey(option.chain, option.tokenContract)) ?? null) === null,
            ) && (
              <p className="text-sm text-muted-foreground">
                Some tokens could not be priced right now, so they show
                Unavailable.{' '}
                <button
                  type="button"
                  onClick={() => {
                    refreshPrices();
                    refreshTokenPrices();
                  }}
                  className="inline-flex min-h-11 items-center font-semibold text-ink underline"
                >
                  Retry prices
                </button>
              </p>
            )}
          </div>
        </section>
        </>)}
              <SupportLine supportContact={params.supportContact} />
            </div>
          )}

          {status.status === 'settling' && selected !== null && selectedConfig !== null && (
            <div className="pay-terminal-col pay-settling-col space-y-3.5 pt-3.5">
              <MerchantMetaLine merchantName={params.merchantName} label={params.label} reference={params.reference} signedKeyId={signedKeyId} />
              <div>
                <h1 className="font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(heroAmountText) }}>
                  <span className="whitespace-nowrap">{heroAmountText}</span>
                </h1>
                <p className="mt-[5px] text-[13.5px] font-medium text-muted-foreground">{selectedConfig.displayName}</p>
              </div>
              <PaymentFailedBanner count={status.failedTxs.length} status={status.status} />
              <p className="pay-alert-neutral flex items-start gap-[9px] rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                <span aria-hidden="true" className="mt-px grid size-[19px] shrink-0 place-items-center rounded-full bg-ink text-xs font-bold text-paper">i</span>
                <span>
                  <strong className="font-semibold">Payment detected.</strong>{' '}
                  {formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)}{' '}
                  {tokenOnChainLabel(selected.tokenSymbol, selectedConfig.displayName)}{' '}
                  {status.balanceDetected
                    ? "was detected from the address balance. This page cannot confirm it — the merchant must verify it on-chain before fulfilling. Don't resend."
                    : "counts once confirmed — don't resend yet."}
                  {enriched?.confirmations !== null &&
                  enriched?.confirmations !== undefined &&
                  Number.isFinite(enriched.confirmations)
                    ? ` ${Math.floor(enriched.confirmations)} confirmation${Math.floor(enriched.confirmations) === 1 ? '' : 's'} seen so far.`
                    : ''}
                </span>
              </p>
              {confirmationsOnlyReason !== null && (
                <p className="text-sm leading-6 text-muted-foreground">{confirmationsOnlyReason}</p>
              )}
              {watchError !== null && (
                <p role="alert" className="text-sm leading-5 text-error-text">
                  Couldn&apos;t check right now — {humanReasonMessage(watchError, 'history')}{' '}
                  {isPaymentWatchUnavailable(watchError)
                    ? 'Ask the merchant for a new link on another network.'
                    : 'Check your connection.'}
                </p>
              )}
              <SupportLine supportContact={params.supportContact} />
            </div>
          )}

          {paidState && selected !== null && (
            <div className="pay-terminal-col pay-paid-col pt-[26px]">
              <div className="flex flex-col items-center gap-3.5 text-center">
                <span aria-hidden="true" className="grid size-14 place-items-center rounded-full bg-success-surface text-[26px] font-bold text-success-text">{'\u2713'}</span>
                <h1 className="font-bold leading-[1.15] tracking-[-0.02em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(`Paid ${groupExactAmountText(formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals))} ${selected.tokenSymbol}`, 32, 72) }}>
                  Paid {groupExactAmountText(formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals))} {selected.tokenSymbol}
                </h1>
              </div>
              {status.status === 'completed' ? (
                <p className="mx-auto mt-3 max-w-[360px] text-center text-[15px] leading-[1.5] text-ink [text-wrap:balance]">
                  Confirmed on-chain
                  {completingTx?.timestamp !== null &&
                  completingTx?.timestamp !== undefined
                    ? ` on ${new Date(completingTx.timestamp).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })}`
                    : ''}
                  . Do not send more to this address.
                  {enriched?.confirmations !== null &&
                  enriched?.confirmations !== undefined &&
                  Number.isFinite(enriched.confirmations)
                    ? ` ${formatConfirmations(selected.chain, enriched.confirmations)}.`
                    : ''}
                  {paidLateObserved
                    ? ' First seen after expiry — the merchant must confirm it arrived in time.'
                    : paidLate
                      ? ' Payment received after expiry — the merchant must confirm.'
                      : ''}
                  {status.withinTolerance &&
                    ' Counted as paid in full within the merchant tolerance.'}
                  {isTokenBalanceWatch && (
                    <>
                      {' '}
                      Check the address on the{' '}
                      {addressExplorerUrl !== null ? (
                        <a href={addressExplorerUrl} target="_blank" rel="noreferrer" className="underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4">
                          explorer
                          <span className="sr-only"> (opens in a new tab)</span>
                        </a>
                      ) : (
                        'explorer'
                      )}
                      .
                    </>
                  )}
                </p>
              ) : (
                <p className="mx-auto mt-3 max-w-[360px] text-center text-[15px] leading-[1.5] text-ink [text-wrap:balance]">
                  {formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)}{' '}
                  {selected.tokenSymbol} arrived — over the{' '}
                  {selectedHumanAmount}{' '}
                  {selected.tokenSymbol} requested — over by{' '}
                  {formatNativeAmount(
                    (BigInt(status.receivedBaseUnits) - BigInt(status.expectedBaseUnits)).toString(),
                    selected.tokenDecimals,
                  )}{' '}
                  {selected.tokenSymbol}. Contact the merchant. Don&apos;t send more.
                  {paidLateObserved
                    ? ' First seen after expiry — the merchant must confirm it arrived in time.'
                    : paidLate
                      ? ' Payment received after expiry — the merchant must confirm.'
                      : ''}
                </p>
              )}
              {confirmationsOnlyReason !== null && (
                <p className="mt-2 text-center text-sm leading-6 text-muted-foreground">{confirmationsOnlyReason}</p>
              )}
              <div className="mt-5">
                <InvoiceCard invoice={invoice} summaryOnly pricedTotalText={convertedPayable ? priceHumanText : null} />
              </div>
              <div className="mt-3 space-y-3 empty:hidden">
                <ReturnToMerchant
                  redirectUrl={params.redirectUrl}
                  id={params.id}
                  reference={params.reference}
                  txHash={completingTx !== null && completingTx.hash !== '' ? completingTx.hash : null}
                  confirmed={paidState}
                  autoRedirect={status.autoRedirectAllowed}
                />
                <SupportLine
                  supportContact={params.supportContact}
                  prominent={status.status === 'overpaid' && !params.redirectUrl}
                />
              </div>
            </div>
          )}

          {status.status === 'expired' && (
            <div className="pay-terminal-col space-y-3 pt-[18px]">
              <h1 className="flex items-center gap-3 text-[28px] font-bold leading-[1.15] tracking-[-0.02em] text-ink">
                <span aria-hidden="true" className="grid size-[38px] shrink-0 place-items-center rounded-full bg-ink/[0.05] text-lg font-bold text-ink">{'\u2715'}</span>
                Link expired
              </h1>
              {selected === null ? (
                <>
                  <p className="text-[15px] leading-[1.55] text-ink">
                    This payment link has expired. Ask the merchant for a new
                    link. Don&apos;t send payment unless they confirm.
                  </p>
                  <SupportLine supportContact={params.supportContact} prominent />
                </>
              ) : (
                <>
                  <p className="text-[15px] leading-[1.55] text-ink [text-wrap:balance]">
                    {lastCheckedMs === null ? (
                      watchError !== null
                        ? 'This link has expired, and the payment status could not be checked yet. Use Check again — if you already paid, don’t pay again.'
                        : 'This link has expired. Checking whether a payment arrived…'
                    ) : (
                      <>
                        {status.receivedBaseUnits !== '0'
                          ? receivedLate
                            ? `${formatHumanAmountNumber(status.receivedBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol} arrived, including after expiry. `
                            : `${formatHumanAmountNumber(status.receivedBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol} arrived before expiry. `
                          : 'No payment was detected before this link expired. '}
                        {status.receivedBaseUnits !== '0'
                          ? `Still short ${formatNativeAmount(status.remainingBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}. `
                          : ''}
                        Don&apos;t pay this link — ask the merchant for a new link. If you already paid, check your transaction below.
                      </>
                    )}
                  </p>
                  <PaymentFailedBanner count={status.failedTxs.length} status={status.status} />
                  <div className="flex flex-wrap items-center gap-x-4">
                    <PaymentTxIdHelp
                      compact
                      chainName={selectedConfig?.displayName ?? ''}
                      chainFamily={selectedConfig !== null && selectedConfig.evmChainId !== null ? 'evm' : 'non-evm'}
                      explorerTxBase={selectedConfig?.historyExplorerBase ?? null}
                      checking={checking}
                      onCheck={handleCheckAgain}
                      variant="expired"
                    />
                    {(watchError !== null || lastCheckedMs === null) && (
                      <button type="button" onClick={handleCheckAgain} aria-disabled={checking} className="min-h-11 text-[13.5px] font-semibold text-ink underline underline-offset-[3px]">
                        {checking ? 'Checking…' : 'Check again'}
                      </button>
                    )}
                  </div>
                  <SupportLine supportContact={params.supportContact} prominent />
                </>
              )}
              <InvoiceCard invoice={invoice} summaryOnly pricedTotalText={convertedPayable ? priceHumanText : null} />
            </div>
          )}

          {(payable || status.status === 'settling') && selected !== null && selectedConfig !== null && (
            <div className="pay-footlinks mt-2 flex flex-wrap items-center gap-x-2 border-t border-ink/[0.13] pt-0.5">
              {payable ? (
                <PaymentTxIdHelp
                  compact
                  chainName={selectedConfig.displayName}
                  chainFamily={selectedConfig.evmChainId !== null ? 'evm' : 'non-evm'}
                  explorerTxBase={selectedConfig.historyExplorerBase ?? null}
                  checking={checking}
                  onCheck={handleCheckAgain}
                  variant="not-detected"
                />
              ) : (
                <button type="button" onClick={handleCheckAgain} aria-disabled={checking} className="min-h-11 text-[13.5px] font-semibold text-ink underline underline-offset-[3px]">
                  {checking ? 'Checking…' : 'Check again'}
                </button>
              )}
              {checkAgainFooter && (
                <button type="button" onClick={handleCheckAgain} aria-disabled={checking} className="min-h-11 text-[13px] font-semibold text-ink underline underline-offset-[3px]">
                  {checking ? 'Checking…' : 'Check again'}
                </button>
              )}
              <div className="ml-auto">
                <InvoiceCard invoice={invoice} summaryOnly pricedTotalText={convertedPayable ? priceHumanText : null} />
              </div>
            </div>
          )}
          {payable && selected !== null && !autoPolling && firstCheckSettled && watchError === null && (
            <p className="pay-pause-note text-center text-xs leading-[17px] text-muted-foreground">
              Auto-checking paused — use Check again to refresh.
            </p>
          )}
          {payable && (
            <p className="pb-1 pt-0.5 text-center text-xs leading-[1.45] text-muted-foreground">
              {params.merchantName !== undefined && params.merchantName.trim() !== ''
                ? 'Direct to merchant, Bawa never holds funds.'
                : 'Direct to link wallet, Bawa never holds funds.'}
            </p>
          )}
          {(selected !== null || status.status === 'expired') && (
            <PaymentStepper status={status.status} receivedPartial={status.receivedBaseUnits !== '0'} tone="light" failedAttempt={status.failedTxs.length > 0} paidLate={paidLate} paidLateObserved={paidLateObserved} balanceDetected={status.balanceDetected} />
          )}
        </section>
      </main>
    </div>
  );
}
