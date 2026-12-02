# Development Timeline — Bawa Wallet

A professional record of how this project evolved, presented the way
professional sites present their history: milestones by date, what was built
in each period, and the key numbers. This document is the written companion to
the in-app **Development activity** section (`/activity-timeline`), which shows
the same history as a chart and a day-by-day progress log.

> **Scope note.** The root `README.md` and the README Showcase are untouched.
> This file is where the project's progress is presented in full; the README
> keeps its role as the front door and quickstart.

> **Update (2026-12-02, fix-audit-2 merge).** Figures refreshed to the
> regenerated timeline data (`generatedFrom 0f6fe941`, the doc-refresh
> commit): 27 active days, 1,755 commits, 635,934 lines changed
> (+522,168 / −113,766), 5,276 file changes.
> (Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F52:
> `git rev-list --count HEAD` at main `4f9b33d9` is **1,766** commits —
> the 1,755 above is the `0f6fe941` regenerated-data figure, and the
> +1 anticipated for this document's own refresh commit does not cover
> the further 10 commits landed since. The lines-changed and
> file-changes figures above remain the `0f6fe941` figures.) The previous figures were
> the `a6267666` snapshot (26 days, 1,729 commits, 623,749 lines). The
> 1 December row also moved (117 → 124 commits) because commits authored
> 1 December but merged 2 December — the UI/UX next-phase programme —
> are now in the history and group by author date. The in-app timeline
> may show one more commit than this file: this document's own refresh
> commit, which the generated data cannot include without a further
> refresh.

## At a glance

| Measure | Value |
|---|---|
| Period covered | 5 October – 2 December 2026 |
| Active days (days with at least one commit) | 27 of 59 calendar days |
| Commits | 1,766 (at main `4f9b33d9`; was 1,755 at `0f6fe941` — corrected 2026-12-02, fix-audit-3 Lane F, 1F-F52) |
| Lines changed | 635,934 (+522,168 / −113,766) |
| File changes counted per day | 5,276 |
| Chains supported at the end of the period | 87 |
| Tokens in the curated registry at the end of the period | 22 |

"File changes counted per day" sums each day's distinct changed files, so a
file touched on two different days counts twice; it is not a count of distinct
files in the repository. Merge commits count as commits but carry no
file/line counts (git reports no diff for them).

## Milestones

| Date | Milestone |
|---|---|
| 5 October 2026 | First day — Trust Wallet Core reference implementation and the HD wallet guide |
| 17 November 2026 | Busiest day — 528 commits, the deep-audit fix landing |
| 19 November 2026 | Biggest single-day change — 77,694 lines changed |
| 1 December 2026 | DA audit fixes, docs refresh, README Showcase round 5, Phase 11 merges |
| 2 December 2026 | Latest day — UI/UX next-phase programme merged; fix-audit-2 programme lands (second-audit findings + prebuild defect) |

## Method

Every figure in this file comes from the git history itself, not from
recollection. The source is the history at `fdb4152b` (fix-audit-2 merged
tip, 2 December 2026; previously `a6267666`, 1 December 2026):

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
- Days with no commits are not listed. The history is sparse — 27 active days
  in 59 calendar days — because work landed in concentrated programme bursts
  rather than a daily trickle, and several of those bursts were authored on one
  day and merged on another.

## 5 October 2026 — Foundations

*9 commits · 37 files · +10,638 / −5,587 lines*

- The Trust Wallet Core reference implementation and standalone wallet
  orchestration land — the engineering base everything else builds on.
- The HD wallet guide is written as professional READMEs: architecture,
  chains, security model, payment tracking and reconciliation, and usage.
- A verified HD wallet guide is recovered and a placeholder README removed,
  so the repository starts from documented, working material rather than a
  stub.

## 30 October – 1 November 2026 — Documentation restart

*3 commits · 37 files · +12,158 / −143 lines*

- The Bawa docs are expanded into a guided repository: detailed guides for
  all 16 sections, plus new wallet-app, threat-model and decision documents.
- The root README becomes the Bawa run guide.
- The guide text of this period was drafted with an external model and
  assembled and verified by hand; later periods move to hands-on work.

