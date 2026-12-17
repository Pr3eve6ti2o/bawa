// S6 (UI/UX REDO 2): the multi-token payer page — route /pay?mode=multi.
//
// The payer picks one of the merchant's allowed tokens, sees its
// amount (the merchant's price, converted live from the public
// price feeds — floored, so the payer never overpays on rounding),
// then the QR + token address for that token/chain, and the same
// watch → detected → confirmed → purchase-finished flow as the
// legacy page. The amount locks when the payer picks a token (the
// rate used is shown); "Choose a different token" starts over with
// a fresh watch for the new option.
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
import { Link } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import { QrFrame } from './qr-frame';
import { CHAINS, chainConfig } from '../wallet/chains';
import { normalizeSearchText, searchTextMatches } from '../wallet/search';
import { paymentTokenWatch } from '../wallet/payment-chains';
import { CHAIN_DECIMALS, formatNativeAmount } from '../wallet/chain-amount-format';
import { fiatMinorUnitsForUsdPrice, formatFiatUSD } from '../wallet/money';
import {
  isFreshQuote,
  usePrices,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import { shortContract, tokenKey, tokenKeyOf, type TokenRecord } from '../wallet/tokens';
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
import { buildBawaSendLink, buildPaymentUri } from '../wallet/payment-links';
import {
  assessPaymentTx,
  fetchPaymentChainView,
  supportsPaymentChainView,
  type PaymentPolicyVerdict,
} from '../wallet/payment-confirmation';
import {
  PAYMENT_POLL_BUDGET_MS,
  buildPaymentInvoice,
  convertPriceToBaseUnits,
  derivePaymentStatus,
  explorerAddressUrl,
  formatAmountNumberForDisplay,
  formatConfirmations,
  formatLastChecked,
  formatPaymentAmount,
  formatPaymentCountdown,
  incomingTxMergeKey,
  isPaymentWatchUnavailable,
  multiPriceBaseUnits,
  multiPriceDecimals,
  multiPriceSymbol,
  paymentPollIntervalMs,
  paymentSetTxs,
  resolveMultiOptions,
  type PaymentIncomingTx,
  type PaymentPageMultiParams,
  type PaymentPageMultiResolvedOption,
  type PaymentStatusResult,
} from '../wallet/payment-pages';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { Alert, AlertDescription } from '../ui/components/alert';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { ChainLogo, TokenLogo } from './token-logo';
import {
  InvoiceCard,
  MerchantHeader,
  ReturnToMerchant,
  SupportLine,
} from './payment-invoice';

function truncateHash(hash: string): string {
  if (hash.length <= 20) return hash;
  return `${hash.slice(0, 10)}…${hash.slice(-8)}`;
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
}: {
  params: PaymentPageMultiParams;
  sandbox: 'detected' | 'confirmed' | null;
}) {
  const devnet = params.net === 'devnet';
  const resolved = useMemo(() => resolveMultiOptions(params), [params]);
  const { options, skipped } = resolved;
  const priceSymbol = multiPriceSymbol(params);
  const priceDecimals = multiPriceDecimals(params);
  const priceBaseUnits = multiPriceBaseUnits(params);
  const [selected, setSelected] = useState<PaymentPageMultiResolvedOption | null>(null);
  // Batch 4 remake: token groups collapse like the create wizard —
  // an all-tokens page lists 31 networks, and every group expanded
  // buried the QR thousands of pixels down. The pricing chain and
  // the selected chain start open; search opens matching groups.
  // Options stay mounted (hidden), so the radiogroup is unchanged.
  const [expandedChains, setExpandedChains] = useState<ReadonlySet<string>>(new Set());
  const [tokenFilter, setTokenFilter] = useState('');

  // One option needs no choice: it is selected at once, so the QR
  // shows immediately like the legacy single-token page.
  useEffect(() => {
    if (options.length === 1 && selected === null) {
      setSelected(options[0] ?? null);
    }
  }, [options, selected]);

  const pricingOption = options.find((option) => option.isPricingOption) ?? null;
  const selectedKey =
    selected === null
      ? null
      : `${selected.chain}:${selected.tokenContract?.toLowerCase() ?? 'native'}`;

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
      const key = `${option.chain}:${option.tokenContract?.toLowerCase() ?? 'native'}`;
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
        }),
      );
    }
    return map;
  }, [options, priceBaseUnits, priceDecimals, priceUsd, pricesState, tokenPricesState]);

  const selectedAmountBaseUnits =
    selectedKey === null ? null : (amounts.get(selectedKey) ?? null);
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
        : formatAmountNumberForDisplay(selectedAmountBaseUnits, selected.tokenDecimals)
      : null;
  const rateText =
    selected !== null &&
    !selected.isPricingOption &&
    priceUsd !== null &&
    usdPriceOf(selected) !== null
      ? formatPaymentRate(
          priceUsd,
          usdPriceOf(selected) as string,
          priceSymbol,
          selected.tokenSymbol,
        )
      : null;

  // --- Fiat equivalent of the price (public feeds; devnet shows no fiat) ---
  const priceFiatText = useMemo(() => {
    if (devnet || priceBaseUnits === null || priceUsd === null) return null;
    const minorUnits = fiatMinorUnitsForUsdPrice(
      priceBaseUnits,
      priceDecimals,
      priceUsd,
    );
    if (minorUnits === null) return null;
    return `≈ ${formatFiatUSD(minorUnits)}`;
  }, [devnet, priceBaseUnits, priceDecimals, priceUsd]);

  // --- Status watcher (legacy logic, parameterised by the selection) ---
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
  // B2: the deep scan runs once per selection — deepDoneRef marks it
  // done for this run, deepFoundRef holds the incoming transfers it
  // found so later shallow polls merge them in instead of re-scanning.
  const deepDoneRef = useRef(false);
  const deepFoundRef = useRef<AdapterTx[]>([]);
  // D4: whether polling was stopped by a terminal state (as opposed
  // to the 60 s budget). A demotion out of terminal re-arms it.
  const terminalStopRef = useRef(false);
  const [verdicts, setVerdicts] = useState<Map<string, PaymentPolicyVerdict>>(
    new Map(),
  );
  const verdictsRef = useRef(new Map<string, PaymentPolicyVerdict>());

  const checkNow = useCallback(
    async (forceVerdicts = false) => {
      if (selected === null || checkingRef.current) return;
      checkingRef.current = true;
      setChecking(true);
      setWatchError(null);
      try {
        // Sandbox fixture: one incoming transfer for the selected
        // option, already "confirmed" by the fixture when
        // sandbox=confirmed. No network calls at all.
        if (sandbox !== null) {
          if (selectedAmountBaseUnits === null) {
            setWatchError('The price for this token could not be shown.');
          } else {
            setIncoming([
              {
                hash: sandbox === 'confirmed' ? 'sandbox-confirmed' : 'sandbox-detected',
                amountBaseUnits: selectedAmountBaseUnits,
                status: sandbox === 'confirmed' ? 'confirmed' : 'pending',
                confirmations: null,
                blockHeight: null,
                feeBaseUnits: null,
                explorerUrl: null,
                timestamp: null,
              },
            ]);
            setLastCheckedMs(Date.now());
          }
          return;
        }
        if (devnet) {
          await ensureDevnetAdapters();
        } else {
          await ensureAdapters();
        }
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
              // (Devnet token options on these chains never resolve —
              // their balance watch reads mainnet — so this is mainnet only.)
              const result = await fetchTokenBalance({
                chain: selected.chain,
                contract: selected.tokenContract,
                ownerAddress: selected.address,
                decimals: selected.tokenDecimals,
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
            const result = await getRecentActivity(selected.chain, selected.address, 10, {
              devnet,
            });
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
        // S6-04: "Last checked" moves ONLY on a successful check.
        if (succeeded) setLastCheckedMs(Date.now());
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
        );
        if (preliminary.status === 'completed' || preliminary.status === 'overpaid') {
          // D3: verdicts are fetched for the payment set only — the
          // transfers up to and including the completing one. A later
          // unrelated transfer to a reused address is not part of this
          // payment and must never veto completion (see paymentSetTxs).
          const paymentSet = paymentSetTxs(preliminary.countedTxs, preliminary.completingTx);
          const missing = paymentSet.filter((tx) => {
            if (tx.hash === '' || !supportsPaymentChainView(selected.chain)) {
              return false;
            }
            if (forceVerdicts) return true;
            const cached = verdictsRef.current.get(tx.hash);
            return cached === undefined || cached.state !== 'confirmed';
          });
          if (missing.length > 0) {
            const fetched = await Promise.all(
              missing.map(async (tx) => {
                const view = await fetchPaymentChainView(selected.chain, tx.hash);
                return [tx.hash, assessPaymentTx(selected.chain, tx, view)] as const;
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

  const checkNowRef = useRef(checkNow);
  checkNowRef.current = checkNow;

  // Auto-poll: every 3 s (10 s on Starknet) for a 60 s budget, then pause for "Check again".
  // The budget restarts when the selection changes.
  useEffect(() => {
    if (!autoPolling || selected === null) return undefined;
    budgetStartRef.current = Date.now();
    void checkNowRef.current();
    const id = setInterval(() => {
      if (document.hidden) return;
      if (Date.now() - budgetStartRef.current >= PAYMENT_POLL_BUDGET_MS) {
        setAutoPolling(false);
        return;
      }
      void checkNowRef.current();
    }, paymentPollIntervalMs(selected.chain));
    return () => clearInterval(id);
  }, [autoPolling, selectedKey]);

  // The selected option's status, derived from the watched incoming
  // transfers against the locked amount.
  const status: PaymentStatusResult = useMemo(() => {
    if (selected === null || selectedAmountBaseUnits === null) {
      return {
        status: 'pending',
        receivedBaseUnits: '0',
        expectedBaseUnits: '0',
        remainingBaseUnits: '0',
        completingTx: null,
        countedTxs: [],
        paidLate: false,
        withinTolerance: false,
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
  // partial payment the code asks for the remainder only, never the
  // full price again (a stale full-amount QR is a wrong-amount
  // generator). Open-in-wallet uses the same URI when the chain has
  // a payment-request standard; TRON/Starknet fall back to Bawa's
  // own Send screen, which is not offered as a wallet deep link.
  const owedHumanAmount =
    selected !== null && status.status === 'partial'
      ? formatNativeAmount(status.remainingBaseUnits, selected.tokenDecimals)
      : selectedHumanAmount;
  const paymentUri = useMemo(() => {
    if (selected === null || owedHumanAmount === null) return null;
    const built = buildPaymentUri({
      chain: selected.chain,
      address: selected.address,
      amount: owedHumanAmount,
      tokenContract: selected.tokenContract,
      tokenDecimals: selected.tokenDecimals,
      label: params.label,
      devnet,
    });
    if (built.ok) return { uri: built.uri, walletDeepLink: true };
    return {
      uri: buildBawaSendLink(window.location.origin, {
        chain: selected.chain,
        to: selected.address,
        amount: owedHumanAmount,
        token: selected.tokenContract,
      }),
      walletDeepLink: false,
    };
  }, [selected, owedHumanAmount, params.label, devnet]);

  // B2: a new selection starts a fresh deep scan.
  useEffect(() => {
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    terminalStopRef.current = false;
  }, [selectedKey]);

  // Enrich the completing transfer with confirmations / block / fee.
  // Sandbox fixture hashes are not real transactions — never look them up.
  useEffect(() => {
    const hash = status.completingTx?.hash;
    if (
      hash === undefined ||
      hash === '' ||
      hash.startsWith('sandbox-') ||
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

  function handleSelect(option: PaymentPageMultiResolvedOption): void {
    // A new option starts a fresh watch: the old incoming transfers,
    // verdicts and check time belong to the previous token.
    setSelected(option);
    setIncoming([]);
    setVerdicts(new Map());
    verdictsRef.current = new Map();
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    setEnriched(null);
    setWatchError(null);
    setLastCheckedMs(null);
    setAutoPolling(true);
    budgetStartRef.current = Date.now();
  }

  function handleChooseDifferent(): void {
    setSelected(null);
    setIncoming([]);
    setVerdicts(new Map());
    verdictsRef.current = new Map();
    deepDoneRef.current = false;
    deepFoundRef.current = [];
    setEnriched(null);
    setWatchError(null);
    setLastCheckedMs(null);
    setAutoPolling(true);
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
    completingTx !== null ? verdicts.get(completingTx.hash) : undefined;
  const confirmationsOnlyReason =
    completingVerdict?.finalitySource === 'confirmations-only'
      ? completingVerdict.reason
      : null;
  const explorerUrl = enriched?.explorerUrl ?? completingTx?.explorerUrl ?? null;
  const addressExplorerUrl =
    isTokenBalanceWatch && selected !== null
      ? explorerAddressUrl(selected.chain, selected.address)
      : null;

  // --- Invalid / unpayable states (the link parsed, but nothing on it can be paid) ---
  if (options.length === 0 || pricingOption === null || priceBaseUnits === null) {
    return (
      <div className="min-h-dvh bg-paper text-ink">
        <main className="mx-auto w-full max-w-[480px] space-y-6 px-4 py-8">
          <p className="text-sm font-semibold text-ink">Bawa</p>
          <h1 className="text-2xl font-semibold text-ink">
            This page can&apos;t be paid
          </h1>
          <p className="text-base leading-6 text-ink">
            {options.length === 0
              ? 'No tokens can be checked right now.'
              : 'Price can’t be shown.'}
          </p>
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

  const groupedChains = [...new Set(options.map((option) => option.chain))];
  const filter = normalizeSearchText(tokenFilter);
  const invoice = buildPaymentInvoice({
    id: params.id,
    label: params.label,
    reference: params.reference,
    merchantName: params.merchantName,
    amountDueText:
      selected !== null && selectedDisplayAmount !== null
        ? `${selectedDisplayAmount} ${selected.tokenSymbol}`
        : `${params.priceAmount} ${priceSymbol}`,
    fiatText: devnet ? null : priceFiatText,
    devnet,
    networkName: selectedConfig?.displayName ?? null,
    address: selected?.address ?? null,
    status: status.status,
    paidLate: status.paidLate,
    amountPaidText:
      selected !== null && status.receivedBaseUnits !== '0'
        ? `${formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    amountRemainingText:
      selected !== null && status.status === 'partial'
        ? `${formatNativeAmount(status.remainingBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol}`
        : null,
    createdAtMs: params.createdAtMs,
    paymentLink: typeof window === 'undefined' ? null : window.location.href,
    txHash: completingTx !== null && completingTx.hash !== '' ? completingTx.hash : null,
    explorerUrl,
  });

  return (
    <div className="min-h-dvh bg-paper text-ink">
      {/* Batch 4 remake (Stripe shape, crypto-filled): summary column
          left on desktop, payment card right; mobile stacks summary,
          pay, invoice — the four facts (amount, token, network,
          status) land on the first screen, invoice below the fold. */}
      <main className="mx-auto grid w-full max-w-[1040px] gap-6 px-4 py-8 lg:grid-cols-[minmax(0,42%)_minmax(0,1fr)] lg:items-start">
        <div className="space-y-6 lg:col-start-1 lg:row-start-1">
          <MerchantHeader merchantName={params.merchantName} />
          {devnet && (
            <Alert>
              <AlertDescription>
                Devnet — test funds only. Never pay real funds.
              </AlertDescription>
            </Alert>
          )}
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
              {params.priceAmount} {priceSymbol}
            </p>
            {(devnet || priceFiatText !== null) && (
              <p className="text-base text-muted-foreground">
                {devnet ? 'Test payment' : priceFiatText}
              </p>
            )}
            {selected !== null && selectedConfig !== null && (
              <p className="text-base text-ink">
                Paying with {selected.tokenSymbol} on {selectedConfig.displayName}
              </p>
            )}
          </section>
        </div>

        <div className="space-y-6 lg:col-start-2 lg:row-span-2 lg:row-start-1">
        {/* Token select: grouped by chain, per-chain native entries
            distinct — ETH on Ethereum is a different row from ETH on
            Arbitrum, never one ambiguous ETH. Groups collapse (Batch
            4); the pricing and selected chains start open. */}
        <section aria-labelledby="pay-token-heading" className="space-y-3 print:hidden">
          <h2 id="pay-token-heading" className="font-semibold text-ink">
            Pay with
          </h2>
          {options.length > 6 && (
            <div>
              <label htmlFor="pay-token-filter" className="sr-only">
                Find a token by ticker or network
              </label>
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
          )}
          <div className="space-y-4" role="radiogroup" aria-label="Choose a token to pay with">
            {groupedChains.map((chain) => {
              const config = chainConfig(chain);
              const chainOptions = options.filter((option) => option.chain === chain);
              const matchesFilter =
                filter === '' ||
                searchTextMatches(config.displayName, tokenFilter) ||
                chainOptions.some((option) =>
                  searchTextMatches(option.tokenSymbol, tokenFilter),
                );
              if (!matchesFilter) return null;
              const expanded =
                filter !== '' ||
                expandedChains.has(chain) ||
                selected?.chain === chain ||
                (selected === null && pricingOption?.chain === chain) ||
                groupedChains.length === 1;
              return (
                <section key={chain} aria-label={`${config.displayName} tokens`} className="space-y-2">
                  <button
                    type="button"
                    aria-expanded={expanded}
                    aria-label={`${config.displayName} tokens`}
                    onClick={() =>
                      setExpandedChains((current) => {
                        const next = new Set(current);
                        if (next.has(chain)) next.delete(chain);
                        else next.add(chain);
                        return next;
                      })
                    }
                    className="flex min-h-11 w-full items-center gap-2 text-left text-base font-semibold text-ink"
                  >
                    <ChainLogo chain={chain} size={24} />
                    <span className="min-w-0 flex-1 truncate">{config.displayName}</span>
                    <span className="shrink-0 text-sm font-normal text-muted-foreground">
                      {chainOptions.length} token{chainOptions.length === 1 ? '' : 's'}
                    </span>
                    <BawaIcon
                      name="chevron-down"
                      aria-hidden="true"
                      className={expanded ? 'size-5 shrink-0 rotate-180' : 'size-5 shrink-0'}
                    />
                  </button>
                  <ul className="space-y-2" hidden={!expanded}>
                    {chainOptions
                      .map((option) => {
                        const key = `${option.chain}:${option.tokenContract?.toLowerCase() ?? 'native'}`;
                        const baseUnits = amounts.get(key) ?? null;
                        const unavailable = baseUnits === null;
                        const checked = selectedKey === key;
                        return (
                          <li key={key}>
                            <label
                              className={`flex min-h-11 cursor-pointer items-center gap-2 rounded-flat-sm border border-ink px-2 text-base text-ink ${
                                checked ? 'bg-sun' : 'bg-paper'
                              } ${unavailable ? 'opacity-50' : 'hover:bg-sun'}`}
                            >
                              <input
                                type="radio"
                                name="payment-token"
                                checked={checked}
                                disabled={unavailable}
                                onChange={() => handleSelect(option)}
                                aria-label={`${option.tokenSymbol} · ${config.displayName}${
                                  unavailable ? ' · Unavailable' : ''
                                }`}
                                className="size-5 shrink-0 accent-ink"
                              />
                              {option.tokenContract === undefined ? null : (
                                <TokenLogo
                                  symbol={option.tokenSymbol}
                                  size={24}
                                  iconUrl={option.known?.iconUrl ?? null}
                                  allowSymbolLogo={option.known !== undefined}
                                />
                              )}
                              <span className="min-w-0 flex-1 truncate font-semibold">
                                {option.tokenSymbol}
                                <span className="font-normal text-muted-foreground">
                                  {option.tokenContract === undefined ? ' · Native' : ''}
                                </span>
                              </span>
                              <span className="shrink-0 text-base text-ink">
                                {unavailable
                                  ? 'Unavailable'
                                  : option.isPricingOption
                                    ? `${formatNativeAmount(baseUnits as string, option.tokenDecimals)} ${option.tokenSymbol}`
                                    : `${formatAmountNumberForDisplay(baseUnits as string, option.tokenDecimals)} ${option.tokenSymbol}`}
                              </span>
                            </label>
                          </li>
                        );
                      })}
                  </ul>
                </section>
              );
            })}
          </div>
          {skipped.length > 0 && (
            <p className="text-sm text-muted-foreground">
{skipped.length} token{skipped.length === 1 ? '' : 's'} unavailable
            </p>
          )}
        </section>

        {/* The QR + address are shown only once a token is picked and
            while a payment is still wanted (pending / partial). Once
            the page is final the code and address come down, the same
            as the legacy page. Batch 4: exact amount with its own
            copy button sits beside the QR (wallets may ignore the
            encoded amount), the network repeats beside both, and
            open-in-wallet is the same-phone primary path. */}
        {selected !== null &&
          selectedHumanAmount !== null &&
          selectedConfig !== null &&
          (status.status === 'pending' || status.status === 'partial') && (
            <section
              aria-label="Payment QR code"
              className="space-y-3 print:hidden"
            >
              <div className="flex flex-wrap items-center gap-2">
                <p className="text-2xl font-bold tracking-tight text-ink">
                  Send exactly {owedHumanAmount} {selected.tokenSymbol}
                </p>
                <CopyButton
                  value={owedHumanAmount ?? ''}
                  label="Copy amount"
                  copyLabel="Copy amount"
                />
              </div>
              <p className="text-base text-ink">
                on {selectedConfig.displayName}. Network fee is paid separately by your wallet.
              </p>
              <div className="flex justify-center py-4">
                <QrFrame>
                <QRCodeSVG
                  value={paymentUri?.uri ?? ''}
                  size={200}
                  marginSize={4}
                  level="Q"
                  fgColor="#2B2B2B"
                  bgColor="#FFFDF7"
                  title={`Pay ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName} to ${selected.address}`}
                  aria-label={`QR code to pay ${owedHumanAmount} ${selected.tokenSymbol} on ${selectedConfig.displayName}`}
                />
              </QrFrame>
              </div>
              <p className="text-center text-sm text-muted-foreground">
                {selected.tokenSymbol} · {selectedConfig.displayName}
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
                    {addressExpanded ? selected.address : shortContract(selected.address)}
                    <span className="sr-only">
                      {addressExpanded ? ' — show short address' : ' — show full address'}
                    </span>
                  </button>
                  {!addressExpanded ? (
                    <span className="sr-only bawa-print-full font-mono text-sm">{selected.address}</span>
                  ) : null}
                  <CopyButton value={selected.address} label="Copy address" />
                </div>
              </div>
              {rateText !== null && rateText !== '' && (
                <p className="text-sm text-muted-foreground">{rateText}</p>
              )}
              <div className="flex flex-wrap gap-2">
                {paymentUri !== null && paymentUri.walletDeepLink && (
                  <Button type="button" variant="primary" asChild>
                    <a href={paymentUri.uri}>Open in wallet</a>
                  </Button>
                )}
                <Button type="button" variant="secondary" onClick={handleChooseDifferent}>
                  Change token
                </Button>
              </div>
            </section>
          )}

        {selected !== null && selectedConfig !== null && (
          <Alert>
            <AlertDescription>
{selectedConfig.displayName} only — other networks can lose funds.
            </AlertDescription>
          </Alert>
        )}

        {selected !== null && selectedConfig !== null && (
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
                {formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)}{' '}
                {selected.tokenSymbol} of {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} received. Send remaining{' '}
                {formatPaymentAmount(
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
                  },
                  status.remainingBaseUnits,
                )}{' '}
                to the same address.
              </p>
            )}
            {status.status === 'settling' && (
              <p className="text-base leading-6 text-ink">
                Seen on {selectedConfig.displayName}. Counts once confirmed —
                don&apos;t resend.
              </p>
            )}
            {status.status === 'completed' && (
              <p className="text-base leading-6 text-ink">
                Paid {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} on {selectedConfig.displayName}, confirmed
                on-chain. Do not send more to this address.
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
                  ? `${formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)} of ${selectedDisplayAmount ?? selectedHumanAmount} ${selected.tokenSymbol} arrived before expiry. `
                  : 'No payment arrived. '}
                Ask the merchant for a new link. Don&apos;t send more unless they confirm.
              </p>
            )}
            {status.status === 'overpaid' && (
              <p className="text-base leading-6 text-ink">
                {formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)}{' '}
                {selected.tokenSymbol} arrived — over the{' '}
                {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} requested. Contact the merchant. Don&apos;t send more.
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
                      {formatConfirmations(selected.chain, enriched.confirmations)}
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
                      {formatNativeAmount(enriched.feeBaseUnits, CHAIN_DECIMALS[selected.chain])}{' '}
                      {selectedConfig.symbol}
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
        )}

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
