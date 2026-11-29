// Swap screen (Lane 6, UX-major programme, 2026-11-26; provider
// comparison + Refuel gas added by Lane C, providers programme
// Phase 2, 2026-11-26).
//
// Swap and bridge assets across networks with minimal manual steps:
// pick a from chain/token and a to chain/token, enter an amount and
// the quote auto-fires (debounced; the Get quote button stays as the
// explicit re-fetch), see the route, the fee and the recipient. One swaps
// button, one screen: the quote is compared across the providers
// that cover the pair (LI.FI live today, Relay, STON.fi), with the
// cheapest/best pre-selected, and gas.zip appears as a separate
// "Refuel gas" action — never labelled a swap.
//
// QUOTES ONLY for swaps. Quotes come live from LI.FI's public routing API
// (https://li.quest/v1/quote — keyless, see wallet/swap-quotes.ts),
// and the screen shows exactly what LI.FI returns: the amount out,
// the route (tool), the network fee and bridge fees in USD, and the
// rough settlement time. Relay quotes need a proxy or access-token
// endpoint (VITE_RELAY_PROXY_URL) — with none configured the Relay
// row says so plainly and no Relay request is made (see
// wallet/relay-quotes.ts). STON.fi quotes are live through its
// installed SDK (@ston-fi/omniston-sdk@0.8.13, exact pin, MIT —
// Lane A, 2026-11-27, verified live: 1 USDT on TON -> 0.972487
// USDC on Base) and compete in the comparison where the corridor
// covers the pair (see wallet/stonfi-quotes.ts). There is no
// execution path for swaps: the LI.FI response's `transactionRequest` is
// never read, and mainnet broadcast stays DISABLED until separately
// authorised. One signing step IS wired (Lane D, 2026-11-27): a
// STON.fi quote whose source is TON can be signed offline — the
// screen builds the order transaction and signs it with the vault
// key, returning a signed BoC only. Nothing is sent, registered or
// broadcast. The "What happens next" card says so plainly.
//
// Refuel is the exception (Lane 3, 2026-11-29): the gas.zip deposit
// DOES execute — the Refuel panel signs the quote's deposit
// transaction with the vault key and broadcasts it through the same
// one-tap mainnet path the Send screen uses (wallet/send.ts:
// signEvmCallOffline + broadcastSigned), then polls the tracker
// until the deposit confirms. A watch-only wallet can quote a
// refuel but cannot send the deposit (it has no key to sign with),
// and the button says so instead of failing at signing. A pair no provider covers shows "no route", never a
// guessed number; a failed fetch shows an honest unavailable
// message. Quotes go stale in about a minute, so changing the
// amount, either side, or the recipient clears the quote and a fresh
// one must be fetched.
//
// The chain pickers offer every chain at least one provider covers
// (LI.FI's EVM chains + Solana, plus BTC, TRX, TON and XRP through
// Relay — see wallet/swap-providers.ts). Chains no provider covers
// (the Cosmos family, Cardano, Starknet, Litecoin, Dogecoin, Stellar
// and the rest — see UNCOVERED_CHAINS) are not offered at all, and
// the coverage note under the header says so plainly. OKX's dex-market
// price API was evaluated for this screen on 2026-11-26 and NOT used:
// its price/candle endpoints answer 402 Payment Required and its
// index price 401 to anonymous callers from here, and its CORS
// preflight is 403 — so it cannot feed a browser UI keyless today.
// See the lane report for the full verification.
//
// Amounts use EXACT decimals (evm-token-decimals rule): token
// decimals come from the verified DEFAULT_TOKENS list (never an
// assumed 18 — BSC USDT, for one, has 18 decimals while most USDT
// has 6), native decimals from CHAIN_DECIMALS, and the quoted
// amounts are formatted in the destination token's own decimals.
// No hashing happens anywhere on this screen (no selectors,
// signatures or address derivation), so the keccak-vs-sha3 trap
// does not apply here; derivation stays with Wallet Core.
import { Fragment, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router';
import { Button } from '../ui/components/button';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { ensureAdapters, useWallet } from '../state/wallet-context';
import { recordPendingBroadcast } from '../state/pending-broadcasts';
import { chainConfig, SUPPORTED_CHAINS } from '../wallet/chains';
import {
  CHAIN_DECIMALS,
  decimalToBaseUnits,
  formatNativeAmount,
  formatNativeWithSymbol,
} from '../wallet/chain-amount-format';
import { DEFAULT_TOKENS, tokenKey } from '../wallet/tokens';
import {
  ChainSearchSelect,
  REFUEL_RECENT_CHAINS_KEY,
  readLastUsedChain,
  SWAP_RECENT_CHAINS_KEY,
} from './chain-search-select';
import { ChainLogo, TokenLogo } from './token-logo';
import { BALANCE_POLL_INTERVAL_MS } from './use-live-balances';
import {
  LIFI_SLIPPAGE,
  fetchSwapQuote,
  formatQuoteUsd,
  lifiChainIdFor,
  type SwapQuote,
  type SwapQuoteResult,
  type SwapTokenChoice,
} from '../wallet/swap-quotes';
import {
  GASZIP_MAX_USD_PER_CHAIN,
  GASZIP_MIN_USD_PER_CHAIN,
  GASZIP_SOLANA_CHAIN_ID,
  buildGasZipDepositTx,
  fetchGasZipChains,
  fetchGasZipQuote,
  gasZipChainIdFor,
  gasZipDepositChains,
  gasZipDepositGasLimit,
  gasZipLimitCheck,
  gasZipLimitMessage,
  isGasZipQuoteStale,
  type GasZipChain,
  type GasZipDepositTx,
  type GasZipQuote,
} from '../wallet/gaszip-refuel';
import {
  fetchRelayQuote,
  type RelayQuoteResult,
} from '../wallet/relay-quotes';
import {
  STONFI_TON_SIGNING_MESSAGE,
  buildStonfiTonOrderTx,
  fetchStonfiQuote,
  type StonfiQuoteResult,
} from '../wallet/stonfi-quotes';
import {
  COMPARE_CHAINS,
  PROVIDER_INFO,
  UNCOVERED_CHAINS,
  providersForPair,
  selectBestRoute,
  type ComparableQuote,
  type SwapProviderId,
} from '../wallet/swap-providers';
import { signStonfiOrderTonOffline } from '../wallet/stonfi-signing';
import {
  broadcastSigned,
  markBroadcastUnknown,
  signEvmCallOffline,
  verifyEvmCallSignedTx,
} from '../wallet/send';
import {
  createTransactionIntent,
  type SigningIntent,
} from '../wallet/signing-intent';
import { lookupTransaction } from '../wallet/tracker';
import { getAdapterForMode } from '../wallet/adapters';
import { getSessionPassphrase, withMnemonicAsync } from '../wallet/vault';
import type { ChainId } from '../engine/boundary';

/** Native coin of a chain, as a swap choice. */
function nativeChoice(chain: ChainId): SwapTokenChoice {
  const config = chainConfig(chain);
  return { kind: 'native', symbol: config.symbol, decimals: CHAIN_DECIMALS[chain] };
}

/** Stable key for a token choice (native vs one contract). */
function choiceKey(choice: SwapTokenChoice): string {
  return choice.kind === 'native' ? 'native' : choice.contract;
}

/**
 * The wallet's address on a chain: the vault address first, then
 * the watch-only address (Lane 3, C1 — the add-token
 * ownerAddressFor pattern). Both shapes are handled (a plain string
 * in vaultAddresses, a { address } record in addresses). A
 * watch-only address can be quoted from; only a vault address can
 * sign — callers that sign must check the vault separately.
 */
function walletAddressFor(
  vaultAddresses: Partial<Record<ChainId, readonly string[]>>,
  watchedAddresses: Partial<Record<ChainId, readonly unknown[]>> | undefined,
  chain: ChainId,
): string | null {
  const fromVault = (vaultAddresses[chain] ?? [])[0];
  if (typeof fromVault === 'string' && fromVault !== '') return fromVault;
  const first = (watchedAddresses?.[chain] ?? [])[0];
  if (typeof first === 'string' && first !== '') return first;
  if (first !== null && typeof first === 'object' && 'address' in first) {
    const address = (first as { address: unknown }).address;
    if (typeof address === 'string' && address !== '') return address;
  }
  return null;
}

/** Token chips for one side: the native coin first, then the verified tokens. */
function TokenChips({
  chain,
  choices,
  selected,
  onSelect,
  disabledKeys,
}: {
  chain: ChainId;
  choices: SwapTokenChoice[];
  selected: SwapTokenChoice;
  onSelect: (choice: SwapTokenChoice) => void;
  /** Choice keys that cannot be picked on this side — the From token,
      on the To side when both sides share a chain (T1-11). */
  disabledKeys?: ReadonlySet<string>;
}) {
  const config = chainConfig(chain);
  return (
    <div
      role="group"
      aria-label={`Token on ${config.displayName}`}
      className="flex flex-wrap gap-2"
    >
      {choices.map((choice) => {
        const isSelected = choiceKey(choice) === choiceKey(selected);
        // T1-11: the From token, offered on the To side too when both
        // sides are on one chain, is marked, not silently quotable —
        // the same-pair guard above blocks it, and the chip says so.
        const isFromToken = disabledKeys?.has(choiceKey(choice)) ?? false;
        return (
          <button
            key={choiceKey(choice)}
            type="button"
            aria-pressed={isSelected}
            disabled={isFromToken}
            title={
              isFromToken
                ? 'Same token as From — pick a different token or network'
                : undefined
            }
            onClick={() => onSelect(choice)}
            className={`flex min-h-11 items-center gap-2 rounded-flat-sm border border-ink px-3 py-2 text-sm font-medium ${
              isSelected ? 'bg-sun' : 'bg-paper'
            }${isFromToken ? ' opacity-40' : ''}`}
          >
            {choice.kind === 'native' ? (
              <ChainLogo chain={chain} size={24} />
            ) : (
              <TokenLogo symbol={choice.symbol} size={24} />
            )}
            {choice.symbol}
          </button>
        );
      })}
    </div>
  );
}

/** One label/value row of the quote card. */
function QuoteRow({
  label,
  children,
}: {
  label: string;
  children: ReactNode;
}) {
  return (
    <div className="flex justify-between gap-3">
      <span className="shrink-0 text-ink">{label}</span>
      <span className="min-w-0 text-right">{children}</span>
    </div>
  );
}
/** Token choices for a chain: the native coin first, then the verified tokens. */
function tokenChoicesFor(chain: ChainId): SwapTokenChoice[] {
  const tokens = DEFAULT_TOKENS.filter((token) => token.chain === chain).map(
    (token) => ({
      kind: 'token' as const,
      contract: token.contract,
      symbol: token.symbol,
      decimals: token.decimals,
    }),
  );
  return [nativeChoice(chain), ...tokens];
}

/** Light recipient-shape check (the quote provider is the authority — a
    bad address comes back as no-route/unavailable, honestly). */
function recipientShapeError(chain: ChainId, address: string): string | null {
  const value = address.trim();
  if (value.length === 0) return 'Recipient address is required.';
  if (chain === 'sol') {
    if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(value)) {
      return 'Invalid Solana address.';
    }
    return null;
  }
  if (chain === 'btc') {
    if (
      !/^(bc1[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{11,71}|[13][a-km-zA-HJ-NP-Z1-9]{25,34})$/.test(
        value,
      )
    ) {
      return 'Invalid Bitcoin address.';
    }
    return null;
  }
  if (chain === 'ton') {
    if (!/^(EQ|UQ)[A-Za-z0-9_-]{46}$/.test(value)) {
      return 'Invalid TON address.';
    }
    return null;
  }
  if (chain === 'trx') {
    if (!/^T[1-9A-HJ-NP-Za-km-z]{33}$/.test(value)) {
      return 'Invalid TRON address.';
    }
    return null;
  }
  if (chain === 'xrp') {
    if (!/^r[0-9a-zA-Z]{24,34}$/.test(value)) {
      return 'Invalid XRP address.';
    }
    return null;
  }
  if (!/^0x[0-9a-fA-F]{40}$/.test(value)) {
    return `Invalid ${chainConfig(chain).displayName} address.`;
  }
  return null;
}

/** Display-only trim of an exact quote amount to at most six fraction
    digits (truncated, never rounded up, so a minimum is never
    overstated). LI.FI quotes can carry 18 decimals; showing all of
    them wraps the card and reads as noise. The quote's own base-unit
    amounts stay exact underneath. */
function formatDisplayAmount(
  baseUnits: string,
  decimals: number,
  symbol: string,
): string {
  const amount = formatNativeAmount(baseUnits, decimals);
  const dot = amount.indexOf('.');
  const trimmed = dot === -1 ? amount : amount.slice(0, dot + 7);
  return `${trimmed} ${symbol}`;
}
/** C-3: a bridge ETA in seconds reads as "About 900 seconds" for a
    15-minute bridge. Minutes once it reaches a minute, rounded to the
    nearest — seconds below that, with the singular kept. */
function formatDurationSeconds(seconds: number): string {
  if (seconds < 60) {
    return `About ${seconds} second${seconds === 1 ? '' : 's'}`;
  }
  const minutes = Math.round(seconds / 60);
  return `About ${minutes} minute${minutes === 1 ? '' : 's'}`;
}

/** Display rate from a quote: "1 ETH ≈ 22,095.176693 POL". Display only.
    Exact BigInt math: formatNativeAmount groups thousands (2,209.51…),
    so Number() on its output is NaN for amounts of 1,000 or more — the
    old float version silently dropped the Rate row on exactly those
    quotes (seen live 2026-11-26: 0.1 ETH → 2,209 POL showed no rate). */
function rateText(
  fromBaseUnits: string,
  fromDecimals: number,
  fromSymbol: string,
  toBaseUnits: string,
  toDecimals: number,
  toSymbol: string,
): string | null {
  let from: bigint;
  let to: bigint;
  try {
    from = BigInt(fromBaseUnits);
    to = BigInt(toBaseUnits);
  } catch {
    return null;
  }
  if (from <= 0n || to <= 0n) return null;
  // rate = (to / 10^toDec) / (from / 10^fromDec), scaled by 10^6 so the
  // display keeps six fraction digits, formatted by the shared helper.
  const scaled =
    (to * 10n ** BigInt(fromDecimals) * 1_000_000n) /
    (from * 10n ** BigInt(toDecimals));
  if (scaled <= 0n) return null;
  return `1 ${fromSymbol} ≈ ${formatNativeAmount(scaled.toString(), 6)} ${toSymbol}`;
}

type QuoteState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ok'; quote: SwapQuote; fromAmountBaseUnits: string }
  | { status: 'no-route' }
  | { status: 'unavailable'; reason: string };

/** Relay quote result for the comparison (null until a quote is attempted). */
type RelayState = RelayQuoteResult | null;
/** STON.fi quote result for the comparison (null until a quote is attempted). */
type StonfiState = StonfiQuoteResult | null;

/** STON.fi TON order signing: sign-only, never broadcast. */
type StonfiSignState =
  | { status: 'idle' }
  | { status: 'signing' }
  | {
      status: 'signed';
      messageHash: string;
      messageCount: number;
      validUntil: number;
      from: string;
      /** Hex of the generated HTLC secret, held in memory for this session only — never shown or stored. Execution + disclosure are not wired yet. */
      htlcSecretHex: string | null;
    }
  | { status: 'error'; reason: string };

type RefuelChainsState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ok'; chains: GasZipChain[] }
  | { status: 'unavailable'; reason: string };

type RefuelQuoteState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'ok'; quote: GasZipQuote; fromAmountBaseUnits: string }
  | { status: 'no-route'; reason: string }
  | { status: 'unavailable'; reason: string };

