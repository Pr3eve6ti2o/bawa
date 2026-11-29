# Lane 3D — Service worker + precaching, entry-chunk diet, WASM streaming

**Branch:** `perf-lane3d-shell` · **Base:** token-gaps `6d60fb53` (fix programme tip, DECISIONS §71) · **Date:** 2026-11-29
**Hands-on Muse on this VM, Sol calls: 0, external-model calls: 0. No crypto moved. No push — local commit only; the coordinator merges.**

> Environment note: the task's `/home/boxd` paths do not exist on this VM after the 2026-11-29 runtime restart (hostname `htch-runtime`, home `/home/hatch`). All work is under `/home/hatch`: worktree `/home/hatch/workspace/bawa-perf-3d`, Node v22.23.4 at `/home/hatch/node22/bin`. A runtime restart mid-lane wiped `/home/boxd` and `/tmp` and killed an in-flight baseline run; no code was lost (nothing had been committed yet) and the worktree was re-created at the durable path. No vault profile exists on this VM, so every browser number below is the Welcome shell (no vault); vault-path numbers are not claimed.

## What changed

### Rank 4 — Service worker + precaching

- **`apps/web/scripts/sw-template.mjs` (new, hand-rolled, no Workbox)** — served as `dist/sw.js` (12,788 B), a separate static file, never in `dist/assets/*.js` and outside the bundle gate.
  - Install precaches the app shell: the entry chunk **plus every chunk it statically imports** (the whole boot path — 25 JS chunks, found by walking `imports` from the entry in `generateBundle`), 1 CSS, 41 woff2, 95 webp, `favicon.svg`, `index.html`, `offline.html` — **165 entries, 0 WASM, 0 lazy chunks**. The boot-graph walk (not entry-only) is load-bearing: the first build precached only the entry chunk and the cached shell could not boot offline — its dependency chunks failed with `net::ERR_FAILED` because the first page loads before the worker activates, so its chunk fetches bypass the worker and never populate the runtime cache.
  - Navigations: stale-while-revalidate for `index.html`. Hashed `dist/assets/*`: cache-first. `wallet-core.wasm`: runtime cache-first **after first on-demand use only** (never precached). No RPC/API data is ever cached. Versioned caches (`bawa-shell-<v>`, `bawa-wasm-<v>`); activate deletes older `bawa-*` caches and claims clients.
  - Two matching fixes found by first-hand diagnosis (see § "Two SW bugs found and fixed"):
    1. `cache.match()` by **URL string + `ignoreVary: true`**, not by the fetch event's `Request` object. Vite preview answers every asset with `Vary: Origin` (GitHub Pages answers `Vary: Accept-Encoding`), and `Cache.match` compares the query's header against the header of the request that stored the entry — the worker's precache fetch sends no `Origin`, a document subresource fetch sends one, so `match(event.request)` missed entries that `match(url-string)` hits. With the Request-object match, **all 26 boot assets failed offline even though all 165 entries were provably in the cache**.
    2. The manifest must include the entry's static import graph (above), or the shell cannot boot offline.
- **`apps/web/vite.config.ts`** — `bawa-sw` plugin: builds the manifest, injects it into the template, fails the build if a placeholder survives, and a `closeBundle` guard fails the build if any manifest-listed shell file is missing from `dist/` (the shell files are not in the bundle object at `generateBundle` time — `index.html` is emitted later, `offline.html`/`favicon.svg` are `public/` copies — so they are listed unconditionally and verified afterwards).
- **`apps/web/public/offline.html` (new)** — minimal offline page (inline styles only, approved palette colours), served when a navigation fails with no cached shell.
- **`apps/web/src/app/service-worker.ts` (new)** — `registerServiceWorker(env)`: no-op unless prod + SW present; registers `<base>sw.js` on window load; failures call `onError ?? console.warn`, never throw. Wired in **`apps/web/src/main.tsx`**.

### Rank 7 — Diet the entry chunk: re-lazy the three eager routes behind a correct instant skeleton

