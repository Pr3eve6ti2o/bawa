import { lazy, Suspense, useEffect, useMemo, useRef, useState, type ReactElement } from 'react';
import { BawaIcon, type BawaIconName } from '../ui/components/icons';
import { BawaLoading } from '../ui/components/loading';
import { Button } from '../ui/components/button';
import { isComposingKey } from '../ui/components/keyboard';
import { isDoubleTap } from '../ui/components/double-tap';
import { useOverlayBackToClose } from '../ui/components/overlay-history';
import {
  Card,
  CardContent,
  CardHeader,
} from '../ui/components/card';
import { filterTemplateItems, isTemplateFeatureEnabled, type TemplateFeature } from '../wallet/template';
import { TemplateNotIncluded } from './template-not-included';
import { BrowserRouter, Link, Navigate, NavLink, Outlet, Route, Routes, useLocation, useNavigate, useNavigationType } from 'react-router';
import { DashboardScreen } from '../screens/dashboard';
import { WelcomeScreen } from '../screens/welcome';
// Lane 3D (Rank 7): AssetDetail, CreateWallet and SecuritySettings are
// lazy routes again. They were eager imports (Rabby pattern) because the
// live browser showed the first click rendering the PREVIOUS screen while
// the lazy chunk loaded. That defect is fixed by the keyed Suspense
// fallback below (RouteSkeleton: the boundary remounts per route, so the
// target screen's skeleton renders at once) — not by shipping the
// screens in the entry chunk. The re-lazy also drops the 123 KB
// @ston-fi/omniston-sdk chunk (dist-*.js) from the entry graph:
// asset-detail pulled it in via swap-providers → stonfi-quotes.
// The loaders + preloadRoute live in ../screens/route-preload so the
// asset-row links can preload the detail chunk without importing this
// file. The /assets list and asset-detail loaders are the exceptions:
// they live in ./asset-list-preload and ./asset-detail-preload and
// register below, because asset-list and asset-detail import
// asset-rows - a loader edge in route-preload would close the
// asset-rows -> route-preload -> asset-list/asset-detail ->
// asset-rows cycles (Lane G, Phase 11; final recheck).
import {
  loadActivityTimeline,
  loadAddressBook,
  loadBackup,
  loadCreateWallet,
  loadImportWallet,
  loadLock,
  loadNetworkSelection,
  loadPaymentCreate,
  loadPaymentPage,
  loadPriceAlerts,
  loadBuy,
  loadReceive,
  loadSecuritySettings,
  loadSend,
  loadSendImportedKey,
  loadSwap,
  loadTrackTransaction,
  loadTransactionDetail,
  loadTransactionHistory,
  loadWalletManagement,
  preloadRoute,
  registerRoutePreloader,
} from '../screens/route-preload';
import { loadAssetDetail } from './asset-detail-preload';
import { loadAssetList } from './asset-list-preload';
import { RouteSkeleton, routeKeyForPathname } from './route-skeleton';
import {
  extractSharedPayload,
  savePendingInput,
} from '../screens/pending-input';

// Lane G (Phase 11): the /assets loader cannot live in
// screens/route-preload.ts (it would close the asset-rows cycle), so
// it is registered here at startup; hovering the Assets nav item still
// preloads the list chunk.
registerRoutePreloader('/assets', loadAssetList);
registerRoutePreloader('/assets-detail', loadAssetDetail);

const AssetDetailScreen = lazy(loadAssetDetail);
const CreateWalletScreen = lazy(loadCreateWallet);
const SecuritySettingsScreen = lazy(loadSecuritySettings);
const ImportWalletScreen = lazy(loadImportWallet);
const BackupScreen = lazy(loadBackup);
const AssetListScreen = lazy(loadAssetList);
const ReceiveScreen = lazy(loadReceive);
const BuyScreen = lazy(loadBuy);
const SendScreen = lazy(loadSend);
const SendImportedKeyScreen = lazy(loadSendImportedKey);
const TransactionHistoryScreen = lazy(loadTransactionHistory);
const TransactionDetailScreen = lazy(loadTransactionDetail);
const TrackTransactionScreen = lazy(loadTrackTransaction);
const NetworkSelectionScreen = lazy(loadNetworkSelection);
const WalletManagementScreen = lazy(loadWalletManagement);
const AddressBookScreen = lazy(loadAddressBook);
// Repo-survey follow-through Lane 3: price alerts (owner-named 24th
// UX point) — a lazy route like the others, its own chunk.
const PriceAlertsScreen = lazy(loadPriceAlerts);
// Lane H (second deep-audit programme): the Development Activity
// Timeline — a lazy route like the others, its own chunk.
const ActivityTimelineScreen = lazy(loadActivityTimeline);
const SwapScreen = lazy(loadSwap);
// S6 (UI/UX next-phase): the payment pages — the merchant create form
// (in-app, inside the shell) and the public payer page (a sibling
// route outside the shell: no wallet chrome, no vault needed, its own
// Suspense below because the shell's boundary sits around its Outlet).
const PaymentCreateScreen = lazy(loadPaymentCreate);
const PaymentPageScreen = lazy(loadPaymentPage);
const LockScreen = lazy(loadLock);
import { WalletProvider, useWallet } from '../state/wallet-context';
import { useDevnetToggle } from '../state/use-devnet-toggle';
import { appBasePath } from '../wallet/payment-links';
import { displayAccountName } from '../wallet/account-names';
import { ErrorBoundary } from './error-boundary';
import { Toaster } from '../ui/components/sonner';
import { SidebarNav } from './sidebar-nav';
import { anyBuyProviderUsable } from '../wallet/buy-providers';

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
];