/** Refuel deposit execution (Lane 3): quote → review → sign →
    broadcast → confirmation. The deposit is the refuel — one
    payable contract call to the quote's deposit address. */
type RefuelExecuteState =
  | { status: 'idle' }
  | { status: 'preparing' }
  | {
      status: 'ready';
      deposit: GasZipDepositTx;
      gasLimitBaseUnits: string;
      gasPriceWei: string;
      maxFeeBaseUnits: string;
      gasEstimated: boolean;
      reviewIntent: SigningIntent;
    }
  | { status: 'signing' }
  | { status: 'broadcasting'; signedTxHash: string }
  | {
      status: 'submitted';
      txHash: string;
      explorerUrl: string | null;
      confirmation: 'waiting' | 'confirmed' | 'failed' | 'unconfirmed';
    }
  | { status: 'error'; reason: string };

/** A broadcast failure whose outcome is unknown (Send's rule, same
    pattern): a timeout, a dropped connection or an aborted request
    means the deposit may already be on the network — the
    acknowledgement was lost, not the transaction refused. Those
    errors never offer a retry: only an independent network check
    resolves them. Any other rejection is a clear refusal before
    landing, so the retry re-runs the whole refuel. */
function isUnknownRefuelBroadcastOutcome(reason: string): boolean {
  return /timed? ?out|took too long|network error|failed to fetch|fetch failed|abort|econnreset|socket hang up/i.test(
    reason,
  );
}

