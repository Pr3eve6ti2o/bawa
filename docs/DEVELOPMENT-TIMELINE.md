# Development Timeline — Bawa Wallet

A record of how this project evolved: milestones by date, what was built in
each period, and the key numbers. This document is the written companion to
the in-app **Development activity** section (`/activity-timeline`), which shows
the same history as a chart and a day-by-day progress log.

> **Scope note.** The root `README.md` and the README Showcase are untouched.
> This file is where the project's progress is presented in full; the README
> keeps its role as the front door and quickstart.

> **Update (2026-12-05, docs-refresh-3, main `1f8bcb64`).** Figures refreshed to the
> regenerated timeline data (`generatedFrom 27e88cbc`, 2026-12-04,
> registry regeneration + G-02 pre-send simulation): 29 active days,
> 2,096 commits, 689,007 lines changed (+567,521 / −121,486), 6,046 file
> changes — now exactly the generated data, no lag. The previous figures
> were the `98c49ee1` snapshot (29 days, 2,081 commits, 685,080 lines).
> The 4 December row grew (26 → 41 commits: the G-02 pre-send simulation
> merge, the registry regeneration — history now IMPLEMENTED_AND_VERIFIED
> for 30 chains, 23 tokens — and the republish land on top of the
> payment-chain allowlist expansion and the follow-ups lane); the 3 December
> row is still 57 commits and the 2 December row still 262.
> The generated data stops at `27e88cbc`; one further commit on main
> (`1f8bcb64`, the timeline regen itself) is not yet in the generated data
> and will appear at the next regeneration.
>
> **Update (2026-12-04, docs-refresh-2, rebased onto cafe6cf0).** Figures refreshed to the
> regenerated timeline data (`generatedFrom 98c49ee1`, 2026-12-04,
> BSC/Base finish): 29 active days,
> 2,081 commits, 685,080 lines changed (+563,997 / −121,083), 5,967 file
> changes — now exactly the generated data, no lag. The previous figures
> were the `ff23dc43` snapshot (29 days, 2,076 commits, 682,038 lines).
> The 4 December row grew (21 → 26 commits: the payment-chain allowlist
> expansion now includes the BSC/Base finish — BSC via NodeReal MegaNode
> and Base via the Ankr Advanced API multichain, payable 28 → 30 — on
> top of the Aptos + Starknet join and the follow-ups lane); the 3 December
> row is still 57 commits and the 2 December row still 262.
> The generated data stops at `98c49ee1`; one further commit on main
> (`cafe6cf0`, the timeline regen itself) is not yet in the generated data
> and will appear at the next regeneration.
>

> **Update (2026-12-03, final re-pin pass).** Figures refreshed to the
> regenerated timeline data (`generatedFrom` the re-pin commit — the merged
> fix-audit-3 tip is `9a8c5477`): 28 active days,
> 1,992 commits, 663,379 lines changed (+544,825 / −118,554), 5,815 file
> changes — now exactly the generated data, no lag. The previous figures
> were the `d32aebff` snapshot (27 days, 1,758 commits, 635,964 lines;
> before that the `0f6fe941` snapshot: 27 days, 1,755 commits, 635,934 lines).
> The 3 December row is new (the fix-audit-3 merge + the re-pin commit);
> the 2 December row moved (22 → 247 commits) because the fix-audit-3 lane
> commits authored 2 December are now in the history and group by author date.
>
> **Update (2026-12-02, audit-12h-4 Phase 6).** Figures refreshed to the
> regenerated timeline data (`generatedFrom d32aebff`): 27 active days,
> 1,758 commits, 635,964 lines changed (+522,188 / −113,776), 5,277 file
> changes — now exactly the generated data, no lag. The previous figures
> were the `0f6fe941` snapshot (27 days, 1,755 commits, 635,934 lines;
> before that the `a6267666` snapshot: 26 days, 1,729 commits,
> 623,749 lines). The 2 December row moved (19 → 22 commits) because
> three commits authored 2 December landed after the `0f6fe941` refresh:
> this document's own figure correction (`28ebd9bf`), the `llms-full.txt`
> regeneration (`c901a551`), and the WalletViewModelLiveDataTest flake fix
> (`d32aebff`). The 1 December row moved in the previous refresh
> (117 → 124 commits) because commits authored 1 December but merged
> 2 December — the UI/UX next-phase programme — are now in the history and
> group by author date. The generator now also records the generation date
> (`generatedAt`, the last day covered), which the in-app timeline shows
> next to the commit.