- **`apps/web/src/app/app.tsx`** — AssetDetail, CreateWallet, SecuritySettings are `lazy()` again (via loaders in `route-preload.ts`). The Suspense around the Outlet is now **keyed by route pattern**: `<Suspense key={routeKeyForPathname(pathname)} fallback={<RouteSkeleton routeKey={...} />}>`. The key is what fixes the original bug: a plain Suspense keeps showing the previous screen while the chunk loads; changing the key remounts the boundary so the **target screen's skeleton** renders at once. The key is per route *pattern* (`/assets/:chain` → `asset-detail`), so `/assets/eth` → `/assets/sol` does not remount.
- **`apps/web/src/app/route-skeleton.tsx` (new)** — `routeKeyForPathname()` + `RouteSkeleton`: faithful skeletons of the target screen (AssetDetail: back button, header card, balance bar, rows; CreateWallet: real title + 4 step circles; Security: real "Security & backup" h1 + 5 rows), generic `<BawaLoading />` elsewhere. `data-testid="route-skeleton"`, `data-route`, `role="status"`.
- **`apps/web/src/app/route-preload.ts` (new)** — all route loaders + `preloadRoute` extracted from `app.tsx` (so `asset-rows.tsx` can preload without importing `app.tsx`, which would be a cycle). Preload map now includes `/create-wallet` and `/security`; the asset-detail branch runs before the first-segment fallback so `/assets/eth` preloads the detail chunk, not the list chunk. Failed preloads drop out of the `preloadedRoutes` set so a later hover retries.
- **`apps/web/src/screens/asset-rows.tsx`** — hover/focus preload on all 5 asset-detail row links (native chain + 4 token models).

### Rank 8 — WASM streaming: verified, no code change to the lazy policy

- Emscripten glue in the built `boundary-*.js` uses `WebAssembly.instantiateStreaming` with an ArrayBuffer fallback; `loadCore()` fetches with `{credentials:'same-origin'}`. Streaming applies in production (see MIME verification below). The SW runtime-caches `.wasm` after first use (verified below); nothing precaches or preloads it.

## The 123 KB chunk — identified (Lane 2 open check c)

`dist-z10VmA_n.js`, **122,676 B**, exports only `Omniston`. It is the **@ston-fi/omniston-sdk** (protobuf-generated RPC client). Imported only by the entry chunk, via: `asset-detail.tsx` (eager) → `COMPARE_CHAINS` from `wallet/swap-providers.ts` → `stonfi-quotes.ts:100` value-imports `Omniston, BuildTonSwapRequest, …` from `@ston-fi/omniston-sdk`. The only other importer is lazy `swap.tsx`. Re-lazying AssetDetail removes **both** the screen code **and** the 122.7 KB SDK from the entry chunk. It now ships as a separate shared chunk loaded by the lazy asset-detail/swap chunks. No duplicate deps found beyond the already-fixed `long` dedupe precedent in `vite.config.ts`.

## Bundle

| | Base `6d60fb53` | Lane 3D tip | Budget |
|---|---|---|---|
| Total JS in `dist/assets` | 4,578,664 | **4,590,869** | ≤ 6,000,000 |
| Entry `index-*.js` | 483,121 | **380,403 (−102,718, −21.3%)** | — |
| Largest chunk (`boundary-*.js`, WASM glue, lazy) | 2,906,616 | 2,906,625 | ≤ 3,050,000 |
| `dist/sw.js` (separate static file, outside the gate) | — (no SW) | **12,788** | — (recorded here; coordinator records in PERF.md) |
| New route chunks | — | asset-detail 26,321 · create-wallet 18,486 · security-settings 10,111 | — |

Total JS rose 12,205 B despite the 102,718 B entry saving: the three screens' code plus the omniston SDK now live in their own chunks (previously inlined in the entry), plus the new skeleton/preload/registration code and per-chunk overhead. Well inside budget.

