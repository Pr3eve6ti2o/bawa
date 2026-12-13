// Route-chunk loaders + preloading (Lane 3D, Rank 7). Extracted from
// app/app.tsx so the asset-row links (screens/asset-rows.tsx) can
// preload the detail chunk on hover/focus without importing app.tsx
// (which would be a cycle: app -> dashboard -> asset-rows -> app).
// The loaders are dynamic imports: the screens below are lazy routes,
// never in the entry chunk.
//
// Layering (Lane G, Phase 11): this module lives in screens/ (moved
// from app/) so screens/asset-rows.tsx may import preloadRoute -
// screens may import screens, but not app. The one loader that cannot
// live here is loadAssetList: screens/asset-list.tsx statically imports
// screens/asset-rows.tsx, so an asset-list edge out of this module
// would close the cycle asset-rows -> route-preload -> asset-list ->
// asset-rows. It lives in app/asset-list-preload.ts instead (app is
// imported by no screen) and app/app.tsx registers it into
// ROUTE_PRELOADERS at startup, so hovering the Assets nav item still
// preloads the list chunk exactly as before. The asset-detail loader
// is the same shape (asset-detail imports asset-rows, so a loader edge
// here closed asset-rows -> route-preload -> asset-detail ->
// asset-rows, the one cycle check-wallet-cycles reported): it lives in
// app/asset-detail-preload.ts and app.tsx registers it under the
// '/assets-detail' key preloadRoute looks up for detail paths.
export const loadCreateWallet = () =>
  import('./create-wallet').then((m) => ({
    default: m.CreateWalletScreen,
  }));
export const loadSecuritySettings = () =>
  import('./security-settings').then((m) => ({
    default: m.SecuritySettingsScreen,
  }));
export const loadImportWallet = () =>
  import('./import-wallet').then((m) => ({
    default: m.ImportWalletScreen,
  }));
// S3-A (P1 item 8): one Backup screen — the Recovery phrase tab and
// the Backup shares tab live in screens/backup.tsx. The old
// /backup-shares route redirects to /mnemonic-backup?tab=shares, so the
// Security link and any saved link still land on the right tab.
export const loadBackup = () =>
  import('./backup').then((m) => ({
    default: m.BackupScreen,
  }));
export const loadReceive = () =>
  import('./receive').then((m) => ({ default: m.ReceiveScreen }));
export const loadBuy = () =>
  import('./buy').then((m) => ({ default: m.BuyScreen }));
export const loadSend = () =>
  import('./send').then((m) => ({ default: m.SendScreen }));
// Batch 3 (2026-12-13): send from an imported private key — its own
// lazy chunk, reached from Wallets and the import screen.
export const loadSendImportedKey = () =>
  import('./send-imported-key').then((m) => ({
    default: m.SendImportedKeyScreen,
  }));
export const loadTransactionHistory = () =>
  import('./transaction-history').then((m) => ({
    default: m.TransactionHistoryScreen,
  }));
export const loadTransactionDetail = () =>
  import('./transaction-detail').then((m) => ({
    default: m.TransactionDetailScreen,
  }));
export const loadTrackTransaction = () =>
  import('./track-transaction').then((m) => ({
    default: m.TrackTransactionScreen,
  }));
export const loadNetworkSelection = () =>
  import('./network-selection').then((m) => ({
    default: m.NetworkSelectionScreen,
  }));
export const loadWalletManagement = () =>
  import('./wallet-management').then((m) => ({
    default: m.WalletManagementScreen,
  }));
export const loadAddressBook = () =>
  import('./address-book').then((m) => ({
    default: m.AddressBookScreen,
  }));
// Repo-survey follow-through Lane 3: price alerts (owner-named 24th
// UX point) — a lazy route like the others, its own chunk.
export const loadPriceAlerts = () =>
  import('./price-alerts').then((m) => ({
    default: m.PriceAlertsScreen,
  }));