## At a glance

In this section you will find the headline numbers for the whole period — active days, commits, lines changed, file changes, chains and tokens — and the counting rules that make them reproducible.

| Measure | Value |
|---|---|
| Period covered | 5 October – 4 December 2026 |
| Active days (days with at least one commit) | 29 of 61 calendar days |
| Commits | 2,096 |
| Lines changed | 689,007 (+567,521 / −121,486) |
| File changes counted per day | 6,046 |
| Chains supported at the end of the period | 87 |
| Tokens in the curated registry at the end of the period | 23 |

"File changes counted per day" sums each day's distinct changed files, so a
file touched on two different days counts twice; it is not a count of distinct
files in the repository. Merge commits count as commits but carry no
file/line counts (git reports no diff for them).


Next: the milestones.
## Milestones

In this section you will find the milestones table — one row per milestone date, so you can find any period at a glance.

| Date | Milestone |
|---|---|
| 5 October 2026 | First day — Trust Wallet Core reference implementation and the HD wallet guide |
| 17 November 2026 | Busiest day — 528 commits, the deep-audit fix landing |
| 19 November 2026 | Biggest single-day change — 77,694 lines changed |
| 1 December 2026 | DA audit fixes, docs refresh, README Showcase round 5, Phase 11 merges |
| 2 December 2026 | UI/UX next-phase programme merged; fix-audit-2 programme lands (second-audit findings + prebuild defect) |
| 3 December 2026 | Fix-audit-3 merge programme re-pin pass (all 7 lanes merged; pins re-measured at the merged tip); UI redo programme lands; fix-remainders re-pin |
| 4 December 2026 | Latest day — payment-chain allowlist expansion (Aptos + Starknet join, payable 26 → 28; BSC via NodeReal MegaNode + Base via the Ankr Advanced API multichain join, payable 28 → 30); follow-ups lane (balances-cache and history-cache mode-scope fixes, drift-check inventory fix); G-02 pre-send transaction simulation lands (EVM + Solana engines, review UI, tap-time revert gate); the registry is regenerated (history IMPLEMENTED_AND_VERIFIED for 30 chains, 23 tokens) and the live site republished from it |


Next: the method.
## Method

In this section you will learn the method: how the timeline data is generated, what counts as a commit, a line changed and a file change, and why rows move between refreshes.

Every figure in this file comes from the git history itself, not from
recollection. The source is the git history through the 2026-12-04 registry re-stamp commit `27e88cbc` (the data module records its own `generatedFrom`; previously `98c49ee1`, the 2026-12-04 BSC/Base finish commit; before that `ff23dc43`, the 2026-12-04 follow-ups commit; before that `9a8c5477`, the merged fix-audit-3 tip, 3 December 2026; before that `d32aebff`, 2 December 2026; before that `fdb4152b`, the fix-audit-2 merged tip, and before that `a6267666`, 1 December 2026):

- **Per-day counts** are taken from
  `apps/web/src/wallet/activity-timeline-data.ts`, the generated data module
  behind the in-app timeline. That module is produced by
  `apps/web/scripts/generate-activity-timeline.mjs` from
  `git log --numstat`, grouped by calendar day on the **author date**, and was
  cross-checked day by day against an independent `git log` count (commits
  per day and churn per day agree exactly).
- **What was built** in each period is drawn from the commit subjects of that
  period and from the generator's per-day feature labels (Audit fixes, Swap,
  QR cards, Send, Token verification, Chain support, Android app, Security,
  Documentation, Tests, and the rest). Subjects are summarised, not quoted at
  length; nothing is listed here that has no commit behind it.
- Days with no commits are not listed. The history is sparse — 29 active days
  in 61 calendar days — because work landed in concentrated programme bursts
  rather than a daily trickle, and several of those bursts were authored on one
  day and merged on another.


Next: 5 October 2026, the first day.
## 5 October 2026 — Foundations

In this section you will learn what happened on 5 October 2026, the first day: the Trust Wallet Core reference implementation and the HD wallet guide.

*9 commits · 37 files · +10,638 / −5,587 lines*

