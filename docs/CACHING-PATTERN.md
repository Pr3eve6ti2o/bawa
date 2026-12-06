# Bawa — IndexedDB / service-worker caching pattern

## What this document is, and what you will be able to do after reading it

This document records the caching pattern for the Bawa web wallet:
the app-level caches (balances, prices, history), the service worker
that caches the shell and hashed assets, and the decision rule for
when (if ever) to move a payload to IndexedDB. After reading it you
will be able to explain the stale-while-revalidate pattern and the
eight rules every cache follows, read the cache table, explain what
the service worker caches and what it deliberately never caches, and
apply the IndexedDB decision rule to a new payload.

**Status:** pattern document (repo-survey follow-through, Lane 3,
2026-11-29). **Hands-on, 0 Sol calls.** No code was changed for this
document; it records what the performance programme built and the
rule for what comes next.

**Sources read first-hand:** the performance programme's research
report (`bawa-perf-research/REPORT.md`, Ranks 3/4/6), its measurement
report (`bawa-perf-measure/REPORT.md`), Lane 3C's report (history
cache, branch `perf-lane3c-history` tip `6b5d0f17`), and Lane 3D's
service worker (`apps/web/scripts/sw-template.mjs`, the `bawa-sw`
Vite plugin in `vite.config.ts`, `src/main.tsx` registration,
branch `perf-lane3d-shell` tip `b21b9b9c`).

**Merge status — read before citing this document as "the app does
X":** at `panel-rebuild/token-gaps 6d60fb53` (this lane's base) the
balances cache and the two price caches below are in the app. The
history cache (Lane 3C) and the service worker (Lane 3D) live on
their own branches and are NOT in `token-gaps` yet — this document
describes the pattern they implement so the merge lands on one
shape, not two. The token-balances cache and any IndexedDB use are
still unbuilt (see §5).

> **Update 2026-12-01 (Phase 4 Lane 4E):** all four items have since landed in the app — the history cache (`HISTORY_CACHE_KEY = 'bawa:history-cache:v1'`, `HISTORY_CACHE_MAX_AGE_MS` 10 min, `wallet-context.tsx:152-153`), the service worker (`apps/web/scripts/sw-template.mjs`, the `bawa-sw` plugin in `vite.config.ts:127`, `src/app/service-worker.ts`, registration in `main.tsx:41-42`), the token-balances cache (`TOKEN_BALANCE_CACHE_KEY = 'bawa:token-balances-cache:v1'`, `wallet-context.tsx:170`, with its own test file) and the hero-total cache (`apps/web/src/screens/hero-total-cache.ts`, `HERO_TOTAL_CACHE_KEY = 'bawa:hero-total-cache:v1'`). The pattern content above remains accurate; only the merge status was stale. (Line refs corrected at the fix-audit-3 merge: the history key is at `:152` and the token-balances key at `:170` in `apps/web/src/state/wallet-context.tsx` — the `:151` / `:169` citations had drifted by the merge.)

---

## 1. The pattern in one paragraph

**Stale-while-revalidate, app-level, localStorage-first.** Every
cache is a versioned JSON value under one `bawa:<thing>:v<n>` key,
shaped as per-chain (or per-token) rows carrying `fetchedAtMs`. The
app reads it synchronously at boot and renders the last-good values
immediately, marked stale; live data refreshes behind and replaces
each row as it lands. Nothing is ever cached without a TTL, nothing
cached is ever presented as live, and an explicit user ask (Retry,
pull-to-refresh, opening a detail) always re-fetches. The service
worker owns only the shell and hashed assets — never data. IndexedDB
is the overflow for payloads that outgrow localStorage comfort, and
no payload has yet (see §4).

Unpack that paragraph, because it is the whole pattern in one place.
*Stale-while-revalidate* means: serve the cached value immediately
(the "stale" part), then fetch the live value in the background and
replace the cache when it arrives (the "revalidate" part). The user
sees something at once instead of a skeleton, and the something they
see is labelled as cached, not live. *App-level* means the caching
lives in the application code (localStorage), not in the service
worker or the HTTP layer — which is what lets the app control the TTL,
the stale markers, and the per-row invalidation. *localStorage-first*
means the cache is read synchronously at boot: one `getItem` and the
first paint has data, with no async round-trip. The `fetchedAtMs`
timestamp on every row is what makes the TTL enforceable — without
it, the app could not tell a fresh row from a stale one.

