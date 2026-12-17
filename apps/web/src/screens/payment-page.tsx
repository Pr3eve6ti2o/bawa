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
// TRC-20 tokens watch the confirmed token balance instead — history
// has no token-transfer list for those chains, so no transaction hash
// is shown there, only the confirmed balance. A success state is
// never shown before on-chain confirmation: `settling` means a
// payment was seen but is unconfirmed; `completed` means confirmed.
//
// The page never holds funds and never converts or settles anything:
// "Payments go directly to the merchant's wallet. Bawa never holds
// funds." Amounts show human + atomic form (the OKX rule), with a
// live fiat equivalent when the price feed answers — "Price
// unavailable" when it does not, never a guessed figure.
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import { QrFrame } from './qr-frame';
import { CHAINS, chainConfig } from '../wallet/chains';
import { paymentTokenWatch } from '../wallet/payment-chains';
import { CHAIN_DECIMALS, formatNativeAmount } from '../wallet/chain-amount-format';
import { fiatMinorUnitsForUsdPrice, formatFiatUSD } from '../wallet/money';
import {
  isFreshQuote,
  usePrices,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import { DEFAULT_TOKENS, shortContract, tokenKey, type TokenRecord } from '../wallet/tokens';
import { sameContract } from '../wallet/identity';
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
  PAYMENT_POLL_BUDGET_MS,
  buildPaymentInvoice,
  derivePaymentStatus,
  explorerAddressUrl,
  formatConfirmations,
  formatLastChecked,
  formatPaymentAmount,
  formatPaymentCountdown,
  incomingTxMergeKey,
  isPaymentWatchUnavailable,
  parsePaymentPageLinkKind,
  paymentDecimals,
  paymentExpectedBaseUnits,
  paymentPollIntervalMs,
  paymentSetTxs,
  paymentSymbol,
  type PaymentIncomingTx,
  type PaymentPageParams,
  type PaymentStatusResult,
} from '../wallet/payment-pages';
import { MultiPayerPage } from './payment-page-multi';
import {
  InvoiceCard,
  MerchantHeader,
  ReturnToMerchant,
  SupportLine,
} from './payment-invoice';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { Alert, AlertDescription } from '../ui/components/alert';
import {
  assessPaymentTx,
  fetchPaymentChainView,
  supportsPaymentChainView,
  type PaymentPolicyVerdict,
} from '../wallet/payment-confirmation';

function truncateHash(hash: string): string {
  if (hash.length <= 20) return hash;
  return `${hash.slice(0, 10)}…${hash.slice(-8)}`;
}

// 1B-F36: explorerAddressUrl lives in payment-pages.ts now (both
// payer pages use it); re-exported here so existing imports keep working.
export { explorerAddressUrl };

/** Token record for the price feed: the verified default when the contract is known, else the link's own symbol/decimals (price may still resolve via DexScreener/TonAPI; otherwise "Unavailable"). */
function tokenRecordFor(params: PaymentPageParams): TokenRecord | null {
  if (params.tokenContract === undefined) return null;
  const known = DEFAULT_TOKENS.find(
    (token) =>
      token.chain === params.chain &&
      params.tokenContract !== undefined &&
      sameContract(token.chain, token.contract, params.tokenContract),
  );
  if (known !== undefined) return known;
  return {
    chain: params.chain,
    contract: params.tokenContract,
    name: params.tokenSymbol ?? params.tokenContract,
    symbol: params.tokenSymbol ?? '',
    decimals: params.tokenDecimals ?? paymentDecimals(params),
    coingeckoId: null,
    addedAtMs: 0,
  };
}

