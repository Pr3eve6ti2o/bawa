// asset-rows.tsx — AssetRows: the token rows of the Assets list.
//
// One row per token: logo (via token-logo.tsx), balance, price; rows
// link to the asset-detail page and preload its route (preloadRoute
// from ./route-preload). §5.8 (U2a): one row per TOKEN, not per
// chain — a token on several chains (USDT, USDC, ETH) is one grouped
// row whose detail view breaks it down by chain. §5.3 (U2a): no
// Verified mark on any row — the mark lives only in the Add Token
// flow. Lane G, Phase 11: the preload registry moved from app/ to
// screens/ and the /assets list loader out to
// app/asset-list-preload.ts, which broke the asset-rows ->
// route-preload -> asset-list -> asset-rows cycle (and the
// screens-imports-app layer violation with it).

import {
  useEffect,
  useMemo,
  useState,
  type MouseEvent as ReactMouseEvent,
  type ReactNode,
} from 'react';
import { Link } from 'react-router';
import { preloadRoute } from './route-preload';
import { useHideBalance } from './use-hide-balance';
import { ensureAdapters, useWallet } from '../state/wallet-context';
import type { BalanceState } from '../state/wallet-context';
import { availableFor, chainConfig, mainnetLabel, SUPPORTED_CHAINS } from '../wallet/chains';
import { shortenAddress } from '../wallet/address-detection';
import { CHAIN_DECIMALS, formatListAmountWithSymbol, formatNativeWithSymbolCapped } from '../wallet/chain-amount-format';
import { formatFiatUSD } from '../wallet/money';
import { fiatValueForBalance, formatChangePct, isFreshQuote, quoteFreshnessLabel, unitPriceForChain } from '../wallet/prices';
import type {
  FiatValueResult,
  PriceEntry,
  PriceMap,
  UnitPrice,
} from '../wallet/prices';
import {
  DEFAULT_TOKENS,
  isDefaultToken,
  isVerifiedToken,
  shortContract,
  tokenKeyOf,
  tokenSlug,
  type TokenRecord,
} from '../wallet/tokens';
import { watchIdentity } from '../wallet/identity';
import {
  identifierSearchMatches,
  identifierSearchPrefixMatches,
  normalizeSearchText,
  searchTextMatches,
} from '../wallet/search';
import {
  canonicalTokenSymbol,
  compareSummedAmounts,
  formatSummedAmount,
  type SummedAmountPart,
} from './token-groups';
import {
  fiatValueForTokenBalance,
  type TokenPriceMap,
} from '../wallet/token-prices';
import { AssetRow } from '../ui/components/asset-row';
import { InlineCopyButton } from '../ui/components/inline-copy-button';
import { Badge } from '../ui/components/badge';
import { Button } from '../ui/components/button';
import { NumberTicker } from '../ui/components/number-ticker';
import { EmptyState, copyFullValue } from '../ui/components/patterns';
import type { ChainId } from '../engine/boundary';
import { ChainLogo, TokenLogo } from './token-logo';

/**
 * Per-unit price cell: a fresh per-unit price, a price-feed state label,
 * or nothing (while the first price fetch is still in flight, idle
 * entries read as unavailable, so no price state is shown rather than a
 * premature failure).
 */
type PriceCell =
  | { kind: 'fresh'; text: string }
  | { kind: 'state'; text: 'Unavailable' | '—' }
  | { kind: 'missing' };

function priceCell(displayUnit: UnitPrice): PriceCell {
  if (displayUnit.kind === 'fresh') return { kind: 'fresh', text: displayUnit.text };
  if (displayUnit.kind === 'expired') return { kind: 'state', text: 'Unavailable' };
  if (displayUnit.kind === 'unavailable') return { kind: 'state', text: 'Unavailable' };
  // F4 (I-19): a failed price is a quiet dash on the row, not a
  // "Unavailable" label on every row — the failure is named once, in
  // the list-level banner below.
  if (displayUnit.kind === 'error') return { kind: 'state', text: '—' };
  return { kind: 'missing' };
}

/**
 * P0-A (24h on the row): the 24 h movement from the entry's quote, when
 * the feed sent one. Fresh by the app's own 10-minute rule → plain;
 * older than that — an expired quote, or a last-good quote carried over
 * a 429 by mergePreservingFreshEntries — → the same figure with a
 * "stale" marker, never dropped and never a fabricated 0.00%. A
 * fallback quote carries no change, and an error with no previous quote
 * has none either; both omit the movement. P3-B (style B): the change
 * is coloured by direction — green up, red down, muted flat — on top
 * of the +/- sign, never instead of it (colour is never the only
 * signal). The 4-colour cap used to forbid this; DECISIONS.md §42
 * restores semantic colours.
 */
type RowChange24h = { text: string; stale: boolean; direction: 'up' | 'down' | 'flat' };

function change24hForEntry(
  entry: PriceEntry | undefined,
  nowMs: number,
): RowChange24h | undefined {
  if (entry?.status !== 'fresh' && entry?.status !== 'expired') return undefined;
  const pct = entry.quote.change24hPct;
  if (typeof pct !== 'number' || !Number.isFinite(pct)) return undefined;
  return {
    text: `24h ${formatChangePct(pct)}`,
    // F5 (polish, L4): a movement carried over from an older quote
    // (the price layer keeps the last-known 24h when a fallback quote
    // arrives without one) reads stale, like an expired quote's.
    stale: !isFreshQuote(entry.quote, nowMs) || entry.quote.change24hStale === true,
    // Iter62: the text now names a tiny movement with its
    // sign ("+<0.01%"), so glyph and colour follow the sign
    // too instead of reading flat beside a signed figure.
    direction: pct === 0 ? 'flat' : pct > 0 ? 'up' : 'down',
  };
}

/** The change's colour class: green up, red down, muted flat. */
function change24hClass(change: RowChange24h): string | undefined {
  return change.direction === 'up'
    ? 'text-success'
    : change.direction === 'down'
      ? 'text-error'
      : undefined;
}

/**
 * S1: the direction glyph for a 24 h change (▲ up, ▼ down, none flat) —
 * the same sign + number + colour + glyph rule as AssetRow's own change
 * line. Aria-hidden: the +/- sign already says the direction to
 * assistive tech.
 */
function changeGlyph(change: RowChange24h): ReactNode {
  if (change.direction === 'flat') return null;
  return (
    <span aria-hidden="true">
      {change.direction === 'up' ? '▲ ' : '▼ '}
    </span>
  );
}

/**
 * One asset's row — a native chain or a token — computed once and
 * rendered by either variant (list rows or the wide table). The
 * computation is the same either way, so a balance or price state can
 * never disagree between the two layouts. Only the failed row is ever
 * marked — a failure never blanks the rest of the list (layout
 * findings §4, Lane B).
 */
/**
 * §5.8 (U2a): a grouped row — one token across chains. `members` are
 * the single-chain rows the group folds; the group model itself
 * carries the aggregates (title, amount, value, price) so the
 * renderers treat it like any other row. A group with one member is
 * never built — a single-chain token stays a plain row.
 */
type GroupInfo = {
  canonicalSymbol: string;
  members: AssetRowModel[];
  /** Members whose balance failed — the group's value is partial then. */
  failedCount: number;
};

type AssetRowModel =
  | {
      kind: 'loading';
      key: string;
      title: string;
      subtitle: string;
      /** Lane 4 (UX-major, data): the full search text — name,
          symbol, chain id and (for tokens) the whole contract
          address — so search matches more than the two lines shown. */
      searchText?: string;
      /** Iter55: identifiers (contract, watch address) searched
          by identity spelling, never lowercased with the text. */
      searchIds?: readonly string[];
      link: string;
      isToken: boolean;
      /** §5.8 (U2a): the chain this row is on — the grouping key
          reads it, so a token's chains can be listed, not guessed. */
      chain: ChainId;
      logoChain: ChainId | null;
      logoSymbol: string;
      /** Lane A: the token's resolved icon URL (null = no icon). */
      logoIconUrl?: string | null;
      /** Lane A: may the bundled symbol logo be shown (defaults only). */
      logoAllowSymbol?: boolean;
      /**
       * (3) Watch-only row: this row is a watched address's balance,
       * not the HD wallet's. It is labelled Watch-only and never
       * rendered as a link, so it can never offer Send.
       */
      watchOnly?: boolean;
      /** (3) The watched address behind a watch-only row — the group
          link keeps it (?wallet=watch:<address>), so a watched group
          never leads to a screen showing the vault's balances. */
      watchAddress?: string;
      /** §5.8 (U2a): set when this row is a group, not a single row. */
      group?: GroupInfo;
    }
  | {
      kind: 'unavailable';
      key: string;
      title: string;
      subtitle: string;
      /** Lane 4 (UX-major, data): full search text (see above). */
      searchText?: string;
      /** Iter55: identifiers (contract, watch address) searched
          by identity spelling, never lowercased with the text. */
      searchIds?: readonly string[];
      symbol: string;
      statusText: string;
      price: PriceCell;
      /** P0-A: the 24 h movement for the price cell, when the feed sent one. */
      change24h?: RowChange24h;
      link: string;
      isToken: boolean;
      chain: ChainId;
      logoChain: ChainId | null;
      logoSymbol: string;
      logoIconUrl?: string | null;
      logoAllowSymbol?: boolean;
      /** §5.2 (U2a): the ticker beside the title, e.g. USDC. */
      ticker?: string;
      /** §5.2 (U2a): the chain beside the title — the chain name, or
          "N chains" for a group. */
      chainChip?: string;
      /** §5.2 (U2a): the full contract behind the truncated subtitle,
          for the row's Copy button. */
      contractCopyValue?: string;
      /** (3) Watch-only row (see the loading variant). */
      watchOnly?: boolean;
      watchAddress?: string;
      /** §5.8 (U2a): set when this row is a group, not a single row. */
      group?: GroupInfo;
    }
  | {
      kind: 'ready';
      key: string;
      title: string;
      subtitle: string;
      /** Lane 4 (UX-major, data): full search text (see above). */
      searchText?: string;
      /** Iter55: identifiers (contract, watch address) searched
          by identity spelling, never lowercased with the text. */
      searchIds?: readonly string[];
      symbol: string;
      balanceStatus: 'zero' | 'available';
      amount: string;
      /**
       * F5 (polish, L2): the list-capped amount (at most 6 decimals)
       * for the table variant — the Assets screen. H1 (S1 L1) capped
       * `amount` the same way, so the dashboard list no longer shows
       * full precision either; the detail screen keeps full precision.
       */
      listAmount: string;
      valueText: string | undefined;
      /**
       * S1: the holding's fiat value in minor units, when the feed
       * priced it — the sort key for value-descending order. A row
       * the feed could not price has none, so it sorts after the
       * priced rows instead of being guessed at $0.
       */
      valueMinorUnits?: number;
      detail: string;
      price: PriceCell;
      /** P0-A: the 24 h movement for the price cell, when the feed sent one. */
      change24h?: RowChange24h;
      link: string;
      isToken: boolean;
      chain: ChainId;
      logoChain: ChainId | null;
      logoSymbol: string;
      logoIconUrl?: string | null;
      logoAllowSymbol?: boolean;
      /** §5.2 (U2a): the ticker beside the title, e.g. USDC. */
      ticker?: string;
      /** §5.2 (U2a): the chain beside the title — the chain name, or
          "N chains" for a group. */
      chainChip?: string;
      /** §5.2 (U2a): the full contract behind the truncated subtitle,
          for the row's Copy button. */
      contractCopyValue?: string;
      /**
       * §5.8 (U2a): the amount in base units + its decimals, so a
       * group can sum its members exactly (a float sum would drift).
       * A zero balance carries '0'.
       */
      amountBaseUnits?: string;
      amountDecimals?: number;
      /** (3) Watch-only row (see the loading variant). */
      watchOnly?: boolean;
      watchAddress?: string;
      /** §5.8 (U2a): set when this row is a group, not a single row. */
      group?: GroupInfo;
    };

function RowLogo({ model }: { model: AssetRowModel }) {
  if (model.logoChain !== null) return <ChainLogo chain={model.logoChain} />;
  return (
    <TokenLogo
      symbol={model.logoSymbol}
      iconUrl={model.logoIconUrl ?? null}
      allowSymbolLogo={model.logoAllowSymbol ?? true}
    />
  );
}

/**
 * Lane G: "no wallet for this chain" — the vault does not exist and no
 * watch-only address was imported for the chain, so no balance fetch
 * can ever run. The check is per chain, not per screen: a watch-only
 * xpub for one chain still loads real balances for that chain, while
 * the other chains show zero. The vaultState test matters — a locked
 * vault also has no addresses in state (locking clears them), and a
 * locked vault must keep its unavailable state and Unlock prompt, never
 * a zero that would hide real funds.
 */
function hasAddressForChain(
  wallet: ReturnType<typeof useWallet>,
  chain: ChainId,
): boolean {
  const vaultList = wallet.vaultAddresses?.[chain] ?? [];
  const watchList = wallet.addresses?.[chain] ?? [];
  return vaultList.length > 0 || watchList.length > 0;
}

function noWalletForChain(
  wallet: ReturnType<typeof useWallet>,
  chain: ChainId,
): boolean {
  return wallet.vaultState === 'no-vault' && !hasAddressForChain(wallet, chain);
}

/**
 * Lane G: the balance a no-wallet row renders. A balance that can never
 * be fetched — still loading before the first refresh, or unavailable
 * with no-address after it — is zero: a wallet that does not exist
 * holds nothing, and a Retry for it could only fail again (the owner
 * saw 44 of them on /assets). A devnet token with no contract is zero
 * the same way: test mode has no token contracts by construction. Any
 * other failure (a real fetch that failed, a disabled chain) keeps its
 * unavailable state and its Retry — retrying those may succeed.
 */
function noWalletBalance(balance: BalanceState): BalanceState {
  if (balance.status === 'loading') return { status: 'zero', value: '0' };
  if (
    (balance.status === 'unavailable' || balance.status === 'error') &&
    (balance.reason === 'no-address' || balance.reason === 'devnet-no-tokens')
  ) {
    return { status: 'zero', value: '0' };
  }
  return balance;
}

/**
 * Shared fiat/detail computation for the native and token row models.
 * Lane 2 (redesign): one meaning per column, everywhere. The VALUE is
 * always the holding's fiat value — "$0.00" for a genuine zero balance
 * (0 x any price is $0.00, even with a stale feed), the computed fiat
 * value for a funded row, nothing when the value is genuinely unknown
 * (failed balance, stale price on a funded row, valueless devnet
 * balance). The DETAIL is always the bare per-unit price ("$61,706.00",
 * Lane D #49: no "per <symbol>" label) when the feed is fresh, or
 * the price state label ("Unavailable", or
 * a quiet "—" when the feed errored) when it is not.
 * The old shape put the per-unit price in the value slot for zero rows
 * (so a zero BTC row headlined $59,090.00 on the dashboard while the
 * asset table headlined $0.00 for the same row) and repeated the
 * freshness + source ("per BTC · Updated just now · CoinGecko") on
 * every row; that provenance now lives once above the list (see
 * priceProvenanceLine), not on every row.
 * Devnet stays the exception it was: a funded test balance is
 * valueless, so its value slot shows the live per-unit price instead
 * (isGenuineZero false + devnet-forced zero), exactly as before.
 */
