// Swap screen (Lane 6, UX-major programme, 2026-11-26; provider
// comparison + Refuel gas added by Lane C, providers programme
// Phase 2, 2026-11-26).
//
// Swap and bridge assets across networks on ONE page (Batch C,
// 2026-12-13, owner order): From, To, recipient, the live route
// visual and ONE primary button, all visible together — no steps,
// no collapsed form, no separate refuel section below. Pick a from
// chain/token and a to chain/token, enter an amount and the quote
// auto-fires (debounced) and auto-refreshes while it is live; the
// route visual (from token/chain -> provider -> to token/chain)
// updates with every quote state. The quote is compared across the
// providers that cover the pair (LI.FI, Velora, Relay, STON.fi),
// with the cheapest/best executable pre-selected. A native-to-
// native pair across EVM networks within the gas.zip limits is a
// gas refuel, auto-detected from the token/chain selection: the
// same primary button reads Refuel and runs the gas.zip deposit;
// above the limit it reads Swap again and bridges instead. Refuel
// is never labelled a swap, and a swap is never labelled refuel.
//
// EXECUTION (swap-execution lane, 2026-11-29). The best executable
// quote can be swapped end to end: Review shows the exact router,
// amounts and minimum received, an ERC-20 allowance is checked and
// approved for the exact amount where needed, then the swap is
// signed offline with the vault key, broadcast, and its status is
// followed waiting → submitted → confirmed with an explorer link.
// LI.FI's `transactionRequest` is read from its quote
// (wallet/swap-quotes.ts), Velora builds its transaction from the
// live price route at review time (wallet/velora-quotes.ts), and a
// STON.fi TON-source order is signed offline and then broadcast
// through TonCenter (wallet/stonfi-signing.ts). Nothing is sent,
// registered or broadcast before the user taps Swap (or Broadcast
// order for STON.fi). A pair no provider covers shows "no route",
// never a guessed number; a failed fetch shows an honest unavailable
// message. Quotes go stale in about a minute, so the swap re-fetches
// a fresh quote at execution time and refuses to sign when the fresh
// minimum received is below the reviewed one. Changing the amount,
// either side, or the recipient clears the quote and any review, so
// nobody acts on a stale one.
//
// Quotes come live from LI.FI's public routing API
// (https://li.quest/v1/quote — keyless, see wallet/swap-quotes.ts),
// from Velora's public API through its installed SDK
// (@velora-dex/sdk@11.0.2, exact pin, MIT — verified live 2026-11-29:
// 0.1 ETH → 166.126609 USDC, see wallet/velora-quotes.ts; re-checked live 2026-12-02,
// fix-audit-3 Lane G: 0.1 ETH → 166.122464 USDC at block 26543444), and from
// STON.fi through its installed SDK (@ston-fi/omniston-sdk@0.8.13,
// exact pin, MIT — Lane A, 2026-11-27, verified live: 1 USDT on TON
// -> 0.972487 USDC on Base; RFQ not re-attempted 2026-12-02 — the providers
// programme's 0.972388 for the same pair is within live quote movement). Relay quotes need a proxy or access-token
// endpoint (VITE_RELAY_PROXY_URL) — with none configured the Relay
// row says so plainly and no Relay request is made (see
// wallet/relay-quotes.ts), and Relay is never an execution route.
// The screen shows exactly what each provider returns: the amount
// out, the route, the network fee and bridge fees in USD, and the
// rough settlement time. The route visual carries what the old
// "What happens next" card said, as live data: provider, minimum
// received, quote age/staleness, approval state and which provider
// receives the addresses — no explanatory paragraph.
//
// Refuel executes too (Lane 3, 2026-11-29): the gas.zip deposit is
// signed with the vault key and broadcast through the same one-tap
// mainnet path the Send screen uses (wallet/send.ts:
// signEvmCallOffline + broadcastSigned), then the tracker is polled
// until the deposit confirms. A watch-only wallet can quote a
// refuel but cannot send the deposit (it has no key to sign with),
// and the button says so instead of failing at signing.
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
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { amountPasteHandler } from './amount-paste';
import { Link, useSearchParams } from 'react-router';
import { Badge } from '../ui/components/badge';
import { Button } from '../ui/components/button';
import { PageHeader } from '../ui/components/patterns';
import { CopyButton } from '../ui/components/copy-button';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import {
  FOCUSABLE_SELECTOR,
  isTrapFocusable,
} from '../ui/components/dialog';
import { Label } from '../ui/components/label';
import { useOverlayBackToClose } from '../ui/components/overlay-history';
import {
  humanReasonMessage,
  useWallet,
} from '../state/wallet-context';
import { chainConfig } from '../wallet/chains';
import {
  CHAIN_DECIMALS,
  canonicalDecimalAmountText,
  decimalToBaseUnits,
  formatNativeAmount,
  formatNativeAmountCapped,
  formatNativeWithSymbolCapped,
} from '../wallet/chain-amount-format';
import { DEFAULT_TOKENS, tokenKey, tokenKeyOf } from '../wallet/tokens';
import { sameContract } from '../wallet/identity';
import { normalizeSearchText, searchTextMatches } from '../wallet/search';
import {
  isFreshQuote,
  usePrices,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import { fiatMinorUnitsForUsdPrice, formatFiatUSD } from '../wallet/money';
import { usePriceFeedAutoRefresh } from './use-live-prices';
import {
  ChainSearchSelect,
  readLastUsedChain,
  SWAP_RECENT_CHAINS_KEY,
} from './chain-search-select';
import { ChainLogo, TokenLogo } from './token-logo';
import { formatClockTime } from './tx-row';
import { BALANCE_POLL_INTERVAL_MS } from './use-live-balances';
import {
  LIFI_SLIPPAGE,
  fetchSwapQuote,
  formatQuoteUsd,
  isSwapQuoteStale,
  lifiChainIdFor,
  type SwapQuote,
  type SwapQuoteResult,
  type SwapTokenChoice,
} from '../wallet/swap-quotes';
import { checkSwapTokenRisk } from '../wallet/swap-risk';
import {
  GASZIP_MAX_USD_PER_CHAIN,
  GASZIP_MIN_USD_PER_CHAIN,
  buildGasZipDepositTx,
  fetchGasZipChains,
  fetchGasZipQuote,
  gasZipChainIdFor,
  gasZipDepositGasLimit,
  gasZipLimitCheck,
  gasZipLimitMessage,
  isGasZipQuoteStale,
  type GasZipChain,
  type GasZipDepositTx,
  type GasZipQuote,
} from '../wallet/gaszip-refuel';
import {
  VELORA_ROUTER_ADDRESS,
  fetchVeloraQuote,
  buildVeloraSwapTx,
  type VeloraQuoteResult,
} from '../wallet/velora-quotes';
import {
  SWAP_MAX_GAS_PRICE_WEI,
  allowanceCovers,
  buildErc20ApproveData,
  checkEip7702Delegation,
  fetchErc20Allowance,
  normalizeSwapExecution,
  simulateSwapTransaction,
  waitForSwapConfirmation,
  type ExecutableSwapTx,
} from '../wallet/swap-execution';
import {
  broadcastSigned,
  markBroadcastUnknown,
  signEvmCallOffline,
  signEvmCalldataOffline,
  verifyEvmCallSignedTx,
  ERC20_GAS_LIMIT,
} from '../wallet/send';
import {
  createTransactionIntent,
  type SigningIntent,
} from '../wallet/signing-intent';
import { deriveFeeTiers } from '../wallet/fee-tiers';
import { ensureAdapters } from '../state/ensure-adapters';
import { recordPendingBroadcast } from '../state/pending-broadcasts';
import { beginTxLifecycleToast } from '../wallet/tx-lifecycle-toast';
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
import {
  STONFI_TON_GAS_ALLOWANCE_NANO,
  broadcastStonfiOrderTon,
  signStonfiOrderTonOffline,
} from '../wallet/stonfi-signing';
import { unverifiedPathsEnabled } from '../wallet/unverified-paths';
import {
  deleteHtlcSecret,
  listStoredHtlcSecrets,
  loadHtlcSecret,
  saveHtlcSecret,
  type StoredHtlcSecretMeta,
} from '../wallet/stonfi-htlc-secrets';
import { lookupTransaction } from '../wallet/tracker';
import { getAdapterForMode } from '../wallet/adapters';
import { getSessionPassphrase, withMnemonicAsync } from '../wallet/vault';
import { isUnknownBroadcastOutcome } from '../wallet/broadcast-outcome';
import { readAddressBook } from '../wallet/address-book';
import {
  buildKnownAddresses,
  lookalikeFamily,
  readDismissedLookalikes,
  recogniseAddress,
} from '../wallet/lookalike';
import { LookalikeWarning } from './lookalike-warning';
import type { ChainId } from '../engine/boundary';
import { draftStampMatches } from './draft-stamp';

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
  // Lane 3A: a search over the chips — Ethereum offers eight, and the
  // list only grows. The parent keys this component by chain, so the
  // query clears when the chain changes.
  const [query, setQuery] = useState('');
  const visible =
    normalizeSearchText(query) === ''
      ? choices
      : choices.filter((choice) => searchTextMatches(choice.symbol, query));
  return (
    <div className="space-y-2">
      <Input
        type="search"
        enterKeyHint="search"
        value={query}
        onChange={(event) => setQuery(event.target.value)}
        placeholder="Search"
        aria-label={`Search tokens on ${config.displayName}`}
        height="md"
      />
    <div
      role="group"
      aria-label={`Token on ${config.displayName}`}
      // Deep Audit 5 (F2): one horizontally scrolling row, not a
      // wrapping grid — eight Ethereum chips wrapped to three rows
      // (~200px) and pushed Get quote below the mobile nav. Every
      // chip stays one swipe away; the search above filters the list.
      className="flex gap-2 overflow-x-auto pb-1"
    >
      {visible.map((choice) => {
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
            aria-label={isFromToken ? `${choice.symbol} — same token as From, pick a different token or network` : undefined}
            onClick={() => onSelect(choice)}
            className={`flex min-h-11 shrink-0 items-center gap-2 rounded-flat-sm border border-ink px-3 py-2 text-sm font-medium ${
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
      {visible.length === 0 && (
        <p className="text-sm text-muted-foreground">
          No matches.
        </p>
      )}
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
      <span className="min-w-0 text-right tabular-nums">{children}</span>
    </div>
  );
}

/**
 * S3: one skeleton bar — the same pulsing ink bar the S1 asset rows
 * use, as a bare block so the loading quote card can mimic the real
 * card's shape (heading + rows) instead of one bare line of text.
 */
function SkeletonBar({ className }: { className: string }) {
  return (
    <span
      aria-hidden="true"
      className={className}
      style={{
        display: 'block',
        borderRadius: '999px',
        backgroundColor: 'var(--bawa-ink)',
        opacity: 0.18,
        animation: 'bawa-skeleton-pulse 1.4s ease-in-out infinite',
      }}
    />
  );
}
/** Live route state for the visual: driven only by real quote /
    execution state, never decorative. */
type RouteVisualState =
  | 'idle'
  | 'loading'
  | 'quoted'
  | 'stale'
  | 'no-route'
  | 'error'
  | 'approving'
  | 'signing'
  | 'broadcast'
  | 'confirmed';

/**
 * Batch C route visual: from token/chain -> provider -> to
 * token/chain, on the one page, updating in real time as the quote
 * refreshes. The connector flows only while a quote is loading or
 * a transaction is in flight (CSS in globals.css; reduced motion
 * holds it still, and the status text carries the same meaning).
 * Monetary digits are never animated — amounts elsewhere swap
 * instantly to the new true figure.
 */
function RouteVisual({
  fromChain,
  fromToken,
  toChain,
  toToken,
  providerLabel,
  providerDetail,
  state,
  statusText,
}: {
  fromChain: ChainId;
  fromToken: SwapTokenChoice;
  toChain: ChainId;
  toToken: SwapTokenChoice;
  providerLabel: string;
  providerDetail: string | null;
  state: RouteVisualState;
  statusText: string;
}) {
  const flowing =
    state === 'loading' || state === 'signing' || state === 'broadcast';
  const node = (chain: ChainId, token: SwapTokenChoice) => (
    <span className="flex min-w-0 flex-col items-center gap-1 text-center">
      {token.kind === 'native' ? (
        <ChainLogo chain={chain} size={28} />
      ) : (
        <TokenLogo symbol={token.symbol} size={28} />
      )}
      <span className="text-sm font-semibold leading-4 text-ink">
        {token.symbol}
      </span>
      <span className="max-w-full truncate text-sm leading-4 text-muted-foreground">
        {chainConfig(chain).displayName}
      </span>
    </span>
  );
  const connector = (
    <span
      aria-hidden="true"
      className={`bawa-route-connector${flowing ? ' bawa-route-flowing' : ''}`}
    />
  );
  return (
    <section
      aria-label="Route"
      data-swap-route={state}
      className="space-y-2 rounded-flat-sm border border-ink bg-paper p-3"
    >
      <div className="flex items-start justify-between gap-2">
        {node(fromChain, fromToken)}
        {connector}
        <span className="flex min-w-0 flex-col items-center gap-1 pt-1 text-center">
          <span className="rounded-full border border-ink bg-sun px-3 py-1 text-sm font-semibold leading-4 text-ink">
            {providerLabel}
          </span>
          {providerDetail !== null && (
            <span className="max-w-full truncate text-sm leading-4 text-muted-foreground">
              {providerDetail}
            </span>
          )}
        </span>
        {connector}
        {node(toChain, toToken)}
      </div>
      <p aria-live="polite" className="text-center text-sm text-muted-foreground">
        {statusText}
      </p>
    </section>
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
  // Iter59: the raw slice kept trailing zeros ("1000.000000")
  // and read dust as "0.000000"; the capped formatter trims
  // and keeps a nonzero dust minimum visible.
  return `${formatNativeAmountCapped(baseUnits, decimals, 6)} ${symbol}`;
}
/** C-3: a bridge ETA in seconds reads as "About 900 seconds" for a
    15-minute bridge. Minutes once it reaches a minute, rounded to the
    nearest — seconds below that, with the singular kept. */
function formatDurationSeconds(seconds: number): string {
  // Iter57: a malformed duration never renders as text.
  if (!Number.isFinite(seconds) || seconds <= 0) return '—';
  // Iter58: whole units only, and hours/days once minutes
  // stop reading naturally (a day was "About 1440 minutes",
  // the parser cap about 10080).
  const wholeSeconds = Math.max(1, Math.round(seconds));
  if (wholeSeconds < 60) {
    return `About ${wholeSeconds} second${wholeSeconds === 1 ? '' : 's'}`;
  }
  const minutes = Math.round(wholeSeconds / 60);
  if (minutes < 60) {
    return `About ${minutes} minute${minutes === 1 ? '' : 's'}`;
  }
  const hours = Math.round(minutes / 60);
  if (hours < 24) {
    return `About ${hours} hour${hours === 1 ? '' : 's'}`;
  }
  const days = Math.round(hours / 24);
  return `About ${days} day${days === 1 ? '' : 's'}`;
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

// Iter60: a quote clock time, or an honest unknown. The raw
// form rendered "Invalid Date" for a malformed stamp at four
// sites (refuel, LI.FI, STON.fi deadline and signed-order
// validity).
function formatQuoteClock(ms: number): string {
  // Iter63: the time alone, with seconds, read as today — a
  // STON.fi deadline or signed-order validity tomorrow named
  // only its clock time. The date shows when not today.
  return formatClockTime(ms) ?? 'an unknown time';
}

// Iter60: the slippage setting displayed raw, so a typed
// 0.30000000000000004 read back at full float length in three
// places. Four decimal places is past the basis-point
// precision the setting is used at; trailing zeros trim.
function formatSlippagePct(pct: number): string {
  // Iter61: a malformed stored value rendered "-0" (tiny
  // negative) or "1e+21" (huge); the setting only ever
  // holds a plain percent, anything else is unknown.
  if (!Number.isFinite(pct) || pct < 0 || pct > 100) return '—';
  if (pct > 0 && pct < 0.00005) return '<0.0001';
  return pct
    .toFixed(4)
    .replace(/0+$/, '')
    .replace(/\.$/, '');
}

// Iter60: Number(value) accepted hex ("0x2" = 2%),
// scientific and signed forms in a plain percent field. A
// percent is a plain decimal; anything else is invalid and
// the last valid setting stays in effect.
function parseCustomSlippage(value: string): number | null {
  const trimmed = value.trim();
  // Iter76: the same decimal comma a decimal keyboard offers
  // (2,5) and folded local digits read as the percent typed;
  // a leading sign stays refused (iter60).
  if (trimmed.startsWith('+') || trimmed.startsWith('-')) return null;
  const canonical = canonicalDecimalAmountText(trimmed);
  if (canonical === null) return null;
  const parsed = Number(canonical);
  return Number.isFinite(parsed) && parsed >= 0.1 && parsed <= 5
    ? parsed
    : null;
}

// Iter60: refuel USD figures used toFixed(2) raw — ungrouped
// beside grouped totals, exponential at 1e21, and "$Infinity"
// when amount times price overflowed. Grouped, and omitted
// when the figure is not a finite non-negative number.
function formatRefuelUsd(value: number | null | undefined): string | null {
  if (value === null || value === undefined) return null;
  if (!Number.isFinite(value) || value < 0) return null;
  return `$${value.toLocaleString('en-GB', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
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

/** Velora quote result for the comparison (null until a quote is attempted). */
type VeloraState = VeloraQuoteResult | null;

/** EVM swap execution: Review → (Approve where an ERC-20 allowance
    is short) → Swap → submitted → confirmed. The reviewed minimum
    received is carried through so the fresh re-quote at Swap time
    can refuse when the market moved below it. */
type SwapExecutionState =
  | { status: 'idle' }
  | {
      status: 'review';
      provider: 'lifi' | 'velora';
      exec: ExecutableSwapTx;
      toAmountMinBaseUnits: string;
      /** Native swaps need no approval; a token swap checks the
          router's allowance for the exact amount. 'unavailable'
          means the allowance could not be read — Approve is still
          offered, and the re-read after it decides. */
      allowance:
        | { kind: 'native' }
        | { kind: 'checking' }
        | { kind: 'covered'; allowanceBaseUnits: string }
        | { kind: 'short'; allowanceBaseUnits: string }
        | { kind: 'unavailable' };
      /** B18: delegated-account (EIP-7702) warning, when the
          sender or recipient carries delegation code. */
      delegationWarning?: string;
    }
  | {
      status: 'approving';
      provider: 'lifi' | 'velora';
      exec: ExecutableSwapTx;
      toAmountMinBaseUnits: string;
      /** The approval transaction's hash once broadcast, else null. */
      approvalTxHash: string | null;
      approvalExplorerUrl: string | null;
    }
  | {
      status: 'ready';
      provider: 'lifi' | 'velora';
      exec: ExecutableSwapTx;
      toAmountMinBaseUnits: string;
      delegationWarning?: string;
    }
  | {
      status: 'swapping';
      provider: 'lifi' | 'velora';
      exec: ExecutableSwapTx;
      toAmountMinBaseUnits: string;
    }
  | {
      status: 'submitted';
      provider: 'lifi' | 'velora';
      txHash: string;
      explorerUrl: string | null;
    }
  | {
      status: 'confirmed';
      provider: 'lifi' | 'velora';
      txHash: string;
      explorerUrl: string | null;
    }
  | {
      status: 'unknown';
      provider: 'lifi' | 'velora';
      txHash: string;
      explorerUrl: string | null;
    }
  | {
      status: 'error';
      reason: string;
      /** The failed/submitted transaction, when one exists — the
          error card links to the explorer instead of only naming it. */
      txHash?: string;
      explorerUrl?: string | null;
    };

/** STON.fi TON order broadcast: idle until a signed order is
    broadcast, then the submitted hash + explorer link. Confirmation
    is not tracked for TON here (the tracker needs address + lt +
    hash, not a hash alone), so the submitted state says so and
    points at the explorer. */
type StonfiBroadcastState =
  | { status: 'idle' }
  | { status: 'broadcasting' }
  | {
      status: 'submitted';
      messageHash: string;
      explorerUrl: string;
    }
  | { status: 'error'; reason: string };

/** STON.fi HTLC disclosure (1A-F18): after the order is broadcast,
    the settlement is claimed by revealing the secret. The secret is
    loaded from the vault-backed store only when the user asks for
    it — it is never shown before broadcast, and the revealed value
    is copied only through the sensitive CopyButton (auto-cleared). */
type StonfiDisclosureState =
  | { status: 'idle' }
  | { status: 'revealing' }
  | { status: 'revealed'; secretHex: string }
  | { status: 'error'; reason: string };

/** STON.fi TON order signing, then broadcast (swap-execution lane):
    sign offline, then Broadcast order sends the signed BoC through
    TonCenter. */
type StonfiSignState =
  | { status: 'idle' }
  | { status: 'signing' }
  | {
      status: 'signed';
      messageHash: string;
      messageCount: number;
      validUntil: number;
      from: string;
      /**
       * Hex of the generated HTLC secret — shown only by the
       * disclosure step, after broadcast (1A-F18). DA-013: it is
       * persisted encrypted under the vault key the moment the order
       * is signed (see wallet/stonfi-htlc-secrets), so it survives a
       * parameter change or unmount.
       */
      htlcSecretHex: string | null;
      /**
       * True when the secret above was persisted to the vault-backed
       * store (or when there is no secret — a swap settlement). False
       * means the save failed: the order must not be broadcast, or a
       * broadcast settlement would be unclaimable.
       */
      secretPersisted: boolean;
      /** The signed BoC, base64 — held in memory for the Broadcast
          order step, never shown or stored. */
      signedBocBase64: string;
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

/* Broadcast-outcome classification: wallet/broadcast-outcome.ts
   (shared with Send; unknown = check first, never blind retry). */

// Launch-loop-again iter9: the typed amount survives in-app
// navigation away and back (sessionStorage only, dies with the
// tab, cleared while locked). It used to be silently discarded.
const SWAP_DRAFT_KEY = 'bawa:swap-draft-amount';
function readSwapDraft(
  devnet: boolean,
  account: number | null,
): { amount: string; cleared: boolean } {
  try {
    const raw = sessionStorage.getItem(SWAP_DRAFT_KEY);
    // Iter48: bound the raw draft before parsing it; an
    // oversized draft reads as cleared, never restored.
    if (raw === null || raw === '') return { amount: '', cleared: false };
    if (raw.length > 1_024) return { amount: '', cleared: true };
    try {
      const parsed = JSON.parse(raw) as Partial<{ amount: string }>;
      if (typeof parsed.amount === 'string' && parsed.amount.length <= 100) {
        const cleared =
          parsed.amount.trim() !== '' &&
          !draftStampMatches(parsed, devnet, account);
        return { amount: cleared ? '' : parsed.amount, cleared };
      }
    } catch {
      // Legacy plain-string draft: unstamped, so cleared (safe side).
    }
    return { amount: '', cleared: raw.trim() !== '' };
  } catch {
    return { amount: '', cleared: false };
  }
}

export function SwapScreen() {
  const { vaultState, vaultAddresses, addresses, vaultAccount, balances, tokenBalances, devnetEnabled, enabledChains, setChainEnabled, refreshBalances, refreshTokenBalances, history, receiveIndexForAddress: receiveIndexForAddressRaw } =
    useWallet();
  // W-03 follow-up: the HD receive index of the address a swap /
  // refuel signs from — 0 for the main address, the discovered index
  // for a rotated / scanned address (send.tsx derives it the same
  // way from the address itself, never from separate state).
  const receiveIndexForAddress = receiveIndexForAddressRaw ?? ((): number | null => 0);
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
    assetFromParam.length <= 32 &&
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
    // Iter48: bound the token parameter before case folding.
    if (
      assetFromChain === null ||
      assetTokenParam === null ||
      assetTokenParam.length > 256
    ) {
      return nativeChoice(initialFromChain);
    }
    const needle = assetTokenParam;
    return (
      tokenChoicesFor(initialFromChain).find(
        (choice) =>
          choice.kind === 'token' &&
          (choice.symbol.toLowerCase() === needle.toLowerCase() ||
            sameContract(initialFromChain, choice.contract, needle)),
      ) ?? nativeChoice(initialFromChain)
    );
  });
  const [toToken, setToToken] = useState<SwapTokenChoice>(() =>
    nativeChoice(initialToChain),
  );
  const [initialSwapDraft] = useState(() =>
    vaultState === 'locked'
      ? { amount: '', cleared: false }
      : readSwapDraft(devnetEnabled, vaultAccount?.account ?? null),
  );
  const [amount, setAmount] = useState(initialSwapDraft.amount);
  useEffect(() => {
    try {
      if (vaultState === 'locked' || amount === '') {
        sessionStorage.removeItem(SWAP_DRAFT_KEY);
      } else {
        sessionStorage.setItem(
          SWAP_DRAFT_KEY,
          JSON.stringify({
            amount,
            devnet: devnetEnabled,
            account: vaultAccount?.account ?? null,
          }),
        );
      }
    } catch {
      // Draft retention is best-effort; storage may be unavailable.
    }
  }, [amount, vaultState, devnetEnabled, vaultAccount?.account]);
  // Lane 3A: slippage tolerance for LI.FI + Velora quotes, in
  // percent. Default 1% — the old hardcoded value for both
  // providers. STON.fi orders keep their own 1% limit (see the
  // control's note); the tolerance never reaches them.
  const [slippagePct, setSlippagePct] = useState(LIFI_SLIPPAGE * 100);
  const [customSlippage, setCustomSlippage] = useState('');
  const slippageDecimal = slippagePct / 100;
  const slippageBps = Math.round(slippagePct * 100);
  // The custom slippage field: valid only between 0.1% and 5%. An
  // invalid value changes nothing — the last valid setting stays in
  // effect and the error says so.
  const customSlippageError =
    customSlippage.trim() === ''
      ? null
      : parseCustomSlippage(customSlippage) !== null
        ? null
        : 'Slippage must be between 0.1% and 5%. Your last valid setting still applies.';

  function handleSlippagePreset(pct: number): void {
    setSlippagePct(pct);
    setCustomSlippage('');
  }

  function handleCustomSlippage(value: string): void {
    setCustomSlippage(value);
    const parsed = parseCustomSlippage(value);
    if (parsed !== null) {
      setSlippagePct(parsed);
    }
  }
  // Launch-loop-again iter10: a hand-typed recipient survives
  // in-app navigation (sessionStorage, cleared while locked). It
  // used to reset silently to the wallet's own address.
  const [recipient, setRecipient] = useState(() => {
    // Iter44: bound the restored draft to a real address field.
    try {
      const draft = sessionStorage.getItem('bawa:swap-draft-recipient') ?? '';
      return draft.length <= 512 ? draft : '';
    } catch { return ''; }
  });
  // S3: whether the user has typed in the recipient field. The
  // "Recipient address is required." error reads as a fault on a
  // pristine form when the wallet has no address on the To chain
  // (watch-only + non-EVM destination) — the error shows only once
  // the field has been touched. The Get quote button's reason line
  // still names the missing recipient before that, and the
  // quoteDisabledReason itself is untouched.
  const [recipientTouched, setRecipientTouched] = useState(false);
  const [quoteState, setQuoteState] = useState<QuoteState>({ status: 'idle' });
  // Batch C (owner order): one page — the form never collapses and
  // is never split into steps. From, To, recipient, route visual
  // and the one primary button stay visible together; a live quote
  // updates the route in place instead of replacing the form.
  const [slippageOpen, setSlippageOpen] = useState(false);
  // Density fix (2026-12-14): chain/search/token choice lives in a
  // picker sheet opened from the selector pill; recipient is a
  // truncated row until Edit. Closed sheets are hidden + inert so
  // nothing invisible stays focusable.
  const [pickerSide, setPickerSide] = useState<'from' | 'to' | null>(null);
  const pickerRef = useRef<HTMLDivElement | null>(null);
  const pickerTriggerRefs = useRef<{
    from: HTMLButtonElement | null;
    to: HTMLButtonElement | null;
  }>({ from: null, to: null });
  // Iter71: the picker declared role=dialog aria-modal=true but
  // was a modal in name only — opening it left focus on the
  // trigger, Tab walked the swap form behind it before reaching
  // the picker, Escape closed it while focus sat behind it with
  // no return, and body scroll stayed live. It now behaves like
  // the Dialog component and the More sheet: focus moves in,
  // Tab is trapped, Escape closes, body scroll locks, and focus
  // returns to the trigger that opened it. (Iter8 added Escape;
  // this completes the pattern.)
  // Iter74: Back closes the token picker instead of leaving Swap
  // and its typed amount (see overlay-history).
  useOverlayBackToClose(pickerSide !== null, () => setPickerSide(null));
  useEffect(() => {
    if (pickerSide === null) return undefined;
    const side = pickerSide;
    const dialog = pickerRef.current;
    if (dialog === null) return undefined;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    dialog.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.stopPropagation();
        setPickerSide(null);
        return;
      }
      if (event.key !== 'Tab') return;
      const focusable = Array.from(
        dialog.querySelectorAll(FOCUSABLE_SELECTOR),
      ).filter((el) => isTrapFocusable(el as HTMLElement)) as HTMLElement[];
      if (focusable.length === 0) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (first === undefined || last === undefined) return;
      if (document.activeElement === dialog) {
        event.preventDefault();
        (event.shiftKey ? last : first).focus();
      } else if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };
    document.addEventListener('keydown', onKeyDown, true);
    return () => {
      document.removeEventListener('keydown', onKeyDown, true);
      document.body.style.overflow = previousOverflow;
      pickerTriggerRefs.current[side]?.focus();
    };
  }, [pickerSide]);
  // Launch-loop-again iter9: Escape closes the slippage
  // disclosure too, like every picker and sheet.
  useEffect(() => {
    if (!slippageOpen) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setSlippageOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [slippageOpen]);
  const [recipientEditing, setRecipientEditing] = useState(() => {
    try { return (sessionStorage.getItem('bawa:swap-draft-recipient') ?? '') !== ''; } catch { return false; }
  });
  // Launch-loop-again iter12: Escape closes the recipient editor,
  // like the slippage disclosure and token picker. It used to stay
  // open with focus on Done, reading as a keyboard trap.
  useEffect(() => {
    if (!recipientEditing) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setRecipientEditing(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [recipientEditing]);
  // Phase 4 (3B F15): non-blocking warning when the token being
  // received is on no verified token list.
  const [swapRiskWarning, setSwapRiskWarning] = useState<string | null>(null);
  const [relayState, setRelayState] = useState<RelayState>(null);
  const [stonfiState, setStonfiState] = useState<StonfiState>(null);
  // Phase 9 (9B-1): the from amount the STON.fi quote was fetched
  // for, base units. The sign step binds the built order's attached
  // TON to this reviewed amount — never to the live input, which the
  // user may have edited since the quote landed. Cleared with the
  // quote itself (same effect, same fetch).
  const [stonfiQuotedFromAmount, setStonfiQuotedFromAmount] = useState<
    string | null
  >(null);
  const [veloraState, setVeloraState] = useState<VeloraState>(null);
  const [stonfiSignState, setStonfiSignState] =
    useState<StonfiSignState>({ status: 'idle' });
  const [stonfiBroadcastState, setStonfiBroadcastState] =
    useState<StonfiBroadcastState>({ status: 'idle' });
  // 1A-F18: the disclosure step for a broadcast STON.fi order — the
  // secret is revealed only after broadcast, on the user's tap.
  const [stonfiDisclosureState, setStonfiDisclosureState] =
    useState<StonfiDisclosureState>({ status: 'idle' });
  // DA-013: metadata of a settlement secret saved for the current quote
  // (survives a parameter change or unmount — the signed panel does not).
  const [storedHtlcSecret, setStoredHtlcSecret] =
    useState<StoredHtlcSecretMeta | null>(null);
  const [execState, setExecState] = useState<SwapExecutionState>({
    status: 'idle',
  });
  const [refuelChainsState, setRefuelChainsState] =
    useState<RefuelChainsState>({ status: 'idle' });
  // Batch C: refuel reads the ONE form — same From/To/amount as the
  // swap. There is no second refuel form below the fold any more.
  const refuelFromChain = fromChain;
  const refuelToChain = toChain;
  const refuelAmount = amount;
  const [refuelQuoteState, setRefuelQuoteState] =
    useState<RefuelQuoteState>({ status: 'idle' });
  const [refuelExecuteState, setRefuelExecuteState] =
    useState<RefuelExecuteState>({ status: 'idle' });
  // Batch C: the route visual shows the live quote age — a 1 s tick
  // while either quote is live (swap or refuel). The tick only
  // re-renders; auto-refresh below re-quotes before staleness.
  const [quoteNowMs, setQuoteNowMs] = useState(() => Date.now());
  useEffect(() => {
    if (quoteState.status !== 'ok' && refuelQuoteState.status !== 'ok') return;
    const interval = setInterval(() => {
      if (!document.hidden) setQuoteNowMs(Date.now());
    }, 1_000);
    return () => clearInterval(interval);
  }, [quoteState.status, refuelQuoteState.status]);
  // Silent auto-refresh in flight: the old quote stays on screen
  // (route shows loading) until the fresh one lands — never a
  // skeleton flash, never a false figure.
  const [quoteRefreshing, setQuoteRefreshing] = useState(false);
  const [refuelRefreshing, setRefuelRefreshing] = useState(false);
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
  // W-03 follow-up: the HD receive index the swap signs from —
  // derived from the From address itself, so a swap from a
  // discovered address signs with that address's key (index 0 when
  // the From address is the main address or unknown).
  const swapSigningIndex =
    fromAddress === null
      ? 0
      : (receiveIndexForAddress(fromChain, fromAddress) ?? 0);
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
  // B2 (bug hunt 2026-12-13): a watch-only-only session can price a
  // quote but can never sign one. Say so up front (banner below)
  // and keep the primary button disabled at the review/sign step
  // with the reason, instead of letting the user walk the whole
  // quote flow before discovering it cannot complete.
  const isWatchOnlyOnly = vaultState === 'no-vault' && hasWatchOnlyAddress;

  // S3: fiat equivalent under the amount (Send's pattern, same
  // hooks). The native feed covers the native coin, the token feed
  // covers the From token only — both read the dashboard's shared
  // price cache first, so opening Swap adds no fresh CoinGecko call
  // while the cache is fresh. The From token's record comes from
  // DEFAULT_TOKENS, the same list the chips are built from, so the
  // price lookup can never name a token the screen does not offer.
  const fromTokenRecord = useMemo(
    () =>
      fromToken.kind === 'token'
        ? (DEFAULT_TOKENS.find(
            (token) =>
              token.chain === fromChain &&
              sameContract(token.chain, token.contract, fromToken.contract),
          ) ?? null)
        : null,
    [fromChain, fromToken],
  );
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  usePriceFeedAutoRefresh(pricesState.status, refreshPrices);
  const priceTokenList = useMemo(
    () => (fromTokenRecord === null ? [] : [fromTokenRecord]),
    [fromTokenRecord],
  );
  const { state: tokenPricesState, refresh: refreshTokenPrices } =
    useTokenPrices(priceTokenList);
  usePriceFeedAutoRefresh(tokenPricesState.status, refreshTokenPrices);
  useEffect(() => {
    if (fromTokenRecord === null) return;
    if (
      tokenPricesState.entries[tokenKeyOf(fromTokenRecord)] !== undefined
    )
      return;
    refreshTokenPrices();
  }, [fromTokenRecord, tokenPricesState.entries, refreshTokenPrices]);
  const fromPriceEntry: PriceEntry | undefined =
    fromToken.kind === 'token'
      ? fromTokenRecord === null
        ? undefined
        : tokenPricesState.entries[tokenKeyOf(fromTokenRecord)]
      : pricesState.entries[fromChain];
  // Fiat equivalent of a base-units amount, from the live feed.
  // Mainnet only: devnet test tokens have no value. Null when there
  // is no fresh quote or the amount does not convert — never an
  // invented dollar figure. (Send's helper, same shape.)
  function fiatTextForBaseUnits(
    valueBaseUnits: string,
    decimals: number,
    entry: PriceEntry | undefined,
  ): string | null {
    if (devnetEnabled) return null;
    if (entry === undefined || entry.status !== 'fresh') return null;
    if (!isFreshQuote(entry.quote, Date.now())) return null;
    // L-28: fiatMinorUnitsForUsdPrice returns null for an unpriceable (too large)
    // value instead of throwing — no try/catch needed here any more.
    const minorUnits = fiatMinorUnitsForUsdPrice(
      valueBaseUnits,
      decimals,
      entry.quote.usdPrice,
    );
    if (minorUnits === null) return null;
    return `≈ ${formatFiatUSD(minorUnits)}`;
  }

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
  useEffect(() => {
    try {
      if (recipient === '' || recipient === lastAutoRecipient.current) {
        sessionStorage.removeItem('bawa:swap-draft-recipient');
      } else {
        sessionStorage.setItem('bawa:swap-draft-recipient', recipient);
      }
    } catch { /* storage unavailable */ }
  }, [recipient]);

  // A quote belongs to one exact request: changing either side, the
  // amount, the recipient or the slippage clears it, so nobody acts
  // on a stale one.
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
    setStonfiQuotedFromAmount(null);
    setVeloraState(null);
    setStonfiSignState({ status: 'idle' });
    setStonfiBroadcastState({ status: 'idle' });
    setStonfiDisclosureState({ status: 'idle' });
    setExecState({ status: 'idle' });
  }, [fromChain, toChain, fromToken, toToken, amount, recipient, slippagePct, devnetEnabled, vaultAccount?.account]);

  // Iter25: a network-mode flip must never leave a mainnet quote
  // standing under a "Devnet test" header (or a devnet-era amount
  // under Mainnet). The quote-clear effect above now keys on
  // devnetEnabled too; this clears the amount and says so, both
  // directions, mirroring Send iter24.
  const [modeChangeNote, setModeChangeNote] = useState(
    initialSwapDraft.cleared
      ? 'Network mode or account changed while you were away. Amount and quote cleared — check the pair and recipient before swapping.'
      : '',
  );
  const lastDevnetEnabled = useRef(devnetEnabled);
  useEffect(() => {
    if (lastDevnetEnabled.current === devnetEnabled) return;
    lastDevnetEnabled.current = devnetEnabled;
    if (amount.trim() === '') return;
    setAmount('');
    setModeChangeNote(
      devnetEnabled
        ? 'Network mode changed to devnet test. Amount and quote cleared — quotes are for mainnet.'
        : 'Network mode changed to mainnet. Amount cleared — check the pair and recipient before swapping real funds.',
    );
  }, [devnetEnabled, amount]);

  // Iter26: an account switch must never leave a quote requested
  // from the previous account standing under the new one. The
  // quote-clear effect above now keys on the account too; this
  // clears the amount and says so, mirroring the mode flip.
  const accountIndex = vaultAccount?.account ?? null;
  const lastAccountIndex = useRef(accountIndex);
  useEffect(() => {
    if (lastAccountIndex.current === accountIndex) return;
    lastAccountIndex.current = accountIndex;
    if (amount.trim() === '') return;
    setAmount('');
    setModeChangeNote(
      'Account changed. Amount and quote cleared — check the pair and recipient before swapping.',
    );
  }, [accountIndex, amount]);

  // DA-013: when the current quote already has a settlement secret saved
  // (signed before a parameter change or unmount wiped the panel), say
  // so — the secret was not lost with the signed state.
  useEffect(() => {
    const quoteId =
      stonfiState?.status === 'ok' ? stonfiState.quote.quoteId : null;
    if (quoteId === null) {
      setStoredHtlcSecret(null);
      return;
    }
    setStoredHtlcSecret(
      listStoredHtlcSecrets().find((entry) => entry.quoteId === quoteId) ??
        null,
    );
  }, [stonfiState]);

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
  // S3: the balance caps at 6 fraction digits (the shared capped
  // helper, truncated never rounded up) — the full 18-decimal
  // native balance wrapped the line and read as noise
  // ("5.801590281237777884 ETH"). The exact balance is what the
  // quote guard compares against, underneath.
  // Deep Audit 3 (B-N2): the value used to read "Balance
  // unavailable" and rendered as "Balance: Balance unavailable"
  // under the "Balance:" label — the bare "unavailable" reads
  // "Balance: unavailable" instead.
  const fromBalanceText = fromBalanceLoading
    ? 'Loading balance…'
    : fromBalanceBaseUnits === null
      ? 'unavailable'
      : formatNativeWithSymbolCapped(
          fromBalanceBaseUnits,
          fromToken.decimals,
          fromToken.symbol,
        );

  const amountBaseUnits =
    amount.trim() === '' ? null : decimalToBaseUnits(amount, fromToken.decimals);
  // S3: fiat equivalent of the typed amount, under the field
  // (Send's pattern). Null while empty, unpriced or devnet — the
  // field shows nothing rather than an invented dollar figure.
  const amountFiatText =
    amountBaseUnits === null
      ? null
      : fiatTextForBaseUnits(
          amountBaseUnits,
          fromToken.decimals,
          fromPriceEntry,
        );
  // S3: Max, Send's pattern. A token swap pays gas in the native
  // coin, so the full token balance is spendable. A native swap pays
  // gas from the same balance, and the gas is not known until the
  // quote lands — so Max stays disabled for the native coin rather
  // than filling an amount the swap itself could not afford.
  const maxInfo =
    fromToken.kind === 'token'
      ? fromBalanceBaseUnits === null
        ? {
            enabled: false as const,
            reason: 'Max is unavailable while the balance is loading.',
          }
        : {
            enabled: true as const,
            maxBaseUnits: fromBalanceBaseUnits,
          }
      : {
          enabled: false as const,
          reason:
            'Max is for tokens — a native swap keeps some balance for gas.',
        };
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
  // Row 2.18: the swap recipient gets the same lookalike check as
  // Send. Known = own addresses on the destination chain, address
  // book, history counterparties, dismissed, public labels. A
  // lookalike recipient blocks quoting until the user uses the known
  // address or acknowledges this exact recipient.
  const [lookalikeAcknowledged, setLookalikeAcknowledged] = useState('');
  const recipientRecognition = recogniseAddress(
    recipient,
    buildKnownAddresses(
      vaultAddresses[toChain] ?? [],
      readAddressBook()
        .filter((entry) => entry.chain === toChain)
        .map((entry) => ({ address: entry.address, label: entry.label })),
      (history?.[toChain]?.txs ?? [])
        .map((tx) => tx.counterparty)
        .filter((address): address is string => address !== null),
      lookalikeFamily(toChain),
      readDismissedLookalikes(),
    ),
    lookalikeFamily(toChain),
  );
  const lookalikeBlocked =
    recipientRecognition.state === 'lookalike' &&
    lookalikeAcknowledged !== recipient.trim();
  // S3: the error under the field shows only once the field has
  // been touched — see recipientTouched. The button's reason line
  // still names a missing recipient before that.
  const showRecipientError = recipientTouched && recipientError !== null;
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
  // Batch C mode detection, from the token/chain selection alone: a
  // native coin to a native coin on a different EVM network is a
  // gas refuel candidate (gas.zip deposits sign from EVM only, and
  // Solana is not a gas.zip destination). The live gas.zip chain
  // list then decides: listed chains and an amount within the
  // $0.25-$50 limit run as refuel; above the limit, or unlisted,
  // the same selection runs as a swap/bridge instead — the primary
  // button label follows. While the list loads, neither quote
  // fires, so no swap quote is shown for a refuel pair or the
  // reverse.
  // P2.4: gas.zip is an unverified path (provider-named deposit
  // address), off by default at the library level; the screen
  // does not even enter refuel mode while it is off.
  const isRefuelCandidate =
    unverifiedPathsEnabled() &&
    fromToken.kind === 'native' &&
    toToken.kind === 'native' &&
    fromChain !== toChain &&
    fromConfig.evmChainId !== null &&
    toChain !== 'sol' &&
    gasZipChainIdFor(fromChain) !== null &&
    gasZipChainIdFor(toChain) !== null &&
    !devnetEnabled;
  const refuelChainsLoading =
    isRefuelCandidate &&
    (refuelChainsState.status === 'idle' ||
      refuelChainsState.status === 'loading');
  const refuelLivePriceUsd =
    refuelChainsState.status === 'ok'
      ? (refuelChainsState.chains.find(
          (entry) => entry.chainId === gasZipChainIdFor(fromChain),
        )?.priceUsd ?? null)
      : null;
  const refuelPairListed =
    refuelChainsState.status === 'ok' &&
    refuelChainsState.chains.some(
      (entry) =>
        entry.chainId === gasZipChainIdFor(fromChain) &&
        entry.inbound &&
        entry.mainnet,
    ) &&
    refuelChainsState.chains.some(
      (entry) =>
        entry.chainId === gasZipChainIdFor(toChain) && entry.mainnet,
    );
  const candidateEstimatedUsd =
    amount.trim() === '' ||
    refuelLivePriceUsd === null ||
    Number.isNaN(Number(amount))
      ? null
      : Number(amount) * refuelLivePriceUsd;
  const isRefuelMode =
    isRefuelCandidate &&
    refuelPairListed &&
    (candidateEstimatedUsd === null ||
      candidateEstimatedUsd <= GASZIP_MAX_USD_PER_CHAIN);
  const quoteDisabledReason = isRefuelMode || refuelChainsLoading
    ? 'Refuel route — use the refuel quote.'
    : devnetEnabled
      ? 'Quotes are for mainnet. Switch off devnet test mode to get a quote.'
    : fromAddress === null
      ? `Your wallet has no address on ${fromConfig.displayName}.`
      : amount.trim() === ''
        ? 'Enter an amount to get a quote.'
        : amountBlockingError !== null
          ? amountBlockingError
          : isSamePair
              ? 'Choose a different token or network'
              : recipientError !== null
                ? recipientError
                : lookalikeBlocked
                  ? 'Check the recipient — lookalike address.'
                  : null;
  const quoteBusy = quoteState.status === 'loading';

  async function handleGetQuote(silent = false): Promise<void> {
    if (quoteDisabledReason !== null || quoteBusy) return;
    if (amountBaseUnits === null || fromAddress === null) return;
    lastAutoQuoteKey.current = [
      fromChain,
      toChain,
      choiceKey(fromToken),
      choiceKey(toToken),
      amount,
      recipient,
      String(slippagePct),
    ].join('|');
    const id = ++requestId.current;
    if (silent) {
      setQuoteRefreshing(true);
    } else {
      setQuoteState({ status: 'loading' });
    }
    setSwapRiskWarning(null);
    // Phase 4 (3B F15): risk-check before any quote is fetched — a
    // banned token refuses the quote outright; an unverified token
    // still quotes, with a warning on the quote card.
    const risk = await checkSwapTokenRisk({
      fromChain,
      toChain,
      fromToken,
      toToken,
    });
    if (requestId.current !== id) return;
    if (risk.status === 'blocked') {
      setQuoteRefreshing(false);
      if (!silent) {
        setQuoteState({ status: 'unavailable', reason: risk.reason });
      }
      return;
    }
    if (risk.status === 'unverified') {
      setSwapRiskWarning(risk.reason);
    }
    const result: SwapQuoteResult = await fetchSwapQuote({
      fromChain,
      toChain,
      fromToken,
      toToken,
      fromAmountBaseUnits: amountBaseUnits,
      fromAddress,
      toAddress: recipient.trim(),
      slippage: slippageDecimal,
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
    setStonfiQuotedFromAmount(
      stonfiResult.status === 'ok' ? amountBaseUnits : null,
    );
    // Velora quotes live through the installed SDK; an uncovered
    // pair or a non-Velora chain returns no-route without touching
    // the network either.
    const veloraResult: VeloraQuoteResult = await fetchVeloraQuote({
      fromChain,
      toChain,
      fromToken,
      toToken,
      fromAmountBaseUnits: amountBaseUnits,
      fromAddress,
      slippageBps,
    });
    if (requestId.current !== id) return;
    setVeloraState(veloraResult);
    setQuoteRefreshing(false);
    if (result.status === 'ok') {
      setQuoteState({ status: 'ok', quote: result.quote, fromAmountBaseUnits: amountBaseUnits });
    } else if (silent) {
      // A failed silent refresh keeps the last true quote; its age
      // and stale marking say how old it is. Never blank it.
      return;
    } else if (result.status === 'no-route') {
      setQuoteState({ status: 'no-route' });
    } else {
      setQuoteState({ status: 'unavailable', reason: result.reason });
    }
  }

  /**
   * Sign a STON.fi TON-source order offline (Lane D, 2026-11-27):
   * build the unsigned order transaction from the live quote, fetch
   * the wallet's TON seqno, sign with the vault key. The signed BoC
   * is kept in memory for the Broadcast order step (swap-execution
   * lane) — nothing is sent until that button is tapped.
   */
  async function handleSignStonfiOrder(): Promise<void> {
    if (stonfiState?.status !== 'ok' || fromChain !== 'ton') return;
    // Lane P2: STON.fi orders are mainnet only — never sign one
    // under a devnet (testnet) TON identity/seqno.
    if (devnetEnabled) {
      setStonfiSignState({
        status: 'error',
        reason:
          'STON.fi orders are mainnet only. Switch off devnet test mode to sign this order.',
      });
      return;
    }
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
    // Phase 9 (9B-1): bind the built order to the reviewed swap. The
    // quote carries no from amount, so the amount stored with the
    // quote at fetch time is the binding — a missing one refuses
    // rather than signing unbound. Native TON attaches the swap
    // amount plus gas; a Jetton swap attaches gas only (0.4 TON in
    // the live RFQ fixture), so the allowance is 1 TON either way.
    if (stonfiQuotedFromAmount === null) {
      setStonfiSignState({
        status: 'error',
        reason:
          'This STON.fi quote has no recorded amount — fetch a fresh quote and sign that one.',
      });
      return;
    }
    const maxTotalSendNano = (
      (fromToken.kind === 'native' ? BigInt(stonfiQuotedFromAmount) : 0n) +
      BigInt(STONFI_TON_GAS_ALLOWANCE_NANO)
    ).toString();
    setStonfiSignState({ status: 'signing' });
    setStonfiBroadcastState({ status: 'idle' });
    setStonfiDisclosureState({ status: 'idle' });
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
        reason: 'TON signing is not available in this build, so the order cannot be signed.',
      });
      return;
    }
    let seqno: number;
    try {
      const inputs = await adapter.getTxInputs(fromAddress);
      if (inputs.status !== 'ok') {
        setStonfiSignState({
          status: 'error',
          reason: humanReasonMessage(inputs.reason, 'general'),
        });
        return;
      }
      if (inputs.data.kind !== 'seqno') {
        setStonfiSignState({
          status: 'error',
          reason: 'The TON network did not return the next transaction number, so the order cannot be signed.',
        });
        return;
      }
      seqno = inputs.data.seqno;
    } catch (error: unknown) {
      setStonfiSignState({
        status: 'error',
        reason:
          error instanceof Error
            ? humanReasonMessage(error.message, 'general')
            : 'TON transaction number unavailable. Try again.',
      });
      return;
    }
    let signed: Awaited<ReturnType<typeof signStonfiOrderTonOffline>>;
    try {
      // C-M04: bind the signed order to the reviewed swap — the first
      // message's target, the total attached TON, the seqno and the
      // destination recipient. The intent is built from the order just
      // built, so a swapped orderTx between build and sign refuses
      // in the signer before any key is used.
      const firstMessage = built.orderTx.messages[0];
      if (firstMessage === undefined) {
        setStonfiSignState({
          status: 'error',
          reason: 'The STON.fi order has no messages to sign.',
        });
        return;
      }
      const stonfiIntent = createTransactionIntent(
        'ton',
        firstMessage.targetAddress,
        built.orderTx.messages
          .reduce((sum, message) => sum + BigInt(message.sendAmount), 0n)
          .toString(),
        String(seqno),
        recipient.trim(),
      );
      signed = await withMnemonicAsync((mnemonic) =>
        signStonfiOrderTonOffline(
          mnemonic,
          getSessionPassphrase(),
          built.orderTx,
          seqno,
          {
            account: vaultAccount?.account ?? 0,
            maxTotalSendNano,
            intent: stonfiIntent,
            recipient: recipient.trim(),
            expectedFromAddress: fromAddress,
            expectedTargets: built.orderTx.messages.map(
              (message) => message.targetAddress,
            ),
            // A033 wave 2: required bound — a native-TON
            // source moves no jettons, so its bound is zero.
            maxJettonAmountBaseUnits:
              fromToken.kind === 'token' ? stonfiQuotedFromAmount : '0',
          },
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
    // DA-013: persist the settlement secret encrypted under the vault
    // key BEFORE the order can be broadcast — a broadcast settlement
    // without a persisted secret is unclaimable after any unmount.
    // A swap settlement has no secret (null) and needs no persistence.
    let secretPersisted = true;
    if (built.htlcSecretHex !== null) {
      try {
        await saveHtlcSecret({
          quoteId: quote.quoteId,
          messageHash: signed.messageHash,
          from: signed.from,
          validUntil: signed.validUntil,
          secretHex: built.htlcSecretHex,
        });
      } catch {
        secretPersisted = false;
      }
    }
    setStonfiSignState({
      status: 'signed',
      messageHash: signed.messageHash,
      messageCount: signed.messageCount,
      validUntil: signed.validUntil,
      from: signed.from,
      htlcSecretHex: built.htlcSecretHex,
      secretPersisted,
      signedBocBase64: signed.signedBocBase64,
    });
  }

  function handleFlip(): void {
    // The typed amount belongs to the old From token; carrying it
    // across would silently turn 1 ETH into 1 USDC.
    setAmount('');
    setFromChain(toChain);
    setToChain(fromChain);
    setFromToken(toToken);
    setToToken(fromToken);
  }

  // S3: Max fills the full token balance (Send's handleMax, same
  // exact-decimal split). Native stays disabled — see maxInfo.
  function handleMax(): void {
    if (!maxInfo.enabled) return;
    const maxBase = BigInt(maxInfo.maxBaseUnits);
    const divisor = 10n ** BigInt(fromToken.decimals);
    const whole = maxBase / divisor;
    const frac = (maxBase % divisor)
      .toString()
      .padStart(fromToken.decimals, '0')
      .replace(/0+$/, '');
    setAmount(frac ? `${whole}.${frac}` : `${whole}`);
  }

  function handleFromChainChange(chain: ChainId): void {
    setFromChain(chain);
    setFromToken(nativeChoice(chain));
  }

  function handleToChainChange(chain: ChainId): void {
    setToChain(chain);
    setToToken(nativeChoice(chain));
  }

  // ---- Refuel gas (gas.zip), integrated (Batch C) ----
  // The chain list is fetched live only when the selection is a
  // refuel candidate — never on a plain swap mount, so the swap
  // quote flow makes no extra request.
  const refuelLiveChains: GasZipChain[] =
    refuelChainsState.status === 'ok' ? refuelChainsState.chains : [];
  async function handleLoadRefuelChains(): Promise<void> {
    setRefuelChainsState({ status: 'loading' });
    const result = await fetchGasZipChains();
    setRefuelChainsState(
      result.status === 'ok'
        ? { status: 'ok', chains: result.chains }
        : { status: 'unavailable', reason: result.reason },
    );
  }

  // Load the live gas.zip chain list when the selection becomes a
  // refuel candidate (once; an unavailable list falls back to the
  // swap route and is not retried in a loop).
  useEffect(() => {
    if (isRefuelCandidate && refuelChainsState.status === 'idle') {
      void handleLoadRefuelChains();
    }
  }, [isRefuelCandidate, refuelChainsState.status]);

  const refuelFromConfig = chainConfig(refuelFromChain);
  // C1, refuel side: the deposit and destination addresses are the
  // vault address first, then the watch-only address, like the swap
  // sides above — a watch-only wallet can get a refuel quote too.
  // Only the deposit execution needs the vault (it signs).
  const refuelFromAddress = walletAddressFor(
    vaultAddresses,
    addresses,
    refuelFromChain,
  );
  // W-03 follow-up: as swapSigningIndex above, for the refuel deposit.
  const refuelSigningIndex =
    refuelFromAddress === null
      ? 0
      : (receiveIndexForAddress(refuelFromChain, refuelFromAddress) ?? 0);
  // The refuel pays gas to the form's recipient — the same address
  // the swap would pay, bound into the signing intent below.
  const refuelToAddress = recipient.trim();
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
    refuelAmountBaseUnits === null ||
    !Number.isFinite(Number(refuelAmount) * refuelDepositPriceUsd)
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
  const refuelFromBalanceBaseUnits: string | null = (() => {
    if (refuelFromBalanceEntry === undefined) return null;
    if (
      refuelFromBalanceEntry.status !== 'available' &&
      refuelFromBalanceEntry.status !== 'zero'
    )
      return null;
    return refuelFromBalanceEntry.value ?? '0';
  })();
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
  const refuelDisabledReason = !isRefuelMode
    ? 'Not a refuel pair.'
    : refuelFromAddress === null
      ? `Your wallet has no address on ${refuelFromConfig.displayName}.`
      : refuelAmount.trim() === ''
        ? 'Enter an amount to get a refuel quote.'
        : refuelAmountError !== null
          ? refuelAmountError
          : recipientError !== null
            ? recipientError
            : refuelLimitMessageText !== null
              ? refuelLimitMessageText
              : null;
  const refuelBusy = refuelQuoteState.status === 'loading';

  async function handleGetRefuelQuote(silent = false): Promise<void> {
    if (refuelDisabledReason !== null || refuelBusy) return;
    if (refuelAmountBaseUnits === null || refuelFromAddress === null) return;
    lastAutoQuoteKey.current = [
      'refuel',
      fromChain,
      toChain,
      amount,
      recipient,
    ].join('|');
    // A fresh quote retires any deposit execution for the old one.
    refuelExecuteId.current += 1;
    setRefuelExecuteState({ status: 'idle' });
    const id = ++refuelRequestId.current;
    if (silent) {
      setRefuelRefreshing(true);
    } else {
      setRefuelQuoteState({ status: 'loading' });
    }
    const result = await fetchGasZipQuote({
      fromChain: refuelFromChain,
      toChain: refuelToChain,
      fromAmountBaseUnits: refuelAmountBaseUnits,
      fromAddress: refuelFromAddress,
      toAddress: refuelToAddress,
    });
    if (refuelRequestId.current !== id) return;
    setRefuelRefreshing(false);
    if (result.status === 'ok') {
      setRefuelQuoteState({
        status: 'ok',
        quote: result.quote,
        fromAmountBaseUnits: refuelAmountBaseUnits,
      });
    } else if (silent) {
      return;
    } else if (result.status === 'no-route') {
      setRefuelQuoteState({ status: 'no-route', reason: result.reason });
    } else {
      setRefuelQuoteState({ status: 'unavailable', reason: result.reason });
    }
  }

  // P1 (Lane S4, item 10) + Batch C: the quote auto-fires on amount
  // entry — debounced 600 ms — for whichever mode the selection is
  // in (swap or refuel). The one primary button stays as the
  // explicit re-fetch / next action. The key guard stops re-firing
  // on the loading-to-done transition.
  useEffect(() => {
    if (isRefuelMode) {
      if (refuelDisabledReason !== null || refuelBusy) return;
      const key = ['refuel', fromChain, toChain, amount, recipient].join('|');
      if (lastAutoQuoteKey.current === key) return;
      const timer = setTimeout(() => {
        lastAutoQuoteKey.current = key;
        void handleGetRefuelQuote();
      }, 600);
      return () => clearTimeout(timer);
    }
    if (quoteDisabledReason !== null || quoteBusy) return;
    const key = [
      fromChain,
      toChain,
      choiceKey(fromToken),
      choiceKey(toToken),
      amount,
      recipient,
      String(slippagePct),
    ].join('|');
    if (lastAutoQuoteKey.current === key) return;
    const timer = setTimeout(() => {
      void handleGetQuote();
    }, 600);
    return () => clearTimeout(timer);
  }, [
    isRefuelMode,
    refuelDisabledReason,
    refuelBusy,
    fromChain,
    toChain,
    fromToken,
    toToken,
    amount,
    recipient,
    slippagePct,
    quoteDisabledReason,
    quoteBusy,
  ]);

  // Batch C real-time quote: while a quote is live and nothing is
  // being reviewed/signed, silently re-quote every 30 s (before the
  // ~60 s staleness bar), so the route visual and figures stay
  // current on the one page. Paused while the tab is hidden, while
  // a review/approval/signing is in flight (the reviewed minimum
  // must not move under the user), and after broadcast.
  const refreshQuoteRef = useRef<() => void>(() => {});
  refreshQuoteRef.current = () => {
    if (typeof document !== 'undefined' && document.hidden) return;
    if (isRefuelMode) {
      if (
        refuelQuoteState.status === 'ok' &&
        refuelExecuteState.status === 'idle' &&
        !refuelRefreshing
      ) {
        void handleGetRefuelQuote(true);
      }
      return;
    }
    if (
      quoteState.status === 'ok' &&
      execState.status === 'idle' &&
      stonfiSignState.status === 'idle' &&
      !quoteRefreshing
    ) {
      void handleGetQuote(true);
    }
  };
  const quoteLive =
    quoteState.status === 'ok' || refuelQuoteState.status === 'ok';
  useEffect(() => {
    if (!quoteLive) return;
    const interval = setInterval(() => refreshQuoteRef.current(), 30_000);
    return () => clearInterval(interval);
  }, [quoteLive]);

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
      // 1B-F47: the adapter's machine reason never reaches the user
      // — the file maps every other refuel error through
      // humanReasonMessage, and this one is no exception.
      setRefuelExecuteState({
        status: 'error',
        reason: humanReasonMessage(fee.reason, 'general'),
      });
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
      // A037 wave 2: the refuel deposit's gas price is capped
      // like every other signed fee figure.
      if (total / 21000n > SWAP_MAX_GAS_PRICE_WEI) {
        throw new Error('fee above ceiling');
      }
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
      setRefuelExecuteState({
        status: 'error',
        reason: humanReasonMessage(inputs.reason, 'general'),
      });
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
    // A038 wave 2: simulate the exact refuel deposit before
    // signing it, like the swap and approval transactions.
    const depositSimulation = await simulateSwapTransaction({
      chain: refuelFromChain,
      from: refuelFromAddress,
      to: ready.deposit.to,
      valueBaseUnits: ready.deposit.valueBaseUnits,
      data: ready.deposit.data,
    });
    if (refuelExecuteId.current !== execId) return;
    if (depositSimulation.status !== 'ok') {
      setRefuelExecuteState({
        status: 'error',
        reason: depositSimulation.reason,
      });
      return;
    }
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
            addressIndex: refuelSigningIndex,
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
      if (isUnknownBroadcastOutcome(reason)) {
        // The deposit may have landed: record it pending so the
        // ambiguous broadcast is not forgotten, and never offer a
        // blind retry — only a network check resolves it.
        recordPendingBroadcast({ txHash: signed.txHash, chain: refuelFromChain });
        setRefuelExecuteState({
          status: 'error',
          reason: `${markBroadcastUnknown(signed.txHash).message} Transaction hash ${signed.txHash}.`,
        });
      } else {
        setRefuelExecuteState({
          status: 'error',
          reason: humanReasonMessage(reason, 'general'),
        });
      }
      return;
    }
    if (refuelExecuteId.current !== execId) return;
    if (broadcast.status === 'unsupported') {
      setRefuelExecuteState({
        status: 'error',
        reason: humanReasonMessage(broadcast.reason, 'general'),
      });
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
  if (veloraState?.status === 'ok') {
    comparableQuotes.push({
      provider: 'velora',
      toAmountBaseUnits: veloraState.quote.toAmountBaseUnits,
      toAmountUsd: veloraState.quote.toAmountUsd,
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

  // ---- Swap execution (swap-execution lane) ----
  // The best EXECUTABLE quote: LI.FI or Velora on an EVM source
  // chain (their transaction is an EVM call). STON.fi executes only
  // from TON, through its own sign + broadcast flow. Relay never
  // executes. A best quote from a non-executable route leaves the
  // execution card to say so, honestly, instead of offering a Swap
  // button that cannot work.
  const executableQuotes: ComparableQuote[] = [];
  if (
    quoteState.status === 'ok' &&
    quoteState.quote.execution !== null &&
    lifiChainIdFor(fromChain) !== null
  ) {
    executableQuotes.push({
      provider: 'lifi',
      toAmountBaseUnits: quoteState.quote.toAmountBaseUnits,
      toAmountUsd: quoteState.quote.toAmountUsd,
    });
  }
  if (veloraState?.status === 'ok') {
    executableQuotes.push({
      provider: 'velora',
      toAmountBaseUnits: veloraState.quote.toAmountBaseUnits,
      toAmountUsd: veloraState.quote.toAmountUsd,
    });
  }
  const executableBest = selectBestRoute(executableQuotes);
  const executableProvider: 'lifi' | 'velora' | null =
    executableBest === 'lifi' || executableBest === 'velora'
      ? executableBest
      : null;
  // Deep Audit 4 (B-N4): the "Best quote" badge crowns only the best
  // EXECUTABLE quote — the same rule as the quote-table header
  // (line 3586). A best quote from a route this wallet cannot execute
  // (LI.FI from Solana, Relay always, STON.fi off TON) carries no
  // badge; the execution card below says why, honestly, instead.
  const isBestExecutableQuote = (provider: SwapProviderId): boolean => {
    if (provider === 'lifi') {
      return bestProvider === 'lifi' && executableProvider === 'lifi';
    }
    if (provider === 'velora') {
      return bestProvider === 'velora' && executableProvider === 'velora';
    }
    if (provider === 'stonfi') {
      // STON.fi executes only from TON, through its own sign +
      // broadcast flow in the comparison below.
      return bestProvider === 'stonfi' && fromChain === 'ton';
    }
    return false; // Relay never executes in this wallet.
  };
  // Deep Audit 4 (F2): whether the provider comparison is open. It
  // opens by itself only when the execution runs through it (STON.fi
  // from TON: the Sign order button lives there) — otherwise the
  // user opens it. The effect keys on the quote landing, so the 15 s
  // tick never re-opens a comparison the user just closed.
  const [compareOpen, setCompareOpen] = useState(false);
  useEffect(() => {
    if (
      quoteState.status === 'ok' &&
      bestProvider === 'stonfi' &&
      fromChain === 'ton'
    ) {
      setCompareOpen(true);
    }
  }, [quoteState.status, bestProvider, fromChain]);
  const executableMinBaseUnits: string | null =
    executableProvider === 'lifi' && quoteState.status === 'ok'
      ? quoteState.quote.toAmountMinBaseUnits
      : executableProvider === 'velora' && veloraState?.status === 'ok'
        ? veloraState.quote.toAmountMinBaseUnits
        : null;
  // S3: the EXPECTED receive for the review step — the confirm must
  // show outAmount as well as minAmount (Bitget's confirm rule).
  // Display-only, read from the same live quote the minimum comes
  // from; the execution still guards on the minimum alone.
  const executableExpectedBaseUnits: string | null =
    executableProvider === 'lifi' && quoteState.status === 'ok'
      ? quoteState.quote.toAmountBaseUnits
      : executableProvider === 'velora' && veloraState?.status === 'ok'
        ? veloraState.quote.toAmountBaseUnits
        : null;
  const executableExpectedUsd: string | null =
    executableProvider === 'lifi' && quoteState.status === 'ok'
      ? quoteState.quote.toAmountUsd
      : executableProvider === 'velora' && veloraState?.status === 'ok'
        ? veloraState.quote.toAmountUsd
        : null;

  // C1: no vault AND no watched address — there is nothing to
  // quote from. A watch-only wallet passes this gate (C3's locked
  // gate below is untouched: a locked vault still locks Swap).
  if (vaultState === 'no-vault' && !hasWatchOnlyAddress) {
    return (
      <div className="space-y-6">
        <PageHeader title="Swap" />
        <p className="text-sm leading-5 text-muted-foreground">
          No wallet yet.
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
        <PageHeader title="Swap" />
        <p className="text-sm leading-5 text-muted-foreground">
          Locked.
        </p>
        <div className="flex flex-wrap gap-3">
          <Link
            to="/lock"
            aria-label="Unlock your wallet"
            className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4"
          >
            Unlock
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

  // The rate the other way round, from the same quote — "1 USDC ≈
  // 0.000597 ETH". Display only, same exact helper.
  const quoteInverseRate =
    quoteState.status === 'ok'
      ? rateText(
          quoteState.quote.toAmountBaseUnits,
          toToken.decimals,
          toToken.symbol,
          quoteState.fromAmountBaseUnits,
          fromToken.decimals,
          fromToken.symbol,
        )
      : null;

  /**
   * Nonce + gas price for a swap (or approval) transaction. The
   * provider's gas price is used when it quoted one; otherwise the
   * adapter's live fee tiers fill it (standard tier), like the send
   * flow's tier price. A null gas price is never guessed — the
   * execution refuses with the reason instead.
   */
  async function prepareSwapTxInputs(
    exec: ExecutableSwapTx,
    from: string,
  ): Promise<
    | {
        status: 'ok';
        nonce: string;
        gasPriceBaseUnits: string;
        /**
         * W-01: the Standard tier's priority fee when the fee came
         * from the tiers. Null when the fee came from the provider
         * quote (a gas price with no priority component) — the
         * signer then uses a zero tip.
         */
        maxPriorityFeePerGasWei: string | null;
      }
    | { status: 'error'; reason: string }
  > {
    await ensureAdapters();
    const adapter = getAdapterForMode(fromChain, devnetEnabled);
    if (!adapter) {
      return {
        status: 'error',
        reason: `Swaps from ${fromConfig.displayName} cannot be prepared in this build.`,
      };
    }
    let nonce: string;
    try {
      const inputs = await adapter.getTxInputs(from);
      if (inputs.status !== 'ok') {
        return {
          status: 'error',
          reason: humanReasonMessage(inputs.reason, 'general'),
        };
      }
      if (inputs.data.kind !== 'nonce') {
        return {
          status: 'error',
          reason: `The ${fromConfig.displayName} network did not return the next transaction number, so the swap cannot be prepared.`,
        };
      }
      nonce = String(inputs.data.nonce);
    } catch (error: unknown) {
      return {
        status: 'error',
        reason:
          error instanceof Error
            ? humanReasonMessage(error.message, 'general')
            : 'Transaction nonce unavailable.',
      };
    }
    if (exec.gasPriceBaseUnits !== null) {
      return {
        status: 'ok',
        nonce,
        gasPriceBaseUnits: exec.gasPriceBaseUnits,
        maxPriorityFeePerGasWei: null,
      };
    }
    if (adapter.estimateFeeTiers === undefined) {
      return {
        status: 'error',
        reason:
          'No live gas price is available, so the swap cannot be signed yet.',
      };
    }
    try {
      const tiers = await adapter.estimateFeeTiers();
      if (tiers.status !== 'ok') {
        return { status: 'error', reason: tiers.reason };
      }
      const derived = deriveFeeTiers(
        tiers.data,
        BigInt(exec.gasLimitBaseUnits),
      );
      const standard =
        derived.find((tier) => tier.id === 'standard') ?? derived[1] ?? null;
      if (standard === null) {
        return {
          status: 'error',
          reason:
            'No live gas price is available, so the swap cannot be signed yet.',
        };
      }
      return {
        status: 'ok',
        nonce,
        gasPriceBaseUnits: standard.maxFeePerGasWei,
        maxPriorityFeePerGasWei: standard.maxPriorityFeePerGasWei,
      };
    } catch (error: unknown) {
      return {
        status: 'error',
        reason:
          error instanceof Error
            ? humanReasonMessage(error.message, 'general')
            : 'Gas price unavailable.',
      };
    }
  }

  /**
   * Review: build the executable transaction for the best provider
   * and, for an ERC-20 from-token, read the router's allowance for
   * the exact amount. LI.FI's transaction comes from its quote;
   * Velora's is built from the live price route at this moment.
   * 1A-F21: the first quote's `to` is pinned, not provider-trusted.
   * Velora's built transaction must target the price route's own
   * AugustusSwapper (`tokenTransferProxy`) — a buildTx answer that
   * points anywhere else is refused here. LI.FI is pinned per chain
   * (P2.5, wallet/lifi-diamond.ts): the quote parser refuses
   * execution unless the transaction `to` (router) and the
   * `approvalAddress` (approval spender), when named, both equal
   * the published LiFiDiamond for the source chain. The review
   * screen shows that address (`Router` row) before anything is
   * signed, and the execution-time re-quote pins `to` to the
   * reviewed value.
   */
  async function handleReviewSwap(): Promise<void> {
    if (executableProvider === null || executableMinBaseUnits === null) return;
    if (fromAddress === null || amountBaseUnits === null) return;
    if (execState.status !== 'idle' && execState.status !== 'error') return;
    const provider = executableProvider;
    const id = requestId.current;
    let exec: ExecutableSwapTx | null = null;
    if (provider === 'lifi') {
      if (quoteState.status !== 'ok' || quoteState.quote.execution === null) {
        return;
      }
      exec = normalizeSwapExecution(quoteState.quote.execution, {
        chainId: chainConfig(fromChain).evmChainId ?? undefined,
        fromAddress,
        valueBaseUnits:
          fromToken.kind === 'native' ? amountBaseUnits : '0',
        fromAmountBaseUnits: amountBaseUnits,
        toAmountMinBaseUnits: executableMinBaseUnits,
        recipient: recipient.trim(),
      });
    } else {
      if (veloraState?.status !== 'ok') return;
      const built = await buildVeloraSwapTx({
        fromChain,
        quote: veloraState.quote,
        fromToken,
        toToken,
        fromAmountBaseUnits: amountBaseUnits,
        fromAddress,
        toAddress: recipient.trim(),
        slippageBps,
      });
      if (requestId.current !== id) return;
      if (built.status !== 'ok') {
        setExecState({ status: 'error', reason: built.reason });
        return;
      }
      exec = normalizeSwapExecution(built.execution, {
        chainId: chainConfig(fromChain).evmChainId ?? undefined,
        fromAddress,
        valueBaseUnits:
          fromToken.kind === 'native' ? amountBaseUnits : '0',
        // Lane P2: the built transaction must call the PINNED
        // AugustusSwapper (live-fixture address in velora-quotes.ts),
        // not merely the address the price route named — so the
        // approval spender is pinned too.
        to: VELORA_ROUTER_ADDRESS,
        fromAmountBaseUnits: amountBaseUnits,
        toAmountMinBaseUnits: executableMinBaseUnits,
        recipient: recipient.trim(),
      });
    }
    if (exec === null) {
      setExecState({
        status: 'error',
        reason:
          'This quote cannot be executed — the provider did not return a usable transaction. Fetch a fresh quote and try again.',
      });
      return;
    }
    // B18 wave 2: surface EIP-7702 delegation on the sender
    // (and an EVM recipient) at review, before any signing.
    // An unavailable read is named, never a silent pass.
    const delegationWarning = await (async (): Promise<
      string | undefined
    > => {
      const checks: Array<[string, string]> = [['Your account', fromAddress]];
      if (/^0x[0-9a-fA-F]{40}$/.test(recipient.trim())) {
        checks.push(['The recipient', recipient.trim()]);
      }
      const warnings: string[] = [];
      for (const [label, address] of checks) {
        const result = await checkEip7702Delegation(fromChain, address);
        if (result.status === 'delegated') {
          warnings.push(
            `${label} delegates to contract code at ${result.delegate} (EIP-7702). Signatures for it carry delegate-code risk.`,
          );
        } else if (result.status === 'unavailable') {
          warnings.push(
            `${label} could not be checked for EIP-7702 delegation.`,
          );
        }
      }
      return warnings.length > 0 ? warnings.join(' ') : undefined;
    })();
    if (requestId.current !== id) return;
    if (fromToken.kind === 'native') {
      setExecState({
        status: 'review',
        provider,
        exec,
        toAmountMinBaseUnits: executableMinBaseUnits,
        allowance: { kind: 'native' },
        delegationWarning,
      });
      return;
    }
    setExecState({
      status: 'review',
      provider,
      exec,
      toAmountMinBaseUnits: executableMinBaseUnits,
      allowance: { kind: 'checking' },
      delegationWarning,
    });
    const allowance = await fetchErc20Allowance({
      chain: fromChain,
      tokenContract: fromToken.contract,
      owner: fromAddress,
      spender: exec.to,
    });
    if (requestId.current !== id) return;
    if (allowance.status !== 'ok') {
      setExecState({
        status: 'review',
        provider,
        exec,
        toAmountMinBaseUnits: executableMinBaseUnits,
        allowance: { kind: 'unavailable' },
        delegationWarning,
      });
      return;
    }
    setExecState({
      status: 'review',
      provider,
      exec,
      toAmountMinBaseUnits: executableMinBaseUnits,
      allowance: allowanceCovers(allowance.allowanceBaseUnits, amountBaseUnits)
        ? {
            kind: 'covered',
            allowanceBaseUnits: allowance.allowanceBaseUnits,
          }
        : {
            kind: 'short',
            allowanceBaseUnits: allowance.allowanceBaseUnits,
          },
      delegationWarning,
    });
  }

  /**
   * Approve: sign and broadcast approve(router, exact swap amount)
   * on the token contract — never unlimited — then wait for it to
   * confirm and re-read the allowance before offering the swap.
   * Some tokens (USDT-style) refuse an approve from a non-zero
   * allowance, so a short non-zero allowance is first reset to
   * zero in its own confirmed transaction (submitApproval) and
   * the exact-amount approval follows — otherwise the approval
   * reverts on-chain and the user pays gas for a doomed approval.
   */
  async function handleApprove(): Promise<void> {
    if (execState.status !== 'review') return;
    if (
      execState.allowance.kind !== 'short' &&
      execState.allowance.kind !== 'unavailable'
    ) {
      return;
    }
    if (fromToken.kind !== 'token') return;
    if (fromAddress === null || amountBaseUnits === null) return;
    const { provider, exec, toAmountMinBaseUnits } = execState;
    const delegationWarning = execState.delegationWarning;
    const toastHandle = beginTxLifecycleToast();
    setExecState({
      status: 'approving',
      provider,
      exec,
      toAmountMinBaseUnits,
      approvalTxHash: null,
      approvalExplorerUrl: null,
    });
    const inputs = await prepareSwapTxInputs(exec, fromAddress);
    if (inputs.status === 'error') {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason: humanReasonMessage(inputs.reason, 'general'),
      });
      return;
    }
    // Submit one approval (exact amount, never unlimited) and wait
    // for it to confirm. Returns the confirmed broadcast so the
    // caller can still link the explorer if the allowance re-check
    // fails, or null when the approval did not go through (the
    // error state is already set).
    // `nonce` is passed in because a zero-reset approval consumes a
    // nonce: the exact-amount approval that follows it must use the
    // next nonce, not the one read before the reset.
    const submitApproval = async (
      amount: string,
      nonce: string,
    ): Promise<{ txHash: string; explorerUrl: string | null } | null> => {
      let approveData: string;
      try {
        approveData = buildErc20ApproveData(exec.to, amount);
      } catch {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason: 'The approval could not be built for this token.',
        });
        return null;
      }
      // A038: simulate the exact approval before signing it.
      const approvalSimulation = await simulateSwapTransaction({
        chain: fromChain,
        from: fromAddress,
        to: fromToken.contract,
        valueBaseUnits: '0',
        data: approveData,
      });
      if (approvalSimulation.status !== 'ok') {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason: approvalSimulation.reason,
        });
        return null;
      }
      let signed: Awaited<ReturnType<typeof signEvmCalldataOffline>>;
      try {
        signed = await withMnemonicAsync((mnemonic) =>
          signEvmCalldataOffline(
            fromChain,
            mnemonic,
            getSessionPassphrase(),
            fromToken.contract,
            '0',
            approveData,
            nonce,
            ERC20_GAS_LIMIT.toString(),
            inputs.gasPriceBaseUnits,
            {
              recipient: fromToken.contract,
              addressIndex: swapSigningIndex,
              // W-01: the Standard tier's priority fee when the fee
              // came from the tiers; null (zero tip) for a provider
              // gas price.
              maxPriorityFeePerGasWei:
                inputs.maxPriorityFeePerGasWei ?? undefined,
              intent: createTransactionIntent(
                fromChain,
                fromToken.contract,
                '0',
                nonce,
                fromToken.contract,
              ),
            },
          ),
        );
      } catch (error: unknown) {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason:
            error instanceof Error &&
            error.message === 'Vault is not unlocked.'
              ? 'Your wallet is locked. Unlock it to approve the swap.'
              : 'The approval could not be signed.',
        });
        return null;
      }
      if (!signed.ok) {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason: humanReasonMessage(signed.reason, 'general'),
        });
        return null;
      }
      // 1A-F30: post-sign verification, mirroring the refuel deposit
      // path — the signed approval is re-decoded and target / value /
      // calldata / nonce / chain id / gas limit / sender are asserted
      // against the signing intent before it can reach broadcast.
      // A signer bug (or a tampered router / calldata between the
      // fresh re-quote and signing) is refused here, not broadcast.
      const evmChainId = chainConfig(fromChain).evmChainId;
      if (evmChainId === null) {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason:
            'The swap chain has no EVM chain id, so the approval cannot be verified.',
        });
        return null;
      }
      const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: fromToken.contract,
        valueBaseUnits: '0',
        data: approveData,
        nonce,
        chainId: evmChainId,
        gasLimitBaseUnits: ERC20_GAS_LIMIT.toString(),
      });
      if (!verified.ok) {
        toastHandle.failed();
        setExecState({ status: 'error', reason: verified.reason });
        return null;
      }
      let broadcast;
      try {
        broadcast = await broadcastSigned(fromChain, signed.signedTxHex);
      } catch (error: unknown) {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason:
            error instanceof Error
              ? humanReasonMessage(error.message, 'general')
              : 'The approval could not be broadcast.',
        });
        return null;
      }
      if (broadcast.status !== 'submitted') {
        toastHandle.failed();
        setExecState({
          status: 'error',
          reason: humanReasonMessage(broadcast.reason, 'general'),
        });
        return null;
      }
      recordPendingBroadcast({
        txHash: broadcast.txHash,
        chain: fromChain,
        nonce: Number(nonce),
      });
      toastHandle.submitted({
        chain: fromChain,
        txHash: broadcast.txHash,
        explorerUrl: broadcast.explorerUrl ?? '',
        devnet: false,
      });
      setExecState({
        status: 'approving',
        provider,
        exec,
        toAmountMinBaseUnits,
        approvalTxHash: broadcast.txHash,
        approvalExplorerUrl: broadcast.explorerUrl,
      });
      const outcome = await waitForSwapConfirmation(
        fromChain,
        broadcast.txHash,
      );
      if (outcome === 'confirmed') {
        return {
          txHash: broadcast.txHash,
          explorerUrl: broadcast.explorerUrl,
        };
      }
      if (outcome === 'failed') {
        setExecState({
          status: 'error',
          reason:
            'The approval transaction failed on-chain. No allowance was set — check the explorer link and try again.',
          txHash: broadcast.txHash,
          explorerUrl: broadcast.explorerUrl,
        });
      } else {
        setExecState({
          status: 'error',
          reason:
            'The approval was submitted, but its confirmation could not be tracked. Check the explorer link before swapping.',
          txHash: broadcast.txHash,
          explorerUrl: broadcast.explorerUrl,
        });
      }
      return null;
    };
    // Phase 4 (3B F17): USDT-style tokens refuse approve() from a
    // non-zero allowance, so a short non-zero allowance is reset to
    // zero first — otherwise the exact-amount approval reverts
    // on-chain and the user pays gas for a doomed approval.
    const allowance = execState.allowance;
    let approvalBroadcast: {
      txHash: string;
      explorerUrl: string | null;
    } | null = null;
    // The zero-reset consumes one nonce; the exact-amount approval
    // that follows uses the next one.
    let approvalNonce = inputs.nonce;
    if (
      allowance.kind === 'short' &&
      BigInt(allowance.allowanceBaseUnits) > 0n
    ) {
      approvalBroadcast = await submitApproval('0', approvalNonce);
      if (approvalBroadcast === null) return;
      approvalNonce = (BigInt(approvalNonce) + 1n).toString();
    }
    approvalBroadcast = await submitApproval(
      amountBaseUnits,
      approvalNonce,
    );
    if (approvalBroadcast === null) return;
    const rechecked = await fetchErc20Allowance({
      chain: fromChain,
      tokenContract: fromToken.contract,
      owner: fromAddress,
      spender: exec.to,
    });
    if (
      rechecked.status === 'ok' &&
      allowanceCovers(rechecked.allowanceBaseUnits, amountBaseUnits)
    ) {
      setExecState({
        status: 'ready',
        provider,
        exec,
        toAmountMinBaseUnits,
        delegationWarning,
      });
    } else {
      setExecState({
        status: 'error',
        reason:
          'The approval confirmed, but the allowance still does not cover the swap. Check the token and try again.',
        txHash: approvalBroadcast.txHash,
        explorerUrl: approvalBroadcast.explorerUrl,
      });
    }
  }

  /**
   * Swap: re-fetch a fresh quote for the same request, refuse when
   * the fresh minimum received is below the reviewed one, then sign
   * offline with the vault key, broadcast, and follow the status to
   * confirmed. A lost acknowledgement is never retried blindly — the
   * unknown state names the hash and points at the explorer.
   */
  async function handleExecuteSwap(): Promise<void> {
    const current = execState;
    if (
      current.status !== 'ready' &&
      !(
        current.status === 'review' &&
        (current.allowance.kind === 'native' ||
          // A031 wave 2: a covered allowance needs no approval
          // transaction; the review's Swap button must execute.
          current.allowance.kind === 'covered')
      )
    ) {
      return;
    }
    if (fromAddress === null || amountBaseUnits === null) return;
    const { provider, exec, toAmountMinBaseUnits } = current;
    const toastHandle = beginTxLifecycleToast();
    setExecState({ status: 'swapping', provider, exec, toAmountMinBaseUnits });
    let freshExec: ExecutableSwapTx | null = null;
    let freshMin: string | null = null;
    if (provider === 'lifi') {
      const fresh = await fetchSwapQuote({
        fromChain,
        toChain,
        fromToken,
        toToken,
        fromAmountBaseUnits: amountBaseUnits,
        fromAddress,
        toAddress: recipient.trim(),
        slippage: slippageDecimal,
      });
      if (fresh.status === 'ok' && fresh.quote.execution !== null) {
        freshExec = normalizeSwapExecution(fresh.quote.execution, {
          chainId: chainConfig(fromChain).evmChainId ?? undefined,
          fromAddress,
          valueBaseUnits:
            fromToken.kind === 'native' ? amountBaseUnits : '0',
          to: exec.to,
          fromAmountBaseUnits: amountBaseUnits,
          toAmountMinBaseUnits,
          recipient: recipient.trim(),
          // A037: fresh maximum fee may rise at most 25% over
          // the reviewed maximum before a re-review is needed.
          maxFeeBaseUnits:
            exec.gasPriceBaseUnits === null
              ? undefined
              : (
                  (BigInt(exec.gasPriceBaseUnits) *
                    BigInt(exec.gasLimitBaseUnits) *
                    125n) /
                  100n
                ).toString(),
        });
        freshMin = fresh.quote.toAmountMinBaseUnits;
      }
    } else {
      const fresh = await fetchVeloraQuote({
        fromChain,
        toChain,
        fromToken,
        toToken,
        fromAmountBaseUnits: amountBaseUnits,
        fromAddress,
        slippageBps,
      });
      if (fresh.status === 'ok') {
        const built = await buildVeloraSwapTx({
          fromChain,
          quote: fresh.quote,
          fromToken,
          toToken,
          fromAmountBaseUnits: amountBaseUnits,
          fromAddress,
          toAddress: recipient.trim(),
          slippageBps,
        });
        if (built.status === 'ok') {
          freshExec = normalizeSwapExecution(built.execution, {
            chainId: chainConfig(fromChain).evmChainId ?? undefined,
            fromAddress,
            valueBaseUnits:
              fromToken.kind === 'native' ? amountBaseUnits : '0',
            to: exec.to,
            fromAmountBaseUnits: amountBaseUnits,
            toAmountMinBaseUnits,
            recipient: recipient.trim(),
            maxFeeBaseUnits:
              exec.gasPriceBaseUnits === null
                ? undefined
                : (
                    (BigInt(exec.gasPriceBaseUnits) *
                      BigInt(exec.gasLimitBaseUnits) *
                      125n) /
                    100n
                  ).toString(),
          });
          freshMin = fresh.quote.toAmountMinBaseUnits;
        }
      }
    }
    if (freshExec === null || freshMin === null) {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason:
          'A fresh executable quote could not be fetched, so the swap was not signed. Fetch a fresh quote and review again.',
      });
      return;
    }
    if (BigInt(freshMin) < BigInt(toAmountMinBaseUnits)) {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason:
          'The quote moved — the minimum you would receive is now lower than the one you reviewed. Fetch a fresh quote and review again.',
      });
      return;
    }
    const inputs = await prepareSwapTxInputs(freshExec, fromAddress);
    if (inputs.status === 'error') {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason: humanReasonMessage(inputs.reason, 'general'),
      });
      return;
    }
    // A037: the fee actually signed (provider price or live
    // tier) must not materially exceed the reviewed maximum.
    if (
      exec.gasPriceBaseUnits !== null &&
      BigInt(inputs.gasPriceBaseUnits) *
        BigInt(freshExec.gasLimitBaseUnits) >
        (BigInt(exec.gasPriceBaseUnits) *
          BigInt(exec.gasLimitBaseUnits) *
          125n) /
          100n
    ) {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason:
          'The network fee rose since review, so the swap was not signed. Fetch a fresh quote and review again.',
      });
      return;
    }
    // A038: simulate the exact transaction before signing.
    const simulation = await simulateSwapTransaction({
      chain: fromChain,
      from: fromAddress,
      to: freshExec.to,
      valueBaseUnits: freshExec.valueBaseUnits,
      data: freshExec.data,
    });
    if (simulation.status !== 'ok') {
      toastHandle.failed();
      setExecState({ status: 'error', reason: simulation.reason });
      return;
    }
    let signed: Awaited<ReturnType<typeof signEvmCalldataOffline>>;
    try {
      signed = await withMnemonicAsync((mnemonic) =>
        signEvmCalldataOffline(
          fromChain,
          mnemonic,
          getSessionPassphrase(),
          freshExec.to,
          freshExec.valueBaseUnits,
          freshExec.data,
          inputs.nonce,
          freshExec.gasLimitBaseUnits,
          inputs.gasPriceBaseUnits,
          {
            // The transaction's recipient is the router: the swap's
            // destination address travels inside the provider's
            // calldata, and the review card shows it.
            recipient: freshExec.to,
            addressIndex: swapSigningIndex,
            // W-01: the Standard tier's priority fee when the fee
            // came from the tiers; null (zero tip) for a provider
            // gas price.
            maxPriorityFeePerGasWei:
              inputs.maxPriorityFeePerGasWei ?? undefined,
            intent: createTransactionIntent(
              fromChain,
              freshExec.to,
              freshExec.valueBaseUnits,
              inputs.nonce,
              freshExec.to,
            ),
          },
        ),
      );
    } catch (error: unknown) {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason:
          error instanceof Error &&
          error.message === 'Vault is not unlocked.'
            ? 'Your wallet is locked. Unlock it to swap.'
            : 'The swap could not be signed.',
      });
      return;
    }
    if (!signed.ok) {
      toastHandle.failed();
      setExecState({ status: 'error', reason: signed.reason });
      return;
    }
    // 1A-F30: post-sign verification, mirroring the refuel deposit
    // path — the signed swap is re-decoded and target / value /
    // calldata / nonce / chain id / gas limit / sender are asserted
    // against the fresh execution before it can reach broadcast. A
    // signer bug (or a tampered router / calldata / value between
    // the fresh re-quote and signing) is refused here, not broadcast.
    const evmChainId = chainConfig(fromChain).evmChainId;
    if (evmChainId === null) {
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason:
          'The swap chain has no EVM chain id, so the swap cannot be verified.',
      });
      return;
    }
    const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
      from: signed.from,
      to: freshExec.to,
      valueBaseUnits: freshExec.valueBaseUnits,
      data: freshExec.data,
      nonce: inputs.nonce,
      chainId: evmChainId,
      gasLimitBaseUnits: freshExec.gasLimitBaseUnits,
    });
    if (!verified.ok) {
      toastHandle.failed();
      setExecState({ status: 'error', reason: verified.reason });
      return;
    }
    let broadcast;
    try {
      broadcast = await broadcastSigned(fromChain, signed.signedTxHex);
    } catch (error: unknown) {
      const reason =
        error instanceof Error ? error.message : 'Broadcast failed.';
      if (isUnknownBroadcastOutcome(reason)) {
        // The broadcast may have landed — the acknowledgement was
        // lost, not the transaction refused. Record it pending so it
        // is not forgotten, and never blind-resend: only a network
        // check resolves it (Send's rule, same as refuel above).
        recordPendingBroadcast({
          txHash: signed.txHash,
          chain: fromChain,
          nonce: Number(inputs.nonce),
        });
        setExecState({
          status: 'error',
          reason: markBroadcastUnknown(signed.txHash).message,
          txHash: signed.txHash,
          explorerUrl:
            fromConfig.historyExplorerBase !== undefined
              ? `${fromConfig.historyExplorerBase}/tx/${encodeURIComponent(signed.txHash)}`
              : null,
        });
        return;
      }
      // A clear refusal before landing: no transaction exists on the
      // network. The swap is rebuilt from a fresh quote when the user
      // starts over — nothing here re-sends the refused payload.
      toastHandle.failed();
      setExecState({
        status: 'error',
        reason:
          'Not sent — no transaction exists on the network. Try the swap again — it is rebuilt from a fresh quote, then signed and broadcast.',
      });
      return;
    }
    if (broadcast.status !== 'submitted') {
      toastHandle.failed();
      // The only non-submitted status is 'unsupported': broadcast is
      // not available for this chain yet. The module's reason points
      // at a signed hex "below" that this screen never shows, so the
      // swap states it plainly instead of quoting it.
      setExecState({
        status: 'error',
        reason: `Broadcast is not available for ${fromConfig.displayName} yet — this wallet can sign for it, but cannot send it.`,
      });
      return;
    }
    recordPendingBroadcast({
      txHash: broadcast.txHash,
      chain: fromChain,
      nonce: Number(inputs.nonce),
    });
    toastHandle.submitted({
      chain: fromChain,
      txHash: broadcast.txHash,
      explorerUrl: broadcast.explorerUrl ?? '',
      devnet: false,
    });
    setExecState({
      status: 'submitted',
      provider,
      txHash: broadcast.txHash,
      explorerUrl: broadcast.explorerUrl,
    });
    const outcome = await waitForSwapConfirmation(
      fromChain,
      broadcast.txHash,
    );
    if (outcome === 'confirmed') {
      setExecState({
        status: 'confirmed',
        provider,
        txHash: broadcast.txHash,
        explorerUrl: broadcast.explorerUrl,
      });
      void refreshBalances({ force: true });
    } else if (outcome === 'failed') {
      setExecState({
        status: 'error',
        reason:
          'The swap transaction failed on-chain. Check the explorer link for the reason.',
        txHash: broadcast.txHash,
        explorerUrl: broadcast.explorerUrl,
      });
    } else {
      setExecState({
        status: 'unknown',
        provider,
        txHash: broadcast.txHash,
        explorerUrl: broadcast.explorerUrl,
      });
    }
  }

  /**
   * Broadcast a signed STON.fi TON order through TonCenter
   * (sendBocReturnHash): the signed BoC goes out, the message hash
   * comes back. Confirmation is not tracked for TON here — the
   * submitted state points at the explorer.
   */
  async function handleBroadcastStonfiOrder(): Promise<void> {
    if (stonfiSignState.status !== 'signed') return;
    // DA-013: never broadcast an order whose settlement secret was not
    // persisted — the broadcast would be unclaimable after any unmount.
    if (
      stonfiSignState.htlcSecretHex !== null &&
      !stonfiSignState.secretPersisted
    ) {
      return;
    }
    if (stonfiBroadcastState.status === 'broadcasting') return;
    setStonfiBroadcastState({ status: 'broadcasting' });
    const result = await broadcastStonfiOrderTon(
      stonfiSignState.signedBocBase64,
    );
    if (result.status === 'submitted') {
      setStonfiBroadcastState({
        status: 'submitted',
        messageHash: result.messageHash,
        explorerUrl: result.explorerUrl,
      });
    } else {
      setStonfiBroadcastState({ status: 'error', reason: result.reason });
    }
  }

  /**
   * Disclosure step (1A-F18): reveal the settlement secret for a
   * broadcast STON.fi order, loaded from the vault-backed store.
   * The secret is the claim credential — revealing it lets the
   * settlement be claimed, so it is shown only after broadcast, only
   * on the user's tap, and only for the current quote. A null load
   * means there is no saved secret (or the vault is locked): the
   * step reports that instead of showing anything.
   */
  async function handleRevealStonfiSecret(): Promise<void> {
    const quoteId =
      stonfiState?.status === 'ok' ? stonfiState.quote.quoteId : null;
    if (quoteId === null) return;
    if (stonfiDisclosureState.status === 'revealing') return;
    setStonfiDisclosureState({ status: 'revealing' });
    const secretHex = await loadHtlcSecret(quoteId);
    if (secretHex === null) {
      setStonfiDisclosureState({
        status: 'error',
        reason:
          'No saved settlement secret for this order. Unlock your wallet and try again — a secret saved under a locked vault cannot be revealed.',
      });
      return;
    }
    setStonfiDisclosureState({ status: 'revealed', secretHex });
  }

  /**
   * Forget a revealed settlement secret once the settlement is
   * claimed (or the order has expired): the single-use credential
   * must not linger in the vault-backed store.
   */
  function handleForgetStonfiSecret(): void {
    const quoteId =
      stonfiState?.status === 'ok' ? stonfiState.quote.quoteId : null;
    if (quoteId === null) return;
    deleteHtlcSecret(quoteId);
    setStonfiDisclosureState({ status: 'idle' });
  }


  // ---- Batch C: route visual + the one primary button ----
  // Derived from the same state the cards below render, so the
  // visual, the button and the cards can never disagree. The
  // provider named is the provider that would actually execute
  // (best executable, else best quoted, else gas.zip in refuel
  // mode); minimum received, quote age, approval state and address
  // sharing are data in the status line, not a paragraph.
  const swapQuoteStale =
    quoteState.status === 'ok' && isSwapQuoteStale(quoteState.quote, quoteNowMs);
  const refuelQuoteStale =
    refuelQuoteState.status === 'ok' &&
    isGasZipQuoteStale(refuelQuoteState.quote, quoteNowMs);
  const swapQuoteAgeSec =
    quoteState.status === 'ok'
      ? Math.max(0, Math.floor((quoteNowMs - quoteState.quote.fetchedAtMs) / 1000))
      : null;
  const refuelQuoteAgeSec =
    refuelQuoteState.status === 'ok'
      ? Math.max(
          0,
          Math.floor((quoteNowMs - refuelQuoteState.quote.fetchedAtMs) / 1000),
        )
      : null;
  const routeProviderLabel = isRefuelMode
    ? 'gas.zip'
    : refuelChainsLoading
      ? 'gas.zip'
      : executableProvider !== null
        ? PROVIDER_INFO[executableProvider].name
        : bestProvider !== null
          ? PROVIDER_INFO[bestProvider].name
          : quoteState.status === 'loading' || quoteRefreshing
            ? 'Finding route'
            : 'Best route';
  // The LI.FI tool slug stays hidden (S6: route jargon); the hop
  // kind is what explains where the swap goes through.
  const routeProviderDetail = isRefuelMode
    ? 'gas refuel'
    : fromChain === toChain
      ? 'same-network swap'
      : 'cross-chain bridge';
  const routeState: RouteVisualState = isRefuelMode
    ? refuelExecuteState.status === 'submitted'
      ? refuelExecuteState.confirmation === 'confirmed'
        ? 'confirmed'
        : 'broadcast'
      : refuelExecuteState.status === 'signing' ||
          refuelExecuteState.status === 'broadcasting' ||
          refuelExecuteState.status === 'preparing'
        ? 'signing'
        : refuelQuoteState.status === 'loading' || refuelRefreshing
          ? 'loading'
          : refuelQuoteState.status === 'ok'
            ? refuelQuoteStale
              ? 'stale'
              : 'quoted'
            : refuelQuoteState.status === 'no-route'
              ? 'no-route'
              : refuelQuoteState.status === 'unavailable'
                ? 'error'
                : 'idle'
    : execState.status === 'confirmed'
      ? 'confirmed'
      : execState.status === 'submitted' || execState.status === 'unknown'
        ? 'broadcast'
        : execState.status === 'approving'
          ? 'approving'
          : execState.status === 'swapping' ||
              stonfiSignState.status === 'signing' ||
              stonfiBroadcastState.status === 'broadcasting'
            ? 'signing'
            : quoteState.status === 'loading' || quoteRefreshing
              ? 'loading'
              : quoteState.status === 'ok'
                ? swapQuoteStale
                  ? 'stale'
                  : 'quoted'
                : quoteState.status === 'no-route'
                  ? 'no-route'
                  : quoteState.status === 'unavailable'
                    ? 'error'
                    : 'idle';
  const routeStatusText = ((): string => {
    if (refuelChainsLoading) return 'Checking refuel route…';
    if (isRefuelMode) {
      if (refuelExecuteState.status === 'submitted') {
        return refuelExecuteState.confirmation === 'confirmed'
          ? `Refuel confirmed · gas arriving on ${toConfig.displayName}`
          : 'Deposit submitted · waiting for confirmation';
      }
      if (refuelExecuteState.status === 'ready') {
        return 'Check the deposit below · signing is offline';
      }
      if (
        refuelExecuteState.status === 'signing' ||
        refuelExecuteState.status === 'broadcasting'
      ) {
        return 'Signing offline · broadcasting deposit';
      }
      if (refuelQuoteState.status === 'ok') {
        const receive = formatDisplayAmount(
          refuelQuoteState.quote.quotes[0]?.expectedBaseUnits ?? '0',
          CHAIN_DECIMALS[toChain],
          toToken.symbol,
        );
        return refuelQuoteStale
          ? `Receive ${receive} · quote stale · refresh`
          : `Receive ${receive} · quote ${refuelQuoteAgeSec ?? 0}s old · addresses → gas.zip`;
      }
      if (refuelQuoteState.status === 'loading' || refuelRefreshing) {
        return 'Finding refuel route…';
      }
      if (refuelQuoteState.status === 'no-route') return 'No refuel route';
      if (refuelQuoteState.status === 'unavailable') return 'Refuel unavailable';
      return `Refuel · $${GASZIP_MIN_USD_PER_CHAIN.toFixed(2)}–$${GASZIP_MAX_USD_PER_CHAIN.toFixed(2)} · addresses → gas.zip`;
    }
    if (execState.status === 'confirmed') return 'Swap confirmed';
    if (execState.status === 'submitted') {
      return 'Submitted · waiting for confirmation';
    }
    if (execState.status === 'unknown') {
      return 'Confirmation not tracked · check the explorer';
    }
    if (execState.status === 'approving') {
      return `Approving exactly ${formatDisplayAmount(amountBaseUnits ?? '0', fromToken.decimals, fromToken.symbol)}…`;
    }
    if (execState.status === 'swapping') return 'Signing offline · broadcasting';
    if (execState.status === 'review') {
      if (
        execState.allowance.kind === 'short' ||
        execState.allowance.kind === 'unavailable'
      ) {
        return `Approval needed · exactly ${formatDisplayAmount(amountBaseUnits ?? '0', fromToken.decimals, fromToken.symbol)}`;
      }
      if (execState.allowance.kind === 'checking') return 'Checking allowance…';
      return `Minimum ${formatDisplayAmount(execState.toAmountMinBaseUnits, toToken.decimals, toToken.symbol)} · no approval needed`;
    }
    if (execState.status === 'ready') {
      return `Approved · minimum ${formatDisplayAmount(execState.toAmountMinBaseUnits, toToken.decimals, toToken.symbol)}`;
    }
    if (quoteState.status === 'ok' && executableMinBaseUnits !== null) {
      const minimum = formatDisplayAmount(
        executableMinBaseUnits,
        toToken.decimals,
        toToken.symbol,
      );
      return swapQuoteStale
        ? `Minimum ${minimum} · quote stale · refresh`
        : `Minimum ${minimum} · quote ${swapQuoteAgeSec ?? 0}s old · addresses → LI.FI, Velora`;
    }
    // Iter17: above the known balance the exceeds warning is the
    // message; route-loading/rate-limit/no-route lines beside it
    // misdirect. A landed quote still shows its minimum above.
    if (amountExceedsBalance) {
      return 'More than your balance — checking only.';
    }
    if (quoteState.status === 'loading' || quoteRefreshing) {
      return 'Finding best route…';
    }
    if (quoteState.status === 'no-route') return 'No route for this pair';
    if (quoteState.status === 'unavailable') return 'Quote unavailable';
    return 'Your addresses go to LI.FI and Velora for quotes. STON.fi and Relay get none.';
  })();

  // The one primary button: its label and action follow the mode
  // (swap/refuel) and the live state. Secondary actions (cancel,
  // reveal secret, compare) stay secondary; nothing else on the
  // page starts a swap or a refuel.
  const primary: {
    label: string;
    disabled: boolean;
    reason: string | null;
    action: () => void;
  } = ((): {
    label: string;
    disabled: boolean;
    reason: string | null;
    action: () => void;
  } => {
    const idle = () => {};
    if (refuelChainsLoading) {
      return { label: 'Loading…', disabled: true, reason: null, action: idle };
    }
    if (isRefuelMode) {
      if (refuelExecuteState.status === 'submitted') {
        return {
          label:
            refuelExecuteState.confirmation === 'confirmed'
              ? 'Refuel confirmed'
              : 'Waiting for confirmation…',
          disabled: true,
          reason: null,
          action: idle,
        };
      }
      if (refuelExecuteState.status === 'ready') {
        return {
          label: 'Confirm refuel',
          disabled: false,
          reason: null,
          action: () => void handleConfirmRefuel(),
        };
      }
      if (
        refuelExecuteState.status === 'preparing' ||
        refuelExecuteState.status === 'signing' ||
        refuelExecuteState.status === 'broadcasting'
      ) {
        return {
          label:
            refuelExecuteState.status === 'preparing'
              ? 'Loading…'
              : refuelExecuteState.status === 'signing'
                ? 'Signing…'
                : 'Broadcasting…',
          disabled: true,
          reason: null,
          action: idle,
        };
      }
      if (refuelQuoteState.status === 'ok') {
        if (refuelQuoteStale) {
          return {
            label: 'Refresh refuel quote',
            disabled: refuelBusy,
            reason: 'Quote expired — fetch a fresh one before refuelling.',
            action: () => void handleGetRefuelQuote(),
          };
        }
        return {
          label: refuelExecuteState.status === 'error' ? 'Retry refuel' : 'Refuel',
          disabled: refuelExecuteDisabledReason !== null,
          reason: refuelExecuteDisabledReason,
          action: () => void handlePrepareRefuel(),
        };
      }
      return {
        label: refuelBusy ? 'Loading…' : 'Get refuel quote',
        disabled: refuelDisabledReason !== null || refuelBusy,
        reason:
          refuelDisabledReason === 'Enter an amount to get a refuel quote.'
            ? null
            : refuelDisabledReason,
        action: () => void handleGetRefuelQuote(),
      };
    }
    // Swap mode.
    if (execState.status === 'confirmed') {
      return { label: 'Swap confirmed', disabled: true, reason: null, action: idle };
    }
    if (execState.status === 'submitted' || execState.status === 'unknown') {
      return {
        label: 'Waiting for confirmation…',
        disabled: true,
        reason: null,
        action: idle,
      };
    }
    if (execState.status === 'approving') {
      return { label: 'Approving…', disabled: true, reason: null, action: idle };
    }
    if (execState.status === 'swapping') {
      return { label: 'Signing…', disabled: true, reason: null, action: idle };
    }
    if (execState.status === 'review') {
      if (
        execState.allowance.kind === 'short' ||
        execState.allowance.kind === 'unavailable'
      ) {
        return {
          label: `Approve ${fromToken.symbol}`,
          disabled: false,
          reason: null,
          action: () => void handleApprove(),
        };
      }
      if (execState.allowance.kind === 'checking') {
        return { label: 'Loading…', disabled: true, reason: null, action: idle };
      }
      return {
        label: 'Swap',
        disabled: false,
        reason: null,
        action: () => void handleExecuteSwap(),
      };
    }
    if (execState.status === 'ready') {
      return {
        label: 'Swap',
        disabled: false,
        reason: null,
        action: () => void handleExecuteSwap(),
      };
    }
    if (execState.status === 'error') {
      return {
        label: 'Start over',
        disabled: false,
        reason: null,
        action: () => setExecState({ status: 'idle' }),
      };
    }
    const quoteAttempted =
      quoteState.status !== 'idle' && quoteState.status !== 'loading';
    if (
      quoteAttempted &&
      !isSamePair &&
      !amountExceedsBalance &&
      bestProvider === 'stonfi' &&
      fromChain === 'ton' &&
      stonfiState?.status === 'ok'
    ) {
      if (stonfiBroadcastState.status === 'submitted') {
        return {
          label: 'Order broadcast',
          disabled: true,
          reason: null,
          action: idle,
        };
      }
      if (stonfiBroadcastState.status === 'broadcasting') {
        return { label: 'Broadcasting…', disabled: true, reason: null, action: idle };
      }
      if (stonfiSignState.status === 'signed') {
        const blocked =
          stonfiSignState.htlcSecretHex !== null &&
          !stonfiSignState.secretPersisted;
        return {
          label: stonfiBroadcastState.status === 'error' ? 'Retry broadcast' : 'Broadcast order',
          disabled: blocked,
          reason: blocked ? 'Secret not saved. Do not broadcast — sign again.' : null,
          action: () => void handleBroadcastStonfiOrder(),
        };
      }
      if (stonfiSignState.status === 'signing') {
        return { label: 'Signing…', disabled: true, reason: null, action: idle };
      }
      return {
        label: stonfiSignState.status === 'error' ? 'Retry signing' : 'Sign order',
        disabled: isWatchOnlyOnly,
        reason: isWatchOnlyOnly
          ? 'Watch-only — quotes only. This address cannot sign an order.'
          : null,
        action: () => void handleSignStonfiOrder(),
      };
    }
    if (quoteState.status === 'ok' && !isSamePair) {
      if (amountExceedsBalance) {
        return {
          label: 'Swap',
          disabled: true,
          reason: 'More than your balance — checking only.',
          action: idle,
        };
      }
      if (swapQuoteStale) {
        return {
          label: 'Refresh quote',
          disabled: quoteBusy,
          reason: 'Quote stale. Refresh it.',
          action: () => void handleGetQuote(),
        };
      }
      if (executableProvider !== null) {
        return {
          label: 'Review swap',
          disabled: isWatchOnlyOnly,
          reason: isWatchOnlyOnly
            ? 'Watch-only — quotes only. This address cannot sign a swap.'
            : null,
          action: () => void handleReviewSwap(),
        };
      }
      if (bestProvider !== null) {
        return {
          label: 'Swap unavailable',
          disabled: true,
          reason: null,
          action: idle,
        };
      }
    }
    return {
      label: quoteBusy ? 'Loading…' : 'Get quote',
      disabled: quoteDisabledReason !== null || quoteBusy,
      // Launch-loop-again iter11: the empty-amount reason shows like
      // every other disabled reason; a silent disabled button reads
      // as broken.
      reason: quoteDisabledReason,
      action: () => void handleGetQuote(),
    };
  })();

  return (
    // S1 (single-column stacked): the form, the quote and the provider
    // comparison stack full-width, one below another, at every width -
    // no right column. The 480px shell cap for /swap stays lifted in
    // app.tsx (isWideAtDesktop).
    <div className="mx-auto w-full max-w-[480px] space-y-3">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <PageHeader title="Swap" />
        {!isRefuelMode && (
          <button
            type="button"
            aria-expanded={slippageOpen}
            aria-controls="swap-slippage-body"
            onClick={() => setSlippageOpen(!slippageOpen)}
            className="inline-flex min-h-11 shrink-0 cursor-pointer items-center gap-1 rounded-full border border-ink bg-paper px-3 text-sm font-semibold text-ink"
          >
            <span>Slippage · {formatSlippagePct(slippagePct)}%</span>
            <span aria-hidden="true">{slippageOpen ? '\u25be' : '\u25b8'}</span>
          </button>
        )}
      </header>

      {isWatchOnlyOnly && (
        <p role="note" className="rounded-flat-lg border border-ink bg-paper px-4 py-3 text-base">
          Watch-only — quotes only. This address cannot sign, so a
          swap or refuel cannot be completed from it.
        </p>
      )}

      {!isRefuelMode && (
      <section
        aria-labelledby="swap-slippage-heading"
        hidden={!slippageOpen}
        inert={!slippageOpen}
        className="rounded-flat-sm border border-ink bg-paper p-3"
      >
        <h2 id="swap-slippage-heading" className="sr-only">Slippage</h2>
        <div
          id="swap-slippage-body"
          className="space-y-2 pt-2"
        >
        <div
          className="flex flex-wrap items-center gap-2"
          role="group"
          aria-label="Slippage tolerance"
        >
          {[0.1, 0.5, 1].map((pct) => (
            <button
              key={pct}
              type="button"
              aria-pressed={slippagePct === pct && customSlippage === ''}
              onClick={() => handleSlippagePreset(pct)}
              className={`flex min-h-11 items-center rounded-flat-sm border border-ink px-3 py-2 text-sm font-medium ${
                slippagePct === pct && customSlippage === '' ? 'bg-sun' : 'bg-paper'
              }`}
            >
              {pct}%
            </button>
          ))}
          {/* Lane 3B: the label, input and % wrap as one unit — the
              "Custom" label used to strand on the preset row while
              its input wrapped below it. */}
          <span className="inline-flex items-center gap-2">
            <Label htmlFor="swap-slippage-custom">Custom</Label>
            <Input
              id="swap-slippage-custom"
              type="text"
              inputMode="decimal"
              value={customSlippage}
              onChange={(event) => handleCustomSlippage(event.target.value)}
              onPaste={amountPasteHandler(handleCustomSlippage)}
              placeholder="e.g. 2.5"
              autoComplete="off"
              aria-invalid={customSlippageError !== null}
              aria-describedby={
                customSlippageError !== null
                  ? 'swap-slippage-custom-error'
                  : undefined
              }
              width="sm"
              height="md"
            />
            <span className="text-sm text-muted-foreground">%</span>
          </span>
        </div>
        {customSlippageError && (
          <p
            id="swap-slippage-custom-error"
            role="alert"
            className="text-base text-error"
          >
            {customSlippageError}
          </p>
        )}
        <p className="text-sm text-muted-foreground">
          Max price move you accept.
        </p>
        <details>
          {/* Lane 3B: 44px tap target on mobile (min-h-11 + py-3.5);
              no display:flex, so the disclosure marker stays. */}
          <summary className="min-h-11 cursor-pointer py-3.5 text-sm font-medium text-foreground">
            Which quotes use this
          </summary>
          <p className="mt-2 text-sm leading-5 text-muted-foreground">
            LI.FI and Velora use this; STON.fi uses its own 1% limit.
          </p>
        </details>
        </div>
      </section>
      )}

      <div className="space-y-0">
        <section aria-labelledby="swap-from-heading" className="space-y-1 rounded-flat-lg border border-ink bg-paper p-3">
        <div className="flex items-baseline justify-between gap-3">
          <h2 id="swap-from-heading" className="text-sm font-semibold">From</h2>
          <p className="min-w-0 truncate text-sm text-muted-foreground">
            <span className="sr-only">{fromBalanceLoading ? 'Loading balance\u2026' : 'Balance: '}</span>
            {fromBalanceFailed ? 'Balance: unavailable' : fromBalanceLoading ? '' : fromBalanceText}
            {fromBalanceFailed && (
              <>
                {' '}
                <button type="button" onClick={() => void (fromToken.kind === 'token' ? refreshTokenBalances({ force: true }) : refreshBalances({ force: true }))} className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4">Retry</button>
              </>
            )}
          </p>
        </div>
        <Label htmlFor="swap-amount" className="sr-only">{`Amount (${fromToken.symbol})`}</Label>
        <div className="flex min-h-12 flex-wrap items-center gap-2">
          <input
            id="swap-amount"
            type="text"
            inputMode="decimal"
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
            onPaste={amountPasteHandler(setAmount)}
            placeholder="0.0"
            autoComplete="off"
            spellCheck={false}
            autoCapitalize="off"
            autoCorrect="off"
            aria-invalid={amountError !== null}
            aria-describedby={amountError !== null ? 'swap-amount-error' : undefined}
            className={`h-full min-w-0 flex-1 rounded-flat-lg border ${amountError !== null ? 'border-error' : 'border-transparent'} bg-transparent px-1 text-[28px] font-semibold tabular-nums outline-none placeholder:font-normal placeholder:text-muted-foreground selection:bg-sun selection:text-ink focus:ring-2 focus:ring-ink`}
          />
          <Button type="button" variant="secondary" size="sm" disabled={!maxInfo.enabled} aria-label={maxInfo.enabled ? 'Max \u2014 use the full balance' : `Max unavailable \u2014 ${maxInfo.reason}`} onClick={handleMax}>Max</Button>
          <button type="button" aria-haspopup="dialog" aria-expanded={pickerSide === 'from'} aria-label={`${fromToken.symbol} \u00b7 ${fromConfig.displayName} \u2014 Choose From token`} ref={(element) => { pickerTriggerRefs.current.from = element; }} onClick={() => setPickerSide('from')} className="inline-flex min-h-11 shrink-0 cursor-pointer items-center gap-2 rounded-full border border-ink bg-paper px-3 text-sm font-semibold text-ink">
            {fromToken.kind === 'native' ? <ChainLogo chain={fromChain} size={24} /> : <TokenLogo symbol={fromToken.symbol} size={24} />}
            {/* px cap, not rem: at 200% text a 9rem cap doubles
                and pushes the pill off a 412 px screen. */}
            <span className="max-w-[144px] truncate">{fromToken.symbol} · {fromConfig.displayName}</span>
            <span aria-hidden="true">▾</span>
          </button>
        </div>
        {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(fromChain) && (
          <p role="note" className="text-sm text-ink">
            {fromConfig.displayName} is off in Networks, so its balance
            stays hidden on Home and Assets.{' '}
            <button
              type="button"
              className="font-medium text-link underline underline-offset-4"
              onClick={() => setChainEnabled?.(fromChain, true)}
            >
              Turn {fromConfig.displayName} on
            </button>
          </p>
        )}
        {amountError && (<p id="swap-amount-error" role="alert" className="text-base text-error">{amountError}</p>)}
        {modeChangeNote !== '' && (<p role="note" className="text-base text-ink">{modeChangeNote}</p>)}
        {amountFiatText !== null && (<p className="text-sm text-muted-foreground">{amountFiatText}</p>)}
      </section>

      <div className="relative z-10 -my-3 flex justify-center">
        <button type="button" aria-label="Switch direction" onClick={handleFlip} className="inline-flex h-11 w-11 cursor-pointer items-center justify-center rounded-full border border-ink bg-paper transition-transform active:scale-95">
          <BawaIcon name="swap" className="size-6 text-ink" aria-hidden="true" />
        </button>
      </div>

      <section aria-labelledby="swap-to-heading" className="space-y-1 rounded-flat-lg border border-ink bg-paper p-3 pt-4">
        <div className="flex items-baseline justify-between gap-3">
          <h2 id="swap-to-heading" className="text-sm font-semibold">To</h2>
          <span className="min-w-0 truncate font-mono text-sm text-muted-foreground">{recipient === '' ? '' : recipient.length > 14 ? `${recipient.slice(0, 8)}\u2026${recipient.slice(-6)}` : recipient}</span>
        </div>
        <div className="flex items-center gap-2">
          <p className="min-w-0 flex-1 truncate px-1 text-[28px] font-semibold tabular-nums text-ink"><span className="sr-only">Amount you receive: </span>{!isRefuelMode && quoteState.status === 'ok' ? formatDisplayAmount(quoteState.quote.toAmountBaseUnits, toToken.decimals, toToken.symbol).replace(` ${toToken.symbol}`, '') : '\u2014'}</p>
          <button type="button" aria-haspopup="dialog" aria-expanded={pickerSide === 'to'} aria-label={`${toToken.symbol} \u00b7 ${toConfig.displayName} \u2014 Choose To token`} ref={(element) => { pickerTriggerRefs.current.to = element; }} onClick={() => setPickerSide('to')} className="inline-flex min-h-11 shrink-0 cursor-pointer items-center gap-2 rounded-full border border-ink bg-paper px-3 text-sm font-semibold text-ink">
            {toToken.kind === 'native' ? <ChainLogo chain={toChain} size={24} /> : <TokenLogo symbol={toToken.symbol} size={24} />}
            <span className="max-w-[144px] truncate">{toToken.symbol} · {toConfig.displayName}</span>
            <span aria-hidden="true">▾</span>
          </button>
        </div>
        {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(toChain) && (
          <p role="note" className="text-sm text-ink">
            {toConfig.displayName} is off in Networks, so its balance
            stays hidden on Home and Assets.{' '}
            <button
              type="button"
              className="font-medium text-link underline underline-offset-4"
              onClick={() => setChainEnabled?.(toChain, true)}
            >
              Turn {toConfig.displayName} on
            </button>
          </p>
        )}
        {!isRefuelMode && quoteState.status === 'ok' && (
          <p className="text-sm text-muted-foreground">{`Minimum received ${formatDisplayAmount(quoteState.quote.toAmountMinBaseUnits, toToken.decimals, toToken.symbol)}`}</p>
        )}
      </section>
      </div>

      <div className="space-y-2">
        <div className="flex min-h-11 items-center gap-2 rounded-flat-lg border border-ink bg-paper px-3">
          <span className="shrink-0 text-sm font-semibold text-ink">Recipient</span>
          <span className="min-w-0 flex-1 truncate font-mono text-sm text-ink">{recipient === '' ? `${toConfig.displayName} address` : `${recipient === toAddressDefault && !recipientTouched ? 'Your wallet · ' : ''}${recipient.length > 18 ? `${recipient.slice(0, 10)}\u2026${recipient.slice(-8)}` : recipient}`}</span>
          <button type="button" aria-expanded={recipientEditing} aria-controls="swap-recipient-field" onClick={() => setRecipientEditing(!recipientEditing)} className="inline-flex min-h-11 shrink-0 cursor-pointer items-center px-2 text-sm font-semibold text-link underline underline-offset-4">{recipientEditing ? 'Done' : 'Edit'}</button>
        </div>
        <div id="swap-recipient-field" hidden={!recipientEditing} inert={!recipientEditing}>
          <Label htmlFor="swap-recipient" className="sr-only">Recipient<span className="sr-only">{` address on ${toConfig.displayName}`}</span></Label>
          <Input id="swap-recipient" type="text" value={recipient} onChange={(event) => { setRecipientTouched(true); setRecipient(event.target.value); }} onBlur={() => setRecipientTouched(true)} placeholder={`${toConfig.displayName} address`} autoComplete="off" aria-invalid={showRecipientError} aria-describedby={showRecipientError ? 'swap-recipient-error' : undefined} />
        </div>
        {showRecipientError && (<p id="swap-recipient-error" role="alert" className="text-base text-error">{recipientError}</p>)}
        <LookalikeWarning
          recognition={recipientRecognition}
          acknowledged={!lookalikeBlocked && recipientRecognition.state === 'lookalike'}
          onUseKnown={(address) => { setRecipientTouched(true); setRecipient(address); }}
          onAcknowledge={() => setLookalikeAcknowledged(recipient.trim())}
        />
        {toAddressDefault === '' && (<p className="text-sm text-muted-foreground">{`This wallet has no ${toConfig.displayName} address yet.`}</p>)}
      </div>

      <div hidden={pickerSide === null} inert={pickerSide === null} onClick={(event) => { if (event.target === event.currentTarget) setPickerSide(null); }} className={pickerSide === null ? undefined : 'fixed inset-0 z-50 flex items-end justify-center bg-ink/40 p-3 desktop:items-center'}>
        <div ref={pickerRef} tabIndex={-1} role="dialog" aria-modal="true" aria-label={pickerSide === 'to' ? 'Choose To token' : 'Choose From token'} className="max-h-[85dvh] w-full max-w-[480px] space-y-3 overflow-y-auto overscroll-contain rounded-flat-lg border border-ink bg-paper p-4">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-base font-semibold">{pickerSide === 'to' ? 'To token' : 'From token'}</h2>
            <button type="button" onClick={() => setPickerSide(null)} className="inline-flex min-h-11 cursor-pointer items-center px-2 text-sm font-semibold text-link underline underline-offset-4">Close</button>
          </div>
          <div hidden={pickerSide !== 'from'} inert={pickerSide !== 'from'} className="space-y-3">
            <ChainSearchSelect chains={COMPARE_CHAINS} value={fromChain} onChange={handleFromChainChange} id="swap-from-chain" recentKey={SWAP_RECENT_CHAINS_KEY} ariaLabel="From network" hideLabel inlineDropdown />
            <TokenChips key={fromChain} chain={fromChain} choices={fromChoices} selected={fromToken} onSelect={(choice) => { setFromToken(choice); setPickerSide(null); }} />
          </div>
          <div hidden={pickerSide !== 'to'} inert={pickerSide !== 'to'} className="space-y-3">
            <ChainSearchSelect chains={COMPARE_CHAINS} value={toChain} onChange={handleToChainChange} id="swap-to-chain" recentKey={SWAP_RECENT_CHAINS_KEY} ariaLabel="To network" hideLabel inlineDropdown />
            <TokenChips key={toChain} chain={toChain} choices={toChoices} selected={toToken} onSelect={(choice) => { setToToken(choice); setPickerSide(null); }} disabledKeys={toChain === fromChain ? new Set([choiceKey(fromToken)]) : undefined} />
          </div>
        </div>
      </div>

      <RouteVisual
        fromChain={fromChain}
        fromToken={fromToken}
        toChain={toChain}
        toToken={toToken}
        providerLabel={routeProviderLabel}
        providerDetail={routeProviderDetail}
        state={routeState}
        statusText={routeStatusText}
      />
      {isRefuelMode && (
        <p className="text-sm text-muted-foreground">
          Limit ${GASZIP_MIN_USD_PER_CHAIN.toFixed(2)}–$
          {GASZIP_MAX_USD_PER_CHAIN.toFixed(2)} per destination chain.
          {formatRefuelUsd(refuelEstimatedUsd) !== null &&
            ` About ${formatRefuelUsd(refuelEstimatedUsd)}.`}
        </p>
      )}
      {isRefuelCandidate &&
        refuelChainsState.status === 'unavailable' && (
          <p role="status" className="text-sm text-muted-foreground">
            Refuel unavailable — swap route shown.
          </p>
        )}
      <div className="space-y-2">
        <Button
          type="button"
          size="lg"
          data-swap-primary=""
          disabled={primary.disabled}
          onClick={primary.action}
        >
          {primary.label}
        </Button>
        {primary.reason !== null && (
          <p className="text-sm text-muted-foreground">{primary.reason}</p>
        )}
      </div>

      {/* Quote column: the quote states, the quote card and the
          provider comparison. Empty until a quote is fetched, so the
          form column stands alone until then. */}
      <div className="space-y-3">
      {isRefuelMode && (
        <>
      {refuelQuoteState.status === 'loading' && (
        <p aria-live="polite" className="text-sm text-muted-foreground">
          Loading…
        </p>
      )}
      {refuelQuoteState.status === 'no-route' && (
        <>
          <p role="alert" className="text-base text-ink">
            {refuelQuoteState.reason}
          </p>
          <p className="text-sm text-muted-foreground">
            No deposit made. Retry later, or change network or
            amount.
          </p>
        </>
      )}
      {refuelQuoteState.status === 'unavailable' && (
        <div role="alert" className="space-y-2 text-base">
          <p className="text-ink">{refuelQuoteState.reason}</p>
          {/* P0-6: same pattern as the main quote — a failed
              refuel quote gets a Retry that refetches it, gated
              on a refetch being runnable. */}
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
                CHAIN_DECIMALS[toChain],
                toConfig.symbol,
              )}
              {formatRefuelUsd(refuelQuoteState.quote.quotes[0]?.usd) !==
                null &&
                ` (${formatRefuelUsd(refuelQuoteState.quote.quotes[0]?.usd)})`}
            </span>
          </div>
          <QuoteRow label="Arrives in">
            {refuelQuoteState.quote.quotes[0]?.speedSeconds !== null &&
            refuelQuoteState.quote.quotes[0]?.speedSeconds !== undefined
              ? formatDurationSeconds(refuelQuoteState.quote.quotes[0].speedSeconds)
              : '—'}
          </QuoteRow>
          <QuoteRow label="Deposit address">
            <span className="break-all">
              {refuelQuoteState.quote.depositTo}
            </span>
          </QuoteRow>
          <p className="text-sm text-muted-foreground">
            gas.zip ·{' '}
            {formatQuoteClock(refuelQuoteState.quote.fetchedAtMs)}
            {' · '}stale ~1 min.
          </p>
          {isGasZipQuoteStale(refuelQuoteState.quote) && (
            <p role="alert" className="text-base text-ink">
              Quote stale. Refresh it.
            </p>
          )}
          {refuelExecuteState.status === 'idle' &&
            refuelExecuteDisabledReason !== null && (
              <p className="text-sm text-muted-foreground">
                {refuelExecuteDisabledReason}
              </p>
            )}
          {refuelExecuteState.status === 'preparing' && (
            <p aria-live="polite" className="text-sm text-muted-foreground">
              Loading…
            </p>
          )}
          {refuelExecuteState.status === 'ready' && (
            <div className="space-y-2" role="group" aria-label="Refuel review">
              <p className="font-semibold">Check the deposit</p>
              <QuoteRow label="Deposit">
                {formatDisplayAmount(
                  refuelExecuteState.deposit.valueBaseUnits,
                  CHAIN_DECIMALS[fromChain],
                  fromConfig.symbol,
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
                  CHAIN_DECIMALS[toChain],
                  toConfig.symbol,
                )}
              </QuoteRow>
              <QuoteRow label="Max fee">
                {formatNativeWithSymbolCapped(
                  refuelExecuteState.maxFeeBaseUnits,
                  CHAIN_DECIMALS[fromChain],
                  fromConfig.symbol,
                )}
                {formatRefuelUsd(refuelReadyMaxFeeUsd) !== null &&
                  ` (about ${formatRefuelUsd(refuelReadyMaxFeeUsd)})`}
                {refuelExecuteState.gasEstimated
                  ? ''
                  : ' — upper bound, gas estimate unavailable'}
              </QuoteRow>
              <QuoteRow label="Max total">
                {formatNativeWithSymbolCapped(
                  (
                    BigInt(refuelExecuteState.deposit.valueBaseUnits) +
                    BigInt(refuelExecuteState.maxFeeBaseUnits)
                  ).toString(),
                  CHAIN_DECIMALS[fromChain],
                  fromConfig.symbol,
                )}
              </QuoteRow>
              <p className="text-sm text-muted-foreground">
                Fee is on top; unused gas is refunded.
              </p>
              <div className="flex flex-wrap gap-3">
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
              Signing…
            </p>
          )}
          {refuelExecuteState.status === 'broadcasting' && (
            <p aria-live="polite" className="text-sm text-muted-foreground">
              Broadcasting…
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
                  // Lane 3B: 44px tap target on mobile
                  // (inline-flex min-h-11, Lane 1B pattern).
                  className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4"
                >
                  View on explorer
                {/* Iter65: a new-tab link did not say so. */}
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              )}
              <p className="text-sm text-muted-foreground">
                {refuelExecuteState.confirmation === 'waiting'
                  ? 'Waiting for confirmation…'
                  : refuelExecuteState.confirmation === 'confirmed'
                    ? `Confirmed on ${fromConfig.displayName}. Your gas should arrive on ${toConfig.displayName} shortly.`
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
            </div>
          )}
        </section>
      )}
        </>
      )}
      {!isRefuelMode && quoteState.status === 'loading' && (
        <section
          aria-label="Quote loading"
          aria-live="polite"
          className="space-y-2 rounded-flat-sm border border-ink bg-paper p-4 text-base"
        >
          <SkeletonBar className="h-5 w-16" />
          <div className="flex justify-between gap-3">
            <SkeletonBar className="h-4 w-24" />
            <SkeletonBar className="h-5 w-32" />
          </div>
          <div className="flex justify-between gap-3">
            <SkeletonBar className="h-4 w-20" />
            <SkeletonBar className="h-4 w-28" />
          </div>
          <div className="flex justify-between gap-3">
            <SkeletonBar className="h-4 w-16" />
            <SkeletonBar className="h-4 w-24" />
          </div>
          <p className="text-sm text-muted-foreground">Loading…</p>
        </section>
      )}
      {!isRefuelMode && quoteState.status === 'no-route' && !amountExceedsBalance && (
        <p role="alert" className="text-base text-ink">
          No route for this pair.
        </p>
      )}
      {!isRefuelMode && quoteState.status === 'unavailable' && !amountExceedsBalance && (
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
      {!isRefuelMode && quoteState.status === 'ok' && !isSamePair && (
        <section
          aria-labelledby="swap-quote-heading"
          className="space-y-2 rounded-flat-sm border border-ink bg-paper p-4 text-base"
        >
          <h2 id="swap-quote-heading" className="font-semibold">
            Quote
          </h2>
          {swapRiskWarning !== null && (
            <p role="status" className="text-sm text-ink">
              {swapRiskWarning}
            </p>
          )}
          <div className="flex justify-between gap-3">
            <span className="shrink-0 text-ink">You receive</span>
            <span className="min-w-0 text-right text-xl font-semibold tabular-nums">
              {formatDisplayAmount(
                quoteState.quote.toAmountBaseUnits,
                toToken.decimals,
                toToken.symbol,
              )}
              {formatQuoteUsd(quoteState.quote.toAmountUsd) !== null &&
                ` (${formatQuoteUsd(quoteState.quote.toAmountUsd)})`}
            </span>
          </div>
          <QuoteRow label="You pay">
            {formatDisplayAmount(
              quoteState.fromAmountBaseUnits,
              fromToken.decimals,
              fromToken.symbol,
            )}
            {formatQuoteUsd(quoteState.quote.fromAmountUsd) !== null &&
              ` (${formatQuoteUsd(quoteState.quote.fromAmountUsd)})`}
          </QuoteRow>
          <QuoteRow label="Minimum received">
            {formatDisplayAmount(
              quoteState.quote.toAmountMinBaseUnits,
              toToken.decimals,
              toToken.symbol,
            )}
            {/* Deep Audit 2 (B-F5): slippage IS sent (1%), so when
                LI.FI returns a minimum equal to the expected amount
                the route is effectively fixed-rate — say so instead
                of showing two identical figures with no explanation. */}
            {quoteState.quote.toAmountMinBaseUnits === quoteState.quote.toAmountBaseUnits
              ? ' — fixed-rate route, no slippage'
              : null}
          </QuoteRow>
          {/* S6: the raw LI.FI tool slug ("near", "layerswap") is
              route jargon with no meaning for the user — the row names
              the provider that found the route, never the slug. The
              quote's own `tool` stays in the data (tests/fixtures),
              it is just not shown. */}
          {/* Deep Audit 3 (B-N1): "Best route" crowns only the best
              EXECUTABLE quote — bestProvider also wins among routes
              this wallet cannot execute (e.g. LI.FI from Solana),
              and crowning one of those misleads past the execution
              card below that says it cannot be executed. When LI.FI
              is best-but-not-executable the row says "Route via
              LI.FI" and the Velora note carries the "Best" label. */}
          <QuoteRow label="Route">
            LI.FI
          </QuoteRow>
          <QuoteRow label="Fees">
            {[
              quoteState.quote.gasUsd !== null
                ? `${formatQuoteUsd(quoteState.quote.gasUsd)} network`
                : null,
              quoteState.quote.feeUsd !== null
                ? `${formatQuoteUsd(quoteState.quote.feeUsd)} provider`
                : null,
            ]
              .filter(Boolean)
              .join(' + ') || '—'}
          </QuoteRow>
          <details>
            <summary className="min-h-11 cursor-pointer py-3.5 text-sm font-medium text-ink">
              Quote details
            </summary>
            <div className="space-y-2 pb-2">
              {quoteRate !== null && <QuoteRow label="Rate">{quoteRate}</QuoteRow>}
              {quoteInverseRate !== null && (
                <QuoteRow label="Inverse rate">{quoteInverseRate}</QuoteRow>
              )}
              <QuoteRow label="Price impact">
                {quoteState.quote.fromAmountUsd !== null &&
                quoteState.quote.toAmountUsd !== null &&
                Number(quoteState.quote.fromAmountUsd) > 0
                  ? `${Math.max(0, ((Number(quoteState.quote.fromAmountUsd) - Number(quoteState.quote.toAmountUsd)) / Number(quoteState.quote.fromAmountUsd)) * 100).toFixed(2)}%`
                  : '—'}
              </QuoteRow>
              {quoteState.quote.fromAmountUsd !== null &&
                quoteState.quote.toAmountUsd !== null &&
                Number(quoteState.quote.fromAmountUsd) > 0 &&
                (Number(quoteState.quote.fromAmountUsd) - Number(quoteState.quote.toAmountUsd)) /
                  Number(quoteState.quote.fromAmountUsd) >
                  0.05 && (
                  <p role="alert">
                    Price impact is above 5%. Check the minimum received
                    before swapping.
                  </p>
                )}
              <QuoteRow label="Arrives in">
                {quoteState.quote.executionDurationSeconds !== null &&
                quoteState.quote.executionDurationSeconds > 0
                  ? formatDurationSeconds(quoteState.quote.executionDurationSeconds)
                  : '—'}
              </QuoteRow>
              <QuoteRow label="Slippage">{formatSlippagePct(slippagePct)}%</QuoteRow>
            </div>
          </details>
          {/* Lane 3A: this card is LI.FI's quote — when Velora quotes
              more, the swap below uses Velora's numbers, not these.
              Say so here, or the card reads as the price of the swap. */}
          {executableProvider === 'velora' &&
            executableExpectedBaseUnits !== null && (
              <p className="text-sm text-muted-foreground">
                Velora best —{' '}
                {formatDisplayAmount(
                  executableExpectedBaseUnits,
                  toToken.decimals,
                  toToken.symbol,
                )}
                {formatQuoteUsd(executableExpectedUsd) !== null &&
                  ` (${formatQuoteUsd(executableExpectedUsd)})`}
                , used below.
              </p>
            )}
          <p className="text-sm text-muted-foreground">
            LI.FI ·{' '}
            {formatQuoteClock(quoteState.quote.fetchedAtMs)}
            {' · '}stale ~1 min.
          </p>
          {isSwapQuoteStale(quoteState.quote, quoteNowMs) && (
            <p role="alert" className="text-base text-ink">
              Quote stale. Refresh it.
            </p>
          )}
        </section>
      )}

      {/* Execution: the best executable quote, reviewed, approved
          where needed, signed, broadcast and followed to confirmed.
          Renders only after a quote attempt, for a usable pair. */}
      {!isRefuelMode &&
        quoteState.status !== 'idle' &&
        quoteState.status !== 'loading' &&
        !isSamePair &&
        !amountExceedsBalance &&
        executableProvider !== null && (
        <section
          aria-labelledby="swap-execute-heading"
          className="space-y-2 rounded-flat-sm border border-ink bg-paper p-4 text-base"
        >
          <h2 id="swap-execute-heading" className="font-semibold">
            Swap with {PROVIDER_INFO[executableProvider].name}
          </h2>
          {execState.status === 'idle' && (
            <>
              {/* S3: break-all — a long recipient address (Solana,
                  TON) overflowed this paragraph at 390 px. */}
              <p className="break-all">
                {formatDisplayAmount(
                  amountBaseUnits ?? '0',
                  fromToken.decimals,
                  fromToken.symbol,
                )}
                {' → '}
                {formatDisplayAmount(
                  executableMinBaseUnits ?? '0',
                  toToken.decimals,
                  toToken.symbol,
                )}{' '}
                at least, to {recipient} on {toConfig.displayName}.
              </p>
            </>
          )}
          {execState.status === 'review' && (
            <>
              <QuoteRow label="You send">
                {formatDisplayAmount(
                  amountBaseUnits ?? '0',
                  fromToken.decimals,
                  fromToken.symbol,
                )}
              </QuoteRow>
              {/* S3: the confirm shows the expected receive as well
                  as the minimum (Bitget's confirm rule: outAmount,
                  minAmount, gasTotalAmount). The expected comes from
                  the same live quote as the minimum; the execution
                  still guards on the minimum alone. */}
              {executableExpectedBaseUnits !== null && (
                <QuoteRow label="You receive">
                  {formatDisplayAmount(
                    executableExpectedBaseUnits,
                    toToken.decimals,
                    toToken.symbol,
                  )}
                  {formatQuoteUsd(executableExpectedUsd) !== null &&
                    ` (${formatQuoteUsd(executableExpectedUsd)})`}
                </QuoteRow>
              )}
              <QuoteRow label="You receive at least">
                {formatDisplayAmount(
                  execState.toAmountMinBaseUnits,
                  toToken.decimals,
                  toToken.symbol,
                )}
                {execState.toAmountMinBaseUnits === executableExpectedBaseUnits
                  ? ' — fixed-rate route, no slippage'
                  : null}
              </QuoteRow>
              <QuoteRow label="From network">
                {fromConfig.displayName}
              </QuoteRow>
              <QuoteRow label="To network">
                {toConfig.displayName}
              </QuoteRow>
              <QuoteRow label="Router">
                <span className="break-all">{execState.exec.to}</span>
                {/* Lane P2/P2.5 honest disclosure: both routers are
                    pinned — Velora to the live-fixture
                    AugustusSwapper, LI.FI to the published
                    LiFiDiamond for the source chain
                    (wallet/lifi-diamond.ts). Calldata is checked
                    to carry the reviewed amount/recipient and no
                    nested ERC-20 drain selector (swap-calldata.ts)
                    — a presence check, not a decode; facet
                    internals stay provider-trusted. */}
                <span className="block text-xs text-muted-foreground">
                  {execState.provider === 'velora'
                    ? 'Pinned Velora router — the contract the swap calls. The approval spender, the contract allowed to spend your token, is pinned to this same address. Bawa refuses any other router, and separately refuses any other approval spender.'
                    : 'Pinned LI.FI diamond for this network — the contract the swap calls. The approval spender, the contract allowed to spend your token, is pinned to this same diamond. Bawa refuses any other router, and separately refuses any other approval spender.'}
                </span>
              </QuoteRow>
              <QuoteRow label="Sends to">
                <span className="break-all">{recipient}</span>
              </QuoteRow>
              {/* Lane 3A: the review shows the provider fee, not just
                  the network gas cap — nothing about cost stays hidden
                  until after signing. Velora folds its fees into the
                  quoted output, so the review says that instead of a
                  number it never had. */}
              <QuoteRow label="Provider fee">
                {executableProvider === 'lifi'
                  ? quoteState.status === 'ok' &&
                    quoteState.quote.feeUsd !== null
                    ? formatQuoteUsd(quoteState.quote.feeUsd)
                    : '—'
                  : 'Fees reflected in the quoted output'}
              </QuoteRow>
              <QuoteRow label="Maximum network fee">
                {execState.exec.gasPriceBaseUnits !== null
                  ? formatNativeWithSymbolCapped(
                      (
                        BigInt(execState.exec.gasPriceBaseUnits) *
                        BigInt(execState.exec.gasLimitBaseUnits)
                      ).toString(),
                      CHAIN_DECIMALS[fromChain],
                      fromConfig.symbol,
                    )
                  : 'Filled from live network fees when you swap.'}
              </QuoteRow>
              <QuoteRow label="Slippage tolerance">
                {formatSlippagePct(slippagePct)}%
              </QuoteRow>
              {execState.allowance.kind === 'checking' && (
                <p aria-live="polite">Loading allowance…</p>
              )}
              {execState.allowance.kind === 'short' && (
                <p>
                  The approval spender may spend{' '}
                  {formatDisplayAmount(
                    execState.allowance.allowanceBaseUnits,
                    fromToken.decimals,
                    fromToken.symbol,
                  )}{' '}
                  of your {fromToken.symbol}. Approve exactly{' '}
                  {formatDisplayAmount(
                    amountBaseUnits ?? '0',
                    fromToken.decimals,
                    fromToken.symbol,
                  )}{' '}
                  only.
                  {execState.allowance.allowanceBaseUnits !== '0' &&
                    ' This sends two transactions: first reset the current allowance to zero, then approve the exact amount. Each needs its own network fee.'}
                </p>
              )}
              {execState.allowance.kind === 'unavailable' && (
                <p>
                  Allowance unavailable. Approve exactly{' '}
                  {formatDisplayAmount(
                    amountBaseUnits ?? '0',
                    fromToken.decimals,
                    fromToken.symbol,
                  )}{' '}
                  only.
                </p>
              )}
              {execState.allowance.kind === 'covered' && (
                <p>
                  Current allowance:{' '}
                  {formatDisplayAmount(
                    execState.allowance.allowanceBaseUnits,
                    fromToken.decimals,
                    fromToken.symbol,
                  )}{' '}
                  {fromToken.symbol}.
                  {amountBaseUnits !== null &&
                  BigInt(execState.allowance.allowanceBaseUnits) >
                    BigInt(amountBaseUnits)
                    ? ' That is more than this swap needs.'
                    : ''}
                </p>
              )}
              {execState.delegationWarning !== undefined && (
                <p role="alert">{execState.delegationWarning}</p>
              )}
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="secondary"
                  size="md"
                  onClick={() => setExecState({ status: 'idle' })}
                >
                  Cancel
                </Button>
              </div>
            </>
          )}
          {execState.status === 'approving' && (
            <>
              <p aria-live="polite">
                Approving exactly{' '}
                {formatDisplayAmount(
                  amountBaseUnits ?? '0',
                  fromToken.decimals,
                  fromToken.symbol,
                )}{' '}
                for the approval spender…
              </p>
              {execState.approvalTxHash !== null && (
                <p className="break-all">
                  Approval submitted: {execState.approvalTxHash}
                  {execState.approvalExplorerUrl !== null && (
                    <>
                      {' — '}
                      <a
                        href={execState.approvalExplorerUrl}
                        target="_blank"
                        rel="noreferrer"
                        // Lane 3B: 44px tap target on mobile
                        // (inline-flex min-h-11, Lane 1B pattern).
                        className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                      >
                        View on Explorer
                      <span className="sr-only"> (opens in a new tab)</span>
                      </a>
                    </>
                  )}
                </p>
              )}
            </>
          )}
          {execState.status === 'ready' && (
            <>
              <p>
                Approved — the approval spender may spend exactly{' '}
                {formatDisplayAmount(
                  amountBaseUnits ?? '0',
                  fromToken.decimals,
                  fromToken.symbol,
                )}
                .
              </p>
              {execState.delegationWarning !== undefined && (
                <p role="alert">{execState.delegationWarning}</p>
              )}
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="secondary"
                  size="md"
                  onClick={() => setExecState({ status: 'idle' })}
                >
                  Cancel
                </Button>
              </div>
            </>
          )}
          {execState.status === 'swapping' && (
            <p aria-live="polite">Signing and broadcasting…</p>
          )}
          {execState.status === 'submitted' && (
            <>
              <p role="status">
                Submitted — waiting for confirmation…
              </p>
              <p className="break-all">
                Transaction {execState.txHash}
              </p>
              {/* Lane 3B: 44px tap target on mobile (inline-flex
                  min-h-11, Lane 1B inline-link pattern). */}
              {execState.explorerUrl !== null && (
                <a
                  href={execState.explorerUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                >
                  View on Explorer
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              )}
            </>
          )}
          {execState.status === 'confirmed' && (
            <>
              <p role="status">Swap confirmed.</p>
              <p className="break-all">
                Transaction {execState.txHash}
              </p>
              {/* Lane 3B: 44px tap target on mobile (inline-flex
                  min-h-11, Lane 1B inline-link pattern). */}
              {execState.explorerUrl !== null && (
                <a
                  href={execState.explorerUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                >
                  View on Explorer
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              )}
              <Button
                type="button"
                variant="secondary"
                size="md"
                onClick={() => setExecState({ status: 'idle' })}
              >
                Swap again
              </Button>
            </>
          )}
          {execState.status === 'unknown' && (
            <>
              <p role="alert">
                Confirmation could not be tracked. Check the explorer —
                do not re-send.
              </p>
              <p className="break-all">
                Transaction {execState.txHash}
              </p>
              {/* Lane 3B: 44px tap target on mobile (inline-flex
                  min-h-11, Lane 1B inline-link pattern). */}
              {execState.explorerUrl !== null && (
                <a
                  href={execState.explorerUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                >
                  View on Explorer
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              )}
            </>
          )}
          {execState.status === 'error' && (
            <>
              <p role="alert">{execState.reason}</p>
              {execState.txHash !== undefined && (
                <p className="break-all">
                  Transaction {execState.txHash}
                </p>
              )}
              {execState.explorerUrl !== undefined &&
                execState.explorerUrl !== null && (
                  <a
                    href={execState.explorerUrl}
                    target="_blank"
                    rel="noreferrer"
                    // Lane 3B: 44px tap target on mobile
                    // (inline-flex min-h-11, Lane 1B pattern).
                    className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                  >
                    View on Explorer
                  <span className="sr-only"> (opens in a new tab)</span>
                  </a>
                )}
            </>
          )}
        </section>
      )}

      {/* The best quote exists but cannot be executed here — say
          which route it is and why, instead of a Swap button that
          cannot work. */}
      {!isRefuelMode &&
        quoteState.status !== 'idle' &&
        quoteState.status !== 'loading' &&
        !isSamePair &&
        !amountExceedsBalance &&
        executableProvider === null &&
        bestProvider !== null && (
        <section
          aria-labelledby="swap-execute-heading"
          className="space-y-2 rounded-flat-sm border border-ink bg-paper p-3 text-base"
        >
          <h2 id="swap-execute-heading" className="font-semibold">
            Swap
          </h2>
          {bestProvider === 'stonfi' && fromChain === 'ton' ? (
            <p>
              The best quote is STON.fi — sign, then broadcast, with
              the button above.
            </p>
          ) : bestProvider === 'stonfi' ? (
            <p>
              The best quote is STON.fi, and this wallet executes
              STON.fi swaps only from TON.
            </p>
          ) : (
            <p>
              The best quote is {PROVIDER_INFO[bestProvider].name}, but
              its route from {fromConfig.displayName} cannot be executed
              in this wallet yet.
            </p>
          )}
        </section>
      )}

      {!isRefuelMode &&
        quoteState.status !== 'idle' &&
        quoteState.status !== 'loading' &&
        !isSamePair &&
        !amountExceedsBalance && (
        // Deep Audit 4 (F2, §5.1 rebuild): the comparison is detail,
        // not the decision — it sits behind a disclosure that names
        // the best provider, so the quoted screen reads quote, then
        // execution, without 500 px of provider rows in between. It
        // opens by default only when the execution itself runs
        // through it (STON.fi from TON: the Sign order button lives
        // here). The rows stay mounted inside, so every control
        // keeps working exactly as before.
        <details
          aria-labelledby="swap-compare-heading"
          className="rounded-flat-sm border border-ink bg-paper p-3 text-base"
          open={compareOpen}
          onToggle={(event) => setCompareOpen(event.currentTarget.open)}
        >
          <summary
            id="swap-compare-heading"
            className="min-h-11 cursor-pointer py-3.5 text-base font-semibold text-ink"
          >
            Compare providers
            {/* Deep Audit 5 (B-N8): the suffix crowns the best quote
                only when it is also executable — the DA4 badge fix
                (isBestExecutableQuote) gated the four row badges but
                not this summary, so the closed disclosure still read
                "LI.FI best" for a quote the wallet cannot execute.
                When the best provider is not executable the summary
                reads plain "Compare providers" and the execution
                card above says why. */}
            {bestProvider !== null &&
              isBestExecutableQuote(bestProvider) &&
              ` · ${PROVIDER_INFO[bestProvider].name} best`}
          </summary>
          <div className="space-y-3 pt-2">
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
                {isBestExecutableQuote('lifi') && (
                  <>
                    {' '}
                    <Badge variant="success" size="sm">
                      Best quote
                    </Badge>
                  </>
                )}
              </p>
            ) : quoteState.status === 'no-route' ? (
              <p>
                No route.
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
                return <p>—</p>;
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
                    {isBestExecutableQuote('relay') && (
                      <>
                        {' '}
                        <Badge variant="success" size="sm">
                          Best quote
                        </Badge>
                      </>
                    )}
                  </p>
                );
              }
              if (relayState.status === 'no-route') {
                return <p>No route.</p>;
              }
              return <p>{relayState.reason}</p>;
            })()}
          </div>
          <div className="space-y-1">
            <div className="flex justify-between gap-3">
              <span className="font-semibold">Velora</span>
              <span className="text-right text-muted-foreground">
                {PROVIDER_INFO.velora.feeNote}
              </span>
            </div>
            {(() => {
              const coverage = pairProviders.find(
                (entry) => entry.provider === 'velora',
              );
              if (coverage?.status === 'not-covered') {
                return <p>{coverage.reason}</p>;
              }
              if (veloraState === null) {
                return <p>—</p>;
              }
              if (veloraState.status === 'ok') {
                return (
                  <p>
                    {formatDisplayAmount(
                      veloraState.quote.toAmountBaseUnits,
                      toToken.decimals,
                      toToken.symbol,
                    )}
                    {formatQuoteUsd(veloraState.quote.toAmountUsd) !== null &&
                      ` (${formatQuoteUsd(veloraState.quote.toAmountUsd)})`}
                    {isBestExecutableQuote('velora') && (
                      <>
                        {' '}
                        <Badge variant="success" size="sm">
                          Best quote
                        </Badge>
                      </>
                    )}
                  </p>
                );
              }
              if (veloraState.status === 'no-route') {
                return <p>No route.</p>;
              }
              return <p>{veloraState.reason}</p>;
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
              <p>—</p>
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
                  {isBestExecutableQuote('stonfi') && (
                    <>
                      {' '}
                      <Badge variant="success" size="sm">
                        Best quote
                      </Badge>
                    </>
                  )}
                </p>
                {stonfiState.quote.tradeStartDeadlineMs !== null && (
                  <p>
                    Until{' '}
                    {formatQuoteClock(
                      stonfiState.quote.tradeStartDeadlineMs,
                    )}{' '}
                    — refresh before acting.
                  </p>
                )}
                {fromChain === 'ton' && (
                  <>
                    <p>{STONFI_TON_SIGNING_MESSAGE}</p>
                    {stonfiSignState.status === 'idle' && (
                      <>
                        <p>
                          Nothing is sent until you broadcast.
                        </p>
                        {storedHtlcSecret !== null && (
                          <p>
                            Settlement secret already saved in your
                            vault (message{' '}
                            {storedHtlcSecret.messageHash}).
                          </p>
                        )}
                      </>
                    )}
                    {stonfiSignState.status === 'signing' && (
                      <p aria-live="polite">Signing the order…</p>
                    )}
                    {stonfiSignState.status === 'signed' && (
                      <>
                        <p role="status">
                          Signed, not broadcast. From{' '}
                          {stonfiSignState.from} ({stonfiSignState.messageCount}{' '}
                          message{stonfiSignState.messageCount === 1 ? '' : 's'},
                          valid until{' '}
                          {formatQuoteClock(
                            stonfiSignState.validUntil * 1000,
                          )}
                          .
                        </p>
                        <p className="break-all">
                          Message hash {stonfiSignState.messageHash}
                        </p>
                        {stonfiSignState.htlcSecretHex !== null &&
                          (stonfiSignState.secretPersisted ? (
                            <p>
                              Settlement secret saved in your vault.
                            </p>
                          ) : (
                            <p role="alert">
                              Secret not saved. Do not broadcast — sign
                              again.
                            </p>
                          ))}
                        {stonfiBroadcastState.status === 'broadcasting' && (
                          <p aria-live="polite">Broadcasting the order…</p>
                        )}
                        {stonfiBroadcastState.status === 'submitted' && (
                          <>
                            <p role="status">
                              Broadcast. Check the explorer for confirmation.
                            </p>
                            <p className="break-all">
                              Message hash {stonfiBroadcastState.messageHash}
                            </p>
                            <a
                              href={stonfiBroadcastState.explorerUrl}
                              target="_blank"
                              rel="noreferrer"
                              // Lane 3B: 44px tap target on mobile
                              // (inline-flex min-h-11, Lane 1B pattern).
                              className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                            >
                              View on Explorer
                            <span className="sr-only"> (opens in a new tab)</span>
                            </a>
                            {/* 1A-F18: disclosure step — the settlement
                                is claimed by revealing the secret. The
                                secret is loaded from the vault-backed
                                store only on this tap, never before
                                broadcast; anyone with it can claim the
                                settlement, so it is revealed only to
                                complete this swap. */}
                            <p>
                              Reveal the secret only to claim this
                              settlement — anyone with it can claim.
                            </p>
                            {stonfiDisclosureState.status === 'idle' && (
                              <Button
                                type="button"
                                variant="secondary"
                                size="md"
                                onClick={() => void handleRevealStonfiSecret()}
                              >
                                Reveal settlement secret
                              </Button>
                            )}
                            {stonfiDisclosureState.status ===
                              'revealing' && (
                              <p aria-live="polite">
                                Loading…
                              </p>
                            )}
                            {stonfiDisclosureState.status === 'error' && (
                              <>
                                <p role="alert">
                                  {stonfiDisclosureState.reason}
                                </p>
                                <Button
                                  type="button"
                                  variant="secondary"
                                  size="md"
                                  onClick={() =>
                                    void handleRevealStonfiSecret()
                                  }
                                >
                                  Retry reveal
                                </Button>
                              </>
                            )}
                            {stonfiDisclosureState.status ===
                              'revealed' && (
                              <>
                                {/* Iter56: a revealed secret must not
                                    reach a printer spool or print-to-PDF
                                    file, like the recovery phrase. */}
                                <div data-print-hide>
                                <p className="break-all">
                                  Settlement secret{' '}
                                  {stonfiDisclosureState.secretHex}
                                </p>
                                <CopyButton
                                  value={stonfiDisclosureState.secretHex}
                                  label="Copy settlement secret"
                                  copyLabel="Copy secret"
                                  sensitive
                                />
                                <Button
                                  type="button"
                                  variant="secondary"
                                  size="md"
                                  onClick={handleForgetStonfiSecret}
                                >
                                  Forget this secret
                                </Button>
                                </div>
                                <p className="bawa-print-only text-base">
                                  Settlement secret hidden in print.
                                </p>
                              </>
                            )}
                          </>
                        )}
                        {stonfiBroadcastState.status === 'error' && (
                          <p role="alert">{stonfiBroadcastState.reason}</p>
                        )}
                      </>
                    )}
                    {stonfiSignState.status === 'error' && (
                      <p role="alert">{stonfiSignState.reason}</p>
                    )}
                  </>
                )}
              </>
            ) : stonfiState.status === 'no-quote' ? (
              <p>
                No quote.
              </p>
            ) : (
              <p>{stonfiState.reason}</p>
            )}
          </div>
          </div>
        </details>
      )}
      </div>

      {/* Deep Audit 5 (F2): "Which N chains" moved down here, below
          the form and the quote — it is reference copy, and in the
          header it pushed Get quote (and the quote's Refresh) below
          the mobile nav. The disclosure itself is unchanged. */}
      <details>
        {/* Lane 3B: the summary is a 20px tap target on mobile —
            min-h-11 + py-3.5 makes it 44px (Lane 1B pattern). No
            display:flex: that would drop the disclosure marker. */}
        <summary className="min-h-11 cursor-pointer py-3.5 text-sm font-medium text-foreground">
          Chains swap does not cover ({UNCOVERED_CHAINS.length})
        </summary>
        <p className="mt-2 text-sm leading-5 text-muted-foreground">
          {UNCOVERED_CHAINS.map((chain) => chainConfig(chain).displayName).join(', ')}.
        </p>
      </details>

    </div>
  );
}
