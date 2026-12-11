// dashboard.tsx — DashboardScreen: the Home screen.
//
// The hero total (with the wallet switcher), the six action tiles
// (Send, Receive, Swap, Buy, Scan, Copy), the assets summary and recent
// activity. Balances come from useWallet with honest failure states —
// "Some balances couldn't be checked" and a list-level Retry
// (FailedBalancesRetry), never a fabricated zero. Home settles slowly on the live site (tens of
// seconds behind rate limits); that is a timing observation, not a
// render failure.

import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { Link } from 'react-router';
import { BawaIcon } from '../ui/components/icons';
import { humanReasonMessage, useWallet, type BalanceState } from '../state/wallet-context';
import { isTemplateActionEnabled } from '../wallet/template';
import { anyBuyProviderUsable } from '../wallet/buy-providers';
import { availableFor, chainConfig } from '../wallet/chains';
import type { ChainId } from '../engine/boundary';
import {
  fiatValueForBalance,
  idlePriceEntries,
  portfolioTotal,
  PRICE_ATTRIBUTION_TEXT,
  type PortfolioTokenContribution,
  type PriceSource,
} from '../wallet/prices';
import { fiatValueForTokenBalance, type TokenPriceMap } from '../wallet/token-prices';
import { sumFiatUSD } from '../wallet/money';
import { shortenAddress } from '../wallet/address-detection';
import { tokenKey, type TokenRecord } from '../wallet/tokens';
import { Button } from '../ui/components/button';
import { Badge } from '../ui/components/badge';
import { NumberTicker } from '../ui/components/number-ticker';
import { AssetRows } from './asset-rows';
import { FailedBalancesRetry } from './asset-list';
import { AddTokenDialog } from './add-token';
import { RecentActivity } from './recent-activity';
import { NftEmptyState, TokensNftsSwitch, type AssetTab } from './tokens-nfts-switch';
import { Card } from '../ui/components/card';
import { useLivePrices } from './use-live-prices';
import { useLiveBalances } from './use-live-balances';
import { useHideZero } from './use-hide-zero';
// 1B-F07: the strict dollar parse lives in the ui NumberTicker now.
import { parseDollarAmount } from '../ui/components/number-ticker';
import {
  heldHeroFromCachedTotal,
  heroTotalFingerprint,
  readCachedHeroTotal,
  saveCachedHeroTotal,
} from './hero-total-cache';

// A balance that can never be fetched for this wallet — no address
// on the chain, no adapter, a disabled chain, a devnet token — is
// not a failure and never makes a total partial: there is nothing
// to count. Only a real fetch that failed (or a funded balance with
// no fresh price) marks a total partial and gets named below.
function isNeverFetchable(balance: BalanceState | undefined): boolean {
  return (
    balance !== undefined &&
    balance.status === 'unavailable' &&
    (balance.reason === 'no-address' ||
      balance.reason === 'no-adapter' ||
      balance.reason === 'disabled' ||
      balance.reason === 'devnet-no-tokens')
  );
}

// I-18: join the names of holdings with no market price for the hero
// note ('No market price is available for TRON, ...'). At most three
// names print in full; the rest count as 'and N more'.
function formatNoMarketPriceNames(names: readonly string[]): string {
  const shown = names.slice(0, 3);
  const rest = names.length - shown.length;
  return rest > 0
    ? shown.join(', ') + ', and ' + rest + ' more'
    : shown.join(', ');
}

// Hero-switcher fix (D1): the token fiat for one wallet side — the
// shared loop behind both whole-side memos below. A token lives on
// its chain, so one watched wallet's tokens are exactly the tokens
// on the chains its address occupies: pass those chains and the
// result is that wallet's token contribution, with the same honesty
// rules (a token on a chain with no address contributes nothing,
// never a failure; a funded token with no fresh price marks the
// total partial and unpriced). `chains === null` keeps the old
// whole-side behaviour.
function tokenContributionFor(
  tokenList: readonly TokenRecord[],
  tokenBalancesMap: Record<string, BalanceState> | undefined,
  tokenPriceEntries: TokenPriceMap,
  chains: readonly ChainId[] | null,
): PortfolioTokenContribution {
  const minorUnits: number[] = [];
  let partial = false;
  let loadedZero = false;
  let unpricedNonzero = false;
  const nowMs = Date.now();
  for (const token of tokenList) {
    if (chains !== null && !chains.includes(token.chain)) continue;
    const balance = (tokenBalancesMap ?? {})[tokenKey(token.chain, token.contract)];
    // Never-fetchable is not a failure: refreshTokenBalances
    // stores 'unavailable/no-address' for tokens on chains with
    // no address (every non-EVM token in the watch-only-only
    // state), and counting those as failed made the hero Partial
    // forever with a Missing note that could name nothing — the
    // same rule the watched-side memo below already applies.
    if (balance === undefined || isNeverFetchable(balance)) continue;
    const entry = tokenPriceEntries[tokenKey(token.chain, token.contract)];
    const value = fiatValueForTokenBalance(balance, token.decimals, entry, nowMs);
    switch (value.kind) {
      case 'fiat':
        minorUnits.push(value.minorUnits);
        break;
      case 'zero':
        loadedZero = true;
        break;
      case 'balance-unavailable':
        partial = true;
        break;
      case 'unavailable':
      case 'expired':
      case 'error':
        unpricedNonzero = true;
        partial = true;
        break;
    }
  }
  return { minorUnits, partial, loadedZero, unpricedNonzero };
}

// P1 item 6 (F1/F3): the money actions — Send, Receive, Swap, Buy
// (the hero's own address, one tap). Buy opens the Receive Buy panel
// (/receive?buy=1: the seven-provider picker). Since DECISIONS
// section 86 the Buy tile renders only while a provider is configured
// (anyBuyProviderUsable); the route and its honest panel stay for deep
// links. Scan used to be a fifth tile here; the UI polish programme
// (2026-12-08) moved it to the price card as a small icon, so the row
// is the action tiles plus the Copy tile below: three across below
// desktop, four or five across at desktop. Activity left the row —
// the one Activity destination is now the link to /transactions in
// the Assets header below, not a tile.
const ACTION_LINKS = [
  { to: '/send', icon: <BawaIcon name="send" className="size-6" />, label: 'Send' },
  { to: '/receive', icon: <BawaIcon name="receive" className="size-6" />, label: 'Receive' },
  { to: '/swap', icon: <BawaIcon name="swap" className="size-6" />, label: 'Swap' },
  { to: '/receive?buy=1', icon: <BawaIcon name="arrow-down-left" className="size-6" />, label: 'Buy' },
] as const;

/**
 * Panel home — real balances plus the live CoinGecko price feed. The hero
 * total is the whole portfolio — natives plus priced token balances —
 * and reads Partial when incomplete. Missing, expired, or failed prices
 * are shown as unavailable or an error, never as $0.00 and never as
 * fabricated prices. The hero total counts to its value (Magic UI Number
 * Ticker pattern, RESEARCH.md §12) and stays static under
 * prefers-reduced-motion.
 */
