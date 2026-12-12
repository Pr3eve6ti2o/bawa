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

const SW_VERSION = "bawa-sw-25027870d517";
const PRECACHE_URLS = ["/bawa/assets/index-CVDXyn5G.js","/bawa/assets/vault-ERNHlPbu.js","/bawa/assets/core-CCS6nlpf.js","/bawa/assets/watch-only-families-CSnJSVNY.js","/bawa/assets/preload-helper-Cqgpaimp.js","/bawa/assets/utils-BJM3M1h5.js","/bawa/assets/devnet-bC2kseqE.js","/bawa/assets/address-codecs-B-Eb5VM3.js","/bawa/assets/chains-B0CRXhfV.js","/bawa/assets/secp256k1-CfFx8hs7.js","/bawa/assets/sha2-CLO_lGbi.js","/bawa/assets/rolldown-runtime-BCiCTKAo.js","/bawa/assets/sha256-CYMec0pR.js","/bawa/assets/withTimeout-Cb7ve5TN.js","/bawa/assets/coin-type-keys-CUQtJJuv.js","/bawa/assets/tracker-D-vKl1tP.js","/bawa/assets/kaspa-address-ySD5fECe.js","/bawa/assets/tokens-D8bkISli.js","/bawa/assets/starknet-derive-BBZ31zPp.js","/bawa/assets/address-detection-CyMFxrUR.js","/bawa/assets/chain-amount-format-DOI7533C.js","/bawa/assets/adapters-6_xmaPUS.js","/bawa/assets/token-verification-DjcIC-Ok.js","/bawa/assets/chain-search-select-oSDdOFLB.js","/bawa/assets/jsx-runtime-BB9-612F.js","/bawa/assets/token-logo-4OxaGLck.js","/bawa/assets/icons-BKBweeUe.js","/bawa/assets/react-Cva3sfk7.js","/bawa/assets/label-CogqKQGf.js","/bawa/assets/utils-BiyX7irU.js","/bawa/assets/template-BQqNEXA1.js","/bawa/assets/copy-button-C7hFM3_r.js","/bawa/assets/button-DFIGRcrx.js","/bawa/assets/badge-ByB4XgUU.js","/bawa/assets/token-prices-BjOekRLA.js","/bawa/assets/prices-BJk1LmMm.js","/bawa/assets/price-feed-types-BhW6Af__.js","/bawa/assets/wallet-context-DNCT70qa.js","/bawa/assets/lib-DRADykuM.js","/bawa/assets/card-Dba0zomx.js","/bawa/assets/abstract-DAoL8swj.webp","/bawa/assets/algorand-D7KS34lB.webp","/bawa/assets/apechain-u0qunfPK.webp","/bawa/assets/aptos-BcahY9cO.webp","/bawa/assets/arbitrum-BHBoRy_F.webp","/bawa/assets/arbnova-CuJ-xEIk.webp","/bawa/assets/arc-BUEVwUYf.webp","/bawa/assets/astar-Cd74-L1w.webp","/bawa/assets/aurora-lwEC4zyw.webp","/bawa/assets/avalanchec-VlaalAbR.webp","/bawa/assets/axelar-EGQR0POE.webp","/bawa/assets/baloo-2-devanagari-wght-normal-B4j4n2PV.woff2","/bawa/assets/baloo-2-latin-ext-wght-normal-Dz43yst_.woff2","/bawa/assets/baloo-2-latin-wght-normal-B_TVFhwJ.woff2","/bawa/assets/baloo-2-vietnamese-wght-normal-C4ZonJY6.woff2","/bawa/assets/base-DEsjdp7Q.webp","/bawa/assets/berachain-B3mpv6De.webp","/bawa/assets/bitcoin-B-w4JoX7.webp","/bawa/assets/bob-D5vSb1uQ.webp","/bawa/assets/boba-DIvn2y3R.webp","/bawa/assets/cardano-Bg-XTMRM.webp","/bawa/assets/celestia-Baq3dsX1.webp","/bawa/assets/celo-BLm5MO_H.webp","/bawa/assets/cfxevm-CNlqvhTf.webp","/bawa/assets/chiliz-Ect_vbHM.webp","/bawa/assets/classic-CwmEfYW3.webp","/bawa/assets/core-Bp3W20Ne.webp","/bawa/assets/cosmos-PBe37_ND.webp","/bawa/assets/cronos-1Dsd4pZF.webp","/bawa/assets/dai-uqwOeux3.webp","/bawa/assets/doge-CWrAwo4M.webp","/bawa/assets/dydx-DizR9-Hz.webp","/bawa/assets/ethereum-B2HoYgx4.webp","/bawa/assets/fantom-DVspTAEv.webp","/bawa/assets/filecoin-D8-aFICQ.webp","/bawa/assets/flare-BIiXizFy.webp","/bawa/assets/flowevm-CUR2SvZH.webp","/bawa/assets/fraxtal-BPXoD0RQ.webp","/bawa/assets/fuse-BW459X1v.webp","/bawa/assets/gnosis-C5UEi8ud.webp","/bawa/assets/hedera-D0d1NnAx.webp","/bawa/assets/hemi-CQ_1fj7c.webp","/bawa/assets/hyperevm-CSIJmSdw.webp","/bawa/assets/hyperliquid-QksCJ1Jt.webp","/bawa/assets/immutable-C444XsQQ.webp","/bawa/assets/index-DrOy9Nkd.css","/bawa/assets/ink-CMBMZMTb.webp","/bawa/assets/inter-cyrillic-400-normal-obahsSVq.woff2","/bawa/assets/inter-cyrillic-500-normal-BasfLYem.woff2","/bawa/assets/inter-cyrillic-600-normal-CWCymEST.woff2","/bawa/assets/inter-cyrillic-700-normal-CjBOestx.woff2","/bawa/assets/inter-cyrillic-ext-400-normal-BQZuk6qB.woff2","/bawa/assets/inter-cyrillic-ext-500-normal-B0yAr1jD.woff2","/bawa/assets/inter-cyrillic-ext-600-normal-Dfes3d0z.woff2","/bawa/assets/inter-cyrillic-ext-700-normal-BjwYoWNd.woff2","/bawa/assets/inter-greek-400-normal-B4URO6DV.woff2","/bawa/assets/inter-greek-500-normal-BIZE56-Y.woff2","/bawa/assets/inter-greek-600-normal-plRanbMR.woff2","/bawa/assets/inter-greek-700-normal-C3JjAnD8.woff2","/bawa/assets/inter-greek-ext-400-normal-DGGRlc-M.woff2","/bawa/assets/inter-greek-ext-500-normal-C4iEst2y.woff2","/bawa/assets/inter-greek-ext-600-normal-DRtmH8MT.woff2","/bawa/assets/inter-greek-ext-700-normal-qfdV9bQt.woff2","/bawa/assets/inter-latin-400-normal-C38fXH4l.woff2","/bawa/assets/inter-latin-500-normal-Cerq10X2.woff2","/bawa/assets/inter-latin-600-normal-LgqL8muc.woff2","/bawa/assets/inter-latin-700-normal-Yt3aPRUw.woff2","/bawa/assets/inter-latin-ext-400-normal-C1nco2VV.woff2","/bawa/assets/inter-latin-ext-500-normal-CV4jyFjo.woff2","/bawa/assets/inter-latin-ext-600-normal-D2bJ5OIk.woff2","/bawa/assets/inter-latin-ext-700-normal-Ca8adRJv.woff2","/bawa/assets/inter-vietnamese-400-normal-DMkecbls.woff2","/bawa/assets/inter-vietnamese-500-normal-DOriooB6.woff2","/bawa/assets/inter-vietnamese-600-normal-Cc8MFFhd.woff2","/bawa/assets/inter-vietnamese-700-normal-DlLaEgI2.woff2","/bawa/assets/iotexevm-BTSKEWx_.webp","/bawa/assets/jetbrains-mono-cyrillic-400-normal-BEIGL1Tu.woff2","/bawa/assets/jetbrains-mono-cyrillic-ext-400-normal-C_uLvvQ5.woff2","/bawa/assets/jetbrains-mono-greek-400-normal-C190GLew.woff2","/bawa/assets/jetbrains-mono-latin-400-normal-V6pRDFza.woff2","/bawa/assets/jetbrains-mono-latin-ext-400-normal-Bc8Ftmh3.woff2","/bawa/assets/jetbrains-mono-vietnamese-400-normal-ByoDsISC.woff2","/bawa/assets/juno-6o3P5jSO.webp","/bawa/assets/kaspa-BECJMXFz.webp","/bawa/assets/kavaevm-CBmGfWfY.webp","/bawa/assets/linea-BJIBehnh.webp","/bawa/assets/link-B328iydu.webp","/bawa/assets/litecoin-BBLEgHdl.webp","/bawa/assets/manta-d1q_dw_h.webp","/bawa/assets/mantle-BDvYdKAU.webp","/bawa/assets/metis-w1YaU7fW.webp","/bawa/assets/mode-twdXh9pu.webp","/bawa/assets/monad-CdSbBgNK.webp","/bawa/assets/nativeinjective-DKSjK7cg.webp","/bawa/assets/near-D2jdTK1j.webp","/bawa/assets/noble-AoUSD4y0.webp","/bawa/assets/noto-sans-sc-latin-400-normal-C8q2FS1w.woff2","/bawa/assets/noto-sans-sc-latin-600-normal-D5ts6k_I.woff2","/bawa/assets/noto-sans-sc-latin-700-normal-BzR54Sjf.woff2","/bawa/assets/opbnb-yFNeWoO-.webp","/bawa/assets/optimism-BmYzymVl.webp","/bawa/assets/osmosis-CCLrNNay.webp","/bawa/assets/pharos-BoNU8FjO.webp","/bawa/assets/plasma-D72fU9YQ.webp","/bawa/assets/polkadot-DoXvEUXx.webp","/bawa/assets/polygon-DAuhjDH1.webp","/bawa/assets/provenance-D4I9orLj.webp","/bawa/assets/pulsechain-N1Y1TOuK.webp","/bawa/assets/ripple-CGmpHwi_.webp","/bawa/assets/robinhood-WzWgTbuk.webp","/bawa/assets/ronin-0mOM9JYl.webp","/bawa/assets/rootstock-DfAOcT2i.webp","/bawa/assets/scroll-CQVj-9VA.webp","/bawa/assets/sei-CoNTShKk.webp","/bawa/assets/seievm-By-qrm1v.webp","/bawa/assets/smartchain-B4vr2D77.webp","/bawa/assets/solana-TrMGMQro.webp","/bawa/assets/soneium-CSgPmmL_.webp","/bawa/assets/songbird-D-IS9XHh.webp","/bawa/assets/sonic-C2ekR51W.webp","/bawa/assets/stable-CMAP8MoC.webp","/bawa/assets/starknet-pV6phNnQ.webp","/bawa/assets/stellar--ZjP618m.webp","/bawa/assets/sui-DKxOx4ZI.webp","/bawa/assets/syscoin-B6z6nX0i.webp","/bawa/assets/taiko-DwJDhvec.webp","/bawa/assets/telos-DrE3_MGW.webp","/bawa/assets/tezos-CuZBpbpv.webp","/bawa/assets/theta-D4twUiND.webp","/bawa/assets/ton-Dxf7UDCK.webp","/bawa/assets/tron-DIIqeLRO.webp","/bawa/assets/uni-BNQmGUXU.webp","/bawa/assets/unichain-DHgqj8Px.webp","/bawa/assets/usdc-D522Feaf.webp","/bawa/assets/usdt-DajLtUv3.webp","/bawa/assets/usdt0-C9KAjkNk.webp","/bawa/assets/velas-DYWfm3zE.webp","/bawa/assets/wbtc-DldBP5gU.webp","/bawa/assets/weth-s47iw14z.webp","/bawa/assets/worldchain-C0GbhZ9i.webp","/bawa/assets/xdc-BT74HNT3.webp","/bawa/assets/xlayer-CSu3yhL6.webp","/bawa/assets/zetaevm-Dtb11Wgc.webp","/bawa/assets/zksync-CrYItC32.webp","/bawa/assets/zora-D4jteYjM.webp","/bawa/favicon.svg","/bawa/index.html","/bawa/offline.html","/bawa/offline.js"];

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
