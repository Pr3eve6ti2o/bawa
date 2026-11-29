import { lazy, Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { BawaIcon, type BawaIconName } from '../ui/components/icons';
import { BawaLoading } from '../ui/components/loading';
import { BrowserRouter, Link, Navigate, NavLink, Outlet, Route, Routes, useLocation, useNavigate } from 'react-router';
import { DashboardScreen } from '../screens/dashboard';
import { WelcomeScreen } from '../screens/welcome';
// Hot routes are eager imports (Rabby pattern): the live browser showed
// the first click on /assets/:chain, /security and /create-wallet
// rendering the previous screen while the lazy chunk loaded. These
// three screens ship in the main bundle so the first navigation renders
// immediately; every other route stays code-split below.
import { AssetDetailScreen } from '../screens/asset-detail';
import { CreateWalletScreen } from '../screens/create-wallet';
import { SecuritySettingsScreen } from '../screens/security-settings';

const loadImportWallet = () =>
  import('../screens/import-wallet').then((m) => ({
    default: m.ImportWalletScreen,
  }));
const ImportWalletScreen = lazy(loadImportWallet);
// S3-A (P1 item 8): one Backup screen — the Recovery phrase tab and
// the Backup shares tab live in screens/backup.tsx. The old
// /backup-shares route redirects to /mnemonic-backup?tab=shares below,
// so the Security link and any saved link still land on the right tab.
const loadBackup = () =>
  import('../screens/backup').then((m) => ({
    default: m.BackupScreen,
  }));
const BackupScreen = lazy(loadBackup);
const loadAssetList = () =>
  import('../screens/asset-list').then((m) => ({ default: m.AssetListScreen }));
const AssetListScreen = lazy(loadAssetList);
const loadReceive = () =>
  import('../screens/receive').then((m) => ({ default: m.ReceiveScreen }));
const ReceiveScreen = lazy(loadReceive);
const loadSend = () =>
  import('../screens/send').then((m) => ({ default: m.SendScreen }));
const SendScreen = lazy(loadSend);
const loadTransactionHistory = () =>
  import('../screens/transaction-history').then((m) => ({
    default: m.TransactionHistoryScreen,
  }));
const TransactionHistoryScreen = lazy(loadTransactionHistory);
const loadTransactionDetail = () =>
  import('../screens/transaction-detail').then((m) => ({
    default: m.TransactionDetailScreen,
  }));
const TransactionDetailScreen = lazy(loadTransactionDetail);
const loadTrackTransaction = () =>
  import('../screens/track-transaction').then((m) => ({
    default: m.TrackTransactionScreen,
  }));
const TrackTransactionScreen = lazy(loadTrackTransaction);
const loadNetworkSelection = () =>
  import('../screens/network-selection').then((m) => ({
    default: m.NetworkSelectionScreen,
  }));
const NetworkSelectionScreen = lazy(loadNetworkSelection);
const loadWalletManagement = () =>
  import('../screens/wallet-management').then((m) => ({
    default: m.WalletManagementScreen,
  }));
const WalletManagementScreen = lazy(loadWalletManagement);
const loadAddressBook = () =>
  import('../screens/address-book').then((m) => ({
    default: m.AddressBookScreen,
  }));
const AddressBookScreen = lazy(loadAddressBook);
// Repo-survey follow-through Lane 3: price alerts (owner-named 24th
// UX point) — a lazy route like the others, its own chunk.
const loadPriceAlerts = () =>
  import('../screens/price-alerts').then((m) => ({
    default: m.PriceAlertsScreen,
  }));
const PriceAlertsScreen = lazy(loadPriceAlerts);
// Lane 6 (UX-major programme): the Swap screen is a lazy route like
// the others — its own chunk, never in the main bundle. Quotes only;
// nothing in it signs or broadcasts.
const loadSwap = () =>
  import('../screens/swap').then((m) => ({ default: m.SwapScreen }));
const SwapScreen = lazy(loadSwap);

// Route-chunk preloading (MetaMask's preload pattern): hovering or
// focusing a nav link starts loading that route's chunk, so the click
// itself renders at once. The desktop sidebar (sidebar-nav.tsx) can
// reuse this export. A failed preload is swallowed — it must never
// break navigation, and the click itself still loads the chunk.
const loadLock = () =>
  import('../screens/lock').then((m) => ({ default: m.LockScreen }));
const LockScreen = lazy(loadLock);

const ROUTE_PRELOADERS: Readonly<Record<string, () => Promise<unknown>>> = {
  '/import-wallet': loadImportWallet,
  '/mnemonic-backup': loadBackup,
  '/assets': loadAssetList,
  '/receive': loadReceive,
  '/send': loadSend,
  '/transactions': loadTransactionHistory,
  '/track': loadTrackTransaction,
  '/networks': loadNetworkSelection,
  '/wallets': loadWalletManagement,
  '/address-book': loadAddressBook,
  '/alerts': loadPriceAlerts,
  '/swap': loadSwap,
  '/lock': loadLock,
};

const preloadedRoutes = new Set<string>();

function preloadRoute(to: string): void {
  const firstSegment = `/${to.split('/').filter(Boolean)[0] ?? ''}`;
  const loader = ROUTE_PRELOADERS[to] ?? ROUTE_PRELOADERS[firstSegment];
  if (!loader || preloadedRoutes.has(to)) return;
  preloadedRoutes.add(to);
  loader().catch(() => {
    // A failed preload is not fatal: the navigation retries the import,
    // so allow a later hover to try again.
    preloadedRoutes.delete(to);
  });
}
import { WalletProvider, useWallet } from '../state/wallet-context';
import { useDevnetToggle } from '../state/use-devnet-toggle';
import { appBasePath } from '../wallet/payment-links';
import { displayAccountName } from '../wallet/account-names';
import { ErrorBoundary } from './error-boundary';
import { Toaster } from '../ui/components/sonner';
import { SidebarNav } from './sidebar-nav';

// P1 (Lane S1): the bottom nav is 5 slots — Home, Assets, Receive,
// Send, Activity — and the More button is gone. Activity is the
// Transactions screen, renamed to match the dashboard's word for it.
// The More menu's remaining items live under the header
// "Account 1 ›" → Wallets screen; Track lives inside Transactions.
const tabs: ReadonlyArray<{ to: string; label: string; icon: BawaIconName }> = [
  { to: '/', label: 'Home', icon: 'home' },
  { to: '/assets', label: 'Assets', icon: 'coins' },
  { to: '/receive', label: 'Receive', icon: 'receive' },
  { to: '/send', label: 'Send', icon: 'arrow-up-right' },
  { to: '/transactions', label: 'Activity', icon: 'activity' },
];

function HomeScreen() {
  const { vaultState, addresses, hydrating } = useWallet();
  // Watch-only-only: no vault, but watched addresses exist. The dashboard
  // already shows the watched balances (lane C), so route there instead
  // of Welcome — and don't decide until hydration has read the stored
  // xpubs, or Welcome flashes briefly before the dashboard takes over.
  const hasWatchAddresses = useMemo(
    () => Object.values(addresses ?? {}).some((list) => (list ?? []).length > 0),
    [addresses],
  );

  if (hydrating) return <BawaLoading />;
  return vaultState === 'no-vault' && !hasWatchAddresses ? <WelcomeScreen /> : <DashboardScreen />;
}

// Outlet wrapper class for a route path, or null when the screen
// renders directly in <main> with no wrapper. Narrow task screens get
// a local 480px cap inside the content frame; /assets itself stays
// full-width, only /assets/<chain> is narrow. Welcome self-caps in
// welcome.tsx (it also renders on the home route).
// Desktop (desktop-layout-v2 + follow-up): the screens below widen to
// full content width at desktop: (980px, the shell breakpoint), where
// each lays out in two columns
// (/assets/:chain, /send, /receive, /import-wallet,
// /mnemonic-backup, alongside the existing /create-wallet, /security,
// /lock). Below desktop: every one of them keeps the 480px cap: the mobile
// layout is untouched.
// /swap (added after the tag) keeps HEAD's 480px cap
// at desktop: too — it was never widened there.
// P10: matching runs on the path with trailing slashes stripped.
// GitHub Pages redirects /bawa/assets to /bawa/assets/, and the
// trailing slash used to match startsWith('/assets/') and wrap the
// asset LIST in the 480px cap. Exported so unit tests can pin the
// classification without mounting the app.
export function outletWrapperClass(pathname: string): string | null {
  const normalized = pathname.replace(/\/+$/, '') || '/';
  const isChainDetail = /^\/assets\/[^/]+$/.test(normalized);
  const isNarrow =
    ['/send', '/receive', '/swap', '/import-wallet', '/mnemonic-backup'].includes(
      normalized,
    ) || isChainDetail;
  const isWideAtDesktop =
    [
      '/create-wallet',
      '/security',
      '/lock',
      '/send',
      '/receive',
      // S11 (polish lane F1): /swap used to be narrow-only, so at
      // 1280 its form was a 480px column in a 1024px page (~40% dead
      // space). The Swap screen is a two-column grid at desktop now
      // (form + quote side by side), so it joins the wide list: the
      // 480px cap stays on phones, desktop is uncapped.
      '/swap',
      '/import-wallet',
      '/mnemonic-backup',
    ].includes(normalized) || isChainDetail;
  if (!isNarrow && !isWideAtDesktop) return null;
  return isWideAtDesktop
    ? 'mx-auto w-full max-w-[480px] desktop:max-w-none'
    : 'mx-auto w-full max-w-[480px]';
}

// The header network pill (UI/UX fixes, item 2): the Mainnet/Devnet
// indicator in the app header is a button, not a label. Tapping it
// switches the wallet between mainnet and devnet — the same mode flag
// the Networks screen's DevnetSetting switch flips — and back again.
// Same pill look, same place, no restyle: the button keeps the exact
// classes the old span had. Used in both headers (desktop + mobile).
//
// Disabled with no vault (the DevnetSetting rule: there is nothing to
// re-derive). A failed toggle is announced to assistive technology and
// kept on the button's title; the visible error copy lives on the
// Networks screen's DevnetSetting, which shows the same failure.
export function NetworkModePill() {
  // Fix-all Lane H, item 12: the toggle state lives in
  // useDevnetToggle, shared with the Networks screen's DevnetSetting.
  const { devnetEnabled, disabled, actionError, toggle } = useDevnetToggle();

  async function handleToggle() {
    await toggle(!devnetEnabled);
  }

  // UX-major Lane 2 (DESIGN-SYSTEM §2.5): the pill is a thumb-sized
  // 44 px control now (it was 24 px with a 10 px label — below both the
  // touch rule and the 11 px readability floor). Same sun fill, 1 px
  // hairline border since P3-B, and bold label; text-xs (12 px) is the
  // smallest token at or above the floor. The header is 72 px, so a
  // 44 px pill fits as built.
  return (
    <>
      <button
        type="button"
        aria-pressed={devnetEnabled}
        aria-label={devnetEnabled ? 'Switch to mainnet' : 'Switch to devnet'}
        title={
          actionError ??
          (devnetEnabled
            ? 'Devnet test mode. Tap to switch back to mainnet'
            : 'Mainnet. Tap to switch to devnet test mode.')
        }
        disabled={disabled}
        onClick={() => {
          void handleToggle();
        }}
        className="flex h-11 shrink-0 items-center rounded-flat-sm border border-ink bg-sun px-3 text-xs font-bold text-ink disabled:opacity-60"
      >
        {devnetEnabled ? 'Devnet test mode' : 'Mainnet'}
      </button>
      {actionError !== null && (
        <span role="alert" className="sr-only">
          {actionError}
        </span>
      )}
    </>
  );
}

function AppLayout() {
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const { vaultState, vaultAccount, vaultAccountNames, addresses } = useWallet();
  // Watch-only-only: no vault, but watched addresses exist — the header
  // says "Watch-only" (linking to /wallets) instead of "No wallet".
  const hasWatchAddresses = useMemo(
    () => Object.values(addresses ?? {}).some((list) => (list ?? []).length > 0),
    [addresses],
  );
  const location = useLocation();
  const pathname = location.pathname;
  const navigate = useNavigate();
  const prevVaultState = useRef(vaultState);
  // Lock-with-return-to (Rabby `/unlock?from=`, MetaMask `state.from`).
  // The key is duplicated in lock.tsx; keep the two in sync.
  // Use sessionStorage, not localStorage, so the target dies with the tab.
  useEffect(() => {
    if (location.pathname === '/lock') return;

    try {
      sessionStorage.setItem(
        'bawa-lock-return-to',
        `${location.pathname}${location.search}`,
      );
    } catch {
      // Private mode: the lock screen falls back to `/`.
    }
  }, [location]);

  useEffect(() => {
    const wasUnlocked = prevVaultState.current === 'unlocked';
    prevVaultState.current = vaultState;

    // Focused and restore flows retain state and handle locks themselves.
    if (
      wasUnlocked &&
      vaultState === 'locked' &&
      !['/lock', '/send', '/create-wallet', '/import-wallet'].includes(pathname)
    ) {
      navigate('/lock');
    }
  }, [vaultState, pathname, navigate]);
  // Focused flows hide the navigation chrome (Safe PageLayout pattern):
  // the create-wallet flow, the send flow, and the lock screen. Backup
  // is NOT one (F3, polish S4 I-06): it is a settings screen, and
  // hiding the chrome there stranded the user with only a "Back to
  // wallet" link at the bottom of a long page. Leaving mid-reveal is
  // safe — the words live in panel state and are dropped on unmount.
  // /lock IS one (F3, polish S4 I-30): a lock screen with live
  // sidebar/bottom nav lets the user walk straight back into the
  // wallet, so the gate is decorative. Send review is a state inside
  // /send rather than its own route, so the whole /send flow hides
  // the nav; the review step sits inside it. The desktop header
  // stays: it carries the account context and the Mainnet pill, not
  // navigation — except on /lock, where the account link is also
  // de-linked below (it would be the same bypass through the header).
  const isFocusedFlow =
    pathname === '/create-wallet' ||
    pathname === '/send' ||
    pathname === '/lock';
  // The outlet wrapper class for this route (see outletWrapperClass):
  // null when the screen renders directly in <main>, otherwise the
  // 480px phone cap that widens at desktop: for the task screens.
  const wrapperClass = outletWrapperClass(pathname);
  // F3 (polish, I-30): on /lock the account name is plain text, not a
  // link to /wallets — the header link is the same bypass as the nav
  // chrome, through the header instead of the sidebar.
  const isLockRoute = pathname === '/lock';
  const accountLabel =
    vaultState === 'no-vault'
      ? hasWatchAddresses
        ? 'Watch-only'
        : 'No wallet'
      : displayAccountName(vaultAccount.account, vaultAccountNames ?? {});

  return (
    <div className="min-h-dvh bg-paper sm:py-6 desktop:py-0">
      {/* UX-major Lane 2: skip link (WCAG 2.4.1) — first focusable
          element, visible on focus, jumps to #main-content below. The
          focus classes are minimal on purpose: the global :focus-visible
          rule supplies the 2 px ink outline + wavy coral underline, and
          the text inherits ink on paper. */}
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:z-50 focus:py-3"
      >
        Skip to content
      </a>
      {/* Desktop shell is full-bleed at desktop: (980px): below desktop: the app is a centred
          430px phone frame, but at desktop: the frame used to cap at 1440px, so
          on a 1919px viewport the content column sat in the left ~1230px
          with dead paper on the right. The content column itself still
          caps for readability (see <main>); it just grows with the
          window now. At 1440px and below nothing changes: the cap never
          bound there. */}
      <div className="mx-auto flex min-h-dvh w-full max-w-[430px] flex-col bg-paper text-ink sm:min-h-[720px] sm:rounded-flat-lg sm:border sm:border-ink desktop:max-w-none desktop:flex-row desktop:rounded-none desktop:border-0 desktop:min-h-dvh">
        {!isFocusedFlow && (
          <aside
            className={
              // The shell owns the sidebar width (and its transition);
              // SidebarNav fills it with w-full. No border here:
              // SidebarNav draws the single border-r-2 itself, and a
              // duplicate shell border would shrink this aside's content
              // box by 2px and re-overflow the inner sidebar.
              'hidden shrink-0 transition-[width] duration-200 desktop:block desktop:bg-paper ' +
              (sidebarCollapsed ? 'desktop:w-[72px]' : 'desktop:w-[224px]')
            }
          >
            {/* overflow-x-hidden is the guard: overflow-y-auto alone
                computes overflow-x to auto, so any child a pixel wider
                than the sidebar would bring back the horizontal
                scrollbar. Vertical scrolling is unchanged. */}
            <div className="sticky top-0 flex h-dvh flex-col overflow-x-hidden overflow-y-auto">
              <SidebarNav
                collapsed={sidebarCollapsed}
                onToggleCollapse={() =>
                  setSidebarCollapsed((value) => !value)
                }
                onPreloadRoute={preloadRoute}
                // Watch-only display programme: with no vault there is
                // no phrase, so the sidebar hides "Mnemonic backup".
                hasVault={vaultState !== 'no-vault'}
              />
            </div>
          </aside>
        )}

        <div className="flex min-w-0 flex-1 flex-col">
          <header className="hidden h-[72px] shrink-0 items-center justify-between border-b border-ink px-6 desktop:flex xl:px-8">
            {isLockRoute ? (
              <span className="truncate text-sm font-semibold text-ink">
                {accountLabel}
              </span>
            ) : (
              <Link
                to="/wallets"
                onMouseEnter={() => preloadRoute('/wallets')}
                onFocus={() => preloadRoute('/wallets')}
                className="truncate text-sm font-semibold text-ink hover:underline hover:underline-offset-4"
              >
                {accountLabel} &#8250;
              </Link>
            )}
            <NetworkModePill />
          </header>

          {/* Mobile header (mobile-native §7): viewport-fit=cover is
              live in index.html, so the page extends under the notch /
              Dynamic Island — the header pads down by the safe-area
              inset (20 px where there is none, so non-notched phones
              render exactly as before). */}
          <header className="flex items-center justify-between gap-3 px-4 pb-4 pt-[max(1.25rem,env(safe-area-inset-top))] desktop:hidden">
            <div className="flex min-w-0 items-center gap-2.5">
              <span className="flex size-9 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-paper text-ink">
                <BawaIcon name="wallet" className="size-5" aria-hidden="true" />
              </span>
              <div className="min-w-0">
                <p className="truncate text-base font-bold leading-tight text-ink">
                  Bawa Web Wallet
                </p>
                {isLockRoute ? (
                  <span className="block truncate text-xs leading-4 text-ink">
                    {accountLabel}
                  </span>
                ) : (
                  <Link
                    to="/wallets"
                    onMouseEnter={() => preloadRoute('/wallets')}
                    onFocus={() => preloadRoute('/wallets')}
                    className="block truncate text-xs leading-4 text-ink hover:underline hover:underline-offset-4"
                  >
                    {accountLabel} &#8250;
                  </Link>
                )}
              </div>
            </div>
            <NetworkModePill />
          </header>

          {/* Mobile bottom padding must clear the sticky bottom nav
              (~65px + safe-area): with only pb-6 the last ~40px of a
              long page — e.g. the "Show recent activity" button on
              /track — scrolled under the nav and was half-untappable.
              pb-24 leaves ~30px clear at max scroll. Desktop is
              unchanged: the nav is desktop:hidden and desktop:py-6 still applies.
              Focused flows (/send, /create-wallet, /lock) hide the bottom nav,
              so they take pb-0 instead: with pb-24 the /send chain step
              scrolled 92px into empty space (deep audit, Lane A). */}
          {/* Wide-window content cap: the column steps 1024px -> 1152px
              at xl -> 1440px at 2xl, so on a 1919px viewport it uses the
              window instead of freezing at 1152px. 1440px reuses the old
              frame cap as the widest the column ever gets, keeping line
              lengths readable; the narrow task screens keep their own
              480px cap above. */}
          <main
            id="main-content"
            tabIndex={-1}
            className={`mx-auto w-full max-w-[1024px] flex-1 px-4 desktop:px-6 desktop:py-6 xl:max-w-[1152px] xl:px-8 2xl:max-w-[1440px] ${
              isFocusedFlow ? 'pb-0' : 'pb-24'
            }`}
          >
            {/* T1-15: the Suspense sits around the Outlet, not the
                Routes — the shell (headers, sidebar, bottom nav) is
                eager, so a cold deep link shows the header while the
                lazy screen chunk loads, instead of a headerless
                "Loading…". */}
            <Suspense fallback={<BawaLoading />}>
              {wrapperClass !== null ? (
                <div className={wrapperClass}>
                  <Outlet />
                </div>
              ) : (
                <Outlet />
              )}
            </Suspense>
          </main>

          {!isFocusedFlow && (
            <nav
              aria-label="Main navigation"
            className="sticky bottom-0 z-10 border-t border-ink bg-paper pb-[env(safe-area-inset-bottom)] desktop:hidden"
          >
            <div className="grid grid-cols-5">
              {tabs.map(({ to, label, icon }) => (
                <NavLink
                  key={to}
                  to={to}
                  end={to === '/'}
                  onMouseEnter={() => preloadRoute(to)}
                  onFocus={() => preloadRoute(to)}
                  className={() =>
                    // P3-B (style B): the active tab is marked by its
                    // sun tile below, not a wavy underline — the old
                    // squiggle on the label is gone.
                    'flex flex-col items-center gap-1 py-3 text-xs font-semibold text-ink'
                  }
                >
                  {({ isActive }) => (
                    <>
                      <span
                        className={`flex size-6 items-center justify-center rounded-flat-sm border border-ink ${
                          isActive ? 'bg-sun text-ink' : 'bg-paper text-ink'
                        }`}
                      >
                        <BawaIcon name={icon} className="size-4" aria-hidden="true" />
                      </span>
                      {label}
                    </>
                  )}
                </NavLink>
              ))}
            </div>
            </nav>
          )}

          <Toaster />
        </div>
      </div>
    </div>
  );
}

function NotFound() {
  return (
    <section className="space-y-3">
      <h2 className="font-semibold text-ink">Page not found</h2>
      <Link to="/" className="text-ink underline underline-offset-4">
        Back to dashboard
      </Link>
    </section>
  );
}

export function App() {
  // Subpath deployments (UI/UX round 2, deep-link fix): Vite `base`
  // controls asset paths, BrowserRouter `basename` controls routing
  // paths, and both must match — the mined SPA-on-Pages pattern. With
  // no basename, /bawa/send?... boots the app through the 404.html
  // fallback but the router sees /bawa/send, matches nothing, and
  // renders the app's own "Page not found" instead of the Send screen.
  // Read at render time so tests can stub import.meta.env.BASE_URL.
  // useLocation() returns the basename-stripped path and navigate()
  // re-adds it, so the lock-return-to round trip is unaffected.
  const base = appBasePath();
  return (
    <BrowserRouter basename={base === '' ? undefined : base}>
      <ErrorBoundary fallbackTitle="Unable to show your wallet">
        <WalletProvider>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route index element={<HomeScreen />} />
            <Route path="welcome" element={<WelcomeScreen />} />
            <Route path="create-wallet" element={<CreateWalletScreen />} />
            <Route path="import-wallet" element={<ImportWalletScreen />} />
            <Route path="mnemonic-backup" element={<BackupScreen />} />
            <Route path="backup-shares" element={<Navigate to="/mnemonic-backup?tab=shares" replace />} />
            <Route path="assets" element={<AssetListScreen />} />
            <Route path="assets/:chain" element={<AssetDetailScreen />} />
            <Route path="assets/:chain/:token" element={<AssetDetailScreen />} />
            <Route path="receive" element={<ReceiveScreen />} />
            <Route path="send" element={<SendScreen />} />
            <Route path="swap" element={<SwapScreen />} />
            <Route path="transactions" element={<TransactionHistoryScreen />} />
            <Route path="transactions/:id" element={<TransactionDetailScreen />} />
            <Route path="track" element={<TrackTransactionScreen />} />
            <Route path="networks" element={<NetworkSelectionScreen />} />
            <Route path="wallets" element={<WalletManagementScreen />} />
            <Route path="address-book" element={<AddressBookScreen />} />
            <Route path="alerts" element={<PriceAlertsScreen />} />
            <Route path="security" element={<SecuritySettingsScreen />} />
            <Route path="lock" element={<LockScreen />} />
            <Route path="*" element={<NotFound />} />
          </Route>
        </Routes>
      </WalletProvider>
      </ErrorBoundary>
    </BrowserRouter>
  );
}
