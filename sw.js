// Bawa app-shell service worker (Lane 3D, Rank 4). Hand-rolled, no
// Workbox: the precache manifest is injected at build time by the
// `bawa-sw` plugin in vite.config.ts, which replaces the two placeholder
// lines below (SW_VERSION, PRECACHE_URLS) and fails the build if the
// replacement does not happen. This file is never executed by Node — it
// is served as dist/sw.js, a separate static file, never bundled into
// dist/assets/*.js.
//
// Strategies (per-resource, no RPC/API data is ever cached — balances
// are money; the app-level localStorage caches already own TTL and
// stale UI):
// - Navigations: stale-while-revalidate for index.html, but the fresh
//   shell wins when it changed (audit W-18, 2026-11-30): the cached
//   shell serves at once unless the network fetch proves the shell body
//   differs, in which case the fresh response serves at once — a user
//   never runs the previous shell once after a security fix while
//   online. The wait for that proof is bounded
//   (NAVIGATION_FRESH_WAIT_MS); past it, or offline, the cached shell
//   serves and the background refresh lands in the cache for the next
//   navigation. A failed navigation with no cached shell serves the
//   precached offline page.
// - Hashed dist/assets/* (entry JS, CSS, fonts, logos, lazy route
//   chunks once fetched): CACHE-FIRST — Vite content-hashes the
//   filenames, so a hash change is a new URL and the cache can never
//   serve a stale bundle.
// - wallet-core.wasm: RUNTIME-CACHE after its first on-demand use
//   only — the 10.4 MB file is NEVER precached, and the app never
//   fetches it on boot (Lane J), so the first derivation still pays
//   the download and the second is compile-only.
// - Everything else (RPC/API/provider fetches, sw.js itself): pass
//   through untouched.
// Caches are versioned (bawa-shell-<version>, bawa-wasm-<version>);
// activate deletes any older bawa-* cache. The CSP (script-src
// 'self') allows this same-origin worker script; the frame-buster in
// index.html is unaffected.