## FCP before / after (medians of 3 runs, fresh Chromium context per run, vite preview, PERF.md harness)

Absolute FCP on this VM (~730 ms unthrottled) is much slower than Lane 1's ~190 ms on loud-stone (shared 1.5-CPU VM vs the live Pages CDN). Before→after on **this** harness is the valid comparison.

| Condition | First visit before → after | Repeat visit before → after | JS transfer first before → after | JS transfer repeat before → after | SW-served repeat |
|---|---|---|---|---|---|
| 390px unthrottled | 736 → **880 ms** | 604 → **532 ms** | 217,472 → 187,461 B | 7,500 → **0 B** | 0 → **31 req** |
| 390px Slow 4G | 2,592 → **2,572 ms** | 1,208 → **632 ms** | 217,472 → 187,461 B | 7,500 → **0 B** | 0 → **31 req** |
| 1280px unthrottled | 732 → **752 ms** | 460 → **556 ms** | 217,472 → 187,461 B | 7,500 → **0 B** | 0 → **31 req** |
| 1280px Slow 4G | 2,600 → **2,608 ms** | 1,168 → **600 ms** | 217,472 → 187,461 B | 7,500 → **0 B** | 0 → **31 req** |

Per-run repeat FCP on Slow 4G: before 1208/1212/1208 → after 668/632/524 (390px); before 1148/1196/1168 → after 600/552/608 (1280px) — the halving is well outside run noise. Repeat-visit JS transfer is **0 bytes**: the second load is served entirely from the SW cache (31 requests: index, entry, all boot chunks, CSS, latin fonts). Unthrottled repeat FCP is roughly flat (it was already HTTP-cached; per-run spreads overlap). First-visit FCP is flat on Slow 4G (the entry diet offsets SW install contention) and slightly worse unthrottled on this VM (736→880 ms at 390px) — the SW install fetch storm (165 files) contends for CPU on this 1.5-CPU machine; watch it on loud-stone, where install is cheaper.

**Contaminated run discarded:** the first AFTER measurement ran while the full vitest suite was running in parallel and showed FCP 1,016–3,004 ms with `swControlled: false` on every repeat — the suite starved the install (the 800 ms repeat window raced it). It was re-run clean after the suite finished; only the clean run is tabulated above. The harness now waits for `navigator.serviceWorker.ready` (bounded 30 s) before the repeat visit, so a repeat measures the steady state, not an install race.

## WASM MIME verification (Lane 2 open check b)