## 2. The app-level caches (localStorage)

| Cache | Key | TTL | Shape | Written | Read |
|---|---|---|---|---|---|
| Balances (native) | `bawa:balances-cache:v1` | 10 min (`BALANCE_CACHE_MAX_AGE_MS`) | Per chain: address + status + balance + `fetchedAtMs` | Per chain as it lands in `refreshBalances` (read-modify-write) | At boot in `initialWalletState`; rendered at once, `stale: true` |
| Prices (native) | `bawa:prices-cache:v1` | 10 min (`MAX_QUOTE_AGE_MS`) | Per chain: last-good `PriceQuote` | When any quote is fresh (`saveCachedPrices`) | At boot; stale marker survives a 429 |
| Prices (token) | `bawa:token-prices-cache:v2` | 10 min | Per token key: last-good quote | Same, via `saveCachedTokenPrices` | At boot; same stale language |
| History | `bawa:history-cache:v1` (Lane 3C — merged) | 10 min (`HISTORY_CACHE_MAX_AGE_MS`) | Per chain: address + `loaded`/`empty` + txs (max = current window; starts 25, +25 per "Load more" tap on the Activity screen, up to 100 — audit W-15, 2026-11-30) + `fetchedAtMs` | Per chain as it lands in `refreshHistory` | At boot; stale rows render as "Showing saved activity" |

Two details in the table deserve a note. The token-prices cache is
`v2`, not `v1`: the version bumped when its shape changed, and the
old `v1` value is ignored rather than migrated — which is the point
of the versioned key (see rule 1 below). The history cache's window
(starts at 25 transactions, +25 per "Load more" tap, up to 100) is
the audit W-15 bound from 2026-11-30: the cache never holds more
than the window the user has actually loaded, so its size stays
bounded by user behaviour rather than by the chain's full history.

**The rules every cache follows (copy these, do not re-invent them):**

1. **Versioned key.** `{ version: 1, ... }` inside the value; a wrong
   version, corrupt JSON, or a failed parse reads as empty — never
   as a crash. A bad row is dropped individually; it never voids
   the whole cache (3C validates every tx field-by-field). The
   version lives *inside* the value as well as in the key, so a
   value written by an older build is detected even if the key
   happens to match. And a single corrupt row must not void the
   whole cache: the user who has 17 good chains and one corrupt row
   should still see 17 balances.
2. **Address match.** A cached row belongs to one address. A row for
   another address is ignored, so one account's balances never
   render for another. This is the rule that stops a cache from
   becoming a cross-account leak: after switching accounts, the old
   account's rows are still in localStorage, and they must be
   ignored, not rendered.
3. **Same TTL everywhere: 10 minutes.** Balances, prices and history
   all go stale at the same rate, so the screen never shows a fresh
   balance beside a stale price without saying so. A single TTL is
   a consistency choice, not a performance one: if balances went
   stale at 10 minutes and prices at 60, the screen would routinely
   show a fresh balance next to an hour-old price, and the user
   could not tell which number to trust.
4. **Stale is labelled, never silent.** Cached rows render with the
   same stale-marker language everywhere ("Showing saved activity",
   the price stale marker, the balance `stale: true` flag). A cached
   value is never passed off as live. The marker language is the
   same everywhere on purpose: a user who learns what "Showing saved
   activity" means on the Activity screen should be able to read the
   same meaning on the price display.
5. **Skip-if-fresh, force-on-ask.** A non-forced refresh skips a
   chain whose cache entry is still fresh for the current address
   (no fetch, never marked refreshing). An explicit user ask forces
   (`refreshHistory({ force: true })`, Retry handlers). This is what
   kills the repeat-boot request storm: repeat boots fire zero
   history calls for covered chains. The "request storm" is the
   failure this rule exists to prevent: without skip-if-fresh, every
   boot re-fetched every chain, and a user who opened the app five
   times in ten minutes fired five full rounds of requests — which
   is what got the providers rate-limiting the app.
6. **Write per row as it lands, not one merge at the end.** The
   balance cache's single-merge-after-`Promise.allSettled` shape
   was the load-time bottleneck (the dashboard waited for the
   slowest chain); caches are written per chain so a fast chain's
   row is durable the moment it arrives. The old shape waited for
   every chain before writing anything, so one slow provider held
   the whole cache hostage — and if the user closed the tab before
   the slowest chain landed, nothing was cached at all.