// Lane 6 (UX-major programme): the Swap screen is a lazy route like
// the others — its own chunk, never in the main bundle. Quotes only;
// nothing in it signs or broadcasts.
export const loadSwap = () =>
  import('./swap').then((m) => ({ default: m.SwapScreen }));
export const loadLock = () =>
  import('./lock').then((m) => ({ default: m.LockScreen }));
// Lane H (second deep-audit programme): the Development Activity
// Timeline is a lazy route like the others — its own chunk, never in
// the main bundle. It reads bundled build-time data only.
export const loadActivityTimeline = () =>
  import('./activity-timeline').then((m) => ({
    default: m.ActivityTimelineScreen,
  }));
// S6 (UI/UX next-phase): the payment pages — the merchant create form
// and the public payer page, each its own chunk, never in the entry
// chunk. The payer page renders with no vault, so it must not pull
// the vault (or the WASM core) into its chunk.
export const loadPaymentCreate = () =>
  import('./payment-create').then((m) => ({ default: m.PaymentCreateScreen }));
export const loadPaymentPage = () =>
  import('./payment-page').then((m) => ({ default: m.PaymentPageScreen }));

// A detail path (/assets/<chain> or /assets/<chain>/<token>) needs the
// detail loader, not the /assets list loader the first segment maps to.
export function isAssetDetailPath(to: string): boolean {
  return /^\/assets\/[^/]+/.test(to);
}

// A transaction-detail path (/transactions/<id>) needs the detail
// loader, not the /transactions history loader the first segment maps
// to — the same shape as isAssetDetailPath above (L-03).
export function isTransactionDetailPath(to: string): boolean {
  return /^\/transactions\/[^/]+/.test(to);
}

// Mutable by design: app/app.tsx registers the '/assets' and
// '/assets-detail' loaders at
// startup (see the header note - the loader cannot live in this
// module). Nothing else writes to this map.
export const ROUTE_PRELOADERS: Record<string, () => Promise<unknown>> = {
  '/create-wallet': loadCreateWallet,
  '/security': loadSecuritySettings,
  '/import-wallet': loadImportWallet,
  '/mnemonic-backup': loadBackup,
  '/receive': loadReceive,
  '/buy': loadBuy,
  '/send': loadSend,
  '/send-imported-key': loadSendImportedKey,
  '/transactions': loadTransactionHistory,
  '/track': loadTrackTransaction,
  '/networks': loadNetworkSelection,
  '/wallets': loadWalletManagement,
  '/address-book': loadAddressBook,
  '/alerts': loadPriceAlerts,
  '/activity-timeline': loadActivityTimeline,
  '/swap': loadSwap,
  '/lock': loadLock,
  '/pay': loadPaymentPage,
  '/pay/create': loadPaymentCreate,
};

/** Register one more route preloader (app/app.tsx registers '/assets'
 * and '/assets-detail'). */
export function registerRoutePreloader(path: string, loader: () => Promise<unknown>): void {
  ROUTE_PRELOADERS[path] = loader;
}

const preloadedRoutes = new Set<string>();

// Route-chunk preloading (MetaMask's preload pattern): hovering or
// focusing a nav link starts loading that route's chunk, so the click
// itself renders at once. The desktop sidebar (sidebar-nav.tsx) can
// reuse this export. A failed preload is swallowed — it must never
// break navigation, and the click itself still loads the chunk.
export function preloadRoute(to: string): void {
  const firstSegment = `/${to.split('/').filter(Boolean)[0] ?? ''}`;
  const loader =
    ROUTE_PRELOADERS[to] ??
    (isAssetDetailPath(to)
      ? ROUTE_PRELOADERS['/assets-detail']
      : isTransactionDetailPath(to)
        ? loadTransactionDetail
        : ROUTE_PRELOADERS[firstSegment]);
  if (!loader || preloadedRoutes.has(to)) return;
  preloadedRoutes.add(to);
  loader().catch(() => {
    // A failed preload is not fatal: the navigation retries the import,
    // so allow a later hover to try again.
    preloadedRoutes.delete(to);
  });
}
