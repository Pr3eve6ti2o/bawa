// asset-detail.tsx — AssetDetailScreen: one asset's detail page.
//
// Balance, price (with chart), recent activity and the contract detail
// for a single token on a single chain, reached from the Assets list;
// Remove token lives here. Amounts and history come from useWallet;
// the screen never invents a balance — a chain that could not be
// checked says so. §5.8 (U2a): a token on several chains has a
// grouped detail too (/assets/token/:symbol), with All + the chain
// names — GroupedAssetDetailScreen below.

import { Suspense, lazy, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { humanReasonMessage, useWallet } from '../state/wallet-context';
import type { TrackerActivityResult } from '../wallet/tracker';
import type { ChainId } from '../engine/boundary';
import { availableFor, chainConfig, mainnetLabel, resolveChainSlug } from '../wallet/chains';
import { devnetChainConfigOrUndefined } from '../wallet/devnet-endpoints';
import { shortenAddress } from '../wallet/address-detection';
import { CHAIN_DECIMALS, formatListAmountWithSymbol, formatNativeWithSymbol } from '../wallet/chain-amount-format';
import { COMPARE_CHAINS } from '../wallet/swap-providers';
import { isPayablePaymentChain } from '../wallet/payment-chains';
import { SIGNING_CHAINS } from '../engine/watch-only-families';
import { TxRow, txRowKey } from './tx-row';
import {
  PRICE_IDS,
  fetchCoinMarketStats,
  fiatValueForBalance,
  formatChangePct,
  formatSupplyAmount,
  formatUnitPriceUsd,
  unitPriceForChain,
  usePrices,
  type CoinMarketStatsResult,
  type FiatValueResult,
} from '../wallet/prices';
import { fiatValueForTokenBalance, useTokenPrices } from '../wallet/token-prices';
import { formatFiatUSD } from '../wallet/money';
import {
  DEFAULT_TOKENS,
  isDefaultToken,
  isVerifiedToken,
  tokenKeyOf,
  tokenSlug,
  type TokenRecord,
} from '../wallet/tokens';
import { sameContract, watchIdentity } from '../wallet/identity';
import { canonicalTokenSymbol, compareSummedAmounts, formatSummedAmount } from './token-groups';
import { watchOnlyOnlyFundedChains } from './asset-rows';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Badge } from '../ui/components/badge';
import { Button } from '../ui/components/button';
import { isDoubleTap } from '../ui/components/double-tap';
import { BawaIcon } from '../ui/components/icons';
import { Card, CardContent } from '../ui/components/card';
import { CopyButton } from '../ui/components/copy-button';
import { copyTextToClipboard } from '../ui/components/copy-text';
import { Skeleton } from '../ui/components/skeleton';
import { usePriceFeedAutoRefresh } from './use-live-prices';
import { useLiveBalances } from './use-live-balances';
import { usePriceAlertCheck } from './use-price-alerts';
import { priceAlertTargetParam } from '../wallet/price-alerts';
import { ChainLogo, TokenLogo } from './token-logo';
import { recordLastUsedChain } from './chain-search-select';
import type { BalanceState } from '../state/wallet-context';

// Lane 4 (UX-major, data): the 7-day price chart is lazy-loaded —
// its code (and its market-chart fetch) only exists once the asset
// screen mounts, never in the main bundle.
const PriceChart = lazy(() => import('./price-chart').then((module) => ({ default: module.PriceChart })));

const DERIVATION_PATHS = {
  btc: "m/84'/0'/0'/0/i",
  eth: "m/44'/60'/0'/0/i",
  trx: "m/44'/195'/0'/0/i",
} as const;

/**
 * F5 (polish, D4): a full address in two clean lines — the 42-char
 * address split at a fixed count (21/21) instead of the browser's
 * ragged mid-string wrap (break-all broke "…E40f4c / b697BAe" even
 * at 1280). Both lines stay visible and copyable; the Copy button
 * still copies the whole address.
 */
function SplitAddress({ address }: { address: string }) {
  return (
    <code className="min-w-0 flex-1 text-sm">
      <span className="block break-all">{address.slice(0, 21)}</span>
      <span className="block break-all">{address.slice(21)}</span>
    </code>
  );
}

/**
 * S4-01: one row of the Market data section — a range change with
 * the same sign + number + colour + glyph rule the hero's 24h line
 * uses. A change the provider did not send reads "Not available",
 * never a fabricated 0.00%.
 */
function MarketChangeRow({
  label,
  pct,
}: {
  label: string;
  pct: number | undefined;
}) {
  return (
    <div className="flex items-center justify-between gap-3">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="font-semibold">
        {pct === undefined ? (
          'Not available'
        ) : (
          <span
            className={
              pct > 0 ? 'text-success' : pct < 0 ? 'text-error' : undefined
            }
          >
            {pct > 0 ? (
              <span aria-hidden="true">▲ </span>
            ) : pct < 0 ? (
              <span aria-hidden="true">▼ </span>
            ) : null}
            {formatChangePct(pct)}
          </span>
        )}
      </dd>
    </div>
  );
}

/**
 * S4-01: the market-stats error in words. The rate limit is the
 * provider's, not the connection's — the network line says so.
 * Deep Audit 2 (A-F10): the stats block is CoinGecko-only (volume,
 * market cap, supply) while the chart and spot price come from other
 * providers — so a CoinGecko failure must never claim "no price
 * provider could be reached" while the chart renders above it.
 */
function marketStatsErrorText(reason: string): string {
  if (reason === 'rate-limited') {
    return 'CoinGecko is rate-limiting market data right now.';
  }
  if (reason === 'timeout') {
    return 'the CoinGecko market-data request timed out.';
  }
  if (reason === 'network') {
    return 'CoinGecko could not be reached. Check your connection and try again.';
  }
  return 'the CoinGecko market-data feed could not be read.';
}

/**
 * One derived-address list item, shared by the vault-address list and
 * the plain list below it. The identicon (Lane P2-C, M6) pairs the
 * address with its deterministic picture, so a wrong address is
 * recognisable at a glance.
 * F5 (polish, D4): these rows are always watch-derived addresses
 * (the vault list renders separately, labelled "Vault"), so the row
 * says "Watch-only" — "Index 0" is jargon that means nothing to a
 * user — and the address uses the two-line split above.
 */
function DerivedAddressItems({
  addresses,
  copyAddress,
}: {
  addresses: Array<{ index: number; address: string }>;
  copyAddress: (address: string) => Promise<void>;
}) {
  return (
    <>
      {addresses.map(({ index, address }) => (
        <li
          key={`${index}:${address}`}
          className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-3"
        >
          <SplitAddress address={address} />
          <Button
            type="button"
            variant="secondary"
            aria-label={`Copy address at index ${index}`}
            onClick={() => void copyAddress(address)}
          >
            Copy
          </Button>
        </li>
      ))}
    </>
  );
}

/**
 * Locked-state vs retry action shared by the balance and history
 * sections: a locked vault shows the unlock action, an unlocked one
 * shows Retry for the section's refresh. Lane G: with no vault and no
 * address for the chain there is no Retry to offer — the balance
 * section shows zero instead (see effectiveBalance below) and the
 * history section shows its empty state — so this never renders a
 * dead Retry in the no-wallet state. Lane C (C-5): the balance
 * section passes hideRetry when the reason is 'no-adapter' — a
 * chain with no balance adapter can never succeed on refresh, so
 * it gets no Retry (the dashboard rows show "Balance unavailable"
 * with no Retry either).
 */
function LockedOrRetry({
  lockedMessage,
  onRetry,
  hideRetry = false,
}: {
  lockedMessage: string;
  onRetry: () => void;
  // Lane C (C-5): a refresh that can never succeed gets no Retry.
  // Set for the balance section on a chain with no balance adapter
  // (reason 'no-adapter'): the balance is blocked, never faked, so
  // retrying only spins back to the same message. The locked branch
  // still offers Unlock — that is not a Retry.
  hideRetry?: boolean;
}) {
  const { vaultState } = useWallet();
  if (vaultState === 'locked') {
    return (
      <>
        <p className="text-sm text-panel-text-muted">{lockedMessage}</p>
        <Button type="button" variant="secondary" asChild>
          <Link to="/lock">Unlock</Link>
        </Button>
      </>
    );
  }
  if (hideRetry) return null;
  return (
    <Button type="button" variant="secondary" onClick={onRetry}>
      Retry
    </Button>
  );
}

