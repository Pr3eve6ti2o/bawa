// The asset-detail loader lives here (app layer), not in
// screens/route-preload.ts - the same split as asset-list-preload.ts,
// and for the same reason: screens/asset-detail.tsx imports
// screens/asset-rows.tsx, and asset-rows.tsx imports preloadRoute from
// screens/route-preload.ts, so a loadAssetDetail edge out of
// route-preload.ts closed the cycle
// asset-rows -> route-preload -> asset-detail -> asset-rows
// (check-wallet-cycles, fixed in the fix-everything final recheck).
// app/app.tsx registers this loader under '/assets-detail' at startup,
// so hovering an asset-row link still preloads the detail chunk.
export const loadAssetDetail = () =>
  import('../screens/asset-detail').then((m) => ({
    default: m.AssetDetailScreen,
  }));
