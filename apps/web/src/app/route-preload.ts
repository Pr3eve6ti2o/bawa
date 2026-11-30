// Route-chunk loaders + preloading (Lane 3D, Rank 7). Extracted from
// app/app.tsx so the asset-row links (screens/asset-rows.tsx) can
// preload the detail chunk on hover/focus without importing app.tsx
// (which would be a cycle: app → dashboard → asset-rows → app).
// The loaders are dynamic imports: the screens below are lazy routes,
// never in the entry chunk.
export const loadAssetDetail = () =>
  import('../screens/asset-detail').then((m) => ({
    default: m.AssetDetailScreen,
  }));
export const loadCreateWallet = () =>
  import('../screens/create-wallet').then((m) => ({
    default: m.CreateWalletScreen,
  }));
export const loadSecuritySettings = () =>
  import('../screens/security-settings').then((m) => ({
    default: m.SecuritySettingsScreen,
  }));
export const loadImportWallet = () =>
  import('../screens/import-wallet').then((m) => ({
    default: m.ImportWalletScreen,
  }));
// S3-A (P1 item 8): one Backup screen — the Recovery phrase tab and
// the Backup shares tab live in screens/backup.tsx. The old
// /backup-shares route redirects to /mnemonic-backup?tab=shares, so the
// Security link and any saved link still land on the right tab.
export const loadBackup = () =>
  import('../screens/backup').then((m) => ({
    default: m.BackupScreen,
  }));
export const loadAssetList = () =>
  import('../screens/asset-list').then((m) => ({ default: m.AssetListScreen }));
export const loadReceive = () =>
  import('../screens/receive').then((m) => ({ default: m.ReceiveScreen }));
export const loadSend = () =>
  import('../screens/send').then((m) => ({ default: m.SendScreen }));
export const loadTransactionHistory = () =>
  import('../screens/transaction-history').then((m) => ({
    default: m.TransactionHistoryScreen,
  }));
export const loadTransactionDetail = () =>
  import('../screens/transaction-detail').then((m) => ({
    default: m.TransactionDetailScreen,
  }));
export const loadTrackTransaction = () =>
  import('../screens/track-transaction').then((m) => ({
    default: m.TrackTransactionScreen,
  }));
export const loadNetworkSelection = () =>
  import('../screens/network-selection').then((m) => ({
    default: m.NetworkSelectionScreen,
  }));
export const loadWalletManagement = () =>
  import('../screens/wallet-management').then((m) => ({
    default: m.WalletManagementScreen,
  }));
export const loadAddressBook = () =>
  import('../screens/address-book').then((m) => ({
    default: m.AddressBookScreen,
  }));
// Repo-survey follow-through Lane 3: price alerts (owner-named 24th
// UX point) — a lazy route like the others, its own chunk.
export const loadPriceAlerts = () =>
  import('../screens/price-alerts').then((m) => ({
    default: m.PriceAlertsScreen,
  }));
// Lane 6 (UX-major programme): the Swap screen is a lazy route like
// the others — its own chunk, never in the main bundle. Quotes only;
// nothing in it signs or broadcasts.
export const loadSwap = () =>
  import('../screens/swap').then((m) => ({ default: m.SwapScreen }));
export const loadLock = () =>
  import('../screens/lock').then((m) => ({ default: m.LockScreen }));

// A detail path (/assets/<chain> or /assets/<chain>/<token>) needs the
// detail loader, not the /assets list loader the first segment maps to.
export function isAssetDetailPath(to: string): boolean {
  return /^\/assets\/[^/]+/.test(to);
}

export const ROUTE_PRELOADERS: Readonly<Record<string, () => Promise<unknown>>> = {
  '/create-wallet': loadCreateWallet,
  '/security': loadSecuritySettings,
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

// Route-chunk preloading (MetaMask's preload pattern): hovering or
// focusing a nav link starts loading that route's chunk, so the click
// itself renders at once. The desktop sidebar (sidebar-nav.tsx) can
// reuse this export. A failed preload is swallowed — it must never
// break navigation, and the click itself still loads the chunk.
export function preloadRoute(to: string): void {
  const firstSegment = `/${to.split('/').filter(Boolean)[0] ?? ''}`;
  const loader =
    ROUTE_PRELOADERS[to] ??
    (isAssetDetailPath(to) ? loadAssetDetail : ROUTE_PRELOADERS[firstSegment]);
  if (!loader || preloadedRoutes.has(to)) return;
  preloadedRoutes.add(to);
  loader().catch(() => {
    // A failed preload is not fatal: the navigation retries the import,
    // so allow a later hover to try again.
    preloadedRoutes.delete(to);
  });
}