// Batch 5: everything the bottom nav cannot hold lives in the More
// sheet — Swap, Security, Wallets, Networks, Track, Price alerts,
// What's new and Activity, plus Buy while a provider is usable.
// Before this, those screens had no mobile nav entry at all.
const moreItems: ReadonlyArray<{ to: string; label: string; icon: BawaIconName }> = [
  { to: '/swap', label: 'Swap', icon: 'swap' },
  { to: '/buy', label: 'Buy', icon: 'arrow-down-left' },
  { to: '/transactions', label: 'Activity', icon: 'activity' },
  { to: '/track', label: 'Track', icon: 'search' },
  { to: '/alerts', label: 'In-app price alerts', icon: 'bell' },
  { to: '/wallets', label: 'Wallets', icon: 'wallet' },
  // Batch 1 (enable-all): Address book and Mnemonic backup were in
  // the desktop sidebar but missing from mobile More — Address book
  // had no mobile nav entry at all. Mnemonic backup renders only
  // while a vault exists (the sidebar hasVault rule, applied in
  // visibleMoreItems below): with no vault there is no phrase.
  { to: '/address-book', label: 'Address book', icon: 'book' },
  { to: '/networks', label: 'Networks', icon: 'network' },
  { to: '/security', label: 'Security', icon: 'shield' },
  { to: '/mnemonic-backup', label: 'Recovery phrase', icon: 'key' },
  { to: '/activity-timeline', label: "What's new", icon: 'timeline' },
];

// Batch 10 a11y: every route used to keep the static index.html
// title, so tabs, history and screen readers could not tell screens
// apart. One title per route, set by AppLayout on navigation.
const ROUTE_TITLES: Record<string, string> = {
  '/': 'Home',
  '/welcome': 'Welcome',
  '/create-wallet': 'Create wallet',
  '/import-wallet': 'Import wallet',
  '/mnemonic-backup': 'Recovery phrase',
  '/assets': 'Assets',
  '/receive': 'Receive',
  '/buy': 'Buy',
  '/pay/create': 'Create a payment page',
  '/send': 'Send',
  '/swap': 'Swap',
  '/transactions': 'Activity',
  '/track': 'Track',
  '/networks': 'Networks',
  '/wallets': 'Wallets',
  '/address-book': 'Address book',
  '/alerts': 'In-app price alerts',
  '/send-imported-key': 'Send from imported key',
  '/pay': 'Pay',
  '/activity-timeline': "What's new",
  '/security': 'Security & backup',
  '/lock': 'Unlock',
};

export function routeTitle(pathname: string): string {
  const normalized = pathname.replace(/\/+$/, '').toLowerCase() || '/';
  const label =
    ROUTE_TITLES[normalized] ??
    (normalized.startsWith('/assets/')
      ? 'Asset'
      : normalized.startsWith('/transactions/')
        ? 'Transaction'
        : null);
  return label === null ? 'Page not found — Bawa Web Wallet' : `${label} — Bawa Web Wallet`;
}