7. **Best-effort writes.** A failed `setItem` (quota, private mode)
   is swallowed — the in-memory values still work, and the next
   boot has no cache. A cache write failure is not an app failure:
   the app works fine without a cache, it just fetches everything
   live on the next boot. Throwing on a quota error would break the
   app for the sake of an optimisation.
8. **No secrets, ever.** Balances, prices and history rows are
   public data about the user's own holdings. No key, phrase,
   token or credential goes in any cache (the vault rule, not a
   caching rule — stated here so a future cache author does not
   have to re-derive it). The vault rule is that secrets live only
   in the encrypted envelope and in transient memory; a cache is
   neither, so nothing secret goes in one. Stating it here saves
   the next cache author from having to discover it by reading the
   vault document.

**Measured sizes (Lane 3C, vault profile — the evidence for §4):**

| Payload | Serialised bytes |
|---|---|
| History cache, dashboard load | 368–491 |
| History cache, after Activity opens | 1,549–1,668 |
| Balances cache, same profile | 7,928 |
| Prices cache, same profile | 11,959–16,440 |
| Worst-case bound, full wallet (25 txs × 18 chains, ~200–300 B/tx) | ~90–135 KB |

These sizes are the evidence for the IndexedDB decision in §4: the
largest cache in the app is ~16 KB, the worst-case bound for a full
wallet is ~135 KB, and localStorage comfort is megabytes. The caches
fit by two orders of magnitude, which is why no IndexedDB exists.

### What the user sees while balances load

The caches above are what the user actually sees on the dashboard
while the live refresh runs. The **hero total** (the combined
portfolio value) is rendered through an animated number ticker
(`screens/use-hero-ticker.ts`) and cached
(`screens/hero-total-cache.ts`) so repeat visits do not flash a zero:
a repeat visit shows the last total at once, and the live refresh
replaces it. Balances and prices refresh live
(`screens/use-live-balances.ts`, `screens/use-live-prices.ts`), with
burst and late-arrival handling in the shared state
(`state/wallet-context.tsx`) so the dashboard never flashes a wrong
total — a fast chain's row renders the moment it lands, a slow chain
does not hold the whole screen hostage (rule 6 above: write per row
as it lands). A failed refresh shows "Not refreshed", keeps the
previous balance visibly marked stale, and never substitutes zero
(rule 4: stale is labelled, never silent). A row whose balance cannot
be checked stays visible with its honest error instead of vanishing.
The hero total sums only fresh-quoted balances; a failed or expired
feed contributes nothing and marks the total partial, never zero
(see spec §7 and WEB-GUIDE §L.4). The failure mode is the transient
mid-load mismatch (E-F4 residual): the hero total and the watch-only
total can disagree while loading settles — do not treat a mid-load
mismatch as a wrong total.

## 3. The service worker (Lane 3D — merged, `perf-lane3d-shell`)

Hand-rolled, no Workbox (`apps/web/scripts/sw-template.mjs`; the
`bawa-sw` Vite plugin injects the precache manifest at build time
and fails the build if the replacement does not happen; the file is
emitted as `dist/sw.js`, a separate static file, never bundled into
`dist/assets/*.js`). Registration is deferred to the `load` event
and production-only; a failed registration never breaks the app
(`src/main.tsx`, `src/app/service-worker.ts`). *Hand-rolled, no
Workbox* is a deliberate choice: Workbox is a library for building
service workers, and using it would add a dependency and a layer of
abstraction to a worker whose behaviour needs to be exactly
understood — particularly the rule that it never caches data. The
build fails if the manifest injection does not happen, so a worker
that shipped without its precache list would be a build failure,
not a silent runtime bug.

**Strategies, per resource — the whole pattern is this table:**

| Resource | Strategy | Why |
|---|---|---|
| Navigations (`index.html`) | Stale-while-revalidate | Serve the cached shell at once; refresh it in the background for the next navigation. A failed navigation with no cached shell serves the precached `offline.html`. |
| Hashed `dist/assets/*` (entry JS, CSS, fonts, logos, lazy route chunks once fetched) | Cache-first | Vite content-hashes the filenames, so a hash change is a new URL and the cache can never serve a stale bundle. |
| `wallet-core.wasm` (10.4 MB) | Runtime-cache after first on-demand use only | NEVER precached — the app never fetches it on boot, so the first derivation still pays the download and the second is compile-only. |
| Everything else (RPC / API / provider fetches, `sw.js` itself) | Pass through untouched | **Balances are money; the SW never caches data.** The app-level localStorage caches own TTL and stale UI (see §2). Caching an RPC response in the SW would serve a stale balance with no stale marker and no TTL. |
| Cross-origin requests | Never intercepted | Every RPC/API/provider origin is cross-origin; the worker returns before touching them. |