function fiatDetail(
  initialDetail: string,
  fiat: FiatValueResult,
  displayUnit: UnitPrice,
  devnet: boolean,
  isGenuineZero: boolean,
  // G10: false only on a cold start whose first price fetch has not
  // settled — an expired cached quote then reads as loading, never
  // as a settled "Unavailable". Undefined (a caller that does not
  // thread the signal) keeps the settled reading.
  priceFeedSettled: boolean | undefined = true,
): { fiatText: string | undefined; detail: string } {
  const effectiveFiat =
    devnet && fiat.kind === 'fiat' ? { kind: 'zero' as const } : fiat;
  // The per-unit price line, or the price state when the feed is not fresh.
  // §5.3 (U2a): no "· Verified (source)" suffix on a row's detail any
  // more — the mark lives only in the Add Token flow, so the detail
  // is the bare price line, never a verification claim.
  const priceLine =
    displayUnit.kind === 'fresh'
      ? displayUnit.text
      : displayUnit.kind === 'expired'
        ? priceFeedSettled === false
          ? 'Loading…'
          : 'No price'
        : displayUnit.kind === 'unavailable'
          ? 'No price'
          : displayUnit.kind === 'error'
            ? 'No price'
            : initialDetail;
  switch (effectiveFiat.kind) {
    case 'fiat':
      return {
        fiatText: effectiveFiat.text,
        detail: priceLine,
      };
    case 'zero':
      // A genuine zero balance is worth $0.00 whatever the feed says;
      // a devnet-funded balance forced into this branch keeps the old
      // shape — the live per-unit price in the value slot.
      if (isGenuineZero) {
        return {
          fiatText: '$0.00',
          detail: priceLine,
        };
      }
      return {
        fiatText:
          displayUnit.kind === 'fresh' ? displayUnit.text : undefined,
        detail: priceLine,
      };
    case 'balance-unavailable':
      return {
        fiatText: undefined,
        detail: priceLine,
      };
    case 'expired':
      // G10: before the first settle this is the persisted cache
      // still being refreshed — loading, with no fiat figure (never
      // a fabricated $0.00, never the stale quote as fresh).
      return {
        fiatText: undefined,
        detail: priceFeedSettled === false ? 'Loading…' : 'No price',
      };
    case 'unavailable':
      return { fiatText: undefined, detail: 'No price' };
    case 'error':
      return { fiatText: undefined, detail: 'No price' };
  }
}

/**
 * S1: one skeleton bar — the same pulsing ink bar the Skeleton
 * component draws, as a bare block so a loading row can mimic the
 * real row's shape (icon + lines + right-hand figures) instead of
 * one wide bar in a box.
 */