// Phase 8: a route whose feature is switched off by the template
// renders the notice instead of the screen, so a deep link can never
// reach a feature the build was generated without (e.g. /send in the
// receive-only merchant template). The screen chunk is not loaded.
function TemplateRoute({ feature, children }: { feature: TemplateFeature; children: ReactElement }) {
  return isTemplateFeatureEnabled(feature) ? children : <TemplateNotIncluded feature={feature} />;
}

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
// /swap is narrow at every width (density fix 2026-12-14): a centred
// 480px swap card, like every reference swap product.
// P10: matching runs on the path with trailing slashes stripped.
// GitHub Pages redirects /bawa/assets to /bawa/assets/, and the
// trailing slash used to match startsWith('/assets/') and wrap the
// asset LIST in the 480px cap. Exported so unit tests can pin the
// classification without mounting the app.
export function outletWrapperClass(pathname: string): string | null {
  const normalized = pathname.replace(/\/+$/, '') || '/';
  const isChainDetail = /^\/assets\/[^/]+$/.test(normalized);
  const isNarrow =
    ['/send', '/receive', '/swap', '/import-wallet', '/mnemonic-backup', '/pay/create'].includes(
      normalized,
    ) || isChainDetail;
  const isWideAtDesktop =
    [
      '/create-wallet',
      '/security',
      '/lock',
      '/send',
      '/receive',
      '/import-wallet',
      '/mnemonic-backup',
      // S6: the payment-page create form, like /receive — 480px cap
      // on phones, full content width at desktop.
      '/pay/create',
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
// Works with no vault too: the mode is a persisted preference and
// the next wallet lands in it. A failed toggle is announced to
// assistive technology and
// kept on the button's title; the visible error copy lives on the
// Networks screen's DevnetSetting, which shows the same failure.
export function NetworkModePill() {
  // Fix-all Lane H, item 12: the toggle state lives in
  // useDevnetToggle, shared with the Networks screen's DevnetSetting.
  const { devnetEnabled, disabled, actionError, toggle } = useDevnetToggle();
  // Launch-loop-again iter12: leaving mainnet takes two taps. One
  // accidental tap used to flip the whole wallet to testnet, and the
  // next Receive address was a testnet address. First tap arms the
  // pill for a few seconds; second tap switches. Returning to
  // mainnet stays one tap.
  const [armed, setArmed] = useState(false);
  // Iter16: announce disarming too (see address book).
  const [armNote, setArmNote] = useState('');
  useEffect(() => {
    if (!armed) return undefined;
    // Launch-loop-again iter15: 8 s, the same arm timeout as
    // every other two-tap confirm (was 4 s here only).
    const timer = window.setTimeout(() => {
      setArmed(false);
      setArmNote('Switch to devnet cancelled.');
    }, 8000);
    // Launch-loop-again iter13: Escape cancels the armed state,
    // like every other armed/open control in the app.
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setArmed(false);
        setArmNote('Switch to devnet cancelled.');
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [armed]);

  async function handleToggle(event: { detail: number }) {
    // Iter75: the two taps exist so one accidental gesture
    // cannot flip the wallet to testnet — a double-tap is one
    // gesture, so its second tap only leaves the pill armed.
    if (!devnetEnabled && armed && isDoubleTap(event)) return;
    if (!devnetEnabled && !armed) {
      setArmNote('');
      setArmed(true);
      return;
    }
    setArmed(false);
    setArmNote('');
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
        aria-label={
          devnetEnabled
            ? 'Network mode: devnet test mode. Switch to mainnet'
            : armed
              ? 'Network mode: mainnet. Tap again to switch to devnet test mode'
              : 'Network mode: mainnet. Switch to devnet test mode'
        }
        title={
          actionError ??
          (devnetEnabled
            ? 'Devnet test mode. Tap to switch back to mainnet'
            : armed
              ? 'Tap again to switch to devnet test mode. Test tokens have no value.'
              : 'Mainnet. Tap twice to switch to devnet test mode.')
        }
        disabled={disabled}
        onClick={(event) => {
          void handleToggle(event);
        }}
        // Deep Audit 2 (E-F6): disabled:opacity-60 dropped the
        // Mainnet label to 3.52:1 (ink at 60% over sun) — below the
        // 4.5:1 WCAG AA bar for 12px bold text. The disabled state is
        // already conveyed by the button being non-interactive and by
        // its title text; the label keeps full contrast.
        className="flex h-11 shrink-0 items-center gap-1.5 rounded-flat-sm border border-ink bg-sun px-3 text-sm font-bold text-ink disabled:cursor-not-allowed"
      >
        <span>{devnetEnabled ? 'Devnet test' : armed ? 'Devnet?' : 'Mainnet'}</span>
      </button>
      {actionError !== null && (
        <span role="alert" className="sr-only">
          {actionError}
        </span>
      )}
      {/* Launch-loop-again iter15: announce the armed state; a
          label change alone is not reliably announced. */}
      <span role="status" className="sr-only">
        {armed
          ? 'Tap again to switch to devnet test mode, or press Escape to cancel.'
          : armNote}
      </span>
    </>
  );
}

// Iter16: offline is stated, not implied by empty balances. A
// funded wallet offline used to read "$0.00 … No non-zero
// balances" with nothing saying the device had no connection.
function OfflineBanner() {
  const [online, setOnline] = useState(
    () => typeof navigator === 'undefined' || navigator.onLine,
  );
  useEffect(() => {
    const update = () => setOnline(navigator.onLine);
    window.addEventListener('online', update);
    window.addEventListener('offline', update);
    update();
    return () => {
      window.removeEventListener('online', update);
      window.removeEventListener('offline', update);
    };
  }, []);
  if (online) return null;
  return (
    <p
      role="status"
      className="mb-4 rounded-flat-sm border border-ink bg-sun px-3 py-2 text-sm font-semibold text-ink"
    >
      You are offline. Balances and prices may be out of date or
      unavailable until the connection returns.
    </p>
  );
}

// Iter66: a new service worker took over this open page (a deploy
// landed while the tab was open). The page still runs the old
// bundle; say so and offer the reload instead of leaving the user
// on old code with no notice. Dismissible — nothing is forced, and
// the kept previous shell cache keeps lazy chunks loading.
function UpdateBanner() {
  const [available, setAvailable] = useState(false);
  useEffect(() => {
    const show = () => setAvailable(true);
    window.addEventListener('bawa:update-available', show);
    return () => window.removeEventListener('bawa:update-available', show);
  }, []);
  if (!available) return null;
  return (
    <div
      role="status"
      className="mb-4 flex flex-wrap items-center gap-3 rounded-flat-sm border border-ink bg-sun px-3 py-2 text-sm font-semibold text-ink"
    >
      <span>A new version of Bawa is ready.</span>
      <button
        type="button"
        onClick={() => window.location.reload()}
        className="inline-flex min-h-11 items-center rounded-flat-sm border border-ink bg-paper px-3 font-bold text-ink"
      >
        Reload
      </button>
      <button
        type="button"
        onClick={() => setAvailable(false)}
        className="inline-flex min-h-11 items-center px-2 font-semibold text-ink underline underline-offset-4"
      >
        Later
      </button>
    </div>
  );
}

// Iter68: the browser's install prompt event (Chromium only; iOS
// Safari never fires it, so no install button is ever offered
// there). Captured so the More menu can offer Install while the
// browser is willing, instead of leaving a first-time user to find
// the browser menu item unaided.
type BeforeInstallPromptEvent = Event & {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
};

function AppLayout() {
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [moreOpen, setMoreOpen] = useState(false);
  const [installPrompt, setInstallPrompt] =
    useState<BeforeInstallPromptEvent | null>(null);
  const moreButtonRef = useRef<HTMLButtonElement | null>(null);
  const moreSheetRef = useRef<HTMLDivElement | null>(null);
  const { vaultState, vaultAccount, vaultAccountNames, addresses } = useWallet();
  // Watch-only-only: no vault, but watched addresses exist — the header
  // says "Watch-only" (linking to /wallets) instead of "No wallet".
  const hasWatchAddresses = useMemo(
    () => Object.values(addresses ?? {}).some((list) => (list ?? []).length > 0),
    [addresses],
  );
  const location = useLocation();
  const pathname = location.pathname;
  // Phase 8: the mobile bottom nav drops the template's switched-off
  // tabs (Send in the merchant template). The full `tabs` list stays
  // the source of truth; only the rendered list is filtered.
  const visibleTabs = useMemo(() => filterTemplateItems(tabs), []);
  const visibleMoreItems = useMemo(
    () =>
      filterTemplateItems(moreItems).filter(
        (item) =>
          (item.to !== '/buy' || anyBuyProviderUsable()) &&
          (item.to !== '/mnemonic-backup' || vaultState !== 'no-vault'),
      ),
    [vaultState],
  );
  const navigate = useNavigate();
  const prevVaultState = useRef(vaultState);
  const firstRouteRef = useRef(true);

  // Iter71: a key that only confirms or cancels an IME
  // composition belongs to the composition. Stopping it in the
  // capture phase at the window keeps every document-level
  // Escape handler (dialogs, sheets, disclosures, armed
  // confirms) from also acting on it. Input-level handlers
  // guard themselves too, for components mounted alone.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (isComposingKey(event)) event.stopPropagation();
    };
    window.addEventListener('keydown', onKeyDown, true);
    return () => window.removeEventListener('keydown', onKeyDown, true);
  }, []);

  // Iter68: hold the install prompt until the user asks for it in
  // the More menu; clear it once the app is installed. The prompt
  // is single-use, so it is also cleared when spent.
  useEffect(() => {
    const onBeforeInstallPrompt = (event: Event) => {
      event.preventDefault();
      setInstallPrompt(event as BeforeInstallPromptEvent);
    };
    const onAppInstalled = () => setInstallPrompt(null);
    window.addEventListener('beforeinstallprompt', onBeforeInstallPrompt);
    window.addEventListener('appinstalled', onAppInstalled);
    return () => {
      window.removeEventListener(
        'beforeinstallprompt',
        onBeforeInstallPrompt,
      );
      window.removeEventListener('appinstalled', onAppInstalled);
    };
  }, []);
  // Iter69: a file or text dropped anywhere on Bawa must never
  // navigate the browser away to that file (losing the unlocked
  // session and any half-filled form). A dropped image is decoded
  // as a QR code and a dropped address, payment URI or link is
  // handed to Send like a scan. Native text drops into a field
  // (the phrase box, an address field) still work.
  useEffect(() => {
    const onDragOver = (event: DragEvent) => {
      const types = event.dataTransfer?.types ?? [];
      if (types.includes('Files') || types.includes('text/plain')) {
        event.preventDefault();
      }
    };
    const onDrop = (event: DragEvent) => {
      const transfer = event.dataTransfer;
      if (transfer === null) return;
      const target = event.target as HTMLElement | null;
      const editable =
        target !== null &&
        (target.tagName === 'INPUT' ||
          target.tagName === 'TEXTAREA' ||
          target.isContentEditable);
      if (editable && transfer.files.length === 0) return;
      event.preventDefault();
      const file = [...transfer.files].find((candidate) =>
        candidate.type.startsWith('image/'),
      );
      if (file !== undefined) {
        void import('../wallet/qr-scanner')
          .then(({ decodeQrImageFile }) => decodeQrImageFile(file))
          .then((value) => {
            if (value !== null && savePendingInput(value)) {
              navigate('/send');
            } else {
              savePendingInput('bawa:no-qr-found');
              navigate('/send');
            }
          })
          .catch(() => {
            savePendingInput('bawa:no-qr-found');
            navigate('/send');
          });
        return;
      }
      const payload = extractSharedPayload({
        text: transfer.getData('text/plain'),
      });
      if (payload !== null && savePendingInput(payload)) {
        navigate('/send');
      }
    };
    window.addEventListener('dragover', onDragOver);
    window.addEventListener('drop', onDrop);
    return () => {
      window.removeEventListener('dragover', onDragOver);
      window.removeEventListener('drop', onDrop);
    };
  }, [navigate]);

  // Lock-with-return-to (Rabby `/unlock?from=`, MetaMask `state.from`).
  // The key is duplicated in lock.tsx; keep the two in sync.
  // Use sessionStorage, not localStorage, so the target dies with the tab.
  useEffect(() => {
    if (location.pathname === '/lock') return;

    try {
      // Iter51: only store what the lock reader accepts
      // (2048); an overlong target clears any stale one.
      const target = `${location.pathname}${location.search}`;
      if (target.length <= 2_048) {
        sessionStorage.setItem('bawa-lock-return-to', target);
      } else {
        sessionStorage.removeItem('bawa-lock-return-to');
      }
    } catch {
      // Private mode: the lock screen falls back to `/`.
    }
  }, [location]);

  useEffect(() => {
    setMoreOpen(false);
  }, [pathname]);

  // Batch 10 a11y/perf: per-route document title, and forward
  // navigation starts at the top (the scroll position of a long
  // previous screen used to carry into the next screen). Back/
  // forward (POP) keeps the browser's own restoration.
  const navigationType = useNavigationType();
  useEffect(() => {
    document.title = routeTitle(pathname);
    if (navigationType !== 'POP') window.scrollTo(0, 0);
    // Iter71: a route change stranded keyboard focus on the
    // navigation link that was activated, so the next Tab went
    // to the next nav item instead of the new page, and a
    // screen reader got only the title change. Forward
    // navigation now moves focus to main, as the skip link
    // does. First load keeps the skip link first, and
    // back/forward keeps the browser's own focus restoration.
    if (firstRouteRef.current) {
      firstRouteRef.current = false;
      return;
    }
    if (navigationType === 'POP') return;
    document
      .getElementById('main-content')
      ?.focus({ preventScroll: true });
  }, [pathname, navigationType]);

  // Batch 10 a11y: the More sheet is a modal dialog — focus moves
  // into it on open, Tab is trapped inside, Escape closes from
  // anywhere (it used to work only when focus was already inside,
  // which it never was on open), and focus returns to the More
  // button on close.
  // Iter74: Back closes the More sheet instead of popping the
  // route underneath it; focus returns to the More button, as on
  // Escape (see overlay-history).
  useOverlayBackToClose(moreOpen, () => {
    setMoreOpen(false);
    moreButtonRef.current?.focus();
  });

  useEffect(() => {
    if (!moreOpen) return;
    const sheet = moreSheetRef.current;
    if (!sheet) return;
    const focusable = () =>
      Array.from(
        sheet.querySelectorAll<HTMLElement>(
          'a[href], button:not([disabled])',
        ),
      );
    // Batch 1: focus lands on the first destination, not the Close
    // button — the sheet exists to navigate. Close stays reachable
    // by Tab (the trap wraps) and Escape closes from anywhere.
    sheet.querySelector<HTMLElement>('a[href]')?.focus();
    // Batch 1: lock body scroll while the sheet is open so the page
    // behind cannot scroll or rubber-band under it. The previous
    // overflow value is restored on close/unmount.
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        setMoreOpen(false);
        moreButtonRef.current?.focus();
        return;
      }
      if (event.key !== 'Tab') return;
      const items = focusable();
      if (items.length === 0) return;
      const first = items[0];
      const last = items[items.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last?.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first?.focus();
      }
    };
    document.addEventListener('keydown', onKeyDown, true);
    return () => {
      document.removeEventListener('keydown', onKeyDown, true);
      document.body.style.overflow = previousOverflow;
    };
  }, [moreOpen]);

  // Launch-loop-again iter11: native details disclosures close on
  // Escape like the button disclosures. The open details nearest the
  // focus closes; with focus elsewhere the last open one does. A
  // dialog or menu that already handled Escape keeps it.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.defaultPrevented) return;
      if (document.querySelector('[role="dialog"], [role="menu"]')) return;
      const open = Array.from(
        document.querySelectorAll<HTMLDetailsElement>('details[open]'),
      );
      if (open.length === 0) return;
      const active = document.activeElement;
      const target =
        open.find((details) => active !== null && details.contains(active)) ??
        open[open.length - 1];
      if (target === undefined) return;
      target.open = false;
      target.querySelector<HTMLElement>('summary')?.focus();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, []);

  useEffect(() => {
    const wasUnlocked = prevVaultState.current === 'unlocked';
    prevVaultState.current = vaultState;

    // Launch-loop-again iter9: typed Send/Swap drafts live in
    // sessionStorage while unlocked; a locked vault (boot or
    // lock transition) clears them wherever the user lands.
    if (vaultState === 'locked') {
      try {
        sessionStorage.removeItem('bawa:send-draft');
        sessionStorage.removeItem('bawa:swap-draft-amount');
        // Launch-loop-again iter10: the other form drafts clear too.
        sessionStorage.removeItem('bawa:swap-draft-recipient');
        sessionStorage.removeItem('bawa:pay-draft');
        sessionStorage.removeItem('bawa:alert-draft-threshold');
        sessionStorage.removeItem('bawa:address-book-draft');
        sessionStorage.removeItem('bawa:track-draft-hash');
        sessionStorage.removeItem('bawa:track-draft-address');
      } catch {
        // Best-effort; storage may be unavailable.
      }
    }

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
  // the create-wallet flow and the lock screen. Backup is NOT one
  // (F3, polish S4 I-06): it is a settings screen, and hiding the
  // chrome there stranded the user with only a "Back to wallet" link
  // at the bottom of a long page. Leaving mid-reveal is safe — the
  // words live in panel state and are dropped on unmount.
  // /lock IS one (F3, polish S4 I-30): a lock screen with live
  // sidebar/bottom nav lets the user walk straight back into the
  // wallet, so the gate is decorative.
  // /send is NOT one (B1 fix, 2026-12-10): it used to hide the nav
  // because the review step sits inside /send rather than its own
  // route, but that left Send shell-less in every wallet state — no
  // sidebar at desktop, no bottom nav on mobile, only "Back to Home"
  // to navigate away — while Swap, its sibling Money section, keeps
  // the full shell in the same states. Send keeps the shell like
  // Swap now; leaving mid-send is safe (form state drops on
  // unmount, like Backup mid-reveal). The desktop header stays: it
  // carries the account context and the Mainnet pill, not
  // navigation — except on /lock, where the account link is also
  // de-linked below (it would be the same bypass through the header).
  const isFocusedFlow =
    pathname === '/create-wallet' ||
    pathname === '/lock';
  // Receive-fit (Lane F, 2026-12-07): the Receive details step must
  // fit one viewport at 390/412 — the shared chrome below the
  // content (footer 93 + main pb 96 + sticky nav 69 in-flow) is 290
  // of the 302 px mobile scroll, so content cuts alone cannot reach
  // zero scroll. The treatment below is Receive-scoped and
  // mobile-scoped only: on /receive the global footer is hidden
  // below desktop, main bottom padding drops to 24 px, and the
  // bottom nav leaves the flow below 430 px (where the phone frame
  // is full-width, so fixed bottom-0 is geometrically identical to
  // the sticky position). Desktop and every other route are
  // untouched; the nav itself is never cut or restyled.
  // Deep Audit 5 (F2): the same chrome tax pushes the primary action
  // below the fold on /swap (Get quote 302 px below, B-N5) and on
  // /send (Review 248–304 px below, B-N6) — so the footer-hiding
  // half extends to both, and the nav-fix half to /swap. The
  // padding half does NOT extend: /swap keeps pb-24, because unlike
  // Receive it still scrolls (Refuel / What happens next below the
  // form), and at max scroll the last content must still clear the
  // fixed nav (Lane C gap 7) — Receive drops to pb-6 only because
  // it has no scroll left to clear. /send keeps pb-24 too since the
  // B1 fix (2026-12-10): it is no longer a focused flow on pb-0,
  // it keeps the nav like /swap. Desktop and every other route are
  // untouched.
  const isReceiveRoute = pathname === '/receive';
  // Deep Audit 5 (Lane F1, E-N9/E-N10): the short pages get the same
  // Receive-scoped chrome treatment — footer hidden below desktop,
  // main bottom padding 96 -> 24 px, nav out of flow below 430 px —
  // so content that fits (or nearly fits) one viewport is not pushed
  // over by chrome. /welcome and /address-book also get content cuts
  // in their own screens (the link at the bottom must clear the nav,
  // not just the scroll); /wallets and /create-wallet keep a residual
  // scroll from content alone. Desktop and other routes untouched.
  // Deep Audit 5 (Lane F2): the same footer-hiding extends to /swap
  // and /send, where the footer is the same 125 px of the chrome tax
  // pushing Get quote / Review below the fold. /swap keeps pb-24 and
  // /send keeps pb-24 too since the B1 fix (2026-12-10), so the
  // padding half does NOT extend — only the footer-hiding and
  // nav-fix halves do.
  const isShortPageRoute =
    pathname === '/welcome' ||
    pathname === '/address-book' ||
    pathname === '/wallets' ||
    pathname === '/import-wallet' ||
    pathname === '/create-wallet';
  const isChromeFitRoute =
    isReceiveRoute ||
    isShortPageRoute ||
    pathname === '/swap' ||
    pathname === '/send' ||
    // Deep Audit 5 (F3, E-N3/E-N4/C-N3/D-N6): the same chrome tax
    // covers a primary control at scroll 0 on /track (first history
    // row), /networks (Aptos toggle), /alerts (token picker chips)
    // and /pay/create (Create button) — so the footer-hiding and
    // nav-fix halves extend to all four. The padding half does NOT
    // extend: these are long scrolling pages, and Lane C gap 7
    // (app.test.tsx) documents that pb-6 lets the last ~40 px of a
    // long mobile page scroll under the sticky nav (the "Show recent
    // activity" button on /track). They keep pb-24. /swap is the
    // same class and returns to the pb-24 F2 originally intended.
    pathname === '/track' ||
    pathname === '/networks' ||
    pathname === '/alerts' ||
    pathname === '/pay/create';
  // Deep Audit 5 (F3): only the pages that fit one viewport (Receive
  // + short pages) take the pb-6 padding half. Every other
  // chrome-fit route keeps pb-24 so its last content clears the
  // fixed nav at max scroll.
  const isFitPaddingRoute = isReceiveRoute || isShortPageRoute;
  // The outlet wrapper class for this route (see outletWrapperClass):
  // null when the screen renders directly in <main>, otherwise the
  // 480px phone cap that widens at desktop: for the task screens.
  const wrapperClass = outletWrapperClass(pathname);
  // F3 (polish, I-30): on /lock the account name is plain text, not a
  // link to /wallets — the header link is the same bypass as the nav
  // chrome, through the header instead of the sidebar.
  const isLockRoute = pathname === '/lock';
  // Launch-loop-again iter11: a custom account name can identify the
  // owner or purpose, so the locked header and lock screen show a
  // neutral label, never the custom name.
  const accountLabel =
    vaultState === 'no-vault'
      ? hasWatchAddresses
        ? 'Watch-only'
        : 'No wallet'
      : vaultState === 'locked'
        ? 'Locked wallet'
        : displayAccountName(vaultAccount.account, vaultAccountNames ?? {});

  return (
    <div className="bawa-shell min-h-dvh bg-paper sm:py-6 desktop:py-0">
      {/* UX-major Lane 2: skip link (WCAG 2.4.1) — first focusable
          element, visible on focus, jumps to #main-content below. The
          focus classes are minimal on purpose: the global :focus-visible
          rule supplies the 2px ink outline (the wavy coral underline
          was removed in P3-B), and the text inherits ink on paper.
          Lane 4A: the link carries its own paper background +
          horizontal padding on focus — without them it rendered as
          bare text over the sidebar brand (verified live at 1280px),
          unreadable where it overlapped the wordmark. */}
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-50 focus:inline-flex focus:min-h-11 focus:items-center focus:bg-paper focus:px-3 focus:text-sm focus:font-semibold"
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
      <div className="bawa-shell-frame mx-auto flex min-h-dvh w-full max-w-[430px] flex-col bg-paper text-ink sm:max-w-[640px] sm:min-h-[720px] sm:rounded-flat-lg sm:border sm:border-ink desktop:max-w-none desktop:flex-row desktop:rounded-none desktop:border-0 desktop:min-h-dvh">
        {!isFocusedFlow && (
          <aside
            // DA-151: the sidebar width as data, not only as a class —
            // app.test.tsx asserts this attribute instead of pinning
            // the desktop:w-[224px]/desktop:w-[72px] class strings,
            // so a restyle that keeps the widths passes.
            data-print-hide
            data-sidebar-width={sidebarCollapsed ? '72' : '224'}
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
                // Lane 4A (Section 4): 44 px hit area — the bare text
                // link measured 76x20, under the touch rule (Section 1
                // left this for the shell lane). inline-flex + min-h-11
                // keeps the 72 px header's alignment; the inner span
                // keeps truncation for long account names.
                className="inline-flex min-h-11 min-w-0 items-center text-sm font-semibold text-ink hover:underline hover:underline-offset-4"
              >
                <span className="min-w-0 truncate">{accountLabel} &#8250;</span>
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
              <div className="min-w-0">
                <p className="truncate text-base font-bold leading-tight text-ink">
                  Bawa
                </p>
                {isLockRoute ? (
                  <span className="block truncate text-sm leading-5 text-ink">
                    {accountLabel}
                  </span>
                ) : (
                  <Link
                    to="/wallets"
                    onMouseEnter={() => preloadRoute('/wallets')}
                    onFocus={() => preloadRoute('/wallets')}
                    className="block truncate py-3 -my-3 text-sm font-semibold leading-5 text-ink underline underline-offset-4"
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
              Focused flows (/create-wallet, /lock) hide the bottom nav,
              so they take pb-0 instead. /send used to be one of them:
              with pb-24 the /send chain step scrolled 92px into empty
              space (deep audit, Lane A) — but the B1 fix (2026-12-10)
              restores the nav on /send, so it takes pb-24 like /swap
              and the last content clears the nav at max scroll. */}
          {/* Wide-window content cap: the column steps 1024px -> 1152px
              at xl -> 1440px at 2xl, so on a 1919px viewport it uses the
              window instead of freezing at 1152px. 1440px reuses the old
              frame cap as the widest the column ever gets, keeping line
              lengths readable; the narrow task screens keep their own
              480px cap above. */}
          <main
            id="main-content"
            tabIndex={-1}
            // DA-151: the bottom clearance as data, not only as a class
            // — app.test.tsx asserts this attribute instead of pinning
            // the pb-24/pb-0 class strings, so a restyle that keeps the
            // clearance contract passes.
            data-clearance={isFocusedFlow ? 'none' : 'nav'}
            className={`mx-auto w-full max-w-[1024px] flex-1 px-4 desktop:px-6 desktop:pt-6 ${isReceiveRoute ? 'desktop:pb-2' : 'desktop:pb-6'} xl:max-w-[1152px] xl:px-8 2xl:max-w-[1440px] ${
              // Receive-fit (Lane F) + short pages (F1): on /receive and the short pages the main bottom
              // padding drops 96 -> 24 px below desktop (desktop:pb-6
              // still wins at desktop, so the desktop layout is
              // unchanged — except /receive, where desktop:pb-2 pairs
              // with the footer's desktop:mt-4 below so step 3 fits
              // one viewport at 1280, Deep-testing fixes F-02).
              // With the footer hidden and the nav out of
              // flow on this route, 24 px is the trailing breathing
              // room after the last control; there is no scroll left
              // for it to clear. Deep Audit 5 (F3): the long
              // chrome-fit routes (/swap, /track, /networks, /alerts,
              // /pay/create) keep pb-24 — Lane C gap 7.
              isFocusedFlow ? 'pb-0' : isFitPaddingRoute ? 'pb-6' : 'pb-24'
            }`}
          >
            <OfflineBanner />
            <UpdateBanner />
            {/* T1-15: the Suspense sits around the Outlet, not the
                Routes — the shell (headers, sidebar, bottom nav) is
                eager, so a cold deep link shows the header while the
                lazy screen chunk loads, instead of a headerless
                "Loading…".
                Lane 3D (Rank 7): the boundary is keyed by route
                pattern. A navigation inside a React transition keeps
                the PREVIOUS screen visible until the new chunk loads
                — the defect that made three routes eager. A key change
                remounts the boundary, so there is no previous content
                to keep and the fallback (the TARGET screen's skeleton
                from RouteSkeleton) renders at once. The key is per
                route pattern, not per pathname, so /assets/eth →
                /assets/sol keeps the same boundary and the screen
                itself updates with no fallback flash. */}
            <Suspense
              key={routeKeyForPathname(pathname)}
              fallback={<RouteSkeleton routeKey={routeKeyForPathname(pathname)} />}
            >
              {wrapperClass !== null ? (
                <div className={wrapperClass}>
                  <Outlet />
                </div>
              ) : (
                <Outlet />
              )}
            </Suspense>
            {/* Deep Audit 2 (A-F16): pages used to end at the last
                card with no footer at all. Minimal footer — no
                version string exists to print, so it carries the
                self-custody line and two links instead. Inside
                <main> so it clears the bottom nav with the page.
                Receive-fit (Lane F) + short pages (F1): on /receive and the short pages the footer is
                hidden below desktop (desktop:block restores it) —
                it is 93 px + the 32 px mt-8 gap on mobile, and the
                Receive details step cannot reach zero scroll with
                it in the flow. Deep Audit 5 (F2): the same hiding
                extends to /swap and /send, where the footer is the
                same 125 px of the chrome tax pushing Get quote /
                Review below the fold. Deep Audit 5 (F3): it extends
                to /track, /networks, /alerts and /pay/create, where
                the footer is the same tax covering a primary control
                at scroll 0. The footer is untouched on
                every other route and at desktop. */}
            <footer
              className={`${isChromeFitRoute ? 'hidden desktop:block ' : ''}${isReceiveRoute ? 'mt-8 desktop:mt-4' : 'mt-8'} border-t border-border pt-2 pb-2 text-center text-sm text-muted-foreground`}
            >
              <p>Bawa · Self-custodial</p>
            </footer>
          </main>

          {!isFocusedFlow && (
            <nav
              aria-label="Main navigation"
              // Receive-fit (Lane F) + short pages (F1): on /receive and the short pages below 430 px the nav
              // leaves the document flow (fixed bottom-0, full width)
              // instead of sitting sticky in-flow at the document end,
              // where its 69 px counted toward the page height. At
              // these widths the phone frame is full-width, so the
              // fixed nav sits exactly where the sticky one did —
              // same position, same look, same stickiness while
              // scrolling — it only stops adding 69 px to docH.
              // Above 430 px, and on every other route, the sticky
              // in-flow nav is unchanged. Deep Audit 5 (F2): the
              // same fix extends to /swap — the sticky nav is what
              // covers the To-chain search at scroll 0 there (E-N2).
              // Deep Audit 5 (F3): it extends to /track, /networks,
              // /alerts and /pay/create — the sticky nav is what
              // covers the first history row, the Aptos toggle, the
              // token picker chips and the Create button at scroll 0
              // there (E-N3/E-N4/C-N3/D-N6).
              className={`sticky bottom-0 z-10 border-t border-ink bg-paper pb-[env(safe-area-inset-bottom)] desktop:hidden${
                isChromeFitRoute ? ' max-[430px]:fixed max-[430px]:inset-x-0' : ''
              }`}
            >
            {/* Phase 8: the template drops its switched-off tabs (Send
                in the merchant template); the column count follows the
                visible tabs so the row stays evenly spaced. */}
            <div className={visibleTabs.length === 3 ? 'grid grid-cols-4' : 'grid grid-cols-5'}>
              {visibleTabs.map(({ to, label, icon }) => (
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
                    'flex min-w-0 flex-col items-center gap-1 px-0.5 py-2.5 text-sm font-semibold text-ink'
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
                      {/* Iter17: at 200% text the bare label
                          overflowed its grid cell and collided with
                          the neighbouring labels. */}
                      <span className="max-w-full truncate">{label}</span>
                    </>
                  )}
                </NavLink>
              ))}
              <button
                type="button"
                ref={moreButtonRef}
                aria-haspopup="dialog"
                aria-expanded={moreOpen}
                aria-controls="more-menu"
                onClick={() => setMoreOpen((open) => !open)}
                className="flex min-w-0 touch-manipulation flex-col items-center gap-1 px-0.5 py-2.5 text-sm font-semibold text-ink active:bg-sun/50"
              >
                <span
                  className={`flex size-6 items-center justify-center rounded-flat-sm border border-ink ${moreOpen ? 'bg-sun text-ink' : 'bg-paper text-ink'}`}
                >
                  <BawaIcon name="more" className="size-4" aria-hidden="true" />
                </span>
                <span className="max-w-full truncate">More</span>
              </button>
            </div>
            {moreOpen && (
              <>
                {/* Batch 1 (enable-all) More sheet repair, measured
                    live before the fix: the backdrop was fully
                    transparent (the sheet did not read as a modal
                    layer), the sheet was full viewport width while
                    the app frame caps at 430px, it had no max-height
                    or internal scroll (short viewports clipped rows
                    with no way to reach them), no heading, icons
                    carried in moreItems were never rendered, and
                    focus landed on Close. Now: dimmed paired
                    backdrop, sheet capped to the 430px frame and
                    centred, max-h in dvh with internal scroll and
                    overscroll containment, heading row, icon beside
                    every label, 8px gaps, active press feedback.
                    Tailwind v4 gates hover: behind (hover: hover),
                    so no stuck hover after a tap. Escape, the Tab
                    trap, focus restore, 44px targets, safe-area
                    padding and dialog semantics are kept. */}
                <div
                  aria-hidden="true"
                  data-print-hide
                  className="bawa-backdrop-in fixed inset-0 z-40 cursor-default bg-ink/40"
                  onClick={() => {
                    setMoreOpen(false);
                    moreButtonRef.current?.focus();
                  }}
                />
                <div
                  id="more-menu"
                  ref={moreSheetRef}
                  role="dialog"
                  aria-modal="true"
                  aria-labelledby="more-menu-title"
                  className="bawa-sheet-in fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[85dvh] w-full max-w-[430px] overflow-y-auto overscroll-contain rounded-t-flat-lg sm:max-w-[640px] border border-ink bg-paper p-2 pb-[max(0.5rem,env(safe-area-inset-bottom))] shadow-lg"
                >
                  <div className="flex items-center justify-between px-3 pb-1 pt-2">
                    <h2
                      id="more-menu-title"
                      className="text-base font-bold text-ink"
                    >
                      More
                    </h2>
                    <button
                      type="button"
                      aria-label="Close more menu"
                      onClick={() => {
                        setMoreOpen(false);
                        moreButtonRef.current?.focus();
                      }}
                      className="flex size-11 touch-manipulation items-center justify-center rounded-flat-sm text-ink hover:bg-sun active:bg-sun"
                    >
                      <BawaIcon name="close" className="size-5" aria-hidden="true" />
                    </button>
                  </div>
                  <ul className="grid grid-cols-2 gap-2">
                    {visibleMoreItems.map(({ to, label, icon }) => (
                      <li key={to}>
                        <NavLink
                          to={to}
                          onMouseEnter={() => preloadRoute(to)}
                          onFocus={() => preloadRoute(to)}
                          onClick={() => setMoreOpen(false)}
                          className={({ isActive }) =>
                            `flex min-h-11 touch-manipulation items-center gap-3 rounded-flat-sm px-3 py-2.5 text-base font-semibold text-ink hover:bg-sun/40 active:bg-sun ${isActive ? 'bg-sun' : ''}`
                          }
                        >
                          <BawaIcon name={icon} className="size-5 shrink-0" aria-hidden="true" />
                          <span className="min-w-0">{label}</span>
                        </NavLink>
                      </li>
                    ))}
                    {installPrompt !== null && (
                      <li>
                        <button
                          type="button"
                          onClick={() => {
                            const promptEvent = installPrompt;
                            setInstallPrompt(null);
                            setMoreOpen(false);
                            void promptEvent.prompt().catch(() => undefined);
                          }}
                          className="flex min-h-11 w-full touch-manipulation items-center gap-3 rounded-flat-sm px-3 py-2.5 text-left text-base font-semibold text-ink hover:bg-sun/40 active:bg-sun"
                        >
                          <BawaIcon
                            name="arrow-down-left"
                            className="size-5 shrink-0"
                            aria-hidden="true"
                          />
                          <span className="min-w-0">Install app</span>
                        </button>
                      </li>
                    )}
                  </ul>
                </div>
              </>
            )}
            </nav>
          )}

          <Toaster />
        </div>
      </div>
    </div>
  );
}

function NotFound() {
  // Lane G1: the bare heading + small link sat in a wide empty page.
  // The lock screen's centred card is the established treatment for
  // a system state — same shape, same title size, same buttons.
  // The h1 text stays exactly "Page not found" (app.test.tsx asserts it).
  return (
    <div
      className="bg-paper text-ink"
      aria-labelledby="not-found-title"
      style={{
        minHeight: "70vh",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        padding: "2rem 1rem",
        boxSizing: "border-box",
      }}
    >
      <Card style={{ width: "100%", maxWidth: "30rem", boxShadow: "none" }}>
        <CardHeader style={{ textAlign: "center" }}>
          {/* Deep-testing fixes (A-07): the page title is an h1 —
              CardTitle renders an h2, so the page had no h1. Same
              classes and inline style as CardTitle, so the look is
              unchanged. */}
          <h1
            id="not-found-title"
            className="font-display font-semibold text-ink"
            style={{ fontSize: "2.25rem", lineHeight: 1.15 }}
          >
            Page not found
          </h1>
          <p style={{ lineHeight: 1.5 }}>
            The page you&apos;re looking for doesn&apos;t exist.
          </p>
        </CardHeader>
        <CardContent style={{ display: "grid", gap: "1.25rem" }}>
          <Button asChild variant="primary" size="lg">
            <Link to="/">Back to dashboard</Link>
          </Button>
        </CardContent>
      </Card>
    </div>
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
            <Route path="buy" element={<BuyScreen />} />
            <Route path="pay/create" element={<PaymentCreateScreen />} />
            {/* Phase 8: a template-switched-off feature renders the
                notice instead of its screen (see TemplateRoute). */}
            <Route path="send" element={<TemplateRoute feature="send"><SendScreen /></TemplateRoute>} />
            <Route path="send-imported-key" element={<TemplateRoute feature="send"><SendImportedKeyScreen /></TemplateRoute>} />
            <Route path="swap" element={<TemplateRoute feature="swap"><SwapScreen /></TemplateRoute>} />
            <Route path="transactions" element={<TransactionHistoryScreen />} />
            {/* Batch 9 deep-link aliases: Activity is /transactions and
                What's new is /activity-timeline; the guessed URLs
                redirect instead of 404ing. */}
            <Route path="activity" element={<Navigate to="/transactions" replace />} />
            <Route path="whats-new" element={<Navigate to="/activity-timeline" replace />} />
            <Route path="settings" element={<Navigate to="/security" replace />} />
            <Route path="nfts" element={<Navigate to="/assets?tab=nfts" replace />} />
            <Route path="transactions/:id" element={<TransactionDetailScreen />} />
            <Route path="track" element={<TrackTransactionScreen />} />
            <Route path="networks" element={<NetworkSelectionScreen />} />
            <Route path="wallets" element={<TemplateRoute feature="multiAccount"><WalletManagementScreen /></TemplateRoute>} />
            <Route path="address-book" element={<TemplateRoute feature="addressBook"><AddressBookScreen /></TemplateRoute>} />
            <Route path="alerts" element={<TemplateRoute feature="priceAlerts"><PriceAlertsScreen /></TemplateRoute>} />
            <Route path="activity-timeline" element={<ActivityTimelineScreen />} />
            <Route path="security" element={<SecuritySettingsScreen />} />
            <Route path="lock" element={<LockScreen />} />
            <Route path="*" element={<NotFound />} />
          </Route>
          {/* S6 (UI/UX next-phase): the public payer page lives outside
              the AppLayout shell — no sidebar, header or bottom nav,
              no vault, no lock redirect — with its own Suspense,
              because the shell's boundary sits around its Outlet. */}
          <Route
            path="/pay"
            element={
              <Suspense fallback={<BawaLoading />}>
                <PaymentPageScreen />
              </Suspense>
            }
          />
        </Routes>
      </WalletProvider>
      </ErrorBoundary>
    </BrowserRouter>
  );
}
