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
// Caches are versioned (bawa-shell-<version> per deploy,
// bawa-wasm-<wasm hash> per wallet-core build); activate deletes
// older bawa-* caches but keeps the most recent previous shell
// cache, so a page still running the old shell can fetch its
// lazy chunks after a deploy (iter66). The CSP (script-src
// 'self') allows this same-origin worker script; the frame-buster in
// index.html is unaffected.

// __BAWA_SW_VERSION__: replaced at build time
const SW_VERSION = 'dev';
// __BAWA_WASM_VERSION__: replaced at build time
const WASM_VERSION = 'dev';
// __BAWA_PRECACHE_URLS__: replaced at build time
const PRECACHE_URLS = [];

const SHELL_CACHE = `bawa-shell-${SW_VERSION}`;
// Iter66: the WASM cache is keyed by the wasm bytes, not the
// shell version. Keyed by shell version, every deploy deleted
// it and the next derivation re-downloaded 10.36 MB of pinned,
// unchanged wasm.
const WASM_CACHE = `bawa-wasm-${WASM_VERSION}`;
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
      .then((keys) => {
        // Iter66: keep the most recent previous shell cache
        // (CacheStorage keys are in creation order). The page
        // that triggered this update still runs the old shell;
        // deleting its cache at once left its not-yet-fetched
        // lazy chunks 404ing on the replaced server tree.
        const previousShell = keys
          .filter((key) => key.startsWith('bawa-shell-') && key !== SHELL_CACHE)
          .pop();
        return Promise.all(
          keys
            .filter(
              (key) =>
                key.startsWith('bawa-') &&
                key !== SHELL_CACHE &&
                key !== WASM_CACHE &&
                key !== previousShell,
            )
            .map((key) => scope.caches.delete(key)),
        );
      })
      .then(() => scope.clients.claim()),
  );
});

async function cacheFirst(request, cacheName, fallbackToAnyCache = false) {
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
  // Iter66: an asset the current shell cache lacks may still be
  // in the kept previous shell cache (the open page predates
  // this deploy). Serve it when the network cannot: offline, or
  // a 404 from the replaced server tree.
  const fromKeptCache = async () => {
    if (!fallbackToAnyCache) return undefined;
    return scope.caches.match(request.url, {
      ignoreSearch: true,
      ignoreVary: true,
    });
  };
  let response;
  try {
    response = await scope.fetch(request);
  } catch (error) {
    const kept = await fromKeptCache();
    if (kept !== undefined) return kept;
    throw error;
  }
  if (!response.ok) {
    const kept = await fromKeptCache();
    if (kept !== undefined) return kept;
    return response;
  }
  // Iter66: caching is best-effort. A quota rejection, or a 206
  // range response (which Cache.put rejects), must not fail a
  // fetch that already succeeded.
  if (response.status !== 206) {
    await cache.put(request, response.clone()).catch(() => undefined);
  }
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
      // Iter66: a put rejection (quota) must not discard a
      // fresh shell that fetched fine.
      await cache
        .put(INDEX_URL, response.clone())
        .catch(() => undefined);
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
    event.respondWith(cacheFirst(request, SHELL_CACHE, true));
  }
});
