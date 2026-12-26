// S6 (UI/UX next-phase): the public payer page — route /pay.
//
// A payment page is a shareable link: it renders from the URL alone,
// with NO vault and NO wallet needed. Nothing here reads the vault,
// the phrase, or the API key — the link carries only that payment's
// details (chain, address, amount, token, label, expiry, id), and the
// page shows only those. A payer on a fresh browser with no wallet
// sees the full page.
//
// The status watcher polls the fresh address every ~3 s for a 60 s
// budget (OKX a2a pattern), then pauses and offers "Check again".
// Native payments and EVM tokens watch history
// (getRecentActivity / getRecentTokenActivity); SPL, Jetton and
// TRC-20 tokens watch the token balance instead — history has no
// token-transfer list for those chains, so there is no transaction
// hash or timestamp, only a detected balance. Detection is not
// confirmation: a balance-detected payment is never marked
// complete here (README payment section) — it stays `settling`
// as "Detected — verify on-chain", with no Paid state and no
// return redirect, until the merchant verifies it on-chain.
// A success state is never shown before on-chain confirmation:
// `settling` means a payment was seen but is unconfirmed;
// `completed` means confirmed.
//
// The page never holds funds and never converts or settles anything:
// "Payments go directly to the merchant's wallet. Bawa never holds
// funds." Amounts show the human form in headlines (exact in
// QR/Copy/print/technical details). No fiat figure anywhere: the
// link carries none, and a live-rate estimate is never shown as
// one (round4 D4).
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import { CHAINS, chainConfig } from '../wallet/chains';
import { paymentTokenWatch } from '../wallet/payment-chains';
import {
  formatMachineAmount,
  formatNativeAmount,
} from '../wallet/chain-amount-format';
import {
  getPaymentHistory,
  getPaymentTokenHistory,
  getRecentActivity,
  getRecentTokenActivity,
  lookupTransaction,
} from '../wallet/tracker';
import { ensureAdapters } from '../state/ensure-adapters';
import { humanReasonMessage } from '../state/wallet-context';
import { fetchTokenBalance } from '../wallet/adapters/token-balances';
import type { AdapterTx } from '../wallet/adapters/types';
import { buildBawaSendLink, buildPaymentUri } from '../wallet/payment-links';
import {
  checkPaymentIdentityPin,
  checkPaymentLinkSignature,
  rememberPaymentIdentityPin,
  forgetPaymentIdentityPins,
} from '../wallet/payment-link-signing';
import {
  PAYMENT_FIRST_CHECK_DEADLINE_MS,
  PAYMENT_POLL_BUDGET_MS,
  PAYMENT_POLL_EXTENDED_BUDGET_MS,
  buildPaymentInvoice,
  derivePaymentStatus,
  explorerAddressUrl,
  formatLastChecked,
  formatHumanPaymentAmount,
  groupExactAmountText,
  paymentProgressPercent,
  paymentProgressPercentText,
  paymentStatusLabel,
  paymentBreakdownText,
  safeExplorerUrl,
  mergeIncomingTxs,
  withTransferIds,
  knownPaymentToken,
  isPaymentWatchUnavailable,
  parsePaymentPageLinkKind,
  paymentDecimals,
  paymentExpectedBaseUnits,
  paymentPollIntervalMs,
  paymentSetTxs,
  paymentSymbol,
  paymentTxHashKey,
  consumedPaymentHashesFor,
  markPaymentHashConsumed,
  paymentInvoiceKey,
  type PaymentIncomingTx,
  type PaymentPageParams,
  type PaymentStatusResult,
  formatConfirmations,
} from '../wallet/payment-pages';
import { MultiPayerPage } from './payment-page-multi';
import { fitsQrPayload } from './qr-frame';
import {
  payHeroFontSize,
  tokenOnChainLabel,
  InvoiceCard,
  PaymentTxIdHelp,
  ExpiryLine,
  PaymentBrandRow,
  MerchantMetaLine,
  AmountCopyChip,
  AddressCopyPill,
  PaymentCheckingCard,
  PaymentStepper,
  PaymentFailedBanner,
  QrEnlargeDialog,
  ReturnToMerchant,
  SupportLine,
} from './payment-invoice';
import { Button } from '../ui/components/button';
import {
  assessPaymentTx,
  fetchPaymentChainView,
  supportsPaymentChainView,
  type PaymentPolicyVerdict,
} from '../wallet/payment-confirmation';

function shortAddress(address: string): string {
  return address.length > 20
    ? `${address.slice(0, 8)}\u2026${address.slice(-6)}`
    : address;
}

// 1B-F36: explorerAddressUrl lives in payment-pages.ts now (both
// payer pages use it); re-exported here so existing imports keep working.
export { explorerAddressUrl };