function adapterTxToIncoming(tx: AdapterTx): PaymentIncomingTx {
  return {
    hash: tx.hash,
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
  // S6-07: the sandbox param is dev-only — a fake payment for the
  // E2E test. import.meta.env.DEV is false in production builds, so
  // a ?sandbox= link can never fake a payment on the live site.
  const sandbox = useMemo(() => {
    if (!import.meta.env.DEV) return null;
    const value = searchParams.get('sandbox');
    return value === 'detected' || value === 'confirmed' ? value : null;
  }, [searchParams]);

  // Iter21: /pay lives outside the app layout, so the per-route
  // title effect never runs here — tabs, history and share sheets
  // kept the generic (or previous screen's) title on the page a
  // payer is asked to trust.
  useEffect(() => {
    document.title = parsed.ok
      ? 'Pay — Bawa Web Wallet'
      : 'Invalid payment link — Bawa Web Wallet';
  }, [parsed.ok]);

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

  if (!parsed.ok) {
    return (
      <div className="min-h-dvh bg-paper text-ink">
        <main className="mx-auto w-full max-w-[480px] space-y-6 px-4 py-8">
          <p className="text-sm font-semibold text-ink">Bawa</p>
          <h1 className="text-2xl font-semibold text-ink">
            Invalid payment link
          </h1>
          <p className="text-base leading-6 text-ink">{parsed.reason}</p>
          <p className="text-base leading-6 text-muted-foreground">
            Ask the merchant for a new link.
          </p>
          <p>
            <Link to="/" className="inline-flex min-h-11 items-center text-base font-semibold text-link underline">
              Open Bawa
            </Link>
          </p>
        </main>
      </div>
    );
  }
  if (parsed.kind === 'multi') {
    return <MultiPayerPage params={parsed.params} sandbox={sandbox} />;
  }
  return <PayerPage params={parsed.params} sandbox={sandbox} />;
}

function PayerPage({
  params,
  sandbox,
}: {
  params: PaymentPageParams;
  sandbox: 'detected' | 'confirmed' | null;
}) {
  const chain = params.chain;
  const config = chainConfig(chain);
  const decimals = paymentDecimals(params);
  const symbol = paymentSymbol(params);
  const expectedBaseUnits = paymentExpectedBaseUnits(params) ?? '0';

  // --- Fiat equivalent (public price feeds; no vault) ---
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  const tokenRecord = useMemo(() => tokenRecordFor(params), [params]);
  const { state: tokenPricesState, refresh: refreshTokenPrices } = useTokenPrices(
    tokenRecord === null ? [] : [tokenRecord],
  );
  useEffect(() => {
    if (pricesState.status === 'idle') refreshPrices();
  }, [pricesState.status, refreshPrices]);
  useEffect(() => {
    if (tokenPricesState.status === 'idle') refreshTokenPrices();
  }, [tokenPricesState.status, refreshTokenPrices]);
  const priceEntry: PriceEntry | undefined =
    tokenRecord !== null
      ? tokenPricesState.entries[tokenKey(tokenRecord.chain, tokenRecord.contract)]
      : pricesState.entries[chain];
  const fiatText = useMemo(() => {
    if (priceEntry === undefined || priceEntry.status !== 'fresh') return null;
    if (!isFreshQuote(priceEntry.quote, Date.now())) return null;
    // L-28: fiatMinorUnitsForUsdPrice returns null for an unpriceable (too large)
    // value instead of throwing — no try/catch needed here any more.
    const minorUnits = fiatMinorUnitsForUsdPrice(
      expectedBaseUnits,
      decimals,
      priceEntry.quote.usdPrice,
    );
    if (minorUnits === null) return null;
    return `≈ ${formatFiatUSD(minorUnits)}`;
  }, [priceEntry, expectedBaseUnits, decimals]);

  // --- Status watcher ---
  const [incoming, setIncoming] = useState<PaymentIncomingTx[]>([]);
  const [checking, setChecking] = useState(false);
  const [watchError, setWatchError] = useState<string | null>(null);
  const [lastCheckedMs, setLastCheckedMs] = useState<number | null>(null);
  const [autoPolling, setAutoPolling] = useState(true);
  const [enriched, setEnriched] = useState<EnrichedTx | null>(null);
  const [nowMs, setNowMs] = useState(() => Date.now());
  // Deep Audit 2 (D-F17): the pay-to address wrapped mid-string and
  // left a 2-char orphan line — short form until tapped, full on tap
  // (the Add Token preview's pattern), Copy still copies the full
  // address. The full value stays in the DOM for screen readers.
  const [addressExpanded, setAddressExpanded] = useState(false);
  const checkingRef = useRef(false);
  const budgetStartRef = useRef(Date.now());
  // B2: the deep scan runs once per link — deepDoneRef marks it done
  // for this run, deepFoundRef holds the incoming transfers it found
  // so later shallow polls merge them in instead of re-scanning.
  const deepDoneRef = useRef(false);
  const deepFoundRef = useRef<AdapterTx[]>([]);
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
      if (sandbox !== null) {
        setIncoming([
          {
            hash: sandbox === 'confirmed' ? 'sandbox-confirmed' : 'sandbox-detected',
            amountBaseUnits: expectedBaseUnits,
            status: sandbox === 'confirmed' ? 'confirmed' : 'pending',
            confirmations: null,
            blockHeight: null,
            feeBaseUnits: null,
            explorerUrl: null,
            timestamp: null,
          },
        ]);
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
      if (useHistory && !deepDoneRef.current && expectedBaseUnits !== '0') {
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
        deepDoneRef.current = true;
        if (deep.status === 'ok') {
          deepFoundRef.current = deep.data;
          succeeded = true;
          deepRanOk = true;
          nextIncoming = deep.data
            .filter((tx) => tx.direction === 'in')
            .map(adapterTxToIncoming);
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
              nextIncoming = result.data
                .filter((tx) => tx.direction === 'in')
                .map(adapterTxToIncoming);
            }
          } else {
            // SPL / Jetton / TRC-20: no token-transfer history exists,
            // so watch the confirmed token balance of the fresh address.
            // The address starts at zero, so any balance is this payment.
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
              if (
                result.data.valueBaseUnits !== '0' &&
                /^\d+$/.test(result.data.valueBaseUnits)
              ) {
                nextIncoming = [
                  {
                    hash: '',
                    amountBaseUnits: result.data.valueBaseUnits,
                    status: 'confirmed',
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
            nextIncoming = result.data
              .filter((tx) => tx.direction === 'in')
              .map(adapterTxToIncoming);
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
          const byKey = new Map<string, PaymentIncomingTx>();
          for (const tx of nextIncoming) byKey.set(incomingTxMergeKey(tx), tx);
          for (const found of deepFoundRef.current) {
            const incoming = adapterTxToIncoming(found);
            if (!byKey.has(incomingTxMergeKey(incoming))) {
              byKey.set(incomingTxMergeKey(incoming), incoming);
            }
          }
          nextIncoming = [...byKey.values()];
        }
      }
      setIncoming(nextIncoming);
      // S6-04: "Last checked" moves ONLY on a successful check. The
      // old code set it at the end of the try, so a failed check
      // still stamped a fresh time — the page claimed it had just
      // checked when the check had just failed.
      if (succeeded) setLastCheckedMs(Date.now());
      // C-M07: when the amount has been reached, a success state is
      // at stake — fetch the policy verdict for every counted
      // transfer that needs one, so the pinned policy (BTC 6 /
      // ETH finalised + 12) rules instead of the adapter's
      // any-depth `confirmed`. Only chains with a chain view are
      // fetched (BTC + EVM); TRX/TON keep the adapter status as
      // the documented fallback, and a failed fetch leaves that
      // transfer's verdict `unavailable` the same way.
      const preliminary = derivePaymentStatus(params, nextIncoming, Date.now());
      if (preliminary.status === 'completed' || preliminary.status === 'overpaid') {
        // D3: verdicts are fetched for the payment set only — the
        // transfers up to and including the completing one. A later
        // unrelated transfer to a reused address is not part of this
        // payment and must never veto completion (see paymentSetTxs).
        const paymentSet = paymentSetTxs(preliminary.countedTxs, preliminary.completingTx);
        const missing = paymentSet.filter((tx) => {
          if (tx.hash === '' || !supportsPaymentChainView(params.chain)) {
            return false;
          }
          if (forceVerdicts) return true;
          const cached = verdictsRef.current.get(tx.hash);
          return cached === undefined || cached.state !== 'confirmed';
        });
        if (missing.length > 0) {
          const fetched = await Promise.all(
            missing.map(async (tx) => {
              const view = await fetchPaymentChainView(params.chain, tx.hash);
              return [tx.hash, assessPaymentTx(params.chain, tx, view)] as const;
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
      if (Date.now() - budgetStartRef.current >= PAYMENT_POLL_BUDGET_MS) {
        setAutoPolling(false);
        return;
      }
      void checkNowRef.current();
    }, paymentPollIntervalMs(params.chain));
    return () => clearInterval(id);
    // paramsKey restarts the budget when the link changes.
  }, [autoPolling, paramsKey]);

  const status: PaymentStatusResult = useMemo(
    // C-M07: the policy verdicts rule when present; without them the
    // adapter status is the fallback (see derivePaymentStatus).
    () => derivePaymentStatus(params, incoming, nowMs, verdicts),
    [params, incoming, nowMs, verdicts],
  );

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
  const owedHumanAmount =
    status.status === 'partial'
      ? formatNativeAmount(status.remainingBaseUnits, decimals)
      : params.amount;
  const paymentUri = useMemo(() => {
    const built = buildPaymentUri({
      chain,
      address: params.address,
      amount: owedHumanAmount,
      tokenContract: params.tokenContract,
      tokenDecimals: params.tokenDecimals,
      label: params.label,
    });
    if (built.ok) return { uri: built.uri, walletDeepLink: true };
    // TRON and Starknet have no payment-request URI standard: the QR
    // opens this app's Send screen with the payment prefilled instead.
    return {
      uri: buildBawaSendLink(window.location.origin, {
        chain,
        to: params.address,
        amount: owedHumanAmount,
        token: params.tokenContract,
      }),
      walletDeepLink: false,
    };
  }, [chain, params, owedHumanAmount]);

  // B2: a new link starts a fresh deep scan.
  useEffect(() => {
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    terminalStopRef.current = false;
  }, [paramsKey]);

  // Enrich the completing transfer with confirmations / block / fee.
  useEffect(() => {
    const hash = status.completingTx?.hash;
    if (hash === undefined || hash === '' || hash.startsWith('sandbox-') || enriched?.hash === hash) return;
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
      if (!document.hidden) setNowMs(Date.now());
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
    budgetStartRef.current = Date.now();
    setAutoPolling(true);
    // B2: a manual check re-runs the deep scan, so a payment that
    // landed after the first scan is found on the wider window too.
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    // C-M07: a manual check re-fetches every verdict, including
    // cached `confirmed` ones, so a reorg after settlement is not
    // hidden by the cache.
    void checkNowRef.current(true);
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
    completingTx !== null ? verdicts.get(completingTx.hash) : undefined;
  const confirmationsOnlyReason =
    completingVerdict?.finalitySource === 'confirmations-only'
      ? completingVerdict.reason
      : null;
  const explorerUrl = enriched?.explorerUrl ?? completingTx?.explorerUrl ?? null;
  // 1B-F36: the balance watch has no transaction hash, so the
  // completed state links the address itself instead.
  const addressExplorerUrl = isTokenBalanceWatch
    ? explorerAddressUrl(params.chain, params.address)
    : null;

  const invoice = buildPaymentInvoice({
    id: params.id,
    label: params.label,
    reference: params.reference,
    merchantName: params.merchantName,
    amountDueText: `${params.amount} ${symbol}`,
    fiatText,
    networkName: config.displayName,
    address: params.address,
    status: status.status,
    paidLate: status.paidLate,
    amountPaidText:
      status.receivedBaseUnits !== '0'
        ? `${formatNativeAmount(status.receivedBaseUnits, decimals)} ${symbol}`
        : null,
    amountRemainingText:
      status.status === 'partial'
        ? `${formatNativeAmount(status.remainingBaseUnits, decimals)} ${symbol}`
        : null,
    createdAtMs: params.createdAtMs,
    paymentLink: typeof window === 'undefined' ? null : window.location.href,
    txHash: completingTx !== null && completingTx.hash !== '' ? completingTx.hash : null,
    explorerUrl,
  });

  return (
    <div className="min-h-dvh bg-paper text-ink">
      {/* Batch 4 remake: summary left, payment right on desktop;
          mobile stacks summary, pay, invoice. */}
      <main className="mx-auto grid w-full max-w-[1040px] gap-6 px-4 py-8 lg:grid-cols-[minmax(0,42%)_minmax(0,1fr)] lg:items-start">
        <div className="space-y-6 lg:col-start-1 lg:row-start-1">
          <MerchantHeader merchantName={params.merchantName} />
          <section aria-labelledby="pay-label-heading" className="space-y-2">
            <h1 id="pay-label-heading" className="text-2xl font-semibold text-ink">
              {params.label}
            </h1>
            {params.reference !== undefined && (
              <p className="text-sm text-muted-foreground">
                Reference {params.reference}
              </p>
            )}
            <p className="text-4xl font-bold tracking-tight text-ink">
              {params.amount} {symbol}
            </p>
            {fiatText !== null && (
              <p className="text-base text-muted-foreground">{fiatText}</p>
            )}
            <p className="text-base text-ink">
              Paying with {symbol} on {config.displayName}
            </p>
          </section>
        </div>

        <div className="space-y-6 lg:col-start-2 lg:row-span-2 lg:row-start-1">
        {/* The QR + address are shown only while a payment is still
            wanted (pending / partial). Once the page is final — a
            payment seen (settling), confirmed (completed), overpaid,
            or expired — the code and address come down: Cryptomus
            finalises a paid or expired invoice the same way, and
            leaving a scannable QR above "do not send more" invites
            exactly the payment the status forbids. The watcher keeps
            running, so if a settling payment drops out of history the
            page returns to pending and the QR comes back. Batch 4:
            exact amount + copy beside the QR, network repeated,
            open-in-wallet for the same-phone payer. */}
        {(status.status === 'pending' || status.status === 'partial') && (
          <section
            aria-label="Payment QR code"
            className="space-y-3 print:hidden"
          >
            <div className="flex flex-wrap items-center gap-2">
              <p className="text-2xl font-bold tracking-tight text-ink">
                Send exactly {owedHumanAmount} {symbol}
              </p>
              <CopyButton value={owedHumanAmount} label="Copy amount" copyLabel="Copy amount" />
            </div>
            <p className="text-base text-ink">
              on {config.displayName}. Network fee is paid separately by your wallet.
            </p>
            <div className="flex justify-center py-4">
              <QrFrame>
              <QRCodeSVG
                value={paymentUri.uri}
                size={200}
                marginSize={4}
                level="Q"
                fgColor="#2B2B2B"
                bgColor="#FFFDF7"
                title={`Pay ${owedHumanAmount} ${symbol} on ${config.displayName} to ${params.address}`}
                aria-label={`QR code to pay ${owedHumanAmount} ${symbol} on ${config.displayName}`}
              />
              </QrFrame>
            </div>
            <p className="text-center text-sm text-muted-foreground">
              {symbol} · {config.displayName}
            </p>
            <div className="space-y-2">
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setAddressExpanded((current) => !current)}
                  aria-expanded={addressExpanded}
                  className={
                    addressExpanded
                      ? 'min-w-0 flex-1 break-all text-left font-mono text-sm text-ink'
                      : 'min-w-0 flex-1 truncate text-left font-mono text-sm text-ink'
                  }
                >
                  {addressExpanded ? params.address : shortContract(params.address)}
                  <span className="sr-only">
                    {addressExpanded ? ' — show short address' : ' — show full address'}
                  </span>
                </button>
                {!addressExpanded ? (
                  <span className="sr-only bawa-print-full font-mono text-sm">{params.address}</span>
                ) : null}
                <CopyButton value={params.address} label="Copy address" />
              </div>
            </div>
            {paymentUri.walletDeepLink && (
              <div>
                <Button type="button" variant="primary" asChild>
                  <a href={paymentUri.uri}>Open in wallet</a>
                </Button>
              </div>
            )}
          </section>
        )}

        <Alert>
          <AlertDescription>
{config.displayName} only — other networks can lose funds.
          </AlertDescription>
        </Alert>

        <section
          aria-labelledby="pay-status-heading"
          aria-live="polite"
          className="space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <h2 id="pay-status-heading" className="flex items-center gap-2 text-base font-semibold text-ink">
            {status.status === 'pending' && 'Waiting for payment'}
            {status.status === 'partial' && 'Partial payment'}
            {status.status === 'settling' && 'Detected — confirming'}
            {status.status === 'completed' && 'Payment received'}
            {status.status === 'expired' && 'Expired'}
            {status.status === 'overpaid' && 'Overpaid'}
          </h2>

          {status.status === 'pending' && (
            <p className="text-base leading-6 text-ink">
              Waiting for payment — this page updates itself.
            </p>
          )}
          {status.status === 'partial' && (
            <p className="text-base leading-6 text-ink">
              {formatNativeAmount(status.receivedBaseUnits, decimals)} of {params.amount}{' '}
              {symbol} received. Send remaining{' '}
              {formatPaymentAmount(params, status.remainingBaseUnits)} to the same address.
            </p>
          )}
          {status.status === 'settling' && (
            <p className="text-base leading-6 text-ink">
              Seen on {config.displayName}. Counts once confirmed — don&apos;t resend.
            </p>
          )}
          {status.status === 'completed' && (
            <p className="text-base leading-6 text-ink">
              Confirmed on-chain. Do not send more to this address.
              {status.paidLate &&
                ' Payment received after expiry — the merchant must confirm.'}
              {status.withinTolerance &&
                ' Counted as paid in full within the merchant tolerance.'}
              {isTokenBalanceWatch && (
                <>
                  {' '}
                  Check the address on the{' '}
                  {addressExplorerUrl !== null ? (
                    <a
                      href={addressExplorerUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4"
                    >
                      explorer
                    {/* Iter65: a new-tab link did not say so. */}
                    <span className="sr-only"> (opens in a new tab)</span>
                    </a>
                  ) : (
                    'explorer'
                  )}
                  .
                </>
              )}
            </p>
          )}
          {status.status === 'expired' && (
            <p className="text-base leading-6 text-ink">
              {status.receivedBaseUnits !== '0'
                ? `${formatNativeAmount(status.receivedBaseUnits, decimals)} of ${params.amount} ${symbol} arrived before expiry. `
                : 'No payment arrived. '}
              Ask the merchant for a new link. Don&apos;t send more unless they confirm.
            </p>
          )}
          {status.status === 'overpaid' && (
            <p className="text-base leading-6 text-ink">
              {formatNativeAmount(status.receivedBaseUnits, decimals)} {symbol} arrived
              — over the {params.amount} {symbol} requested. Contact the merchant.
              Don&apos;t send more.
            </p>
          )}
          {(status.status === 'partial' ||
            status.status === 'expired' ||
            status.status === 'overpaid') && (
            <SupportLine supportContact={params.supportContact} />
          )}
          {(status.status === 'completed' || status.status === 'overpaid') && (
            <ReturnToMerchant
              redirectUrl={params.redirectUrl}
              id={params.id}
              reference={params.reference}
              txHash={completingTx !== null && completingTx.hash !== '' ? completingTx.hash : null}
            />
          )}

          {confirmationsOnlyReason !== null &&
            (status.status === 'settling' ||
              status.status === 'completed' ||
              status.status === 'overpaid') && (
              <p className="text-sm leading-6 text-muted-foreground">
                {confirmationsOnlyReason}
              </p>
            )}

          {completingTx !== null && completingTx.hash !== '' && (
            <dl className="space-y-1 text-sm">
              <div className="flex items-baseline justify-between gap-4">
                <dt className="text-muted-foreground">Transaction</dt>
                <dd className="min-w-0 break-all font-mono text-ink">
                  {explorerUrl !== null ? (
                    <a
                      href={explorerUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex min-h-11 items-center underline"
                    >
                      <span className="sr-only">View transaction on explorer: </span>
                      {truncateHash(completingTx.hash)}
                    <span className="sr-only"> (opens in a new tab)</span>
                    </a>
                  ) : (
                    truncateHash(completingTx.hash)
                  )}
                </dd>
              </div>
              {enriched?.confirmations !== null && enriched?.confirmations !== undefined && (
                <div className="flex items-baseline justify-between gap-4">
                  <dt className="text-muted-foreground">Confirmations</dt>
                  <dd className="text-ink">
                    {formatConfirmations(params.chain, enriched.confirmations)}
                  </dd>
                </div>
              )}
              {enriched?.blockHeight !== null && enriched?.blockHeight !== undefined && (
                <div className="flex items-baseline justify-between gap-4">
                  <dt className="text-muted-foreground">Block</dt>
                  <dd className="text-ink">
                    {Number.isFinite(enriched.blockHeight) && enriched.blockHeight >= 0 ? Math.floor(enriched.blockHeight).toLocaleString('en-GB') : 'Unknown'}
                  </dd>
                </div>
              )}
              {enriched?.feeBaseUnits !== null && enriched?.feeBaseUnits !== undefined && (
                <div className="flex items-baseline justify-between gap-4">
                  <dt className="text-muted-foreground">Fee</dt>
                  <dd className="text-ink">
                    {formatNativeAmount(enriched.feeBaseUnits, CHAIN_DECIMALS[params.chain])}{' '}
                    {config.symbol}
                  </dd>
                </div>
              )}
            </dl>
          )}

          {!isTerminal && expiresInMs !== null && (
            <p className="text-base leading-6 text-ink">
              Expires in {formatPaymentCountdown(expiresInMs)}
            </p>
          )}
          {(!autoPolling || watchError !== null) && !isTerminal && (
            <p className="text-sm text-muted-foreground">
              {formatLastChecked(lastCheckedMs, nowMs)}
              {!autoPolling && ' · Paused'}
            </p>
          )}
          {watchError !== null && (
            <p role="alert" className="text-base text-destructive">
              {/* 1B-F35: the raw adapter reason (e.g. "HTTP 429") never
                  reaches the user — the watch reads recent activity,
                  so it maps through the history kind. S6-04: the
                  error also says what to do next — a network that
                  cannot be checked at all points at the merchant,
                  anything else points at the payer's connection. */}
              Couldn&apos;t check right now —{' '}
              {humanReasonMessage(watchError, 'history')}{' '}
              {isPaymentWatchUnavailable(watchError)
                ? "Ask the merchant for a new link on another network."
                : 'Check your connection.'}
            </p>
          )}
          <div>
            <Button
              type="button"
              variant="secondary"
              disabled={checking}
              onClick={handleCheckAgain}
            >
              {checking ? 'Checking…' : 'Check again'}
            </Button>
          </div>
        </section>

        <section className="space-y-2">
          <p className="text-sm leading-5 text-muted-foreground">
Direct to the merchant&apos;s wallet. Bawa never holds funds. Check amount and address.
          </p>
          <p>
            <Link to="/" className="inline-flex min-h-11 items-center text-base font-semibold text-link underline">
              Open Bawa
            </Link>
          </p>
        </section>
        </div>

        <div className="lg:col-start-1 lg:row-start-2">
          <InvoiceCard invoice={invoice} />
        </div>
      </main>
    </div>
  );
}
