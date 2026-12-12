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
import { ChainLogo, TokenLogo } from './token-logo';
import { PaymentStatusDot } from './payment-status-dot';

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
  const text = rate.toPrecision(6).replace(/\.?0+$/, '');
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

  // --- Payment URI for the QR (the payment itself, not just the address) ---
  const paymentUri = useMemo(() => {
    if (selected === null || selectedHumanAmount === null) return null;
    const built = buildPaymentUri({
      chain: selected.chain,
      address: selected.address,
      amount: selectedHumanAmount,
      tokenContract: selected.tokenContract,
      tokenDecimals: selected.tokenDecimals,
      label: params.label,
      devnet,
    });
    if (built.ok) return built.uri;
    // TRON and Starknet have no payment-request URI standard: the QR
    // opens this app's Send screen with the payment prefilled instead.
    return buildBawaSendLink(window.location.origin, {
      chain: selected.chain,
      to: selected.address,
      amount: selectedHumanAmount,
      token: selected.tokenContract,
    });
  }, [selected, selectedHumanAmount, params.label, devnet]);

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
    return () => clearInterval(id);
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

  const expiresInMs = params.expiresAtMs - nowMs;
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
          <p className="text-sm font-semibold text-ink">Bawa · Payment</p>
          <h1 className="text-2xl font-semibold text-ink">
            This payment page can&apos;t be paid
          </h1>
          <p className="text-base leading-6 text-ink">
            {options.length === 0
              ? 'None of the tokens on this page can be checked right now.'
              : 'The price on this link can’t be shown.'}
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

  return (
    <div className="min-h-dvh bg-paper text-ink">
      <main className="mx-auto w-full max-w-[480px] space-y-6 px-4 py-8">
        <p className="text-sm font-semibold text-ink">Bawa · Payment</p>

        {devnet && (
          <Alert>
            <AlertDescription>
              Devnet test page — this payment uses test networks and test funds only.
              Never pay it with real funds.
            </AlertDescription>
          </Alert>
        )}

        <section aria-labelledby="pay-label-heading" className="space-y-2">
          <h1 id="pay-label-heading" className="text-2xl font-semibold text-ink">
            {params.label}
          </h1>
          <p className="text-4xl font-bold tracking-tight text-ink">
            {params.priceAmount} {priceSymbol}
          </p>
          <p className="text-base text-muted-foreground">
            {devnet ? 'Test payment — no fiat value' : (priceFiatText ?? 'Price unavailable')}
          </p>
        </section>

        {/* Token select: grouped by chain, per-chain native entries
            distinct — ETH on Ethereum is a different row from ETH on
            Arbitrum, never one ambiguous ETH. */}
        <section aria-labelledby="pay-token-heading" className="space-y-3">
          <h2 id="pay-token-heading" className="font-semibold text-ink">
            Choose a token to pay with
          </h2>
          <div className="space-y-4" role="radiogroup" aria-label="Choose a token to pay with">
            {groupedChains.map((chain) => {
              const config = chainConfig(chain);
              return (
                <section key={chain} aria-label={`${config.displayName} tokens`} className="space-y-2">
                  <h3 className="flex min-h-11 items-center gap-2 text-base font-semibold text-ink">
                    <ChainLogo chain={chain} size={24} />
                    {config.displayName}
                  </h3>
                  <ul className="space-y-2">
                    {options
                      .filter((option) => option.chain === chain)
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
                                  unavailable ? ' · Price unavailable' : ''
                                }`}
                                className="size-5 shrink-0 accent-ink"
                              />
                              {option.tokenContract === undefined ? (
                                <ChainLogo chain={chain} size={24} />
                              ) : (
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
                                  {option.tokenContract === undefined ? ' · Native coin' : ''}
                                </span>
                              </span>
                              <span className="shrink-0 text-base text-ink">
                                {unavailable
                                  ? 'Price unavailable'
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
              {skipped.length} token{skipped.length === 1 ? '' : 's'} on this page
              can&apos;t be checked right now and {skipped.length === 1 ? 'is' : 'are'}n&apos;t
              listed — ask the merchant if you need one of them.
            </p>
          )}
        </section>

        {/* The QR + address are shown only once a token is picked and
            while a payment is still wanted (pending / partial). Once
            the page is final the code and address come down, the same
            as the legacy page. */}
        {selected !== null &&
          selectedHumanAmount !== null &&
          (status.status === 'pending' || status.status === 'partial') && (
            <section
              aria-label="Payment QR code"
              className="space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
            >
              <div className="flex justify-center bg-[#FFFDF7] py-4">
                <QRCodeSVG
                  value={paymentUri ?? ''}
                  size={200}
                  marginSize={2}
                  level="M"
                  fgColor="#2B2B2B"
                  bgColor="#FFFDF7"
                  title={`Pay ${selectedDisplayAmount ?? selectedHumanAmount} ${selected.tokenSymbol} to ${selected.address}`}
                />
              </div>
              <p className="text-center text-sm text-muted-foreground">
                {selected.chain === 'trx'
                  ? 'Scan to open this payment in Bawa'
                  : 'Scan with your wallet to pay'}
              </p>
              <div className="space-y-2">
                <p className="text-sm text-muted-foreground">Pay to this address</p>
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
                    <span className="sr-only">{selected.address}</span>
                  ) : null}
                  <CopyButton value={selected.address} label="Copy address" />
                </div>
              </div>
              {rateText !== null && rateText !== '' && (
                <p className="text-sm text-muted-foreground">
                  Rate checked just now: {rateText}
                </p>
              )}
              <div>
                <Button type="button" variant="secondary" onClick={handleChooseDifferent}>
                  Choose a different token
                </Button>
              </div>
            </section>
          )}

        {selected !== null && selectedConfig !== null && (
          <Alert>
            <AlertDescription>
              Pay on {selectedConfig.displayName} only. Paying on another network can lose your
              funds.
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
              <PaymentStatusDot state={watchError !== null && status.status === 'pending' ? 'error' : status.status} />
              {status.status === 'pending' && 'Waiting for payment'}
              {status.status === 'partial' && 'Partial payment received'}
              {status.status === 'settling' && 'Payment detected — waiting for confirmation'}
              {status.status === 'completed' && 'Purchase complete'}
              {status.status === 'expired' && 'This link has expired'}
              {status.status === 'overpaid' && 'Overpaid'}
            </h2>

            {status.status === 'pending' && (
              <p className="text-base leading-6 text-ink">
                No payment received yet. The page checks the address every few seconds.
              </p>
            )}
            {status.status === 'partial' && (
              <p className="text-base leading-6 text-ink">
                {formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)}{' '}
                {selected.tokenSymbol} of {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} received.
                Send the remaining{' '}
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
                A payment of {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} was seen on{' '}
                {selectedConfig.displayName}. It counts once it confirms on-chain — do not
                send it again.
              </p>
            )}
            {status.status === 'completed' && (
              <p className="text-base leading-6 text-ink">
                Purchase complete — paid {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} on{' '}
                {selectedConfig.displayName}. Confirmed on-chain. Do not send more to this
                address — this payment is complete.
                {isTokenBalanceWatch && (
                  <>
                    {' '}
                    Transaction details aren&apos;t shown for this token — check the
                    address on the{' '}
                    {addressExplorerUrl !== null ? (
                      <a
                        href={addressExplorerUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="underline"
                      >
                        explorer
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
                  ? `${formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)} ${selected.tokenSymbol} of ${selectedDisplayAmount ?? selectedHumanAmount} ${selected.tokenSymbol} arrived before the expiry. `
                  : 'No payment arrived before the expiry. '}
                Ask the merchant for a new link — do not send more to this address
                unless the merchant confirms.
              </p>
            )}
            {status.status === 'overpaid' && (
              <p className="text-base leading-6 text-ink">
                {formatNativeAmount(status.receivedBaseUnits, selected.tokenDecimals)}{' '}
                {selected.tokenSymbol} arrived — more than the{' '}
                {selectedDisplayAmount ?? selectedHumanAmount}{' '}
                {selected.tokenSymbol} requested. Contact the merchant. Do not send more to
                this address.
              </p>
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
                        {truncateHash(completingTx.hash)}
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
                      {enriched.blockHeight.toLocaleString('en-GB')}
                    </dd>
                  </div>
                )}
                {enriched?.feeBaseUnits !== null && enriched?.feeBaseUnits !== undefined && (
                  <div className="flex items-baseline justify-between gap-4">
                    <dt className="text-muted-foreground">Network fee</dt>
                    <dd className="text-ink">
                      {formatNativeAmount(enriched.feeBaseUnits, CHAIN_DECIMALS[selected.chain])}{' '}
                      {selectedConfig.symbol}
                    </dd>
                  </div>
                )}
              </dl>
            )}

            {!isTerminal && (
              <p className="text-base leading-6 text-ink">
                Expires in {formatPaymentCountdown(expiresInMs)}
              </p>
            )}
            <p className="text-sm text-muted-foreground">
              {checking
                ? 'Checking…'
                : formatLastChecked(lastCheckedMs, nowMs)}
              {!autoPolling && !isTerminal && ' · Auto-check paused after 60 s'}
            </p>
            {watchError !== null && (
              <p role="alert" className="text-base text-destructive">
                Couldn&apos;t check the payment right now —{' '}
                {humanReasonMessage(watchError, 'history')}{' '}
                {isPaymentWatchUnavailable(watchError)
                  ? "This network can't be checked — ask the merchant for a new link on another network."
                  : 'Check your connection and try again — the page keeps checking automatically.'}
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
          <p className="text-base leading-6 text-ink">
            Payments go directly to the merchant&apos;s wallet. Bawa never holds funds.
          </p>
          <p className="text-sm leading-5 text-muted-foreground">
            Check the amount, asset and address match what you agreed with the merchant
            before paying.
          </p>
          <p>
            <Link to="/" className="inline-flex min-h-11 items-center text-base font-semibold text-link underline">
              Open Bawa
            </Link>
          </p>
        </section>
      </main>
    </div>
  );
}