function adapterTxToIncoming(
  tx: AdapterTx,
  chain?: PaymentPageParams['chain'],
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

interface EnrichedTx {
  hash: string;
  confirmations: number | null;
  blockHeight: number | null;
  feeBaseUnits: string | null;
  explorerUrl: string;
}

export function PaymentPageScreen() {
  const [searchParams] = useSearchParams();
  const parsed = useMemo(
    () => parsePaymentPageLinkKind(searchParams.toString()),
    [searchParams],
  );
  // Signed links: altered/forged signature hard-stops below;
  // legacy unsigned links render exactly as before.
  const signature = useMemo(
    () => checkPaymentLinkSignature(searchParams),
    [searchParams],
  );
  const signedKeyId = signature.state === 'signed' ? signature.keyId : null;
  // Lane B identity pin: a merchant this device has seen signed
  // before cannot reappear unsigned (strip-downgrade) or under a
  // different key (identity change) — both hard-stop below like an
  // altered signature. First-seen links behave as before.
  const identityPin = useMemo(
    () => checkPaymentIdentityPin(searchParams, signature),
    [searchParams, signature],
  );
  const identityBlocked = identityPin.state !== 'ok';
  useEffect(() => {
    if (!identityBlocked) {
      rememberPaymentIdentityPin(searchParams, signature);
    }
  }, [searchParams, signature, identityBlocked]);
  // S6-07: the sandbox param is dev-only — a fake payment for the
  // E2E test. import.meta.env.DEV is false in production builds, so
  // a ?sandbox= link can never fake a payment on the live site.
  const sandbox = useMemo(() => {
    if (!import.meta.env.DEV) return null;
    const value = searchParams.get('sandbox');
    return value === 'detected' ||
      value === 'confirmed' ||
      value === 'partial' ||
      value === 'overpaid' ||
      value === 'failed' ||
      value === 'waiting'
      ? value
      : null;
  }, [searchParams]);

  // Iter21: /pay lives outside the app layout, so the per-route
  // title effect never runs here — tabs, history and share sheets
  // kept the generic (or previous screen's) title on the page a
  // payer is asked to trust.
  useEffect(() => {
    // B-26: tabs/history distinguishable — status is added by
    // the payer page itself once known; never amount/address.
    // Iter18: the valid title is the payer page's alone. This
    // parent effect runs after the child's, so writing the
    // status-less title here overwrote "Waiting — Pay …" on
    // mount and only a later status change restored it.
    if (!parsed.ok || signature.state === 'altered' || identityBlocked) {
      document.title = 'Invalid payment link — Bawa Web Wallet';
    }
  }, [parsed, signature, identityBlocked]);

  // Iter22: a payment link is a capability URL. The static shell's
  // canonical and og:url point at the home page, which would tell
  // crawlers and share scrapers this page is the home page, and
  // nothing kept it out of an index. While the payer page is
  // mounted: noindex, and the home canonical/og:url removed (and
  // restored on unmount for SPA navigation back into the app). No
  // amount, address or label ever goes into meta.
  useEffect(() => {
    const robots = document.createElement('meta');
    robots.name = 'robots';
    robots.content = 'noindex, nofollow';
    document.head.appendChild(robots);
    const canonical = document.querySelector<HTMLLinkElement>(
      'link[rel="canonical"]',
    );
    const ogUrl = document.querySelector<HTMLMetaElement>(
      'meta[property="og:url"]',
    );
    const canonicalHref = canonical?.getAttribute('href') ?? null;
    const ogUrlContent = ogUrl?.getAttribute('content') ?? null;
    canonical?.removeAttribute('href');
    ogUrl?.removeAttribute('content');
    return () => {
      robots.remove();
      if (canonical && canonicalHref !== null) {
        canonical.setAttribute('href', canonicalHref);
      }
      if (ogUrl && ogUrlContent !== null) {
        ogUrl.setAttribute('content', ogUrlContent);
      }
    };
  }, []);

  if (!parsed.ok || signature.state === 'altered' || identityBlocked) {
    const reason = signature.state === 'altered'
      ? 'This payment link was changed after it was created. Ask the merchant for a new link.'
      : identityPin.state === 'downgrade'
        ? 'This merchant\u2019s payment links are signed, but this link is not. Ask the merchant for a new link.'
        : identityPin.state === 'identity-change'
          ? 'This payment link is signed with a different key than this merchant used before. Ask the merchant for a new link.'
          : parsed.ok ? '' : parsed.reason;
    return (
      <div className="pay-page min-h-dvh text-ink">
        <main className="pay-wrap mx-auto flex min-h-dvh w-full max-w-[460px] flex-col px-3 pb-3.5 pt-2.5">
          <section aria-label="Payment" className="pay-main-card my-auto w-full space-y-3 px-5 pb-4 pt-4">
          <PaymentBrandRow />
          <h1 className="flex items-center gap-3 pt-1 text-[28px] font-bold leading-[1.15] tracking-[-0.02em] text-ink">
            <span aria-hidden="true" className="pay-invalid-disc flex size-[38px] shrink-0 items-center justify-center rounded-full bg-ink/[0.05] text-lg font-bold text-ink">{'\u2715'}</span>
            Invalid payment link
          </h1>
          {/* Iter45: balanced wrap — the reason ended "address."
              alone on line two at 412. Wording unchanged. */}
          <p className="text-base leading-6 text-ink [text-wrap:balance]">{reason}</p>
          <p className="text-base leading-6 text-ink">
            Nothing was paid from this page. Don&apos;t send funds
            using this link.
          </p>
          {/* B-26: whatever the broken link still carries that
              the payer can quote back to the merchant. */}
          {(searchParams.get('ref') ?? '').trim() !== '' && (
            <p className="text-base leading-6 text-ink">
              Quote this reference:{' '}
              <bdi className="break-all font-mono font-semibold">
                {(searchParams.get('ref') ?? '').trim().slice(0, 64)}
              </bdi>
            </p>
          )}
          <SupportLine
            supportContact={(searchParams.get('support') ?? '').trim().slice(0, 200) || undefined}
          />
          {identityBlocked && (
            <p className="text-base leading-6 text-ink">
              If you have checked with the merchant that their key
              changed, you can forget the saved key for this
              merchant on this device and open the link again.{' '}
              <button
                type="button"
                className="font-semibold underline"
                onClick={() => {
                  forgetPaymentIdentityPins(searchParams);
                  window.location.reload();
                }}
              >
                Forget saved merchant key
              </button>
            </p>
          )}
          {!reason.includes('Ask the merchant for a new link') && (
            <p className="text-base leading-6 text-muted-foreground">
              Ask the merchant for a new link.
            </p>
          )}
          </section>
        </main>
      </div>
    );
  }
  // Keyed by the link itself: navigating in-app from one payment
  // link to another must start a fresh watcher. Without the key
  // the previous link's incoming transfers, verdicts and selected
  // token carried over and could read as this link's payment.
  const linkKey = searchParams.toString();
  if (parsed.kind === 'multi') {
    return <MultiPayerPage key={linkKey} params={parsed.params} sandbox={sandbox} signedKeyId={signedKeyId} />;
  }
  return <PayerPage key={linkKey} params={parsed.params} sandbox={sandbox} signedKeyId={signedKeyId} />;
}

function PayerPage({
  params,
  sandbox,
  signedKeyId,
}: {
  params: PaymentPageParams;
  sandbox: 'detected' | 'confirmed' | 'partial' | 'overpaid' | 'failed' | 'waiting' | null;
  signedKeyId?: string | null;
}) {
  const chain = params.chain;
  const config = chainConfig(chain);
  const decimals = paymentDecimals(params);
  const symbol = paymentSymbol(params);
  const expectedBaseUnits = paymentExpectedBaseUnits(params) ?? '0';

  // Ticking clock for status/expiry; no price feed is read on
  // this page (D4: no live-rate fiat estimate in the invoice).
  const [nowMs, setNowMs] = useState(() => Date.now());

  // --- Status watcher ---
  const [incoming, setIncoming] = useState<PaymentIncomingTx[]>([]);
  // B-01: the page is checking from the first paint — the QR is
  // withheld until the first check settles, so a reopened paid or
  // part-paid link never presents a live full-amount code first.
  const [checking, setChecking] = useState(true);
  const [firstCheckSettled, setFirstCheckSettled] = useState(false);
  const [watchError, setWatchError] = useState<string | null>(null);
  const [lastCheckedMs, setLastCheckedMs] = useState<number | null>(null);
  const [autoPolling, setAutoPolling] = useState(true);
  const [enriched, setEnriched] = useState<EnrichedTx | null>(null);
  // Deep Audit 2 (D-F17): the pay-to address wrapped mid-string and
  // left a 2-char orphan line — short form until tapped, full on tap
  // (the Add Token preview's pattern), Copy still copies the full
  // address. The full value stays in the DOM for screen readers.
  const [qrEnlarged, setQrEnlarged] = useState(false);
  const checkingRef = useRef(false);
  // A2: mirror of the last known incoming, read by a check whose
  // read fails — the known payment is kept, never blanked.
  const incomingRef = useRef<PaymentIncomingTx[]>([]);
  incomingRef.current = incoming;
  const budgetStartRef = useRef(Date.now());
  // B-02: mirror of the current status kind, read by the poll
  // interval to extend the budget while settling/part-paid.
  const statusKindRef = useRef<string>('pending');
  const balanceDetectedRef = useRef(false);
  // B-03: summary heading, focused when a transition unmounts the
  // element the payer was on (focus would otherwise drop to body).
  const statusHeadingRef = useRef<HTMLHeadingElement | null>(null);
  const prevStatusKindRef = useRef<string | null>(null);
  const hadFocusRef = useRef(false);
  useEffect(() => {
    const onFocusIn = () => { hadFocusRef.current = true; };
    document.addEventListener('focusin', onFocusIn);
    return () => document.removeEventListener('focusin', onFocusIn);
  }, []);
  // B2: the deep scan runs once per link — deepDoneRef marks it done
  // for this run, deepFoundRef holds the incoming transfers it found
  // so later shallow polls merge them in instead of re-scanning.
  const deepDoneRef = useRef(false);
  const deepFoundRef = useRef<AdapterTx[]>([]);
  // A25: a failed deep scan retries on later polls (bounded:
  // 4 attempts, backing off), instead of marking the run done
  // after one transient 429. Manual/tab-return checks retry now.
  const deepAttemptsRef = useRef(0);
  const deepRetryAtRef = useRef(0);
  const lastReturnCheckRef = useRef(0);
  // B-16: mirrors read after a manual check settles, so the
  // result line can say what the check found.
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
  // C-M07: policy verdicts by transaction hash. A `confirmed`
  // verdict is cached (the page stops polling at terminal states);
  // any other verdict is re-fetched on the next check while a
  // success state is at stake, so a payment progressing 3 → 6
  // confirmations flips to completed on the next poll instead of
  // sticking on a stale `included`.
  const [verdicts, setVerdicts] = useState<Map<string, PaymentPolicyVerdict>>(
    new Map(),
  );
  const verdictsRef = useRef(new Map<string, PaymentPolicyVerdict>());
  const paramsKey = `${params.chain}:${params.address}:${params.amount}:${params.tokenContract ?? ''}:${params.expiresAtMs}`;

  const checkNow = useCallback(async (forceVerdicts = false) => {
    if (checkingRef.current) return;
    checkingRef.current = true;
    setChecking(true);
    setWatchError(null);
    try {
      // Deep Audit 2 (D-F1): the legacy page ignored ?sandbox= — the
      // multi page's fixture, mirrored here: one incoming transfer
      // for the expected amount, already "confirmed" by the fixture
      // when sandbox=confirmed. No network calls at all.
      if (import.meta.env.DEV && sandbox !== null) {
        // Dev-only fixtures for every P0 state (preview screenshots).
        // P3: gated at the site too, so a production build
        // eliminates the fake-payment fixture entirely.
        const expected = BigInt(expectedBaseUnits);
        const fixture =
          sandbox === 'waiting'
            ? []
            : [
                {
                  hash: '0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90',
                  chain: params.chain,
                  tokenContract: params.tokenContract ?? null,
                  amountBaseUnits:
                    sandbox === 'partial'
                      ? ((expected * 6656n) / 10000n).toString()
                      : sandbox === 'overpaid'
                        ? ((expected * 110n) / 100n).toString()
                        : expectedBaseUnits,
                  status:
                    sandbox === 'confirmed' || sandbox === 'partial' || sandbox === 'overpaid'
                      ? ('confirmed' as const)
                      : sandbox === 'failed'
                        ? ('failed' as const)
                        : ('pending' as const),
                  confirmations: null,
                  blockHeight: null,
                  feeBaseUnits: null,
                  // Round13 P0 fixture: a real completing
                  // transfer carries an explorer URL; the
                  // fixture now does too, so paid+explorer
                  // height is measured, not assumed.
                  explorerUrl:
                    config.historyExplorerBase != null
                      ? `${config.historyExplorerBase.replace(/\/$/, '')}/tx/0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90`
                      : null,
                  timestamp: Date.now(),
                },
              ];
        setIncoming(fixture);
        // P3: derive fails closed without a verdict on chain-view
        // chains, sandbox included — the DEV fixture states its
        // verdict explicitly instead of bypassing the core.
        if (fixture.length > 0) {
          const verdict: PaymentPolicyVerdict =
            sandbox === 'confirmed' || sandbox === 'partial' || sandbox === 'overpaid'
              ? { state: 'confirmed', settlementEligible: true, confirmations: null, reason: 'sandbox fixture (dev only)' }
              : { state: 'seen', settlementEligible: false, confirmations: null, reason: 'sandbox fixture (dev only)' };
          verdictsRef.current.set(paymentTxHashKey(fixture[0]?.hash ?? ''), verdict);
          setVerdicts(new Map(verdictsRef.current));
        }
        setLastCheckedMs(Date.now());
        return;
      }
      await ensureAdapters();
      let nextIncoming: PaymentIncomingTx[] = [];
      // D2: stamped only when a history/balance read below returns
      // ok — a failed check leaves "Not checked yet" in place.
      let succeeded = false;
      // B2: the deep scan runs once per link, before the shallow
      // poll: it walks the history pages until the incoming transfers
      // cover the expected amount, so a payment to a busy/reused
      // address is found even when it sits below the 10-row window.
      // A failed scan still marks the run done (no 3 s retry
      // hammering) and falls through to the shallow poll below; a
      // successful scan answers this check on its own. Balance-watch
      // chains (SPL/Jetton/TRC-20) have no transfer history, so they
      // never scan.
      const useHistory =
        params.tokenContract === undefined ||
        CHAINS[params.chain].evmChainId !== null ||
        params.chain === 'starknet';
      let deepRanOk = false;
      if (
        useHistory &&
        !deepDoneRef.current &&
        Date.now() >= deepRetryAtRef.current &&
        expectedBaseUnits !== '0'
      ) {
        const deep =
          params.tokenContract !== undefined
            ? await getPaymentTokenHistory(
                params.chain,
                params.tokenContract,
                params.address,
                expectedBaseUnits,
              )
            : await getPaymentHistory(
                params.chain,
                params.address,
                expectedBaseUnits,
              );
        if (deep.status === 'ok') {
          deepDoneRef.current = true;
          deepFoundRef.current = deep.data;
          succeeded = true;
          deepRanOk = true;
          nextIncoming = withTransferIds(deep.data
            .filter((tx) => tx.direction === 'in')
            .map((tx) => adapterTxToIncoming(tx, params.chain, params.tokenContract)));
        } else {
          // A25: bounded retry with backoff on later polls; the
          // shallow poll below still answers this check.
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
        if (params.tokenContract !== undefined) {
          // Starknet token history rides the same path: its adapter
          // implements getTokenHistory over starknet_getEvents (the
          // EVM branch is the token-history branch, not an EVM-only
          // one — paymentTokenWatch('starknet') is 'history').
          if (CHAINS[params.chain].evmChainId !== null || params.chain === 'starknet') {
            const result = await getRecentTokenActivity(
              params.chain,
              params.tokenContract,
              params.address,
              10,
            );
            if (result.status !== 'ok') {
              setWatchError(result.reason);
            } else {
              succeeded = true;
              nextIncoming = withTransferIds(result.data
                .filter((tx) => tx.direction === 'in')
                .map((tx) => adapterTxToIncoming(tx, params.chain, params.tokenContract)));
            }
          } else {
            // SPL / Jetton / TRC-20: no token-transfer history exists,
            // so watch the token balance of the fresh address. The
            // address starts at zero, so any balance is this payment
            // detected — not confirmed: the row carries balance
            // provenance and a pending status, and the core never
            // completes a payment on it.
            const result = await fetchTokenBalance({
              chain: params.chain,
              contract: params.tokenContract,
              ownerAddress: params.address,
              decimals,
            });
            if (result.status !== 'ok') {
              setWatchError(result.reason);
            } else {
              succeeded = true;
              const peakKey = `${params.chain}|${params.tokenContract}|${params.address}`;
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
                    chain: params.chain,
                    tokenContract: params.tokenContract,
                    recipient: params.address,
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
          const result = await getRecentActivity(params.chain, params.address, 10);
          if (result.status !== 'ok') {
            setWatchError(result.reason);
          } else {
            succeeded = true;
            nextIncoming = withTransferIds(result.data
              .filter((tx) => tx.direction === 'in')
              .map((tx) => adapterTxToIncoming(tx, params.chain, params.tokenContract)));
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
                  adapterTxToIncoming(tx, params.chain, params.tokenContract),
                ),
            ),
          );
        }
      }
      // A2: only a successful read replaces the known incoming. A
      // transient failure (429, RPC blip) used to blank it, so a
      // Paid/Partial page reverted to Waiting and the full-amount
      // QR returned — an invitation to pay again. The watch error
      // below names the staleness instead of demoting the state.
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
      // any-depth `confirmed`. Only chains with a chain view are
      // fetched (BTC/EVM/TRX/TON); a failed fetch leaves the
      // verdict `unavailable`, which derive treats fail-closed
      // (settling) — never an adapter-status fall-back.
      const preliminary = derivePaymentStatus(params, nextIncoming, Date.now(), new Map(), consumedPaymentHashesFor(paymentInvoiceKey(params)));
      // A6: verdicts are fetched for counted partials and settling
      // payments too, not only at the full threshold — a reverted
      // partial was credited (Remaining understated, remainder QR
      // short) until the total happened to reach the threshold.
      if (
        preliminary.countedTxs.length > 0 &&
        preliminary.status !== 'pending'
      ) {
        // D3: with a completing transfer, verdicts are fetched for
        // the payment set only — up to and including it. A later
        // unrelated transfer to a reused address is not part of
        // this payment and must never veto completion. Before
        // completion every counted transfer is part of the payment.
        const paymentSet =
          preliminary.completingTx !== null
            ? paymentSetTxs(preliminary.countedTxs, preliminary.completingTx)
            : preliminary.countedTxs;
        const missing = paymentSet.filter((tx) => {
          if (tx.hash === '' || !supportsPaymentChainView(params.chain)) {
            return false;
          }
          if (forceVerdicts) return true;
          // A6: verdicts key by paymentTxHashKey — a 0x hash
          // returning in different casing must hit its verdict.
          const cached = verdictsRef.current.get(paymentTxHashKey(tx.hash));
          return cached === undefined || cached.state !== 'confirmed';
        });
        if (missing.length > 0) {
          const fetched = await Promise.all(
            missing.map(async (tx) => {
              const view = await fetchPaymentChainView(params.chain, tx.hash);
              return [
                paymentTxHashKey(tx.hash),
                assessPaymentTx(params.chain, tx, view),
              ] as const;
            }),
          );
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
      setWatchError(cause instanceof Error ? cause.message : 'Could not check the payment.');
    } finally {
      checkingRef.current = false;
      setChecking(false);
      setFirstCheckSettled(true);
    }
  }, [params.chain, params.tokenContract, params.address, decimals, expectedBaseUnits, sandbox]);

  const checkNowRef = useRef(checkNow);
  checkNowRef.current = checkNow;

  // Auto-poll: every 3 s (10 s on Starknet) for a 60 s budget, then pause for "Check again".
  useEffect(() => {
    if (!autoPolling) return undefined;
    budgetStartRef.current = Date.now();
    void checkNowRef.current();
    const id = setInterval(() => {
      if (document.hidden) return;
      // B-02: settling/part-paid keeps auto-checking past 60 s —
      // confirmation commonly takes longer, and the page promised
      // it updates itself.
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
    }, paymentPollIntervalMs(params.chain));
    return () => clearInterval(id);
    // paramsKey restarts the budget when the link changes.
  }, [autoPolling, paramsKey]);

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
  }, [firstCheckSettled, paramsKey]);

  const status: PaymentStatusResult = useMemo(
    // C-M07/P3: verdicts always supplied; derive fails closed on
    // chain-view chains until a settlement-eligible verdict lands.
    () => derivePaymentStatus(params, incoming, nowMs, verdicts, consumedPaymentHashesFor(paymentInvoiceKey(params))),
    [params, incoming, nowMs, verdicts],
  );
  statusKindRef.current = status.status;
  // A001: record the completing hash against this invoice so the
  // same transfer cannot complete a second invoice on this device.
  useEffect(() => {
    if (
      (status.status === 'completed' || status.status === 'overpaid') &&
      status.completingTx !== null &&
      status.completingTx.hash !== ''
    ) {
      markPaymentHashConsumed(status.completingTx.hash, paymentInvoiceKey(params));
    }
  }, [status.status, status.completingTx, params]);
  balanceDetectedRef.current = status.balanceDetected;
  // Prof iter5: paidLateObserved/receivedLate are clock-derived
  // when the transfer timestamp is unknown, so a payment this
  // session saw completed (or part-paid) BEFORE expiry gained
  // "First seen after expiry" the second the clock crossed.
  // Latch what was seen before expiry; only growth/completion
  // first observed after expiry keeps the late wording.
  const seenBeforeExpiryRef = useRef({ received: '0', completed: false });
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
  // B-03: when a transition unmounts the focused control (QR card
  // on pending/partial -> settling/completed/expired), focus drops
  // to body and the next Tab restarts from the top. Rescue it to
  // the summary heading — only when focus was actually lost, never
  // steal it from a control the payer is still on.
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
  // A6: a part payment still confirming — Remaining assumes it
  // confirms; say so beside the figures.
  const partialUnconfirmed =
    status.status === 'partial' &&
    status.countedTxs.some((tx) => {
      const verdict =
        tx.hash === '' ? undefined : verdicts.get(paymentTxHashKey(tx.hash));
      return verdict !== undefined && verdict.state !== 'unavailable'
        ? !verdict.settlementEligible
        : tx.status !== 'confirmed';
    });

  // Iter14: the enlarged QR must not reopen by itself — it
  // unmounts with the QR card on a status change, but the flag
  // stayed set, so a demotion back to partial (or a token
  // switch on the multi page) popped the dialog open unasked.
  useEffect(() => {
    if (status.status !== 'pending' && status.status !== 'partial') {
      setQrEnlarged(false);
    }
  }, [status.status]);

  // Terminal states stop auto-polling; the payer can still check again.
  // D4: a demotion out of terminal (a verdict demotion, or a late
  // partial payment after expiry) re-arms polling — the old effect
  // only ever stopped it, so polling died on the first detecting
  // check and never resumed. The 60 s budget path sets autoPolling
  // false without touching terminalStopRef, so "paused after 60 s"
  // stays paused until a manual "Check again".
  const isTerminal =
    status.status === 'completed' || status.status === 'expired' || status.status === 'overpaid';
  useEffect(() => {
    if (isTerminal) {
      terminalStopRef.current = true;
      setAutoPolling(false);
    } else if (terminalStopRef.current) {
      terminalStopRef.current = false;
      setAutoPolling(true);
    }
  }, [isTerminal]);

  // Batch 4: the QR amount is the amount still owed — after a
  // partial payment the code asks for the remainder only.
  // Canonical exact form, never the link's typed amount: a link
  // amount typed "1,000" or "00012500" must not reach the QR
  // payload, Copy amount or the QR aria label verbatim.
  const owedBaseUnits =
    status.status === 'partial' ? status.remainingBaseUnits : expectedBaseUnits;
  const owedHumanAmount = formatNativeAmount(owedBaseUnits, decimals);
  // A1: QR/Open/Copy carry the ungrouped machine form — "1,000.5"
  // is not a valid URI amount and wallets misread the comma.
  // Grouping stays in the displayed headline only.
  const owedMachineAmount = formatMachineAmount(owedBaseUnits, decimals);
  const paymentUri = useMemo(() => {
    const built = buildPaymentUri({
      chain,
      address: params.address,
      amount: owedMachineAmount,
      tokenContract: params.tokenContract,
      tokenDecimals: params.tokenContract !== undefined ? decimals : undefined,
      label: params.label,
      reference: params.reference,
    });
    if (built.ok) return { uri: built.uri, walletDeepLink: true };
    // TRON and Starknet have no payment-request URI standard: the QR
    // opens this app's Send screen with the payment prefilled instead.
    return {
      uri: buildBawaSendLink(window.location.origin, {
        chain,
        to: params.address,
        amount: owedMachineAmount,
        token: params.tokenContract,
      }),
      walletDeepLink: false,
    };
  }, [chain, params, owedMachineAmount]);

  // B2: a new link starts a fresh deep scan.
  useEffect(() => {
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    deepAttemptsRef.current = 0;
    deepRetryAtRef.current = 0;
    terminalStopRef.current = false;
  }, [paramsKey]);

  // Enrich the completing transfer with confirmations / block / fee.
  useEffect(() => {
    const hash = status.completingTx?.hash;
    if (hash === undefined || hash === '' || hash === '0xa1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90' || enriched?.hash === hash) return;
    let cancelled = false;
    void (async () => {
      try {
        const result = await lookupTransaction(params.chain, hash);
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
  }, [status.completingTx?.hash, enriched?.hash, params.chain]);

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
      // A25: returning from a wallet app checks at once instead
      // of waiting out a background-throttled poll interval.
      // Throttled, and never for a terminal state.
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
    // B-03: aria-disabled instead of disabled (below), so focus is
    // not dropped while checking — the guard lives here.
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
    // B-16: report the result — a no-change check used to leave
    // nothing visible, so the payer could not tell it had run.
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

  const expiresInMs =
    params.expiresAtMs === null ? null : params.expiresAtMs - nowMs;
  // R6 (Lane B): the balance watch covers sol/ton/trx token payments
  // only. Starknet tokens use token history (paymentTokenWatch is
  // 'history'), so a completed Starknet token payment HAS a hash and
  // must not show the "details aren't shown" note. (This page is
  // mainnet-only, so the devnet flag is false.)
  const isTokenBalanceWatch =
    params.tokenContract !== undefined && paymentTokenWatch(params.chain, false) === 'balance';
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
  // 1B-F36: the balance watch has no transaction hash, so the
  // completed state links the address itself instead.
  const addressExplorerUrl = isTokenBalanceWatch
    ? explorerAddressUrl(params.chain, params.address)
    : null;

  const breakdown = paymentBreakdownText({
    decimals,
    symbol,
    receivedBaseUnits: status.receivedBaseUnits,
    remainingBaseUnits: status.remainingBaseUnits,
    expectedBaseUnits,
  });
  const invoice = buildPaymentInvoice({
    id: params.id,
    label: params.label,
    reference: params.reference,
    merchantName: params.merchantName,
    amountDueText: `${formatNativeAmount(expectedBaseUnits, decimals)} ${symbol}`,
    amountDueHumanText: formatHumanPaymentAmount(params, expectedBaseUnits),
    // D4: never a live-rate fiat estimate in the invoice.
    fiatText: null,
    networkName: config.displayName,
    address: params.address,
    status: status.status,
    paidLate,
    paidLateObserved,
    balanceDetected: status.balanceDetected,
    withinTolerance: status.withinTolerance,
    toleranceShortText: status.withinTolerance
      ? `${formatNativeAmount(status.remainingBaseUnits, decimals)} ${symbol}`
      : null,
    statusAsOfMs: lastCheckedMs,
    failedCount: status.failedTxs.length,
    amountPaidText:
      status.receivedBaseUnits !== '0'
        ? `${formatNativeAmount(status.receivedBaseUnits, decimals)} ${symbol}`
        : null,
    // Item 24: an expired part-paid invoice still states what
    // never arrived, so copy/print match the summary.
    amountRemainingText:
      status.status === 'partial' ||
      (status.status === 'expired' && status.receivedBaseUnits !== '0')
        ? `${formatNativeAmount(status.remainingBaseUnits, decimals)} ${symbol}`
        : null,
    amountPaidHumanText:
      status.receivedBaseUnits !== '0'
        ? formatHumanPaymentAmount(params, status.receivedBaseUnits)
        : null,
    amountRemainingHumanText:
      status.status === 'partial' ||
      (status.status === 'expired' && status.receivedBaseUnits !== '0')
        ? formatHumanPaymentAmount(params, status.remainingBaseUnits)
        : null,
    // P3/A24: known-age links show their Date; unknown-age
    // legacy links show none rather than a synthetic parse time.
    createdAtMs: params.createdAtMs,
    expiresAtMs: params.expiresAtMs,
    paymentLink: typeof window === 'undefined' ? null : window.location.href,
    // B-01: no exact-pay URI in copy/print before the first check
    // settles either — the printed code must not invite a second
    // payment the page has not yet ruled out.
    paymentUri:
      firstCheckSettled &&
      (status.status === 'pending' || status.status === 'partial')
        ? paymentUri.uri
        : null,
    txHash: completingTx !== null && completingTx.hash !== '' ? completingTx.hash : null,
    explorerUrl,
    unverifiedTokenContract:
      params.tokenContract !== undefined && knownPaymentToken(params) === null
        ? params.tokenContract
        : null,
  });

  // Simplify port (2026-12-23): one card, design layout. Logic,
  // QR payload, polling and money maths above are unchanged; only
  // presentation moves. Payable: meta/amount/banner/warn/CTA left,
  // QR/address/expiry right on desktop, one column on phone.
  const payable = status.status === 'pending' || status.status === 'partial';
  const paidState = status.status === 'completed' || status.status === 'overpaid';
  const heroText =
    status.status === 'partial'
      ? breakdown.remainingText
      : groupExactAmountText(formatHumanPaymentAmount(params, expectedBaseUnits));
  const checkAgainFooter =
    payable && firstCheckSettled && (watchError !== null || !autoPolling);

  return (
    <div className={`pay-page min-h-dvh text-ink ${status.status === 'expired' ? 'pay-expired' : ''}`}>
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

          {payable && (
            <div className="pay-layout">
              <div className="pay-col-main">
                <div className="pay-area-meta">
                  <MerchantMetaLine merchantName={params.merchantName} label={params.label} reference={params.reference} signedKeyId={signedKeyId} />
                </div>
                <div className="pay-area-amount">
                  {status.status === 'partial' ? (
                    <>
                      <p className="text-[13px] font-semibold text-ink">Still to send</p>
                      <h1 className="mt-1 flex items-center gap-1.5 font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(heroText) }}>
                        <span className="min-w-0 whitespace-nowrap">{heroText}</span>
                        <AmountCopyChip value={owedMachineAmount} label="Copy amount" />
                      </h1>
                      <p className="mt-1.5 text-[13.5px] font-medium text-ink [font-variant-numeric:tabular-nums]">
                        {breakdown.paidText} of {breakdown.totalText} received
                      </p>
                      <div
                        role="progressbar"
                        aria-label="Share of the total received"
                        aria-valuemin={0}
                        aria-valuemax={100}
                        aria-valuenow={paymentProgressPercent(status.receivedBaseUnits, expectedBaseUnits)}
                        aria-valuetext={`${paymentProgressPercentText(status.receivedBaseUnits, expectedBaseUnits)}% received`}
                        className="pay-progress mt-2 h-[7px] overflow-hidden rounded-full bg-ink/10"
                      >
                        <div className="pay-progress-fill h-full rounded-full" style={{ width: `${paymentProgressPercent(status.receivedBaseUnits, expectedBaseUnits)}%` }} />
                      </div>
                      {partialUnconfirmed && (
                        <p className="mt-1.5 text-sm leading-5 text-ink">
                          Part payment detected — still confirming. Remaining assumes it confirms.
                        </p>
                      )}
                    </>
                  ) : (
                    <>
                      <p className="sr-only">Total</p>
                      <h1 className="mt-1 flex items-center gap-1.5 font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(heroText) }}>
                        <span className="min-w-0 whitespace-nowrap">{heroText}</span>
                        <AmountCopyChip value={owedMachineAmount} label="Copy amount" />
                      </h1>
                    </>
                  )}
                  <p className="mt-[5px] text-[13.5px] font-medium text-muted-foreground">
                    {config.displayName}
                    <span className="sr-only">. Paying with {tokenOnChainLabel(symbol, config.displayName)}</span>
                  </p>
                </div>
                <div className="pay-area-banner space-y-2.5 empty:hidden">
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
                  {!paymentUri.walletDeepLink && firstCheckSettled && (
                    <p className="pay-alert-neutral rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                      This code opens Bawa Send with the exact {status.status === 'partial' ? 'remaining ' : ''}amount filled in — {config.displayName} has no wallet payment code. To pay from your own wallet, copy the amount and address. Network fees are paid separately.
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
                    <div className="pay-area-cta">
                      <Button type="button" variant="primary" size="md" asChild className="pay-cta-pill min-h-[52px] w-full whitespace-nowrap px-4 text-base font-semibold">
                        <a
                          href={paymentUri.uri}
                          aria-label={`${paymentUri.walletDeepLink ? 'Open in wallet' : 'Open Bawa Send'}, pay ${groupExactAmountText(owedHumanAmount)} ${symbol}`}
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
                    <section aria-label="Payment QR code" className="pay-area-qr print:hidden">
                      <h2 className="sr-only">
                        {status.failedTxs.length > 0 ? 'Try again' : status.status === 'partial' ? 'Still to send' : paymentUri.walletDeepLink ? 'Scan to pay' : 'Scan to open Bawa Send'}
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
                                    ? `Pay ${owedHumanAmount} ${symbol} on ${config.displayName} to ${params.address}`
                                    : `Open Bawa Send to pay ${owedHumanAmount} ${symbol} on ${config.displayName}`
                                }
                                aria-label={
                                  paymentUri.walletDeepLink
                                    ? `QR code to pay ${owedHumanAmount} ${symbol} on ${config.displayName}`
                                    : `QR code to open Bawa Send with ${owedHumanAmount} ${symbol} on ${config.displayName} filled in`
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
                          title={`Pay ${owedHumanAmount} ${symbol} on ${config.displayName}`}
                          caption={`${status.status === 'partial' ? 'Still to send ' : 'Send exactly '}${groupExactAmountText(owedHumanAmount)} ${symbol} on ${config.displayName} only`}
                          onClose={() => setQrEnlarged(false)}
                        />
                      )}
                    </section>
                    <div className="pay-area-addr">
                      <AddressCopyPill address={params.address} shortAddress={shortAddress(params.address)} />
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
          )}

          {status.status === 'settling' && (
            <div className="pay-terminal-col pay-settling-col space-y-3.5 pt-3.5">
              <MerchantMetaLine merchantName={params.merchantName} label={params.label} reference={params.reference} signedKeyId={signedKeyId} />
              <div>
                <h1 className="flex items-center gap-1.5 font-bold leading-[1.08] tracking-[-0.03em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(heroText) }}>
                  <span className="min-w-0 whitespace-nowrap">{heroText}</span>
                </h1>
                <p className="mt-[5px] text-[13.5px] font-medium text-muted-foreground">{config.displayName}</p>
              </div>
              <PaymentFailedBanner count={status.failedTxs.length} status={status.status} />
              <p className="pay-alert-neutral flex items-start gap-[9px] rounded-[14px] px-[13px] py-[9px] text-[13px] leading-[1.45] text-ink">
                <span aria-hidden="true" className="mt-px grid size-[19px] shrink-0 place-items-center rounded-full bg-ink text-xs font-bold text-paper">i</span>
                <span>
                  <strong className="font-semibold">Payment detected.</strong>{' '}
                  {formatNativeAmount(status.receivedBaseUnits, decimals)}{' '}
                  {tokenOnChainLabel(symbol, config.displayName)}{' '}
                  {status.balanceDetected ? (
                    <>
                      was detected from the address balance. This page
                      cannot confirm it — the merchant must verify it
                      on-chain before fulfilling. Don&apos;t resend.
                      {addressExplorerUrl !== null && (
                        <>
                          {' '}Check the address on the{' '}
                          <a href={addressExplorerUrl} target="_blank" rel="noreferrer" className="underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4">
                            explorer
                            <span className="sr-only"> (opens in a new tab)</span>
                          </a>
                          .
                        </>
                      )}
                    </>
                  ) : (
                    <>counts once confirmed — don&apos;t resend yet.</>
                  )}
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

          {paidState && (
            <div className="pay-terminal-col pay-paid-col pt-[26px]">
              <div className="flex flex-col items-center gap-3.5 text-center">
                <span aria-hidden="true" className="grid size-14 place-items-center rounded-full bg-success-surface text-[26px] font-bold text-success-text">{'\u2713'}</span>
                <h1 className="font-bold leading-[1.15] tracking-[-0.02em] text-ink [font-variant-numeric:tabular-nums]" style={{ ...payHeroFontSize(`Paid ${groupExactAmountText(formatNativeAmount(status.receivedBaseUnits, decimals))} ${symbol}`, 32, 72) }}>
                  Paid {groupExactAmountText(formatNativeAmount(status.receivedBaseUnits, decimals))} {symbol}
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
                    ? ` ${formatConfirmations(params.chain, enriched.confirmations)}.`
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
                  {formatHumanPaymentAmount(params, status.receivedBaseUnits)} arrived
                  — over the {formatHumanPaymentAmount(params, expectedBaseUnits)} requested,
                  over by{' '}
                  {formatNativeAmount(
                    (BigInt(status.receivedBaseUnits) - BigInt(expectedBaseUnits)).toString(),
                    decimals,
                  )}{' '}
                  {symbol}. Contact the merchant. Don&apos;t send more.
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
                <InvoiceCard invoice={invoice} summaryOnly />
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
              <p className="text-[15px] leading-[1.55] text-ink [text-wrap:balance]">
                {lastCheckedMs === null ? (
                  watchError !== null
                    ? 'This link has expired, and the payment status could not be checked yet. Use Check again — if you already paid, don’t pay again.'
                    : 'This link has expired. Checking whether a payment arrived…'
                ) : (
                  <>
                    {status.receivedBaseUnits !== '0'
                      ? receivedLate
                        ? `${formatHumanPaymentAmount(params, status.receivedBaseUnits)} of ${formatHumanPaymentAmount(params, expectedBaseUnits)} arrived, including after expiry. `
                        : `${formatHumanPaymentAmount(params, status.receivedBaseUnits)} of ${formatHumanPaymentAmount(params, expectedBaseUnits)} arrived before expiry. `
                      : 'No payment was detected before this link expired. '}
                    {status.receivedBaseUnits !== '0'
                      ? `Still short ${formatNativeAmount(status.remainingBaseUnits, decimals)} ${symbol}. `
                      : ''}
                    Don&apos;t pay this link — ask the merchant for a new link. If you already paid, check your transaction below.
                  </>
                )}
              </p>
              <PaymentFailedBanner count={status.failedTxs.length} status={status.status} />
              <div className="flex flex-wrap items-center gap-x-4">
                <PaymentTxIdHelp
                  compact
                  chainName={config.displayName}
                  chainFamily={config.evmChainId !== null ? 'evm' : 'non-evm'}
                  explorerTxBase={config.historyExplorerBase ?? null}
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
              <InvoiceCard invoice={invoice} summaryOnly />
            </div>
          )}

          {(payable || status.status === 'settling') && (
            <div className="pay-footlinks mt-2 flex flex-wrap items-center gap-x-2 border-t border-ink/[0.13] pt-0.5">
              {payable ? (
                <PaymentTxIdHelp
                  compact
                  chainName={config.displayName}
                  chainFamily={config.evmChainId !== null ? 'evm' : 'non-evm'}
                  explorerTxBase={config.historyExplorerBase ?? null}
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
                <InvoiceCard invoice={invoice} summaryOnly />
              </div>
            </div>
          )}
          {payable && !autoPolling && firstCheckSettled && watchError === null && (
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
          <PaymentStepper status={status.status} receivedPartial={status.receivedBaseUnits !== '0'} tone="light" failedAttempt={status.failedTxs.length > 0} paidLate={paidLate} paidLateObserved={paidLateObserved} balanceDetected={status.balanceDetected} />
        </section>
      </main>
    </div>
  );
}