export function AssetDetailScreen() {
  const { chain, token: tokenParam } = useParams<{ chain: string; token?: string }>();
  // useParams types chain as string | undefined (the optional token
  // param widens it). After the unknown-chain early return below it
  // is a valid registry chain; chainId carries that assertion once.
  // Deep Audit 2 (A-F12): display-name slugs resolve too —
  // /assets/ethereum is /assets/eth, /assets/bitcoin is /assets/btc.
  const chainId = resolveChainSlug(chain) ?? (chain as ChainId);
  const {
    xpubs,
    addresses,
    vaultAddresses,
    vaultAccount,
    hydrating,
    uiState,
    errors,
    balances,
    watchBalances,
    history,
    vaultState,
    refreshChain,
    refreshBalances,
    refreshHistory,
    setSelectedChain,
    customTokens,
    tokenBalances,
    watchTokenBalances,
    refreshTokenBalances,
    removeCustomToken,
    devnetEnabled,
  } = useWallet();

  // F5 (polish, D1): which wallet this detail shows. The list rows
  // link with ?wallet= — vault rows plain, watch rows with
  // ?wallet=watch:<address> — and the selector in the hero card
  // switches it. Before this the detail always showed the vault's
  // balance, even when the row that led here showed a watched
  // 4,774 ETH. No param means the vault when one exists for this
  // chain (the old behaviour for a direct navigation), else the
  // watched wallet. The context serves one watched balance per chain
  // (the first watched address — the same address the Assets list
  // shows), so the selector offers one watch option per chain.
  const [searchParams, setSearchParams] = useSearchParams();
  const vaultList = vaultAddresses?.[chainId] ?? [];
  const hasVaultAddress = vaultList.length > 0;
  const firstVaultAddress = vaultList[0];
  const firstWatchAddress = addresses[chainId]?.[0]?.address;
  const walletParamRaw = searchParams.get('wallet');
  // Iter48: bound the wallet parameter before slicing/scanning.
  const walletParam =
    walletParamRaw !== null && walletParamRaw.length <= 512
      ? walletParamRaw
      : null;
  const selectedWatchAddress =
    walletParam !== null && walletParam.startsWith('watch:')
      ? (firstWatchAddress !== undefined &&
          watchIdentity(firstWatchAddress) === walletParam.slice('watch:'.length)
          ? firstWatchAddress
          : undefined)
      : undefined;
  // A ?wallet=watch: param naming an address this chain does not
  // watch falls back to the vault (or the first watch, when there is
  // no vault) — a stale link never shows a stranger's wallet.
  const viewingWatch =
    selectedWatchAddress !== undefined ||
    (!hasVaultAddress && walletParam !== 'vault' && firstWatchAddress !== undefined);
  const viewedWatchAddress = viewingWatch
    ? (selectedWatchAddress ?? firstWatchAddress)
    : undefined;
  const viewedAddress = viewingWatch ? viewedWatchAddress : firstVaultAddress;
  const viewedWalletValue = viewingWatch
    ? `watch:${watchIdentity(viewedWatchAddress ?? '')}`
    : 'vault';
  // The watched view's native history needs a direct fetch only when
  // a vault exists — then the context's history is the vault's. With
  // no vault the context history already IS the watched address's
  // (refreshHistory prefers the vault address, else the watched one),
  // so the watched view reads it like the vault view does. Same rule
  // as the balance below.
  const needsWatchHistory = viewingWatch && hasVaultAddress;
  // The selector only appears when both wallets hold this chain and
  // differ — one wallet needs no switching.
  const showWalletSelector =
    hasVaultAddress &&
    firstWatchAddress !== undefined &&
    watchIdentity(firstWatchAddress) !== watchIdentity(firstVaultAddress ?? '');

  const [copyStatus, setCopyStatus] = useState('');
  const navigate = useNavigate();
  // Two-tap Remove (address-book pattern): the first tap arms the
  // button, the second tap removes the token and leaves for /assets.
  const [confirmRemove, setConfirmRemove] = useState(false);
  // Iter16: announce disarming too (see address book).
  const [armNote, setArmNote] = useState('');
  // Launch-loop-again iter14: an armed two-tap confirm disarms on
  // Escape and after 8 s, like the devnet pill — a stray later tap
  // must never complete a destructive action armed minutes ago.
  useEffect(() => {
    if (!confirmRemove) return undefined;
    const disarm = () => {
      setConfirmRemove(false);
      setArmNote('Remove token cancelled.');
    };
    const timer = window.setTimeout(disarm, 8000);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') disarm();
    };
    document.addEventListener('keydown', onKey);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKey);
    };
  }, [confirmRemove]);
  const [removeStatus, setRemoveStatus] = useState('');

  // The registry is the source of truth for "known chain": chainConfig
  // throws on an unknown chain (the screen tests mock it to return
  // undefined instead), so both shapes read as unknown here. This
  // replaces the old hardcoded 4-chain guard — all 95 chains have a
  // detail screen now (Lane B C2: the route is generic, /assets/:chain).
  const config = (() => {
    try {
      return chainConfig(chainId);
    } catch {
      return undefined;
    }
  })();

  // Token route (/assets/:chain/:token): the slug is the lowercased
  // symbol for a default token, the contract identity for a
  // user-added one (see tokenSlug; iteration 54 keeps Solana/TON
  // case). A raw contract in the route also resolves. An unknown
  // slug is "Unknown token".
  const tokenRecord: TokenRecord | undefined = useMemo(() => {
    if (tokenParam === undefined || config === undefined) return undefined;
    return [...DEFAULT_TOKENS, ...(customTokens ?? [])].find(
      (candidate) =>
        candidate.chain === chainId &&
        (tokenSlug(candidate) === tokenParam ||
          sameContract(candidate.chain, candidate.contract, tokenParam)),
    );
  }, [tokenParam, config, customTokens, chainId]);
  const isToken = tokenRecord !== undefined;
  // Only a user-added token can be removed: the 23 default tokens
  // are curated into the wallet and never sit in the custom list.
  const isCustomToken =
    tokenRecord !== undefined && !isDefaultToken(tokenRecord);

  // Iter58: the route boundary is keyed by pattern, not
  // pathname, so /assets/eth to /assets/sol (or token A to
  // token B, or a wallet switch) keeps this screen's state.
  // An armed remove, its notes and the copy status belonged
  // to the previous asset — one tap could remove a token
  // that was never armed, and "Address copied." sat beside
  // a different address. Clear them on identity change.
  useEffect(() => {
    setConfirmRemove(false);
    setArmNote('');
    setRemoveStatus('');
    setCopyStatus('');
  }, [chainId, tokenParam, viewedAddress]);

  // F5 (polish, D1): the token history follows the wallet being
  // viewed — the vault address when the vault is viewed, the watched
  // address when the watch is viewed. Before this it was always the
  // vault address first, so a watched token's history showed the
  // vault's transactions.
  const tokenHistoryAddress = viewedAddress;
  // null = not a token route, or no address to look up; 'loading' =
  // the tokentx fetch is in flight; otherwise the adapter's answer.
  const [tokenHistory, setTokenHistory] = useState<
    TrackerActivityResult | 'loading' | null
  >(null);
  const [tokenHistoryAttempt, setTokenHistoryAttempt] = useState(0);
  useEffect(() => {
    if (tokenRecord === undefined || config === undefined) {
      setTokenHistory(null);
      return;
    }
    if (tokenHistoryAddress === undefined) {
      setTokenHistory(null);
      return;
    }
    let cancelled = false;
    setTokenHistory('loading');
    void (async () => {
      // The tracker reads the adapter registry, which only exists
      // after ensureAdapters() registers it — the adapter chunk is
      // lazy (~271 KB), so a fresh navigation to this route can mount
      // and call the tracker before registration lands, and the call
      // then reports "No history adapter is available for this
      // chain" for a chain whose adapter exists. Same pattern as the
      // Activity screen: load the adapters first, then ask.
      const [{ ensureAdapters, ensureDevnetAdapters }, { getRecentTokenActivity }] =
        await Promise.all([
          import('../state/wallet-context'),
          import('../wallet/tracker'),
        ]);
      if (cancelled) return;
      await (devnetEnabled === true
        ? ensureDevnetAdapters()
        : ensureAdapters());
      if (cancelled) return;
      let result = await getRecentTokenActivity(
        chainId,
        tokenRecord.contract,
        tokenHistoryAddress,
        5,
        { devnet: devnetEnabled === true },
      );
      // One delayed retry for a failed fetch: the keyless indexers
      // rate-limit in bursts (Blockscout 429s), and a token-history
      // error must not sit there until the user finds the Retry
      // button. 'unavailable' is not retried — it is a settled
      // answer, not a transient failure.
      if (result.status === 'error' && !cancelled) {
        await new Promise((resolve) => setTimeout(resolve, 6000));
        if (cancelled) return;
        result = await getRecentTokenActivity(
          chainId,
          tokenRecord.contract,
          tokenHistoryAddress,
          5,
          { devnet: devnetEnabled === true },
        );
      }
      if (!cancelled) setTokenHistory(result);
    })();
    return () => {
      cancelled = true;
    };
  }, [tokenRecord, config, chainId, tokenHistoryAddress, devnetEnabled, tokenHistoryAttempt]);

  // F5 (polish, D1): the watched wallet's native history, fetched
  // directly for the viewed address — the context's history[chainId]
  // is the vault's (refreshHistory prefers the vault address), so a
  // watched view would otherwise show the vault's transactions under
  // a watched balance. Same direct-fetch pattern as the token
  // history above, with the same delayed retry on a failed fetch.
  // null = not a watched native route, or no address to look up;
  // 'loading' = the fetch is in flight; otherwise the adapter's
  // answer.
  const [watchHistory, setWatchHistory] = useState<
    TrackerActivityResult | 'loading' | null
  >(null);
  const [watchHistoryAttempt, setWatchHistoryAttempt] = useState(0);
  useEffect(() => {
    if (isToken || config === undefined || !needsWatchHistory) {
      setWatchHistory(null);
      return;
    }
    if (viewedAddress === undefined) {
      setWatchHistory(null);
      return;
    }
    let cancelled = false;
    setWatchHistory('loading');
    void (async () => {
      // Same lazy-adapter pattern as the token history: load the
      // adapters first, then ask — a fresh navigation can mount and
      // call the tracker before registration lands.
      const [{ ensureAdapters, ensureDevnetAdapters }, { getRecentActivity }] =
        await Promise.all([
          import('../state/wallet-context'),
          import('../wallet/tracker'),
        ]);
      if (cancelled) return;
      await (devnetEnabled === true
        ? ensureDevnetAdapters()
        : ensureAdapters());
      if (cancelled) return;
      let result = await getRecentActivity(
        chainId,
        viewedAddress,
        5,
        { devnet: devnetEnabled === true },
      );
      // One delayed retry for a failed fetch — same as the token
      // history above; 'unavailable' is a settled answer, not
      // retried.
      if (result.status === 'error' && !cancelled) {
        await new Promise((resolve) => setTimeout(resolve, 6000));
        if (cancelled) return;
        result = await getRecentActivity(
          chainId,
          viewedAddress,
          5,
          { devnet: devnetEnabled === true },
        );
      }
      if (!cancelled) setWatchHistory(result);
    })();
    return () => {
      cancelled = true;
    };
  }, [isToken, config, chainId, needsWatchHistory, viewedAddress, devnetEnabled, watchHistoryAttempt]);

  // Per-unit price from the same live price feed as the dashboard
  // strip and the asset list. No price is ever invented: a
  // missing/expired/failed feed reads as such in the Details block.
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  usePriceFeedAutoRefresh(pricesState.status, refreshPrices);

  // Token-sort programme: the balance is live too, like the dashboard
  // and the asset list — a token received on this chain updates the
  // hero within the ~45 s poll (or at once on the manual refresh),
  // instead of waiting for a navigation.
  useLiveBalances();

  // Token price (token route only): the same price feed, one call
  // for the single token. Gated on the token existing — native routes
  // never fetch here.
  const tokenList = useMemo(
    () => (tokenRecord === undefined ? [] : [tokenRecord]),
    [tokenRecord],
  );
  const { state: tokenPricesState, refresh: refreshTokenPrices } = useTokenPrices(tokenList);
  useEffect(() => {
    if (tokenRecord === undefined || tokenPricesState.status !== 'idle') return;
    refreshTokenPrices();
  }, [tokenRecord, tokenPricesState.status, refreshTokenPrices]);

  // Price alerts (repo-survey follow-through, Lane 3): the checker
  // runs here too, on this screen's own two feeds — it adds no
  // network call, it evaluates the stored alerts against the prices
  // above and notifies when one crosses.
  usePriceAlertCheck(pricesState, tokenPricesState);

  // Mount / chain refresh (Lane G, Phase 3): a direct load or a move to
  // another chain re-fetches for that chain. Gated on hydration so the
  // first call has the rehydrated addresses — without an address a fetch
  // cannot run and Retry would be dead. The provider also refreshes once
  // after hydration; this covers later :chain changes. Token routes
  // also refresh the token balance.
  useEffect(() => {
    if (config === undefined) return;
    if (hydrating) return;
    // Deep-testing fixes (D-01): refreshChain clears addresses[chain]
    // while it re-derives (setChain 'loading' defaults addresses to
    // []), and a non-forced refreshBalances run in that window resolves
    // the chain as {unavailable, no-address} with no fetch — the first
    // load failed 20/20 and only Retry (force) recovered. The balance,
    // token-balance and history refreshes therefore wait for
    // refreshChain to settle (it resolves after the derived addresses
    // are in state), instead of racing it.
    void Promise.resolve(refreshChain(chainId)).then(() => {
      // Promise.resolve: the real refreshBalances always returns a promise,
      // but a mocked context may not — history must still run after balances.
      void Promise.resolve(refreshBalances()).finally(() => {
        // F5 (polish, D1): this runs unconditionally — the watched
        // view's history is the direct fetch, and the vault's history
        // refreshes here in the background. It must NOT be gated on
        // the viewed wallet: refreshChain (above) clears
        // addresses[chain] while it re-derives, which would flip the
        // viewed-wallet flag and re-run this effect in a loop (the
        // ~25 s flicker the first verify probe caught).
        // Lane 3C: forced — a mount-adjacent refresh is an explicit
        // ask for this chain's history, not a background poll.
        void refreshHistory({ force: true });
      });
      if (tokenRecord !== undefined) {
        void refreshTokenBalances();
      }
    });
  }, [chain, config, hydrating, refreshChain, refreshBalances, refreshHistory, tokenRecord, refreshTokenBalances]);

  // §5.8 (U2a): the grouped detail — /assets/token/:symbol — is a
  // separate screen reached through this route, not a new route.
  if (chain === 'token' && tokenParam !== undefined) {
    return <GroupedAssetDetailScreen symbol={tokenParam} />;
  }

  if (config === undefined) {
    // V-2: a stale deep link used to strand the user on a bare
    // heading. Name the problem and offer the way back, as the
    // app-level NotFound does.
    return (
      <div className="space-y-4 px-4 py-8">
        <h1 className="text-2xl font-bold leading-8 text-ink">Unknown chain</h1>
        <p className="text-base text-muted-foreground">
          This chain is not in the wallet. The link may be out of date.
        </p>
        <Link
          to="/assets"
          className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4"
        >
          Back to Assets
        </Link>
      </div>
    );
  }

  if (tokenParam !== undefined && tokenRecord === undefined) {
    return (
      <div className="space-y-4 px-4 py-8">
        <h1 className="text-2xl font-bold leading-8 text-ink">Unknown token</h1>
        <p className="text-base text-muted-foreground">
          This token is not in the wallet. The link may be out of date.
        </p>
        <Link
          to="/assets"
          className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4"
        >
          Back to Assets
        </Link>
      </div>
    );
  }

  const xpub = xpubs[chainId]?.xpub;
  const state = uiState[chainId];
  // Token routes show the token balance; native routes show the chain
  // balance. A missing token entry (before the first refresh) reads as
  // loading, never as a premature failure.
  // F5 (polish, D1): the balance of the wallet being viewed. With a
  // vault present the context's `balances` are the vault's and the
  // watched balance lives in `watchBalances` (fetched alongside by
  // refreshBalances); with no vault the main maps already ARE the
  // watched value, so the viewed balance is the main map in that
  // state. A context that does not serve the watch maps at all (an
  // older test mock) falls back to the main maps.
  const vaultBalance = tokenRecord !== undefined
    ? ((tokenBalances ?? {})[tokenKeyOf(tokenRecord)] ?? { status: 'loading' as const })
    : balances[chainId];
  const watchBalance = tokenRecord !== undefined
    ? (watchTokenBalances === undefined
        ? vaultBalance
        : (watchTokenBalances[tokenKeyOf(tokenRecord)] ?? { status: 'loading' as const }))
    : (watchBalances === undefined
        ? balances[chainId]
        : (watchBalances[chainId] ?? { status: 'loading' as const }));
  const balance = viewingWatch && hasVaultAddress ? watchBalance : vaultBalance;
  const chainHistory = history[chainId];
  const recentTxs = [...chainHistory.txs]
    .sort((a, b) => (b.timestamp ?? 0) - (a.timestamp ?? 0))
    .slice(0, 5);
  // Single source of truth for "is there a wallet for this chain" (Lane G,
  // Phase 3; Rabby's one-account-list pattern): the union of the vault's
  // derived addresses and the watch-only xpub's derived addresses. "Not
  // imported" only when BOTH are empty for the chain — the xpub record
  // alone is a watch-only detail, not the wallet-existence test.
  const hasWallet = hasVaultAddress || (addresses[chainId]?.length ?? 0) > 0;
  // F5 (polish, D1): the viewed wallet is watch-only when the
  // selector (or the link that led here) picked a watched address —
  // or when there is no vault at all, as before.
  // Deep Audit 2 (A-F4): with no vault and only watched wallets,
  // the watch-only context must survive onto chains the watched
  // address does not cover (Bitcoin, Solana, …) — hasWallet is
  // false there, so the old rule dropped the context and Swap even
  // became a live link. Any watched wallet forces the mode.
  const hasAnyWatchWallet = Object.values(xpubs ?? {}).some(
    (wallet) => wallet !== null,
  );
  const viewingWatchOnly =
    viewingWatch ||
    (vaultState === 'no-vault' && (hasWallet || hasAnyWatchWallet));
  // Lane G: with no vault and no address for this chain, a balance
  // that can never be fetched renders as zero — the same rule as the
  // asset rows. A locked vault also has no addresses in state, so the
  // vaultState test is load-bearing: locked keeps "Balance
  // unavailable" with its Unlock prompt, never a zero that would hide
  // real funds. A watch-only address keeps the real fetch (and its
  // Retry on a genuine failure).
  const noWallet =
    vaultState === 'no-vault' && !hasWallet;
  const effectiveBalance: BalanceState =
    noWallet &&
    (balance.status === 'loading' ||
      ((balance.status === 'unavailable' || balance.status === 'error') &&
        (balance.reason === 'no-address' ||
          balance.reason === 'devnet-no-tokens')))
      ? { status: 'zero', value: '0' }
      : balance;
  const showHistoryList =
    chainHistory.status === 'loaded'
    || (chainHistory.status === 'loading' && recentTxs.length > 0);
  const displaySymbol = tokenRecord !== undefined ? tokenRecord.symbol : config.symbol;
  const displayDecimals = tokenRecord !== undefined ? tokenRecord.decimals : CHAIN_DECIMALS[chainId];
  const displayTitle = tokenRecord !== undefined ? tokenRecord.symbol : config.displayName;
  // §5.3 (U2a): no Verified mark on the detail — the mark lives only
  // in the Add Token flow, so the header is the bare title.
  // Round 2, item 6: in devnet mode the network is the test network, not
  // mainnet — the label must say so, now that live prices show here too.
  const devnetConfig = devnetEnabled
    ? devnetChainConfigOrUndefined(chainId)
    : undefined;
  const networkLabel =
    devnetConfig !== undefined
      ? devnetConfig.devnetName
      : mainnetLabel(config.displayName);
  const displaySubtitle = tokenRecord !== undefined ? tokenRecord.name : '';
  const unitPrice = tokenRecord !== undefined
    ? unitPriceForChain(tokenPricesState.entries[tokenKeyOf(tokenRecord)], Date.now())
    : unitPriceForChain(pricesState.entries[chainId], Date.now());
  // The row label names the quote's real source (CoinGecko for listed
  // tokens, DexScreener / TonAPI for unlisted ones — see token-prices);
  // it only renders when the quote is fresh, so the entry is fresh here.
  const priceEntryForSource =
    tokenRecord !== undefined
      ? tokenPricesState.entries[tokenKeyOf(tokenRecord)]
      : pricesState.entries[chainId];
  const priceSource =
    priceEntryForSource?.status === 'fresh' ? priceEntryForSource.quote.source : 'CoinGecko';
  // Lane 4 (UX-major, data): the 24 h movement, when the feed sent
  // one — a fallback quote carries none, and the line is omitted
  // rather than showing a fabricated 0.00%.
  const change24hPct =
    priceEntryForSource?.status === 'fresh'
      ? priceEntryForSource.quote.change24hPct
      : undefined;
  // F5 (polish, L4): whether the 24 h figure above was carried over
  // from an earlier CoinGecko fetch because the current quote came
  // from a fallback feed without one — the detail marks it stale
  // rather than dropping it.
  const change24hStale =
    priceEntryForSource?.status === 'fresh'
      ? priceEntryForSource.quote.change24hStale === true
      : false;
  // Lane 4 (UX-major, data): the chart's CoinGecko id — the native
  // asset's PRICE_IDS id, or the token's CoinGecko id when it has one.
  // No id means no chart data, and the chart says so honestly.
  const chartCoingeckoId =
    tokenRecord !== undefined
      ? (tokenRecord.coingeckoId ?? null)
      : (PRICE_IDS[chainId] ?? null);

  // S4-01: market data for the Market data section — the same
  // /coins/markets call the chart makes, fetched here so the section
  // owns its own loading/error states. One call per mount, plus a
  // manual retry; a failure degrades to the honest note, never a
  // fabricated row. (The chart fetches the same endpoint for its own
  // rail, so a detail mount makes two identical markets calls — one
  // per section, not one per interval; the rate-limit budget is per
  // burst, and a mount is a single pair of calls.)
  const [marketStats, setMarketStats] = useState<
    CoinMarketStatsResult | 'loading' | null
  >(null);
  const [marketStatsAttempt, setMarketStatsAttempt] = useState(0);
  useEffect(() => {
    if (chartCoingeckoId === null) {
      setMarketStats(null);
      return;
    }
    let cancelled = false;
    setMarketStats('loading');
    void fetchCoinMarketStats(globalThis.fetch, chartCoingeckoId, {
      // Manual Retry/Refresh bypasses the host cooldown once.
      bypassCooldown: marketStatsAttempt > 0,
    }).then(
      (result) => {
        if (!cancelled) setMarketStats(result);
      },
    );
    return () => {
      cancelled = true;
    };
  }, [chartCoingeckoId, marketStatsAttempt]);

  // S4-01: the public explorer page for this token's contract. EVM
  // chains use the registry's historyExplorerBase with /token/
  // (verified 200 on eth.blockscout.com and explorer.optimism.io);
  // Solana uses Solscan and TRON uses Tronscan, the same hosts the
  // transaction detail already links to. TON has no verified
  // token-page pattern, so it gets no link. Devnet contracts are
  // testnet contracts — a mainnet explorer would 404 — so devnet
  // gets no link either.
  const tokenExplorer =
    tokenRecord !== undefined && !devnetEnabled
      ? chainId === 'sol'
        ? {
            label: 'Solscan',
            url: `https://solscan.io/token/${encodeURIComponent(tokenRecord.contract)}`,
          }
        : chainId === 'trx'
          ? {
              label: 'Tronscan',
              url: `https://tronscan.org/#/token/${encodeURIComponent(tokenRecord.contract)}`,
            }
          : config.historyExplorerBase !== undefined
            ? {
                label: `${config.displayName} explorer`,
                url: `${config.historyExplorerBase}/token/${encodeURIComponent(tokenRecord.contract)}`,
              }
            : null
      : null;
  // Deep Audit 3 (A-N3): the balance caps at 6 decimals, like the
  // list rows — the full 18-decimal figure wrapped mid-number on
  // phones. The exact value stays one hover/tap away in the title.
  const detailsBalance =
    effectiveBalance.status === 'loading'
      ? 'Loading…'
      : effectiveBalance.status === 'zero'
        ? `0 ${displaySymbol}`
        : effectiveBalance.status === 'available'
          ? formatListAmountWithSymbol(
              effectiveBalance.value ?? '0',
              displayDecimals,
              displaySymbol,
            )
          : 'Unavailable';
  const detailsBalanceFull =
    effectiveBalance.status === 'available'
      ? formatNativeWithSymbol(
          effectiveBalance.value ?? '0',
          displayDecimals,
          displaySymbol,
        )
      : undefined;
  // Lane 2: the hero shows what the holding is worth, from the same
  // live price feed as the rows (the same helpers, so the number can
  // never disagree with the list). Zero shows $0.00; a funded devnet
  // balance shows the per-unit price instead — test tokens are
  // valueless, as on the rows; a stale feed shows no fiat line at all,
  // and Details carries the state. The old hero showed the native
  // amount only, so the dollar value took a scroll to find.
  const heroFiatText: string | undefined = (() => {
    if (effectiveBalance.status === 'zero') return '$0.00';
    if (effectiveBalance.status !== 'available') return undefined;
    if (devnetEnabled) {
      return unitPrice.kind === 'fresh'
        ? `${unitPrice.text} per ${displaySymbol}`
        : undefined;
    }
    if (priceEntryForSource === undefined) return undefined;
    const fiat =
      tokenRecord !== undefined
        ? fiatValueForTokenBalance(
            effectiveBalance,
            tokenRecord.decimals,
            priceEntryForSource,
            Date.now(),
          )
        : fiatValueForBalance(
            chainId,
            effectiveBalance,
            priceEntryForSource,
            Date.now(),
          );
    return fiat.kind === 'fiat' ? fiat.text : undefined;
  })();

  // F5 (polish, D1): the first address of the wallet being viewed —
  // for the Details card's Address row, so copying it does not need
  // a scroll past history. (The vault-first rule it replaces lives in
  // the viewed-address computation above.)
  const firstAddress = viewedAddress;

  // Lane P2-C (F7/F8): the detail owns its actions — Send / Receive /
  // Swap for this asset, native or token. The links carry the asset
  // (?chain=&token=, ?from=&token=) so the flows land with it
  // pre-selected: Send on the amount form, Receive on the QR, Swap on
  // the From side. Swap is offered only when a provider covers the
  // chain (COMPARE_CHAINS); the rest show it disabled with the reason,
  // never a live button to a screen that cannot swap this asset.
  const assetTokenSlug =
    tokenRecord !== undefined ? tokenSlug(tokenRecord) : null;
  const tokenQuery =
    assetTokenSlug !== null ? `&token=${assetTokenSlug}` : '';
  const sendHref = `/send?chain=${chainId}${tokenQuery}`;
  const receiveHref = `/receive?chain=${chainId}${tokenQuery}`;
  const swapHref = `/swap?from=${chainId}${tokenQuery}`;
  // S6 (UI/UX next-phase): the per-asset payment-page entry point —
  // the create form lands with this asset pre-selected.
  const paymentHref = `/pay/create?chain=${chainId}${tokenQuery}`;
  // Price alerts (repo-survey follow-through, Lane 3): the detail is
  // the held-asset entry point — the link prefills the alerts screen
  // for this asset (native or token). Needs no wallet: alerts watch
  // public prices.
  const alertHref = `/alerts?asset=${priceAlertTargetParam(
    tokenRecord === undefined
      ? { kind: 'native', chain: chainId }
      : {
          kind: 'token',
          chain: chainId,
          contract: tokenRecord.contract,
          symbol: tokenRecord.symbol,
          name: tokenRecord.name,
        },
  )}`;
  const swapCovered = COMPARE_CHAINS.includes(chainId);
  // Iteration 29: balance-only chains (native balance verified,
  // history not connected, no send signing — the nine Cosmos
  // chains and XRP/Stellar/NEAR/Tezos/Algorand/Kaspa/
  // Filecoin/Polkadot) must say
  // so on the detail, and their Send and Payment page actions
  // are disabled with the reason instead of leading to screens
  // that cannot complete. EVM chains keep Send (signing wired)
  // even where history is not verified; BTC/TRX/TON/SOL send
  // signing is wired too.
  // Iteration 30: send wiring follows the signing chains, not
  // evmChainId alone — Filecoin carries FEVM chain id 314 but
  // its f1 address has no native send, so its Send action must
  // be disabled with the reason like the other balance-only
  // chains (it previously led to a screen that cannot send).
  const sendWired =
    config !== undefined && SIGNING_CHAINS.includes(chainId);
  const balanceOnly =
    !isToken
    && devnetEnabled !== true
    && config !== undefined
    && !sendWired
    && config.capabilities.balance.status === 'verified'
    && config.capabilities.history.status !== 'verified';
  const paymentPayable = isPayablePaymentChain(
    chainId,
    devnetEnabled === true,
  );
  // F5 (polish, D5): nothing to send — the viewed balance is exactly
  // zero. A dust balance is not disabled here: only the Send screen
  // knows the gas, so only it can say whether a dust send is
  // possible.
  const sendZeroReason =
    effectiveBalance.status === 'zero' ||
    (effectiveBalance.status === 'available' && effectiveBalance.value === '0')
      ? `Nothing to send — this wallet holds 0 ${displaySymbol}`
      : undefined;

  async function copyAddress(address: string) {
    setCopyStatus('');
    // Iter77: shared copy path with fallback (see dashboard).
    setCopyStatus(
      (await copyTextToClipboard(address))
        ? 'Address copied.'
        : 'Unable to copy the address. Please copy it manually.',
    );
  }

  function refreshAll() {
    setMarketStatsAttempt((attempt) => attempt + 1);
    // Deep-testing fixes (D-01): same race as the mount effect —
    // refreshChain clears addresses[chain] while it re-derives, and a
    // refreshBalances run in that window resolves the chain as
    // {unavailable, no-address} (force does not help: it only bypasses
    // the fresh-cache skip). Wait for the chain to settle first.
    void Promise.resolve(refreshChain(chainId)).then(() => {
      void Promise.resolve(refreshBalances({ force: true })).finally(() => {
        // F5 (polish, D1): the viewed wallet's history refreshes — the
        // watched view's direct fetch, not the vault's all-chain batch.
        if (needsWatchHistory) {
          if (isToken) {
            setTokenHistoryAttempt((attempt) => attempt + 1);
          } else {
            setWatchHistoryAttempt((attempt) => attempt + 1);
          }
        } else {
          // Lane 3C: forced — a manual refresh is an explicit ask.
          void refreshHistory({ force: true });
        }
      });
      if (isToken) {
        void refreshTokenBalances();
      }
    });
  }

  function handleRemoveToken(event: { detail: number }) {
    if (tokenRecord === undefined) return;
    // Iter75: a double-tap must not confirm the remove its
    // first tap armed (see double-tap).
    if (confirmRemove && isDoubleTap(event)) return;
    if (!confirmRemove) {
      setArmNote('');
      setConfirmRemove(true);
      return;
    }
    const result = removeCustomToken(tokenRecord.chain, tokenRecord.contract);
    setArmNote('');
    if (!result.ok) {
      setRemoveStatus(result.error ?? 'Could not remove this token. Please try again.');
      setConfirmRemove(false);
      return;
    }
    navigate('/assets');
  }

  return (
    <div className="space-y-6">
      <Link
        to="/assets"
        aria-label="Back to assets"
        className="flex h-11 w-11 items-center justify-center rounded-full text-panel-text hover:bg-panel-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ink"
      >
        <BawaIcon name="arrow-left" className="size-5" aria-hidden="true" />
      </Link>

      <div className="rounded-flat-lg border border-ink bg-paper p-4 desktop:flex desktop:gap-6">
        {/* D7 (fix-everything-remaining, Lane B): the desktop void —
            the hero card is 992px wide at 1280 with its content tucked
            top-left, so a desktop-only "At a glance" panel fills the
            right-hand column, mirroring the dashboard hero's panel
            (same width, divider and row treatment). Mobile is
            untouched: the panel is hidden below the desktop breakpoint
            and the left column keeps its stacked layout. */}
        <div className="min-w-0 flex-1 space-y-4">
        <div className="flex items-center gap-3">
          {/* Lane G: the real chain/token mark — the hand-drawn blob
              with the ticker text inside rendered as a crossed-out
              logo. The tile stays (flat since P3-B, 1px hairline). */}
          <span aria-hidden="true" className="inline-flex size-12 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-sun text-ink">
            {isToken && tokenRecord !== undefined ? (
              <TokenLogo
                symbol={displaySymbol}
                size={40}
                iconUrl={tokenRecord.iconUrl ?? null}
                allowSymbolLogo={isVerifiedToken(tokenRecord)}
              />
            ) : (
              <ChainLogo chain={chainId} size={40} />
            )}
          </span>
          <div>
            <h1 className="text-2xl font-bold leading-8 text-ink">
              {displayTitle}
            </h1>
            {displaySubtitle !== '' ? (
              <p className="text-base text-ink">{displaySubtitle}</p>
            ) : null}
          </div>
        </div>
        {/* F5 (polish, D1): the wallet selector — same pattern as the
            dashboard hero switcher (a plain select, visible "Wallet"
            label). It only appears when both wallets hold this chain.
            Switching updates ?wallet= in place, so the balance,
            address, history and actions below all follow the wallet
            being viewed. */}
        {showWalletSelector ? (
          <div className="flex flex-wrap items-center gap-2">
            <label htmlFor="detail-wallet" className="sr-only">
              Wallet
            </label>
            <select
              id="detail-wallet"
              value={viewedWalletValue}
              onChange={(event) => {
                const next = event.target.value;
                setSearchParams(
                  next === 'vault' ? {} : { wallet: next },
                  { replace: true },
                );
              }}
              className="min-w-0 flex-1 rounded-flat-sm border border-ink bg-paper px-2 py-2 text-base text-ink min-h-11"
            >
              <option value="vault">{`My wallet — Account ${(vaultAccount?.account ?? 0) + 1}`}</option>
              {firstWatchAddress !== undefined ? (
                <option value={`watch:${watchIdentity(firstWatchAddress)}`}>
                  {`${shortenAddress(firstWatchAddress)} — Watch-only`}
                </option>
              ) : null}
            </select>
          </div>
        ) : null}
        {/* F5 (polish, D1): the watched view names itself, like the
            dashboard hero's "Watching … — view-only, can't send."
            banner — the detail's Send/Swap are disabled in this view,
            and the banner says why before the user reaches them. */}
        {/* Iter19: with no wallet at all this page is a price view,
            not an empty wallet — say so above the zero hero, like
            every other route's "No wallet yet" gate. */}
        {noWallet && !viewingWatchOnly ? (
          <p className="flex flex-wrap items-center gap-2 text-sm font-medium text-ink">
            <span>No wallet yet — prices only. Nothing here is yours to send.</span>
            <Link to="/create-wallet" className="-mx-1 inline-flex min-h-11 items-center px-1 font-medium text-link underline underline-offset-4">
              Create a wallet
            </Link>
            <Link to="/import-wallet" className="-mx-1 inline-flex min-h-11 items-center px-1 font-medium text-link underline underline-offset-4">
              Import a wallet
            </Link>
          </p>
        ) : null}
        {viewingWatch && viewedWatchAddress !== undefined ? (
          <p className="flex items-center gap-2 text-sm font-medium text-ink">
            <span>{`Watching ${shortenAddress(viewedWatchAddress)} — view-only, can't send.`}</span>
          </p>
        ) : viewingWatchOnly && !hasWallet ? (
          // Deep Audit 2 (A-F4): the watched address has no address
          // on this chain — say so explicitly instead of showing a
          // normal-looking wallet page with a live Swap link.
          <p className="flex items-center gap-2 text-sm font-medium text-ink">
            <span>{`No ${config.displayName} address for this watched wallet.`}</span>
          </p>
        ) : null}
        {effectiveBalance.status === 'loading' ? (
          // UX-major Lane 2 (DESIGN-SYSTEM §1.7): loading is a skeleton
          // shaped like the hero number, never a spinner and never
          // blank. A plain placeholder div, NOT the shared Skeleton —
          // measured first-hand (probe): Skeleton drew a ~105 px
          // BawaLoading inside its box, so it overflowed at every
          // height used here (h-10 +59 px, h-20 +19 px, h-24 +3 px;
          // the "Loading…" label straddled the card edge on screen).
          // P0-6: the box alone is still wordless, so the line sits
          // under it in plain text — the shape stays, and the wait is
          // named ("Loading…"). The labelled Skeleton (compact
          // loader) is what the taller boxes below use now.
          <div role="status" className="space-y-2">
            <div
              aria-hidden="true"
              className="h-10 w-48 rounded-flat-lg border border-ink bg-paper"
            />
            <p className="text-sm text-panel-text-muted">Loading…</p>
          </div>
        ) : effectiveBalance.status === 'zero' ? (
          <>
            {/* break-words (Lane 2): a long native amount wraps inside
                the 390 px card instead of clipping past its edge. */}
            <p className="break-words text-4xl font-semibold leading-10 text-ink">
              {`0 ${displaySymbol}`}
            </p>
            <p className="text-base font-semibold text-ink">
              {heroFiatText}
            </p>
          </>
        ) : effectiveBalance.status === 'available' ? (
          <>
            <p className="break-words text-4xl font-semibold leading-10 text-panel-text" title={detailsBalanceFull}>
              {detailsBalance}
            </p>
            {heroFiatText !== undefined ? (
              <p className="text-base font-semibold text-panel-text">
                {heroFiatText}
              </p>
            ) : null}
          </>
        ) : (
          <>
            <p className="text-base font-semibold text-panel-text">{vaultState === 'locked' ? 'Locked' : 'Unavailable'}</p>
            <p className="text-sm text-panel-text-muted">
              {vaultState === 'locked'
                ? 'Your address and balance are hidden until you unlock.'
                : effectiveBalance.status === 'error'
                  ? 'Could not load.'
                  : 'No source for this network.'}
              {/* Watch-only display programme (audit F8): a
                  'no-address' reason is false when the address is
                  imported — the Details card below shows it — so it
                  never reads as "No address is available" here. It
                  is a load failure; Retry is the action. */}
              {vaultState !== 'locked' && effectiveBalance.reason === 'no-address' && hasWallet
                ? ' Address imported — load failure.'
                : vaultState !== 'locked' && effectiveBalance.reason
                  ? ` ${humanReasonMessage(effectiveBalance.reason, 'balance')}`
                  : ''}
            </p>
            <LockedOrRetry
              lockedMessage="Locked. Unlock to see balances."
              onRetry={() => void (isToken ? refreshTokenBalances({ force: true }) : refreshBalances({ force: true }))}
              hideRetry={effectiveBalance.reason === 'no-adapter'}
            />
          </>
        )}
        {/* Lane 4 (UX-major, data): the 24 h movement next to the
            holding, from the same live feed as the per-unit price.
            Omitted when the feed did not send one — never 0.00%.
            S2: the direction glyph (▲ up, ▼ down, none flat) — the
            same sign + number + colour + glyph rule S1 put on the
            asset rows. Aria-hidden: the +/- sign already says the
            direction to assistive tech. */}
        {change24hPct !== undefined ? (
          <p className="text-base text-ink">
            <span className={Math.round(Math.abs(change24hPct) * 100) === 0 ? undefined : change24hPct > 0 ? 'text-success' : 'text-error'}>
              {`24h ${formatChangePct(change24hPct)}`}
            </span>
            {change24hStale ? ' · Partial' : ''}
          </p>
        ) : null}
        {(effectiveBalance.status === 'available' || effectiveBalance.status === 'zero') && effectiveBalance.stale === true ? (
          <p className="text-sm text-panel-text-muted">
            May be out of date.
          </p>
        ) : null}
        {balanceOnly ? (
          <p className="text-sm text-panel-text-muted">
            Balance only — sending, history and payment pages are
            not connected for this chain yet.
          </p>
        ) : null}
        </div>
      </div>

      {/*
        Sticky actions (MetaMask's asset-sticky-actions.tsx): Send /
        Receive / Swap / Refresh stay pinned to the top of the viewport
        while the transactions and addresses below scroll, using the
        same translucent panel treatment as the app's sticky bottom nav.
        Lane P2-C (F7/F8): the detail owns its actions — Send, Receive
        and Swap for this asset, native or token (token sends exist:
        the old "No Send for tokens" guard was stale). The links carry
        the asset, so Send lands on the amount form with it
        pre-selected instead of back on Send step 1 (Chain) — the old
        shortcut cost 3 taps and saved nothing. Order and behaviour
        are unchanged otherwise — layout only.
      */}
      <div className="sticky top-0 z-10 -mx-2 flex flex-wrap gap-3 rounded-flat-lg border border-ink bg-paper px-2 py-2">
        {/* F5 (polish, D1/D5): Send and Swap are disabled for a
            watched wallet — a watch-only wallet can never sign
            (audit F15) — and Send is disabled when the viewed wallet
            holds exactly 0 of this asset, with the reason. Receive
            stays, since receiving into a watched address is the point
            of watching it. */}
        {viewingWatchOnly ? (
          <Button type="button" size="sm" disabled aria-label="Send — unavailable for watch-only wallets">
            Send
          </Button>
        ) : !sendWired && devnetEnabled !== true ? (
          <Button
            type="button"
            size="sm"
            disabled
            title={`Sending ${config.displayName} is not connected yet`}
            aria-label={`Send — sending ${config.displayName} is not connected yet`}
          >
            Send
          </Button>
        ) : sendZeroReason !== undefined ? (
          <Button type="button" size="sm" disabled aria-label={`Send — ${sendZeroReason}`}>
            Send
          </Button>
        ) : (
          <Button asChild size="sm">
            <Link
              to={sendHref}
              onClick={() => {
                setSelectedChain(chainId);
                recordLastUsedChain(chainId);
              }}
            >
              Send
            </Link>
          </Button>
        )}
        <Button asChild variant="secondary" size="sm">
          <Link
            to={receiveHref}
            onClick={() => {
              setSelectedChain(chainId);
              recordLastUsedChain(chainId);
            }}
          >
            Receive
          </Link>
        </Button>
        {paymentPayable ? (
          <Button asChild variant="secondary" size="sm">
            <Link
              to={paymentHref}
              onClick={() => {
                recordLastUsedChain(chainId);
              }}
            >
              Payment page
            </Link>
          </Button>
        ) : (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled
            title={`Payment pages cannot check ${config.displayName} yet`}
            aria-label={`Payment page — cannot check ${config.displayName} yet`}
          >
            Payment page
          </Button>
        )}
        {viewingWatchOnly ? (
          <Button type="button" variant="secondary" size="sm" disabled aria-label="Swap — unavailable for watch-only wallets">
            Swap
          </Button>
        ) : swapCovered ? (
          <Button asChild variant="secondary" size="sm">
            <Link
              to={swapHref}
              onClick={() => {
                recordLastUsedChain(chainId);
              }}
            >
              Swap
            </Link>
          </Button>
        ) : (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled
            title={`Swap doesn't cover ${config.displayName} yet`}
            aria-label={`Swap — doesn't cover ${config.displayName} yet`}
          >
            Swap
          </Button>
        )}
        {/*
          While locked there is no derived address in state, so refreshAll
          can only land back on unavailable/no-address — the same dead
          refetch the balance/history Retries already replace with Unlock.
        */}
        {vaultState === 'locked' ? (
          <Button asChild variant="secondary" size="sm">
            <Link to="/lock">Unlock</Link>
          </Button>
        ) : (
          <Button
            type="button"
            variant="secondary"
            disabled={state === 'loading'}
            onClick={refreshAll}
            size="sm"
          >
            Refresh
          </Button>
        )}
        <Button asChild variant="secondary" size="sm">
          <Link to={alertHref} aria-label="Set price alert">Alert</Link>
        </Button>
      </div>

      {/* Lane 4 (UX-major, data): the 7-day price chart, lazy-loaded
          (see the lazy import above) — real CoinGecko history only,
          with its honest empty/error states inside the component. */}
      {/* Lane 4 (UX-major, data): the fallback is a labelled Skeleton,
          not a wordless box — the old plain placeholder carried the
          wait in an sr-only span only. The label reads "Loading price
          chart…", never the bare "Loading…" the Lane F
          first-navigation regression test (app-routing.test.tsx)
          asserts never appears on the first render of this screen.
          The detail itself stays eager; only the chart area waits for
          its chunk. */}
      <Suspense
        fallback={
          <Skeleton className="h-[280px] w-full" label="Loading price chart…" />
        }
      >
        <PriceChart coingeckoId={chartCoingeckoId} label={displayTitle} />
      </Suspense>

      {/*
        S1 (single-column stacked): Details, Recent transactions,
        Derived addresses and the import source stack full-width, one
        below another, at every width - no right column. The sticky
        bar stays outside the stack, full-width above it, so its
        pinning behaviour is unchanged.
      */}
      <div className="space-y-8">
        <div className="space-y-6">
      {/*
        Details block, in MetaMask's market position (after the actions,
        before activity). The per-unit price comes from the same live
        price feed as the dashboard strip and the asset list; the
        other rows are the on-chain details the screen already had
        (balance, network).
      */}
      <section aria-labelledby="asset-details-heading" className="space-y-3">
        <h2 id="asset-details-heading" className="font-semibold">
          Details
        </h2>
        <Card>
          <CardContent className="pt-6">
            <dl className="space-y-2 text-base">
              <div className="flex items-center justify-between gap-3">
                <dt className="text-muted-foreground">Address</dt>
                <dd className="flex min-w-0 items-center justify-end gap-2">
                  {firstAddress !== undefined ? (
                    <>
                      <code className="min-w-0 truncate font-mono text-sm font-semibold">
                        {`${firstAddress.slice(0, 10)}…${firstAddress.slice(-8)}`}
                      </code>
                      <CopyButton value={firstAddress} label="Copy address" />
                    </>
                  ) : (
                    <span className="font-semibold">{vaultState === 'locked' ? 'Locked' : 'Not imported'}</span>
                  )}
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-muted-foreground">Price</dt>
                <dd className="text-right font-semibold">
                  {unitPrice.kind === 'fresh' ? (
                    <>
                      <span>{unitPrice.text}</span>
                      <span className="block text-sm font-normal text-muted-foreground">
                        {priceSource}
                      </span>
                    </>
                  ) : (
                    'Unavailable'
                  )}
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-muted-foreground">Network</dt>
                <dd className="font-semibold">{networkLabel}</dd>
              </div>
              {tokenRecord !== undefined && (
                <>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-muted-foreground">Contract</dt>
                    <dd className="flex min-w-0 items-center justify-end gap-2">
                      <span className="min-w-0 break-all font-mono text-sm font-semibold">
                        {tokenRecord.contract}
                      </span>
                      <CopyButton
                        value={tokenRecord.contract}
                        label="Copy contract address"
                      />
                    </dd>
                  </div>
                  {tokenExplorer !== null && (
                    <div className="flex items-center justify-end gap-3">
                      <dd className="font-semibold">
                        <a
                          href={tokenExplorer.url}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                        >
                          {`View on ${tokenExplorer.label}`}
                        {/* Iter65: a new-tab link did not say so. */}
                        <span className="sr-only"> (opens in a new tab)</span>
                        </a>
                      </dd>
                    </div>
                  )}
                </>
              )}
            </dl>
            {/* §5.3 (U2a): the Verified rule paragraph is gone with the
                mark itself — the detail shows the contract, not a
                verification verdict. The Add Token flow is where a
                token's verification is shown. */}
          </CardContent>
        </Card>
      </section>

      {/*
        S4-01: market data across ranges — the fields the chart's own
        rail does not show (it carries 24h high/low/volume/market-cap).
        Every row comes from the same /coins/markets call the chart
        uses; a field the provider did not send reads "Not available",
        never a zero. A token with no CoinGecko listing has no market
        data to show, and says so instead of borrowing another
        token's figures.
      */}
      <section aria-labelledby="market-data-heading" className="space-y-3">
        <h2 id="market-data-heading" className="font-semibold">
          Market
        </h2>
        {marketStats === null ? (
          <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
            No market data.
          </p>
        ) : marketStats === 'loading' ? (
          <Skeleton className="h-20 w-full" label="Loading market data…" />
        ) : marketStats.status === 'ok' ? (
          <Card>
            <CardContent className="pt-6">
              <dl className="space-y-2 text-base">
                <MarketChangeRow
                  label="7d"
                  pct={marketStats.stats.change7dPct}
                />
                <MarketChangeRow
                  label="30d"
                  pct={marketStats.stats.change30dPct}
                />
                <MarketChangeRow
                  label="1y"
                  pct={marketStats.stats.change1yPct}
                />
                <div className="flex items-center justify-between gap-3">
                  <dt className="text-muted-foreground" title="All-time high">ATH</dt>
                  <dd className="font-semibold">
                    {marketStats.stats.athUsd !== undefined
                      ? formatUnitPriceUsd(String(marketStats.stats.athUsd))
                      : 'Not available'}
                  </dd>
                </div>
                <div className="flex items-center justify-between gap-3">
                  <dt className="text-muted-foreground" title="All-time low">ATL</dt>
                  <dd className="font-semibold">
                    {marketStats.stats.atlUsd !== undefined
                      ? formatUnitPriceUsd(String(marketStats.stats.atlUsd))
                      : 'Not available'}
                  </dd>
                </div>
                <div className="flex items-center justify-between gap-3">
<dt className="text-muted-foreground">Supply</dt>
                  <dd className="font-semibold">
                    {marketStats.stats.circulatingSupply !== undefined &&
                    formatSupplyAmount(marketStats.stats.circulatingSupply) !== null
                      ? `${formatSupplyAmount(marketStats.stats.circulatingSupply)} ${displaySymbol}`
                      : 'Not available'}
                  </dd>
                </div>
                <div className="flex items-center justify-between gap-3">
                  <dt className="text-muted-foreground">Total supply</dt>
                  <dd className="font-semibold">
                    {marketStats.stats.totalSupply !== undefined &&
                    formatSupplyAmount(marketStats.stats.totalSupply) !== null
                      ? `${formatSupplyAmount(marketStats.stats.totalSupply)} ${displaySymbol}`
                      : 'Not available'}
                  </dd>
                </div>
              </dl>
              <p className="mt-3 text-sm text-muted-foreground">
                Source: CoinGecko
              </p>
            </CardContent>
          </Card>
        ) : marketStats.status === 'unavailable' ? (
          <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
            No market data.
          </p>
        ) : (
          <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
            <p className="text-base">
              {`Market figures unavailable — ${marketStatsErrorText(marketStats.reason)}`}
            </p>
            <Button
              type="button"
              variant="secondary"
              onClick={() =>
                setMarketStatsAttempt((attempt) => attempt + 1)
              }
            >
              Retry
            </Button>
          </div>
        )}
      </section>

      <section aria-labelledby="recent-transactions-heading" className="space-y-3">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h2 id="recent-transactions-heading" className="font-semibold">
            Activity
          </h2>
          <Link
            to={`/track?chain=${chain}`}
            className="inline-flex min-h-11 items-center text-base text-link underline underline-offset-4"
          >
            Track
          </Link>
        </div>
      {/*
        Watch-only display programme: the token route fetches the
        token's transfers (Etherscan tokentx via the adapter) and
        shows them like the native list. No address means no lookup —
        the honest note stays for that case — and a chain whose
        adapter has no token history says so instead of pretending
        the token never moved.
      */}
      {isToken ? (
        // L-3: tokenHistory === null means there is no address to look
        // the history up from (locked vault, no derived address yet) —
        // not "this token has never moved". Say so, with the Unlock
        // prompt when that is the reason.
        tokenHistory === null ? (
          tokenHistoryAddress === undefined ? (
            vaultState === 'locked' ? (
              <div className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-4">
                <p className="text-base text-ink">Locked. Unlock to see activity.</p>
                <Button type="button" variant="secondary" size="sm" asChild>
                  <Link to="/lock">Unlock</Link>
                </Button>
              </div>
            ) : (
              <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
No address yet.
              </p>
            )
          ) : (
            <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
              No history yet.
            </p>
          )
        ) : tokenHistory === 'loading' ? (
          <Skeleton className="h-20 w-full" label="Loading transactions…" />
        ) : tokenHistory.status === 'ok' ? (
          tokenHistory.data.length === 0 ? (
            <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
              No transactions yet.
            </p>
          ) : (
            <>
              <ul className="space-y-3">
                {tokenHistory.data.map((tx) => (
                  <TxRow key={txRowKey(tx)} tx={tx} chain={chainId} />
                ))}
              </ul>
              {/* Partials fix (2026-11-28): name the history source
                  under the list, as /track already does for its
                  lookup — and carry Routescan's free-plan "Powered by
                  Routescan.io APIs" mention when it answered. */}
              <p className="text-sm text-muted-foreground">
                {`Source: ${tokenHistory.source}`}
                {tokenHistory.source === 'routescan'
                  ? ' — Powered by Routescan.io APIs'
                  : ''}
              </p>
            </>
          )
        ) : (
          <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
            <p className="text-base">
              {tokenHistory.status === 'error'
                ? 'Could not load.'
                : 'History unavailable for this chain.'}
              {/* F5 (polish, D6): the raw reason ("HTTP 429") never
                  reaches the user — the same humanReasonMessage the
                  native history branch already uses, per the Lane G
                  rule that no screen renders a raw reason. */}
              {tokenHistory.reason
                ? ` ${humanReasonMessage(tokenHistory.reason, 'history')}`
                : ''}
            </p>
            <Button
              type="button"
              variant="secondary"
              onClick={() => setTokenHistoryAttempt((attempt) => attempt + 1)}
            >
              Retry
            </Button>
          </div>
        )
      ) : needsWatchHistory ? (
        // F5 (polish, D1): the watched wallet's native history — the
        // direct fetch above, for the viewed address. The context's
        // history is the vault's and must not render under a watched
        // balance. No "View all transactions" link here: /transactions
        // shows the vault's history, not this wallet's.
        // L-3: as with the token branch, null means no address to look
        // up from — not "this wallet has never moved".
        watchHistory === null ? (
          viewedAddress === undefined ? (
            vaultState === 'locked' ? (
              <div className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-4">
                <p className="text-base text-ink">Locked. Unlock to see activity.</p>
                <Button type="button" variant="secondary" size="sm" asChild>
                  <Link to="/lock">Unlock</Link>
                </Button>
              </div>
            ) : (
              <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
No address yet.
              </p>
            )
          ) : (
            <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
              No history yet.
            </p>
          )
        ) : watchHistory === 'loading' ? (
          <Skeleton className="h-20 w-full" label="Loading transactions…" />
        ) : watchHistory.status === 'ok' ? (
          watchHistory.data.length === 0 ? (
            <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
              No transactions yet.
            </p>
          ) : (
            <>
              <ul className="space-y-3">
                {watchHistory.data.map((tx) => (
                  <TxRow key={txRowKey(tx)} tx={tx} chain={chainId} />
                ))}
              </ul>
              {/* Partials fix (2026-11-28): name the history source
                  under the list, as the token branch does above. */}
              <p className="text-sm text-muted-foreground">
                {`Source: ${watchHistory.source}`}
                {watchHistory.source === 'routescan'
                  ? ' — Powered by Routescan.io APIs'
                  : ''}
              </p>
            </>
          )
        ) : (
          <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
            <p className="text-base">
              {watchHistory.status === 'error'
                ? 'Could not load.'
                : 'History unavailable for this chain.'}
              {watchHistory.reason
                ? ` ${humanReasonMessage(watchHistory.reason, 'history')}`
                : ''}
            </p>
            <Button
              type="button"
              variant="secondary"
              onClick={() => setWatchHistoryAttempt((attempt) => attempt + 1)}
            >
              Retry
            </Button>
          </div>
        )
      ) : chainHistory.status === 'loading' && recentTxs.length === 0 ? (
          // P0-6: the history wait was a wordless bordered box. The
          // labelled Skeleton names it inside the box.
          <Skeleton className="h-20 w-full" label="Loading transactions…" />
        ) : showHistoryList ? (
          <>
            {chainHistory.status === 'loading' ? (
              <p className="text-sm text-muted-foreground">Loading transactions…</p>
            ) : null}
            <ul className="space-y-3">
              {recentTxs.map((tx) => (
                <TxRow key={txRowKey(tx)} tx={tx} chain={chainId} />
              ))}
            </ul>
            <Link
              to="/transactions"
              className="inline-block text-base text-link underline underline-offset-4"
            >
              View all
            </Link>
          </>
        ) : chainHistory.status === 'empty' ? (
          // Genuinely empty: the fetch succeeded and the chain has no
          // known transactions. 1B-F27: a failed fetch (error /
          // unavailable) with no cached txs must NOT read as this —
          // it falls through to the error box below, with its Retry
          // (or the Unlock prompt while locked). The old comment
          // claimed a failed fetch "is not an error the user can act
          // on" — but Retry re-runs the fetch, so it is.
          <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
            No transactions yet.
          </p>
        ) : (
          <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
            <p className="text-base">
              {vaultState === 'locked'
                ? 'History is hidden while the wallet is locked.'
                : chainHistory.status === 'error'
                  ? 'Could not load.'
                  : 'History unavailable for this chain.'}
              {vaultState !== 'locked' && chainHistory.reason ? ` ${humanReasonMessage(chainHistory.reason, 'history')}` : ''}
            </p>
            <LockedOrRetry
              lockedMessage="Locked. Unlock to see activity."
              onRetry={() => void refreshHistory({ force: true })}
            />
          </div>
        )}
      </section>

        </div>
        <div className="space-y-6">
      <section aria-labelledby="derived-addresses-heading" className="space-y-3">
        <h2 id="derived-addresses-heading" className="font-semibold">
          {/* F5 (polish, D1): the header names the wallet being
              viewed — "Watched address" for a watched view, never
              the old "Index 0" jargon (see the row labels below). */}
          {chain === 'ton'
            ? 'Imported address'
            : viewingWatch
              ? 'Watched address'
              : 'Addresses'}
        </h2>
        {hasWallet ? (
          // F5 (polish, D1): the section lists the viewed wallet's
          // addresses only — the vault's when the vault is viewed,
          // the watched address when the watch is viewed. Before this
          // it always listed both, so a watched view showed the
          // vault's address above the watched one with no balance
          // anywhere.
          viewingWatch ? (
            <ul className="space-y-3">
              <DerivedAddressItems addresses={addresses[chainId]} copyAddress={copyAddress} />
            </ul>
          ) : (
          <ul className="space-y-3">
            {vaultList.map((address) => (
              <li key={`vault:${address}`} className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-3">
                {/* F5 (polish, D4): same two-line split as the
                    watch rows — a vault address wrapped mid-string
                    the same way. */}
                <SplitAddress address={address} />
                <Button
                  type="button"
                  variant="secondary"
                  aria-label="Copy vault address"
                  onClick={() => void copyAddress(address)}
                >
                  Copy
                </Button>
              </li>
            ))}
          </ul>
          )
        ) : state === 'loading' ? (
          // P0-6: the addresses wait was a wordless bordered box. The
          // labelled Skeleton names it inside the box.
          <Skeleton className="h-20 w-full" label="Loading addresses…" />
        ) : state === 'empty' && vaultState !== 'locked' ? (
          <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
            <p>No wallet for this chain</p>
            <Button asChild variant="secondary" size="md">
              <Link to="/import-wallet">Import wallet</Link>
            </Button>
          </div>
        ) : state === 'error' ? (
          <Alert variant="destructive">
            <AlertDescription>
              {errors[chainId] ?? 'Could not load addresses.'}
            </AlertDescription>
          </Alert>
        ) : (
          // L-25: the old fall-through rendered DerivedAddressItems
          // with whatever addresses[chainId] held and no message — a
          // locked vault clears the vault addresses (lockVault), so
          // the section showed a wordless empty list. An empty list
          // now names its state instead; a non-empty list still
          // renders (stale data is still data).
          (() => {
            const derived = addresses[chainId] ?? [];
            if (derived.length > 0) {
              return (
                <ul className="space-y-3">
                  <DerivedAddressItems addresses={derived} copyAddress={copyAddress} />
                </ul>
              );
            }
            if (vaultState === 'locked' || state === 'locked') {
              return (
                <div className="flex flex-wrap items-center gap-3 rounded-flat-lg border border-ink bg-paper p-4">
                  <p className="text-base text-ink">Locked. Unlock to see addresses.</p>
                  <Button type="button" variant="secondary" size="sm" asChild>
                    <Link to="/lock">Unlock</Link>
                  </Button>
                </div>
              );
            }
            if (state === 'gate-failed') {
              return (
                <Alert variant="destructive">
                  <AlertDescription>
                    {errors[chainId] ?? 'Could not load addresses.'}
                  </AlertDescription>
                </Alert>
              );
            }
            if (state === 'stale') {
              return (
                <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
                  <p>Addresses may be out of date.</p>
                  <Button type="button" variant="secondary" onClick={() => void refreshChain(chainId)}>
                    Retry
                  </Button>
                </div>
              );
            }
            return (
              <p className="rounded-flat-lg border border-ink bg-paper p-4 text-sm text-muted-foreground">
                No addresses for this chain.
              </p>
            );
          })()
        )}
        <p role="status" className="text-sm text-muted-foreground">{copyStatus}</p>
      </section>

      {/*
        Import source + Derivation, last: the xpub / vault address
        behind the addresses above, with the path. Lane X #56 deleted
        the import-source card on the premise it duplicated the
        address shown above — it did not: the xpub is shown nowhere
        else, so with several imports there was no way to tell which
        xpub a chain's addresses came from (T1-12). The row is
        restored here, inside the disclosure, truncated like before.
      */}
      <details className="rounded-flat-lg border border-ink bg-paper">
        <summary className="flex min-h-11 cursor-pointer items-center px-4 py-3 text-base font-semibold text-ink">Source &amp; derivation</summary>
        <div className="px-4 pb-4">
          <dl className="space-y-4">
            <div>
              {/* F5 (polish, D1): the import source follows the viewed
                  wallet — the watched xpub in a watched view, the
                  vault address in the vault view. Showing the watch
                  xpub under a vault view would name the wrong source
                  for the vault's addresses. */}
              <dt className="text-sm text-muted-foreground">{viewingWatch && xpub ? (chain === 'ton' ? 'Imported TON address' : 'Imported xpub') : hasVaultAddress ? 'Wallet address' : (chain === 'ton' ? 'Imported TON address' : 'Imported xpub')}</dt>
              <dd className="break-all font-mono text-sm">
                {viewingWatch && xpub
                  ? `${xpub.slice(0, 12)}…${xpub.slice(-8)}`
                  : hasVaultAddress && firstVaultAddress !== undefined
                    ? `${firstVaultAddress.slice(0, 12)}…${firstVaultAddress.slice(-8)}`
                    : vaultState === 'locked'
                      ? 'Locked'
                      : 'Not imported'}
              </dd>
            </div>
            <div>
              <dt className="text-sm text-muted-foreground">Derivation</dt>
              <dd className="break-all text-base">
                {chain === 'ton' ? (
                  'One address for this wallet on TON.'
                ) : (
                  // The three documented templates first; every other
                  // chain falls back to its registry path (account 0,
                  // index 0) so the row is never blank.
                  <code>
                    {(DERIVATION_PATHS as Partial<Record<ChainId, string>>)[chainId]
                      ?? config.pathFor(0, 0)}
                  </code>
                )}
              </dd>
            </div>
          </dl>
        </div>
      </details>
        </div>
      </div>

      {/* Lane C §6b fix: a user-added token can be removed from here.
          Two taps (address-book pattern) so a stray tap never deletes. After removal the
          screen navigates to /assets: the token no longer exists, so
          staying here would show "Unknown token". */}
      {isCustomToken && tokenRecord !== undefined ? (
        <section aria-label="Remove token" className="space-y-3">
          <div className="space-y-3 rounded-flat-lg border border-ink bg-paper p-4">
            <p className="text-sm text-muted-foreground">
              You can add it again later.
            </p>
            <span className="flex flex-wrap gap-2">
              <Button
                type="button"
                id="asset-remove-token"
                variant={confirmRemove ? 'destructive' : 'secondary'}
                onClick={handleRemoveToken}
              >
                {confirmRemove ? 'Tap again to remove' : 'Remove token'}
              </Button>
              {confirmRemove && (
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => {
                    setConfirmRemove(false);
                    setArmNote('Remove token cancelled.');
                    // Iter15: Keep unmounts; return focus.
                    document.getElementById('asset-remove-token')?.focus();
                  }}
                >
                  Keep
                </Button>
              )}
              {/* Launch-loop-again iter15: announce the armed remove. */}
              <span role="status" className="sr-only">
                {confirmRemove
                  ? 'Remove token armed. Tap again to remove, or Keep to cancel.'
                  : armNote}
              </span>
            </span>
            {removeStatus !== '' ? (
              <p role="status" className="text-sm text-muted-foreground">{removeStatus}</p>
            ) : null}
          </div>
        </section>
      ) : null}
    </div>
  );
}