The WASM row is the one that most often gets misread, so it is worth
spelling out. The wallet-core WASM binary is 10.4 MB. If the service
worker precached it, every first visit would download 10.4 MB before
the app could do anything — including visits from users who never
derive a key and never need it. Instead the app fetches it on demand,
the first time a derivation is needed, and the worker caches it at
that point (runtime-cache), so the second derivation is compile-only
(the binary is already local, and only the WebAssembly compilation
runs again). The lazy policy exists to avoid paying the download on
boot, and the service worker must not undo it by precaching.

The "pass through untouched" row is the safety rule of the whole
worker: **balances are money, and the service worker never caches
data**. An RPC response cached in the worker would be served on the
next request with no TTL, no stale marker, and no app-level control
— a stale balance presented as if it were live, with nothing in the
UI to say otherwise. The app-level localStorage caches exist precisely
so that cached data carries a TTL and a stale marker; the worker must
not create a second, uncontrolled cache underneath them.

**Mechanics that must survive any rewrite:**

- **Versioned caches** (`bawa-shell-<version>`, `bawa-wasm-<version>`);
  `activate` deletes any older `bawa-*` cache, then `clients.claim()`.
  The versioned names mean a new build gets new cache names, and the
  activation step deletes the old ones — so a user never runs a new
  shell against an old WASM, or vice versa.
- **Match by URL string with `ignoreSearch` + `ignoreVary`, not by
  the fetch event's `Request` object.** Observed 2026-11-29 in
  Chromium: vite preview answers every asset with `Vary: Origin`,
  and `Cache.match(event.request)` then compares the query's Origin
  header against the header of the request that stored the entry —
  the precache fetch sends no Origin, a document subresource fetch
  does, so the match MISSES and the cached shell cannot boot
  offline. The responses are same-origin and never vary by Origin
  in practice, so the URL alone is the key. This is a browser
  behaviour, not a code bug, and it is the kind of thing that breaks
  silently: the worker would appear to work (it serves the shell
  from the network) while the offline path — the whole point of the
  worker — quietly fails. Matching by URL string with `ignoreSearch`
  and `ignoreVary` is the fix, and it must survive any rewrite of
  the worker.
- **The base path is derived from the manifest's `index.html` URL,**
  so the same worker works under `/bawa/` and under `/` (e2e build).
  The app is served under `/bawa/` on GitHub Pages and under `/` in
  the e2e build; a worker that hardcoded either path would break
  under the other.
- **CSP:** `script-src 'self'` allows this same-origin worker
  script; the frame-buster in `index.html` is unaffected. (The
  frame-buster's live behaviour is a separate, already-recorded
  question — DECISIONS §50 — not a caching one.)
- **Do not precache the WASM or the adapters chunk.** Lane J's
  lesson, re-learned the expensive way: fetching them on boot is
  the cost the lazy policy exists to avoid. The SW must not undo
  it.

**What the user sees offline.** The service worker precaches the
shell and the offline page (`apps/web/public/offline.html` +
`offline.js`). When the network is gone, a failed navigation with no
cached shell serves the precached `offline.html` instead of a browser
error page: the user sees an offline page with a **retry button that
works without a connection** — tapping it re-checks the network and
reloads the app when it is back, rather than failing again. The app
works without the worker; repeat visits just lose the cache win. The
offline page is a shell-only fallback: it never shows balances,
prices or history, because the worker never caches data (the
"pass through untouched" row above) — cached data would carry no TTL
and no stale marker, so a stale balance would present as live. The
failure mode is a first visit with no network and no cached shell:
there is nothing precached to serve, and the browser error page is
what the user gets. That is honest — the app cannot invent a shell
it never downloaded.

## 4. IndexedDB — the decision rule (no IndexedDB exists yet)

There is no IndexedDB use in Bawa at `6d60fb53`, and the survey
found no licensed IndexedDB/service-worker caching pattern for
wallets to adopt (three candidates, all unlicensed — survey §9).
That is a deliberate non-use, not a gap to fill by default. The
survey looked for a pattern to adopt and found three candidates,
all unlicensed — which means adopting any of them would mean using
code with no licence, which the project does not do. So the absence
of IndexedDB is a decision with a reason, not an oversight.