const SW_VERSION = "bawa-sw-cbc7767a4040";
const PRECACHE_URLS = ["/assets/index-DF_9XpgF.js","/assets/vault-BHHP74VJ.js","/assets/core-BVRmutP_.js","/assets/watch-only-families-CSnJSVNY.js","/assets/preload-helper-w06u91kH.js","/assets/utils-BJM3M1h5.js","/assets/devnet-nhdU71sW.js","/assets/address-codecs-B-Eb5VM3.js","/assets/chains-DDpddhMK.js","/assets/secp256k1-CfFx8hs7.js","/assets/sha2-CLO_lGbi.js","/assets/rolldown-runtime-BCiCTKAo.js","/assets/sha256-CYMec0pR.js","/assets/withTimeout-DfwWPogQ.js","/assets/coin-type-keys-CUQtJJuv.js","/assets/tracker-EMjHlckG.js","/assets/kaspa-address-ySD5fECe.js","/assets/tokens-u-d-JxNG.js","/assets/starknet-derive-BBZ31zPp.js","/assets/address-detection-CyMFxrUR.js","/assets/chain-amount-format-DOI7533C.js","/assets/adapters-DIK6Amu1.js","/assets/token-verification-YERWflJ7.js","/assets/chain-search-select-BNHkqirk.js","/assets/jsx-runtime-BB9-612F.js","/assets/token-logo-YY6jXl2M.js","/assets/icons-BKBweeUe.js","/assets/react-Cva3sfk7.js","/assets/label-DJWbYkJn.js","/assets/button-ChgbhFFX.js","/assets/template-Lli5nE5H.js","/assets/copy-button-CVxLQ_u1.js","/assets/badge-Y5RWOYuh.js","/assets/token-prices-DBQ43xk6.js","/assets/prices-CfleCbOd.js","/assets/price-feed-types-js92XGXB.js","/assets/wallet-context-DKniijn3.js","/assets/lib-FRfkqeyu.js","/assets/abstract-DAoL8swj.webp","/assets/algorand-D7KS34lB.webp","/assets/apechain-u0qunfPK.webp","/assets/aptos-BcahY9cO.webp","/assets/arbitrum-BHBoRy_F.webp","/assets/arbnova-CuJ-xEIk.webp","/assets/arc-BUEVwUYf.webp","/assets/astar-Cd74-L1w.webp","/assets/aurora-lwEC4zyw.webp","/assets/avalanchec-VlaalAbR.webp","/assets/axelar-EGQR0POE.webp","/assets/baloo-2-devanagari-wght-normal-B4j4n2PV.woff2","/assets/baloo-2-latin-ext-wght-normal-Dz43yst_.woff2","/assets/baloo-2-latin-wght-normal-B_TVFhwJ.woff2","/assets/baloo-2-vietnamese-wght-normal-C4ZonJY6.woff2","/assets/base-DEsjdp7Q.webp","/assets/berachain-B3mpv6De.webp","/assets/bitcoin-B-w4JoX7.webp","/assets/bob-D5vSb1uQ.webp","/assets/boba-DIvn2y3R.webp","/assets/cardano-Bg-XTMRM.webp","/assets/celestia-Baq3dsX1.webp","/assets/celo-BLm5MO_H.webp","/assets/cfxevm-CNlqvhTf.webp","/assets/chiliz-Ect_vbHM.webp","/assets/classic-CwmEfYW3.webp","/assets/core-Bp3W20Ne.webp","/assets/cosmos-PBe37_ND.webp","/assets/cronos-1Dsd4pZF.webp","/assets/dai-uqwOeux3.webp","/assets/doge-CWrAwo4M.webp","/assets/dydx-DizR9-Hz.webp","/assets/ethereum-B2HoYgx4.webp","/assets/fantom-DVspTAEv.webp","/assets/filecoin-D8-aFICQ.webp","/assets/flare-BIiXizFy.webp","/assets/flowevm-CUR2SvZH.webp","/assets/fraxtal-BPXoD0RQ.webp","/assets/fuse-BW459X1v.webp","/assets/gnosis-C5UEi8ud.webp","/assets/hedera-D0d1NnAx.webp","/assets/hemi-CQ_1fj7c.webp","/assets/hyperevm-CSIJmSdw.webp","/assets/hyperliquid-QksCJ1Jt.webp","/assets/immutable-C444XsQQ.webp","/assets/index-b2FyJyXa.css","/assets/ink-CMBMZMTb.webp","/assets/inter-latin-400-normal-C38fXH4l.woff2","/assets/inter-latin-500-normal-Cerq10X2.woff2","/assets/inter-latin-600-normal-LgqL8muc.woff2","/assets/inter-latin-700-normal-Yt3aPRUw.woff2","/assets/iotexevm-BTSKEWx_.webp","/assets/jetbrains-mono-latin-400-normal-V6pRDFza.woff2","/assets/juno-6o3P5jSO.webp","/assets/kaspa-BECJMXFz.webp","/assets/kavaevm-CBmGfWfY.webp","/assets/linea-BJIBehnh.webp","/assets/link-B328iydu.webp","/assets/litecoin-BBLEgHdl.webp","/assets/manta-d1q_dw_h.webp","/assets/mantle-BDvYdKAU.webp","/assets/metis-w1YaU7fW.webp","/assets/mode-twdXh9pu.webp","/assets/monad-CdSbBgNK.webp","/assets/nativeinjective-DKSjK7cg.webp","/assets/near-D2jdTK1j.webp","/assets/noble-AoUSD4y0.webp","/assets/noto-sans-sc-latin-400-normal-C8q2FS1w.woff2","/assets/noto-sans-sc-latin-600-normal-D5ts6k_I.woff2","/assets/noto-sans-sc-latin-700-normal-BzR54Sjf.woff2","/assets/opbnb-yFNeWoO-.webp","/assets/optimism-BmYzymVl.webp","/assets/osmosis-CCLrNNay.webp","/assets/pharos-BoNU8FjO.webp","/assets/plasma-D72fU9YQ.webp","/assets/polkadot-DoXvEUXx.webp","/assets/polygon-DAuhjDH1.webp","/assets/provenance-D4I9orLj.webp","/assets/pulsechain-N1Y1TOuK.webp","/assets/ripple-CGmpHwi_.webp","/assets/robinhood-WzWgTbuk.webp","/assets/ronin-0mOM9JYl.webp","/assets/rootstock-DfAOcT2i.webp","/assets/scroll-CQVj-9VA.webp","/assets/sei-CoNTShKk.webp","/assets/seievm-By-qrm1v.webp","/assets/smartchain-B4vr2D77.webp","/assets/solana-TrMGMQro.webp","/assets/soneium-CSgPmmL_.webp","/assets/songbird-D-IS9XHh.webp","/assets/sonic-C2ekR51W.webp","/assets/stable-CMAP8MoC.webp","/assets/starknet-pV6phNnQ.webp","/assets/stellar--ZjP618m.webp","/assets/sui-DKxOx4ZI.webp","/assets/syscoin-B6z6nX0i.webp","/assets/taiko-DwJDhvec.webp","/assets/telos-DrE3_MGW.webp","/assets/tezos-CuZBpbpv.webp","/assets/theta-D4twUiND.webp","/assets/ton-Dxf7UDCK.webp","/assets/tron-DIIqeLRO.webp","/assets/uni-BNQmGUXU.webp","/assets/unichain-DHgqj8Px.webp","/assets/usdc-D522Feaf.webp","/assets/usdt-DajLtUv3.webp","/assets/usdt0-C9KAjkNk.webp","/assets/velas-DYWfm3zE.webp","/assets/wbtc-DldBP5gU.webp","/assets/weth-s47iw14z.webp","/assets/worldchain-C0GbhZ9i.webp","/assets/xdc-BT74HNT3.webp","/assets/xlayer-CSu3yhL6.webp","/assets/zetaevm-Dtb11Wgc.webp","/assets/zksync-CrYItC32.webp","/assets/zora-D4jteYjM.webp","/favicon.svg","/index.html","/offline.html","/offline.js"];

