import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { Button } from '../ui/components/button';
import { Input } from '../ui/components/input';
import { useWallet, type BalanceState } from '../state/wallet-context';
import { Card } from '../ui/components/card';
import { BawaIcon } from '../ui/components/icons';
import { AssetRows } from './asset-rows';
import { AddTokenDialog } from './add-token';
import { NftEmptyState, TokensNftsSwitch, type AssetTab } from './tokens-nfts-switch';
import { useLivePrices } from './use-live-prices';
import { chainConfig, type ChainId } from '../wallet/chains';
import { DEFAULT_TOKENS, tokenKeyOf } from '../wallet/tokens';
import { useLiveBalances } from './use-live-balances';
import { useHideZero } from './use-hide-zero';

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
 * P1 (Lane S4, P0-C follow-up): the list-level retry, shared by the
 * Assets screen and the dashboard — the dashboard renders AssetRows
 * directly, so the line has to live in both places or the main
 * surface never shows it. One line naming which balances failed
 * (chain names, not a bare count),
 * with a Retry that re-fetches them (the same refetch the Refresh
 * button runs). The per-row Retry stays gone (Lane J); this is the
 * list's one retry path. Locked and no-wallet states never see it: a
 * locked vault's balances cannot load by definition, and the
 * no-wallet branch hides the list entirely.
 */
export function FailedBalancesRetry(): ReactNode {
  const { vaultState, refreshBalances, refreshTokenBalances, balances, tokenBalances, watchBalances, watchTokenBalances, addresses, customTokens } =
    useWallet();
  const [refreshing, setRefreshing] = useState(false);
  async function handleRefresh(): Promise<void> {
    if (refreshing) return;
    setRefreshing(true);
    try {
      await refreshBalances({ force: true });
      await refreshTokenBalances?.({ force: true });
    } finally {
      setRefreshing(false);
    }
  }
  // (3) A watch-only-only wallet (no vault) still fetches balances —
  // refreshBalances reads the watched addresses — so its failures
  // get the same retry line as an unlocked vault's.
  const hasWatchAddresses = Object.values(addresses ?? {}).some(
    (list) => (list ?? []).length > 0,
  );
  const failedBalanceCount =
    vaultState === 'unlocked' ||
    (vaultState === 'no-vault' && hasWatchAddresses)
      ? Object.values(balances ?? {}).filter(isFailedBalance).length +
        Object.values(tokenBalances ?? {}).filter(isFailedBalance).length +
        // Watch-only display programme: the watched balances fail
        // too, and their retry is this same line.
        Object.values(watchBalances ?? {}).filter(isFailedBalance).length +
        Object.values(watchTokenBalances ?? {}).filter(isFailedBalance).length
      : 0;
  if (failedBalanceCount === 0) return null;
  // Balance-loading fix (2026-12-08): the line names the failing
  // chain(s) instead of a bare count — a user cannot act on "1
  // balance failed" without knowing which chain. Natives name their
  // chain; tokens name their symbol when the token is known, else
  // their chain. One failure reads "Velas balance failed"; several
  // read "2 balances failed: Velas, Rootstock" (first three named,
  // then "and N more").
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
  const failedLabels = [
    ...new Set([...failedNativeLabels, ...failedTokenLabels]),
  ];
  const failedLineText =
    failedLabels.length === 0
      ? failedBalanceCount === 1
        ? '1 balance failed'
        : `${failedBalanceCount} balances failed`
      : failedBalanceCount === 1
        ? `${failedLabels[0]} balance failed`
        : `${failedBalanceCount} balances failed: ${failedLabels.slice(0, 3).join(', ')}${failedLabels.length > 3 ? ` and ${failedLabels.length - 3} more` : ''}`;
  return (
    <div className="flex flex-wrap items-center gap-2" role="status">
      <p className="text-base text-ink">
        {failedLineText}
      </p>
      <Button
        type="button"
        onClick={() => {
          void handleRefresh();
        }}
        disabled={refreshing}
        variant="secondary"
        size="sm"
        className="max-desktop:h-9"
      >
        {refreshing ? 'Refreshing…' : 'Retry'}
      </Button>
    </div>
  );
}

/**
 * Full asset list — the same real-balance rows as the dashboard, with the
 * same live CoinGecko per-unit prices. No portfolio total exists on this
 * screen, so none is shown or fabricated: a row shows its per-unit price
 * when fresh ("$61,706.00") and says Price expired /
 * Price unavailable — or a quiet dash when the feed errored — otherwise,
 * never a silent empty and never a fabricated number.
 */