## 8–15 November 2026 — Security hardening and the AI Wallet Builder

*124 commits · 876 files · +135,608 / −17,640 lines*

- All 200 findings of the security audit are applied and re-pinned to the
  full repair-commit hash; the professional rewrite of the Bawa guides lands
  (repo guide, web guide, Android guide).
- The one-prompt workflow starts working end to end: it generates and verifies
  wallet projects, installs engine dependencies from a clean checkout, and
  runs the quality gates from a clean checkout.
- Wallet-core is upgraded 4.9.1 → 4.9.3 across the repo, CVE-2023-31290 is
  re-verified absent on 4.9.3, and the M-31/M-15 re-audit evidence is recorded.
- The security-audit workflow and the docs link checker with its CI job are
  added; the web wallet panel is ported into `apps/web`.

## 17 November 2026 — Deep-audit fix landing

*528 commits · 82 files · +13,456 / −1,730 lines*

- The busiest day in the project's history: the deep-audit fix programme
  lands in one burst — hundreds of small, individually attributed fixes to
  documentation citations, signing sweeps, link targets, and claim
  qualifications (multisig and key-management citations, Blockscout and
  self-hosting qualifications, memo/tag chain support, and more).
- The day's work is deliberately small-grained: each commit fixes one finding
  or one citation, so any single fix can be traced, reviewed, or reverted on
  its own.

## 18–22 November 2026 — Verification, layout rebuild and signing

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

## 23–26 November 2026 — Token verification, expansion and docs sweep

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
  Settings/Security), and WalletConnect dApp connectivity is added — then REMOVED again 2026-11-26 in the providers programme (not implemented; see `docs/index.md`: "WalletConnect was REMOVED… not implemented"). (Noted 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F52.)
- A full docs sweep fixes stale figures and programme records, and the
  single create-this spec replaces the scattered guide claims.

## 27–30 November 2026 — UX programme, bug hunt and providers

*367 commits · 1,197 files · +91,272 / −18,543 lines*

- The wallet-standard UX programme lands: Send with ENS names, EVM fee tiers
  and a fee-breakdown disclosure; Transactions with a persistent
  tx-lifecycle toast; Identity with address identicons; a wallet switcher,
  counted history progress, and `/track` auto-retry.
- Android reaches live data end to end: data layer from the versioned JSON
  export, Trust Wallet Core 4.8.4 AAR built from source, live token prices,
  live balances and history, a QR scanner, and the UI wired to live data.
- A full-repo bug hunt (69 findings) is fixed and pushed; the providers
  programme lands (Buy picker, swaps, STON.fi as the TON corridor, LI.FI as
  the broadest aggregator, with a live quote on screen).
- The token count is corrected (21 → 22), audit fixes land across Android,
  tools and the main branch, and the okx-dex-market keyless operation is
  recorded as not verifying live — no code wired on an unverified claim.

## 1 December 2026 — DA fixes, docs refresh and Phase 11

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

## 2 December 2026 — UI/UX merge and the fix-audit-2 programme

*19 commits · 117 files · +2,095 / −798 lines*

- The UI/UX next-phase programme merges to main at `0a1963f2` and the live
  site is republished from it.
- The fix-audit-2 programme lands: the second deep-audit's 69 findings are
  worked one by one across five lanes — stale documentation figures
  re-pinned, the Base history source honestly marked blocked, the vault
  cycle broken with a leaf crypto module so the wallet-cycle gate passes,
  the prebuild hook defect fixed with the timeline generator wired into
  the build, and the Android registry validator extended to chains and
  tokens.
- The activity-timeline data is regenerated at the merged tip and this
  document's figures are refreshed to it (see the update note at the top).

## Where to look next

- **In the app:** the Development activity section (`/activity-timeline`)
  shows this history as a chart and a day-by-day log, regenerated from git
  history at build time.
- **The guide:** `docs/CREATE-THIS-SPEC.md` is the complete specification for
  recreating this wallet; `docs/DECISIONS.md` is the dated decision record
  behind the milestones above.
- **The audit record:** the second deep-audit programme's lane notes live
  outside the repo; its removals and this document are recorded in the
  programme's Lane I note.