const SHELL_CACHE = `bawa-shell-${SW_VERSION}`;
const WASM_CACHE = `bawa-wasm-${SW_VERSION}`;
// The manifest always carries <base>index.html and <base>offline.html
// (the plugin guarantees both). The base is derived from the index
// URL so the same worker works under /bawa/ and under / (e2e build).
const INDEX_URL = PRECACHE_URLS.find((url) => url.endsWith('/index.html'));
const OFFLINE_URL = PRECACHE_URLS.find((url) => url.endsWith('/offline.html'));
const BASE_PATH =
  INDEX_URL === undefined ? '/' : INDEX_URL.slice(0, -'index.html'.length);
const PRECACHE_SET = new Set(PRECACHE_URLS);

const scope = globalThis;

scope.addEventListener('install', (event) => {
  event.waitUntil(
    scope.caches
      .open(SHELL_CACHE)
      .then((cache) => cache.addAll(PRECACHE_URLS))
      .then(() => scope.skipWaiting()),
  );
});

scope.addEventListener('activate', (event) => {
  event.waitUntil(
    scope.caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter(
              (key) =>
                key.startsWith('bawa-') && key !== SHELL_CACHE && key !== WASM_CACHE,
            )
            .map((key) => scope.caches.delete(key)),
        ),
      )
      .then(() => scope.clients.claim()),
  );
});