Live site, first-hand, 2026-11-29: `curl -sI https://pr3eve6ti2o.github.io/bawa/wallet-core.wasm` → `HTTP/1.1 200 OK`, **`Content-Type: application/wasm`**, `Cache-Control: max-age=600`, `Last-Modified: Sun, 29 Nov 2026 05:01:26 GMT`. Live build is still `75429bb9` (the fix programme `6d60fb53` is not yet republished — the coordinator's job). Streaming instantiation therefore applies in production. No hosting workaround needed or invented.

SW runtime-caching of `.wasm` (verified in the browser, `perf-3d-sw.json`): two `create-wallet` visits in one context — both WASM requests `fromServiceWorker: true`, status 200; after first use `caches.match('/bawa/wallet-core.wasm')` returns status 200, **10,422,325 bytes**. Second derivation is compile-only.

## Re-lazy verification — skeleton behaviour per route (Playwright Chromium, Slow 4G, cold chunks, hover-free click)

Linger threshold: previous screen visible ≥150 ms after click = defect. `skeletonAt` = target skeleton first painted; `targetAt` = target screen rendered; `prevLastAt` = last sample showing the previous screen.

### Before — 1280px (base `6d60fb53`)

| Route | Verdict | targetAt | prevLastAt |
|---|---|---|---|
| `/send` (lazy control) | **PREVIOUS-SCREEN-LINGERS (defect)** | never in ~7 s | 3,563 ms |
| `/security` (eager) | INSTANT | 96 ms | 58 ms |
| `/create-wallet` (eager) | INSTANT | 84 ms | 11 ms |
| `/assets/ethereum` | START-SCREEN-NEVER-RENDERED (probe markers wrong — see below) | — | — |

### Before — 390px (base build, re-run 2026-11-29)

| Route | Verdict | targetAt | prevLastAt |
|---|---|---|---|
| `/send` | **PREVIOUS-SCREEN-LINGERS (defect)** | 3,538 ms | 3,506 ms |
| `/assets/btc` | INSTANT (eager) | 78 ms | 10 ms |
| `/create-wallet` | INSTANT (eager) | 54 ms | 7 ms |

### After — 1280px

| Route | Verdict | skeletonAt | targetAt | prevLastAt |
|---|---|---|---|---|
| `/send` (lazy control) | **SKELETON-FIRST** | 101 ms (generic) | 101 ms* | 12 ms |
| `/assets/btc` | **SKELETON-FIRST** | 49 ms (asset-detail) | 1,056 ms | 17 ms |
| `/security` | **SKELETON-FIRST** | 108 ms (security) | 906 ms | 10 ms |
| `/create-wallet` | **SKELETON-FIRST** | 83 ms (create-wallet) | 1,094 ms | 21 ms |

### After — 390px

| Route | Verdict | skeletonAt | targetAt | prevLastAt |
|---|---|---|---|---|
| `/send` | **SKELETON-FIRST** | 14 ms (generic) | 14 ms* | — (never) |
| `/assets/btc` | **SKELETON-FIRST** | 62 ms (asset-detail) | 1,267 ms | 11 ms |
| `/create-wallet` | **SKELETON-FIRST** | 20 ms (create-wallet) | 976 ms | — (never) |
| `/security` | **SKELETON-FIRST** (one-off, JS-click — see note) | 163 ms (security) | 572 ms | 86 ms |

\* The `/send` target marker is the main text `'Send'`, which the generic skeleton also shows ("Loading Send…" second line), so its `targetAt` marks skeleton arrival, not the Send screen. The verdict stands (skeleton shown, previous screen gone within 12 ms), but the Send screen's own arrival was not separately timed.

**Notes.** The security case is skipped by the probe script at 390px because the sidebar link is hidden on mobile (the only `/security` anchor at 390px is the hidden sidebar one, `visible: false`); the 390px security result above comes from a one-off probe that JS-clicks that anchor — same router navigation and Suspense boundary at 390px layout width. The before-run's asset-detail case was unmeasurable at first (the probe's first classifier matched persistent header/sidebar text, and with no vault the `/assets` list shows no asset rows — its only detail link is the "See live prices" BTC link); the markers were fixed (main-scoped selectors, BTC link start, back-link target) and the before run repeated on the base build.

**The trade-off, stated plainly:** before, the three routes were instant because they were eager (no chunk load). After, the first click shows the correct skeleton in ~50–160 ms, but the screen itself takes ~0.9–1.3 s on Slow 4G while its chunk loads. The hover/focus preload (`preloadRoute`, now wired on sidebar, bottom nav, account links and asset rows) makes the chunk load before the click for real users who hover first; the skeleton covers the cold-click case. The defect (previous screen lingering for 3.5 s) is gone at both widths.

## Service worker verification (browser, `perf-3d-sw.json`)

- Registers and activates: `swRegistered: true`, `swReady: true`; cache `bawa-shell-bawa-sw-v1` present.
- Second load (same context): `controller: true`, **31/31 requests served from the SW** (index, entry, all 25 boot chunks, CSS, latin fonts). `indexFromSw: true`, `entryFromSw: true`.
- Offline, server killed (real network loss): document served from SW (200, `fromServiceWorker: true`); **Welcome boots fully offline** ("Welcome to Bawa…"); a previously-visited lazy route renders fully offline with **0 failed requests** (its chunk was runtime-cached on the online visit); a never-visited lazy route shows the app's error boundary ("Unable to show your wallet… Try again / Back to dashboard") — the shell boots, the uncached chunk cannot load, and the failure UI is honest rather than a blank page.
- Offline fallback page: with the cached shell evicted, a failed navigation serves `offline.html` ("You're offline… Try again") — `servedOfflinePage: true`.