export function DashboardScreen() {
  const {
    balances,
    watchBalances,
    refreshBalances,
    refreshTokenBalances,
    vaultState,
    tokenBalances,
    watchTokenBalances,
    balancesUpdatedAtMs,
    vaultAddresses,
    vaultAccount,
    xpubs,
    addresses,
    devnetEnabled,
  } = useWallet();
  // Live balances (watch-only display programme): the 45 s poll that
  // keeps the hero and the rows fresh and auto-retries failed fetches.
  useLiveBalances();
  const isLocked = vaultState === 'locked';
  const [hideZero, setHideZero] = useHideZero();
  const [addTokenOpen, setAddTokenOpen] = useState(false);
  // §5.6 (U2a): which asset view is showing — Tokens (the list) or
  // NFTs (the honest empty state until an indexer exists).
  const [assetTab, setAssetTab] = useState<AssetTab>('tokens');
  // Hide-balance toggle (Rabby's DashboardPanel): masks the hero total
  // and the strip amounts. Local state only — it never hides a state
  // label such as "Unavailable". Persisted in localStorage (Rabby
  // persists it); a missing or unreadable store means visible.
  const HIDE_BALANCE_KEY = 'bawa:hide-balance:v1';
  const [hideBalance, setHideBalance] = useState(() => {
    try {
      return globalThis.localStorage?.getItem(HIDE_BALANCE_KEY) === '1';
    } catch {
      return false;
    }
  });
  const toggleHideBalance = () => {
    setHideBalance((current) => {
      const next = !current;
      try {
        globalThis.localStorage?.setItem(HIDE_BALANCE_KEY, next ? '1' : '0');
      } catch {
        // Persistence is best-effort; the toggle still works in memory.
      }
      return next;
    });
  };

  const {
    pricesState,
    pricesLoading,
    pricesSettled,
    refreshPrices,
    tokenPricesState,
    tokenPricesLoading,
    tokenPricesSettled,
    refreshTokenPrices,
    tokenList,
  } = useLivePrices();

  // Lane 3A (perf, Rank 6): the last settled 'All wallets' hero total,
  // read from its cache (see hero-total-cache.ts). On a repeat open the
  // hero renders this exact figure (marked stale) instead of a skeleton
  // while the live balances settle. The fingerprint binds the figure to
  // this portfolio; devnet totals are never cached and a locked vault
  // never seeds from the cache.
  const heroFingerprint = useMemo(
    () =>
      heroTotalFingerprint(
        vaultAccount,
        vaultAddresses ?? {},
        addresses ?? {},
      ),
    [vaultAccount, vaultAddresses, addresses],
  );
  const cachedHero = useMemo(
    () =>
      devnetEnabled || vaultState === 'locked'
        ? null
        : readCachedHeroTotal(heroFingerprint),
    [devnetEnabled, vaultState, heroFingerprint],
  );

  // Hold the last settled hero text while balances refresh so it never flashes
  // Unavailable mid-refresh. Missing, expired, or failed prices are never $0.00.
  const lastHeroRef = useRef<{
    text: string;
    noPriceFeed: boolean;
    partialNote: boolean;
    quietNote: boolean;
    freshZeroNote: boolean;
    showAttribution: boolean;
    // Hero-switcher fix (D4): the partial state is a badge beside
    // the figure, not a " (Partial)" suffix inside the 36px number
    // — the suffix wrapped the figure to two lines at 390px.
    isPartial: boolean;
    // Hero-switcher fix (D9): the freshness stamps (Prices/Balances
    // updated) show for every SETTLED hero — including a settled
    // $0.00 — so a fresh-wallet owner can tell the view is done.
    // They used to be gated on showAttribution, which is false for
    // zero, so the $0.00 view never got a stamp.
    showTimestamps: boolean;
    priceError: 'rate-limited' | 'network' | 'provider' | 'timeout' | null;
    balancesFailed: boolean;
    // Lane 3A (perf, Rank 6): true while the figure is the cached
    // last-known total, not a live one. The render marks it stale
    // ("Last known total — updating…") and the live figure replaces
    // it in place when it settles.
    stale?: boolean;
    // Phase 7 (7B-2, progressive hero): true while the figure is
    // the settled-subset total, not the full one. The render marks
    // it updating ("Updating balances…") and the full total
    // replaces it in place when it settles.
    updating?: boolean;
  }>(
    // Lane 3A: seed the held hero from the cached total when there is
    // one, so the first paint shows the exact last-known figure
    // instead of a skeleton. A partial cached total keeps its badge;
    // a zero cached total is a clean $0.00, as a live zero would be.
    cachedHero === null
      ? {
          text: 'Unavailable',
          noPriceFeed: false,
          partialNote: false,
          quietNote: false,
          freshZeroNote: false,
          showAttribution: false,
          isPartial: false,
          showTimestamps: false,
          priceError: null,
          balancesFailed: false,
        }
      : heldHeroFromCachedTotal(cachedHero),
  );

  // Token fiat folded into the hero total (token gaps, item 7): the
  // priced token balances, with the same honesty rules as the natives.
  // A token never fetched yet is skipped — not a failure — while a
  // token still loading holds the hero like a native chain does.
  const tokenContribution: PortfolioTokenContribution = useMemo(() => {
    // Fix-all Lane H, item 2 (follow-up): in devnet mode test tokens
    // contribute nothing to the hero — the same rule as the natives,
    // whose hero totals against idle entries in devnet. Without this,
    // 25 test USDC put a "$25.00 (Partial)" total in the hero even
    // though the token row itself correctly suppressed the fiat value.
    if (devnetEnabled) {
      return { minorUnits: [], partial: false, loadedZero: false, unpricedNonzero: false };
    }
    return tokenContributionFor(tokenList, tokenBalances, tokenPricesState.entries, null);
  }, [devnetEnabled, tokenList, tokenBalances, tokenPricesState.entries]);

  // Watch-only display programme: the watched wallets' token fiat,
  // same honesty rules as the vault's — except a token on a chain
  // with no second (watched) address contributes nothing at all, not
  // a failure: the watched wallet simply has no address there.
  const watchTokenContribution: PortfolioTokenContribution = useMemo(() => {
    if (devnetEnabled) {
      return { minorUnits: [], partial: false, loadedZero: false, unpricedNonzero: false };
    }
    return tokenContributionFor(tokenList, watchTokenBalances, tokenPricesState.entries, null);
  }, [devnetEnabled, tokenList, watchTokenBalances, tokenPricesState.entries]);

  // §5.5 (U2a, 2026-12-05): the portfolio Breakdown section is
  // REMOVED. It duplicated the asset list above — the same holdings,
  // largest first, with the same values — and its only unique content
  // was each holding's share of the portfolio (a "12.4% of portfolio"
  // line) plus a count of zero balances. The owner could not see what
  // it was for, and a section the owner cannot understand the purpose
  // of does not stay: the failure information it also carried ("not
  // included in the total") already lives on the list itself, as the
  // FailedBalancesRetry line above and each failed row's own state.
  // If share-of-portfolio ever matters, it belongs on the rows, not
  // in a second copy of the list.

  // Only chains with a verified balance adapter count toward the hero.
  // The multichain-extension chains have no balance adapter yet, so their
  // 'unavailable' status must not fail the hero.
  const heroChains = availableFor('balance');
  const heroBalances = heroChains.map((chain) => balances[chain]);
  // Watch-only display programme: the chains a watched wallet can
  // actually contribute on. A chain with no second (watched) address
  // is not a failure — the watched wallet simply has no address there
  // — so it never makes the watched total partial.
  const watchHeroChains = heroChains.filter((chain) => {
    const balance = (watchBalances ?? {})[chain];
    return balance !== undefined && !isNeverFetchable(balance);
  });
  // Watch-only display programme: the watch-only-only hero totals
  // exactly the chains the watched wallet can actually hold on.
  // portfolioTotal counts an 'unavailable' balance as a failed
  // chain, so totalling all hero chains here made the hero Partial
  // forever — the ~40 chains with no watched address (Bitcoin,
  // TRON, TON, Solana, …) sit at 'unavailable/no-address', which is
  // not a failure: the watched wallet simply has no address there.
  // The same filter already exists for the watched side in State A
  // (watchHeroChains); this is its no-vault twin over the main
  // balances, which ARE the watched wallet's balances then.
  const watchOnlyOnlyHeroChains = heroChains.filter((chain) => {
    const balance = balances[chain];
    return balance !== undefined && !isNeverFetchable(balance);
  });
  const hasVault = vaultState !== 'no-vault';

  // P0-A (copy address 4 taps → 1): the primary receiving address on
  // the hero, with a Copy button beside it. The Ethereum address is
  // the same on all EVM chains, so it is the one address to copy; a
  // wallet without one falls back to the first address on any balance
  // chain. A public receiving address, never a secret — it stays
  // visible even while the balance is masked. Locked (or no) vaults
  // have no addresses in state, so the row hides itself there.
  const primaryAddress = useMemo(() => {
    const eth = vaultAddresses?.eth?.[0];
    if (typeof eth === 'string' && eth !== '') return eth;
    for (const chain of availableFor('balance')) {
      const first = vaultAddresses?.[chain]?.[0];
      if (typeof first === 'string' && first !== '') return first;
    }
    return undefined;
  }, [vaultAddresses]);

  // (3) Watch-only-only: no vault, but watched addresses exist. The
  // dashboard's rows already read the watched addresses then; the
  // fresh-zero note below stays off when any are present.
  const hasWatchAddresses = useMemo(
    () => Object.values(addresses ?? {}).some((list) => (list ?? []).length > 0),
    [addresses],
  );

  // (3) Watch-only hero address: with no vault address in state —
  // locked vault (derived addresses hidden) or no vault at all — the
  // hero still copies an address when a watched one exists. Public
  // data, like the vault address; labelled Watch-only where it
  // renders, and never a send source (the Send screen never offers
  // a watched address).
  const watchAddress = useMemo(() => {
    if (primaryAddress !== undefined) return undefined;
    const watch = addresses ?? {};
    for (const chain of availableFor('balance')) {
      const first = watch[chain]?.[0]?.address;
      if (typeof first === 'string' && first !== '') return first;
    }
    return undefined;
  }, [addresses, primaryAddress]);

  // Watch-only display programme: the distinct watched wallets, one
  // per address (a 0x address fans out to 59 chains but is one
  // wallet). The hero switcher lists them by label, or by shortened
  // address when unlabelled.
  const watchedWallets = useMemo(() => {
    const seen = new Map<string, { address: string; label: string }>();
    const watch = addresses ?? {};
    for (const chain of Object.keys(watch)) {
      const first = watch[chain as ChainId]?.[0]?.address;
      if (typeof first !== 'string' || first === '') continue;
      const key = first.toLowerCase();
      if (seen.has(key)) continue;
      const label = xpubs?.[chain as ChainId]?.label?.trim() ?? '';
      seen.set(key, { address: first, label });
    }
    return [...seen.values()];
  }, [addresses, xpubs]);

  // Watch-only display programme: the hero wallet switcher (Phantom's
  // account switcher pattern) — All wallets, the vault, or one watched
  // wallet. The hero total, address, banner and rows follow it.
  const [heroWallet, setHeroWallet] = useState<string>('all');
  const selectedWatchAddress =
    heroWallet.startsWith('watch:')
      ? (watchedWallets.find(
          (wallet) => `watch:${wallet.address.toLowerCase()}` === heroWallet,
        )?.address ?? undefined)
      : undefined;
  const viewingWatchOnly =
    selectedWatchAddress !== undefined || (!hasVault && hasWatchAddresses);
  const viewingVaultOnly = heroWallet === 'vault';

  // Hero-switcher fix (D1): the chains one watched wallet occupies.
  // Each chain holds a single watched address (one xpub slot per
  // chain), so the chains partition cleanly by wallet address — an
  // EVM address fans out to its whole family (59 chains) while a
  // Bitcoin address occupies Bitcoin alone. This partition is what
  // makes real per-wallet totals possible: a watched wallet's total
  // is portfolioTotal over exactly its chains plus its tokens.
  const watchedWalletChains = useMemo(() => {
    const byAddress = new Map<string, ChainId[]>();
    const watch = addresses ?? {};
    for (const chain of Object.keys(watch)) {
      const first = watch[chain as ChainId]?.[0]?.address;
      if (typeof first !== 'string' || first === '') continue;
      const key = first.toLowerCase();
      const list = byAddress.get(key) ?? [];
      list.push(chain as ChainId);
      byAddress.set(key, list);
    }
    return byAddress;
  }, [addresses]);
  const selectedWatchChains: readonly ChainId[] =
    selectedWatchAddress === undefined
      ? []
      : (watchedWalletChains.get(selectedWatchAddress.toLowerCase()) ?? []);
  // The selected watched wallet's chains that can actually hold a
  // balance — the same fetchable filter the aggregate watched side
  // already uses, so a per-wallet total never goes Partial for a
  // chain the wallet simply has no address on.
  const selectedWatchHeroChains = (hasVault ? watchHeroChains : watchOnlyOnlyHeroChains).filter(
    (chain) => selectedWatchChains.includes(chain),
  );
  const selectedWatchNativeMap = hasVault ? (watchBalances ?? {}) : balances;
  const selectedWatchTokenMap = hasVault ? watchTokenBalances : tokenBalances;

  const heroLoading =
    heroBalances.some((b) => b?.status === 'loading') ||
    tokenList.some(
      (token) =>
        (tokenBalances ?? {})[tokenKey(token.chain, token.contract)]?.status ===
        'loading',
    ) ||
    watchHeroChains.some(
      (chain) => (watchBalances ?? {})[chain]?.status === 'loading',
    ) ||
    tokenList.some(
      (token) =>
        (watchTokenBalances ?? {})[tokenKey(token.chain, token.contract)]
          ?.status === 'loading',
    );
  // A failed chain contributes 0 to the total (portfolioTotal's partial
  // path) and is marked on its own row/strip entry — it never blanks the
  // hero. allHeroFailed is only for the message when NO balance loaded
  // at all, so the hero can say balances (not prices) are the cause.
  // Hero-switcher fix (D1): it follows the VIEWED wallet, not the
  // whole portfolio — a failed watched side must not put a Retry on
  // a settled vault view, and a failed vault must not blank a
  // settled watched view.
  const heroWatchBalances = watchHeroChains.map(
    (chain) => (watchBalances ?? {})[chain],
  );
  const viewedHeroBalances: readonly (BalanceState | undefined)[] = viewingVaultOnly
    ? heroBalances
    : selectedWatchAddress !== undefined
      ? selectedWatchHeroChains.map((chain) => selectedWatchNativeMap[chain])
      : [...heroBalances, ...heroWatchBalances];
  const allHeroFailed =
    viewedHeroBalances.length > 0 &&
    viewedHeroBalances.every(
      (b) => b?.status === 'unavailable' || b?.status === 'error',
    );

  // Hero-switcher fix (D1): the loading state that holds the hero
  // follows the VIEWED wallet too — switching to "My wallet" while
  // a watched chain is still loading must not freeze the hero on
  // the old All-wallets total. The global heroLoading below still
  // drives the Refresh button, which covers the whole portfolio.
  const viewedHeroLoading = viewingVaultOnly
    ? heroBalances.some((b) => b?.status === 'loading') ||
      tokenList.some(
        (token) =>
          (tokenBalances ?? {})[tokenKey(token.chain, token.contract)]?.status ===
          'loading',
      )
    : selectedWatchAddress !== undefined
      ? selectedWatchHeroChains.some(
          (chain) => selectedWatchNativeMap[chain]?.status === 'loading',
        ) ||
        tokenList.some(
          (token) =>
            selectedWatchChains.includes(token.chain) &&
            (selectedWatchTokenMap ?? {})[tokenKey(token.chain, token.contract)]
              ?.status === 'loading',
        )
      : heroLoading;

  const priceEntries = Object.values(pricesState.entries);
  const priceErrorReasons = priceEntries.flatMap(
    (entry) => (entry?.status === 'error' ? [entry.reason] : []),
  );
  const sharedPriceError =
    priceEntries.length > 0 &&
    priceErrorReasons.length === priceEntries.length &&
    priceErrorReasons.every((reason) => reason === priceErrorReasons[0])
      ? (priceErrorReasons[0] ?? null)
      : null;

  // Watch-only display programme: the hero is the COMBINED total —
  // the vault's part plus the watched wallets' part — with the split
  // shown underneath ("Your wallets $X · Watched $Y", MetaMask
  // Portfolio's pattern), so watched money is never silently counted
  // as the user's own and never silently dropped. With no vault the
  // single part IS the watched total, exactly as before.
  type HeroTotal = {
    status: 'zero' | 'total' | 'partial' | 'unavailable';
    text: string;
    partial: boolean;
    minorUnits: number;
  };
  const priceEntriesForTotal = devnetEnabled
    ? idlePriceEntries()
    : pricesState.entries;
  const vaultPart: HeroTotal | null = hasVault
    ? portfolioTotal(
        balances,
        priceEntriesForTotal,
        Date.now(),
        heroChains,
        tokenContribution,
      )
    : null;
  const watchPart: HeroTotal | null = !hasWatchAddresses
    ? null
    : hasVault
      ? portfolioTotal(
          watchBalances ?? {},
          priceEntriesForTotal,
          Date.now(),
          watchHeroChains,
          watchTokenContribution,
        )
      : portfolioTotal(
          balances,
          priceEntriesForTotal,
          Date.now(),
          watchOnlyOnlyHeroChains,
          tokenContribution,
        );
  // A funded balance whose price is missing makes its side's total
  // undecidable — it must read Unavailable, never $0.00 (the same
  // rule portfolioTotal applies inside one side).
  const sideHasUnpricedNonzero = (
    map: Partial<Record<string, BalanceState>> | Record<string, BalanceState>,
    chains: readonly string[],
    tokenUnpriced: boolean,
  ): boolean => {
    if (tokenUnpriced) return true;
    const nowMs = Date.now();
    for (const chain of chains) {
      const balance = (map as Record<string, BalanceState>)[chain];
      if (balance === undefined) continue;
      if (
        balance.status !== 'available' ||
        balance.value === undefined ||
        balance.value === '0'
      ) {
        continue;
      }
      const fiat = fiatValueForBalance(
        chain as (typeof heroChains)[number],
        balance,
        pricesState.entries[chain as (typeof heroChains)[number]],
        nowMs,
      );
      if (fiat.kind !== 'fiat' && fiat.kind !== 'zero') return true;
    }
    return false;
  };
  const combineTotals = (a: HeroTotal | null, b: HeroTotal | null): HeroTotal => {
    const parts = [a, b].filter((part): part is HeroTotal => part !== null);
    if (parts.length === 0) {
      return { status: 'unavailable', text: 'Unavailable', partial: false, minorUnits: 0 };
    }
    const minorUnits = parts.reduce((sum, part) => sum + part.minorUnits, 0);
    const partial = parts.some((part) => part.partial);
    if (minorUnits > 0) {
      return {
        status: partial ? 'partial' : 'total',
        // The text stays plain: the partial state is a badge beside
        // the figure (hero-switcher fix, D4), never a suffix inside
        // the 36px number — a suffix there wrapped the figure to two
        // lines at 390px. (An earlier suffix here too once rendered
        // "$8,233,510.41 (Partial) (Partial)" in the live build.)
        text: sumFiatUSD([minorUnits]),
        partial,
        minorUnits,
      };
    }
    if (
      sideHasUnpricedNonzero(balances, heroChains, tokenContribution.unpricedNonzero) ||
      sideHasUnpricedNonzero(watchBalances ?? {}, watchHeroChains, watchTokenContribution.unpricedNonzero)
    ) {
      return { status: 'unavailable', text: 'Unavailable', partial: false, minorUnits: 0 };
    }
    if (parts.every((part) => part.status === 'zero')) {
      return { status: 'zero', text: '$0.00', partial, minorUnits: 0 };
    }
    if (parts.some((part) => part.status === 'zero')) {
      // One side zero, the other failed to load: the loaded total is
      // genuinely $0.00 — portfolioTotal's zero+partial rule, across
      // the two sides.
      return { status: 'zero', text: '$0.00', partial: true, minorUnits: 0 };
    }
    return { status: 'unavailable', text: 'Unavailable', partial: false, minorUnits: 0 };
  };
  const combinedTotal = combineTotals(vaultPart, watchPart);
  // Hero-switcher fix (D1): REAL per-wallet totals for watched
  // wallets. The old code showed the watched AGGREGATE for every
  // watched selection and admitted per-wallet attribution was
  // impossible — it is not: each chain holds one watched address,
  // so a wallet's chains (watchedWalletChains) plus its tokens on
  // those chains (tokenContributionFor) total exactly that wallet
  // through the same portfolioTotal, with the same honesty rules
  // (a failed chain marks it partial, a funded balance with no
  // fresh price makes it Unavailable). With no vault the balances
  // live in the main map; with a vault they live in watchBalances
  // — same partition either way. A wallet the state cannot place
  // falls back to the watched aggregate, never to a fabricated
  // number.
  const watchedWalletTotals = useMemo(() => {
    const totals = new Map<string, HeroTotal>();
    if (devnetEnabled) return totals;
    for (const wallet of watchedWallets) {
      const key = wallet.address.toLowerCase();
      const chains = (watchedWalletChains.get(key) ?? []).filter((chain) =>
        (hasVault ? watchHeroChains : watchOnlyOnlyHeroChains).includes(chain),
      );
      const nativeMap = hasVault ? (watchBalances ?? {}) : balances;
      const tokenMap = hasVault ? watchTokenBalances : tokenBalances;
      totals.set(
        key,
        portfolioTotal(
          nativeMap,
          priceEntriesForTotal,
          Date.now(),
          chains,
          tokenContributionFor(tokenList, tokenMap, tokenPricesState.entries, chains),
        ),
      );
    }
    return totals;
  }, [
    devnetEnabled,
    watchedWallets,
    watchedWalletChains,
    hasVault,
    watchHeroChains,
    watchOnlyOnlyHeroChains,
    watchBalances,
    balances,
    watchTokenBalances,
    tokenBalances,
    priceEntriesForTotal,
    tokenList,
    tokenPricesState.entries,
  ]);
  // The hero total follows the switcher: All wallets shows the
  // combined total; the vault shows its own part; one watched
  // wallet shows THAT wallet's total — the switcher now changes
  // the figure it claims to control.
  const displayTotal: HeroTotal = viewingVaultOnly
    ? (vaultPart ?? {
        status: 'unavailable',
        text: 'Unavailable',
        partial: false,
        minorUnits: 0,
      })
    : selectedWatchAddress !== undefined
      ? (watchedWalletTotals.get(selectedWatchAddress.toLowerCase()) ??
        watchPart ?? {
          status: 'unavailable',
          text: 'Unavailable',
          partial: false,
          minorUnits: 0,
        })
      : combinedTotal;
  // Phase 7 (7B-2, progressive hero): the same totals over the
  // settled-only subset — chains and tokens whose balance has
  // landed, loading ones excluded. portfolioTotal's loading gate
  // never fires on the subset (no chain in it is loading), so it
  // totals what has landed; a settled failure still marks it
  // partial. The subset mirrors displayTotal's three branches
  // (vault / one watched wallet / combined), so the progressive
  // figure is the same machinery on fewer inputs — never a
  // different formula. A loading token is excluded from its side's
  // contribution entirely (it would otherwise mark the subset
  // partial via tokenContributionFor's balance-unavailable path).
  const settledChainsFor = (
    chains: readonly ChainId[],
    map: Partial<Record<ChainId, BalanceState>> | Record<ChainId, BalanceState>,
  ): ChainId[] =>
    chains.filter(
      (chain) => (map as Record<ChainId, BalanceState>)[chain]?.status !== 'loading',
    );
  const settledTokensFor = (
    map: Record<string, BalanceState> | undefined,
  ): readonly TokenRecord[] =>
    tokenList.filter(
      (token) =>
        (map ?? {})[tokenKey(token.chain, token.contract)]?.status !== 'loading',
    );
  const progressiveVaultPart: HeroTotal | null = hasVault
    ? portfolioTotal(
        balances,
        priceEntriesForTotal,
        Date.now(),
        settledChainsFor(heroChains, balances),
        tokenContributionFor(
          settledTokensFor(tokenBalances),
          tokenBalances,
          tokenPricesState.entries,
          null,
        ),
      )
    : null;
  const progressiveWatchPart: HeroTotal | null = !hasWatchAddresses
    ? null
    : hasVault
      ? portfolioTotal(
          watchBalances ?? {},
          priceEntriesForTotal,
          Date.now(),
          settledChainsFor(watchHeroChains, watchBalances ?? {}),
          tokenContributionFor(
            settledTokensFor(watchTokenBalances),
            watchTokenBalances,
            tokenPricesState.entries,
            null,
          ),
        )
      : portfolioTotal(
          balances,
          priceEntriesForTotal,
          Date.now(),
          settledChainsFor(watchOnlyOnlyHeroChains, balances),
          tokenContributionFor(
            settledTokensFor(tokenBalances),
            tokenBalances,
            tokenPricesState.entries,
            null,
          ),
        );
  const progressiveWatchedWalletTotal: HeroTotal | null =
    selectedWatchAddress === undefined
      ? null
      : portfolioTotal(
          selectedWatchNativeMap,
          priceEntriesForTotal,
          Date.now(),
          settledChainsFor(selectedWatchHeroChains, selectedWatchNativeMap),
          tokenContributionFor(
            settledTokensFor(selectedWatchTokenMap),
            selectedWatchTokenMap,
            tokenPricesState.entries,
            settledChainsFor(selectedWatchHeroChains, selectedWatchNativeMap),
          ),
        );
  const progressiveTotal: HeroTotal = viewingVaultOnly
    ? (progressiveVaultPart ?? {
        status: 'unavailable',
        text: 'Unavailable',
        partial: false,
        minorUnits: 0,
      })
    : selectedWatchAddress !== undefined
      ? (progressiveWatchedWalletTotal ??
        progressiveWatchPart ?? {
          status: 'unavailable',
          text: 'Unavailable',
          partial: false,
          minorUnits: 0,
        })
      : combineTotals(progressiveVaultPart, progressiveWatchPart);
  // Deep Audit 4 (E-F4 unification, Option A): the watched-side
  // total the Watch-only section below renders — the SAME target the
  // hero uses for its watched part, so the two figures paint
  // identically through the same NumberTicker instead of the section
  // re-summing the rows a commit behind the hero. Settled: watchPart
  // (or the selected watched wallet's own total, when one is
  // selected); loading: the progressive part. Null only when there
  // is no watched side at all, and then no watch section renders.
  const viewedWatchTotalMinorUnits: number | null =
    selectedWatchAddress !== undefined
      ? viewedHeroLoading
        ? (progressiveWatchedWalletTotal?.minorUnits ??
          progressiveWatchPart?.minorUnits ??
          null)
        : (watchedWalletTotals
            .get(selectedWatchAddress.toLowerCase())
            ?.minorUnits ??
          watchPart?.minorUnits ??
          null)
      : viewedHeroLoading
        ? (progressiveWatchPart?.minorUnits ?? null)
        : (watchPart?.minorUnits ?? null);
  // The progressive hero shows once at least one VIEWED native
  // balance has landed (available/zero) — a token-only settle does
  // not count, and a subset that totals to Unavailable (nothing
  // priced, nothing zero) keeps the skeleton (D8: a fresh wallet
  // with everything still loading shows the skeleton, never
  // "Unavailable" in 36px bold).
  // Lane D (price-loading fix, 2026-12-11): a subset that totals to
  // $0.00 also keeps the skeleton while any viewed balance is still
  // loading — the settled subset is only the chains that have landed,
  // so a funded chain that has not landed yet would read as a false
  // $0.00 in 36px bold with only an "Updating balances…" line
  // beneath it. A non-zero progressive total may still show (it can
  // only understate, never read as empty); the settled zero hero
  // shows $0.00 honestly once loading completes.
  // Lane E (G2, dust): status alone is not enough — a landed dust
  // balance priced under half a cent totals status 'total'/'partial'
  // with minorUnits 0 and text '$0.00', so the figure itself must be
  // non-zero before it may paint while anything is still loading.
  const hasProgressiveHero =
    viewedHeroLoading &&
    viewedHeroBalances.some(
      (b) => b?.status === 'available' || b?.status === 'zero',
    ) &&
    progressiveTotal.status !== 'unavailable' &&
    progressiveTotal.status !== 'zero' &&
    progressiveTotal.minorUnits > 0;
  // One side of the split line: the priced figure, $0.00 for a
  // genuinely empty side, Unavailable when that side failed to load.
  const partText = (part: HeroTotal): string =>
    part.minorUnits > 0
      ? sumFiatUSD([part.minorUnits])
      : part.status === 'zero'
        ? '$0.00'
        : 'Unavailable';

  // H1 (fix-everything-remaining, Lane B): the split line holds its
  // last settled text across re-polls, like the figure holds
  // lastHeroRef. During a poll, balances without a last-good value
  // reset to 'loading' (wallet-context startMerge), so
  // viewedHeroLoading goes true for the ~4 s the retry takes and the
  // old `!viewedHeroLoading` gate unmounted the line every ~45 s while
  // the figure stayed held. The hold updates only when settled, so a
  // genuinely Unavailable side still replaces the held text once it
  // settles; the raw part texts are held (never the masked form), so
  // the hide-balance toggle still applies at render time.
  const lastSplitRef = useRef<{ vault: string; watch: string } | null>(null);
  const settledVaultSplitText =
    heroWallet === 'all' && vaultPart !== null && watchPart !== null && !devnetEnabled && !viewedHeroLoading
      ? partText(vaultPart)
      : null;
  const settledWatchSplitText =
    heroWallet === 'all' && vaultPart !== null && watchPart !== null && !devnetEnabled && !viewedHeroLoading
      ? partText(watchPart)
      : null;
  useEffect(() => {
    if (settledVaultSplitText !== null && settledWatchSplitText !== null) {
      lastSplitRef.current = { vault: settledVaultSplitText, watch: settledWatchSplitText };
    }
  }, [settledVaultSplitText, settledWatchSplitText]);
  const splitToShow =
    settledVaultSplitText !== null && settledWatchSplitText !== null
      ? { vault: settledVaultSplitText, watch: settledWatchSplitText }
      : lastSplitRef.current;
  // Detail+proportion programme: the hero's right-hand stats — the
  // counts and the largest single-chain holding behind the total,
  // so the desktop
  // card reads as full instead of 73% empty. Computed from the same
  // settled balances and prices as the hero total, and following the
  // same viewed wallet (vault / one watched wallet / all) — a
  // per-wallet view never shows the aggregate's stats. Gated on
  // settled below, never shown mid-load. Devnet has no fiat values,
  // so there is nothing to summarise.
  // Computed during render, not memoised: the price entries object
  // keeps its identity across quote updates, so a memo on it would
  // go stale (first-hand: the panel kept an early partial figure
  // while the rows and the hero had already settled on the live
  // one). The scan is tens of iterations — the same cost profile as
  // the render-time totals above.
  // The return type is annotated: `largest` is assigned only inside
  // the scan closure, so an inferred return would narrow it to null.
  const heroStats: {
    chains: number;
    tokens: number;
    largest: { chain: ChainId; minorUnits: number } | null;
  } | null = (() => {
    if (devnetEnabled) return null;
    const nowMs = Date.now();
    const fundedChains = new Set<ChainId>();
    let largest: { chain: ChainId; minorUnits: number } | null = null;
    const scan = (
      map: Partial<Record<ChainId, BalanceState>> | Record<ChainId, BalanceState>,
      chains: readonly ChainId[],
    ) => {
      for (const chain of chains) {
        const balance = (map as Record<ChainId, BalanceState>)[chain];
        if (balance === undefined) continue;
        if (
          balance.status === 'available' &&
          balance.value !== undefined &&
          balance.value !== '0'
        ) {
          fundedChains.add(chain);
        }
        const fiat = fiatValueForBalance(
          chain,
          balance,
          pricesState.entries[chain],
          nowMs,
        );
        if (
          fiat.kind === 'fiat' &&
          (largest === null || fiat.minorUnits > largest.minorUnits)
        ) {
          largest = { chain, minorUnits: fiat.minorUnits };
        }
      }
    };
    const isFundedToken = (entry: BalanceState | undefined) =>
      entry !== undefined &&
      entry.status === 'available' &&
      entry.value !== undefined &&
      entry.value !== '0';
    let tokensHeld = 0;
    if (viewingVaultOnly) {
      scan(balances, heroChains);
      for (const token of tokenList) {
        if (
          isFundedToken(
            (tokenBalances ?? {})[tokenKey(token.chain, token.contract)],
          )
        ) {
          tokensHeld += 1;
        }
      }
    } else if (selectedWatchAddress !== undefined) {
      scan(selectedWatchNativeMap, selectedWatchHeroChains);
      for (const token of tokenList) {
        if (!selectedWatchChains.includes(token.chain)) continue;
        if (
          isFundedToken(
            (selectedWatchTokenMap ?? {})[
              tokenKey(token.chain, token.contract)
            ],
          )
        ) {
          tokensHeld += 1;
        }
      }
    } else {
      scan(balances, heroChains);
      scan(watchBalances ?? {}, watchHeroChains);
      for (const token of tokenList) {
        const key = tokenKey(token.chain, token.contract);
        if (
          isFundedToken((tokenBalances ?? {})[key]) ||
          isFundedToken((watchTokenBalances ?? {})[key])
        ) {
          tokensHeld += 1;
        }
      }
    }
    return { chains: fundedChains.size, tokens: tokensHeld, largest };
  })();
  // Lane E (G7): hold the last SETTLED "At a glance" stats across a
  // re-poll, like the split line holds its text (H1). The panel used
  // to unmount for the whole poll whenever a no-last-good chain reset
  // to loading, so the card visibly lost a section every 45 s. The
  // hold is keyed by the viewed wallet — one wallet's stats never
  // stand in for another's — and only a settled computation replaces
  // it, so a first load still shows no panel until it settles.
  const lastHeroStatsRef = useRef<{
    wallet: string;
    stats: NonNullable<typeof heroStats>;
  } | null>(null);
  useEffect(() => {
    if (!viewedHeroLoading && heroStats !== null) {
      lastHeroStatsRef.current = { wallet: heroWallet, stats: heroStats };
    }
  }, [viewedHeroLoading, heroStats, heroWallet]);
  const heroStatsToShow =
    !viewedHeroLoading
      ? heroStats
      : lastHeroStatsRef.current?.wallet === heroWallet
        ? lastHeroStatsRef.current.stats
        : null;
  // What the total is missing, named (F1/F10): failed balances and
  // unpriced funded holdings, vault and watched alike — the answer to
  // "what's missing?" that "(Partial)" never gave.
  const missingHoldings = useMemo(() => {
    if (devnetEnabled) return [] as string[];
    const names: string[] = [];
    const pushNative = (
      map: Partial<Record<string, BalanceState>> | Record<string, BalanceState>,
      chains: readonly string[],
      watchOnly: boolean,
    ) => {
      const nowMs = Date.now();
      for (const chain of chains) {
        const balance = (map as Record<string, BalanceState>)[chain];
        if (balance === undefined || isNeverFetchable(balance)) continue;
        const suffix = watchOnly ? ' (watch-only)' : '';
        // A balance still loading counts toward the hero's partial
        // (portfolioTotal marks it failed, tokenContribution too),
        // but the old code skipped it here — so a partial hero during
        // a poll refresh named nothing at all. The note renders only
        // for a settled partial hero, so this names the straggler
        // instead of leaving "(Partial)" unanswered.
        if (balance.status === 'loading') {
          names.push(`${chainConfig(chain as (typeof heroChains)[number]).displayName}${suffix} balance (still loading)`);
          continue;
        }
        if (balance.status === 'unavailable' || balance.status === 'error') {
          names.push(`${chainConfig(chain as (typeof heroChains)[number]).displayName}${suffix} balance`);
        } else if (
          balance.status === 'available' &&
          balance.value !== undefined &&
          balance.value !== '0'
        ) {
          const fiat = fiatValueForBalance(
            chain as (typeof heroChains)[number],
            balance,
            pricesState.entries[chain as (typeof heroChains)[number]],
            nowMs,
          );
          if (fiat.kind !== 'fiat' && fiat.kind !== 'zero') {
            names.push(`${chainConfig(chain as (typeof heroChains)[number]).displayName}${suffix} price`);
          }
        }
      }
    };
    const pushTokens = (
      map: Record<string, BalanceState> | undefined,
      watchOnly: boolean,
      // Hero-switcher fix (D1): null totals every chain (the All
      // view); a chain list names only that wallet's tokens.
      chains: readonly ChainId[] | null,
    ) => {
      const nowMs = Date.now();
      for (const token of tokenList) {
        if (chains !== null && !chains.includes(token.chain)) continue;
        const balance = (map ?? {})[tokenKey(token.chain, token.contract)];
        if (balance === undefined || isNeverFetchable(balance)) continue;
        const suffix = watchOnly ? ' (watch-only)' : '';
        // Same loading rule as the natives above: a token still
        // loading makes the hero partial but was never named.
        if (balance.status === 'loading') {
          names.push(`${token.name} (${chainConfig(token.chain).displayName})${suffix} balance (still loading)`);
          continue;
        }
        if (balance.status === 'unavailable' || balance.status === 'error') {
          names.push(`${token.name} (${chainConfig(token.chain).displayName})${suffix} balance`);
        } else if (
          balance.status === 'available' &&
          balance.value !== undefined &&
          balance.value !== '0'
        ) {
          const entry = tokenPricesState.entries[tokenKey(token.chain, token.contract)];
          const fiat = fiatValueForTokenBalance(balance, token.decimals, entry, nowMs);
          if (fiat.kind !== 'fiat' && fiat.kind !== 'zero') {
            names.push(`${token.name} (${chainConfig(token.chain).displayName})${suffix} price`);
          }
        }
      }
    };
    // Hero-switcher fix (D1): the note names only the VIEWED
    // wallet's gaps — a partial watched view must not blame the
    // vault's chains, and a partial vault view must not blame a
    // watched wallet's.
    if (viewingVaultOnly) {
      pushNative(balances, heroChains, false);
      pushTokens(tokenBalances, false, heroChains);
    } else if (selectedWatchAddress !== undefined) {
      pushNative(selectedWatchNativeMap, selectedWatchHeroChains, true);
      pushTokens(selectedWatchTokenMap, true, selectedWatchChains);
    } else {
      pushNative(balances, heroChains, false);
      pushNative(watchBalances ?? {}, watchHeroChains, true);
      pushTokens(tokenBalances, false, null);
      pushTokens(watchTokenBalances, true, null);
    }
    return names;
  }, [devnetEnabled, balances, watchBalances, watchHeroChains, heroChains, pricesState.entries, tokenList, tokenBalances, watchTokenBalances, tokenPricesState.entries, viewingVaultOnly, selectedWatchAddress, selectedWatchNativeMap, selectedWatchHeroChains, selectedWatchTokenMap, selectedWatchChains]);

  // I-18: the viewed wallet's funded holdings whose price no provider
  // returns at all. The hero figure stays 'Unavailable' whenever
  // nothing is priced (the three pinned tests plus the standing
  // never-$0.00-for-a-funded-wallet rule), but the note underneath
  // must not blame a transient feed failure when the feed itself
  // settled fine: a chain or token no provider lists has no market
  // price to retry for, and 'No fresh prices' tells the owner to
  // wait for a refresh that will never price it. This memo names
  // those holdings — and only fires when missing prices are the SOLE
  // cause: any funded holding with a fresh, expired or errored price,
  // any failed or still-loading balance, or an unsettled feed vetoes
  // it, so the transient copy below is never mislabelled. Devnet
  // never fires it (idle entries are 'unavailable' by construction,
  // and devnet has its own note). Returns null unless at least one
  // funded holding is missing-priced.
  const noMarketPriceNames = useMemo((): string[] | null => {
    if (devnetEnabled) return null;
    if (pricesState.status !== 'ready') return null;
    const names: string[] = [];
    let veto = false;
    const scanNative = (
      map: Partial<Record<string, BalanceState>> | Record<string, BalanceState>,
      chains: readonly string[],
      watchOnly: boolean,
    ) => {
      for (const chain of chains) {
        if (veto) return;
        const balance = (map as Record<string, BalanceState>)[chain];
        if (balance === undefined || isNeverFetchable(balance)) continue;
        const suffix = watchOnly ? ' (watch-only)' : '';
        if (
          balance.status === 'loading' ||
          balance.status === 'unavailable' ||
          balance.status === 'error'
        ) {
          veto = true;
          return;
        }
        if (balance.status === 'zero') continue;
        if (balance.value === undefined) {
          veto = true;
          return;
        }
        if (balance.value === '0') continue;
        const entry = pricesState.entries[chain as (typeof heroChains)[number]];
        if (entry === undefined || entry.status !== 'unavailable') {
          veto = true;
          return;
        }
        names.push(
          chainConfig(chain as (typeof heroChains)[number]).displayName + suffix,
        );
      }
    };
    const scanTokens = (
      map: Record<string, BalanceState> | undefined,
      watchOnly: boolean,
      chains: readonly ChainId[] | null,
    ) => {
      for (const token of tokenList) {
        if (veto) return;
        if (chains !== null && !chains.includes(token.chain)) continue;
        const balance = (map ?? {})[tokenKey(token.chain, token.contract)];
        if (balance === undefined || isNeverFetchable(balance)) continue;
        const suffix = watchOnly ? ' (watch-only)' : '';
        if (
          balance.status === 'loading' ||
          balance.status === 'unavailable' ||
          balance.status === 'error'
        ) {
          veto = true;
          return;
        }
        if (balance.status === 'zero') continue;
        if (balance.value === undefined) {
          veto = true;
          return;
        }
        if (balance.value === '0') continue;
        // A token price the feed has not settled yet is undecidable,
        // not missing — the token feed settles separately from the
        // native feed.
        if (tokenPricesState.status !== 'ready') {
          veto = true;
          return;
        }
        const entry =
          tokenPricesState.entries[tokenKey(token.chain, token.contract)];
        if (entry === undefined || entry.status !== 'unavailable') {
          veto = true;
          return;
        }
        names.push(
          token.name + ' (' + chainConfig(token.chain).displayName + ')' + suffix,
        );
      }
    };
    if (viewingVaultOnly) {
      scanNative(balances, heroChains, false);
      scanTokens(tokenBalances, false, heroChains);
    } else if (selectedWatchAddress !== undefined) {
      scanNative(selectedWatchNativeMap, selectedWatchHeroChains, true);
      scanTokens(selectedWatchTokenMap, true, selectedWatchChains);
    } else {
      scanNative(balances, heroChains, false);
      scanNative(watchBalances ?? {}, watchHeroChains, true);
      scanTokens(tokenBalances, false, null);
      scanTokens(watchTokenBalances, true, null);
    }
    if (veto || names.length === 0) return null;
    return names;
  }, [devnetEnabled, balances, watchBalances, watchHeroChains, heroChains, pricesState, tokenList, tokenBalances, watchTokenBalances, tokenPricesState, viewingVaultOnly, selectedWatchAddress, selectedWatchNativeMap, selectedWatchHeroChains, selectedWatchTokenMap, selectedWatchChains]);

  // Hero-switcher fix (D1/D8): the hero settles on the VIEWED
  // wallet's loading state, and the first paint never says
  // "Unavailable" — while nothing has settled yet, nextHero stays
  // null and the figure renders a loading skeleton instead (see
  // hasSettledHero below). The last-settled text is still held
  // across re-polls, so a refresh never flashes Unavailable.
  // Phase 7 (7B-2, progressive hero): while the viewed wallet is
  // still loading, the hero shows the settled-subset total (above)
  // as soon as one native balance has landed, instead of holding
  // the skeleton until the slowest chain settles.
  // Lane E (G6): the subset is a partial sum by construction, so it
  // carries the Partial badge and the still-loading note variant
  // from the first paint — a climbing figure with only a small
  // "Updating balances…" line presented a partial sum as final.
  // Lane E (G7): the freshness stamps and attribution hold their
  // last settled state across the poll instead of blanking the
  // moment a non-zero subset lands; on a first load there is no
  // last settled state, so they stay off until the hero settles.
  // A subset that totals to Unavailable never renders (see
  // hasProgressiveHero): the skeleton stays until something real
  // has landed. A subset that totals to $0.00 never renders either
  // (Lane D, 2026-12-11): an unlanded funded chain would read as a
  // false $0.00 in 36px bold.
  const progressiveHero: typeof lastHeroRef.current = {
    text: progressiveTotal.status === 'zero' ? '$0.00' : progressiveTotal.text,
    noPriceFeed: false,
    partialNote: true,
    quietNote: false,
    freshZeroNote: false,
    showAttribution: lastHeroRef.current.showAttribution,
    isPartial: true,
    showTimestamps: lastHeroRef.current.showTimestamps,
    priceError: null,
    balancesFailed: false,
    stale: false,
    updating: true,
  };
  // Lane E (live-caught, 2026-12-11): a settled $0.00 requires at
  // least one viewed balance to have actually landed. During
  // hydration every viewed balance can still be never-fetchable
  // (no address yet) with nothing loading, and the total reads
  // zero over that empty set — a funded watched wallet painted a
  // settled $0.00 for one frame. Hold the skeleton until a native
  // or token balance of the viewed wallet lands; a locked vault
  // keeps its Locked figure.
  const viewedTokenMaps =
    viewingVaultOnly
      ? [tokenBalances]
      : selectedWatchAddress !== undefined
        ? [selectedWatchTokenMap]
        : [tokenBalances, watchTokenBalances];
  const anyViewedBalanceLanded =
    viewedHeroBalances.some(
      (b) => b?.status === 'available' || b?.status === 'zero',
    ) ||
    viewedTokenMaps.some((map) =>
      Object.values(map ?? {}).some(
        (b) => b?.status === 'available' || b?.status === 'zero',
      ),
    );
  // The undecided shape: nothing landed and nothing has failed
  // either — every viewed balance is still never-fetchable (or
  // absent), so the wallet is hydrating, not empty or broken. A
  // real failure (error, or unavailable for a fetchable chain)
  // settles as Unavailable with its reason, as before.
  const hasViewedAddress =
    selectedWatchAddress !== undefined ||
    Object.values(vaultAddresses ?? {}).some((list) =>
      (list ?? []).some((address) => address !== ''),
    ) ||
    (!viewingVaultOnly &&
      Object.values(addresses ?? {}).some((list) =>
        (list ?? []).some((entry) => entry.address !== ''),
      ));
  const viewedBalancesUndecided =
    hasViewedAddress &&
    !anyViewedBalanceLanded &&
    viewedHeroBalances.every(
      (b) => b === undefined || isNeverFetchable(b),
    ) &&
    viewedTokenMaps.every((map) =>
      Object.values(map ?? {}).every(
        (b) => b === undefined || isNeverFetchable(b),
      ),
    );
  const nextHero: typeof lastHeroRef.current | null = viewedHeroLoading
    ? (hasProgressiveHero ? progressiveHero : null)
    : (displayTotal.status === 'zero' ||
        displayTotal.status === 'unavailable') &&
        !isLocked &&
        viewedBalancesUndecided
      ? null
      : (() => {
        // Round 2, item 6: in devnet mode the hero totals against idle
        // entries, never against live prices — test tokens are valueless,
        // so a funded test wallet must never show a dollar total. The
        // per-unit prices still show on the rows below.
        const total = displayTotal;

        switch (total.status) {
          case 'zero':
            // A zero total reads as a clean $0.00 even when some loads
            // failed (portfolioTotal reports that as zero + partial:
            // true). The failure is disclosed by a quiet note under
            // the hero, never by an alarming "(Partial)" on it — a
            // fresh wallet whose balances all loaded as zero must not
            // look broken. S2-03: while locked the note stays off —
            // the vault's balances cannot load by definition, so
            // "couldn't be checked" would blame a check failure for
            // what the lock causes; the locked hero names the lock
            // (figure + Unlock) instead.
            return {
              text: '$0.00',
              noPriceFeed: false,
              partialNote: false,
              quietNote: total.partial && !isLocked,
              // Fix-all Lane H, item 4b: a genuinely fresh $0.00 (every
              // balance loaded as zero, nothing failed) gets a quiet
              // note saying so — the partial case keeps its failure
              // note instead, never both.
              freshZeroNote: !total.partial,
              showAttribution: false,
              isPartial: false,
              showTimestamps: true,
              priceError: null,
              balancesFailed: false,
            };
          case 'total':
            return {
              text: total.text,
              noPriceFeed: false,
              partialNote: false,
              quietNote: false,
              freshZeroNote: false,
              showAttribution: true,
              isPartial: false,
              showTimestamps: true,
              priceError: null,
              balancesFailed: false,
            };
          case 'partial':
            return {
              // D4: the figure stays the plain number — the partial
              // state is a badge beside it, never a suffix that
              // wraps the 36px figure to two lines at 390px.
              text: total.text,
              noPriceFeed: false,
              partialNote: true,
              quietNote: false,
              freshZeroNote: false,
              showAttribution: true,
              isPartial: true,
              showTimestamps: true,
              priceError: null,
              balancesFailed: false,
            };
          case 'unavailable':
            return {
              text: 'Unavailable',
              noPriceFeed: true,
              partialNote: false,
              quietNote: false,
              freshZeroNote: false,
              showAttribution: false,
              isPartial: false,
              showTimestamps: false,
              priceError: sharedPriceError,
              // Balances failed, not (only) prices: the message below names
              // the balances as the cause of the missing total. The price
              // error is still surfaced when the feed itself failed too, so
              // a rate-limited feed is never hidden behind the balances
              // failure. Only when every hero balance failed is the cause
              // the balances; otherwise the total is missing for want of a
              // fresh price (a partial total needs at least one priced
              // balance).
              balancesFailed: allHeroFailed,
            };
        }
      })();

  const hero = nextHero ?? lastHeroRef.current;

  // Lane E (G3): which wallet the held hero belongs to. Switching
  // from a settled view to a still-loading one used to keep painting
  // the previous wallet's figure unmarked — a settled $0.00 vault
  // view followed by a loading funded watch view read as an empty
  // funded wallet. When the held figure belongs to another wallet
  // and the viewed wallet has no progressive figure yet, the hero
  // shows the loading skeleton instead. The cached seed belongs to
  // the default 'all' view.
  const lastHeroWalletRef = useRef<string>('all');
  const heldHeroIsOtherWallet =
    nextHero === null && lastHeroWalletRef.current !== heroWallet;

  useEffect(() => {
    if (nextHero !== null) {
      lastHeroRef.current = nextHero;
      lastHeroWalletRef.current = heroWallet;
    }
  }, [nextHero, heroWallet]);

  // Hero-switcher fix (D8): whether any hero has EVER settled.
  // Before the first settle the figure is a loading skeleton, never
  // the word "Unavailable" — the initial lastHeroRef text is only a
  // held value for mid-refresh, never a first paint.
  // Lane 3A: a cached figure counts as settled on the first paint —
  // the hero shows the figure, never the skeleton, while live data
  // loads behind it.
  const [hasSettledHero, setHasSettledHero] = useState(cachedHero !== null);
  useEffect(() => {
    if (nextHero !== null) {
      setHasSettledHero(true);
    }
  }, [nextHero]);

  // Lane 3A (perf, Rank 6): persist the settled 'All wallets' hero
  // total for the next open. Per-wallet totals (vault-only, one
  // watched wallet) are never cached — the cache holds exactly the
  // figure the default view shows. The key-guard makes the write
  // once per distinct figure, not once per render.
  const lastSavedHeroKeyRef = useRef<string | null>(null);
  useEffect(() => {
    // Lane E (G1, cache poisoning): save only a SETTLED total. This
    // effect used to fire for a progressive hero too and persisted
    // displayTotal — the full-input total — while a side was still
    // loading, where combineTotals reads zero + unavailable(loading)
    // as $0.00. That overwrote a good cached figure with a false
    // $0.00 (or an understated partial), which the next open then
    // seeded as the "Last known total".
    if (
      nextHero === null ||
      viewedHeroLoading ||
      heroWallet !== 'all' ||
      devnetEnabled ||
      isLocked
    ) {
      return;
    }
    if (displayTotal.status === 'unavailable') return;
    if (parseDollarAmount(displayTotal.text) === null) return;
    const key = `${heroFingerprint}|${displayTotal.text}|${displayTotal.minorUnits}|${displayTotal.partial}`;
    if (lastSavedHeroKeyRef.current === key) return;
    lastSavedHeroKeyRef.current = key;
    saveCachedHeroTotal({
      text: displayTotal.text,
      minorUnits: displayTotal.minorUnits,
      partial: displayTotal.partial,
      fetchedAtMs: Date.now(),
      fingerprint: heroFingerprint,
    });
  }, [nextHero, viewedHeroLoading, heroWallet, devnetEnabled, isLocked, displayTotal, heroFingerprint]);

  // Lane 3A: the fingerprint can complete after mount (watched
  // addresses arrive during hydration), so a cached figure that
  // matches only then still seeds the hero — but only while the hero
  // has never settled, never over a live figure.
  useEffect(() => {
    if (cachedHero === null || hasSettledHero || nextHero !== null) return;
    lastHeroRef.current = heldHeroFromCachedTotal(cachedHero);
    setHasSettledHero(true);
  }, [cachedHero, hasSettledHero, nextHero]);

  // 1B-F01: the hero animates once — <NumberTicker> owns the count
  // (strict bigint parse, Partial suffix, reduced-motion, restart
  // from the displayed value). The old useAnimatedHeroValue hook
  // counted the same value first (600 ms) and the ticker counted it
  // again (700 ms), so the hero settled at twice the intended time
  // and the two tweens could fight mid-flight. The hook is deleted;
  // the settled text goes straight to the ticker.
  // The toggle masks a real total only; "Unavailable" stays visible so
  // a missing total is never disguised as a hidden one.
  const heroText = isLocked ? 'Locked' : hideBalance && hero.text !== 'Unavailable' ? '••••••' : hero.text;
  // Deep Audit 4 (A-N5): the hero figure wraps mid-number at 390 px
  // once the formatted total passes ~12 digits ($58,223,251,379.56
  // wrapped across 3 lines, splitting the cents). Shrink the figure
  // by total length, down the display scale's own smaller steps, so
  // the whole number fits on one line — never below the 20px
  // title-sm floor. Non-numeric figures (Locked, ••••••,
  // Unavailable) are short and keep the full display size.
  const heroFigureSizeClass =
    heroText.length >= 23
      ? 'text-title-sm'
      : heroText.length >= 19
        ? 'text-title-md'
        : heroText.length >= 15
          ? 'text-title-lg'
          : 'text-display-lg';

  // Watch-only display programme: the hero address follows the
  // switcher — the vault's address, the selected watched address, or
  // the vault address with the watched one as the no-vault fallback
  // (as before) on "All wallets".
  // Hero-switcher fix (D5): on "All wallets" spanning MORE THAN ONE
  // watched wallet with no vault, there is no single address to show
  // — the old code showed the chain-order-first wallet's address
  // (Bitcoin, not the largest holding) as if it were the whole view.
  // The address row (and its banner) hide there; the split line
  // underneath already describes the aggregate honestly.
  const heroAddress =
    heroWallet === 'all' && !hasVault && watchedWallets.length > 1
      ? undefined
      : (selectedWatchAddress ??
        (viewingVaultOnly ? primaryAddress : (primaryAddress ?? watchAddress)));
  const heroAddressIsWatchOnly =
    selectedWatchAddress !== undefined ||
    (primaryAddress === undefined && watchAddress !== undefined);

  // P0-A (Lane E M8): the button's own label flips to "Copied" for 2 s
  // after a successful copy — no separate status line. A failed write
  // (e.g. a denied clipboard) flips to "Couldn't copy" for the same 2 s.
  const [copyLabel, setCopyLabel] = useState<'copy' | 'copied' | 'failed'>('copy');
  const copyTimerRef = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(copyTimerRef.current), []);
  async function copyPrimaryAddress(): Promise<void> {
    if (heroAddress === undefined) return;
    window.clearTimeout(copyTimerRef.current);
    try {
      await navigator.clipboard.writeText(heroAddress);
      setCopyLabel('copied');
    } catch {
      setCopyLabel('failed');
    }
    copyTimerRef.current = window.setTimeout(() => setCopyLabel('copy'), 2000);
  }

  // Hero-switcher fix (Phantom / Trust / OKX pattern): the switcher
  // is a BORDERLESS button — the current scope's name plus a chevron
  // — not a bordered native <select>, which read as an empty text
  // input at 80% of the card. The button is width-to-content and
  // always renders, even with one wallet: a single-wallet user
  // still sees a wallet identity in the hero, and tapping it opens
  // the wallet list with Add / Manage. Tap opens a bottom sheet on
  // mobile and a dropdown menu on desktop, listing each wallet with
  // its own real total (D1) — never an option that does not change
  // the figure it claims to control.
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const switcherButtonRef = useRef<HTMLButtonElement | null>(null);
  const switcherItemRefs = useRef<Array<HTMLButtonElement | HTMLAnchorElement | null>>([]);
  type HeroWalletOption = {
    value: string;
    label: string;
    detail?: string;
    totalText: string;
  };
  const vaultLabel = `My wallet — Account ${(vaultAccount?.account ?? 0) + 1}`;
  const walletCount = (hasVault ? 1 : 0) + watchedWallets.length;
  // Lane E (G4): a switcher-menu total for a side that is still
  // loading reads "Updating…", never the loading total itself —
  // combineTotals reads a zero side plus a still-loading funded
  // side as $0.00, so the menu used to print "All wallets $0.00"
  // during load. A settled side keeps its real figure (a settled
  // $0.00 vault beside a loading watch wallet is honest).
  const vaultSideLoading =
    heroBalances.some((b) => b?.status === 'loading') ||
    tokenList.some(
      (token) =>
        (tokenBalances ?? {})[tokenKey(token.chain, token.contract)]?.status ===
        'loading',
    );
  const watchSideLoading =
    watchHeroChains.some(
      (chain) => (watchBalances ?? {})[chain]?.status === 'loading',
    ) ||
    tokenList.some(
      (token) =>
        (watchTokenBalances ?? {})[tokenKey(token.chain, token.contract)]
          ?.status === 'loading',
    );
  const combinedSideLoading =
    (hasVault && vaultSideLoading) ||
    (hasWatchAddresses && watchSideLoading) ||
    (!hasVault && vaultSideLoading);
  const watchedWalletLoading = (address: string): boolean => {
    const chains = (watchedWalletChains.get(address.toLowerCase()) ?? []).filter(
      (chain) =>
        (hasVault ? watchHeroChains : watchOnlyOnlyHeroChains).includes(chain),
    );
    const nativeMap = hasVault ? (watchBalances ?? {}) : balances;
    const tokenMap = hasVault ? watchTokenBalances : tokenBalances;
    return (
      chains.some((chain) => nativeMap[chain]?.status === 'loading') ||
      tokenList.some(
        (token) =>
          chains.includes(token.chain) &&
          (tokenMap ?? {})[tokenKey(token.chain, token.contract)]?.status ===
            'loading',
      )
    );
  };
  const menuTotalText = (loading: boolean, total: HeroTotal | null | undefined): string =>
    loading ? 'Updating…' : total !== null && total !== undefined ? partText(total) : 'Unavailable';
  const heroOptions: HeroWalletOption[] = (() => {
    const options: HeroWalletOption[] = [];
    const multiple = walletCount > 1;
    if (multiple) {
      options.push({ value: 'all', label: 'All wallets', totalText: menuTotalText(combinedSideLoading, combinedTotal) });
    }
    if (hasVault) {
      options.push({
        value: multiple ? 'vault' : 'all',
        label: vaultLabel,
        totalText: menuTotalText(vaultSideLoading, vaultPart),
      });
    }
    for (const wallet of watchedWallets) {
      const total = watchedWalletTotals.get(wallet.address.toLowerCase());
      options.push({
        value: multiple ? `watch:${wallet.address.toLowerCase()}` : 'all',
        label: wallet.label !== '' ? wallet.label : shortenAddress(wallet.address),
        detail: 'Watch-only',
        totalText: menuTotalText(watchedWalletLoading(wallet.address), total),
      });
    }
    if (options.length === 0) {
      options.push({ value: 'all', label: 'All wallets', totalText: menuTotalText(combinedSideLoading, combinedTotal) });
    }
    return options;
  })();
  const heroButtonLabel = (() => {
    if (heroWallet === 'vault') return vaultLabel;
    if (selectedWatchAddress !== undefined) {
      const wallet = watchedWallets.find(
        (candidate) => candidate.address.toLowerCase() === selectedWatchAddress.toLowerCase(),
      );
      return wallet !== undefined
        ? (wallet.label !== '' ? wallet.label : shortenAddress(wallet.address))
        : shortenAddress(selectedWatchAddress);
    }
    // 'all': with more than one wallet the aggregate has its own
    // name; with exactly one, the button names that wallet.
    if (walletCount > 1) return 'All wallets';
    return heroOptions[0]?.label ?? 'All wallets';
  })();
  const closeSwitcher = () => {
    setSwitcherOpen(false);
    switcherButtonRef.current?.focus();
  };
  const selectHeroWallet = (value: string) => {
    setHeroWallet(value);
    closeSwitcher();
  };
  const focusSwitcherItem = (index: number) => {
    const items = switcherItemRefs.current;
    if (items.length === 0) return;
    const next = ((index % items.length) + items.length) % items.length;
    items[next]?.focus();
  };
  const onSwitcherItemKeyDown = (event: KeyboardEvent, index: number) => {
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      focusSwitcherItem(index + 1);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      focusSwitcherItem(index - 1);
    } else if (event.key === 'Home') {
      event.preventDefault();
      focusSwitcherItem(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      focusSwitcherItem(switcherItemRefs.current.length - 1);
    } else if (event.key === 'Escape') {
      event.preventDefault();
      closeSwitcher();
    }
  };

  // Detail+proportion programme: the three meta lines (attribution +
  // two freshness stamps) render as ONE line joined with " · " — on
  // desktop they were three stacked grey lines, on phones they ran
  // together into one wrapping paragraph with no separators. One
  // joined line reads the same at every width; only the parts that
  // exist are joined, so a missing stamp leaves no stray separator.
  // The stamps show for every SETTLED hero (showTimestamps),
  // including a settled $0.00 (hero-switcher fix, D9); the prices
  // stamp is the freshness signal for the total, the balances stamp
  // for the balances half (the 45 s poll keeps it moving).
  const heroMetaParts: string[] = [];
  // Deep-testing fixes (D-06): the attribution names the source that
  // actually served a fresh price. CoinGecko stays whenever any fresh
  // price came from it (its attribution is required when it is used);
  // when CoinGecko is blocked and a fallback (Coinbase, …) serves the
  // prices, the line names the fallback instead of crediting a
  // provider that served nothing. With no fresh price at all the
  // standing default stays.
  const freshPriceSources = new Set<PriceSource>();
  for (const entry of Object.values(pricesState.entries)) {
    if (entry.status === 'fresh') freshPriceSources.add(entry.quote.source);
  }
  for (const entry of Object.values(tokenPricesState.entries)) {
    if (entry.status === 'fresh') freshPriceSources.add(entry.quote.source);
  }
  // Batch 5a: name every source that served a fresh price —
  // CoinGecko first (its attribution is required when used), then
  // fallbacks and streamed venues (Binance/Bybit/OKX) — instead of
  // collapsing to CoinGecko alone and hiding the stream.
  const heroAttributionText =
    freshPriceSources.size === 0
      ? PRICE_ATTRIBUTION_TEXT
      : 'Powered by ' +
        [...freshPriceSources]
          .sort((a, b) =>
            a === 'CoinGecko' ? -1 : b === 'CoinGecko' ? 1 : a.localeCompare(b),
          )
          .join(' and ');
  if (hero.showAttribution) heroMetaParts.push(heroAttributionText);
  const heroPricesAtMs =
    pricesState.lastFetchedAtMs ??
    (hero.stale === true ? (cachedHero?.fetchedAtMs ?? null) : null);
  const heroBalancesAtMs =
    balancesUpdatedAtMs ??
    (hero.stale === true ? (cachedHero?.fetchedAtMs ?? null) : null);
  if (hero.showTimestamps && heroPricesAtMs !== null) {
    heroMetaParts.push(
      `Prices updated ${new Date(heroPricesAtMs).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', hour12: false })}`,
    );
  }
  if (hero.showTimestamps && heroBalancesAtMs !== null) {
    heroMetaParts.push(
      `Balances updated ${new Date(heroBalancesAtMs).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', hour12: false })}`,
    );
  }
  // Lane E (G3): the figure is a skeleton before the first settle,
  // and again when the held figure belongs to another wallet while
  // the viewed wallet is still loading with nothing landed yet.
  const showHeroSkeleton = !hasSettledHero || heldHeroIsOtherWallet;

  // Deep Audit 5 (Lane F1, E-N1/A-N7): the Assets toolbar — the "Add
  // token / Hide zero balances" row and the Tokens/NFTs switch — sat
  // under the sticky bottom nav at scroll 0 on phones (settled:
  // Add token 770-814, switch 831-875 @390; vault worst 859/920),
  // because the hero + Quick actions above it are ~690-780 px tall
  // and the nav covers the bottom 69 px. The toolbar must end at or
  // above y=775 at scroll 0 for every viewport height 844-968 and
  // every load state, so the hero and Quick actions compact below
  // desktop only (max-desktop:): tighter gaps and padding, 40 px
  // action discs, the meta lines wrapped to two, the Quick actions
  // heading hidden on phones (the section keeps its aria-label).
  // Desktop is untouched; no control is removed and every target
  // stays >= 36 px. Measured shift ~200 px (vault) / ~194 px
  // (watch-only); the toolbar lands at ~720/681 @390 settled.
  return (
    <div className="space-y-6 max-desktop:space-y-3">
      <h1 className="sr-only">Portfolio</h1>

      {/* P3-B (style B): the hero is a flat card — uniform 12px radius,
          1px hairline border, no hard shadow. The balance figure is
          Inter tabular numerals with NO yellow highlighter (the
          bawa-marker span is gone: the number the owner checks first
          must feel exact, not annotated). */}
      <div className="space-y-1 rounded-flat-lg border border-ink bg-paper p-4 max-desktop:space-y-0.5 max-desktop:p-3 desktop:p-5">
        {/* Hero-switcher fix: "Portfolio balance" is a small muted
            caption now, not a second heading — the wallet-name button
            below it is the title of the balance (Phantom's pattern:
            the name above the figure IS the control). The eye toggle
            stays in the caption row. */}
        <div className="flex items-center justify-between gap-3">
          <p className="text-sm font-medium leading-5 text-panel-text-muted">Portfolio balance</p>
          {/* UI polish programme (2026-12-08): the price card's three
              small icons at the right side top — eye (hide/unhide the
              balance, wired to the same toggle as before), scan (opens
              Send with the scanner up; the Scan tile left the quick
              actions below), and reload (refreshes prices and balances,
              replacing the two Refresh buttons that sat under the card).
              Small icon buttons (32px, 16px glyphs) with a 4px gap, so
              the row reads as icons, not as a second button row.
              S4: no local focus classes — the global :focus-visible
              2px ink outline in globals.css is the focus signal. */}
          <div className="flex shrink-0 items-center gap-1">
            <button
              type="button"
              aria-pressed={hideBalance}
              aria-label={hideBalance ? 'Show balance' : 'Hide balance'}
              title={hideBalance ? 'Show balance' : 'Hide balance'}
              onClick={() => toggleHideBalance()}
              className="flex size-8 items-center justify-center rounded-flat-sm text-ink hover:bg-sun"
            >
              {hideBalance ? (
                <BawaIcon name="eye-off" className="size-4" />
              ) : (
                <BawaIcon name="eye" className="size-4" />
              )}
            </button>
            {/* Lane C (F-02): the scan icon is a dead end for a
                watch-only view — it landed on /send?scan=1, where
                the Send screen says sending is impossible and no
                scanner opens. Same rule as the Send/Swap tiles
                below: a disabled icon with the reason, never a link
                to a page that cannot do the job. A vault view, or
                All wallets with a vault, keeps the link. */}
            {viewingWatchOnly ? (
              <button
                type="button"
                disabled
                aria-label="Scan QR code (unavailable for watch-only wallets)"
                title="Unavailable for watch-only wallets"
                className="flex size-8 cursor-not-allowed items-center justify-center rounded-flat-sm text-muted-foreground"
              >
                <BawaIcon name="scan" className="size-4" />
              </button>
            ) : (
              <Link
                to="/send?scan=1"
                aria-label="Scan QR code"
                title="Scan QR code"
                className="flex size-8 items-center justify-center rounded-flat-sm text-ink hover:bg-sun"
              >
                <BawaIcon name="scan" className="size-4" />
              </Link>
            )}
            <button
              type="button"
              aria-label="Refresh prices and balances"
              title="Refresh prices and balances"
              disabled={heroLoading || pricesLoading}
              onClick={() =>
                void (async () => {
                  await refreshPrices();
                  await refreshTokenPrices();
                  await refreshBalances({ force: true });
                  await refreshTokenBalances?.({ force: true });
                })()
              }
              className="flex size-8 items-center justify-center rounded-flat-sm text-ink hover:bg-sun disabled:opacity-50"
            >
              <BawaIcon
                name="refresh"
                className={`size-4 ${heroLoading || pricesLoading ? 'animate-spin' : ''}`}
              />
            </button>
          </div>
        </div>
        {/* Hero wallet switcher (Phantom's account switcher pattern) —
            a borderless button, not a bordered native select: the
            select read as an empty text input at 80% of the card.
            The button is width-to-content (name + chevron, ~120–
            200px at 390px), min-h-11, tight under the caption and
            above the figure — one visual group with the number it
            controls. It always renders, even with one wallet. Tap
            opens a bottom sheet on mobile / dropdown on desktop
            listing every wallet with its own real total, then Add /
            Manage. Never beside the header: only ~137px free there
            at 390px, too narrow for any wallet name. */}
        {/* Detail+proportion programme: the hero is two columns on
            desktop — the balance stack left, "At a glance" right —
            so the card reads as full instead of 73% empty. The
            caption row above stays full-width (the icon row belongs
            to the card, not to either column). Below desktop the
            panel is hidden and the stack is unchanged, so the phone
            hero keeps its Deep Audit 5 compaction. */}
        <div className="flex flex-col gap-1 desktop:flex-row desktop:gap-6">
          <div className="min-w-0 flex-1 space-y-1 max-desktop:space-y-0.5">
        <div className="relative pt-1 max-desktop:pt-0">
          <button
            type="button"
            id="hero-wallet"
            ref={switcherButtonRef}
            aria-haspopup="menu"
            aria-expanded={switcherOpen}
            aria-controls="hero-wallet-menu"
            aria-label="Choose wallet"
            onClick={() => setSwitcherOpen((open) => !open)}
            onKeyDown={(event) => {
              if (event.key === 'ArrowDown') {
                event.preventDefault();
                setSwitcherOpen(true);
              } else if (event.key === 'Escape' && switcherOpen) {
                event.preventDefault();
                closeSwitcher();
              }
            }}
            className="flex min-h-11 min-w-0 max-w-full items-center gap-1.5 rounded-flat-sm text-base font-semibold text-ink max-desktop:min-h-9"
          >
            <span className="min-w-0 truncate">{heroButtonLabel}</span>
            <BawaIcon
              name="chevron-down"
              className={`size-5 shrink-0 transition-transform ${switcherOpen ? 'rotate-180' : ''}`}
              aria-hidden="true"
            />
          </button>
          {switcherOpen && (
            <>
              <button
                type="button"
                aria-label="Close wallet menu"
                tabIndex={-1}
                className="fixed inset-0 z-40 cursor-default"
                onClick={() => closeSwitcher()}
              />
              <div
                id="hero-wallet-menu"
                role="menu"
                aria-label="Wallets"
                className="fixed inset-x-0 bottom-0 z-50 max-h-[70vh] overflow-y-auto rounded-t-flat-lg border border-ink bg-paper p-2 shadow-lg sm:absolute sm:inset-x-auto sm:bottom-auto sm:left-0 sm:top-full sm:mt-2 sm:w-[26rem] sm:max-w-[calc(100vw-2rem)] sm:rounded-flat-lg"
              >
                <div className="flex items-center justify-between px-3 pb-1 pt-2">
                  <p className="text-sm font-semibold text-ink">Wallets</p>
                  <button
                    type="button"
                    aria-label="Close wallet menu"
                    onClick={() => closeSwitcher()}
                    className="flex size-11 items-center justify-center rounded-flat-sm text-ink hover:bg-sun"
                  >
                    <BawaIcon name="close" className="size-5" aria-hidden="true" />
                  </button>
                </div>
                {heroOptions.map((option, index) => {
                  const selected = option.value === heroWallet;
                  return (
                    <button
                      key={option.value}
                      type="button"
                      role="menuitemradio"
                      aria-checked={selected}
                      ref={(element) => {
                        switcherItemRefs.current[index] = element;
                      }}
                      onClick={() => selectHeroWallet(option.value)}
                      onKeyDown={(event) => onSwitcherItemKeyDown(event, index)}
                      className="flex min-h-11 w-full items-center justify-between gap-3 rounded-flat-sm px-3 py-2.5 text-left hover:bg-sun"
                    >
                      <span className="flex min-w-0 items-center gap-2">
                        {selected ? (
                          <BawaIcon name="check" className="size-4 shrink-0" aria-hidden="true" />
                        ) : (
                          <span className="size-4 shrink-0" aria-hidden="true" />
                        )}
                        <span className="min-w-0 truncate text-base font-semibold text-ink">
                          {option.label}
                        </span>
                        {option.detail !== undefined ? (
                          <Badge size="sm" className="shrink-0 whitespace-nowrap">
                            Watch-only
                          </Badge>
                        ) : null}
                      </span>
                      <span className="shrink-0 tabular-nums text-sm text-panel-text-muted">
                        {hideBalance ? '••••••' : option.totalText}
                      </span>
                    </button>
                  );
                })}
                <div className="my-1 border-t border-border" aria-hidden="true" />
                <Link
                  to="/import-wallet"
                  role="menuitem"
                  ref={(element) => {
                    switcherItemRefs.current[heroOptions.length] = element;
                  }}
                  onClick={() => closeSwitcher()}
                  onKeyDown={(event) => onSwitcherItemKeyDown(event, heroOptions.length)}
                  className="flex min-h-11 w-full items-center rounded-flat-sm px-3 py-2.5 text-base font-semibold text-ink hover:bg-sun"
                >
                  Add wallet
                </Link>
                <Link
                  to="/wallets"
                  role="menuitem"
                  ref={(element) => {
                    switcherItemRefs.current[heroOptions.length + 1] = element;
                  }}
                  onClick={() => closeSwitcher()}
                  onKeyDown={(event) => onSwitcherItemKeyDown(event, heroOptions.length + 1)}
                  className="flex min-h-11 w-full items-center rounded-flat-sm px-3 py-2.5 text-base font-semibold text-ink hover:bg-sun"
                >
                  Manage wallets
                </Link>
              </div>
            </>
          )}
        </div>
        {/* UX-major Lane 2: break-words — a long total (whale wallet,
            "$12,345,678.90") wraps inside the card at 390 px instead
            of clipping past its edge; tabular-nums (break-ui) stops
            the digits jittering while the ticker counts; normal
            totals render exactly as before.
            Hero-switcher fix (D8): before the first settle the figure
            is a loading skeleton, never "Unavailable" in 36px bold.
            (D4): the Partial state is a badge on its own line under
            the figure, never a suffix that wraps the number. */}
        {showHeroSkeleton ? (
          <p role="status" aria-label="Loading balances" className="pt-1">
            <span className="block h-9 w-48 max-w-full animate-pulse rounded-flat-sm bg-ink/10" />
            <span className="mt-1 block text-xs leading-4 text-panel-text-muted">Loading balances…</span>
          </p>
        ) : (
          <>
            <p data-hero-total="true" aria-busy={hero.updating === true} className={`break-words tabular-nums ${heroFigureSizeClass} font-bold tracking-tight text-ink`}><NumberTicker text={heroText} /></p>
            {hero.isPartial && (
              <p className="pt-1 max-desktop:pt-0">
                <Badge size="sm" variant="secondary">Partial</Badge>
              </p>
            )}
            {hero.stale === true && (
              <p className="text-xs leading-4 text-panel-text-muted">Last known total — updating…</p>
            )}
            {hero.updating === true && (
              <p role="status" aria-live="polite" className="text-xs leading-4 text-panel-text-muted">Updating balances…</p>
            )}
            {/* Lane C (F-03): the total's scope, stated on the hero
                itself — it sums the tracked holdings only (natives
                on balance-capable chains plus the tracked token
                list), so an address that also holds untracked
                tokens reads far below its real net worth with no
                hint today (the watch address in the deep test: hero
                ~$20.5k vs ~$749k on Etherscan, all in tokens the
                wallet does not track). No discovery feed exists to
                price the untracked tail, so the honest fix is the
                label — the figure never presents as the whole
                net worth. */}
            <p className="text-xs leading-4 text-panel-text-muted">Tracked holdings only — other tokens this address holds are not counted.</p>
          </>
        )}
        {/* Watch-only display programme: the combined total, with the
            watched part shown separately (MetaMask Portfolio's
            pattern) — "Your wallets $X · Watched $Y" — so the two are
            never confused. Only on "All wallets" with both sides, and
            only once settled; mid-load it holds the last settled text
            (H1 fix above), never Unavailable.
            H1 (S1 H3): while hidden both parts read •••••• — the old
            line printed the exact amounts one line under a masked
            figure, so the toggle hid nothing. */}
        {hasSettledHero && heroWallet === 'all' && splitToShow !== null && !devnetEnabled && (
          <p className="text-sm leading-5 font-medium text-ink">
            {hideBalance
              ? 'Your wallets •••••• · Watched ••••••'
              : `Your wallets ${splitToShow.vault} · Watched ${splitToShow.watch}`}
          </p>
        )}
        {heroAddress !== undefined && (
          <div className="flex flex-wrap items-center gap-2 pt-1 max-desktop:pt-0">
            <span className="font-mono text-sm break-all text-ink" title={heroAddress}>
              {shortenAddress(heroAddress)}
            </span>
            {heroAddressIsWatchOnly ? (
              <Badge size="sm" className="whitespace-nowrap">Watch-only</Badge>
            ) : null}
            <Button
              type="button"
              variant="secondary"
              size="sm"
              aria-live="polite"
              className="max-desktop:h-9"
              onClick={() => void copyPrimaryAddress()}
            >
              {copyLabel === 'copied' ? 'Copied' : copyLabel === 'failed' ? "Couldn't copy" : 'Copy'}
            </Button>
          </div>
        )}
        {/* Watch-only display programme: the watching banner — the
            viewed wallet is watched-only, so it is labelled on the
            hero itself, not only in the rows below.
            Hero-switcher fix (D2): the banner never prints the
            address (or the label) — the switcher button above it and
            the address row beside it already name this wallet, and
            the old banner was the third copy of the same address in
            ~200px. It states only the consequence: view-only. */}
        {viewingWatchOnly && heroAddress !== undefined && (
          <p className="flex items-center gap-2 pt-1 text-sm font-medium text-ink max-desktop:pt-0">
            <BawaIcon name="eye" className="size-4 shrink-0" aria-hidden="true" />
            <span>View-only wallet — can&apos;t send.</span>
          </p>
        )}
        {!showHeroSkeleton && heroMetaParts.length > 0 ? (
          <p className="text-xs leading-4 text-panel-text-muted">{heroMetaParts.join(' · ')}</p>
        ) : null}
        {!showHeroSkeleton && hero.partialNote && (
          <p className="text-xs leading-4 text-panel-text-muted">
            {hero.updating === true
              ? 'Partial total — still loading, so this total may rise as balances land.'
              : 'Partial total — some balances or prices are missing. Failed balances count as 0, so this total may understate.'}
            {missingHoldings.length > 0
              ? ` Missing: ${missingHoldings.slice(0, 3).join('; ')}${missingHoldings.length > 3 ? `; and ${missingHoldings.length - 3} more` : ''}.`
              : ''}
          </p>
        )}
        {!showHeroSkeleton && hero.quietNote && (
          <p className="text-xs leading-4 text-panel-text-muted">Some balances couldn&apos;t be checked.</p>
        )}
        {/* (3) The fresh-zero note is the HD wallet's empty state. It
            must not say "Nothing here yet" while watched balances
            sit below it — with watch addresses present the dashboard
            is not empty, so the note (and its Receive CTA) stays off
            and the Watch-only section speaks for itself. The
            watch-only-only state never mounts this screen at all
            (Home renders Welcome there — app.tsx), so no
            watch-only-only copy belongs here. */}
        {!showHeroSkeleton && hero.freshZeroNote && !hasWatchAddresses && (
          <div className="space-y-2">
            <p className="text-xs leading-4 text-panel-text-muted">Nothing here yet.</p>
            <Button type="button" variant="secondary" size="sm" asChild>
              <Link to="/receive">Receive</Link>
            </Button>
          </div>
        )}
        {!showHeroSkeleton && hero.noPriceFeed && (
          <p className="text-xs leading-4 text-panel-text-muted">
            {isLocked
              ? 'Locked. Unlock to see balances.'
              : devnetEnabled
                ? 'Devnet test mode — test tokens have no market value, so there is no portfolio total. Live market prices show on each asset below.'
                : hero.balancesFailed
                  ? 'Balances could not be loaded, so the portfolio total is unavailable.'
                  : pricesState.status === 'idle'
                    ? 'No prices loaded yet. Use the reload icon above to refresh prices and see the portfolio total. Balances below are the exact amounts on each network.'
                    : noMarketPriceNames !== null
                      ? 'No market price is available for ' + formatNoMarketPriceNames(noMarketPriceNames) + ', so the portfolio total is unavailable. Balances below are the exact amounts on each network.'
                      : 'No fresh prices, so the portfolio total is unavailable. Balances below are the exact amounts on each network.'}
          </p>
        )}
        {!showHeroSkeleton && hero.priceError !== null && (
          <p className="text-xs leading-4 text-ink">
            {humanReasonMessage(hero.priceError, 'price')}
          </p>
        )}
        {/* UI polish programme (2026-12-08): the two Refresh buttons
            ("Refresh balances" and "Refresh prices") are gone — the
            reload icon in the price card's top-right row is the one
            refresh control now (it refreshes prices and balances).
            Only the locked-state Unlock stays here: S2-03, the hero
            Unlock is the dashboard's ONE primary action while locked. */}
        {isLocked ? (
          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="primary" asChild>
              <Link to="/lock">Unlock</Link>
            </Button>
          </div>
        ) : null}
        {/* Lane D3 (F2): "At a glance" on mobile — the desktop panel
            below is hidden below desktop, so phones never saw the
            counts at all (Lane C F2). This compact strip shows the
            same three stats in one row inside the hero card, so the
            phone hero keeps its Deep Audit 5 compaction: one short
            strip, not the tall desktop panel, and it never pushes
            the Assets toolbar under the sticky nav. Same gates as
            the desktop panel (unlocked, settled, not loading, stats
            present) and the same hide-balance masking on the
            largest chain's value. */}
        {!isLocked && hasSettledHero && !showHeroSkeleton && heroStatsToShow !== null ? (
          <div
            data-hero-stats-mobile
            aria-label="Portfolio at a glance"
            className="mt-2 border-t border-border pt-2 desktop:hidden"
          >
            <p className="text-xs font-semibold text-panel-text-muted">At a glance{viewedHeroLoading ? ' · Updating…' : ''}</p>
            <dl className="mt-1 grid grid-cols-3 gap-2">
              <div>
                <dt className="text-xs text-panel-text-muted">Chains with funds</dt>
                <dd className="text-sm font-semibold tabular-nums text-ink">{heroStatsToShow.chains}</dd>
              </div>
              <div>
                <dt className="text-xs text-panel-text-muted">Tokens held</dt>
                <dd className="text-sm font-semibold tabular-nums text-ink">{heroStatsToShow.tokens}</dd>
              </div>
              <div>
                <dt className="text-xs text-panel-text-muted">Largest chain</dt>
                <dd className="text-sm font-semibold tabular-nums text-ink">
                  {heroStatsToShow.largest === null
                    ? '—'
                    : hideBalance
                      ? `${chainConfig(heroStatsToShow.largest.chain).displayName} · ••••••`
                      : `${chainConfig(heroStatsToShow.largest.chain).displayName} · ${sumFiatUSD([heroStatsToShow.largest.minorUnits])}`}
                </dd>
              </div>
            </dl>
          </div>
        ) : null}
          </div>
          {/* Detail+proportion programme: "At a glance" — the counts
              and the largest single-chain holding behind the total, in the card's
              empty right half on desktop. The full panel is desktop
              only: below desktop the hero is already full-width and
              the panel would push the Assets toolbar under the sticky
              nav (Deep Audit 5 Lane F1); phones get the compact
              one-row strip above instead (Lane D3, Lane C F2).
              Hidden while locked (no balances to summarise)
              and until the hero has settled, so it never shows partial
              counts. The largest chain's value follows the
              hide-balance toggle, like the split line. */}
          {!isLocked && hasSettledHero && !showHeroSkeleton && heroStatsToShow !== null ? (
            <aside
              data-hero-stats
              aria-label="Portfolio at a glance"
              className="hidden w-[19rem] shrink-0 desktop:flex desktop:flex-col desktop:justify-center desktop:gap-2 desktop:border-l desktop:border-border desktop:pl-6"
            >
              <p className="text-xs font-semibold text-panel-text-muted">At a glance{viewedHeroLoading ? ' · Updating…' : ''}</p>
              <p className="flex items-baseline justify-between gap-3 text-sm">
                <span className="text-panel-text-muted">Chains with funds</span>
                <span className="font-semibold tabular-nums text-ink">{heroStatsToShow.chains}</span>
              </p>
              <p className="flex items-baseline justify-between gap-3 text-sm">
                <span className="text-panel-text-muted">Tokens held</span>
                <span className="font-semibold tabular-nums text-ink">{heroStatsToShow.tokens}</span>
              </p>
              <p className="flex items-baseline justify-between gap-3 text-sm">
                <span className="shrink-0 text-panel-text-muted">Largest chain</span>
                {heroStatsToShow.largest === null ? (
                  <span className="font-semibold text-ink">—</span>
                ) : (
                  // The value wraps rather than truncates — the
                  // chain name + value + share never fits the panel
                  // on one line, and a clipped figure is worse than
                  // a two-line row.
                  <span className="text-right font-semibold tabular-nums text-ink">
                    {hideBalance
                      ? `${chainConfig(heroStatsToShow.largest.chain).displayName} · ••••••`
                      : `${chainConfig(heroStatsToShow.largest.chain).displayName} · ${sumFiatUSD([heroStatsToShow.largest.minorUnits])}${
                          !viewedHeroLoading && displayTotal.minorUnits > 0
                            ? ` · ${((heroStatsToShow.largest.minorUnits / displayTotal.minorUnits) * 100).toFixed(1)}%`
                            : ''
                        }`}
                  </span>
                )}
              </p>
            </aside>
          ) : null}
        </div>
      </div>
      {/* S2-01 (single-column stacked, polished): the actions are one
          labelled full-width section below the hero at every width —
          one row of five at desktop, two rows (three + two) below it.
          The breakpoint is `desktop`, not `sm`: below the 980px shell
          breakpoint the app frame is capped at 430px (app.tsx), so
          five across there squeezes the 56px discs into 59px tiles —
          seen live at 768. At desktop the strip has room (159px a
          tile at 1280). No right column beside the hero. */}
      <section aria-label="Quick actions" className="space-y-3 max-desktop:space-y-2">
        <h2 className="font-semibold text-ink max-desktop:hidden">Quick actions</h2>
        <div
          className={`grid grid-cols-3 gap-2 ${anyBuyProviderUsable() ? 'desktop:grid-cols-5' : 'desktop:grid-cols-4'}`}
        >
        {/* P3-B (style B): the action tiles are flat — one icon + one
            word each, 1px hairline border, uniform 8px radius, flat
            sun disc (no 2px ink border, no wobble). P0 made them
            functional; this is the polished shape. */}
        {ACTION_LINKS.filter(
          ({ label }) =>
            isTemplateActionEnabled(label) &&
            (label !== 'Buy' || anyBuyProviderUsable()),
        ).map(({ to, icon, label }) => {
          // Watch-only display programme (Trust Wallet's rule): Send
          // and Swap are never offered as if spendable from a watched
          // wallet — they render disabled, with the reason on hover,
          // instead of landing on an honest-but-dead empty state. Buy
          // (when a provider is configured) stays: a purchase
          // delivers to the watched address.
          // Receive and Copy stay: the only actions that make sense.
          // Phase 8: a template-switched-off action is filtered out
          // above instead — the feature does not exist in this build.
          const unavailable =
            viewingWatchOnly && (label === 'Send' || label === 'Swap');
          const inner = (
            <>
              {/* UX-major Lane 2 (break-ui, measured first-hand): the 56 px
                  discs overflow their 49.6 px tracks at 320 px viewport
                  (page +14 px) — below desktop they render at 40 px, which
                  fits the track with the label. Deep Audit 5 Lane F1:
                  the 40 px discs (plus the hero compaction above) move the
                  Assets toolbar above the sticky nav at scroll 0.
                  Detail+proportion programme: a disabled tile reads as
                  intentionally off, not broken — the disc is the muted
                  surface with a muted icon and the label is muted, and
                  the tile keeps full opacity (the old whole-tile 40%
                  fade washed the disc and the label together, so the
                  pair read as a rendering fault next to the solid
                  tiles). The reason stays visible under the row. */}
              <span className={`flex size-14 items-center justify-center rounded-flat-sm border border-ink max-desktop:size-10 ${unavailable ? 'bg-muted text-muted-foreground' : 'bg-sun text-ink'}`}>
                {icon}
              </span>
              <span className={`text-xs leading-4 font-medium ${unavailable ? 'text-muted-foreground' : 'text-ink'}`}>{label}</span>
            </>
          );
          const tileClassName =
            'flex cursor-pointer flex-col items-center gap-2 rounded-flat-sm border border-ink bg-paper py-1 hover:bg-sun/50 active:bg-sun';
          return unavailable ? (
            <button
              key={to}
              type="button"
              disabled
              title="Unavailable for watch-only wallets"
              aria-label={`${label} (unavailable for watch-only wallets)`}
              className={`${tileClassName} disabled:cursor-not-allowed`}
            >
              {inner}
            </button>
          ) : (
            <Link key={to} to={to} className={tileClassName}>
              {inner}
            </Link>
          );
        })}
        {/* P1 item 6: the sixth money action copies the same primary
            address as the hero Copy button above (same label flip to
            "Copied" — one shared state, one address). Disabled with
            no address to copy (locked vault): 40% opacity, never
            dashed, per the Lane T button system. */}
        <button
          type="button"
          disabled={heroAddress === undefined}
          aria-live="polite"
          onClick={() => void copyPrimaryAddress()}
          className="flex cursor-pointer flex-col items-center gap-2 rounded-flat-sm border border-ink bg-paper py-1 hover:bg-sun/50 active:bg-sun disabled:cursor-not-allowed disabled:opacity-40"
        >
          <span className="flex size-14 items-center justify-center rounded-flat-sm border border-ink bg-sun text-ink max-desktop:size-10">
            <BawaIcon name="copy" className="size-6" />
          </span>
          <span className="text-xs leading-4 font-medium text-ink">
            {copyLabel === 'copied' ? 'Copied' : copyLabel === 'failed' ? "Couldn't copy" : 'Copy'}
          </span>
        </button>
        </div>
        {/* Deep Audit 2 (U-TILE): the disabled tiles used to explain
            themselves only via hover title — on a phone there is no
            hover, so greyed Send/Swap/Scan looked broken with no
            explanation. The reason is visible under the row now. */}
        {viewingWatchOnly ? (
          <p className="text-sm text-muted-foreground">
            Send and Swap need a wallet that can sign — this one is watch-only.
          </p>
        ) : null}
      </section>

      {/* §5.7 (U2a): Recent Activity is back beside the Tokens list,
          how it was before — a two-column desktop layout (assets
          left, activity right), stacking with activity directly after
          the list on phones. §5.6 (U2a): the Tokens/NFTs switch sits
          under the header, same row, same level; the NFTs view is the
          honest empty state until an indexer exists. §5.5 (U2a): no
          Breakdown section — see the note where its memo was. */}
      <div className="grid grid-cols-[minmax(0,1fr)] gap-6 desktop:grid-cols-[minmax(0,1fr)_26rem] desktop:items-start">
          {/* Deep Audit 2 (U-OVF): the grid had no base-breakpoint
              column, so the implicit single column was `auto` and
              sized to the largest min-content contribution — the
              page measured 470px at a 390px viewport. The capped
              base track plus min-w-0 on the section below keeps the
              dashboard inside the viewport at 390/412px. */}
          <section aria-label="Assets" className="min-w-0">
            {/* UX-major Lane 2: the row wraps below 360 px — at 320 px
                "Assets" + the three controls are ~300 px against 280 px of
                room, and the row ran past the viewport edge (probe:
                dashboard@320 overflow +14). */}
            {/* Bug-hunt v2 (D-F1 follow-up): the outer wrap alone did
                not fix it — the inner controls div was shrink-0 at
                351 px wide, so on its own wrapped line it still ran
                past the edge (probe: +7 at 360 px, +47 at 320 px).
                The controls now wrap internally too. */}
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="font-semibold text-ink">Assets</h2>
              <div className="flex min-w-0 flex-wrap items-center gap-2">
                <Button
                  type="button"
                  onClick={() => setAddTokenOpen(true)}
                  variant="secondary"
                  size="sm"
                >
                  Add token
                </Button>
                <Button
                  type="button"
                  aria-pressed={hideZero}
                  onClick={() => setHideZero((current) => !current)}
                  variant="filter"
                  size="sm"
                >
                  Hide zero balances
                </Button>
                {/* H1 (S1 H7): the Activity destination is the Recent
                    activity section's own "See all" link now, not a
                    third control in this filter row — a navigation
                    link must not masquerade as a filter. */}
              </div>
            </div>
            {/* §5.6 (U2a): Tokens and NFTs, same row, same level —
                tapping one switches the view. */}
            <div className="mt-3">
              <TokensNftsSwitch value={assetTab} onChange={setAssetTab} />
            </div>
            {assetTab === 'tokens' ? (
              <>
                {/* P1 (Lane S4, P0-C follow-up): the list-level retry —
                    the dashboard renders AssetRows directly, so the line
                    lives here as well as on the Assets screen. */}
                <div className="mt-3">
                  <FailedBalancesRetry />
                </div>
                <Card className="mt-3">
                  {devnetEnabled && (
                    <p className="border-b px-4 pt-4 text-base text-ink">
                      Devnet: 56 test networks (sends work on 4). No total — test tokens have no value. Prices below are live market prices.
                    </p>
                  )}
                  {/* Deep Audit 4 (E-F4 unification, Option A): the
                      section total is the dashboard's watched-side
                      total (see viewedWatchTotalMinorUnits), held at
                      null until the hero has settled its first
                      figure — both tickers then mount in the same
                      commit with the same target. Without the hold,
                      the section ticker could mount at an earlier,
                      lower target than the hero ticker, and each
                      ticker restarting from its own displayed value
                      (DA-128c) preserves that gap for the whole load
                      burst — the $2,369 mid-load divergence seen in
                      one 1280 probe run. */}
                  <AssetRows hideLockedUnlock hideZero={hideZero} hideBalance={hideBalance} onShowAll={() => setHideZero(false)} prices={pricesState.entries} pricesNowMs={Date.now()} pricesLoading={pricesLoading} pricesSettled={pricesSettled} tokenPrices={tokenPricesState.entries} tokenPricesNowMs={Date.now()} tokenPricesLoading={tokenPricesLoading} tokenPricesSettled={tokenPricesSettled} heroUpdating={viewedHeroLoading} watchTotalMinorUnits={hasSettledHero ? viewedWatchTotalMinorUnits : null} walletFilter={viewingVaultOnly ? 'vault' : selectedWatchAddress !== undefined ? { kind: 'watch', address: selectedWatchAddress } : 'all'} onRefreshPrices={() => { refreshPrices(); refreshTokenPrices(); }} />
                </Card>
              </>
            ) : (
              <div className="mt-3">
                <NftEmptyState />
              </div>
            )}
            <AddTokenDialog open={addTokenOpen} onOpenChange={setAddTokenOpen} />
          </section>
          {/* H1 (S1 H7): the activity preview renders at every width
              now. It used to be hidden on phones while desktop showed
              it. One instance, one feed — beside the list on desktop,
              directly after it on phones. */}
          <RecentActivity
            limit={16}
            hideBalance={hideBalance}
            chains={selectedWatchAddress !== undefined ? selectedWatchChains : undefined}
          />
      </div>

    </div>
  );
}
