# Bawa expansion programme — record

> **Scope:** this page is the record of the expansion programme of 2026-11-24: expanding Bawa to at least 80 chains, fixing Solana sending, importing the FuckCaptcha guides, merging the captcha guidance, and running a smoothness/performance pass. It is a dated record, retained as written, with currency notes for what has changed since. Read the currency note at the bottom before acting on any open item — most of them are resolved.
>
> **Date:** 2026-11-24. **Owner order** 2026-11-24 ~17:14 IST: expand Bawa to at least 80 chains (ticker, icon, RPC, explorer, live price feed), fix Solana sending from official repos, add the FuckCaptcha import (Lane F) and the captcha merge (Lane E), and run a smoothness/performance pass. **Owner go-ahead** 2026-11-24 ~19:38 IST ("Yes, both") resumed the FuckCaptcha import and the smoothness pass. All lane work was done by Sol 6.1 (gpt-6.1-sol) with max reasoning on gray-pinee via the API 2 runner (cap 32,000), except the two merge lanes (merge-main and merge), which were hands-on Muse, 0 Sol calls.
>
> **What you will be able to do after reading this page:** name every lane, its branch, its commit, and where it landed; quote the merged-tree counts; and tell which of the eight open items are resolved and which are still open.

## Contents

- [Lanes](#lanes)
- [Counts — merged tree (final, `6c93e66`)](#counts--merged-tree-final-6c93e66)
- [Final remote tips (verified by fresh ls-remote 2026-11-24)](#final-remote-tips-verified-by-fresh-ls-remote-2026-11-24)
- [Currency note (2026-11-28, Lane A docs audit, token-gaps `ceade79`)](#currency-note-2026-11-28-lane-a-docs-audit-token-gaps-ceade79)
- [Open items (for the owner)](#open-items-for-the-owner)
- [Reports](#reports)

## Lanes

| Lane | Branch | Commit(s) | What it did | Where it landed |
|---|---|---|---|---|
| B — diagrams redraw | `panel-rebuild/expansion-lane-b` | `460b8f9` | Redrew `architecture.svg` + `explainer.svg` (purpose-first, honest limits, planned outputs) and placed them under H1 in the README; 22-chain banner at the time | Merged into `panel-rebuild/expansion` as `738c666`; fast-forwarded to `panel-rebuild/token-gaps` `6c93e66` |
| E — captcha merge | — | `0095d82` | Captcha guidance merged into the guide | Cherry-picked to `main` as `b579f3b` + README fix `6a5dae4` by the merge-main lane; `main` `7f9d364` |
| F — FuckCaptcha import | — | `e751b87` | FuckCaptcha (referred to as @fcukcaptcha) by @vsmutok, CC0-1.0, 39 field guides | Imported to `main` as `e751b87` by the merge-main lane; `main` `7f9d364` |
| SOL — Solana send fix | `panel-rebuild/expansion-lane-sol` | `192e53b` | @solana/web3.js 1.99.0 + @solana/spl-token 0.4.15, hand-built SPL instructions, offline signing only; native SOL + SPL USDC sign and verify in the browser | Merged into `panel-rebuild/expansion` as `ed69da4`; fast-forwarded to `panel-rebuild/token-gaps` `6c93e66` |
| 80-DATA — chain data | `panel-rebuild/expansion-lane-80data` | `70b3f7a` | Verified data for 62 new chains (22 → 84): tickers, icons, RPCs (124 endpoints verified live), explorers, price feeds | Cherry-picked into the 80-APP branch (`70b3f7a`); NOT merged separately |
| 80-APP — 84 chains wired | `panel-rebuild/expansion-lane-80app` | `bdc3332` | 84 chains wired into the app: adapters, prices, icons, explorers, dashboard curation (still 43 rows), docs + diagrams to 84 | Merged into `panel-rebuild/expansion` as `a0a94e6` (+ merge fixes `b7bb21c`, `9068cec`); fast-forwarded to `panel-rebuild/token-gaps` `6c93e66` |
| PERF — smoothness pass | `panel-rebuild/expansion-lane-perf` | `47eeedc` | Boot adapter-chunk guard, latin-only font subsets, provider-update batching | Merged into `panel-rebuild/expansion` as `744c7f3`; fast-forwarded to `panel-rebuild/token-gaps` `6c93e66` |
| merge-main | `panel-rebuild/expansion-merge-main` | — | Lanes E and F onto `main` | `main` `7f9d364` |
| merge (this lane) | `panel-rebuild/expansion` | `738c666`, `ed69da4`, `a0a94e6`, `744c7f3`, `6c93e66` | Merged B, SOL, 80-APP, PERF into expansion; fixed the watch-only picker (84 chains), the second SOL reason string, and the SOL address-length flake; updated the marketing programme record (E/F landed) | `panel-rebuild/expansion` `6c93e66` and `panel-rebuild/token-gaps` `6c93e66` |

Note the two different destinations: lanes E and F went to `main` (the captcha guidance and the FuckCaptcha import are guide content, not app code), while the app lanes went to `panel-rebuild/token-gaps`. Lane 80-DATA was never merged separately — its commit was cherry-picked into the 80-APP branch, so its data arrived as part of the 80-APP merge.

## Counts — merged tree (final, `6c93e66`)

- Chains: **84** (22 enabled by default; 60 EVM chains, 59 of them 0x). Dashboard stays at **44 rows** (22 natives + 22 tokens), per the owner's 2026-11-23 decision.

  **Correction (2026-12-02, fix-audit-2 Lane B):** the chains figure above is the 2026-11-24 merge record — chains are now **87** (22 enabled by default; 22 curated + 65 expansion) and the dashboard is **44 rows** (22 natives + 22 default tokens, DECISIONS §65 S15).
- vitest: **2,154 passed / 5 skipped, 96 files** (base 8806e4a: 1,952 / 94; after SOL: 1,967 / 94).
- tsc 0, build 0 (`dist/assets/index-a5CVylQ2.js`), eslint 0.
- npm audit: **FAIL — 9 vulnerabilities (6 moderate, 3 high)** from the new Solana dependency tree (bigint-buffer, stream-json, uuid). `npm audit fix --force` would install breaking majors (spl-token 0.1.8, web3.js 3.2.1) and was NOT attempted. Owner decision needed.
- Bundle: total JS **4,474,784** vs the 4,177,711 budget — **over by 297,073 (~7.1%)**; largest chunk 2,905,273 vs the 3,050,000 budget — PASS. `CONSTRAINTS.md` was not re-baselined and the gate was not weakened.
- Cold load (Slow 4G, same harness as PERF): **842,924 bytes**, FCP 3,976 ms, settle 5,103 ms (390 px); 842,924 bytes, FCP 4,008 ms, settle 5,124 ms (1440 px). Baseline (8806e4a): 1,398,217 bytes / 8.3 s settle. Byte bar (1,369,955) **beaten** on the merged 84-chain tree.
- Wallet-ready polling: dashboard 75 s, 3 requests / 4,247 bytes, 101 mutation records in 4 batches; boot reload 30 s, 110 records in 5 batches. Batching holds on the 84-chain tree.
- SOL + SPL: native SOL and SPL USDC review and sign verified in CDP (mocked balances only — the flow honestly refuses unfundable sends with a real zero balance). Both transactions signed offline only, `verifySignatures() === true`, no broadcast attempted.
- Diagrams: both SVGs redrawn at 84 chains, rendered and viewed by eye, clean. README counts say 84.

The bundle and audit lines are the two failures in this count, and both were left as failures rather than papered over: the bundle was over budget and `CONSTRAINTS.md` was not re-baselined to hide it, and the 9 audit vulnerabilities were left for an owner decision because the automatic fix would have installed breaking major versions.

## Final remote tips (verified by fresh ls-remote 2026-11-24)

- `main` — `7f9d364af520ba51e071fa16611fb4d6e2cefdeb` (Lanes E + F; untouched by this lane)
- `panel-rebuild/token-gaps` — `6c93e662dba3898fa8db5f0ea2a17a509f542c05`
- `panel-rebuild/expansion` — `6c93e662dba3898fa8db5f0ea2a17a509f542c05`

Live demo: `https://pr3eve6ti2o.github.io/bawa/` — still serves the previous token-gaps build until republished from the new tip (republish was not part of this programme lane; follow-up).

## Currency note (2026-11-28, Lane A docs audit, token-gaps `ceade79`)

This record is from 2026-11-24, retained as written above. Since then, open items 1–3 and 8 are resolved: (1) the bundle budget was re-baselined to 6,000,000 by owner order 2026-11-26 — the merged tree is now 4,509,662 total JS at `1253bf6`, inside the budget; (2) `npm audit` for the web app is 0 vulnerabilities at token-gaps `734cfef`, re-verified first-hand on loud-stone 2026-11-28; (3) the site has been republished — the live site serves the `ceade79` build (`index-Brm7r34g.js`, gh-pages `c0cf697`); (8) the PNG share path now draws the full QR card (QR-card programme, 7 templates A–G, 1080 px export). Item 5 is resolved: `docs/sample-requests.md` §1 now describes offline signing for 65 chains (61 EVM + BTC/TRX/TON/SOL), with verified `send.ts` line refs. Items 6 (E2E suite not run on the merged tree) and 7 (live camera scan unverified — needs the owner's phone) are still open.

**Update (2026-12-01, docs-refresh Lane D):** the live site now serves main `41091d58` (`index-BS8f8g4v.js`); bundle 4,752,338 / 6,000,000; `npm audit` 0/0 at main; the dashboard is now 44 rows (22 natives + 22 default tokens, DECISIONS §65 S15).

**Update (2026-12-04, docs-refresh-2):** the live site now serves main `a3a9a246` (`index-C9wBy08H.js`, gh-pages `e6c59778`, republished 2026-12-04); bundle 4,997,569 / 6,000,000 (entry `index-C9wBy08H.js`, 410,877 B); vitest 178 files, 4,613 passed + 5 skipped; Gradle 381/381 ×2; the dashboard is still 44 rows (22 natives + 22 default tokens, DECISIONS §65 S15). Items 6 (E2E suite) and 7 (live camera scan — the owner's phone) are still open. (Update 2026-12-04, docs-refresh-2 rebase onto cafe6cf0: main is now `cafe6cf0`; the live site serves `index-CUfsEb2B.js`, gh-pages `d83dc134`; vitest 180 files, 4,678 passed + 5 skipped; bundle 5,024,248 / 6,000,000 live.) (Update 2026-12-05, docs-refresh-3: main is now `1f8bcb64`; the live site serves `index-CePS6jUg.js`, gh-pages `b3956e10`; vitest 184 files, 4,722 passed + 5 skipped; bundle 5,022,560 / 6,000,000 live; the dashboard is still 44 rows (22 natives + 22 default tokens, DECISIONS §65 S15).)

**Update (2026-12-04, fix-remainders R1-pins lane):** the live site now serves main `d436dfe3` (`index-CIFdVPkO.js`, gh-pages `5e2b8499`, republished 2026-12-04); bundle 4,928,590 / 6,000,000 (entry `index-CIFdVPkO.js`, 410,523 B); vitest 172 files, 4,463 passed + 5 skipped; Gradle 381/381 ×2; the dashboard is still 44 rows (22 natives + 22 default tokens, DECISIONS §65 S15). Items 6 (E2E suite) and 7 (live camera scan — the owner's phone) are still open.

**Update (2026-12-03, final re-pin pass):** the live site still serves main `4f9b33d9` (`index-BNPSPtru.js`, gh-pages `ba312f8f`) until the fix-audit-3 merge is republished; bundle 4,908,031 / 6,000,000 (entry `index-DIBfX5lv.js`); vitest 171 files, 4,393 passed + 5 skipped; Gradle 381/381 ×2; the dashboard is still 44 rows (22 natives + 22 default tokens, DECISIONS §65 S15). Items 6 (E2E suite) and 7 (live camera scan — the owner's phone) are still open.

**Update (2026-12-02, fix-audit-2 Lane A):** the live site now serves main `0a1963f2` (`index-4DSoDyeg.js`, gh-pages `4fd2a9ed`); bundle 4,863,330 / 6,000,000; `npm audit` web 4 high (one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 4 paths), root 0 — the 0/0 recorded 2026-12-01 does not reproduce against the live advisory DB today (the `41091d58` lockfile audits 4 high too); the dashboard is still 44 rows (22 natives + 22 default tokens, DECISIONS §65 S15). Item 5's 'offline signing for 65 chains (61 EVM + BTC/TRX/TON/SOL)' is corrected: 64 chains (60 EVM-transaction chains + BTC/TRX/TON/SOL) — Filecoin (`evmChainId` 314) has no native send in the app. Items 6 (E2E suite) and 7 (live camera scan — the owner's phone) are still open.

## Open items (for the owner)

1. Bundle budget: the merged tree is 297,073 bytes over the 4,177,711 budget. Re-baseline or accept — not decided here.
   ✓ RESOLVED 2026-11-26 (see the currency note above): budget re-baselined to 6,000,000 by owner order; merged tree inside it. (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)
2. npm audit: 9 vulnerabilities from the Solana dependency tree. Accept, or authorise a dependency upgrade + re-verification of SOL/SPL signing.
   ✓ RESOLVED 2026-11-28 (see the currency note above): `npm audit` 0 vulnerabilities at token-gaps `734cfef`, re-verified first-hand on loud-stone. (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)
3. GitHub Pages republish from `6c93e66` so the durable link serves the new build.
   ✓ RESOLVED 2026-11-28 (see the currency note above): the live site serves the `ceade79` build. (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)
4. The marketing programme record's Lane B rows still say "BLOCKED, no commit" — B landed on expansion/token-gaps, not main; update by whoever owns that doc.
5. `docs/sample-requests.md:18`'s send list ("offline signing for BTC, ETH, TRX, and TON") is stale re SOL + 60 EVM chains (only the count was fixed in the merge).
   ✓ CORRECTED (see the currency notes above): `docs/sample-requests.md` §1 now describes offline signing — 64 chains (60 EVM-transaction chains + BTC/TRX/TON/SOL) per the 2026-12-02 update. (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)
6. E2E Playwright suite not run on the merged tree.
7. Live camera scan still unverified — needs the owner's phone.
8. PNG share/download still draws the old QR card layout; SOL SPL sending works in the app but the PNG port is separate. Token balances still load only via the dashboard (a direct deep-link or fresh reload on /send shows "balance not loaded yet" until the dashboard is visited).
   ✓ RESOLVED 2026-11-28 (see the currency note above): the PNG share path now draws the full QR card (QR-card programme, 7 templates A–G, 1080 px export). (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)

## Reports

- `MERGE-REPORT.md` (merge lane, full detail)
- `MERGE-MAIN-REPORT.md` (merge-main lane)
- `LANE-B-REPORT.md`, `LANE-SOL-REPORT.md`, `LANE-80APP-REPORT.md`, `LANE-PERF-REPORT.md` (lane reports)
- Evidence: `gates-m*.log`, `build-final.log`, `lane-perf-*.log`, `lane-perf-cdp/merged-*`, `push-merge.log`, `push-token-gaps.log`

## Next step

For the token-verify programme that built on this expansion (verified marks, Add Token, bundle gate), see [TOKEN-VERIFY-PROGRAMME.md](TOKEN-VERIFY-PROGRAMME.md). For the sample requests that describe what the expanded wallet can do, see [sample requests](sample-requests.md).