function SkeletonBar({ className }: { className: string }) {
  return (
    <span
      aria-hidden="true"
      // Iter17: fixed rem widths double at 200% text and pushed the
      // loading row past the viewport (489px at 412px).
      className={`${className} max-w-full`}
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

/**
 * Shared loading row for the list and the wide table: the skeleton
 * mimics the real row layout (RESEARCH.md S1 pattern 5: a skeleton
 * that mimics a layout the real data never fills is a placeholder,
 * not a state) — icon circle + title/subtitle/amount lines on the
 * left, value + price lines on the right; the table variant mimics
 * its four-column grid. The old single bar in a bordered box read as
 * a placeholder, not as a row still loading.
 * Lane 2 (dashboard row count): a row still loading is still a row —
 * with a link it navigates to its asset detail like a settled row, so
 * the linked-row count is the full list from the first paint, not only
 * after the slowest fetch lands. Watch-only rows link to their watched
 * detail (F5, D1) — the detail disables Send/Swap there.
 */
function RowLoadingStatus({
  title,
  link,
  variant = 'list',
}: {
  title: string;
  link?: string;
  variant?: 'list' | 'table';
}) {
  const inner = (
    <>
      {variant === 'table' ? (
        <div className={TABLE_GRID}>
          <span className="col-start-1 row-start-1 flex min-w-0 items-center gap-3 @md:col-start-auto @md:row-start-auto">
            <SkeletonBar className="h-10 w-10 shrink-0" />
            <span className="min-w-0 flex-1 space-y-2">
              <SkeletonBar className="h-4 w-28" />
              <SkeletonBar className="h-3 w-36" />
            </span>
          </span>
          <span className="col-start-1 row-start-2 @md:col-start-auto @md:row-start-auto">
            <SkeletonBar className="h-4 w-20 @md:ml-auto" />
          </span>
          <span className="col-start-2 row-start-2 @md:col-start-auto @md:row-start-auto">
            <span className="block space-y-2">
              <SkeletonBar className="ml-auto h-4 w-16" />
              <SkeletonBar className="ml-auto h-3 w-14" />
            </span>
          </span>
          <span className="col-start-2 row-start-1 @md:col-start-auto @md:row-start-auto">
            <SkeletonBar className="ml-auto h-4 w-16" />
          </span>
        </div>
      ) : (
        <div className="flex min-h-[68px] items-center justify-between gap-3 px-4 py-3">
          <div className="flex min-w-0 flex-1 items-center gap-3">
            <SkeletonBar className="h-10 w-10 shrink-0" />
            <div className="min-w-0 flex-1 space-y-2">
              <SkeletonBar className="h-4 w-28" />
              <SkeletonBar className="h-3 w-36" />
              <SkeletonBar className="h-4 w-20" />
            </div>
          </div>
          <div className="shrink-0 space-y-2">
            <SkeletonBar className="ml-auto h-4 w-16" />
            <SkeletonBar className="ml-auto h-3 w-14" />
          </div>
        </div>
      )}
      <span role="status" className="sr-only">{`Loading ${title} balance…`}</span>
    </>
  );
  return (
    <li>
      {link === undefined ? (
        inner
      ) : (
        <Link to={link} className="block" onMouseEnter={() => preloadRoute(link)} onFocus={() => preloadRoute(link)}>
          {inner}
        </Link>
      )}
    </li>
  );
}

function getNativeRowModel(
  chain: ChainId,
  wallet: ReturnType<typeof useWallet>,
  prices: PriceMap | undefined,
  nowMs: number,
  pricesLoading: boolean | undefined,
  devnet = false,
  // (3) A watched address's own row: its balance is fetched directly
  // (see the watch section in AssetRows) because refreshBalances is
  // vault-shadowed — balances[chain] is the HD wallet's while a vault
  // exists. The watch row keeps the same price + 24 h change as the
  // HD row, is labelled Watch-only, and links to its watched detail
  // (see ListRow / TableRow) — the detail is watch-only, so it can
  // never offer Send.
  watch?: { address: string; balance: BalanceState },
  // G10: see fiatDetail.
  pricesSettled?: boolean,
): AssetRowModel {
  const { balances } = wallet;
  const config = chainConfig(chain);
  // Lane G: no wallet for this chain — a balance that can never be
  // fetched renders as zero, never as "Balance unavailable" + Retry.
  // (5a) A chain missing from the balances map entirely renders as
  // loading, never throws: one missing entry must not take the whole
  // list down through the app error boundary.
  const rawBalance: BalanceState =
    watch !== undefined
      ? watch.balance
      : (balances[chain] ?? { status: 'loading' });
  const balance: BalanceState =
    watch !== undefined
      ? rawBalance
      : noWalletForChain(wallet, chain)
        ? noWalletBalance(rawBalance)
        : rawBalance;
  const entry: PriceEntry | undefined = prices?.[chain];
  const unit = unitPriceForChain(entry, nowMs);
  // While the first fetch is still in flight, idle entries read as
  // 'unavailable' — show nothing rather than a premature failure.
  // A refetch keeps the last settled entries, so those still show.
  // G10: the same rule for an expired cached quote on a cold start —
  // until the feed first settles it is loading ('missing', which the
  // value cell reads as "Loading…"), not a settled "Unavailable".
  // After a settle, an expired quote keeps its label even while a
  // later refetch is in flight.
  const displayUnit: UnitPrice =
    (pricesLoading === true && unit.kind === 'unavailable') ||
    (pricesSettled === false && unit.kind === 'expired')
      ? { kind: 'missing' }
      : unit;
  // F5 (polish, D1): a watch row links to its asset detail with
  // ?wallet=watch:<address> — the detail shows the watched balance
  // there (and disables Send/Swap), so the row that shows 4,774 ETH
  // no longer leads to a screen showing 0 ETH. The old /wallets
  // target (and the never-a-link rule) predates the detail's wallet
  // selector; the section header still links to /wallets.
  const link = watch !== undefined
    ? `/assets/${chain}?wallet=watch:${watchIdentity(watch.address)}`
    : `/assets/${chain}`;
  // P0-A: the 24 h movement for this row, computed once — the ready
  // detail line and the price cells share it.
  const change24h = change24hForEntry(entry, nowMs);
  // (3) The watch label carries the watched address, so a row never
  // reads as the HD wallet's. The subtitle is the row's own line for
  // tokens and for watch rows (see ListRow's subline rule).
  const subtitle =
    watch !== undefined
      ? `Watch-only · ${shortenAddress(watch.address)}`
      : config.symbol;
  const searchText =
    watch !== undefined
      ? `${config.displayName} ${config.symbol} ${chain} watch-only`
      : `${config.displayName} ${config.symbol} ${chain}`;
  const searchIds = watch !== undefined ? [watch.address] : [];

  if (balance.status === 'loading') {
    return {
      kind: 'loading',
      key: watch !== undefined ? `watch:${chain}` : chain,
      title: config.displayName,
      subtitle,
      // Lane 4 (UX-major, data): a row still loading is searchable
      // too — the chain id is in the search text from the start.
      searchText,
      searchIds,
      link,
      isToken: false,
      chain,
      logoChain: chain,
      logoSymbol: config.symbol,
      ...(watch !== undefined ? { watchOnly: true as const } : {}),
      ...(watch !== undefined ? { watchAddress: watch.address } : {}),
    };
  }

  if (balance.status === 'unavailable' || balance.status === 'error') {
    return {
      kind: 'unavailable',
      key: watch !== undefined ? `watch:${chain}` : chain,
      title: config.displayName,
      subtitle,
      // Lane 4 (UX-major, data): search matches the chain id too —
      // typing "btc" finds Bitcoin even though the id is not shown.
      searchText,
      searchIds,
      symbol: config.symbol,
      statusText:
        balance.status === 'unavailable'
          ? 'Unavailable'
          : 'Unavailable',
      price: priceCell(displayUnit),
      ...(change24h === undefined ? {} : { change24h }),
      link,
      isToken: false,
      chain,
      logoChain: chain,
      logoSymbol: config.symbol,
      ticker: config.symbol,
      ...(watch !== undefined ? { watchOnly: true as const } : {}),
      ...(watch !== undefined ? { watchAddress: watch.address } : {}),
    };
  }

  const value =
    balance.value === undefined
      ? '0'
      : formatListAmountWithSymbol(
          balance.value,
          CHAIN_DECIMALS[chain],
          config.symbol,
        );
  let fiatText: string | undefined;
  let valueMinorUnits: number | undefined;
  let detail = mainnetLabel(config.displayName);

  if (entry !== undefined) {
    const fiat = fiatValueForBalance(chain, balance, entry, nowMs);
    // S1: the sort key — a priced holding only. Devnet balances are
    // valueless by construction, so they never carry one.
    if (!devnet && fiat.kind === 'fiat') valueMinorUnits = fiat.minorUnits;
    ({ fiatText, detail } = fiatDetail(
      detail,
      fiat,
      displayUnit,
      devnet,
      balance.status === 'zero',
      pricesSettled,
    ));
    // P0-A + P3-B: the 24 h movement rides on the detail line's own
    // coloured span (AssetRow's change24h prop) — no extra row
    // height, and the colour comes from the direction, not the
    // string. It is NOT appended to `detail` any more: a coloured
    // span cannot live inside a plain string.
  } else if (balance.status === 'zero') {
    // Token-sort programme: a genuine zero balance is worth $0.00
    // whatever the feed says — 0 x any price is $0.00, even with no
    // price entry at all. Without this the value cell showed a dash
    // for a nil holding, because the entry-missing path never ran
    // fiatDetail.
    fiatText = '$0.00';
  }

  return {
    kind: 'ready',
    key: watch !== undefined ? `watch:${chain}` : chain,
    title: config.displayName,
    subtitle,
    searchText,
    searchIds,
    symbol: config.symbol,
    balanceStatus: balance.status,
    // P0-A (double-zero): the amount is always the figure — "0 BTC"
    // for a zero balance, never the words "Zero balance". The words
    // survive only as the subline (ListRow), as in the table variant.
    amount: value,
    // F5 (polish, L2): the Assets table shows the capped amount
    // (≤6 decimals) — the full-precision figure truncated mid-number
    // with "…" at every width before this.
    listAmount:
      balance.value === undefined
        ? '0'
        : formatNativeWithSymbolCapped(
            balance.value,
            CHAIN_DECIMALS[chain],
            config.symbol,
          ),
    valueText: fiatText,
    ...(valueMinorUnits === undefined ? {} : { valueMinorUnits }),
    detail,
    price: priceCell(displayUnit),
    ...(change24h === undefined ? {} : { change24h }),
    link,
    isToken: false,
    chain,
    logoChain: chain,
    logoSymbol: config.symbol,
    ticker: config.symbol,
    // §5.8 (U2a): the amount in base units, for a group sum.
    amountBaseUnits: balance.value ?? '0',
    amountDecimals: CHAIN_DECIMALS[chain],
    ...(watch !== undefined ? { watchOnly: true as const } : {}),
    ...(watch !== undefined ? { watchAddress: watch.address } : {}),
  };
}

function getTokenRowModel(
  token: TokenRecord,
  wallet: ReturnType<typeof useWallet>,
  tokenPrices: TokenPriceMap | undefined,
  nowMs: number,
  tokenPricesLoading: boolean | undefined,
  devnet = false,
  // Watch-only display programme: a watched address's own token row
  // — the ~$354k of watched WETH/USDC/USDT that was invisible in
  // State A (audit F3). Same shape as the native watch row: labelled
  // Watch-only, linked to its watched token detail, same price + 24 h
  // change as the HD row.
  // The subtitle keeps the contract (the copycat check); the badge
  // carries the watch label (see ListRow's subline rule).
  watch?: { address: string; balance: BalanceState },
  // G10: see fiatDetail.
  tokenPricesSettled?: boolean,
): AssetRowModel {
  const key = tokenKeyOf(token);
  const chainName = chainConfig(token.chain).displayName;
  // F5 (polish, D1): a watch token row links to its token detail
  // with ?wallet=watch:<address> — see the native model above.
  const link = watch !== undefined
    ? `/assets/${token.chain}/${tokenSlug(token)}?wallet=watch:${watchIdentity(watch.address)}`
    : `/assets/${token.chain}/${tokenSlug(token)}`;
  // §5.2 (U2a): the row reads token → chain beside it → contract
  // below it. The symbol and chain live on the title line now
  // (ticker + chain chip), so the subtitle is the short contract
  // alone — the copycat check, with a Copy button beside it for the
  // full address.
  const subtitle = shortContract(token.contract);
  // Before the first token refresh lands, the entry is missing: show
  // the loading skeleton, not a premature failure (same rule as
  // natives — see getNativeRowModel). Lane G: no wallet for this
  // chain — a balance that can never be fetched renders as zero.
  const rawBalance: BalanceState =
    watch !== undefined
      ? watch.balance
      : (wallet.tokenBalances?.[key] ?? { status: 'loading' });
  const balance: BalanceState =
    watch !== undefined
      ? rawBalance
      : noWalletForChain(wallet, token.chain)
        ? noWalletBalance(rawBalance)
        : rawBalance;
  const entry: PriceEntry | undefined = tokenPrices?.[key];
  const unit = unitPriceForChain(entry, nowMs);
  // G10: same cold-start rule as the native model — an expired
  // cached token quote reads as loading until the token feed first
  // settles, then keeps its "Unavailable" label.
  const displayUnit: UnitPrice =
    (tokenPricesLoading === true && unit.kind === 'unavailable') ||
    (tokenPricesSettled === false && unit.kind === 'expired')
      ? { kind: 'missing' }
      : unit;
  // P0-A: the 24 h movement for this row, computed once (see the
  // native model above).
  const change24h = change24hForEntry(entry, nowMs);

  if (balance.status === 'loading') {
    return {
      kind: 'loading',
      key: watch !== undefined ? `watch:${key}` : key,
      // Lane 4: the row title is the full token name ("USD Coin"),
      // not just the symbol — the owner reported the complete token
      // name was not displayed on the mobile homepage.
      title: token.name,
      subtitle,
      // Lane 4 (UX-major, data): a token still loading is searchable
      // by its whole contract address too, not only once loaded.
      searchText: `${token.name} ${token.symbol} ${chainName} ${token.chain}`,
      searchIds: [token.contract],
      link,
      isToken: true,
      chain: token.chain,
      logoChain: null,
      logoSymbol: token.symbol,
      logoIconUrl: token.iconUrl ?? null,
      logoAllowSymbol: isVerifiedToken(token),
      ...(watch !== undefined ? { watchOnly: true as const } : {}),
      ...(watch !== undefined ? { watchAddress: watch.address } : {}),
    };
  }

  if (balance.status === 'unavailable' || balance.status === 'error') {
    return {
      kind: 'unavailable',
      key: watch !== undefined ? `watch:${key}` : key,
      title: token.name,
      subtitle,
      // Lane 4 (UX-major, data): search matches the whole contract
      // address, not just the shortened form in the subtitle — a
      // pasted contract finds its token.
      searchText: `${token.name} ${token.symbol} ${chainName} ${token.chain}`,
      searchIds: [token.contract],
      symbol: token.symbol,
      statusText:
        balance.status === 'unavailable'
          ? 'Unavailable'
          : 'Unavailable',
      price: priceCell(displayUnit),
      ...(change24h === undefined ? {} : { change24h }),
      link,
      isToken: true,
      chain: token.chain,
      logoChain: null,
      logoSymbol: token.symbol,
      logoIconUrl: token.iconUrl ?? null,
      logoAllowSymbol: isVerifiedToken(token),
      ticker: token.symbol,
      chainChip: chainName,
      contractCopyValue: token.contract,
      ...(watch !== undefined ? { watchOnly: true as const } : {}),
      ...(watch !== undefined ? { watchAddress: watch.address } : {}),
    };
  }

  const value =
    balance.value === undefined
      ? '0'
      : formatListAmountWithSymbol(balance.value, token.decimals, token.symbol);
  let fiatText: string | undefined;
  let valueMinorUnits: number | undefined;
  // §5.3 (U2a): the detail names the token's kind (default / added),
  // never its verification — the mark lives only in the Add Token flow.
  let detail = `${chainName} · ${isDefaultToken(token) ? 'Default token' : 'Added token'}`;

  if (entry !== undefined) {
    const fiat = fiatValueForTokenBalance(balance, token.decimals, entry, nowMs);
    // S1: the sort key — a priced holding only (see the native model).
    if (!devnet && fiat.kind === 'fiat') valueMinorUnits = fiat.minorUnits;
    ({ fiatText, detail } = fiatDetail(
      detail,
      fiat,
      displayUnit,
      devnet,
      balance.status === 'zero',
      tokenPricesSettled,
    ));
    // P0-A + P3-B: the 24 h movement rides on the detail line's own
    // coloured span (AssetRow's change24h prop) — see the native
    // model above. Not appended to `detail`.
  } else if (balance.status === 'zero') {
    // Token-sort programme: a genuine zero balance is worth $0.00
    // whatever the feed says — 0 x any price is $0.00, even with no
    // price entry at all (see the native model above).
    fiatText = '$0.00';
  }

  return {
    kind: 'ready',
    key: watch !== undefined ? `watch:${key}` : key,
    title: token.name,
    subtitle,
    searchText: `${token.name} ${token.symbol} ${chainName} ${token.chain}`,
    searchIds: [token.contract],
    symbol: token.symbol,
    balanceStatus: balance.status,
    // P0-A (double-zero): the amount is always the figure — "0 USDC"
    // for a zero balance, never the words "Zero balance" (see the
    // native model above).
    amount: value,
    // F5 (polish, L2): the Assets table shows the capped amount
    // (≤6 decimals) — see the native model above.
    listAmount:
      balance.value === undefined
        ? '0'
        : formatNativeWithSymbolCapped(
            balance.value,
            token.decimals,
            token.symbol,
          ),
    valueText: fiatText,
    ...(valueMinorUnits === undefined ? {} : { valueMinorUnits }),
    detail,
    price: priceCell(displayUnit),
    ...(change24h === undefined ? {} : { change24h }),
    link,
    isToken: true,
    chain: token.chain,
    logoChain: null,
    logoSymbol: token.symbol,
    logoIconUrl: token.iconUrl ?? null,
    logoAllowSymbol: isVerifiedToken(token),
    ticker: token.symbol,
    // Diet: the chip is dropped when the detail already names the
    // chain (no price entry: 'Ethereum · Default token'); with a
    // priced detail the chip is the row's only chain name, so it stays.
    ...(entry === undefined ? {} : { chainChip: chainName }),
    contractCopyValue: token.contract,
    // §5.8 (U2a): the amount in base units, for a group sum.
    amountBaseUnits: balance.value ?? '0',
    amountDecimals: token.decimals,
    ...(watch !== undefined ? { watchOnly: true as const } : {}),
    ...(watch !== undefined ? { watchAddress: watch.address } : {}),
  };
}

/**
 * §5.2 (U2a): the row title line, shared by the list and table
 * variants and by the ready and failed states — token, then ticker,
 * then chain. The watch label rides here too: a token watch row's
 * subtitle is the contract line, so the badge is its only watch
 * marker (F5, L5 — a native watch row's subtitle IS "Watch-only ·
 * 0x…", so it needs no badge as well).
 */
function RowTitle({ model }: { model: AssetRowModel }) {
  if (model.kind === 'loading') {
    return (
      <span className="block text-base font-bold text-foreground">
        {model.title}
      </span>
    );
  }
  return (
    <span title={model.title} className="block text-base font-bold text-foreground">
      {model.title}
      {model.ticker !== undefined ? (
        <span className="ml-2 text-sm font-normal text-muted-foreground">{model.ticker}</span>
      ) : null}
      {/* Lane E (redo2): a space before the chip — the title, ticker
          and chip are adjacent inline boxes with no whitespace between
          them, so there was no soft wrap opportunity: in the narrow
          table grid at 390px the chip stayed on the title line and
          overprinted the value column (39px on the ETH "7 chains"
          row — 22 chains when all chains are shown). The space lets the chip drop to its own line when the
          title line is too short; the chip itself stays nowrap. */}
      {' '}
      {model.chainChip !== undefined ? (
        <span className="ml-2 whitespace-nowrap rounded-flat-sm border border-ink px-1.5 py-0.5 text-xs font-semibold text-ink">{model.chainChip}</span>
      ) : null}
      {model.watchOnly === true && model.isToken ? (
        <Badge size="sm" className="ml-2 whitespace-nowrap">Watch-only</Badge>
      ) : null}
    </span>
  );
}

/**
 * §5.2 (U2a): the line under the title — the contract for a token
 * row, with its Copy button for the full address; the symbol or the
 * watch label for a native row, plain. A grouped row's line is the
 * primary contract plus "· +N more" (and a failed-members note when
 * the group's value is partial).
 */
function RowSubtitle({ model }: { model: AssetRowModel }) {
  if (model.kind === 'loading') return null;
  if (model.contractCopyValue === undefined) {
    // Owner report 2026-12-12 (broken sections on mobile): a native
    // row's subtitle is its own ticker, already shown beside the
    // title — on the narrow table it added a third line to every
    // funded row ("Ethereum ETH / 20 chains / ETH") and read as a
    // broken layout. Hide the duplicate below the table breakpoint;
    // the wide table keeps it, and watch/contract subtitles (which
    // carry real information) always show.
    const duplicateTicker =
      model.ticker !== undefined && model.subtitle === model.ticker;
    return (
      <span
        className={
          duplicateTicker
            ? 'hidden text-xs text-muted-foreground @md:block'
            : 'block text-xs text-muted-foreground'
        }
      >
        {model.subtitle}
      </span>
    );
  }
  return (
    <span className="flex min-w-0 items-center gap-1 text-xs text-muted-foreground">
      <span dir="auto" title={model.contractCopyValue} onCopy={copyFullValue(model.contractCopyValue)} className="min-w-0 truncate">
        {model.subtitle}
      </span>
      <InlineCopyButton value={model.contractCopyValue} label="Copy contract address" />
    </span>
  );
}

function ListRow({
  model,
  hideBalance,
  onAmountClick,
  amountSortActive,
}: {
  model: AssetRowModel;
  hideBalance?: boolean;
  /** Token-sort programme: click-to-sort — the amount cell toggles
      amount-descending order (see AssetRows). */
  onAmountClick?: (event: ReactMouseEvent<HTMLButtonElement>) => void;
  amountSortActive?: boolean;
}) {
  if (model.kind === 'loading') {
    return (
      <RowLoadingStatus
        title={model.title}
        link={model.link}
      />
    );
  }

  if (model.kind === 'unavailable') {
    // Lane 2 (dashboard row count): a failed row is still a row — it
    // links to its asset detail like a settled row (the detail page
    // shows the same honest failure, never a fabricated balance), so
    // the linked-row count stays the full list even when a balance
    // fetch 429s. A failed watch row links to its watched detail
    // (F5, D1) — the detail disables Send/Swap there, so the old
    // never-a-link rule no longer applies.
    const inner = (
      <div className="flex items-center gap-3 px-4 py-3">
        <RowLogo model={model} />
        <span className="min-w-0 flex-1">
          <RowTitle model={model} />
          {' '}
          <RowSubtitle model={model} />
          {' '}
          {/* Lane 1A: the failed state reads as a state, not a subtitle
              — ink + medium, so "Could not load balance" is not
              mistaken for a second subtitle line. */}
          <span className="block text-sm font-medium text-ink">{model.statusText}</span>
        </span>
        {model.price.kind === 'fresh' ? (
          <span className="text-right">
            <span className="block text-base font-bold tabular-nums text-foreground">
              {model.price.text}
            </span>
            {/* P0-A: no "per <symbol>" label here — the price stands
                alone, with the 24 h movement under it when the feed
                sent one (same shape as the table price cell). */}
            {model.change24h !== undefined ? (
              <span className={`block text-xs tabular-nums ${change24hClass(model.change24h) ?? 'text-muted-foreground'}`}>
                {changeGlyph(model.change24h)}
                {model.change24h.text}
                
              </span>
            ) : null}
          </span>
        ) : model.price.kind === 'state' ? (
          <span className="shrink-0 text-xs text-muted-foreground">{model.price.text}</span>
        ) : null}
      </div>
    );
    return (
      <li>
        <Link
          to={model.link}
          className="block"
          onMouseEnter={() => preloadRoute(model.link)}
          onFocus={() => preloadRoute(model.link)}
        >
          {inner}
        </Link>
      </li>
    );
  }

  // (3) F5 (polish, D1): a watch row links to its watched detail —
  // the detail disables Send/Swap there, so the old never-a-link
  // rule no longer applies. The row renders the same AssetRow, with
  // its watch label as the subline.
  // H1 (S1 H3): while hidden the row's own numbers are masked —
  // the amount (which times the public unit price is the total)
  // and the fiat value alike. The unit price and 24 h change stay:
  // public market data, not the user's money.
  const inner = (
    <AssetRow
      avatar={<RowLogo model={model} />}
      symbol={model.title}
      ticker={model.ticker}
      chainChip={model.chainChip}
      amount={hideBalance === true ? '••••••' : model.amount}
      onAmountClick={onAmountClick}
      amountSortActive={amountSortActive}
      // Deep Audit 2 (A-F7): an undecidable value used to render
      // nothing at all — the grouped ETH/BNB rows showed a blank
      // cell while single-chain rows showed $0.00. An unknown value
      // is never blank (same as the table variant). Token-sort
      // programme: it reads "No price" once the feed has settled
      // without a price, and "Loading…" while the feed is still in
      // flight (see unpricedValueLabel) — never a bare dash, and
      // never a fabricated $0.00 for tokens the feed could not
      // price. A genuine zero reads $0.00 (see the row models
      // above), so "No price" only ever means a funded holding
      // without a price.
      {...(model.valueText === undefined
        ? { value: unpricedValueLabel(model) }
        : { value: hideBalance === true ? '••••••' : model.valueText })}
      {...(model.valueText === undefined && model.detail === unpricedValueLabel(model)
        ? {}
        : { detail: model.detail })}
      {...(model.change24h === undefined ? {} : { change24h: model.change24h })}
      contractCopyValue={model.contractCopyValue}
      // Lane X (Lane D #49): no "Zero balance" subline — the
      // amount ("0 BTC") + $0.00 already say it. A token row
      // keeps its contract subtitle here (the copycat check), so
      // its zero state reads from the "0 USDC" amount + $0.00.
      // A watch row keeps its watch label here for the same reason:
      // the label must survive on the row itself, not only in the
      // section header above it. A grouped row keeps its contract
      // line here too — and a native-only group its failed-members
      // note, when the group's value is partial.
      subline={
        model.isToken || model.watchOnly === true ? model.subtitle : undefined
      }
    />
  );
  return (
    <li>
      <Link
        to={model.link}
        className="block"
        onMouseEnter={() => preloadRoute(model.link)}
        onFocus={() => preloadRoute(model.link)}
      >
        {inner}
      </Link>
    </li>
  );
}

// Wide-table row grid (MetaMask's list→table switch): two columns on a
// narrow container — asset | value, then balance | price underneath —
// and four aligned columns (Asset | Balance | Price | Value) once the
// container is wide. The switch keys off the container, not the
// viewport, so the same screen gets the table when its column is wide
// (e.g. a collapsed sidebar) and the list when it is narrow.
const TABLE_GRID =
  'grid grid-cols-[minmax(0,1fr)_auto] gap-x-4 px-4 py-3 @md:grid-cols-[minmax(0,2fr)_minmax(0,1.1fr)_minmax(0,1fr)_minmax(0,1fr)] @md:items-center';

// Lane X (Lane D #49): the Value column is $0.00 on every row while
// no row has a real value — the grid drops to three columns then.
const TABLE_GRID_NO_VALUE =
  'grid grid-cols-[minmax(0,1fr)_auto] gap-x-4 px-4 py-3 @md:grid-cols-[minmax(0,2fr)_minmax(0,1.1fr)_minmax(0,1fr)] @md:items-center';

function TablePriceCell({ price, change }: { price: PriceCell; change?: RowChange24h }) {
  // No alignment here: the parent cell aligns the price (right in the
  // wide table, right in the narrow right-hand column, left under the
  // name on a failed row). P0-A: no "per <symbol>" label — the column
  // header says Price (Lane D #49). The 24 h movement sits on the
  // existing subline instead, so the cell stays two lines tall.
  if (price.kind === 'fresh') {
    return (
      <span>
        <span className="block text-base font-bold tabular-nums text-foreground">{price.text}</span>
        {change !== undefined ? (
          <span className={`block text-xs tabular-nums ${change24hClass(change) ?? 'text-muted-foreground'}`}>
            {changeGlyph(change)}
            {change.text}
            
          </span>
        ) : null}
      </span>
    );
  }
  if (price.kind === 'state') {
    return <span className="text-xs text-muted-foreground">{price.text}</span>;
  }
  return <span className="text-xs text-muted-foreground">—</span>;
}

function TableRow({
  model,
  hideValue,
  hideBalance,
  onAmountClick,
  amountSortActive,
}: {
  model: AssetRowModel;
  hideValue?: boolean;
  hideBalance?: boolean;
  /** Token-sort programme: click-to-sort (see ListRow). */
  onAmountClick?: (event: ReactMouseEvent<HTMLButtonElement>) => void;
  amountSortActive?: boolean;
}) {
  if (model.kind === 'loading') {
    return (
      <RowLoadingStatus
        title={model.title}
        link={model.link}
        variant="table"
      />
    );
  }

  if (model.kind === 'unavailable') {
    // Lane 2 (dashboard row count): a failed row is still a row — it
    // links to its asset detail like a settled row (see ListRow).
    const inner = (
      <div className={hideValue === true ? TABLE_GRID_NO_VALUE : TABLE_GRID}>
        <span className="col-start-1 row-start-1 flex min-w-0 items-center gap-3 @md:col-start-auto @md:row-start-auto">
          <RowLogo model={model} />
          <span className="min-w-0">
            {/* Lane 4: the name wraps instead of truncating — the
                narrow table used to ellipsise chain names ("Ethere…")
                and hide the rest of the name. */}
            <RowTitle model={model} />
            {/* Merge: the subtitle (the short contract) stays
                visible on a failed table row too — the ListRow already
                shows it, and without it the contract appears nowhere
                on the row once the title is the full token name. */}
            <RowSubtitle model={model} />
            {/* Lane 1A: the failed state reads as a state, not a
                subtitle — ink + medium (see the list variant). */}
            <span className="block text-xs font-medium text-ink">
              {model.statusText}
            </span>
          </span>
        </span>
        <span className="hidden text-sm text-muted-foreground @md:col-start-auto @md:row-start-auto @md:block">
          —
        </span>
        {/* F5 (polish, L10 minor): the price sits bottom-right on a
            failed row, under the (empty) value slot — it used to sit
            bottom-left in the balance's slot, reading oddly next to
            the "Could not load balance" subline. Same position as a
            settled row's price. */}
        <span className="col-start-2 row-start-2 text-right @md:col-start-auto @md:row-start-auto">
          <TablePriceCell price={model.price} change={model.change24h} />
        </span>
      </div>
    );
    return (
      <li>
        <Link
          to={model.link}
          className="block"
          onMouseEnter={() => preloadRoute(model.link)}
          onFocus={() => preloadRoute(model.link)}
        >
          {inner}
        </Link>
      </li>
    );
  }

  // Lane 2 (redesign): the Value column is just the value. A zero
  // balance shows $0.00 (0 x any price is $0.00 — Lane G) and a funded
  // row its fiat value; an unknown balance reads "No price", never a
  // bare dash and never a fabricated $0.00 — the holding is real and
  // funded, only its price is missing (see ListRow). The per-unit
  // price lives in the Price column and the freshness + source line
  // lives once above the list (priceProvenanceLine) — the old shape
  // repeated "per BTC · Updated just now · CoinGecko" under the value
  // as well, so the same "per BTC" appeared in two columns on every row.
  // H1 (S1 H3): while hidden the Balance and Value cells are masked
  // (the amount times the public price is the total); the Price
  // column stays — public market data.
  const valueText =
    model.valueText === undefined
      ? undefined
      : hideBalance === true
        ? '••••••'
        : model.valueText;
  // Combine note: the Balance cell shows the table's capped amount
  // (F5 listAmount) so the table and the list never disagree; H1's
  // masking applies to it exactly as to the list amount.
  const balanceText =
    hideBalance === true
      ? '••••••'
      : model.balanceStatus === 'zero'
        ? `0 ${model.symbol}`
        : model.listAmount;

  // (3) F5 (polish, D1): a watch row links to its watched detail —
  // see ListRow. The detail disables Send/Swap there, so the old
  // never-a-link rule no longer applies.
  const inner = (
    <div className={hideValue === true ? TABLE_GRID_NO_VALUE : TABLE_GRID}>
      <span className="col-start-1 row-start-1 flex min-w-0 items-center gap-3 @md:col-start-auto @md:row-start-auto">
        <RowLogo model={model} />
        <span className="min-w-0">
          {/* Lane 4: the name wraps instead of truncating — the
              narrow table used to ellipsise chain names ("Ethere…")
              and hide the rest of the name. */}
          <RowTitle model={model} />
          <RowSubtitle model={model} />
        </span>
      </span>
      <span className="col-start-1 row-start-2 truncate tabular-nums text-sm text-muted-foreground @md:col-start-auto @md:row-start-auto @md:text-right @md:text-base @md:font-semibold @md:text-foreground">
        {/* F5 (polish, L2): the table shows the capped amount (≤6
            decimals) — the full-precision figure used to truncate
            mid-number with "…" here at every width. H1 (S1 H3):
            while hidden the Balance cell is masked (balanceText).
            Token-sort programme: the Balance cell is the sort toggle
            — a button when the list offers it, the plain figure
            otherwise. The button keeps the cell's own alignment and
            truncation; the arrow shows while amount-sorted. */}
        {onAmountClick !== undefined ? (
          <button
            type="button"
            onClick={onAmountClick}
            aria-pressed={amountSortActive === true}
            aria-label={
              amountSortActive === true
                ? balanceText + ' — sorted by amount, highest first. Activate to restore the default order'
                : balanceText + ' — sort by amount, highest first'
            }
            title={
              amountSortActive === true
                ? 'Sorted by amount, highest first — click to restore the default order'
                : 'Sort by amount, highest first'
            }
            className="inline-flex min-h-11 max-w-full items-center truncate rounded-flat-sm underline-offset-4 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ink"
          >
            {balanceText}
            {amountSortActive === true ? ' ↓' : ''}
          </button>
        ) : (
          balanceText
        )}
      </span>
      <span className="col-start-2 row-start-2 text-right @md:col-start-auto @md:row-start-auto">
        <TablePriceCell price={model.price} change={model.change24h} />
      </span>
      {hideValue === true ? null : (
        <span className="col-start-2 row-start-1 min-w-0 text-right @md:col-start-auto @md:row-start-auto">
          {valueText === undefined ? (
            // Token-sort programme: "Loading…" while the feed is
            // still in flight, "No price" once it has settled
            // without a price (see unpricedValueLabel).
            <span className="text-base font-semibold text-muted-foreground">{unpricedValueLabel(model)}</span>
          ) : (
            <span className="text-base font-bold tabular-nums text-foreground">
              {valueText}
            </span>
          )}
        </span>
      )}
    </div>
  );
  return (
    <li>
      <Link
        to={model.link}
        className="block"
        onMouseEnter={() => preloadRoute(model.link)}
        onFocus={() => preloadRoute(model.link)}
      >
        {inner}
      </Link>
    </li>
  );
}

/**
 * Lane 2: the price provenance, stated once per list instead of once
 * per row. The freshness label comes from the freshest quote across
 * the native + token feeds; the sources are the distinct sources of
 * the fresh quotes ("Updated just now · CoinGecko, CoinLore"). Rows
 * with a stale feed still carry their own state label. No fresh quote
 * anywhere → no line (the rows say so instead).
 */
function priceProvenanceLine(
  prices: PriceMap | undefined,
  tokenPrices: TokenPriceMap | undefined,
  nowMs: number,
): { label: string; sources: string } | null {
  const fresh = [
    ...Object.values(prices ?? {}),
    ...Object.values(tokenPrices ?? {}),
  ].filter(
    (entry): entry is Extract<PriceEntry, { status: 'fresh' }> =>
      entry?.status === 'fresh',
  );
  if (fresh.length === 0) return null;
  const newest = fresh.reduce((a, b) =>
    b.quote.fetchedAtMs > a.quote.fetchedAtMs ? b : a,
  );
  const sources = [...new Set(fresh.map((entry) => entry.quote.source))];
  return { label: quoteFreshnessLabel(newest.quote, nowMs), sources: sources.join(', ') };
}

/**
 * S1: value order — the list reads largest holding first (RESEARCH.md
 * S1 pattern 1). Priced funded rows sort by fiat value descending;
 * funded rows the feed could not price keep list order next; zero
 * rows follow; rows still loading settle next-to-last, so the first
 * paint does not shuffle as fetches land. Failed rows sort LAST
 * (Lane 1A): a failed row outranking a zero row reads as a bug — the
 * Litecoin "Could not load balance" row sat above Bitcoin on a $0.00
 * wallet. Stable: the original index breaks every tie.
 */
function sortByValueDesc(models: AssetRowModel[]): AssetRowModel[] {
  const tier = (model: AssetRowModel): number => {
    if (model.kind === 'ready') {
      if (model.valueMinorUnits !== undefined) return 0;
      if (model.balanceStatus === 'available') return 1;
      return 2;
    }
    if (model.kind === 'unavailable') return 4;
    return 3;
  };
  const valueOf = (model: AssetRowModel): number =>
    model.kind === 'ready' ? (model.valueMinorUnits ?? 0) : 0;
  return models
    .map((model, index) => ({ model, index }))
    .sort((a, b) => {
      const tierDiff = tier(a.model) - tier(b.model);
      if (tierDiff !== 0) return tierDiff;
      if (tier(a.model) === 0) {
        const valueDiff = valueOf(b.model) - valueOf(a.model);
        if (valueDiff !== 0) return valueDiff;
      }
      return a.index - b.index;
    })
    .map((entry) => entry.model);
}

/**
 * Token-sort programme: the amount-sort key for one row — its holding
 * in base units, exact. A single row carries its own base units; a
 * group sums its ready members (the same exact sum formatSummedAmount
 * formats). A row with no amount (loading, failed) has no parts, so
 * it sorts after the rows that do.
 */
export function amountPartsOfModel(model: AssetRowModel): SummedAmountPart[] {
  if (model.kind !== 'ready') return [];
  if (model.group !== undefined) {
    const parts: SummedAmountPart[] = [];
    for (const member of model.group.members) {
      if (member.kind !== 'ready') continue;
      if (member.amountBaseUnits === undefined) continue;
      parts.push({
        baseUnits: member.amountBaseUnits,
        decimals: member.amountDecimals ?? 0,
      });
    }
    return parts;
  }
  if (model.amountBaseUnits === undefined) return [];
  return [
    {
      baseUnits: model.amountBaseUnits,
      decimals: model.amountDecimals ?? 0,
    },
  ];
}

/**
 * Token-sort programme: amount-descending order — the chain with the
 * highest amount first. The comparison is on the exact numeric
 * amount (compareSummedAmounts: BigInt, decimals-normalised), never
 * on the formatted string, and it runs on the true values even while
 * hide-balance masks the display. Zero-amount rows sort last among
 * the ready rows; rows with no amount yet (loading, failed) settle
 * after them — loading before failed, as in the value sort — so a
 * sort never lifts a failed row above a real holding. Stable: the
 * original index breaks every tie, so equal amounts never shuffle.
 */
export function sortByAmountDesc(models: AssetRowModel[]): AssetRowModel[] {
  return models
    .map((model, index) => ({ model, index }))
    .sort((a, b) => {
      const aReady = a.model.kind === 'ready';
      const bReady = b.model.kind === 'ready';
      if (aReady !== bReady) return aReady ? -1 : 1;
      if (aReady && bReady) {
        const diff = compareSummedAmounts(
          amountPartsOfModel(b.model),
          amountPartsOfModel(a.model),
        );
        if (diff !== 0) return diff;
        return a.index - b.index;
      }
      const tier = (model: AssetRowModel): number =>
        model.kind === 'loading' ? 0 : 1;
      const tierDiff = tier(a.model) - tier(b.model);
      if (tierDiff !== 0) return tierDiff;
      return a.index - b.index;
    })
    .map((entry) => entry.model);
}

/**
 * Token-sort programme: the value a row shows when it has no fiat
 * figure. While the price feed is still in flight the row is loading
 * — "Loading…", never a premature "No price": a priced token whose
 * feed is merely slow (USDT reads "No price" for seconds on every
 * load otherwise) must not be mislabelled as unpriced. The signal is
 * the model's own price cell: price.kind 'missing' is exactly the
 * first-fetch-in-flight state (the displayUnit rewrite maps an
 * idle/unavailable entry to 'missing' while loading, and the
 * builders' idle entries mean entry-undefined never happens). Once
 * the feed has settled without a price the cell is a settled state
 * and the row reads "No price", never a fabricated $0.00. A group
 * reads loading while any member's price is still missing.
 */
export function unpricedValueLabel(model: AssetRowModel): 'Loading…' | 'No price' {
  if (model.kind !== 'ready') return 'No price';
  if (model.price.kind === 'missing') return 'Loading…';
  if (
    model.group !== undefined &&
    model.group.members.some(
      (member) => member.kind === 'ready' && member.price.kind === 'missing',
    )
  ) {
    return 'Loading…';
  }
  return 'No price';
}

/**
 * §5.8 (U2a): one token name on Home/Assets — group the rows by
 * canonical symbol, so USDT on ten chains is one row, USDC on seven
 * chains is one row, and ETH (native plus the Starknet token) is one
 * row. A symbol with a single row is never grouped — a lone token
 * keeps its plain row and its plain detail link.
 *
 * The group carries the honest aggregates, never a merged fiction:
 * the fiat value is the exact sum of the priced members' minor
 * units, the amount is the exact BigInt sum of the members' amounts
 * (see formatSummedAmount — BSC USDT is 18 decimals, the rest 6),
 * the price is the primary member's price, and the per-chain truth
 * — each chain's balance, contract and failure — lives in the
 * grouped detail view the row links to. A group with a failed member
 * is partial: its subtitle says so ("· 1 balance unavailable"), so
 * a summed value is never presented as complete. A group with any
 * member still loading stays a loading row — the same rule a single
 * row follows — and a group whose every member failed is a failed
 * row, with the same honest state. Watch rows group within their own
 * section only: a watched USDT never folds into the vault's USDT.
 * Natives group by their chain symbol too (ETH on Ethereum groups
 * with ETH on the L2s and with the Starknet ETH token), because they
 * are the same asset on different networks — WETH does not fold into
 * ETH, it is a different asset.
 */
/**
 * Lane C (F-01): the chains one watched wallet occupies — the same
 * partition the dashboard hero uses (watchedWalletChains): each
 * chain holds a single watched address, so an EVM address fans out
 * to its whole family while a Bitcoin address occupies Bitcoin
 * alone. Pure, so the rule is unit-testable. The match is
 * case-insensitive: stored addresses keep their checksum case.
 */
export function watchWalletChains(
  addresses: Partial<Record<ChainId, Array<{ address: string }>>> | undefined,
  address: string,
): ChainId[] {
  const wanted = watchIdentity(address);
  const chains: ChainId[] = [];
  for (const chain of Object.keys(addresses ?? {}) as ChainId[]) {
    const candidate = addresses?.[chain]?.[0]?.address;
    if (candidate !== undefined && watchIdentity(candidate) === wanted) {
      chains.push(chain);
    }
  }
  return chains;
}

/**
 * Deep Audit 2 (A-F1): the chains a watch-only-only wallet is
 * funded on, beyond the enabled list. The hero totals every balance
 * chain, so a funded non-enabled chain must join the rows too —
 * otherwise the hero exceeds the itemised list by exactly that
 * holding. Pure, so the rule is unit-testable: a funded native or
 * token balance on the chain qualifies it; loading, failed, zero
 * and absent balances do not.
 */
export function watchOnlyOnlyFundedChains(
  watchOnlyOnly: boolean,
  balances: Partial<Record<ChainId, BalanceState>> | undefined,
  tokenBalances: Record<string, BalanceState> | undefined,
  tokens: readonly TokenRecord[],
): ChainId[] {
  if (!watchOnlyOnly) return [];
  const funded: ChainId[] = [];
  for (const chain of availableFor('balance')) {
    const native = balances?.[chain];
    if (
      native?.status === 'available' &&
      native.value !== undefined &&
      native.value !== '0'
    ) {
      funded.push(chain);
      continue;
    }
    if (tokenBalances === undefined) continue;
    for (const token of tokens) {
      if (token.chain !== chain) continue;
      const balance = tokenBalances[tokenKeyOf(token)];
      if (
        balance?.status === 'available' &&
        balance.value !== undefined &&
        balance.value !== '0'
      ) {
        funded.push(chain);
        break;
      }
    }
  }
  return funded;
}

export function groupAssetModels(models: readonly AssetRowModel[]): AssetRowModel[] {
  const byKey = new Map<string, AssetRowModel[]>();
  const order: string[] = [];
  for (const model of models) {
    const symbol =
      model.kind === 'loading' ? model.logoSymbol : model.symbol;
    const key = canonicalTokenSymbol(symbol);
    const list = byKey.get(key);
    if (list === undefined) {
      byKey.set(key, [model]);
      order.push(key);
    } else {
      list.push(model);
    }
  }
  const grouped: AssetRowModel[] = [];
  for (const key of order) {
    const members = byKey.get(key) ?? [];
    if (members.length === 1) {
      const only = members[0];
      if (only !== undefined) grouped.push(only);
      continue;
    }
    grouped.push(buildGroup(key, members));
  }
  return grouped;
}

function buildGroup(canonical: string, members: AssetRowModel[]): AssetRowModel {
  // groupAssetModels only calls this with two or more members, but
  // the index type says members[0] may be undefined — name the
  // first member once, so every use below is narrowed.
  const firstMember = members[0];
  if (firstMember === undefined) {
    throw new Error(`buildGroup called with no members for ${canonical}`);
  }
  const failedCount = members.filter((member) => member.kind === 'unavailable').length;
  const anyLoading = members.some((member) => member.kind === 'loading');
  const readyMembers = members.filter(
    (member): member is Extract<AssetRowModel, { kind: 'ready' }> =>
      member.kind === 'ready',
  );
  const tokenMembers = members.filter((member) => member.isToken);
  const watchAddress = members.find(
    (member) => member.watchAddress !== undefined,
  )?.watchAddress;
  const isWatchGroup = members.some((member) => member.watchOnly === true);
  // The display name: the asset's own name, not a chain's. A native
  // member's title is its chain ("Ethereum"); a token on Ethereum
  // carries the canonical name ("Tether USD"). Ethereum first, then
  // the most frequent name — never the name of whichever chain
  // happened to settle first.
  const ethMember = members.find((member) => member.chain === 'eth');
  const title = (() => {
    if (ethMember !== undefined) return ethMember.title;
    const counts = new Map<string, number>();
    for (const member of members) {
      counts.set(member.title, (counts.get(member.title) ?? 0) + 1);
    }
    let best = firstMember.title;
    let bestCount = 0;
    for (const [name, count] of counts) {
      if (count > bestCount) {
        best = name;
        bestCount = count;
      }
    }
    return best;
  })();
  // The chains, in list order, for the chip and the search text.
  const chainNames: string[] = [];
  for (const member of members) {
    const name = chainConfig(member.chain).displayName;
    if (!chainNames.includes(name)) chainNames.push(name);
  }
  // Diet: only the grouped 'N chains' chip carries information; a
  // single-chain group's chip repeats its title/detail.
  const chainChip =
    chainNames.length === 1 ? undefined : `${chainNames.length} chains`;
  const searchText = members
    .map((member) => member.searchText ?? `${member.title} ${member.subtitle}`)
    .join(' ');
  const searchIds = members.flatMap((member) => member.searchIds ?? []);
  const link =
    watchAddress !== undefined
      ? `/assets/token/${encodeURIComponent(canonical.toLowerCase())}?wallet=watch:${encodeURIComponent(watchIdentity(watchAddress))}`
      : `/assets/token/${encodeURIComponent(canonical.toLowerCase())}`;
  // The primary member — whose price the group shows. A ready member
  // on Ethereum first; then the largest priced holding; then the
  // first ready member. A group with no ready member has no primary:
  // the failed shape below falls back to a failed member's price.
  const primary: AssetRowModel | undefined =
    readyMembers.find((member) => member.chain === 'eth') ??
    [...readyMembers].sort(
      (a, b) => (b.valueMinorUnits ?? 0) - (a.valueMinorUnits ?? 0),
    )[0] ??
    readyMembers[0];
  // The display member — whose logo and chain the group shows. The
  // primary when there is one, else the Ethereum member, else the
  // first member: a failed USDT group still shows the USDT logo, not
  // a bare symbol tile.
  const displayMember = primary ?? ethMember ?? firstMember;
  // The price member — the primary's price, else a failed member's
  // price (Ethereum first, then any), else no price at all.
  const priceMember: AssetRowModel | undefined =
    primary ??
    members.find((member) => member.chain === 'eth' && member.kind === 'unavailable') ??
    members.find((member) => member.kind === 'unavailable');
  // The contract member — whose contract the group shows. A token on
  // Ethereum first; then the largest priced token; then the first
  // token member. A native-only group has none. Only ready and
  // failed rows carry a contract — a loading row has none — so the
  // accessor narrows the loading variant off before reading it.
  const contractOf = (member: AssetRowModel | undefined): string | undefined =>
    member !== undefined && member.kind !== 'loading'
      ? member.contractCopyValue
      : undefined;
  const primaryToken: AssetRowModel | undefined =
    tokenMembers.find(
      (member) => member.kind === 'ready' && member.chain === 'eth',
    ) ??
    [...tokenMembers]
      .filter(
        (member): member is Extract<AssetRowModel, { kind: 'ready' }> =>
          member.kind === 'ready',
      )
      .sort((a, b) => (b.valueMinorUnits ?? 0) - (a.valueMinorUnits ?? 0))[0] ??
    tokenMembers[0];
  const primaryContract = contractOf(primaryToken);
  const contractLabel =
    primaryContract === undefined
      ? null
      : tokenMembers.length > 1
        ? `${shortContract(primaryContract)} · +${tokenMembers.length - 1} more`
        : shortContract(primaryContract);
  // Diet: no '· N balances unavailable' suffix — the Partial chip
  // carries failures; the grouped detail names the failed members.
  const subtitle =
    contractLabel !== null
      ? contractLabel
      : displayMember.kind === 'loading'
        ? canonical
        : displayMember.symbol;
  const group: GroupInfo = { canonicalSymbol: canonical, members, failedCount };
  const base = {
    title,
    subtitle,
    searchText,
    searchIds,
    link,
    isToken: tokenMembers.length > 0,
    chain: displayMember.chain,
    logoChain: displayMember.logoChain,
    logoSymbol: displayMember.logoSymbol,
    ...(displayMember.logoIconUrl !== undefined
      ? { logoIconUrl: displayMember.logoIconUrl }
      : {}),
    ...(displayMember.logoAllowSymbol !== undefined
      ? { logoAllowSymbol: displayMember.logoAllowSymbol }
      : {}),
    ...(isWatchGroup ? { watchOnly: true as const } : {}),
    ...(watchAddress !== undefined ? { watchAddress } : {}),
    group,
  };
  if (anyLoading) {
    return {
      kind: 'loading',
      key: `group:${canonical}`,
      ...base,
    };
  }
  if (readyMembers.length === 0) {
    return {
      kind: 'unavailable',
      key: `group:${canonical}`,
      ...base,
      symbol: canonical,
      statusText: 'Unavailable',
      price:
        priceMember !== undefined && priceMember.kind !== 'loading'
          ? priceMember.price
          : { kind: 'missing' },
      ...(priceMember !== undefined &&
      priceMember.kind !== 'loading' &&
      priceMember.change24h !== undefined
        ? { change24h: priceMember.change24h }
        : {}),
      ticker: canonical,
      ...(chainChip !== undefined ? { chainChip } : {}),
      ...(primaryContract !== undefined
        ? { contractCopyValue: primaryContract }
        : {}),
    };
  }
  // Ready: the sums. Fiat is the exact minor-unit sum of the priced
  // members; the amount is the exact BigInt sum at the largest
  // decimals (BSC USDT is 18, the rest 6). A member with no price
  // contributes no fiat — the total is partial then, and the subtitle
  // says so when the gap is a failed balance; an unpriced funded
  // member is the same shape a single row already has (value
  // unknown), so no extra marker is invented for it here.
  const pricedMinorUnits = readyMembers
    .map((member) => member.valueMinorUnits)
    .filter((value): value is number => value !== undefined);
  const valueMinorUnits =
    pricedMinorUnits.length > 0
      ? pricedMinorUnits.reduce((sum, value) => sum + value, 0)
      : undefined;
  const fundedMembers = readyMembers.filter(
    (member) => member.balanceStatus === 'available',
  );
  const amount = formatSummedAmount(
    fundedMembers.map((member) => ({
      baseUnits: member.amountBaseUnits ?? '0',
      decimals: member.amountDecimals ?? 0,
    })),
    canonical,
  );
  return {
    kind: 'ready',
    key: `group:${canonical}`,
    ...base,
    symbol: canonical,
    balanceStatus: fundedMembers.length > 0 ? 'available' : 'zero',
    amount,
    listAmount: amount,
    valueText:
      valueMinorUnits === undefined
        ? // Token-sort programme: an all-zero group is worth $0.00
          // whatever the feed says — 0 x any price is $0.00, even
          // when no member has a price. A funded group with no
          // priced member keeps an undefined value: its row reads
          // "No price", never a fabricated $0.00 for real holdings.
          (fundedMembers.length === 0 ? '$0.00' : undefined)
        : formatFiatUSD(valueMinorUnits),
    ...(valueMinorUnits === undefined ? {} : { valueMinorUnits }),
    detail: primary?.detail ?? 'No price',
    price: primary?.price ?? { kind: 'missing' },
    ...(primary?.change24h !== undefined
      ? { change24h: primary.change24h }
      : {}),
    ticker: canonical,
    ...(chainChip !== undefined ? { chainChip } : {}),
    ...(primaryContract !== undefined
      ? { contractCopyValue: primaryContract }
      : {}),
  };
}

interface AssetRowsProps {
  hideZero: boolean;
  /**
   * Batch 5: hide funded rows worth under $1. Only rows with a known
   * fiat value below the threshold are hidden — loading, failed and
   * unpriced rows always stay, so the filter can never hide a holding
   * whose value is unknown. Undefined means off.
   */
  hideSmall?: boolean;
  onShowAll?: () => void;
  prices?: PriceMap;
  pricesNowMs?: number;
  pricesLoading?: boolean;
  /**
   * G10: whether the native price feed has settled once this
   * session (useLivePrices). False on a cold start still refreshing
   * an expired cache — those rows read as loading, not "Price
   * expired". Undefined keeps the settled reading for callers that
   * do not thread it.
   */
  pricesSettled?: boolean;
  /** Token prices, keyed by tokenKey — from useTokenPrices. */
  tokenPrices?: TokenPriceMap;
  tokenPricesNowMs?: number;
  tokenPricesLoading?: boolean;
  /** G10: the token feed's settled signal — see pricesSettled. */
  tokenPricesSettled?: boolean;
  variant?: 'list' | 'table';
  /**
   * Lane 2: client-side search text from the asset list's filter bar
   * (matches name, symbol or chain, case-insensitive). Undefined on
   * the dashboard, which has no search — the rows are unfiltered.
   */
  query?: string;
  /** Lane 2: clears the search from the no-match empty state. */
  onClearQuery?: () => void;
  /**
   * Watch-only display programme: which wallet's rows to show. The
   * dashboard's hero switcher drives it — 'all' (both wallets),
   * 'vault' (the HD wallet only), or one watched wallet (its rows
   * only). Undefined is 'all': the asset list and every existing
   * caller keep showing everything.
   */
  walletFilter?: 'all' | 'vault' | { kind: 'watch'; address: string };
  /**
   * F4 (I-19): retry for the list-level price banner — the dashboard
   * and the asset list both refresh prices through useLivePrices.
   * Undefined hides the Retry (a caller with no refresh path).
   */
  onRefreshPrices?: () => void;
  /**
   * H1 (S1 H3): hide-balance — masks every fiat value and every
   * balance amount in the rows, plus the Watch-only section total.
   * The dashboard passes its live eye-toggle state; every other
   * caller (the Assets screen has no toggle of its own) falls back
   * to the persisted toggle, so hiding on Home stays hidden one tap
   * away. Unit prices stay: they are public market data, not the
   * user's money. Undefined means "read the persisted toggle".
   */
  hideBalance?: boolean;
  /**
   * S2-03: suppress the list's own locked Unlock button. The
   * dashboard hero already carries the one Unlock action while
   * locked, so the dashboard passes this and the list names the
   * lock only ("Locked. Unlock above to see balances."). Every
   * other caller (the Assets screen) keeps the button: there the
   * list IS the only Unlock on the page.
   */
  hideLockedUnlock?: boolean;
  /**
   * Deep Audit 3 (E-F4): the hero's progressive/updating state
   * outlasts the row models' loading state — the rows settle while
   * the hero total is still updating, so the Watch-only section
   * total needs the hero's signal too, not just row loading, to
   * carry its "Loading…" marker. The dashboard passes its
   * viewedHeroLoading; the asset list has no hero and leaves this
   * undefined (the marker then follows the rows alone, as before).
   */
  heroUpdating?: boolean;
  /**
   * Deep Audit 4 (E-F4 unification, Option A): the watched-side total
   * the dashboard already computed for the hero (settled watchPart, or
   * the progressive part while loading). The Watch-only section total
   * renders this through the same NumberTicker as the hero, so the two
   * figures paint identically. Null is a real value from the
   * dashboard — "hold the section total until the hero's first figure
   * settles, so both tickers mount in the same commit with the same
   * target" — and renders no total; undefined — the Assets screen,
   * which has no hero — keeps the section's own allocation sum.
   */
  watchTotalMinorUnits?: number | null;
}

/**
 * Real-balance asset rows, shared by the dashboard and the asset list.
 * A row appears for every enabled chain whose balance capability is
 * verified (availableFor('balance')), plus one row per enabled token
 * (the 22 defaults, then user-added tokens). Lane 2: one meaning per
 * column — the value is always the holding's fiat value ($0.00 for a
 * zero balance, the computed fiat value for a funded row), and the
 * bare per-unit price ("$61,706.00") sits beside it: under the value
 * in the list variant, in its own Price column in the table variant.
 * A zero row never headlines the per-unit price. The price freshness
 * ("Updated just now") is stated once above the list, with the
 * sources behind a "Price sources" disclosure, not repeated on 44
 * rows; a failed feed still says so once above the list, and a failed
 * row shows a quiet "—", never a silent empty and never a fabricated
 * number.
 * While the first fetch is still in flight, idle entries read as
 * unavailable, so no price state is shown rather than a premature
 * failure. A failed row never shows a per-row Retry (Lane J, MetaMask
 * pattern): the fetch layer already retries silently with backoff and
 * keeps the last good value, so a row button could only fail again —
 * the Dogecoin row proved it. The retry path is the single list-level
 * Refresh on the hosting screen. Lane 2 (dashboard row count): every
 * main-list row IS a link to its asset detail in every state — ready,
 * failed, or still loading — so the linked-row count is the full list
 * (44 on the dashboard: 22 natives + 22 of the 23 default tokens) whatever the
 * network does; a 429 that fails a balance can no longer drop the
 * count to 41–42. Watch-only rows link to their watched detail (F5,
 * D1) — the detail disables Send/Swap there. The row
 * model itself is Ivy Wallet's feature/accounts pattern (icon + name +
 * balance + one status line, no Retry — patterns only, GPL-3.0, no code
 * copied), and a failed row is an Aceternity Empty States shape
 * (real logo, one plain line, one action — the action being the
 * list-level Refresh). While the vault is locked, a failed row shows
 * no retry affordance at all and the list shows one Unlock prompt
 * instead — except on the dashboard, where hideLockedUnlock leaves
 * the prompt out and the hero's Unlock is the one action (S2-03).
 *
 * Token balances refresh when these rows mount (and when the vault
 * addresses change): the wallet context refreshes them on demand, not
 * at boot, so unit tests that derive real vault addresses never fire
 * live RPC calls from the provider.
 *
 * Variants: 'list' (default) is the compact row the dashboard uses.
 * 'table' is the asset list's wide layout (MetaMask's
 * `variant={isWideLayout ? 'table' : 'list'}`): a four-column
 * Asset | Balance | Price | Value table that collapses back to the
 * list shape on a narrow container, via container queries.
 *
 * Watch-only (3): below the main list, one section per watched
 * address set — the funded, failed and loading rows for chains whose
 * watched address differs from the vault's. The balances are fetched
 * directly per chain (refreshBalances is vault-shadowed), each row is
 * labelled Watch-only and links to its watched detail
 * (?wallet=watch:<address>) — the detail is watch-only, so it can
 * never offer Send. Zero watch balances collapse into one count
 * line; /wallets holds the full list. In the watch-only-only state
 * (no vault) this section is empty — the main rows already are the
 * watch balances there.
 */
export function AssetRows({
  hideZero,
  hideSmall = false,
  onShowAll,
  prices,
  pricesNowMs,
  pricesLoading,
  pricesSettled,
  tokenPrices,
  tokenPricesNowMs,
  tokenPricesLoading,
  tokenPricesSettled,
  variant,
  query,
  onClearQuery,
  walletFilter = 'all',
  hideBalance: hideBalanceProp,
  hideLockedUnlock,
  watchTotalMinorUnits,
}: AssetRowsProps) {
  const wallet = useWallet();
  // H1 (S1 H3): the persisted eye-toggle value (dashboard.tsx keeps
  // the same key). The dashboard passes its live state; the Assets
  // screen reads the stored value, so a hidden Home stays hidden
  // there. A missing or unreadable store means visible.
  // Iter23: the stored value via the shared hook, so hiding the
  // balance in another tab masks these rows too, without a remount.
  const [storedHideBalance] = useHideBalance();
  const hideBalance = hideBalanceProp ?? storedHideBalance;
  // Defensive defaults: the existing screen tests mock useWallet with
  // only { balances, refreshBalances, vaultState } — token fields are
  // absent there, and the rows must still render the natives.
  const customTokens = wallet.customTokens ?? [];
  const enabledChains = wallet.enabledChains;
  const refreshTokenBalances = wallet.refreshTokenBalances;

  // Deep Audit 2 (A-F1): moved up — the row-chain list below needs
  // to know the watch-only-only state. In that state the main rows
  // ARE the watched wallet, so the allocation reads the main
  // balances instead of the watch maps.
  const hasVault = wallet.vaultState !== 'no-vault';
  const watchOnlyOnly =
    wallet.devnetEnabled !== true &&
    !hasVault &&
    Object.values(wallet.addresses ?? {}).some(
      (list) => (list?.length ?? 0) > 0,
    );

  // Deep Audit 2 (A-F1): a funded holding on a non-enabled chain
  // counts in the hero but had no row — the hero exceeded the
  // itemised list by exactly that holding ($3,074.25 in the live
  // audit). In the watch-only-only state a non-enabled chain joins
  // the rows when the watched wallet is actually funded on it
  // (native or token); zero chains stay out, and the vault's
  // curated 22-chain view is untouched.
  const watchOnlyOnlyFunded = useMemo(
    () =>
      new Set(
        watchOnlyOnlyFundedChains(
          watchOnlyOnly,
          wallet.balances,
          wallet.tokenBalances,
          [...DEFAULT_TOKENS, ...customTokens],
        ),
      ),
    [watchOnlyOnly, wallet.balances, wallet.tokenBalances, customTokens],
  );

  const chains = availableFor('balance').filter(
    (chain) =>
      enabledChains === undefined ||
      enabledChains.includes(chain) ||
      watchOnlyOnlyFunded.has(chain),
  );
  // A token row appears only for a chain whose balance capability is
  // verified (the same rule as the native rows) — when no chain can
  // provide balances, the list shows the empty state, not loading
  // token rows with no chain behind them.
  const tokens = [...DEFAULT_TOKENS, ...customTokens].filter(
    (token) =>
      chains.includes(token.chain)
      && (enabledChains === undefined || enabledChains.includes(token.chain)),
  );

  // Token balances load with the rows (see the doc comment above).
  // The addresses key re-runs the refresh after unlock / account switch.
  const addressesKey = useMemo(() => {
    const addresses = wallet.vaultAddresses ?? {};
    return Object.values(addresses)
      .map((list) => list[0] ?? '')
      .join('|');
  }, [wallet.vaultAddresses]);
  useEffect(() => {
    if (refreshTokenBalances === undefined) return;
    void refreshTokenBalances();
  }, [refreshTokenBalances, addressesKey]);

  // (3) Watch-only balances: refreshBalances is vault-shadowed —
  // while a vault exists, balances[chain] is the HD wallet's, so a
  // watched address's balances never reach the main rows (Lane E
  // §3a). The chains below are the ones with a vault AND a watched
  // address that differs from it — the vault requirement is what
  // keeps this section empty in the watch-only-only state (no vault),
  // where the main rows already ARE the watch balances, so the
  // section can never duplicate the main list. Devnet has no
  // watch-only mode, so the section stays off there.
  // H1 (S1 H6): this list is deliberately NOT filtered by
  // enabledChains. The hero totals every balance chain (availableFor
  // ('balance')), and the Networks toggle curates only the vault's
  // own 22-chain view — a funded watched holding on a non-enabled
  // chain (Ethereum Classic, $62.48 in the live EF wallet) still
  // counts in the hero, so excluding it here dropped it from the
  // rows AND the card total: hero $8,223,263.35 vs card
  // $8,223,200.45 on one screen. A watched chain shows here
  // whenever the watched wallet holds on it, so the card total and
  // the hero's watched part agree by construction.
  const watchedChains = useMemo(() => {
    if (wallet.devnetEnabled === true) return [] as Array<{ chain: ChainId; address: string }>;
    const vault = wallet.vaultAddresses ?? {};
    const watch = wallet.addresses ?? {};
    const list: Array<{ chain: ChainId; address: string }> = [];
    for (const chain of availableFor('balance')) {
      const watchAddress = watch[chain]?.[0]?.address;
      if (typeof watchAddress !== 'string' || watchAddress === '') continue;
      const vaultAddress = vault[chain]?.[0];
      if (typeof vaultAddress !== 'string' || vaultAddress === '') continue;
      if (vaultAddress === watchAddress) continue;
      list.push({ chain, address: watchAddress });
    }
    return list;
  }, [wallet.addresses, wallet.devnetEnabled, wallet.vaultAddresses]);

  // Watch-only display programme: the hero switcher filters these
  // rows — 'vault' hides the watch section, one watched wallet shows
  // only its chains. In the watch-only-only state the main rows
  // already ARE the watched wallet, so a watch filter keeps them.
  const showMain =
    walletFilter === 'all' ||
    walletFilter === 'vault' ||
    (typeof walletFilter === 'object' && !hasVault);
  const showWatch = walletFilter !== 'vault';
  const visibleWatchedChains =
    typeof walletFilter === 'object'
      ? watchedChains.filter(
          (entry) => watchIdentity(entry.address) === watchIdentity(walletFilter.address),
        )
      : watchedChains;

  // Lane C (F-01): the chains one watched wallet occupies — the
  // same partition the dashboard hero uses (watchedWalletChains).
  // In the watch-only-only state the main rows ARE the watched
  // wallets, so a single-wallet filter must keep only that wallet's
  // chains — before this fix the filter kept the main rows whole,
  // and viewing a $0.00 BTC wallet still showed the first (EVM)
  // wallet's holdings and allocation.
  const filterChains: ReadonlySet<ChainId> | null =
    typeof walletFilter === 'object'
      ? new Set(watchWalletChains(wallet.addresses, walletFilter.address))
      : null;

  // (3) The watched balances. The context serves them now
  // (refreshBalances reads the watched address alongside the vault's
  // — see state/wallet-context), so the direct fetch below is only
  // the fallback for older mocked contexts that do not provide
  // watchBalances. Fetch-on-mount and on watched-set / retry; a
  // failed row keeps its honest error state (5a), and the section's
  // Retry re-runs the fetch with the adapters' own backoff. The
  // adapter chunk loads lazily here, as everywhere else — no watch
  // addresses means no fetch and no chunk load.
  const [watchAttempt] = useState(0);
  // Deep Audit 2 (A-F5): the allocation breakdown shows the top 5
  // chains — the rest open behind this disclosure instead of being
  // promised by a line ("And 11 more chains below.") that led
  // nowhere.
  const [showAllAllocationChains, setShowAllAllocationChains] = useState(false);
  // Detail+proportion programme: whether the dust disclosure below
  // the list is open. Collapsed by default — the tail of $0.00 rows
  // is one tap away, not in the way.
  const [showDust, setShowDust] = useState(false);
  // Token-sort programme: click-to-sort by amount — the amount cell
  // toggles between the default fiat-value order and
  // amount-descending (highest amount first). One toggle for the main
  // list and the watch section alike: every row's amount cell flips
  // the same mode. It is state, not derived from the rows, so a
  // balance refresh re-sorts in the same mode instead of resetting
  // the user's choice — a chain that just received tokens and now
  // holds the most rises to the top on the next render.
  const [amountSort, setAmountSort] = useState(false);
  const toggleAmountSort = (event: ReactMouseEvent<HTMLButtonElement>): void => {
    // The amount cell sits inside the row's link to the detail: the
    // click sorts instead of navigating, so both the default action
    // and the bubble are stopped here.
    event.preventDefault();
    event.stopPropagation();
    setAmountSort((current) => !current);
  };
  const [watchBalances, setWatchBalances] = useState<Record<string, BalanceState>>({});
  const contextWatchBalances = wallet.watchBalances;
  const effectiveWatchBalances: Record<string, BalanceState> =
    contextWatchBalances ?? watchBalances;
  useEffect(() => {
    if (contextWatchBalances !== undefined) {
      setWatchBalances({});
      return;
    }
    if (watchedChains.length === 0) {
      setWatchBalances({});
      return;
    }
    let cancelled = false;
    setWatchBalances(() => {
      const next: Record<string, BalanceState> = {};
      for (const { chain } of watchedChains) next[chain] = { status: 'loading' };
      return next;
    });
    void (async () => {
      // Older mocked contexts have no ensureAdapters (the
      // asset-list tests mock wallet-context with useWallet only):
      // without it the rows report unavailable instead of throwing.
      if (typeof ensureAdapters !== 'function') {
        if (!cancelled) {
          setWatchBalances(() => {
            const next: Record<string, BalanceState> = {};
            for (const { chain } of watchedChains) {
              next[chain] = { status: 'unavailable', reason: 'no-adapter' };
            }
            return next;
          });
        }
        return;
      }
      let adapters: Awaited<ReturnType<typeof ensureAdapters>>;
      try {
        adapters = await ensureAdapters();
      } catch {
        if (cancelled) return;
        setWatchBalances(() => {
          const next: Record<string, BalanceState> = {};
          for (const { chain } of watchedChains) {
            next[chain] = { status: 'error', reason: 'Balance adapters could not be loaded.' };
          }
          return next;
        });
        return;
      }
      const results = await Promise.all(
        watchedChains.map(async ({ chain, address }) => {
          const adapter = adapters.getAdapter(chain);
          if (adapter === undefined) {
            return { chain, state: { status: 'unavailable', reason: 'no-adapter' } as BalanceState };
          }
          let result: Awaited<ReturnType<typeof adapter.getBalance>>;
          try {
            result = await adapter.getBalance(address);
          } catch {
            return { chain, state: { status: 'error', reason: 'Could not load balance.' } as BalanceState };
          }
          if (result.status !== 'ok') {
            return { chain, state: { status: 'error', reason: result.reason } as BalanceState };
          }
          const fetchedAtMs = Date.now();
          return {
            chain,
            state: (result.data.valueBaseUnits === '0'
              ? { status: 'zero', value: '0', fetchedAtMs }
              : { status: 'available', value: result.data.valueBaseUnits, fetchedAtMs }) as BalanceState,
          };
        }),
      );
      if (cancelled) return;
      setWatchBalances(() => {
        const next: Record<string, BalanceState> = {};
        for (const { chain, state } of results) next[chain] = state;
        return next;
      });
    })();
    return () => {
      cancelled = true;
    };
  }, [watchedChains, watchAttempt, contextWatchBalances]);

  if (chains.length === 0 && tokens.length === 0) {
    // V-1: no rows exist at all. When every chain is disabled the
    // cause is the Networks setting, not zero balances — say so and
    // link there. (availableFor('balance') itself is never empty in
    // production; the fallback line covers that case and the old
    // mocked contexts.)
    if (enabledChains !== undefined && enabledChains.length === 0) {
      return (
        <div className="space-y-2 p-4">
          <p className="text-sm text-muted-foreground">
            No chains enabled. Enable one in Networks.
          </p>
          <Button type="button" variant="secondary" asChild>
            <Link to="/networks">Go to Networks</Link>
          </Button>
        </div>
      );
    }
    return <p className="p-4 text-sm text-muted-foreground">Balances aren't available yet.</p>;
  }

  const isZeroBalance = (model: AssetRowModel): boolean =>
    model.kind === 'ready' && model.balanceStatus === 'zero';

  const nowMs = pricesNowMs ?? Date.now();
  const tokenNowMs = tokenPricesNowMs ?? nowMs;
  const isLocked = wallet.vaultState === 'locked';
  const devnet = wallet.devnetEnabled === true;

  // Watch-only display programme: the hero switcher hides the main
  // (vault) rows when one watched wallet is viewed — the watched
  // rows below are the list then. 'all' and 'vault' keep them.
  const models: AssetRowModel[] = showMain
    ? [
        ...chains.map((chain) =>
          getNativeRowModel(chain, wallet, prices, nowMs, pricesLoading, devnet, undefined, pricesSettled),
        ),
        ...tokens.map((token) =>
          getTokenRowModel(token, wallet, tokenPrices, tokenNowMs, tokenPricesLoading, devnet, undefined, tokenPricesSettled),
        ),
      ]
    : [];
  // Lane C (F-01): a single-wallet watch filter keeps only that
  // wallet's chains in the main rows (see filterChains above) —
  // the group step below folds the survivors, so a filtered-out
  // wallet's grouped rows vanish whole instead of lingering as a
  // group with no members.
  const filteredModels =
    filterChains === null
      ? models
      : models.filter((model) => filterChains.has(model.chain));
  // Lane 2: the search query (asset list only) filters the same models
  // — name, symbol or chain, case-insensitive — after the zero filter,
  // so the two compose ("hide zero" + "usd" shows funded stablecoins).
  // Lane 4 (UX-major, data): the match runs against the model's full
  // search text — chain id and the whole contract address included —
  // so a pasted contract or a chain id finds its row.
  // §5.8 (U2a): group BEFORE the filters, so hide-zero drops an
  // all-zero group whole and a search matches a group by any member's
  // name, symbol, chain or contract.
  const groupedModels = groupAssetModels(filteredModels);
  const normalizedQuery = normalizeSearchText(query ?? '');
  const isSmallBalance = (model: AssetRowModel) =>
    model.kind === 'ready' &&
    model.valueMinorUnits !== undefined &&
    model.valueMinorUnits < 100;
  // Batch 7 recheck (live probe): with Hide zero on, a failed row
  // (Velas) stayed as a full row in an otherwise empty fresh-wallet
  // list. A failed balance is unknown, not zero, so it must not
  // vanish silently — it collapses to one count line with the list
  // Retry (failedNotice below) instead of a full asset row. Search
  // still finds the row itself.
  const collapsedFailed =
    hideZero && normalizedQuery === ''
      ? groupedModels.filter((model) => model.kind === 'unavailable')
      : [];
  // Launch-loop-again iter9: a search looks across every asset,
  // including zero and small balances Hide zero/small would drop.
  // Applying hide-zero first made searching "BNB" on an empty
  // wallet answer "No assets match" for a row that exists.
  // Launch-loop-again iter11: a short query matches word prefixes
  // only. Substring over grouped search text matched "ADA" inside a
  // Tether member contract and returned only USDT. Longer queries
  // keep substring so contract fragments still find their row.
  const matchesQuery = (model: {
    searchText?: string;
    searchIds?: readonly string[];
    title: string;
    subtitle: string;
  }) => {
    const text = model.searchText ?? `${model.title} ${model.subtitle}`;
    const rawQuery = (query ?? '').trim();
    // Iter55: identifiers match by identity spelling — a
    // case-variant Solana mint fragment finds nothing, an EVM
    // contract fragment still folds case. Short queries match
    // identifier prefixes only, never inside a contract.
    const idMatches = (model.searchIds ?? []).some((id) =>
      rawQuery.length >= 6
        ? identifierSearchMatches(id, rawQuery)
        : identifierSearchPrefixMatches(id, rawQuery),
    );
    if (idMatches) return true;
    // Iter18: "bit coin" must find Bitcoin here too — the shared
    // search text match compares compact forms as well.
    if (normalizedQuery.length >= 6) return searchTextMatches(text, rawQuery);
    return normalizeSearchText(text)
      .split(/[^a-z0-9]+/)
      .some((word) => word.startsWith(normalizedQuery));
  };
  let visible = groupedModels;
  if (normalizedQuery !== '') {
    visible = visible.filter(matchesQuery);
  } else {
    if (hideZero) {
      visible = visible.filter(
        (model) => !isZeroBalance(model) && model.kind !== 'unavailable',
      );
    }
    if (hideSmall) {
      visible = visible.filter((model) => !isSmallBalance(model));
    }
  }
  // S1: largest holding first (see sortByValueDesc). Token-sort
  // programme: the amount cell toggles amount-descending instead —
  // the chain with the highest amount first (see sortByAmountDesc).
  // The toggle is state, so a balance refresh re-sorts in the same
  // mode instead of resetting the user's choice.
  visible = amountSort ? sortByAmountDesc(visible) : sortByValueDesc(visible);
  // Detail+proportion programme: dust — funded rows worth less than
  // $0.01 (valueMinorUnits is fiat cents, so < 1 cent) collapse
  // behind a disclosure, so the tail of $0.00 rows stops doubling
  // the list's length and the right rail's void shrinks with it. The
  // rows stay one tap away with their count named; a search shows
  // matches inline, never hidden. Zero-balance rows are not dust —
  // Hide zero balances already owns those.
  const isDustModel = (model: AssetRowModel) =>
    model.kind === 'ready' &&
    model.balanceStatus === 'available' &&
    model.valueMinorUnits !== undefined &&
    model.valueMinorUnits < 1;
  const dustModels =
    !isLocked && normalizedQuery === '' ? visible.filter(isDustModel) : [];
  const mainVisible = isLocked
    ? []
    : dustModels.length > 0
      ? visible.filter((model) => !isDustModel(model))
      : visible;
  // The dust disclosure, shared by the table and list variants — the
  // caller passes its own rows, so the table rows keep their
  // @container context (the block must sit inside it).
  const dustList = (rows: ReactNode) =>
    dustModels.length === 0 ? null : (
      <div className="border-t border-border">
        <button
          type="button"
          aria-expanded={showDust}
          aria-label={showDust ? 'Hide holdings under $0.01' : `Show ${dustModels.length} holding${dustModels.length === 1 ? '' : 's'} under $0.01`}
          onClick={() => setShowDust((current) => !current)}
          className="inline-flex min-h-11 items-center px-4 text-sm font-semibold text-ink underline underline-offset-4"
        >
          {showDust ? 'Hide' : `${dustModels.length} under $0.01`}
        </button>
        {showDust ? (
          <ul className="divide-y divide-border">{rows}</ul>
        ) : null}
      </div>
    );
  // (3) The watch rows: same prices + 24 h change as the HD rows,
  // built from the context's watch balances (or the direct fetch
  // fallback). Zero watch balances collapse into one count line (an
  // EVM watch import fans out to 64 chains): the section lists
  // funded, failed and loading rows only. The same search query
  // filters both lists.
  // Watch-only display programme: the watched TOKENS ride here too —
  // the WETH/USDC/USDT the watched address holds, from the context's
  // watchTokenBalances, one row per token per watched chain. Without
  // the context (older mocked contexts) there are no watch token
  // rows, exactly as before.
  // H1 (S1 H6): the watch tokens use the UNFILTERED token list. The
  // hero's tokenList is unfiltered too, so a watched token on a
  // non-enabled chain counts in the hero — filtering it out here
  // would repeat the ETC gap one level down (a holding in the total
  // with no row and no card value).
  const watchTokens = [...DEFAULT_TOKENS, ...customTokens];
  const watchModels: AssetRowModel[] = showWatch
    ? [
        ...visibleWatchedChains.map(({ chain, address }) =>
          getNativeRowModel(
            chain,
            wallet,
            prices,
            nowMs,
            pricesLoading,
            devnet,
            { address, balance: effectiveWatchBalances[chain] ?? { status: 'loading' } },
            pricesSettled,
          ),
        ),
        ...(wallet.watchTokenBalances === undefined
          ? []
          : visibleWatchedChains.flatMap(({ chain, address }) =>
              watchTokens
                .filter((token) => token.chain === chain)
                .map((token) =>
                  getTokenRowModel(
                    token,
                    wallet,
                    tokenPrices,
                    tokenNowMs,
                    tokenPricesLoading,
                    devnet,
                    {
                      address,
                      balance:
                        (wallet.watchTokenBalances ?? {})[tokenKeyOf(token)] ??
                        { status: 'loading' },
                    },
                    tokenPricesSettled,
                  ),
                ),
            )),
      ]
    : [];
  // §5.8 (U2a): the watch section groups within itself only — a
  // watched USDT never folds into the vault's USDT, and the group
  // keeps its ?wallet= link to the watched grouped detail.
  const groupedWatchModels = groupAssetModels(watchModels);
  let watchFiltered = groupedWatchModels;
  if (normalizedQuery !== '') {
    watchFiltered = watchFiltered.filter(matchesQuery);
  }
  const watchZeroCount = watchFiltered.filter(isZeroBalance).length;
  // S1: the watch section sorts by value too (see sortByValueDesc) —
  // and by amount when the toggle is on, like the main list.
  const watchNonZero = watchFiltered.filter(
    (model) =>
      !isZeroBalance(model) && !(hideSmall && isSmallBalance(model)),
  );
  const watchVisible = amountSort
    ? sortByAmountDesc(watchNonZero)
    : sortByValueDesc(watchNonZero);
  // Watch-only display programme: the per-chain allocation (OKX +
  // Zerion's pattern) — one watched wallet's total, then each chain's
  // subtotal and share of it. Only priced holdings count; an unpriced
  // funded holding is listed in the rows below, never in the total.
  const watchAllocation = useMemo(() => {
    // State A: the watch maps, per watched chain. State B (no vault):
    // the main maps — the main rows ARE the watched wallet there.
    const allocationEntries =
      visibleWatchedChains.length > 0
        ? visibleWatchedChains
        : watchOnlyOnly
          ? availableFor('balance')
              .filter(
                // Deep Audit 2 (A-F1): no enabled-chains filter here
                // — this branch IS the watch-only-only state, where
                // the hero totals every chain with a watched address.
                // Filtering it to the 22 enabled chains dropped a
                // funded holding from the allocation total too.
                // Lane C (F-01): a single-wallet watch filter keeps
                // only that wallet's chains here too — otherwise the
                // "Watch-only" allocation total above the rows stayed
                // the combined total while the rows below followed
                // the viewed wallet.
                (chain) =>
                  (wallet.addresses?.[chain]?.[0]?.address ?? '') !== '' &&
                  (filterChains === null || filterChains.has(chain)),
              )
              .map((chain) => ({
                chain,
                address: wallet.addresses?.[chain]?.[0]?.address ?? '',
              }))
          : [];
    const allocationNatives =
      visibleWatchedChains.length > 0
        ? effectiveWatchBalances
        : (wallet.balances ?? {});
    const allocationTokens =
      visibleWatchedChains.length > 0
        ? wallet.watchTokenBalances
        : wallet.tokenBalances;
    if (allocationEntries.length === 0) {
      return {
        totalMinorUnits: 0,
        chains: [] as Array<{
          chain: ChainId;
          label: string;
          minorUnits: number;
          sharePct: number;
        }>,
      };
    }
    const perChain = new Map<ChainId, number>();
    const add = (chain: ChainId, minorUnits: number | null) => {
      if (minorUnits === null) return;
      perChain.set(chain, (perChain.get(chain) ?? 0) + minorUnits);
    };
    for (const { chain } of allocationEntries) {
      const balance = allocationNatives[chain];
      if (
        balance !== undefined &&
        balance.status === 'available' &&
        balance.value !== undefined &&
        balance.value !== '0'
      ) {
        const entry = prices?.[chain];
        const fiat =
          entry === undefined
            ? null
            : fiatValueForBalance(chain, balance, entry, nowMs);
        add(chain, fiat !== null && fiat.kind === 'fiat' ? fiat.minorUnits : null);
      }
      if (allocationTokens !== undefined) {
        // H1 (S1 H6): the unfiltered token list — see watchTokens
        // above. A watched token on a non-enabled chain counts in
        // the hero, so it counts here too.
        for (const token of watchTokens) {
          if (token.chain !== chain) continue;
          const tokenBalance = allocationTokens[tokenKeyOf(token)];
          if (
            tokenBalance === undefined ||
            tokenBalance.status !== 'available' ||
            tokenBalance.value === undefined ||
            tokenBalance.value === '0'
          ) {
            continue;
          }
          const entry = tokenPrices?.[tokenKeyOf(token)];
          const fiat = fiatValueForTokenBalance(
            tokenBalance,
            token.decimals,
            entry,
            tokenNowMs,
          );
          add(chain, fiat.kind === 'fiat' ? fiat.minorUnits : null);
        }
      }
    }
    const list = [...perChain.entries()]
      .filter(([, minorUnits]) => minorUnits > 0)
      .map(([chain, minorUnits]) => ({
        chain,
        label: chainConfig(chain).displayName,
        minorUnits,
      }))
      .sort((a, b) => b.minorUnits - a.minorUnits);
    const totalMinorUnits = list.reduce((sum, entry) => sum + entry.minorUnits, 0);
    return {
      totalMinorUnits,
      chains: list.map((entry) => ({
        ...entry,
        sharePct:
          totalMinorUnits > 0 ? (entry.minorUnits / totalMinorUnits) * 100 : 0,
      })),
    };
  }, [
    visibleWatchedChains,
    watchOnlyOnly,
    filterChains,
    effectiveWatchBalances,
    wallet.watchTokenBalances,
    wallet.balances,
    wallet.tokenBalances,
    wallet.addresses,
    enabledChains,
    prices,
    tokenPrices,
    watchTokens,
    nowMs,
    tokenNowMs,
  ]);
  // Lane X (Lane D #49): hide the Value column while every visible
  // row is worth $0.00 — the column adds nothing then.
  const allZeroValue =
    visible.length > 0 &&
    visible.every(
      (model) => model.kind === 'ready' && model.valueText === '$0.00',
    );
  const provenance = priceProvenanceLine(prices, tokenPrices, nowMs);
  // Lane 4 (UX-major, data): the match count, next to the provenance
  // line — both counts are real (visible rows of all rows), so a
  // search that finds nothing still says how big the list is.
  const searchCount =
    normalizedQuery !== '' ? (
      <p className="px-4 pt-3 pb-1 text-sm text-muted-foreground">
        {`${visible.length} of ${groupedModels.length}`}
      </p>
    ) : null;

  // Diet: no list-level Loading line — skeleton rows show loading
  // and each carries an sr-only label; retries run in background.
  // The all-zero summary line was likewise removed by the diet;
  // the placeholder keeps both render sites unchanged.
  const allZeroSummary = null;

  // (3) The watch-only section: labelled, linked to the watched
  // details, with its own retry for failed rows (5a) and a pointer at
  // /wallets for the full list. Under an active search with no watch
  // match it stays hidden — the no-match empty state owns that screen
  // instead.
  const watchAllZeroValue =
    watchVisible.length > 0 &&
    watchVisible.every(
      (model) => model.kind === 'ready' && model.valueText === '$0.00',
    );
  // Watch-only display programme: the per-chain allocation — each
  // chain's share of the watched total, largest first. Shared by the
  // watch section (State A) and the standalone section below (State
  // B, where there is no watch section because the main rows ARE the
  // watched wallet).
  const allocationBlock =
    watchAllocation.chains.length > 0 ? (
      <>
        <ul className={showAllAllocationChains ? 'space-y-1 px-4 pt-2' : 'space-y-1 px-4 pt-2 max-desktop:hidden'} aria-label="Allocation by chain">
          {/* Deep Audit 5 (Lane F1, E-N7): on phones the collapsed
              allocation shows its top 2 chains, not 5 — the "Show
              all N chains" toggle below the list otherwise lands
              under the sticky nav when the retry/loading lines are
              also showing, and the first asset row starts under it.
              Detail+proportion programme: 3 became 2 for the same
              reason — the first row was still cut by ~80px at scroll
              0 on phones. Deep-testing fixes (F-01): the collapsed
              allocation is hidden entirely on phones — the header
              row and the "Show all N chains" toggle stay, so the
              breakdown is one tap away and the first asset row
              peeks above the nav in every state (retry line,
              price-failure banner). Desktop still shows 5. */}
          {/* Iter57: while balances are hidden the share bar, the
              exact percentage and the descending order all reveal
              relative holdings (the day-change percentage is
              already hidden). Mask the share and list chains
              alphabetically; names stay. */}
          {(showAllAllocationChains
            ? hideBalance
              ? [...watchAllocation.chains].sort((a, b) =>
                  a.label.localeCompare(b.label, 'en-GB'),
                )
              : watchAllocation.chains
            : hideBalance
              ? [...watchAllocation.chains]
                  .sort((a, b) => a.label.localeCompare(b.label, 'en-GB'))
                  .slice(0, 5)
              : watchAllocation.chains.slice(0, 5)
          ).map((entry, index) => (
            <li key={entry.chain} className={`flex items-center gap-2 text-sm${!showAllAllocationChains && index >= 2 ? ' max-desktop:hidden' : ''}`}>
              {/* F5 (polish, L3): the label takes its natural width —
                  the fixed w-28 truncated "BNB Smart Ch…" at every
                  width including 1280, where there is ample room. A
                  chain name is never cut in its own breakdown. */}
              <span className="shrink-0 whitespace-nowrap text-ink">{entry.label}</span>
              {/* F5 (polish, L3): the track is the neutral muted
                  surface, not sun — a sun track reads as a filled
                  bar, so a 0.0% chain looked nearly full-length. The
                  fill is the exact share: 0% renders as an empty
                  track, never the old 2% floor. */}
              <span className="h-2 min-w-0 flex-1 rounded-full bg-muted" aria-hidden="true">
                <span
                  className="block h-2 rounded-full bg-coral"
                  // Deep Audit 2 (A-F15): a 1–2% share used to render
                  // as a bare dot after the chain name — punctuation,
                  // not a bar. A nonzero share gets at least 4px of
                  // fill so it always reads as a bar.
                  style={hideBalance ? { width: '0%' } : { width: `${entry.sharePct}%`, minWidth: entry.sharePct > 0 ? '4px' : undefined }}
                />
              </span>
              <span className="w-14 shrink-0 text-right text-panel-text-muted">
                {hideBalance
                  ? '••••••'
                  : entry.sharePct > 0 && entry.sharePct < 0.05
                    ? '<0.1%'
                    : `${entry.sharePct.toFixed(1)}%`}
              </span>
            </li>
          ))}
        </ul>
        {watchAllocation.chains.length > 5 ? (
          <p className="px-4 pt-1">
            <button
              type="button"
              aria-expanded={showAllAllocationChains}
              aria-label={showAllAllocationChains ? 'Show fewer chains' : `Show all ${watchAllocation.chains.length} chains`}
              onClick={() => setShowAllAllocationChains((current) => !current)}
              className="inline-flex min-h-11 items-center text-sm font-semibold text-ink underline underline-offset-4"
            >
              {/* Iter64: the hidden count was aria-only. */}
              {showAllAllocationChains
                ? 'Fewer'
                : `All ${watchAllocation.chains.length} chains`}
            </button>
          </p>
        ) : null}
      </>
    ) : null;
  // Deep Audit 4 (E-F4 unification, Option A): the section total is
  // the dashboard's watched-side total when it passes one — the same
  // target the hero animates through — and the section's own
  // allocation sum otherwise (the Assets screen has no hero). Null
  // is the dashboard's hold ("no total yet"), not a fallback: it
  // renders nothing, so the section total mounts in the same commit
  // as the hero figure instead of at an earlier, lower target.
  const watchSectionTotalMinorUnits =
    watchTotalMinorUnits === undefined
      ? watchAllocation.totalMinorUnits
      : watchTotalMinorUnits;
  // State B only: the watched wallet's allocation has nowhere else
  // to live — the watch section above is null there, and the main
  // rows below it are the watched wallet itself.
  const watchOnlyOnlyAllocation =
    watchOnlyOnly && watchAllocation.chains.length > 0 ? (
      <section aria-label="Watch-only allocation" className="border-b border-border pb-4 max-desktop:pb-2">
        <div className="flex flex-wrap items-center justify-between gap-2 px-4">
          <h3 className="text-base font-semibold text-ink">Watch-only</h3>
          {watchSectionTotalMinorUnits !== null && watchSectionTotalMinorUnits > 0 ? (
            <p className="text-base font-semibold text-ink">
              {hideBalance ? '••••••' : <NumberTicker text={formatFiatUSD(watchSectionTotalMinorUnits)} />}
              {/* Deep Audit 2 (E-F4): the card total looked final
                  while balances were still loading — the hero said
                  "Updating balances…" but this total did not.
                  Deep Audit 3 (E-F4): the marker also follows the
                  hero's updating state — the rows settle before the
                  hero total finishes updating, so the row gate
                  alone missed almost the whole mismatch window. */}
            </p>
          ) : null}
        </div>
        {allocationBlock}
      </section>
    ) : null;
  const watchSection =
    !showWatch ||
    visibleWatchedChains.length === 0 ||
    (normalizedQuery !== '' && watchFiltered.length === 0) ? null : (
      <section aria-label="Watch-only balances" className="border-b border-border pb-4 max-desktop:pb-2">
        <div className="flex flex-wrap items-center justify-between gap-2 px-4">
          <h3 className="text-base font-semibold text-ink">Watch-only</h3>
          {watchSectionTotalMinorUnits !== null && watchSectionTotalMinorUnits > 0 ? (
            <p className="text-base font-semibold text-ink">
              {hideBalance ? '••••••' : <NumberTicker text={formatFiatUSD(watchSectionTotalMinorUnits)} />}
              {/* Deep Audit 3 (E-F4): same as the allocation card
                  above — the marker follows the hero's updating
                  state as well as the rows' loading state. */}
            </p>
          ) : null}
        </div>
        {allocationBlock}

        {watchVisible.length > 0 ? (
          variant === 'table' ? (
            <div className="@container">
              <ul className="divide-y divide-border">
                {watchVisible.map((model) => (
                  <TableRow key={model.key} model={model} hideValue={watchAllZeroValue} hideBalance={hideBalance} onAmountClick={toggleAmountSort} amountSortActive={amountSort} />
                ))}
              </ul>
            </div>
          ) : (
            <ul className="divide-y divide-border">
              {watchVisible.map((model) => (
                <ListRow key={model.key} model={model} hideBalance={hideBalance} onAmountClick={toggleAmountSort} amountSortActive={amountSort} />
              ))}
            </ul>
          )
        ) : (
          <p className="px-4 pt-2 text-sm text-muted-foreground">
            No funded watched balances yet.
          </p>
        )}
        {watchZeroCount > 0 ? (
          <p className="px-4 pt-2 text-sm text-muted-foreground">
            {`${watchZeroCount} at zero`}
          </p>
        ) : null}
      </section>
    );

  // The hide-zero empty state, shared by the early return below and
  // the variant returns: when the main list is empty but funded watch
  // rows exist, the screen shows this note above the watch section
  // instead of the empty state alone.
  const hideZeroEmpty = (
    <EmptyState
      className="border-0"
      title={hideSmall ? 'No balances of $1 or more' : 'No non-zero balances'}
      action={
        <Button type="button" variant="secondary" onClick={() => onShowAll?.()}>
          Show all
        </Button>
      }
    />
  );

  // Launch-loop-again iter10: a locked vault shows the lock, never
  // its asset rows. Flipping Hide zero off or searching used to
  // reveal every row (balances Unavailable, prices shown) under the
  // Locked line. Watch-only rows are public and stay visible below.
  if (isLocked && watchFiltered.length === 0) {
    if (hideLockedUnlock) {
      return (
        <p className="p-4 text-sm text-muted-foreground">Locked. Unlock above to see balances.</p>
      );
    }
    return (
      <div className="flex items-center justify-between gap-3 p-4">
        <p className="text-sm text-muted-foreground">Locked. Unlock to see balances.</p>
        <Button type="button" variant="secondary" asChild>
          <Link to="/lock">Unlock</Link>
        </Button>
      </div>
    );
  }

  if (visible.length === 0 && watchFiltered.length === 0 && collapsedFailed.length === 0) {
    if (normalizedQuery !== '') {
      // Launch-loop-again iter13: an on chain whose balance cannot
      // be checked yet (Cardano, Stellar, Aptos, ...) has no row
      // here by construction. The old copy told the user to turn
      // it on in Networks when it already was on.
      const balanceChains = availableFor('balance');
      const uncheckedOn = SUPPORTED_CHAINS.filter((chain) => {
        if (enabledChains === undefined || !enabledChains.includes(chain)) return false;
        if (balanceChains.includes(chain)) return false;
        const config = chainConfig(chain);
        const text = `${config.displayName} ${config.symbol} ${chain}`.toLowerCase();
        return normalizedQuery.length >= 6
          ? text.includes(normalizedQuery)
          : text.split(/[^a-z0-9]+/).some((word) => word.startsWith(normalizedQuery));
      });
      const description =
        uncheckedOn.length > 0
          ? `${uncheckedOn.map((chain) => chainConfig(chain).displayName).join(', ')} is on, but Bawa cannot check its balance yet, so no balance row shows here.`
          : 'A chain that is off in Networks does not show here. Turn it on there, or try Add token.';
      return (
        <EmptyState
          className="border-0"
          title={`No assets match “${query?.trim()}”`}
          description={description}
          action={
            <Button type="button" variant="secondary" onClick={() => onClearQuery?.()}>
              Show all assets
            </Button>
          }
        />
      );
    }
    // V-1: no rows exist at all, so "All zero — turn off Hide zero
    // balances." can never be right here: with hideZero off, visible
    // IS groupedModels, so an empty visible means there are no rows,
    // not that every row is zero. Distinguish the causes instead — a
    // locked vault, a watched-wallet filter whose addresses match
    // the vault (so there are no separate watch rows), or, defensively,
    // no balances at all.
    if (groupedModels.length === 0) {
      if (isLocked) {
        // S2-03: on the dashboard the hero is the one Unlock action —
        // the list names the lock only. Every other caller keeps the
        // button (see hideLockedUnlock).
        if (hideLockedUnlock) {
          return (
            <p className="p-4 text-sm text-muted-foreground">Locked. Unlock above to see balances.</p>
          );
        }
        return (
          <div className="flex items-center justify-between gap-3 p-4">
            <p className="text-sm text-muted-foreground">Locked. Unlock to see balances.</p>
            <Button type="button" variant="secondary" asChild>
              <Link to="/lock">Unlock</Link>
            </Button>
          </div>
        );
      }
      if (typeof walletFilter === 'object') {
        return (
          <div className="space-y-2 p-4">
            <p className="text-sm text-muted-foreground">
              No separate balances here. This wallet matches your vault.
            </p>
            <Button type="button" variant="secondary" asChild>
              <Link to="/wallets">Manage wallets</Link>
            </Button>
          </div>
        );
      }
      return (
        <p className="p-4 text-sm text-muted-foreground">
          Balances aren't available yet.
        </p>
      );
    }
    // Launch-loop-again iter8: while locked, rows exist but are
    // not readable yet — the first paint used to read "No
    // non-zero balances" with no Unlock until rows failed.
    // Name the lock immediately instead of a false empty state.
    if (isLocked) {
      if (hideLockedUnlock) {
        return (
          <p className="p-4 text-sm text-muted-foreground">Locked. Unlock above to see balances.</p>
        );
      }
      return (
        <div className="flex items-center justify-between gap-3 p-4">
          <p className="text-sm text-muted-foreground">Locked. Unlock to see balances.</p>
          <Button type="button" variant="secondary" asChild>
            <Link to="/lock">Unlock</Link>
          </Button>
        </div>
      );
    }
    // Rows exist and hideZero filtered every one out: this is the
    // only state the "No non-zero balances" note describes.
    return hideZeroEmpty;
  }

  // While the vault is locked there is no derived address in state, so
  // a balance refetch can only fail again with no-address (see
  // refreshBalances in state/wallet-context). This one Unlock prompt
  // replaces any retry affordance for the whole list, using the same copy
  // as the dashboard hero's locked message. It shows only when a row
  // actually failed — a locked vault with nothing to retry gets no
  // prompt. S2-03: on the dashboard the hero already carries the one
  // Unlock action, so hideLockedUnlock renders the notice without a
  // second button ("Unlock above") — the Assets screen keeps the
  // button, where the list is the only Unlock on the page.
  const lockedNotice =
    isLocked ? (
      hideLockedUnlock ? (
        <p className="px-4 py-3 text-sm text-muted-foreground">Locked. Unlock above to see balances.</p>
      ) : (
        <div className="flex items-center justify-between gap-3 px-4 py-3">
          <p className="text-sm text-muted-foreground">Locked. Unlock to see balances.</p>
          <Button type="button" variant="secondary" asChild>
            <Link to="/lock">Unlock</Link>
          </Button>
        </div>
      )
    ) : null;

  // F4 (I-19): a failed price used to print "Unavailable" on every
  // row. The rows now show a quiet dash (priceCell / fiatDetail map
  // the error to '—') and the failure is named once, here, with a
  // Retry — the same list-level pattern as the locked notice above.
  // A ready row's detail is '—' only when its price errored (the
  // missing-price path keeps the row's own detail line); an
  // unavailable row's price cell is '—' only on an error.
  if (variant === 'table') {
    return (
      <>
        {lockedNotice}
        {/* Watch-only display programme: the watched holdings sit at
            the TOP of the list (audit F4 — they were ~5½ phone-screens
            down), with their allocation, so they are found at 0 taps. */}
        {watchOnlyOnlyAllocation}
        {watchSection}
        <div className="@container">
        {searchCount}
        {provenance !== null ? (
          // Detail+proportion programme: left-aligned, with the list —
          // right-aligned it sat orphaned above the table, attached
          // to no heading.
          <div className="px-4 pt-3 pb-1 text-left">
            <details className="text-sm text-muted-foreground">
              <summary className="flex min-h-11 cursor-pointer items-center">Price sources</summary>
              <p>{`${provenance.label} · Powered by ${provenance.sources}`}</p>
            </details>
          </div>
        ) : null}
        {!isLocked && (hideZero || hideSmall) && visible.length === 0 && normalizedQuery === '' ? hideZeroEmpty : null}
        {allZeroSummary}
        {visible.length === 0 ? null : (
          // L-04: no aria-hidden here — this row is the list's only
          // column context for screen-reader users (the rows below
          // are a plain list, so the headers read as text at the top
          // of the list). It stays display:none below the md
          // breakpoint, where the columns do not exist visually either.
          <div
            className={
              allZeroValue
                ? 'hidden gap-x-4 border-b border-border px-4 py-2 text-xs font-medium text-muted-foreground @md:grid @md:grid-cols-[minmax(0,2fr)_minmax(0,1.1fr)_minmax(0,1fr)]'
                : 'hidden gap-x-4 border-b border-border px-4 py-2 text-xs font-medium text-muted-foreground @md:grid @md:grid-cols-[minmax(0,2fr)_minmax(0,1.1fr)_minmax(0,1fr)_minmax(0,1fr)]'
            }
          >
            <span>Asset</span>
            <span className="text-right">Balance</span>
            <span className="text-right">Price</span>
            {allZeroValue ? null : <span className="text-right">Value</span>}
          </div>
        )}
        <ul className="divide-y divide-border">
          {mainVisible.map((model) => (
            <TableRow key={model.key} model={model} hideValue={allZeroValue} hideBalance={hideBalance} onAmountClick={toggleAmountSort} amountSortActive={amountSort} />
          ))}
        </ul>
        {dustList(
          dustModels.map((model) => (
            <TableRow key={model.key} model={model} hideValue={allZeroValue} hideBalance={hideBalance} onAmountClick={toggleAmountSort} amountSortActive={amountSort} />
          )),
        )}
        </div>
      </>
    );
  }

  return (
    <>
      {lockedNotice}
      {/* Watch-only display programme: the watched holdings sit at
          the TOP of the list (audit F4 — they were ~5½ phone-screens
          down), with their allocation, so they are found at 0 taps. */}
      {watchOnlyOnlyAllocation}
      {watchSection}
      {searchCount}
      {provenance !== null ? (
        // Detail+proportion programme: left-aligned, with the list —
        // right-aligned it sat orphaned above the table, attached to
        // no heading.
        <div className="px-4 pt-3 pb-1 text-left">
          <details className="text-sm text-muted-foreground">
            <summary className="flex min-h-11 cursor-pointer items-center">Price sources</summary>
            <p>{`${provenance.label} · Powered by ${provenance.sources}`}</p>
          </details>
        </div>
      ) : null}
      {!isLocked && (hideZero || hideSmall) && visible.length === 0 && normalizedQuery === '' ? hideZeroEmpty : null}
      {allZeroSummary}
      <ul className="divide-y divide-border">
        {mainVisible.map((model) => (
          <ListRow key={model.key} model={model} hideBalance={hideBalance} onAmountClick={toggleAmountSort} amountSortActive={amountSort} />
        ))}
      </ul>
      {dustList(
        dustModels.map((model) => (
          <ListRow key={model.key} model={model} hideBalance={hideBalance} onAmountClick={toggleAmountSort} amountSortActive={amountSort} />
        )),
      )}
    </>
  );
}