## Two SW bugs found and fixed (diagnosis log)

1. **Request-object `cache.match` misses (Vary).** Symptom: offline, all 26 boot assets failed with `net::ERR_FAILED` while the document served from the SW and `cache.keys()` proved all 165 entries existed. Root cause: vite preview sends `Vary: Origin` (Pages sends `Vary: Accept-Encoding`); `Cache.match` compares the query's header against the header of the request that stored the entry. The worker's precache fetch sends no `Origin`; a document subresource fetch sends one → `match(event.request)` misses, `match(url-string)` hits. Fix: match by URL string with `ignoreVary: true` in `cacheFirst` and in the navigation handler. Verified: the same server-dead test then boots the shell offline.
2. **Entry-only precache leaves the shell unbootable offline.** The first page loads before the worker activates, so its chunk fetches bypass the worker and never populate the runtime cache. Fix: precache the entry's full static import graph (25 JS chunks) via a `generateBundle` walk.

## Tests

New (all pass):
- `src/app/route-skeleton.test.tsx` — 9 tests: `routeKeyForPathname` mapping (home, asset-detail incl. token paths, chain-change key stability, `/assets` list, basename stripping) + skeleton renders per route.
- `src/app/service-worker.test.ts` — 4 tests: registers `<base>sw.js` on load in prod (once, not before load); no-op when not prod; no-op without SW; failed registration calls `onError` once, never throws.
- `src/app/app-lazy-routes.test.tsx` — 5 tests: source guard (app.tsx has no static import of the three screens; they arrive via `lazy()`), preload map covers `/create-wallet` + `/security`, `isAssetDetailPath` cases, and each route mounts to its real screen (`/create-wallet` → "Step 1 of 4", `/security` → "Mnemonic backup", `/assets/eth` → "Ethereum"). Note: `/assets/ethereum` is an *unknown chain* ("This chain is not in the wallet") — the slug is `eth`, not `ethereum`; the test uses `/assets/eth`.

Updated (deliberate behaviour change, not a skip/delete): `src/app/app-routing.test.tsx` — the first-navigation test now asserts the **skeleton first** (asset-detail skeleton showing, Welcome gone, Bitcoin not yet there) and then polls for the detail content. The old assertion pinned eager behaviour, which this lane intentionally removes; the reason is recorded here and in the commit message.

Targeted run (4 affected files): **24 passed, 0 failed** (`route-skeleton` 9, `service-worker` 4, `app-lazy-routes` 5, `app-routing` 6).

## Gates (branch tip)

- `npx tsc --noEmit`: **0 errors**.
- `npm run lint`: **clean** (exit 0).
- `npm run build`: **exit 0** (palette audit passed, 54 approved colour literals; the build once failed the audit on two unapproved literals in `offline.html` — `#1c1917`/`#ffd75e` — fixed to approved `#2b2b2b`/`#ffd93b`).
- Bundle: total JS **4,590,869 ≤ 6,000,000**; largest chunk **2,906,625 ≤ 3,050,000**.
- Full `vitest run`: **not green on this VM, and not green on the base either — pre-existing sandbox condition, not a lane regression.** Contended full run on the branch: 174 failed / 3,443 passed / 5 skipped (133 files; 100 timeouts). Uncontended re-runs: the 5 app-shell files my change can affect pass **106/106**; the 15 wallet/state/engine files that failed were re-run on the branch (**99 failed / 328 passed / 4 skipped**) and on pristine base `6d60fb53` in a separate worktree (**110 failed / 317 passed / 4 skipped**) — identical failing file set (same 13 fail, same 2 pass: `starknet-derive`, `stonfi-signing`), timeout-dominated (75 vs 82 "Test timed out in 5000ms"). The root AGENTS.md already documents this: the suite "did NOT reproduce in this sandbox on Node 22 (104 failed … timeout-dominated, varies run to run)" while passing on loud-stone (3,591 passed). **No new failures from this lane.** The coordinator should take the gate numbers from loud-stone.
- E2E (`npx playwright test`): **not run** — E2E-02 (`unlock-lock.spec.ts`) is a known pre-existing failure on this tip (expects pre-2026-11-28 auto-unlock behaviour); the lane's browser verification above is Playwright Chromium probes, not the E2E suite.