async function cacheFirst(request, cacheName) {
  const cache = await scope.caches.open(cacheName);
  // Match by URL string, NOT by the fetch event's Request object,
  // and ignore Vary: observed 2026-11-29 in Chromium — vite preview
  // answers every asset with `Vary: Origin`, and Cache.match then
  // compares the query's Origin header against the header of the
  // request that stored the entry. The precache fetch (from the
  // worker) sends no Origin, while a document subresource fetch
  // sends `Origin: <page origin>` — so cache.match(event.request)
  // MISSES entries that cache.match(url-string) hits, and the
  // cached shell could not boot offline. Matching by URL with
  // ignoreVary makes the cache key the URL alone (the responses
  // are same-origin and never vary by Origin in practice).
  const cached = await cache.match(request.url, {
    ignoreSearch: true,
    ignoreVary: true,
  });
  if (cached !== undefined) return cached;
  const response = await scope.fetch(request);
  if (response.ok) await cache.put(request, response.clone());
  return response;
}

// How long a navigation waits for the network before serving the cached
// shell (audit W-18, 2026-11-30): the shell is small, so a fast network
// answers well inside this; past it, the cached shell serves and the
// background refresh still lands in the cache for the next navigation.
const NAVIGATION_FRESH_WAIT_MS = 2000;

async function handleNavigation() {
  if (INDEX_URL === undefined) return scope.fetch(scope.location.href);
  const cache = await scope.caches.open(SHELL_CACHE);
  const cached = await cache.match(INDEX_URL, {
    ignoreSearch: true,
    ignoreVary: true,
  });
  const network = scope
    .fetch(INDEX_URL)
    .then(async (response) => {
      if (!response.ok) return undefined;
      // A shell change (e.g. a security fix) shows only in the body: the
      // URL is the same every build, so compare the fresh body with the
      // cached one and serve the fresh shell at once when they differ.
      // The clones are consumed by the put and the read; the original is
      // returned untouched. An unreadable body is treated as unchanged —
      // the put above already stored the new shell for the next
      // navigation, so the stale serve costs one load at most.
      const freshText = await response
        .clone()
        .text()
        .catch(() => undefined);
      await cache.put(INDEX_URL, response.clone());
      if (cached === undefined) return response;
      const cachedText = await cached
        .clone()
        .text()
        .catch(() => undefined);
      if (
        freshText !== undefined &&
        cachedText !== undefined &&
        cachedText !== freshText
      ) {
        return response;
      }
      return undefined;
    })
    .catch(() => undefined);
  if (cached !== undefined) {
    // Serve the cached shell at once when the network is slow, fails, or
    // confirms the shell is unchanged; serve the fresh shell at once
    // when the network proves it changed.
    const fresh = await Promise.race([
      network,
      new Promise((resolve) =>
        setTimeout(() => resolve(undefined), NAVIGATION_FRESH_WAIT_MS),
      ),
    ]);
    if (fresh !== undefined) return fresh;
    void network;
    return cached;
  }
  const fresh = await network;
  if (fresh !== undefined) return fresh;
  if (OFFLINE_URL !== undefined) {
    const offline = await cache.match(OFFLINE_URL, {
      ignoreSearch: true,
      ignoreVary: true,
    });
    if (offline !== undefined) return offline;
  }
  return new Response('Bawa Web Wallet is offline.', { status: 503 });
}

scope.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET') return;
  const url = new URL(request.url);
  // Cross-origin (every RPC/API/provider origin): never intercepted,
  // never cached.
  if (url.origin !== scope.location.origin) return;
  const path = url.pathname;
  // The worker script itself: let the browser manage updates.
  if (path === `${BASE_PATH}sw.js`) return;
  if (request.mode === 'navigate') {
    event.respondWith(handleNavigation());
    return;
  }
  // wallet-core.wasm: runtime-cached after first on-demand use only.
  if (path === `${BASE_PATH}wallet-core.wasm`) {
    event.respondWith(cacheFirst(request, WASM_CACHE));
    return;
  }
  // Precached shell files + hashed assets (including lazy route chunks
  // once fetched): cache-first.
  if (PRECACHE_SET.has(path) || path.startsWith(`${BASE_PATH}assets/`)) {
    event.respondWith(cacheFirst(request, SHELL_CACHE));
  }
});