- **localStorage wins while the payload fits** because its read is
  synchronous: the cached first paint costs one `getItem`, not an
  async round-trip. An IndexedDB read is async and would add
  latency to first paint unless kicked off in parallel and never
  awaited before it. The first paint is the moment the user sees
  something; an async cache read that delays it defeats the purpose
  of having a cache.
- **The measured payloads fit by two orders of magnitude** (§2
  table: the largest cache in the app is ~16 KB; the worst-case
  history bound is ~135 KB; localStorage comfort is megabytes).
  Two orders of magnitude is not a close call — it is a decisive
  margin, and it means the question is settled until the payloads
  grow by a hundredfold.
- **Move a payload to IndexedDB only when it outgrows localStorage
  comfort** — the rule, for the lane that first needs it:
  serialised payload approaching ~1 MB, or a row count that makes
  the read-modify-write cycle visibly slow. When that happens, move
  that payload only (history/token payloads are the candidates),
  keep the key/version/TTL/stale-marker discipline of §2 exactly,
  start the read in parallel with first paint, and never block
  first paint on it. The service worker does not change: it still
  caches shell/assets only. The rule names the trigger (~1 MB, or a
  visibly slow read-modify-write), the scope (that payload only,
  not the whole caching layer), and the constraints (keep the §2
  discipline exactly, never block first paint) — so the lane that
  first needs IndexedDB does not have to re-derive any of them.

## 5. What remains

- **History cache + service worker: MERGED.** Both have landed in the app (see the update note above) — the history cache and the service worker are live, not branch-only. The merge-time note below is the pre-merge record: both existed on their branches (3C `6b5d0f17`, 3D `b21b9b9c`) and were not in `token-gaps` at `6d60fb53`; at merge time the coordinator reconciled the one shared touchpoint 3C noted (its boot effect chains history after `refreshBalances` via `.finally()` — if Lane 3A changed the same effect, the two orderings need reconciling) and verified the SW on the real Pages deployment, not just `vite preview` (CSP + frame-buster behaviour there is still an open check from the research report).
- **Token balances now have a cache.** `TOKEN_BALANCE_CACHE_KEY = 'bawa:token-balances-cache:v1'` (`wallet-context.tsx:170`, with its own test file) — the §2 pattern applied to token rows: same versioned key, same 10-minute TTL, same stale marker, same skip-if-fresh. The 'no cache' state below is the pre-merge record: `tokenBalances` in `wallet-context.tsx` used to re-fetch every boot (one RPC call per token per chain), the only refresher with no last-good store. (Token-balance batching via Multicall3 is a separate, RPC-side optimisation; it does not replace the cache.) Batching reduces the number of RPC calls per refresh; the cache reduces the number of refreshes. They solve different problems, and one does not replace the other.
- **Hero total from cache (research Rank 6) is now built.** `hero-total-cache.ts` (`HERO_TOTAL_CACHE_KEY = 'bawa:hero-total-cache:v1'`) persists the computed fiat total beside the balance cache, so repeat opens render the exact cached figure, marked stale. The pre-merge record: the hero rendered a skeleton on repeat opens until live balances landed. Small work, large perceived-speed win — same pattern, one more key. The hero total is the big number at the top of the dashboard; on a repeat open it used to show a skeleton until the live balances arrived, which made the app feel slow even when the data was already cached. Caching the computed total closes that gap with one more key following the same pattern.
- **No IndexedDB work is justified yet** (§4). Revisit only on a
  measured payload, not on principle. The rule is the decision: no
  IndexedDB until a payload is measured at ~1 MB, and the measurement
  is the trigger, not an opinion about which storage is better.

> **Update 2026-12-01 (Phase 4 Lane 4E):** the three items above have landed — history cache + service worker merged, token-balances cache built, hero-total cache built (see the update note in the merge-status header).

## Where to go next

- For the performance programme's measurements behind the pattern,
  read `bawa-perf-measure/REPORT.md` (lane record, outside the repo
  docs tree).
- For the vault rule the caches follow (no secrets in any cache),
  read `docs/vault-design.md`.
- For the wallet state the caches live in, read
  `apps/web/src/state/wallet-context.tsx`.
