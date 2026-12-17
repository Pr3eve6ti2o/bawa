import { useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router';
import { Button } from '../ui/components/button';
import { Input } from '../ui/components/input';
import { useWallet, type BalanceState } from '../state/wallet-context';
import { Card } from '../ui/components/card';
import { AssetRows } from './asset-rows';
import { AddTokenDialog } from './add-token';
import { TokensNftsSwitch, type AssetTab } from './tokens-nfts-switch';
import { NftPanel } from './nft-grid';
import { useLivePrices } from './use-live-prices';
import { chainConfig, type ChainId } from '../wallet/chains';
import { DEFAULT_TOKENS, tokenKeyOf } from '../wallet/tokens';
import { useLiveBalances } from './use-live-balances';
import { useHideZero } from './use-hide-zero';
import { useHideSmall } from './use-hide-small';
import { EmptyState, StatusChip } from '../ui/components/patterns';

/** A balance failure a refetch could fix: status 'error', or
    'unavailable' for a reason that is not a permanent never-fetch
    state (no adapter, no address, disabled chain, a devnet token
    with no contract). A row still loading is not a failure, and a
    permanent state never shows a retry — retrying those could only
    fail again. */
function isFailedBalance(balance: BalanceState | undefined): boolean {
  if (balance === undefined) return false;
  if (balance.status === 'error') return true;
  if (balance.status !== 'unavailable') return false;
  return (
    balance.reason !== undefined &&
    balance.reason !== 'no-adapter' &&
    balance.reason !== 'no-address' &&
    balance.reason !== 'disabled' &&
    balance.reason !== 'devnet-no-tokens'
  );
}

/**
 * Text/icon diet (Batch 1): balance failures are quiet. No banner
 * names the failed chains on Home/Assets; the 45 s background poll
 * retries behind the scenes, and the one visible signal is a quiet
 * Partial chip whose disclosure names the failed count and chains
 * with a single Retry, on demand only.
 */
export function usePartialBalances(): {
  count: number;
  labels: string[];
  refreshing: boolean;
  retry: () => Promise<void>;
} {
  const { vaultState, refreshBalances, refreshTokenBalances, balances, tokenBalances, watchBalances, watchTokenBalances, addresses, customTokens } =
    useWallet();
  const [refreshing, setRefreshing] = useState(false);
  async function retry(): Promise<void> {
    if (refreshing) return;
    setRefreshing(true);
    try {
      await refreshBalances({ force: true });
      await refreshTokenBalances?.({ force: true });
    } finally {
      setRefreshing(false);
    }
  }
  const hasWatchAddresses = Object.values(addresses ?? {}).some(
    (list) => (list ?? []).length > 0,
  );
  const active =
    vaultState === 'unlocked' ||
    (vaultState === 'no-vault' && hasWatchAddresses);
  const count = active
    ? Object.values(balances ?? {}).filter(isFailedBalance).length +
      Object.values(tokenBalances ?? {}).filter(isFailedBalance).length +
      Object.values(watchBalances ?? {}).filter(isFailedBalance).length +
      Object.values(watchTokenBalances ?? {}).filter(isFailedBalance).length
    : 0;
  const failedNativeLabels = [
    ...Object.entries(balances ?? {}),
    ...Object.entries(watchBalances ?? {}),
  ]
    .filter(([, balance]) => isFailedBalance(balance))
    .map(([chain]) => chainConfig(chain as ChainId).displayName);
  const knownTokens = [...DEFAULT_TOKENS, ...(customTokens ?? [])];
  const failedTokenLabels = [
    ...Object.entries(tokenBalances ?? {}),
    ...Object.entries(watchTokenBalances ?? {}),
  ]
    .filter(([, balance]) => isFailedBalance(balance))
    .map(([key]) => {
      const record = knownTokens.find((token) => tokenKeyOf(token) === key);
      if (record !== undefined) return record.symbol;
      return chainConfig(key.split(':')[0] as ChainId).displayName;
    });
  const labels = [...new Set([...failedNativeLabels, ...failedTokenLabels])];
  return { count, labels, refreshing, retry };
}

export function PartialBalancesDisclosure({
  priceErrorCount = 0,
  onRetryPrices,
}: {
  priceErrorCount?: number;
  onRetryPrices?: () => void;
}): ReactNode {
  const { count, labels, refreshing, retry } = usePartialBalances();
  const [open, setOpen] = useState(false);
  if (count === 0 && priceErrorCount === 0) return null;
  return (
    <div>
      <button
        type="button"
        aria-expanded={open}
        aria-label="Partial. Show details"
        onClick={() => setOpen((current) => !current)}
        onKeyDown={(event) => {
          if (event.key === 'Escape') setOpen(false);
        }}
        className="inline-flex min-h-11 items-center rounded-full"
      >
        <StatusChip tone="warning">Partial</StatusChip>
      </button>
      {open ? (
        <div className="mt-1 max-w-md space-y-2 rounded-flat-lg border border-border bg-paper p-3">
          {count > 0 ? (
            <p className="max-h-40 overflow-y-auto text-sm leading-5 text-ink">
              {`${count} balance${count === 1 ? '' : 's'} couldn't be checked.${labels.length > 0 ? ` Affected: ${labels.slice(0, 12).join(', ')}${labels.length > 12 ? ` and ${labels.length - 12} more` : ''}.` : ''}`}
            </p>
          ) : null}
          {priceErrorCount > 0 ? (
            <p className="text-sm leading-5 text-ink">
              {`Prices couldn't be loaded for ${priceErrorCount} asset${priceErrorCount === 1 ? '' : 's'}. Balances are still shown.`}
            </p>
          ) : null}
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled={refreshing}
            onClick={() => {
              onRetryPrices?.();
              void retry();
            }}
          >
            {refreshing ? 'Loading…' : 'Retry'}
          </Button>
        </div>
      ) : null}
    </div>
  );
}

/**
 * Full asset list — the same real-balance rows as the dashboard, with the
 * same live CoinGecko per-unit prices. No portfolio total exists on this
 * screen, so none is shown or fabricated: a row shows its per-unit price
 * when fresh ("$61,706.00") and says Unavailable — or a quiet dash when the feed errored — otherwise,
 * never a silent empty and never a fabricated number.
 */
export function AssetListScreen() {
  // Live balances (watch-only display programme): the 45 s poll that
  // keeps the rows fresh and auto-retries failed fetches.
  useLiveBalances();
  const [hideZero, setHideZero, hideZeroError] = useHideZero();
  const [hideSmall, setHideSmall, hideSmallError] = useHideSmall();
  const [addTokenOpen, setAddTokenOpen] = useState(false);
  // §5.6 (U2a): which asset view is showing — Tokens (the list) or
  // NFTs (Batch 6 + §123: real holdings, or labelled display items).
  const [searchParams] = useSearchParams();
  const [assetTab, setAssetTab] = useState<AssetTab>(
    searchParams.get('tab') === 'nfts' ? 'nfts' : 'tokens',
  );
  // Lane 2: the filter bar's search — 22 grouped rows are not scannable by
  // scrolling alone. Client-side only, matches name, symbol or chain.
  const [query, setQuery] = useState('');
  const { vaultState, addresses, balances, tokenBalances, watchBalances, watchTokenBalances } = useWallet();
  // Launch-loop-again iter10: while locked the filter bar is
  // read-only; flipping Hide zero used to reveal every asset row
  // under the Locked line, and Add token opened in full.
  const isLocked = vaultState === 'locked';
  // (3) A watch-only-only wallet has no vault, but it DOES have
  // balances — refreshBalances reads the watched addresses — so the
  // no-wallet empty state must not hide the list from it. The list
  // below renders the watch balances (the rows are the watched
  // addresses' own), with a banner saying so and pointing at
  // /wallets.
  const hasWatchOnly = Object.values(addresses ?? {}).some(
    (list) => (list ?? []).length > 0,
  );
  const showNoWalletState = vaultState === 'no-vault' && !hasWatchOnly;
  const { pricesState, pricesLoading, pricesSettled, refreshPrices, tokenPricesState, tokenPricesLoading, tokenPricesSettled, refreshTokenPrices } =
    useLivePrices();
  // Diet: a price failure joins the Partial disclosure instead of a
  // banner, but only when a holding could be misstated — an all-zero
  // wallet's missing prices change no figure.
  const priceErrorEntries =
    Object.values(pricesState.entries).filter((entry) => entry?.status === 'error').length +
    Object.values(tokenPricesState.entries).filter((entry) => entry?.status === 'error').length;
  const anyNonZeroBalance = [
    ...Object.values(balances ?? {}),
    ...Object.values(tokenBalances ?? {}),
    ...Object.values(watchBalances ?? {}),
    ...Object.values(watchTokenBalances ?? {}),
  ].some(
    (balance) =>
      balance.status === 'available' ||
      balance.status === 'error' ||
      balance.status === 'unavailable',
  );
  const priceErrorCount = anyNonZeroBalance ? priceErrorEntries : 0;

  // Deep Audit 5 (Lane F1, E-N7): the "Show all N chains" button sat
  // 6 px above the sticky nav when clean (745-769 @390) and under it
  // when balances failed (retry line + loading line push it ~80 px
  // down, live 825-849). The screen compacts below desktop only:
  // tighter section gaps, a slimmer banner + filter bar, and the
  // allocation shows its top 3 chains on phones (see asset-rows).
  // Desktop is untouched. Measured shift ~120 px; the button lands
  // at ~649 clean, ~721 in the worst observed failure state.
  return (
    <div className="space-y-6 max-desktop:space-y-3">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-2xl font-bold leading-8 text-panel-text">Assets</h1>
        {!showNoWalletState ? (
          <PartialBalancesDisclosure
            priceErrorCount={priceErrorCount}
            onRetryPrices={() => { refreshPrices(); refreshTokenPrices(); }}
          />
        ) : null}
      </div>

      {/*
        P0-A (no-wallet zeros): with no wallet the list is hidden
        entirely — 22 grouped rows of $0.00 presented as the user's money are
        gone, not bannered over. The empty state (Aceternity Empty
        States structure, RESEARCH.md §11: illustration + one plain
        line + actions) says why and offers the two ways in: Create
        and Import. Live prices stay one tap away: the Bitcoin asset
        page shows the live market price with no wallet ("See live
        prices"). Locked and unlocked vaults never see this state —
        they get the filter bar and the rows below.
      */}
      {/* P3-B (style B): the no-wallet state is a flat card — no hard
          offset shadow, no wobble. The shadow was the most cartoon
          element on this screen after the radius. */}
      {showNoWalletState ? (
        <EmptyState
          title="No wallet yet."
          action={
            <span className="flex flex-wrap items-center justify-center gap-2">
              <Button type="button" size="lg" asChild>
                <Link to="/create-wallet">Create a wallet</Link>
              </Button>
              <Button type="button" variant="secondary" size="md" asChild>
                <Link to="/import-wallet">Import a wallet</Link>
              </Button>
              <Button type="button" variant="ghost" asChild>
                <Link to="/assets/btc">See live prices</Link>
              </Button>
            </span>
          }
        />
      ) : (
        <>
      {/* (3) Watch-only-only: no vault, but watched balances to show.
          The banner says what the list is — read-only watched
          balances, not the user's own wallet — and points at
          /wallets, where the watched addresses live. */}
      {vaultState === 'no-vault' && hasWatchOnly ? (
        <div className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-4 max-desktop:p-3">
          <p className="min-w-40 flex-1 text-base leading-6 font-medium text-ink">
            Watch-only
          </p>
          <Button type="button" variant="secondary" size="md" className="max-desktop:w-full" asChild>
            <Link to="/wallets" aria-label="Manage watched wallets">Manage</Link>
          </Button>
        </div>
      ) : null}
      {/*
        Lane 2: the filter bar — the visible Filters panel is a
        feature, kept and restyled, never removed. Search first (the
        list is 22 grouped rows; finding "USDC on Base" by scrolling is the
        slow path), then the three controls the screen already had:
        Refresh balances, Add token, Hide zero balances. All three
        keep their behaviour and labels; the bar wraps on mobile
        (search full-width, controls below) and fits one row on
        desktop.
      */}
      {/* P3-B (style B): the filter bar is flat — no hard shadow, no
          wobble. The Filters panel itself is untouched (owner: it is
          a feature); only its frame is polished. */}
      <div
        className="flex flex-wrap items-center gap-2 rounded-flat-lg border border-ink bg-paper p-2"
        role="search"
        aria-label="Filter assets"
      >
        {/* Launch-loop-again iter8: Search is always shown, on
            Tokens as on NFTs (iter7). Hiding it while Hide zero
            filtered every row out made search unreachable in the
            default empty-wallet state; a typed query reveals
            matching zero rows. */}
                <div className="min-w-64 flex-1">
          <Input
            type="search"
            enterKeyHint="search"
            aria-label={
              assetTab === 'nfts' ? 'Search NFTs' : 'Search your assets'
            }
            
            placeholder="Search"
            disabled={isLocked}
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>
        {/* Lane 4 (UX-major, data): while searching, name what the
            search matches — name, symbol, chain or the whole contract
            address — so an empty result reads as "not here", not as a
            broken search. §5.3 (U2a): no Verified mark on any token
            row — the mark lives only in the Add Token flow. */}
        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            onClick={() => setAddTokenOpen(true)}
            disabled={isLocked}
            variant="secondary"
            size="sm"
            
          >
            Add token
          </Button>
          {/* Batch 1 (enable-all) button sweep: the Alerts link
              here duplicated the More sheet and sidebar Price
              alerts entries. One labelled path per destination. */}
          <Button
            type="button"
            aria-pressed={hideZero}
            aria-label="Hide zero balances"
            onClick={() => setHideZero((current) => !current)}
            variant="filter"
            size="sm"
            disabled={isLocked}
          >
            Hide zero
          </Button>
          <Button
            type="button"
            aria-pressed={hideSmall}
            aria-label="Hide small balances (under $1)"
            onClick={() => setHideSmall((current) => !current)}
            variant="filter"
            size="sm"
            disabled={isLocked}
          >
            Hide small
          </Button>
        </div>
      </div>


      {/* §5.6 (U2a): Tokens and NFTs, same row, same level — tapping
          one switches the view. The NFT panel mounts only on its
          tab, so the lookup never runs on page load. */}
      {(hideZeroError !== '' || hideSmallError !== '') && (
        <p role="alert" className="text-base text-destructive">
          {hideZeroError !== '' ? hideZeroError : hideSmallError}
        </p>
      )}
      <TokensNftsSwitch value={assetTab} onChange={setAssetTab} disabled={isLocked} />

      {assetTab === 'tokens' ? (
        <Card>
          <AssetRows variant="table" hideZero={hideZero} hideSmall={hideSmall} onShowAll={() => { setHideZero(false); setHideSmall(false); }} prices={pricesState.entries} pricesNowMs={Date.now()} pricesLoading={pricesLoading} pricesSettled={pricesSettled} tokenPrices={tokenPricesState.entries} tokenPricesNowMs={Date.now()} tokenPricesLoading={tokenPricesLoading} tokenPricesSettled={tokenPricesSettled} query={query} onClearQuery={() => setQuery('')} onRefreshPrices={() => { refreshPrices(); refreshTokenPrices(); }} />
        </Card>
      ) : (
        <NftPanel query={query} />
      )}
        </>
      )}
      <AddTokenDialog open={addTokenOpen} onOpenChange={setAddTokenOpen} />
    </div>
  );
}
