// The /assets list loader lives here (app layer), not in
// screens/route-preload.ts - and that split is what breaks the
// check-wallet-cycles cycle (Lane G, Phase 11):
//   screens/asset-list.tsx statically imports screens/asset-rows.tsx,
//   and asset-rows.tsx imports preloadRoute from screens/route-preload.ts,
// so a loadAssetList edge out of route-preload.ts would close the loop
// asset-rows -> route-preload -> asset-list -> asset-rows. The loader
// therefore lives in app/ (which no screen imports) and app/app.tsx
// registers it into ROUTE_PRELOADERS at startup via
// registerRoutePreloader, so hovering the Assets nav item still
// preloads the list chunk exactly as before.
// (Chunk note: asset-list is also statically imported by dashboard.tsx,
// so it is in the entry chunk either way - this dynamic import does not
// split the chunk; it only warms the lazy route.)
export const loadAssetList = () =>
  import('../screens/asset-list').then((m) => ({ default: m.AssetListScreen }));