## What remains / owed

- **Real Pages deployment check (Lane 2 open check e): not done, cannot be done here.** The SW/CSP/frame-buster check against a real Pages deployment needs the republish (live site still serves `75429bb9`); the coordinator republishes and verifies SW registration + serving from the deployed origin without CSP errors. `vite preview` serves the same `SECURITY_HEADERS` (CSP `script-src 'self' 'wasm-unsafe-eval'`), and the SW registers and serves under them here — but that is not a Pages deployment.
- **Pre-existing finding (not mine to fix in this lane): the frame-buster is blocked by the build-injected CSP meta.** The inline frame-buster script violates `script-src 'self' 'wasm-unsafe-eval'` (no hash allowlisted — the browser suggests `sha256-yWGf7FtV3cvnJ3A3i3kanWU54vbdU5q90WbZ+V47fw0=`); the console error appears on the built app with or without the SW, online and offline. Per DECISIONS §50 the frame-buster is the Pages deployment's only framing defence — as built, it does not run. Adding the hash to `script-src` is a security-policy change for the coordinator/owner, not this lane.
- First-visit unthrottled FCP is slightly worse on this VM (SW install fetch storm) — re-check on loud-stone; if it reproduces there, consider trimming the precache (e.g. only the latin font subsets + logos actually rendered on first paint) or deferring install work.
- No vault profile exists on this VM — all browser numbers are Welcome-shell only; vault-path repeat-visit numbers (dashboard with balances) are unmeasured here.
- `docs:affected` (README/guide) is left to the coordinator per the lane brief (DECISIONS.md/PERF.md/guide untouched by this lane).

## Files changed (commit on `perf-lane3d-shell`)

Modified: `apps/web/src/app/app.tsx`, `apps/web/src/app/app-routing.test.tsx`, `apps/web/src/main.tsx`, `apps/web/src/screens/asset-rows.tsx`, `apps/web/vite.config.ts`.
New: `apps/web/public/offline.html`, `apps/web/scripts/sw-template.mjs`, `apps/web/src/app/route-preload.ts`, `apps/web/src/app/route-skeleton.tsx`, `apps/web/src/app/route-skeleton.test.tsx`, `apps/web/src/app/service-worker.ts`, `apps/web/src/app/service-worker.test.ts`, `apps/web/src/app/app-lazy-routes.test.tsx`, plus this `REPORT.md`.
Untracked scratch (evidence, not committed): `perf-3d-measure.mjs`, `perf-3d-routes.mjs`, `perf-3d-sw.mjs`, `perf-3d-before.json`, `perf-3d-after.json`, `perf-3d-routes-before-1280.json`, `perf-3d-routes-before-390.json`, `perf-3d-routes-after-1280.json`, `perf-3d-routes-after-390.json`, `perf-3d-sw.json`, `perf-3d-measure-after.log`, `perf-3d-routes-*.log`, `perf-3d-sw.log`. Diagnostic one-offs live in `/tmp` (`diag-offline.mjs`, `diag-sw-online.mjs`, `diag-server-dead.mjs`, `diag-match.mjs`, `diag-offline-steady.mjs`, `diag-runtime-cache.mjs`, `diag-390-security.mjs`, `check-assets.mjs`) and were not kept.

## Sol calls

**0.** All work hands-on Muse; 0 external-model calls. No crypto moved. No push.