export function SwapScreen() {
  const { vaultState, vaultAddresses, addresses, vaultAccount, balances, tokenBalances, devnetEnabled, refreshBalances, refreshTokenBalances } =
    useWallet();
  // P1 (Lane S4, item 10): the From side starts on the last-used
  // chain — the shared last-used pick the picker records on every
  // selection. To never defaults to the From chain (T1-11): the same
  // pair can never quote, and auto-quote would burn the keyless LI.FI
  // quota on a doomed request every amount entry. To defaults to the
  // first chain LI.FI can actually route from here — first
  // COMPARE_CHAIN ≠ From would be Bitcoin, which only Relay covers,
  // and Relay is not set up, so that pair would open on "No route
  // for this pair" instead of a quotable default.
  const swapLastUsedChain = readLastUsedChain(COMPARE_CHAINS);
  // Lane P2-C (F7): the asset-detail shortcut — /swap?from=&token= —
  // pre-selects the From asset. The From chain must be one the Swap
  // pickers offer (COMPARE_CHAINS); any other chain is ignored and
  // the last-used chain stands. The token is the detail route's slug
  // (the default token's lowercased symbol) or a contract address,
  // matched against this chain's From choices (native + verified
  // defaults); an unknown slug falls back to the native coin, never
  // an error — a user-added token is not a Swap choice, so the chain
  // still pre-selects and the native coin is the fallback.
  const [searchParams] = useSearchParams();
  const assetFromParam = searchParams.get('from');
  const assetFromChain: ChainId | null =
    assetFromParam !== null &&
    (COMPARE_CHAINS as readonly string[]).includes(assetFromParam)
      ? (assetFromParam as ChainId)
      : null;
  const initialFromChain: ChainId = assetFromChain ?? swapLastUsedChain ?? 'eth';
  const initialToChain: ChainId =
    COMPARE_CHAINS.find(
      (chain) => chain !== initialFromChain && lifiChainIdFor(chain) !== null,
    ) ??
    COMPARE_CHAINS.find((chain) => chain !== initialFromChain) ??
    initialFromChain;
  const [fromChain, setFromChain] = useState<ChainId>(initialFromChain);
  const [toChain, setToChain] = useState<ChainId>(initialToChain);
  const [fromToken, setFromToken] = useState<SwapTokenChoice>(() => {
    const assetTokenParam = searchParams.get('token');
    if (assetFromChain === null || assetTokenParam === null) {
      return nativeChoice(initialFromChain);
    }
    const needle = assetTokenParam.toLowerCase();
    return (
      tokenChoicesFor(initialFromChain).find(
        (choice) =>
          choice.kind === 'token' &&
          (choice.symbol.toLowerCase() === needle ||
            choice.contract.toLowerCase() === needle),
      ) ?? nativeChoice(initialFromChain)
    );
  });
  const [toToken, setToToken] = useState<SwapTokenChoice>(() =>
    nativeChoice(initialToChain),
  );
  const [amount, setAmount] = useState('');
  const [recipient, setRecipient] = useState('');
  const [quoteState, setQuoteState] = useState<QuoteState>({ status: 'idle' });
  const [relayState, setRelayState] = useState<RelayState>(null);
  const [stonfiState, setStonfiState] = useState<StonfiState>(null);
  const [stonfiSignState, setStonfiSignState] =
    useState<StonfiSignState>({ status: 'idle' });
  const [refuelOpen, setRefuelOpen] = useState(false);
  const [refuelChainsState, setRefuelChainsState] =
    useState<RefuelChainsState>({ status: 'idle' });
  const [refuelFromChain, setRefuelFromChain] = useState<ChainId>('eth');
  const [refuelToChain, setRefuelToChain] = useState<ChainId>('base');
  const [refuelAmount, setRefuelAmount] = useState('');
  const [refuelQuoteState, setRefuelQuoteState] =
    useState<RefuelQuoteState>({ status: 'idle' });
  const [refuelExecuteState, setRefuelExecuteState] =
    useState<RefuelExecuteState>({ status: 'idle' });
  // C2: whether a Swap-triggered token-balance refresh is still
  // running — a token From with no entry reads "Checking balance…"
  // while it runs, never a settled-looking "Balance unavailable".
  const [tokenBalanceRefreshPending, setTokenBalanceRefreshPending] =
    useState(false);
  const requestId = useRef(0);
  const refuelRequestId = useRef(0);
  // The execution the refuel panel last started: a changed refuel
  // request (either chain, the amount) bumps this, so a prepare or
  // a confirm that resolves after the request changed aborts
  // instead of acting on the stale quote.
  const refuelExecuteId = useRef(0);
  const lastTokenRefreshKey = useRef<string | null>(null);
  // P1 (Lane S4, item 10): the request the auto-quote last fetched
  // for — a manual Get quote sets it too, so the auto-quote never
  // re-fires for a request that already has its quote.
  const lastAutoQuoteKey = useRef<string | null>(null);
  const lastAutoRecipient = useRef<string | null>(null);

  const fromChoices = useMemo(() => tokenChoicesFor(fromChain), [fromChain]);
  const toChoices = useMemo(() => tokenChoicesFor(toChain), [toChain]);
  const fromConfig = chainConfig(fromChain);
  const toConfig = chainConfig(toChain);
  // C1: the From address is the vault address first, then the
  // watch-only address — a watch-only-only session has no vault,
  // so vaultAddresses is empty and the watched address is the only
  // one the quote can be priced from. The recipient defaults the
  // same way: without the watched fallback it stayed empty and the
  // quote was blocked as "Recipient address is required."
  const fromAddress = walletAddressFor(vaultAddresses, addresses, fromChain);
  const toAddressDefault = walletAddressFor(vaultAddresses, addresses, toChain) ?? '';
  // C1: a watch-only-only session has no vault, so vaultState is
  // 'no-vault' — but it DOES have addresses and balances (the
  // dashboard reads them). Swap opens when any compare chain has a
  // watched address; the no-wallet screen stays for a session with
  // no vault AND no watched address.
  const hasWatchOnlyAddress = useMemo(
    () =>
      COMPARE_CHAINS.some((chain) => (addresses?.[chain] ?? []).length > 0),
    [addresses],
  );

  // The recipient defaults to the wallet's own address on the
  // destination chain. A hand-typed recipient is never overwritten:
  // only an empty field, or one still holding the previous auto value,
  // follows the destination chain.
  useEffect(() => {
    if (recipient === '' || recipient === lastAutoRecipient.current) {
      setRecipient(toAddressDefault);
      lastAutoRecipient.current = toAddressDefault;
    }
  }, [toChain, toAddressDefault, recipient]);

  // A quote belongs to one exact request: changing either side, the
  // amount or the recipient clears it, so nobody acts on a stale one.
  // LI.FI quotes stale in about a minute in any case (see the card).
  // Bump requestId too: the check in handleGetQuote only guards
  // against a NEWER fetch, not against the request changing
  // mid-flight — without this, a late response from the old request
  // would resurrect the cleared quote (same-pair guard engaged, old
  // quote panel still showing below it). Clear the auto-quote key
  // as well, or changing back to a pair that was already quoted
  // would never refire (the key would match a quote that no longer
  // exists) and no fresh quote would land.
  useEffect(() => {
    requestId.current += 1;
    lastAutoQuoteKey.current = null;
    setQuoteState({ status: 'idle' });
    setRelayState(null);
    setStonfiState(null);
    setStonfiSignState({ status: 'idle' });
  }, [fromChain, toChain, fromToken, toToken, amount, recipient]);

  // A refuel quote belongs to one exact request too: changing either
  // chain or the amount clears it — and any deposit execution in
  // flight for the old request is abandoned with it, so a late
  // prepare or confirm cannot act on the stale quote.
  useEffect(() => {
    refuelExecuteId.current += 1;
    setRefuelQuoteState({ status: 'idle' });
    setRefuelExecuteState({ status: 'idle' });
  }, [refuelFromChain, refuelToChain, refuelAmount]);

  // C2: token balances load on demand from the asset rows — a Swap
  // screen visited first never triggers them, so a token From read
  // "Balance unavailable" forever. When the From token has no entry
  // at all, fetch it here; the refresh sets the entry to loading
  // first, and the pending flag covers the paint before that lands,
  // so the balance reads "Checking balance…" while it runs. One
  // refresh per token pick: the key guard stops the effect
  // re-firing on the settled entry.
  useEffect(() => {
    if (fromToken.kind === 'native') return;
    const key = tokenKey(fromChain, fromToken.contract);
    if (
      (tokenBalances ?? {})[key] === undefined &&
      lastTokenRefreshKey.current !== key
    ) {
      lastTokenRefreshKey.current = key;
      setTokenBalanceRefreshPending(true);
      void refreshTokenBalances().finally(() => {
        setTokenBalanceRefreshPending(false);
      });
    }
  }, [fromChain, fromToken, tokenBalances, refreshTokenBalances]);

  // Lane 3 (C1, live conditions): the boot refresh can 429 under the
  // shared-egress storm, and Swap never re-fetched — the browser
  // probe showed "Balance unavailable" on Swap while the dashboard
  // (which polls) showed the same watch-only wallet at 5.80108 ETH.
  // Re-run the native refresh on mount and on the dashboard's ~45 s
  // cadence while Swap is mounted, so a 429'd balance recovers
  // without a manual Retry. Tokens keep their own on-demand refresh
  // (C2 above); history is not Swap's business, so the full
  // useLiveBalances poll is not used here.
  const refreshBalancesRef = useRef(refreshBalances);
  useEffect(() => {
    refreshBalancesRef.current = refreshBalances;
  });
  useEffect(() => {
    const tick = () => {
      if (typeof document !== 'undefined' && document.hidden) return;
      void refreshBalancesRef.current?.();
    };
    tick();
    const interval = setInterval(tick, BALANCE_POLL_INTERVAL_MS);
    return () => clearInterval(interval);
  }, []);

  // Balance for the amount being swapped (native or token). A
  // still-loading balance is a pending state, never an error: first
  // paint used to read "Balance unavailable" while the fetch was
  // still in flight (S10). Only a settled failure reads unavailable,
  // with a Retry that re-runs the refresh. An unknown balance never
  // blocks a quote; a KNOWN balance that the amount exceeds does (S9).
  const fromBalanceEntry =
    fromToken.kind === 'native'
      ? balances[fromChain]
      : (tokenBalances ?? {})[tokenKey(fromChain, fromToken.contract)];
  // Native balances refresh on unlock, so a missing/loading native
  // entry is genuinely in flight. Token balances are refreshed from
  // this screen too (the C2 effect above), so a missing token entry
  // reads as pending while that refresh runs — it must not read
  // "Checking…" forever, and only an entry that exists and is
  // loading, or a refresh in flight, reads as pending.
  const fromBalanceLoading =
    fromToken.kind === 'native'
      ? fromBalanceEntry === undefined ||
        fromBalanceEntry.status === 'loading'
      : fromBalanceEntry === undefined
        ? tokenBalanceRefreshPending
        : fromBalanceEntry.status === 'loading';
  const fromBalanceFailed =
    fromBalanceEntry !== undefined &&
    (fromBalanceEntry.status === 'error' ||
      fromBalanceEntry.status === 'unavailable');
  const fromBalanceBaseUnits: string | null = (() => {
    if (fromBalanceEntry === undefined) return null;
    if (
      fromBalanceEntry.status !== 'available' &&
      fromBalanceEntry.status !== 'zero'
    )
      return null;
    return fromBalanceEntry.value ?? '0';
  })();
  const fromBalanceText = fromBalanceLoading
    ? 'Checking balance…'
    : fromBalanceBaseUnits === null
      ? 'Balance unavailable'
      : formatNativeWithSymbol(
          fromBalanceBaseUnits,
          fromToken.decimals,
          fromToken.symbol,
        );

  const amountBaseUnits =
    amount.trim() === '' ? null : decimalToBaseUnits(amount, fromToken.decimals);
  const amountError =
    amount.trim() === ''
      ? null
      : amountBaseUnits === null
        ? 'Enter a valid amount.'
        : BigInt(amountBaseUnits) === 0n
          ? 'Enter an amount above zero.'
          : fromBalanceBaseUnits !== null &&
              BigInt(amountBaseUnits) > BigInt(fromBalanceBaseUnits)
            ? 'Amount exceeds available balance.'
            : null;
  const recipientError = recipientShapeError(toChain, recipient);
  /** True when the amount is above the KNOWN balance. A quote the
      user cannot use must not be shown (S9): the warning used to sit
      above a live quote with an enabled Get quote, so the screen
      warned and quoted at the same time. An unknown balance (still
      loading, or a failed fetch) never blocks a quote — only a known
      balance the amount exceeds does. */
  const amountExceedsBalance =
    amountError === 'Amount exceeds available balance.';

  // The balance error stays visible next to the field, and it now
  // blocks the quote too: a quote is free and signs nothing, but a
  // quote for an amount the wallet cannot pay is not a price the user
  // can act on. Only an amount that is not a number, or zero, or
  // above the known balance, blocks the quote.
  const amountBlockingError =
    amount.trim() === ''
      ? null
      : amountBaseUnits === null
        ? 'Enter a valid amount.'
        : BigInt(amountBaseUnits) === 0n
          ? 'Enter an amount above zero.'
          : null;

  // T1-11: the same token on both sides can never quote — block the
  // auto-quote before it fires a doomed request. Same chain with a
  // different token is quotable, so only the identical pair is gated.
  const isSamePair =
    fromChain === toChain && choiceKey(fromToken) === choiceKey(toToken);
  const quoteDisabledReason = devnetEnabled
    ? 'Quotes are for mainnet. Switch off devnet test mode to get a quote.'
    : fromAddress === null
      ? `Your wallet has no address on ${fromConfig.displayName}.`
      : amount.trim() === ''
        ? 'Enter an amount to get a quote.'
        : amountBlockingError !== null
          ? amountBlockingError
          : amountExceedsBalance
            ? 'Amount exceeds available balance.'
            : isSamePair
              ? 'Choose a different token or network'
              : recipientError !== null
                ? recipientError
                : null;
  const quoteBusy = quoteState.status === 'loading';

  async function handleGetQuote(): Promise<void> {
    if (quoteDisabledReason !== null || quoteBusy) return;
    if (amountBaseUnits === null || fromAddress === null) return;
    lastAutoQuoteKey.current = [
      fromChain,
      toChain,
      choiceKey(fromToken),
      choiceKey(toToken),
      amount,
      recipient,
    ].join('|');
    const id = ++requestId.current;
    setQuoteState({ status: 'loading' });
    const result: SwapQuoteResult = await fetchSwapQuote({
      fromChain,
      toChain,
      fromToken,
      toToken,
      fromAmountBaseUnits: amountBaseUnits,
      fromAddress,
      toAddress: recipient.trim(),
    });
    if (requestId.current !== id) return;
    // Relay quotes run through the configured proxy when one exists;
    // with none configured this returns not-configured without
    // touching the network. STON.fi quotes are live through the
    // installed SDK; an uncovered pair returns not-covered without
    // touching the network either.
    const relayResult: RelayQuoteResult = await fetchRelayQuote({
      fromChain,
      toChain,
      fromToken,
      toToken,
      fromAmountBaseUnits: amountBaseUnits,
      fromAddress,
      toAddress: recipient.trim(),
    });
    if (requestId.current !== id) return;
    setRelayState(relayResult);
    const stonfiResult: StonfiQuoteResult = await fetchStonfiQuote({
      fromChain,
      toChain,
      fromToken,
      toToken,
      fromAmountBaseUnits: amountBaseUnits,
    });
    if (requestId.current !== id) return;
    setStonfiState(stonfiResult);
    if (result.status === 'ok') {
      setQuoteState({ status: 'ok', quote: result.quote, fromAmountBaseUnits: amountBaseUnits });
    } else if (result.status === 'no-route') {
      setQuoteState({ status: 'no-route' });
    } else {
      setQuoteState({ status: 'unavailable', reason: result.reason });
    }
  }

  // P1 (Lane S4, item 10): the quote auto-fires on amount entry —
  // debounced 600 ms, so typing does not fire a request per keystroke
  // (Uniswap / Phantom / OKX quote live as you type; no Get-quote tap
  // exists there). The manual Get quote button stays as the explicit
  // re-fetch — it is a real primary button (Lane T system), never
  // dashed, never looking disabled. The key guard stops the effect
  // re-firing on the loading→done transition: only a new request (a
  // new chain, token, amount or recipient) arms a fresh fetch.
  useEffect(() => {
    if (quoteDisabledReason !== null || quoteBusy) return;
    const key = [
      fromChain,
      toChain,
      choiceKey(fromToken),
      choiceKey(toToken),
      amount,
      recipient,
    ].join('|');
    if (lastAutoQuoteKey.current === key) return;
    const timer = setTimeout(() => {
      void handleGetQuote();
    }, 600);
    return () => clearTimeout(timer);
  }, [
    fromChain,
    toChain,
    fromToken,
    toToken,
    amount,
    recipient,
    quoteDisabledReason,
    quoteBusy,
  ]);

  /**
   * Sign a STON.fi TON-source order offline (Lane D, 2026-11-27):
   * build the unsigned order transaction from the live quote, fetch
   * the wallet's TON seqno, sign with the vault key. Sign-only: the
   * signed BoC is shown, never sent, registered or broadcast —
   * execution needs the owner's separate broadcast authorisation.
   */
  async function handleSignStonfiOrder(): Promise<void> {
    if (stonfiState?.status !== 'ok' || fromChain !== 'ton') return;
    if (stonfiSignState.status === 'signing') return;
    if (fromAddress === null) return;
    if (recipientError !== null) return;
    const quote = stonfiState.quote;
    if (
      quote.settlement === 'order' &&
      quote.tradeStartDeadlineMs !== null &&
      quote.tradeStartDeadlineMs <= Date.now()
    ) {
      setStonfiSignState({
        status: 'error',
        reason:
          'This STON.fi quote has passed its trade-start deadline — fetch a fresh quote and sign that one.',
      });
      return;
    }
    setStonfiSignState({ status: 'signing' });
    const built = await buildStonfiTonOrderTx({
      fromChain,
      toChain,
      quoteId: quote.quoteId,
      settlement: quote.settlement,
      htlcHashingFunction: quote.htlcHashingFunction,
      fromAddress,
      toAddress: recipient.trim(),
    });
    if (!built.ok) {
      setStonfiSignState({ status: 'error', reason: built.reason });
      return;
    }
    const adapter = getAdapterForMode('ton', devnetEnabled);
    if (!adapter) {
      setStonfiSignState({
        status: 'error',
        reason: 'The TON adapter is not available, so the order cannot be signed.',
      });
      return;
    }
    let seqno: number;
    try {
      const inputs = await adapter.getTxInputs(fromAddress);
      if (inputs.status !== 'ok') {
        setStonfiSignState({ status: 'error', reason: inputs.reason });
        return;
      }
      if (inputs.data.kind !== 'seqno') {
        setStonfiSignState({
          status: 'error',
          reason: 'The TON adapter did not return a seqno, so the order cannot be signed.',
        });
        return;
      }
      seqno = inputs.data.seqno;
    } catch (error: unknown) {
      setStonfiSignState({
        status: 'error',
        reason:
          error instanceof Error
            ? error.message
            : 'Could not read the TON seqno.',
      });
      return;
    }
    let signed: Awaited<ReturnType<typeof signStonfiOrderTonOffline>>;
    try {
      signed = await withMnemonicAsync((mnemonic) =>
        signStonfiOrderTonOffline(
          mnemonic,
          getSessionPassphrase(),
          built.orderTx,
          seqno,
          { account: vaultAccount?.account ?? 0 },
        ),
      );
    } catch (error: unknown) {
      setStonfiSignState({
        status: 'error',
        reason:
          error instanceof Error &&
          error.message === 'Vault is not unlocked.'
            ? 'Your wallet is locked. Unlock it to sign the order.'
            : 'The order could not be signed.',
      });
      return;
    }
    if (!signed.ok) {
      setStonfiSignState({ status: 'error', reason: signed.reason });
      return;
    }
    setStonfiSignState({
      status: 'signed',
      messageHash: signed.messageHash,
      messageCount: signed.messageCount,
      validUntil: signed.validUntil,
      from: signed.from,
      htlcSecretHex: built.htlcSecretHex,
    });
  }

  function handleFlip(): void {
    setFromChain(toChain);
    setToChain(fromChain);
    setFromToken(toToken);
    setToToken(fromToken);
  }

  function handleFromChainChange(chain: ChainId): void {
    setFromChain(chain);
    setFromToken(nativeChoice(chain));
  }

  function handleToChainChange(chain: ChainId): void {
    setToChain(chain);
    setToToken(nativeChoice(chain));
  }

  // ---- Refuel gas (gas.zip) ----
  // The chain list is fetched live only when the section is opened —
  // never on mount, so the swap quote flow makes no extra request.
  const refuelLiveChains: GasZipChain[] =
    refuelChainsState.status === 'ok' ? refuelChainsState.chains : [];
  const refuelDepositChains = useMemo(
    () =>
      gasZipDepositChains(refuelLiveChains).filter(
        (chain) =>
          walletAddressFor(vaultAddresses, addresses, chain) !== null,
      ),
    [refuelLiveChains, vaultAddresses, addresses],
  );
  const refuelDestinationChains = useMemo(() => {
    const liveIds = new Set(
      refuelLiveChains.filter((entry) => entry.mainnet).map((entry) => entry.chainId),
    );
    const depositId = gasZipChainIdFor(refuelFromChain);
    return SUPPORTED_CHAINS.filter((chain) => {
      const id = gasZipChainIdFor(chain);
      return (
        id !== null &&
        id !== depositId &&
        id !== GASZIP_SOLANA_CHAIN_ID &&
        liveIds.has(id) &&
        walletAddressFor(vaultAddresses, addresses, chain) !== null
      );
    });
  }, [refuelLiveChains, refuelFromChain, vaultAddresses, addresses]);

  // When the live list lands, keep the two pickers on chains it
  // actually offers (the defaults are ETH -> Base, which the list
  // carries — this only corrects a stale pick).
  useEffect(() => {
    if (refuelChainsState.status !== 'ok') return;
    if (
      refuelDepositChains.length > 0 &&
      !refuelDepositChains.includes(refuelFromChain)
    ) {
      setRefuelFromChain(refuelDepositChains[0] as ChainId);
    }
    if (
      refuelDestinationChains.length > 0 &&
      !refuelDestinationChains.includes(refuelToChain)
    ) {
      setRefuelToChain(refuelDestinationChains[0] as ChainId);
    }
  }, [
    refuelChainsState,
    refuelDepositChains,
    refuelDestinationChains,
    refuelFromChain,
    refuelToChain,
  ]);

  async function handleLoadRefuelChains(): Promise<void> {
    setRefuelChainsState({ status: 'loading' });
    const result = await fetchGasZipChains();
    setRefuelChainsState(
      result.status === 'ok'
        ? { status: 'ok', chains: result.chains }
        : { status: 'unavailable', reason: result.reason },
    );
  }

  function handleToggleRefuel(): void {
    const next = !refuelOpen;
    setRefuelOpen(next);
    if (
      next &&
      (refuelChainsState.status === 'idle' ||
        refuelChainsState.status === 'unavailable')
    ) {
      void handleLoadRefuelChains();
    }
  }

  const refuelFromConfig = chainConfig(refuelFromChain);
  const refuelToConfig = chainConfig(refuelToChain);
  // C1, refuel side: the deposit and destination addresses are the
  // vault address first, then the watch-only address, like the swap
  // sides above — a watch-only wallet can get a refuel quote too.
  // Only the deposit execution needs the vault (it signs).
  const refuelFromAddress = walletAddressFor(
    vaultAddresses,
    addresses,
    refuelFromChain,
  );
  const refuelToAddress =
    walletAddressFor(vaultAddresses, addresses, refuelToChain) ?? '';
  const refuelDepositPriceUsd =
    refuelLiveChains.find(
      (entry) => entry.chainId === gasZipChainIdFor(refuelFromChain),
    )?.priceUsd ?? null;
  const refuelAmountBaseUnits =
    refuelAmount.trim() === ''
      ? null
      : decimalToBaseUnits(refuelAmount, CHAIN_DECIMALS[refuelFromChain]);
  // Display-only USD estimate from gas.zip's live price, for the
  // $0.25–$50 per-chain gate. The quote's own per-chain `usd` is the
  // authority and is re-checked when it lands.
  const refuelEstimatedUsd =
    refuelAmount.trim() === '' ||
    refuelDepositPriceUsd === null ||
    Number.isNaN(Number(refuelAmount))
      ? null
      : Number(refuelAmount) * refuelDepositPriceUsd;
  const refuelLimitCheck = gasZipLimitCheck(refuelEstimatedUsd);
  const refuelLimitMessageText = gasZipLimitMessage(refuelLimitCheck);
  // The balance the deposit draws from, per chain (Lane 3): the
  // vault balance, or the watched balance with no vault — the same
  // balance state the swap form reads, never a placeholder. A
  // deposit above it is blocked at the quote, like the swap form's
  // S9 guard; the network fee is checked again at prepare time,
  // when the fee is known.
  const refuelFromBalanceEntry = balances[refuelFromChain];
  const refuelFromBalanceLoading =
    refuelFromBalanceEntry === undefined ||
    refuelFromBalanceEntry.status === 'loading';
  const refuelFromBalanceFailed =
    refuelFromBalanceEntry !== undefined &&
    (refuelFromBalanceEntry.status === 'error' ||
      refuelFromBalanceEntry.status === 'unavailable');
  const refuelFromBalanceBaseUnits: string | null = (() => {
    if (refuelFromBalanceEntry === undefined) return null;
    if (
      refuelFromBalanceEntry.status !== 'available' &&
      refuelFromBalanceEntry.status !== 'zero'
    )
      return null;
    return refuelFromBalanceEntry.value ?? '0';
  })();
  const refuelFromBalanceText = refuelFromBalanceLoading
    ? 'Checking balance…'
    : refuelFromBalanceBaseUnits === null
      ? 'Balance unavailable'
      : formatNativeWithSymbol(
          refuelFromBalanceBaseUnits,
          CHAIN_DECIMALS[refuelFromChain],
          refuelFromConfig.symbol,
        );
  const refuelAmountError =
    refuelAmount.trim() === ''
      ? null
      : refuelAmountBaseUnits === null
        ? 'Enter a valid amount.'
        : BigInt(refuelAmountBaseUnits) === 0n
          ? 'Enter an amount above zero.'
          : refuelFromBalanceBaseUnits !== null &&
              BigInt(refuelAmountBaseUnits) >
                BigInt(refuelFromBalanceBaseUnits)
            ? 'Amount exceeds available balance.'
            : null;
  const refuelDisabledReason = devnetEnabled
    ? 'Refuel quotes are for mainnet. Switch off devnet test mode to get a quote.'
    : refuelChainsState.status !== 'ok'
      ? 'The gas.zip chain list has not loaded yet.'
      : refuelFromAddress === null
        ? `Your wallet has no address on ${refuelFromConfig.displayName}.`
        : refuelToAddress === ''
          ? `Your wallet has no address on ${refuelToConfig.displayName}.`
          : refuelAmount.trim() === ''
            ? 'Enter an amount to get a refuel quote.'
            : refuelAmountError !== null
              ? refuelAmountError
              : refuelLimitMessageText !== null
                ? refuelLimitMessageText
                : null;
  const refuelBusy = refuelQuoteState.status === 'loading';

  async function handleGetRefuelQuote(): Promise<void> {
    if (refuelDisabledReason !== null || refuelBusy) return;
    if (refuelAmountBaseUnits === null || refuelFromAddress === null) return;
    // A fresh quote retires any deposit execution for the old one.
    refuelExecuteId.current += 1;
    setRefuelExecuteState({ status: 'idle' });
    const id = ++refuelRequestId.current;
    setRefuelQuoteState({ status: 'loading' });
    const result = await fetchGasZipQuote({
      fromChain: refuelFromChain,
      toChain: refuelToChain,
      fromAmountBaseUnits: refuelAmountBaseUnits,
      fromAddress: refuelFromAddress,
      toAddress: refuelToAddress,
    });
    if (refuelRequestId.current !== id) return;
    if (result.status === 'ok') {
      setRefuelQuoteState({
        status: 'ok',
        quote: result.quote,
        fromAmountBaseUnits: refuelAmountBaseUnits,
      });
    } else if (result.status === 'no-route') {
      setRefuelQuoteState({ status: 'no-route', reason: result.reason });
    } else {
      setRefuelQuoteState({ status: 'unavailable', reason: result.reason });
    }
  }

  // ---- Refuel deposit execution (Lane 3) ----
  // The deposit is one payable contract call: the quote's
  // depositTo + depositData for exactly the quoted deposit amount
  // (buildGasZipDepositTx refuses a quote whose value moved).
  // Prepare prices it — live gas estimate (+20% margin, or the
  // fixed fallback when the chain cannot estimate) and the gas
  // price from the adapter's flat fee — and checks the balance
  // covers the deposit PLUS the maximum fee. Confirm signs it
  // offline with the vault key, verifies the signed transaction
  // against the reviewed intent, and broadcasts it through the
  // same one-tap mainnet path the Send screen uses. A watch-only
  // wallet has no key: prepare refuses it plainly instead of
  // failing at signing. A stale quote never executes.
  async function handlePrepareRefuel(): Promise<void> {
    if (refuelQuoteState.status !== 'ok') return;
    if (
      refuelExecuteState.status === 'preparing' ||
      refuelExecuteState.status === 'signing' ||
      refuelExecuteState.status === 'broadcasting'
    ) {
      return;
    }
    const quote = refuelQuoteState.quote;
    const quotedAmount = refuelQuoteState.fromAmountBaseUnits;
    if (vaultState !== 'unlocked') {
      setRefuelExecuteState({
        status: 'error',
        reason:
          'Refuel needs a wallet that can sign — a watch-only address cannot send a deposit.',
      });
      return;
    }
    if (chainConfig(refuelFromChain).evmChainId === null) {
      setRefuelExecuteState({
        status: 'error',
        reason: `Refuel deposit from ${refuelFromConfig.displayName} is not supported yet — EVM networks only.`,
      });
      return;
    }
    if (isGasZipQuoteStale(quote)) {
      setRefuelExecuteState({
        status: 'error',
        reason: 'This refuel quote has expired — fetch a fresh quote and try again.',
      });
      return;
    }
    const deposit = buildGasZipDepositTx(quote, quotedAmount);
    if (!deposit.ok) {
      setRefuelExecuteState({ status: 'error', reason: deposit.reason });
      return;
    }
    if (refuelFromAddress === null || refuelToAddress === '') {
      setRefuelExecuteState({
        status: 'error',
        reason: `Your wallet has no address on ${refuelFromConfig.displayName}.`,
      });
      return;
    }
    const execId = refuelExecuteId.current;
    setRefuelExecuteState({ status: 'preparing' });
    try {
      await ensureAdapters();
    } catch {
      if (refuelExecuteId.current !== execId) return;
      setRefuelExecuteState({
        status: 'error',
        reason: `We couldn't load this network's balance. Please retry.`,
      });
      return;
    }
    const adapter = getAdapterForMode(refuelFromChain, devnetEnabled);
    if (!adapter) {
      if (refuelExecuteId.current !== execId) return;
      setRefuelExecuteState({
        status: 'error',
        reason: `Refuel is not available for ${refuelFromConfig.displayName} yet.`,
      });
      return;
    }
    const fee = await adapter.estimateFee();
    if (refuelExecuteId.current !== execId) return;
    if (fee.status !== 'ok') {
      setRefuelExecuteState({ status: 'error', reason: fee.reason });
      return;
    }
    // The flat fee is gas price x 21000 for a native transfer —
    // the gas price is recovered by division, exactly as the Send
    // screen does. A fee that does not divide exactly is not a
    // gas price at all, so the deposit is refused rather than
    // signed with a guessed one.
    let gasPriceWei: string;
    try {
      const total = BigInt(fee.data.feeBaseUnits);
      if (total % 21000n !== 0n) throw new Error('fee mismatch');
      gasPriceWei = (total / 21000n).toString();
    } catch {
      setRefuelExecuteState({
        status: 'error',
        reason: 'Fee quote does not match a 21000-gas transfer.',
      });
      return;
    }
    const gasResult =
      adapter.estimateCallGas === undefined
        ? null
        : await adapter.estimateCallGas({
            from: refuelFromAddress,
            to: deposit.tx.to,
            valueBaseUnits: deposit.tx.valueBaseUnits,
            data: deposit.tx.data,
          });
    if (refuelExecuteId.current !== execId) return;
    const { gasLimitBaseUnits, estimated } = gasZipDepositGasLimit(
      gasResult?.status === 'ok'
        ? gasResult.data.gasLimitBaseUnits
        : null,
    );
    const maxFeeBaseUnits = (
      BigInt(gasPriceWei) * BigInt(gasLimitBaseUnits)
    ).toString();
    if (
      refuelFromBalanceBaseUnits !== null &&
      BigInt(deposit.tx.valueBaseUnits) + BigInt(maxFeeBaseUnits) >
        BigInt(refuelFromBalanceBaseUnits)
    ) {
      setRefuelExecuteState({
        status: 'error',
        reason:
          'Deposit plus the network fee is more than your balance on ' +
          `${refuelFromConfig.displayName}.`,
      });
      return;
    }
    // A-7: the review-time intent binds the deposit contract, the
    // deposit amount and the destination recipient the refuel pays
    // gas to. The sequence is fetched live at signing and is not
    // pinned here; the calldata and gas limit are bound by the
    // post-sign verification instead.
    const reviewIntent = createTransactionIntent(
      refuelFromChain,
      deposit.tx.to,
      deposit.tx.valueBaseUnits,
      '',
      refuelToAddress,
    );
    setRefuelExecuteState({
      status: 'ready',
      deposit: deposit.tx,
      gasLimitBaseUnits,
      gasPriceWei,
      maxFeeBaseUnits,
      gasEstimated: estimated,
      reviewIntent,
    });
  }

  async function handleConfirmRefuel(): Promise<void> {
    if (refuelExecuteState.status !== 'ready') return;
    const ready = refuelExecuteState;
    // The quote must still be the reviewed one and fresh: a user
    // who waits out the quote on the review panel re-quotes
    // instead of sending on a stale price.
    if (
      refuelQuoteState.status !== 'ok' ||
      isGasZipQuoteStale(refuelQuoteState.quote)
    ) {
      setRefuelExecuteState({
        status: 'error',
        reason: 'This refuel quote has expired — fetch a fresh quote and try again.',
      });
      return;
    }
    const evmChainId = chainConfig(refuelFromChain).evmChainId;
    if (evmChainId === null || refuelFromAddress === null) {
      setRefuelExecuteState({
        status: 'error',
        reason: `Refuel deposit from ${refuelFromConfig.displayName} is not supported yet — EVM networks only.`,
      });
      return;
    }
    const execId = refuelExecuteId.current;
    setRefuelExecuteState({ status: 'signing' });
    try {
      await ensureAdapters();
    } catch {
      if (refuelExecuteId.current !== execId) return;
      setRefuelExecuteState({
        status: 'error',
        reason: `We couldn't load this network's balance. Please retry.`,
      });
      return;
    }
    const adapter = getAdapterForMode(refuelFromChain, devnetEnabled);
    if (!adapter) {
      if (refuelExecuteId.current !== execId) return;
      setRefuelExecuteState({
        status: 'error',
        reason: `Refuel is not available for ${refuelFromChain} yet.`,
      });
      return;
    }
    const inputs = await adapter.getTxInputs(refuelFromAddress);
    if (refuelExecuteId.current !== execId) return;
    if (inputs.status !== 'ok') {
      setRefuelExecuteState({ status: 'error', reason: inputs.reason });
      return;
    }
    if (inputs.data.kind !== 'nonce') {
      setRefuelExecuteState({
        status: 'error',
        reason: `We couldn't prepare your ${refuelFromConfig.displayName} transaction. Please retry.`,
      });
      return;
    }
    const nonce = String(inputs.data.nonce);
    let signed: Awaited<ReturnType<typeof signEvmCallOffline>>;
    try {
      signed = await withMnemonicAsync((mnemonic) =>
        signEvmCallOffline(
          refuelFromChain,
          mnemonic,
          getSessionPassphrase(),
          ready.deposit.to,
          ready.deposit.valueBaseUnits,
          ready.deposit.data,
          nonce,
          ready.gasPriceWei,
          ready.gasLimitBaseUnits,
          {
            devnet: devnetEnabled,
            intent: ready.reviewIntent,
            recipient: refuelToAddress,
          },
        ),
      );
    } catch (error: unknown) {
      if (refuelExecuteId.current !== execId) return;
      setRefuelExecuteState({
        status: 'error',
        reason:
          error instanceof Error &&
          error.message === 'Vault is not unlocked.'
            ? 'Your wallet is locked. Unlock it to send the deposit.'
            : 'The deposit could not be signed.',
      });
      return;
    }
    if (refuelExecuteId.current !== execId) return;
    if (!signed.ok) {
      setRefuelExecuteState({ status: 'error', reason: signed.reason });
      return;
    }
    const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
      from: signed.from,
      to: ready.deposit.to,
      valueBaseUnits: ready.deposit.valueBaseUnits,
      data: ready.deposit.data,
      nonce,
      chainId: evmChainId,
      gasLimitBaseUnits: ready.gasLimitBaseUnits,
    });
    if (refuelExecuteId.current !== execId) return;
    if (!verified.ok) {
      setRefuelExecuteState({ status: 'error', reason: verified.reason });
      return;
    }
    setRefuelExecuteState({
      status: 'broadcasting',
      signedTxHash: signed.txHash,
    });
    let broadcast: Awaited<ReturnType<typeof broadcastSigned>>;
    try {
      broadcast = await broadcastSigned(refuelFromChain, signed.signedTxHex);
    } catch (error: unknown) {
      if (refuelExecuteId.current !== execId) return;
      const reason =
        error instanceof Error ? error.message : 'Broadcast failed.';
      if (isUnknownRefuelBroadcastOutcome(reason)) {
        // The deposit may have landed: record it pending so the
        // ambiguous broadcast is not forgotten, and never offer a
        // blind retry — only a network check resolves it.
        recordPendingBroadcast({ txHash: signed.txHash, chain: refuelFromChain });
        setRefuelExecuteState({
          status: 'error',
          reason: `${markBroadcastUnknown(signed.txHash).message} Transaction hash ${signed.txHash}.`,
        });
      } else {
        setRefuelExecuteState({ status: 'error', reason });
      }
      return;
    }
    if (refuelExecuteId.current !== execId) return;
    if (broadcast.status === 'unsupported') {
      setRefuelExecuteState({ status: 'error', reason: broadcast.reason });
      return;
    }
    recordPendingBroadcast({ txHash: broadcast.txHash, chain: refuelFromChain });
    setRefuelExecuteState({
      status: 'submitted',
      txHash: broadcast.txHash,
      explorerUrl: broadcast.explorerUrl,
      confirmation: 'waiting',
    });
  }

  // After a deposit is submitted, poll the tracker until it
  // confirms, fails, or the wait runs out — the status stays
  // visible on the quote card instead of ending at "submitted".
  // A lookup the explorer has not seen yet (or cannot do) is not a
  // failed deposit: the poll keeps waiting, and after ~5 minutes
  // says so and points at the explorer link.
  const submittedRefuel =
    refuelExecuteState.status === 'submitted' ? refuelExecuteState : null;
  useEffect(() => {
    if (submittedRefuel === null || submittedRefuel.confirmation !== 'waiting') {
      return;
    }
    let cancelled = false;
    let attempts = 0;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const poll = async (): Promise<void> => {
      attempts += 1;
      try {
        const result = await lookupTransaction(
          refuelFromChain,
          submittedRefuel.txHash,
        );
        if (cancelled) return;
        if (result.status === 'ok') {
          if (result.data.status === 'confirmed') {
            setRefuelExecuteState({
              status: 'submitted',
              txHash: submittedRefuel.txHash,
              explorerUrl: submittedRefuel.explorerUrl,
              confirmation: 'confirmed',
            });
            return;
          }
          if (result.data.status === 'failed') {
            setRefuelExecuteState({
              status: 'submitted',
              txHash: submittedRefuel.txHash,
              explorerUrl: submittedRefuel.explorerUrl,
              confirmation: 'failed',
            });
            return;
          }
        }
      } catch {
        // A failed lookup is not a failed deposit — keep waiting.
      }
      if (cancelled) return;
      if (attempts >= 20) {
        setRefuelExecuteState({
          status: 'submitted',
          txHash: submittedRefuel.txHash,
          explorerUrl: submittedRefuel.explorerUrl,
          confirmation: 'unconfirmed',
        });
        return;
      }
      timer = setTimeout(() => void poll(), 15_000);
    };
    timer = setTimeout(() => void poll(), 15_000);
    return () => {
      cancelled = true;
      if (timer !== undefined) clearTimeout(timer);
    };
  }, [submittedRefuel, refuelFromChain]);

  // The Refuel button's disabled reason (quote ok only — the
  // button renders under the quote card). A watch-only wallet can
  // quote but cannot sign the deposit; a non-EVM deposit chain has
  // no deposit signer at all; a stale quote never executes.
  const refuelExecuteDisabledReason =
    refuelQuoteState.status !== 'ok'
      ? null
      : vaultState !== 'unlocked'
        ? 'Refuel needs a wallet that can sign — a watch-only address cannot send a deposit.'
        : chainConfig(refuelFromChain).evmChainId === null
          ? `Refuel deposit from ${refuelFromConfig.displayName} is not supported yet — EVM networks only.`
          : isGasZipQuoteStale(refuelQuoteState.quote)
            ? 'Quote expired — fetch a fresh one before refuelling.'
            : null;
  // Display-only fee figures for the review panel: the exact wei
  // is what signs; the USD is an approximation from gas.zip's live
  // price, never the fee itself.
  const refuelReadyMaxFeeUsd =
    refuelExecuteState.status === 'ready' &&
    refuelDepositPriceUsd !== null
      ? (Number(refuelExecuteState.maxFeeBaseUnits) /
          10 ** CHAIN_DECIMALS[refuelFromChain]) *
        refuelDepositPriceUsd
      : null;

  // C1: no vault AND no watched address — there is nothing to
  // quote from. A watch-only wallet passes this gate (C3's locked
  // gate below is untouched: a locked vault still locks Swap).
  if (vaultState === 'no-vault' && !hasWatchOnlyAddress) {
    return (
      <div className="space-y-6">
        <h1 className="font-bold tracking-tight">Swap</h1>
        <p className="text-sm leading-5 text-muted-foreground">
          No wallet yet. Create or import a wallet first — a swap quote
          needs your address on the network you swap from.
        </p>
        <div className="flex flex-wrap gap-3">
          <Button asChild size="lg">
            <Link to="/create-wallet">Create a wallet</Link>
          </Button>
          <Button asChild variant="secondary" size="md">
            <Link to="/import-wallet">Import a wallet</Link>
          </Button>
        </div>
      </div>
    );
  }

  if (vaultState === 'locked') {
    return (
      <div className="space-y-6">
        <h1 className="font-bold tracking-tight">Swap</h1>
        <p className="text-sm leading-5 text-muted-foreground">
          Your wallet is locked. Unlock it to get a swap quote.
        </p>
        <div className="flex flex-wrap gap-3">
          <Link
            to="/lock"
            className="text-base font-medium text-primary underline underline-offset-4"
          >
            Unlock your wallet
          </Link>
        </div>
      </div>
    );
  }

  // Display rate for the live quote, computed once (display only —
  // the quote's own amounts are the source of truth).
  const quoteRate =
    quoteState.status === 'ok'
      ? rateText(
          quoteState.fromAmountBaseUnits,
          fromToken.decimals,
          fromToken.symbol,
          quoteState.quote.toAmountBaseUnits,
          toToken.decimals,
          toToken.symbol,
        )
      : null;

  // Network-fee parts for the quote card (S7): each part renders in
  // its own no-wrap span, so "$0.06 bridge fees" never orphans its
  // last word at 390/412 — the row may still break at the " + ", never
  // inside a part. The joined text is unchanged.
  const networkFeeParts: string[] =
    quoteState.status === 'ok'
      ? [
          quoteState.quote.gasUsd !== null
            ? `${formatQuoteUsd(quoteState.quote.gasUsd)} gas`
            : null,
          quoteState.quote.feeUsd !== null
            ? `${formatQuoteUsd(quoteState.quote.feeUsd)} bridge fees`
            : null,
        ].filter((part): part is string => part !== null)
      : [];

  // Provider comparison for the attempted pair: only live quotes
  // compete, and the cheapest wins (Relay, then STON.fi, then LI.FI
  // on ties). The comparison renders only after a quote attempt, so
  // it always describes the pair that was actually quoted.
  const pairProviders = providersForPair(fromChain, fromToken, toChain, toToken);
  const comparableQuotes: ComparableQuote[] = [];
  if (quoteState.status === 'ok') {
    comparableQuotes.push({
      provider: 'lifi',
      toAmountBaseUnits: quoteState.quote.toAmountBaseUnits,
      toAmountUsd: quoteState.quote.toAmountUsd,
    });
  }
  if (relayState?.status === 'ok') {
    comparableQuotes.push({
      provider: 'relay',
      toAmountBaseUnits: relayState.quote.toAmountBaseUnits,
      toAmountUsd: relayState.quote.toAmountUsd,
    });
  }
  // STON.fi quotes carry no USD figure — the output amount alone
  // competes (same pair, same destination token).
  if (stonfiState?.status === 'ok') {
    comparableQuotes.push({
      provider: 'stonfi',
      toAmountBaseUnits: stonfiState.quote.toAmountBaseUnits,
      toAmountUsd: null,
    });
  }
  const bestProvider: SwapProviderId | null = selectBestRoute(comparableQuotes);
  return (
    // S11: at desktop the screen is two columns — the form on the
    // left, the quote and provider comparison on the right — instead
    // of one 480px column floating in a 1024px page. Below the
    // desktop breakpoint the columns stack in the same order, so the
    // phone layout is unchanged. The 480px shell cap for /swap is
    // lifted in app.tsx (isWideAtDesktop); without that this grid
    // would still be squeezed into 480px.
    <div className="space-y-3 desktop:grid desktop:grid-cols-2 desktop:gap-x-6 desktop:gap-y-3 desktop:space-y-0">
      <header className="space-y-2 desktop:col-span-2">
        <h1 className="font-bold tracking-tight">Swap</h1>
        <p className="text-sm leading-5 text-muted-foreground">
          {/* V-10: Relay is not configured — no live Relay quote ever
              arrives — so the header must not claim it. Relay comes
              back here only when the proxy is configured. */}
          Live quotes from LI.FI and STON.fi.
        </p>
        <p className="text-sm leading-5 text-muted-foreground">
          {UNCOVERED_CHAINS.length} networks have no swap provider yet.
        </p>
        <details>
          <summary className="cursor-pointer text-sm font-medium text-foreground">
            Which {UNCOVERED_CHAINS.length} chains
          </summary>
          <p className="mt-2 text-sm leading-5 text-muted-foreground">
            {UNCOVERED_CHAINS.map((chain) => chainConfig(chain).displayName).join(', ')}.
          </p>
        </details>
      </header>

      {/* Form column: From, switch, To, Get quote. */}
      <div className="space-y-3">
        <section aria-labelledby="swap-from-heading" className="space-y-2">
        <h2 id="swap-from-heading" className="font-semibold">
          From
        </h2>
        <ChainSearchSelect
          chains={COMPARE_CHAINS}
          value={fromChain}
          onChange={handleFromChainChange}
          id="swap-from-chain"
          recentKey={SWAP_RECENT_CHAINS_KEY}
        />
        <TokenChips
          chain={fromChain}
          choices={fromChoices}
          selected={fromToken}
          onSelect={setFromToken}
        />
        <div className="space-y-2">
          <Label htmlFor="swap-amount">{`Amount (${fromToken.symbol})`}</Label>
          {/* P3-B: same amount-group treatment as Send — a coral ring
              on focus-within, a red border when the amount is
              invalid, no wavy underline anywhere. */}
          <div className={`flex h-14 items-center gap-2 rounded-flat-lg border ${amountError !== null ? 'border-error' : 'border-ink'} bg-paper pl-4 pr-2 focus-within:outline-none focus-within:ring-2 focus-within:ring-coral`}>
            <input
              id="swap-amount"
              type="text"
              inputMode="decimal"
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              placeholder="0.0"
              autoComplete="off"
              aria-invalid={amountError !== null}
              aria-describedby={amountError !== null ? 'swap-amount-error' : undefined}
              className="min-w-0 flex-1 bg-transparent text-xl font-semibold tabular-nums outline-none placeholder:font-normal placeholder:text-muted-foreground selection:bg-sun selection:text-ink"
            />
          </div>
          {amountError && (
            <p id="swap-amount-error" role="alert" className="text-base text-error">
              {amountError}
            </p>
          )}
          <p className="text-sm text-muted-foreground">
            Balance: {fromBalanceText}
            {fromBalanceFailed && (
              <>
                {' '}
                <button
                  type="button"
                  onClick={() =>
                    void (fromToken.kind === 'token'
                      ? refreshTokenBalances()
                      : refreshBalances())
                  }
                  className="font-medium text-primary underline underline-offset-4"
                >
                  Retry
                </button>
              </>
            )}
          </p>
        </div>
      </section>

      <div className="flex justify-center">
        <button
          type="button"
          aria-label="Switch direction"
          onClick={handleFlip}
          className="inline-flex h-11 w-11 items-center justify-center rounded-full border border-ink bg-paper transition-transform active:scale-95"
        >
          <BawaIcon name="swap" className="size-6 text-ink" aria-hidden="true" />
        </button>
      </div>

      <section aria-labelledby="swap-to-heading" className="space-y-2">
        <h2 id="swap-to-heading" className="font-semibold">
          To
        </h2>
        <ChainSearchSelect
          chains={COMPARE_CHAINS}
          value={toChain}
          onChange={handleToChainChange}
          id="swap-to-chain"
          recentKey={SWAP_RECENT_CHAINS_KEY}
        />
        <TokenChips
          chain={toChain}
          choices={toChoices}
          selected={toToken}
          onSelect={setToToken}
          disabledKeys={
            toChain === fromChain ? new Set([choiceKey(fromToken)]) : undefined
          }
        />
        <div className="space-y-2">
          <Label htmlFor="swap-recipient">
            {`Recipient address on ${toConfig.displayName}`}
          </Label>
          <Input
            id="swap-recipient"
            type="text"
            value={recipient}
            onChange={(event) => setRecipient(event.target.value)}
            placeholder={`${toConfig.displayName} address`}
            autoComplete="off"
            aria-invalid={recipientError !== null}
            aria-describedby={recipientError !== null ? 'swap-recipient-error' : undefined}
          />
          {recipientError && (
            <p id="swap-recipient-error" role="alert" className="text-base text-error">
              {recipientError}
            </p>
          )}
          <p className="text-sm text-muted-foreground">
            Sends to your {toConfig.displayName} address.
          </p>
        </div>
      </section>

      <div className="space-y-2">
        <Button
          type="button"
          size="md"
          disabled={quoteDisabledReason !== null || quoteBusy}
          onClick={() => void handleGetQuote()}
        >
          {quoteBusy ? 'Getting a quote…' : 'Get quote'}
        </Button>
        {/* S1: the empty-amount reason ("Enter an amount to get a
            quote.") duplicates the idle helper below it — one line is
            enough, so the reason line stays hidden for that case and
            the idle helper carries it. Every other reason still shows. */}
        {quoteDisabledReason !== null &&
          quoteDisabledReason !== 'Enter an amount to get a quote.' && (
            <p className="text-sm text-muted-foreground">
              {quoteDisabledReason}
            </p>
          )}
      </div>
      </div>

      {/* Quote column: the quote states, the quote card and the
          provider comparison. Empty until a quote is fetched, so the
          form column stands alone until then. */}
      <div className="space-y-3">
        {quoteState.status === 'idle' && (
        <p className="text-sm text-muted-foreground">
          Enter an amount for a quote. Free to check; signs nothing.
        </p>
      )}
      {quoteState.status === 'loading' && (
        <p aria-live="polite" className="text-sm text-muted-foreground">
          Getting a quote from LI.FI…
        </p>
      )}
      {quoteState.status === 'no-route' && (
        <p role="alert" className="text-base text-ink">
          No route for this pair.
        </p>
      )}
      {quoteState.status === 'unavailable' && (
        <div role="alert" className="space-y-2 text-base">
          <p className="text-ink">{quoteState.reason}</p>
          {/* P0-6: a failed quote said why and offered no way back —
              re-entering the amount was the only retry. The Retry
              refetches the quote (same call as Get quote). Gated: it
              only shows when a refetch can run — while the amount or
              addresses are missing, Get quote itself is disabled and
              its reason line above says what is missing. */}
          {quoteDisabledReason === null && (
            <Button
              type="button"
              variant="secondary"
              onClick={() => void handleGetQuote()}
            >
              Retry
            </Button>
          )}
        </div>
      )}
      {quoteState.status === 'ok' && !isSamePair && !amountExceedsBalance && (
        <section
          aria-labelledby="swap-quote-heading"
          className="space-y-1 rounded-flat-sm border border-ink bg-paper p-3 text-base"
        >
          <h2 id="swap-quote-heading" className="font-semibold">
            Quote
          </h2>
          <div className="flex justify-between gap-3">
            <span className="shrink-0 text-ink">You receive</span>
            <span className="min-w-0 text-right font-semibold">
              {formatDisplayAmount(
                quoteState.quote.toAmountBaseUnits,
                toToken.decimals,
                toToken.symbol,
              )}
              {formatQuoteUsd(quoteState.quote.toAmountUsd) !== null &&
                ` (${formatQuoteUsd(quoteState.quote.toAmountUsd)})`}
            </span>
          </div>
          {quoteRate !== null && (
            <QuoteRow label="Rate">{quoteRate}</QuoteRow>
          )}
          <QuoteRow label="Minimum received">
            {formatDisplayAmount(
              quoteState.quote.toAmountMinBaseUnits,
              toToken.decimals,
              toToken.symbol,
            )}
          </QuoteRow>
          {/* S6: the raw LI.FI tool slug ("near", "layerswap") is
              route jargon with no meaning for the user — the row names
              the provider that found the route, never the slug. The
              quote's own `tool` stays in the data (tests/fixtures),
              it is just not shown. */}
          <QuoteRow label="Route">Best route via LI.FI</QuoteRow>
          <QuoteRow label="Network fee">
            {networkFeeParts.length > 0 ? (
              <>
                {networkFeeParts.map((part, index) => (
                  <Fragment key={part}>
                    {index > 0 ? ' + ' : null}
                    <span className="whitespace-nowrap">{part}</span>
                  </Fragment>
                ))}
              </>
            ) : (
              'Not reported by LI.FI'
            )}
          </QuoteRow>
          <QuoteRow label="Arrives in">
            {quoteState.quote.executionDurationSeconds !== null
              ? formatDurationSeconds(quoteState.quote.executionDurationSeconds)
              : 'Not reported by LI.FI'}
          </QuoteRow>
          <QuoteRow label="Slippage tolerance">
            {(LIFI_SLIPPAGE * 100).toFixed(0)}%
          </QuoteRow>
          <p className="text-sm text-muted-foreground">
            Quote from LI.FI, fetched{' '}
            {new Date(quoteState.quote.fetchedAtMs).toLocaleTimeString('en-GB')}.
            Quotes go stale in about a minute — fetch a fresh one before
            acting on it.
          </p>
          <Button
            type="button"
            variant="secondary"
            size="md"
            disabled={quoteBusy}
            onClick={() => void handleGetQuote()}
          >
            Refresh quote
          </Button>
        </section>
      )}

      {quoteState.status !== 'idle' &&
        quoteState.status !== 'loading' &&
        !isSamePair &&
        !amountExceedsBalance && (
        <section
          aria-labelledby="swap-compare-heading"
          className="space-y-3 rounded-flat-sm border border-ink bg-paper p-3 text-base"
        >
          <h2 id="swap-compare-heading" className="font-semibold">
            Compare providers
          </h2>
          <div className="space-y-1">
            <div className="flex justify-between gap-3">
              <span className="font-semibold">LI.FI</span>
              <span className="text-right text-muted-foreground">
                {PROVIDER_INFO.lifi.feeNote}
              </span>
            </div>
            {quoteState.status === 'ok' ? (
              <p>
                {formatDisplayAmount(
                  quoteState.quote.toAmountBaseUnits,
                  toToken.decimals,
                  toToken.symbol,
                )}
                {formatQuoteUsd(quoteState.quote.toAmountUsd) !== null &&
                  ` (${formatQuoteUsd(quoteState.quote.toAmountUsd)})`}
                {bestProvider === 'lifi' ? ' — Best quote' : ''}
              </p>
            ) : quoteState.status === 'no-route' ? (
              <p>
                LI.FI found no route for this pair right now. Try a
                different token or network.
              </p>
            ) : (
              <p>{quoteState.reason}</p>
            )}
          </div>
          <div className="space-y-1">
            <div className="flex justify-between gap-3">
              <span className="font-semibold">Relay</span>
              <span className="text-right text-muted-foreground">
                {PROVIDER_INFO.relay.feeNote}
              </span>
            </div>
            {(() => {
              const coverage = pairProviders.find(
                (entry) => entry.provider === 'relay',
              );
              if (coverage?.status === 'not-covered') {
                return <p>{coverage.reason}</p>;
              }
              if (relayState === null) {
                return <p>Checking Relay…</p>;
              }
              if (relayState.status === 'not-configured') {
                return <p>{relayState.reason}.</p>;
              }
              if (relayState.status === 'ok') {
                return (
                  <p>
                    {formatDisplayAmount(
                      relayState.quote.toAmountBaseUnits,
                      toToken.decimals,
                      toToken.symbol,
                    )}
                    {formatQuoteUsd(relayState.quote.toAmountUsd) !== null &&
                      ` (${formatQuoteUsd(relayState.quote.toAmountUsd)})`}
                    {bestProvider === 'relay' ? ' — Best quote' : ''}
                  </p>
                );
              }
              if (relayState.status === 'no-route') {
                return <p>Relay found no route for this pair.</p>;
              }
              return <p>{relayState.reason}</p>;
            })()}
          </div>
          <div className="space-y-1">
            <div className="flex justify-between gap-3">
              <span className="font-semibold">STON.fi</span>
              <span className="text-right text-muted-foreground">
                {PROVIDER_INFO.stonfi.feeNote}
              </span>
            </div>
            {stonfiState === null ? (
              <p>Checking STON.fi…</p>
            ) : stonfiState.status === 'not-covered' ? (
              <p>{stonfiState.reason}</p>
            ) : stonfiState.status === 'ok' ? (
              <>
                <p>
                  {formatDisplayAmount(
                    stonfiState.quote.toAmountBaseUnits,
                    toToken.decimals,
                    toToken.symbol,
                  )}
                  {bestProvider === 'stonfi' ? ' — Best quote' : ''}
                </p>
                {stonfiState.quote.tradeStartDeadlineMs !== null && (
                  <p>
                    Valid until{' '}
                    {new Date(
                      stonfiState.quote.tradeStartDeadlineMs,
                    ).toLocaleTimeString('en-GB')}{' '}
                    — fetch a fresh one before acting on it.
                  </p>
                )}
                {fromChain === 'ton' && (
                  <>
                    <p>{STONFI_TON_SIGNING_MESSAGE}</p>
                    {stonfiSignState.status === 'idle' && (
                      <>
                        <p>
                          Signing returns a BoC only. Nothing is sent.
                        </p>
                        <Button
                          type="button"
                          variant="secondary"
                          size="md"
                          onClick={() => void handleSignStonfiOrder()}
                        >
                          Sign order
                        </Button>
                      </>
                    )}
                    {stonfiSignState.status === 'signing' && (
                      <p aria-live="polite">Signing the order…</p>
                    )}
                    {stonfiSignState.status === 'signed' && (
                      <>
                        <p role="status">
                          Signed, not broadcast. The order is signed from{' '}
                          {stonfiSignState.from} ({stonfiSignState.messageCount}{' '}
                          message{stonfiSignState.messageCount === 1 ? '' : 's'},
                          valid until{' '}
                          {new Date(
                            stonfiSignState.validUntil * 1000,
                          ).toLocaleTimeString('en-GB')}
                          . Execution needs the owner&apos;s separate broadcast
                          authorisation — nothing was sent.
                        </p>
                        <p className="break-all">
                          Message hash {stonfiSignState.messageHash}
                        </p>
                        <p>
                          Secret held in memory only.
                        </p>
                      </>
                    )}
                    {stonfiSignState.status === 'error' && (
                      <>
                        <p role="alert">{stonfiSignState.reason}</p>
                        <Button
                          type="button"
                          variant="secondary"
                          size="md"
                          onClick={() => void handleSignStonfiOrder()}
                        >
                          Try signing again
                        </Button>
                      </>
                    )}
                  </>
                )}
              </>
            ) : stonfiState.status === 'no-quote' ? (
              <p>
                STON.fi: no quote for this pair.
              </p>
            ) : (
              <p>{stonfiState.reason}</p>
            )}
          </div>
          <p className="text-sm text-muted-foreground">
            Only live quotes compete — the cheapest expected output wins.
            A provider that is not set up yet never wins by default.
          </p>
        </section>
      )}
      </div>

      <section
        aria-labelledby="refuel-heading"
        className="space-y-2 rounded-flat-sm border border-ink bg-paper p-3 text-base desktop:col-span-2"
      >
        <h2 id="refuel-heading" className="font-semibold">
          Refuel gas
        </h2>
        <p className="text-sm leading-5 text-muted-foreground">
          Out of gas? gas.zip sends a little native gas. $
          {GASZIP_MIN_USD_PER_CHAIN.toFixed(2)}–$
          {GASZIP_MAX_USD_PER_CHAIN.toFixed(2)} per network.
        </p>
        {/* P1 (Lane S4, item 10): the Refuel essay is a one-line
            disclosure now — the limits and fee note live behind it. */}
        <details>
          <summary className="cursor-pointer text-sm font-medium text-foreground">
            How refuel works
          </summary>
          <p className="mt-2 leading-relaxed text-muted-foreground">
            It moves no tokens, only native gas, between
            ${GASZIP_MIN_USD_PER_CHAIN.toFixed(2)} and
            ${GASZIP_MAX_USD_PER_CHAIN.toFixed(2)} per network. Quotes
            are live from gas.zip; the fee lives only in the quote, so
            the expected amount is shown before anything is signed.
            Refuel signs one transaction from your wallet and sends it
            to gas.zip&apos;s deposit address — that deposit is the
            refuel. A quote on its own signs nothing. Solana is not offered
            as a destination — gas.zip lists it but has no live quotes
            there right now.
          </p>
        </details>
        <Button
          type="button"
          variant="secondary"
          size="md"
          aria-expanded={refuelOpen}
          onClick={handleToggleRefuel}
        >
          {refuelOpen ? 'Close refuel' : 'Refuel gas'}
        </Button>
        {refuelOpen && refuelChainsState.status === 'loading' && (
          <p aria-live="polite" className="text-sm text-muted-foreground">
            Loading the gas.zip chain list…
          </p>
        )}
        {refuelOpen && refuelChainsState.status === 'unavailable' && (
          <>
            <p role="alert" className="text-base text-ink">
              {refuelChainsState.reason}
            </p>
            <Button
              type="button"
              variant="secondary"
              size="md"
              onClick={() => void handleLoadRefuelChains()}
            >
              Try again
            </Button>
          </>
        )}
        {refuelOpen && refuelChainsState.status === 'ok' && (
          <>
            {/* S3: the old "Solana: no live quotes right now." status
                line is gone — it named a network the user had not
                selected (the To network here is Base) and never tracked
                the selection. Solana is excluded from the destination
                list itself, and the reason lives in the "How refuel
                works" disclosure above, where it cannot read as a
                status about the current pick. */}
            <div className="space-y-2">
              <p className="text-base font-medium">From network</p>
              <ChainSearchSelect
                chains={refuelDepositChains}
                value={refuelFromChain}
                onChange={setRefuelFromChain}
                id="refuel-from-chain"
                recentKey={REFUEL_RECENT_CHAINS_KEY}
                recordLastUsed={false}
              />
            </div>
            <div className="space-y-2">
              <p className="text-base font-medium">To network</p>
              <ChainSearchSelect
                chains={refuelDestinationChains}
                value={refuelToChain}
                onChange={setRefuelToChain}
                id="refuel-to-chain"
                recentKey={REFUEL_RECENT_CHAINS_KEY}
                recordLastUsed={false}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="refuel-amount">
                {`Amount (${refuelFromConfig.symbol})`}
              </Label>
              <Input
                id="refuel-amount"
                type="text"
                inputMode="decimal"
                value={refuelAmount}
                onChange={(event) => setRefuelAmount(event.target.value)}
                placeholder="0.0"
                autoComplete="off"
                aria-invalid={refuelAmountError !== null}
                aria-describedby={
                  refuelAmountError !== null ? 'refuel-amount-error' : undefined
                }
              />
              {refuelAmountError && (
                <p
                  id="refuel-amount-error"
                  role="alert"
                  className="text-base text-error"
                >
                  {refuelAmountError}
                </p>
              )}
              {/* S5: the amount is typed in the native coin but the
                  limit is in dollars — the cap now sits on the field
                  itself, next to the live dollar value, so the user
                  never has to convert it in their head. */}
              <p className="text-sm text-muted-foreground">
                Limit ${GASZIP_MIN_USD_PER_CHAIN.toFixed(2)}–$
                {GASZIP_MAX_USD_PER_CHAIN.toFixed(2)} per destination
                chain.
              </p>
              <p className="text-sm text-muted-foreground">
                {refuelEstimatedUsd !== null
                  ? `About $${refuelEstimatedUsd.toFixed(2)} at gas.zip's live price.`
                  : 'Enter an amount to see its dollar value.'}
              </p>
              <p className="text-sm text-muted-foreground">
                Balance: {refuelFromBalanceText}
                {refuelFromBalanceFailed && (
                  <>
                    {' '}
                    <button
                      type="button"
                      onClick={() => void refreshBalances()}
                      className="font-medium text-primary underline underline-offset-4"
                    >
                      Retry
                    </button>
                  </>
                )}
              </p>
              {refuelLimitMessageText !== null && refuelAmount.trim() !== '' && (
                <p role="alert" className="text-base text-ink">
                  {refuelLimitMessageText}
                </p>
              )}
            </div>
            <div className="space-y-2">
              <Button
                type="button"
                size="md"
                disabled={refuelDisabledReason !== null || refuelBusy}
                onClick={() => void handleGetRefuelQuote()}
              >
                {refuelBusy ? 'Getting a refuel quote…' : 'Get refuel quote'}
              </Button>
              {/* S2: same dedup as the main quote — the empty-amount
                  reason duplicates the idle helper below, so the reason
                  line stays hidden for that case. */}
              {refuelDisabledReason !== null &&
                refuelDisabledReason !==
                  'Enter an amount to get a refuel quote.' && (
                  <p className="text-sm text-muted-foreground">
                    {refuelDisabledReason}
                  </p>
                )}
            </div>
            {refuelQuoteState.status === 'idle' && (
              <p className="text-sm text-muted-foreground">
                Enter an amount for a refuel quote.
              </p>
            )}
            {refuelQuoteState.status === 'loading' && (
              <p aria-live="polite" className="text-sm text-muted-foreground">
                Getting a refuel quote from gas.zip…
              </p>
            )}
            {refuelQuoteState.status === 'no-route' && (
              <>
                <p role="alert" className="text-base text-ink">
                  {refuelQuoteState.reason}
                </p>
                <p className="text-sm text-muted-foreground">
                  No deposit was made — gas.zip could not quote this
                  refuel right now. Try again later, or try a different
                  network or amount.
                </p>
              </>
            )}
            {refuelQuoteState.status === 'unavailable' && (
              <div role="alert" className="space-y-2 text-base">
                <p className="text-ink">{refuelQuoteState.reason}</p>
                {/* P0-6: same pattern as the main quote — a failed
                    refuel quote gets a Retry that refetches it, gated
                    on a refetch being runnable. */}
                {refuelDisabledReason === null && (
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => void handleGetRefuelQuote()}
                  >
                    Retry
                  </Button>
                )}
              </div>
            )}
            {refuelQuoteState.status === 'ok' && (
              <section
                aria-labelledby="refuel-quote-heading"
                className="space-y-1 rounded-flat-sm border border-ink bg-paper p-3 text-base"
              >
                <h3
                  id="refuel-quote-heading"
                  className="font-semibold"
                >
                  Refuel quote
                </h3>
                <div className="flex justify-between gap-3">
                  <span className="shrink-0 text-ink">You receive</span>
                  <span className="min-w-0 text-right font-semibold">
                    {formatDisplayAmount(
                      refuelQuoteState.quote.quotes[0]?.expectedBaseUnits ?? '0',
                      CHAIN_DECIMALS[refuelToChain],
                      refuelToConfig.symbol,
                    )}
                    {refuelQuoteState.quote.quotes[0]?.usd !== null &&
                      refuelQuoteState.quote.quotes[0]?.usd !== undefined &&
                      ` ($${refuelQuoteState.quote.quotes[0].usd.toFixed(2)})`}
                  </span>
                </div>
                <QuoteRow label="Arrives in">
                  {refuelQuoteState.quote.quotes[0]?.speedSeconds !== null &&
                  refuelQuoteState.quote.quotes[0]?.speedSeconds !== undefined
                    ? formatDurationSeconds(refuelQuoteState.quote.quotes[0].speedSeconds)
                    : 'Not reported by gas.zip'}
                </QuoteRow>
                <QuoteRow label="Deposit address">
                  <span className="break-all">
                    {refuelQuoteState.quote.depositTo}
                  </span>
                </QuoteRow>
                <p className="text-sm text-muted-foreground">
                  Quote from gas.zip, fetched{' '}
                  {new Date(
                    refuelQuoteState.quote.fetchedAtMs,
                  ).toLocaleTimeString('en-GB')}
                  . Refuelling sends one transaction to the deposit
                  address above, from your {refuelFromConfig.displayName}{' '}
                  balance. Check the summary and tap Refuel to send it
                  — nothing is signed until then. Quotes go stale in
                  about a minute — fetch a fresh one before acting on
                  it.
                </p>
                {isGasZipQuoteStale(refuelQuoteState.quote) && (
                  <p role="alert" className="text-base text-ink">
                    Quote expired — refresh.
                  </p>
                )}
                <Button
                  type="button"
                  variant="secondary"
                  size="md"
                  disabled={refuelBusy}
                  onClick={() => void handleGetRefuelQuote()}
                >
                  Refresh refuel quote
                </Button>
                {refuelExecuteState.status === 'idle' && (
                  <>
                    <Button
                      type="button"
                      size="md"
                      disabled={refuelExecuteDisabledReason !== null}
                      onClick={() => void handlePrepareRefuel()}
                    >
                      Refuel
                    </Button>
                    {refuelExecuteDisabledReason !== null && (
                      <p className="text-sm text-muted-foreground">
                        {refuelExecuteDisabledReason}
                      </p>
                    )}
                  </>
                )}
                {refuelExecuteState.status === 'preparing' && (
                  <p aria-live="polite" className="text-sm text-muted-foreground">
                    Preparing the deposit…
                  </p>
                )}
                {refuelExecuteState.status === 'ready' && (
                  <div className="space-y-2" role="group" aria-label="Refuel review">
                    <p className="font-semibold">Check the deposit</p>
                    <QuoteRow label="Deposit">
                      {formatDisplayAmount(
                        refuelExecuteState.deposit.valueBaseUnits,
                        CHAIN_DECIMALS[refuelFromChain],
                        refuelFromConfig.symbol,
                      )}
                    </QuoteRow>
                    <QuoteRow label="To">
                      <span className="break-all">
                        {refuelExecuteState.deposit.to}
                      </span>
                    </QuoteRow>
                    <QuoteRow label="You receive">
                      {formatDisplayAmount(
                        refuelQuoteState.quote.quotes[0]?.expectedBaseUnits ?? '0',
                        CHAIN_DECIMALS[refuelToChain],
                        refuelToConfig.symbol,
                      )}
                    </QuoteRow>
                    <QuoteRow label="Network fee (maximum)">
                      {formatNativeWithSymbol(
                        refuelExecuteState.maxFeeBaseUnits,
                        CHAIN_DECIMALS[refuelFromChain],
                        refuelFromConfig.symbol,
                      )}
                      {refuelReadyMaxFeeUsd !== null &&
                        ` (about $${refuelReadyMaxFeeUsd.toFixed(2)})`}
                      {refuelExecuteState.gasEstimated
                        ? ''
                        : ' — upper bound, gas estimate unavailable'}
                    </QuoteRow>
                    <QuoteRow label="Total (maximum)">
                      {formatNativeWithSymbol(
                        (
                          BigInt(refuelExecuteState.deposit.valueBaseUnits) +
                          BigInt(refuelExecuteState.maxFeeBaseUnits)
                        ).toString(),
                        CHAIN_DECIMALS[refuelFromChain],
                        refuelFromConfig.symbol,
                      )}
                    </QuoteRow>
                    <p className="text-sm text-muted-foreground">
                      One transaction from your {refuelFromConfig.displayName}{' '}
                      wallet to gas.zip&apos;s deposit address. The fee is
                      charged on top of the deposit; unused gas is
                      refunded.
                    </p>
                    <div className="flex flex-wrap gap-3">
                      <Button
                        type="button"
                        size="md"
                        onClick={() => void handleConfirmRefuel()}
                      >
                        Confirm refuel
                      </Button>
                      <Button
                        type="button"
                        variant="secondary"
                        size="md"
                        onClick={() =>
                          setRefuelExecuteState({ status: 'idle' })
                        }
                      >
                        Back
                      </Button>
                    </div>
                  </div>
                )}
                {refuelExecuteState.status === 'signing' && (
                  <p aria-live="polite" className="text-sm text-muted-foreground">
                    Signing the deposit…
                  </p>
                )}
                {refuelExecuteState.status === 'broadcasting' && (
                  <p aria-live="polite" className="text-sm text-muted-foreground">
                    Sending the deposit…
                  </p>
                )}
                {refuelExecuteState.status === 'submitted' && (
                  <div role="status" className="space-y-2">
                    <p className="font-semibold">Deposit submitted</p>
                    <p className="break-all text-sm">
                      Transaction {refuelExecuteState.txHash}
                    </p>
                    {refuelExecuteState.explorerUrl !== null && (
                      <a
                        href={refuelExecuteState.explorerUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-block text-base font-medium text-primary underline underline-offset-4"
                      >
                        View on explorer
                      </a>
                    )}
                    <p className="text-sm text-muted-foreground">
                      {refuelExecuteState.confirmation === 'waiting'
                        ? 'Waiting for confirmation…'
                        : refuelExecuteState.confirmation === 'confirmed'
                          ? `Confirmed on ${refuelFromConfig.displayName}. Your gas should arrive on ${refuelToConfig.displayName} shortly.`
                          : refuelExecuteState.confirmation === 'failed'
                            ? 'The deposit transaction failed on the network — no gas was delivered.'
                            : 'Confirmation not seen yet — check the explorer link above.'}
                    </p>
                  </div>
                )}
                {refuelExecuteState.status === 'error' && (
                  <div role="alert" className="space-y-2">
                    <p className="text-base text-ink">
                      {refuelExecuteState.reason}
                    </p>
                    <Button
                      type="button"
                      variant="secondary"
                      size="md"
                      onClick={() =>
                        setRefuelExecuteState({ status: 'idle' })
                      }
                    >
                      Try the refuel again
                    </Button>
                  </div>
                )}
              </section>
            )}
          </>
        )}
      </section>

      <section
        aria-labelledby="swap-next-heading"
        className="space-y-2 rounded-flat-sm border border-ink bg-paper p-3 text-base desktop:col-span-2"
      >
        <h2 id="swap-next-heading" className="font-semibold">
          What happens next
        </h2>
        <p className="text-sm leading-5 text-muted-foreground">
          Swaps aren&apos;t executed yet — quotes only.
        </p>
        {/* P1 (Lane S4, item 10): the "What happens next" essay is a
            one-line disclosure now — the provider setup and
            data-sharing notes live behind it. */}
        <details>
          <summary className="cursor-pointer text-sm font-medium text-foreground">
            Why quotes only
          </summary>
          {/* S12: the old ~250-word disclosure was build notes shown
              to the user (SDK version, signed BoC, API-key and proxy
              setup advice). Two plain lines do the job now. */}
          <p className="mt-2 leading-relaxed text-muted-foreground">
            Swaps are not executed in this wallet yet — quotes only. A
            quote shows what a swap would cost. Nothing here signs or
            sends anything.
          </p>
          <p className="mt-2 leading-relaxed text-muted-foreground">
            Getting a quote sends your from and to addresses to LI.FI so it
            can price the pair — and to gas.zip for a refuel quote. STON.fi
            receives no wallet address, and Relay receives none today
            because no proxy is set up.
          </p>
          <Link
            to="/send"
            className="mt-2 inline-block text-base font-medium text-primary underline underline-offset-4"
          >
            Send on the same network instead
          </Link>
        </details>
      </section>
    </div>
  );
}