- The Trust Wallet Core reference implementation and standalone wallet
  orchestration land — the engineering base everything else builds on.
- The HD wallet guide is written as professional READMEs: architecture,
  chains, security model, payment tracking and reconciliation, and usage.
- A verified HD wallet guide is recovered and a placeholder README removed,
  so the repository starts from documented, working material rather than a
  stub.


Next: 30 October – 1 November 2026.
## 30 October – 1 November 2026 — Documentation restart

In this section you will learn what happened on 30 October – 1 November 2026: the documentation restart.

*3 commits · 37 files · +12,158 / −143 lines*

- The Bawa docs are expanded into a guided repository: detailed guides for
  all 16 sections, plus new wallet-app, threat-model and decision documents.
- The root README becomes the Bawa run guide.
- The guide text of this period was drafted with an external model and
  assembled and verified by hand; later periods move to hands-on work.


Next: 8–15 November 2026.
## 8–15 November 2026 — Security hardening and the AI Wallet Builder

In this section you will learn what happened on 8–15 November 2026: security hardening and the AI Wallet Builder.

*124 commits · 876 files · +135,608 / −17,640 lines*

- All 200 findings of the security audit are applied and re-pinned to the
  full repair-commit hash; the professional rewrite of the Bawa guides lands
  (repo guide, web guide, Android guide).
- The one-prompt workflow starts working end to end: it generates and verifies
  wallet projects, installs engine dependencies from a clean checkout, and
  runs the quality gates from a clean checkout.
- Wallet-core is upgraded 4.9.1 → 4.9.3 across the repo (exception: the Android AAR is still 4.8.4; 1D-F04, owner-gated, L4-05), CVE-2023-31290 is
  re-verified absent on 4.9.3, and the M-31/M-15 re-audit evidence is recorded.
- The security-audit workflow and the docs link checker with its CI job are
  added; the web wallet panel is ported into `apps/web`.


Next: 17 November 2026.
## 17 November 2026 — Deep-audit fix landing

In this section you will learn what happened on 17 November 2026 — the busiest day, 528 commits, the deep-audit fix landing.

*528 commits · 82 files · +13,456 / −1,730 lines*

- The busiest day in the project's history: the deep-audit fix programme
  lands in one burst — hundreds of small, individually attributed fixes to
  documentation citations, signing sweeps, link targets, and claim
  qualifications (multisig and key-management citations, Blockscout and
  self-hosting qualifications, memo/tag chain support, and more).
- The day's work is deliberately small-grained: each commit fixes one finding
  or one citation, so any single fix can be traced, reviewed, or reverted on
  its own.


Next: 18–22 November 2026.
## 18–22 November 2026 — Verification, layout rebuild and signing

In this section you will learn what happened on 18–22 November 2026: verification, layout rebuild and signing.

*307 commits · 1,487 files · +112,783 / −39,392 lines*

- Signing hardens: EIP-712 domain binding for ETH/EVM, a TON external-signer
  seam, a broadcast guard for test-marked accounts, BTC/TRX freshness checks
  in simulated sends, and a signing-intent and approval lifecycle.
- The desktop layout is rebuilt — sidebar shell, desktop grids, WebP chain
  and token logos — and the layout-rebuild lanes land (Security, Receive,
  Send, Create hub and Create wallet in the drawing-illustration style).
- Money display moves to decimal.js and dinero.js; the price feed expands to
  13 chains; the dashboard hero and asset rows are fixed.
- The first deep-audit lanes land (header shows the current account, Send
  chain and Receive actions above the fold, deep-link fixes), and the
  `README` diagrams are fitted for mobile and desktop.


Next: 23–26 November 2026.
## 23–26 November 2026 — Token verification, expansion and docs sweep

In this section you will learn what happened on 23–26 November 2026: token verification, expansion and the docs sweep.

*274 commits · 874 files · +119,338 / −24,662 lines*

- Tokens are verified by contract address, not name or symbol — CoinGecko
  contract endpoint first, then Jupiter Strict, 1inch, Uniswap Default and
  PancakeSwap Extended — so a real token shows a verified mark with its real
  logo and live price, while a copycat shows Unverified and never gets the
  real logo.
- The chain count reaches 87 everywhere (22 curated + 65 adapters), with
  Cardano, Kaspa and Starknet added as derive-only chains and the Bitget Agent
  API as an extra token-verification leg.