// §5.8 (U2a): GroupedAssetDetailScreen — the detail view for one
// token held on several chains, reached as /assets/token/:symbol
// (the existing /assets/:chain/:token route with chain='token', so no
// app.tsx change). The per-chain breakdown lives here: All + one chip
// per chain, and one card per chain with that chain's balance, fiat
// value, contract (copyable) and a link to the single-chain detail.
// Amounts are exact BigInt sums (formatSummedAmount); a chain whose
// balance could not be loaded is named, never silently folded into
// the total. No wallet selector here — the selector lives on the
// single-chain detail — and no price alerts or Swap; those live there
// too.
function GroupedAssetDetailScreen({ symbol }: { symbol: string }) {
  const {
    balances, tokenBalances, watchBalances, watchTokenBalances,
    customTokens, enabledChains, vaultState, vaultAddresses, addresses,
    refreshBalances, refreshTokenBalances, hydrating, devnetEnabled,
  } = useWallet();
  // Deep Audit 3 (A-N1): the grouped detail used to read the price
  // hooks' state without ever refreshing them — its prices came only
  // from cache, so a cold deep link read "Value unavailable" until a
  // reload. Same wiring as the single detail: auto-fetch on mount,
  // then ~60 s refreshes.
  const { state: nativePricesState, refresh: refreshNativePrices } = usePrices();
  usePriceFeedAutoRefresh(nativePricesState.status, refreshNativePrices);
  // Token-sort programme: the chain cards are live too — a chain that
  // receives tokens updates its card within the ~45 s poll (or at
  // once on the manual refresh below), like the asset list. Without this
  // the cards only refreshed on navigation or a manual retry.
  useLiveBalances();
  // Lane C (E-03): whether the manual balance refresh below is
  // running — the button disables while it runs.
  const [refreshingBalances, setRefreshingBalances] = useState(false);
  const [searchParams] = useSearchParams();
  const [chainFilter, setChainFilter] = useState<string | null>(null);
  // Token-sort programme: click-to-sort by amount — the Balance
  // figure on a chain card toggles amount-descending order (the
  // chain with the highest amount first). It is state, so a balance
  // refresh re-sorts in the same mode instead of resetting the
  // choice — a chain that just received tokens and now holds the
  // most rises to the top on the next render.
  const [amountSort, setAmountSort] = useState(false);

  const canonical = canonicalTokenSymbol(symbol);
  const walletParam = searchParams.get('wallet');
  const watchAddress =
    walletParam !== null &&
    walletParam.length <= 512 &&
    walletParam.startsWith('watch:')
      ? walletParam.slice('watch:'.length)
      : undefined;

  // Deep-testing fixes (D-02): the chains the list shows (same rule
  // as AssetRows): balance-capable chains, filtered by the Networks
  // toggle when set — plus, in the watch-only-only state, a chain the
  // watched wallet is funded on even when it is not enabled. The
  // dashboard and hero count those holdings, so the token page must
  // too, or the totals disagree (ETH 10.045977 vs 9.38584 in the live
  // audit — Zora, a top-5 chain, was missing here). The funded rule
  // is the AssetRows one (watchOnlyOnlyFundedChains), read from the
  // same balance maps the members below use.
  const watchOnlyOnly =
    devnetEnabled !== true &&
    vaultState === 'no-vault' &&
    Object.values(addresses ?? {}).some((list) => (list?.length ?? 0) > 0);
  const watchOnlyOnlyFunded = useMemo(
    () =>
      new Set(
        watchOnlyOnlyFundedChains(
          watchOnlyOnly,
          watchAddress !== undefined ? watchBalances : balances,
          watchAddress !== undefined ? watchTokenBalances : tokenBalances,
          [...DEFAULT_TOKENS, ...(customTokens ?? [])],
        ),
      ),
    [watchOnlyOnly, watchAddress, watchBalances, balances, watchTokenBalances, tokenBalances, customTokens],
  );
  const chains = useMemo(
    () => availableFor('balance').filter(
      (chain) =>
        enabledChains === undefined ||
        enabledChains.includes(chain) ||
        watchOnlyOnlyFunded.has(chain),
    ),
    [enabledChains, watchOnlyOnlyFunded],
  );
  // Token members keep the AssetRows token rule (enabled-only): the
  // dashboard's token rows are enabled-only too, so a token on a
  // funded-but-disabled chain joins neither surface — only the native
  // member (the chain's own asset) joins through the widened list.
  const tokenChains = useMemo(
    () => availableFor('balance').filter(
      (chain) => enabledChains === undefined || enabledChains.includes(chain),
    ),
    [enabledChains],
  );
  // The member token records: defaults + custom, on a listed chain,
  // canonicalising to this symbol. The price feed is fed exactly
  // these records (useTokenPrices takes its token list as an argument).
  const memberRecords = useMemo(
    () => [...DEFAULT_TOKENS, ...(customTokens ?? [])].filter(
      (record) => tokenChains.includes(record.chain) && canonicalTokenSymbol(record.symbol) === canonical,
    ),
    [customTokens, tokenChains, canonical],
  );
  const { state: tokenPricesState, refresh: refreshTokenPrices } = useTokenPrices(memberRecords);
  // Same as the single detail: the token feed auto-fetches on mount
  // (idle → loading) — see the native feed above. Deep Audit 3 (A-N1).
  useEffect(() => {
    if (tokenPricesState.status !== 'idle') return;
    refreshTokenPrices();
  }, [tokenPricesState.status, refreshTokenPrices]);

  // Lane C (E-03): the manual refresh. The grouped detail's only
  // Refresh used to be the price chart's — it re-fetched the chart
  // (CoinGecko market_chart + Coinbase candles) and 0 balance RPCs,
  // so a received token waited for the 45 s poll. This handler
  // re-reads balances and token balances (forced, like the
  // dashboard's reload icon) plus both price feeds, and the button
  // below disables while it runs.
  async function refreshGroupedBalances(): Promise<void> {
    if (refreshingBalances) return;
    setRefreshingBalances(true);
    try {
      await Promise.allSettled([
        refreshBalances !== undefined
          ? refreshBalances({ force: true })
          : Promise.resolve(),
        refreshTokenBalances !== undefined
          ? refreshTokenBalances({ force: true })
          : Promise.resolve(),
        refreshNativePrices(),
        refreshTokenPrices(),
      ]);
    } finally {
      setRefreshingBalances(false);
    }
  }

  // Deep Audit 3 (A-N1): a price feed that has not settled yet is
  // loading, not missing — while either feed is idle/loading, a value
  // that cannot be computed reads "Loading…", never the
  // final-sounding "Value unavailable".
  const pricesLoading =
    nativePricesState.status !== 'ready' || tokenPricesState.status !== 'ready';

  // Mount-adjacent refresh (the single detail does the same on its
  // mount): a direct deep link here must not show stale or missing
  // balances just because no list screen ran first.
  useEffect(() => {
    if (hydrating) return;
    if (refreshBalances !== undefined) void refreshBalances();
    if (refreshTokenBalances !== undefined) void refreshTokenBalances();
  }, [hydrating, refreshBalances, refreshTokenBalances]);

  // Lane G, same rule as the rows and the single detail: a balance
  // that can never be fetched renders as zero — no vault and no
  // address for the chain. A locked vault keeps its unavailable
  // state, never a zero that would hide real funds. Watch members
  // never take this branch: a watched address is a real fetch.
  const noWalletState = (state: BalanceState, chain: ChainId): BalanceState => {
    if (vaultState !== 'no-vault') return state;
    const hasAddress = (vaultAddresses?.[chain] ?? []).length > 0
      || (addresses?.[chain] ?? []).length > 0;
    if (hasAddress) return state;
    if (state.status === 'loading') return { status: 'zero', value: '0' };
    if (
      (state.status === 'unavailable' || state.status === 'error')
      && (state.reason === 'no-address' || state.reason === 'devnet-no-tokens')
    ) {
      return { status: 'zero', value: '0' };
    }
    return state;
  };

  const members = useMemo(() => {
    // Native members: listed chains whose native asset canonicalises
    // to this symbol (ETH on Ethereum, OP, Arbitrum, Base, Starknet,
    // … — the same fold the list applies to native rows).
    const nativeMembers = chains
      .filter((chain) => canonicalTokenSymbol(chainConfig(chain).symbol) === canonical)
      .map((chain) => {
        const raw = (watchAddress !== undefined ? watchBalances : balances)[chain]
          ?? { status: 'loading' as const };
        return {
          chain,
          symbol: chainConfig(chain).symbol,
          name: chainConfig(chain).displayName,
          decimals: CHAIN_DECIMALS[chain],
          contract: null as string | null,
          state: watchAddress !== undefined ? raw : noWalletState(raw, chain),
          isNative: true as const,
        };
      });
    const tokenMembers = memberRecords.map((record) => {
      const key = tokenKeyOf(record);
      const raw = (watchAddress !== undefined ? watchTokenBalances : tokenBalances)?.[key]
        ?? { status: 'loading' as const };
      return {
        chain: record.chain as ChainId,
        symbol: record.symbol,
        name: record.name,
        decimals: record.decimals,
        contract: record.contract as string | null,
        state: watchAddress !== undefined ? raw : noWalletState(raw, record.chain as ChainId),
        isNative: false as const,
      };
    });
    return [...nativeMembers, ...tokenMembers];
    // noWalletState closes over vaultState/vaultAddresses/addresses;
  }, [balances, tokenBalances, watchBalances, watchTokenBalances, chains, memberRecords, canonical, watchAddress, vaultState, vaultAddresses, addresses]);

  // The summed amount: exact BigInt at the largest member decimals
  // (formatSummedAmount). Only members with a value count — a
  // loading or failed member is named below, never counted as zero.
  const totalAmount = formatSummedAmount(
    members
      .filter((member) => member.state.value !== undefined)
      .map((member) => ({
        baseUnits: member.state.value as string,
        decimals: member.decimals,
      })),
    canonical,
  );

  // The total fiat value: exact minor-unit sums, native members via
  // the native price entries, token members via the token price
  // entries. A member with no fresh price is left out — the total is
  // a sum of what is priced, never a guess. Deep Audit 3 (A-N1): the
  // total also reports whether every member is a genuine zero — 0 x
  // any price is $0.00, so an all-zero group totals $0.00 instead of
  // "Value unavailable". Deep Audit 4 (A-N4): the total also reports
  // whether every member's fiat has SETTLED — the same rule
  // memberValueText applies per row. A member is unsettled while its
  // balance still loads, or while its price has not arrived yet (a
  // price kind other than fiat/zero while the feeds are still
  // loading); a member that settled without a price is unpriced, not
  // unsettled — the sum then excludes it and is partial, never
  // final-sounding.
  const pricedTotal = useMemo(() => {
    let total: number | null = null;
    let allZero = members.length > 0;
    let anyUnsettled = false;
    let anyUnpriced = false;
    for (const member of members) {
      const result = member.isNative
        ? fiatValueForBalance(
            member.chain,
            member.state,
            nativePricesState.entries[member.chain],
            Date.now(),
          )
        : member.contract !== null
          ? fiatValueForTokenBalance(
              member.state,
              member.decimals,
              tokenPricesState.entries[tokenKeyOf({
                chain: member.chain,
                contract: member.contract,
                symbol: member.symbol,
                name: member.name,
                decimals: member.decimals,
              } as TokenRecord)],
              Date.now(),
            )
          : { kind: 'unavailable' as const };
      if (result.kind === 'fiat') {
        total = (total ?? 0) + result.minorUnits;
      } else if (result.kind === 'zero') {
        // A genuine zero contributes $0.00; settled.
      } else if (result.kind === 'balance-unavailable') {
        if (member.state.status === 'loading') anyUnsettled = true;
        else anyUnpriced = true;
      } else if (pricesLoading) {
        anyUnsettled = true;
      } else {
        anyUnpriced = true;
      }
      if (result.kind !== 'zero') allZero = false;
    }
    return { minorUnits: total, allZero, anyUnsettled, anyUnpriced };
  }, [members, nativePricesState, tokenPricesState, pricesLoading]);

  // Deep Audit 3 (A-N1): a member balance still loading means the
  // total is not decidable yet either — it reads as loading, not as
  // a final "Value unavailable".
  const anyMemberBalanceLoading = members.some(
    (member) => member.state.status === 'loading',
  );

  const failedMembers = members.filter(
    (member) => member.state.status === 'unavailable' || member.state.status === 'error',
  );

  // The display name is the most frequent token member's name — the
  // eth member's title first when one is present. Native-only
  // groups (ETH/BNB with no token member) take the native chain's
  // name — the symbol alone read as a duplicated heading
  // ("ETH" over "ETH", iteration 7).
  const displayName = (() => {
    const ethMember = memberRecords.find((record) => record.symbol.toUpperCase() === 'ETH');
    if (ethMember !== undefined) return ethMember.name;
    const nativeMember = members.find((member) => member.isNative);
    if (memberRecords.length === 0 && nativeMember !== undefined) {
      return nativeMember.name;
    }
    const counts = new Map<string, number>();
    for (const record of memberRecords) {
      counts.set(record.name, (counts.get(record.name) ?? 0) + 1);
    }
    let best = canonical;
    let bestCount = 0;
    for (const [name, count] of counts) {
      if (count > bestCount) {
        best = name;
        bestCount = count;
      }
    }
    return best;
  })();
  const primaryRecord = memberRecords.find((record) => isDefaultToken(record))
    ?? memberRecords[0];

  // Deep Audit 2 (A UG-1): the grouped detail had no price chart
  // while the single detail does. The chart's CoinGecko id is the
  // first token member's id, or the native chain's PRICE_IDS id
  // when the group is native-only. No id means no chart data, and
  // the chart says so honestly (same as the single detail).
  const groupedChartCoingeckoId = (() => {
    const tokenId = memberRecords.find(
      (record) => record.coingeckoId !== null,
    )?.coingeckoId;
    if (tokenId !== undefined) return tokenId;
    const nativeMember = members.find((member) => member.isNative);
    if (nativeMember === undefined) return null;
    return PRICE_IDS[nativeMember.chain] ?? null;
  })();

  if (members.length === 0) {
    return (
      <div className="space-y-4 px-4 py-8">
        <h1 className="text-2xl font-bold leading-8 text-ink">{canonical}</h1>
        <p className="text-base text-muted-foreground">
          This token is not in the wallet — the link may be out of date,
          or the token may have been removed.
        </p>
        <div className="flex flex-wrap gap-4">
          <Link
            to="/assets"
            className="text-base font-medium text-link underline underline-offset-4"
          >
            Back to Assets
          </Link>
          <Link
            to="/"
            className="text-base font-medium text-link underline underline-offset-4"
          >
            Back to dashboard
          </Link>
        </div>
      </div>
    );
  }

  const chainsHeld = Array.from(new Set(members.map((member) => member.chain)));
  // Token-sort programme: the chain cards in amount-descending order
  // when the toggle is on — the chain with the highest amount first.
  // The comparison is on the exact numeric amount
  // (compareSummedAmounts: BigInt, decimals-normalised), never on
  // the formatted string, so BSC USDT at 18 decimals still compares
  // truly against the 6-decimal chains. Zero-amount chains go last;
  // chains with no amount yet (loading, failed) settle after them,
  // in chain order. Stable: the original index breaks every tie, so
  // equal amounts never shuffle — and a balance refresh keeps the
  // same mode (amountSort is state), so a chain that just received
  // tokens rises to the top without resetting the user's choice.
  const shownMembers = useMemo(() => {
    const filtered =
      chainFilter === null
        ? members
        : members.filter((member) => member.chain === chainFilter);
    if (!amountSort) return filtered;
    return [...filtered]
      .map((member, index) => ({ member, index }))
      .sort((a, b) => {
        const aHas = a.member.state.value !== undefined;
        const bHas = b.member.state.value !== undefined;
        if (aHas !== bHas) return aHas ? -1 : 1;
        if (aHas && bHas) {
          const diff = compareSummedAmounts(
            [
              {
                baseUnits: b.member.state.value as string,
                decimals: b.member.decimals,
              },
            ],
            [
              {
                baseUnits: a.member.state.value as string,
                decimals: a.member.decimals,
              },
            ],
          );
          if (diff !== 0) return diff;
        }
        return a.index - b.index;
      })
      .map(({ member }) => member);
  }, [members, chainFilter, amountSort]);

  // Deep Audit 3 (A-N1): "Value unavailable" is reserved for a value
  // that genuinely cannot be computed (price missing, balance
  // failed). A zero balance is $0.00 whatever the feed says, and a
  // price that has not arrived yet reads as loading.
  const memberValueText = (fiat: FiatValueResult, state: BalanceState): string => {
    if (fiat.kind === 'fiat') return fiat.text;
    if (fiat.kind === 'zero') return '$0.00';
    if (fiat.kind === 'balance-unavailable') {
      return state.status === 'loading' ? 'Loading…' : 'Value unavailable';
    }
    return pricesLoading ? 'Loading…' : 'Value unavailable';
  };

  return (
    <div className="space-y-6">
      <Link
        to="/assets"
        aria-label="Back to assets"
        className="flex h-11 w-11 items-center justify-center rounded-full text-panel-text hover:bg-panel-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ink"
      >
        <BawaIcon name="arrow-left" className="size-5" aria-hidden="true" />
      </Link>

      <div className="flex items-center gap-3">
        <span aria-hidden="true" className="inline-flex size-12 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-sun text-ink">
          <TokenLogo
            symbol={canonical}
            size={40}
            iconUrl={primaryRecord?.iconUrl ?? null}
            allowSymbolLogo={(primaryRecord !== undefined && isVerifiedToken(primaryRecord)) || members.some((member) => member.isNative)}
          />
        </span>
        <div>
          <h1 className="text-2xl font-bold leading-8 text-ink">{canonical}</h1>
          <p className="text-base text-ink">{displayName}</p>
        </div>
      </div>

      <Card>
        <CardContent className="space-y-1">
          <p className="text-2xl font-bold text-ink">{totalAmount}</p>
          <p className="text-base text-ink">
            {/* Deep Audit 2 (E-F12): the total read "$12538.07" with
                no thousands separator while every card on the screen
                groups theirs. Deep Audit 3 (A-N1): an all-zero group
                totals $0.00, and a total that cannot be computed yet
                reads as loading — "Value unavailable" is reserved for
                a value that genuinely cannot be computed. Deep Audit
                4 (A-N4): while any member's fiat is still unsettled
                the card holds on "Loading…" — a sum of only the
                priced members is partial, and a partial sum must
                never present as the final total. */}
            {pricedTotal.anyUnsettled
              ? 'Loading…'
              : pricedTotal.minorUnits !== null &&
                  Number.isSafeInteger(pricedTotal.minorUnits) &&
                  pricedTotal.minorUnits >= 0
                ? // Iter61: exact minor units through the money
                  // formatter, never a float division beside it.
                  formatFiatUSD(pricedTotal.minorUnits)
                : pricedTotal.allZero
                  ? '$0.00'
                  : anyMemberBalanceLoading || pricesLoading
                    ? 'Loading…'
                    : 'Value unavailable'}
          </p>
          {/* Deep Audit 4 (A-N4): once every member has settled, a
              sum that excludes an unpriced member is partial — the
              dashboard's Partial badge says so, next to the figure.
              (A failed balance is named in the note below as well;
              an unpriced-but-loaded member has no other marker.) */}
          {!pricedTotal.anyUnsettled &&
          pricedTotal.minorUnits !== null &&
          pricedTotal.anyUnpriced ? (
            <p className="pt-1">
              <Badge size="sm" variant="secondary">
                Partial
              </Badge>
            </p>
          ) : null}
          {failedMembers.length > 0 ? (
            <p className="text-sm text-muted-foreground">
              {`· ${failedMembers.length} balance${failedMembers.length === 1 ? '' : 's'} unavailable — ${failedMembers.map((member) => chainConfig(member.chain).displayName).join(', ')} not included.`}
            </p>
          ) : null}
        </CardContent>
      </Card>

      {/* Lane C (E-03): the balance refresh — the chart below has
          its own Refresh, which only re-fetches the chart. This one
          re-reads the chain balances above, so a received token
          shows at once instead of waiting for the ~45 s poll. */}
      <div>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          disabled={refreshingBalances}
          onClick={() => void refreshGroupedBalances()}
        >
          {refreshingBalances ? 'Loading…' : 'Refresh'}
        </Button>
      </div>

      {/* Deep Audit 2 (A UG-1): the 7-day price chart, lazy-loaded
          like the single detail's — the grouped detail had none. */}
      <Suspense
        fallback={
          <Skeleton className="h-[280px] w-full" label="Loading price chart…" />
        }
      >
        <PriceChart coingeckoId={groupedChartCoingeckoId} label={displayName} />
      </Suspense>

      {/* The chain filter: All, then one chip per chain the token is
          held on. The per-chain cards below are the breakdown.
          Deep Audit 2 (E-F13): inactive chips use the filter variant
          — the secondary sun hover read as a second selected filter
          next to the coral active chip. */}
      <div role="group" aria-label="Filter by chain" className="flex flex-wrap gap-2">
        <Button
          type="button"
          size="sm"
          variant={chainFilter === null ? 'primary' : 'filter'}
          aria-pressed={chainFilter === null}
          onClick={() => setChainFilter(null)}
        >
          All
        </Button>
        {chainsHeld.map((chainId) => (
          <Button
            key={chainId}
            type="button"
            size="sm"
            variant={chainFilter === chainId ? 'primary' : 'filter'}
            aria-pressed={chainFilter === chainId}
            onClick={() => setChainFilter(chainId)}
          >
            {chainConfig(chainId).displayName}
          </Button>
        ))}
      </div>

      <ul className="space-y-4">
        {shownMembers.map((member) => {
          const key = member.isNative
            ? `${member.chain}:native`
            : tokenKeyOf({
                chain: member.chain,
                contract: member.contract as string,
                symbol: member.symbol,
                name: member.name,
                decimals: member.decimals,
              } as TokenRecord);
          const fiat = member.isNative
            ? fiatValueForBalance(
                member.chain,
                member.state,
                nativePricesState.entries[member.chain],
                Date.now(),
              )
            : member.contract !== null
              ? fiatValueForTokenBalance(
                  member.state,
                  member.decimals,
                  tokenPricesState.entries[tokenKeyOf({
                    chain: member.chain,
                    contract: member.contract,
                    symbol: member.symbol,
                    name: member.name,
                    decimals: member.decimals,
                  } as TokenRecord)],
                  Date.now(),
                )
              : { kind: 'unavailable' as const };
          const detailHref = member.isNative
            ? `/assets/${member.chain}`
            : `/assets/${member.chain}/${tokenSlug({
                chain: member.chain,
                contract: member.contract as string,
                symbol: member.symbol,
                name: member.name,
                decimals: member.decimals,
              } as TokenRecord)}${watchAddress !== undefined ? `?wallet=watch:${watchAddress}` : ''}`;
          return (
            <li key={key}>
              <Card>
                <CardContent className="space-y-3">
                  <div className="flex items-center justify-between gap-3">
                    <span className="flex min-w-0 items-center gap-2">
                      <ChainLogo chain={member.chain} size={24} />
                      <span className="font-semibold text-ink">{chainConfig(member.chain).displayName}</span>
                    </span>
                    <Link
                      to={detailHref}
                      // Deep Audit 2 (E-F7): the link was 74x20px —
                      // under the 24px WCAG 2.2 AA minimum. Same
                      // visible size, 24px hit area.
                      className="inline-flex min-h-11 -my-2.5 shrink-0 items-center px-2 text-sm font-medium text-link underline underline-offset-4"
                    >
                      View
                    </Link>
                  </div>
                  <dl className="space-y-2 text-sm">
                    <div className="flex items-center justify-between gap-3">
                      <dd className="font-semibold" aria-label="Balance">
                        {member.state.value !== undefined ? (
                          // Token-sort programme: the Balance figure is
                          // the sort toggle — tap it and the chain with
                          // the highest amount comes first; tap again
                          // and the chain order returns. The arrow
                          // shows while amount-sorted. The card is not
                          // a link, so the button needs no navigation
                          // guard. A chain with no amount yet (loading,
                          // failed) shows its state text, not a button.
                          <button
                            type="button"
                            onClick={() => setAmountSort((current) => !current)}
                            aria-pressed={amountSort}
                            title={
                              amountSort
                                ? 'Sorted by amount, highest first — click to restore the chain order'
                                : 'Sort chains by amount, highest first'
                            }
                            className="rounded-flat-sm underline-offset-4 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ink"
                          >
                            {formatListAmountWithSymbol(member.state.value, member.decimals, canonical)}
                            {amountSort ? ' ↓' : ''}
                          </button>
                        ) : member.state.status === 'loading' ? (
                          'Loading…'
                        ) : member.state.status === 'unavailable' ? (
                          // Lane D (devnet residuals): a member with no
                          // adapter (Scroll in devnet mode) is
                          // unavailable, not failed — the list already
                          // says 'Balance unavailable' for it, so the
                          // card must say the same honest thing.
                          'Unavailable'
                        ) : (
                          'Could not load balance'
                        )}
                      </dd>
                    </div>
                    <div className="flex items-center justify-between gap-3">
                      <dd className="font-semibold" aria-label="Value">
                        {memberValueText(fiat, member.state)}
                      </dd>
                    </div>
                    {!member.isNative && member.contract !== null ? (
                      <div className="flex items-center justify-between gap-3">
                        <dt className="text-muted-foreground">Contract</dt>
                        <dd className="flex min-w-0 items-center justify-end gap-2">
                          <span className="min-w-0 break-all font-mono text-sm font-semibold">
                            {member.contract}
                          </span>
                          <CopyButton
                            value={member.contract}
                            label="Copy contract address"
                          />
                        </dd>
                      </div>
                    ) : null}
                  </dl>
                </CardContent>
              </Card>
            </li>
          );
        })}
      </ul>

      <p className="text-sm text-muted-foreground">
        {`${members.length} holding${members.length === 1 ? '' : 's'} · ${chainsHeld.length} chain${chainsHeld.length === 1 ? '' : 's'}`}
      </p>
    </div>
  );
}