export function AssetListScreen() {
  // Live balances (watch-only display programme): the 45 s poll that
  // keeps the rows fresh and auto-retries failed fetches.
  useLiveBalances();
  const [hideZero, setHideZero] = useHideZero();
  const [addTokenOpen, setAddTokenOpen] = useState(false);
  // §5.6 (U2a): which asset view is showing — Tokens (the list) or
  // NFTs (the honest empty state until an indexer exists).
  const [assetTab, setAssetTab] = useState<AssetTab>('tokens');
  // Lane 2: the filter bar's search — 22 grouped rows are not scannable by
  // scrolling alone. Client-side only, matches name, symbol or chain.
  const [query, setQuery] = useState('');
  const { vaultState, refreshBalances, refreshTokenBalances, addresses } = useWallet();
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
  // Lane J: the rows carry no per-row Retry (see asset-rows.tsx), so
  // this is the screen's one retry path — the same "Refresh balances"
  // the dashboard hero offers. It re-fetches natives and tokens.
  // Aceternity Stateful Button pattern (structure only, re-skinned to
  // Bawa's Button): while the refetch is in flight the button shows its
  // loading state and cannot be double-clicked; it settles back to
  // "Refresh balances" when the rows land — no fake success state.
  const [refreshing, setRefreshing] = useState(false);
  async function handleRefresh(): Promise<void> {
    if (refreshing) return;
    setRefreshing(true);
    try {
      await refreshBalances({ force: true });
      await refreshTokenBalances?.({ force: true });
    } finally {
      setRefreshing(false);
    }
  }
  const { pricesState, pricesLoading, pricesSettled, refreshPrices, tokenPricesState, tokenPricesLoading, tokenPricesSettled, refreshTokenPrices } =
    useLivePrices();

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
      <h1 className="font-bold text-panel-text">Assets</h1>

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
        <div className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-4">
          <span className="flex size-12 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-sun text-ink">
            <BawaIcon name="wallet" className="size-6" />
          </span>
          <p className="min-w-40 flex-1 text-base leading-6 font-medium text-ink">
            No wallet yet.
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <Button type="button" size="lg" asChild>
              <Link to="/create-wallet">Create a wallet</Link>
            </Button>
            <Button type="button" variant="secondary" size="md" asChild>
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
            <Button type="button" variant="ghost" asChild>
              <Link to="/assets/btc">See live prices</Link>
            </Button>
          </div>
        </div>
      ) : (
        <>
      {/* (3) Watch-only-only: no vault, but watched balances to show.
          The banner says what the list is — read-only watched
          balances, not the user's own wallet — and points at
          /wallets, where the watched addresses live. */}
      {vaultState === 'no-vault' && hasWatchOnly ? (
        <div className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-4 max-desktop:p-3">
          <span className="flex size-12 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-sun text-ink">
            <BawaIcon name="eye" className="size-6" />
          </span>
          <p className="min-w-40 flex-1 text-base leading-6 font-medium text-ink">
            Watch-only balances. They can’t send.
          </p>
          <Button type="button" variant="secondary" size="md" className="max-desktop:h-9 max-desktop:w-full" asChild>
            <Link to="/wallets">Manage watched wallets</Link>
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
        <div className="min-w-64 flex-1">
          <Input
            type="search"
            aria-label="Search your assets"
            className="max-desktop:h-10"
            placeholder="Search your assets"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>
        {/* Lane 4 (UX-major, data): while searching, name what the
            search matches — name, symbol, chain or the whole contract
            address — so an empty result reads as "not here", not as a
            broken search. §5.3 (U2a): no Verified mark on any token
            row — the mark lives only in the Add Token flow. */}
        {query.trim() !== '' ? (
          <p className="w-full px-2 text-xs leading-4 text-ink">
            Searching your assets by name, symbol, chain or contract
            address. Use Add token to find any other token.
          </p>
        ) : null}
        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            onClick={() => {
              void handleRefresh();
            }}
            disabled={refreshing}
            variant="secondary"
            size="sm"
            className="max-desktop:h-9"
          >
            {refreshing ? 'Refreshing…' : 'Refresh balances'}
          </Button>
          <Button
            type="button"
            onClick={() => setAddTokenOpen(true)}
            variant="secondary"
            size="sm"
            className="max-desktop:h-9"
          >
            Add token
          </Button>
          {/*
            Price alerts (repo-survey follow-through, Lane 3): the
            mobile path to manage alerts — the bottom nav stays 5
            slots, so the Assets filter bar carries the link beside
            Add token. The desktop sidebar carries it too.
          */}
          <Button type="button" asChild variant="secondary" size="sm" className="max-desktop:h-9">
            <Link to="/alerts">Price alerts</Link>
          </Button>
          <Button
            type="button"
            aria-pressed={hideZero}
            onClick={() => setHideZero((current) => !current)}
            variant="filter"
            size="sm"
            className="max-desktop:h-9"
          >
            Hide zero balances
          </Button>
        </div>
      </div>

      <FailedBalancesRetry />

      {/* §5.6 (U2a): Tokens and NFTs, same row, same level — tapping
          one switches the view. The NFTs view is the honest empty
          state until an indexer exists. */}
      <TokensNftsSwitch value={assetTab} onChange={setAssetTab} />

      {assetTab === 'tokens' ? (
        <Card>
          <AssetRows variant="table" hideZero={hideZero} onShowAll={() => setHideZero(false)} prices={pricesState.entries} pricesNowMs={Date.now()} pricesLoading={pricesLoading} pricesSettled={pricesSettled} tokenPrices={tokenPricesState.entries} tokenPricesNowMs={Date.now()} tokenPricesLoading={tokenPricesLoading} tokenPricesSettled={tokenPricesSettled} query={query} onClearQuery={() => setQuery('')} onRefreshPrices={() => { refreshPrices(); refreshTokenPrices(); }} />
        </Card>
      ) : (
        <NftEmptyState />
      )}
        </>
      )}
      <AddTokenDialog open={addTokenOpen} onOpenChange={setAddTokenOpen} />
    </div>
  );
}