- The redesign programme lands section by section (assets list and detail,
  history, onboarding, watch-only, Add Token, Track, Networks,
  Settings/Security), and WalletConnect dApp connectivity is added — then REMOVED again 2026-11-26 in the providers programme (Providers Phase 2 `7fb1c4a5`; not implemented; see `docs/index.md`: "WalletConnect was REMOVED… not implemented"). (Noted 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F52.)
- A full docs sweep fixes stale figures and programme records, and the
  single create-this spec replaces the scattered guide claims.
- dinero.js is removed 2026-11-24 (money display is decimal.js only) — the 18–22 Nov bullet's "decimal.js and dinero.js" is the pre-removal state.


Next: 27–30 November 2026.
## 27–30 November 2026 — UX programme, bug hunt and providers

In this section you will learn what happened on 27–30 November 2026: the UX programme, the bug hunt and the providers.

*367 commits · 1,197 files · +91,272 / −18,543 lines*

- The wallet-standard UX programme lands: Send with ENS names, EVM fee tiers
  and a fee-breakdown disclosure; Transactions with a persistent
  tx-lifecycle toast; Identity with address identicons; a wallet switcher,
  counted history progress, and `/track` auto-retry.
- Android reaches live data end to end: data layer from the versioned JSON
  export, Trust Wallet Core 4.8.4 AAR built from source, live token prices,
  live balances and history, a QR scanner, and the UI wired to live data.
- A full-repo bug hunt (69 findings) is fixed on token-gaps; the providers
  programme lands (Buy picker, swaps, STON.fi as the TON corridor, LI.FI as
  the broadest aggregator, with a live quote on screen).
- WalletConnect dApp connectivity is removed 2026-11-26 (providers programme, no projectId) — the 23–26 Nov bullet's "WalletConnect dApp connectivity is added" is the pre-removal state.
- The token count is corrected (21 → 22), audit fixes land across Android,
  tools and the main branch, and the okx-dex-market keyless operation is
  recorded as not verifying live — no code wired on an unverified claim.


Next: 1 December 2026.
## 1 December 2026 — DA fixes, docs refresh and Phase 11

In this section you will learn what happened on 1 December 2026: DA audit fixes, docs refresh, README Showcase round 5 and the Phase 11 merges.

*124 commits · 569 files · +24,820 / −5,271 lines*

- The DA audit-fix programme lands: post-sign verification wired into the
  EVM send flow, outstanding signers revoked on vault lock/delete, the
  STON.fi HTLC secret persisted encrypted under the vault key, the
  frozen-payload binding verified before signing, the TRC-20 base58check
  checksum verified and stripped before `balanceOf`, the seed clipboard
  auto-cleared after 60 seconds, and stale capability claims fixed in docs.
- The UI/UX next-phase programme lands (authored this day, merged
  2 December at `0a1963f2`): token and price rows, live price chart,
  swap panel, desktop shell and design system, per-phrase API key,
  payment pages.
- Phase 11 merges (templates, Android, cycles, docs, SEND-FLOW re-trace) and
  the Android registry export is regenerated with its stamp pin moved.
- The docs refresh programme completes (all lanes, including the llms.txt
  freshness fix and the check-links count correction), and the README
  Showcase reaches round 5.


Next: 2 December 2026.
## 2 December 2026 — Fix-audit-3 lanes, UI/UX merge and the fix-audit-2 programme

In this section you will learn what happened on 2 December 2026: the fix-audit-3 lanes, the UI/UX merge and the fix-audit-2 programme.

*262 commits · 621 files · +27,673 / −5,895 lines*

- The UI/UX next-phase programme merges to main at `0a1963f2` and the live
  site is republished from it.
- The fix-audit-2 programme lands: the second deep-audit's 69 findings are
  worked one by one across five lanes — stale documentation figures
  re-pinned, the Base history source honestly marked blocked, the vault
  cycle broken with a leaf crypto module so the wallet-cycle gate passes,
  the prebuild hook defect fixed with the timeline generator wired into
  the build, and the Android registry validator extended to chains and
  tokens. Merged to main at `4f9b33d9` (from `0a1963f2`); counted outcome
  across the 70 items (69 findings + the prebuild defect): 56 FIXED and
  verified including all 6 Highs, 2 PARTLY FIXED, 5 OWNER-GATED, 3 NOT
  FIXED with reason, 4 NOT REPRODUCIBLE / STALE. (Added 2026-12-02,
  fix-audit-3 C-H01.)
  tokens.
- Three further commits authored this day landed after the previous figure
  refresh: this document's own figure correction, the `llms-full.txt`
  regeneration after the AGENTS.md merge resolution, and the
  WalletViewModelLiveDataTest fake-transport flake fix.
- The activity-timeline data is regenerated at the merged tip and this
  document's figures are refreshed to it (see the update note at the top).

- The day's count is dominated by the fix-audit-3 programme's lane commits,
  authored 2 December and merged 3 December — the row moved 22 → 247 commits
  at the 3 December refresh and 247 → 262 at this one, as late-authored
  commits landed (the generator groups by author date).


Next: 3 December 2026.
## 3 December 2026 — UI redo and fix-remainders re-pin

In this section you will learn what happened on 3 December 2026: the UI redo and the fix-remainders re-pin.

*57 commits · 134 files · +8,872 / −1,550 lines*

- The UI redo programme lands: the layout rebuild in single-column form across
  the dashboard, wallets, token detail, send, send review, receive, import,
  create, welcome, backup, track, transaction detail, timeline and security
  screens (S1); the dashboard actions as a labelled full-width section with
  one primary Unlock in the hero (S2); the vault, accounts and addresses
  sections redesigned, with import/watch-only empty-state polish (S3); token
  detail deepened with market data, contract copy and explorer links, the 24h
  price bug fixed, and one verified badge (S4); the API key section
  redesigned as a 3-step form with stepper, plus state-matrix follow-ups (S5);
  the payment-create 3-step wizard, the multi-token payer page, the
  payable-chain gate and devnet payment URIs (S6).
- The fix-remainders R1-pins lane re-pins 31 stale pins and resolves 18 blocked
  items to main `d436dfe3`; `llms.txt` is regenerated after the re-pin.
- The activity-timeline data and the Android registry export are regenerated.


Next: 4 December 2026.
## 4 December 2026 — Payment allowlist expansion and follow-ups

In this section you will learn what happened on 4 December 2026, the latest day in this record: the payment-chain allowlist expansion, the follow-ups lane, the G-02 pre-send simulation, the registry regeneration and the republish.

*41 commits · 132 files · +10,903 / −1,073 lines*

- The payment-chain allowlist expansion lands: Aptos joins via the keyless
  indexer (Lane B2) and Starknet joins (Lane B1) — payable 26 → 28; BSC joins
  via NodeReal MegaNode and Base via the Ankr Advanced API multichain — payable 28 → 30.
- The follow-ups lane lands: the balances-cache and Activity-history-cache
  cross-mode leaks are fixed (mode-tagged rows, so mainnet rows never render
  in devnet), payment creation is batched across modes, and Ronin `ronin:`
  addresses are accepted.
- The UI redo tail lands: the Development Activity Timeline redesigned (S7-01),
  payment-page refinements (S6-07/S6-08), and the S8/S9 follow-ups (token
  batches, malformed-hash naming, price-alerts check time, devnet Activity
  exclusions, Blockscout v2 404 → empty history).
- The activity-timeline data is regenerated through the day and the
  WALLET_BUILDER capability section is re-verified from `chains.ts`.
- The G-02 pre-send transaction simulation lands: EVM + Solana simulation engines, the review UI and the tap-time revert gate.
- The registry is regenerated (history IMPLEMENTED_AND_VERIFIED for 30 chains, 23 tokens) and the live site is republished from the regenerated build.



Next: where to look next.
## Where to look next

In this section you will find where to look next: the in-app Development activity section and the documents that carry each period forward.

- **In the app:** the Development activity section (`/activity-timeline`)
  shows this history as a chart and a day-by-day log, regenerated from git
  history at build time.
- **The guide:** `docs/CREATE-THIS-SPEC.md` is the complete specification for
  recreating this wallet; `docs/DECISIONS.md` is the dated decision record
  behind the milestones above.
- **The audit record:** the second deep-audit programme's lane notes live
  outside the repo; its removals and this document are recorded in the
  programme's Lane I note.
